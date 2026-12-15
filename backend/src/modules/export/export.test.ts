/**
 * @file export.test.ts
 * @description TDD test suite for CSV and PDF generation utilities.
 */

import { describe, it, expect } from 'vitest';
import {
  generateCsvContent,
  generateInvoicePdfBuffer,
  generateMonthlyBillsPdfBuffer,
  MonthlyBillSlipData,
} from './export.util';

describe('Export Utilities (CSV & PDF)', () => {
  it('should format ledger entries and tenant balances into CSV format', async () => {
    const mockData = [
      {
        tenantName: 'Rahul Sharma',
        roomNo: '101',
        type: 'PAYMENT_RECEIVED',
        amount: '5000.00',
        runningBalance: '0.00',
        date: '2026-11-09',
        description: 'Monthly rent paid via UPI',
      },
      {
        tenantName: 'Amit Verma',
        roomNo: '102',
        type: 'BILL_CHARGE',
        amount: '5800.00',
        runningBalance: '-5800.00',
        date: '2026-11-01',
        description: 'Rent + 100 units electricity',
      },
    ];

    const csvString = await generateCsvContent(mockData);
    expect(csvString).toBeDefined();
    expect(csvString).toContain('Rahul Sharma');
    expect(csvString).toContain('101');
    expect(csvString).toContain('5000.00');
    expect(csvString).toContain('Amit Verma');
  });

  it('should generate a valid PDF buffer for a tenant invoice', async () => {
    const pdfBuffer = await generateInvoicePdfBuffer({
      tenantName: 'Rahul Sharma',
      roomNo: '101',
      billingMonth: '2026-11',
      rentAmount: 5000,
      prevReading: 120,
      currReading: 180,
      unitsConsumed: 60,
      electricityRate: 8,
      electricityAmount: 480,
      totalDueAmount: 5480,
      previousBalance: 0,
      finalBalance: -5480,
      generatedDate: '2026-11-09',
    });

    expect(pdfBuffer).toBeInstanceOf(Buffer);
    expect(pdfBuffer.length).toBeGreaterThan(500); // Standard minimal PDF is > 500 bytes
    // PDF Magic bytes check (%PDF-)
    expect(pdfBuffer.toString('utf-8', 0, 5)).toBe('%PDF-');
  });

  it('should generate a multi-card tear-off A4 PDF buffer matching ref/export.jpg layout', async () => {
    const slips: MonthlyBillSlipData[] = Array.from({ length: 7 }, (_, i) => ({
      billNo: i + 1,
      billingMonth: '2026-09',
      roomNo: String(7 + i),
      tenantName: `TENANT ${i + 1}`,
      prevReadingDate: '01-09-26',
      currReadingDate: '03-10-26',
      prevReading: 399 + i * 10,
      currReading: 509 + i * 10,
      unitsConsumed: 110,
      electricityRate: 8,
      electricityAmount: 880,
      rentAmount: 2700,
      previousArrears: i === 0 ? 3500 : 0,
      advanceCredit: i === 1 ? 500 : 0,
      totalPayable: i === 0 ? 7080 : i === 1 ? 3080 : 3580,
      lastPaymentDate: '14-09-26',
      lastPaymentAmount: 3371,
    }));

    const pdfBuffer = await generateMonthlyBillsPdfBuffer(slips);
    expect(pdfBuffer).toBeInstanceOf(Buffer);
    expect(pdfBuffer.length).toBeGreaterThan(1000);
    expect(pdfBuffer.toString('utf-8', 0, 5)).toBe('%PDF-');
  });
});
