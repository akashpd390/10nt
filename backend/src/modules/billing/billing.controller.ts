/**
 * @file billing.controller.ts
 * @module modules/billing
 * @description Controllers for:
 * 1. Idempotent monthly rent charge roll generation across all active tenants.
 * 2. Meter reading and unit rate updates anchored on each bill's `prevMeterReading`.
 * 3. Monthly billing status summary for the landlord.
 */

import { Request, Response } from 'express';
import { z } from 'zod';
import { db } from '../../db';
import { tenants, bills, ledgerEntries, payments } from '../../db/schema';
import { eq, and, desc } from 'drizzle-orm';
import {
  recalculateMeterBill,
  resolveBillStatusAfterPayment,
  computeCardPayableSummary,
} from './billing.service';

const batchMeterUpdateSchema = z.object({
  billingMonth: z.string().regex(/^\d{4}-\d{2}$/, 'Billing month must be in YYYY-MM format (e.g. 2026-10)').optional(),
  readingDate: z.string().optional(),
  updates: z
    .array(
      z.object({
        tenantId: z.string().uuid('Valid tenant UUID required'),
        currentMeterReading: z.number().nonnegative('Reading must be >= 0'),
        electricityRatePerUnit: z.number().positive('Electricity rate must be positive').optional(),
        readingDate: z.string().optional(),
      })
    )
    .min(1, 'At least one tenant reading update is required'),
});

const generateRentRollSchema = z.object({
  billingMonth: z.string().regex(/^\d{4}-\d{2}$/, 'Billing month must be in YYYY-MM format (e.g. 2026-10)').optional(),
});

/**
 * Returns current date's YYYY-MM if no month provided.
 */
function getCurrentBillingMonth(): string {
  const now = new Date();
  const year = now.getFullYear();
  const month = String(now.getMonth() + 1).padStart(2, '0');
  return `${year}-${month}`;
}

/**
 * Parses an optional ISO/date string into a Date, falling back to `fallback`.
 */
function parseOptionalDate(raw?: string, fallback: Date = new Date()): Date {
  if (!raw) return fallback;
  const parsed = new Date(raw);
  return Number.isNaN(parsed.getTime()) ? fallback : parsed;
}

/**
 * Idempotently generates monthly rent roll for all active tenants.
 * If a tenant already has a bill for this `billingMonth`, they are skipped.
 */
export async function generateMonthlyRentRollHandler(req: Request, res: Response): Promise<void> {
  const landlordId = (req as any).user?.userId;
  const parsed = generateRentRollSchema.safeParse(req.body);
  if (!parsed.success) {
    res.status(400).json({ error: 'Validation failed', details: parsed.error.format() });
    return;
  }

  const targetMonth = parsed.data.billingMonth || getCurrentBillingMonth();

  const activeTenants = await db.query.tenants.findMany({
    where: landlordId
      ? and(eq(tenants.landlordId, landlordId), eq(tenants.isActive, true))
      : eq(tenants.isActive, true),
    with: {
      room: true,
      bills: {
        orderBy: [desc(bills.createdAt)],
      },
      payments: {
        orderBy: [desc(payments.paymentDate)],
        limit: 1,
      },
    },
  });

  const generatedList: Array<{ tenantId: string; tenantName: string; rent: number; status: string }> = [];
  const skippedList: Array<{ tenantId: string; tenantName: string; reason: string }> = [];

  for (const tenant of activeTenants) {
    const existingForMonth = tenant.bills.find((b) => b.billingMonth === targetMonth);
    if (existingForMonth) {
      skippedList.push({
        tenantId: tenant.id,
        tenantName: tenant.name,
        reason: `Already billed for ${targetMonth}`,
      });
      continue;
    }

    const rentAmount = Number(tenant.allottedPrice);
    const prevMeterReading = Number(tenant.lastMeterReading);
    const electricityRate = Number(tenant.electricityRatePerUnit);
    const previousBalance = Number(tenant.currentBalance);
    const newBalance = Number((previousBalance - rentAmount).toFixed(2));

    const previousBill = tenant.bills[0];
    const latestPayment = tenant.payments[0];
    const nextBillNo = tenant.bills.length + 1;
    const prevReadingDate = previousBill?.currReadingDate || previousBill?.generatedAt || tenant.joinedDate;
    const billStatus = resolveBillStatusAfterPayment(newBalance, 0);

    const [createdBill] = await db
      .insert(bills)
      .values({
        tenantId: tenant.id,
        billNo: nextBillNo,
        billingMonth: targetMonth,
        rentAmount: rentAmount.toFixed(2),
        prevMeterReading: prevMeterReading.toFixed(2),
        currMeterReading: prevMeterReading.toFixed(2),
        prevReadingDate,
        currReadingDate: null,
        unitsConsumed: '0.00',
        electricityRatePerUnit: electricityRate.toFixed(2),
        electricityAmount: '0.00',
        previousBalance: previousBalance.toFixed(2),
        lastPaymentAmount: latestPayment ? latestPayment.amountPaid : null,
        lastPaymentDate: latestPayment ? latestPayment.paymentDate : null,
        totalDueAmount: rentAmount.toFixed(2),
        status: billStatus,
      })
      .returning();

    await db
      .update(tenants)
      .set({
        currentBalance: newBalance.toFixed(2),
        updatedAt: new Date(),
      })
      .where(eq(tenants.id, tenant.id));

    await db.insert(ledgerEntries).values({
      tenantId: tenant.id,
      type: 'BILL_CHARGE',
      amount: rentAmount.toFixed(2),
      runningBalance: newBalance.toFixed(2),
      description: `Monthly rent charge for ${targetMonth}`,
      referenceId: createdBill.id,
    });

    generatedList.push({
      tenantId: tenant.id,
      tenantName: tenant.name,
      rent: rentAmount,
      status: 'CHARGED',
    });
  }

  res.status(200).json({
    message: `Rent roll processed for ${targetMonth}`,
    billingMonth: targetMonth,
    generatedCount: generatedList.length,
    skippedCount: skippedList.length,
    generated: generatedList,
    skipped: skippedList,
  });
}

/**
 * Batch update electricity meter readings and rates for tenants.
 * Anchors calculation on `bill.prevMeterReading` when a bill exists for `targetMonth`
 * so repeated edits within the same cycle remain accurate.
 */
export async function batchUpdateMeterReadingsHandler(req: Request, res: Response): Promise<void> {
  const landlordId = (req as any).user?.userId;
  const parsed = batchMeterUpdateSchema.safeParse(req.body);
  if (!parsed.success) {
    res.status(400).json({ error: 'Validation failed', details: parsed.error.format() });
    return;
  }

  const { updates, billingMonth, readingDate } = parsed.data;
  const targetMonth = billingMonth || getCurrentBillingMonth();
  const batchDate = parseOptionalDate(readingDate);

  const results: Array<any> = [];

  for (const item of updates) {
    const tenant = await db.query.tenants.findFirst({
      where: landlordId
        ? and(eq(tenants.id, item.tenantId), eq(tenants.landlordId, landlordId))
        : eq(tenants.id, item.tenantId),
      with: {
        room: true,
        bills: {
          orderBy: [desc(bills.createdAt)],
        },
        payments: {
          orderBy: [desc(payments.paymentDate)],
          limit: 1,
        },
      },
    });

    if (!tenant) {
      continue;
    }

    const rate =
      item.electricityRatePerUnit !== undefined
        ? item.electricityRatePerUnit
        : Number(tenant.electricityRatePerUnit);
    const currReading = item.currentMeterReading;
    const itemReadingDate = parseOptionalDate(item.readingDate, batchDate);

    let bill = tenant.bills.find((b) => b.billingMonth === targetMonth);
    const prevReading = bill ? Number(bill.prevMeterReading) : Number(tenant.lastMeterReading);

    if (currReading < prevReading) {
      res.status(400).json({
        error: `Current meter reading (${currReading}) cannot be less than previous reading (${prevReading}) for tenant ${tenant.name}`,
      });
      return;
    }

    const previousBalance = Number(tenant.currentBalance);
    let newBalance = previousBalance;
    let unitsConsumed = 0;
    let electricityAmount = 0;
    let electricityDelta = 0;

    if (bill) {
      const calc = recalculateMeterBill({
        rentAmount: Number(bill.rentAmount),
        billPrevReading: prevReading,
        oldElectricityAmount: Number(bill.electricityAmount),
        currReading,
        electricityRate: rate,
        currentTenantBalance: previousBalance,
      });

      unitsConsumed = calc.unitsConsumed;
      electricityAmount = calc.electricityAmount;
      electricityDelta = calc.electricityDelta;
      newBalance = calc.newTenantBalance;

      const updatedStatus =
        newBalance >= 0 ? 'PAID' : bill.status === 'PARTIALLY_PAID' ? 'PARTIALLY_PAID' : 'UNPAID';

      await db
        .update(bills)
        .set({
          currMeterReading: currReading.toFixed(2),
          currReadingDate: itemReadingDate,
          unitsConsumed: unitsConsumed.toFixed(2),
          electricityRatePerUnit: rate.toFixed(2),
          electricityAmount: electricityAmount.toFixed(2),
          totalDueAmount: calc.totalDueAmount.toFixed(2),
          status: updatedStatus,
        })
        .where(eq(bills.id, bill.id));
    } else {
      const rentAmount = Number(tenant.allottedPrice);
      const calc = recalculateMeterBill({
        rentAmount,
        billPrevReading: prevReading,
        oldElectricityAmount: 0,
        currReading,
        electricityRate: rate,
        currentTenantBalance: previousBalance - rentAmount,
      });

      unitsConsumed = calc.unitsConsumed;
      electricityAmount = calc.electricityAmount;
      electricityDelta = Number((rentAmount + electricityAmount).toFixed(2));
      newBalance = calc.newTenantBalance;

      const previousBill = tenant.bills[0];
      const latestPayment = tenant.payments[0];
      const nextBillNo = tenant.bills.length + 1;
      const prevReadingDate = previousBill?.currReadingDate || previousBill?.generatedAt || tenant.joinedDate;
      const billStatus = resolveBillStatusAfterPayment(newBalance, 0);

      const [newBill] = await db
        .insert(bills)
        .values({
          tenantId: tenant.id,
          billNo: nextBillNo,
          billingMonth: targetMonth,
          rentAmount: rentAmount.toFixed(2),
          prevMeterReading: prevReading.toFixed(2),
          currMeterReading: currReading.toFixed(2),
          prevReadingDate,
          currReadingDate: itemReadingDate,
          unitsConsumed: unitsConsumed.toFixed(2),
          electricityRatePerUnit: rate.toFixed(2),
          electricityAmount: electricityAmount.toFixed(2),
          previousBalance: previousBalance.toFixed(2),
          lastPaymentAmount: latestPayment ? latestPayment.amountPaid : null,
          lastPaymentDate: latestPayment ? latestPayment.paymentDate : null,
          totalDueAmount: calc.totalDueAmount.toFixed(2),
          status: billStatus,
        })
        .returning();
      bill = newBill;
    }

    await db
      .update(tenants)
      .set({
        currentBalance: newBalance.toFixed(2),
        lastMeterReading: currReading.toFixed(2),
        electricityRatePerUnit: rate.toFixed(2),
        updatedAt: new Date(),
      })
      .where(eq(tenants.id, tenant.id));

    if (electricityDelta !== 0) {
      await db.insert(ledgerEntries).values({
        tenantId: tenant.id,
        type: electricityDelta > 0 ? 'BILL_CHARGE' : 'MANUAL_ADJUSTMENT',
        amount: Math.abs(electricityDelta).toFixed(2),
        runningBalance: newBalance.toFixed(2),
        description:
          electricityDelta > 0
            ? `Electricity reading update (${unitsConsumed} units @ ₹${rate}/unit) for ${targetMonth}`
            : `Electricity reading correction (${unitsConsumed} units @ ₹${rate}/unit) for ${targetMonth}`,
        referenceId: bill?.id,
      });
    }

    results.push({
      tenantId: tenant.id,
      tenantName: tenant.name,
      roomNo: tenant.room?.roomNo || 'N/A',
      prevReading,
      currReading,
      unitsConsumed,
      electricityRate: rate,
      electricityAmount,
      newBalance,
    });
  }

  res.status(200).json({
    message: 'Meter readings and electricity bills updated successfully',
    billingMonth: targetMonth,
    updatedCount: results.length,
    results,
  });
}

/**
 * Returns billing summary and room meter status for the current/selected month.
 */
export async function getMonthlyBillingSummaryHandler(req: Request, res: Response): Promise<void> {
  const landlordId = (req as any).user?.userId;
  const month = (req.query.month as string) || getCurrentBillingMonth();

  const allTenants = await db.query.tenants.findMany({
    where: landlordId
      ? and(eq(tenants.landlordId, landlordId), eq(tenants.isActive, true))
      : eq(tenants.isActive, true),
    with: {
      room: true,
      bills: {
        where: eq(bills.billingMonth, month),
        limit: 1,
      },
      payments: {
        orderBy: [desc(payments.paymentDate)],
        limit: 1,
      },
    },
    orderBy: [desc(tenants.createdAt)],
  });

  const tenantSummaries = allTenants.map((t) => {
    const currentBill = t.bills?.[0];
    const latestPayment = t.payments?.[0];
    const prevReading = currentBill ? Number(currentBill.prevMeterReading) : Number(t.lastMeterReading);
    const currentReading = currentBill ? Number(currentBill.currMeterReading) : prevReading;
    const unitsConsumed = currentBill ? Number(currentBill.unitsConsumed) : 0;
    const electricityAmount = currentBill ? Number(currentBill.electricityAmount) : 0;
    const rentAmount = currentBill ? Number(currentBill.rentAmount) : Number(t.allottedPrice);
    const totalDue = currentBill ? Number(currentBill.totalDueAmount) : rentAmount;
    const previousSignedBalance = currentBill
      ? Number(currentBill.previousBalance)
      : Number(t.currentBalance);
    const cardSummary = computeCardPayableSummary({
      rentAmount,
      electricityAmount,
      previousSignedBalance,
    });

    return {
      tenantId: t.id,
      tenantName: t.name,
      phone: t.phone,
      roomNo: t.room?.roomNo || 'Unassigned',
      roomId: t.roomId,
      billNo: currentBill?.billNo || null,
      billStatus: currentBill?.status || 'UNPAID',
      prevReadingDate: currentBill?.prevReadingDate || t.joinedDate,
      currReadingDate: currentBill?.currReadingDate || null,
      allottedRent: rentAmount,
      electricityRatePerUnit: currentBill ? Number(currentBill.electricityRatePerUnit) : Number(t.electricityRatePerUnit),
      lastMeterReading: prevReading,
      currentMeterReading: currentReading,
      unitsConsumed,
      electricityAmount,
      totalBillAmount: totalDue,
      previousBalance: previousSignedBalance,
      totalPayable: cardSummary.totalPayable,
      currentBalance: Number(t.currentBalance),
      lastPaymentAmount: currentBill?.lastPaymentAmount
        ? Number(currentBill.lastPaymentAmount)
        : latestPayment
        ? Number(latestPayment.amountPaid)
        : null,
      lastPaymentDate: currentBill?.lastPaymentDate || latestPayment?.paymentDate || null,
      isBilledForMonth: !!currentBill,
    };
  });

  res.status(200).json({
    billingMonth: month,
    tenants: tenantSummaries,
  });
}
