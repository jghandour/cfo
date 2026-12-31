<script setup lang="ts">
import { onMounted, onUnmounted } from 'vue';
import { appMode, selectPlanView } from '@/stores/navigation';
import { isForecasting, isPlanDirty, lastProblem, locateErrorView, runForecast } from '@/stores/planStore';

async function triggerForecast(): Promise<void> {
  const ok = await runForecast();
  if (ok) {
    selectPlanView('results');
  } else {
    const firstErr = lastProblem.value?.errors?.[0];
    if (firstErr?.field) {
      selectPlanView(locateErrorView(firstErr.field));
    }
  }
}

function onKeydown(event: KeyboardEvent): void {
  if (appMode.value !== 'plan') {
    return;
  }
  if ((event.metaKey || event.ctrlKey) && event.key === 'Enter') {
    event.preventDefault();
    void triggerForecast();
  }
}

onMounted(() => window.addEventListener('keydown', onKeydown));
onUnmounted(() => window.removeEventListener('keydown', onKeydown));
</script>

<template>
  <button
    v-if="appMode === 'plan'"
    id="calculate"
    type="button"
    class="forecast-btn"
    :class="{ dirty: isPlanDirty, clean: !isPlanDirty }"
    :disabled="isForecasting"
    :title="isPlanDirty ? 'Run forecast (⌘+Enter / Ctrl+Enter)' : 'Results are up to date (⌘+Enter to re-run)'"
    @click="triggerForecast"
  >
    <span class="icon icon-sm" aria-hidden="true">
      {{ isForecasting ? 'hourglass_top' : isPlanDirty ? 'play_arrow' : 'check_circle' }}
    </span>
    <span>{{ isForecasting ? 'Forecasting…' : 'Forecast' }}</span>
    <span v-if="isPlanDirty && !isForecasting" class="dirty-dot" aria-hidden="true" />
  </button>
</template>

<style scoped>
.forecast-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 14px;
  border-radius: 6px;
  font-family: var(--font-body);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  transition:
    background-color var(--duration-state) ease-out,
    border-color var(--duration-state) ease-out,
    opacity var(--duration-state) ease-out;
}

.forecast-btn.dirty {
  background: var(--color-primary);
  border: 1px solid var(--color-primary);
  color: var(--color-on-primary);
}

.forecast-btn.dirty:hover:not(:disabled) {
  opacity: 0.92;
}

.forecast-btn.clean {
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  color: var(--color-on-surface-variant);
}

.forecast-btn.clean:hover:not(:disabled) {
  background: var(--color-surface-subtle);
  color: var(--color-on-surface);
}

.forecast-btn.clean .icon {
  color: var(--color-success);
}

.forecast-btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.dirty-dot {
  width: 6px;
  height: 6px;
  border-radius: var(--radius-full);
  background: var(--color-on-primary);
  opacity: 0.9;
}
</style>
