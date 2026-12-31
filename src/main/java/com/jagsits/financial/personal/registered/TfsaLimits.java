package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;

public interface TfsaLimits {

    /**
     * Beyond the published years, the latest limit indexed by the plan's inflation and rounded to the nearest $500 (s.
     * 207.01(1)).
     */
    Money annualLimit(Year year, InflationIndex inflation);

    TablesUsed tablesUsed();

    Rate overContributionTaxPerMonthRate();

    int minimumAge();
}
