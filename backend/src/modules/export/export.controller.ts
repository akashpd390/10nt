/**
 * @file export.controller.ts
 * @module modules/export
 * @description Controllers to download CSV reports, tear-off multi-card monthly PDF slips,
 * and single-tenant PDF invoices.
 */

import { Request, Response } from 'express';
import { db } from '../../db';
import { tenants, ledgerEntries, bills, payments } from '../../db/schema';
import { eq, desc, and, inArray } from 'drizzle-orm';
import {
  generateCsvContent,
  generateInvoicePdfBuffer,
  generateMonthlyBillsPdfBuffer,
  MonthlyBillSlipData,
} from './export.util';
import { computeCardPayableSummary, formatSlipDate } from '../billing/billing.service';

/**
 * Exports current rent-roll / tenant balances as CSV.
 */
export async function exportTenantsCsvHandler(req: Request, res: Response): Promise<void> {
  const landlordId = (req as any).user?.userId;
  const allTenants = await db.query.tenants.findMany({
    where: landlordId ? eq(tenants.landlordId, landlordId) : undefined,
    with: {
      room: true,
    },
    orderBy: [desc(tenants.createdAt)],
  });

  const records = allTenants.map((t) => ({
    TenantName: t.name,
    Phone: t.phone,
    RoomNo: t.room?.roomNo || 'N/A',
    MonthlyRent: t.allottedPrice,
    ElectricityRate: t.electricityRatePerUnit,
    LastMeterReading: t.lastMeterReading,
    CurrentBalance: t.currentBalance,
    Status: Number(t.currentBalance) < 0 ? 'DUE' : Number(t.currentBalance) > 0 ? 'ADVANCE' : 'SETTLED',
    JoinedDate: t.joinedDate ? new Date(t.joinedDate).toISOString().split('T')[0] : '',
  }));

  const csvContent = await generateCsvContent(records);

  res.setHeader('Content-Type', 'text/csv');
  res.setHeader('Content-Disposition', 'attachment; filename="tenants-report.csv"');
  res.status(200).send(csvContent);
}

/**
 * Exports comprehensive monthly rent & electricity bill per tenant in clean tabular format.
 */
export async function exportMonthlyRentBillCsvHandler(req: Request, res: Response): Promise<void> {
  const landlordId = (req as any).user?.userId;
  const now = new Date();
  const defaultMonth = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`;
  const targetMonth = (req.query.month as string) || defaultMonth;

  const allTenants = await db.query.tenants.findMany({
    where: landlordId ? and(eq(tenants.landlordId, landlordId), eq(tenants.isActive, true)) : eq(tenants.isActive, true),
    with: {
      room: true,
      bills: {
        orderBy: [desc(bills.createdAt)],
      },
    },
    orderBy: [desc(tenants.createdAt)],
  });

  const records = allTenants.map((t) => {
    const bill = t.bills.find((b) => b.billingMonth === targetMonth) || t.bills[0];
    const prevReading = bill ? Number(bill.prevMeterReading) : Number(t.lastMeterReading);
    const currReading = bill ? Number(bill.currMeterReading) : Number(t.lastMeterReading);
    const units = bill ? Number(bill.unitsConsumed) : 0;
    const rate = bill ? Number(bill.electricityRatePerUnit) : Number(t.electricityRatePerUnit);
    const elecAmount = bill ? Number(bill.electricityAmount) : 0;
    const rentAmount = bill ? Number(bill.rentAmount) : Number(t.allottedPrice);
    const totalMonthBill = Number((rentAmount + elecAmount).toFixed(2));
    const bal = Number(t.currentBalance);
    const totalPayableDue = bal < 0 ? Math.abs(bal) : 0;
    const advanceCredit = bal > 0 ? bal : 0;

    return {
      'Billing Month': targetMonth,
      'Tenant Name': t.name,
      'Room No': t.room?.roomNo || 'N/A',
      'Mobile Number': t.phone,
      'Base Rent (₹)': rentAmount.toFixed(2),
      'Prev Meter Reading': prevReading.toFixed(2),
      'Curr Meter Reading': currReading.toFixed(2),
      'Units Consumed': units.toFixed(2),
      'Unit Rate (₹)': rate.toFixed(2),
      'Electricity Bill (₹)': elecAmount.toFixed(2),
      'This Month Bill (₹)': totalMonthBill.toFixed(2),
      'Total Pending Due (₹)': totalPayableDue.toFixed(2),
      'Advance Credit (₹)': advanceCredit.toFixed(2),
      'Net Balance Status': bal < 0 ? 'DUE' : bal > 0 ? 'ADVANCE' : 'SETTLED',
      'Bill Generated Date': bill ? new Date(bill.generatedAt).toISOString().split('T')[0] : new Date().toISOString().split('T')[0],
    };
  });

  const csvContent = await generateCsvContent(records);

  res.setHeader('Content-Type', 'text/csv');
  res.setHeader('Content-Disposition', `attachment; filename="rent-bill-${targetMonth}.csv"`);
  res.status(200).send(csvContent);
}

/**
 * Generates an A4 printable PDF containing 5 tear-off bill slips per page
 * modeled after ref/export.jpg.
 */
export async function exportMonthlyRentBillsPdfHandler(req: Request, res: Response): Promise<void> {
  const landlordId = (req as any).user?.userId;
  const now = new Date();
  const defaultMonth = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`;
  const targetMonth = (req.query.month as string) || defaultMonth;

  const allTenants = await db.query.tenants.findMany({
    where: landlordId ? and(eq(tenants.landlordId, landlordId), eq(tenants.isActive, true)) : eq(tenants.isActive, true),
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

  // Sort by Room No numerically/lexically so printed sheet matches room order
  const sortedTenants = [...allTenants].sort((a, b) =>
    (a.room?.roomNo || '').localeCompare(b.room?.roomNo || '', undefined, { numeric: true })
  );

  const slips: MonthlyBillSlipData[] = sortedTenants.map((t, index) => {
    const bill = t.bills.find((b) => b.billingMonth === targetMonth) || t.bills[0];
    const latestPayment = t.payments[0];

    const rentAmount = bill ? Number(bill.rentAmount) : Number(t.allottedPrice);
    const prevReading = bill ? Number(bill.prevMeterReading) : Number(t.lastMeterReading);
    const currReading = bill ? Number(bill.currMeterReading) : Number(t.lastMeterReading);
    const unitsConsumed = bill ? Number(bill.unitsConsumed) : 0;
    const electricityRate = bill ? Number(bill.electricityRatePerUnit) : Number(t.electricityRatePerUnit);
    const electricityAmount = bill ? Number(bill.electricityAmount) : 0;

    // If a bill exists for this month, use its snapshot previousBalance; otherwise carry currentBalance
    const previousSignedBalance = bill ? Number(bill.previousBalance) : Number(t.currentBalance);
    const summary = computeCardPayableSummary({
      rentAmount,
      electricityAmount,
      previousSignedBalance,
    });

    const lastPayAmt = bill?.lastPaymentAmount
      ? Number(bill.lastPaymentAmount)
      : latestPayment
      ? Number(latestPayment.amountPaid)
      : 0;
    const lastPayDate = bill?.lastPaymentDate || latestPayment?.paymentDate || null;

    return {
      billNo: bill?.billNo || index + 1,
      billingMonth: targetMonth,
      roomNo: t.room?.roomNo || 'N/A',
      tenantName: t.name,
      prevReadingDate: formatSlipDate(bill?.prevReadingDate || t.joinedDate),
      currReadingDate: formatSlipDate(bill?.currReadingDate || bill?.generatedAt || now),
      prevReading,
      currReading,
      unitsConsumed,
      electricityRate,
      electricityAmount,
      rentAmount,
      previousArrears: summary.previousArrears,
      advanceCredit: summary.advanceCredit,
      totalPayable: summary.totalPayable,
      lastPaymentDate: formatSlipDate(lastPayDate),
      lastPaymentAmount: lastPayAmt,
    };
  });

  const pdfBuffer = await generateMonthlyBillsPdfBuffer(slips);

  res.setHeader('Content-Type', 'application/pdf');
  res.setHeader('Content-Disposition', `inline; filename="rent-slips-${targetMonth}.pdf"`);
  res.status(200).send(pdfBuffer);
}

/**
 * Exports full ledger history as CSV scoped to the authenticated landlord.
 */
export async function exportLedgerCsvHandler(req: Request, res: Response): Promise<void> {
  const landlordId = (req as any).user?.userId;

  let tenantIds: string[] | null = null;
  if (landlordId) {
    const owned = await db.select({ id: tenants.id }).from(tenants).where(eq(tenants.landlordId, landlordId));
    tenantIds = owned.map((t) => t.id);
    if (tenantIds.length === 0) {
      res.setHeader('Content-Type', 'text/csv');
      res.setHeader('Content-Disposition', 'attachment; filename="ledger-transactions.csv"');
      res.status(200).send('');
      return;
    }
  }

  const entries = await db.query.ledgerEntries.findMany({
    where: tenantIds ? inArray(ledgerEntries.tenantId, tenantIds) : undefined,
    with: {
      tenant: true,
    },
    orderBy: [desc(ledgerEntries.createdAt)],
  });

  const records = entries.map((e) => ({
    TenantName: e.tenant?.name || 'Unknown',
    Type: e.type,
    Amount: e.amount,
    RunningBalance: e.runningBalance,
    Description: e.description,
    Date: new Date(e.createdAt).toISOString(),
  }));

  const csvContent = await generateCsvContent(records);

  res.setHeader('Content-Type', 'text/csv');
  res.setHeader('Content-Disposition', 'attachment; filename="ledger-transactions.csv"');
  res.status(200).send(csvContent);
}

/**
 * Generates and streams printable PDF statement for a specific tenant
 * using their latest monthly bill breakdown when available.
 */
export async function exportTenantInvoicePdfHandler(req: Request, res: Response): Promise<void> {
  const { id } = req.params;
  const landlordId = (req as any).user?.userId;

  const tenant = await db.query.tenants.findFirst({
    where: landlordId ? and(eq(tenants.id, id), eq(tenants.landlordId, landlordId)) : eq(tenants.id, id),
    with: {
      room: true,
      bills: {
        orderBy: [desc(bills.createdAt)],
        limit: 1,
      },
    },
  });

  if (!tenant) {
    res.status(404).json({ error: 'Tenant not found' });
    return;
  }

  const currentDate = new Date();
  const currentMonthStr = `${currentDate.getFullYear()}-${String(currentDate.getMonth() + 1).padStart(2, '0')}`;
  const latestBill = tenant.bills?.[0];

  const rentAmount = latestBill ? Number(latestBill.rentAmount) : Number(tenant.allottedPrice);
  const prevReading = latestBill ? Number(latestBill.prevMeterReading) : Number(tenant.lastMeterReading);
  const currReading = latestBill ? Number(latestBill.currMeterReading) : Number(tenant.lastMeterReading);
  const unitsConsumed = latestBill ? Number(latestBill.unitsConsumed) : 0;
  const electricityRate = latestBill ? Number(latestBill.electricityRatePerUnit) : Number(tenant.electricityRatePerUnit);
  const electricityAmount = latestBill ? Number(latestBill.electricityAmount) : 0;
  const totalDueAmount = latestBill ? Number(latestBill.totalDueAmount) : rentAmount;
  const previousBalance = latestBill ? Number(latestBill.previousBalance) : Number(tenant.currentBalance);

  const pdfBuffer = await generateInvoicePdfBuffer({
    tenantName: tenant.name,
    roomNo: tenant.room?.roomNo || 'Unassigned',
    billingMonth: latestBill?.billingMonth || currentMonthStr,
    rentAmount,
    prevReading,
    currReading,
    unitsConsumed,
    electricityRate,
    electricityAmount,
    totalDueAmount,
    previousBalance,
    finalBalance: Number(tenant.currentBalance),
    generatedDate: currentDate.toLocaleDateString('en-IN'),
  });

  res.setHeader('Content-Type', 'application/pdf');
  res.setHeader('Content-Disposition', `inline; filename="invoice-${tenant.name.replace(/\s+/g, '_')}.pdf"`);
  res.status(200).send(pdfBuffer);
}
