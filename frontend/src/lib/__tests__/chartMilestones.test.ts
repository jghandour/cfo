import { describe, expect, it } from 'vitest';
import type { components } from '@/api/schema';
import {
  buildMilestoneAxisTooltip,
  buildMilestoneMarkLine,
  extractChartMilestones,
  type MilestoneNameResolver,
} from '@/lib/chartMilestones';

type ProjectionSummary = components['schemas']['ProjectionEngine.ProjectionResponse.Summary'];

const resolver: MilestoneNameResolver = {
  person: (id) => ({ alex: 'Alex', sam: 'Sam' }[id] ?? id),
  corporation: (id) => ({ opco: 'OpCo' }[id] ?? id),
  account: (id) => ({ rrsp1: 'Alex RRSP' }[id] ?? id),
  property: (id) => ({ home: 'Home' }[id] ?? id),
};

describe('chartMilestones', () => {
  it('extracts major milestones and secondary events within the projected years', () => {
    const summary: ProjectionSummary = {
      events: [
        { event: { _type: 'Union', first: 'alex', second: 'sam', date: '2015-06-01', commonLaw: false } },
        { event: { _type: 'Retirement', personId: 'alex', date: '2035-06-30' }, ages: { alex: 60 } },
        { event: { _type: 'CorporationClosing', corporationId: 'opco', date: '2035-12-31' } },
        { event: { _type: 'PensionStart', personId: 'alex', pension: 'CPP', date: '2040-02-01' }, ages: { alex: 65 } },
        { event: { _type: 'RrifConversion', accountId: 'rrsp1', date: '2046-01-01' }, ages: { alex: 71 } },
        { event: { _type: 'Sale', propertyId: 'home', date: '2050-05-01' } },
        { event: { _type: 'Death', personId: 'alex', date: '2065-12-31' }, ages: { alex: 90 } },
      ],
      freezes: [
        {
          nominal: { corporationId: 'opco', year: 2030, type: 'WASTING' },
          real: { corporationId: 'opco', year: 2030, type: 'WASTING' },
        },
      ],
    };

    const years = ['2026', '2030', '2035', '2040', '2046', '2050', '2065'];
    const { allByYear, majorByYear } = extractChartMilestones(summary, years, resolver);

    // Pre-plan 2015 union is excluded.
    expect(allByYear.has('2015')).toBe(false);

    // 2030 has estate freeze (major).
    expect(majorByYear.get('2030')?.map((m) => m.shortLabel)).toEqual(['OpCo freeze']);
    expect(allByYear.get('2030')?.map((m) => m.detail)).toEqual(['OpCo estate freeze (Wasting)']);

    // 2035 groups retirement + corporation closing.
    expect(majorByYear.get('2035')?.map((m) => m.shortLabel)).toEqual(['Alex retires', 'OpCo closes']);
    expect(allByYear.get('2035')?.map((m) => m.detail)).toEqual(['Alex retires (age 60)', 'OpCo closes']);

    // Secondary events (CPP start, RRIF conversion) appear in allByYear but not majorByYear.
    expect(majorByYear.has('2040')).toBe(false);
    expect(allByYear.get('2040')?.map((m) => m.detail)).toEqual(['Alex starts CPP (age 65)']);
    expect(majorByYear.has('2046')).toBe(false);
    expect(allByYear.get('2046')?.map((m) => m.detail)).toEqual(['Alex RRSP converts to RRIF (age 71)']);

    // Sale and Death are major.
    expect(majorByYear.get('2050')?.map((m) => m.shortLabel)).toEqual(['Sell Home']);
    expect(majorByYear.get('2065')?.map((m) => m.shortLabel)).toEqual(['Alex death']);
  });

  it('groups same-year major milestones into one markLine and staggers nearby labels', () => {
    const years = ['2034', '2035', '2036', '2037', '2045'];
    const majorByYear = new Map([
      [
        '2035',
        [
          { year: '2035', major: true, shortLabel: 'Alex retires', detail: 'Alex retires (age 60)' },
          { year: '2035', major: true, shortLabel: 'OpCo closes', detail: 'OpCo closes' },
        ],
      ],
      ['2037', [{ year: '2037', major: true, shortLabel: 'Sam retires', detail: 'Sam retires (age 60)' }]],
      ['2045', [{ year: '2045', major: true, shortLabel: 'Sell Home', detail: 'Sell Home' }]],
    ]);

    const markLine = buildMilestoneMarkLine(years, majorByYear, false) as {
      data: Array<{ xAxis: string; label: { formatter: string; distance: number } }>;
    };

    expect(markLine.data).toHaveLength(3);
    expect(markLine.data[0]).toEqual({
      xAxis: '2035',
      label: { formatter: 'Alex retires (+1)', distance: 4 },
    });
    // 2037 is within 4 indices of 2035 so it staggers upward.
    expect(markLine.data[1]).toEqual({
      xAxis: '2037',
      label: { formatter: 'Sam retires', distance: 22 },
    });
    // 2045 is well separated (index 4 vs 3? Wait: in a 5-element array index 4-3=1, so it staggers back to 0).
    expect(markLine.data[2]?.label.distance).toBe(4);
  });

  it('escapes HTML and includes year events in the axis tooltip formatter', () => {
    const allByYear = new Map([
      ['2035', [{ year: '2035', major: true, shortLabel: 'A & B', detail: 'A & B <corp> closes' }]],
    ]);
    const tooltip = buildMilestoneAxisTooltip(allByYear, false);
    const fmt = tooltip.formatter as (params: unknown) => string;
    const html = fmt([
      { axisValueLabel: '2035', marker: '●', seriesName: 'Net worth', value: 1500000 },
    ]);

    expect(html).toContain('2035');
    expect(html).toContain('Net worth');
    expect(html).toContain('$1,500,000');
    expect(html).toContain('A &amp; B &lt;corp&gt; closes');
  });
});
