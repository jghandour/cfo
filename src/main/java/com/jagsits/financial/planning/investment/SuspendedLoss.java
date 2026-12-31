package com.jagsits.financial.planning.investment;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PartyId;
import java.util.Set;
import lombok.Builder;

/**
 * A corporation's capital loss still suspended at a year end (s. 40(3.4)(b)).
 *
 * @param type   the property's kind: the part of Schedule 6 its loss is on once realized
 * @param heldBy the persons affiliated with it, other than it, holding the property then: while one does, the 30-day
 *               period of (i) hasn't begun
 */
@Builder(toBuilder = true)
public record SuspendedLoss(
        @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(b)", name = "Loss on certain properties")
        Money loss,

        CapitalPropertyRequest.Property.Type type,

        Set<PartyId> heldBy)
        implements Deflatable<SuspendedLoss> {

    public SuspendedLoss {
        requireNonNull(loss);
        requireNonNull(type);
        heldBy = Set.copyOf(heldBy);
    }

    public static Money total(Iterable<SuspendedLoss> losses) {
        Money total = Money.ZERO;
        for (var loss : losses) {
            total = total.plus(loss.loss());
        }
        return total;
    }

    @Override
    public SuspendedLoss deflate(Factor inflationFactor) {
        return toBuilder().loss(loss.deflate(inflationFactor)).build();
    }
}
