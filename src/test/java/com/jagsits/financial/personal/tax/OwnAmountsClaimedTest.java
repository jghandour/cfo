package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import java.time.Year;
import java.util.List;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Who claims a dependant's caregiver amount and disability amount, given (T1 lines 30500, 30450, 31800; s. 118(1)(b.1),
 * (d), s. 118.3(2)): the returns file them as given.
 */
class OwnAmountsClaimedTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();

    private static PersonalTaxRequest.Taxpayer person(PersonId id, String interest) {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(id)
                .province(Province.ON)
                .age(45)
                .interestAndInvestmentIncome(Money.of(interest))
                .build();
    }

    /** A couple living together all year with their child of 10, infirm and eligible for the disability tax credit. */
    private PersonalTaxResponse couple(PersonalTaxRequest.Dependant.@Nullable Claims claims) {
        return calculator.calculate(normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(person(ALEX, "40000"), person(SAM, "90000")))
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .age(10)
                        .infirm(true)
                        .disabilityTaxCredit(true)
                        .claims(claims)
                        .build()))
                .build()));
    }

    private static PersonalTaxRequest.Dependant.Claims claims(
            @Nullable PersonId caregiver, @Nullable PersonId disability) {
        return PersonalTaxRequest.Dependant.Claims.builder()
                .caregiverClaimantId(caregiver)
                .disabilityClaimantId(disability)
                .build();
    }

    private static CreditAmounts credits(PersonalTaxResponse response, PersonId id) {
        return Objects.requireNonNull(response.people().get(id)).tax().federalCredits();
    }

    /** The claimant the household's rule chose, given back for both amounts: the same returns. */
    @Test
    void claimantGivenAsChosenFilesTheSame() {
        var chosen = couple(null);
        var claimant = credits(chosen, ALEX).caregiverChildren().isPositive() ? ALEX : SAM;

        assertThat(credits(chosen, claimant).dependantDisability().isPositive()).isTrue();
        assertThat(ElectingPersonalTaxCalculatorTest.asFiled(couple(claims(claimant, claimant))))
                .isEqualTo(ElectingPersonalTaxCalculatorTest.asFiled(chosen));
    }

    /** The other parent given: they claim both, the chosen one neither. */
    @Test
    void otherClaimantGivenClaimsBoth() {
        var chosen = couple(null);
        var claimant = credits(chosen, ALEX).caregiverChildren().isPositive() ? ALEX : SAM;
        var other = claimant.equals(ALEX) ? SAM : ALEX;
        var given = couple(claims(other, other));

        assertThat(credits(given, other).caregiverChildren().isPositive()).isTrue();
        assertThat(credits(given, other).dependantDisability().isPositive()).isTrue();
        assertThat(credits(given, claimant).caregiverChildren()).isEqualTo(Money.ZERO);
        assertThat(credits(given, claimant).dependantDisability()).isEqualTo(Money.ZERO);
    }

    /** The disability amount given alone: its claimant claims it, nobody the caregiver amount. */
    @Test
    void disabilityAloneGivenClaimsNoCaregiverAmount() {
        var given = couple(claims(null, SAM));

        assertThat(credits(given, SAM).dependantDisability().isPositive()).isTrue();
        assertThat(credits(given, SAM).caregiverChildren()).isEqualTo(Money.ZERO);
        assertThat(credits(given, ALEX).caregiverChildren()).isEqualTo(Money.ZERO);
        assertThat(credits(given, ALEX).dependantDisability()).isEqualTo(Money.ZERO);
    }

    /** Given, both left out: nobody claims either. */
    @Test
    void nobodyGivenClaimsNone() {
        var none = couple(claims(null, null));

        for (var id : new PersonId[] {ALEX, SAM}) {
            assertThat(credits(none, id).caregiverChildren()).isEqualTo(Money.ZERO);
            assertThat(credits(none, id).dependantDisability()).isEqualTo(Money.ZERO);
        }
    }

    /** Caregiver and disability amounts may be claimed by different parents independently (s. 118.3(2)). */
    @Test
    void differentClaimantsAllowed() {
        var given = couple(claims(ALEX, SAM));

        assertThat(credits(given, ALEX).caregiverChildren().isPositive()).isTrue();
        assertThat(credits(given, ALEX).dependantDisability()).isEqualTo(Money.ZERO);
        assertThat(credits(given, SAM).caregiverChildren()).isEqualTo(Money.ZERO);
        assertThat(credits(given, SAM).dependantDisability().isPositive()).isTrue();
    }

    /** When one parent claims (b) (line 30400) for a child, the other parent cannot claim line 31800. */
    @Test
    void disabilityByOtherParentWhenEligibleDependantClaimedRefused() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(false)
                .people(List.of(person(ALEX, "60000"), person(SAM, "60000")))
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .age(10)
                        .disabilityTaxCredit(true)
                        .claims(PersonalTaxRequest.Dependant.Claims.builder()
                                .eligibleDependantClaimantId(ALEX)
                                .disabilityClaimantId(SAM)
                                .build())
                        .build()))
                .build();

        assertThatThrownBy(() -> calculator.calculate(normalizer.normalize(request)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("dependants[0].claims.disabilityClaimantId")
                .hasMessageContaining("s. 118.3(2)(a)(ii)");
    }

    /**
     * s. 118.3(2)(a)(ii): "could have claimed" (b) sets aside only the dependant's income and age and, for (b), the
     * claimant's marriage, so (b)(ii)'s home stands: the claimant keeps a home the dependant lives in and is supported
     * in. A dependant's claimants are those who do (the guide's convention). Two not a couple, their child of 10 with
     * the disability tax credit, not infirm (so no (d)), entered for Sam alone: Alex, who keeps no home the child lives
     * in, claiming the transfer, refused.
     */
    @Test
    void disabilityByOneWhoKeepsNoHomeForThemRefused() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(false)
                .people(List.of(person(ALEX, "60000"), person(SAM, "60000")))
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .age(10)
                        .disabilityTaxCredit(true)
                        .claimantIds(List.of(SAM))
                        .claims(claims(null, ALEX))
                        .build()))
                .build();

        assertThatThrownBy(() -> calculator.calculate(normalizer.normalize(request)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("dependants[0].claims.disabilityClaimantId")
                .hasMessageContaining("must be one of their claimants");
    }

    /**
     * The year two separated, the child living with Alex after it (Sam among notEligibleDependantClaimantIds): Sam, who kept the
     * home with Alex and the child before it, could have claimed (b) for the child were Sam not married ((ii)(B)), so
     * may claim the child's disability amount transferred.
     */
    @Test
    void disabilityByTheParentTheChildLeftAtTheSeparationClaimed() {
        var given = calculator.calculate(normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(false)
                .people(List.of(person(ALEX, "60000"), person(SAM, "60000")))
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .age(10)
                        .disabilityTaxCredit(true)
                        .notEligibleDependantClaimantIds(List.of(SAM))
                        .claims(claims(null, SAM))
                        .build()))
                .build()));

        assertThat(credits(given, SAM).dependantDisability().isPositive()).isTrue();
        assertThat(credits(given, ALEX).dependantDisability()).isEqualTo(Money.ZERO);
    }

    /**
     * One person with an infirm parent of 70 in the home: entitled to the amount for an eligible dependant for them,
     * which bars the caregiver amount (s. 118(4)(c)); given as claimed, refused.
     */
    @Test
    void caregiverAmountBarredRefused() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(person(ALEX, "60000")))
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .age(70)
                        .type(PersonalTaxRequest.Dependant.Type.PARENT_OR_GRANDPARENT)
                        .infirm(true)
                        .claims(claims(ALEX, null))
                        .build()))
                .build();

        assertThatThrownBy(() -> calculator.calculate(normalizer.normalize(request)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("dependants[0].claims.caregiverClaimantId")
                .hasMessageContaining("s. 118(4)(c)");
    }

    /** A caregiver amount given for a dependant not infirm: refused. */
    @Test
    void caregiverAmountForOneNotInfirmRefused() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(person(ALEX, "60000")))
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .age(10)
                        .claims(claims(ALEX, null))
                        .build()))
                .build();

        assertThatThrownBy(() -> calculator.calculate(normalizer.normalize(request)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("dependants[0].claims.caregiverClaimantId");
    }
}
