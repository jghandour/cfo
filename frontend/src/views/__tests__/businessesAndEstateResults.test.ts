import { beforeEach, describe, expect, it, vi } from 'vitest';
import { mount } from '@vue/test-utils';
import { nextTick } from 'vue';
import ResultsView from '../plan/ResultsView.vue';
import { currentPlan, projectionResult } from '@/stores/planStore';

describe('ResultsView Businesses & Estate tabs', () => {
  beforeEach(() => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => new Response(JSON.stringify({ presets: [] }), { status: 200 })),
    );
    currentPlan.value = {
      startDate: '2026-01-01',
      people: [
        { _type: 'TAXPAYER', id: 'p1', name: 'Alex', birthDate: '1976-04-12', lifeExpectancy: 92, retirementDate: '2041-04-12' },
        { _type: 'TAXPAYER', id: 'p2', name: 'Sam', birthDate: '1978-08-20', lifeExpectancy: 89, retirementDate: '2043-08-20' },
      ],
      corporations: [
        { id: 'c1', name: 'HoldCo Inc.' },
      ],
      accounts: [],
    };
    projectionResult.value = {
      summary: {
        startDate: '2026-01-01',
        lastYear: 2068,
        milestones: [
          {
            type: 'END_OF_PLAN',
            nominal: { total: 4_800_000, afterTaxEstate: 4_120_000 },
            real: { total: 2_400_000, afterTaxEstate: 2_060_000 },
          },
        ],
        totals: {
          corporations: {
            c1: {
              nominal: {
                closingNetAssets: 785_000,
                closingCash: 120_000,
                totalTax: 18_400,
                totalDividendsPaid: 30_000,
                closingCda: 24_500,
                closingGrip: 82_000,
                closingRdtoh: 27_600,
                closingNotionalTotal: 134_100,
              },
              real: {
                closingNetAssets: 785_000,
                closingCash: 120_000,
                totalTax: 18_400,
                totalDividendsPaid: 30_000,
                closingCda: 24_500,
                closingGrip: 82_000,
                closingRdtoh: 27_600,
                closingNotionalTotal: 134_100,
              },
            },
          },
        },
        estates: [
          {
            nominal: {
              personId: 'p2',
              date: '2065-08-20',
              primaryWill: 100_000,
              secondaryWill: 0,
              outsideEstate: 200_000,
              grossAssets: 300_000,
              probateAndSharesTax: 0,
              hasPrimaryWill: true,
              hasOutsideEstate: true,
              realEstateGain: -45_000,
              hasRealEstateGain: true,
            },
            real: {
              personId: 'p2',
              date: '2065-08-20',
              primaryWill: 50_000,
              secondaryWill: 0,
              outsideEstate: 100_000,
              grossAssets: 150_000,
              probateAndSharesTax: 0,
              hasPrimaryWill: true,
              hasOutsideEstate: true,
              realEstateGain: -22_500,
              hasRealEstateGain: true,
            },
          },
          {
            nominal: {
              personId: 'p1',
              date: '2068-04-12',
              primaryWill: 2_480_000,
              secondaryWill: 1_428_500,
              outsideEstate: 1_281_500,
              grossAssets: 5_190_000,
              probate: { tax: 37_000, dualWillSaving: 21_400 },
              probateAndSharesTax: 352_000,
              dualWillActive: true,
              hasDualWillSaving: true,
              hasPrimaryWill: true,
              hasSecondaryWill: true,
              hasOutsideEstate: true,
              hasProbateTax: true,
              hasTaxOnShares: true,
              hasOwedToCorporations: true,
              shares: 1_428_500,
              sharesGain: 1_308_500,
              sharesWay: 'PIPELINE',
              sharesFinalReturnTax: 210_000,
              sharesEstateTax: 105_000,
              taxOnShares: 315_000,
              owedToCorporations: 90_000,
            },
            real: {
              personId: 'p1',
              date: '2068-04-12',
              primaryWill: 1_240_000,
              secondaryWill: 714_250,
              outsideEstate: 640_750,
              grossAssets: 2_595_000,
              probate: { tax: 18_500, dualWillSaving: 10_700 },
              probateAndSharesTax: 176_000,
              dualWillActive: true,
              hasDualWillSaving: true,
              hasPrimaryWill: true,
              hasSecondaryWill: true,
              hasOutsideEstate: true,
              hasProbateTax: true,
              hasTaxOnShares: true,
              hasOwedToCorporations: true,
              shares: 714_250,
              sharesGain: 654_250,
              sharesWay: 'PIPELINE',
              sharesFinalReturnTax: 105_000,
              sharesEstateTax: 52_500,
              taxOnShares: 157_500,
              owedToCorporations: 45_000,
            },
          },
        ],
      },
      years: [
        {
          year: 2026,
          funded: true,
          nominal: { income: 100_000, spending: 60_000, personalTax: 20_000, netWorth: { total: 500_000 } },
          real: { income: 100_000, spending: 60_000, personalTax: 20_000, netWorth: { total: 500_000 } },
          corporations: {
            c1: {
              nominal: {
                activeBusinessIncome: 200_000,
                investmentIncome: 48_200,
                cash: 120_000,
                netAssets: 785_000,
                dividendsPaid: { toPeople: { total: 30_000 }, toCorporations: { total: 0 } },
                tax: {
                  totalTax: 18_400,
                  dividendRefund: { total: 11_500 },
                  cda: { opening: 10_000, additions: 14_500, reductions: 0, closing: 24_500 },
                  grip: { opening: 50_000, additions: 32_000, reductions: 0, closing: 82_000 },
                  eligibleRdtoh: { opening: 10_000, additions: 8_400, reductions: 0, closing: 18_400 },
                  nonEligibleRdtoh: { opening: 5_000, additions: 4_200, reductions: 0, closing: 9_200 },
                },
              },
              real: {
                activeBusinessIncome: 200_000,
                investmentIncome: 48_200,
                cash: 120_000,
                netAssets: 785_000,
                dividendsPaid: { toPeople: { total: 30_000 }, toCorporations: { total: 0 } },
                tax: {
                  totalTax: 18_400,
                  dividendRefund: { total: 11_500 },
                  cda: { opening: 10_000, additions: 14_500, reductions: 0, closing: 24_500 },
                  grip: { opening: 50_000, additions: 32_000, reductions: 0, closing: 82_000 },
                  eligibleRdtoh: { opening: 10_000, additions: 8_400, reductions: 0, closing: 18_400 },
                  nonEligibleRdtoh: { opening: 5_000, additions: 4_200, reductions: 0, closing: 9_200 },
                },
              },
            },
          },
        },
      ],
    };
  });

  it('renders corporate notional accounts chart and tables on the Businesses tab', async () => {
    const wrapper = mount(ResultsView, { global: { stubs: { EChart: true } } });
    const bizTab = wrapper.findAll('[role="tab"]').find((b) => b.text() === 'Businesses');
    expect(bizTab).toBeDefined();
    await bizTab!.trigger('click');
    await nextTick();

    expect(wrapper.text()).toContain('Notional tax accounts over time · HoldCo Inc.');
    expect(wrapper.text()).toContain('$785,000');
    expect(wrapper.text()).toContain('$24,500');
    expect(wrapper.text()).toContain('$82,000');
    expect(wrapper.text()).toContain('Corporate annual summary');
  });

  it('renders the Estate tab with will split, private shares strategy, and person switcher', async () => {
    const wrapper = mount(ResultsView, { global: { stubs: { EChart: true } } });
    const estateTab = wrapper.findAll('[role="tab"]').find((b) => b.text() === 'Estate');
    expect(estateTab).toBeDefined();
    await estateTab!.trigger('click');
    await nextTick();

    expect(wrapper.text()).toContain('Dual-will structure active');
    expect(wrapper.text()).toContain('Pipeline');
    expect(wrapper.text()).toContain('Will & probate breakdown');
    expect(wrapper.text()).toContain('Private corporation shares at death');
    expect(wrapper.text()).toContain('Alex (2068)');
    expect(wrapper.text()).toContain('Sam (2065)');
    // Four KPI tiles (no cramped 5th After-tax tile), while the summary table falls back to endOfPlanNetWorth.afterTaxEstate
    expect(wrapper.findAll('.kpi-tile').length).toBe(4);
    expect(wrapper.text()).toContain('$4,120,000');

    // Switch to Sam (2065) and verify negative deemed real-estate capital loss renders via hasRealEstateGain
    const samBtn = wrapper.findAll('button').find((b) => b.text().includes('Sam (2065)'));
    expect(samBtn).toBeDefined();
    await samBtn!.trigger('click');
    await nextTick();
    expect(wrapper.text()).toContain('Real estate deemed gain / loss');
    expect(wrapper.text()).toContain('-$45,000');
  });
});
