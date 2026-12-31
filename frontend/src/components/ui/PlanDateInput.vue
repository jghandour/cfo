<script setup lang="ts">
import { computed } from 'vue';
import {
  buildPlanDateOptions,
  optionKeyOf,
  unwrapYearAfter,
  wrapYearAfter,
  type PlanDate,
  type PlanDateContext,
} from '@/lib/planDate';
import { currentPlan } from '@/stores/planStore';

const props = withDefaults(
  defineProps<{
    modelValue: PlanDate | null | undefined;
    id?: string;
    emptyLabel?: string;
    context?: PlanDateContext;
    compact?: boolean;
    ariaLabel?: string;
  }>(),
  {
    emptyLabel: 'Start of plan',
    compact: false,
  },
);

const emit = defineEmits<{
  'update:modelValue': [value: PlanDate | null];
}>();

const options = computed(() => buildPlanDateOptions(currentPlan.value, props.context));
const unwrapped = computed(() => unwrapYearAfter(props.modelValue));
const selectedKey = computed(() => optionKeyOf(props.modelValue));

const isDate = computed(() => unwrapped.value.inner?._type === 'DATE');
const isAge = computed(
  () =>
    unwrapped.value.inner?._type === 'AGE' ||
    unwrapped.value.inner?._type === 'YOUNGEST_DEPENDANT_AGE',
);
const canYearAfter = computed(() => Boolean(unwrapped.value.inner) && !isDate.value);

const dateValue = computed(() =>
  unwrapped.value.inner?._type === 'DATE' ? unwrapped.value.inner.date : '',
);

const ageValue = computed(() => {
  const inner = unwrapped.value.inner;
  if (inner?._type === 'AGE' || inner?._type === 'YOUNGEST_DEPENDANT_AGE') {
    return inner.age;
  }
  return 65;
});

function onSelectChange(event: Event): void {
  const key = (event.target as HTMLSelectElement).value;
  if (!key) {
    emit('update:modelValue', null);
    return;
  }
  const opt = options.value.find((o) => o.key === key);
  if (!opt) {
    return;
  }
  const built = opt.build();
  const next = built._type === 'DATE' ? built : wrapYearAfter(built as Exclude<PlanDate, { _type: 'YEAR_AFTER' }>, unwrapped.value.yearAfter);
  emit('update:modelValue', next);
}

function onDateInput(event: Event): void {
  const date = (event.target as HTMLInputElement).value;
  emit('update:modelValue', { _type: 'DATE', date });
}

function onAgeInput(event: Event): void {
  const age = Number((event.target as HTMLInputElement).value);
  const inner = unwrapped.value.inner;
  if (!Number.isFinite(age) || !inner) {
    return;
  }
  if (inner._type === 'AGE') {
    emit('update:modelValue', wrapYearAfter({ ...inner, age }, unwrapped.value.yearAfter));
  } else if (inner._type === 'YOUNGEST_DEPENDANT_AGE') {
    emit('update:modelValue', wrapYearAfter({ ...inner, age }, unwrapped.value.yearAfter));
  }
}

function toggleYearAfter(): void {
  if (!unwrapped.value.inner || isDate.value) {
    return;
  }
  emit('update:modelValue', wrapYearAfter(unwrapped.value.inner, !unwrapped.value.yearAfter));
}

function clear(): void {
  emit('update:modelValue', null);
}
</script>

<template>
  <div class="plan-date-control" :class="{ compact }">
    <div class="plan-date-main">
      <select
        :id="id"
        class="plan-date-select"
        :value="selectedKey"
        :aria-label="ariaLabel ?? 'Plan date'"
        @change="onSelectChange"
      >
        <option value="">{{ emptyLabel }}</option>
        <option v-for="opt in options" :key="opt.key" :value="opt.key">
          {{ opt.label }}
        </option>
      </select>

      <input
        v-if="isDate"
        type="date"
        class="plan-date-param tabular-nums"
        :value="dateValue"
        aria-label="Date"
        @input="onDateInput"
      />

      <input
        v-else-if="isAge"
        type="number"
        min="0"
        max="120"
        class="plan-date-param plan-date-age tabular-nums"
        :value="ageValue"
        aria-label="Age"
        @input="onAgeInput"
      />
    </div>

    <div v-if="unwrapped.inner" class="plan-date-modifiers">
      <button
        v-if="canYearAfter"
        type="button"
        class="jan-after-btn"
        :class="{ active: unwrapped.yearAfter }"
        :aria-pressed="unwrapped.yearAfter"
        title="Start or end on January 1 of the following year"
        @click="toggleYearAfter"
      >
        <span class="icon icon-xs" aria-hidden="true">
          {{ unwrapped.yearAfter ? 'check' : 'event_repeat' }}
        </span>
        <span>Jan after</span>
      </button>

      <button
        type="button"
        class="clear-btn"
        aria-label="Clear date"
        title="Clear date"
        @click="clear"
      >
        <span class="icon icon-xs" aria-hidden="true">close</span>
      </button>
    </div>
  </div>
</template>

<style scoped>
.plan-date-control {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.plan-date-control.compact {
  flex-direction: column;
  align-items: stretch;
}

.plan-date-main {
  display: flex;
  align-items: center;
  gap: 6px;
  flex: 1;
  min-width: 0;
}

.plan-date-select {
  flex: 1;
  min-width: 140px;
  height: 36px;
  padding: 0 10px;
  border-radius: 6px;
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface);
  font-family: var(--font-body);
  font-size: 13px;
}

.plan-date-select:focus,
.plan-date-param:focus {
  outline: none;
  border-color: var(--color-primary);
  box-shadow: 0 0 0 1px var(--color-primary);
}

.plan-date-param {
  height: 36px;
  padding: 0 10px;
  border-radius: 6px;
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface);
  font-size: 13px;
}

.plan-date-age {
  width: 72px;
}

.plan-date-modifiers {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.jan-after-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 28px;
  padding: 0 8px;
  border-radius: var(--radius-full);
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface-variant);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
  transition: background-color var(--duration-state) ease-out, border-color var(--duration-state) ease-out;
}

.jan-after-btn:hover {
  background: var(--color-surface-subtle);
}

.jan-after-btn.active {
  background: var(--color-primary-container);
  border-color: var(--color-primary);
  color: var(--color-on-primary-container);
}

.clear-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border: none;
  border-radius: var(--radius-full);
  background: transparent;
  color: var(--color-muted);
  cursor: pointer;
}

.clear-btn:hover {
  background: var(--color-surface-subtle);
  color: var(--color-on-surface);
}
</style>
