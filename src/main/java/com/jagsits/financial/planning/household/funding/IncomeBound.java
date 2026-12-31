package com.jagsits.financial.planning.household.funding;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.Year;

@FunctionalInterface
public interface IncomeBound {

    Money in(Taxpayer person, Year year);
}
