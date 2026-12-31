<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import PageHeader from '@/components/ui/PageHeader.vue';
import AddMenuButton, { type AddMenuItem } from '@/components/ui/AddMenuButton.vue';
import DataTable, { type DataTableColumn } from '@/components/ui/DataTable.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import PlanDateInput from '@/components/ui/PlanDateInput.vue';
import PlanDatePill from '@/components/ui/PlanDatePill.vue';
import InspectorDrawer from '@/components/ui/InspectorDrawer.vue';
import AdvancedToggle from '@/components/ui/AdvancedToggle.vue';
import FormLineBadge from '@/components/ui/FormLineBadge.vue';
import { Money } from '@/lib/format';
import { COMMON_FREQUENCIES, fixedAmount, formatPlanAmount, frequencyLabel } from '@/lib/planAmount';
import { formatPlanDate } from '@/lib/planDate';
import { currentPlan, inputSummary, planVersion } from '@/stores/planStore';
import type { components } from '@/api/schema';

type Income = components['schemas']['Income'];
type Taxpayer = components['schemas']['Taxpayer'];
type SalaryIncome = components['schemas']['SalaryIncome'];
type DividendIncome = components['schemas']['DividendIncome'];

const INCOME_ADD_ITEMS: readonly AddMenuItem[] = [
  { id: 'SALARY', label: 'Salary', description: 'Employment or corporate salary' },
  { id: 'DIVIDEND', label: 'Dividend', description: 'Corporate dividend (eligible, non-eligible, or CDA)' },
  { id: 'US_SOCIAL_SECURITY', label: 'US Social Security', description: 'US Social Security benefit' },
  { id: 'OTHER', label: 'Other', description: 'Pension, rental, or other income' },
];

const selectedId = ref<string | null>(null);

const incomes = computed<Income[]>(() => currentPlan.value.incomes ?? []);
const taxpayers = computed<Taxpayer[]>(() =>
  (currentPlan.value.people ?? []).filter((p): p is Taxpayer => p._type === 'TAXPAYER'),
);
const accounts = computed(() => currentPlan.value.accounts ?? []);
const corporations = computed(() => currentPlan.value.corporations ?? []);

const selectedIncome = computed<Income | null>(() => {
  if (!selectedId.value) return null;
  return incomes.value.find((i) => i.id === selectedId.value) ?? null;
});

watch(planVersion, () => {
  selectedId.value = null;
});

function personName(id: string | undefined): string {
  if (!id) return 'Unassigned';
  return taxpayers.value.find((p) => p.id === id)?.name || id;
}

const incomeColumns: ReadonlyArray<DataTableColumn<Income>> = [
  {
    key: 'name',
    label: 'Name',
    bold: true,
    value: (inc) => inc.name || inc.id,
  },
  {
    key: 'person',
    label: 'Person',
    value: (inc) => personName(inc.personId),
  },
  {
    key: 'type',
    label: 'Type',
    value: (inc) => typeLabel(inc._type),
  },
  {
    key: 'amount',
    label: 'Amount / Target',
    align: 'right',
    tabular: true,
    value: (inc) => (inc.amount._type === 'FIXED' ? inc.amount.value : formatPlanAmount(inc.amount)),
    format: (_val, inc) => formatPlanAmount(inc.amount),
  },
  {
    key: 'frequency',
    label: 'Frequency',
    value: (inc) => frequencyLabel(inc.frequency),
  },
  {
    key: 'timing',
    label: 'Timing',
    cellClass: 'timing-cell',
    value: (inc) =>
      `${formatPlanDate(inc.starts, currentPlan.value, 'Start')} – ${formatPlanDate(inc.ends, currentPlan.value, 'For life')}`,
  },
  {
    key: 'toAccount',
    label: 'Paid into',
    value: (inc) => accountName(inc.toAccountId),
  },
];

function typeLabel(type: Income['_type']): string {
  switch (type) {
    case 'SALARY':
      return 'Salary';
    case 'DIVIDEND':
      return 'Dividend';
    case 'US_SOCIAL_SECURITY':
      return 'US Social Security';
    case 'OTHER':
      return 'Other';
  }
}

function accountName(id: string | undefined): string {
  if (!id) return 'Cash-flow account';
  return accounts.value.find((a) => a.id === id)?.name || id;
}

function addIncomeOfType(id: string): void {
  const idx = incomes.value.length + 1;
  const personId = taxpayers.value[0]?.id ?? 'p1';
  const base = {
    id: `income-${idx}`,
    personId,
    amount: fixedAmount(0),
  };
  let next: Income;
  switch (id) {
    case 'SALARY':
      next = { _type: 'SALARY', name: `Salary ${idx}`, frequency: 'BIWEEKLY', ...base };
      break;
    case 'DIVIDEND':
      next = {
        _type: 'DIVIDEND',
        name: `Dividend ${idx}`,
        dividendType: 'NON_ELIGIBLE',
        frequency: 'YEARLY',
        ...base,
      };
      break;
    case 'US_SOCIAL_SECURITY':
      next = { _type: 'US_SOCIAL_SECURITY', name: `US Social Security ${idx}`, frequency: 'MONTHLY', ...base };
      break;
    case 'OTHER':
      next = { _type: 'OTHER', name: `Other income ${idx}`, frequency: 'MONTHLY', ...base };
      break;
    default:
      return;
  }
  currentPlan.value = { ...currentPlan.value, incomes: [...incomes.value, next] };
  selectedId.value = next.id;
}

function updateIncome(id: string, next: Income): void {
  currentPlan.value = {
    ...currentPlan.value,
    incomes: incomes.value.map((i) => (i.id === id ? next : i)),
  };
}

function changeIncomeType(inc: Income, newType: Income['_type']): void {
  if (inc._type === newType) return;
  const base = {
    id: inc.id,
    name: inc.name,
    personId: inc.personId,
    amount: inc.amount._type === 'FIXED' ? inc.amount : fixedAmount(0),
    frequency: inc.frequency,
    starts: inc.starts,
    ends: inc.ends,
    toAccountId: inc.toAccountId,
    notes: inc.notes,
  };
  let converted: Income;
  switch (newType) {
    case 'SALARY':
      converted = { _type: 'SALARY', ...base };
      break;
    case 'DIVIDEND':
      converted = { _type: 'DIVIDEND', dividendType: 'NON_ELIGIBLE', ...base };
      break;
    case 'US_SOCIAL_SECURITY':
      converted = { _type: 'US_SOCIAL_SECURITY', ...base };
      break;
    case 'OTHER':
      converted = { _type: 'OTHER', ...base };
      break;
  }
  updateIncome(inc.id, converted);
}

function duplicateSelected(): void {
  const inc = selectedIncome.value;
  if (!inc) return;
  const copy: Income = {
    ...structuredClone(inc),
    id: `${inc.id}-copy-${Date.now()}`,
    name: `${inc.name || 'Income'} (copy)`,
  };
  currentPlan.value = { ...currentPlan.value, incomes: [...incomes.value, copy] };
  selectedId.value = copy.id;
}

function removeSelected(): void {
  const inc = selectedIncome.value;
  if (!inc) return;
  currentPlan.value = {
    ...currentPlan.value,
    incomes: incomes.value.filter((i) => i.id !== inc.id),
  };
  selectedId.value = null;
}

function setSalaryAmountKind(inc: SalaryIncome, kind: string): void {
  if (kind === 'FIXED') {
    updateIncome(inc.id, { ...inc, amount: fixedAmount(0) });
  } else if (kind === 'YMPE' || kind === 'YAMPE' || kind === 'MOST_RRSP_ROOM') {
    updateIncome(inc.id, { ...inc, amount: { _type: kind } });
  }
}
</script>

<template>
  <div class="income-view">
    <PageHeader
      title="Income"
      subtitle="Salaries, corporate dividends, foreign pensions, and other income streams"
      guide="income"
    >
      <template #actions>
        <AddMenuButton label="Add income" :items="INCOME_ADD_ITEMS" @select="addIncomeOfType" />
      </template>
    </PageHeader>

    <div class="chips-bar">
      <span class="chip">
        <span class="chip-label">Total annual income</span>
        <span class="chip-value tabular-nums">
          {{ Money.format(inputSummary?.incomes?.annualTotal) }}
        </span>
      </span>
      <span
        v-for="p in taxpayers"
        :key="`chip-${p.id}`"
        class="chip"
      >
        <span class="chip-label">{{ p.name || p.id }}</span>
        <span class="chip-value tabular-nums">
          {{ Money.format(inputSummary?.incomes?.annualByPerson?.[p.id] ?? 0) }}
        </span>
      </span>
    </div>

    <div class="split-layout" :class="{ 'has-inspector': Boolean(selectedIncome) }">
      <div class="table-pane">
        <DataTable
          :columns="incomeColumns"
          :rows="incomes"
          :row-key="(inc) => inc.id"
          :row-class="(inc) => (selectedIncome?.id === inc.id ? 'selected' : undefined)"
          selectable
          searchable
          search-placeholder="Filter incomes…"
          csv-name="incomes"
          @row-click="(inc) => (selectedId = inc.id)"
        >
          <template #cell-type="{ row: inc }">
            <span class="type-pill">{{ typeLabel(inc._type) }}</span>
          </template>
          <template #cell-timing="{ row: inc }">
            <PlanDatePill :value="inc.starts" empty-label="Start" />
            <span class="timing-sep">–</span>
            <PlanDatePill :value="inc.ends" empty-label="For life" />
          </template>
          <template #empty>
            <div class="empty-state">
              <p>No income streams added yet.</p>
              <AddMenuButton label="Add income" :items="INCOME_ADD_ITEMS" @select="addIncomeOfType" />
            </div>
          </template>
        </DataTable>
      </div>

      <InspectorDrawer
        v-if="selectedIncome"
        :title="`${selectedIncome.name || selectedIncome.id} · Income`"
        :subtitle="typeLabel(selectedIncome._type)"
        duplicable
        closable
        @duplicate="duplicateSelected"
        @remove="removeSelected"
        @close="selectedId = null"
      >
        <label class="field">
          <span class="field-label">Name</span>
          <input
            type="text"
            class="text-input"
            :value="selectedIncome.name ?? ''"
            @input="(e) => updateIncome(selectedIncome!.id, { ...selectedIncome!, name: (e.target as HTMLInputElement).value })"
          />
        </label>

        <div class="grid-2">
          <label class="field">
            <span class="field-label">Person</span>
            <select
              class="text-input"
              :value="selectedIncome.personId"
              @change="(e) => updateIncome(selectedIncome!.id, { ...selectedIncome!, personId: (e.target as HTMLSelectElement).value })"
            >
              <option v-for="p in taxpayers" :key="p.id" :value="p.id">
                {{ p.name || p.id }}
              </option>
            </select>
          </label>

          <label class="field">
            <span class="field-label">Type</span>
            <select
              class="text-input"
              :value="selectedIncome._type"
              @change="(e) => changeIncomeType(selectedIncome!, (e.target as HTMLSelectElement).value as Income['_type'])"
            >
              <option value="SALARY">Salary</option>
              <option value="DIVIDEND">Dividend</option>
              <option value="US_SOCIAL_SECURITY">US Social Security</option>
              <option value="OTHER">Other</option>
            </select>
          </label>
        </div>

        <label v-if="selectedIncome._type === 'SALARY'" class="field">
          <span class="field-label">
            <span>Salary rule</span>
            <FormLineBadge label="T4 box 14" />
          </span>
          <select
            class="text-input"
            :value="selectedIncome.amount._type"
            @change="(e) => setSalaryAmountKind(selectedIncome as SalaryIncome, (e.target as HTMLSelectElement).value)"
          >
            <option value="FIXED">Fixed amount</option>
            <option value="YMPE">Target: YMPE</option>
            <option value="YAMPE">Target: YAMPE</option>
            <option value="MOST_RRSP_ROOM">Target: Most RRSP room</option>
          </select>
        </label>

        <label v-if="selectedIncome._type === 'DIVIDEND'" class="field">
          <span class="field-label">Dividend type</span>
          <select
            class="text-input"
            :value="(selectedIncome as DividendIncome).dividendType ?? 'NON_ELIGIBLE'"
            @change="(e) => updateIncome(selectedIncome!.id, { ...(selectedIncome as DividendIncome), dividendType: (e.target as HTMLSelectElement).value as DividendIncome['dividendType'] })"
          >
            <option value="NON_ELIGIBLE">Non-eligible</option>
            <option value="ELIGIBLE">Eligible</option>
            <option value="CAPITAL">Capital (CDA)</option>
          </select>
        </label>

        <div class="grid-2">
          <label v-if="selectedIncome.amount._type === 'FIXED'" class="field">
            <span class="field-label">Amount</span>
            <MoneyInput
              :model-value="selectedIncome.amount.value"
              placeholder="$0"
              @update:model-value="(v) => updateIncome(selectedIncome!.id, { ...selectedIncome!, amount: { ...selectedIncome!.amount, _type: 'FIXED', value: v ?? 0 } })"
            />
          </label>

          <label class="field">
            <span class="field-label">Frequency</span>
            <select
              class="text-input"
              :value="selectedIncome.frequency ?? 'YEARLY'"
              @change="(e) => updateIncome(selectedIncome!.id, { ...selectedIncome!, frequency: (e.target as HTMLSelectElement).value as Income['frequency'] })"
            >
              <option v-for="freq in COMMON_FREQUENCIES" :key="freq" :value="freq">
                {{ frequencyLabel(freq) }}
              </option>
            </select>
          </label>
        </div>

        <label
          v-if="selectedIncome._type === 'SALARY' || selectedIncome._type === 'DIVIDEND'"
          class="field"
        >
          <span class="field-label">Paid by corporation</span>
          <select
            class="text-input"
            :value="(selectedIncome as SalaryIncome | DividendIncome).payerId ?? ''"
            @change="(e) => updateIncome(selectedIncome!.id, { ...(selectedIncome as SalaryIncome), payerId: (e.target as HTMLSelectElement).value || undefined })"
          >
            <option value="">Outside employer / payer</option>
            <option v-for="c in corporations" :key="c.id" :value="c.id">
              {{ c.name || c.id }}
            </option>
          </select>
        </label>

        <label class="field">
          <span class="field-label">Paid into</span>
          <select
            class="text-input"
            :value="selectedIncome.toAccountId ?? ''"
            @change="(e) => updateIncome(selectedIncome!.id, { ...selectedIncome!, toAccountId: (e.target as HTMLSelectElement).value || undefined })"
          >
            <option value="">Default: cash-flow account</option>
            <option v-for="acc in accounts" :key="acc.id" :value="acc.id">
              {{ acc.name || acc.id }}
            </option>
          </select>
        </label>

        <div class="field">
          <span class="field-label">Starts</span>
          <PlanDateInput
            compact
            empty-label="Start of plan"
            :model-value="selectedIncome.starts"
            @update:model-value="(v) => updateIncome(selectedIncome!.id, { ...selectedIncome!, starts: v ?? undefined })"
          />
        </div>

        <div class="field">
          <span class="field-label">Ends</span>
          <PlanDateInput
            compact
            empty-label="For life"
            :model-value="selectedIncome.ends"
            @update:model-value="(v) => updateIncome(selectedIncome!.id, { ...selectedIncome!, ends: v ?? undefined })"
          />
        </div>

        <label class="field">
          <span class="field-label">Notes</span>
          <textarea
            rows="2"
            class="textarea-input"
            :value="selectedIncome.notes ?? ''"
            @input="(e) => updateIncome(selectedIncome!.id, { ...selectedIncome!, notes: (e.target as HTMLTextAreaElement).value || undefined })"
          />
        </label>

        <AdvancedToggle
          v-if="selectedIncome._type === 'SALARY'"
          label="Advanced"
          summary="EI exempt, pension adjustment, payer name"
        >
          <div class="adv-stack">
            <label class="check-field">
              <input
                type="checkbox"
                :checked="Boolean((selectedIncome as SalaryIncome).eiExempt)"
                @change="(e) => updateIncome(selectedIncome!.id, { ...(selectedIncome as SalaryIncome), eiExempt: (e.target as HTMLInputElement).checked })"
              />
              <span>EI exempt (owner-manager &gt;40% voting shares)</span>
            </label>
            <label class="field">
              <span class="field-label">Pension adjustment</span>
              <MoneyInput
                :model-value="(selectedIncome as SalaryIncome).pensionAdjustment"
                placeholder="$0"
                @update:model-value="(v) => updateIncome(selectedIncome!.id, { ...(selectedIncome as SalaryIncome), pensionAdjustment: v ?? undefined })"
              />
            </label>
          </div>
        </AdvancedToggle>
      </InspectorDrawer>
    </div>
  </div>
</template>

<style scoped>
.chips-bar {
  display: flex;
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

.split-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: var(--space-md);
  align-items: start;
}

.split-layout.has-inspector {
  grid-template-columns: minmax(0, 65%) minmax(300px, 35%);
}

.table-pane {
  min-width: 0;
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

</style>
