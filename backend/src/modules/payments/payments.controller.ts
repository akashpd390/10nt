/**
 * @file payments.controller.ts
 * @module modules/payments
 * @description Coordinates manual tenant payments, syncs optional meter overrides with
 * monthly bills, applies credit towards pending bills, calculates new signed running balance,
 * and writes immutable records to the ledger.
 */

import { Request, Response } from 'express';
import { z } from 'zod';
import { db } from '../../db';
import { payments, tenants, ledgerEntries, bills } from '../../db/schema';
import { eq, and, desc, inArray } from 'drizzle-orm';
import { applyPaymentToBalance, calculateBillAmounts } from '../billing/ledger.util';
import { recalculateMeterBill, resolveBillStatusAfterPayment } from '../billing/billing.service';

const manualPaymentSchema = z.object({
  tenantId: z.string().uuid('Valid tenant UUID required'),
  amountPaid: z.number().positive('Amount paid must be greater than zero'),
  paymentMode: z.enum(['CASH', 'UPI', 'BANK_TRANSFER']).default('CASH'),
  paymentDate: z.string().optional(), // ISO date string, defaults to now
  notes: z.string().optional(),
  // Optional electricity reading update during payment
  currentElectricityReading: z.number().optional(),
});

/**
 * Returns recent payments scoped to the authenticated landlord.
 */
export async function getPaymentsHandler(req: Request, res: Response): Promise<void> {
  const landlordId = (req as any).user?.userId;

  let landlordTenantIds: string[] | null = null;
  if (landlordId) {
    const ownedTenants = await db
      .select({ id: tenants.id })
      .from(tenants)
      .where(eq(tenants.landlordId, landlordId));
    landlordTenantIds = ownedTenants.map((t) => t.id);
    if (landlordTenantIds.length === 0) {
      res.status(200).json({ payments: [] });
      return;
    }
  }

  const result = await db.query.payments.findMany({
    where: landlordTenantIds ? inArray(payments.tenantId, landlordTenantIds) : undefined,
    with: {
      tenant: true,
    },
    orderBy: [desc(payments.paymentDate)],
    limit: 50,
  });

  res.status(200).json({ payments: result });
}

/**
 * Records a manual payment entry:
 * 1. Validates optional meter reading and syncs electricity charge into current month bill & ledger.
 * 2. Calculates new signed balance.
 * 3. Records payment receipt and updates bill status.
 * 4. Logs ledger entry.
 * 5. Returns SMS confirmation text template for mobile SIM dispatch.
 */
export async function createPaymentHandler(req: Request, res: Response): Promise<void> {
  const landlordId = (req as any).user?.userId;
  const parsed = manualPaymentSchema.safeParse(req.body);
  if (!parsed.success) {
    res.status(400).json({ error: 'Validation failed', details: parsed.error.format() });
    return;
  }

  const { tenantId, amountPaid, paymentMode, paymentDate, notes, currentElectricityReading } = parsed.data;

  const [tenant] = await db
    .select()
    .from(tenants)
    .where(landlordId ? and(eq(tenants.id, tenantId), eq(tenants.landlordId, landlordId)) : eq(tenants.id, tenantId))
    .limit(1);

  if (!tenant) {
    res.status(404).json({ error: 'Tenant not found' });
    return;
  }

  const prevBalanceNum = Number(tenant.currentBalance);
  const lastReadingNum = Number(tenant.lastMeterReading);
  const txDate = paymentDate ? new Date(paymentDate) : new Date();
  const currentMonth = `${txDate.getFullYear()}-${String(txDate.getMonth() + 1).padStart(2, '0')}`;

  if (currentElectricityReading !== undefined && currentElectricityReading < lastReadingNum) {
    res.status(400).json({
      error: `Current meter reading (${currentElectricityReading}) cannot be less than previous reading (${lastReadingNum})`,
    });
    return;
  }

  // Retrieve current month bill (or latest bill) to keep bill & payment in sync
  const [currentMonthBill] = await db
    .select()
    .from(bills)
    .where(and(eq(bills.tenantId, tenantId), eq(bills.billingMonth, currentMonth)))
    .limit(1);

  let electricityDelta = 0;
  if (currentElectricityReading !== undefined && currentElectricityReading > lastReadingNum) {
    if (currentMonthBill) {
      const calc = recalculateMeterBill({
        rentAmount: Number(currentMonthBill.rentAmount),
        billPrevReading: Number(currentMonthBill.prevMeterReading),
        oldElectricityAmount: Number(currentMonthBill.electricityAmount),
        currReading: currentElectricityReading,
        electricityRate: Number(currentMonthBill.electricityRatePerUnit),
        currentTenantBalance: prevBalanceNum,
      });
      electricityDelta = calc.electricityDelta;

      await db
        .update(bills)
        .set({
          currMeterReading: currentElectricityReading.toFixed(2),
          currReadingDate: txDate,
          unitsConsumed: calc.unitsConsumed.toFixed(2),
          electricityAmount: calc.electricityAmount.toFixed(2),
          totalDueAmount: calc.totalDueAmount.toFixed(2),
        })
        .where(eq(bills.id, currentMonthBill.id));
    } else {
      const billCalc = calculateBillAmounts({
        rentAmount: 0,
        prevReading: lastReadingNum,
        currReading: currentElectricityReading,
        electricityRate: Number(tenant.electricityRatePerUnit),
      });
      electricityDelta = billCalc.electricityAmount;
    }
  }

  const balanceBeforePayment = Number((prevBalanceNum - electricityDelta).toFixed(2));

  // Log electricity charge before payment so ledger runningBalance stays mathematically consistent
  if (electricityDelta > 0) {
    await db.insert(ledgerEntries).values({
      tenantId,
      type: 'BILL_CHARGE',
      amount: electricityDelta.toFixed(2),
      runningBalance: balanceBeforePayment.toFixed(2),
      description: `Electricity reading at payment (${lastReadingNum} -> ${currentElectricityReading})`,
      referenceId: currentMonthBill?.id,
    });
  }

  const { newBalance, status } = applyPaymentToBalance(balanceBeforePayment, amountPaid);

  const [createdPayment] = await db
    .insert(payments)
    .values({
      tenantId,
      amountPaid: amountPaid.toFixed(2),
      paymentMode,
      paymentDate: txDate,
      notes: notes || `Manual payment via ${paymentMode}`,
      balanceBefore: balanceBeforePayment.toFixed(2),
      balanceAfter: newBalance.toFixed(2),
    })
    .returning();

  await db.insert(ledgerEntries).values({
    tenantId,
    type: 'PAYMENT_RECEIVED',
    amount: amountPaid.toFixed(2),
    runningBalance: newBalance.toFixed(2),
    description: `Payment of ₹${amountPaid} received via ${paymentMode}`,
    referenceId: createdPayment.id,
  });

  await db
    .update(tenants)
    .set({
      currentBalance: newBalance.toFixed(2),
      lastMeterReading:
        currentElectricityReading !== undefined && currentElectricityReading > lastReadingNum
          ? currentElectricityReading.toFixed(2)
          : tenant.lastMeterReading,
      updatedAt: new Date(),
    })
    .where(eq(tenants.id, tenantId));

  // Transition current or latest bill status (PAID / PARTIALLY_PAID)
  const targetBill =
    currentMonthBill ||
    (
      await db
        .select()
        .from(bills)
        .where(eq(bills.tenantId, tenantId))
        .orderBy(desc(bills.createdAt))
        .limit(1)
    )[0];

  if (targetBill) {
    const newBillStatus = resolveBillStatusAfterPayment(newBalance, amountPaid);
    await db
      .update(bills)
      .set({ status: newBillStatus })
      .where(eq(bills.id, targetBill.id));
  }

  const balanceNote =
    newBalance < 0
      ? `Remaining Due: Rs ${Math.abs(newBalance).toFixed(2)}`
      : newBalance > 0
      ? `Advance Balance: Rs ${newBalance.toFixed(2)}`
      : `All dues cleared (Settled)`;

  const smsText = `Dear ${tenant.name}, payment of Rs ${amountPaid.toFixed(2)} received on ${txDate.toLocaleDateString('en-IN')} via ${paymentMode}. ${balanceNote}. Thank you!`;

  res.status(201).json({
    message: 'Payment recorded successfully',
    payment: createdPayment,
    summary: {
      tenantName: tenant.name,
      tenantPhone: tenant.phone,
      amountPaid,
      paymentMode,
      previousBalance: prevBalanceNum,
      newBalance,
      status,
      smsTemplate: smsText,
    },
  });
}
