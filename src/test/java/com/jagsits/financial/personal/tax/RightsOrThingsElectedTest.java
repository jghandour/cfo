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

/** The separate return of rights or things, elected in the request (s. 70(2)): it is filed as given. */
class RightsOrThingsElectedTest implements WithAssertions {

    private static final PersonId SAM = PersonId.of("sam");

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();

    private PersonalTax sam(String interest, boolean elected) {
        return sam(
                interest,
                elected ? PersonalTaxRequest.RightsOrThingsReturn.builder().build() : null);
    }

    private PersonalTax sam(String interest, PersonalTaxRequest.@Nullable RightsOrThingsReturn separate) {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(60)
                        .interestAndInvestmentIncome(Money.of(interest))
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("5000"))
                        .rightsOrThingsReturn(separate)
                        .build()))
                .build();
        return Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(SAM))
                .tax();
    }

    /** Elected where the household's rule elects it: the same returns. */
    @Test
    void electedAsChosenFilesTheSame() {
        var chosen = sam("100000", false);

        assertThat(chosen.findRightsOrThingsTax()).isPresent();
        assertThat(sam("100000", true)).isEqualTo(chosen);
    }

    /**
     * Elected where it saves nothing (both returns' tax nil, so the rule leaves the salary on the final return): the
     * separate return is filed.
     */
    @Test
    void electedWhereItSavesNothingIsFiled() {
        assertThat(sam("3000", false).findRightsOrThingsTax()).isEmpty();
        assertThat(sam("3000", true).findRightsOrThingsTax()).hasValue(Money.ZERO);
    }

    /** Given as not elected where the rule would elect it: the salary on the final return, no separate return. */
    @Test
    void notElectedIsFiledOnTheFinalReturn() {
        var notElected = sam(
                "100000",
                PersonalTaxRequest.RightsOrThingsReturn.builder().elected(false).build());

        assertThat(notElected.findRightsOrThingsTax()).isEmpty();
        assertThat(sam("100000", false).findRightsOrThingsTax()).isPresent();
        assertThat(sam(
                        "3000",
                        PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(false)
                                .build()))
                .isEqualTo(sam("3000", false));
    }

    /** Not elected, nothing of the separate return may be given. */
    @Test
    void notElectedWithItsClaimsRefused() {
        var separate = PersonalTaxRequest.RightsOrThingsReturn.builder()
                .elected(false)
                .claimsSpouseAmount(false)
                .build();

        assertThatThrownBy(() -> sam("100000", separate))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("people[0].rightsOrThingsReturn.claimsSpouseAmount");
    }
}
