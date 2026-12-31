<script setup lang="ts">
import AppHeader from './AppHeader.vue';
import PlanSidebar from './PlanSidebar.vue';
import BooksSidebar from './BooksSidebar.vue';
import CalculatorsSidebar from './CalculatorsSidebar.vue';
import ProblemAlert from '@/components/ui/ProblemAlert.vue';
import { appMode, sidebarCollapsed } from '@/stores/navigation';
import { lastProblem } from '@/stores/planStore';
</script>

<template>
  <div class="app-shell">
    <AppHeader />
    <div class="app-body">
      <PlanSidebar v-if="!sidebarCollapsed && appMode === 'plan'" />
      <BooksSidebar v-else-if="!sidebarCollapsed && appMode === 'books'" />
      <CalculatorsSidebar v-else-if="!sidebarCollapsed && appMode === 'calculators'" />
      <main class="app-workspace" tabindex="0">
        <ProblemAlert v-if="appMode === 'plan'" :problem="lastProblem" />
        <slot />
      </main>
    </div>
  </div>
</template>

<style scoped>
.app-shell {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  background: var(--color-surface);
}

.app-body {
  flex: 1;
  display: flex;
  min-height: calc(100vh - var(--header-height));
}

.app-workspace {
  flex: 1;
  min-width: 0;
  padding: var(--space-lg);
}
</style>
