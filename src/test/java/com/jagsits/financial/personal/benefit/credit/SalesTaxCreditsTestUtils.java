package com.jagsits.financial.personal.benefit.credit;

import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import com.jagsits.financial.personal.benefit.oas.OasTestUtils;
import com.jagsits.financial.personal.benefit.payment.PaymentDatesTestUtils;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

/**
 * Wires the sales tax credits calculator and its normalizer without Spring, as {@link SalesTaxCreditBeanConfig} does (a
 * part of a request a second test class needs is built here).
 */
public final class SalesTaxCreditsTestUtils {

    public static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);
    private static final ReferenceData REFERENCE = ReferenceDataTestUtils.of();
    private static final SalesTaxCreditBeanConfig CONFIG = new SalesTaxCreditBeanConfig();
    private static final OntarioSalesTaxCreditBeanConfig ONTARIO_CONFIG = new OntarioSalesTaxCreditBeanConfig();

    public static final SalesTaxCreditCalculator CALCULATOR;
    public static final SalesTaxCreditNormalizer NORMALIZER;
    static final ProvincialSalesTaxCredit ONTARIO;

    static {
        var federal = CONFIG.groceriesBenefitTables(REFERENCE);
        ONTARIO = ONTARIO_CONFIG.ontarioSalesTaxCredit(
                REFERENCE, federal, OasTestUtils.RULES, OasTestUtils.GIS_CALCULATOR);
        CALCULATOR = CONFIG.salesTaxCreditCalculator(federal, List.of(ONTARIO), PaymentDatesTestUtils.DATES, "test");
        var validator = ValidatorTestUtils.of(Map.of(), CALCULATOR);
        NORMALIZER = CONFIG.salesTaxCreditNormalizer(CLOCK, validator);
    }

    private SalesTaxCreditsTestUtils() {}

    /** The request normalized (completed and validated), then calculated, as the endpoint does. */
    public static SalesTaxCreditCalculator.SalesTaxCreditsResponse calculate(
            SalesTaxCreditCalculator.SalesTaxCreditsRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }
}
