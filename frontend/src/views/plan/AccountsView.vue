<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import PageHeader from '@/components/ui/PageHeader.vue';
import AddMenuButton, { type AddMenuItem } from '@/components/ui/AddMenuButton.vue';
import EntitySelector, { type EntityCardItem } from '@/components/ui/EntitySelector.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import RateInput from '@/components/ui/RateInput.vue';
import PlanDateInput from '@/components/ui/PlanDateInput.vue';
import AdvancedToggle from '@/components/ui/AdvancedToggle.vue';
import FormLineBadge from '@/components/ui/FormLineBadge.vue';
import HoldingsEditor from '@/components/plan/HoldingsEditor.vue';
import { getJson } from '@/api/client';
import { Money, Rate, enumLabel, parseOptionalInt } from '@/lib/format';
import {
  holdingsModeOf,
  summaryHoldingsOf,
  type AccountBreakdown,
  type SummaryHoldings,
} from '@/lib/holdings';
import { fixedAmount } from '@/lib/planAmount';
import { apiNames, loadNames } from '@/stores/sources';
import { currentPlan, inputSummary, planVersion } from '@/stores/planStore';
import type { components } from '@/api/schema';

type Account = components['schemas']['Account'];
type Taxpayer = components['schemas']['Taxpayer'];
type Dependant = components['schemas']['Dependant'];
type ChequingAccount = components['schemas']['ChequingAccount'];
type SavingsAccount = components['schemas']['SavingsAccount'];
type SpousalRrspAccount = components['schemas']['SpousalRrspAccount'];
type GroupRrspAccount = components['schemas']['GroupRrspAccount'];
type LiraAccount = components['schemas']['LiraAccount'];
type LifAccount = components['schemas']['LifAccount'];
type FhsaAccount = components['schemas']['FhsaAccount'];
type RespAccount = components['schemas']['RespAccount'];
type NonRegisteredAccount = components['schemas']['NonRegisteredAccount'];
type RealizeGains = components['schemas']['RealizeGains'];
type SlipsBeforeStart = components['schemas']['SlipsBeforeStart'];
type LockedInOffered = components['schemas']['LockedInRules.Offered'];
type PaidEap = components['schemas']['RespAccount.PaidEap'];

type AddableAccountKind =
  | 'CHEQUING'
  | 'SAVINGS'
  | 'TFSA'
  | 'RRSP'
  | 'SPOUSAL_RRSP'
  | 'GROUP_RRSP'
  | 'LIRA'
  | 'LIF'
  | 'FHSA'
  | 'RESP'
  | 'NON_REGISTERED';

type AccountTab = 'basics' | 'holdings' | 'tax';
type CashAccount = ChequingAccount | SavingsAccount;
type InvestmentAccount = Exclude<
  Account,
  | ChequingAccount
  | SavingsAccount
  | components['schemas']['ShareholderLoanAccount']
  | components['schemas']['DueFromShareholderAccount']
>;
type LockedInAccount = LiraAccount | LifAccount;
type LockedInJurisdiction = NonNullable<LockedInOffered['defaultJurisdiction']>;

const ACCOUNT_ADD_ITEMS: readonly AddMenuItem[] = [
  { id: 'CHEQUING', label: 'Chequing', group: 'Cash', icon: 'account_balance' },
  { id: 'SAVINGS', label: 'Savings', group: 'Cash', icon: 'savings' },
  { id: 'TFSA', label: 'TFSA', group: 'Registered', icon: 'shield' },
  { id: 'RRSP', label: 'RRSP', group: 'Registered', icon: 'savings' },
  { id: 'SPOUSAL_RRSP', label: 'Spousal RRSP', group: 'Registered', icon: 'group' },
  { id: 'GROUP_RRSP', label: 'Group RRSP', group: 'Registered', icon: 'badge' },
  { id: 'LIRA', label: 'LIRA', group: 'Registered', icon: 'lock' },
  { id: 'LIF', label: 'LIF', group: 'Registered', icon: 'lock_open' },
  { id: 'FHSA', label: 'FHSA', group: 'Registered', icon: 'home' },
  { id: 'RESP', label: 'RESP', group: 'Registered', icon: 'school' },
  { id: 'NON_REGISTERED', label: 'Non-registered', group: 'Non-registered', icon: 'trending_up' },
];

const selectedId = ref<string | null>(null);
const activeTab = ref<AccountTab>('basics');
const newSpousalYear = reactive<Record<string, string>>({});

const lockedInOffered = ref<LockedInOffered>({});

onMounted(async () => {
  void loadNames();
  try {
    lockedInOffered.value = await getJson<LockedInOffered>(
      '/api/v1/personal/registered/withdrawal-limits/jurisdictions',
    );
  } catch {
    // Keep empty if backend is not available.
  }
});

watch(planVersion, () => {
  selectedId.value = null;
  activeTab.value = 'basics';
  for (const key of Object.keys(newSpousalYear)) delete newSpousalYear[key];
});

const accounts = computed<Account[]>(() => currentPlan.value.accounts ?? []);
const allPeople = computed<Array<Taxpayer | Dependant>>(() =>
  (currentPlan.value.people ?? []).filter(
    (p): p is Taxpayer | Dependant => p._type === 'TAXPAYER' || p._type === 'DEPENDANT',
  ),
);
const taxpayers = computed<Taxpayer[]>(() =>
  allPeople.value.filter((p): p is Taxpayer => p._type === 'TAXPAYER'),
);

const selected = computed<Account | null>(() => {
  if (!accounts.value.length) return null;
  return accounts.value.find((a) => a.id === selectedId.value) ?? accounts.value[0] ?? null;
});

function isCashAccount(acc: Account): acc is CashAccount {
  return acc._type === 'CHEQUING' || acc._type === 'SAVINGS';
}

function isInvestmentAccount(acc: Account): acc is InvestmentAccount {
  return (
    !isCashAccount(acc) &&
    acc._type !== 'SHAREHOLDER_LOAN' &&
    acc._type !== 'DUE_FROM_SHAREHOLDER'
  );
}

function isLockedInAccount(acc: Account): acc is LockedInAccount {
  return acc._type === 'LIRA' || acc._type === 'LIF';
}

function hasBeneficiaryField(
  acc: Account,
): acc is
  | components['schemas']['RrspAccount']
  | SpousalRrspAccount
  | GroupRrspAccount
  | LiraAccount
  | LifAccount
  | FhsaAccount {
  return (
    acc._type === 'RRSP' ||
    acc._type === 'SPOUSAL_RRSP' ||
    acc._type === 'GROUP_RRSP' ||
    acc._type === 'LIRA' ||
    acc._type === 'LIF' ||
    acc._type === 'FHSA'
  );
}

function categoryOf(acc: Account): 'Cash' | 'Registered' | 'Non-registered' {
  if (isCashAccount(acc)) return 'Cash';
  if (acc._type === 'NON_REGISTERED') return 'Non-registered';
  return 'Registered';
}

function accountBreakdown(id: string): AccountBreakdown | undefined {
  return inputSummary.value?.accounts?.byAccount?.[id];
}

const grouped = computed(() => {
  const order: Array<'Cash' | 'Registered' | 'Non-registered'> = [
    'Cash',
    'Registered',
    'Non-registered',
  ];
  return order
    .map((group) => ({
      group,
      rows: accounts.value.filter((a) => categoryOf(a) === group),
    }))
    .filter((g) => g.rows.length > 0);
});

const selectorItems = computed<EntityCardItem[]>(() =>
  grouped.value.flatMap((section) =>
    section.rows.map((acc) => {
      const breakdown = accountBreakdown(acc.id);
      return {
        id: acc.id,
        title: acc.name || acc.id,
        subtitle: `${typeLabel(acc._type)} · ${ownerLabel(acc)}`,
        metric: breakdown?.total !== undefined ? Money.format(breakdown.total) : undefined,
        badge: section.group,
      };
    }),
  ),
);

function typeLabel(type: Account['_type']): string {
  switch (type) {
    case 'CHEQUING':
      return 'Chequing';
    case 'SAVINGS':
      return 'Savings';
    case 'TFSA':
      return 'TFSA';
    case 'RRSP':
      return 'RRSP';
    case 'SPOUSAL_RRSP':
      return 'Spousal RRSP';
    case 'GROUP_RRSP':
      return 'Group RRSP';
    case 'LIRA':
      return 'LIRA';
    case 'LIF':
      return 'LIF';
    case 'FHSA':
      return 'FHSA';
    case 'RESP':
      return 'RESP';
    case 'NON_REGISTERED':
      return 'Non-registered';
    case 'SHAREHOLDER_LOAN':
      return 'Shareholder loan';
    case 'DUE_FROM_SHAREHOLDER':
      return 'Due from shareholder';
    default:
      return enumLabel(type);
  }
}

function ownerLabel(acc: Account): string {
  const ownerId = acc.ownerId;
  if (!ownerId) return 'Household';
  const person = allPeople.value.find((p) => p.id === ownerId);
  return person?.name || ownerId;
}

function personName(id: string): string {
  return allPeople.value.find((p) => p.id === id)?.name || id;
}

function jurisdictionLabel(code: string): string {
  return apiNames.lockedInJurisdictions?.[code] ?? code;
}

const offeredJurisdictions = computed<LockedInJurisdiction[]>(
  () => lockedInOffered.value.jurisdictions ?? [],
);

function fundOptionsFor(acc: LockedInAccount): string[] {
  const code = acc.lockedInJurisdiction ?? lockedInOffered.value.defaultJurisdiction;
  if (!code) return [];
  return lockedInOffered.value.funds?.[code] ?? [];
}

function nextUniqueId(prefix: string): string {
  const existing = new Set(accounts.value.map((a) => a.id));
  let idx = accounts.value.length + 1;
  while (existing.has(`${prefix}-${idx}`)) {
    idx += 1;
  }
  return `${prefix}-${idx}`;
}

function selectAccount(acc: Account): void {
  selectedId.value = acc.id;
  if (!isInvestmentAccount(acc) && activeTab.value === 'holdings') {
    activeTab.value = 'basics';
  }
}

function selectAccountById(id: string): void {
  const acc = accounts.value.find((a) => a.id === id);
  if (acc) selectAccount(acc);
}

function addAccount(kind: AddableAccountKind): void {
  const ownerId = taxpayers.value[0]?.id ?? 'p1';
  const otherId = taxpayers.value[1]?.id ?? ownerId;
  const idx = accounts.value.length + 1;
  let next: Account;
  switch (kind) {
    case 'CHEQUING':
      next = {
        _type: 'CHEQUING',
        id: nextUniqueId('chequing'),
        name: `Chequing ${idx}`,
        ownerId,
        balance: 0,
        cashFlowAccount: accounts.value.length === 0,
      };
      break;
    case 'SAVINGS':
      next = {
        _type: 'SAVINGS',
        id: nextUniqueId('savings'),
        name: `Savings ${idx}`,
        ownerId,
        balance: 0,
      };
      break;
    case 'TFSA':
      next = { _type: 'TFSA', id: nextUniqueId('tfsa'), name: `TFSA ${idx}`, ownerId };
      break;
    case 'RRSP':
      next = { _type: 'RRSP', id: nextUniqueId('rrsp'), name: `RRSP ${idx}`, ownerId };
      break;
    case 'SPOUSAL_RRSP':
      next = {
        _type: 'SPOUSAL_RRSP',
        id: nextUniqueId('spousal-rrsp'),
        name: `Spousal RRSP ${idx}`,
        ownerId,
        contributorId: otherId,
      };
      break;
    case 'GROUP_RRSP':
      next = {
        _type: 'GROUP_RRSP',
        id: nextUniqueId('group-rrsp'),
        name: `Group RRSP ${idx}`,
        ownerId,
      };
      break;
    case 'LIRA':
      next = { _type: 'LIRA', id: nextUniqueId('lira'), name: `LIRA ${idx}`, ownerId };
      break;
    case 'LIF':
      next = { _type: 'LIF', id: nextUniqueId('lif'), name: `LIF ${idx}`, ownerId };
      break;
    case 'FHSA':
      next = { _type: 'FHSA', id: nextUniqueId('fhsa'), name: `FHSA ${idx}`, ownerId };
      break;
    case 'RESP':
      next = {
        _type: 'RESP',
        id: nextUniqueId('resp'),
        name: `RESP ${idx}`,
        ownerId,
        beneficiaryIds: [],
        eapDrawdown: 'MANUAL',
      };
      break;
    case 'NON_REGISTERED':
      next = {
        _type: 'NON_REGISTERED',
        id: nextUniqueId('nonreg'),
        name: `Non-registered ${idx}`,
        ownerId,
        distributions: 'REINVEST',
      };
      break;
  }
  currentPlan.value = { ...currentPlan.value, accounts: [...accounts.value, next] };
  selectedId.value = next.id;
  activeTab.value = 'basics';
}

function addAccountOfType(id: string): void {
  addAccount(id as AddableAccountKind);
}

function updateAccount(id: string, patch: Record<string, unknown>): void {
  currentPlan.value = {
    ...currentPlan.value,
    accounts: accounts.value.map((a) => (a.id === id ? ({ ...a, ...patch } as Account) : a)),
  };
}

function removeSelected(): void {
  if (!selected.value) return;
  currentPlan.value = {
    ...currentPlan.value,
    accounts: accounts.value.filter((a) => a.id !== selected.value!.id),
  };
  selectedId.value = null;
}

function updateSummary(acc: InvestmentAccount, patch: Partial<SummaryHoldings>): void {
  const existing = summaryHoldingsOf(acc.holdings) ?? { _type: 'SUMMARY' as const };
  updateAccount(acc.id, {
    holdings: {
      ...existing,
      ...patch,
      _type: 'SUMMARY',
    } satisfies SummaryHoldings,
  });
}

function updateLockedInJurisdiction(acc: LockedInAccount, raw: string): void {
  const nextJurisdiction = (raw || undefined) as LockedInJurisdiction | undefined;
  const targetKey = nextJurisdiction ?? lockedInOffered.value.defaultJurisdiction;
  const allowedFunds = targetKey ? (lockedInOffered.value.funds?.[targetKey] ?? []) : [];
  const keepFund =
    acc.lockedInFund && allowedFunds.includes(acc.lockedInFund) ? acc.lockedInFund : undefined;
  updateAccount(acc.id, {
    lockedInJurisdiction: nextJurisdiction,
    lockedInFund: keepFund,
  });
}

function priorContributionEntries(acc: SpousalRrspAccount): Array<[string, number]> {
  return Object.entries(acc.priorContributions ?? {}).sort(([a], [b]) => b.localeCompare(a));
}

function setPriorContribution(acc: SpousalRrspAccount, year: string, amount: number | null): void {
  const map = { ...(acc.priorContributions ?? {}) };
  if (amount === null) {
    delete map[year];
  } else {
    map[year] = amount;
  }
  updateAccount(acc.id, {
    priorContributions: Object.keys(map).length > 0 ? map : undefined,
  });
}

function addPriorContribution(acc: SpousalRrspAccount): void {
  const year = (newSpousalYear[acc.id] ?? '').trim();
  if (!/^\d{4}$/.test(year)) return;
  const map = { ...(acc.priorContributions ?? {}) };
  if (!(year in map)) {
    map[year] = 0;
  }
  updateAccount(acc.id, { priorContributions: map });
  newSpousalYear[acc.id] = '';
}

function removePriorContribution(acc: SpousalRrspAccount, year: string): void {
  const map = { ...(acc.priorContributions ?? {}) };
  delete map[year];
  updateAccount(acc.id, {
    priorContributions: Object.keys(map).length > 0 ? map : undefined,
  });
}

function toggleRespBeneficiary(acc: RespAccount, personId: string, checked: boolean): void {
  const current = new Set(acc.beneficiaryIds ?? []);
  if (checked) {
    current.add(personId);
  } else {
    current.delete(personId);
  }
  const next = [...current];
  updateAccount(acc.id, { beneficiaryIds: next.length > 0 ? next : undefined });
}

type RespBeneficiaryMoneyKey =
  | 'lifetimeContributionsByBeneficiary'
  | 'lifetimeCesgByBeneficiary'
  | 'unusedCesgRoomByBeneficiary'
  | 'lifetimeClbByBeneficiary'
  | 'eapCesgByBeneficiary'
  | 'excessContributionsByBeneficiary'
  | 'contributionsBeforeYearOf16NotWithdrawnByBeneficiary';

const RESP_BENEFICIARY_MONEY_FIELDS: ReadonlyArray<{
  key: RespBeneficiaryMoneyKey;
  label: string;
}> = [
  { key: 'lifetimeContributionsByBeneficiary', label: 'Lifetime contributions' },
  { key: 'lifetimeCesgByBeneficiary', label: 'Lifetime CESG received' },
  { key: 'unusedCesgRoomByBeneficiary', label: 'Unused CESG room' },
  { key: 'lifetimeClbByBeneficiary', label: 'Lifetime CLB received' },
  { key: 'eapCesgByBeneficiary', label: 'CESG received in EAPs' },
  { key: 'excessContributionsByBeneficiary', label: 'Excess contributions (T1E-OVP)' },
  {
    key: 'contributionsBeforeYearOf16NotWithdrawnByBeneficiary',
    label: 'Contributions before year of 16',
  },
];

const activeRespBeneficiaryByAcc = reactive<Record<string, string>>({});

function selectedRespBeneficiary(acc: RespAccount): string | undefined {
  const ids = acc.beneficiaryIds ?? [];
  if (ids.length === 0) return undefined;
  const current = activeRespBeneficiaryByAcc[acc.id];
  return current && ids.includes(current) ? current : ids[0];
}

function setRespBeneficiaryMoney(
  acc: RespAccount,
  key: RespBeneficiaryMoneyKey,
  personId: string,
  value: number | null,
): void {
  const map = { ...(acc[key] ?? {}) };
  if (value === null) {
    delete map[personId];
  } else {
    map[personId] = value;
  }
  updateAccount(acc.id, { [key]: Object.keys(map).length > 0 ? map : undefined });
}

function setRespBeneficiaryCount(
  acc: RespAccount,
  personId: string,
  raw: string,
): void {
  const map = { ...(acc.yearsWithMin100BeforeAge16ByBeneficiary ?? {}) };
  const parsed = parseOptionalInt(raw);
  if (parsed === undefined) {
    if (raw.trim() !== '') return;
    delete map[personId];
  } else {
    map[personId] = parsed;
  }
  updateAccount(acc.id, {
    yearsWithMin100BeforeAge16ByBeneficiary: Object.keys(map).length > 0 ? map : undefined,
  });
}

function recentEapsOf(acc: RespAccount, personId: string): PaidEap[] {
  return acc.recentEapsByBeneficiary?.[personId] ?? [];
}

function addRecentEap(acc: RespAccount, personId: string): void {
  const map = { ...(acc.recentEapsByBeneficiary ?? {}) };
  const list = [...(map[personId] ?? [])];
  list.push({ date: currentPlan.value.startDate ?? '2026-01-01', amount: 0 });
  map[personId] = list;
  updateAccount(acc.id, { recentEapsByBeneficiary: map });
}

function updateRecentEap(
  acc: RespAccount,
  personId: string,
  index: number,
  patch: Partial<PaidEap>,
): void {
  const map = { ...(acc.recentEapsByBeneficiary ?? {}) };
  const list = [...(map[personId] ?? [])];
  const row = list[index];
  if (!row) return;
  list[index] = { ...row, ...patch };
  map[personId] = list;
  updateAccount(acc.id, { recentEapsByBeneficiary: map });
}

function removeRecentEap(acc: RespAccount, personId: string, index: number): void {
  const map = { ...(acc.recentEapsByBeneficiary ?? {}) };
  const list = (map[personId] ?? []).filter((_, i) => i !== index);
  if (list.length === 0) {
    delete map[personId];
  } else {
    map[personId] = list;
  }
  updateAccount(acc.id, {
    recentEapsByBeneficiary: Object.keys(map).length > 0 ? map : undefined,
  });
}

function fixedGainAmount(acc: NonRegisteredAccount): number | null {
  const amt = acc.realizeGains?.amount;
  return amt?._type === 'FIXED' ? amt.value : null;
}

function toggleRealizeGains(acc: NonRegisteredAccount, enabled: boolean): void {
  if (!enabled) {
    updateAccount(acc.id, { realizeGains: undefined });
    return;
  }
  const next: RealizeGains = { amount: fixedAmount(0) };
  updateAccount(acc.id, { realizeGains: next });
}

function setRealizeGainsAmountType(acc: NonRegisteredAccount, mode: 'FIXED' | 'UNREALIZED_GAINS'): void {
  if (!acc.realizeGains) return;
  updateAccount(acc.id, {
    realizeGains: {
      ...acc.realizeGains,
      amount: mode === 'UNREALIZED_GAINS' ? { _type: 'UNREALIZED_GAINS' } : fixedAmount(0),
    },
  });
}

function updateSlips(
  acc: NonRegisteredAccount,
  form: 't5' | 't3',
  key: string,
  value: number | null,
): void {
  const current: SlipsBeforeStart = acc.slipsBeforeStart ?? {};
  const section = { ...(current[form] ?? {}) } as Record<string, number | undefined>;
  if (value === null) {
    delete section[key];
  } else {
    section[key] = value;
  }
  const next: SlipsBeforeStart = {
    ...current,
    [form]: Object.keys(section).length > 0 ? section : undefined,
  };
  updateAccount(acc.id, {
    slipsBeforeStart: next.t5 || next.t3 ? next : undefined,
  });
}
</script>

<template>
  <div class="accounts-view">
    <PageHeader
      title="Accounts"
      subtitle="Personal registered, non-registered, locked-in, and cash accounts"
      guide="accounts"
    >
      <template #actions>
        <AddMenuButton
          label="Add account"
          :items="ACCOUNT_ADD_ITEMS"
          @select="addAccountOfType"
        />
      </template>
    </PageHeader>

    <div class="chips-bar">
      <span class="chip">
        <span class="chip-label">Total personal</span>
        <span class="chip-value tabular-nums">{{ Money.format(inputSummary?.accounts?.total) }}</span>
      </span>
      <span class="chip">
        <span class="chip-label">Registered</span>
        <span class="chip-value tabular-nums">{{ Money.format(inputSummary?.accounts?.registered) }}</span>
      </span>
      <span class="chip">
        <span class="chip-label">Non-registered</span>
        <span class="chip-value tabular-nums">{{ Money.format(inputSummary?.accounts?.nonRegistered) }}</span>
      </span>
      <span class="chip">
        <span class="chip-label">Cash</span>
        <span class="chip-value tabular-nums">{{ Money.format(inputSummary?.accounts?.cash) }}</span>
      </span>
    </div>

    <EntitySelector
      v-if="selectorItems.length > 0"
      :items="selectorItems"
      :selected-id="selected?.id ?? null"
      @select="selectAccountById"
    />

    <SectionCard
      v-if="selected"
      :title="selected.name || selected.id"
      :subtitle="`${typeLabel(selected._type)} · ${ownerLabel(selected)}`"
      accent="selected"
    >
        <template #actions>
          <span class="currency-pill">Currency: CAD</span>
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
            @click="activeTab = 'basics'"
          >
            Basics &amp; ownership
          </button>
          <button
            v-if="isInvestmentAccount(selected)"
            type="button"
            role="tab"
            class="tab-btn"
            :class="{ active: activeTab === 'holdings' }"
            @click="activeTab = 'holdings'"
          >
            Holdings &amp; trading
          </button>
          <button
            type="button"
            role="tab"
            class="tab-btn"
            :class="{ active: activeTab === 'tax' }"
            @click="activeTab = 'tax'"
          >
            Tax &amp; estate
          </button>
        </div>

        <div v-if="activeTab === 'basics'" class="tab-content">
          <p
            v-if="isInvestmentAccount(selected) && accountBreakdown(selected.id)"
            class="muted-note tabular-nums breakdown-line"
          >
            Total opening balance: {{ Money.format(accountBreakdown(selected.id)?.total) }}
            <template v-if="accountBreakdown(selected.id)?.hasCash">
              · Cash (CAD): {{ Money.format(accountBreakdown(selected.id)?.cash) }}
              ({{ Rate.format(accountBreakdown(selected.id)?.cashShare, 1) }})
              · Investments: {{ Money.format(accountBreakdown(selected.id)?.invested) }}
            </template>
          </p>

          <div class="grid-2">
            <label class="field">
              <span class="field-label">Account name</span>
              <input
                type="text"
                class="text-input"
                :value="selected.name ?? ''"
                @input="(e) => updateAccount(selected!.id, { name: (e.target as HTMLInputElement).value })"
              />
            </label>

            <label class="field">
              <span class="field-label">Owner</span>
              <select
                class="text-input"
                :value="selected.ownerId ?? ''"
                @change="(e) => updateAccount(selected!.id, { ownerId: (e.target as HTMLSelectElement).value || undefined })"
              >
                <option v-for="p in allPeople" :key="p.id" :value="p.id">
                  {{ p.name || p.id }}
                </option>
              </select>
            </label>

            <label
              v-if="selected._type === 'CHEQUING' || selected._type === 'SAVINGS' || selected._type === 'NON_REGISTERED' || selected._type === 'RESP'"
              class="field"
            >
              <span class="field-label">
                {{ selected._type === 'RESP' ? 'Joint subscriber' : 'Co-owner' }}
              </span>
              <select
                class="text-input"
                :value="'coOwnerId' in selected ? selected.coOwnerId ?? '' : ''"
                @change="(e) => updateAccount(selected!.id, { coOwnerId: (e.target as HTMLSelectElement).value || undefined })"
              >
                <option value="">None</option>
                <option v-for="p in taxpayers" :key="p.id" :value="p.id">
                  {{ p.name || p.id }}
                </option>
              </select>
            </label>

            <label
              v-if="(selected._type === 'CHEQUING' || selected._type === 'SAVINGS' || selected._type === 'NON_REGISTERED') && selected.coOwnerId"
              class="field"
            >
              <span class="field-label">Owner share</span>
              <RateInput
                :model-value="selected.ownerShare"
                placeholder="50"
                @update:model-value="(v) => updateAccount(selected!.id, { ownerShare: v ?? undefined })"
              />
            </label>

            <template v-if="isCashAccount(selected)">
              <label class="field">
                <span class="field-label">Opening balance</span>
                <MoneyInput
                  :model-value="selected.balance ?? null"
                  placeholder="$0"
                  @update:model-value="(v) => updateAccount(selected!.id, { balance: v ?? 0 })"
                />
              </label>

              <label class="field">
                <span class="field-label">Nominal interest rate</span>
                <RateInput
                  :model-value="selected.annualReturnRate ?? null"
                  placeholder="Default"
                  @update:model-value="(v) => updateAccount(selected!.id, { annualReturnRate: v ?? undefined })"
                />
              </label>
            </template>

            <template
              v-else-if="isInvestmentAccount(selected) && holdingsModeOf(selected.holdings) === 'SUMMARY'"
            >
              <label class="field">
                <span class="field-label">Invested balance</span>
                <MoneyInput
                  :model-value="summaryHoldingsOf(selected.holdings)?.balance ?? null"
                  placeholder="$0"
                  @update:model-value="(v) => updateSummary(selected as InvestmentAccount, { balance: v ?? 0 })"
                />
              </label>

              <label class="field">
                <span class="field-label">Cash balance (CAD)</span>
                <MoneyInput
                  :model-value="summaryHoldingsOf(selected.holdings)?.cashBalance ?? null"
                  placeholder="$0"
                  @update:model-value="(v) => updateSummary(selected as InvestmentAccount, { cashBalance: v ?? undefined })"
                />
              </label>

              <label class="field">
                <span class="field-label">Expected annual return</span>
                <RateInput
                  :model-value="summaryHoldingsOf(selected.holdings)?.annualReturnRate ?? null"
                  placeholder="Default"
                  @update:model-value="(v) => updateSummary(selected as InvestmentAccount, { annualReturnRate: v ?? undefined })"
                />
              </label>

              <label class="field">
                <span class="field-label">Cash interest rate</span>
                <RateInput
                  :model-value="summaryHoldingsOf(selected.holdings)?.cashReturnRate ?? null"
                  placeholder="0"
                  @update:model-value="(v) => updateSummary(selected as InvestmentAccount, { cashReturnRate: v ?? undefined })"
                />
              </label>
            </template>

            <label v-if="hasBeneficiaryField(selected)" class="field">
              <span class="field-label">Beneficiary / successor</span>
              <select
                class="text-input"
                :value="selected.beneficiaryId ?? ''"
                @change="(e) => updateAccount(selected!.id, { beneficiaryId: (e.target as HTMLSelectElement).value || undefined })"
              >
                <option value="">None</option>
                <option v-for="p in allPeople" :key="p.id" :value="p.id">
                  {{ p.name || p.id }}
                </option>
              </select>
            </label>

            <label v-if="selected._type === 'SPOUSAL_RRSP'" class="field">
              <span class="field-label">Contributor (spouse)</span>
              <select
                class="text-input"
                :value="(selected as SpousalRrspAccount).contributorId"
                @change="(e) => updateAccount(selected!.id, { contributorId: (e.target as HTMLSelectElement).value })"
              >
                <option v-for="p in taxpayers" :key="p.id" :value="p.id">
                  {{ p.name || p.id }}
                </option>
              </select>
            </label>

            <label v-if="isLockedInAccount(selected)" class="field">
              <span class="field-label">Pension jurisdiction</span>
              <select
                class="text-input"
                :value="selected.lockedInJurisdiction ?? ''"
                @change="(e) => updateLockedInJurisdiction(selected as LockedInAccount, (e.target as HTMLSelectElement).value)"
              >
                <option value="">
                  Default{{
                    lockedInOffered.defaultJurisdiction
                      ? `: ${jurisdictionLabel(lockedInOffered.defaultJurisdiction)}`
                      : ''
                  }}
                </option>
                <option v-for="code in offeredJurisdictions" :key="code" :value="code">
                  {{ jurisdictionLabel(code) }} ({{ code }})
                </option>
              </select>
            </label>

            <label v-if="isLockedInAccount(selected)" class="field">
              <span class="field-label">Locked-in fund type</span>
              <select
                v-if="fundOptionsFor(selected).length > 0"
                class="text-input"
                :value="selected.lockedInFund ?? ''"
                @change="(e) => updateAccount(selected!.id, { lockedInFund: (e.target as HTMLSelectElement).value || undefined })"
              >
                <option value="">Default</option>
                <option v-for="fund in fundOptionsFor(selected)" :key="fund" :value="fund">
                  {{ enumLabel(fund) }}
                </option>
              </select>
              <input
                v-else
                type="text"
                class="text-input"
                :value="selected.lockedInFund ?? ''"
                placeholder="Default"
                @input="(e) => updateAccount(selected!.id, { lockedInFund: (e.target as HTMLInputElement).value || undefined })"
              />
            </label>

            <label
              v-if="selected._type === 'FHSA' || selected._type === 'RESP'"
              class="field"
            >
              <span class="field-label">Opened year</span>
              <input
                type="number"
                min="1990"
                max="2100"
                class="text-input tabular-nums"
                :value="selected.openedYear ?? ''"
                placeholder="Start year"
                @input="(e) => updateAccount(selected!.id, { openedYear: parseOptionalInt((e.target as HTMLInputElement).value) })"
              />
            </label>

            <label v-if="selected._type === 'RESP'" class="field">
              <span class="field-label">Automatic EAP drawdown</span>
              <select
                class="text-input"
                :value="(selected as RespAccount).eapDrawdown ?? 'MANUAL'"
                @change="(e) => updateAccount(selected!.id, { eapDrawdown: (e.target as HTMLSelectElement).value as RespAccount['eapDrawdown'] })"
              >
                <option value="MANUAL">Manual</option>
                <option value="LOW_INCOME">Low-income tax room</option>
                <option value="FULL_ROOM">Full available room</option>
              </select>
            </label>

            <label v-if="isCashAccount(selected)" class="check-field check-aligned">
              <input
                type="checkbox"
                :checked="Boolean(selected.cashFlowAccount)"
                @change="(e) => updateAccount(selected!.id, { cashFlowAccount: (e.target as HTMLInputElement).checked })"
              />
              <span>Household cash-flow account</span>
            </label>

            <label v-if="selected._type === 'GROUP_RRSP'" class="check-field check-aligned">
              <input
                type="checkbox"
                :checked="(selected as GroupRrspAccount).couldStopContributions !== false"
                @change="(e) => updateAccount(selected!.id, { couldStopContributions: (e.target as HTMLInputElement).checked })"
              />
              <span>Member could stop contributions</span>
            </label>
          </div>

          <div v-if="selected._type === 'SPOUSAL_RRSP'" class="sub-block">
            <div class="sub-header">
              <h3 class="sub-heading">
                <span>Prior spousal contributions</span>
                <FormLineBadge label="ITA s. 146(8.3)" />
              </h3>
              <div class="inline-add">
                <input
                  v-model="newSpousalYear[selected.id]"
                  type="text"
                  class="text-input year-input tabular-nums"
                  placeholder="Year (YYYY)"
                  aria-label="Contribution year"
                />
                <button
                  type="button"
                  class="btn-secondary btn-sm"
                  @click="addPriorContribution(selected as SpousalRrspAccount)"
                >
                  Add year
                </button>
              </div>
            </div>
            <table
              v-if="priorContributionEntries(selected as SpousalRrspAccount).length > 0"
              class="data-table"
            >
              <thead>
                <tr>
                  <th>Calendar year</th>
                  <th>Contribution amount</th>
                  <th class="col-del" />
                </tr>
              </thead>
              <tbody>
                <tr
                  v-for="[year, amount] in priorContributionEntries(selected as SpousalRrspAccount)"
                  :key="year"
                >
                  <td class="tabular-nums">{{ year }}</td>
                  <td>
                    <MoneyInput
                      :model-value="amount"
                      placeholder="$0"
                      :aria-label="`Prior contribution for ${year}`"
                      @update:model-value="(v) => setPriorContribution(selected as SpousalRrspAccount, year, v)"
                    />
                  </td>
                  <td class="col-del">
                    <button
                      type="button"
                      class="del-btn"
                      aria-label="Remove year"
                      @click="removePriorContribution(selected as SpousalRrspAccount, year)"
                    >
                      <span class="icon icon-xs" aria-hidden="true">delete</span>
                    </button>
                  </td>
                </tr>
              </tbody>
            </table>
            <p v-else class="muted-note">No prior contribution years recorded.</p>
          </div>

          <div v-if="selected._type === 'RESP'" class="sub-block">
            <h3 class="sub-heading">RESP beneficiaries &amp; plan type</h3>
            <div class="checks-row">
              <label
                v-for="p in allPeople"
                :key="p.id"
                class="check-field"
              >
                <input
                  type="checkbox"
                  :checked="((selected as RespAccount).beneficiaryIds ?? []).includes(p.id)"
                  @change="(e) => toggleRespBeneficiary(selected as RespAccount, p.id, (e.target as HTMLInputElement).checked)"
                />
                <span>{{ p.name || p.id }}</span>
              </label>
            </div>
            <div class="checks-row resp-flags">
              <label class="check-field">
                <input
                  type="checkbox"
                  :checked="Boolean((selected as RespAccount).family)"
                  @change="(e) => updateAccount(selected!.id, { family: (e.target as HTMLInputElement).checked })"
                />
                <span>Family plan</span>
              </label>
              <label class="check-field">
                <input
                  type="checkbox"
                  :checked="Boolean((selected as RespAccount).specifiedPlan)"
                  @change="(e) => updateAccount(selected!.id, { specifiedPlan: (e.target as HTMLInputElement).checked })"
                />
                <span>Specified plan</span>
              </label>
              <label class="check-field">
                <input
                  type="checkbox"
                  :checked="Boolean((selected as RespAccount).rollAipToRrsp)"
                  @change="(e) => updateAccount(selected!.id, { rollAipToRrsp: (e.target as HTMLInputElement).checked })"
                />
                <span>Roll AIP to RRSP</span>
              </label>
            </div>

            <div class="grid-3 resp-balances">
              <label class="field">
                <span class="field-label">CESG grant balance</span>
                <MoneyInput
                  :model-value="(selected as RespAccount).grantBalance"
                  placeholder="$0"
                  @update:model-value="(v) => updateAccount(selected!.id, { grantBalance: v ?? undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">CLB bond balance</span>
                <MoneyInput
                  :model-value="(selected as RespAccount).clbBalance"
                  placeholder="$0"
                  @update:model-value="(v) => updateAccount(selected!.id, { clbBalance: v ?? undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">Accumulated income (AIP)</span>
                <MoneyInput
                  :model-value="(selected as RespAccount).accumulatedIncomeBalance"
                  placeholder="$0"
                  @update:model-value="(v) => updateAccount(selected!.id, { accumulatedIncomeBalance: v ?? undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">Assisted contributions</span>
                <MoneyInput
                  :model-value="(selected as RespAccount).assistedContributionsBalance"
                  placeholder="All contributions"
                  @update:model-value="(v) => updateAccount(selected!.id, { assistedContributionsBalance: v ?? undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">Assisted withdrawn year</span>
                <input
                  type="number"
                  min="1998"
                  max="2100"
                  class="text-input tabular-nums"
                  :value="(selected as RespAccount).assistedContributionsWithdrawnYear ?? ''"
                  placeholder="None"
                  @input="(e) => updateAccount(selected!.id, { assistedContributionsWithdrawnYear: parseOptionalInt((e.target as HTMLInputElement).value) })"
                />
              </label>
            </div>

            <AdvancedToggle
              v-if="((selected as RespAccount).beneficiaryIds ?? []).length > 0"
              label="Opening history by beneficiary"
              summary="Lifetime contributions, CESG/CLB, unused room, age 16/17 rule, prior EAPs"
            >
              <div
                v-if="((selected as RespAccount).beneficiaryIds ?? []).length > 1"
                class="ben-tabs"
                role="tablist"
                aria-label="RESP beneficiaries"
              >
                <button
                  v-for="benId in (selected as RespAccount).beneficiaryIds ?? []"
                  :key="benId"
                  type="button"
                  role="tab"
                  class="ben-tab-btn"
                  :class="{ active: selectedRespBeneficiary(selected as RespAccount) === benId }"
                  :aria-selected="selectedRespBeneficiary(selected as RespAccount) === benId"
                  @click="activeRespBeneficiaryByAcc[selected.id] = benId"
                >
                  {{ personName(benId) }}
                </button>
              </div>
              <div
                v-if="selectedRespBeneficiary(selected as RespAccount)"
                :key="selectedRespBeneficiary(selected as RespAccount)"
                class="ben-card"
              >
                <div class="ben-title">{{ personName(selectedRespBeneficiary(selected as RespAccount)!) }}</div>
                <div class="grid-3">
                  <label
                    v-for="bf in RESP_BENEFICIARY_MONEY_FIELDS"
                    :key="bf.key"
                    class="field"
                  >
                    <span class="field-label">{{ bf.label }}</span>
                    <MoneyInput
                      :model-value="(selected as RespAccount)[bf.key]?.[selectedRespBeneficiary(selected as RespAccount)!]"
                      placeholder="$0"
                      @update:model-value="(v) => setRespBeneficiaryMoney(selected as RespAccount, bf.key, selectedRespBeneficiary(selected as RespAccount)!, v)"
                    />
                  </label>
                  <label class="field">
                    <span class="field-label">Years with $100+ before 16</span>
                    <input
                      type="number"
                      min="0"
                      max="16"
                      class="text-input tabular-nums"
                      :value="(selected as RespAccount).yearsWithMin100BeforeAge16ByBeneficiary?.[selectedRespBeneficiary(selected as RespAccount)!] ?? ''"
                      placeholder="None"
                      @input="(e) => setRespBeneficiaryCount(selected as RespAccount, selectedRespBeneficiary(selected as RespAccount)!, (e.target as HTMLInputElement).value)"
                    />
                  </label>
                </div>

                <div class="sub-block">
                  <div class="sub-header">
                    <span class="field-label">Recent EAPs paid before start (T4A box 042)</span>
                    <button
                      type="button"
                      class="btn-secondary btn-sm"
                      @click="addRecentEap(selected as RespAccount, selectedRespBeneficiary(selected as RespAccount)!)"
                    >
                      Add EAP
                    </button>
                  </div>
                  <table v-if="recentEapsOf(selected as RespAccount, selectedRespBeneficiary(selected as RespAccount)!).length > 0" class="data-table">
                    <thead>
                      <tr>
                        <th>Date</th>
                        <th>Amount</th>
                        <th class="col-del" />
                      </tr>
                    </thead>
                    <tbody>
                      <tr
                        v-for="(eap, eIdx) in recentEapsOf(selected as RespAccount, selectedRespBeneficiary(selected as RespAccount)!)"
                        :key="eIdx"
                      >
                        <td>
                          <input
                            type="date"
                            class="text-input tabular-nums"
                            :value="eap.date"
                            aria-label="EAP date"
                            @input="(e) => updateRecentEap(selected as RespAccount, selectedRespBeneficiary(selected as RespAccount)!, eIdx, { date: (e.target as HTMLInputElement).value })"
                          />
                        </td>
                        <td>
                          <MoneyInput
                            :model-value="eap.amount"
                            placeholder="$0"
                            aria-label="EAP amount"
                            @update:model-value="(v) => updateRecentEap(selected as RespAccount, selectedRespBeneficiary(selected as RespAccount)!, eIdx, { amount: v ?? 0 })"
                          />
                        </td>
                        <td class="col-del">
                          <button
                            type="button"
                            class="del-btn"
                            aria-label="Remove EAP"
                            @click="removeRecentEap(selected as RespAccount, selectedRespBeneficiary(selected as RespAccount)!, eIdx)"
                          >
                            <span class="icon icon-xs" aria-hidden="true">delete</span>
                          </button>
                        </td>
                      </tr>
                    </tbody>
                  </table>
                  <p v-else class="muted-note">No prior EAPs recorded for this beneficiary.</p>
                </div>
              </div>
            </AdvancedToggle>
          </div>

          <AdvancedToggle
            v-if="isCashAccount(selected)"
            label="Advanced"
            summary="Minimum balance, T5 interest before start, revocable flag"
          >
            <div class="grid-3">
              <label class="field">
                <span class="field-label">Minimum balance</span>
                <MoneyInput
                  :model-value="selected.minimumBalance"
                  placeholder="None"
                  @update:model-value="(v) => updateAccount(selected!.id, { minimumBalance: v ?? undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">
                  <span>Interest before start</span>
                  <FormLineBadge label="T5 13" />
                </span>
                <MoneyInput
                  :model-value="selected.interestBeforeStart"
                  placeholder="$0"
                  @update:model-value="(v) => updateAccount(selected!.id, { interestBeforeStart: v ?? undefined })"
                />
              </label>
              <label class="check-field check-aligned">
                <input
                  type="checkbox"
                  :checked="Boolean(selected.revocable)"
                  @change="(e) => updateAccount(selected!.id, { revocable: (e.target as HTMLInputElement).checked })"
                />
                <span>Revocable in-trust (ITA s. 75(2))</span>
              </label>
            </div>
          </AdvancedToggle>
        </div>

        <div v-else-if="activeTab === 'holdings' && isInvestmentAccount(selected)" class="tab-content">
          <HoldingsEditor
            :holdings="selected.holdings"
            :breakdown="accountBreakdown(selected.id)"
            :taxable="selected._type === 'NON_REGISTERED'"
            :allow-spousal-rollover="selected._type === 'NON_REGISTERED'"
            :entity-key="selected.id"
            @update:holdings="(holdings) => updateAccount(selected!.id, { holdings })"
          />
        </div>

        <div v-else class="tab-content">
          <div class="grid-2">
            <label v-if="selected._type === 'NON_REGISTERED'" class="field">
              <span class="field-label">Distributions</span>
              <select
                class="text-input"
                :value="(selected as NonRegisteredAccount).distributions ?? 'REINVEST'"
                @change="(e) => updateAccount(selected!.id, { distributions: (e.target as HTMLSelectElement).value })"
              >
                <option value="REINVEST">Reinvest</option>
                <option value="TO_CASH">To cash holding</option>
                <option value="PAY_OUT">Pay out to cash-flow account</option>
              </select>
            </label>

            <label class="field">
              <span class="field-label">Estate disposition (passes by)</span>
              <select
                class="text-input"
                :value="selected.passesBy ?? ''"
                @change="(e) => updateAccount(selected!.id, { passesBy: (e.target as HTMLSelectElement).value || undefined })"
              >
                <option value="">Default</option>
                <option value="PRIMARY_WILL">Primary will</option>
                <option value="SECONDARY_WILL">Secondary will</option>
                <option value="OUTSIDE_ESTATE">Outside estate</option>
              </select>
            </label>
          </div>

          <template v-if="selected._type === 'NON_REGISTERED'">
            <div class="sub-block">
              <div class="sub-header">
                <h3 class="sub-heading">Scheduled capital gain realizations</h3>
                <label class="check-field">
                  <input
                    type="checkbox"
                    :checked="Boolean((selected as NonRegisteredAccount).realizeGains)"
                    @change="(e) => toggleRealizeGains(selected as NonRegisteredAccount, (e.target as HTMLInputElement).checked)"
                  />
                  <span>Enable</span>
                </label>
              </div>
              <div v-if="(selected as NonRegisteredAccount).realizeGains" class="grid-3">
                <label class="field">
                  <span class="field-label">Amount rule</span>
                  <select
                    class="text-input"
                    :value="(selected as NonRegisteredAccount).realizeGains!.amount._type === 'UNREALIZED_GAINS' ? 'UNREALIZED_GAINS' : 'FIXED'"
                    @change="(e) => setRealizeGainsAmountType(selected as NonRegisteredAccount, (e.target as HTMLSelectElement).value as 'FIXED' | 'UNREALIZED_GAINS')"
                  >
                    <option value="FIXED">Fixed annual amount</option>
                    <option value="UNREALIZED_GAINS">All unrealized gains</option>
                  </select>
                </label>
                <label
                  v-if="(selected as NonRegisteredAccount).realizeGains!.amount._type === 'FIXED'"
                  class="field"
                >
                  <span class="field-label">Annual gain amount</span>
                  <MoneyInput
                    :model-value="fixedGainAmount(selected as NonRegisteredAccount)"
                    placeholder="$0"
                    @update:model-value="(v) => updateAccount(selected!.id, { realizeGains: { ...(selected as NonRegisteredAccount).realizeGains!, amount: fixedAmount(v ?? 0) } })"
                  />
                </label>
                <div class="field">
                  <span class="field-label">Starts</span>
                  <PlanDateInput
                    compact
                    empty-label="Start of plan"
                    aria-label="Gain realization start date"
                    :model-value="(selected as NonRegisteredAccount).realizeGains!.starts"
                    @update:model-value="(v) => updateAccount(selected!.id, { realizeGains: { ...(selected as NonRegisteredAccount).realizeGains!, starts: v ?? undefined } })"
                  />
                </div>
                <div class="field">
                  <span class="field-label">Ends</span>
                  <PlanDateInput
                    compact
                    empty-label="End of plan"
                    aria-label="Gain realization end date"
                    :model-value="(selected as NonRegisteredAccount).realizeGains!.ends"
                    @update:model-value="(v) => updateAccount(selected!.id, { realizeGains: { ...(selected as NonRegisteredAccount).realizeGains!, ends: v ?? undefined } })"
                  />
                </div>
              </div>
            </div>

            <AdvancedToggle
              label="Advanced"
              summary="Slips before start (T5 / T3), revocable in-trust flag"
            >
              <div class="checks-row resp-flags">
                <label class="check-field">
                  <input
                    type="checkbox"
                    :checked="Boolean(selected.revocable)"
                    @change="(e) => updateAccount(selected!.id, { revocable: (e.target as HTMLInputElement).checked })"
                  />
                  <span>Revocable in-trust (ITA s. 75(2))</span>
                </label>
              </div>
              <div class="sub-heading-sm">T5 slips received before start</div>
              <div class="grid-3">
                <label class="field">
                  <span class="field-label"><span>Interest</span><FormLineBadge label="T5 13" /></span>
                  <MoneyInput
                    :model-value="(selected as NonRegisteredAccount).slipsBeforeStart?.t5?.interest"
                    placeholder="$0"
                    @update:model-value="(v) => updateSlips(selected as NonRegisteredAccount, 't5', 'interest', v)"
                  />
                </label>
                <label class="field">
                  <span class="field-label"><span>Eligible dividends</span><FormLineBadge label="T5 24" /></span>
                  <MoneyInput
                    :model-value="(selected as NonRegisteredAccount).slipsBeforeStart?.t5?.eligibleDividends"
                    placeholder="$0"
                    @update:model-value="(v) => updateSlips(selected as NonRegisteredAccount, 't5', 'eligibleDividends', v)"
                  />
                </label>
                <label class="field">
                  <span class="field-label"><span>Non-eligible dividends</span><FormLineBadge label="T5 10" /></span>
                  <MoneyInput
                    :model-value="(selected as NonRegisteredAccount).slipsBeforeStart?.t5?.nonEligibleDividends"
                    placeholder="$0"
                    @update:model-value="(v) => updateSlips(selected as NonRegisteredAccount, 't5', 'nonEligibleDividends', v)"
                  />
                </label>
                <label class="field">
                  <span class="field-label"><span>Capital gains dividends</span><FormLineBadge label="T5 18" /></span>
                  <MoneyInput
                    :model-value="(selected as NonRegisteredAccount).slipsBeforeStart?.t5?.capitalGainsDividends"
                    placeholder="$0"
                    @update:model-value="(v) => updateSlips(selected as NonRegisteredAccount, 't5', 'capitalGainsDividends', v)"
                  />
                </label>
                <label class="field">
                  <span class="field-label"><span>Foreign income</span><FormLineBadge label="T5 15" /></span>
                  <MoneyInput
                    :model-value="(selected as NonRegisteredAccount).slipsBeforeStart?.t5?.foreignIncome"
                    placeholder="$0"
                    @update:model-value="(v) => updateSlips(selected as NonRegisteredAccount, 't5', 'foreignIncome', v)"
                  />
                </label>
                <label class="field">
                  <span class="field-label"><span>Foreign tax paid</span><FormLineBadge label="T5 16" /></span>
                  <MoneyInput
                    :model-value="(selected as NonRegisteredAccount).slipsBeforeStart?.t5?.foreignTaxPaid"
                    placeholder="$0"
                    @update:model-value="(v) => updateSlips(selected as NonRegisteredAccount, 't5', 'foreignTaxPaid', v)"
                  />
                </label>
              </div>
              <div class="sub-heading-sm">T3 slips received before start</div>
              <div class="grid-3">
                <label class="field">
                  <span class="field-label"><span>Other income</span><FormLineBadge label="T3 26" /></span>
                  <MoneyInput
                    :model-value="(selected as NonRegisteredAccount).slipsBeforeStart?.t3?.otherIncome"
                    placeholder="$0"
                    @update:model-value="(v) => updateSlips(selected as NonRegisteredAccount, 't3', 'otherIncome', v)"
                  />
                </label>
                <label class="field">
                  <span class="field-label"><span>Eligible dividends</span><FormLineBadge label="T3 49" /></span>
                  <MoneyInput
                    :model-value="(selected as NonRegisteredAccount).slipsBeforeStart?.t3?.eligibleDividends"
                    placeholder="$0"
                    @update:model-value="(v) => updateSlips(selected as NonRegisteredAccount, 't3', 'eligibleDividends', v)"
                  />
                </label>
                <label class="field">
                  <span class="field-label"><span>Non-eligible dividends</span><FormLineBadge label="T3 23" /></span>
                  <MoneyInput
                    :model-value="(selected as NonRegisteredAccount).slipsBeforeStart?.t3?.nonEligibleDividends"
                    placeholder="$0"
                    @update:model-value="(v) => updateSlips(selected as NonRegisteredAccount, 't3', 'nonEligibleDividends', v)"
                  />
                </label>
                <label class="field">
                  <span class="field-label"><span>Capital gains</span><FormLineBadge label="T3 21" /></span>
                  <MoneyInput
                    :model-value="(selected as NonRegisteredAccount).slipsBeforeStart?.t3?.capitalGains"
                    placeholder="$0"
                    @update:model-value="(v) => updateSlips(selected as NonRegisteredAccount, 't3', 'capitalGains', v)"
                  />
                </label>
                <label class="field">
                  <span class="field-label"><span>Foreign non-business income</span><FormLineBadge label="T3 25" /></span>
                  <MoneyInput
                    :model-value="(selected as NonRegisteredAccount).slipsBeforeStart?.t3?.foreignNonBusinessIncome"
                    placeholder="$0"
                    @update:model-value="(v) => updateSlips(selected as NonRegisteredAccount, 't3', 'foreignNonBusinessIncome', v)"
                  />
                </label>
                <label class="field">
                  <span class="field-label"><span>Foreign tax paid</span><FormLineBadge label="T3 34" /></span>
                  <MoneyInput
                    :model-value="(selected as NonRegisteredAccount).slipsBeforeStart?.t3?.foreignNonBusinessIncomeTaxPaid"
                    placeholder="$0"
                    @update:model-value="(v) => updateSlips(selected as NonRegisteredAccount, 't3', 'foreignNonBusinessIncomeTaxPaid', v)"
                  />
                </label>
              </div>
            </AdvancedToggle>
          </template>
        </div>
    </SectionCard>

    <SectionCard v-else title="No accounts yet" subtitle="Add a cash, registered, or non-registered account">
      <AddMenuButton
        label="Add account"
        :items="ACCOUNT_ADD_ITEMS"
        @select="addAccountOfType"
      />
    </SectionCard>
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

.currency-pill {
  padding: 4px 10px;
  border-radius: var(--radius-full);
  background: var(--color-surface-subtle);
  border: 1px solid var(--color-border);
  color: var(--color-muted);
  font-size: 12px;
  font-weight: 500;
}

.tabs-bar {
  display: flex;
  gap: 4px;
  border-bottom: 1px solid var(--color-border);
  margin: -6px 0 16px;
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

.breakdown-line {
  margin-bottom: 12px;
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

.field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.field-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 500;
}

.year-input {
  width: 112px;
  height: 30px;
}

.check-field {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.check-aligned {
  align-self: end;
  height: 36px;
}

.checks-row {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
}

.resp-flags,
.resp-balances {
  margin-top: 12px;
}

.sub-block {
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px solid var(--color-border);
}

.sub-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}

.sub-heading {
  margin: 0;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  font-weight: 600;
}

.sub-heading-sm {
  margin: 12px 0 8px;
  font-size: 12px;
  font-weight: 600;
  color: var(--color-on-surface-variant);
}

.inline-add {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.ben-card {
  padding: 12px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: var(--color-surface);
  margin-bottom: 12px;
}

.ben-title {
  font-size: 13px;
  font-weight: 600;
  margin-bottom: 10px;
}

.data-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.data-table th,
.data-table td {
  padding: 8px 6px;
  border-bottom: 1px solid var(--color-border);
  text-align: left;
  vertical-align: middle;
}

.data-table th {
  background: var(--color-surface-subtle);
  font-size: 12px;
  font-weight: 500;
  color: var(--color-on-surface-variant);
}

.col-del {
  width: 36px;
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

.empty-note,
.muted-note {
  margin: 0;
  font-size: 13px;
  color: var(--color-muted);
}

.btn-sm {
  height: 30px;
  padding: 0 10px;
  font-size: 12px;
}

.ben-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 10px;
}

.ben-tab-btn {
  padding: 4px 12px;
  border-radius: var(--radius-full);
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface-variant);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.ben-tab-btn.active {
  background: var(--color-primary-container);
  border-color: var(--color-primary);
  color: var(--color-on-primary-container);
}
</style>
