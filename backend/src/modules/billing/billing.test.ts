/**
 * @file billing.test.ts
 * @module modules/billing
 * @description TDD unit tests for monthly billing calculations,
 * idempotent rent roll charges, and meter reading updates.
 */

import { describe, it, expect } from 'vitest';
import { calculateBillAmounts } from './ledger.util';
import {
  recalculateMeterBill,
  resolveBillStatusAfterPayment,
  computeCardPayableSummary,
} from './billing.service';

describe('Billing Module Calculations', () => {
  it('correctly calculates units consumed and electricity total', () => {
    const result = calculateBillAmounts({
      rentAmount: 6000,
      prevReading: 120,
      currReading: 155,
      electricityRate: 8.5,
    });

    expect(result.unitsConsumed).toBe(35);
    expect(result.electricityAmount).toBe(297.5);
    expect(result.totalDueAmount).toBe(6297.5);
  });

  it('rejects lower current meter reading than previous reading', () => {
    expect(() => {
      calculateBillAmounts({
        rentAmount: 5000,
        prevReading: 200,
        currReading: 190,
        electricityRate: 8.0,
      });
    }).toThrow('Current meter reading cannot be lower than previous reading');
  });

  it('handles zero unit consumption correctly', () => {
    const result = calculateBillAmounts({
      rentAmount: 7500,
      prevReading: 310,
      currReading: 310,
      electricityRate: 9.0,
    });

    expect(result.unitsConsumed).toBe(0);
    expect(result.electricityAmount).toBe(0);
    expect(result.totalDueAmount).toBe(7500);
  });

  it('anchors meter re-edits on the bill prevMeterReading rather than mutated tenant lastMeterReading', () => {
    // First edit: prev=100, curr=150 @ 8 -> elec=400. Now user fixes typo to 160 in the same month.
    const secondEdit = recalculateMeterBill({
      rentAmount: 2700,
      billPrevReading: 100,
      oldElectricityAmount: 400,
      currReading: 160,
      electricityRate: 8,
      currentTenantBalance: -3100, // -2700 rent - 400 first elec
    });

    expect(secondEdit.unitsConsumed).toBe(60);
    expect(secondEdit.electricityAmount).toBe(480);
    expect(secondEdit.electricityDelta).toBe(80);
    expect(secondEdit.totalDueAmount).toBe(3180);
    expect(secondEdit.newTenantBalance).toBe(-3180);
  });

  it('credits back excess electricity charge when correcting a reading downward within same month', () => {
    // Typo was 160 (elec=480), corrected down to 140 (elec=320) while still >= billPrevReading (100)
    const correction = recalculateMeterBill({
      rentAmount: 2700,
      billPrevReading: 100,
      oldElectricityAmount: 480,
      currReading: 140,
      electricityRate: 8,
      currentTenantBalance: -3180,
    });

    expect(correction.unitsConsumed).toBe(40);
    expect(correction.electricityAmount).toBe(320);
    expect(correction.electricityDelta).toBe(-160);
    expect(correction.newTenantBalance).toBe(-3020);
  });

  it('computes tear-off card payable summary matching physical slip math', () => {
    // Mirrors Sajan Mandal card in ref/export.jpg:
    // Elec 880 + Rent 2700 + Prev Arrears 3500 = 7080
    const arrearsCard = computeCardPayableSummary({
      rentAmount: 2700,
      electricityAmount: 880,
      previousSignedBalance: -3500,
    });
    expect(arrearsCard.previousArrears).toBe(3500);
    expect(arrearsCard.advanceCredit).toBe(0);
    expect(arrearsCard.totalPayable).toBe(7080);

    // Advance credit reduces payable: Rent 4000 + Elec 500 - 1000 advance = 3500
    const advanceCard = computeCardPayableSummary({
      rentAmount: 4000,
      electricityAmount: 500,
      previousSignedBalance: 1000,
    });
    expect(advanceCard.previousArrears).toBe(0);
    expect(advanceCard.advanceCredit).toBe(1000);
    expect(advanceCard.totalPayable).toBe(3500);
  });

  it('transitions bill status accurately after payment', () => {
    expect(resolveBillStatusAfterPayment(-500, 1000)).toBe('PARTIALLY_PAID');
    expect(resolveBillStatusAfterPayment(0, 1500)).toBe('PAID');
    expect(resolveBillStatusAfterPayment(400, 1900)).toBe('PAID');
    expect(resolveBillStatusAfterPayment(-2700, 0)).toBe('UNPAID');
  });
});
