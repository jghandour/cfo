package com.jagsits.financial.personal.benefit.cpp;

import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import com.jagsits.financial.payroll.ContributionTablesTestUtils;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

/** Spring-free wiring of the CPP calculator, rules, and normalizer for fast tests. */
public final class CppTestUtils {

    public static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);
    private static final ReferenceData REFERENCE = ReferenceDataTestUtils.of();
    private static final CppBeanConfig CONFIG = new CppBeanConfig();

    public static final CppRules RULES;
    public static final CppCalculator CALCULATOR;
    public static final CppEstimateNormalizer NORMALIZER;

    static {
        var pension = CONFIG.cppPension(REFERENCE);
        var history = CONFIG.ympeHistory(REFERENCE);
        RULES = CONFIG.cppRules(pension);
        CALCULATOR = CONFIG.cppCalculator(
                history, pension, ContributionTablesTestUtils.of(), ContributionTablesTestUtils.deductions(), "test");
        var validator = ValidatorTestUtils.of(
                Map.ofEntries(
                        Map.entry(DivisionsTookPlace.Validator.class, () -> new DivisionsTookPlace.Validator(RULES)),
                        Map.entry(
                                ElectedBetween65And70.Validator.class,
                                () -> new ElectedBetween65And70.Validator(RULES)),
                        Map.entry(EstimatedStartAge.Validator.class, () -> new EstimatedStartAge.Validator(RULES)),
                        Map.entry(ValidAssignment.Validator.class, () -> new ValidAssignment.Validator(RULES)),
                        Map.entry(ValidFirstPayment.Validator.class, () -> new ValidFirstPayment.Validator(RULES)),
                        Map.entry(ValidSpouseElection.Validator.class, () -> new ValidSpouseElection.Validator(RULES)),
                        Map.entry(ValidSpousePension.Validator.class, () -> new ValidSpousePension.Validator(RULES)),
                        Map.entry(
                                ValidSurvivorDisabilityPensions.Validator.class,
                                () -> new ValidSurvivorDisabilityPensions.Validator(RULES)),
                        Map.entry(
                                ValidSurvivorPension.Validator.class, () -> new ValidSurvivorPension.Validator(RULES)),
                        Map.entry(
                                ValidSurvivorPostRetirementDisabilityBenefits.Validator.class,
                                () -> new ValidSurvivorPostRetirementDisabilityBenefits.Validator(RULES)),
                        Map.entry(WithinModelledYears.Validator.class, () -> new WithinModelledYears.Validator(RULES))),
                CALCULATOR);
        NORMALIZER = CONFIG.cppEstimateNormalizer(validator, CLOCK);
    }

    private CppTestUtils() {}

    public static CppCalculator.CppEstimateResponse calculate(CppEstimateRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }
}
