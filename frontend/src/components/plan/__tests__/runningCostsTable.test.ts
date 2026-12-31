import { describe, expect, it } from 'vitest';
import { mount } from '@vue/test-utils';
import RunningCostsTable from '@/components/plan/RunningCostsTable.vue';
import type { components } from '@/api/schema';

type RunningCost = components['schemas']['RunningCost'];

const SAMPLE_COSTS: RunningCost[] = [
  {
    name: 'Accounting',
    category: 'GENERAL',
    amount: { _type: 'FIXED', value: 3600 },
  },
  {
    name: 'Cloud hosting',
    category: 'GENERAL',
    frequency: 'MONTHLY',
    amount: { _type: 'FIXED', value: 250 },
    starts: { _type: 'DATE', date: '2026-01-01' },
    ends: { _type: 'DATE', date: '2028-12-31' },
  },
  {
    name: 'Incorporation legal',
    category: 'GENERAL',
    frequency: 'SINGLE',
    amount: { _type: 'FIXED', value: 2500 },
    starts: { _type: 'DATE', date: '2026-06-15' },
  },
];

describe('RunningCostsTable', () => {
  it('renders a DataTable with Name, Category, Amount, Frequency, and Timing columns', () => {
    const wrapper = mount(RunningCostsTable, {
      props: { modelValue: SAMPLE_COSTS },
    });

    const headers = wrapper
      .findAll('thead th')
      .map((th) => th.text().replace(/unfold_more|arrow_upward|arrow_downward/g, '').trim());
    expect(headers).toEqual(['Name', 'Category', 'Amount', 'Frequency', 'Timing']);

    const rows = wrapper.findAll('tbody tr');
    expect(rows).toHaveLength(3);
    expect(rows[0]!.text()).toContain('Accounting');
    expect(rows[0]!.text()).toContain('Annual (accrued)');
    expect(rows[1]!.text()).toContain('Cloud hosting');
    expect(rows[1]!.text()).toContain('Monthly');
    expect(rows[2]!.text()).toContain('Incorporation legal');
    expect(rows[2]!.text()).toContain('One-time');
  });

  it('opens the inspector when a row is clicked and clears/hides Ends when switching to SINGLE', async () => {
    const wrapper = mount(RunningCostsTable, {
      props: { modelValue: SAMPLE_COSTS, showDeductibleFrom: true },
    });

    expect(wrapper.find('.cost-inspector').exists()).toBe(false);

    // Click "Cloud hosting" (index 1, MONTHLY with starts + ends)
    await wrapper.findAll('tbody tr')[1]!.trigger('click');
    expect(wrapper.findAll('tbody tr')[1]!.classes()).toContain('selected');
    expect(wrapper.find('.cost-inspector').exists()).toBe(true);
    expect(wrapper.find('.cost-inspector').text()).toContain('Amount per payment');
    expect(wrapper.find('.cost-inspector').text()).toContain('Ends');
    expect(wrapper.find('.cost-inspector').text()).toContain('Deductible from');

    // Switch frequency to SINGLE
    const selects = wrapper.findAll('.cost-inspector select');
    const freqSelect = selects[1]!;
    await freqSelect.setValue('SINGLE');

    const emitted = wrapper.emitted('update:modelValue');
    expect(emitted).toBeTruthy();
    const updatedList = emitted![0]![0] as RunningCost[];
    expect(updatedList[1]!.frequency).toBe('SINGLE');
    expect(updatedList[1]!.ends).toBeUndefined();

    // Update props to reflect emitted state and verify Ends is hidden and Payment date is shown
    await wrapper.setProps({ modelValue: updatedList });
    expect(wrapper.find('.cost-inspector').text()).toContain('Payment amount');
    expect(wrapper.find('.cost-inspector').text()).toContain('Payment date');
    expect(wrapper.find('.cost-inspector').text()).not.toContain('Ends');
  });

  it('adds, duplicates, and removes costs', async () => {
    const wrapper = mount(RunningCostsTable, {
      props: { modelValue: [SAMPLE_COSTS[0]!] },
    });

    // Add cost auto-selects the new row
    await wrapper.find('.add-menu-btn').trigger('click');
    const afterAdd = wrapper.emitted('update:modelValue')![0]![0] as RunningCost[];
    expect(afterAdd).toHaveLength(2);
    await wrapper.setProps({ modelValue: afterAdd });
    expect(wrapper.find('.cost-inspector').exists()).toBe(true);
    expect(wrapper.find('.cost-inspector h2').text()).toBe('Expense 2');

    // Duplicate
    await wrapper.find('.cost-inspector button[aria-label="Duplicate"]').trigger('click');
    const afterDup = wrapper.emitted('update:modelValue')![1]![0] as RunningCost[];
    expect(afterDup).toHaveLength(3);
    expect(afterDup[2]!.name).toBe('Expense 2 (copy)');
    await wrapper.setProps({ modelValue: afterDup });

    // Remove
    await wrapper.find('.cost-inspector button[aria-label="Delete"]').trigger('click');
    const afterDel = wrapper.emitted('update:modelValue')![2]![0] as RunningCost[];
    expect(afterDel).toHaveLength(2);
  });

  it('hides Deductible from when showDeductibleFrom is false', async () => {
    const wrapper = mount(RunningCostsTable, {
      props: { modelValue: [SAMPLE_COSTS[0]!], showDeductibleFrom: false },
    });

    await wrapper.findAll('tbody tr')[0]!.trigger('click');
    expect(wrapper.find('.cost-inspector').exists()).toBe(true);
    expect(wrapper.find('.cost-inspector').text()).not.toContain('Deductible from');
  });
});
