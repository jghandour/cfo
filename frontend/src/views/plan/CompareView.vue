<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import type { EChartsOption } from 'echarts';
import PageHeader from '@/components/ui/PageHeader.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import EChart from '@/components/ui/EChart.vue';
import DataTable, { type DataTableColumn } from '@/components/ui/DataTable.vue';
import { ApiError, getJson } from '@/api/client';
import { Count, Money, Rate, Year } from '@/lib/format';
import {
  currentPlan,
  loadPlan,
  refreshSavedPlans,
  saveCurrentPlan,
  savedPlans,
  serverPlansEnabled,
  stressPresetLabel,
  stressResult,
  type ProjectionRequest,
} from '@/stores/planStore';
import {
  compareError,
  compareSourceA,
  compareSourceB,
  comparisonResult,
  inspectCandidateError,
  inspectPlanSourceInResults,
  isComparing,
  isInspectingCandidate,
  optimizerCandidates,
  pinCurrentPlanSnapshot,
  pinnedSnapshot,
  runComparison,
  sourceKey,
  sourceLabel,
  swapComparisonSides,
  type CompareSource,
  type ComparisonDelta,
  type ComparisonDirection,
  type ComparisonFundingStatus,
  type ComparisonYear,
} from '@/stores/compareStore';
import { dollarBasis } from '@/stores/theme';

type TrajectoryTab = 'netWorth' | 'cumulativeTax' | 'annualTax' | 'cashFlow';
type TableDisplayMode = 'full' | 'delta';
type ColumnGroupKey = 'netWorth' | 'tax' | 'income' | 'spending' | 'corporate' | 'estate';

const trajectoryTab = ref<TrajectoryTab>('netWorth');
const showDeltaSeries = ref(false);
const diffExpanded = ref(true);
const tableDisplayMode = ref<TableDisplayMode>('full');
const activeColumnGroups = ref<Set<ColumnGroupKey>>(new Set(['netWorth', 'tax', 'income']));
const importedPlans = ref<Array<{ label: string; plan: Partial<ProjectionRequest> }>>([]);
const importTargetSide = ref<'A' | 'B'>('B');
const importFileRef = ref<HTMLInputElement | null>(null);
const actionNotice = ref<string | null>(null);

interface SourceOption {
  key: string;
  label: string;
  source: CompareSource;
}

const availableSources = computed<SourceOption[]>(() => {
  const options: SourceOption[] = [
    {
      key: 'current',
      label: `Current plan — ${currentPlan.value.name || 'Untitled plan'}`,
      source: { kind: 'current' },
    },
  ];
  if (pinnedSnapshot.value) {
    options.push({
      key: 'snapshot',
      label: `Pinned snapshot — ${pinnedSnapshot.value.label}`,
      source: { kind: 'snapshot' },
    });
  }
  if (serverPlansEnabled.value) {
    for (const p of savedPlans.value) {
      const label = p.name || p.file;
      options.push({
        key: `saved:${p.file}`,
        label: `Saved plan — ${label}`,
        source: { kind: 'saved', file: p.file, label },
      });
    }
  }
  for (const imp of importedPlans.value) {
    options.push({
      key: `imported:${imp.label}`,
      label: `Imported — ${imp.label}`,
      source: { kind: 'imported', label: imp.label, plan: imp.plan },
    });
  }
  for (const cand of optimizerCandidates.value) {
    options.push({
      key: `optimizer:${cand.id}`,
      label: `Optimizer — ${cand.label}`,
      source: { kind: 'optimizer', ...cand },
    });
  }
  for (const c of stressResult.value?.cases ?? []) {
    if (!c.stressCase) continue;
    const baseLabel =
      c.stressCase._type === 'PRESET'
        ? stressPresetLabel(c.stressCase.preset)
        : c.stressCase.name || c.stressCase._type;
    const startYear = c.history?.worstStartYear;
    const label = startYear !== undefined ? `${baseLabel} (${Year.format(startYear)} start)` : baseLabel;
    const src: CompareSource = {
      kind: 'stress',
      label,
      stressCase: c.stressCase,
      personId: c.personId,
      startYear,
    };
    const key = sourceKey(src);
    if (!options.some((o) => o.key === key)) {
      options.push({ key, label: `Stress case — ${label}`, source: src });
    }
  }
  // Keep currently selected A/B present even if external list changed
  for (const current of [compareSourceA.value, compareSourceB.value]) {
    const key = sourceKey(current);
    if (!options.some((o) => o.key === key)) {
      options.push({ key, label: sourceLabel(current), source: current });
    }
  }
  return options;
});

const availableSourcesA = computed<SourceOption[]>(() =>
  availableSources.value.filter((o) => o.source.kind !== 'stress'),
);

const availableSourcesB = computed<SourceOption[]>(() =>
  compareSourceA.value.kind === 'current'
    ? availableSources.value
    : availableSources.value.filter((o) => o.source.kind !== 'stress'),
);

const canSwap = computed(
  () => compareSourceA.value.kind !== 'stress' && compareSourceB.value.kind !== 'stress',
);

const selectedKeyA = computed<string>({
  get: () => sourceKey(compareSourceA.value),
  set: (key) => {
    const found = availableSourcesA.value.find((o) => o.key === key);
    if (found) {
      compareSourceA.value = found.source;
      if (found.source.kind !== 'current' && compareSourceB.value.kind === 'stress') {
        compareSourceB.value = { kind: 'current' };
      }
      void runComparison();
    }
  },
});

const selectedKeyB = computed<string>({
  get: () => sourceKey(compareSourceB.value),
  set: (key) => {
    const found = availableSourcesB.value.find((o) => o.key === key);
    if (found) {
      compareSourceB.value = found.source;
      void runComparison();
    }
  },
});

const sameSelection = computed(() => selectedKeyA.value === selectedKeyB.value);

onMounted(() => {
  void refreshSavedPlans();
  if (!sameSelection.value && !comparisonResult.value) {
    void runComparison();
  }
});

function onPinSnapshot(): void {
  pinCurrentPlanSnapshot();
  actionNotice.value = 'Pinned current plan snapshot. Make edits or pick another plan to compare against it.';
}

function triggerImport(side: 'A' | 'B'): void {
  importTargetSide.value = side;
  importFileRef.value?.click();
}

async function onImportFile(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = '';
  if (!file) return;
  try {
    const parsed = JSON.parse(await file.text()) as Partial<ProjectionRequest>;
    const label = parsed.name || file.name;
    importedPlans.value = [...importedPlans.value.filter((i) => i.label !== label), { label, plan: parsed }];
    const src: CompareSource = { kind: 'imported', label, plan: parsed };
    if (importTargetSide.value === 'A') {
      compareSourceA.value = src;
    } else {
      compareSourceB.value = src;
    }
    await runComparison();
  } catch {
    actionNotice.value = 'Could not read that plan file.';
  }
}

async function onInspectSide(side: CompareSource): Promise<void> {
  await inspectPlanSourceInResults(side);
}

const canAdoptB = computed(
  () =>
    compareSourceB.value.kind === 'snapshot' ||
    compareSourceB.value.kind === 'imported' ||
    compareSourceB.value.kind === 'saved',
);

async function onAdoptB(): Promise<void> {
  const b = compareSourceB.value;
  if (b.kind === 'snapshot' && pinnedSnapshot.value) {
    loadPlan(pinnedSnapshot.value.plan, null);
    actionNotice.value = 'Adopted pinned snapshot as the current plan.';
  } else if (b.kind === 'imported') {
    loadPlan(b.plan, null);
    actionNotice.value = `Adopted "${b.label}" as the current plan.`;
  } else if (b.kind === 'saved') {
    try {
      const loaded = await getJson<Partial<ProjectionRequest>>(`/api/v1/plans/${encodeURIComponent(b.file)}`);
      loadPlan(loaded, b.file);
      actionNotice.value = `Loaded "${b.label}" as the current plan.`;
    } catch (err) {
      actionNotice.value = err instanceof ApiError ? err.message : `Could not load "${b.label}".`;
    }
  }
}

async function onSaveCurrentAs(): Promise<void> {
  if (!serverPlansEnabled.value) return;
  const suggested = `${(currentPlan.value.name || 'plan').toLowerCase().replace(/[^a-z0-9]+/g, '-')}.json`;
  const target = window.prompt('Save current plan as', suggested);
  if (!target) return;
  try {
    await saveCurrentPlan(target);
    actionNotice.value = `Saved plan as ${target}.`;
  } catch (err) {
    actionNotice.value = err instanceof ApiError ? err.message : `Could not save plan as "${target}".`;
  }
}

const diffChips = computed<string[]>(() => {
  const b = compareSourceB.value;
  if (b.kind === 'optimizer') {
    return b.descriptions.length > 0 ? b.descriptions : ['Same settings as current plan'];
  }
  if (b.kind === 'stress') {
    return [b.description || b.label];
  }
  const a = compareSourceA.value;
  if (a.kind === 'optimizer') {
    return a.descriptions.length > 0 ? a.descriptions : ['Same settings as current plan'];
  }
  const res = comparisonResult.value;
  if (!res) return [];
  const chips: string[] = [];
  if (res.baseline?.retirementStartDate !== res.comparison?.retirementStartDate) {
    chips.push(`Retirement start: ${res.baseline?.retirementStartDate ?? '—'} → ${res.comparison?.retirementStartDate ?? '—'}`);
  }
  if (res.baseline?.lastYear !== res.comparison?.lastYear) {
    chips.push(
      `Plan horizon: ${res.baseline?.lastYear !== undefined ? Year.format(res.baseline.lastYear) : '—'} → ${
        res.comparison?.lastYear !== undefined ? Year.format(res.comparison.lastYear) : '—'
      }`,
    );
  }
  return chips;
});

function directionClass(direction: ComparisonDirection | undefined): string {
  if (direction === 'FAVOURABLE') return 'delta-favourable';
  if (direction === 'UNFAVOURABLE') return 'delta-unfavourable';
  return 'delta-neutral';
}

function formatDeltaText(delta: ComparisonDelta | undefined): string {
  if (!delta) return '—';
  const amt = Money.format(delta.amount);
  if (delta.rate !== undefined) {
    return `${amt} (${Rate.format(delta.rate)})`;
  }
  return amt;
}

function fundingBadgeText(status: ComparisonFundingStatus | undefined): string {
  switch (status) {
    case 'BOTH_FUNDED':
      return 'Both funded';
    case 'COMPARISON_FUNDED':
      return 'Plan B funded · Plan A short';
    case 'BASELINE_FUNDED':
      return 'Plan A funded · Plan B short';
    case 'BOTH_SHORT':
      return 'Both short';
    default:
      return '—';
  }
}

function fundingBadgeClass(status: ComparisonFundingStatus | undefined): string {
  if (status === 'BOTH_FUNDED' || status === 'COMPARISON_FUNDED') return 'funded';
  if (status === 'BASELINE_FUNDED' || status === 'BOTH_SHORT') return 'shortfall';
  return 'neutral';
}

const activeSummaryA = computed(() => comparisonResult.value?.baseline?.amounts?.[dollarBasis.value] ?? null);
const activeSummaryB = computed(() => comparisonResult.value?.comparison?.amounts?.[dollarBasis.value] ?? null);
const activeDeltas = computed(() => comparisonResult.value?.deltas?.[dollarBasis.value] ?? null);
const alignedYears = computed<ComparisonYear[]>(() => comparisonResult.value?.years ?? []);

const trajectoryOption = computed<EChartsOption>(() => {
  const basis = dollarBasis.value;
  const rows = alignedYears.value;
  const xs = rows.map((r) => (r.year !== undefined ? Year.format(r.year) : ''));

  const pickSide = (
    row: ComparisonYear,
    side: 'baseline' | 'comparison',
    tab: TrajectoryTab,
  ): number | null => {
    const s = row[side]?.[basis];
    if (!s) return null;
    switch (tab) {
      case 'netWorth':
        return s.netWorth ?? null;
      case 'cumulativeTax':
        return s.cumulativeTax ?? null;
      case 'annualTax':
        return s.totalTax ?? null;
      case 'cashFlow':
        return s.spending ?? null;
    }
  };

  const pickDelta = (row: ComparisonYear, tab: TrajectoryTab): number | null => {
    const d = row.deltas?.[basis];
    if (!d) return null;
    switch (tab) {
      case 'netWorth':
        return d.netWorth?.amount ?? null;
      case 'cumulativeTax':
        return d.cumulativeTax?.amount ?? null;
      case 'annualTax':
        return d.totalTax?.amount ?? null;
      case 'cashFlow':
        return d.spending?.amount ?? null;
    }
  };

  const tab = trajectoryTab.value;
  const isBar = tab === 'annualTax' || tab === 'cashFlow';

  const series: NonNullable<EChartsOption['series']> = showDeltaSeries.value
    ? [
        {
          name: 'Delta (Plan B − Plan A)',
          type: 'bar',
          color: '#2563eb',
          data: rows.map((r) => pickDelta(r, tab)),
        },
      ]
    : [
        {
          name: 'Plan A',
          type: isBar ? 'bar' : 'line',
          smooth: !isBar,
          showSymbol: false,
          color: '#2563eb',
          data: rows.map((r) => pickSide(r, 'baseline', tab)),
        },
        {
          name: 'Plan B',
          type: isBar ? 'bar' : 'line',
          smooth: !isBar,
          showSymbol: false,
          color: '#0f766e',
          data: rows.map((r) => pickSide(r, 'comparison', tab)),
        },
      ];

  return {
    tooltip: {
      trigger: 'axis',
      valueFormatter: (v) => (typeof v === 'number' ? Money.format(v) : '—'),
    },
    legend: { bottom: 0 },
    grid: { left: 82, right: 24, top: 20, bottom: 40 },
    xAxis: { type: 'category', data: xs },
    yAxis: {
      type: 'value',
      axisLabel: { formatter: (val: number) => Money.format(val) },
    },
    series,
  };
});

const estateChartOption = computed<EChartsOption>(() => {
  const a = activeSummaryA.value;
  const b = activeSummaryB.value;
  const categories = ['Gross estate', 'Final return tax', 'Corp wind-up tax', 'Probate', 'Net to heirs'];
  return {
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      valueFormatter: (v) => (typeof v === 'number' ? Money.format(v) : '—'),
    },
    legend: { bottom: 0 },
    grid: { left: 120, right: 24, top: 16, bottom: 36 },
    xAxis: {
      type: 'value',
      axisLabel: { formatter: (val: number) => Money.format(val) },
    },
    yAxis: { type: 'category', data: categories, inverse: true },
    series: [
      {
        name: 'Plan A',
        type: 'bar',
        color: '#2563eb',
        data: [
          a?.grossEstate ?? 0,
          a?.finalReturnTax ?? 0,
          a?.corporateWindUpTax ?? 0,
          a?.probate ?? 0,
          a?.toHeirs ?? 0,
        ],
      },
      {
        name: 'Plan B',
        type: 'bar',
        color: '#0f766e',
        data: [
          b?.grossEstate ?? 0,
          b?.finalReturnTax ?? 0,
          b?.corporateWindUpTax ?? 0,
          b?.probate ?? 0,
          b?.toHeirs ?? 0,
        ],
      },
    ],
  };
});

const taxChartOption = computed<EChartsOption>(() => {
  const a = activeSummaryA.value;
  const b = activeSummaryB.value;
  const categories = ['Personal', 'Corporate', 'Trust', 'Death & probate'];
  return {
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      valueFormatter: (v) => (typeof v === 'number' ? Money.format(v) : '—'),
    },
    legend: { bottom: 0 },
    grid: { left: 82, right: 20, top: 16, bottom: 36 },
    xAxis: { type: 'category', data: categories },
    yAxis: {
      type: 'value',
      axisLabel: { formatter: (val: number) => Money.format(val) },
    },
    series: [
      {
        name: 'Plan A',
        type: 'bar',
        color: '#2563eb',
        data: [a?.personalTax ?? 0, a?.corporateTax ?? 0, a?.trustTax ?? 0, a?.deathTax ?? 0],
      },
      {
        name: 'Plan B',
        type: 'bar',
        color: '#0f766e',
        data: [b?.personalTax ?? 0, b?.corporateTax ?? 0, b?.trustTax ?? 0, b?.deathTax ?? 0],
      },
    ],
  };
});

const COLUMN_GROUP_OPTIONS: ReadonlyArray<{ id: ColumnGroupKey; label: string }> = [
  { id: 'netWorth', label: 'Net worth' },
  { id: 'tax', label: 'Tax' },
  { id: 'income', label: 'Income & Benefits' },
  { id: 'spending', label: 'Spending' },
  { id: 'corporate', label: 'Corporate' },
  { id: 'estate', label: 'Estate' },
];

function toggleColumnGroup(group: ColumnGroupKey): void {
  const next = new Set(activeColumnGroups.value);
  if (next.has(group)) {
    if (next.size <= 1) return;
    next.delete(group);
  } else {
    next.add(group);
  }
  activeColumnGroups.value = next;
}

function agesLabel(ages: Record<string, number> | undefined): string {
  if (!ages) return '—';
  return Object.values(ages)
    .map((age) => Count.format(age))
    .join(' / ');
}

const fmtMoney = (v: unknown) => Money.format(typeof v === 'number' ? v : undefined);

function metricCols(
  keyPrefix: string,
  label: string,
  pickSide: (r: ComparisonYear, side: 'baseline' | 'comparison') => number | undefined,
  pickDelta: (r: ComparisonYear) => ComparisonDelta | undefined,
): DataTableColumn<ComparisonYear>[] {
  const cols: DataTableColumn<ComparisonYear>[] = [];
  if (tableDisplayMode.value === 'full') {
    cols.push(
      {
        key: `${keyPrefix}A`,
        label: `${label} A`,
        align: 'right',
        tabular: true,
        value: (r) => pickSide(r, 'baseline'),
        format: fmtMoney,
      },
      {
        key: `${keyPrefix}B`,
        label: `${label} B`,
        align: 'right',
        tabular: true,
        value: (r) => pickSide(r, 'comparison'),
        format: fmtMoney,
      },
    );
  }
  cols.push({
    key: `${keyPrefix}Delta`,
    label: `${label} Δ`,
    align: 'right',
    tabular: true,
    value: (r) => pickDelta(r)?.amount,
    format: fmtMoney,
  });
  return cols;
}

const tableColumns = computed<ReadonlyArray<DataTableColumn<ComparisonYear>>>(() => {
  const basis = dollarBasis.value;
  const groups = activeColumnGroups.value;
  const cols: DataTableColumn<ComparisonYear>[] = [
    {
      key: 'year',
      label: 'Year',
      sticky: true,
      bold: true,
      tabular: true,
      value: (r) => r.year,
      format: (v) => (typeof v === 'number' ? Year.format(v) : '—'),
    },
    { key: 'ages', label: 'Ages', tabular: true, value: (r) => agesLabel(r.ages) },
  ];

  if (groups.has('netWorth')) {
    cols.push(
      ...metricCols(
        'netWorth',
        'Net worth',
        (r, s) => r[s]?.[basis]?.netWorth,
        (r) => r.deltas?.[basis]?.netWorth,
      ),
    );
  }
  if (groups.has('tax')) {
    cols.push(
      ...metricCols(
        'totalTax',
        'Total tax',
        (r, s) => r[s]?.[basis]?.totalTax,
        (r) => r.deltas?.[basis]?.totalTax,
      ),
      ...metricCols(
        'cumTax',
        'Cum. tax',
        (r, s) => r[s]?.[basis]?.cumulativeTax,
        (r) => r.deltas?.[basis]?.cumulativeTax,
      ),
    );
  }
  if (groups.has('income')) {
    cols.push(
      ...metricCols(
        'income',
        'Income',
        (r, s) => r[s]?.[basis]?.income,
        (r) => r.deltas?.[basis]?.income,
      ),
      ...metricCols(
        'benefits',
        'Benefits',
        (r, s) => r[s]?.[basis]?.governmentBenefits,
        (r) => r.deltas?.[basis]?.governmentBenefits,
      ),
    );
  }
  if (groups.has('spending')) {
    cols.push(
      ...metricCols(
        'spending',
        'Spending',
        (r, s) => r[s]?.[basis]?.spending,
        (r) => r.deltas?.[basis]?.spending,
      ),
      ...metricCols(
        'shortfall',
        'Shortfall',
        (r, s) => r[s]?.[basis]?.shortfall,
        (r) => r.deltas?.[basis]?.shortfall,
      ),
    );
  }
  if (groups.has('corporate')) {
    cols.push(
      ...metricCols(
        'corpNw',
        'Corp net worth',
        (r, s) => r[s]?.[basis]?.corporateNetWorth,
        (r) => r.deltas?.[basis]?.corporateNetWorth,
      ),
      ...metricCols(
        'corpTax',
        'Corp tax',
        (r, s) => r[s]?.[basis]?.corporateTax,
        (r) => r.deltas?.[basis]?.corporateTax,
      ),
    );
  }
  if (groups.has('estate')) {
    cols.push(
      ...metricCols(
        'estate',
        'After-tax estate',
        (r, s) => r[s]?.[basis]?.afterTaxEstate,
        (r) => r.deltas?.[basis]?.afterTaxEstate,
      ),
    );
  }

  cols.push({
    key: 'status',
    label: 'Status',
    value: (r) => fundingBadgeText(r.fundingStatus),
  });
  return cols;
});

function rowDeltaForKey(row: ComparisonYear, key: string): ComparisonDelta | undefined {
  const d = row.deltas?.[dollarBasis.value];
  if (!d) return undefined;
  switch (key) {
    case 'netWorthDelta':
      return d.netWorth;
    case 'totalTaxDelta':
      return d.totalTax;
    case 'cumTaxDelta':
      return d.cumulativeTax;
    case 'incomeDelta':
      return d.income;
    case 'benefitsDelta':
      return d.governmentBenefits;
    case 'spendingDelta':
      return d.spending;
    case 'shortfallDelta':
      return d.shortfall;
    case 'corpNwDelta':
      return d.corporateNetWorth;
    case 'corpTaxDelta':
      return d.corporateTax;
    case 'estateDelta':
      return d.afterTaxEstate;
    default:
      return undefined;
  }
}

const DELTA_SLOT_KEYS = [
  'netWorthDelta',
  'totalTaxDelta',
  'cumTaxDelta',
  'incomeDelta',
  'benefitsDelta',
  'spendingDelta',
  'shortfallDelta',
  'corpNwDelta',
  'corpTaxDelta',
  'estateDelta',
] as const;
</script>

<template>
  <div class="compare-view">
    <PageHeader
      title="Compare Plans"
      subtitle="Compare two plans, a pinned snapshot, a stress case, or an optimizer candidate side by side"
      guide="compare"
      dollars
    >
      <template #actions>
        <button
          v-if="serverPlansEnabled"
          type="button"
          class="btn-secondary"
          @click="onSaveCurrentAs"
        >
          <span class="icon icon-sm" aria-hidden="true">save_as</span>
          <span>Save current as…</span>
        </button>
        <button
          type="button"
          class="btn-secondary"
          :disabled="isComparing || sameSelection"
          @click="runComparison"
        >
          <span class="icon icon-sm" aria-hidden="true">refresh</span>
          <span>{{ isComparing ? 'Comparing…' : 'Refresh comparison' }}</span>
        </button>
      </template>
    </PageHeader>

    <p v-if="compareError" class="error-text" role="alert">{{ compareError }}</p>
    <p v-if="inspectCandidateError" class="error-text" role="alert">{{ inspectCandidateError }}</p>
    <p v-if="actionNotice" class="info-banner" role="status">{{ actionNotice }}</p>

    <div class="cards-stack">
      <section class="selector-card" aria-label="Plan A and Plan B selectors">
        <div class="selector-col">
          <div class="selector-header">
            <span class="selector-title">
              <span class="series-dot dot-a" aria-hidden="true" />
              Baseline (Plan A)
            </span>
            <span
              v-if="comparisonResult?.baseline"
              class="status-pill"
              :class="comparisonResult.baseline.funded ? 'funded' : 'shortfall'"
            >
              {{ comparisonResult.baseline.funded ? 'Funded' : 'Shortfall' }}
              <template v-if="comparisonResult.baseline.lastYear !== undefined">
                · To {{ Year.format(comparisonResult.baseline.lastYear) }}
              </template>
            </span>
          </div>
          <select v-model="selectedKeyA" aria-label="Baseline Plan A source" class="text-input full-width">
            <option v-for="opt in availableSourcesA" :key="opt.key" :value="opt.key">
              {{ opt.label }}
            </option>
          </select>
          <div class="selector-actions">
            <button type="button" class="btn-secondary btn-sm" @click="onPinSnapshot">
              <span class="icon icon-xs" aria-hidden="true">push_pin</span>
              <span>Pin snapshot</span>
            </button>
            <button type="button" class="btn-secondary btn-sm" @click="triggerImport('A')">
              <span class="icon icon-xs" aria-hidden="true">upload</span>
              <span>Import plan…</span>
            </button>
            <button
              type="button"
              class="btn-secondary btn-sm"
              :disabled="isInspectingCandidate"
              @click="onInspectSide(compareSourceA)"
            >
              <span>Inspect in Results</span>
            </button>
          </div>
        </div>

        <div class="swap-divider">
          <button
            type="button"
            class="swap-btn"
            title="Swap Plan A and Plan B"
            aria-label="Swap Plan A and Plan B"
            :disabled="isComparing || !canSwap"
            @click="swapComparisonSides"
          >
            <span class="icon icon-sm" aria-hidden="true">swap_horiz</span>
          </button>
        </div>

        <div class="selector-col">
          <div class="selector-header">
            <span class="selector-title">
              <span class="series-dot dot-b" aria-hidden="true" />
              Comparison (Plan B)
            </span>
            <span
              v-if="comparisonResult?.comparison"
              class="status-pill"
              :class="comparisonResult.comparison.funded ? 'funded' : 'shortfall'"
            >
              {{ comparisonResult.comparison.funded ? 'Funded' : 'Shortfall' }}
              <template v-if="comparisonResult.comparison.lastYear !== undefined">
                · To {{ Year.format(comparisonResult.comparison.lastYear) }}
              </template>
            </span>
          </div>
          <select v-model="selectedKeyB" aria-label="Comparison Plan B source" class="text-input full-width">
            <option v-for="opt in availableSourcesB" :key="opt.key" :value="opt.key">
              {{ opt.label }}
            </option>
          </select>
          <div class="selector-actions">
            <button
              type="button"
              class="btn-secondary btn-sm"
              :disabled="isInspectingCandidate"
              @click="onInspectSide(compareSourceB)"
            >
              <span>Inspect in Results</span>
            </button>
            <button
              v-if="canAdoptB"
              type="button"
              class="btn-primary-soft btn-sm"
              @click="onAdoptB"
            >
              <span>Adopt as current plan</span>
            </button>
            <button type="button" class="btn-secondary btn-sm" @click="triggerImport('B')">
              <span class="icon icon-xs" aria-hidden="true">upload</span>
              <span>Import plan…</span>
            </button>
          </div>
        </div>

        <input
          ref="importFileRef"
          type="file"
          accept="application/json,.json"
          aria-label="Import plan file for comparison"
          class="sr-only"
          @change="onImportFile"
        />
      </section>

      <section v-if="diffChips.length > 0" class="diff-strip">
        <button
          type="button"
          class="diff-toggle"
          :aria-expanded="diffExpanded"
          @click="diffExpanded = !diffExpanded"
        >
          <span class="icon icon-sm" aria-hidden="true">
            {{ diffExpanded ? 'expand_more' : 'chevron_right' }}
          </span>
          <span class="diff-heading">What differs between Plan A and Plan B</span>
          <span class="muted-note tabular-nums">({{ Count.format(diffChips.length) }})</span>
        </button>
        <div v-if="diffExpanded" class="diff-chips">
          <span v-for="(chip, idx) in diffChips" :key="idx" class="diff-chip">
            {{ chip }}
          </span>
        </div>
      </section>

      <SectionCard
        v-if="sameSelection"
        title="Select a second plan to compare"
        subtitle="Plan A and Plan B currently point to the same source"
      >
        <p class="muted-note">
          Pick a saved plan, import a plan file, pin a snapshot before making edits, or click
          <strong>Compare</strong> from Stress Test or Optimize.
        </p>
      </SectionCard>

      <SectionCard v-else-if="isComparing && !comparisonResult" title="Comparing plans">
        <p class="muted-note">Projecting Plan A and Plan B side by side…</p>
      </SectionCard>

      <template v-else-if="comparisonResult && activeSummaryA && activeSummaryB && activeDeltas">
        <div class="kpi-grid">
          <div class="kpi-tile">
            <span class="kpi-label">Funding status</span>
            <span class="status-pill kpi-pill" :class="fundingBadgeClass(comparisonResult.fundingStatus)">
              {{ fundingBadgeText(comparisonResult.fundingStatus) }}
            </span>
            <span class="kpi-sub tabular-nums">
              Lowest reserve: {{ Money.format(activeSummaryB.lowestReserve) }}
              ({{ Money.format(activeDeltas.lowestReserve?.amount) }})
            </span>
          </div>

          <div class="kpi-tile">
            <span class="kpi-label">To heirs (after tax)</span>
            <span class="kpi-value tabular-nums">{{ Money.format(activeSummaryB.toHeirs) }}</span>
            <span class="kpi-delta tabular-nums" :class="directionClass(activeDeltas.toHeirs?.direction)">
              {{ formatDeltaText(activeDeltas.toHeirs) }}
            </span>
            <span class="kpi-sub tabular-nums">Plan A: {{ Money.format(activeSummaryA.toHeirs) }}</span>
          </div>

          <div class="kpi-tile">
            <span class="kpi-label">Lifetime tax paid</span>
            <span class="kpi-value tabular-nums">{{ Money.format(activeSummaryB.lifetimeTax) }}</span>
            <span class="kpi-delta tabular-nums" :class="directionClass(activeDeltas.lifetimeTax?.direction)">
              {{ formatDeltaText(activeDeltas.lifetimeTax) }}
            </span>
            <span class="kpi-sub tabular-nums">
              Personal {{ Money.format(activeDeltas.personalTax?.amount) }} · Corp
              {{ Money.format(activeDeltas.corporateTax?.amount) }}
            </span>
          </div>

          <div class="kpi-tile">
            <span class="kpi-label">Government benefits</span>
            <span class="kpi-value tabular-nums">{{ Money.format(activeSummaryB.governmentBenefits) }}</span>
            <span class="kpi-delta tabular-nums" :class="directionClass(activeDeltas.governmentBenefits?.direction)">
              {{ formatDeltaText(activeDeltas.governmentBenefits) }}
            </span>
            <span class="kpi-sub tabular-nums">
              CPP {{ Money.format(activeDeltas.cpp?.amount) }} · OAS {{ Money.format(activeDeltas.oas?.amount) }}
            </span>
          </div>

          <div class="kpi-tile">
            <span class="kpi-label">Lifetime spending</span>
            <span class="kpi-value tabular-nums">{{ Money.format(activeSummaryB.lifetimeSpending) }}</span>
            <span class="kpi-delta tabular-nums" :class="directionClass(activeDeltas.lifetimeSpending?.direction)">
              {{ formatDeltaText(activeDeltas.lifetimeSpending) }}
            </span>
            <span class="kpi-sub tabular-nums">
              Shortfall: {{ Money.format(activeSummaryB.shortfall) }} vs {{ Money.format(activeSummaryA.shortfall) }}
            </span>
          </div>
        </div>

        <SectionCard
          title="Net worth & tax trajectory"
          subtitle="Aligned year-by-year trajectory comparing Plan A (blue) and Plan B (teal)"
        >
          <template #actions>
            <div class="filter-pills" role="tablist" aria-label="Trajectory metric">
              <button
                type="button"
                role="tab"
                class="pill-btn"
                :class="{ active: trajectoryTab === 'netWorth' }"
                :aria-selected="trajectoryTab === 'netWorth'"
                @click="trajectoryTab = 'netWorth'"
              >
                Net worth
              </button>
              <button
                type="button"
                role="tab"
                class="pill-btn"
                :class="{ active: trajectoryTab === 'cumulativeTax' }"
                :aria-selected="trajectoryTab === 'cumulativeTax'"
                @click="trajectoryTab = 'cumulativeTax'"
              >
                Cumulative tax
              </button>
              <button
                type="button"
                role="tab"
                class="pill-btn"
                :class="{ active: trajectoryTab === 'annualTax' }"
                :aria-selected="trajectoryTab === 'annualTax'"
                @click="trajectoryTab = 'annualTax'"
              >
                Annual tax
              </button>
              <button
                type="button"
                role="tab"
                class="pill-btn"
                :class="{ active: trajectoryTab === 'cashFlow' }"
                :aria-selected="trajectoryTab === 'cashFlow'"
                @click="trajectoryTab = 'cashFlow'"
              >
                Spending
              </button>
            </div>
            <button
              type="button"
              class="pill-btn"
              :class="{ active: showDeltaSeries }"
              :aria-pressed="showDeltaSeries"
              @click="showDeltaSeries = !showDeltaSeries"
            >
              Show delta
            </button>
          </template>
          <EChart :option="trajectoryOption" height="300px" />
        </SectionCard>

        <div class="two-col-charts">
          <SectionCard
            title="Estate & terminal tax breakdown"
            subtitle="Gross estate, final tax, corporate wind-up tax, probate, and net to heirs"
          >
            <EChart :option="estateChartOption" height="260px" />
          </SectionCard>

          <SectionCard
            title="Tax breakdown by type"
            subtitle="Cumulative lifetime personal, corporate, trust, and death/probate taxes"
          >
            <EChart :option="taxChartOption" height="260px" />
          </SectionCard>
        </div>

        <SectionCard
          title="Year-by-year comparison"
          subtitle="Aligned calendar years with Plan A, Plan B, and server-computed deltas"
        >
          <template #actions>
            <div class="filter-pills" role="group" aria-label="Column groups">
              <button
                v-for="g in COLUMN_GROUP_OPTIONS"
                :key="g.id"
                type="button"
                class="pill-btn"
                :class="{ active: activeColumnGroups.has(g.id) }"
                :aria-pressed="activeColumnGroups.has(g.id)"
                @click="toggleColumnGroup(g.id)"
              >
                {{ g.label }}
              </button>
            </div>
            <div class="filter-pills" role="group" aria-label="Display mode">
              <button
                type="button"
                class="pill-btn"
                :class="{ active: tableDisplayMode === 'full' }"
                :aria-pressed="tableDisplayMode === 'full'"
                @click="tableDisplayMode = 'full'"
              >
                A / B / Δ
              </button>
              <button
                type="button"
                class="pill-btn"
                :class="{ active: tableDisplayMode === 'delta' }"
                :aria-pressed="tableDisplayMode === 'delta'"
                @click="tableDisplayMode = 'delta'"
              >
                Δ only
              </button>
            </div>
          </template>

          <DataTable
            :columns="tableColumns"
            :rows="alignedYears"
            :row-key="(r, i) => String(r.year ?? i)"
            searchable
            search-placeholder="Filter years…"
            :csv-name="`cfo-plan-comparison-${dollarBasis}`"
          >
            <template v-for="dKey in DELTA_SLOT_KEYS" :key="dKey" #[`cell-${dKey}`]="{ row }">
              <span
                class="tabular-nums"
                :class="directionClass(rowDeltaForKey(row, dKey)?.direction)"
              >
                {{ Money.format(rowDeltaForKey(row, dKey)?.amount) }}
              </span>
            </template>
            <template #cell-status="{ row }">
              <span class="status-pill" :class="fundingBadgeClass(row.fundingStatus)">
                {{ fundingBadgeText(row.fundingStatus) }}
              </span>
            </template>
          </DataTable>
        </SectionCard>
      </template>
    </div>
  </div>
</template>

<style scoped>
.cards-stack {
  display: flex;
  flex-direction: column;
  gap: var(--space-lg);
}

.error-text {
  color: var(--color-error);
  font-size: 13px;
  margin: 0 0 12px;
}

.info-banner {
  padding: 10px 14px;
  margin: 0 0 14px;
  border: 1px solid var(--color-border);
  border-left: 3px solid var(--color-primary);
  border-radius: var(--radius-default);
  background: var(--color-surface-card);
  font-size: 13px;
  color: var(--color-on-surface-variant);
}

.selector-card {
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  padding: 16px;
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto minmax(0, 1fr);
  align-items: start;
  gap: 16px;
}

.selector-col {
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-width: 0;
}

.selector-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.selector-title {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.series-dot {
  width: 10px;
  height: 10px;
  border-radius: var(--radius-full);
  flex-shrink: 0;
}

.dot-a {
  background: #2563eb;
}

.dot-b {
  background: #0f766e;
}

.full-width {
  width: 100%;
}

.selector-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.swap-divider {
  display: flex;
  align-items: center;
  justify-content: center;
  padding-top: 26px;
}

.swap-btn {
  width: 34px;
  height: 34px;
  border-radius: var(--radius-full);
  border: 1px solid var(--color-border);
  background: var(--color-surface-subtle);
  color: var(--color-on-surface-variant);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}

.swap-btn:hover {
  border-color: var(--color-primary);
  color: var(--color-primary);
  background: var(--color-primary-container);
}

.btn-sm {
  height: 30px;
  padding: 0 10px;
  font-size: 12px;
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.btn-primary-soft {
  border-radius: 6px;
  border: 1px solid var(--color-primary);
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
  font-family: var(--font-body);
  font-weight: 500;
  cursor: pointer;
}

.btn-primary-soft:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.diff-strip {
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  padding: 12px 16px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.diff-toggle {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  border: none;
  background: transparent;
  padding: 0;
  cursor: pointer;
  color: var(--color-on-surface);
  font-size: 13px;
  font-weight: 600;
  text-align: left;
}

.diff-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.diff-chip {
  display: inline-flex;
  align-items: center;
  padding: 4px 10px;
  border-radius: 6px;
  background: var(--color-surface-subtle);
  border: 1px solid var(--color-border);
  color: var(--color-on-surface-variant);
  font-size: 12px;
}

.kpi-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 14px;
}

.kpi-tile {
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.kpi-label {
  font-size: 12px;
  font-weight: 500;
  color: var(--color-on-surface-variant);
}

.kpi-value {
  font-size: 20px;
  line-height: 26px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.kpi-delta {
  font-size: 13px;
  font-weight: 600;
}

.kpi-sub {
  font-size: 12px;
  color: var(--color-muted);
}

.kpi-pill {
  align-self: flex-start;
  margin: 4px 0;
}

.delta-favourable {
  color: var(--color-success);
}

.delta-unfavourable {
  color: var(--color-error);
}

.delta-neutral {
  color: var(--color-muted);
}

.status-pill {
  display: inline-flex;
  align-items: center;
  padding: 2px 8px;
  border-radius: var(--radius-full);
  font-size: 12px;
  font-weight: 500;
}

.status-pill.funded {
  background: var(--color-success-container);
  color: var(--color-on-success-container);
}

.status-pill.shortfall {
  background: var(--color-error-container);
  color: var(--color-on-error-container);
}

.status-pill.neutral {
  background: var(--color-surface-subtle);
  color: var(--color-on-surface-subtle);
}

.two-col-charts {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-lg);
}

.filter-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.pill-btn {
  padding: 5px 11px;
  border-radius: var(--radius-full);
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface-variant);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.pill-btn.active {
  border-color: var(--color-primary);
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
}

.muted-note {
  margin: 0;
  font-size: 13px;
  color: var(--color-muted);
}

.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip: rect(0 0 0 0);
}
</style>
