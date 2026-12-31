package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Two unnamed dependants with identical facts (e.g. twins) are distinct people: Ontario Tax Reduction (TA 2007 s.
 * 20(7)(a)) credits each spouse who is not living with a cohabiting spouse on December 31 for the twin they claim,
 * and the electing calculator matches barred flags by dependant index rather than by field equality.
 */
class IdenticalDependantsClaimsTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();

    /**
     * An Ontario couple where Sam dies before December 31 (so neither resides with a cohabiting spouse at year-end,
     * TA 2007 s. 20(2)), each on $35,000 interest income, supporting two identical-fact unnamed infirm adult nieces or
     * nephews (age 22, netIncome $20,000, both spouses eligible). Each spouse claims one twin's caregiver amount
     * ($6,122 Ontario -> basic Ontario tax $1,767.50 − $965.11 = $802.39) and both receive Ontario Tax Reduction
     * ($802.39, where zero dependants would give nil).
     */
    @Test
    void spousesNotTogetherAtYearEndWithIdenticalInfirmAdultTwinsBothReceiveOntarioTaxReduction() {
        var twin = PersonalTaxRequest.Dependant.builder()
                .age(22)
                .type(PersonalTaxRequest.Dependant.Type.NIECE_OR_NEPHEW)
                .infirm(true)
                .netIncome(Money.of("20000"))
                .claimantIds(List.of(ALEX, SAM))
                .build();
        var request = PersonalTaxRequest.builder()
                .year(YEAR)
                .couple(true)
                .people(List.of(
                        PersonalTaxRequest.Taxpayer.builder()
                                .id(ALEX)
                                .province(Province.ON)
                                .age(45)
                                .interestAndInvestmentIncome(Money.of("35000"))
                                .build(),
                        PersonalTaxRequest.Taxpayer.builder()
                                .id(SAM)
                                .province(Province.ON)
                                .age(45)
                                .dateOfDeath(LocalDate.parse("2026-06-30"))
                                .interestAndInvestmentIncome(Money.of("35000"))
                                .build()))
                .dependants(List.of(twin, twin.toBuilder().build()))
                .build();

        var response = calculator.calculate(normalizer.normalize(request));
        var alexOntario = (OntarioTaxAmounts)
                Objects.requireNonNull(response.people().get(ALEX)).tax().provincial();
        var samOntario = (OntarioTaxAmounts)
                Objects.requireNonNull(response.people().get(SAM)).tax().provincial();

        assertThat(alexOntario.credits().caregiverAdults()).isEqualTo(Money.of("6122.00"));
        assertThat(samOntario.credits().caregiverAdults()).isEqualTo(Money.of("6122.00"));
        assertThat(alexOntario.taxReduction()).isEqualTo(Money.of("802.39"));
        assertThat(samOntario.taxReduction()).isEqualTo(Money.of("802.39"));
    }

    /**
     * A single parent with two identical-fact unnamed infirm adult twins (age 22, netIncome $0): twin 0 is claimed as
     * an eligible dependant (barring caregiver on twin 0 under s. 118(4)(c)), while twin 1's caregiver amount is not
     * barred. Matching barred flags by dependant index keeps twin 1's caregiver claim when writing back elections.
     */
    @Test
    void singleParentWithIdenticalInfirmAdultTwinsKeepsSecondTwinsCaregiverElection() {
        var twin = PersonalTaxRequest.Dependant.builder()
                .age(22)
                .infirm(true)
                .netIncome(Money.ZERO)
                .build();
        var request = PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(45)
                        .interestAndInvestmentIncome(Money.of("80000"))
                        .build()))
                .dependants(List.of(twin, twin.toBuilder().build()))
                .build();

        var response = calculator.calculate(normalizer.normalize(request));
        var alex = Objects.requireNonNull(response.people().get(ALEX));

        assertThat(alex.tax().federalCredits().eligibleDependant()).isGreaterThan(Money.ZERO);
        assertThat(alex.tax().federalCredits().caregiverAdults()).isEqualTo(Money.of("8773.00"));
        assertThat(alex.elections())
                .anyMatch(e -> e.election().equals(ElectingPersonalTaxCalculator.CAREGIVER_AMOUNT_FOR_ADULTS));
    }

    /**
     * Identical-fact unnamed twins with medical care expenses: {@code HouseholdClaims.withCare} replaces both twins
     * with post-care copies. Carrying the post-care dependant list on {@code HouseholdClaims.Claimants} preserves
     * reference identity in {@code ElectingPersonalTaxCalculator} so both twins' caregiver and disability elections
     * map to distinct indices ({@code dependants[0]} and {@code dependants[1]}) rather than collapsing onto index 0.
     */
    @Test
    void identicalInfirmChildTwinsWithMedicalCareExpensesKeepDistinctElectionIndices() {
        var care = PersonalTaxRequest.MedicalExpense.builder()
                .payerId(ALEX)
                .amount(Money.of("4000"))
                .careOrSupervision(Money.of("4000"))
                .build();
        var twin = PersonalTaxRequest.Dependant.builder()
                .age(10)
                .infirm(true)
                .disabilityTaxCredit(true)
                .netIncome(Money.ZERO)
                .medicalExpenses(List.of(care))
                .build();
        var request = PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(45)
                        .interestAndInvestmentIncome(Money.of("100000"))
                        .build()))
                .dependants(List.of(twin, twin.toBuilder().build()))
                .build();

        var response = calculator.calculate(normalizer.normalize(request));
        var alex = Objects.requireNonNull(response.people().get(ALEX));

        assertThat(alex.elections())
                .filteredOn(e -> e.election().equals(ElectingPersonalTaxCalculator.CAREGIVER_AMOUNT_FOR_CHILDREN))
                .extracting(ElectionMade::option)
                .containsExactly("dependants[0]", "dependants[1]");
        assertThat(alex.elections())
                .filteredOn(e -> e.election().equals(ElectingPersonalTaxCalculator.DISABILITY_AMOUNT_TRANSFERRED))
                .extracting(ElectionMade::option)
                .containsExactly("dependants[0]", "dependants[1]");
    }
}
