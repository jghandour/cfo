import { ref, watch } from 'vue';
import { ApiError, getJson, postJson } from '@/api/client';
import type { components } from '@/api/schema';
import { activeChoicesOnly } from '@/lib/optimizeLevers';
import { selectPlanView } from './navigation';
import {
  currentPlan,
  inspectedStressCase,
  inspectStressCase,
  planVersion,
  savedPlansVersion,
  stressInspectError,
  type ProjectionRequest,
  type ProjectionResponse,
  type StressCase,
  type StressProjectRequest,
} from './planStore';

export { activeChoicesOnly };

export type DecisionVariable = components['schemas']['DecisionVariable'];
export type ProjectionComparison = components['schemas']['ProjectionComparator.ProjectionComparison'];
export type ComparisonDelta = components['schemas']['ProjectionComparator.Delta'];
export type ComparisonYear = components['schemas']['ProjectionComparator.ComparisonYear'];
export type ComparisonFundingStatus = NonNullable<ProjectionComparison['fundingStatus']>;
export type ComparisonDirection = NonNullable<ComparisonDelta['direction']>;

type PlanCompareRequest = Omit<components['schemas']['ProjectionComparator.CompareRequest'], 'baseline' | 'comparison'> & {
  baseline: Partial<ProjectionRequest>;
  comparison: Partial<ProjectionRequest>;
};
type PlanCompareChoicesRequest = Omit<components['schemas']['OptimizationEngine.CompareChoicesRequest'], 'plan'> & {
  plan: Partial<ProjectionRequest>;
};
type PlanChoicesRequest = Omit<components['schemas']['OptimizationEngine.ChoicesRequest'], 'plan'> & {
  plan: Partial<ProjectionRequest>;
};

export interface PinnedSnapshot {
  label: string;
  pinnedAt: string;
  plan: Partial<ProjectionRequest>;
}

export interface OptimizerCandidateOption {
  id: string;
  label: string;
  choices: DecisionVariable[];
  descriptions: string[];
}

export type CompareSource =
  | { kind: 'current' }
  | { kind: 'snapshot' }
  | { kind: 'saved'; file: string; label: string }
  | { kind: 'imported'; label: string; plan: Partial<ProjectionRequest> }
  | {
      kind: 'stress';
      label: string;
      description?: string;
      stressCase: StressCase;
      personId?: string;
      startYear?: number;
    }
  | {
      kind: 'optimizer';
      id: string;
      label: string;
      choices: DecisionVariable[];
      descriptions: string[];
    };

export const pinnedSnapshot = ref<PinnedSnapshot | null>(null);
export const optimizerCandidates = ref<OptimizerCandidateOption[]>([]);
export const compareSourceA = ref<CompareSource>({ kind: 'current' });
export const compareSourceB = ref<CompareSource>({ kind: 'current' });
export const comparisonResult = ref<ProjectionComparison | null>(null);
export const isComparing = ref<boolean>(false);
export const compareError = ref<string | null>(null);
export const isInspectingCandidate = ref<boolean>(false);
export const inspectCandidateError = ref<string | null>(null);

const savedPlanCache = new Map<string, Partial<ProjectionRequest>>();
let compareAbort: AbortController | null = null;
let compareSeq = 0;
let inspectAbort: AbortController | null = null;
let inspectSeq = 0;

function isAbortError(err: unknown): boolean {
  return err instanceof DOMException && err.name === 'AbortError';
}

watch(planVersion, () => {
  compareAbort?.abort();
  compareAbort = null;
  compareSeq += 1;
  isComparing.value = false;
  inspectAbort?.abort();
  inspectAbort = null;
  inspectSeq += 1;
  isInspectingCandidate.value = false;
  optimizerCandidates.value = [];
  comparisonResult.value = null;
  compareError.value = null;
  if (compareSourceA.value.kind === 'optimizer' || compareSourceA.value.kind === 'stress') {
    compareSourceA.value = { kind: 'current' };
  }
  if (compareSourceB.value.kind === 'optimizer' || compareSourceB.value.kind === 'stress') {
    compareSourceB.value = { kind: 'current' };
  }
});

watch(savedPlansVersion, () => {
  clearSavedPlanCache();
});

export function pinCurrentPlanSnapshot(): void {
  const clone = JSON.parse(JSON.stringify(currentPlan.value)) as Partial<ProjectionRequest>;
  const time = new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
  pinnedSnapshot.value = {
    label: `${clone.name || 'Current plan'} (${time})`,
    pinnedAt: time,
    plan: clone,
  };
}

export function setOptimizerCandidates(list: OptimizerCandidateOption[]): void {
  optimizerCandidates.value = list;
}

export function sourceKey(source: CompareSource): string {
  switch (source.kind) {
    case 'current':
      return 'current';
    case 'snapshot':
      return 'snapshot';
    case 'saved':
      return `saved:${source.file}`;
    case 'imported':
      return `imported:${source.label}`;
    case 'stress':
      return `stress:${source.label}`;
    case 'optimizer':
      return `optimizer:${source.id}`;
  }
}

export function sourceLabel(source: CompareSource): string {
  switch (source.kind) {
    case 'current':
      return `Current plan — ${currentPlan.value.name || 'Untitled plan'}`;
    case 'snapshot':
      return pinnedSnapshot.value ? `Pinned snapshot — ${pinnedSnapshot.value.label}` : 'Pinned snapshot';
    case 'saved':
      return `Saved plan — ${source.label}`;
    case 'imported':
      return `Imported — ${source.label}`;
    case 'stress':
      return `Stress case — ${source.label}`;
    case 'optimizer':
      return `Optimizer — ${source.label}`;
  }
}

async function resolvePlanJson(
  source: CompareSource,
  signal?: AbortSignal,
): Promise<Partial<ProjectionRequest> | null> {
  if (source.kind === 'current') {
    return currentPlan.value;
  }
  if (source.kind === 'snapshot') {
    return pinnedSnapshot.value?.plan ?? null;
  }
  if (source.kind === 'imported') {
    return source.plan;
  }
  if (source.kind === 'saved') {
    const cached = savedPlanCache.get(source.file);
    if (cached) return cached;
    const version = savedPlansVersion.value;
    const loaded = await getJson<Partial<ProjectionRequest>>(
      `/api/v1/plans/${encodeURIComponent(source.file)}`,
      signal,
    );
    if (savedPlansVersion.value === version) {
      savedPlanCache.set(source.file, loaded);
    }
    return loaded;
  }
  return null;
}

export function clearSavedPlanCache(): void {
  savedPlanCache.clear();
}

export function swapComparisonSides(): void {
  if (compareSourceA.value.kind === 'stress' || compareSourceB.value.kind === 'stress') {
    return;
  }
  const prevA = compareSourceA.value;
  compareSourceA.value = compareSourceB.value;
  compareSourceB.value = prevA;
  void runComparison();
}

export async function runComparison(): Promise<boolean> {
  const a = compareSourceA.value;
  const b = compareSourceB.value;
  compareAbort?.abort();
  compareAbort = null;
  if (sourceKey(a) === sourceKey(b)) {
    compareSeq += 1;
    isComparing.value = false;
    comparisonResult.value = null;
    compareError.value = null;
    return false;
  }
  const controller = new AbortController();
  compareAbort = controller;
  const seq = ++compareSeq;
  isComparing.value = true;
  compareError.value = null;
  try {
    let result: ProjectionComparison;
    if (a.kind === 'current' && b.kind === 'stress') {
      const body: StressProjectRequest = {
        plan: currentPlan.value,
        stressCase: b.stressCase,
        ...(b.personId ? { personId: b.personId } : {}),
        ...(b.startYear !== undefined ? { startYear: b.startYear } : {}),
      };
      result = await postJson<StressProjectRequest, ProjectionComparison>(
        '/api/v1/simulations/stress/compare',
        body,
        controller.signal,
      );
    } else if (
      (a.kind === 'current' || a.kind === 'optimizer') &&
      (b.kind === 'current' || b.kind === 'optimizer')
    ) {
      const body: PlanCompareChoicesRequest = {
        plan: currentPlan.value,
        baselineChoices: a.kind === 'optimizer' ? activeChoicesOnly(a.choices) : [],
        comparisonChoices: b.kind === 'optimizer' ? activeChoicesOnly(b.choices) : [],
      };
      result = await postJson<PlanCompareChoicesRequest, ProjectionComparison>(
        '/api/v1/optimizations/compare',
        body,
        controller.signal,
      );
    } else {
      const planA = await resolvePlanJson(a, controller.signal);
      const planB = await resolvePlanJson(b, controller.signal);
      if (seq !== compareSeq || controller.signal.aborted) {
        return false;
      }
      if (!planA || !planB) {
        compareError.value = 'Select two compatible plans to compare (stress cases compare against the current plan).';
        comparisonResult.value = null;
        return false;
      }
      result = await postJson<PlanCompareRequest, ProjectionComparison>(
        '/api/v1/projections/compare',
        { baseline: planA, comparison: planB },
        controller.signal,
      );
    }
    if (seq !== compareSeq || controller.signal.aborted) {
      return false;
    }
    comparisonResult.value = result;
    return true;
  } catch (err) {
    if (isAbortError(err) || seq !== compareSeq) {
      return false;
    }
    compareError.value = err instanceof ApiError ? err.message : 'Unable to compare plans.';
    comparisonResult.value = null;
    return false;
  } finally {
    if (seq === compareSeq) {
      isComparing.value = false;
      compareAbort = null;
    }
  }
}

export async function openStressComparison(params: {
  label: string;
  description?: string;
  stressCase: StressCase;
  personId?: string;
  startYear?: number;
}): Promise<void> {
  compareSourceA.value = { kind: 'current' };
  compareSourceB.value = {
    kind: 'stress',
    label: params.label,
    description: params.description,
    stressCase: params.stressCase,
    personId: params.personId,
    startYear: params.startYear,
  };
  selectPlanView('compare');
  await runComparison();
}

export async function openOptimizerComparison(candidate: OptimizerCandidateOption): Promise<void> {
  if (!optimizerCandidates.value.some((c) => c.id === candidate.id)) {
    optimizerCandidates.value = [...optimizerCandidates.value, candidate];
  }
  compareSourceA.value = { kind: 'current' };
  compareSourceB.value = {
    kind: 'optimizer',
    ...candidate,
  };
  selectPlanView('compare');
  await runComparison();
}

export async function inspectOptimizerCandidate(params: {
  label: string;
  description?: string;
  choices: readonly DecisionVariable[];
  returnTo?: 'optimize' | 'compare';
}): Promise<boolean> {
  inspectAbort?.abort();
  const controller = new AbortController();
  inspectAbort = controller;
  const seq = ++inspectSeq;
  isInspectingCandidate.value = true;
  inspectCandidateError.value = null;
  try {
    const body: PlanChoicesRequest = {
      plan: currentPlan.value,
      choices: activeChoicesOnly(params.choices),
    };
    const projection = await postJson<PlanChoicesRequest, ProjectionResponse>(
      '/api/v1/optimizations/project',
      body,
      controller.signal,
    );
    if (seq !== inspectSeq || controller.signal.aborted) {
      return false;
    }
    inspectedStressCase.value = {
      label: params.label,
      description: params.description,
      projection,
      source: params.returnTo ?? 'optimize',
    };
    selectPlanView('results');
    return true;
  } catch (err) {
    if (isAbortError(err) || seq !== inspectSeq) {
      return false;
    }
    inspectCandidateError.value = err instanceof ApiError ? err.message : 'Unable to project optimizer candidate.';
    return false;
  } finally {
    if (seq === inspectSeq) {
      isInspectingCandidate.value = false;
      inspectAbort = null;
    }
  }
}

export async function inspectPlanSourceInResults(source: CompareSource): Promise<boolean> {
  if (source.kind === 'current') {
    inspectAbort?.abort();
    inspectAbort = null;
    inspectSeq += 1;
    isInspectingCandidate.value = false;
    inspectedStressCase.value = null;
    selectPlanView('results');
    return true;
  }
  if (source.kind === 'optimizer') {
    return inspectOptimizerCandidate({
      label: source.label,
      description: source.descriptions.join('; '),
      choices: source.choices,
      returnTo: 'compare',
    });
  }
  inspectAbort?.abort();
  const controller = new AbortController();
  inspectAbort = controller;
  const seq = ++inspectSeq;
  isInspectingCandidate.value = true;
  inspectCandidateError.value = null;
  try {
    if (source.kind === 'stress') {
      const ok = await inspectStressCase({
        label: source.label,
        description: source.description,
        stressCase: source.stressCase,
        personId: source.personId,
        startYear: source.startYear,
        source: 'compare',
        signal: controller.signal,
      });
      if (seq !== inspectSeq || controller.signal.aborted) {
        return false;
      }
      if (!ok) {
        inspectCandidateError.value = stressInspectError.value ?? 'Unable to project stress case.';
        return false;
      }
      selectPlanView('results');
      return true;
    }
    const plan = await resolvePlanJson(source, controller.signal);
    if (seq !== inspectSeq || controller.signal.aborted || !plan) {
      return false;
    }
    const projection = await postJson<Partial<ProjectionRequest>, ProjectionResponse>(
      '/api/v1/projections',
      plan,
      controller.signal,
    );
    if (seq !== inspectSeq || controller.signal.aborted) {
      return false;
    }
    inspectedStressCase.value = {
      label: sourceLabel(source),
      projection,
      source: 'compare',
    };
    selectPlanView('results');
    return true;
  } catch (err) {
    if (isAbortError(err) || seq !== inspectSeq) {
      return false;
    }
    inspectCandidateError.value = err instanceof ApiError ? err.message : 'Unable to project plan.';
    return false;
  } finally {
    if (seq === inspectSeq) {
      isInspectingCandidate.value = false;
      inspectAbort = null;
    }
  }
}
