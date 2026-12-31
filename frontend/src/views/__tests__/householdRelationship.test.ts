import { beforeEach, describe, expect, it, vi } from 'vitest';
import { flushPromises, mount } from '@vue/test-utils';
import { nextTick } from 'vue';
import HouseholdView from '../plan/HouseholdView.vue';
import { currentPlan } from '@/stores/planStore';

describe('HouseholdView relationship & taxpayer count', () => {
  beforeEach(() => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => new Response(JSON.stringify({ people: ['ON'], defaultProvince: 'ON' }), { status: 200 })),
    );
  });

  it('shows Single (disabled) when only one taxpayer is in the plan', () => {
    currentPlan.value = {
      startDate: '2026-01-01',
      people: [
        { _type: 'TAXPAYER', id: 'p1', name: 'Alex', birthDate: '1978-01-01', lifeExpectancy: 92, retirementDate: '2043-01-01' },
      ],
    };
    const wrapper = mount(HouseholdView);
    const select = wrapper.find('select.text-input');
    expect((select.element as HTMLSelectElement).disabled).toBe(true);
    expect((select.element as HTMLSelectElement).value).toBe('SINGLE');
    expect(wrapper.text()).not.toContain('Union start date');
  });

  it('defaults two taxpayers without an explicit UNION to Married and supports Separated/Divorced and removal', async () => {
    currentPlan.value = {
      startDate: '2026-01-01',
      people: [
        { _type: 'TAXPAYER', id: 'p1', name: 'Alex', birthDate: '1978-01-01', lifeExpectancy: 92, retirementDate: '2043-01-01' },
        { _type: 'TAXPAYER', id: 'p2', name: 'Sam', birthDate: '1980-05-05', lifeExpectancy: 92, retirementDate: '2045-05-05' },
      ],
    };
    const wrapper = mount(HouseholdView);
    const select = wrapper.find('select.text-input');
    expect((select.element as HTMLSelectElement).disabled).toBe(false);
    expect((select.element as HTMLSelectElement).value).toBe('MARRIED');
    expect(select.findAll('option').map((o) => o.text())).toEqual([
      'Married',
      'Common-law',
      'Separated',
      'Divorced',
    ]);

    await select.setValue('SEPARATED');
    await nextTick();
    expect(wrapper.text()).toContain('Separation date');
    expect(wrapper.text()).toContain('Separated spouse');

    await select.setValue('DIVORCED');
    await nextTick();
    expect(wrapper.text()).toContain('Divorce date');
    expect(wrapper.text()).toContain('Former spouse');
    expect(currentPlan.value.relationships?.[0]?._type).toBe('UNION');

    const removeButtons = wrapper.findAll('button.btn-danger-link');
    expect(removeButtons.length).toBe(2);
    await removeButtons[1].trigger('click');
    await nextTick();

    expect(currentPlan.value.people?.length).toBe(1);
    expect(currentPlan.value.relationships).toBeUndefined();
    expect((wrapper.find('select.text-input').element as HTMLSelectElement).value).toBe('SINGLE');
  });

  it('preserves subsequent residences when updating the primary province', async () => {
    currentPlan.value = {
      startDate: '2026-01-01',
      people: [
        {
          _type: 'TAXPAYER',
          id: 'p1',
          name: 'Alex',
          birthDate: '1978-01-01',
          lifeExpectancy: 92,
          retirementDate: '2043-01-01',
          residences: [
            { from: '2026-01-01', province: 'ON' },
            { from: '2035-01-01', province: 'ON' },
          ],
        },
      ],
    };
    const wrapper = mount(HouseholdView);
    await flushPromises();
    const selects = wrapper.findAll('select.text-input');
    const provinceSelect = selects[1];
    await provinceSelect.setValue('ON');
    await nextTick();

    const p1 = currentPlan.value.people?.[0];
    expect(p1?._type).toBe('TAXPAYER');
    if (p1?._type === 'TAXPAYER') {
      expect(p1.residences).toEqual([
        { from: '2026-01-01', province: 'ON' },
        { from: '2035-01-01', province: 'ON' },
      ]);
    }

    await provinceSelect.setValue('');
    await nextTick();
    const p1AfterClear = currentPlan.value.people?.[0];
    if (p1AfterClear?._type === 'TAXPAYER') {
      expect(p1AfterClear.residences).toEqual([{ from: '2035-01-01', province: 'ON' }]);
    }
  });
});
