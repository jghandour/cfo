package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import java.util.List;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** ITA s. 117(2.1)(b), Schedule 6 Step 4: whose return takes back which of a couple's RC210 boxes. */
class AdvancedWorkersBenefitTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();

    /**
     * Worked by hand from the Act and the form before the engine ran. 2026, the couple of
     * personal-tax/canada-workers-benefit (Alex $40,000, Sam $8,000), Sam with the disability tax credit: Alex, the
     * greater working income, claims the basic CWB, about $1,611 (that scenario's), and Sam a disability supplement of
     * 27% of $6,850 up to its maximum, about $860, the family's adjusted net income below the supplement's threshold.
     * Their RC210s: Alex $300 in box 10; Sam $100 in box 10 and $200 in box 11. Alex's line 41500 is (b)(i), their own
     * $300 and Sam's basic $100 (Schedule 6 lines 44 and 45): $400, under their benefit. Sam's is (b)(ii), their own
     * supplement, $200 (line 47), under theirs. Read as one amount, Alex's would have been all $600 and Sam's nil.
     */
    @Test
    void theClaimantTakesBothBasicAdvancesAndEachTheirOwnSupplement() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(
                        PersonalTaxRequest.Taxpayer.builder()
                                .id(ALEX)
                                .province(Province.ON)
                                .age(35)
                                .employmentIncome(Money.of("40000"))
                                .basicAdvancedWorkersBenefit(Money.of("300"))
                                .supportsSpouse(true)
                                .build(),
                        PersonalTaxRequest.Taxpayer.builder()
                                .id(SAM)
                                .province(Province.ON)
                                .age(33)
                                .employmentIncome(Money.of("8000"))
                                .disability(true)
                                .basicAdvancedWorkersBenefit(Money.of("100"))
                                .advancedWorkersBenefitDisabilitySupplement(Money.of("200"))
                                .build()))
                .build();
        var response = calculator.calculate(normalizer.normalize(request));
        var alex = Objects.requireNonNull(response.people().get(ALEX)).tax();
        var sam = Objects.requireNonNull(response.people().get(SAM)).tax();

        assertThat(alex.workersBenefitDeemedPaid()).isGreaterThan(Money.of("1600"));
        assertThat(sam.workersBenefitDisabilitySupplement()).isGreaterThan(Money.of("800"));
        assertThat(alex.advancedWorkersBenefit()).isEqualTo(Money.of("400"));
        assertThat(sam.advancedWorkersBenefit()).isEqualTo(Money.of("200"));
    }
}
