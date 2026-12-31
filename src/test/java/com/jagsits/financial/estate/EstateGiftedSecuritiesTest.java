package com.jagsits.financial.estate;

import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.calculate;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.tax.T3Policy;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Estate / T3 rules for gifts of publicly listed securities (ITA ss. 38(a.1), 104(21), 104(13.2), 118.1(1), 120.2(1),
 * 127.52(1)(d.1), 127.55(e)): validation, allocation/designation room, alter ego death-year AMT exemption, minimum tax
 * carryover room, and default donation optimization through {@link EstateIncomeTaxCalculator}.
 */
class EstateGiftedSecuritiesTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);

    @Test
    void negativeGiftedSecuritiesAndPreFirstStoredYearAreRefused() {
        assertThatExceptionOfType(InvalidRequestException.class)
                .isThrownBy(() -> EstateIncomeTaxTestUtils.NORMALIZER.normalize(EstateIncomeTaxRequest.builder()
                        .year(YEAR)
                        .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                        .giftedSecuritiesCapitalGains(Money.of(-1))
                        .build()))
                .satisfies(e -> assertThat(e.getErrors())
                        .extracting(ValidationError::field)
                        .contains("giftedSecuritiesCapitalGains"));

        assertThatExceptionOfType(InvalidRequestException.class)
                .isThrownBy(() -> EstateIncomeTaxTestUtils.NORMALIZER.normalize(EstateIncomeTaxRequest.builder()
                        .year(Year.of(2024))
                        .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                        .giftedSecuritiesCapitalGains(Money.of(10_000))
                        .build()));
    }

    @Test
    void giftedSecuritiesAddNoAllocationOrSection104DesignationRoom() {
        var response = calculate(EstateIncomeTaxRequest.builder()
                .year(YEAR)
                .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                .investmentIncome(Money.of(10_000))
                .giftedSecuritiesCapitalGains(Money.of(100_000))
                .allocations(List.of(EstateIncomeTaxRequest.Allocation.builder()
                        .name("Pat")
                        .capitalGains(Money.of(20_000))
                        .build()))
                .build());

        var tax = response.tax();
        // s. 38(a.1) adds zero to regular totalIncome ($10,000), so the $20,000 payout scales to $10,000, and because
        // own taxable capital gains are nil, s. 104(21) designates $0 in box 21 and puts $10,000 in box 26.
        assertThat(tax.totalIncome()).isEqualTo(Money.of(10_000));
        assertThat(tax.incomeAllocations()).isEqualTo(Money.of(10_000));
        assertThat(tax.netIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.slips()).singleElement().satisfies(slip -> {
            assertThat(slip.capitalGains()).isEqualTo(Money.ZERO);
            assertThat(slip.otherIncome()).isEqualTo(Money.of(10_000));
        });
        assertThat(tax.minimumTax().netAdjustedTaxableIncome()).isEqualTo(Money.of(30_000));
        assertThat(tax.minimumTax().minimumAmount()).isEqualTo(Money.of(6_150));
        assertThat(tax.federalTax()).isEqualTo(Money.of(6_150));

        var explicitSlip = calculate(EstateIncomeTaxRequest.builder()
                .year(YEAR)
                .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                .investmentIncome(Money.of(10_000))
                .giftedSecuritiesCapitalGains(Money.of(100_000))
                .allocations(List.of(EstateIncomeTaxRequest.Allocation.builder()
                        .name("Pat")
                        .capitalGains(Money.of(5_000))
                        .slip(EstateIncomeTaxRequest.Slip.builder()
                                .capitalGains(Money.of(5_000))
                                .build())
                        .build()))
                .build());
        assertThat(explicitSlip.warnings())
                .extracting(Warning::code)
                .contains("T3_GAINS_PAST_NET_TAXABLE_CAPITAL_GAINS");
        assertThat(explicitSlip.tax().slips()).singleElement().satisfies(slip -> {
            assertThat(slip.capitalGains()).isEqualTo(Money.ZERO);
            assertThat(slip.otherIncome()).isEqualTo(Money.of(2_500));
        });
    }

    @Test
    void section104_13_2DesignationDoesNotUseGiftedSecuritiesGains() {
        var response = calculate(EstateIncomeTaxRequest.builder()
                .year(YEAR)
                .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                .investmentIncome(Money.of(50_000))
                .giftedSecuritiesCapitalGains(Money.of(100_000))
                .netCapitalLosses(Map.of(LocalDate.parse("2025-12-31"), Money.of(25_000)))
                .policy(T3Policy.DEFAULT.withAmountsDesignated(T3Policy.AmountsDesignated.MOST_THE_LOSSES_CAN_USE))
                .allocations(List.of(EstateIncomeTaxRequest.Allocation.builder()
                        .name("Pat")
                        .otherIncome(Money.of(50_000))
                        .build()))
                .build());

        var tax = response.tax();
        assertThat(tax.incomeDesignated()).isEqualTo(Money.ZERO);
        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.ZERO);
        assertThat(tax.incomeAllocations()).isEqualTo(Money.of(50_000));
        assertThat(tax.minimumTax().netAdjustedTaxableIncome()).isEqualTo(Money.of(30_000));
    }

    @Test
    void alterEgoTrustDeathYearIsExemptFromMinimumTaxOnGiftedSecurities() {
        // s. 127.55(e) lifts s. 127.5 in an alter ego trust's death year while Schedule 12 still computes AMT figures.
        var response = calculate(EstateIncomeTaxRequest.builder()
                .year(YEAR)
                .trustType(EstateIncomeTaxRequest.TrustType.ALTER_EGO_TRUST)
                .trustCreated(LocalDate.parse("2005-01-01"))
                .settlorDateOfBirth(LocalDate.parse("1935-01-01"))
                .lifetimeBeneficiaryDateOfDeath(LocalDate.parse("2026-06-30"))
                .taxYearEnd(LocalDate.parse("2026-06-30"))
                .investmentIncome(Money.of(100_000))
                .giftedSecuritiesCapitalGains(Money.of(500_000))
                .build());

        var tax = response.tax();
        assertThat(tax.minimumTax().netAdjustedTaxableIncome()).isEqualTo(Money.of(250_000));
        assertThat(tax.minimumTax().minimumAmount()).isEqualTo(Money.of(51_250));
        assertThat(tax.minimumTax().additionalTaxes()).isEqualTo(Money.of(18_250));
        assertThat(tax.federalTax()).isEqualTo(Money.of(33_000));
        assertThat(tax.provincial().tax()).isEqualTo(Money.of(20_530));
    }

    @Test
    void giftedSecuritiesShrinkCarryoverRoomUnderSection120_2() {
        var partialRoom = calculate(EstateIncomeTaxRequest.builder()
                .year(YEAR)
                .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                .investmentIncome(Money.of(100_000))
                .giftedSecuritiesCapitalGains(Money.of(100_000))
                .minimumTaxCarriedForward(Map.of(LocalDate.parse("2025-12-31"), Money.of(10_000)))
                .build());

        // Regular federal tax $33,000; AMT on $100,000 + 30% × $100,000 = $130,000 -> $26,650, leaving $6,350 room.
        assertThat(partialRoom.tax().minimumTax().carryoverApplied()).isEqualTo(Money.of(6_350));
        assertThat(partialRoom.tax().minimumTax().carryoverByYear())
                .isEqualTo(Map.of(LocalDate.parse("2025-12-31"), Money.of(3_650)));

        var amtExceeded = calculate(EstateIncomeTaxRequest.builder()
                .year(YEAR)
                .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                .investmentIncome(Money.of(100_000))
                .giftedSecuritiesCapitalGains(Money.of(500_000))
                .minimumTaxCarriedForward(Map.of(LocalDate.parse("2025-12-31"), Money.of(10_000)))
                .build());

        assertThat(amtExceeded.tax().minimumTax().carryoverApplied()).isEqualTo(Money.ZERO);
        assertThat(amtExceeded.tax().minimumTax().additionalTaxes()).isEqualTo(Money.of(18_250));
        assertThat(amtExceeded.tax().minimumTax().carryoverByYear())
                .containsExactly(
                        Map.entry(LocalDate.parse("2025-12-31"), Money.of(10_000)),
                        Map.entry(LocalDate.parse("2026-12-31"), Money.of(18_250)));
    }

    @Test
    void defaultLeastTaxDonationClaimRespectsSeventyFivePercentLimitWithoutTwentyFivePercentBump() {
        var defaultClaim = calculate(EstateIncomeTaxRequest.builder()
                .year(YEAR)
                .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                .otherIncome(Money.of(100_000))
                .giftedSecuritiesCapitalGains(Money.of(200_000))
                .donations(Money.of(100_000))
                .build());

        // s. 118.1(1) adds no 25% B bump above 75% of regular net income ($75,000); LEAST_TAX stops at $74,999.99
        // because $0.01 × 33% = $0.0033 rounds below half a cent so the tax credits and total tax match $75,000.00.
        var defaultTax = defaultClaim.tax();
        assertThat(defaultTax.donationsClaimed()).isEqualTo(Money.of("74999.99"));
        assertThat(defaultTax.donationsCarriedForward()).isEqualTo(Money.of("25000.01"));
        assertThat(defaultTax.federalTax()).isEqualTo(Money.of("13030.40"));
        assertThat(defaultTax.provincial().tax()).isEqualTo(Money.of("9319.69"));

        var cappedClaim = calculate(EstateIncomeTaxRequest.builder()
                .year(YEAR)
                .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                .otherIncome(Money.of(100_000))
                .giftedSecuritiesCapitalGains(Money.of(200_000))
                .donations(Money.of(100_000))
                .donationsClaimed(Money.of(100_000))
                .build());

        var cappedTax = cappedClaim.tax();
        assertThat(cappedTax.donationsClaimed()).isEqualTo(Money.of(75_000));
        assertThat(cappedTax.donationsCarriedForward()).isEqualTo(Money.of(25_000));
        assertThat(cappedTax.totalTax()).isEqualTo(defaultTax.totalTax());
    }
}
