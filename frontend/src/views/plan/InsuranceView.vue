<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import PageHeader from '@/components/ui/PageHeader.vue';
import AddMenuButton, { type AddMenuItem } from '@/components/ui/AddMenuButton.vue';
import EntitySelector, { type EntityCardItem } from '@/components/ui/EntitySelector.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import AdvancedToggle from '@/components/ui/AdvancedToggle.vue';
import FormLineBadge from '@/components/ui/FormLineBadge.vue';
import { Count, Money, parseOptionalInt } from '@/lib/format';
import { COMMON_FREQUENCIES, frequencyLabel } from '@/lib/planAmount';
import { currentPlan, planVersion } from '@/stores/planStore';
import type { components } from '@/api/schema';

type Policy = components['schemas']['LifeInsurancePolicy'];
type TermPolicy = components['schemas']['TermPolicy'];
type WholeLifePolicy = components['schemas']['WholeLifePolicy'];
type UniversalLifePolicy = components['schemas']['UniversalLifePolicy'];
type PermanentPolicy = WholeLifePolicy | UniversalLifePolicy;
type PolicyYear = components['schemas']['PermanentPolicy.PolicyYear'];
type PolicyQuote = components['schemas']['LifeInsurancePolicy.Quote'];
type Taxpayer = components['schemas']['Taxpayer'];
type Dependant = components['schemas']['Dependant'];
type Corporation = components['schemas']['Corporation'];

const POLICY_ADD_ITEMS: readonly AddMenuItem[] = [
  { id: 'TERM', label: 'Term life', description: 'Fixed-term protection policy' },
  { id: 'WHOLE_LIFE', label: 'Whole life', description: 'Permanent participating or non-par policy' },
  { id: 'UNIVERSAL_LIFE', label: 'Universal life', description: 'Permanent policy with investment account' },
];

const selectedId = ref<string | null>(null);
const activeTab = ref<'policy' | 'values' | 'quotes'>('policy');

watch(planVersion, () => {
  selectedId.value = null;
  activeTab.value = 'policy';
});

const policies = computed<Policy[]>(() => currentPlan.value.lifeInsurance ?? []);
const taxpayers = computed<Taxpayer[]>(() =>
  (currentPlan.value.people ?? []).filter((p): p is Taxpayer => p._type === 'TAXPAYER'),
);
const dependants = computed<Dependant[]>(() =>
  (currentPlan.value.people ?? []).filter((p): p is Dependant => p._type === 'DEPENDANT'),
);
const corporations = computed<Corporation[]>(() => currentPlan.value.corporations ?? []);

const ownerChoices = computed(() => [
  ...taxpayers.value.map((p) => ({ id: p.id, label: p.name || p.id, kind: 'Person' })),
  ...corporations.value.map((c) => ({ id: c.id, label: c.name || c.id, kind: 'Corporation' })),
]);

const beneficiaryChoices = computed(() => [
  ...taxpayers.value.map((p) => ({ id: p.id, label: p.name || p.id, kind: 'Person' })),
  ...dependants.value.map((d) => ({ id: d.id, label: d.name || d.id, kind: 'Dependant' })),
  ...corporations.value.map((c) => ({ id: c.id, label: c.name || c.id, kind: 'Corporation' })),
]);

const selectorItems = computed<EntityCardItem[]>(() =>
  policies.value.map((p) => ({
    id: p.id,
    title: p.name || p.id,
    subtitle: `${policyTypeLabel(p._type)} · ${ownerName(p.ownerId)} · ${Money.format(p.premium)}/${frequencyLabel(p.premiumFrequency)}`,
    metric: Money.format(p.deathBenefit),
    badge: isCorporateId(p.ownerId) ? 'Corporate' : undefined,
  })),
);

const selected = computed<Policy | null>(() => {
  if (!policies.value.length) return null;
  return policies.value.find((p) => p.id === selectedId.value) ?? policies.value[0] ?? null;
});

const selectedPermanent = computed<PermanentPolicy | null>(() => {
  if (!selected.value || selected.value._type === 'TERM') return null;
  return selected.value;
});

const isCorporatePolicy = computed(() => {
  const policy = selected.value;
  if (!policy) return false;
  return isCorporateId(policy.ownerId) || isCorporateId(policy.beneficiaryId);
});

const frequencyOptions = computed<string[]>(() => {
  const base: string[] = [...COMMON_FREQUENCIES];
  const current = selected.value?.premiumFrequency;
  if (current && !base.includes(current)) {
    base.push(current);
  }
  return base;
});

function isCorporateId(id: string | undefined): boolean {
  if (!id) return false;
  return corporations.value.some((c) => c.id === id);
}

function ownerName(id: string): string {
  const found = ownerChoices.value.find((c) => c.id === id);
  return found ? found.label : id;
}

function policyTypeLabel(type: Policy['_type']): string {
  switch (type) {
    case 'TERM':
      return 'Term';
    case 'WHOLE_LIFE':
      return 'Whole life';
    case 'UNIVERSAL_LIFE':
      return 'Universal life';
  }
}

function addPolicyOfType(id: string): void {
  const idx = policies.value.length + 1;
  const personId = taxpayers.value[0]?.id ?? 'p1';
  const base = {
    id: `policy-${idx}`,
    insuredId: personId,
    ownerId: personId,
    deathBenefit: 1_000_000,
    premium: 1_200,
    premiumFrequency: 'YEARLY' as const,
    startDate: currentPlan.value.startDate ?? '2026-01-01',
  };
  let next: Policy;
  switch (id) {
    case 'TERM':
      next = { _type: 'TERM', name: `Term Life Policy ${idx}`, termYears: 20, ...base };
      break;
    case 'WHOLE_LIFE':
      next = { _type: 'WHOLE_LIFE', name: `Whole Life Policy ${idx}`, ...base };
      break;
    case 'UNIVERSAL_LIFE':
      next = { _type: 'UNIVERSAL_LIFE', name: `Universal Life Policy ${idx}`, ...base };
      break;
    default:
      return;
  }
  currentPlan.value = { ...currentPlan.value, lifeInsurance: [...policies.value, next] };
  selectedId.value = next.id;
  if (next._type === 'TERM' && activeTab.value === 'values') {
    activeTab.value = 'policy';
  }
}

function replacePolicy(next: Policy): void {
  currentPlan.value = {
    ...currentPlan.value,
    lifeInsurance: policies.value.map((p) => (p.id === next.id ? next : p)),
  };
}

function updatePolicy(id: string, patch: Record<string, unknown>): void {
  currentPlan.value = {
    ...currentPlan.value,
    lifeInsurance: policies.value.map((p) => (p.id === id ? ({ ...p, ...patch } as Policy) : p)),
  };
}

function changePolicyType(policy: Policy, nextType: Policy['_type']): void {
  if (policy._type === nextType) return;
  const common = {
    id: policy.id,
    name: policy.name,
    insuredId: policy.insuredId,
    ownerId: policy.ownerId,
    beneficiaryId: policy.beneficiaryId,
    deathBenefit: policy.deathBenefit,
    premium: policy.premium,
    premiumFrequency: policy.premiumFrequency,
    startDate: policy.startDate,
    adjustedCostBase: policy.adjustedCostBase,
    fairMarketValue: policy.fairMarketValue,
    claimPaidDaysAfterDeath: policy.claimPaidDaysAfterDeath,
    quotes: policy.quotes,
  };
  if (nextType === 'TERM') {
    const converted: TermPolicy = {
      _type: 'TERM',
      ...common,
      termYears: policy._type === 'TERM' ? policy.termYears : 20,
    };
    replacePolicy(converted);
    if (activeTab.value === 'values') {
      activeTab.value = 'policy';
    }
  } else if (nextType === 'WHOLE_LIFE') {
    const converted: WholeLifePolicy = {
      _type: 'WHOLE_LIFE',
      ...common,
      premiumYears: policy._type === 'TERM' ? undefined : policy.premiumYears,
      values: policy._type === 'TERM' ? undefined : policy.values,
    };
    replacePolicy(converted);
  } else {
    const converted: UniversalLifePolicy = {
      _type: 'UNIVERSAL_LIFE',
      ...common,
      premiumYears: policy._type === 'TERM' ? undefined : policy.premiumYears,
      values: policy._type === 'TERM' ? undefined : policy.values,
    };
    replacePolicy(converted);
  }
}

function removeSelected(): void {
  if (!selected.value) return;
  currentPlan.value = {
    ...currentPlan.value,
    lifeInsurance: policies.value.filter((p) => p.id !== selected.value!.id),
  };
  selectedId.value = null;
}

// --- Permanent policy values by year ---
function addPolicyYear(): void {
  const policy = selectedPermanent.value;
  if (!policy) return;
  const existing = policy.values ?? [];
  const next: PolicyYear = {
    yearsInForce: existing.length + 1,
    cashSurrenderValue: 0,
  };
  updatePolicy(policy.id, { values: [...existing, next] });
}

function updatePolicyYear(index: number, patch: Partial<PolicyYear>): void {
  const policy = selectedPermanent.value;
  if (!policy) return;
  const values = (policy.values ?? []).map((row, i) => (i === index ? { ...row, ...patch } : row));
  updatePolicy(policy.id, { values });
}

function removePolicyYear(index: number): void {
  const policy = selectedPermanent.value;
  if (!policy) return;
  const values = (policy.values ?? []).filter((_, i) => i !== index);
  updatePolicy(policy.id, { values: values.length > 0 ? values : undefined });
}

// --- Quotes ---
function addQuote(): void {
  const policy = selected.value;
  if (!policy) return;
  const existing = policy.quotes ?? [];
  const next: PolicyQuote = {
    deathBenefit: policy.deathBenefit,
    premium: policy.premium ?? 0,
  };
  updatePolicy(policy.id, { quotes: [...existing, next] });
}

function updateQuote(index: number, patch: Partial<PolicyQuote>): void {
  const policy = selected.value;
  if (!policy) return;
  const quotes = (policy.quotes ?? []).map((row, i) => (i === index ? { ...row, ...patch } : row));
  updatePolicy(policy.id, { quotes });
}

function removeQuote(index: number): void {
  const policy = selected.value;
  if (!policy) return;
  const quotes = (policy.quotes ?? []).filter((_, i) => i !== index);
  updatePolicy(policy.id, { quotes: quotes.length > 0 ? quotes : undefined });
}
</script>

<template>
  <div class="insurance-view">
    <PageHeader
      title="Insurance"
      subtitle="Term, whole life, and universal life policies (personal or corporate-owned)"
      guide="insurance"
    >
      <template #actions>
        <AddMenuButton label="Add policy" :items="POLICY_ADD_ITEMS" @select="addPolicyOfType" />
      </template>
    </PageHeader>

    <EntitySelector
      v-if="selectorItems.length > 0"
      :items="selectorItems"
      :selected-id="selected?.id ?? null"
      @select="(id) => (selectedId = id)"
    />

    <SectionCard
      v-if="selected"
      :title="selected.name || selected.id"
      :subtitle="`${policyTypeLabel(selected._type)} policy · ${ownerName(selected.ownerId)}`"
      accent="selected"
    >
      <template #actions>
        <button type="button" class="btn-danger" @click="removeSelected">
          <span class="icon icon-sm" aria-hidden="true">delete</span>
          <span>Delete</span>
        </button>
      </template>

      <div class="tabs-bar" role="tablist">
        <button
          type="button"
          role="tab"
          class="tab-btn"
          :class="{ active: activeTab === 'policy' }"
          :aria-selected="activeTab === 'policy'"
          @click="activeTab = 'policy'"
        >
          Policy
        </button>
        <button
          v-if="selected._type !== 'TERM'"
          type="button"
          role="tab"
          class="tab-btn"
          :class="{ active: activeTab === 'values' }"
          :aria-selected="activeTab === 'values'"
          @click="activeTab = 'values'"
        >
          Values by Year ({{ Count.format(selected.values?.length ?? 0) }})
        </button>
        <button
          type="button"
          role="tab"
          class="tab-btn"
          :class="{ active: activeTab === 'quotes' }"
          :aria-selected="activeTab === 'quotes'"
          @click="activeTab = 'quotes'"
        >
          Quotes ({{ Count.format(selected.quotes?.length ?? 0) }})
        </button>
      </div>

      <!-- TAB 1: POLICY -->
      <div v-if="activeTab === 'policy'" class="grid-3">
        <label class="field">
          <span class="field-label">Policy name</span>
          <input
            type="text"
            class="text-input"
            :value="selected.name ?? ''"
            @input="(e) => updatePolicy(selected!.id, { name: (e.target as HTMLInputElement).value })"
          />
        </label>
        <label class="field">
          <span class="field-label">Policy type</span>
          <select
            class="text-input"
            :value="selected._type"
            @change="(e) => changePolicyType(selected!, (e.target as HTMLSelectElement).value as Policy['_type'])"
          >
            <option value="TERM">Term</option>
            <option value="WHOLE_LIFE">Whole life</option>
            <option value="UNIVERSAL_LIFE">Universal life</option>
          </select>
        </label>
        <label class="field">
          <span class="field-label">Insured</span>
          <select
            class="text-input"
            :value="selected.insuredId"
            @change="(e) => updatePolicy(selected!.id, { insuredId: (e.target as HTMLSelectElement).value })"
          >
            <option v-for="p in taxpayers" :key="p.id" :value="p.id">
              {{ p.name || p.id }}
            </option>
          </select>
        </label>
        <label class="field">
          <span class="field-label">
            <span>Owner (pays premiums)</span>
            <span v-if="isCorporateId(selected.ownerId)" class="corp-pill">Corporate</span>
          </span>
          <select
            class="text-input"
            :value="selected.ownerId"
            @change="(e) => updatePolicy(selected!.id, { ownerId: (e.target as HTMLSelectElement).value })"
          >
            <option v-for="choice in ownerChoices" :key="choice.id" :value="choice.id">
              {{ choice.label }} ({{ choice.kind }})
            </option>
          </select>
        </label>
        <label class="field">
          <span class="field-label">
            <span>Beneficiary</span>
            <span v-if="isCorporateId(selected.beneficiaryId)" class="corp-pill">CDA eligible</span>
          </span>
          <select
            class="text-input"
            :value="selected.beneficiaryId ?? ''"
            @change="(e) => updatePolicy(selected!.id, { beneficiaryId: (e.target as HTMLSelectElement).value || undefined })"
          >
            <option value="">Same as owner</option>
            <option v-for="choice in beneficiaryChoices" :key="choice.id" :value="choice.id">
              {{ choice.label }} ({{ choice.kind }})
            </option>
          </select>
        </label>
        <label class="field">
          <span class="field-label">Death benefit</span>
          <MoneyInput
            :model-value="selected.deathBenefit"
            placeholder="$0"
            @update:model-value="(v) => updatePolicy(selected!.id, { deathBenefit: v ?? 0 })"
          />
        </label>
        <label class="field">
          <span class="field-label">Premium</span>
          <MoneyInput
            :model-value="selected.premium"
            placeholder="$0"
            @update:model-value="(v) => updatePolicy(selected!.id, { premium: v ?? undefined })"
          />
        </label>
        <label class="field">
          <span class="field-label">Frequency</span>
          <select
            class="text-input"
            :value="selected.premiumFrequency ?? 'YEARLY'"
            @change="(e) => updatePolicy(selected!.id, { premiumFrequency: (e.target as HTMLSelectElement).value })"
          >
            <option v-for="freq in frequencyOptions" :key="freq" :value="freq">
              {{ frequencyLabel(freq) }}
            </option>
          </select>
        </label>
        <label class="field">
          <span class="field-label">Start date</span>
          <input
            type="date"
            class="text-input tabular-nums"
            :value="selected.startDate"
            @input="(e) => updatePolicy(selected!.id, { startDate: (e.target as HTMLInputElement).value })"
          />
        </label>
        <label v-if="selected._type === 'TERM'" class="field">
          <span class="field-label">Term length (years)</span>
          <input
            type="number"
            min="1"
            step="1"
            class="text-input tabular-nums"
            :value="selected.termYears"
            @input="(e) => updatePolicy(selected!.id, { termYears: parseOptionalInt((e.target as HTMLInputElement).value) ?? 1 })"
          />
        </label>
        <label v-else class="field">
          <span class="field-label">Premium payment period (years)</span>
          <input
            type="number"
            min="1"
            step="1"
            class="text-input tabular-nums"
            placeholder="For life"
            :value="selected.premiumYears ?? ''"
            @input="(e) => updatePolicy(selected!.id, { premiumYears: parseOptionalInt((e.target as HTMLInputElement).value) })"
          />
        </label>
      </div>

      <!-- TAB 2: VALUES BY YEAR (PERMANENT POLICIES) -->
      <div v-else-if="activeTab === 'values' && selectedPermanent" class="sub-section">
        <div class="sub-header">
          <div class="sub-heading-wrap">
            <h3 class="sub-heading">
              <span>Policy year illustration values</span>
              <FormLineBadge label="ITA s. 148(9)" />
            </h3>
            <p class="sub-hint">
              Values at the end of each policy year (1 = first year from start date). Empty ACB falls back to the
              policy's ACB in Advanced.
            </p>
          </div>
          <button type="button" class="btn-secondary" @click="addPolicyYear">
            <span class="icon icon-sm" aria-hidden="true">add</span>
            <span>Add policy year</span>
          </button>
        </div>

        <div v-if="(selectedPermanent.values?.length ?? 0) > 0" class="table-wrap" tabindex="0">
          <table class="sub-table">
            <thead>
              <tr>
                <th>Policy year</th>
                <th class="num-col">Cash surrender value</th>
                <th class="num-col">Adjusted cost basis (ACB)</th>
                <th class="action-col"></th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(row, idx) in selectedPermanent.values" :key="`py-${idx}`">
                <td class="year-cell">
                  <input
                    type="number"
                    min="1"
                    step="1"
                    class="text-input tabular-nums"
                    aria-label="Years in force"
                    :value="row.yearsInForce"
                    @input="(e) => updatePolicyYear(idx, { yearsInForce: parseOptionalInt((e.target as HTMLInputElement).value) ?? 1 })"
                  />
                </td>
                <td class="money-cell">
                  <MoneyInput
                    :model-value="row.cashSurrenderValue"
                    placeholder="$0"
                    aria-label="Cash surrender value"
                    @update:model-value="(v) => updatePolicyYear(idx, { cashSurrenderValue: v ?? 0 })"
                  />
                </td>
                <td class="money-cell">
                  <MoneyInput
                    :model-value="row.adjustedCostBase"
                    placeholder="Policy ACB"
                    aria-label="Policy year ACB"
                    @update:model-value="(v) => updatePolicyYear(idx, { adjustedCostBase: v ?? undefined })"
                  />
                </td>
                <td class="action-col">
                  <button
                    type="button"
                    class="icon-btn danger"
                    title="Remove policy year"
                    aria-label="Remove policy year"
                    @click="removePolicyYear(idx)"
                  >
                    <span class="icon icon-sm" aria-hidden="true">delete</span>
                  </button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-else class="muted-note">
          No policy year illustration values entered yet. Without them, a corporate permanent policy carries no cash
          value at death.
        </p>
      </div>

      <!-- TAB 3: QUOTES -->
      <div v-else class="sub-section">
        <div class="sub-header">
          <div class="sub-heading-wrap">
            <h3 class="sub-heading">Alternative quotes for Optimize</h3>
            <p class="sub-hint">
              Broker quotes tested when optimizing coverage amounts. Leave empty to let Optimize estimate proportionally.
            </p>
          </div>
          <button type="button" class="btn-secondary" @click="addQuote">
            <span class="icon icon-sm" aria-hidden="true">add</span>
            <span>Add quote</span>
          </button>
        </div>

        <div v-if="(selected.quotes?.length ?? 0) > 0" class="table-wrap" tabindex="0">
          <table class="sub-table">
            <thead>
              <tr>
                <th class="num-col">Death benefit</th>
                <th class="num-col">Premium (per period)</th>
                <th class="action-col"></th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(q, idx) in selected.quotes" :key="`quote-${idx}`">
                <td class="money-cell">
                  <MoneyInput
                    :model-value="q.deathBenefit"
                    placeholder="$0"
                    aria-label="Quote death benefit"
                    @update:model-value="(v) => updateQuote(idx, { deathBenefit: v ?? 0 })"
                  />
                </td>
                <td class="money-cell">
                  <MoneyInput
                    :model-value="q.premium"
                    placeholder="$0"
                    aria-label="Quote premium"
                    @update:model-value="(v) => updateQuote(idx, { premium: v ?? 0 })"
                  />
                </td>
                <td class="action-col">
                  <button
                    type="button"
                    class="icon-btn danger"
                    title="Remove quote"
                    aria-label="Remove quote"
                    @click="removeQuote(idx)"
                  >
                    <span class="icon icon-sm" aria-hidden="true">delete</span>
                  </button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-else class="muted-note">No alternative quotes added yet.</p>
      </div>

      <AdvancedToggle label="Advanced" summary="Corporate CDA / ACB, FMV, claim payout days">
        <div class="adv-stack">
          <div class="grid-3">
            <label class="field">
              <span class="field-label">
                <span>Adjusted cost basis (ACB)</span>
                <FormLineBadge label="ITA s. 148(9)" />
              </span>
              <MoneyInput
                :model-value="selected.adjustedCostBase"
                placeholder="$0"
                @update:model-value="(v) => updatePolicy(selected!.id, { adjustedCostBase: v ?? undefined })"
              />
              <span class="field-hint">Corporate beneficiary credits death benefit less ACB to CDA</span>
            </label>
            <label class="field">
              <span class="field-label">
                <span>Fair market value (FMV)</span>
                <FormLineBadge label="ITA s. 70(5)(a)" />
              </span>
              <MoneyInput
                :model-value="selected.fairMarketValue"
                placeholder="Use CSV"
                @update:model-value="(v) => updatePolicy(selected!.id, { fairMarketValue: v ?? undefined })"
              />
              <span class="field-hint">Corporate policy FMV before holder death if insured is at arm's length</span>
            </label>
            <label class="field">
              <span class="field-label">Claim paid days after death</span>
              <input
                type="number"
                min="0"
                step="1"
                class="text-input tabular-nums"
                placeholder="0 (at death)"
                :value="selected.claimPaidDaysAfterDeath ?? ''"
                @input="(e) => updatePolicy(selected!.id, { claimPaidDaysAfterDeath: parseOptionalInt((e.target as HTMLInputElement).value) })"
              />
              <span class="field-hint">Delays benefit receipt and corporate CDA credit date</span>
            </label>
          </div>

          <div v-if="isCorporatePolicy" class="rule-panel">
            <div class="rule-panel-head">
              <span class="rule-title">Corporate ownership &amp; capital dividend account</span>
              <FormLineBadge label="ITA s. 89(1)(d)" />
            </div>
            <p class="rule-text">
              On the insured's death, a corporate policy is valued in shares at its cash surrender value
              (ITA s. 70(5.3)), and a corporate beneficiary credits the death benefit less ACB to its CDA when the
              claim is received.
            </p>
          </div>
        </div>
      </AdvancedToggle>
    </SectionCard>

    <SectionCard v-else title="No policies yet" subtitle="Add a personal or corporate-owned policy">
      <AddMenuButton label="Add policy" :items="POLICY_ADD_ITEMS" @select="addPolicyOfType" />
    </SectionCard>
  </div>
</template>

<style scoped>
.tabs-bar {
  display: flex;
  gap: 4px;
  border-bottom: 1px solid var(--color-border);
  margin: -6px 0 18px;
}

.tab-btn {
  padding: 8px 12px;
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

.sub-section,
.adv-stack {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.sub-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.sub-heading-wrap {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.sub-heading {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.sub-hint {
  margin: 0;
  font-size: 12px;
  color: var(--color-muted);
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
}

.field-label {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 500;
}

.field-hint {
  font-size: 12px;
  color: var(--color-muted);
}

.corp-pill {
  display: inline-flex;
  padding: 1px 6px;
  border-radius: var(--radius-full);
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
  font-size: 11px;
  font-weight: 500;
}

.table-wrap {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  overflow-x: auto;
}

.sub-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.sub-table th,
.sub-table td {
  padding: 8px 10px;
  border-bottom: 1px solid var(--color-border);
  text-align: left;
  vertical-align: middle;
}

.sub-table tbody tr:last-child td {
  border-bottom: none;
}

.sub-table th {
  background: var(--color-surface-subtle);
  font-size: 12px;
  font-weight: 500;
  color: var(--color-on-surface-variant);
}

.num-col {
  text-align: right;
}

.action-col {
  width: 44px;
  text-align: right;
}

.year-cell {
  width: 120px;
}

.money-cell {
  min-width: 160px;
}

.rule-panel {
  border: 1px solid var(--color-border);
  border-radius: 6px;
  padding: 12px 14px;
  background: var(--color-surface);
}

.rule-panel-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}

.rule-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.rule-text {
  margin: 0;
  font-size: 13px;
  line-height: 1.45;
  color: var(--color-on-surface-variant);
}

.muted-note {
  margin: 0;
  font-size: 13px;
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

</style>
