import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { flushPromises, mount } from '@vue/test-utils';
import ResultsView from '../plan/ResultsView.vue';
import StressTestView from '../plan/StressTestView.vue';
import { activePlanView } from '@/stores/navigation';
import {
  currentPlan,
  inspectedStressCase,
  isStressStale,
  loadPlan,
  projectionResult,
  renameCurrentPlan,
  selectedStressPresets,
  stressPresets,
  stressResult,
} from '@/stores/planStore';

const STUBS = {
  EChart: { template: '<div class="echart-stub" />' },
};

const MOCK_STRESS_RESPONSE = {
  plan: {
    funded: true,
    lastYear: 2070,
    lowestReserve: 180_000,
    unsettled: [],
    amounts: {
      nominal: { toHeirs: 2_000_000, shortfall: 0 },
      real: { toHeirs: 1_500_000, shortfall: 0 },
    },
  },
  summary: {
    funded: 1,
    shortRuns: [1],
    worst: { nominal: 1, real: 1 },
  },
  cases: [
    {
      stressCase: { _type: 'PRESET', preset: 'CRASH_AT_RETIREMENT' },
      outcome: {
        funded: true,
        lastYear: 2070,
        lowestReserve: 95_000,
        unsettled: [],
        amounts: {
          nominal: { toHeirs: 1_700_000, toHeirsChange: -300_000, shortfall: 0 },
          real: { toHeirs: 1_300_000, toHeirsChange: -200_000, shortfall: 0 },
        },
      },
    },
    {
      stressCase: { _type: 'PRESET', preset: 'HIGH_INFLATION' },
      outcome: {
        funded: false,
        firstShortfallYear: 2058,
        firstHouseholdShortfallYear: 2058,
        firstCorporateShortfallYear: 2060,
        lastYear: 2070,
        lowestReserve: 0,
        unsettled: [{ code: 'SOLVER_UNSETTLED', year: 2059, message: 'Could not converge' }],
        amounts: {
          nominal: { toHeirs: 900_000, toHeirsChange: -1_100_000, shortfall: 45_000 },
          real: { toHeirs: 650_000, toHeirsChange: -850_000, shortfall: 32_000 },
        },
      },
    },
  ],
};

const MOCK_STRESSED_PROJECTION = {
  summary: {
    startDate: '2026-01-01',
    lastYear: 2070,
    totals: { firstShortfallYear: 2058 },
    milestones: [
      {
        type: 'END_OF_PLAN',
        date: '2070-12-31',
        nominal: { total: 900_000, afterTaxEstate: 900_000, toHeirs: 900_000 },
        real: { total: 650_000, afterTaxEstate: 650_000, toHeirs: 650_000 },
      },
    ],
  },
  years: [],
};

describe('Shared Stress Test state across ResultsView and StressTestView', () => {
  beforeEach(() => {
    selectedStressPresets.value = null;
    stressPresets.value = [];
    loadPlan({
      name: 'Alex Plan',
      startDate: '2026-01-01',
      people: [
        {
          _type: 'TAXPAYER',
          id: 'alex',
          name: 'Alex',
          birthDate: '1980-01-01',
          residences: [{ from: '2026-01-01', province: 'ON' }],
          retirementDate: '2045-01-01',
          lifeExpectancy: 90,
        },
      ],
    });
    projectionResult.value = {
      summary: {
        startDate: '2026-01-01',
        lastYear: 2070,
        totals: {},
        milestones: [
          {
            type: 'TODAY',
            date: '2026-01-01',
            nominal: { total: 1_200_000 },
            real: { total: 1_200_000 },
          },
          {
            type: 'RETIREMENT',
            date: '2045-01-01',
            ages: { alex: 65 },
            nominal: { total: 3_400_000 },
            real: { total: 2_300_000 },
          },
          {
            type: 'END_OF_PLAN',
            date: '2070-12-31',
            nominal: { total: 4_100_000, afterTaxEstate: 3_100_000, familyShares: 400_000, hasFamilyShares: true, toHeirs: 3_500_000 },
            real: { total: 2_000_000, afterTaxEstate: 1_500_000, familyShares: 200_000, hasFamilyShares: true, toHeirs: 1_700_000 },
          },
        ],
      },
      years: [],
    };

    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL) => {
        const url = typeof input === 'string' ? input : input.toString();
        if (url.includes('/api/v1/simulations/stress/presets')) {
          return new Response(
            JSON.stringify({
              presets: [
                { preset: 'CRASH_AT_RETIREMENT', stressCase: { _type: 'PRESET', preset: 'CRASH_AT_RETIREMENT' } },
                { preset: 'HIGH_INFLATION', stressCase: { _type: 'PRESET', preset: 'HIGH_INFLATION' } },
                { preset: 'HISTORICAL', stressCase: { _type: 'HISTORICAL', from: 'START' } },
              ],
            }),
            { status: 200, headers: { 'Content-Type': 'application/json' } },
          );
        }
        if (url.includes('/api/v1/simulations/stress/project')) {
          return new Response(JSON.stringify(MOCK_STRESSED_PROJECTION), {
            status: 200,
            headers: { 'Content-Type': 'application/json' },
          });
        }
        if (url.includes('/api/v1/simulations/stress')) {
          return new Response(JSON.stringify(MOCK_STRESS_RESPONSE), {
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

  it('links from ResultsView to StressTestView, shows failure details in inspector, and inspects a case in ResultsView', async () => {
    const results = mount(ResultsView, { global: { stubs: STUBS } });
    await flushPromises();

    expect(results.text()).toContain('Today net worth');
    expect(results.text()).toContain('$1,200,000');
    expect(results.text()).toContain('Retirement net worth');
    expect(results.text()).toContain('$3,400,000');
    expect(results.text()).toContain('After-tax estate');
    expect(results.text()).toContain('$3,100,000');
    expect(results.text()).toContain('Family shares & trusts');
    expect(results.text()).toContain('$400,000');
    expect(results.text()).toContain('$3,500,000');

    // Overview links to Stress Test and Optimize from the hero footer
    expect(results.text()).not.toContain('Stress test presets');
    const heroLinks = results.findAll('.hero-actions button.stress-hero-pill');
    expect(heroLinks).toHaveLength(2);
    await heroLinks[1]!.trigger('click');
    expect(activePlanView.value).toBe('optimize');
    await heroLinks[0]!.trigger('click');
    expect(activePlanView.value).toBe('stress');
    results.unmount();

    // Run stress cases on StressTestView
    const stress = mount(StressTestView, { global: { stubs: STUBS } });
    await flushPromises();
    expect(selectedStressPresets.value).toEqual(['CRASH_AT_RETIREMENT', 'HIGH_INFLATION', 'HISTORICAL']);

    const runBtn = stress.findAll('button').find((b) => b.text().includes('Run stress cases'));
    expect(runBtn).toBeDefined();
    await runBtn!.trigger('click');
    await flushPromises();

    expect(stressResult.value?.cases?.length).toBe(2);
    expect(isStressStale.value).toBe(false);

    // Click the failing High inflation row to open the inspector with failure breakdown
    const failingRow = stress.findAll('tbody tr').find((tr) => tr.text().includes('High inflation'));
    expect(failingRow).toBeDefined();
    await failingRow!.trigger('click');
    await flushPromises();

    expect(stress.text()).toContain('Why it failed');
    expect(stress.text()).toContain('Household shortfall starts');
    expect(stress.text()).toContain('Corporate shortfall starts');
    expect(stress.text()).toContain('Could not converge');
    expect(stress.text()).toContain('Lowest liquid reserve (real)');

    // Inspect year-by-year in ResultsView
    const inspectBtn = stress.findAll('button').find((b) => b.text().includes('Inspect year-by-year in Results'));
    expect(inspectBtn).toBeDefined();
    await inspectBtn!.trigger('click');
    await flushPromises();

    expect(activePlanView.value).toBe('results');
    expect(inspectedStressCase.value?.label).toBe('High inflation');
    stress.unmount();

    // ResultsView shows stressed projection banner and returns to baseline on click
    const stressedResults = mount(ResultsView, { global: { stubs: STUBS } });
    await flushPromises();
    expect(stressedResults.text()).toContain('Viewing stress case: High inflation');
    expect(stressedResults.text()).toContain('Shortfall starting in 2058');

    const returnBtn = stressedResults.findAll('button').find((b) => b.text().includes('Return to baseline'));
    expect(returnBtn).toBeDefined();
    await returnBtn!.trigger('click');
    await flushPromises();
    expect(inspectedStressCase.value).toBeNull();
    expect(stressedResults.text()).toContain('Stress test: 1 of 2 funded');
    stressedResults.unmount();

    // Editing the plan marks stress results stale and shows the banner in StressTestView
    renameCurrentPlan('Alex Plan Updated');
    expect(isStressStale.value).toBe(true);

    const staleStress = mount(StressTestView, { global: { stubs: STUBS } });
    await flushPromises();
    expect(staleStress.text()).toContain('Baseline plan inputs changed since these stress cases were last run');
    expect(staleStress.text()).toContain('Re-run now');
    staleStress.unmount();

    // Loading a new plan clears shared stressResult
    loadPlan({ ...currentPlan.value, name: 'Different Plan' });
    expect(stressResult.value).toBeNull();
    expect(isStressStale.value).toBe(false);
  });
});
