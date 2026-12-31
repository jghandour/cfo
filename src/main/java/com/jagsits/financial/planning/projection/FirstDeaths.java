package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.planning.common.RoundChange;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.shareholder.SharesAtFirstDeath;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The first deaths' shares the spouses take where the calculator is asked (SharesAtFirstDeath): worked out after a run
 * from its corporations' death years and fed into the next across {@link PaymentRounds} until settled, as
 * {@link ClosingPayouts} are. The household's death year can't read its corporations' year in the same run (they close
 * it after the household files it), so the gain the deceased's final return takes, and what the spouse's shares cost
 * from the year after, are the round before's; the first run has none.
 */
final class FirstDeaths {

    private Map<PersonId, SharesAtFirstDeath.Result> deaths;

    FirstDeaths() {
        this(Map.of());
    }

    private FirstDeaths(Map<PersonId, SharesAtFirstDeath.Result> deaths) {
        this.deaths = deaths;
    }

    /** The deaths as they stand, kept apart from the recaps that follow: what a run was given. */
    FirstDeaths copy() {
        return new FirstDeaths(deaths);
    }

    /** What each first death's shares cost the spouse, by the deceased (Shareholders.inherited). */
    Map<PersonId, Shareholders.Inherited> inherited() {
        var inherited = new LinkedHashMap<PersonId, Shareholders.Inherited>();
        deaths.forEach((deceased, death) -> inherited.put(deceased, death.inherited()));
        return inherited;
    }

    /** By the deceased, the gain the final returns took. */
    Map<PersonId, Money> gains() {
        var gains = new LinkedHashMap<PersonId, Money>();
        deaths.forEach((deceased, death) -> gains.put(deceased, death.gain()));
        return gains;
    }

    /**
     * The year's deaths' gains or losses on the shares deemed sold at their value, on the deceased's final return
     * (Schedule 3, line 13200) on the day of the death: its tax the household's, paid with the year's balance.
     */
    List<HouseholdFlow.Scheduled> flows(Year year, LifeEvents events) {
        var flows = new ArrayList<HouseholdFlow.Scheduled>();
        deaths.forEach((deceased, death) -> {
            Money gain = death.gain();
            if (death.died().equals(year) && !gain.isZero()) {
                flows.add(HouseholdFlow.DeemedIncome.builder()
                        .date(events.getDeath(deceased))
                        .amount(gain)
                        .personId(deceased)
                        .character(TaxCharacter.CAPITAL_GAIN)
                        .build());
            }
        });
        return flows;
    }

    /** The deaths worked out from the last run, and the largest change in a gain or a class's cost to the spouse. */
    RoundChange recap(Map<PersonId, SharesAtFirstDeath.Result> next) {
        var change = RoundChange.NONE;
        var people = new LinkedHashSet<>(deaths.keySet());
        people.addAll(next.keySet());
        for (var person : people) {
            var before = deaths.get(person);
            var after = next.get(person);
            Money moved = gain(after).minus(gain(before)).abs();
            var costsBefore = costs(before);
            var costsAfter = costs(after);
            var keys = new LinkedHashSet<>(costsBefore.keySet());
            keys.addAll(costsAfter.keySet());
            for (var key : keys) {
                moved = moved.max(costsAfter
                        .getOrDefault(key, Money.ZERO)
                        .minus(costsBefore.getOrDefault(key, Money.ZERO))
                        .abs());
            }
            if (moved.isPositive()) {
                var died = after != null ? after.died() : requireNonNull(before).died();
                change = change.plus(RoundChange.of(died, moved));
            }
        }
        deaths = Map.copyOf(next);
        return change;
    }

    private static Money gain(SharesAtFirstDeath.@Nullable Result death) {
        return death == null ? Money.ZERO : death.gain();
    }

    private static Map<ClassKey, Money> costs(SharesAtFirstDeath.@Nullable Result death) {
        var costs = new LinkedHashMap<ClassKey, Money>();
        if (death != null) {
            death.rows()
                    .forEach(row -> costs.put(
                            ClassKey.builder()
                                    .corporationId(row.corporationId())
                                    .shareClassId(row.shareClassId())
                                    .build(),
                            row.recipientCost()));
        }
        return costs;
    }

    @Builder
    private record ClassKey(
            CorporationId corporationId, @Nullable ShareClassId shareClassId) {}
}
