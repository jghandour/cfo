package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import java.util.List;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * {@link PersonalTaxResponse.Person#grossIncome()} includes FHSA income lines (12905, 12906) and subtracts U.S. social
 * security state tax paid, and {@link PersonalTaxResponse.Person#afterTaxIncome()} includes provincial refundable
 * credits (Ontario CARE credit) via {@link PersonalTax#paymentsDeemed()}.
 */
class PersonalTaxResponseIncomeTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId CHILD = PersonId.of("child");

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();

    @Test
    void grossIncomeIncludesFhsaIncomeAndFhsaOtherIncome() {
        var request = PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(35)
                        .interestAndInvestmentIncome(Money.of("20000"))
                        .fhsaIncome(Money.of("5000"))
                        .fhsaOtherIncome(Money.of("3000"))
                        .build()))
                .build();

        var response = calculator.calculate(normalizer.normalize(request));
        var alex = Objects.requireNonNull(response.people().get(ALEX));

        assertThat(alex.grossIncome()).isEqualTo(Money.of("28000.00"));
        assertThat(response.grossIncome()).isEqualTo(Money.of("28000.00"));
        assertThat(alex.afterTaxIncome())
                .isEqualTo(alex.grossIncome().minus(alex.tax().everyReturnsTax()));
    }

    @Test
    void grossIncomeSubtractsUsSocialSecurityStateTaxPaid() {
        var request = PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(67)
                        .usSocialSecurityBenefits(Money.of("20000"))
                        .usSocialSecurityStateTaxPaid(Money.of("1000"))
                        .usSocialSecurityBenefitsStateTaxed(Money.of("20000"))
                        .build()))
                .build();

        var response = calculator.calculate(normalizer.normalize(request));
        var alex = Objects.requireNonNull(response.people().get(ALEX));

        assertThat(alex.grossIncome()).isEqualTo(Money.of("19000.00"));
        assertThat(response.grossIncome()).isEqualTo(Money.of("19000.00"));
    }

    @Test
    void afterTaxIncomeIncludesOntarioCareCredit() {
        var request = PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(35)
                        .employmentIncome(Money.of("15000"))
                        .payDeductions(
                                PersonalTaxRequest.PayDeductions.builder().build())
                        .childCarePayments(List.of(PersonalTaxRequest.ChildCarePayment.builder()
                                .dependantId(CHILD)
                                .amount(Money.of("4000"))
                                .build()))
                        .build()))
                .dependants(List.of(
                        PersonalTaxRequest.Dependant.builder().id(CHILD).age(5).build()))
                .build();

        var response = calculator.calculate(normalizer.normalize(request));
        var alex = Objects.requireNonNull(response.people().get(ALEX));
        Money careCredit = alex.tax().provincial().refundableCredits();

        assertThat(careCredit).isEqualTo(Money.of("3000.00"));
        assertThat(alex.afterTaxIncome())
                .isEqualTo(alex.grossIncome()
                        .minus(alex.deducted())
                        .minus(alex.tax().everyReturnsTax())
                        .plus(alex.tax().advancedWorkersBenefitAddBack())
                        .plus(alex.tax().paymentsDeemed().total()));
        assertThat(response.afterTaxIncome()).isEqualTo(alex.afterTaxIncome());
    }
}
