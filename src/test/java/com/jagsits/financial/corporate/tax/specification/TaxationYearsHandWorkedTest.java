package com.jagsits.financial.corporate.tax.specification;

import com.jagsits.financial.common.specification.corporate.CorporateTaxCase;
import com.jagsits.financial.common.specification.corporate.CorporateTaxGroup;
import com.jagsits.financial.common.specification.corporate.CorporateTaxModel;
import com.jagsits.financial.common.specification.corporate.NetCapitalLosses;
import com.jagsits.financial.common.specification.corporate.PaymentsModel;
import com.jagsits.financial.common.specification.corporate.PrecedingYearsModel;
import com.jagsits.financial.common.specification.corporate.TaxationYears;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The windows counted in taxation years (s. 111(1)(a), (b), s. 110.1(1)(a), s. 186(1)(d): "taxation years", a fiscal
 * period each, s. 249(1)(a)), worked by hand from the Act before the model ran. The model alone: the request is keyed by
 * calendar year until the engine's re-keying by a taxation year's last day lands.
 */
class TaxationYearsHandWorkedTest implements WithAssertions {

    /** A June 30 corporation closing on December 31, 2026: its year July 1 to December 31, 2026, 184 days. */
    private static final CorporateTaxCase CLOSING = CorporateTaxCase.builder()
            .taxYearStart(date("2026-07-01"))
            .taxYearEnd(date("2026-12-31"))
            .build();

    /**
     * Its years before: those ending June 30, 2026 (the opening's last day, the first), 2025, 2024 (lines 901 to 903),
     * and back a year at a time: the twentieth ends June 30, 2007, the twenty-first June 30, 2006; the fifth June 30,
     * 2022, the sixth 2021.
     */
    @Test
    void aJune30CorporationClosingOnDecember31() {
        assertThat(TaxationYears.ends(CLOSING, 3))
                .containsExactly(date("2026-06-30"), date("2025-06-30"), date("2024-06-30"));
        assertThat(TaxationYears.end(CLOSING, 20)).isEqualTo(date("2007-06-30"));
        assertThat(TaxationYears.yearsBefore(CLOSING, date("2006-06-30"))).isEqualTo(21);
        assertThat(TaxationYears.yearsBefore(CLOSING, date("2007-06-30"))).isEqualTo(20);
        assertThat(TaxationYears.yearsBefore(CLOSING, date("2022-06-30"))).isEqualTo(5);
        assertThat(TaxationYears.yearsBefore(CLOSING, date("2021-06-30"))).isEqualTo(6);
        // Not a year end of its, and after the opening's last day: no vintage's key.
        assertThat(TaxationYears.yearsBefore(CLOSING, date("2006-12-31"))).isNull();
        assertThat(TaxationYears.yearsBefore(CLOSING, date("2026-12-31"))).isNull();
    }

    /**
     * The closing year's Schedule 4 and 2: a non-capital loss of $15,000 of the year ending June 30, 2006 (k = 21) has
     * expired (line 100); $40,000 of June 30, 2007 (k = 20) is deducted against $25,000 of income (line 130). A gift of
     * $1,000 of June 30, 2021 (k = 6) has expired (line 239); $2,000 of June 30, 2022 (k = 5) is within 75% of the
     * net income left (line 260).
     */
    @Test
    void theClosingYearsTwentiethAndFifth() {
        var c = CLOSING.toBuilder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(new BigDecimal("25000"))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .nonCapitalLosses(List.of(vintage("2006-06-30", 15_000), vintage("2007-06-30", 40_000)))
                        .build())
                .gifts(CorporateTaxCase.Gifts.builder()
                        .carriedForward(List.of(vintage("2021-06-30", 1_000), vintage("2022-06-30", 2_000)))
                        .build())
                .build();

        assertThat(CorporateTaxModel.lines(CorporateTaxModel.file(c)))
                .containsEntry("SCHEDULE_4.100", "15000.00")
                .containsEntry("SCHEDULE_4.130", "23000.00")
                .containsEntry("SCHEDULE_2.239", "1000.00")
                .containsEntry("SCHEDULE_2.260", "2000.00");
    }

    /**
     * The year after the short one, calendar 2027: its years before end December 31, 2026, June 30, 2026, June 30,
     * 2025 ... so two in 2026 both count, and the year ending June 30, 2007 is now its twenty-first (expired), June 30,
     * 2008 its twentieth; counted by calendar years it would be 2007's twentieth.
     */
    @Test
    void theYearAfterASecondYearEndInACalendarYear() {
        var next = CorporateTaxCase.builder()
                .taxYearStart(date("2027-01-01"))
                .taxYearEnd(date("2027-12-31"))
                .payments(PaymentsModel.Facts.builder()
                        .lastYearStart(date("2026-07-01"))
                        .build())
                .build();

        assertThat(TaxationYears.ends(next, 3))
                .containsExactly(date("2026-12-31"), date("2026-06-30"), date("2025-06-30"));
        assertThat(TaxationYears.yearsBefore(next, date("2007-06-30"))).isEqualTo(21);
        assertThat(TaxationYears.yearsBefore(next, date("2008-06-30"))).isEqualTo(20);
        assertThat(TaxationYears.yearsBefore(next, date("2022-06-30"))).isEqualTo(6);
        assertThat(TaxationYears.yearsBefore(next, date("2023-06-30"))).isEqualTo(5);
    }

    /**
     * Year ends given: a 53-week year from January 1, 2025 to January 5, 2026 (370 days) skips calendar 2025, and a
     * short year ends December 31, 2026. For calendar 2027: December 31, 2026 the first, January 5, 2026 the second,
     * December 31, 2024 the third, 2023 the fourth, 2022 the fifth (a gift deductible), 2021 the sixth (expired). The
     * year including June 1, 2025 is the second, from January 1, 2025; last year starts January 6, 2026.
     */
    @Test
    void aFiftyThreeWeekYearSkipsACalendarYear() {
        var c = CorporateTaxCase.builder()
                .taxYearStart(date("2027-01-01"))
                .taxYearEnd(date("2027-12-31"))
                .payments(PaymentsModel.Facts.builder()
                        .taxationYearEnds(List.of(
                                date("2021-12-31"),
                                date("2022-12-31"),
                                date("2023-12-31"),
                                date("2024-12-31"),
                                date("2026-01-05"),
                                date("2026-12-31")))
                        .build())
                .build();

        assertThat(TaxationYears.ends(c, 3))
                .containsExactly(date("2026-12-31"), date("2026-01-05"), date("2024-12-31"));
        assertThat(TaxationYears.yearsBefore(c, date("2022-12-31"))).isEqualTo(5);
        assertThat(TaxationYears.yearsBefore(c, date("2021-12-31"))).isEqualTo(6);
        assertThat(TaxationYears.including(c, date("2025-06-01")))
                .isEqualTo(new TaxationYears.Including(2, date("2025-01-01")));
        assertThat(PaymentsModel.lastYearStart(c)).isEqualTo(date("2026-01-06"));
        assertThat(TaxationYears.refusals(c)).isEmpty();
        // Past the earliest end given, nothing: a seventh year's vintage is refused.
        assertThat(TaxationYears.end(c, 7)).isNull();
        assertThat(TaxationYears.refusals(c.toBuilder()
                        .gifts(CorporateTaxCase.Gifts.builder()
                                .carriedForward(List.of(new CorporateTaxCase.ByYear(7, new BigDecimal("100"))))
                                .build())
                        .build()))
                .containsExactly("opening.donations");
    }

    /**
     * s. 249.1(1)(a), "more than 53 weeks after the period began": from January 1, 2025, a period may end January 6,
     * 2026 (371 days, 53 weeks), not January 7 (372); a list out of order, or without the opening's last day, refused.
     */
    @Test
    void theYearEndsRefused() {
        assertThat(refusals(List.of(date("2024-12-31"), date("2026-01-06"), date("2026-12-31"))))
                .isEmpty();
        assertThat(refusals(List.of(date("2024-12-31"), date("2026-01-07"), date("2026-12-31"))))
                .containsExactly("opening.taxationYearEnds[1]");
        assertThat(refusals(List.of(date("2026-06-30"), date("2026-03-31"), date("2026-12-31"))))
                .containsExactly("opening.taxationYearEnds[1]");
        assertThat(refusals(List.of(date("2025-12-31"), date("2026-12-30"))))
                .containsExactly("opening.taxationYearEnds");
    }

    /**
     * The closing year's own non-capital loss of $30,000 (business income of -$30,000), $10,000 asked on each of lines
     * 901 to 903: its first, second and third previous taxation years end June 30, 2026, 2025 and 2024 (the closing is
     * the June 2026 year's first following taxation year, the June 2024 year's third, s. 111(1)(a)), the 2026 one in
     * the closing's own calendar year. Each earned $50,000 of active business income, all under the small business
     * deduction: $10,000 less taxable income takes 9% of it off its federal tax (38% less 10% and 19%), $900, and Ontario's
     * 3.2% (11.5% less 8.3%, every day of them before July 1, 2026), $320: each balance falls by $1,220. An entry for the
     * year ending June 30, 2023, its fourth, is refused, as is a second entry for the June 2025 year.
     */
    @Test
    void theClosingCarriesBackToItsThreeTaxationYears() {
        var closing = CLOSING.toBuilder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(new BigDecimal("-30000"))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .nonCapitalCarryBack(List.of(dollars(10_000), dollars(10_000), dollars(10_000)))
                        .build())
                .build();
        var group = CorporateTaxGroup.builder()
                .members(List.of(closing))
                .precedingYears(List.of(juneYear(2026), juneYear(2025), juneYear(2024)))
                .build();

        assertThat(PrecedingYearsModel.refusals(group)).isEmpty();
        var filed = PrecedingYearsModel.file(group);
        assertThat(CorporateTaxModel.lines(filed.returns().getFirst()))
                .containsEntry("SCHEDULE_4.901", "10000.00")
                .containsEntry("SCHEDULE_4.902", "10000.00")
                .containsEntry("SCHEDULE_4.903", "10000.00");
        assertThat(filed.precedingYears())
                .extracting(PrecedingYearsModel.ReassessedYear::year)
                .containsExactlyInAnyOrder(2026, 2025, 2024);
        for (var year : filed.precedingYears()) {
            assertThat(year.members().get(0).balance()).as("%s", year.year()).isEqualByComparingTo("-1220");
        }
        var fourth = group.toBuilder()
                .precedingYears(List.of(juneYear(2026), juneYear(2025), juneYear(2024), juneYear(2023)))
                .build();
        assertThat(PrecedingYearsModel.refusals(fourth))
                .containsExactly("precedingYears[3].corporations[0].taxYearEnd");
        var twice = group.toBuilder()
                .precedingYears(List.of(juneYear(2026), juneYear(2025), juneYear(2025)))
                .build();
        // And line 903 then goes to a year no entry holds.
        assertThat(PrecedingYearsModel.refusals(twice))
                .containsExactly(
                        "precedingYears[2].corporations[0].taxYearEnd",
                        "corporations[0].claims.carryBack.nonCapitalLossToThirdYear");
    }

    /** The June 30 corporation's year ending June 30 of {@code year}, $50,000 of active business income. */
    private static CorporateTaxGroup juneYear(int year) {
        return CorporateTaxGroup.builder()
                .members(List.of(CorporateTaxCase.builder()
                        .taxYearStart(LocalDate.of(year - 1, 7, 1))
                        .taxYearEnd(LocalDate.of(year, 6, 30))
                        .statements(CorporateTaxCase.Statements.builder()
                                .businessIncome(dollars(50_000))
                                .build())
                        .build()))
                .build();
    }

    /**
     * A calendar 2029 year whose years before end December 31, 2028, February 28, 2028 and February 28, 2027 (given),
     * and full years past them: twelve consecutive months each (Interpretation Act s. 37(1)), so the one ending
     * February 28, 2027 began March 1, 2026 and the year before it ends February 28, 2026; the one ending February 28,
     * 2025 began March 1, 2024, the year before it ending February 29, 2024 (a year ending February 28, 2024 would leave
     * the next twelve months and a day); then February 28 of 2023, 2022 and 2021, and February 29, 2020, the tenth.
     * Counted a calendar year back on the same day, the tenth would be February 28, 2020, a day the corporation's year
     * runs through.
     */
    @Test
    void fullYearsPastTheGivenEndsKeepFebruarysLastDay() {
        var c = CorporateTaxCase.builder()
                .taxYearStart(date("2029-01-01"))
                .taxYearEnd(date("2029-12-31"))
                .payments(PaymentsModel.Facts.builder()
                        .taxationYearEnds(List.of(date("2027-02-28"), date("2028-02-28"), date("2028-12-31")))
                        .build())
                .build();

        assertThat(NetCapitalLosses.lossYear(c, 3)).isEqualTo(date("2027-02-28"));
        assertThat(NetCapitalLosses.lossYear(c, 4)).isEqualTo(date("2026-02-28"));
        assertThat(NetCapitalLosses.lossYear(c, 6)).isEqualTo(date("2024-02-29"));
        assertThat(NetCapitalLosses.lossYear(c, 7)).isEqualTo(date("2023-02-28"));
        assertThat(NetCapitalLosses.lossYear(c, 10)).isEqualTo(date("2020-02-29"));
    }

    private static BigDecimal dollars(int amount) {
        return BigDecimal.valueOf(amount);
    }

    private static List<String> refusals(List<LocalDate> ends) {
        return TaxationYears.refusals(CorporateTaxCase.builder()
                .taxYearStart(date("2027-01-01"))
                .taxYearEnd(date("2027-12-31"))
                .payments(PaymentsModel.Facts.builder().taxationYearEnds(ends).build())
                .build());
    }

    /** A vintage of the closing year's opening, by its year of origin's last day. */
    private static CorporateTaxCase.ByYear vintage(String yearOfOrigin, int amount) {
        int k = Objects.requireNonNull(TaxationYears.yearsBefore(CLOSING, date(yearOfOrigin)));
        return new CorporateTaxCase.ByYear(k, BigDecimal.valueOf(amount));
    }

    private static LocalDate date(String day) {
        return LocalDate.parse(day);
    }
}
