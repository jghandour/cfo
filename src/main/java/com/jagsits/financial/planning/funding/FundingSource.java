package com.jagsits.financial.planning.funding;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.planning.flow.FlowOrigin;
import java.time.LocalDate;
import lombok.Builder;

public interface FundingSource {

    FundingSourceId id();

    Offer offer(LocalDate date);

    /**
     * What the source offers toward a shortfall of {@code needed} on {@code date}: may stop once {@link Offer#fundable()}
     * is proven to cover {@code needed} (at least {@code needed}, rounded up to the cent), returning the exact offer
     * otherwise.
     */
    default Offer offer(LocalDate date, Money needed) {
        return offer(date);
    }

    Taken withdraw(Money net, Money grossLimit, LocalDate date, FlowOrigin origin);

    default Money spendReserve(Money amount, LocalDate date, FlowOrigin origin) {
        return Money.ZERO;
    }

    /** On {@code date} the policy would have taken this more of it than it could fund (its offer's blocked part). */
    default void refused(Money amount, LocalDate date) {}

    @Builder(toBuilder = true)
    record Taken(Money gross, Money net) {

        public Taken {
            requireNonNull(gross);
            requireNonNull(net);
        }

        public static Taken of(Money gross, Money net) {
            return Taken.builder().gross(gross).net(net).build();
        }
    }
}
