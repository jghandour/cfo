package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.day;

import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator.EstateIncomeTax;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.TrustType;
import com.jagsits.financial.personal.tax.OntarioEstateTaxAmounts;
import com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/**
 * Wires the estate income tax calculator (the T3) and its normalizer without Spring, as {@link EstateBeanConfig} does,
 * on the tests' clock (October 30, 2026 in Toronto, docs/testing.md).
 */
final class EstateIncomeTaxTestUtils {

    private static final ReferenceData REFERENCE = ReferenceDataTestUtils.of();
    private static final EstateBeanConfig CONFIG = new EstateBeanConfig();

    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-10-30T16:00:00Z"), ZoneId.of("America/Toronto"));
    static final EstateRules RULES = CONFIG.estateRules(REFERENCE);
    static final EstateIncomeTaxCalculator CALCULATOR = calculator();
    /** The request's constraints alone: what a request not yet completed (its year left out) is held to. */
    static final Validator VALIDATOR = ValidatorTestUtils.of(
            Map.ofEntries(
                    Map.entry(DiesBeforeTheYearEnds.Validator.class, () -> new DiesBeforeTheYearEnds.Validator(RULES)),
                    Map.entry(HoldingsDistributed.Validator.class, () -> new HoldingsDistributed.Validator(RULES)),
                    Map.entry(HoldingsWoundUp.Validator.class, () -> new HoldingsWoundUp.Validator(RULES)),
                    Map.entry(
                            GainAtDeathOfAGraduatedRateEstate.Validator.class,
                            () -> new GainAtDeathOfAGraduatedRateEstate.Validator(RULES)),
                    Map.entry(LifetimeBenefitTrust.Validator.class, () -> new LifetimeBenefitTrust.Validator(RULES)),
                    Map.entry(TrustCreatedInTime.Validator.class, () -> new TrustCreatedInTime.Validator(RULES)),
                    Map.entry(
                            MinimumTaxCarryoverClaimedWithinLimit.Validator.class,
                            () -> new MinimumTaxCarryoverClaimedWithinLimit.Validator(
                                    PersonalTaxEngineTestUtils.rules(), RULES)),
                    Map.entry(
                            EstateNetCapitalLossYears.Validator.class,
                            () -> new EstateNetCapitalLossYears.Validator(RULES)),
                    Map.entry(
                            EstateNonCapitalLossYears.Validator.class,
                            () -> new EstateNonCapitalLossYears.Validator(RULES)),
                    Map.entry(
                            EstateFiscalPeriodsOnOneDay.Validator.class,
                            () -> new EstateFiscalPeriodsOnOneDay.Validator(RULES)),
                    Map.entry(
                            NonCapitalLossDeductionWithinLimit.Validator.class,
                            () -> new NonCapitalLossDeductionWithinLimit.Validator(RULES)),
                    Map.entry(
                            MinimumTaxCarryoverYears.Validator.class,
                            () -> new MinimumTaxCarryoverYears.Validator(RULES))),
            CALCULATOR);

    static final EstateIncomeTaxNormalizer NORMALIZER = CONFIG.estateIncomeTaxNormalizer(VALIDATOR, CLOCK);

    private EstateIncomeTaxTestUtils() {}

    /** A calculator of its own: a test of what is built at construction takes one, not the shared one. */
    static EstateIncomeTaxCalculator calculator() {
        return CONFIG.estateIncomeTaxCalculator(
                PersonalTaxEngineTestUtils.taxEngine(), PersonalTaxEngineTestUtils.taxPayments(), REFERENCE, "test");
    }

    /** The request normalized (completed and validated), then calculated, as the endpoint does. */
    static EstateIncomeTax calculate(EstateIncomeTaxRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }

    static EstateIncomeTax calculate(EstateIncomeTaxRequest.EstateIncomeTaxRequestBuilder request) {
        return calculate(request.build());
    }

    /** The fields a request is refused on; none where it is taken. */
    static List<String> refused(EstateIncomeTaxRequest.EstateIncomeTaxRequestBuilder request) {
        try {
            NORMALIZER.normalize(request.build());
            return List.of();
        } catch (InvalidRequestException e) {
            return e.getErrors().stream().map(ValidationError::field).toList();
        }
    }

    /** A graduated rate estate's return for its taxation year ending in {@code year}: on December 31 unless given. */
    static EstateIncomeTaxRequest.EstateIncomeTaxRequestBuilder estate(int year, String dateOfDeath) {
        return EstateIncomeTaxRequest.builder()
                .year(Year.of(year))
                .trustType(TrustType.GRADUATED_RATE_ESTATE)
                .dateOfDeath(day(dateOfDeath));
    }

    /** Alex's estate's return, the death on April 15, 2023, for a taxation year ending in {@code year}. */
    static EstateIncomeTaxRequest.EstateIncomeTaxRequestBuilder estate(int year) {
        return estate(year, "2023-04-15");
    }

    /** A trust whose every taxation year is a calendar year (s. 249(1)(c)). */
    static EstateIncomeTaxRequest.EstateIncomeTaxRequestBuilder trust(int year) {
        return EstateIncomeTaxRequest.builder().year(Year.of(year)).trustType(TrustType.INTER_VIVOS_TRUST);
    }

    /** A family trust's 2026 return. */
    static EstateIncomeTaxRequest.EstateIncomeTaxRequestBuilder trust() {
        return trust(2026);
    }

    /** The return's Ontario tax (T3ON), every request's province but one that names another. */
    static OntarioEstateTaxAmounts ontario(EstateIncomeTax response) {
        return (OntarioEstateTaxAmounts) response.tax().provincial();
    }
}
