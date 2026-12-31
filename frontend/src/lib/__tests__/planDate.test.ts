import { describe, expect, it } from 'vitest';
import {
  buildPlanDateOptions,
  formatPlanDate,
  optionKeyOf,
  unwrapYearAfter,
  wrapYearAfter,
  type PlanDate,
  type ProjectionRequest,
} from '../planDate';

const samplePlan: Partial<ProjectionRequest> = {
  startDate: '2026-01-01',
  people: [
    { _type: 'TAXPAYER', id: 'p1', name: 'Alex', birthDate: '1976-04-12', retirementDate: '2041-04-12', lifeExpectancy: 95 },
    { _type: 'TAXPAYER', id: 'p2', name: 'Sam', birthDate: '1978-06-01', retirementDate: '2043-06-01', lifeExpectancy: 95 },
    { _type: 'DEPENDANT', id: 'd1', name: 'Jordan', type: 'CHILD', birthDate: '2014-05-01' },
  ],
  accounts: [{ _type: 'RRSP', id: 'rrsp1', name: 'Alex RRSP', ownerId: 'p1' }],
  corporations: [
    { id: 'opco', name: 'OpCo' },
    { id: 'holdco', name: 'HoldCo' },
  ],
  properties: [{ id: 'cottage', name: 'Muskoka Cottage', value: 600_000 }],
};

describe('planDate helpers', () => {
  it('builds all 11 event types from a full household plan', () => {
    const options = buildPlanDateOptions(samplePlan);
    const types = new Set(options.map((o) => o.type));
    expect(types).toEqual(
      new Set([
        'DATE',
        'AGE',
        'YOUNGEST_DEPENDANT_AGE',
        'RETIREMENT',
        'PENSION_START',
        'DEATH',
        'FIRST_DEATH',
        'LAST_DEATH',
        'CONVERSION',
        'CLOSING',
        'SALE',
      ]),
    );
  });

  it('respects context filters and excludes self corporation closing', () => {
    const cppOpts = buildPlanDateOptions(samplePlan, {
      allowedTypes: ['DATE', 'AGE', 'RETIREMENT'],
    });
    expect(new Set(cppOpts.map((o) => o.type))).toEqual(new Set(['DATE', 'AGE', 'RETIREMENT']));

    const corpOpts = buildPlanDateOptions(samplePlan, { excludeCorporationId: 'opco' });
    const closingKeys = corpOpts.filter((o) => o.type === 'CLOSING').map((o) => o.key);
    expect(closingKeys).toEqual(['CLOSING:holdco']);
  });

  it('wraps and unwraps YEAR_AFTER cleanly while ignoring DATE', () => {
    const retire: PlanDate = { _type: 'RETIREMENT', personId: 'p1' };
    const wrapped = wrapYearAfter(retire, true);
    expect(wrapped).toEqual({ _type: 'YEAR_AFTER', event: retire });
    expect(unwrapYearAfter(wrapped)).toEqual({ inner: retire, yearAfter: true });
    expect(optionKeyOf(wrapped)).toBe('RETIREMENT:p1');
    expect(formatPlanDate(wrapped, samplePlan)).toBe('Jan after Alex retires');

    const fixed: PlanDate = { _type: 'DATE', date: '2040-01-01' };
    expect(wrapYearAfter(fixed, true)).toEqual(fixed);
    expect(formatPlanDate(fixed, samplePlan)).toBe('2040-01-01');
  });
});
