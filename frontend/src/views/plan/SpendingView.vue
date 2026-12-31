<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import PageHeader from '@/components/ui/PageHeader.vue';
import AddMenuButton, { type AddMenuItem } from '@/components/ui/AddMenuButton.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import RateInput from '@/components/ui/RateInput.vue';
import FactorInput from '@/components/ui/FactorInput.vue';
import PlanDateInput from '@/components/ui/PlanDateInput.vue';
import PlanDatePill from '@/components/ui/PlanDatePill.vue';
import InspectorDrawer from '@/components/ui/InspectorDrawer.vue';
import AdvancedToggle from '@/components/ui/AdvancedToggle.vue';
import DataTable, { type DataTableColumn } from '@/components/ui/DataTable.vue';
import FormLineBadge from '@/components/ui/FormLineBadge.vue';
import { postJson } from '@/api/client';
import { Count, Money, Rate, parseOptionalInt } from '@/lib/format';
import { COMMON_FREQUENCIES, fixedAmount, formatPlanAmount, frequencyLabel } from '@/lib/planAmount';
import { formatPlanDate } from '@/lib/planDate';
import { currentPlan, planVersion } from '@/stores/planStore';
import type { components } from '@/api/schema';

type Budget = components['schemas']['Budget'];
type Expense = components['schemas']['Expense'];
type Transfer = components['schemas']['Transfer'];
type ScheduleSegment = components['schemas']['ScheduleSegment'];
type GroupShare = components['schemas']['GroupShare'];
type ExpensePaidBy = components['schemas']['Expense.PaidBy'];
type ExpenseBusinessPart = components['schemas']['Expense.BusinessPart'];
type RrspWithdrawal = components['schemas']['Transfer.RrspWithdrawal'];
type Growth = components['schemas']['Growth'];
type PlanAmount = components['schemas']['PlanAmount'];
type Taxpayer = components['schemas']['Taxpayer'];
type Dependant = components['schemas']['Dependant'];
type BudgetSummaryRequest = components['schemas']['BudgetSummarizer.BudgetSummaryRequest'];
type BudgetSummary = components['schemas']['BudgetSummarizer.BudgetSummary'];
type BudgetSummaryLine = components['schemas']['BudgetSummarizer.BudgetSummary.Line'];

const SPENDING_ADD_ITEMS: readonly AddMenuItem[] = [
  { id: 'expense', label: 'Expense', description: 'Household or corporate-shared spending' },
  { id: 'transfer', label: 'Transfer / Savings', description: 'Recurring or one-time account transfer' },
];

const ADD_EXPENSE_ITEMS: readonly AddMenuItem[] = [{ id: 'expense', label: 'Expense' }];
const ADD_TRANSFER_ITEMS: readonly AddMenuItem[] = [{ id: 'transfer', label: 'Transfer / Savings' }];

const EXPENSE_CATEGORIES: ReadonlyArray<{ value: NonNullable<ExpensePaidBy['category']>; label: string }> = [
  { value: 'GENERAL', label: 'General' },
  { value: 'PRIVATE_HEALTH_SERVICES_PLAN', label: 'Private health services plan' },
  { value: 'MEALS_AND_ENTERTAINMENT', label: 'Meals & entertainment' },
  { value: 'STAFF_EVENT', label: 'Staff event' },
  { value: 'BILLED_TO_CLIENT', label: 'Billed to client' },
  { value: 'CHARITY_FUNDRAISER', label: 'Charity fundraiser' },
  { value: 'REMOTE_WORK_SITE', label: 'Remote work site' },
  { value: 'LONG_HAUL_TRUCK_DRIVER_MEALS', label: 'Long-haul truck driver meals' },
  { value: 'CLUB_DUES', label: 'Club dues' },
  { value: 'FINES_AND_PENALTIES', label: 'Fines & penalties' },
  { value: 'LIFE_INSURANCE_PREMIUM', label: 'Life insurance premium' },
  { value: 'NON_DEDUCTIBLE', label: 'Non-deductible' },
];

const EXPENSE_AMOUNT_OPTIONS: ReadonlyArray<{ value: 'FIXED' | 'BALANCE'; label: string }> = [
  { value: 'FIXED', label: 'Fixed amount' },
  { value: 'BALANCE', label: 'Full balance' },
];

const TRANSFER_RULE_OPTIONS: ReadonlyArray<{ value: PlanAmount['_type']; label: string }> = [
  { value: 'FIXED', label: 'Fixed amount' },
  { value: 'TFSA_DOLLAR_LIMIT', label: 'TFSA dollar limit' },
  { value: 'TFSA_ROOM', label: 'Available TFSA room' },
  { value: 'RRSP_ROOM', label: 'Available RRSP room' },
  { value: 'RRSP_NEW_ROOM', label: 'New RRSP room' },
  { value: 'FHSA_ROOM', label: 'Available FHSA room' },
  { value: 'CESG_MAXIMUM', label: 'CESG maximum' },
  { value: 'CHILD_BENEFITS', label: 'Child benefits' },
  { value: 'BALANCE', label: 'Full balance' },
  { value: 'RRIF_MINIMUM', label: 'RRIF minimum' },
  { value: 'LIF_MINIMUM', label: 'LIF minimum' },
  { value: 'LIF_MAXIMUM', label: 'LIF maximum' },
];

const activeTab = ref<'expenses' | 'transfers'>('expenses');
const selectedExpenseId = ref<string | null>(null);
const selectedTransferId = ref<string | null>(null);
const budgetSummary = ref<BudgetSummary | null>(null);

let summaryTimer: ReturnType<typeof setTimeout> | null = null;
let summaryAbort: AbortController | null = null;

const taxpayers = computed<Taxpayer[]>(() =>
  (currentPlan.value.people ?? []).filter((p): p is Taxpayer => p._type === 'TAXPAYER'),
);
const dependants = computed<Dependant[]>(() =>
  (currentPlan.value.people ?? []).filter((p): p is Dependant => p._type === 'DEPENDANT'),
);
const childDependants = computed<Dependant[]>(() =>
  dependants.value.filter((d) => !d.type || d.type === 'CHILD'),
);
const allPeople = computed(() => [
  ...taxpayers.value.map((p) => ({ id: p.id, label: p.name || p.id })),
  ...dependants.value.map((d) => ({ id: d.id, label: d.name || d.id })),
]);
const accounts = computed(() => currentPlan.value.accounts ?? []);
const unlockedAccounts = computed(() => accounts.value.filter((a) => a._type !== 'LIRA' && a._type !== 'LIF'));
const nonRegisteredAccounts = computed(() => accounts.value.filter((a) => a._type === 'NON_REGISTERED'));
const corporations = computed(() => currentPlan.value.corporations ?? []);
const businesses = computed(() => currentPlan.value.businesses ?? []);

function corpName(id: string | undefined): string {
  if (!id) return 'Corp';
  return corporations.value.find((c) => c.id === id)?.name || id;
}

function businessName(id: string | undefined): string {
  if (!id) return 'Business';
  return businesses.value.find((b) => b.id === id)?.name || id;
}

function groupShareFor(exp: Expense): GroupShare | undefined {
  if (exp.paidBy || !exp.group) return undefined;
  return groupShares.value.find((gs) => gs.group === exp.group && Boolean(gs.paidBy?.corporationId));
}

interface BusinessShareBadge {
  label: string;
  inherited: boolean;
  title: string;
}

function expenseBusinessShare(exp: Expense): BusinessShareBadge | null {
  const parts: string[] = [];
  const hints: string[] = [];
  let inherited = false;

  if (exp.paidBy?.corporationId) {
    const share = exp.paidBy.share ?? 1;
    const name = corpName(exp.paidBy.corporationId);
    parts.push(`${name} · ${Rate.format(share)}`);
    hints.push(`Paid by ${name} (${Rate.format(share)})`);
  } else {
    const gs = groupShareFor(exp);
    if (gs?.paidBy?.corporationId) {
      const share = gs.paidBy.share ?? 1;
      const name = corpName(gs.paidBy.corporationId);
      parts.push(`${name} · ${Rate.format(share)} (group)`);
      hints.push(`Inherited from "${gs.group}" group share: ${name} (${Rate.format(share)})`);
      inherited = true;
    }
  }

  if (exp.businessPart?.businessId) {
    const share = exp.businessPart.share ?? 1;
    const name = businessName(exp.businessPart.businessId);
    parts.push(`${name} · ${Rate.format(share)}`);
    hints.push(`Business deduction via ${name} (${Rate.format(share)})`);
    inherited = false;
  }

  if (parts.length === 0) return null;
  return {
    label: parts.join(' · '),
    inherited,
    title: hints.join(' · '),
  };
}

const hasBusinessEntities = computed<boolean>(
  () =>
    corporations.value.length > 0 ||
    businesses.value.length > 0 ||
    groupShares.value.length > 0 ||
    expenses.value.some((e) => Boolean(e.paidBy || e.businessPart)),
);

const expenseColumns = computed<ReadonlyArray<DataTableColumn<Expense>>>(() => {
  const cols: DataTableColumn<Expense>[] = [
    {
      key: 'name',
      label: 'Name',
      sticky: true,
      bold: true,
      cellClass: 'name-cell',
      value: (e) => e.name || e.id,
    },
    {
      key: 'group',
      label: 'Group',
      value: (e) => e.group || '',
      format: (v) => (v ? String(v) : '—'),
    },
  ];
  if (hasBusinessEntities.value) {
    cols.push({
      key: 'businessShare',
      label: 'Business share',
      value: (e) => expenseBusinessShare(e)?.label ?? '',
      format: (v) => (v ? String(v) : '—'),
    });
  }
  cols.push(
    {
      key: 'amount',
      label: 'Amount',
      align: 'right',
      tabular: true,
      value: (e) => (e.amount?._type === 'FIXED' ? (e.amount.value ?? 0) : formatPlanAmount(e.amount)),
      format: (_v, e) => formatPlanAmount(e.amount),
      csvValue: (e) => formatPlanAmount(e.amount),
    },
    {
      key: 'frequency',
      label: 'Frequency',
      value: (e) => frequencyLabel(e.frequency),
    },
    {
      key: 'annual',
      label: 'Annual',
      align: 'right',
      tabular: true,
      value: (e) => expenseLineById.value.get(e.id)?.annualAmount,
      format: (v) => Money.format(typeof v === 'number' ? v : undefined),
    },
    {
      key: 'timing',
      label: 'Timing',
      cellClass: 'timing-cell',
      value: (e) =>
        `${formatPlanDate(e.starts, currentPlan.value, 'Start')} – ${formatPlanDate(e.ends, currentPlan.value, 'For life')}`,
    },
  );
  return cols;
});

const transferColumns = computed<ReadonlyArray<DataTableColumn<Transfer>>>(() => [
  {
    key: 'name',
    label: 'Name',
    sticky: true,
    bold: true,
    cellClass: 'name-cell',
    value: (tr) => tr.name || tr.id,
  },
  {
    key: 'group',
    label: 'Group',
    value: (tr) => tr.group || '',
    format: (v) => (v ? String(v) : '—'),
  },
  {
    key: 'route',
    label: 'From → To',
    value: (tr) => `${accountName(tr.fromAccountId)} → ${accountName(tr.toAccountId)}`,
  },
  {
    key: 'amount',
    label: 'Amount / Rule',
    align: 'right',
    tabular: true,
    value: (tr) => (tr.amount?._type === 'FIXED' ? (tr.amount.value ?? 0) : formatPlanAmount(tr.amount)),
    format: (_v, tr) => formatPlanAmount(tr.amount),
    csvValue: (tr) => formatPlanAmount(tr.amount),
  },
  {
    key: 'frequency',
    label: 'Frequency',
    value: (tr) => frequencyLabel(tr.frequency),
  },
  {
    key: 'annual',
    label: 'Annual',
    align: 'right',
    tabular: true,
    value: (tr) => transferLineById.value.get(tr.id)?.annualAmount,
    format: (v) => Money.format(typeof v === 'number' ? v : undefined),
  },
  {
    key: 'timing',
    label: 'Timing',
    cellClass: 'timing-cell',
    value: (tr) =>
      `${formatPlanDate(tr.starts, currentPlan.value, 'Start')} – ${formatPlanDate(tr.ends, currentPlan.value, 'For life')}`,
  },
]);

function ensureBudget(): Budget {
  if (!currentPlan.value.budget) {
    currentPlan.value = {
      ...currentPlan.value,
      budget: {
        ageBasisPersonId: taxpayers.value[0]?.id ?? 'p1',
        expenses: [],
        transfers: [],
      },
    };
  }
  return currentPlan.value.budget!;
}

const budget = computed<Budget>(() => currentPlan.value.budget ?? { ageBasisPersonId: taxpayers.value[0]?.id ?? 'p1' });
const expenses = computed<Expense[]>(() => budget.value.expenses ?? []);
const transfers = computed<Transfer[]>(() => budget.value.transfers ?? []);
const groupShares = computed<GroupShare[]>(() => budget.value.groupShares ?? []);

const selectedExpense = computed<Expense | null>(() => {
  if (!selectedExpenseId.value) return null;
  return expenses.value.find((e) => e.id === selectedExpenseId.value) ?? null;
});

const selectedTransfer = computed<Transfer | null>(() => {
  if (!selectedTransferId.value) return null;
  return transfers.value.find((t) => t.id === selectedTransferId.value) ?? null;
});

const expenseLineById = computed<Map<string, BudgetSummaryLine>>(() => {
  const map = new Map<string, BudgetSummaryLine>();
  for (const line of budgetSummary.value?.expenses?.lines ?? []) {
    if (line.id) map.set(line.id, line);
  }
  return map;
});

const transferLineById = computed<Map<string, BudgetSummaryLine>>(() => {
  const map = new Map<string, BudgetSummaryLine>();
  for (const line of budgetSummary.value?.transfers?.lines ?? []) {
    if (line.id) map.set(line.id, line);
  }
  return map;
});

const activeGroupChips = computed<[string, number][]>(() => {
  const section = activeTab.value === 'expenses' ? budgetSummary.value?.expenses : budgetSummary.value?.transfers;
  const groups = section?.annualByGroup?.groups;
  return groups ? Object.entries(groups) : [];
});

const activeUngroupedTotal = computed<number | undefined>(() => {
  const section = activeTab.value === 'expenses' ? budgetSummary.value?.expenses : budgetSummary.value?.transfers;
  return section?.annualByGroup?.ungrouped;
});

async function refreshBudgetSummary(): Promise<void> {
  summaryAbort?.abort();
  summaryAbort = new AbortController();
  const payload: BudgetSummaryRequest = {
    expenses: expenses.value,
    transfers: transfers.value,
  };
  try {
    budgetSummary.value = await postJson<BudgetSummaryRequest, BudgetSummary>(
      '/api/v1/budget/summary',
      payload,
      summaryAbort.signal,
    );
  } catch (err) {
    if (err instanceof DOMException && err.name === 'AbortError') return;
    // Leave previous summary chips intact when offline or while a row is incomplete.
  }
}

watch(
  () => ({ expenses: budget.value.expenses ?? [], transfers: budget.value.transfers ?? [] }),
  () => {
    if (summaryTimer) clearTimeout(summaryTimer);
    summaryTimer = setTimeout(() => {
      void refreshBudgetSummary();
    }, 200);
  },
  { deep: true, immediate: true },
);

watch(planVersion, () => {
  selectedExpenseId.value = null;
  selectedTransferId.value = null;
  budgetSummary.value = null;
  if (summaryTimer) clearTimeout(summaryTimer);
  void refreshBudgetSummary();
});

onBeforeUnmount(() => {
  if (summaryTimer) clearTimeout(summaryTimer);
  summaryAbort?.abort();
});

function frequencyOptionsFor(current: string | undefined): string[] {
  const base: string[] = [...COMMON_FREQUENCIES];
  if (current && !base.includes(current)) {
    base.push(current);
  }
  return base;
}

function updateBudget(patch: Partial<Budget>): void {
  currentPlan.value = { ...currentPlan.value, budget: { ...ensureBudget(), ...patch } };
}

// --- Group shares ---
function addGroupShare(): void {
  const corpId = corporations.value[0]?.id ?? '';
  const next: GroupShare = {
    group: '',
    paidBy: { corporationId: corpId },
  };
  updateBudget({ groupShares: [...groupShares.value, next] });
}

function updateGroupShare(index: number, patch: Partial<GroupShare>): void {
  const next = groupShares.value.map((gs, i) => (i === index ? { ...gs, ...patch } : gs));
  updateBudget({ groupShares: next });
}

function updateGroupSharePaidBy(index: number, patch: Partial<ExpensePaidBy>): void {
  const current = groupShares.value[index];
  if (!current) return;
  updateGroupShare(index, { paidBy: { ...current.paidBy, ...patch } });
}

function removeGroupShare(index: number): void {
  const next = groupShares.value.filter((_, i) => i !== index);
  updateBudget({ groupShares: next.length > 0 ? next : undefined });
}

// --- Expenses ---
function addExpense(): void {
  const idx = expenses.value.length + 1;
  const next: Expense = {
    id: `expense-${idx}`,
    name: `Expense ${idx}`,
    group: 'Living',
    amount: fixedAmount(0),
    frequency: 'MONTHLY',
  };
  updateBudget({ expenses: [...expenses.value, next] });
  activeTab.value = 'expenses';
  selectedExpenseId.value = next.id;
}

function updateExpense(id: string, next: Expense): void {
  updateBudget({ expenses: expenses.value.map((e) => (e.id === id ? next : e)) });
}

function setExpenseAmountType(exp: Expense, type: 'FIXED' | 'BALANCE'): void {
  if (type === 'BALANCE') {
    const existingUnlocked = exp.fromAccountId && unlockedAccounts.value.some((a) => a.id === exp.fromAccountId);
    const fromAccountId = existingUnlocked ? exp.fromAccountId : unlockedAccounts.value[0]?.id;
    updateExpense(exp.id, {
      ...exp,
      amount: { _type: 'BALANCE' },
      fromAccountId,
      inKind: undefined,
      schoolCost: undefined,
      forPersonId: exp.credit === 'MEDICAL_EXPENSE' || exp.credit === 'CHILD_CARE' ? exp.forPersonId : undefined,
      carryingChargeFor: undefined,
      paidBy: undefined,
      businessPart: undefined,
    });
    return;
  }
  updateExpense(exp.id, {
    ...exp,
    amount: fixedAmount(exp.amount._type === 'FIXED' ? exp.amount.value : 0),
  });
}

function onExpenseCreditChange(exp: Expense, raw: string): void {
  const credit = (raw || undefined) as Expense['credit'];
  updateExpense(exp.id, {
    ...exp,
    credit,
    medicalKind: credit === 'MEDICAL_EXPENSE' ? exp.medicalKind : undefined,
    careOrSupervision: credit === 'MEDICAL_EXPENSE' ? exp.careOrSupervision : undefined,
    donor: credit === 'DONATION' ? exp.donor : undefined,
    inKind: credit === 'DONATION' ? exp.inKind : undefined,
    schoolCost: credit ? undefined : exp.schoolCost,
    forPersonId:
      credit === 'MEDICAL_EXPENSE' || credit === 'CHILD_CARE' || (!credit && exp.schoolCost)
        ? exp.forPersonId
        : undefined,
  });
}

function onSchoolCostChange(exp: Expense, checked: boolean): void {
  updateExpense(exp.id, {
    ...exp,
    schoolCost: checked || undefined,
    forPersonId: checked ? exp.forPersonId : undefined,
  });
}

function duplicateExpense(): void {
  const exp = selectedExpense.value;
  if (!exp) return;
  const copy: Expense = {
    ...structuredClone(exp),
    id: `${exp.id}-copy-${Date.now()}`,
    name: `${exp.name || 'Expense'} (copy)`,
  };
  updateBudget({ expenses: [...expenses.value, copy] });
  selectedExpenseId.value = copy.id;
}

function removeExpense(): void {
  const exp = selectedExpense.value;
  if (!exp) return;
  updateBudget({ expenses: expenses.value.filter((e) => e.id !== exp.id) });
  selectedExpenseId.value = null;
}

// --- Expense schedule segments ---
function addExpenseSegment(): void {
  const exp = selectedExpense.value;
  if (!exp) return;
  const segment: ScheduleSegment = { factor: 1 };
  updateExpense(exp.id, { ...exp, schedule: [...(exp.schedule ?? []), segment] });
}

function updateExpenseSegment(index: number, patch: Partial<ScheduleSegment>): void {
  const exp = selectedExpense.value;
  if (!exp) return;
  const schedule = (exp.schedule ?? []).map((seg, i) => (i === index ? { ...seg, ...patch } : seg));
  updateExpense(exp.id, { ...exp, schedule });
}

function removeExpenseSegment(index: number): void {
  const exp = selectedExpense.value;
  if (!exp) return;
  const schedule = (exp.schedule ?? []).filter((_, i) => i !== index);
  updateExpense(exp.id, { ...exp, schedule: schedule.length > 0 ? schedule : undefined });
}

// --- Expense paidBy & businessPart ---
function setExpensePaidByCorp(exp: Expense, corporationId: string): void {
  if (!corporationId) {
    updateExpense(exp.id, { ...exp, paidBy: undefined });
    return;
  }
  updateExpense(exp.id, { ...exp, paidBy: { ...(exp.paidBy ?? {}), corporationId } });
}

function updateExpensePaidBy(exp: Expense, patch: Partial<ExpensePaidBy>): void {
  if (!exp.paidBy) return;
  updateExpense(exp.id, { ...exp, paidBy: { ...exp.paidBy, ...patch } });
}

function setExpenseBusiness(exp: Expense, businessId: string): void {
  if (!businessId) {
    updateExpense(exp.id, { ...exp, businessPart: undefined });
    return;
  }
  updateExpense(exp.id, { ...exp, businessPart: { ...(exp.businessPart ?? {}), businessId } });
}

function updateExpenseBusinessPart(exp: Expense, patch: Partial<ExpenseBusinessPart>): void {
  if (!exp.businessPart) return;
  updateExpense(exp.id, { ...exp, businessPart: { ...exp.businessPart, ...patch } });
}

// --- Growth helper for FIXED amounts ---
function buildGrowth(type: Growth['_type']): Growth | undefined {
  switch (type) {
    case 'INFLATION':
      return undefined;
    case 'NONE':
      return { _type: 'NONE' };
    case 'SHELTER':
      return { _type: 'SHELTER' };
    case 'WAGES':
      return { _type: 'WAGES' };
    case 'RATE':
      return { _type: 'RATE', rate: 0 };
  }
}

function updateFixedGrowth(amount: PlanAmount, type: Growth['_type']): PlanAmount {
  if (amount._type !== 'FIXED') return amount;
  return { _type: 'FIXED', value: amount.value, growth: buildGrowth(type) };
}

function updateFixedGrowthRate(amount: PlanAmount, rate: number | null): PlanAmount {
  if (amount._type !== 'FIXED') return amount;
  return { _type: 'FIXED', value: amount.value, growth: { _type: 'RATE', rate: rate ?? 0 } };
}

// --- Transfers ---
function addTransfer(): void {
  const idx = transfers.value.length + 1;
  const next: Transfer = {
    id: `transfer-${idx}`,
    name: `Transfer ${idx}`,
    group: 'Savings',
    amount: fixedAmount(0),
    frequency: 'YEARLY',
    toAccountId: accounts.value[0]?.id ?? '',
  };
  updateBudget({ transfers: [...transfers.value, next] });
  activeTab.value = 'transfers';
  selectedTransferId.value = next.id;
}

function updateTransfer(id: string, next: Transfer): void {
  updateBudget({ transfers: transfers.value.map((t) => (t.id === id ? next : t)) });
}

function setTransferAmountType(tr: Transfer, type: PlanAmount['_type']): void {
  let amount: PlanAmount;
  switch (type) {
    case 'FIXED':
      amount = fixedAmount(tr.amount._type === 'FIXED' ? tr.amount.value : 0);
      break;
    case 'TFSA_DOLLAR_LIMIT':
    case 'TFSA_ROOM':
    case 'RRSP_ROOM':
    case 'RRSP_NEW_ROOM':
    case 'FHSA_ROOM':
    case 'CESG_MAXIMUM':
    case 'CHILD_BENEFITS':
    case 'BALANCE':
    case 'RRIF_MINIMUM':
    case 'LIF_MINIMUM':
    case 'LIF_MAXIMUM':
      amount = { _type: type };
      break;
    default:
      amount = fixedAmount(0);
      break;
  }
  updateTransfer(tr.id, { ...tr, amount });
}

function setRrspWithdrawalType(tr: Transfer, raw: string): void {
  let rrspWithdrawal: RrspWithdrawal | undefined;
  if (raw === 'HOME_BUYERS_PLAN') {
    rrspWithdrawal = { _type: 'HOME_BUYERS_PLAN' };
  } else if (raw === 'LIFELONG_LEARNING_PLAN') {
    rrspWithdrawal = { _type: 'LIFELONG_LEARNING_PLAN', student: 'INDIVIDUAL' };
  }
  updateTransfer(tr.id, { ...tr, rrspWithdrawal });
}

function updateLlpYears(tr: Transfer, raw: string): void {
  if (tr.rrspWithdrawal?._type !== 'LIFELONG_LEARNING_PLAN') return;
  const years = raw
    .split(',')
    .map((part) => part.trim())
    .filter((part) => /^\d{4}$/.test(part))
    .map((part) => Number(part));
  updateTransfer(tr.id, {
    ...tr,
    rrspWithdrawal: {
      ...tr.rrspWithdrawal,
      qualifyingStudentYears: years.length > 0 ? years : undefined,
    },
  });
}

function duplicateTransfer(): void {
  const tr = selectedTransfer.value;
  if (!tr) return;
  const copy: Transfer = {
    ...structuredClone(tr),
    id: `${tr.id}-copy-${Date.now()}`,
    name: `${tr.name || 'Transfer'} (copy)`,
  };
  updateBudget({ transfers: [...transfers.value, copy] });
  selectedTransferId.value = copy.id;
}

function removeTransfer(): void {
  const tr = selectedTransfer.value;
  if (!tr) return;
  updateBudget({ transfers: transfers.value.filter((t) => t.id !== tr.id) });
  selectedTransferId.value = null;
}

function onAddSpendingItem(id: string): void {
  if (id === 'expense') addExpense();
  else if (id === 'transfer') addTransfer();
}

function accountName(id: string | undefined): string {
  if (!id) return 'Cash-flow';
  return accounts.value.find((a) => a.id === id)?.name || id;
}
</script>

<template>
  <div class="spending-view">
    <PageHeader
      title="Spending & Savings"
      subtitle="Household expenses, budget settings, and recurring account transfers"
      guide="budget"
    >
      <template #actions>
        <AddMenuButton label="Add" :items="SPENDING_ADD_ITEMS" @select="onAddSpendingItem" />
      </template>
    </PageHeader>

    <div class="chips-bar" aria-label="Budget summary">
      <span class="chip">
        <span class="chip-label">Annual expenses</span>
        <span class="chip-value tabular-nums">
          {{ Money.format(budgetSummary?.expenses?.annualTotal) }}
        </span>
      </span>
      <span class="chip">
        <span class="chip-label">One-time expenses</span>
        <span class="chip-value tabular-nums">
          {{ Money.format(budgetSummary?.expenses?.oneTimeTotal) }}
        </span>
      </span>
      <span class="chip">
        <span class="chip-label">Annual transfers</span>
        <span class="chip-value tabular-nums">
          {{ Money.format(budgetSummary?.transfers?.annualTotal) }}
        </span>
      </span>
      <span class="chip">
        <span class="chip-label">One-time transfers</span>
        <span class="chip-value tabular-nums">
          {{ Money.format(budgetSummary?.transfers?.oneTimeTotal) }}
        </span>
      </span>
      <span v-for="[groupName, groupTotal] in activeGroupChips" :key="`grp-${groupName}`" class="chip chip-group">
        <span class="chip-label">{{ groupName }}</span>
        <span class="chip-value tabular-nums">{{ Money.format(groupTotal) }}</span>
      </span>
      <span v-if="activeUngroupedTotal !== undefined" class="chip chip-group">
        <span class="chip-label">Ungrouped</span>
        <span class="chip-value tabular-nums">{{ Money.format(activeUngroupedTotal) }}</span>
      </span>
    </div>

    <div v-if="(budgetSummary?.warnings?.length ?? 0) > 0" class="warnings-box" role="status">
      <p v-for="(w, idx) in budgetSummary?.warnings" :key="`bw-${idx}`" class="warning-line">
        {{ w.message || w.code }}
      </p>
    </div>

    <SectionCard title="Budget settings" subtitle="Applies across expenses when one spouse dies">
      <div class="grid-3">
        <label class="field">
          <span class="field-label">Age basis person</span>
          <select
            class="text-input"
            :value="budget.ageBasisPersonId"
            @change="(e) => updateBudget({ ageBasisPersonId: (e.target as HTMLSelectElement).value })"
          >
            <option v-for="p in taxpayers" :key="p.id" :value="p.id">
              {{ p.name || p.id }}
            </option>
          </select>
        </label>
        <label class="field">
          <span class="field-label">Survivor spending factor</span>
          <FactorInput
            :model-value="budget.survivorFactor"
            placeholder="0.7"
            @update:model-value="(v) => updateBudget({ survivorFactor: v ?? undefined })"
          />
          <span class="field-hint">Share of spending kept after first death</span>
        </label>
      </div>

      <AdvancedToggle label="Advanced" summary="Corporate group shares">
        <div class="adv-stack">
          <div class="sub-header">
            <h3 class="sub-heading">Corporate shares by expense group</h3>
            <button type="button" class="btn-secondary" @click="addGroupShare">
              <span class="icon icon-sm" aria-hidden="true">add</span>
              <span>Add group share</span>
            </button>
          </div>
          <div v-if="groupShares.length > 0" class="group-share-list">
            <div v-for="(gs, idx) in groupShares" :key="`gs-${idx}`" class="group-share-card">
              <div class="grid-4">
                <label class="field">
                  <span class="field-label">Expense group</span>
                  <input
                    type="text"
                    class="text-input"
                    :value="gs.group"
                    placeholder="e.g. Home"
                    @input="(e) => updateGroupShare(idx, { group: (e.target as HTMLInputElement).value })"
                  />
                </label>
                <label class="field">
                  <span class="field-label">Corporation</span>
                  <select
                    class="text-input"
                    :value="gs.paidBy.corporationId"
                    @change="(e) => updateGroupSharePaidBy(idx, { corporationId: (e.target as HTMLSelectElement).value })"
                  >
                    <option value="" disabled>Select corp</option>
                    <option v-for="c in corporations" :key="c.id" :value="c.id">
                      {{ c.name || c.id }}
                    </option>
                  </select>
                </label>
                <label class="field">
                  <span class="field-label">Share (%)</span>
                  <RateInput
                    :model-value="gs.paidBy.share"
                    placeholder="100"
                    @update:model-value="(v) => updateGroupSharePaidBy(idx, { share: v ?? undefined })"
                  />
                </label>
                <label class="field">
                  <span class="field-label">Method</span>
                  <select
                    class="text-input"
                    :value="gs.paidBy.method ?? 'DIRECT'"
                    @change="(e) => updateGroupSharePaidBy(idx, { method: (e.target as HTMLSelectElement).value as ExpensePaidBy['method'] })"
                  >
                    <option value="DIRECT">Direct</option>
                    <option value="REIMBURSED">Reimbursed</option>
                  </select>
                </label>
              </div>
              <div class="grid-4">
                <label class="field">
                  <span class="field-label">Tax category</span>
                  <select
                    class="text-input"
                    :value="gs.paidBy.category ?? 'GENERAL'"
                    @change="(e) => updateGroupSharePaidBy(idx, { category: (e.target as HTMLSelectElement).value as ExpensePaidBy['category'] })"
                  >
                    <option v-for="cat in EXPENSE_CATEGORIES" :key="cat.value" :value="cat.value">
                      {{ cat.label }}
                    </option>
                  </select>
                </label>
                <label class="field">
                  <span class="field-label">Deductible from</span>
                  <select
                    class="text-input"
                    :value="gs.paidBy.deductibleFrom ?? ''"
                    @change="(e) => updateGroupSharePaidBy(idx, { deductibleFrom: ((e.target as HTMLSelectElement).value || undefined) as ExpensePaidBy['deductibleFrom'] })"
                  >
                    <option value="">Auto</option>
                    <option value="BUSINESS_INCOME">Business income</option>
                    <option value="INVESTMENT_INCOME">Investment income</option>
                  </select>
                </label>
                <label class="field">
                  <span class="field-label">Taxable benefit as</span>
                  <select
                    class="text-input"
                    :value="gs.paidBy.taxableBenefitAs ?? ''"
                    @change="(e) => updateGroupSharePaidBy(idx, { taxableBenefitAs: ((e.target as HTMLSelectElement).value || undefined) as ExpensePaidBy['taxableBenefitAs'] })"
                  >
                    <option value="">Auto</option>
                    <option value="EMPLOYEE">Employee</option>
                    <option value="SHAREHOLDER">Shareholder</option>
                  </select>
                </label>
                <label class="field">
                  <span class="field-label">Taxable benefit to</span>
                  <select
                    class="text-input"
                    :value="gs.paidBy.taxableBenefitToId ?? ''"
                    @change="(e) => updateGroupSharePaidBy(idx, { taxableBenefitToId: (e.target as HTMLSelectElement).value || undefined })"
                  >
                    <option value="">Default</option>
                    <option v-for="p in taxpayers" :key="p.id" :value="p.id">
                      {{ p.name || p.id }}
                    </option>
                  </select>
                </label>
              </div>
              <div class="grid-3">
                <div class="field">
                  <span class="field-label">Starts</span>
                  <PlanDateInput
                    compact
                    empty-label="Start of plan"
                    :model-value="gs.starts"
                    @update:model-value="(v) => updateGroupShare(idx, { starts: v ?? undefined })"
                  />
                </div>
                <div class="field">
                  <span class="field-label">Ends</span>
                  <PlanDateInput
                    compact
                    empty-label="No end"
                    :model-value="gs.ends"
                    @update:model-value="(v) => updateGroupShare(idx, { ends: v ?? undefined })"
                  />
                </div>
                <div class="align-end-btn">
                  <button type="button" class="btn-danger" @click="removeGroupShare(idx)">
                    <span>Remove</span>
                  </button>
                </div>
              </div>
            </div>
          </div>
          <p v-else class="muted-note">No group-level corporate shares configured.</p>
        </div>
      </AdvancedToggle>
    </SectionCard>

    <div class="view-tabs" role="tablist">
      <button
        type="button"
        role="tab"
        class="tab-btn"
        :class="{ active: activeTab === 'expenses' }"
        :aria-selected="activeTab === 'expenses'"
        @click="activeTab = 'expenses'"
      >
        Expenses ({{ Count.format(expenses.length) }})
      </button>
      <button
        type="button"
        role="tab"
        class="tab-btn"
        :class="{ active: activeTab === 'transfers' }"
        :aria-selected="activeTab === 'transfers'"
        @click="activeTab = 'transfers'"
      >
        Transfers ({{ Count.format(transfers.length) }})
      </button>
    </div>

    <div v-if="activeTab === 'expenses'" class="split-layout" :class="{ 'has-inspector': Boolean(selectedExpense) }">
      <div class="table-pane">
        <DataTable
          :columns="expenseColumns"
          :rows="expenses"
          :row-key="(exp) => exp.id"
          :row-class="(exp) => (selectedExpense?.id === exp.id ? 'selected' : undefined)"
          selectable
          searchable
          search-placeholder="Filter expenses…"
          csv-name="expenses"
          @row-click="(exp) => (selectedExpenseId = exp.id)"
        >
          <template #cell-name="{ row: exp }">
            <span class="name-cell-inner">
              <span>{{ exp.name || exp.id }}</span>
              <span v-if="exp.schedule?.length" class="row-badge">
                {{ Count.format(exp.schedule.length) }} seg.
              </span>
            </span>
          </template>
          <template #cell-businessShare="{ row: exp }">
            <span
              v-if="expenseBusinessShare(exp)"
              class="share-pill"
              :class="{ inherited: expenseBusinessShare(exp)!.inherited }"
              :title="expenseBusinessShare(exp)!.title"
            >
              {{ expenseBusinessShare(exp)!.label }}
            </span>
            <span v-else class="muted-dash">—</span>
          </template>
          <template #cell-timing="{ row: exp }">
            <PlanDatePill :value="exp.starts" empty-label="Start" />
            <span class="timing-sep">–</span>
            <PlanDatePill :value="exp.ends" empty-label="For life" />
          </template>
          <template #empty>
            <div class="empty-state">
              <p>No expenses added yet.</p>
              <AddMenuButton label="Add expense" :items="ADD_EXPENSE_ITEMS" @select="addExpense" />
            </div>
          </template>
        </DataTable>
      </div>

      <InspectorDrawer
        v-if="selectedExpense"
        :title="`${selectedExpense.name || selectedExpense.id} · Expense`"
        :subtitle="selectedExpense.group || 'Ungrouped'"
        duplicable
        closable
        @duplicate="duplicateExpense"
        @remove="removeExpense"
        @close="selectedExpenseId = null"
      >
        <label class="field">
          <span class="field-label">Name</span>
          <input
            type="text"
            class="text-input"
            :value="selectedExpense.name ?? ''"
            @input="(e) => updateExpense(selectedExpense!.id, { ...selectedExpense!, name: (e.target as HTMLInputElement).value })"
          />
        </label>

        <div class="grid-2">
          <label class="field">
            <span class="field-label">Group</span>
            <input
              type="text"
              class="text-input"
              :value="selectedExpense.group ?? ''"
              placeholder="Living, Travel, Housing…"
              @input="(e) => updateExpense(selectedExpense!.id, { ...selectedExpense!, group: (e.target as HTMLInputElement).value || undefined })"
            />
          </label>
          <label class="field">
            <span class="field-label">Tax credit</span>
            <select
              class="text-input"
              :value="selectedExpense.credit ?? ''"
              @change="(e) => onExpenseCreditChange(selectedExpense!, (e.target as HTMLSelectElement).value)"
            >
              <option value="">None</option>
              <option value="MEDICAL_EXPENSE">Medical expense</option>
              <option value="DONATION">Charitable donation</option>
              <option value="CHILD_CARE">Child care</option>
              <option value="RENT">Rent</option>
              <option value="PROPERTY_TAX">Property tax</option>
            </select>
          </label>
        </div>

        <template v-if="selectedExpense.credit === 'MEDICAL_EXPENSE'">
          <div class="grid-2">
            <label class="field">
              <span class="field-label">For</span>
              <select
                class="text-input"
                :value="selectedExpense.forPersonId ?? ''"
                @change="(e) => updateExpense(selectedExpense!.id, { ...selectedExpense!, forPersonId: (e.target as HTMLSelectElement).value || undefined })"
              >
                <option value="">Household / unspecified</option>
                <option v-for="p in allPeople" :key="p.id" :value="p.id">
                  {{ p.label }}
                </option>
              </select>
            </label>
            <label class="field">
              <span class="field-label">Medical kind</span>
              <select
                class="text-input"
                :value="selectedExpense.medicalKind ?? 'OTHER'"
                @change="(e) => updateExpense(selectedExpense!.id, { ...selectedExpense!, medicalKind: (e.target as HTMLSelectElement).value as Expense['medicalKind'] })"
              >
                <option value="OTHER">General medical</option>
                <option value="ATTENDANT_OR_NURSING_WITH_DTC">Attendant / nursing (with DTC)</option>
                <option value="ATTENDANT_CARE_CAP">Attendant care (up to cap)</option>
                <option value="FULL_TIME_ATTENDANT_AT_HOME">Full-time attendant at home</option>
                <option value="NURSING_HOME">Nursing home</option>
              </select>
            </label>
          </div>
          <label class="check-field">
            <input
              type="checkbox"
              :checked="Boolean(selectedExpense.careOrSupervision)"
              @change="(e) => updateExpense(selectedExpense!.id, { ...selectedExpense!, careOrSupervision: (e.target as HTMLInputElement).checked })"
            />
            <span>Care or supervision of a child under 18</span>
            <FormLineBadge label="ITA s. 118.3(1)" />
          </label>
        </template>

        <template v-else-if="selectedExpense.credit === 'DONATION'">
          <label class="field">
            <span class="field-label">Given by</span>
            <select
              class="text-input"
              :value="selectedExpense.donor ?? ''"
              @change="(e) => updateExpense(selectedExpense!.id, { ...selectedExpense!, donor: (e.target as HTMLSelectElement).value || undefined })"
            >
              <option value="">The household</option>
              <option v-for="p in taxpayers" :key="p.id" :value="p.id">
                {{ p.name || p.id }}
              </option>
            </select>
          </label>
          <label v-if="selectedExpense.amount._type === 'FIXED'" class="check-field">
            <input
              type="checkbox"
              :checked="Boolean(selectedExpense.inKind)"
              @change="(e) => updateExpense(selectedExpense!.id, { ...selectedExpense!, inKind: (e.target as HTMLInputElement).checked })"
            />
            <span>Donate securities in-kind</span>
            <FormLineBadge label="ITA s. 38(a.1)" />
          </label>
        </template>

        <label v-else-if="selectedExpense.credit === 'CHILD_CARE'" class="field">
          <span class="field-label">
            <span>For child</span>
            <FormLineBadge label="T1 21400" />
          </span>
          <select
            class="text-input"
            :value="selectedExpense.forPersonId ?? ''"
            @change="(e) => updateExpense(selectedExpense!.id, { ...selectedExpense!, forPersonId: (e.target as HTMLSelectElement).value || undefined })"
          >
            <option value="">Select child</option>
            <option v-for="p in allPeople" :key="p.id" :value="p.id">
              {{ p.label }}
            </option>
          </select>
        </label>

        <template v-else-if="!selectedExpense.credit && selectedExpense.amount._type === 'FIXED'">
          <label class="check-field">
            <input
              type="checkbox"
              :checked="Boolean(selectedExpense.schoolCost)"
              @change="(e) => onSchoolCostChange(selectedExpense!, (e.target as HTMLInputElement).checked)"
            />
            <span>Post-secondary school cost (draws RESP first)</span>
          </label>
          <label v-if="selectedExpense.schoolCost" class="field">
            <span class="field-label">Student</span>
            <select
              class="text-input"
              :value="selectedExpense.forPersonId ?? ''"
              @change="(e) => updateExpense(selectedExpense!.id, { ...selectedExpense!, forPersonId: (e.target as HTMLSelectElement).value || undefined })"
            >
              <option value="">Select child</option>
              <option v-for="d in childDependants" :key="d.id" :value="d.id">
                {{ d.name || d.id }}
              </option>
            </select>
          </label>
        </template>

        <label class="field">
          <span class="field-label">Amount rule</span>
          <select
            class="text-input"
            :value="selectedExpense.amount._type"
            @change="(e) => setExpenseAmountType(selectedExpense!, (e.target as HTMLSelectElement).value as 'FIXED' | 'BALANCE')"
          >
            <option v-for="opt in EXPENSE_AMOUNT_OPTIONS" :key="opt.value" :value="opt.value">
              {{ opt.label }}
            </option>
          </select>
        </label>

        <div class="grid-2">
          <label v-if="selectedExpense.amount._type === 'FIXED'" class="field">
            <span class="field-label">Amount</span>
            <MoneyInput
              :model-value="selectedExpense.amount.value"
              placeholder="$0"
              @update:model-value="(v) => updateExpense(selectedExpense!.id, { ...selectedExpense!, amount: { ...selectedExpense!.amount, _type: 'FIXED', value: v ?? 0 } })"
            />
          </label>
          <label v-else-if="selectedExpense.amount._type === 'BALANCE'" class="field">
            <span class="field-label">Paid from account</span>
            <select
              class="text-input"
              :value="selectedExpense.fromAccountId ?? ''"
              @change="(e) => updateExpense(selectedExpense!.id, { ...selectedExpense!, fromAccountId: (e.target as HTMLSelectElement).value || undefined })"
            >
              <option value="" disabled>Select account</option>
              <option v-for="acc in unlockedAccounts" :key="acc.id" :value="acc.id">
                {{ acc.name || acc.id }}
              </option>
            </select>
          </label>
          <div v-else class="field">
            <span class="field-label">Amount rule</span>
            <div class="rule-chip-row">
              <span class="muted-note">{{ formatPlanAmount(selectedExpense.amount) }}</span>
              <button
                type="button"
                class="link-btn"
                @click="setExpenseAmountType(selectedExpense!, 'FIXED')"
              >
                Use fixed
              </button>
            </div>
          </div>
          <label class="field">
            <span class="field-label">Frequency</span>
            <select
              class="text-input"
              :value="selectedExpense.frequency ?? 'YEARLY'"
              @change="(e) => updateExpense(selectedExpense!.id, { ...selectedExpense!, frequency: (e.target as HTMLSelectElement).value as Expense['frequency'] })"
            >
              <option v-for="freq in frequencyOptionsFor(selectedExpense.frequency)" :key="freq" :value="freq">
                {{ frequencyLabel(freq) }}
              </option>
            </select>
          </label>
        </div>

        <p v-if="selectedExpense.amount._type === 'BALANCE'" class="muted-note">
          Spends all the selected account can give on each payment date (cash above its minimum, investments sold whole
          with gains realized, registered plans after withholding). Not scaled by age schedule or survivor factor.
        </p>

        <div class="field">
          <span class="field-label">From</span>
          <PlanDateInput
            compact
            empty-label="Start of plan"
            :model-value="selectedExpense.starts"
            @update:model-value="(v) => updateExpense(selectedExpense!.id, { ...selectedExpense!, starts: v ?? undefined })"
          />
        </div>

        <div class="field">
          <span class="field-label">Until</span>
          <PlanDateInput
            compact
            empty-label="For life"
            :model-value="selectedExpense.ends"
            @update:model-value="(v) => updateExpense(selectedExpense!.id, { ...selectedExpense!, ends: v ?? undefined })"
          />
        </div>

        <div v-if="selectedExpense.amount._type === 'FIXED'" class="sub-section">
          <div class="sub-header">
            <span class="field-label">Age schedule</span>
            <button type="button" class="btn-inline" @click="addExpenseSegment">
              <span class="icon icon-xs" aria-hidden="true">add</span>
              <span>Add segment</span>
            </button>
          </div>
          <div v-if="(selectedExpense.schedule?.length ?? 0) > 0" class="segment-list">
            <div v-for="(seg, idx) in selectedExpense.schedule" :key="`seg-${idx}`" class="segment-row">
              <input
                type="number"
                min="0"
                max="120"
                class="text-input tabular-nums"
                placeholder="From"
                aria-label="From age"
                :value="seg.fromAge ?? ''"
                @input="(e) => updateExpenseSegment(idx, { fromAge: parseOptionalInt((e.target as HTMLInputElement).value) })"
              />
              <input
                type="number"
                min="0"
                max="120"
                class="text-input tabular-nums"
                placeholder="Life"
                aria-label="To age"
                :value="seg.toAge ?? ''"
                @input="(e) => updateExpenseSegment(idx, { toAge: parseOptionalInt((e.target as HTMLInputElement).value) })"
              />
              <FactorInput
                :model-value="seg.factor"
                placeholder="1"
                aria-label="Segment factor"
                @update:model-value="(v) => updateExpenseSegment(idx, { factor: v ?? 1 })"
              />
              <button
                type="button"
                class="icon-btn danger"
                title="Remove segment"
                aria-label="Remove segment"
                @click="removeExpenseSegment(idx)"
              >
                <span class="icon icon-xs" aria-hidden="true">close</span>
              </button>
            </div>
          </div>
          <p v-else class="muted-note">No age adjustments — full amount every year.</p>
        </div>

        <label class="field">
          <span class="field-label">Notes</span>
          <textarea
            rows="2"
            class="textarea-input"
            :value="selectedExpense.notes ?? ''"
            @input="(e) => updateExpense(selectedExpense!.id, { ...selectedExpense!, notes: (e.target as HTMLTextAreaElement).value || undefined })"
          />
        </label>

        <AdvancedToggle
          v-if="selectedExpense.amount._type === 'FIXED'"
          label="Advanced"
          summary="Survivor factor, growth, account, carrying charge, corp/T2125"
        >
          <div class="adv-stack">
            <label v-if="selectedExpense.amount._type === 'FIXED'" class="field">
              <span class="field-label">Growth</span>
              <select
                class="text-input"
                :value="selectedExpense.amount.growth?._type ?? 'INFLATION'"
                @change="(e) => updateExpense(selectedExpense!.id, { ...selectedExpense!, amount: updateFixedGrowth(selectedExpense!.amount, (e.target as HTMLSelectElement).value as Growth['_type']) })"
              >
                <option value="INFLATION">Inflation</option>
                <option value="NONE">None (nominal)</option>
                <option value="SHELTER">Shelter</option>
                <option value="WAGES">Wages</option>
                <option value="RATE">Own rate</option>
              </select>
            </label>
            <label
              v-if="selectedExpense.amount._type === 'FIXED' && selectedExpense.amount.growth?._type === 'RATE'"
              class="field"
            >
              <span class="field-label">Own yearly growth rate</span>
              <RateInput
                :model-value="selectedExpense.amount.growth.rate"
                placeholder="0"
                @update:model-value="(v) => updateExpense(selectedExpense!.id, { ...selectedExpense!, amount: updateFixedGrowthRate(selectedExpense!.amount, v) })"
              />
            </label>
            <label class="field">
              <span class="field-label">Survivor factor override</span>
              <FactorInput
                :model-value="selectedExpense.survivorFactor"
                placeholder="Default"
                @update:model-value="(v) => updateExpense(selectedExpense!.id, { ...selectedExpense!, survivorFactor: v ?? undefined })"
              />
            </label>
            <label class="field">
              <span class="field-label">Paid from account</span>
              <select
                class="text-input"
                :value="selectedExpense.fromAccountId ?? ''"
                @change="(e) => updateExpense(selectedExpense!.id, { ...selectedExpense!, fromAccountId: (e.target as HTMLSelectElement).value || undefined })"
              >
                <option value="">Default: cash-flow account</option>
                <option v-for="acc in accounts" :key="acc.id" :value="acc.id">
                  {{ acc.name || acc.id }}
                </option>
              </select>
            </label>
            <label class="field">
              <span class="field-label">
                <span>Carrying charge for</span>
                <FormLineBadge label="T1 22100" />
              </span>
              <select
                class="text-input"
                :value="selectedExpense.carryingChargeFor ?? ''"
                @change="(e) => updateExpense(selectedExpense!.id, { ...selectedExpense!, carryingChargeFor: (e.target as HTMLSelectElement).value || undefined })"
              >
                <option value="">Not a carrying charge</option>
                <option v-for="acc in nonRegisteredAccounts" :key="acc.id" :value="acc.id">
                  {{ acc.name || acc.id }}
                </option>
              </select>
            </label>

            <div class="nested-box">
              <label class="field">
                <span class="field-label">Paid by corporation</span>
                <select
                  class="text-input"
                  :value="selectedExpense.paidBy?.corporationId ?? ''"
                  @change="(e) => setExpensePaidByCorp(selectedExpense!, (e.target as HTMLSelectElement).value)"
                >
                  <option value="">None (household only)</option>
                  <option v-for="c in corporations" :key="c.id" :value="c.id">
                    {{ c.name || c.id }}
                  </option>
                </select>
              </label>
              <template v-if="selectedExpense.paidBy">
                <div class="grid-2">
                  <label class="field">
                    <span class="field-label">Corporate share (%)</span>
                    <RateInput
                      :model-value="selectedExpense.paidBy.share"
                      placeholder="100"
                      @update:model-value="(v) => updateExpensePaidBy(selectedExpense!, { share: v ?? undefined })"
                    />
                  </label>
                  <label class="field">
                    <span class="field-label">Method</span>
                    <select
                      class="text-input"
                      :value="selectedExpense.paidBy.method ?? 'DIRECT'"
                      @change="(e) => updateExpensePaidBy(selectedExpense!, { method: (e.target as HTMLSelectElement).value as ExpensePaidBy['method'] })"
                    >
                      <option value="DIRECT">Direct</option>
                      <option value="REIMBURSED">Reimbursed</option>
                    </select>
                  </label>
                </div>
                <label class="field">
                  <span class="field-label">Tax category</span>
                  <select
                    class="text-input"
                    :value="selectedExpense.paidBy.category ?? 'GENERAL'"
                    @change="(e) => updateExpensePaidBy(selectedExpense!, { category: (e.target as HTMLSelectElement).value as ExpensePaidBy['category'] })"
                  >
                    <option v-for="cat in EXPENSE_CATEGORIES" :key="cat.value" :value="cat.value">
                      {{ cat.label }}
                    </option>
                  </select>
                </label>
                <div class="grid-2">
                  <label class="field">
                    <span class="field-label">Deductible from</span>
                    <select
                      class="text-input"
                      :value="selectedExpense.paidBy.deductibleFrom ?? ''"
                      @change="(e) => updateExpensePaidBy(selectedExpense!, { deductibleFrom: ((e.target as HTMLSelectElement).value || undefined) as ExpensePaidBy['deductibleFrom'] })"
                    >
                      <option value="">Auto</option>
                      <option value="BUSINESS_INCOME">Business income</option>
                      <option value="INVESTMENT_INCOME">Investment income</option>
                    </select>
                  </label>
                  <label class="field">
                    <span class="field-label">Taxable benefit as</span>
                    <select
                      class="text-input"
                      :value="selectedExpense.paidBy.taxableBenefitAs ?? ''"
                      @change="(e) => updateExpensePaidBy(selectedExpense!, { taxableBenefitAs: ((e.target as HTMLSelectElement).value || undefined) as ExpensePaidBy['taxableBenefitAs'] })"
                    >
                      <option value="">Auto</option>
                      <option value="EMPLOYEE">Employee</option>
                      <option value="SHAREHOLDER">Shareholder</option>
                    </select>
                  </label>
                </div>
                <label class="field">
                  <span class="field-label">Taxable benefit to</span>
                  <select
                    class="text-input"
                    :value="selectedExpense.paidBy.taxableBenefitToId ?? ''"
                    @change="(e) => updateExpensePaidBy(selectedExpense!, { taxableBenefitToId: (e.target as HTMLSelectElement).value || undefined })"
                  >
                    <option value="">Default</option>
                    <option v-for="p in taxpayers" :key="p.id" :value="p.id">
                      {{ p.name || p.id }}
                    </option>
                  </select>
                </label>
              </template>
            </div>

            <div class="nested-box">
              <label class="field">
                <span class="field-label">
                  <span>Sole proprietorship share</span>
                  <FormLineBadge label="T2125" />
                </span>
                <select
                  class="text-input"
                  :value="selectedExpense.businessPart?.businessId ?? ''"
                  @change="(e) => setExpenseBusiness(selectedExpense!, (e.target as HTMLSelectElement).value)"
                >
                  <option value="">None</option>
                  <option v-for="b in businesses" :key="b.id" :value="b.id">
                    {{ b.name || b.id }}
                  </option>
                </select>
              </label>
              <template v-if="selectedExpense.businessPart">
                <div class="grid-2">
                  <label class="field">
                    <span class="field-label">Business share (%)</span>
                    <RateInput
                      :model-value="selectedExpense.businessPart.share"
                      placeholder="100"
                      @update:model-value="(v) => updateExpenseBusinessPart(selectedExpense!, { share: v ?? undefined })"
                    />
                  </label>
                  <label class="field">
                    <span class="field-label">Category</span>
                    <select
                      class="text-input"
                      :value="selectedExpense.businessPart.category ?? 'GENERAL'"
                      @change="(e) => updateExpenseBusinessPart(selectedExpense!, { category: (e.target as HTMLSelectElement).value as ExpenseBusinessPart['category'] })"
                    >
                      <option v-for="cat in EXPENSE_CATEGORIES" :key="cat.value" :value="cat.value">
                        {{ cat.label }}
                      </option>
                    </select>
                  </label>
                </div>
                <label class="check-field">
                  <input
                    type="checkbox"
                    :checked="Boolean(selectedExpense.businessPart.workSpaceInHome)"
                    @change="(e) => updateExpenseBusinessPart(selectedExpense!, { workSpaceInHome: (e.target as HTMLInputElement).checked })"
                  />
                  <span>Work space in home</span>
                  <FormLineBadge label="ITA s. 18(12)" />
                </label>
              </template>
            </div>
          </div>
        </AdvancedToggle>
      </InspectorDrawer>
    </div>

    <div v-else class="split-layout" :class="{ 'has-inspector': Boolean(selectedTransfer) }">
      <div class="table-pane">
        <DataTable
          :columns="transferColumns"
          :rows="transfers"
          :row-key="(tr) => tr.id"
          :row-class="(tr) => (selectedTransfer?.id === tr.id ? 'selected' : undefined)"
          selectable
          searchable
          search-placeholder="Filter transfers…"
          csv-name="transfers"
          @row-click="(tr) => (selectedTransferId = tr.id)"
        >
          <template #cell-timing="{ row: tr }">
            <PlanDatePill :value="tr.starts" empty-label="Start" />
            <span class="timing-sep">–</span>
            <PlanDatePill :value="tr.ends" empty-label="For life" />
          </template>
          <template #empty>
            <div class="empty-state">
              <p>No recurring transfers added yet.</p>
              <AddMenuButton label="Add transfer" :items="ADD_TRANSFER_ITEMS" @select="addTransfer" />
            </div>
          </template>
        </DataTable>
      </div>

      <InspectorDrawer
        v-if="selectedTransfer"
        :title="`${selectedTransfer.name || selectedTransfer.id} · Transfer`"
        :subtitle="selectedTransfer.group || 'Savings'"
        duplicable
        closable
        @duplicate="duplicateTransfer"
        @remove="removeTransfer"
        @close="selectedTransferId = null"
      >
        <div class="grid-2">
          <label class="field">
            <span class="field-label">Name</span>
            <input
              type="text"
              class="text-input"
              :value="selectedTransfer.name ?? ''"
              @input="(e) => updateTransfer(selectedTransfer!.id, { ...selectedTransfer!, name: (e.target as HTMLInputElement).value })"
            />
          </label>
          <label class="field">
            <span class="field-label">Group</span>
            <input
              type="text"
              class="text-input"
              :value="selectedTransfer.group ?? ''"
              placeholder="Savings, Registered…"
              @input="(e) => updateTransfer(selectedTransfer!.id, { ...selectedTransfer!, group: (e.target as HTMLInputElement).value || undefined })"
            />
          </label>
        </div>

        <div class="grid-2">
          <label class="field">
            <span class="field-label">From account</span>
            <select
              class="text-input"
              :value="selectedTransfer.fromAccountId ?? ''"
              @change="(e) => updateTransfer(selectedTransfer!.id, { ...selectedTransfer!, fromAccountId: (e.target as HTMLSelectElement).value || undefined })"
            >
              <option value="">Cash-flow account</option>
              <option v-for="acc in accounts" :key="acc.id" :value="acc.id">
                {{ acc.name || acc.id }}
              </option>
            </select>
          </label>
          <label class="field">
            <span class="field-label">To account</span>
            <select
              class="text-input"
              :value="selectedTransfer.toAccountId"
              @change="(e) => updateTransfer(selectedTransfer!.id, { ...selectedTransfer!, toAccountId: (e.target as HTMLSelectElement).value })"
            >
              <option v-for="acc in accounts" :key="acc.id" :value="acc.id">
                {{ acc.name || acc.id }}
              </option>
            </select>
          </label>
        </div>

        <label class="field">
          <span class="field-label">Amount rule</span>
          <select
            class="text-input"
            :value="selectedTransfer.amount._type"
            @change="(e) => setTransferAmountType(selectedTransfer!, (e.target as HTMLSelectElement).value as PlanAmount['_type'])"
          >
            <option v-for="opt in TRANSFER_RULE_OPTIONS" :key="opt.value" :value="opt.value">
              {{ opt.label }}
            </option>
          </select>
        </label>

        <label v-if="selectedTransfer.amount._type === 'CESG_MAXIMUM'" class="check-field">
          <input
            type="checkbox"
            :checked="Boolean(selectedTransfer.amount.catchUp)"
            @change="(e) => updateTransfer(selectedTransfer!.id, { ...selectedTransfer!, amount: { _type: 'CESG_MAXIMUM', catchUp: (e.target as HTMLInputElement).checked } })"
          />
          <span>Include CESG carry-forward catch-up</span>
        </label>

        <div class="grid-2">
          <label v-if="selectedTransfer.amount._type === 'FIXED'" class="field">
            <span class="field-label">Amount</span>
            <MoneyInput
              :model-value="selectedTransfer.amount.value"
              placeholder="$0"
              @update:model-value="(v) => updateTransfer(selectedTransfer!.id, { ...selectedTransfer!, amount: { ...selectedTransfer!.amount, _type: 'FIXED', value: v ?? 0 } })"
            />
          </label>
          <label class="field">
            <span class="field-label">Frequency</span>
            <select
              class="text-input"
              :value="selectedTransfer.frequency ?? 'YEARLY'"
              @change="(e) => updateTransfer(selectedTransfer!.id, { ...selectedTransfer!, frequency: (e.target as HTMLSelectElement).value as Transfer['frequency'] })"
            >
              <option v-for="freq in frequencyOptionsFor(selectedTransfer.frequency)" :key="freq" :value="freq">
                {{ frequencyLabel(freq) }}
              </option>
            </select>
          </label>
        </div>

        <div class="field">
          <span class="field-label">Starts</span>
          <PlanDateInput
            compact
            empty-label="Start of plan"
            :model-value="selectedTransfer.starts"
            @update:model-value="(v) => updateTransfer(selectedTransfer!.id, { ...selectedTransfer!, starts: v ?? undefined })"
          />
        </div>

        <div class="field">
          <span class="field-label">Ends</span>
          <PlanDateInput
            compact
            empty-label="For life"
            :model-value="selectedTransfer.ends"
            @update:model-value="(v) => updateTransfer(selectedTransfer!.id, { ...selectedTransfer!, ends: v ?? undefined })"
          />
        </div>

        <label class="check-field">
          <input
            type="checkbox"
            :checked="Boolean(selectedTransfer.fhsaQualifyingWithdrawal)"
            @change="(e) => updateTransfer(selectedTransfer!.id, { ...selectedTransfer!, fhsaQualifyingWithdrawal: (e.target as HTMLInputElement).checked })"
          />
          <span>FHSA qualifying home withdrawal</span>
          <FormLineBadge label="ITA s. 146.6(1)" />
        </label>

        <label class="field">
          <span class="field-label">Notes</span>
          <textarea
            rows="2"
            class="textarea-input"
            :value="selectedTransfer.notes ?? ''"
            @input="(e) => updateTransfer(selectedTransfer!.id, { ...selectedTransfer!, notes: (e.target as HTMLTextAreaElement).value || undefined })"
          />
        </label>

        <AdvancedToggle label="Advanced" summary="Growth, HBP / LLP RRSP withdrawal">
          <div class="adv-stack">
            <label v-if="selectedTransfer.amount._type === 'FIXED'" class="field">
              <span class="field-label">Growth</span>
              <select
                class="text-input"
                :value="selectedTransfer.amount.growth?._type ?? 'INFLATION'"
                @change="(e) => updateTransfer(selectedTransfer!.id, { ...selectedTransfer!, amount: updateFixedGrowth(selectedTransfer!.amount, (e.target as HTMLSelectElement).value as Growth['_type']) })"
              >
                <option value="INFLATION">Inflation</option>
                <option value="NONE">None (nominal)</option>
                <option value="SHELTER">Shelter</option>
                <option value="WAGES">Wages</option>
                <option value="RATE">Own rate</option>
              </select>
            </label>
            <label
              v-if="selectedTransfer.amount._type === 'FIXED' && selectedTransfer.amount.growth?._type === 'RATE'"
              class="field"
            >
              <span class="field-label">Own yearly growth rate</span>
              <RateInput
                :model-value="selectedTransfer.amount.growth.rate"
                placeholder="0"
                @update:model-value="(v) => updateTransfer(selectedTransfer!.id, { ...selectedTransfer!, amount: updateFixedGrowthRate(selectedTransfer!.amount, v) })"
              />
            </label>

            <div class="nested-box">
              <label class="field">
                <span class="field-label">RRSP tax-free withdrawal program</span>
                <select
                  class="text-input"
                  :value="selectedTransfer.rrspWithdrawal?._type ?? ''"
                  @change="(e) => setRrspWithdrawalType(selectedTransfer!, (e.target as HTMLSelectElement).value)"
                >
                  <option value="">None</option>
                  <option value="HOME_BUYERS_PLAN">Home Buyers' Plan (HBP)</option>
                  <option value="LIFELONG_LEARNING_PLAN">Lifelong Learning Plan (LLP)</option>
                </select>
              </label>
              <template v-if="selectedTransfer.rrspWithdrawal?._type === 'HOME_BUYERS_PLAN'">
                <label class="field">
                  <span class="field-label">Qualifying home acquired</span>
                  <input
                    type="date"
                    class="text-input tabular-nums"
                    :value="selectedTransfer.rrspWithdrawal.qualifyingHomeAcquired ?? ''"
                    @input="(e) => updateTransfer(selectedTransfer!.id, { ...selectedTransfer!, rrspWithdrawal: { _type: 'HOME_BUYERS_PLAN', qualifyingHomeAcquired: (e.target as HTMLInputElement).value || undefined, specifiedDisabledPerson: selectedTransfer!.rrspWithdrawal?._type === 'HOME_BUYERS_PLAN' ? selectedTransfer!.rrspWithdrawal.specifiedDisabledPerson : undefined } })"
                  />
                </label>
                <label class="check-field">
                  <input
                    type="checkbox"
                    :checked="Boolean(selectedTransfer.rrspWithdrawal.specifiedDisabledPerson)"
                    @change="(e) => updateTransfer(selectedTransfer!.id, { ...selectedTransfer!, rrspWithdrawal: { _type: 'HOME_BUYERS_PLAN', qualifyingHomeAcquired: selectedTransfer!.rrspWithdrawal?._type === 'HOME_BUYERS_PLAN' ? selectedTransfer!.rrspWithdrawal.qualifyingHomeAcquired : undefined, specifiedDisabledPerson: (e.target as HTMLInputElement).checked } })"
                  />
                  <span>Specified disabled person</span>
                  <FormLineBadge label="T1036 6a" />
                </label>
              </template>
              <template v-else-if="selectedTransfer.rrspWithdrawal?._type === 'LIFELONG_LEARNING_PLAN'">
                <label class="field">
                  <span class="field-label">
                    <span>Designated student</span>
                    <FormLineBadge label="T1 Sch 7 26400" />
                  </span>
                  <select
                    class="text-input"
                    :value="selectedTransfer.rrspWithdrawal.student ?? 'INDIVIDUAL'"
                    @change="(e) => updateTransfer(selectedTransfer!.id, { ...selectedTransfer!, rrspWithdrawal: { _type: 'LIFELONG_LEARNING_PLAN', student: (e.target as HTMLSelectElement).value as 'INDIVIDUAL' | 'SPOUSE', qualifyingStudentYears: selectedTransfer!.rrspWithdrawal?._type === 'LIFELONG_LEARNING_PLAN' ? selectedTransfer!.rrspWithdrawal.qualifyingStudentYears : undefined } })"
                  >
                    <option value="INDIVIDUAL">Individual</option>
                    <option value="SPOUSE">Spouse or common-law partner</option>
                  </select>
                </label>
                <label class="field">
                  <span class="field-label">Qualifying student years</span>
                  <input
                    type="text"
                    class="text-input tabular-nums"
                    placeholder="2026, 2027"
                    :value="(selectedTransfer.rrspWithdrawal.qualifyingStudentYears ?? []).join(', ')"
                    @change="(e) => updateLlpYears(selectedTransfer!, (e.target as HTMLInputElement).value)"
                  />
                </label>
              </template>
            </div>
          </div>
        </AdvancedToggle>
      </InspectorDrawer>
    </div>
  </div>
</template>

<style scoped>
.chips-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: var(--space-md);
}

.chip {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 12px;
  border-radius: 6px;
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  font-size: 13px;
}

.chip-group {
  background: var(--color-surface-subtle);
}

.chip-label {
  color: var(--color-on-surface-variant);
}

.chip-value {
  font-weight: 600;
  color: var(--color-on-surface);
}

.warnings-box {
  margin-bottom: var(--space-md);
  padding: 10px 14px;
  border-radius: 6px;
  border: 1px solid var(--color-error);
  background: var(--color-error-container);
  color: var(--color-on-error-container);
  font-size: 13px;
}

.warning-line {
  margin: 0;
}

.view-tabs {
  display: flex;
  gap: 4px;
  border-bottom: 1px solid var(--color-border);
  margin: var(--space-lg) 0 var(--space-md);
}

.tab-btn {
  padding: 8px 14px;
  border: none;
  border-bottom: 2px solid transparent;
  background: transparent;
  color: var(--color-on-surface-variant);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
}

.tab-btn.active {
  color: var(--color-primary);
  border-bottom-color: var(--color-primary);
}

.split-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: var(--space-md);
  align-items: start;
}

.split-layout.has-inspector {
  grid-template-columns: minmax(0, 64%) minmax(320px, 36%);
}

.table-card {
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  overflow-x: auto;
}

.data-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.data-table th,
.data-table td {
  padding: 10px 12px;
  border-bottom: 1px solid var(--color-border);
  text-align: left;
}

.data-table th {
  background: var(--color-surface-subtle);
  font-size: 12px;
  font-weight: 500;
  color: var(--color-on-surface-variant);
  white-space: nowrap;
}

.num-col {
  text-align: right;
}

.data-table tbody tr {
  cursor: pointer;
}

.data-table tbody tr:hover {
  background: var(--color-surface-subtle);
}

.data-table tbody tr:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: -2px;
}

.data-table tbody tr.selected {
  background: var(--color-primary-container);
}

.data-table tbody tr.selected td:first-child {
  box-shadow: inset 3px 0 0 var(--color-primary);
}

.name-cell {
  font-weight: 500;
}

.name-cell-inner {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.row-badge {
  display: inline-flex;
  padding: 1px 6px;
  border-radius: var(--radius-full);
  background: var(--color-surface-subtle);
  border: 1px solid var(--color-border);
  font-size: 11px;
  font-weight: 500;
  color: var(--color-on-surface-subtle);
}

.timing-cell {
  white-space: nowrap;
}

.timing-sep {
  margin: 0 4px;
  color: var(--color-muted);
}

.empty-state {
  padding: 36px 24px;
  text-align: center;
  color: var(--color-muted);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}

.empty-state p {
  margin: 0;
}

.grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}

.grid-3 {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
}

.grid-4 {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.field-label {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 500;
  color: var(--color-on-surface);
}

.field-hint {
  font-size: 12px;
  color: var(--color-muted);
}

.sub-section {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.sub-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.sub-heading {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
}

.segment-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.segment-row {
  display: grid;
  grid-template-columns: 1fr 1fr 1fr 30px;
  gap: 6px;
  align-items: center;
}

.nested-box {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: var(--color-surface);
}

.group-share-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.group-share-card {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 12px 14px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: var(--color-surface);
}

.align-end-btn {
  display: flex;
  align-items: flex-end;
  justify-content: flex-end;
}

.rule-chip-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 36px;
  gap: 8px;
}

.link-btn {
  border: none;
  background: transparent;
  color: var(--color-primary);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  padding: 0;
}

.adv-stack {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.check-field {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  cursor: pointer;
}

.muted-note {
  margin: 0;
  font-size: 12px;
  color: var(--color-muted);
}

.icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 6px;
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface-variant);
  cursor: pointer;
}

.icon-btn.danger:hover {
  background: var(--color-error-container);
  border-color: var(--color-error);
  color: var(--color-error);
}

.table-pane {
  min-width: 0;
}

.share-pill {
  display: inline-flex;
  align-items: center;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 500;
  white-space: nowrap;
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
}

.share-pill.inherited {
  background: var(--color-surface-subtle);
  color: var(--color-on-surface-variant);
  border: 1px dashed var(--color-border);
}

.muted-dash {
  color: var(--color-muted);
}
</style>
