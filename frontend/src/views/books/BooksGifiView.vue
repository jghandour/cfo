<script setup lang="ts">
import { computed, onMounted, onUnmounted, watch } from 'vue';
import PageHeader from '@/components/ui/PageHeader.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import FormLineBadge from '@/components/ui/FormLineBadge.vue';
import ProblemAlert from '@/components/ui/ProblemAlert.vue';
import { Money } from '@/lib/format';
import { downloadCsv } from '@/lib/csv';
import {
  activeFiscalYear,
  activeFiscalYearId,
  gifiDirty,
  gifiProblem,
  gifiResponse,
  gifiRunning,
  runGifi,
} from '@/stores/booksStore';
import { apiNames } from '@/stores/sources';

type GifiSectionKey = 'assets' | 'liabilities' | 'equity' | 'revenue' | 'expenses' | 'incomeTaxes';

let debounceTimer: ReturnType<typeof setTimeout> | null = null;

function scheduleGifi(): void {
  if (debounceTimer) clearTimeout(debounceTimer);
  debounceTimer = setTimeout(() => {
    debounceTimer = null;
    void runGifi();
  }, 300);
}

onUnmounted(() => {
  if (debounceTimer) clearTimeout(debounceTimer);
});

const s100 = computed(() => gifiResponse.value?.schedule100 ?? null);
const s125 = computed(() => gifiResponse.value?.schedule125 ?? null);
const s1 = computed(() => gifiResponse.value?.schedule1Reconciliation ?? null);

const s100Badge = computed(() => {
  const form = s100.value?.form;
  return form ? (apiNames.forms?.[form] ?? form) : (apiNames.forms?.T2_SCHEDULE_100 ?? 'Schedule 100');
});

const s125Badge = computed(() => {
  const form = s125.value?.form;
  return form ? (apiNames.forms?.[form] ?? form) : (apiNames.forms?.T2_SCHEDULE_125 ?? 'Schedule 125');
});

const roundingCandidates = computed(() => {
  const fy = activeFiscalYear.value.gifi;
  const seen = new Set<string>();
  const out: { code: string; label: string }[] = [];
  for (const list of [fy.equity, fy.liabilities, fy.assets]) {
    for (const line of list) {
      const code = line.code?.trim();
      if (code && !seen.has(code)) {
        seen.add(code);
        const name = fy.lineLabels[code];
        out.push({ code, label: name ? `${code} — ${name}` : code });
      }
    }
  }
  return out;
});

function isFirstOccurrence(section: GifiSectionKey, index: number, code: string | undefined): boolean {
  const trimmed = code?.trim();
  if (!trimmed) return true;
  const list = activeFiscalYear.value.gifi[section];
  return list.findIndex((l) => l.code?.trim() === trimmed) === index;
}

function gifiAmountFor(section: GifiSectionKey, code: string | undefined): number | undefined {
  const trimmed = code?.trim();
  if (!trimmed) return undefined;
  const list =
    section === 'assets'
      ? s100.value?.assets
      : section === 'liabilities'
        ? s100.value?.liabilities
        : section === 'equity'
          ? s100.value?.equity
          : section === 'revenue'
            ? s125.value?.revenue
            : section === 'expenses'
              ? s125.value?.expenses
              : s125.value?.incomeTaxes;
  return list?.find((l) => l.code === trimmed)?.gifiAmount;
}

function addLine(section: GifiSectionKey): void {
  activeFiscalYear.value.gifi[section].push({ code: '', amount: 0 });
}

function removeLine(section: GifiSectionKey, index: number): void {
  const fy = activeFiscalYear.value.gifi;
  const removedCode = fy[section][index]?.code?.trim();
  fy[section].splice(index, 1);
  if (removedCode && fy.roundingLine === removedCode) {
    const nextCandidate = roundingCandidates.value[0]?.code ?? '';
    fy.roundingLine = nextCandidate;
  }
}

function lineLabel(code: string | undefined): string {
  const trimmed = code?.trim();
  if (!trimmed) return '';
  return activeFiscalYear.value.gifi.lineLabels[trimmed] ?? '';
}

function setLineLabel(code: string | undefined, value: string): void {
  const trimmed = code?.trim();
  if (!trimmed) return;
  activeFiscalYear.value.gifi.lineLabels[trimmed] = value;
}

function exportCsv(): void {
  const rows: (string | number)[][] = [];
  const pushSection = (
    schedule: string,
    section: string,
    lines: readonly { code?: string; bookAmount?: number; gifiAmount?: number }[] | undefined,
  ) => {
    for (const l of lines ?? []) {
      rows.push([
        schedule,
        section,
        l.code ?? '',
        lineLabel(l.code),
        l.bookAmount ?? '',
        l.gifiAmount ?? '',
      ]);
    }
  };
  pushSection('S100', 'Assets', s100.value?.assets);
  if (s100.value?.totalAssets !== undefined) {
    rows.push(['S100', 'Total', '2599', 'Total assets', '', s100.value.totalAssets]);
  }
  pushSection('S100', 'Liabilities', s100.value?.liabilities);
  if (s100.value?.totalLiabilities !== undefined) {
    rows.push(['S100', 'Total', '3499', 'Total liabilities', '', s100.value.totalLiabilities]);
  }
  pushSection('S100', 'Equity', s100.value?.equity);
  if (s100.value?.totalEquity !== undefined) {
    rows.push(['S100', 'Total', '3620', 'Total shareholder equity', '', s100.value.totalEquity]);
  }
  if (s100.value?.totalLiabilitiesAndEquity !== undefined) {
    rows.push(['S100', 'Total', '3640', 'Total liabilities & shareholder equity', '', s100.value.totalLiabilitiesAndEquity]);
  }
  pushSection('S125', 'Revenue', s125.value?.revenue);
  if (s125.value?.totalRevenue !== undefined) {
    rows.push(['S125', 'Total', '8299', 'Total revenue', '', s125.value.totalRevenue]);
  }
  pushSection('S125', 'Expenses', s125.value?.expenses);
  if (s125.value?.totalExpenses !== undefined) {
    rows.push(['S125', 'Total', '9368', 'Total expenses', '', s125.value.totalExpenses]);
  }
  if (s125.value?.netIncomeBeforeTaxes !== undefined) {
    rows.push(['S125', 'Total', '9970', 'Net income / (loss) before taxes', '', s125.value.netIncomeBeforeTaxes]);
  }
  pushSection('S125', 'Income Taxes', s125.value?.incomeTaxes);
  if (s125.value?.netIncome !== undefined) {
    rows.push(['S125', 'Total', '9999', 'Net income / (loss)', '', s125.value.netIncome]);
  }
  if (s1.value) {
    rows.push([
      'S1',
      'Reconciliation',
      'Line A',
      s1.value.matched ? 'Matched' : 'Difference',
      s1.value.schedule1LineA ?? '',
      s1.value.difference ?? '',
    ]);
  }
  downloadCsv(
    `gifi-${activeFiscalYear.value.year}.csv`,
    ['Schedule', 'Section', 'GIFI Code', 'Account', 'Book Amount', 'GIFI Whole $'],
    rows,
  );
}

watch(activeFiscalYearId, () => {
  void runGifi();
});

onMounted(() => {
  if (!gifiResponse.value && !gifiRunning.value) {
    void runGifi();
  }
});
</script>

<template>
  <div class="books-view">
    <PageHeader
      title="GIFI Statements"
      subtitle="Cent-exact book balances mapped to CRA whole-dollar Schedule 100 and Schedule 125."
      guide="accounting/gifi"
    >
      <template #actions>
        <button type="button" class="btn-secondary" :disabled="!gifiResponse" @click="exportCsv">
          <span class="icon icon-sm" aria-hidden="true">download</span>
          <span>Export GIFI CSV</span>
        </button>
        <button type="button" class="btn-primary" :disabled="gifiRunning" @click="runGifi">
          <span class="icon icon-sm" aria-hidden="true">balance</span>
          <span>{{ gifiRunning ? 'Generating…' : 'Generate GIFI' }}</span>
        </button>
      </template>
    </PageHeader>

    <ProblemAlert :problem="gifiProblem" />

    <div class="toolbar-card">
      <div
        class="balance-status"
        :class="gifiProblem ? 'status-err' : s100 && !gifiDirty ? 'status-ok' : ''"
      >
        <span class="icon icon-sm" aria-hidden="true">
          {{ gifiProblem ? 'error_outline' : s100 && !gifiDirty ? 'check_circle' : 'info' }}
        </span>
        <span>
          <template v-if="gifiProblem">Books out of balance or invalid</template>
          <template v-else-if="s100 && gifiDirty">Edits pending — click Generate GIFI to update</template>
          <template v-else-if="s100">
            Schedule 100 balanced (2599 = 3640: {{ Money.format(s100.totalAssets) }})
          </template>
          <template v-else>Ready to generate</template>
        </span>
      </div>

      <label class="toolbar-field">
        <span>Rounding line</span>
        <select v-model="activeFiscalYear.gifi.roundingLine" class="ctrl" @change="runGifi">
          <option v-for="opt in roundingCandidates" :key="opt.code" :value="opt.code">
            {{ opt.label }}
          </option>
        </select>
      </label>

      <label class="toolbar-field">
        <span>T2 Schedule 1 line A (optional)</span>
        <MoneyInput
          :model-value="activeFiscalYear.gifi.schedule1LineA"
          aria-label="T2 Schedule 1 line A"
          placeholder="—"
          @update:model-value="
            (v) => {
              activeFiscalYear.gifi.schedule1LineA = v;
              scheduleGifi();
            }
          "
        />
      </label>
    </div>

    <div class="statements-grid">
      <SectionCard title="Schedule 100 — Balance sheet" subtitle="Whole-dollar CRA GIFI">
        <template #actions>
          <FormLineBadge :label="s100Badge" />
        </template>

        <table class="gifi-table">
          <thead>
            <tr>
              <th>Code</th>
              <th>Account</th>
              <th class="num">Book amount</th>
              <th class="num">GIFI ($)</th>
              <th />
            </tr>
          </thead>
          <tbody>
            <tr class="group-row">
              <td colspan="4">Assets</td>
              <td class="num">
                <button type="button" class="link-btn" @click="addLine('assets')">Add asset line</button>
              </td>
            </tr>
            <tr v-for="(line, i) in activeFiscalYear.gifi.assets" :key="`a-${i}`">
              <td>
                <input
                  v-model="line.code"
                  class="code-input mono"
                  placeholder="1001"
                  aria-label="Asset GIFI code"
                />
              </td>
              <td>
                <input
                  :value="lineLabel(line.code)"
                  class="label-input"
                  aria-label="Asset account name"
                  placeholder="Account name"
                  @input="setLineLabel(line.code, ($event.target as HTMLInputElement).value)"
                />
              </td>
              <td class="num">
                <MoneyInput
                  :model-value="line.amount"
                  aria-label="Asset book amount"
                  @update:model-value="(v) => (line.amount = v ?? 0)"
                />
              </td>
              <td class="num mono tabular-nums">
                <template v-if="isFirstOccurrence('assets', i, line.code)">
                  <span
                    v-if="s100?.roundingLineApplied && s100.roundingLineApplied === line.code?.trim()"
                    class="plug-pill"
                  >
                    Rounding {{ Money.format(s100.roundingAdjustment) }}
                  </span>
                  {{ Money.format(gifiAmountFor('assets', line.code)) }}
                </template>
                <span v-else class="merged-note">Merged above</span>
              </td>
              <td class="num">
                <button
                  type="button"
                  class="icon-remove"
                  aria-label="Remove asset line"
                  @click="removeLine('assets', i)"
                >
                  <span class="icon icon-xs" aria-hidden="true">delete</span>
                </button>
              </td>
            </tr>
            <tr class="total-row">
              <td class="mono">2599</td>
              <td colspan="2">Total assets</td>
              <td class="num mono tabular-nums">{{ Money.format(s100?.totalAssets) }}</td>
              <td />
            </tr>

            <tr class="group-row">
              <td colspan="4">Liabilities</td>
              <td class="num">
                <button type="button" class="link-btn" @click="addLine('liabilities')">Add liability line</button>
              </td>
            </tr>
            <tr v-for="(line, i) in activeFiscalYear.gifi.liabilities" :key="`l-${i}`">
              <td>
                <input
                  v-model="line.code"
                  class="code-input mono"
                  placeholder="2620"
                  aria-label="Liability GIFI code"
                />
              </td>
              <td>
                <input
                  :value="lineLabel(line.code)"
                  class="label-input"
                  aria-label="Liability account name"
                  placeholder="Account name"
                  @input="setLineLabel(line.code, ($event.target as HTMLInputElement).value)"
                />
              </td>
              <td class="num">
                <MoneyInput
                  :model-value="line.amount"
                  aria-label="Liability book amount"
                  @update:model-value="(v) => (line.amount = v ?? 0)"
                />
              </td>
              <td class="num mono tabular-nums">
                <template v-if="isFirstOccurrence('liabilities', i, line.code)">
                  <span
                    v-if="s100?.roundingLineApplied && s100.roundingLineApplied === line.code?.trim()"
                    class="plug-pill"
                  >
                    Rounding {{ Money.format(s100.roundingAdjustment) }}
                  </span>
                  {{ Money.format(gifiAmountFor('liabilities', line.code)) }}
                </template>
                <span v-else class="merged-note">Merged above</span>
              </td>
              <td class="num">
                <button
                  type="button"
                  class="icon-remove"
                  aria-label="Remove liability line"
                  @click="removeLine('liabilities', i)"
                >
                  <span class="icon icon-xs" aria-hidden="true">delete</span>
                </button>
              </td>
            </tr>
            <tr class="subtotal-row">
              <td class="mono">3499</td>
              <td colspan="2">Total liabilities</td>
              <td class="num mono tabular-nums">{{ Money.format(s100?.totalLiabilities) }}</td>
              <td />
            </tr>

            <tr class="group-row">
              <td colspan="4">Shareholder equity</td>
              <td class="num">
                <button type="button" class="link-btn" @click="addLine('equity')">Add equity line</button>
              </td>
            </tr>
            <tr v-for="(line, i) in activeFiscalYear.gifi.equity" :key="`e-${i}`">
              <td>
                <input
                  v-model="line.code"
                  class="code-input mono"
                  placeholder="3600"
                  aria-label="Equity GIFI code"
                />
              </td>
              <td>
                <input
                  :value="lineLabel(line.code)"
                  class="label-input"
                  aria-label="Equity account name"
                  placeholder="Account name"
                  @input="setLineLabel(line.code, ($event.target as HTMLInputElement).value)"
                />
              </td>
              <td class="num">
                <MoneyInput
                  :model-value="line.amount"
                  aria-label="Equity book amount"
                  @update:model-value="(v) => (line.amount = v ?? 0)"
                />
              </td>
              <td class="num mono tabular-nums">
                <template v-if="isFirstOccurrence('equity', i, line.code)">
                  <span
                    v-if="s100?.roundingLineApplied && s100.roundingLineApplied === line.code?.trim()"
                    class="plug-pill"
                  >
                    Rounding {{ Money.format(s100.roundingAdjustment) }}
                  </span>
                  {{ Money.format(gifiAmountFor('equity', line.code)) }}
                </template>
                <span v-else class="merged-note">Merged above</span>
              </td>
              <td class="num">
                <button
                  type="button"
                  class="icon-remove"
                  aria-label="Remove equity line"
                  @click="removeLine('equity', i)"
                >
                  <span class="icon icon-xs" aria-hidden="true">delete</span>
                </button>
              </td>
            </tr>
            <tr class="subtotal-row">
              <td class="mono">3620</td>
              <td colspan="2">Total shareholder equity</td>
              <td class="num mono tabular-nums">{{ Money.format(s100?.totalEquity) }}</td>
              <td />
            </tr>
            <tr class="total-row">
              <td class="mono">3640</td>
              <td colspan="2">Total liabilities &amp; shareholder equity</td>
              <td class="num mono tabular-nums">{{ Money.format(s100?.totalLiabilitiesAndEquity) }}</td>
              <td />
            </tr>
          </tbody>
        </table>
      </SectionCard>

      <SectionCard title="Schedule 125 — Income statement" subtitle="Whole-dollar CRA GIFI">
        <template #actions>
          <FormLineBadge :label="s125Badge" />
        </template>

        <table class="gifi-table">
          <thead>
            <tr>
              <th>Code</th>
              <th>Account</th>
              <th class="num">Book amount</th>
              <th class="num">GIFI ($)</th>
              <th />
            </tr>
          </thead>
          <tbody>
            <tr class="group-row">
              <td colspan="4">Revenue</td>
              <td class="num">
                <button type="button" class="link-btn" @click="addLine('revenue')">Add revenue line</button>
              </td>
            </tr>
            <tr v-for="(line, i) in activeFiscalYear.gifi.revenue" :key="`r-${i}`">
              <td>
                <input
                  v-model="line.code"
                  class="code-input mono"
                  placeholder="8090"
                  aria-label="Revenue GIFI code"
                />
              </td>
              <td>
                <input
                  :value="lineLabel(line.code)"
                  class="label-input"
                  aria-label="Revenue account name"
                  placeholder="Account name"
                  @input="setLineLabel(line.code, ($event.target as HTMLInputElement).value)"
                />
              </td>
              <td class="num">
                <MoneyInput
                  :model-value="line.amount"
                  aria-label="Revenue book amount"
                  @update:model-value="(v) => (line.amount = v ?? 0)"
                />
              </td>
              <td class="num mono tabular-nums">
                <template v-if="isFirstOccurrence('revenue', i, line.code)">
                  {{ Money.format(gifiAmountFor('revenue', line.code)) }}
                </template>
                <span v-else class="merged-note">Merged above</span>
              </td>
              <td class="num">
                <button
                  type="button"
                  class="icon-remove"
                  aria-label="Remove revenue line"
                  @click="removeLine('revenue', i)"
                >
                  <span class="icon icon-xs" aria-hidden="true">delete</span>
                </button>
              </td>
            </tr>
            <tr class="subtotal-row">
              <td class="mono">8299</td>
              <td colspan="2">Total revenue</td>
              <td class="num mono tabular-nums">{{ Money.format(s125?.totalRevenue) }}</td>
              <td />
            </tr>

            <tr class="group-row">
              <td colspan="4">Expenses</td>
              <td class="num">
                <button type="button" class="link-btn" @click="addLine('expenses')">Add expense line</button>
              </td>
            </tr>
            <tr v-for="(line, i) in activeFiscalYear.gifi.expenses" :key="`x-${i}`">
              <td>
                <input
                  v-model="line.code"
                  class="code-input mono"
                  placeholder="8860"
                  aria-label="Expense GIFI code"
                />
              </td>
              <td>
                <input
                  :value="lineLabel(line.code)"
                  class="label-input"
                  aria-label="Expense account name"
                  placeholder="Account name"
                  @input="setLineLabel(line.code, ($event.target as HTMLInputElement).value)"
                />
              </td>
              <td class="num">
                <MoneyInput
                  :model-value="line.amount"
                  aria-label="Expense book amount"
                  @update:model-value="(v) => (line.amount = v ?? 0)"
                />
              </td>
              <td class="num mono tabular-nums">
                <template v-if="isFirstOccurrence('expenses', i, line.code)">
                  {{ Money.format(gifiAmountFor('expenses', line.code)) }}
                </template>
                <span v-else class="merged-note">Merged above</span>
              </td>
              <td class="num">
                <button
                  type="button"
                  class="icon-remove"
                  aria-label="Remove expense line"
                  @click="removeLine('expenses', i)"
                >
                  <span class="icon icon-xs" aria-hidden="true">delete</span>
                </button>
              </td>
            </tr>
            <tr class="subtotal-row">
              <td class="mono">9368</td>
              <td colspan="2">Total expenses</td>
              <td class="num mono tabular-nums">{{ Money.format(s125?.totalExpenses) }}</td>
              <td />
            </tr>
            <tr class="subtotal-row">
              <td class="mono">9970</td>
              <td colspan="2">Net income / (loss) before taxes</td>
              <td class="num mono tabular-nums">{{ Money.format(s125?.netIncomeBeforeTaxes) }}</td>
              <td />
            </tr>

            <tr class="group-row">
              <td colspan="4">Income taxes (9990 / 9995)</td>
              <td class="num">
                <button type="button" class="link-btn" @click="addLine('incomeTaxes')">Add tax line</button>
              </td>
            </tr>
            <tr v-for="(line, i) in activeFiscalYear.gifi.incomeTaxes" :key="`t-${i}`">
              <td>
                <input
                  v-model="line.code"
                  class="code-input mono"
                  placeholder="9990"
                  aria-label="Income tax GIFI code"
                />
              </td>
              <td>
                <input
                  :value="lineLabel(line.code)"
                  class="label-input"
                  aria-label="Income tax account name"
                  placeholder="Current income taxes"
                  @input="setLineLabel(line.code, ($event.target as HTMLInputElement).value)"
                />
              </td>
              <td class="num">
                <MoneyInput
                  :model-value="line.amount"
                  aria-label="Income tax book amount"
                  @update:model-value="(v) => (line.amount = v ?? 0)"
                />
              </td>
              <td class="num mono tabular-nums">
                <template v-if="isFirstOccurrence('incomeTaxes', i, line.code)">
                  {{ Money.format(gifiAmountFor('incomeTaxes', line.code)) }}
                </template>
                <span v-else class="merged-note">Merged above</span>
              </td>
              <td class="num">
                <button
                  type="button"
                  class="icon-remove"
                  aria-label="Remove income tax line"
                  @click="removeLine('incomeTaxes', i)"
                >
                  <span class="icon icon-xs" aria-hidden="true">delete</span>
                </button>
              </td>
            </tr>
            <tr class="total-row">
              <td class="mono">9999</td>
              <td colspan="2">Net income / (loss)</td>
              <td class="num mono tabular-nums">{{ Money.format(s125?.netIncome) }}</td>
              <td />
            </tr>
          </tbody>
        </table>

        <div v-if="s1" class="s1-bar" :class="s1.matched ? 'status-ok' : 'status-err'">
          <span>
            Schedule 1 line A ({{ Money.format(s1.schedule1LineA) }}) vs GIFI 9999 ({{ Money.format(s1.gifiNetIncome) }})
          </span>
          <strong class="mono tabular-nums">
            {{ s1.matched ? 'Matched ($0)' : `Difference ${Money.format(s1.difference)}` }}
          </strong>
        </div>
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

.toolbar-card {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 16px;
  padding: 12px 16px;
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
}

.balance-status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 12px;
  border-radius: var(--radius-full);
  font-size: 13px;
  font-weight: 600;
  background: var(--color-surface-subtle);
  color: var(--color-on-surface-variant);
}

.status-ok {
  background: var(--color-success-container);
  color: var(--color-on-success-container);
}

.status-err {
  background: var(--color-error-container);
  color: var(--color-on-error-container);
}

.toolbar-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
  color: var(--color-on-surface-variant);
}

.statements-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-lg);
  align-items: start;
}

.gifi-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.gifi-table th {
  text-align: left;
  padding: 7px 8px;
  border-bottom: 1px solid var(--color-border);
  font-size: 11px;
  font-weight: 600;
  text-transform: uppercase;
  color: var(--color-muted);
}

.gifi-table td {
  padding: 6px 8px;
  border-bottom: 1px solid var(--color-border);
  vertical-align: middle;
}

.gifi-table .num {
  text-align: right;
}

.group-row td {
  background: var(--color-surface-subtle);
  font-size: 11px;
  font-weight: 600;
  text-transform: uppercase;
  color: var(--color-on-surface-subtle);
}

.subtotal-row td {
  font-weight: 500;
  background: var(--color-surface);
}

.total-row td {
  font-weight: 700;
  border-top: 2px solid var(--color-outline);
}

.code-input {
  width: 58px;
  border: 1px solid var(--color-outline);
  border-radius: var(--radius-sm);
  padding: 4px 6px;
  background: var(--color-surface-card);
  color: var(--color-on-surface);
  font-size: 12px;
}

.label-input {
  width: 100%;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  padding: 4px 6px;
  background: transparent;
  color: var(--color-on-surface);
  font-size: 13px;
}

.label-input:focus {
  outline: none;
  border-color: var(--color-primary);
  background: var(--color-surface-card);
}

.plug-pill {
  display: inline-block;
  margin-right: 6px;
  padding: 1px 6px;
  border-radius: var(--radius-sm);
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
  font-size: 11px;
  font-weight: 600;
}

.merged-note {
  font-family: var(--font-body);
  font-size: 11px;
  color: var(--color-muted);
}

.s1-bar {
  margin-top: 12px;
  padding: 10px 12px;
  border-radius: var(--radius-default);
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 13px;
}

.link-btn {
  border: none;
  background: transparent;
  color: var(--color-primary);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
}

.icon-remove {
  border: none;
  background: transparent;
  color: var(--color-muted);
  cursor: pointer;
}

.icon-remove:hover {
  color: var(--color-error);
}

.mono {
  font-family: var(--font-mono);
}
</style>
