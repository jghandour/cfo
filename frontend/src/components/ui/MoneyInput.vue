<script setup lang="ts">
import { computed, ref } from 'vue';
import { Money } from '@/lib/format';

const props = defineProps<{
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

const displayValue = computed(() => {
  if (focused.value) {
    return draft.value;
  }
  if (props.modelValue === null || props.modelValue === undefined) {
    return '';
  }
  return Money.format(props.modelValue);
});

function onFocus(): void {
  focused.value = true;
  draft.value =
    props.modelValue === null || props.modelValue === undefined ? '' : String(props.modelValue);
}

function onInput(event: Event): void {
  const raw = (event.target as HTMLInputElement).value;
  draft.value = raw;
  const cleaned = raw.replace(/[$,\s]/g, '');
  if (cleaned === '') {
    emit('update:modelValue', null);
    return;
  }
  const parsed = Number(cleaned);
  if (Number.isFinite(parsed)) {
    emit('update:modelValue', parsed);
  }
}

function onBlur(): void {
  focused.value = false;
}
</script>

<template>
  <input
    :id="id"
    type="text"
    inputmode="decimal"
    class="field-input tabular-nums"
    :value="displayValue"
    :placeholder="placeholder"
    :disabled="disabled"
    :aria-label="ariaLabel"
    @focus="onFocus"
    @input="onInput"
    @blur="onBlur"
  />
</template>

<style scoped>
.field-input {
  width: 100%;
  height: 36px;
  padding: 0 12px;
  border-radius: 6px;
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface);
  font-size: 13px;
  transition: border-color var(--duration-state) ease-out;
}

.field-input:focus {
  outline: none;
  border-color: var(--color-primary);
  box-shadow: 0 0 0 1px var(--color-primary);
}

.field-input:disabled {
  background: var(--color-surface-subtle);
  color: var(--color-muted);
  cursor: not-allowed;
}
</style>
