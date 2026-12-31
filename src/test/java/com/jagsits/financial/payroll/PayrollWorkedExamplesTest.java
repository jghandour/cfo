package com.jagsits.financial.payroll;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;

import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Money;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The payroll calculator at cases worked by hand from the law that its reference model (payroll.specification) can't
 * see, the model's comparison being every other case's test (docs/testing.md, Scenarios): a pay for a number of days
 * given (CPP Regulations s. 5(5)(c)), which the model's requests never give.
 */
class PayrollWorkedExamplesTest implements WithAssertions {

    /**
     * Two employees, 40, each paid once on June 30, 2026, by an employer that pays them nothing regularly: Alex $6,000
     * for the 181 days from January 1, Sam $500 for 3 days. CPP Regulations s. 5(5)(c), "in any other case", the
     * greater of $3,500 × the days ÷ 365, unrounded (s. 5(2) rounds only the result), and $67.30:
     *
     * <ul>
     *   <li>Alex: 3,500 × 181 ÷ 365 = $1,735.616438..., over $67.30; C = 5.95% × (6,000 − 1,735.616438...) =
     *       $253.7308, $253.73;
     *   <li>Sam: 3,500 × 3 ÷ 365 = $28.7671, under $67.30, so $67.30; C = 5.95% × (500 − 67.30) = $25.7457, $25.75.
     * </ul>
     *
     * Paid annually instead (s. 5(5)(a)(x), $3,500), they'd have been $148.75 and nil.
     */
    @Test
    void aPayForTheDaysGiven() {
        var response = PayrollTestUtils.calculate(PayrollRequest.builder()
                .employees(List.of(once("Alex", 6_000, 181), once("Sam", 500, 3)))
                .build());

        assertThat(response.employees())
                .extracting(e -> e.pays().getFirst().cpp())
                .containsExactly(money("253.73"), money("25.75"));
    }

    private static PayrollRequest.Employee once(String name, long grossPay, int days) {
        return PayrollRequest.Employee.builder()
                .name(name)
                .pays(List.of(PayPeriodRequest.builder()
                        .year(Year.of(2026))
                        .frequency(Frequency.YEARLY)
                        .payDate(day("2026-06-30"))
                        .grossPay(Money.of(grossPay))
                        .age(40)
                        .daysInPayPeriod(days)
                        .build()))
                .build();
    }
}
