import { afterEach, describe, expect, it, vi } from 'vitest';
import { defineComponent, ref } from 'vue';
import { flushPromises, mount } from '@vue/test-utils';
import { Year } from '@/lib/format';
import { formatSingleValue, type DecisionVariable, type ProjectionRequest } from '@/lib/optimizeLevers';
import { useCalculator } from '@/lib/useCalculator';
import { apiNames, salesTaxName } from '@/stores/sources';
import StrategyView from '@/views/plan/StrategyView.vue';
import { currentPlan } from '@/stores/planStore';

describe('Year formatter', () => {
  it('formats calendar years without thousands separators', () => {
    expect(Year.format(2026)).toBe('2026');
    expect(Year.format(2070)).toBe('2070');
    expect(Year.format(null)).toBe('—');
    expect(Year.format(undefined)).toBe('—');
  });
});

describe('salesTaxName', () => {
  it('reads from apiNames.salesTaxes and falls back to code', () => {
    apiNames.salesTaxes = { ON: 'HST', AB: 'GST' };
    expect(salesTaxName('ON')).toBe('HST');
    expect(salesTaxName('AB')).toBe('GST');
    expect(salesTaxName('BC')).toBe('BC');
    expect(salesTaxName('')).toBe('');
    expect(salesTaxName(undefined)).toBe('');
  });
});

describe('optimizeLevers.formatSingleValue schemas', () => {
  const plan: Partial<ProjectionRequest> = {
    people: [
      { _type: 'TAXPAYER', id: 'p1', name: 'Alex', birthDate: '1980-01-01', retirementDate: '2045-01-01', lifeExpectancy: 90 },
      { _type: 'DEPENDANT', id: 'd1', name: 'Maya', type: 'CHILD', birthDate: '2015-01-01' },
    ],
    corporations: [{ id: 'c1', name: 'HoldCo' }],
  };

  it('formats GAINS_REALIZED from Realizing schema', () => {
    const v: DecisionVariable = { _type: 'GAINS_REALIZED', accountId: 'a1', realizings: [] };
    expect(formatSingleValue(v, { _type: 'NEVER' }, plan)).toBe('Never');
    expect(
      formatSingleValue(
        v,
        { _type: 'EACH', gains: { amount: { _type: 'FIXED', value: 25_000 } } },
        plan,
      ),
    ).toContain('$25,000');
  });

  it('formats CORPORATION_CLOSING from Closing schema', () => {
    const v: DecisionVariable = { _type: 'CORPORATION_CLOSING', corporationId: 'c1', closings: [] };
    expect(formatSingleValue(v, { _type: 'NEVER' }, plan)).toBe('Never');
    expect(
      formatSingleValue(v, { _type: 'ON', closes: { _type: 'RETIREMENT', personId: 'p1' } }, plan),
    ).toBe('Alex retires');
  });

  it('formats FREEZE_PAYOUT from Corporation.FreezePayouts schema', () => {
    const v: DecisionVariable = { _type: 'FREEZE_PAYOUT', corporationId: 'c1', payouts: [] };
    expect(formatSingleValue(v, { _type: 'CLASSIC', dividendRate: 0.05 }, plan)).toBe('Classic (5%)');
    expect(
      formatSingleValue(v, { _type: 'WASTING', redeemUpTo: 100_000, keepFrozen: 50_000 }, plan),
    ).toContain('$100,000');
  });

  it('formats TRUST_ALLOCATION from TrustAllocation schema', () => {
    const v: DecisionVariable = { _type: 'TRUST_ALLOCATION', trustId: 't1', allocations: [] };
    expect(formatSingleValue(v, { _type: 'EQUAL' }, plan)).toBe('Equal');
    expect(formatSingleValue(v, { _type: 'KEEP' }, plan)).toBe('Keep in trust');
    expect(
      formatSingleValue(
        v,
        { _type: 'SHARES', shares: [{ beneficiaryId: 'p1', share: 0.6 }, { beneficiaryId: 'd1', share: 0.4 }] },
        plan,
      ),
    ).toBe('Alex 60%, Maya 40%');
  });

  it('formats ESTATE_FREEZE year without grouping comma', () => {
    const v: DecisionVariable = {
      _type: 'ESTATE_FREEZE',
      corporationId: 'c1',
      shareholders: [],
      years: [2030],
    };
    expect(formatSingleValue(v, 2030, plan)).toBe('2030');
  });
});

describe('useCalculator busy guard against stale aborts', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('keeps busy=true while a newer request is in flight after aborting an older one', async () => {
    const resolvers: Array<() => void> = [];
    const fetchMock = vi.fn((url: string, init?: RequestInit) => {
      if (url.endsWith('/years')) {
        return Promise.resolve(new Response(JSON.stringify({ years: [] }), { status: 200 }));
      }
      return new Promise<Response>((resolve, reject) => {
        init?.signal?.addEventListener('abort', () => {
          reject(new DOMException('Aborted', 'AbortError'));
        });
        resolvers.push(() =>
          resolve(new Response(JSON.stringify({ ok: true }), { status: 200 })),
        );
      });
    });
    vi.stubGlobal('fetch', fetchMock);

    let calcApi!: ReturnType<typeof useCalculator<Record<string, never>, { ok: boolean }>>;
    const Comp = defineComponent({
      setup() {
        calcApi = useCalculator('/api/v1/test-calc', () => ({}), [ref(0)]);
        return () => null;
      },
    });
    mount(Comp);
    await flushPromises();

    // First in-flight request started by onMounted
    expect(calcApi.busy.value).toBe(true);

    // Start second request which aborts the first
    const second = calcApi.calculate();
    await Promise.resolve();
    await Promise.resolve();

    // Stale abort must NOT clear busy while second request is still pending
    expect(calcApi.busy.value).toBe(true);

    // Resolve the second request
    resolvers.at(-1)!();
    await second;
    expect(calcApi.busy.value).toBe(false);
    expect(calcApi.result.value).toEqual({ ok: true });
  });
});

describe('StrategyView unconditional CPP start', () => {
  it('renders CPP start for a taxpayer with no person.cpp and initializes EstimateCppPension on change', async () => {
    currentPlan.value = {
      startDate: '2026-01-01',
      people: [
        {
          _type: 'TAXPAYER',
          id: 'p1',
          name: 'Alex',
          birthDate: '1980-01-01',
          retirementDate: '2045-01-01',
          lifeExpectancy: 90,
        },
      ],
    };
    const wrapper = mount(StrategyView);
    const cppSelect = wrapper.find('[aria-label="CPP start"]');
    expect(cppSelect.exists()).toBe(true);
    await cppSelect.setValue('AGE:p1');
    const person = currentPlan.value.people?.[0];
    expect(person?._type).toBe('TAXPAYER');
    if (person && person._type === 'TAXPAYER') {
      expect(person.cpp).toEqual({
        _type: 'ESTIMATE',
        annualAt65: 0,
        starts: { _type: 'AGE', personId: 'p1', age: 65 },
      });
    }
  });
});
