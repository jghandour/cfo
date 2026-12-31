package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.ReferenceTable;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Hand-worked and integration tests for corporate instalment interest and penalties (ITA ss. 161(2), (2.2), (4.1),
 * (7), 163.1, 248(11), Reg. 4301(a); Ontario TA 2007 ss. 117(1), 118, 119, 122).
 */
class CorporateInstalmentInterestTest implements WithAssertions {

    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final Rate ARREARS_ADDITION = Rate.of("0.04");
    private static final CorporateTaxCalculator CALCULATOR = CorporateTaxTestUtils.calculator();
    private static final CorporateTaxNormalizer NORMALIZER = CorporateTaxTestUtils.normalizer();

    @Test
    void omittedActualInstalmentsAssumesPerfectComplianceWithNoCharges() {
        var response = calculate(baseCorp().build());
        var payments = response.corporations().get(OPCO).payments();

        assertThat(payments.charges()).isNull();
        assertThat(payments.instalmentsPaid()).isGreaterThan(Money.ZERO);
        assertThat(response.engine().tables()).noneMatch(t -> t.type() == ReferenceTable.Type.PRESCRIBED_RATES);
    }

    @Test
    void emptyActualInstalmentsRoundTripsThroughJsonWithoutBecomingNull() {
        var request = CorporateTaxRequest.builder()
                .year(Year.of(2026))
                .corporations(List.of(baseCorp()
                        .actualInstalments(ActualInstalments.builder().build())
                        .build()))
                .build();
        String json = Json.mapper().writeValueAsString(request);
        var roundTripped = Json.mapper().readValue(json, CorporateTaxRequest.class);

        assertThat(roundTripped.getCorporations().getFirst().findActualInstalments())
                .isPresent();
        assertThat(roundTripped
                        .getCorporations()
                        .getFirst()
                        .findActualInstalments()
                        .get()
                        .getPayments())
                .isEmpty();
    }

    @Test
    void exactOnTimePaymentsIncludingHolidayRolloverIncurZeroInterestAndPenalty() {
        var baseline = calculate(baseCorp().build()).corporations().get(OPCO).payments();
        var paidOnTime = baseline.instalments().stream()
                .map(i -> InstalmentPayment.builder()
                        .date(i.paymentDate())
                        .amount(i.amount())
                        .build())
                .toList();

        var response = calculate(baseCorp()
                .actualInstalments(
                        ActualInstalments.builder().payments(paidOnTime).build())
                .build());
        var payments = response.corporations().get(OPCO).payments();

        assertThat(payments.charges()).isNotNull();
        assertThat(payments.charges().federalInterest()).isEqualTo(Money.ZERO);
        assertThat(payments.charges().provincialInterest()).isEqualTo(Money.ZERO);
        assertThat(payments.charges().totalInterest()).isEqualTo(Money.ZERO);
        assertThat(payments.charges().totalPenalty()).isEqualTo(Money.ZERO);
        assertThat(payments.charges().total()).isEqualTo(Money.ZERO);
        assertThat(payments.instalmentsPaid()).isEqualTo(baseline.instalmentsPaid());
        assertThat(response.engine().tables()).anyMatch(t -> t.type() == ReferenceTable.Type.PRESCRIBED_RATES);
    }

    @Test
    void zeroPaymentsAssessFullNoInstalmentInterestAndPenaltiesWhenOverThreshold() {
        var corp = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .activeBusinessIncome(Money.of(1_000_000))
                .opening(Opening.builder()
                        .federalTax(Money.of(150_000))
                        .provincialTax(Money.of(115_000))
                        .secondInstalmentBase(Money.of(150_000))
                        .provincialSecondInstalmentBase(Money.of(115_000))
                        .taxableIncome(Money.of(1_000_000))
                        .build())
                .actualInstalments(ActualInstalments.builder().build())
                .build();

        var payments = calculate(corp).corporations().get(OPCO).payments();
        var charges = payments.charges();

        assertThat(payments.instalmentsPaid()).isEqualTo(Money.ZERO);
        assertThat(charges).isNotNull();
        assertThat(charges.federalInterest()).isEqualTo(charges.federalNoInstalmentInterest());
        assertThat(charges.provincialInterest()).isEqualTo(charges.provincialNoInstalmentInterest());
        assertThat(charges.federalInterest()).isGreaterThan(Money.of(1_000));
        assertThat(charges.provincialInterest()).isGreaterThan(Money.of(1_000));
        assertThat(charges.federalPenalty()).isGreaterThan(Money.ZERO);
        assertThat(charges.provincialPenalty()).isGreaterThan(Money.ZERO);
        assertThat(charges.totalInterest()).isEqualTo(charges.federalInterest().plus(charges.provincialInterest()));
        assertThat(charges.totalPenalty()).isEqualTo(charges.federalPenalty().plus(charges.provincialPenalty()));
        assertThat(charges.total()).isEqualTo(charges.totalInterest().plus(charges.totalPenalty()));
    }

    @Test
    void penaltyFormulaMatchesT7bCorpExampleAndBelowThresholdIsZero() {
        var rules = CorporateTaxTables.Penalty.builder()
                .rate(Rate.of("0.50"))
                .threshold(Money.of(1_000))
                .noInstalmentInterestShare(Rate.of("0.25"))
                .build();

        // T7B-CORP example: $16,101.00 interest, $28,531.05 no-instalment interest -> 25% = $7,132.76;
        // 50% * ($16,101.00 - $7,132.76) = $4,484.12.
        assertThat(CorporateInstalmentInterest.penalty(Money.of("16101.00"), Money.of("28531.05"), rules))
                .isEqualTo(Money.of("4484.12"));

        // Interest above $1,000 where $1,000 exceeds 25% of no-instalment interest ($3,000 * 25% = $750 < $1,000):
        // 50% * ($1,500 - $1,000) = $250.00.
        assertThat(CorporateInstalmentInterest.penalty(Money.of("1500.00"), Money.of("3000.00"), rules))
                .isEqualTo(Money.of("250.00"));

        // Interest at or below $1,000 -> no penalty.
        assertThat(CorporateInstalmentInterest.penalty(Money.of("1000.00"), Money.of("1000.00"), rules))
                .isEqualTo(Money.ZERO);
    }

    @Test
    void dailyCompoundingSplitsQuarterRateChangesAndLeapYearDays() {
        var customRates = PrescribedRates.builder()
                .rates(List.of(
                        PrescribedRates.DatedRate.builder()
                                .from(LocalDate.parse("2028-01-01"))
                                .rate(Rate.of("0.04"))
                                .build(),
                        PrescribedRates.DatedRate.builder()
                                .from(LocalDate.parse("2029-01-01"))
                                .rate(Rate.of("0.03"))
                                .build()))
                .build();

        // From Dec 21, 2028 (exclusive) to Jan 10, 2029 (inclusive):
        // 10 days in 2028 (Dec 22..31) at 8% / 366, plus 10 days in 2029 (Jan 1..10) at 7% / 365.
        WorkingMoney interest = CorporateInstalmentInterest.compoundInterest(
                customRates,
                ARREARS_ADDITION,
                Money.of(10_000).toWorking(),
                LocalDate.parse("2028-12-21"),
                LocalDate.parse("2029-01-10"));

        BigDecimal f2028 = BigDecimal.ONE
                .add(new BigDecimal("0.08").divide(BigDecimal.valueOf(366), MathContext.DECIMAL128))
                .pow(10, MathContext.DECIMAL128);
        BigDecimal f2029 = BigDecimal.ONE
                .add(new BigDecimal("0.07").divide(BigDecimal.valueOf(365), MathContext.DECIMAL128))
                .pow(10, MathContext.DECIMAL128);
        BigDecimal expected = new BigDecimal("10000")
                .multiply(
                        f2028.multiply(f2029, MathContext.DECIMAL128).subtract(BigDecimal.ONE, MathContext.DECIMAL128))
                .setScale(2, RoundingMode.HALF_UP);

        assertThat(interest.toMoney(Precision.CENTS, RoundingMode.HALF_UP)).isEqualTo(Money.of(expected));
    }

    @Test
    void offsetMethodCreditsEarlyOverpaymentAndFloorsNetInterestAtZero() {
        var earlyOverpay = List.of(InstalmentPayment.builder()
                .date(LocalDate.parse("2026-01-15"))
                .amount(Money.of(200_000))
                .build());
        var payments = calculate(baseCorp()
                        .actualInstalments(ActualInstalments.builder()
                                .payments(earlyOverpay)
                                .build())
                        .build())
                .corporations()
                .get(OPCO)
                .payments();

        assertThat(payments.charges()).isNotNull();
        assertThat(payments.charges().federalInterest()).isEqualTo(Money.ZERO);
        assertThat(payments.charges().provincialInterest()).isEqualTo(Money.ZERO);
        assertThat(payments.charges().total()).isEqualTo(Money.ZERO);
        assertThat(payments.charges().federalNoInstalmentInterest()).isGreaterThan(Money.ZERO);
    }

    @Test
    void preYearStartPaymentEarnsSameContraInterestAsFirstDayOfYear() {
        var beforeStart = calculate(baseCorp()
                        .actualInstalments(ActualInstalments.builder()
                                .payments(List.of(InstalmentPayment.builder()
                                        .date(LocalDate.parse("2025-12-15"))
                                        .amount(Money.of(5_000))
                                        .build()))
                                .build())
                        .build())
                .corporations()
                .get(OPCO)
                .payments()
                .charges();
        var onStart = calculate(baseCorp()
                        .actualInstalments(ActualInstalments.builder()
                                .payments(List.of(InstalmentPayment.builder()
                                        .date(LocalDate.parse("2026-01-01"))
                                        .amount(Money.of(5_000))
                                        .build()))
                                .build())
                        .build())
                .corporations()
                .get(OPCO)
                .payments()
                .charges();

        assertThat(beforeStart).isNotNull();
        assertThat(onStart).isNotNull();
        assertThat(beforeStart.federalInterest()).isEqualTo(onStart.federalInterest());
        assertThat(beforeStart.provincialInterest()).isEqualTo(onStart.provincialInterest());
    }

    @Test
    void paymentAfterBalanceDueDayEarnsNoContraInterest() {
        var nonePaid = calculate(baseCorp()
                        .actualInstalments(ActualInstalments.builder().build())
                        .build())
                .corporations()
                .get(OPCO)
                .payments();
        LocalDate afterBalanceDue = nonePaid.balanceDue().dueDate().plusDays(1);
        var latePayment = List.of(InstalmentPayment.builder()
                .date(afterBalanceDue)
                .amount(Money.of(50_000))
                .build());
        var withLate = calculate(baseCorp()
                        .actualInstalments(ActualInstalments.builder()
                                .payments(latePayment)
                                .build())
                        .build())
                .corporations()
                .get(OPCO)
                .payments();

        assertThat(withLate.charges().federalInterest())
                .isEqualTo(nonePaid.charges().federalInterest());
        assertThat(withLate.charges().provincialInterest())
                .isEqualTo(nonePaid.charges().provincialInterest());
    }

    @Test
    void selectsLeastTotalMethodUnderSection161Sub4Point1AndAppliesOntarioLock() {
        // Actual 2026 tax is much lower than first base -> s. 161(4.1) deems Option 1 even when Option 2 is elected.
        var corp = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .activeBusinessIncome(Money.of(150_000))
                .opening(Opening.builder()
                        .federalTax(Money.of(40_000))
                        .provincialTax(Money.of(30_000))
                        .taxableIncome(Money.of(400_000))
                        .smallBusinessDeductionClaimed(true)
                        .build())
                .instalmentOption(InstalmentOption.FIRST_INSTALMENT_BASE)
                .actualInstalments(ActualInstalments.builder().build())
                .build();

        var charges = calculate(corp).corporations().get(OPCO).payments().charges();
        assertThat(charges).isNotNull();
        assertThat(charges.federalInterestOption()).isEqualTo(InstalmentOption.ESTIMATED_TAX);
        assertThat(charges.provincialInterestOption()).isEqualTo(InstalmentOption.ESTIMATED_TAX);
    }

    @Test
    void omittedSecondInstalmentBaseExcludesOption3WhilePresentSecondBaseAllowsIt() {
        // Without secondInstalmentBase, Option 3 is NOT allowed (must pick Option 1 or 2).
        var withoutSecond = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .activeBusinessIncome(Money.of(300_000))
                .opening(Opening.builder()
                        .federalTax(Money.of(27_000))
                        .provincialTax(Money.of(9_600))
                        .taxableIncome(Money.of(300_000))
                        .smallBusinessDeductionClaimed(true)
                        .build())
                .actualInstalments(ActualInstalments.builder().build())
                .build();
        var chargesWithout =
                calculate(withoutSecond).corporations().get(OPCO).payments().charges();
        assertThat(chargesWithout.federalInterestOption())
                .isNotEqualTo(InstalmentOption.SECOND_AND_FIRST_INSTALMENT_BASES);

        // With secondInstalmentBase = 0 (lower early payments, same total as Option 2), Option 3 wins tie-break on
        // lower no-instalment debit interest.
        var withSecond = withoutSecond.toBuilder()
                .opening(withoutSecond.getOpening().toBuilder()
                        .secondInstalmentBase(Money.ZERO)
                        .provincialSecondInstalmentBase(Money.ZERO)
                        .build())
                .build();
        var chargesWith =
                calculate(withSecond).corporations().get(OPCO).payments().charges();
        assertThat(chargesWith.federalInterestOption()).isEqualTo(InstalmentOption.SECOND_AND_FIRST_INSTALMENT_BASES);
        assertThat(chargesWith.federalNoInstalmentInterest()).isLessThan(chargesWithout.federalNoInstalmentInterest());
    }

    @Test
    void lossCarryBackIsIgnoredForInstalmentInterestUnderSection161Sub7() {
        // Without carry-back, tax is $27k federal / $9.6k provincial; carrying back a $300k non-capital loss zeroes
        // current-year tax, but s. 161(7)(a) deems tax before specified future tax consequences for instalment
        // interest.
        var noCarryBack = calculate(baseCorp()
                        .actualInstalments(ActualInstalments.builder().build())
                        .build())
                .corporations()
                .get(OPCO)
                .payments()
                .charges();
        var withCarryBack = calculate(baseCorp()
                        .nonCapitalLossesCarriedBack(Money.of(300_000))
                        .actualInstalments(ActualInstalments.builder().build())
                        .build())
                .corporations()
                .get(OPCO)
                .payments()
                .charges();

        assertThat(withCarryBack).isNotNull();
        assertThat(withCarryBack.federalInterest()).isEqualTo(noCarryBack.federalInterest());
        assertThat(withCarryBack.provincialInterest()).isEqualTo(noCarryBack.provincialInterest());
    }

    @Test
    void frequencyNoneStillAssessesMonthlyInstalmentInterestWhenOverThreshold() {
        var monthly = calculate(baseCorp()
                        .instalments(InstalmentFrequency.MONTHLY)
                        .actualInstalments(ActualInstalments.builder().build())
                        .build())
                .corporations()
                .get(OPCO)
                .payments()
                .charges();
        var none = calculate(baseCorp()
                        .instalments(InstalmentFrequency.NONE)
                        .actualInstalments(ActualInstalments.builder().build())
                        .build())
                .corporations()
                .get(OPCO)
                .payments()
                .charges();

        assertThat(none).isNotNull();
        assertThat(none.federalInterest()).isEqualTo(monthly.federalInterest());
        assertThat(none.provincialInterest()).isEqualTo(monthly.provincialInterest());
    }

    @Test
    void noInstalmentsRequiredYieldsZeroChargesAndNullOptions() {
        var corp = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .activeBusinessIncome(Money.of(20_000))
                .opening(Opening.builder()
                        .federalTax(Money.of(1_800))
                        .provincialTax(Money.of(640))
                        .taxableIncome(Money.of(20_000))
                        .smallBusinessDeductionClaimed(true)
                        .build())
                .actualInstalments(ActualInstalments.builder().build())
                .build();

        var charges = calculate(corp).corporations().get(OPCO).payments().charges();
        assertThat(charges).isNotNull();
        assertThat(charges.total()).isEqualTo(Money.ZERO);
        assertThat(charges.federalInterestOption()).isNull();
        assertThat(charges.provincialInterestOption()).isNull();
    }

    @Test
    void instalmentChargesDeflateCleanly() {
        var payments = calculate(baseCorp()
                        .actualInstalments(ActualInstalments.builder().build())
                        .build())
                .corporations()
                .get(OPCO)
                .payments();
        var deflated = payments.deflate(Factor.of(2));

        assertThat(deflated.charges()).isNotNull();
        assertThat(deflated.charges().totalInterest())
                .isEqualTo(payments.charges().totalInterest().deflate(Factor.of(2)));
    }

    private static CorporateTaxYear.CorporateTaxYearBuilder baseCorp() {
        return CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .activeBusinessIncome(Money.of(300_000))
                .opening(Opening.builder()
                        .federalTax(Money.of(27_000))
                        .provincialTax(Money.of(9_600))
                        .secondInstalmentBase(Money.of(27_000))
                        .provincialSecondInstalmentBase(Money.of(9_600))
                        .taxableIncome(Money.of(300_000))
                        .smallBusinessDeductionClaimed(true)
                        .build());
    }

    private static CorporateTaxResponse calculate(CorporateTaxYear corp) {
        var request = CorporateTaxRequest.builder()
                .year(Year.of(2026))
                .corporations(List.of(corp))
                .build();
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }
}
