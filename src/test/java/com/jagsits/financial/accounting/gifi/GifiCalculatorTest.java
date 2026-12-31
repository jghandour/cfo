package com.jagsits.financial.accounting.gifi;

import com.jagsits.financial.accounting.gifi.GifiRequest.GifiLine;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.AmountsTaken;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class GifiCalculatorTest implements WithAssertions {

    private static final GifiBeanConfig CONFIG = new GifiBeanConfig();
    private static final GifiCalculator CALCULATOR = CONFIG.gifiCalculator("test");
    private static final GifiNormalizer NORMALIZER = CONFIG.gifiNormalizer(ValidatorTestUtils.of(CALCULATOR));

    @Test
    void balancesSchedule100IntoDefaultRetainedEarningsAggregatesDuplicatesAndAppliesIncomeTaxes() {
        // Duplicate asset code 1001 sums to 50000.60 -> 50001; 1180 is 50000.60 -> 50001; rawAssets = 100002
        // Liabilities 2620 = 20000.40 -> 20000; Equity 3500 = 100.00 -> 100, 3600 = 80000.80 -> 80001; rawL+E = 100101
        // Wait: totalAssets = 100001.20; L+E = 20000.40 + 100.00 + 79900.80 = 100001.20 -> rounded: 20000 + 100 + 79901
        // = 100001
        // Rounding diff = +1 absorbed into second equity line 3600 -> 79902, total = 100002
        var request = GifiRequest.builder()
                .assets(List.of(
                        GifiLine.builder()
                                .code("1001")
                                .amount(Money.of("30000.30"))
                                .build(),
                        GifiLine.builder()
                                .code("1001")
                                .amount(Money.of("20000.30"))
                                .build(),
                        GifiLine.builder()
                                .code("1180")
                                .amount(Money.of("50000.60"))
                                .build()))
                .liabilities(List.of(GifiLine.builder()
                        .code("2620")
                        .amount(Money.of("20000.40"))
                        .build()))
                .equity(List.of(
                        GifiLine.builder()
                                .code("3500")
                                .amount(Money.of("100.00"))
                                .build(),
                        GifiLine.builder()
                                .code("3600")
                                .amount(Money.of("79900.80"))
                                .build()))
                .revenue(List.of(
                        GifiLine.builder()
                                .code("8090")
                                .amount(Money.of("7000.40"))
                                .build(),
                        GifiLine.builder()
                                .code("8090")
                                .amount(Money.of("3000.40"))
                                .build())) // 10000.80 -> 10001
                .expenses(List.of(GifiLine.builder()
                        .code("8860")
                        .amount(Money.of("2000.40"))
                        .build())) // -> 2000
                .incomeTaxes(List.of(GifiLine.builder()
                        .code("9990")
                        .amount(Money.of("1200.40"))
                        .build())) // -> 1200
                .schedule1LineA(Money.of(6_801))
                .build();

        var response = CALCULATOR.generate(NORMALIZER.normalize(request));

        assertThat(response.schedule100().form()).isEqualTo(Form.T2_SCHEDULE_100);
        assertThat(response.schedule100().totalAssets()).isEqualTo(Money.of(100_002));
        assertThat(response.schedule100().totalLiabilities()).isEqualTo(Money.of(20_000));
        assertThat(response.schedule100().totalEquity()).isEqualTo(Money.of(80_002));
        assertThat(response.schedule100().totalLiabilitiesAndEquity()).isEqualTo(Money.of(100_002));
        assertThat(response.schedule100().roundingLineApplied()).isEqualTo("3600");
        assertThat(response.schedule100().roundingAdjustment()).isEqualTo(Money.of(1));
        assertThat(response.schedule100().assets().getFirst().bookAmount()).isEqualTo(Money.of("50000.60"));
        assertThat(response.schedule100().assets().getFirst().gifiAmount()).isEqualTo(Money.of(50_001));
        assertThat(response.schedule100().equity().get(1).bookAmount()).isEqualTo(Money.of("79900.80"));
        assertThat(response.schedule100().equity().get(1).gifiAmount()).isEqualTo(Money.of(79_902));

        assertThat(response.schedule125().form()).isEqualTo(Form.T2_SCHEDULE_125);
        assertThat(response.schedule125().totalRevenue()).isEqualTo(Money.of(10_001));
        assertThat(response.schedule125().totalExpenses()).isEqualTo(Money.of(2_000));
        assertThat(response.schedule125().netIncomeBeforeTaxes()).isEqualTo(Money.of(8_001));
        assertThat(response.schedule125().totalIncomeTaxes()).isEqualTo(Money.of(1_200));
        assertThat(response.schedule125().netIncome()).isEqualTo(Money.of(6_801));

        assertThat(response.schedule1Reconciliation()).isNotNull();
        assertThat(response.schedule1Reconciliation().matched()).isTrue();
        assertThat(response.schedule1Reconciliation().difference()).isEqualTo(Money.ZERO);
        assertThat(CALCULATOR.tablesUsed(Year.of(2026))).isEqualTo(TablesUsed.NONE);
    }

    @Test
    void supportsRoundingOverrideInLiabilitiesOrAssetsWithPositiveAndNegativeDiffs() {
        // Positive diff (+1): assets round to 202, L+E round to 201
        var liabilityOverride = GifiRequest.builder()
                .assets(List.of(
                        GifiLine.builder()
                                .code("1001")
                                .amount(Money.of("100.60"))
                                .build(),
                        GifiLine.builder()
                                .code("1180")
                                .amount(Money.of("100.60"))
                                .build()))
                .liabilities(List.of(GifiLine.builder()
                        .code("2620")
                        .amount(Money.of("50.40"))
                        .build()))
                .equity(List.of(GifiLine.builder()
                        .code("3500")
                        .amount(Money.of("150.80"))
                        .build()))
                .roundingLine("2620")
                .schedule1LineA(Money.of(500))
                .build();

        var liabResponse = CALCULATOR.generate(NORMALIZER.normalize(liabilityOverride));
        assertThat(liabResponse.schedule100().totalAssets()).isEqualTo(Money.of(202));
        assertThat(liabResponse.schedule100().totalLiabilitiesAndEquity()).isEqualTo(Money.of(202));
        assertThat(liabResponse.schedule100().roundingLineApplied()).isEqualTo("2620");
        assertThat(liabResponse.schedule100().roundingAdjustment()).isEqualTo(Money.of(1));
        assertThat(liabResponse.schedule100().liabilities().getFirst().gifiAmount())
                .isEqualTo(Money.of(51));
        assertThat(liabResponse.schedule1Reconciliation()).isNotNull();
        assertThat(liabResponse.schedule1Reconciliation().matched()).isFalse();
        assertThat(liabResponse.schedule1Reconciliation().difference()).isEqualTo(Money.of(500));

        // Asset override with positive diff -> subtracts 1 from asset 1001 (101 -> 100)
        var assetOverride = liabilityOverride.withRoundingLine("1001").withSchedule1LineA(null);
        var assetResponse = CALCULATOR.generate(NORMALIZER.normalize(assetOverride));
        assertThat(assetResponse.schedule100().totalAssets()).isEqualTo(Money.of(201));
        assertThat(assetResponse.schedule100().totalLiabilitiesAndEquity()).isEqualTo(Money.of(201));
        assertThat(assetResponse.schedule100().roundingAdjustment()).isEqualTo(Money.of(-1));
        assertThat(assetResponse.schedule100().assets().getFirst().gifiAmount()).isEqualTo(Money.of(100));
        assertThat(assetResponse.schedule1Reconciliation()).isNull();

        // Negative diff (-1) with negative amounts (accumulated amortization, retained deficit, net loss)
        // Assets: 1000.40 - 500.50 = 499.90 -> rounded: 1000 - 501 = 499
        // Liabilities + Equity: 600.60 - 100.70 = 499.90 -> rounded: 601 - 101 = 500; diff = 499 - 500 = -1
        var negativeDiff = GifiRequest.builder()
                .assets(List.of(
                        GifiLine.builder()
                                .code("1001")
                                .amount(Money.of("1000.40"))
                                .build(),
                        GifiLine.builder()
                                .code("1741")
                                .amount(Money.of("-500.50"))
                                .build()))
                .liabilities(List.of(GifiLine.builder()
                        .code("2620")
                        .amount(Money.of("600.60"))
                        .build()))
                .equity(List.of(GifiLine.builder()
                        .code("3600")
                        .amount(Money.of("-100.70"))
                        .build()))
                .revenue(List.of(
                        GifiLine.builder().code("8090").amount(Money.of(1_000)).build()))
                .expenses(List.of(
                        GifiLine.builder().code("8860").amount(Money.of(2_500)).build()))
                .schedule1LineA(Money.of(-1_600))
                .build();

        var negResponse = CALCULATOR.generate(NORMALIZER.normalize(negativeDiff));
        assertThat(negResponse.schedule100().totalAssets()).isEqualTo(Money.of(499));
        assertThat(negResponse.schedule100().totalLiabilitiesAndEquity()).isEqualTo(Money.of(499));
        assertThat(negResponse.schedule100().roundingAdjustment()).isEqualTo(Money.of(-1));
        assertThat(negResponse.schedule100().equity().getFirst().gifiAmount()).isEqualTo(Money.of(-102));
        assertThat(negResponse.schedule125().netIncome()).isEqualTo(Money.of(-1_500));
        assertThat(negResponse.schedule1Reconciliation()).isNotNull();
        assertThat(negResponse.schedule1Reconciliation().difference()).isEqualTo(Money.of(-100));

        // Same negative diff (-1) with asset override -> adds +1 to asset 1001 (1000 -> 1001)
        var negAsset = CALCULATOR.generate(NORMALIZER.normalize(negativeDiff.withRoundingLine("1001")));
        assertThat(negAsset.schedule100().totalAssets()).isEqualTo(Money.of(500));
        assertThat(negAsset.schedule100().roundingAdjustment()).isEqualTo(Money.of(1));
    }

    @Test
    void leavesLinesUntouchedWhenAlreadyBalancedAndSupportsZeroEquity() {
        var request = GifiRequest.builder()
                .assets(List.of(
                        GifiLine.builder().code("1001").amount(Money.of(1_000)).build()))
                .liabilities(List.of(
                        GifiLine.builder().code("2620").amount(Money.of(1_000)).build()))
                .roundingLine("2620")
                .build();

        var response = CALCULATOR.generate(NORMALIZER.normalize(request));

        assertThat(response.schedule100().roundingLineApplied()).isNull();
        assertThat(response.schedule100().roundingAdjustment()).isEqualTo(Money.ZERO);
        assertThat(response.schedule100().totalAssets()).isEqualTo(Money.of(1_000));
        assertThat(response.schedule100().totalLiabilitiesAndEquity()).isEqualTo(Money.of(1_000));
    }

    @Test
    void roundsSchedule1LineAOnJsonDeserialization() {
        String json = """
                {
                  "assets": [{ "code": "1001", "amount": 1000.25 }],
                  "equity": [{ "code": "3600", "amount": 1000.25 }],
                  "schedule1LineA": 500.49
                }
                """;
        var warnings = new ArrayList<Warning>();
        GifiRequest request = AmountsTaken.recording(Json.mapper().readerFor(GifiRequest.class), warnings)
                .readValue(json);

        assertThat(request.getAssets().getFirst().getAmount()).isEqualTo(Money.of("1000.25"));
        assertThat(request.findSchedule1LineA()).contains(Money.of(500));
        assertThat(warnings).extracting(Warning::code).containsExactly(AmountsTaken.CODE);

        var response = CALCULATOR.generate(NORMALIZER.normalize(request)).withAmountsTaken(warnings);
        assertThat(response.warnings()).extracting(Warning::code).containsExactly(AmountsTaken.CODE);
    }

    @Test
    void rejectsUnbalancedBooksDuplicatesTotalLinesInvalidPatternsAndMissingRoundingLine() {
        var unbalanced = GifiRequest.builder()
                .assets(List.of(
                        GifiLine.builder().code("1001").amount(Money.of(500)).build()))
                .equity(List.of(
                        GifiLine.builder().code("3500").amount(Money.of(400)).build()))
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(unbalanced))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactlyInAnyOrder("assets", "roundingLine"));

        // Cross-section duplicate code + total codes in revenue, expenses, incomeTaxes
        var badCodes = GifiRequest.builder()
                .assets(List.of(
                        GifiLine.builder().code("1001").amount(Money.of(100)).build()))
                .liabilities(List.of(
                        GifiLine.builder().code("1001").amount(Money.of(50)).build()))
                .equity(List.of(
                        GifiLine.builder().code("3600").amount(Money.of(50)).build()))
                .revenue(List.of(
                        GifiLine.builder().code("8299").amount(Money.of(10)).build()))
                .expenses(List.of(
                        GifiLine.builder().code("9368").amount(Money.of(5)).build()))
                .incomeTaxes(List.of(
                        GifiLine.builder().code("9999").amount(Money.of(1)).build()))
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(badCodes))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactlyInAnyOrder(
                                        "liabilities[0].code",
                                        "revenue[0].code",
                                        "expenses[0].code",
                                        "incomeTaxes[0].code"));

        // Rejects CRA RC4088 subtotals and duplicate codes across Schedule 125 sections
        var subtotalsAndDup125 = GifiRequest.builder()
                .assets(List.of(
                        GifiLine.builder().code("1599").amount(Money.of(100)).build()))
                .equity(List.of(
                        GifiLine.builder().code("3600").amount(Money.of(100)).build()))
                .revenue(List.of(
                        GifiLine.builder().code("8000").amount(Money.of(500)).build()))
                .expenses(List.of(
                        GifiLine.builder().code("8000").amount(Money.of(100)).build(),
                        GifiLine.builder().code("9367").amount(Money.of(50)).build()))
                .incomeTaxes(List.of(
                        GifiLine.builder().code("8000").amount(Money.of(25)).build(),
                        GifiLine.builder().code("9975").amount(Money.of(10)).build()))
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(subtotalsAndDup125))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactlyInAnyOrder(
                                        "assets[0].code",
                                        "expenses[0].code",
                                        "expenses[1].code",
                                        "incomeTaxes[0].code",
                                        "incomeTaxes[1].code"));

        // Invalid 4-digit pattern
        var badPattern = GifiRequest.builder()
                .assets(List.of(
                        GifiLine.builder().code("10A").amount(Money.of(100)).build()))
                .equity(List.of(
                        GifiLine.builder().code("3600").amount(Money.of(100)).build()))
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(badPattern))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("assets[0].code"));

        // Separate null-field checks so every branch in ValidGifiBooks$Validator is hit
        assertThatThrownBy(() ->
                        NORMALIZER.normalize(GifiRequest.builder().assets(null).build()))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .contains("assets"));
        assertThatThrownBy(() -> NORMALIZER.normalize(GifiRequest.builder()
                        .assets(List.of(GifiLine.builder()
                                .code("1001")
                                .amount(Money.of(100))
                                .build()))
                        .liabilities(null)
                        .build()))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .contains("liabilities"));
        assertThatThrownBy(() -> NORMALIZER.normalize(GifiRequest.builder()
                        .assets(List.of(GifiLine.builder()
                                .code("1001")
                                .amount(Money.of(100))
                                .build()))
                        .equity(null)
                        .build()))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .contains("equity"));
        assertThatThrownBy(() -> NORMALIZER.normalize(GifiRequest.builder()
                        .assets(List.of(GifiLine.builder()
                                .code("1001")
                                .amount(Money.of(100))
                                .build()))
                        .equity(List.of(GifiLine.builder()
                                .code("3600")
                                .amount(Money.of(100))
                                .build()))
                        .roundingLine(null)
                        .revenue(null)
                        .expenses(null)
                        .incomeTaxes(null)
                        .build()))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactlyInAnyOrder("roundingLine", "revenue", "expenses", "incomeTaxes"));

        var incompleteAssets = new ArrayList<GifiLine>();
        incompleteAssets.add(null);
        assertThatThrownBy(() -> NORMALIZER.normalize(GifiRequest.builder()
                        .assets(incompleteAssets)
                        .equity(List.of(GifiLine.builder()
                                .code("3600")
                                .amount(Money.of(100))
                                .build()))
                        .build()))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> NORMALIZER.normalize(GifiRequest.builder()
                        .assets(List.of(GifiLine.builder()
                                .code("1001")
                                .amount(Money.of(100))
                                .build()))
                        .liabilities(List.of(GifiLine.builder()
                                .code(null)
                                .amount(Money.of(10))
                                .build()))
                        .equity(List.of(GifiLine.builder()
                                .code("3600")
                                .amount(Money.of(90))
                                .build()))
                        .build()))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> NORMALIZER.normalize(GifiRequest.builder()
                        .assets(List.of(GifiLine.builder()
                                .code("1001")
                                .amount(Money.of(100))
                                .build()))
                        .equity(List.of(
                                GifiLine.builder().code("3600").amount(null).build()))
                        .build()))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> NORMALIZER.normalize(GifiRequest.builder()
                        .assets(List.of(GifiLine.builder()
                                .code("1001")
                                .amount(Money.of(100))
                                .build()))
                        .equity(List.of(GifiLine.builder()
                                .code("3600")
                                .amount(Money.of(100))
                                .build()))
                        .revenue(List.of(GifiLine.builder()
                                .code(null)
                                .amount(Money.of(1))
                                .build()))
                        .expenses(List.of(GifiLine.builder()
                                .code(null)
                                .amount(Money.of(1))
                                .build()))
                        .incomeTaxes(List.of(GifiLine.builder()
                                .code(null)
                                .amount(Money.of(1))
                                .build()))
                        .build()))
                .isInstanceOf(InvalidRequestException.class);

        // Direct calculator guard when called without normalizer and roundingLine is missing
        assertThatThrownBy(() -> CALCULATOR.generate(GifiRequest.builder()
                        .assets(List.of(
                                GifiLine.builder()
                                        .code("1001")
                                        .amount(Money.of("100.60"))
                                        .build(),
                                GifiLine.builder()
                                        .code("1180")
                                        .amount(Money.of("100.60"))
                                        .build()))
                        .equity(List.of(GifiLine.builder()
                                .code("3500")
                                .amount(Money.of("201.20"))
                                .build()))
                        .roundingLine("9999")
                        .build()))
                .isInstanceOf(IllegalStateException.class);

        assertThat(new ValidGifiBooks.Validator().isValid(null, null)).isTrue();
    }
}
