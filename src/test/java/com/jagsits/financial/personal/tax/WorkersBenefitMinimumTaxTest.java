package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import java.util.List;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * ITA ss. 117(2.1) and 127.5, Ontario Taxation Act, 2007 ss. 19.2(1)/(3.1), 20(9)(a) and 21.1(2)(d): the advanced
 * Canada workers benefit add-back (line 41500, B) is part of regular Division E tax for s. 127.5's AMT comparison,
 * while s. 120.2(3)'s carryover (explicitly excepted by s. 117(2.1)) continues to exclude it.
 */
class WorkersBenefitMinimumTaxTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final PersonId ALEX = PersonId.of("alex");

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();

    /**
     * Regular tax + B < net minimum tax payable: 2026, Alex (single, age 35, Ontario) has $20,000 employment income
     * (no pay deductions), $600,000 capital gains on gifted publicly listed securities (0% regular inclusion, 30% AMT
     * inclusion), and $1,000 RC210 box 10 advance (under full $1,665 CWB, so B = $1,000).
     *
     * <p>Regular tax: 14% of $20,000 ($2,800) less 14% of ($16,452 + $1,501) ($2,513.42) = $286.58. Net minimum tax
     * payable: 20.5% of ($200,000 − $181,440 = $18,560) ($3,804.80) less 50% of $2,513.42 ($1,256.71) = $2,548.09.
     * Excess AMT (s. 127.5): $2,548.09 − $286.58 − $1,000.00 = $1,261.51; line 41700 = $1,548.09; line 42000 =
     * $1,548.09 + $1,000.00 = $2,548.09 (B is not double-charged). Ontario additional AMT (s. 19.2(3.1)): $1,261.51 ×
     * 5.05 / 20.5 = $310.76 (reduced by B's share). T691 Part 7 carryover (s. 120.2(3)): $2,548.09 − $286.58 =
     * $2,261.51 (unchanged by B).
     */
    @Test
    void whenAmtStillBindsAddBackReducesExcessAndIsNotDoubleCharged() {
        var tax = calculate(Money.of("600000"), Money.of("1000"));
        var ontario = (OntarioTaxAmounts) tax.provincial();

        assertThat(tax.advancedWorkersBenefitAddBack()).isEqualTo(Money.of("1000.00"));
        assertThat(tax.t691().minimumAmount()).isEqualTo(Money.of("2548.09"));
        assertThat(tax.minimumTax()).isEqualTo(Money.of("1261.51"));
        assertThat(tax.federalTaxAfterCredits()).isEqualTo(Money.of("1548.09"));
        assertThat(tax.netFederalTax()).isEqualTo(Money.of("2548.09"));
        assertThat(tax.t691().additionalTaxes()).isEqualTo(Money.of("2261.51"));
        assertThat(ontario.minimumTax()).isEqualTo(Money.of("310.76"));
        assertThat(ontario.taxReduction()).isEqualTo(Money.ZERO);
        assertThat(ontario.liftCredit()).isEqualTo(Money.ZERO);
    }

    /**
     * Regular tax < net minimum tax payable <= regular tax + B: same taxpayer with $575,000 gifted securities gains
     * (30% = $172,500; adjusted taxable income $192,500; net minimum tax payable = 20.5% × $11,060 − $1,256.71 =
     * $1,010.59). Regular tax ($286.58) < $1,010.59 <= regular tax + B ($1,286.58): s. 127.5 does not trigger, so
     * Ontario additional AMT is nil and Ontario Tax Reduction ($245.94) and LIFT ($108.12) are preserved.
     */
    @Test
    void whenAddBackCoversMinimumAmountAmtDoesNotTriggerAndOntarioCreditsArePreserved() {
        var withoutAddBack = calculate(Money.of("575000"), Money.ZERO);
        var ontarioWithout = (OntarioTaxAmounts) withoutAddBack.provincial();
        assertThat(withoutAddBack.minimumTax()).isEqualTo(Money.of("724.01"));
        assertThat(ontarioWithout.taxReduction()).isEqualTo(Money.ZERO);
        assertThat(ontarioWithout.liftCredit()).isEqualTo(Money.ZERO);

        var withAddBack = calculate(Money.of("575000"), Money.of("1000"));
        var ontarioWith = (OntarioTaxAmounts) withAddBack.provincial();
        assertThat(withAddBack.advancedWorkersBenefitAddBack()).isEqualTo(Money.of("1000.00"));
        assertThat(withAddBack.t691().minimumAmount()).isEqualTo(Money.of("1010.59"));
        assertThat(withAddBack.minimumTax()).isEqualTo(Money.ZERO);
        assertThat(withAddBack.federalTaxAfterCredits()).isEqualTo(Money.of("286.58"));
        assertThat(withAddBack.netFederalTax()).isEqualTo(Money.of("1286.58"));
        assertThat(withAddBack.t691().additionalTaxes()).isEqualTo(Money.of("724.01"));
        assertThat(ontarioWith.minimumTax()).isEqualTo(Money.ZERO);
        assertThat(ontarioWith.taxReduction()).isEqualTo(Money.of("245.94"));
        assertThat(ontarioWith.liftCredit()).isEqualTo(Money.of("108.12"));
    }

    private PersonalTax calculate(Money giftedSecuritiesGains, Money basicAdvance) {
        var request = PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(35)
                        .employmentIncome(Money.of("20000"))
                        .payDeductions(
                                PersonalTaxRequest.PayDeductions.builder().build())
                        .giftedSecuritiesCapitalGains(giftedSecuritiesGains)
                        .basicAdvancedWorkersBenefit(basicAdvance)
                        .build()))
                .build();
        var response = calculator.calculate(normalizer.normalize(request));
        return Objects.requireNonNull(response.people().get(ALEX)).tax();
    }
}
