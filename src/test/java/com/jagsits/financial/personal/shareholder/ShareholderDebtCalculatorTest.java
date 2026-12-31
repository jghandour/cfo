package com.jagsits.financial.personal.shareholder;

import static com.jagsits.financial.personal.shareholder.ShareholderDebtTestUtils.END;
import static com.jagsits.financial.personal.shareholder.ShareholderDebtTestUtils.START;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AdvanceId;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.JsonErrors;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.exc.InvalidFormatException;

/**
 * ITA s. 15(2), (2.6), 20(1)(j), 80.4(2), (3)(b) and CRA Folio S3-F1-C1 para. 1.81, worked from the Act before the
 * engine ran, at a prescribed rate of 3% all year (2026 has 365 days): interest is the rate times the days owed over
 * the year's days.
 */
class ShareholderDebtCalculatorTest implements WithAssertions {

    private final ShareholderDebtCalculator calculator = new DefaultShareholderDebtCalculator(
            new Undated<>(
                    PrescribedRates.builder()
                            .status(ReferenceTable.Status.VERIFIED)
                            .sources(List.of())
                            .rates(List.of(PrescribedRates.DatedRate.builder()
                                    .from(LocalDate.parse("2025-01-01"))
                                    .rate(Rate.of("0.03"))
                                    .build()))
                            .build(),
                    TablesUsed.NONE),
            "test");

    /**
     * Lent in 2025, its window closes 2026-12-31 (a year after the year end it was lent in, s. 15(2.6)); repaid
     * 2026-07-01, it isn't income. Owed January 1 to June 30, 181 days: 10,000 x 3% x 181 / 365 = 148.77 (s. 80.4(2)).
     */
    @Test
    void repaidWithinItsWindowCarriesInterestToTheDayBefore() {
        var response = calculator.calculate(request(
                List.of(advance(2025, 10_000)), List.of(repayment(LocalDate.parse("2026-07-01"), 10_000)), null));

        assertThat(response.advances().getFirst().windowCloses()).isEqualTo(LocalDate.parse("2026-12-31"));
        assertThat(response.advances().getFirst().included()).isEqualTo(Money.ZERO);
        assertThat(response.repayments()).singleElement().satisfies(r -> {
            assertThat(r.amount()).isEqualTo(Money.of(10_000));
            assertThat(r.deductible()).isEqualTo(Money.ZERO);
        });
        assertThat(response.benefits()).singleElement().satisfies(b -> {
            assertThat(b.date()).isEqualTo(END);
            assertThat(b.amount()).isEqualTo(Money.of("148.77"));
        });
    }

    /**
     * Lent in 2023, its window closed 2024-12-31, before the start: income for 2023 (s. 15(2)), so repaying it is
     * deducted (s. 20(1)(j)) and it bears no benefit (s. 80.4(3)(b)).
     */
    @Test
    void anAdvanceThatWasIncomeIsDeductedWhenRepaidAndBearsNoBenefit() {
        var response = calculator.calculate(
                request(List.of(advance(2023, 4_000)), List.of(repayment(LocalDate.parse("2026-03-01"), 4_000)), null));

        assertThat(response.advances().getFirst().included()).isEqualTo(Money.of(4_000));
        assertThat(response.repayments().getFirst().deductible()).isEqualTo(Money.of(4_000));
        assertThat(response.benefits()).isEmpty();
    }

    /**
     * 4,000 lent in 2023 (income) and 6,000 in 2025. 5,000 repaid 2026-04-01 goes to the oldest first (para. 1.81):
     * 4,000 deducted, 1,000 of the rest. Called 2026-10-01, the 5,000 left is repaid, none deducted. Interest on the
     * 2025 advance only: 6,000 x 3% x 90 / 365 (January to March) + 5,000 x 3% x 183 / 365 (April to September) =
     * 44.3836 + 75.2055 = 119.59, dated the call.
     */
    @Test
    void repaymentsGoToTheOldestAdvanceFirstAndTheCallRepaysTheRest() {
        var called = LocalDate.parse("2026-10-01");
        var response = calculator.calculate(request(
                List.of(advance(2025, 6_000), advance(2023, 4_000)),
                List.of(repayment(LocalDate.parse("2026-04-01"), 5_000)),
                called));

        assertThat(response.repayments()).hasSize(2);
        assertThat(response.repayments().get(0).deductible()).isEqualTo(Money.of(4_000));
        assertThat(response.repayments().get(0).other()).isEqualTo(Money.of(1_000));
        assertThat(response.repayments().get(1).date()).isEqualTo(called);
        assertThat(response.repayments().get(1).called()).isTrue();
        assertThat(response.repayments().get(1).amount()).isEqualTo(Money.of(5_000));
        assertThat(response.repayments().get(1).deductible()).isEqualTo(Money.ZERO);
        assertThat(response.benefits()).singleElement().satisfies(b -> {
            assertThat(b.date()).isEqualTo(called);
            assertThat(b.amount()).isEqualTo(Money.of("119.59"));
        });
    }

    /**
     * 6,000 and 4,000 lent in 2025, both owed at the start, equally old (para. 1.81 gives them no order), their windows
     * closing 2026-12-31: 4,000 repaid 2026-03-01 repays the smallest (docs/model/shareholder-debts.md, Conventions), so
     * the 6,000 owed at the close is income for 2025, in whichever order the request lists them.
     */
    @Test
    void advancesEquallyOldAreRepaidTheSmallestFirst() {
        var repaid = List.of(repayment(LocalDate.parse("2026-03-01"), 4_000));
        for (var advances : List.of(
                List.of(advance(2025, 6_000), advance(2025, 4_000)),
                List.of(advance(2025, 4_000), advance(2025, 6_000)))) {
            var response =
                    calculator.calculate(request(advances, repaid, null).withEndDate(LocalDate.parse("2027-12-31")));

            assertThat(response.advances())
                    .extracting(ShareholderDebtResponse.Advance::amount, ShareholderDebtResponse.Advance::included)
                    .containsExactly(tuple(Money.of(4_000), Money.ZERO), tuple(Money.of(6_000), Money.of(6_000)));
        }
    }

    /**
     * 4,000 and 6,000 both lent 2035-01-01, after the start, their windows closing 2036-12-31: 6,000 repaid 2035-01-03
     * repays the smallest first (docs/model/shareholder-debts.md, Conventions), all of the 4,000 and 2,000 of the 6,000,
     * so the 4,000 left of the 6,000 at the close is income for 2035, in whichever order the request lists them.
     */
    @Test
    void advancesLentTheSameDayAreRepaidTheSmallestFirst() {
        var lent = LocalDate.parse("2035-01-01");
        var repaid = List.of(repayment(LocalDate.parse("2035-01-03"), 6_000));
        for (var advances : List.of(
                List.of(advance(lent, 6_000), advance(lent, 4_000)),
                List.of(advance(lent, 4_000), advance(lent, 6_000)))) {
            var response = calculator.calculate(request(advances, repaid, null)
                    .withStartDate(LocalDate.parse("2034-12-31"))
                    .withEndDate(LocalDate.parse("2036-12-31")));

            assertThat(response.advances())
                    .extracting(ShareholderDebtResponse.Advance::amount, ShareholderDebtResponse.Advance::included)
                    .containsExactly(tuple(Money.of(4_000), Money.ZERO), tuple(Money.of(6_000), Money.of(4_000)));
        }
    }

    /**
     * Lent in 2025, 10,000, its window closing 2026-12-31: 4,000 repaid 2026-04-01 and 6,000 2027-01-01, a day late.
     * The 6,000 owed at the close is income for 2025 (s. 15(2)), so it bears no benefit (s. 80.4(3)(b)) and its
     * repayment is deducted (s. 20(1)(j)). The benefit is on the 4,000 repaid in time, January 1 to March 31, 2026, 90
     * days: 4,000 x 3% x 90 / 365 = 29.59.
     */
    @Test
    void whatsOwedAtItsWindowsCloseIsIncomeAndDeductedWhenRepaid() {
        var response = calculator.calculate(request(
                        List.of(advance(2025, 10_000)),
                        List.of(
                                repayment(LocalDate.parse("2026-04-01"), 4_000),
                                repayment(LocalDate.parse("2027-01-01"), 6_000)),
                        null)
                .withEndDate(LocalDate.parse("2027-12-31")));

        assertThat(response.advances().getFirst().included()).isEqualTo(Money.of(6_000));
        assertThat(response.repayments())
                .extracting(ShareholderDebtResponse.Repayment::deductible)
                .containsExactly(Money.ZERO, Money.of(6_000));
        assertThat(response.benefits()).singleElement().satisfies(b -> {
            assertThat(b.date()).isEqualTo(END);
            assertThat(b.amount()).isEqualTo(Money.of("29.59"));
        });
    }

    /**
     * Lent in 2026, 10,000, its window closing 2027-12-31, after the end (2026-12-31): whether it's income for 2026
     * turns on what's repaid by then (s. 15(2.6)), the repayments after the end. None: all 10,000 is income for 2026
     * (s. 15(2)), so no benefit (s. 80.4(3)(b)). All of it on 2027-12-31, the window's last day: none is, and the
     * benefit is 10,000 x 3% x 365 / 365 = 300.00. 4,000 on 2027-06-30: 6,000 is, the benefit 4,000 x 3% = 120.00.
     */
    @Test
    void repaymentsAfterTheEndSettleWhatsIncome() {
        var none = calculator.calculate(request(List.of(advance(2026, 10_000)), List.of(), null));
        assertThat(none.advances().getFirst().included()).isEqualTo(Money.of(10_000));
        assertThat(none.benefits()).isEmpty();

        var all = calculator.calculate(request(
                List.of(advance(2026, 10_000)), List.of(repayment(LocalDate.parse("2027-12-31"), 10_000)), null));
        assertThat(all.advances().getFirst().included()).isEqualTo(Money.ZERO);
        assertThat(all.repayments()).isEmpty();
        assertThat(all.benefits())
                .singleElement()
                .satisfies(b -> assertThat(b.amount()).isEqualTo(Money.of("300.00")));

        var part = calculator.calculate(request(
                List.of(advance(2026, 10_000)), List.of(repayment(LocalDate.parse("2027-06-30"), 4_000)), null));
        assertThat(part.advances().getFirst().included()).isEqualTo(Money.of(6_000));
        assertThat(part.benefits())
                .singleElement()
                .satisfies(b -> assertThat(b.amount()).isEqualTo(Money.of("120.00")));
    }

    @Test
    void repayingMoreThanIsOwedIsRefused() {
        var request = request(
                List.of(advance(2026, 10_000)), List.of(repayment(LocalDate.parse("2027-06-30"), 10_001)), null);

        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("repayments");
    }

    /**
     * 10,000 lent 2026-03-01, its year 2026, its window closing 2027-12-31: all of it repaid 2027-06-30, within it, so
     * none is income (s. 15(2.6)). The benefit runs from the day lent, owed at that day's end: March 1 to December 31,
     * 306 days: 10,000 x 3% x 306 / 365 = 251.51 (s. 80.4(2)).
     */
    @Test
    void anAdvanceDuringTheRunBearsInterestFromTheDayLent() {
        var response = calculator.calculate(request(
                List.of(advance(LocalDate.parse("2026-03-01"), 10_000)),
                List.of(repayment(LocalDate.parse("2027-06-30"), 10_000)),
                null));

        assertThat(response.advances().getFirst().windowCloses()).isEqualTo(LocalDate.parse("2027-12-31"));
        assertThat(response.advances().getFirst().included()).isEqualTo(Money.ZERO);
        assertThat(response.benefits())
                .singleElement()
                .satisfies(b -> assertThat(b.amount()).isEqualTo(Money.of("251.51")));
    }

    /**
     * 6,000 owed at the start, lent in 2025, and 4,000 lent 2026-07-01. 6,000 repaid 2026-12-31 goes to the oldest
     * (para. 1.81), the 2025 advance, on its window's last day: none of it income. The 2026 advance's window closes
     * 2027-12-31, after the end, and nothing is repaid after: its 4,000 is income for 2026 (s. 15(2)), bearing no
     * benefit (s. 80.4(3)(b)). The benefit is the 2025 advance's, January 1 to December 30, 364 days: 6,000 x 3% x 364
     * / 365 = 179.51.
     */
    @Test
    void aRepaymentGoesToTheOldestOfTheAdvancesLentByItsDay() {
        var response = calculator.calculate(request(
                List.of(advance(LocalDate.parse("2026-07-01"), 4_000), advance(2025, 6_000)),
                List.of(repayment(LocalDate.parse("2026-12-31"), 6_000)),
                null));

        assertThat(response.advances())
                .extracting(ShareholderDebtResponse.Advance::included)
                .containsExactly(Money.ZERO, Money.of(4_000));
        assertThat(response.repayments().getFirst().deductible()).isEqualTo(Money.ZERO);
        assertThat(response.benefits())
                .singleElement()
                .satisfies(b -> assertThat(b.amount()).isEqualTo(Money.of("179.51")));
    }

    /**
     * 4,000 lent and repaid 2026-07-01: owed at no day's end, it bears no benefit, and repaid within its window it
     * isn't income.
     */
    @Test
    void anAdvanceRepaidTheDayItsLentBearsNothing() {
        var response = calculator.calculate(request(
                List.of(advance(LocalDate.parse("2026-07-01"), 4_000)),
                List.of(repayment(LocalDate.parse("2026-07-01"), 4_000)),
                null));

        assertThat(response.advances().getFirst().included()).isEqualTo(Money.ZERO);
        assertThat(response.repayments())
                .singleElement()
                .satisfies(r -> assertThat(r.amount()).isEqualTo(Money.of(4_000)));
        assertThat(response.benefits()).isEmpty();
    }

    /**
     * Folio S3-F1-C1 para. 1.81: the facts show the 2026-07-01 repayment of 6,000 is for the 2025 advance of 5,000, so it
     * repays that one in full within its window (closing 2026-12-31: none of it income); beyond its balance the facts
     * show nothing, so the other 1,000 goes to the oldest, the 2024 advance of 2,000, income already (its window closed
     * 2025-12-31): deducted (s. 20(1)(j)). The 2025 advance bears interest January 1 to June 30, 181 days: 5,000 x 3% x
     * 181 / 365 = 74.38; the 2024 one, income, none (s. 80.4(3)(b)).
     */
    @Test
    void aRepaymentGoesToTheAdvanceItsForAndWhatsBeyondItToTheOldest() {
        var response = calculator.calculate(request(
                List.of(
                        advance(2024, 2_000).withId(AdvanceId.of("old")),
                        advance(2025, 5_000).withId(AdvanceId.of("mid"))),
                List.of(repayment(LocalDate.parse("2026-07-01"), 6_000).withAdvanceId(AdvanceId.of("mid"))),
                null));

        assertThat(response.advances())
                .extracting(ShareholderDebtResponse.Advance::id, ShareholderDebtResponse.Advance::included)
                .containsExactly(tuple(AdvanceId.of("old"), Money.of(2_000)), tuple(AdvanceId.of("mid"), Money.ZERO));
        assertThat(response.repayments())
                .extracting(ShareholderDebtResponse.Repayment::amount, ShareholderDebtResponse.Repayment::deductible)
                .containsExactly(tuple(Money.of(6_000), Money.of(1_000)));
        assertThat(response.benefits()).extracting(b -> b.amount()).containsExactly(Money.of("74.38"));
    }

    /**
     * A repayment can be for a loan of the shareholder's only: one of the request's advances, lent by its day, a
     * series' borrowing among them (s. 15(2): a loan "received"; para. 1.81). Ids are the advances' own.
     */
    @Test
    void aRepaymentForAnAdvanceThatIsntALoanOnItsDayIsRefused() {
        var owed = advance(2025, 5_000).withId(AdvanceId.of("owed"));
        var later = advance(LocalDate.parse("2026-08-01"), 4_000).withId(AdvanceId.of("later"));
        var repaid = repayment(LocalDate.parse("2026-05-01"), 1_000);
        var none = request(List.of(owed), List.of(repaid.withAdvanceId(AdvanceId.of("other"))), null);
        var notYetLent = request(List.of(owed, later), List.of(repaid.withAdvanceId(AdvanceId.of("later"))), null);
        var twice = request(List.of(owed, later.withId(AdvanceId.of("owed"))), List.of(), null);

        for (var refused : List.of(none, notYetLent)) {
            assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(refused))
                    .isInstanceOf(InvalidRequestException.class)
                    .hasMessageContaining("repayments[0].advanceId");
        }
        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(twice))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("advances[1].id");
        assertThatCode(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(
                        request(List.of(owed, later), List.of(repaid.withAdvanceId(AdvanceId.of("owed"))), null)))
                .doesNotThrowAnyException();
        var borrowing = request(
                List.of(
                        owed,
                        later.withPartOfASeries(true)
                                .withDate(LocalDate.parse("2026-05-01"))
                                .withAmount(Money.of(1_000))),
                List.of(
                        repaid.withPartOfASeries(true),
                        repayment(LocalDate.parse("2026-06-01"), 1_000).withAdvanceId(AdvanceId.of("later"))),
                null);
        assertThatCode(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(borrowing))
                .doesNotThrowAnyException();
    }

    /** An advance's id and a repayment's advanceId name something: a blank one is refused. */
    @Test
    void aBlankIdIsRefused() {
        var blankId = request(List.of(advance(2025, 5_000).withId(AdvanceId.of(""))), List.of(), null);
        var blankName = request(
                List.of(advance(2025, 5_000)),
                List.of(repayment(LocalDate.parse("2026-05-01"), 1_000).withAdvanceId(AdvanceId.of(" "))),
                null);

        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(blankId))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("advances[0].id");
        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(blankName))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("repayments[0].advanceId");
    }

    /**
     * A series' repayment for the advance it names: 4,000 owed from 2024 (income, its window closed 2025-12-31) and
     * 6,000 from 2025. On 2026-04-01 4,000 is repaid in a series, the facts showing it's for the 2025 advance, and
     * re-borrowed in it on 2026-07-01; 6,000 is repaid for the 2025 advance on 2026-12-31, within its window. The
     * series' repayment extinguishes 4,000 of the 2025 advance (para. 1.81: the loan the facts show it's for; S3-F1-C2
     * para. 2.37), repaid in a series, so not excepted (s. 15(2.6)): December 31's repayment repays the 2,000 still owed
     * of it, then the oldest, the 2024 advance's 4,000, which was income (deductible, s. 20(1)(j)); the 2025 advance's
     * 4,000 is income. For s. 80.4(2)(d) the re-borrowing is a debt of its own, never included (s. 80.4(3)(b) doesn't
     * reach it). Not included and owed: the 2025 advance's 2,000 January 1 to June 30 (181 days), with the
     * re-borrowing's 4,000 July 1 to December 30 (183), the re-borrowing's 4,000 December 31 (1): (2,000 x 181 + 6,000 x
     * 183 + 4,000) x 3% / 365 = 120.33 (worked from the Act for the reading of 2026-11-13 before the engine ran on it;
     * 149.92 before, the name repaying the advance in full). Naming none, the series' repayment extinguishes the oldest,
     * the 2024 advance (income, no benefit), and December 31's repays the 2025 advance in full: its 6,000 January 1 to
     * December 30 (364 days) and the re-borrowing's 4,000 July 1 to December 31 (184): (6,000 x 364 + 4,000 x 184) x 3%
     * / 365 = 240.00.
     */
    @Test
    void aSeriesRepaymentExtinguishesTheAdvanceItsForForTheInterest() {
        var named = request(
                List.of(
                        advance(2024, 4_000).withId(AdvanceId.of("old")),
                        advance(2025, 6_000).withId(AdvanceId.of("mid")),
                        advance(LocalDate.parse("2026-07-01"), 4_000).withPartOfASeries(true)),
                List.of(
                        repayment(LocalDate.parse("2026-04-01"), 4_000)
                                .withPartOfASeries(true)
                                .withAdvanceId(AdvanceId.of("mid")),
                        repayment(LocalDate.parse("2026-12-31"), 6_000).withAdvanceId(AdvanceId.of("mid"))),
                null);
        var unnamed = named.withRepayments(List.of(
                named.getRepayments().get(0).withAdvanceId(null),
                named.getRepayments().get(1)));

        var response = calculator.calculate(named);

        assertThat(response.advances())
                .extracting(ShareholderDebtResponse.Advance::id, ShareholderDebtResponse.Advance::included)
                .containsExactly(
                        tuple(AdvanceId.of("old"), Money.of(4_000)), tuple(AdvanceId.of("mid"), Money.of(4_000)));
        assertThat(response.repayments())
                .extracting(ShareholderDebtResponse.Repayment::amount, ShareholderDebtResponse.Repayment::deductible)
                .containsExactly(tuple(Money.of(6_000), Money.of(4_000)));
        assertThat(response.benefits()).extracting(b -> b.amount()).containsExactly(Money.of("120.33"));
        assertThat(calculator.calculate(unnamed).benefits())
                .extracting(b -> b.amount())
                .containsExactly(Money.of("240.00"));
    }

    /** 5,000 owed at the start, 4,000 lent 2026-07-01: 6,000 repaid 2026-05-01 is more than was owed that day. */
    @Test
    void repayingMoreThanIsOwedOnTheDayIsRefused() {
        var request = request(
                List.of(advance(2025, 5_000), advance(LocalDate.parse("2026-07-01"), 4_000)),
                List.of(repayment(LocalDate.parse("2026-05-01"), 6_000)),
                null);

        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("repayments");
    }

    @Test
    void anAdvanceDatedOutsideItsYearOrAfterTheEndIsRefused() {
        var wrongYear = request(
                List.of(advance(LocalDate.parse("2026-07-01"), 4_000).withYear(Year.of(2025))), List.of(), null);
        var afterTheEnd = request(List.of(advance(LocalDate.parse("2027-01-01"), 4_000)), List.of(), null);

        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(wrongYear))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("advances[0].date");
        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(afterTheEnd))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("advances[0].date");
    }

    /**
     * 10,000 of 2025 repaid 2026-06-30 as part of a series: s. 15(2.6)'s series is the repayment with the loans that
     * make it, so a borrowing of the series within the run replaces it: before it (CRA Folio S3-F1-C1 para. 1.85, a
     * new loan's proceeds repaying the old), that day or after (para. 1.84). None is refused, as is one before the
     * start, which the run doesn't see; one before it within the run, or that day, is taken.
     */
    @Test
    void aSeriesRepaymentWithoutABorrowingThatReplacesItWithinTheRunIsRefused() {
        var repaid = LocalDate.parse("2026-06-30");
        var series = repayment(repaid, 10_000).withPartOfASeries(true);
        var none = request(List.of(advance(2025, 10_000)), List.of(series), null);
        var before = request(
                List.of(
                        advance(2025, 10_000),
                        advance(LocalDate.parse("2026-06-01"), 10_000).withPartOfASeries(true)),
                List.of(series),
                null);
        var thatDay = request(
                List.of(advance(2025, 10_000), advance(repaid, 10_000).withPartOfASeries(true)), List.of(series), null);

        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(none))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("repayments[0].partOfASeries");
        var beforeTheStart = request(
                List.of(
                        advance(2025, 10_000),
                        advance(LocalDate.parse("2025-12-01"), 10_000).withPartOfASeries(true)),
                List.of(series),
                null);
        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(beforeTheStart))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("advances[1].date");
        assertThatCode(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(before))
                .doesNotThrowAnyException();
        assertThatCode(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(thatDay))
                .doesNotThrowAnyException();
    }

    /**
     * A series' borrowing replaces what its repayments repaid, no more (s. 15(2.6); Folio S3-F1-C1 Example 7 splits
     * Paul's $39,000 into the $27,000 re-borrowed and the $12,000 repaid). 30,000 of 2025 repaid 2026-06-30 as part of a
     * series and 40,000 borrowed 2026-07-15 in it: the borrowing is refused (10,000 of it is a new loan, to be given as
     * an ordinary advance). 39,000 owed, repaid in the series, 27,000 re-borrowed: the repayment is refused (12,000 of it
     * is a real repayment). Split, 27,000 and 12,000, it's taken.
     */
    @Test
    void aSeriesBorrowingAndRepaymentMustReplaceEachOtherInFull() {
        var repaid = LocalDate.parse("2026-06-30");
        var lent = LocalDate.parse("2026-07-15");
        var more = request(
                List.of(advance(2025, 30_000), advance(lent, 40_000).withPartOfASeries(true)),
                List.of(repayment(repaid, 30_000).withPartOfASeries(true)),
                null);
        var less = request(
                List.of(advance(2025, 39_000), advance(lent, 27_000).withPartOfASeries(true)),
                List.of(repayment(repaid, 39_000).withPartOfASeries(true)),
                null);
        var split = request(
                List.of(advance(2025, 39_000), advance(lent, 27_000).withPartOfASeries(true)),
                List.of(repayment(repaid, 27_000).withPartOfASeries(true), repayment(repaid, 12_000)),
                null);

        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(more))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("advances[1].amount");
        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(less))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("repayments[0].partOfASeries");
        assertThatCode(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(split))
                .doesNotThrowAnyException();
    }

    /**
     * Worked from the Act before the engine ran, on CRA Folio S3-F1-C1 Example 7's facts (Year 4 2025, Year 5 2026):
     * 27,000 of 2025 owed at the start; 18,000 lent 2026-06-01; 27,000 repaid 2026-12-27 as part of a series and
     * re-borrowed 2027-01-06; 45,000 repaid 2027-12-31. Leaving the series out (s. 15(2.6)), the 2025 advance is owed at
     * its window's close, 2026-12-31: all 27,000 included, no benefit on it (s. 80.4(3)(b)); the 2026 one is repaid
     * within its window, none included. For the interest (s. 80.4(2)(d), "during which it was outstanding") the series'
     * repayment extinguishes the oldest debt first (para. 1.81), the 2025 one, so the 18,000 stays outstanding through
     * the gap; the re-borrowing is a debt actually incurred 2027-01-06, never included (s. 15(2) included the 2025 loan,
     * not it), so it bears the benefit while owed, and the 45,000 extinguishes the 18,000 and it on 2027-12-31. 2026,
     * June 1 to December 31, 214 days: 18,000 x 3% x 214 / 365 = 316.60; 2027, 18,000 January 1 to 5 (5 days) and
     * 45,000 January 6 to December 30 (359): (18,000 x 5 + 45,000 x 359) x 3% / 365 = 1,335.21 (worked again from the
     * Act before the engine ran, 2026-11-13).
     */
    @Test
    void aSeriesRepaymentExtinguishesTheOldestDebtFirstForTheInterest() {
        var asked = request(
                        List.of(
                                advance(2025, 27_000),
                                advance(LocalDate.parse("2026-06-01"), 18_000),
                                advance(LocalDate.parse("2027-01-06"), 27_000).withPartOfASeries(true)),
                        List.of(
                                repayment(LocalDate.parse("2026-12-27"), 27_000).withPartOfASeries(true),
                                repayment(LocalDate.parse("2027-12-31"), 45_000)),
                        null)
                .toBuilder()
                .endDate(LocalDate.parse("2027-12-31"))
                .build();

        var response = calculator.calculate(asked);

        assertThat(response.advances())
                .extracting(ShareholderDebtResponse.Advance::included)
                .containsExactly(Money.of(27_000), Money.ZERO);
        assertThat(response.benefits())
                .extracting(b -> b.amount())
                .containsExactly(Money.of("316.60"), Money.of("1335.21"));
    }

    /**
     * Worked from the Act before the engine ran. 30,000 of 2025 owed at the start, 2026-01-01, repaid that day as part
     * of a series and re-borrowed that day, then repaid 2026-12-31 (within its window, none included): a series'
     * borrowing on the start counts from that day as its repayment does, so 30,000 is outstanding January 1 to
     * December 30, 364 days: 30,000 x 3% x 364 / 365 = 897.53.
     */
    @Test
    void aSeriesBorrowingOnTheStartReplacesARepaymentThatDay() {
        var asked = request(
                List.of(advance(2025, 30_000), advance(START, 30_000).withPartOfASeries(true)),
                List.of(repayment(START, 30_000).withPartOfASeries(true), repayment(END, 30_000)),
                null);

        assertThat(calculator.calculate(asked).benefits())
                .singleElement()
                .satisfies(b -> assertThat(b.amount()).isEqualTo(Money.of("897.53")));
    }

    /**
     * Worked from the Act before the engine ran (CRA Folio S3-F1-C1 para. 1.85, "the proceeds of a new loan are used
     * to repay an existing shareholder loan"): 30,000 of 2025 owed at the start; 30,000 borrowed 2026-12-20 as part of
     * a series, the old 30,000 repaid with it 2026-12-27; 30,000 repaid 2026-12-31. The series left out, the 2025
     * advance is repaid within its window, none included. Outstanding (s. 80.4(2)(d)): 30,000 January 1 to December
     * 19, 353 days; both loans, 60,000, December 20 to 26, 7 days; the new 30,000 December 27 to 30, 4 days:
     * 30,000 x 3% x (353 + 14 + 4) / 365 = 914.79.
     */
    @Test
    void aSeriesBorrowingCanComeBeforeTheRepaymentItReplaces() {
        var asked = request(
                List.of(
                        advance(2025, 30_000),
                        advance(LocalDate.parse("2026-12-20"), 30_000).withPartOfASeries(true)),
                List.of(
                        repayment(LocalDate.parse("2026-12-27"), 30_000).withPartOfASeries(true),
                        repayment(END, 30_000)),
                null);

        assertThatCode(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(asked))
                .doesNotThrowAnyException();
        var response = calculator.calculate(asked);
        assertThat(response.advances())
                .singleElement()
                .satisfies(a -> assertThat(a.included()).isEqualTo(Money.ZERO));
        assertThat(response.benefits())
                .singleElement()
                .satisfies(b -> assertThat(b.amount()).isEqualTo(Money.of("914.79")));
    }

    /**
     * Worked from the Act before the engine ran. 10,000 of 2025 owed all 2026 and repaid 2026-12-31, its window's last
     * day: not income. Interest January 1 to December 30, 364 days: 10,000 x 3% x 364 / 365 = 299.18. Interest paid for
     * 2026: 100 on 2026-06-30 and 50 on 2027-01-30, the 30th day after the year's end, count (s. 80.4(2)(e)(i)); 25 on
     * 2027-01-31, the 31st, doesn't: 299.18 - 150 = 149.18. With 400 paid for 2026 by then, nothing: what's paid
     * beyond the interest isn't a benefit's.
     */
    @Test
    void interestPaidByThirtyDaysAfterTheYearReducesItsBenefit() {
        var asked = request(List.of(advance(2025, 10_000)), List.of(repayment(END, 10_000)), null).toBuilder()
                .interestPaid(List.of(
                        interestPaid(LocalDate.parse("2026-06-30"), 100),
                        interestPaid(LocalDate.parse("2027-01-30"), 50),
                        interestPaid(LocalDate.parse("2027-01-31"), 25)))
                .build();

        assertThat(calculator.calculate(asked).benefits())
                .singleElement()
                .satisfies(b -> assertThat(b.amount()).isEqualTo(Money.of("149.18")));
        var allInterestPaid = new ArrayList<>(asked.getInterestPaid());
        allInterestPaid.add(interestPaid(LocalDate.parse("2026-12-31"), 250));
        var paidInFull = asked.toBuilder().interestPaid(allInterestPaid).build();
        assertThat(calculator.calculate(paidInFull).benefits()).isEmpty();
    }

    /**
     * Hand-worked from s. 15(2.6) before the engine ran: the corporation's taxation year ends June 30. Lent 2025-11-30,
     * in its year ending 2026-06-30, the window closes 2027-06-30; repaid that day (after the end), it isn't income,
     * and owed all of 2026 it bears 10,000 x 3% x 365 / 365 = 300.00 (s. 80.4(2)). Repaid a day later, all of it is
     * income for 2025 and bears no benefit (s. 80.4(3)(b)). With December 31 its window would close 2026-12-31.
     */
    @Test
    void aJune30YearEndClosesTheWindowAYearAfterTheJune30ThatEndsTheYearLent() {
        var juneThirty = MonthDay.parse("--06-30");
        var lent = advance(LocalDate.parse("2025-11-30"), 10_000);
        var repaidInTime = request(List.of(lent), List.of(repayment(LocalDate.parse("2027-06-30"), 10_000)), null)
                .withLenderTaxYearEnd(juneThirty);
        var repaidLate = repaidInTime.withRepayments(List.of(repayment(LocalDate.parse("2027-07-01"), 10_000)));

        var inTime = calculator.calculate(repaidInTime);
        assertThat(inTime.advances().getFirst().windowCloses()).isEqualTo(LocalDate.parse("2027-06-30"));
        assertThat(inTime.advances().getFirst().included()).isEqualTo(Money.ZERO);
        assertThat(inTime.benefits())
                .singleElement()
                .satisfies(b -> assertThat(b.amount()).isEqualTo(Money.of("300.00")));
        var late = calculator.calculate(repaidLate);
        assertThat(late.advances().getFirst().included()).isEqualTo(Money.of(10_000));
        assertThat(late.benefits()).isEmpty();
        assertThat(calculator
                        .calculate(repaidInTime.withLenderTaxYearEnd(null))
                        .advances()
                        .getFirst()
                        .windowCloses())
                .isEqualTo(LocalDate.parse("2026-12-31"));
    }

    /** Lent on June 30, the last day of the lender's year: that year's window, a year later; a day after, the next's. */
    @Test
    void anAdvanceLentOnTheYearEndIsOfTheYearEndingThatDay() {
        var request = request(
                        List.of(
                                advance(LocalDate.parse("2026-06-30"), 1_000),
                                advance(LocalDate.parse("2026-07-01"), 1_000)),
                        List.of(),
                        null)
                .withLenderTaxYearEnd(MonthDay.parse("--06-30"));

        assertThat(calculator.calculate(request).advances())
                .extracting(ShareholderDebtResponse.Advance::windowCloses)
                .containsExactly(LocalDate.parse("2027-06-30"), LocalDate.parse("2028-06-30"));
    }

    /** Owed at the start and not dated, where the lender's year ends June 30: its year doesn't say which year it's of. */
    @Test
    void anAdvanceNotDatedIsRefusedWhereTheLendersYearEndsOtherThanDecember31() {
        var request =
                request(List.of(advance(2025, 5_000)), List.of(), null).withLenderTaxYearEnd(MonthDay.parse("--06-30"));

        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("advances[0].date");
    }

    /**
     * Worked from the Act before the engine ran (again for the reading of 2026-11-13: 124.85 before, the name repaying
     * the advance in full). 6,000 of 2024 owed at the start (income, its window closed 2025-12-31) and 4,000 of 2025
     * (window 2026-12-31). Two series' repayments naming different advances: 3,000 for the 2025 one on 2026-03-01, 2,000
     * for the 2024 one on 2026-04-01; re-borrowed in part, 4,000 on 2026-06-01 (March's 3,000 and 1,000 of April's, the
     * earliest first, para. 1.84) and 1,000 on 2026-09-01. 4,000 repaid for the 2025 advance on 2026-12-31, within its
     * window: it repays the 1,000 still owed of it (March's 3,000 was repaid in a series, so not excepted, s. 15(2.6)),
     * then 3,000 of the 2024 advance (oldest), which was income (deductible, s. 20(1)(j)); the 2025 advance's 3,000 is
     * income. Actually owed and not included (s. 80.4(2)(d), (3)(b)): the 2025 advance's 1,000 January 1 to May 31 (151
     * days; April's repayment takes the 2024 advance's included part), the borrowings' 4,000 and 1,000 debts of their own
     * beside it, 5,000 June 1 to August 31 (92) and 6,000 September 1 to December 30 (121); December 31's 4,000 repays
     * the 2025 advance's 1,000, then 3,000 of the 2024 one, the borrowings' 5,000 owed that day (1): (1,000 x 151 +
     * 5,000 x 92 + 6,000 x 121 + 5,000) x 3% / 365 = 110.30.
     */
    @Test
    void twoSeriesRepaymentsNamingDifferentAdvancesReborrowedInPart() {
        var asked = request(
                List.of(
                        advance(2024, 6_000).withId(AdvanceId.of("old")),
                        advance(2025, 4_000).withId(AdvanceId.of("mid")),
                        advance(LocalDate.parse("2026-06-01"), 4_000).withPartOfASeries(true),
                        advance(LocalDate.parse("2026-09-01"), 1_000).withPartOfASeries(true)),
                List.of(
                        repayment(LocalDate.parse("2026-03-01"), 3_000)
                                .withPartOfASeries(true)
                                .withAdvanceId(AdvanceId.of("mid")),
                        repayment(LocalDate.parse("2026-04-01"), 2_000)
                                .withPartOfASeries(true)
                                .withAdvanceId(AdvanceId.of("old")),
                        repayment(END, 4_000).withAdvanceId(AdvanceId.of("mid"))),
                null);

        assertThatCode(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(asked))
                .doesNotThrowAnyException();
        var response = calculator.calculate(asked);
        assertThat(response.advances())
                .extracting(ShareholderDebtResponse.Advance::included)
                .containsExactly(Money.of(6_000), Money.of(3_000));
        assertThat(response.repayments())
                .extracting(ShareholderDebtResponse.Repayment::amount, ShareholderDebtResponse.Repayment::deductible)
                .containsExactly(tuple(Money.of(4_000), Money.of(3_000)));
        assertThat(response.benefits()).extracting(b -> b.amount()).containsExactly(Money.of("110.30"));
    }

    /**
     * Worked from the Act before the engine ran. 5,000 of 2024 (income) and 3,000 of 2025. 3,000 repaid for the 2025
     * advance on 2026-03-31 repays it in full, within its window: not income. 2,000 for it on 2026-06-30 finds nothing
     * owed of it, so para. 1.81's rule gives it to the oldest, the 2024 advance, income: deducted (s. 20(1)(j)). The
     * benefit is the 2025 advance's, January 1 to March 30 (89 days): 3,000 x 3% x 89 / 365 = 21.95.
     */
    @Test
    void aRepaymentForAnAdvanceRepaidInFullGoesToTheOldest() {
        var response = calculator.calculate(request(
                List.of(advance(2024, 5_000), advance(2025, 3_000).withId(AdvanceId.of("mid"))),
                List.of(
                        repayment(LocalDate.parse("2026-03-31"), 3_000).withAdvanceId(AdvanceId.of("mid")),
                        repayment(LocalDate.parse("2026-06-30"), 2_000).withAdvanceId(AdvanceId.of("mid"))),
                null));

        assertThat(response.advances())
                .extracting(ShareholderDebtResponse.Advance::included)
                .containsExactly(Money.of(5_000), Money.ZERO);
        assertThat(response.repayments())
                .extracting(ShareholderDebtResponse.Repayment::amount, ShareholderDebtResponse.Repayment::deductible)
                .containsExactly(tuple(Money.of(3_000), Money.ZERO), tuple(Money.of(2_000), Money.of(2_000)));
        assertThat(response.benefits()).extracting(b -> b.amount()).containsExactly(Money.of("21.95"));
    }

    /**
     * Worked from the Act before the engine ran. 5,000 of 2025 owed at the start (window 2026-12-31); 4,000 lent
     * 2026-07-01 and repaid for it that day: owed at no day's end, it bears nothing and isn't income. The 2025 advance,
     * unpaid at its close, is income for 2025 in full, bearing no benefit (s. 80.4(3)(b)): no benefit at all. Naming
     * none, the 4,000 repays the 2025 advance (oldest), 1,000 of it income and 4,000 not, bearing interest January 1 to
     * June 30 (181 days): 4,000 x 3% x 181 / 365 = 59.51; the 2026 advance's 4,000 is owed at the end, its window
     * closing after it with nothing repaid then: income for 2026.
     */
    @Test
    void aRepaymentForAnAdvanceOnTheDayItsLent() {
        var named = request(
                List.of(
                        advance(2025, 5_000),
                        advance(LocalDate.parse("2026-07-01"), 4_000).withId(AdvanceId.of("new"))),
                List.of(repayment(LocalDate.parse("2026-07-01"), 4_000).withAdvanceId(AdvanceId.of("new"))),
                null);
        var unnamed = named.withRepayments(List.of(repayment(LocalDate.parse("2026-07-01"), 4_000)));

        var response = calculator.calculate(named);
        assertThat(response.advances())
                .extracting(ShareholderDebtResponse.Advance::included)
                .containsExactly(Money.of(5_000), Money.ZERO);
        assertThat(response.benefits()).isEmpty();
        var other = calculator.calculate(unnamed);
        assertThat(other.advances())
                .extracting(ShareholderDebtResponse.Advance::included)
                .containsExactly(Money.of(1_000), Money.of(4_000));
        assertThat(other.benefits()).extracting(b -> b.amount()).containsExactly(Money.of("59.51"));
    }

    /**
     * Worked from the Act before the engine ran, the corporation's taxation year ending June 30. 6,000 lent 2025-03-01
     * (its year ending 2025-06-30: window 2026-06-30) and 4,000 lent 2025-08-01 (year ending 2026-06-30: window
     * 2027-06-30). 4,000 repaid for the later one on 2026-05-01 repays it within its window: not income. The earlier one
     * is owed in full at its close: income for 2025, no benefit. The benefit is the later one's, January 1 to April 30
     * (120 days): 4,000 x 3% x 120 / 365 = 39.45. Naming none, the 4,000 repays the earlier one: 2,000 of it income, and
     * the later one's 4,000 owed at the end, its window closing after it with nothing repaid then: income.
     */
    @Test
    void aRepaymentForAnAdvanceWhereTheLendersYearEndsJune30() {
        var named = request(
                        List.of(
                                advance(LocalDate.parse("2025-03-01"), 6_000),
                                advance(LocalDate.parse("2025-08-01"), 4_000).withId(AdvanceId.of("later"))),
                        List.of(repayment(LocalDate.parse("2026-05-01"), 4_000).withAdvanceId(AdvanceId.of("later"))),
                        null)
                .withLenderTaxYearEnd(MonthDay.parse("--06-30"));
        var unnamed = named.withRepayments(List.of(repayment(LocalDate.parse("2026-05-01"), 4_000)));

        var response = calculator.calculate(named);
        assertThat(response.advances())
                .extracting(ShareholderDebtResponse.Advance::windowCloses, ShareholderDebtResponse.Advance::included)
                .containsExactly(
                        tuple(LocalDate.parse("2026-06-30"), Money.of(6_000)),
                        tuple(LocalDate.parse("2027-06-30"), Money.ZERO));
        assertThat(response.benefits()).extracting(b -> b.amount()).containsExactly(Money.of("39.45"));
        assertThat(calculator.calculate(unnamed).advances())
                .extracting(ShareholderDebtResponse.Advance::included)
                .containsExactly(Money.of(2_000), Money.of(4_000));
    }

    /**
     * Worked from the Act before the engine ran. 5,000 of 2024 (income) and 3,000 of 2025 (window 2026-12-31). 2,000
     * repaid for the 2025 advance on 2026-03-31; the debt called 2026-09-30, within the 2025 advance's window, repaying
     * what's owed: the 2024 advance's 5,000 (income: deducted, s. 20(1)(j)) and the 2025 one's 1,000, none of it income.
     * The benefit is the 2025 advance's, 3,000 January 1 to March 30 (89 days) and 1,000 March 31 to September 29
     * (183): (3,000 x 89 + 1,000 x 183) x 3% / 365 = 36.99, dated the call.
     */
    @Test
    void theCallAfterANamedRepayment() {
        var response = calculator.calculate(request(
                List.of(advance(2024, 5_000), advance(2025, 3_000).withId(AdvanceId.of("mid"))),
                List.of(repayment(LocalDate.parse("2026-03-31"), 2_000).withAdvanceId(AdvanceId.of("mid"))),
                LocalDate.parse("2026-09-30")));

        assertThat(response.advances())
                .extracting(ShareholderDebtResponse.Advance::included)
                .containsExactly(Money.of(5_000), Money.ZERO);
        assertThat(response.repayments())
                .extracting(
                        ShareholderDebtResponse.Repayment::amount,
                        ShareholderDebtResponse.Repayment::deductible,
                        ShareholderDebtResponse.Repayment::called)
                .containsExactly(
                        tuple(Money.of(2_000), Money.ZERO, false), tuple(Money.of(6_000), Money.of(5_000), true));
        assertThat(response.benefits()).singleElement().satisfies(b -> {
            assertThat(b.date()).isEqualTo(LocalDate.parse("2026-09-30"));
            assertThat(b.amount()).isEqualTo(Money.of("36.99"));
        });
    }

    /**
     * Connected persons (ITA s. 15(2)(b), (2.1), s. 80.4(2)(b), (8)): a spouse (affiliated and not at arm's length),
     * child (not at arm's length), and family trust (deemed an individual under s. 104(2)) are subject to the same
     * rules as a shareholder; an arm's-length non-shareholder has no inclusion, no s. 20(1)(j) deduction, and no
     * s. 80.4(2) interest benefit. Worked from the Act at 3% all 2026 (365 days): 4,000 of 2024 included (repaid in full
     * on 2026-04-01, deductible) and 6,000 of 2025 (1,000 repaid 2026-04-01, 5,000 included): 1,000 x 3% x 90 / 365
     * = 7.40.
     */
    @Test
    void connectedIndividualsAndTrustsAreTaxedWhileUnconnectedAreExempt() {
        var base = request(
                List.of(advance(2024, 4_000), advance(2025, 6_000)),
                List.of(repayment(LocalDate.parse("2026-04-01"), 5_000)),
                null);
        var spouse = base.withDebtor(ShareholderDebtRequest.Debtor.builder()
                .notAtArmsLength(true)
                .affiliated(true)
                .build());
        var child = base.withDebtor(
                ShareholderDebtRequest.Debtor.builder().notAtArmsLength(true).build());
        var trust = base.withDebtor(ShareholderDebtRequest.Debtor.builder()
                .type(ShareholderDebtRequest.Debtor.Type.TRUST)
                .notAtArmsLength(true)
                .build());

        for (var subject : List.of(spouse, child, trust)) {
            var response = calculator.calculate(subject);
            assertThat(response.advances())
                    .extracting(ShareholderDebtResponse.Advance::included)
                    .containsExactly(Money.of(4_000), Money.of(5_000));
            assertThat(response.repayments())
                    .singleElement()
                    .satisfies(r -> assertThat(r.deductible()).isEqualTo(Money.of(4_000)));
            assertThat(response.benefits())
                    .singleElement()
                    .satisfies(b -> assertThat(b.amount()).isEqualTo(Money.of("7.40")));
        }

        var unconnected =
                base.withDebtor(ShareholderDebtRequest.Debtor.builder().build());
        var exempt = calculator.calculate(unconnected);
        assertThat(exempt.advances())
                .extracting(ShareholderDebtResponse.Advance::included)
                .containsExactly(Money.ZERO, Money.ZERO);
        assertThat(exempt.repayments()).singleElement().satisfies(r -> {
            assertThat(r.amount()).isEqualTo(Money.of(5_000));
            assertThat(r.deductible()).isEqualTo(Money.ZERO);
        });
        assertThat(exempt.benefits()).isEmpty();
    }

    /**
     * CRA Folio S3-F1-C2 para. 2.32 and S3-F1-C1 para. 1.81: an advance's connection is tested when received and stays
     * with that debt if relationships change; FIFO on a mixed running account repays the oldest advance first. Worked
     * from the Act at 3% all 2026 (365 days): 4,000 of 2024 unconnected (id "old") and 6,000 of 2025 connected (id
     * "mid"); 5,000 repaid 2026-04-01. Unnamed: 4,000 repays "old" first, 1,000 repays "mid", leaving 5,000 of "mid"
     * included and 1,000 bearing 1,000 x 3% x 90 / 365 = 7.40. Naming "mid": 5,000 repays "mid", leaving 1,000 of "mid"
     * included and 5,000 bearing 5,000 x 3% x 90 / 365 = 36.99.
     */
    @Test
    void mixedAccountRespectsPerAdvanceConnectionAndFifo() {
        var connected = ShareholderDebtRequest.Connection.builder()
                .notAtArmsLength(true)
                .affiliated(true)
                .build();
        var base = request(
                        List.of(
                                advance(2024, 4_000).withId(AdvanceId.of("old")),
                                advance(2025, 6_000).withId(AdvanceId.of("mid")).withConnection(connected)),
                        List.of(repayment(LocalDate.parse("2026-04-01"), 5_000)),
                        null)
                .withDebtor(ShareholderDebtRequest.Debtor.builder().build());

        var fifo = calculator.calculate(base);
        assertThat(fifo.advances())
                .extracting(ShareholderDebtResponse.Advance::included)
                .containsExactly(Money.ZERO, Money.of(5_000));
        assertThat(fifo.repayments().getFirst().deductible()).isEqualTo(Money.ZERO);
        assertThat(fifo.benefits())
                .singleElement()
                .satisfies(b -> assertThat(b.amount()).isEqualTo(Money.of("7.40")));

        var named = calculator.calculate(base.withRepayments(
                List.of(repayment(LocalDate.parse("2026-04-01"), 5_000).withAdvanceId(AdvanceId.of("mid")))));
        assertThat(named.advances())
                .extracting(ShareholderDebtResponse.Advance::included)
                .containsExactly(Money.ZERO, Money.of(1_000));
        assertThat(named.benefits())
                .singleElement()
                .satisfies(b -> assertThat(b.amount()).isEqualTo(Money.of("36.99")));
    }

    /**
     * CRA Folio S3-F1-C2 para. 2.32: a loan received while connected stays subject after divorce while unpaid, while a
     * loan received after divorce (unconnected) incurs neither s. 15(2) inclusion nor s. 80.4(2) benefit. Worked from
     * the Act at 3% in 2026 and 2027 (365 days): 10,000 lent 2025 while connected (pre), 6,000 lent 2026-07-01 after
     * divorce (post, unconnected); 4,000 repaid 2026-04-01 (reduces pre to 6,000 included; pre's 4,000 bears 90 days
     * = 29.59), 12,000 repaid 2027-06-30 (6,000 of pre deductible under s. 20(1)(j)).
     */
    @Test
    void earlierLoanStaysSubjectAfterDivorceWhileLaterArmLengthLoanIsExempt() {
        var pre = advance(2025, 10_000).withId(AdvanceId.of("pre"));
        var post = advance(LocalDate.parse("2026-07-01"), 6_000)
                .withId(AdvanceId.of("post"))
                .withConnection(ShareholderDebtRequest.Connection.builder().build());
        var asked = request(
                        List.of(pre, post),
                        List.of(
                                repayment(LocalDate.parse("2026-04-01"), 4_000),
                                repayment(LocalDate.parse("2027-06-30"), 12_000)),
                        null)
                .withEndDate(LocalDate.parse("2027-12-31"))
                .withDebtor(ShareholderDebtRequest.Debtor.builder()
                        .notAtArmsLength(true)
                        .affiliated(true)
                        .build());

        var response = calculator.calculate(asked);
        assertThat(response.advances())
                .extracting(ShareholderDebtResponse.Advance::included)
                .containsExactly(Money.of(6_000), Money.ZERO);
        assertThat(response.repayments())
                .extracting(ShareholderDebtResponse.Repayment::deductible)
                .containsExactly(Money.ZERO, Money.of(6_000));
        assertThat(response.benefits())
                .singleElement()
                .satisfies(b -> assertThat(b.amount()).isEqualTo(Money.of("29.59")));
    }

    /**
     * An explicit debtor in JSON defaults its flags to false (unlike omitting debtor, which defaults to an individual
     * shareholder); corporations (statutorily excluded by ss. 15(2), 80.4(2)) are refused on debtor.type.
     */
    @Test
    void jsonDeserializesDebtorAndConnectionAndRefusesCorporateDebtor() {
        var mapper = Json.mapper();
        var trustJson = """
                {
                  "startDate": "2026-01-01",
                  "endDate": "2026-12-31",
                  "debtor": {
                    "type": "TRUST",
                    "notAtArmsLength": true
                  },
                  "advances": [
                    { "year": 2025, "amount": 6000 },
                    { "year": 2026, "date": "2026-07-01", "amount": 4000, "connection": {} }
                  ]
                }
                """;
        var parsed = mapper.readValue(trustJson, ShareholderDebtRequest.class);
        assertThat(parsed.findDebtor())
                .contains(ShareholderDebtRequest.Debtor.builder()
                        .type(ShareholderDebtRequest.Debtor.Type.TRUST)
                        .notAtArmsLength(true)
                        .build());
        assertThat(parsed.isSubject(parsed.getAdvances().get(0))).isTrue();
        assertThat(parsed.isSubject(parsed.getAdvances().get(1))).isFalse();

        var roundTripped = mapper.readValue(mapper.writeValueAsString(parsed), ShareholderDebtRequest.class);
        assertThat(roundTripped).isEqualTo(parsed);

        var corporateJson = """
                {
                  "startDate": "2026-01-01",
                  "endDate": "2026-12-31",
                  "debtor": {
                    "type": "CORPORATION_RESIDENT_IN_CANADA",
                    "affiliated": true
                  },
                  "advances": [ { "year": 2025, "amount": 6000 } ]
                }
                """;
        assertThatThrownBy(() -> mapper.readValue(corporateJson, ShareholderDebtRequest.class))
                .isInstanceOf(InvalidFormatException.class)
                .satisfies(ex -> assertThat(JsonErrors.of((InvalidFormatException) ex))
                        .singleElement()
                        .satisfies(err -> {
                            assertThat(err.field()).isEqualTo("debtor.type");
                            assertThat(err.message()).isEqualTo("is not a recognized value");
                        }));
    }

    private static ShareholderDebtRequest.InterestPaid interestPaid(LocalDate date, long amount) {
        return ShareholderDebtRequest.InterestPaid.builder()
                .year(Year.of(2026))
                .date(date)
                .amount(Money.of(amount))
                .build();
    }

    private static ShareholderDebtRequest request(
            List<ShareholderDebtRequest.Advance> advances,
            List<ShareholderDebtRequest.Repayment> repayments,
            @Nullable LocalDate called) {
        return ShareholderDebtRequest.builder()
                .startDate(START)
                .endDate(END)
                .callDate(called)
                .advances(advances)
                .repayments(repayments)
                .build();
    }

    private static ShareholderDebtRequest.Advance advance(int year, long amount) {
        return ShareholderDebtRequest.Advance.builder()
                .year(Year.of(year))
                .amount(Money.of(amount))
                .build();
    }

    private static ShareholderDebtRequest.Advance advance(LocalDate lent, long amount) {
        return ShareholderDebtRequest.Advance.builder()
                .year(Year.from(lent))
                .date(lent)
                .amount(Money.of(amount))
                .build();
    }

    private static ShareholderDebtRequest.Repayment repayment(LocalDate date, long amount) {
        return ShareholderDebtRequest.Repayment.builder()
                .date(date)
                .amount(Money.of(amount))
                .build();
    }
}
