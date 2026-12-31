package com.jagsits.financial.planning.account;

import java.time.LocalDate;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A SCHEDULED shareholder loan repays a year end's balance a number of months after the corporation's year end, at that
 * month's end (not run, the dates by hand).
 */
class ShareholderLoanRepaymentTest implements WithAssertions {

    private static final LocalDate START = LocalDate.parse("2026-01-01");

    /**
     * Six months after: a December 31, 2026 year end's on June 30, 2027; a June 30, 2026 year end's on December 31,
     * 2026. Two months after December 31, 2026: February 28, 2027. None: on the year end itself. The year end before
     * the start (June 30, 2025, six months after: December 31, 2025) is moved to the start.
     */
    @Test
    void aScheduledLoanRepaysMonthsAfterItsCorporationsYearEnd() {
        var sixMonths = scheduled(6);
        assertThat(sixMonths.findDate(LocalDate.parse("2026-12-31"), START)).contains(LocalDate.parse("2027-06-30"));
        assertThat(sixMonths.findDate(LocalDate.parse("2026-06-30"), START)).contains(LocalDate.parse("2026-12-31"));
        assertThat(scheduled(2).findDate(LocalDate.parse("2026-12-31"), START)).contains(LocalDate.parse("2027-02-28"));
        assertThat(scheduled(0).findDate(LocalDate.parse("2026-06-30"), START)).contains(LocalDate.parse("2026-06-30"));
        assertThat(sixMonths.findDate(LocalDate.parse("2025-06-30"), START)).contains(START);
    }

    private static ShareholderLoanAccount.Repayment scheduled(int afterMonths) {
        return ShareholderLoanAccount.Repayment.Scheduled.builder()
                .afterMonths(afterMonths)
                .build();
    }
}
