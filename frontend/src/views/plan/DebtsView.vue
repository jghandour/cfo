<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue';
import PageHeader from '@/components/ui/PageHeader.vue';
import AddMenuButton, { type AddMenuItem } from '@/components/ui/AddMenuButton.vue';
import DataTable, { type DataTableColumn } from '@/components/ui/DataTable.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import RateInput from '@/components/ui/RateInput.vue';
import PlanDateInput from '@/components/ui/PlanDateInput.vue';
import InspectorDrawer from '@/components/ui/InspectorDrawer.vue';
import AdvancedToggle from '@/components/ui/AdvancedToggle.vue';
import FormLineBadge from '@/components/ui/FormLineBadge.vue';
import { Money, Rate, enumLabel, parseOptionalInt } from '@/lib/format';
import { currentPlan, inputSummary, planVersion } from '@/stores/planStore';
import type { components } from '@/api/schema';

type Debt = components['schemas']['Debt'];
type DebtType = NonNullable<Debt['type']>;
type DebtRenewal = components['schemas']['DebtTerms.Renewal'];
type SpousalLoan = components['schemas']['SpousalLoan'];
type SpousalLoanRepayment = components['schemas']['SpousalLoan.Repayment'];
type Taxpayer = components['schemas']['Taxpayer'];

const DEBT_ADD_ITEMS: readonly AddMenuItem[] = [
  { id: 'MORTGAGE', label: 'Mortgage', description: 'Property-secured amortized mortgage', group: 'Household debts' },
  { id: 'HELOC', label: 'HELOC', description: 'Home equity line of credit', group: 'Household debts' },
  { id: 'PORTFOLIO_LINE_OF_CREDIT', label: 'Portfolio LOC (PLOC)', description: 'Margin line against an investment account', group: 'Household debts' },
  { id: 'LINE_OF_CREDIT', label: 'Line of credit', description: 'Unsecured revolving line of credit', group: 'Household debts' },
  { id: 'LOAN', label: 'Term loan', description: 'Fixed-term personal or investment loan', group: 'Household debts' },
  { id: 'spousal-loan', label: 'Spousal loan', description: 'Prescribed-rate spousal loan', group: 'Inter-spouse' },
];

const DEBT_TYPE_LABELS: Record<string, string> = {
  MORTGAGE: 'Mortgage',
  HELOC: 'HELOC',
  LINE_OF_CREDIT: 'Line of credit',
  PORTFOLIO_LINE_OF_CREDIT: 'Portfolio LOC',
  LOAN: 'Loan',
};

const FREQUENCY_OPTIONS: ReadonlyArray<{ value: NonNullable<Debt['frequency']>; label: string }> = [
  { value: 'MONTHLY', label: 'Monthly' },
  { value: 'BIWEEKLY', label: 'Bi-weekly' },
  { value: 'WEEKLY', label: 'Weekly' },
  { value: 'SEMI_MONTHLY', label: 'Semi-monthly' },
  { value: 'QUARTERLY', label: 'Quarterly' },
  { value: 'SEMI_ANNUALLY', label: 'Semi-annually' },
  { value: 'YEARLY', label: 'Yearly' },
  { value: 'SINGLE', label: 'Single' },
];

const activeTab = ref<'debts' | 'spousal'>('debts');
const selectedDebtId = ref<string | null>(null);
const selectedLoanId = ref<string | null>(null);
const newMissedYear = reactive<Record<string, string | number>>({});

watch(planVersion, () => {
  activeTab.value = 'debts';
  selectedDebtId.value = null;
  selectedLoanId.value = null;
  for (const key of Object.keys(newMissedYear)) delete newMissedYear[key];
});

const debts = computed<Debt[]>(() => currentPlan.value.debts ?? []);
const spousalLoans = computed<SpousalLoan[]>(() => currentPlan.value.spousalLoans ?? []);
const taxpayers = computed<Taxpayer[]>(() =>
  (currentPlan.value.people ?? []).filter((p): p is Taxpayer => p._type === 'TAXPAYER'),
);
const properties = computed(() => currentPlan.value.properties ?? []);
const accounts = computed(() => currentPlan.value.accounts ?? []);
const pledgeableAccounts = computed(() =>
  accounts.value.filter((a) => a._type === 'NON_REGISTERED' || a._type === 'TFSA'),
);

const selectedDebt = computed<Debt | null>(() => {
  if (!selectedDebtId.value) return null;
  return debts.value.find((d) => d.id === selectedDebtId.value) ?? null;
});

const selectedLoan = computed<SpousalLoan | null>(() => {
  if (!selectedLoanId.value) return null;
  return spousalLoans.value.find((l) => l.id === selectedLoanId.value) ?? null;
});

function addDebt(type: DebtType = 'MORTGAGE'): void {
  const idx = debts.value.length + 1;
  const label = DEBT_TYPE_LABELS[type] ?? 'Debt';
  const base: Debt = {
    id: `debt-${idx}`,
    name: `${label} ${idx}`,
    type,
    ownerId: taxpayers.value[0]?.id ?? 'p1',
    balance: 0,
  };
  const next: Debt =
    type === 'PORTFOLIO_LINE_OF_CREDIT'
      ? { ...base, primeSpreadRate: 0.005, maxLtvRate: 0.5, maintenanceLtvRate: 0.6 }
      : type === 'HELOC'
        ? { ...base, primeSpreadRate: 0.005, maxLtvRate: 0.65, combinedMaxLtvRate: 0.8 }
        : type === 'LINE_OF_CREDIT'
          ? { ...base, primeSpreadRate: 0.01 }
          : type === 'MORTGAGE'
            ? { ...base, interestRate: 0.05, amortizationYears: 25, compounding: 'SEMI_ANNUAL' }
            : { ...base, interestRate: 0.05 };
  currentPlan.value = { ...currentPlan.value, debts: [...debts.value, next] };
  activeTab.value = 'debts';
  selectedDebtId.value = next.id;
}

function isRevolving(type: Debt['type']): boolean {
  return type === 'HELOC' || type === 'LINE_OF_CREDIT' || type === 'PORTFOLIO_LINE_OF_CREDIT';
}

function isVariableRate(debt: Debt): boolean {
  return debt.primeSpreadRate !== undefined && debt.interestRate === undefined;
}

function setRateMode(debt: Debt, mode: 'fixed' | 'prime'): void {
  if (mode === 'prime') {
    updateDebt(debt.id, { interestRate: undefined, primeSpreadRate: debt.primeSpreadRate ?? 0.005 });
  } else {
    updateDebt(debt.id, { primeSpreadRate: undefined, interestRate: debt.interestRate ?? 0.05 });
  }
}

function debtRateSummary(debt: Debt): string {
  if (debt.primeSpreadRate !== undefined && debt.interestRate === undefined) {
    const sign = debt.primeSpreadRate >= 0 ? '+' : '';
    return `Prime ${sign}${Rate.format(debt.primeSpreadRate)}`;
  }
  return Rate.format(debt.interestRate);
}

function debtOwnerSummary(debt: Debt): string {
  const primary = personName(debt.ownerId);
  return debt.coOwnerId ? `${primary} & ${personName(debt.coOwnerId)}` : primary;
}

function addDebtRenewal(debt: Debt): void {
  const next: DebtRenewal = {
    date: currentPlan.value.startDate ?? '2026-01-01',
    interestRate: debt.interestRate ?? 0.05,
  };
  updateDebt(debt.id, { renewals: [...(debt.renewals ?? []), next] });
}

function updateDebtRenewal(debt: Debt, index: number, patch: Partial<DebtRenewal>): void {
  const list = [...(debt.renewals ?? [])];
  const row = list[index];
  if (!row) return;
  list[index] = { ...row, ...patch };
  updateDebt(debt.id, { renewals: list });
}

function removeDebtRenewal(debt: Debt, index: number): void {
  const list = (debt.renewals ?? []).filter((_, i) => i !== index);
  updateDebt(debt.id, { renewals: list.length > 0 ? list : undefined });
}

function updateDebt(id: string, patch: Partial<Debt>): void {
  currentPlan.value = {
    ...currentPlan.value,
    debts: debts.value.map((d) => (d.id === id ? { ...d, ...patch } : d)),
  };
}

function duplicateDebt(): void {
  const debt = selectedDebt.value;
  if (!debt) return;
  const copy: Debt = {
    ...(JSON.parse(JSON.stringify(debt)) as Debt),
    id: `${debt.id}-copy-${Date.now()}`,
    name: `${debt.name || 'Debt'} (copy)`,
  };
  currentPlan.value = { ...currentPlan.value, debts: [...debts.value, copy] };
  selectedDebtId.value = copy.id;
}

function removeDebt(): void {
  if (!selectedDebt.value) return;
  currentPlan.value = {
    ...currentPlan.value,
    debts: debts.value.filter((d) => d.id !== selectedDebt.value!.id),
  };
  selectedDebtId.value = null;
}

function addSpousalLoan(): void {
  const idx = spousalLoans.value.length + 1;
  const next: SpousalLoan = {
    id: `spousal-loan-${idx}`,
    name: `Spousal loan ${idx}`,
    lenderId: taxpayers.value[0]?.id ?? 'p1',
    borrowerId: taxpayers.value[1]?.id ?? taxpayers.value[0]?.id ?? 'p2',
    date: currentPlan.value.startDate ?? '2026-01-01',
    amount: 0,
    interestRate: 0.03,
    toAccountId: accounts.value[0]?.id ?? '',
  };
  currentPlan.value = { ...currentPlan.value, spousalLoans: [...spousalLoans.value, next] };
  activeTab.value = 'spousal';
  selectedLoanId.value = next.id;
}

function updateLoan(id: string, patch: Partial<SpousalLoan>): void {
  currentPlan.value = {
    ...currentPlan.value,
    spousalLoans: spousalLoans.value.map((l) => (l.id === id ? { ...l, ...patch } : l)),
  };
}

function duplicateLoan(): void {
  const loan = selectedLoan.value;
  if (!loan) return;
  const copy: SpousalLoan = {
    ...(JSON.parse(JSON.stringify(loan)) as SpousalLoan),
    id: `${loan.id}-copy-${Date.now()}`,
    name: `${loan.name || 'Spousal loan'} (copy)`,
  };
  currentPlan.value = { ...currentPlan.value, spousalLoans: [...spousalLoans.value, copy] };
  selectedLoanId.value = copy.id;
}

function removeLoan(): void {
  if (!selectedLoan.value) return;
  currentPlan.value = {
    ...currentPlan.value,
    spousalLoans: spousalLoans.value.filter((l) => l.id !== selectedLoan.value!.id),
  };
  selectedLoanId.value = null;
}

function addMissedInterestYear(loan: SpousalLoan): void {
  const year = parseOptionalInt(newMissedYear[loan.id]);
  if (year === undefined || year < 1900 || year > 2200) return;
  const existing = loan.missedInterestYears ?? [];
  if (!existing.includes(year)) {
    updateLoan(loan.id, { missedInterestYears: [...existing, year].sort((a, b) => a - b) });
  }
  newMissedYear[loan.id] = '';
}

function removeMissedInterestYear(loan: SpousalLoan, year: number): void {
  const next = (loan.missedInterestYears ?? []).filter((y) => y !== year);
  updateLoan(loan.id, { missedInterestYears: next.length > 0 ? next : undefined });
}

function addLoanRepayment(loan: SpousalLoan): void {
  const next: SpousalLoanRepayment = {
    date: currentPlan.value.startDate ?? loan.date,
    amount: 0,
  };
  updateLoan(loan.id, { repayments: [...(loan.repayments ?? []), next] });
}

function updateLoanRepayment(
  loan: SpousalLoan,
  index: number,
  patch: Partial<SpousalLoanRepayment>,
): void {
  const list = [...(loan.repayments ?? [])];
  const row = list[index];
  if (!row) return;
  list[index] = { ...row, ...patch };
  updateLoan(loan.id, { repayments: list });
}

function removeLoanRepayment(loan: SpousalLoan, index: number): void {
  const list = (loan.repayments ?? []).filter((_, i) => i !== index);
  updateLoan(loan.id, { repayments: list.length > 0 ? list : undefined });
}

function onAddDebtItem(id: string): void {
  if (id === 'spousal-loan') {
    addSpousalLoan();
  } else {
    addDebt(id as DebtType);
  }
}

function personName(id: string): string {
  return taxpayers.value.find((p) => p.id === id)?.name || id;
}

const debtColumns: ReadonlyArray<DataTableColumn<Debt>> = [
  {
    key: 'name',
    label: 'Name',
    bold: true,
    value: (d) => d.name || d.id,
  },
  {
    key: 'type',
    label: 'Type',
    value: (d) => enumLabel(d.type ?? 'LOAN', DEBT_TYPE_LABELS),
  },
  {
    key: 'owner',
    label: 'Owner',
    value: (d) => debtOwnerSummary(d),
  },
  {
    key: 'balance',
    label: 'Balance',
    align: 'right',
    tabular: true,
    value: (d) => d.balance ?? 0,
    format: (v) => Money.format(typeof v === 'number' ? v : 0),
  },
  {
    key: 'rate',
    label: 'Rate',
    align: 'right',
    tabular: true,
    value: (d) => (isVariableRate(d) ? (d.primeSpreadRate ?? 0) : (d.interestRate ?? 0)),
    format: (_v, d) => debtRateSummary(d),
  },
  {
    key: 'deductible',
    label: 'Deductible',
    value: (d) => (d.interestDeductible || d.borrowedToAcquirePropertyId ? 'Yes' : 'No'),
  },
];

const spousalLoanColumns: ReadonlyArray<DataTableColumn<SpousalLoan>> = [
  {
    key: 'name',
    label: 'Name',
    bold: true,
    value: (l) => l.name || l.id,
  },
  {
    key: 'parties',
    label: 'Lender → Borrower',
    value: (l) => `${personName(l.lenderId)} → ${personName(l.borrowerId)}`,
  },
  {
    key: 'date',
    label: 'Date',
    tabular: true,
    value: (l) => l.date,
  },
  {
    key: 'amount',
    label: 'Amount',
    align: 'right',
    tabular: true,
    value: (l) => l.amount,
    format: (v) => Money.format(typeof v === 'number' ? v : 0),
  },
  {
    key: 'rate',
    label: 'Rate',
    align: 'right',
    tabular: true,
    value: (l) => l.interestRate,
    format: (v) => Rate.format(typeof v === 'number' ? v : 0),
  },
];
</script>

<template>
  <div class="debts-view">
    <PageHeader
      title="Debts & Loans"
      subtitle="Mortgages, credit lines, personal loans, and prescribed-rate spousal loans"
      guide="debts"
    >
      <template #actions>
        <AddMenuButton label="Add" :items="DEBT_ADD_ITEMS" @select="onAddDebtItem" />
      </template>
    </PageHeader>

    <div class="chips-bar">
      <span class="chip">
        <span class="chip-label">Total household debt</span>
        <span class="chip-value tabular-nums">{{ Money.format(inputSummary?.debts?.total) }}</span>
      </span>
      <span class="chip">
        <span class="chip-label">Deductible</span>
        <span class="chip-value tabular-nums">{{ Money.format(inputSummary?.debts?.deductible) }}</span>
      </span>
      <span class="chip">
        <span class="chip-label">Non-deductible</span>
        <span class="chip-value tabular-nums">{{ Money.format(inputSummary?.debts?.nonDeductible) }}</span>
      </span>
      <span class="chip">
        <span class="chip-label">Spousal loans</span>
        <span class="chip-value tabular-nums">{{ Money.format(inputSummary?.debts?.spousalLoans) }}</span>
      </span>
    </div>

    <div class="view-tabs" role="tablist">
      <button
        type="button"
        role="tab"
        class="tab-btn"
        :class="{ active: activeTab === 'debts' }"
        @click="activeTab = 'debts'"
      >
        Household Debts ({{ debts.length }})
      </button>
      <button
        type="button"
        role="tab"
        class="tab-btn"
        :class="{ active: activeTab === 'spousal' }"
        @click="activeTab = 'spousal'"
      >
        Spousal Loans ({{ spousalLoans.length }})
      </button>
    </div>

    <div v-if="activeTab === 'debts'" :class="['split-layout', { single: !selectedDebt }]">
      <div class="table-pane">
        <DataTable
          :columns="debtColumns"
          :rows="debts"
          :row-key="(d) => d.id"
          :row-class="(d) => (selectedDebt?.id === d.id ? 'selected' : undefined)"
          selectable
          searchable
          search-placeholder="Filter debts…"
          csv-name="debts"
          @row-click="(d) => (selectedDebtId = d.id)"
        >
          <template #cell-type="{ row: d }">
            <span class="type-pill">{{ enumLabel(d.type ?? 'LOAN', DEBT_TYPE_LABELS) }}</span>
          </template>
          <template #empty>
            <div class="empty-state">
              <p>No household debts added yet.</p>
              <AddMenuButton label="Add debt" :items="DEBT_ADD_ITEMS" @select="onAddDebtItem" />
            </div>
          </template>
        </DataTable>
      </div>

      <InspectorDrawer
        v-if="selectedDebt"
        :title="`${selectedDebt.name || selectedDebt.id} · Debt`"
        :subtitle="enumLabel(selectedDebt.type ?? 'LOAN', DEBT_TYPE_LABELS)"
        duplicable
        closable
        @duplicate="duplicateDebt"
        @close="selectedDebtId = null"
        @remove="removeDebt"
      >
        <label class="field">
          <span class="field-label">Name</span>
          <input
            type="text"
            class="text-input"
            :value="selectedDebt.name ?? ''"
            @input="(e) => updateDebt(selectedDebt!.id, { name: (e.target as HTMLInputElement).value })"
          />
        </label>

        <div class="grid-2">
          <label class="field">
            <span class="field-label">Type</span>
            <select
              class="text-input"
              :value="selectedDebt.type ?? 'MORTGAGE'"
              @change="(e) => updateDebt(selectedDebt!.id, { type: (e.target as HTMLSelectElement).value as Debt['type'] })"
            >
              <option value="MORTGAGE">Mortgage</option>
              <option value="HELOC">HELOC</option>
              <option value="PORTFOLIO_LINE_OF_CREDIT">Portfolio LOC (PLOC)</option>
              <option value="LINE_OF_CREDIT">Line of credit</option>
              <option value="LOAN">Term loan</option>
            </select>
          </label>

          <label class="field">
            <span class="field-label">Opening balance</span>
            <MoneyInput
              :model-value="selectedDebt.balance"
              placeholder="$0"
              @update:model-value="(v) => updateDebt(selectedDebt!.id, { balance: v ?? 0 })"
            />
          </label>
        </div>

        <div class="grid-2">
          <label class="field">
            <span class="field-label">Owner</span>
            <select
              class="text-input"
              :value="selectedDebt.ownerId"
              @change="(e) => updateDebt(selectedDebt!.id, { ownerId: (e.target as HTMLSelectElement).value })"
            >
              <option v-for="p in taxpayers" :key="p.id" :value="p.id">
                {{ p.name || p.id }}
              </option>
            </select>
          </label>

          <label class="field">
            <span class="field-label">Co-owner</span>
            <select
              class="text-input"
              :value="selectedDebt.coOwnerId ?? ''"
              @change="(e) => updateDebt(selectedDebt!.id, { coOwnerId: (e.target as HTMLSelectElement).value || undefined })"
            >
              <option value="">None</option>
              <option
                v-for="p in taxpayers.filter((t) => t.id !== selectedDebt!.ownerId)"
                :key="p.id"
                :value="p.id"
              >
                {{ p.name || p.id }}
              </option>
            </select>
          </label>
        </div>

        <div class="sub-block-sm">
          <div class="sub-header">
            <span class="field-label">Interest rate</span>
            <div class="seg-toggle" role="group" aria-label="Interest rate mode">
              <button
                type="button"
                class="seg-btn"
                :class="{ active: !isVariableRate(selectedDebt) }"
                @click="setRateMode(selectedDebt, 'fixed')"
              >
                Fixed
              </button>
              <button
                type="button"
                class="seg-btn"
                :class="{ active: isVariableRate(selectedDebt) }"
                @click="setRateMode(selectedDebt, 'prime')"
              >
                Prime +
              </button>
            </div>
          </div>
          <RateInput
            v-if="!isVariableRate(selectedDebt)"
            :model-value="selectedDebt.interestRate"
            placeholder="5.0"
            aria-label="Interest rate"
            @update:model-value="(v) => updateDebt(selectedDebt!.id, { interestRate: v ?? undefined, primeSpreadRate: undefined })"
          />
          <RateInput
            v-else
            :model-value="selectedDebt.primeSpreadRate"
            placeholder="0.5"
            aria-label="Prime spread rate"
            @update:model-value="(v) => updateDebt(selectedDebt!.id, { primeSpreadRate: v ?? undefined, interestRate: undefined })"
          />
        </div>

        <div class="grid-2">
          <label class="field">
            <span class="field-label">Payment</span>
            <MoneyInput
              :model-value="selectedDebt.payment"
              :placeholder="selectedDebt.type === 'MORTGAGE' ? 'Blended' : 'Interest-only'"
              @update:model-value="(v) => updateDebt(selectedDebt!.id, { payment: v ?? undefined })"
            />
          </label>
          <label class="field">
            <span class="field-label">Frequency</span>
            <select
              class="text-input"
              :value="selectedDebt.frequency ?? 'MONTHLY'"
              @change="(e) => updateDebt(selectedDebt!.id, { frequency: (e.target as HTMLSelectElement).value as Debt['frequency'] })"
            >
              <option v-for="opt in FREQUENCY_OPTIONS" :key="opt.value" :value="opt.value">
                {{ opt.label }}
              </option>
            </select>
          </label>
        </div>

        <template v-if="selectedDebt.type === 'PORTFOLIO_LINE_OF_CREDIT'">
          <div class="type-section">
            <span class="sub-heading-sm">Portfolio line of credit (PLOC)</span>
            <label class="field">
              <span class="field-label">Pledged account</span>
              <select
                class="text-input"
                :value="selectedDebt.securedByAccountId ?? ''"
                @change="(e) => updateDebt(selectedDebt!.id, { securedByAccountId: (e.target as HTMLSelectElement).value || undefined })"
              >
                <option value="">Select account</option>
                <option v-for="acc in pledgeableAccounts" :key="acc.id" :value="acc.id">
                  {{ acc.name || acc.id }}
                </option>
              </select>
            </label>
            <label class="field">
              <span class="field-label">Credit limit</span>
              <MoneyInput
                :model-value="selectedDebt.creditLimit"
                placeholder="No hard cap"
                @update:model-value="(v) => updateDebt(selectedDebt!.id, { creditLimit: v ?? undefined })"
              />
            </label>
            <div class="grid-2">
              <label class="field">
                <span class="field-label">Max LTV</span>
                <RateInput
                  :model-value="selectedDebt.maxLtvRate"
                  placeholder="50.0"
                  @update:model-value="(v) => updateDebt(selectedDebt!.id, { maxLtvRate: v ?? undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">Margin-call LTV</span>
                <RateInput
                  :model-value="selectedDebt.maintenanceLtvRate"
                  placeholder="Same as max"
                  @update:model-value="(v) => updateDebt(selectedDebt!.id, { maintenanceLtvRate: v ?? undefined })"
                />
              </label>
            </div>
            <label class="check-field">
              <input
                type="checkbox"
                :checked="Boolean(selectedDebt.capitalizeInterest)"
                @change="(e) => updateDebt(selectedDebt!.id, { capitalizeInterest: (e.target as HTMLInputElement).checked || undefined })"
              />
              <span>Capitalize monthly interest onto balance</span>
            </label>
          </div>
        </template>

        <template v-else-if="selectedDebt.type === 'HELOC'">
          <div class="type-section">
            <span class="sub-heading-sm">Home equity line of credit (HELOC)</span>
            <label class="field">
              <span class="field-label">Secured by property</span>
              <select
                class="text-input"
                :value="selectedDebt.securedByPropertyId ?? ''"
                @change="(e) => updateDebt(selectedDebt!.id, { securedByPropertyId: (e.target as HTMLSelectElement).value || undefined })"
              >
                <option value="">None</option>
                <option v-for="prop in properties" :key="prop.id" :value="prop.id">
                  {{ prop.name || prop.id }}
                </option>
              </select>
            </label>
            <label class="field">
              <span class="field-label">Credit limit</span>
              <MoneyInput
                :model-value="selectedDebt.creditLimit"
                placeholder="LTV-capped"
                @update:model-value="(v) => updateDebt(selectedDebt!.id, { creditLimit: v ?? undefined })"
              />
            </label>
            <div class="grid-2">
              <label class="field">
                <span class="field-label">Max LTV</span>
                <RateInput
                  :model-value="selectedDebt.maxLtvRate"
                  placeholder="65.0"
                  @update:model-value="(v) => updateDebt(selectedDebt!.id, { maxLtvRate: v ?? undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">Combined max LTV</span>
                <RateInput
                  :model-value="selectedDebt.combinedMaxLtvRate"
                  placeholder="80.0"
                  @update:model-value="(v) => updateDebt(selectedDebt!.id, { combinedMaxLtvRate: v ?? undefined })"
                />
              </label>
            </div>
            <label class="check-field">
              <input
                type="checkbox"
                :checked="Boolean(selectedDebt.capitalizeInterest)"
                @change="(e) => updateDebt(selectedDebt!.id, { capitalizeInterest: (e.target as HTMLInputElement).checked || undefined })"
              />
              <span>Capitalize monthly interest onto balance</span>
            </label>
          </div>
        </template>

        <template v-else-if="selectedDebt.type === 'LINE_OF_CREDIT'">
          <div class="type-section">
            <span class="sub-heading-sm">Line of credit</span>
            <label class="field">
              <span class="field-label">Credit limit</span>
              <MoneyInput
                :model-value="selectedDebt.creditLimit"
                placeholder="No hard cap"
                @update:model-value="(v) => updateDebt(selectedDebt!.id, { creditLimit: v ?? undefined })"
              />
            </label>
            <label class="check-field">
              <input
                type="checkbox"
                :checked="Boolean(selectedDebt.capitalizeInterest)"
                @change="(e) => updateDebt(selectedDebt!.id, { capitalizeInterest: (e.target as HTMLInputElement).checked || undefined })"
              />
              <span>Capitalize monthly interest onto balance</span>
            </label>
          </div>
        </template>

        <template v-else-if="selectedDebt.type === 'MORTGAGE' || !selectedDebt.type">
          <div class="type-section">
            <span class="sub-heading-sm">Mortgage terms</span>
            <label class="field">
              <span class="field-label">Secured by property</span>
              <select
                class="text-input"
                :value="selectedDebt.securedByPropertyId ?? ''"
                @change="(e) => updateDebt(selectedDebt!.id, { securedByPropertyId: (e.target as HTMLSelectElement).value || undefined })"
              >
                <option value="">None</option>
                <option v-for="prop in properties" :key="prop.id" :value="prop.id">
                  {{ prop.name || prop.id }}
                </option>
              </select>
            </label>
            <div class="grid-2">
              <label class="field">
                <span class="field-label">Amortization (years)</span>
                <input
                  type="number"
                  min="1"
                  max="50"
                  class="text-input tabular-nums"
                  :value="selectedDebt.amortizationYears ?? ''"
                  @input="(e) => updateDebt(selectedDebt!.id, { amortizationYears: parseOptionalInt((e.target as HTMLInputElement).value) })"
                />
              </label>
              <label class="field">
                <span class="field-label">Compounding</span>
                <select
                  class="text-input"
                  :value="selectedDebt.compounding ?? 'SEMI_ANNUAL'"
                  @change="(e) => updateDebt(selectedDebt!.id, { compounding: (e.target as HTMLSelectElement).value as Debt['compounding'] })"
                >
                  <option value="SEMI_ANNUAL">Semi-annual</option>
                  <option value="MONTHLY">Monthly</option>
                </select>
              </label>
            </div>
            <label class="field">
              <span class="field-label">Annual prepayment</span>
              <MoneyInput
                :model-value="selectedDebt.annualPrepayment"
                placeholder="$0"
                @update:model-value="(v) => updateDebt(selectedDebt!.id, { annualPrepayment: v ?? undefined })"
              />
            </label>

            <div class="sub-block-sm">
              <div class="sub-header">
                <span class="sub-heading-sm">Rate renewals ({{ selectedDebt.renewals?.length ?? 0 }})</span>
                <button
                  type="button"
                  class="btn-secondary btn-sm"
                  @click="addDebtRenewal(selectedDebt)"
                >
                  Add renewal
                </button>
              </div>
              <table v-if="(selectedDebt.renewals?.length ?? 0) > 0" class="data-table compact-table">
                <thead>
                  <tr>
                    <th>Effective date</th>
                    <th>Rate</th>
                    <th class="col-del" />
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="(ren, rIdx) in selectedDebt.renewals ?? []" :key="rIdx">
                    <td>
                      <input
                        type="date"
                        class="text-input tabular-nums"
                        :aria-label="`Renewal ${rIdx + 1} effective date`"
                        :value="ren.date"
                        @input="(e) => updateDebtRenewal(selectedDebt!, rIdx, { date: (e.target as HTMLInputElement).value })"
                      />
                    </td>
                    <td>
                      <RateInput
                        :model-value="ren.interestRate"
                        placeholder="4.5"
                        :aria-label="`Renewal ${rIdx + 1} interest rate`"
                        @update:model-value="(v) => updateDebtRenewal(selectedDebt!, rIdx, { interestRate: v ?? 0 })"
                      />
                    </td>
                    <td class="col-del">
                      <button
                        type="button"
                        class="del-btn"
                        aria-label="Remove renewal"
                        @click="removeDebtRenewal(selectedDebt!, rIdx)"
                      >
                        <span class="icon icon-xs" aria-hidden="true">delete</span>
                      </button>
                    </td>
                  </tr>
                </tbody>
              </table>
              <p v-else class="muted-note">No scheduled rate renewals.</p>
            </div>
          </div>
        </template>

        <template v-else>
          <div class="type-section">
            <span class="sub-heading-sm">Loan terms</span>
            <div class="grid-2">
              <label class="field">
                <span class="field-label">Secured by property</span>
                <select
                  class="text-input"
                  :value="selectedDebt.securedByPropertyId ?? ''"
                  @change="(e) => updateDebt(selectedDebt!.id, { securedByPropertyId: (e.target as HTMLSelectElement).value || undefined })"
                >
                  <option value="">None</option>
                  <option v-for="prop in properties" :key="prop.id" :value="prop.id">
                    {{ prop.name || prop.id }}
                  </option>
                </select>
              </label>
              <label class="field">
                <span class="field-label">Annual prepayment</span>
                <MoneyInput
                  :model-value="selectedDebt.annualPrepayment"
                  placeholder="$0"
                  @update:model-value="(v) => updateDebt(selectedDebt!.id, { annualPrepayment: v ?? undefined })"
                />
              </label>
            </div>
          </div>
        </template>

        <div class="type-section">
          <span class="sub-heading-sm">Interest deductibility</span>
          <label class="field">
            <span class="field-label">Borrowed to acquire property</span>
            <select
              class="text-input"
              :value="selectedDebt.borrowedToAcquirePropertyId ?? ''"
              @change="(e) => {
                const val = (e.target as HTMLSelectElement).value || undefined;
                updateDebt(selectedDebt!.id, {
                  borrowedToAcquirePropertyId: val,
                  interestDeductible: val ? undefined : selectedDebt!.interestDeductible,
                });
              }"
            >
              <option value="">None (use manual toggle below)</option>
              <option v-for="prop in properties" :key="prop.id" :value="prop.id">
                {{ prop.name || prop.id }}
              </option>
            </select>
          </label>
          <label v-if="!selectedDebt.borrowedToAcquirePropertyId" class="check-field">
            <input
              type="checkbox"
              :checked="Boolean(selectedDebt.interestDeductible)"
              @change="(e) => updateDebt(selectedDebt!.id, { interestDeductible: (e.target as HTMLInputElement).checked || undefined })"
            />
            <span>Interest tax-deductible</span>
            <FormLineBadge label="ITA s. 20(1)(c)" />
          </label>
        </div>

        <AdvancedToggle label="More options" summary="Advance date, payment funding account">
          <div class="adv-stack">
            <div class="field">
              <span class="field-label">Advance date</span>
              <PlanDateInput
                :model-value="selectedDebt.advanced"
                empty-label="Owing at plan start"
                aria-label="Advance date"
                @update:model-value="(v) => updateDebt(selectedDebt!.id, { advanced: v ?? undefined })"
              />
            </div>
            <label class="field">
              <span class="field-label">Payments funded from account</span>
              <select
                class="text-input"
                :value="selectedDebt.fromAccountId ?? ''"
                @change="(e) => updateDebt(selectedDebt!.id, { fromAccountId: (e.target as HTMLSelectElement).value || undefined })"
              >
                <option value="">Default cash flow</option>
                <option v-for="acc in accounts" :key="acc.id" :value="acc.id">
                  {{ acc.name || acc.id }}
                </option>
              </select>
            </label>
            <p v-if="isRevolving(selectedDebt.type)" class="muted-note">
              Revolving facility balances adjust with draws, capitalized interest, and repayments.
            </p>
          </div>
        </AdvancedToggle>
      </InspectorDrawer>
    </div>

    <div v-else :class="['split-layout', { single: !selectedLoan }]">
      <div class="table-pane">
        <DataTable
          :columns="spousalLoanColumns"
          :rows="spousalLoans"
          :row-key="(loan) => loan.id"
          :row-class="(loan) => (selectedLoan?.id === loan.id ? 'selected' : undefined)"
          selectable
          searchable
          search-placeholder="Filter spousal loans…"
          csv-name="spousal-loans"
          @row-click="(loan) => (selectedLoanId = loan.id)"
        >
          <template #empty>
            <div class="empty-state">
              <p>No spousal loans added yet.</p>
              <button type="button" class="btn-primary" @click="addSpousalLoan">
                <span class="icon icon-sm" aria-hidden="true">add</span>
                <span>Add spousal loan</span>
              </button>
            </div>
          </template>
        </DataTable>
      </div>

      <InspectorDrawer
        v-if="selectedLoan"
        :title="`${selectedLoan.name || selectedLoan.id} · Spousal loan`"
        duplicable
        closable
        @duplicate="duplicateLoan"
        @close="selectedLoanId = null"
        @remove="removeLoan"
      >
        <label class="field">
          <span class="field-label">Name</span>
          <input
            type="text"
            class="text-input"
            :value="selectedLoan.name ?? ''"
            @input="(e) => updateLoan(selectedLoan!.id, { name: (e.target as HTMLInputElement).value })"
          />
        </label>
        <div class="grid-2">
          <label class="field">
            <span class="field-label">Lender</span>
            <select
              class="text-input"
              :value="selectedLoan.lenderId"
              @change="(e) => updateLoan(selectedLoan!.id, { lenderId: (e.target as HTMLSelectElement).value })"
            >
              <option value="" disabled>Select person</option>
              <option v-for="p in taxpayers" :key="p.id" :value="p.id">
                {{ p.name || p.id }}
              </option>
            </select>
          </label>
          <label class="field">
            <span class="field-label">Borrower</span>
            <select
              class="text-input"
              :value="selectedLoan.borrowerId"
              @change="(e) => updateLoan(selectedLoan!.id, { borrowerId: (e.target as HTMLSelectElement).value })"
            >
              <option value="" disabled>Select person</option>
              <option v-for="p in taxpayers" :key="p.id" :value="p.id">
                {{ p.name || p.id }}
              </option>
            </select>
          </label>
        </div>
        <label class="field">
          <span class="field-label">Deposit proceeds to account</span>
          <select
            class="text-input"
            :value="selectedLoan.toAccountId"
            @change="(e) => updateLoan(selectedLoan!.id, { toAccountId: (e.target as HTMLSelectElement).value })"
          >
            <option value="" disabled>Select account</option>
            <option v-for="acc in accounts" :key="acc.id" :value="acc.id">
              {{ acc.name || acc.id }}
            </option>
          </select>
        </label>
        <div class="grid-2">
          <label class="field">
            <span class="field-label">Amount</span>
            <MoneyInput
              :model-value="selectedLoan.amount"
              placeholder="$0"
              @update:model-value="(v) => updateLoan(selectedLoan!.id, { amount: v ?? 0 })"
            />
          </label>
          <label class="field">
            <span class="field-label">Prescribed rate</span>
            <RateInput
              :model-value="selectedLoan.interestRate"
              placeholder="3.0"
              @update:model-value="(v) => updateLoan(selectedLoan!.id, { interestRate: v ?? 0 })"
            />
          </label>
        </div>
        <label class="field">
          <span class="field-label">Loan date</span>
          <input
            type="date"
            class="text-input tabular-nums"
            :value="selectedLoan.date"
            @input="(e) => updateLoan(selectedLoan!.id, { date: (e.target as HTMLInputElement).value })"
          />
        </label>

        <AdvancedToggle
          label="Advanced"
          summary="Funding accounts, attribution rules, missed years, repayments"
        >
          <div class="adv-stack">
            <div class="grid-2">
              <label class="field">
                <span class="field-label">Principal from account</span>
                <select
                  class="text-input"
                  :value="selectedLoan.fromAccountId ?? ''"
                  @change="(e) => updateLoan(selectedLoan!.id, { fromAccountId: (e.target as HTMLSelectElement).value || undefined })"
                >
                  <option value="">Default</option>
                  <option v-for="acc in accounts" :key="acc.id" :value="acc.id">
                    {{ acc.name || acc.id }}
                  </option>
                </select>
              </label>
              <label class="field">
                <span class="field-label">Interest from account</span>
                <select
                  class="text-input"
                  :value="selectedLoan.interestFromAccountId ?? ''"
                  @change="(e) => updateLoan(selectedLoan!.id, { interestFromAccountId: (e.target as HTMLSelectElement).value || undefined })"
                >
                  <option value="">Default</option>
                  <option v-for="acc in accounts" :key="acc.id" :value="acc.id">
                    {{ acc.name || acc.id }}
                  </option>
                </select>
              </label>
            </div>

            <label class="field">
              <span class="field-label">Lender receives interest in account</span>
              <select
                class="text-input"
                :value="selectedLoan.lenderToAccountId ?? ''"
                @change="(e) => updateLoan(selectedLoan!.id, { lenderToAccountId: (e.target as HTMLSelectElement).value || undefined })"
              >
                <option value="">Default</option>
                <option v-for="acc in accounts" :key="acc.id" :value="acc.id">
                  {{ acc.name || acc.id }}
                </option>
              </select>
            </label>

            <label class="check-field">
              <input
                type="checkbox"
                :checked="selectedLoan.interestPaid !== false"
                @change="(e) => updateLoan(selectedLoan!.id, { interestPaid: (e.target as HTMLInputElement).checked })"
              />
              <span>Interest paid within 30 days each year</span>
              <FormLineBadge label="ITA s. 74.5(2)(b)" />
            </label>

            <label class="check-field">
              <input
                type="checkbox"
                :checked="Boolean(selectedLoan.interestAtArmsLength)"
                @change="(e) => updateLoan(selectedLoan!.id, { interestAtArmsLength: (e.target as HTMLInputElement).checked })"
              />
              <span>Arm's-length commercial rate</span>
              <FormLineBadge label="ITA s. 74.5(2)(a)(ii)" />
            </label>

            <div class="sub-block-sm">
              <div class="sub-header">
                <span class="sub-heading-sm">
                  <span>Missed interest years</span>
                  <FormLineBadge label="ITA s. 74.5(2)(c)" />
                </span>
                <div class="inline-add">
                  <input
                    v-model="newMissedYear[selectedLoan.id]"
                    type="number"
                    min="1900"
                    max="2200"
                    class="text-input year-input tabular-nums"
                    placeholder="Year"
                    aria-label="Missed interest year"
                  />
                  <button
                    type="button"
                    class="btn-secondary btn-sm"
                    @click="addMissedInterestYear(selectedLoan)"
                  >
                    Add
                  </button>
                </div>
              </div>
              <div v-if="(selectedLoan.missedInterestYears?.length ?? 0) > 0" class="chip-list">
                <span
                  v-for="year in selectedLoan.missedInterestYears"
                  :key="year"
                  class="removable-chip tabular-nums"
                >
                  <span>{{ year }}</span>
                  <button
                    type="button"
                    class="chip-remove"
                    :aria-label="`Remove missed year ${year}`"
                    @click="removeMissedInterestYear(selectedLoan!, year)"
                  >
                    <span class="icon icon-xs" aria-hidden="true">close</span>
                  </button>
                </span>
              </div>
              <p v-else class="muted-note">No missed interest years recorded.</p>
            </div>

            <div class="sub-block-sm">
              <div class="sub-header">
                <span class="sub-heading-sm">Principal repayments</span>
                <button
                  type="button"
                  class="btn-secondary btn-sm"
                  @click="addLoanRepayment(selectedLoan)"
                >
                  Add repayment
                </button>
              </div>
              <table v-if="(selectedLoan.repayments?.length ?? 0) > 0" class="data-table compact-table">
                <thead>
                  <tr>
                    <th>Date</th>
                    <th>Amount</th>
                    <th>From account</th>
                    <th class="col-del" />
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="(rep, rIdx) in selectedLoan.repayments ?? []" :key="rIdx">
                    <td>
                      <input
                        type="date"
                        class="text-input tabular-nums"
                        :aria-label="`Repayment ${rIdx + 1} date`"
                        :value="rep.date"
                        @input="(e) => updateLoanRepayment(selectedLoan!, rIdx, { date: (e.target as HTMLInputElement).value })"
                      />
                    </td>
                    <td>
                      <MoneyInput
                        :model-value="rep.amount"
                        placeholder="$0"
                        :aria-label="`Repayment ${rIdx + 1} amount`"
                        @update:model-value="(v) => updateLoanRepayment(selectedLoan!, rIdx, { amount: v ?? 0 })"
                      />
                    </td>
                    <td>
                      <select
                        class="text-input"
                        :aria-label="`Repayment ${rIdx + 1} from account`"
                        :value="rep.fromAccountId ?? ''"
                        @change="(e) => updateLoanRepayment(selectedLoan!, rIdx, { fromAccountId: (e.target as HTMLSelectElement).value || undefined })"
                      >
                        <option value="">Default</option>
                        <option v-for="acc in accounts" :key="acc.id" :value="acc.id">
                          {{ acc.name || acc.id }}
                        </option>
                      </select>
                    </td>
                    <td class="col-del">
                      <button
                        type="button"
                        class="del-btn"
                        aria-label="Remove repayment"
                        @click="removeLoanRepayment(selectedLoan!, rIdx)"
                      >
                        <span class="icon icon-xs" aria-hidden="true">delete</span>
                      </button>
                    </td>
                  </tr>
                </tbody>
              </table>
              <p v-else class="muted-note">No scheduled repayments entered.</p>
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

.chip-label {
  color: var(--color-on-surface-variant);
}

.chip-value {
  font-weight: 600;
  color: var(--color-on-surface);
}

.view-tabs {
  display: flex;
  gap: 4px;
  border-bottom: 1px solid var(--color-border);
  margin-bottom: var(--space-md);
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
  grid-template-columns: minmax(0, 65%) minmax(300px, 35%);
  gap: var(--space-md);
  align-items: start;
}

.split-layout.single {
  grid-template-columns: minmax(0, 1fr);
}

.table-pane {
  min-width: 0;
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

.data-table tbody tr.selected {
  background: var(--color-primary-container);
}

.data-table tbody tr.selected td:first-child {
  box-shadow: inset 3px 0 0 var(--color-primary);
}

.name-cell {
  font-weight: 500;
}

.type-pill {
  display: inline-flex;
  padding: 2px 8px;
  border-radius: var(--radius-full);
  background: var(--color-surface-subtle);
  border: 1px solid var(--color-border);
  font-size: 11px;
  font-weight: 500;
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

.field {
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.field-label {
  font-size: 12px;
  font-weight: 500;
}

.check-field {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  cursor: pointer;
}

.btn-sm {
  height: 30px;
  padding: 0 10px;
  font-size: 12px;
}

.adv-stack {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.sub-block-sm {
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

.sub-heading-sm {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--color-on-surface-variant);
}

.inline-add {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.year-input {
  width: 84px;
  height: 30px;
}

.chip-list {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.removable-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  border-radius: var(--radius-full);
  background: var(--color-surface-subtle);
  border: 1px solid var(--color-border);
  font-size: 12px;
}

.chip-remove {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 0;
  border: none;
  background: transparent;
  color: var(--color-muted);
  cursor: pointer;
}

.chip-remove:hover {
  color: var(--color-error);
}

.compact-table th,
.compact-table td {
  padding: 6px 4px;
}

.col-del {
  width: 32px;
}

.del-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--color-muted);
  cursor: pointer;
}

.del-btn:hover {
  background: var(--color-error-container);
  color: var(--color-error);
}

.muted-note {
  margin: 0;
  font-size: 12px;
  color: var(--color-muted);
}

.type-section {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding-top: 10px;
  border-top: 1px solid var(--color-border);
}

.seg-toggle {
  display: inline-flex;
  padding: 2px;
  border-radius: 6px;
  background: var(--color-surface-subtle);
  border: 1px solid var(--color-border);
}

.seg-btn {
  padding: 3px 9px;
  border: none;
  border-radius: 4px;
  background: transparent;
  color: var(--color-on-surface-variant);
  font-size: 11px;
  font-weight: 500;
  cursor: pointer;
}

.seg-btn.active {
  background: var(--color-surface-card);
  color: var(--color-primary);
  box-shadow: 0 1px 2px rgb(15 23 42 / 0.08);
}
</style>
