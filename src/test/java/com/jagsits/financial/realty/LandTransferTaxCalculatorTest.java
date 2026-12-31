package com.jagsits.financial.realty;

import static com.jagsits.financial.realty.LandTransferTaxTestUtils.calculate;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.realty.LandTransferTaxCalculator.LandTransferTaxRequest;
import com.jagsits.financial.realty.OntarioPurchase.FirstTimePurchaser;
import java.time.LocalDate;
import java.time.Year;
import java.util.Arrays;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class LandTransferTaxCalculatorTest implements WithAssertions {

    private static List<String> violationFields(LandTransferTaxRequest request) {
        try {
            LandTransferTaxTestUtils.NORMALIZER.normalize(request);
            return List.of();
        } catch (InvalidRequestException e) {
            return e.getErrors().stream().map(err -> err.field()).toList();
        }
    }

    @Test
    void ontarioMarginalBracketsAndResidentialSurtax() {
        // $0 -> $0
        var zero = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.ZERO)
                .build());
        assertThat(zero.tax()).isEqualByComparingTo(Money.ZERO);
        assertThat(zero.payable()).isEqualByComparingTo(Money.ZERO);

        // $55,000 -> $275.00
        var b1 = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("55000"))
                .build());
        assertThat(b1.tax()).isEqualByComparingTo(Money.of("275.00"));

        // $250,000 -> $275 + $1,950 = $2,225.00
        var b2 = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("250000"))
                .build());
        assertThat(b2.tax()).isEqualByComparingTo(Money.of("2225.00"));

        // $400,000 -> $2,225 + $2,250 = $4,475.00
        var b3 = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("400000"))
                .build());
        assertThat(b3.tax()).isEqualByComparingTo(Money.of("4475.00"));

        // $750,000 -> $4,475 + 2% of $350,000 ($7,000) = $11,475.00
        var b4 = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("750000"))
                .build());
        assertThat(b4.tax()).isEqualByComparingTo(Money.of("11475.00"));
        assertThat(b4.refund()).isEqualByComparingTo(Money.ZERO);
        assertThat(b4.payable()).isEqualByComparingTo(Money.of("11475.00"));

        // $2,500,000 with 1 or 2 single family residences -> $4,475 + 2% of $2,100,000 ($42,000) + 0.5% of $500,000
        // ($2,500) = $48,975.00
        var over2mRes = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("2500000"))
                .provincial(OntarioPurchase.builder().singleFamilyResidences(2).build())
                .build());
        assertThat(over2mRes.tax()).isEqualByComparingTo(Money.of("48975.00"));

        // $2,500,000 with 0 (commercial/land) or 3 (triplex) units -> no 0.5% surtax: $46,475.00
        var over2mLand = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("2500000"))
                .provincial(OntarioPurchase.builder().singleFamilyResidences(0).build())
                .build());
        assertThat(over2mLand.tax()).isEqualByComparingTo(Money.of("46475.00"));

        var over2mTriplex = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("2500000"))
                .provincial(OntarioPurchase.builder().singleFamilyResidences(3).build())
                .build());
        assertThat(over2mTriplex.tax()).isEqualByComparingTo(Money.of("46475.00"));

        assertThat(LandTransferTaxTestUtils.CALCULATOR.tablesUsed(Year.of(2026)).read())
                .isNotEmpty();
    }

    @Test
    void ontarioFirstTimeHomebuyerRefundFullPartialAndCapped() {
        // $500,000 home -> tax $6,475; 100% qualifying -> full $4,000 refund, payable $2,475
        var full = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("500000"))
                .provincial(OntarioPurchase.builder()
                        .firstTimePurchasers(List.of(FirstTimePurchaser.builder()
                                .share(Rate.ONE)
                                .qualifying(true)
                                .build()))
                        .build())
                .build());
        assertThat(full.tax()).isEqualByComparingTo(Money.of("6475.00"));
        assertThat(full.refund()).isEqualByComparingTo(Money.of("4000.00"));
        assertThat(full.payable()).isEqualByComparingTo(Money.of("2475.00"));

        // $500,000 home -> tax $6,475; 50% qualifying + 50% non-qualifying -> 50% of $4,000 = $2,000 refund
        var half = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("500000"))
                .provincial(OntarioPurchase.builder()
                        .firstTimePurchasers(List.of(
                                FirstTimePurchaser.builder()
                                        .share(Rate.of("0.5"))
                                        .qualifying(true)
                                        .build(),
                                FirstTimePurchaser.builder()
                                        .share(Rate.of("0.5"))
                                        .qualifying(false)
                                        .build()))
                        .build())
                .build());
        assertThat(half.refund()).isEqualByComparingTo(Money.of("2000.00"));
        assertThat(half.payable()).isEqualByComparingTo(Money.of("4475.00"));

        // $300,000 home -> tax $2,975 (< $4,000); 100% qualifying -> refund capped at tax $2,975, payable $0
        var cappedByTax = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("300000"))
                .provincial(OntarioPurchase.builder()
                        .firstTimePurchasers(List.of(FirstTimePurchaser.builder()
                                .share(Rate.ONE)
                                .qualifying(true)
                                .build()))
                        .build())
                .build());
        assertThat(cappedByTax.tax()).isEqualByComparingTo(Money.of("2975.00"));
        assertThat(cappedByTax.refund()).isEqualByComparingTo(Money.of("2975.00"));
        assertThat(cappedByTax.payable()).isEqualByComparingTo(Money.ZERO);

        // $300,000 home -> tax $2,975 (< $4,000); 50% qualifying -> min($2,975, $4,000) * 50% = $1,487.50 (s. 9.2(3),
        // not min($2,975, $4,000 * 50%) = $2,000)
        var cappedByTaxHalf = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("300000"))
                .provincial(OntarioPurchase.builder()
                        .firstTimePurchasers(List.of(
                                FirstTimePurchaser.builder()
                                        .share(Rate.of("0.5"))
                                        .qualifying(true)
                                        .build(),
                                FirstTimePurchaser.builder()
                                        .share(Rate.of("0.5"))
                                        .qualifying(false)
                                        .build()))
                        .build())
                .build());
        assertThat(cappedByTaxHalf.tax()).isEqualByComparingTo(Money.of("2975.00"));
        assertThat(cappedByTaxHalf.refund()).isEqualByComparingTo(Money.of("1487.50"));
        assertThat(cappedByTaxHalf.payable()).isEqualByComparingTo(Money.of("1487.50"));

        // No qualifying purchasers -> $0 refund
        var noneQualifying = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("500000"))
                .provincial(OntarioPurchase.builder()
                        .firstTimePurchasers(List.of(FirstTimePurchaser.builder()
                                .share(Rate.ONE)
                                .qualifying(false)
                                .build()))
                        .build())
                .build());
        assertThat(noneQualifying.refund()).isEqualByComparingTo(Money.ZERO);

        // Empty list -> $0 refund
        var emptyList = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("500000"))
                .provincial(OntarioPurchase.builder().build())
                .build());
        assertThat(emptyList.refund()).isEqualByComparingTo(Money.ZERO);

        // Zero consideration with qualifying purchaser -> $0 refund (!tax.isPositive() branch)
        var zeroTax = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.ZERO)
                .provincial(OntarioPurchase.builder()
                        .firstTimePurchasers(List.of(FirstTimePurchaser.builder()
                                .share(Rate.ONE)
                                .qualifying(true)
                                .build()))
                        .build())
                .build());
        assertThat(zeroTax.refund()).isEqualByComparingTo(Money.ZERO);

        // Zero residences with non-qualifying purchaser -> $0 refund (singleFamilyResidences < 1 branch)
        var nonRes = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("500000"))
                .provincial(OntarioPurchase.builder()
                        .singleFamilyResidences(0)
                        .firstTimePurchasers(List.of(FirstTimePurchaser.builder()
                                .share(Rate.ONE)
                                .qualifying(false)
                                .build()))
                        .build())
                .build());
        assertThat(nonRes.refund()).isEqualByComparingTo(Money.ZERO);
    }

    @Test
    void torontoMunicipalLandTransferTaxSchedulesRebateAndMinimum() {
        // Standard residential $750,000 in Toronto (2026-06-15): ON $11,475 + Toronto $11,475 = $22,950
        var standard = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("750000"))
                .provincial(OntarioPurchase.builder().toronto(true).build())
                .build());
        assertThat(standard.tax()).isEqualByComparingTo(Money.of("11475.00"));
        assertThat(standard.municipalTax()).isEqualByComparingTo(Money.of("11475.00"));
        assertThat(standard.municipalRefund()).isEqualByComparingTo(Money.ZERO);
        assertThat(standard.payable()).isEqualByComparingTo(Money.of("22950.00"));

        // 2017-03-01 to 2023-12-31 schedule (§ 760-9.1): $3,500,000 residential -> 2.5% over $2M
        // Base up to $2M: $4,475 + 2% of $1,600,000 ($32,000) = $36,475; + 2.5% of $1,500,000 ($37,500) = $73,975
        var pre2024 = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2023-12-31"))
                .valueOfTheConsideration(Money.of("3500000"))
                .provincial(OntarioPurchase.builder().toronto(true).build())
                .build());
        assertThat(pre2024.tax()).isEqualByComparingTo(Money.of("73975.00"));
        assertThat(pre2024.municipalTax()).isEqualByComparingTo(Money.of("73975.00"));
        assertThat(pre2024.payable()).isEqualByComparingTo(Money.of("147950.00"));

        // 2024-01-01 to 2026-03-31 schedule (§ 760-9.2): $3,500,000 residential -> 2.5% ($2M-$3M) + 3.5% ($3M-$3.5M)
        // $36,475 + $25,000 + $17,500 = $78,975
        var lux2024 = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-03-31"))
                .valueOfTheConsideration(Money.of("3500000"))
                .provincial(OntarioPurchase.builder().toronto(true).build())
                .build());
        assertThat(lux2024.municipalTax()).isEqualByComparingTo(Money.of("78975.00"));

        // 2026-04-01 onward schedule (By-law 132-2026): $25,000,000 residential (hits every luxury tier)
        // Up to $3M: $61,475
        // $3M-$4M @ 4.40% = $44,000
        // $4M-$5M @ 5.45% = $54,500
        // $5M-$10M @ 6.50% = $325,000
        // $10M-$20M @ 7.55% = $755,000
        // $20M-$25M @ 8.60% = $430,000
        // Total = $1,669,975.00
        var lux2026 = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-04-01"))
                .valueOfTheConsideration(Money.of("25000000"))
                .provincial(OntarioPurchase.builder()
                        .singleFamilyResidences(2)
                        .toronto(true)
                        .build())
                .build());
        assertThat(lux2026.municipalTax()).isEqualByComparingTo(Money.of("1669975.00"));

        // Non-residential (0 units) and 3+ residences in Toronto: flat 2% over $400k (no luxury brackets)
        // $3,500,000 -> $4,475 + 2% of $3,100,000 ($62,000) = $66,475.00
        var commercial = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("3500000"))
                .provincial(OntarioPurchase.builder()
                        .singleFamilyResidences(0)
                        .toronto(true)
                        .build())
                .build());
        assertThat(commercial.municipalTax()).isEqualByComparingTo(Money.of("66475.00"));

        var triplex = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("3500000"))
                .provincial(OntarioPurchase.builder()
                        .singleFamilyResidences(3)
                        .toronto(true)
                        .build())
                .build());
        assertThat(triplex.municipalTax()).isEqualByComparingTo(Money.of("66475.00"));

        // First-time buyer rebate in Toronto (§ 760-60): $500,000 -> ON $6,475 - $4,000 = $2,475;
        // Toronto $6,475 - $4,475 = $2,000; total payable $4,475
        var fthb = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("500000"))
                .provincial(OntarioPurchase.builder()
                        .toronto(true)
                        .firstTimePurchasers(List.of(FirstTimePurchaser.builder()
                                .share(Rate.ONE)
                                .qualifying(true)
                                .build()))
                        .build())
                .build());
        assertThat(fthb.refund()).isEqualByComparingTo(Money.of("4000.00"));
        assertThat(fthb.municipalRefund()).isEqualByComparingTo(Money.of("4475.00"));
        assertThat(fthb.payable()).isEqualByComparingTo(Money.of("4475.00"));

        // $400,000 home -> Toronto tax $4,475, rebate $4,475 -> municipal payable $0; ON $4,475 - $4,000 = $475
        var fthb400k = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("400000"))
                .provincial(OntarioPurchase.builder()
                        .toronto(true)
                        .firstTimePurchasers(List.of(FirstTimePurchaser.builder()
                                .share(Rate.ONE)
                                .qualifying(true)
                                .build()))
                        .build())
                .build());
        assertThat(fthb400k.municipalTax()).isEqualByComparingTo(Money.of("4475.00"));
        assertThat(fthb400k.municipalRefund()).isEqualByComparingTo(Money.of("4475.00"));
        assertThat(fthb400k.payable()).isEqualByComparingTo(Money.of("475.00"));

        // § 760-10 minimum tax: net municipal tax < $72 is waived ($14,398 * 0.5% = $71.99 -> $0 municipal payable)
        var belowMin = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("14398"))
                .provincial(OntarioPurchase.builder().toronto(true).build())
                .build());
        assertThat(belowMin.tax()).isEqualByComparingTo(Money.of("71.99"));
        assertThat(belowMin.municipalTax()).isEqualByComparingTo(Money.of("71.99"));
        assertThat(belowMin.payable()).isEqualByComparingTo(Money.of("71.99"));

        // At exactly $72.00 ($14,400 * 0.5% = $72.00), municipal tax IS payable: $72 + $72 = $144.00
        var atMin = calculate(LandTransferTaxRequest.builder()
                .date(LocalDate.parse("2026-06-15"))
                .valueOfTheConsideration(Money.of("14400"))
                .provincial(OntarioPurchase.builder().toronto(true).build())
                .build());
        assertThat(atMin.municipalTax()).isEqualByComparingTo(Money.of("72.00"));
        assertThat(atMin.payable()).isEqualByComparingTo(Money.of("144.00"));

        // Pre-March-1-2017 Toronto conveyance is refused on date
        assertThatThrownBy(() -> LandTransferTaxTestUtils.NORMALIZER.normalize(LandTransferTaxRequest.builder()
                        .date(LocalDate.parse("2017-02-28"))
                        .valueOfTheConsideration(Money.of("500000"))
                        .provincial(OntarioPurchase.builder().toronto(true).build())
                        .build()))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .containsExactly(
                                        new ValidationError("date", "must not be before 2017-03-01 for Toronto")));

        // Pre-2017 Toronto conveyance reports only the provincial pre-2017 error (not duplicated)
        assertThatThrownBy(() -> LandTransferTaxTestUtils.NORMALIZER.normalize(LandTransferTaxRequest.builder()
                        .date(LocalDate.parse("2016-12-31"))
                        .valueOfTheConsideration(Money.of("500000"))
                        .provincial(OntarioPurchase.builder().toronto(true).build())
                        .build()))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .containsExactly(new ValidationError("date", "must not be before 2017-01-01")));
    }

    @Test
    void validationRefusesPre2017DateSharesOverOneAndNonResidentialRefund() {
        assertThatThrownBy(() -> LandTransferTaxTestUtils.NORMALIZER.normalize(LandTransferTaxRequest.builder()
                        .date(LocalDate.parse("2016-12-31"))
                        .valueOfTheConsideration(Money.of("500000"))
                        .build()))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .containsExactly(new ValidationError("date", "must not be before 2017-01-01")));

        assertThat(violationFields(LandTransferTaxRequest.builder()
                        .date(LocalDate.parse("2026-06-15"))
                        .valueOfTheConsideration(Money.of("500000"))
                        .provincial(OntarioPurchase.builder()
                                .firstTimePurchasers(List.of(
                                        FirstTimePurchaser.builder()
                                                .share(Rate.of("0.6"))
                                                .build(),
                                        FirstTimePurchaser.builder()
                                                .share(Rate.of("0.6"))
                                                .build()))
                                .build())
                        .build()))
                .contains("provincial.firstTimePurchasers");

        assertThat(violationFields(LandTransferTaxRequest.builder()
                        .date(LocalDate.parse("2026-06-15"))
                        .valueOfTheConsideration(Money.of("500000"))
                        .provincial(OntarioPurchase.builder()
                                .singleFamilyResidences(0)
                                .firstTimePurchasers(List.of(FirstTimePurchaser.builder()
                                        .share(Rate.ONE)
                                        .qualifying(true)
                                        .build()))
                                .build())
                        .build()))
                .contains("provincial.singleFamilyResidences");

        // Null guards in validator
        assertThat(violationFields(LandTransferTaxRequest.builder()
                        .province(null)
                        .date(null)
                        .valueOfTheConsideration(null)
                        .build()))
                .contains("province", "date", "valueOfTheConsideration");

        assertThat(violationFields(LandTransferTaxRequest.builder()
                        .province(Province.ON)
                        .date(LocalDate.parse("2026-06-15"))
                        .valueOfTheConsideration(Money.of("500000"))
                        .provincial(OntarioPurchase.builder()
                                .singleFamilyResidences(null)
                                .firstTimePurchasers(Arrays.asList(
                                        null,
                                        FirstTimePurchaser.builder()
                                                .share(null)
                                                .qualifying(true)
                                                .build()))
                                .build())
                        .build()))
                .isNotEmpty();

        assertThat(violationFields(LandTransferTaxRequest.builder()
                        .date(LocalDate.parse("2026-06-15"))
                        .valueOfTheConsideration(Money.of("500000"))
                        .provincial(OntarioPurchase.builder()
                                .firstTimePurchasers(null)
                                .build())
                        .build()))
                .contains("provincial.firstTimePurchasers");
        // Date null with valid province, and mismatched provincial purchase type
        assertThat(violationFields(LandTransferTaxRequest.builder()
                        .province(Province.ON)
                        .date(null)
                        .valueOfTheConsideration(Money.of("500000"))
                        .provincial(() -> null)
                        .build()))
                .contains("date", "provincial");
    }
}
