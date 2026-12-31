package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.estate.PassesTo;
import com.jagsits.financial.estate.PropertyAtDeathCalculator;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.Property;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.PropertyAtDeathRequest;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.Spouse;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.SpouseTransfer;
import com.jagsits.financial.estate.PropertyAtDeathTestUtils;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils;
import com.jagsits.financial.personal.tax.PersonalTaxNormalizer;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Verifies FHSA lines on T1 (lines 12905, 12906, 20805) and FHSA death rules in PropertyAtDeathCalculator (ITA s.
 * 146.6(7), (8), (13), (14)).
 */
class FhsaTaxAndDeathTest implements WithAssertions {

    private final PersonalTaxCalculator personalTax = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer personalTaxNormalizer = PersonalTaxEngineTestUtils.normalizer();
    private final PropertyAtDeathCalculator propertyAtDeath = PropertyAtDeathTestUtils.calculator();

    @Test
    void fhsaDeductionMatchesRrspDeductionAndFhsaIncomeAddsToTotalIncome() {
        PersonId alex = PersonId.of("alex");
        var withFhsaDed = personalTax.calculate(personalTaxNormalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(alex)
                        .age(32)
                        .employmentIncome(Money.of(90_000))
                        .fhsaDeduction(Money.of(8_000))
                        .build()))
                .build()));
        var withRrspDed = personalTax.calculate(personalTaxNormalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(alex)
                        .age(32)
                        .employmentIncome(Money.of(90_000))
                        .rrspDeduction(Money.of(8_000))
                        .build()))
                .build()));

        var fhsaTax = withFhsaDed.people().get(alex).tax();
        var rrspTax = withRrspDed.people().get(alex).tax();
        assertThat(fhsaTax.fhsaDeduction()).isEqualTo(Money.of(8_000));
        assertThat(fhsaTax.netIncome()).isEqualTo(rrspTax.netIncome());
        assertThat(fhsaTax.totalTax()).isEqualTo(rrspTax.totalTax());

        var withFhsaIncome = personalTax.calculate(personalTaxNormalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(alex)
                        .age(32)
                        .employmentIncome(Money.of(50_000))
                        .fhsaIncome(Money.of(5_000))
                        .fhsaOtherIncome(Money.of(3_000))
                        .build()))
                .build()));
        assertThat(withFhsaIncome.people().get(alex).tax().totalIncome()).isEqualTo(Money.of(58_000));
    }

    @Test
    void fhsaAtDeathFollowsSection146_6() {
        var response = propertyAtDeath.calculate(PropertyAtDeathRequest.builder()
                .dateOfDeath(LocalDate.parse("2026-06-15"))
                .spouse(Spouse.builder().build())
                .properties(List.of(
                        Property.builder()
                                .id("fhsa-successor")
                                .type(PropertyAtDeathCalculator.Type.FHSA)
                                .fairMarketValue(Money.of(20_000))
                                .passesTo(PassesTo.SUCCESSOR)
                                .build(),
                        Property.builder()
                                .id("fhsa-spouse-transfer")
                                .type(PropertyAtDeathCalculator.Type.FHSA)
                                .fairMarketValue(Money.of(15_000))
                                .passesTo(PassesTo.SPOUSE)
                                .spouseTransfersTo(SpouseTransfer.RRSP)
                                .build(),
                        Property.builder()
                                .id("fhsa-spouse-cash")
                                .type(PropertyAtDeathCalculator.Type.FHSA)
                                .fairMarketValue(Money.of(10_000))
                                .passesTo(PassesTo.SPOUSE)
                                .build(),
                        Property.builder()
                                .id("fhsa-estate")
                                .type(PropertyAtDeathCalculator.Type.FHSA)
                                .fairMarketValue(Money.of(12_000))
                                .passesTo(PassesTo.ESTATE)
                                .build()))
                .build());

        // s. 146.6(14): FHSA is never included in the deceased's final return.
        assertThat(response.finalReturn().rrspIncome()).isEqualTo(Money.ZERO);
        assertThat(response.finalReturn().otherIncome()).isEqualTo(Money.ZERO);
        assertThat(response.finalReturn().fhsaOtherIncome()).isNull();

        // Successor holder and spouse direct transfer roll over tax-free.
        assertThat(response.properties().get(0).rolledOver()).isTrue();
        assertThat(response.properties().get(0).fhsaBeneficiaryDistribution()).isNull();
        assertThat(response.properties().get(1).rolledOver()).isTrue();
        assertThat(response.properties().get(1).fhsaBeneficiaryDistribution()).isNull();

        // Spouse cash payout is taxed to spouse on line 12906; estate payout is T4FHSA box 24 to estate.
        assertThat(response.properties().get(2).rolledOver()).isFalse();
        assertThat(response.properties().get(2).fhsaBeneficiaryDistribution()).isEqualTo(Money.of(10_000));
        assertThat(response.spouse().fhsaOtherIncome()).isEqualTo(Money.of(10_000));
        assertThat(response.properties().get(3).rolledOver()).isFalse();
        assertThat(response.properties().get(3).fhsaBeneficiaryDistribution()).isEqualTo(Money.of(12_000));
    }
}
