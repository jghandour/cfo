<script setup lang="ts">
import { activeCalculator, selectCalculator, type CalculatorId } from '@/stores/navigation';

interface CalcNavItem {
  id: CalculatorId;
  label: string;
  icon: string;
}

interface CalcGroup {
  title: string;
  items: readonly CalcNavItem[];
}

const GROUPS: readonly CalcGroup[] = [
  {
    title: 'Personal & Benefits',
    items: [
      { id: 'personal-tax', label: 'Personal Tax', icon: 'receipt_long' },
      { id: 'cpp', label: 'CPP', icon: 'elderly' },
      { id: 'oas', label: 'OAS', icon: 'volunteer_activism' },
    ],
  },
  {
    title: 'Registered Accounts',
    items: [
      { id: 'tfsa', label: 'TFSA', icon: 'savings' },
      { id: 'fhsa', label: 'FHSA', icon: 'home_work' },
      { id: 'resp', label: 'RESP', icon: 'school' },
    ],
  },
  {
    title: 'Business',
    items: [
      { id: 'passive-income', label: 'Passive Income', icon: 'pie_chart' },
      { id: 'payroll', label: 'Payroll', icon: 'payments' },
    ],
  },
];
</script>

<template>
  <nav id="sideNav" class="sidebar" aria-label="Calculators">
    <div v-for="group in GROUPS" :key="group.title" class="nav-group">
      <div class="nav-group-title">{{ group.title }}</div>
      <button
        v-for="item in group.items"
        :key="item.id"
        type="button"
        class="nav-link"
        :class="{ active: activeCalculator === item.id }"
        @click="selectCalculator(item.id)"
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
</style>
