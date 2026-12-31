package com.jagsits.financial.personal.attribution;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import jakarta.validation.ConstraintValidatorContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Covers calculator edge paths (split income through trust, zero/negative trust income with payers, s. 75(2)
 * non-resident/split-income/zero-dividend branches, s. 56(4.1) non-main-reason loans and zero-period cases) and
 * validator incomplete-request guards for {@code personal.attribution} (spousal attribution).
 */
class SpousalAttributionRulesAndValidationTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final LocalDate JAN_1 = LocalDate.parse("2026-01-01");
    private static final LocalDate JUN_1 = LocalDate.parse("2026-06-01");
    private static final LocalDate DEC_31 = LocalDate.parse("2026-12-31");

    @Test
    void trustSplitIncomeNegativeTrustIncomeAndPayerEdgePaths() {
        // 1) Through trust: split-income earning with trustCapitalGains + non-split earning;
        //    trust has a payer with pool=0 and negative trust income from reached property (loss -> floored at 0)
        //    plus a DividendReceived 100% attributed under s. 75(2) (trustsOwn == 0)
        //    plus a loan lent for value (attributedUnder == empty) with beneficiariesIncome (lentToSplit == false)
        var holdingA = SpousalAttributionRequest.Holding.builder()
                .parts(Map.of("a", BigDecimal.ONE, "b", BigDecimal.ONE))
                .propertysParts(List.of("a"))
                .build();
        var holdingB = SpousalAttributionRequest.Holding.builder()
                .parts(Map.of("a", BigDecimal.ONE, "b", BigDecimal.ONE))
                .propertysParts(List.of("b"))
                .build();
        var request = SpousalAttributionRequest.builder()
                .year(YEAR)
                .attributionPeriods(List.of(SpousalAttributionRequest.Period.builder()
                        .startDate(JAN_1)
                        .endDate(DEC_31)
                        .build()))
                .earnings(List.of(
                        SpousalAttributionRequest.Earned.builder()
                                .date(JUN_1)
                                .splitIncome(true)
                                .amounts(PropertyIncome.builder()
                                        .interestAndInvestmentIncome(Money.of(1_000))
                                        .trustCapitalGains(Money.of(500))
                                        .build())
                                .payer("p1")
                                .build(),
                        SpousalAttributionRequest.Earned.builder()
                                .date(JUN_1)
                                .amounts(PropertyIncome.builder()
                                        .interestAndInvestmentIncome(Money.of(1_000))
                                        .build())
                                .payer("p1")
                                .build(),
                        SpousalAttributionRequest.Earned.builder()
                                .date(JUN_1)
                                .amounts(PropertyIncome.builder()
                                        .carryingCharges(Money.of(50))
                                        .build())
                                .payer("p1")
                                .build()))
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .payers(List.of(SpousalAttributionRequest.Payer.builder()
                                .payer("p1")
                                .trustsIncomeFromTheHolding(Money.ZERO)
                                .build()))
                        .lentOrTransferredProperty(List.of(
                                SpousalAttributionRequest.Contributed.builder()
                                        .property("lossProp")
                                        .payer("p1")
                                        .incomeFromProperty(PropertyIncome.builder()
                                                .carryingCharges(Money.of(200))
                                                .foreignNonBusinessIncome(Money.of(100))
                                                .foreignNonBusinessTaxPaid(Money.of(25))
                                                .trustCapitalGains(Money.of(100))
                                                .build())
                                        .eligibleDividendsReceived(List.of(
                                                SpousalAttributionRequest.DividendReceived.builder()
                                                        .actualAmount(Money.of(100))
                                                        .attributedBySubsection75Point2(Money.of(100))
                                                        .holding(SpousalAttributionRequest.Holding.builder()
                                                                .parts(Map.of(
                                                                        "a", BigDecimal.ZERO, "b", BigDecimal.ONE))
                                                                .propertysParts(List.of("a"))
                                                                .build())
                                                        .build()))
                                        .build(),
                                SpousalAttributionRequest.Contributed.builder()
                                        .property("loanForValue")
                                        .payer("p1")
                                        .loan(SpousalAttributionRequest.Loan.builder()
                                                .interestRate(Rate.of("0.05"))
                                                .prescribedRate(Rate.of("0.03"))
                                                .interestPaid(true)
                                                .mainReasons(true)
                                                .beneficiariesIncome(
                                                        List.of(SpousalAttributionRequest.BeneficiaryIncome.builder()
                                                                .beneficiary("ben")
                                                                .payouts(List.of(
                                                                        SpousalAttributionRequest.Payout.builder()
                                                                                .payout("pay1")
                                                                                .date(JUN_1)
                                                                                .amount(Money.of(500))
                                                                                .payer("p1")
                                                                                .build()))
                                                                .build()))
                                                .build())
                                        .build(),
                                SpousalAttributionRequest.Contributed.builder()
                                        .property("nonHeld")
                                        .payer("p1")
                                        .holdingOfIncomesAndGains(holdingA)
                                        .incomesOrLosses(List.of(SpousalAttributionRequest.IncomeOrLoss.builder()
                                                .name("part1")
                                                .amount(Money.of(1_000))
                                                .personExistsAndResident(true)
                                                .build()))
                                        .build(),
                                SpousalAttributionRequest.Contributed.builder()
                                        .property("heldMixed")
                                        .payer("p1")
                                        .mayRevert(true)
                                        .holdingOfIncomesAndGains(holdingB)
                                        .incomesOrLosses(List.of(
                                                SpousalAttributionRequest.IncomeOrLoss.builder()
                                                        .name("part1")
                                                        .amount(Money.of(1_000))
                                                        .personExistsAndResident(false)
                                                        .build(),
                                                SpousalAttributionRequest.IncomeOrLoss.builder()
                                                        .name("part2")
                                                        .amount(Money.of(1_000))
                                                        .splitIncome(true)
                                                        .personExistsAndResident(true)
                                                        .build(),
                                                SpousalAttributionRequest.IncomeOrLoss.builder()
                                                        .name("part3")
                                                        .amount(Money.of(1_000))
                                                        .fromPropertyShare(Rate.of("0.25"))
                                                        .personExistsAndResident(true)
                                                        .build(),
                                                SpousalAttributionRequest.IncomeOrLoss.builder()
                                                        .name("part4")
                                                        .amount(Money.of(1_000))
                                                        .holding(holdingB)
                                                        .actualAmountOfDividend(Money.of(1_000))
                                                        .incomeFromTheDividend(Money.ZERO)
                                                        .personExistsAndResident(true)
                                                        .build()))
                                        .build()))
                        .build())
                .build();

        var normalized = SpousalAttributionTestUtils.NORMALIZER.normalize(request);
        var response = SpousalAttributionTestUtils.CALCULATOR.calculate(normalized);
        assertThat(response.transferor()).isEqualTo(PropertyIncome.NONE);
        assertThat(response.lentOrTransferredProperty().get("loanForValue").attributedUnder())
                .isEmpty();
        assertThat(response.lentOrTransferredProperty()
                        .get("loanForValue")
                        .creditorsIncome()
                        .get("ben")
                        .payouts()
                        .get("pay1")
                        .creditorsIncome())
                .isEqualTo(Money.ZERO);
        assertThat(response.holdingShareReached().get("part1")).isEqualTo(Ratio.ZERO);
        assertThat(response.lentOrTransferredProperty().get("heldMixed").deemedIncomeOfThePerson())
                .containsEntry("part1", Money.ZERO)
                .containsEntry("part2", Money.ZERO)
                .containsEntry("part3", Money.of(250))
                .containsEntry("part4", Money.ZERO);
    }

    @Test
    void payerWithZeroPoolAndSection74Point1WithZeroOverAndAttributedBySection74Point1() {
        // Trust with positive deemed income on p2, zero pool on p1, unkeyed earning, and s. 56(4.1) loan where
        // beneficiary has attributedBySection74Point1 > 0 with payout outside attributionPeriods (over == 0)
        // and another beneficiary with attributedBySection74Point1 > 0 inside attributionPeriods (deemed == 0).
        var request = SpousalAttributionRequest.builder()
                .year(YEAR)
                .attributionPeriods(List.of(SpousalAttributionRequest.Period.builder()
                        .startDate(JAN_1)
                        .endDate(DEC_31)
                        .build()))
                .earnings(List.of(
                        SpousalAttributionRequest.Earned.builder()
                                .date(JUN_1)
                                .amounts(PropertyIncome.builder()
                                        .interestAndInvestmentIncome(Money.of(1_000))
                                        .build())
                                .payer("p1")
                                .build(),
                        SpousalAttributionRequest.Earned.builder()
                                .date(JUN_1)
                                .amounts(PropertyIncome.builder()
                                        .interestAndInvestmentIncome(Money.of(1_000))
                                        .build())
                                .payer("p2")
                                .build(),
                        SpousalAttributionRequest.Earned.builder()
                                .date(JUN_1)
                                .amounts(PropertyIncome.builder()
                                        .carryingCharges(Money.of(100))
                                        .build())
                                .payer("p1")
                                .build()))
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .payers(List.of(
                                SpousalAttributionRequest.Payer.builder()
                                        .payer("p1")
                                        .trustsIncomeFromTheHolding(Money.ZERO)
                                        .build(),
                                SpousalAttributionRequest.Payer.builder()
                                        .payer("p2")
                                        .trustsIncomeFromTheHolding(Money.of(2_000))
                                        .build()))
                        .lentOrTransferredProperty(List.of(SpousalAttributionRequest.Contributed.builder()
                                .property("loan1")
                                .payer("p2")
                                .incomeFromProperty(PropertyIncome.builder()
                                        .interestAndInvestmentIncome(Money.of(1_000))
                                        .build())
                                .loan(SpousalAttributionRequest.Loan.builder()
                                        .interestRate(Rate.ZERO)
                                        .prescribedRate(Rate.of("0.03"))
                                        .interestPaid(false)
                                        .mainReasons(true)
                                        .beneficiariesIncome(List.of(
                                                SpousalAttributionRequest.BeneficiaryIncome.builder()
                                                        .beneficiary("zeroOver")
                                                        .attributedBySection74Point1(Money.of(100))
                                                        .attributionPeriods(
                                                                List.of(SpousalAttributionRequest.Period.builder()
                                                                        .startDate(JAN_1)
                                                                        .endDate(DEC_31)
                                                                        .build()))
                                                        .payouts(List.of(SpousalAttributionRequest.Payout.builder()
                                                                .payout("pay1")
                                                                .date(JUN_1)
                                                                .amount(Money.of(500))
                                                                .payer("p1")
                                                                .lenderResident(true)
                                                                .notDealingAtArmsLength(true)
                                                                .build()))
                                                        .build(),
                                                SpousalAttributionRequest.BeneficiaryIncome.builder()
                                                        .beneficiary("insidePeriod")
                                                        .attributedBySection74Point1(Money.of(100))
                                                        .attributionPeriods(
                                                                List.of(SpousalAttributionRequest.Period.builder()
                                                                        .startDate(JAN_1)
                                                                        .endDate(DEC_31)
                                                                        .build()))
                                                        .payouts(List.of(SpousalAttributionRequest.Payout.builder()
                                                                .payout("pay1")
                                                                .date(JUN_1)
                                                                .amount(Money.of(500))
                                                                .payer("p2")
                                                                .lenderResident(true)
                                                                .notDealingAtArmsLength(true)
                                                                .build()))
                                                        .build()))
                                        .build())
                                .build()))
                        .build())
                .build();

        var response = SpousalAttributionTestUtils.CALCULATOR.calculate(
                SpousalAttributionTestUtils.NORMALIZER.normalize(request));
        assertThat(response.transferor().getInterestAndInvestmentIncome()).isEqualTo(Money.of(1_000));
        var loanOut = response.lentOrTransferredProperty().get("loan1").creditorsIncome();
        assertThat(loanOut.get("zeroOver").payouts().get("pay1").creditorsIncome())
                .isEqualTo(Money.ZERO);
        assertThat(loanOut.get("insidePeriod").payouts().get("pay1").creditorsIncome())
                .isEqualTo(Money.of(150));
    }

    @Test
    void directLoanForValueInsideAttributionPeriodAndValidatorGuards() {
        // Direct loan qualifying under s. 74.5(2) with income + gains inside attribution period
        var directForValue = SpousalAttributionRequest.builder()
                .year(YEAR)
                .attributionPeriods(List.of(SpousalAttributionRequest.Period.builder()
                        .startDate(JAN_1)
                        .endDate(DEC_31)
                        .build()))
                .earnings(List.of(SpousalAttributionRequest.Earned.builder()
                        .date(JUN_1)
                        .amounts(PropertyIncome.builder()
                                .interestAndInvestmentIncome(Money.of(1_000))
                                .sharesGainOrLoss(Money.of(2_000))
                                .build())
                        .loan(SpousalAttributionRequest.DirectLoan.builder()
                                .interestRate(Rate.of("0.04"))
                                .prescribedRate(Rate.of("0.03"))
                                .interestPaid(true)
                                .build())
                        .build()))
                .build();
        var directResp = SpousalAttributionTestUtils.CALCULATOR.calculate(
                SpousalAttributionTestUtils.NORMALIZER.normalize(directForValue));
        assertThat(directResp.transferor()).isEqualTo(PropertyIncome.NONE);
        assertThat(directResp.recipient().getInterestAndInvestmentIncome()).isEqualTo(Money.of(1_000));
        assertThat(directResp.recipient().getSharesGainOrLoss()).isEqualTo(Money.of(2_000));

        // DatesInTheYear: period with endDate outside year, endDate before startDate, out-of-order periods,
        // and incomplete-request null guards
        var badDates = SpousalAttributionRequest.builder()
                .year(YEAR)
                .attributionPeriods(List.of(
                        SpousalAttributionRequest.Period.builder()
                                .startDate(LocalDate.parse("2025-12-01"))
                                .endDate(JUN_1)
                                .build(),
                        SpousalAttributionRequest.Period.builder()
                                .startDate(JUN_1)
                                .endDate(LocalDate.parse("2027-01-01"))
                                .build(),
                        SpousalAttributionRequest.Period.builder()
                                .startDate(DEC_31)
                                .endDate(JUN_1)
                                .build()))
                .build();
        assertThatThrownBy(() -> SpousalAttributionTestUtils.NORMALIZER.normalize(badDates))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .contains(
                                        "attributionPeriods[0].startDate",
                                        "attributionPeriods[1].startDate",
                                        "attributionPeriods[2].startDate"));
    }

    @Test
    void validatorsAndRequestMethodsAcceptIncompleteRequestsBeforeFieldValidation() {
        var ctx = Mockito.mock(ConstraintValidatorContext.class, Mockito.RETURNS_DEEP_STUBS);
        var dates = new DatesInTheYear.Validator();
        assertThat(dates.isValid(null, ctx)).isTrue();
        assertThat(dates.isValid(SpousalAttributionRequest.builder().year(null).build(), ctx))
                .isTrue();

        var named = new NamedOnce.Validator();
        assertThat(named.isValid(null, ctx)).isTrue();
        assertThat(named.isValid(SpousalAttributionRequest.builder().year(YEAR).build(), ctx))
                .isTrue();

        var holdings = new Holdings.Validator();
        assertThat(holdings.isValid(null, ctx)).isTrue();

        var keyed = new KeyedSources.Validator();
        assertThat(keyed.isValid(null, ctx)).isTrue();

        var payouts = new BeneficiariesPayouts.Validator();
        assertThat(payouts.isValid(null, ctx)).isTrue();
        assertThat(payouts.isValid(
                        SpousalAttributionRequest.Loan.builder()
                                .interestRate(Rate.ZERO)
                                .prescribedRate(Rate.ZERO)
                                .beneficiariesIncome(Arrays.asList(
                                        null,
                                        SpousalAttributionRequest.BeneficiaryIncome.builder()
                                                .beneficiary(null)
                                                .attributedBySection74Point1(null)
                                                .deemedIncomeFromTheProperty(null)
                                                .payouts(Arrays.asList(
                                                        null,
                                                        SpousalAttributionRequest.Payout.builder()
                                                                .payout(null)
                                                                .date(null)
                                                                .amount(null)
                                                                .build()))
                                                .build()))
                                .build(),
                        ctx))
                .isTrue();

        // Incomplete request with nulls inside lists exercised via normalizer / validators
        var incomplete = SpousalAttributionRequest.builder()
                .year(YEAR)
                .attributionPeriods(Arrays.asList(
                        null,
                        SpousalAttributionRequest.Period.builder()
                                .startDate(null)
                                .endDate(DEC_31)
                                .build(),
                        SpousalAttributionRequest.Period.builder()
                                .startDate(JAN_1)
                                .endDate(null)
                                .build()))
                .earnings(Arrays.asList(
                        null,
                        SpousalAttributionRequest.Earned.builder()
                                .date(null)
                                .amounts(null)
                                .deemedAnothersIncome(null)
                                .holding(SpousalAttributionRequest.Holding.builder()
                                        .parts(Map.of())
                                        .propertysParts(List.of())
                                        .build())
                                .build()))
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .payers(Arrays.asList(
                                null,
                                SpousalAttributionRequest.Payer.builder()
                                        .payer(null)
                                        .trustsIncomeFromTheHolding(null)
                                        .build()))
                        .lentOrTransferredProperty(Arrays.asList(
                                null,
                                SpousalAttributionRequest.Contributed.builder()
                                        .property(null)
                                        .incomeFromProperty(null)
                                        .eligibleDividendsNotDesignated(null)
                                        .nonEligibleDividendsNotDesignated(null)
                                        .incomesOrLosses(Arrays.asList(
                                                null,
                                                SpousalAttributionRequest.IncomeOrLoss.builder()
                                                        .name(null)
                                                        .amount(null)
                                                        .holding(SpousalAttributionRequest.Holding.builder()
                                                                .parts(Map.of())
                                                                .propertysParts(List.of())
                                                                .build())
                                                        .build()))
                                        .capitalGainsOrLosses(Arrays.asList(
                                                null,
                                                SpousalAttributionRequest.IncomeOrLoss.builder()
                                                        .name(null)
                                                        .amount(null)
                                                        .build()))
                                        .eligibleDividendsReceived(Arrays.asList(
                                                null,
                                                SpousalAttributionRequest.DividendReceived.builder()
                                                        .actualAmount(null)
                                                        .attributedBySubsection75Point2(null)
                                                        .holding(null)
                                                        .build()))
                                        .nonEligibleDividendsReceived(Arrays.asList(
                                                null,
                                                SpousalAttributionRequest.DividendReceived.builder()
                                                        .actualAmount(Money.of(100))
                                                        .attributedBySubsection75Point2(null)
                                                        .holding(null)
                                                        .build()))
                                        .loan(SpousalAttributionRequest.Loan.builder()
                                                .interestRate(Rate.ZERO)
                                                .prescribedRate(Rate.ZERO)
                                                .beneficiariesIncome(Arrays.asList(
                                                        null,
                                                        SpousalAttributionRequest.BeneficiaryIncome.builder()
                                                                .beneficiary(null)
                                                                .payouts(Arrays.asList(
                                                                        null,
                                                                        SpousalAttributionRequest.Payout.builder()
                                                                                .payout(null)
                                                                                .date(null)
                                                                                .amount(null)
                                                                                .build()))
                                                                .build()))
                                                .build())
                                        .build()))
                        .build())
                .build();

        assertThat(dates.isValid(incomplete, ctx)).isTrue();
        assertThat(named.isValid(incomplete, ctx)).isTrue();
        assertThat(holdings.isValid(incomplete, ctx)).isFalse();
        assertThat(keyed.isValid(incomplete, ctx)).isFalse();
        assertThatThrownBy(() -> SpousalAttributionTestUtils.NORMALIZER.normalize(incomplete))
                .isInstanceOf(InvalidRequestException.class);

        // JSON with explicit null lists hits null-list guards on validators and completed()
        var jsonNulls = Json.mapper().readValue("""
                        {
                          "year": 2026,
                          "attributionPeriods": null,
                          "livingApartPeriods": null,
                          "earnings": null,
                          "trust": {
                            "payers": null,
                            "lentOrTransferredProperty": null
                          }
                        }
                        """, SpousalAttributionRequest.class);
        assertThat(dates.isValid(jsonNulls, ctx)).isTrue();
        assertThat(named.isValid(jsonNulls, ctx)).isTrue();
        assertThat(holdings.isValid(jsonNulls, ctx)).isTrue();
        assertThat(keyed.isValid(jsonNulls, ctx)).isTrue();
        assertThat(SpousalAttributionTestUtils.NORMALIZER.normalize(jsonNulls).getEarnings())
                .isEmpty();

        // JSON with null inner lists inside Contributed and Loan
        var jsonInnerNulls = Json.mapper().readValue("""
                        {
                          "year": 2026,
                          "trust": {
                            "lentOrTransferredProperty": [
                              {
                                "property": "p",
                                "incomesOrLosses": null,
                                "capitalGainsOrLosses": null,
                                "eligibleDividendsReceived": null,
                                "nonEligibleDividendsReceived": null,
                                "loan": {
                                  "interestRate": 0,
                                  "prescribedRate": 0,
                                  "beneficiariesIncome": null
                                }
                              }
                            ]
                          }
                        }
                        """, SpousalAttributionRequest.class);
        assertThat(dates.isValid(jsonInnerNulls, ctx)).isTrue();
        assertThat(named.isValid(jsonInnerNulls, ctx)).isTrue();
        assertThat(holdings.isValid(jsonInnerNulls, ctx)).isTrue();
        assertThat(keyed.isValid(jsonInnerNulls, ctx)).isTrue();
        assertThat(payouts.isValid(
                        jsonInnerNulls
                                .findTrust()
                                .orElseThrow()
                                .getLentOrTransferredProperty()
                                .getFirst()
                                .findLoan()
                                .orElseThrow(),
                        ctx))
                .isTrue();
        assertThat(SpousalAttributionTestUtils.NORMALIZER
                        .normalize(jsonInnerNulls)
                        .findTrust()
                        .orElseThrow()
                        .getLentOrTransferredProperty())
                .hasSize(1);

        // Holding well-formedness guards and DividendReceived completed/guard methods
        assertThat(new SpousalAttributionRequest.Holding(null, null).isWellFormed())
                .isFalse();
        assertThat(new SpousalAttributionRequest.Holding(Map.of("a", BigDecimal.ONE), null).isWellFormed())
                .isFalse();
        var incompleteDiv = SpousalAttributionRequest.DividendReceived.builder()
                .actualAmount(Money.of(100))
                .attributedBySubsection75Point2(Money.ZERO)
                .designated(Money.ZERO)
                .holding(SpousalAttributionRequest.Holding.builder()
                        .parts(Map.of())
                        .propertysParts(List.of())
                        .build())
                .build();
        assertThat(incompleteDiv.isPropertysPartOfTheTrustsOwn()).isTrue();
        assertThat(incompleteDiv.isDesignatedOfTheDividend()).isTrue();
    }

    @Test
    void requestHelpersAndGuardsCoverAllBranches() {
        var mapWithNullWeight = new java.util.LinkedHashMap<String, BigDecimal>();
        mapWithNullWeight.put("a", null);
        var mapNegWeight = Map.of("a", BigDecimal.valueOf(-1));
        var mapZeroWeight = Map.of("a", BigDecimal.ZERO);
        var mapOne = Map.of("a", BigDecimal.ONE);
        var mapTwo = Map.of("a", BigDecimal.ONE, "b", BigDecimal.ONE);
        var mapDiffKey = Map.of("x", BigDecimal.ONE);

        var hNull = new SpousalAttributionRequest.Holding(null, List.of("a"));
        var hOne = new SpousalAttributionRequest.Holding(mapOne, List.of("a"));
        var hTwo = new SpousalAttributionRequest.Holding(mapTwo, List.of("a"));
        var hDiffKey = new SpousalAttributionRequest.Holding(mapDiffKey, List.of("x"));
        var hNullWeight = new SpousalAttributionRequest.Holding(mapWithNullWeight, List.of("a"));
        var hNeg = new SpousalAttributionRequest.Holding(mapNegWeight, List.of("a"));
        var hZero = new SpousalAttributionRequest.Holding(mapZeroWeight, List.of("a"));

        assertThat(hNull.hasThePartsOf(hOne)).isFalse();
        assertThat(hOne.hasThePartsOf(hNull)).isFalse();
        assertThat(hOne.hasThePartsOf(hTwo)).isFalse();
        assertThat(hOne.hasThePartsOf(hDiffKey)).isFalse();
        assertThat(hNullWeight.hasThePartsOf(hOne)).isFalse();
        assertThat(hOne.hasThePartsOf(hNullWeight)).isFalse();
        assertThat(hNullWeight.weighed()).isFalse();
        assertThat(hNeg.weighed()).isFalse();
        assertThat(hZero.weighed()).isFalse();
        assertThat(new SpousalAttributionRequest.Holding(mapOne, Arrays.asList((String) null))
                        .propertysPartsOfTheParts())
                .isFalse();
        assertThat(new SpousalAttributionRequest.Holding(mapOne, List.of("missing")).propertysPartsOfTheParts())
                .isFalse();
        assertThat(new SpousalAttributionRequest.Holding(mapOne, List.of("a", "a")).propertysPartsOfTheParts())
                .isFalse();

        // Contributed @AssertTrue and readsTables branches
        var divRec = SpousalAttributionRequest.DividendReceived.builder()
                .actualAmount(Money.of(100))
                .designated(Money.of(50))
                .holding(hOne)
                .build();
        assertThat(SpousalAttributionRequest.Contributed.builder()
                        .property("p")
                        .incomeFromProperty(PropertyIncome.builder()
                                .eligibleDividends(Money.of(50))
                                .build())
                        .eligibleDividendsNotDesignated(Money.of(100))
                        .build()
                        .isNotDesignatedPartOfTheDividends())
                .isFalse();
        assertThat(SpousalAttributionRequest.Contributed.builder()
                        .property("p")
                        .incomeFromProperty(PropertyIncome.builder()
                                .nonEligibleDividends(Money.of(50))
                                .build())
                        .nonEligibleDividendsNotDesignated(Money.of(100))
                        .build()
                        .isNotDesignatedPartOfTheDividends())
                .isFalse();
        assertThat(SpousalAttributionRequest.Contributed.builder()
                        .property("p")
                        .eligibleDividendsReceived(List.of(divRec))
                        .eligibleDividendsNotDesignated(Money.of(10))
                        .build()
                        .isEachKindGivenOnce())
                .isFalse();
        assertThat(SpousalAttributionRequest.Contributed.builder()
                        .property("p")
                        .nonEligibleDividendsReceived(List.of(divRec))
                        .incomeFromProperty(PropertyIncome.builder()
                                .nonEligibleDividends(Money.of(10))
                                .build())
                        .build()
                        .isEachKindGivenOnce())
                .isFalse();
        assertThat(SpousalAttributionRequest.Contributed.builder()
                        .property("p")
                        .nonEligibleDividendsReceived(List.of(divRec))
                        .nonEligibleDividendsNotDesignated(Money.of(10))
                        .build()
                        .isEachKindGivenOnce())
                .isFalse();
        assertThat(SpousalAttributionRequest.Contributed.builder()
                        .property("p")
                        .nonEligibleDividendsReceived(List.of(divRec))
                        .build()
                        .readsTables())
                .isTrue();
        assertThat(SpousalAttributionRequest.Contributed.builder()
                        .property("p")
                        .incomeFromProperty(PropertyIncome.builder()
                                .trustCapitalGains(Money.of(10))
                                .build())
                        .build()
                        .readsTables())
                .isTrue();
        assertThat(SpousalAttributionRequest.Contributed.builder()
                        .property("p")
                        .incomeFromProperty(PropertyIncome.builder()
                                .foreignNonBusinessTaxPaid(Money.of(10))
                                .build())
                        .build()
                        .readsTables())
                .isTrue();
        assertThat(SpousalAttributionRequest.Contributed.builder()
                        .property("p")
                        .incomeFromProperty(null)
                        .build()
                        .readsTables())
                .isFalse();
        assertThat(SpousalAttributionRequest.Contributed.builder()
                        .property("p")
                        .eligibleDividendsReceived(Arrays.asList(
                                null,
                                SpousalAttributionRequest.DividendReceived.builder()
                                        .actualAmount(null)
                                        .build(),
                                SpousalAttributionRequest.DividendReceived.builder()
                                        .actualAmount(Money.of(100))
                                        .designated(null)
                                        .build(),
                                SpousalAttributionRequest.DividendReceived.builder()
                                        .actualAmount(Money.of(100))
                                        .designated(Money.of(50))
                                        .attributedBySubsection75Point2(null)
                                        .build()))
                        .build()
                        .readsTables())
                .isFalse();

        // IncomeOrLoss @AssertTrue guards
        assertThat(SpousalAttributionRequest.IncomeOrLoss.builder()
                        .name("x")
                        .amount(Money.of(100))
                        .fromPropertyShare(Rate.of("0.5"))
                        .holding(hOne)
                        .build()
                        .isShareOrHolding())
                .isFalse();
        assertThat(SpousalAttributionRequest.IncomeOrLoss.builder()
                        .name("x")
                        .amount(Money.of(100))
                        .fromPropertyShare(Rate.of("0.5"))
                        .incomeFromTheDividend(Money.of(10))
                        .build()
                        .isShareOrHolding())
                .isFalse();
        assertThat(SpousalAttributionRequest.IncomeOrLoss.builder()
                        .name("x")
                        .amount(Money.of(100))
                        .actualAmountOfDividend(null)
                        .incomeFromTheDividend(Money.of(10))
                        .build()
                        .isIncomeOfTheDividend())
                .isTrue();
        assertThat(SpousalAttributionRequest.IncomeOrLoss.builder()
                        .name("x")
                        .amount(Money.of(100))
                        .actualAmountOfDividend(Money.of(10))
                        .incomeFromTheDividend(null)
                        .build()
                        .isIncomeOfTheDividend())
                .isTrue();

        // BeneficiaryIncome.within guards
        var ben = SpousalAttributionRequest.BeneficiaryIncome.builder()
                .beneficiary("b")
                .attributionPeriods(Arrays.asList(
                        null,
                        SpousalAttributionRequest.Period.builder()
                                .startDate(null)
                                .endDate(DEC_31)
                                .build(),
                        SpousalAttributionRequest.Period.builder()
                                .startDate(JAN_1)
                                .endDate(null)
                                .build(),
                        SpousalAttributionRequest.Period.builder()
                                .startDate(LocalDate.parse("2026-07-01"))
                                .endDate(LocalDate.parse("2026-08-01"))
                                .build()))
                .build();
        assertThat(ben.within(JUN_1)).isFalse();
        assertThat(ben.within(DEC_31)).isFalse();
        assertThat(ben.within(LocalDate.parse("2026-07-15"))).isTrue();

        // Holdings validator edge branches (null anothers, malformed holding on earning and holdingOfIncomesAndGains,
        // negative deemedAnothersIncome and null PropertyIncome lines)
        var ctx = Mockito.mock(ConstraintValidatorContext.class, Mockito.RETURNS_DEEP_STUBS);
        var holdings = new Holdings.Validator();
        var holdingsEdges = SpousalAttributionRequest.builder()
                .year(YEAR)
                .earnings(List.of(
                        SpousalAttributionRequest.Earned.builder()
                                .date(JUN_1)
                                .amounts(PropertyIncome.builder()
                                        .interestAndInvestmentIncome(Money.of(100))
                                        .build())
                                .deemedAnothersIncome(null)
                                .build(),
                        SpousalAttributionRequest.Earned.builder()
                                .date(JUN_1)
                                .amounts(PropertyIncome.builder()
                                        .interestAndInvestmentIncome(Money.of(100))
                                        .build())
                                .deemedAnothersIncome(PropertyIncome.builder()
                                        .interestAndInvestmentIncome(Money.of(-10))
                                        .build())
                                .holding(hZero)
                                .build(),
                        SpousalAttributionRequest.Earned.builder()
                                .date(JUN_1)
                                .amounts(PropertyIncome.builder()
                                        .interestAndInvestmentIncome(null)
                                        .build())
                                .deemedAnothersIncome(PropertyIncome.builder()
                                        .interestAndInvestmentIncome(null)
                                        .build())
                                .build()))
                .build();
        assertThat(holdings.isValid(holdingsEdges, ctx)).isFalse();
        var badTrustHolding = SpousalAttributionRequest.builder()
                .year(YEAR)
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .lentOrTransferredProperty(List.of(SpousalAttributionRequest.Contributed.builder()
                                .property("p1")
                                .mayRevert(true)
                                .holdingOfIncomesAndGains(hZero)
                                .build()))
                        .build())
                .build();
        assertThat(holdings.isValid(badTrustHolding, ctx)).isFalse();

        // DividendReceived null guards
        assertThat(SpousalAttributionRequest.DividendReceived.builder()
                        .actualAmount(null)
                        .designated(Money.ZERO)
                        .attributedBySubsection75Point2(Money.ZERO)
                        .build()
                        .isDesignatedOfTheDividend())
                .isTrue();
        assertThat(SpousalAttributionRequest.DividendReceived.builder()
                        .actualAmount(Money.of(100))
                        .designated(null)
                        .attributedBySubsection75Point2(Money.ZERO)
                        .build()
                        .isDesignatedOfTheDividend())
                .isTrue();
        assertThat(SpousalAttributionRequest.DividendReceived.builder()
                        .actualAmount(Money.of(100))
                        .designated(Money.ZERO)
                        .attributedBySubsection75Point2(null)
                        .build()
                        .isDesignatedOfTheDividend())
                .isTrue();
        assertThat(SpousalAttributionRequest.DividendReceived.builder()
                        .actualAmount(null)
                        .holding(hOne)
                        .build()
                        .isPropertysPartOfTheTrustsOwn())
                .isTrue();
        assertThat(SpousalAttributionRequest.DividendReceived.builder()
                        .actualAmount(Money.of(100))
                        .attributedBySubsection75Point2(null)
                        .holding(hOne)
                        .build()
                        .isPropertysPartOfTheTrustsOwn())
                .isTrue();
        assertThat(SpousalAttributionRequest.DividendReceived.builder()
                        .actualAmount(Money.of(100))
                        .holding(null)
                        .build()
                        .isPropertysPartOfTheTrustsOwn())
                .isTrue();

        // Additional Contributed & DatesInTheYear branches (null not-designated, null tax/gains on readsTables,
        // payout date outside year)
        assertThat(SpousalAttributionRequest.Contributed.builder()
                        .property("p")
                        .incomeFromProperty(PropertyIncome.builder()
                                .trustCapitalGains(null)
                                .foreignNonBusinessTaxPaid(null)
                                .build())
                        .eligibleDividendsNotDesignated(null)
                        .nonEligibleDividendsNotDesignated(null)
                        .build()
                        .isNotDesignatedPartOfTheDividends())
                .isTrue();
        assertThat(SpousalAttributionRequest.Contributed.builder()
                        .property("p")
                        .incomeFromProperty(PropertyIncome.builder()
                                .trustCapitalGains(null)
                                .foreignNonBusinessTaxPaid(null)
                                .build())
                        .eligibleDividendsNotDesignated(null)
                        .nonEligibleDividendsNotDesignated(null)
                        .build()
                        .readsTables())
                .isFalse();
        assertThat(SpousalAttributionRequest.Contributed.builder()
                        .property("p")
                        .incomeFromProperty(PropertyIncome.builder()
                                .eligibleDividends(null)
                                .nonEligibleDividends(null)
                                .build())
                        .eligibleDividendsReceived(List.of(divRec))
                        .eligibleDividendsNotDesignated(null)
                        .nonEligibleDividendsReceived(List.of(divRec))
                        .nonEligibleDividendsNotDesignated(null)
                        .build()
                        .isEachKindGivenOnce())
                .isTrue();
        var payoutOutsideYear = SpousalAttributionRequest.builder()
                .year(YEAR)
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .lentOrTransferredProperty(List.of(SpousalAttributionRequest.Contributed.builder()
                                .property("p")
                                .loan(SpousalAttributionRequest.Loan.builder()
                                        .interestRate(Rate.ZERO)
                                        .prescribedRate(Rate.of("0.03"))
                                        .beneficiariesIncome(
                                                List.of(SpousalAttributionRequest.BeneficiaryIncome.builder()
                                                        .beneficiary("b")
                                                        .payouts(List.of(SpousalAttributionRequest.Payout.builder()
                                                                .payout("pay")
                                                                .date(LocalDate.parse("2025-12-31"))
                                                                .amount(Money.of(100))
                                                                .build()))
                                                        .build()))
                                        .build())
                                .build()))
                        .build())
                .build();
        assertThat(new DatesInTheYear.Validator().isValid(payoutOutsideYear, ctx))
                .isFalse();
    }

    @Test
    void partsOfTheHoldingTablesUsedAndBoundaryMutations() {
        var holding = SpousalAttributionRequest.Holding.builder()
                .parts(Map.of("alex", BigDecimal.ONE, "sam", BigDecimal.ONE))
                .propertysParts(List.of("alex"))
                .build();

        // 1) Multiple earnings with same holding part names + trust properties with holding + holdingOfGainsAndLosses
        //    exercises partsOfTheHolding() and plus(), plus readsFederalTables() == true
        var withHoldings = SpousalAttributionRequest.builder()
                .year(YEAR)
                .attributionPeriods(List.of(SpousalAttributionRequest.Period.builder()
                        .startDate(JAN_1)
                        .endDate(DEC_31)
                        .build()))
                .earnings(List.of(
                        SpousalAttributionRequest.Earned.builder()
                                .date(JUN_1)
                                .amounts(PropertyIncome.builder()
                                        .interestAndInvestmentIncome(Money.of(1_000))
                                        .build())
                                .holding(holding)
                                .build(),
                        SpousalAttributionRequest.Earned.builder()
                                .date(DEC_31)
                                .amounts(PropertyIncome.builder()
                                        .interestAndInvestmentIncome(Money.of(2_000))
                                        .build())
                                .holding(holding)
                                .build()))
                .build();
        var directResp = SpousalAttributionTestUtils.CALCULATOR.calculate(
                SpousalAttributionTestUtils.NORMALIZER.normalize(withHoldings));
        assertThat(directResp.engine().tablesUsed()).isEqualTo(com.jagsits.financial.common.reference.TablesUsed.NONE);
        assertThat(directResp.partsOfTheHolding().get("alex").earned().getInterestAndInvestmentIncome())
                .isEqualTo(Money.of(1_500));
        assertThat(directResp.partsOfTheHolding().get("sam").earned().getInterestAndInvestmentIncome())
                .isEqualTo(Money.of(1_500));

        var trustWithHoldings = SpousalAttributionRequest.builder()
                .year(YEAR)
                .attributionPeriods(List.of(SpousalAttributionRequest.Period.builder()
                        .startDate(JAN_1)
                        .endDate(DEC_31)
                        .build()))
                .earnings(List.of(
                        SpousalAttributionRequest.Earned.builder()
                                .date(JUN_1)
                                .splitIncome(true)
                                .amounts(PropertyIncome.builder()
                                        .trustCapitalGains(Money.of(1_000))
                                        .build())
                                .build(),
                        SpousalAttributionRequest.Earned.builder()
                                .date(JUN_1)
                                .amounts(PropertyIncome.builder()
                                        .interestAndInvestmentIncome(Money.of(1_000))
                                        .trustCapitalGains(Money.of(400))
                                        .build())
                                .build()))
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .gainsFromProperty(Money.of(2_000))
                        .lossesFromProperty(Money.of(400))
                        .holdingOfGainsAndLosses(holding)
                        .lentOrTransferredProperty(List.of(
                                SpousalAttributionRequest.Contributed.builder()
                                        .property("p1")
                                        .incomeFromProperty(PropertyIncome.builder()
                                                .eligibleDividends(Money.of(200))
                                                .build())
                                        .eligibleDividendsNotDesignated(Money.of(200))
                                        .holding(holding)
                                        .build(),
                                SpousalAttributionRequest.Contributed.builder()
                                        .property("p2")
                                        .mayRevert(true)
                                        .incomeFromProperty(PropertyIncome.builder()
                                                .interestAndInvestmentIncome(Money.of(5_000))
                                                .build())
                                        .holding(holding)
                                        .build()))
                        .build())
                .build();
        var trustResp = SpousalAttributionTestUtils.CALCULATOR.calculate(
                SpousalAttributionTestUtils.NORMALIZER.normalize(trustWithHoldings));
        assertThat(trustResp.engine().tablesUsed())
                .isNotEqualTo(com.jagsits.financial.common.reference.TablesUsed.NONE);
        // p2 is s. 75(2) so its $5,000 is excluded from s. 74.3(1)(a)(ii);
        // p1's $100 eligible div (50% of $200) + $200 not designated grossed up by 38% ($76) = $176
        assertThat(trustResp.transferor().getInterestAndInvestmentIncome()).isEqualTo(Money.of(176));
        // Split-income trustCapitalGains ($1,000) is excluded; non-split $400 <= net $800 attributes in full
        assertThat(trustResp.transferor().getTrustCapitalGains()).isEqualTo(Money.of(400));
        assertThat(trustResp.partsOfTheHolding().get("alex").gainsFromProperty())
                .isEqualTo(Money.of(1_000));
        assertThat(trustResp.partsOfTheHolding().get("alex").lossesFromProperty())
                .isEqualTo(Money.of(200));
        assertThat(trustResp
                        .partsOfTheHolding()
                        .get("alex")
                        .incomeFromProperty()
                        .get("p1")
                        .getEligibleDividends())
                .isEqualTo(Money.of(100));
        assertThat(trustResp
                        .partsOfTheHolding()
                        .get("alex")
                        .incomeFromProperty()
                        .get("p2")
                        .getInterestAndInvestmentIncome())
                .isEqualTo(Money.of(2_500));

        // 2) Through-trust with included == 0 (carrying charges alone) exercises incomeFromProperty zero-included
        // branch
        var zeroIncludedTrust = SpousalAttributionRequest.builder()
                .year(YEAR)
                .attributionPeriods(List.of(SpousalAttributionRequest.Period.builder()
                        .startDate(JAN_1)
                        .endDate(DEC_31)
                        .build()))
                .earnings(List.of(SpousalAttributionRequest.Earned.builder()
                        .date(JUN_1)
                        .amounts(PropertyIncome.builder()
                                .carryingCharges(Money.of(100))
                                .build())
                        .build()))
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .lentOrTransferredProperty(List.of(SpousalAttributionRequest.Contributed.builder()
                                .property("p1")
                                .incomeFromProperty(PropertyIncome.builder()
                                        .interestAndInvestmentIncome(Money.of(500))
                                        .build())
                                .build()))
                        .build())
                .build();
        var zeroIncResp = SpousalAttributionTestUtils.CALCULATOR.calculate(
                SpousalAttributionTestUtils.NORMALIZER.normalize(zeroIncludedTrust));
        assertThat(zeroIncResp.transferor()).isEqualTo(PropertyIncome.NONE);

        // 3) PropertyIncome.times(Rate) and PropertyIncome.apart(PropertyIncome)
        var sample = PropertyIncome.builder()
                .interestAndInvestmentIncome(Money.of(1_000))
                .sharesGainOrLoss(Money.of(400))
                .build();
        assertThat(sample.times(Rate.of("0.5")).getInterestAndInvestmentIncome())
                .isEqualTo(Money.of(500));
        assertThat(sample.times(Rate.of("0.5")).getSharesGainOrLoss()).isEqualTo(Money.of(200));
        assertThat(sample.apart(PropertyIncome.NONE)).isEqualTo(Money.of(1_400));

        // 4) deductibleInterest exact boundary (paid == payable, paid < payable, paid == 0)
        assertThat(SpousalAttributionTestUtils.CALCULATOR.deductibleInterest(
                        Money.of(100), Money.of(100), Money.of(80)))
                .isEqualTo(Money.of(80));
        assertThat(SpousalAttributionTestUtils.CALCULATOR.deductibleInterest(Money.of(50), Money.of(100), Money.of(80)))
                .isEqualTo(Money.of(40));
        assertThat(SpousalAttributionTestUtils.CALCULATOR.deductibleInterest(Money.ZERO, Money.of(100), Money.of(80)))
                .isEqualTo(Money.ZERO);
    }

    @Test
    void holdingValidationRefusalsReportExactFieldsAndMessages() {
        var request = SpousalAttributionRequest.builder()
                .year(Year.of(2027))
                .attributionPeriods(List.of(SpousalAttributionRequest.Period.builder()
                        .startDate(LocalDate.parse("2027-01-01"))
                        .endDate(LocalDate.parse("2027-12-31"))
                        .build()))
                .earnings(List.of(
                        SpousalAttributionRequest.Earned.builder()
                                .date(LocalDate.parse("2027-12-31"))
                                .amounts(PropertyIncome.builder()
                                        .interestAndInvestmentIncome(Money.of(100))
                                        .build())
                                .holding(SpousalAttributionRequest.Holding.builder()
                                        .parts(Map.of("alex", new BigDecimal("0.6"), "sam", new BigDecimal("0.4")))
                                        .propertysParts(List.of("sam"))
                                        .build())
                                .build(),
                        SpousalAttributionRequest.Earned.builder()
                                .date(LocalDate.parse("2027-12-31"))
                                .amounts(PropertyIncome.builder()
                                        .interestAndInvestmentIncome(Money.of(100))
                                        .build())
                                .deemedAnothersIncome(PropertyIncome.builder()
                                        .interestAndInvestmentIncome(Money.of(150))
                                        .build())
                                .build()))
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .lentOrTransferredProperty(List.of(SpousalAttributionRequest.Contributed.builder()
                                .property("holdings")
                                .incomeFromProperty(PropertyIncome.builder()
                                        .interestAndInvestmentIncome(Money.of(2_000))
                                        .build())
                                .holding(SpousalAttributionRequest.Holding.builder()
                                        .parts(Map.of("alex", new BigDecimal("0.55"), "sam", new BigDecimal("0.45")))
                                        .propertysParts(List.of("pat"))
                                        .build())
                                .build()))
                        .gainsFromProperty(Money.of(1_000))
                        .holdingOfGainsAndLosses(SpousalAttributionRequest.Holding.builder()
                                .parts(Map.of("alex", BigDecimal.ZERO, "sam", BigDecimal.ZERO))
                                .propertysParts(List.of("sam"))
                                .build())
                        .build())
                .build();

        assertThatThrownBy(() -> SpousalAttributionTestUtils.NORMALIZER.normalize(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .containsExactlyInAnyOrder(
                                        new ValidationError(
                                                "trust.holdingOfGainsAndLosses.parts", "a holding's parts are all nil"),
                                        new ValidationError(
                                                "earnings[1].deemedAnothersIncome",
                                                "a line of deemedAnothersIncome is negative or more than the"
                                                        + " property's part of the earning's"),
                                        new ValidationError(
                                                "trust.lentOrTransferredProperty[0].holding.propertysParts",
                                                "propertysParts name none of parts, one not among them, or one twice"),
                                        new ValidationError(
                                                "earnings[0].holding",
                                                "through a trust an earning is the recipient's own income from it")));
    }
}
