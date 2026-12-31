package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;

public interface FhsaRules {

    Year firstYear();

    Money annualLimit(Year year);

    Money maxCarryforward();

    Money lifetimeLimit();

    int minimumAge();

    int maxAge();

    int maxParticipationYears();

    Rate overContributionTaxPerMonthRate();

    TablesUsed tablesUsed(Year year);
}
