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
 * Disability supports deduction (ITA s. 64, T1 line 21500) and moving expenses (ITA s. 62(1), T1 line 21900), worked
 * by hand from the Act before the engine ran: T1 lines echoed when positive and absent when zero, reduction of net
 * income (line 23600) and OAS recovery (s. 180.2), no disability tax credit bar on s. 64, and Subdivision e exclusion
 * from creating or increasing a non-capital loss (s. 111(8)).
 */
class MovingAndDisabilitySupportsTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final PersonId ALEX = PersonId.of("alex");

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();

    @Test
    void reduceNetIncomeTaxableIncomeAndOasRecoveryWithoutRequiringDtc() {
        // 2026 OAS threshold $95,323: $8,000 OAS + $95,323 other income = $103,323 total income. Claiming $3,000
        // disability supports (with disability = false, valid under s. 64 e.g. speech/hearing impairment) and $5,000
        // moving expenses drops income before recovery to $95,323: OAS recovery $0 (vs $1,200 without deductions),
        // net and taxable income $95,323.
        var withoutDeductions = calculate(basePerson().build());
        var withDeductions = calculate(basePerson()
                .disability(false)
                .disabilitySupportsDeduction(Money.of(3_000))
                .movingExpenses(Money.of(5_000))
                .build());

        assertThat(withoutDeductions.disabilitySupportsDeduction()).isNull();
        assertThat(withoutDeductions.movingExpenses()).isNull();
        assertThat(withoutDeductions.oasRecovery()).isEqualTo(Money.of(1_200));

        assertThat(withDeductions.disabilitySupportsDeduction()).isEqualTo(Money.of(3_000));
        assertThat(withDeductions.movingExpenses()).isEqualTo(Money.of(5_000));
        assertThat(withDeductions.oasRecovery()).isEqualTo(Money.ZERO);
        assertThat(withDeductions.netIncome()).isEqualTo(Money.of(95_323));
        assertThat(withDeductions.taxableIncome()).isEqualTo(Money.of(95_323));
    }

    @Test
    void subdivisionEDeductionsDoNotCreateOrIncreaseNonCapitalLoss() {
        // s. 3(c) and s. 111(8) "non-capital loss": $20,000 salary with $25,000 moving + $10,000 disability supports
        // floors net income at $0 and creates $0 non-capital loss; with a $10,000 rental loss too, the $25,000
        // Subdivision e deductions absorb the $20,000 salary first (leaving s. 3(c) = $0), preserving the $10,000
        // rental loss as nonCapitalLossForYear without increasing it to $15,000.
        var noRentalLoss = calculate(PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .province(Province.ON)
                .age(35)
                .employmentIncome(Money.of(20_000))
                .payDeductions(PersonalTaxRequest.PayDeductions.builder().build())
                .movingExpenses(Money.of(25_000))
                .disabilitySupportsDeduction(Money.of(10_000))
                .build());
        var withRentalLoss = calculate(PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .province(Province.ON)
                .age(35)
                .employmentIncome(Money.of(20_000))
                .rentalIncome(Money.of(-10_000))
                .payDeductions(PersonalTaxRequest.PayDeductions.builder().build())
                .movingExpenses(Money.of(15_000))
                .disabilitySupportsDeduction(Money.of(10_000))
                .build());

        assertThat(noRentalLoss.netIncome()).isEqualTo(Money.ZERO);
        assertThat(noRentalLoss.nonCapitalLossForYear()).isEqualTo(Money.ZERO);

        assertThat(withRentalLoss.netIncome()).isEqualTo(Money.ZERO);
        assertThat(withRentalLoss.nonCapitalLossForYear()).isEqualTo(Money.of(10_000));
    }

    private PersonalTaxRequest.Taxpayer.TaxpayerBuilder basePerson() {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .province(Province.ON)
                .age(70)
                .oasPension(Money.of(8_000))
                .otherIncome(Money.of(95_323));
    }

    private PersonalTax calculate(PersonalTaxRequest.Taxpayer person) {
        var request =
                PersonalTaxRequest.builder().year(YEAR).people(List.of(person)).build();
        var response = calculator.calculate(normalizer.normalize(request));
        return Objects.requireNonNull(response.people().get(ALEX)).tax();
    }
}
