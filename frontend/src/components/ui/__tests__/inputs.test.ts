import { describe, expect, it } from 'vitest';
import { mount } from '@vue/test-utils';
import MoneyInput from '../MoneyInput.vue';
import RateInput from '../RateInput.vue';
import FactorInput from '../FactorInput.vue';
import ForecastButton from '@/components/shell/ForecastButton.vue';
import { appMode } from '@/stores/navigation';
import { currentPlan, lastForecastedSnapshot, projectionResult } from '@/stores/planStore';

describe('shared UI input components', () => {
  it('MoneyInput formats on blur and parses numeric input', async () => {
    const wrapper = mount(MoneyInput, { props: { modelValue: 480_000 } });
    const input = wrapper.find('input');
    expect((input.element as HTMLInputElement).value).toBe('$480,000');

    await input.trigger('focus');
    await input.setValue('525000');
    expect(wrapper.emitted('update:modelValue')?.[0]).toEqual([525_000]);
  });

  it('RateInput edits in percentage points, emits fractions, and steps cleanly with arrows', async () => {
    const wrapper = mount(RateInput, { props: { modelValue: 0.025 } });
    const input = wrapper.find('input');
    expect((input.element as HTMLInputElement).value).toBe('2.5');

    await input.trigger('keydown', { key: 'ArrowUp' });
    expect(wrapper.emitted('update:modelValue')?.[0]).toEqual([0.026]);

    await input.trigger('keydown', { key: 'ArrowUp', shiftKey: true });
    expect(wrapper.emitted('update:modelValue')?.[1]).toEqual([0.035]);
  });

  it('FactorInput steps by 0.05 (or 0.1 with Shift) without float drift', async () => {
    const wrapper = mount(FactorInput, { props: { modelValue: 0.7 } });
    const input = wrapper.find('input');
    await input.trigger('keydown', { key: 'ArrowUp' });
    expect(wrapper.emitted('update:modelValue')?.[0]).toEqual([0.75]);

    await input.trigger('keydown', { key: 'ArrowDown', shiftKey: true });
    expect(wrapper.emitted('update:modelValue')?.[1]).toEqual([0.6]);
  });

  it('ForecastButton reflects Clean, Dirty, and Hidden (Calculators mode) states', async () => {
    appMode.value = 'plan';
    projectionResult.value = {};
    lastForecastedSnapshot.value = JSON.stringify(currentPlan.value);

    const wrapper = mount(ForecastButton);
    expect(wrapper.find('button').classes()).toContain('clean');

    lastForecastedSnapshot.value = '{}';
    await wrapper.vm.$nextTick();
    expect(wrapper.find('button').classes()).toContain('dirty');
    expect(wrapper.find('.dirty-dot').exists()).toBe(true);

    appMode.value = 'calculators';
    await wrapper.vm.$nextTick();
    expect(wrapper.find('button').exists()).toBe(false);
    appMode.value = 'plan';
  });
});
