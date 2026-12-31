<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import AddMenuButton, { type AddMenuItem } from '@/components/ui/AddMenuButton.vue';
import DataTable, { type DataTableColumn } from '@/components/ui/DataTable.vue';
import InspectorDrawer from '@/components/ui/InspectorDrawer.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import PlanDateInput from '@/components/ui/PlanDateInput.vue';
import PlanDatePill from '@/components/ui/PlanDatePill.vue';
import { enumLabel } from '@/lib/format';
import { COMMON_FREQUENCIES, FREQUENCY_LABELS, fixedAmount, formatPlanAmount, frequencyLabel } from '@/lib/planAmount';
import { formatPlanDate } from '@/lib/planDate';
import { currentPlan } from '@/stores/planStore';
import type { components } from '@/api/schema';

type ClassDividend = components['schemas']['Corporation.ClassDividend'];
type ShareClass = components['schemas']['Corporation.ShareClass'];
type DividendAmountKind =
  | 'FIXED'
  | 'CAPITAL_DIVIDEND_ACCOUNT'
  | 'GENERAL_RATE_INCOME_POOL'
  | 'ERDTOH'
  | 'NERDTOH';

const DIVIDEND_ADD_ITEMS: readonly AddMenuItem[] = [{ id: 'DIVIDEND', label: 'Dividend' }];

const props = defineProps<{
  modelValue: ClassDividend[] | undefined;
  shareClasses: ShareClass[] | undefined;
  entityKey?: string;
}>();

const emit = defineEmits<{
  'update:modelValue': [value: ClassDividend[]];
}>();

const DIVIDEND_TYPE_LABELS: Record<NonNullable<ClassDividend['type']>, string> = {
  NON_ELIGIBLE: 'Non-eligible',
  ELIGIBLE: 'Eligible',
  CAPITAL: 'Capital (CDA)',
};

const AMOUNT_RULE_LABELS: Record<DividendAmountKind, string> = {
  FIXED: 'Fixed',
  CAPITAL_DIVIDEND_ACCOUNT: 'CDA balance',
  GENERAL_RATE_INCOME_POOL: 'GRIP balance',
  ERDTOH: 'ERDTOH',
  NERDTOH: 'NERDTOH',
};

const dividends = computed<ClassDividend[]>(() => props.modelValue ?? []);
const classes = computed<ShareClass[]>(() => props.shareClasses ?? []);
const selectedId = ref<string | null>(null);

watch(
  () => props.entityKey,
  () => {
    selectedId.value = null;
  },
);

watch(
  () => dividends.value.map((d) => d.id),
  (ids) => {
    if (selectedId.value !== null && !ids.includes(selectedId.value)) {
      selectedId.value = null;
    }
  },
);

const selectedDividend = computed<ClassDividend | null>(() => {
  if (!selectedId.value) return null;
  return dividends.value.find((d) => d.id === selectedId.value) ?? null;
});

function shareClassName(id: string): string {
  return classes.value.find((sc) => sc.id === id)?.name || id || '—';
}

function dividendTypeLabel(type: ClassDividend['type']): string {
  return DIVIDEND_TYPE_LABELS[type ?? 'NON_ELIGIBLE'] ?? 'Non-eligible';
}

function amountSummary(div: ClassDividend): string {
  if (div.amount._type === 'FIXED') {
    return formatPlanAmount(div.amount);
  }
  return AMOUNT_RULE_LABELS[div.amount._type as DividendAmountKind] ?? enumLabel(div.amount._type);
}

function timingText(div: ClassDividend): string {
  if (div.frequency === 'SINGLE') {
    return formatPlanDate(div.starts, currentPlan.value, 'Date');
  }
  return `${formatPlanDate(div.starts, currentPlan.value, 'Start')} – ${formatPlanDate(div.ends, currentPlan.value, 'Ongoing')}`;
}

const columns: ReadonlyArray<DataTableColumn<ClassDividend>> = [
  {
    key: 'name',
    label: 'Name',
    bold: true,
    value: (d) => d.name || d.id,
  },
  {
    key: 'shareClass',
    label: 'Class',
    value: (d) => shareClassName(d.shareClassId),
  },
  {
    key: 'type',
    label: 'Type',
    value: (d) => dividendTypeLabel(d.type),
  },
  {
    key: 'amount',
    label: 'Amount',
    align: 'right',
    tabular: true,
    value: (d) => (d.amount._type === 'FIXED' ? d.amount.value : amountSummary(d)),
    format: (_v, d) => amountSummary(d),
  },
  {
    key: 'frequency',
    label: 'Frequency',
    value: (d) => frequencyLabel(d.frequency ?? 'YEARLY'),
  },
  {
    key: 'timing',
    label: 'Timing',
    cellClass: 'timing-cell',
    value: (d) => timingText(d),
  },
];

function nextDividendId(): string {
  const used = new Set(dividends.value.map((d) => d.id));
  let n = dividends.value.length + 1;
  while (used.has(`div-${n}`)) n++;
  return `div-${n}`;
}

function addDividend(): void {
  if (classes.value.length === 0) return;
  const id = nextDividendId();
  const next: ClassDividend = {
    id,
    name: `Dividend ${dividends.value.length + 1}`,
    shareClassId: classes.value[0]?.id ?? '',
    type: 'NON_ELIGIBLE',
    frequency: 'YEARLY',
    amount: fixedAmount(0),
  };
  emit('update:modelValue', [...dividends.value, next]);
  selectedId.value = next.id;
}

function updateDividend(id: string, patch: Partial<ClassDividend>): void {
  emit(
    'update:modelValue',
    dividends.value.map((d) => (d.id === id ? { ...d, ...patch } : d)),
  );
}

function setAmountKind(div: ClassDividend, kind: DividendAmountKind): void {
  if (kind === 'FIXED') {
    updateDividend(div.id, { amount: fixedAmount(0) });
  } else {
    updateDividend(div.id, { amount: { _type: kind } });
  }
}

function setFrequency(div: ClassDividend, frequency: NonNullable<ClassDividend['frequency']>): void {
  if (frequency === 'SINGLE') {
    updateDividend(div.id, { frequency, ends: undefined });
  } else {
    updateDividend(div.id, { frequency });
  }
}

function duplicateSelected(): void {
  const div = selectedDividend.value;
  if (!div) return;
  const copy: ClassDividend = {
    ...(JSON.parse(JSON.stringify(div)) as ClassDividend),
    id: nextDividendId(),
    name: `${div.name || 'Dividend'} (copy)`,
  };
  emit('update:modelValue', [...dividends.value, copy]);
  selectedId.value = copy.id;
}

function removeSelected(): void {
  const div = selectedDividend.value;
  if (!div) return;
  emit(
    'update:modelValue',
    dividends.value.filter((d) => d.id !== div.id),
  );
  selectedId.value = null;
}
</script>

<template>
  <div class="dividends-section">
    <div class="dividends-header">
      <div>
        <h3>Declared dividends</h3>
        <p class="dividends-sub">Click a row to edit share class, dividend type, amount rule, and schedule</p>
      </div>
      <AddMenuButton
        variant="secondary"
        size="sm"
        label="Add dividend"
        :items="DIVIDEND_ADD_ITEMS"
        :disabled="classes.length === 0"
        @select="addDividend"
      />
    </div>

    <DataTable
      :columns="columns"
      :rows="dividends"
      :row-key="(d) => d.id"
      :row-class="(d) => (selectedId === d.id ? 'selected' : undefined)"
      selectable
      searchable
      search-placeholder="Filter dividends…"
      csv-name="corporate-dividends"
      @row-click="(d) => (selectedId = d.id)"
    >
      <template #cell-type="{ row }">
        <span class="type-pill">{{ dividendTypeLabel(row.type) }}</span>
      </template>
      <template #cell-timing="{ row }">
        <template v-if="row.frequency === 'SINGLE'">
          <PlanDatePill :value="row.starts" empty-label="Date" />
        </template>
        <template v-else>
          <PlanDatePill :value="row.starts" empty-label="Start" />
          <span class="timing-sep">–</span>
          <PlanDatePill :value="row.ends" empty-label="Ongoing" />
        </template>
      </template>
      <template #empty>
        <p class="empty-note">No declared dividends added yet.</p>
      </template>
    </DataTable>

    <InspectorDrawer
      v-if="selectedDividend"
      class="dividend-inspector"
      :title="selectedDividend.name || selectedDividend.id"
      :subtitle="`${shareClassName(selectedDividend.shareClassId)} · ${dividendTypeLabel(selectedDividend.type)}`"
      duplicable
      closable
      @duplicate="duplicateSelected"
      @remove="removeSelected"
      @close="selectedId = null"
    >
      <div class="inspector-grid">
        <label class="field">
          <span class="field-label">Name</span>
          <input
            type="text"
            class="text-input"
            :value="selectedDividend.name ?? ''"
            placeholder="Dividend name"
            @input="(e) => updateDividend(selectedDividend!.id, { name: (e.target as HTMLInputElement).value })"
          />
        </label>

        <label class="field">
          <span class="field-label">Share class</span>
          <select
            class="text-input"
            :value="selectedDividend.shareClassId"
            @change="(e) => updateDividend(selectedDividend!.id, { shareClassId: (e.target as HTMLSelectElement).value })"
          >
            <option v-for="sc in classes" :key="sc.id" :value="sc.id">
              {{ sc.name || sc.id }}
            </option>
          </select>
        </label>

        <label class="field">
          <span class="field-label">Dividend type</span>
          <select
            class="text-input"
            :value="selectedDividend.type ?? 'NON_ELIGIBLE'"
            @change="(e) => updateDividend(selectedDividend!.id, { type: (e.target as HTMLSelectElement).value as ClassDividend['type'] })"
          >
            <option value="NON_ELIGIBLE">Non-eligible</option>
            <option value="ELIGIBLE">Eligible</option>
            <option value="CAPITAL">Capital (CDA)</option>
          </select>
        </label>

        <label class="field">
          <span class="field-label">Amount rule</span>
          <select
            class="text-input"
            :value="selectedDividend.amount._type"
            @change="(e) => setAmountKind(selectedDividend!, (e.target as HTMLSelectElement).value as DividendAmountKind)"
          >
            <option value="FIXED">Fixed</option>
            <option value="CAPITAL_DIVIDEND_ACCOUNT">CDA balance</option>
            <option value="GENERAL_RATE_INCOME_POOL">GRIP balance</option>
            <option value="ERDTOH">ERDTOH</option>
            <option value="NERDTOH">NERDTOH</option>
          </select>
        </label>

        <label v-if="selectedDividend.amount._type === 'FIXED'" class="field">
          <span class="field-label">Amount</span>
          <MoneyInput
            :model-value="selectedDividend.amount.value"
            placeholder="$0"
            @update:model-value="(v) => updateDividend(selectedDividend!.id, { amount: { ...fixedAmount(v ?? 0), ...(selectedDividend!.amount._type === 'FIXED' && selectedDividend!.amount.growth !== undefined ? { growth: selectedDividend!.amount.growth } : {}) } })"
          />
        </label>

        <label class="field">
          <span class="field-label">Frequency</span>
          <select
            class="text-input"
            :value="selectedDividend.frequency ?? 'YEARLY'"
            @change="(e) => setFrequency(selectedDividend!, (e.target as HTMLSelectElement).value as NonNullable<ClassDividend['frequency']>)"
          >
            <option v-for="f in COMMON_FREQUENCIES" :key="f" :value="f">
              {{ FREQUENCY_LABELS[f] }}
            </option>
          </select>
        </label>

        <div class="field">
          <span class="field-label">{{ selectedDividend.frequency === 'SINGLE' ? 'Payment date' : 'Starts' }}</span>
          <PlanDateInput
            compact
            empty-label="Start"
            :aria-label="selectedDividend.frequency === 'SINGLE' ? 'Payment date' : 'Starts'"
            :model-value="selectedDividend.starts"
            @update:model-value="(v) => updateDividend(selectedDividend!.id, { starts: v ?? undefined })"
          />
        </div>

        <div v-if="selectedDividend.frequency !== 'SINGLE'" class="field">
          <span class="field-label">Ends</span>
          <PlanDateInput
            compact
            empty-label="Ongoing"
            aria-label="Ends"
            :model-value="selectedDividend.ends"
            @update:model-value="(v) => updateDividend(selectedDividend!.id, { ends: v ?? undefined })"
          />
        </div>
      </div>
    </InspectorDrawer>
  </div>
</template>

<style scoped>
.dividends-section {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.dividends-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.dividends-header h3 {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.dividends-sub {
  margin: 2px 0 0;
  font-size: 12px;
  color: var(--color-on-surface-variant);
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

.timing-sep {
  margin: 0 4px;
  color: var(--color-muted);
}

.empty-note {
  margin: 0;
  padding: 16px;
  font-size: 13px;
  color: var(--color-muted);
}

.dividend-inspector {
  margin-top: 2px;
}

.inspector-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: 12px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.field-label {
  font-size: 12px;
  font-weight: 500;
  color: var(--color-on-surface);
}

.text-input {
  height: 34px;
}
</style>
