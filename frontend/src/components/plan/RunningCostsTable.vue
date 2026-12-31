<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import AddMenuButton, { type AddMenuItem } from '@/components/ui/AddMenuButton.vue';
import DataTable, { type DataTableColumn } from '@/components/ui/DataTable.vue';
import InspectorDrawer from '@/components/ui/InspectorDrawer.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import PlanDateInput from '@/components/ui/PlanDateInput.vue';
import PlanDatePill from '@/components/ui/PlanDatePill.vue';
import { enumLabel } from '@/lib/format';
import { fixedAmount, formatPlanAmount, frequencyLabel } from '@/lib/planAmount';
import { formatPlanDate } from '@/lib/planDate';
import { currentPlan } from '@/stores/planStore';
import type { components } from '@/api/schema';

type RunningCost = components['schemas']['RunningCost'];

const COST_ADD_ITEMS: readonly AddMenuItem[] = [{ id: 'COST', label: 'Running cost' }];

const props = withDefaults(
  defineProps<{
    modelValue: RunningCost[] | undefined;
    entityKey?: string;
    showDeductibleFrom?: boolean;
  }>(),
  {
    entityKey: '',
    showDeductibleFrom: false,
  },
);

const emit = defineEmits<{
  'update:modelValue': [value: RunningCost[]];
}>();

const EXPENSE_CATEGORIES: ReadonlyArray<{ value: NonNullable<RunningCost['category']>; label: string }> = [
  { value: 'GENERAL', label: 'General (100%)' },
  { value: 'MEALS_AND_ENTERTAINMENT', label: 'Meals & entertainment (50%)' },
  { value: 'PRIVATE_HEALTH_SERVICES_PLAN', label: 'PHSP' },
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

const DATED_FREQUENCIES: ReadonlyArray<NonNullable<RunningCost['frequency']>> = [
  'MONTHLY',
  'QUARTERLY',
  'SEMI_ANNUALLY',
  'YEARLY',
  'SINGLE',
  'BIWEEKLY',
  'SEMI_MONTHLY',
  'WEEKLY',
  'QUADRI_WEEKLY',
];

const selectedIndex = ref<number | null>(null);

watch(
  () => props.entityKey,
  () => {
    selectedIndex.value = null;
  },
);

watch(
  () => props.modelValue?.length ?? 0,
  (len) => {
    if (selectedIndex.value !== null && selectedIndex.value >= len) {
      selectedIndex.value = len > 0 ? len - 1 : null;
    }
  },
);

interface RunningCostRow {
  index: number;
  cost: RunningCost;
}

const rows = computed<RunningCostRow[]>(() =>
  (props.modelValue ?? []).map((cost, index) => ({ index, cost })),
);

const selectedCost = computed<RunningCost | null>(() => {
  if (selectedIndex.value === null) return null;
  return props.modelValue?.[selectedIndex.value] ?? null;
});

function categoryLabel(category: RunningCost['category'] | undefined): string {
  const value = category ?? 'GENERAL';
  return EXPENSE_CATEGORIES.find((c) => c.value === value)?.label ?? enumLabel(value);
}

function costFrequencyLabel(freq: RunningCost['frequency'] | undefined): string {
  if (!freq) return 'Annual (accrued)';
  return frequencyLabel(freq);
}

function frequencyOptionsFor(current: RunningCost['frequency'] | undefined): string[] {
  const options: string[] = [...DATED_FREQUENCIES];
  if (current && !options.includes(current)) {
    options.push(current);
  }
  return options;
}

function timingCsv(cost: RunningCost): string {
  if (cost.frequency === 'SINGLE') {
    return formatPlanDate(cost.starts, currentPlan.value, 'Date required');
  }
  return `${formatPlanDate(cost.starts, currentPlan.value, 'Start')} – ${formatPlanDate(cost.ends, currentPlan.value, 'Ongoing')}`;
}

const columns = computed<ReadonlyArray<DataTableColumn<RunningCostRow>>>(() => [
  {
    key: 'name',
    label: 'Name',
    sticky: true,
    bold: true,
    cellClass: 'name-cell',
    value: (r) => r.cost.name || 'Untitled cost',
  },
  {
    key: 'category',
    label: 'Category',
    value: (r) => categoryLabel(r.cost.category),
  },
  {
    key: 'amount',
    label: 'Amount',
    align: 'right',
    tabular: true,
    value: (r) => (r.cost.amount._type === 'FIXED' ? (r.cost.amount.value ?? 0) : 0),
    format: (_v, r) => formatPlanAmount(r.cost.amount),
    csvValue: (r) => formatPlanAmount(r.cost.amount),
  },
  {
    key: 'frequency',
    label: 'Frequency',
    value: (r) => costFrequencyLabel(r.cost.frequency),
  },
  {
    key: 'timing',
    label: 'Timing',
    cellClass: 'timing-cell',
    value: (r) => timingCsv(r.cost),
  },
]);

function addCost(): void {
  const list = props.modelValue ?? [];
  const next: RunningCost = {
    name: `Expense ${list.length + 1}`,
    category: 'GENERAL',
    amount: fixedAmount(0),
  };
  emit('update:modelValue', [...list, next]);
  selectedIndex.value = list.length;
}

function updateCost(index: number, patch: Partial<RunningCost>): void {
  const list = [...(props.modelValue ?? [])];
  const current = list[index];
  if (!current) return;
  list[index] = { ...current, ...patch };
  emit('update:modelValue', list);
}

function updateAmount(index: number, value: number | null): void {
  const current = props.modelValue?.[index];
  if (!current) return;
  const nextAmount =
    current.amount._type === 'FIXED'
      ? { ...current.amount, value: value ?? 0 }
      : fixedAmount(value ?? 0);
  updateCost(index, { amount: nextAmount });
}

function updateFrequency(index: number, raw: string): void {
  const frequency = (raw || undefined) as RunningCost['frequency'];
  const patch: Partial<RunningCost> = { frequency };
  if (frequency === 'SINGLE') {
    patch.ends = undefined;
  }
  updateCost(index, patch);
}

function duplicateSelected(): void {
  if (selectedIndex.value === null) return;
  const list = props.modelValue ?? [];
  const current = list[selectedIndex.value];
  if (!current) return;
  const copy: RunningCost = {
    ...current,
    amount: { ...current.amount },
    starts: current.starts ? { ...current.starts } : undefined,
    ends: current.ends ? { ...current.ends } : undefined,
    name: current.name ? `${current.name} (copy)` : 'Cost (copy)',
  };
  const next = [...list];
  const insertAt = selectedIndex.value + 1;
  next.splice(insertAt, 0, copy);
  emit('update:modelValue', next);
  selectedIndex.value = insertAt;
}

function removeSelected(): void {
  if (selectedIndex.value === null) return;
  const idx = selectedIndex.value;
  const list = (props.modelValue ?? []).filter((_, i) => i !== idx);
  emit('update:modelValue', list);
  if (list.length === 0) {
    selectedIndex.value = null;
  } else if (idx >= list.length) {
    selectedIndex.value = list.length - 1;
  }
}

function amountLabel(cost: RunningCost): string {
  if (!cost.frequency) return 'Annual amount';
  if (cost.frequency === 'SINGLE') return 'Payment amount';
  return 'Amount per payment';
}
</script>

<template>
  <div class="costs-section">
    <div class="costs-header">
      <div>
        <h3>Running costs</h3>
        <p class="costs-sub">Click a row to edit schedule, frequency, and tax category</p>
      </div>
      <AddMenuButton
        variant="secondary"
        size="sm"
        label="Add cost"
        :items="COST_ADD_ITEMS"
        @select="addCost"
      />
    </div>

    <DataTable
      :columns="columns"
      :rows="rows"
      :row-key="(r) => String(r.index)"
      :row-class="(r) => (r.index === selectedIndex ? 'selected' : undefined)"
      selectable
      searchable
      search-placeholder="Filter running costs…"
      csv-name="running-costs"
      @row-click="(r) => (selectedIndex = r.index)"
    >
      <template #cell-timing="{ row }">
        <template v-if="row.cost.frequency === 'SINGLE'">
          <PlanDatePill
            :value="row.cost.starts"
            :empty-label="row.cost.starts ? 'Date' : 'Date required'"
          />
        </template>
        <template v-else>
          <PlanDatePill :value="row.cost.starts" empty-label="Start" />
          <span class="timing-sep">–</span>
          <PlanDatePill :value="row.cost.ends" empty-label="Ongoing" />
        </template>
      </template>
      <template #empty>
        <p class="empty-note">No running costs added yet.</p>
      </template>
    </DataTable>

    <InspectorDrawer
      v-if="selectedCost && selectedIndex !== null"
      class="cost-inspector"
      :title="selectedCost.name || 'Untitled cost'"
      :subtitle="costFrequencyLabel(selectedCost.frequency)"
      duplicable
      closable
      @duplicate="duplicateSelected"
      @remove="removeSelected"
      @close="selectedIndex = null"
    >
      <div class="grid-2">
        <label class="field">
          <span class="field-label">Name</span>
          <input
            type="text"
            class="text-input"
            :value="selectedCost.name ?? ''"
            placeholder="Accounting, software…"
            @input="(e) => updateCost(selectedIndex!, { name: (e.target as HTMLInputElement).value })"
          />
        </label>

        <label class="field">
          <span class="field-label">Category</span>
          <select
            class="text-input"
            :value="selectedCost.category ?? 'GENERAL'"
            @change="
              (e) =>
                updateCost(selectedIndex!, {
                  category: (e.target as HTMLSelectElement).value as RunningCost['category'],
                })
            "
          >
            <option v-for="c in EXPENSE_CATEGORIES" :key="c.value" :value="c.value">
              {{ c.label }}
            </option>
          </select>
        </label>
      </div>

      <div class="grid-2">
        <label class="field">
          <span class="field-label">{{ amountLabel(selectedCost) }}</span>
          <MoneyInput
            :model-value="selectedCost.amount._type === 'FIXED' ? selectedCost.amount.value : null"
            placeholder="$0"
            @update:model-value="(v) => updateAmount(selectedIndex!, v)"
          />
          <span v-if="!selectedCost.frequency" class="field-hint">
            Accrued daily over the year and booked at month end.
          </span>
        </label>

        <label class="field">
          <span class="field-label">Frequency</span>
          <select
            class="text-input"
            :value="selectedCost.frequency ?? ''"
            @change="(e) => updateFrequency(selectedIndex!, (e.target as HTMLSelectElement).value)"
          >
            <option value="">Annual (accrued)</option>
            <option v-for="f in frequencyOptionsFor(selectedCost.frequency)" :key="f" :value="f">
              {{ frequencyLabel(f) }}
            </option>
          </select>
        </label>
      </div>

      <div class="grid-2">
        <div class="field">
          <span class="field-label">
            {{ selectedCost.frequency === 'SINGLE' ? 'Payment date' : 'Starts' }}
          </span>
          <PlanDateInput
            compact
            :empty-label="selectedCost.frequency === 'SINGLE' ? 'Select date' : 'Plan start'"
            :aria-label="selectedCost.frequency === 'SINGLE' ? 'Payment date' : 'Starts'"
            :model-value="selectedCost.starts"
            @update:model-value="(v) => updateCost(selectedIndex!, { starts: v ?? undefined })"
          />
          <span v-if="selectedCost.frequency === 'SINGLE' && !selectedCost.starts" class="field-hint required-hint">
            A payment date is required for one-time costs.
          </span>
        </div>

        <div v-if="selectedCost.frequency !== 'SINGLE'" class="field">
          <span class="field-label">Ends</span>
          <PlanDateInput
            compact
            empty-label="Ongoing"
            aria-label="Ends"
            :model-value="selectedCost.ends"
            @update:model-value="(v) => updateCost(selectedIndex!, { ends: v ?? undefined })"
          />
        </div>
      </div>

      <label v-if="showDeductibleFrom" class="field">
        <span class="field-label">Deductible from</span>
        <select
          class="text-input"
          :value="selectedCost.deductibleFrom ?? ''"
          @change="
            (e) =>
              updateCost(selectedIndex!, {
                deductibleFrom: ((e.target as HTMLSelectElement).value || undefined) as RunningCost['deductibleFrom'],
              })
          "
        >
          <option value="">Auto (business while active, else investment)</option>
          <option value="BUSINESS_INCOME">Business income</option>
          <option value="INVESTMENT_INCOME">Investment income</option>
        </select>
      </label>
    </InspectorDrawer>
  </div>
</template>

<style scoped>
.costs-section {
  margin-top: 20px;
  padding-top: 16px;
  border-top: 1px solid var(--color-border);
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.costs-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.costs-header h3 {
  font-size: 14px;
  font-weight: 600;
  margin: 0;
}

.costs-sub {
  margin: 2px 0 0;
  font-size: 12px;
  color: var(--color-on-surface-variant);
}

.timing-sep {
  margin: 0 4px;
  color: var(--color-muted);
}

.cost-inspector {
  margin-top: 4px;
}

.grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.field-label {
  font-size: 12px;
  font-weight: 500;
  color: var(--color-on-surface-variant);
}

.field-hint {
  font-size: 11px;
  color: var(--color-muted);
}

.required-hint {
  color: var(--color-error);
}

.empty-note {
  margin: 0;
  font-size: 13px;
  color: var(--color-muted);
}
</style>
