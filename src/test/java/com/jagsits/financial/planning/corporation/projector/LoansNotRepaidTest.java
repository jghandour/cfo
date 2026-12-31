package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.AccountId;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.Map;
import java.util.TreeMap;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * What a loan couldn't repay goes to the taxation year its day falls in (not run, the figures by hand): HoldCo's loan
 * from Alex was due $10,000 more than HoldCo could repay on its SCHEDULED date March 31, 2026; the household asked
 * $8,000 of it that it couldn't repay on April 10, 2026 (the same balance), and $3,000 more on November 20, 2026.
 */
class LoansNotRepaidTest implements WithAssertions {

    private static final AccountId LOAN = AccountId.of("holdco-loan-alex");
    private static final MonthDay JUNE_30 = MonthDay.parse("--06-30");

    private final LoansNotRepaid notRepaid = LoansNotRepaid.builder()
            .scheduled(Map.of(LOAN, new TreeMap<>(Map.of(LocalDate.parse("2026-03-31"), Money.of(10_000)))))
            .asked(Map.of(
                    LOAN,
                    new TreeMap<>(Map.of(
                            LocalDate.parse("2026-04-10"),
                            Money.of(8_000),
                            LocalDate.parse("2026-11-20"),
                            Money.of(3_000)))))
            .build();

    /**
     * A June 30 lender: its year ending June 30, 2026 is warned of the more of March's $10,000 and April's $8,000,
     * $10,000; its year ending June 30, 2027 of November's $3,000; its year ending June 30, 2028 of nothing.
     */
    @Test
    void aJune30LendersYearsTakeTheirOwnDays() {
        assertThat(notRepaid.in(LOAN, TaxYear.endingIn(Year.of(2026), JUNE_30))).isEqualTo(Money.of(10_000));
        assertThat(notRepaid.in(LOAN, TaxYear.endingIn(Year.of(2027), JUNE_30))).isEqualTo(Money.of(3_000));
        assertThat(notRepaid.in(LOAN, TaxYear.endingIn(Year.of(2028), JUNE_30))).isEqualTo(Money.ZERO);
    }

    /**
     * A December 31 lender's 2026 takes all three: the more of $10,000 and $8,000 + $3,000 = $11,000, as the year's
     * whole was before the amounts were dated; another loan, nothing.
     */
    @Test
    void aCalendarYearTakesTheYearsWhole() {
        assertThat(notRepaid.in(LOAN, TaxYear.calendar(Year.of(2026)))).isEqualTo(Money.of(11_000));
        assertThat(notRepaid.in(AccountId.of("opco-loan-sam"), TaxYear.calendar(Year.of(2026))))
                .isEqualTo(Money.ZERO);
    }
}
