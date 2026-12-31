package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import com.jagsits.financial.payroll.ContributionTablesTestUtils;
import com.jagsits.financial.personal.registered.WithdrawalLimitsCalculator.LifLimits;
import com.jagsits.financial.personal.registered.WithdrawalLimitsCalculator.WithdrawalLimits;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * The withdrawal limits calculator and its normalizer as the application wires them, without Spring; the clock is in
 * 2026.
 */
final class WithdrawalLimitsTestUtils {

    private static final ReferenceData REFERENCE = ReferenceDataTestUtils.of();
    private static final RegisteredBeanConfig CONFIG = new RegisteredBeanConfig();
    static final LockedInTables ONTARIO = new OntarioRegisteredBeanConfig().ontarioLockedInTables(REFERENCE);
    static final LockedInTables FEDERAL = CONFIG.federalLockedInTables(REFERENCE);
    private static final List<LockedInTables> JURISDICTIONS = List.of(FEDERAL, ONTARIO);

    static final RrifMinimumRules CONFIGURED_MINIMUMS = CONFIG.rrifMinimumRules(REFERENCE);

    static final LockedInRules RULES = CONFIG.lockedInRules(JURISDICTIONS, ContributionTablesTestUtils.of());
    static final WithdrawalLimitsCalculator CALCULATOR =
            CONFIG.withdrawalLimitsCalculator(CONFIGURED_MINIMUMS, JURISDICTIONS, RULES, "test");
    static final Validator VALIDATOR = ValidatorTestUtils.of(
            Map.of(
                    FromFirstFactorsYear.Validator.class,
                    () -> new FromFirstFactorsYear.Validator(CONFIGURED_MINIMUMS),
                    FundOfJurisdiction.Validator.class,
                    () -> new FundOfJurisdiction.Validator(RULES),
                    OneTimeUnlockedOfTransfer.Validator.class,
                    () -> new OneTimeUnlockedOfTransfer.Validator(RULES)),
            CALCULATOR);
    static final WithdrawalLimitsNormalizer NORMALIZER = new DefaultWithdrawalLimitsNormalizer(
            VALIDATOR, Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"), ZoneOffset.UTC));

    /**
     * The calculator on one jurisdiction's rules as a file of its own would give them: Ontario's tables under its
     * constant, changed as a case needs, for what the engine does on a combination neither stored jurisdiction has.
     */
    static WithdrawalLimitsCalculator standIn(
            UnaryOperator<DefaultLockedInRules.Rules> rules, UnaryOperator<LifMaximumRules.MaximumFormula> formula) {
        var tables = LockedInTables.builder()
                .jurisdiction(ONTARIO.jurisdiction())
                .rules(new Undated<>(
                        rules.apply(ONTARIO.rules().file()), ONTARIO.rules().used()))
                .maximums(ByYear.of(
                        Map.of(Year.of(2026), formula.apply(ONTARIO.maximums().forYear(Year.of(2026))))))
                .build();
        return new DefaultWithdrawalLimitsCalculator(
                CONFIGURED_MINIMUMS,
                LifMaximumRules.of(List.of(tables)),
                CONFIG.lockedInRules(List.of(tables), ContributionTablesTestUtils.of()),
                "test");
    }

    private WithdrawalLimitsTestUtils() {}

    static WithdrawalLimits calculate(WithdrawalLimitsRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }

    /** A LIF of 2026, its owner {@code ageAtYearEnd} on December 31 and a year younger on January 1. */
    static WithdrawalLimitsRequest.Lif.LifBuilder<?, ?> lif(
            LockedInJurisdiction jurisdiction, int ageAtYearEnd, String balance) {
        return WithdrawalLimitsRequest.Lif.builder()
                .year(Year.of(2026))
                .jurisdiction(jurisdiction)
                .age(ageAtYearEnd - 1)
                .ageAtYearEnd(ageAtYearEnd)
                .balance(Money.of(balance));
    }

    static LifLimits limits(WithdrawalLimitsRequest.Lif.LifBuilder<?, ?> request) {
        return (LifLimits) calculate(request.build());
    }

    static WithdrawalLimitsRequest.Unlocking.UnlockingBuilder born(String birthDate, String applicationDate) {
        return WithdrawalLimitsRequest.Unlocking.builder()
                .birthDate(LocalDate.parse(birthDate))
                .applicationDate(LocalDate.parse(applicationDate));
    }
}
