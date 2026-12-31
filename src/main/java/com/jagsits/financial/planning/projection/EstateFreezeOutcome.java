package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.shareholder.FrozenShares;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;

/**
 * @param year it took effect on January 1, valued at the end of the year before (or as given)
 */
@Builder(toBuilder = true)
record EstateFreezeOutcome(
        CorporationId corporationId,
        Year year,
        Corporation.FreezePayouts.Type type,
        @Planner Money value,
        @Planner Money redeemed,
        @Planner Money remaining,
        Map<PersonId, Freezor> freezors)
        implements Deflatable<EstateFreezeOutcome> {

    EstateFreezeOutcome {
        requireNonNull(corporationId);
        requireNonNull(year);
        requireNonNull(type);
        requireNonNull(value);
        requireNonNull(redeemed);
        requireNonNull(remaining);
        freezors = unmodifiableMap(new LinkedHashMap<>(freezors));
    }

    @Builder(toBuilder = true)
    record Freezor(
            @Planner Money value,
            @Planner Money redeemed,
            @Planner Money remaining) implements Deflatable<Freezor> {

        public Freezor {
            requireNonNull(value);
            requireNonNull(redeemed);
            requireNonNull(remaining);
        }

        @Override
        public Freezor deflate(Factor inflationFactor) {
            return toBuilder()
                    .value(value.deflate(inflationFactor))
                    .redeemed(redeemed.deflate(inflationFactor))
                    .remaining(remaining.deflate(inflationFactor))
                    .build();
        }
    }

    static EstateFreezeOutcome of(CorporationId corporationId, FrozenShares frozen) {
        var freezors = new LinkedHashMap<PersonId, Freezor>();
        var parts = frozen.parts();
        frozen.frozen()
                .forEach((person, value) -> freezors.put(
                        person,
                        Freezor.builder()
                                .value(value)
                                .redeemed(frozen.redeemed().getOrDefault(person, Money.ZERO))
                                .remaining(parts.getOrDefault(person, Money.ZERO))
                                .build()));
        return EstateFreezeOutcome.builder()
                .corporationId(corporationId)
                .year(frozen.year())
                .type(frozen.type())
                .value(Money.sum(frozen.frozen().values()))
                .redeemed(Money.sum(frozen.redeemed().values()))
                .remaining(frozen.value())
                .freezors(freezors)
                .build();
    }

    @Override
    public EstateFreezeOutcome deflate(Factor inflationFactor) {
        return toBuilder()
                .value(value.deflate(inflationFactor))
                .redeemed(redeemed.deflate(inflationFactor))
                .remaining(remaining.deflate(inflationFactor))
                .freezors(requireNonNull(Deflatable.deflateEach(freezors, inflationFactor)))
                .build();
    }
}
