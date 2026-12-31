<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import PageHeader from '@/components/ui/PageHeader.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import ProblemAlert from '@/components/ui/ProblemAlert.vue';
import AdvancedToggle from '@/components/ui/AdvancedToggle.vue';
import DataTable, { type DataTableColumn } from '@/components/ui/DataTable.vue';
import FormLineBadge from '@/components/ui/FormLineBadge.vue';
import { Count, Money, Year, optNum, parseOptionalInt } from '@/lib/format';
import { useCalculator } from '@/lib/useCalculator';
import { provinceName } from '@/stores/sources';
import type { components } from '@/api/schema';

type FhsaRequest = components['schemas']['FhsaCalculator.FhsaRequest'];
type FhsaResponse = components['schemas']['FhsaCalculator.FhsaResponse'];
type FhsaExcessMonth = NonNullable<NonNullable<FhsaResponse['excessTax']>['months']>[number];
type ProvinceCode = NonNullable<FhsaRequest['province']>;
type WithdrawalType = NonNullable<components['schemas']['FhsaCalculator.FhsaRequest.Withdrawal']['type']>;

interface ContributionRow {
  date: string;
  amount: number | null;
}

interface TransferRow {
  date: string;
  amount: number | null;
  spousal: boolean;
}

interface WithdrawalRow {
  date: string;
  amount: number | null;
  type: WithdrawalType;
}

const year = ref<number>(2026);
const province = ref<ProvinceCode | ''>('');
const birthDate = ref('1995-03-10');
const firstOpenedYear = ref<number | null>(2025);
const deductionClaimed = ref<number | null>(null);
const contributions = ref<ContributionRow[]>([
  { date: '2026-02-01', amount: 8_000 },
]);
const transfersFromRrsp = ref<TransferRow[]>([]);
const withdrawals = ref<WithdrawalRow[]>([]);

// Tier 3 advanced statutory inputs
const firstQualifyingWithdrawalYear = ref<number | null>(null);
const dateOfDeath = ref<string>('');
const fhsaCarryforward = ref<number | null>(null);
const unusedContributions = ref<number | null>(null);
const participationRoomCarryforward = ref<number | null>(null);
const unusedReParticipationRoom = ref<number | null>(null);
const priorAnnualLimitCarryoverB = ref<number | null>(null);
const priorContributions = ref<number | null>(null);
const priorDesignatedTransfersOut = ref<number | null>(null);
const priorDesignatedWithdrawals = ref<number | null>(null);
const priorLifetimeUsed = ref<number | null>(null);
const priorPostQualifyingContributions = ref<number | null>(null);
const priorRrspTransferOffsetF = ref<number | null>(null);
const priorRrspTransfersIn = ref<number | null>(null);
const priorTotalAnnualLimits = ref<number | null>(null);
const priorTotalDeductions = ref<number | null>(null);
const priorYearCarryforward = ref<number | null>(null);
const priorYearEndExcess = ref<number | null>(null);

watch(year, (nextYear) => {
  for (const row of contributions.value) {
    if (row.date.length >= 4) {
      row.date = `${nextYear}${row.date.slice(4)}`;
    }
  }
  for (const row of transfersFromRrsp.value) {
    if (row.date.length >= 4) {
      row.date = `${nextYear}${row.date.slice(4)}`;
    }
  }
  for (const row of withdrawals.value) {
    if (row.date.length >= 4) {
      row.date = `${nextYear}${row.date.slice(4)}`;
    }
  }
});

const { years, defaultProvince, result, problem, busy } = useCalculator<FhsaRequest, FhsaResponse>(
  '/api/v1/personal/registered/fhsa',
  () => ({
    year: year.value,
    province: (province.value || undefined) as ProvinceCode | undefined,
    birthDate: birthDate.value,
    firstOpenedYear: parseOptionalInt(firstOpenedYear.value),
    firstQualifyingWithdrawalYear: parseOptionalInt(firstQualifyingWithdrawalYear.value),
    dateOfDeath: dateOfDeath.value || undefined,
    deductionClaimed: optNum(deductionClaimed.value),
    fhsaCarryforward: optNum(fhsaCarryforward.value),
    unusedContributions: optNum(unusedContributions.value),
    participationRoomCarryforward: optNum(participationRoomCarryforward.value),
    unusedReParticipationRoom: optNum(unusedReParticipationRoom.value),
    priorAnnualLimitCarryoverB: optNum(priorAnnualLimitCarryoverB.value),
    priorContributions: optNum(priorContributions.value),
    priorDesignatedTransfersOut: optNum(priorDesignatedTransfersOut.value),
    priorDesignatedWithdrawals: optNum(priorDesignatedWithdrawals.value),
    priorLifetimeUsed: optNum(priorLifetimeUsed.value),
    priorPostQualifyingContributions: optNum(priorPostQualifyingContributions.value),
    priorRrspTransferOffsetF: optNum(priorRrspTransferOffsetF.value),
    priorRrspTransfersIn: optNum(priorRrspTransfersIn.value),
    priorTotalAnnualLimits: optNum(priorTotalAnnualLimits.value),
    priorTotalDeductions: optNum(priorTotalDeductions.value),
    priorYearCarryforward: optNum(priorYearCarryforward.value),
    priorYearEndExcess: optNum(priorYearEndExcess.value),
    contributions: contributions.value
      .filter((c) => c.date && optNum(c.amount) !== undefined)
      .map((c) => ({ date: c.date, amount: optNum(c.amount) ?? 0 })),
    transfersFromRrsp: transfersFromRrsp.value
      .filter((t) => t.date && optNum(t.amount) !== undefined)
      .map((t) => ({ date: t.date, amount: optNum(t.amount) ?? 0, spousal: t.spousal })),
    withdrawals: withdrawals.value
      .filter((w) => w.date && optNum(w.amount) !== undefined)
      .map((w) => ({ date: w.date, amount: optNum(w.amount) ?? 0, type: w.type })),
  }),
  [
    year,
    province,
    birthDate,
    firstOpenedYear,
    firstQualifyingWithdrawalYear,
    dateOfDeath,
    deductionClaimed,
    contributions,
    transfersFromRrsp,
    withdrawals,
    fhsaCarryforward,
    unusedContributions,
    participationRoomCarryforward,
    unusedReParticipationRoom,
    priorAnnualLimitCarryoverB,
    priorContributions,
    priorDesignatedTransfersOut,
    priorDesignatedWithdrawals,
    priorLifetimeUsed,
    priorPostQualifyingContributions,
    priorRrspTransferOffsetF,
    priorRrspTransfersIn,
    priorTotalAnnualLimits,
    priorTotalDeductions,
    priorYearCarryforward,
    priorYearEndExcess,
  ],
);

watch(
  defaultProvince,
  (code) => {
    if (code && !province.value) {
      province.value = code as ProvinceCode;
    }
  },
  { flush: 'sync' },
);

const availableProvinces = computed<ProvinceCode[]>(() => {
  const entry = years.value.find((y) => y.year === year.value) ?? years.value[0];
  const listed = entry?.provinces?.map((p) => p.province as ProvinceCode).filter(Boolean);
  if (listed && listed.length > 0) {
    return listed;
  }
  return defaultProvince.value ? [defaultProvince.value as ProvinceCode] : [];
});

const s15 = computed(() => result.value?.schedule15 ?? null);
const t4 = computed(() => result.value?.t4Fhsa ?? null);
const excess = computed(() => result.value?.excessTax ?? null);
const excessMonths = computed(() => excess.value?.months ?? []);
const warnings = computed(() => result.value?.warnings ?? []);

const excessMonthColumns: DataTableColumn<FhsaExcessMonth>[] = [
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
  contributions.value.push({ date: `${year.value}-02-01`, amount: null });
}

function removeContribution(idx: number): void {
  contributions.value.splice(idx, 1);
}

function addTransfer(): void {
  transfersFromRrsp.value.push({ date: `${year.value}-03-01`, amount: null, spousal: false });
}

function removeTransfer(idx: number): void {
  transfersFromRrsp.value.splice(idx, 1);
}

function addWithdrawal(): void {
  withdrawals.value.push({ date: `${year.value}-06-01`, amount: null, type: 'QUALIFYING' });
}

function removeWithdrawal(idx: number): void {
  withdrawals.value.splice(idx, 1);
}
</script>

<template>
  <div class="calc-view">
    <PageHeader
      title="FHSA"
      subtitle="First Home Savings Account Schedule 15 limit, deduction, T4FHSA, and RC728 excess tax"
      guide="fhsa"
    />
    <ProblemAlert :problem="problem" />

    <div class="calc-layout">
      <div class="calc-inputs">
        <SectionCard title="FHSA inputs">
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
                  <span>Province</span>
                  <FormLineBadge operation="personal-registered-fhsa" path="province" />
                </span>
                <select v-model="province" class="text-input">
                  <option v-for="code in availableProvinces" :key="code" :value="code">
                    {{ provinceName(code) }} ({{ code }})
                  </option>
                  <option v-if="availableProvinces.length === 0" value="">Default</option>
                </select>
              </label>
            </div>
            <div class="grid-2">
              <label class="field">
                <span class="field-label">
                  <span>Birth date</span>
                  <FormLineBadge operation="personal-registered-fhsa" path="birthDate" />
                </span>
                <input v-model="birthDate" type="date" class="text-input tabular-nums" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Year first opened</span>
                  <FormLineBadge operation="personal-registered-fhsa" path="firstOpenedYear" />
                </span>
                <input v-model.number="firstOpenedYear" type="number" min="2023" max="2100" placeholder="Not opened" class="text-input tabular-nums" />
              </label>
            </div>
            <label class="field">
              <span class="field-label">
                <span>Deduction claimed</span>
                <FormLineBadge operation="personal-registered-fhsa" path="deductionClaimed" />
              </span>
              <MoneyInput v-model="deductionClaimed" placeholder="Full available deduction" />
            </label>
          </div>

          <div class="sub-section">
            <div class="row-head">
              <span class="field-label">
                <span>Contributions</span>
                <FormLineBadge operation="personal-registered-fhsa" path="contributions[].amount" />
              </span>
              <button type="button" class="btn-inline" @click="addContribution">Add contribution</button>
            </div>
            <div v-for="(c, idx) in contributions" :key="`c-${idx}`" class="tx-row-2">
              <input v-model="c.date" type="date" aria-label="Contribution date" class="text-input tabular-nums" />
              <MoneyInput v-model="c.amount" placeholder="$0" aria-label="Contribution amount" />
              <button type="button" class="btn-inline" @click="removeContribution(idx)">Remove</button>
            </div>
          </div>

          <div class="sub-section">
            <div class="row-head">
              <span class="field-label">
                <span>Transfers from RRSP</span>
                <FormLineBadge operation="personal-registered-fhsa" path="transfersFromRrsp[].amount" />
              </span>
              <button type="button" class="btn-inline" @click="addTransfer">Add transfer</button>
            </div>
            <div v-for="(tr, idx) in transfersFromRrsp" :key="`tr-${idx}`" class="tx-row-3">
              <input v-model="tr.date" type="date" aria-label="Transfer date" class="text-input tabular-nums" />
              <MoneyInput v-model="tr.amount" placeholder="$0" aria-label="Transfer amount" />
              <label class="check-field">
                <input v-model="tr.spousal" type="checkbox" />
                <span>Spousal</span>
              </label>
              <button type="button" class="btn-inline" @click="removeTransfer(idx)">Remove</button>
            </div>
          </div>

          <div class="sub-section">
            <div class="row-head">
              <span class="field-label">
                <span>Withdrawals &amp; transfers out</span>
                <FormLineBadge operation="personal-registered-fhsa" path="withdrawals[].amount" />
              </span>
              <button type="button" class="btn-inline" @click="addWithdrawal">Add withdrawal</button>
            </div>
            <div v-for="(w, idx) in withdrawals" :key="`w-${idx}`" class="tx-row-3">
              <input v-model="w.date" type="date" aria-label="Withdrawal date" class="text-input tabular-nums" />
              <MoneyInput v-model="w.amount" placeholder="$0" aria-label="Withdrawal amount" />
              <select v-model="w.type" aria-label="Withdrawal type" class="text-input">
                <option value="QUALIFYING">Qualifying</option>
                <option value="TAXABLE">Taxable</option>
                <option value="CESSATION">Cessation</option>
                <option value="DESIGNATED_WITHDRAWAL">Designated withdrawal</option>
                <option value="DESIGNATED_TRANSFER">Designated transfer</option>
                <option value="TRANSFER_TO_RRSP_OR_RRIF">Transfer to RRSP/RRIF</option>
              </select>
              <button type="button" class="btn-inline" @click="removeWithdrawal(idx)">Remove</button>
            </div>
          </div>

          <AdvancedToggle label="Advanced statutory inputs">
            <div class="grid-2">
              <label class="field">
                <span class="field-label">First qualifying withdrawal year</span>
                <input v-model.number="firstQualifyingWithdrawalYear" type="number" min="2023" max="2100" placeholder="None" class="text-input tabular-nums" />
              </label>
              <label class="field">
                <span class="field-label">Date of death</span>
                <input v-model="dateOfDeath" type="date" class="text-input tabular-nums" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>FHSA carryforward</span>
                  <FormLineBadge operation="personal-registered-fhsa" path="fhsaCarryforward" />
                </span>
                <MoneyInput v-model="fhsaCarryforward" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Unused contributions</span>
                  <FormLineBadge operation="personal-registered-fhsa" path="unusedContributions" />
                </span>
                <MoneyInput v-model="unusedContributions" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Participation room carryforward</span>
                  <FormLineBadge operation="personal-registered-fhsa" path="participationRoomCarryforward" />
                </span>
                <MoneyInput v-model="participationRoomCarryforward" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Unused re-participation room</span>
                  <FormLineBadge operation="personal-registered-fhsa" path="unusedReParticipationRoom" />
                </span>
                <MoneyInput v-model="unusedReParticipationRoom" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Prior variable B carryover</span>
                  <FormLineBadge operation="personal-registered-fhsa" path="priorAnnualLimitCarryoverB" />
                </span>
                <MoneyInput v-model="priorAnnualLimitCarryoverB" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Prior year carryforward</span>
                  <FormLineBadge operation="personal-registered-fhsa" path="priorYearCarryforward" />
                </span>
                <MoneyInput v-model="priorYearCarryforward" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Prior RRSP transfer offset F</span>
                  <FormLineBadge operation="personal-registered-fhsa" path="priorRrspTransferOffsetF" />
                </span>
                <MoneyInput v-model="priorRrspTransferOffsetF" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Prior RRSP transfers in</span>
                  <FormLineBadge operation="personal-registered-fhsa" path="priorRrspTransfersIn" />
                </span>
                <MoneyInput v-model="priorRrspTransfersIn" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Prior contributions</span>
                  <FormLineBadge operation="personal-registered-fhsa" path="priorContributions" />
                </span>
                <MoneyInput v-model="priorContributions" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Prior post-qualifying contrib.</span>
                  <FormLineBadge operation="personal-registered-fhsa" path="priorPostQualifyingContributions" />
                </span>
                <MoneyInput v-model="priorPostQualifyingContributions" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Prior designated withdrawals</span>
                  <FormLineBadge operation="personal-registered-fhsa" path="priorDesignatedWithdrawals" />
                </span>
                <MoneyInput v-model="priorDesignatedWithdrawals" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Prior designated transfers out</span>
                  <FormLineBadge operation="personal-registered-fhsa" path="priorDesignatedTransfersOut" />
                </span>
                <MoneyInput v-model="priorDesignatedTransfersOut" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Prior total annual limits</span>
                  <FormLineBadge operation="personal-registered-fhsa" path="priorTotalAnnualLimits" />
                </span>
                <MoneyInput v-model="priorTotalAnnualLimits" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Prior total deductions</span>
                  <FormLineBadge operation="personal-registered-fhsa" path="priorTotalDeductions" />
                </span>
                <MoneyInput v-model="priorTotalDeductions" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Prior lifetime used</span>
                  <FormLineBadge operation="personal-registered-fhsa" path="priorLifetimeUsed" />
                </span>
                <MoneyInput v-model="priorLifetimeUsed" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Prior year-end excess</span>
                  <FormLineBadge operation="personal-registered-fhsa" path="priorYearEndExcess" />
                </span>
                <MoneyInput v-model="priorYearEndExcess" placeholder="$0" />
              </label>
            </div>
          </AdvancedToggle>
        </SectionCard>
      </div>

      <div id="results" class="calc-summary">
        <div class="kpi-grid-2">
          <div class="kpi-tile">
            <span class="kpi-label">Annual FHSA limit</span>
            <span class="kpi-value tabular-nums">{{ Money.format(s15?.annualFhsaLimit) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">FHSA deduction claimed</span>
            <span class="kpi-value tabular-nums">{{ Money.format(s15?.deductionClaimed) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Participation period ends</span>
            <span class="kpi-value tabular-nums">{{ Year.format(result?.maximumParticipationPeriodEnd) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Excess tax</span>
            <span class="kpi-value tabular-nums">{{ Money.format(excess?.tax) }}</span>
          </div>
        </div>

        <div v-if="result?.withinMaximumParticipationPeriod !== undefined" class="status-pill" :class="result.withinMaximumParticipationPeriod ? 'status-ok-box' : 'status-no-box'">
          {{ result.withinMaximumParticipationPeriod ? 'Within maximum participation period' : 'Outside maximum participation period' }}
        </div>

        <SectionCard v-if="warnings.length > 0" title="Warnings">
          <ul class="warning-list">
            <li v-for="(w, i) in warnings" :key="`${w.code ?? 'warn'}-${i}`">{{ w.message ?? w.code }}</li>
          </ul>
        </SectionCard>

        <SectionCard v-if="s15" title="T1 Schedule 15" :subtitle="Year.format(result?.year)">
          <table class="summary-table">
            <tbody>
              <tr>
                <td>Part A <FormLineBadge operation="personal-registered-fhsa" side="response" path="schedule15.partA" /></td>
                <td class="num-col tabular-nums">{{ Money.format(s15.partA) }}</td>
              </tr>
              <tr>
                <td>Part B <FormLineBadge operation="personal-registered-fhsa" side="response" path="schedule15.partB" /></td>
                <td class="num-col tabular-nums">{{ Money.format(s15.partB) }}</td>
              </tr>
              <tr>
                <td>Annual FHSA limit <FormLineBadge operation="personal-registered-fhsa" side="response" path="schedule15.annualFhsaLimit" /></td>
                <td class="num-col tabular-nums">{{ Money.format(s15.annualFhsaLimit) }}</td>
              </tr>
              <tr>
                <td>Contributions <FormLineBadge operation="personal-registered-fhsa" side="response" path="schedule15.contributions" /></td>
                <td class="num-col tabular-nums">{{ Money.format(s15.contributions) }}</td>
              </tr>
              <tr>
                <td>Available contributions to deduct <FormLineBadge operation="personal-registered-fhsa" side="response" path="schedule15.availableContributions" /></td>
                <td class="num-col tabular-nums">{{ Money.format(s15.availableContributions) }}</td>
              </tr>
              <tr>
                <td>Maximum deduction <FormLineBadge operation="personal-registered-fhsa" side="response" path="schedule15.maxDeduction" /></td>
                <td class="num-col tabular-nums">{{ Money.format(s15.maxDeduction) }}</td>
              </tr>
              <tr class="total-row">
                <td>Deduction claimed <FormLineBadge operation="personal-registered-fhsa" side="response" path="schedule15.deductionClaimed" /></td>
                <td class="num-col tabular-nums">{{ Money.format(s15.deductionClaimed) }}</td>
              </tr>
              <tr>
                <td>Unused contributions carried forward <FormLineBadge operation="personal-registered-fhsa" side="response" path="schedule15.unusedContributionsCarriedForward" /></td>
                <td class="num-col tabular-nums">{{ Money.format(s15.unusedContributionsCarriedForward) }}</td>
              </tr>
              <tr>
                <td>Net RRSP-to-FHSA transfer <FormLineBadge operation="personal-registered-fhsa" side="response" path="schedule15.netRrspToFhsaTransferAmount" /></td>
                <td class="num-col tabular-nums">{{ Money.format(s15.netRrspToFhsaTransferAmount) }}</td>
              </tr>
              <tr>
                <td>Next annual limit carryover B</td>
                <td class="num-col tabular-nums">{{ Money.format(s15.nextAnnualLimitCarryoverB) }}</td>
              </tr>
              <tr>
                <td>Next FHSA carryforward</td>
                <td class="num-col tabular-nums">{{ Money.format(s15.nextFhsaCarryforward) }}</td>
              </tr>
            </tbody>
          </table>
        </SectionCard>

        <SectionCard v-if="t4" title="T4FHSA slip totals">
          <table class="summary-table">
            <tbody>
              <tr>
                <td>Contributions <FormLineBadge operation="personal-registered-fhsa" side="response" path="t4Fhsa.contributions" /></td>
                <td class="num-col tabular-nums">{{ Money.format(t4.contributions) }}</td>
              </tr>
              <tr>
                <td>Qualifying withdrawals <FormLineBadge operation="personal-registered-fhsa" side="response" path="t4Fhsa.qualifyingWithdrawals" /></td>
                <td class="num-col tabular-nums">{{ Money.format(t4.qualifyingWithdrawals) }}</td>
              </tr>
              <tr>
                <td>Taxable withdrawals <FormLineBadge operation="personal-registered-fhsa" side="response" path="t4Fhsa.taxableWithdrawals" /></td>
                <td class="num-col tabular-nums">{{ Money.format(t4.taxableWithdrawals) }}</td>
              </tr>
              <tr>
                <td>Cessation amounts <FormLineBadge operation="personal-registered-fhsa" side="response" path="t4Fhsa.cessationAmounts" /></td>
                <td class="num-col tabular-nums">{{ Money.format(t4.cessationAmounts) }}</td>
              </tr>
              <tr>
                <td>Income tax deducted <FormLineBadge operation="personal-registered-fhsa" side="response" path="t4Fhsa.incomeTaxDeducted" /></td>
                <td class="num-col tabular-nums">{{ Money.format(t4.incomeTaxDeducted) }}</td>
              </tr>
              <tr>
                <td>RRSP transfers in <FormLineBadge operation="personal-registered-fhsa" side="response" path="t4Fhsa.rrspTransfersIn" /></td>
                <td class="num-col tabular-nums">{{ Money.format(t4.rrspTransfersIn) }}</td>
              </tr>
              <tr>
                <td>Spousal RRSP transfers in <FormLineBadge operation="personal-registered-fhsa" side="response" path="t4Fhsa.spousalRrspTransfersIn" /></td>
                <td class="num-col tabular-nums">{{ Money.format(t4.spousalRrspTransfersIn) }}</td>
              </tr>
              <tr>
                <td>Designated transfers out <FormLineBadge operation="personal-registered-fhsa" side="response" path="t4Fhsa.designatedTransfersOut" /></td>
                <td class="num-col tabular-nums">{{ Money.format(t4.designatedTransfersOut) }}</td>
              </tr>
              <tr>
                <td>Designated withdrawals <FormLineBadge operation="personal-registered-fhsa" side="response" path="t4Fhsa.designatedWithdrawals" /></td>
                <td class="num-col tabular-nums">{{ Money.format(t4.designatedWithdrawals) }}</td>
              </tr>
              <tr>
                <td>Tax-free transfers to RRSP/RRIF <FormLineBadge operation="personal-registered-fhsa" side="response" path="taxFreeTransfersToRrspOrRrif" /></td>
                <td class="num-col tabular-nums">{{ Money.format(result?.taxFreeTransfersToRrspOrRrif) }}</td>
              </tr>
            </tbody>
          </table>
        </SectionCard>

        <SectionCard v-if="excess" title="RC728 excess tax">
          <table class="summary-table">
            <tbody>
              <tr>
                <td>Participation room <FormLineBadge operation="personal-registered-fhsa" side="response" path="excessTax.participationRoom" /></td>
                <td class="num-col tabular-nums">{{ Money.format(excess.participationRoom) }}</td>
              </tr>
              <tr>
                <td>Unused participation room</td>
                <td class="num-col tabular-nums">{{ Money.format(excess.unusedParticipationRoom) }}</td>
              </tr>
              <tr>
                <td>Year-end excess <FormLineBadge operation="personal-registered-fhsa" side="response" path="excessTax.yearEndExcess" /></td>
                <td class="num-col tabular-nums">{{ Money.format(excess.yearEndExcess) }}</td>
              </tr>
              <tr class="total-row">
                <td>Excess tax payable <FormLineBadge operation="personal-registered-fhsa" side="response" path="excessTax.tax" /></td>
                <td class="num-col tabular-nums">{{ Money.format(excess.tax) }}</td>
              </tr>
              <tr>
                <td>Next lifetime used</td>
                <td class="num-col tabular-nums">{{ Money.format(excess.nextLifetimeUsed) }}</td>
              </tr>
              <tr>
                <td>Next participation room carryforward</td>
                <td class="num-col tabular-nums">{{ Money.format(excess.nextParticipationRoomCarryforward) }}</td>
              </tr>
              <tr>
                <td>Next unused re-participation room</td>
                <td class="num-col tabular-nums">{{ Money.format(excess.nextUnusedReParticipationRoom) }}</td>
              </tr>
            </tbody>
          </table>

          <div v-if="excessMonths.length > 0" class="months-wrap">
            <DataTable
              :columns="excessMonthColumns"
              :rows="excessMonths"
              :row-key="(m, idx) => m.month ?? idx"
              csv-name="fhsa-monthly-excess"
            />
          </div>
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

.tx-row-2 {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr) auto;
  gap: 6px;
  align-items: center;
}

.tx-row-3 {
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
  gap: 6px;
  font-size: 12px;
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

.status-pill {
  padding: 8px 12px;
  border-radius: 6px;
  font-size: 13px;
  font-weight: 500;
}

.status-ok-box {
  background: var(--color-success-container);
  color: var(--color-on-success-container);
  border: 1px solid var(--color-success);
}

.status-no-box {
  background: var(--color-error-container);
  color: var(--color-on-error-container);
  border: 1px solid var(--color-error);
}

.months-wrap {
  margin-top: 12px;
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

.total-row td {
  font-weight: 600;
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
