import { computed, ref, watch } from 'vue';
import { ApiError, deleteJson, getJson, postJson, putJson, type ProblemDetail } from '@/api/client';
import type { components } from '@/api/schema';
import { enumLabel } from '@/lib/format';
import { syncModulesFromPlan, type PlanViewId } from './navigation';

export type ProjectionRequest = components['schemas']['ProjectionRequest'];
export type ProjectionResponse = components['schemas']['ProjectionEngine.ProjectionResponse'];
export type PlanInputSummary = components['schemas']['PlanInputSummarizer.PlanInputSummary'];
export type PlanInputSummaryRequest = components['schemas']['PlanInputSummarizer.PlanInputSummaryRequest'];
export type StressResponse = components['schemas']['StressEngine.StressResponse'];
export type StressCase = components['schemas']['StressCase'];
export type StressPreset = components['schemas']['StressEngine.Preset'];
export type StressPresetsResponse = components['schemas']['StressEngine.PresetsResponse'];

export const STRESS_PRESET_LABELS: Record<string, string> = {
  CRASH_AT_RETIREMENT: 'Crash at retirement',
  CRASH_NOW: 'Crash now',
  LOST_DECADE: 'Lost decade',
  HIGH_INFLATION: 'High inflation',
  STAGFLATION: 'Stagflation',
  HISTORICAL: 'Historical markets',
  LONGEVITY: 'Longevity',
  EARLY_DEATH: 'Early death',
  CAPITAL_GAINS_TWO_THIRDS: 'Capital gains inclusion (2/3)',
};

export interface SavedPlanSummary {
  file: string;
  name?: string | null;
}

const PLAN_STORAGE_KEY = 'cfo-current-plan';

export const currentPlan = ref<Partial<ProjectionRequest>>({
  name: "Alex & Sam's Plan",
  startDate: new Date().toISOString().slice(0, 10),
});

export const currentPlanFile = ref<string | null>(null);
export const planVersion = ref<number>(0);
export const serverPlansEnabled = ref<boolean>(false);
export const savedPlans = ref<SavedPlanSummary[]>([]);
export const projectionResult = ref<ProjectionResponse | null>(null);
export const lastForecastedSnapshot = ref<string | null>(null);
export const isForecasting = ref<boolean>(false);
export const lastProblem = ref<ProblemDetail | null>(null);
export const inputSummary = ref<PlanInputSummary | null>(null);
export const stressResult = ref<StressResponse | null>(null);
export const stressPlanSnapshot = ref<string | null>(null);
export const isStressRunning = ref<boolean>(false);
export const stressError = ref<string | null>(null);
export interface InspectedStressProjection {
  label: string;
  description?: string;
  projection: ProjectionResponse;
  source?: 'stress' | 'optimize' | 'compare';
}
export const inspectedStressCase = ref<InspectedStressProjection | null>(null);
export const isInspectingStressCase = ref<boolean>(false);
export const stressInspectError = ref<string | null>(null);
export const selectedStressPresets = ref<string[] | null>(null);
export const stressPresets = ref<StressPreset[]>([]);
export const isLoadingStressPresets = ref<boolean>(false);
export const stressPresetsError = ref<string | null>(null);

export function stressPresetLabel(code: string | undefined): string {
  if (!code) {
    return 'Stress case';
  }
  return enumLabel(code, STRESS_PRESET_LABELS);
}

let inFlightPresets: Promise<StressPreset[]> | null = null;

export async function loadStressPresets(force = false): Promise<StressPreset[]> {
  if (!force && stressPresets.value.length > 0) {
    if (selectedStressPresets.value === null) {
      selectedStressPresets.value = stressPresets.value
        .map((p) => p.preset)
        .filter((code): code is NonNullable<StressPreset['preset']> => Boolean(code));
    }
    return stressPresets.value;
  }
  if (inFlightPresets) {
    return inFlightPresets;
  }
  isLoadingStressPresets.value = true;
  stressPresetsError.value = null;
  const req = getJson<StressPresetsResponse>('/api/v1/simulations/stress/presets')
    .then((res) => {
      const list = res.presets ?? [];
      stressPresets.value = list;
      if (selectedStressPresets.value === null) {
        selectedStressPresets.value = list
          .map((p) => p.preset)
          .filter((code): code is NonNullable<StressPreset['preset']> => Boolean(code));
      }
      return list;
    })
    .catch((err) => {
      stressPresetsError.value =
        err instanceof ApiError ? err.message : 'Unable to load stress presets.';
      return stressPresets.value;
    })
    .finally(() => {
      isLoadingStressPresets.value = false;
      inFlightPresets = null;
    });
  inFlightPresets = req;
  return req;
}

let summaryTimer: ReturnType<typeof setTimeout> | null = null;
let summaryAbort: AbortController | null = null;

export async function refreshInputSummary(): Promise<void> {
  summaryAbort?.abort();
  summaryAbort = new AbortController();
  try {
    const plan = currentPlan.value;
    inputSummary.value = await postJson<PlanInputSummaryRequest, PlanInputSummary>(
      '/api/v1/projections/input-summary',
      {
        incomes: plan.incomes ?? [],
        accounts: plan.accounts ?? [],
        corporateAccounts: (plan.corporations ?? []).flatMap((c) => c.accounts ?? []),
        debts: plan.debts ?? [],
        spousalLoans: plan.spousalLoans ?? [],
        properties: plan.properties ?? [],
        lifeInsurance: plan.lifeInsurance ?? [],
      },
      summaryAbort.signal,
    );
  } catch {
    // Ignore abort or offline errors for summary chips.
  }
}

watch(
  currentPlan,
  () => {
    if (summaryTimer) clearTimeout(summaryTimer);
    summaryTimer = setTimeout(() => {
      void refreshInputSummary();
    }, 200);
  },
  { deep: true },
);

export const currentSnapshot = computed(() => JSON.stringify(currentPlan.value));

export const isPlanDirty = computed(() => {
  if (!projectionResult.value || !lastForecastedSnapshot.value) {
    return true;
  }
  return currentSnapshot.value !== lastForecastedSnapshot.value;
});

export const isStressStale = computed(() => {
  if (!stressResult.value || !stressPlanSnapshot.value) {
    return false;
  }
  return currentSnapshot.value !== stressPlanSnapshot.value;
});

/** Maps an API validation field path to its Plan sidebar section. */
export function locateErrorView(fieldPath: string): PlanViewId {
  const root = fieldPath.split(/[.[]/, 1)[0] ?? '';
  switch (root) {
    case 'startDate':
    case 'people':
    case 'dependants':
    case 'outsidePeople':
    case 'relationships':
      return 'household';
    case 'assumptions':
      return 'rates';
    case 'incomes':
      return 'income';
    case 'budget':
      return 'spending';
    case 'accounts':
      return 'accounts';
    case 'properties':
      return 'property';
    case 'debts':
    case 'spousalLoans':
      return 'debts';
    case 'corporations':
    case 'businesses':
    case 'interCorporateLoans':
      return 'businesses';
    case 'trusts':
      return 'trusts';
    case 'lifeInsurance':
      return 'insurance';
    case 'drawdown':
    case 'pensionIncomeSplitting':
    case 'cppSharing':
    case 'harvestLosses':
    case 'realPropertyPolicy':
    case 'corporationsWoundUpDaysAfterLastDeath':
    case 'pipeline':
      return 'strategy';
    case 'stressCases':
      return 'stress';
    default:
      return 'household';
  }
}

export const errorCountsByView = computed<Partial<Record<PlanViewId, number>>>(() => {
  const counts: Partial<Record<PlanViewId, number>> = {};
  for (const err of lastProblem.value?.errors ?? []) {
    const view = locateErrorView(err.field);
    counts[view] = (counts[view] ?? 0) + 1;
  }
  return counts;
});

function clonePlan(plan: Partial<ProjectionRequest>): Partial<ProjectionRequest> {
  return JSON.parse(JSON.stringify(plan)) as Partial<ProjectionRequest>;
}

export function loadPlan(plan: Partial<ProjectionRequest>, file: string | null = null): void {
  currentPlan.value = clonePlan(plan);
  currentPlanFile.value = file;
  projectionResult.value = null;
  lastForecastedSnapshot.value = null;
  stressResult.value = null;
  stressPlanSnapshot.value = null;
  stressError.value = null;
  inspectedStressCase.value = null;
  stressInspectError.value = null;
  lastProblem.value = null;
  planVersion.value += 1;
  syncModulesFromPlan(currentPlan.value);
  try {
    localStorage.setItem(PLAN_STORAGE_KEY, JSON.stringify(currentPlan.value));
  } catch {
    // Ignore storage failures.
  }
}

export function createBlankPlan(): void {
  loadPlan({
    name: 'Untitled plan',
    startDate: new Date().toISOString().slice(0, 10),
  });
}

export function duplicateCurrentPlan(): void {
  const copy = clonePlan(currentPlan.value);
  copy.name = `${copy.name || 'Plan'} (copy)`;
  loadPlan(copy, null);
}

export function renameCurrentPlan(name: string): void {
  const trimmed = name.trim();
  if (!trimmed) {
    return;
  }
  currentPlan.value = { ...currentPlan.value, name: trimmed };
}

export async function refreshSavedPlans(): Promise<void> {
  try {
    const list = await getJson<SavedPlanSummary[]>('/api/v1/plans');
    serverPlansEnabled.value = true;
    savedPlans.value = Array.isArray(list) ? list : [];
  } catch (err) {
    if (err instanceof ApiError && err.status === 404) {
      serverPlansEnabled.value = false;
    }
    savedPlans.value = [];
  }
}

export type StressProjectRequest = Omit<components['schemas']['StressEngine.ProjectRequest'], 'plan'> & {
  plan: Partial<ProjectionRequest>;
};
export type StressRequest = Omit<components['schemas']['StressEngine.StressRequest'], 'plan'> & {
  plan: Partial<ProjectionRequest>;
};

export const savedPlansVersion = ref<number>(0);

export async function openSavedPlan(file: string): Promise<void> {
  const plan = await getJson<Partial<ProjectionRequest>>(
    `/api/v1/plans/${encodeURIComponent(file)}`,
  );
  loadPlan(plan, file);
}

export async function saveCurrentPlan(file?: string): Promise<string | null> {
  const target = (file ?? currentPlanFile.value ?? '').trim();
  if (!target) {
    return null;
  }
  const normalized = target.endsWith('.json') ? target : `${target}.json`;
  await putJson(`/api/v1/plans/${encodeURIComponent(normalized)}`, currentPlan.value);
  currentPlanFile.value = normalized;
  savedPlansVersion.value += 1;
  await refreshSavedPlans();
  return normalized;
}

export async function deleteSavedPlan(file: string): Promise<void> {
  await deleteJson(`/api/v1/plans/${encodeURIComponent(file)}`);
  if (currentPlanFile.value === file) {
    currentPlanFile.value = null;
  }
  savedPlansVersion.value += 1;
  await refreshSavedPlans();
}

export async function openExamplePlan(): Promise<void> {
  const example = await getJson<Partial<ProjectionRequest>>('/planning/example.json');
  loadPlan(example, null);
  void refreshInputSummary();
}

export async function bootstrapPlan(): Promise<void> {
  try {
    const stored = localStorage.getItem(PLAN_STORAGE_KEY);
    if (stored) {
      loadPlan(JSON.parse(stored) as Partial<ProjectionRequest>, null);
      void refreshInputSummary();
      return;
    }
  } catch {
    // Fall through to server plans.
  }
  try {
    const local = await getJson<Partial<ProjectionRequest>>('/api/v1/plans/local-plan.json');
    serverPlansEnabled.value = true;
    loadPlan(local, 'local-plan.json');
    void refreshInputSummary();
    return;
  } catch {
    // Local plan is optional; fall through to bundled example.
  }
  try {
    const example = await getJson<Partial<ProjectionRequest>>('/planning/example.json');
    loadPlan(example, null);
    void refreshInputSummary();
  } catch {
    // Keep default blank plan when offline.
  }
}

export async function runForecast(): Promise<boolean> {
  if (isForecasting.value) {
    return false;
  }
  isForecasting.value = true;
  lastProblem.value = null;
  const snapshot = currentSnapshot.value;
  try {
    const result = await postJson<Partial<ProjectionRequest>, ProjectionResponse>(
      '/api/v1/projections',
      currentPlan.value,
    );
    projectionResult.value = result;
    lastForecastedSnapshot.value = snapshot;
    inspectedStressCase.value = null;
    return true;
  } catch (err) {
    if (err instanceof ApiError) {
      lastProblem.value = err.problem;
    } else {
      lastProblem.value = {
        title: 'Unable to run forecast',
        detail: err instanceof Error ? err.message : 'Unexpected network error',
      };
    }
    return false;
  } finally {
    isForecasting.value = false;
  }
}

export function clearInspectedStressCase(): void {
  inspectedStressCase.value = null;
  stressInspectError.value = null;
}

let stressInspectSeq = 0;

export async function inspectStressCase(params: {
  label: string;
  description?: string;
  stressCase: StressCase;
  personId?: string;
  startYear?: number;
  source?: 'stress' | 'compare';
  signal?: AbortSignal;
}): Promise<boolean> {
  if (!params.signal && isInspectingStressCase.value) {
    return false;
  }
  const seq = ++stressInspectSeq;
  isInspectingStressCase.value = true;
  stressInspectError.value = null;
  try {
    const body: StressProjectRequest = {
      plan: currentPlan.value,
      stressCase: params.stressCase,
      ...(params.personId ? { personId: params.personId } : {}),
      ...(params.startYear !== undefined ? { startYear: params.startYear } : {}),
    };
    const projection = await postJson<StressProjectRequest, ProjectionResponse>(
      '/api/v1/simulations/stress/project',
      body,
      params.signal,
    );
    if (params.signal?.aborted || seq !== stressInspectSeq) {
      return false;
    }
    inspectedStressCase.value = {
      label: params.label,
      description: params.description,
      projection,
      source: params.source ?? 'stress',
    };
    return true;
  } catch (err) {
    if ((err instanceof DOMException && err.name === 'AbortError') || seq !== stressInspectSeq) {
      return false;
    }
    stressInspectError.value = err instanceof ApiError ? err.message : 'Unable to project stress case.';
    return false;
  } finally {
    if (seq === stressInspectSeq) {
      isInspectingStressCase.value = false;
    }
  }
}

export async function runStressTest(cases?: StressCase[]): Promise<boolean> {
  if (isStressRunning.value) {
    return false;
  }
  isStressRunning.value = true;
  stressError.value = null;
  const snapshot = currentSnapshot.value;
  try {
    const body: StressRequest =
      cases && cases.length > 0
        ? { plan: currentPlan.value, cases }
        : { plan: currentPlan.value };
    stressResult.value = await postJson<StressRequest, StressResponse>('/api/v1/simulations/stress', body);
    stressPlanSnapshot.value = snapshot;
    return true;
  } catch (err) {
    stressError.value = err instanceof ApiError ? err.message : 'Unable to run stress cases.';
    return false;
  } finally {
    isStressRunning.value = false;
  }
}
