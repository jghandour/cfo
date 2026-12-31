package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NetCapitalLosses;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Gifts of publicly listed securities (ITA ss. 38(a.1), 118.1(1), 127.52(1)(d.1), (i)(ii), 127.55(c), (f)(i)) on
 * personal returns and trust T3 returns ({@link EstateIncome}), covering rules that scenarios do not isolate: s. 3(b)
 * loss netting, carryover interaction, half-cent rounding, final-return AMT exemption, validation bounds, and T3
 * Schedule 12.
 */
class GiftedSecuritiesTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final PersonId ALEX = PersonId.of("alex");

    private static final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();

    private static final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();

    private static final PersonalTaxEngine engine = PersonalTaxEngineTestUtils.taxEngine();

    @Test
    void regularLossNetsWithGiftedGainInAmtWhileStayingCapitalLossForYear() {
        var partial = calculate(taxpayer()
                .interestAndInvestmentIncome(Money.of(100_000))
                .sharesGainOrLoss(Money.of(-10_000))
                .giftedSecuritiesCapitalGains(Money.of(50_000))
                .build());
        var partialTax = tax(partial);
        assertThat(partialTax.taxableCapitalGains()).isEqualTo(Money.ZERO);
        assertThat(partialTax.netIncome()).isEqualTo(Money.of(100_000));
        assertThat(partialTax.t691().adjustedTaxableIncome()).isEqualTo(Money.of(105_000));
        assertThat(partial.carriedForward().netCapitalLosses().get(ALEX)).isEqualTo(Map.of(YEAR, Money.of(5_000)));

        var absorbed = calculate(taxpayer()
                .interestAndInvestmentIncome(Money.of(100_000))
                .sharesGainOrLoss(Money.of(-20_000))
                .giftedSecuritiesCapitalGains(Money.of(50_000))
                .build());
        var absorbedTax = tax(absorbed);
        assertThat(absorbedTax.taxableCapitalGains()).isEqualTo(Money.ZERO);
        assertThat(absorbedTax.t691().adjustedTaxableIncome()).isEqualTo(Money.of(100_000));
        assertThat(absorbed.carriedForward().netCapitalLosses().get(ALEX)).isEqualTo(Map.of(YEAR, Money.of(10_000)));
    }

    @Test
    void fractionalThirtyPercentRoundsHalfUpAtLine93() {
        // $100.05 * 0.30 = $30.015, rounded once half-up at line 93 to $30.02; and -$0.01 + $50.05 * 0.30 = $15.005
        // -> $15.01 when netted with a regular loss.
        var gainOnly = calculate(taxpayer()
                .interestAndInvestmentIncome(Money.of(260_000))
                .giftedSecuritiesCapitalGains(Money.of("100.05"))
                .build());
        assertThat(tax(gainOnly).t691().adjustedTaxableIncome()).isEqualTo(Money.of("260030.02"));

        var netted = calculate(taxpayer()
                .interestAndInvestmentIncome(Money.of(260_000))
                .sharesGainOrLoss(Money.of("-0.01"))
                .giftedSecuritiesCapitalGains(Money.of("50.05"))
                .build());
        assertThat(tax(netted).t691().adjustedTaxableIncome()).isEqualTo(Money.of("260015.01"));
    }

    @Test
    void netCapitalLossCarryoverInteractsThroughSection3bAndDeathYear() {
        var ordinaryYear = calculate(taxpayer()
                .interestAndInvestmentIncome(Money.of(100_000))
                .netCapitalLosses(Map.of(Year.of(2024), Money.of(5_000)))
                .giftedSecuritiesCapitalGains(Money.of(50_000))
                .build());
        var ordinaryTax = tax(ordinaryYear);
        assertThat(ordinaryTax.netCapitalLossesClaimed()).isEqualTo(Money.ZERO);
        assertThat(ordinaryTax.t691().adjustedTaxableIncome()).isEqualTo(Money.of(115_000));
        assertThat(ordinaryYear.carriedForward().netCapitalLosses().get(ALEX))
                .isEqualTo(Map.of(Year.of(2024), Money.of(5_000)));

        // Year before death (s. 111(2)(a)): $100,000 net capital loss deducted against other income; s.
        // 127.52(1)(i)(ii) min(A, B) equals line 25300 ($100,000), leaving adjusted taxable income $500,000.
        var beforeDeath = engine.tax(
                YEAR,
                TaxpayerIncome.builder()
                        .province(Province.ON)
                        .age(80)
                        .status(TaxpayerIncome.Status.NONE.toBuilder()
                                .diesThisYearOrNext(true)
                                .build())
                        .lines(T1Income.builder()
                                .interestAndInvestmentIncome(Money.of(300_000))
                                .build())
                        .taxableDeductions(TaxpayerIncome.TaxableDeductions.NONE.toBuilder()
                                .netCapitalLosses(NetCapitalLosses.of(Map.of(Year.of(2024), Money.of(100_000))))
                                .build())
                        .elections(TaxpayerIncome.Elections.NONE.toBuilder()
                                .netCapitalLosses(new Claim.Given(Money.of(100_000)))
                                .build())
                        .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                                .giftedSecuritiesCapitalGains(Money.of(1_000_000))
                                .build())
                        .build(),
                InflationIndex.of(YEAR, Rate.ZERO));
        assertThat(beforeDeath.taxableIncome()).isEqualTo(Money.of(200_000));
        assertThat(beforeDeath.netCapitalLossesClaimed()).isEqualTo(Money.of(100_000));
        assertThat(beforeDeath.netCapitalLosses()).isEmpty();
        assertThat(beforeDeath.t691().adjustedTaxableIncome()).isEqualTo(Money.of(500_000));
    }

    @Test
    void finalReturnIncludesThirtyPercentInAdjustedTaxableIncomeButIsExemptFromMinimumTax() {
        var response = calculate(taxpayer()
                .dateOfDeath(LocalDate.parse("2026-06-15"))
                .interestAndInvestmentIncome(Money.of(100_000))
                .employmentIncomeOwedAtDeath(Money.of(40_000))
                .giftedSecuritiesCapitalGains(Money.of(1_000_000))
                .build());
        var tax = tax(response);
        assertThat(tax.taxableIncome()).isEqualTo(Money.of(100_000));
        assertThat(Objects.requireNonNull(tax.rightsOrThingsTax()).isPositive()).isTrue();
        assertThat(tax.t691().adjustedTaxableIncome()).isEqualTo(Money.of(400_000));
        assertThat(tax.t691().netAdjustedTaxableIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.t691().minimumAmount()).isEqualTo(Money.ZERO);
        assertThat(tax.minimumTax()).isEqualTo(Money.ZERO);
        assertThat(tax.t691().additionalTaxes()).isEqualTo(Money.ZERO);
        assertThat(tax.provincial().minimumTax()).isEqualTo(Money.ZERO);
    }

    @Test
    void negativeGiftedSecuritiesAndYearBeforeFirstStoredTableAreRefused() {
        assertThatThrownBy(() -> normalizer.normalize(PersonalTaxRequest.builder()
                        .year(YEAR)
                        .people(List.of(taxpayer()
                                .giftedSecuritiesCapitalGains(Money.of(-1))
                                .build()))
                        .build()))
                .isInstanceOf(InvalidRequestException.class);

        assertThatThrownBy(() -> normalizer.normalize(PersonalTaxRequest.builder()
                        .year(Year.of(2024))
                        .people(List.of(taxpayer()
                                .giftedSecuritiesCapitalGains(Money.of(100_000))
                                .build()))
                        .build()))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void nonGreTrustZeroInclusionDonationCapAndSchedule12Amt() {
        var tax = estateTax(EstateIncome.builder()
                .rates(TrustRates.TOP)
                .province(Province.ON)
                .investmentIncome(Money.of(100_000))
                .giftedSecuritiesCapitalGains(Money.of(1_000_000))
                .donations(Money.of(90_000))
                .donationsClaimed(new Claim.Given(Money.of(90_000)))
                .allocations(List.of(
                        EstateAllocation.builder().otherIncome(Money.of(50_000)).build()))
                .build());

        assertThat(tax.taxableCapitalGains()).isEqualTo(Money.ZERO);
        assertThat(tax.totalIncome()).isEqualTo(Money.of(100_000));
        assertThat(tax.incomeAllocations()).isEqualTo(Money.of(50_000));
        assertThat(tax.netIncome()).isEqualTo(Money.of(50_000));
        assertThat(tax.taxableIncome()).isEqualTo(Money.of(50_000));
        assertThat(tax.slips().getFirst().capitalGains()).isEqualTo(Money.ZERO);
        assertThat(tax.slips().getFirst().otherIncome()).isEqualTo(Money.of(50_000));
        // s. 118.1(1): 75% of $50,000 regular net income = $37,500 (no 25% bump because s. 38(a.1) taxable gain = 0).
        assertThat(tax.donationsClaimed()).isEqualTo(Money.of(37_500));
        assertThat(tax.donationsCarriedForward()).isEqualTo(Money.of(52_500));
        // Schedule 12 AMT: $50,000 + 30% * $1,000,000 = $350,000; min = 20.5% * $350,000 - 80% * $12,337 = $61,880.40.
        assertThat(tax.minimumTax().netAdjustedTaxableIncome()).isEqualTo(Money.of(350_000));
        assertThat(tax.minimumTax().minimumAmount()).isEqualTo(Money.of("61880.40"));
        assertThat(tax.minimumTax().additionalTaxes()).isEqualTo(Money.of("57717.40"));
        assertThat(tax.federalTax()).isEqualTo(Money.of("61880.40"));
        // Ontario T3ON: regular $3,760.97 ($50,000 * 20.53% - $6,504.03) + additional tax ($14,218.19 + $7,962.19).
        assertThat(tax.provincial().tax()).isEqualTo(Money.of("25941.35"));
    }

    @Test
    void trustLossNettingUnderSection3bAndCarryoverLimit() {
        var partialNetted = estateTax(EstateIncome.builder()
                .rates(TrustRates.TOP)
                .province(Province.ON)
                .investmentIncome(Money.of(100_000))
                .capitalGains(Money.of(-10_000))
                .giftedSecuritiesCapitalGains(Money.of(50_000))
                .build());
        assertThat(partialNetted.netCapitalLoss()).isEqualTo(Money.of(5_000));
        assertThat(partialNetted.minimumTax().netAdjustedTaxableIncome()).isEqualTo(Money.of(105_000));

        var fullyAbsorbed = estateTax(EstateIncome.builder()
                .rates(TrustRates.TOP)
                .province(Province.ON)
                .investmentIncome(Money.of(100_000))
                .capitalGains(Money.of(-20_000))
                .giftedSecuritiesCapitalGains(Money.of(50_000))
                .build());
        assertThat(fullyAbsorbed.netCapitalLoss()).isEqualTo(Money.of(10_000));
        assertThat(fullyAbsorbed.minimumTax().netAdjustedTaxableIncome()).isEqualTo(Money.of(100_000));

        var noRegularGainsForCarryover = estateTax(EstateIncome.builder()
                .rates(TrustRates.TOP)
                .province(Province.ON)
                .investmentIncome(Money.of(100_000))
                .netCapitalLosses(NetCapitalLosses.of(Map.of(LocalDate.parse("2024-12-31"), Money.of(10_000))))
                .giftedSecuritiesCapitalGains(Money.of(100_000))
                .build());
        assertThat(noRegularGainsForCarryover.netCapitalLossDeduction()).isEqualTo(Money.ZERO);
        assertThat(noRegularGainsForCarryover.minimumTax().netAdjustedTaxableIncome())
                .isEqualTo(Money.of(130_000));

        var withRegularGainCarryover = estateTax(EstateIncome.builder()
                .rates(TrustRates.TOP)
                .province(Province.ON)
                .investmentIncome(Money.of(100_000))
                .capitalGains(Money.of(10_000))
                .netCapitalLosses(NetCapitalLosses.of(Map.of(LocalDate.parse("2024-12-31"), Money.of(10_000))))
                .giftedSecuritiesCapitalGains(Money.of(100_000))
                .build());
        assertThat(withRegularGainCarryover.netCapitalLossDeduction()).isEqualTo(Money.of(5_000));
        assertThat(withRegularGainCarryover.minimumTax().netAdjustedTaxableIncome())
                .isEqualTo(Money.of(135_000));
    }

    @Test
    void graduatedRateEstateExemptFromMinimumTaxWhileSchedule12ComputesCarryover() {
        var tax = estateTax(EstateIncome.builder()
                .rates(TrustRates.GRADUATED)
                .province(Province.ON)
                .investmentIncome(Money.of(50_000))
                .giftedSecuritiesCapitalGains(Money.of(500_000))
                .build());

        assertThat(tax.taxableIncome()).isEqualTo(Money.of(50_000));
        assertThat(tax.minimumTax().netAdjustedTaxableIncome()).isEqualTo(Money.of(200_000));
        assertThat(tax.minimumTax().minimumAmount()).isEqualTo(Money.of(41_000));
        assertThat(tax.minimumTax().additionalTaxes()).isEqualTo(Money.of(34_000));
        assertThat(tax.federalTax()).isEqualTo(Money.of(7_000));
        assertThat(tax.provincial().tax()).isEqualTo(Money.of(2_525));
    }

    private PersonalTaxResponse calculate(PersonalTaxRequest.Taxpayer person) {
        return calculator.calculate(normalizer.normalize(
                PersonalTaxRequest.builder().year(YEAR).people(List.of(person)).build()));
    }

    private static PersonalTax tax(PersonalTaxResponse response) {
        return Objects.requireNonNull(response.people().get(ALEX)).tax();
    }

    private static PersonalTaxRequest.Taxpayer.TaxpayerBuilder taxpayer() {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .name("Alex")
                .province(Province.ON)
                .age(50);
    }

    private PersonalTaxEngine.GraduatedRateEstateTax estateTax(EstateIncome income) {
        return engine.graduatedRateEstate(YEAR, income, InflationIndex.of(YEAR, Rate.ZERO));
    }
}
