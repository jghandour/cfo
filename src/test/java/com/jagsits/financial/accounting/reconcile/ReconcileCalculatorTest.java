package com.jagsits.financial.accounting.reconcile;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.AmountsTaken;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import com.jagsits.financial.corporate.tax.CorporateInvestmentIncome;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxTestUtils;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.Opening;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Year;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class ReconcileCalculatorTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final ZoneId TORONTO = ZoneId.of("America/Toronto");
    private static final Clock CLOCK =
            Clock.fixed(LocalDate.parse("2026-10-30").atStartOfDay(TORONTO).toInstant(), TORONTO);

    private static final ReconcileBeanConfig CONFIG = new ReconcileBeanConfig();
    private static final ReconcileCalculator CALCULATOR =
            CONFIG.reconcileCalculator(CorporateTaxTestUtils.calculator());
    private static final ReconcileNormalizer NORMALIZER = CONFIG.reconcileNormalizer(
            ValidatorTestUtils.of(CorporateTaxTestUtils.validators(), CALCULATOR, CorporateTaxTestUtils.calculator()),
            CLOCK);

    @Test
    void matchesAllSixteenLinesIncludingPreRefundRdtohCapitalLossesAndFlooredCda() {
        var taxRequest = CorporateTaxRequest.builder()
                .year(Year.of(2026))
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(HOLDCO)
                        .activeBusinessIncome(Money.of(100_000))
                        .investmentIncome(CorporateInvestmentIncome.builder()
                                .interest(Money.of(20_000))
                                .capitalGains(Money.of(-10_000))
                                .build())
                        .dividendsPaid(Dividends.NONE.toBuilder()
                                .nonEligible(Money.of(15_000))
                                .build())
                        .opening(Opening.builder()
                                .notional(Opening.builder().build().getNotional().toBuilder()
                                        .eligibleRdtoh(Money.of(5_000))
                                        .nonEligibleRdtoh(Money.of(10_000))
                                        .build())
                                .build())
                        .build()))
                .build();
        var expected = CorporateTaxTestUtils.calculator()
                .calculate(CorporateTaxTestUtils.normalizer().normalize(taxRequest))
                .corporations()
                .get(HOLDCO);

        // Sanity checks on the fixture itself so we know we are not asserting tautologies on zero lines.
        assertThat(expected.dividendRefund().total()).isGreaterThan(Money.ZERO);
        assertThat(expected.nonEligibleRdtohBeforeRefund())
                .isGreaterThan(expected.nonEligibleRdtoh().closing());
        assertThat(expected.schedule4().capital().closing()).isEqualTo(Money.of(10_000));
        assertThat(expected.schedule89().balance()).isEqualTo(Money.ZERO);

        var request = ReconcileRequest.builder()
                .taxReturn(taxRequest)
                .filed(Map.of(
                        HOLDCO,
                        FiledReturn.builder()
                                .netIncome(expected.netIncome())
                                .taxableIncome(expected.taxableIncome())
                                .smallBusinessDeduction(expected.federal().smallBusinessDeduction())
                                .federalPartITax(expected.federal().total())
                                .partIVTax(expected.partIV().total())
                                .provincialTax(expected.provincial().total())
                                .totalTax(expected.totalTax())
                                .dividendRefund(expected.dividendRefund().total())
                                .instalmentsPaid(expected.payments().instalmentsPaid())
                                .balance(expected.payments().balance())
                                .endingErdtoh(expected.eligibleRdtohBeforeRefund())
                                .endingNerdtoh(expected.nonEligibleRdtohBeforeRefund())
                                .endingGrip(expected.grip().closing())
                                .endingCda(Money.ZERO)
                                .endingNonCapitalLosses(
                                        expected.schedule4().nonCapital().closing())
                                .endingCapitalLosses(Money.of(10_000))
                                .build()))
                .build();

        var response = CALCULATOR.reconcile(NORMALIZER.normalize(request));
        var rec = response.reconciliations().get(HOLDCO);

        assertThat(rec.matched()).isTrue();
        assertThat(rec.linesChecked()).isEqualTo(16);
        assertThat(rec.discrepancyCount()).isZero();
        assertThat(rec.comparisons()).allSatisfy(c -> {
            assertThat(c.matched()).isTrue();
            assertThat(c.difference()).isEqualTo(Money.ZERO);
        });
        assertThat(rec.comparisons())
                .filteredOn(c -> c.field().equals("endingNerdtoh"))
                .singleElement()
                .satisfies(c -> {
                    assertThat(c.form()).isEqualTo(Form.T2);
                    assertThat(c.line()).isEqualTo("545");
                });
        assertThat(rec.comparisons())
                .filteredOn(c -> c.field().equals("endingCda"))
                .singleElement()
                .satisfies(c -> {
                    assertThat(c.form()).isEqualTo(Form.T2_SCHEDULE_89);
                    assertThat(c.line()).isEqualTo("430");
                });
        assertThat(rec.comparisons())
                .filteredOn(c -> c.field().equals("endingCapitalLosses"))
                .singleElement()
                .satisfies(c -> {
                    assertThat(c.form()).isEqualTo(Form.T2_SCHEDULE_4);
                    assertThat(c.line()).isEqualTo("280");
                    assertThat(c.calculated()).isEqualTo(Money.of(10_000));
                });
        assertThat(rec.nextOpening()).isEqualTo(expected.nextOpening());
    }

    @Test
    void flagsPositiveAndNegativeDiscrepanciesWithFiledMinusCalculated() {
        var taxRequest = baseRequest();
        var expected = CorporateTaxTestUtils.calculator()
                .calculate(CorporateTaxTestUtils.normalizer().normalize(taxRequest))
                .corporations()
                .get(HOLDCO);

        var request = ReconcileRequest.builder()
                .taxReturn(taxRequest)
                .filed(Map.of(
                        HOLDCO,
                        FiledReturn.builder()
                                .totalTax(expected.totalTax().plus(Money.of(250)))
                                .federalPartITax(expected.federal().total().minus(Money.of(100)))
                                .netIncome(expected.netIncome())
                                .build()))
                .build();

        var response = CALCULATOR.reconcile(NORMALIZER.normalize(request));
        var rec = response.reconciliations().get(HOLDCO);

        assertThat(rec.matched()).isFalse();
        assertThat(rec.linesChecked()).isEqualTo(3);
        assertThat(rec.discrepancyCount()).isEqualTo(2);
        assertThat(rec.comparisons())
                .filteredOn(c -> c.field().equals("totalTax"))
                .singleElement()
                .satisfies(c -> {
                    assertThat(c.matched()).isFalse();
                    assertThat(c.form()).isEqualTo(Form.T2);
                    assertThat(c.line()).isEqualTo("770");
                    assertThat(c.difference()).isEqualTo(Money.of(250));
                });
        assertThat(rec.comparisons())
                .filteredOn(c -> c.field().equals("federalPartITax"))
                .singleElement()
                .satisfies(c -> {
                    assertThat(c.matched()).isFalse();
                    assertThat(c.difference()).isEqualTo(Money.of(-100));
                });
    }

    @Test
    void handlesOmittedEmptyAndMultiCorporationPartialFiledReturns() {
        var taxRequest = CorporateTaxRequest.builder()
                .year(Year.of(2026))
                .corporations(List.of(
                        CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .activeBusinessIncome(Money.of(80_000))
                                .build(),
                        CorporateTaxYear.builder()
                                .id(OPCO)
                                .activeBusinessIncome(Money.of(50_000))
                                .build()))
                .build();

        var response = CALCULATOR.reconcile(NORMALIZER.normalize(ReconcileRequest.builder()
                .taxReturn(taxRequest)
                .filed(Map.of(HOLDCO, FiledReturn.builder().build()))
                .build()));

        assertThat(response.reconciliations().get(HOLDCO)).satisfies(rec -> {
            assertThat(rec.matched()).isTrue();
            assertThat(rec.linesChecked()).isZero();
            assertThat(rec.comparisons()).isEmpty();
        });
        assertThat(response.reconciliations().get(OPCO)).satisfies(rec -> {
            assertThat(rec.matched()).isTrue();
            assertThat(rec.linesChecked()).isZero();
            assertThat(rec.comparisons()).isEmpty();
        });
    }

    @Test
    void propagatesPerCorporationWarnings() {
        var taxRequest = CorporateTaxRequest.builder()
                .year(Year.of(2026))
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(HOLDCO)
                        .activeBusinessIncome(Money.of(50_000))
                        .dividendsPaid(Dividends.NONE.toBuilder()
                                .eligible(Money.of(10_000))
                                .build())
                        .build()))
                .build();

        var response = CALCULATOR.reconcile(NORMALIZER.normalize(
                ReconcileRequest.builder().taxReturn(taxRequest).build()));

        assertThat(response.warnings()).extracting(Warning::code).contains("EXCESSIVE_ELIGIBLE_DIVIDEND");
    }

    @Test
    void reportsTaxReturnAndFiledValidationErrorsTogetherWithExactPaths() {
        var request = ReconcileRequest.builder()
                .taxReturn(CorporateTaxRequest.builder()
                        .year(Year.of(2026))
                        .corporations(List.of(CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .donations(Money.of(-100))
                                .build()))
                        .build())
                .filed(Map.of(
                        CorporationId.of("other"),
                        FiledReturn.builder().totalTax(Money.of(-50)).build()))
                .build();

        assertThatThrownBy(() -> NORMALIZER.normalize(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactlyInAnyOrder(
                                        "taxReturn.corporations[0].donations",
                                        "filed[other]",
                                        "filed[other].totalTax"));
    }

    @Test
    void roundsDollarFiledLinesOnDeserializationAndRecordsAmountTaken() {
        String json = """
                {
                  "taxReturn": {
                    "year": 2026,
                    "corporations": [
                      { "id": "holdco", "activeBusinessIncome": 100000 }
                    ]
                  },
                  "filed": {
                    "holdco": {
                      "totalTax": 12200.49,
                      "instalmentsPaid": 5000.25
                    }
                  }
                }
                """;
        var warnings = new ArrayList<Warning>();
        ReconcileRequest request = AmountsTaken.recording(Json.mapper().readerFor(ReconcileRequest.class), warnings)
                .readValue(json);
        var filed = request.getFiled().get(HOLDCO);

        assertThat(filed.findTotalTax()).contains(Money.of(12_200));
        assertThat(filed.findInstalmentsPaid()).contains(Money.of("5000.25"));
        assertThat(warnings).extracting(Warning::code).containsExactly(AmountsTaken.CODE);
    }

    @Test
    void fillsDefaultYearAndHandlesEdgeValidationCases() {
        var withoutYear = ReconcileRequest.builder()
                .taxReturn(CorporateTaxRequest.builder()
                        .corporations(List.of(CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .activeBusinessIncome(Money.of(50_000))
                                .build()))
                        .build())
                .build();
        var normalized = NORMALIZER.normalize(withoutYear);
        assertThat(normalized.getTaxReturn().findYear()).contains(Year.of(2026));
        assertThat(CALCULATOR.tablesUsed(Year.of(2026)))
                .isEqualTo(CorporateTaxTestUtils.calculator().tablesUsed(Year.of(2026)));

        assertThatThrownBy(() -> NORMALIZER.normalize(ReconcileRequest.builder().build()))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .contains("taxReturn"));

        assertThatThrownBy(() -> NORMALIZER.normalize(ReconcileRequest.builder()
                        .taxReturn(CorporateTaxRequest.builder()
                                .year(Year.of(2026))
                                .corporations(List.of())
                                .build())
                        .filed(Map.of(HOLDCO, FiledReturn.builder().build()))
                        .build()))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("taxReturn.corporations"));

        assertThat(new KnownFiledCorporations.Validator().isValid(null, null)).isTrue();
        assertThat(new KnownFiledCorporations.Validator()
                        .isValid(
                                ReconcileRequest.builder()
                                        .filed(null)
                                        .taxReturn(baseRequest())
                                        .build(),
                                null))
                .isTrue();
        assertThat(new KnownFiledCorporations.Validator()
                        .isValid(
                                ReconcileRequest.builder()
                                        .taxReturn(CorporateTaxRequest.builder()
                                                .year(Year.of(2026))
                                                .corporations(null)
                                                .build())
                                        .filed(Map.of(
                                                HOLDCO, FiledReturn.builder().build()))
                                        .build(),
                                null))
                .isTrue();
        var withNullCorp = new java.util.ArrayList<CorporateTaxYear>();
        withNullCorp.add(null);
        withNullCorp.add(CorporateTaxYear.builder().build());
        assertThatThrownBy(() -> NORMALIZER.normalize(ReconcileRequest.builder()
                        .taxReturn(CorporateTaxRequest.builder()
                                .year(Year.of(2026))
                                .corporations(withNullCorp)
                                .build())
                        .filed(Map.of(HOLDCO, FiledReturn.builder().build()))
                        .build()))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void reconcilesActualInstalmentsPaidAgainstT2Line840AndBalance() {
        var taxRequest = CorporateTaxRequest.builder()
                .year(Year.of(2026))
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(HOLDCO)
                        .activeBusinessIncome(Money.of(100_000))
                        .actualInstalments(com.jagsits.financial.corporate.tax.ActualInstalments.builder()
                                .payments(List.of(com.jagsits.financial.corporate.tax.InstalmentPayment.builder()
                                        .date(LocalDate.parse("2026-06-30"))
                                        .amount(Money.of(5_000))
                                        .build()))
                                .build())
                        .build()))
                .build();
        var calc = CorporateTaxTestUtils.calculator()
                .calculate(CorporateTaxTestUtils.normalizer().normalize(taxRequest))
                .corporations()
                .get(HOLDCO);
        assertThat(calc.payments().instalmentsPaid()).isEqualTo(Money.of(5_000));

        var response = CALCULATOR.reconcile(NORMALIZER.normalize(ReconcileRequest.builder()
                .taxReturn(taxRequest)
                .filed(Map.of(
                        HOLDCO,
                        FiledReturn.builder()
                                .instalmentsPaid(Money.of(5_000))
                                .balance(calc.payments().balance())
                                .build()))
                .build()));
        var rec = response.reconciliations().get(HOLDCO);
        assertThat(rec.matched()).isTrue();
        assertThat(rec.linesChecked()).isEqualTo(2);
    }

    private static CorporateTaxRequest baseRequest() {
        return CorporateTaxRequest.builder()
                .year(Year.of(2026))
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(HOLDCO)
                        .activeBusinessIncome(Money.of(100_000))
                        .investmentIncome(CorporateInvestmentIncome.builder()
                                .interest(Money.of(20_000))
                                .build())
                        .build()))
                .build();
    }
}
