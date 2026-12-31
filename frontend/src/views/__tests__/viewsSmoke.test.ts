import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { flushPromises, mount } from '@vue/test-utils';
import { loadPlan } from '@/stores/planStore';
import type { ComplianceResponse, GifiResponse, ReconcileResponse } from '@/stores/booksStore';

import ResultsView from '../plan/ResultsView.vue';
import HouseholdView from '../plan/HouseholdView.vue';
import IncomeView from '../plan/IncomeView.vue';
import SpendingView from '../plan/SpendingView.vue';
import AccountsView from '../plan/AccountsView.vue';
import PropertyView from '../plan/PropertyView.vue';
import DebtsView from '../plan/DebtsView.vue';
import BusinessesView from '../plan/BusinessesView.vue';
import TrustsView from '../plan/TrustsView.vue';
import InsuranceView from '../plan/InsuranceView.vue';
import RatesView from '../plan/RatesView.vue';
import StrategyView from '../plan/StrategyView.vue';
import StressTestView from '../plan/StressTestView.vue';
import OptimizeView from '../plan/OptimizeView.vue';
import CompareView from '../plan/CompareView.vue';

import PersonalTaxCalcView from '../calculators/PersonalTaxCalcView.vue';
import CppCalcView from '../calculators/CppCalcView.vue';
import OasCalcView from '../calculators/OasCalcView.vue';
import TfsaCalcView from '../calculators/TfsaCalcView.vue';
import FhsaCalcView from '../calculators/FhsaCalcView.vue';
import RespCalcView from '../calculators/RespCalcView.vue';
import PassiveIncomeCalcView from '../calculators/PassiveIncomeCalcView.vue';
import PayrollCalcView from '../calculators/PayrollCalcView.vue';

import BooksReconcileView from '../books/BooksReconcileView.vue';
import BooksFilingsView from '../books/BooksFilingsView.vue';
import BooksMinuteBookView from '../books/BooksMinuteBookView.vue';
import BooksGifiView from '../books/BooksGifiView.vue';

const STUBS = {
  EChart: { template: '<div class="echart-stub" />' },
};

function mockFetchResponse(url: string): unknown {
  if (url.includes('/api/v1/names')) {
    return { provinces: { ON: 'Ontario' }, jurisdictions: { ON: 'Ontario' }, lockedInJurisdictions: { ON: 'Ontario' } };
  }
  if (url.includes('/api/v1/projections/provinces')) {
    return { people: ['ON'], corporations: ['ON'], defaultProvince: 'ON' };
  }
  if (url.includes('/api/v1/personal/registered/withdrawal-limits/jurisdictions')) {
    return { jurisdictions: ['ON'], funds: { ON: ['LIF'] }, defaultJurisdiction: 'ON' };
  }
  if (url.includes('/api/v1/personal/benefit/oas/agreements')) {
    return [];
  }
  if (url.includes('/api/v1/simulations/stress/presets')) {
    return { presets: [] };
  }
  if (url.includes('/api/v1/projections/band-choices')) {
    return { bands: [] };
  }
  if (url.includes('/api/v1/optimizations/options')) {
    return { variables: [] };
  }
  if (url.includes('/api/v1/optimizations/size')) {
    return { combinations: 0, mostRuns: 0, everyCombination: true };
  }
  if (url.includes('/api/v1/budget/summary')) {
    return { expenses: {}, transfers: {}, warnings: [] };
  }
  if (url.includes('/api/v1/projections/input-summary')) {
    return {
      incomes: { annualTotal: 0, oneTimeTotal: 0, annualByPerson: {} },
      accounts: { total: 0, cash: 0, registered: 0, nonRegistered: 0 },
      debts: { total: 0, deductible: 0, nonDeductible: 0, spousalLoans: 0 },
      properties: { total: 0 },
      insurance: { deathBenefitTotal: 0 },
      warnings: [],
    };
  }
  if (url.includes('/years')) {
    return {
      years: [
        { year: 2026, estimated: false, provinces: [{ province: 'ON', estimated: false }] },
        { year: 2027, estimated: true, provinces: [{ province: 'ON', estimated: true }] },
      ],
      defaultProvince: 'ON',
      thisYear: 2026,
    };
  }
  if (url.includes('/api/v1/personal/tax/marginal-rates')) {
    return { bands: [] };
  }
  if (url.includes('/api/v1/sources/')) {
    return {};
  }
  if (url.includes('/api/v1/books')) {
    return [];
  }
  if (url.includes('/api/v1/accounting/reconcile')) {
    const body: ReconcileResponse = {
      calculated: {
        year: 2026,
        corporations: {
          holdco: {
            taxableIncome: 100000,
            totalTax: 15000,
            federal: { total: 9000 },
            partIVTax: 0,
            provincial: { _type: 'ON', total: 6000 },
            payments: { balance: 0, instalmentsPaid: 15000, instalments: [] },
          },
        },
      },
      reconciliations: {
        holdco: {
          comparisons: [
            {
              field: 'totalTax',
              form: 'T2',
              line: '770',
              calculated: 15000,
              filed: 15000,
              difference: 0,
              matched: true,
            },
          ],
          linesChecked: 1,
          discrepancyCount: 0,
          matched: true,
          nextOpening: {
            taxableIncome: 100000,
            federalTax: 9000,
            provincialTax: 6000,
            notional: {
              eligibleRdtoh: 0,
              nonEligibleRdtoh: 0,
              cda: 0,
              grip: 0,
            },
          },
        },
      },
      warnings: [],
    };
    return body;
  }
  if (url.includes('/api/v1/accounting/compliance')) {
    const body: ComplianceResponse = {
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
    return body;
  }
  if (url.includes('/api/v1/accounting/gifi')) {
    const body: GifiResponse = {
      schedule100: {
        form: 'T2_SCHEDULE_100',
        assets: [{ code: '1001', bookAmount: 50000, gifiAmount: 50000 }],
        liabilities: [],
        equity: [{ code: '3600', bookAmount: 50000, gifiAmount: 50000 }],
        totalAssets: 50000,
        totalLiabilities: 0,
        totalEquity: 50000,
        totalLiabilitiesAndEquity: 50000,
        roundingAdjustment: 0,
        roundingLineApplied: '3600',
      },
      schedule125: {
        form: 'T2_SCHEDULE_125',
        revenue: [{ code: '8090', bookAmount: 20000, gifiAmount: 20000 }],
        expenses: [{ code: '8860', bookAmount: 2500, gifiAmount: 2500 }],
        incomeTaxes: [],
        totalRevenue: 20000,
        totalExpenses: 2500,
        netIncomeBeforeTaxes: 17500,
        totalIncomeTaxes: 0,
        netIncome: 17500,
      },
      warnings: [],
    };
    return body;
  }
  return {};
}

describe('UI views smoke mount', () => {
  beforeEach(() => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL) => {
        const url = typeof input === 'string' ? input : input.toString();
        const body = mockFetchResponse(url);
        return new Response(JSON.stringify(body), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }),
    );

    loadPlan({
      name: 'Alex & Sam Plan',
      startDate: '2026-01-01',
      people: [
        {
          _type: 'TAXPAYER',
          id: 'alex',
          name: 'Alex',
          birthDate: '1980-05-15',
          residences: [{ from: '2026-01-01', province: 'ON' }],
          retirementDate: '2045-05-15',
          lifeExpectancy: 90,
        },
      ],
      accounts: [
        {
          _type: 'TFSA',
          id: 'tfsa-alex',
          name: 'Alex TFSA',
          ownerId: 'alex',
          holdings: { _type: 'SUMMARY', balance: 50_000 },
        },
      ],
      incomes: [],
      budget: { ageBasisPersonId: 'alex', expenses: [], transfers: [] },
      properties: [],
      debts: [],
      corporations: [],
      businesses: [],
      trusts: [],
      lifeInsurance: [],
      drawdown: { sources: [{ _type: 'ACCOUNT', accountId: 'tfsa-alex' }] },
      assumptions: { inflationRate: 0.02 },
    });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  const planViews = [
    ['ResultsView', ResultsView],
    ['HouseholdView', HouseholdView],
    ['IncomeView', IncomeView],
    ['SpendingView', SpendingView],
    ['AccountsView', AccountsView],
    ['PropertyView', PropertyView],
    ['DebtsView', DebtsView],
    ['BusinessesView', BusinessesView],
    ['TrustsView', TrustsView],
    ['InsuranceView', InsuranceView],
    ['RatesView', RatesView],
    ['StrategyView', StrategyView],
    ['StressTestView', StressTestView],
    ['OptimizeView', OptimizeView],
    ['CompareView', CompareView],
  ] as const;

  for (const [name, Component] of planViews) {
    it(`mounts Plan view ${name} without error`, async () => {
      const wrapper = mount(Component, { global: { stubs: STUBS } });
      await flushPromises();
      expect(wrapper.html().length).toBeGreaterThan(0);
      wrapper.unmount();
    });
  }

  const calculatorViews = [
    ['PersonalTaxCalcView', PersonalTaxCalcView],
    ['CppCalcView', CppCalcView],
    ['OasCalcView', OasCalcView],
    ['TfsaCalcView', TfsaCalcView],
    ['FhsaCalcView', FhsaCalcView],
    ['RespCalcView', RespCalcView],
    ['PassiveIncomeCalcView', PassiveIncomeCalcView],
    ['PayrollCalcView', PayrollCalcView],
  ] as const;

  for (const [name, Component] of calculatorViews) {
    it(`mounts Calculator view ${name} without error`, async () => {
      const wrapper = mount(Component, { global: { stubs: STUBS } });
      await flushPromises();
      expect(wrapper.html().length).toBeGreaterThan(0);
      wrapper.unmount();
    });
  }

  const booksViews = [
    ['BooksReconcileView', BooksReconcileView, 'Recalculate & compare'],
    ['BooksFilingsView', BooksFilingsView, 'Refresh filings'],
    ['BooksMinuteBookView', BooksMinuteBookView, 'Export CSV'],
    ['BooksGifiView', BooksGifiView, 'Generate GIFI'],
  ] as const;

  for (const [name, Component, expectedAction] of booksViews) {
    it(`mounts Books view ${name} with populated data and header actions`, async () => {
      const wrapper = mount(Component, { global: { stubs: STUBS } });
      await flushPromises();
      expect(wrapper.text()).toContain(expectedAction);
      wrapper.unmount();
    });
  }

  it('renders key Strategy and Optimize controls', async () => {
    const strategy = mount(StrategyView, { global: { stubs: STUBS } });
    await flushPromises();
    expect(strategy.text()).toContain('Drawdown');
    expect(strategy.text()).toContain('Optimize');
    strategy.unmount();

    const optimize = mount(OptimizeView, { global: { stubs: STUBS } });
    await flushPromises();
    expect(optimize.text()).toContain('Decision levers');
    expect(optimize.text()).toContain('Run optimization');
    optimize.unmount();
  });
});
