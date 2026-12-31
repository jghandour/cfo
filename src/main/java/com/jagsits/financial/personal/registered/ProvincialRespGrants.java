package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;

/**
 * A province's own RESP education savings grant. Provinces without a grant program return nil; future provinces add
 * their own implementation without changing shared code.
 */
public interface ProvincialRespGrants {

    Province province();

    /** Reference tables used by this province's RESP grant rules for {@code year}. */
    TablesUsed tablesUsed(Year year);

    /** Provincial RESP grant payable for the year on the beneficiary's contributions. */
    Money grant(Year year, int beneficiaryAgeAtYearEnd, Money annualContributions, Money lifetimeProvincialGrants);
}
