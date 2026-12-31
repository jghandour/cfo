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
 * s. 118.2(1)'s A × [(B − C) + D], and Ontario's A × [(EE − FF) + GG] (Taxation Act, 2007 s. 9(20)): only the whole is
 * nil where negative (ITA s. 257), so a threshold beyond the individual's own expenses reduces a dependant's allowable
 * amount, where Schedule 1 floors line 33099's part at nil first.
 */
class MedicalExpenseCreditTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();

    /**
     * 2026, Alex, 45, net income $30,000 of interest, pays $500 of her own medical expenses and $5,000 of her mother's
     * (70, no income). B $500, C the lesser of $2,890 and 3% × $30,000 = $900.00; D = E − F = $5,000 − $0 = $5,000:
     * (B − C) + D = −$400 + $5,000 = $4,600.00, not the form's $0 + $5,000. Ontario: EE $500, FF the lesser of its
     * threshold and $900.00, so $900.00; GG the lesser of its cap and $5,000: $4,600.00.
     */
    @Test
    void theThresholdBeyondTheOwnExpensesReducesTheDependantsAmount() {
        var tax = alex(Money.of("500"));

        assertThat(tax.federalCredits().medicalExpenses()).isEqualTo(Money.of("4600.00"));
        assertThat(tax.provincial().medicalExpenseAmount()).isEqualTo(Money.of("4600.00"));
    }

    /** With no expenses of her own, B is nil and C is still subtracted: $5,000 − $900.00 = $4,100.00. */
    @Test
    void withNoOwnExpensesTheThresholdStillApplies() {
        var tax = alex(Money.ZERO);

        assertThat(tax.federalCredits().medicalExpenses()).isEqualTo(Money.of("4100.00"));
        assertThat(tax.provincial().medicalExpenseAmount()).isEqualTo(Money.of("4100.00"));
    }

    private PersonalTax alex(Money ownExpenses) {
        var person = PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .province(Province.ON)
                .age(45)
                .interestAndInvestmentIncome(Money.of("30000"));
        if (ownExpenses.isPositive()) {
            person.medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                    .payerId(ALEX)
                    .amount(ownExpenses)
                    .build()));
        }
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(person.build()))
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .age(70)
                        .type(PersonalTaxRequest.Dependant.Type.PARENT_OR_GRANDPARENT)
                        .claimantIds(List.of(ALEX))
                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                .payerId(ALEX)
                                .amount(Money.of("5000"))
                                .build()))
                        .build()))
                .build();
        return Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(ALEX))
                .tax();
    }
}
