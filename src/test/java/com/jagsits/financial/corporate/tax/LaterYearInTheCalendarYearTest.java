package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.corporate.tax.CorporateTaxTestUtils.request;

import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.ValidationError;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A corporation's second taxation year ending in a calendar year (ITA s. 249(1.1)), here July 1 to December 31, 2026
 * (184 days) in Ontario: s. 125(5)(a)'s lesser of the first year's limit and this one's, then (b)'s days; s.
 * 125(5.1)'s reductions on the years that ended in the calendar year before, not on the last year, which ended in this
 * one; the province's limit the same way (Taxation Act, 2007 s. 31(5.4)(a)); and what the request must say of it.
 */
class LaterYearInTheCalendarYearTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final CorporationId A = CorporationId.of("a");
    private static final CorporationId B = CorporationId.of("b");
    private static final LocalDate JULY_1 = LocalDate.parse("2026-07-01");
    private static final Opening.PrecedingCalendarYear NOTHING =
            Opening.PrecedingCalendarYear.builder().build();

    private final CorporateTaxCalculator calculator = CorporateTaxTestUtils.calculator();
    private final CorporateTaxNormalizer normalizer = CorporateTaxTestUtils.normalizer();

    /**
     * A's agreement for the second year gives it 40%, $200,000 (column 6); its first year's gave it $50,000: the
     * lesser, $50,000, by 184/365 is $25,205.48, line 410 $25,205, and Ontario's the same ($500,000 by the first
     * agreement's 10%, the lesser of it and $200,000, by its days; no reduction).
     */
    @Test
    void theLaterYearHasItsFirstYearsLimitWhereThatIsLess() {
        var a = tax(A, grouped(Money.of(50_000)));

        var limit = a.smallBusinessDeduction().businessLimit();
        assertThat(requireSchedule23(limit).allocated()).isEqualTo(Money.of(200_000));
        assertThat(limit.businessLimit()).isEqualTo(Money.of(25_205));
        assertThat(limit.businessLimitAfterAssignment()).isEqualTo(Money.of(25_205));
        assertThat(a.provincial().businessLimit()).isEqualTo(Money.of(25_205));
    }

    /** The first year's $300,000 is more than this year's $200,000: $200,000 × 184/365 = $100,821.92, $100,822. */
    @Test
    void theLaterYearHasItsOwnLimitWhereThatIsLess() {
        var a = tax(A, grouped(Money.of(300_000)));

        assertThat(a.smallBusinessDeduction().businessLimit().businessLimit()).isEqualTo(Money.of(100_822));
        assertThat(a.provincial().businessLimit()).isEqualTo(Money.of(100_822));
    }

    /**
     * A's first year gave it $31,250, the lesser; its years that ended in 2025 had $50,073 of adjusted aggregate
     * investment income (line 417; F $73). A is $31,250 × 184/365 = $15,753.42 (line 410 $15,753), and G (s.
     * 125(5.1)(b)) A × 5 × $73 / $500,000 = $31,250 × 184 × 73 / $36,500,000 = $11.50 exactly: $12 at the dollar, half
     * up. Line 426 $15,741, line 428 $15,753.42 less $12, $15,741. With A held at ten decimals first ($15,753.4246575342)
     * G came to $11.4999…, $11 (a 20,000-case comparison's difference).
     */
    @Test
    void thePassiveIncomeGrindIsWorkedFromTheLimitWithItsDaysInOneProRata() {
        var request = request(
                CorporateTaxYear.builder()
                        .id(A)
                        .name("A")
                        .associatedGroup("group")
                        .businessLimitShare(Rate.of("0.4"))
                        .firstYearBusinessLimit(Money.of(31_250))
                        .taxYearStart(JULY_1)
                        .opening(Opening.builder()
                                .precedingCalendarYear(Opening.PrecedingCalendarYear.builder()
                                        .adjustedAggregateInvestmentIncome(Money.of(50_073))
                                        .build())
                                .build())
                        .build(),
                CorporateTaxYear.builder()
                        .id(B)
                        .name("B")
                        .associatedGroup("group")
                        .businessLimitShare(Rate.of("0.6"))
                        .build());

        var limit = tax(A, request).smallBusinessDeduction().businessLimit();

        assertThat(limit.businessLimit()).isEqualTo(Money.of(15_753));
        assertThat(limit.adjustedAggregateInvestmentIncome()).isEqualTo(Money.of(50_073));
        assertThat(limit.passiveIncomeReduction()).isEqualTo(Money.of(12));
        assertThat(limit.reduction()).isEqualTo(Money.of(12));
        assertThat(limit.reducedBusinessLimit()).isEqualTo(Money.of(15_741));
        assertThat(limit.businessLimitAfterAssignment()).isEqualTo(Money.of(15_741));
    }

    /**
     * Alone, its last year (January 1 to June 30, 2026) had $200,000 of adjusted aggregate investment income and its
     * years that ended in 2025 $70,000: line 417 is the $70,000 (s. 125(5.1)(b) E: the years "that ended in the
     * preceding calendar year"). Line 410 is $500,000 × 184/365 = $252,054.79, $252,055; G is $252,055 × 5 × $20,000 /
     * $500,000 = $50,411; line 426 $201,644. The year after reads both of 2026's years: its opening carries the
     * $200,000 as the earlier year's.
     */
    @Test
    void thePassiveIncomeGrindReadsTheYearsThatEndedInTheCalendarYearBefore() {
        var request = request(CorporateTaxYear.builder()
                .id(A)
                .name("A")
                .taxYearStart(JULY_1)
                .opening(Opening.builder()
                        .adjustedAggregateInvestmentIncome(Money.of(200_000))
                        .precedingCalendarYear(Opening.PrecedingCalendarYear.builder()
                                .adjustedAggregateInvestmentIncome(Money.of(70_000))
                                .build())
                        .build())
                .build());

        var a = tax(A, request);

        var limit = a.smallBusinessDeduction().businessLimit();
        assertThat(limit.businessLimit()).isEqualTo(Money.of(252_055));
        assertThat(limit.adjustedAggregateInvestmentIncome()).isEqualTo(Money.of(70_000));
        assertThat(limit.passiveIncomeReduction()).isEqualTo(Money.of(50_411));
        assertThat(limit.reducedBusinessLimit()).isEqualTo(Money.of(201_644));
        assertThat(a.nextOpening().getEarlierYearsAdjustedAggregateInvestmentIncome())
                .isEqualTo(Money.of(200_000));
    }

    /**
     * A full 2026 after two years that ended in 2025, $40,000 and, the earlier, $30,000 of adjusted aggregate
     * investment income: line 417 is $70,000, G $500,000 × 5 × $20,000 / $500,000 = $100,000, line 426 $400,000. Its
     * own year is the only one ending in 2026: next year's opening carries no earlier year's.
     */
    @Test
    void thePassiveIncomeGrindAddsEveryYearThatEndedInTheCalendarYearBefore() {
        var request = request(CorporateTaxYear.builder()
                .id(A)
                .name("A")
                .opening(Opening.builder()
                        .adjustedAggregateInvestmentIncome(Money.of(40_000))
                        .earlierYearsAdjustedAggregateInvestmentIncome(Money.of(30_000))
                        .build())
                .build());

        var a = tax(A, request);

        var limit = a.smallBusinessDeduction().businessLimit();
        assertThat(limit.adjustedAggregateInvestmentIncome()).isEqualTo(Money.of(70_000));
        assertThat(limit.passiveIncomeReduction()).isEqualTo(Money.of(100_000));
        assertThat(limit.reducedBusinessLimit()).isEqualTo(Money.of(400_000));
        assertThat(a.nextOpening().getEarlierYearsAdjustedAggregateInvestmentIncome())
                .isEqualTo(Money.ZERO);
    }

    /**
     * Associated, A's taxable capital was $50,000,000 for its last year, which ended in 2026, and $14,000,000 for its
     * last that ended in 2025: s. 125(5.1)(a)(iii) reads the $14,000,000 (B's nil). Line 415 is 0.225% × $4,000,000 =
     * $9,000; A's line 410 $25,205 (as above), E $25,205 × $9,000 / $90,000 = $2,520.50, written $2,521; line 426
     * $22,684.
     */
    @Test
    void theTaxableCapitalGrindReadsTheLastYearThatEndedInTheCalendarYearBefore() {
        var given = grouped(Money.of(50_000));
        var a = given.getCorporations().getFirst();
        var request = given.withCorporations(List.of(
                a.withOpening(Opening.builder()
                        .taxableCapital(Money.of(50_000_000))
                        .precedingCalendarYear(Opening.PrecedingCalendarYear.builder()
                                .taxableCapital(Money.of(14_000_000))
                                .build())
                        .build()),
                given.getCorporations().getLast()));

        var limit = tax(A, request).smallBusinessDeduction().businessLimit();

        assertThat(limit.largeCorporationAmount()).isEqualTo(Money.of(9_000));
        assertThat(limit.taxableCapitalReduction()).isEqualTo(Money.of(2_521));
        assertThat(limit.reducedBusinessLimit()).isEqualTo(Money.of(22_684));
    }

    @Test
    void aYearWhoseLastEndedInTheCalendarYearSaysWhatEndedInTheOneBefore() {
        var later = CorporateTaxYear.builder()
                .id(A)
                .name("A")
                .taxYearStart(JULY_1)
                .opening(Opening.builder().build())
                .build();

        assertThat(CorporateTaxRequest.refused(List.of(later), YEAR))
                .extracting(ValidationError::field)
                .containsExactly("corporations[0].opening.precedingCalendarYear");
        assertThat(CorporateTaxRequest.refused(
                        List.of(later.withOpening(
                                Opening.builder().precedingCalendarYear(NOTHING).build())),
                        YEAR))
                .isEmpty();
    }

    /** A first year from July 1 (no opening), and a year from January 1: neither's last year ended in 2026. */
    @Test
    void onlyALaterYearGivesThem() {
        var first = CorporateTaxYear.builder()
                .id(A)
                .name("A")
                .associatedGroup("group")
                .businessLimitShare(Rate.ONE)
                .outsideAssociates(OutsideAssociates.builder()
                        .businessLimitShare(Rate.ZERO)
                        .build())
                .taxYearStart(JULY_1)
                .firstYearBusinessLimit(Money.of(100_000))
                .build();
        var full = CorporateTaxYear.builder()
                .id(B)
                .name("B")
                .opening(Opening.builder().precedingCalendarYear(NOTHING).build())
                .build();

        assertThat(CorporateTaxRequest.refused(List.of(first, full), YEAR))
                .extracting(ValidationError::field)
                .containsExactly(
                        "corporations[0].firstYearBusinessLimit", "corporations[1].opening.precedingCalendarYear");
    }

    /** s. 125(5)(a) reads its years "associated ... with another" corporation: alone, no first year's limit. */
    @Test
    void theFirstYearsLimitIsOnlyAnAssociatedCorporations() {
        var alone = CorporateTaxYear.builder()
                .id(A)
                .name("A")
                .taxYearStart(JULY_1)
                .firstYearBusinessLimit(Money.of(100_000))
                .opening(Opening.builder().precedingCalendarYear(NOTHING).build())
                .build();

        assertThat(CorporateTaxRequest.refused(List.of(alone), YEAR))
                .extracting(ValidationError::field)
                .containsExactly("corporations[0].firstYearBusinessLimit");
    }

    /**
     * A, with 40% of this year's agreement ($200,000) and $150,000 from its first year, assigns $100,000 (s. 125(3.2)):
     * (5)(a)'s lesser of the two years' limits under (3), $150,000, which (3.1) reduces by it, $50,000; then (5)(b)'s
     * days: $50,000 × 184/365 = $25,205.48, line 428 $25,205. Line 410 stays the lesser before the assignment: $150,000 ×
     * 184/365 = $75,616.44, $75,616. (Taking it off this year's $200,000 before the lesser would give $100,000 ×
     * 184/365, $50,411.)
     */
    @Test
    void theAssignmentComesOffTheLesser() {
        var limit = tax(A, assigning(grouped(Money.of(150_000)), Money.of(100_000)))
                .smallBusinessDeduction()
                .businessLimit();

        assertThat(limit.businessLimit()).isEqualTo(Money.of(75_616));
        assertThat(limit.businessLimitAssigned()).isEqualTo(Money.of(100_000));
        assertThat(limit.businessLimitAfterAssignment()).isEqualTo(Money.of(25_205));
    }

    /**
     * A's second year, June 15 to December 31, 2026, 200 days, has 80% of this year's agreement ($400,000) and $300,000
     * from its first year, and assigns $150,000: ($300,000 − $150,000) × 200/365 = $82,191.78, line 428 $82,192; line
     * 410 $300,000 × 200/365 = $164,383.56, $164,384. Ontario takes its assignment off after its days (TA 2007 s.
     * 31(5.4)(a), (b), (5.6)): 2C $164,384, 2G $164,384 − $150,000 = $14,384.
     */
    @Test
    void theFirstYearsLesserLimitLosesThisYearsAssignment() {
        var a = tax(
                A,
                assigning(
                        grouped(Money.of(300_000), Rate.of("0.8"), LocalDate.parse("2026-06-15")), Money.of(150_000)));

        var limit = a.smallBusinessDeduction().businessLimit();
        assertThat(limit.businessLimit()).isEqualTo(Money.of(164_384));
        assertThat(limit.businessLimitAfterAssignment()).isEqualTo(Money.of(82_192));
        assertThat(a.provincial())
                .isInstanceOfSatisfying(
                        OntarioCorporateTaxAmounts.class,
                        ontario -> assertThat(ontario.businessLimitSubtotal()).isEqualTo(Money.of(14_384)));
    }

    /**
     * An assignment past the lesser: A, with 80% of this year's agreement ($400,000) and $100,000 from its first year,
     * assigns $150,000. s. 125(3.2) lets it assign "all or any portion of its business limit under subsection (2), (3)
     * or (4)", this year's $400,000, so the request stands; (3.1) reduces the lesser, $100,000, by $150,000 ("is reduced
     * by", no floor) and s. 125(5.1) gives "the amount, if any, by which" that exceeds the grind: nil.
     */
    @Test
    void anAssignmentPastTheLesserLeavesNoLimit() {
        var request = assigning(grouped(Money.of(100_000), Rate.of("0.8"), JULY_1), Money.of(150_000));
        assertThat(CorporateTaxRequest.refused(request.getCorporations(), YEAR)).isEmpty();

        var limit = tax(A, request).smallBusinessDeduction().businessLimit();
        assertThat(limit.businessLimitAfterAssignment()).isEqualTo(Money.ZERO);
    }

    /** {@code given}, A assigning {@code amount} to a corporation outside the request, its year calendar 2026. */
    private static CorporateTaxRequest assigning(CorporateTaxRequest given, Money amount) {
        var a = given.getCorporations()
                .getFirst()
                .withBusinessLimitAssignments(Map.of(
                        CorporationId.of("servco"),
                        BusinessLimitAssignment.builder()
                                .incomePaid(amount)
                                .incomeProvidedDirectly(amount)
                                .amount(amount)
                                .taxYearStart(LocalDate.parse("2026-01-01"))
                                .taxYearEnd(LocalDate.parse("2026-12-31"))
                                .build()));
        return given.withCorporations(List.of(a, given.getCorporations().getLast()));
    }

    /**
     * Associated, s. 248(1) "balance-due day" (d)(i)(C)(II) reads each associate's last taxation year that ended in the
     * preceding calendar year (opening.precedingCalendarYear for a second year in the calendar year), not its opening's
     * year that ended in this one: A's first 2026 year exceeded its limit ($900,000 vs $100,000), while its 2025 year
     * ($100,000 vs $200,000) with B's 2025 year ($100,000 vs $300,000) is $200,000 <= $500,000, giving three months
     * (2027-03-31).
     */
    @Test
    void associatedBalanceDueDayReadsThePrecedingCalendarYearNotTheFirstYearInThisOne() {
        var request = request(
                CorporateTaxYear.builder()
                        .id(A)
                        .name("A")
                        .associatedGroup("group")
                        .businessLimitShare(Rate.of("0.4"))
                        .taxYearStart(JULY_1)
                        .activeBusinessIncome(Money.of(50_000))
                        .opening(Opening.builder()
                                .taxableIncome(Money.of(900_000))
                                .businessLimit(Money.of(100_000))
                                .smallBusinessDeductionClaimed(true)
                                .precedingCalendarYear(Opening.PrecedingCalendarYear.builder()
                                        .taxableIncome(Money.of(100_000))
                                        .businessLimit(Money.of(200_000))
                                        .build())
                                .build())
                        .build(),
                CorporateTaxYear.builder()
                        .id(B)
                        .name("B")
                        .associatedGroup("group")
                        .businessLimitShare(Rate.of("0.6"))
                        .opening(Opening.builder()
                                .taxableIncome(Money.of(100_000))
                                .businessLimit(Money.of(300_000))
                                .build())
                        .build());

        var a = tax(A, request);
        assertThat(a.payments().balanceDue().dueDate()).isEqualTo(LocalDate.parse("2027-03-31"));
    }

    /**
     * Two taxation years ending in 2026 straddling a capital gains inclusion-rate change on July 1 (1/2 -> 2/3): an
     * opening net capital loss from the first 2026 year (keyed by its last day, June 30, at rate 1/2) converts by B2/B1 = (2/3)/(1/2) =
     * 4/3 under s. 111(1.1)(a) when claimed, and keeps its own balance at 1/2 when unapplied, with no new loss or beside
     * a second-year net capital loss, which is carried under its own year's last day (s. 111(8)).
     */
    @Test
    void secondYearInSameCalendarYearConvertsEarlierNetCapitalLossAcrossInclusionChange() {
        var law = LawChanges.builder()
                .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                        .from(YEAR)
                        .rate(Rate.of("0.6666666667"))
                        .lowerRateUpTo(Money.ZERO)
                        .build())
                .build();
        var opening = Opening.builder()
                .precedingCalendarYear(NOTHING)
                .netCapitalLosses(Map.of(JULY_1.minusDays(1), Money.of(30_000)))
                .netCapitalLossInclusionRates(Map.of(JULY_1.minusDays(1), Rate.of("0.5")))
                .build();

        // Deduction against a $60,000 capital gain at 2/3 ($40,000 taxable): $30,000 * (2/3)/(1/2) = $40,000
        // deductible!
        var withGain = CorporateTaxRequest.builder()
                .year(YEAR)
                .lawChanges(law)
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(A)
                        .name("A")
                        .taxYearStart(JULY_1)
                        .opening(opening)
                        .investmentIncome(CorporateInvestmentIncome.builder()
                                .capitalGains(Money.of(60_000))
                                .build())
                        .claims(Claims.builder().capitalLosses(Money.of(60_000)).build())
                        .build()))
                .build();
        var gainTax = tax(A, withGain);
        assertThat(gainTax.netCapitalLossDeduction()).isEqualTo(Money.of(40_000));
        assertThat(gainTax.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(gainTax.nextOpening().getNetCapitalLosses()).isEmpty();

        // No new loss, no claim: closing preserves the earlier 2026 loss at its 1/2 rate.
        var unapplied = CorporateTaxRequest.builder()
                .year(YEAR)
                .lawChanges(law)
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(A)
                        .name("A")
                        .taxYearStart(JULY_1)
                        .opening(opening)
                        .build()))
                .build();
        var unappliedNext = tax(A, unapplied).nextOpening();
        assertThat(unappliedNext.getNetCapitalLosses()).containsEntry(JULY_1.minusDays(1), Money.of(30_000));
        assertThat(unappliedNext.getNetCapitalLossInclusionRates()).containsEntry(JULY_1.minusDays(1), Rate.of("0.5"));

        // New $30,000 capital loss in the second year ($20,000 net at 2/3): each taxation year has its own net capital
        // loss at its own rate (s. 111(8), s. 111(1.1)(a) C), so the earlier $30,000 stays under its year's last day at
        // 1/2 and the $20,000 is keyed by this year's last day (the year-end rate, so closingRates drops the override).
        var withLoss = CorporateTaxRequest.builder()
                .year(YEAR)
                .lawChanges(law)
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(A)
                        .name("A")
                        .taxYearStart(JULY_1)
                        .opening(opening)
                        .investmentIncome(CorporateInvestmentIncome.builder()
                                .capitalGains(Money.of(-30_000))
                                .build())
                        .build()))
                .build();
        var lossNext = tax(A, withLoss).nextOpening();
        assertThat(lossNext.getNetCapitalLosses())
                .containsEntry(JULY_1.minusDays(1), Money.of(30_000))
                .containsEntry(YEAR.atMonthDay(MonthDay.parse("--12-31")), Money.of(20_000));
        assertThat(lossNext.getNetCapitalLossInclusionRates()).containsEntry(JULY_1.minusDays(1), Rate.of("0.5"));
        assertThat(lossNext.getNetCapitalLossInclusionRates())
                .doesNotContainKey(YEAR.atMonthDay(MonthDay.parse("--12-31")));
    }

    /**
     * A, in its second year ending in 2026, with 40% of this year's agreement and {@code firstYear} from its first;
     * B, a full 2026, with the other 60%. Neither has business income the limits read.
     */
    private static CorporateTaxRequest grouped(Money firstYear) {
        return grouped(firstYear, Rate.of("0.4"), JULY_1);
    }

    /** {@link #grouped(Money)} with A's share and its year's start. */
    private static CorporateTaxRequest grouped(Money firstYear, Rate share, LocalDate start) {
        return request(
                CorporateTaxYear.builder()
                        .id(A)
                        .name("A")
                        .associatedGroup("group")
                        .businessLimitShare(share)
                        .firstYearBusinessLimit(firstYear)
                        .taxYearStart(start)
                        .opening(
                                Opening.builder().precedingCalendarYear(NOTHING).build())
                        .build(),
                CorporateTaxYear.builder()
                        .id(B)
                        .name("B")
                        .associatedGroup("group")
                        .businessLimitShare(Rate.ONE.minus(share))
                        .build());
    }

    private CorporateTax tax(CorporationId id, CorporateTaxRequest request) {
        return getRequired(calculator.calculate(normalizer.normalize(request)).corporations(), id);
    }

    private BusinessLimits.Schedule23 requireSchedule23(BusinessLimits.Lines lines) {
        var columns = lines.schedule23();
        assertThat(columns).isNotNull();
        return columns;
    }
}
