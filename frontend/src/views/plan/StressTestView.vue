<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import type { EChartsOption } from 'echarts';
import PageHeader from '@/components/ui/PageHeader.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import EChart from '@/components/ui/EChart.vue';
import DataTable, { type DataTableColumn } from '@/components/ui/DataTable.vue';
import InspectorDrawer from '@/components/ui/InspectorDrawer.vue';
import { Count, Money, Rate, Year } from '@/lib/format';
import { selectPlanView } from '@/stores/navigation';
import { openStressComparison } from '@/stores/compareStore';
import {
  currentPlan,
  inspectStressCase,
  isInspectingStressCase,
  isLoadingStressPresets,
  isStressRunning,
  isStressStale,
  loadStressPresets,
  runStressTest,
  selectedStressPresets,
  stressError,
  stressInspectError,
  stressPresetLabel,
  stressPresets,
  stressPresetsError,
  stressResult,
  type StressPreset,
} from '@/stores/planStore';
import { dollarBasis } from '@/stores/theme';
import type { components } from '@/api/schema';

type StressCaseItem = components['schemas']['StressEngine.StressResponse.Case'];
type StressOutcome = components['schemas']['StressOutcome'];
type StressCase = components['schemas']['StressCase'];

type ChartMetric = 'toHeirs' | 'toHeirsChange' | 'shortfall';

const selectedPresets = computed<string[]>({
  get: () => selectedStressPresets.value ?? [],
  set: (val) => {
    selectedStressPresets.value = val;
  },
});

const running = isStressRunning;
const errorText = stressError;
const response = stressResult;
const chartMetric = ref<ChartMetric>('toHeirs');
const selectedRowKey = ref<string | null>(null);

watch(response, () => {
  selectedRowKey.value = null;
});

function personName(personId: string | undefined): string | null {
  if (!personId) return null;
  const person = (currentPlan.value.people ?? []).find((p) => p.id === personId);
  return person?.name || personId;
}

function describeStressCase(sc: StressCase | undefined): string {
  if (!sc) return '—';
  switch (sc._type) {
    case 'PRESET':
      return stressPresetLabel(sc.preset);
    case 'MARKET': {
      const start =
        sc.from === 'RETIREMENT' ? 'at retirement' : sc.from === 'AT' ? 'at date' : 'from start';
      const stretches = (sc.path ?? []).map((st) => {
        const parts: string[] = [];
        if (st.years !== undefined) parts.push(`${Count.format(st.years)} yr`);
        if (st.excessReturnRate !== undefined) parts.push(`return ${Rate.format(st.excessReturnRate)}`);
        if (st.inflationRate !== undefined) parts.push(`inflation ${Rate.format(st.inflationRate)}`);
        return parts.join(', ');
      });
      return stretches.length > 0 ? `Market ${start}: ${stretches.join(' → ')}` : `Market ${start}`;
    }
    case 'HISTORICAL':
      return sc.from === 'RETIREMENT'
        ? 'Replays historical return sequences starting at retirement'
        : 'Replays historical return sequences from plan start';
    case 'LONGER_LIFE':
      return `Lives to age ${Count.format(sc.age)}`;
    case 'EARLY_DEATH':
      return `Dies ${Count.format(sc.yearsAfterRetirement)} yr after retirement`;
    case 'TAX_RULES':
      return sc.name || `Tax rule changes (${Count.format(sc.changes?.length ?? 0)})`;
    default:
      return '—';
  }
}

function caseLabel(c: StressCaseItem): string {
  const base =
    c.stressCase?._type === 'PRESET'
      ? stressPresetLabel(c.stressCase.preset)
      : c.stressCase?.name || describeStressCase(c.stressCase);
  const who = personName(c.personId);
  return who ? `${base} (${who})` : base;
}

async function ensurePresets(force = false): Promise<void> {
  await loadStressPresets(force);
}

function togglePreset(code: string): void {
  if (selectedPresets.value.includes(code)) {
    selectedPresets.value = selectedPresets.value.filter((c) => c !== code);
  } else {
    selectedPresets.value = [...selectedPresets.value, code];
  }
}

function selectAllPresets(): void {
  selectedPresets.value = stressPresets.value
    .map((p) => p.preset)
    .filter((code): code is NonNullable<StressPreset['preset']> => code !== undefined);
}

function clearPresets(): void {
  selectedPresets.value = [];
}

onMounted(() => {
  void ensurePresets();
});

async function runStress(): Promise<void> {
  const allCodes = stressPresets.value
    .map((p) => p.preset)
    .filter((code): code is NonNullable<StressPreset['preset']> => code !== undefined);
  const useSubset =
    stressPresets.value.length > 0 &&
    selectedPresets.value.length > 0 &&
    selectedPresets.value.length < allCodes.length;
  const cases: StressCase[] | undefined = useSubset
    ? selectedPresets.value.map(
        (preset) => ({ _type: 'PRESET', preset: preset as NonNullable<StressPreset['preset']> }),
      )
    : undefined;
  await runStressTest(cases);
}

const worstCase = computed<StressCaseItem | null>(() => {
  const idx = response.value?.summary?.worst?.[dollarBasis.value];
  if (idx === undefined || idx === null) return null;
  return response.value?.cases?.[idx] ?? null;
});

const comparisonChartOption = computed<EChartsOption>(() => {
  const basis = dollarBasis.value;
  const labels: string[] = [];
  const data: Array<{ value: number | null; itemStyle: { color: string } }> = [];

  if (response.value?.plan && chartMetric.value !== 'toHeirsChange') {
    labels.push('Baseline plan');
    data.push({
      value: response.value.plan.amounts?.[basis]?.[chartMetric.value] ?? null,
      itemStyle: { color: '#2563eb' },
    });
  }

  for (const c of response.value?.cases ?? []) {
    labels.push(caseLabel(c));
    const funded = Boolean(c.outcome?.funded);
    data.push({
      value: c.outcome?.amounts?.[basis]?.[chartMetric.value] ?? null,
      itemStyle: { color: funded ? '#15803d' : '#dc2626' },
    });
  }

  const seriesName =
    chartMetric.value === 'toHeirs'
      ? 'To heirs'
      : chartMetric.value === 'toHeirsChange'
        ? 'Impact vs baseline'
        : 'Shortfall';

  return {
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      valueFormatter: (v) => (typeof v === 'number' ? Money.format(v) : '—'),
    },
    grid: { left: 190, right: 30, top: 16, bottom: 28 },
    xAxis: {
      type: 'value',
      axisLabel: { formatter: (val: number) => Money.format(val) },
    },
    yAxis: {
      type: 'category',
      data: labels,
      inverse: true,
    },
    series: [
      {
        name: seriesName,
        type: 'bar',
        data,
        barMaxWidth: 26,
      },
    ],
  };
});

const chartHeight = computed(() => {
  const count = (response.value?.cases?.length ?? 0) + (response.value?.plan ? 1 : 0);
  return `${Math.max(240, count * 36)}px`;
});

interface StressTableRow {
  key: string;
  label: string;
  description: string;
  funded: boolean;
  firstShortfallYear?: number;
  toHeirs?: number;
  toHeirsChange?: number;
  shortfall?: number;
  notes: string;
  isBaseline: boolean;
  outcome?: StressOutcome;
  caseItem?: StressCaseItem;
}

function failureReasonSummary(outcome: StressOutcome | undefined): string {
  if (!outcome || outcome.funded) return '';
  const reasons: string[] = [];
  if (outcome.firstHouseholdShortfallYear !== undefined) {
    reasons.push(`Household short (${Year.format(outcome.firstHouseholdShortfallYear)})`);
  }
  if (outcome.firstCorporateShortfallYear !== undefined) {
    reasons.push(`Corporation short (${Year.format(outcome.firstCorporateShortfallYear)})`);
  }
  if ((outcome.unsettled?.length ?? 0) > 0) {
    reasons.push(`Solver unsettled (${Count.format(outcome.unsettled!.length)})`);
  }
  return reasons.join(' · ');
}

const stressTableRows = computed<StressTableRow[]>(() => {
  const res = response.value;
  if (!res) return [];
  const basis = dollarBasis.value;
  const rows: StressTableRow[] = [];
  if (res.plan) {
    rows.push({
      key: 'baseline',
      label: 'Baseline plan',
      description: 'Current plan assumptions with no stress shock applied',
      funded: Boolean(res.plan.funded),
      firstShortfallYear: res.plan.firstShortfallYear,
      toHeirs: res.plan.amounts?.[basis]?.toHeirs,
      shortfall: res.plan.amounts?.[basis]?.shortfall,
      notes: failureReasonSummary(res.plan) || 'Current plan',
      isBaseline: true,
      outcome: res.plan,
    });
  }
  for (const [idx, c] of (res.cases ?? []).entries()) {
    const parts: string[] = [];
    if (c.applies === false) {
      parts.push('No change vs baseline');
    } else {
      const reason = failureReasonSummary(c.outcome);
      if (reason) parts.push(reason);
      if (c.history) {
        parts.push(
          `${Count.format(c.history.startYears)} start years · worst ${Year.format(c.history.worstStartYear)}${
            c.history.shortStarts?.length ? ` (${Count.format(c.history.shortStarts.length)} short)` : ''
          }`,
        );
      }
    }
    rows.push({
      key: `case-${idx}`,
      label: caseLabel(c),
      description: describeStressCase(c.stressCase),
      funded: Boolean(c.outcome?.funded),
      firstShortfallYear: c.outcome?.firstShortfallYear,
      toHeirs: c.outcome?.amounts?.[basis]?.toHeirs,
      toHeirsChange: c.outcome?.amounts?.[basis]?.toHeirsChange,
      shortfall: c.outcome?.amounts?.[basis]?.shortfall,
      notes: parts.join(' · '),
      isBaseline: false,
      outcome: c.outcome,
      caseItem: c,
    });
  }
  return rows;
});

const selectedRow = computed<StressTableRow | null>(() => {
  if (!selectedRowKey.value) return null;
  return stressTableRows.value.find((r) => r.key === selectedRowKey.value) ?? null;
});

async function openInResults(row: StressTableRow, startYear?: number): Promise<void> {
  if (!row.caseItem?.stressCase) return;
  const effectiveStartYear = startYear ?? row.caseItem.history?.worstStartYear;
  const label =
    effectiveStartYear !== undefined ? `${row.label} (${Year.format(effectiveStartYear)} start)` : row.label;
  const ok = await inspectStressCase({
    label,
    description: row.description,
    stressCase: row.caseItem.stressCase,
    personId: row.caseItem.personId,
    startYear: effectiveStartYear,
  });
  if (ok) {
    selectPlanView('results');
  }
}

async function openInCompare(row: StressTableRow, startYear?: number): Promise<void> {
  if (!row.caseItem?.stressCase) return;
  const effectiveStartYear = startYear ?? row.caseItem.history?.worstStartYear;
  const label =
    effectiveStartYear !== undefined ? `${row.label} (${Year.format(effectiveStartYear)} start)` : row.label;
  await openStressComparison({
    label,
    description: row.description,
    stressCase: row.caseItem.stressCase,
    personId: row.caseItem.personId,
    startYear: effectiveStartYear,
  });
}

const fmtMoney = (v: unknown) => Money.format(typeof v === 'number' ? v : undefined);
const fmtYear = (v: unknown) => (typeof v === 'number' ? Year.format(v) : '—');

const stressTableColumns: ReadonlyArray<DataTableColumn<StressTableRow>> = [
  { key: 'scenario', label: 'Scenario', cellClass: 'name-cell', value: (r) => r.label },
  { key: 'status', label: 'Status', value: (r) => (r.funded ? 'Funded' : 'Shortfall') },
  { key: 'firstShortfall', label: 'First shortfall', align: 'right', value: (r) => r.firstShortfallYear, format: fmtYear },
  { key: 'toHeirs', label: 'To heirs', align: 'right', value: (r) => r.toHeirs, format: fmtMoney },
  {
    key: 'impact',
    label: 'Impact vs baseline',
    align: 'right',
    value: (r) => (r.isBaseline ? undefined : r.toHeirsChange),
    format: (v, r) => (r.isBaseline ? '—' : fmtMoney(v)),
  },
  { key: 'shortfall', label: 'Shortfall', align: 'right', value: (r) => r.shortfall, format: fmtMoney },
  { key: 'notes', label: 'Notes', cellClass: 'muted-note', value: (r) => r.notes },
];
</script>

<template>
  <div class="stress-view">
    <PageHeader
      title="Stress Test"
      subtitle="Test plan resilience against market crashes, inflation spikes, historical sequences, and longevity"
      guide="stress"
      dollars
    >
      <template #actions>
        <button
          type="button"
          class="btn-primary"
          :disabled="running || (stressPresets.length > 0 && selectedPresets.length === 0)"
          @click="runStress"
        >
          <span class="icon icon-sm" aria-hidden="true">science</span>
          <span>{{ running ? 'Running…' : 'Run stress cases' }}</span>
        </button>
      </template>
    </PageHeader>

    <p v-if="errorText" class="error-text" role="alert">{{ errorText }}</p>

    <div v-if="isStressStale" class="stale-banner" role="status">
      <div class="stale-banner-copy">
        <span class="icon icon-sm" aria-hidden="true">info</span>
        <span>
          Baseline plan inputs changed since these stress cases were last run. Re-run to update scenarios against the
          current forecast.
        </span>
      </div>
      <button type="button" class="btn-secondary" :disabled="running" @click="runStress">
        <span class="icon icon-sm" aria-hidden="true">refresh</span>
        <span>Re-run now</span>
      </button>
    </div>

    <div class="cards-stack">
      <SectionCard
        title="Stress presets"
        subtitle="Preset scenarios offered by the simulation engine"
        guide="stress"
      >
        <template #actions>
          <button
            v-if="stressPresets.length > 0"
            type="button"
            class="btn-secondary"
            @click="selectAllPresets"
          >
            Select all
          </button>
          <button
            v-if="stressPresets.length > 0"
            type="button"
            class="btn-secondary"
            @click="clearPresets"
          >
            Clear
          </button>
          <button
            v-if="stressPresetsError"
            type="button"
            class="btn-secondary"
            :disabled="isLoadingStressPresets"
            @click="ensurePresets(true)"
          >
            Reload
          </button>
        </template>

        <p v-if="stressPresetsError" class="error-text" role="alert">{{ stressPresetsError }}</p>
        <p v-else-if="isLoadingStressPresets" class="muted-note">Loading stress presets…</p>
        <div v-else-if="stressPresets.length > 0" class="preset-grid">
          <label
            v-for="item in stressPresets"
            :key="item.preset"
            class="preset-card"
            :class="{ selected: item.preset && selectedPresets.includes(item.preset) }"
          >
            <input
              type="checkbox"
              :checked="Boolean(item.preset && selectedPresets.includes(item.preset))"
              @change="item.preset && togglePreset(item.preset)"
            />
            <div class="preset-body">
              <span class="preset-title">{{ stressPresetLabel(item.preset) }}</span>
              <span class="preset-desc">{{ describeStressCase(item.stressCase) }}</span>
            </div>
          </label>
        </div>
        <p v-else class="muted-note">No presets returned by server.</p>
      </SectionCard>

      <template v-if="response">
        <div class="kpi-grid">
          <div class="kpi-tile">
            <span class="kpi-label">Funded scenarios</span>
            <span class="kpi-value tabular-nums funded-text">{{ Count.format(response.summary?.funded) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Total cases run</span>
            <span class="kpi-value tabular-nums">{{ Count.format(response.cases?.length ?? 0) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Scenarios with shortfall</span>
            <span class="kpi-value tabular-nums shortfall-text">
              {{ Count.format(response.summary?.shortRuns?.length ?? 0) }}
            </span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Worst case to heirs</span>
            <span class="kpi-value tabular-nums">
              {{ Money.format(worstCase?.outcome?.amounts?.[dollarBasis]?.toHeirs) }}
            </span>
            <span v-if="worstCase" class="kpi-sub">{{ caseLabel(worstCase) }}</span>
          </div>
        </div>

        <SectionCard
          title="Baseline vs stress outcomes"
          subtitle="Comparing API outcome figures across scenarios (year-by-year stressed trajectories are not emitted by the stress endpoint)"
        >
          <template #actions>
            <div class="filter-pills" role="group" aria-label="Comparison metric">
              <button
                type="button"
                class="pill-btn"
                :class="{ active: chartMetric === 'toHeirs' }"
                @click="chartMetric = 'toHeirs'"
              >
                To heirs
              </button>
              <button
                type="button"
                class="pill-btn"
                :class="{ active: chartMetric === 'toHeirsChange' }"
                @click="chartMetric = 'toHeirsChange'"
              >
                Impact vs baseline
              </button>
              <button
                type="button"
                class="pill-btn"
                :class="{ active: chartMetric === 'shortfall' }"
                @click="chartMetric = 'shortfall'"
              >
                Shortfall
              </button>
            </div>
          </template>

          <EChart :option="comparisonChartOption" :height="chartHeight" />
        </SectionCard>

        <SectionCard
          v-if="(response.warnings?.length ?? 0) > 0"
          title="Simulation warnings"
          subtitle="Notices returned by the stress engine"
        >
          <ul class="warning-list">
            <li v-for="(w, idx) in response.warnings" :key="idx" class="warning-item">
              <span v-if="w.year" class="warning-year tabular-nums">{{ Year.format(w.year) }}</span>
              <span>{{ w.message || w.code }}</span>
            </li>
          </ul>
        </SectionCard>

        <SectionCard
          title="Stress scenarios"
          subtitle="Click any scenario to inspect failure details, historical cohorts, or open its year-by-year projection"
        >
          <p v-if="stressInspectError" class="error-text" role="alert">{{ stressInspectError }}</p>
          <div class="split-layout" :class="{ single: !selectedRow }">
            <div class="table-pane">
              <DataTable
                :columns="stressTableColumns"
                :rows="stressTableRows"
                :row-key="(r) => r.key"
                :row-class="(r) => (selectedRowKey === r.key ? 'selected' : undefined)"
                selectable
                searchable
                search-placeholder="Filter scenarios…"
                :csv-name="`cfo-stress-scenarios-${dollarBasis}`"
                @row-click="(r) => (selectedRowKey = r.key)"
              >
                <template #cell-status="{ row }">
                  <span class="status-pill" :class="row.funded ? 'funded' : 'shortfall'">
                    {{ row.funded ? 'Funded' : 'Shortfall' }}
                  </span>
                </template>
              </DataTable>
            </div>

            <InspectorDrawer
              v-if="selectedRow"
              :title="selectedRow.label"
              :subtitle="selectedRow.description"
              :removable="false"
              closable
              @close="selectedRowKey = null"
            >
              <div class="inspector-stack">
                <div class="inspector-status-row">
                  <span class="status-pill" :class="selectedRow.funded ? 'funded' : 'shortfall'">
                    {{ selectedRow.funded ? 'Funded' : 'Shortfall' }}
                  </span>
                  <span v-if="selectedRow.outcome?.lastYear" class="muted-note tabular-nums">
                    Through {{ Year.format(selectedRow.outcome.lastYear) }}
                  </span>
                </div>

                <div v-if="!selectedRow.funded && selectedRow.outcome" class="failure-box">
                  <h4 class="inspector-section-title">Why it failed</h4>
                  <dl class="detail-list">
                    <div class="detail-row">
                      <dt>First failure year</dt>
                      <dd class="tabular-nums">{{ fmtYear(selectedRow.outcome.firstShortfallYear) }}</dd>
                    </div>
                    <div v-if="selectedRow.outcome.firstHouseholdShortfallYear !== undefined" class="detail-row">
                      <dt>Household shortfall starts</dt>
                      <dd class="tabular-nums">{{ Year.format(selectedRow.outcome.firstHouseholdShortfallYear) }}</dd>
                    </div>
                    <div v-if="selectedRow.outcome.firstCorporateShortfallYear !== undefined" class="detail-row">
                      <dt>Corporate shortfall starts</dt>
                      <dd class="tabular-nums">{{ Year.format(selectedRow.outcome.firstCorporateShortfallYear) }}</dd>
                    </div>
                    <div v-if="(selectedRow.outcome.unsettled?.length ?? 0) > 0" class="detail-row">
                      <dt>Unsettled solver years</dt>
                      <dd class="tabular-nums">{{ Count.format(selectedRow.outcome.unsettled!.length) }}</dd>
                    </div>
                  </dl>
                  <ul v-if="(selectedRow.outcome.unsettled?.length ?? 0) > 0" class="warning-list compact">
                    <li v-for="(w, wIdx) in selectedRow.outcome.unsettled" :key="wIdx" class="warning-item">
                      <span v-if="w.year" class="warning-year tabular-nums">{{ Year.format(w.year) }}</span>
                      <span>{{ w.message || w.code }}</span>
                    </li>
                  </ul>
                </div>

                <div v-if="selectedRow.outcome" class="inspector-section">
                  <h4 class="inspector-section-title">Outcome summary</h4>
                  <dl class="detail-list">
                    <div class="detail-row">
                      <dt>To heirs (nominal / real)</dt>
                      <dd class="tabular-nums">
                        {{ Money.format(selectedRow.outcome.amounts?.nominal?.toHeirs) }} /
                        {{ Money.format(selectedRow.outcome.amounts?.real?.toHeirs) }}
                      </dd>
                    </div>
                    <div v-if="!selectedRow.isBaseline" class="detail-row">
                      <dt>Impact vs baseline (nominal / real)</dt>
                      <dd class="tabular-nums">
                        {{ Money.format(selectedRow.outcome.amounts?.nominal?.toHeirsChange) }} /
                        {{ Money.format(selectedRow.outcome.amounts?.real?.toHeirsChange) }}
                      </dd>
                    </div>
                    <div class="detail-row">
                      <dt>Total shortfall (nominal / real)</dt>
                      <dd class="tabular-nums">
                        {{ Money.format(selectedRow.outcome.amounts?.nominal?.shortfall) }} /
                        {{ Money.format(selectedRow.outcome.amounts?.real?.shortfall) }}
                      </dd>
                    </div>
                    <div v-if="selectedRow.outcome.lowestReserve !== undefined" class="detail-row">
                      <dt>Lowest liquid reserve (real)</dt>
                      <dd class="tabular-nums">{{ Money.format(selectedRow.outcome.lowestReserve) }}</dd>
                    </div>
                  </dl>
                </div>

                <div v-if="selectedRow.caseItem?.stressCase" class="inspector-cta">
                  <button
                    type="button"
                    class="btn-primary full-width"
                    :disabled="isInspectingStressCase"
                    @click="openInResults(selectedRow)"
                  >
                    <span class="icon icon-sm" aria-hidden="true">monitoring</span>
                    <span>
                      {{
                        isInspectingStressCase
                          ? 'Projecting…'
                          : selectedRow.caseItem.history?.worstStartYear !== undefined
                            ? `Inspect worst cohort (${Year.format(selectedRow.caseItem.history.worstStartYear)}) in Results`
                            : 'Inspect year-by-year in Results'
                      }}
                    </span>
                  </button>
                  <button
                    type="button"
                    class="btn-secondary full-width"
                    @click="openInCompare(selectedRow)"
                  >
                    <span class="icon icon-sm" aria-hidden="true">compare_arrows</span>
                    <span>Compare vs. baseline</span>
                  </button>
                </div>

                <div
                  v-if="selectedRow.caseItem?.history && (selectedRow.caseItem.history.shortStarts?.length ?? 0) > 0"
                  class="inspector-section"
                >
                  <h4 class="inspector-section-title">
                    Failing historical start years ({{ Count.format(selectedRow.caseItem.history.shortStarts!.length) }}
                    of {{ Count.format(selectedRow.caseItem.history.startYears) }})
                  </h4>
                  <ul class="cohort-list">
                    <li
                      v-for="s in selectedRow.caseItem.history.shortStarts"
                      :key="s.startYear"
                      class="cohort-row"
                    >
                      <span class="cohort-meta tabular-nums">
                        <strong>{{ Year.format(s.startYear) }}</strong>
                        <span class="muted-note">short in {{ Year.format(s.firstShortfallYear) }}</span>
                      </span>
                      <div class="cohort-actions">
                        <button
                          type="button"
                          class="btn-secondary btn-xs"
                          :disabled="isInspectingStressCase"
                          @click="openInResults(selectedRow, s.startYear)"
                        >
                          Inspect
                        </button>
                        <button
                          type="button"
                          class="btn-secondary btn-xs"
                          @click="openInCompare(selectedRow, s.startYear)"
                        >
                          Compare
                        </button>
                      </div>
                    </li>
                  </ul>
                </div>
              </div>
            </InspectorDrawer>
          </div>
        </SectionCard>
      </template>

      <SectionCard v-else title="Stress scenarios" subtitle="Run stress cases to compare against your baseline plan">
        <p class="muted-note">
          Select presets above and click "Run stress cases" to evaluate your plan under market, inflation, historical, and longevity shocks.
        </p>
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

.error-text {
  color: var(--color-error);
  font-size: 13px;
  margin: 0 0 12px;
}

.stale-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 14px;
  margin: 0 0 14px;
  border: 1px solid var(--color-border);
  border-left: 3px solid var(--color-primary);
  border-radius: var(--radius-default);
  background: var(--color-surface-card);
  font-size: 13px;
  color: var(--color-on-surface-variant);
}

.stale-banner-copy {
  display: flex;
  align-items: center;
  gap: 8px;
}

.stale-banner-copy .icon {
  color: var(--color-primary);
  flex-shrink: 0;
}

.preset-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
  gap: 10px;
}

.preset-card {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 12px;
  border-radius: 6px;
  border: 1px solid var(--color-border);
  background: var(--color-surface);
  cursor: pointer;
}

.preset-card.selected {
  border-color: var(--color-primary);
  background: var(--color-primary-container);
}

.preset-body {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.preset-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.preset-desc {
  font-size: 12px;
  color: var(--color-on-surface-variant);
}

.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
}

.kpi-tile {
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.kpi-label {
  font-size: 12px;
  color: var(--color-on-surface-variant);
  font-weight: 500;
}

.kpi-value {
  font-size: 22px;
  line-height: 28px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.kpi-sub {
  font-size: 12px;
  color: var(--color-muted);
}

.funded-text {
  color: var(--color-success);
}

.shortfall-text {
  color: var(--color-error);
}

.filter-pills {
  display: flex;
  gap: 6px;
}

.pill-btn {
  padding: 5px 12px;
  border-radius: var(--radius-full);
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface-variant);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.pill-btn.active {
  background: var(--color-primary-container);
  border-color: var(--color-primary);
  color: var(--color-on-primary-container);
}

.table-scroll {
  overflow-x: auto;
}

.data-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.data-table th,
.data-table td {
  padding: 10px 12px;
  border-bottom: 1px solid var(--color-border);
  text-align: left;
  white-space: nowrap;
}

.data-table th {
  background: var(--color-surface-subtle);
  font-size: 12px;
  font-weight: 500;
  color: var(--color-on-surface-variant);
}

.name-cell {
  font-weight: 500;
}

.num-col {
  text-align: right;
}

.status-pill {
  display: inline-flex;
  padding: 2px 8px;
  border-radius: var(--radius-full);
  font-size: 11px;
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

.muted-note {
  margin: 0;
  color: var(--color-muted);
  font-size: 13px;
}

.btn-xs {
  height: 26px;
  padding: 0 9px;
  font-size: 12px;
}

.inspector-cta {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.cohort-actions {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.full-width {
  width: 100%;
  justify-content: center;
}

.split-layout {
  display: grid;
  grid-template-columns: minmax(0, 62%) minmax(320px, 38%);
  gap: var(--space-md);
  align-items: start;
}

.split-layout.single {
  grid-template-columns: minmax(0, 1fr);
}

.table-pane {
  min-width: 0;
}

.inspector-stack {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.inspector-status-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.inspector-section {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding-top: 10px;
  border-top: 1px solid var(--color-border);
}

.inspector-section-title {
  margin: 0;
  font-size: 12px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.failure-box {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px 12px;
  border-radius: 6px;
  border: 1px solid var(--color-border);
  border-left: 3px solid var(--color-error);
  background: var(--color-surface-subtle);
}

.detail-list {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.detail-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
  font-size: 12px;
}

.detail-row dt {
  color: var(--color-on-surface-variant);
}

.detail-row dd {
  margin: 0;
  font-weight: 500;
  color: var(--color-on-surface);
  text-align: right;
}

.warning-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.warning-list.compact {
  padding-top: 4px;
  border-top: 1px solid var(--color-border);
}

.warning-item {
  display: flex;
  align-items: baseline;
  gap: 8px;
  font-size: 12px;
  color: var(--color-on-surface-variant);
}

.warning-year {
  font-weight: 600;
  color: var(--color-on-surface);
  flex-shrink: 0;
}

.inspector-cta {
  padding-top: 4px;
}

.cohort-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 240px;
  overflow-y: auto;
}

.cohort-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 6px 8px;
  border-radius: 6px;
  background: var(--color-surface-subtle);
  border: 1px solid var(--color-border);
}

.cohort-meta {
  display: flex;
  align-items: baseline;
  gap: 8px;
  font-size: 12px;
}
</style>
