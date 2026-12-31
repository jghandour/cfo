<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue';
import {
  activePlanView,
  enabledModules,
  enableModule,
  inactiveModules,
  OPTIONAL_MODULES,
  selectPlanView,
  type PlanViewId,
} from '@/stores/navigation';
import { errorCountsByView } from '@/stores/planStore';

interface NavItem {
  id: PlanViewId;
  label: string;
  icon: string;
}

const SETUP_ITEMS: readonly NavItem[] = [
  { id: 'household', label: 'Household', icon: 'group' },
];

const CASH_FLOW_ITEMS: readonly NavItem[] = [
  { id: 'income', label: 'Income', icon: 'payments' },
  { id: 'spending', label: 'Spending & Savings', icon: 'receipt_long' },
];

const PROJECTION_ITEMS: readonly NavItem[] = [
  { id: 'rates', label: 'Rates', icon: 'tune' },
  { id: 'strategy', label: 'Strategy', icon: 'route' },
];

const RESULTS_ITEMS: readonly NavItem[] = [
  { id: 'results', label: 'Overview', icon: 'monitoring' },
  { id: 'stress', label: 'Stress Test', icon: 'science' },
  { id: 'optimize', label: 'Optimize', icon: 'auto_awesome' },
  { id: 'compare', label: 'Compare', icon: 'compare_arrows' },
];

const addMenuOpen = ref(false);
const addMenuRef = ref<HTMLElement | null>(null);

function closeAddMenu(event: MouseEvent): void {
  if (addMenuOpen.value && addMenuRef.value && !addMenuRef.value.contains(event.target as Node)) {
    addMenuOpen.value = false;
  }
}

onMounted(() => document.addEventListener('click', closeAddMenu));
onUnmounted(() => document.removeEventListener('click', closeAddMenu));
</script>

<template>
  <nav id="sideNav" class="sidebar" aria-label="Plan sections">
    <div class="nav-group">
      <div class="nav-group-title">Setup</div>
      <button
        v-for="item in SETUP_ITEMS"
        :key="item.id"
        type="button"
        class="nav-link"
        :class="{ active: activePlanView === item.id }"
        :data-input-tab="item.id"
        @click="selectPlanView(item.id)"
      >
        <span class="icon icon-sm" aria-hidden="true">{{ item.icon }}</span>
        <span class="nav-label">{{ item.label }}</span>
        <span v-if="errorCountsByView[item.id]" class="error-badge tabular-nums">
          {{ errorCountsByView[item.id] }}
        </span>
      </button>
    </div>

    <div class="nav-group">
      <div class="nav-group-title">Cash Flow</div>
      <button
        v-for="item in CASH_FLOW_ITEMS"
        :key="item.id"
        type="button"
        class="nav-link"
        :class="{ active: activePlanView === item.id }"
        :data-input-tab="item.id"
        @click="selectPlanView(item.id)"
      >
        <span class="icon icon-sm" aria-hidden="true">{{ item.icon }}</span>
        <span class="nav-label">{{ item.label }}</span>
        <span v-if="errorCountsByView[item.id]" class="error-badge tabular-nums">
          {{ errorCountsByView[item.id] }}
        </span>
      </button>
    </div>

    <div class="nav-group">
      <div class="nav-group-title">Holdings &amp; Entities</div>
      <button
        type="button"
        class="nav-link"
        :class="{ active: activePlanView === 'accounts' }"
        data-input-tab="accounts"
        @click="selectPlanView('accounts')"
      >
        <span class="icon icon-sm" aria-hidden="true">account_balance</span>
        <span class="nav-label">Accounts</span>
        <span v-if="errorCountsByView.accounts" class="error-badge tabular-nums">
          {{ errorCountsByView.accounts }}
        </span>
      </button>

      <template v-for="mod in OPTIONAL_MODULES" :key="mod.id">
        <button
          v-if="enabledModules[mod.id]"
          type="button"
          class="nav-link"
          :class="{ active: activePlanView === mod.id }"
          :data-input-tab="mod.id"
          @click="selectPlanView(mod.id)"
        >
          <span class="icon icon-sm" aria-hidden="true">{{ mod.icon }}</span>
          <span class="nav-label">{{ mod.label }}</span>
          <span v-if="errorCountsByView[mod.id]" class="error-badge tabular-nums">
            {{ errorCountsByView[mod.id] }}
          </span>
        </button>
      </template>

      <div ref="addMenuRef" class="add-module-wrap">
        <button
          type="button"
          class="add-module-btn"
          :aria-expanded="addMenuOpen"
          @click="addMenuOpen = !addMenuOpen"
        >
          <span class="icon icon-sm" aria-hidden="true">add</span>
          <span class="nav-label">Add to plan</span>
          <span class="icon icon-xs" aria-hidden="true">expand_more</span>
        </button>

        <div v-if="addMenuOpen" class="add-module-popover" role="menu">
          <div class="popover-title">Add to plan</div>
          <template v-if="inactiveModules.length > 0">
            <button
              v-for="mod in inactiveModules"
              :key="mod.id"
              type="button"
              role="menuitem"
              class="popover-item"
              @click="
                enableModule(mod.id);
                addMenuOpen = false;
              "
            >
              <span class="icon icon-sm" aria-hidden="true">{{ mod.icon }}</span>
              <span class="popover-item-text">
                <span class="popover-item-label">{{ mod.label }}</span>
                <span class="popover-item-desc">{{ mod.description }}</span>
              </span>
            </button>
          </template>
          <p v-else class="popover-empty">
            All Holdings &amp; Entities sections are active in this plan.
          </p>
        </div>
      </div>
    </div>

    <div class="nav-group">
      <div class="nav-group-title">Projection</div>
      <button
        v-for="item in PROJECTION_ITEMS"
        :key="item.id"
        type="button"
        class="nav-link"
        :class="{ active: activePlanView === item.id }"
        :data-input-tab="item.id"
        @click="selectPlanView(item.id)"
      >
        <span class="icon icon-sm" aria-hidden="true">{{ item.icon }}</span>
        <span class="nav-label">{{ item.label }}</span>
        <span v-if="errorCountsByView[item.id]" class="error-badge tabular-nums">
          {{ errorCountsByView[item.id] }}
        </span>
      </button>
    </div>

    <div class="nav-group">
      <div class="nav-group-title">Results</div>
      <button
        v-for="item in RESULTS_ITEMS"
        :key="item.id"
        type="button"
        class="nav-link"
        :class="{ active: activePlanView === item.id }"
        @click="selectPlanView(item.id)"
      >
        <span class="icon icon-sm" aria-hidden="true">{{ item.icon }}</span>
        <span class="nav-label">{{ item.label }}</span>
      </button>
    </div>
  </nav>
</template>

<style scoped>
.sidebar {
  width: var(--sidebar-width);
  flex-shrink: 0;
  background: var(--color-surface-card);
  border-right: 1px solid var(--color-border);
  padding: 16px 12px;
  display: flex;
  flex-direction: column;
  gap: 18px;
  overflow-y: auto;
}

.nav-group {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.nav-group-title {
  padding: 0 10px 6px;
  font-size: 11px;
  font-weight: 600;
  color: var(--color-muted);
  text-transform: uppercase;
  letter-spacing: 0.4px;
}

.nav-link {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 7px 10px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--color-on-surface-variant);
  font-family: var(--font-body);
  font-size: 13px;
  font-weight: 500;
  text-align: left;
  cursor: pointer;
  transition: background-color var(--duration-state) ease-out, color var(--duration-state) ease-out;
}

.nav-link:hover {
  background: var(--color-surface-subtle);
  color: var(--color-on-surface);
}

.nav-link.active {
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
}

.nav-label {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.error-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: var(--radius-full);
  background: var(--color-error);
  color: var(--color-on-error);
  font-size: 11px;
  font-weight: 600;
}

.add-module-wrap {
  position: relative;
  margin-top: 4px;
}

.add-module-btn {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 6px 10px;
  border: 1px dashed var(--color-outline);
  border-radius: 6px;
  background: transparent;
  color: var(--color-muted);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.add-module-btn:hover {
  border-color: var(--color-primary);
  color: var(--color-primary);
  background: var(--color-primary-container);
}

.add-module-popover {
  position: absolute;
  left: 0;
  top: calc(100% + 6px);
  width: 240px;
  padding: 8px;
  border-radius: var(--radius-default);
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  box-shadow: 0 8px 24px rgb(15 23 42 / 0.12);
  z-index: 35;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.popover-title {
  padding: 4px 8px 6px;
  font-size: 11px;
  font-weight: 600;
  color: var(--color-muted);
  text-transform: uppercase;
  letter-spacing: 0.4px;
}

.popover-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  width: 100%;
  padding: 8px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--color-on-surface);
  text-align: left;
  cursor: pointer;
}

.popover-item:hover {
  background: var(--color-surface-subtle);
}

.popover-item-text {
  display: flex;
  flex-direction: column;
  gap: 1px;
}

.popover-item-label {
  font-size: 13px;
  font-weight: 500;
}

.popover-item-desc {
  font-size: 11px;
  color: var(--color-muted);
}

.popover-empty {
  margin: 0;
  padding: 6px 8px;
  font-size: 12px;
  color: var(--color-muted);
}
</style>
