import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { flushPromises, mount } from '@vue/test-utils';
import {
  currentPlan,
  isPlanDirty,
  lastForecastedSnapshot,
  loadPlan,
  projectionResult,
} from '@/stores/planStore';
import exampleJson from '../../../../src/main/resources/ui/planning/example.json';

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

const STUBS = {
  EChart: { template: '<div class="echart-stub" />' },
};

const EXAMPLE_PLAN = exampleJson as unknown as Parameters<typeof loadPlan>[0];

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
  if (url.includes('/api/v1/simulations/stress/presets')) return { presets: [] };
  if (url.includes('/api/v1/projections/band-choices')) return { bands: [] };
  if (url.includes('/api/v1/optimizations/options')) return { variables: [] };
  if (url.includes('/api/v1/optimizations/size')) {
    return { combinations: 0, mostRuns: 0, everyCombination: true };
  }
  if (url.includes('/api/v1/budget/summary')) return { expenses: {}, transfers: {}, warnings: [] };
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
  if (url.includes('/api/v1/sources/')) return {};
  return {};
}

describe('example.json round-trip fidelity across all 14 Plan views', () => {
  beforeEach(() => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL) => {
        const url = typeof input === 'string' ? input : input.toString();
        return new Response(JSON.stringify(mockFetchResponse(url)), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }),
    );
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
  ] as const;

  it('loads example.json cleanly without dropping or mutating fields', () => {
    loadPlan(EXAMPLE_PLAN);
    expect(currentPlan.value).toEqual(EXAMPLE_PLAN);
  });

  for (const [name, Component] of planViews) {
    it(`mounts ${name} on example.json without mutating the plan or marking it dirty`, async () => {
      loadPlan(EXAMPLE_PLAN);
      const snapshot = JSON.stringify(currentPlan.value);
      projectionResult.value = {};
      lastForecastedSnapshot.value = snapshot;
      expect(isPlanDirty.value).toBe(false);

      const wrapper = mount(Component, { global: { stubs: STUBS } });
      await flushPromises();
      expect(wrapper.html().length).toBeGreaterThan(0);

      expect(JSON.parse(JSON.stringify(currentPlan.value))).toEqual(EXAMPLE_PLAN);
      expect(isPlanDirty.value).toBe(false);
      wrapper.unmount();
    });
  }
});
