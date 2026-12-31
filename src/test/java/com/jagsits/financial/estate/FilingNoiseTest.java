package com.jagsits.financial.estate;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.PensionSplitting;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.PersonalTaxTestDouble;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The noise the final returns add to the line 100 search ({@link DefaultSharesAtDeathCalculator#filingNoise}): each
 * term where the filing can have its lines, none where it can't.
 */
class FilingNoiseTest implements WithAssertions {

    private static final WorkingMoney GIFTS =
            DefaultSharesAtDeathCalculator.personalGiftsNoise(personalTax(), Province.DEFAULT);
    private static final WorkingMoney FOREIGN_TAX = DefaultSharesAtDeathCalculator.FOREIGN_TAX_NOISE;
    private static final WorkingMoney SPOUSE =
            DefaultSharesAtDeathCalculator.spouseNoise(personalTax(), Province.DEFAULT);

    @Test
    void noneForOnePersonWithNoneOfThem() {
        assertThat(noise(single(person("alex", 30_000)))).isEqualTo(WorkingMoney.ZERO);
    }

    @Test
    void aSpousesReturn() {
        assertThat(noise(couple(person("alex", 0), person("sam", 0)))).isEqualTo(SPOUSE);
    }

    @Test
    void aMinimumTaxCarryoverRightsOrThingsAndTuition() {
        assertThat(noise(single(person("alex", 0).toBuilder()
                        .minimumTaxCarriedForward(Map.of(Year.of(2024), Money.of(500)))
                        .build())))
                .isEqualTo(DefaultSharesAtDeathCalculator.minimumTaxCarryoverNoise(personalTax(), Province.DEFAULT));
        assertThat(noise(single(person("alex", 0).toBuilder()
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of(2_000))
                        .build())))
                .isEqualTo(DefaultSharesAtDeathCalculator.rightsOrThingsNoise(personalTax(), Province.DEFAULT));
        assertThat(noise(single(person("alex", 0).toBuilder()
                        .tuitionCarriedForward(Money.of(3_000))
                        .build())))
                .isEqualTo(DefaultSharesAtDeathCalculator.tuitionNoise(personalTax(), Province.DEFAULT));
    }

    @Test
    void provincialSolverBoundsFlowIntoNoiseAndRaiseBound() {
        var customBounds = PersonalTaxCalculator.ProvincialSolverBounds.builder()
                .finalReturn(Money.of("0.20"))
                .spouse(Money.of("0.10"))
                .minimumTaxCarryover(Money.of("0.04"))
                .precedingYear(Money.of("0.25"))
                .rightsOrThings(Money.of("0.05"))
                .tuition(Money.of("0.03"))
                .gifts(Money.of("0.07"))
                .maxGiftCreditRate(Rate.of("0.40"))
                .build();
        var customPersonal = PersonalTaxTestDouble.builder()
                .delegateToTestEngine()
                .onSolverBounds(_ -> customBounds)
                .build();
        var request =
                single(person("alex", 0)).toBuilder().donations(Money.of(1_000)).build();
        assertThat(DefaultSharesAtDeathCalculator.filingNoise(
                        request, customPersonal.calculate(request), customPersonal))
                .isEqualTo(WorkingMoney.of(new BigDecimal("0.03"))
                        .plus(Money.of("0.07").toWorking()));
        assertThat(LossCarriedBackChosen.raiseBound(
                        Money.of(10), false, customBounds.maxGiftCreditRate(), Money.of("0.50")))
                .isEqualTo(WorkingMoney.of(new BigDecimal("4.00")));
        assertThat(LossCarriedBackChosen.raiseBound(
                        Money.of("0.10"), false, customBounds.maxGiftCreditRate(), Money.of("0.50")))
                .isEqualTo(WorkingMoney.of(new BigDecimal("0.20")));
    }

    @Test
    void giftsGivenOrCarriedForward() {
        assertThat(noise(single(person("alex", 0)).toBuilder()
                        .donations(Money.of(1_000))
                        .build()))
                .isEqualTo(GIFTS);
        assertThat(noise(single(person("alex", 0)).toBuilder()
                        .donationsCarriedForward(Map.of(Year.of(2024), Money.of(500)))
                        .build()))
                .isEqualTo(GIFTS);
        assertThat(noise(single(
                        person("alex", 0).toBuilder().ownGifts(Money.of(300)).build())))
                .isEqualTo(GIFTS);
        assertThat(noise(single(person("alex", 0).toBuilder()
                        .ownGiftsCarriedForward(Map.of(Year.of(2025), Money.of(200)))
                        .build())))
                .isEqualTo(GIFTS);
    }

    @Test
    void foreignTaxPaid() {
        assertThat(noise(single(person("alex", 0).toBuilder()
                        .foreignNonBusinessIncome(Money.of(1_000))
                        .foreignNonBusinessTaxPaid(Money.of(150))
                        .build())))
                .isEqualTo(FOREIGN_TAX);
    }

    /**
     * The search's margin, six times the couple's with-claims line noise ($0.23 in the default province), and the tie
     * rule's cent.
     */
    @Test
    void aSplitsNoiseIsTheSearchsMarginAndTheTieRulesCent() {
        assertThat(pensionSplit()).isEqualTo(WorkingMoney.of(new BigDecimal("1.39")));
    }

    @Test
    void aCoupleWhoMaySplitAndLastYearsSplit() {
        assertThat(noise(couple(person("alex", 30_000), person("sam", 0))))
                .isEqualTo(pensionSplit().plus(SPOUSE));
        assertThat(noise(couple(
                        person("alex", 30_000).toBuilder()
                                .splitPensionDeductionLastYear(Money.of(5_000))
                                .build(),
                        person("sam", 0))))
                .isEqualTo(pensionSplit()
                        .plus(PensionSplitting.LeastTax.NEAR_THE_LEAST.toWorking())
                        .plus(SPOUSE));
    }

    @Test
    void everyTermTogether() {
        var request = couple(
                        person("alex", 30_000).toBuilder()
                                .foreignNonBusinessIncome(Money.of(1_000))
                                .foreignNonBusinessTaxPaid(Money.of(150))
                                .splitPensionDeductionLastYear(Money.of(5_000))
                                .build(),
                        person("sam", 0))
                .toBuilder()
                .donations(Money.of(1_000))
                .build();
        assertThat(noise(request))
                .isEqualTo(GIFTS.plus(FOREIGN_TAX)
                        .plus(pensionSplit())
                        .plus(PensionSplitting.LeastTax.NEAR_THE_LEAST.toWorking())
                        .plus(SPOUSE));
    }

    /** {@code request}'s noise, its returns filed as personal tax chooses (without shares: the request has none). */
    private static WorkingMoney noise(PersonalTaxRequest request) {
        var calculator = personalTax();
        return DefaultSharesAtDeathCalculator.filingNoise(request, calculator.calculate(request), calculator);
    }

    /** A couple's split's noise in the default province. */
    private static WorkingMoney pensionSplit() {
        return DefaultSharesAtDeathCalculator.pensionSplitNoise(personalTax(), Province.DEFAULT, Province.DEFAULT);
    }

    private static PersonalTaxCalculator personalTax() {
        return PersonalTaxEngineTestUtils.calculator();
    }

    private static PersonalTaxRequest single(PersonalTaxRequest.Taxpayer person) {
        return PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(person))
                .build();
    }

    private static PersonalTaxRequest couple(PersonalTaxRequest.Taxpayer first, PersonalTaxRequest.Taxpayer second) {
        return PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(true)
                .people(List.of(first, second))
                .build();
    }

    private static PersonalTaxRequest.Taxpayer person(String id, long pension) {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(PersonId.of(id))
                .age(70)
                .pensionPlanIncome(Money.of(pension))
                .build();
    }
}
