package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.estate.SharesAtDeath;
import com.jagsits.financial.estate.SharesAtDeathPolicy;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.model.SharesAtDeaths;
import com.jagsits.financial.planning.household.income.IncomeProjector;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import com.jagsits.financial.planning.shareholder.Freezes;
import com.jagsits.financial.planning.shareholder.SharesAtFirstDeath;
import com.jagsits.financial.planning.shareholder.SharesAtLastDeath;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** What a run's deaths leave: the freezes valued at the last death, the shares at each death, and the estates. */
public interface PlanEstates {

    /**
     * The run's freezes, valued as the last death is.
     *
     * @param atDeaths the first deaths' shares the spouses took at what they cost them, and the earlier estates' shares
     *     redeemed (Shareholders)
     */
    Freezes.Result freezes(DatedPlan plan, PlanRun run, LawChanges lawChanges, SharesAtDeaths atDeaths);

    /** Per-run inputs shared by {@link #firstDeaths}, {@link #earlierRedemptions} and {@link #of}. */
    @Builder(toBuilder = true)
    record RunContext(
            DatedPlan plan,
            PlanRun run,
            HouseholdTax householdTax,
            Associations associations,
            LifeInsuranceFlows lifeInsurance,
            LawChanges lawChanges,
            SharesAtDeathPolicy sharesAtDeathPolicy) {
        public RunContext {
            requireNonNull(plan);
            requireNonNull(run);
            requireNonNull(householdTax);
            requireNonNull(associations);
            requireNonNull(lifeInsurance);
            requireNonNull(lawChanges);
            requireNonNull(sharesAtDeathPolicy);
        }
    }

    /**
     * The run's first deaths the shares at death calculator is asked about (FirstDeathsAsked): each one's shares the
     * spouse takes, valued from its corporations at the death's year end as the run closed it.
     *
     * @param booked by the deceased, the gain on the shares the run's final return took (the round before's), left
     *     out of the returns sent: the household's year without the shares
     * @param distributedCosts each trust's rollout's distributed shares, what they cost each beneficiary, as the
     *     trust round before found them (Shareholders.withCosts)
     */
    Map<PersonId, SharesAtFirstDeath.Result> firstDeaths(
            RunContext context,
            Map<PersonId, Money> booked,
            Map<TrustId, Map<PersonId, Map<CorporationId, Money>>> distributedCosts);

    /**
     * The run's earlier deaths whose estates hold part of a corporation, which redeems their shares the day after the
     * year of the death (EarlierEstates): each such year's shares at death, valued from its corporations at the death's
     * year end as the run closed it, their redemptions the next run's to pay (EarlierRedemptions).
     *
     * @param atDeaths what the deaths' shares became as the run was given them (Shareholders)
     * @param distributedCosts each trust's rollout's distributed shares, what they cost each beneficiary, as the
     *     trust round before found them (Shareholders.withCosts)
     * @param held by corporation, the redemptions whose choices are held, the run having retyped their eligible part
     */
    Map<Year, SharesAtLastDeath.Result> earlierRedemptions(
            RunContext context,
            List<IncomeYear> incomeYears,
            SharesAtDeaths atDeaths,
            Map<TrustId, Map<PersonId, Map<CorporationId, Money>>> distributedCosts,
            Map<CorporationId, HeldRedemption> held);

    /**
     * An earlier estate's redemption whose choices are held once the run retyped its eligible part (s. 185.1(2), the
     * year's end finding the designation excessive; EarlierRedemptions): the way its estate took, s. 83(2) not elected
     * (the only case with an eligible part), and the eligible part as retyped, so the retype can't flip the election or
     * the way and the rounds settle (a convention, docs/model/shares-at-death.md, In the projection).
     *
     * @param way                       the way the deceased's estate takes their shares out, given on each holding
     * @param eligibleDividendDesignated what the corporation designated eligible less what it elects to pay as
     *     non-eligible
     */
    @Builder
    record HeldRedemption(SharesAtDeath.Way way, Money eligibleDividendDesignated) {
        public HeldRedemption {
            requireNonNull(way);
            requireNonNull(eligibleDividendDesignated);
        }
    }

    /**
     * Inputs to {@link #of}. An earlier death's real estate gains are on the run's returns already.
     *
     * @param freezes the run's (freezes)
     * @param shareholders who holds the shares at each death's year end, a rollout's distributed shares at what the
     *     trust's year made them cost
     * @param firstDeathSharesGains by the deceased, the gain the first deaths' final returns took on the shares the
     *     spouse takes (FirstDeaths)
     * @param realEstateGains year → each death's gains on real estate (Estates.realEstateGainsAtDeath)
     * @param before what the run's deaths left as worked out before (its ending worked again), whose shares at death
     *     answers are taken again where asked the same; none the first time
     * @param heldRedemptions by corporation, the earlier estates' redemptions whose choices the last run was given held
     */
    @Builder(toBuilder = true)
    record Inputs(
            RunContext context,
            Freezes.Result freezes,
            Shareholders shareholders,
            Map<PersonId, Money> firstDeathSharesGains,
            Map<Year, Map<PersonId, Money>> realEstateGains,
            List<IncomeYear> incomeYears,
            @Nullable Result before,
            Map<CorporationId, HeldRedemption> heldRedemptions,
            Map<PersonId, Money> estateDebtPayoffs) {
        public Inputs {
            requireNonNull(context);
            requireNonNull(freezes);
            requireNonNull(shareholders);
            firstDeathSharesGains = Maps.copyOf(firstDeathSharesGains);
            realEstateGains = Maps.copyOf(realEstateGains);
            incomeYears = List.copyOf(incomeYears);
            heldRedemptions = Maps.copyOf(heldRedemptions);
            estateDebtPayoffs = Maps.copyOf(estateDebtPayoffs);
        }
    }

    Result of(Inputs request);

    /**
     * What a deceased person's estate's first T3 (with no wind-up dividends on it: only its kept CPP death benefit and
     * any FHSA distributed to the estate, if any) claims of their will's gifts to charities ({@code donations}, of
     * which the deceased's returns already deducted {@code claimedByTheDeceased}), so the final return's lost-gifts
     * raise knows what the T3 leaves lost.
     */
    Money estateReturnDonationsClaimed(
            DatedPlan plan,
            PersonId deceased,
            IncomeProjector.EstateDeathBenefit deathBenefit,
            Money fhsaToEstate,
            Money donations,
            Money claimedByTheDeceased);

    /**
     * One shares estate's T3 gift claim and the death-year final return's chosen gift claims from {@code SharesAtDeath}:
     * passed to {@link CarryBackBook} so raising the year before holds the death-year returns where {@code
     * SharesAtDeath} actually filed them instead of re-raising and discarding them.
     */
    @Builder
    record SharesEstateReturn(
            Money donationsClaimed,
            Money finalReturnGiftsClaimed,
            PersonalTaxRequest.@Nullable RightsOrThingsReturn rightsOrThingsReturn,
            PersonalTaxRequest.@Nullable SeparateReturnClaims finalReturnClaims) {
        public SharesEstateReturn {
            requireNonNull(donationsClaimed);
            requireNonNull(finalReturnGiftsClaimed);
        }
    }

    /**
     * What the deaths leave.
     *
     * @param earlierShares            year → the shares taxed at an earlier death with no one to inherit them
     * @param sharesEstateReturnClaims deceased whose estate's first T3 is the shares at death calculator's (holding the
     *     wind-up's dividends) → the T3's donations claimed and the death-year final return's chosen gift claims
     */
    @Builder(toBuilder = true)
    record Result(
            Freezes.Result freezes,
            SharesAtLastDeath.Result shares,
            Map<Year, SharesAtLastDeath.Result> earlierShares,
            List<Estate> estates,
            Map<PersonId, SharesEstateReturn> sharesEstateReturnClaims) {
        public Result {
            requireNonNull(freezes);
            requireNonNull(shares);
            earlierShares = unmodifiableMap(new LinkedHashMap<>(earlierShares));
            estates = List.copyOf(estates);
            sharesEstateReturnClaims = unmodifiableMap(new LinkedHashMap<>(sharesEstateReturnClaims));
        }
    }
}
