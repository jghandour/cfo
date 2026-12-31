import { afterEach, describe, expect, it, vi } from 'vitest';
import { mount } from '@vue/test-utils';
import { nextTick } from 'vue';

const resizeMock = vi.fn();
const setOptionMock = vi.fn();
const disposeMock = vi.fn();

vi.mock('echarts/core', () => ({
  use: vi.fn(),
  init: vi.fn(() => ({
    setOption: setOptionMock,
    resize: resizeMock,
    dispose: disposeMock,
  })),
}));
vi.mock('echarts/charts', () => ({
  BarChart: {},
  LineChart: {},
}));
vi.mock('echarts/components', () => ({
  GridComponent: {},
  LegendComponent: {},
  MarkLineComponent: {},
  TooltipComponent: {},
}));
vi.mock('echarts/renderers', () => ({
  CanvasRenderer: {},
}));

import EChart from '../EChart.vue';
import { themeMode } from '@/stores/theme';

describe('EChart fullscreen expand', () => {
  afterEach(() => {
    resizeMock.mockClear();
    setOptionMock.mockClear();
    disposeMock.mockClear();
  });

  it('expands on button click and exits on Escape or backdrop click', async () => {
    const wrapper = mount(EChart, {
      props: { option: { series: [] } },
    });

    expect(wrapper.find('.echart-shell').classes()).not.toContain('expanded');

    await wrapper.find('button.expand-btn').trigger('click');
    await nextTick();
    expect(wrapper.find('.echart-shell').classes()).toContain('expanded');
    expect(wrapper.find('.echart-backdrop').exists()).toBe(true);
    expect(resizeMock).toHaveBeenCalled();

    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    await nextTick();
    expect(wrapper.find('.echart-shell').classes()).not.toContain('expanded');

    await wrapper.find('.echart-box').trigger('dblclick');
    await nextTick();
    expect(wrapper.find('.echart-shell').classes()).toContain('expanded');

    await wrapper.find('.echart-backdrop').trigger('click');
    await nextTick();
    expect(wrapper.find('.echart-shell').classes()).not.toContain('expanded');

    wrapper.unmount();
  });

  it('applies light-on-dark axis and legend label colors in dark mode', async () => {
    themeMode.value = 'dark';
    const wrapper = mount(EChart, {
      props: {
        option: {
          legend: { bottom: 0 },
          xAxis: { type: 'category', data: ['2026'] },
          yAxis: { type: 'value' },
          series: [],
        },
      },
    });
    await nextTick();

    const lastCall = setOptionMock.mock.calls[setOptionMock.mock.calls.length - 1]?.[0] as {
      textStyle?: { color?: string };
      legend?: { textStyle?: { color?: string } };
      xAxis?: { axisLabel?: { color?: string } };
    };
    expect(lastCall.textStyle?.color).toBe('#e2e8f0');
    expect(lastCall.legend?.textStyle?.color).toBe('#cbd5e1');
    expect(lastCall.xAxis?.axisLabel?.color).toBe('#cbd5e1');

    themeMode.value = 'light';
    wrapper.unmount();
  });
});
