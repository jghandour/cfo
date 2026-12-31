<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import PageHeader from '@/components/ui/PageHeader.vue';
import AddMenuButton, { type AddMenuItem } from '@/components/ui/AddMenuButton.vue';
import EntitySelector, { type EntityCardItem } from '@/components/ui/EntitySelector.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import RateInput from '@/components/ui/RateInput.vue';
import AdvancedToggle from '@/components/ui/AdvancedToggle.vue';
import FormLineBadge from '@/components/ui/FormLineBadge.vue';
import { Count, Day, enumLabel } from '@/lib/format';
import { currentPlan, planVersion } from '@/stores/planStore';
import type { components } from '@/api/schema';

type Trust = components['schemas']['Trust'];
type Beneficiary = components['schemas']['Trust.Beneficiary'];
type TrustTransfer = components['schemas']['Trust.Transfer'];
type Contribution = components['schemas']['Contribution'];
type GiftContribution = components['schemas']['GiftContribution'];
type LoanContribution = components['schemas']['LoanContribution'];
type TrustAllocation = components['schemas']['TrustAllocation'];
type ShareEntry = components['schemas']['SharesAllocation.Share'];
type Rollout = components['schemas']['Rollout'];
type RolloutDistribution = components['schemas']['Rollout.Distribution'];
type TrustOpening = components['schemas']['Trust.Opening'];
type DividendsOnTheShares = components['schemas']['Trust.DividendsOnTheShares'];
type InstalmentBases = components['schemas']['InstalmentBases'];
type SummaryHoldings = components['schemas']['SummaryHoldings'];
type Taxpayer = components['schemas']['Taxpayer'];
type Dependant = components['schemas']['Dependant'];
type Corporation = components['schemas']['Corporation'];
type OutsidePerson = components['schemas']['OutsidePerson'];

type TrustTab = 'basics' | 'transfers' | 'distributions' | 'tax';

const selectedId = ref<string | null>(null);
const activeTab = ref<TrustTab>('basics');

watch(planVersion, () => {
  selectedId.value = null;
  activeTab.value = 'basics';
});

const trusts = computed<Trust[]>(() => currentPlan.value.trusts ?? []);
const taxpayers = computed<Taxpayer[]>(() =>
  (currentPlan.value.people ?? []).filter((p): p is Taxpayer => p._type === 'TAXPAYER'),
);
const dependants = computed<Dependant[]>(() =>
  (currentPlan.value.people ?? []).filter((p): p is Dependant => p._type === 'DEPENDANT'),
);
const outsidePeople = computed<OutsidePerson[]>(() => currentPlan.value.outsidePeople ?? []);
const corporations = computed<Corporation[]>(() => currentPlan.value.corporations ?? []);
const accounts = computed(() => currentPlan.value.accounts ?? []);

const beneficiaryChoices = computed(() => [
  ...taxpayers.value.map((p) => ({ id: p.id, label: p.name || p.id, kind: 'Person' })),
  ...dependants.value.map((d) => ({ id: d.id, label: d.name || d.id, kind: 'Dependant' })),
  ...corporations.value.map((c) => ({ id: c.id, label: c.name || c.id, kind: 'Corporation' })),
]);

const rolloutRecipientChoices = computed(() => [
  ...taxpayers.value.map((p) => ({ id: p.id, label: p.name || p.id })),
  ...dependants.value.map((d) => ({ id: d.id, label: d.name || d.id })),
]);

const trusteeChoices = computed(() => [
  ...taxpayers.value.map((p) => ({ id: p.id, label: p.name || p.id })),
  ...dependants.value.map((d) => ({ id: d.id, label: d.name || d.id })),
  ...outsidePeople.value.map((o) => ({ id: o.id, label: `${o.id} (outside)` })),
]);

const successorTrusteeChoices = computed(() => {
  const active = selected.value?.trusteeIds ?? [];
  return trusteeChoices.value.filter((c) => !active.includes(c.id));
});

const selectorItems = computed<EntityCardItem[]>(() =>
  trusts.value.map((t) => ({
    id: t.id,
    title: t.name || t.id,
    subtitle: `${trustTypeLabel(t.trustType)} · Created ${Day.format(t.created)}`,
    badge: t.beneficiaries?.length ? `${Count.format(t.beneficiaries.length)} benef.` : undefined,
  })),
);

const selected = computed<Trust | null>(() => {
  if (!trusts.value.length) return null;
  return trusts.value.find((t) => t.id === selectedId.value) ?? trusts.value[0] ?? null;
});

const incomeBeneficiaryChoices = computed(() => {
  const trust = selected.value;
  const listed = (trust?.beneficiaries ?? []).filter((b) => b.income !== false);
  if (listed.length > 0) {
    return listed.map((b) => ({
      id: b.beneficiaryId,
      label: entityLabel(b.beneficiaryId),
    }));
  }
  return beneficiaryChoices.value.map((c) => ({ id: c.id, label: c.label }));
});

const amtEntries = computed<[string, number][]>(() => {
  const map = selected.value?.opening?.minimumTaxCarryover;
  if (!map) return [];
  return Object.entries(map);
});

const summaryHoldings = computed<SummaryHoldings | null>(() => {
  const holdings = selected.value?.holdings;
  if (!holdings || holdings._type !== 'SUMMARY') return null;
  return holdings;
});

const listedHoldingsCount = computed<number | null>(() => {
  const holdings = selected.value?.holdings;
  if (!holdings || holdings._type !== 'LISTED') return null;
  return holdings.investments?.length ?? 0;
});

const isDeemedAtDeathTrust = computed(() => {
  const type = selected.value?.trustType;
  return type === 'ALTER_EGO_TRUST' || type === 'JOINT_SPOUSAL_OR_COMMON_LAW_PARTNER_TRUST';
});

const TRUST_TYPE_LABELS: Record<string, string> = {
  INTER_VIVOS_TRUST: 'Discretionary family trust',
  ALTER_EGO_TRUST: 'Alter ego trust',
  JOINT_SPOUSAL_OR_COMMON_LAW_PARTNER_TRUST: 'Joint partner trust',
};

function trustTypeLabel(type: Trust['trustType']): string {
  return enumLabel(type ?? 'INTER_VIVOS_TRUST', TRUST_TYPE_LABELS);
}

const TRUST_ADD_ITEMS: readonly AddMenuItem[] = [
  {
    id: 'INTER_VIVOS_TRUST',
    label: 'Discretionary family trust',
    description: 'Inter vivos trust (T3)',
    icon: 'diversity_3',
  },
  {
    id: 'ALTER_EGO_TRUST',
    label: 'Alter ego trust',
    description: 'Single settlor age 65+ (ITA s. 73(1.01))',
    icon: 'person',
  },
  {
    id: 'JOINT_SPOUSAL_OR_COMMON_LAW_PARTNER_TRUST',
    label: 'Joint partner trust',
    description: 'Couple age 65+ (ITA s. 73(1.01))',
    icon: 'group',
  },
];

const CONTRIBUTION_ADD_ITEMS: readonly AddMenuItem[] = [
  {
    id: 'GIFT',
    label: 'Gift',
    description: 'Capital gift to the trust',
    icon: 'redeem',
  },
  {
    id: 'LOAN',
    label: 'Prescribed-rate loan',
    description: 'ITA s. 74.3 / s. 74.5 loan',
    icon: 'handshake',
  },
];

const beneficiaryAddItems = computed<AddMenuItem[]>(() => {
  const existing = new Set((selected.value?.beneficiaries ?? []).map((b) => b.beneficiaryId));
  return beneficiaryChoices.value.map((c) => ({
    id: c.id,
    label: c.label,
    group: c.kind,
    disabled: existing.has(c.id),
  }));
});

function entityLabel(id: string): string {
  const found = beneficiaryChoices.value.find((c) => c.id === id);
  return found ? found.label : id;
}

function addTrustOfType(typeId: string): void {
  const trustType = typeId as NonNullable<Trust['trustType']>;
  const idx = trusts.value.length + 1;
  const baseName =
    trustType === 'ALTER_EGO_TRUST'
      ? 'Alter Ego Trust'
      : trustType === 'JOINT_SPOUSAL_OR_COMMON_LAW_PARTNER_TRUST'
        ? 'Joint Partner Trust'
        : 'Family Trust';
  const next: Trust = {
    id: `trust-${idx}`,
    name: idx === 1 ? baseName : `${baseName} ${idx}`,
    trustType,
    created: currentPlan.value.startDate ?? '2026-01-01',
    beneficiaries: [],
  };
  currentPlan.value = { ...currentPlan.value, trusts: [...trusts.value, next] };
  selectedId.value = next.id;
}

function updateTrust(id: string, patch: Partial<Trust>): void {
  currentPlan.value = {
    ...currentPlan.value,
    trusts: trusts.value.map((t) => (t.id === id ? { ...t, ...patch } : t)),
  };
}

function removeSelected(): void {
  if (!selected.value) return;
  currentPlan.value = {
    ...currentPlan.value,
    trusts: trusts.value.filter((t) => t.id !== selected.value!.id),
  };
  selectedId.value = null;
}

function toggleId(current: readonly string[] | undefined, id: string, checked: boolean): string[] {
  const list = [...(current ?? [])];
  if (checked) {
    return list.includes(id) ? list : [...list, id];
  }
  return list.filter((item) => item !== id);
}

function updateTrusteeIds(id: string, checked: boolean): void {
  const trust = selected.value;
  if (!trust) return;
  const trusteeIds = toggleId(trust.trusteeIds, id, checked);
  const newTrusteeIds = (trust.newTrusteeIds ?? []).filter((item) => !trusteeIds.includes(item));
  updateTrust(trust.id, {
    trusteeIds: trusteeIds.length > 0 ? trusteeIds : undefined,
    newTrusteeIds: newTrusteeIds.length > 0 ? newTrusteeIds : undefined,
  });
}

function updateNewTrusteeIds(id: string, checked: boolean): void {
  const trust = selected.value;
  if (!trust) return;
  const newTrusteeIds = toggleId(trust.newTrusteeIds, id, checked);
  updateTrust(trust.id, {
    newTrusteeIds: newTrusteeIds.length > 0 ? newTrusteeIds : undefined,
  });
}

// --- Beneficiaries ---
function addBeneficiary(beneficiaryId?: string): void {
  const trust = selected.value;
  if (!trust) return;
  const existing = trust.beneficiaries ?? [];
  const unused = beneficiaryChoices.value.find((c) => !existing.some((b) => b.beneficiaryId === c.id));
  const next: Beneficiary = {
    beneficiaryId: beneficiaryId ?? unused?.id ?? beneficiaryChoices.value[0]?.id ?? '',
    income: true,
    capital: true,
  };
  updateTrust(trust.id, { beneficiaries: [...existing, next] });
}

function updateBeneficiary(index: number, patch: Partial<Beneficiary>): void {
  const trust = selected.value;
  if (!trust) return;
  const list = (trust.beneficiaries ?? []).map((b, i) => (i === index ? { ...b, ...patch } : b));
  updateTrust(trust.id, { beneficiaries: list });
}

function removeBeneficiary(index: number): void {
  const trust = selected.value;
  if (!trust) return;
  const list = (trust.beneficiaries ?? []).filter((_, i) => i !== index);
  updateTrust(trust.id, { beneficiaries: list.length > 0 ? list : undefined });
}

// --- Transfers ---
function addTransfer(): void {
  const trust = selected.value;
  if (!trust) return;
  const existing = trust.transfers ?? [];
  const next: TrustTransfer = {
    fromAccountId: accounts.value[0]?.id ?? '',
  };
  updateTrust(trust.id, { transfers: [...existing, next] });
}

function updateTransfer(index: number, patch: Partial<TrustTransfer>): void {
  const trust = selected.value;
  if (!trust) return;
  const list = (trust.transfers ?? []).map((tr, i) => (i === index ? { ...tr, ...patch } : tr));
  updateTrust(trust.id, { transfers: list });
}

function removeTransfer(index: number): void {
  const trust = selected.value;
  if (!trust) return;
  const list = (trust.transfers ?? []).filter((_, i) => i !== index);
  updateTrust(trust.id, { transfers: list.length > 0 ? list : undefined });
}

function onAddContribution(kind: string): void {
  if (kind === 'GIFT') addGift();
  else if (kind === 'LOAN') addLoan();
}

// --- Contributions ---
function addGift(): void {
  const trust = selected.value;
  if (!trust) return;
  const existing = trust.contributions ?? [];
  const idx = existing.length + 1;
  const next: GiftContribution = {
    _type: 'GIFT',
    id: `gift-${idx}`,
    corporationId: corporations.value[0]?.id ?? '',
    date: trust.created,
    amount: 0,
  };
  updateTrust(trust.id, { contributions: [...existing, next] });
}

function addLoan(): void {
  const trust = selected.value;
  if (!trust) return;
  const existing = trust.contributions ?? [];
  const idx = existing.length + 1;
  const next: LoanContribution = {
    _type: 'LOAN',
    id: `loan-${idx}`,
    corporationId: corporations.value[0]?.id ?? '',
    date: trust.created,
    amount: 0,
    interestRate: 0,
    interestPaid: true,
    mainReasons: true,
  };
  updateTrust(trust.id, { contributions: [...existing, next] });
}

function updateContribution(index: number, next: Contribution): void {
  const trust = selected.value;
  if (!trust) return;
  const list = (trust.contributions ?? []).map((c, i) => (i === index ? next : c));
  updateTrust(trust.id, { contributions: list });
}

function changeContributionType(index: number, type: Contribution['_type']): void {
  const trust = selected.value;
  if (!trust) return;
  const current = trust.contributions?.[index];
  if (!current || current._type === type) return;
  const base = {
    id: current.id,
    contributorId: current.contributorId,
    corporationId: current.corporationId,
    date: current.date,
    amount: current.amount,
  };
  const next: Contribution =
    type === 'GIFT'
      ? { _type: 'GIFT', ...base }
      : { _type: 'LOAN', ...base, interestRate: 0, interestPaid: true, mainReasons: true };
  updateContribution(index, next);
}

function removeContribution(index: number): void {
  const trust = selected.value;
  if (!trust) return;
  const list = (trust.contributions ?? []).filter((_, i) => i !== index);
  updateTrust(trust.id, { contributions: list.length > 0 ? list : undefined });
}

// --- Holdings (Summary) ---
function updateSummaryHoldings(patch: Partial<SummaryHoldings>): void {
  const trust = selected.value;
  if (!trust) return;
  if (trust.holdings?._type === 'LISTED') return;
  const base: SummaryHoldings = trust.holdings?._type === 'SUMMARY' ? trust.holdings : { _type: 'SUMMARY' };
  updateTrust(trust.id, { holdings: { ...base, ...patch } });
}

// --- Income allocation / distributions ---
function setAllocationType(type: TrustAllocation['_type']): void {
  const trust = selected.value;
  if (!trust) return;
  if (type === 'EQUAL') {
    updateTrust(trust.id, { allocation: { _type: 'EQUAL' } });
  } else if (type === 'KEEP') {
    updateTrust(trust.id, { allocation: { _type: 'KEEP' } });
  } else {
    const existing = trust.allocation?._type === 'SHARES' ? (trust.allocation.shares ?? []) : [];
    updateTrust(trust.id, { allocation: { _type: 'SHARES', shares: existing } });
  }
}

function addAllocationShare(): void {
  const trust = selected.value;
  if (!trust || trust.allocation?._type !== 'SHARES') return;
  const existing = trust.allocation.shares ?? [];
  const unused = incomeBeneficiaryChoices.value.find((c) => !existing.some((s) => s.beneficiaryId === c.id));
  const next: ShareEntry = {
    beneficiaryId: unused?.id ?? incomeBeneficiaryChoices.value[0]?.id ?? '',
    share: 0,
  };
  updateTrust(trust.id, { allocation: { _type: 'SHARES', shares: [...existing, next] } });
}

function updateAllocationShare(index: number, patch: Partial<ShareEntry>): void {
  const trust = selected.value;
  if (!trust || trust.allocation?._type !== 'SHARES') return;
  const shares = (trust.allocation.shares ?? []).map((s, i) => (i === index ? { ...s, ...patch } : s));
  updateTrust(trust.id, { allocation: { _type: 'SHARES', shares } });
}

function removeAllocationShare(index: number): void {
  const trust = selected.value;
  if (!trust || trust.allocation?._type !== 'SHARES') return;
  const shares = (trust.allocation.shares ?? []).filter((_, i) => i !== index);
  updateTrust(trust.id, { allocation: { _type: 'SHARES', shares } });
}

// --- Rollout distributions ---
function enableRollout(): void {
  const trust = selected.value;
  if (!trust) return;
  updateTrust(trust.id, {
    rollout: {
      date: currentPlan.value.startDate ?? trust.created,
      distributions: [],
    },
  });
}

function clearRollout(): void {
  const trust = selected.value;
  if (!trust) return;
  updateTrust(trust.id, { rollout: undefined });
}

function updateRollout(patch: Partial<Rollout>): void {
  const trust = selected.value;
  if (!trust || !trust.rollout) return;
  updateTrust(trust.id, { rollout: { ...trust.rollout, ...patch } });
}

function addRolloutDistribution(): void {
  const trust = selected.value;
  if (!trust || !trust.rollout) return;
  const existing = trust.rollout.distributions ?? [];
  const unused = rolloutRecipientChoices.value.find((c) => !existing.some((d) => d.personId === c.id));
  const next: RolloutDistribution = {
    personId: unused?.id ?? rolloutRecipientChoices.value[0]?.id ?? '',
    share: 0,
  };
  updateRollout({ distributions: [...existing, next] });
}

function updateRolloutDistribution(index: number, patch: Partial<RolloutDistribution>): void {
  const trust = selected.value;
  if (!trust || !trust.rollout) return;
  const distributions = (trust.rollout.distributions ?? []).map((d, i) =>
    i === index ? { ...d, ...patch } : d,
  );
  updateRollout({ distributions });
}

function removeRolloutDistribution(index: number): void {
  const trust = selected.value;
  if (!trust || !trust.rollout) return;
  const distributions = (trust.rollout.distributions ?? []).filter((_, i) => i !== index);
  updateRollout({ distributions });
}

// --- Opening T3 ---
function updateOpening(patch: Partial<TrustOpening>): void {
  const trust = selected.value;
  if (!trust) return;
  updateTrust(trust.id, { opening: { ...(trust.opening ?? {}), ...patch } });
}

function updateInstalmentBase(
  field: 'instalmentBases' | 'instalmentBasesYearBefore',
  part: keyof InstalmentBases,
  value: number | null,
): void {
  const trust = selected.value;
  if (!trust) return;
  const current = trust.opening?.[field] ?? {};
  updateOpening({ [field]: { ...current, [part]: value ?? undefined } });
}

function addAmtCarryover(): void {
  const trust = selected.value;
  if (!trust) return;
  const existing = { ...(trust.opening?.minimumTaxCarryover ?? {}) };
  const year = (currentPlan.value.startDate ?? trust.created).slice(0, 4) || '2025';
  const key = existing[year] === undefined ? year : `${year}-${Object.keys(existing).length}`;
  existing[key] = 0;
  updateOpening({ minimumTaxCarryover: existing });
}

function updateAmtYear(oldYear: string, newYear: string): void {
  const trust = selected.value;
  if (!trust || !newYear.trim()) return;
  const next: Record<string, number> = {};
  for (const [k, v] of Object.entries(trust.opening?.minimumTaxCarryover ?? {})) {
    next[k === oldYear ? newYear.trim() : k] = v;
  }
  updateOpening({ minimumTaxCarryover: next });
}

function updateAmtAmount(year: string, amount: number | null): void {
  const trust = selected.value;
  if (!trust) return;
  const next = { ...(trust.opening?.minimumTaxCarryover ?? {}), [year]: amount ?? 0 };
  updateOpening({ minimumTaxCarryover: next });
}

function removeAmtCarryover(year: string): void {
  const trust = selected.value;
  if (!trust) return;
  const next = { ...(trust.opening?.minimumTaxCarryover ?? {}) };
  delete next[year];
  updateOpening({
    minimumTaxCarryover: Object.keys(next).length > 0 ? next : undefined,
  });
}

function addDividendsOnShares(): void {
  const trust = selected.value;
  if (!trust) return;
  const existing = trust.opening?.dividendsOnTheShares ?? [];
  const next: DividendsOnTheShares = {
    corporationId: corporations.value[0]?.id ?? '',
  };
  updateOpening({ dividendsOnTheShares: [...existing, next] });
}

function updateDividendsOnShares(index: number, patch: Partial<DividendsOnTheShares>): void {
  const trust = selected.value;
  if (!trust) return;
  const list = (trust.opening?.dividendsOnTheShares ?? []).map((row, i) =>
    i === index ? { ...row, ...patch } : row,
  );
  updateOpening({ dividendsOnTheShares: list });
}

function removeDividendsOnShares(index: number): void {
  const trust = selected.value;
  if (!trust) return;
  const list = (trust.opening?.dividendsOnTheShares ?? []).filter((_, i) => i !== index);
  updateOpening({ dividendsOnTheShares: list.length > 0 ? list : undefined });
}
</script>

<template>
  <div class="trusts-view">
    <PageHeader
      title="Trusts"
      subtitle="Family trusts, alter ego trusts, and joint partner trusts"
      guide="trust"
    >
      <template #actions>
        <AddMenuButton label="Add trust" :items="TRUST_ADD_ITEMS" @select="addTrustOfType" />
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
      :subtitle="trustTypeLabel(selected.trustType)"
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
          :class="{ active: activeTab === 'basics' }"
          :aria-selected="activeTab === 'basics'"
          @click="activeTab = 'basics'"
        >
          Basics &amp; Beneficiaries
        </button>
        <button
          type="button"
          role="tab"
          class="tab-btn"
          :class="{ active: activeTab === 'transfers' }"
          :aria-selected="activeTab === 'transfers'"
          @click="activeTab = 'transfers'"
        >
          Transfers &amp; Contributions
        </button>
        <button
          type="button"
          role="tab"
          class="tab-btn"
          :class="{ active: activeTab === 'distributions' }"
          :aria-selected="activeTab === 'distributions'"
          @click="activeTab = 'distributions'"
        >
          Distributions &amp; Rollout
        </button>
        <button
          type="button"
          role="tab"
          class="tab-btn"
          :class="{ active: activeTab === 'tax' }"
          :aria-selected="activeTab === 'tax'"
          @click="activeTab = 'tax'"
        >
          Tax &amp; Opening
        </button>
      </div>

      <!-- TAB 1: BASICS & BENEFICIARIES -->
      <div v-if="activeTab === 'basics'" class="tab-stack">
        <div class="grid-4">
          <label class="field">
            <span class="field-label">Trust name</span>
            <input
              type="text"
              class="text-input"
              :value="selected.name ?? ''"
              @input="(e) => updateTrust(selected!.id, { name: (e.target as HTMLInputElement).value })"
            />
          </label>
          <label class="field">
            <span class="field-label">Trust type</span>
            <select
              class="text-input"
              :value="selected.trustType ?? 'INTER_VIVOS_TRUST'"
              @change="(e) => updateTrust(selected!.id, { trustType: (e.target as HTMLSelectElement).value as Trust['trustType'] })"
            >
              <option value="INTER_VIVOS_TRUST">Discretionary family trust</option>
              <option value="ALTER_EGO_TRUST">Alter ego trust</option>
              <option value="JOINT_SPOUSAL_OR_COMMON_LAW_PARTNER_TRUST">Joint partner trust</option>
            </select>
          </label>
          <label class="field">
            <span class="field-label">
              <span>Created date</span>
              <FormLineBadge label="T3" />
            </span>
            <input
              type="date"
              class="text-input tabular-nums"
              :value="selected.created"
              @input="(e) => updateTrust(selected!.id, { created: (e.target as HTMLInputElement).value })"
            />
          </label>
          <label class="field">
            <span class="field-label">Settlor</span>
            <select
              class="text-input"
              :value="selected.settlorId ?? ''"
              @change="(e) => updateTrust(selected!.id, { settlorId: (e.target as HTMLSelectElement).value || undefined })"
            >
              <option value="">None</option>
              <option v-for="p in taxpayers" :key="p.id" :value="p.id">
                {{ p.name || p.id }}
              </option>
            </select>
          </label>
        </div>

        <div class="sub-section">
          <div class="sub-header">
            <h3 class="sub-heading">Beneficiaries</h3>
            <AddMenuButton
              variant="secondary"
              size="sm"
              label="Add beneficiary"
              :items="beneficiaryAddItems"
              @select="addBeneficiary"
            />
          </div>
          <div v-if="(selected.beneficiaries?.length ?? 0) > 0" class="table-wrap" tabindex="0">
            <table class="sub-table">
              <thead>
                <tr>
                  <th>Beneficiary</th>
                  <th class="center-col">Income</th>
                  <th class="center-col">Capital</th>
                  <th class="num-col">Interest value (%)</th>
                  <th class="action-col"></th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="(b, idx) in selected.beneficiaries" :key="`benef-${idx}`">
                  <td>
                    <select
                      class="text-input"
                      aria-label="Beneficiary"
                      :value="b.beneficiaryId"
                      @change="(e) => updateBeneficiary(idx, { beneficiaryId: (e.target as HTMLSelectElement).value })"
                    >
                      <option value="" disabled>Select beneficiary</option>
                      <option v-for="choice in beneficiaryChoices" :key="choice.id" :value="choice.id">
                        {{ choice.label }} ({{ choice.kind }})
                      </option>
                    </select>
                  </td>
                  <td class="center-col">
                    <input
                      type="checkbox"
                      aria-label="Income interest"
                      :checked="b.income !== false"
                      @change="(e) => updateBeneficiary(idx, { income: (e.target as HTMLInputElement).checked })"
                    />
                  </td>
                  <td class="center-col">
                    <input
                      type="checkbox"
                      aria-label="Capital interest"
                      :checked="b.capital !== false"
                      @change="(e) => updateBeneficiary(idx, { capital: (e.target as HTMLInputElement).checked })"
                    />
                  </td>
                  <td class="rate-cell">
                    <RateInput
                      :model-value="b.interestValue"
                      placeholder="100"
                      aria-label="Interest value share"
                      @update:model-value="(v) => updateBeneficiary(idx, { interestValue: v ?? undefined })"
                    />
                  </td>
                  <td class="action-col">
                    <button
                      type="button"
                      class="icon-btn danger"
                      title="Remove beneficiary"
                      aria-label="Remove beneficiary"
                      @click="removeBeneficiary(idx)"
                    >
                      <span class="icon icon-sm" aria-hidden="true">delete</span>
                    </button>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <p v-else class="muted-note">No beneficiaries added yet.</p>
        </div>

        <AdvancedToggle label="Advanced" summary="21-year deemed disposition, ITA s. 74.4, trustees">
          <div class="adv-stack">
            <div class="rule-panel">
              <div class="rule-panel-head">
                <span class="rule-title">21-year deemed disposition rule</span>
                <FormLineBadge label="ITA s. 104(4)" />
              </div>
              <p class="rule-text">
                Created: <strong class="tabular-nums">{{ Day.format(selected.created) }}</strong>.
                <template v-if="isDeemedAtDeathTrust">
                  For an alter ego or joint partner trust, the deemed disposition occurs at the end of the settlor's
                  (or surviving spouse's) death, and the 21-year cycle counts from that death.
                </template>
                <template v-else>
                  For an inter vivos family trust, the 21-year deemed disposition occurs 21 years after the creation
                  date and every 21 years thereafter, unless shares are rolled out earlier on the Distributions &amp;
                  Rollout tab.
                </template>
              </p>
            </div>

            <label class="check-field">
              <input
                type="checkbox"
                :checked="Boolean(selected.designatedPersonsExcluded)"
                @change="(e) => updateTrust(selected!.id, { designatedPersonsExcluded: (e.target as HTMLInputElement).checked })"
              />
              <span>Designated persons excluded</span>
              <FormLineBadge label="ITA s. 74.4(4)(b)" />
            </label>

            <div class="grid-2">
              <fieldset class="check-group">
                <legend class="field-label">
                  <span>Trustees</span>
                  <FormLineBadge label="ITA s. 104(1)" />
                </legend>
                <div v-if="trusteeChoices.length > 0" class="check-list">
                  <label v-for="choice in trusteeChoices" :key="`tr-${choice.id}`" class="check-field">
                    <input
                      type="checkbox"
                      :checked="(selected.trusteeIds ?? []).includes(choice.id)"
                      @change="(e) => updateTrusteeIds(choice.id, (e.target as HTMLInputElement).checked)"
                    />
                    <span>{{ choice.label }}</span>
                  </label>
                </div>
                <p v-else class="muted-note">Add people or outside people in Household first.</p>
              </fieldset>

              <fieldset class="check-group">
                <legend class="field-label">
                  <span>Successor trustees</span>
                  <FormLineBadge label="ITA s. 104(1)" />
                </legend>
                <div v-if="successorTrusteeChoices.length > 0" class="check-list">
                  <label
                    v-for="choice in successorTrusteeChoices"
                    :key="`ntr-${choice.id}`"
                    class="check-field"
                  >
                    <input
                      type="checkbox"
                      :checked="(selected.newTrusteeIds ?? []).includes(choice.id)"
                      @change="(e) => updateNewTrusteeIds(choice.id, (e.target as HTMLInputElement).checked)"
                    />
                    <span>{{ choice.label }}</span>
                  </label>
                </div>
                <p v-else class="muted-note">No eligible successor trustees.</p>
              </fieldset>
            </div>
          </div>
        </AdvancedToggle>
      </div>

      <!-- TAB 2: TRANSFERS & CONTRIBUTIONS -->
      <div v-else-if="activeTab === 'transfers'" class="tab-stack">
        <div class="sub-section">
          <div class="sub-header">
            <h3 class="sub-heading">Account transfers</h3>
            <button type="button" class="btn-secondary" @click="addTransfer">
              <span class="icon icon-sm" aria-hidden="true">add</span>
              <span>Add transfer</span>
            </button>
          </div>
          <div v-if="(selected.transfers?.length ?? 0) > 0" class="table-wrap" tabindex="0">
            <table class="sub-table">
              <thead>
                <tr>
                  <th>From account</th>
                  <th>Date</th>
                  <th class="num-col">Amount</th>
                  <th class="action-col"></th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="(tr, idx) in selected.transfers" :key="`transfer-${idx}`">
                  <td>
                    <select
                      class="text-input"
                      aria-label="From account"
                      :value="tr.fromAccountId"
                      @change="(e) => updateTransfer(idx, { fromAccountId: (e.target as HTMLSelectElement).value })"
                    >
                      <option value="" disabled>Select account</option>
                      <option v-for="acc in accounts" :key="acc.id" :value="acc.id">
                        {{ acc.name || acc.id }}
                      </option>
                    </select>
                  </td>
                  <td>
                    <input
                      type="date"
                      class="text-input tabular-nums"
                      aria-label="Transfer date"
                      :value="tr.date ?? ''"
                      @input="(e) => updateTransfer(idx, { date: (e.target as HTMLInputElement).value || undefined })"
                    />
                  </td>
                  <td class="money-cell">
                    <MoneyInput
                      :model-value="tr.amount"
                      placeholder="Full balance"
                      aria-label="Transfer amount"
                      @update:model-value="(v) => updateTransfer(idx, { amount: v ?? undefined })"
                    />
                  </td>
                  <td class="action-col">
                    <button
                      type="button"
                      class="icon-btn danger"
                      title="Remove transfer"
                      aria-label="Remove transfer"
                      @click="removeTransfer(idx)"
                    >
                      <span class="icon icon-sm" aria-hidden="true">delete</span>
                    </button>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <p v-else class="muted-note">No account transfers configured. Empty date uses trust creation date.</p>
        </div>

        <div class="sub-section">
          <div class="sub-header">
            <h3 class="sub-heading">
              <span>Contributions (gifts &amp; prescribed-rate loans)</span>
              <FormLineBadge label="ITA s. 74.3" />
            </h3>
            <AddMenuButton
              variant="secondary"
              size="sm"
              label="Add contribution"
              :items="CONTRIBUTION_ADD_ITEMS"
              @select="onAddContribution"
            />
          </div>

          <div v-if="(selected.contributions?.length ?? 0) > 0" class="table-wrap" tabindex="0">
            <table class="sub-table">
              <thead>
                <tr>
                  <th>Kind</th>
                  <th>ID</th>
                  <th>Contributor</th>
                  <th>Corporation</th>
                  <th>Date</th>
                  <th class="num-col">Amount</th>
                  <th class="num-col">Interest rate</th>
                  <th class="action-col"></th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="(c, idx) in selected.contributions" :key="`contrib-${idx}`">
                  <td>
                    <select
                      class="text-input compact-select"
                      aria-label="Contribution kind"
                      :value="c._type"
                      @change="(e) => changeContributionType(idx, (e.target as HTMLSelectElement).value as Contribution['_type'])"
                    >
                      <option value="GIFT">Gift</option>
                      <option value="LOAN">Loan</option>
                    </select>
                  </td>
                  <td>
                    <input
                      type="text"
                      class="text-input id-input"
                      aria-label="Contribution ID"
                      :value="c.id"
                      @input="(e) => updateContribution(idx, { ...c, id: (e.target as HTMLInputElement).value })"
                    />
                  </td>
                  <td>
                    <select
                      class="text-input"
                      aria-label="Contributor"
                      :value="c.contributorId ?? ''"
                      @change="(e) => updateContribution(idx, { ...c, contributorId: (e.target as HTMLSelectElement).value || undefined })"
                    >
                      <option value="">Outside contributor</option>
                      <option v-for="p in taxpayers" :key="p.id" :value="p.id">
                        {{ p.name || p.id }}
                      </option>
                    </select>
                  </td>
                  <td>
                    <select
                      class="text-input"
                      aria-label="Corporation"
                      :value="c.corporationId"
                      @change="(e) => updateContribution(idx, { ...c, corporationId: (e.target as HTMLSelectElement).value })"
                    >
                      <option value="" disabled>Select corp</option>
                      <option v-for="corp in corporations" :key="corp.id" :value="corp.id">
                        {{ corp.name || corp.id }}
                      </option>
                    </select>
                  </td>
                  <td>
                    <input
                      type="date"
                      class="text-input tabular-nums"
                      aria-label="Contribution date"
                      :value="c.date"
                      @input="(e) => updateContribution(idx, { ...c, date: (e.target as HTMLInputElement).value })"
                    />
                  </td>
                  <td class="money-cell">
                    <MoneyInput
                      :model-value="c.amount"
                      placeholder="$0"
                      aria-label="Contribution amount"
                      @update:model-value="(v) => updateContribution(idx, { ...c, amount: v ?? 0 })"
                    />
                  </td>
                  <td class="rate-cell">
                    <RateInput
                      v-if="c._type === 'LOAN'"
                      :model-value="c.interestRate"
                      placeholder="0"
                      aria-label="Loan interest rate"
                      @update:model-value="(v) => updateContribution(idx, { ...c, interestRate: v ?? 0 })"
                    />
                    <span v-else class="muted-cell">—</span>
                  </td>
                  <td class="action-col">
                    <button
                      type="button"
                      class="icon-btn danger"
                      title="Remove contribution"
                      aria-label="Remove contribution"
                      @click="removeContribution(idx)"
                    >
                      <span class="icon icon-sm" aria-hidden="true">delete</span>
                    </button>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <p v-else class="muted-note">No gifts or loans recorded for this trust.</p>

          <AdvancedToggle
            v-if="(selected.contributions?.length ?? 0) > 0"
            label="Advanced"
            summary="Attribution flags (s. 75(2), s. 74.5(2), s. 56(4.1))"
          >
            <div class="adv-stack">
              <div
                v-for="(c, idx) in selected.contributions"
                :key="`contrib-adv-${idx}`"
                class="contrib-adv-row"
              >
                <span class="contrib-adv-title">{{ c.id || `Contribution ${idx + 1}` }} ({{ enumLabel(c._type) }})</span>
                <template v-if="c._type === 'GIFT'">
                  <label class="check-field">
                    <input
                      type="checkbox"
                      :checked="Boolean(c.contributorDetermines)"
                      @change="(e) => updateContribution(idx, { ...c, contributorDetermines: (e.target as HTMLInputElement).checked })"
                    />
                    <span>Contributor determines recipients</span>
                    <FormLineBadge label="ITA s. 75(2)(a)(ii)" />
                  </label>
                </template>
                <template v-else>
                  <label class="check-field">
                    <input
                      type="checkbox"
                      :checked="c.interestPaid !== false"
                      @change="(e) => updateContribution(idx, { ...c, interestPaid: (e.target as HTMLInputElement).checked })"
                    />
                    <span>Interest paid each December 31</span>
                  </label>
                  <label class="check-field">
                    <input
                      type="checkbox"
                      :checked="c.mainReasons !== false"
                      @change="(e) => updateContribution(idx, { ...c, mainReasons: (e.target as HTMLInputElement).checked })"
                    />
                    <span>Main reasons include income splitting</span>
                    <FormLineBadge label="ITA s. 56(4.1)(b)" />
                  </label>
                  <label class="check-field">
                    <input
                      type="checkbox"
                      :checked="Boolean(c.interestAtArmsLength)"
                      @change="(e) => updateContribution(idx, { ...c, interestAtArmsLength: (e.target as HTMLInputElement).checked })"
                    />
                    <span>Interest at arm's length</span>
                    <FormLineBadge label="ITA s. 74.5(2)(a)(ii)" />
                  </label>
                </template>
              </div>
            </div>
          </AdvancedToggle>
        </div>

        <div class="sub-section">
          <h3 class="sub-heading">Trust investment holdings</h3>
          <p v-if="listedHoldingsCount !== null" class="muted-note">
            {{ Count.format(listedHoldingsCount) }} listed investment(s) stored in this trust's plan file.
          </p>
          <div v-else class="grid-4">
            <label class="field">
              <span class="field-label">Market value</span>
              <MoneyInput
                :model-value="summaryHoldings?.balance"
                placeholder="$0"
                @update:model-value="(v) => updateSummaryHoldings({ balance: v ?? undefined })"
              />
            </label>
            <label class="field">
              <span class="field-label">
                <span>Adjusted cost base</span>
                <FormLineBadge label="ITA s. 54" />
              </span>
              <MoneyInput
                :model-value="summaryHoldings?.adjustedCostBase"
                placeholder="Same as value"
                @update:model-value="(v) => updateSummaryHoldings({ adjustedCostBase: v ?? undefined })"
              />
            </label>
            <label class="field">
              <span class="field-label">Annual return</span>
              <RateInput
                :model-value="summaryHoldings?.annualReturnRate"
                placeholder="Plan default"
                @update:model-value="(v) => updateSummaryHoldings({ annualReturnRate: v ?? undefined })"
              />
            </label>
            <label class="field">
              <span class="field-label">Investment type</span>
              <select
                class="text-input"
                :value="summaryHoldings?.investmentType ?? ''"
                @change="(e) => updateSummaryHoldings({ investmentType: ((e.target as HTMLSelectElement).value || undefined) as SummaryHoldings['investmentType'] })"
              >
                <option value="">Unspecified</option>
                <option value="SHARE_OF_A_CORPORATION">Share of a corporation</option>
                <option value="UNIT_OF_A_MUTUAL_FUND_TRUST">Unit of a mutual fund trust</option>
                <option value="DEBT_OF_A_CORPORATION">Debt of a corporation</option>
                <option value="LONG_TERM_DEBT_OF_A_FINANCIAL_INSTITUTION">Long-term debt of a financial institution</option>
                <option value="DEBT_OF_A_GOVERNMENT">Debt of a government</option>
              </select>
            </label>
          </div>
        </div>
      </div>

      <!-- TAB 3: DISTRIBUTIONS & ROLLOUT -->
      <div v-else-if="activeTab === 'distributions'" class="tab-stack">
        <div class="sub-section">
          <div class="sub-header">
            <h3 class="sub-heading">Annual income allocation</h3>
            <button
              v-if="selected.allocation?._type === 'SHARES'"
              type="button"
              class="btn-secondary"
              @click="addAllocationShare"
            >
              <span class="icon icon-sm" aria-hidden="true">add</span>
              <span>Add share</span>
            </button>
          </div>
          <div class="grid-3">
            <label class="field">
              <span class="field-label">Allocation method</span>
              <select
                class="text-input"
                :value="selected.allocation?._type ?? 'EQUAL'"
                @change="(e) => setAllocationType((e.target as HTMLSelectElement).value as TrustAllocation['_type'])"
              >
                <option value="EQUAL">Equal among living income beneficiaries</option>
                <option value="SHARES">Fixed shares (rest kept in trust)</option>
                <option value="KEEP">Keep all income in trust</option>
              </select>
            </label>
          </div>

          <div v-if="selected.allocation?._type === 'SHARES'" class="table-wrap top-gap" tabindex="0">
            <table v-if="(selected.allocation.shares?.length ?? 0) > 0" class="sub-table">
              <thead>
                <tr>
                  <th>Beneficiary</th>
                  <th class="num-col">Income share (%)</th>
                  <th class="action-col"></th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="(s, idx) in selected.allocation.shares" :key="`share-${idx}`">
                  <td>
                    <select
                      class="text-input"
                      aria-label="Beneficiary"
                      :value="s.beneficiaryId"
                      @change="(e) => updateAllocationShare(idx, { beneficiaryId: (e.target as HTMLSelectElement).value })"
                    >
                      <option value="" disabled>Select beneficiary</option>
                      <option v-for="choice in incomeBeneficiaryChoices" :key="choice.id" :value="choice.id">
                        {{ choice.label }}
                      </option>
                    </select>
                  </td>
                  <td class="rate-cell">
                    <RateInput
                      :model-value="s.share"
                      placeholder="0"
                      aria-label="Income share"
                      @update:model-value="(v) => updateAllocationShare(idx, { share: v ?? 0 })"
                    />
                  </td>
                  <td class="action-col">
                    <button
                      type="button"
                      class="icon-btn danger"
                      title="Remove share"
                      aria-label="Remove share"
                      @click="removeAllocationShare(idx)"
                    >
                      <span class="icon icon-sm" aria-hidden="true">delete</span>
                    </button>
                  </td>
                </tr>
              </tbody>
            </table>
            <p v-else class="muted-note empty-inline">No beneficiary shares added. Unallocated income stays in the trust.</p>
          </div>
        </div>

        <div class="sub-section">
          <div class="sub-header">
            <h3 class="sub-heading">
              <span>Capital rollout distributions</span>
              <FormLineBadge label="ITA s. 107(2)" />
            </h3>
            <div class="header-btns">
              <button
                v-if="!selected.rollout"
                type="button"
                class="btn-secondary"
                @click="enableRollout"
              >
                <span class="icon icon-sm" aria-hidden="true">add</span>
                <span>Schedule rollout</span>
              </button>
              <template v-else>
                <button type="button" class="btn-secondary" @click="addRolloutDistribution">
                  <span class="icon icon-sm" aria-hidden="true">add</span>
                  <span>Add distribution</span>
                </button>
                <button type="button" class="btn-danger" @click="clearRollout">
                  <span>Remove rollout</span>
                </button>
              </template>
            </div>
          </div>

          <template v-if="selected.rollout">
            <div class="grid-3">
              <label class="field">
                <span class="field-label">Rollout date</span>
                <input
                  type="date"
                  class="text-input tabular-nums"
                  :value="selected.rollout.date"
                  @input="(e) => updateRollout({ date: (e.target as HTMLInputElement).value })"
                />
              </label>
            </div>
            <div v-if="(selected.rollout.distributions?.length ?? 0) > 0" class="table-wrap top-gap" tabindex="0">
              <table class="sub-table">
                <thead>
                  <tr>
                    <th>Capital beneficiary</th>
                    <th class="num-col">Share of holdings (%)</th>
                    <th class="action-col"></th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="(d, idx) in selected.rollout.distributions" :key="`dist-${idx}`">
                    <td>
                      <select
                        class="text-input"
                        aria-label="Capital beneficiary"
                        :value="d.personId"
                        @change="(e) => updateRolloutDistribution(idx, { personId: (e.target as HTMLSelectElement).value })"
                      >
                        <option value="" disabled>Select person</option>
                        <option v-for="choice in rolloutRecipientChoices" :key="choice.id" :value="choice.id">
                          {{ choice.label }}
                        </option>
                      </select>
                    </td>
                    <td class="rate-cell">
                      <RateInput
                        :model-value="d.share"
                        placeholder="0"
                        aria-label="Rollout share"
                        @update:model-value="(v) => updateRolloutDistribution(idx, { share: v ?? 0 })"
                      />
                    </td>
                    <td class="action-col">
                      <button
                        type="button"
                        class="icon-btn danger"
                        title="Remove distribution"
                        aria-label="Remove distribution"
                        @click="removeRolloutDistribution(idx)"
                      >
                        <span class="icon icon-sm" aria-hidden="true">delete</span>
                      </button>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
            <p v-else class="muted-note top-gap">No rollout distributions added yet.</p>
          </template>
          <p v-else class="muted-note">No capital rollout scheduled. Shares remain in the trust through its 21-year day.</p>
        </div>

        <AdvancedToggle label="Advanced" summary="21-year deemed disposition rule">
          <div class="rule-panel">
            <div class="rule-panel-head">
              <span class="rule-title">Rollout timing &amp; 21-year day</span>
              <FormLineBadge label="ITA s. 104(4)" />
            </div>
            <p class="rule-text">
              Created: <strong class="tabular-nums">{{ Day.format(selected.created) }}</strong>. A rollout on or
              before the trust's 21-year day leaves nothing for the deemed disposition. Where ITA s. 75(2) attribution
              applies, ITA s. 107(4.1) can tax the rollout at fair market value.
            </p>
          </div>
        </AdvancedToggle>
      </div>

      <!-- TAB 4: TAX & OPENING -->
      <div v-else class="tab-stack">
        <div class="grid-3">
          <label class="field">
            <span class="field-label">Instalments</span>
            <select
              class="text-input"
              :value="selected.instalments ?? 'AUTO'"
              @change="(e) => updateTrust(selected!.id, { instalments: (e.target as HTMLSelectElement).value as Trust['instalments'] })"
            >
              <option value="AUTO">Auto</option>
              <option value="QUARTERLY">Quarterly</option>
              <option value="NONE">None</option>
            </select>
          </label>
          <label class="field">
            <span class="field-label">
              <span>Last T3 balance owing</span>
              <FormLineBadge label="T3 78" />
            </span>
            <MoneyInput
              :model-value="selected.opening?.balanceOwing"
              placeholder="$0"
              @update:model-value="(v) => updateOpening({ balanceOwing: v ?? undefined })"
            />
          </label>
        </div>

        <div class="sub-section">
          <h3 class="sub-heading">
            <span>Last two T3 instalment bases</span>
            <FormLineBadge label="T3 47" />
          </h3>
          <div class="grid-4">
            <label class="field">
              <span class="field-label">Last year federal (Part I)</span>
              <MoneyInput
                :model-value="selected.opening?.instalmentBases?.partI"
                placeholder="$0"
                @update:model-value="(v) => updateInstalmentBase('instalmentBases', 'partI', v)"
              />
            </label>
            <label class="field">
              <span class="field-label">Last year provincial</span>
              <MoneyInput
                :model-value="selected.opening?.instalmentBases?.provincial"
                placeholder="$0"
                @update:model-value="(v) => updateInstalmentBase('instalmentBases', 'provincial', v)"
              />
            </label>
            <label class="field">
              <span class="field-label">Year before federal (Part I)</span>
              <MoneyInput
                :model-value="selected.opening?.instalmentBasesYearBefore?.partI"
                placeholder="$0"
                @update:model-value="(v) => updateInstalmentBase('instalmentBasesYearBefore', 'partI', v)"
              />
            </label>
            <label class="field">
              <span class="field-label">Year before provincial</span>
              <MoneyInput
                :model-value="selected.opening?.instalmentBasesYearBefore?.provincial"
                placeholder="$0"
                @update:model-value="(v) => updateInstalmentBase('instalmentBasesYearBefore', 'provincial', v)"
              />
            </label>
          </div>
        </div>

        <AdvancedToggle label="Advanced" summary="AMT carryover, s. 112(3.2) stop-loss dividends">
          <div class="adv-stack">
            <div class="sub-section">
              <div class="sub-header">
                <h3 class="sub-heading">
                  <span>Minimum tax carryover</span>
                  <FormLineBadge label="T3 Sch 12 12680" />
                </h3>
                <button type="button" class="btn-secondary" @click="addAmtCarryover">
                  <span class="icon icon-sm" aria-hidden="true">add</span>
                  <span>Add year</span>
                </button>
              </div>
              <div v-if="amtEntries.length > 0" class="table-wrap" tabindex="0">
                <table class="sub-table">
                  <thead>
                    <tr>
                      <th>Tax year</th>
                      <th class="num-col">Carryover amount</th>
                      <th class="action-col"></th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr v-for="[year, amount] in amtEntries" :key="year">
                      <td>
                        <input
                          type="text"
                          class="text-input id-input tabular-nums"
                          aria-label="Carryover year"
                          :value="year"
                          @change="(e) => updateAmtYear(year, (e.target as HTMLInputElement).value)"
                        />
                      </td>
                      <td class="money-cell">
                        <MoneyInput
                          :model-value="amount"
                          placeholder="$0"
                          aria-label="Carryover amount"
                          @update:model-value="(v) => updateAmtAmount(year, v)"
                        />
                      </td>
                      <td class="action-col">
                        <button
                          type="button"
                          class="icon-btn danger"
                          title="Remove year"
                          aria-label="Remove year"
                          @click="removeAmtCarryover(year)"
                        >
                          <span class="icon icon-sm" aria-hidden="true">delete</span>
                        </button>
                      </td>
                    </tr>
                  </tbody>
                </table>
              </div>
              <p v-else class="muted-note">No prior AMT carryovers recorded.</p>
            </div>

            <div class="sub-section">
              <div class="sub-header">
                <h3 class="sub-heading">
                  <span>Dividends on shares (stop-loss opening)</span>
                  <FormLineBadge label="ITA s. 112(3.2)" />
                </h3>
                <button type="button" class="btn-secondary" @click="addDividendsOnShares">
                  <span class="icon icon-sm" aria-hidden="true">add</span>
                  <span>Add corporation</span>
                </button>
              </div>
              <div v-if="(selected.opening?.dividendsOnTheShares?.length ?? 0) > 0" class="table-wrap" tabindex="0">
                <table class="sub-table">
                  <thead>
                    <tr>
                      <th>Corporation</th>
                      <th class="num-col">Capital div / sh</th>
                      <th class="num-col">Taxable div / sh</th>
                      <th class="num-col">Designated s. 104(19)</th>
                      <th class="num-col">Life ins. cap div</th>
                      <th class="num-col">21-yr gain / sh</th>
                      <th class="action-col"></th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr v-for="(row, idx) in selected.opening?.dividendsOnTheShares" :key="`dos-${idx}`">
                      <td>
                        <select
                          class="text-input"
                          aria-label="Corporation"
                          :value="row.corporationId"
                          @change="(e) => updateDividendsOnShares(idx, { corporationId: (e.target as HTMLSelectElement).value })"
                        >
                          <option value="" disabled>Select corp</option>
                          <option v-for="corp in corporations" :key="corp.id" :value="corp.id">
                            {{ corp.name || corp.id }}
                          </option>
                        </select>
                      </td>
                      <td class="money-cell">
                        <MoneyInput
                          :model-value="row.capitalDividendsPerShare"
                          placeholder="$0"
                          aria-label="Capital dividends per share"
                          @update:model-value="(v) => updateDividendsOnShares(idx, { capitalDividendsPerShare: v ?? undefined })"
                        />
                      </td>
                      <td class="money-cell">
                        <MoneyInput
                          :model-value="row.taxableDividendsPerShare"
                          placeholder="$0"
                          aria-label="Taxable dividends per share"
                          @update:model-value="(v) => updateDividendsOnShares(idx, { taxableDividendsPerShare: v ?? undefined })"
                        />
                      </td>
                      <td class="money-cell">
                        <MoneyInput
                          :model-value="row.designatedToCorporationsPartnershipsOrTrustsPerShare"
                          placeholder="$0"
                          aria-label="Designated dividends per share"
                          @update:model-value="(v) => updateDividendsOnShares(idx, { designatedToCorporationsPartnershipsOrTrustsPerShare: v ?? undefined })"
                        />
                      </td>
                      <td class="money-cell">
                        <MoneyInput
                          :model-value="row.lifeInsuranceCapitalDividendsDesignatedPerShare"
                          placeholder="$0"
                          aria-label="Life insurance capital dividends per share"
                          @update:model-value="(v) => updateDividendsOnShares(idx, { lifeInsuranceCapitalDividendsDesignatedPerShare: v ?? undefined })"
                        />
                      </td>
                      <td class="money-cell">
                        <MoneyInput
                          :model-value="row.deemedDispositionGainPerShare"
                          placeholder="$0"
                          aria-label="Deemed disposition gain per share"
                          @update:model-value="(v) => updateDividendsOnShares(idx, { deemedDispositionGainPerShare: v ?? undefined })"
                        />
                      </td>
                      <td class="action-col">
                        <button
                          type="button"
                          class="icon-btn danger"
                          title="Remove row"
                          aria-label="Remove row"
                          @click="removeDividendsOnShares(idx)"
                        >
                          <span class="icon icon-sm" aria-hidden="true">delete</span>
                        </button>
                      </td>
                    </tr>
                  </tbody>
                </table>
              </div>
              <p v-else class="muted-note">No prior share dividend stop-loss history recorded.</p>
            </div>
          </div>
        </AdvancedToggle>
      </div>
    </SectionCard>

    <SectionCard v-else title="No trusts yet" subtitle="Add a family, alter ego, or joint partner trust">
      <AddMenuButton label="Add trust" :items="TRUST_ADD_ITEMS" @select="addTrustOfType" />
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

.tab-stack,
.adv-stack {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.sub-section {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.sub-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.header-btns {
  display: flex;
  align-items: center;
  gap: 8px;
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

.grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

.grid-3 {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
}

.grid-4 {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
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

.compact-select {
  min-width: 84px;
}

.id-input {
  min-width: 96px;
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
  white-space: nowrap;
}

.num-col {
  text-align: right;
}

.center-col {
  text-align: center;
  width: 80px;
}

.action-col {
  width: 44px;
  text-align: right;
}

.money-cell {
  min-width: 132px;
}

.rate-cell {
  min-width: 112px;
}

.muted-cell {
  color: var(--color-muted);
}

.check-field {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.check-group {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  padding: 12px 14px;
  margin: 0;
}

.check-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: 8px;
}

.contrib-adv-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 14px;
  padding: 10px 12px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: var(--color-surface);
}

.contrib-adv-title {
  font-size: 12px;
  font-weight: 600;
  color: var(--color-on-surface);
  min-width: 140px;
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

.empty-inline {
  padding: 12px;
}

.top-gap {
  margin-top: 10px;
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
