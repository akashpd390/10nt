/**
 * @file billing.service.ts
 * @module modules/billing
 * @description Pure business-logic helpers for monthly rent roll snapshots,
 * idempotent meter-reading recalculations, tear-off card payable math, and bill status transitions.
 */

export interface RecalculateMeterBillInput {
  rentAmount: number;
  billPrevReading: number;
  oldElectricityAmount: number;
  currReading: number;
  electricityRate: number;
  currentTenantBalance: number;
}

export interface RecalculateMeterBillResult {
  unitsConsumed: number;
  electricityAmount: number;
  electricityDelta: number;
  totalDueAmount: number;
  newTenantBalance: number;
}

export interface CardPayableInput {
  rentAmount: number;
  electricityAmount: number;
  previousSignedBalance: number;
}

export interface CardPayableSummary {
  previousArrears: number;
  advanceCredit: number;
  totalPayable: number;
}

export type BillStatusValue = 'UNPAID' | 'PARTIALLY_PAID' | 'PAID';

/**
 * Recalculates an existing monthly bill's electricity consumption and tenant balance delta.
 * Always anchors consumption on the bill's original `billPrevReading` so same-month
 * re-edits or typo corrections never double-count or credit back prior units.
 *
 * @param input Existing bill parameters and new meter reading.
 * @returns Updated units, electricity charge, delta from prior charge, total bill, and new balance.
 * @throws Error if `currReading` is lower than `billPrevReading`.
 */
export function recalculateMeterBill(input: RecalculateMeterBillInput): RecalculateMeterBillResult {
  if (input.currReading < input.billPrevReading) {
    throw new Error('Current meter reading cannot be lower than previous reading');
  }

  const unitsConsumed = Number((input.currReading - input.billPrevReading).toFixed(2));
  const electricityAmount = Number((unitsConsumed * input.electricityRate).toFixed(2));
  const electricityDelta = Number((electricityAmount - input.oldElectricityAmount).toFixed(2));
  const totalDueAmount = Number((input.rentAmount + electricityAmount).toFixed(2));
  const newTenantBalance = Number((input.currentTenantBalance - electricityDelta).toFixed(2));

  return {
    unitsConsumed,
    electricityAmount,
    electricityDelta,
    totalDueAmount,
    newTenantBalance,
  };
}

/**
 * Computes the physical tear-off slip payable summary from rent, electricity,
 * and the signed balance carried into the billing cycle.
 *
 * @param input Monthly rent, electricity charge, and signed previous balance (<0 arrears, >0 advance).
 * @returns Separated arrears, advance credit, and net total payable (>= 0).
 */
export function computeCardPayableSummary(input: CardPayableInput): CardPayableSummary {
  const previousArrears =
    input.previousSignedBalance < 0 ? Number(Math.abs(input.previousSignedBalance).toFixed(2)) : 0;
  const advanceCredit =
    input.previousSignedBalance > 0 ? Number(input.previousSignedBalance.toFixed(2)) : 0;
  const rawPayable = input.rentAmount + input.electricityAmount + previousArrears - advanceCredit;
  const totalPayable = Number(Math.max(0, rawPayable).toFixed(2));

  return {
    previousArrears,
    advanceCredit,
    totalPayable,
  };
}

/**
 * Determines the monthly bill status after applying a payment against the signed balance.
 *
 * @param newBalance Signed tenant balance after payment.
 * @param amountPaid Amount collected in this transaction.
 * @returns Bill status enum value.
 */
export function resolveBillStatusAfterPayment(newBalance: number, amountPaid: number): BillStatusValue {
  if (newBalance >= 0) {
    return 'PAID';
  }
  if (amountPaid > 0) {
    return 'PARTIALLY_PAID';
  }
  return 'UNPAID';
}

/**
 * Formats a Date or ISO string into `DD-MM-YY` for compact tear-off slips.
 */
export function formatSlipDate(value?: Date | string | null): string {
  if (!value) return '-';
  const d = value instanceof Date ? value : new Date(value);
  if (Number.isNaN(d.getTime())) return '-';
  const day = String(d.getDate()).padStart(2, '0');
  const month = String(d.getMonth() + 1).padStart(2, '0');
  const year = String(d.getFullYear()).slice(-2);
  return `${day}-${month}-${year}`;
}
