package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.investment.PooledHoldings;
import com.jagsits.financial.planning.investment.Portfolio;
import java.math.RoundingMode;
import java.util.Collection;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Before a sale from an account that taxes gains, each owner's cost base of each security in it is averaged over their
 * holdings of it in all such accounts, their own part of a joint one's among them (identical properties, ITA s. 47(1));
 * a registered plan's are the plan's, not its holder's.
 */
@RequiredArgsConstructor
final class IdenticalProperties {

    private final Collection<HouseholdLedger> ledgers;

    void averageBeforeSale(HouseholdLedger from) {
        if (from.findPortfolio().filter(Portfolio::holdsSecurities).isEmpty()
                || !from.account().taxesGains()) {
            return;
        }
        from.account().holderShares().keySet().forEach(this::average);
    }

    void average(PersonId owner) {
        Portfolio.averageIdentical(ledgers.stream()
                .filter(l -> l.account().taxesGains()
                        && l.account().holderShares().containsKey(owner)
                        && l.findPortfolio().filter(Portfolio::holdsSecurities).isPresent())
                .map(l -> OwnersPart.builder()
                        .portfolio(l.portfolio())
                        .ownerCosts(l.findOwnerCosts().orElse(null))
                        .owner(owner)
                        .share(getRequired(l.account().holderShares(), owner))
                        .build())
                .toList());
    }

    @Builder(toBuilder = true)
    private record OwnersPart(Portfolio portfolio, @Nullable OwnerCosts ownerCosts, PersonId owner, Rate share)
            implements PooledHoldings {

        @Override
        public Money valueAt(int index) {
            return portfolio.valueAt(index).times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }

        @Override
        public Money costBaseAt(int index) {
            return ownerCosts == null ? portfolio.costBaseAt(index) : ownerCosts.costAt(owner, index);
        }

        @Override
        public void setCostBaseAt(int index, Money cost) {
            if (ownerCosts == null) {
                portfolio.adjustCostBaseAt(index, cost.minus(portfolio.costBaseAt(index)));
            } else {
                ownerCosts.set(owner, index, cost, portfolio);
            }
        }
    }
}
