package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.reference.IndexedByQuarter;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.personal.tax.PersonalTaxRulesTestUtils;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

/** Wires the OAS and GIS calculators, rules, tables, and normalizers without Spring. */
public final class OasTestUtils {

    private static final ReferenceData REFERENCE = ReferenceDataTestUtils.of();
    private static final OasBeanConfig CONFIG = new OasBeanConfig();
    private static final OntarioGainsBeanConfig ONTARIO_GAINS_CONFIG = new OntarioGainsBeanConfig();

    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"), ZoneOffset.UTC);
    static final IndexedByQuarter<OasTables> TABLES = CONFIG.oasTables(REFERENCE);
    static final Undated<OasAgreements> AGREEMENTS = CONFIG.oasAgreements(REFERENCE);
    static final PersonalTaxRules TAX_RULES = PersonalTaxRulesTestUtils.of();
    public static final OasRules RULES = CONFIG.oasRules(TABLES, TAX_RULES, AGREEMENTS);
    static final ProvincialGisSupplement ONTARIO_GAINS = ONTARIO_GAINS_CONFIG.ontarioGains(REFERENCE, TABLES);
    static final ByProvince<ProvincialGisSupplement> GIS_SUPPLEMENTS = CONFIG.gisSupplements(List.of(ONTARIO_GAINS));

    static final DefaultOasCalculator CALCULATOR =
            (DefaultOasCalculator) CONFIG.oasCalculator(TABLES, TAX_RULES, AGREEMENTS, "test");
    static final OasEstimateNormalizer NORMALIZER = new DefaultOasEstimateNormalizer(ValidatorTestUtils.of(
            Map.of(
                    ValidPeriodsAbroad.Validator.class,
                    () -> new ValidPeriodsAbroad.Validator(RULES),
                    KnownAgreements.Validator.class,
                    () -> new KnownAgreements.Validator(RULES),
                    ValidResidenceBefore1952.Validator.class,
                    () -> new ValidResidenceBefore1952.Validator(RULES),
                    ValidFirstPayment.Validator.class,
                    () -> new ValidFirstPayment.Validator(RULES),
                    ValidJuly1977.Validator.class,
                    () -> new ValidJuly1977.Validator(RULES)),
            CALCULATOR));

    public static final DefaultGisCalculator GIS_CALCULATOR =
            (DefaultGisCalculator) CONFIG.gisCalculator(TABLES, TAX_RULES, AGREEMENTS, GIS_SUPPLEMENTS, "test");
    static final GisNormalizer GIS_NORMALIZER = new DefaultGisNormalizer(
            ValidatorTestUtils.of(
                    Map.of(KnownCountriesAbroad.Validator.class, () -> new KnownCountriesAbroad.Validator(RULES)),
                    GIS_CALCULATOR),
            CLOCK);

    private OasTestUtils() {}

    static OasCalculator.OasEstimateResponse calculate(OasEstimateRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }

    static GisCalculator.GisResponse calculateGis(GisRequest request) {
        return GIS_CALCULATOR.calculate(GIS_NORMALIZER.normalize(request));
    }
}
