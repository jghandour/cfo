<script setup lang="ts">
import { dollarBasis } from '@/stores/theme';
import { openGuide } from '@/stores/navigation';

defineProps<{
  title: string;
  subtitle?: string;
  guide?: string;
  dollars?: boolean;
}>();
</script>

<template>
  <header class="page-header">
    <div class="page-header-left">
      <div class="page-header-title-row">
        <h1>{{ title }}</h1>
        <button
          v-if="guide"
          type="button"
          class="guide-link"
          :title="`Open ${title} guide`"
          @click="openGuide(guide)"
        >
          <span class="icon icon-sm" aria-hidden="true">help</span>
          <span>Guide</span>
        </button>
      </div>
      <p v-if="subtitle" class="page-subtitle">{{ subtitle }}</p>
    </div>
    <div class="page-header-actions">
      <div v-if="dollars" class="dollars-toggle" role="group" aria-label="Dollar basis">
        <button
          id="dollarsNominal"
          type="button"
          class="dollars-btn"
          :class="{ active: dollarBasis === 'nominal' }"
          @click="dollarBasis = 'nominal'"
        >
          Nominal
        </button>
        <button
          id="dollarsReal"
          type="button"
          class="dollars-btn"
          :class="{ active: dollarBasis === 'real' }"
          @click="dollarBasis = 'real'"
        >
          Real ($)
        </button>
      </div>
      <slot name="actions" />
    </div>
  </header>
</template>

<style scoped>
.page-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-md);
  margin-bottom: var(--space-lg);
}

.page-header-title-row {
  display: flex;
  align-items: center;
  gap: var(--space-sm);
}

.page-header h1 {
  font-size: 24px;
  line-height: 30px;
  font-weight: 600;
  letter-spacing: -0.4px;
  color: var(--color-on-surface);
}

.page-subtitle {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--color-on-surface-variant);
}

.guide-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  border-radius: var(--radius-full);
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface-variant);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  transition: background-color var(--duration-state) ease-out, color var(--duration-state) ease-out;
}

.guide-link:hover {
  background: var(--color-surface-subtle);
  color: var(--color-on-surface);
}

.page-header-actions {
  display: flex;
  align-items: center;
  gap: var(--space-sm);
  flex-shrink: 0;
}

.dollars-toggle {
  display: inline-flex;
  padding: 2px;
  border-radius: 6px;
  background: var(--color-surface-subtle);
  border: 1px solid var(--color-border);
}

.dollars-btn {
  padding: 4px 10px;
  border: none;
  border-radius: 4px;
  background: transparent;
  color: var(--color-on-surface-variant);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  transition: background-color var(--duration-state) ease-out, color var(--duration-state) ease-out;
}

.dollars-btn.active {
  background: var(--color-surface-card);
  color: var(--color-on-surface);
  box-shadow: 0 1px 2px rgb(15 23 42 / 0.06);
}
</style>
