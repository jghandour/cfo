import { beforeEach, describe, expect, it, vi } from 'vitest';
import { mount } from '@vue/test-utils';
import { nextTick } from 'vue';
import SpendingView from '../plan/SpendingView.vue';
import { currentPlan } from '@/stores/planStore';

describe('SpendingView BALANCE expense', () => {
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
      accounts: [
        {
          _type: 'LIRA',
          id: 'lira',
          name: 'Locked-in LIRA',
          ownerId: 'p1',
          holdings: { _type: 'SUMMARY', balance: 20000 },
        },
        {
          _type: 'SAVINGS',
          id: 'reno-savings',
          name: 'Renovation Savings',
          ownerId: 'p1',
          balance: 15000,
        },
      ],
      budget: {
        ageBasisPersonId: 'p1',
        expenses: [
          {
            id: 'reno',
            name: 'Renovation',
            amount: { _type: 'FIXED', value: 5000 },
            frequency: 'SINGLE',
            starts: { _type: 'DATE', date: '2026-06-01' },
            fromAccountId: 'lira',
            credit: 'DONATION',
            inKind: true,
            carryingChargeFor: 'reno-savings',
            paidBy: { corporationId: 'opco' },
            businessPart: { businessId: 'biz' },
          },
        ],
        transfers: [],
      },
    };
  });

  it('switches an expense to BALANCE, picks an unlocked account, clears incompatible fields, and toggles back to FIXED', async () => {
    const wrapper = mount(SpendingView);
    await wrapper.find('tbody tr').trigger('click');
    await nextTick();

    const amountRuleSelect = wrapper
      .findAll('label.field')
      .find((l) => l.find('.field-label').text().trim() === 'Amount rule')!
      .find('select');
    await amountRuleSelect.setValue('BALANCE');
    await nextTick();

    const exp = currentPlan.value.budget!.expenses![0];
    expect(exp.amount).toEqual({ _type: 'BALANCE' });
    expect(exp.fromAccountId).toBe('reno-savings');
    expect(exp.inKind).toBeUndefined();
    expect(exp.schoolCost).toBeUndefined();
    expect(exp.carryingChargeFor).toBeUndefined();
    expect(exp.paidBy).toBeUndefined();
    expect(exp.businessPart).toBeUndefined();

    // Paid from account lists unlocked accounts only, and Age schedule / Advanced are hidden.
    const fromSelect = wrapper
      .findAll('label.field')
      .find((l) => l.find('.field-label').text().trim() === 'Paid from account')!
      .find('select');
    const optionValues = fromSelect.findAll('option').map((o) => o.attributes('value'));
    expect(optionValues).not.toContain('lira');
    expect(optionValues).toContain('reno-savings');
    expect(wrapper.text()).not.toContain('Age schedule');
    expect(wrapper.text()).not.toContain('Donate securities in-kind');

    // Switching back to FIXED restores a fixed amount.
    await amountRuleSelect.setValue('FIXED');
    await nextTick();
    expect(currentPlan.value.budget!.expenses![0].amount).toEqual({ _type: 'FIXED', value: 0 });
  });
});
