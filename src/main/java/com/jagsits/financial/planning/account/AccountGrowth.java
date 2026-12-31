package com.jagsits.financial.planning.account;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.investment.Distributions;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;

/**
 * Says what that produced in the owner's own flows: what each account earned, on the period's last day, each tax
 * character its own flow (one untaxed amount for an account that doesn't tax its income); return of capital past the
 * cost base, as a gain; and a PAY_OUT account's distributions, moved to the cash-flow account once every account has
 * grown (so they earn nothing there for the period). What rounds to nothing books nothing.
 */
@RequiredArgsConstructor
public final class AccountGrowth<F> {

    public interface Flows<F> {

        F earned(AccountId account, Distributions.Earning earning, LocalDate date);

        F earnedUntaxed(AccountId account, Money amount, LocalDate date);

        /**
         * Return of capital past the cost base.
         */
        F realized(AccountId account, Money gain, LocalDate date);

        List<F> paidOut(AccountId from, AccountId to, Money amount, LocalDate date);
    }

    private final Market market;
    private final Flows<F> flows;

    public List<F> grow(
            Collection<? extends AccountLedger> ledgers, AccountLedger cashFlowAccount, LocalDate from, LocalDate to) {
        return grow(ledgers, _ -> cashFlowAccount, from, to);
    }

    public List<F> grow(
            Collection<? extends AccountLedger> ledgers,
            Function<AccountLedger, AccountLedger> cashAccountFor,
            LocalDate from,
            LocalDate to) {
        if (!to.isAfter(from)) {
            return List.of();
        }
        LocalDate lastDay = to.minusDays(1);
        var produced = new ArrayList<F>();
        LinkedHashMap<AccountLedger, Money> paidOut = null;
        for (var ledger : ledgers) {
            var handling = ledger.account().distributionHandling();
            var paid = ledger.grow(from, to, handling, market);
            earned(ledger.account(), paid, lastDay, produced);
            Money out = handling.paidOut(paid, ledger.balance());
            if (out.isPositive()) {
                if (paidOut == null) {
                    paidOut = new LinkedHashMap<>();
                }
                paidOut.put(ledger, out);
            }
        }
        if (paidOut != null) {
            paidOut.forEach((ledger, amount) -> {
                var target = cashAccountFor.apply(ledger);
                ledger.payOut(amount);
                target.credit(amount);
                produced.addAll(
                        flows.paidOut(ledger.account().getId(), target.account().getId(), amount, lastDay));
            });
        }
        return produced;
    }

    private void earned(Account account, Distributions paid, LocalDate date, List<F> produced) {
        var id = account.getId();
        if (!account.taxesIncome()) {
            if (!paid.getCash().isZero()) {
                produced.add(flows.earnedUntaxed(id, paid.getCash(), date));
            }
            return;
        }
        for (var earning : paid.earnings()) {
            if (!earning.gross().isZero()) {
                produced.add(flows.earned(id, earning, date));
            }
        }
        if (!paid.returnOfCapitalGain().isZero()) {
            produced.add(flows.realized(id, paid.returnOfCapitalGain(), date));
        }
    }
}
