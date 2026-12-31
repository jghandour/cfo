package com.jagsits.financial.planning.household.funding;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.funding.DividendCapacity;
import java.time.LocalDate;
import java.time.Year;

/**
 * During a year the account projector asks for each corporation's dividend capacity on a day: its taxation year's that
 * holds the day (from its state at that year's start); once the household's year is done, the projection runs the
 * corporations' year with the dividends they paid (each year's `corporateDividends`).
 */
public interface CorporateFunding {

    /** Without corporations: none is ever asked of. */
    CorporateFunding NONE = new CorporateFunding() {
        @Override
        public TaxYear taxYearOf(CorporationId corporationId, LocalDate day) {
            throw new IllegalStateException("No corporation funds the household: " + corporationId + " asked");
        }

        @Override
        public DividendCapacity capacity(CorporationId corporationId, LocalDate day) {
            return DividendCapacity.NONE;
        }
    };

    /** The corporation's taxation year holding {@code day}, a day of the household's year. */
    TaxYear taxYearOf(CorporationId corporationId, LocalDate day);

    /** The dividend capacity of the corporation's taxation year holding {@code day}, a day of the household's year. */
    DividendCapacity capacity(CorporationId corporationId, LocalDate day);

    default Money loanOwed(AccountId loanAccountId, Year year) {
        return Money.ZERO;
    }

    /**
     * What a loan owed as its corporation's taxation year holding {@code day} began, the year's own credits and
     * repayments not in it: asked by the day for a corporation whose taxation year isn't the household's (one ending
     * on another day than December 31), where {@link #loanOwed} at the household's year start is neither the year's
     * opening nor what's owed (none without corporations).
     */
    default Money loanOwedIn(CorporationId corporationId, AccountId loanAccountId, LocalDate day) {
        return Money.ZERO;
    }

    /**
     * What a corporation can repay in its taxation year holding {@code day} on the ON_DEMAND loans the funding order
     * draws, all together: its loan repayment capacity less its SCHEDULED repayments in that year, which come first
     * (none without corporations).
     */
    default Money loanRepayable(CorporationId corporationId, LocalDate day) {
        return Money.ZERO;
    }

    /**
     * The household's year has reached {@code day}: what it asks from here on is asked on that day or later, its days
     * before it done with (nothing books before a dividend already typed: PoolUse). Called as each payment day starts
     * and as December 31's year-end steps do; a day may be told more than once.
     */
    default void dayStarted(LocalDate day) {}

    /** What the trusts holding the corporations' shares pay of the dividends they receive (none without trusts). */
    default TrustPaying trustPaying() {
        return TrustPaying.NONE;
    }

    /**
     * Freeze share redemptions as funding payments are drawn (returns ordinary dividends without redeeming freezes).
     */
    default FreezeRedemptions freezeRedemptions() {
        return FreezeRedemptions.NONE;
    }
}
