package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.PrescribedRatesTestUtils;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.TimeLimitsTestUtils;
import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import jakarta.validation.ConstraintValidator;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Year;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Test factory for the corporate tax calculator, rules, and normalizer, and the passive income planner, without Spring,
 * as {@link CorporateTaxBeanConfig} and {@link OntarioCorporateTaxBeanConfig} wire them; and the requests the tests
 * share.
 */
public final class CorporateTaxTestUtils {

    private static final ReferenceData REFERENCE = ReferenceDataTestUtils.of();
    private static final CorporateTaxBeanConfig CONFIG = new CorporateTaxBeanConfig();
    private static final OntarioCorporateTaxBeanConfig ONTARIO = new OntarioCorporateTaxBeanConfig();
    private static final TimeLimits TIME_LIMITS = TimeLimitsTestUtils.of();
    private static final Undated<PrescribedRates> PRESCRIBED_RATES = PrescribedRatesTestUtils.of();
    private static final ZoneId TORONTO = ZoneId.of("America/Toronto");
    private static final Clock CLOCK =
            Clock.fixed(LocalDate.parse("2026-10-30").atStartOfDay(TORONTO).toInstant(), TORONTO);

    private static final ByYear<CorporateTaxTables> TABLES = CONFIG.corporateTaxTables(REFERENCE);
    private static final ByProvince<ProvincialCorporateTax> PROVINCIAL =
            CONFIG.provincialCorporateTaxes(List.of(ONTARIO.ontarioCorporateTax(REFERENCE, TABLES)));

    private static final CorporateTaxRules RULES = CONFIG.corporateTaxRules(TABLES, PROVINCIAL, TIME_LIMITS);
    private static final CorporateTaxCalculator CALCULATOR =
            CONFIG.corporateTaxCalculator(TABLES, PROVINCIAL, TIME_LIMITS, PRESCRIBED_RATES, REFERENCE, "test");
    private static final Map<Class<? extends ConstraintValidator<?, ?>>, Supplier<? extends ConstraintValidator<?, ?>>>
            VALIDATORS = Map.of(
                    AssignmentsWithinTheirConditions.Validator.class,
                    () -> new AssignmentsWithinTheirConditions.Validator(RULES));
    private static final CorporateTaxNormalizer NORMALIZER =
            CONFIG.corporateTaxNormalizer(ValidatorTestUtils.of(VALIDATORS, CALCULATOR), CLOCK);
    private static final PassiveIncomePlanner PLANNER = CONFIG.passiveIncomePlanner(TABLES, CALCULATOR, "test");
    private static final PassiveIncomeNormalizer PASSIVE_INCOME_NORMALIZER =
            CONFIG.passiveIncomeNormalizer(ValidatorTestUtils.of(PLANNER), CLOCK);

    private CorporateTaxTestUtils() {}

    public static CorporateTaxCalculator calculator() {
        return CALCULATOR;
    }

    /** The request normalized and calculated, as the endpoint does. */
    public static CorporateTaxResponse calculate(CorporateTaxRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }

    /** A 2026 request of the corporations given as JSON, one object each, comma-separated. */
    public static CorporateTaxRequest request(String corporations) {
        return Json.mapper()
                .readValue("{\"year\": 2026, \"corporations\": [" + corporations + "]}", CorporateTaxRequest.class);
    }

    /** A 2026 request of the corporations given. */
    public static CorporateTaxRequest request(CorporateTaxYear... corporations) {
        return CorporateTaxRequest.builder()
                .year(Year.of(2026))
                .corporations(List.of(corporations))
                .build();
    }

    /** The passive income request normalized and planned, as the endpoint does. */
    public static PassiveIncomePlanner.PassiveIncomePlan plan(PassiveIncomePlanner.PassiveIncomeRequest request) {
        return PLANNER.plan(PASSIVE_INCOME_NORMALIZER.normalize(request));
    }

    public static CorporateTaxRules rules() {
        return RULES;
    }

    public static CorporateTaxNormalizer normalizer() {
        return NORMALIZER;
    }

    public static Map<Class<? extends ConstraintValidator<?, ?>>, Supplier<? extends ConstraintValidator<?, ?>>>
            validators() {
        return VALIDATORS;
    }

    public static ByYear<CorporateTaxTables> tables() {
        return TABLES;
    }

    public static ByProvince<ProvincialCorporateTax> provinces() {
        return PROVINCIAL;
    }
}
