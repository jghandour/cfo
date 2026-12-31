package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.payroll.PayPeriodRequest;
import com.jagsits.financial.payroll.ReturnTax;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A letter of authority's commission employee expenses (ITA s. 153(1.1), s. 8(1)(f)) on payroll's year-end return,
 * worked from the Act before the engine ran: 2026, $1,000,000 of commissions and $900,000 of s. 8(1)(f) expenses
 * authorized. Net and taxable income $100,000; minimum tax adds back half of employment expenses other than s.
 * 8(1)(f)'s (s. 127.52(1)(j)(i)), so adjusted taxable income is $100,000, under s. 127.51's $181,440: no minimum tax,
 * the tax that on $100,000 of salary. Taken as other employment expenses, adjusted taxable income would be $550,000.
 */
class DefaultReturnTaxTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);

    private final ReturnTax returnTax = PersonalTaxEngineTestUtils.returnTax();

    @Test
    void commissionEmployeeExpensesAddNothingBack() {
        Money commission = tax(Money.of(1_000_000), Money.of(900_000), Money.of(900_000));

        assertThat(commission).isEqualTo(tax(Money.of(100_000), Money.ZERO, Money.ZERO));
        assertThat(tax(Money.of(1_000_000), Money.of(900_000), Money.ZERO)).isGreaterThan(commission);
    }

    private Money tax(Money employment, Money expenses, Money commission) {
        return returnTax.onEmployment(
                YEAR,
                ReturnTax.Employment.builder()
                        .province(Province.ON)
                        .age(40)
                        .employmentIncome(employment)
                        .baseCpp(Money.ZERO)
                        .enhancedCpp(Money.ZERO)
                        .eiPremiums(Money.ZERO)
                        .registeredPlanDeduction(Money.ZERO)
                        .supportPayments(Money.ZERO)
                        .unionDues(Money.ZERO)
                        .authorizedDeductions(PayPeriodRequest.AuthorizedDeductions.builder()
                                .employmentExpenses(expenses)
                                .commissionEmployeeExpenses(commission)
                                .build())
                        .northernResidentsDeduction(Money.ZERO)
                        .build(),
                InflationIndex.of(YEAR, Rate.ZERO));
    }
}
