<script setup lang="ts">
import { ref } from 'vue';

const props = withDefaults(
  defineProps<{
    label?: string;
    count?: number;
    summary?: string;
    defaultOpen?: boolean;
  }>(),
  {
    label: 'Advanced',
    defaultOpen: false,
  },
);

const open = ref(props.defaultOpen);
</script>

<template>
  <div class="advanced-wrap">
    <button
      type="button"
      class="advanced-trigger"
      :aria-expanded="open"
      @click="open = !open"
    >
      <span class="icon icon-sm" aria-hidden="true">
        {{ open ? 'expand_more' : 'chevron_right' }}
      </span>
      <span class="advanced-label">
        {{ label }}<template v-if="count !== undefined"> ({{ count }})</template>
      </span>
      <span v-if="summary && !open" class="advanced-summary">{{ summary }}</span>
    </button>
    <div v-if="open" class="advanced-body">
      <slot />
    </div>
  </div>
</template>

<style scoped>
.advanced-wrap {
  margin-top: var(--space-md);
  padding-top: var(--space-sm);
  border-top: 1px solid var(--color-border);
}

.advanced-trigger {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 6px;
  margin-left: -6px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--color-on-surface-variant);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
}

.advanced-trigger:hover {
  background: var(--color-surface-subtle);
  color: var(--color-on-surface);
}

.advanced-summary {
  color: var(--color-muted);
  font-weight: 400;
  font-size: 12px;
}

.advanced-body {
  margin-top: var(--space-md);
}
</style>
