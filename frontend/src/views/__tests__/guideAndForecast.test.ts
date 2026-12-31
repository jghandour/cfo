import { afterEach, describe, expect, it, vi } from 'vitest';
import { flushPromises, mount } from '@vue/test-utils';
import ForecastButton from '@/components/shell/ForecastButton.vue';
import GuideView from '@/views/GuideView.vue';
import {
  activeGuideSection,
  activePlanView,
  appMode,
  initNavigationHistory,
  openGuide,
  returnFromGuide,
  selectPlanView,
} from '@/stores/navigation';
import { loadPlan } from '@/stores/planStore';

describe('ForecastButton navigation and GuideView resilience', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('navigates to Results when Forecast succeeds', async () => {
    appMode.value = 'plan';
    activePlanView.value = 'household';
    loadPlan({ name: 'Test Plan', startDate: '2026-01-01' });

    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        new Response(JSON.stringify({ summary: { lastYear: 2050 }, years: [] }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        }),
      ),
    );

    const wrapper = mount(ForecastButton);
    await wrapper.find('button#calculate').trigger('click');
    await flushPromises();

    expect(activePlanView.value).toBe('results');
    wrapper.unmount();
  });

  it('navigates to the first error view when Forecast returns validation errors', async () => {
    appMode.value = 'plan';
    activePlanView.value = 'results';
    loadPlan({ name: 'Test Plan', startDate: '2026-01-01' });

    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        new Response(
          JSON.stringify({
            title: 'Invalid request',
            errors: [{ field: 'incomes[0].amount', message: 'must be positive' }],
          }),
          { status: 400, headers: { 'Content-Type': 'application/json' } },
        ),
      ),
    );

    const wrapper = mount(ForecastButton);
    await wrapper.find('button#calculate').trigger('click');
    await flushPromises();

    expect(activePlanView.value).toBe('income');
    wrapper.unmount();
  });

  it('loads a guide section cleanly even when sections omit operations', async () => {
    activeGuideSection.value = 'budget';

    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL) => {
        const url = typeof input === 'string' ? input : input.toString();
        if (url === '/api/v1/guide?audience=page') {
          return new Response(
            JSON.stringify({
              areas: [
                {
                  area: 'planning',
                  title: 'Planning',
                  sections: [
                    { name: 'household', title: 'Household' },
                    { name: 'budget', title: 'Budget' },
                  ],
                },
              ],
            }),
            { status: 200, headers: { 'Content-Type': 'application/json' } },
          );
        }
        return new Response('<h1>Budget</h1><p>Guide text.</p>', {
          status: 200,
          headers: { 'Content-Type': 'text/html' },
        });
      }),
    );

    const wrapper = mount(GuideView);
    await flushPromises();

    expect(wrapper.text()).toContain('Budget');
    expect(wrapper.text()).not.toContain('Cannot read properties');
    wrapper.unmount();
  });

  it('intercepts /guide#... links for in-app section navigation and reads URL hash on mount', async () => {
    activeGuideSection.value = null;
    window.history.replaceState(null, '', '#budget');

    const requestedUrls: string[] = [];
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL) => {
        const url = typeof input === 'string' ? input : input.toString();
        requestedUrls.push(url);
        if (url === '/api/v1/guide?audience=page') {
          return new Response(
            JSON.stringify({
              areas: [
                {
                  area: 'planning',
                  title: 'Planning',
                  sections: [
                    { name: 'household', title: 'Household' },
                    { name: 'budget', title: 'Budget' },
                  ],
                },
                {
                  area: 'corporate',
                  title: 'Corporate',
                  sections: [{ name: 'corporate', title: 'Corporate tax' }],
                },
              ],
            }),
            { status: 200, headers: { 'Content-Type': 'application/json' } },
          );
        }
        if (url.includes('/planning/budget')) {
          return new Response(
            '<h1>Budget</h1><p>See <a href="/guide#corporate">Corporate tax</a>.</p>',
            { status: 200, headers: { 'Content-Type': 'text/html' } },
          );
        }
        if (url.includes('/corporate/corporate')) {
          return new Response('<h1>Corporate tax</h1><p>T2 details.</p>', {
            status: 200,
            headers: { 'Content-Type': 'text/html' },
          });
        }
        return new Response('<h1>Household</h1>', {
          status: 200,
          headers: { 'Content-Type': 'text/html' },
        });
      }),
    );

    const wrapper = mount(GuideView);
    await flushPromises();

    expect(wrapper.text()).toContain('Budget');
    expect(activeGuideSection.value).toBe('budget');

    const link = wrapper.find('.guide-prose a[href="/guide#corporate"]');
    expect(link.exists()).toBe(true);
    await link.trigger('click');
    await flushPromises();

    expect(wrapper.text()).toContain('Corporate tax');
    expect(wrapper.text()).toContain('T2 details.');
    expect(activeGuideSection.value).toBe('corporate');
    expect(requestedUrls.some((u) => u.includes('/corporate/corporate'))).toBe(true);

    window.history.replaceState(null, '', '/');
    wrapper.unmount();
  });

  it('restores the previous plan view on browser Back (popstate) and returnFromGuide', () => {
    initNavigationHistory();
    selectPlanView('spending');
    expect(appMode.value).toBe('plan');
    expect(activePlanView.value).toBe('spending');

    openGuide('budget');
    expect(appMode.value).toBe('guide');
    expect(activeGuideSection.value).toBe('budget');

    // Simulate browser Back firing popstate with the previous state entry
    const pop = Object.assign(new Event('popstate'), {
      state: { cfoNav: true, mode: 'plan', planView: 'spending', calculator: 'personal-tax', guideSection: null },
    });
    window.dispatchEvent(pop);
    expect(appMode.value).toBe('plan');
    expect(activePlanView.value).toBe('spending');

    // In-app Back from Guide returns to the previous view too
    openGuide('people');
    expect(appMode.value).toBe('guide');
    returnFromGuide();
    expect(appMode.value).toBe('plan');
    expect(activePlanView.value).toBe('spending');
  });
});
