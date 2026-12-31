package com.jagsits.financial.hst;

import static com.jagsits.financial.hst.HstTestUtils.YEAR_START;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * What the HST request's own constraints refuse, each on its field with its message, and what they let through: a
 * part within its whole, the months the year's split, the small supplier's day, the quick method's election days. A
 * request with a fact missing is refused for the fact alone: the constraints that read it stand aside.
 */
class HstValidationTest implements WithAssertions {

    private static final String NOT_NULL = "must not be null";
    private static final String WITHIN_SALES = "must not be more than sales, which includes it";
    private static final String WITHIN_REAL_PROPERTY = "must not be more than realPropertySales, which includes it";
    private static final String WITHIN_ASSOCIATED = "must not be more than associatedSupplies, which includes it";
    private static final String PERIOD_START = "must be the first day of one of the fiscal year's reporting periods";

    /** A quarterly filer's year, valid as it stands. */
    private static HstRequest.HstRequestBuilder year() {
        return HstRequest.builder().sales(Money.of(120_000));
    }

    private static Set<ValidationError> errors(HstRequest request) {
        try {
            HstTestUtils.NORMALIZER.normalize(request);
            return Set.of();
        } catch (InvalidRequestException e) {
            return e.getErrors();
        }
    }

    private static ValidationError error(String field, String message) {
        return ValidationError.of(field, message);
    }

    // The parts of sales

    @Test
    void realPropertySalesAreWithinSales() {
        assertThat(errors(year().realPropertySales(Money.of(120_000)).build())).isEmpty();
        assertThat(errors(year().realPropertySales(Money.of("120000.01")).build()))
                .containsExactly(error("realPropertySales", WITHIN_SALES));
    }

    @Test
    void realPropertyAndCapitalAssetSalesTogetherAreWithinSales() {
        var within = year().realPropertySales(Money.of(100_000)).capitalAssetSales(Money.of(20_000));
        assertThat(errors(within.build())).isEmpty();
        assertThat(errors(within.capitalAssetSales(Money.of("20000.01")).build()))
                .containsExactly(error(
                        "capitalAssetSales",
                        "with realPropertySales, must not be more than sales, which includes both"));
    }

    @Test
    void realPropertysPartsAreWithinIt() {
        var realProperty = year().realPropertySales(Money.of(50_000));
        assertThat(errors(realProperty
                        .capitalRealPropertySales(Money.of(50_000))
                        .realPropertySalesToRegistrants(Money.of(50_000))
                        .build()))
                .isEmpty();
        assertThat(errors(realProperty
                        .capitalRealPropertySales(Money.of("50000.01"))
                        .realPropertySalesToRegistrants(Money.ZERO)
                        .build()))
                .containsExactly(error("capitalRealPropertySales", WITHIN_REAL_PROPERTY));
        assertThat(errors(realProperty
                        .capitalRealPropertySales(Money.ZERO)
                        .realPropertySalesToRegistrants(Money.of("50000.01"))
                        .build()))
                .containsExactly(error("realPropertySalesToRegistrants", WITHIN_REAL_PROPERTY));
    }

    static Stream<Arguments> missingSalesParts() {
        return Stream.<Arguments>of(
                Arguments.of("sales", (UnaryOperator<HstRequest.HstRequestBuilder>) b -> b.sales(null)),
                Arguments.of("realPropertySales", (UnaryOperator<HstRequest.HstRequestBuilder>)
                        b -> b.realPropertySales(null)),
                Arguments.of("capitalAssetSales", (UnaryOperator<HstRequest.HstRequestBuilder>)
                        b -> b.capitalAssetSales(null)),
                Arguments.of("capitalRealPropertySales", (UnaryOperator<HstRequest.HstRequestBuilder>)
                        b -> b.capitalRealPropertySales(null)),
                Arguments.of("realPropertySalesToRegistrants", (UnaryOperator<HstRequest.HstRequestBuilder>)
                        b -> b.realPropertySalesToRegistrants(null)),
                Arguments.of("basicGrocerySales", (UnaryOperator<HstRequest.HstRequestBuilder>)
                        b -> b.basicGrocerySales(null)),
                Arguments.of("associatedSupplies", (UnaryOperator<HstRequest.HstRequestBuilder>)
                        b -> b.associatedSupplies(null)),
                Arguments.of("associatedCapitalAssetSales", (UnaryOperator<HstRequest.HstRequestBuilder>)
                        b -> b.associatedCapitalAssetSales(null)),
                Arguments.of("associatedRealPropertySales", (UnaryOperator<HstRequest.HstRequestBuilder>)
                        b -> b.associatedRealPropertySales(null)));
    }

    /**
     * An amount left null is refused as missing, alone: no constraint that compares it reports on it, and the election's
     * day, which isn't a reporting period's first, waits for the facts the periods are worked from.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("missingSalesParts")
    void aMissingAmountIsRefusedAlone(String field, UnaryOperator<HstRequest.HstRequestBuilder> without) {
        var request = year().realPropertySales(Money.of(10_000))
                .capitalRealPropertySales(Money.of(5_000))
                .realPropertySalesToRegistrants(Money.of(5_000))
                .capitalAssetSales(Money.of(10_000))
                .associatedSupplies(Money.of(10_000))
                .associatedCapitalAssetSales(Money.of(1_000))
                .associatedRealPropertySales(Money.of(1_000))
                .associatedSuppliesInCanada(Money.of(9_000));
        boolean periodsRead = Set.of(
                        "sales",
                        "basicGrocerySales",
                        "capitalRealPropertySales",
                        "realPropertySales",
                        "associatedSupplies")
                .contains(field);
        var refused = errors(without.apply(request)
                .fiscalYearStart(YEAR_START)
                .quickElectionDay(periodsRead ? LocalDate.parse("2026-02-01") : LocalDate.parse("2026-04-01"))
                .build());
        assertThat(refused).containsExactly(error(field, NOT_NULL));
    }

    // The associates' parts

    @Test
    void associatesPartsAreWithinTheirSupplies() {
        var associates = year().associatedSupplies(Money.of(10_000));
        assertThat(errors(associates
                        .associatedCapitalAssetSales(Money.of(6_000))
                        .associatedRealPropertySales(Money.of(4_000))
                        .associatedSuppliesInCanada(Money.of(10_000))
                        .build()))
                .isEmpty();
        assertThat(errors(associates
                        .associatedCapitalAssetSales(Money.of("10000.01"))
                        .associatedRealPropertySales(Money.ZERO)
                        .build()))
                .containsExactly(error("associatedCapitalAssetSales", WITHIN_ASSOCIATED));
        assertThat(errors(associates
                        .associatedCapitalAssetSales(Money.of(6_000))
                        .associatedRealPropertySales(Money.of("4000.01"))
                        .build()))
                .containsExactly(error(
                        "associatedRealPropertySales",
                        "with associatedCapitalAssetSales, must not be more than associatedSupplies, which includes"
                                + " both"));
    }

    @Test
    void associatesSuppliesInCanadaAreWithinTheirSuppliesReportedWithAnotherPart() {
        assertThat(errors(year().associatedSupplies(Money.of(10_000))
                        .associatedCapitalAssetSales(Money.of(10_001))
                        .associatedSuppliesInCanada(Money.of("10000.01"))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("associatedCapitalAssetSales", WITHIN_ASSOCIATED),
                        error("associatedSuppliesInCanada", WITHIN_ASSOCIATED));
    }

    // The goods rate's two figures

    @Test
    void theCostOfPropertyForSaleNeedsItsBasicThresholdSupplies() {
        var goods = year().businessType(HstRequest.BusinessType.GOODS_FOR_RESALE);
        assertThat(errors(goods.basicThresholdSupplies(Money.of(100_000)).build()))
                .isEmpty();
        assertThat(errors(goods.basicThresholdSupplies(null)
                        .costOfPropertyForSale(Money.of(50_000))
                        .build()))
                .containsExactly(error(
                        "basicThresholdSupplies",
                        "must be given with costOfPropertyForSale, of the same threshold period"));
        assertThat(errors(goods.basicThresholdSupplies(Money.of(100_000)).build()))
                .isEmpty();
    }

    @Test
    void basicThresholdSuppliesAreWithinLastYearsRevenueForAnElectionInEffect() {
        var inEffect = year().quickElectionDay(LocalDate.parse("2024-01-01"))
                .costOfPropertyForSale(Money.of(50_000))
                .priorRevenue(Money.of(150_000));
        assertThat(errors(inEffect.basicThresholdSupplies(Money.of(150_000)).build()))
                .isEmpty();
        assertThat(errors(inEffect.basicThresholdSupplies(Money.of("150000.01")).build()))
                .containsExactly(
                        error("basicThresholdSupplies", "must not be more than priorRevenue, which includes it"));
        // Another four quarters may be the threshold period of an election not yet in effect (s. 15(3)(a)).
        assertThat(errors(inEffect.quickElectionDay(null).build())).isEmpty();
        // No revenue given: nothing of the same period to compare.
        assertThat(errors(inEffect.quickElectionDay(LocalDate.parse("2024-01-01"))
                        .priorRevenue(null)
                        .build()))
                .isEmpty();
    }

    // Zero-emission vehicles

    @Test
    void aZeroEmissionVehicleIsAcquiredFrom2019To2033() {
        assertThat(errors(year().zeroEmissionPassengerVehicles(List.of(vehicle(2019), vehicle(2033)))
                        .build()))
                .isEmpty();
        String message =
                "must be from 2019 to 2033: a zero-emission vehicle is acquired after March 18, 2019 and before 2034";
        assertThat(errors(year().zeroEmissionPassengerVehicles(List.of(vehicle(2019), vehicle(2018), vehicle(2034)))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("zeroEmissionPassengerVehicles[1].year", message),
                        error("zeroEmissionPassengerVehicles[2].year", message));
    }

    @Test
    void aZeroEmissionVehicleWithoutItsYearIsRefusedForTheYearAlone() {
        assertThat(errors(year().zeroEmissionPassengerVehicles(Arrays.asList(
                                HstRequest.PassengerVehicle.builder()
                                        .cost(Money.of(60_000))
                                        .build(),
                                null))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("zeroEmissionPassengerVehicles[0].year", NOT_NULL),
                        error("zeroEmissionPassengerVehicles[1]", NOT_NULL));
    }

    @Test
    void aPassengerVehicleRequiresAYearFrom1991() {
        assertThat(errors(year().passengerVehicles(List.of(
                                vehicle(1990),
                                HstRequest.PassengerVehicle.builder()
                                        .cost(Money.of(60_000))
                                        .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("passengerVehicles[0].year", "must be greater than or equal to 1991"),
                        error("passengerVehicles[1].year", NOT_NULL));
    }

    private static HstRequest.PassengerVehicle vehicle(int year) {
        return HstRequest.PassengerVehicle.builder()
                .cost(Money.of(60_000))
                .year(Year.of(year))
                .build();
    }

    // The months

    /** Twelve months, each a twelfth of a year that gives every amount. */
    private static HstRequest.HstRequestBuilder yearByMonths() {
        var month = HstRequest.Month.builder()
                .sales(Money.of(10_000))
                .exports(Money.of(100))
                .basicGrocerySales(Money.of(200))
                .realPropertySales(Money.of(3_000))
                .realPropertySalesToRegistrants(Money.of(1_000))
                .capitalRealPropertySales(Money.of(2_000))
                .capitalAssetSales(Money.of(500))
                .taxableExpenses(Money.of(1_000))
                .mealsAndEntertainment(Money.of(50))
                .longHaulTruckDriverMeals(Money.of(20))
                .capitalPurchases(Money.of(300))
                .realPropertyPurchases(Money.of(400))
                .build();
        return HstRequest.builder()
                .sales(Money.of(120_000))
                .exports(Money.of(1_200))
                .basicGrocerySales(Money.of(2_400))
                .realPropertySales(Money.of(36_000))
                .realPropertySalesToRegistrants(Money.of(12_000))
                .capitalRealPropertySales(Money.of(24_000))
                .capitalAssetSales(Money.of(6_000))
                .taxableExpenses(Money.of(12_000))
                .mealsAndEntertainment(Money.of(600))
                .longHaulTruckDriverMeals(Money.of(240))
                .capitalPurchases(Money.of(3_600))
                .realPropertyPurchases(Money.of(4_800))
                .months(IntStream.range(0, 12).mapToObj(_ -> month).toList());
    }

    /** The year by months, month {@code index} (from 0) changed. */
    private static HstRequest withMonth(int index, UnaryOperator<HstRequest.Month.MonthBuilder> change) {
        return withMonths(Map.of(index, change));
    }

    /** The year by months, each month named (from 0) changed. */
    private static HstRequest withMonths(Map<Integer, UnaryOperator<HstRequest.Month.MonthBuilder>> changes) {
        var request = yearByMonths().build();
        var months = new ArrayList<>(request.getMonths());
        changes.forEach((index, change) ->
                months.set(index, change.apply(months.get(index).toBuilder()).build()));
        return request.withMonths(months);
    }

    @Test
    void aYearByItsTwelveMonthsIsValid() {
        assertThat(errors(yearByMonths().build())).isEmpty();
    }

    @Test
    void theMonthsAreTwelveOrNone() {
        var request = yearByMonths().build();
        assertThat(errors(request.withMonths(request.getMonths().subList(0, 11))))
                .containsExactly(error("months", "must be the year's twelve fiscal months, or none"));
    }

    static Stream<Arguments> flows() {
        return Stream.<Arguments>of(
                Arguments.of("sales", (UnaryOperator<HstRequest.HstRequestBuilder>) b -> b.sales(Money.of(120_001))),
                Arguments.of("exports", (UnaryOperator<HstRequest.HstRequestBuilder>) b -> b.exports(Money.of(1_201))),
                Arguments.of("basicGrocerySales", (UnaryOperator<HstRequest.HstRequestBuilder>)
                        b -> b.basicGrocerySales(Money.of(2_401))),
                Arguments.of("realPropertySales", (UnaryOperator<HstRequest.HstRequestBuilder>)
                        b -> b.realPropertySales(Money.of(36_001))),
                Arguments.of("realPropertySalesToRegistrants", (UnaryOperator<HstRequest.HstRequestBuilder>)
                        b -> b.realPropertySalesToRegistrants(Money.of(12_001))),
                Arguments.of("capitalRealPropertySales", (UnaryOperator<HstRequest.HstRequestBuilder>)
                        b -> b.capitalRealPropertySales(Money.of(24_001))),
                Arguments.of("capitalAssetSales", (UnaryOperator<HstRequest.HstRequestBuilder>)
                        b -> b.capitalAssetSales(Money.of(6_001))),
                Arguments.of("taxableExpenses", (UnaryOperator<HstRequest.HstRequestBuilder>)
                        b -> b.taxableExpenses(Money.of(12_001))),
                Arguments.of("mealsAndEntertainment", (UnaryOperator<HstRequest.HstRequestBuilder>)
                        b -> b.mealsAndEntertainment(Money.of(601))),
                Arguments.of("longHaulTruckDriverMeals", (UnaryOperator<HstRequest.HstRequestBuilder>)
                        b -> b.longHaulTruckDriverMeals(Money.of(241))),
                Arguments.of("capitalPurchases", (UnaryOperator<HstRequest.HstRequestBuilder>)
                        b -> b.capitalPurchases(Money.of(3_601))),
                Arguments.of("realPropertyPurchases", (UnaryOperator<HstRequest.HstRequestBuilder>)
                        b -> b.realPropertyPurchases(Money.of(4_801))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("flows")
    void eachMonthlyAmountAddsUpToTheYears(String flow, UnaryOperator<HstRequest.HstRequestBuilder> off) {
        assertThat(errors(off.apply(yearByMonths()).build()))
                .containsExactly(error("months", flow + " must add up to the year's " + flow));
    }

    /** Each amount still adds up to the year's: what the first month gains another gives up. */
    @Test
    void aMonthsRealPropertyPartsAreWithinItsRealPropertySales() {
        String message = "capitalRealPropertySales and realPropertySalesToRegistrants must be parts of the month's"
                + " realPropertySales";
        assertThat(errors(withMonths(Map.of(
                        0, m -> m.capitalRealPropertySales(Money.of("3000.01")),
                        1, m -> m.capitalRealPropertySales(Money.of("999.99"))))))
                .containsExactly(error("months", message));
        assertThat(errors(withMonths(Map.of(
                        0, m -> m.realPropertySalesToRegistrants(Money.of("3000.01")),
                        1, m -> m.realPropertySalesToRegistrants(Money.ZERO),
                        2, m -> m.realPropertySalesToRegistrants(Money.ZERO),
                        3, m -> m.realPropertySalesToRegistrants(Money.of("999.99"))))))
                .containsExactly(error("months", message));
        assertThat(errors(withMonths(Map.of(
                        0, m -> m.capitalRealPropertySales(Money.of(3_000)),
                        1, m -> m.capitalRealPropertySales(Money.of(1_000))))))
                .isEmpty();
    }

    /**
     * The first month sells $9,000 of real property and $1,000.01 of other capital assets on its $10,000 of sales, the
     * next two giving up what it gains.
     */
    @Test
    void aMonthsRealPropertyAndCapitalAssetSalesAreWithinItsSales() {
        UnaryOperator<HstRequest.Month.MonthBuilder> noRealProperty = m -> m.realPropertySales(Money.ZERO)
                .capitalRealPropertySales(Money.ZERO)
                .realPropertySalesToRegistrants(Money.ZERO);
        assertThat(errors(withMonths(Map.of(
                        0,
                        m -> m.realPropertySales(Money.of(9_000))
                                .capitalRealPropertySales(Money.of(6_000))
                                .realPropertySalesToRegistrants(Money.of(3_000))
                                .capitalAssetSales(Money.of("1000.01")),
                        1,
                        m -> noRealProperty.apply(m).capitalAssetSales(Money.ZERO),
                        2,
                        m -> noRealProperty.apply(m).capitalAssetSales(Money.of("499.99"))))))
                .containsExactly(
                        error("months", "realPropertySales and capitalAssetSales must be parts of the month's sales"));
    }

    @Test
    void theAssociatesSuppliesAreGivenForEveryMonthOrNone() {
        assertThat(errors(withMonth(4, m -> m.associatedSupplies(Money.of(1_000)))))
                .containsExactly(error("months", "associatedSupplies must be given for every month, or none"));
        var every = yearByMonths().build();
        assertThat(errors(every.withMonths(every.getMonths().stream()
                        .map(m -> m.toBuilder()
                                .associatedSupplies(Money.of(1_000))
                                .associatedSuppliesInCanada(Money.of(1_000))
                                .build())
                        .toList())))
                .isEmpty();
    }

    @Test
    void aMonthsAssociatesSuppliesInCanadaAreWithinItsAssociatesSupplies() {
        String message = "associatedSuppliesInCanada must be part of the month's associatedSupplies";
        var every = yearByMonths().build();
        assertThat(errors(every.withMonths(every.getMonths().stream()
                        .map(m -> m.toBuilder()
                                .associatedSupplies(Money.of(1_000))
                                .associatedSuppliesInCanada(Money.of("1000.01"))
                                .build())
                        .toList())))
                .containsExactly(error("months", message));
        // In Canada with no associates' supplies to be part of.
        assertThat(errors(withMonth(7, m -> m.associatedSuppliesInCanada(Money.of(1)))))
                .containsExactly(error("months", message));
    }

    @Test
    void aPassengerVehiclesFiscalMonthIsGivenWithTheMonthsAndOnlyWithThem() {
        var dated = HstRequest.PassengerVehicle.builder()
                .cost(Money.of(30_000))
                .year(Year.of(2026))
                .fiscalMonth(3)
                .build();
        var undated = dated.toBuilder().fiscalMonth(null).build();
        assertThat(errors(year().passengerVehicles(List.of(undated))
                        .zeroEmissionPassengerVehicles(List.of(undated))
                        .build()))
                .isEmpty();
        assertThat(errors(year().passengerVehicles(List.of(undated))
                        .zeroEmissionPassengerVehicles(List.of(dated))
                        .build()))
                .containsExactly(error("months", "a passenger vehicle's fiscalMonth is given only with the months"));
        assertThat(errors(yearByMonths()
                        .passengerVehicles(List.of(dated))
                        .zeroEmissionPassengerVehicles(List.of(dated))
                        .build()))
                .isEmpty();
        assertThat(errors(yearByMonths()
                        .passengerVehicles(List.of(undated))
                        .zeroEmissionPassengerVehicles(List.of(dated))
                        .build()))
                .containsExactly(error("months", "each passenger vehicle's fiscalMonth must be given with the months"));
    }

    @Test
    void aMissingMonthOrMonthlyAmountIsRefusedAlone() {
        var request = yearByMonths().build();
        var withNull = new ArrayList<>(request.getMonths());
        withNull.set(5, null);
        assertThat(errors(request.withMonths(withNull))).containsExactly(error("months[5]", NOT_NULL));
        assertThat(errors(withMonth(5, m -> m.sales(null)))).containsExactly(error("months[5].sales", NOT_NULL));
        assertThat(errors(withMonth(5, m -> m.realPropertySales(null))))
                .containsExactly(error("months[5].realPropertySales", NOT_NULL));
        assertThat(errors(withMonth(5, m -> m.capitalAssetSales(null))))
                .containsExactly(error("months[5].capitalAssetSales", NOT_NULL));
        assertThat(errors(withMonth(5, m -> m.capitalRealPropertySales(null))))
                .containsExactly(error("months[5].capitalRealPropertySales", NOT_NULL));
        assertThat(errors(withMonth(5, m -> m.realPropertySalesToRegistrants(null))))
                .containsExactly(error("months[5].realPropertySalesToRegistrants", NOT_NULL));
        assertThat(errors(request.withPassengerVehicles(Arrays.asList((HstRequest.PassengerVehicle) null))))
                .containsExactly(error("passengerVehicles[0]", NOT_NULL));
    }

    // The small supplier's quarters

    private static HstRequest smallSupplier(int fromQuarter, HstRequest.CalendarQuarter... quarters) {
        return year().smallSupplier(HstRequest.SmallSupplierQuarters.builder()
                        .fromYear(Year.of(2026))
                        .fromQuarter(fromQuarter)
                        .quarters(Arrays.asList(quarters))
                        .build())
                .build();
    }

    private static HstRequest.CalendarQuarter over(String day) {
        return HstRequest.CalendarQuarter.builder()
                .taxableSupplies(Money.of(30_000))
                .associatedSupplies(Money.of("0.01"))
                .overThresholdOn(LocalDate.parse(day))
                .build();
    }

    @Test
    void theDayTheLimitIsPassedIsADayOfItsCalendarQuarter() {
        String message = "must be a day of its calendar quarter";
        assertThat(errors(smallSupplier(1, over("2026-01-01"), over("2026-06-30"))))
                .isEmpty();
        assertThat(errors(smallSupplier(1, over("2025-12-31"), over("2026-07-01"))))
                .containsExactlyInAnyOrder(
                        error("smallSupplier.quarters[0].overThresholdOn", message),
                        error("smallSupplier.quarters[1].overThresholdOn", message));
        assertThat(errors(smallSupplier(4, over("2026-10-01"), over("2027-03-31"))))
                .isEmpty();
        assertThat(errors(smallSupplier(4, over("2026-09-30"), over("2027-04-01"))))
                .containsExactlyInAnyOrder(
                        error("smallSupplier.quarters[0].overThresholdOn", message),
                        error("smallSupplier.quarters[1].overThresholdOn", message));
    }

    @Test
    void theDayIsGivenOnlyForAQuarterOverTheLimit() {
        var atLimit = HstRequest.CalendarQuarter.builder()
                .taxableSupplies(Money.of(20_000))
                .associatedSupplies(Money.of(10_000))
                .overThresholdOn(LocalDate.parse("2026-02-01"))
                .build();
        assertThat(errors(smallSupplier(
                        1,
                        over("2026-02-01"),
                        atLimit.toBuilder().overThresholdOn(null).build())))
                .isEmpty();
        assertThat(errors(smallSupplier(1, atLimit)))
                .containsExactly(error(
                        "smallSupplier.quarters[0].overThresholdOn",
                        "must be left out: the quarter's taxable supplies, with the associates', aren't over the small"
                                + " supplier limit"));
    }

    @Test
    void smallSupplierQuartersWithAFactMissingAreRefusedForItAlone() {
        var day = over("2025-01-01");
        assertThat(errors(smallSupplier(0, day)))
                .containsExactly(error("smallSupplier.fromQuarter", "must be greater than or equal to 1"));
        assertThat(errors(smallSupplier(5, day)))
                .containsExactly(error("smallSupplier.fromQuarter", "must be less than or equal to 4"));
        assertThat(errors(year().smallSupplier(HstRequest.SmallSupplierQuarters.builder()
                                .fromQuarter(1)
                                .quarters(List.of(day))
                                .build())
                        .build()))
                .containsExactly(error("smallSupplier.fromYear", NOT_NULL));
        assertThat(errors(smallSupplier(1, (HstRequest.CalendarQuarter) null)))
                .containsExactly(error("smallSupplier.quarters[0]", NOT_NULL));
        var idle = HstRequest.CalendarQuarter.builder().overThresholdOn(LocalDate.parse("2026-02-01"));
        assertThat(errors(smallSupplier(
                        1,
                        idle.taxableSupplies(null)
                                .associatedSupplies(Money.ZERO)
                                .build())))
                .containsExactly(error("smallSupplier.quarters[0].taxableSupplies", NOT_NULL));
        assertThat(errors(smallSupplier(
                        1,
                        idle.taxableSupplies(Money.ZERO)
                                .associatedSupplies(null)
                                .build())))
                .containsExactly(error("smallSupplier.quarters[0].associatedSupplies", NOT_NULL));
    }

    // The quick method's election days

    /** A quarterly filer's dated year: its reporting periods begin January 1, April 1, July 1 and October 1. */
    private static HstRequest.HstRequestBuilder datedYear() {
        return year().fiscalYearStart(YEAR_START);
    }

    @Test
    void thresholdPeriodsNeedAnElectionInEffectAtTheYearsStart() {
        var period =
                HstRequest.ThresholdPeriod.builder().revenue(Money.of(100_000)).build();
        var tested = datedYear().electionThresholdPeriods(List.of(period));
        assertThat(errors(tested.quickElectionDay(LocalDate.parse("2025-12-31")).build()))
                .isEmpty();
        String message = "needs an election in effect at the year's start";
        assertThat(errors(tested.quickElectionDay(YEAR_START).build()))
                .containsExactly(error("electionThresholdPeriods", message));
        assertThat(errors(tested.quickElectionDay(null).build()))
                .containsExactly(error("electionThresholdPeriods", message));
    }

    @Test
    void aRevocationNeedsTheElectionsDayAndTheFiscalYear() {
        String message = "needs the election's day and the fiscal year's start";
        var revoked = year().quickRevocationDay(LocalDate.parse("2026-07-01"));
        assertThat(errors(
                        revoked.quickElectionDay(LocalDate.parse("2025-01-01")).build()))
                .containsExactly(error("quickRevocationDay", message));
        assertThat(errors(revoked.quickElectionDay(null)
                        .fiscalYearStart(YEAR_START)
                        .build()))
                .containsExactly(error("quickRevocationDay", message));
    }

    @Test
    void anElectionInTheYearTakesEffectOnAReportingPeriodsFirstDay() {
        for (String start : List.of("2026-01-01", "2026-04-01", "2026-07-01", "2026-10-01")) {
            assertThat(errors(
                            datedYear().quickElectionDay(LocalDate.parse(start)).build()))
                    .as(start)
                    .isEmpty();
        }
        assertThat(errors(datedYear()
                        .quickElectionDay(LocalDate.parse("2026-02-01"))
                        .build()))
                .containsExactly(error("quickElectionDay", PERIOD_START));
        // A monthly filer's periods are its fiscal months.
        assertThat(errors(datedYear()
                        .electedPeriod(HstComparison.Period.MONTHLY)
                        .quickElectionDay(LocalDate.parse("2026-02-01"))
                        .build()))
                .isEmpty();
        // One made before the year is in effect at its start, whatever its day.
        assertThat(errors(datedYear()
                        .quickElectionDay(LocalDate.parse("2025-02-17"))
                        .build()))
                .isEmpty();
    }

    @Test
    void aRevocationTakesEffectOnAReportingPeriodsFirstDayAYearAtLeastAfterTheElection() {
        var elected = datedYear().quickElectionDay(LocalDate.parse("2025-07-01"));
        assertThat(errors(elected.quickRevocationDay(LocalDate.parse("2026-07-01"))
                        .build()))
                .isEmpty();
        assertThat(errors(elected.quickRevocationDay(LocalDate.parse("2026-04-01"))
                        .build()))
                .containsExactly(error("quickRevocationDay", "must be at least a year after the election took effect"));
        assertThat(errors(elected.quickRevocationDay(LocalDate.parse("2026-08-01"))
                        .build()))
                .containsExactly(error("quickRevocationDay", PERIOD_START));
    }

    @Test
    void anElectionAndARevocationOffTheirPeriodsAreEachRefused() {
        assertThat(errors(datedYear()
                        .quickElectionDay(LocalDate.parse("2026-02-01"))
                        .quickRevocationDay(LocalDate.parse("2026-08-01"))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("quickElectionDay", PERIOD_START), error("quickRevocationDay", PERIOD_START));
        // The election's own day stands when only the revocation is off its period.
        assertThat(errors(datedYear()
                        .quickElectionDay(YEAR_START)
                        .quickRevocationDay(LocalDate.parse("2026-10-01"))
                        .build()))
                .containsExactly(error("quickRevocationDay", "must be at least a year after the election took effect"));
    }

    @Test
    void theElectionsDayWaitsForTheMonthsThePeriodsAreWorkedFrom() {
        var request = yearByMonths()
                .fiscalYearStart(YEAR_START)
                .quickElectionDay(LocalDate.parse("2026-02-01"))
                .build();
        assertThat(errors(request)).containsExactly(error("quickElectionDay", PERIOD_START));
        assertThat(errors(request.withMonths(request.getMonths().subList(0, 5))))
                .containsExactly(error("months", "must be the year's twelve fiscal months, or none"));
        var withNull = new ArrayList<>(request.getMonths());
        withNull.set(0, null);
        assertThat(errors(request.withMonths(withNull))).containsExactly(error("months[0]", NOT_NULL));
        for (var missing : List.<UnaryOperator<HstRequest.Month.MonthBuilder>>of(
                m -> m.sales(null), m -> m.basicGrocerySales(null), m -> m.capitalRealPropertySales(null))) {
            var months = new ArrayList<>(request.getMonths());
            months.set(0, missing.apply(months.get(0).toBuilder()).build());
            assertThat(errors(request.withMonths(months))).singleElement().satisfies(refused -> {
                assertThat(refused.field()).startsWith("months[0].");
                assertThat(refused.message()).isEqualTo(NOT_NULL);
            });
        }
    }

    // Before the fields are validated

    @Test
    void eachConstraintStandsAsideForARequestNotThere() {
        assertThat(new AssociatedPartsWithinSupplies.Validator().isValid(null, null))
                .isTrue();
        assertThat(new BasicThresholdSuppliesWithinRevenue.Validator().isValid(null, null))
                .isTrue();
        assertThat(new CostGivenWithBasicThresholdSupplies.Validator().isValid(null, null))
                .isTrue();
        assertThat(new MonthsAddUpToYear.Validator().isValid(null, null)).isTrue();
        assertThat(new OverThresholdOnlyOverLimit.Validator(HstTestUtils.RULES).isValid(null, null))
                .isTrue();
        assertThat(new OverThresholdWithinQuarter.Validator().isValid(null, null))
                .isTrue();
        assertThat(new QuickElectionDays.Validator(HstTestUtils.RULES).isValid(null, null))
                .isTrue();
        assertThat(new SalesPartsWithinSales.Validator().isValid(null, null)).isTrue();
        assertThat(new ZeroEmissionVehicleYears.Validator(HstTestUtils.RULES).isValid(null, null))
                .isTrue();
    }
}
