package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Each pensioner's split-pension amount, given (T1032 line 22): the returns file it as given. */
class PensionSplitElectedTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");

    private static PersonalTaxRequest.Taxpayer.TaxpayerBuilder person(PersonId id, String pension) {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(id)
                .province(Province.ON)
                .age(70)
                .rrifPayments(Money.of(pension));
    }

    private static PersonalTaxRequest.PensionSplitElection elected(Money amount) {
        return PersonalTaxRequest.PensionSplitElection.builder()
                .splitPensionAmount(amount)
                .build();
    }

    private static PersonalTaxResponse calculate(PersonalTaxRequest.Taxpayer alex, PersonalTaxRequest.Taxpayer sam) {
        return PersonalTaxEngineTestUtils.calculate(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(alex, sam))
                .build());
    }

    /** The split the least tax chose, given back: the same returns. */
    @Test
    void splitGivenAsChosenFilesTheSame() {
        var chosen =
                calculate(person(ALEX, "60000").build(), person(SAM, "8000").build());
        var given = calculate(
                person(ALEX, "60000")
                        .t1032(elected(tax(chosen, ALEX).splitPensionDeduction()))
                        .build(),
                person(SAM, "8000")
                        .t1032(elected(tax(chosen, SAM).splitPensionDeduction()))
                        .build());

        assertThat(tax(chosen, ALEX).splitPensionDeduction().isPositive()).isTrue();
        for (var id : new PersonId[] {ALEX, SAM}) {
            // The search's convergence is the policy's; the marginal rate's $100 more holds a given split.
            assertThat(tax(given, id))
                    .usingRecursiveComparison()
                    .ignoringFields("marginalRate", "pensionSplitSearch")
                    .isEqualTo(tax(chosen, id));
        }
    }

    /** Each splitting to the other (s. 60.03(3)): each return deducts its own and adds the other's, netting neither. */
    @Test
    void eachMaySplitToTheOther() {
        var both = calculate(
                person(ALEX, "60000").t1032(elected(Money.of("10000"))).build(),
                person(SAM, "8000").t1032(elected(Money.of("1000"))).build());

        assertThat(tax(both, ALEX).splitPensionDeduction()).isEqualTo(Money.of("10000"));
        assertThat(tax(both, ALEX).electedSplitPensionAmount()).isEqualTo(Money.of("1000"));
        assertThat(tax(both, SAM).splitPensionDeduction()).isEqualTo(Money.of("1000"));
        assertThat(tax(both, SAM).electedSplitPensionAmount()).isEqualTo(Money.of("10000"));
        assertThat(tax(both, ALEX).t1032()).isNotNull();
        assertThat(tax(both, ALEX).t1032().maximumSplitPensionAmount()).isEqualTo(Money.of("30000"));
        assertThat(tax(both, SAM).t1032()).isNotNull();
        assertThat(tax(both, SAM).t1032().maximumSplitPensionAmount()).isEqualTo(Money.of("4000"));
    }
}
