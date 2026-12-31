<script setup lang="ts">
import { computed } from 'vue';
import { activeBooksView, selectBooksView, type BooksViewId } from '@/stores/navigation';
import {
  activeFiscalYear,
  activeFiscalYearId,
  addFiscalYear,
  availableProvinces,
  complianceResponse,
  currentBooks,
  defaultBookYear,
} from '@/stores/booksStore';
import { Count, Day, Year } from '@/lib/format';
import { provinceName } from '@/stores/sources';

interface BooksNavItem {
  id: BooksViewId;
  label: string;
  icon: string;
  badge?: string;
}

const navItems = computed<BooksNavItem[]>(() => {
  const filingsCount = complianceResponse.value?.filings?.length;
  const minuteBookCount = complianceResponse.value?.minuteBookEntries?.length;
  return [
    { id: 'reconcile', label: 'T2 Check & Balances', icon: 'fact_check' },
    {
      id: 'filings',
      label: 'Filings',
      icon: 'event_note',
      badge: filingsCount !== undefined ? Count.format(filingsCount) : undefined,
    },
    {
      id: 'minute-book',
      label: 'Minute Book',
      icon: 'menu_book',
      badge: minuteBookCount !== undefined ? Count.format(minuteBookCount) : undefined,
    },
    { id: 'gifi', label: 'GIFI Statements', icon: 'balance', badge: 'S100/125' },
  ];
});

function onAddFiscalYear(): void {
  const years = currentBooks.value.fiscalYears.map((fy) => fy.year);
  const latest = years.length > 0 ? Math.max(...years) : defaultBookYear.value;
  const raw = window.prompt('Add fiscal year (YYYY)', String(latest + 1));
  if (!raw) return;
  const parsed = Number.parseInt(raw.trim(), 10);
  if (!Number.isInteger(parsed) || parsed < 2000 || parsed > 2100) {
    window.alert('Enter a four-digit year.');
    return;
  }
  addFiscalYear(parsed);
}
</script>

<template>
  <nav id="sideNav" class="sidebar" aria-label="Books workspace">
    <div class="corp-card">
      <div class="corp-header">
        <input
          v-model="currentBooks.corporationName"
          type="text"
          class="corp-name-input"
          aria-label="Corporation name"
        />
        <select
          v-if="availableProvinces.length > 0"
          v-model="currentBooks.province"
          class="province-select"
          aria-label="Corporation province"
          :title="provinceName(currentBooks.province)"
        >
          <option v-for="code in availableProvinces" :key="code" :value="code">
            {{ provinceName(code) }}
          </option>
        </select>
      </div>

      <div class="corp-meta-row">
        <label class="corp-meta-field">
          <span class="meta-label">Corp ID</span>
          <input
            v-model.trim="currentBooks.corporationId"
            type="text"
            class="meta-input mono"
            aria-label="Corporation ID"
            placeholder="holdco"
          />
        </label>
        <label class="corp-meta-field">
          <span class="meta-label">BN</span>
          <input
            v-model.trim="currentBooks.businessNumber"
            type="text"
            class="meta-input mono"
            aria-label="Business number"
            placeholder="Optional"
          />
        </label>
      </div>

      <label class="fy-label" for="books-fy-select">Fiscal Year</label>
      <select id="books-fy-select" v-model="activeFiscalYearId" class="fy-select">
        <option v-for="fy in currentBooks.fiscalYears" :key="fy.id" :value="fy.id">
          FY {{ Year.format(fy.year) }} ({{ Day.format(fy.taxYearStart) }} – {{ Day.format(fy.taxYearEnd) }})
        </option>
      </select>

      <button type="button" class="add-fy-btn" @click="onAddFiscalYear">
        <span class="icon icon-xs" aria-hidden="true">add</span>
        <span>Add fiscal year</span>
      </button>
    </div>

    <div class="nav-group">
      <div class="nav-group-title">Books Workspace</div>
      <button
        v-for="item in navItems"
        :key="item.id"
        type="button"
        class="nav-link"
        :class="{ active: activeBooksView === item.id }"
        :aria-current="activeBooksView === item.id ? 'page' : undefined"
        @click="selectBooksView(item.id)"
      >
        <span class="icon icon-sm" aria-hidden="true">{{ item.icon }}</span>
        <span class="nav-label">{{ item.label }}</span>
        <span v-if="item.badge" class="nav-badge tabular-nums">{{ item.badge }}</span>
      </button>
    </div>

    <div class="sidebar-footer">
      <div class="footer-row">
        <span class="footer-key">Tax year</span>
        <span class="footer-val mono tabular-nums">{{ Year.format(activeFiscalYear.year) }}</span>
      </div>
      <div v-if="currentBooks.province" class="footer-row">
        <span class="footer-key">Jurisdiction</span>
        <span class="footer-val">{{ provinceName(currentBooks.province) }}</span>
      </div>
    </div>
  </nav>
</template>

<style scoped>
.sidebar {
  width: var(--sidebar-width);
  flex-shrink: 0;
  background: var(--color-surface-card);
  border-right: 1px solid var(--color-border);
  padding: 16px 12px;
  display: flex;
  flex-direction: column;
  gap: 18px;
  overflow-y: auto;
}

.corp-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  background: var(--color-surface);
}

.corp-header {
  display: flex;
  align-items: center;
  gap: 6px;
}

.corp-name-input {
  flex: 1;
  min-width: 0;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  padding: 2px 4px;
  background: transparent;
  color: var(--color-on-surface);
  font-family: var(--font-headline);
  font-size: 13px;
  font-weight: 600;
}

.corp-name-input:focus {
  outline: none;
  border-color: var(--color-primary);
  background: var(--color-surface-card);
}

.province-select {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  padding: 2px 4px;
  max-width: 96px;
  background: var(--color-surface-card);
  color: var(--color-on-surface-variant);
  font-family: var(--font-body);
  font-size: 11px;
  font-weight: 600;
}

.corp-meta-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 6px;
}

.corp-meta-field {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.meta-label {
  font-size: 10px;
  font-weight: 600;
  color: var(--color-muted);
  text-transform: uppercase;
  letter-spacing: 0.3px;
}

.meta-input {
  width: 100%;
  min-width: 0;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  padding: 3px 5px;
  background: var(--color-surface-card);
  color: var(--color-on-surface);
  font-size: 11px;
}

.fy-label {
  font-size: 11px;
  font-weight: 600;
  color: var(--color-muted);
  text-transform: uppercase;
  letter-spacing: 0.4px;
}

.fy-select {
  width: 100%;
  border: 1px solid var(--color-outline);
  border-radius: var(--radius-sm);
  padding: 5px 6px;
  background: var(--color-surface-card);
  color: var(--color-on-surface);
  font-family: var(--font-body);
  font-size: 12px;
}

.add-fy-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  padding: 5px 8px;
  border: 1px dashed var(--color-outline);
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--color-primary);
  font-family: var(--font-body);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.add-fy-btn:hover {
  background: var(--color-primary-container);
  border-color: var(--color-primary);
}

.nav-group {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.nav-group-title {
  padding: 0 10px 6px;
  font-size: 11px;
  font-weight: 600;
  color: var(--color-muted);
  text-transform: uppercase;
  letter-spacing: 0.4px;
}

.nav-link {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 7px 10px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--color-on-surface-variant);
  font-family: var(--font-body);
  font-size: 13px;
  font-weight: 500;
  text-align: left;
  cursor: pointer;
  transition: background-color var(--duration-state) ease-out, color var(--duration-state) ease-out;
}

.nav-link:hover {
  background: var(--color-surface-subtle);
  color: var(--color-on-surface);
}

.nav-link.active {
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
}

.nav-label {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.nav-badge {
  font-family: var(--font-mono);
  font-size: 11px;
  padding: 1px 6px;
  border-radius: var(--radius-full);
  background: var(--color-surface-subtle);
  color: var(--color-on-surface-variant);
}

.nav-link.active .nav-badge {
  background: var(--color-surface-card);
  color: var(--color-on-primary-container);
}

.sidebar-footer {
  margin-top: auto;
  padding-top: 12px;
  border-top: 1px solid var(--color-border);
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 12px;
}

.footer-row {
  display: flex;
  justify-content: space-between;
  gap: 8px;
}

.footer-key {
  color: var(--color-muted);
}

.footer-val {
  color: var(--color-on-surface);
  font-weight: 500;
}

.mono {
  font-family: var(--font-mono);
}
</style>
