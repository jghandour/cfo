import { beforeEach, describe, expect, it, vi } from 'vitest';
import { flushPromises, mount } from '@vue/test-utils';
import OptimizeView from '../plan/OptimizeView.vue';
import { currentPlan, stressPresets } from '@/stores/planStore';

describe('OptimizeView grouped levers, value chips, and sweeps', () => {
  beforeEach(() => {
    stressPresets.value = [];
    currentPlan.value = {
      startDate: '2026-01-01',
      people: [
        { _type: 'TAXPAYER', id: 'p1', name: 'Alex', birthDate: '1976-04-12', lifeExpectancy: 92, retirementDate: '2041-04-12' },
        { _type: 'DEPENDANT', id: 'd1', name: 'Maya', type: 'CHILD', birthDate: '2014-05-01' },
      ],
      accounts: [
        { _type: 'NON_REGISTERED', id: 'nr-alex', name: 'Personal Non-Reg', ownerId: 'p1', holdings: { _type: 'SUMMARY', balance: 200_000 } },
        { _type: 'TFSA', id: 'tfsa-maya', name: 'Child TFSA', ownerId: 'd1', holdings: { _type: 'SUMMARY', balance: 10_000 } },
      ],
      corporations: [
        {
          id: 'holdco',
          name: 'HoldCo',
          accounts: [
            { _type: 'NON_REGISTERED', id: 'nr-holdco', name: 'Investment Account', holdings: { _type: 'SUMMARY', balance: 500_000 } },
          ],
        },
      ],
    };
  });

  it('groups levers into collapsible categories, enables only CPP/OAS by default, and renders distinct labels for Gains realized and Child gift', async () => {
    const fetchMock = vi.fn(async (url: string) => {
      if (url.includes('/stress/presets')) {
        return new Response(
          JSON.stringify({
            presets: [{ preset: 'CRASH_AT_RETIREMENT', stressCase: { _type: 'PRESET', preset: 'CRASH_AT_RETIREMENT' } }],
          }),
          { status: 200 },
        );
      }
      if (url.includes('/optimizations/options')) {
        return new Response(
          JSON.stringify({
            variables: [
              {
                values: { _type: 'CPP_START_AGE', personId: 'p1', ages: [60, 65, 70] },
                own: { _type: 'CPP_START_AGE', personId: 'p1', ages: [65] },
                ownAt: 1,
              },
              {
                values: {
                  _type: 'GAINS_REALIZED',
                  accountId: 'nr-alex',
                  realizings: [
                    { _type: 'NEVER' },
                    { _type: 'EACH', gains: { amount: { _type: 'FIXED', value: 25_000 } } },
                  ],
                },
                own: { _type: 'GAINS_REALIZED', accountId: 'nr-alex', realizings: [] },
              },
              {
                values: {
                  _type: 'GAINS_REALIZED',
                  accountId: 'nr-holdco',
                  realizings: [
                    { _type: 'NEVER' },
                    { _type: 'EACH', gains: { amount: { _type: 'FIXED', value: 50_000 } } },
                  ],
                },
                own: { _type: 'GAINS_REALIZED', accountId: 'nr-holdco', realizings: [] },
              },
              {
                values: { _type: 'CHILD_GIFT', accountId: 'tfsa-maya', amounts: [0, 5_000, 10_000] },
                own: { _type: 'CHILD_GIFT', accountId: 'tfsa-maya', amounts: [0] },
                ownAt: 0,
              },
            ],
            sweeps: [
              { _type: 'ASSUMPTION', assumption: 'ANNUAL_RETURN_RATE', rates: [0.04, 0.06, 0.08] },
            ],
          }),
          { status: 200 },
        );
      }
      if (url.includes('/optimizations/size')) {
        return new Response(JSON.stringify({ everyCombination: true, combinations: 3, mostRuns: 3 }), { status: 200 });
      }
      if (url.includes('/optimizations/sweeps')) {
        return new Response(
          JSON.stringify({
            sweep: { _type: 'ASSUMPTION', assumption: 'ANNUAL_RETURN_RATE', rates: [0.04, 0.06, 0.08] },
            points: [
              { rate: 0.04, best: { feasible: true, amount: 1_200_000, change: 40_000, choices: [{ _type: 'CPP_START_AGE', personId: 'p1', ages: [] }] } },
              { rate: 0.06, best: { feasible: true, amount: 2_100_000, change: 65_000, choices: [{ _type: 'CPP_START_AGE', personId: 'p1', ages: [70] }] } },
            ],
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal('fetch', fetchMock);

    const wrapper = mount(OptimizeView);
    await flushPromises();

    // Overall: 1 of 4 active (only CPP_START_AGE enabled by default)
    expect(wrapper.text()).toContain('1 of 4 active');
    // Retirement & Pensions starts expanded with pinned plan chip (Age 65 plan)
    expect(wrapper.text()).toContain('CPP start age — Alex');
    expect(wrapper.text()).toContain('Age 65');
    expect(wrapper.find('.val-chip.own .own-tag').text()).toBe('plan');

    // Expand Corporations & Estate and Dependants & Gifts to verify distinct human labels
    const toggles = wrapper.findAll('.category-toggle');
    for (const btn of toggles) {
      if (btn.attributes('aria-expanded') === 'false') {
        await btn.trigger('click');
      }
    }
    expect(wrapper.text()).toContain('Gains realized — Personal Non-Reg (Alex)');
    expect(wrapper.text()).toContain('Gains realized — HoldCo · Investment Account');
    expect(wrapper.text()).toContain('Child gift — Child TFSA (Maya)');

    // Select a sweep and run it
    const sweepSelect = wrapper.findAll('select.text-input').find((s) => s.text().includes('Investment return'));
    expect(sweepSelect).toBeDefined();
    await sweepSelect!.setValue('ANNUAL_RETURN_RATE');
    await flushPromises();

    const runBtn = wrapper.find('.run-bar .btn-primary');
    expect(runBtn.text()).toContain('Run sweep');
    await runBtn.trigger('click');
    await flushPromises();

    expect(wrapper.text()).toContain('Sweep results · Investment return');
    expect(wrapper.text()).toContain('$1,200,000');
    expect(wrapper.text()).toContain('$2,100,000');
    expect(wrapper.text()).toContain('CPP start age — Alex: Age 65 (keep current)');
    expect(wrapper.text()).toContain('CPP start age — Alex: Age 65 → Age 70');

    // Starting points field is removed from the UI
    expect(wrapper.text()).not.toContain('Starting points');
  });

  it('selects all goals by default, allows toggling, and renders the Goal comparison table', async () => {
    let lastOptimizeBody: Record<string, unknown> | null = null;
    const fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
      if (url.includes('/stress/presets')) {
        return new Response(JSON.stringify({ presets: [] }), { status: 200 });
      }
      if (url.includes('/optimizations/options')) {
        return new Response(
          JSON.stringify({
            variables: [
              {
                values: { _type: 'CPP_START_AGE', personId: 'p1', ages: [60, 65, 70] },
                own: { _type: 'CPP_START_AGE', personId: 'p1', ages: [65] },
                ownAt: 1,
              },
            ],
            sweeps: [],
          }),
          { status: 200 },
        );
      }
      if (url.includes('/optimizations/size')) {
        return new Response(JSON.stringify({ everyCombination: true, combinations: 3, mostRuns: 3 }), { status: 200 });
      }
      if (url.endsWith('/api/v1/optimizations')) {
        lastOptimizeBody = JSON.parse(String(init?.body ?? '{}'));
        return new Response(
          JSON.stringify({
            runs: 3,
            plan: { feasible: true, amount: 1_000_000, change: 0, choices: [{ _type: 'CPP_START_AGE', personId: 'p1', ages: [] }] },
            best: { feasible: true, amount: 1_100_000, change: 100_000, choices: [{ _type: 'CPP_START_AGE', personId: 'p1', ages: [70] }] },
            goalComparison: {
              goals: ['MOST_TO_HEIRS', 'LEAST_TAX'],
              byGoal: [],
              candidates: [
                {
                  choices: [{ _type: 'CPP_START_AGE', personId: 'p1', ages: [70] }],
                  bestFor: ['MOST_TO_HEIRS'],
                  asGiven: false,
                  paretoOptimal: true,
                  feasible: true,
                  scores: [
                    { goal: 'MOST_TO_HEIRS', amount: 1_100_000, score: 1_100_000, change: 100_000, best: true },
                    { goal: 'LEAST_TAX', amount: 300_000, score: -300_000, change: 10_000, best: false },
                  ],
                },
                {
                  choices: [{ _type: 'CPP_START_AGE', personId: 'p1', ages: [] }],
                  bestFor: ['LEAST_TAX'],
                  asGiven: true,
                  paretoOptimal: true,
                  feasible: true,
                  scores: [
                    { goal: 'MOST_TO_HEIRS', amount: 1_000_000, score: 1_000_000, change: 0, best: false },
                    { goal: 'LEAST_TAX', amount: 290_000, score: -290_000, change: 0, best: true },
                  ],
                },
              ],
            },
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal('fetch', fetchMock);

    const wrapper = mount(OptimizeView);
    await flushPromises();

    // All 6 goals selected by default
    expect(wrapper.text()).toContain('6 of 6 selected');

    // Run optimization and verify goals array is sent without starts
    const runBtn = wrapper.find('.run-bar .btn-primary');
    await runBtn.trigger('click');
    await flushPromises();

    expect(lastOptimizeBody).not.toBeNull();
    expect(lastOptimizeBody!.goals).toEqual([
      'MOST_TO_HEIRS',
      'MOST_TO_ESTATE',
      'HIGHEST_SPENDING',
      'EARLIEST_RETIREMENT',
      'LEAST_TAX',
      'LATEST_SHORTFALL',
    ]);
    expect(lastOptimizeBody!.starts).toBeUndefined();

    // Goal comparison table rendered
    expect(wrapper.text()).toContain('Goal comparison');
    expect(wrapper.text()).toContain('Best: Most to heirs');
    expect(wrapper.text()).toContain('Best: Least tax');
    expect(wrapper.text()).toContain('$1,100,000');
    expect(wrapper.text()).toContain('$290,000');
  });

  it('clears previous results immediately while a new optimization is running', async () => {
    let callCount = 0;
    let resolveSecond!: (res: Response) => void;
    const fetchMock = vi.fn((url: string) => {
      if (url.includes('/stress/presets')) {
        return Promise.resolve(new Response(JSON.stringify({ presets: [] }), { status: 200 }));
      }
      if (url.includes('/optimizations/options')) {
        return Promise.resolve(
          new Response(
            JSON.stringify({
              variables: [
                {
                  values: { _type: 'CPP_START_AGE', personId: 'p1', ages: [60, 65, 70] },
                  own: { _type: 'CPP_START_AGE', personId: 'p1', ages: [65] },
                  ownAt: 1,
                },
              ],
              sweeps: [],
            }),
            { status: 200 },
          ),
        );
      }
      if (url.includes('/optimizations/size')) {
        return Promise.resolve(new Response(JSON.stringify({ everyCombination: true, combinations: 3, mostRuns: 3 }), { status: 200 }));
      }
      if (url.endsWith('/api/v1/optimizations')) {
        callCount += 1;
        if (callCount === 1) {
          return Promise.resolve(
            new Response(
              JSON.stringify({
                runs: 3,
                plan: { feasible: true, amount: 1_000_000, change: 0, choices: [] },
                best: { feasible: true, amount: 1_150_000, change: 150_000, choices: [] },
              }),
              { status: 200 },
            ),
          );
        }
        return new Promise<Response>((resolve) => {
          resolveSecond = resolve;
        });
      }
      return Promise.resolve(new Response(JSON.stringify({}), { status: 200 }));
    });
    vi.stubGlobal('fetch', fetchMock);

    const wrapper = mount(OptimizeView);
    await flushPromises();

    // First run populates results
    await wrapper.find('.run-bar .btn-primary').trigger('click');
    await flushPromises();
    expect(wrapper.text()).toContain('Best plan found');
    expect(wrapper.text()).toContain('$1,150,000');

    // Second run clears previous results immediately while in-flight
    await wrapper.find('.run-bar .btn-primary').trigger('click');
    expect(wrapper.text()).not.toContain('Best plan found');
    expect(wrapper.text()).not.toContain('$1,150,000');

    // Finish second run and verify new results appear
    resolveSecond(
      new Response(
        JSON.stringify({
          runs: 3,
          plan: { feasible: true, amount: 1_000_000, change: 0, choices: [] },
          best: { feasible: true, amount: 1_250_000, change: 250_000, choices: [] },
        }),
        { status: 200 },
      ),
    );
    await flushPromises();
    expect(wrapper.text()).toContain('$1,250,000');
  });

  it('lets per-lever None clear candidate chips without closing the lever so a single value can be picked', async () => {
    const fetchMock = vi.fn(async (url: string) => {
      if (url.includes('/stress/presets')) {
        return new Response(JSON.stringify({ presets: [] }), { status: 200 });
      }
      if (url.includes('/optimizations/options')) {
        return new Response(
          JSON.stringify({
            variables: [
              {
                values: { _type: 'CPP_START_AGE', personId: 'p1', ages: [60, 62, 65, 68, 70] },
                own: { _type: 'CPP_START_AGE', personId: 'p1', ages: [65] },
                ownAt: 2,
              },
            ],
            sweeps: [],
          }),
          { status: 200 },
        );
      }
      if (url.includes('/optimizations/size')) {
        return new Response(JSON.stringify({ everyCombination: true, combinations: 5, mostRuns: 5 }), { status: 200 });
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal('fetch', fetchMock);

    const wrapper = mount(OptimizeView);
    await flushPromises();

    // Per-lever None clears all candidate chips while keeping the lever open
    const noneBtn = wrapper.findAll('.lever-chip-actions .mini-link').find((b) => b.text() === 'None');
    expect(noneBtn).toBeDefined();
    await noneBtn!.trigger('click');
    expect(wrapper.find('.lever-chips').exists()).toBe(true);
    expect(wrapper.text()).toContain('Pick at least one value to include in search');

    // Picking a single chip re-enables searching that one value
    const age70 = wrapper.findAll('.lever-chips .val-chip').find((b) => b.text() === 'Age 70');
    expect(age70).toBeDefined();
    await age70!.trigger('click');
    expect(wrapper.text()).not.toContain('Pick at least one value to include in search');
    expect(age70!.classes()).toContain('selected');

    // Unchecking the lever shows its baseline "Plan: Age 65" hint, and Expand all / Collapse inactive work
    await wrapper.find('.lever-check input[type="checkbox"]').trigger('change');
    expect(wrapper.text()).toContain('Plan: Age 65');
    const collapseBtn = wrapper.findAll('.btn-ghost').find((b) => b.text() === 'Collapse inactive');
    expect(collapseBtn).toBeDefined();
    await collapseBtn!.trigger('click');
    expect(wrapper.find('.lever-row').exists()).toBe(false);
    const expandBtn = wrapper.findAll('.btn-ghost').find((b) => b.text() === 'Expand all');
    await expandBtn!.trigger('click');
    expect(wrapper.find('.lever-row').exists()).toBe(true);
  });

  it('initializes person.cpp when applying a CPP_START_AGE choice to a taxpayer without cpp', async () => {
    const fetchMock = vi.fn(async (url: string) => {
      if (url.includes('/stress/presets')) {
        return new Response(JSON.stringify({ presets: [] }), { status: 200 });
      }
      if (url.includes('/optimizations/options')) {
        return new Response(
          JSON.stringify({
            variables: [
              {
                values: { _type: 'CPP_START_AGE', personId: 'p1', ages: [60, 65, 70] },
                own: { _type: 'CPP_START_AGE', personId: 'p1', ages: [65] },
                ownAt: 1,
              },
            ],
            sweeps: [],
          }),
          { status: 200 },
        );
      }
      if (url.includes('/optimizations/size')) {
        return new Response(JSON.stringify({ everyCombination: true, combinations: 3, mostRuns: 3 }), { status: 200 });
      }
      if (url.endsWith('/api/v1/optimizations')) {
        return new Response(
          JSON.stringify({
            runs: 3,
            plan: { feasible: true, amount: 1_000_000, change: 0, choices: [{ _type: 'CPP_START_AGE', personId: 'p1', ages: [] }] },
            best: { feasible: true, amount: 1_120_000, change: 120_000, choices: [{ _type: 'CPP_START_AGE', personId: 'p1', ages: [70] }] },
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal('fetch', fetchMock);

    const before = (currentPlan.value.people ?? []).find((p) => p._type === 'TAXPAYER' && p.id === 'p1');
    expect(before && before._type === 'TAXPAYER' ? before.cpp : undefined).toBeUndefined();

    const wrapper = mount(OptimizeView);
    await flushPromises();

    await wrapper.find('.run-bar .btn-primary').trigger('click');
    await flushPromises();

    const applyBtn = wrapper.findAll('button').find((b) => b.text().includes('Apply to plan'));
    expect(applyBtn).toBeDefined();
    await applyBtn!.trigger('click');
    await flushPromises();

    const after = (currentPlan.value.people ?? []).find((p) => p._type === 'TAXPAYER' && p.id === 'p1');
    expect(after?._type).toBe('TAXPAYER');
    if (after?._type === 'TAXPAYER') {
      expect(after.cpp).toEqual({
        _type: 'ESTIMATE',
        annualAt65: 0,
        starts: { _type: 'AGE', personId: 'p1', age: 70 },
      });
    }
    expect(wrapper.text()).toContain('Applied 1 changes from Best plan');
    expect(wrapper.text()).not.toContain('edit manually');
  });
});
