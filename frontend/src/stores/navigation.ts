import { computed, reactive, ref } from 'vue';
import type { components } from '@/api/schema';

export type ProjectionRequest = components['schemas']['ProjectionRequest'];

export type AppMode = 'plan' | 'books' | 'calculators' | 'guide';

export type BooksViewId = 'reconcile' | 'filings' | 'minute-book' | 'gifi';

export type PlanViewId =
  | 'household'
  | 'rates'
  | 'income'
  | 'spending'
  | 'accounts'
  | 'property'
  | 'debts'
  | 'businesses'
  | 'trusts'
  | 'insurance'
  | 'strategy'
  | 'stress'
  | 'results'
  | 'optimize'
  | 'compare';

export type OptionalModuleId = 'property' | 'debts' | 'businesses' | 'trusts' | 'insurance';

export type CalculatorId =
  | 'personal-tax'
  | 'cpp'
  | 'oas'
  | 'tfsa'
  | 'fhsa'
  | 'resp'
  | 'passive-income'
  | 'payroll';

export interface OptionalModuleMeta {
  id: OptionalModuleId;
  label: string;
  description: string;
  icon: string;
}

export const OPTIONAL_MODULES: readonly OptionalModuleMeta[] = [
  { id: 'property', label: 'Property', description: 'Homes, cottages, and rentals', icon: 'home' },
  { id: 'debts', label: 'Debts & Loans', description: 'Mortgages, HELOCs, and spousal loans', icon: 'credit_card' },
  { id: 'businesses', label: 'Businesses', description: 'Corporations and sole proprietorships', icon: 'domain' },
  { id: 'trusts', label: 'Trusts', description: 'Discretionary, spousal, or alter ego', icon: 'account_tree' },
  { id: 'insurance', label: 'Insurance', description: 'Term, whole life, or universal life', icon: 'shield' },
] as const;

export const appMode = ref<AppMode>('plan');
export const activePlanView = ref<PlanViewId>('household');
export const activeBooksView = ref<BooksViewId>('reconcile');
export const activeCalculator = ref<CalculatorId>('personal-tax');
export const activeGuideSection = ref<string | null>(null);
export const sidebarCollapsed = ref<boolean>(false);

interface ReturnLocation {
  mode: 'plan' | 'books' | 'calculators';
  planView: PlanViewId;
  booksView: BooksViewId;
  calculator: CalculatorId;
}

interface NavigationHistoryState {
  cfoNav: true;
  mode: AppMode;
  planView: PlanViewId;
  booksView: BooksViewId;
  calculator: CalculatorId;
  guideSection: string | null;
}

export const previousLocation = ref<ReturnLocation | null>(null);

let historyInitialized = false;
let restoringHistory = false;

function snapshotState(): NavigationHistoryState {
  return {
    cfoNav: true,
    mode: appMode.value,
    planView: activePlanView.value,
    booksView: activeBooksView.value,
    calculator: activeCalculator.value,
    guideSection: activeGuideSection.value,
  };
}

function statesEqual(a: unknown, b: NavigationHistoryState): boolean {
  if (!a || typeof a !== 'object') return false;
  const s = a as Partial<NavigationHistoryState>;
  return (
    s.cfoNav === true &&
    s.mode === b.mode &&
    s.planView === b.planView &&
    s.booksView === b.booksView &&
    s.calculator === b.calculator &&
    s.guideSection === b.guideSection
  );
}

function pushHistoryState(): void {
  if (typeof window === 'undefined' || restoringHistory || !historyInitialized) return;
  const next = snapshotState();
  if (!statesEqual(window.history.state, next)) {
    window.history.pushState(next, '');
  }
}

function onPopState(event: PopStateEvent): void {
  const state = (event.state ?? window.history.state) as Partial<NavigationHistoryState> | null;
  if (!state || state.cfoNav !== true) return;
  restoringHistory = true;
  try {
    if (state.mode) appMode.value = state.mode;
    if (state.planView) activePlanView.value = state.planView;
    if (state.booksView) activeBooksView.value = state.booksView;
    if (state.calculator) activeCalculator.value = state.calculator;
    activeGuideSection.value = state.guideSection ?? null;
  } finally {
    restoringHistory = false;
  }
}

export function initNavigationHistory(): void {
  if (typeof window === 'undefined' || historyInitialized) return;
  historyInitialized = true;
  window.history.replaceState(snapshotState(), '');
  window.addEventListener('popstate', onPopState);
}

export const enabledModules = reactive<Record<OptionalModuleId, boolean>>({
  property: false,
  debts: false,
  businesses: false,
  trusts: false,
  insurance: false,
});

export const inactiveModules = computed(() =>
  OPTIONAL_MODULES.filter((mod) => !enabledModules[mod.id]),
);

export function enableModule(id: OptionalModuleId, navigate = true): void {
  enabledModules[id] = true;
  if (navigate) {
    appMode.value = 'plan';
    activePlanView.value = id;
    pushHistoryState();
  }
}

export function syncModulesFromPlan(plan: Partial<ProjectionRequest> | null | undefined): void {
  enabledModules.property = false;
  enabledModules.debts = false;
  enabledModules.businesses = false;
  enabledModules.trusts = false;
  enabledModules.insurance = false;
  if (!plan) {
    return;
  }
  if ((plan.properties?.length ?? 0) > 0) enabledModules.property = true;
  if ((plan.debts?.length ?? 0) > 0 || (plan.spousalLoans?.length ?? 0) > 0) {
    enabledModules.debts = true;
  }
  if (
    (plan.corporations?.length ?? 0) > 0 ||
    (plan.businesses?.length ?? 0) > 0 ||
    (plan.interCorporateLoans?.length ?? 0) > 0
  ) {
    enabledModules.businesses = true;
  }
  if ((plan.trusts?.length ?? 0) > 0) enabledModules.trusts = true;
  if ((plan.lifeInsurance?.length ?? 0) > 0) enabledModules.insurance = true;
}

export function openGuide(sectionId?: string): void {
  if (appMode.value === 'plan' || appMode.value === 'books' || appMode.value === 'calculators') {
    previousLocation.value = {
      mode: appMode.value,
      planView: activePlanView.value,
      booksView: activeBooksView.value,
      calculator: activeCalculator.value,
    };
  }
  activeGuideSection.value = sectionId ?? null;
  appMode.value = 'guide';
  pushHistoryState();
}

export function setGuideSection(sectionId: string | null): void {
  activeGuideSection.value = sectionId;
  if (appMode.value === 'guide') {
    pushHistoryState();
  }
}

export function returnFromGuide(): void {
  const prev = previousLocation.value;
  if (prev?.mode === 'calculators') {
    selectCalculator(prev.calculator);
  } else if (prev?.mode === 'books') {
    selectBooksView(prev.booksView);
  } else if (prev?.mode === 'plan') {
    selectPlanView(prev.planView);
  } else {
    selectPlanView(activePlanView.value);
  }
}

export function setMode(mode: AppMode): void {
  if (mode === 'guide' && (appMode.value === 'plan' || appMode.value === 'books' || appMode.value === 'calculators')) {
    previousLocation.value = {
      mode: appMode.value,
      planView: activePlanView.value,
      booksView: activeBooksView.value,
      calculator: activeCalculator.value,
    };
  }
  appMode.value = mode;
  pushHistoryState();
}

export function selectPlanView(view: PlanViewId): void {
  appMode.value = 'plan';
  activePlanView.value = view;
  pushHistoryState();
}

export function selectBooksView(view: BooksViewId): void {
  appMode.value = 'books';
  activeBooksView.value = view;
  pushHistoryState();
}

export function selectCalculator(calc: CalculatorId): void {
  appMode.value = 'calculators';
  activeCalculator.value = calc;
  pushHistoryState();
}

export function toggleSidebar(): void {
  sidebarCollapsed.value = !sidebarCollapsed.value;
}
