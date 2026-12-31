package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;

/**
 * The prescribed factors of a retirement income fund's minimum amount (Income Tax Regulations s. 7308), from
 * reference/registered/rrif-minimum-rates.json: the years they are stored for and the years the Act adjusts.
 */
public interface RrifMinimumRules {

    /** The first year the stored factors are the Regulations': an earlier year's aren't stored. */
    Year firstYear();

    /** The prescribed factor at the age on January 1, a qualifying fund's where it is one (s. 7308(2), (3)). */
    Rate rate(int ageAtJanuary1, boolean qualifying);

    /**
     * The balance × {@link #rate}; below the table a division by formulaAge − age, so a minimum at an exact half cent
     * isn't moved by the factor's rounding; then the year's share of it where the Act adjusts the year (s. 146.3(1.4)).
     * Up to the cent, so a payment of it meets the minimum.
     */
    Money minimum(Year year, Money balance, int ageAtJanuary1, boolean qualifying);

    TablesUsed used();
}
