package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.ProvincialResidence;
import com.jagsits.financial.planning.person.ProvincialHome;

/**
 * A province's part of the sales tax credits' residence from the plan's facts about the home: the plan's types may not
 * depend on the calculators, so the household side maps them.
 */
public interface ProvincialResidenceMapping {

    Province province();

    ProvincialResidence residence(ProvincialHome home);
}
