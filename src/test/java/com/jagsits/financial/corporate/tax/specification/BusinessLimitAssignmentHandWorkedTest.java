package com.jagsits.financial.corporate.tax.specification;

import static com.jagsits.financial.corporate.tax.specification.SpineHandWorkedTest.dollars;
import static com.jagsits.financial.corporate.tax.specification.SpineHandWorkedTest.lines;

import com.jagsits.financial.common.specification.corporate.BusinessLimitAssignments;
import com.jagsits.financial.common.specification.corporate.BusinessLimitAssignments.Assignment;
import com.jagsits.financial.common.specification.corporate.BusinessLimitAssignments.Corporation;
import com.jagsits.financial.common.specification.corporate.BusinessLimitAssignments.Received;
import com.jagsits.financial.common.specification.corporate.CorporateTaxCase;
import com.jagsits.financial.common.specification.corporate.CorporateTaxModel;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * An assignment of the business limit (ITA s. 125(3.1), (3.2), (5)(b), (5.1); Ontario's Taxation Act, 2007 s.
 * 31(5.4)(b), (5.5.1), (5.6)), each case worked by hand from the Act and the forms before the model ran (2026-12-11).
 * The request can't carry the rows yet: the conditions are the model's alone.
 */
class BusinessLimitAssignmentHandWorkedTest implements WithAssertions {

    private static final LocalDate START = LocalDate.parse("2026-01-01");
    private static final LocalDate END = LocalDate.parse("2026-12-31");

    /**
     * A's first year, January 1 to July 1, 2026, 182 days, unassociated, 300,000 of active business income, assigns
     * 100,000. Line 410: 500,000 × 182/365 = $249,315.07, $249,315 (s. 125(5)(b)). (3.1) takes the 100,000 off the
     * limit under (2), (5)(b) prorates the rest: (5.1)'s A = 400,000 × 182/365 = $199,452.05; no capital or passive
     * income, no grind: line 426 $249,315, line 428 $199,452 (taking 100,000 off line 410 would give $149,315). The
     * least, the deduction 19% of it, $37,895.88, $37,896. Ontario prorates its own limit (s. 31(5.4)(b): 2C $249,315),
     * grinds it (2E nil) and takes the assignment off (s. 31(5.6)): 2G $149,315, the least of 2A, 2B and 2G.
     */
    @Test
    void aShortYearTakesTheAssignmentOffBeforeTheDays() {
        var c = CorporateTaxCase.builder()
                .taxYearStart(START)
                .taxYearEnd(LocalDate.parse("2026-07-01"))
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(300_000))
                        .build())
                .association(CorporateTaxCase.Association.builder()
                        .businessLimitAssignments(Map.of("R", direct(100_000, 100_000, 0, 100_000)))
                        .build())
                .build();
        assertThat(CorporateTaxModel.compare(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("T2.410", "249315"),
                        Map.entry("T2.E", "0"),
                        Map.entry("T2.G", "0"),
                        Map.entry("T2.422", "0"),
                        Map.entry("T2.426", "249315"),
                        Map.entry("T2.515", "100000"),
                        Map.entry("T2.428", "199452"),
                        Map.entry("T2.430", "37896"),
                        Map.entry("SCHEDULE_500.2C", "249315"),
                        Map.entry("SCHEDULE_500.2E", "0"),
                        Map.entry("SCHEDULE_500.2G", "149315"),
                        Map.entry("SCHEDULE_500.2H", "149315"))));
    }

    /**
     * The grind after both: the same 182 days, last year's adjusted aggregate investment income $90,000. (5.1)'s A
     * $199,452.05; G = 199,452.05/500,000 × 5 × 40,000 = $79,780.82, $79,781 (page 4's C ÷ 100,000 × F on (5.1)'s A);
     * line 422 $79,781; line 426 249,315 − 79,781 = $169,534; line 428 199,452.05 − 79,781 = $119,671.05, $119,671.
     */
    @Test
    void theGrindsAIsTheLimitAfterTheAssignmentAndTheDays() {
        var c = CorporateTaxCase.builder()
                .taxYearStart(START)
                .taxYearEnd(LocalDate.parse("2026-07-01"))
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(300_000))
                        .build())
                .association(CorporateTaxCase.Association.builder()
                        .adjustedAggregateInvestmentIncomeLastYear(dollars(90_000))
                        .businessLimitAssignments(Map.of("R", direct(100_000, 100_000, 0, 100_000)))
                        .build())
                .build();
        assertThat(CorporateTaxModel.compare(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("T2.410", "249315"),
                        Map.entry("T2.G", "79781"),
                        Map.entry("T2.422", "79781"),
                        Map.entry("T2.426", "169534"),
                        Map.entry("T2.428", "119671"))));
    }

    /**
     * A, unassociated, a full year, pays R $120,000 (line 500), all of it for services provided directly, and deducts
     * $20,000 of it against its own clause (B) income: (3.2)(c)'s A − B is $100,000, so $100,000 is allowed and
     * $100,001 refused. Had $30,000 been provided indirectly, A is $90,000 and $70,000 the most. R's line 625 is A's
     * line 505, line 615 its line 610.
     */
    @Test
    void theAssignmentIsNoMoreThanTheIncomeProvidedDirectlyLessWhatTheAssignerDeducts() {
        var allowed = assigning(direct(120_000, 120_000, 20_000, 100_000));
        assertThat(BusinessLimitAssignments.refusals(allowed)).isEmpty();
        var lines = BusinessLimitAssignments.lines(allowed.get(1), allowed);
        assertThat(lines.income()).isEqualByComparingTo("120000");
        assertThat(lines.businessLimitAssignedToIt()).isEqualByComparingTo("100000");
        assertThat(BusinessLimitAssignments.lines(allowed.get(0), allowed).businessLimitAssigned())
                .isEqualByComparingTo("100000");
        assertThat(BusinessLimitAssignments.refusals(assigning(direct(120_000, 120_000, 20_000, 100_001))))
                .containsExactly("A:businessLimitAssignments[R].amount");
        assertThat(BusinessLimitAssignments.refusals(assigning(direct(120_000, 90_000, 20_000, 70_000))))
                .isEmpty();
        assertThat(BusinessLimitAssignments.refusals(assigning(direct(120_000, 90_000, 20_000, 70_001))))
                .containsExactly("A:businessLimitAssignments[R].amount");
        assertThat(BusinessLimitAssignments.refusals(assigning(direct(120_000, 0, 0, 1))))
                .containsExactly("A:businessLimitAssignments[R].incomeProvidedDirectly");
    }

    /**
     * (b): A's year ending December 31, 2026 doesn't end in R's July 1, 2025 to June 30, 2026: refused. A's ending
     * June 30, 2026 ends in R's calendar 2026: allowed. R outside A's request: A's row gives R's year; A outside R's
     * request: R's row gives A's year end and the facts A's row would.
     */
    @Test
    void theAssignersYearEndsInTheRecipients() {
        var a = corporation("A", START, END).toBuilder()
                .assignments(Map.of("R", direct(120_000, 120_000, 0, 50_000)))
                .build();
        var r = corporation("R", LocalDate.parse("2025-07-01"), LocalDate.parse("2026-06-30")).toBuilder()
                .received(
                        Map.of("A", Received.builder().income(dollars(120_000)).build()))
                .build();
        assertThat(BusinessLimitAssignments.refusals(List.of(a, r))).containsExactly("A:businessLimitAssignments[R]");
        var juneA = a.toBuilder()
                .taxYearStart(LocalDate.parse("2025-07-01"))
                .taxYearEnd(LocalDate.parse("2026-06-30"))
                .build();
        var calendarR = r.toBuilder().taxYearStart(START).taxYearEnd(END).build();
        assertThat(BusinessLimitAssignments.refusals(List.of(juneA, calendarR))).isEmpty();

        var outsideR = a.toBuilder()
                .assignments(Map.of(
                        "R",
                        direct(120_000, 120_000, 0, 50_000).toBuilder()
                                .recipientYearStart(LocalDate.parse("2025-07-01"))
                                .recipientYearEnd(LocalDate.parse("2026-06-30"))
                                .build()))
                .build();
        assertThat(BusinessLimitAssignments.refusals(List.of(outsideR)))
                .containsExactly("A:businessLimitAssignments[R].taxYearEnd");
        var outsideA = calendarR.toBuilder()
                .received(Map.of(
                        "A",
                        Received.builder()
                                .income(dollars(120_000))
                                .businessLimitAssigned(dollars(50_000))
                                .incomeProvidedDirectly(dollars(120_000))
                                .payerYearEnd(LocalDate.parse("2026-06-30"))
                                .build()))
                .build();
        assertThat(BusinessLimitAssignments.refusals(List.of(outsideA))).isEmpty();
        assertThat(BusinessLimitAssignments.lines(outsideA, List.of(outsideA)).businessLimitAssignedToIt())
                .isEqualByComparingTo("50000");
        var outsideALate = outsideA.toBuilder()
                .received(Map.of(
                        "A",
                        outsideA.received().get("A").toBuilder()
                                .payerYearEnd(LocalDate.parse("2027-01-31"))
                                .build()))
                .build();
        assertThat(BusinessLimitAssignments.refusals(List.of(outsideALate)))
                .containsExactly("R:incomeFromPrivateCorporations[A].taxYearEnd");
    }

    /**
     * The rows agree: R in the request with no row for A, or another income, refuses A's line 500; R's row giving what
     * A's gives, with A in the request, is refused; A naming itself is refused.
     */
    @Test
    void theTwoRowsAreOnePayment() {
        var rows = assigning(direct(120_000, 120_000, 0, 50_000));
        var noRow =
                List.of(rows.get(0), rows.get(1).toBuilder().received(Map.of()).build());
        assertThat(BusinessLimitAssignments.refusals(noRow))
                .containsExactly("A:businessLimitAssignments[R].incomePaid");
        var given = List.of(
                rows.get(0),
                rows.get(1).toBuilder()
                        .received(Map.of(
                                "A",
                                Received.builder()
                                        .income(dollars(120_000))
                                        .businessLimitAssigned(dollars(50_000))
                                        .build()))
                        .build());
        assertThat(BusinessLimitAssignments.refusals(given)).containsExactly("R:incomeFromPrivateCorporations[A]");
        var itself = List.of(corporation("A", START, END).toBuilder()
                .assignments(Map.of("A", direct(1_000, 1_000, 0, 1_000)))
                .build());
        assertThat(BusinessLimitAssignments.refusals(itself)).containsExactly("A:businessLimitAssignments[A]");
    }

    /**
     * An associated assigner with 20% under the agreement has $100,000 under s. 125(3): $100,000 assigned is allowed,
     * $100,001 refused; with no agreement filed (s. 125(2): nil) any assignment is.
     */
    @Test
    void anAssociatedAssignerAssignsNoMoreThanItsLimit() {
        var rows = assigning(direct(200_000, 200_000, 0, 100_000));
        var associated = List.of(rows.get(0).toBuilder().limit(dollars(100_000)).build(), rows.get(1));
        assertThat(BusinessLimitAssignments.refusals(associated)).isEmpty();
        var past = List.of(
                associated.get(0).toBuilder()
                        .assignments(Map.of("R", direct(200_000, 200_000, 0, 100_001)))
                        .build(),
                associated.get(1).toBuilder()
                        .received(Map.of(
                                "A", Received.builder().income(dollars(200_000)).build()))
                        .build());
        assertThat(BusinessLimitAssignments.refusals(past)).containsExactly("A:businessLimitAssignments");
        var none = List.of(associated.get(0).toBuilder().limit(BigDecimal.ZERO).build(), associated.get(1));
        assertThat(BusinessLimitAssignments.refusals(none)).containsExactly("A:businessLimitAssignments");
    }

    /**
     * Line 505 is filed in dollars ((3.2)(d)'s prescribed form): an amount typed in cents is the dollar the form writes,
     * half up (docs/api.md, Errors and warnings), held to (c) as written. A pays R $32,100, all of it provided directly,
     * none deducted: A − B $32,100. $32,100.01 and $32,100.49 are $32,100, allowed, line 515 $32,100; $32,100.50 is
     * $32,101, refused.
     */
    @Test
    void lineFiveHundredFiveIsTakenAtTheDollar() {
        for (String typed : List.of("32100.01", "32100.49")) {
            var rows = assigning(direct(32_100, 32_100, 0, 0).toBuilder()
                    .amount(new BigDecimal(typed))
                    .build());
            assertThat(BusinessLimitAssignments.refusals(rows)).isEmpty();
            assertThat(BusinessLimitAssignments.lines(rows.get(0), rows).businessLimitAssigned())
                    .isEqualByComparingTo("32100");
            assertThat(BusinessLimitAssignments.lines(rows.get(1), rows).businessLimitAssignedToIt())
                    .isEqualByComparingTo("32100");
        }
        var past = assigning(direct(32_100, 32_100, 0, 0).toBuilder()
                .amount(new BigDecimal("32100.50"))
                .build());
        assertThat(BusinessLimitAssignments.refusals(past)).containsExactly("A:businessLimitAssignments[R].amount");
    }

    /**
     * s. 125(5)(a) with (3.1): a later taxation year in the calendar year, associated in it and in the first, has the
     * lesser of (i) "its business limit determined under subsection 125(3)" for the first year and (ii) that for this
     * one, each before (3.1) reduces it; this year's own assignment comes off the lesser ((3.1)), then (b)'s days. A's
     * year June 15 to December 31, 2026, 200 days, 80% under the agreement ($400,000), assigning $150,000; its first
     * year's limit $300,000 (whatever that year assigned): ($300,000 − $150,000) × 200/365 = $82,191.78, line 428
     * $82,192. Line 410, the lesser of the two years' Schedule 23 column 6 by the
     * days: $300,000 × 200/365 = $164,383.56, $164,384; line 515 $150,000. Ontario (s. 31(5.4)(a), (b), (5.6)): the
     * lesser of the two years' (5.1) limits by the days, 2C $164,384, less 2F: 2G $14,384.
     */
    @Test
    void aLaterYearsLesserIsOfTheLimitsBeforeEitherYearsAssignment() {
        var c = laterYear(150_000);
        assertThat(c.secondYearInTheCalendarYear()).isTrue();
        var figures = Map.of(
                "T2.410", "164384",
                "T2.515", "150000",
                "T2.428", "82192",
                "SCHEDULE_500.2C", "164384",
                "SCHEDULE_500.2G", "14384");
        assertThat(CorporateTaxModel.compare(c)).containsAllEntriesOf(lines(figures));
    }

    /**
     * The later year assigning more than the lesser: $350,000 of the $400,000 the agreement gives it, which (3.2) lets
     * it assign ("its business limit under subsection (2), (3) or (4)", the year's $400,000, and (c)'s A − B, here
     * $350,000). (3.1) "reduced by", no floor: $300,000 − $350,000 = −$50,000, × 200/365; (5.1) leaves "the amount, if
     * any, by which" that exceeds the greater of (a) and (b), each nil (s. 257): nil, line 428 nil and no deduction.
     * Nothing is refused; $400,001 would be, past the year's limit under (3).
     */
    @Test
    void aLaterYearAssigningPastTheLesserHasNoLimitLeft() {
        assertThat(CorporateTaxModel.compare(laterYear(350_000)))
                .containsAllEntriesOf(
                        lines(Map.of("T2.410", "164384", "T2.515", "350000", "T2.428", "0", "T2.430", "0")));
        var a = corporation("A", LocalDate.parse("2026-06-15"), END).toBuilder()
                .limit(dollars(400_000))
                .build();
        var r = corporation("R", START, END);
        assertThat(BusinessLimitAssignments.refusals(assigned(a, r, 350_000))).isEmpty();
        assertThat(BusinessLimitAssignments.refusals(assigned(a, r, 400_001)))
                .containsExactly("A:businessLimitAssignments");
    }

    private static List<Corporation> assigned(Corporation a, Corporation r, long amount) {
        return List.of(
                a.toBuilder()
                        .assignments(Map.of("R", direct(400_001, 400_001, 0, amount)))
                        .build(),
                r.toBuilder()
                        .received(Map.of(
                                "A", Received.builder().income(dollars(400_001)).build()))
                        .build());
    }

    private static CorporateTaxCase laterYear(long assigns) {
        var c = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2026-06-15"))
                .taxYearEnd(END)
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(400_000))
                        .build())
                .association(CorporateTaxCase.Association.builder()
                        .associated(true)
                        .agreementShare(new BigDecimal("0.8"))
                        .agreementTotal(BigDecimal.ONE)
                        .firstYearBusinessLimit(dollars(300_000))
                        .businessLimitAssignments(Map.of("R", direct(assigns, assigns, 0, assigns)))
                        .build())
                .build();
        return c.toBuilder()
                .payments(c.payments().toBuilder().precedingYear(true).build())
                .build();
    }

    private static List<Corporation> assigning(Assignment row) {
        var a = corporation("A", START, END).toBuilder()
                .limit(dollars(500_000))
                .assignments(Map.of("R", row))
                .build();
        var r = corporation("R", START, END).toBuilder()
                .received(
                        Map.of("A", Received.builder().income(row.incomePaid()).build()))
                .build();
        return List.of(a, r);
    }

    private static Assignment direct(long paid, long direct, long deductible, long amount) {
        return Assignment.builder()
                .incomePaid(dollars(paid))
                .incomeProvidedDirectly(dollars(direct))
                .deductibleAgainstSpecifiedIncome(dollars(deductible))
                .amount(dollars(amount))
                .build();
    }

    private static Corporation corporation(String id, LocalDate start, LocalDate end) {
        return Corporation.builder()
                .id(id)
                .taxYearStart(start)
                .taxYearEnd(end)
                .assignments(Map.of())
                .received(Map.of())
                .build();
    }
}
