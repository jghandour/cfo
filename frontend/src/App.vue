<script setup lang="ts">
import { defineAsyncComponent, onMounted } from 'vue';
import AppShell from '@/components/shell/AppShell.vue';
import {
  activeBooksView,
  activeCalculator,
  activePlanView,
  appMode,
  initNavigationHistory,
  openGuide,
} from '@/stores/navigation';
import { bootstrapPlan } from '@/stores/planStore';
import { bootstrapBooks } from '@/stores/booksStore';

const HouseholdView = defineAsyncComponent(() => import('@/views/plan/HouseholdView.vue'));
const RatesView = defineAsyncComponent(() => import('@/views/plan/RatesView.vue'));
const IncomeView = defineAsyncComponent(() => import('@/views/plan/IncomeView.vue'));
const SpendingView = defineAsyncComponent(() => import('@/views/plan/SpendingView.vue'));
const AccountsView = defineAsyncComponent(() => import('@/views/plan/AccountsView.vue'));
const PropertyView = defineAsyncComponent(() => import('@/views/plan/PropertyView.vue'));
const DebtsView = defineAsyncComponent(() => import('@/views/plan/DebtsView.vue'));
const BusinessesView = defineAsyncComponent(() => import('@/views/plan/BusinessesView.vue'));
const TrustsView = defineAsyncComponent(() => import('@/views/plan/TrustsView.vue'));
const InsuranceView = defineAsyncComponent(() => import('@/views/plan/InsuranceView.vue'));
const StrategyView = defineAsyncComponent(() => import('@/views/plan/StrategyView.vue'));
const ResultsView = defineAsyncComponent(() => import('@/views/plan/ResultsView.vue'));
const StressTestView = defineAsyncComponent(() => import('@/views/plan/StressTestView.vue'));
const OptimizeView = defineAsyncComponent(() => import('@/views/plan/OptimizeView.vue'));
const CompareView = defineAsyncComponent(() => import('@/views/plan/CompareView.vue'));
const PersonalTaxCalcView = defineAsyncComponent(() => import('@/views/calculators/PersonalTaxCalcView.vue'));
const PayrollCalcView = defineAsyncComponent(() => import('@/views/calculators/PayrollCalcView.vue'));
const CppCalcView = defineAsyncComponent(() => import('@/views/calculators/CppCalcView.vue'));
const OasCalcView = defineAsyncComponent(() => import('@/views/calculators/OasCalcView.vue'));
const TfsaCalcView = defineAsyncComponent(() => import('@/views/calculators/TfsaCalcView.vue'));
const FhsaCalcView = defineAsyncComponent(() => import('@/views/calculators/FhsaCalcView.vue'));
const RespCalcView = defineAsyncComponent(() => import('@/views/calculators/RespCalcView.vue'));
const PassiveIncomeCalcView = defineAsyncComponent(() => import('@/views/calculators/PassiveIncomeCalcView.vue'));
const BooksReconcileView = defineAsyncComponent(() => import('@/views/books/BooksReconcileView.vue'));
const BooksFilingsView = defineAsyncComponent(() => import('@/views/books/BooksFilingsView.vue'));
const BooksMinuteBookView = defineAsyncComponent(() => import('@/views/books/BooksMinuteBookView.vue'));
const BooksGifiView = defineAsyncComponent(() => import('@/views/books/BooksGifiView.vue'));
const GuideView = defineAsyncComponent(() => import('@/views/GuideView.vue'));

onMounted(() => {
  if (window.location.pathname === '/guide') {
    const hash = window.location.hash.length > 1 ? window.location.hash.slice(1) : '';
    let target = hash;
    try {
      target = decodeURIComponent(hash);
    } catch {
      // keep raw hash
    }
    openGuide(target || undefined);
  }
  initNavigationHistory();
  void bootstrapPlan();
  void bootstrapBooks();
});
</script>

<template>
  <AppShell>
    <template v-if="appMode === 'plan'">
      <HouseholdView v-if="activePlanView === 'household'" />
      <RatesView v-else-if="activePlanView === 'rates'" />
      <IncomeView v-else-if="activePlanView === 'income'" />
      <SpendingView v-else-if="activePlanView === 'spending'" />
      <AccountsView v-else-if="activePlanView === 'accounts'" />
      <PropertyView v-else-if="activePlanView === 'property'" />
      <DebtsView v-else-if="activePlanView === 'debts'" />
      <BusinessesView v-else-if="activePlanView === 'businesses'" />
      <TrustsView v-else-if="activePlanView === 'trusts'" />
      <InsuranceView v-else-if="activePlanView === 'insurance'" />
      <StrategyView v-else-if="activePlanView === 'strategy'" />
      <StressTestView v-else-if="activePlanView === 'stress'" />
      <OptimizeView v-else-if="activePlanView === 'optimize'" />
      <CompareView v-else-if="activePlanView === 'compare'" />
      <ResultsView v-else />
    </template>

    <template v-else-if="appMode === 'books'">
      <BooksReconcileView v-if="activeBooksView === 'reconcile'" />
      <BooksFilingsView v-else-if="activeBooksView === 'filings'" />
      <BooksMinuteBookView v-else-if="activeBooksView === 'minute-book'" />
      <BooksGifiView v-else />
    </template>

    <template v-else-if="appMode === 'calculators'">
      <PersonalTaxCalcView v-if="activeCalculator === 'personal-tax'" />
      <PayrollCalcView v-else-if="activeCalculator === 'payroll'" />
      <CppCalcView v-else-if="activeCalculator === 'cpp'" />
      <OasCalcView v-else-if="activeCalculator === 'oas'" />
      <TfsaCalcView v-else-if="activeCalculator === 'tfsa'" />
      <FhsaCalcView v-else-if="activeCalculator === 'fhsa'" />
      <RespCalcView v-else-if="activeCalculator === 'resp'" />
      <PassiveIncomeCalcView v-else />
    </template>

    <GuideView v-else />
  </AppShell>
</template>
