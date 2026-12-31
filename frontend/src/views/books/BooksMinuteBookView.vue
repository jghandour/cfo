<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import PageHeader from '@/components/ui/PageHeader.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import DataTable, { type DataTableColumn } from '@/components/ui/DataTable.vue';
import FormLineBadge from '@/components/ui/FormLineBadge.vue';
import ProblemAlert from '@/components/ui/ProblemAlert.vue';
import { Count, Day, enumLabel } from '@/lib/format';
import { selectBooksView } from '@/stores/navigation';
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
import { statuteLabel } from '@/stores/sources';

type EntryItem = NonNullable<ComplianceResponse['minuteBookEntries']>[number];

interface KeyedEntry {
  key: string;
  entry: EntryItem;
}

const selectedEvent = ref<string>('ALL');

const keyedEntries = computed<KeyedEntry[]>(() => {
  const raw = complianceResponse.value?.minuteBookEntries ?? [];
  const seen = new Map<string, number>();
  return raw.map((entry) => {
    const base = `${entry.event ?? ''}:${entry.type ?? ''}:${entry.eventDate ?? ''}`;
    const occ = (seen.get(base) ?? 0) + 1;
    seen.set(base, occ);
    return { key: `${base}#${occ}`, entry };
  });
});

const eventFilters = computed(() => {
  const counts = new Map<string, number>();
  for (const { entry } of keyedEntries.value) {
    const ev = entry.event ?? 'OTHER';
    counts.set(ev, (counts.get(ev) ?? 0) + 1);
  }
  return [
    { id: 'ALL', label: 'All events', count: keyedEntries.value.length },
    ...Array.from(counts.entries()).map(([id, count]) => ({
      id,
      label: enumLabel(id),
      count,
    })),
  ];
});

const filteredEntries = computed<KeyedEntry[]>(() =>
  selectedEvent.value === 'ALL'
    ? keyedEntries.value
    : keyedEntries.value.filter(({ entry }) => (entry.event ?? 'OTHER') === selectedEvent.value),
);

const completedCount = computed(() => keyedEntries.value.filter((item) => isCompleted(item.key)).length);

function isCompleted(key: string): boolean {
  return Boolean(activeFiscalYear.value.completedMinuteBook[key]);
}

function toggleCompleted(key: string): void {
  activeFiscalYear.value.completedMinuteBook[key] = !activeFiscalYear.value.completedMinuteBook[key];
}

const columns: DataTableColumn<KeyedEntry>[] = [
  {
    key: 'done',
    label: 'Done',
    csvValue: (row) => (isCompleted(row.key) ? 'Yes' : 'No'),
  },
  {
    key: 'event',
    label: 'Event',
    sortable: true,
    value: (row) => enumLabel(row.entry.event),
  },
  {
    key: 'entry',
    label: 'Resolution / entry',
    sortable: true,
    bold: true,
    value: (row) => enumLabel(row.entry.type),
  },
  {
    key: 'statute',
    label: 'Statute',
    sortable: true,
    value: (row) => statuteLabel(row.entry.act, row.entry.section),
  },
  {
    key: 'eventDate',
    label: 'Event date',
    align: 'right',
    tabular: true,
    sortable: true,
    value: (row) => row.entry.eventDate ?? '',
    format: (v) => (v ? Day.format(String(v)) : '—'),
    csvValue: (row) => (row.entry.eventDate ? Day.format(row.entry.eventDate) : ''),
  },
  {
    key: 'deadline',
    label: 'Deadline',
    align: 'right',
    tabular: true,
    sortable: true,
    value: (row) => row.entry.due?.paymentDate ?? '',
    format: (v) => (v ? Day.format(String(v)) : '—'),
    csvValue: (row) => (row.entry.due?.paymentDate ? Day.format(row.entry.due.paymentDate) : ''),
  },
  {
    key: 'status',
    label: 'Status',
    value: (row) => (isCompleted(row.key) ? 'Completed' : 'Pending'),
  },
];

watch([activeFiscalYearId, () => currentBooks.value.province], () => {
  selectedEvent.value = 'ALL';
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
      title="Minute Book"
      subtitle="Required corporate resolutions, solvency tests, shareholder notices, and register updates grouped by event."
      guide="accounting/compliance"
    >
      <template #actions>
        <span class="progress-pill tabular-nums">
          {{ Count.format(completedCount) }} of {{ Count.format(keyedEntries.length) }} completed
        </span>
      </template>
    </PageHeader>

    <ProblemAlert :problem="complianceProblem" />

    <div class="filter-bar" role="group" aria-label="Filter minute book by event">
      <button
        v-for="f in eventFilters"
        :key="f.id"
        type="button"
        class="filter-pill"
        :class="{ active: selectedEvent === f.id }"
        :aria-pressed="selectedEvent === f.id"
        @click="selectedEvent = f.id"
      >
        <span>{{ f.label }}</span>
        <span class="pill-count tabular-nums">{{ Count.format(f.count) }}</span>
      </button>
    </div>

    <SectionCard title="Minute-book entries">
      <DataTable
        :columns="columns"
        :rows="filteredEntries"
        :row-key="(r) => r.key"
        :row-class="(r) => (isCompleted(r.key) ? 'row-done' : undefined)"
        searchable
        search-placeholder="Filter entries…"
        :csv-name="`minute-book-${activeFiscalYear.year}`"
      >
        <template #cell-done="{ row }">
          <input
            type="checkbox"
            :aria-label="`Mark ${enumLabel(row.entry.type)} completed`"
            :checked="isCompleted(row.key)"
            @change="toggleCompleted(row.key)"
          />
        </template>
        <template #cell-statute="{ row }">
          <FormLineBadge :label="statuteLabel(row.entry.act, row.entry.section)" />
        </template>
        <template #cell-status="{ row }">
          <span class="status-pill" :class="isCompleted(row.key) ? 'status-done' : 'status-open'">
            {{ isCompleted(row.key) ? 'Completed' : 'Pending' }}
          </span>
        </template>
        <template #empty>
          <div class="empty-state">
            <p>No minute-book entries for this filter. Add corporate events on the Filings tab to see event-driven resolutions.</p>
            <button type="button" class="btn-secondary" @click="selectBooksView('filings')">
              <span>Go to Filings</span>
            </button>
          </div>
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

.filter-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.filter-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 12px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-full);
  background: var(--color-surface-card);
  color: var(--color-on-surface-variant);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
}

.filter-pill.active {
  border-color: var(--color-primary);
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
}

.pill-count {
  font-family: var(--font-mono);
  font-size: 11px;
  opacity: 0.85;
}

.status-pill {
  padding: 2px 8px;
  border-radius: var(--radius-full);
  font-size: 11px;
  font-weight: 600;
}

.status-done {
  background: var(--color-success-container);
  border: 1px solid var(--color-success);
  color: var(--color-on-success-container);
}

.status-open {
  background: var(--color-surface-subtle);
  color: var(--color-on-surface-subtle);
}

:deep(.row-done) {
  background: var(--color-success-container);
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  padding: 20px;
  text-align: center;
  color: var(--color-muted);
}

.empty-state p {
  margin: 0;
}
</style>
