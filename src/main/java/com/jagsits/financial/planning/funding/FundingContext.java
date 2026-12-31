package com.jagsits.financial.planning.funding;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;

public interface FundingContext {

    /**
     * The person's income this year so far (what an income ceiling counts; interest isn't counted), plus what December
     * 31 will add regardless (their sources' {@link Offer#minimum()}).
     */
    Money committedIncome(PersonId personId);
}
