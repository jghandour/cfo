import { Count, Day, enumLabel, Money, Rate, Year } from '@/lib/format';
import { formatPlanAmount } from '@/lib/planAmount';
import { formatPlanDate } from '@/lib/planDate';
import type { components } from '@/api/schema';

export type ProjectionRequest = components['schemas']['ProjectionRequest'];
export type DecisionVariable = components['schemas']['DecisionVariable'];
export type Offer = components['schemas']['OptimizationEngine.OptionsResponse.Offer'];

export type LeverCategoryId = 'retirement' | 'drawdown' | 'registered' | 'corporate' | 'insurance' | 'gifts';

export interface LeverCategoryMeta {
  id: LeverCategoryId;
  title: string;
  description: string;
}

export const LEVER_CATEGORIES: readonly LeverCategoryMeta[] = [
  { id: 'retirement', title: 'Retirement & Pensions', description: 'Retirement dates, CPP/OAS start ages, and CPP sharing' },
  { id: 'drawdown', title: 'Drawdown & Splitting', description: 'Drawdown presets, funding order, and pension splitting' },
  { id: 'registered', title: 'Registered Accounts', description: 'RRSP deduction floor, RRIF/LIF conversions, and RESP rules' },
  { id: 'corporate', title: 'Corporations & Estate', description: 'Salaries, dividends, realized gains, freezes, closings, and trusts' },
  { id: 'insurance', title: 'Insurance', description: 'Policy retention, ownership, and coverage levels' },
  { id: 'gifts', title: 'Dependants & Gifts', description: 'Annual parental gifts to child accounts' },
] as const;

export const DEFAULT_ENABLED_TYPES: ReadonlySet<DecisionVariable['_type']> = new Set([
  'CPP_START_AGE',
  'OAS_START_AGE',
]);

export function offeredValuesOf(v: DecisionVariable): readonly unknown[] {
  switch (v._type) {
    case 'RETIREMENT_DATE':
      return v.dates ?? [];
    case 'CPP_START_AGE':
    case 'OAS_START_AGE':
      return v.ages ?? [];
    case 'CPP_SHARING':
      return v.shared ?? [];
    case 'PENSION_SPLIT_SHARE':
      return v.shares ?? [];
    case 'DRAWDOWN_SPLIT':
      return v.splits ?? [];
    case 'STRATEGY':
      return v.presets ?? [];
    case 'SOURCE_ORDER':
      return v.orders ?? [];
    case 'INCOME_FLOOR':
    case 'RRSP_DEDUCTION_FLOOR':
      return v.floors ?? [];
    case 'INCOME_CEILING':
      return v.ceilings ?? [];
    case 'RRIF_CONVERSION':
    case 'LIF_CONVERSION':
      return v.converts ?? [];
    case 'LIF_UNLOCK':
      return v.unlocked ?? [];
    case 'RESP_CONTRIBUTION':
      return v.modes ?? [];
    case 'RESP_EAP_DRAWDOWN':
      return v.policies ?? [];
    case 'INCOME_AMOUNT':
    case 'CHILD_GIFT':
      return v.amounts ?? [];
    case 'INCOME_END':
      return v.ends ?? [];
    case 'SALARY_TARGET':
      return v.targets ?? [];
    case 'SALARY_DIVIDEND_MIX':
      return v.salaryShares ?? [];
    case 'GAINS_REALIZED':
      return v.realizings ?? [];
    case 'CORPORATION_CLOSING':
      return v.closings ?? [];
    case 'ESTATE_FREEZE':
      return v.years ?? [];
    case 'FREEZE_PAYOUT':
      return v.payouts ?? [];
    case 'SHARES_ROLLOVER_ELECTION':
      return v.electedShares ?? [];
    case 'TRUST_ALLOCATION':
      return v.allocations ?? [];
    case 'LIFE_INSURANCE':
      return v.held ?? [];
    case 'POLICY_AMOUNT':
      return v.coverages ?? [];
    case 'POLICY_OWNER':
      return v.owners ?? [];
  }
}

export function activeChoicesOnly(choices: readonly DecisionVariable[] | undefined): DecisionVariable[] {
  if (!choices) return [];
  return choices.filter((ch) => offeredValuesOf(ch).length === 1);
}

export function categoryOf(v: DecisionVariable): LeverCategoryId {
  switch (v._type) {
    case 'RETIREMENT_DATE':
    case 'CPP_START_AGE':
    case 'OAS_START_AGE':
    case 'CPP_SHARING':
      return 'retirement';
    case 'STRATEGY':
    case 'SOURCE_ORDER':
    case 'DRAWDOWN_SPLIT':
    case 'PENSION_SPLIT_SHARE':
    case 'INCOME_FLOOR':
    case 'INCOME_CEILING':
      return 'drawdown';
    case 'RRSP_DEDUCTION_FLOOR':
    case 'RRIF_CONVERSION':
    case 'LIF_CONVERSION':
    case 'LIF_UNLOCK':
    case 'RESP_CONTRIBUTION':
    case 'RESP_EAP_DRAWDOWN':
      return 'registered';
    case 'LIFE_INSURANCE':
    case 'POLICY_OWNER':
    case 'POLICY_AMOUNT':
      return 'insurance';
    case 'CHILD_GIFT':
      return 'gifts';
    default:
      return 'corporate';
  }
}

export function leverKey(v: DecisionVariable): string {
  switch (v._type) {
    case 'SHARES_ROLLOVER_ELECTION':
      return `${v._type}:${v.corporationId}:${v.personId}:${v.shareClassId ?? 'freeze'}`;
    case 'RETIREMENT_DATE':
    case 'CPP_START_AGE':
    case 'OAS_START_AGE':
    case 'RRSP_DEDUCTION_FLOOR':
      return `${v._type}:${v.personId}`;
    case 'PENSION_SPLIT_SHARE':
      return `${v._type}:${v.fromId}`;
    case 'INCOME_FLOOR':
    case 'INCOME_CEILING':
      return `${v._type}:${v.targetId}`;
    case 'RRIF_CONVERSION':
    case 'LIF_CONVERSION':
    case 'LIF_UNLOCK':
    case 'RESP_CONTRIBUTION':
    case 'RESP_EAP_DRAWDOWN':
    case 'GAINS_REALIZED':
    case 'CHILD_GIFT':
      return `${v._type}:${v.accountId}`;
    case 'INCOME_AMOUNT':
    case 'INCOME_END':
    case 'SALARY_TARGET':
      return `${v._type}:${v.incomeId}`;
    case 'CORPORATION_CLOSING':
    case 'ESTATE_FREEZE':
    case 'FREEZE_PAYOUT':
      return `${v._type}:${v.corporationId}`;
    case 'TRUST_ALLOCATION':
      return `${v._type}:${v.trustId}`;
    case 'LIFE_INSURANCE':
    case 'POLICY_AMOUNT':
    case 'POLICY_OWNER':
      return `${v._type}:${v.policyId}`;
    default:
      return `${v._type}:plan`;
  }
}

export function personLabel(plan: Partial<ProjectionRequest>, personId: string | undefined): string {
  if (!personId) return 'Household';
  const person = (plan.people ?? []).find((p) => p.id === personId);
  return person?.name || personId;
}

export function corpLabel(plan: Partial<ProjectionRequest>, corpId: string | undefined): string {
  if (!corpId) return 'Corporation';
  const corp = (plan.corporations ?? []).find((c) => c.id === corpId);
  return corp?.name || corpId;
}

function beneficiaryLabel(plan: Partial<ProjectionRequest>, id: string | undefined): string {
  if (!id) return 'Beneficiary';
  const person = (plan.people ?? []).find((p) => p.id === id);
  if (person) return person.name || person.id;
  const outside = (plan.outsidePeople ?? []).find((p) => p.id === id);
  if (outside) return outside.id;
  const corp = (plan.corporations ?? []).find((c) => c.id === id);
  if (corp) return corp.name || corp.id;
  return id;
}

export function incomeLabel(plan: Partial<ProjectionRequest>, incomeId: string | undefined): string {
  if (!incomeId) return 'Income';
  const inc = (plan.incomes ?? []).find((i) => i.id === incomeId);
  return inc?.name || incomeId;
}

export function trustLabel(plan: Partial<ProjectionRequest>, trustId: string | undefined): string {
  if (!trustId) return 'Trust';
  const trust = (plan.trusts ?? []).find((t) => t.id === trustId);
  return trust?.name || trustId;
}

export function policyLabel(plan: Partial<ProjectionRequest>, policyId: string | undefined): string {
  if (!policyId) return 'Policy';
  const pol = (plan.lifeInsurance ?? []).find((p) => p.id === policyId);
  return pol?.name || policyId;
}

export function accountLabel(plan: Partial<ProjectionRequest>, accountId: string | undefined): string {
  if (!accountId) return 'Account';
  const hh = (plan.accounts ?? []).find((a) => a.id === accountId);
  if (hh) {
    const base = hh.name || hh.id;
    const ownerId = 'ownerId' in hh ? hh.ownerId : undefined;
    if (ownerId) {
      const owner = (plan.people ?? []).find((p) => p.id === ownerId);
      if (owner?.name && !base.toLowerCase().includes(owner.name.toLowerCase())) {
        return `${base} (${owner.name})`;
      }
    }
    return base;
  }
  for (const corp of plan.corporations ?? []) {
    const ca = (corp.accounts ?? []).find((a) => a.id === accountId);
    if (ca) {
      const base = ca.name || ca.id;
      const cName = corp.name || corp.id;
      return base.toLowerCase().includes(cName.toLowerCase()) ? base : `${cName} · ${base}`;
    }
  }
  return accountId;
}

export function targetLabel(plan: Partial<ProjectionRequest>, targetId: string | undefined): string {
  if (!targetId) return 'Target';
  const target = (plan.drawdown?.incomeTargets ?? []).find((t) => t.id === targetId);
  if (!target) return targetId;
  const parts: string[] = [];
  if (target.personId) parts.push(personLabel(plan, target.personId));
  if (target.sources?.length) parts.push(target.sources.map((s) => enumLabel(s._type)).join('/'));
  return parts.length > 0 ? parts.join(' · ') : targetId;
}

export function describeVariable(v: DecisionVariable, plan: Partial<ProjectionRequest>): string {
  switch (v._type) {
    case 'RETIREMENT_DATE':
      return `Retirement date — ${personLabel(plan, v.personId)}`;
    case 'CPP_START_AGE':
      return `CPP start age — ${personLabel(plan, v.personId)}`;
    case 'OAS_START_AGE':
      return `OAS start age — ${personLabel(plan, v.personId)}`;
    case 'CPP_SHARING':
      return 'CPP pension sharing';
    case 'PENSION_SPLIT_SHARE':
      return `Pension split share — ${personLabel(plan, v.fromId)}`;
    case 'DRAWDOWN_SPLIT':
      return 'Spouse drawdown split';
    case 'STRATEGY':
      return 'Drawdown strategy preset';
    case 'SOURCE_ORDER':
      return 'Funding source order';
    case 'INCOME_FLOOR':
      return `Income floor — ${targetLabel(plan, v.targetId)}`;
    case 'INCOME_CEILING':
      return `Income ceiling — ${targetLabel(plan, v.targetId)}`;
    case 'RRSP_DEDUCTION_FLOOR':
      return `RRSP deduction floor — ${personLabel(plan, v.personId)}`;
    case 'RRIF_CONVERSION':
      return `RRIF conversion — ${accountLabel(plan, v.accountId)}`;
    case 'LIF_CONVERSION':
      return `LIF conversion — ${accountLabel(plan, v.accountId)}`;
    case 'LIF_UNLOCK':
      return `LIF unlock — ${accountLabel(plan, v.accountId)}`;
    case 'RESP_CONTRIBUTION':
      return `RESP contributions — ${accountLabel(plan, v.accountId)}`;
    case 'RESP_EAP_DRAWDOWN':
      return `RESP EAP drawdown — ${accountLabel(plan, v.accountId)}`;
    case 'INCOME_AMOUNT':
      return `Income amount — ${incomeLabel(plan, v.incomeId)}`;
    case 'INCOME_END':
      return `Income end — ${incomeLabel(plan, v.incomeId)}`;
    case 'SALARY_TARGET':
      return `Salary target — ${incomeLabel(plan, v.incomeId)}`;
    case 'SALARY_DIVIDEND_MIX':
      return `Salary / dividend mix — ${incomeLabel(plan, v.salaryIncomeId)}`;
    case 'GAINS_REALIZED':
      return `Gains realized — ${accountLabel(plan, v.accountId)}`;
    case 'CORPORATION_CLOSING':
      return `Corporation closing — ${corpLabel(plan, v.corporationId)}`;
    case 'ESTATE_FREEZE':
      return `Estate freeze — ${corpLabel(plan, v.corporationId)}`;
    case 'FREEZE_PAYOUT':
      return `Freeze payout — ${corpLabel(plan, v.corporationId)}`;
    case 'SHARES_ROLLOVER_ELECTION': {
      const cls = v.shareClassId ? ` (${v.shareClassId})` : '';
      return `Shares rollover — ${corpLabel(plan, v.corporationId)} · ${personLabel(plan, v.personId)}${cls}`;
    }
    case 'TRUST_ALLOCATION':
      return `Trust allocation — ${trustLabel(plan, v.trustId)}`;
    case 'LIFE_INSURANCE':
      return `Life insurance — ${policyLabel(plan, v.policyId)}`;
    case 'POLICY_AMOUNT':
      return `Policy coverage — ${policyLabel(plan, v.policyId)}`;
    case 'POLICY_OWNER':
      return `Policy owner — ${policyLabel(plan, v.policyId)}`;
    case 'CHILD_GIFT':
      return `Child gift — ${accountLabel(plan, v.accountId)}`;
  }
}

export function listFieldOf(v: DecisionVariable): string | null {
  switch (v._type) {
    case 'RETIREMENT_DATE':
      return 'dates';
    case 'CPP_START_AGE':
    case 'OAS_START_AGE':
      return 'ages';
    case 'CPP_SHARING':
      return 'shared';
    case 'PENSION_SPLIT_SHARE':
      return 'shares';
    case 'DRAWDOWN_SPLIT':
      return 'splits';
    case 'STRATEGY':
      return 'presets';
    case 'SOURCE_ORDER':
      return 'orders';
    case 'INCOME_FLOOR':
    case 'RRSP_DEDUCTION_FLOOR':
      return 'floors';
    case 'INCOME_CEILING':
      return 'ceilings';
    case 'RRIF_CONVERSION':
    case 'LIF_CONVERSION':
      return 'converts';
    case 'LIF_UNLOCK':
      return 'unlocked';
    case 'RESP_CONTRIBUTION':
      return 'modes';
    case 'RESP_EAP_DRAWDOWN':
      return 'policies';
    case 'INCOME_AMOUNT':
    case 'CHILD_GIFT':
      return 'amounts';
    case 'INCOME_END':
      return 'ends';
    case 'SALARY_TARGET':
      return 'targets';
    case 'SALARY_DIVIDEND_MIX':
      return 'salaryShares';
    case 'GAINS_REALIZED':
      return 'realizings';
    case 'CORPORATION_CLOSING':
      return 'closings';
    case 'ESTATE_FREEZE':
      return 'years';
    case 'FREEZE_PAYOUT':
      return 'payouts';
    case 'SHARES_ROLLOVER_ELECTION':
      return 'electedShares';
    case 'TRUST_ALLOCATION':
      return 'allocations';
    case 'LIFE_INSURANCE':
      return 'held';
    case 'POLICY_AMOUNT':
      return 'coverages';
    case 'POLICY_OWNER':
      return 'owners';
  }
}

export function encodeOptionValue(val: unknown): string {
  return typeof val === 'object' && val !== null ? JSON.stringify(val) : String(val);
}

export function formatSingleValue(
  v: DecisionVariable,
  raw: unknown,
  plan: Partial<ProjectionRequest>,
): string {
  if (raw === null || raw === undefined) return 'None';
  switch (v._type) {
    case 'RETIREMENT_DATE':
      return Day.format(String(raw));
    case 'CPP_START_AGE':
    case 'OAS_START_AGE':
      return `Age ${Count.format(Number(raw))}`;
    case 'CPP_SHARING':
      return raw ? 'On' : 'Off';
    case 'PENSION_SPLIT_SHARE':
      return Rate.format(Number(raw));
    case 'DRAWDOWN_SPLIT':
    case 'RESP_CONTRIBUTION':
    case 'RESP_EAP_DRAWDOWN':
      return enumLabel(String(raw));
    case 'STRATEGY': {
      const p = raw as components['schemas']['StrategyChoice.Preset'];
      return enumLabel(p.strategy);
    }
    case 'SOURCE_ORDER': {
      const o = raw as components['schemas']['SourceOrder.Order'];
      if (o.rule) return enumLabel(o.rule);
      const entries = (o.sources ?? []).map((s) => {
        if (s._type === 'ACCOUNT') return accountLabel(plan, s.accountId);
        if (s._type === 'DIVIDENDS') return `${corpLabel(plan, s.corporationId)} ${enumLabel(s.pool)}`;
        return enumLabel(s._type);
      });
      return entries.join(' → ') || 'Order';
    }
    case 'INCOME_FLOOR':
    case 'INCOME_CEILING':
    case 'RRSP_DEDUCTION_FLOOR':
    case 'INCOME_AMOUNT':
    case 'CHILD_GIFT':
      return Money.format(Number(raw));
    case 'RRIF_CONVERSION':
    case 'LIF_CONVERSION':
      return formatPlanDate(raw as components['schemas']['PlanDate'], plan);
    case 'LIF_UNLOCK':
      return raw ? 'Unlock 50%' : 'Keep locked';
    case 'INCOME_END':
      return formatPlanDate(raw as components['schemas']['PlanDate'], plan);
    case 'SALARY_TARGET':
      return formatPlanAmount(raw as components['schemas']['PlanAmount']);
    case 'SALARY_DIVIDEND_MIX':
      return `${Math.round(Number(raw) * 100)}% salary`;
    case 'GAINS_REALIZED': {
      const r = raw as components['schemas']['Realizing'];
      if (r._type === 'NEVER') return 'Never';
      if (r._type === 'EACH' && r.gains) {
        const amount = formatPlanAmount(r.gains.amount);
        const windowParts: string[] = [];
        if (r.gains.starts) windowParts.push(`from ${formatPlanDate(r.gains.starts, plan)}`);
        if (r.gains.ends) windowParts.push(`to ${formatPlanDate(r.gains.ends, plan)}`);
        return windowParts.length > 0 ? `${amount} (${windowParts.join(' ')})` : amount;
      }
      return 'None';
    }
    case 'CORPORATION_CLOSING': {
      const c = raw as components['schemas']['Closing'];
      if (c._type === 'NEVER') return 'Never';
      if (c._type === 'ON') return formatPlanDate(c.closes, plan);
      return 'Close';
    }
    case 'ESTATE_FREEZE':
      return Year.format(Number(raw));
    case 'FREEZE_PAYOUT': {
      const p = raw as components['schemas']['Corporation.FreezePayouts'];
      if (p._type === 'CLASSIC') {
        return p.dividendRate !== undefined ? `Classic (${Rate.format(p.dividendRate)})` : 'Classic';
      }
      if (p._type === 'WASTING') {
        const details: string[] = [];
        if (p.redeemUpTo !== undefined) details.push(`redeem up to ${Money.format(p.redeemUpTo)}`);
        if (p.keepFrozen !== undefined) details.push(`keep ${Money.format(p.keepFrozen)}`);
        return details.length > 0 ? `Wasting (${details.join(', ')})` : 'Wasting';
      }
      return 'Payout';
    }
    case 'SHARES_ROLLOVER_ELECTION':
      return `${Count.format(Number(raw))} sh.`;
    case 'TRUST_ALLOCATION': {
      const a = raw as components['schemas']['TrustAllocation'];
      if (a._type === 'EQUAL') return 'Equal';
      if (a._type === 'KEEP') return 'Keep in trust';
      if (a._type === 'SHARES') {
        const parts = (a.shares ?? []).map(
          (s) => `${beneficiaryLabel(plan, s.beneficiaryId)} ${Rate.format(s.share)}`,
        );
        return parts.length > 0 ? parts.join(', ') : 'Shares';
      }
      return 'Allocation';
    }
    case 'LIFE_INSURANCE':
      return raw ? 'Keep' : 'Drop';
    case 'POLICY_AMOUNT': {
      const c = raw as components['schemas']['PolicyAmount.Coverage'];
      return c.deathBenefit !== undefined ? Money.format(c.deathBenefit) : 'Coverage';
    }
    case 'POLICY_OWNER': {
      const id = String(raw);
      if ((plan.corporations ?? []).some((c) => c.id === id)) return corpLabel(plan, id);
      return personLabel(plan, id);
    }
  }
}

export function formatChoice(
  v: DecisionVariable,
  plan: Partial<ProjectionRequest>,
  offers?: readonly Offer[],
): string {
  const field = listFieldOf(v);
  const rawList = field ? ((v as unknown as Record<string, unknown>)[field] as unknown[] | undefined) : undefined;
  const first = rawList?.[0];
  const label = describeVariable(v, plan);
  const key = leverKey(v);
  const offer = offers?.find((o) => o.values && leverKey(o.values) === key);
  const ownList =
    offer?.own && field
      ? ((offer.own as unknown as Record<string, unknown>)[field] as unknown[] | undefined)
      : undefined;
  const ownVal = ownList?.length === 1 ? ownList[0] : undefined;
  const ownLabel = ownVal !== undefined ? formatSingleValue(v, ownVal, plan) : undefined;

  if (first === undefined) {
    return ownLabel ? `${label}: ${ownLabel} (keep current)` : `${label}: Keep current`;
  }
  const valueLabel = formatSingleValue(v, first, plan);
  if (ownLabel && ownLabel !== valueLabel) {
    return `${label}: ${ownLabel} → ${valueLabel}`;
  }
  return `${label}: ${valueLabel}`;
}

export function ownValueLabel(offer: Offer, plan: Partial<ProjectionRequest>): string | null {
  const own = offer.own;
  if (!own) return null;
  const field = listFieldOf(own);
  if (!field) return null;
  const ownList = (((own as unknown as Record<string, unknown>)[field] as unknown[] | undefined) ?? []);
  if (ownList.length !== 1) return null;
  return formatSingleValue(own, ownList[0], plan);
}

export interface LeverChip {
  key: string;
  label: string;
  isOwn: boolean;
  selected: boolean;
  raw: unknown;
}

export function buildOfferChips(
  offer: Offer,
  selectedKeys: ReadonlySet<string> | undefined,
  plan: Partial<ProjectionRequest>,
): LeverChip[] {
  const v = offer.values;
  if (!v) return [];
  const field = listFieldOf(v);
  if (!field) return [];
  const offered = (((v as unknown as Record<string, unknown>)[field] as unknown[] | undefined) ?? []);
  const ownList = offer.own
    ? (((offer.own as unknown as Record<string, unknown>)[field] as unknown[] | undefined) ?? [])
    : [];
  const ownVal = ownList.length === 1 ? ownList[0] : undefined;
  const ownKey = ownVal !== undefined ? encodeOptionValue(ownVal) : null;

  const chips: LeverChip[] = offered.map((raw) => {
    const key = encodeOptionValue(raw);
    return {
      key,
      label: formatSingleValue(v, raw, plan),
      isOwn: ownKey !== null && key === ownKey,
      selected: selectedKeys ? selectedKeys.has(key) : true,
      raw,
    };
  });

  if (ownVal !== undefined && ownKey !== null && !chips.some((c) => c.key === ownKey)) {
    const insertAt =
      offer.ownAt !== undefined && offer.ownAt >= 0 && offer.ownAt <= chips.length
        ? offer.ownAt
        : 0;
    chips.splice(insertAt, 0, {
      key: ownKey,
      label: formatSingleValue(v, ownVal, plan),
      isOwn: true,
      selected: true,
      raw: ownVal,
    });
  }
  return chips;
}

export function buildSelectedVariable(
  offer: Offer,
  selectedKeys: ReadonlySet<string> | undefined,
): DecisionVariable | null {
  const v = offer.values;
  if (!v) return null;
  const field = listFieldOf(v);
  if (!field) return v;
  const offered = (((v as unknown as Record<string, unknown>)[field] as unknown[] | undefined) ?? []);
  const kept = selectedKeys
    ? offered.filter((raw) => selectedKeys.has(encodeOptionValue(raw)))
    : offered;
  if (kept.length === 0) return null;
  return { ...v, [field]: kept } as DecisionVariable;
}
