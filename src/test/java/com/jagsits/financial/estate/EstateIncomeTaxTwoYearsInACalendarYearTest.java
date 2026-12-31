package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.calculate;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.estate;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.refused;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.TrustType;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * An estate's two taxation years ending in one calendar year, worked from the provisions before the engine ran. Alex
 * died April 15, 2023; the estate's accounts are made up to December 31 (ITA s. 249(1)(b), (5)). It is a graduated rate
 * estate until April 15, 2026, 36 months after the death (s. 248(1) "graduated rate estate" (a)), so the taxation year
 * that began January 1, 2026 is deemed to end then and a new one to begin (s. 249(4.1)(a)(i), (b)), a calendar year's
 * rest (s. 249(1)(c)). Its taxation years end:
 *
 * <pre>
 *   1  2023-12-31      5  2026-12-31      9  2030-12-31
 *   2  2024-12-31      6  2027-12-31
 *   3  2025-12-31      7  2028-12-31
 *   4  2026-04-15      8  2029-12-31
 * </pre>
 *
 * From the fifth on it is taxed at the highest rate (s. 122(1)): $100,000 of interest bears $33,000.00 of federal tax,
 * and its minimum amount is $20,500.00 (s. 127.51: 20.5%, a trust having no exemption), so a minimum tax carryover has
 * $12,500.00 of room (s. 120.2(1)(b)).
 */
class EstateIncomeTaxTwoYearsInACalendarYearTest implements WithAssertions {

    private static final LocalDate DEATH = LocalDate.parse("2023-04-15");

    private static final LocalDate FOURTH = LocalDate.parse("2026-04-15");

    private static final LocalDate FIFTH = LocalDate.parse("2026-12-31");

    /**
     * s. 111(1)(b), (8): the fourth year's capital loss of $10,000 is a net capital loss of $5,000 (s. 38(b):
     * one-half), a loss of the taxation year ending April 15, 2026. The fifth year, ending December 31, 2026, is a
     * later taxation year: of its $10,000 of capital gains $5,000 is taxable (s. 38(a)), line 35 deducts the fourth
     * year's $5,000 against it (s. 111(1.1)(a): A × B/C at one-half over one-half), and its taxable income is its
     * $50,000 of interest, taxed at 33% (s. 122(1)): $16,500.00. Nothing of the loss is left.
     */
    @Test
    void theFirstYearsNetCapitalLossIsClaimedInTheSecond() {
        var fourth = calculate(estate(2026).taxYearEnd(FOURTH).capitalGains(Money.of(-10_000)));

        assertThat(fourth.tax().netCapitalLoss()).isEqualTo(Money.of(5_000));
        assertThat(fourth.tax().netCapitalLosses()).isEqualTo(Map.of(FOURTH, Money.of(5_000)));

        var fifth = calculate(estate(2026)
                .capitalGains(Money.of(10_000))
                .investmentIncome(Money.of(50_000))
                .netCapitalLosses(fourth.tax().netCapitalLosses()));

        assertThat(fifth.tax().netCapitalLossDeduction()).isEqualTo(Money.of(5_000));
        assertThat(fifth.tax().taxableIncome()).isEqualTo(Money.of(50_000));
        assertThat(fifth.tax().federalTaxOnTaxableIncome()).isEqualTo(Money.of(16_500));
        assertThat(fifth.tax().netCapitalLosses()).isEmpty();
    }

    /**
     * A loss year is one of the estate's own taxation years: the fifth year names the fourth's by April 15, 2026, never
     * its own December 31 nor a day no year of the estate's ends on; the fourth may name the fifth's, one of "the three
     * taxation years immediately following" (s. 111(1)(b)), and the eighth's is the fourth after it.
     */
    @Test
    void aLossYearIsOneOfTheEstatesTaxationYears() {
        assertThat(refused(estate(2026).netCapitalLosses(Map.of(FOURTH, Money.of(100)))))
                .isEmpty();
        assertThat(refused(estate(2026).netCapitalLosses(Map.of(FIFTH, Money.of(100)))))
                .containsExactly("netCapitalLosses");
        assertThat(refused(estate(2026).netCapitalLosses(Map.of(day("2026-06-30"), Money.of(100)))))
                .containsExactly("netCapitalLosses");
        assertThat(refused(estate(2026).netCapitalLosses(Map.of(DEATH.minusDays(1), Money.of(100)))))
                .containsExactly("netCapitalLosses");

        assertThat(refused(estate(2026).taxYearEnd(FOURTH).netCapitalLosses(Map.of(FIFTH, Money.of(100)))))
                .isEmpty();
        assertThat(refused(estate(2026).taxYearEnd(FOURTH).netCapitalLosses(Map.of(day("2028-12-31"), Money.of(100)))))
                .isEmpty();
        assertThat(refused(estate(2026).taxYearEnd(FOURTH).netCapitalLosses(Map.of(day("2029-12-31"), Money.of(100)))))
                .containsExactly("netCapitalLosses");
    }

    /**
     * s. 120.2(1)(a): "the 7 taxation years immediately preceding". The first year's additional tax, $1,000, is of the
     * seventh year before the eighth (years 7, 6, 5, 4, 3, 2 and 1), so the year ending December 31, 2029 deducts it,
     * and what a claim of $400 leaves, $600, has no later year and expires. In the ninth, ending December 31, 2030, the
     * first is the eighth year before: nothing of it is deducted, though 2030 is only seven calendar years after 2023,
     * where a trust whose every taxation year is a calendar year still deducts it.
     */
    @Test
    void theCarryoversSevenYearsAreTheEstatesTaxationYears() {
        LocalDate first = LocalDate.parse("2023-12-31");

        var eighth = calculate(estate(2029)
                        .investmentIncome(Money.of(100_000))
                        .minimumTaxCarriedForward(Map.of(first, Money.of(1_000))))
                .tax()
                .minimumTax();
        assertThat(eighth.carryoverApplied()).isEqualTo(Money.of(1_000));
        assertThat(eighth.carryoverExpired()).isEqualTo(Money.ZERO);
        assertThat(eighth.carryoverByYear()).isEmpty();

        var eighthInPart = calculate(estate(2029)
                        .investmentIncome(Money.of(100_000))
                        .minimumTaxCarriedForward(Map.of(first, Money.of(1_000)))
                        .minimumTaxCarryoverClaimed(Money.of(400)))
                .tax()
                .minimumTax();
        assertThat(eighthInPart.carryoverApplied()).isEqualTo(Money.of(400));
        assertThat(eighthInPart.carryoverExpired()).isEqualTo(Money.of(600));
        assertThat(eighthInPart.carryoverForNextYear()).isEqualTo(Money.ZERO);

        var ninth = calculate(estate(2030)
                        .investmentIncome(Money.of(100_000))
                        .minimumTaxCarriedForward(Map.of(first, Money.of(1_000))))
                .tax()
                .minimumTax();
        assertThat(ninth.carryoverApplied()).isEqualTo(Money.ZERO);
        assertThat(ninth.carryoverExpired()).isEqualTo(Money.of(1_000));
        assertThat(ninth.carryoverByYear()).isEmpty();
        assertThat(refused(estate(2030)
                        .investmentIncome(Money.of(100_000))
                        .minimumTaxCarriedForward(Map.of(first, Money.of(1_000)))
                        .minimumTaxCarryoverClaimed(Money.of("0.01"))))
                .containsExactly("minimumTaxCarryoverClaimed");

        var calendarYears = calculate(EstateIncomeTaxRequest.builder()
                        .year(Year.of(2030))
                        .trustType(TrustType.INTER_VIVOS_TRUST)
                        .investmentIncome(Money.of(100_000))
                        .minimumTaxCarriedForward(Map.of(first, Money.of(1_000))))
                .tax()
                .minimumTax();
        assertThat(calendarYears.carryoverApplied()).isEqualTo(Money.of(1_000));
    }

    /**
     * The fourth and the fifth years' additional taxes are two years' (s. 120.2(1)(a), (3)), each under its own last
     * day: the sixth year, ending December 31, 2027, claiming $400 of the fourth's $300 and the fifth's $200, takes the
     * fourth's whole and $100 of the fifth's, the oldest first, and carries the fifth's other $100.
     */
    @Test
    void theTwoYearsAdditionalTaxesAreCarriedApart() {
        var sixth = calculate(estate(2027)
                        .investmentIncome(Money.of(100_000))
                        .minimumTaxCarriedForward(Map.of(FOURTH, Money.of(300), FIFTH, Money.of(200)))
                        .minimumTaxCarryoverClaimed(Money.of(400)))
                .tax()
                .minimumTax();

        assertThat(sixth.carryoverApplied()).isEqualTo(Money.of(400));
        assertThat(sixth.carryoverExpired()).isEqualTo(Money.ZERO);
        assertThat(sixth.carryoverByYear()).isEqualTo(Map.of(FIFTH, Money.of(100)));
    }

    /**
     * A lump carryover is the taxation year immediately preceding's (s. 120.2(1)(a)): the first year of the estate of
     * someone who died April 15, 2026, ending that December 31, has none before it; its second has. In Alex's
     * estate's fifth year the lump is the fourth's, deducted up to the room, $12,500, the rest carried under the
     * fourth's last day.
     */
    @Test
    void aLumpCarryoverIsOfTheYearBefore() {
        var laterEstate = EstateIncomeTaxRequest.builder()
                .trustType(TrustType.GRADUATED_RATE_ESTATE)
                .dateOfDeath(day("2026-04-15"))
                .minimumTaxCarryover(Money.of(100));
        assertThat(refused(laterEstate.year(Year.of(2026)))).containsExactly("minimumTaxCarryover");
        assertThat(refused(laterEstate.year(Year.of(2027)))).isEmpty();

        var fifth = calculate(estate(2026).investmentIncome(Money.of(100_000)).minimumTaxCarryover(Money.of(15_000)))
                .tax()
                .minimumTax();
        assertThat(fifth.carryoverApplied()).isEqualTo(Money.of(12_500));
        assertThat(fifth.carryoverByYear()).isEqualTo(Map.of(FOURTH, Money.of(2_500)));
    }

    /**
     * s. 249(5): the estate's accounts are made up to one day of the year, "no change in the time when that period
     * ends" made without the Minister's concurrence. The fifth year's return, after the last of them, doesn't say which
     * day, so its loss years and carryover years say it between them: years ended June 30, 2024 and June 30, 2025
     * stand together, in one map or across two, and with the fourth's April 15, 2026, the day s. 249(4.1) ended it.
     * June 30, 2024 beside September 30, 2025 can't both be years of the estate's, and the provision doesn't say which
     * is wrong: every map naming either is refused, one naming only a later year is not. So years ended December 31 of
     * 2024 and 2025 beside one ended June 30, 2023 are refused with it, wherever each is given. The third year's
     * return, of the year ended December 31, 2025, says the day itself: there the year ended June 30, 2023 alone is
     * refused.
     */
    @Test
    void theEstatesFiscalPeriodsEndOnOneDayOfTheYear() {
        assertThat(refused(estate(2026)
                        .netCapitalLosses(Map.of(
                                day("2024-06-30"),
                                Money.of(100),
                                day("2025-06-30"),
                                Money.of(100),
                                FOURTH,
                                Money.of(100)))
                        .minimumTaxCarriedForward(Map.of(day("2025-06-30"), Money.of(100)))))
                .isEmpty();
        assertThat(refused(estate(2026)
                        .netCapitalLosses(Map.of(
                                day("2024-06-30"), Money.of(100),
                                day("2025-09-30"), Money.of(100)))))
                .containsExactly("netCapitalLosses");
        assertThat(refused(estate(2026)
                        .netCapitalLosses(Map.of(day("2024-06-30"), Money.of(100)))
                        .nonCapitalLosses(Map.of(day("2025-09-30"), Money.of(100)))
                        .minimumTaxCarriedForward(Map.of(day("2025-09-30"), Money.of(100)))))
                .containsExactlyInAnyOrder("netCapitalLosses", "nonCapitalLosses", "minimumTaxCarriedForward");
        assertThat(refused(estate(2026)
                        .netCapitalLosses(Map.of(day("2024-06-30"), Money.of(100)))
                        .nonCapitalLosses(Map.of(day("2023-09-30"), Money.of(100)))
                        .minimumTaxCarriedForward(Map.of(FOURTH, Money.of(100)))))
                .containsExactlyInAnyOrder("netCapitalLosses", "nonCapitalLosses");
        assertThat(refused(estate(2026)
                        .netCapitalLosses(Map.of(
                                day("2024-12-31"), Money.of(100),
                                day("2025-12-31"), Money.of(100)))
                        .nonCapitalLosses(Map.of(day("2023-06-30"), Money.of(100)))))
                .containsExactlyInAnyOrder("netCapitalLosses", "nonCapitalLosses");

        assertThat(refused(estate(2025)
                        .netCapitalLosses(Map.of(day("2024-12-31"), Money.of(100)))
                        .nonCapitalLosses(Map.of(day("2023-06-30"), Money.of(100)))))
                .containsExactly("nonCapitalLosses");
    }

    /**
     * s. 249(5) of accounts made up in February. Sam died March 10, 2023; the return is of the year ended February 28,
     * 2025. The year before it ended February 28, 2024, if the accounts are made up to the 28th (a second period from
     * February 29, 2024, twelve months), or February 29, 2024, if to the month's last day: either stands, the return's
     * own day not telling them apart, but one year ended in February 2024, so the two together are refused, each on
     * its map.
     */
    @Test
    void oneYearEndsInAFebruary() {
        var second = EstateIncomeTaxRequest.builder()
                .year(Year.of(2025))
                .trustType(TrustType.GRADUATED_RATE_ESTATE)
                .dateOfDeath(day("2023-03-10"))
                .taxYearEnd(day("2025-02-28"));

        assertThat(refused(second.netCapitalLosses(Map.of(day("2024-02-28"), Money.of(100)))))
                .isEmpty();
        assertThat(refused(
                        second.netCapitalLosses(Map.of()).nonCapitalLosses(Map.of(day("2024-02-29"), Money.of(100)))))
                .isEmpty();
        assertThat(refused(second.netCapitalLosses(Map.of(day("2024-02-28"), Money.of(100)))))
                .containsExactlyInAnyOrder("netCapitalLosses", "nonCapitalLosses");
    }

    /**
     * A trust created March 1, 2026 has no taxation year before 2026: a lump carryover, the year before's (s.
     * 120.2(1)(a)), is none in its first year, and no loss or carryover is of 2025. One created a year sooner has both.
     */
    @Test
    void aTrustsFirstYearIsTheOneItWasCreatedIn() {
        var created2026 = EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .trustType(TrustType.INTER_VIVOS_TRUST)
                .trustCreated(day("2026-03-01"));
        assertThat(refused(created2026.minimumTaxCarryover(Money.of(100)))).containsExactly("minimumTaxCarryover");
        assertThat(refused(created2026
                        .minimumTaxCarryover(Money.ZERO)
                        .netCapitalLosses(Map.of(day("2025-12-31"), Money.of(100)))
                        .nonCapitalLosses(Map.of(day("2025-12-31"), Money.of(100)))
                        .minimumTaxCarriedForward(Map.of(day("2025-12-31"), Money.of(100)))))
                .containsExactlyInAnyOrder("netCapitalLosses", "nonCapitalLosses", "minimumTaxCarriedForward");

        var created2025 = EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .trustType(TrustType.INTER_VIVOS_TRUST)
                .trustCreated(day("2025-03-01"));
        assertThat(refused(created2025.minimumTaxCarryover(Money.of(100)))).isEmpty();
        assertThat(refused(created2025
                        .minimumTaxCarryover(Money.ZERO)
                        .netCapitalLosses(Map.of(day("2025-12-31"), Money.of(100)))
                        .nonCapitalLosses(Map.of(day("2025-12-31"), Money.of(100)))
                        .minimumTaxCarriedForward(Map.of(day("2025-12-31"), Money.of(100)))))
                .isEmpty();
    }

    /**
     * The fourth year, which s. 249(4.1) ended April 15, 2026, began the day after the accounts' day, December 31,
     * 2025: its lump carryover is the year ended then, where a loss year names the accounts' day. On $1,000,000 of
     * interest the graduated rates' federal tax (33% of what is past the top threshold, under $260,000, alone over
     * $244,000) is above the minimum amount, $205,000 (s. 127.51: 20.5%, no exemption for a trust), so the $40 claimed
     * of $100 is deducted (s. 120.2(1)(b)) and $60 is left under December 31, 2025.
     */
    @Test
    void theShortYearsLumpCarryoverIsOfTheAccountsYearBefore() {
        var fourth = calculate(estate(2026)
                        .taxYearEnd(FOURTH)
                        .investmentIncome(Money.of(1_000_000))
                        .netCapitalLosses(Map.of(day("2024-12-31"), Money.of(100)))
                        .minimumTaxCarryover(Money.of(100))
                        .minimumTaxCarryoverClaimed(Money.of(40)))
                .tax()
                .minimumTax();

        assertThat(fourth.carryoverApplied()).isEqualTo(Money.of(40));
        assertThat(fourth.carryoverByYear()).isEqualTo(Map.of(day("2025-12-31"), Money.of(60)));
        assertThat(fourth.additionalTaxes()).isEqualTo(Money.ZERO);
    }

    /**
     * The fourth year's return naming no loss year doesn't say what day the accounts are made up to. Its lump carryover
     * is of the year before, which ended within the twelve months before April 15, 2026 (s. 249(5): a period of at
     * most twelve months), and the $60 its claim of $40 leaves of $100 is carried under the first day of those, April
     * 15, 2025, a convention's key. The fifth year's return takes that key beside a loss year naming the accounts'
     * day, December 31, 2024: it is the year immediately before the fourth whatever that day. On $100,000 of interest
     * the fifth year has $12,500.00 of room, so the $60 is deducted (s. 120.2(1)). Left unclaimed, it is of the
     * seventh taxation year before the one ended December 31, 2031 (2030, 2029, 2028, 2027, 2026, April 15, 2026, and
     * it), deducted then, and of the eighth before the next, expired there (s. 120.2(1)(a)): as the year ended December
     * 31, 2025 is.
     */
    @Test
    void theNextReturnTakesTheShortYearsCarryoverUnderItsConventionsKey() {
        LocalDate convention = day("2025-04-15");
        var fourth = calculate(estate(2026)
                        .taxYearEnd(FOURTH)
                        .investmentIncome(Money.of(1_000_000))
                        .minimumTaxCarryover(Money.of(100))
                        .minimumTaxCarryoverClaimed(Money.of(40)))
                .tax()
                .minimumTax();
        assertThat(fourth.carryoverByYear()).isEqualTo(Map.of(convention, Money.of(60)));

        var fifth = calculate(estate(2026)
                        .investmentIncome(Money.of(100_000))
                        .netCapitalLosses(Map.of(day("2024-12-31"), Money.of(100)))
                        .minimumTaxCarriedForward(fourth.carryoverByYear()))
                .tax()
                .minimumTax();
        assertThat(fifth.carryoverApplied()).isEqualTo(Money.of(60));
        assertThat(fifth.carryoverByYear()).isEmpty();

        for (LocalDate key : List.of(convention, day("2025-12-31"))) {
            var seventhAfter = calculate(estate(2031)
                            .investmentIncome(Money.of(100_000))
                            .netCapitalLosses(Map.of(day("2024-12-31"), Money.of(100)))
                            .minimumTaxCarriedForward(Map.of(key, Money.of(60))))
                    .tax()
                    .minimumTax();
            assertThat(seventhAfter.carryoverApplied()).isEqualTo(Money.of(60));

            var eighthAfter = calculate(estate(2032)
                            .investmentIncome(Money.of(100_000))
                            .netCapitalLosses(Map.of(day("2024-12-31"), Money.of(100)))
                            .minimumTaxCarriedForward(Map.of(key, Money.of(60))))
                    .tax()
                    .minimumTax();
            assertThat(eighthAfter.carryoverApplied()).isEqualTo(Money.ZERO);
            assertThat(eighthAfter.carryoverExpired()).isEqualTo(Money.of(60));
        }
    }

    /** Without the death a graduated rate estate's years can't be told: only the missing date is reported. */
    @Test
    void aGraduatedRateEstatesYearsNeedItsDeath() {
        assertThat(refused(EstateIncomeTaxRequest.builder()
                        .year(Year.of(2026))
                        .netCapitalLosses(Map.of(day("2025-06-30"), Money.of(100)))
                        .minimumTaxCarriedForward(Map.of(day("2025-06-30"), Money.of(100)))))
                .containsExactly("dateOfDeath");
    }
}
