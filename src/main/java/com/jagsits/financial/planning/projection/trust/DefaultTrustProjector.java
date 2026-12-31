package com.jagsits.financial.planning.projection.trust;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.projection.DatedPlan;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;

/**
 * The trusts' years (TrustYears) and the round's handle on what they pay (RoundTrustPaying), both weighing what s.
 * 74.3 and s. 75(2) attribute through the one TrustAttributions, which holds nothing of a run.
 */
@RequiredArgsConstructor
final class DefaultTrustProjector implements TrustProjector {

    private final TrustAttributions attributions;
    private final TrustYears years;

    @Override
    public TrustRoundState start() {
        return TrustRoundState.NONE;
    }

    @Override
    public Round project(Inputs inputs) {
        var plan = inputs.plan();
        var ranWith = inputs.ranWith();
        var worked = years.of(inputs);
        var trusts = worked.years();
        var found = TrustRoundState.builder()
                .household(Stream.of(
                                TrustInvestments.householdFlows(trusts, plan).stream(),
                                trusts.stream().<HouseholdFlow.Scheduled>flatMap(t -> t.attributedGains().stream()),
                                trusts.stream().flatMap(t -> t.retypedOfContributors().stream()))
                        .flatMap(f -> f)
                        .toList())
                .corporations(TrustInvestments.corporateFlows(trusts, plan))
                .earned(TrustInvestmentIncome.of(trusts))
                .traded(worked.trades())
                .distributedCosts(TrustYears.distributedCosts(trusts))
                .build();
        return Round.builder()
                .years(trusts)
                .found(found)
                .same(found.same(ranWith))
                .build();
    }

    @Override
    public RoundTrustPaying paying(
            DatedPlan plan,
            Map<CorporationId, TosiFree> tosiFree,
            TrustInvestmentIncome investments,
            Function<Year, List<TrustReceipt>> known,
            Function<Year, List<TrustReceipt>> lastRound) {
        return new RoundTrustPaying(plan, tosiFree, attributions.with(investments), known, lastRound);
    }
}
