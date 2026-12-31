package com.jagsits.financial.hst;

import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TimeLimitsTestUtils;
import com.jagsits.financial.common.reference.PublishedTable;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * What the HST calculator is built from: its beans, each built here on its own (a shared fixture would answer for one
 * built wrong), the tables it reads and what it refuses of them, its rules for the request's validation, and the fiscal
 * calendar its periods are dated by.
 */
class HstRulesAndTablesTest implements WithAssertions {

    private static final HstRequest YEAR = HstRequest.builder()
            .sales(Money.of(120_000))
            .quickMethodElected(false)
            .build();

    // The beans

    @Test
    void theConfigurationBuildsTheCalculatorItsRulesAndItsTool() {
        var reference = ReferenceDataTestUtils.of();
        var config = new HstBeanConfig();
        var ontario = new OntarioHstBeanConfig().ontarioHst(reference);
        assertThat(ontario.province()).isEqualTo(Province.ON);
        assertThat(ontario.name()).isEqualTo("HST");
        assertThat(ontario.tables().getRate()).isEqualTo(Rate.of("0.13"));

        var calculator = config.hstCalculator(reference, List.of(ontario), TimeLimitsTestUtils.of(), "built");
        var comparison = calculator.compare(YEAR);
        assertThat(comparison.engine().version()).isEqualTo("built");
        assertThat(comparison.regular().netTax()).isEqualTo(Money.of(15_600));

        var rules = config.hstRules(reference);
        assertThat(rules.smallSupplierLimit()).isEqualTo(Money.of(30_000));
        assertThat(rules.zeroEmissionVehicleFirstYear()).isEqualTo(Year.of(2019));
        assertThat(rules.zeroEmissionVehicleLastYear()).isEqualTo(Year.of(2033));

        var normalizer = config.hstNormalizer(ValidatorTestUtils.of(
                Map.of(
                        OverThresholdOnlyOverLimit.Validator.class,
                        () -> new OverThresholdOnlyOverLimit.Validator(rules),
                        QuickElectionDays.Validator.class,
                        () -> new QuickElectionDays.Validator(rules),
                        ZeroEmissionVehicleYears.Validator.class,
                        () -> new ZeroEmissionVehicleYears.Validator(rules)),
                calculator));
        assertThat(normalizer.normalize(YEAR)).isSameAs(YEAR);

        assertThat(config.salesTaxNames(List.of(ontario)).byProvince()).containsExactly(Map.entry(Province.ON, "HST"));

        var tool = config.hstTool(calculator, normalizer);
        assertThat(tool.name()).isEqualTo("hst");
        assertThat(tool.calculator()).isSameAs(calculator);
        assertThat(tool.run().apply(YEAR).regular().netTax()).isEqualTo(Money.of(15_600));
    }

    /** A province's quick method gives a remittance rate for every kind of business, checked as it's read. */
    @Test
    void aProvinceWithoutARateForEveryKindOfBusinessIsRefused() {
        var ontario = HstTestUtils.ONTARIO.tables();
        var quick = ontario.getQuickMethod();
        var servicesOnly = HstTables.builder()
                .rate(ontario.getRate())
                .simplifiedMethod(ontario.getSimplifiedMethod())
                .mealsAndEntertainmentRecaptureShare(ontario.getMealsAndEntertainmentRecaptureShare())
                .longHaulTruckDriverMealsRecaptureShare(ontario.getLongHaulTruckDriverMealsRecaptureShare())
                .quickMethod(HstTables.QuickMethod.builder()
                        .maximumAnnualSupplies(quick.getMaximumAnnualSupplies())
                        .creditRate(quick.getCreditRate())
                        .creditOnFirst(quick.getCreditOnFirst())
                        .goodsForResaleMinimumShare(quick.getGoodsForResaleMinimumShare())
                        .rates(Map.of(HstRequest.BusinessType.SERVICES, Rate.of("0.088")))
                        .build())
                .build();
        var province = new ProvincialHst() {
            @Override
            public Province province() {
                return Province.ON;
            }

            @Override
            public String name() {
                return "HST";
            }

            @Override
            public TablesUsed tablesUsed() {
                return TablesUsed.NONE;
            }

            @Override
            public HstTables tables() {
                return servicesOnly;
            }
        };

        assertThatThrownBy(() -> new HstBeanConfig()
                        .hstCalculator(
                                ReferenceDataTestUtils.of(), List.of(province), TimeLimitsTestUtils.of(), "test"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("The quick method has no rate for [GOODS_FOR_RESALE]");
        ontario.getQuickMethod().check();
    }

    // The tables read

    /** A year's tables are the province's rates, the reporting rules and the passenger vehicles' limits. */
    @Test
    void theCalculatorReadsItsProvincesTablesTheReportingRulesAndTheVehicleLimits() {
        assertThat(HstTestUtils.calculator().tablesUsed(Year.of(2026)).read())
                .extracting(PublishedTable::type, PublishedTable::jurisdiction)
                .containsExactlyInAnyOrder(
                        tuple(ReferenceTable.Type.HST, Province.ON),
                        tuple(ReferenceTable.Type.HST_REPORTING, Jurisdiction.FEDERAL),
                        tuple(ReferenceTable.Type.PASSENGER_VEHICLE_LIMITS, Jurisdiction.FEDERAL));
    }

    /** A request's tables are those it reads: the vehicles' limits with a vehicle, the holidays with a fiscal year. */
    @Test
    void aRequestsTablesAreThoseItReads() {
        assertThat(HstTestUtils.compare(YEAR).engine().tablesUsed().read())
                .extracting(PublishedTable::type)
                .containsExactlyInAnyOrder(ReferenceTable.Type.HST, ReferenceTable.Type.HST_REPORTING);
        var withVehicle = YEAR.toBuilder()
                .passengerVehicles(List.of(HstRequest.PassengerVehicle.builder()
                        .cost(Money.of(30_000))
                        .year(Year.of(2025))
                        .build()))
                .build();
        assertThat(HstTestUtils.compare(withVehicle).engine().tablesUsed().read())
                .extracting(PublishedTable::type)
                .containsExactlyInAnyOrder(
                        ReferenceTable.Type.HST,
                        ReferenceTable.Type.HST_REPORTING,
                        ReferenceTable.Type.PASSENGER_VEHICLE_LIMITS);
        var dated = YEAR.withFiscalYearStart(LocalDate.parse("2026-01-01"));
        assertThat(HstTestUtils.compare(dated).engine().tablesUsed().read())
                .extracting(PublishedTable::type)
                .contains(ReferenceTable.Type.HST, ReferenceTable.Type.HST_REPORTING)
                .hasSizeGreaterThan(2);
    }

    /**
     * A vehicle's limit is the last from a date in its year or before (Income Tax Regulations s. 7307(1)(b)): none
     * before the first.
     */
    @Test
    void aPassengerVehicleTakesTheLastLimitFromItsYearOrBefore() {
        var limits = PassengerVehicleLimits.builder()
                .capitalCostLimits(List.of(limit("1989-09-01", 24_000), limit("1997-01-01", 25_000)))
                .zeroEmissionCapitalCostLimits(List.of(limit("2019-03-19", 55_000)))
                .zeroEmissionVehicleLastYear(Year.of(2033))
                .build();

        assertThat(limits.limit(Year.of(1989))).isEqualTo(Money.of(24_000));
        assertThat(limits.limit(Year.of(1996))).isEqualTo(Money.of(24_000));
        assertThat(limits.limit(Year.of(1997))).isEqualTo(Money.of(25_000));
        assertThat(limits.zeroEmissionLimit(Year.of(2019))).isEqualTo(Money.of(55_000));
        assertThatThrownBy(() -> limits.limit(Year.of(1988)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("No capital cost limit for a vehicle acquired in 1988");
    }

    private static PassengerVehicleLimits.Limit limit(String from, int amount) {
        return PassengerVehicleLimits.Limit.builder()
                .from(LocalDate.parse(from))
                .amount(Money.of(amount))
                .build();
    }

    /** The reporting periods end with one of no threshold (ETA s. 245(2)(b)): a file without it sets no period. */
    @Test
    void theReportingPeriodsEndWithOneOfNoThreshold() {
        var bounded = HstTables.Reporting.builder()
                .reportingPeriods(List.of(HstTables.Period.builder()
                        .upTo(Money.of(1_500_000))
                        .period(HstComparison.Period.QUARTERLY)
                        .elections(List.of())
                        .build()))
                .build();

        assertThat(bounded.getPeriod(Money.of(1_500_000).toWorking()).getPeriod())
                .isEqualTo(HstComparison.Period.QUARTERLY);
        assertThatThrownBy(() -> bounded.getPeriod(Money.of("1500000.01").toWorking()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("The last reporting period must have no upTo");
    }

    // The rules the request's validation reads

    @Test
    void theReportingPeriodsFirstDaysAreTheDatedYearsPeriods() {
        assertThat(HstTestUtils.RULES.reportingPeriodStarts(YEAR)).isEmpty();
        var dated = YEAR.withFiscalYearStart(LocalDate.parse("2026-02-01"));
        assertThat(HstTestUtils.RULES.reportingPeriodStarts(dated))
                .containsExactly(
                        LocalDate.parse("2026-02-01"),
                        LocalDate.parse("2026-05-01"),
                        LocalDate.parse("2026-08-01"),
                        LocalDate.parse("2026-11-01"));
        assertThat(HstTestUtils.RULES.reportingPeriodStarts(dated.toBuilder()
                        .priorPeriod(HstComparison.Period.ANNUAL)
                        .build()))
                .containsExactly(LocalDate.parse("2026-02-01"));
    }

    // The fiscal calendar (ETA s. 243)

    /**
     * Each fiscal month begins the year's first day so many months on, the month's last day where it has no such day:
     * from January 31, the second begins February 28 and the first quarter ends April 29.
     */
    @Test
    void aFiscalMonthBeginsTheYearsFirstDaySoManyMonthsOn() {
        var calendar =
                FiscalCalendar.builder().start(LocalDate.parse("2026-01-31")).build();

        assertThat(calendar.monthStart(1)).isEqualTo(LocalDate.parse("2026-02-28"));
        assertThat(calendar.monthOf(LocalDate.parse("2026-02-27"))).isZero();
        assertThat(calendar.monthOf(LocalDate.parse("2026-02-28"))).isEqualTo(1);
        assertThat(calendar.quarterStart(2)).isEqualTo(LocalDate.parse("2026-04-30"));
        assertThat(calendar.quarterEnd(1)).isEqualTo(LocalDate.parse("2026-04-29"));
        assertThat(calendar.quarterStart(0)).isEqualTo(LocalDate.parse("2025-10-31"));
        assertThat(calendar.end()).isEqualTo(LocalDate.parse("2027-01-30"));
        assertThat(calendar.days(1, 4)).isEqualTo(365);
        assertThat(calendar.days(1, 1)).isEqualTo(89);
    }
}
