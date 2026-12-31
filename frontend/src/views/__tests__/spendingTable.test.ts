import { beforeEach, describe, expect, it, vi } from 'vitest';
import { mount } from '@vue/test-utils';
import { nextTick } from 'vue';
import SpendingView from '../plan/SpendingView.vue';
import { currentPlan } from '@/stores/planStore';

describe('SpendingView DataTables & Business share column', () => {
  beforeEach(() => {
    vi.stubGlobal(
      'fetch',
      vi.fn(
        async () =>
          new Response(
            JSON.stringify({
              expenses: { lines: [], annualTotal: 0, oneTimeTotal: 0 },
              transfers: { lines: [], annualTotal: 0, oneTimeTotal: 0 },
            }),
            { status: 200 },
          ),
      ),
    );
    currentPlan.value = {
      startDate: '2026-01-01',
      people: [
        {
          _type: 'TAXPAYER',
          id: 'p1',
          name: 'Alex',
          birthDate: '1980-01-01',
          lifeExpectancy: 90,
          retirementDate: '2045-01-01',
        },
      ],
      corporations: [{ id: 'opco', name: 'OpCo Inc.' }],
      businesses: [
        {
          id: 'biz1',
          name: 'Consulting',
          ownerId: 'p1',
          businessIncome: { amount: { _type: 'FIXED', value: 50_000 } },
        },
      ],
      accounts: [
        { _type: 'SAVINGS', id: 'cash', name: 'Cash', ownerId: 'p1', balance: 10_000 },
        { _type: 'TFSA', id: 'tfsa', name: 'TFSA', ownerId: 'p1', holdings: { _type: 'SUMMARY', balance: 20_000 } },
      ],
      budget: {
        ageBasisPersonId: 'p1',
        groupShares: [{ group: 'Housing', paidBy: { corporationId: 'opco', share: 0.25 } }],
        expenses: [
          {
            id: 'phone',
            name: 'Phone',
            group: 'Utilities',
            amount: { _type: 'FIXED', value: 120 },
            frequency: 'MONTHLY',
            paidBy: { corporationId: 'opco', share: 0.5 },
          },
          {
            id: 'hydro',
            name: 'Hydro',
            group: 'Housing',
            amount: { _type: 'FIXED', value: 200 },
            frequency: 'MONTHLY',
          },
          {
            id: 'internet',
            name: 'Internet',
            group: 'Utilities',
            amount: { _type: 'FIXED', value: 100 },
            frequency: 'MONTHLY',
            businessPart: { businessId: 'biz1', share: 0.2 },
          },
          {
            id: 'groceries',
            name: 'Groceries',
            group: 'Living',
            amount: { _type: 'FIXED', value: 800 },
            frequency: 'MONTHLY',
          },
        ],
        transfers: [
          {
            id: 't1',
            name: 'TFSA top-up',
            group: 'Savings',
            fromAccountId: 'cash',
            toAccountId: 'tfsa',
            amount: { _type: 'TFSA_DOLLAR_LIMIT' },
            frequency: 'YEARLY',
          },
        ],
      },
    };
  });

  it('renders Expenses in a DataTable with Business share column for direct corp, group share, and T2125', async () => {
    const wrapper = mount(SpendingView);
    expect(wrapper.find('.data-table-header').exists()).toBe(true);
    expect(wrapper.text()).toContain('Business share');
    expect(wrapper.text()).toContain('OpCo Inc. · 50%');
    expect(wrapper.text()).toContain('OpCo Inc. · 25% (group)');
    expect(wrapper.text()).toContain('Consulting · 20%');
    expect(wrapper.find('.share-pill.inherited').text()).toBe('OpCo Inc. · 25% (group)');

    // Clicking a row selects it and opens the inspector drawer.
    await wrapper.find('tbody tr').trigger('click');
    await nextTick();
    expect(wrapper.text()).toContain('Phone · Expense');
  });

  it('renders Transfers in a DataTable with integrated header controls and row selection', async () => {
    const wrapper = mount(SpendingView);
    const transfersTab = wrapper.findAll('[role="tab"]').find((b) => b.text().startsWith('Transfers'));
    await transfersTab!.trigger('click');
    await nextTick();

    expect(wrapper.find('.data-table-header').exists()).toBe(true);
    expect(wrapper.text()).toContain('TFSA top-up');
    expect(wrapper.text()).toContain('Cash → TFSA');
    await wrapper.find('tbody tr').trigger('click');
    await nextTick();
    expect(wrapper.text()).toContain('TFSA top-up · Transfer');
  });
});
