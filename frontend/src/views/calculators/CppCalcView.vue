<script setup lang="ts">
import { computed, ref } from 'vue';
import type { EChartsOption } from 'echarts';
import PageHeader from '@/components/ui/PageHeader.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import RateInput from '@/components/ui/RateInput.vue';
import ProblemAlert from '@/components/ui/ProblemAlert.vue';
import AdvancedToggle from '@/components/ui/AdvancedToggle.vue';
import DataTable, { type DataTableColumn } from '@/components/ui/DataTable.vue';
import FormLineBadge from '@/components/ui/FormLineBadge.vue';
import EChart from '@/components/ui/EChart.vue';
import { ApiError, postJson, type ProblemDetail } from '@/api/client';
import { Count, Factor, Money, Month, Rate, Year, enumLabel, optNum, parseOptionalInt } from '@/lib/format';
import { useCalculator } from '@/lib/useCalculator';
import { dollarBasis } from '@/stores/theme';
import type { components } from '@/api/schema';

type CppEstimateRequest = components['schemas']['CppEstimateRequest'];
type CppResponse = components['schemas']['CppCalculator.EachAgeResponse'];
type AgeEstimate = components['schemas']['CppCalculator.AgeEstimate'];
type CppStatementRequest = components['schemas']['CppInputs.CppStatementRequest'];
type CppStatement = components['schemas']['CppInputs.CppStatement'];
type CppEarningsRecord = components['schemas']['CppEarningsRecord'];
type CppFromEarnings = components['schemas']['CppCalculator.CppEstimate.FromEarnings'];
type CppContributoryYear = NonNullable<CppFromEarnings['years']>[number];
type ChildRearingRow = components['schemas']['CppEarningsRecord.FamilyAllowanceMonths'];
type DisabilityRow = components['schemas']['CppEarningsRecord.Disability'];

interface EarningsRow {
  year: string;
  amount: number | null;
}

const sourceMode = ref<'ESTIMATE' | 'EARNINGS'>('ESTIMATE');
const birthDate = ref('1976-04-12');
const annualAt65 = ref<number | null>(15_000);
const inflationRate = ref<number | null>(0.021);

// Earnings record populated by statement paste or manual rows
const earningsRows = ref<EarningsRow[]>([]);
const futureAnnualAmount = ref<number | null>(null);
const futureUntilDate = ref<string>('');
const futureIndexed = ref<boolean>(true);
const familyAllowanceRows = ref<ChildRearingRow[]>([]);
const disabilityRows = ref<DisabilityRow[]>([]);

// Statement paste state
const statementText = ref<string>('');
const statementBusy = ref<boolean>(false);
const statementProblem = ref<ProblemDetail | null>(null);
const statementSummary = ref<CppStatement | null>(null);

// Advanced statutory inputs
const asOfYear = ref<number | null>(null);
const detailStartAge = ref<number | null>(null);
const electedToStop = ref<string>('');
const pricesBase = ref<number | null>(null);
const pricesRate = ref<number | null>(null);
const wagesBase = ref<number | null>(null);
const wagesRate = ref<number | null>(null);

function buildEarningsMap(): Record<string, number> {
  const map: Record<string, number> = {};
  for (const row of earningsRows.value) {
    const key = row.year.trim();
    const amt = optNum(row.amount);
    if (key && amt !== undefined) {
      map[key] = amt;
    }
  }
  return map;
}

function buildSource(): components['schemas']['CppPensionSource'] {
  if (sourceMode.value === 'EARNINGS') {
    const futureAmt = optNum(futureAnnualAmount.value);
    const futureEarnings =
      futureAmt !== undefined && futureUntilDate.value
        ? {
            annualAmount: futureAmt,
            untilDate: futureUntilDate.value,
            indexed: futureIndexed.value ? true : undefined,
          }
        : undefined;
    const familyAllowanceMonths = familyAllowanceRows.value
      .filter((r) => r.from && r.to)
      .map((r) => ({ from: r.from, to: r.to, childBorn: r.childBorn || undefined }));
    const disabilities = disabilityRows.value
      .filter((r) => r.from)
      .map((r) => ({
        from: r.from,
        to: r.to || undefined,
        applied: r.applied || undefined,
        becameDisabled: r.becameDisabled || undefined,
      }));
    const record: CppEarningsRecord = {
      _type: 'EARNINGS',
      earnings: buildEarningsMap(),
      futureEarnings,
      familyAllowanceMonths: familyAllowanceMonths.length > 0 ? familyAllowanceMonths : undefined,
      disabilities: disabilities.length > 0 ? disabilities : undefined,
    };
    return record;
  }
  return {
    _type: 'ESTIMATE',
    annualAt65: optNum(annualAt65.value) ?? 0,
  };
}

function buildIndex(
  base: number | null,
  rate: number | null,
): components['schemas']['InflationIndexRequest'] | undefined {
  const b = parseOptionalInt(base);
  const r = optNum(rate);
  if (b === undefined || r === undefined) return undefined;
  return { base: b, rate: r };
}

const { result, problem, busy } = useCalculator<CppEstimateRequest, CppResponse>(
  '/api/v1/personal/benefit/cpp/estimate',
  () => ({
    birthDate: birthDate.value,
    asOfYear: parseOptionalInt(asOfYear.value),
    inflationRate: optNum(inflationRate.value) ?? 0.021,
    prices: buildIndex(pricesBase.value, pricesRate.value),
    wages: buildIndex(wagesBase.value, wagesRate.value),
    source: buildSource(),
    starts: {
      _type: 'EACH_AGE',
      detailStartAge: parseOptionalInt(detailStartAge.value),
      electedToStop: electedToStop.value || undefined,
    },
  }),
  [
    sourceMode,
    birthDate,
    annualAt65,
    inflationRate,
    earningsRows,
    futureAnnualAmount,
    futureUntilDate,
    futureIndexed,
    familyAllowanceRows,
    disabilityRows,
    asOfYear,
    detailStartAge,
    electedToStop,
    pricesBase,
    pricesRate,
    wagesBase,
    wagesRate,
  ],
);

const estimates = computed<AgeEstimate[]>(() => result.value?.estimates ?? []);
const warnings = computed(() => result.value?.warnings ?? []);

function monthlyOf(est: AgeEstimate): number | undefined {
  return dollarBasis.value === 'nominal' ? est.pension?.nominal?.monthly : est.real?.monthly;
}

function yearlyOf(est: AgeEstimate): number | undefined {
  return dollarBasis.value === 'nominal' ? est.pension?.nominal?.yearly : est.real?.yearly;
}

const detailedYears = computed(() => {
  for (const est of estimates.value) {
    const p = est.pension;
    if (p && p._type === 'EARNINGS') {
      const fromEarnings = p as CppFromEarnings;
      if (fromEarnings.years && fromEarnings.years.length > 0) {
        return { startAge: fromEarnings.startAge, years: fromEarnings.years };
      }
    }
  }
  return null;
});

const EXCLUDED_LABELS: Record<string, string> = {
  DROPOUT: 'Drop-out',
  CHILD_REARING: 'Child-rearing',
};

function excludedLabel(val: string | undefined): string {
  return enumLabel(val, EXCLUDED_LABELS);
}

const formatMoneyCell = (v: unknown): string => Money.format(typeof v === 'number' ? v : undefined);
const formatCountCell = (v: unknown): string => Count.format(typeof v === 'number' ? v : undefined);
const formatYearCell = (v: unknown): string => Year.format(typeof v === 'number' ? v : undefined);

function formatBreakEven(point: { age?: number; date?: string } | undefined): string {
  if (point?.age === undefined) return '—';
  return `${Factor.format(point.age, 1)} (${Month.format(point.date)})`;
}

const estimateColumns: DataTableColumn<AgeEstimate>[] = [
  {
    key: 'startAge',
    label: 'Start age',
    tabular: true,
    value: (e) => e.pension?.startAge,
    format: formatCountCell,
  },
  {
    key: 'firstPayment',
    label: 'First payment',
    tabular: true,
    value: (e) => e.pension?.firstPayment,
    format: (v) => Month.format(typeof v === 'string' ? v : undefined),
  },
  {
    key: 'adjustmentFactor',
    label: 'Factor',
    align: 'right',
    value: (e) => e.pension?.adjustmentFactor,
    format: (v) => Factor.format(typeof v === 'number' ? v : undefined),
  },
  {
    key: 'monthly',
    label: 'Monthly',
    align: 'right',
    value: (e) => monthlyOf(e),
    format: formatMoneyCell,
  },
  {
    key: 'annual',
    label: 'Annual',
    align: 'right',
    value: (e) => yearlyOf(e),
    format: formatMoneyCell,
  },
  {
    key: 'breakEvenVs60',
    label: 'Break-even vs 60',
    align: 'right',
    value: (e) => e.breakEvenVs60?.[dollarBasis.value]?.age,
    format: (_, e) => formatBreakEven(e.breakEvenVs60?.[dollarBasis.value]),
  },
  {
    key: 'breakEvenVs65',
    label: 'Break-even vs 65',
    align: 'right',
    value: (e) => e.breakEvenVs65?.[dollarBasis.value]?.age,
    format: (_, e) => formatBreakEven(e.breakEvenVs65?.[dollarBasis.value]),
  },
];

const contributoryYearColumns: DataTableColumn<CppContributoryYear>[] = [
  {
    key: 'year',
    label: 'Year',
    tabular: true,
    value: (yr) => yr.year,
    format: formatYearCell,
  },
  {
    key: 'months',
    label: 'Months',
    align: 'right',
    value: (yr) => yr.months,
    format: formatCountCell,
  },
  {
    key: 'countedMonths',
    label: 'Counted',
    align: 'right',
    value: (yr) => yr.countedMonths,
    format: formatCountCell,
  },
  {
    key: 'earnings',
    label: 'Earnings',
    align: 'right',
    value: (yr) => yr.earnings,
    format: formatMoneyCell,
  },
  {
    key: 'ympe',
    label: 'YMPE',
    align: 'right',
    value: (yr) => yr.ympe,
    format: formatMoneyCell,
  },
  {
    key: 'ympeShare',
    label: 'Share',
    align: 'right',
    value: (yr) => yr.ympeShare,
    format: (v) => Rate.format(typeof v === 'number' ? v : undefined, 1),
  },
  {
    key: 'status',
    label: 'Status',
    value: (yr) => excludedLabel(yr.excluded),
  },
];

const breakEvenChartOption = computed<EChartsOption>(() => {
  const ages = estimates.value.map((e) => Count.format(e.pension?.startAge));
  const vs60 = estimates.value.map((e) => e.breakEvenVs60?.[dollarBasis.value]?.age ?? null);
  const vs65 = estimates.value.map((e) => e.breakEvenVs65?.[dollarBasis.value]?.age ?? null);
  return {
    tooltip: {
      trigger: 'axis',
      valueFormatter: (val) => (typeof val === 'number' ? Factor.format(val, 1) : '—'),
    },
    legend: { bottom: 0 },
    grid: { left: 52, right: 20, top: 20, bottom: 44 },
    xAxis: { type: 'category', name: 'Start age', nameLocation: 'middle', nameGap: 26, data: ages },
    yAxis: {
      type: 'value',
      scale: true,
      name: 'Age',
      axisLabel: { formatter: (val: number) => Factor.format(val, 1) },
    },
    series: [
      {
        name: 'Break-even vs 60',
        type: 'line',
        connectNulls: false,
        smooth: false,
        data: vs60,
        color: '#2563eb',
      },
      {
        name: 'Break-even vs 65',
        type: 'line',
        connectNulls: false,
        smooth: false,
        data: vs65,
        color: '#0f766e',
      },
    ],
  };
});

const annualPensionChartOption = computed<EChartsOption>(() => {
  const ages = estimates.value.map((e) => Count.format(e.pension?.startAge));
  const yearly = estimates.value.map((e) => yearlyOf(e) ?? null);
  return {
    tooltip: {
      trigger: 'axis',
      valueFormatter: (val) => (typeof val === 'number' ? Money.format(val) : '—'),
    },
    grid: { left: 72, right: 20, top: 20, bottom: 40 },
    xAxis: { type: 'category', name: 'Start age', nameLocation: 'middle', nameGap: 26, data: ages },
    yAxis: {
      type: 'value',
      axisLabel: { formatter: (val: number) => Money.format(val) },
    },
    series: [
      {
        name: 'Annual pension',
        type: 'bar',
        data: yearly,
        color: '#2563eb',
      },
    ],
  };
});

async function parseStatement(): Promise<void> {
  statementBusy.value = true;
  statementProblem.value = null;
  statementSummary.value = null;
  try {
    const res = await postJson<CppStatementRequest, CppStatement>(
      '/api/v1/personal/benefit/cpp/statement',
      { text: statementText.value },
    );
    statementSummary.value = res;
    const entries = Object.entries(res.earnings ?? {}).sort(([a], [b]) => a.localeCompare(b));
    earningsRows.value = entries.map(([year, amount]) => ({ year, amount }));
    if (entries.length > 0) {
      sourceMode.value = 'EARNINGS';
    }
  } catch (err) {
    if (err instanceof ApiError) {
      statementProblem.value = err.problem;
    } else {
      statementProblem.value = {
        title: 'Could not parse statement',
        detail: err instanceof Error ? err.message : 'Unexpected error',
      };
    }
  } finally {
    statementBusy.value = false;
  }
}

function addEarningsRow(): void {
  earningsRows.value.push({ year: '', amount: null });
}

function removeEarningsRow(idx: number): void {
  earningsRows.value.splice(idx, 1);
}

function addFamilyAllowanceRow(): void {
  familyAllowanceRows.value.push({ from: '', to: '', childBorn: '' });
}

function removeFamilyAllowanceRow(idx: number): void {
  familyAllowanceRows.value.splice(idx, 1);
}

function addDisabilityRow(): void {
  disabilityRows.value.push({ from: '', to: '', applied: '', becameDisabled: '' });
}

function removeDisabilityRow(idx: number): void {
  disabilityRows.value.splice(idx, 1);
}
</script>

<template>
  <div class="calc-view">
    <PageHeader
      title="CPP"
      subtitle="Compare Canada Pension Plan amounts and break-even ages from age 60 to 70"
      guide="cpp"
      dollars
    />

    <ProblemAlert :problem="problem" />

    <div class="calc-layout">
      <div class="calc-inputs">
        <SectionCard title="CPP inputs">
          <div class="fields-stack">
            <div class="mode-toggle" role="group" aria-label="Pension input source">
              <button
                type="button"
                class="mode-btn"
                :class="{ active: sourceMode === 'ESTIMATE' }"
                @click="sourceMode = 'ESTIMATE'"
              >
                Service Canada estimate
              </button>
              <button
                type="button"
                class="mode-btn"
                :class="{ active: sourceMode === 'EARNINGS' }"
                @click="sourceMode = 'EARNINGS'"
              >
                Earnings record
              </button>
            </div>

            <label class="field">
              <span class="field-label">
                <span>Birth date</span>
                <FormLineBadge operation="personal-benefit-cpp-estimate" path="birthDate" />
              </span>
              <input v-model="birthDate" type="date" class="text-input tabular-nums" />
            </label>

            <label v-if="sourceMode === 'ESTIMATE'" class="field">
              <span class="field-label">
                <span>Estimated annual pension at 65</span>
                <FormLineBadge operation="personal-benefit-cpp-estimate" path="source.annualAt65" />
              </span>
              <MoneyInput v-model="annualAt65" placeholder="$15,000" />
              <span class="field-hint">My Service Canada Account monthly estimate times twelve</span>
            </label>

            <label class="field">
              <span class="field-label">
                <span>Inflation rate</span>
                <FormLineBadge operation="personal-benefit-cpp-estimate" path="inflationRate" />
              </span>
              <RateInput v-model="inflationRate" placeholder="2.1" />
            </label>
          </div>

          <AdvancedToggle label="Advanced statutory inputs">
            <div class="advanced-sections">
              <div class="grid-2">
                <label class="field">
                  <span class="field-label">As-of year (real $)</span>
                  <input v-model.number="asOfYear" type="number" min="1966" max="2100" placeholder="Current year" class="text-input tabular-nums" />
                </label>
                <label class="field">
                  <span class="field-label">Detail start age</span>
                  <input v-model.number="detailStartAge" type="number" min="60" max="70" placeholder="Standard age" class="text-input tabular-nums" />
                </label>
              </div>
              <label class="field">
                <span class="field-label">
                  <span>CPT30 election to stop month</span>
                  <FormLineBadge operation="personal-benefit-cpp-estimate" path="starts.electedToStop" />
                </span>
                <input v-model="electedToStop" type="month" class="text-input tabular-nums" />
              </label>

              <div v-if="sourceMode === 'EARNINGS'" class="adv-group">
                <h3 class="adv-heading">Future earnings</h3>
                <div class="grid-2">
                  <label class="field">
                    <span class="field-label">Annual amount</span>
                    <MoneyInput v-model="futureAnnualAmount" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">Last day of work</span>
                    <input v-model="futureUntilDate" type="date" class="text-input tabular-nums" />
                  </label>
                </div>
                <label class="check-field">
                  <input v-model="futureIndexed" type="checkbox" />
                  <span>Indexed with wages from as-of year</span>
                </label>
              </div>

              <div class="adv-group">
                <h3 class="adv-heading">Price &amp; wage index overrides</h3>
                <div class="grid-2">
                  <label class="field">
                    <span class="field-label">Prices base year</span>
                    <input v-model.number="pricesBase" type="number" min="1966" max="2100" placeholder="Default" class="text-input tabular-nums" />
                  </label>
                  <label class="field">
                    <span class="field-label">Prices growth</span>
                    <RateInput v-model="pricesRate" placeholder="Inflation" />
                  </label>
                  <label class="field">
                    <span class="field-label">Wages base year</span>
                    <input v-model.number="wagesBase" type="number" min="1966" max="2100" placeholder="Default" class="text-input tabular-nums" />
                  </label>
                  <label class="field">
                    <span class="field-label">Wages growth</span>
                    <RateInput v-model="wagesRate" placeholder="Inflation" />
                  </label>
                </div>
              </div>

              <div v-if="sourceMode === 'EARNINGS'" class="adv-group">
                <div class="row-head">
                  <h3 class="adv-heading">Child-rearing drop-out periods</h3>
                  <button type="button" class="btn-inline" @click="addFamilyAllowanceRow">Add period</button>
                </div>
                <div v-for="(row, idx) in familyAllowanceRows" :key="`fa-${idx}`" class="sub-row">
                  <input v-model="row.from" type="month" aria-label="From month" class="text-input tabular-nums" />
                  <input v-model="row.to" type="month" aria-label="To month" class="text-input tabular-nums" />
                  <input v-model="row.childBorn" type="month" aria-label="Child birth month" class="text-input tabular-nums" />
                  <button type="button" class="btn-inline" @click="removeFamilyAllowanceRow(idx)">Remove</button>
                </div>
              </div>

              <div v-if="sourceMode === 'EARNINGS'" class="adv-group">
                <div class="row-head">
                  <h3 class="adv-heading">Disability periods</h3>
                  <button type="button" class="btn-inline" @click="addDisabilityRow">Add period</button>
                </div>
                <div v-for="(row, idx) in disabilityRows" :key="`dis-${idx}`" class="sub-row">
                  <input v-model="row.from" type="month" aria-label="Deemed from" class="text-input tabular-nums" />
                  <input v-model="row.to" type="month" aria-label="Deemed to" class="text-input tabular-nums" />
                  <input v-model="row.applied" type="month" aria-label="Applied month" class="text-input tabular-nums" />
                  <button type="button" class="btn-inline" @click="removeDisabilityRow(idx)">Remove</button>
                </div>
              </div>
            </div>
          </AdvancedToggle>
        </SectionCard>

        <SectionCard
          title="Statement of Contributions"
          subtitle="Paste text copied from My Service Canada Account to populate pensionable earnings"
        >
          <AdvancedToggle label="Paste statement">
            <div class="fields-stack">
              <ProblemAlert :problem="statementProblem" />
              <label class="field">
                <span class="field-label">Statement text</span>
                <textarea
                  v-model="statementText"
                  rows="6"
                  class="text-area tabular-nums"
                  placeholder="Paste rows copied from your Statement of Contributions (year and pensionable earnings)"
                />
              </label>
              <div class="actions-row">
                <button
                  type="button"
                  class="btn-primary"
                  :disabled="statementBusy || !statementText.trim()"
                  @click="parseStatement"
                >
                  {{ statementBusy ? 'Parsing…' : 'Parse statement' }}
                </button>
                <span v-if="statementSummary?.yearsRead !== undefined" class="parsed-status">
                  Read {{ Count.format(statementSummary.yearsRead) }} years ({{ Year.format(statementSummary.firstYear) }}–{{ Year.format(statementSummary.lastYear) }})
                </span>
              </div>
              <ul v-if="(statementSummary?.warnings ?? []).length > 0" class="warning-list">
                <li v-for="(w, i) in statementSummary?.warnings" :key="`sw-${i}`">{{ w.message ?? w.code }}</li>
              </ul>
            </div>
          </AdvancedToggle>

          <div v-if="earningsRows.length > 0 || sourceMode === 'EARNINGS'" class="earnings-editor">
            <div class="row-head">
              <h3 class="adv-heading">Pensionable earnings by year</h3>
              <button type="button" class="btn-inline" @click="addEarningsRow">Add year</button>
            </div>
            <div v-if="earningsRows.length > 0" class="table-scroll">
              <table class="data-table">
                <thead>
                  <tr>
                    <th>Year</th>
                    <th class="num-col">Pensionable earnings</th>
                    <th />
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="(row, idx) in earningsRows" :key="`earn-${idx}`">
                    <td>
                      <input v-model="row.year" type="text" inputmode="numeric" placeholder="YYYY" aria-label="Earnings year" class="text-input tabular-nums row-year" />
                    </td>
                    <td>
                      <MoneyInput v-model="row.amount" placeholder="$0" aria-label="Pensionable earnings" />
                    </td>
                    <td class="num-col">
                      <button type="button" class="btn-inline" @click="removeEarningsRow(idx)">Remove</button>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
            <p v-else class="busy-note">Paste a statement above or click Add year to enter pensionable earnings.</p>
          </div>
        </SectionCard>
      </div>

      <div id="estimates" class="calc-summary">
        <div v-if="result" class="kpi-grid-4">
          <div class="kpi-tile">
            <span class="kpi-label">As-of year</span>
            <span class="kpi-value tabular-nums">{{ Year.format(result.asOfYear) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Earliest age</span>
            <span class="kpi-value tabular-nums">{{ Count.format(result.earliestAge) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Standard age</span>
            <span class="kpi-value tabular-nums">{{ Count.format(result.standardAge) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Latest age</span>
            <span class="kpi-value tabular-nums">{{ Count.format(result.latestAge) }}</span>
          </div>
        </div>

        <SectionCard v-if="warnings.length > 0" title="Warnings">
          <ul class="warning-list">
            <li v-for="(w, i) in warnings" :key="`${w.code ?? 'warn'}-${i}`">{{ w.message ?? w.code }}</li>
          </ul>
        </SectionCard>

        <SectionCard
          v-if="estimates.length > 0"
          title="Break-even ages by start age"
          :subtitle="`Break-even ages returned by the API (${dollarBasis === 'nominal' ? 'nominal' : 'real'} dollars)`"
        >
          <EChart :option="breakEvenChartOption" height="260px" />
        </SectionCard>

        <SectionCard
          v-if="estimates.length > 0"
          title="Annual pension by start age"
          :subtitle="`${dollarBasis === 'nominal' ? 'Nominal' : 'Real'} annual pension at start`"
        >
          <EChart :option="annualPensionChartOption" height="240px" />
        </SectionCard>

        <SectionCard v-if="estimates.length > 0" title="Start age comparison" subtitle="Monthly, annual, adjustment factor, and break-even points">
          <DataTable
            :columns="estimateColumns"
            :rows="estimates"
            :row-key="(e, idx) => e.pension?.startAge ?? idx"
            :csv-name="`cpp-start-ages-${dollarBasis}`"
          />
        </SectionCard>

        <SectionCard
          v-if="detailedYears"
          title="Contributory period detail"
          :subtitle="`Start age ${Count.format(detailedYears.startAge)}`"
        >
          <DataTable
            :columns="contributoryYearColumns"
            :rows="detailedYears.years"
            :row-key="(yr, idx) => yr.year ?? idx"
            csv-name="cpp-contributory-years"
          />
        </SectionCard>

        <p v-if="busy && estimates.length === 0" class="busy-note">Calculating…</p>
      </div>
    </div>
  </div>
</template>

<style scoped>
.calc-layout {
  display: grid;
  grid-template-columns: minmax(340px, 40%) minmax(0, 60%);
  gap: var(--space-lg);
  align-items: start;
}

.calc-inputs,
.calc-summary {
  display: flex;
  flex-direction: column;
  gap: var(--space-md);
}

.fields-stack,
.advanced-sections,
.adv-group {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.adv-group {
  gap: 8px;
}

.adv-heading {
  margin: 0;
  font-size: 12px;
  font-weight: 600;
  color: var(--color-on-surface-variant);
}

.grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.field-label {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 500;
}

.field-hint {
  font-size: 11px;
  color: var(--color-muted);
}

.check-field {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  cursor: pointer;
}

.mode-toggle {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  padding: 2px;
  border-radius: 6px;
  background: var(--color-surface-subtle);
  border: 1px solid var(--color-border);
}

.mode-btn {
  padding: 6px 10px;
  border: none;
  border-radius: 4px;
  background: transparent;
  color: var(--color-on-surface-variant);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.mode-btn.active {
  background: var(--color-surface-card);
  color: var(--color-primary);
  box-shadow: 0 1px 2px rgb(15 23 42 / 0.06);
}

.text-area {
  width: 100%;
  padding: 8px 10px;
  border-radius: 6px;
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface);
  font-family: var(--font-mono);
  font-size: 12px;
  resize: vertical;
}

.row-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.sub-row {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr)) auto;
  gap: 6px;
  align-items: center;
}

.earnings-editor {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid var(--color-border);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.row-year {
  max-width: 88px;
}

.actions-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.parsed-status {
  font-size: 12px;
  font-weight: 500;
  color: var(--color-success);
}

.kpi-grid-4 {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.kpi-tile {
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.kpi-label {
  font-size: 12px;
  color: var(--color-on-surface-variant);
}

.kpi-value {
  font-size: 20px;
  font-weight: 600;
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
  padding: 8px 8px;
  border-bottom: 1px solid var(--color-border);
  text-align: left;
  white-space: nowrap;
}

.data-table th {
  background: var(--color-surface-subtle);
  font-size: 12px;
  font-weight: 500;
}

.num-col {
  text-align: right;
}

.warning-list {
  margin: 0;
  padding-left: 18px;
  font-size: 13px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.busy-note {
  margin: 0;
  color: var(--color-muted);
  font-size: 13px;
}

</style>
