<script setup lang="ts">
import { computed, ref } from 'vue';

const props = defineProps<{
  /** Stored as a decimal fraction (0.025 = 2.5%), edited as percentage points (2.5). */
  modelValue: number | null | undefined;
  id?: string;
  placeholder?: string;
  disabled?: boolean;
  ariaLabel?: string;
}>();

const emit = defineEmits<{
  'update:modelValue': [value: number | null];
}>();

const focused = ref(false);
const draft = ref('');

function fractionToPercentText(fraction: number): string {
  const scaled = Math.round(fraction * 1_000_000) / 10_000;
  return String(scaled);
}

function percentTextToFraction(text: string): number | null {
  const trimmed = text.trim();
  if (trimmed === '') {
    return null;
  }
  const parsed = Number(trimmed);
  if (!Number.isFinite(parsed)) {
    return null;
  }
  return Math.round(parsed * 10_000) / 1_000_000;
}

const displayValue = computed(() => {
  if (focused.value) {
    return draft.value;
  }
  if (props.modelValue === null || props.modelValue === undefined) {
    return '';
  }
  return fractionToPercentText(props.modelValue);
});

function onFocus(): void {
  focused.value = true;
  draft.value =
    props.modelValue === null || props.modelValue === undefined
      ? ''
      : fractionToPercentText(props.modelValue);
}

function onInput(event: Event): void {
  const raw = (event.target as HTMLInputElement).value;
  draft.value = raw;
  const fraction = percentTextToFraction(raw);
  if (raw.trim() === '' || fraction !== null) {
    emit('update:modelValue', fraction);
  }
}

function stepPercent(deltaPoints: number): void {
  const currentPoints =
    props.modelValue === null || props.modelValue === undefined
      ? 0
      : Math.round(props.modelValue * 1_000_000) / 10_000;
  const nextPoints = Math.round((currentPoints + deltaPoints) * 10_000) / 10_000;
  draft.value = String(nextPoints);
  emit('update:modelValue', Math.round(nextPoints * 10_000) / 1_000_000);
}

function onKeydown(event: KeyboardEvent): void {
  if (event.key === 'ArrowUp' || event.key === 'ArrowDown') {
    event.preventDefault();
    const step = event.shiftKey ? 1 : 0.1;
    stepPercent(event.key === 'ArrowUp' ? step : -step);
  }
}

function onBlur(): void {
  focused.value = false;
}
</script>

<template>
  <div class="rate-input-wrap" :class="{ disabled }">
    <input
      :id="id"
      type="text"
      inputmode="decimal"
      class="rate-input tabular-nums"
      :value="displayValue"
      :placeholder="placeholder"
      :disabled="disabled"
      :aria-label="ariaLabel"
      @focus="onFocus"
      @input="onInput"
      @keydown="onKeydown"
      @blur="onBlur"
    />
    <span class="rate-suffix" aria-hidden="true">%</span>
  </div>
</template>

<style scoped>
.rate-input-wrap {
  display: flex;
  align-items: stretch;
  height: 36px;
  border-radius: 6px;
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  overflow: hidden;
  transition: border-color var(--duration-state) ease-out;
}

.rate-input-wrap:focus-within {
  border-color: var(--color-primary);
  box-shadow: 0 0 0 1px var(--color-primary);
}

.rate-input-wrap.disabled {
  background: var(--color-surface-subtle);
}

.rate-input {
  flex: 1;
  min-width: 0;
  padding: 0 10px;
  border: none;
  background: transparent;
  color: var(--color-on-surface);
  font-size: 13px;
}

.rate-input:focus {
  outline: none;
}

.rate-suffix {
  display: inline-flex;
  align-items: center;
  padding: 0 10px;
  border-left: 1px solid var(--color-border);
  background: var(--color-surface-subtle);
  color: var(--color-on-surface-subtle);
  font-size: 12px;
  font-weight: 500;
}
</style>
