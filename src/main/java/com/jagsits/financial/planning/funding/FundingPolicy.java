package com.jagsits.financial.planning.funding;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.FundingSourceId;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiFunction;
import org.jspecify.annotations.Nullable;

public interface FundingPolicy {

    /**
     * How much to take from each of {@code offers} (the sources that may be drawn now, not the paying or receiving
     * account and not locked, each with a positive {@link Offer#fundable()}, in listed order) to fund {@code amount};
     * the total may be less (the rest is a shortfall). {@code context} gives incomes, for policies that
     * share draws between people.
     */
    Map<FundingSourceId, Money> allocate(Money amount, Map<FundingSourceId, Offer> offers, FundingContext context);

    /**
     * As {@link #allocate(Money, Map, FundingContext)}, querying non-account sources through {@code otherOffer} on
     * demand with the remaining need so ordered policies stop before pricing later sources once {@code amount} is
     * covered.
     */
    default Map<FundingSourceId, Money> allocate(
            Money amount,
            Map<FundingSourceId, Offer> accountOffers,
            BiFunction<FundingSourceId, Money, @Nullable Offer> otherOffer,
            Collection<? extends FundingSourceId> otherIds,
            FundingContext context) {
        var all = new LinkedHashMap<>(accountOffers);
        for (var id : otherIds) {
            var offer = otherOffer.apply(id, amount);
            if (offer != null && offer.fundable().isPositive()) {
                all.put(id, offer);
            }
        }
        return allocate(amount, all, context);
    }
}
