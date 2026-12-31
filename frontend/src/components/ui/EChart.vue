<script setup lang="ts">
import { nextTick, onMounted, onUnmounted, ref, watch } from 'vue';
import * as echarts from 'echarts/core';
import { BarChart, LineChart } from 'echarts/charts';
import { GridComponent, LegendComponent, MarkLineComponent, TooltipComponent } from 'echarts/components';
import { CanvasRenderer } from 'echarts/renderers';
import type { EChartsOption } from 'echarts';
import { themeMode } from '@/stores/theme';

echarts.use([BarChart, LineChart, GridComponent, LegendComponent, MarkLineComponent, TooltipComponent, CanvasRenderer]);

const props = withDefaults(
  defineProps<{
    option: EChartsOption;
    height?: string;
    expandable?: boolean;
  }>(),
  {
    height: '280px',
    expandable: true,
  },
);

const container = ref<HTMLElement | null>(null);
const expanded = ref(false);
let chart: echarts.ECharts | null = null;
let observer: ResizeObserver | null = null;

function resizeSoon(): void {
  void nextTick(() => {
    chart?.resize();
    requestAnimationFrame(() => {
      chart?.resize();
    });
  });
}

function toggleExpanded(): void {
  if (!props.expandable) return;
  expanded.value = !expanded.value;
  resizeSoon();
}

function closeExpanded(): void {
  if (!expanded.value) return;
  expanded.value = false;
  resizeSoon();
}

function onKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape' && expanded.value) {
    event.preventDefault();
    closeExpanded();
  }
}

function styleAxis(axis: unknown, dark: boolean): unknown {
  if (!axis) return axis;
  const labelColor = dark ? '#cbd5e1' : '#475569';
  const lineColor = dark ? '#475569' : '#cbd5e1';
  const splitColor = dark ? '#334155' : '#e2e8f0';
  const patch = (item: Record<string, unknown>) => ({
    ...item,
    axisLabel: { color: labelColor, ...((item.axisLabel as Record<string, unknown> | undefined) ?? {}) },
    nameTextStyle: { color: labelColor, ...((item.nameTextStyle as Record<string, unknown> | undefined) ?? {}) },
    axisLine: {
      ...((item.axisLine as Record<string, unknown> | undefined) ?? {}),
      lineStyle: {
        color: lineColor,
        ...(((item.axisLine as Record<string, unknown> | undefined)?.lineStyle as Record<string, unknown> | undefined) ?? {}),
      },
    },
    splitLine: {
      ...((item.splitLine as Record<string, unknown> | undefined) ?? {}),
      lineStyle: {
        color: splitColor,
        ...(((item.splitLine as Record<string, unknown> | undefined)?.lineStyle as Record<string, unknown> | undefined) ?? {}),
      },
    },
  });
  return Array.isArray(axis)
    ? axis.map((a) => (a && typeof a === 'object' ? patch(a as Record<string, unknown>) : a))
    : typeof axis === 'object'
      ? patch(axis as Record<string, unknown>)
      : axis;
}

function themedOption(opt: EChartsOption): EChartsOption {
  const dark = themeMode.value === 'dark';
  const textColor = dark ? '#e2e8f0' : '#0f172a';
  const mutedColor = dark ? '#cbd5e1' : '#475569';
  const raw = opt as Record<string, unknown>;
  const styled: Record<string, unknown> = {
    ...raw,
    textStyle: { color: textColor, ...((raw.textStyle as Record<string, unknown> | undefined) ?? {}) },
  };
  if (raw.legend && typeof raw.legend === 'object' && !Array.isArray(raw.legend)) {
    const leg = raw.legend as Record<string, unknown>;
    styled.legend = {
      ...leg,
      textStyle: { color: mutedColor, ...((leg.textStyle as Record<string, unknown> | undefined) ?? {}) },
    };
  }
  if (raw.xAxis) {
    styled.xAxis = styleAxis(raw.xAxis, dark);
  }
  if (raw.yAxis) {
    styled.yAxis = styleAxis(raw.yAxis, dark);
  }
  if (raw.tooltip && typeof raw.tooltip === 'object' && !Array.isArray(raw.tooltip)) {
    const tip = raw.tooltip as Record<string, unknown>;
    styled.tooltip = {
      ...tip,
      backgroundColor: dark ? '#0f172a' : '#ffffff',
      borderColor: dark ? '#475569' : '#e2e8f0',
      textStyle: { color: textColor, ...((tip.textStyle as Record<string, unknown> | undefined) ?? {}) },
    };
  }
  return styled as EChartsOption;
}

function applyOption(): void {
  chart?.setOption(themedOption(props.option), true);
}

onMounted(() => {
  document.addEventListener('keydown', onKeydown);
  if (!container.value) return;
  chart = echarts.init(container.value);
  applyOption();
  observer = new ResizeObserver(() => {
    chart?.resize();
  });
  observer.observe(container.value);
});

watch(
  [() => props.option, themeMode],
  () => {
    applyOption();
  },
  { deep: true },
);

onUnmounted(() => {
  document.removeEventListener('keydown', onKeydown);
  observer?.disconnect();
  chart?.dispose();
  chart = null;
});
</script>

<template>
  <div class="echart-host">
    <div v-if="expanded" class="echart-backdrop" @click="closeExpanded" />
    <div
      class="echart-shell"
      :class="{ expanded }"
      :role="expanded ? 'dialog' : undefined"
      :aria-modal="expanded ? 'true' : undefined"
      :aria-label="expanded ? 'Expanded chart' : undefined"
    >
      <button
        v-if="expandable"
        type="button"
        class="expand-btn"
        :title="expanded ? 'Exit full screen (Esc)' : 'Expand chart to full screen'"
        :aria-label="expanded ? 'Exit full screen' : 'Expand chart to full screen'"
        @click.stop="toggleExpanded"
      >
        <span class="icon icon-sm" aria-hidden="true">
          {{ expanded ? 'close_fullscreen' : 'open_in_full' }}
        </span>
      </button>
      <div
        ref="container"
        class="echart-box"
        :style="expanded ? undefined : { height }"
        @dblclick="toggleExpanded"
      />
    </div>
  </div>
</template>

<style scoped>
.echart-host {
  position: relative;
  width: 100%;
  min-width: 0;
}

.echart-backdrop {
  position: fixed;
  inset: 0;
  z-index: 999;
  background: rgb(15 23 42 / 0.45);
  backdrop-filter: blur(2px);
}

.echart-shell {
  position: relative;
  width: 100%;
  min-width: 0;
}

.echart-shell.expanded {
  position: fixed;
  inset: 28px;
  width: auto;
  height: auto;
  max-width: calc(100vw - 56px);
  max-height: calc(100vh - 56px);
  box-sizing: border-box;
  z-index: 1000;
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  box-shadow: 0 24px 60px rgb(15 23 42 / 0.25);
  padding: 24px;
  display: flex;
  flex-direction: column;
}

.echart-box {
  width: 100%;
  min-width: 0;
}

.echart-shell.expanded .echart-box {
  flex: 1;
  min-height: 0;
  height: 100%;
}

.expand-btn {
  position: absolute;
  top: 4px;
  right: 4px;
  z-index: 2;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 6px;
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface-variant);
  cursor: pointer;
  opacity: 0.72;
  transition: opacity var(--duration-state) ease-out, background-color var(--duration-state) ease-out;
}

.echart-shell:hover .expand-btn,
.echart-shell.expanded .expand-btn,
.expand-btn:focus-visible {
  opacity: 1;
}

.expand-btn:hover {
  background: var(--color-surface-subtle);
  color: var(--color-on-surface);
}

.echart-shell.expanded .expand-btn {
  top: 14px;
  right: 14px;
}
</style>
