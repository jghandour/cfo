package com.jagsits.financial.estate;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;

/** Registered-plan age limit (s. 146(2)(b.4)) and s. 146(1.1) financial-dependency thresholds for property at death. */
public interface PropertyAtDeathRules {

    /** s. 146(2)(b.4): latest age at year-end to transfer to one's own RRSP. */
    int rrspAgeLimit();

    /** Whether reference figures exist for {@code deathYear} and its s. 146(1.1) preceding-year lookup. */
    boolean supports(Year deathYear);

    /**
     * s. 146(1.1) A + B for the taxation year preceding {@code deathYear}: A is unreduced max basic personal amount (s.
     * 118(1.1) F), plus B ($6,180 indexed under s. 117.1 after 2002 = s. 118.3(1) base disability amount) when infirm.
     */
    Money financialDependencyThreshold(Year deathYear, InflationIndex inflation, boolean infirm);

    /** s. 46(1): a personal-use property's adjusted cost base and proceeds are each at least this. */
    Money personalUseFloor();

    /** Reg. 1101(1ac): a rental building whose capital cost is not less than this is a class of its own. */
    Money separateClassCost();

    /** The first year a principal residence may have been owned in (s. 40(6)'s earlier years aren't covered). */
    Year principalResidencesFrom();

    /** Tables read for the s. 146(1.1) financial-dependency threshold of {@code deathYear}. */
    TablesUsed financialDependencyTablesUsed(Year deathYear);
}
