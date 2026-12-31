<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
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
import { getJson } from '@/api/client';
import { Count, Factor, Money, Month, Rate, Year, optNum, parseOptionalInt } from '@/lib/format';
import { useCalculator } from '@/lib/useCalculator';
import { dollarBasis } from '@/stores/theme';
import type { components } from '@/api/schema';

type OasEstimateRequest = components['schemas']['OasEstimateRequest'];
type OasResponse = components['schemas']['OasCalculator.EachAgeResponse'];
type OasAgeEstimate = NonNullable<OasResponse['estimates']>[number];
type OasAgreement = components['schemas']['OasRules.Agreement'];
type AgreementPeriodRow = components['schemas']['AgreementPeriod'];
type PeriodAbroadRow = components['schemas']['PeriodAbroad'];
type Status1977 = NonNullable<OasEstimateRequest['statusOnJuly1977']>;

const birthDate = ref('1976-04-12');
const residencyYears = ref<number | null>(40);
const otherNetIncome = ref<number | null>(75_000);
const inflationRate = ref<number | null>(0.021);

// Social security agreements loaded from GET /api/v1/personal/benefit/oas/agreements
const agreements = ref<OasAgreement[]>([]);
const agreementPeriods = ref<AgreementPeriodRow[]>([]);

// Tier 3 advanced statutory inputs
const residencyMonths = ref<number | null>(null);
const residencyMonthsBefore1952 = ref<number | null>(null);
const residentInCanadaSince = ref<string>('');
const presenceBeforeResidenceMonths = ref<number | null>(null);
const statusOnJuly1977 = ref<Status1977 | ''>('');
const periodsAbroad = ref<PeriodAbroadRow[]>([]);
const pricesBase = ref<number | null>(null);
const pricesRate = ref<number | null>(null);

const agreementCountries = computed(() => {
  const seen = new Map<string, string>();
  for (const a of agreements.value) {
    if (a.country && !seen.has(a.country)) {
      seen.set(a.country, a.name ?? a.country);
    }
  }
  return Array.from(seen.entries()).map(([country, name]) => ({ country, name }));
});

onMounted(async () => {
  try {
    agreements.value = await getJson<OasAgreement[]>('/api/v1/personal/benefit/oas/agreements');
  } catch {
    agreements.value = [];
  }
});

const { result, problem, busy } = useCalculator<OasEstimateRequest, OasResponse>(
  '/api/v1/personal/benefit/oas/estimate',
  () => {
    const validAgreements = agreementPeriods.value
      .filter((p) => p.country && p.from && p.to)
      .map((p) => ({ country: p.country, from: p.from, to: p.to }));
    const validAbroad = periodsAbroad.value
      .filter((p) => p.from)
      .map((p) => ({
        type: p.type,
        country: p.country || undefined,
        from: p.from,
        to: p.to || undefined,
      }));
    const pBase = parseOptionalInt(pricesBase.value);
    const pRate = optNum(pricesRate.value);
    const parsedResidencyMonths = parseOptionalInt(residencyMonths.value);
    return {
      birthDate: birthDate.value,
      residencyYears: parsedResidencyMonths === undefined ? parseOptionalInt(residencyYears.value) : undefined,
      residencyMonths: parsedResidencyMonths,
      residencyMonthsBefore1952: parseOptionalInt(residencyMonthsBefore1952.value),
      residentInCanadaSince: residentInCanadaSince.value || undefined,
      presenceBeforeResidenceMonths: parseOptionalInt(presenceBeforeResidenceMonths.value),
      statusOnJuly1977: statusOnJuly1977.value || undefined,
      otherNetIncome: optNum(otherNetIncome.value),
      inflationRate: optNum(inflationRate.value) ?? 0.021,
      prices: pBase !== undefined && pRate !== undefined ? { base: pBase, rate: pRate } : undefined,
      agreementPeriods: validAgreements.length > 0 ? validAgreements : undefined,
      periodsAbroad: validAbroad.length > 0 ? validAbroad : undefined,
      starts: { _type: 'EACH_AGE' },
    };
  },
  [
    birthDate,
    residencyYears,
    residencyMonths,
    residencyMonthsBefore1952,
    residentInCanadaSince,
    presenceBeforeResidenceMonths,
    statusOnJuly1977,
    otherNetIncome,
    inflationRate,
    pricesBase,
    pricesRate,
    agreementPeriods,
    periodsAbroad,
  ],
);

const estimates = computed(() => result.value?.estimates ?? []);
const warnings = computed(() => result.value?.warnings ?? []);

const formatMoneyCell = (v: unknown): string => Money.format(typeof v === 'number' ? v : undefined);

function formatBreakEven(point: { age?: number; date?: string } | undefined): string {
  if (point?.age === undefined) return '—';
  return `${Factor.format(point.age, 1)} (${Month.format(point.date)})`;
}

const estimateColumns: DataTableColumn<OasAgeEstimate>[] = [
  {
    key: 'startAge',
    label: 'Start age',
    tabular: true,
    value: (e) => e.startAge,
    format: (v) => Count.format(typeof v === 'number' ? v : undefined),
  },
  {
    key: 'firstPayment',
    label: 'First payment',
    tabular: true,
    value: (e) => e.firstPayment,
    format: (v) => Month.format(typeof v === 'string' ? v : undefined),
  },
  {
    key: 'deferral',
    label: 'Deferral',
    align: 'right',
    value: (e) => e.deferralIncreaseRate,
    format: (v) => Rate.format(typeof v === 'number' ? v : undefined, 1),
  },
  {
    key: 'monthly',
    label: 'Monthly',
    align: 'right',
    value: (e) => e[dollarBasis.value]?.monthly,
    format: formatMoneyCell,
  },
  {
    key: 'monthlyFrom75',
    label: 'From 75',
    align: 'right',
    value: (e) => e[dollarBasis.value]?.monthlyFrom75,
    format: formatMoneyCell,
  },
  {
    key: 'annualGross',
    label: 'Annual gross',
    align: 'right',
    value: (e) => e[dollarBasis.value]?.annual?.gross,
    format: formatMoneyCell,
  },
  {
    key: 'annualRecovery',
    label: 'Recovery tax',
    align: 'right',
    value: (e) => e[dollarBasis.value]?.annual?.recovery,
    format: formatMoneyCell,
  },
  {
    key: 'annualNet',
    label: 'Annual net',
    align: 'right',
    value: (e) => e[dollarBasis.value]?.annual?.net,
    format: formatMoneyCell,
  },
  {
    key: 'breakEvenVs65',
    label: 'Break-even vs 65',
    align: 'right',
    value: (e) => e.breakEvenVs65?.[dollarBasis.value]?.age,
    format: (_, e) => formatBreakEven(e.breakEvenVs65?.[dollarBasis.value]),
  },
  {
    key: 'payable',
    label: 'Payable',
    value: (e) => (e.payable === true ? 'Yes' : e.payable === false ? 'No' : undefined),
  },
];

const breakEvenChartOption = computed<EChartsOption>(() => {
  const ages = estimates.value.map((e) => Count.format(e.startAge));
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
        name: 'Break-even vs 65',
        type: 'line',
        connectNulls: false,
        smooth: false,
        data: vs65,
        color: '#2563eb',
      },
    ],
  };
});

const annualOasChartOption = computed<EChartsOption>(() => {
  const ages = estimates.value.map((e) => Count.format(e.startAge));
  const gross = estimates.value.map((e) => e[dollarBasis.value]?.annual?.gross ?? null);
  const recovery = estimates.value.map((e) => e[dollarBasis.value]?.annual?.recovery ?? null);
  const net = estimates.value.map((e) => e[dollarBasis.value]?.annual?.net ?? null);
  return {
    tooltip: {
      trigger: 'axis',
      valueFormatter: (val) => (typeof val === 'number' ? Money.format(val) : '—'),
    },
    legend: { bottom: 0 },
    grid: { left: 72, right: 20, top: 20, bottom: 44 },
    xAxis: { type: 'category', name: 'Start age', nameLocation: 'middle', nameGap: 26, data: ages },
    yAxis: {
      type: 'value',
      axisLabel: { formatter: (val: number) => Money.format(val) },
    },
    series: [
      { name: 'Gross annual', type: 'bar', data: gross, color: '#2563eb' },
      { name: 'Recovery tax', type: 'bar', data: recovery, color: '#dc2626' },
      { name: 'Net annual', type: 'bar', data: net, color: '#15803d' },
    ],
  };
});

function addAgreementPeriod(): void {
  const fallbackCountry = agreementCountries.value[0]?.country ?? '';
  agreementPeriods.value.push({ country: fallbackCountry, from: '', to: '' });
}

function removeAgreementPeriod(idx: number): void {
  agreementPeriods.value.splice(idx, 1);
}

function addPeriodAbroad(): void {
  periodsAbroad.value.push({ type: 'ABSENT', country: '', from: '', to: '' });
}

function removePeriodAbroad(idx: number): void {
  periodsAbroad.value.splice(idx, 1);
}
</script>

<template>
  <div class="calc-view">
    <PageHeader
      title="OAS"
      subtitle="Compare Old Age Security deferral from age 65 to 70, recovery tax, and break-even age"
      guide="oas"
      dollars
    />

    <ProblemAlert :problem="problem" />

    <div class="calc-layout">
      <div class="calc-inputs">
        <SectionCard title="OAS inputs">
          <div class="fields-stack">
            <label class="field">
              <span class="field-label">
                <span>Birth date</span>
                <FormLineBadge operation="personal-benefit-oas-estimate" path="birthDate" />
              </span>
              <input v-model="birthDate" type="date" class="text-input tabular-nums" />
            </label>
            <div class="grid-2">
              <label class="field">
                <span class="field-label">
                  <span>Years in Canada (after 18)</span>
                  <FormLineBadge operation="personal-benefit-oas-estimate" path="residencyYears" />
                </span>
                <input v-model.number="residencyYears" type="number" min="0" max="40" class="text-input tabular-nums" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Inflation rate</span>
                  <FormLineBadge operation="personal-benefit-oas-estimate" path="inflationRate" />
                </span>
                <RateInput v-model="inflationRate" placeholder="2.1" />
              </label>
            </div>
            <label class="field">
              <span class="field-label">
                <span>Other net income (for recovery tax)</span>
                <FormLineBadge operation="personal-benefit-oas-estimate" path="otherNetIncome" />
              </span>
              <MoneyInput v-model="otherNetIncome" placeholder="$0" />
            </label>
          </div>

          <div class="sub-section">
            <div class="row-head">
              <span class="field-label">
                <span>Social security agreement periods</span>
                <FormLineBadge operation="personal-benefit-oas-estimate" path="agreementPeriods[].country" />
              </span>
              <button
                type="button"
                class="btn-inline"
                :disabled="agreementCountries.length === 0"
                @click="addAgreementPeriod"
              >
                Add period
              </button>
            </div>
            <p v-if="agreementCountries.length === 0" class="field-hint">
              No social security agreements loaded from the server.
            </p>
            <div v-for="(row, idx) in agreementPeriods" :key="`ag-${idx}`" class="agreement-row">
              <select v-model="row.country" aria-label="Agreement country" class="text-input">
                <option v-for="c in agreementCountries" :key="c.country" :value="c.country">
                  {{ c.name }} ({{ c.country }})
                </option>
              </select>
              <input v-model="row.from" type="date" aria-label="Agreement period from" class="text-input tabular-nums" />
              <input v-model="row.to" type="date" aria-label="Agreement period to" class="text-input tabular-nums" />
              <button type="button" class="btn-inline" @click="removeAgreementPeriod(idx)">Remove</button>
            </div>
          </div>

          <AdvancedToggle label="Advanced statutory inputs">
            <div class="advanced-sections">
              <div class="grid-2">
                <label class="field">
                  <span class="field-label">
                    <span>Residency months</span>
                    <FormLineBadge operation="personal-benefit-oas-estimate" path="residencyMonths" />
                  </span>
                  <input v-model.number="residencyMonths" type="number" min="0" max="600" placeholder="Use years" class="text-input tabular-nums" />
                </label>
                <label class="field">
                  <span class="field-label">Residency months before 1952</span>
                  <input v-model.number="residencyMonthsBefore1952" type="number" min="0" max="600" placeholder="0" class="text-input tabular-nums" />
                </label>
                <label class="field">
                  <span class="field-label">
                    <span>Resident in Canada since</span>
                    <FormLineBadge operation="personal-benefit-oas-estimate" path="residentInCanadaSince" />
                  </span>
                  <input v-model="residentInCanadaSince" type="date" class="text-input tabular-nums" />
                </label>
                <label class="field">
                  <span class="field-label">
                    <span>Presence before residence (months)</span>
                    <FormLineBadge operation="personal-benefit-oas-estimate" path="presenceBeforeResidenceMonths" />
                  </span>
                  <input v-model.number="presenceBeforeResidenceMonths" type="number" min="0" max="600" placeholder="0" class="text-input tabular-nums" />
                </label>
              </div>

              <label class="field">
                <span class="field-label">
                  <span>Status on July 1, 1977</span>
                  <FormLineBadge operation="personal-benefit-oas-estimate" path="statusOnJuly1977" />
                </span>
                <select v-model="statusOnJuly1977" class="text-input">
                  <option value="">None / not applicable</option>
                  <option value="PENSIONER">Pensioner</option>
                  <option value="RESIDENT">Resident in Canada</option>
                  <option value="RESIDED_AFTER_18">Resided after age 18</option>
                  <option value="IMMIGRATION_VISA">Held immigration visa</option>
                </select>
              </label>

              <div class="grid-2">
                <label class="field">
                  <span class="field-label">Prices base year</span>
                  <input v-model.number="pricesBase" type="number" min="1966" max="2100" placeholder="Default" class="text-input tabular-nums" />
                </label>
                <label class="field">
                  <span class="field-label">Prices growth</span>
                  <RateInput v-model="pricesRate" placeholder="Inflation" />
                </label>
              </div>

              <div class="adv-group">
                <div class="row-head">
                  <h3 class="adv-heading">Periods abroad</h3>
                  <button type="button" class="btn-inline" @click="addPeriodAbroad">Add period</button>
                </div>
                <div v-for="(row, idx) in periodsAbroad" :key="`ab-${idx}`" class="abroad-row">
                  <select v-model="row.type" aria-label="Period abroad type" class="text-input">
                    <option value="ABSENT">Absent</option>
                    <option value="CEASED_TO_RESIDE">Ceased to reside</option>
                  </select>
                  <input v-model="row.country" type="text" placeholder="Country code" aria-label="Country code" class="text-input" />
                  <input v-model="row.from" type="date" aria-label="From date" class="text-input tabular-nums" />
                  <input v-model="row.to" type="date" aria-label="To date" class="text-input tabular-nums" />
                  <button type="button" class="btn-inline" @click="removePeriodAbroad(idx)">Remove</button>
                </div>
              </div>
            </div>
          </AdvancedToggle>
        </SectionCard>
      </div>

      <div id="results" class="calc-summary">
        <div v-if="result" class="kpi-grid-4">
          <div class="kpi-tile">
            <span class="kpi-label">Reference year</span>
            <span class="kpi-value tabular-nums">{{ Year.format(result.asOfYear) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Recovery threshold</span>
            <span class="kpi-value tabular-nums">{{ Money.format(result.recoveryThreshold) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Increase at age</span>
            <span class="kpi-value tabular-nums">{{ Count.format(result.increaseAge) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Break-even until</span>
            <span class="kpi-value tabular-nums">{{ Count.format(result.breakEvenUntilAge) }}</span>
          </div>
        </div>

        <SectionCard v-if="warnings.length > 0" title="Warnings">
          <ul class="warning-list">
            <li v-for="(w, i) in warnings" :key="`${w.code ?? 'warn'}-${i}`">{{ w.message ?? w.code }}</li>
          </ul>
        </SectionCard>

        <SectionCard
          v-if="estimates.length > 0"
          title="Break-even age vs age 65"
          :subtitle="`Break-even ages returned by the API (${dollarBasis === 'nominal' ? 'nominal' : 'real'} dollars)`"
        >
          <EChart :option="breakEvenChartOption" height="250px" />
        </SectionCard>

        <SectionCard
          v-if="estimates.length > 0"
          title="Annual OAS and recovery tax"
          :subtitle="`${dollarBasis === 'nominal' ? 'Nominal' : 'Real'} annual gross, recovery tax, and net amounts`"
        >
          <EChart :option="annualOasChartOption" height="240px" />
        </SectionCard>

        <SectionCard v-if="estimates.length > 0" title="Start age comparison" subtitle="Monthly, from age 75, annual net/recovery, and break-even vs 65">
          <DataTable
            :columns="estimateColumns"
            :rows="estimates"
            :row-key="(e, idx) => e.startAge ?? idx"
            :csv-name="`oas-start-ages-${dollarBasis}`"
          >
            <template #cell-payable="{ row }">
              <span v-if="row.payable === true" class="status-ok">Yes</span>
              <span v-else-if="row.payable === false" class="status-no">No</span>
              <span v-else>—</span>
            </template>
          </DataTable>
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

.sub-section {
  margin-top: 14px;
  padding-top: 14px;
  border-top: 1px solid var(--color-border);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.row-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.agreement-row {
  display: grid;
  grid-template-columns: minmax(110px, 1.2fr) minmax(0, 1fr) minmax(0, 1fr) auto;
  gap: 6px;
  align-items: center;
}

.abroad-row {
  display: grid;
  grid-template-columns: minmax(110px, 1fr) 80px minmax(0, 1fr) minmax(0, 1fr) auto;
  gap: 6px;
  align-items: center;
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
  margin: 0;
  font-size: 12px;
  color: var(--color-muted);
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

.status-ok {
  color: var(--color-success);
  font-weight: 500;
}

.status-no {
  color: var(--color-error);
  font-weight: 500;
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
