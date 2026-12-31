package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Who claims the amount for an eligible dependant, given (T1 line 30400, s. 118(1)(b)): the returns file it as given.
 */
class EligibleDependantClaimedTest implements WithAssertions {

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

    /**
     * A couple whose union began in the year, each before it without a spouse in the home a child lived in: either
     * may claim the child.
     */
    private PersonalTaxResponse calculate(PersonalTaxRequest.Dependant.@Nullable Claims claims) {
        return calculator.calculate(normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .monthsMarried(7)
                .unionDate(LocalDate.parse("2026-06-15"))
                .people(List.of(person(ALEX, "40000"), person(SAM, "50000")))
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .age(8)
                        .claims(claims)
                        .build()))
                .build()));
    }

    private static PersonalTaxRequest.Dependant.Claims claimedBy(@Nullable PersonId id) {
        return PersonalTaxRequest.Dependant.Claims.builder()
                .eligibleDependantClaimantId(id)
                .build();
    }

    private static Money eligibleDependant(PersonalTaxResponse response, PersonId id) {
        return Objects.requireNonNull(response.people().get(id))
                .tax()
                .federalCredits()
                .eligibleDependant();
    }

    /** The claimant the household's rule chose, given back: the same returns. */
    @Test
    void claimantGivenAsChosenFilesTheSame() {
        var chosen = calculate(null);
        var claimant = eligibleDependant(chosen, ALEX).isPositive() ? ALEX : SAM;

        assertThat(eligibleDependant(chosen, claimant).isPositive()).isTrue();
        assertThat(ElectingPersonalTaxCalculatorTest.asFiled(calculate(claimedBy(claimant))))
                .isEqualTo(ElectingPersonalTaxCalculatorTest.asFiled(chosen));
    }

    /** The other claimant given: they claim it, the chosen one not. */
    @Test
    void otherClaimantGivenClaimsIt() {
        var chosen = calculate(null);
        var claimant = eligibleDependant(chosen, ALEX).isPositive() ? ALEX : SAM;
        var other = claimant.equals(ALEX) ? SAM : ALEX;
        var given = calculate(claimedBy(other));

        assertThat(eligibleDependant(given, other).isPositive()).isTrue();
        assertThat(eligibleDependant(given, claimant)).isEqualTo(Money.ZERO);
    }

    /** Given, the claimant left out: nobody claims it. */
    @Test
    void nobodyGivenClaimsNone() {
        var none = calculate(claimedBy(null));

        assertThat(eligibleDependant(none, ALEX)).isEqualTo(Money.ZERO);
        assertThat(eligibleDependant(none, SAM)).isEqualTo(Money.ZERO);
    }
}
