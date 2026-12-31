import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { flushPromises, mount } from '@vue/test-utils';
import { loadPlan, projectionResult, type ProjectionResponse } from '@/stores/planStore';
import { dollarBasis } from '@/stores/theme';
import ResultsView from '../plan/ResultsView.vue';

const STUBS = {
  EChart: {
    props: ['option'],
    template: '<div class="echart-stub" />',
  },
};

function createMockResponse(): ProjectionResponse {
  return {
    summary: {
      startDate: '2026-01-01',
      lastYear: 2030,
      estates: [
        {
          nominal: { afterTaxEstate: 850_000 },
          real: { afterTaxEstate: 780_000 },
        },
      ],
      totals: {
        nominal: {
          income: 420_000,
          spending: 210_000,
          personalTax: 95_000,
          corporateTax: 18_000,
        },
        real: {
          income: 395_000,
          spending: 198_000,
          personalTax: 89_000,
          corporateTax: 17_000,
        },
        dependants: {
          maya: {
            nominal: {
              closing: 68_500,
              closingCash: 4_500,
              closingRegistered: 26_000,
              closingNonRegistered: 38_000,
              deposits: 20_000,
              withdrawals: 3_000,
              growth: 11_200,
              accountIncome: 2_300,
              dividends: 4_200,
              trustDistributions: 1_500,
              hasTrustDistributions: true,
              income: 9_400,
              tax: 650,
            },
            real: {
              closing: 63_000,
              closingCash: 4_100,
              closingRegistered: 24_000,
              closingNonRegistered: 34_900,
              deposits: 19_000,
              withdrawals: 2_800,
              growth: 10_300,
              accountIncome: 2_100,
              dividends: 3_900,
              trustDistributions: 1_400,
              hasTrustDistributions: true,
              income: 8_700,
              tax: 600,
            },
          },
        },
      },
    },
    years: [
      {
        year: 2026,
        funded: true,
        ages: { alex: 46, maya: 16 },
        nominal: {
          income: 120_000,
          spending: 65_000,
          personalTax: 28_000,
          accountBalances: 250_000,
          netWorth: { total: 600_000 },
        },
        real: {
          income: 120_000,
          spending: 65_000,
          personalTax: 28_000,
          accountBalances: 250_000,
          netWorth: { total: 600_000 },
        },
        household: {
          accounts: {
            'maya-tfsa': {
              nominal: {
                type: 'TFSA',
                opening: 5_000,
                deposits: 7_000,
                income: 100,
                growth: 800,
                withdrawals: 0,
                closing: 12_900,
                adjustedCostBase: 0,
              },
              real: {
                type: 'TFSA',
                opening: 5_000,
                deposits: 7_000,
                income: 100,
                growth: 800,
                withdrawals: 0,
                closing: 12_900,
                adjustedCostBase: 0,
              },
            },
            'maya-intrust': {
              nominal: {
                type: 'NON_REGISTERED',
                opening: 15_000,
                deposits: 3_000,
                income: 500,
                growth: 1_200,
                withdrawals: 0,
                closing: 19_700,
                adjustedCostBase: 18_000,
              },
              real: {
                type: 'NON_REGISTERED',
                opening: 15_000,
                deposits: 3_000,
                income: 500,
                growth: 1_200,
                withdrawals: 0,
                closing: 19_700,
                adjustedCostBase: 18_000,
              },
            },
            'family-resp': {
              nominal: {
                type: 'RESP',
                opening: 25_000,
                deposits: 2_500,
                income: 400,
                growth: 1_500,
                withdrawals: 0,
                closing: 29_400,
                adjustedCostBase: 0,
              },
              real: {
                type: 'RESP',
                opening: 25_000,
                deposits: 2_500,
                income: 400,
                growth: 1_500,
                withdrawals: 0,
                closing: 29_400,
                adjustedCostBase: 0,
              },
            },
          },
          dependants: {
            maya: {
              nominal: {
                opening: 20_000,
                deposits: 10_000,
                withdrawals: 0,
                growth: 2_000,
                accountIncome: 600,
                dividends: 800,
                trustDistributions: 500,
                totalDistributions: 1_300,
                income: 1_900,
                tax: 0,
                cash: 1_500,
                registered: 12_900,
                nonRegistered: 19_700,
                closing: 34_100,
              },
              real: {
                opening: 20_000,
                deposits: 10_000,
                withdrawals: 0,
                growth: 2_000,
                accountIncome: 600,
                dividends: 800,
                trustDistributions: 500,
                totalDistributions: 1_300,
                income: 1_900,
                tax: 0,
                cash: 1_500,
                registered: 12_900,
                nonRegistered: 19_700,
                closing: 34_100,
              },
            },
          },
          dependantTaxes: {
            maya: {
              nominal: {
                totalIncome: 1_900,
                taxableIncome: 1_900,
                netFederalTax: 0,
                provincial: { _type: 'ON', total: 0 },
                totalTax: 0,
              },
              real: {
                totalIncome: 1_900,
                taxableIncome: 1_900,
                netFederalTax: 0,
                provincial: { _type: 'ON', total: 0 },
                totalTax: 0,
              },
            },
          },
          dividends: {
            maya: {
              nominal: { eligible: 500, nonEligible: 200, capital: 100, total: 800 },
              real: { eligible: 500, nonEligible: 200, capital: 100, total: 800 },
            },
          },
        },
      },
      {
        year: 2028,
        funded: true,
        ages: { alex: 48, maya: 18 },
        nominal: {
          income: 140_000,
          spending: 70_000,
          personalTax: 32_000,
          accountBalances: 340_000,
          netWorth: { total: 720_000 },
        },
        real: {
          income: 132_000,
          spending: 66_000,
          personalTax: 30_000,
          accountBalances: 320_000,
          netWorth: { total: 680_000 },
        },
        household: {
          accounts: {
            'maya-tfsa': {
              nominal: {
                type: 'TFSA',
                opening: 12_900,
                deposits: 7_000,
                income: 200,
                growth: 1_900,
                withdrawals: 0,
                closing: 22_000,
                adjustedCostBase: 0,
              },
              real: {
                type: 'TFSA',
                opening: 12_900,
                deposits: 7_000,
                income: 200,
                growth: 1_900,
                withdrawals: 0,
                closing: 22_000,
                adjustedCostBase: 0,
              },
            },
            'maya-intrust': {
              nominal: {
                type: 'NON_REGISTERED',
                opening: 19_700,
                deposits: 2_000,
                income: 700,
                growth: 3_100,
                withdrawals: 1_000,
                closing: 24_500,
                adjustedCostBase: 19_500,
              },
              real: {
                type: 'NON_REGISTERED',
                opening: 19_700,
                deposits: 2_000,
                income: 700,
                growth: 3_100,
                withdrawals: 1_000,
                closing: 24_500,
                adjustedCostBase: 19_500,
              },
            },
            'family-resp': {
              nominal: {
                type: 'RESP',
                opening: 29_400,
                deposits: 0,
                income: 500,
                growth: 2_100,
                withdrawals: 4_000,
                closing: 28_000,
                adjustedCostBase: 0,
              },
              real: {
                type: 'RESP',
                opening: 29_400,
                deposits: 0,
                income: 500,
                growth: 2_100,
                withdrawals: 4_000,
                closing: 28_000,
                adjustedCostBase: 0,
              },
            },
          },
          dependants: {
            maya: {
              nominal: {
                opening: 34_100,
                deposits: 6_000,
                withdrawals: 1_000,
                growth: 4_200,
                accountIncome: 700,
                dividends: 1_400,
                trustDistributions: 400,
                totalDistributions: 1_800,
                income: 3_000,
                tax: 200,
                cash: 3_000,
                registered: 22_000,
                nonRegistered: 24_500,
                closing: 49_500,
              },
              real: {
                opening: 34_100,
                deposits: 6_000,
                withdrawals: 1_000,
                growth: 4_200,
                accountIncome: 700,
                dividends: 1_400,
                trustDistributions: 400,
                totalDistributions: 1_800,
                income: 3_000,
                tax: 200,
                cash: 3_000,
                registered: 22_000,
                nonRegistered: 24_500,
                closing: 49_500,
              },
            },
          },
          dependantTaxes: {
            maya: {
              nominal: {
                totalIncome: 3_000,
                taxableIncome: 2_800,
                netFederalTax: 120,
                provincial: { _type: 'ON', total: 80 },
                totalTax: 200,
              },
              real: {
                totalIncome: 2_900,
                taxableIncome: 2_700,
                netFederalTax: 115,
                provincial: { _type: 'ON', total: 75 },
                totalTax: 190,
              },
            },
          },
          dividends: {
            maya: {
              nominal: { eligible: 900, nonEligible: 350, capital: 150, total: 1_400 },
              real: { eligible: 850, nonEligible: 325, capital: 140, total: 1_315 },
            },
          },
        },
      },
      {
        year: 2030,
        funded: true,
        ages: { alex: 50, maya: 20 },
        nominal: {
          income: 160_000,
          spending: 75_000,
          personalTax: 35_000,
          accountBalances: 410_000,
          netWorth: { total: 850_000 },
        },
        real: {
          income: 143_000,
          spending: 67_000,
          personalTax: 31_000,
          accountBalances: 370_000,
          netWorth: { total: 780_000 },
        },
        household: {
          accounts: {
            'maya-tfsa': {
              nominal: {
                type: 'TFSA',
                opening: 22_000,
                deposits: 2_000,
                income: 300,
                growth: 1_700,
                withdrawals: 0,
                closing: 26_000,
                adjustedCostBase: 0,
              },
              real: {
                type: 'TFSA',
                opening: 22_000,
                deposits: 2_000,
                income: 300,
                growth: 1_700,
                withdrawals: 0,
                closing: 26_000,
                adjustedCostBase: 0,
              },
            },
            'maya-intrust': {
              nominal: {
                type: 'NON_REGISTERED',
                opening: 24_500,
                deposits: 4_000,
                income: 1_000,
                growth: 10_500,
                withdrawals: 2_000,
                closing: 38_000,
                adjustedCostBase: 22_500,
              },
              real: {
                type: 'NON_REGISTERED',
                opening: 24_500,
                deposits: 4_000,
                income: 1_000,
                growth: 10_500,
                withdrawals: 2_000,
                closing: 38_000,
                adjustedCostBase: 22_500,
              },
            },
            'family-resp': {
              nominal: {
                type: 'RESP',
                opening: 28_000,
                deposits: 0,
                income: 400,
                growth: 1_600,
                withdrawals: 10_000,
                closing: 20_000,
                adjustedCostBase: 0,
              },
              real: {
                type: 'RESP',
                opening: 28_000,
                deposits: 0,
                income: 400,
                growth: 1_600,
                withdrawals: 10_000,
                closing: 20_000,
                adjustedCostBase: 0,
              },
            },
          },
          dependants: {
            maya: {
              nominal: {
                opening: 49_500,
                deposits: 4_000,
                withdrawals: 2_000,
                growth: 5_000,
                accountIncome: 1_000,
                dividends: 2_000,
                trustDistributions: 600,
                totalDistributions: 2_600,
                income: 4_500,
                tax: 450,
                cash: 4_500,
                registered: 26_000,
                nonRegistered: 38_000,
                closing: 68_500,
              },
              real: {
                opening: 49_500,
                deposits: 4_000,
                withdrawals: 2_000,
                growth: 5_000,
                accountIncome: 1_000,
                dividends: 2_000,
                trustDistributions: 600,
                totalDistributions: 2_600,
                income: 4_500,
                tax: 450,
                cash: 4_500,
                registered: 26_000,
                nonRegistered: 38_000,
                closing: 63_000,
              },
            },
          },
          dependantTaxes: {
            maya: {
              nominal: {
                totalIncome: 4_500,
                taxableIncome: 4_100,
                netFederalTax: 270,
                provincial: { _type: 'ON', total: 180 },
                totalTax: 450,
              },
              real: {
                totalIncome: 4_150,
                taxableIncome: 3_800,
                netFederalTax: 250,
                provincial: { _type: 'ON', total: 165 },
                totalTax: 415,
              },
            },
          },
          dividends: {
            maya: {
              nominal: { eligible: 1_200, nonEligible: 550, capital: 250, total: 2_000 },
              real: { eligible: 1_100, nonEligible: 500, capital: 230, total: 1_830 },
            },
          },
        },
      },
    ],
  };
}

describe('ResultsView dependant drill-down', () => {
  beforeEach(() => {
    dollarBasis.value = 'nominal';
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => new Response(JSON.stringify({}), { status: 200, headers: { 'Content-Type': 'application/json' } })),
    );

    loadPlan({
      name: 'Family Plan',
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
        {
          _type: 'DEPENDANT',
          id: 'maya',
          name: 'Maya',
          type: 'CHILD',
          birthDate: '2010-06-15',
        },
      ],
      accounts: [
        {
          _type: 'TFSA',
          id: 'maya-tfsa',
          name: 'Maya TFSA',
          ownerId: 'maya',
          holdings: { _type: 'SUMMARY', balance: 5_000 },
        },
        {
          _type: 'NON_REGISTERED',
          id: 'maya-intrust',
          name: 'Maya In-Trust',
          ownerId: 'maya',
          holdings: { _type: 'SUMMARY', balance: 15_000 },
        },
        {
          _type: 'RESP',
          id: 'family-resp',
          name: 'Family RESP',
          ownerId: 'alex',
          beneficiaryIds: ['maya'],
          holdings: { _type: 'SUMMARY', balance: 25_000 },
        },
      ],
      corporations: [
        {
          id: 'holdco',
          name: 'HoldCo',
          shareClasses: [
            { _type: 'COMMON', id: 'class-b', name: 'Class B Common' },
          ],
          shareholders: [
            {
              holderId: 'maya',
              holdings: [{ shareClassId: 'class-b', shares: 100 }],
            },
          ],
        },
      ],
      incomes: [],
      budget: { ageBasisPersonId: 'alex', expenses: [], transfers: [] },
      properties: [],
      debts: [],
      businesses: [],
      trusts: [],
      lifeInsurance: [],
      drawdown: { sources: [{ _type: 'ACCOUNT', accountId: 'maya-tfsa' }] },
      assumptions: { inflationRate: 0.02 },
    });

    projectionResult.value = createMockResponse();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('switches between household and dependant scopes with a single tab bar', async () => {
    const wrapper = mount(ResultsView, { global: { stubs: STUBS } });
    await flushPromises();

    // Scope switcher renders both Household and Maya with Maya's closing balance.
    const scopeButtons = wrapper.findAll('.scope-card');
    expect(scopeButtons).toHaveLength(2);
    expect(scopeButtons[0].text()).toContain('Household');
    expect(scopeButtons[1].text()).toContain('Maya');
    expect(scopeButtons[1].text()).toContain('Child · Age 16 → 20');
    expect(scopeButtons[1].text()).toContain('$68,500');

    // Single tab bar on Household scope.
    expect(wrapper.findAll('[role="tablist"]')).toHaveLength(1);
    const householdTabs = wrapper.findAll('[role="tab"]').map((b) => b.text());
    expect(householdTabs).toEqual(['Overview', 'Years', 'Spending', 'Room', 'Accounts', 'Businesses', 'Estate']);

    // Click Maya scope card.
    await scopeButtons[1].trigger('click');
    await flushPromises();

    expect(wrapper.findAll('[role="tablist"]')).toHaveLength(1);
    const dependantTabs = wrapper.findAll('[role="tab"]').map((b) => b.text());
    expect(dependantTabs).toEqual(['Overview', 'Years', 'Accounts', 'Tax & Dividends']);

    // Verify KPIs, accounts chart, accounts, RESP beneficiary row, and corporate shareholdings on Overview.
    const text = wrapper.text();
    expect(text).toContain('$68,500');
    expect(text).toContain('$20,000');
    expect(text).toContain('$4,200');
    expect(text).toContain('Trust: $1,500');
    expect(text).toContain('$650');
    expect(text).toContain('Total income: $9,400');
    expect(text).toContain("Maya's accounts over time");
    expect(wrapper.findAll('.echart-stub')).toHaveLength(1);
    expect(text).toContain('Maya TFSA');
    expect(text).toContain('Maya In-Trust');
    expect(text).toContain('Family RESP');
    expect(text).toContain('RESP (beneficiary)');
    expect(text).toContain('HoldCo');
    expect(text).toContain('Class B Common');

    // Switch to Accounts tab and verify Year × Account closing-balance grid (growth over time) + Export CSV.
    await wrapper.findAll('[role="tab"]').find((b) => b.text() === 'Accounts')!.trigger('click');
    await flushPromises();
    expect(wrapper.find('#dependant-account-year').exists()).toBe(false);
    expect(wrapper.text()).toContain('Export CSV');
    expect(wrapper.text()).toContain('Total owned');
    expect(wrapper.findAll('tbody tr')).toHaveLength(3);
    const accBody = wrapper.find('tbody').text();
    expect(accBody).toContain('2026');
    expect(accBody).toContain('$12,900');
    expect(accBody).toContain('$19,700');
    expect(accBody).toContain('$29,400');
    expect(accBody).toContain('$34,100');
    expect(accBody).toContain('2030');
    expect(accBody).toContain('$26,000');
    expect(accBody).toContain('$38,000');
    expect(accBody).toContain('$20,000');
    expect(accBody).toContain('$68,500');

    // Switch to Years tab and verify cash flow chart, age filter pills, and milestone badges.
    await wrapper.findAll('[role="tab"]').find((b) => b.text() === 'Years')!.trigger('click');
    await flushPromises();
    expect(wrapper.text()).toContain('Annual cash flows & tax');
    expect(wrapper.findAll('.echart-stub')).toHaveLength(1);
    expect(wrapper.findAll('tbody tr')).toHaveLength(3);
    expect(wrapper.text()).toContain('Age 18');
    expect(wrapper.text()).toContain('Plan end');
    expect(wrapper.text()).toContain('Export CSV');

    await wrapper.findAll('.pill-btn').find((b) => b.text() === 'Under 18')!.trigger('click');
    await flushPromises();
    expect(wrapper.findAll('tbody tr')).toHaveLength(1);
    expect(wrapper.find('tbody').text()).toContain('2026');

    await wrapper.findAll('.pill-btn').find((b) => b.text() === '18+ Adult')!.trigger('click');
    await flushPromises();
    expect(wrapper.findAll('tbody tr')).toHaveLength(2);
    expect(wrapper.find('tbody').text()).toContain('2028');
    expect(wrapper.find('tbody').text()).toContain('2030');

    // Switch to Tax & Dividends tab and verify personal tax rows + Export CSV.
    await wrapper.findAll('[role="tab"]').find((b) => b.text() === 'Tax & Dividends')!.trigger('click');
    await flushPromises();
    expect(wrapper.text()).toContain('Export CSV');
    const taxBody = wrapper.find('tbody').text();
    expect(taxBody).toContain('$4,500');
    expect(taxBody).toContain('$4,100');
    expect(taxBody).toContain('$1,200');
    expect(taxBody).toContain('$550');
    expect(taxBody).toContain('$250');
    expect(taxBody).toContain('$270');
    expect(taxBody).toContain('$180');
    expect(taxBody).toContain('$450');

    // Switch back to Household scope and verify household tabs are restored.
    await wrapper.findAll('.scope-card')[0].trigger('click');
    await flushPromises();
    expect(wrapper.findAll('[role="tab"]').map((b) => b.text())).toEqual([
      'Overview',
      'Years',
      'Spending',
      'Room',
      'Accounts',
      'Businesses',
      'Estate',
    ]);

    // Switching to Maya and reloading the plan (bumping planVersion) resets scope to Household.
    await wrapper.findAll('.scope-card')[1].trigger('click');
    await flushPromises();
    expect(wrapper.findAll('.scope-card')[1].attributes('aria-pressed')).toBe('true');
    loadPlan({
      name: 'Family Plan Reloaded',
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
        {
          _type: 'DEPENDANT',
          id: 'maya',
          name: 'Maya',
          type: 'CHILD',
          birthDate: '2010-06-15',
        },
      ],
      accounts: [],
      incomes: [],
      budget: { ageBasisPersonId: 'alex', expenses: [], transfers: [] },
      properties: [],
      debts: [],
      corporations: [],
      businesses: [],
      trusts: [],
      lifeInsurance: [],
      drawdown: { sources: [] },
      assumptions: { inflationRate: 0.02 },
    });
    projectionResult.value = createMockResponse();
    await flushPromises();
    expect(wrapper.findAll('.scope-card')[0].attributes('aria-pressed')).toBe('true');
    expect(wrapper.findAll('[role="tab"]').map((b) => b.text())).toEqual([
      'Overview',
      'Years',
      'Spending',
      'Room',
      'Accounts',
      'Businesses',
      'Estate',
    ]);

    wrapper.unmount();
  });
});
