package com.jagsits.financial.estate;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.TimeLimitsTestUtils;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.validation.JsonPropertyNames;
import com.jagsits.financial.estate.ProbateCalculator.Probate;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.List;
import org.hibernate.validator.HibernateValidator;

/** Wires the probate calculator, Ontario's rules and the normalizer without Spring. */
final class ProbateTestUtils {

    private static final Validator VALIDATOR = Validation.byProvider(HibernateValidator.class)
            .configure()
            .propertyNodeNameProvider(new JsonPropertyNames())
            .buildValidatorFactory()
            .getValidator();
    static final ProbateNormalizer NORMALIZER = new DefaultProbateNormalizer(VALIDATOR);
    static final ProvincialProbate ONTARIO = new OntarioEstateBeanConfig()
            .ontarioEstateAdministrationTax(ReferenceDataTestUtils.of(), TimeLimitsTestUtils.of());
    static final DefaultProbateCalculator CALCULATOR =
            new DefaultProbateCalculator(ByProvince.of(List.of(ONTARIO), ProvincialProbate::province), "test");

    private ProbateTestUtils() {}

    /** The request normalized (completed and validated), then calculated, as the endpoint does. */
    static Probate calculate(ProbateRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }
}
