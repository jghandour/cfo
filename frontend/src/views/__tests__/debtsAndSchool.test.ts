import { beforeEach, describe, expect, it, vi } from 'vitest';
import { mount } from '@vue/test-utils';
import { nextTick } from 'vue';
import DebtsView from '../plan/DebtsView.vue';
import HouseholdView from '../plan/HouseholdView.vue';
import { currentPlan } from '@/stores/planStore';
import type { components } from '@/api/schema';

type Dependant = components['schemas']['Dependant'];

describe('DebtsView PLOC & HouseholdView dependant school', () => {
  beforeEach(() => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => new Response(JSON.stringify({ people: [], defaultProvince: 'ON' }), { status: 200 })),
    );
    currentPlan.value = {
      startDate: '2026-01-01',
      people: [
        { _type: 'TAXPAYER', id: 'p1', name: 'Alex', birthDate: '1976-04-12', lifeExpectancy: 95, retirementDate: '2041-04-12' },
        { _type: 'TAXPAYER', id: 'p2', name: 'Sam', birthDate: '1978-08-20', lifeExpectancy: 95, retirementDate: '2043-08-20' },
        { _type: 'DEPENDANT', id: 'c1', name: 'Jordan', type: 'CHILD', birthDate: '2012-06-15' },
      ],
      accounts: [
        {
          _type: 'CHEQUING',
          id: 'chq1',
          name: 'Chequing',
          ownerId: 'p1',
          balance: 5000,
        },
        {
          _type: 'NON_REGISTERED',
          id: 'nr1',
          name: 'Joint Non-Reg',
          ownerId: 'p1',
          holdings: { _type: 'LISTED', investments: [] },
        },
        {
          _type: 'TFSA',
          id: 'tfsa1',
          name: 'Alex TFSA',
          ownerId: 'p1',
          holdings: { _type: 'SUMMARY', balance: 50000 },
        },
        {
          _type: 'RRSP',
          id: 'rrsp1',
          name: 'Alex RRSP',
          ownerId: 'p1',
          holdings: { _type: 'SUMMARY', balance: 100000 },
        },
      ],
      properties: [],
      debts: [],
    };
  });

  it('adds a Portfolio LOC with PLOC-specific defaults and renders pledged account and LTV controls', async () => {
    const wrapper = mount(DebtsView);
    const trigger = wrapper.find('[aria-haspopup="menu"]');
    await trigger.trigger('click');
    const plocItem = wrapper
      .findAll('[role="menuitem"]')
      .find((b) => b.text().includes('Portfolio LOC (PLOC)'));
    expect(plocItem).toBeDefined();
    await plocItem!.trigger('click');
    await nextTick();

    expect(currentPlan.value.debts).toHaveLength(1);
    const debt = currentPlan.value.debts![0];
    expect(debt.type).toBe('PORTFOLIO_LINE_OF_CREDIT');
    expect(debt.primeSpreadRate).toBe(0.005);
    expect(debt.maxLtvRate).toBe(0.5);
    expect(debt.maintenanceLtvRate).toBe(0.6);

    expect(wrapper.text()).toContain('Portfolio line of credit (PLOC)');
    expect(wrapper.text()).toContain('Pledged account');
    expect(wrapper.text()).toContain('Margin-call LTV');
    expect(wrapper.text()).toContain('Prime +0.5%');

    const pledgedSelect = wrapper
      .findAll('label.field')
      .find((f) => f.text().includes('Pledged account'))!
      .find('select');
    const pledgedOptionValues = pledgedSelect.findAll('option').map((o) => o.attributes('value'));
    expect(pledgedOptionValues).toEqual(['', 'nr1', 'tfsa1']);
  });

  it('adds and displays post-secondary school periods for a dependant', async () => {
    const wrapper = mount(HouseholdView);
    const depRow = wrapper.findAll('tbody tr').find((tr) => tr.text().includes('Jordan'));
    expect(depRow).toBeDefined();
    await depRow!.trigger('click');
    await nextTick();

    expect(wrapper.text()).toContain('Post-secondary school periods');
    const addPeriodBtn = wrapper
      .findAll('button')
      .find((b) => b.text().includes('Add period'));
    expect(addPeriodBtn).toBeDefined();
    await addPeriodBtn!.trigger('click');
    await nextTick();

    const dep = (currentPlan.value.people ?? []).find((p): p is Dependant => p.id === 'c1');
    expect(dep?.school).toHaveLength(1);
    expect(dep?.school?.[0]).toMatchObject({
      from: '2030-09',
      to: '2034-04',
      attendance: 'FULL_TIME',
    });
    expect(wrapper.text()).toContain('Full-time 2030–2034');
  });

  it('uses AddMenuButton in the empty state and supports duplicating debts', async () => {
    const wrapper = mount(DebtsView);
    expect(wrapper.find('.empty-state [aria-haspopup="menu"]').exists()).toBe(true);

    const headerTrigger = wrapper.find('[aria-haspopup="menu"]');
    await headerTrigger.trigger('click');
    const mortgageItem = wrapper
      .findAll('[role="menuitem"]')
      .find((b) => b.text().includes('Mortgage'));
    await mortgageItem!.trigger('click');
    await nextTick();
    expect(currentPlan.value.debts).toHaveLength(1);

    const duplicateBtn = wrapper.find('[aria-label="Duplicate"]');
    expect(duplicateBtn.exists()).toBe(true);
    await duplicateBtn.trigger('click');
    await nextTick();

    expect(currentPlan.value.debts).toHaveLength(2);
    expect(currentPlan.value.debts![1].name).toContain('(copy)');
  });
});
