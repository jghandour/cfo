package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.SharesAtDeaths;
import com.jagsits.financial.planning.corporation.projector.CorporateCaches;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import com.jagsits.financial.planning.shareholder.ClassDividendPayouts;
import com.jagsits.financial.planning.shareholder.FreezeRedemptionTracker;
import com.jagsits.financial.planning.shareholder.FreezesInRun;
import com.jagsits.financial.planning.shareholder.ShareValuesAtYearEnd;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * What a run takes from the plan's estate freezes: their terms, TOSI, year-end values, attributions and limits. Each
 * reads the holders' costs with the first deaths' shares the spouses took at what they cost them, and the holders left
 * once an earlier estate's shares are redeemed ({@code atDeaths}, the round's: Shareholders).
 */
public interface FreezeTerms {

    /** Per-round inputs shared by {@link #tosiDecisions} and {@link #attributions}. */
    @Builder(toBuilder = true)
    record RunContext(
            ProjectionRequest plan,
            LifeEvents events,
            Associations associations,
            Map<CorporationId, TosiFree> tosiFree,
            FreezesInRun freezes,
            LawChanges lawChanges,
            Year firstYear,
            CorporateCaches caches,
            ShareValuesAtYearEnd.Cache yearEndCache) {
        public RunContext {
            requireNonNull(plan);
            requireNonNull(events);
            requireNonNull(associations);
            tosiFree = Maps.copyOf(tosiFree);
            requireNonNull(freezes);
            requireNonNull(lawChanges);
            requireNonNull(firstYear);
            requireNonNull(caches);
            requireNonNull(yearEndCache);
        }
    }

    /** One run's freezes, each year's worked out once, for the attribution terms and TOSI alike. */
    FreezesInRun freezesInRun(
            ProjectionRequest plan, LifeEvents events, Market market, LawChanges lawChanges, SharesAtDeaths atDeaths);

    /** One run's redeeming freeze tracker (ss. 84(3), 54, 40(3.6)). */
    FreezeRedemptionTracker redemptionTracker(
            RunContext run, Market market, LocalDate planStart, SharesAtDeaths atDeaths);

    /** A frozen corporation's TOSI each year from its freeze, on its holders as the run values them. */
    TosiDecisions tosiDecisions(RunContext run);

    /** What the corporations are worth at a year's end, a freeze's frozen value as the run's freezes have it. */
    YearEnds yearEnds(RunContext run, SharesAtDeaths atDeaths);

    Attributions attributions(
            RunContext run,
            Map<IncomeId, ShareClassId> incomeClasses,
            List<IncomeYear> incomeYears,
            Market market,
            List<ClassDividendPayouts.ToDependant> toDependants,
            SharesAtDeaths atDeaths);

    /**
     * A classic freeze's dividend limits in a year: its parts worked out once, as it takes effect, from the run so far
     * (a classic freeze redeems nothing, so they stay).
     */
    DividendLimits dividendLimits(
            ProjectionRequest plan, LifeEvents events, Market market, LawChanges lawChanges, SharesAtDeaths atDeaths);
}
