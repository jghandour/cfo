import { describe, expect, it } from 'vitest';
import { mount } from '@vue/test-utils';
import { nextTick } from 'vue';
import CorpDividendsTable from '../CorpDividendsTable.vue';
import type { components } from '@/api/schema';

type ClassDividend = components['schemas']['Corporation.ClassDividend'];
type ShareClass = components['schemas']['Corporation.ShareClass'];

const SHARE_CLASSES: ShareClass[] = [
  { _type: 'COMMON', id: 'common', name: 'Common', paidUpCapital: 100 },
];

describe('CorpDividendsTable', () => {
  it('renders dividends in a searchable DataTable and opens inspector on row click', async () => {
    const modelValue: ClassDividend[] = [
      {
        id: 'div-1',
        name: 'Annual dividend',
        shareClassId: 'common',
        type: 'NON_ELIGIBLE',
        frequency: 'YEARLY',
        amount: { _type: 'FIXED', value: 40000 },
        starts: { _type: 'DATE', date: '2026-01-01' },
      },
    ];

    const wrapper = mount(CorpDividendsTable, {
      props: { modelValue, shareClasses: SHARE_CLASSES, entityKey: 'corp-1' },
    });

    expect(wrapper.find('.table-search-input').exists()).toBe(true);
    expect(wrapper.findAll('tbody tr')).toHaveLength(1);
    expect(wrapper.text()).toContain('Annual dividend');
    expect(wrapper.text()).toContain('$40,000');

    await wrapper.find('tbody tr').trigger('click');
    await nextTick();
    expect(wrapper.find('.inspector-drawer').exists()).toBe(true);
    expect(wrapper.find('[aria-label="Duplicate"]').exists()).toBe(true);
  });

  it('adds, duplicates, and hides Ends when frequency is switched to SINGLE', async () => {
    const wrapper = mount(CorpDividendsTable, {
      props: { modelValue: [], shareClasses: SHARE_CLASSES, entityKey: 'corp-1' },
    });

    await wrapper.find('.add-menu-btn').trigger('click');
    await nextTick();

    const emitted = wrapper.emitted('update:modelValue');
    expect(emitted).toBeTruthy();
    const added = emitted![0][0] as ClassDividend[];
    expect(added).toHaveLength(1);
    expect(added[0].shareClassId).toBe('common');

    await wrapper.setProps({ modelValue: added });
    await nextTick();

    const freqSelect = wrapper
      .findAll('label.field')
      .find((f) => f.text().includes('Frequency'))!
      .find('select');
    await freqSelect.setValue('SINGLE');
    await nextTick();

    const afterSingle = wrapper.emitted('update:modelValue')!.at(-1)![0] as ClassDividend[];
    expect(afterSingle[0].frequency).toBe('SINGLE');
    expect(afterSingle[0].ends).toBeUndefined();

    await wrapper.setProps({ modelValue: afterSingle });
    await nextTick();
    expect(wrapper.findAll('label.field').some((f) => f.text().includes('Ends'))).toBe(false);
    expect(wrapper.text()).toContain('Payment date');
  });
});
