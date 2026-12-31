import { afterEach, describe, expect, it, vi } from 'vitest';
import { flushPromises, mount } from '@vue/test-utils';
import ProblemAlert from '../ProblemAlert.vue';
import FormLineBadge from '../FormLineBadge.vue';
import PersonalTaxCalcView from '@/views/calculators/PersonalTaxCalcView.vue';
import { appMode } from '@/stores/navigation';
import { showFormLines } from '@/stores/theme';

describe('ProblemAlert, FormLineBadge, and PersonalTaxCalcView defaults', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('separates field path and message clearly in ProblemAlert', () => {
    appMode.value = 'calculators';
    const wrapper = mount(ProblemAlert, {
      props: {
        problem: {
          title: 'Invalid request',
          errors: [{ field: 'people[0].age', message: 'must not be null without a birthDate' }],
        },
      },
    });
    expect(wrapper.text()).toContain('people[0].age: must not be null without a birthDate');
    wrapper.unmount();
  });

  it('exposes full citation on FormLineBadge title and respects showFormLines toggle', async () => {
    showFormLines.value = true;
    const longCitation = 'ITA s. 146.6(1) "maximum participation period"';
    const wrapper = mount(FormLineBadge, {
      props: { label: longCitation },
    });
    const badge = wrapper.find('.form-line-badge');
    expect(badge.exists()).toBe(true);
    expect(badge.attributes('title')).toBe(longCitation);
    expect(badge.attributes('aria-label')).toBe(longCitation);

    showFormLines.value = false;
    await flushPromises();
    expect(wrapper.find('.form-line-badge').exists()).toBe(false);

    showFormLines.value = true;
    await flushPromises();
    expect(wrapper.find('.form-line-badge').exists()).toBe(true);
    wrapper.unmount();
  });

  it('sends a valid default age on PersonalTaxCalcView initial calculation', async () => {
    const postedBodies: unknown[] = [];
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
        const url = typeof input === 'string' ? input : input.toString();
        if (url.endsWith('/api/v1/personal/tax/years')) {
          return new Response(
            JSON.stringify({
              years: [{ year: 2026, estimated: false, provinces: [{ province: 'ON', estimated: false }] }],
              defaultProvince: 'ON',
            }),
            { status: 200, headers: { 'Content-Type': 'application/json' } },
          );
        }
        if (url.endsWith('/api/v1/personal/tax') && init?.method === 'POST') {
          postedBodies.push(JSON.parse(String(init.body)));
          return new Response(JSON.stringify({ people: [] }), {
            status: 200,
            headers: { 'Content-Type': 'application/json' },
          });
        }
        return new Response(JSON.stringify({}), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }),
    );

    const wrapper = mount(PersonalTaxCalcView);
    await flushPromises();

    expect(postedBodies.length).toBeGreaterThan(0);
    const req = postedBodies[0] as { people?: Array<{ age?: number; birthDate?: string }> };
    expect(req.people?.[0]?.age).toBe(40);
    wrapper.unmount();
  });
});
