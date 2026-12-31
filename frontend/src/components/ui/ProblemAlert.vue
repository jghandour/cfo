<script setup lang="ts">
import type { ProblemDetail } from '@/api/client';
import { locateErrorView } from '@/stores/planStore';
import { appMode, selectPlanView } from '@/stores/navigation';

defineProps<{
  problem: ProblemDetail | null;
}>();

function jumpToField(field: string): void {
  selectPlanView(locateErrorView(field));
}
</script>

<template>
  <div v-if="problem" id="errors" class="problem-alert" role="alert">
    <div class="problem-header">
      <span class="icon icon-sm" aria-hidden="true">error</span>
      <strong>{{ problem.title ?? 'Check the inputs below' }}</strong>
    </div>
    <p v-if="problem.detail && !(problem.errors && problem.errors.length)" class="problem-detail">
      {{ problem.detail }}
    </p>
    <ul v-if="problem.errors && problem.errors.length" class="problem-list">
      <li v-for="(err, idx) in problem.errors" :key="`${err.field}-${idx}`">
        <button
          v-if="appMode === 'plan'"
          type="button"
          class="problem-link"
          @click="jumpToField(err.field)"
        >
          <code class="tabular-nums">{{ err.field }}</code>
        </button>
        <code v-else class="problem-field tabular-nums">{{ err.field }}</code>
        <span class="problem-sep" aria-hidden="true">: </span>
        <span>{{ err.message }}</span>
      </li>
    </ul>
  </div>
</template>

<style scoped>
.problem-alert {
  margin-bottom: var(--space-md);
  padding: 12px 16px;
  border-radius: var(--radius-default);
  border: 1px solid var(--color-error);
  border-left-width: 3px;
  background: var(--color-error-container);
  color: var(--color-on-error-container);
}

.problem-header {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.problem-detail {
  margin: 6px 0 0;
  font-size: 13px;
}

.problem-list {
  margin: 8px 0 0;
  padding-left: 20px;
  font-size: 13px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.problem-link {
  padding: 0;
  border: none;
  background: transparent;
  color: inherit;
  text-decoration: underline;
  cursor: pointer;
  font-size: 12px;
}

.problem-field {
  font-size: 12px;
  font-weight: 600;
}

.problem-sep {
  margin-right: 2px;
}
</style>
