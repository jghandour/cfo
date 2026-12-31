<script setup lang="ts">
import { openGuide } from '@/stores/navigation';

defineProps<{
  title?: string;
  subtitle?: string;
  guide?: string;
  accent?: 'none' | 'selected' | 'funded' | 'shortfall';
}>();
</script>

<template>
  <section class="section-card" :class="accent && accent !== 'none' ? `accent-${accent}` : undefined">
    <header v-if="title || $slots.actions" class="section-card-header">
      <div class="section-card-headings">
        <div class="section-card-title-row">
          <h2 v-if="title">{{ title }}</h2>
          <button
            v-if="guide"
            type="button"
            class="card-guide-btn"
            :title="`Open ${title ?? 'section'} guide`"
            @click="openGuide(guide)"
          >
            <span class="icon icon-xs" aria-hidden="true">help</span>
          </button>
        </div>
        <p v-if="subtitle" class="section-card-subtitle">{{ subtitle }}</p>
      </div>
      <div v-if="$slots.actions" class="section-card-actions">
        <slot name="actions" />
      </div>
    </header>
    <div class="section-card-body">
      <slot />
    </div>
  </section>
</template>

<style scoped>
.section-card {
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
}

.section-card.accent-selected {
  border-left: 3px solid var(--color-primary);
}

.section-card.accent-funded {
  border-left: 3px solid var(--color-success);
  background: var(--color-success-container);
}

.section-card.accent-shortfall {
  border-left: 3px solid var(--color-error);
  background: var(--color-error-container);
}

.section-card-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-md);
  padding: 16px 20px;
  border-bottom: 1px solid var(--color-border);
}

.section-card-title-row {
  display: flex;
  align-items: center;
  gap: 6px;
}

.section-card-header h2 {
  font-size: 16px;
  line-height: 22px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.section-card-subtitle {
  margin: 2px 0 0;
  font-size: 12px;
  color: var(--color-on-surface-variant);
}

.card-guide-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border: none;
  border-radius: var(--radius-full);
  background: transparent;
  color: var(--color-muted);
  cursor: pointer;
}

.card-guide-btn:hover {
  background: var(--color-surface-subtle);
  color: var(--color-on-surface);
}

.section-card-actions {
  display: flex;
  align-items: center;
  gap: var(--space-sm);
  flex-shrink: 0;
}

.section-card-body {
  padding: 20px;
}
</style>
