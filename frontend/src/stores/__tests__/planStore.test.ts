import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  createBlankPlan,
  currentPlan,
  duplicateCurrentPlan,
  isPlanDirty,
  lastForecastedSnapshot,
  loadPlan,
  locateErrorView,
  projectionResult,
  refreshSavedPlans,
  renameCurrentPlan,
  savedPlans,
  serverPlansEnabled,
} from '../planStore';
import { enabledModules } from '../navigation';

describe('planStore and navigation', () => {
  it('maps API validation field paths to the right sidebar views', () => {
    expect(locateErrorView('startDate')).toBe('household');
    expect(locateErrorView('people[0].birthDate')).toBe('household');
    expect(locateErrorView('assumptions.inflationRate')).toBe('rates');
    expect(locateErrorView('incomes[1].amount')).toBe('income');
    expect(locateErrorView('budget.expenses[0].amount')).toBe('spending');
    expect(locateErrorView('accounts[2].ownerId')).toBe('accounts');
    expect(locateErrorView('properties[0].value')).toBe('property');
    expect(locateErrorView('debts[0].balance')).toBe('debts');
    expect(locateErrorView('spousalLoans[0].interestRate')).toBe('debts');
    expect(locateErrorView('corporations[0].taxYearEnd')).toBe('businesses');
    expect(locateErrorView('businesses[0].ownerId')).toBe('businesses');
    expect(locateErrorView('trusts[0].created')).toBe('trusts');
    expect(locateErrorView('lifeInsurance[0].deathBenefit')).toBe('insurance');
    expect(locateErrorView('drawdown.split')).toBe('strategy');
    expect(locateErrorView('stressCases[0].name')).toBe('stress');
  });

  it('auto-enables optional sidebar modules when loading a plan with data', () => {
    enabledModules.property = false;
    enabledModules.businesses = false;
    enabledModules.insurance = false;

    loadPlan({
      name: 'Loaded Plan',
      properties: [{ id: 'home', value: 1_000_000 }],
      corporations: [{ id: 'opco', name: 'OpCo' }],
    });

    expect(enabledModules.property).toBe(true);
    expect(enabledModules.businesses).toBe(true);
    expect(enabledModules.insurance).toBe(false);
  });

  it('tracks dirty state accurately across edits and duplicates/renames cleanly', () => {
    createBlankPlan();
    expect(isPlanDirty.value).toBe(true);

    projectionResult.value = {};
    lastForecastedSnapshot.value = JSON.stringify(currentPlan.value);
    expect(isPlanDirty.value).toBe(false);

    renameCurrentPlan('Retire at 60');
    expect(currentPlan.value.name).toBe('Retire at 60');
    expect(isPlanDirty.value).toBe(true);

    duplicateCurrentPlan();
    expect(currentPlan.value.name).toBe('Retire at 60 (copy)');
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('tracks whether server-side plans are enabled based on /api/v1/plans status', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        new Response(JSON.stringify([]), { status: 200, headers: { 'Content-Type': 'application/json' } }),
      ),
    );
    await refreshSavedPlans();
    expect(serverPlansEnabled.value).toBe(true);
    expect(savedPlans.value).toEqual([]);

    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(new Response(JSON.stringify({ status: 404 }), { status: 404 })),
    );
    await refreshSavedPlans();
    expect(serverPlansEnabled.value).toBe(false);
    expect(savedPlans.value).toEqual([]);
  });
});
