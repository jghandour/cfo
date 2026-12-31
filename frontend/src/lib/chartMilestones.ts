import type { EChartsOption } from 'echarts';
import type { components } from '@/api/schema';
import { Count, Money, enumLabel } from '@/lib/format';

type ProjectionSummary = components['schemas']['ProjectionEngine.ProjectionResponse.Summary'];
type ProjectedEvent = components['schemas']['ProjectedEvent'];
type EstateFreezeOutcome = components['schemas']['EstateFreezeOutcome'];

export interface MilestoneNameResolver {
  person: (id: string) => string;
  corporation: (id: string) => string;
  account: (id: string) => string;
  property: (id: string) => string;
}

export interface ChartMilestone {
  year: string;
  major: boolean;
  shortLabel: string;
  detail: string;
}

export interface ChartMilestonesByYear {
  allByYear: Map<string, ChartMilestone[]>;
  majorByYear: Map<string, ChartMilestone[]>;
}

function formatAgeSuffix(ages: Record<string, number> | undefined, personId?: string): string {
  if (!ages || !personId) return '';
  const age = ages[personId];
  return age !== undefined ? ` (age ${Count.format(age)})` : '';
}

function eventToMilestone(
  projected: ProjectedEvent,
  names: MilestoneNameResolver,
): ChartMilestone | null {
  const ev = projected.event;
  if (!ev?.date) return null;
  const year = ev.date.slice(0, 4);
  const ages = projected.ages;

  switch (ev._type) {
    case 'Retirement': {
      const person = ev.personId ? names.person(ev.personId) : 'Taxpayer';
      return {
        year,
        major: true,
        shortLabel: `${person} retires`,
        detail: `${person} retires${formatAgeSuffix(ages, ev.personId)}`,
      };
    }
    case 'Death': {
      const person = ev.personId ? names.person(ev.personId) : 'Taxpayer';
      return {
        year,
        major: true,
        shortLabel: `${person} death`,
        detail: `${person}'s death${formatAgeSuffix(ages, ev.personId)}`,
      };
    }
    case 'CorporationClosing': {
      const corp = ev.corporationId ? names.corporation(ev.corporationId) : 'Corporation';
      return {
        year,
        major: true,
        shortLabel: `${corp} closes`,
        detail: `${corp} closes`,
      };
    }
    case 'Sale': {
      const prop = ev.propertyId ? names.property(ev.propertyId) : 'Property';
      return {
        year,
        major: true,
        shortLabel: `Sell ${prop}`,
        detail: `Sell ${prop}`,
      };
    }
    case 'Purchase': {
      const prop = ev.propertyId ? names.property(ev.propertyId) : 'Property';
      return {
        year,
        major: true,
        shortLabel: `Buy ${prop}`,
        detail: `Buy ${prop}`,
      };
    }
    case 'Union': {
      const first = ev.first ? names.person(ev.first) : '';
      const second = ev.second ? names.person(ev.second) : '';
      const kind = ev.commonLaw ? 'Common-law' : 'Marriage';
      const pair = first && second ? `: ${first} & ${second}` : '';
      return {
        year,
        major: true,
        shortLabel: kind,
        detail: `${kind}${pair}`,
      };
    }
    case 'Separation': {
      const first = ev.first ? names.person(ev.first) : '';
      const second = ev.second ? names.person(ev.second) : '';
      const pair = first && second ? `: ${first} & ${second}` : '';
      return {
        year,
        major: true,
        shortLabel: 'Separation',
        detail: `Separation${pair}`,
      };
    }
    case 'Divorce': {
      const first = ev.first ? names.person(ev.first) : '';
      const second = ev.second ? names.person(ev.second) : '';
      const pair = first && second ? `: ${first} & ${second}` : '';
      return {
        year,
        major: true,
        shortLabel: 'Divorce',
        detail: `Divorce${pair}`,
      };
    }
    case 'Birth': {
      const person = ev.personId ? names.person(ev.personId) : 'Child';
      return {
        year,
        major: true,
        shortLabel: `${person} born`,
        detail: `${person} born`,
      };
    }
    case 'PensionStart': {
      const person = ev.personId ? names.person(ev.personId) : 'Taxpayer';
      const pension = ev.pension ?? 'Pension';
      return {
        year,
        major: false,
        shortLabel: `${person} ${pension}`,
        detail: `${person} starts ${pension}${formatAgeSuffix(ages, ev.personId)}`,
      };
    }
    case 'RrifConversion': {
      const account = ev.accountId ? names.account(ev.accountId) : 'RRSP';
      const ownerId = ages ? Object.keys(ages)[0] : undefined;
      return {
        year,
        major: false,
        shortLabel: `${account} → RRIF`,
        detail: `${account} converts to RRIF${formatAgeSuffix(ages, ownerId)}`,
      };
    }
    case 'LifConversion': {
      const account = ev.accountId ? names.account(ev.accountId) : 'LIRA';
      const ownerId = ages ? Object.keys(ages)[0] : undefined;
      return {
        year,
        major: false,
        shortLabel: `${account} → LIF`,
        detail: `${account} converts to LIF${formatAgeSuffix(ages, ownerId)}`,
      };
    }
    default:
      return null;
  }
}

function freezeToMilestone(
  freeze: EstateFreezeOutcome | undefined,
  names: MilestoneNameResolver,
): ChartMilestone | null {
  if (!freeze?.year) return null;
  const year = String(freeze.year);
  const corp = freeze.corporationId ? names.corporation(freeze.corporationId) : 'Corporation';
  const kind = freeze.type ? ` (${enumLabel(freeze.type)})` : '';
  return {
    year,
    major: true,
    shortLabel: `${corp} freeze`,
    detail: `${corp} estate freeze${kind}`,
  };
}

export function extractChartMilestones(
  summary: ProjectionSummary | null | undefined,
  years: ReadonlyArray<string>,
  names: MilestoneNameResolver,
): ChartMilestonesByYear {
  const allByYear = new Map<string, ChartMilestone[]>();
  const majorByYear = new Map<string, ChartMilestone[]>();
  if (!summary || years.length === 0) {
    return { allByYear, majorByYear };
  }

  const yearSet = new Set(years);
  const push = (m: ChartMilestone | null) => {
    if (!m || !yearSet.has(m.year)) return;
    const all = allByYear.get(m.year) ?? [];
    all.push(m);
    allByYear.set(m.year, all);
    if (m.major) {
      const maj = majorByYear.get(m.year) ?? [];
      maj.push(m);
      majorByYear.set(m.year, maj);
    }
  };

  for (const projected of summary.events ?? []) {
    push(eventToMilestone(projected, names));
  }
  for (const freeze of summary.freezes ?? []) {
    push(freezeToMilestone(freeze.nominal, names));
  }

  return { allByYear, majorByYear };
}

function compactGroupLabel(items: ReadonlyArray<ChartMilestone>): string {
  const first = items[0];
  if (!first) return '';
  if (items.length === 1) return first.shortLabel;
  return `${first.shortLabel} (+${Count.format(items.length - 1)})`;
}

export function buildMilestoneMarkLine(
  years: ReadonlyArray<string>,
  majorByYear: Map<string, ChartMilestone[]>,
  dark: boolean,
): Record<string, unknown> | undefined {
  if (majorByYear.size === 0) return undefined;

  const lineColor = dark ? '#64748b' : '#94a3b8';
  const labelColor = dark ? '#cbd5e1' : '#475569';
  const labelBg = dark ? 'rgba(15, 23, 42, 0.85)' : 'rgba(255, 255, 255, 0.88)';
  const labelBorder = dark ? '#334155' : '#e2e8f0';

  const yearIndex = new Map<string, number>();
  years.forEach((y, idx) => yearIndex.set(y, idx));

  const sortedYears = [...majorByYear.keys()].sort(
    (a, b) => (yearIndex.get(a) ?? 0) - (yearIndex.get(b) ?? 0),
  );

  // Stagger vertical offset across 2 rows when consecutive markers are close on the x-axis.
  let prevIdx = -Infinity;
  let staggerRow = 0;

  const data = sortedYears.map((year) => {
    const items = majorByYear.get(year) ?? [];
    const idx = yearIndex.get(year) ?? 0;
    const close = idx - prevIdx <= 4;
    staggerRow = close ? (staggerRow === 0 ? 1 : 0) : 0;
    prevIdx = idx;

    return {
      xAxis: year,
      label: {
        formatter: compactGroupLabel(items),
        distance: staggerRow === 1 ? 22 : 4,
      },
    };
  });

  return {
    silent: true,
    symbol: ['none', 'none'],
    lineStyle: {
      type: 'dashed',
      width: 1,
      color: lineColor,
    },
    label: {
      show: true,
      position: 'end',
      color: labelColor,
      backgroundColor: labelBg,
      borderColor: labelBorder,
      borderWidth: 1,
      borderRadius: 4,
      padding: [2, 5],
      fontSize: 11,
      lineHeight: 14,
    },
    data,
  };
}

function escapeHtml(text: string): string {
  return text
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

interface AxisTooltipParam {
  axisValueLabel?: string;
  axisValue?: string | number;
  marker?: string;
  seriesName?: string;
  value?: unknown;
}

export function buildMilestoneAxisTooltip(
  allByYear: Map<string, ChartMilestone[]>,
  dark: boolean,
): Exclude<NonNullable<EChartsOption['tooltip']>, unknown[]> {
  const dividerColor = dark ? '#334155' : '#e2e8f0';
  const mutedColor = dark ? '#94a3b8' : '#64748b';

  return {
    trigger: 'axis',
    formatter: (raw: unknown) => {
      const items = (Array.isArray(raw) ? raw : [raw]) as AxisTooltipParam[];
      if (items.length === 0) return '';
      const year = String(items[0]?.axisValueLabel ?? items[0]?.axisValue ?? '');
      const lines: string[] = [
        `<div style="font-weight:600;margin-bottom:4px;font-variant-numeric:tabular-nums">${escapeHtml(year)}</div>`,
      ];

      for (const item of items) {
        const val = typeof item.value === 'number' ? Money.format(item.value) : '—';
        lines.push(
          `<div style="display:flex;align-items:center;justify-content:space-between;gap:14px;line-height:1.5">` +
            `<span>${item.marker ?? ''}${escapeHtml(item.seriesName ?? '')}</span>` +
            `<span style="font-weight:600;font-variant-numeric:tabular-nums">${escapeHtml(val)}</span>` +
            `</div>`,
        );
      }

      const events = allByYear.get(year);
      if (events && events.length > 0) {
        lines.push(
          `<div style="margin-top:6px;padding-top:6px;border-top:1px solid ${dividerColor};font-size:11px;color:${mutedColor}">`,
        );
        for (const ev of events) {
          lines.push(`<div style="line-height:1.45">&bull; ${escapeHtml(ev.detail)}</div>`);
        }
        lines.push(`</div>`);
      }

      return lines.join('');
    },
  };
}
