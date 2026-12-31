package com.jagsits.financial.planning.account;

import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.investment.RealizeGains;

class DefaultAccountNormalizer implements AccountNormalizer {

    @Override
    public Account normalize(Account entered, Assumptions assumptions) {
        Account account = entered.findOwnerId().isPresent()
                        && entered.findPassesBy().isEmpty()
                ? entered.toBuilder().passesBy(entered.defaultPassesBy()).build()
                : entered;
        if (account instanceof LockedInAccount lockedIn
                && lockedIn.findLockedInJurisdiction().isEmpty()) {
            account = lockedIn.toBuilder()
                    .lockedInJurisdiction(LockedInJurisdiction.DEFAULT)
                    .build();
        }
        // Validation makes sure a household account's type has an assumption; a corporation's investments without one
        // earn nothing.
        Rate assumed = account.findAssumedReturn(assumptions).orElse(Rate.ZERO);
        return switch (account) {
            case InvestmentAccount invested ->
                invested.toBuilder()
                        .holdings(invested.getHoldings().normalized(assumed))
                        .build()
                        .withGainsToRealizeChanged(RealizeGains::normalized);
            case CashAccount cash ->
                cash.toBuilder()
                        .annualReturnRate(cash.findAnnualReturnRate().orElse(assumed))
                        .minimumBalance(cash.findMinimumBalance().orElse(Money.ZERO))
                        .build();
            case ShareholderLoanAccount _ -> account;
            case DueFromShareholderAccount _ -> account;
        };
    }
}
