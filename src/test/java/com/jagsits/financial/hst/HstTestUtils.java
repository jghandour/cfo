package com.jagsits.financial.hst;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;

import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TimeLimitsTestUtils;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Wires the HST calculator, its rules and its normalizer without Spring, as {@link HstBeanConfig} does, and builds what
 * the HST tests share (a part a second test class needs moves here).
 */
public final class HstTestUtils {

    private static final ReferenceData REFERENCE = ReferenceDataTestUtils.of();
    private static final HstBeanConfig CONFIG = new HstBeanConfig();

    static final LocalDate YEAR_START = LocalDate.parse("2026-01-01");

    static final ProvincialHst ONTARIO = new OntarioHstBeanConfig().ontarioHst(REFERENCE);
    static final HstRules RULES = CONFIG.hstRules(REFERENCE);
    static final HstCalculator CALCULATOR = calculator();
    static final HstNormalizer NORMALIZER = CONFIG.hstNormalizer(ValidatorTestUtils.of(
            Map.of(
                    OverThresholdOnlyOverLimit.Validator.class,
                    () -> new OverThresholdOnlyOverLimit.Validator(RULES),
                    QuickElectionDays.Validator.class,
                    () -> new QuickElectionDays.Validator(RULES),
                    ZeroEmissionVehicleYears.Validator.class,
                    () -> new ZeroEmissionVehicleYears.Validator(RULES)),
            CALCULATOR));

    private HstTestUtils() {}

    /** A calculator of its own: a test of what is built or kept at construction takes one, not the shared one. */
    public static HstCalculator calculator() {
        return CONFIG.hstCalculator(REFERENCE, List.of(ONTARIO), TimeLimitsTestUtils.of(), "test");
    }

    /** The request normalized (completed and validated), then compared, as the endpoint does. */
    static HstComparison compare(HstRequest request) {
        return CALCULATOR.compare(NORMALIZER.normalize(request));
    }

    static HstComparison compare(HstRequest.HstRequestBuilder request) {
        return compare(request.build());
    }

    static final HstRequest.Month NO_SALES = month("0").build();

    static HstRequest.Month.MonthBuilder month(String sales) {
        return HstRequest.Month.builder().sales(money(sales));
    }

    /** A year's twelve fiscal months: each quarter's amounts in its first month, {@code other} in the rest. */
    static List<HstRequest.Month> quarters(HstRequest.Month other, HstRequest.Month... firstMonths) {
        return IntStream.range(0, 12)
                .mapToObj(m -> m % 3 == 0 ? firstMonths[m / 3] : other)
                .toList();
    }

    static Money[] amounts(String... amounts) {
        return Stream.of(amounts).map(Money::of).toArray(Money[]::new);
    }

    /** By the regular method: the tax collected (line 103), the input tax credits (106) and the net tax (109). */
    static List<Money> regularLines(HstComparison comparison) {
        var regular = comparison.regular();
        return List.of(regular.collected(), regular.inputTaxCredits(), regular.netTax());
    }

    /** By the quick method: line 101, line 103 Step 1, the 1% credit (107), the net tax (109) and the HST kept. */
    static List<Money> quickLines(HstComparison comparison) {
        var quick = comparison.quick();
        return List.of(
                quick.salesAndOtherRevenue(),
                quick.remittedOnRevenue(),
                quick.adjustmentsDeducted(),
                quick.netTax(),
                quick.kept());
    }

    /** By the simplified method: the purchases with their tax, the input tax credits (106) and the net tax (109). */
    static List<Money> simplifiedLines(HstComparison comparison) {
        var simplified = comparison.simplified();
        return List.of(simplified.purchasesIncludingTax(), simplified.inputTaxCredits(), simplified.netTax());
    }

    /** An annual filer's instalments' amounts, in order. */
    static List<Money> instalments(HstComparison comparison) {
        return comparison.reporting().annual().instalments().stream()
                .map(HstComparison.Instalment::amount)
                .toList();
    }

    /** A reporting period's return by its period, its last fiscal month and its net tax (line 109). */
    record Return(HstComparison.Period period, int toMonth, Money netTax) {}

    static List<Return> returns(HstComparison comparison) {
        return comparison.reporting().periods().stream()
                .map(p -> new Return(p.period(), p.toMonth(), p.gst34().netTax()))
                .toList();
    }

    static Return returned(HstComparison.Period period, int toMonth, String netTax) {
        return new Return(period, toMonth, money(netTax));
    }

    /** A return's or a payment's due day and the day it may be paid (past a holiday, Interpretation Act s. 26). */
    static DueDay due(String dueDate, String paymentDate) {
        return DueDay.builder()
                .dueDate(day(dueDate))
                .paymentDate(day(paymentDate))
                .build();
    }
}
