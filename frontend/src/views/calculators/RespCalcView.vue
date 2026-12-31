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
import { provinceName } from '@/stores/sources';
import type { components } from '@/api/schema';

type RespRequest = components['schemas']['RespCalculator.RespRequest'];
type RespResponse = components['schemas']['RespCalculator.RespResponse'];
type RespOverMonth = NonNullable<NonNullable<RespResponse['overContributionTax']>['months']>[number];
type ProvinceCode = NonNullable<RespRequest['province']>;
type WithdrawalType = NonNullable<components['schemas']['RespCalculator.RespRequest.Withdrawal']['type']>;
type ProgramType = NonNullable<components['schemas']['RespCalculator.RespRequest.Withdrawal']['program']>;

interface ContributionRow {
  date: string;
  amount: number | null;
}

interface WithdrawalRow {
  date: string;
  amount: number | null;
  type: WithdrawalType;
  program: ProgramType | '';
  enrolledThirteenConsecutiveWeeks: boolean;
  propertyFairMarketValue: number | null;
}

const year = ref<number>(2026);
const province = ref<ProvinceCode | ''>('');
const birthDate = ref('2018-06-01');
const adjustedFamilyIncome = ref<number | null>(110_000);
const residentInCanada = ref<boolean>(true);
const siblingsOnly = ref<boolean>(true);
const contributions = ref<ContributionRow[]>([
  { date: '2026-03-01', amount: 2_500 },
]);
const withdrawals = ref<WithdrawalRow[]>([]);

// Tier 3 advanced statutory inputs
const planOpenedYear = ref<number | null>(null);
const benefitYearAdjustedFamilyIncome = ref<number | null>(null);
const qualifiedDependants = ref<number | null>(null);
const clbDesignatedPlan = ref<boolean>(true);
const includeClbAdminFee = ref<boolean>(false);
const specifiedPlan = ref<boolean>(false);
const priorLifetimeContributions = ref<number | null>(null);
const priorLifetimeCesg = ref<number | null>(null);
const priorLifetimeClb = ref<number | null>(null);
const priorLifetimeProvincialGrants = ref<number | null>(null);
const priorUnusedCesgRoom = ref<number | null>(null);
const priorYearEndExcess = ref<number | null>(null);
const contributionsBeforeYearOf16NotWithdrawn = ref<number | null>(null);
const yearsWithMin100BeforeAge16 = ref<number | null>(null);
const assistedContributionsWithdrawnInTwoPrecedingYears = ref<boolean>(false);
const otherAssistedContributionsWithdrawalDate = ref<string>('');
const beneficiaryEligibleForEap = ref<boolean>(false);
const grantAccountBalance = ref<number | null>(null);
const clbAccountBalance = ref<number | null>(null);
const provincialGrantBalance = ref<number | null>(null);
const accumulatedIncomeBalance = ref<number | null>(null);
const assistedContributionsBalance = ref<number | null>(null);
const priorEapCesg = ref<number | null>(null);
const approvedEapLimit = ref<number | null>(null);
const eligibleForAipRrspRollover = ref<boolean>(false);
const aipRrspRolloverDeducted = ref<number | null>(null);
const priorAipRrspReductionsUsed = ref<number | null>(null);
const pricesBase = ref<number | null>(null);
const pricesRate = ref<number | null>(null);

watch(year, (nextYear) => {
  for (const row of contributions.value) {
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

const { years, defaultProvince, result, problem, busy } = useCalculator<RespRequest, RespResponse>(
  '/api/v1/personal/registered/resp',
  () => {
    const pBase = parseOptionalInt(pricesBase.value);
    const pRate = optNum(pricesRate.value);
    return {
      year: year.value,
      province: (province.value || undefined) as ProvinceCode | undefined,
      birthDate: birthDate.value,
      adjustedFamilyIncome: optNum(adjustedFamilyIncome.value),
      benefitYearAdjustedFamilyIncome: optNum(benefitYearAdjustedFamilyIncome.value),
      qualifiedDependants: parseOptionalInt(qualifiedDependants.value),
      residentInCanada: residentInCanada.value,
      siblingsOnly: siblingsOnly.value,
      planOpenedYear: parseOptionalInt(planOpenedYear.value),
      clbDesignatedPlan: clbDesignatedPlan.value,
      includeClbAdminFee: includeClbAdminFee.value ? true : undefined,
      specifiedPlan: specifiedPlan.value ? true : undefined,
      priorLifetimeContributions: optNum(priorLifetimeContributions.value),
      priorLifetimeCesg: optNum(priorLifetimeCesg.value),
      priorLifetimeClb: optNum(priorLifetimeClb.value),
      priorLifetimeProvincialGrants: optNum(priorLifetimeProvincialGrants.value),
      priorUnusedCesgRoom: optNum(priorUnusedCesgRoom.value),
      priorYearEndExcess: optNum(priorYearEndExcess.value),
      contributionsBeforeYearOf16NotWithdrawn: optNum(contributionsBeforeYearOf16NotWithdrawn.value),
      yearsWithMin100BeforeAge16: parseOptionalInt(yearsWithMin100BeforeAge16.value),
      assistedContributionsWithdrawnInTwoPrecedingYears: assistedContributionsWithdrawnInTwoPrecedingYears.value ? true : undefined,
      otherAssistedContributionsWithdrawalDate: otherAssistedContributionsWithdrawalDate.value || undefined,
      beneficiaryEligibleForEap: beneficiaryEligibleForEap.value ? true : undefined,
      grantAccountBalance: optNum(grantAccountBalance.value),
      clbAccountBalance: optNum(clbAccountBalance.value),
      provincialGrantBalance: optNum(provincialGrantBalance.value),
      accumulatedIncomeBalance: optNum(accumulatedIncomeBalance.value),
      assistedContributionsBalance: optNum(assistedContributionsBalance.value),
      priorEapCesg: optNum(priorEapCesg.value),
      approvedEapLimit: optNum(approvedEapLimit.value),
      eligibleForAipRrspRollover: eligibleForAipRrspRollover.value ? true : undefined,
      aipRrspRolloverDeducted: optNum(aipRrspRolloverDeducted.value),
      priorAipRrspReductionsUsed: optNum(priorAipRrspReductionsUsed.value),
      prices: pBase !== undefined && pRate !== undefined ? { base: pBase, rate: pRate } : undefined,
      contributions: contributions.value
        .filter((c) => c.date && optNum(c.amount) !== undefined)
        .map((c) => ({ date: c.date, amount: optNum(c.amount) ?? 0 })),
      withdrawals: withdrawals.value
        .filter((w) => w.date && optNum(w.amount) !== undefined)
        .map((w) => ({
          date: w.date,
          amount: optNum(w.amount) ?? 0,
          type: w.type,
          program: w.program || undefined,
          enrolledThirteenConsecutiveWeeks: w.enrolledThirteenConsecutiveWeeks ? true : undefined,
          propertyFairMarketValue: optNum(w.propertyFairMarketValue),
        })),
    };
  },
  [
    year,
    province,
    birthDate,
    adjustedFamilyIncome,
    benefitYearAdjustedFamilyIncome,
    qualifiedDependants,
    residentInCanada,
    siblingsOnly,
    contributions,
    withdrawals,
    planOpenedYear,
    clbDesignatedPlan,
    includeClbAdminFee,
    specifiedPlan,
    priorLifetimeContributions,
    priorLifetimeCesg,
    priorLifetimeClb,
    priorLifetimeProvincialGrants,
    priorUnusedCesgRoom,
    priorYearEndExcess,
    contributionsBeforeYearOf16NotWithdrawn,
    yearsWithMin100BeforeAge16,
    assistedContributionsWithdrawnInTwoPrecedingYears,
    otherAssistedContributionsWithdrawalDate,
    beneficiaryEligibleForEap,
    grantAccountBalance,
    clbAccountBalance,
    provincialGrantBalance,
    accumulatedIncomeBalance,
    assistedContributionsBalance,
    priorEapCesg,
    approvedEapLimit,
    eligibleForAipRrspRollover,
    aipRrspRolloverDeducted,
    priorAipRrspReductionsUsed,
    pricesBase,
    pricesRate,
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

const grants = computed(() => result.value?.grants ?? null);
const limits = computed(() => result.value?.planLimits ?? null);
const eap = computed(() => result.value?.eapApportionment ?? null);
const aip = computed(() => result.value?.aipTax ?? null);
const over = computed(() => result.value?.overContributionTax ?? null);
const overMonths = computed(() => over.value?.months ?? []);
const warnings = computed(() => result.value?.warnings ?? []);

const overMonthColumns: DataTableColumn<RespOverMonth>[] = [
  {
    key: 'month',
    label: 'Month',
    tabular: true,
    value: (m) => m.month,
    format: (v) => Count.format(typeof v === 'number' ? v : undefined),
  },
  {
    key: 'monthEndExcess',
    label: 'Month-end excess',
    align: 'right',
    value: (m) => m.monthEndExcess,
    format: (v) => Money.format(typeof v === 'number' ? v : undefined),
  },
];

function addContribution(): void {
  contributions.value.push({ date: `${year.value}-03-01`, amount: null });
}

function removeContribution(idx: number): void {
  contributions.value.splice(idx, 1);
}

function addWithdrawal(): void {
  withdrawals.value.push({
    date: `${year.value}-09-01`,
    amount: null,
    type: 'EAP',
    program: 'QUALIFYING',
    enrolledThirteenConsecutiveWeeks: false,
    propertyFairMarketValue: null,
  });
}

function removeWithdrawal(idx: number): void {
  withdrawals.value.splice(idx, 1);
}
</script>

<template>
  <div class="calc-view">
    <PageHeader
      title="RESP"
      subtitle="CESG and CLB grants, EAP apportionment, T1E-OVP excess tax, and T1172 AIP tax"
      guide="resp"
    />
    <ProblemAlert :problem="problem" />

    <div class="calc-layout">
      <div class="calc-inputs">
        <SectionCard title="RESP inputs">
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
                  <FormLineBadge operation="personal-registered-resp" path="province" />
                </span>
                <select v-model="province" class="text-input">
                  <option v-for="code in availableProvinces" :key="code" :value="code">
                    {{ provinceName(code) }} ({{ code }})
                  </option>
                  <option v-if="availableProvinces.length === 0" value="">Default</option>
                </select>
              </label>
            </div>
            <label class="field">
              <span class="field-label">
                <span>Beneficiary birth date</span>
                <FormLineBadge operation="personal-registered-resp" path="birthDate" />
              </span>
              <input v-model="birthDate" type="date" class="text-input tabular-nums" />
            </label>
            <label class="field">
              <span class="field-label">
                <span>Adjusted family income</span>
                <FormLineBadge operation="personal-registered-resp" path="adjustedFamilyIncome" />
              </span>
              <MoneyInput v-model="adjustedFamilyIncome" placeholder="$0" />
            </label>
            <div class="checks-inline">
              <label class="check-field">
                <input v-model="residentInCanada" type="checkbox" />
                <span>Resident in Canada</span>
              </label>
              <label class="check-field">
                <input v-model="siblingsOnly" type="checkbox" />
                <span>Single beneficiary or siblings only</span>
              </label>
            </div>
          </div>

          <div class="sub-section">
            <div class="row-head">
              <span class="field-label">
                <span>Contributions</span>
                <FormLineBadge operation="personal-registered-resp" path="contributions[].amount" />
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
                <span>Withdrawals</span>
                <FormLineBadge operation="personal-registered-resp" path="withdrawals[].amount" />
              </span>
              <button type="button" class="btn-inline" @click="addWithdrawal">Add withdrawal</button>
            </div>
            <div v-for="(w, idx) in withdrawals" :key="`w-${idx}`" class="withdrawal-card">
              <div class="tx-row-3">
                <input v-model="w.date" type="date" aria-label="Withdrawal date" class="text-input tabular-nums" />
                <MoneyInput v-model="w.amount" placeholder="$0" aria-label="Withdrawal amount" />
                <select v-model="w.type" aria-label="Withdrawal type" class="text-input">
                  <option value="EAP">EAP</option>
                  <option value="PSE">PSE refund</option>
                  <option value="NON_EDUCATIONAL_REFUND">Non-educational refund</option>
                  <option value="EXCESS_WITHDRAWAL">Excess withdrawal</option>
                  <option value="AIP">AIP</option>
                </select>
                <button type="button" class="btn-inline" @click="removeWithdrawal(idx)">Remove</button>
              </div>
              <div v-if="w.type === 'EAP'" class="grid-2">
                <select v-model="w.program" aria-label="Educational program" class="text-input">
                  <option value="QUALIFYING">Full-time (qualifying)</option>
                  <option value="SPECIFIED">Part-time (specified)</option>
                </select>
                <label class="check-field">
                  <input v-model="w.enrolledThirteenConsecutiveWeeks" type="checkbox" />
                  <span>Enrolled 13 consecutive weeks</span>
                </label>
              </div>
              <label v-if="w.type === 'AIP'" class="field">
                <span class="field-label">Plan property FMV before AIP</span>
                <MoneyInput v-model="w.propertyFairMarketValue" placeholder="Optional" />
              </label>
            </div>
          </div>

          <AdvancedToggle label="Advanced statutory inputs">
            <div class="advanced-sections">
              <div class="grid-2">
                <label class="field">
                  <span class="field-label">Plan opened year</span>
                  <input v-model.number="planOpenedYear" type="number" min="1998" max="2100" placeholder="Optional" class="text-input tabular-nums" />
                </label>
                <label class="field">
                  <span class="field-label">Qualified dependants</span>
                  <input v-model.number="qualifiedDependants" type="number" min="0" max="20" placeholder="Default" class="text-input tabular-nums" />
                </label>
                <label class="field">
                  <span class="field-label">July benefit-year family income</span>
                  <MoneyInput v-model="benefitYearAdjustedFamilyIncome" placeholder="Same as Jan" />
                </label>
                <label class="field">
                  <span class="field-label">Prior unused CESG room</span>
                  <MoneyInput v-model="priorUnusedCesgRoom" placeholder="$0" />
                </label>
                <label class="field">
                  <span class="field-label">Prior lifetime contributions</span>
                  <MoneyInput v-model="priorLifetimeContributions" placeholder="$0" />
                </label>
                <label class="field">
                  <span class="field-label">Prior lifetime CESG</span>
                  <MoneyInput v-model="priorLifetimeCesg" placeholder="$0" />
                </label>
                <label class="field">
                  <span class="field-label">Prior lifetime CLB</span>
                  <MoneyInput v-model="priorLifetimeClb" placeholder="$0" />
                </label>
                <label class="field">
                  <span class="field-label">Prior provincial grants</span>
                  <MoneyInput v-model="priorLifetimeProvincialGrants" placeholder="$0" />
                </label>
                <label class="field">
                  <span class="field-label">Prior year-end excess</span>
                  <MoneyInput v-model="priorYearEndExcess" placeholder="$0" />
                </label>
                <label class="field">
                  <span class="field-label">Contrib. before year of 16</span>
                  <MoneyInput v-model="contributionsBeforeYearOf16NotWithdrawn" placeholder="Age 16/17 rule" />
                </label>
                <label class="field">
                  <span class="field-label">Years with $100+ before 16</span>
                  <input v-model.number="yearsWithMin100BeforeAge16" type="number" min="0" max="16" placeholder="0" class="text-input tabular-nums" />
                </label>
                <label class="field">
                  <span class="field-label">Other assisted withdrawal date</span>
                  <input v-model="otherAssistedContributionsWithdrawalDate" type="date" class="text-input tabular-nums" />
                </label>
              </div>

              <div class="adv-group">
                <h3 class="adv-heading">Opening balances &amp; EAP / AIP</h3>
                <div class="grid-2">
                  <label class="field">
                    <span class="field-label">Grant account balance</span>
                    <MoneyInput v-model="grantAccountBalance" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">CLB account balance</span>
                    <MoneyInput v-model="clbAccountBalance" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">Provincial grant balance</span>
                    <MoneyInput v-model="provincialGrantBalance" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">Accumulated income balance</span>
                    <MoneyInput v-model="accumulatedIncomeBalance" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">Assisted contributions balance</span>
                    <MoneyInput v-model="assistedContributionsBalance" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">Prior EAP CESG</span>
                    <MoneyInput v-model="priorEapCesg" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">Approved EAP limit</span>
                    <MoneyInput v-model="approvedEapLimit" placeholder="Default" />
                  </label>
                  <label class="field">
                    <span class="field-label">
                      <span>AIP RRSP rollover deducted</span>
                      <FormLineBadge operation="personal-registered-resp" path="aipRrspRolloverDeducted" />
                    </span>
                    <MoneyInput v-model="aipRrspRolloverDeducted" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">
                      <span>Prior AIP RRSP reductions</span>
                      <FormLineBadge operation="personal-registered-resp" path="priorAipRrspReductionsUsed" />
                    </span>
                    <MoneyInput v-model="priorAipRrspReductionsUsed" placeholder="$0" />
                  </label>
                </div>
              </div>

              <div class="grid-2">
                <label class="field">
                  <span class="field-label">Prices base year</span>
                  <input v-model.number="pricesBase" type="number" min="1998" max="2100" placeholder="Default" class="text-input tabular-nums" />
                </label>
                <label class="field">
                  <span class="field-label">Prices growth</span>
                  <RateInput v-model="pricesRate" placeholder="Default" />
                </label>
              </div>

              <div class="checks-stack">
                <label class="check-field">
                  <input v-model="clbDesignatedPlan" type="checkbox" />
                  <span>CLB designated plan (ESDC SDE 0093)</span>
                </label>
                <label class="check-field">
                  <input v-model="includeClbAdminFee" type="checkbox" />
                  <span>Include first-year CLB admin fee</span>
                </label>
                <label class="check-field">
                  <input v-model="specifiedPlan" type="checkbox" />
                  <span>Specified plan (DTC-eligible beneficiary)</span>
                </label>
                <label class="check-field">
                  <input v-model="assistedContributionsWithdrawnInTwoPrecedingYears" type="checkbox" />
                  <span>Assisted contributions withdrawn in last 2 years</span>
                </label>
                <label class="check-field">
                  <input v-model="beneficiaryEligibleForEap" type="checkbox" />
                  <span>Beneficiary eligible for EAP</span>
                </label>
                <label class="check-field">
                  <input v-model="eligibleForAipRrspRollover" type="checkbox" />
                  <span>Eligible for AIP RRSP rollover (T1172 Part A)</span>
                </label>
              </div>
            </div>
          </AdvancedToggle>
        </SectionCard>
      </div>

      <div id="results" class="calc-summary">
        <div class="kpi-grid-2">
          <div class="kpi-tile">
            <span class="kpi-label">Basic CESG</span>
            <span class="kpi-value tabular-nums">{{ Money.format(grants?.basicCesg) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Additional CESG</span>
            <span class="kpi-value tabular-nums">{{ Money.format(grants?.additionalCesg) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Canada Learning Bond (CLB)</span>
            <span class="kpi-value tabular-nums">{{ Money.format(grants?.clb) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Over-contribution tax</span>
            <span class="kpi-value tabular-nums">{{ Money.format(over?.tax) }}</span>
          </div>
        </div>

        <SectionCard v-if="warnings.length > 0" title="Warnings">
          <ul class="warning-list">
            <li v-for="(w, i) in warnings" :key="`${w.code ?? 'warn'}-${i}`">{{ w.message ?? w.code }}</li>
          </ul>
        </SectionCard>

        <SectionCard v-if="grants" title="Grants & CESG room" :subtitle="Year.format(result?.year)">
          <table class="summary-table">
            <tbody>
              <tr>
                <td>Basic CESG <FormLineBadge operation="personal-registered-resp" side="response" path="grants.basicCesg" /></td>
                <td class="num-col tabular-nums">{{ Money.format(grants.basicCesg) }}</td>
              </tr>
              <tr>
                <td>Additional CESG <FormLineBadge operation="personal-registered-resp" side="response" path="grants.additionalCesg" /></td>
                <td class="num-col tabular-nums">{{ Money.format(grants.additionalCesg) }}</td>
              </tr>
              <tr>
                <td>Total CESG <FormLineBadge operation="personal-registered-resp" side="response" path="grants.totalCesg" /></td>
                <td class="num-col tabular-nums">{{ Money.format(grants.totalCesg) }}</td>
              </tr>
              <tr>
                <td>Canada Learning Bond <FormLineBadge operation="personal-registered-resp" side="response" path="grants.clb" /></td>
                <td class="num-col tabular-nums">{{ Money.format(grants.clb) }}</td>
              </tr>
              <tr>
                <td>CLB admin fee <FormLineBadge operation="personal-registered-resp" side="response" path="grants.clbAdminFee" /></td>
                <td class="num-col tabular-nums">{{ Money.format(grants.clbAdminFee) }}</td>
              </tr>
              <tr>
                <td>Provincial grant</td>
                <td class="num-col tabular-nums">{{ Money.format(grants.provincialGrant) }}</td>
              </tr>
              <tr class="total-row">
                <td>Total grants</td>
                <td class="num-col tabular-nums">{{ Money.format(grants.totalGrants) }}</td>
              </tr>
              <tr>
                <td>Assisted contributions <FormLineBadge operation="personal-registered-resp" side="response" path="grants.assistedContributions" /></td>
                <td class="num-col tabular-nums">{{ Money.format(grants.assistedContributions) }}</td>
              </tr>
              <tr>
                <td>Basic CESG room available <FormLineBadge operation="personal-registered-resp" side="response" path="grants.basicCesgRoomAvailable" /></td>
                <td class="num-col tabular-nums">{{ Money.format(grants.basicCesgRoomAvailable) }}</td>
              </tr>
              <tr>
                <td>Contribution for full Basic CESG</td>
                <td class="num-col tabular-nums">{{ Money.format(grants.contributionForFullBasicCesg) }}</td>
              </tr>
              <tr>
                <td>Unused Basic CESG room (end)</td>
                <td class="num-col tabular-nums">{{ Money.format(grants.unusedBasicCesgRoomEnd) }}</td>
              </tr>
              <tr>
                <td>Lifetime CESG (end)</td>
                <td class="num-col tabular-nums">{{ Money.format(grants.lifetimeCesgEnd) }}</td>
              </tr>
              <tr>
                <td>Lifetime CLB (end)</td>
                <td class="num-col tabular-nums">{{ Money.format(grants.lifetimeClbEnd) }}</td>
              </tr>
              <tr>
                <td>Years with $100+ before 16 (end)</td>
                <td class="num-col tabular-nums">{{ Count.format(grants.yearsWithMin100BeforeAge16End) }}</td>
              </tr>
            </tbody>
          </table>
        </SectionCard>

        <SectionCard v-if="limits" title="Plan limits">
          <div v-if="limits.withinContributionPeriod !== undefined" class="status-pill" :class="limits.withinContributionPeriod ? 'status-ok-box' : 'status-no-box'">
            {{ limits.withinContributionPeriod ? 'Within contribution period' : 'Outside contribution period' }}
          </div>
          <table class="summary-table">
            <tbody>
              <tr>
                <td>Contributions in year</td>
                <td class="num-col tabular-nums">{{ Money.format(limits.contributionsInYear) }}</td>
              </tr>
              <tr>
                <td>Lifetime contributions (end) <FormLineBadge operation="personal-registered-resp" side="response" path="planLimits.lifetimeContributionsEnd" /></td>
                <td class="num-col tabular-nums">{{ Money.format(limits.lifetimeContributionsEnd) }}</td>
              </tr>
              <tr>
                <td>Remaining lifetime room</td>
                <td class="num-col tabular-nums">{{ Money.format(limits.remainingLifetimeRoom) }}</td>
              </tr>
              <tr>
                <td>Contribution period ends</td>
                <td class="num-col tabular-nums">{{ Year.format(limits.contributionPeriodEnd) }}</td>
              </tr>
              <tr>
                <td>Termination year</td>
                <td class="num-col tabular-nums">{{ Year.format(limits.terminationYear) }}</td>
              </tr>
              <tr>
                <td>EAP 12-month limit <FormLineBadge operation="personal-registered-resp" side="response" path="planLimits.eapTwelveMonthLimit" /></td>
                <td class="num-col tabular-nums">{{ Money.format(limits.eapTwelveMonthLimit) }}</td>
              </tr>
              <tr>
                <td>EAP 13-week limit <FormLineBadge operation="personal-registered-resp" side="response" path="planLimits.eapThirteenWeekLimit" /></td>
                <td class="num-col tabular-nums">{{ Money.format(limits.eapThirteenWeekLimit) }}</td>
              </tr>
            </tbody>
          </table>
        </SectionCard>

        <SectionCard v-if="eap" title="EAP apportionment & repayments">
          <table class="summary-table">
            <tbody>
              <tr>
                <td>Total EAP <FormLineBadge operation="personal-registered-resp" side="response" path="eapApportionment.totalEap" /></td>
                <td class="num-col tabular-nums">{{ Money.format(eap.totalEap) }}</td>
              </tr>
              <tr>
                <td>CESG portion <FormLineBadge operation="personal-registered-resp" side="response" path="eapApportionment.cesgPortion" /></td>
                <td class="num-col tabular-nums">{{ Money.format(eap.cesgPortion) }}</td>
              </tr>
              <tr>
                <td>CLB portion <FormLineBadge operation="personal-registered-resp" side="response" path="eapApportionment.clbPortion" /></td>
                <td class="num-col tabular-nums">{{ Money.format(eap.clbPortion) }}</td>
              </tr>
              <tr>
                <td>Provincial grant portion</td>
                <td class="num-col tabular-nums">{{ Money.format(eap.provincialGrantPortion) }}</td>
              </tr>
              <tr>
                <td>Accumulated income portion <FormLineBadge operation="personal-registered-resp" side="response" path="eapApportionment.incomePortion" /></td>
                <td class="num-col tabular-nums">{{ Money.format(eap.incomePortion) }}</td>
              </tr>
              <tr>
                <td>Grant repayment <FormLineBadge operation="personal-registered-resp" side="response" path="eapApportionment.grantRepayment" /></td>
                <td class="num-col tabular-nums">{{ Money.format(eap.grantRepayment) }}</td>
              </tr>
              <tr>
                <td>CLB repayment <FormLineBadge operation="personal-registered-resp" side="response" path="eapApportionment.clbRepayment" /></td>
                <td class="num-col tabular-nums">{{ Money.format(eap.clbRepayment) }}</td>
              </tr>
            </tbody>
          </table>
        </SectionCard>

        <SectionCard v-if="aip" title="AIP additional tax (T1172)">
          <table class="summary-table">
            <tbody>
              <tr>
                <td>Total AIP <FormLineBadge operation="personal-registered-resp" side="response" path="aipTax.totalAip" /></td>
                <td class="num-col tabular-nums">{{ Money.format(aip.totalAip) }}</td>
              </tr>
              <tr>
                <td>RRSP rollover reduction <FormLineBadge operation="personal-registered-resp" side="response" path="aipTax.rrspRolloverReduction" /></td>
                <td class="num-col tabular-nums">{{ Money.format(aip.rrspRolloverReduction) }}</td>
              </tr>
              <tr>
                <td>Taxable AIP <FormLineBadge operation="personal-registered-resp" side="response" path="aipTax.taxableAip" /></td>
                <td class="num-col tabular-nums">{{ Money.format(aip.taxableAip) }}</td>
              </tr>
              <tr class="total-row">
                <td>Additional tax <FormLineBadge operation="personal-registered-resp" side="response" path="aipTax.additionalTax" /></td>
                <td class="num-col tabular-nums">{{ Money.format(aip.additionalTax) }}</td>
              </tr>
            </tbody>
          </table>
        </SectionCard>

        <SectionCard v-if="over" title="Over-contribution tax (T1E-OVP)">
          <table class="summary-table">
            <tbody>
              <tr>
                <td>Total excess <FormLineBadge operation="personal-registered-resp" side="response" path="overContributionTax.totalExcess" /></td>
                <td class="num-col tabular-nums">{{ Money.format(over.totalExcess) }}</td>
              </tr>
              <tr>
                <td>Year-end excess</td>
                <td class="num-col tabular-nums">{{ Money.format(over.yearEndExcess) }}</td>
              </tr>
              <tr class="total-row">
                <td>Tax payable <FormLineBadge operation="personal-registered-resp" side="response" path="overContributionTax.tax" /></td>
                <td class="num-col tabular-nums">{{ Money.format(over.tax) }}</td>
              </tr>
            </tbody>
          </table>
          <div v-if="overMonths.length > 0" class="months-wrap">
            <DataTable
              :columns="overMonthColumns"
              :rows="overMonths"
              :row-key="(m, idx) => m.month ?? idx"
              csv-name="resp-monthly-excess"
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

.fields-stack,
.advanced-sections,
.adv-group,
.checks-stack {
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

.checks-inline {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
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

.withdrawal-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px;
  border-radius: 6px;
  border: 1px solid var(--color-border);
  background: var(--color-surface-subtle);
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
  margin-bottom: 10px;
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
