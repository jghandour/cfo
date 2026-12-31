<script setup lang="ts" generic="T">
import { computed, onMounted, onUnmounted, ref, useSlots, watch } from 'vue';
import FormLineBadge from '@/components/ui/FormLineBadge.vue';
import { downloadCsv, type CsvCell } from '@/lib/csv';

export interface DataTableColumn<R> {
  key: string;
  label: string;
  subtitle?: string;
  badge?: string;
  group?: string;
  align?: 'left' | 'right';
  sticky?: boolean;
  bold?: boolean;
  tabular?: boolean;
  sortable?: boolean;
  defaultHidden?: boolean;
  csvIgnore?: boolean;
  cellClass?: string;
  headerClass?: string;
  value?: (row: R) => CsvCell;
  csvValue?: (row: R) => CsvCell;
  format?: (val: CsvCell, row: R) => string;
}

interface SortEntry {
  key: string;
  dir: 'asc' | 'desc';
}

const props = defineProps<{
  columns: ReadonlyArray<DataTableColumn<T>>;
  rows: ReadonlyArray<T>;
  rowKey?: (row: T, index: number) => string | number;
  rowClass?: (row: T, index: number) => string | undefined;
  selectable?: boolean;
  searchable?: boolean;
  searchPlaceholder?: string;
  csvName?: string;
  emptyText?: string;
}>();

const emit = defineEmits<{
  'row-click': [row: T, index: number];
}>();

const slots = useSlots();

const columnsOpen = ref(false);
const columnsWrapRef = ref<HTMLElement | null>(null);
const columnOrder = ref<string[]>([]);
const hiddenKeys = ref<Set<string>>(new Set());
const knownKeys = ref<Set<string>>(new Set());
const sortKeys = ref<SortEntry[]>([]);
const searchQuery = ref('');

watch(
  () => props.columns.map((c) => c.key),
  (nextKeys) => {
    const nextSet = new Set(nextKeys);
    const preserved = columnOrder.value.filter((k) => nextSet.has(k));
    const preservedSet = new Set(preserved);
    const appended = nextKeys.filter((k) => !preservedSet.has(k));
    columnOrder.value = [...preserved, ...appended];

    const nextHidden = new Set<string>();
    for (const key of hiddenKeys.value) {
      if (nextSet.has(key)) nextHidden.add(key);
    }
    for (const col of props.columns) {
      if (!knownKeys.value.has(col.key) && col.defaultHidden && !col.sticky) {
        nextHidden.add(col.key);
      }
    }
    hiddenKeys.value = nextHidden;
    knownKeys.value = nextSet;

    sortKeys.value = sortKeys.value.filter((s) => nextSet.has(s.key) && !nextHidden.has(s.key));
  },
  { immediate: true },
);

const columnMap = computed(() => {
  const map = new Map<string, DataTableColumn<T>>();
  for (const col of props.columns) {
    map.set(col.key, col);
  }
  return map;
});

const orderedColumns = computed<DataTableColumn<T>[]>(() => {
  const map = columnMap.value;
  return columnOrder.value
    .map((key) => map.get(key))
    .filter((c): c is DataTableColumn<T> => Boolean(c));
});

const visibleColumns = computed<DataTableColumn<T>[]>(() =>
  orderedColumns.value.filter((c) => c.sticky || !hiddenKeys.value.has(c.key)),
);

const columnGroups = computed<string[]>(() => {
  const seen = new Set<string>();
  const groups: string[] = [];
  for (const col of props.columns) {
    if (col.group && !seen.has(col.group)) {
      seen.add(col.group);
      groups.push(col.group);
    }
  }
  return groups;
});

const hasCustomColumns = computed(() => {
  const defaultOrder = props.columns.map((c) => c.key);
  if (columnOrder.value.length !== defaultOrder.length) return true;
  if (columnOrder.value.some((k, i) => k !== defaultOrder[i])) return true;
  for (const col of props.columns) {
    const expectedHidden = Boolean(col.defaultHidden && !col.sticky);
    if (hiddenKeys.value.has(col.key) !== expectedHidden) return true;
  }
  return false;
});

const hiddenCount = computed(() => hiddenKeys.value.size);

const showSearch = computed(() => Boolean(props.searchable && props.rows.length > 0));
const showColumnControls = computed(() => props.columns.length > 1 && props.rows.length > 0);
const canExport = computed(() => Boolean(props.csvName && props.rows.length > 0));
const showHeaderBar = computed(() =>
  Boolean(
    showSearch.value ||
      canExport.value ||
      showColumnControls.value ||
      sortKeys.value.length > 0 ||
      slots.toolbar ||
      slots.actions,
  ),
);

function isSortable(col: DataTableColumn<T>): boolean {
  if (col.sortable !== undefined) return col.sortable;
  return !col.csvIgnore && Boolean(col.value);
}

function sortEntryFor(key: string): SortEntry | undefined {
  return sortKeys.value.find((s) => s.key === key);
}

function sortIndexFor(key: string): number {
  return sortKeys.value.findIndex((s) => s.key === key);
}

function ariaSortFor(col: DataTableColumn<T>): 'ascending' | 'descending' | 'none' | undefined {
  if (!isSortable(col)) return undefined;
  const entry = sortEntryFor(col.key);
  if (!entry) return 'none';
  return entry.dir === 'asc' ? 'ascending' : 'descending';
}

function toggleSort(col: DataTableColumn<T>, event: MouseEvent): void {
  if (!isSortable(col)) return;
  const idx = sortIndexFor(col.key);
  if (event.shiftKey) {
    if (idx === -1) {
      sortKeys.value = [...sortKeys.value, { key: col.key, dir: 'asc' }];
    } else if (sortKeys.value[idx].dir === 'asc') {
      sortKeys.value = sortKeys.value.map((s, i) => (i === idx ? { ...s, dir: 'desc' } : s));
    } else {
      sortKeys.value = sortKeys.value.filter((_, i) => i !== idx);
    }
    return;
  }
  if (idx === 0 && sortKeys.value.length === 1) {
    if (sortKeys.value[0].dir === 'asc') {
      sortKeys.value = [{ key: col.key, dir: 'desc' }];
    } else {
      sortKeys.value = [];
    }
  } else {
    sortKeys.value = [{ key: col.key, dir: 'asc' }];
  }
}

function clearSort(): void {
  sortKeys.value = [];
}

function compareCells(a: CsvCell, b: CsvCell): number {
  const aEmpty = a === null || a === undefined || a === '';
  const bEmpty = b === null || b === undefined || b === '';
  if (aEmpty && bEmpty) return 0;
  if (aEmpty) return 1;
  if (bEmpty) return -1;
  if (typeof a === 'number' && typeof b === 'number') {
    return a - b;
  }
  if (typeof a === 'boolean' && typeof b === 'boolean') {
    return Number(a) - Number(b);
  }
  return String(a).localeCompare(String(b), undefined, { numeric: true, sensitivity: 'base' });
}

const normalizedQuery = computed(() => searchQuery.value.trim().toLowerCase());

const filteredRows = computed<ReadonlyArray<T>>(() => {
  const q = normalizedQuery.value;
  if (!props.searchable || !q) return props.rows;
  return props.rows.filter((row) =>
    props.columns.some((col) => {
      const formatted = formattedValue(col, row);
      if (formatted && formatted !== '—' && formatted.toLowerCase().includes(q)) return true;
      const raw = rawValue(col, row);
      if (raw !== null && raw !== undefined && String(raw).toLowerCase().includes(q)) return true;
      if (col.csvValue) {
        const csvVal = col.csvValue(row);
        if (csvVal !== null && csvVal !== undefined && String(csvVal).toLowerCase().includes(q)) return true;
      }
      return false;
    }),
  );
});

const sortedRows = computed<ReadonlyArray<T>>(() => {
  const source = filteredRows.value;
  if (sortKeys.value.length === 0) return source;
  const entries = sortKeys.value
    .map((s) => ({ dir: s.dir, col: columnMap.value.get(s.key) }))
    .filter((e): e is { dir: 'asc' | 'desc'; col: DataTableColumn<T> } => Boolean(e.col));
  if (entries.length === 0) return source;

  return source
    .map((row, index) => ({ row, index }))
    .sort((left, right) => {
      for (const { dir, col } of entries) {
        const a = rawValue(col, left.row);
        const b = rawValue(col, right.row);
        const aEmpty = a === null || a === undefined || a === '';
        const bEmpty = b === null || b === undefined || b === '';
        if (aEmpty && bEmpty) continue;
        if (aEmpty) return 1;
        if (bEmpty) return -1;
        const cmp = compareCells(a, b);
        if (cmp !== 0) {
          return dir === 'asc' ? cmp : -cmp;
        }
      }
      return left.index - right.index;
    })
    .map((item) => item.row);
});

const sortSummary = computed(() =>
  sortKeys.value
    .map((s) => {
      const label = columnMap.value.get(s.key)?.label ?? s.key;
      return `${label} ${s.dir === 'asc' ? '↑' : '↓'}`;
    })
    .join(', '),
);

function isColumnVisible(col: DataTableColumn<T>): boolean {
  return Boolean(col.sticky) || !hiddenKeys.value.has(col.key);
}

function toggleColumn(col: DataTableColumn<T>): void {
  if (col.sticky) return;
  const next = new Set(hiddenKeys.value);
  if (next.has(col.key)) {
    next.delete(col.key);
  } else {
    if (visibleColumns.value.length <= 1) return;
    next.add(col.key);
    sortKeys.value = sortKeys.value.filter((s) => s.key !== col.key);
  }
  hiddenKeys.value = next;
}

function isGroupVisible(group: string): boolean {
  const members = props.columns.filter((c) => c.group === group && !c.sticky);
  return members.some((c) => !hiddenKeys.value.has(c.key));
}

function toggleGroup(group: string): void {
  const members = props.columns.filter((c) => c.group === group && !c.sticky);
  if (members.length === 0) return;
  const next = new Set(hiddenKeys.value);
  if (isGroupVisible(group)) {
    for (const col of members) {
      next.add(col.key);
    }
    const remainingVisible = props.columns.filter((c) => c.sticky || !next.has(c.key));
    if (remainingVisible.length === 0) return;
    sortKeys.value = sortKeys.value.filter((s) => !next.has(s.key));
  } else {
    for (const col of members) {
      next.delete(col.key);
    }
  }
  hiddenKeys.value = next;
}

function moveColumn(index: number, delta: -1 | 1): void {
  const target = index + delta;
  if (target < 0 || target >= columnOrder.value.length) return;
  const next = [...columnOrder.value];
  const [moved] = next.splice(index, 1);
  next.splice(target, 0, moved);
  columnOrder.value = next;
}

function resetColumns(): void {
  columnOrder.value = props.columns.map((c) => c.key);
  const nextHidden = new Set<string>();
  for (const col of props.columns) {
    if (col.defaultHidden && !col.sticky) {
      nextHidden.add(col.key);
    }
  }
  hiddenKeys.value = nextHidden;
  sortKeys.value = sortKeys.value.filter((s) => !nextHidden.has(s.key));
}

function rawValue(col: DataTableColumn<T>, row: T): CsvCell {
  return col.value ? col.value(row) : undefined;
}

function formattedValue(col: DataTableColumn<T>, row: T): string {
  const val = rawValue(col, row);
  if (col.format) {
    return col.format(val, row);
  }
  if (val === null || val === undefined || val === '') {
    return '—';
  }
  return String(val);
}

function exportCsv(): void {
  if (!props.csvName || sortedRows.value.length === 0) return;
  const exportCols = visibleColumns.value.filter((c) => !c.csvIgnore);
  const headers = exportCols.map((c) => c.label);
  const dataRows = sortedRows.value.map((row) =>
    exportCols.map((c) => (c.csvValue ? c.csvValue(row) : rawValue(c, row))),
  );
  downloadCsv(props.csvName, headers, dataRows);
}

function onDocumentClick(event: MouseEvent): void {
  if (!columnsOpen.value) return;
  const root = columnsWrapRef.value;
  if (root && !root.contains(event.target as Node)) {
    columnsOpen.value = false;
  }
}

function onDocumentKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape' && columnsOpen.value) {
    columnsOpen.value = false;
  }
}

onMounted(() => {
  document.addEventListener('click', onDocumentClick);
  document.addEventListener('keydown', onDocumentKeydown);
});

onUnmounted(() => {
  document.removeEventListener('click', onDocumentClick);
  document.removeEventListener('keydown', onDocumentKeydown);
});
</script>

<template>
  <div class="data-table-frame">
    <div v-if="showHeaderBar" class="data-table-header">
      <div class="data-table-header-left">
        <slot name="toolbar" />
        <label v-if="showSearch" class="table-search-box">
          <span class="icon icon-xs search-icon" aria-hidden="true">search</span>
          <input
            v-model="searchQuery"
            type="search"
            class="table-search-input"
            :placeholder="searchPlaceholder ?? 'Filter…'"
            :aria-label="searchPlaceholder ?? 'Filter table rows'"
          />
          <button
            v-if="searchQuery"
            type="button"
            class="table-search-clear"
            aria-label="Clear filter"
            @click="searchQuery = ''"
          >
            <span class="icon icon-xs" aria-hidden="true">close</span>
          </button>
        </label>
        <span v-if="showSearch && normalizedQuery" class="filter-count-pill tabular-nums">
          {{ filteredRows.length }} / {{ props.rows.length }}
        </span>
        <button
          v-if="sortKeys.length > 0"
          type="button"
          class="sort-clear-chip"
          title="Clear active sorting (Shift+click headers to multi-sort)"
          @click="clearSort"
        >
          <span>Sorted: {{ sortSummary }}</span>
          <span class="icon icon-xs" aria-hidden="true">close</span>
        </button>
      </div>
      <div class="data-table-header-right">
        <slot name="actions" />
        <div v-if="showColumnControls" ref="columnsWrapRef" class="columns-menu-wrap">
          <button
            type="button"
            class="table-ctrl-btn"
            :class="{ active: columnsOpen || hasCustomColumns }"
            aria-haspopup="true"
            :aria-expanded="columnsOpen"
            @click="columnsOpen = !columnsOpen"
          >
            <span class="icon icon-sm" aria-hidden="true">view_column</span>
            <span>Columns</span>
            <span v-if="hiddenCount > 0" class="ctrl-badge tabular-nums">
              {{ visibleColumns.length }}/{{ orderedColumns.length }}
            </span>
          </button>

          <div v-if="columnsOpen" class="columns-popover" role="dialog" aria-label="Configure columns">
            <div class="popover-head">
              <span class="popover-title">Columns &amp; order</span>
              <button
                v-if="hasCustomColumns"
                type="button"
                class="popover-reset-btn"
                @click="resetColumns"
              >
                Reset
              </button>
            </div>

            <div v-if="columnGroups.length > 0" class="popover-groups" role="group" aria-label="Column groups">
              <button
                v-for="group in columnGroups"
                :key="group"
                type="button"
                class="group-pill"
                :class="{ active: isGroupVisible(group) }"
                :aria-pressed="isGroupVisible(group)"
                @click="toggleGroup(group)"
              >
                {{ group }}
              </button>
            </div>

            <ul class="columns-list">
              <li v-for="(col, idx) in orderedColumns" :key="col.key" class="column-item">
                <label class="column-toggle">
                  <input
                    type="checkbox"
                    :checked="isColumnVisible(col)"
                    :disabled="Boolean(col.sticky) || (isColumnVisible(col) && visibleColumns.length <= 1)"
                    @change="toggleColumn(col)"
                  />
                  <span class="column-item-label">{{ col.label }}</span>
                </label>
                <div class="column-order-btns">
                  <button
                    type="button"
                    class="order-btn"
                    :disabled="idx === 0"
                    :aria-label="`Move ${col.label} left`"
                    @click="moveColumn(idx, -1)"
                  >
                    <span class="icon icon-xs" aria-hidden="true">arrow_upward</span>
                  </button>
                  <button
                    type="button"
                    class="order-btn"
                    :disabled="idx === orderedColumns.length - 1"
                    :aria-label="`Move ${col.label} right`"
                    @click="moveColumn(idx, 1)"
                  >
                    <span class="icon icon-xs" aria-hidden="true">arrow_downward</span>
                  </button>
                </div>
              </li>
            </ul>
            <p class="popover-hint">Click a column header to sort; Shift+click to multi-sort.</p>
          </div>
        </div>

        <button
          v-if="canExport"
          type="button"
          class="table-ctrl-btn data-table-csv-btn"
          @click="exportCsv"
        >
          <span class="icon icon-sm" aria-hidden="true">download</span>
          <span>Export CSV</span>
        </button>
      </div>
    </div>

    <div v-if="sortedRows.length > 0" class="table-scroll" tabindex="0">
      <table class="data-table">
        <thead>
          <tr>
            <th
              v-for="col in visibleColumns"
              :key="col.key"
              :aria-sort="ariaSortFor(col)"
              :class="[
                col.sticky ? 'sticky-col' : '',
                col.align === 'right' ? 'num-col' : '',
                isSortable(col) ? 'sortable-th' : '',
                col.headerClass ?? '',
              ]"
            >
              <button
                v-if="isSortable(col)"
                type="button"
                class="th-sort-btn"
                :class="{ right: col.align === 'right', sorted: Boolean(sortEntryFor(col.key)) }"
                title="Click to sort, Shift+click to add secondary sort"
                @click="toggleSort(col, $event)"
              >
                <span class="th-label-stack">
                  <span class="th-label-row">
                    <span>{{ col.label }}</span>
                    <FormLineBadge v-if="col.badge" :label="col.badge" />
                  </span>
                  <span v-if="col.subtitle" class="col-sub-tag">{{ col.subtitle }}</span>
                </span>
                <span v-if="sortEntryFor(col.key)" class="sort-indicator">
                  <span v-if="sortKeys.length > 1" class="sort-rank tabular-nums">
                    {{ sortIndexFor(col.key) + 1 }}
                  </span>
                  <span class="icon icon-xs" aria-hidden="true">
                    {{ sortEntryFor(col.key)?.dir === 'asc' ? 'arrow_upward' : 'arrow_downward' }}
                  </span>
                </span>
                <span v-else class="sort-indicator sort-idle" aria-hidden="true">
                  <span class="icon icon-xs">unfold_more</span>
                </span>
              </button>
              <template v-else>
                <div>
                  {{ col.label }}
                  <FormLineBadge v-if="col.badge" :label="col.badge" />
                </div>
                <div v-if="col.subtitle" class="col-sub-tag">{{ col.subtitle }}</div>
              </template>
            </th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="(row, idx) in sortedRows"
            :key="rowKey ? rowKey(row, idx) : idx"
            :tabindex="selectable ? 0 : undefined"
            :class="[rowClass?.(row, idx), selectable ? 'selectable-row' : '']"
            @click="selectable && emit('row-click', row, idx)"
            @keydown.enter.prevent="selectable && emit('row-click', row, idx)"
            @keydown.space.prevent="selectable && emit('row-click', row, idx)"
          >
            <td
              v-for="col in visibleColumns"
              :key="col.key"
              :class="[
                col.sticky ? 'sticky-col' : '',
                col.align === 'right' ? 'num-col' : '',
                col.tabular || col.align === 'right' ? 'tabular-nums' : '',
                col.bold ? 'bold-cell' : '',
                col.cellClass ?? '',
              ]"
            >
              <slot
                :name="`cell-${col.key}`"
                :row="row"
                :value="rawValue(col, row)"
                :formatted="formattedValue(col, row)"
              >
                {{ formattedValue(col, row) }}
              </slot>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <div v-else-if="props.rows.length > 0 && normalizedQuery" class="no-filter-matches">
      <p class="muted-note">No rows match “{{ searchQuery.trim() }}”.</p>
      <button type="button" class="table-ctrl-btn active" @click="searchQuery = ''">
        Clear filter
      </button>
    </div>
    <slot v-else name="empty">
      <p v-if="emptyText" class="muted-note empty-pad">{{ emptyText }}</p>
    </slot>
  </div>
</template>

<style scoped>
.data-table-frame {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  background: var(--color-surface-card);
}

.data-table-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  padding: 8px 12px;
  background: var(--color-surface-subtle);
  border-bottom: 1px solid var(--color-border);
  border-top-left-radius: var(--radius-default);
  border-top-right-radius: var(--radius-default);
}

.data-table-header-left,
.data-table-header-right {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.data-table-header-right {
  margin-left: auto;
}

.table-search-box {
  position: relative;
  display: inline-flex;
  align-items: center;
  height: 28px;
  min-width: 170px;
  max-width: 240px;
  padding: 0 8px;
  gap: 5px;
  border-radius: 6px;
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface-variant);
}

.table-search-box:focus-within {
  border-color: var(--color-primary);
}

.search-icon {
  flex-shrink: 0;
  opacity: 0.7;
}

.table-search-input {
  width: 100%;
  min-width: 0;
  border: none;
  background: transparent;
  color: var(--color-on-surface);
  font-family: var(--font-body);
  font-size: 12px;
  outline: none;
}

.table-search-input::-webkit-search-cancel-button {
  display: none;
}

.table-search-clear {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: none;
  background: transparent;
  color: var(--color-on-surface-variant);
  padding: 0;
  cursor: pointer;
}

.table-search-clear:hover {
  color: var(--color-on-surface);
}

.filter-count-pill {
  font-size: 11px;
  color: var(--color-on-surface-variant);
}

.no-filter-matches {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 20px 14px;
}

.no-filter-matches .muted-note {
  margin: 0;
}

.table-ctrl-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 28px;
  padding: 0 9px;
  border-radius: 6px;
  border: 1px solid transparent;
  background: transparent;
  color: var(--color-on-surface-variant);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.table-ctrl-btn:hover,
.table-ctrl-btn.active {
  background: var(--color-surface-card);
  border-color: var(--color-border);
  color: var(--color-on-surface);
}

.ctrl-badge {
  padding: 0 5px;
  border-radius: var(--radius-full);
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
  font-size: 10px;
  font-weight: 600;
}

.sort-clear-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 24px;
  padding: 0 8px;
  border-radius: var(--radius-full);
  border: 1px solid var(--color-primary);
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
  font-size: 11px;
  font-weight: 500;
  cursor: pointer;
}

.columns-menu-wrap {
  position: relative;
}

.columns-popover {
  position: absolute;
  top: calc(100% + 6px);
  right: 0;
  z-index: 30;
  width: 280px;
  max-height: 360px;
  overflow-y: auto;
  padding: 10px;
  border-radius: var(--radius-default);
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  box-shadow: 0 10px 28px rgb(15 23 42 / 0.14);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.popover-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.popover-title {
  font-size: 12px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.popover-reset-btn {
  border: none;
  background: transparent;
  color: var(--color-primary);
  font-size: 11px;
  font-weight: 500;
  cursor: pointer;
  padding: 2px 4px;
}

.popover-groups {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  padding-bottom: 6px;
  border-bottom: 1px solid var(--color-border);
}

.group-pill {
  padding: 3px 8px;
  border-radius: var(--radius-full);
  border: 1px solid var(--color-border);
  background: var(--color-surface-subtle);
  color: var(--color-on-surface-variant);
  font-size: 11px;
  font-weight: 500;
  cursor: pointer;
}

.group-pill.active {
  background: var(--color-primary-container);
  border-color: var(--color-primary);
  color: var(--color-on-primary-container);
}

.columns-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.column-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  padding: 4px 2px;
  border-radius: 4px;
}

.column-item:hover {
  background: var(--color-surface-subtle);
}

.column-toggle {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 12px;
  color: var(--color-on-surface);
  cursor: pointer;
  min-width: 0;
  flex: 1;
}

.column-item-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.column-order-btns {
  display: inline-flex;
  align-items: center;
  gap: 2px;
}

.order-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border: 1px solid transparent;
  border-radius: 4px;
  background: transparent;
  color: var(--color-on-surface-variant);
  cursor: pointer;
}

.order-btn:hover:not(:disabled) {
  border-color: var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface);
}

.order-btn:disabled {
  opacity: 0.3;
  cursor: not-allowed;
}

.popover-hint {
  margin: 0;
  padding-top: 6px;
  border-top: 1px solid var(--color-border);
  font-size: 11px;
  color: var(--color-muted);
}

.table-scroll {
  overflow-x: auto;
  border-bottom-left-radius: var(--radius-default);
  border-bottom-right-radius: var(--radius-default);
}

.data-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.data-table th,
.data-table td {
  padding: 8px 12px;
  border-bottom: 1px solid var(--color-border);
  text-align: left;
  white-space: nowrap;
}

.data-table tbody tr:last-child td {
  border-bottom: none;
}

.data-table th {
  background: var(--color-surface-subtle);
  font-size: 12px;
  font-weight: 500;
  color: var(--color-on-surface-variant);
}

.data-table th.sortable-th {
  padding: 0;
}

.th-sort-btn {
  display: inline-flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  width: 100%;
  padding: 8px 12px;
  border: none;
  background: transparent;
  color: inherit;
  font: inherit;
  text-align: left;
  cursor: pointer;
}

.th-sort-btn.right {
  justify-content: flex-end;
}

.th-sort-btn:hover {
  color: var(--color-on-surface);
}

.th-sort-btn.sorted {
  color: var(--color-primary);
}

.th-label-stack {
  display: inline-flex;
  flex-direction: column;
}

.th-label-row {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.sort-indicator {
  display: inline-flex;
  align-items: center;
  gap: 1px;
  flex-shrink: 0;
}

.sort-idle {
  opacity: 0.35;
}

.th-sort-btn:hover .sort-idle {
  opacity: 0.8;
}

.sort-rank {
  font-size: 10px;
  font-weight: 700;
}

.sticky-col {
  position: sticky;
  left: 0;
  z-index: 1;
  background: var(--color-surface-card);
}

.data-table th.sticky-col {
  z-index: 2;
  background: var(--color-surface-subtle);
}

.bold-cell {
  font-weight: 600;
}

.num-col {
  text-align: right;
}

.col-sub-tag {
  font-size: 10px;
  font-weight: 400;
  color: var(--color-muted);
}

.muted-note {
  margin: 0;
  color: var(--color-muted);
  font-size: 13px;
}

.empty-pad {
  padding: 16px 12px;
}

.selectable-row {
  cursor: pointer;
}

.selectable-row:hover td {
  background: var(--color-surface-subtle);
}

.selectable-row.selected td,
.selectable-row.selected td.sticky-col {
  background: var(--color-primary-container);
}
</style>
