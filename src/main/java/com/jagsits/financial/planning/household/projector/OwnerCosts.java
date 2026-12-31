package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.investment.Portfolio;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * Each owner's cost base of each holding in a joint account: each co-owner holds their ownerShare of every holding, at
 * a cost of their own once their holdings of a security are averaged with those they hold alone (identical properties,
 * ITA s. 47(1)), which their co-owner's aren't. What the holding's cost base gains (a purchase, income reinvested, a
 * gain realized) is each owner's by their share; what it loses (a sale) comes off each owner's in proportion.
 */
final class OwnerCosts {

    private final Map<PersonId, Rate> owners;
    private final Map<PersonId, Money[]> costs = new LinkedHashMap<>();

    OwnerCosts(Map<PersonId, Rate> owners, Portfolio portfolio) {
        this.owners = Map.copyOf(owners);
        int holdings = portfolio.investments().size();
        owners.keySet().forEach(owner -> {
            var each = new Money[holdings];
            Arrays.fill(each, Money.ZERO);
            costs.put(owner, each);
        });
        for (int i = 0; i < holdings; i++) {
            shareOut(i, portfolio.costBaseAt(i), byShare());
        }
    }

    /** Each owner's weight: their share of the account. */
    private Map<PersonId, BigDecimal> byShare() {
        var weights = new LinkedHashMap<PersonId, BigDecimal>();
        costs.keySet()
                .forEach(owner -> weights.put(owner, getRequired(owners, owner).value()));
        return weights;
    }

    /** Holding {@code index}'s {@code amount} shared among the owners by the weights (docs/model/conventions.md). */
    private void shareOut(int index, Money amount, Map<PersonId, BigDecimal> weights) {
        addTo(index, amount.sharedAmong(weights));
    }

    /** Each owner's {@code parts} added to their cost of holding {@code index}. */
    private void addTo(int index, Map<PersonId, Money> parts) {
        parts.forEach((owner, part) -> {
            var each = getRequired(costs, owner);
            each[index] = each[index].plus(part);
        });
    }

    void reconcile(Portfolio portfolio) {
        for (int i = 0; i < portfolio.investments().size(); i++) {
            Money held = Money.ZERO;
            for (var each : costs.values()) {
                held = held.plus(each[i]);
            }
            Money cost = portfolio.costBaseAt(i);
            Money change = cost.minus(held);
            if (change.isZero()) {
                continue;
            }
            if (change.isPositive() || !held.isPositive()) {
                shareOut(i, change, byShare());
            } else {
                // A fall in cost shared by what each owner's cost is.
                var weights = new LinkedHashMap<PersonId, WorkingMoney>();
                int index = i;
                costs.forEach((owner, each) -> weights.put(owner, each[index].toWorking()));
                addTo(i, change.sharedAmongByFigures(weights));
            }
        }
    }

    Money costAt(PersonId owner, int holding) {
        return getRequired(costs, owner)[holding];
    }

    Money costOf(PersonId owner) {
        return Money.sum(Arrays.asList(getRequired(costs, owner)));
    }

    void set(PersonId owner, int holding, Money cost, Portfolio portfolio) {
        var each = getRequired(costs, owner);
        Money atTheCent = cost;
        portfolio.adjustCostBaseAt(holding, atTheCent.minus(each[holding]));
        each[holding] = atTheCent;
    }

    /** Adds an owner-specific cost-base adjustment (e.g. s. 53(1)(f) superficial loss) directly to {@code owner}. */
    void add(PersonId owner, int holding, Money amount) {
        var each = getRequired(costs, owner);
        each[holding] = each[holding].plus(amount);
    }

    private OwnerCosts(Map<PersonId, Rate> owners, Map<PersonId, Money[]> costs) {
        this.owners = owners;
        costs.forEach((owner, each) -> this.costs.put(owner, each.clone()));
    }

    Snapshot snapshot() {
        var copy = new LinkedHashMap<PersonId, Money[]>(costs.size());
        costs.forEach((owner, each) -> copy.put(owner, each.clone()));
        return new Snapshot(owners, copy);
    }

    void restore(Snapshot snapshot) {
        costs.clear();
        snapshot.costs.forEach((owner, each) -> costs.put(owner, each.clone()));
    }

    static OwnerCosts fromSnapshot(Snapshot snapshot) {
        return new OwnerCosts(snapshot.owners, snapshot.costs);
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    static final class Snapshot {
        private final Map<PersonId, Rate> owners;
        private final Map<PersonId, Money[]> costs;
    }
}
