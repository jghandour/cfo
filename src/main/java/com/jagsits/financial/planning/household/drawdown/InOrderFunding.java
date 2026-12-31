package com.jagsits.financial.planning.household.drawdown;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.planning.funding.FundingContext;
import com.jagsits.financial.planning.funding.FundingPolicy;
import com.jagsits.financial.planning.funding.Offer;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
class InOrderFunding implements FundingPolicy {

    private final List<FundingSourceId> order;

    @Override
    public Map<FundingSourceId, Money> allocate(
            Money amount, Map<FundingSourceId, Offer> offers, FundingContext context) {
        var taken = new LinkedHashMap<FundingSourceId, Money>();
        Money remaining = amount;
        for (var id : order) {
            if (!remaining.isPositive()) {
                break;
            }
            var offer = offers.get(id);
            if (offer == null) {
                continue;
            }
            Money take = offer.fundable().min(remaining);
            taken.put(id, take);
            remaining = remaining.minus(take);
        }
        return taken;
    }

    @Override
    public Map<FundingSourceId, Money> allocate(
            Money amount,
            Map<FundingSourceId, Offer> accountOffers,
            BiFunction<FundingSourceId, Money, @Nullable Offer> otherOffer,
            Collection<? extends FundingSourceId> otherIds,
            FundingContext context) {
        var taken = new LinkedHashMap<FundingSourceId, Money>();
        Money remaining = amount;
        for (int i = 0; i < order.size() && remaining.isPositive(); i++) {
            var id = order.get(i);
            var offer = accountOffers.get(id);
            if (offer == null) {
                offer = otherOffer.apply(id, remaining);
                if (offer == null || !offer.fundable().isPositive()) {
                    continue;
                }
            }
            Money take = offer.fundable().min(remaining);
            taken.put(id, take);
            remaining = remaining.minus(take);
        }
        return taken;
    }
}
