package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils.tax;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Each return's spouse amount claim, given (T1 line 30300, s. 118(1)(a)): the returns file it as given. */
class SpouseAmountClaimedTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");

    private final JsonMapper mapper = Json.mapper();

    private static PersonalTaxRequest.Taxpayer person(PersonId id, String employment, @Nullable Boolean claims) {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(id)
                .province(Province.ON)
                .age(40)
                .employmentIncome(Money.of(employment))
                .claimsSpouseAmount(claims)
                .build();
    }

    private static PersonalTaxResponse calculate(PersonalTaxRequest.Taxpayer alex, PersonalTaxRequest.Taxpayer sam) {
        return PersonalTaxEngineTestUtils.calculate(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(alex, sam))
                .build());
    }

    /** The claim the household's rule chose, given back: the same returns. */
    @Test
    void claimGivenAsChosenFilesTheSame() {
        var chosen = calculate(
                person(ALEX, "60000", null).toBuilder().supportsSpouse(true).build(),
                person(SAM, "5000", null).toBuilder().supportsSpouse(true).build());
        var given = calculate(
                person(ALEX, "60000", true).toBuilder().supportsSpouse(true).build(),
                person(SAM, "5000", false).toBuilder().supportsSpouse(true).build());

        assertThat(tax(chosen, ALEX).spouseAmountClaimed()).isTrue();
        assertThat(ElectingPersonalTaxCalculatorTest.asFiled(given))
                .isEqualTo(ElectingPersonalTaxCalculatorTest.asFiled(chosen));
    }

    /** Not claimed where it would lower the tax: the return files without it. */
    @Test
    void claimGivenAsNoneIsNotMade() {
        var chosen = calculate(
                person(ALEX, "60000", null).toBuilder().supportsSpouse(true).build(),
                person(SAM, "5000", null).toBuilder().supportsSpouse(true).build());
        var none = calculate(
                person(ALEX, "60000", false).toBuilder().supportsSpouse(true).build(),
                person(SAM, "5000", null).toBuilder().supportsSpouse(true).build());

        assertThat(tax(none, ALEX).spouseAmountClaimed()).isFalse();
        assertThat(tax(none, SAM).spouseAmountClaimed()).isFalse();
        assertThat(tax(none, ALEX).totalTax()).isGreaterThan(tax(chosen, ALEX).totalTax());
    }

    /** Both may claim when both support (s. 118(4)(a) limits an individual to one person, not a couple to one claim). */
    @Test
    void bothMayClaim() {
        var both = calculate(
                person(ALEX, "30000", true).toBuilder().supportsSpouse(true).build(),
                person(SAM, "30000", true).toBuilder().supportsSpouse(true).build());

        assertThat(tax(both, ALEX).spouseAmountClaimed()).isTrue();
        assertThat(tax(both, SAM).spouseAmountClaimed()).isTrue();
    }

    /**
     * One given as not claiming keeps the entitlement while the other claims (the claim governs line 30300 only):
     * Ontario's s. 9(3) credit, on an entitlement not claimed federally, is theirs.
     */
    @Test
    void declinedEntitlementStandsWhileTheOtherClaims() {
        var given = calculate(
                person(ALEX, "5000", true).toBuilder().supportsSpouse(true).build(),
                person(SAM, "60000", false).toBuilder().supportsSpouse(true).build());

        assertThat(tax(given, SAM).federalCredits().spouse()).isEqualTo(Money.ZERO);
        assertThat(((OntarioTaxAmounts) tax(given, SAM).provincial())
                        .credits()
                        .spouse()
                        .isPositive())
                .isTrue();
    }

    /**
     * Neither named as supporting no longer means either; claiming line 30300 without supportsSpouse is refused.
     */
    @Test
    void claimWithoutSupportsSpouseRefused() {
        assertThatThrownBy(() -> calculate(person(ALEX, "5000", true), person(SAM, "60000", false)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("people[0].claimsSpouseAmount")
                .hasMessageContaining("s. 118(1)(a)");
    }

    /**
     * With both supporting, first claiming line 30300 and second leaving claimsSpouseAmount unset (null), second
     * still has Ontario's s. 9(3) credit on their unexercised entitlement to s. 118(1)(a).
     */
    @Test
    void bothSupportingNullClaimKeepsProvincialSpouseEntitlement() {
        var given = calculate(
                person(ALEX, "5000", true).toBuilder().supportsSpouse(true).build(),
                person(SAM, "60000", null).toBuilder().supportsSpouse(true).build());

        assertThat(tax(given, SAM).federalCredits().spouse()).isEqualTo(Money.ZERO);
        assertThat(((OntarioTaxAmounts) tax(given, SAM).provincial())
                        .credits()
                        .spouse()
                        .isPositive())
                .isTrue();
    }

    /**
     * s. 118(1)(e) reads who "is entitled to a deduction because of paragraph (a)": a return given as not claiming the
     * spouse amount keeps line 30425's excess for an infirm spouse (a couple, both given false, the spouse infirm; the
     * reference model's figure, the survey's case).
     */
    @Test
    void declinedSpouseAmountKeepsTheInfirmSpouseExcess() throws Exception {
        var request = mapper.readValue(
                Files.readString(Path.of("src/test/resources/personal-tax/spouse-amount-declined-infirm-spouse.json")),
                PersonalTaxRequest.class);

        var person = tax(PersonalTaxEngineTestUtils.calculate(request), PersonId.of("person"));

        assertThat(person.federalCredits().spouse()).isEqualTo(Money.ZERO);
        assertThat(person.federalCredits().caregiverEligibleDependant()).isEqualTo(Money.of("512.21"));
    }

    /**
     * SeparationIncome deducts RRSP premiums while married capped at the year's RRSP deduction (s. 146(5)) and
     * prorates the year's OAS recovery by OAS received while married (s. 60(w), s. 180.2(2)), floored at zero.
     */
    @Test
    void separationIncomeCapsRrspAndProratesOasRecovery() {
        var entry = TaxpayerIncome.SeparationIncome.builder()
                .income(Money.of("10000.00"))
                .rrspPremiumsWhileMarried(Money.of("4000.00"))
                .oasPensionWhileMarried(Money.of("3000.00"))
                .build();

        // RRSP capped at year deduction ($2,500 < $4,000); OAS recovery prorated 3000/9000 * $1,000 = $333.33 HALF_UP.
        assertThat(entry.netIncome(Money.of("2500.00"), Money.of("9000.00"), Money.of("1000.00")))
                .isEqualTo(Money.of("7166.67"));
        // Zero year OAS skips proration without dividing by zero.
        assertThat(entry.netIncome(Money.of("5000.00"), Money.ZERO, Money.of("1000.00")))
                .isEqualTo(Money.of("6000.00"));
        // OAS while married past year OAS is capped at year OAS (full recovery).
        assertThat(entry.netIncome(Money.ZERO, Money.of("2000.00"), Money.of("500.00")))
                .isEqualTo(Money.of("9500.00"));
        // Deductions past pre-separation income floor at zero.
        assertThat(entry.netIncome(Money.of("9500.00"), Money.of("3000.00"), Money.of("7000.00")))
                .isEqualTo(Money.ZERO);

        // End-to-end: separated couple where Sam's pre-separation income is reduced by RRSP premiums while married,
        // increasing Alex's line 30300 spouse amount compared to omitting rrspPremiumsWhileMarried.
        var withoutRrsp = PersonalTaxEngineTestUtils.calculate(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(false)
                .people(List.of(
                        person(ALEX, "80000", true).toBuilder()
                                .supportsSpouse(true)
                                .build(),
                        person(SAM, "30000", false).toBuilder()
                                .rrspDeduction(Money.of("5000"))
                                .build()))
                .netIncomesBeforeSeparation(List.of(PersonalTaxRequest.SeparationIncome.builder()
                        .personId(SAM)
                        .income(Money.of("10000"))
                        .build()))
                .build());
        var withRrsp = PersonalTaxEngineTestUtils.calculate(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(false)
                .people(List.of(
                        person(ALEX, "80000", true).toBuilder()
                                .supportsSpouse(true)
                                .build(),
                        person(SAM, "30000", false).toBuilder()
                                .rrspDeduction(Money.of("5000"))
                                .build()))
                .netIncomesBeforeSeparation(List.of(PersonalTaxRequest.SeparationIncome.builder()
                        .personId(SAM)
                        .income(Money.of("10000"))
                        .rrspPremiumsWhileMarried(Money.of("4000"))
                        .build()))
                .build());

        assertThat(tax(withRrsp, ALEX).federalCredits().spouse())
                .isGreaterThan(tax(withoutRrsp, ALEX).federalCredits().spouse());
    }
}
