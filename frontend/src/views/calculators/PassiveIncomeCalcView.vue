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
import { Money, Rate, Year, optNum } from '@/lib/format';
import { useCalculator } from '@/lib/useCalculator';
import { provinceName } from '@/stores/sources';
import type { components } from '@/api/schema';

type PassiveRequest = components['schemas']['PassiveIncomePlanner.PassiveIncomeRequest'];
type PassivePlan = components['schemas']['PassiveIncomePlanner.PassiveIncomePlan'];
type GrindLevel = NonNullable<PassivePlan['levels']>[number];
type ProvinceCode = NonNullable<PassiveRequest['province']>;

const year = ref<number>(2026);
const province = ref<ProvinceCode | ''>('');
const activeBusinessIncome = ref<number | null>(400_000);
const interest = ref<number | null>(40_000);
const eligibleDividends = ref<number | null>(25_000);
const nonEligibleDividends = ref<number | null>(null);
const capitalGains = ref<number | null>(20_000);

// Tier 3 advanced statutory inputs
const taxableCapital = ref<number | null>(null);
const foreignNonBusinessIncome = ref<number | null>(null);
const foreignNonBusinessTaxPaid = ref<number | null>(null);
const rentalIncome = ref<number | null>(null);
const expenses = ref<number | null>(null);
const lifeInsurancePolicyIncome = ref<number | null>(null);
const activeAssetCapitalGains = ref<number | null>(null);
const giftedSecuritiesCapitalGains = ref<number | null>(null);
const mealsAndEntertainment = ref<number | null>(null);
const portfolioBalance = ref<number | null>(null);
const yieldInterest = ref<number | null>(null);
const yieldEligibleDiv = ref<number | null>(null);
const yieldNonEligibleDiv = ref<number | null>(null);
const yieldCapitalGains = ref<number | null>(null);
const yieldForeignIncome = ref<number | null>(null);
const yieldForeignTax = ref<number | null>(null);
const shareholderEligibleRate = ref<number | null>(null);
const shareholderNonEligibleRate = ref<number | null>(null);

const { years, defaultProvince, result, problem, busy } = useCalculator<PassiveRequest, PassivePlan>(
  '/api/v1/corporate/tax/passive-income',
  () => {
    const eligDiv = optNum(eligibleDividends.value);
    const nonEligDiv = optNum(nonEligibleDividends.value);
    const dividendsReceived =
      eligDiv !== undefined || nonEligDiv !== undefined
        ? [
            {
              fromCorporationId: 'portfolio',
              dividends: {
                eligible: eligDiv ?? 0,
                nonEligible: nonEligDiv ?? 0,
              },
            },
          ]
        : undefined;
    const pBal = optNum(portfolioBalance.value);
    const portfolio =
      pBal !== undefined
        ? {
            balance: pBal,
            yields: {
              interestRate: optNum(yieldInterest.value),
              eligibleDividendRate: optNum(yieldEligibleDiv.value),
              nonEligibleDividendRate: optNum(yieldNonEligibleDiv.value),
              capitalGainsRate: optNum(yieldCapitalGains.value),
              foreignIncomeRate: optNum(yieldForeignIncome.value),
              foreignTaxRate: optNum(yieldForeignTax.value),
            },
          }
        : undefined;
    const shElig = optNum(shareholderEligibleRate.value);
    const shNonElig = optNum(shareholderNonEligibleRate.value);
    const shareholderRates =
      shElig !== undefined && shNonElig !== undefined
        ? { eligibleDividendRate: shElig, nonEligibleDividendRate: shNonElig }
        : undefined;
    return {
      year: year.value,
      province: (province.value || undefined) as ProvinceCode | undefined,
      activeBusinessIncome: optNum(activeBusinessIncome.value) ?? 0,
      taxableCapital: optNum(taxableCapital.value),
      investmentIncome: {
        interest: optNum(interest.value),
        capitalGains: optNum(capitalGains.value),
        foreignNonBusinessIncome: optNum(foreignNonBusinessIncome.value),
        foreignNonBusinessTaxPaid: optNum(foreignNonBusinessTaxPaid.value),
        rentalIncome: optNum(rentalIncome.value),
        expenses: optNum(expenses.value),
        lifeInsurancePolicyIncome: optNum(lifeInsurancePolicyIncome.value),
        activeAssetCapitalGains: optNum(activeAssetCapitalGains.value),
        giftedSecuritiesCapitalGains: optNum(giftedSecuritiesCapitalGains.value),
        mealsAndEntertainment: optNum(mealsAndEntertainment.value),
      },
      dividendsReceived,
      portfolio,
      shareholderRates,
    };
  },
  [
    year,
    province,
    activeBusinessIncome,
    interest,
    eligibleDividends,
    nonEligibleDividends,
    capitalGains,
    taxableCapital,
    foreignNonBusinessIncome,
    foreignNonBusinessTaxPaid,
    rentalIncome,
    expenses,
    lifeInsurancePolicyIncome,
    activeAssetCapitalGains,
    giftedSecuritiesCapitalGains,
    mealsAndEntertainment,
    portfolioBalance,
    yieldInterest,
    yieldEligibleDiv,
    yieldNonEligibleDiv,
    yieldCapitalGains,
    yieldForeignIncome,
    yieldForeignTax,
    shareholderEligibleRate,
    shareholderNonEligibleRate,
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

const summarySubtitle = computed(() => {
  const parts: string[] = [];
  const name = provinceName(result.value?.province ?? activeProvince.value);
  if (name) {
    parts.push(name);
  }
  parts.push(`Limit year ${Year.format(result.value?.businessLimitYear)}`);
  return parts.join(' · ');
});

const s7 = computed(() => result.value?.schedule7 ?? null);
const bl = computed(() => result.value?.businessLimit ?? null);
const levels = computed(() => result.value?.levels ?? []);
const warnings = computed(() => result.value?.warnings ?? []);

const formatMoneyCell = (v: unknown): string => Money.format(typeof v === 'number' ? v : undefined);

const grindLevelColumns: DataTableColumn<GrindLevel>[] = [
  {
    key: 'aaii',
    label: 'AAII',
    align: 'right',
    value: (lvl) => lvl.adjustedAggregateInvestmentIncome,
    format: formatMoneyCell,
  },
  {
    key: 'businessLimit',
    label: 'Business limit',
    align: 'right',
    value: (lvl) => lvl.businessLimit,
    format: formatMoneyCell,
  },
  {
    key: 'passiveIncomeReduction',
    label: 'Reduction',
    align: 'right',
    value: (lvl) => lvl.passiveIncomeReduction,
    format: formatMoneyCell,
  },
  {
    key: 'smallBusinessIncome',
    label: 'SBD income',
    align: 'right',
    value: (lvl) => lvl.smallBusinessIncome,
    format: formatMoneyCell,
  },
  {
    key: 'fullRateTaxableIncome',
    label: 'Full-rate income',
    align: 'right',
    value: (lvl) => lvl.fullRateTaxableIncome,
    format: formatMoneyCell,
  },
  {
    key: 'extraTax',
    label: 'Extra tax',
    align: 'right',
    value: (lvl) => lvl.extraTax,
    format: formatMoneyCell,
  },
  {
    key: 'gripAdded',
    label: 'GRIP added',
    align: 'right',
    value: (lvl) => lvl.gripAdded,
    format: formatMoneyCell,
  },
];
</script>

<template>
  <div class="calc-view">
    <PageHeader
      title="Passive Income"
      subtitle="Adjusted aggregate investment income (AAII) and small business limit reduction"
      guide="passive"
    />
    <ProblemAlert :problem="problem" />

    <div class="calc-layout">
      <div class="calc-inputs">
        <SectionCard title="Corporate income inputs">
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
                  <FormLineBadge operation="corporate-tax-passive-income" path="province" />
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
                <span>Active business income (next year)</span>
                <FormLineBadge operation="corporate-tax-passive-income" path="activeBusinessIncome" />
              </span>
              <MoneyInput v-model="activeBusinessIncome" placeholder="$400,000" />
            </label>
            <label class="field">
              <span class="field-label">
                <span>Interest income</span>
                <FormLineBadge operation="corporate-tax-passive-income" path="investmentIncome.interest" />
              </span>
              <MoneyInput v-model="interest" placeholder="$0" />
            </label>
            <label class="field">
              <span class="field-label">
                <span>Eligible portfolio dividends</span>
                <FormLineBadge operation="corporate-tax-passive-income" path="dividendsReceived[].dividends.eligible" />
              </span>
              <MoneyInput v-model="eligibleDividends" placeholder="$0" />
            </label>
            <label class="field">
              <span class="field-label">
                <span>Non-eligible portfolio dividends</span>
                <FormLineBadge operation="corporate-tax-passive-income" path="dividendsReceived[].dividends.nonEligible" />
              </span>
              <MoneyInput v-model="nonEligibleDividends" placeholder="$0" />
            </label>
            <label class="field">
              <span class="field-label">
                <span>Capital gains (total)</span>
                <FormLineBadge operation="corporate-tax-passive-income" path="investmentIncome.capitalGains" />
              </span>
              <MoneyInput v-model="capitalGains" placeholder="$0" />
            </label>
          </div>

          <AdvancedToggle label="Advanced statutory inputs">
            <div class="advanced-sections">
              <label class="field">
                <span class="field-label">
                  <span>Taxable capital employed in Canada</span>
                  <FormLineBadge operation="corporate-tax-passive-income" path="taxableCapital" />
                </span>
                <MoneyInput v-model="taxableCapital" placeholder="$0" />
              </label>

              <div class="adv-group">
                <h3 class="adv-heading">Other investment income &amp; expenses</h3>
                <div class="grid-2">
                  <label class="field">
                    <span class="field-label">
                      <span>Foreign income</span>
                      <FormLineBadge operation="corporate-tax-passive-income" path="investmentIncome.foreignNonBusinessIncome" />
                    </span>
                    <MoneyInput v-model="foreignNonBusinessIncome" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">
                      <span>Foreign tax paid</span>
                      <FormLineBadge operation="corporate-tax-passive-income" path="investmentIncome.foreignNonBusinessTaxPaid" />
                    </span>
                    <MoneyInput v-model="foreignNonBusinessTaxPaid" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">Net rental income</span>
                    <MoneyInput v-model="rentalIncome" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">Investment expenses</span>
                    <MoneyInput v-model="expenses" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">
                      <span>Life insurance policy income</span>
                      <FormLineBadge operation="corporate-tax-passive-income" path="investmentIncome.lifeInsurancePolicyIncome" />
                    </span>
                    <MoneyInput v-model="lifeInsurancePolicyIncome" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">
                      <span>Active asset capital gains</span>
                      <FormLineBadge operation="corporate-tax-passive-income" path="investmentIncome.activeAssetCapitalGains" />
                    </span>
                    <MoneyInput v-model="activeAssetCapitalGains" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">
                      <span>Gifted securities capital gains</span>
                      <FormLineBadge operation="corporate-tax-passive-income" path="investmentIncome.giftedSecuritiesCapitalGains" />
                    </span>
                    <MoneyInput v-model="giftedSecuritiesCapitalGains" placeholder="$0" />
                  </label>
                  <label class="field">
                    <span class="field-label">
                      <span>Meals &amp; entertainment</span>
                      <FormLineBadge operation="corporate-tax-passive-income" path="investmentIncome.mealsAndEntertainment" />
                    </span>
                    <MoneyInput v-model="mealsAndEntertainment" placeholder="$0" />
                  </label>
                </div>
              </div>

              <div class="adv-group">
                <h3 class="adv-heading">Portfolio sizing</h3>
                <label class="field">
                  <span class="field-label">Portfolio balance</span>
                  <MoneyInput v-model="portfolioBalance" placeholder="Optional" />
                </label>
                <div class="grid-2">
                  <label class="field">
                    <span class="field-label">Interest yield</span>
                    <RateInput v-model="yieldInterest" placeholder="0" />
                  </label>
                  <label class="field">
                    <span class="field-label">Eligible div. yield</span>
                    <RateInput v-model="yieldEligibleDiv" placeholder="0" />
                  </label>
                  <label class="field">
                    <span class="field-label">Non-eligible div. yield</span>
                    <RateInput v-model="yieldNonEligibleDiv" placeholder="0" />
                  </label>
                  <label class="field">
                    <span class="field-label">Realized gain yield</span>
                    <RateInput v-model="yieldCapitalGains" placeholder="0" />
                  </label>
                  <label class="field">
                    <span class="field-label">Foreign income yield</span>
                    <RateInput v-model="yieldForeignIncome" placeholder="0" />
                  </label>
                  <label class="field">
                    <span class="field-label">Foreign tax yield</span>
                    <RateInput v-model="yieldForeignTax" placeholder="0" />
                  </label>
                </div>
              </div>

              <div class="adv-group">
                <h3 class="adv-heading">Shareholder dividend tax rates</h3>
                <div class="grid-2">
                  <label class="field">
                    <span class="field-label">Eligible dividend rate</span>
                    <RateInput v-model="shareholderEligibleRate" placeholder="Optional" />
                  </label>
                  <label class="field">
                    <span class="field-label">Non-eligible dividend rate</span>
                    <RateInput v-model="shareholderNonEligibleRate" placeholder="Optional" />
                  </label>
                </div>
              </div>
            </div>
          </AdvancedToggle>
        </SectionCard>
      </div>

      <div id="piResults" class="calc-summary">
        <div class="kpi-grid-2">
          <div class="kpi-tile">
            <span class="kpi-label">Adjusted aggregate investment income (AAII)</span>
            <span class="kpi-value tabular-nums">{{ Money.format(s7?.adjustedAggregateInvestmentIncome) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Reduced business limit</span>
            <span class="kpi-value tabular-nums">{{ Money.format(bl?.reducedBusinessLimit) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Passive income reduction</span>
            <span class="kpi-value tabular-nums">{{ Money.format(bl?.passiveIncomeReduction) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Extra corporate tax from grind</span>
            <span class="kpi-value tabular-nums">{{ Money.format(result?.extraTax) }}</span>
          </div>
        </div>

        <SectionCard v-if="warnings.length > 0" title="Warnings">
          <ul class="warning-list">
            <li v-for="(w, i) in warnings" :key="`${w.code ?? 'warn'}-${i}`">{{ w.message ?? w.code }}</li>
          </ul>
        </SectionCard>

        <SectionCard
          v-if="result"
          title="Business limit & grind summary"
          :subtitle="summarySubtitle"
        >
          <table class="summary-table">
            <tbody>
              <tr>
                <td>Threshold <FormLineBadge operation="corporate-tax-passive-income" side="response" path="threshold" /></td>
                <td class="num-col tabular-nums">{{ Money.format(result.threshold) }}</td>
              </tr>
              <tr>
                <td>Headroom remaining</td>
                <td class="num-col tabular-nums">{{ Money.format(result.headroom) }}</td>
              </tr>
              <tr>
                <td>Eliminated at</td>
                <td class="num-col tabular-nums">{{ Money.format(result.eliminatedAt) }}</td>
              </tr>
              <tr>
                <td>Business limit <FormLineBadge operation="corporate-tax-passive-income" side="response" path="businessLimit.businessLimit" /></td>
                <td class="num-col tabular-nums">{{ Money.format(bl?.businessLimit) }}</td>
              </tr>
              <tr>
                <td>Taxable capital reduction <FormLineBadge operation="corporate-tax-passive-income" side="response" path="businessLimit.taxableCapitalReduction" /></td>
                <td class="num-col tabular-nums">{{ Money.format(bl?.taxableCapitalReduction) }}</td>
              </tr>
              <tr>
                <td>Passive income reduction <FormLineBadge operation="corporate-tax-passive-income" side="response" path="businessLimit.passiveIncomeReduction" /></td>
                <td class="num-col tabular-nums">{{ Money.format(bl?.passiveIncomeReduction) }}</td>
              </tr>
              <tr class="total-row">
                <td>Reduced business limit <FormLineBadge operation="corporate-tax-passive-income" side="response" path="businessLimit.reducedBusinessLimit" /></td>
                <td class="num-col tabular-nums">{{ Money.format(bl?.reducedBusinessLimit) }}</td>
              </tr>
              <tr>
                <td>Marginal cost</td>
                <td class="num-col tabular-nums">{{ Money.format(result.marginalCost) }}</td>
              </tr>
              <tr>
                <td>Extra tax after personal tax</td>
                <td class="num-col tabular-nums">{{ Money.format(result.extraTaxAfterPersonalTax) }}</td>
              </tr>
              <tr>
                <td>Marginal cost after personal tax</td>
                <td class="num-col tabular-nums">{{ Money.format(result.marginalCostAfterPersonalTax) }}</td>
              </tr>
            </tbody>
          </table>
        </SectionCard>

        <SectionCard v-if="s7" title="T2 Schedule 7">
          <table class="summary-table">
            <tbody>
              <tr>
                <td>Taxable capital gains <FormLineBadge operation="corporate-tax-passive-income" side="response" path="schedule7.taxableCapitalGains" /></td>
                <td class="num-col tabular-nums">{{ Money.format(s7.taxableCapitalGains) }}</td>
              </tr>
              <tr>
                <td>Allowable capital losses <FormLineBadge operation="corporate-tax-passive-income" side="response" path="schedule7.allowableCapitalLosses" /></td>
                <td class="num-col tabular-nums">{{ Money.format(s7.allowableCapitalLosses) }}</td>
              </tr>
              <tr>
                <td>Property income <FormLineBadge operation="corporate-tax-passive-income" side="response" path="schedule7.propertyIncome" /></td>
                <td class="num-col tabular-nums">{{ Money.format(s7.propertyIncome) }}</td>
              </tr>
              <tr>
                <td>Aggregate investment income <FormLineBadge operation="corporate-tax-passive-income" side="response" path="schedule7.aggregateInvestmentIncome" /></td>
                <td class="num-col tabular-nums">{{ Money.format(s7.aggregateInvestmentIncome) }}</td>
              </tr>
              <tr>
                <td>Connected dividends <FormLineBadge operation="corporate-tax-passive-income" side="response" path="schedule7.connectedDividends" /></td>
                <td class="num-col tabular-nums">{{ Money.format(s7.connectedDividends) }}</td>
              </tr>
              <tr class="total-row">
                <td>Adjusted AII <FormLineBadge operation="corporate-tax-passive-income" side="response" path="schedule7.adjustedAggregateInvestmentIncome" /></td>
                <td class="num-col tabular-nums">{{ Money.format(s7.adjustedAggregateInvestmentIncome) }}</td>
              </tr>
            </tbody>
          </table>
        </SectionCard>

        <SectionCard v-if="result?.portfolio" title="Portfolio size thresholds">
          <table class="summary-table">
            <tbody>
              <tr>
                <td>AAII income rate</td>
                <td class="num-col tabular-nums">{{ Rate.format(result.portfolio.incomeRate) }}</td>
              </tr>
              <tr>
                <td>Balance at threshold</td>
                <td class="num-col tabular-nums">{{ Money.format(result.portfolio.balanceAtThreshold) }}</td>
              </tr>
              <tr>
                <td>Balance at elimination</td>
                <td class="num-col tabular-nums">{{ Money.format(result.portfolio.balanceAtElimination) }}</td>
              </tr>
            </tbody>
          </table>
        </SectionCard>

        <SectionCard v-if="levels.length > 0" title="Grind levels" subtitle="Passive income impact across the reduction range">
          <DataTable
            :columns="grindLevelColumns"
            :rows="levels"
            :row-key="(lvl, idx) => `${lvl.adjustedAggregateInvestmentIncome ?? 0}-${idx}`"
            :row-class="(lvl) => (lvl.current ? 'current-row' : undefined)"
            csv-name="passive-income-grind-levels"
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
  grid-template-columns: minmax(340px, 42%) minmax(0, 58%);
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
  white-space: nowrap;
}

:deep(.current-row) {
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
  font-weight: 500;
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
