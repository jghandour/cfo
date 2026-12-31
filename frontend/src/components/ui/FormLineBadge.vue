<script setup lang="ts">
import { computed, watchEffect } from 'vue';
import { formatSourceLabel, loadOperationSources } from '@/stores/sources';
import { showFormLines } from '@/stores/theme';

const props = defineProps<{
  operation?: string;
  side?: 'request' | 'response';
  path?: string;
  label?: string;
}>();

watchEffect(() => {
  if (props.operation) {
    void loadOperationSources(props.operation);
  }
});

const text = computed(() => {
  if (props.label) {
    return props.label;
  }
  if (!props.operation || !props.path) {
    return null;
  }
  return formatSourceLabel(props.operation, props.side ?? 'request', props.path);
});
</script>

<template>
  <span
    v-if="showFormLines && text"
    class="form-line-badge tabular-nums"
    :title="text"
    :aria-label="text"
  >
    {{ text }}
  </span>
</template>

<style scoped>
.form-line-badge {
  display: inline-block;
  vertical-align: middle;
  max-width: 150px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  padding: 1px 6px;
  border-radius: var(--radius-sm);
  background: var(--color-surface-subtle);
  border: 1px solid var(--color-border);
  color: var(--color-on-surface-subtle);
  font-size: 11px;
  line-height: 14px;
  font-weight: 500;
  cursor: help;
}
</style>
