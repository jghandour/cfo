<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue';
import PageHeader from '@/components/ui/PageHeader.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import AdvancedToggle from '@/components/ui/AdvancedToggle.vue';
import DataTable, { type DataTableColumn } from '@/components/ui/DataTable.vue';
import { ApiError, deleteJson, getJson, postJson } from '@/api/client';
import { Count, Day, enumLabel, Money, Rate, Year } from '@/lib/format';
import {
  buildOfferChips,
  buildSelectedVariable,
  categoryOf,
  DEFAULT_ENABLED_TYPES,
  describeVariable,
  encodeOptionValue,
  formatChoice,
  LEVER_CATEGORIES,
  leverKey,
  offeredValuesOf,
  ownValueLabel,
  type DecisionVariable,
  type LeverCategoryId,
  type Offer,
} from '@/lib/optimizeLevers';
import {
  currentPlan,
  loadStressPresets,
  planVersion,
  stressPresetLabel,
  stressPresets,
  type StressPreset,
} from '@/stores/planStore';
import {
  inspectCandidateError,
  inspectOptimizerCandidate,
  isInspectingCandidate,
  openOptimizerComparison,
  setOptimizerCandidates,
  type OptimizerCandidateOption,
} from '@/stores/compareStore';
import type { components } from '@/api/schema';

type OptimizationRequest = components['schemas']['OptimizationEngine.OptimizationRequest'];
type OptimizationResponse = components['schemas']['OptimizationEngine.OptimizationResponse'];
type OptimizationResult = components['schemas']['OptimizationEngine.OptimizationResponse.Result'];
type ComparisonRow = components['schemas']['OptimizationEngine.OptimizationResponse.ComparisonRow'];
type GoalScore = components['schemas']['OptimizationEngine.OptimizationResponse.GoalScore'];
type OptionsRequest = components['schemas']['OptimizationEngine.OptionsRequest'];
type OptionsResponse = components['schemas']['OptimizationEngine.OptionsResponse'];
type SizeResponse = components['schemas']['OptimizationEngine.SizeResponse'];
type Sweep = components['schemas']['OptimizationEngine.Sweep'];
type AssumptionSweep = components['schemas']['OptimizationEngine.AssumptionSweep'];
type LawSweep = components['schemas']['OptimizationEngine.LawSweep'];
type SweepRequest = components['schemas']['OptimizationEngine.SweepRequest'];
type SweepResponse = components['schemas']['OptimizationEngine.SweepResponse'];
type SweepPoint = components['schemas']['OptimizationEngine.SweepResponse.Point'];
type StressCase = components['schemas']['StressCase'];
type PresetCode = NonNullable<StressPreset['preset']>;
type Progress = components['schemas']['RunningSearches.Progress'];
type Person = components['schemas']['Person'];
type Taxpayer = components['schemas']['Taxpayer'];
type ProjectionRequest = components['schemas']['ProjectionRequest'];
type Income = components['schemas']['Income'];
type IncomeTarget = components['schemas']['IncomeTarget'];
type Goal = NonNullable<OptimizationRequest['goal']>;

type PlanOptionsRequest = Omit<OptionsRequest, 'plan'> & { plan: Partial<ProjectionRequest> };
type PlanOptimizationRequest = Omit<OptimizationRequest, 'plan'> & { plan: Partial<ProjectionRequest> };
type PlanSweepRequest = Omit<SweepRequest, 'optimization'> & { optimization: PlanOptimizationRequest };

const GOAL_LABELS: Record<Goal, string> = {
  MOST_TO_HEIRS: 'Most to heirs',
  MOST_TO_ESTATE: 'Most to estate',
  HIGHEST_SPENDING: 'Highest spending',
  EARLIEST_RETIREMENT: 'Earliest retirement',
  LEAST_TAX: 'Least tax',
  LATEST_SHORTFALL: 'Latest shortfall',
};

const GOAL_OPTIONS: ReadonlyArray<{ value: Goal; label: string; hint: string }> = [
  { value: 'MOST_TO_HEIRS', label: 'Most to heirs', hint: 'After-tax estate plus family corporate shares' },
  { value: 'MOST_TO_ESTATE', label: 'Most to estate', hint: 'Net after-tax estate at the final death' },
  { value: 'HIGHEST_SPENDING', label: 'Highest spending', hint: 'Maximum sustainable extra annual spending' },
  { value: 'EARLIEST_RETIREMENT', label: 'Earliest retirement', hint: 'Soonest feasible retirement dates' },
  { value: 'LEAST_TAX', label: 'Least tax', hint: 'Lowest lifetime personal and corporate tax' },
  { value: 'LATEST_SHORTFALL', label: 'Latest shortfall', hint: 'Push any funding gap as late as possible' },
];

const SWEEP_LABELS: Record<string, string> = {
  ANNUAL_RETURN_RATE: 'Investment return',
  INFLATION_RATE: 'Inflation',
  WAGE_GROWTH_RATE: 'Wage growth',
  PRIME_RATE: 'Prime rate',
  LAW: 'Tax rules',
};

const selectedGoals = ref<Goal[]>(GOAL_OPTIONS.map((g) => g.value));
const primaryGoal = computed<Goal>(() => selectedGoals.value[0] ?? 'MOST_TO_HEIRS');
const extraSpendingFrom = ref<'RETIREMENT' | 'START'>('RETIREMENT');
const minimumEstate = ref<number | null>(null);
const minimumReserve = ref<number | null>(null);

function toggleGoal(g: Goal): void {
  if (selectedGoals.value.includes(g)) {
    if (selectedGoals.value.length <= 1) return;
    selectedGoals.value = selectedGoals.value.filter((item) => item !== g);
  } else {
    selectedGoals.value = GOAL_OPTIONS.map((o) => o.value).filter(
      (item) => item === g || selectedGoals.value.includes(item),
    );
  }
}

function selectAllGoals(): void {
  selectedGoals.value = GOAL_OPTIONS.map((g) => g.value);
}

// Offered decisions and per-lever selection state
const loadingOptions = ref(false);
const optionsError = ref<string | null>(null);
const offeredVariables = ref<Offer[]>([]);
const offeredSweeps = ref<Sweep[]>([]);
const enabledLevers = reactive<Record<string, boolean>>({});
const leverChipSelection = reactive<Record<string, Set<string>>>({});
const expandedCategories = reactive<Record<LeverCategoryId, boolean>>({
  retirement: true,
  drawdown: false,
  registered: false,
  corporate: false,
  insurance: false,
  gifts: false,
});
const bestStressExpanded = ref(false);

// Stress cases constraint picker
const selectedStressKeys = ref<PresetCode[]>([]);

// Sweep selection
const selectedSweepKey = ref<string>('');
const selectedSweepRates = ref<number[]>([]);
const selectedLawCaseKeys = ref<string[]>([]);

// Live search sizing & execution
const sizing = ref(false);
const sizeError = ref<string | null>(null);
const sizePreview = ref<SizeResponse | null>(null);

const running = ref(false);
const stopping = ref(false);
const activeSearchId = ref<string | null>(null);
const progress = ref<Progress | null>(null);
const errorText = ref<string | null>(null);
const result = ref<OptimizationResponse | null>(null);
const sweepResult = ref<SweepResponse | null>(null);

const appliedRowKey = ref<string | null>(null);
const appliedNotice = ref<string | null>(null);

let sizeTimer: ReturnType<typeof setTimeout> | null = null;
let sizeAbort: AbortController | null = null;
let optionsAbort: AbortController | null = null;
let runAbort: AbortController | null = null;
let progressTimer: ReturnType<typeof setInterval> | null = null;
let appliedTimer: ReturnType<typeof setTimeout> | null = null;

function sweepKeyOf(s: Sweep): string {
  return s._type === 'LAW' ? 'LAW' : s.assumption;
}

function sweepLabel(s: Sweep): string {
  return SWEEP_LABELS[sweepKeyOf(s)] ?? enumLabel(sweepKeyOf(s));
}

function stressCaseLabel(c: StressCase | undefined): string {
  if (!c) return 'Stress case';
  if (c._type === 'PRESET') {
    return stressPresetLabel(c.preset);
  }
  return c.name || enumLabel(c._type);
}

const activeSweep = computed<Sweep | null>(() => {
  if (!selectedSweepKey.value) return null;
  return offeredSweeps.value.find((s) => sweepKeyOf(s) === selectedSweepKey.value) ?? null;
});

watch(selectedSweepKey, (key) => {
  const s = offeredSweeps.value.find((item) => sweepKeyOf(item) === key);
  if (!s) {
    selectedSweepRates.value = [];
    selectedLawCaseKeys.value = [];
    return;
  }
  if (s._type === 'ASSUMPTION') {
    selectedSweepRates.value = [...(s.rates ?? [])];
  } else {
    selectedLawCaseKeys.value = (s.cases ?? []).map((c) => JSON.stringify(c));
  }
});

interface OfferedLeverEntry {
  key: string;
  offer: Offer;
  variable: DecisionVariable;
  category: LeverCategoryId;
  title: string;
}

const offeredEntries = computed<OfferedLeverEntry[]>(() =>
  offeredVariables.value
    .filter((offer): offer is Offer & { values: DecisionVariable } => Boolean(offer.values))
    .map((offer) => {
      const v = offer.values;
      return {
        key: leverKey(v),
        offer,
        variable: v,
        category: categoryOf(v),
        title: describeVariable(v, currentPlan.value),
      };
    }),
);

interface CategoryGroup {
  id: LeverCategoryId;
  title: string;
  description: string;
  entries: OfferedLeverEntry[];
  activeCount: number;
}

const categoryGroups = computed<CategoryGroup[]>(() =>
  LEVER_CATEGORIES.map((meta) => {
    const entries = offeredEntries.value.filter((e) => e.category === meta.id);
    const activeCount = entries.filter((e) => enabledLevers[e.key]).length;
    return {
      ...meta,
      entries,
      activeCount,
    };
  }).filter((g) => g.entries.length > 0),
);

const totalActiveLevers = computed<number>(() =>
  offeredEntries.value.filter((e) => enabledLevers[e.key]).length,
);

function initLeverSelection(offers: Offer[]): void {
  for (const key of Object.keys(enabledLevers)) delete enabledLevers[key];
  for (const key of Object.keys(leverChipSelection)) delete leverChipSelection[key];

  const categoriesWithDefault = new Set<LeverCategoryId>();
  for (const offer of offers) {
    const v = offer.values;
    if (!v) continue;
    const key = leverKey(v);
    const defaultOn = DEFAULT_ENABLED_TYPES.has(v._type);
    enabledLevers[key] = defaultOn;
    if (defaultOn) {
      categoriesWithDefault.add(categoryOf(v));
    }
    const vals = offeredValuesOf(v);
    leverChipSelection[key] = new Set(vals.map((val) => encodeOptionValue(val)));
  }

  for (const meta of LEVER_CATEGORIES) {
    expandedCategories[meta.id] = categoriesWithDefault.has(meta.id);
  }
  if (categoriesWithDefault.size === 0 && offers.length > 0 && offers[0].values) {
    expandedCategories[categoryOf(offers[0].values)] = true;
  }
}

function toggleLever(key: string): void {
  enabledLevers[key] = !enabledLevers[key];
}

function setCategoryAll(catId: LeverCategoryId, on: boolean): void {
  for (const entry of offeredEntries.value) {
    if (entry.category === catId) {
      enabledLevers[entry.key] = on;
    }
  }
  if (on) {
    expandedCategories[catId] = true;
  }
}

function resetLeversToDefaults(): void {
  initLeverSelection(offeredVariables.value);
}

function clearAllLevers(): void {
  for (const entry of offeredEntries.value) {
    enabledLevers[entry.key] = false;
  }
}

function expandAllCategories(): void {
  for (const meta of LEVER_CATEGORIES) {
    expandedCategories[meta.id] = true;
  }
}

function collapseInactiveCategories(): void {
  for (const group of categoryGroups.value) {
    expandedCategories[group.id] = group.activeCount > 0;
  }
}

function toggleChip(entry: OfferedLeverEntry, chipKey: string, isOwn: boolean): void {
  if (isOwn) return;
  const current = leverChipSelection[entry.key] ?? new Set<string>();
  const next = new Set(current);
  if (next.has(chipKey)) {
    next.delete(chipKey);
  } else {
    next.add(chipKey);
  }
  leverChipSelection[entry.key] = next;
}

function setLeverChipsAll(entry: OfferedLeverEntry, on: boolean): void {
  if (!on) {
    leverChipSelection[entry.key] = new Set<string>();
    return;
  }
  const vals = offeredValuesOf(entry.variable);
  leverChipSelection[entry.key] = new Set(vals.map((val) => encodeOptionValue(val)));
}

function leverCandidateCount(entry: OfferedLeverEntry): number {
  return buildOfferChips(entry.offer, leverChipSelection[entry.key], currentPlan.value).filter((c) => !c.isOwn).length;
}

function toggleStressPreset(code: PresetCode): void {
  if (selectedStressKeys.value.includes(code)) {
    selectedStressKeys.value = selectedStressKeys.value.filter((k) => k !== code);
  } else {
    selectedStressKeys.value = [...selectedStressKeys.value, code];
  }
}

function toggleSweepRate(rate: number): void {
  if (selectedSweepRates.value.includes(rate)) {
    if (selectedSweepRates.value.length <= 1) return;
    selectedSweepRates.value = selectedSweepRates.value.filter((r) => r !== rate);
  } else {
    selectedSweepRates.value = [...selectedSweepRates.value, rate].sort((a, b) => a - b);
  }
}

function toggleLawCase(key: string): void {
  if (selectedLawCaseKeys.value.includes(key)) {
    if (selectedLawCaseKeys.value.length <= 1) return;
    selectedLawCaseKeys.value = selectedLawCaseKeys.value.filter((k) => k !== key);
  } else {
    selectedLawCaseKeys.value = [...selectedLawCaseKeys.value, key];
  }
}

function buildSelectedVariables(): DecisionVariable[] {
  const vars: DecisionVariable[] = [];
  for (const entry of offeredEntries.value) {
    if (!enabledLevers[entry.key]) continue;
    const picked = buildSelectedVariable(entry.offer, leverChipSelection[entry.key]);
    if (picked) vars.push(picked);
  }
  return vars;
}

function buildOptimizationBody(searchId?: string): PlanOptimizationRequest {
  const variables = buildSelectedVariables();
  const stressCases: StressCase[] = selectedStressKeys.value.map((preset) => ({
    _type: 'PRESET',
    preset,
  }));

  const body: PlanOptimizationRequest = {
    plan: currentPlan.value,
    goal: primaryGoal.value,
    goals: selectedGoals.value,
  };
  if (searchId) {
    body.searchId = searchId;
  }
  if (selectedGoals.value.includes('HIGHEST_SPENDING')) {
    body.extraSpendingFrom = extraSpendingFrom.value;
  }
  if (minimumEstate.value !== null) {
    body.minimumEstate = minimumEstate.value;
  }
  if (minimumReserve.value !== null) {
    body.minimumReserve = minimumReserve.value;
  }
  if (variables.length > 0) {
    body.variables = variables;
  }
  if (stressCases.length > 0) {
    body.stressCases = stressCases;
    body.reportedStressCases = stressCases;
  }
  return body;
}

function buildSweepPayload(searchId?: string): PlanSweepRequest | null {
  const s = activeSweep.value;
  if (!s) return null;
  let sweep: Sweep;
  if (s._type === 'ASSUMPTION') {
    const rates = selectedSweepRates.value.length > 0 ? selectedSweepRates.value : (s.rates ?? []);
    const assumptionSweep: AssumptionSweep = { _type: 'ASSUMPTION', assumption: s.assumption, rates };
    sweep = assumptionSweep;
  } else {
    const cases = (s.cases ?? []).filter((c) => selectedLawCaseKeys.value.includes(JSON.stringify(c)));
    const lawSweep: LawSweep = { _type: 'LAW', cases: cases.length > 0 ? cases : (s.cases ?? []) };
    sweep = lawSweep;
  }
  return {
    optimization: buildOptimizationBody(searchId),
    sweep,
  };
}

const sweepPointCount = computed<number>(() => {
  const s = activeSweep.value;
  if (!s) return 0;
  return s._type === 'ASSUMPTION' ? selectedSweepRates.value.length : selectedLawCaseKeys.value.length;
});

const sizeSummaryText = computed<string>(() => {
  if (sizing.value) return 'Estimating search size…';
  if (sizeError.value) return sizeError.value;
  if (totalActiveLevers.value === 0) return 'No levers selected — evaluates the current plan only';
  const s = sizePreview.value;
  if (!s) return '';
  const base = s.everyCombination
    ? `Tries every combination: ${Count.format(s.mostRuns)} plans`
    : `${Count.format(s.combinations)} combinations · one decision at a time, at most ${Count.format(s.mostRuns)} plans`;
  const goalsNote =
    selectedGoals.value.length > 1
      ? ` · ${Count.format(selectedGoals.value.length)} goals (shares runs within each objective)`
      : '';
  if (activeSweep.value && sweepPointCount.value > 0) {
    return `${base} × ${Count.format(sweepPointCount.value)} ${activeSweep.value._type === 'LAW' ? 'tax rule cases' : 'rates'}${goalsNote}`;
  }
  return `${base}${goalsNote}`;
});

async function fetchOptions(): Promise<void> {
  optionsAbort?.abort();
  const controller = new AbortController();
  optionsAbort = controller;
  loadingOptions.value = true;
  optionsError.value = null;
  try {
    const res = await postJson<PlanOptionsRequest, OptionsResponse>(
      '/api/v1/optimizations/options',
      { plan: currentPlan.value },
      controller.signal,
    );
    if (controller.signal.aborted) return;
    const list = res.variables ?? [];
    offeredVariables.value = list;
    offeredSweeps.value = res.sweeps ?? [];
    initLeverSelection(list);
  } catch (err) {
    if (err instanceof DOMException && err.name === 'AbortError') return;
    if (optionsAbort !== controller) return;
    optionsError.value = err instanceof ApiError ? err.message : 'Unable to load search options.';
  } finally {
    if (optionsAbort === controller) {
      loadingOptions.value = false;
    }
  }
}

async function fetchSize(): Promise<void> {
  sizeAbort?.abort();
  const controller = new AbortController();
  sizeAbort = controller;
  sizing.value = true;
  sizeError.value = null;
  try {
    sizePreview.value = await postJson<PlanOptimizationRequest, SizeResponse>(
      '/api/v1/optimizations/size',
      buildOptimizationBody(),
      controller.signal,
    );
  } catch (err) {
    if (err instanceof DOMException && err.name === 'AbortError') return;
    if (sizeAbort !== controller) return;
    sizePreview.value = null;
    sizeError.value = err instanceof ApiError ? err.message : 'Unable to estimate search size.';
  } finally {
    if (sizeAbort === controller) {
      sizing.value = false;
    }
  }
}

function scheduleSize(): void {
  if (sizeTimer) clearTimeout(sizeTimer);
  sizeTimer = setTimeout(() => {
    void fetchSize();
  }, 250);
}

watch(
  [
    selectedGoals,
    extraSpendingFrom,
    minimumEstate,
    minimumReserve,
    selectedStressKeys,
    () => ({ ...enabledLevers }),
    () => Object.entries(leverChipSelection).map(([k, s]) => `${k}:${Array.from(s).join(',')}`),
    currentPlan,
  ],
  () => {
    scheduleSize();
  },
  { deep: true },
);

watch(planVersion, () => {
  if (running.value && activeSearchId.value) {
    void deleteJson(`/api/v1/optimizations/searches/${encodeURIComponent(activeSearchId.value)}`).catch(() => {});
  }
  runAbort?.abort();
  runAbort = null;
  stopProgressPolling();
  running.value = false;
  stopping.value = false;
  activeSearchId.value = null;
  progress.value = null;
  result.value = null;
  sweepResult.value = null;
  errorText.value = null;
  appliedNotice.value = null;
  appliedRowKey.value = null;
  selectedSweepKey.value = '';
  if (appliedTimer) {
    clearTimeout(appliedTimer);
    appliedTimer = null;
  }
  offeredVariables.value = [];
  offeredSweeps.value = [];
  optionsError.value = null;
  sizePreview.value = null;
  sizeError.value = null;
  if (sizeTimer) {
    clearTimeout(sizeTimer);
    sizeTimer = null;
  }
  sizeAbort?.abort();
  void fetchOptions();
  void fetchSize();
});

onMounted(() => {
  void loadStressPresets();
  void fetchOptions();
  void fetchSize();
});

function stopProgressPolling(): void {
  if (progressTimer) {
    clearInterval(progressTimer);
    progressTimer = null;
  }
}

onUnmounted(() => {
  if (running.value && activeSearchId.value) {
    void deleteJson(`/api/v1/optimizations/searches/${encodeURIComponent(activeSearchId.value)}`).catch(() => {});
  }
  if (sizeTimer) clearTimeout(sizeTimer);
  if (appliedTimer) clearTimeout(appliedTimer);
  stopProgressPolling();
  sizeAbort?.abort();
  optionsAbort?.abort();
  runAbort?.abort();
});

function startProgressPolling(searchId: string): void {
  stopProgressPolling();
  progressTimer = setInterval(async () => {
    try {
      progress.value = await getJson<Progress>(`/api/v1/optimizations/searches/${encodeURIComponent(searchId)}`);
    } catch {
      // 404 before start or after finish is normal.
    }
  }, 500);
}

async function stopSearch(): Promise<void> {
  if (!activeSearchId.value || stopping.value) return;
  stopping.value = true;
  try {
    await deleteJson(`/api/v1/optimizations/searches/${encodeURIComponent(activeSearchId.value)}`);
  } catch {
    // Ignore network errors on cancel.
  }
}

async function runOptimization(): Promise<void> {
  if (running.value) return;
  runAbort?.abort();
  const controller = new AbortController();
  runAbort = controller;
  const startVersion = planVersion.value;
  running.value = true;
  stopping.value = false;
  errorText.value = null;
  progress.value = null;
  result.value = null;
  sweepResult.value = null;
  appliedNotice.value = null;
  appliedRowKey.value = null;
  if (appliedTimer) {
    clearTimeout(appliedTimer);
    appliedTimer = null;
  }
  const searchId = `opt-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;
  activeSearchId.value = searchId;
  startProgressPolling(searchId);
  try {
    const sweepPayload = buildSweepPayload(searchId);
    if (sweepPayload) {
      const res = await postJson<PlanSweepRequest, SweepResponse>(
        '/api/v1/optimizations/sweeps',
        sweepPayload,
        controller.signal,
      );
      if (controller.signal.aborted || planVersion.value !== startVersion) return;
      sweepResult.value = res;
    } else {
      const res = await postJson<PlanOptimizationRequest, OptimizationResponse>(
        '/api/v1/optimizations',
        buildOptimizationBody(searchId),
        controller.signal,
      );
      if (controller.signal.aborted || planVersion.value !== startVersion) return;
      result.value = res;
    }
  } catch (err) {
    if ((err instanceof DOMException && err.name === 'AbortError') || controller.signal.aborted || planVersion.value !== startVersion) {
      return;
    }
    errorText.value = err instanceof ApiError ? err.message : 'Unable to run optimization.';
  } finally {
    if (runAbort === controller) {
      stopProgressPolling();
      running.value = false;
      stopping.value = false;
      activeSearchId.value = null;
      runAbort = null;
    }
  }
}

interface CandidateRow {
  key: string;
  label: string;
  data: OptimizationResult;
  isBaseline: boolean;
}

const candidateRows = computed<CandidateRow[]>(() => {
  const rows: CandidateRow[] = [];
  if (result.value?.best) {
    rows.push({ key: 'best', label: 'Best plan', data: result.value.best, isBaseline: false });
  }
  (result.value?.runnersUp ?? []).forEach((r, idx) => {
    rows.push({ key: `runner-${idx}`, label: `Runner-up ${idx + 1}`, data: r, isBaseline: false });
  });
  if (result.value?.plan) {
    rows.push({ key: 'plan', label: 'Current plan', data: result.value.plan, isBaseline: true });
  }
  return rows;
});

function applyChoicesToPlan(row: CandidateRow): void {
  const choices = row.data.choices ?? [];
  const next = JSON.parse(JSON.stringify(currentPlan.value)) as typeof currentPlan.value;
  let appliedCount = 0;
  const skipped: string[] = [];

  for (const choice of choices) {
    switch (choice._type) {
      case 'RETIREMENT_DATE': {
        const date = choice.dates?.[0];
        if (!date) break;
        next.people = (next.people ?? []).map((p): Person =>
          p._type === 'TAXPAYER' && p.id === choice.personId ? { ...p, retirementDate: date } : p,
        );
        appliedCount += 1;
        break;
      }
      case 'CPP_START_AGE': {
        const age = choice.ages?.[0];
        if (age === undefined) break;
        const person = (next.people ?? []).find(
          (p): p is Taxpayer => p._type === 'TAXPAYER' && p.id === choice.personId,
        );
        if (person) {
          const startsDate = { _type: 'AGE' as const, personId: choice.personId, age };
          next.people = (next.people ?? []).map((p): Person => {
            if (p._type !== 'TAXPAYER' || p.id !== choice.personId) return p;
            const nextCpp: NonNullable<Taxpayer['cpp']> = p.cpp
              ? p.cpp._type === 'EARNINGS'
                ? { ...p.cpp, starts: startsDate }
                : { ...p.cpp, starts: startsDate }
              : { _type: 'ESTIMATE', annualAt65: 0, starts: startsDate };
            return { ...p, cpp: nextCpp };
          });
          appliedCount += 1;
        } else {
          skipped.push(describeVariable(choice, currentPlan.value));
        }
        break;
      }
      case 'OAS_START_AGE': {
        const age = choice.ages?.[0];
        if (age === undefined) break;
        const startsDate = { _type: 'AGE' as const, personId: choice.personId, age };
        next.people = (next.people ?? []).map((p): Person =>
          p._type === 'TAXPAYER' && p.id === choice.personId
            ? { ...p, oas: { ...(p.oas ?? {}), starts: startsDate } }
            : p,
        );
        appliedCount += 1;
        break;
      }
      case 'CPP_SHARING': {
        const shared = choice.shared?.[0];
        if (shared === undefined) break;
        next.cppSharing = shared;
        appliedCount += 1;
        break;
      }
      case 'PENSION_SPLIT_SHARE': {
        const share = choice.shares?.[0];
        if (share === undefined) break;
        next.pensionIncomeSplitting = {
          _type: 'SHARE_OF_THE_MAXIMUM',
          pensionerId: choice.fromId,
          share,
        };
        appliedCount += 1;
        break;
      }
      case 'DRAWDOWN_SPLIT': {
        const split = choice.splits?.[0];
        if (!split) break;
        next.drawdown = { ...(next.drawdown ?? {}), split };
        appliedCount += 1;
        break;
      }
      case 'STRATEGY': {
        const preset = choice.presets?.[0];
        if (!preset) break;
        next.drawdown = {
          ...(next.drawdown ?? {}),
          split: preset.split,
          ...(preset.sources ? { sources: preset.sources } : {}),
          ...(preset.incomeTargets ? { incomeTargets: preset.incomeTargets } : {}),
          ...(preset.gisCeiling ? { gisCeiling: preset.gisCeiling } : {}),
        };
        appliedCount += 1;
        break;
      }
      case 'SOURCE_ORDER': {
        const order = choice.orders?.[0];
        if (order?.sources) {
          next.drawdown = { ...(next.drawdown ?? {}), sources: order.sources };
          appliedCount += 1;
        } else {
          skipped.push(describeVariable(choice, currentPlan.value));
        }
        break;
      }
      case 'INCOME_FLOOR': {
        const floor = choice.floors?.[0];
        if (floor === undefined) break;
        const targets = next.drawdown?.incomeTargets ?? [];
        next.drawdown = {
          ...(next.drawdown ?? {}),
          incomeTargets: targets.map((t): IncomeTarget =>
            t.id === choice.targetId ? { ...t, floor: { _type: 'FIXED', value: floor } } : t,
          ),
        };
        appliedCount += 1;
        break;
      }
      case 'INCOME_CEILING': {
        const ceiling = choice.ceilings?.[0];
        if (ceiling === undefined) break;
        const targets = next.drawdown?.incomeTargets ?? [];
        next.drawdown = {
          ...(next.drawdown ?? {}),
          incomeTargets: targets.map((t): IncomeTarget =>
            t.id === choice.targetId ? { ...t, ceiling: { _type: 'FIXED', value: ceiling } } : t,
          ),
        };
        appliedCount += 1;
        break;
      }
      case 'RRSP_DEDUCTION_FLOOR': {
        const floor = choice.floors?.[0];
        if (floor === undefined) break;
        const list = [...(next.drawdown?.rrspDeductions ?? [])];
        const idx = list.findIndex((r) => r.personId === choice.personId);
        const updated = { personId: choice.personId, floor: { _type: 'FIXED' as const, value: floor } };
        if (idx >= 0) {
          list[idx] = { ...list[idx], ...updated };
        } else {
          list.push(updated);
        }
        next.drawdown = { ...(next.drawdown ?? {}), rrspDeductions: list };
        appliedCount += 1;
        break;
      }
      case 'INCOME_AMOUNT': {
        const value = choice.amounts?.[0];
        if (value === undefined) break;
        next.incomes = (next.incomes ?? []).map((inc): Income =>
          inc.id === choice.incomeId ? { ...inc, amount: { _type: 'FIXED', value } } : inc,
        );
        appliedCount += 1;
        break;
      }
      case 'INCOME_END': {
        const end = choice.ends?.[0];
        next.incomes = (next.incomes ?? []).map((inc): Income =>
          inc.id === choice.incomeId ? { ...inc, ends: end } : inc,
        );
        appliedCount += 1;
        break;
      }
      case 'SALARY_TARGET': {
        const target = choice.targets?.[0];
        if (!target) break;
        next.incomes = (next.incomes ?? []).map((inc): Income =>
          inc.id === choice.incomeId ? { ...inc, amount: target } : inc,
        );
        appliedCount += 1;
        break;
      }
      case 'RRIF_CONVERSION': {
        const converts = choice.converts?.[0];
        if (!converts) break;
        const list = [...(next.drawdown?.conversions ?? [])];
        const idx = list.findIndex((c) => c._type === 'RRIF' && c.accountId === choice.accountId);
        const existing = idx >= 0 ? list[idx] : undefined;
        if (idx >= 0 && existing?._type === 'RRIF') {
          list[idx] = { ...existing, accountId: choice.accountId, converts };
        } else {
          list.push({ _type: 'RRIF', accountId: choice.accountId, converts });
        }
        next.drawdown = { ...(next.drawdown ?? {}), conversions: list };
        appliedCount += 1;
        break;
      }
      case 'LIF_CONVERSION': {
        const converts = choice.converts?.[0];
        if (!converts) break;
        const list = [...(next.drawdown?.conversions ?? [])];
        const idx = list.findIndex((c) => c._type === 'LIF' && c.accountId === choice.accountId);
        const existing = idx >= 0 ? list[idx] : undefined;
        if (idx >= 0 && existing?._type === 'LIF') {
          list[idx] = { ...existing, accountId: choice.accountId, converts };
        } else {
          list.push({ _type: 'LIF', accountId: choice.accountId, converts });
        }
        next.drawdown = { ...(next.drawdown ?? {}), conversions: list };
        appliedCount += 1;
        break;
      }
      default:
        skipped.push(describeVariable(choice, currentPlan.value));
    }
  }

  currentPlan.value = next;
  appliedRowKey.value = row.key;
  appliedNotice.value =
    skipped.length > 0
      ? `Applied ${Count.format(appliedCount)} changes from ${row.label}; edit manually: ${skipped.join(', ')}. Re-run Forecast to update results.`
      : `Applied ${Count.format(appliedCount)} changes from ${row.label}. Re-run Forecast to update results.`;

  if (appliedTimer) clearTimeout(appliedTimer);
  appliedTimer = setTimeout(() => {
    appliedRowKey.value = null;
  }, 3500);
}

type SensitivityRow = NonNullable<OptimizationResponse['sensitivity']>[number];
type StressCaseResult = NonNullable<NonNullable<OptimizationResponse['bestUnderStress']>['cases']>[number];

const bestStressCases = computed<StressCaseResult[]>(
  () => result.value?.bestUnderStress?.cases ?? [],
);

const bestStressShortCount = computed<number>(
  () => bestStressCases.value.filter((c) => Boolean(c.outcome?.firstShortfallYear)).length,
);

watch(bestStressCases, (cases) => {
  bestStressExpanded.value = cases.some((c) => Boolean(c.outcome?.firstShortfallYear));
});

const bestStressColumns: ReadonlyArray<DataTableColumn<StressCaseResult>> = [
  { key: 'case', label: 'Stress case', sticky: true, bold: true, value: (c) => stressCaseLabel(c.stressCase) },
  {
    key: 'status',
    label: 'Status',
    value: (c) => (c.outcome?.firstShortfallYear ? `Short from ${Year.format(c.outcome.firstShortfallYear)}` : 'Funded'),
  },
  {
    key: 'estate',
    label: 'To heirs',
    align: 'right',
    tabular: true,
    value: (c) => c.outcome?.amounts?.real?.toHeirs,
    format: (v) => Money.format(typeof v === 'number' ? v : undefined),
  },
];

const candidateColumns = computed<ReadonlyArray<DataTableColumn<CandidateRow>>>(() => [
  { key: 'candidate', label: 'Candidate', sticky: true, bold: true, cellClass: 'name-cell', value: (r) => r.label },
  {
    key: 'status',
    label: 'Status',
    value: (r) => (r.data.feasible ? 'Feasible' : r.data.stressSkipped ? 'Stress skipped' : 'Infeasible'),
  },
  {
    key: 'amount',
    label: primaryGoal.value === 'EARLIEST_RETIREMENT' ? 'Retired' : 'Amount',
    align: 'right',
    tabular: true,
    value: (r) => (primaryGoal.value === 'EARLIEST_RETIREMENT' ? r.data.outcome?.retired : r.data.amount),
    format: (_v, r) =>
      primaryGoal.value === 'EARLIEST_RETIREMENT'
        ? Day.format(r.data.outcome?.retired)
        : Money.format(r.data.amount),
  },
  {
    key: 'change',
    label: 'Change vs plan',
    align: 'right',
    tabular: true,
    value: (r) => (r.isBaseline ? undefined : r.data.change),
    format: (_v, r) => {
      if (r.isBaseline) return '—';
      const base = Money.format(r.data.change);
      return r.data.changeRate !== undefined ? `${base} (${Rate.format(r.data.changeRate)})` : base;
    },
  },
  {
    key: 'choices',
    label: 'Choices',
    value: (r) =>
      (r.data.choices ?? []).map((ch) => formatChoice(ch, currentPlan.value, offeredVariables.value)).join('; ') ||
      'Current settings',
  },
  { key: 'action', label: 'Action', headerClass: 'action-col', cellClass: 'action-col', csvIgnore: true },
]);

const sensitivityColumns = computed<ReadonlyArray<DataTableColumn<SensitivityRow>>>(() => [
  {
    key: 'choice',
    label: 'Best choice',
    sticky: true,
    bold: true,
    value: (s) => (s.choice ? formatChoice(s.choice, currentPlan.value, offeredVariables.value) : undefined),
  },
  {
    key: 'next',
    label: 'Next best alternative',
    value: (s) => (s.next ? formatChoice(s.next, currentPlan.value, offeredVariables.value) : undefined),
  },
  {
    key: 'change',
    label: 'Difference vs best',
    align: 'right',
    tabular: true,
    value: (s) => s.change,
    format: (v) => Money.format(typeof v === 'number' ? v : undefined),
  },
  { key: 'nearBest', label: 'Near best', value: (s) => (s.nearBest ? 'Yes' : 'No') },
]);

const sweepColumns = computed<ReadonlyArray<DataTableColumn<SweepPoint>>>(() => [
  {
    key: 'point',
    label: sweepResult.value?.sweep?._type === 'LAW' ? 'Tax rules' : 'Rate',
    sticky: true,
    bold: true,
    tabular: true,
    value: (p) =>
      p.asGiven
        ? 'Law as written'
        : p.rate !== undefined
          ? Rate.format(p.rate)
          : stressCaseLabel(p.lawChange),
  },
  {
    key: 'status',
    label: 'Status',
    value: (p) => (p.best?.feasible ? 'Feasible' : 'Infeasible'),
  },
  {
    key: 'best',
    label: primaryGoal.value === 'EARLIEST_RETIREMENT' ? 'Retired' : 'Best amount',
    align: 'right',
    tabular: true,
    value: (p) => (primaryGoal.value === 'EARLIEST_RETIREMENT' ? p.best?.outcome?.retired : p.best?.amount),
    format: (_v, p) =>
      primaryGoal.value === 'EARLIEST_RETIREMENT'
        ? Day.format(p.best?.outcome?.retired)
        : Money.format(p.best?.amount),
  },
  {
    key: 'change',
    label: 'Gain vs plan',
    align: 'right',
    tabular: true,
    value: (p) => p.best?.change,
    format: (v) => Money.format(typeof v === 'number' ? v : undefined),
  },
  {
    key: 'choices',
    label: 'Winning choices',
    value: (p) =>
      (p.best?.choices ?? []).map((ch) => formatChoice(ch, currentPlan.value, offeredVariables.value)).join('; ') ||
      'Current settings',
  },
]);
const comparisonGoals = computed<Goal[]>(() => result.value?.goalComparison?.goals ?? []);

const comparisonRows = computed<ComparisonRow[]>(
  () => result.value?.goalComparison?.candidates ?? [],
);

function describeChoicesList(choices: readonly DecisionVariable[] | undefined): string[] {
  return (choices ?? []).map((ch) => formatChoice(ch, currentPlan.value, offeredVariables.value));
}

watch(result, (res) => {
  if (!res) {
    setOptimizerCandidates([]);
    return;
  }
  const list: OptimizerCandidateOption[] = [];
  const candidates = res.goalComparison?.candidates ?? [];
  if (candidates.length > 0) {
    candidates.forEach((row, idx) => {
      if (row.asGiven) return;
      list.push({
        id: `cmp-${idx}`,
        label: comparisonRowLabel(row),
        choices: row.choices ?? [],
        descriptions: describeChoicesList(row.choices),
      });
    });
  } else if (res.best) {
    list.push({
      id: 'best',
      label: 'Best plan',
      choices: res.best.choices ?? [],
      descriptions: describeChoicesList(res.best.choices),
    });
    (res.runnersUp ?? []).slice(0, 5).forEach((r, idx) => {
      list.push({
        id: `runner-${idx}`,
        label: `Runner-up ${idx + 1}`,
        choices: r.choices ?? [],
        descriptions: describeChoicesList(r.choices),
      });
    });
  }
  setOptimizerCandidates(list);
});

async function inspectCandidate(label: string, choices: readonly DecisionVariable[] | undefined): Promise<void> {
  const descriptions = describeChoicesList(choices);
  await inspectOptimizerCandidate({
    label,
    description: descriptions.join('; '),
    choices: choices ?? [],
    returnTo: 'optimize',
  });
}

async function compareCandidate(
  id: string,
  label: string,
  choices: readonly DecisionVariable[] | undefined,
): Promise<void> {
  await openOptimizerComparison({
    id,
    label,
    choices: [...(choices ?? [])],
    descriptions: describeChoicesList(choices),
  });
}

function comparisonRowLabel(row: ComparisonRow): string {
  const won = (row.bestFor ?? []).map((g) => GOAL_LABELS[g]);
  if (won.length === comparisonGoals.value.length && won.length > 1) {
    return 'Best for all goals';
  }
  if (won.length > 0) {
    return `Best: ${won.join(', ')}`;
  }
  if (row.asGiven) return 'Current plan';
  return row.paretoOptimal ? 'Trade-off (Pareto)' : 'Alternative';
}

function scoreForGoal(row: ComparisonRow, g: Goal): GoalScore | undefined {
  return (row.scores ?? []).find((s) => s.goal === g);
}

function applyComparisonRow(row: ComparisonRow): void {
  const idx = comparisonRows.value.indexOf(row);
  const synthetic: CandidateRow = {
    key: `cmp-${idx}`,
    label: comparisonRowLabel(row),
    data: {
      choices: row.choices ?? [],
      outcome: row.outcome,
      feasible: row.feasible,
      stressSkipped: false,
      belowMinimumEstate: false,
      belowMinimumReserve: false,
      stressShortfalls: [],
      amount: row.scores?.[0]?.amount ?? 0,
      score: row.scores?.[0]?.score ?? 0,
      change: row.scores?.[0]?.change ?? 0,
    },
    isBaseline: Boolean(row.asGiven),
  };
  applyChoicesToPlan(synthetic);
}

const comparisonColumns = computed<ReadonlyArray<DataTableColumn<ComparisonRow>>>(() => [
  {
    key: 'strategy',
    label: 'Strategy',
    sticky: true,
    bold: true,
    cellClass: 'name-cell',
    value: (row) => comparisonRowLabel(row),
  },
  {
    key: 'status',
    label: 'Status',
    value: (row) => (row.feasible ? 'Feasible' : 'Infeasible'),
  },
  ...comparisonGoals.value.map(
    (g): DataTableColumn<ComparisonRow> => ({
      key: `goal-${g}`,
      label: GOAL_LABELS[g],
      align: 'right',
      tabular: true,
      value: (row) =>
        g === 'EARLIEST_RETIREMENT' ? row.outcome?.retired : scoreForGoal(row, g)?.amount,
      format: (_v, row) => {
        const s = scoreForGoal(row, g);
        if (!s) return '—';
        if (g === 'EARLIEST_RETIREMENT') return Day.format(row.outcome?.retired);
        return Money.format(s.amount);
      },
    }),
  ),
  {
    key: 'choices',
    label: 'Choices',
    value: (row) =>
      (row.choices ?? []).map((ch) => formatChoice(ch, currentPlan.value, offeredVariables.value)).join('; ') ||
      'Current settings',
  },
  { key: 'action', label: 'Action', headerClass: 'action-col', cellClass: 'action-col', csvIgnore: true },
]);

</script>

<template>
  <div class="optimize-view">
    <PageHeader
      title="Optimize"
      subtitle="Search combinations of retirement, pension, and corporate drawdown decisions"
      guide="optimize"
      dollars
    >
      <template #actions>
        <button
          v-if="running"
          type="button"
          class="btn-danger"
          :disabled="stopping"
          @click="stopSearch"
        >
          <span class="icon icon-sm" aria-hidden="true">stop_circle</span>
          <span>{{ stopping ? 'Stopping…' : 'Stop' }}</span>
        </button>
        <button v-else type="button" class="btn-primary" @click="runOptimization">
          <span class="icon icon-sm" aria-hidden="true">auto_awesome</span>
          <span>{{ activeSweep ? 'Run sweep' : 'Run optimization' }}</span>
        </button>
      </template>
    </PageHeader>

    <p v-if="errorText" class="error-text" role="alert">{{ errorText }}</p>
    <p v-if="inspectCandidateError" class="error-text" role="alert">{{ inspectCandidateError }}</p>
    <p v-if="appliedNotice" class="applied-banner" role="status">
      <span class="icon icon-sm" aria-hidden="true">check_circle</span>
      <span>{{ appliedNotice }}</span>
    </p>

    <div class="cards-stack">
      <SectionCard
        title="Goals & constraints"
        subtitle="Select one or more goals to compare winning strategies side by side"
        guide="optimize"
      >
        <template #actions>
          <span class="active-count-badge tabular-nums">
            {{ Count.format(selectedGoals.length) }} of {{ Count.format(GOAL_OPTIONS.length) }} selected
          </span>
          <button
            v-if="selectedGoals.length < GOAL_OPTIONS.length"
            type="button"
            class="btn-ghost"
            @click="selectAllGoals"
          >
            Select all
          </button>
        </template>

        <div class="radio-grid">
          <label
            v-for="opt in GOAL_OPTIONS"
            :key="opt.value"
            class="radio-card"
            :class="{ active: selectedGoals.includes(opt.value) }"
          >
            <input
              type="checkbox"
              :checked="selectedGoals.includes(opt.value)"
              :disabled="selectedGoals.length === 1 && selectedGoals.includes(opt.value)"
              @change="toggleGoal(opt.value)"
            />
            <span class="radio-copy">
              <span class="radio-title">{{ opt.label }}</span>
              <span class="radio-hint">{{ opt.hint }}</span>
            </span>
          </label>
        </div>

        <div class="constraints-grid">
          <label v-if="selectedGoals.includes('HIGHEST_SPENDING')" class="field">
            <span class="field-label">Extra spending starts</span>
            <select v-model="extraSpendingFrom" class="text-input">
              <option value="RETIREMENT">From retirement</option>
              <option value="START">From plan start</option>
            </select>
          </label>

          <label class="field">
            <span class="field-label">Minimum after-tax estate</span>
            <MoneyInput v-model="minimumEstate" placeholder="Any" />
          </label>

          <label class="field">
            <span class="field-label">Minimum annual reserve</span>
            <MoneyInput v-model="minimumReserve" placeholder="None" />
          </label>

          <label v-if="offeredSweeps.length > 0" class="field">
            <span class="field-label">Sweep across</span>
            <select v-model="selectedSweepKey" class="text-input">
              <option value="">None (single search)</option>
              <option v-for="s in offeredSweeps" :key="sweepKeyOf(s)" :value="sweepKeyOf(s)">
                {{ sweepLabel(s) }}
              </option>
            </select>
          </label>
        </div>

        <div v-if="activeSweep" class="sweep-chips-row">
          <span class="sub-label">
            {{ activeSweep._type === 'LAW' ? 'Tax rules to compare' : `${sweepLabel(activeSweep)} rates to compare` }}
          </span>
          <div class="chip-row">
            <template v-if="activeSweep._type === 'ASSUMPTION'">
              <button
                v-for="r in activeSweep.rates ?? []"
                :key="r"
                type="button"
                class="val-chip tabular-nums"
                :class="{ selected: selectedSweepRates.includes(r) }"
                :aria-pressed="selectedSweepRates.includes(r)"
                @click="toggleSweepRate(r)"
              >
                {{ Rate.format(r) }}
              </button>
            </template>
            <template v-else>
              <button
                v-for="c in activeSweep.cases ?? []"
                :key="JSON.stringify(c)"
                type="button"
                class="val-chip"
                :class="{ selected: selectedLawCaseKeys.includes(JSON.stringify(c)) }"
                :aria-pressed="selectedLawCaseKeys.includes(JSON.stringify(c))"
                @click="toggleLawCase(JSON.stringify(c))"
              >
                {{ stressCaseLabel(c) }}
              </button>
            </template>
          </div>
        </div>

        <AdvancedToggle
          v-if="stressPresets.length > 0"
          label="Stress cases to hold to"
          :count="selectedStressKeys.length"
          summary="Require winning plans to stay funded under selected stress cases"
        >
          <div class="chip-row">
            <button
              v-for="p in stressPresets"
              :key="p.preset"
              type="button"
              class="val-chip"
              :class="{ selected: Boolean(p.preset && selectedStressKeys.includes(p.preset)) }"
              :aria-pressed="Boolean(p.preset && selectedStressKeys.includes(p.preset))"
              @click="p.preset && toggleStressPreset(p.preset)"
            >
              {{ stressPresetLabel(p.preset) }}
            </button>
          </div>
        </AdvancedToggle>
      </SectionCard>

      <SectionCard
        title="Decision levers"
        subtitle="Enable only the decisions you want to vary, and narrow candidate values with chips"
        guide="optimize"
      >
        <template #actions>
          <span class="active-count-badge tabular-nums">
            {{ Count.format(totalActiveLevers) }} of {{ Count.format(offeredEntries.length) }} active
          </span>
          <button type="button" class="btn-ghost" @click="expandAllCategories">
            Expand all
          </button>
          <button type="button" class="btn-ghost" @click="collapseInactiveCategories">
            Collapse inactive
          </button>
          <button type="button" class="btn-ghost" @click="resetLeversToDefaults">
            Defaults
          </button>
          <button type="button" class="btn-ghost" :disabled="totalActiveLevers === 0" @click="clearAllLevers">
            Clear all
          </button>
        </template>

        <p v-if="loadingOptions" class="muted-note">Loading available decisions…</p>
        <p v-else-if="optionsError" class="error-text" role="alert">{{ optionsError }}</p>
        <p v-else-if="categoryGroups.length === 0" class="muted-note">
          No decision levers offered for the current plan.
        </p>

        <div v-else class="category-list">
          <div v-for="group in categoryGroups" :key="group.id" class="category-card">
            <div class="category-header">
              <button
                type="button"
                class="category-toggle"
                :aria-expanded="expandedCategories[group.id]"
                @click="expandedCategories[group.id] = !expandedCategories[group.id]"
              >
                <span class="icon icon-sm" aria-hidden="true">
                  {{ expandedCategories[group.id] ? 'expand_more' : 'chevron_right' }}
                </span>
                <span class="category-titles">
                  <span class="category-name">{{ group.title }}</span>
                  <span class="category-desc">{{ group.description }}</span>
                </span>
              </button>
              <div class="category-controls">
                <span
                  class="cat-badge tabular-nums"
                  :class="{ hasActive: group.activeCount > 0 }"
                >
                  {{ Count.format(group.activeCount) }} of {{ Count.format(group.entries.length) }} active
                </span>
                <button type="button" class="mini-link" @click="setCategoryAll(group.id, true)">All</button>
                <button type="button" class="mini-link" @click="setCategoryAll(group.id, false)">None</button>
              </div>
            </div>

            <div v-if="expandedCategories[group.id]" class="category-body">
              <div
                v-for="entry in group.entries"
                :key="entry.key"
                class="lever-row"
                :class="{ active: enabledLevers[entry.key] }"
              >
                <div class="lever-header">
                  <label class="lever-check">
                    <input
                      type="checkbox"
                      :checked="Boolean(enabledLevers[entry.key])"
                      @change="toggleLever(entry.key)"
                    />
                    <span class="lever-title">{{ entry.title }}</span>
                    <span
                      v-if="!enabledLevers[entry.key] && ownValueLabel(entry.offer, currentPlan)"
                      class="lever-own-hint tabular-nums"
                    >
                      Plan: {{ ownValueLabel(entry.offer, currentPlan) }}
                    </span>
                  </label>
                  <div
                    v-if="enabledLevers[entry.key] && leverCandidateCount(entry) > 1"
                    class="lever-chip-actions"
                  >
                    <button type="button" class="mini-link" @click="setLeverChipsAll(entry, true)">All</button>
                    <button type="button" class="mini-link" @click="setLeverChipsAll(entry, false)">None</button>
                  </div>
                </div>

                <div v-if="enabledLevers[entry.key]" class="chip-row lever-chips">
                  <button
                    v-for="chip in buildOfferChips(entry.offer, leverChipSelection[entry.key], currentPlan)"
                    :key="chip.key"
                    type="button"
                    class="val-chip"
                    :class="{ selected: chip.selected, own: chip.isOwn }"
                    :aria-pressed="chip.selected"
                    :title="chip.isOwn ? 'Your plan’s own value: always tried' : 'Toggle candidate value'"
                    @click="toggleChip(entry, chip.key, chip.isOwn)"
                  >
                    <span>{{ chip.label }}</span>
                    <span v-if="chip.isOwn" class="own-tag">plan</span>
                  </button>
                  <span v-if="(leverChipSelection[entry.key]?.size ?? 0) === 0" class="lever-empty-hint">
                    Pick at least one value to include in search
                  </span>
                </div>
              </div>
            </div>
          </div>
        </div>
      </SectionCard>

      <div class="run-bar">
        <div class="run-bar-info">
          <template v-if="running && progress">
            <span class="run-status tabular-nums">
              {{ Count.format(progress.runs) }} of at most {{ Count.format(progress.mostRuns) }} plans tried
            </span>
          </template>
          <span v-else class="run-status">{{ sizeSummaryText }}</span>
        </div>
        <div class="run-bar-actions">
          <button
            v-if="running"
            type="button"
            class="btn-danger"
            :disabled="stopping"
            @click="stopSearch"
          >
            <span class="icon icon-sm" aria-hidden="true">stop_circle</span>
            <span>{{ stopping ? 'Stopping…' : 'Stop' }}</span>
          </button>
          <button v-else type="button" class="btn-primary" @click="runOptimization">
            <span class="icon icon-sm" aria-hidden="true">auto_awesome</span>
            <span>{{ activeSweep ? 'Run sweep' : 'Run optimization' }}</span>
          </button>
        </div>
      </div>

      <template v-if="result">
        <p v-if="result.stopped" class="info-banner">
          Stopped early — showing the best of {{ Count.format(result.runs) }} plans tried so far.
        </p>

        <SectionCard
          v-if="comparisonRows.length > 0 && comparisonGoals.length > 1"
          title="Goal comparison"
          :subtitle="`Distinct winners and trade-offs across ${Count.format(comparisonGoals.length)} selected goals (${Count.format(result.runs)} unique plans projected)`"
          guide="optimize"
        >
          <DataTable
            :columns="comparisonColumns"
            :rows="comparisonRows"
            :row-key="(_row, i) => `cmp-${i}`"
            csv-name="optimize-goal-comparison"
          >
            <template #cell-status="{ row }">
              <span class="status-badge" :class="row.feasible ? 'funded' : 'short'">
                {{ row.feasible ? 'Feasible' : 'Infeasible' }}
              </span>
            </template>
            <template v-for="g in comparisonGoals" :key="g" #[`cell-goal-${g}`]="{ row }">
              <div class="goal-cell" :class="{ 'goal-best': scoreForGoal(row, g)?.best }">
                <span class="goal-val tabular-nums">
                  {{
                    g === 'EARLIEST_RETIREMENT'
                      ? Day.format(row.outcome?.retired)
                      : Money.format(scoreForGoal(row, g)?.amount)
                  }}
                </span>
                <span
                  v-if="!row.asGiven && g !== 'EARLIEST_RETIREMENT' && scoreForGoal(row, g)?.change !== undefined"
                  class="goal-delta tabular-nums"
                >
                  {{ Money.format(scoreForGoal(row, g)?.change) }}
                </span>
              </div>
            </template>
            <template #cell-action="{ row }">
              <div v-if="!row.asGiven" class="row-actions">
                <button
                  type="button"
                  class="btn-apply"
                  :disabled="isInspectingCandidate"
                  @click="inspectCandidate(comparisonRowLabel(row), row.choices)"
                >
                  Inspect
                </button>
                <button
                  type="button"
                  class="btn-apply"
                  @click="compareCandidate(`cmp-${comparisonRows.indexOf(row)}`, comparisonRowLabel(row), row.choices)"
                >
                  Compare
                </button>
                <button
                  type="button"
                  class="btn-apply"
                  @click="applyComparisonRow(row)"
                >
                  {{ appliedRowKey === `cmp-${comparisonRows.indexOf(row)}` ? 'Applied' : 'Apply' }}
                </button>
              </div>
              <span v-else class="muted-note">—</span>
            </template>
          </DataTable>
        </SectionCard>

        <SectionCard
          v-if="result.best"
          :title="comparisonGoals.length > 1 ? `Best for ${GOAL_LABELS[primaryGoal]}` : 'Best plan found'"
          :subtitle="`${Count.format(result.runs)} plans projected`"
          :accent="result.best.feasible ? 'funded' : 'shortfall'"
        >
          <template #actions>
            <button
              type="button"
              class="btn-secondary"
              :disabled="isInspectingCandidate"
              @click="inspectCandidate('Best plan', result.best!.choices)"
            >
              <span class="icon icon-sm" aria-hidden="true">monitoring</span>
              <span>{{ isInspectingCandidate ? 'Projecting…' : 'Inspect in Results' }}</span>
            </button>
            <button
              type="button"
              class="btn-secondary"
              @click="compareCandidate('best', 'Best plan', result.best!.choices)"
            >
              <span class="icon icon-sm" aria-hidden="true">compare_arrows</span>
              <span>Compare vs. current</span>
            </button>
            <button
              type="button"
              class="btn-primary"
              @click="applyChoicesToPlan({ key: 'best', label: 'Best plan', data: result.best!, isBaseline: false })"
            >
              <span class="icon icon-sm" aria-hidden="true">check</span>
              <span>{{ appliedRowKey === 'best' ? 'Applied' : 'Apply to plan' }}</span>
            </button>
          </template>

          <div class="best-headline">
            <span class="best-amount tabular-nums">
              {{
                primaryGoal === 'EARLIEST_RETIREMENT'
                  ? Day.format(result.best.outcome?.retired)
                  : Money.format(result.best.amount)
              }}
            </span>
            <span v-if="result.best.change !== undefined" class="best-delta tabular-nums">
              {{ Money.format(result.best.change) }}
              <template v-if="result.best.changeRate !== undefined">
                ({{ Rate.format(result.best.changeRate) }})
              </template>
              vs current plan
            </span>
          </div>

          <p v-if="result.planNearBest" class="muted-note">
            Your current plan is already near best — the difference is small.
          </p>

          <ul v-if="(result.best.choices ?? []).length > 0" class="choices-list">
            <li v-for="(ch, idx) in result.best.choices ?? []" :key="idx">
              {{ formatChoice(ch, currentPlan, offeredVariables) }}
            </li>
          </ul>
          <p v-else class="muted-note">Current plan settings are already optimal among the selected levers.</p>
        </SectionCard>

        <SectionCard
          v-if="bestStressCases.length > 0"
          title="Best plan under stress"
          subtitle="How the winning plan holds up under each stress case"
          guide="stress"
        >
          <template #actions>
            <span
              class="status-badge tabular-nums"
              :class="bestStressShortCount === 0 ? 'funded' : 'short'"
            >
              {{
                bestStressShortCount === 0
                  ? `All ${Count.format(bestStressCases.length)} passed`
                  : `${Count.format(bestStressShortCount)} of ${Count.format(bestStressCases.length)} short`
              }}
            </span>
            <button
              type="button"
              class="btn-ghost"
              :aria-expanded="bestStressExpanded"
              @click="bestStressExpanded = !bestStressExpanded"
            >
              {{ bestStressExpanded ? 'Hide' : 'Show details' }}
            </button>
          </template>
          <DataTable
            v-if="bestStressExpanded"
            :columns="bestStressColumns"
            :rows="bestStressCases"
            :row-key="(_c, i) => i"
            csv-name="optimize-best-stress"
          />
          <p v-else class="muted-note">
            All {{ Count.format(bestStressCases.length) }} stress cases stayed funded. Click Show details to inspect.
          </p>
        </SectionCard>

        <SectionCard
          v-if="(result.sensitivity ?? []).length > 0"
          title="What each decision is worth"
          subtitle="Impact of changing each winning lever alone to its next best value"
          guide="optimize"
        >
          <DataTable
            :columns="sensitivityColumns"
            :rows="result.sensitivity ?? []"
            :row-key="(_s, idx) => idx"
            csv-name="optimize-sensitivity"
          />
        </SectionCard>

        <SectionCard
          title="Other plans tried"
          :subtitle="`Best, runners-up, and baseline across ${Count.format(result.runs)} projected plans`"
          guide="optimize"
        >
          <DataTable
            :columns="candidateColumns"
            :rows="candidateRows"
            :row-key="(row) => row.key"
            csv-name="optimize-results"
          >
            <template #cell-status="{ row }">
              <span class="status-badge" :class="row.data.feasible ? 'funded' : 'short'">
                {{ row.data.feasible ? 'Feasible' : row.data.stressSkipped ? 'Stress skipped' : 'Infeasible' }}
              </span>
            </template>
            <template #cell-action="{ row }">
              <div v-if="!row.isBaseline" class="row-actions">
                <button
                  type="button"
                  class="btn-apply"
                  :disabled="isInspectingCandidate"
                  @click="inspectCandidate(row.label, row.data.choices)"
                >
                  Inspect
                </button>
                <button
                  type="button"
                  class="btn-apply"
                  @click="compareCandidate(row.key, row.label, row.data.choices)"
                >
                  Compare
                </button>
                <button
                  type="button"
                  class="btn-apply"
                  @click="applyChoicesToPlan(row)"
                >
                  {{ appliedRowKey === row.key ? 'Applied' : 'Apply' }}
                </button>
              </div>
              <span v-else class="muted-note">—</span>
            </template>
          </DataTable>
        </SectionCard>
      </template>

      <SectionCard
        v-if="sweepResult"
        :title="`Sweep results · ${sweepResult.sweep ? sweepLabel(sweepResult.sweep) : 'Comparison'}`"
        subtitle="Best plan found at each assumption rate or tax-rule case"
        guide="optimize"
      >
        <p v-if="sweepResult.stopped" class="info-banner">
          Stopped early — showing the sweep points completed so far.
        </p>
        <DataTable
          :columns="sweepColumns"
          :rows="sweepResult.points ?? []"
          :row-key="(_p, i) => i"
          csv-name="optimize-sweep"
        />
      </SectionCard>
    </div>
  </div>
</template>

<style scoped>
.cards-stack {
  display: flex;
  flex-direction: column;
  gap: var(--space-lg);
}

.radio-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(230px, 1fr));
  gap: 10px;
}

.radio-card {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: var(--color-surface-card);
  cursor: pointer;
}

.radio-card.active {
  border-color: var(--color-primary);
  background: var(--color-primary-container);
}

.radio-copy {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.radio-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.radio-hint {
  font-size: 11px;
  color: var(--color-muted);
  line-height: 15px;
}

.constraints-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
  gap: 14px;
  margin-top: 16px;
  align-items: start;
}

.grid-3 {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.field-label {
  font-size: 12px;
  font-weight: 500;
  color: var(--color-on-surface);
}

.sweep-chips-row {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px solid var(--color-border);
}

.sub-label {
  font-size: 12px;
  font-weight: 500;
  color: var(--color-on-surface-variant);
}

.active-count-badge {
  display: inline-flex;
  align-items: center;
  padding: 2px 9px;
  border-radius: var(--radius-full);
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
  font-size: 12px;
  font-weight: 600;
}

.btn-ghost {
  height: 28px;
  padding: 0 8px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: var(--color-surface-card);
  color: var(--color-on-surface-variant);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.btn-ghost:hover:not(:disabled) {
  background: var(--color-surface-subtle);
  color: var(--color-on-surface);
}

.btn-ghost:disabled {
  opacity: 0.45;
  cursor: default;
}

.category-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.category-card {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  background: var(--color-surface-card);
  overflow: hidden;
}

.category-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 14px;
  background: var(--color-surface-subtle);
  flex-wrap: wrap;
}

.category-toggle {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  border: none;
  background: transparent;
  color: var(--color-on-surface);
  text-align: left;
  cursor: pointer;
  padding: 0;
}

.category-titles {
  display: flex;
  flex-direction: column;
  gap: 1px;
}

.category-name {
  font-size: 13px;
  font-weight: 600;
}

.category-desc {
  font-size: 11px;
  color: var(--color-muted);
}

.category-controls {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.cat-badge {
  display: inline-flex;
  align-items: center;
  padding: 2px 8px;
  border-radius: var(--radius-full);
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  color: var(--color-muted);
  font-size: 11px;
  font-weight: 500;
}

.cat-badge.hasActive {
  background: var(--color-primary-container);
  border-color: var(--color-primary);
  color: var(--color-on-primary-container);
  font-weight: 600;
}

.mini-link {
  border: none;
  background: transparent;
  color: var(--color-primary);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  padding: 2px 4px;
}

.mini-link:hover {
  text-decoration: underline;
}

.category-body {
  display: flex;
  flex-direction: column;
  border-top: 1px solid var(--color-border);
}

.lever-row {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px 14px;
  border-bottom: 1px solid var(--color-border);
}

.lever-row:last-child {
  border-bottom: none;
}

.lever-row.active {
  background: var(--color-surface);
}

.lever-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.lever-chip-actions {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.lever-empty-hint {
  align-self: center;
  font-size: 11px;
  color: var(--color-muted);
}

.lever-own-hint {
  font-size: 11px;
  font-weight: 400;
  color: var(--color-muted);
  padding: 1px 7px;
  border-radius: var(--radius-full);
  background: var(--color-surface-subtle);
  border: 1px solid var(--color-border);
}

.lever-check {
  display: inline-flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  min-width: 0;
  font-size: 13px;
  font-weight: 500;
  color: var(--color-on-surface);
  cursor: pointer;
}

.lever-title {
  overflow-wrap: anywhere;
}

.lever-chips {
  padding-left: 24px;
}

.chip-row {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.val-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 3px 10px;
  border-radius: var(--radius-full);
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface-variant);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.val-chip:hover {
  border-color: var(--color-primary);
}

.val-chip.selected {
  background: var(--color-primary-container);
  border-color: var(--color-primary);
  color: var(--color-on-primary-container);
}

.val-chip.own {
  cursor: default;
  border-style: dashed;
}

.own-tag {
  font-size: 10px;
  text-transform: uppercase;
  letter-spacing: 0.04em;
  opacity: 0.8;
}

.run-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding: 14px 18px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  background: var(--color-surface-card);
}

.run-status {
  font-size: 13px;
  color: var(--color-on-surface-variant);
}

.best-headline {
  display: flex;
  align-items: baseline;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.best-amount {
  font-size: 24px;
  font-weight: 700;
  color: var(--color-on-surface);
}

.best-delta {
  font-size: 13px;
  font-weight: 500;
  color: var(--color-success);
}

.choices-list {
  margin: 8px 0 0;
  padding-left: 20px;
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 13px;
}

.status-badge {
  display: inline-flex;
  padding: 2px 8px;
  border-radius: var(--radius-full);
  font-size: 11px;
  font-weight: 600;
}

.status-badge.funded {
  background: var(--color-success-container);
  color: var(--color-on-success-container);
}

.status-badge.short {
  background: var(--color-error-container);
  color: var(--color-on-error-container);
}

.btn-danger {
  background: var(--color-error);
  border-color: var(--color-error);
  color: var(--color-on-error);
}

.btn-danger:hover {
  background: var(--color-error);
  border-color: var(--color-error);
}

.row-actions {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  white-space: nowrap;
}

.btn-apply {
  height: 28px;
  padding: 0 10px;
  border-radius: 6px;
  border: 1px solid var(--color-primary);
  background: var(--color-surface-card);
  color: var(--color-primary);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.btn-apply:hover {
  background: var(--color-primary-container);
}

.action-col {
  width: 90px;
  text-align: right;
}

.error-text {
  margin: 0 0 12px;
  padding: 10px 12px;
  border-radius: 6px;
  background: var(--color-error-container);
  color: var(--color-on-error-container);
  font-size: 13px;
}

.applied-banner,
.info-banner {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0 0 12px;
  padding: 10px 12px;
  border-radius: 6px;
  font-size: 13px;
}

.applied-banner {
  background: var(--color-success-container);
  color: var(--color-on-success-container);
}

.info-banner {
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
}

.muted-note {
  margin: 0;
  font-size: 13px;
  color: var(--color-muted);
}

.goal-cell {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 1px;
}

.goal-best .goal-val {
  font-weight: 700;
  color: var(--color-primary);
}

.goal-delta {
  font-size: 11px;
  color: var(--color-muted);
}
</style>
