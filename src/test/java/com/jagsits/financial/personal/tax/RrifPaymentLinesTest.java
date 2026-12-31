package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormAmount;
import com.jagsits.financial.common.form.FormAmounts;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A RRIF's and a LIF's payments (T4RIF box 16) on line 11500 from 65, where s. 118(7) makes them "pension income", and on
 * line 13000 before (T4040, Chart 5); the tax the same either way.
 */
class RrifPaymentLinesTest implements WithAssertions {

    private static final PersonId ID = PersonId.of("p1");

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();

    @Test
    void paymentsBefore65AreOtherIncome() {
        var tax = tax(64);

        assertThat(line(tax, "11500")).isEqualTo(Money.ZERO);
        assertThat(line(tax, "13000")).isEqualTo(Money.of(10_000));
        assertThat(tax.federalCredits().pension()).isEqualTo(Money.ZERO);
    }

    @Test
    void paymentsFrom65ArePensionIncome() {
        var tax = tax(65);

        assertThat(line(tax, "11500")).isEqualTo(Money.of(10_000));
        assertThat(line(tax, "13000")).isEqualTo(Money.ZERO);
        assertThat(tax.federalCredits().pension()).isEqualTo(Money.of(2_000));
    }

    @Test
    void aRrifsPaymentsAreReceivedIncome() {
        var person = calculate(PersonalTaxRequest.Taxpayer.builder()
                .id(ID)
                .age(70)
                .rrifPayments(Money.of(10_000))
                .build());

        assertThat(person.grossIncome()).isEqualTo(Money.of(10_000));
        assertThat(person.afterTaxIncome())
                .isEqualTo(Money.of(10_000).minus(person.tax().totalTax()));
    }

    private PersonalTax tax(int age) {
        return calculate(PersonalTaxRequest.Taxpayer.builder()
                        .id(ID)
                        .age(age)
                        .rrifPayments(Money.of(10_000))
                        .build())
                .tax();
    }

    private PersonalTaxResponse.Person calculate(PersonalTaxRequest.Taxpayer person) {
        return calculator
                .calculate(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(person))
                        .build())
                .people()
                .get(ID);
    }

    private static Money line(PersonalTax tax, String line) {
        return FormAmounts.of(tax).stream()
                .filter(a -> a.form() == Form.T1 && a.line().equals(line))
                .map(FormAmount::amount)
                .findFirst()
                .orElse(Money.ZERO);
    }
}
