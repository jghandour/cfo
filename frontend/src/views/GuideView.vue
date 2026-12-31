<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, reactive, ref, watch } from 'vue';
import { getJson, getText } from '@/api/client';
import { activeGuideSection, previousLocation, returnFromGuide, setGuideSection } from '@/stores/navigation';

interface GuideEntry {
  name: string;
  title: string;
  operations?: string[];
}

interface GuideArea {
  area: string;
  title: string;
  sections: GuideEntry[];
}

interface GuideIndex {
  areas: GuideArea[];
}

const areas = ref<GuideArea[]>([]);
const searchQuery = ref('');
const collapsedAreas = reactive<Record<string, boolean>>({});
const selected = ref<{ area: string; name: string; title: string } | null>(null);
const proseRef = ref<HTMLElement | null>(null);
const sectionHtml = ref('');
const loading = ref(false);
const errorText = ref<string | null>(null);

const totalSections = computed(() =>
  areas.value.reduce((sum, a) => sum + a.sections.length, 0),
);

const filteredAreas = computed(() => {
  const q = searchQuery.value.trim().toLowerCase();
  if (!q) {
    return areas.value;
  }
  return areas.value
    .map((a) => ({
      ...a,
      sections: a.sections.filter(
        (s) =>
          s.title.toLowerCase().includes(q) ||
          s.name.toLowerCase().includes(q) ||
          (s.operations ?? []).some((op) => op.toLowerCase().includes(q)),
      ),
    }))
    .filter((a) => a.sections.length > 0);
});

let loadSeq = 0;

async function loadSection(area: string, entry: GuideEntry, anchor?: string, recordHistory = true): Promise<void> {
  const seq = ++loadSeq;
  selected.value = { area, name: entry.name, title: entry.title };
  if (activeGuideSection.value !== entry.name) {
    if (recordHistory) {
      setGuideSection(entry.name);
    } else {
      activeGuideSection.value = entry.name;
    }
  }
  loading.value = true;
  errorText.value = null;
  try {
    const html = await getText(
      `/api/v1/guide/sections/${encodeURIComponent(area)}/${encodeURIComponent(entry.name)}?format=html`,
      'text/html',
    );
    if (seq !== loadSeq) return;
    sectionHtml.value = html;
  } catch (err) {
    if (seq !== loadSeq) return;
    sectionHtml.value = '';
    errorText.value = err instanceof Error ? err.message : 'Unable to load guide section.';
  } finally {
    if (seq === loadSeq) {
      loading.value = false;
    }
  }
  if (anchor && seq === loadSeq) {
    await nextTick();
    if (seq === loadSeq) {
      scrollToAnchor(anchor);
    }
  }
}

function findSection(sectionId: string): { area: string; entry: GuideEntry } | null {
  for (const a of areas.value) {
    const found = a.sections.find(
      (s) =>
        s.name === sectionId ||
        `${a.area}/${s.name}` === sectionId ||
        (s.operations ?? []).includes(sectionId),
    );
    if (found) {
      return { area: a.area, entry: found };
    }
  }
  return null;
}

function scrollToAnchor(anchor: string): boolean {
  if (!anchor || !proseRef.value) return false;
  const target = Array.from(proseRef.value.querySelectorAll<HTMLElement>('[id]')).find(
    (el) => el.id === anchor,
  );
  if (!target) return false;
  target.scrollIntoView?.({ behavior: 'smooth', block: 'start' });
  return true;
}

function navigateToTarget(rawTarget: string, fallbackToFirst = false, recordHistory = true): boolean {
  const target = rawTarget.trim();
  if (target) {
    const hashIdx = target.indexOf('#');
    const sectionPart = hashIdx >= 0 ? target.slice(0, hashIdx) : target;
    const anchorPart = hashIdx >= 0 ? target.slice(hashIdx + 1) : undefined;
    const match = findSection(sectionPart);
    if (match) {
      collapsedAreas[match.area] = false;
      if (
        selected.value?.area === match.area &&
        selected.value?.name === match.entry.name &&
        !loading.value &&
        sectionHtml.value
      ) {
        if (activeGuideSection.value !== match.entry.name) {
          if (recordHistory) {
            setGuideSection(match.entry.name);
          } else {
            activeGuideSection.value = match.entry.name;
          }
        }
        if (anchorPart) {
          scrollToAnchor(anchorPart);
        }
        return true;
      }
      void loadSection(match.area, match.entry, anchorPart, recordHistory);
      return true;
    }
    if (!anchorPart && scrollToAnchor(sectionPart)) {
      return true;
    }
  }
  if (fallbackToFirst) {
    const firstArea = areas.value[0];
    const firstSection = firstArea?.sections[0];
    if (firstArea && firstSection) {
      void loadSection(firstArea.area, firstSection, undefined, recordHistory);
      return true;
    }
  }
  return false;
}

function readUrlHashTarget(): string {
  const hash = window.location.hash;
  if (!hash || hash.length <= 1) return '';
  try {
    return decodeURIComponent(hash.slice(1));
  } catch {
    return hash.slice(1);
  }
}

function onProseClick(event: MouseEvent): void {
  if (event.metaKey || event.ctrlKey || event.shiftKey || event.altKey || event.button !== 0) {
    return;
  }
  const el = event.target as HTMLElement | null;
  const link = el?.closest<HTMLAnchorElement>('a[href]');
  if (!link) return;
  const rawHref = link.getAttribute('href') ?? '';
  if (!rawHref.startsWith('/guide#') && !rawHref.startsWith('#')) {
    return;
  }
  event.preventDefault();
  const isInPageAnchor = rawHref.startsWith('#');
  const hashIdx = rawHref.indexOf('#');
  let target = rawHref.slice(hashIdx + 1);
  try {
    target = decodeURIComponent(target);
  } catch {
    // keep raw target
  }
  const navigated = isInPageAnchor ? scrollToAnchor(target) : navigateToTarget(target, false);
  if (navigated && window.location.pathname === '/guide') {
    const hashTarget =
      isInPageAnchor && selected.value ? `${selected.value.name}#${target}` : target;
    const encodedHash = hashTarget
      .split('#')
      .map((part) => encodeURIComponent(part))
      .join('#');
    window.history.replaceState(window.history.state, '', `/guide#${encodedHash}`);
  }
}

function onHashChange(): void {
  const target = readUrlHashTarget();
  if (target) {
    navigateToTarget(target, false, false);
  }
}

function selectById(sectionId: string | null): void {
  if (!areas.value.length) return;
  navigateToTarget(sectionId ?? '', true, false);
}

onMounted(async () => {
  window.addEventListener('hashchange', onHashChange);
  try {
    const index = await getJson<GuideIndex>('/api/v1/guide?audience=page');
    areas.value = index.areas ?? [];
    const initial = activeGuideSection.value || readUrlHashTarget() || null;
    selectById(initial);
  } catch (err) {
    errorText.value = err instanceof Error ? err.message : 'Unable to load guide index.';
  }
});

onUnmounted(() => {
  window.removeEventListener('hashchange', onHashChange);
});

watch(activeGuideSection, (next) => {
  if (next && selected.value?.name !== next) {
    selectById(next);
  }
});
</script>

<template>
  <div class="guide-layout">
    <aside class="guide-sidebar" aria-label="Guide sections">
      <button
        v-if="previousLocation"
        type="button"
        class="guide-back-btn"
        @click="returnFromGuide"
      >
        <span class="icon icon-sm" aria-hidden="true">arrow_back</span>
        <span>
          Back to
          {{
            previousLocation.mode === 'calculators'
              ? 'Calculators'
              : previousLocation.mode === 'books'
                ? 'Books'
                : 'Plan'
          }}
        </span>
      </button>

      <div class="guide-search-wrap">
        <span class="icon icon-sm search-icon" aria-hidden="true">search</span>
        <input
          v-model="searchQuery"
          type="search"
          class="guide-search"
          placeholder="Filter sections…"
          aria-label="Filter guide sections"
        />
      </div>

      <div class="guide-meta">
        <span>Documentation</span>
        <span class="tabular-nums">{{ totalSections }} sections</span>
      </div>

      <div class="guide-groups">
        <div v-for="area in filteredAreas" :key="area.area" class="guide-group">
          <button
            type="button"
            class="guide-group-header"
            :aria-expanded="!collapsedAreas[area.area]"
            @click="collapsedAreas[area.area] = !collapsedAreas[area.area]"
          >
            <span class="icon icon-xs" aria-hidden="true">
              {{ collapsedAreas[area.area] ? 'chevron_right' : 'expand_more' }}
            </span>
            <span class="guide-group-title">{{ area.title }}</span>
            <span class="guide-count tabular-nums">{{ area.sections.length }}</span>
          </button>

          <div v-if="!collapsedAreas[area.area]" class="guide-group-items">
            <button
              v-for="entry in area.sections"
              :key="`${area.area}/${entry.name}`"
              type="button"
              class="guide-item"
              :class="{ active: selected?.area === area.area && selected?.name === entry.name }"
              @click="loadSection(area.area, entry)"
            >
              {{ entry.title }}
            </button>
          </div>
        </div>
      </div>
    </aside>

    <article class="guide-reader" tabindex="0">
      <p v-if="errorText" class="guide-error" role="alert">{{ errorText }}</p>
      <p v-else-if="loading" class="guide-loading">Loading section…</p>
      <!-- eslint-disable-next-line vue/no-v-html -->
      <div v-else ref="proseRef" class="guide-prose" @click="onProseClick" v-html="sectionHtml" />
    </article>
  </div>
</template>

<style scoped>
.guide-layout {
  display: grid;
  grid-template-columns: 260px minmax(0, 1fr);
  gap: var(--space-lg);
  align-items: start;
}

.guide-sidebar {
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  padding: 12px;
  position: sticky;
  top: calc(var(--header-height) + var(--space-lg));
  max-height: calc(100vh - var(--header-height) - 48px);
  overflow-y: auto;
}

.guide-back-btn {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  padding: 7px 10px;
  margin-bottom: 10px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: var(--color-surface-subtle);
  color: var(--color-primary);
  font-size: 12px;
  font-weight: 500;
  text-align: left;
  cursor: pointer;
}

.guide-back-btn:hover {
  background: var(--color-primary-container);
  border-color: var(--color-primary);
}

.guide-search-wrap {
  position: relative;
  display: flex;
  align-items: center;
  margin-bottom: 10px;
}

.search-icon {
  position: absolute;
  left: 10px;
  color: var(--color-muted);
  pointer-events: none;
}

.guide-search {
  width: 100%;
  height: 34px;
  padding: 0 10px 0 32px;
  border-radius: 6px;
  border: 1px solid var(--color-border);
  background: var(--color-surface);
  color: var(--color-on-surface);
  font-size: 13px;
}

.guide-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 4px 6px 10px;
  border-bottom: 1px solid var(--color-border);
  font-size: 11px;
  font-weight: 600;
  color: var(--color-muted);
  text-transform: uppercase;
  letter-spacing: 0.4px;
}

.guide-groups {
  margin-top: 8px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.guide-group-header {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  padding: 6px 4px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--color-on-surface);
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}

.guide-group-header:hover {
  background: var(--color-surface-subtle);
}

.guide-group-title {
  flex: 1;
  text-align: left;
}

.guide-count {
  font-size: 11px;
  color: var(--color-muted);
}

.guide-group-items {
  display: flex;
  flex-direction: column;
  gap: 1px;
  padding-left: 14px;
}

.guide-item {
  width: 100%;
  padding: 5px 8px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--color-on-surface-variant);
  font-size: 13px;
  text-align: left;
  cursor: pointer;
}

.guide-item:hover {
  background: var(--color-surface-subtle);
  color: var(--color-on-surface);
}

.guide-item.active {
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
  font-weight: 500;
}

.guide-reader {
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  padding: 28px 32px;
  min-width: 0;
}

.guide-loading {
  margin: 0;
  color: var(--color-muted);
}

.guide-error {
  margin: 0;
  color: var(--color-error);
}

.guide-prose :deep(h1) {
  font-size: 24px;
  line-height: 30px;
  margin: 0 0 14px;
}

.guide-prose :deep(h2) {
  font-size: 18px;
  line-height: 24px;
  margin: 24px 0 10px;
  padding-top: 16px;
  border-top: 1px solid var(--color-border);
}

.guide-prose :deep(h3) {
  font-size: 15px;
  line-height: 20px;
  margin: 18px 0 8px;
}

.guide-prose :deep(p),
.guide-prose :deep(li) {
  color: var(--color-on-surface-variant);
  line-height: 22px;
}

.guide-prose :deep(code) {
  font-family: var(--font-mono);
  font-size: 12px;
  padding: 1px 5px;
  border-radius: 4px;
  background: var(--color-surface-subtle);
  color: var(--color-on-surface);
}

.guide-prose :deep(table) {
  width: 100%;
  border-collapse: collapse;
  margin: 14px 0;
  font-size: 13px;
}

.guide-prose :deep(th),
.guide-prose :deep(td) {
  padding: 8px 12px;
  border-bottom: 1px solid var(--color-border);
  text-align: left;
}

.guide-prose :deep(th) {
  background: var(--color-surface-subtle);
  font-weight: 600;
  color: var(--color-on-surface);
}

.guide-prose :deep(details.guide-scope) {
  margin-top: 24px;
  padding: 12px 16px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  background: var(--color-surface-subtle);
}

.guide-prose :deep(details.guide-scope > summary) {
  cursor: pointer;
  font-size: 13px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.guide-prose :deep(details.guide-scope > ul) {
  margin: 10px 0 0;
  padding-left: 20px;
  font-size: 13px;
}

.guide-prose :deep(details.guide-scope li + li) {
  margin-top: 6px;
}
</style>
