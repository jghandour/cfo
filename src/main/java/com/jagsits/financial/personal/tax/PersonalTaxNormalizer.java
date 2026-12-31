package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.validation.RequestNormalizer;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator.MarginalRatesRequest;

public interface PersonalTaxNormalizer extends RequestNormalizer<PersonalTaxRequest> {

    /** Fills the default province and an age of 60 where omitted, then validates. */
    MarginalRatesRequest normalize(MarginalRatesRequest request);
}
