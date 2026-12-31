package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.calculate;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.estate;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.refused;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.trust;

import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.TrustType;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A trust's non-capital losses by their loss year, worked from the provisions before the engine ran: ITA s. 111(1)(a)
 * deducts "such portion as the taxpayer may claim" of its "non-capital losses for the 20 taxation years immediately
 * preceding and the 3 taxation years immediately following the year", and s. 111(3)(b)(i) none of a year's loss until
 * the losses of the years before it are deducted.
 */
class EstateIncomeTaxNonCapitalLossYearsTest implements WithAssertions {

    private static final String LINE_34 = "T3 line 34";

    /**
     * A trust with $10,000 of interest in 2026 and losses of $3,000 (2023), $4,000 (2024) and $5,000 (2025). Line 34
     * left out is the $10,000 its income can use: 2023's $3,000, 2024's $4,000 and $3,000 of 2025's, which keeps
     * $2,000. A claim of $5,000 takes 2023's $3,000 and $2,000 of 2024's: 2024 keeps $2,000 and 2025 its $5,000, and
     * taxable income is $5,000.
     */
    @Test
    void theOldestLossIsDeductedFirst() {
        var losses = trust(2026)
                .investmentIncome(Money.of(10_000))
                .nonCapitalLosses(Map.of(
                        day("2025-12-31"),
                        Money.of(5_000),
                        day("2023-12-31"),
                        Money.of(3_000),
                        day("2024-12-31"),
                        Money.of(4_000)));

        var whole = calculate(losses).tax();
        assertThat(whole.nonCapitalLossDeduction()).isEqualTo(Money.of(10_000));
        assertThat(whole.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(whole.nonCapitalLosses()).isEqualTo(Map.of(day("2025-12-31"), Money.of(2_000)));

        var inPart = calculate(losses.nonCapitalLossDeduction(Money.of(5_000)));
        assertThat(inPart.tax().nonCapitalLossDeduction()).isEqualTo(Money.of(5_000));
        assertThat(inPart.tax().taxableIncome()).isEqualTo(Money.of(5_000));
        assertThat(inPart.tax().nonCapitalLosses())
                .containsExactly(
                        Map.entry(day("2024-12-31"), Money.of(2_000)), Map.entry(day("2025-12-31"), Money.of(5_000)));
        assertThat(inPart.warnings()).isEmpty();
    }

    /**
     * A trust whose every taxation year is a calendar year, in 2027: 2007 is the twentieth taxation year before it,
     * 2006 the twenty-first. Of $1,000 lost in 2006 and $2,000 in 2007 only 2007's is deductible, so against $10,000
     * of interest line 34 is $2,000 and taxable income $8,000; 2006's $1,000 has expired, and a claim of a cent past
     * $2,000 is refused. In 2026, 2006 was the twentieth year before: its $1,000 is deducted.
     */
    @Test
    void aLossIsDeductedInTheTwentyTaxationYearsAfterItsOwn() {
        var in2027 = trust(2027)
                .investmentIncome(Money.of(10_000))
                .nonCapitalLosses(Map.of(day("2006-12-31"), Money.of(1_000), day("2007-12-31"), Money.of(2_000)));

        var filed = calculate(in2027);
        assertThat(filed.tax().nonCapitalLossDeduction()).isEqualTo(Money.of(2_000));
        assertThat(filed.tax().taxableIncome()).isEqualTo(Money.of(8_000));
        assertThat(filed.tax().nonCapitalLosses()).isEmpty();
        assertThat(expired(filed)).containsExactly(Money.of(1_000));
        assertThat(refused(in2027.nonCapitalLossDeduction(Money.of("2000.01"))))
                .containsExactly("nonCapitalLossDeduction");
        assertThat(refused(in2027.nonCapitalLossDeduction(Money.of(2_000)))).isEmpty();

        var in2026 = calculate(trust(2026)
                .investmentIncome(Money.of(10_000))
                .nonCapitalLosses(Map.of(day("2006-12-31"), Money.of(1_000))));
        assertThat(in2026.tax().nonCapitalLossDeduction()).isEqualTo(Money.of(1_000));
        assertThat(in2026.warnings()).isEmpty();
    }

    /**
     * What a claim leaves of a loss twenty taxation years old has no later year to be deducted in: in 2027, a claim of
     * $500 of 2007's $2,000 leaves $1,500, which expires with the year, while what it would leave of 2008's carries on.
     * The twenty years are for losses of the 2006 and later taxation years (S.C. 2006, c. 4, s. 57(4)): 2005's had
     * the ten taxation years after its own (S.C. 2005, c. 19, s. 20(1), (3)), the last of them 2015, so in 2025 it has
     * long expired.
     */
    @Test
    void whatIsLeftOfALossTwentyYearsOldExpiresWithTheYear() {
        var filed = calculate(trust(2027)
                .investmentIncome(Money.of(10_000))
                .nonCapitalLosses(Map.of(day("2007-12-31"), Money.of(2_000), day("2008-12-31"), Money.of(700)))
                .nonCapitalLossDeduction(Money.of(500)));

        assertThat(filed.tax().nonCapitalLossDeduction()).isEqualTo(Money.of(500));
        assertThat(filed.tax().nonCapitalLosses()).isEqualTo(Map.of(day("2008-12-31"), Money.of(700)));
        assertThat(expired(filed)).containsExactly(Money.of(1_500));

        var before2006 = calculate(trust(2025)
                .investmentIncome(Money.of(10_000))
                .nonCapitalLosses(Map.of(day("2005-12-31"), Money.of(900))));
        assertThat(before2006.tax().nonCapitalLossDeduction()).isEqualTo(Money.ZERO);
        assertThat(expired(before2006)).containsExactly(Money.of(900));
    }

    /**
     * Line 34 is a claim only where there is a loss to claim, "such portion as the taxpayer may claim" of the losses of
     * the 20 taxation years immediately preceding (s. 111(1)(a)). A trust whose only loss in 2027 is 2006's $1,000, of
     * the twenty-first year before, has none: the return left to choose makes no election on line 34, deducts nothing
     * and warns that the $1,000 expired. With 2007's $2,000 beside it, it elects line 34 at $2,000.
     */
    @Test
    void aTrustWhoseEveryLossHasExpiredElectsNothingOnLine34() {
        var expired = calculate(trust(2027)
                .investmentIncome(Money.of(10_000))
                .nonCapitalLosses(Map.of(day("2006-12-31"), Money.of(1_000))));
        assertThat(expired.tax().elections()).extracting(ElectionMade::election).doesNotContain(LINE_34);
        assertThat(expired.tax().nonCapitalLossDeduction()).isEqualTo(Money.ZERO);
        assertThat(expired.tax().taxableIncome()).isEqualTo(Money.of(10_000));
        assertThat(expired(expired)).containsExactly(Money.of(1_000));

        var claimable = calculate(trust(2027)
                .investmentIncome(Money.of(10_000))
                .nonCapitalLosses(Map.of(day("2006-12-31"), Money.of(1_000), day("2007-12-31"), Money.of(2_000))));
        assertThat(claimable.tax().elections())
                .filteredOn(made -> made.election().equals(LINE_34))
                .extracting(ElectionMade::amount)
                .containsExactly(Money.of(2_000));
    }

    /**
     * The twenty years are the trust's own taxation years. Alex died April 15, 2023; the estate's accounts are made up
     * to December 31, and its fourth taxation year ended April 15, 2026, 36 months after the death (s. 249(4.1)), its
     * fifth that December 31. Its years end 2023-12-31 (1), 2024-12-31 (2), 2025-12-31 (3), 2026-04-15 (4), 2026-12-31
     * (5) and each December 31 after: the nth, from the fifth, in the year 2021 + n. A loss of the first year is
     * deductible up to the twenty-first, ending December 31, 2042; in the twenty-second, ending December 31, 2043, it
     * is twenty-one taxation years old, though 2043 is the twentieth calendar year after 2023, in which a trust with
     * calendar years still deducts a loss of 2023.
     */
    @Test
    void theTwentyYearsCountTwoTaxationYearsEndingInOneCalendarYear() {
        LocalDate first = day("2023-12-31");

        var twentyFirst = calculate(
                estate(2042).investmentIncome(Money.of(10_000)).nonCapitalLosses(Map.of(first, Money.of(4_000))));
        assertThat(twentyFirst.tax().nonCapitalLossDeduction()).isEqualTo(Money.of(4_000));
        assertThat(twentyFirst.warnings()).isEmpty();

        var twentySecond = calculate(
                estate(2043).investmentIncome(Money.of(10_000)).nonCapitalLosses(Map.of(first, Money.of(4_000))));
        assertThat(twentySecond.tax().nonCapitalLossDeduction()).isEqualTo(Money.ZERO);
        assertThat(twentySecond.tax().taxableIncome()).isEqualTo(Money.of(10_000));
        assertThat(expired(twentySecond)).containsExactly(Money.of(4_000));
        assertThat(refused(estate(2043)
                        .investmentIncome(Money.of(10_000))
                        .nonCapitalLosses(Map.of(first, Money.of(4_000)))
                        .nonCapitalLossDeduction(Money.of("0.01"))))
                .containsExactly("nonCapitalLossDeduction");

        var calendarYears = calculate(
                trust(2043).investmentIncome(Money.of(10_000)).nonCapitalLosses(Map.of(first, Money.of(4_000))));
        assertThat(calendarYears.tax().nonCapitalLossDeduction()).isEqualTo(Money.of(4_000));
    }

    /**
     * A testamentary trust that is no estate had fiscal periods until its year was deemed to end "immediately after
     * 2015" (s. 249(4.1)(a)(ii)), so a loss year before 2016 ends on any day and its years since are counted with the
     * short one that ended December 31, 2015. From the year ended June 30, 2006: nine to June 30, 2015, the short one
     * the tenth, 2016 the eleventh, so 2025 is the twentieth, the last to deduct its loss; in 2026, the twenty-first,
     * it has expired, though 2026 is the twentieth calendar year after 2006, whose December 31 loss an inter vivos
     * trust still deducts. A net capital loss of a fiscal period before 2016 is one of its taxation years' too; from
     * 2016 its years end December 31. An estate of a death April 15, 2012, past its 36 months before 2016, had fiscal
     * periods to the end of 2015 as well (s. 249(4.1)(a)(i): "the first time after 2015").
     */
    @Test
    void aTestamentaryTrustsLossYearsBefore2016AreFiscalPeriods() {
        LocalDate june2006 = day("2006-06-30");

        assertThat(calculate(testamentary(2025)
                                .investmentIncome(Money.of(10_000))
                                .nonCapitalLosses(Map.of(june2006, Money.of(4_000))))
                        .tax()
                        .nonCapitalLossDeduction())
                .isEqualTo(Money.of(4_000));
        var in2026 = calculate(testamentary(2026)
                .investmentIncome(Money.of(10_000))
                .nonCapitalLosses(Map.of(june2006, Money.of(4_000))));
        assertThat(in2026.tax().nonCapitalLossDeduction()).isEqualTo(Money.ZERO);
        assertThat(expired(in2026)).containsExactly(Money.of(4_000));
        assertThat(calculate(trust(2026)
                                .investmentIncome(Money.of(10_000))
                                .nonCapitalLosses(Map.of(day("2006-12-31"), Money.of(4_000))))
                        .tax()
                        .nonCapitalLossDeduction())
                .isEqualTo(Money.of(4_000));

        assertThat(refused(testamentary(2026).netCapitalLosses(Map.of(day("2014-06-30"), Money.of(100)))))
                .isEmpty();
        assertThat(refused(testamentary(2026).netCapitalLosses(Map.of(day("2016-06-30"), Money.of(100)))))
                .containsExactly("netCapitalLosses");
        assertThat(refused(trust(2026).netCapitalLosses(Map.of(day("2014-06-30"), Money.of(100)))))
                .containsExactly("netCapitalLosses");

        var oldEstate = EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .trustType(TrustType.GRADUATED_RATE_ESTATE)
                .dateOfDeath(day("2012-04-15"));
        assertThat(refused(oldEstate.netCapitalLosses(Map.of(day("2015-06-30"), Money.of(100)))))
                .isEmpty();
    }

    /**
     * The year's own loss is a loss of the taxation year the return is for: $3,000 of interest paid on money borrowed
     * to earn $1,000 of interest (s. 20(1)(c)) is a loss from property of $2,000, the year's non-capital loss (s.
     * 111(8): E − F, F nil), carried under the year's last day beside what earlier years left.
     */
    @Test
    void theYearsOwnLossIsCarriedUnderItsLastDay() {
        var filed = calculate(trust(2026)
                .investmentIncome(Money.of(1_000))
                .carryingCharges(Money.of(3_000))
                .nonCapitalLosses(Map.of(day("2024-12-31"), Money.of(600))));

        assertThat(filed.tax().nonCapitalLossDeduction()).isEqualTo(Money.ZERO);
        assertThat(filed.tax().nonCapitalLosses())
                .containsExactly(
                        Map.entry(day("2024-12-31"), Money.of(600)), Map.entry(day("2026-12-31"), Money.of(2_000)));
    }

    /**
     * A loss year is a taxation year of the trust's own, by its last day: one before the year or one of "the 3
     * taxation years immediately following" (s. 111(1)(a)), never the year itself, whose loss the return works out. The
     * estate's fourth year, ending April 15, 2026, is followed by those ending December 31 of 2026, 2027 and 2028.
     */
    @Test
    void aLossYearIsOneOfTheTrustsTaxationYears() {
        assertThat(refused(trust(2026).nonCapitalLosses(Map.of(day("2025-12-31"), Money.of(100)))))
                .isEmpty();
        assertThat(refused(trust(2026).nonCapitalLosses(Map.of(day("2025-06-30"), Money.of(100)))))
                .containsExactly("nonCapitalLosses");
        assertThat(refused(trust(2026).nonCapitalLosses(Map.of(day("2026-12-31"), Money.of(100)))))
                .containsExactly("nonCapitalLosses");
        assertThat(refused(trust(2026).nonCapitalLosses(Map.of(day("2029-12-31"), Money.of(100)))))
                .isEmpty();
        assertThat(refused(trust(2026).nonCapitalLosses(Map.of(day("2030-12-31"), Money.of(100)))))
                .containsExactly("nonCapitalLosses");

        LocalDate fourth = day("2026-04-15");
        assertThat(refused(estate(2026).nonCapitalLosses(Map.of(fourth, Money.of(100)))))
                .isEmpty();
        assertThat(refused(estate(2026).taxYearEnd(fourth).nonCapitalLosses(Map.of(day("2028-12-31"), Money.of(100)))))
                .isEmpty();
        assertThat(refused(estate(2026).taxYearEnd(fourth).nonCapitalLosses(Map.of(day("2029-12-31"), Money.of(100)))))
                .containsExactly("nonCapitalLosses");
    }

    /**
     * A loss of a following year, carried back (s. 111(1)(a)), is deducted after those of the years before: 2025's $300
     * first, then $700 of 2027's $1,000 against $1,000 of income in 2026, 2027 keeping $300.
     */
    @Test
    void aFollowingYearsLossIsDeductedAfterTheEarlierYears() {
        var filed = calculate(trust(2026)
                .investmentIncome(Money.of(1_000))
                .nonCapitalLosses(Map.of(day("2027-12-31"), Money.of(1_000), day("2025-12-31"), Money.of(300))));

        assertThat(filed.tax().nonCapitalLossDeduction()).isEqualTo(Money.of(1_000));
        assertThat(filed.tax().nonCapitalLosses()).isEqualTo(Map.of(day("2027-12-31"), Money.of(300)));
    }

    /** The amounts the return warns have expired unused. */
    private static List<Money> expired(EstateIncomeTaxCalculator.EstateIncomeTax filed) {
        return filed.warnings().stream()
                .filter(warning -> warning.code().equals(GraduatedRateEstateTax.NON_CAPITAL_LOSSES_EXPIRED))
                .map(Warning::amount)
                .toList();
    }

    /** A testamentary trust that is no estate. */
    private static EstateIncomeTaxRequest.EstateIncomeTaxRequestBuilder testamentary(int year) {
        return EstateIncomeTaxRequest.builder().year(Year.of(year)).trustType(TrustType.TESTAMENTARY_TRUST);
    }
}
