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
import RunningCostsTable from '@/components/plan/RunningCostsTable.vue';
import CorpDividendsTable from '@/components/plan/CorpDividendsTable.vue';
import HoldingsEditor from '@/components/plan/HoldingsEditor.vue';
import { getJson } from '@/api/client';
import { Count, Money, enumLabel, parseOptionalInt } from '@/lib/format';
import type { AccountBreakdown } from '@/lib/holdings';
import { COMMON_FREQUENCIES, FREQUENCY_LABELS, fixedAmount, formatPlanAmount } from '@/lib/planAmount';
import { loadNames, provinceName, salesTaxName } from '@/stores/sources';
import { currentPlan, inputSummary, planVersion } from '@/stores/planStore';
import type { components } from '@/api/schema';

type Corporation = components['schemas']['Corporation'];
type Business = components['schemas']['Business'];
type Account = components['schemas']['Account'];
type CorporateDebt = components['schemas']['CorporateDebt'];
type InterCorporateLoan = components['schemas']['InterCorporateLoan'];
type ShareClass = components['schemas']['Corporation.ShareClass'];
type PreferredShareClass = components['schemas']['Corporation.ShareClass.Preferred'];
type Shareholder = components['schemas']['Corporation.Shareholder'];
type ShareHolding = components['schemas']['Corporation.Holding'];
type CorpFreeze = components['schemas']['Corporation.Freeze'];
type FreezeNewShares = components['schemas']['Corporation.Freeze.NewShares'];
type FrozenClassTerms = components['schemas']['Corporation.FrozenClassTerms'];
type FreezePayouts = components['schemas']['Corporation.FreezePayouts'];
type CorpTransfer = components['schemas']['Corporation.Transfer'];
type Opening = components['schemas']['Opening'];
type NotionalAccounts = components['schemas']['NotionalAccounts'];
type BalanceSheet = components['schemas']['BalanceSheet'];
type RealizeGains = components['schemas']['RealizeGains'];
type SlipsBeforeStart = components['schemas']['SlipsBeforeStart'];
type SpecifiedClassTerms = components['schemas']['Corporation.SpecifiedClassTerms'];
type ShareholderLoanAccount = components['schemas']['ShareholderLoanAccount'];
type ScheduledShareholderRepayment =
  components['schemas']['ShareholderLoanAccount.Repayment.Scheduled'];
type DueFromShareholderAccount = components['schemas']['DueFromShareholderAccount'];
type NonRegisteredAccount = components['schemas']['NonRegisteredAccount'];
type Hst = components['schemas']['Hst'];
type Growth = components['schemas']['Growth'];
type Taxpayer = components['schemas']['Taxpayer'];
type Dependant = components['schemas']['Dependant'];
type OfferedProvinces = components['schemas']['PlanProvinces.Offered'];
type CorpProvince = NonNullable<Corporation['province']>;
type CorpAccountKind =
  | 'CHEQUING'
  | 'SAVINGS'
  | 'NON_REGISTERED'
  | 'SHAREHOLDER_LOAN'
  | 'DUE_FROM_SHAREHOLDER';

type CorpTab = 'operations' | 'accounts' | 'shares' | 'opening' | 'freeze';

const BALANCE_SHEET_FIELDS: ReadonlyArray<{
  key: keyof BalanceSheet;
  label: string;
  line: string;
}> = [
  { key: 'capitalStock', label: 'Capital stock', line: 'S33 103' },
  { key: 'retainedEarnings', label: 'Retained earnings', line: 'S33 104' },
  { key: 'contributedSurplus', label: 'Contributed surplus', line: 'S33 105' },
  { key: 'otherSurpluses', label: 'Other surpluses', line: 'S33 106' },
  { key: 'reserves', label: 'Reserves', line: 'S33 101' },
  { key: 'loansAndAdvances', label: 'Loans & advances', line: 'S33 108' },
  { key: 'bondsAndMortgages', label: 'Bonds & mortgages', line: 'S33 109' },
  { key: 'dividendsDeclaredUnpaid', label: 'Dividends declared unpaid', line: 'S33 110' },
  { key: 'otherIndebtedness', label: 'Other indebtedness (>365d)', line: 'S33 111' },
  { key: 'deferredForeignExchangeGains', label: 'Deferred FX gains', line: 'S33 107' },
  { key: 'deferredForeignExchangeLosses', label: 'Deferred FX losses', line: 'S33 124' },
  { key: 'deferredTaxDebit', label: 'Deferred tax debit', line: 'S33 121' },
  { key: 'deficit', label: 'Deficit', line: 'S33 122' },
  { key: 'sharesOfOtherCorporations', label: 'Shares of other corps', line: 'S33 401' },
  { key: 'loansToOtherCorporations', label: 'Loans to other corps', line: 'S33 402' },
  { key: 'bondsOfOtherCorporations', label: 'Bonds of other corps', line: 'S33 403' },
  { key: 'financialInstitutionLongTermDebt', label: 'Long-term FI debt', line: 'S33 404' },
  { key: 'dividendsReceivable', label: 'Dividends receivable', line: 'S33 405' },
];

const BUSINESS_ADD_ITEMS: readonly AddMenuItem[] = [
  {
    id: 'CORPORATION',
    label: 'Corporation',
    description: 'Canadian-controlled private corporation (T2)',
    icon: 'domain',
  },
  {
    id: 'SOLE_PROP',
    label: 'Sole proprietorship',
    description: 'Unincorporated business income (T2125)',
    icon: 'storefront',
  },
  {
    id: 'INTER_CORP_LOAN',
    label: 'Inter-corporate loan',
    description: 'Lending between two corporations',
    icon: 'swap_horiz',
  },
];

const BUSINESS_ENTITY_ADD_ITEMS: readonly AddMenuItem[] = BUSINESS_ADD_ITEMS.filter(
  (item) => item.id !== 'INTER_CORP_LOAN',
);

const CORP_ACCOUNT_ADD_ITEMS: readonly AddMenuItem[] = [
  { id: 'CHEQUING', label: 'Chequing', group: 'Cash', icon: 'payments' },
  { id: 'SAVINGS', label: 'Savings', group: 'Cash', icon: 'savings' },
  {
    id: 'NON_REGISTERED',
    label: 'Non-registered portfolio',
    group: 'Investments',
    icon: 'trending_up',
  },
  {
    id: 'SHAREHOLDER_LOAN',
    label: 'Shareholder loan (due to)',
    group: 'Shareholder loans',
    icon: 'account_balance_wallet',
  },
  {
    id: 'DUE_FROM_SHAREHOLDER',
    label: 'Due from shareholder (s. 15(2))',
    group: 'Shareholder loans',
    icon: 'swap_horiz',
  },
];

const SHARE_CLASS_ADD_ITEMS: readonly AddMenuItem[] = [
  { id: 'COMMON', label: 'Common shares', description: 'Voting growth shares' },
  {
    id: 'DISCRETIONARY',
    label: 'Discretionary shares',
    description: 'Dividend-sprinkling class',
  },
  {
    id: 'PREFERRED',
    label: 'Preferred shares',
    description: 'Fixed redemption / freeze shares',
  },
];

const CORP_DEBT_ADD_ITEMS: readonly AddMenuItem[] = [
  { id: 'LOAN', label: 'Loan' },
  { id: 'LINE_OF_CREDIT', label: 'Line of credit' },
  { id: 'PORTFOLIO_LINE_OF_CREDIT', label: 'Portfolio LOC' },
  { id: 'HELOC', label: 'HELOC' },
  { id: 'MORTGAGE', label: 'Mortgage' },
];

const INTER_CORP_LOAN_ADD_ITEMS: readonly AddMenuItem[] = [
  { id: 'INTER_CORP_LOAN', label: 'Inter-corporate loan' },
];

const topMode = ref<'entities' | 'loans'>('entities');
const selectedKey = ref<string | null>(null);
const selectedLoanId = ref<string | null>(null);
const corpTab = ref<CorpTab>('operations');
const expandedAccountId = ref<string | null>(null);
const expandedDebtId = ref<string | null>(null);
const expandedClassId = ref<string | null>(null);
const expandedShareholderIdx = ref<number | null>(null);
const offeredCorpProvinces = ref<CorpProvince[]>([]);
const defaultProvinceCode = ref<CorpProvince | undefined>(undefined);
const newOpeningDate = reactive<Record<string, string>>({});

onMounted(async () => {
  void loadNames();
  try {
    const res = await getJson<OfferedProvinces>('/api/v1/projections/provinces');
    offeredCorpProvinces.value = res.corporations ?? [];
    defaultProvinceCode.value = res.defaultProvince;
  } catch {
    // Keep empty when backend is offline.
  }
});

watch(planVersion, () => {
  topMode.value = 'entities';
  selectedKey.value = null;
  selectedLoanId.value = null;
  corpTab.value = 'operations';
  expandedAccountId.value = null;
  expandedDebtId.value = null;
  expandedClassId.value = null;
  expandedShareholderIdx.value = null;
  for (const key of Object.keys(newOpeningDate)) delete newOpeningDate[key];
});

const corporations = computed<Corporation[]>(() => currentPlan.value.corporations ?? []);
const businesses = computed<Business[]>(() => currentPlan.value.businesses ?? []);
const interCorpLoans = computed<InterCorporateLoan[]>(
  () => currentPlan.value.interCorporateLoans ?? [],
);
const personalAccounts = computed<Account[]>(() => currentPlan.value.accounts ?? []);
const trusts = computed(() => currentPlan.value.trusts ?? []);
const allPeople = computed<Array<Taxpayer | Dependant>>(() =>
  (currentPlan.value.people ?? []).filter(
    (p): p is Taxpayer | Dependant => p._type === 'TAXPAYER' || p._type === 'DEPENDANT',
  ),
);
const taxpayers = computed<Taxpayer[]>(() =>
  allPeople.value.filter((p): p is Taxpayer => p._type === 'TAXPAYER'),
);

const shareholderHolderOptions = computed<Array<{ id: string; label: string }>>(() => [
  ...allPeople.value.map((p) => ({ id: p.id, label: p.name || p.id })),
  ...trusts.value.map((t) => ({ id: t.id, label: `${t.name || t.id} (Trust)` })),
  ...corporations.value
    .filter((c) => c.id !== selectedCorp.value?.id)
    .map((c) => ({ id: c.id, label: `${c.name || c.id} (Corp)` })),
]);

const shareholderAddItems = computed<AddMenuItem[]>(() => {
  const existing = new Set((selectedCorp.value?.shareholders ?? []).map((s) => s.holderId));
  return [
    ...allPeople.value.map((p) => ({
      id: p.id,
      label: p.name || p.id,
      group: p._type === 'TAXPAYER' ? 'Person' : 'Dependant',
      disabled: existing.has(p.id),
    })),
    ...trusts.value.map((t) => ({
      id: t.id,
      label: t.name || t.id,
      group: 'Trust',
      disabled: existing.has(t.id),
    })),
    ...corporations.value
      .filter((c) => c.id !== selectedCorp.value?.id)
      .map((c) => ({
        id: c.id,
        label: c.name || c.id,
        group: 'Corporation',
        disabled: existing.has(c.id),
      })),
  ];
});

const freezeHolderOptions = computed<Array<{ id: string; label: string }>>(() => [
  ...allPeople.value.map((p) => ({ id: p.id, label: p.name || p.id })),
  ...trusts.value.map((t) => ({ id: t.id, label: `${t.name || t.id} (Trust)` })),
]);

const freezeSubscriberAddItems = computed<AddMenuItem[]>(() => {
  const existing = new Set((selectedCorp.value?.freeze?.shareholders ?? []).map((s) => s.holderId));
  return [
    ...allPeople.value.map((p) => ({
      id: p.id,
      label: p.name || p.id,
      group: p._type === 'TAXPAYER' ? 'Person' : 'Dependant',
      disabled: existing.has(p.id),
    })),
    ...trusts.value.map((t) => ({
      id: t.id,
      label: t.name || t.id,
      group: 'Trust',
      disabled: existing.has(t.id),
    })),
  ];
});

const shareClassHoldingItems = computed<AddMenuItem[]>(() =>
  (selectedCorp.value?.shareClasses ?? []).map((sc) => ({
    id: sc.id,
    label: sc.name || sc.id,
  })),
);

function salesTaxLabel(provinceCode: string | null | undefined): string {
  const code = provinceCode ?? defaultProvinceCode.value;
  const resolved = code ? salesTaxName(code) : '';
  return resolved && resolved !== code ? resolved : 'Sales tax';
}

const corpSalesTaxName = computed<string>(() => salesTaxLabel(selectedCorp.value?.province));

const bizSalesTaxName = computed<string>(() => {
  const owner = taxpayers.value.find((p) => p.id === selectedBiz.value?.ownerId);
  return salesTaxLabel(owner?.residences?.[0]?.province);
});

const selectorItems = computed<EntityCardItem[]>(() => [
  ...corporations.value.map((c) => ({
    id: `corp:${c.id}`,
    title: c.name || c.id,
    subtitle: `Corporation · ${c.taxYearEnd ?? '--12-31'}`,
    metric: c.businessIncome?.amount ? formatPlanAmount(c.businessIncome.amount) : undefined,
    badge: 'Corp',
  })),
  ...businesses.value.map((b) => ({
    id: `biz:${b.id}`,
    title: b.name || b.id,
    subtitle: 'Sole proprietorship · T2125',
    metric: formatPlanAmount(b.businessIncome.amount),
    badge: 'T2125',
  })),
]);

const activeKey = computed<string | null>(() => {
  if (!selectorItems.value.length) return null;
  if (selectedKey.value && selectorItems.value.some((i) => i.id === selectedKey.value)) {
    return selectedKey.value;
  }
  return selectorItems.value[0]?.id ?? null;
});

const selectedCorp = computed<Corporation | null>(() => {
  if (!activeKey.value?.startsWith('corp:')) return null;
  const id = activeKey.value.slice(5);
  return corporations.value.find((c) => c.id === id) ?? null;
});

const selectedBiz = computed<Business | null>(() => {
  if (!activeKey.value?.startsWith('biz:')) return null;
  const id = activeKey.value.slice(4);
  return businesses.value.find((b) => b.id === id) ?? null;
});

const loanSelectorItems = computed<EntityCardItem[]>(() =>
  interCorpLoans.value.map((loan) => ({
    id: loan.id,
    title: loan.name || loan.id,
    subtitle: `${corpName(loan.lenderId)} → ${corpName(loan.borrowerId)}`,
    badge: 'Loan',
  })),
);

const selectedLoan = computed<InterCorporateLoan | null>(() => {
  if (!interCorpLoans.value.length) return null;
  return (
    interCorpLoans.value.find((l) => l.id === selectedLoanId.value) ??
    interCorpLoans.value[0] ??
    null
  );
});

function nextId(prefix: string, existingIds: string[]): string {
  const set = new Set(existingIds);
  let idx = existingIds.length + 1;
  while (set.has(`${prefix}-${idx}`)) idx += 1;
  return `${prefix}-${idx}`;
}

function addCorporation(): void {
  const id = nextId('corp', corporations.value.map((c) => c.id));
  const idx = corporations.value.length + 1;
  const next: Corporation = {
    id,
    name: idx === 1 ? 'OpCo' : `HoldCo ${idx}`,
    taxYearEnd: '--12-31',
  };
  currentPlan.value = { ...currentPlan.value, corporations: [...corporations.value, next] };
  topMode.value = 'entities';
  selectedKey.value = `corp:${next.id}`;
}

function addSoleProp(): void {
  const id = nextId('biz', businesses.value.map((b) => b.id));
  const idx = businesses.value.length + 1;
  const next: Business = {
    id,
    name: `Consulting ${idx}`,
    ownerId: taxpayers.value[0]?.id ?? 'p1',
    type: 'BUSINESS',
    businessIncome: { amount: fixedAmount(0) },
  };
  currentPlan.value = { ...currentPlan.value, businesses: [...businesses.value, next] };
  topMode.value = 'entities';
  selectedKey.value = `biz:${next.id}`;
}

function updateCorp(id: string, patch: Partial<Corporation>): void {
  currentPlan.value = {
    ...currentPlan.value,
    corporations: corporations.value.map((c) => (c.id === id ? { ...c, ...patch } : c)),
  };
}

function updateBiz(id: string, patch: Partial<Business>): void {
  currentPlan.value = {
    ...currentPlan.value,
    businesses: businesses.value.map((b) => (b.id === id ? { ...b, ...patch } : b)),
  };
}

function removeCorp(id: string): void {
  currentPlan.value = {
    ...currentPlan.value,
    corporations: corporations.value.filter((c) => c.id !== id),
  };
  selectedKey.value = null;
}

function removeBiz(id: string): void {
  currentPlan.value = {
    ...currentPlan.value,
    businesses: businesses.value.filter((b) => b.id !== id),
  };
  selectedKey.value = null;
}

function corpAccountLabel(type: Account['_type']): string {
  switch (type) {
    case 'CHEQUING':
      return 'Chequing';
    case 'SAVINGS':
      return 'Savings';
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

function corpAccountBreakdown(id: string): AccountBreakdown | undefined {
  return inputSummary.value?.accounts?.corporateByAccount?.[id];
}

function addCorpAccount(corp: Corporation, kind: CorpAccountKind): void {
  const existing = corp.accounts ?? [];
  const id = nextId(`${corp.id}-${kind.toLowerCase()}`, existing.map((a) => a.id));
  const shareholderId = taxpayers.value[0]?.id ?? 'p1';
  let next: Account;
  switch (kind) {
    case 'CHEQUING':
      next = {
        _type: 'CHEQUING',
        id,
        name: 'Operating chequing',
        balance: 0,
        cashFlowAccount: existing.length === 0,
      };
      break;
    case 'SAVINGS':
      next = { _type: 'SAVINGS', id, name: 'Savings', balance: 0 };
      break;
    case 'NON_REGISTERED':
      next = {
        _type: 'NON_REGISTERED',
        id,
        name: 'Corporate portfolio',
        distributions: 'REINVEST',
        holdings: { _type: 'SUMMARY', balance: 0 },
      };
      break;
    case 'SHAREHOLDER_LOAN':
      next = {
        _type: 'SHAREHOLDER_LOAN',
        id,
        name: 'Shareholder loan',
        shareholderId,
        balance: 0,
        repayment: { _type: 'ON_DEMAND' },
      };
      break;
    case 'DUE_FROM_SHAREHOLDER':
      next = {
        _type: 'DUE_FROM_SHAREHOLDER',
        id,
        name: 'Due from shareholder',
        shareholderId,
        advances: [],
      };
      break;
  }
  updateCorp(corp.id, { accounts: [...existing, next] });
  expandedAccountId.value = next.id;
}

function updateCorpAccount(corp: Corporation, accId: string, patch: Record<string, unknown>): void {
  updateCorp(corp.id, {
    accounts: (corp.accounts ?? []).map((a) => (a.id === accId ? ({ ...a, ...patch } as Account) : a)),
  });
}

function removeCorpAccount(corp: Corporation, accId: string): void {
  updateCorp(corp.id, {
    accounts: (corp.accounts ?? []).filter((a) => a.id !== accId),
  });
  if (expandedAccountId.value === accId) expandedAccountId.value = null;
}

function fixedGainAmount(acc: NonRegisteredAccount): number | null {
  const amt = acc.realizeGains?.amount;
  return amt?._type === 'FIXED' ? amt.value : null;
}

function toggleCorpRealizeGains(
  corp: Corporation,
  acc: NonRegisteredAccount,
  enabled: boolean,
): void {
  updateCorpAccount(corp, acc.id, {
    realizeGains: enabled ? ({ amount: fixedAmount(0) } satisfies RealizeGains) : undefined,
  });
}

function updateCorpSlips(
  corp: Corporation,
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
  updateCorpAccount(corp, acc.id, {
    slipsBeforeStart: next.t5 || next.t3 ? next : undefined,
  });
}

function updatePreferredSpecifiedTerms(
  corp: Corporation,
  sc: PreferredShareClass,
  patch: Partial<SpecifiedClassTerms>,
): void {
  const base: SpecifiedClassTerms = sc.specifiedClassTerms ?? {
    issueDate: currentPlan.value.startDate ?? '2026-01-01',
    considerationFairMarketValue: 0,
    maximumDividendRate: 0.05,
  };
  updateShareClass(corp, sc.id, { specifiedClassTerms: { ...base, ...patch } });
}

function updateCorpDebt(corp: Corporation, debtId: string, patch: Partial<CorporateDebt>): void {
  updateCorp(corp.id, {
    debts: (corp.debts ?? []).map((d) => (d.id === debtId ? { ...d, ...patch } : d)),
  });
}

function addCorpDebt(
  corp: Corporation,
  type: NonNullable<CorporateDebt['type']> = 'LOAN',
): void {
  const existing = corp.debts ?? [];
  const id = nextId('cdebt', existing.map((d) => d.id));
  const next: CorporateDebt = {
    id,
    name: `Debt ${existing.length + 1}`,
    type,
    balance: 0,
    interestRate: 0.05,
    frequency: 'MONTHLY',
    interestDeductible: true,
  };
  updateCorp(corp.id, { debts: [...existing, next] });
  expandedDebtId.value = next.id;
}

function removeCorpDebt(corp: Corporation, debtId: string): void {
  updateCorp(corp.id, { debts: (corp.debts ?? []).filter((d) => d.id !== debtId) });
  if (expandedDebtId.value === debtId) expandedDebtId.value = null;
}

function addShareClass(corp: Corporation, kind: ShareClass['_type']): void {
  const existing = corp.shareClasses ?? [];
  const id = nextId(kind.toLowerCase(), existing.map((sc) => sc.id));
  const next: ShareClass =
    kind === 'PREFERRED'
      ? { _type: 'PREFERRED', id, name: `Preferred ${existing.length + 1}` }
      : kind === 'DISCRETIONARY'
        ? { _type: 'DISCRETIONARY', id, name: `Discretionary ${existing.length + 1}` }
        : { _type: 'COMMON', id, name: `Common ${existing.length + 1}`, remainingProperty: true };
  updateCorp(corp.id, { shareClasses: [...existing, next] });
  expandedClassId.value = next.id;
}

function updateShareClass(corp: Corporation, classId: string, patch: Record<string, unknown>): void {
  updateCorp(corp.id, {
    shareClasses: (corp.shareClasses ?? []).map((sc) =>
      sc.id === classId ? ({ ...sc, ...patch } as ShareClass) : sc,
    ),
  });
}

function removeShareClass(corp: Corporation, classId: string): void {
  updateCorp(corp.id, {
    shareClasses: (corp.shareClasses ?? []).filter((sc) => sc.id !== classId),
  });
  if (expandedClassId.value === classId) expandedClassId.value = null;
}

function addShareholder(corp: Corporation, holderIdArg?: string): void {
  const existing = corp.shareholders ?? [];
  const holderId =
    holderIdArg ?? shareholderHolderOptions.value[0]?.id ?? taxpayers.value[0]?.id ?? 'p1';
  const next: Shareholder = { holderId, holdings: [] };
  updateCorp(corp.id, { shareholders: [...existing, next] });
  expandedShareholderIdx.value = existing.length;
}

function updateShareholder(corp: Corporation, idx: number, patch: Partial<Shareholder>): void {
  const list = [...(corp.shareholders ?? [])];
  const row = list[idx];
  if (!row) return;
  list[idx] = { ...row, ...patch };
  updateCorp(corp.id, { shareholders: list });
}

function removeShareholder(corp: Corporation, idx: number): void {
  updateCorp(corp.id, {
    shareholders: (corp.shareholders ?? []).filter((_, i) => i !== idx),
  });
  expandedShareholderIdx.value = null;
}

function addShareHolding(corp: Corporation, shIdx: number, shareClassId?: string): void {
  const sh = corp.shareholders?.[shIdx];
  const targetClass = shareClassId ?? corp.shareClasses?.[0]?.id ?? '';
  if (!sh || !targetClass) return;
  const holdings = [...(sh.holdings ?? []), { shareClassId: targetClass, shares: 100 }];
  updateShareholder(corp, shIdx, { holdings });
}

function updateShareHolding(
  corp: Corporation,
  shIdx: number,
  hIdx: number,
  patch: Partial<ShareHolding>,
): void {
  const sh = corp.shareholders?.[shIdx];
  if (!sh) return;
  const holdings = [...(sh.holdings ?? [])];
  const row = holdings[hIdx];
  if (!row) return;
  holdings[hIdx] = { ...row, ...patch };
  updateShareholder(corp, shIdx, { holdings });
}

function removeShareHolding(corp: Corporation, shIdx: number, hIdx: number): void {
  const sh = corp.shareholders?.[shIdx];
  if (!sh) return;
  updateShareholder(corp, shIdx, {
    holdings: (sh.holdings ?? []).filter((_, i) => i !== hIdx),
  });
}

function addTransfer(corp: Corporation): void {
  const list = corp.transfers ?? [];
  const next: CorpTransfer = {
    date: currentPlan.value.startDate ?? '2026-01-01',
    transferorId: taxpayers.value[0]?.id ?? 'p1',
    shareClassId: corp.shareClasses?.[0]?.id ?? '',
    shares: 100,
    value: 0,
  };
  updateCorp(corp.id, { transfers: [...list, next] });
}

function updateTransfer(corp: Corporation, idx: number, patch: Partial<CorpTransfer>): void {
  const list = [...(corp.transfers ?? [])];
  const row = list[idx];
  if (!row) return;
  list[idx] = { ...row, ...patch };
  updateCorp(corp.id, { transfers: list });
}

function removeTransfer(corp: Corporation, idx: number): void {
  updateCorp(corp.id, { transfers: (corp.transfers ?? []).filter((_, i) => i !== idx) });
}

function updateOpening(corp: Corporation, patch: Partial<Opening>): void {
  updateCorp(corp.id, { opening: { ...(corp.opening ?? {}), ...patch } });
}

function updateNotional(corp: Corporation, patch: Partial<NotionalAccounts>): void {
  updateOpening(corp, { notional: { ...(corp.opening?.notional ?? {}), ...patch } });
}

function updateBalanceSheet(corp: Corporation, key: keyof BalanceSheet, value: number | null): void {
  const next: BalanceSheet = { ...(corp.opening?.balanceSheet ?? {}) };
  if (value === null) {
    delete next[key];
  } else {
    next[key] = value;
  }
  updateOpening(corp, { balanceSheet: Object.keys(next).length > 0 ? next : undefined });
}

type OpeningMapKey = 'nonCapitalLossesByYear' | 'netCapitalLosses' | 'donations';

function openingMapEntries(corp: Corporation, key: OpeningMapKey): Array<[string, number]> {
  return Object.entries(corp.opening?.[key] ?? {}).sort(([a], [b]) => b.localeCompare(a));
}

function addOpeningMapEntry(corp: Corporation, key: OpeningMapKey): void {
  const inputKey = `${corp.id}:${key}`;
  const date = (newOpeningDate[inputKey] ?? '').trim();
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) return;
  const map = { ...(corp.opening?.[key] ?? {}) };
  if (!(date in map)) map[date] = 0;
  updateOpening(corp, { [key]: map });
  newOpeningDate[inputKey] = '';
}

function setOpeningMapEntry(
  corp: Corporation,
  key: OpeningMapKey,
  date: string,
  value: number | null,
): void {
  const map = { ...(corp.opening?.[key] ?? {}) };
  if (value === null) {
    delete map[date];
  } else {
    map[date] = value;
  }
  updateOpening(corp, { [key]: Object.keys(map).length > 0 ? map : undefined });
}

function toggleFreeze(corp: Corporation, enabled: boolean): void {
  if (!enabled) {
    updateCorp(corp.id, { freeze: undefined });
    return;
  }
  const next: CorpFreeze = {
    freezes: { _type: 'DATE', date: currentPlan.value.startDate ?? '2026-01-01' },
    shareholders: [],
  };
  updateCorp(corp.id, { freeze: next });
}

function updateFreeze(corp: Corporation, patch: Partial<CorpFreeze>): void {
  if (!corp.freeze) return;
  updateCorp(corp.id, { freeze: { ...corp.freeze, ...patch } });
}

function addFreezeShareholder(corp: Corporation, holderIdArg?: string): void {
  if (!corp.freeze) return;
  const holderId = holderIdArg ?? freezeHolderOptions.value[0]?.id ?? taxpayers.value[0]?.id ?? 'p1';
  const next: FreezeNewShares = { holderId, shares: 100 };
  updateFreeze(corp, { shareholders: [...(corp.freeze.shareholders ?? []), next] });
}

function updateFreezeShareholder(
  corp: Corporation,
  idx: number,
  patch: Partial<FreezeNewShares>,
): void {
  if (!corp.freeze) return;
  const list = [...(corp.freeze.shareholders ?? [])];
  const row = list[idx];
  if (!row) return;
  list[idx] = { ...row, ...patch };
  updateFreeze(corp, { shareholders: list });
}

function removeFreezeShareholder(corp: Corporation, idx: number): void {
  if (!corp.freeze) return;
  updateFreeze(corp, {
    shareholders: (corp.freeze.shareholders ?? []).filter((_, i) => i !== idx),
  });
}

function setFreezePayoutMode(corp: Corporation, mode: string): void {
  if (!mode) {
    updateCorp(corp.id, { freezePayouts: undefined });
  } else if (mode === 'CLASSIC') {
    updateCorp(corp.id, { freezePayouts: { _type: 'CLASSIC' } satisfies FreezePayouts });
  } else if (mode === 'WASTING') {
    updateCorp(corp.id, { freezePayouts: { _type: 'WASTING' } satisfies FreezePayouts });
  }
}

function updateFreezeTerms(corp: Corporation, patch: Partial<FrozenClassTerms>): void {
  if (!corp.freeze) return;
  const base: FrozenClassTerms = corp.freeze.specifiedClassTerms ?? {
    considerationFairMarketValue: 0,
    maximumDividendRate: 0.05,
  };
  updateFreeze(corp, { specifiedClassTerms: { ...base, ...patch } });
}

function updateHst(
  target: 'corp' | 'biz',
  id: string,
  current: Hst | undefined,
  patch: Partial<Hst>,
): void {
  const next: Hst = { revenue: 0, ...(current ?? {}), ...patch };
  if (target === 'corp') {
    const corp = corporations.value.find((c) => c.id === id);
    if (!corp) return;
    updateCorp(id, {
      businessIncome: { ...(corp.businessIncome ?? { amount: fixedAmount(0) }), hst: next },
    });
  } else {
    const biz = businesses.value.find((b) => b.id === id);
    if (!biz) return;
    updateBiz(id, { businessIncome: { ...biz.businessIncome, hst: next } });
  }
}

function setGrowthOnFixed(
  current: Growth | undefined,
  type: string,
): Growth | undefined {
  switch (type) {
    case 'INFLATION':
      return { _type: 'INFLATION' };
    case 'NONE':
      return { _type: 'NONE' };
    case 'WAGES':
      return { _type: 'WAGES' };
    case 'SHELTER':
      return { _type: 'SHELTER' };
    case 'RATE':
      return current?._type === 'RATE' ? current : { _type: 'RATE', rate: 0.02 };
    default:
      return undefined;
  }
}

function addInterCorpLoan(): void {
  const id = nextId('ic-loan', interCorpLoans.value.map((l) => l.id));
  const lenderId = corporations.value[0]?.id ?? '';
  const borrowerId = corporations.value[1]?.id ?? lenderId;
  const next: InterCorporateLoan = {
    id,
    name: `Loan ${interCorpLoans.value.length + 1}`,
    lenderId,
    borrowerId,
    interestRate: 0.05,
    interestDeductible: true,
    advances: [],
    repayments: [],
  };
  currentPlan.value = {
    ...currentPlan.value,
    interCorporateLoans: [...interCorpLoans.value, next],
  };
  topMode.value = 'loans';
  selectedLoanId.value = next.id;
}

function onAddBusinessItem(id: string): void {
  switch (id) {
    case 'CORPORATION':
      topMode.value = 'entities';
      addCorporation();
      break;
    case 'SOLE_PROP':
      topMode.value = 'entities';
      addSoleProp();
      break;
    case 'INTER_CORP_LOAN':
      topMode.value = 'loans';
      addInterCorpLoan();
      break;
  }
}

function updateInterCorpLoan(id: string, patch: Partial<InterCorporateLoan>): void {
  currentPlan.value = {
    ...currentPlan.value,
    interCorporateLoans: interCorpLoans.value.map((l) => (l.id === id ? { ...l, ...patch } : l)),
  };
}

function removeInterCorpLoan(id: string): void {
  currentPlan.value = {
    ...currentPlan.value,
    interCorporateLoans: interCorpLoans.value.filter((l) => l.id !== id),
  };
  selectedLoanId.value = null;
}

function holderLabel(id: string): string {
  return shareholderHolderOptions.value.find((o) => o.id === id)?.label || id;
}

function corpName(id: string): string {
  return corporations.value.find((c) => c.id === id)?.name || id;
}

function scheduledAfterMonths(acc: ShareholderLoanAccount): number {
  const rep = acc.repayment;
  if (rep?._type === 'SCHEDULED') {
    return (rep as ScheduledShareholderRepayment).afterMonths ?? 0;
  }
  return 0;
}
</script>

<template>
  <div class="businesses-view">
    <PageHeader
      title="Businesses"
      subtitle="Corporations, sole proprietorships (T2125), and inter-corporate loans"
      guide="corporations"
    >
      <template #actions>
        <AddMenuButton
          label="Add"
          :items="BUSINESS_ADD_ITEMS"
          @select="onAddBusinessItem"
        />
      </template>
    </PageHeader>

    <div class="view-tabs" role="tablist">
      <button
        type="button"
        role="tab"
        class="tab-btn"
        :class="{ active: topMode === 'entities' }"
        @click="topMode = 'entities'"
      >
        Corporations &amp; businesses ({{ Count.format(corporations.length) }} / {{ Count.format(businesses.length) }})
      </button>
      <button
        type="button"
        role="tab"
        class="tab-btn"
        :class="{ active: topMode === 'loans' }"
        @click="topMode = 'loans'"
      >
        Inter-corporate loans ({{ Count.format(interCorpLoans.length) }})
      </button>
    </div>

    <template v-if="topMode === 'entities'">
      <EntitySelector
        v-if="selectorItems.length > 0"
        :items="selectorItems"
        :selected-id="activeKey"
        @select="(id) => (selectedKey = id)"
      />

      <SectionCard
        v-if="selectedCorp"
        :title="selectedCorp.name || selectedCorp.id"
        subtitle="Canadian-controlled private corporation"
        accent="selected"
      >
        <template #actions>
          <button type="button" class="btn-danger" @click="removeCorp(selectedCorp.id)">
            <span class="icon icon-sm" aria-hidden="true">delete</span>
            <span>Delete</span>
          </button>
        </template>

        <div class="tabs-bar" role="tablist">
          <button
            type="button"
            role="tab"
            class="tab-btn"
            :class="{ active: corpTab === 'operations' }"
            @click="corpTab = 'operations'"
          >
            Business &amp; operations
          </button>
          <button
            type="button"
            role="tab"
            class="tab-btn"
            :class="{ active: corpTab === 'accounts' }"
            @click="corpTab = 'accounts'"
          >
            Accounts ({{ Count.format(selectedCorp.accounts?.length ?? 0) }}) &amp; debts ({{ Count.format(selectedCorp.debts?.length ?? 0) }})
          </button>
          <button
            type="button"
            role="tab"
            class="tab-btn"
            :class="{ active: corpTab === 'shares' }"
            @click="corpTab = 'shares'"
          >
            Shares &amp; dividends
          </button>
          <button
            type="button"
            role="tab"
            class="tab-btn"
            :class="{ active: corpTab === 'opening' }"
            @click="corpTab = 'opening'"
          >
            Opening &amp; tax
          </button>
          <button
            type="button"
            role="tab"
            class="tab-btn"
            :class="{ active: corpTab === 'freeze' }"
            @click="corpTab = 'freeze'"
          >
            Freeze &amp; closing
          </button>
        </div>

        <div v-if="corpTab === 'operations'">
          <div class="grid-3">
            <label class="field">
              <span class="field-label">Corporation name</span>
              <input
                type="text"
                class="text-input"
                :value="selectedCorp.name ?? ''"
                @input="(e) => updateCorp(selectedCorp!.id, { name: (e.target as HTMLInputElement).value })"
              />
            </label>

            <label class="field">
              <span class="field-label">Province</span>
              <select
                class="text-input"
                :value="selectedCorp.province ?? ''"
                @change="(e) => updateCorp(selectedCorp!.id, { province: ((e.target as HTMLSelectElement).value || undefined) as CorpProvince | undefined })"
              >
                <option value="">
                  Default{{ defaultProvinceCode ? `: ${provinceName(defaultProvinceCode)}` : '' }}
                </option>
                <option v-for="code in offeredCorpProvinces" :key="code" :value="code">
                  {{ provinceName(code) }} ({{ code }})
                </option>
              </select>
            </label>

            <label class="field">
              <span class="field-label"><span>Fiscal year-end</span><FormLineBadge label="T2 061" /></span>
              <input
                type="text"
                class="text-input tabular-nums"
                :value="selectedCorp.taxYearEnd ?? '--12-31'"
                placeholder="--12-31"
                @input="(e) => updateCorp(selectedCorp!.id, { taxYearEnd: (e.target as HTMLInputElement).value || undefined })"
              />
            </label>

            <label class="field">
              <span class="field-label">Associated group</span>
              <input
                type="text"
                class="text-input"
                :value="selectedCorp.associatedGroup ?? ''"
                placeholder="None"
                @input="(e) => updateCorp(selectedCorp!.id, { associatedGroup: (e.target as HTMLInputElement).value || undefined })"
              />
            </label>

            <label class="field">
              <span class="field-label">Tax instalments</span>
              <select
                class="text-input"
                :value="selectedCorp.instalments ?? ''"
                @change="(e) => updateCorp(selectedCorp!.id, { instalments: ((e.target as HTMLSelectElement).value || undefined) as Corporation['instalments'] })"
              >
                <option value="">Automatic</option>
                <option value="MONTHLY">Monthly</option>
                <option value="QUARTERLY">Quarterly</option>
                <option value="NONE">None</option>
              </select>
            </label>

            <label class="field">
              <span class="field-label">Cash-flow top-up timing</span>
              <select
                class="text-input"
                :value="selectedCorp.topUp ?? ''"
                @change="(e) => updateCorp(selectedCorp!.id, { topUp: ((e.target as HTMLSelectElement).value || undefined) as Corporation['topUp'] })"
              >
                <option value="">Default</option>
                <option value="DAILY">Daily</option>
                <option value="MONTHLY">Monthly</option>
              </select>
            </label>

            <label class="field">
              <span class="field-label">
                <span>Business income / yr</span>
                <FormLineBadge label="T2 530" />
              </span>
              <MoneyInput
                :model-value="selectedCorp.businessIncome?.amount?._type === 'FIXED' ? selectedCorp.businessIncome.amount.value : null"
                placeholder="$0"
                @update:model-value="(v) => updateCorp(selectedCorp!.id, { businessIncome: { ...(selectedCorp!.businessIncome ?? {}), amount: { _type: 'FIXED', value: v ?? 0, growth: selectedCorp!.businessIncome?.amount?._type === 'FIXED' ? selectedCorp!.businessIncome.amount.growth : undefined } } })"
              />
            </label>

            <div class="field">
              <span class="field-label">Starts</span>
              <PlanDateInput
                compact
                empty-label="Start of plan"
                aria-label="Business income start date"
                :model-value="selectedCorp.businessIncome?.starts"
                @update:model-value="(v) => updateCorp(selectedCorp!.id, { businessIncome: { ...(selectedCorp!.businessIncome ?? { amount: fixedAmount(0) }), starts: v ?? undefined } })"
              />
            </div>

            <div class="field">
              <span class="field-label">Ends</span>
              <PlanDateInput
                compact
                empty-label="When corp closes"
                aria-label="Business income end date"
                :model-value="selectedCorp.businessIncome?.ends"
                @update:model-value="(v) => updateCorp(selectedCorp!.id, { businessIncome: { ...(selectedCorp!.businessIncome ?? { amount: fixedAmount(0) }), ends: v ?? undefined } })"
              />
            </div>
          </div>

          <RunningCostsTable
            :model-value="selectedCorp.runningCosts"
            :entity-key="selectedCorp.id"
            show-deductible-from
            @update:model-value="(v) => updateCorp(selectedCorp!.id, { runningCosts: v })"
          />

          <AdvancedToggle
            label="Advanced"
            :summary="`Income before start, ${corpSalesTaxName} method & reporting`"
          >
            <div class="sub-heading-sm">Before plan start</div>
            <div class="grid-3">
              <label class="field">
                <span class="field-label">Business income before start</span>
                <MoneyInput
                  :model-value="selectedCorp.beforeStart?.businessIncome"
                  placeholder="$0"
                  @update:model-value="(v) => updateCorp(selectedCorp!.id, { beforeStart: { ...(selectedCorp!.beforeStart ?? {}), businessIncome: v ?? undefined } })"
                />
              </label>
              <label class="field">
                <span class="field-label">Expenses before start</span>
                <MoneyInput
                  :model-value="selectedCorp.beforeStart?.expenses"
                  placeholder="$0"
                  @update:model-value="(v) => updateCorp(selectedCorp!.id, { beforeStart: { ...(selectedCorp!.beforeStart ?? {}), expenses: v ?? undefined } })"
                />
              </label>
            </div>

            <div class="sub-heading-sm">{{ corpSalesTaxName }}</div>
            <div class="grid-3">
              <label class="field">
                <span class="field-label">Method</span>
                <select
                  class="text-input"
                  :value="selectedCorp.businessIncome?.hst?.method ?? ''"
                  @change="(e) => updateHst('corp', selectedCorp!.id, selectedCorp!.businessIncome?.hst, { method: ((e.target as HTMLSelectElement).value || undefined) as Hst['method'] })"
                >
                  <option value="">Not registered</option>
                  <option value="REGULAR">Regular method</option>
                  <option value="QUICK">Quick method</option>
                </select>
              </label>
              <label class="field">
                <span class="field-label">Business type</span>
                <select
                  class="text-input"
                  :value="selectedCorp.businessIncome?.hst?.businessType ?? 'SERVICES'"
                  @change="(e) => updateHst('corp', selectedCorp!.id, selectedCorp!.businessIncome?.hst, { businessType: (e.target as HTMLSelectElement).value as Hst['businessType'] })"
                >
                  <option value="SERVICES">Services</option>
                  <option value="GOODS_FOR_RESALE">Goods for resale</option>
                </select>
              </label>
              <label class="field">
                <span class="field-label">Reporting period</span>
                <select
                  class="text-input"
                  :value="selectedCorp.businessIncome?.hst?.reportingPeriod ?? ''"
                  @change="(e) => updateHst('corp', selectedCorp!.id, selectedCorp!.businessIncome?.hst, { reportingPeriod: ((e.target as HTMLSelectElement).value || undefined) as Hst['reportingPeriod'] })"
                >
                  <option value="">Automatic</option>
                  <option value="ANNUAL">Annual</option>
                  <option value="QUARTERLY">Quarterly</option>
                  <option value="MONTHLY">Monthly</option>
                </select>
              </label>
              <label class="field">
                <span class="field-label">{{ corpSalesTaxName }} revenue / yr</span>
                <MoneyInput
                  :model-value="selectedCorp.businessIncome?.hst?.revenue"
                  placeholder="$0"
                  @update:model-value="(v) => updateHst('corp', selectedCorp!.id, selectedCorp!.businessIncome?.hst, { revenue: v ?? 0 })"
                />
              </label>
              <label class="field">
                <span class="field-label">Taxable expenses / yr</span>
                <MoneyInput
                  :model-value="selectedCorp.businessIncome?.hst?.taxableExpenses"
                  placeholder="$0"
                  @update:model-value="(v) => updateHst('corp', selectedCorp!.id, selectedCorp!.businessIncome?.hst, { taxableExpenses: v ?? undefined })"
                />
              </label>
            </div>
          </AdvancedToggle>
        </div>

        <div v-else-if="corpTab === 'accounts'" class="stack">
          <div class="sub-block first">
            <div class="sub-header">
              <h3 class="sub-heading">Corporate accounts</h3>
              <AddMenuButton
                variant="secondary"
                size="sm"
                label="Add account"
                :items="CORP_ACCOUNT_ADD_ITEMS"
                @select="(kind) => addCorpAccount(selectedCorp!, kind as CorpAccountKind)"
              />
            </div>

            <table v-if="(selectedCorp.accounts?.length ?? 0) > 0" class="data-table">
              <thead>
                <tr>
                  <th>Name</th>
                  <th>Type</th>
                  <th>Balance</th>
                  <th class="col-actions" />
                </tr>
              </thead>
              <tbody>
                <template v-for="acc in selectedCorp.accounts ?? []" :key="acc.id">
                  <tr>
                    <td>
                      <input
                        type="text"
                        class="text-input"
                        :value="acc.name ?? ''"
                        :placeholder="acc.id"
                        aria-label="Account name"
                        @input="(e) => updateCorpAccount(selectedCorp!, acc.id, { name: (e.target as HTMLInputElement).value })"
                      />
                    </td>
                    <td>{{ corpAccountLabel(acc._type) }}</td>
                    <td class="col-money tabular-nums">{{ Money.format(corpAccountBreakdown(acc.id)?.total) }}</td>
                    <td class="col-actions">
                      <button
                        type="button"
                        class="icon-btn"
                        :aria-expanded="expandedAccountId === acc.id"
                        :aria-label="expandedAccountId === acc.id ? 'Collapse account details' : 'Edit account details'"
                        :title="expandedAccountId === acc.id ? 'Collapse' : 'Edit details'"
                        @click="expandedAccountId = expandedAccountId === acc.id ? null : acc.id"
                      >
                        <span class="icon icon-xs" aria-hidden="true">
                          {{ expandedAccountId === acc.id ? 'expand_less' : 'tune' }}
                        </span>
                      </button>
                      <button
                        type="button"
                        class="del-btn"
                        aria-label="Remove account"
                        @click="removeCorpAccount(selectedCorp!, acc.id)"
                      >
                        <span class="icon icon-xs" aria-hidden="true">delete</span>
                      </button>
                    </td>
                  </tr>
                  <tr v-if="expandedAccountId === acc.id" class="detail-row">
                    <td colspan="4">
                      <template v-if="acc._type === 'CHEQUING' || acc._type === 'SAVINGS'">
                        <div class="grid-3">
                          <label class="field">
                            <span class="field-label">Balance</span>
                            <MoneyInput
                              :model-value="acc.balance"
                              placeholder="$0"
                              @update:model-value="(v) => updateCorpAccount(selectedCorp!, acc.id, { balance: v ?? 0 })"
                            />
                          </label>
                          <label class="field">
                            <span class="field-label">Interest rate</span>
                            <RateInput
                              :model-value="acc.annualReturnRate"
                              placeholder="Default"
                              @update:model-value="(v) => updateCorpAccount(selectedCorp!, acc.id, { annualReturnRate: v ?? undefined })"
                            />
                          </label>
                          <label class="field">
                            <span class="field-label">Minimum balance</span>
                            <MoneyInput
                              :model-value="acc.minimumBalance"
                              placeholder="None"
                              @update:model-value="(v) => updateCorpAccount(selectedCorp!, acc.id, { minimumBalance: v ?? undefined })"
                            />
                          </label>
                          <label class="field">
                            <span class="field-label">Interest before start (T5 13)</span>
                            <MoneyInput
                              :model-value="acc.interestBeforeStart"
                              placeholder="$0"
                              @update:model-value="(v) => updateCorpAccount(selectedCorp!, acc.id, { interestBeforeStart: v ?? undefined })"
                            />
                          </label>
                          <label class="check-field check-aligned">
                            <input
                              type="checkbox"
                              :checked="Boolean(acc.cashFlowAccount)"
                              @change="(e) => updateCorpAccount(selectedCorp!, acc.id, { cashFlowAccount: (e.target as HTMLInputElement).checked })"
                            />
                            <span>Cash-flow account</span>
                          </label>
                        </div>
                      </template>

                      <template v-else-if="acc._type === 'NON_REGISTERED'">
                        <div class="grid-3">
                          <label class="field">
                            <span class="field-label">Distributions</span>
                            <select
                              class="text-input"
                              :value="(acc as NonRegisteredAccount).distributions ?? 'REINVEST'"
                              @change="(e) => updateCorpAccount(selectedCorp!, acc.id, { distributions: (e.target as HTMLSelectElement).value })"
                            >
                              <option value="REINVEST">Reinvest</option>
                              <option value="TO_CASH">To cash holding</option>
                              <option value="PAY_OUT">Pay out to cash-flow account</option>
                            </select>
                          </label>
                        </div>

                        <HoldingsEditor
                          class="sub-block-sm"
                          :holdings="(acc as NonRegisteredAccount).holdings"
                          :breakdown="corpAccountBreakdown(acc.id)"
                          :entity-key="`${selectedCorp.id}:${acc.id}`"
                          taxable
                          @update:holdings="(holdings) => updateCorpAccount(selectedCorp!, acc.id, { holdings })"
                        />

                        <AdvancedToggle label="Advanced" summary="Realize gains, T5/T3 slips before start">
                          <div class="checks-row">
                            <label class="check-field">
                              <input
                                type="checkbox"
                                :checked="Boolean((acc as NonRegisteredAccount).realizeGains)"
                                @change="(e) => toggleCorpRealizeGains(selectedCorp!, acc as NonRegisteredAccount, (e.target as HTMLInputElement).checked)"
                              />
                              <span>Enable scheduled gain realizations</span>
                            </label>
                          </div>
                          <div v-if="(acc as NonRegisteredAccount).realizeGains" class="grid-3 sub-block-sm">
                            <label class="field">
                              <span class="field-label">Annual amount</span>
                              <MoneyInput
                                :model-value="fixedGainAmount(acc as NonRegisteredAccount)"
                                placeholder="$0"
                                @update:model-value="(v) => updateCorpAccount(selectedCorp!, acc.id, { realizeGains: { ...(acc as NonRegisteredAccount).realizeGains!, amount: fixedAmount(v ?? 0) } })"
                              />
                            </label>
                            <div class="field">
                              <span class="field-label">Starts</span>
                              <PlanDateInput
                                compact
                                empty-label="Start"
                                aria-label="Gain realization start date"
                                :model-value="(acc as NonRegisteredAccount).realizeGains!.starts"
                                @update:model-value="(v) => updateCorpAccount(selectedCorp!, acc.id, { realizeGains: { ...(acc as NonRegisteredAccount).realizeGains!, starts: v ?? undefined } })"
                              />
                            </div>
                            <div class="field">
                              <span class="field-label">Ends</span>
                              <PlanDateInput
                                compact
                                empty-label="End"
                                aria-label="Gain realization end date"
                                :model-value="(acc as NonRegisteredAccount).realizeGains!.ends"
                                @update:model-value="(v) => updateCorpAccount(selectedCorp!, acc.id, { realizeGains: { ...(acc as NonRegisteredAccount).realizeGains!, ends: v ?? undefined } })"
                              />
                            </div>
                          </div>
                          <div class="sub-heading-sm">Slips before start (T5 / T3)</div>
                          <div class="grid-3">
                            <label class="field">
                              <span class="field-label">T5 interest (13)</span>
                              <MoneyInput
                                :model-value="(acc as NonRegisteredAccount).slipsBeforeStart?.t5?.interest"
                                placeholder="$0"
                                @update:model-value="(v) => updateCorpSlips(selectedCorp!, acc as NonRegisteredAccount, 't5', 'interest', v)"
                              />
                            </label>
                            <label class="field">
                              <span class="field-label">T5 eligible div (24)</span>
                              <MoneyInput
                                :model-value="(acc as NonRegisteredAccount).slipsBeforeStart?.t5?.eligibleDividends"
                                placeholder="$0"
                                @update:model-value="(v) => updateCorpSlips(selectedCorp!, acc as NonRegisteredAccount, 't5', 'eligibleDividends', v)"
                              />
                            </label>
                            <label class="field">
                              <span class="field-label">T5 non-eligible div (10)</span>
                              <MoneyInput
                                :model-value="(acc as NonRegisteredAccount).slipsBeforeStart?.t5?.nonEligibleDividends"
                                placeholder="$0"
                                @update:model-value="(v) => updateCorpSlips(selectedCorp!, acc as NonRegisteredAccount, 't5', 'nonEligibleDividends', v)"
                              />
                            </label>
                            <label class="field">
                              <span class="field-label">T3 capital gains (21)</span>
                              <MoneyInput
                                :model-value="(acc as NonRegisteredAccount).slipsBeforeStart?.t3?.capitalGains"
                                placeholder="$0"
                                @update:model-value="(v) => updateCorpSlips(selectedCorp!, acc as NonRegisteredAccount, 't3', 'capitalGains', v)"
                              />
                            </label>
                            <label class="field">
                              <span class="field-label">T3 other income (26)</span>
                              <MoneyInput
                                :model-value="(acc as NonRegisteredAccount).slipsBeforeStart?.t3?.otherIncome"
                                placeholder="$0"
                                @update:model-value="(v) => updateCorpSlips(selectedCorp!, acc as NonRegisteredAccount, 't3', 'otherIncome', v)"
                              />
                            </label>
                          </div>
                        </AdvancedToggle>
                      </template>

                      <template v-else-if="acc._type === 'SHAREHOLDER_LOAN'">
                        <div class="grid-3">
                          <label class="field">
                            <span class="field-label">Shareholder</span>
                            <select
                              class="text-input"
                              :value="(acc as ShareholderLoanAccount).shareholderId"
                              @change="(e) => updateCorpAccount(selectedCorp!, acc.id, { shareholderId: (e.target as HTMLSelectElement).value })"
                            >
                              <option v-for="p in taxpayers" :key="p.id" :value="p.id">
                                {{ p.name || p.id }}
                              </option>
                            </select>
                          </label>
                          <label class="field">
                            <span class="field-label">Balance owing to shareholder</span>
                            <MoneyInput
                              :model-value="(acc as ShareholderLoanAccount).balance"
                              placeholder="$0"
                              @update:model-value="(v) => updateCorpAccount(selectedCorp!, acc.id, { balance: v ?? 0 })"
                            />
                          </label>
                          <label class="field">
                            <span class="field-label">Repayment</span>
                            <select
                              class="text-input"
                              :value="(acc as ShareholderLoanAccount).repayment?._type ?? 'ON_DEMAND'"
                              @change="(e) => updateCorpAccount(selectedCorp!, acc.id, { repayment: (e.target as HTMLSelectElement).value === 'SCHEDULED' ? { _type: 'SCHEDULED', afterMonths: 12 } : { _type: 'ON_DEMAND' } })"
                            >
                              <option value="ON_DEMAND">On demand</option>
                              <option value="SCHEDULED">Scheduled</option>
                            </select>
                          </label>
                          <label
                            v-if="(acc as ShareholderLoanAccount).repayment?._type === 'SCHEDULED'"
                            class="field"
                          >
                            <span class="field-label">Months after year-end</span>
                            <input
                              type="number"
                              min="0"
                              max="60"
                              class="text-input tabular-nums"
                              :value="scheduledAfterMonths(acc as ShareholderLoanAccount)"
                              @input="(e) => updateCorpAccount(selectedCorp!, acc.id, { repayment: { _type: 'SCHEDULED', afterMonths: parseOptionalInt((e.target as HTMLInputElement).value) } })"
                            />
                          </label>
                          <label class="check-field check-aligned">
                            <input
                              type="checkbox"
                              :checked="Boolean((acc as ShareholderLoanAccount).mainPurposeToBenefitDesignatedPerson)"
                              @change="(e) => updateCorpAccount(selectedCorp!, acc.id, { mainPurposeToBenefitDesignatedPerson: (e.target as HTMLInputElement).checked })"
                            />
                            <span>s. 74.4(2) benefit purpose</span>
                          </label>
                        </div>
                      </template>

                      <template v-else-if="acc._type === 'DUE_FROM_SHAREHOLDER'">
                        <div class="grid-2">
                          <label class="field">
                            <span class="field-label">Shareholder borrower</span>
                            <select
                              class="text-input"
                              :value="(acc as DueFromShareholderAccount).shareholderId"
                              @change="(e) => updateCorpAccount(selectedCorp!, acc.id, { shareholderId: (e.target as HTMLSelectElement).value })"
                            >
                              <option v-for="p in taxpayers" :key="p.id" :value="p.id">
                                {{ p.name || p.id }}
                              </option>
                            </select>
                          </label>
                        </div>
                        <div class="sub-header sub-block-sm">
                          <span class="sub-heading-sm">Advances ({{ Count.format((acc as DueFromShareholderAccount).advances?.length ?? 0) }})</span>
                          <button
                            type="button"
                            class="btn-secondary btn-sm"
                            @click="updateCorpAccount(selectedCorp!, acc.id, { advances: [...((acc as DueFromShareholderAccount).advances ?? []), { year: Number((currentPlan.startDate ?? '2026').slice(0, 4)), amount: 0 }] })"
                          >
                            Add advance
                          </button>
                        </div>
                        <table
                          v-if="((acc as DueFromShareholderAccount).advances?.length ?? 0) > 0"
                          class="data-table"
                        >
                          <thead>
                            <tr>
                              <th>ID</th>
                              <th>Year</th>
                              <th>Date</th>
                              <th>Amount</th>
                              <th>Series</th>
                              <th class="col-del" />
                            </tr>
                          </thead>
                          <tbody>
                            <tr v-for="(adv, aIdx) in (acc as DueFromShareholderAccount).advances ?? []" :key="aIdx">
                              <td>
                                <input
                                  type="text"
                                  class="text-input"
                                  :value="adv.id ?? ''"
                                  placeholder="Optional"
                                  aria-label="Advance ID"
                                  @input="(e) => { const list = [...((acc as DueFromShareholderAccount).advances ?? [])]; list[aIdx] = { ...adv, id: (e.target as HTMLInputElement).value || undefined }; updateCorpAccount(selectedCorp!, acc.id, { advances: list }); }"
                                />
                              </td>
                              <td>
                                <input
                                  type="number"
                                  class="text-input tabular-nums"
                                  :value="adv.year"
                                  aria-label="Advance year"
                                  @input="(e) => { const list = [...((acc as DueFromShareholderAccount).advances ?? [])]; list[aIdx] = { ...adv, year: Number((e.target as HTMLInputElement).value) || adv.year }; updateCorpAccount(selectedCorp!, acc.id, { advances: list }); }"
                                />
                              </td>
                              <td>
                                <input
                                  type="date"
                                  class="text-input tabular-nums"
                                  :value="adv.date ?? ''"
                                  aria-label="Advance date"
                                  @input="(e) => { const list = [...((acc as DueFromShareholderAccount).advances ?? [])]; list[aIdx] = { ...adv, date: (e.target as HTMLInputElement).value || undefined }; updateCorpAccount(selectedCorp!, acc.id, { advances: list }); }"
                                />
                              </td>
                              <td class="col-money">
                                <MoneyInput
                                  :model-value="adv.amount"
                                  placeholder="$0"
                                  aria-label="Advance amount"
                                  @update:model-value="(v) => { const list = [...((acc as DueFromShareholderAccount).advances ?? [])]; list[aIdx] = { ...adv, amount: v ?? 0 }; updateCorpAccount(selectedCorp!, acc.id, { advances: list }); }"
                                />
                              </td>
                              <td>
                                <input
                                  type="checkbox"
                                  :checked="Boolean(adv.partOfASeries)"
                                  aria-label="Part of a series"
                                  @change="(e) => { const list = [...((acc as DueFromShareholderAccount).advances ?? [])]; list[aIdx] = { ...adv, partOfASeries: (e.target as HTMLInputElement).checked }; updateCorpAccount(selectedCorp!, acc.id, { advances: list }); }"
                                />
                              </td>
                              <td class="col-del">
                                <button
                                  type="button"
                                  class="del-btn"
                                  aria-label="Remove advance"
                                  @click="updateCorpAccount(selectedCorp!, acc.id, { advances: ((acc as DueFromShareholderAccount).advances ?? []).filter((_, i) => i !== aIdx) })"
                                >
                                  <span class="icon icon-xs" aria-hidden="true">delete</span>
                                </button>
                              </td>
                            </tr>
                          </tbody>
                        </table>

                        <div class="sub-header sub-block-sm">
                          <span class="sub-heading-sm">Repayments ({{ Count.format((acc as DueFromShareholderAccount).repayments?.length ?? 0) }})</span>
                          <button
                            type="button"
                            class="btn-secondary btn-sm"
                            @click="updateCorpAccount(selectedCorp!, acc.id, { repayments: [...((acc as DueFromShareholderAccount).repayments ?? []), { date: currentPlan.startDate ?? '2026-01-01', amount: 0 }] })"
                          >
                            Add repayment
                          </button>
                        </div>
                        <table
                          v-if="((acc as DueFromShareholderAccount).repayments?.length ?? 0) > 0"
                          class="data-table"
                        >
                          <thead>
                            <tr>
                              <th>Date</th>
                              <th>Amount</th>
                              <th>Advance ID</th>
                              <th>Set-off income</th>
                              <th>Series</th>
                              <th class="col-del" />
                            </tr>
                          </thead>
                          <tbody>
                            <tr v-for="(rep, rIdx) in (acc as DueFromShareholderAccount).repayments ?? []" :key="rIdx">
                              <td>
                                <input
                                  type="date"
                                  class="text-input tabular-nums"
                                  :value="rep.date"
                                  aria-label="Repayment date"
                                  @input="(e) => { const list = [...((acc as DueFromShareholderAccount).repayments ?? [])]; list[rIdx] = { ...rep, date: (e.target as HTMLInputElement).value }; updateCorpAccount(selectedCorp!, acc.id, { repayments: list }); }"
                                />
                              </td>
                              <td class="col-money">
                                <MoneyInput
                                  :model-value="rep.amount"
                                  placeholder="$0"
                                  aria-label="Repayment amount"
                                  @update:model-value="(v) => { const list = [...((acc as DueFromShareholderAccount).repayments ?? [])]; list[rIdx] = { ...rep, amount: v ?? 0 }; updateCorpAccount(selectedCorp!, acc.id, { repayments: list }); }"
                                />
                              </td>
                              <td>
                                <input
                                  type="text"
                                  class="text-input"
                                  :value="rep.advanceId ?? ''"
                                  placeholder="FIFO"
                                  aria-label="Advance ID"
                                  @input="(e) => { const list = [...((acc as DueFromShareholderAccount).repayments ?? [])]; list[rIdx] = { ...rep, advanceId: (e.target as HTMLInputElement).value || undefined }; updateCorpAccount(selectedCorp!, acc.id, { repayments: list }); }"
                                />
                              </td>
                              <td>
                                <input
                                  type="text"
                                  class="text-input"
                                  :value="rep.setOffAgainst ?? ''"
                                  placeholder="None"
                                  aria-label="Set-off income ID"
                                  @input="(e) => { const list = [...((acc as DueFromShareholderAccount).repayments ?? [])]; list[rIdx] = { ...rep, setOffAgainst: (e.target as HTMLInputElement).value || undefined }; updateCorpAccount(selectedCorp!, acc.id, { repayments: list }); }"
                                />
                              </td>
                              <td>
                                <input
                                  type="checkbox"
                                  :checked="Boolean(rep.partOfASeries)"
                                  aria-label="Part of a series"
                                  @change="(e) => { const list = [...((acc as DueFromShareholderAccount).repayments ?? [])]; list[rIdx] = { ...rep, partOfASeries: (e.target as HTMLInputElement).checked }; updateCorpAccount(selectedCorp!, acc.id, { repayments: list }); }"
                                />
                              </td>
                              <td class="col-del">
                                <button
                                  type="button"
                                  class="del-btn"
                                  aria-label="Remove repayment"
                                  @click="updateCorpAccount(selectedCorp!, acc.id, { repayments: ((acc as DueFromShareholderAccount).repayments ?? []).filter((_, i) => i !== rIdx) })"
                                >
                                  <span class="icon icon-xs" aria-hidden="true">delete</span>
                                </button>
                              </td>
                            </tr>
                          </tbody>
                        </table>

                        <div class="sub-header sub-block-sm">
                          <span class="sub-heading-sm">Interest paid ({{ Count.format((acc as DueFromShareholderAccount).interestPaid?.length ?? 0) }})</span>
                          <button
                            type="button"
                            class="btn-secondary btn-sm"
                            @click="updateCorpAccount(selectedCorp!, acc.id, { interestPaid: [...((acc as DueFromShareholderAccount).interestPaid ?? []), { year: Number((currentPlan.startDate ?? '2026').slice(0, 4)), date: currentPlan.startDate ?? '2026-01-01', amount: 0 }] })"
                          >
                            Add interest
                          </button>
                        </div>
                        <table
                          v-if="((acc as DueFromShareholderAccount).interestPaid?.length ?? 0) > 0"
                          class="data-table"
                        >
                          <thead>
                            <tr>
                              <th>Year</th>
                              <th>Date</th>
                              <th>Amount</th>
                              <th class="col-del" />
                            </tr>
                          </thead>
                          <tbody>
                            <tr v-for="(ip, iIdx) in (acc as DueFromShareholderAccount).interestPaid ?? []" :key="iIdx">
                              <td>
                                <input
                                  type="number"
                                  class="text-input tabular-nums"
                                  :value="ip.year"
                                  aria-label="Interest year"
                                  @input="(e) => { const list = [...((acc as DueFromShareholderAccount).interestPaid ?? [])]; list[iIdx] = { ...ip, year: Number((e.target as HTMLInputElement).value) || ip.year }; updateCorpAccount(selectedCorp!, acc.id, { interestPaid: list }); }"
                                />
                              </td>
                              <td>
                                <input
                                  type="date"
                                  class="text-input tabular-nums"
                                  :value="ip.date"
                                  aria-label="Interest payment date"
                                  @input="(e) => { const list = [...((acc as DueFromShareholderAccount).interestPaid ?? [])]; list[iIdx] = { ...ip, date: (e.target as HTMLInputElement).value }; updateCorpAccount(selectedCorp!, acc.id, { interestPaid: list }); }"
                                />
                              </td>
                              <td class="col-money">
                                <MoneyInput
                                  :model-value="ip.amount"
                                  placeholder="$0"
                                  aria-label="Interest amount"
                                  @update:model-value="(v) => { const list = [...((acc as DueFromShareholderAccount).interestPaid ?? [])]; list[iIdx] = { ...ip, amount: v ?? 0 }; updateCorpAccount(selectedCorp!, acc.id, { interestPaid: list }); }"
                                />
                              </td>
                              <td class="col-del">
                                <button
                                  type="button"
                                  class="del-btn"
                                  aria-label="Remove interest"
                                  @click="updateCorpAccount(selectedCorp!, acc.id, { interestPaid: ((acc as DueFromShareholderAccount).interestPaid ?? []).filter((_, i) => i !== iIdx) })"
                                >
                                  <span class="icon icon-xs" aria-hidden="true">delete</span>
                                </button>
                              </td>
                            </tr>
                          </tbody>
                        </table>
                      </template>
                    </td>
                  </tr>
                </template>
              </tbody>
            </table>
            <p v-else class="muted-note">No corporate accounts added yet.</p>
          </div>

          <div class="sub-block">
            <div class="sub-header">
              <h3 class="sub-heading">Corporate debts</h3>
              <AddMenuButton
                variant="secondary"
                size="sm"
                label="Add debt"
                :items="CORP_DEBT_ADD_ITEMS"
                @select="(kind) => addCorpDebt(selectedCorp!, kind as NonNullable<CorporateDebt['type']>)"
              />
            </div>

            <table v-if="(selectedCorp.debts?.length ?? 0) > 0" class="data-table">
              <thead>
                <tr>
                  <th>Name</th>
                  <th>Type</th>
                  <th>Balance</th>
                  <th>Rate</th>
                  <th class="col-actions" />
                </tr>
              </thead>
              <tbody>
                <template v-for="debt in selectedCorp.debts ?? []" :key="debt.id">
                  <tr>
                    <td>
                      <input
                        type="text"
                        class="text-input"
                        :value="debt.name ?? ''"
                        aria-label="Debt name"
                        @input="(e) => updateCorpDebt(selectedCorp!, debt.id, { name: (e.target as HTMLInputElement).value })"
                      />
                    </td>
                    <td>
                      <select
                        class="text-input"
                        :value="debt.type ?? 'LOAN'"
                        aria-label="Debt type"
                        @change="(e) => updateCorpDebt(selectedCorp!, debt.id, { type: (e.target as HTMLSelectElement).value as CorporateDebt['type'] })"
                      >
                        <option value="LINE_OF_CREDIT">Line of credit</option>
                        <option value="PORTFOLIO_LINE_OF_CREDIT">Portfolio LOC</option>
                        <option value="HELOC">HELOC</option>
                        <option value="LOAN">Loan</option>
                        <option value="MORTGAGE">Mortgage</option>
                      </select>
                    </td>
                    <td class="col-money">
                      <MoneyInput
                        :model-value="debt.balance"
                        placeholder="$0"
                        aria-label="Debt balance"
                        @update:model-value="(v) => updateCorpDebt(selectedCorp!, debt.id, { balance: v ?? 0 })"
                      />
                    </td>
                    <td class="col-rate">
                      <RateInput
                        :model-value="debt.interestRate"
                        placeholder="Prime+"
                        aria-label="Debt interest rate"
                        @update:model-value="(v) => updateCorpDebt(selectedCorp!, debt.id, { interestRate: v ?? undefined, primeSpreadRate: v !== null ? undefined : debt.primeSpreadRate })"
                      />
                    </td>
                    <td class="col-actions">
                      <button
                        type="button"
                        class="icon-btn"
                        :aria-expanded="expandedDebtId === debt.id"
                        :aria-label="expandedDebtId === debt.id ? 'Collapse debt details' : 'Edit debt details'"
                        :title="expandedDebtId === debt.id ? 'Collapse' : 'Edit details'"
                        @click="expandedDebtId = expandedDebtId === debt.id ? null : debt.id"
                      >
                        <span class="icon icon-xs" aria-hidden="true">
                          {{ expandedDebtId === debt.id ? 'expand_less' : 'tune' }}
                        </span>
                      </button>
                      <button
                        type="button"
                        class="del-btn"
                        aria-label="Remove debt"
                        @click="removeCorpDebt(selectedCorp!, debt.id)"
                      >
                        <span class="icon icon-xs" aria-hidden="true">delete</span>
                      </button>
                    </td>
                  </tr>
                  <tr v-if="expandedDebtId === debt.id" class="detail-row">
                    <td colspan="5">
                      <div class="grid-3">
                        <div class="field">
                          <span class="field-label">Advanced date</span>
                          <PlanDateInput
                            compact
                            empty-label="Owing at start"
                            aria-label="Debt advanced date"
                            :model-value="debt.advanced"
                            @update:model-value="(v) => updateCorpDebt(selectedCorp!, debt.id, { advanced: v ?? undefined })"
                          />
                        </div>
                        <label class="field">
                          <span class="field-label">Prime spread rate</span>
                          <RateInput
                            :model-value="debt.primeSpreadRate"
                            placeholder="Fixed"
                            @update:model-value="(v) => updateCorpDebt(selectedCorp!, debt.id, { primeSpreadRate: v ?? undefined, interestRate: v !== null ? undefined : debt.interestRate })"
                          />
                        </label>
                        <label class="field">
                          <span class="field-label">Payment frequency</span>
                          <select
                            class="text-input"
                            :value="debt.frequency ?? 'MONTHLY'"
                            @change="(e) => updateCorpDebt(selectedCorp!, debt.id, { frequency: (e.target as HTMLSelectElement).value as CorporateDebt['frequency'] })"
                          >
                            <option v-for="f in COMMON_FREQUENCIES" :key="f" :value="f">
                              {{ FREQUENCY_LABELS[f] }}
                            </option>
                          </select>
                        </label>
                        <label class="field">
                          <span class="field-label">Scheduled payment</span>
                          <MoneyInput
                            :model-value="debt.payment"
                            placeholder="Interest only"
                            @update:model-value="(v) => updateCorpDebt(selectedCorp!, debt.id, { payment: v ?? undefined })"
                          />
                        </label>
                        <label class="field">
                          <span class="field-label">Amortization years</span>
                          <input
                            type="number"
                            min="1"
                            max="50"
                            class="text-input tabular-nums"
                            :value="debt.amortizationYears ?? ''"
                            placeholder="None"
                            @input="(e) => updateCorpDebt(selectedCorp!, debt.id, { amortizationYears: parseOptionalInt((e.target as HTMLInputElement).value) })"
                          />
                        </label>
                        <label class="field">
                          <span class="field-label">Annual prepayment</span>
                          <MoneyInput
                            :model-value="debt.annualPrepayment"
                            placeholder="$0"
                            @update:model-value="(v) => updateCorpDebt(selectedCorp!, debt.id, { annualPrepayment: v ?? undefined })"
                          />
                        </label>
                        <label class="field">
                          <span class="field-label">Credit limit</span>
                          <MoneyInput
                            :model-value="debt.creditLimit"
                            placeholder="None"
                            @update:model-value="(v) => updateCorpDebt(selectedCorp!, debt.id, { creditLimit: v ?? undefined })"
                          />
                        </label>
                        <label class="field">
                          <span class="field-label">Draw order</span>
                          <select
                            class="text-input"
                            :value="debt.drawOrder ?? ''"
                            @change="(e) => updateCorpDebt(selectedCorp!, debt.id, { drawOrder: ((e.target as HTMLSelectElement).value || undefined) as CorporateDebt['drawOrder'] })"
                          >
                            <option value="">Static (no auto-draw)</option>
                            <option value="BEFORE_INVESTMENTS">Before investments</option>
                            <option value="AFTER_INVESTMENTS">After investments</option>
                          </select>
                        </label>
                        <label class="field">
                          <span class="field-label">Deductible from</span>
                          <select
                            class="text-input"
                            :value="debt.deductibleFrom ?? ''"
                            @change="(e) => updateCorpDebt(selectedCorp!, debt.id, { deductibleFrom: ((e.target as HTMLSelectElement).value || undefined) as CorporateDebt['deductibleFrom'] })"
                          >
                            <option value="">Automatic</option>
                            <option value="BUSINESS_INCOME">Business income</option>
                            <option value="INVESTMENT_INCOME">Investment income</option>
                          </select>
                        </label>
                        <label class="check-field check-aligned">
                          <input
                            type="checkbox"
                            :checked="Boolean(debt.interestDeductible)"
                            @change="(e) => updateCorpDebt(selectedCorp!, debt.id, { interestDeductible: (e.target as HTMLInputElement).checked })"
                          />
                          <span>Interest deductible (s. 20(1)(c))</span>
                        </label>
                        <label class="check-field check-aligned">
                          <input
                            type="checkbox"
                            :checked="Boolean(debt.capitalizeInterest)"
                            @change="(e) => updateCorpDebt(selectedCorp!, debt.id, { capitalizeInterest: (e.target as HTMLInputElement).checked })"
                          />
                          <span>Capitalize interest</span>
                        </label>
                      </div>
                      <AdvancedToggle label="Advanced" summary="LTV limits, collateral, compounding">
                        <div class="grid-3">
                          <label class="field">
                            <span class="field-label">Compounding</span>
                            <select
                              class="text-input"
                              :value="debt.compounding ?? 'SEMI_ANNUAL'"
                              @change="(e) => updateCorpDebt(selectedCorp!, debt.id, { compounding: (e.target as HTMLSelectElement).value as CorporateDebt['compounding'] })"
                            >
                              <option value="SEMI_ANNUAL">Semi-annual</option>
                              <option value="MONTHLY">Monthly</option>
                            </select>
                          </label>
                          <label class="field">
                            <span class="field-label">Max LTV rate</span>
                            <RateInput
                              :model-value="debt.maxLtvRate"
                              placeholder="None"
                              @update:model-value="(v) => updateCorpDebt(selectedCorp!, debt.id, { maxLtvRate: v ?? undefined })"
                            />
                          </label>
                          <label class="field">
                            <span class="field-label">Combined max LTV</span>
                            <RateInput
                              :model-value="debt.combinedMaxLtvRate"
                              placeholder="Default"
                              @update:model-value="(v) => updateCorpDebt(selectedCorp!, debt.id, { combinedMaxLtvRate: v ?? undefined })"
                            />
                          </label>
                          <label class="field">
                            <span class="field-label">Maintenance LTV</span>
                            <RateInput
                              :model-value="debt.maintenanceLtvRate"
                              placeholder="Max LTV"
                              @update:model-value="(v) => updateCorpDebt(selectedCorp!, debt.id, { maintenanceLtvRate: v ?? undefined })"
                            />
                          </label>
                          <label class="field">
                            <span class="field-label">Secured by account</span>
                            <select
                              class="text-input"
                              :value="debt.securedByAccountId ?? ''"
                              @change="(e) => updateCorpDebt(selectedCorp!, debt.id, { securedByAccountId: (e.target as HTMLSelectElement).value || undefined })"
                            >
                              <option value="">None</option>
                              <option v-for="acc in selectedCorp.accounts ?? []" :key="acc.id" :value="acc.id">
                                {{ acc.name || acc.id }}
                              </option>
                            </select>
                          </label>
                          <label class="field">
                            <span class="field-label">Secured by property</span>
                            <select
                              class="text-input"
                              :value="debt.securedByPropertyId ?? ''"
                              @change="(e) => updateCorpDebt(selectedCorp!, debt.id, { securedByPropertyId: (e.target as HTMLSelectElement).value || undefined })"
                            >
                              <option value="">None</option>
                              <option v-for="prop in selectedCorp.properties ?? []" :key="prop.id" :value="prop.id">
                                {{ prop.name || prop.id }}
                              </option>
                            </select>
                          </label>
                          <label class="field">
                            <span class="field-label">Borrowed to acquire property</span>
                            <select
                              class="text-input"
                              :value="debt.borrowedToAcquirePropertyId ?? ''"
                              @change="(e) => updateCorpDebt(selectedCorp!, debt.id, { borrowedToAcquirePropertyId: (e.target as HTMLSelectElement).value || undefined })"
                            >
                              <option value="">None</option>
                              <option v-for="prop in selectedCorp.properties ?? []" :key="prop.id" :value="prop.id">
                                {{ prop.name || prop.id }}
                              </option>
                            </select>
                          </label>
                        </div>
                        <div class="sub-header sub-block-sm">
                          <span class="sub-heading-sm">Rate renewals</span>
                          <button
                            type="button"
                            class="btn-secondary btn-sm"
                            @click="updateCorpDebt(selectedCorp!, debt.id, { renewals: [...(debt.renewals ?? []), { date: currentPlan.startDate ?? '2026-01-01', interestRate: debt.interestRate ?? 0.05 }] })"
                          >
                            Add renewal
                          </button>
                        </div>
                        <table v-if="(debt.renewals?.length ?? 0) > 0" class="data-table">
                          <thead>
                            <tr>
                              <th>Date</th>
                              <th>Annual interest rate</th>
                              <th class="col-del" />
                            </tr>
                          </thead>
                          <tbody>
                            <tr v-for="(ren, rIdx) in debt.renewals ?? []" :key="rIdx">
                              <td>
                                <input
                                  type="date"
                                  class="text-input tabular-nums"
                                  :value="ren.date"
                                  aria-label="Renewal date"
                                  @input="(e) => { const list = [...(debt.renewals ?? [])]; list[rIdx] = { ...ren, date: (e.target as HTMLInputElement).value }; updateCorpDebt(selectedCorp!, debt.id, { renewals: list }); }"
                                />
                              </td>
                              <td class="col-rate">
                                <RateInput
                                  :model-value="ren.interestRate"
                                  placeholder="5"
                                  aria-label="Renewal interest rate"
                                  @update:model-value="(v) => { const list = [...(debt.renewals ?? [])]; list[rIdx] = { ...ren, interestRate: v ?? 0 }; updateCorpDebt(selectedCorp!, debt.id, { renewals: list }); }"
                                />
                              </td>
                              <td class="col-del">
                                <button
                                  type="button"
                                  class="del-btn"
                                  aria-label="Remove renewal"
                                  @click="updateCorpDebt(selectedCorp!, debt.id, { renewals: (debt.renewals ?? []).filter((_, i) => i !== rIdx) })"
                                >
                                  <span class="icon icon-xs" aria-hidden="true">delete</span>
                                </button>
                              </td>
                            </tr>
                          </tbody>
                        </table>
                      </AdvancedToggle>
                    </td>
                  </tr>
                </template>
              </tbody>
            </table>
            <p v-else class="muted-note">No corporate debts added yet.</p>
          </div>
        </div>

        <div v-else-if="corpTab === 'shares'" class="stack">
          <div class="sub-block first">
            <div class="sub-header">
              <h3 class="sub-heading">Share classes</h3>
              <AddMenuButton
                variant="secondary"
                size="sm"
                label="Add share class"
                :items="SHARE_CLASS_ADD_ITEMS"
                @select="(kind) => addShareClass(selectedCorp!, kind as ShareClass['_type'])"
              />
            </div>
            <table v-if="(selectedCorp.shareClasses?.length ?? 0) > 0" class="data-table">
              <thead>
                <tr>
                  <th>Name</th>
                  <th>Type</th>
                  <th>Paid-up capital</th>
                  <th>Stated capital</th>
                  <th class="col-actions" />
                </tr>
              </thead>
              <tbody>
                <template v-for="sc in selectedCorp.shareClasses ?? []" :key="sc.id">
                  <tr>
                    <td>
                      <input
                        type="text"
                        class="text-input"
                        :value="sc.name ?? ''"
                        :placeholder="sc.id"
                        aria-label="Share class name"
                        @input="(e) => updateShareClass(selectedCorp!, sc.id, { name: (e.target as HTMLInputElement).value })"
                      />
                    </td>
                    <td>{{ enumLabel(sc._type) }}</td>
                    <td class="col-money">
                      <MoneyInput
                        :model-value="sc.paidUpCapital"
                        placeholder="$0"
                        aria-label="Paid-up capital"
                        @update:model-value="(v) => updateShareClass(selectedCorp!, sc.id, { paidUpCapital: v ?? undefined })"
                      />
                    </td>
                    <td class="col-money">
                      <MoneyInput
                        :model-value="sc.statedCapital"
                        placeholder="= PUC"
                        aria-label="Stated capital"
                        @update:model-value="(v) => updateShareClass(selectedCorp!, sc.id, { statedCapital: v ?? undefined })"
                      />
                    </td>
                    <td class="col-actions">
                      <button
                        type="button"
                        class="icon-btn"
                        :aria-expanded="expandedClassId === sc.id"
                        :aria-label="expandedClassId === sc.id ? 'Collapse share class options' : 'Edit share class options'"
                        :title="expandedClassId === sc.id ? 'Collapse' : 'Edit class options'"
                        @click="expandedClassId = expandedClassId === sc.id ? null : sc.id"
                      >
                        <span class="icon icon-xs" aria-hidden="true">
                          {{ expandedClassId === sc.id ? 'expand_less' : 'tune' }}
                        </span>
                      </button>
                      <button
                        type="button"
                        class="del-btn"
                        aria-label="Remove share class"
                        @click="removeShareClass(selectedCorp!, sc.id)"
                      >
                        <span class="icon icon-xs" aria-hidden="true">delete</span>
                      </button>
                    </td>
                  </tr>
                  <tr v-if="expandedClassId === sc.id" class="detail-row">
                    <td colspan="5">
                      <div class="grid-3">
                        <label class="check-field check-aligned">
                          <input
                            type="checkbox"
                            :checked="Boolean(sc.remainingProperty)"
                            @change="(e) => updateShareClass(selectedCorp!, sc.id, { remainingProperty: (e.target as HTMLInputElement).checked })"
                          />
                          <span>Receives remaining property</span>
                        </label>
                        <template v-if="sc._type === 'PREFERRED'">
                          <label class="field">
                            <span class="field-label">Redemption value</span>
                            <MoneyInput
                              :model-value="(sc as PreferredShareClass).redemptionValue"
                              placeholder="None"
                              @update:model-value="(v) => updateShareClass(selectedCorp!, sc.id, { redemptionValue: v ?? undefined })"
                            />
                          </label>
                          <label class="check-field check-aligned">
                            <input
                              type="checkbox"
                              :checked="Boolean((sc as PreferredShareClass).nonVoting)"
                              @change="(e) => updateShareClass(selectedCorp!, sc.id, { nonVoting: (e.target as HTMLInputElement).checked })"
                            />
                            <span>Non-voting</span>
                          </label>
                        </template>
                      </div>
                      <AdvancedToggle
                        v-if="sc._type === 'PREFERRED'"
                        label="Advanced"
                        summary="Specified class terms (ITA s. 256(1.1))"
                      >
                        <div class="grid-3">
                          <label class="field">
                            <span class="field-label">Issue date</span>
                            <input
                              type="date"
                              class="text-input tabular-nums"
                              :value="(sc as PreferredShareClass).specifiedClassTerms?.issueDate ?? ''"
                              @input="(e) => updatePreferredSpecifiedTerms(selectedCorp!, sc as PreferredShareClass, { issueDate: (e.target as HTMLInputElement).value })"
                            />
                          </label>
                          <label class="field">
                            <span class="field-label">Consideration FMV</span>
                            <MoneyInput
                              :model-value="(sc as PreferredShareClass).specifiedClassTerms?.considerationFairMarketValue"
                              placeholder="$0"
                              @update:model-value="(v) => updatePreferredSpecifiedTerms(selectedCorp!, sc as PreferredShareClass, { considerationFairMarketValue: v ?? 0 })"
                            />
                          </label>
                          <label class="field">
                            <span class="field-label">Max dividend rate</span>
                            <RateInput
                              :model-value="(sc as PreferredShareClass).specifiedClassTerms?.maximumDividendRate"
                              placeholder="5"
                              @update:model-value="(v) => updatePreferredSpecifiedTerms(selectedCorp!, sc as PreferredShareClass, { maximumDividendRate: v ?? 0 })"
                            />
                          </label>
                          <label class="check-field">
                            <input
                              type="checkbox"
                              :checked="Boolean((sc as PreferredShareClass).specifiedClassTerms?.fixedDividend)"
                              @change="(e) => updatePreferredSpecifiedTerms(selectedCorp!, sc as PreferredShareClass, { fixedDividend: (e.target as HTMLInputElement).checked })"
                            />
                            <span>Fixed dividend</span>
                          </label>
                          <label class="check-field">
                            <input
                              type="checkbox"
                              :checked="Boolean((sc as PreferredShareClass).specifiedClassTerms?.convertibleOrExchangeable)"
                              @change="(e) => updatePreferredSpecifiedTerms(selectedCorp!, sc as PreferredShareClass, { convertibleOrExchangeable: (e.target as HTMLInputElement).checked })"
                            />
                            <span>Convertible or exchangeable</span>
                          </label>
                        </div>
                      </AdvancedToggle>
                    </td>
                  </tr>
                </template>
              </tbody>
            </table>
            <p v-else class="muted-note">No share classes configured.</p>
          </div>

          <div class="sub-block">
            <div class="sub-header">
              <h3 class="sub-heading">Shareholders</h3>
              <AddMenuButton
                variant="secondary"
                size="sm"
                label="Add shareholder"
                :items="shareholderAddItems"
                @select="(holderId) => addShareholder(selectedCorp!, holderId)"
              />
            </div>
            <table v-if="(selectedCorp.shareholders?.length ?? 0) > 0" class="data-table">
              <thead>
                <tr>
                  <th>Holder</th>
                  <th>Active (TOSI)</th>
                  <th>TOSI excluded</th>
                  <th>Holdings</th>
                  <th class="col-actions" />
                </tr>
              </thead>
              <tbody>
                <template v-for="(sh, sIdx) in selectedCorp.shareholders ?? []" :key="sIdx">
                  <tr>
                    <td>
                      <select
                        class="text-input"
                        :value="sh.holderId"
                        aria-label="Shareholder"
                        @change="(e) => updateShareholder(selectedCorp!, sIdx, { holderId: (e.target as HTMLSelectElement).value })"
                      >
                        <option v-for="opt in shareholderHolderOptions" :key="opt.id" :value="opt.id">
                          {{ opt.label }}
                        </option>
                      </select>
                    </td>
                    <td>
                      <input
                        type="checkbox"
                        :checked="Boolean(sh.activeInBusiness)"
                        aria-label="Active in business"
                        @change="(e) => updateShareholder(selectedCorp!, sIdx, { activeInBusiness: (e.target as HTMLInputElement).checked })"
                      />
                    </td>
                    <td>
                      <input
                        type="checkbox"
                        :checked="Boolean(sh.tosiExcluded)"
                        aria-label="TOSI excluded"
                        @change="(e) => updateShareholder(selectedCorp!, sIdx, { tosiExcluded: (e.target as HTMLInputElement).checked })"
                      />
                    </td>
                    <td class="tabular-nums">{{ Count.format(sh.holdings?.length ?? 0) }}</td>
                    <td class="col-actions">
                      <button
                        type="button"
                        class="icon-btn"
                        :aria-expanded="expandedShareholderIdx === sIdx"
                        :aria-label="expandedShareholderIdx === sIdx ? 'Collapse shareholdings' : 'Edit shareholdings'"
                        :title="expandedShareholderIdx === sIdx ? 'Collapse' : 'Edit holdings'"
                        @click="expandedShareholderIdx = expandedShareholderIdx === sIdx ? null : sIdx"
                      >
                        <span class="icon icon-xs" aria-hidden="true">
                          {{ expandedShareholderIdx === sIdx ? 'expand_less' : 'tune' }}
                        </span>
                      </button>
                      <button
                        type="button"
                        class="del-btn"
                        aria-label="Remove shareholder"
                        @click="removeShareholder(selectedCorp!, sIdx)"
                      >
                        <span class="icon icon-xs" aria-hidden="true">delete</span>
                      </button>
                    </td>
                  </tr>
                  <tr v-if="expandedShareholderIdx === sIdx" class="detail-row">
                    <td colspan="5">
                      <div class="sub-header">
                        <span class="sub-heading-sm">Shareholdings for {{ holderLabel(sh.holderId) }}</span>
                        <AddMenuButton
                          variant="secondary"
                          size="sm"
                          label="Add holding"
                          :items="shareClassHoldingItems"
                          @select="(classId) => addShareHolding(selectedCorp!, sIdx, classId)"
                        />
                      </div>
                      <table v-if="(sh.holdings?.length ?? 0) > 0" class="data-table">
                        <thead>
                          <tr>
                            <th>Class</th>
                            <th>Shares</th>
                            <th>ACB</th>
                            <th>Owned since</th>
                            <th>Passes by</th>
                            <th class="col-del" />
                          </tr>
                        </thead>
                        <tbody>
                          <tr v-for="(h, hIdx) in sh.holdings ?? []" :key="hIdx">
                            <td>
                              <select
                                class="text-input"
                                :value="h.shareClassId"
                                aria-label="Share class"
                                @change="(e) => updateShareHolding(selectedCorp!, sIdx, hIdx, { shareClassId: (e.target as HTMLSelectElement).value })"
                              >
                                <option v-for="sc in selectedCorp.shareClasses ?? []" :key="sc.id" :value="sc.id">
                                  {{ sc.name || sc.id }}
                                </option>
                              </select>
                            </td>
                            <td class="col-rate">
                              <input
                                type="number"
                                min="0"
                                class="text-input tabular-nums"
                                :value="h.shares"
                                aria-label="Number of shares"
                                @input="(e) => updateShareHolding(selectedCorp!, sIdx, hIdx, { shares: Number((e.target as HTMLInputElement).value) || 0 })"
                              />
                            </td>
                            <td class="col-money">
                              <MoneyInput
                                :model-value="h.adjustedCostBase"
                                placeholder="$0"
                                aria-label="Adjusted cost base"
                                @update:model-value="(v) => updateShareHolding(selectedCorp!, sIdx, hIdx, { adjustedCostBase: v ?? undefined })"
                              />
                            </td>
                            <td>
                              <input
                                type="date"
                                class="text-input tabular-nums"
                                :value="h.ownedSince ?? ''"
                                aria-label="Owned since"
                                @input="(e) => updateShareHolding(selectedCorp!, sIdx, hIdx, { ownedSince: (e.target as HTMLInputElement).value || undefined })"
                              />
                            </td>
                            <td>
                              <select
                                class="text-input"
                                :value="h.passesBy ?? ''"
                                aria-label="Estate disposition"
                                @change="(e) => updateShareHolding(selectedCorp!, sIdx, hIdx, { passesBy: ((e.target as HTMLSelectElement).value || undefined) as ShareHolding['passesBy'] })"
                              >
                                <option value="">Default (secondary will)</option>
                                <option value="PRIMARY_WILL">Primary will</option>
                                <option value="SECONDARY_WILL">Secondary will</option>
                                <option value="OUTSIDE_ESTATE">Outside estate</option>
                              </select>
                            </td>
                            <td class="col-del">
                              <button
                                type="button"
                                class="del-btn"
                                aria-label="Remove holding"
                                @click="removeShareHolding(selectedCorp!, sIdx, hIdx)"
                              >
                                <span class="icon icon-xs" aria-hidden="true">delete</span>
                              </button>
                            </td>
                          </tr>
                        </tbody>
                      </table>
                      <p v-else class="muted-note">No explicit share holdings listed.</p>
                    </td>
                  </tr>
                </template>
              </tbody>
            </table>
            <p v-else class="muted-note">No shareholders configured.</p>
          </div>

          <div class="sub-block">
            <CorpDividendsTable
              :entity-key="selectedCorp.id"
              :model-value="selectedCorp.dividends"
              :share-classes="selectedCorp.shareClasses"
              @update:model-value="(list) => updateCorp(selectedCorp!.id, { dividends: list })"
            />
          </div>

          <AdvancedToggle label="Advanced" summary="Excluded shares facts (TOSI), s. 74.4 transfers">
            <div class="checks-row">
              <label class="check-field">
                <input
                  type="checkbox"
                  :checked="Boolean(selectedCorp.excludedSharesFacts?.professionalCorporation)"
                  @change="(e) => updateCorp(selectedCorp!.id, { excludedSharesFacts: { ...(selectedCorp!.excludedSharesFacts ?? {}), professionalCorporation: (e.target as HTMLInputElement).checked } })"
                />
                <span>Professional corporation</span>
              </label>
              <label class="check-field">
                <input
                  type="checkbox"
                  :checked="Boolean(selectedCorp.excludedSharesFacts?.servicesIncome)"
                  @change="(e) => updateCorp(selectedCorp!.id, { excludedSharesFacts: { ...(selectedCorp!.excludedSharesFacts ?? {}), servicesIncome: (e.target as HTMLInputElement).checked } })"
                />
                <span>90%+ services income</span>
              </label>
            </div>
            <div class="sub-header sub-block-sm">
              <span class="sub-heading-sm">Property transfers (ITA s. 74.4)</span>
              <button
                type="button"
                class="btn-secondary btn-sm"
                :disabled="(selectedCorp.shareClasses?.length ?? 0) === 0"
                @click="addTransfer(selectedCorp)"
              >
                Add transfer
              </button>
            </div>
            <table v-if="(selectedCorp.transfers?.length ?? 0) > 0" class="data-table">
              <thead>
                <tr>
                  <th>Date</th>
                  <th>Transferor</th>
                  <th>Class</th>
                  <th>Shares</th>
                  <th>FMV</th>
                  <th>Other consideration</th>
                  <th class="col-del" />
                </tr>
              </thead>
              <tbody>
                <tr v-for="(tr, tIdx) in selectedCorp.transfers ?? []" :key="tIdx">
                  <td>
                    <input
                      type="date"
                      class="text-input tabular-nums"
                      :value="tr.date"
                      aria-label="Transfer date"
                      @input="(e) => updateTransfer(selectedCorp!, tIdx, { date: (e.target as HTMLInputElement).value })"
                    />
                  </td>
                  <td>
                    <select
                      class="text-input"
                      :value="tr.transferorId"
                      aria-label="Transferor"
                      @change="(e) => updateTransfer(selectedCorp!, tIdx, { transferorId: (e.target as HTMLSelectElement).value })"
                    >
                      <option v-for="p in taxpayers" :key="p.id" :value="p.id">
                        {{ p.name || p.id }}
                      </option>
                    </select>
                  </td>
                  <td>
                    <select
                      class="text-input"
                      :value="tr.shareClassId"
                      aria-label="Share class"
                      @change="(e) => updateTransfer(selectedCorp!, tIdx, { shareClassId: (e.target as HTMLSelectElement).value })"
                    >
                      <option v-for="sc in selectedCorp.shareClasses ?? []" :key="sc.id" :value="sc.id">
                        {{ sc.name || sc.id }}
                      </option>
                    </select>
                  </td>
                  <td class="col-rate">
                    <input
                      type="number"
                      class="text-input tabular-nums"
                      :value="tr.shares"
                      aria-label="Number of shares"
                      @input="(e) => updateTransfer(selectedCorp!, tIdx, { shares: Number((e.target as HTMLInputElement).value) || 0 })"
                    />
                  </td>
                  <td class="col-money">
                    <MoneyInput
                      :model-value="tr.value"
                      placeholder="$0"
                      aria-label="Fair market value"
                      @update:model-value="(v) => updateTransfer(selectedCorp!, tIdx, { value: v ?? 0 })"
                    />
                  </td>
                  <td class="col-money">
                    <MoneyInput
                      :model-value="tr.otherConsideration"
                      placeholder="$0"
                      aria-label="Other consideration"
                      @update:model-value="(v) => updateTransfer(selectedCorp!, tIdx, { otherConsideration: v ?? undefined })"
                    />
                  </td>
                  <td class="col-del">
                    <button
                      type="button"
                      class="del-btn"
                      aria-label="Remove transfer"
                      @click="removeTransfer(selectedCorp!, tIdx)"
                    >
                      <span class="icon icon-xs" aria-hidden="true">delete</span>
                    </button>
                  </td>
                </tr>
              </tbody>
            </table>
          </AdvancedToggle>
        </div>

        <div v-else-if="corpTab === 'opening'" class="stack">
          <div class="grid-3">
            <label class="field">
              <span class="field-label"><span>GRIP</span><FormLineBadge label="T2 S53 590" /></span>
              <MoneyInput
                :model-value="selectedCorp.opening?.notional?.grip"
                placeholder="$0"
                @update:model-value="(v) => updateNotional(selectedCorp!, { grip: v ?? undefined })"
              />
            </label>
            <label class="field">
              <span class="field-label"><span>ERDTOH</span><FormLineBadge label="T2 530" /></span>
              <MoneyInput
                :model-value="selectedCorp.opening?.notional?.eligibleRdtoh"
                placeholder="$0"
                @update:model-value="(v) => updateNotional(selectedCorp!, { eligibleRdtoh: v ?? undefined })"
              />
            </label>
            <label class="field">
              <span class="field-label"><span>NERDTOH</span><FormLineBadge label="T2 545" /></span>
              <MoneyInput
                :model-value="selectedCorp.opening?.notional?.nonEligibleRdtoh"
                placeholder="$0"
                @update:model-value="(v) => updateNotional(selectedCorp!, { nonEligibleRdtoh: v ?? undefined })"
              />
            </label>
            <label class="field">
              <span class="field-label"><span>CDA</span><FormLineBadge label="T2054" /></span>
              <MoneyInput
                :model-value="selectedCorp.opening?.notional?.cda"
                placeholder="$0"
                @update:model-value="(v) => updateNotional(selectedCorp!, { cda: v ?? undefined })"
              />
            </label>
            <label class="field">
              <span class="field-label"><span>AAII (prior year)</span><FormLineBadge label="ITA s. 125(7)" /></span>
              <MoneyInput
                :model-value="selectedCorp.opening?.adjustedAggregateInvestmentIncome"
                placeholder="$0"
                @update:model-value="(v) => updateOpening(selectedCorp!, { adjustedAggregateInvestmentIncome: v ?? undefined })"
              />
            </label>
            <label class="field">
              <span class="field-label"><span>Non-capital losses</span><FormLineBadge label="T2 S4 180" /></span>
              <MoneyInput
                :model-value="selectedCorp.opening?.nonCapitalLosses"
                placeholder="$0"
                @update:model-value="(v) => updateOpening(selectedCorp!, { nonCapitalLosses: v ?? undefined })"
              />
            </label>
            <label class="field">
              <span class="field-label"><span>Prior taxable income</span><FormLineBadge label="T2 360" /></span>
              <MoneyInput
                :model-value="selectedCorp.opening?.taxableIncome"
                placeholder="$0"
                @update:model-value="(v) => updateOpening(selectedCorp!, { taxableIncome: v ?? undefined })"
              />
            </label>
            <label class="field">
              <span class="field-label"><span>Business limit</span><FormLineBadge label="T2 428" /></span>
              <MoneyInput
                :model-value="selectedCorp.opening?.businessLimit"
                placeholder="$0"
                @update:model-value="(v) => updateOpening(selectedCorp!, { businessLimit: v ?? undefined })"
              />
            </label>
            <label class="field">
              <span class="field-label"><span>Taxable capital</span><FormLineBadge label="T2 S33 690" /></span>
              <MoneyInput
                :model-value="selectedCorp.opening?.taxableCapital"
                placeholder="$0"
                @update:model-value="(v) => updateOpening(selectedCorp!, { taxableCapital: v ?? undefined })"
              />
            </label>
            <label class="field">
              <span class="field-label">Opening safe income</span>
              <MoneyInput
                :model-value="selectedCorp.openingSafeIncome"
                placeholder="Not enforced"
                @update:model-value="(v) => updateCorp(selectedCorp!.id, { openingSafeIncome: v ?? undefined })"
              />
            </label>
          </div>

          <AdvancedToggle
            label="Advanced"
            summary="CDA breakdown, loss & donation schedules, prior taxes, balance sheet, SBC/SIB"
          >
            <div class="sub-heading-sm">CDA components (ITA s. 89(1))</div>
            <div class="grid-4">
              <label class="field">
                <span class="field-label">Net gains</span>
                <MoneyInput
                  :model-value="selectedCorp.opening?.notional?.cdaNetGains"
                  placeholder="$0"
                  @update:model-value="(v) => updateNotional(selectedCorp!, { cdaNetGains: v ?? undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">Capital divs received</span>
                <MoneyInput
                  :model-value="selectedCorp.opening?.notional?.cdaCapitalDividendsReceived"
                  placeholder="$0"
                  @update:model-value="(v) => updateNotional(selectedCorp!, { cdaCapitalDividendsReceived: v ?? undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">Capital divs paid</span>
                <MoneyInput
                  :model-value="selectedCorp.opening?.notional?.cdaCapitalDividendsPaid"
                  placeholder="$0"
                  @update:model-value="(v) => updateNotional(selectedCorp!, { cdaCapitalDividendsPaid: v ?? undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">Life insurance</span>
                <MoneyInput
                  :model-value="selectedCorp.opening?.notional?.cdaLifeInsurance"
                  placeholder="$0"
                  @update:model-value="(v) => updateNotional(selectedCorp!, { cdaLifeInsurance: v ?? undefined })"
                />
              </label>
            </div>

            <div
              v-for="mapDef in [
                { key: 'nonCapitalLossesByYear' as const, label: 'Non-capital losses by year-end' },
                { key: 'netCapitalLosses' as const, label: 'Net capital losses by year-end' },
                { key: 'donations' as const, label: 'Charitable donations carry-forward by year-end' },
              ]"
              :key="mapDef.key"
              class="sub-block-sm"
            >
              <div class="sub-header">
                <span class="sub-heading-sm">{{ mapDef.label }}</span>
                <div class="inline-add">
                  <input
                    v-model="newOpeningDate[`${selectedCorp.id}:${mapDef.key}`]"
                    type="date"
                    class="text-input date-picker-sm tabular-nums"
                    :aria-label="`${mapDef.label} year-end date`"
                  />
                  <button
                    type="button"
                    class="btn-secondary btn-sm"
                    @click="addOpeningMapEntry(selectedCorp, mapDef.key)"
                  >
                    Add
                  </button>
                </div>
              </div>
              <table v-if="openingMapEntries(selectedCorp, mapDef.key).length > 0" class="data-table">
                <tbody>
                  <tr v-for="[dt, amt] in openingMapEntries(selectedCorp, mapDef.key)" :key="dt">
                    <td class="tabular-nums">{{ dt }}</td>
                    <td class="col-money">
                      <MoneyInput
                        :model-value="amt"
                        placeholder="$0"
                        :aria-label="`${mapDef.label} for ${dt}`"
                        @update:model-value="(v) => setOpeningMapEntry(selectedCorp!, mapDef.key, dt, v)"
                      />
                    </td>
                    <td class="col-del">
                      <button
                        type="button"
                        class="del-btn"
                        aria-label="Remove entry"
                        @click="setOpeningMapEntry(selectedCorp!, mapDef.key, dt, null)"
                      >
                        <span class="icon icon-xs" aria-hidden="true">delete</span>
                      </button>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>

            <div class="sub-heading-sm">Prior tax return &amp; instalment bases</div>
            <div class="grid-3">
              <label class="field">
                <span class="field-label">Tax year start (T2 060)</span>
                <input
                  type="date"
                  class="text-input tabular-nums"
                  :value="selectedCorp.opening?.taxYearStart ?? ''"
                  @input="(e) => updateOpening(selectedCorp!, { taxYearStart: (e.target as HTMLInputElement).value || undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">Tax balance owing</span>
                <MoneyInput
                  :model-value="selectedCorp.opening?.taxOwing"
                  placeholder="$0"
                  @update:model-value="(v) => updateOpening(selectedCorp!, { taxOwing: v ?? undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">Tax owing due date</span>
                <input
                  type="date"
                  class="text-input tabular-nums"
                  :value="selectedCorp.opening?.taxOwingDue ?? ''"
                  @input="(e) => updateOpening(selectedCorp!, { taxOwingDue: (e.target as HTMLInputElement).value || undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">Part I federal tax (T2 700)</span>
                <MoneyInput
                  :model-value="selectedCorp.opening?.federalTax"
                  placeholder="$0"
                  @update:model-value="(v) => updateOpening(selectedCorp!, { federalTax: v ?? undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">Provincial tax (T2 760)</span>
                <MoneyInput
                  :model-value="selectedCorp.opening?.provincialTax"
                  placeholder="$0"
                  @update:model-value="(v) => updateOpening(selectedCorp!, { provincialTax: v ?? undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">Part III tax owing (s. 184(2))</span>
                <MoneyInput
                  :model-value="selectedCorp.opening?.partIIITaxOwing"
                  placeholder="$0"
                  @update:model-value="(v) => updateOpening(selectedCorp!, { partIIITaxOwing: v ?? undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">Second instalment base</span>
                <MoneyInput
                  :model-value="selectedCorp.opening?.secondInstalmentBase"
                  placeholder="$0"
                  @update:model-value="(v) => updateOpening(selectedCorp!, { secondInstalmentBase: v ?? undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">Provincial 2nd instalment base</span>
                <MoneyInput
                  :model-value="selectedCorp.opening?.provincialSecondInstalmentBase"
                  placeholder="$0"
                  @update:model-value="(v) => updateOpening(selectedCorp!, { provincialSecondInstalmentBase: v ?? undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">Business limit share (S23)</span>
                <RateInput
                  :model-value="selectedCorp.opening?.businessLimitShare"
                  placeholder="None"
                  @update:model-value="(v) => updateOpening(selectedCorp!, { businessLimitShare: v ?? undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">ERDTOH refund (T2 570)</span>
                <MoneyInput
                  :model-value="selectedCorp.opening?.dividendRefundFromEligibleRdtoh"
                  placeholder="$0"
                  @update:model-value="(v) => updateOpening(selectedCorp!, { dividendRefundFromEligibleRdtoh: v ?? undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">NERDTOH refund (T2 575)</span>
                <MoneyInput
                  :model-value="selectedCorp.opening?.dividendRefundFromNonEligibleRdtoh"
                  placeholder="$0"
                  @update:model-value="(v) => updateOpening(selectedCorp!, { dividendRefundFromNonEligibleRdtoh: v ?? undefined })"
                />
              </label>
              <label class="field">
                <span class="field-label">Eligible divs paid (S53 300)</span>
                <MoneyInput
                  :model-value="selectedCorp.opening?.eligibleDividendsPaid"
                  placeholder="$0"
                  @update:model-value="(v) => updateOpening(selectedCorp!, { eligibleDividendsPaid: v ?? undefined })"
                />
              </label>
            </div>

            <div class="checks-row sub-block-sm">
              <label class="check-field">
                <input
                  type="checkbox"
                  :checked="Boolean(selectedCorp.opening?.associated)"
                  @change="(e) => updateOpening(selectedCorp!, { associated: (e.target as HTMLInputElement).checked })"
                />
                <span>Associated in prior year</span>
              </label>
              <label class="check-field">
                <input
                  type="checkbox"
                  :checked="Boolean(selectedCorp.opening?.smallBusinessDeductionClaimed)"
                  @change="(e) => updateOpening(selectedCorp!, { smallBusinessDeductionClaimed: (e.target as HTMLInputElement).checked })"
                />
                <span>SBD claimed last year</span>
              </label>
              <label class="check-field">
                <input
                  type="checkbox"
                  :checked="Boolean(selectedCorp.smallBusinessCorporation)"
                  @change="(e) => updateCorp(selectedCorp!.id, { smallBusinessCorporation: (e.target as HTMLInputElement).checked })"
                />
                <span>Small business corporation (SBC)</span>
              </label>
              <label class="check-field">
                <input
                  type="checkbox"
                  :checked="Boolean(selectedCorp.specifiedInvestmentBusiness)"
                  @change="(e) => updateCorp(selectedCorp!.id, { specifiedInvestmentBusiness: (e.target as HTMLInputElement).checked })"
                />
                <span>Specified investment business (SIB)</span>
              </label>
              <label class="check-field">
                <input
                  type="checkbox"
                  :checked="Boolean(selectedCorp.quarterlyRemitter)"
                  @change="(e) => updateCorp(selectedCorp!.id, { quarterlyRemitter: (e.target as HTMLInputElement).checked })"
                />
                <span>Quarterly payroll remitter</span>
              </label>
            </div>

            <div class="sub-heading-sm">Schedule 33 balance sheet</div>
            <div class="grid-3">
              <label v-for="bf in BALANCE_SHEET_FIELDS" :key="bf.key" class="field">
                <span class="field-label">
                  <span>{{ bf.label }}</span>
                  <FormLineBadge :label="bf.line" />
                </span>
                <MoneyInput
                  :model-value="selectedCorp.opening?.balanceSheet?.[bf.key]"
                  placeholder="$0"
                  @update:model-value="(v) => updateBalanceSheet(selectedCorp!, bf.key, v)"
                />
              </label>
            </div>
          </AdvancedToggle>
        </div>

        <div v-else class="stack">
          <div class="sub-block first">
            <div class="sub-header">
              <h3 class="sub-heading">Estate freeze</h3>
              <label class="check-field">
                <input
                  type="checkbox"
                  :checked="Boolean(selectedCorp.freeze)"
                  @change="(e) => toggleFreeze(selectedCorp!, (e.target as HTMLInputElement).checked)"
                />
                <span>Enable freeze</span>
              </label>
            </div>

            <template v-if="selectedCorp.freeze">
              <div class="grid-3">
                <div class="field">
                  <span class="field-label">Freeze date</span>
                  <PlanDateInput
                    compact
                    empty-label="Required"
                    aria-label="Freeze date"
                    :model-value="selectedCorp.freeze.freezes"
                    @update:model-value="(v) => { if (v) updateFreeze(selectedCorp!, { freezes: v }); }"
                  />
                </div>
                <label class="field">
                  <span class="field-label">Appraisal value</span>
                  <MoneyInput
                    :model-value="selectedCorp.freeze.value"
                    placeholder="Prior year wind-up value"
                    @update:model-value="(v) => updateFreeze(selectedCorp!, { value: v ?? undefined })"
                  />
                </label>
                <label class="check-field check-aligned">
                  <input
                    type="checkbox"
                    :checked="Boolean(selectedCorp.freeze.nonVoting)"
                    @change="(e) => updateFreeze(selectedCorp!, { nonVoting: (e.target as HTMLInputElement).checked })"
                  />
                  <span>Frozen shares non-voting (s. 256(1.1))</span>
                </label>
              </div>

              <div class="sub-header sub-block-sm">
                <span class="sub-heading-sm">New growth common shares</span>
                <AddMenuButton
                  variant="secondary"
                  size="sm"
                  label="Add subscriber"
                  :items="freezeSubscriberAddItems"
                  @select="(holderId) => addFreezeShareholder(selectedCorp!, holderId)"
                />
              </div>
              <table v-if="(selectedCorp.freeze.shareholders?.length ?? 0) > 0" class="data-table">
                <thead>
                  <tr>
                    <th>Subscriber</th>
                    <th>Shares</th>
                    <th>Subscription ACB</th>
                    <th>Elected out of rollover</th>
                    <th class="col-del" />
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="(fs, fIdx) in selectedCorp.freeze.shareholders ?? []" :key="fIdx">
                    <td>
                      <select
                        class="text-input"
                        :value="fs.holderId"
                        aria-label="Subscriber"
                        @change="(e) => updateFreezeShareholder(selectedCorp!, fIdx, { holderId: (e.target as HTMLSelectElement).value })"
                      >
                        <option v-for="opt in freezeHolderOptions" :key="opt.id" :value="opt.id">
                          {{ opt.label }}
                        </option>
                      </select>
                    </td>
                    <td class="col-rate">
                      <input
                        type="number"
                        min="0"
                        class="text-input tabular-nums"
                        :value="fs.shares"
                        aria-label="Number of shares"
                        @input="(e) => updateFreezeShareholder(selectedCorp!, fIdx, { shares: Number((e.target as HTMLInputElement).value) || 0 })"
                      />
                    </td>
                    <td class="col-money">
                      <MoneyInput
                        :model-value="fs.adjustedCostBase"
                        placeholder="$0"
                        aria-label="Subscription ACB"
                        @update:model-value="(v) => updateFreezeShareholder(selectedCorp!, fIdx, { adjustedCostBase: v ?? undefined })"
                      />
                    </td>
                    <td class="col-rate">
                      <input
                        type="number"
                        min="0"
                        class="text-input tabular-nums"
                        :value="fs.sharesElectedOutOfSpousalRollover ?? ''"
                        placeholder="0"
                        aria-label="Shares elected out of spousal rollover"
                        @input="(e) => updateFreezeShareholder(selectedCorp!, fIdx, { sharesElectedOutOfSpousalRollover: parseOptionalInt((e.target as HTMLInputElement).value) })"
                      />
                    </td>
                    <td class="col-del">
                      <button
                        type="button"
                        class="del-btn"
                        aria-label="Remove subscriber"
                        @click="removeFreezeShareholder(selectedCorp!, fIdx)"
                      >
                        <span class="icon icon-xs" aria-hidden="true">delete</span>
                      </button>
                    </td>
                  </tr>
                </tbody>
              </table>

              <AdvancedToggle label="Advanced" summary="Specified class terms (ITA s. 256(1.1))">
                <div class="grid-3">
                  <label class="field">
                    <span class="field-label">Consideration FMV</span>
                    <MoneyInput
                      :model-value="selectedCorp.freeze.specifiedClassTerms?.considerationFairMarketValue"
                      placeholder="$0"
                      @update:model-value="(v) => updateFreezeTerms(selectedCorp!, { considerationFairMarketValue: v ?? 0 })"
                    />
                  </label>
                  <label class="field">
                    <span class="field-label">Maximum dividend rate</span>
                    <RateInput
                      :model-value="selectedCorp.freeze.specifiedClassTerms?.maximumDividendRate"
                      placeholder="5"
                      @update:model-value="(v) => updateFreezeTerms(selectedCorp!, { maximumDividendRate: v ?? 0 })"
                    />
                  </label>
                  <label class="check-field check-aligned">
                    <input
                      type="checkbox"
                      :checked="Boolean(selectedCorp.freeze.specifiedClassTerms?.fixedDividend)"
                      @change="(e) => updateFreezeTerms(selectedCorp!, { fixedDividend: (e.target as HTMLInputElement).checked })"
                    />
                    <span>Fixed dividend</span>
                  </label>
                  <label class="check-field">
                    <input
                      type="checkbox"
                      :checked="Boolean(selectedCorp.freeze.specifiedClassTerms?.convertibleOrExchangeable)"
                      @change="(e) => updateFreezeTerms(selectedCorp!, { convertibleOrExchangeable: (e.target as HTMLInputElement).checked })"
                    />
                    <span>Convertible or exchangeable</span>
                  </label>
                </div>
              </AdvancedToggle>
            </template>
            <p v-else class="muted-note">No estate freeze scheduled for this corporation.</p>
          </div>

          <div class="sub-block">
            <h3 class="sub-heading">Freeze payouts</h3>
            <div class="grid-3">
              <label class="field">
                <span class="field-label">Payout structure</span>
                <select
                  class="text-input"
                  :value="selectedCorp.freezePayouts?._type ?? ''"
                  @change="(e) => setFreezePayoutMode(selectedCorp!, (e.target as HTMLSelectElement).value)"
                >
                  <option value="">None</option>
                  <option value="CLASSIC">Classic (fixed dividend rate)</option>
                  <option value="WASTING">Wasting (annual redemptions)</option>
                </select>
              </label>

              <label v-if="selectedCorp.freezePayouts?._type === 'CLASSIC'" class="field">
                <span class="field-label">Dividend rate cap</span>
                <RateInput
                  :model-value="selectedCorp.freezePayouts.dividendRate"
                  placeholder="No limit"
                  @update:model-value="(v) => updateCorp(selectedCorp!.id, { freezePayouts: { _type: 'CLASSIC', dividendRate: v ?? undefined } })"
                />
              </label>

              <template v-else-if="selectedCorp.freezePayouts?._type === 'WASTING'">
                <label class="field">
                  <span class="field-label">Redeem up to / yr</span>
                  <MoneyInput
                    :model-value="selectedCorp.freezePayouts.redeemUpTo"
                    placeholder="No limit"
                    @update:model-value="(v) => updateCorp(selectedCorp!.id, { freezePayouts: { ...(selectedCorp!.freezePayouts as Extract<FreezePayouts, { _type: 'WASTING' }>), _type: 'WASTING', redeemUpTo: v ?? undefined } })"
                  />
                </label>
                <label class="field">
                  <span class="field-label">Keep frozen</span>
                  <MoneyInput
                    :model-value="selectedCorp.freezePayouts.keepFrozen"
                    placeholder="$0"
                    @update:model-value="(v) => updateCorp(selectedCorp!.id, { freezePayouts: { ...(selectedCorp!.freezePayouts as Extract<FreezePayouts, { _type: 'WASTING' }>), _type: 'WASTING', keepFrozen: v ?? undefined } })"
                  />
                </label>
                <label class="field">
                  <span class="field-label">Redemption growth</span>
                  <select
                    class="text-input"
                    :value="selectedCorp.freezePayouts.growth?._type ?? ''"
                    @change="(e) => updateCorp(selectedCorp!.id, { freezePayouts: { ...(selectedCorp!.freezePayouts as Extract<FreezePayouts, { _type: 'WASTING' }>), _type: 'WASTING', growth: setGrowthOnFixed(selectedCorp!.freezePayouts?._type === 'WASTING' ? selectedCorp!.freezePayouts.growth : undefined, (e.target as HTMLSelectElement).value) } })"
                  >
                    <option value="">Default (inflation)</option>
                    <option value="INFLATION">Inflation</option>
                    <option value="NONE">None</option>
                    <option value="WAGES">Wages</option>
                    <option value="SHELTER">Shelter</option>
                    <option value="RATE">Custom rate</option>
                  </select>
                </label>
              </template>
            </div>
          </div>

          <div class="sub-block">
            <h3 class="sub-heading">Closing &amp; winding up</h3>
            <div class="grid-2">
              <div class="field">
                <span class="field-label">Corporation closes</span>
                <PlanDateInput
                  compact
                  empty-label="Wound up after death"
                  aria-label="Corporation closing date"
                  :context="{ excludeCorporationId: selectedCorp.id }"
                  :model-value="selectedCorp.closes"
                  @update:model-value="(v) => updateCorp(selectedCorp!.id, { closes: v ?? undefined })"
                />
              </div>
              <label class="check-field check-aligned">
                <input
                  type="checkbox"
                  :checked="Boolean(selectedCorp.distributedOnWindingUp)"
                  @change="(e) => updateCorp(selectedCorp!.id, { distributedOnWindingUp: (e.target as HTMLInputElement).checked })"
                />
                <span>Distribute subsidiary assets on winding up (ITA s. 88(1))</span>
              </label>
            </div>
          </div>
        </div>
      </SectionCard>

      <SectionCard
        v-else-if="selectedBiz"
        :title="selectedBiz.name || selectedBiz.id"
        subtitle="Sole proprietorship (Form T2125)"
        accent="selected"
      >
        <template #actions>
          <button type="button" class="btn-danger" @click="removeBiz(selectedBiz.id)">
            <span class="icon icon-sm" aria-hidden="true">delete</span>
            <span>Delete</span>
          </button>
        </template>

        <div class="grid-3">
          <label class="field">
            <span class="field-label">Business name</span>
            <input
              type="text"
              class="text-input"
              :value="selectedBiz.name ?? ''"
              @input="(e) => updateBiz(selectedBiz!.id, { name: (e.target as HTMLInputElement).value })"
            />
          </label>
          <label class="field">
            <span class="field-label">Owner</span>
            <select
              class="text-input"
              :value="selectedBiz.ownerId"
              @change="(e) => updateBiz(selectedBiz!.id, { ownerId: (e.target as HTMLSelectElement).value })"
            >
              <option v-for="p in taxpayers" :key="p.id" :value="p.id">
                {{ p.name || p.id }}
              </option>
            </select>
          </label>
          <label class="field">
            <span class="field-label">T2125 type</span>
            <select
              class="text-input"
              :value="selectedBiz.type ?? 'BUSINESS'"
              @change="(e) => updateBiz(selectedBiz!.id, { type: (e.target as HTMLSelectElement).value as Business['type'] })"
            >
              <option value="BUSINESS">Business</option>
              <option value="PROFESSIONAL">Professional</option>
              <option value="COMMISSION">Commission</option>
            </select>
          </label>
          <label class="field">
            <span class="field-label"><span>Gross revenue / yr</span><FormLineBadge label="T2125" /></span>
            <MoneyInput
              :model-value="selectedBiz.businessIncome.amount._type === 'FIXED' ? selectedBiz.businessIncome.amount.value : null"
              placeholder="$0"
              @update:model-value="(v) => updateBiz(selectedBiz!.id, { businessIncome: { ...selectedBiz!.businessIncome, amount: fixedAmount(v ?? 0) } })"
            />
          </label>
          <label class="field">
            <span class="field-label">Paid to account</span>
            <select
              class="text-input"
              :value="selectedBiz.toAccountId ?? ''"
              @change="(e) => updateBiz(selectedBiz!.id, { toAccountId: (e.target as HTMLSelectElement).value || undefined })"
            >
              <option value="">Default cash-flow account</option>
              <option v-for="acc in personalAccounts" :key="acc.id" :value="acc.id">
                {{ acc.name || acc.id }}
              </option>
            </select>
          </label>
          <label class="field">
            <span class="field-label"><span>Work-space carry-forward</span><FormLineBadge label="T2125 7L" /></span>
            <MoneyInput
              :model-value="selectedBiz.workSpaceInHomeCarriedForward"
              placeholder="$0"
              @update:model-value="(v) => updateBiz(selectedBiz!.id, { workSpaceInHomeCarriedForward: v ?? undefined })"
            />
          </label>
          <div class="field">
            <span class="field-label">Starts</span>
            <PlanDateInput
              compact
              empty-label="Start of plan"
              aria-label="Business income start date"
              :model-value="selectedBiz.businessIncome.starts"
              @update:model-value="(v) => updateBiz(selectedBiz!.id, { businessIncome: { ...selectedBiz!.businessIncome, starts: v ?? undefined } })"
            />
          </div>
          <div class="field">
            <span class="field-label">Ends</span>
            <PlanDateInput
              compact
              empty-label="End of plan"
              aria-label="Business income end date"
              :model-value="selectedBiz.businessIncome.ends"
              @update:model-value="(v) => updateBiz(selectedBiz!.id, { businessIncome: { ...selectedBiz!.businessIncome, ends: v ?? undefined } })"
            />
          </div>
        </div>

        <RunningCostsTable
          :model-value="selectedBiz.runningCosts"
          :entity-key="selectedBiz.id"
          @update:model-value="(v) => updateBiz(selectedBiz!.id, { runningCosts: v })"
        />

        <AdvancedToggle label="Advanced" :summary="`Income before start, ${bizSalesTaxName}`">
          <div class="grid-3">
            <label class="field">
              <span class="field-label">Business income before start</span>
              <MoneyInput
                :model-value="selectedBiz.beforeStart?.businessIncome"
                placeholder="$0"
                @update:model-value="(v) => updateBiz(selectedBiz!.id, { beforeStart: { ...(selectedBiz!.beforeStart ?? {}), businessIncome: v ?? undefined } })"
              />
            </label>
            <label class="field">
              <span class="field-label">Expenses before start</span>
              <MoneyInput
                :model-value="selectedBiz.beforeStart?.expenses"
                placeholder="$0"
                @update:model-value="(v) => updateBiz(selectedBiz!.id, { beforeStart: { ...(selectedBiz!.beforeStart ?? {}), expenses: v ?? undefined } })"
              />
            </label>
            <label class="field">
              <span class="field-label">{{ bizSalesTaxName }} method</span>
              <select
                class="text-input"
                :value="selectedBiz.businessIncome.hst?.method ?? ''"
                @change="(e) => updateHst('biz', selectedBiz!.id, selectedBiz!.businessIncome.hst, { method: ((e.target as HTMLSelectElement).value || undefined) as Hst['method'] })"
              >
                <option value="">Not registered</option>
                <option value="REGULAR">Regular method</option>
                <option value="QUICK">Quick method</option>
              </select>
            </label>
          </div>
        </AdvancedToggle>
      </SectionCard>

      <SectionCard
        v-else
        title="No businesses yet"
        subtitle="Add a Canadian-controlled private corporation or sole proprietorship"
      >
        <AddMenuButton
          label="Add business"
          :items="BUSINESS_ENTITY_ADD_ITEMS"
          @select="onAddBusinessItem"
        />
      </SectionCard>
    </template>

    <template v-else>
      <template v-if="interCorpLoans.length > 0">
        <EntitySelector
          :items="loanSelectorItems"
          :selected-id="selectedLoan?.id ?? null"
          @select="(id) => (selectedLoanId = id)"
        />

        <SectionCard
          v-if="selectedLoan"
          :title="selectedLoan.name || selectedLoan.id"
          subtitle="Inter-corporate loan"
          accent="selected"
        >
          <template #actions>
            <button type="button" class="btn-danger" @click="removeInterCorpLoan(selectedLoan.id)">
              <span class="icon icon-sm" aria-hidden="true">delete</span>
              <span>Delete</span>
            </button>
          </template>

          <div class="grid-3">
            <label class="field">
              <span class="field-label">Name</span>
              <input
                type="text"
                class="text-input"
                :value="selectedLoan.name ?? ''"
                @input="(e) => updateInterCorpLoan(selectedLoan!.id, { name: (e.target as HTMLInputElement).value })"
              />
            </label>
            <label class="field">
              <span class="field-label">Lender corporation</span>
              <select
                class="text-input"
                :value="selectedLoan.lenderId"
                @change="(e) => updateInterCorpLoan(selectedLoan!.id, { lenderId: (e.target as HTMLSelectElement).value })"
              >
                <option v-for="c in corporations" :key="c.id" :value="c.id">
                  {{ c.name || c.id }}
                </option>
              </select>
            </label>
            <label class="field">
              <span class="field-label">Borrower corporation</span>
              <select
                class="text-input"
                :value="selectedLoan.borrowerId"
                @change="(e) => updateInterCorpLoan(selectedLoan!.id, { borrowerId: (e.target as HTMLSelectElement).value })"
              >
                <option v-for="c in corporations" :key="c.id" :value="c.id">
                  {{ c.name || c.id }}
                </option>
              </select>
            </label>
            <label class="field">
              <span class="field-label">Annual interest rate</span>
              <RateInput
                :model-value="selectedLoan.interestRate"
                placeholder="0"
                @update:model-value="(v) => updateInterCorpLoan(selectedLoan!.id, { interestRate: v ?? 0 })"
              />
            </label>
            <label class="field">
              <span class="field-label">Unpaid interest at start</span>
              <MoneyInput
                :model-value="selectedLoan.interestOwingAtStart"
                placeholder="$0"
                @update:model-value="(v) => updateInterCorpLoan(selectedLoan!.id, { interestOwingAtStart: v ?? undefined })"
              />
            </label>
            <label class="field">
              <span class="field-label">Deductible from</span>
              <select
                class="text-input"
                :value="selectedLoan.deductibleFrom ?? ''"
                @change="(e) => updateInterCorpLoan(selectedLoan!.id, { deductibleFrom: ((e.target as HTMLSelectElement).value || undefined) as InterCorporateLoan['deductibleFrom'] })"
              >
                <option value="">Automatic</option>
                <option value="BUSINESS_INCOME">Business income</option>
                <option value="INVESTMENT_INCOME">Investment income</option>
              </select>
            </label>
            <label class="check-field check-aligned">
              <input
                type="checkbox"
                :checked="Boolean(selectedLoan.interestDeductible)"
                @change="(e) => updateInterCorpLoan(selectedLoan!.id, { interestDeductible: (e.target as HTMLInputElement).checked })"
              />
              <span>Interest deductible (ITA s. 20(1)(c)(i))</span>
            </label>
          </div>

          <div class="sub-block">
            <div class="sub-header">
              <h3 class="sub-heading">Advances</h3>
              <button
                type="button"
                class="btn-secondary btn-sm"
                @click="updateInterCorpLoan(selectedLoan.id, { advances: [...(selectedLoan.advances ?? []), { amount: 0 }] })"
              >
                Add advance
              </button>
            </div>
            <table v-if="(selectedLoan.advances?.length ?? 0) > 0" class="data-table">
              <thead>
                <tr>
                  <th>Date (empty: owing at start)</th>
                  <th>Amount</th>
                  <th class="col-del" />
                </tr>
              </thead>
              <tbody>
                <tr v-for="(adv, aIdx) in selectedLoan.advances ?? []" :key="aIdx">
                  <td>
                    <input
                      type="date"
                      class="text-input tabular-nums"
                      :value="adv.date ?? ''"
                      aria-label="Advance date"
                      @input="(e) => { const list = [...(selectedLoan!.advances ?? [])]; list[aIdx] = { ...adv, date: (e.target as HTMLInputElement).value || undefined }; updateInterCorpLoan(selectedLoan!.id, { advances: list }); }"
                    />
                  </td>
                  <td class="col-money">
                    <MoneyInput
                      :model-value="adv.amount"
                      placeholder="$0"
                      aria-label="Advance amount"
                      @update:model-value="(v) => { const list = [...(selectedLoan!.advances ?? [])]; list[aIdx] = { ...adv, amount: v ?? 0 }; updateInterCorpLoan(selectedLoan!.id, { advances: list }); }"
                    />
                  </td>
                  <td class="col-del">
                    <button
                      type="button"
                      class="del-btn"
                      aria-label="Remove advance"
                      @click="updateInterCorpLoan(selectedLoan!.id, { advances: (selectedLoan!.advances ?? []).filter((_, i) => i !== aIdx) })"
                    >
                      <span class="icon icon-xs" aria-hidden="true">delete</span>
                    </button>
                  </td>
                </tr>
              </tbody>
            </table>
            <p v-else class="muted-note">No advances entered.</p>
          </div>

          <div class="sub-block">
            <div class="sub-header">
              <h3 class="sub-heading">Repayments</h3>
              <button
                type="button"
                class="btn-secondary btn-sm"
                @click="updateInterCorpLoan(selectedLoan.id, { repayments: [...(selectedLoan.repayments ?? []), { date: currentPlan.startDate ?? '2026-01-01', amount: 0 }] })"
              >
                Add repayment
              </button>
            </div>
            <table v-if="(selectedLoan.repayments?.length ?? 0) > 0" class="data-table">
              <thead>
                <tr>
                  <th>Date</th>
                  <th>Amount</th>
                  <th class="col-del" />
                </tr>
              </thead>
              <tbody>
                <tr v-for="(rep, rIdx) in selectedLoan.repayments ?? []" :key="rIdx">
                  <td>
                    <input
                      type="date"
                      class="text-input tabular-nums"
                      :value="rep.date"
                      aria-label="Repayment date"
                      @input="(e) => { const list = [...(selectedLoan!.repayments ?? [])]; list[rIdx] = { ...rep, date: (e.target as HTMLInputElement).value }; updateInterCorpLoan(selectedLoan!.id, { repayments: list }); }"
                    />
                  </td>
                  <td class="col-money">
                    <MoneyInput
                      :model-value="rep.amount"
                      placeholder="$0"
                      aria-label="Repayment amount"
                      @update:model-value="(v) => { const list = [...(selectedLoan!.repayments ?? [])]; list[rIdx] = { ...rep, amount: v ?? 0 }; updateInterCorpLoan(selectedLoan!.id, { repayments: list }); }"
                    />
                  </td>
                  <td class="col-del">
                    <button
                      type="button"
                      class="del-btn"
                      aria-label="Remove repayment"
                      @click="updateInterCorpLoan(selectedLoan!.id, { repayments: (selectedLoan!.repayments ?? []).filter((_, i) => i !== rIdx) })"
                    >
                      <span class="icon icon-xs" aria-hidden="true">delete</span>
                    </button>
                  </td>
                </tr>
              </tbody>
            </table>
            <p v-else class="muted-note">No scheduled repayments entered.</p>
          </div>
        </SectionCard>
      </template>
      <SectionCard
        v-else
        title="No inter-corporate loans"
        subtitle="Track lending, interest deductibility, advances, and repayments between corporations"
      >
        <AddMenuButton
          label="Add inter-corporate loan"
          :items="INTER_CORP_LOAN_ADD_ITEMS"
          @select="addInterCorpLoan"
        />
      </SectionCard>
    </template>
  </div>
</template>

<style scoped>
.view-tabs,
.tabs-bar {
  display: flex;
  gap: 4px;
  border-bottom: 1px solid var(--color-border);
}

.view-tabs {
  margin-bottom: var(--space-md);
}

.tabs-bar {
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

.stack {
  display: flex;
  flex-direction: column;
}

.sub-block {
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px solid var(--color-border);
}

.sub-block.first {
  margin-top: 0;
  padding-top: 0;
  border-top: none;
}

.sub-block-sm {
  margin-top: 14px;
}

.sub-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}

.sub-heading {
  margin: 0 0 10px;
  font-size: 13px;
  font-weight: 600;
}

.sub-header .sub-heading {
  margin: 0;
}

.sub-heading-sm {
  margin: 12px 0 8px;
  font-size: 12px;
  font-weight: 600;
  color: var(--color-on-surface-variant);
}

.sub-header .sub-heading-sm {
  margin: 0;
}

.inline-add {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.picker-select {
  width: 210px;
  height: 30px;
}

.date-picker-sm {
  width: 150px;
  height: 30px;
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
  gap: 12px;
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

.checks-row,
.empty-actions {
  display: flex;
  gap: 14px;
  flex-wrap: wrap;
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

.detail-row td {
  background: var(--color-surface);
  padding: 12px;
}

.col-money {
  width: 132px;
}

.col-rate {
  width: 104px;
}

.col-dates {
  width: 180px;
}

.col-del {
  width: 36px;
}

.col-actions {
  width: 68px;
  white-space: nowrap;
}

.icon-btn,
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

.icon-btn:hover {
  background: var(--color-primary-container);
  color: var(--color-primary);
}

.del-btn:hover {
  background: var(--color-error-container);
  color: var(--color-error);
}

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
</style>
