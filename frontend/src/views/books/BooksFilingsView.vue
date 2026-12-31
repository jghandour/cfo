<script setup lang="ts">
import { computed, onMounted, onUnmounted, watch } from 'vue';
import PageHeader from '@/components/ui/PageHeader.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import DataTable, { type DataTableColumn } from '@/components/ui/DataTable.vue';
import ProblemAlert from '@/components/ui/ProblemAlert.vue';
import { Count, Day, enumLabel, Year } from '@/lib/format';
import {
  activeFiscalYear,
  activeFiscalYearId,
  complianceProblem,
  complianceResponse,
  complianceRunning,
  currentBooks,
  runCompliance,
  type ComplianceResponse,
} from '@/stores/booksStore';
import { apiNames, statuteLabel } from '@/stores/sources';

type FilingItem = NonNullable<ComplianceResponse['filings']>[number];

interface KeyedFiling {
  key: string;
  filing: FilingItem;
}

let debounceTimer: ReturnType<typeof setTimeout> | null = null;

function scheduleCompliance(): void {
  if (debounceTimer) clearTimeout(debounceTimer);
  debounceTimer = setTimeout(() => {
    debounceTimer = null;
    void runCompliance();
  }, 300);
}

onUnmounted(() => {
  if (debounceTimer) clearTimeout(debounceTimer);
});

const keyedFilings = computed<KeyedFiling[]>(() => {
  const list = complianceResponse.value?.filings ?? [];
  const sorted = [...list].sort((a, b) => {
    const da = a.due?.paymentDate || '9999-99-99';
    const db = b.due?.paymentDate || '9999-99-99';
    return da.localeCompare(db);
  });
  const seen = new Map<string, number>();
  return sorted.map((filing) => {
    const base = `${filing.type ?? ''}:${filing.calendarYear ?? ''}:${filing.eventDate ?? ''}`;
    const occ = (seen.get(base) ?? 0) + 1;
    seen.set(base, occ);
    return { key: `${base}#${occ}`, filing };
  });
});

const completedCount = computed(() => keyedFilings.value.filter((item) => isCompleted(item.key)).length);

function isCompleted(key: string): boolean {
  return Boolean(activeFiscalYear.value.completedFilings[key]);
}

function toggleCompleted(key: string): void {
  activeFiscalYear.value.completedFilings[key] = !activeFiscalYear.value.completedFilings[key];
}

function formName(code: string | undefined): string {
  if (!code) return '—';
  return apiNames.forms?.[code] ?? enumLabel(code);
}

const columns: DataTableColumn<KeyedFiling>[] = [
  {
    key: 'done',
    label: 'Done',
    csvValue: (row) => (isCompleted(row.key) ? 'Yes' : 'No'),
  },
  {
    key: 'form',
    label: 'Form',
    sortable: true,
    value: (row) => formName(row.filing.form),
  },
  {
    key: 'filing',
    label: 'Filing',
    sortable: true,
    value: (row) => enumLabel(row.filing.type),
  },
  {
    key: 'statute',
    label: 'Statute',
    sortable: true,
    value: (row) => statuteLabel(row.filing.act, row.filing.section),
  },
  {
    key: 'statutoryDue',
    label: 'Statutory due',
    align: 'right',
    tabular: true,
    sortable: true,
    value: (row) => row.filing.due?.dueDate ?? '',
    format: (v) => (v ? Day.format(String(v)) : '—'),
    csvValue: (row) => (row.filing.due?.dueDate ? Day.format(row.filing.due.dueDate) : ''),
  },
  {
    key: 'adjustedDue',
    label: 'Holiday-adjusted',
    align: 'right',
    tabular: true,
    bold: true,
    sortable: true,
    value: (row) => row.filing.due?.paymentDate ?? '',
    format: (v) => (v ? Day.format(String(v)) : '—'),
    csvValue: (row) => (row.filing.due?.paymentDate ? Day.format(row.filing.due.paymentDate) : ''),
  },
  {
    key: 'status',
    label: 'Status',
    value: (row) => (isCompleted(row.key) ? 'Filed' : 'Pending'),
  },
];

function addDividend(): void {
  const fy = activeFiscalYear.value;
  fy.compliance.dividends.push({
    type: 'NON_ELIGIBLE',
    payableDate: fy.taxYearEnd,
    amount: 10000,
  });
  void runCompliance();
}

function removeDividend(idx: number): void {
  activeFiscalYear.value.compliance.dividends.splice(idx, 1);
  void runCompliance();
}

function addRedemption(): void {
  const fy = activeFiscalYear.value;
  fy.compliance.redemptions.push({
    date: fy.taxYearEnd,
    redemptionProceeds: 50000,
    paidUpCapital: 100,
  });
  void runCompliance();
}

function removeRedemption(idx: number): void {
  activeFiscalYear.value.compliance.redemptions.splice(idx, 1);
  void runCompliance();
}

function toggleEstateFreeze(): void {
  const fy = activeFiscalYear.value;
  if (fy.compliance.estateFreeze) {
    fy.compliance.estateFreeze = null;
  } else {
    fy.compliance.estateFreeze = { type: 'SECTION_86', date: fy.taxYearStart };
  }
  void runCompliance();
}

function toggleWindUp(): void {
  const fy = activeFiscalYear.value;
  if (fy.compliance.windUp) {
    fy.compliance.windUp = null;
  } else {
    fy.compliance.windUp = {
      type: 'VOLUNTARY_DISSOLUTION',
      resolutionDate: fy.taxYearEnd,
    };
  }
  void runCompliance();
}

watch([activeFiscalYearId, () => currentBooks.value.province], () => {
  void runCompliance();
});

onMounted(() => {
  if (!complianceResponse.value && !complianceRunning.value) {
    void runCompliance();
  }
});
</script>

<template>
  <div class="books-view">
    <PageHeader
      title="Filings"
      subtitle="Statutory tax filing deadlines calculated from your fiscal year-end and corporate events."
      guide="accounting/compliance"
    >
      <template #actions>
        <span class="progress-pill tabular-nums">
          {{ Count.format(completedCount) }} of {{ Count.format(keyedFilings.length) }} filed
        </span>
        <button type="button" class="btn-primary" :disabled="complianceRunning" @click="runCompliance">
          <span class="icon icon-sm" aria-hidden="true">refresh</span>
          <span>{{ complianceRunning ? 'Checking…' : 'Refresh filings' }}</span>
        </button>
      </template>
    </PageHeader>

    <ProblemAlert :problem="complianceProblem" />

    <SectionCard title="Year triggers and events" subtitle="Enter corporate events for this fiscal year">
      <div class="intake-bar">
        <label class="intake-field">
          <span>Specified foreign property cost</span>
          <MoneyInput
            :model-value="activeFiscalYear.compliance.specifiedForeignPropertyCost"
            aria-label="Specified foreign property cost"
            @update:model-value="
              (v) => {
                activeFiscalYear.compliance.specifiedForeignPropertyCost = v ?? 0;
                scheduleCompliance();
              }
            "
          />
        </label>

        <label class="check-toggle">
          <input
            v-model="activeFiscalYear.compliance.hasShareholdersTenPercentOrMore"
            type="checkbox"
            @change="runCompliance"
          />
          <span>Shareholders 10%+</span>
        </label>

        <label class="check-toggle">
          <input
            v-model="activeFiscalYear.compliance.hasRelatedOrAssociatedCorporations"
            type="checkbox"
            @change="runCompliance"
          />
          <span>Related or associated corporations</span>
        </label>

        <div class="event-chips">
          <button type="button" class="chip-btn" @click="addDividend">
            <span class="icon icon-xs" aria-hidden="true">add</span>
            <span>Add dividend</span>
          </button>
          <button type="button" class="chip-btn" @click="addRedemption">
            <span class="icon icon-xs" aria-hidden="true">add</span>
            <span>Add redemption</span>
          </button>
          <button
            type="button"
            class="chip-btn"
            :class="{ active: Boolean(activeFiscalYear.compliance.estateFreeze) }"
            @click="toggleEstateFreeze"
          >
            <span class="icon icon-xs" aria-hidden="true">
              {{ activeFiscalYear.compliance.estateFreeze ? 'check' : 'add' }}
            </span>
            <span>Estate freeze</span>
          </button>
          <button
            type="button"
            class="chip-btn"
            :class="{ active: Boolean(activeFiscalYear.compliance.windUp) }"
            @click="toggleWindUp"
          >
            <span class="icon icon-xs" aria-hidden="true">
              {{ activeFiscalYear.compliance.windUp ? 'check' : 'add' }}
            </span>
            <span>Wind-up / dissolution</span>
          </button>
        </div>
      </div>

      <div v-if="activeFiscalYear.compliance.dividends.length > 0" class="events-sub">
        <h3>Dividends</h3>
        <div v-for="(div, i) in activeFiscalYear.compliance.dividends" :key="i" class="event-row">
          <label class="event-field">
            <span>Type</span>
            <select v-model="div.type" class="ctrl" aria-label="Dividend type" @change="runCompliance">
              <option value="NON_ELIGIBLE">Non-eligible</option>
              <option value="ELIGIBLE">Eligible</option>
              <option value="CAPITAL">Capital</option>
            </select>
          </label>
          <label class="event-field">
            <span>Payable date</span>
            <input
              v-model="div.payableDate"
              type="date"
              class="ctrl mono"
              aria-label="Payable date"
              @change="runCompliance"
            />
          </label>
          <label class="event-field">
            <span>Paid date (optional)</span>
            <input
              v-model="div.paidDate"
              type="date"
              class="ctrl mono"
              aria-label="Paid date"
              @change="runCompliance"
            />
          </label>
          <label class="event-field">
            <span>Amount</span>
            <MoneyInput
              :model-value="div.amount"
              aria-label="Dividend amount"
              @update:model-value="
                (v) => {
                  div.amount = v ?? 0;
                  scheduleCompliance();
                }
              "
            />
          </label>
          <button type="button" class="icon-remove" aria-label="Remove dividend" @click="removeDividend(i)">
            <span class="icon icon-sm" aria-hidden="true">delete</span>
          </button>
        </div>
      </div>

      <div v-if="activeFiscalYear.compliance.redemptions.length > 0" class="events-sub">
        <h3>Share redemptions</h3>
        <div v-for="(red, i) in activeFiscalYear.compliance.redemptions" :key="i" class="event-row">
          <label class="event-field">
            <span>Redemption date</span>
            <input
              v-model="red.date"
              type="date"
              class="ctrl mono"
              aria-label="Redemption date"
              @change="runCompliance"
            />
          </label>
          <label class="event-field">
            <span>Redemption proceeds</span>
            <MoneyInput
              :model-value="red.redemptionProceeds"
              aria-label="Redemption proceeds"
              @update:model-value="
                (v) => {
                  red.redemptionProceeds = v ?? 0;
                  scheduleCompliance();
                }
              "
            />
          </label>
          <label class="event-field">
            <span>Paid-up capital</span>
            <MoneyInput
              :model-value="red.paidUpCapital"
              aria-label="Paid-up capital"
              @update:model-value="
                (v) => {
                  red.paidUpCapital = v ?? 0;
                  scheduleCompliance();
                }
              "
            />
          </label>
          <button type="button" class="icon-remove" aria-label="Remove redemption" @click="removeRedemption(i)">
            <span class="icon icon-sm" aria-hidden="true">delete</span>
          </button>
        </div>
      </div>

      <div v-if="activeFiscalYear.compliance.estateFreeze" class="events-sub">
        <h3>Estate freeze</h3>
        <div class="event-row">
          <label class="event-field">
            <span>Rollover type</span>
            <select
              v-model="activeFiscalYear.compliance.estateFreeze.type"
              class="ctrl"
              aria-label="Estate freeze type"
              @change="runCompliance"
            >
              <option value="SECTION_86">Section 86 share exchange</option>
              <option value="SECTION_85">Section 85 rollover</option>
            </select>
          </label>
          <label class="event-field">
            <span>Transaction date</span>
            <input
              v-model="activeFiscalYear.compliance.estateFreeze.date"
              type="date"
              class="ctrl mono"
              aria-label="Estate freeze date"
              @change="runCompliance"
            />
          </label>
        </div>
      </div>

      <div v-if="activeFiscalYear.compliance.windUp" class="events-sub">
        <h3>Wind-up / dissolution</h3>
        <div class="event-row">
          <label class="event-field">
            <span>Type</span>
            <select
              v-model="activeFiscalYear.compliance.windUp.type"
              class="ctrl"
              aria-label="Wind-up type"
              @change="runCompliance"
            >
              <option value="VOLUNTARY_DISSOLUTION">Voluntary dissolution</option>
              <option value="VOLUNTARY_WINDING_UP">Voluntary winding-up</option>
            </select>
          </label>
          <label class="event-field">
            <span>Resolution date</span>
            <input
              v-model="activeFiscalYear.compliance.windUp.resolutionDate"
              type="date"
              class="ctrl mono"
              aria-label="Resolution date"
              @change="runCompliance"
            />
          </label>
          <label class="event-field">
            <span>Discontinuance date (optional)</span>
            <input
              v-model="activeFiscalYear.compliance.windUp.discontinuanceDate"
              type="date"
              class="ctrl mono"
              aria-label="Discontinuance date"
              @change="runCompliance"
            />
          </label>
        </div>
      </div>
    </SectionCard>

    <SectionCard title="Chronological filing checklist" subtitle="Ordered by holiday-adjusted filing date">
      <DataTable
        :columns="columns"
        :rows="keyedFilings"
        :row-key="(row) => row.key"
        searchable
        search-placeholder="Filter filings…"
        :csv-name="`filings-${activeFiscalYear.year}`"
        empty-text="No statutory filings returned for this fiscal year."
      >
        <template #cell-done="{ row }">
          <input
            type="checkbox"
            :checked="isCompleted(row.key)"
            :aria-label="`Mark ${enumLabel(row.filing.type)} as filed`"
            @change="toggleCompleted(row.key)"
          />
        </template>
        <template #cell-form="{ row }">
          <span class="form-code mono">{{ formName(row.filing.form) }}</span>
        </template>
        <template #cell-filing="{ row }">
          <div class="filing-title">{{ enumLabel(row.filing.type) }}</div>
          <div v-if="row.filing.calendarYear" class="filing-sub tabular-nums">
            Calendar year {{ Year.format(row.filing.calendarYear) }}
          </div>
          <div v-else-if="row.filing.eventDate" class="filing-sub mono tabular-nums">
            Event {{ Day.format(row.filing.eventDate) }}
          </div>
        </template>
        <template #cell-statute="{ row }">
          <span class="mono">{{ statuteLabel(row.filing.act, row.filing.section) }}</span>
        </template>
        <template #cell-status="{ row }">
          <span class="status-pill" :class="isCompleted(row.key) ? 'status-done' : 'status-open'">
            {{ isCompleted(row.key) ? 'Filed' : 'Pending' }}
          </span>
        </template>
      </DataTable>
    </SectionCard>
  </div>
</template>

<style scoped>
.books-view {
  display: flex;
  flex-direction: column;
  gap: var(--space-lg);
}

.progress-pill {
  padding: 5px 10px;
  border-radius: var(--radius-full);
  background: var(--color-surface-subtle);
  color: var(--color-on-surface-variant);
  font-size: 12px;
  font-weight: 600;
}

.intake-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 16px;
}

.intake-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 220px;
  font-size: 12px;
  color: var(--color-on-surface-variant);
}

.check-toggle {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--color-on-surface);
  padding-bottom: 6px;
}

.event-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-left: auto;
}

.chip-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 6px 10px;
  border: 1px solid var(--color-outline);
  border-radius: var(--radius-full);
  background: var(--color-surface-card);
  color: var(--color-on-surface);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.chip-btn.active {
  border-color: var(--color-primary);
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
}

.events-sub {
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px solid var(--color-border);
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.events-sub h3 {
  margin: 0;
  font-size: 11px;
  font-weight: 600;
  text-transform: uppercase;
  letter-spacing: 0.4px;
  color: var(--color-muted);
}

.event-row {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 10px;
}

.event-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 11px;
  color: var(--color-on-surface-variant);
}

.icon-remove {
  border: none;
  background: transparent;
  color: var(--color-muted);
  cursor: pointer;
  padding: 6px 4px;
}

.icon-remove:hover {
  color: var(--color-error);
}

.form-code {
  display: inline-block;
  padding: 2px 6px;
  border-radius: var(--radius-sm);
  background: var(--color-surface-subtle);
  color: var(--color-on-surface);
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
}

.filing-title {
  font-weight: 500;
  color: var(--color-on-surface);
}

.filing-sub {
  font-size: 12px;
  color: var(--color-muted);
}

.status-pill {
  display: inline-block;
  padding: 2px 8px;
  border-radius: var(--radius-full);
  font-size: 11px;
  font-weight: 600;
}

.status-done {
  background: var(--color-success-container);
  color: var(--color-on-success-container);
}

.status-open {
  background: var(--color-surface-subtle);
  color: var(--color-on-surface-subtle);
}

.mono {
  font-family: var(--font-mono);
}
</style>
