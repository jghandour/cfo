package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;

/** Ontario has no provincial RESP grant program; returns nil. */
final class OntarioRespGrants implements ProvincialRespGrants {

    @Override
    public Province province() {
        return Province.ON;
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return TablesUsed.NONE;
    }

    @Override
    public Money grant(
            Year year, int beneficiaryAgeAtYearEnd, Money annualContributions, Money lifetimeProvincialGrants) {
        return Money.ZERO;
    }
}
