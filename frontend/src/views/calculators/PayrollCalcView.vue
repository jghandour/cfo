<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import PageHeader from '@/components/ui/PageHeader.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import ProblemAlert from '@/components/ui/ProblemAlert.vue';
import AdvancedToggle from '@/components/ui/AdvancedToggle.vue';
import DataTable, { type DataTableColumn } from '@/components/ui/DataTable.vue';
import FormLineBadge from '@/components/ui/FormLineBadge.vue';
import { Count, Day, Money, Rate, Year, enumLabel, optNum, parseOptionalInt } from '@/lib/format';
import { useCalculator } from '@/lib/useCalculator';
import { provinceName } from '@/stores/sources';
import type { components } from '@/api/schema';

type PayrollRequest = components['schemas']['PayrollRequest'];
type PayrollResponse = components['schemas']['PayrollCalculator.PayrollResponse'];
type PayStubRow = NonNullable<NonNullable<PayrollResponse['employees']>[number]['pays']>[number];
type RemittanceRow = NonNullable<PayrollResponse['remittances']>[number];
type PayPeriodRequest = components['schemas']['PayPeriodRequest'];
type Frequency = NonNullable<PayPeriodRequest['frequency']>;
type ProvinceCode = NonNullable<PayPeriodRequest['province']>;
type BonusType = NonNullable<PayPeriodRequest['bonusType']>;
type InputTab = 'pays' | 'ytd' | 'remitting';

interface PayRow {
  payDate: string;
  grossPay: number | null;
  bonus: number | null;
  bonusType: BonusType | '';
}

const INPUT_TABS: ReadonlyArray<{ id: InputTab; label: string }> = [
  { id: 'pays', label: 'Pay periods' },
  { id: 'ytd', label: 'Year-to-date' },
  { id: 'remitting', label: 'Remitting & payroll tax' },
];

const REMITTER_TYPE_LABELS: Record<string, string> = {
  REGULAR: 'Regular monthly',
};

const activeTab = ref<InputTab>('pays');
const year = ref<number>(2026);
const province = ref<ProvinceCode | ''>('');
const employeeName = ref<string>('Employee 1');
const frequency = ref<Frequency>('BIWEEKLY');
const eiExempt = ref<boolean>(true);
const pays = ref<PayRow[]>([
  { payDate: '2026-01-15', grossPay: 4_200, bonus: null, bonusType: '' },
]);

// Tier 3 pay-period overrides
const birthDate = ref<string>('');
const age = ref<number | null>(40);
const federalClaim = ref<number | null>(null);
const provincialClaim = ref<number | null>(null);
const provincialReductionDependants = ref<number | null>(null);
const additionalTax = ref<number | null>(null);
const unionDues = ref<number | null>(null);
const rppContributions = ref<number | null>(null);
const registeredPlanContributions = ref<number | null>(null);
const supportPayments = ref<number | null>(null);
const taxableBenefits = ref<number | null>(null);
const arrears = ref<number | null>(null);
const northernResidentsDeduction = ref<number | null>(null);
const payPeriodsInYear = ref<number | null>(null);
const pensionableMonths = ref<number | null>(null);
const cppStopped = ref<boolean>(false);
const cppElectedToStop = ref<string>('');
const cppElectionRevoked = ref<string>('');
const notOnPayDay = ref<boolean>(false);
const owedAtDeath = ref<boolean>(false);

// Employee-level
const dateOfDeath = ref<string>('');
const payPeriodEnd = ref<string>('');
const ytdIncomeTax = ref<number | null>(null);
const ytdCpp = ref<number | null>(null);
const ytdCpp2 = ref<number | null>(null);
const ytdEi = ref<number | null>(null);
const ytdPensionableEarnings = ref<number | null>(null);
const ytdInsurableEarnings = ref<number | null>(null);

// Remitting facts
const remitsQuarterly = ref<boolean>(false);
const compliant = ref<boolean>(true);
const precedingYearElection = ref<boolean>(false);
const newEmployerFrom = ref<number | null>(null);
const ceasedBusiness = ref<string>('');

// Payroll tax facts
const ptEligible = ref<boolean>(true);
const ptPriorYearRemuneration = ref<number | null>(null);
const ptEstimatedRemuneration = ref<number | null>(null);
const ptEstablishmentDays = ref<number | null>(null);
const ptCeasedEstablishment = ref<string>('');

watch(year, (nextYear) => {
  for (const row of pays.value) {
    if (row.payDate.length >= 4) {
      row.payDate = `${nextYear}${row.payDate.slice(4)}`;
    }
  }
});

const { years, defaultProvince, result, problem, busy } = useCalculator<PayrollRequest, PayrollResponse>(
  '/api/v1/payroll',
  () => {
    const resolvedProvince = (province.value || undefined) as ProvinceCode | undefined;
    const hasYtd =
      optNum(ytdIncomeTax.value) !== undefined ||
      optNum(ytdCpp.value) !== undefined ||
      optNum(ytdCpp2.value) !== undefined ||
      optNum(ytdEi.value) !== undefined ||
      optNum(ytdPensionableEarnings.value) !== undefined ||
      optNum(ytdInsurableEarnings.value) !== undefined;
    const hasPayrollTax =
      optNum(ptPriorYearRemuneration.value) !== undefined ||
      optNum(ptEstimatedRemuneration.value) !== undefined ||
      parseOptionalInt(ptEstablishmentDays.value) !== undefined ||
      ptCeasedEstablishment.value !== '' ||
      !ptEligible.value;
    return {
      employees: [
        {
          name: employeeName.value || undefined,
          dateOfDeath: dateOfDeath.value || undefined,
          payPeriodEnd: payPeriodEnd.value || undefined,
          yearToDate: hasYtd
            ? {
                incomeTaxDeducted: optNum(ytdIncomeTax.value),
                cpp: optNum(ytdCpp.value),
                secondAdditionalCpp: optNum(ytdCpp2.value),
                eiPremiums: optNum(ytdEi.value),
                pensionableEarnings: optNum(ytdPensionableEarnings.value),
                insurableEarnings: optNum(ytdInsurableEarnings.value),
              }
            : undefined,
          pays: pays.value.map((p) => ({
            year: year.value,
            province: resolvedProvince,
            frequency: frequency.value,
            payDate: p.payDate || undefined,
            grossPay: optNum(p.grossPay) ?? 0,
            bonus: optNum(p.bonus),
            bonusType: p.bonusType || undefined,
            eiExempt: eiExempt.value,
            birthDate: birthDate.value || undefined,
            age: birthDate.value ? undefined : parseOptionalInt(age.value),
            federalClaim: optNum(federalClaim.value),
            provincialClaim: optNum(provincialClaim.value),
            provincialReductionDependants: parseOptionalInt(provincialReductionDependants.value),
            additionalTax: optNum(additionalTax.value),
            unionDues: optNum(unionDues.value),
            rppContributions: optNum(rppContributions.value),
            registeredPlanContributions: optNum(registeredPlanContributions.value),
            supportPayments: optNum(supportPayments.value),
            taxableBenefits: optNum(taxableBenefits.value),
            arrears: optNum(arrears.value),
            northernResidentsDeduction: optNum(northernResidentsDeduction.value),
            payPeriodsInYear: parseOptionalInt(payPeriodsInYear.value),
            pensionableMonths: parseOptionalInt(pensionableMonths.value),
            cppStopped: cppStopped.value ? true : undefined,
            cppElectedToStop: cppElectedToStop.value || undefined,
            cppElectionRevoked: cppElectionRevoked.value || undefined,
            notOnPayDay: notOnPayDay.value ? true : undefined,
            owedAtDeath: owedAtDeath.value ? true : undefined,
          })),
        },
      ],
      remitting: {
        compliant: compliant.value,
        remitsQuarterly: remitsQuarterly.value ? true : undefined,
        precedingYearElection: precedingYearElection.value ? true : undefined,
        newEmployerFrom: parseOptionalInt(newEmployerFrom.value),
        ceasedBusiness: ceasedBusiness.value || undefined,
      },
      payrollTax: hasPayrollTax
        ? {
            province: resolvedProvince,
            eligible: ptEligible.value,
            priorYearRemuneration: optNum(ptPriorYearRemuneration.value),
            estimatedRemuneration: optNum(ptEstimatedRemuneration.value),
            establishmentDays: parseOptionalInt(ptEstablishmentDays.value),
            ceasedEstablishment: ptCeasedEstablishment.value || undefined,
          }
        : undefined,
    };
  },
  [
    year,
    province,
    employeeName,
    frequency,
    eiExempt,
    pays,
    birthDate,
    age,
    federalClaim,
    provincialClaim,
    provincialReductionDependants,
    additionalTax,
    unionDues,
    rppContributions,
    registeredPlanContributions,
    supportPayments,
    taxableBenefits,
    arrears,
    northernResidentsDeduction,
    payPeriodsInYear,
    pensionableMonths,
    cppStopped,
    cppElectedToStop,
    cppElectionRevoked,
    notOnPayDay,
    owedAtDeath,
    dateOfDeath,
    payPeriodEnd,
    ytdIncomeTax,
    ytdCpp,
    ytdCpp2,
    ytdEi,
    ytdPensionableEarnings,
    ytdInsurableEarnings,
    remitsQuarterly,
    compliant,
    precedingYearElection,
    newEmployerFrom,
    ceasedBusiness,
    ptEligible,
    ptPriorYearRemuneration,
    ptEstimatedRemuneration,
    ptEstablishmentDays,
    ptCeasedEstablishment,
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

const availableProvinces = computed<ProvinceCode[]>(() => {
  const entry = years.value.find((y) => y.year === year.value) ?? years.value[0];
  const listed = entry?.provinces?.map((p) => p.province as ProvinceCode).filter(Boolean);
  if (listed && listed.length > 0) {
    return listed;
  }
  return defaultProvince.value ? [defaultProvince.value as ProvinceCode] : [];
});

const emp = computed(() => result.value?.employees?.[0] ?? null);
const empPays = computed(() => emp.value?.pays ?? []);
const firstPay = computed(() => empPays.value[0] ?? null);
const t4 = computed(() => emp.value?.t4 ?? null);
const t1 = computed(() => emp.value?.t1 ?? null);
const t4Summary = computed(() => result.value?.t4Summary ?? null);
const remittances = computed(() => result.value?.remittances ?? []);
const payrollTax = computed(() => result.value?.payrollTax ?? null);
const warnings = computed(() => result.value?.warnings ?? []);

const payStubSubtitle = computed(() => {
  const parts: string[] = [];
  const name = provinceName(activeProvince.value);
  if (name) {
    parts.push(name);
  }
  parts.push(Year.format(result.value?.year));
  return parts.join(' · ');
});

function remitterTypeLabel(val: string | undefined): string {
  return enumLabel(val, REMITTER_TYPE_LABELS);
}

const formatMoneyCell = (v: unknown): string => Money.format(typeof v === 'number' ? v : undefined);
const formatDayCell = (v: unknown): string => Day.format(typeof v === 'string' ? v : undefined);

const payStubColumns: DataTableColumn<PayStubRow>[] = [
  { key: 'payDate', label: 'Pay date', tabular: true, value: (p) => p.payDate, format: formatDayCell },
  { key: 'grossPay', label: 'Gross', align: 'right', value: (p) => p.grossPay, format: formatMoneyCell },
  { key: 'bonus', label: 'Bonus', align: 'right', value: (p) => p.bonus, format: formatMoneyCell },
  { key: 'incomeTax', label: 'Tax', align: 'right', value: (p) => p.incomeTax, format: formatMoneyCell },
  { key: 'cpp', label: 'CPP', align: 'right', value: (p) => p.cpp, format: formatMoneyCell },
  { key: 'cpp2', label: 'CPP2', align: 'right', value: (p) => p.secondAdditionalCpp, format: formatMoneyCell },
  { key: 'ei', label: 'EI', align: 'right', value: (p) => p.eiPremiums, format: formatMoneyCell },
  { key: 'netPay', label: 'Net pay', align: 'right', value: (p) => p.netPay, format: formatMoneyCell },
  { key: 'remittance', label: 'Remittance', align: 'right', value: (p) => p.remittance, format: formatMoneyCell },
  { key: 'employerCost', label: 'Employer cost', align: 'right', value: (p) => p.employerCost, format: formatMoneyCell },
];

const remittanceColumns: DataTableColumn<RemittanceRow>[] = [
  { key: 'periodEnd', label: 'Period end', tabular: true, value: (r) => r.periodEnd, format: formatDayCell },
  { key: 'dueDate', label: 'Due date', tabular: true, value: (r) => r.dueDate, format: formatDayCell },
  {
    key: 'employees',
    label: 'Employees',
    align: 'right',
    value: (r) => r.numberOfEmployees,
    format: (v) => Count.format(typeof v === 'number' ? v : undefined),
  },
  { key: 'grossPayroll', label: 'Gross payroll', align: 'right', value: (r) => r.grossPayroll, format: formatMoneyCell },
  { key: 'amountPaid', label: 'Amount paid', align: 'right', value: (r) => r.amountPaid, format: formatMoneyCell },
];

function addPay(): void {
  pays.value.push({ payDate: '', grossPay: 4_200, bonus: null, bonusType: '' });
}

function removePay(idx: number): void {
  if (pays.value.length > 1) {
    pays.value.splice(idx, 1);
  }
}

function reset(): void {
  employeeName.value = 'Employee 1';
  frequency.value = 'BIWEEKLY';
  eiExempt.value = true;
  pays.value = [{ payDate: `${year.value}-01-15`, grossPay: 4_200, bonus: null, bonusType: '' }];
  birthDate.value = '';
  age.value = 40;
  federalClaim.value = null;
  provincialClaim.value = null;
  provincialReductionDependants.value = null;
  additionalTax.value = null;
  unionDues.value = null;
  rppContributions.value = null;
  registeredPlanContributions.value = null;
  supportPayments.value = null;
  taxableBenefits.value = null;
  arrears.value = null;
  northernResidentsDeduction.value = null;
  payPeriodsInYear.value = null;
  pensionableMonths.value = null;
  cppStopped.value = false;
  cppElectedToStop.value = '';
  cppElectionRevoked.value = '';
  notOnPayDay.value = false;
  owedAtDeath.value = false;
  dateOfDeath.value = '';
  payPeriodEnd.value = '';
  ytdIncomeTax.value = null;
  ytdCpp.value = null;
  ytdCpp2.value = null;
  ytdEi.value = null;
  ytdPensionableEarnings.value = null;
  ytdInsurableEarnings.value = null;
  remitsQuarterly.value = false;
  compliant.value = true;
  precedingYearElection.value = false;
  newEmployerFrom.value = null;
  ceasedBusiness.value = '';
  ptEligible.value = true;
  ptPriorYearRemuneration.value = null;
  ptEstimatedRemuneration.value = null;
  ptEstablishmentDays.value = null;
  ptCeasedEstablishment.value = '';
}
</script>

<template>
  <div class="calc-view">
    <PageHeader
      title="Payroll"
      subtitle="Pay stub deductions, CPP/CPP2, EI, T4 slip, T4 Summary, PD7A remittances, and provincial payroll tax"
      guide="payroll"
    >
      <template #actions>
        <button type="button" class="btn-secondary" @click="reset">
          <span class="icon icon-sm" aria-hidden="true">restart_alt</span>
          <span>Reset</span>
        </button>
      </template>
    </PageHeader>

    <ProblemAlert :problem="problem" />

    <div class="sticky-summary-bar" role="region" aria-label="Payroll summary">
      <div class="kpi-strip">
        <div class="kpi-cell">
          <span class="kpi-label">Net pay (first pay)</span>
          <span class="kpi-value tabular-nums">{{ Money.format(firstPay?.netPay) }}</span>
        </div>
        <div class="kpi-cell">
          <span class="kpi-label">T4 employment income</span>
          <span class="kpi-value tabular-nums">{{ Money.format(t4?.employmentIncome) }}</span>
        </div>
        <div class="kpi-cell">
          <span class="kpi-label">T4 summary deductions</span>
          <span class="kpi-value tabular-nums">{{ Money.format(t4Summary?.totalDeductions) }}</span>
        </div>
        <div class="kpi-cell">
          <span class="kpi-label">Employer cost (first pay)</span>
          <span class="kpi-value tabular-nums">{{ Money.format(firstPay?.employerCost) }}</span>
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

      <SectionCard title="Tax year & schedule">
        <div class="grid-4">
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
              <span>Province of employment</span>
              <FormLineBadge operation="payroll" path="employees[].pays[].province" />
            </span>
            <select v-model="province" class="text-input">
              <option v-for="code in availableProvinces" :key="code" :value="code">
                {{ provinceName(code) }} ({{ code }})
              </option>
              <option v-if="availableProvinces.length === 0" value="">Default</option>
            </select>
          </label>
          <label class="field">
            <span class="field-label">Employee name</span>
            <input v-model="employeeName" type="text" class="text-input" />
          </label>
          <label class="field">
            <span class="field-label">
              <span>Pay frequency</span>
              <FormLineBadge operation="payroll" path="employees[].pays[].frequency" />
            </span>
            <select v-model="frequency" class="text-input">
              <option value="BIWEEKLY">Bi-weekly (26)</option>
              <option value="SEMI_MONTHLY">Semi-monthly (24)</option>
              <option value="MONTHLY">Monthly (12)</option>
              <option value="WEEKLY">Weekly (52)</option>
              <option value="QUADRI_WEEKLY">Every 4 weeks (13)</option>
              <option value="TWENTY_TWO_A_YEAR">22 pay periods</option>
              <option value="SEMI_MONTHLY_FOR_TEN_MONTHS">Semi-monthly (10 months)</option>
              <option value="MONTHLY_FOR_TEN_MONTHS">Monthly (10 months)</option>
              <option value="QUARTERLY">Quarterly (4)</option>
              <option value="SEMI_ANNUALLY">Semi-annually (2)</option>
              <option value="YEARLY">Annual (1)</option>
              <option value="DAILY">Daily</option>
              <option value="HOURLY">Hourly</option>
            </select>
          </label>
        </div>
      </SectionCard>

      <div class="tabs-section">
        <div class="sub-tabs" role="tablist" aria-label="Payroll input sections">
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

        <div v-if="activeTab === 'pays'" role="tabpanel" class="tab-panel">
          <SectionCard title="Pay periods">
            <template #actions>
              <button type="button" class="btn-inline" @click="addPay">Add pay period</button>
            </template>
            <div class="fields-stack">
              <div v-for="(p, idx) in pays" :key="`pay-${idx}`" class="pay-card">
                <div class="grid-4">
                  <label class="field">
                    <span class="field-label">Pay date</span>
                    <input v-model="p.payDate" type="date" class="text-input tabular-nums" />
                  </label>
                  <label class="field">
                    <span class="field-label">
                      <span>Gross pay for period</span>
                      <FormLineBadge operation="payroll" path="employees[].pays[].grossPay" />
                    </span>
                    <MoneyInput v-model="p.grossPay" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">
                      <span>Bonus / non-periodic</span>
                      <FormLineBadge operation="payroll" path="employees[].pays[].bonus" />
                    </span>
                    <MoneyInput v-model="p.bonus" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">Bonus type</span>
                    <select v-model="p.bonusType" class="text-input">
                      <option value="">None</option>
                      <option value="BONUS">Bonus</option>
                      <option value="RETROACTIVE_INCREASE">Retroactive increase</option>
                    </select>
                  </label>
                </div>
                <div v-if="pays.length > 1" class="pay-card-actions">
                  <button type="button" class="btn-inline" @click="removePay(idx)">Remove pay</button>
                </div>
              </div>

              <label class="check-field">
                <input v-model="eiExempt" type="checkbox" />
                <span>Owner-manager (&gt;40% voting shares · EI exempt)</span>
              </label>
            </div>

            <AdvancedToggle label="Pay period overrides">
              <div class="advanced-sections">
                <div class="grid-3">
                  <label class="field">
                    <span class="field-label">Birth date</span>
                    <input v-model="birthDate" type="date" class="text-input tabular-nums" />
                  </label>
                  <label class="field">
                    <span class="field-label">Age reached in year</span>
                    <input
                      v-model.number="age"
                      type="number"
                      min="14"
                      max="120"
                      placeholder="Optional"
                      class="text-input tabular-nums"
                    />
                  </label>
                  <label class="field">
                    <span class="field-label">
                      <span>Federal TD1 claim</span>
                      <FormLineBadge operation="payroll" path="employees[].pays[].federalClaim" />
                    </span>
                    <MoneyInput v-model="federalClaim" placeholder="Basic personal" />
                  </label>
                  <label class="field">
                    <span class="field-label">
                      <span>Provincial TD1 claim</span>
                      <FormLineBadge operation="payroll" path="employees[].pays[].provincialClaim" />
                    </span>
                    <MoneyInput v-model="provincialClaim" placeholder="Basic personal" />
                  </label>
                  <label class="field">
                    <span class="field-label">Provincial reduction dependants</span>
                    <input
                      v-model.number="provincialReductionDependants"
                      type="number"
                      min="0"
                      max="20"
                      placeholder="0"
                      class="text-input tabular-nums"
                    />
                  </label>
                  <label class="field">
                    <span class="field-label">
                      <span>Additional tax</span>
                      <FormLineBadge operation="payroll" path="employees[].pays[].additionalTax" />
                    </span>
                    <MoneyInput v-model="additionalTax" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">
                      <span>Union dues</span>
                      <FormLineBadge operation="payroll" path="employees[].pays[].unionDues" />
                    </span>
                    <MoneyInput v-model="unionDues" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">
                      <span>RPP contributions</span>
                      <FormLineBadge operation="payroll" path="employees[].pays[].rppContributions" />
                    </span>
                    <MoneyInput v-model="rppContributions" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">
                      <span>Registered plan contributions</span>
                      <FormLineBadge operation="payroll" path="employees[].pays[].registeredPlanContributions" />
                    </span>
                    <MoneyInput v-model="registeredPlanContributions" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">
                      <span>Support payments</span>
                      <FormLineBadge operation="payroll" path="employees[].pays[].supportPayments" />
                    </span>
                    <MoneyInput v-model="supportPayments" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">Taxable benefits (non-cash)</span>
                    <MoneyInput v-model="taxableBenefits" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">
                      <span>Arrears</span>
                      <FormLineBadge operation="payroll" path="employees[].pays[].arrears" />
                    </span>
                    <MoneyInput v-model="arrears" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">Northern residents deduction</span>
                    <MoneyInput v-model="northernResidentsDeduction" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">Pay periods in year (override)</span>
                    <input
                      v-model.number="payPeriodsInYear"
                      type="number"
                      min="1"
                      max="366"
                      placeholder="Default"
                      class="text-input tabular-nums"
                    />
                  </label>
                  <label class="field">
                    <span class="field-label">Pensionable months</span>
                    <input
                      v-model.number="pensionableMonths"
                      type="number"
                      min="0"
                      max="12"
                      placeholder="Default"
                      class="text-input tabular-nums"
                    />
                  </label>
                  <label class="field">
                    <span class="field-label">CPT30 elected to stop</span>
                    <input v-model="cppElectedToStop" type="month" class="text-input tabular-nums" />
                  </label>
                  <label class="field">
                    <span class="field-label">CPT30 election revoked</span>
                    <input v-model="cppElectionRevoked" type="month" class="text-input tabular-nums" />
                  </label>
                </div>
                <div class="checks-inline">
                  <label class="check-field">
                    <input v-model="cppStopped" type="checkbox" />
                    <span>CPP stopped (prior CPT30)</span>
                  </label>
                  <label class="check-field">
                    <input v-model="notOnPayDay" type="checkbox" />
                    <span>Not on pay day</span>
                  </label>
                  <label class="check-field">
                    <input v-model="owedAtDeath" type="checkbox" />
                    <span>Owed at death</span>
                  </label>
                </div>
              </div>
            </AdvancedToggle>
          </SectionCard>
        </div>

        <div v-else-if="activeTab === 'ytd'" role="tabpanel" class="tab-panel">
          <SectionCard title="Employee year-to-date">
            <div class="grid-3">
              <label class="field">
                <span class="field-label">YTD income tax deducted</span>
                <MoneyInput v-model="ytdIncomeTax" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">YTD CPP</span>
                <MoneyInput v-model="ytdCpp" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">YTD CPP2</span>
                <MoneyInput v-model="ytdCpp2" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">YTD EI premiums</span>
                <MoneyInput v-model="ytdEi" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">YTD pensionable earnings</span>
                <MoneyInput v-model="ytdPensionableEarnings" placeholder="$0" />
              </label>
              <label class="field">
                <span class="field-label">YTD insurable earnings</span>
                <MoneyInput v-model="ytdInsurableEarnings" placeholder="$0" />
              </label>
            </div>
            <AdvancedToggle label="Advanced statutory inputs" summary="Date of death, schedule pay period end">
              <div class="grid-2">
                <label class="field">
                  <span class="field-label">Date of death</span>
                  <input v-model="dateOfDeath" type="date" class="text-input tabular-nums" />
                </label>
                <label class="field">
                  <span class="field-label">Schedule pay period end</span>
                  <input v-model="payPeriodEnd" type="date" class="text-input tabular-nums" />
                </label>
              </div>
            </AdvancedToggle>
          </SectionCard>
        </div>

        <div v-else role="tabpanel" class="tab-panel">
          <SectionCard title="PD7A remitting facts">
            <div class="fields-stack">
              <div class="checks-inline">
                <label class="check-field">
                  <input v-model="compliant" type="checkbox" />
                  <span>Compliant remitting history</span>
                </label>
                <label class="check-field">
                  <input v-model="remitsQuarterly" type="checkbox" />
                  <span>Remits quarterly</span>
                </label>
              </div>
            </div>
            <AdvancedToggle label="Advanced statutory inputs" summary="Preceding-year election, new employer, ceased business">
              <div class="advanced-sections">
                <label class="check-field">
                  <input v-model="precedingYearElection" type="checkbox" />
                  <span>Preceding-year less-often election</span>
                </label>
                <div class="grid-2">
                  <label class="field">
                    <span class="field-label">New employer from month</span>
                    <input
                      v-model.number="newEmployerFrom"
                      type="number"
                      min="1"
                      max="12"
                      placeholder="Optional"
                      class="text-input tabular-nums"
                    />
                  </label>
                  <label class="field">
                    <span class="field-label">Ceased business date</span>
                    <input v-model="ceasedBusiness" type="date" class="text-input tabular-nums" />
                  </label>
                </div>
              </div>
            </AdvancedToggle>
          </SectionCard>

          <SectionCard title="Employer payroll tax">
            <div class="fields-stack">
              <label class="check-field">
                <input v-model="ptEligible" type="checkbox" />
                <span>Eligible for provincial payroll tax exemption</span>
              </label>
              <div class="grid-2">
                <label class="field">
                  <span class="field-label">Prior-year remuneration</span>
                  <MoneyInput v-model="ptPriorYearRemuneration" placeholder="Optional" />
                </label>
                <label class="field">
                  <span class="field-label">Estimated remuneration</span>
                  <MoneyInput v-model="ptEstimatedRemuneration" placeholder="Optional" />
                </label>
              </div>
            </div>
            <AdvancedToggle label="Advanced statutory inputs" summary="Establishment days, ceased establishment">
              <div class="grid-2">
                <label class="field">
                  <span class="field-label">Establishment days</span>
                  <input
                    v-model.number="ptEstablishmentDays"
                    type="number"
                    min="0"
                    max="366"
                    placeholder="Full year"
                    class="text-input tabular-nums"
                  />
                </label>
                <label class="field">
                  <span class="field-label">Ceased establishment date</span>
                  <input v-model="ptCeasedEstablishment" type="date" class="text-input tabular-nums" />
                </label>
              </div>
            </AdvancedToggle>
          </SectionCard>
        </div>
      </div>

      <div id="results" class="view-stack">
        <SectionCard v-if="empPays.length > 0" title="Pay stub breakdown" :subtitle="payStubSubtitle">
          <DataTable
            :columns="payStubColumns"
            :rows="empPays"
            :row-key="(pay, idx) => `${pay.payDate ?? idx}-${idx}`"
            csv-name="payroll-pay-stubs"
          />
        </SectionCard>

        <div class="results-grid-2">
          <SectionCard v-if="t4" title="T4 slip" :subtitle="`${emp?.name ?? employeeName}`">
            <table class="summary-table">
              <tbody>
                <tr>
                  <td>Employment income <FormLineBadge operation="payroll" side="response" path="employees[].t4.employmentIncome" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t4.employmentIncome) }}</td>
                </tr>
                <tr>
                  <td>CPP contributions <FormLineBadge operation="payroll" side="response" path="employees[].t4.cpp" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t4.cpp) }}</td>
                </tr>
                <tr>
                  <td>Second additional CPP <FormLineBadge operation="payroll" side="response" path="employees[].t4.secondAdditionalCpp" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t4.secondAdditionalCpp) }}</td>
                </tr>
                <tr>
                  <td>EI premiums <FormLineBadge operation="payroll" side="response" path="employees[].t4.eiPremiums" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t4.eiPremiums) }}</td>
                </tr>
                <tr>
                  <td>Income tax deducted <FormLineBadge operation="payroll" side="response" path="employees[].t4.incomeTaxDeducted" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t4.incomeTaxDeducted) }}</td>
                </tr>
                <tr>
                  <td>EI insurable earnings <FormLineBadge operation="payroll" side="response" path="employees[].t4.insurableEarnings" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t4.insurableEarnings) }}</td>
                </tr>
                <tr>
                  <td>CPP pensionable earnings <FormLineBadge operation="payroll" side="response" path="employees[].t4.pensionableEarnings" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t4.pensionableEarnings) }}</td>
                </tr>
                <tr>
                  <td>RPP contributions <FormLineBadge operation="payroll" side="response" path="employees[].t4.rppContributions" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t4.rppContributions) }}</td>
                </tr>
                <tr>
                  <td>Union dues <FormLineBadge operation="payroll" side="response" path="employees[].t4.unionDues" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t4.unionDues) }}</td>
                </tr>
                <tr>
                  <td>Other taxable benefits <FormLineBadge operation="payroll" side="response" path="employees[].t4.otherTaxableBenefits" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t4.otherTaxableBenefits) }}</td>
                </tr>
              </tbody>
            </table>
          </SectionCard>

          <SectionCard v-if="t4Summary" title="T4 Summary">
            <table class="summary-table">
              <tbody>
                <tr>
                  <td>T4 slips filed <FormLineBadge operation="payroll" side="response" path="t4Summary.slips" /></td>
                  <td class="num-col tabular-nums">{{ Count.format(t4Summary.slips) }}</td>
                </tr>
                <tr>
                  <td>Employment income <FormLineBadge operation="payroll" side="response" path="t4Summary.employmentIncome" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t4Summary.employmentIncome) }}</td>
                </tr>
                <tr>
                  <td>Employees' CPP <FormLineBadge operation="payroll" side="response" path="t4Summary.cpp" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t4Summary.cpp) }}</td>
                </tr>
                <tr>
                  <td>Employer's CPP <FormLineBadge operation="payroll" side="response" path="t4Summary.employerCpp" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t4Summary.employerCpp) }}</td>
                </tr>
                <tr>
                  <td>Employees' CPP2 <FormLineBadge operation="payroll" side="response" path="t4Summary.secondAdditionalCpp" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t4Summary.secondAdditionalCpp) }}</td>
                </tr>
                <tr>
                  <td>Employer's CPP2 <FormLineBadge operation="payroll" side="response" path="t4Summary.employerSecondAdditionalCpp" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t4Summary.employerSecondAdditionalCpp) }}</td>
                </tr>
                <tr>
                  <td>Employees' EI <FormLineBadge operation="payroll" side="response" path="t4Summary.eiPremiums" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t4Summary.eiPremiums) }}</td>
                </tr>
                <tr>
                  <td>Employer's EI <FormLineBadge operation="payroll" side="response" path="t4Summary.employerEi" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t4Summary.employerEi) }}</td>
                </tr>
                <tr>
                  <td>Income tax deducted <FormLineBadge operation="payroll" side="response" path="t4Summary.incomeTaxDeducted" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t4Summary.incomeTaxDeducted) }}</td>
                </tr>
                <tr class="total-row">
                  <td>Total deductions reported <FormLineBadge operation="payroll" side="response" path="t4Summary.totalDeductions" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t4Summary.totalDeductions) }}</td>
                </tr>
              </tbody>
            </table>
          </SectionCard>

          <SectionCard v-if="t1" title="Employee T1 on employment">
            <table class="summary-table">
              <tbody>
                <tr>
                  <td>Total payable <FormLineBadge operation="payroll" side="response" path="employees[].t1.totalPayable" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t1.totalPayable) }}</td>
                </tr>
                <tr>
                  <td>CPP overpayment <FormLineBadge operation="payroll" side="response" path="employees[].t1.cppOverpayment" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t1.cppOverpayment) }}</td>
                </tr>
                <tr>
                  <td>EI overpayment <FormLineBadge operation="payroll" side="response" path="employees[].t1.eiOverpayment" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t1.eiOverpayment) }}</td>
                </tr>
                <tr>
                  <td>Refund <FormLineBadge operation="payroll" side="response" path="employees[].t1.refund" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t1.refund) }}</td>
                </tr>
                <tr>
                  <td>Balance owing <FormLineBadge operation="payroll" side="response" path="employees[].t1.balanceOwing" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(t1.balanceOwing) }}</td>
                </tr>
              </tbody>
            </table>
          </SectionCard>

          <SectionCard
            v-if="remittances.length > 0 || result?.remitting"
            title="PD7A remittances"
            :subtitle="remitterTypeLabel(result?.remitting?.type)"
          >
            <div v-if="result?.remitting?.averageMonthlyWithholding !== undefined" class="meta-row">
              <span>Average monthly withholding</span>
              <strong class="tabular-nums">{{ Money.format(result.remitting.averageMonthlyWithholding) }}</strong>
            </div>
            <DataTable
              v-if="remittances.length > 0"
              :columns="remittanceColumns"
              :rows="remittances"
              :row-key="(r, idx) => `${r.periodEnd ?? idx}-${idx}`"
              csv-name="payroll-remittances"
            />
          </SectionCard>

          <SectionCard v-if="payrollTax" :title="`Provincial payroll tax (${provinceName(payrollTax._type)})`">
            <table class="summary-table">
              <tbody>
                <tr>
                  <td>Total remuneration <FormLineBadge operation="payroll" side="response" path="payrollTax.remuneration" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(payrollTax.remuneration) }}</td>
                </tr>
                <tr>
                  <td>Exemption <FormLineBadge operation="payroll" side="response" path="payrollTax.exemption" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(payrollTax.exemption) }}</td>
                </tr>
                <tr>
                  <td>Exemption threshold</td>
                  <td class="num-col tabular-nums">{{ Money.format(payrollTax.exemptionThreshold) }}</td>
                </tr>
                <tr>
                  <td>Taxable remuneration <FormLineBadge operation="payroll" side="response" path="payrollTax.taxableRemuneration" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(payrollTax.taxableRemuneration) }}</td>
                </tr>
                <tr>
                  <td>Tax rate <FormLineBadge operation="payroll" side="response" path="payrollTax.rate" /></td>
                  <td class="num-col tabular-nums">{{ Rate.format(payrollTax.rate) }}</td>
                </tr>
                <tr class="total-row">
                  <td>Total tax payable <FormLineBadge operation="payroll" side="response" path="payrollTax.tax" /></td>
                  <td class="num-col tabular-nums">{{ Money.format(payrollTax.tax) }}</td>
                </tr>
                <tr>
                  <td>Instalments paid</td>
                  <td class="num-col tabular-nums">{{ Money.format(payrollTax.instalmentsPaid) }}</td>
                </tr>
                <tr>
                  <td>Balance due</td>
                  <td class="num-col tabular-nums">{{ Money.format(payrollTax.balanceDue) }}</td>
                </tr>
                <tr>
                  <td>Due date</td>
                  <td class="num-col tabular-nums">{{ Day.format(payrollTax.due?.dueDate) }}</td>
                </tr>
              </tbody>
            </table>
          </SectionCard>
        </div>

        <p v-if="busy && !result" class="busy-note">Calculating…</p>
      </div>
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
.tab-panel,
.fields-stack,
.advanced-sections {
  display: flex;
  flex-direction: column;
  gap: var(--space-md);
}

.fields-stack,
.advanced-sections {
  gap: 12px;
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

.grid-4 {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.checks-inline {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
}

.pay-card {
  padding: 12px;
  border-radius: 6px;
  border: 1px solid var(--color-border);
  background: var(--color-surface-subtle);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.pay-card-actions {
  display: flex;
  justify-content: flex-end;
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

.meta-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
  font-size: 13px;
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
  white-space: nowrap;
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
