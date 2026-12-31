package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils;
import com.jagsits.financial.personal.tax.PersonalTaxNormalizer;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Verifies T1 line 41800 (Form T1172 Part X.5 20% RESP AIP additional tax, ITA s. 204.94(2)), Part X.5's own instalment
 * base (s. 204.94(4)), Part I's without it.
 */
class RespPersonalTaxTest implements WithAssertions {

    private final PersonalTaxCalculator personalTax = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer personalTaxNormalizer = PersonalTaxEngineTestUtils.normalizer();

    @Test
    void respAipAdditionalTaxAddsToNetFederalTaxAndTotalPayableAndIsItsOwnInstalmentBase() {
        PersonId alex = PersonId.of("alex");
        var base = personalTax.calculate(personalTaxNormalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(alex)
                        .age(55)
                        .employmentIncome(Money.of(80_000))
                        .otherIncome(Money.of(10_000))
                        .build()))
                .build()));
        var withAipTax = personalTax.calculate(personalTaxNormalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(alex)
                        .age(55)
                        .employmentIncome(Money.of(80_000))
                        .otherIncome(Money.of(10_000))
                        .respAipAdditionalTax(Money.of(2_000))
                        .build()))
                .build()));

        var baseTax = base.people().get(alex).tax();
        var aipTax = withAipTax.people().get(alex).tax();

        assertThat(baseTax.respAipAdditionalTax()).isNull();
        assertThat(aipTax.respAipAdditionalTax()).isEqualTo(Money.of(2_000));
        assertThat(aipTax.basicFederalTax()).isEqualTo(baseTax.basicFederalTax());
        assertThat(aipTax.provincial().total()).isEqualTo(baseTax.provincial().total());
        assertThat(aipTax.netFederalTax()).isEqualTo(baseTax.netFederalTax().plus(Money.of(2_000)));
        assertThat(aipTax.totalTax()).isEqualTo(baseTax.totalTax().plus(Money.of(2_000)));
        assertThat(aipTax.instalmentBases().getPartI())
                .isEqualTo(baseTax.instalmentBases().getPartI());
        assertThat(aipTax.instalmentBases().getPartX5()).isEqualTo(Money.of(2_000));
    }
}
