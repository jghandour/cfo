package com.jagsits.financial.planning.projection.trust;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.trust.Trust;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * What a trust round runs the plan with, as the round before found it, the trusts' T3s being worked only once a run is
 * done: their payouts out of their investments' income and the gains s. 75(2) makes a contributor's, to the household
 * and to the plan's corporations (TrustInvestments); what their investments earned, which s. 74.3 weighs with their
 * dividends' payouts (TrustInvestmentIncome); and their investments' trades, which the household's superficial losses
 * are tested against (TrustTrades).
 *
 * <p>The trust rounds own it alone ({@code TrustRounds}): each runs with the last one's and finds the next.
 * What one trust round's payment rounds carry from one run of the plan to the next (the payments' caps, the draw limits,
 * the dividend elections, what the trusts were paid, the closings' payouts) is theirs, made afresh for each trust round
 * ({@code PaymentRounds}).
 *
 * @param household        the payouts and gains to the household
 * @param corporations     the payouts to the plan's corporations
 * @param distributedCosts each rollout's distributed shares, what they cost each beneficiary (s. 107(2)(b),
 *                         (2.1)(b)): what a first death's shares the calculator is asked about cost the deceased
 *                         (FirstDeaths), the round's own read only once the rounds end
 */
@Builder(toBuilder = true)
public record TrustRoundState(
        List<HouseholdFlow.Scheduled> household,
        List<CorporateFlow.Scheduled> corporations,
        TrustInvestmentIncome earned,
        TrustTrades traded,
        Map<TrustId, Map<PersonId, Map<CorporationId, Money>>> distributedCosts) {

    /** The first round's: nothing paid, earned or traded yet. */
    static final TrustRoundState NONE = TrustRoundState.builder()
            .household(List.of())
            .corporations(List.of())
            .earned(TrustInvestmentIncome.NONE)
            .traded(TrustTrades.NONE)
            .distributedCosts(Map.of())
            .build();

    public TrustRoundState {
        household = List.copyOf(household);
        corporations = List.copyOf(corporations);
        requireNonNull(earned);
        requireNonNull(traded);
        distributedCosts = Map.copyOf(distributedCosts);
    }

    /** Whether this is the initial empty trust round state (nothing paid, earned, traded or distributed yet). */
    public boolean isEmpty() {
        return equals(NONE);
    }

    /** The distributed shares' costs the same as a round ran with: the first deaths read them. */
    public boolean sameCosts(TrustRoundState ranWith) {
        return distributedCosts.equals(ranWith.distributedCosts);
    }

    /** The same as a round ran with, to the cent: a run with it pays what it ran with. */
    boolean same(TrustRoundState ranWith) {
        return TrustInvestments.samePayouts(household, ranWith.household)
                && TrustInvestments.sameCorporatePayouts(corporations, ranWith.corporations)
                && earned.same(ranWith.earned)
                && traded.same(ranWith.traded);
    }

    /** Where the last round found other than it ran with: its payouts, or else what the investments earned. */
    List<Warning> unsettled(TrustRoundState ranWith, List<Trust> trusts) {
        var payouts =
                TrustInvestments.unsettled(household, ranWith.household, corporations, ranWith.corporations, trusts);
        return payouts.isEmpty() ? earned.unsettled(ranWith.earned, trusts) : payouts;
    }
}
