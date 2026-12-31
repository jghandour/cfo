package com.jagsits.financial.planning.funding;

import com.jagsits.financial.common.Money;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * A corporation's capital dividend account immediately before a day's dividends, as the corporate tax calculator works
 * it on the corporation's year run through that day with what it pays that day (s. 83(2)(a)): the day's own funding
 * sale among its events.
 */
@FunctionalInterface
public interface CdaRoom {

    /**
     * How far the account immediately before the day's dividends stands below its opening (negative: above it), the
     * corporation paying {@code paid} in dividends that day in all; none where the day's isn't known before the year
     * ends (the tranche's figure from the last run stands in).
     */
    @Nullable
    Money below(LocalDate day, Money paid);
}
