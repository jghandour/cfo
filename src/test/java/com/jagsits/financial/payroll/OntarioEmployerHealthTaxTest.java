package com.jagsits.financial.payroll;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;

import com.jagsits.financial.common.Money;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Ontario Employer Health Tax cessation return and instalment deadlines (Employer Health Tax Act ss. 3(4), 5(2),
 * 5(11); R.R.O. 1990, Reg. 319 ss. 2, 3(2)).
 */
class OntarioEmployerHealthTaxTest implements WithAssertions {

    /**
     * $120,000 paid on the 1st of each month in 2026 ($1,440,000 total, over $1,200,000 instalment threshold; prior
     * year $1,440,000 gives R = 1.95%):
     *
     * <ul>
     *   <li>Ceased Dec 5, 2026 (day 339/365): return due Jan 14, 2027 (40 days after), before Jan 15; exemption
     *       $928,767.12, tax $9,969.04, Dec instalment omitted, instalmentsPaid $7,629.04, balanceDue $2,340.00.
     *   <li>Ceased Dec 6, 2026 (day 340/365): return due Jan 15, 2027 (on Jan 15); exemption $931,506.85, tax
     *       $9,915.62, Dec instalment included, instalmentsPaid $9,915.62, balanceDue $0.
     *   <li>Ceased Dec 10, 2026 (day 344/365): return due Jan 19, 2027 (after Jan 15); exemption $942,465.75, tax
     *       $9,701.92, Dec instalment included, instalmentsPaid $9,701.92, balanceDue $0.
     * </ul>
     */
    @Test
    void omitsMonthlyInstalmentsDueAfterCessationReturnDeadline() {
        var earlyDec = calculateWithCessation(day("2026-12-05"));
        assertThat(earlyDec.due().dueDate()).isEqualTo(day("2027-01-14"));
        assertThat(earlyDec.tax()).isEqualTo(money("9969.04"));
        assertThat(earlyDec.instalments())
                .extracting(
                        OntarioEmployerHealthTaxAmounts.Instalment::dueDate,
                        OntarioEmployerHealthTaxAmounts.Instalment::amount)
                .containsExactly(
                        tuple(day("2026-09-15"), money("609.04")),
                        tuple(day("2026-10-15"), money("2340.00")),
                        tuple(day("2026-11-15"), money("2340.00")),
                        tuple(day("2026-12-15"), money("2340.00")));
        assertThat(earlyDec.instalmentsPaid()).isEqualTo(money("7629.04"));
        assertThat(earlyDec.balanceDue()).isEqualTo(money("2340.00"));

        var onDeadline = calculateWithCessation(day("2026-12-06"));
        assertThat(onDeadline.due().dueDate()).isEqualTo(day("2027-01-15"));
        assertThat(onDeadline.tax()).isEqualTo(money("9915.62"));
        assertThat(onDeadline.instalments())
                .extracting(
                        OntarioEmployerHealthTaxAmounts.Instalment::dueDate,
                        OntarioEmployerHealthTaxAmounts.Instalment::amount)
                .containsExactly(
                        tuple(day("2026-09-15"), money("555.62")),
                        tuple(day("2026-10-15"), money("2340.00")),
                        tuple(day("2026-11-15"), money("2340.00")),
                        tuple(day("2026-12-15"), money("2340.00")),
                        tuple(day("2027-01-15"), money("2340.00")));
        assertThat(onDeadline.instalmentsPaid()).isEqualTo(money("9915.62"));
        assertThat(onDeadline.balanceDue()).isEqualTo(Money.ZERO);

        var lateDec = calculateWithCessation(day("2026-12-10"));
        assertThat(lateDec.due().dueDate()).isEqualTo(day("2027-01-19"));
        assertThat(lateDec.tax()).isEqualTo(money("9701.92"));
        assertThat(lateDec.instalments())
                .extracting(
                        OntarioEmployerHealthTaxAmounts.Instalment::dueDate,
                        OntarioEmployerHealthTaxAmounts.Instalment::amount)
                .containsExactly(
                        tuple(day("2026-09-15"), money("341.92")),
                        tuple(day("2026-10-15"), money("2340.00")),
                        tuple(day("2026-11-15"), money("2340.00")),
                        tuple(day("2026-12-15"), money("2340.00")),
                        tuple(day("2027-01-15"), money("2340.00")));
        assertThat(lateDec.instalmentsPaid()).isEqualTo(money("9701.92"));
        assertThat(lateDec.balanceDue()).isEqualTo(Money.ZERO);
    }

    private static OntarioEmployerHealthTaxAmounts calculateWithCessation(LocalDate ceased) {
        var paid = new ArrayList<PayrollRequest.OtherRemuneration>();
        for (int month = 1; month <= 12; month++) {
            paid.add(PayrollRequest.OtherRemuneration.builder()
                    .paid(LocalDate.of(2026, month, 1))
                    .amount(Money.of(120_000))
                    .build());
        }
        var response = PayrollTestUtils.calculate(PayrollRequest.builder()
                .payrollTax(PayrollRequest.PayrollTaxFacts.builder()
                        .eligible(true)
                        .ceasedEstablishment(ceased)
                        .yearsSubjectToTax(Set.of(Year.of(2024), Year.of(2025)))
                        .priorYearRemuneration(Money.of(1_440_000))
                        .otherRemuneration(paid)
                        .build())
                .build());
        return (OntarioEmployerHealthTaxAmounts) response.payrollTax();
    }
}
