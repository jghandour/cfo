<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue';
import { ApiError } from '@/api/client';
import ForecastButton from './ForecastButton.vue';
import { appMode, openGuide, setMode, toggleSidebar } from '@/stores/navigation';
import {
  createBlankPlan,
  currentPlan,
  currentPlanFile,
  deleteSavedPlan,
  duplicateCurrentPlan,
  loadPlan,
  openExamplePlan,
  openSavedPlan,
  refreshSavedPlans,
  renameCurrentPlan,
  saveCurrentPlan,
  savedPlans,
  serverPlansEnabled,
  type ProjectionRequest,
} from '@/stores/planStore';
import { showFormLines, themeMode, toggleFormLines, toggleTheme } from '@/stores/theme';
import {
  carryOpeningToPlan,
  createNewBooks,
  currentBooks,
  currentBooksFile,
  deleteSavedBooks,
  loadBooksDocument,
  openSavedBooks,
  refreshSavedBooks,
  reloadCurrentBooks,
  saveCurrentBooks,
  savedBooks,
  serverBooksEnabled,
  type CorporateBooksDocument,
} from '@/stores/booksStore';

const planMenuOpen = ref(false);
const booksMenuOpen = ref(false);
const menuRef = ref<HTMLElement | null>(null);
const booksMenuRef = ref<HTMLElement | null>(null);
const fileInputRef = ref<HTMLInputElement | null>(null);
const booksFileInputRef = ref<HTMLInputElement | null>(null);
const carryNotice = ref<{ carried: boolean; message: string } | null>(null);
let carryNoticeTimer: ReturnType<typeof setTimeout> | null = null;

function formatBooksError(err: unknown, fallback: string): string {
  if (err instanceof ApiError) {
    return err.problem.detail || err.problem.title || fallback;
  }
  return fallback;
}

function togglePlanMenu(): void {
  planMenuOpen.value = !planMenuOpen.value;
  if (planMenuOpen.value) {
    void refreshSavedPlans();
  }
}

function toggleBooksMenu(): void {
  booksMenuOpen.value = !booksMenuOpen.value;
  if (booksMenuOpen.value) {
    void refreshSavedBooks();
  }
}

function closeOnOutsideClick(event: MouseEvent): void {
  if (planMenuOpen.value && menuRef.value && !menuRef.value.contains(event.target as Node)) {
    planMenuOpen.value = false;
  }
  if (booksMenuOpen.value && booksMenuRef.value && !booksMenuRef.value.contains(event.target as Node)) {
    booksMenuOpen.value = false;
  }
}

onMounted(() => {
  document.addEventListener('click', closeOnOutsideClick);
  void refreshSavedPlans();
});

onUnmounted(() => {
  document.removeEventListener('click', closeOnOutsideClick);
});

async function selectSaved(file: string): Promise<void> {
  planMenuOpen.value = false;
  await openSavedPlan(file);
}

async function onDeleteSaved(file: string, event: MouseEvent): Promise<void> {
  event.stopPropagation();
  if (!window.confirm(`Delete saved plan "${file}"?`)) {
    return;
  }
  try {
    await deleteSavedPlan(file);
  } catch {
    window.alert('Could not delete saved plan.');
  }
}

async function onOpenExample(): Promise<void> {
  planMenuOpen.value = false;
  try {
    await openExamplePlan();
  } catch {
    window.alert('Could not load example plan.');
  }
}

function onNewBlank(): void {
  planMenuOpen.value = false;
  createBlankPlan();
}

function onDuplicate(): void {
  planMenuOpen.value = false;
  duplicateCurrentPlan();
}

function onRename(): void {
  planMenuOpen.value = false;
  const next = window.prompt('Plan name', currentPlan.value.name ?? '');
  if (next !== null) {
    renameCurrentPlan(next);
  }
}

async function onSave(): Promise<void> {
  planMenuOpen.value = false;
  let target = currentPlanFile.value;
  if (!target) {
    const slug = (currentPlan.value.name || 'plan').toLowerCase().replace(/[^a-z0-9]+/g, '-');
    target = window.prompt('Save plan as (.json)', `${slug || 'plan'}.json`);
    if (!target) return;
  }
  try {
    await saveCurrentPlan(target);
  } catch {
    window.alert('Could not save plan to the server.');
  }
}

async function onSaveAs(): Promise<void> {
  planMenuOpen.value = false;
  const slug = (currentPlan.value.name || 'plan').toLowerCase().replace(/[^a-z0-9]+/g, '-');
  const suggested = currentPlanFile.value || `${slug || 'plan'}.json`;
  const target = window.prompt('Save plan as (.json)', suggested);
  if (!target) return;
  try {
    await saveCurrentPlan(target);
  } catch {
    window.alert('Could not save plan to the server.');
  }
}

async function onReloadFromDisk(): Promise<void> {
  if (!currentPlanFile.value) return;
  planMenuOpen.value = false;
  try {
    await openSavedPlan(currentPlanFile.value);
  } catch {
    window.alert('Could not reload plan from disk.');
  }
}

async function onRefreshSavedList(event: MouseEvent): Promise<void> {
  event.stopPropagation();
  await refreshSavedPlans();
}

function onExportJson(): void {
  planMenuOpen.value = false;
  const blob = new Blob([`${JSON.stringify(currentPlan.value, null, 2)}\n`], {
    type: 'application/json',
  });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  const slug = (currentPlan.value.name || 'plan').toLowerCase().replace(/[^a-z0-9]+/g, '-');
  link.href = url;
  link.download = `${slug || 'plan'}.json`;
  link.click();
  URL.revokeObjectURL(url);
}

function triggerImport(): void {
  planMenuOpen.value = false;
  fileInputRef.value?.click();
}

async function onImportFile(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = '';
  if (!file) return;
  try {
    const parsed = JSON.parse(await file.text()) as Partial<ProjectionRequest>;
    loadPlan(parsed, null);
  } catch {
    window.alert('Could not read that file as JSON.');
  }
}

async function selectSavedBook(file: string): Promise<void> {
  booksMenuOpen.value = false;
  await openSavedBooks(file);
}

async function onRefreshSavedBooks(event: MouseEvent): Promise<void> {
  event.stopPropagation();
  await refreshSavedBooks();
}

async function onReloadBooks(): Promise<void> {
  booksMenuOpen.value = false;
  try {
    await reloadCurrentBooks();
  } catch (err) {
    window.alert(formatBooksError(err, 'Could not reload saved books from disk.'));
  }
}

async function onDeleteSavedBook(file: string, event: MouseEvent): Promise<void> {
  event.stopPropagation();
  if (!window.confirm(`Delete saved books "${file}"?`)) {
    return;
  }
  try {
    await deleteSavedBooks(file);
  } catch (err) {
    window.alert(formatBooksError(err, 'Could not delete saved books.'));
  }
}

async function onSaveBooks(): Promise<void> {
  booksMenuOpen.value = false;
  let target = currentBooksFile.value;
  if (!target) {
    const slug = (currentBooks.value.name || 'books').toLowerCase().replace(/[^a-z0-9]+/g, '-');
    target = window.prompt('Save books as (.json)', `${slug || 'books'}.json`);
    if (!target) return;
  }
  try {
    await saveCurrentBooks(target);
  } catch (err) {
    window.alert(formatBooksError(err, 'Could not save books to the server.'));
  }
}

async function onSaveBooksAs(): Promise<void> {
  booksMenuOpen.value = false;
  const slug = (currentBooks.value.name || 'books').toLowerCase().replace(/[^a-z0-9]+/g, '-');
  const suggested = currentBooksFile.value || `${slug || 'books'}.json`;
  const target = window.prompt('Save books as (.json)', suggested);
  if (!target) return;
  try {
    await saveCurrentBooks(target);
  } catch (err) {
    window.alert(formatBooksError(err, 'Could not save books to the server.'));
  }
}

function onNewBooks(): void {
  booksMenuOpen.value = false;
  createNewBooks();
}

function onRenameBooks(): void {
  booksMenuOpen.value = false;
  const next = window.prompt('Books name', currentBooks.value.name ?? '');
  if (next !== null && next.trim()) {
    currentBooks.value.name = next.trim();
  }
}

function onExportBooksJson(): void {
  booksMenuOpen.value = false;
  const slug = (currentBooks.value.name || 'books')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '');
  const blob = new Blob([JSON.stringify(currentBooks.value, null, 2) + '\n'], { type: 'application/json' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = currentBooksFile.value || `${slug || 'books'}.json`;
  a.click();
  URL.revokeObjectURL(url);
}

function triggerBooksImport(): void {
  booksMenuOpen.value = false;
  booksFileInputRef.value?.click();
}

async function onImportBooksFile(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = '';
  if (!file) return;
  try {
    const parsed = JSON.parse(await file.text()) as Partial<CorporateBooksDocument>;
    loadBooksDocument(parsed, null);
  } catch {
    window.alert('Could not read that file as JSON.');
  }
}

function onCarryOpening(): void {
  const result = carryOpeningToPlan();
  carryNotice.value = result;
  if (carryNoticeTimer) {
    clearTimeout(carryNoticeTimer);
  }
  carryNoticeTimer = setTimeout(() => {
    carryNotice.value = null;
    carryNoticeTimer = null;
  }, 5000);
}

onUnmounted(() => {
  if (carryNoticeTimer) {
    clearTimeout(carryNoticeTimer);
    carryNoticeTimer = null;
  }
});
</script>

<template>
  <header class="app-header">
    <div class="header-left">
      <button
        type="button"
        class="header-icon-btn"
        title="Toggle sidebar"
        aria-label="Toggle sidebar"
        @click="toggleSidebar"
      >
        <span class="icon" aria-hidden="true">dock_to_right</span>
      </button>

      <div class="brand">
        <span class="brand-mark" aria-hidden="true">CF</span>
        <span class="brand-name">Canadian Family Office</span>
      </div>

      <span class="header-divider" aria-hidden="true" />

      <div v-if="appMode !== 'books'" ref="menuRef" class="plan-switcher">
        <button
          type="button"
          class="plan-switcher-btn"
          :aria-expanded="planMenuOpen"
          @click="togglePlanMenu"
        >
          <span class="plan-switcher-name">{{ currentPlan.name || 'Untitled plan' }}</span>
          <span class="icon icon-sm" aria-hidden="true">expand_more</span>
        </button>

        <div v-if="planMenuOpen" class="plan-menu" role="menu">
          <template v-if="serverPlansEnabled && savedPlans.length > 0">
            <div class="menu-section-header">
              <span class="menu-section-label">Saved plans</span>
              <button
                type="button"
                class="menu-refresh-btn"
                title="Refresh saved plans from disk"
                aria-label="Refresh saved plans from disk"
                @click="onRefreshSavedList"
              >
                <span class="icon icon-xs" aria-hidden="true">refresh</span>
              </button>
            </div>
            <div
              v-for="p in savedPlans"
              :key="p.file"
              class="menu-saved-row"
            >
              <button
                type="button"
                role="menuitem"
                class="menu-item menu-saved-btn"
                :class="{ active: currentPlanFile === p.file }"
                @click="selectSaved(p.file)"
              >
                <span class="menu-item-label">{{ p.name || p.file }}</span>
                <span v-if="currentPlanFile === p.file" class="icon icon-sm check-icon" aria-hidden="true">
                  check
                </span>
              </button>
              <button
                type="button"
                class="menu-delete-btn"
                :title="`Delete ${p.file}`"
                :aria-label="`Delete ${p.file}`"
                @click="onDeleteSaved(p.file, $event)"
              >
                <span class="icon icon-sm" aria-hidden="true">delete</span>
              </button>
            </div>
            <div class="menu-divider" />
          </template>

          <div class="menu-section-label">Current plan</div>
          <button v-if="serverPlansEnabled" type="button" role="menuitem" class="menu-item" @click="onSave">
            <span class="icon icon-sm" aria-hidden="true">save</span>
            <span>{{ currentPlanFile ? `Save (${currentPlanFile})` : 'Save as…' }}</span>
          </button>
          <button
            v-if="serverPlansEnabled && currentPlanFile"
            type="button"
            role="menuitem"
            class="menu-item"
            @click="onSaveAs"
          >
            <span class="icon icon-sm" aria-hidden="true">save_as</span>
            <span>Save as…</span>
          </button>
          <button
            v-if="serverPlansEnabled && currentPlanFile"
            type="button"
            role="menuitem"
            class="menu-item"
            @click="onReloadFromDisk"
          >
            <span class="icon icon-sm" aria-hidden="true">refresh</span>
            <span>Reload from disk</span>
          </button>
          <button type="button" role="menuitem" class="menu-item" @click="onDuplicate">
            <span class="icon icon-sm" aria-hidden="true">content_copy</span>
            <span>Duplicate</span>
          </button>
          <button type="button" role="menuitem" class="menu-item" @click="onRename">
            <span class="icon icon-sm" aria-hidden="true">edit</span>
            <span>Rename</span>
          </button>

          <div class="menu-divider" />
          <div class="menu-section-label">New / Open</div>
          <button type="button" role="menuitem" class="menu-item" @click="onOpenExample">
            <span class="icon icon-sm" aria-hidden="true">description</span>
            <span>Open example plan</span>
          </button>
          <button type="button" role="menuitem" class="menu-item" @click="onNewBlank">
            <span class="icon icon-sm" aria-hidden="true">add_circle_outline</span>
            <span>New blank plan</span>
          </button>

          <div class="menu-divider" />
          <div class="menu-section-label">Backup</div>
          <button type="button" role="menuitem" class="menu-item" @click="triggerImport">
            <span class="icon icon-sm" aria-hidden="true">upload</span>
            <span>Import plan…</span>
          </button>
          <button type="button" role="menuitem" class="menu-item" @click="onExportJson">
            <span class="icon icon-sm" aria-hidden="true">download</span>
            <span>Export plan</span>
          </button>
        </div>

        <input
          ref="fileInputRef"
          type="file"
          accept="application/json,.json"
          aria-label="Import plan JSON file"
          class="sr-only"
          @change="onImportFile"
        />
      </div>

      <div v-else ref="booksMenuRef" class="plan-switcher">
        <button
          type="button"
          class="plan-switcher-btn"
          :aria-expanded="booksMenuOpen"
          @click="toggleBooksMenu"
        >
          <span class="icon icon-sm" aria-hidden="true">folder_open</span>
          <span class="plan-switcher-name">
            {{ currentBooks.name || 'Untitled books' }}
            <span v-if="currentBooksFile" class="file-hint">— {{ currentBooksFile }}</span>
          </span>
          <span class="icon icon-sm" aria-hidden="true">expand_more</span>
        </button>

        <div v-if="booksMenuOpen" class="plan-menu" role="menu">
          <template v-if="serverBooksEnabled && savedBooks.length > 0">
            <div class="menu-section-header">
              <span class="menu-section-label">Saved books</span>
              <button
                type="button"
                class="menu-refresh-btn"
                title="Refresh saved books from disk"
                aria-label="Refresh saved books from disk"
                @click="onRefreshSavedBooks"
              >
                <span class="icon icon-xs" aria-hidden="true">refresh</span>
              </button>
            </div>
            <div v-for="b in savedBooks" :key="b.file" class="menu-saved-row">
              <button
                type="button"
                role="menuitem"
                class="menu-item menu-saved-btn"
                :class="{ active: currentBooksFile === b.file }"
                @click="selectSavedBook(b.file)"
              >
                <span class="menu-item-label">{{ b.name || b.file }}</span>
                <span v-if="currentBooksFile === b.file" class="icon icon-sm check-icon" aria-hidden="true">
                  check
                </span>
              </button>
              <button
                type="button"
                class="menu-delete-btn"
                :title="`Delete ${b.file}`"
                :aria-label="`Delete ${b.file}`"
                @click="onDeleteSavedBook(b.file, $event)"
              >
                <span class="icon icon-sm" aria-hidden="true">delete</span>
              </button>
            </div>
            <div class="menu-divider" />
          </template>

          <div class="menu-section-label">Current books</div>
          <button v-if="serverBooksEnabled" type="button" role="menuitem" class="menu-item" @click="onSaveBooks">
            <span class="icon icon-sm" aria-hidden="true">save</span>
            <span>{{ currentBooksFile ? `Save (${currentBooksFile})` : 'Save as…' }}</span>
          </button>
          <button
            v-if="serverBooksEnabled && currentBooksFile"
            type="button"
            role="menuitem"
            class="menu-item"
            @click="onSaveBooksAs"
          >
            <span class="icon icon-sm" aria-hidden="true">save_as</span>
            <span>Save as…</span>
          </button>
          <button
            v-if="serverBooksEnabled && currentBooksFile"
            type="button"
            role="menuitem"
            class="menu-item"
            @click="onReloadBooks"
          >
            <span class="icon icon-sm" aria-hidden="true">refresh</span>
            <span>Reload from disk</span>
          </button>
          <button type="button" role="menuitem" class="menu-item" @click="onRenameBooks">
            <span class="icon icon-sm" aria-hidden="true">edit</span>
            <span>Rename</span>
          </button>
          <button type="button" role="menuitem" class="menu-item" @click="onNewBooks">
            <span class="icon icon-sm" aria-hidden="true">add_circle_outline</span>
            <span>New books file</span>
          </button>

          <div class="menu-divider" />
          <div class="menu-section-label">Backup</div>
          <button type="button" role="menuitem" class="menu-item" @click="triggerBooksImport">
            <span class="icon icon-sm" aria-hidden="true">upload</span>
            <span>Import books…</span>
          </button>
          <button type="button" role="menuitem" class="menu-item" @click="onExportBooksJson">
            <span class="icon icon-sm" aria-hidden="true">download</span>
            <span>Export books</span>
          </button>
        </div>

        <input
          ref="booksFileInputRef"
          type="file"
          accept="application/json,.json"
          aria-label="Import books JSON file"
          class="sr-only"
          @change="onImportBooksFile"
        />
      </div>
    </div>

    <nav class="mode-switcher" aria-label="Workspace mode">
      <button
        type="button"
        class="mode-btn"
        :class="{ active: appMode === 'plan' }"
        @click="setMode('plan')"
      >
        Plan
      </button>
      <button
        type="button"
        class="mode-btn"
        :class="{ active: appMode === 'books' }"
        @click="setMode('books')"
      >
        Books
      </button>
      <button
        type="button"
        class="mode-btn"
        :class="{ active: appMode === 'calculators' }"
        @click="setMode('calculators')"
      >
        Calculators
      </button>
    </nav>

    <div class="header-right">
      <span
        v-if="carryNotice"
        class="carry-notice"
        :class="{ 'carry-notice-err': !carryNotice.carried }"
        :role="carryNotice.carried ? 'status' : 'alert'"
      >
        {{ carryNotice.message }}
      </span>
      <button
        v-if="appMode === 'books'"
        type="button"
        class="carry-btn"
        @click="onCarryOpening"
      >
        <span class="icon icon-sm" aria-hidden="true">arrow_forward</span>
        <span>Carry opening to plan</span>
      </button>
      <ForecastButton v-else />

      <button
        type="button"
        class="header-icon-btn"
        :class="{ active: showFormLines }"
        :title="showFormLines ? 'Hide tax form lines' : 'Show tax form lines'"
        :aria-label="showFormLines ? 'Hide tax form lines' : 'Show tax form lines'"
        :aria-pressed="showFormLines"
        @click="toggleFormLines"
      >
        <span class="icon" aria-hidden="true">info</span>
      </button>

      <button
        type="button"
        class="header-icon-btn"
        :title="themeMode === 'light' ? 'Switch to dark theme' : 'Switch to light theme'"
        :aria-label="themeMode === 'light' ? 'Switch to dark theme' : 'Switch to light theme'"
        @click="toggleTheme"
      >
        <span class="icon" aria-hidden="true">
          {{ themeMode === 'light' ? 'light_mode' : 'dark_mode' }}
        </span>
      </button>

      <button
        type="button"
        class="header-icon-btn"
        :class="{ active: appMode === 'guide' }"
        title="Open guide"
        aria-label="Open guide"
        @click="openGuide()"
      >
        <span class="icon" aria-hidden="true">help</span>
      </button>
    </div>
  </header>
</template>

<style scoped>
.app-header {
  height: var(--header-height);
  padding: 0 16px;
  background: var(--color-surface-card);
  border-bottom: 1px solid var(--color-border);
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto minmax(0, 1fr);
  align-items: center;
  gap: 16px;
  position: sticky;
  top: 0;
  z-index: 30;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.brand {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  white-space: nowrap;
}

.brand-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border-radius: 6px;
  background: var(--color-on-surface);
  color: var(--color-surface-card);
  font-family: var(--font-headline);
  font-size: 12px;
  font-weight: 700;
  letter-spacing: -0.3px;
}

.brand-name {
  font-family: var(--font-headline);
  font-size: 14px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.header-divider {
  width: 1px;
  height: 20px;
  background: var(--color-border);
}

.plan-switcher {
  position: relative;
}

.plan-switcher-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 32px;
  padding: 0 10px;
  border-radius: 6px;
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
}

.plan-switcher-btn:hover {
  background: var(--color-surface-subtle);
}

.plan-switcher-name {
  max-width: 200px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.plan-menu {
  position: absolute;
  top: calc(100% + 6px);
  left: 0;
  min-width: 240px;
  padding: 6px;
  border-radius: var(--radius-default);
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  box-shadow: 0 8px 24px rgb(15 23 42 / 0.1);
  z-index: 40;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.menu-section-label {
  padding: 4px 8px;
  font-size: 11px;
  font-weight: 600;
  color: var(--color-muted);
  text-transform: uppercase;
  letter-spacing: 0.4px;
}

.menu-item {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 7px 8px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--color-on-surface);
  font-size: 13px;
  text-align: left;
  cursor: pointer;
}

.menu-item:hover {
  background: var(--color-surface-subtle);
}

.menu-item.active {
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
  font-weight: 500;
}

.menu-item-label {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.check-icon {
  color: var(--color-primary);
}

.menu-divider {
  height: 1px;
  margin: 4px 0;
  background: var(--color-border);
}

.mode-switcher {
  display: inline-flex;
  padding: 3px;
  border-radius: 8px;
  background: var(--color-surface-subtle);
  border: 1px solid var(--color-border);
}

.mode-btn {
  padding: 4px 14px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--color-on-surface-variant);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  transition: background-color var(--duration-state) ease-out, color var(--duration-state) ease-out;
}

.mode-btn.active {
  background: var(--color-surface-card);
  color: var(--color-on-surface);
  box-shadow: 0 1px 2px rgb(15 23 42 / 0.06);
}

.header-right {
  display: flex;
  align-items: center;
  justify-self: end;
  gap: 6px;
}

.header-icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: 6px;
  border: 1px solid transparent;
  background: transparent;
  color: var(--color-on-surface-variant);
  cursor: pointer;
  transition: background-color var(--duration-state) ease-out, color var(--duration-state) ease-out;
}

.header-icon-btn:hover {
  background: var(--color-surface-subtle);
  color: var(--color-on-surface);
}

.header-icon-btn.active {
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
}

.menu-section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-right: 4px;
}

.menu-refresh-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border: none;
  border-radius: 4px;
  background: transparent;
  color: var(--color-muted);
  cursor: pointer;
}

.menu-refresh-btn:hover {
  background: var(--color-surface-subtle);
  color: var(--color-on-surface);
}

.menu-saved-row {
  display: flex;
  align-items: center;
  gap: 2px;
}

.menu-saved-btn {
  flex: 1;
  min-width: 0;
}

.menu-delete-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--color-muted);
  cursor: pointer;
  flex-shrink: 0;
}

.menu-delete-btn:hover {
  background: var(--color-error-container);
  color: var(--color-error);
}

.file-hint {
  color: var(--color-muted);
  font-family: var(--font-mono);
  font-size: 11px;
  font-weight: 400;
}

.carry-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 12px;
  border: 1px solid var(--color-outline);
  border-radius: var(--radius-default);
  background: var(--color-surface-card);
  color: var(--color-on-surface);
  font-family: var(--font-body);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
}

.carry-btn:hover {
  background: var(--color-primary-container);
  border-color: var(--color-primary);
  color: var(--color-on-primary-container);
}

.carry-notice {
  font-size: 12px;
  color: var(--color-on-success-container);
  background: var(--color-success-container);
  padding: 4px 10px;
  border-radius: var(--radius-full);
}

.carry-notice-err {
  color: var(--color-on-error-container);
  background: var(--color-error-container);
}
</style>
