package com.jagsits.financial.personal.tosi;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.PRESCRIBED_RATES;

import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import jakarta.validation.Validator;
import java.util.Map;

/**
 * Wires the TOSI calculator and normalizer without Spring, and holds what the TOSI tests share (a part a second test
 * class needs moves here): Alex, Sam and Opco, and a corporation's shareholder.
 */
final class TosiTestUtils {

    static final PersonId ALEX = PersonId.of("alex");
    static final PersonId SAM = PersonId.of("sam");
    static final CorporationId OPCO = CorporationId.of("opco");

    private static final ReferenceData REFERENCE = ReferenceDataTestUtils.of();
    private static final TosiBeanConfig CONFIG = new TosiBeanConfig();

    static final Undated<PrescribedRates> RATES = REFERENCE.read(
            ReferenceTable.of(PRESCRIBED_RATES, FEDERAL), "tax/prescribed-rates.json", PrescribedRates.class);
    static final DefaultTosiCalculator CALCULATOR =
            (DefaultTosiCalculator) CONFIG.tosiCalculator(RATES, REFERENCE, "test");
    static final Validator VALIDATOR = ValidatorTestUtils.of(
            Map.of(FromFirstPrescribedRateYear.Validator.class, () -> new FromFirstPrescribedRateYear.Validator(RATES)),
            CALCULATOR);
    static final TosiNormalizer NORMALIZER = new DefaultTosiNormalizer(VALIDATOR);

    private TosiTestUtils() {}

    /** The request normalized (completed and validated), then calculated, as the endpoint does. */
    static TosiResponse calculate(TosiRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }

    /** A person holding this share of a corporation's value all year. */
    static TosiRequest.Shareholder owner(PersonId person, String value) {
        return TosiRequest.Shareholder.builder()
                .personId(person)
                .value(Rate.of(value))
                .build();
    }
}
