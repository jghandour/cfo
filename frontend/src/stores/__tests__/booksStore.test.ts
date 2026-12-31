import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { nextTick } from 'vue';
import { currentPlan, loadPlan } from '@/stores/planStore';
import {
  activeCorporationReconciliation,
  activeCorporationTax,
  activeFiscalYear,
  addFiscalYear,
  carryOpeningToPlan,
  complianceResponse,
  createNewBooks,
  currentBooks,
  currentBooksFile,
  deleteSavedBooks,
  gifiResponse,
  openSavedBooks,
  reconcileResponse,
  refreshSavedBooks,
  runCompliance,
  runGifi,
  runReconcile,
  saveCurrentBooks,
  savedBooks,
  serverBooksEnabled,
  type ComplianceResponse,
  type GifiResponse,
  type ReconcileResponse,
} from '@/stores/booksStore';

describe('booksStore', () => {
  beforeEach(() => {
    createNewBooks();
    currentBooks.value.province = 'ON';
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
        const url = typeof input === 'string' ? input : input.toString();
        const method = init?.method ?? 'GET';
        const corpId = currentBooks.value.corporationId;
        if (url === '/api/v1/books' && method === 'GET') {
          return new Response(JSON.stringify([{ file: 'holdco.json', name: 'Alex HoldCo Books' }]), {
            status: 200,
            headers: { 'Content-Type': 'application/json' },
          });
        }
        if (url.startsWith('/api/v1/books/') && method === 'GET') {
          return new Response(
            JSON.stringify({
              name: 'Alex HoldCo Books',
              corporationId: 'holdco',
              corporationName: 'Alex HoldCo Inc.',
              province: 'ON',
              businessNumber: '123456789RC0001',
              fiscalYears: [
                {
                  id: 'fy-2025',
                  label: 'FY 2025',
                  year: 2025,
                  taxYearStart: '2025-01-01',
                  taxYearEnd: '2025-12-31',
                  corporateTaxYear: { id: 'holdco', activeBusinessIncome: 50000 },
                  filed: {},
                },
              ],
            }),
            { status: 200, headers: { 'Content-Type': 'application/json' } },
          );
        }
        if (url.startsWith('/api/v1/books/') && (method === 'PUT' || method === 'DELETE')) {
          return new Response(JSON.stringify({ ok: true }), {
            status: 200,
            headers: { 'Content-Type': 'application/json' },
          });
        }
        if (url === '/api/v1/accounting/reconcile') {
          const payload: ReconcileResponse = {
            calculated: {
              year: 2026,
              corporations: {
                [corpId]: {
                  taxableIncome: 120000,
                  totalTax: 18500,
                },
              },
            },
            reconciliations: {
              [corpId]: {
                comparisons: [
                  {
                    field: 'taxableIncome',
                    form: 'T2',
                    line: '360',
                    calculated: 120000,
                    filed: 120000,
                    difference: 0,
                    matched: true,
                  },
                ],
                linesChecked: 1,
                discrepancyCount: 0,
                matched: true,
                nextOpening: {
                  notional: {
                    nonEligibleRdtoh: 4500,
                    eligibleRdtoh: 1200,
                    cda: 9000,
                    grip: 25000,
                  },
                },
              },
            },
            warnings: [],
          };
          return new Response(JSON.stringify(payload), {
            status: 200,
            headers: { 'Content-Type': 'application/json' },
          });
        }
        if (url === '/api/v1/accounting/compliance') {
          const payload: ComplianceResponse = {
            filings: [
              {
                type: 'T2_RETURN',
                form: 'T2',
                act: 'INCOME_TAX_ACT',
                section: '150(1)(a)',
                due: { dueDate: '2027-06-30', paymentDate: '2027-06-30' },
              },
            ],
            minuteBookEntries: [
              {
                event: 'ANNUAL',
                type: 'ISC_REGISTER_ANNUAL_REVIEW',
                act: 'ONTARIO_BUSINESS_CORPORATIONS_ACT',
                section: '140.2',
                eventDate: '2026-12-31',
                due: { dueDate: '2027-06-30', paymentDate: '2027-06-30' },
              },
            ],
            warnings: [],
          };
          return new Response(JSON.stringify(payload), {
            status: 200,
            headers: { 'Content-Type': 'application/json' },
          });
        }
        if (url === '/api/v1/accounting/gifi') {
          const payload: GifiResponse = {
            schedule100: {
              form: 'T2_SCHEDULE_100',
              assets: [{ code: '1001', bookAmount: 100000, gifiAmount: 100000 }],
              liabilities: [],
              equity: [{ code: '3600', bookAmount: 100000, gifiAmount: 100000 }],
              totalAssets: 100000,
              totalLiabilities: 0,
              totalEquity: 100000,
              totalLiabilitiesAndEquity: 100000,
              roundingAdjustment: 0,
              roundingLineApplied: '3600',
            },
            schedule125: {
              form: 'T2_SCHEDULE_125',
              revenue: [{ code: '8090', bookAmount: 150000, gifiAmount: 150000 }],
              expenses: [{ code: '8860', bookAmount: 50000, gifiAmount: 50000 }],
              incomeTaxes: [],
              totalRevenue: 150000,
              totalExpenses: 50000,
              netIncomeBeforeTaxes: 100000,
              totalIncomeTaxes: 0,
              netIncome: 100000,
            },
            schedule1Reconciliation: {
              schedule1LineA: 100000,
              gifiNetIncome: 100000,
              difference: 0,
              matched: true,
            },
            warnings: [],
          };
          return new Response(JSON.stringify(payload), {
            status: 200,
            headers: { 'Content-Type': 'application/json' },
          });
        }
        return new Response(JSON.stringify({}), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }),
    );
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('runs reconcile, compliance, and gifi endpoints', async () => {
    await runReconcile();
    expect(reconcileResponse.value).not.toBeNull();
    expect(activeCorporationTax.value?.taxableIncome).toBe(120000);
    expect(activeCorporationReconciliation.value?.matched).toBe(true);
    expect(activeCorporationReconciliation.value?.discrepancyCount).toBe(0);

    await runCompliance();
    expect(complianceResponse.value?.filings?.length).toBe(1);
    expect(complianceResponse.value?.minuteBookEntries?.length).toBe(1);

    await runGifi();
    expect(gifiResponse.value?.schedule100?.totalAssets).toBe(100000);
    expect(gifiResponse.value?.schedule125?.netIncome).toBe(100000);
    expect(gifiResponse.value?.schedule1Reconciliation?.matched).toBe(true);
  });

  it('adds next fiscal year, carries nextOpening, and clears stale results', async () => {
    const startYear = activeFiscalYear.value.year;
    await runReconcile();
    addFiscalYear(startYear + 1);
    await nextTick();
    expect(activeFiscalYear.value.year).toBe(startYear + 1);
    expect(activeFiscalYear.value.corporateTaxYear.opening?.notional?.nonEligibleRdtoh).toBe(4500);
    expect(activeFiscalYear.value.corporateTaxYear.opening?.notional?.cda).toBe(9000);
    expect(activeFiscalYear.value.corporateTaxYear.opening?.notional?.grip).toBe(25000);
    expect(reconcileResponse.value).toBeNull();
  });

  it('carries nextOpening only into matching Plan corporation ID', async () => {
    loadPlan({
      name: 'Test Plan',
      startDate: '2026-01-01',
      corporations: [
        {
          id: 'other-corp',
          name: 'Other OpCo',
          province: 'ON',
          shareholders: [],
          accounts: [],
        },
      ],
    });
    await runReconcile();
    const mismatch = carryOpeningToPlan();
    expect(mismatch.carried).toBe(false);

    currentPlan.value.corporations!.push({
      id: currentBooks.value.corporationId,
      name: 'Alex HoldCo',
      province: 'ON',
      shareholders: [],
      accounts: [],
    });
    const outcome = carryOpeningToPlan();
    expect(outcome.carried).toBe(true);
    expect(currentPlan.value.corporations?.[1]?.opening?.notional?.nonEligibleRdtoh).toBe(4500);
    expect(currentPlan.value.corporations?.[1]?.opening?.notional?.eligibleRdtoh).toBe(1200);
  });

  it('lists, opens, saves, and deletes server books files', async () => {
    await refreshSavedBooks();
    expect(serverBooksEnabled.value).toBe(true);
    expect(savedBooks.value).toHaveLength(1);

    await openSavedBooks('holdco.json');
    expect(currentBooksFile.value).toBe('holdco.json');
    expect(currentBooks.value.corporationId).toBe('holdco');
    expect(activeFiscalYear.value.gifi.assets).toEqual([]);
    expect(activeFiscalYear.value.corporateTaxYear.activeBusinessIncome).toBe(50000);
    expect(activeFiscalYear.value.corporateTaxYear.investmentIncome).toBeUndefined();

    await saveCurrentBooks('holdco-2026.json');
    expect(currentBooksFile.value).toBe('holdco-2026.json');

    await deleteSavedBooks('holdco-2026.json');
    expect(currentBooksFile.value).toBeNull();
  });
});
