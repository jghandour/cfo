import { describe, expect, it } from 'vitest';
import { fixedAmount, formatPlanAmount, frequencyLabel } from '../planAmount';

describe('planAmount helpers', () => {
  it('formats fixed and rule PlanAmounts', () => {
    expect(formatPlanAmount(fixedAmount(85_000))).toBe('$85,000');
    expect(formatPlanAmount({ _type: 'MOST_RRSP_ROOM' })).toBe('Target: Most RRSP room');
    expect(formatPlanAmount({ _type: 'TFSA_DOLLAR_LIMIT' })).toBe('TFSA dollar limit');
    expect(formatPlanAmount(null)).toBe('—');
  });

  it('formats frequency labels cleanly', () => {
    expect(frequencyLabel('BIWEEKLY')).toBe('Bi-weekly');
    expect(frequencyLabel('SINGLE')).toBe('One-time');
    expect(frequencyLabel(undefined)).toBe('Annually');
  });
});
