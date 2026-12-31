package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * The spouse amount or amount for an eligible dependant a separate return of rights or things claims, given (s.
 * 70(2)(c), s. 118(4)(a)): the returns file it as given, or refuse what they can't file.
 */
class RightsOrThingsClaimsTest implements WithAssertions {

    private static final PersonId SAM = PersonId.of("sam");

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();

    /** Sam, a single parent of an 8-year-old, dies in the year owed salary, the separate return elected. */
    private PersonalTaxResponse sam(
            @Nullable Boolean claimsSpouseAmount, PersonalTaxRequest.Dependant.@Nullable Claims claims) {
        return calculator.calculate(normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(45)
                        .interestAndInvestmentIncome(Money.of("60000"))
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("30000"))
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .claimsSpouseAmount(claimsSpouseAmount)
                                .build())
                        .build()))
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .age(8)
                        .claims(claims)
                        .build()))
                .build()));
    }

    private static PersonalTaxRequest.Dependant.Claims claims(@Nullable PersonId separateReturnClaimant) {
        return PersonalTaxRequest.Dependant.Claims.builder()
                .eligibleDependantClaimantId(SAM)
                .rightsOrThingsEligibleDependantClaimantId(separateReturnClaimant)
                .build();
    }

    /** The separate return's claim the rule chose (the final return's amount for the child), given: the same returns. */
    @Test
    void claimGivenAsChosenFilesTheSame() {
        var chosen = sam(null, null);

        assertThat(Objects.requireNonNull(chosen.people().get(SAM)).tax().findRightsOrThingsTax())
                .isPresent();
        assertThat(ElectingPersonalTaxCalculatorTest.asFiled(sam(false, claims(SAM))))
                .isEqualTo(ElectingPersonalTaxCalculatorTest.asFiled(chosen));
    }

    /** Neither amount on the separate return while the final return claims the child's is lawful. */
    @Test
    void neitherBesideTheFinalReturnsClaimAllowed() {
        var chosen = sam(null, null);
        var neither = sam(false, claims(null));
        var chosenTax = Objects.requireNonNull(chosen.people().get(SAM))
                .tax()
                .findRightsOrThingsTax()
                .orElseThrow();
        var neitherTax = Objects.requireNonNull(neither.people().get(SAM))
                .tax()
                .findRightsOrThingsTax()
                .orElseThrow();

        assertThat(neitherTax.isGreaterThan(chosenTax)).isTrue();
    }

    /** The spouse amount by one without a spouse: refused. */
    @Test
    void spouseAmountWithoutASpouseRefused() {
        assertThatThrownBy(() -> sam(true, claims(null)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("people[0].rightsOrThingsReturn.claimsSpouseAmount");
    }

    /** A dependant named for a separate return whose spouse amount isn't given as not claimed: refused. */
    @Test
    void dependantNamedWithoutTheReturnsClaimRefused() {
        assertThatThrownBy(() -> sam(null, claims(SAM)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("dependants[0].claims.rightsOrThingsEligibleDependantClaimantId");
    }
}
