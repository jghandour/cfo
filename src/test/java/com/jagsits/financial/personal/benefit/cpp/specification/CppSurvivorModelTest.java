package com.jagsits.financial.personal.benefit.cpp.specification;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The model's survivor's pension worked by hand from the Act, the model alone. Alex is the contributor, their pension
 * Service Canada's estimate of $14,400 a year (so a base portion of $1,200.00 a month in the as-of year's dollars,
 * wages level), and Sam the survivor.
 */
class CppSurvivorModelTest implements WithAssertions {

    private static final BigDecimal ESTIMATE = new BigDecimal("14400");

    /** Alex, born 1950-01-15, in pay from 2014-01, the estimate in {@code asOf}'s dollars, prices as given. */
    private static CppModel.Case alex(Year asOf, CppModel.Growth prices) {
        return CppModel.Case.builder()
                .birthDate(LocalDate.parse("1950-01-15"))
                .earnings(Map.of())
                .inflationRate(BigDecimal.ZERO)
                .pricePath(prices)
                .asOfYear(asOf)
                .serviceCanada(ESTIMATE)
                .build();
    }

    private static List<CppModel.SurvivorPayment> paid(
            CppModel.Case c, String died, CppModel.Survivor sam, String until) {
        return CppModel.survivorPension(
                c,
                CppModel.Wages.of(c),
                LocalDate.parse(died),
                YearMonth.parse("2014-01"),
                sam,
                YearMonth.parse(until));
    }

    private static BigDecimal in(List<CppModel.SurvivorPayment> payments, String month) {
        return payments.stream()
                .filter(p -> p.month().equals(YearMonth.parse(month)))
                .findFirst()
                .orElseThrow()
                .monthly();
    }

    /**
     * s. 44(1)(d)(i)(B)(III), 72(a)(ii): Alex dies 2016-03-10; Sam, born 1985-06-20, is 30 (s. 2(2): 35 is reached in
     * 2020-07) with no children. Disabled from 2016-08, Sam became a survivor who is disabled in August: nothing for
     * August, paid from September. s. 58(1)(a): the flat rate and 37.5% of $1,200.00, $450.00, unreduced while disabled
     * ((ii)'s "unless he is disabled"), the 2016 portion unadjusted (s. 58(3): the death's year). Disabled from
     * 2016-01, before the death, Sam became a survivor who is disabled in March, the death's month: paid from April.
     * Disabled in 2016-08 alone, then again from 2016-10: nothing for August (s. 72's commencement is September's),
     * nothing for September (not disabled, (III)), and October, the pension having commenced, paid in the spell's first
     * month: ceasing to be disabled in September, 166 months short of 45 (reached in 2030-07), (iv) takes 166/120 of
     * the 37.5%, all of it, so the flat rate alone.
     */
    @Test
    void aSurvivorDisabledBefore2019IsPaidFromTheMonthAfterTheyBecameDisabled() {
        var c = alex(Year.of(2016), CppModel.Growth.constant(BigDecimal.ZERO));
        BigDecimal flat = CppModel.Planner.flatRate(c, Year.of(2016));
        var sam = CppModel.Survivor.builder().birthDate(LocalDate.parse("1985-06-20"));

        var afterDeath = paid(
                c,
                "2016-03-10",
                sam.disabled(List.of(new CppModel.Months(YearMonth.parse("2016-08"), null)))
                        .build(),
                "2016-12");
        assertThat(in(afterDeath, "2016-07")).isEqualByComparingTo("0");
        assertThat(in(afterDeath, "2016-08")).isEqualByComparingTo("0");
        assertThat(in(afterDeath, "2016-09")).isEqualByComparingTo(flat.add(new BigDecimal("450.00")));

        var beforeDeath = paid(
                c,
                "2016-03-10",
                sam.disabled(List.of(new CppModel.Months(YearMonth.parse("2016-01"), null)))
                        .build(),
                "2016-12");
        assertThat(in(beforeDeath, "2016-04")).isEqualByComparingTo(flat.add(new BigDecimal("450.00")));

        var twoSpells = paid(
                c,
                "2016-03-10",
                sam.disabled(List.of(
                                new CppModel.Months(YearMonth.parse("2016-08"), YearMonth.parse("2016-08")),
                                new CppModel.Months(YearMonth.parse("2016-10"), null)))
                        .build(),
                "2016-12");
        assertThat(in(twoSpells, "2016-08")).isEqualByComparingTo("0");
        assertThat(in(twoSpells, "2016-09")).isEqualByComparingTo("0");
        assertThat(in(twoSpells, "2016-10")).isEqualByComparingTo(flat);
    }

    /**
     * s. 58(9) with s. 44(1)(d): the month after the first the criteria are met. After 2018, a December death's is the
     * next January. Before 2019, Sam over 35 at a death in 2016-03 meets (B)(I) then: April. Under 35 with no children,
     * disabled from 2016-12: January 2017. Under 35, never disabled: (ii) is met in January 2019, so February. Born
     * 1950-11-20 and 34 at a death in 1985-06, never disabled: 65 is reached in 2015-12 (s. 2(2)), so January 2016.
     */
    @Test
    void aSurvivorFirstQualifiesTheMonthAfterTheCriteriaAreFirstMet() {
        var under35 = CppModel.Survivor.builder().birthDate(LocalDate.parse("1985-06-20"));
        assertThat(CppModel.firstQualified(under35.build(), YearMonth.parse("2024-12")))
                .isEqualTo(YearMonth.parse("2025-01"));
        assertThat(CppModel.firstQualified(
                        CppModel.Survivor.builder()
                                .birthDate(LocalDate.parse("1970-06-20"))
                                .build(),
                        YearMonth.parse("2016-03")))
                .isEqualTo(YearMonth.parse("2016-04"));
        assertThat(CppModel.firstQualified(
                        under35.disabled(List.of(new CppModel.Months(YearMonth.parse("2016-12"), null)))
                                .build(),
                        YearMonth.parse("2016-03")))
                .isEqualTo(YearMonth.parse("2017-01"));
        assertThat(CppModel.firstQualified(under35.disabled(List.of()).build(), YearMonth.parse("2016-03")))
                .isEqualTo(YearMonth.parse("2019-02"));
        assertThat(CppModel.firstQualified(
                        CppModel.Survivor.builder()
                                .birthDate(LocalDate.parse("1950-11-20"))
                                .build(),
                        YearMonth.parse("1985-06")))
                .isEqualTo(YearMonth.parse("2016-01"));
    }

    /**
     * s. 58(2)(a)(i)(B)(II), (9): Alex dies 2024-12-10, the estimate in 2025's dollars (asOf 2025). Sam, born
     * 1962-02-05, has their own pension from 2022-03, all base, $1,200.00 as given in 2025's dollars. Sam first
     * qualifies in January 2025, so the ceiling is 2025's: 25% × 1/12 × MPEA 2025 ((61,600 + 64,900 + 66,600 + 68,500 +
     * 71,300) / 5 = 66,580) = $1,387.083…, unadjusted in its own year. In January 2025, under 65: C = 37.5% × 1,200 =
     * 450; D = lesser of 40% × 450 = 180 and 40% × 1,200 = 480: 180; C − D = 270, against the room under the ceiling,
     * 1,387.083… − 1,200 = 187.083…: the flat rate and $187.08. (With the death's year, 2024's MPEA of 64,060 gives
     * $1,334.58, raised by 2025's 1.027 to $1,370.62, and $170.62.)
     */
    @Test
    void aDecemberDeathTakesTheCeilingOfTheYearAfter() {
        var c = alex(Year.of(2025), CppModel.Growth.constant(BigDecimal.ZERO));
        var sam = CppModel.Survivor.builder()
                .birthDate(LocalDate.parse("1962-02-05"))
                .own(CppModel.OwnPension.builder()
                        .firstPayment(YearMonth.parse("2022-03"))
                        .indexedFrom(Year.of(2025))
                        .base(new BigDecimal("1200.00"))
                        .first(BigDecimal.ZERO)
                        .second(BigDecimal.ZERO)
                        .build())
                .build();
        var payments = paid(c, "2024-12-10", sam, "2025-02");
        assertThat(in(payments, "2025-01"))
                .isEqualByComparingTo(
                        CppModel.Planner.flatRate(c, Year.of(2025)).add(new BigDecimal("187.08")));
    }

    /**
     * s. 58(2)(c), 45(2), Regulations s. 62: Alex dies 2020-03-10, the estimate in 2020's dollars. Sam, born
     * 1957-01-05, has their own pension from 2020-01, all base, $800.00 in 2020. Sam reaches 65 in 2022-02 (s. 2(2)),
     * where the survivor's pension is worked out afresh. The ratios are 2021's 1.010 and 2022's 1.027 (CppLaw). Own
     * base: $808.00, then 808 × 1.027 = $829.82. The ceiling, 2020's (qualified 2020-04, the own pension 2020): MPEA
     * (54,900 + 55,300 + 55,900 + 57,400 + 58,700) / 5 = 56,440, 25% × 1/12 of it $1,175.833…, then $1,187.59, then
     * 1,187.59 × 1.027 = $1,219.65. A = 60% of the base portion raised to 2022 (s. 58(3): 1,200 × 1.010 × 1.027 =
     * $1,244.72), $746.83; B = lesser of 40% × 746.83 = 298.732 and 40% × 829.82 = 331.928; A − B = 448.098, against
     * the room 1,219.65 − 829.82 = $389.83: $389.83 (unrounded over the span, 829.816 and 1,219.657: $389.84).
     */
    @Test
    void theOwnBaseAndTheCeilingAreAdjustedYearByYear() {
        var c = alex(Year.of(2020), CppModel.Growth.constant(BigDecimal.ZERO));
        var sam = CppModel.Survivor.builder()
                .birthDate(LocalDate.parse("1957-01-05"))
                .own(CppModel.OwnPension.builder()
                        .firstPayment(YearMonth.parse("2020-01"))
                        .indexedFrom(Year.of(2020))
                        .base(new BigDecimal("800.00"))
                        .first(BigDecimal.ZERO)
                        .second(BigDecimal.ZERO)
                        .build())
                .build();
        var payments = paid(c, "2020-03-10", sam, "2022-02");
        assertThat(in(payments, "2022-02")).isEqualByComparingTo("389.83");
    }

    /**
     * Sam, born 1966-03-10, reaches 60 in 2026-04 (s. 2(2)) and takes their own pension then, all base, $800.00; Alex
     * dies 2026-05-12, the estimate in 2026's dollars.
     */
    private static CppModel.Survivor.SurvivorBuilder sam() {
        return CppModel.Survivor.builder()
                .birthDate(LocalDate.parse("1966-03-10"))
                .own(CppModel.OwnPension.builder()
                        .firstPayment(YearMonth.parse("2026-04"))
                        .indexedFrom(Year.of(2026))
                        .base(new BigDecimal("800.00"))
                        .first(BigDecimal.ZERO)
                        .second(BigDecimal.ZERO)
                        .build());
    }

    /**
     * s. 58(2)(a)(i)(A), 59.2: from June 2026, under 65, s. 58(2)(a) gives the flat rate and C − D: C = 37.5% × 1,200 =
     * 450, D = lesser of 40% × 450 = 180 and 40% × 800 = 320: $270.00 (2026's ceiling, 25% × 1/12 × MPEA 2026 of
     * 69,180 = $1,441.25, leaves 641.25 of room). A post-retirement disability benefit payable from 2026-08 to 2026-10,
     * 2026's $610.46 against 2026's flat rate of $238.17, takes the flat rate's place in its months: $372.29 more, so
     * $880.46; before and after, $508.17.
     */
    @Test
    void aPostRetirementDisabilityBenefitTakesTheFlatRatesPlaceInItsMonths() {
        var c = alex(Year.of(2026), CppModel.Growth.constant(BigDecimal.ZERO));
        assertThat(CppModel.Planner.flatRate(c, Year.of(2026))).isEqualByComparingTo("238.17");
        assertThat(CppModel.Planner.postRetirementDisabilityBenefit(c, Year.of(2026)))
                .isEqualByComparingTo("610.46");
        var payments = paid(
                c,
                "2026-05-12",
                sam().postRetirementDisabilityBenefits(
                                List.of(new CppModel.Months(YearMonth.parse("2026-08"), YearMonth.parse("2026-10"))))
                        .build(),
                "2026-12");
        assertThat(in(payments, "2026-06")).isEqualByComparingTo("508.17");
        assertThat(in(payments, "2026-07")).isEqualByComparingTo("508.17");
        assertThat(in(payments, "2026-08")).isEqualByComparingTo("880.46");
        assertThat(in(payments, "2026-10")).isEqualByComparingTo("880.46");
        assertThat(in(payments, "2026-11")).isEqualByComparingTo("508.17");
    }

    private static CppModel.SurvivorPayment at(List<CppModel.SurvivorPayment> payments, String month) {
        return payments.stream()
                .filter(p -> p.month().equals(YearMonth.parse(month)))
                .findFirst()
                .orElseThrow();
    }

    private static CppModel.Survivor withOwn(String base, BigDecimal factor) {
        var built = sam().build();
        var own = Objects.requireNonNull(built.own());
        return built.toBuilder()
                .own(own.toBuilder()
                        .base(new BigDecimal(base))
                        .adjustmentFactor(factor)
                        .build())
                .build();
    }

    /**
     * s. 46(5), Regulations s. 78.3: Sam's own pension from 2026-04 is 60 months early, F = 1 − 60 × 0.006 = 0.64, so
     * $512.00 until the survivor's pension is reduced. From June 2026, s. 58(1)(a.1) would give the flat rate and
     * $450.00, $688.17; s. 58(2)(a) gives $508.17 (aPostRetirementDisabilityBenefitTakesTheFlatRatesPlaceInItsMonths):
     * R = $180.00. In 2026 the ratio of 2026's index to itself is 1, so F applies to 800 − 180 and not to 180: 620 ×
     * 0.64 + 180 = $576.80. From April 2031 (65, s. 2(2); prices level after 2026), s. 58(1)(b) gives 60% × 1,200 =
     * $720.00 and (c) A − B = 720 − lesser of 288 and 320 = $432.00, under the room 641.25: R = $288.00, and 512 × 0.64
     * + 288 = $615.68. March 2031 is as 2026.
     */
    @Test
    void theFactorSparesTheReductionAcross65() {
        var c = alex(Year.of(2026), CppModel.Growth.constant(BigDecimal.ZERO));
        var payments = paid(c, "2026-05-12", sam().build(), "2031-04");
        assertThat(at(payments, "2026-06"))
                .isEqualTo(new CppModel.SurvivorPayment(
                        YearMonth.parse("2026-06"),
                        new BigDecimal("508.17"),
                        new BigDecimal("0.00"),
                        new BigDecimal("180.00"),
                        new BigDecimal("576.80")));
        assertThat(at(payments, "2031-03").retirementPension()).isEqualByComparingTo("592.37");
        assertThat(at(payments, "2031-04"))
                .isEqualTo(new CppModel.SurvivorPayment(
                        YearMonth.parse("2031-04"),
                        new BigDecimal("443.66"),
                        new BigDecimal("0.00"),
                        new BigDecimal("295.78"),
                        new BigDecimal("632.30")));
    }

    /**
     * s. 46(5)(b), 45(2): with 2027's published ratio 1.027, January 2027's survivor's pension is 508.17 × 1.027 =
     * $521.89 and s. 58(1)'s 688.17 × 1.027 = $706.75: R = $184.86. Times 2026's index over 2027's, unrounded, R' =
     * 184.86 / 1.027 = $180.00, so the basic amount is $576.80 in 2026's dollars as before, adjusted to 2027: 576.80 ×
     * 1.027 = 592.3736, $592.37.
     */
    @Test
    void theReductionIsTakenBackToTheYearThePensionCommenced() {
        var c = alex(Year.of(2026), CppModel.Growth.constant(BigDecimal.ZERO));
        var january = at(paid(c, "2026-05-12", sam().build(), "2027-01"), "2027-01");
        assertThat(january.monthly()).isEqualByComparingTo("521.89");
        assertThat(january.reduction()).isEqualByComparingTo("184.86");
        assertThat(january.retirementPension()).isEqualByComparingTo("592.37");
    }

    /**
     * s. 46(5) with a factor given: below the start's, 0.58, (800 − 180) × 0.58 + 180 = $539.60; upward, 1.084, the
     * factor isn't downward and applies to the whole: 800 × 1.084 = $867.20.
     */
    @Test
    void aGivenFactorAppliesAsTheStartsWould() {
        var c = alex(Year.of(2026), CppModel.Growth.constant(BigDecimal.ZERO));
        assertThat(at(paid(c, "2026-05-12", withOwn("800.00", new BigDecimal("0.58")), "2026-06"), "2026-06")
                        .retirementPension())
                .isEqualByComparingTo("539.60");
        assertThat(at(paid(c, "2026-05-12", withOwn("800.00", new BigDecimal("1.084")), "2026-06"), "2026-06")
                        .retirementPension())
                .isEqualByComparingTo("867.20");
    }

    /**
     * s. 46(5) where the survivor's pension is cut to the flat rate, then to nil: Sam's own base $1,500.00 passes the
     * ceiling of $1,441.25, so under 65 s. 58(2)(a) leaves the flat rate alone, $238.17, against $688.17: R = $450.00,
     * own (1,500 − 450) × 0.64 + 450 = $1,122.00. From 65, (c) gives nil against s. 58(1)(b)'s $720.00: R = $720.00,
     * own (1,500 − 720) × 0.64 + 720 = $1,219.20, the reduction taken in a month the survivor's pension pays nothing.
     */
    @Test
    void aSurvivorsPensionBroughtToNilIsReducedByItsWhole() {
        var c = alex(Year.of(2026), CppModel.Growth.constant(BigDecimal.ZERO));
        var payments = paid(c, "2026-05-12", withOwn("1500.00", null), "2031-04");
        assertThat(at(payments, "2026-06").monthly()).isEqualByComparingTo("238.17");
        assertThat(at(payments, "2026-06").reduction()).isEqualByComparingTo("450.00");
        assertThat(at(payments, "2026-06").retirementPension()).isEqualByComparingTo("1122.00");
        assertThat(at(payments, "2031-04").monthly()).isEqualByComparingTo("0");
        assertThat(at(payments, "2031-04").reduction()).isEqualByComparingTo("739.44");
        assertThat(at(payments, "2031-04").retirementPension()).isEqualByComparingTo("1252.12");
    }

    /**
     * s. 46(5) beside a post-retirement disability benefit: in its months s. 58(2) gives $880.46 against s. 58(1)'s
     * $688.17, so the survivor's pension isn't reduced from its full amount and Sam's own pension is $512.00; outside
     * them, $576.80.
     */
    @Test
    void aDisabilityBenefitPastTheCutLeavesNoReduction() {
        var c = alex(Year.of(2026), CppModel.Growth.constant(BigDecimal.ZERO));
        var payments = paid(
                c,
                "2026-05-12",
                sam().postRetirementDisabilityBenefits(
                                List.of(new CppModel.Months(YearMonth.parse("2026-08"), YearMonth.parse("2026-10"))))
                        .build(),
                "2026-12");
        assertThat(at(payments, "2026-08").reduction()).isEqualByComparingTo("0");
        assertThat(at(payments, "2026-08").retirementPension()).isEqualByComparingTo("512.00");
        assertThat(at(payments, "2026-11").retirementPension()).isEqualByComparingTo("576.80");
    }

    /**
     * s. 46(4), (5), 58(2)(a), 55.2(9): Sam's own base is $1,200.00 from 2026-04, F1 = 0.64. From June 2026 s. 58(2)(a)
     * gives the flat rate and the lesser of C − D = 450 − lesser of 180 and 480 = 270 and the room 1,441.25 − 1,200 =
     * 241.25: $479.42 against $688.17, R = $208.75, own (1,200 − 208.75) × 0.64 + 208.75 = $843.15. A division in
     * 2026-08 raises the base to $1,500.00 from 2026-09: F2 for a start in 2026-09, 55 months early, is 1 − 55 × 0.006
     * = 0.67, so s. 46(4)'s factor is (0.64 × 1,200 + 0.67 × 300) / 1,500 = 969 / 1,500 = 0.646. The new base passes
     * the ceiling: no room, the flat rate alone, $238.17, R = $450.00, own (1,500 − 450) × 0.646 + 450 = $1,128.30.
     */
    @Test
    void aReworkThatRaisesThePensionCombinesAndAdjustsAsItStands() {
        var c = alex(Year.of(2026), CppModel.Growth.constant(BigDecimal.ZERO));
        var start = withOwn("1200.00", null);
        var sam = start.toBuilder()
                .own(Objects.requireNonNull(start.own()).toBuilder()
                        .reworked(List.of(new CppModel.Rework(
                                YearMonth.parse("2026-09"),
                                new BigDecimal("1500.00"),
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                new BigDecimal("0.646"))))
                        .build())
                .build();
        var payments = paid(c, "2026-05-12", sam, "2026-12");
        assertThat(at(payments, "2026-08"))
                .isEqualTo(new CppModel.SurvivorPayment(
                        YearMonth.parse("2026-08"),
                        new BigDecimal("479.42"),
                        new BigDecimal("0.00"),
                        new BigDecimal("208.75"),
                        new BigDecimal("843.15")));
        assertThat(at(payments, "2026-09"))
                .isEqualTo(new CppModel.SurvivorPayment(
                        YearMonth.parse("2026-09"),
                        new BigDecimal("238.17"),
                        new BigDecimal("0.00"),
                        new BigDecimal("450.00"),
                        new BigDecimal("1128.30")));
    }

    /**
     * s. 46(4), (5), 58(2)(c), 58(3)(e), 45(2): Sam, born 1961-03-10, reaches 65 in 2026-04 and takes their own pension
     * then, all base, $800.00, F1 = 1. From June 2026, (c): A = 60% × 1,200 = 720, B = lesser of 288 and 320, A − B =
     * $432.00 under the room 641.25; R = $288.00, but no downward factor: own $800.00. A division in 2026-12 raises the
     * base to $1,100.00 from 2027-01: F2 = lesser of 1 + 9 × 0.007 = 1.063 and 1, so the factor is (800 + 300) / 1,100
     * = 1. With 2027's published ratio 1.027, January 2027 (s. 58(3)(e), the portion raised from the death's year): A =
     * 60% × 1,232.40 = 739.44, own base 1,100 × 1.027 = 1,129.70, B = lesser of 295.78 and 451.88, A − B = 443.66,
     * against the room 1,441.25 × 1.027 − 1,129.70 = 350.46375: $350.46; R = 739.44 − 350.46 = $388.98; own 1,100 × 1 ×
     * 1.027 = $1,129.70.
     */
    @Test
    void aReworkWithAFactorOfOneTakesTheWholeAsReworked() {
        var c = alex(Year.of(2026), CppModel.Growth.constant(BigDecimal.ZERO));
        var sam = CppModel.Survivor.builder()
                .birthDate(LocalDate.parse("1961-03-10"))
                .own(CppModel.OwnPension.builder()
                        .firstPayment(YearMonth.parse("2026-04"))
                        .indexedFrom(Year.of(2026))
                        .base(new BigDecimal("800.00"))
                        .first(BigDecimal.ZERO)
                        .second(BigDecimal.ZERO)
                        .reworked(List.of(new CppModel.Rework(
                                YearMonth.parse("2027-01"),
                                new BigDecimal("1100.00"),
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                new BigDecimal("1.000"))))
                        .build())
                .build();
        var payments = paid(c, "2026-05-12", sam, "2027-01");
        assertThat(at(payments, "2026-12"))
                .isEqualTo(new CppModel.SurvivorPayment(
                        YearMonth.parse("2026-12"),
                        new BigDecimal("432.00"),
                        new BigDecimal("0.00"),
                        new BigDecimal("288.00"),
                        new BigDecimal("800.00")));
        assertThat(at(payments, "2027-01"))
                .isEqualTo(new CppModel.SurvivorPayment(
                        YearMonth.parse("2027-01"),
                        new BigDecimal("350.46"),
                        new BigDecimal("0.00"),
                        new BigDecimal("388.98"),
                        new BigDecimal("1129.70")));
    }

    /**
     * s. 73(3), 57(1.2)(d): Alex dies 2025-03-10 before their retirement pension (firstPayment 2027-06).
     * <ul>
     *   <li>When a s. 55.1(1)(b) division while separated is approved effective 2025-08, Sam's survivor's pension is
     *       paid from 2025-04 through 2025-08 inclusive (5 months) and ceases from 2025-09; because a survivor's
     *       pension was payable as a result of the death, the death benefit stays $2,500.</li>
     *   <li>When the approval month is at or before the death (2025-03), no survivor's pension is payable at all and
     *       the death benefit is $5,000.</li>
     * </ul>
     */
    @Test
    void aDivisionWhileSeparatedAfterDeathCeasesTheSurvivorsPensionFromItsApprovalMonth() {
        var c = CppModel.Case.builder()
                .birthDate(LocalDate.parse("1962-05-15"))
                .earnings(Map.of())
                .inflationRate(BigDecimal.ZERO)
                .asOfYear(Year.of(2025))
                .serviceCanada(ESTIMATE)
                .build();
        LocalDate died = LocalDate.parse("2025-03-10");
        YearMonth firstPayment = YearMonth.parse("2027-06");
        YearMonth until = YearMonth.parse("2025-12");

        var afterDeath = CppModel.Survivor.builder()
                .birthDate(LocalDate.parse("1962-01-10"))
                .dividedWhileSeparatedIn(YearMonth.parse("2025-08"))
                .build();
        var modelAfter = CppModel.survivorPension(c, CppModel.Wages.of(c), died, firstPayment, afterDeath, until);
        var engineAfter = CppEngine.survivorPension(c, died, firstPayment, afterDeath, until);
        assertThat(modelAfter).hasSize(5);
        assertThat(modelAfter.getFirst().month()).isEqualTo(YearMonth.parse("2025-04"));
        assertThat(modelAfter.getLast().month()).isEqualTo(YearMonth.parse("2025-08"));
        assertThat(engineAfter).isEqualTo(modelAfter);
        assertThat(CppEngine.deathBenefit(c, died, firstPayment, afterDeath)).isEqualByComparingTo("2500");

        var atDeath = afterDeath.toBuilder()
                .dividedWhileSeparatedIn(YearMonth.parse("2025-03"))
                .build();
        assertThat(CppModel.survivorPension(c, CppModel.Wages.of(c), died, firstPayment, atDeath, until))
                .isEmpty();
        assertThat(CppEngine.survivorPension(c, died, firstPayment, atDeath, until))
                .isEmpty();
        assertThat(CppEngine.deathBenefit(c, died, firstPayment, atDeath)).isEqualByComparingTo("5000");
    }

    /**
     * s. 58(7), Regulations s. 54.4: the full disability pension election is granted only when all three conditions
     * hold (prejudiced by survivor's pension, not prejudiced by disability pension, and to applicant's advantage); any
     * non-granted combination leaves s. 58(6)'s standard reduction of the disability pension in place.
     */
    @Test
    void nonGrantedFullDisabilityPensionRequestCombinationsDoNotApplySection58_7() {
        var c = alex(Year.of(2026), CppModel.Growth.constant(BigDecimal.ZERO));
        LocalDate died = LocalDate.parse("2026-03-10");
        YearMonth firstPayment = YearMonth.parse("2014-01");
        YearMonth until = YearMonth.parse("2026-06");
        var disability = CppModel.OwnDisability.builder()
                .deemed(YearMonth.parse("2025-01"))
                .first(YearMonth.parse("2025-05"))
                .last(YearMonth.parse("2030-12"))
                .flatRate(new BigDecimal("610.46"))
                .base(new BigDecimal("1000.00"))
                .firstAdditional(BigDecimal.ZERO)
                .secondAdditional(BigDecimal.ZERO)
                .build();
        var baseSurvivor = CppModel.Survivor.builder()
                .birthDate(LocalDate.parse("1968-01-10"))
                .disabilityPensions(List.of(disability));

        var none = baseSurvivor.fullDisabilityRequest(null).build();
        var granted = baseSurvivor
                .fullDisabilityRequest(CppModel.FullDisabilityRequest.granted())
                .build();
        var nonePayments = CppEngine.survivorPension(c, died, firstPayment, none, until);
        var grantedPayments = CppEngine.survivorPension(c, died, firstPayment, granted, until);
        assertThat(grantedPayments.getFirst().disability())
                .isGreaterThan(nonePayments.getFirst().disability());
        assertThat(grantedPayments.getFirst().monthly())
                .isLessThan(nonePayments.getFirst().monthly());

        for (var refused : List.of(
                new CppModel.FullDisabilityRequest(false, false, true),
                new CppModel.FullDisabilityRequest(true, true, true),
                new CppModel.FullDisabilityRequest(true, false, false))) {
            var survivor = baseSurvivor.fullDisabilityRequest(refused).build();
            var model = CppModel.survivorPension(c, CppModel.Wages.of(c), died, firstPayment, survivor, until);
            var engine = CppEngine.survivorPension(c, died, firstPayment, survivor, until);
            assertThat(engine).as("request %s", refused).isEqualTo(model).isEqualTo(nonePayments);
        }
    }
}
