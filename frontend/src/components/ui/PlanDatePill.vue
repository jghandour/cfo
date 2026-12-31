<script setup lang="ts">
import { computed } from 'vue';
import { formatPlanDate, type PlanDate } from '@/lib/planDate';
import { currentPlan } from '@/stores/planStore';

const props = withDefaults(
  defineProps<{
    value: PlanDate | null | undefined;
    emptyLabel?: string;
  }>(),
  {
    emptyLabel: '—',
  },
);

const label = computed(() => formatPlanDate(props.value, currentPlan.value, props.emptyLabel));
const isDate = computed(() => props.value?._type === 'DATE');
</script>

<template>
  <span class="plan-date-pill" :class="{ 'tabular-nums': isDate, muted: !value }">
    {{ label }}
  </span>
</template>

<style scoped>
.plan-date-pill {
  display: inline-flex;
  align-items: center;
  padding: 2px 8px;
  border-radius: var(--radius-full);
  background: var(--color-surface-subtle);
  border: 1px solid var(--color-border);
  color: var(--color-on-surface);
  font-size: 12px;
  line-height: 16px;
  white-space: nowrap;
}

.plan-date-pill.muted {
  color: var(--color-muted);
}
</style>
