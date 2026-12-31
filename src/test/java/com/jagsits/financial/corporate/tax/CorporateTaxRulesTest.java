package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.TaxYear;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** The days a June 30 year's instalments and return are due by. */
class CorporateTaxRulesTest implements WithAssertions {

    private static final TaxYear JUNE_30 = TaxYear.endingIn(Year.of(2027), MonthDay.parse("--06-30"));

    private static final Opening OPENING = Opening.builder()
            .federalTax(Money.of("12000"))
            .provincialTax(Money.of("6000"))
            .build();

    private final CorporateTaxRules rules = CorporateTaxTestUtils.rules();

    /** T7B-CORP 2025, Fluctuating filing period ending, Example 1: by the last day of each month in the year. */
    @Test
    void monthlyByEachMonthsLastDay() {
        var instalments = rules.instalments(JUNE_30, Province.ON, InstalmentFrequency.MONTHLY, OPENING);

        assertThat(instalments.instalments())
                .extracting(Instalment::dueDate)
                .containsExactly(
                        LocalDate.parse("2026-07-31"),
                        LocalDate.parse("2026-08-31"),
                        LocalDate.parse("2026-09-30"),
                        LocalDate.parse("2026-10-31"),
                        LocalDate.parse("2026-11-30"),
                        LocalDate.parse("2026-12-31"),
                        LocalDate.parse("2027-01-31"),
                        LocalDate.parse("2027-02-28"),
                        LocalDate.parse("2027-03-31"),
                        LocalDate.parse("2027-04-30"),
                        LocalDate.parse("2027-05-31"),
                        LocalDate.parse("2027-06-30"));
    }

    /** The same example's quarterly days: the last day of each three months from the year's first (s. 157(1.1)). */
    @Test
    void quarterlyByEachThreeMonthsLastDay() {
        var instalments = rules.instalments(JUNE_30, Province.ON, InstalmentFrequency.QUARTERLY, OPENING);

        assertThat(instalments.instalments())
                .extracting(Instalment::dueDate)
                .containsExactly(
                        LocalDate.parse("2026-09-30"),
                        LocalDate.parse("2026-12-31"),
                        LocalDate.parse("2027-03-31"),
                        LocalDate.parse("2027-06-30"));
    }

    /**
     * s. 150(1)(a): "within six months after the end of the year", the day with the same calendar number (Interpretation
     * Act s. 28), December 30, not the month's last.
     */
    @Test
    void returnDueSixMonthsAfterTheYearEndOnTheSameNumberedDay() {
        assertThat(rules.filingDue(JUNE_30).dueDate()).isEqualTo(LocalDate.parse("2027-12-30"));
    }
}
