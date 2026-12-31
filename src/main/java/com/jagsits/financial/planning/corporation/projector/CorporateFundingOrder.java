package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.debt.CorporateDebt;
import com.jagsits.financial.planning.funding.FundingContext;
import com.jagsits.financial.planning.funding.FundingPolicy;
import com.jagsits.financial.planning.funding.Offer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Default corporate funding order: cash accounts as listed, then revolving facilities marked
 * {@code BEFORE_INVESTMENTS}, then investment accounts shared by value, then revolving facilities marked
 * {@code AFTER_INVESTMENTS}.
 */
final class CorporateFundingOrder implements FundingPolicy {

    private final List<FundingSourceId> cash;
    private final List<FundingSourceId> debtsBeforeInvestments;
    private final List<FundingSourceId> investments;
    private final List<FundingSourceId> debtsAfterInvestments;

    CorporateFundingOrder(List<? extends FundingSourceId> cash, List<? extends FundingSourceId> investments) {
        this(cash, List.of(), investments, List.of());
    }

    CorporateFundingOrder(
            List<? extends FundingSourceId> cash,
            List<? extends FundingSourceId> debtsBeforeInvestments,
            List<? extends FundingSourceId> investments,
            List<? extends FundingSourceId> debtsAfterInvestments) {
        this.cash = List.copyOf(cash);
        this.debtsBeforeInvestments = List.copyOf(debtsBeforeInvestments);
        this.investments = List.copyOf(investments);
        this.debtsAfterInvestments = List.copyOf(debtsAfterInvestments);
    }

    static CorporateFundingOrder of(Corporation corporation) {
        var accounts = corporation.getAccounts();
        var debts = corporation.getDebts();
        return new CorporateFundingOrder(
                accounts.stream()
                        .filter(Account::paysInterest)
                        .map(Account::getId)
                        .toList(),
                debts.stream()
                        .filter(d -> d.findDrawOrder()
                                .filter(o -> o == CorporateDebt.DrawOrder.BEFORE_INVESTMENTS)
                                .isPresent())
                        .map(CorporateDebt::getId)
                        .toList(),
                accounts.stream()
                        .filter(a -> a.findHoldings().isPresent())
                        .map(Account::getId)
                        .toList(),
                debts.stream()
                        .filter(d -> d.findDrawOrder()
                                .filter(o -> o == CorporateDebt.DrawOrder.AFTER_INVESTMENTS)
                                .isPresent())
                        .map(CorporateDebt::getId)
                        .toList());
    }

    @Override
    public Map<FundingSourceId, Money> allocate(
            Money amount, Map<FundingSourceId, Offer> offers, FundingContext context) {
        var taken = new LinkedHashMap<FundingSourceId, Money>();
        Money remaining = takeInOrder(amount, cash, offers, taken);
        remaining = takeInOrder(remaining, debtsBeforeInvestments, offers, taken);
        if (remaining.isPositive() && !investments.isEmpty()) {
            FundingSourceId singleId = null;
            Money singleFundable = Money.ZERO;
            Money value = Money.ZERO;
            int count = 0;
            for (int i = 0; i < investments.size(); i++) {
                var id = investments.get(i);
                var offer = offers.get(id);
                if (offer != null) {
                    Money f = offer.fundable();
                    value = value.plus(f);
                    singleId = id;
                    singleFundable = f;
                    count++;
                }
            }
            if (value.isPositive()) {
                if (count == 1 && singleId != null) {
                    Money drawn = remaining.min(singleFundable);
                    taken.put(singleId, drawn);
                    remaining = remaining.minus(drawn);
                } else {
                    // The sale shared among the investments by what each can fund (docs/model/conventions.md), none
                    // past its own.
                    var balances = LinkedHashMap.<FundingSourceId, WorkingMoney>newLinkedHashMap(count);
                    for (int i = 0; i < investments.size(); i++) {
                        var id = investments.get(i);
                        var offer = offers.get(id);
                        if (offer != null) {
                            balances.put(id, offer.fundable().atLeastZero().toWorking());
                        }
                    }
                    Money drawn = remaining.min(value);
                    taken.putAll(drawn.sharedAmongByFigures(balances));
                    remaining = remaining.minus(drawn);
                }
            }
        }
        takeInOrder(remaining, debtsAfterInvestments, offers, taken);
        return taken;
    }

    private static Money takeInOrder(
            Money remaining,
            List<FundingSourceId> order,
            Map<FundingSourceId, Offer> offers,
            Map<FundingSourceId, Money> taken) {
        Money left = remaining;
        for (var id : order) {
            if (!left.isPositive()) {
                break;
            }
            var offer = offers.get(id);
            Money balance = offer == null ? Money.ZERO : offer.fundable();
            if (balance.isPositive()) {
                Money take = balance.min(left);
                taken.put(id, take);
                left = left.minus(take);
            }
        }
        return left;
    }
}
