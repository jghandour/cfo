package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.personal.benefit.credit.OntarioResidence;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.ProvincialResidence;
import com.jagsits.financial.planning.person.OntarioHome;
import com.jagsits.financial.planning.person.ProvincialHome;

final class OntarioResidenceMapping implements ProvincialResidenceMapping {

    @Override
    public Province province() {
        return Province.ON;
    }

    @Override
    public ProvincialResidence residence(ProvincialHome home) {
        if (!(home instanceof OntarioHome ontario)) {
            throw new IllegalArgumentException("Not an Ontario home: " + home);
        }
        return OntarioResidence.builder()
                .northern(ontario.isNorthern())
                .leftNorth(ontario.findLeftNorth().orElse(null))
                .build();
    }
}
