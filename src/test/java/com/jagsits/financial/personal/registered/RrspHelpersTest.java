package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.RRSP;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.Collections;
import java.util.List;
import java.util.TreeMap;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * What the RRSP calculator's rules and helpers work out on their own: the rules read from the reference file, the
 * dollar limit past its published years, the monthly tax's two ways to a year's, and the withholding's schedule.
 */
class RrspHelpersTest implements WithAssertions {

    private static final InflationIndex NO_GROWTH = InflationIndex.of(Year.of(2026), Rate.ZERO);

    /** The file's rules as the law has them: s. 146(1), (8.3), 146.01, 146.02, 204.1(2.1), 204.2. */
    @Test
    void theRulesAsTheReferenceFileGivesThem() {
        var rules = RrspTestUtils.RULES;

        assertThat(rules.earnedIncomeRate()).isEqualTo(Rate.of("0.18"));
        assertThat(rules.premiumDaysAfterYearEnd()).isEqualTo(60);
        assertThat(rules.latestConversionAge()).isEqualTo(71);
        assertThat(rules.overContributionBuffer()).isEqualTo(Money.of(2_000));
        assertThat(rules.overContributionBufferAge()).isEqualTo(18);
        assertThat(rules.overContributionTaxPerMonthRate()).isEqualTo(Rate.of("0.01"));
        assertThat(rules.transitionalAmountMaximum()).isEqualTo(Money.of(6_000));
        assertThat(rules.transitionalAmountBufferAgeBefore()).isEqualTo(Year.of(1995));
        assertThat(rules.spousalPremiumYears(Year.of(2026)))
                .containsExactly(Year.of(2024), Year.of(2025), Year.of(2026));
        assertThat(rules.firstDollarLimitYear()).isEqualTo(Year.of(2015));
        assertThat(rules.tablesUsed().read()).hasSize(1);
        assertThat(rules.withholdingTierLimits()).containsExactly(Money.of(5_000), Money.of(15_000));
        assertThat(rules.withholdingRate(Money.of(5_000))).isEqualTo(Rate.of("0.07"));
        assertThat(rules.withholdingRate(Money.of("5000.01"))).isEqualTo(Rate.of("0.13"));
        assertThat(rules.withholdingRate(Money.of(15_000))).isEqualTo(Rate.of("0.13"));
        assertThat(rules.withholdingRate(Money.of("15000.01"))).isEqualTo(Rate.of("0.20"));
    }

    /**
     * s. 146(1) "RRSP dollar limit": the money purchase limit of the year before. 2015's is 2014's $24,930, 2026's
     * $33,810, and the earned income that reaches it $33,810 / 18% = $187,833.33; 2028's is the last published
     * ($36,390), which stands for a later year where wages don't grow.
     */
    @Test
    void theDollarLimitOfAYear() {
        var rules = RrspTestUtils.RULES;

        assertThat(rules.dollarLimit(Year.of(2015), NO_GROWTH)).isEqualTo(Money.of(24_930));
        assertThat(rules.dollarLimit(Year.of(2026), NO_GROWTH)).isEqualTo(Money.of(33_810));
        assertThat(rules.dollarLimit(Year.of(2028), NO_GROWTH)).isEqualTo(Money.of(36_390));
        assertThat(rules.dollarLimit(Year.of(2031), NO_GROWTH)).isEqualTo(Money.of(36_390));
        assertThat(rules.earnedIncomeForDollarLimit(Year.of(2025), NO_GROWTH)).isEqualTo(Money.of("187833.33"));
    }

    /**
     * s. 147.1(1) "money purchase limit" (o): the last published limit is the wage measure's product rounded, or the
     * year before's if greater; a file whose limit isn't refuses to load (here 2028's dollar limit, 2027's money
     * purchase limit, typed $10 high).
     */
    @Test
    void aPublishedLimitTheWageMeasureDoesNotGiveIsRefused() {
        var read = ReferenceDataTestUtils.of()
                .read(ReferenceTable.of(RRSP, FEDERAL), DefaultRrspRules.FILE, DefaultRrspRules.Reference.class);
        var limits = new TreeMap<>(read.file().getDollarLimit());
        limits.put(Year.of(2028), Money.of(36_400));
        var wrong = DefaultRrspRules.Reference.builder()
                .status(read.file().getStatus())
                .sources(read.file().getSources())
                .notes(read.file().getNotes())
                .dollarLimit(limits)
                .wageMeasure(read.file().getWageMeasure())
                .rules(read.file().getRules())
                .build();

        assertThatThrownBy(() -> DefaultRrspRules.of(Undated.<DefaultRrspRules.Reference>builder()
                        .file(wrong)
                        .used(read.used())
                        .build()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("the money purchase limit worked from the wage measure, 36390")
                .hasMessageContaining("isn't the published 36400");
    }

    /**
     * A limit past its published years grows from its amount before rounding and is rounded as its plan's rule says;
     * the money purchase limit never falls below the year before's (s. 147.1(1) (o)(ii)), a limit without that floor
     * does.
     */
    @Test
    void aDollarLimitIndexedPastItsPublishedYears() {
        var published = DefaultRrspRules.of(ReferenceDataTestUtils.of()
                        .read(
                                ReferenceTable.of(RRSP, FEDERAL),
                                DefaultRrspRules.FILE,
                                DefaultRrspRules.Reference.class))
                .moneyPurchaseLimits()
                .published()
                .forYear(Year.of(2027));
        var fell = published.indexed(Factor.of(new BigDecimal("0.95")));
        // $36,393.91 × 0.95 = $34,574.21, $34,570 to the nearest $10.
        assertThat(fell.limit()).isEqualTo(Money.of(34_570));
        assertThat(published
                        .indexed(Factor.of(new BigDecimal("0.95")), published)
                        .limit())
                .isEqualTo(Money.of(36_390));
        assertThat(published.toBuilder()
                        .neverFalls(false)
                        .build()
                        .indexed(Factor.of(new BigDecimal("0.95")), published)
                        .limit())
                .isEqualTo(Money.of(34_570));
        assertThat(published
                        .indexed(Factor.of(new BigDecimal("1.035")), published)
                        .limit())
                .isEqualTo(Money.of(37_670));
        assertThat(published.yearlyFactor(Factor.of(new BigDecimal("1.035"))))
                .isEqualTo(Factor.of(new BigDecimal("1.035")));
    }

    /**
     * The tax of 1% a month two ways: on the months' excesses added (T1-OVP), $150.50 × 12 = $1,806.00, $18.06; or the
     * months' taxes added (RC728), $1.51 × 12 = $18.12. Twelve months, no fewer.
     */
    @Test
    void theMonthlyTaxOnTheTotalOrTheMonthsAdded() {
        var months = Collections.nCopies(12, Money.of("150.50"));

        var onTheTotal = MonthlyExcessTax.of(months, Rate.of("0.01"), MonthlyExcessTax.YearTax.ON_THE_TOTAL);
        assertThat(onTheTotal.excess()).isEqualTo(months);
        assertThat(onTheTotal.tax()).containsOnly(Money.of("1.51"));
        assertThat(onTheTotal.totalExcess()).isEqualTo(Money.of("1806.00"));
        assertThat(onTheTotal.yearTax()).isEqualTo(Money.of("18.06"));
        var monthsAdded = MonthlyExcessTax.of(months, Rate.of("0.01"), MonthlyExcessTax.YearTax.MONTHS_ADDED);
        assertThat(monthsAdded.totalExcess()).isEqualTo(Money.of("1806.00"));
        assertThat(monthsAdded.yearTax()).isEqualTo(Money.of("18.12"));

        assertThatThrownBy(() -> MonthlyExcessTax.of(
                        Collections.nCopies(11, Money.ZERO), Rate.of("0.01"), MonthlyExcessTax.YearTax.ON_THE_TOTAL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("twelve months' excesses, not 11");
    }

    /**
     * The schedule of a province: each size where the federal or the province's rate changes, the two rates together
     * (Ontario's 3%, 7% and 10% on the federal 7%, 13% and 20%); a province with no tiers of its own and a federal
     * table with none still gives one rate.
     */
    @Test
    void theWithholdingScheduleOfAProvince() {
        var province = new OntarioRegisteredBeanConfig().ontarioLumpSumWithholding(ReferenceDataTestUtils.of());
        assertThat(province.province()).isEqualTo(Province.ON);
        assertThat(province.tierLimits()).containsExactly(Money.of(5_000), Money.of(15_000));
        assertThat(province.rate(Money.of(5_000))).isEqualTo(Rate.of("0.03"));
        assertThat(province.rate(Money.of("5000.01"))).isEqualTo(Rate.of("0.07"));
        assertThat(province.rate(Money.of("15000.01"))).isEqualTo(Rate.of("0.10"));
        assertThat(province.tablesUsed().read()).hasSize(1);
        var ontario = new DefaultLumpSumWithholding(
                        RrspTestUtils.RULES, ByProvince.of(List.of(province), ProvincialLumpSumWithholding::province))
                .schedule(Province.ON);
        assertThat(ontario.limits()).containsExactly(Money.of(5_000), Money.of(15_000));
        assertThat(ontario.rates()).containsExactly(Rate.of("0.10"), Rate.of("0.20"), Rate.of("0.30"));
        assertThat(ontario.exempt()).isEqualTo(Money.ZERO);
        assertThat(ontario.taken()).isEqualTo(Money.ZERO);
        assertThat(RrspTestUtils.WITHHOLDING.tablesUsed(Province.ON).read()).hasSize(2);
        assertThat(RrspTestUtils.WITHHOLDING.tablesUsed().read()).hasSize(2);

        var flat = new ProvincialLumpSumWithholding() {
            @Override
            public Province province() {
                return Province.ON;
            }

            @Override
            public Rate rate(Money amount) {
                return Rate.of("0.05");
            }

            @Override
            public List<Money> tierLimits() {
                return List.of();
            }

            @Override
            public TablesUsed tablesUsed() {
                return TablesUsed.NONE;
            }
        };
        var noTiers = new DefaultLumpSumWithholding(
                new FlatRules(), ByProvince.of(List.of(flat), ProvincialLumpSumWithholding::province));
        assertThat(noTiers.schedule(Province.ON).limits()).isEmpty();
        assertThat(noTiers.schedule(Province.ON).rates()).containsExactly(Rate.of("0.15"));
        assertThat(noTiers.schedule(Province.ON).on(Money.of(1_000))).isEqualTo(Money.of(150));
    }

    /** The published rules with one federal rate on a lump sum of any size. */
    private static final class FlatRules implements RrspRules {

        @Override
        public Rate withholdingRate(Money amount) {
            return Rate.of("0.10");
        }

        @Override
        public List<Money> withholdingTierLimits() {
            return List.of();
        }

        @Override
        public TablesUsed tablesUsed() {
            return RrspTestUtils.RULES.tablesUsed();
        }

        @Override
        public List<Year> spousalPremiumYears(Year year) {
            return RrspTestUtils.RULES.spousalPremiumYears(year);
        }

        @Override
        public Money overContributionBuffer() {
            return RrspTestUtils.RULES.overContributionBuffer();
        }

        @Override
        public int overContributionBufferAge() {
            return RrspTestUtils.RULES.overContributionBufferAge();
        }

        @Override
        public Rate overContributionTaxPerMonthRate() {
            return RrspTestUtils.RULES.overContributionTaxPerMonthRate();
        }

        @Override
        public Money transitionalAmountMaximum() {
            return RrspTestUtils.RULES.transitionalAmountMaximum();
        }

        @Override
        public Year transitionalAmountBufferAgeBefore() {
            return RrspTestUtils.RULES.transitionalAmountBufferAgeBefore();
        }

        @Override
        public int latestConversionAge() {
            return RrspTestUtils.RULES.latestConversionAge();
        }

        @Override
        public Rate earnedIncomeRate() {
            return RrspTestUtils.RULES.earnedIncomeRate();
        }

        @Override
        public Money dollarLimit(Year year, InflationIndex wages) {
            return RrspTestUtils.RULES.dollarLimit(year, wages);
        }

        @Override
        public Year firstDollarLimitYear() {
            return RrspTestUtils.RULES.firstDollarLimitYear();
        }

        @Override
        public int premiumDaysAfterYearEnd() {
            return RrspTestUtils.RULES.premiumDaysAfterYearEnd();
        }

        @Override
        public Money earnedIncomeForDollarLimit(Year year, InflationIndex wages) {
            return RrspTestUtils.RULES.earnedIncomeForDollarLimit(year, wages);
        }

        @Override
        public HomeBuyersPlan homeBuyersPlan() {
            return RrspTestUtils.RULES.homeBuyersPlan();
        }

        @Override
        public LifelongLearningPlan lifelongLearningPlan() {
            return RrspTestUtils.RULES.lifelongLearningPlan();
        }
    }

    /** The HBP's limit is the one in force on the amount's day, the first before any (S.C. 2009, 2019, 2024). */
    @Test
    void theHomeBuyersPlansLimitOnADay() {
        var hbp = RrspTestUtils.RULES.homeBuyersPlan();

        assertThat(hbp.maxWithdrawal(LocalDate.parse("2008-06-01"))).isEqualTo(Money.of(25_000));
        assertThat(hbp.maxWithdrawal(LocalDate.parse("2019-03-19"))).isEqualTo(Money.of(25_000));
        assertThat(hbp.maxWithdrawal(LocalDate.parse("2019-03-20"))).isEqualTo(Money.of(35_000));
        assertThat(hbp.maxWithdrawal(LocalDate.parse("2024-04-16"))).isEqualTo(Money.of(35_000));
        assertThat(hbp.maxWithdrawal(LocalDate.parse("2024-04-17"))).isEqualTo(Money.of(60_000));
        assertThat(hbp.completionDateFor(Year.of(2026))).isEqualTo(LocalDate.parse("2027-10-01"));
    }
}
