package com.jagsits.financial.corporate.tax.specification;

import static com.jagsits.financial.corporate.tax.specification.SpineHandWorkedTest.dollars;
import static com.jagsits.financial.corporate.tax.specification.SpineHandWorkedTest.lines;

import com.jagsits.financial.common.specification.corporate.CorporateTaxCase;
import com.jagsits.financial.common.specification.corporate.CorporateTaxModel;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The carry-forward of a non-capital loss by its loss year, worked by hand from the Act and the Acts that lengthened it
 * before the model ran: s. 111(1)(a)'s 20 taxation years for a loss that arises in the 2006 and later taxation years
 * (S.C. 2006, c. 4, s. 57(4)), 10 for one of a taxation year that ends after March 22, 2004 (S.C. 2005, c. 19, s.
 * 20(3)), 7 before. The years are the corporation's taxation years, counted back from this one (the year ends not given:
 * a full year each). Each case has $100,000 of business income, so line 102 is what it may deduct and line 100 what has
 * expired.
 */
class NonCapitalLossYearsHandWorkedTest implements WithAssertions {

    /**
     * A 2026 calendar year: the loss of the year ended December 31, 2005 is of the 21st year back, its 10 years over in
     * 2015 (and past 20 too); the loss of 2006's, the 20th back, is in its 20th following year: deductible. Line 100
     * $5,000, line 102 $7,000, line 130 $7,000 (all of it, the income being more).
     */
    @Test
    void a2005LossOpeningA2026YearHasExpired() {
        var c = year("2026-01-01", "2026-12-31", byYear(21, 5_000), byYear(20, 7_000));
        assertThat(CorporateTaxModel.compare(c))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("SCHEDULE_4.100", "5000"),
                        Map.entry("SCHEDULE_4.102", "7000"),
                        Map.entry("SCHEDULE_4.130", "7000"))));
    }

    /**
     * A 2025 calendar year: the loss of 2005 is of the 20th year back, which s. 111(1)(a)'s 20 years would reach, but
     * it arose in a year ending before 2006: 10 years, expired. Line 100 $5,000, line 102 nil.
     */
    @Test
    void a2005LossInItsTwentiethYearHasExpired() {
        var c = year("2025-01-01", "2025-12-31", byYear(20, 5_000));
        assertThat(CorporateTaxModel.compare(c))
                .containsAllEntriesOf(
                        lines(Map.ofEntries(Map.entry("SCHEDULE_4.100", "5000"), Map.entry("SCHEDULE_4.102", "0"))));
    }

    /**
     * The loss of 2006 in its 20th following year, 2026, is deductible (above); in its 21st, 2027, it is the 21st
     * year back: expired, line 100 $7,000.
     */
    @Test
    void a2006LossInItsTwentyFirstYearHasExpired() {
        var c = year("2027-01-01", "2027-12-31", byYear(21, 7_000));
        assertThat(CorporateTaxModel.compare(c))
                .containsAllEntriesOf(
                        lines(Map.ofEntries(Map.entry("SCHEDULE_4.100", "7000"), Map.entry("SCHEDULE_4.102", "0"))));
    }

    /**
     * Years ending March 22: the loss of the year ended March 22, 2004, before March 23, has 7 years, the year
     * 2011-03-23 to 2012-03-22 its 8th: expired, line 100 $3,000. Years ending March 23: the loss of the year ended March
     * 23, 2004 has 10, the year 2011-03-24 to 2012-03-23 its 8th: deductible, line 102 $3,000.
     */
    @Test
    void aLossOfAYearEndedBeforeMarch232004HasSevenYears() {
        var seven = year("2011-03-23", "2012-03-22", byYear(8, 3_000));
        assertThat(CorporateTaxModel.compare(seven))
                .containsAllEntriesOf(
                        lines(Map.ofEntries(Map.entry("SCHEDULE_4.100", "3000"), Map.entry("SCHEDULE_4.102", "0"))));
        var ten = year("2011-03-24", "2012-03-23", byYear(8, 3_000));
        assertThat(CorporateTaxModel.compare(ten))
                .containsAllEntriesOf(
                        lines(Map.ofEntries(Map.entry("SCHEDULE_4.100", "0"), Map.entry("SCHEDULE_4.102", "3000"))));
    }

    private static CorporateTaxCase year(String start, String end, CorporateTaxCase.ByYear... losses) {
        return CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse(start))
                .taxYearEnd(LocalDate.parse(end))
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(100_000))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .nonCapitalLosses(List.of(losses))
                        .build())
                .build();
    }

    private static CorporateTaxCase.ByYear byYear(int yearsBefore, long amount) {
        return CorporateTaxCase.ByYear.builder()
                .yearsBefore(yearsBefore)
                .amount(dollars(amount))
                .build();
    }
}
