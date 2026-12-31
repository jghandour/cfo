package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils.calculate;
import static com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils.tax;
import static com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils.withPeople;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import java.util.List;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** The gifts each return claims (Schedule 9 line 34000), given: the returns file them as given. */
class GiftsClaimedTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");

    private static PersonalTaxRequest couple(Money donations) {
        return PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.NOT_ELECTED)
                        .build())
                .donations(donations)
                .people(List.of(
                        PersonalTaxRequest.Taxpayer.builder()
                                .id(ALEX)
                                .province(Province.ON)
                                .age(50)
                                .interestAndInvestmentIncome(Money.of("70000"))
                                .ownGifts(Money.of("300"))
                                .build(),
                        PersonalTaxRequest.Taxpayer.builder()
                                .id(SAM)
                                .province(Province.ON)
                                .age(48)
                                .interestAndInvestmentIncome(Money.of("20000"))
                                .build()))
                .build();
    }

    /** Each return's claim as the rule chose it, given back: the same returns and the same carried forward. */
    @Test
    void claimsGivenAsChosenFileTheSame() {
        for (var donations : new Money[] {Money.of("2000"), Money.of("90000")}) {
            var request = couple(donations);
            var chosen = calculate(request);
            var given = calculate(withPeople(
                    request,
                    p -> p.toBuilder()
                            .giftsClaimed(Objects.requireNonNullElse(
                                    tax(chosen, p.getId()).allowableDonations(), Money.ZERO))
                            .build()));

            // The marginal rate's $100 more holds a given claim where the rule would claim more.
            request.getPeople()
                    .forEach(p -> assertThat(tax(given, p.getId()))
                            .usingRecursiveComparison()
                            .ignoringFields("marginalRate")
                            .isEqualTo(tax(chosen, p.getId())));
            assertThat(given.carriedForward()).isEqualTo(chosen.carriedForward());
        }
    }

    /** Split between them, each line 34000 is the claim, and what neither claims is carried forward. */
    @Test
    void claimsSplitBetweenThem() {
        var request = couple(Money.of("2000"));
        var split = calculate(withPeople(
                request,
                p -> p.toBuilder()
                        .giftsClaimed(Money.of(p.getId().equals(ALEX) ? "1000" : "500"))
                        .build()));

        assertThat(tax(split, ALEX).allowableDonations()).isEqualTo(Money.of("1000"));
        assertThat(tax(split, SAM).allowableDonations()).isEqualTo(Money.of("500"));
        // Alex's own $300 first: $700 and $500 of the household's $2,000, $800 left.
        assertThat(Money.sum(split.carriedForward().donations().values())).isEqualTo(Money.of("800"));
    }
}
