package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.solver.FixedPoint;
import com.jagsits.financial.planning.projection.trust.TrustProjector;
import com.jagsits.financial.planning.projection.trust.TrustRoundState;
import com.jagsits.financial.planning.shareholder.Freezes;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The plan run until what the trusts pay out of their investments' income, what s. 75(2) makes a contributor's, what
 * their investments earned, traded, and (where a first death reads them) distributed in share costs match what the run
 * ran with.
 */
final class TrustRounds {

    /** The runs a plan's trusts' investment payouts settle within; the last one's are what the household gets. */
    private static final int MOST_ROUNDS = 8;

    private TrustRounds() {}

    @Builder(toBuilder = true)
    record Round(
            TrustRoundState ranWith,
            PaymentRounds.Settled settled,
            Freezes.Result freezes,
            TrustProjector.Round trusts) {

        Round {
            requireNonNull(ranWith);
            requireNonNull(settled);
            requireNonNull(freezes);
            requireNonNull(trusts);
        }
    }

    @Builder(toBuilder = true)
    record Settled(
            PaymentRounds.Settled payments,
            Freezes.Result freezes,
            TrustProjector.Round trusts,
            List<Warning> unsettled) {

        Settled {
            requireNonNull(payments);
            requireNonNull(freezes);
            requireNonNull(trusts);
            unsettled = List.copyOf(unsettled);
        }
    }

    static Settled settle(
            ProjectionRequest given,
            boolean costsRead,
            TrustRoundState start,
            BiFunction<TrustRoundState, PaymentRounds.@Nullable Left, Round> runRound) {
        Predicate<Round> same =
                r -> r.trusts().same() && (!costsRead || r.trusts().found().sameCosts(r.ranWith()));
        var rounds = FixedPoint.exactly(runRound.apply(start, null), MOST_ROUNDS - 1, last -> {
            if (same.test(last)) {
                return FixedPoint.Round.ofSame(last, true);
            }
            var next = runRound.apply(last.trusts().found(), last.settled().left());
            return FixedPoint.Round.ofSame(next, same.test(next));
        });
        var last = rounds.value();
        var payments = last.settled();
        var unsettled = rounds.convergence().settled()
                ? payments.unsettled()
                : Stream.concat(
                                payments.unsettled().stream(),
                                last.trusts().unsettled(last.ranWith(), given.getTrusts()).stream())
                        .toList();
        return Settled.builder()
                .payments(payments)
                .freezes(last.freezes())
                .trusts(last.trusts())
                .unsettled(unsettled)
                .build();
    }
}
