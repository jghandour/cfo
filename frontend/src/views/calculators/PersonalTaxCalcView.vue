<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue';
import PageHeader from '@/components/ui/PageHeader.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import ProblemAlert from '@/components/ui/ProblemAlert.vue';
import AdvancedToggle from '@/components/ui/AdvancedToggle.vue';
import DataTable, { type DataTableColumn } from '@/components/ui/DataTable.vue';
import FormLineBadge from '@/components/ui/FormLineBadge.vue';
import { ApiError, getJson, type ProblemDetail } from '@/api/client';
import { Count, Money, Rate, Year, enumLabel, optNum, parseOptionalInt } from '@/lib/format';
import { useCalculator } from '@/lib/useCalculator';
import { currentPlan } from '@/stores/planStore';
import { provinceName } from '@/stores/sources';
import type { components } from '@/api/schema';

type PersonalTaxRequest = components['schemas']['PersonalTaxRequest'];
type PersonalTaxResponse = components['schemas']['PersonalTaxResponse'];
type MarginalRates = components['schemas']['PersonalTaxCalculator.MarginalRates'];
type MarginalBand = NonNullable<MarginalRates['bands']>[number];
type FillTarget = NonNullable<MarginalRates['fillTargets']>[number];
type Taxpayer = components['schemas']['Taxpayer'];
type ProvinceCode = NonNullable<components['schemas']['PersonalTaxRequest.Taxpayer']['province']>;
type ProvincialTax = NonNullable<components['schemas']['PersonalTax']['provincial']>;
type InputTab = 'core' | 'other-income' | 'deductions' | 'profile';

interface ProvincialExtraRowDef {
  key: string;
  label: string;
  path: string;
  value: (prov: ProvincialTax) => number | undefined;
}

const INPUT_TABS: ReadonlyArray<{ id: InputTab; label: string }> = [
  { id: 'core', label: 'Core inputs' },
  { id: 'other-income', label: 'Other income & gains' },
  { id: 'deductions', label: 'Deductions & credits' },
  { id: 'profile', label: 'Profile & payroll' },
];

const PROVINCIAL_EXTRA_ROWS: Record<string, readonly ProvincialExtraRowDef[]> = {
  ON: [
    {
      key: 'surtax',
      label: 'Provincial surtax',
      path: 'people.*.tax.provincial.surtax',
      value: (prov) => (prov._type === 'ON' ? prov.surtax : undefined),
    },
    {
      key: 'healthPremium',
      label: 'Provincial health levy',
      path: 'people.*.tax.provincial.healthPremium',
      value: (prov) => (prov._type === 'ON' ? prov.healthPremium : undefined),
    },
  ],
};

const FILL_TARGET_LABELS: Record<string, string> = {
  BAND_TOP: 'Bracket top',
};

const activeTab = ref<InputTab>('core');
const year = ref<number>(2026);
const province = ref<ProvinceCode | ''>('');

// Tier 1 core inputs
const employmentIncome = ref<number | null>(120_000);
const eligibleDividends = ref<number | null>(null);
const nonEligibleDividends = ref<number | null>(null);
const sharesGainOrLoss = ref<number | null>(null);
const interestAndInvestmentIncome = ref<number | null>(null);
const rrspDeduction = ref<number | null>(15_000);
const fhsaDeduction = ref<number | null>(null);

// Tier 2 topic inputs
const birthDate = ref<string>('');
const age = ref<number | null>(40);
const otherIncome = ref<number | null>(null);
const pensionPlanIncome = ref<number | null>(null);
const rrspIncome = ref<number | null>(null);
const rrifPayments = ref<number | null>(null);
const oasPension = ref<number | null>(null);
const cppBenefits = ref<number | null>(null);
const cppDisabilityBenefits = ref<number | null>(null);
const rentalIncome = ref<number | null>(null);
const bondsGainOrLoss = ref<number | null>(null);
const realEstateGainOrLoss = ref<number | null>(null);
const personalUseGain = ref<number | null>(null);
const slipCapitalGains = ref<number | null>(null);
const trustCapitalGains = ref<number | null>(null);
const giftedSecuritiesCapitalGains = ref<number | null>(null);
const t5CapitalGainsDividends = ref<number | null>(null);
const foreignNonBusinessIncome = ref<number | null>(null);
const foreignNonBusinessTaxPaid = ref<number | null>(null);
const foreignCarryingCharges = ref<number | null>(null);
const carryingCharges = ref<number | null>(null);
const employmentExpenses = ref<number | null>(null);
const commissionEmployeeExpenses = ref<number | null>(null);
const unionDues = ref<number | null>(null);
const movingExpenses = ref<number | null>(null);
const disabilitySupportsDeduction = ref<number | null>(null);
const donations = ref<number | null>(null);
const eligibleTuitionFees = ref<number | null>(null);
const tuitionCarriedForward = ref<number | null>(null);
const homeBuyersAmount = ref<number | null>(null);
const pensionableEarnings = ref<number | null>(null);
const incomeTaxDeducted = ref<number | null>(null);
const instalmentsPaid = ref<number | null>(null);
const netCapitalLossesClaimed = ref<number | null>(null);
const nonCapitalLossesClaimed = ref<number | null>(null);
const respAipAdditionalTax = ref<number | null>(null);
const shareholderLoanRepaid = ref<number | null>(null);
const usSocialSecurityBenefits = ref<number | null>(null);
const eiExempt = ref<boolean>(false);
const disability = ref<boolean>(false);
const claimsDisabilityAmount = ref<boolean>(false);
const infirm = ref<boolean>(false);
const fullTimeStudentOver13Weeks = ref<boolean>(false);
const usSocialSecurityBenefitsSinceBefore1996 = ref<boolean>(false);
const diesNextYear = ref<boolean>(false);

const taxpayers = computed<Taxpayer[]>(() =>
  (currentPlan.value.people ?? []).filter((p): p is Taxpayer => p._type === 'TAXPAYER'),
);

function buildT5Slips(): components['schemas']['T5Slip'][] | undefined {
  const elig = optNum(eligibleDividends.value);
  const nonElig = optNum(nonEligibleDividends.value);
  const capDiv = optNum(t5CapitalGainsDividends.value);
  if (elig === undefined && nonElig === undefined && capDiv === undefined) {
    return undefined;
  }
  return [
    {
      payerId: 't5-1',
      eligibleDividends: elig,
      nonEligibleDividends: nonElig,
      capitalGainsDividends: capDiv,
    },
  ];
}

const { years, defaultProvince, yearsLoaded, result, problem, busy } = useCalculator<
  PersonalTaxRequest,
  PersonalTaxResponse
>(
  '/api/v1/personal/tax',
  () => ({
    year: year.value,
    donations: optNum(donations.value),
    people: [
      {
        id: 'p1',
        province: (province.value || undefined) as ProvinceCode | undefined,
        birthDate: birthDate.value || undefined,
        age: parseOptionalInt(age.value),
        employmentIncome: optNum(employmentIncome.value),
        interestAndInvestmentIncome: optNum(interestAndInvestmentIncome.value),
        t5Slips: buildT5Slips(),
        sharesGainOrLoss: optNum(sharesGainOrLoss.value),
        bondsGainOrLoss: optNum(bondsGainOrLoss.value),
        realEstateGainOrLoss: optNum(realEstateGainOrLoss.value),
        personalUseGain: optNum(personalUseGain.value),
        slipCapitalGains: optNum(slipCapitalGains.value),
        trustCapitalGains: optNum(trustCapitalGains.value),
        giftedSecuritiesCapitalGains: optNum(giftedSecuritiesCapitalGains.value),
        otherIncome: optNum(otherIncome.value),
        pensionPlanIncome: optNum(pensionPlanIncome.value),
        rrspIncome: optNum(rrspIncome.value),
        rrifPayments: optNum(rrifPayments.value),
        oasPension: optNum(oasPension.value),
        cppBenefits: optNum(cppBenefits.value),
        cppDisabilityBenefits: optNum(cppDisabilityBenefits.value),
        rentalIncome: optNum(rentalIncome.value),
        foreignNonBusinessIncome: optNum(foreignNonBusinessIncome.value),
        foreignNonBusinessTaxPaid: optNum(foreignNonBusinessTaxPaid.value),
        foreignCarryingCharges: optNum(foreignCarryingCharges.value),
        rrspDeduction: optNum(rrspDeduction.value),
        fhsaDeduction: optNum(fhsaDeduction.value),
        carryingCharges: optNum(carryingCharges.value),
        employmentExpenses: optNum(employmentExpenses.value),
        commissionEmployeeExpenses: optNum(commissionEmployeeExpenses.value),
        unionDues: optNum(unionDues.value),
        movingExpenses: optNum(movingExpenses.value),
        disabilitySupportsDeduction: optNum(disabilitySupportsDeduction.value),
        eligibleTuitionFees: optNum(eligibleTuitionFees.value),
        tuitionCarriedForward: optNum(tuitionCarriedForward.value),
        homeBuyersAmount: optNum(homeBuyersAmount.value),
        pensionableEarnings: optNum(pensionableEarnings.value),
        incomeTaxDeducted: optNum(incomeTaxDeducted.value),
        instalmentsPaid: optNum(instalmentsPaid.value),
        netCapitalLossesClaimed: optNum(netCapitalLossesClaimed.value),
        nonCapitalLossesClaimed: optNum(nonCapitalLossesClaimed.value),
        respAipAdditionalTax: optNum(respAipAdditionalTax.value),
        shareholderLoanRepaid: optNum(shareholderLoanRepaid.value),
        usSocialSecurityBenefits: optNum(usSocialSecurityBenefits.value),
        eiExempt: eiExempt.value ? true : undefined,
        disability: disability.value ? true : undefined,
        claimsDisabilityAmount: claimsDisabilityAmount.value ? true : undefined,
        infirm: infirm.value ? true : undefined,
        fullTimeStudentOver13Weeks: fullTimeStudentOver13Weeks.value ? true : undefined,
        usSocialSecurityBenefitsSinceBefore1996: usSocialSecurityBenefitsSinceBefore1996.value ? true : undefined,
        diesNextYear: diesNextYear.value ? true : undefined,
      },
    ],
  }),
  [
    year,
    province,
    birthDate,
    age,
    employmentIncome,
    eligibleDividends,
    nonEligibleDividends,
    t5CapitalGainsDividends,
    sharesGainOrLoss,
    bondsGainOrLoss,
    realEstateGainOrLoss,
    personalUseGain,
    slipCapitalGains,
    trustCapitalGains,
    giftedSecuritiesCapitalGains,
    interestAndInvestmentIncome,
    otherIncome,
    pensionPlanIncome,
    rrspIncome,
    rrifPayments,
    oasPension,
    cppBenefits,
    cppDisabilityBenefits,
    rentalIncome,
    foreignNonBusinessIncome,
    foreignNonBusinessTaxPaid,
    foreignCarryingCharges,
    rrspDeduction,
    fhsaDeduction,
    carryingCharges,
    employmentExpenses,
    commissionEmployeeExpenses,
    unionDues,
    movingExpenses,
    disabilitySupportsDeduction,
    donations,
    eligibleTuitionFees,
    tuitionCarriedForward,
    homeBuyersAmount,
    pensionableEarnings,
    incomeTaxDeducted,
    instalmentsPaid,
    netCapitalLossesClaimed,
    nonCapitalLossesClaimed,
    respAipAdditionalTax,
    shareholderLoanRepaid,
    usSocialSecurityBenefits,
    eiExempt,
    disability,
    claimsDisabilityAmount,
    infirm,
    fullTimeStudentOver13Weeks,
    usSocialSecurityBenefitsSinceBefore1996,
    diesNextYear,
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

const activeProvince = computed(() => province.value || defaultProvince.value);

// Marginal rates endpoint
const marginalRates = ref<MarginalRates | null>(null);
const marginalProblem = ref<ProblemDetail | null>(null);
const marginalBusy = ref(false);
let marginalController: AbortController | null = null;

async function fetchMarginalRates(): Promise<void> {
  const prov = activeProvince.value;
  if (!yearsLoaded.value || !prov) {
    return;
  }
  marginalController?.abort();
  const current = new AbortController();
  marginalController = current;
  marginalBusy.value = true;
  marginalProblem.value = null;
  try {
    const params = new URLSearchParams({
      year: String(year.value),
      province: prov,
    });
    const parsedAge = parseOptionalInt(age.value);
    if (parsedAge !== undefined) {
      params.set('age', String(parsedAge));
    }
    const next = await getJson<MarginalRates>(
      `/api/v1/personal/tax/marginal-rates?${params.toString()}`,
      current.signal,
    );
    if (marginalController !== current) {
      return;
    }
    marginalRates.value = next;
  } catch (err) {
    if (marginalController !== current || (err instanceof DOMException && err.name === 'AbortError')) {
      return;
    }
    marginalRates.value = null;
    if (err instanceof ApiError) {
      marginalProblem.value = err.problem;
    } else {
      marginalProblem.value = {
        title: 'Marginal rates unavailable',
        detail: err instanceof Error ? err.message : 'Unexpected error',
      };
    }
  } finally {
    if (marginalController === current) {
      marginalBusy.value = false;
    }
  }
}

watch(
  [yearsLoaded, year, province, defaultProvince, age],
  () => {
    void fetchMarginalRates();
  },
  { immediate: true },
);

onUnmounted(() => {
  marginalController?.abort();
});

const availableProvinces = computed<ProvinceCode[]>(() => {
  const entry = years.value.find((y) => y.year === year.value) ?? years.value[0];
  const listed = entry?.provinces?.map((p) => p.province as ProvinceCode).filter(Boolean);
  if (listed && listed.length > 0) {
    return listed;
  }
  return defaultProvince.value ? [defaultProvince.value as ProvinceCode] : [];
});

const personResult = computed(() => {
  const people = result.value?.people;
  if (!people) return null;
  return people.p1 ?? Object.values(people)[0] ?? null;
});

const taxResult = computed(() => personResult.value?.tax ?? null);
const step6Result = computed(() => personResult.value?.step6 ?? null);
const provincialResult = computed(() => taxResult.value?.provincial ?? null);
const marginalBands = computed(() => marginalRates.value?.bands ?? []);
const fillTargets = computed(() => marginalRates.value?.fillTargets ?? []);
const warnings = computed(() => result.value?.warnings ?? []);

const provincialExtraRows = computed(() => {
  const prov = provincialResult.value;
  if (!prov?._type) {
    return [];
  }
  const defs = PROVINCIAL_EXTRA_ROWS[prov._type] ?? [];
  return defs.map((def) => ({
    key: def.key,
    label: def.label,
    path: def.path,
    amount: def.value(prov),
  }));
});

const taxBreakdownSubtitle = computed(() => {
  const parts: string[] = [];
  const name = provinceName(provincialResult.value?._type ?? activeProvince.value);
  if (name) {
    parts.push(name);
  }
  parts.push(Year.format(year.value));
  return parts.join(' · ');
});

const marginalSubtitle = computed(() => {
  const parts: string[] = [];
  const name = provinceName(activeProvince.value);
  if (name) {
    parts.push(name);
  }
  parts.push(Year.format(year.value));
  if (marginalRates.value?.age !== undefined) {
    parts.push(`Age ${Count.format(marginalRates.value.age)}`);
  }
  return parts.join(' · ');
});

function fillTargetLabel(type: string | undefined): string {
  return enumLabel(type, FILL_TARGET_LABELS);
}

const formatMoneyCell = (v: unknown): string => Money.format(typeof v === 'number' ? v : undefined);
const formatRateCell = (v: unknown): string => Rate.format(typeof v === 'number' ? v : undefined);

const marginalBandColumns: DataTableColumn<MarginalBand>[] = [
  {
    key: 'band',
    label: 'Other income band',
    tabular: true,
    value: (b) => `${Money.format(b.from)} – ${b.to !== undefined ? Money.format(b.to) : 'No limit'}`,
  },
  {
    key: 'rate',
    label: 'Ordinary',
    align: 'right',
    value: (b) => b.rate,
    format: formatRateCell,
  },
  {
    key: 'eligibleDividendRate',
    label: 'Eligible div.',
    align: 'right',
    value: (b) => b.eligibleDividendRate,
    format: formatRateCell,
  },
  {
    key: 'nonEligibleDividendRate',
    label: 'Non-elig. div.',
    align: 'right',
    value: (b) => b.nonEligibleDividendRate,
    format: formatRateCell,
  },
];

const fillTargetColumns: DataTableColumn<FillTarget>[] = [
  {
    key: 'target',
    label: 'Target',
    value: (t) => fillTargetLabel(t.type),
  },
  {
    key: 'income',
    label: 'Income',
    align: 'right',
    value: (t) => t.income,
    format: formatMoneyCell,
  },
  {
    key: 'rate',
    label: 'Rate below',
    align: 'right',
    value: (t) => t.rate,
    format: formatRateCell,
  },
  {
    key: 'aboveRate',
    label: 'Rate above',
    align: 'right',
    value: (t) => t.aboveRate,
    format: formatRateCell,
  },
];

function loadFromPerson(person: Taxpayer): void {
  const prov = person.residences?.[0]?.province;
  if (prov) province.value = prov as ProvinceCode;
  if (person.birthDate) birthDate.value = person.birthDate;
}

function reset(): void {
  employmentIncome.value = 120_000;
  eligibleDividends.value = null;
  nonEligibleDividends.value = null;
  sharesGainOrLoss.value = null;
  interestAndInvestmentIncome.value = null;
  rrspDeduction.value = 15_000;
  fhsaDeduction.value = null;
  birthDate.value = '';
  age.value = 40;
  otherIncome.value = null;
  pensionPlanIncome.value = null;
  rrspIncome.value = null;
  rrifPayments.value = null;
  oasPension.value = null;
  cppBenefits.value = null;
  cppDisabilityBenefits.value = null;
  rentalIncome.value = null;
  bondsGainOrLoss.value = null;
  realEstateGainOrLoss.value = null;
  personalUseGain.value = null;
  slipCapitalGains.value = null;
  trustCapitalGains.value = null;
  giftedSecuritiesCapitalGains.value = null;
  t5CapitalGainsDividends.value = null;
  foreignNonBusinessIncome.value = null;
  foreignNonBusinessTaxPaid.value = null;
  foreignCarryingCharges.value = null;
  carryingCharges.value = null;
  employmentExpenses.value = null;
  commissionEmployeeExpenses.value = null;
  unionDues.value = null;
  movingExpenses.value = null;
  disabilitySupportsDeduction.value = null;
  donations.value = null;
  eligibleTuitionFees.value = null;
  tuitionCarriedForward.value = null;
  homeBuyersAmount.value = null;
  pensionableEarnings.value = null;
  incomeTaxDeducted.value = null;
  instalmentsPaid.value = null;
  netCapitalLossesClaimed.value = null;
  nonCapitalLossesClaimed.value = null;
  respAipAdditionalTax.value = null;
  shareholderLoanRepaid.value = null;
  usSocialSecurityBenefits.value = null;
  eiExempt.value = false;
  disability.value = false;
  claimsDisabilityAmount.value = false;
  infirm.value = false;
  fullTimeStudentOver13Weeks.value = false;
  usSocialSecurityBenefitsSinceBefore1996.value = false;
  diesNextYear.value = false;
}
</script>

<template>
  <div class="calc-view">
    <PageHeader
      title="Personal Tax"
      subtitle="Single-year federal and provincial personal income tax"
      guide="personal-tax"
    >
      <template #actions>
        <button
          v-for="p in taxpayers"
          :key="p.id"
          type="button"
          class="btn-secondary"
          @click="loadFromPerson(p)"
        >
          Load {{ p.name || p.id }}
        </button>
        <button type="button" class="btn-secondary" @click="reset">
          <span class="icon icon-sm" aria-hidden="true">restart_alt</span>
          <span>Reset</span>
        </button>
      </template>
    </PageHeader>

    <ProblemAlert :problem="problem" />

    <div class="sticky-summary-bar" role="region" aria-label="Tax summary">
      <div class="kpi-strip">
        <div class="kpi-cell">
          <span class="kpi-label">Total tax</span>
          <span class="kpi-value tabular-nums">{{ Money.format(result?.totalTax) }}</span>
        </div>
        <div class="kpi-cell">
          <span class="kpi-label">After-tax income</span>
          <span class="kpi-value tabular-nums">{{ Money.format(result?.afterTaxIncome) }}</span>
        </div>
        <div class="kpi-cell">
          <span class="kpi-label">Marginal rate (next $1)</span>
          <span class="kpi-value tabular-nums">{{ Rate.format(taxResult?.marginalRate) }}</span>
        </div>
        <div class="kpi-cell">
          <span class="kpi-label">Average tax rate</span>
          <span class="kpi-value tabular-nums">{{ Rate.format(result?.averageRate) }}</span>
        </div>
      </div>
      <span v-if="busy" class="summary-busy">Calculating…</span>
    </div>

    <div class="view-stack">
      <SectionCard v-if="warnings.length > 0" title="Warnings">
        <ul class="warning-list">
          <li v-for="(w, i) in warnings" :key="`${w.code ?? 'warn'}-${i}`">{{ w.message ?? w.code }}</li>
        </ul>
      </SectionCard>

      <SectionCard title="Tax year & jurisdiction">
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
              <FormLineBadge operation="personal-tax" path="people[].province" />
            </span>
            <select v-model="province" class="text-input">
              <option v-for="code in availableProvinces" :key="code" :value="code">
                {{ provinceName(code) }} ({{ code }})
              </option>
              <option v-if="availableProvinces.length === 0" value="">Default</option>
            </select>
          </label>
        </div>
      </SectionCard>

      <div class="tabs-section">
        <div class="sub-tabs" role="tablist" aria-label="Personal tax input sections">
          <button
            v-for="tab in INPUT_TABS"
            :key="tab.id"
            type="button"
            role="tab"
            class="tab-btn"
            :class="{ active: activeTab === tab.id }"
            :aria-selected="activeTab === tab.id"
            @click="activeTab = tab.id"
          >
            {{ tab.label }}
          </button>
        </div>

        <div v-if="activeTab === 'core'" role="tabpanel" class="tab-panel">
          <SectionCard title="Income sources">
            <div class="grid-3">
              <label class="field">
                <span class="field-label">
                  <span>Employment / salary</span>
                  <FormLineBadge operation="personal-tax" path="people[].employmentIncome" />
                </span>
                <MoneyInput v-model="employmentIncome" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Eligible dividends (actual)</span>
                  <FormLineBadge operation="personal-tax" path="people[].t5Slips[].eligibleDividends" />
                </span>
                <MoneyInput v-model="eligibleDividends" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Non-eligible dividends (actual)</span>
                  <FormLineBadge operation="personal-tax" path="people[].t5Slips[].nonEligibleDividends" />
                </span>
                <MoneyInput v-model="nonEligibleDividends" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Capital gains or losses (shares)</span>
                  <FormLineBadge operation="personal-tax" path="people[].sharesGainOrLoss" />
                </span>
                <MoneyInput v-model="sharesGainOrLoss" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Interest &amp; investment income</span>
                  <FormLineBadge operation="personal-tax" path="people[].interestAndInvestmentIncome" />
                </span>
                <MoneyInput v-model="interestAndInvestmentIncome" placeholder="$0" />
              </label>
            </div>
          </SectionCard>

          <SectionCard title="Core deductions">
            <div class="grid-2">
              <label class="field">
                <span class="field-label">
                  <span>RRSP deduction</span>
                  <FormLineBadge operation="personal-tax" path="people[].rrspDeduction" />
                </span>
                <MoneyInput v-model="rrspDeduction" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>FHSA deduction</span>
                  <FormLineBadge operation="personal-tax" path="people[].fhsaDeduction" />
                </span>
                <MoneyInput v-model="fhsaDeduction" placeholder="$0" />
              </label>
            </div>
          </SectionCard>
        </div>

        <div v-else-if="activeTab === 'other-income'" role="tabpanel" class="tab-panel">
          <SectionCard title="Other income">
            <div class="grid-3">
              <label class="field">
                <span class="field-label">
                  <span>Other income</span>
                  <FormLineBadge operation="personal-tax" path="people[].otherIncome" />
                </span>
                <MoneyInput v-model="otherIncome" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Pension income</span>
                  <FormLineBadge operation="personal-tax" path="people[].pensionPlanIncome" />
                </span>
                <MoneyInput v-model="pensionPlanIncome" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>RRSP income</span>
                  <FormLineBadge operation="personal-tax" path="people[].rrspIncome" />
                </span>
                <MoneyInput v-model="rrspIncome" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>RRIF payments</span>
                  <FormLineBadge operation="personal-tax" path="people[].rrifPayments" />
                </span>
                <MoneyInput v-model="rrifPayments" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>OAS pension</span>
                  <FormLineBadge operation="personal-tax" path="people[].oasPension" />
                </span>
                <MoneyInput v-model="oasPension" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>CPP / QPP benefits</span>
                  <FormLineBadge operation="personal-tax" path="people[].cppBenefits" />
                </span>
                <MoneyInput v-model="cppBenefits" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Net rental income</span>
                  <FormLineBadge operation="personal-tax" path="people[].rentalIncome" />
                </span>
                <MoneyInput v-model="rentalIncome" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Foreign income</span>
                  <FormLineBadge operation="personal-tax" path="people[].foreignNonBusinessIncome" />
                </span>
                <MoneyInput v-model="foreignNonBusinessIncome" placeholder="$0" />
              </label>
            </div>
            <AdvancedToggle label="Advanced statutory inputs" summary="CPP disability, U.S. social security">
              <div class="grid-3">
                <label class="field">
                  <span class="field-label">
                    <span>CPP disability included</span>
                    <FormLineBadge operation="personal-tax" path="people[].cppDisabilityBenefits" />
                  </span>
                  <MoneyInput v-model="cppDisabilityBenefits" placeholder="$0" />
                </label>
                <label class="field">
                  <span class="field-label">
                    <span>U.S. social security</span>
                    <FormLineBadge operation="personal-tax" path="people[].usSocialSecurityBenefits" />
                  </span>
                  <MoneyInput v-model="usSocialSecurityBenefits" placeholder="$0" />
                </label>
              </div>
            </AdvancedToggle>
          </SectionCard>

          <SectionCard title="Other capital gains & dividends">
            <div class="grid-3">
              <label class="field">
                <span class="field-label">
                  <span>Bonds gain or loss</span>
                  <FormLineBadge operation="personal-tax" path="people[].bondsGainOrLoss" />
                </span>
                <MoneyInput v-model="bondsGainOrLoss" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Real estate gain or loss</span>
                  <FormLineBadge operation="personal-tax" path="people[].realEstateGainOrLoss" />
                </span>
                <MoneyInput v-model="realEstateGainOrLoss" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>T5/T5013 capital gains</span>
                  <FormLineBadge operation="personal-tax" path="people[].slipCapitalGains" />
                </span>
                <MoneyInput v-model="slipCapitalGains" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>T3 trust capital gains</span>
                  <FormLineBadge operation="personal-tax" path="people[].trustCapitalGains" />
                </span>
                <MoneyInput v-model="trustCapitalGains" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>T5 capital gains dividends</span>
                  <FormLineBadge operation="personal-tax" path="people[].t5Slips[].capitalGainsDividends" />
                </span>
                <MoneyInput v-model="t5CapitalGainsDividends" placeholder="$0" />
              </label>
            </div>
            <AdvancedToggle label="Advanced statutory inputs" summary="Personal-use & gifted securities gains">
              <div class="grid-3">
                <label class="field">
                  <span class="field-label">
                    <span>Personal-use gain</span>
                    <FormLineBadge operation="personal-tax" path="people[].personalUseGain" />
                  </span>
                  <MoneyInput v-model="personalUseGain" placeholder="$0" />
                </label>
                <label class="field">
                  <span class="field-label">
                    <span>Gifted listed securities gain</span>
                    <FormLineBadge operation="personal-tax" path="people[].giftedSecuritiesCapitalGains" />
                  </span>
                  <MoneyInput v-model="giftedSecuritiesCapitalGains" placeholder="$0" />
                </label>
              </div>
            </AdvancedToggle>
          </SectionCard>
        </div>

        <div v-else-if="activeTab === 'deductions'" role="tabpanel" class="tab-panel">
          <SectionCard title="Deductions, losses & credits">
            <div class="grid-3">
              <label class="field">
                <span class="field-label">
                  <span>Charitable donations</span>
                  <FormLineBadge operation="personal-tax" path="donations" />
                </span>
                <MoneyInput v-model="donations" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Carrying charges</span>
                  <FormLineBadge operation="personal-tax" path="people[].carryingCharges" />
                </span>
                <MoneyInput v-model="carryingCharges" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Foreign tax paid</span>
                  <FormLineBadge operation="personal-tax" path="people[].foreignNonBusinessTaxPaid" />
                </span>
                <MoneyInput v-model="foreignNonBusinessTaxPaid" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Employment expenses</span>
                  <FormLineBadge operation="personal-tax" path="people[].employmentExpenses" />
                </span>
                <MoneyInput v-model="employmentExpenses" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Union / professional dues</span>
                  <FormLineBadge operation="personal-tax" path="people[].unionDues" />
                </span>
                <MoneyInput v-model="unionDues" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Eligible tuition fees</span>
                  <FormLineBadge operation="personal-tax" path="people[].eligibleTuitionFees" />
                </span>
                <MoneyInput v-model="eligibleTuitionFees" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Tuition carryforward</span>
                  <FormLineBadge operation="personal-tax" path="people[].tuitionCarriedForward" />
                </span>
                <MoneyInput v-model="tuitionCarriedForward" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Non-capital losses claimed</span>
                  <FormLineBadge operation="personal-tax" path="people[].nonCapitalLossesClaimed" />
                </span>
                <MoneyInput v-model="nonCapitalLossesClaimed" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Net capital losses claimed</span>
                  <FormLineBadge operation="personal-tax" path="people[].netCapitalLossesClaimed" />
                </span>
                <MoneyInput v-model="netCapitalLossesClaimed" placeholder="$0" />
              </label>
            </div>
            <AdvancedToggle
              label="Advanced statutory inputs"
              summary="Foreign carrying, commission & moving expenses, disability supports, shareholder loan, home buyers', RESP AIP"
            >
              <div class="grid-3">
                <label class="field">
                  <span class="field-label">
                    <span>Foreign carrying charges</span>
                    <FormLineBadge operation="personal-tax" path="people[].foreignCarryingCharges" />
                  </span>
                  <MoneyInput v-model="foreignCarryingCharges" placeholder="$0" />
                </label>
                <label class="field">
                  <span class="field-label">
                    <span>Commission expenses</span>
                    <FormLineBadge operation="personal-tax" path="people[].commissionEmployeeExpenses" />
                  </span>
                  <MoneyInput v-model="commissionEmployeeExpenses" placeholder="$0" />
                </label>
                <label class="field">
                  <span class="field-label">
                    <span>Moving expenses</span>
                    <FormLineBadge operation="personal-tax" path="people[].movingExpenses" />
                  </span>
                  <MoneyInput v-model="movingExpenses" placeholder="$0" />
                </label>
                <label class="field">
                  <span class="field-label">
                    <span>Disability supports</span>
                    <FormLineBadge operation="personal-tax" path="people[].disabilitySupportsDeduction" />
                  </span>
                  <MoneyInput v-model="disabilitySupportsDeduction" placeholder="$0" />
                </label>
                <label class="field">
                  <span class="field-label">
                    <span>Shareholder loan repaid</span>
                    <FormLineBadge operation="personal-tax" path="people[].shareholderLoanRepaid" />
                  </span>
                  <MoneyInput v-model="shareholderLoanRepaid" placeholder="$0" />
                </label>
                <label class="field">
                  <span class="field-label">
                    <span>Home buyers' amount</span>
                    <FormLineBadge operation="personal-tax" path="people[].homeBuyersAmount" />
                  </span>
                  <MoneyInput v-model="homeBuyersAmount" placeholder="$0" />
                </label>
                <label class="field">
                  <span class="field-label">
                    <span>RESP AIP additional tax</span>
                    <FormLineBadge operation="personal-tax" path="people[].respAipAdditionalTax" />
                  </span>
                  <MoneyInput v-model="respAipAdditionalTax" placeholder="$0" />
                </label>
              </div>
            </AdvancedToggle>
          </SectionCard>
        </div>

        <div v-else role="tabpanel" class="tab-panel">
          <SectionCard title="Profile & age">
            <div class="grid-2">
              <label class="field">
                <span class="field-label">
                  <span>Birth date</span>
                  <FormLineBadge operation="personal-tax" path="people[].birthDate" />
                </span>
                <input v-model="birthDate" type="date" class="text-input tabular-nums" />
              </label>
              <label class="field">
                <span class="field-label">Age on Dec 31</span>
                <input
                  v-model.number="age"
                  type="number"
                  min="0"
                  max="125"
                  placeholder="Default: 60 for bands"
                  class="text-input tabular-nums"
                />
              </label>
            </div>
          </SectionCard>

          <SectionCard title="Payroll & withholding">
            <div class="grid-3">
              <label class="field">
                <span class="field-label">
                  <span>CPP pensionable earnings</span>
                  <FormLineBadge operation="personal-tax" path="people[].pensionableEarnings" />
                </span>
                <MoneyInput v-model="pensionableEarnings" placeholder="Same as employment" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Income tax deducted</span>
                  <FormLineBadge operation="personal-tax" path="people[].incomeTaxDeducted" />
                </span>
                <MoneyInput v-model="incomeTaxDeducted" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Instalments paid</span>
                  <FormLineBadge operation="personal-tax" path="people[].instalmentsPaid" />
                </span>
                <MoneyInput v-model="instalmentsPaid" placeholder="$0" />
              </label>
            </div>
          </SectionCard>

          <SectionCard title="Status flags">
            <div class="checks-grid">
              <label class="check-field">
                <input v-model="eiExempt" type="checkbox" />
                <span>EI exempt</span>
              </label>
              <label class="check-field">
                <input v-model="disability" type="checkbox" />
                <span>Eligible for disability tax credit</span>
              </label>
              <label class="check-field">
                <input v-model="claimsDisabilityAmount" type="checkbox" />
                <span>Claims disability amount</span>
              </label>
            </div>
            <AdvancedToggle
              label="Advanced statutory flags"
              summary="Infirm, student, pre-1996 U.S. social security, year before final return"
            >
              <div class="checks-grid">
                <label class="check-field">
                  <input v-model="infirm" type="checkbox" />
                  <span>Infirm</span>
                </label>
                <label class="check-field">
                  <input v-model="fullTimeStudentOver13Weeks" type="checkbox" />
                  <span>Full-time student over 13 weeks</span>
                </label>
                <label class="check-field">
                  <input v-model="usSocialSecurityBenefitsSinceBefore1996" type="checkbox" />
                  <span>U.S. social security since before 1996</span>
                </label>
                <label class="check-field">
                  <input v-model="diesNextYear" type="checkbox" />
                  <span>Year before final return</span>
                </label>
              </div>
            </AdvancedToggle>
          </SectionCard>
        </div>
      </div>

      <div id="results" class="results-grid-2">
        <SectionCard v-if="taxResult" title="Tax breakdown" :subtitle="taxBreakdownSubtitle">
          <table class="summary-table">
            <tbody>
              <tr>
                <td>Total income <FormLineBadge operation="personal-tax" side="response" path="people.*.tax.totalIncome" /></td>
                <td class="num-col tabular-nums">{{ Money.format(taxResult.totalIncome) }}</td>
              </tr>
              <tr>
                <td>Taxable dividends <FormLineBadge operation="personal-tax" side="response" path="people.*.tax.taxableDividends" /></td>
                <td class="num-col tabular-nums">{{ Money.format(taxResult.taxableDividends) }}</td>
              </tr>
              <tr>
                <td>Taxable capital gains <FormLineBadge operation="personal-tax" side="response" path="people.*.tax.taxableCapitalGains" /></td>
                <td class="num-col tabular-nums">{{ Money.format(taxResult.taxableCapitalGains) }}</td>
              </tr>
              <tr>
                <td>Net income <FormLineBadge operation="personal-tax" side="response" path="people.*.tax.netIncome" /></td>
                <td class="num-col tabular-nums">{{ Money.format(taxResult.netIncome) }}</td>
              </tr>
              <tr>
                <td>Taxable income <FormLineBadge operation="personal-tax" side="response" path="people.*.tax.taxableIncome" /></td>
                <td class="num-col tabular-nums">{{ Money.format(taxResult.taxableIncome) }}</td>
              </tr>
              <tr>
                <td>Net federal tax <FormLineBadge operation="personal-tax" side="response" path="people.*.tax.netFederalTax" /></td>
                <td class="num-col tabular-nums">{{ Money.format(taxResult.netFederalTax) }}</td>
              </tr>
              <tr>
                <td>Provincial tax <FormLineBadge operation="personal-tax" side="response" path="people.*.tax.provincial.total" /></td>
                <td class="num-col tabular-nums">{{ Money.format(provincialResult?.total) }}</td>
              </tr>
              <tr v-for="row in provincialExtraRows" :key="row.key">
                <td>{{ row.label }} <FormLineBadge operation="personal-tax" side="response" :path="row.path" /></td>
                <td class="num-col tabular-nums">{{ Money.format(row.amount) }}</td>
              </tr>
              <tr>
                <td>OAS recovery tax <FormLineBadge operation="personal-tax" side="response" path="people.*.tax.oasRecovery" /></td>
                <td class="num-col tabular-nums">{{ Money.format(taxResult.oasRecovery) }}</td>
              </tr>
              <tr>
                <td>Minimum tax <FormLineBadge operation="personal-tax" side="response" path="people.*.tax.minimumTax" /></td>
                <td class="num-col tabular-nums">{{ Money.format(taxResult.minimumTax) }}</td>
              </tr>
              <tr class="total-row">
                <td>Total payable <FormLineBadge operation="personal-tax" side="response" path="people.*.step6.totalPayable" /></td>
                <td class="num-col tabular-nums">{{ Money.format(step6Result?.totalPayable ?? taxResult.totalTax) }}</td>
              </tr>
              <tr>
                <td>Total credits <FormLineBadge operation="personal-tax" side="response" path="people.*.step6.totalCredits" /></td>
                <td class="num-col tabular-nums">{{ Money.format(step6Result?.totalCredits) }}</td>
              </tr>
              <tr>
                <td>Balance owing <FormLineBadge operation="personal-tax" side="response" path="people.*.step6.balanceOwing" /></td>
                <td class="num-col tabular-nums">{{ Money.format(step6Result?.balanceOwing) }}</td>
              </tr>
              <tr>
                <td>Refund <FormLineBadge operation="personal-tax" side="response" path="people.*.step6.refund" /></td>
                <td class="num-col tabular-nums">{{ Money.format(step6Result?.refund) }}</td>
              </tr>
            </tbody>
          </table>
        </SectionCard>

        <SectionCard title="Next $1 marginal rates" :subtitle="marginalSubtitle">
          <ProblemAlert :problem="marginalProblem" />

          <div v-if="taxResult?.marginalRate !== undefined" class="next-dollar-banner">
            <span>Current ordinary marginal rate</span>
            <strong class="tabular-nums">{{ Rate.format(taxResult.marginalRate) }}</strong>
          </div>

          <DataTable
            v-if="marginalBands.length > 0"
            :columns="marginalBandColumns"
            :rows="marginalBands"
            :row-key="(b, idx) => `${b.from ?? 0}-${idx}`"
            csv-name="personal-tax-marginal-rates"
          />

          <div v-if="marginalRates?.oasRecoveryThreshold !== undefined" class="meta-row">
            <span>OAS recovery threshold</span>
            <strong class="tabular-nums">{{ Money.format(marginalRates.oasRecoveryThreshold) }}</strong>
          </div>

          <div v-if="fillTargets.length > 0" class="fill-targets">
            <h3 class="sub-heading">Bracket fill targets</h3>
            <DataTable
              :columns="fillTargetColumns"
              :rows="fillTargets"
              :row-key="(t, idx) => `${t.type ?? 't'}-${idx}`"
              csv-name="personal-tax-fill-targets"
            />
          </div>

          <p v-if="marginalBusy && marginalBands.length === 0" class="busy-note">Loading marginal rates…</p>
        </SectionCard>
      </div>

      <p v-if="busy && !taxResult" class="busy-note">Calculating…</p>
    </div>
  </div>
</template>

<style scoped>
.sticky-summary-bar {
  position: sticky;
  top: var(--header-height);
  z-index: 10;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-md);
  padding: 12px 16px;
  margin-bottom: var(--space-md);
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  box-shadow: 0 2px 8px rgb(15 23 42 / 0.06);
}

.kpi-strip {
  flex: 1;
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
}

.kpi-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.kpi-label {
  font-size: 12px;
  color: var(--color-on-surface-variant);
}

.kpi-value {
  font-size: 20px;
  font-weight: 600;
}

.summary-busy {
  font-size: 12px;
  color: var(--color-muted);
  white-space: nowrap;
}

.view-stack,
.tabs-section,
.tab-panel {
  display: flex;
  flex-direction: column;
  gap: var(--space-md);
}

.sub-tabs {
  display: flex;
  gap: 4px;
  border-bottom: 1px solid var(--color-border);
}

.tab-btn {
  padding: 8px 14px;
  border: none;
  border-bottom: 2px solid transparent;
  background: transparent;
  color: var(--color-on-surface-variant);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
}

.tab-btn.active {
  color: var(--color-primary);
  border-bottom-color: var(--color-primary);
}

.results-grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-md);
  align-items: start;
}

.grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.grid-3 {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.checks-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.sub-heading {
  margin: 0;
  font-size: 12px;
  font-weight: 600;
  color: var(--color-on-surface-variant);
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

.next-dollar-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 12px;
  margin-bottom: 12px;
  border-radius: 6px;
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
  font-size: 13px;
}

.meta-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px solid var(--color-border);
  font-size: 13px;
}

.fill-targets {
  margin-top: 14px;
  display: flex;
  flex-direction: column;
  gap: 8px;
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
