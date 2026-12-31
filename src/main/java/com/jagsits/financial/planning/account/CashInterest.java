package com.jagsits.financial.planning.account;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.planning.common.Market;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * Its balance grows at (1 + r)^(days / days in the year) between the dates money moves, and earns nothing while it
 * isn't positive.
 */
final class CashInterest {

    private CashInterest() {}

    static Money grown(Money balance, Rate rate, LocalDate from, LocalDate to, Market market) {
        // At 0% or for no time nothing changes: multiplying by 1 at DECIMAL64 would round away a long balance's last
        // digits.
        if (!balance.isPositive() || rate.isZero() || !to.isAfter(from)) {
            return balance;
        }
        return balance.times(market.interest(rate, from, to)).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }
}
