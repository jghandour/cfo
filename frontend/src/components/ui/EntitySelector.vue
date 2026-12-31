<script setup lang="ts">
export interface EntityCardItem {
  id: string;
  title: string;
  subtitle?: string;
  metric?: string;
  badge?: string;
}

defineProps<{
  items: readonly EntityCardItem[];
  selectedId: string | null;
}>();

const emit = defineEmits<{
  select: [id: string];
}>();
</script>

<template>
  <div class="entity-selector" role="listbox" aria-label="Select item">
    <button
      v-for="item in items"
      :key="item.id"
      type="button"
      role="option"
      class="entity-card"
      :class="{ selected: item.id === selectedId }"
      :aria-selected="item.id === selectedId"
      @click="emit('select', item.id)"
    >
      <div class="entity-card-top">
        <span class="entity-title">{{ item.title }}</span>
        <span v-if="item.metric" class="entity-metric tabular-nums">{{ item.metric }}</span>
      </div>
      <div class="entity-card-bottom">
        <span v-if="item.subtitle" class="entity-subtitle">{{ item.subtitle }}</span>
        <span v-if="item.badge" class="entity-badge">{{ item.badge }}</span>
      </div>
    </button>
  </div>
</template>

<style scoped>
.entity-selector {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: var(--space-md);
}

.entity-card {
  min-width: 220px;
  max-width: 280px;
  flex: 1 1 220px;
  text-align: left;
  padding: 12px 14px;
  border-radius: var(--radius-default);
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface);
  cursor: pointer;
  display: flex;
  flex-direction: column;
  gap: 4px;
  transition: border-color var(--duration-state) ease-out, background-color var(--duration-state) ease-out;
}

.entity-card:hover {
  border-color: var(--color-outline);
  background: var(--color-surface-subtle);
}

.entity-card.selected {
  border-color: var(--color-primary);
  border-left-width: 3px;
  background: var(--color-primary-container);
}

.entity-card-top {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}

.entity-title {
  font-family: var(--font-headline);
  font-size: 14px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.entity-metric {
  font-size: 13px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.entity-card-bottom {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.entity-subtitle {
  font-size: 12px;
  color: var(--color-on-surface-variant);
}

.entity-badge {
  font-size: 11px;
  padding: 1px 6px;
  border-radius: var(--radius-full);
  background: var(--color-surface-subtle);
  border: 1px solid var(--color-border);
  color: var(--color-on-surface-subtle);
}
</style>
