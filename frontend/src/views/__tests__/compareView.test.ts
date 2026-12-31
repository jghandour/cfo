import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { flushPromises, mount } from '@vue/test-utils';
import CompareView from '../plan/CompareView.vue';
import { activePlanView } from '@/stores/navigation';
import { inspectedStressCase, loadPlan } from '@/stores/planStore';
import {
  compareSourceA,
  compareSourceB,
  comparisonResult,
  inspectOptimizerCandidate,
  openOptimizerComparison,
  openStressComparison,
  pinCurrentPlanSnapshot,
  pinnedSnapshot,
  type ProjectionComparison,
} from '@/stores/compareStore';

const STUBS = {
  EChart: { template: '<div class="echart-stub" />' },
};

const SAMPLE_COMPARISON: ProjectionComparison = {
  fundingStatus: 'BOTH_FUNDED',
  baseline: {
    startDate: '2026-01-01',
    retirementStartDate: '2034-01-01',
    lastYear: 2068,
    funded: true,
    amounts: {
      nominal: {
        toHeirs: 4_480_000,
        afterTaxEstate: 4_480_000,
        grossEstate: 5_750_000,
        finalReturnTax: 680_000,
        corporateWindUpTax: 510_000,
        probate: 80_000,
        lifetimeTax: 1_805_000,
        personalTax: 980_000,
        corporateTax: 485_000,
        trustTax: 95_000,
        deathTax: 245_000,
        governmentBenefits: 1_068_000,
        cpp: 620_000,
        oas: 448_000,
        gis: 0,
        lifetimeSpending: 3_920_000,
        shortfall: 0,
        lowestReserve: 325_000,
      },
      real: {
        toHeirs: 4_480_000,
        afterTaxEstate: 4_480_000,
        grossEstate: 5_750_000,
        finalReturnTax: 680_000,
        corporateWindUpTax: 510_000,
        probate: 80_000,
        lifetimeTax: 1_805_000,
        personalTax: 980_000,
        corporateTax: 485_000,
        trustTax: 95_000,
        deathTax: 245_000,
        governmentBenefits: 1_068_000,
        cpp: 620_000,
        oas: 448_000,
        gis: 0,
        lifetimeSpending: 3_920_000,
        shortfall: 0,
        lowestReserve: 325_000,
      },
    },
  },
  comparison: {
    startDate: '2026-01-01',
    retirementStartDate: '2033-01-01',
    lastYear: 2068,
    funded: true,
    amounts: {
      nominal: {
        toHeirs: 4_820_000,
        afterTaxEstate: 4_820_000,
        grossEstate: 5_920_000,
        finalReturnTax: 540_000,
        corporateWindUpTax: 480_000,
        probate: 80_000,
        lifetimeTax: 1_610_000,
        personalTax: 840_000,
        corporateTax: 430_000,
        trustTax: 95_000,
        deathTax: 245_000,
        governmentBenefits: 1_180_000,
        cpp: 718_000,
        oas: 462_000,
        gis: 0,
        lifetimeSpending: 3_920_000,
        shortfall: 0,
        lowestReserve: 410_000,
      },
      real: {
        toHeirs: 4_820_000,
        afterTaxEstate: 4_820_000,
        grossEstate: 5_920_000,
        finalReturnTax: 540_000,
        corporateWindUpTax: 480_000,
        probate: 80_000,
        lifetimeTax: 1_610_000,
        personalTax: 840_000,
        corporateTax: 430_000,
        trustTax: 95_000,
        deathTax: 245_000,
        governmentBenefits: 1_180_000,
        cpp: 718_000,
        oas: 462_000,
        gis: 0,
        lifetimeSpending: 3_920_000,
        shortfall: 0,
        lowestReserve: 410_000,
      },
    },
  },
  deltas: {
    nominal: {
      toHeirs: { amount: 340_000, rate: 0.075893, direction: 'FAVOURABLE' },
      lifetimeTax: { amount: -195_000, rate: -0.108033, direction: 'FAVOURABLE' },
      personalTax: { amount: -140_000, direction: 'FAVOURABLE' },
      corporateTax: { amount: -55_000, direction: 'FAVOURABLE' },
      governmentBenefits: { amount: 112_000, rate: 0.104869, direction: 'FAVOURABLE' },
      cpp: { amount: 98_000, direction: 'FAVOURABLE' },
      oas: { amount: 14_000, direction: 'FAVOURABLE' },
      lifetimeSpending: { amount: 0, rate: 0, direction: 'NEUTRAL' },
      shortfall: { amount: 0, direction: 'NEUTRAL' },
      lowestReserve: { amount: 85_000, direction: 'FAVOURABLE' },
    },
    real: {
      toHeirs: { amount: 340_000, rate: 0.075893, direction: 'FAVOURABLE' },
      lifetimeTax: { amount: -195_000, rate: -0.108033, direction: 'FAVOURABLE' },
      personalTax: { amount: -140_000, direction: 'FAVOURABLE' },
      corporateTax: { amount: -55_000, direction: 'FAVOURABLE' },
      governmentBenefits: { amount: 112_000, rate: 0.104869, direction: 'FAVOURABLE' },
      cpp: { amount: 98_000, direction: 'FAVOURABLE' },
      oas: { amount: 14_000, direction: 'FAVOURABLE' },
      lifetimeSpending: { amount: 0, rate: 0, direction: 'NEUTRAL' },
      shortfall: { amount: 0, direction: 'NEUTRAL' },
      lowestReserve: { amount: 85_000, direction: 'FAVOURABLE' },
    },
  },
  years: [
    {
      year: 2026,
      ages: { alex: 50 },
      fundingStatus: 'BOTH_FUNDED',
      baseline: {
        nominal: { netWorth: 2_140_000, totalTax: 68_400, cumulativeTax: 68_400, income: 245_000, governmentBenefits: 0 },
        real: { netWorth: 2_140_000, totalTax: 68_400, cumulativeTax: 68_400, income: 245_000, governmentBenefits: 0 },
      },
      comparison: {
        nominal: { netWorth: 2_150_000, totalTax: 64_000, cumulativeTax: 64_000, income: 245_000, governmentBenefits: 0 },
        real: { netWorth: 2_150_000, totalTax: 64_000, cumulativeTax: 64_000, income: 245_000, governmentBenefits: 0 },
      },
      deltas: {
        nominal: {
          netWorth: { amount: 10_000, direction: 'FAVOURABLE' },
          totalTax: { amount: -4_400, direction: 'FAVOURABLE' },
          cumulativeTax: { amount: -4_400, direction: 'FAVOURABLE' },
          income: { amount: 0, direction: 'NEUTRAL' },
          governmentBenefits: { amount: 0, direction: 'NEUTRAL' },
        },
        real: {
          netWorth: { amount: 10_000, direction: 'FAVOURABLE' },
          totalTax: { amount: -4_400, direction: 'FAVOURABLE' },
          cumulativeTax: { amount: -4_400, direction: 'FAVOURABLE' },
          income: { amount: 0, direction: 'NEUTRAL' },
          governmentBenefits: { amount: 0, direction: 'NEUTRAL' },
        },
      },
    },
  ],
};

describe('CompareView and compareStore', () => {
  const fetchSpy = vi.fn();

  beforeEach(() => {
    fetchSpy.mockReset();
    fetchSpy.mockImplementation(async (input: RequestInfo | URL) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url.includes('/api/v1/plans')) {
        return new Response(JSON.stringify([]), { status: 200, headers: { 'Content-Type': 'application/json' } });
      }
      if (url.includes('/compare')) {
        return new Response(JSON.stringify(SAMPLE_COMPARISON), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.includes('/api/v1/optimizations/project')) {
        return new Response(JSON.stringify({ summary: { lastYear: 2068 }, years: [] }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      return new Response(JSON.stringify({}), { status: 200, headers: { 'Content-Type': 'application/json' } });
    });
    vi.stubGlobal('fetch', fetchSpy);

    loadPlan({
      name: "Alex & Sam's Plan",
      startDate: '2026-01-01',
      people: [
        {
          _type: 'TAXPAYER',
          id: 'alex',
          name: 'Alex',
          birthDate: '1976-01-01',
          retirementDate: '2041-01-01',
          lifeExpectancy: 90,
        },
      ],
    });
    pinnedSnapshot.value = null;
    compareSourceA.value = { kind: 'current' };
    compareSourceB.value = { kind: 'current' };
    comparisonResult.value = null;
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('opens stress comparison via /api/v1/simulations/stress/compare', async () => {
    await openStressComparison({
      label: 'Crash at retirement',
      stressCase: { _type: 'PRESET', preset: 'CRASH_AT_RETIREMENT' },
    });
    expect(activePlanView.value).toBe('compare');
    expect(fetchSpy).toHaveBeenCalledWith(
      '/api/v1/simulations/stress/compare',
      expect.objectContaining({ method: 'POST' }),
    );
    expect(comparisonResult.value?.fundingStatus).toBe('BOTH_FUNDED');
  });

  it('opens optimizer comparison via /api/v1/optimizations/compare filtering empty choices', async () => {
    await openOptimizerComparison({
      id: 'best',
      label: 'Best plan',
      choices: [
        { _type: 'CPP_START_AGE', personId: 'alex', ages: [70] },
        { _type: 'OAS_START_AGE', personId: 'alex', ages: [] },
      ],
      descriptions: ['Alex CPP: 70'],
    });
    expect(activePlanView.value).toBe('compare');
    const call = fetchSpy.mock.calls.find(([url]) => String(url).includes('/api/v1/optimizations/compare'));
    expect(call).toBeDefined();
    const sent = JSON.parse(String(call?.[1]?.body));
    expect(sent.comparisonChoices).toHaveLength(1);
    expect(sent.comparisonChoices[0]._type).toBe('CPP_START_AGE');
  });

  it('inspects optimizer candidate via /api/v1/optimizations/project', async () => {
    const ok = await inspectOptimizerCandidate({
      label: 'Best plan',
      choices: [{ _type: 'CPP_START_AGE', personId: 'alex', ages: [70] }],
    });
    expect(ok).toBe(true);
    expect(activePlanView.value).toBe('results');
    expect(inspectedStressCase.value?.source).toBe('optimize');
  });

  it('renders CompareView KPI deltas and toggles display mode', async () => {
    pinCurrentPlanSnapshot();
    compareSourceA.value = { kind: 'snapshot' };
    compareSourceB.value = { kind: 'current' };
    comparisonResult.value = SAMPLE_COMPARISON;

    const wrapper = mount(CompareView, { global: { stubs: STUBS } });
    await flushPromises();

    expect(wrapper.text()).toContain('Both funded');
    expect(wrapper.text()).toContain('$4,820,000');
    expect(wrapper.text()).toContain('$340,000');
    expect(wrapper.find('.delta-favourable').exists()).toBe(true);

    const deltaBtn = wrapper.findAll('button').find((b) => b.text().trim() === 'Δ only');
    expect(deltaBtn).toBeDefined();
    await deltaBtn!.trigger('click');
    expect(wrapper.text()).not.toContain('Net worth A');
    expect(wrapper.text()).toContain('Net worth Δ');
    wrapper.unmount();
  });
});
