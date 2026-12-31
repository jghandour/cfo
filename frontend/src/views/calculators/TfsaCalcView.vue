<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import PageHeader from '@/components/ui/PageHeader.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import RateInput from '@/components/ui/RateInput.vue';
import ProblemAlert from '@/components/ui/ProblemAlert.vue';
import AdvancedToggle from '@/components/ui/AdvancedToggle.vue';
import DataTable, { type DataTableColumn } from '@/components/ui/DataTable.vue';
import FormLineBadge from '@/components/ui/FormLineBadge.vue';
import { Count, Money, Year, optNum, parseOptionalInt } from '@/lib/format';
import { useCalculator } from '@/lib/useCalculator';
import type { components } from '@/api/schema';

type TfsaRequest = components['schemas']['TfsaCalculator.TfsaRequest'];
type TfsaResponse = components['schemas']['TfsaCalculator.TfsaResponse'];
type TfsaMonth = NonNullable<TfsaResponse['months']>[number];
type ContributionType = NonNullable<components['schemas']['TfsaCalculator.TfsaRequest.Contribution']['type']>;
type DistributionType = NonNullable<components['schemas']['TfsaCalculator.TfsaRequest.Distribution']['type']>;

interface ContributionRow {
  date: string;
  amount: number | null;
  type: ContributionType;
}

interface DistributionRow {
  date: string;
  amount: number | null;
  type: DistributionType;
}

const year = ref<number>(2026);
const birthDate = ref('1985-05-15');
const unusedRoom = ref<number | null>(10_000);
const distributionsLastYear = ref<number | null>(null);
const residentInCanada = ref<boolean>(true);
const contributions = ref<ContributionRow[]>([
  { date: '2026-01-15', amount: 7_000, type: 'REGULAR' },
]);
const distributions = ref<DistributionRow[]>([]);

// Tier 3 advanced statutory inputs
const dateOfDeath = ref<string>('');
const pricesBase = ref<number | null>(null);
const pricesRate = ref<number | null>(null);

watch(year, (nextYear) => {
  for (const row of contributions.value) {
    if (row.date.length >= 4) {
      row.date = `${nextYear}${row.date.slice(4)}`;
    }
  }
  for (const row of distributions.value) {
    if (row.date.length >= 4) {
      row.date = `${nextYear}${row.date.slice(4)}`;
    }
  }
});

const { years, result, problem, busy } = useCalculator<TfsaRequest, TfsaResponse>(
  '/api/v1/personal/registered/tfsa',
  () => {
    const pBase = parseOptionalInt(pricesBase.value);
    const pRate = optNum(pricesRate.value);
    return {
      year: year.value,
      birthDate: birthDate.value,
      unusedRoom: optNum(unusedRoom.value),
      distributionsLastYear: optNum(distributionsLastYear.value),
      residentInCanada: residentInCanada.value,
      dateOfDeath: dateOfDeath.value || undefined,
      prices: pBase !== undefined && pRate !== undefined ? { base: pBase, rate: pRate } : undefined,
      contributions: contributions.value
        .filter((c) => c.date && optNum(c.amount) !== undefined)
        .map((c) => ({ date: c.date, amount: optNum(c.amount) ?? 0, type: c.type })),
      distributions: distributions.value
        .filter((d) => d.date && optNum(d.amount) !== undefined)
        .map((d) => ({ date: d.date, amount: optNum(d.amount) ?? 0, type: d.type })),
    };
  },
  [
    year,
    birthDate,
    unusedRoom,
    distributionsLastYear,
    residentInCanada,
    contributions,
    distributions,
    dateOfDeath,
    pricesBase,
    pricesRate,
  ],
);

const months = computed(() => result.value?.months ?? []);
const warnings = computed(() => result.value?.warnings ?? []);

const monthColumns: DataTableColumn<TfsaMonth>[] = [
  {
    key: 'month',
    label: 'Month',
    tabular: true,
    value: (m) => m.month,
    format: (v) => Count.format(typeof v === 'number' ? v : undefined),
  },
  {
    key: 'highestExcess',
    label: 'Highest excess',
    align: 'right',
    value: (m) => m.highestExcess,
    format: (v) => Money.format(typeof v === 'number' ? v : undefined),
  },
  {
    key: 'tax',
    label: 'Tax',
    align: 'right',
    value: (m) => m.tax,
    format: (v) => Money.format(typeof v === 'number' ? v : undefined),
  },
];

function addContribution(): void {
  contributions.value.push({ date: `${year.value}-01-15`, amount: null, type: 'REGULAR' });
}

function removeContribution(idx: number): void {
  contributions.value.splice(idx, 1);
}

function addDistribution(): void {
  distributions.value.push({ date: `${year.value}-06-15`, amount: null, type: 'REGULAR' });
}

function removeDistribution(idx: number): void {
  distributions.value.splice(idx, 1);
}
</script>

<template>
  <div class="calc-view">
    <PageHeader title="TFSA" subtitle="Contribution room, restored withdrawals, and RC243 excess tax" guide="tfsa" />
    <ProblemAlert :problem="problem" />

    <div class="calc-layout">
      <div class="calc-inputs">
        <SectionCard title="TFSA inputs">
          <div class="fields-stack">
            <div class="grid-2">
              <label class="field">
                <span class="field-label">Tax year</span>
                <select v-model.number="year" class="text-input tabular-nums">
                  <option v-for="y in years" :key="y.year" :value="y.year">
                    {{ y.year }}{{ y.estimated ? ' (est.)' : '' }}
                  </option>
                  <option v-if="years.length === 0" :value="2026">2026</option>
                </select>
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Birth date</span>
                  <FormLineBadge operation="personal-registered-tfsa" path="birthDate" />
                </span>
                <input v-model="birthDate" type="date" class="text-input tabular-nums" />
              </label>
            </div>
            <label class="field">
              <span class="field-label">
                <span>Unused room at start of year</span>
                <FormLineBadge operation="personal-registered-tfsa" path="unusedRoom" />
              </span>
              <MoneyInput v-model="unusedRoom" placeholder="$0" />
            </label>
            <label class="field">
              <span class="field-label">
                <span>Withdrawals last year</span>
                <FormLineBadge operation="personal-registered-tfsa" path="distributionsLastYear" />
              </span>
              <MoneyInput v-model="distributionsLastYear" placeholder="$0" />
            </label>
            <label class="check-field">
              <input v-model="residentInCanada" type="checkbox" />
              <span>Resident in Canada during the year</span>
            </label>
          </div>

          <div class="sub-section">
            <div class="row-head">
              <span class="field-label">
                <span>Contributions</span>
                <FormLineBadge operation="personal-registered-tfsa" path="contributions[].amount" />
              </span>
              <button type="button" class="btn-inline" @click="addContribution">Add contribution</button>
            </div>
            <div v-for="(c, idx) in contributions" :key="`c-${idx}`" class="tx-row">
              <input v-model="c.date" type="date" aria-label="Contribution date" class="text-input tabular-nums" />
              <MoneyInput v-model="c.amount" placeholder="$0" aria-label="Contribution amount" />
              <select v-model="c.type" aria-label="Contribution type" class="text-input">
                <option value="REGULAR">Regular</option>
                <option value="QUALIFYING_TRANSFER">Qualifying transfer</option>
                <option value="EXEMPT">Exempt</option>
              </select>
              <button type="button" class="btn-inline" @click="removeContribution(idx)">Remove</button>
            </div>
          </div>

          <div class="sub-section">
            <div class="row-head">
              <span class="field-label">
                <span>Withdrawals</span>
                <FormLineBadge operation="personal-registered-tfsa" path="distributions[].amount" />
              </span>
              <button type="button" class="btn-inline" @click="addDistribution">Add withdrawal</button>
            </div>
            <div v-for="(d, idx) in distributions" :key="`d-${idx}`" class="tx-row">
              <input v-model="d.date" type="date" aria-label="Withdrawal date" class="text-input tabular-nums" />
              <MoneyInput v-model="d.amount" placeholder="$0" aria-label="Withdrawal amount" />
              <select v-model="d.type" aria-label="Withdrawal type" class="text-input">
                <option value="REGULAR">Regular</option>
                <option value="QUALIFYING_TRANSFER">Qualifying transfer</option>
                <option value="SPECIFIED">Specified</option>
              </select>
              <button type="button" class="btn-inline" @click="removeDistribution(idx)">Remove</button>
            </div>
          </div>

          <AdvancedToggle label="Advanced statutory inputs">
            <div class="fields-stack">
              <label class="field">
                <span class="field-label">
                  <span>Date of death</span>
                  <FormLineBadge operation="personal-registered-tfsa" path="dateOfDeath" />
                </span>
                <input v-model="dateOfDeath" type="date" class="text-input tabular-nums" />
              </label>
              <div class="grid-2">
                <label class="field">
                  <span class="field-label">Prices base year</span>
                  <input v-model.number="pricesBase" type="number" min="2009" max="2100" placeholder="Default" class="text-input tabular-nums" />
                </label>
                <label class="field">
                  <span class="field-label">Prices growth</span>
                  <RateInput v-model="pricesRate" placeholder="Default" />
                </label>
              </div>
            </div>
          </AdvancedToggle>
        </SectionCard>
      </div>

      <div id="results" class="calc-summary">
        <div class="kpi-grid-2">
          <div class="kpi-tile">
            <span class="kpi-label">Annual dollar limit</span>
            <span class="kpi-value tabular-nums">{{ Money.format(result?.dollarLimit) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Room at start of year</span>
            <span class="kpi-value tabular-nums">{{ Money.format(result?.roomAtStartOfYear) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Unused room remaining</span>
            <span class="kpi-value tabular-nums">{{ Money.format(result?.unusedRoom) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Excess contribution tax</span>
            <span class="kpi-value tabular-nums">{{ Money.format(result?.excessTax) }}</span>
          </div>
        </div>

        <SectionCard v-if="warnings.length > 0" title="Warnings">
          <ul class="warning-list">
            <li v-for="(w, i) in warnings" :key="`${w.code ?? 'warn'}-${i}`">{{ w.message ?? w.code }}</li>
          </ul>
        </SectionCard>

        <SectionCard v-if="result" title="TFSA summary" :subtitle="Year.format(result.year)">
          <table class="summary-table">
            <tbody>
              <tr>
                <td>TFSA dollar limit <FormLineBadge operation="personal-registered-tfsa" side="response" path="dollarLimit" /></td>
                <td class="num-col tabular-nums">{{ Money.format(result.dollarLimit) }}</td>
              </tr>
              <tr>
                <td>Room at start of year <FormLineBadge operation="personal-registered-tfsa" side="response" path="roomAtStartOfYear" /></td>
                <td class="num-col tabular-nums">{{ Money.format(result.roomAtStartOfYear) }}</td>
              </tr>
              <tr>
                <td>Total excess amount <FormLineBadge operation="personal-registered-tfsa" side="response" path="totalExcess" /></td>
                <td class="num-col tabular-nums">{{ Money.format(result.totalExcess) }}</td>
              </tr>
              <tr>
                <td>Excess contribution tax <FormLineBadge operation="personal-registered-tfsa" side="response" path="excessTax" /></td>
                <td class="num-col tabular-nums">{{ Money.format(result.excessTax) }}</td>
              </tr>
              <tr>
                <td>Unused room at year-end <FormLineBadge operation="personal-registered-tfsa" side="response" path="unusedRoom" /></td>
                <td class="num-col tabular-nums">{{ Money.format(result.unusedRoom) }}</td>
              </tr>
              <tr>
                <td>Withdrawals restored next year <FormLineBadge operation="personal-registered-tfsa" side="response" path="restoredNextYear" /></td>
                <td class="num-col tabular-nums">{{ Money.format(result.restoredNextYear) }}</td>
              </tr>
            </tbody>
          </table>
        </SectionCard>

        <SectionCard v-if="months.length > 0" title="Monthly excess amounts" subtitle="RC243 Schedule A">
          <DataTable
            :columns="monthColumns"
            :rows="months"
            :row-key="(m, idx) => m.month ?? idx"
            csv-name="tfsa-monthly-excess"
          />
        </SectionCard>

        <p v-if="busy && !result" class="busy-note">Calculating…</p>
      </div>
    </div>
  </div>
</template>

<style scoped>
.calc-layout {
  display: grid;
  grid-template-columns: minmax(340px, 44%) minmax(0, 56%);
  gap: var(--space-lg);
  align-items: start;
}

.calc-inputs,
.calc-summary {
  display: flex;
  flex-direction: column;
  gap: var(--space-md);
}

.fields-stack {
  display: flex;
  flex-direction: column;
  gap: 12px;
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

.tx-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr) minmax(0, 1fr) auto;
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

.check-field {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  cursor: pointer;
}

.kpi-grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.kpi-tile {
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.kpi-label {
  font-size: 12px;
  color: var(--color-on-surface-variant);
}

.kpi-value {
  font-size: 22px;
  font-weight: 600;
}

.summary-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.summary-table td {
  padding: 8px 6px;
  border-bottom: 1px solid var(--color-border);
  text-align: left;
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
