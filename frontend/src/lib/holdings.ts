import type { AddMenuItem } from '@/components/ui/AddMenuButton.vue';
import type { components } from '@/api/schema';

export type Holdings = components['schemas']['Holdings'];
export type SummaryHoldings = components['schemas']['SummaryHoldings'];
export type ListedHoldings = components['schemas']['ListedHoldings'];
export type Investment = components['schemas']['Investment'];
export type InvestmentType = NonNullable<Investment['type']>;
export type Yields = components['schemas']['Yields'];
export type Trading = components['schemas']['Trading'];
export type TargetWeightsTrading = components['schemas']['TargetWeightsTrading'];
export type AccountBreakdown =
  components['schemas']['PlanInputSummarizer.PlanInputSummary.AccountBreakdown'];

export const INVESTMENT_TYPES: ReadonlyArray<{ value: InvestmentType; label: string }> = [
  { value: 'SHARE_OF_A_CORPORATION', label: 'Share of a corporation' },
  { value: 'UNIT_OF_A_MUTUAL_FUND_TRUST', label: 'Unit of a mutual fund trust' },
  { value: 'DEBT_OF_A_CORPORATION', label: 'Debt of a corporation' },
  {
    value: 'LONG_TERM_DEBT_OF_A_FINANCIAL_INSTITUTION',
    label: 'Long-term debt of a financial institution',
  },
  { value: 'DEBT_OF_A_GOVERNMENT', label: 'Debt of a government' },
  { value: 'CASH', label: 'Cash (CAD)' },
];

export const SUMMARY_INVESTMENT_TYPES: ReadonlyArray<{ value: InvestmentType; label: string }> =
  INVESTMENT_TYPES.filter((it) => it.value !== 'CASH');

export const YIELD_FIELDS: ReadonlyArray<{ key: keyof Yields; label: string; badge?: string }> = [
  { key: 'interestRate', label: 'Interest rate', badge: 'T5 13' },
  { key: 'eligibleDividendRate', label: 'Eligible dividend rate', badge: 'T5 24' },
  { key: 'nonEligibleDividendRate', label: 'Non-eligible dividend rate', badge: 'T5 10' },
  { key: 'capitalGainsRate', label: 'Capital gains rate', badge: 'T3 21' },
  { key: 'foreignIncomeRate', label: 'Foreign income rate', badge: 'T5 15' },
  { key: 'foreignTaxRate', label: 'Foreign tax paid rate', badge: 'T5 16' },
  { key: 'returnOfCapitalRate', label: 'Return of capital rate' },
];

export const HOLDING_ADD_ITEMS: readonly AddMenuItem[] = [
  {
    id: 'CASH',
    label: 'Cash (CAD)',
    description: 'CAD cash balance held inside this account',
    icon: 'payments',
  },
  {
    id: 'LISTED',
    label: 'Listed holding',
    description: 'ETF, stock, mutual fund, or bond',
    icon: 'show_chart',
  },
];

export function holdingsModeOf(holdings: Holdings | undefined): 'SUMMARY' | 'LISTED' {
  return holdings?._type === 'LISTED' ? 'LISTED' : 'SUMMARY';
}

export function summaryHoldingsOf(holdings: Holdings | undefined): SummaryHoldings | null {
  return holdings?._type === 'SUMMARY' ? holdings : null;
}

export function listedHoldingsOf(holdings: Holdings | undefined): ListedHoldings | null {
  return holdings?._type === 'LISTED' ? holdings : null;
}

export function isCashHolding(inv: Investment): boolean {
  return inv.type === 'CASH';
}

export function sortedListedHoldings(investments: readonly Investment[] | undefined): Investment[] {
  const list = investments ?? [];
  return [...list.filter(isCashHolding), ...list.filter((h) => !isCashHolding(h))];
}

export function createHolding(
  existing: readonly Investment[],
  type?: InvestmentType,
): Investment {
  const existingIds = new Set(existing.map((h) => h.id));
  const isCash = type === 'CASH';
  const prefix = isCash ? 'cash' : 'inv';
  let idx = existing.length + 1;
  while (existingIds.has(`${prefix}-${idx}`)) {
    idx += 1;
  }
  return {
    id: `${prefix}-${idx}`,
    name: isCash ? 'Cash (CAD)' : `Holding ${idx}`,
    balance: 0,
    type,
  };
}

export function applyHoldingType(
  inv: Investment,
  nextType: InvestmentType | undefined,
): Investment {
  if (nextType === 'CASH') {
    return {
      ...inv,
      type: nextType,
      security: undefined,
      adjustedCostBase: undefined,
      yields: undefined,
      ownedSince: undefined,
      taxableDividendsReceivedBefore: undefined,
      capitalDividendsReceivedBefore: undefined,
      electedOutOfSpousalRolloverShare: undefined,
      moreThanFivePercentOfAClassOwned: undefined,
      exactlyFivePercentOfAClassOwned: undefined,
      designatedToCorporationsPartnershipsOrTrustsBefore: undefined,
      deemedDispositionGain: undefined,
    };
  }
  return { ...inv, type: nextType };
}
