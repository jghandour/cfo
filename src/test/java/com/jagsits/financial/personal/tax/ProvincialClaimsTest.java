package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * The province's spouse amount or amount for an eligible dependant, given where its credits are the person's own choice
 * among their federal entitlements (Ontario's Taxation Act, 2007 s. 9(3), (4)): the returns file it as given, or refuse
 * what the entitlements don't leave.
 */
class ProvincialClaimsTest implements WithAssertions {

    private static final PersonId SAM = PersonId.of("sam");

    private static final PersonId ALEX = PersonId.of("alex");

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();

    /**
     * Sam, a single parent of an 8-year-old, dies in the year owed salary, the separate return elected: each return's
     * province's claim given or not.
     */
    private PersonalTaxResponse sam(
            @Nullable Boolean finalReturn,
            @Nullable Boolean separateReturn,
            @Nullable PersonId finalReturnClaimant,
            @Nullable PersonId separateReturnClaimant) {
        return calculator.calculate(normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(45)
                        .interestAndInvestmentIncome(Money.of("60000"))
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("30000"))
                        .claimsProvincialSpouseAmount(finalReturn)
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .claimsProvincialSpouseAmount(separateReturn)
                                .build())
                        .build()))
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .age(8)
                        .claims(PersonalTaxRequest.Dependant.Claims.builder()
                                .eligibleDependantClaimantId(SAM)
                                .provincialEligibleDependantClaimantId(finalReturnClaimant)
                                .rightsOrThingsProvincialEligibleDependantClaimantId(separateReturnClaimant)
                                .build())
                        .build()))
                .build()));
    }

    /** The claims the rule chose (each return's amount for the child), given: the same returns. */
    @Test
    void claimsGivenAsChosenFileTheSame() {
        var chosen = sam(null, null, null, null);

        assertThat(OptimizedRoundTripTest.filed(sam(false, false, SAM, SAM)))
                .isEqualTo(OptimizedRoundTripTest.filed(chosen));
    }

    /** Neither Ontario s. 9(3) nor s. 9(4) on the final return is lawful under s. 9(1) "may deduct". */
    @Test
    void neitherBesideTheEntitlementAllowed() {
        var neither = sam(false, null, null, null);
        var ontario = (OntarioTaxAmounts)
                java.util.Objects.requireNonNull(neither.people().get(SAM))
                        .tax()
                        .provincial();

        assertThat(ontario.credits().spouse()).isEqualTo(Money.ZERO);
        assertThat(ontario.credits().eligibleDependant()).isEqualTo(Money.ZERO);
    }

    /** The separate return's spouse amount by one without a spouse: refused on its field. */
    @Test
    void separateReturnsSpouseAmountWithoutASpouseRefused() {
        assertThatThrownBy(() -> sam(null, true, null, null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("people[0].rightsOrThingsReturn.claimsProvincialSpouseAmount");
    }

    /** A dependant named for a return whose spouse amount isn't given as not claimed: refused. */
    @Test
    void dependantNamedWithoutTheReturnsClaimRefused() {
        assertThatThrownBy(() -> sam(null, null, SAM, null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("dependants[0].claims.provincialEligibleDependantClaimantId");
    }

    /** Ontario s. 9(4) (ON428 line 58160) is still available when federal line 30400 is not claimed. */
    @Test
    void ontarioEligibleDependantKeptWhenFederalNotClaimed() {
        var response = calculator.calculate(normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(45)
                        .interestAndInvestmentIncome(Money.of("60000"))
                        .claimsProvincialSpouseAmount(false)
                        .build()))
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .age(8)
                        .claims(PersonalTaxRequest.Dependant.Claims.builder()
                                .provincialEligibleDependantClaimantId(SAM)
                                .build())
                        .build()))
                .build()));
        var tax = java.util.Objects.requireNonNull(response.people().get(SAM)).tax();
        var ontario = (OntarioTaxAmounts) tax.provincial();

        assertThat(tax.federalCredits().eligibleDependant()).isEqualTo(Money.ZERO);
        assertThat(ontario.credits().eligibleDependant()).isEqualTo(Money.of("11029"));
    }

    /**
     * Alex and Sam, married November 26, 2026, each with a home for the children before it, so neither child lives
     * all year with both (s. 118(1)(b.1)(i) fails). Alex claims (b) for the 13-year-old and the caregiver amount for the
     * infirm 8-year-old, which (ii) allows as one who could deduct (b) for the child, s. 118(4)(a) set aside ((ii)(B)):
     * with Sam able to deduct (b) for the child too, Alex's claim is s. 118(4)(b)'s agreement, so Sam isn't entitled to
     * (b) for the 8-year-old, and Sam's Ontario s. 9(4) for them is refused.
     */
    @Test
    void caregiverAmountThroughTheEligibleDependantAgreesWhoIsEntitled() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(true)
                .monthsMarried(2)
                .unionDate(LocalDate.parse("2026-11-26"))
                .people(List.of(
                        PersonalTaxRequest.Taxpayer.builder()
                                .id(ALEX)
                                .province(Province.ON)
                                .age(45)
                                .interestAndInvestmentIncome(Money.of("60000"))
                                .claimsProvincialSpouseAmount(false)
                                .build(),
                        PersonalTaxRequest.Taxpayer.builder()
                                .id(SAM)
                                .province(Province.ON)
                                .age(43)
                                .interestAndInvestmentIncome(Money.of("40000"))
                                .claimsProvincialSpouseAmount(false)
                                .build()))
                .dependants(List.of(
                        PersonalTaxRequest.Dependant.builder()
                                .age(8)
                                .infirm(true)
                                .claimantIds(List.of(ALEX, SAM))
                                .claims(PersonalTaxRequest.Dependant.Claims.builder()
                                        .caregiverClaimantId(ALEX)
                                        .provincialEligibleDependantClaimantId(SAM)
                                        .build())
                                .build(),
                        PersonalTaxRequest.Dependant.builder()
                                .age(13)
                                .claimantIds(List.of(ALEX, SAM))
                                .claims(PersonalTaxRequest.Dependant.Claims.builder()
                                        .eligibleDependantClaimantId(ALEX)
                                        .provincialEligibleDependantClaimantId(ALEX)
                                        .build())
                                .build()))
                .build();

        assertThatThrownBy(() -> calculator.calculate(normalizer.normalize(request)))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("dependants[0].claims.provincialEligibleDependantClaimantId"));
    }

    /**
     * Alex, widowed June 30, 2026 (Sam's death), claims (b) for the 13-year-old and names the 8-year-old for
     * Ontario's s. 9(4). Deducting (b) for one person, Alex is entitled to (b) for no other (s. 118(4)(a), read with
     * (1)(e)'s "but for paragraph (4)(c)"), so the naming is refused, as on a single return, even beside Sam's spouse
     * amount refused for want of support (refused before the returns are worked).
     */
    @Test
    void eligibleDependantClaimedForOneLeavesNoEntitlementForAnother() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(true)
                .people(List.of(
                        PersonalTaxRequest.Taxpayer.builder()
                                .id(ALEX)
                                .province(Province.ON)
                                .age(45)
                                .interestAndInvestmentIncome(Money.of("60000"))
                                .claimsProvincialSpouseAmount(false)
                                .build(),
                        PersonalTaxRequest.Taxpayer.builder()
                                .id(SAM)
                                .province(Province.ON)
                                .age(43)
                                .interestAndInvestmentIncome(Money.of("40000"))
                                .dateOfDeath(LocalDate.parse("2026-06-30"))
                                .claimsSpouseAmount(true)
                                .build()))
                .dependants(List.of(
                        PersonalTaxRequest.Dependant.builder()
                                .age(13)
                                .claimantIds(List.of(ALEX, SAM))
                                .claims(PersonalTaxRequest.Dependant.Claims.builder()
                                        .eligibleDependantClaimantId(ALEX)
                                        .build())
                                .build(),
                        PersonalTaxRequest.Dependant.builder()
                                .age(8)
                                .claimantIds(List.of(ALEX, SAM))
                                .claims(PersonalTaxRequest.Dependant.Claims.builder()
                                        .provincialEligibleDependantClaimantId(ALEX)
                                        .build())
                                .build()))
                .build();

        assertThatThrownBy(() -> calculator.calculate(normalizer.normalize(request)))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactlyInAnyOrder(
                                        "people[1].claimsSpouseAmount",
                                        "dependants[1].claims.provincialEligibleDependantClaimantId"));
    }

    /**
     * Sam, a single parent of two, dies owed salary, the separate return elected with gifts left for it: the final
     * return claims (b) and Ontario's s. 9(4) for the 13-year-old, the separate return (b) for the 8-year-old. s.
     * 118.93's gifts "that could be deducted ... if no separate returns were filed" are worked on the final return's
     * own claims, its Ontario naming among them, not the separate return's: the returns file.
     */
    @Test
    void finalReturnsProvincialClaimBesideTheSeparateReturnsOwn() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donations(Money.of("8000"))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(45)
                        .interestAndInvestmentIncome(Money.of("60000"))
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("30000"))
                        .claimsProvincialSpouseAmount(false)
                        .giftsClaimed(Money.of("2000"))
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .claimsSpouseAmount(false)
                                .build())
                        .build()))
                .dependants(List.of(
                        PersonalTaxRequest.Dependant.builder()
                                .age(13)
                                .claims(PersonalTaxRequest.Dependant.Claims.builder()
                                        .eligibleDependantClaimantId(SAM)
                                        .provincialEligibleDependantClaimantId(SAM)
                                        .build())
                                .build(),
                        PersonalTaxRequest.Dependant.builder()
                                .age(8)
                                .claims(PersonalTaxRequest.Dependant.Claims.builder()
                                        .rightsOrThingsEligibleDependantClaimantId(SAM)
                                        .build())
                                .build()))
                .build();

        var sam = calculator.calculate(normalizer.normalize(request)).people().get(SAM);

        assertThat(sam).isNotNull();
        assertThat(sam.tax().findRightsOrThingsTax()).isPresent();
    }
}
