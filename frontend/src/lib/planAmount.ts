import { enumLabel, Money } from './format';
import type { components } from '@/api/schema';

export type PlanAmount = components['schemas']['PlanAmount'];

export const FREQUENCY_LABELS: Record<string, string> = {
  SINGLE: 'One-time',
  HOURLY: 'Hourly',
  DAILY: 'Daily',
  WEEKLY: 'Weekly',
  BIWEEKLY: 'Bi-weekly',
  QUADRI_WEEKLY: 'Every 4 weeks',
  TWENTY_TWO_A_YEAR: '22× / year',
  SEMI_MONTHLY: 'Semi-monthly',
  SEMI_MONTHLY_FOR_TEN_MONTHS: 'Semi-monthly (10 mo)',
  MONTHLY: 'Monthly',
  MONTHLY_FOR_TEN_MONTHS: 'Monthly (10 mo)',
  QUARTERLY: 'Quarterly',
  SEMI_ANNUALLY: 'Semi-annually',
  YEARLY: 'Annually',
};

export const COMMON_FREQUENCIES = [
  'MONTHLY',
  'BIWEEKLY',
  'SEMI_MONTHLY',
  'WEEKLY',
  'QUARTERLY',
  'SEMI_ANNUALLY',
  'YEARLY',
  'SINGLE',
] as const;

const RULE_LABELS: Record<string, string> = {
  YMPE: 'Target: YMPE',
  YAMPE: 'Target: YAMPE',
  MOST_RRSP_ROOM: 'Target: Most RRSP room',
  TFSA_DOLLAR_LIMIT: 'TFSA dollar limit',
  TFSA_ROOM: 'Available TFSA room',
  RRSP_ROOM: 'Available RRSP room',
  RRSP_NEW_ROOM: 'New RRSP room',
  FHSA_ANNUAL_LIMIT: 'FHSA annual limit',
  FHSA_ROOM: 'Available FHSA room',
  CESG_MAXIMUM: 'CESG maximum',
  BALANCE: 'Full balance',
  RRIF_MINIMUM: 'RRIF minimum',
  LIF_MINIMUM: 'LIF minimum',
  LIF_MAXIMUM: 'LIF maximum',
  UNREALIZED_GAINS: 'Unrealized gains',
};

export function formatPlanAmount(amount: PlanAmount | null | undefined): string {
  if (!amount) return '—';
  if (amount._type === 'FIXED') {
    return Money.format(amount.value);
  }
  return enumLabel(amount._type, RULE_LABELS);
}

export function fixedAmount(value: number): PlanAmount {
  return { _type: 'FIXED', value };
}

export function frequencyLabel(freq: string | null | undefined): string {
  if (!freq) return 'Annually';
  return enumLabel(freq, FREQUENCY_LABELS);
}
