/**
 * @file export.util.ts
 * @module modules/export
 * @description Provides utilities to build CSV files, single-tenant PDF invoices,
 * and printable 5-cards-per-page tear-off monthly A4 PDF slips matching ref/export.jpg.
 */

import { stringify } from 'csv-stringify/sync';
import PDFDocument from 'pdfkit';

export interface InvoicePdfData {
  tenantName: string;
  roomNo: string;
  billingMonth: string;
  rentAmount: number;
  prevReading: number;
  currReading: number;
  unitsConsumed: number;
  electricityRate: number;
  electricityAmount: number;
  totalDueAmount: number;
  previousBalance: number;
  finalBalance: number;
  generatedDate: string;
}

export interface MonthlyBillSlipData {
  billNo: number;
  billingMonth: string; // YYYY-MM or display label
  roomNo: string;
  tenantName: string;
  prevReadingDate: string;
  currReadingDate: string;
  prevReading: number;
  currReading: number;
  unitsConsumed: number;
  electricityRate: number;
  electricityAmount: number;
  rentAmount: number;
  previousArrears: number;
  advanceCredit: number;
  totalPayable: number;
  lastPaymentDate: string;
  lastPaymentAmount: number;
}

/**
 * Formats YYYY-MM (e.g. "2026-09") into uppercase month label ("SEPTEMBER 2026").
 */
function formatMonthLabel(billingMonth: string): string {
  const parts = billingMonth.split('-');
  if (parts.length !== 2) return billingMonth.toUpperCase();
  const year = Number(parts[0]);
  const monthIdx = Number(parts[1]) - 1;
  const date = new Date(year, monthIdx, 1);
  if (Number.isNaN(date.getTime())) return billingMonth.toUpperCase();
  const monthName = date.toLocaleString('en-US', { month: 'long' }).toUpperCase();
  return `${monthName} ${year}`;
}

/**
 * Converts array of tabular objects into CSV string.
 * @param records Array of row objects.
 * @returns Formatted CSV text string.
 */
export async function generateCsvContent(records: Record<string, any>[]): Promise<string> {
  if (!records || records.length === 0) {
    return '';
  }

  return stringify(records, {
    header: true,
    columns: Object.keys(records[0]),
  });
}

/**
 * Creates an in-memory PDF invoice using PDFKit for an individual tenant.
 * @param data Invoice parameters including rent, electricity, and signed balances.
 * @returns Buffer containing the rendered PDF document.
 */
export async function generateInvoicePdfBuffer(data: InvoicePdfData): Promise<Buffer> {
  return new Promise((resolve, reject) => {
    try {
      const doc = new PDFDocument({ margin: 40, size: 'A4' });
      const buffers: Buffer[] = [];

      doc.on('data', (chunk) => buffers.push(chunk));
      doc.on('end', () => resolve(Buffer.concat(buffers)));
      doc.on('error', (err) => reject(err));

      doc.fontSize(20).text('10nts - PROPERTY MANAGEMENT', { align: 'center' });
      doc.moveDown(0.3);
      doc.fontSize(12).text('Tenant Monthly Statement & Invoice', { align: 'center' });
      doc.moveDown(1.5);

      doc.fontSize(10);
      doc.text(`Tenant Name: ${data.tenantName}`);
      doc.text(`Room No: ${data.roomNo}`);
      doc.text(`Billing Month: ${data.billingMonth}`);
      doc.text(`Date of Issue: ${data.generatedDate}`);
      doc.moveDown(1);

      doc.strokeColor('#cccccc').lineWidth(1).moveTo(40, doc.y).lineTo(550, doc.y).stroke();
      doc.moveDown(1);

      doc.fontSize(11).text('Charges Breakdown:', { underline: true });
      doc.moveDown(0.5);

      doc.fontSize(10);
      doc.text(`1. Base Monthly Rent: Rs ${data.rentAmount.toFixed(2)}`);
      doc.text(
        `2. Electricity Units: ${data.unitsConsumed} units (Meter: ${data.prevReading} -> ${data.currReading} @ Rs ${data.electricityRate}/unit)`
      );
      doc.text(`   Electricity Charge: Rs ${data.electricityAmount.toFixed(2)}`);
      doc.moveDown(0.5);

      doc.strokeColor('#eeeeee').lineWidth(1).moveTo(40, doc.y).lineTo(550, doc.y).stroke();
      doc.moveDown(0.5);

      doc.fontSize(11).text(`Current Month Total: Rs ${data.totalDueAmount.toFixed(2)}`);
      doc.text(`Previous Balance / Advance: Rs ${data.previousBalance.toFixed(2)}`);
      doc.moveDown(0.5);

      const balanceType =
        data.finalBalance < 0
          ? `Total Due (Arrears): Rs ${Math.abs(data.finalBalance).toFixed(2)}`
          : data.finalBalance > 0
          ? `Advance Credit Remaining: Rs ${data.finalBalance.toFixed(2)}`
          : 'Settled (Rs 0.00)';

      doc.fontSize(12).text(`Net Balance: ${balanceType}`, { underline: true });
      doc.moveDown(2);

      doc.fontSize(9).text('This is a computer generated invoice. No signature required.', { align: 'center' });

      doc.end();
    } catch (err) {
      reject(err);
    }
  });
}

/**
 * Generates an A4 printable PDF containing 5 compact tear-off bill slips per page,
 * modeled directly after the physical slip layout in ref/export.jpg.
 *
 * @param slips Ordered list of monthly tenant bill slips.
 * @returns Buffer containing the multi-page A4 PDF.
 */
export async function generateMonthlyBillsPdfBuffer(slips: MonthlyBillSlipData[]): Promise<Buffer> {
  return new Promise((resolve, reject) => {
    try {
      const doc = new PDFDocument({ margin: 20, size: 'A4' });
      const buffers: Buffer[] = [];

      doc.on('data', (chunk) => buffers.push(chunk));
      doc.on('end', () => resolve(Buffer.concat(buffers)));
      doc.on('error', (err) => reject(err));

      if (slips.length === 0) {
        doc.fontSize(12).text('No active tenant bills found for the selected month.', { align: 'center' });
        doc.end();
        return;
      }

      const pageWidth = 595.28;
      const marginX = 22;
      const cardW = pageWidth - marginX * 2; // ~551pt
      const cardH = 142;
      const cardGap = 14;
      const topStart = 22;
      const cardsPerPage = 5;

      slips.forEach((slip, index) => {
        const slot = index % cardsPerPage;
        if (index > 0 && slot === 0) {
          doc.addPage();
        }

        const x = marginX;
        const y = topStart + slot * (cardH + cardGap);
        drawTearOffBillCard(doc, slip, x, y, cardW, cardH);

        // Tear-off dashed guide line between cards
        if (slot < cardsPerPage - 1 && index < slips.length - 1) {
          const cutY = y + cardH + cardGap / 2;
          doc
            .save()
            .strokeColor('#888888')
            .lineWidth(0.6)
            .dash(4, { space: 4 })
            .moveTo(x, cutY)
            .lineTo(x + cardW, cutY)
            .stroke()
            .restore();
        }
      });

      doc.end();
    } catch (err) {
      reject(err);
    }
  });
}

/**
 * Renders a single bordered tear-off slip card at (x, y) inside the A4 sheet.
 */
function drawTearOffBillCard(
  doc: PDFKit.PDFDocument,
  slip: MonthlyBillSlipData,
  x: number,
  y: number,
  w: number,
  h: number
): void {
  const row1H = 20;
  const row2H = 24;
  const row3H = 22;
  const row4H = 19;
  const row5H = 19;
  const row6H = h - (row1H + row2H + row3H + row4H + row5H); // 38pt

  const monthLabel = formatMonthLabel(slip.billingMonth);

  doc.save();
  doc.strokeColor('#111111').lineWidth(0.9);
  doc.rect(x, y, w, h).stroke();

  // Horizontal dividers
  const y1 = y + row1H;
  const y2 = y1 + row2H;
  const y3 = y2 + row3H;
  const y4 = y3 + row4H;
  const y5 = y4 + row5H;

  [y1, y2, y3, y4, y5].forEach((lineY) => {
    doc.moveTo(x, lineY).lineTo(x + w, lineY).stroke();
  });

  // Row 1: Header bar -> Title | Bill No | Month
  const billNoX = x + 280;
  const monthLabelX = x + 365;
  doc.moveTo(billNoX, y).lineTo(billNoX, y1).stroke();
  doc.moveTo(monthLabelX, y).lineTo(monthLabelX, y1).stroke();

  doc.font('Helvetica-Bold').fontSize(9).fillColor('#000000');
  doc.text('RENT AND ELECTRICITY BILL DETAILS', x + 6, y + 6, { width: 270, align: 'center' });
  doc.text(`BILL No: ${slip.billNo}`, billNoX + 4, y + 6, { width: 80, align: 'center' });
  doc.text(monthLabel, monthLabelX + 4, y + 6, { width: w - (monthLabelX - x) - 8, align: 'center' });

  // Columns for Row 2 & 3 (Room/Tenant | Prev Date | New Date | Prev Read | New Read | Units | Rate | Elec Bill)
  const cols = [135, 58, 58, 56, 56, 48, 52, w - (135 + 58 + 58 + 56 + 56 + 48 + 52)];
  const colStarts: number[] = [];
  let cursor = x;
  cols.forEach((cw, idx) => {
    colStarts.push(cursor);
    if (idx > 0) {
      doc.moveTo(cursor, y1).lineTo(cursor, y3).stroke();
    }
    cursor += cw;
  });

  const headers = ['Room / Tenant', 'Prev Date', 'New Date', 'Prev Read', 'New Read', 'Units', 'Rate/Unit', 'Elec Bill'];
  doc.font('Helvetica-Bold').fontSize(7.5);
  headers.forEach((hdr, i) => {
    const textVal = i === 0 ? `Room No: ${slip.roomNo}` : hdr;
    doc.text(textVal, colStarts[i] + 3, y1 + 8, { width: cols[i] - 6, align: 'center' });
  });

  const values = [
    slip.tenantName.toUpperCase(),
    slip.prevReadingDate,
    slip.currReadingDate,
    slip.prevReading.toFixed(0),
    slip.currReading.toFixed(0),
    slip.unitsConsumed.toFixed(0),
    `x ${slip.electricityRate.toFixed(0)}`,
    `Rs ${slip.electricityAmount.toFixed(0)}`,
  ];
  doc.font('Helvetica').fontSize(8.5);
  values.forEach((val, i) => {
    if (i === 0) doc.font('Helvetica-Bold');
    else doc.font('Helvetica');
    doc.text(val, colStarts[i] + 3, y2 + 7, { width: cols[i] - 6, align: 'center', ellipsis: true });
  });

  // Rows 4-6: Left side = Last Payment & Landlord Note Box; Right side = Rent / Prev Bal / Total Payable
  const splitX = x + 245;
  const amountColX = x + w - 95;
  doc.moveTo(splitX, y3).lineTo(splitX, y + h).stroke();
  doc.moveTo(amountColX, y3).lineTo(amountColX, y + h).stroke();

  // Right summary rows
  doc.font('Helvetica').fontSize(8.5);
  doc.text(`Monthly Room Rent (${monthLabel.split(' ')[0]})`, splitX + 6, y3 + 6, { width: amountColX - splitX - 12 });
  doc.font('Helvetica-Bold').text(`Rs ${slip.rentAmount.toFixed(0)}`, amountColX + 4, y3 + 6, { width: 87, align: 'right' });

  const prevBalLabel =
    slip.advanceCredit > 0
      ? 'Previous Advance Credit (-)'
      : 'Previous Month Balance (Arrears)';
  const prevBalValue =
    slip.advanceCredit > 0
      ? `- Rs ${slip.advanceCredit.toFixed(0)}`
      : `Rs ${slip.previousArrears.toFixed(0)}`;

  doc.font('Helvetica').text(prevBalLabel, splitX + 6, y4 + 6, { width: amountColX - splitX - 12 });
  doc.font('Helvetica-Bold').text(prevBalValue, amountColX + 4, y4 + 6, { width: 87, align: 'right' });

  // Total Payable row (highlighted bold)
  doc.font('Helvetica-Bold').fontSize(9.5);
  doc.text('Total Payable (Rent + Elec + Bal)', splitX + 6, y5 + 13, { width: amountColX - splitX - 12 });
  doc.text(`Rs ${slip.totalPayable.toFixed(0)}`, amountColX + 4, y5 + 13, { width: 87, align: 'right' });

  // Left side: Last Payment info + Landlord Collection Pen Note space
  doc.font('Helvetica').fontSize(8);
  const lastPayText =
    slip.lastPaymentAmount > 0
      ? `Last Paid (${slip.lastPaymentDate}): Rs ${slip.lastPaymentAmount.toFixed(0)}`
      : 'Last Paid: None recorded';
  doc.text(lastPayText, x + 6, y3 + 6, { width: splitX - x - 12 });

  doc.font('Helvetica').fontSize(7.5).fillColor('#444444');
  doc.text('Paid Date: ____________   Amt: ____________', x + 6, y4 + 6, { width: splitX - x - 12 });
  doc.text('Mode: [  ] Cash   [  ] UPI    Sign: _________', x + 6, y5 + 14, { width: splitX - x - 12 });

  doc.restore();
}
