package com.jagsits.financial.planning.projection.trust;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.projection.DatedPlan;
import com.jagsits.financial.planning.projection.PlanRun;
import com.jagsits.financial.planning.shareholder.FrozenShares;
import com.jagsits.financial.planning.trust.Trust;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lombok.Builder;

/**
 * The plan's trusts, as the household and the corporations have their projectors: each trust round works the trusts'
 * years from a run of the plan, and finds what the next round runs with (TrustRoundState); within a run, what they pay
 * as it goes ({@link #paying}).
 */
public interface TrustProjector {

    /** What the first trust round runs with: nothing paid, earned or traded yet. */
    TrustRoundState start();

    /**
     * One trust round: the trusts' years worked from the run, and what they paid, earned and traded for the next.
     */
    Round project(Inputs inputs);

    /**
     * Inputs for one trust round.
     *
     * @param dividends what the payment rounds found the trusts paid, one receipt per payer, day and type
     * @param tosiFree  as the run's payouts were taxed (Tosi.freeThroughTrusts)
     * @param frozen    the run's freezes, a trust's new shares among them
     * @param ranWith   what the round ran the plan with
     */
    @Builder(toBuilder = true)
    record Inputs(
            DatedPlan plan,
            PlanRun run,
            TrustDividendsPaid dividends,
            Map<CorporationId, TosiFree> tosiFree,
            Map<CorporationId, FrozenShares> frozen,
            LawChanges lawChanges,
            TrustRoundState ranWith) {

        public Inputs {
            requireNonNull(plan);
            requireNonNull(run);
            requireNonNull(dividends);
            tosiFree = Maps.copyOf(tosiFree);
            frozen = Maps.copyOf(frozen);
            requireNonNull(lawChanges);
            requireNonNull(ranWith);
        }
    }

    /**
     * The round's handle on what the trusts pay, to the household (TrustPaying) and to the plan's corporations
     * (TrustPayoutsToCorporations), as a run goes.
     *
     * @param tosiFree    as the run's payouts are taxed (Tosi.freeThroughTrusts)
     * @param investments what the round before found their investments earned, which s. 74.3 weighs
     * @param known       by year, the dividends to them known as the year starts
     * @param lastRound   by year, what the payment round before found they were paid
     */
    RoundTrustPaying paying(
            DatedPlan plan,
            Map<CorporationId, TosiFree> tosiFree,
            TrustInvestmentIncome investments,
            Function<Year, List<TrustReceipt>> known,
            Function<Year, List<TrustReceipt>> lastRound);

    /**
     * A trust round's trusts.
     *
     * @param years the trusts' years
     * @param found what they paid, earned and traded, for the next round to run with
     * @param same  whether it found what it ran with: the rounds' fixed point
     */
    @Builder(toBuilder = true)
    record Round(List<TrustYear> years, TrustRoundState found, boolean same) {

        public Round {
            years = List.copyOf(years);
            requireNonNull(found);
        }

        /** Each trust's rollout's distributed shares, what they cost each beneficiary (s. 107(2)(b), (2.1)(b)). */
        public Map<TrustId, Map<PersonId, Map<CorporationId, Money>>> distributedCosts() {
            return TrustYears.distributedCosts(years);
        }

        /** Where it found other than it ran with: its payouts, or else what the investments earned. */
        public List<Warning> unsettled(TrustRoundState ranWith, List<Trust> trusts) {
            return found.unsettled(ranWith, trusts);
        }
    }
}
