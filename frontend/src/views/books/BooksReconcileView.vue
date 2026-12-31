<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import PageHeader from '@/components/ui/PageHeader.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import FormLineBadge from '@/components/ui/FormLineBadge.vue';
import ProblemAlert from '@/components/ui/ProblemAlert.vue';
import { Count, Day, Money } from '@/lib/format';
import {
  activeCorporationReconciliation,
  activeCorporationTax,
  activeFiscalYear,
  activeFiscalYearId,
  currentBooks,
  reconcileDirty,
  reconcileProblem,
  reconcileResponse,
  reconcileRunning,
  runReconcile,
  type FiledReturn,
} from '@/stores/booksStore';
import { apiNames } from '@/stores/sources';

interface LineSpec {
  field: keyof FiledReturn;
  group: 'tax' | 'pools';
  badge: string;
  label: string;
  cents?: boolean;
  calculated: () => number | null | undefined;
}

const showNextOpening = ref(false);
const inputsExpanded = ref(true);

const tax = activeCorporationTax;
const rec = activeCorporationReconciliation;

const LINES: readonly LineSpec[] = [
  {
    field: 'netIncome',
    group: 'tax',
    badge: 'T2 300',
    label: 'Net income or (loss) for income tax purposes',
    calculated: () => tax.value?.netIncome,
  },
  {
    field: 'taxableIncome',
    group: 'tax',
    badge: 'T2 360',
    label: 'Taxable income',
    calculated: () => tax.value?.taxableIncome,
  },
  {
    field: 'smallBusinessDeduction',
    group: 'tax',
    badge: 'T2 430',
    label: 'Small business deduction',
    calculated: () => tax.value?.federal?.smallBusinessDeduction,
  },
  {
    field: 'federalPartITax',
    group: 'tax',
    badge: 'T2 700',
    label: 'Federal Part I tax payable',
    calculated: () => tax.value?.federal?.total,
  },
  {
    field: 'partIVTax',
    group: 'tax',
    badge: 'T2 712',
    label: 'Part IV tax payable',
    calculated: () => tax.value?.partIVTax,
  },
  {
    field: 'provincialTax',
    group: 'tax',
    badge: 'T2 760',
    label: 'Net provincial tax payable',
    calculated: () => tax.value?.provincial?.total,
  },
  {
    field: 'totalTax',
    group: 'tax',
    badge: 'T2 770',
    label: 'Total tax payable',
    calculated: () => tax.value?.totalTax,
  },
  {
    field: 'dividendRefund',
    group: 'tax',
    badge: 'T2 784',
    label: 'Dividend refund',
    calculated: () => tax.value?.dividendRefund?.total,
  },
  {
    field: 'instalmentsPaid',
    group: 'tax',
    badge: 'T2 840',
    label: 'Tax instalments paid',
    cents: true,
    calculated: () => tax.value?.payments?.instalmentsPaid,
  },
  {
    field: 'balance',
    group: 'tax',
    badge: 'T2 Balance',
    label: 'Balance due / (refund)',
    cents: true,
    calculated: () => tax.value?.payments?.balance,
  },
  {
    field: 'endingErdtoh',
    group: 'pools',
    badge: 'T2 530',
    label: 'Eligible RDTOH (before refund)',
    calculated: () => tax.value?.refundableDividendTaxOnHand?.erdtohAtEndOfYear,
  },
  {
    field: 'endingNerdtoh',
    group: 'pools',
    badge: 'T2 545',
    label: 'Non-eligible RDTOH (before refund)',
    calculated: () => tax.value?.refundableDividendTaxOnHand?.nerdtohAtEndOfYear,
  },
  {
    field: 'endingGrip',
    group: 'pools',
    badge: 'S53 590',
    label: 'Closing GRIP',
    calculated: () => tax.value?.grip?.closing,
  },
  {
    field: 'endingCda',
    group: 'pools',
    badge: 'S89 430',
    label: 'Closing CDA balance (floored at zero)',
    calculated: () => tax.value?.schedule89?.balance,
  },
  {
    field: 'endingNonCapitalLosses',
    group: 'pools',
    badge: 'S4 180',
    label: 'Closing non-capital losses',
    calculated: () => tax.value?.schedule4?.nonCapital?.closing,
  },
  {
    field: 'endingCapitalLosses',
    group: 'pools',
    badge: 'S4 280',
    label: 'Closing capital losses (full)',
    calculated: () => tax.value?.schedule4?.capital?.closing,
  },
];

const taxLines = LINES.filter((l) => l.group === 'tax');
const poolLines = LINES.filter((l) => l.group === 'pools');

const comparisonByField = computed(() => {
  const map = new Map<
    string,
    NonNullable<NonNullable<typeof rec.value>['comparisons']>[number]
  >();
  for (const c of rec.value?.comparisons ?? []) {
    if (c.field) map.set(c.field, c);
  }
  return map;
});

const warnings = computed(() => reconcileResponse.value?.warnings ?? []);

function ensureInvestmentIncome() {
  const corp = activeFiscalYear.value.corporateTaxYear;
  if (!corp.investmentIncome) {
    corp.investmentIncome = {};
  }
  return corp.investmentIncome;
}

function ensureDividendsPaid() {
  const corp = activeFiscalYear.value.corporateTaxYear;
  if (!corp.dividendsPaid) {
    corp.dividendsPaid = { eligible: 0, nonEligible: 0, capital: 0 };
  }
  return corp.dividendsPaid;
}

function ensureOpeningNotional() {
  const corp = activeFiscalYear.value.corporateTaxYear;
  if (!corp.opening) {
    corp.opening = {};
  }
  if (!corp.opening.notional) {
    corp.opening.notional = {
      grip: 0,
      eligibleRdtoh: 0,
      nonEligibleRdtoh: 0,
      cda: 0,
      cdaNetGains: 0,
      cdaLifeInsurance: 0,
      cdaCapitalDividendsReceived: 0,
      cdaCapitalDividendsPaid: 0,
    };
  }
  return corp.opening.notional;
}

function filedValue(field: keyof FiledReturn): number | null {
  const val = activeFiscalYear.value.filed[field];
  return val === undefined ? null : val;
}

function setFiledValue(field: keyof FiledReturn, val: number | null): void {
  if (val === null) {
    delete activeFiscalYear.value.filed[field];
  } else {
    activeFiscalYear.value.filed[field] = val;
  }
}

function formLabelFor(field: string, fallback: string): string {
  const cmp = comparisonByField.value.get(field);
  if (cmp?.form && cmp.line) {
    const title = apiNames.forms?.[cmp.form] ?? cmp.form;
    return `${title} ${cmp.line}`;
  }
  return fallback;
}

const nextNetCapitalLosses = computed(() => {
  const map = rec.value?.nextOpening?.netCapitalLosses;
  if (!map) return [];
  return Object.entries(map);
});

async function matchAllToCalculated(): Promise<void> {
  if (reconcileDirty.value || !tax.value) {
    await runReconcile();
  }
  if (!tax.value) return;
  for (const line of LINES) {
    const val = line.calculated();
    if (val !== null && val !== undefined) {
      activeFiscalYear.value.filed[line.field] = val;
    }
  }
  await runReconcile();
}

watch([activeFiscalYearId, () => currentBooks.value.province, () => currentBooks.value.corporationId], () => {
  void runReconcile();
});

onMounted(() => {
  if (!reconcileResponse.value && !reconcileRunning.value) {
    void runReconcile();
  }
});
</script>

<template>
  <div class="books-view">
    <PageHeader
      title="T2 Check & Balances"
      subtitle="Cross-reference your accountant's draft or filed T2 return against the engine's independent calculation."
      guide="accounting/reconcile"
    >
      <template #actions>
        <button
          type="button"
          class="btn-secondary"
          :disabled="!tax || reconcileRunning"
          @click="matchAllToCalculated"
        >
          <span class="icon icon-sm" aria-hidden="true">sync_alt</span>
          <span>Match all to calculated</span>
        </button>
        <button
          type="button"
          class="btn-primary"
          :disabled="reconcileRunning"
          @click="runReconcile"
        >
          <span class="icon icon-sm" aria-hidden="true">calculate</span>
          <span>{{ reconcileRunning ? 'Calculating…' : 'Recalculate & compare' }}</span>
        </button>
      </template>
    </PageHeader>

    <ProblemAlert :problem="reconcileProblem" />

    <div class="kpi-strip">
      <div
        class="kpi-card"
        :class="{
          'kpi-ok': rec && (rec.linesChecked ?? 0) > 0 && rec.matched,
          'kpi-err': rec && (rec.discrepancyCount ?? 0) > 0,
        }"
      >
        <div class="kpi-label">Reconciliation status</div>
        <div class="kpi-value">
          <template v-if="!rec">Not calculated</template>
          <template v-else-if="(rec.linesChecked ?? 0) === 0">No filed lines entered</template>
          <template v-else-if="rec.matched">All checked lines match</template>
          <template v-else>
            {{ Count.format(rec.discrepancyCount) }}
            {{ rec.discrepancyCount === 1 ? 'discrepancy' : 'discrepancies' }} found
          </template>
        </div>
        <div class="kpi-sub tabular-nums">
          <template v-if="rec">{{ Count.format(rec.linesChecked) }} lines checked</template>
          <template v-else>Enter filed figures below</template>
        </div>
      </div>

      <div class="kpi-card">
        <div class="kpi-header-row">
          <span class="kpi-label">Calculated total tax</span>
          <FormLineBadge :label="formLabelFor('totalTax', `${apiNames.forms?.T2 ?? 'T2'} 770`)" />
        </div>
        <div class="kpi-value mono tabular-nums">{{ Money.format(tax?.totalTax) }}</div>
        <div class="kpi-sub tabular-nums">
          Part I {{ Money.format(tax?.federal?.total) }} · Part IV {{ Money.format(tax?.partIVTax) }} · Prov.
          {{ Money.format(tax?.provincial?.total) }}
        </div>
      </div>

      <div class="kpi-card">
        <div class="kpi-header-row">
          <span class="kpi-label">Balance due / (refund)</span>
          <FormLineBadge :label="formLabelFor('balance', `${apiNames.forms?.T2 ?? 'T2'} Balance`)" />
        </div>
        <div class="kpi-value mono tabular-nums">{{ Money.format(tax?.payments?.balance, { cents: true }) }}</div>
        <div class="kpi-sub tabular-nums">
          Due {{ Day.format(tax?.payments?.balanceDue?.paymentDate) }} · Instalments
          {{ Money.format(tax?.payments?.instalmentsPaid, { cents: true }) }}
        </div>
      </div>

      <div class="kpi-card">
        <div class="kpi-header-row">
          <span class="kpi-label">Next year opening pools</span>
          <button
            type="button"
            class="link-btn"
            :disabled="!rec?.nextOpening"
            @click="showNextOpening = !showNextOpening"
          >
            {{ showNextOpening ? 'Hide' : 'View next opening' }}
          </button>
        </div>
        <div class="pools-mini tabular-nums">
          <span>ERDTOH <strong>{{ Money.format(rec?.nextOpening?.notional?.eligibleRdtoh) }}</strong></span>
          <span>NERDTOH <strong>{{ Money.format(rec?.nextOpening?.notional?.nonEligibleRdtoh) }}</strong></span>
          <span>GRIP <strong>{{ Money.format(rec?.nextOpening?.notional?.grip) }}</strong></span>
          <span>CDA <strong>{{ Money.format(rec?.nextOpening?.notional?.cda) }}</strong></span>
        </div>
      </div>
    </div>

    <div v-if="warnings.length > 0" class="warnings-banner" role="status">
      <span class="icon icon-sm" aria-hidden="true">info</span>
      <ul>
        <li v-for="(w, i) in warnings" :key="i">{{ w.message || w.code }}</li>
      </ul>
    </div>

    <SectionCard v-if="showNextOpening && rec?.nextOpening" title="Next year opening balances">
      <div class="next-opening-grid tabular-nums">
        <div><span>Taxable income</span><strong>{{ Money.format(rec.nextOpening.taxableIncome) }}</strong></div>
        <div><span>Federal tax</span><strong>{{ Money.format(rec.nextOpening.federalTax) }}</strong></div>
        <div><span>Provincial tax</span><strong>{{ Money.format(rec.nextOpening.provincialTax) }}</strong></div>
        <div><span>AAII</span><strong>{{ Money.format(rec.nextOpening.adjustedAggregateInvestmentIncome) }}</strong></div>
        <div><span>ERDTOH</span><strong>{{ Money.format(rec.nextOpening.notional?.eligibleRdtoh) }}</strong></div>
        <div><span>NERDTOH</span><strong>{{ Money.format(rec.nextOpening.notional?.nonEligibleRdtoh) }}</strong></div>
        <div><span>GRIP</span><strong>{{ Money.format(rec.nextOpening.notional?.grip) }}</strong></div>
        <div><span>CDA</span><strong>{{ Money.format(rec.nextOpening.notional?.cda) }}</strong></div>
        <div><span>Non-capital losses</span><strong>{{ Money.format(rec.nextOpening.nonCapitalLosses) }}</strong></div>
        <div>
          <span>Net capital losses</span>
          <strong v-if="nextNetCapitalLosses.length === 0">{{ Money.format(0) }}</strong>
          <strong v-else>
            {{ nextNetCapitalLosses.map(([d, amt]) => `${Day.format(d)}: ${Money.format(amt)}`).join(', ') }}
          </strong>
        </div>
        <div><span>Tax owing</span><strong>{{ Money.format(rec.nextOpening.taxOwing, { cents: true }) }}</strong></div>
      </div>
    </SectionCard>

    <div class="reconcile-layout">
      <SectionCard
        title="Standalone return inputs"
        subtitle="Independent of any Plan"
      >
        <template #actions>
          <button type="button" class="link-btn" @click="inputsExpanded = !inputsExpanded">
            {{ inputsExpanded ? 'Collapse' : 'Expand' }}
          </button>
        </template>

        <div v-if="inputsExpanded" class="inputs-stack">
          <div class="input-group">
            <h3>Fiscal period</h3>
            <div class="field-pair">
              <label>
                <span>Start date</span>
                <input v-model="activeFiscalYear.taxYearStart" type="date" class="text-input" />
              </label>
              <label>
                <span>End date</span>
                <input v-model="activeFiscalYear.taxYearEnd" type="date" class="text-input" />
              </label>
            </div>
          </div>

          <div class="input-group">
            <h3>Income & investments</h3>
            <label class="field-row">
              <span>Active business income</span>
              <MoneyInput
                :model-value="activeFiscalYear.corporateTaxYear.activeBusinessIncome"
                aria-label="Active business income"
                @update:model-value="(v) => (activeFiscalYear.corporateTaxYear.activeBusinessIncome = v ?? 0)"
              />
            </label>
            <label class="field-row">
              <span>Interest income</span>
              <MoneyInput
                :model-value="activeFiscalYear.corporateTaxYear.investmentIncome?.interest"
                aria-label="Interest income"
                @update:model-value="(v) => (ensureInvestmentIncome().interest = v ?? 0)"
              />
            </label>
            <label class="field-row">
              <span>Capital gains / (losses)</span>
              <MoneyInput
                :model-value="activeFiscalYear.corporateTaxYear.investmentIncome?.capitalGains"
                aria-label="Capital gains or losses"
                @update:model-value="(v) => (ensureInvestmentIncome().capitalGains = v ?? 0)"
              />
            </label>
            <label class="field-row">
              <span>Foreign non-business income</span>
              <MoneyInput
                :model-value="activeFiscalYear.corporateTaxYear.investmentIncome?.foreignNonBusinessIncome"
                aria-label="Foreign non-business income"
                @update:model-value="(v) => (ensureInvestmentIncome().foreignNonBusinessIncome = v ?? 0)"
              />
            </label>
          </div>

          <div class="input-group">
            <h3>Dividends paid</h3>
            <label class="field-row">
              <span>Eligible dividends</span>
              <MoneyInput
                :model-value="activeFiscalYear.corporateTaxYear.dividendsPaid?.eligible"
                aria-label="Eligible dividends paid"
                @update:model-value="(v) => (ensureDividendsPaid().eligible = v ?? 0)"
              />
            </label>
            <label class="field-row">
              <span>Non-eligible dividends</span>
              <MoneyInput
                :model-value="activeFiscalYear.corporateTaxYear.dividendsPaid?.nonEligible"
                aria-label="Non-eligible dividends paid"
                @update:model-value="(v) => (ensureDividendsPaid().nonEligible = v ?? 0)"
              />
            </label>
            <label class="field-row">
              <span>Capital dividends</span>
              <MoneyInput
                :model-value="activeFiscalYear.corporateTaxYear.dividendsPaid?.capital"
                aria-label="Capital dividends paid"
                @update:model-value="(v) => (ensureDividendsPaid().capital = v ?? 0)"
              />
            </label>
          </div>

          <div class="input-group">
            <h3>Opening notional accounts &amp; payments</h3>
            <label class="field-row">
              <span>Opening ERDTOH</span>
              <MoneyInput
                :model-value="activeFiscalYear.corporateTaxYear.opening?.notional?.eligibleRdtoh"
                aria-label="Opening ERDTOH"
                @update:model-value="(v) => (ensureOpeningNotional().eligibleRdtoh = v ?? 0)"
              />
            </label>
            <label class="field-row">
              <span>Opening NERDTOH</span>
              <MoneyInput
                :model-value="activeFiscalYear.corporateTaxYear.opening?.notional?.nonEligibleRdtoh"
                aria-label="Opening NERDTOH"
                @update:model-value="(v) => (ensureOpeningNotional().nonEligibleRdtoh = v ?? 0)"
              />
            </label>
            <label class="field-row">
              <span>Opening GRIP</span>
              <MoneyInput
                :model-value="activeFiscalYear.corporateTaxYear.opening?.notional?.grip"
                aria-label="Opening GRIP"
                @update:model-value="(v) => (ensureOpeningNotional().grip = v ?? 0)"
              />
            </label>
            <label class="field-row">
              <span>Opening CDA</span>
              <MoneyInput
                :model-value="activeFiscalYear.corporateTaxYear.opening?.notional?.cda"
                aria-label="Opening CDA"
                @update:model-value="(v) => (ensureOpeningNotional().cda = v ?? 0)"
              />
            </label>
            <label class="field-row">
              <span>Opening non-capital losses</span>
              <MoneyInput
                :model-value="activeFiscalYear.corporateTaxYear.opening?.nonCapitalLosses"
                aria-label="Opening non-capital losses"
                @update:model-value="(v) => ((activeFiscalYear.corporateTaxYear.opening ??= {}).nonCapitalLosses = v ?? 0)"
              />
            </label>
            <label class="field-row">
              <span>Actual instalments paid</span>
              <MoneyInput
                :model-value="activeFiscalYear.corporateTaxYear.actualInstalments?.payments?.[0]?.amount"
                aria-label="Actual instalments paid"
                @update:model-value="
                  (v) => {
                    activeFiscalYear.corporateTaxYear.actualInstalments =
                      v !== null && v !== undefined
                        ? { payments: [{ date: activeFiscalYear.taxYearEnd, amount: v }] }
                        : undefined;
                  }
                "
              />
            </label>
          </div>
        </div>
      </SectionCard>

      <SectionCard
        title="Line-by-line T2 comparison"
        subtitle="Leave a filed line blank to skip it. Difference = Filed − Calculated."
      >
        <table class="recon-table">
          <thead>
            <tr>
              <th>Line</th>
              <th>Description</th>
              <th class="num">Calculated</th>
              <th class="num">Filed / Draft</th>
              <th class="num">Difference</th>
            </tr>
          </thead>
          <tbody>
            <tr class="group-row">
              <td colspan="5">Tax &amp; payments (T2)</td>
            </tr>
            <tr
              v-for="line in taxLines"
              :key="line.field"
              :class="{
                'row-mismatch':
                  comparisonByField.get(line.field) && !comparisonByField.get(line.field)?.matched,
              }"
            >
              <td>
                <span class="line-code mono">{{ formLabelFor(line.field, line.badge) }}</span>
              </td>
              <td>{{ line.label }}</td>
              <td class="num mono tabular-nums">
                {{ Money.format(line.calculated(), { cents: line.cents }) }}
              </td>
              <td class="num">
                <MoneyInput
                  :model-value="filedValue(line.field)"
                  :aria-label="`Filed ${line.label}`"
                  placeholder="—"
                  @update:model-value="(v) => setFiledValue(line.field, v)"
                />
              </td>
              <td class="num mono tabular-nums">
                <span
                  v-if="comparisonByField.get(line.field)"
                  class="diff-pill"
                  :class="comparisonByField.get(line.field)?.matched ? 'diff-ok' : 'diff-err'"
                >
                  {{
                    Money.format(comparisonByField.get(line.field)?.difference, { cents: line.cents })
                  }}
                </span>
                <span v-else class="muted">—</span>
              </td>
            </tr>

            <tr class="group-row">
              <td colspan="5">Closing pools &amp; losses (T2 / S4 / S53 / S89)</td>
            </tr>
            <tr
              v-for="line in poolLines"
              :key="line.field"
              :class="{
                'row-mismatch':
                  comparisonByField.get(line.field) && !comparisonByField.get(line.field)?.matched,
              }"
            >
              <td>
                <span class="line-code mono">{{ formLabelFor(line.field, line.badge) }}</span>
              </td>
              <td>{{ line.label }}</td>
              <td class="num mono tabular-nums">
                {{ Money.format(line.calculated()) }}
              </td>
              <td class="num">
                <MoneyInput
                  :model-value="filedValue(line.field)"
                  :aria-label="`Filed ${line.label}`"
                  placeholder="—"
                  @update:model-value="(v) => setFiledValue(line.field, v)"
                />
              </td>
              <td class="num mono tabular-nums">
                <span
                  v-if="comparisonByField.get(line.field)"
                  class="diff-pill"
                  :class="comparisonByField.get(line.field)?.matched ? 'diff-ok' : 'diff-err'"
                >
                  {{ Money.format(comparisonByField.get(line.field)?.difference) }}
                </span>
                <span v-else class="muted">—</span>
              </td>
            </tr>
          </tbody>
        </table>
      </SectionCard>
    </div>
  </div>
</template>

<style scoped>
.books-view {
  display: flex;
  flex-direction: column;
  gap: var(--space-lg);
}

.kpi-strip {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--space-md);
}

.kpi-card {
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.kpi-ok {
  border-color: var(--color-success);
  background: var(--color-success-container);
}

.kpi-err {
  border-color: var(--color-error);
  background: var(--color-error-container);
}

.kpi-header-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.kpi-label {
  font-size: 12px;
  font-weight: 500;
  color: var(--color-muted);
}

.kpi-ok .kpi-label {
  color: var(--color-on-success-container);
}

.kpi-err .kpi-label {
  color: var(--color-on-error-container);
}

.kpi-value {
  font-family: var(--font-headline);
  font-size: 20px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.kpi-sub {
  font-size: 12px;
  color: var(--color-on-surface-variant);
}

.pools-mini {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 4px 10px;
  font-size: 12px;
  color: var(--color-on-surface-variant);
}

.pools-mini strong {
  font-family: var(--font-mono);
  color: var(--color-on-surface);
}

.warnings-banner {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 12px 14px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  background: var(--color-surface-subtle);
  font-size: 13px;
}

.warnings-banner ul {
  margin: 0;
  padding-left: 16px;
}

.next-opening-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 12px;
}

.next-opening-grid div {
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: 12px;
  color: var(--color-muted);
}

.next-opening-grid strong {
  font-family: var(--font-mono);
  font-size: 14px;
  color: var(--color-on-surface);
}

.reconcile-layout {
  display: grid;
  grid-template-columns: 320px minmax(0, 1fr);
  gap: var(--space-lg);
  align-items: start;
}

.inputs-stack {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.input-group {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.input-group h3 {
  margin: 0;
  font-size: 11px;
  font-weight: 600;
  text-transform: uppercase;
  letter-spacing: 0.4px;
  color: var(--color-muted);
}

.field-pair {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
}

.field-pair label,
.field-row {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
  color: var(--color-on-surface-variant);
}

.text-input {
  width: auto;
  height: auto;
  border-color: var(--color-outline);
  border-radius: var(--radius-sm);
  padding: 6px 8px;
  font-family: var(--font-mono);
  font-size: 12px;
}

.recon-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.recon-table th {
  text-align: left;
  padding: 8px 10px;
  border-bottom: 1px solid var(--color-border);
  font-size: 11px;
  font-weight: 600;
  text-transform: uppercase;
  letter-spacing: 0.4px;
  color: var(--color-muted);
}

.recon-table td {
  padding: 7px 10px;
  border-bottom: 1px solid var(--color-border);
  vertical-align: middle;
}

.recon-table .num {
  text-align: right;
}

.group-row td {
  background: var(--color-surface-subtle);
  font-size: 11px;
  font-weight: 600;
  text-transform: uppercase;
  letter-spacing: 0.4px;
  color: var(--color-on-surface-subtle);
}

.row-mismatch {
  background: var(--color-error-container);
}

.diff-pill {
  display: inline-block;
  padding: 2px 8px;
  border-radius: var(--radius-sm);
  font-weight: 600;
  font-size: 12px;
}

.diff-ok {
  background: var(--color-success-container);
  color: var(--color-on-success-container);
}

.line-code {
  display: inline-block;
  padding: 2px 6px;
  border-radius: var(--radius-sm);
  background: var(--color-surface-subtle);
  color: var(--color-on-surface-variant);
  font-size: 11px;
  font-weight: 500;
  white-space: nowrap;
}

.diff-err {
  background: var(--color-surface-card);
  border: 1px solid var(--color-error);
  color: var(--color-on-error-container);
}

.link-btn {
  border: none;
  background: transparent;
  color: var(--color-primary);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  padding: 0;
}

.mono {
  font-family: var(--font-mono);
}

.muted {
  color: var(--color-muted);
}
</style>
