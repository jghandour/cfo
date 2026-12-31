<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import PageHeader from '@/components/ui/PageHeader.vue';
import AddMenuButton, { type AddMenuItem } from '@/components/ui/AddMenuButton.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import PlanDateInput from '@/components/ui/PlanDateInput.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import RateInput from '@/components/ui/RateInput.vue';
import AdvancedToggle from '@/components/ui/AdvancedToggle.vue';
import { ApiError, postJson } from '@/api/client';
import { enumLabel, Money, Rate } from '@/lib/format';
import { formatPlanAmount } from '@/lib/planAmount';
import { selectPlanView } from '@/stores/navigation';
import { currentPlan, planVersion, projectionResult } from '@/stores/planStore';
import { dollarBasis } from '@/stores/theme';
import type { components } from '@/api/schema';

type Taxpayer = components['schemas']['Taxpayer'];
type Account = components['schemas']['Account'];
type Corporation = components['schemas']['Corporation'];
type Debt = components['schemas']['Debt'];
type Drawdown = components['schemas']['Drawdown'];
type FundingEntry = components['schemas']['FundingEntry'];
type FundingDividends = components['schemas']['FundingEntry.Dividends'];
type CorporateOrder = components['schemas']['CorporateOrder'];
type IncomeTarget = components['schemas']['IncomeTarget'];
type ConversionRule = components['schemas']['ConversionRule'];
type RrifConversionRule = components['schemas']['RrifConversionRule'];
type LifConversionRule = components['schemas']['LifConversionRule'];
type RrspDeduction = components['schemas']['RrspDeduction'];
type GisCeiling = components['schemas']['GisCeiling'];
type PensionSplitting = components['schemas']['PensionSplitting'];
type RealPropertyPolicy = components['schemas']['RealPropertyPolicy'];
type PlanAmount = components['schemas']['PlanAmount'];
type PlanDate = components['schemas']['PlanDate'];
type BandChoices = components['schemas']['ProjectionEngine.BandChoices'];
type FillTarget = components['schemas']['PersonalTaxCalculator.MarginalRates.FillTarget'];

const DIVIDEND_POOLS: ReadonlyArray<{ value: FundingDividends['pool']; label: string }> = [
  { value: 'CAPITAL_DIVIDEND_ACCOUNT', label: 'Capital dividend account (CDA)' },
  { value: 'GENERAL_RATE_INCOME_POOL', label: 'General rate income pool (GRIP)' },
  { value: 'ERDTOH', label: 'Eligible RDTOH' },
  { value: 'NERDTOH', label: 'Non-eligible RDTOH' },
  { value: 'NON_ELIGIBLE', label: 'Non-eligible dividends' },
];

const NON_DRAWABLE_TYPES = new Set<Account['_type']>(['SHAREHOLDER_LOAN', 'DUE_FROM_SHAREHOLDER']);
const REVOLVING_DEBT_TYPES = new Set<NonNullable<Debt['type']>>([
  'LINE_OF_CREDIT',
  'PORTFOLIO_LINE_OF_CREDIT',
  'HELOC',
]);

const taxpayers = computed<Taxpayer[]>(() =>
  (currentPlan.value.people ?? []).filter((p): p is Taxpayer => p._type === 'TAXPAYER'),
);
const drawableAccounts = computed<Account[]>(() =>
  (currentPlan.value.accounts ?? []).filter((a) => !NON_DRAWABLE_TYPES.has(a._type)),
);
const rrifEligibleAccounts = computed<Account[]>(() =>
  drawableAccounts.value.filter(
    (a) => a._type === 'RRSP' || a._type === 'SPOUSAL_RRSP' || a._type === 'GROUP_RRSP',
  ),
);
const lifEligibleAccounts = computed<Account[]>(() =>
  drawableAccounts.value.filter((a) => a._type === 'LIRA' || a._type === 'LIF'),
);
const corporations = computed<Corporation[]>(() => currentPlan.value.corporations ?? []);
const revolvingDebts = computed<Debt[]>(() =>
  (currentPlan.value.debts ?? []).filter((d) => d.type !== undefined && REVOLVING_DEBT_TYPES.has(d.type)),
);

const drawdown = computed<Drawdown>(() => currentPlan.value.drawdown ?? {});
const sources = computed<FundingEntry[]>(() => drawdown.value.sources ?? []);
const incomeTargets = computed<IncomeTarget[]>(() => drawdown.value.incomeTargets ?? []);
const corporateOrders = computed<CorporateOrder[]>(() => drawdown.value.corporations ?? []);
const conversions = computed<ConversionRule[]>(() => drawdown.value.conversions ?? []);
const rrspDeductions = computed<RrspDeduction[]>(() => drawdown.value.rrspDeductions ?? []);
const gisCeiling = computed<GisCeiling>(() => drawdown.value.gisCeiling ?? {});
const pensionSplitting = computed<PensionSplitting>(
  () => currentPlan.value.pensionIncomeSplitting ?? { _type: 'LEAST_TAX' },
);
const realPropertyPolicy = computed<RealPropertyPolicy>(
  () => currentPlan.value.realPropertyPolicy ?? {},
);

const totals = computed(() => projectionResult.value?.summary?.totals?.[dollarBasis.value] ?? null);
const firstShortfallYear = computed(() => projectionResult.value?.summary?.totals?.firstShortfallYear ?? null);
const lastYear = computed(() => projectionResult.value?.summary?.lastYear ?? null);

const loadingBands = ref(false);
const bandTiming = ref<'START' | 'RETIREMENT'>('START');
const bandError = ref<string | null>(null);
const loadedBands = ref<Record<string, FillTarget[]>>({});

watch(planVersion, () => {
  loadedBands.value = {};
  bandError.value = null;
});
const bandTargetsList = computed<Array<{ key: string; personId: string; personLabel: string; target: FillTarget }>>(() => {
  const rows: Array<{ key: string; personId: string; personLabel: string; target: FillTarget }> = [];
  for (const [personId, targets] of Object.entries(loadedBands.value)) {
    const label = personLabel(personId);
    targets.forEach((target, idx) => {
      rows.push({ key: `${personId}-${idx}`, personId, personLabel: label, target });
    });
  }
  return rows;
});

function personLabel(id: string | undefined): string {
  if (!id) return 'Household';
  const person = taxpayers.value.find((p) => p.id === id);
  return person?.name || id;
}

function accountLabel(acc: Account): string {
  return acc.name || acc.id;
}

function corpLabel(corp: Corporation): string {
  return corp.name || corp.id;
}

function debtLabel(debt: Debt): string {
  return debt.name || debt.id;
}

function bandTargetLabel(target: FillTarget): string {
  const base =
    target.type === 'OAS_RECOVERY_THRESHOLD' ? 'OAS recovery threshold' : 'Tax bracket top';
  const inc = target.income !== undefined ? ` — ${Money.format(target.income)}` : '';
  const rate = target.rate !== undefined ? ` (${Rate.format(target.rate)})` : '';
  return `${base}${inc}${rate}`;
}

function bandTargetsForPerson(personId: string | undefined): FillTarget[] {
  if (personId && loadedBands.value[personId]) {
    return loadedBands.value[personId] ?? [];
  }
  const firstPerson = taxpayers.value[0]?.id;
  return firstPerson ? (loadedBands.value[firstPerson] ?? []) : [];
}

function fixedValueOf(amount: PlanAmount | undefined): number | null {
  return amount?._type === 'FIXED' ? amount.value : null;
}

function updateTaxpayer(id: string, patch: Partial<Taxpayer>): void {
  const nextPeople = (currentPlan.value.people ?? []).map((p) =>
    p._type === 'TAXPAYER' && p.id === id ? { ...p, ...patch } : p,
  );
  currentPlan.value = { ...currentPlan.value, people: nextPeople };
}

function updateDrawdown(patch: Partial<Drawdown>): void {
  currentPlan.value = {
    ...currentPlan.value,
    drawdown: { ...drawdown.value, ...patch },
  };
}

function updatePensionSplittingType(nextType: PensionSplitting['_type']): void {
  if (nextType === 'SHARE_OF_THE_MAXIMUM') {
    const pensionerId =
      pensionSplitting.value._type === 'SHARE_OF_THE_MAXIMUM'
        ? pensionSplitting.value.pensionerId
        : (taxpayers.value[0]?.id ?? '');
    const share =
      pensionSplitting.value._type === 'SHARE_OF_THE_MAXIMUM' ? pensionSplitting.value.share : 0.5;
    currentPlan.value = {
      ...currentPlan.value,
      pensionIncomeSplitting: { _type: 'SHARE_OF_THE_MAXIMUM', pensionerId, share },
    };
  } else {
    currentPlan.value = {
      ...currentPlan.value,
      pensionIncomeSplitting: { _type: nextType },
    };
  }
}

function updatePensionSplittingPatch(patch: Partial<{ pensionerId: string; share: number }>): void {
  if (pensionSplitting.value._type !== 'SHARE_OF_THE_MAXIMUM') return;
  currentPlan.value = {
    ...currentPlan.value,
    pensionIncomeSplitting: {
      _type: 'SHARE_OF_THE_MAXIMUM',
      pensionerId: patch.pensionerId ?? pensionSplitting.value.pensionerId,
      share: patch.share ?? pensionSplitting.value.share,
    },
  };
}

function updateRealPropertyPolicy(patch: Partial<RealPropertyPolicy>): void {
  currentPlan.value = {
    ...currentPlan.value,
    realPropertyPolicy: { ...realPropertyPolicy.value, ...patch },
  };
}

function updatePipeline(patch: { distributedOnWindingUp?: boolean; outlaysAndExpenses?: number | null }): void {
  const existing = currentPlan.value.pipeline;
  const distributedOnWindingUp = patch.distributedOnWindingUp ?? existing?.distributedOnWindingUp ?? false;
  const outlaysAndExpenses =
    patch.outlaysAndExpenses === null
      ? undefined
      : (patch.outlaysAndExpenses ?? existing?.outlaysAndExpenses);
  currentPlan.value = {
    ...currentPlan.value,
    pipeline: { ...existing, distributedOnWindingUp, outlaysAndExpenses },
  };
}

// --- Drawdown order ---

const drawdownAddItems = computed<AddMenuItem[]>(() => [
  {
    id: 'ACCOUNT',
    label: 'Account',
    description: 'Draw from a personal account',
    icon: 'account_balance',
    disabled: drawableAccounts.value.length === 0,
  },
  {
    id: 'DIVIDENDS',
    label: 'Corporate dividends',
    description: 'Draw from a corporate dividend pool',
    icon: 'business_center',
    disabled: corporations.value.length === 0,
  },
  {
    id: 'DEBT',
    label: 'Credit line',
    description: 'Borrow from a revolving credit line',
    icon: 'credit_card',
    disabled: revolvingDebts.value.length === 0,
  },
]);

const conversionAddItems = computed<AddMenuItem[]>(() => [
  {
    id: 'RRIF',
    label: 'RRIF conversion',
    description: 'Convert RRSP / spousal RRSP to RRIF',
    disabled: rrifEligibleAccounts.value.length === 0,
  },
  {
    id: 'LIF',
    label: 'LIF conversion',
    description: 'Convert LIRA to LIF',
    disabled: lifEligibleAccounts.value.length === 0,
  },
]);

function addSource(kind: FundingEntry['_type']): void {
  let entry: FundingEntry | null = null;
  if (kind === 'ACCOUNT') {
    const firstAcc = drawableAccounts.value[0];
    if (!firstAcc) return;
    entry = { _type: 'ACCOUNT', accountId: firstAcc.id };
  } else if (kind === 'DIVIDENDS') {
    const firstCorp = corporations.value[0];
    if (!firstCorp) return;
    entry = { _type: 'DIVIDENDS', corporationId: firstCorp.id, pool: 'CAPITAL_DIVIDEND_ACCOUNT' };
  } else {
    const firstDebt = revolvingDebts.value[0];
    if (!firstDebt) return;
    entry = { _type: 'DEBT', debtId: firstDebt.id };
  }
  updateDrawdown({ sources: [...sources.value, entry] });
}

function updateSource(index: number, next: FundingEntry): void {
  const list = sources.value.map((s, i) => (i === index ? next : s));
  updateDrawdown({ sources: list });
}

function moveSource(index: number, delta: -1 | 1): void {
  const target = index + delta;
  if (target < 0 || target >= sources.value.length) return;
  const list = [...sources.value];
  const item = list[index];
  const swap = list[target];
  if (!item || !swap) return;
  list[index] = swap;
  list[target] = item;
  updateDrawdown({ sources: list });
}

function removeSource(index: number): void {
  updateDrawdown({ sources: sources.value.filter((_, i) => i !== index) });
}

function sourceTypeLabel(entry: FundingEntry): string {
  switch (entry._type) {
    case 'ACCOUNT':
      return 'Account';
    case 'DIVIDENDS':
      return 'Corporate dividends';
    case 'DEBT':
      return 'Credit line';
  }
}

// --- Band choices & income targets ---

async function loadBandChoices(): Promise<void> {
  if (loadingBands.value || taxpayers.value.length === 0) return;
  loadingBands.value = true;
  bandError.value = null;
  try {
    const bands = taxpayers.value.map((p) => ({
      personId: p.id,
      ...(bandTiming.value === 'RETIREMENT'
        ? { starts: { _type: 'RETIREMENT' as const, personId: p.id } }
        : {}),
    }));
    type PlanBandChoicesRequest = Omit<components['schemas']['ProjectionEngine.BandChoicesRequest'], 'plan'> & {
      plan: Partial<components['schemas']['ProjectionRequest']>;
    };
    const res = await postJson<PlanBandChoicesRequest, BandChoices>('/api/v1/projections/band-choices', {
      plan: currentPlan.value,
      bands,
    });
    const next: Record<string, FillTarget[]> = {};
    (res.bands ?? []).forEach((choice, idx) => {
      const person = taxpayers.value[idx];
      if (person) {
        next[person.id] = choice.fillTargets ?? [];
      }
    });
    loadedBands.value = next;
  } catch (err) {
    bandError.value = err instanceof ApiError ? err.message : 'Unable to load tax band choices.';
  } finally {
    loadingBands.value = false;
  }
}

function addIncomeTarget(): void {
  const existingIds = new Set(incomeTargets.value.map((t) => t.id));
  let seq = incomeTargets.value.length + 1;
  while (existingIds.has(`target-${seq}`)) seq += 1;
  const next: IncomeTarget = {
    id: `target-${seq}`,
    personId: taxpayers.value[0]?.id,
  };
  updateDrawdown({ incomeTargets: [...incomeTargets.value, next] });
}

function updateIncomeTarget(index: number, patch: Partial<IncomeTarget>): void {
  const list = incomeTargets.value.map((t, i) => (i === index ? { ...t, ...patch } : t));
  updateDrawdown({ incomeTargets: list });
}

function removeIncomeTarget(index: number): void {
  updateDrawdown({ incomeTargets: incomeTargets.value.filter((_, i) => i !== index) });
}

function setTargetAmountFromBand(index: number, field: 'floor' | 'ceiling', rawIncome: string): void {
  if (!rawIncome) return;
  const parsed = Number(rawIncome);
  if (!Number.isFinite(parsed)) return;
  const fixed: PlanAmount = { _type: 'FIXED', value: parsed };
  updateIncomeTarget(index, field === 'floor' ? { floor: fixed } : { ceiling: fixed });
}

function setTargetFixedAmount(index: number, field: 'floor' | 'ceiling', val: number | null): void {
  const next: PlanAmount | undefined = val === null ? undefined : { _type: 'FIXED', value: val };
  updateIncomeTarget(index, field === 'floor' ? { floor: next } : { ceiling: next });
}

function updatePersonCppStarts(person: Taxpayer, v: PlanDate | null): void {
  const starts = asPlanDate(v);
  if (!person.cpp) {
    if (!starts) return;
    updateTaxpayer(person.id, { cpp: { _type: 'ESTIMATE', annualAt65: 0, starts } });
    return;
  }
  const nextCpp: NonNullable<Taxpayer['cpp']> =
    person.cpp._type === 'EARNINGS'
      ? { ...person.cpp, starts }
      : { ...person.cpp, starts };
  updateTaxpayer(person.id, { cpp: nextCpp });
}

// --- Corporate account draw orders ---

function corpAccounts(corpId: string): NonNullable<Corporation['accounts']> {
  const corp = corporations.value.find((c) => c.id === corpId);
  return corp?.accounts ?? [];
}

function addCorporateOrder(): void {
  const firstCorp =
    corporations.value.find((c) => !corporateOrders.value.some((o) => o.corporationId === c.id)) ??
    corporations.value[0];
  if (!firstCorp) return;
  const accountIds = (firstCorp.accounts ?? []).map((a) => a.id);
  updateDrawdown({
    corporations: [...corporateOrders.value, { corporationId: firstCorp.id, accountIds }],
  });
}

function updateCorporateOrder(index: number, patch: Partial<CorporateOrder>): void {
  const list = corporateOrders.value.map((o, i) => (i === index ? { ...o, ...patch } : o));
  updateDrawdown({ corporations: list });
}

function removeCorporateOrder(index: number): void {
  updateDrawdown({ corporations: corporateOrders.value.filter((_, i) => i !== index) });
}

function moveCorpAccount(orderIndex: number, accIndex: number, delta: -1 | 1): void {
  const order = corporateOrders.value[orderIndex];
  const ids = [...(order?.accountIds ?? [])];
  const target = accIndex + delta;
  if (target < 0 || target >= ids.length) return;
  const a = ids[accIndex];
  const b = ids[target];
  if (!a || !b) return;
  ids[accIndex] = b;
  ids[target] = a;
  updateCorporateOrder(orderIndex, { accountIds: ids });
}

function toggleCorpAccountInOrder(orderIndex: number, accountId: string, included: boolean): void {
  const order = corporateOrders.value[orderIndex];
  const existing = order?.accountIds ?? [];
  const next = included
    ? existing.includes(accountId)
      ? existing
      : [...existing, accountId]
    : existing.filter((id) => id !== accountId);
  updateCorporateOrder(orderIndex, { accountIds: next });
}

// --- Conversions ---

function addConversion(kind: ConversionRule['_type']): void {
  if (kind === 'RRIF') {
    const acc = rrifEligibleAccounts.value[0];
    if (!acc) return;
    const rule: RrifConversionRule = { _type: 'RRIF', accountId: acc.id };
    updateDrawdown({ conversions: [...conversions.value, rule] });
  } else {
    const acc = lifEligibleAccounts.value[0];
    if (!acc) return;
    const rule: LifConversionRule = { _type: 'LIF', accountId: acc.id };
    updateDrawdown({ conversions: [...conversions.value, rule] });
  }
}

function updateConversion(index: number, next: ConversionRule): void {
  const list = conversions.value.map((c, i) => (i === index ? next : c));
  updateDrawdown({ conversions: list });
}

function removeConversion(index: number): void {
  updateDrawdown({ conversions: conversions.value.filter((_, i) => i !== index) });
}

// --- GIS ceiling & RRSP deduction floors ---

function updateGisCeiling(patch: Partial<GisCeiling>): void {
  const next: GisCeiling = { ...gisCeiling.value, ...patch };
  const isEmpty = !next.ceiling && !next.starts && !next.ends;
  updateDrawdown({ gisCeiling: isEmpty ? undefined : next });
}

function addRrspDeduction(): void {
  const next: RrspDeduction = {
    personId: taxpayers.value[0]?.id,
    floor: { _type: 'FIXED', value: 0 },
  };
  updateDrawdown({ rrspDeductions: [...rrspDeductions.value, next] });
}

function updateRrspDeduction(index: number, patch: Partial<RrspDeduction>): void {
  const list = rrspDeductions.value.map((r, i) => (i === index ? { ...r, ...patch } : r));
  updateDrawdown({ rrspDeductions: list });
}

function removeRrspDeduction(index: number): void {
  updateDrawdown({ rrspDeductions: rrspDeductions.value.filter((_, i) => i !== index) });
}

function asPlanDate(val: PlanDate | null): PlanDate | undefined {
  return val ?? undefined;
}
</script>

<template>
  <div class="strategy-view">
    <PageHeader
      title="Strategy"
      subtitle="Configure retirement timing, drawdown order, income targets, and corporate extraction policies"
      guide="strategy"
    >
      <template #actions>
        <button type="button" class="btn-secondary" @click="selectPlanView('optimize')">
          <span class="icon icon-sm" aria-hidden="true">auto_awesome</span>
          <span>Optimize</span>
        </button>
      </template>
    </PageHeader>

    <div v-if="projectionResult" class="impact-bar" :class="firstShortfallYear ? 'shortfall' : 'funded'">
      <div class="impact-status">
        <span class="icon icon-sm" aria-hidden="true">
          {{ firstShortfallYear ? 'error' : 'check_circle' }}
        </span>
        <strong>
          {{ firstShortfallYear ? `Shortfall in ${firstShortfallYear}` : `Funded through ${lastYear ?? ''}` }}
        </strong>
      </div>
      <div class="impact-metrics">
        <span>Personal tax: <strong class="tabular-nums">{{ Money.format(totals?.personalTax) }}</strong></span>
        <span>Corporate tax: <strong class="tabular-nums">{{ Money.format(totals?.corporateTax) }}</strong></span>
        <span>Spending: <strong class="tabular-nums">{{ Money.format(totals?.spending) }}</strong></span>
      </div>
    </div>

    <div class="cards-stack">
      <SectionCard
        title="Retirement & government pensions"
        subtitle="Retirement dates, CPP and OAS start timing, and household splitting elections"
        guide="strategy"
      >
        <div class="people-grid">
          <div v-for="person in taxpayers" :key="person.id" class="person-box">
            <h3>{{ person.name || person.id }}</h3>
            <div class="fields-stack">
              <label class="field">
                <span class="field-label">Retirement date</span>
                <input
                  type="date"
                  class="text-input tabular-nums"
                  :value="person.retirementDate"
                  @input="(e) => updateTaxpayer(person.id, { retirementDate: (e.target as HTMLInputElement).value })"
                />
              </label>

              <div class="field">
                <span class="field-label">CPP start</span>
                <PlanDateInput
                  empty-label="Age 65 (default)"
                  aria-label="CPP start"
                  :context="{ allowedTypes: ['DATE', 'AGE', 'RETIREMENT'] }"
                  :model-value="person.cpp?.starts"
                  @update:model-value="(v) => updatePersonCppStarts(person, v)"
                />
              </div>

              <div class="field">
                <span class="field-label">OAS start</span>
                <PlanDateInput
                  empty-label="Age 65 (default)"
                  aria-label="OAS start"
                  :context="{ allowedTypes: ['DATE', 'AGE', 'RETIREMENT'] }"
                  :model-value="person.oas?.starts"
                  @update:model-value="(v) => updateTaxpayer(person.id, { oas: { ...(person.oas ?? {}), starts: asPlanDate(v) } })"
                />
              </div>
            </div>
          </div>
        </div>

        <div class="elections-row">
          <label class="check-field">
            <input
              type="checkbox"
              :checked="Boolean(currentPlan.cppSharing)"
              @change="(e) => (currentPlan = { ...currentPlan, cppSharing: (e.target as HTMLInputElement).checked })"
            />
            <span>CPP pension sharing</span>
          </label>
          <label class="check-field">
            <input
              type="checkbox"
              :checked="currentPlan.harvestLosses ?? true"
              @change="(e) => (currentPlan = { ...currentPlan, harvestLosses: (e.target as HTMLInputElement).checked })"
            />
            <span>Tax-loss harvesting</span>
          </label>
        </div>

        <div class="splitting-grid">
          <label class="field">
            <span class="field-label">Eligible pension income splitting</span>
            <select
              class="text-input"
              :value="pensionSplitting._type"
              @change="(e) => updatePensionSplittingType((e.target as HTMLSelectElement).value as PensionSplitting['_type'])"
            >
              <option value="LEAST_TAX">Least combined tax</option>
              <option value="NOT_ELECTED">Not elected</option>
              <option value="SHARE_OF_THE_MAXIMUM">Fixed share of maximum</option>
            </select>
          </label>

          <template v-if="pensionSplitting._type === 'SHARE_OF_THE_MAXIMUM'">
            <label class="field">
              <span class="field-label">Transferring pensioner</span>
              <select
                class="text-input"
                :value="pensionSplitting.pensionerId"
                @change="(e) => updatePensionSplittingPatch({ pensionerId: (e.target as HTMLSelectElement).value })"
              >
                <option v-for="p in taxpayers" :key="p.id" :value="p.id">{{ p.name || p.id }}</option>
              </select>
            </label>
            <label class="field">
              <span class="field-label">Share of maximum</span>
              <RateInput
                :model-value="pensionSplitting.share"
                @update:model-value="(v) => updatePensionSplittingPatch({ share: v ?? 0 })"
              />
            </label>
          </template>
        </div>
      </SectionCard>

      <SectionCard
        title="Drawdown order"
        subtitle="Order of accounts, corporate dividend pools, and credit lines used to cover shortfalls"
        guide="strategy"
      >
        <template #actions>
          <AddMenuButton
            variant="secondary"
            size="sm"
            label="Add source"
            :items="drawdownAddItems"
            @select="(id) => addSource(id as FundingEntry['_type'])"
          />
        </template>

        <div v-if="sources.length > 0" class="order-list" role="list">
          <div v-for="(entry, idx) in sources" :key="idx" class="order-row" role="listitem">
            <span class="order-index tabular-nums">{{ idx + 1 }}</span>
            <span class="order-kind">{{ sourceTypeLabel(entry) }}</span>

            <div class="order-fields">
              <template v-if="entry._type === 'ACCOUNT'">
                <select
                  class="text-input"
                  aria-label="Account"
                  :value="entry.accountId"
                  @change="(e) => updateSource(idx, { _type: 'ACCOUNT', accountId: (e.target as HTMLSelectElement).value })"
                >
                  <option v-for="acc in drawableAccounts" :key="acc.id" :value="acc.id">
                    {{ accountLabel(acc) }} ({{ enumLabel(acc._type) }})
                  </option>
                </select>
              </template>

              <template v-else-if="entry._type === 'DEBT'">
                <select
                  class="text-input"
                  aria-label="Credit facility"
                  :value="entry.debtId"
                  @change="(e) => updateSource(idx, { _type: 'DEBT', debtId: (e.target as HTMLSelectElement).value })"
                >
                  <option v-for="debt in revolvingDebts" :key="debt.id" :value="debt.id">
                    {{ debtLabel(debt) }}
                  </option>
                </select>
              </template>

              <template v-else>
                <div class="div-entry-grid">
                  <select
                    class="text-input"
                    aria-label="Corporation"
                    :value="entry.corporationId"
                    @change="(e) => updateSource(idx, { ...entry, corporationId: (e.target as HTMLSelectElement).value })"
                  >
                    <option v-for="c in corporations" :key="c.id" :value="c.id">{{ corpLabel(c) }}</option>
                  </select>
                  <select
                    class="text-input"
                    aria-label="Dividend pool"
                    :value="entry.pool"
                    @change="(e) => updateSource(idx, { ...entry, pool: (e.target as HTMLSelectElement).value as FundingDividends['pool'] })"
                  >
                    <option v-for="pool in DIVIDEND_POOLS" :key="pool.value" :value="pool.value">
                      {{ pool.label }}
                    </option>
                  </select>
                  <PlanDateInput
                    compact
                    empty-label="Start of plan"
                    aria-label="Dividend start date"
                    :model-value="entry.starts"
                    @update:model-value="(v) => updateSource(idx, { ...entry, starts: asPlanDate(v) })"
                  />
                  <PlanDateInput
                    compact
                    empty-label="End of plan"
                    aria-label="Dividend end date"
                    :model-value="entry.ends"
                    @update:model-value="(v) => updateSource(idx, { ...entry, ends: asPlanDate(v) })"
                  />
                </div>
              </template>
            </div>

            <div class="order-actions">
              <button
                type="button"
                class="icon-btn"
                title="Move up"
                aria-label="Move up"
                :disabled="idx === 0"
                @click="moveSource(idx, -1)"
              >
                <span class="icon icon-xs" aria-hidden="true">arrow_upward</span>
              </button>
              <button
                type="button"
                class="icon-btn"
                title="Move down"
                aria-label="Move down"
                :disabled="idx === sources.length - 1"
                @click="moveSource(idx, 1)"
              >
                <span class="icon icon-xs" aria-hidden="true">arrow_downward</span>
              </button>
              <button
                type="button"
                class="icon-btn danger"
                title="Remove entry"
                aria-label="Remove entry"
                @click="removeSource(idx)"
              >
                <span class="icon icon-xs" aria-hidden="true">delete</span>
              </button>
            </div>
          </div>
        </div>
        <p v-else class="muted-note empty-order-note">
          No custom order set — the engine uses the default drawdown sequence.
        </p>

        <div class="grid-3 drawdown-options">
          <label class="field">
            <span class="field-label">Spouse draw split</span>
            <select
              class="text-input"
              :value="drawdown.split ?? 'IN_ORDER'"
              @change="(e) => updateDrawdown({ split: (e.target as HTMLSelectElement).value as Drawdown['split'] })"
            >
              <option value="IN_ORDER">In listed order</option>
              <option value="EQUALIZE">Equalize taxable income</option>
              <option value="PROPORTIONAL">Proportional to balance</option>
            </select>
          </label>

          <label class="field">
            <span class="field-label">Spousal attribution</span>
            <select
              class="text-input"
              :value="drawdown.spousalAttribution ?? 'AVOID'"
              @change="(e) => updateDrawdown({ spousalAttribution: (e.target as HTMLSelectElement).value as Drawdown['spousalAttribution'] })"
            >
              <option value="AVOID">Avoid attribution</option>
              <option value="ALLOW">Allow attribution</option>
            </select>
          </label>

          <label class="field">
            <span class="field-label">Cash-flow top-up cadence</span>
            <select
              class="text-input"
              :value="drawdown.topUp ?? 'MONTHLY'"
              @change="(e) => updateDrawdown({ topUp: (e.target as HTMLSelectElement).value as Drawdown['topUp'] })"
            >
              <option value="MONTHLY">Monthly</option>
              <option value="DAILY">Daily</option>
            </select>
          </label>
        </div>
      </SectionCard>

      <SectionCard
        title="Taxable income targets"
        subtitle="Annual income floors and ceilings filled from tax brackets or custom dollar amounts"
        guide="strategy"
      >
        <template #actions>
          <select v-model="bandTiming" class="text-input compact-select" aria-label="Band lookup date">
            <option value="START">At plan start</option>
            <option value="RETIREMENT">At retirement</option>
          </select>
          <button
            type="button"
            class="btn-secondary"
            :disabled="loadingBands || taxpayers.length === 0"
            @click="loadBandChoices"
          >
            <span class="icon icon-sm" aria-hidden="true">stairs</span>
            <span>{{ loadingBands ? 'Loading…' : 'Load tax bands' }}</span>
          </button>
          <button type="button" class="btn-secondary" @click="addIncomeTarget">
            <span class="icon icon-sm" aria-hidden="true">add</span>
            <span>Add target</span>
          </button>
        </template>

        <p v-if="bandError" class="error-text" role="alert">{{ bandError }}</p>

        <div v-if="bandTargetsList.length > 0" class="band-chips">
          <span class="band-chips-label">Loaded bands:</span>
          <span v-for="row in bandTargetsList" :key="row.key" class="band-chip tabular-nums">
            {{ row.personLabel }}: {{ bandTargetLabel(row.target) }}
          </span>
        </div>

        <div v-if="incomeTargets.length > 0" class="targets-stack">
          <div v-for="(target, idx) in incomeTargets" :key="target.id" class="target-card">
            <div class="target-card-head">
              <strong>{{ target.id }}</strong>
              <button
                type="button"
                class="icon-btn danger"
                title="Remove target"
                aria-label="Remove target"
                @click="removeIncomeTarget(idx)"
              >
                <span class="icon icon-xs" aria-hidden="true">delete</span>
              </button>
            </div>

            <div class="grid-3">
              <label class="field">
                <span class="field-label">Person</span>
                <select
                  class="text-input"
                  :value="target.personId ?? ''"
                  @change="(e) => updateIncomeTarget(idx, { personId: (e.target as HTMLSelectElement).value || undefined })"
                >
                  <option value="">Household</option>
                  <option v-for="p in taxpayers" :key="p.id" :value="p.id">{{ p.name || p.id }}</option>
                </select>
              </label>

              <label class="field">
                <span class="field-label">Deposit surplus to</span>
                <select
                  class="text-input"
                  :value="target.depositToId ?? ''"
                  @change="(e) => updateIncomeTarget(idx, { depositToId: (e.target as HTMLSelectElement).value || undefined })"
                >
                  <option value="">Default cash-flow account</option>
                  <option v-for="acc in drawableAccounts" :key="acc.id" :value="acc.id">
                    {{ accountLabel(acc) }}
                  </option>
                </select>
              </label>

              <div class="field">
                <span class="field-label">Starts</span>
                <PlanDateInput
                  compact
                  empty-label="Start of plan"
                  :model-value="target.starts"
                  @update:model-value="(v) => updateIncomeTarget(idx, { starts: asPlanDate(v) })"
                />
              </div>
            </div>

            <div class="grid-3 target-amounts-row">
              <div class="field">
                <span class="field-label">Floor (minimum taxable income)</span>
                <select
                  v-if="bandTargetsForPerson(target.personId).length > 0"
                  class="text-input"
                  aria-label="Floor preset band"
                  @change="(e) => { setTargetAmountFromBand(idx, 'floor', (e.target as HTMLSelectElement).value); (e.target as HTMLSelectElement).value = ''; }"
                >
                  <option value="">Pick loaded band…</option>
                  <option
                    v-for="(bt, bi) in bandTargetsForPerson(target.personId)"
                    :key="bi"
                    :value="bt.income ?? ''"
                  >
                    {{ bandTargetLabel(bt) }}
                  </option>
                </select>
                <MoneyInput
                  v-if="!target.floor || target.floor._type === 'FIXED'"
                  :model-value="fixedValueOf(target.floor)"
                  placeholder="Custom amount"
                  aria-label="Custom floor amount"
                  @update:model-value="(v) => setTargetFixedAmount(idx, 'floor', v)"
                />
                <div v-else class="rule-pill">
                  <span>{{ formatPlanAmount(target.floor) }}</span>
                  <button
                    type="button"
                    class="link-btn"
                    @click="updateIncomeTarget(idx, { floor: undefined })"
                  >
                    Clear
                  </button>
                </div>
              </div>

              <div class="field">
                <span class="field-label">Ceiling (maximum taxable income)</span>
                <select
                  v-if="bandTargetsForPerson(target.personId).length > 0"
                  class="text-input"
                  aria-label="Ceiling preset band"
                  @change="(e) => { setTargetAmountFromBand(idx, 'ceiling', (e.target as HTMLSelectElement).value); (e.target as HTMLSelectElement).value = ''; }"
                >
                  <option value="">Pick loaded band…</option>
                  <option
                    v-for="(bt, bi) in bandTargetsForPerson(target.personId)"
                    :key="bi"
                    :value="bt.income ?? ''"
                  >
                    {{ bandTargetLabel(bt) }}
                  </option>
                </select>
                <MoneyInput
                  v-if="!target.ceiling || target.ceiling._type === 'FIXED'"
                  :model-value="fixedValueOf(target.ceiling)"
                  placeholder="Custom amount"
                  aria-label="Custom ceiling amount"
                  @update:model-value="(v) => setTargetFixedAmount(idx, 'ceiling', v)"
                />
                <div v-else class="rule-pill">
                  <span>{{ formatPlanAmount(target.ceiling) }}</span>
                  <button
                    type="button"
                    class="link-btn"
                    @click="updateIncomeTarget(idx, { ceiling: undefined })"
                  >
                    Clear
                  </button>
                </div>
              </div>

              <div class="field">
                <span class="field-label">Ends</span>
                <PlanDateInput
                  compact
                  empty-label="End of plan"
                  :model-value="target.ends"
                  @update:model-value="(v) => updateIncomeTarget(idx, { ends: asPlanDate(v) })"
                />
              </div>
            </div>
          </div>
        </div>
        <p v-else class="muted-note">
          No taxable income targets configured. Load tax bands to pick bracket thresholds or add a custom target.
        </p>
      </SectionCard>

      <SectionCard
        title="Corporate extraction & overrides"
        subtitle="Corporate account ordering, conversions, statutory elections, and wind-up rules"
        guide="strategy"
      >
        <template v-if="corporations.length > 0" #actions>
          <button type="button" class="btn-secondary" @click="addCorporateOrder">
            <span class="icon icon-sm" aria-hidden="true">add</span>
            <span>Add corporation order</span>
          </button>
        </template>

        <div v-if="corporateOrders.length > 0" class="targets-stack">
          <div v-for="(order, oi) in corporateOrders" :key="`${order.corporationId}-${oi}`" class="target-card">
            <div class="target-card-head">
              <select
                class="text-input corp-select"
                aria-label="Corporation"
                :value="order.corporationId"
                @change="(e) => updateCorporateOrder(oi, { corporationId: (e.target as HTMLSelectElement).value, accountIds: [] })"
              >
                <option v-for="c in corporations" :key="c.id" :value="c.id">{{ corpLabel(c) }}</option>
              </select>
              <button
                type="button"
                class="icon-btn danger"
                title="Remove corporation order"
                aria-label="Remove corporation order"
                @click="removeCorporateOrder(oi)"
              >
                <span class="icon icon-xs" aria-hidden="true">delete</span>
              </button>
            </div>

            <div v-if="(order.accountIds?.length ?? 0) > 0" class="mini-order-list">
              <div v-for="(accId, ai) in order.accountIds ?? []" :key="accId" class="mini-order-row">
                <span class="order-index tabular-nums">{{ ai + 1 }}</span>
                <span class="mini-order-name">{{ accId }}</span>
                <div class="order-actions">
                  <button
                    type="button"
                    class="icon-btn"
                    title="Move up"
                    :disabled="ai === 0"
                    @click="moveCorpAccount(oi, ai, -1)"
                  >
                    <span class="icon icon-xs" aria-hidden="true">arrow_upward</span>
                  </button>
                  <button
                    type="button"
                    class="icon-btn"
                    title="Move down"
                    :disabled="ai === (order.accountIds?.length ?? 0) - 1"
                    @click="moveCorpAccount(oi, ai, 1)"
                  >
                    <span class="icon icon-xs" aria-hidden="true">arrow_downward</span>
                  </button>
                  <button
                    type="button"
                    class="icon-btn danger"
                    title="Remove account"
                    @click="toggleCorpAccountInOrder(oi, accId, false)"
                  >
                    <span class="icon icon-xs" aria-hidden="true">close</span>
                  </button>
                </div>
              </div>
            </div>

            <div v-if="corpAccounts(order.corporationId).length > 0" class="corp-acc-pills">
              <label
                v-for="ca in corpAccounts(order.corporationId)"
                :key="ca.id"
                class="check-field"
              >
                <input
                  type="checkbox"
                  :checked="(order.accountIds ?? []).includes(ca.id)"
                  @change="(e) => toggleCorpAccountInOrder(oi, ca.id, (e.target as HTMLInputElement).checked)"
                />
                <span>{{ ca.name || ca.id }}</span>
              </label>
            </div>
          </div>
        </div>
        <p v-else class="muted-note">
          {{
            corporations.length > 0
              ? 'Corporations draw accounts in default order. Add an order to specify a sequence.'
              : 'Add a corporation in Businesses to configure corporate extraction ordering.'
          }}
        </p>

        <AdvancedToggle
          label="Conversions & rare statutory overrides"
          summary="RRIF/LIF conversions, GIS ceiling, RRSP deduction floor, property policy, wind-up & pipeline"
        >
          <div class="advanced-sections">
            <div class="sub-block">
              <div class="sub-block-head">
                <h3>RRIF & LIF conversions</h3>
                <AddMenuButton
                  variant="secondary"
                  size="sm"
                  label="Add conversion"
                  :items="conversionAddItems"
                  @select="(id) => addConversion(id as ConversionRule['_type'])"
                />
              </div>

              <div v-if="conversions.length > 0" class="targets-stack">
                <div v-for="(rule, ri) in conversions" :key="ri" class="target-card">
                  <div class="target-card-head">
                    <strong>{{ enumLabel(rule._type) }} conversion</strong>
                    <button
                      type="button"
                      class="icon-btn danger"
                      title="Remove conversion"
                      @click="removeConversion(ri)"
                    >
                      <span class="icon icon-xs" aria-hidden="true">delete</span>
                    </button>
                  </div>
                  <div class="grid-3">
                    <label class="field">
                      <span class="field-label">Account</span>
                      <select
                        class="text-input"
                        :value="rule.accountId"
                        @change="(e) => updateConversion(ri, { ...rule, accountId: (e.target as HTMLSelectElement).value })"
                      >
                        <option
                          v-for="acc in rule._type === 'RRIF' ? rrifEligibleAccounts : lifEligibleAccounts"
                          :key="acc.id"
                          :value="acc.id"
                        >
                          {{ accountLabel(acc) }}
                        </option>
                      </select>
                    </label>
                    <div class="field">
                      <span class="field-label">Converts on</span>
                      <PlanDateInput
                        compact
                        empty-label="Statutory default"
                        :model-value="rule.converts"
                        @update:model-value="(v) => updateConversion(ri, { ...rule, converts: asPlanDate(v) })"
                      />
                    </div>
                    <template v-if="rule._type === 'RRIF'">
                      <div class="field check-stack">
                        <label class="check-field">
                          <input
                            type="checkbox"
                            :checked="Boolean(rule.useYoungerSpouseAge)"
                            @change="(e) => updateConversion(ri, { ...rule, useYoungerSpouseAge: (e.target as HTMLInputElement).checked })"
                          />
                          <span>Use younger spouse age</span>
                        </label>
                        <label class="check-field">
                          <input
                            type="checkbox"
                            :checked="Boolean(rule.qualifyingFund)"
                            @change="(e) => updateConversion(ri, { ...rule, qualifyingFund: (e.target as HTMLInputElement).checked })"
                          />
                          <span>Qualifying RRIF</span>
                        </label>
                      </div>
                    </template>
                    <template v-else>
                      <div class="field check-stack">
                        <label class="check-field">
                          <input
                            type="checkbox"
                            :checked="Boolean(rule.unlockSmallBalance)"
                            @change="(e) => updateConversion(ri, { ...rule, unlockSmallBalance: (e.target as HTMLInputElement).checked })"
                          />
                          <span>Unlock small balance</span>
                        </label>
                        <label class="check-field">
                          <input
                            type="checkbox"
                            :checked="Boolean(rule.unlockOnNonResidency)"
                            @change="(e) => updateConversion(ri, { ...rule, unlockOnNonResidency: (e.target as HTMLInputElement).checked })"
                          />
                          <span>Unlock on non-residency</span>
                        </label>
                      </div>
                    </template>
                  </div>
                </div>
              </div>
            </div>

            <div class="sub-block">
              <h3>GIS ceiling</h3>
              <div class="grid-3">
                <label class="field">
                  <span class="field-label">Ceiling amount</span>
                  <MoneyInput
                    v-if="!gisCeiling.ceiling || gisCeiling.ceiling._type === 'FIXED'"
                    :model-value="fixedValueOf(gisCeiling.ceiling)"
                    placeholder="None"
                    @update:model-value="(v) => updateGisCeiling({ ceiling: v === null ? undefined : { _type: 'FIXED', value: v } })"
                  />
                  <span v-else class="rule-pill">{{ formatPlanAmount(gisCeiling.ceiling) }}</span>
                </label>
                <div class="field">
                  <span class="field-label">Starts</span>
                  <PlanDateInput
                    compact
                    empty-label="Start of plan"
                    :model-value="gisCeiling.starts"
                    @update:model-value="(v) => updateGisCeiling({ starts: asPlanDate(v) })"
                  />
                </div>
                <div class="field">
                  <span class="field-label">Ends</span>
                  <PlanDateInput
                    compact
                    empty-label="End of plan"
                    :model-value="gisCeiling.ends"
                    @update:model-value="(v) => updateGisCeiling({ ends: asPlanDate(v) })"
                  />
                </div>
              </div>
            </div>

            <div class="sub-block">
              <div class="sub-block-head">
                <h3>RRSP deduction floors</h3>
                <button type="button" class="btn-secondary" @click="addRrspDeduction">
                  Add deduction floor
                </button>
              </div>
              <div v-if="rrspDeductions.length > 0" class="targets-stack">
                <div v-for="(ded, di) in rrspDeductions" :key="di" class="target-card">
                  <div class="target-card-head">
                    <strong>Deduction floor {{ di + 1 }}</strong>
                    <button
                      type="button"
                      class="icon-btn danger"
                      title="Remove deduction floor"
                      @click="removeRrspDeduction(di)"
                    >
                      <span class="icon icon-xs" aria-hidden="true">delete</span>
                    </button>
                  </div>
                  <div class="grid-3">
                    <label class="field">
                      <span class="field-label">Person</span>
                      <select
                        class="text-input"
                        :value="ded.personId ?? ''"
                        @change="(e) => updateRrspDeduction(di, { personId: (e.target as HTMLSelectElement).value || undefined })"
                      >
                        <option value="">Household</option>
                        <option v-for="p in taxpayers" :key="p.id" :value="p.id">{{ p.name || p.id }}</option>
                      </select>
                    </label>
                    <label class="field">
                      <span class="field-label">Hold income down to</span>
                      <MoneyInput
                        v-if="ded.floor._type === 'FIXED'"
                        :model-value="ded.floor.value"
                        @update:model-value="(v) => updateRrspDeduction(di, { floor: { _type: 'FIXED', value: v ?? 0 } })"
                      />
                      <span v-else class="rule-pill">{{ formatPlanAmount(ded.floor) }}</span>
                    </label>
                    <div class="field">
                      <span class="field-label">Starts</span>
                      <PlanDateInput
                        compact
                        empty-label="Start of plan"
                        :model-value="ded.starts"
                        @update:model-value="(v) => updateRrspDeduction(di, { starts: asPlanDate(v) })"
                      />
                    </div>
                  </div>
                </div>
              </div>
            </div>

            <div class="sub-block">
              <h3>Real property policy</h3>
              <div class="grid-3">
                <label class="field">
                  <span class="field-label">Principal residence designation</span>
                  <select
                    class="text-input"
                    :value="realPropertyPolicy.principalResidenceDesignation ?? 'MOST_GAIN_PER_YEAR_FIRST'"
                    @change="(e) => updateRealPropertyPolicy({ principalResidenceDesignation: (e.target as HTMLSelectElement).value as RealPropertyPolicy['principalResidenceDesignation'] })"
                  >
                    <option value="MOST_GAIN_PER_YEAR_FIRST">Most gain per year first</option>
                    <option value="PROPERTY_SOLD_FIRST">Property sold first</option>
                  </select>
                </label>
                <label class="field">
                  <span class="field-label">Capital cost allowance</span>
                  <select
                    class="text-input"
                    :value="realPropertyPolicy.capitalCostAllowance ?? 'IN_FULL'"
                    @change="(e) => updateRealPropertyPolicy({ capitalCostAllowance: (e.target as HTMLSelectElement).value as RealPropertyPolicy['capitalCostAllowance'] })"
                  >
                    <option value="IN_FULL">Claim in full</option>
                    <option value="NOT_ELECTED">Not claimed</option>
                  </select>
                </label>
                <label class="field">
                  <span class="field-label">Change of use election</span>
                  <select
                    class="text-input"
                    :value="realPropertyPolicy.changeOfUse ?? 'ELECTED'"
                    @change="(e) => updateRealPropertyPolicy({ changeOfUse: (e.target as HTMLSelectElement).value as RealPropertyPolicy['changeOfUse'] })"
                  >
                    <option value="ELECTED">Elected</option>
                    <option value="NOT_ELECTED">Not elected</option>
                  </select>
                </label>
              </div>
            </div>

            <div class="sub-block">
              <h3>Estate wind-up & pipeline</h3>
              <div class="grid-3">
                <label class="field">
                  <span class="field-label">Corporations wound up (days after last death)</span>
                  <input
                    type="number"
                    min="1"
                    max="1095"
                    class="text-input tabular-nums"
                    :value="currentPlan.corporationsWoundUpDaysAfterLastDeath ?? ''"
                    placeholder="Default (1 day)"
                    @input="(e) => (currentPlan = { ...currentPlan, corporationsWoundUpDaysAfterLastDeath: (e.target as HTMLInputElement).value ? Number((e.target as HTMLInputElement).value) : undefined })"
                  />
                </label>
                <label class="field">
                  <span class="field-label">Pipeline outlays & expenses</span>
                  <MoneyInput
                    :model-value="currentPlan.pipeline?.outlaysAndExpenses ?? null"
                    placeholder="None"
                    @update:model-value="(v) => updatePipeline({ outlaysAndExpenses: v })"
                  />
                </label>
                <div class="field check-stack">
                  <label class="check-field">
                    <input
                      type="checkbox"
                      :checked="Boolean(currentPlan.pipeline?.distributedOnWindingUp)"
                      @change="(e) => updatePipeline({ distributedOnWindingUp: (e.target as HTMLInputElement).checked })"
                    />
                    <span>Pipeline distributed on winding-up</span>
                  </label>
                </div>
              </div>
            </div>
          </div>
        </AdvancedToggle>
      </SectionCard>
    </div>
  </div>
</template>

<style scoped>
.impact-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 12px 16px;
  margin-bottom: var(--space-lg);
  border-radius: var(--radius-default);
  border: 1px solid var(--color-border);
  border-left-width: 3px;
  font-size: 13px;
}

.impact-bar.funded {
  background: var(--color-success-container);
  border-left-color: var(--color-success);
  color: var(--color-on-success-container);
}

.impact-bar.shortfall {
  background: var(--color-error-container);
  border-left-color: var(--color-error);
  color: var(--color-on-error-container);
}

.impact-status {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.impact-metrics {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  color: var(--color-on-surface);
}

.cards-stack {
  display: flex;
  flex-direction: column;
  gap: var(--space-lg);
}

.people-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(320px, 1fr));
  gap: 16px;
}

.person-box {
  padding: 16px;
  border-radius: var(--radius-default);
  border: 1px solid var(--color-border);
  background: var(--color-surface);
}

.person-box h3 {
  font-size: 15px;
  margin-bottom: 12px;
}

.fields-stack {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.elections-row {
  display: flex;
  flex-wrap: wrap;
  gap: 20px;
  margin-top: 16px;
  padding-top: 14px;
  border-top: 1px solid var(--color-border);
}

.splitting-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
  margin-top: 14px;
}

.order-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.order-row {
  display: grid;
  grid-template-columns: 28px 140px minmax(0, 1fr) auto;
  align-items: center;
  gap: 12px;
  padding: 10px 12px;
  border-radius: 6px;
  border: 1px solid var(--color-border);
  background: var(--color-surface);
}

.order-index {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: var(--radius-full);
  background: var(--color-surface-subtle);
  font-size: 12px;
  font-weight: 600;
  color: var(--color-on-surface-variant);
}

.order-kind {
  font-size: 12px;
  font-weight: 600;
  color: var(--color-on-surface-variant);
}

.order-fields {
  min-width: 0;
}

.div-entry-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}

.order-actions {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.empty-order-note {
  margin-bottom: 4px;
}

.drawdown-options {
  margin-top: 16px;
  padding-top: 14px;
  border-top: 1px solid var(--color-border);
}

.band-chips {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-bottom: 14px;
}

.band-chips-label {
  font-size: 12px;
  font-weight: 500;
  color: var(--color-on-surface-variant);
}

.band-chip {
  display: inline-flex;
  padding: 3px 8px;
  border-radius: var(--radius-full);
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
  font-size: 12px;
  font-weight: 500;
}

.targets-stack {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.target-card {
  padding: 14px;
  border-radius: var(--radius-default);
  border: 1px solid var(--color-border);
  background: var(--color-surface);
}

.target-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
  font-size: 13px;
}

.target-amounts-row {
  margin-top: 12px;
}

.rule-pill {
  display: inline-flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  min-height: 36px;
  padding: 0 10px;
  border-radius: 6px;
  border: 1px solid var(--color-border);
  background: var(--color-surface-subtle);
  font-size: 13px;
}

.link-btn {
  border: none;
  background: transparent;
  color: var(--color-primary);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.corp-select {
  max-width: 280px;
}

.mini-order-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin-bottom: 10px;
}

.mini-order-row {
  display: grid;
  grid-template-columns: 28px minmax(0, 1fr) auto;
  align-items: center;
  gap: 10px;
  padding: 6px 10px;
  border-radius: 6px;
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  font-size: 13px;
}

.mini-order-name {
  font-weight: 500;
}

.corp-acc-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
}

.advanced-sections {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.sub-block {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.sub-block h3 {
  font-size: 14px;
  margin: 0;
}

.sub-block-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.sub-block-actions {
  display: flex;
  gap: 8px;
}

.grid-3 {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.field-label {
  font-size: 12px;
  font-weight: 500;
  color: var(--color-on-surface-variant);
}

.check-stack {
  justify-content: flex-end;
  gap: 8px;
}

.compact-select {
  width: auto;
  height: 34px;
}

.check-field {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  cursor: pointer;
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

.icon-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.icon-btn.danger:hover:not(:disabled) {
  border-color: var(--color-error);
  color: var(--color-error);
  background: var(--color-error-container);
}

.error-text {
  color: var(--color-error);
  font-size: 13px;
  margin: 0 0 10px;
}

.muted-note {
  margin: 0;
  color: var(--color-muted);
  font-size: 13px;
}
</style>
