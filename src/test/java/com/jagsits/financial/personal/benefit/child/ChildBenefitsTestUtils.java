package com.jagsits.financial.personal.benefit.child;

import com.jagsits.financial.common.MonthPeriod;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

/**
 * Wires the child benefits calculator, its normalizer and its rules without Spring, as {@link ChildBenefitBeanConfig}
 * does, and builds the parts of a request the child benefits tests share (a part a second test class needs moves here).
 */
public final class ChildBenefitsTestUtils {

    public static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);
    private static final ReferenceData REFERENCE = ReferenceDataTestUtils.of();
    private static final ChildBenefitBeanConfig CONFIG = new ChildBenefitBeanConfig();
    private static final OntarioChildBenefitBeanConfig ONTARIO_CONFIG = new OntarioChildBenefitBeanConfig();

    public static final ChildBenefitCalculator CALCULATOR;
    public static final ChildBenefitRules RULES;
    public static final ChildBenefitNormalizer NORMALIZER;
    static final ProvincialChildBenefit ONTARIO;

    static {
        var federal = CONFIG.canadaChildBenefitTables(REFERENCE);
        ONTARIO = ONTARIO_CONFIG.ontarioChildBenefit(REFERENCE, federal);
        CALCULATOR = CONFIG.childBenefitCalculator(federal, List.of(ONTARIO), "test");
        RULES = CONFIG.childBenefitRules(federal);
        var validator = ValidatorTestUtils.of(Map.of(), CALCULATOR);
        NORMALIZER = CONFIG.childBenefitNormalizer(validator, CLOCK);
    }

    private ChildBenefitsTestUtils() {}

    /** The request normalized (completed and validated), then calculated, as the endpoint does. */
    public static ChildBenefitCalculator.ChildBenefitResponse calculate(
            ChildBenefitCalculator.ChildBenefitRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }

    /** The months from {@code from} to {@code to}, both included. */
    static MonthPeriod months(String from, String to) {
        return MonthPeriod.builder()
                .from(YearMonth.parse(from))
                .to(YearMonth.parse(to))
                .build();
    }

    /** The months from {@code from} on. */
    static MonthPeriod monthsFrom(String from) {
        return MonthPeriod.builder().from(YearMonth.parse(from)).build();
    }
}
