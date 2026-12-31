import { describe, expect, it } from 'vitest';
import { mount } from '@vue/test-utils';
import { nextTick } from 'vue';
import AddMenuButton, { type AddMenuItem } from '../AddMenuButton.vue';

const ITEMS: AddMenuItem[] = [
  { id: 'CHEQUING', label: 'Chequing', group: 'Cash' },
  { id: 'TFSA', label: 'TFSA', group: 'Registered', description: 'Tax-free savings' },
];

describe('AddMenuButton', () => {
  it('opens a grouped dropdown, emits selected item, and closes on selection or Escape', async () => {
    const wrapper = mount(AddMenuButton, {
      props: { label: 'Add account', items: ITEMS },
    });

    expect(wrapper.find('.add-menu-dropdown').exists()).toBe(false);

    await wrapper.find('button.add-menu-btn').trigger('click');
    await nextTick();
    expect(wrapper.find('.add-menu-dropdown').exists()).toBe(true);
    expect(wrapper.text()).toContain('Cash');
    expect(wrapper.text()).toContain('Registered');

    const menuItems = wrapper.findAll('button[role="menuitem"]');
    expect(menuItems).toHaveLength(2);
    await menuItems[1]!.trigger('click');
    await nextTick();

    expect(wrapper.emitted('select')).toEqual([['TFSA']]);
    expect(wrapper.find('.add-menu-dropdown').exists()).toBe(false);

    await wrapper.find('button.add-menu-btn').trigger('click');
    await nextTick();
    expect(wrapper.find('.add-menu-dropdown').exists()).toBe(true);

    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    await nextTick();
    expect(wrapper.find('.add-menu-dropdown').exists()).toBe(false);

    wrapper.unmount();
  });

  it('emits directly without opening a menu when only one item is present', async () => {
    const wrapper = mount(AddMenuButton, {
      props: { label: 'Add dependant', items: [{ id: 'dependant', label: 'Dependant' }] },
    });

    await wrapper.find('button.add-menu-btn').trigger('click');
    expect(wrapper.emitted('select')).toEqual([['dependant']]);
    expect(wrapper.find('.add-menu-dropdown').exists()).toBe(false);
    wrapper.unmount();
  });

  it('supports secondary small variant and disables when all items are disabled or empty', async () => {
    const wrapper = mount(AddMenuButton, {
      props: {
        label: 'Add source',
        variant: 'secondary',
        size: 'sm',
        items: [{ id: 'ACCOUNT', label: 'Account', disabled: true }],
      },
    });

    const btn = wrapper.find('button.add-menu-btn');
    expect(btn.classes()).toContain('variant-secondary');
    expect(btn.classes()).toContain('size-sm');
    expect((btn.element as HTMLButtonElement).disabled).toBe(true);
    await btn.trigger('click');
    expect(wrapper.emitted('select')).toBeUndefined();
    wrapper.unmount();
  });
});
