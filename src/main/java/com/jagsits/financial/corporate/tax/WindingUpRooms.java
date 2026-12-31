package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import lombok.Builder;

/**
 * What each wind-up paying out (s. 84(2)) has to split its deemed dividend by, on the year worked: never refused,
 * for the choice of the split.
 *
 * @param deemedDividend what it pays out past its shares' paid-up capital returned
 * @param capitalDividendAccount its CDA immediately before its dividend (T2054 line 110): the account at the year
 *     end less what the capital dividends before it took of it (those past it never were capital dividends)
 * @param generalRateIncomePool its GRIP at the year end less the eligible dividends it paid before
 */
@Builder(toBuilder = true)
record WindingUpRooms(Money deemedDividend, Money capitalDividendAccount, Money generalRateIncomePool) {

    WindingUpRooms {
        requireNonNull(deemedDividend);
        requireNonNull(capitalDividendAccount);
        requireNonNull(generalRateIncomePool);
    }
}
