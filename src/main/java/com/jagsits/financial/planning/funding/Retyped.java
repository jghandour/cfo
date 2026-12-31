package com.jagsits.financial.planning.funding;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.PartyId;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What of a day's capital dividends drawn on a corporation its year paid taxable instead, the CDA immediately before
 * them being less (s. 83(2)(a)): the corporation's rounds find it, the household's books follow.
 *
 * @param holderId the other holder whose part of a class's dividend it was (a dependant's, leaving the plan; a plan
 *     corporation's, its capital dividends received; a trust's, its income kept); none: the taxpayers'
 * @param moved what moved from capital, by the type it was paid instead (its capital nil)
 */
@Builder(toBuilder = true)
public record Retyped(LocalDate date, @Nullable PartyId holderId, Dividends moved) {

    public Retyped {
        requireNonNull(date);
        requireNonNull(moved);
    }

    /**
     * What each of the day's dividends with capital in them pays taxable of its capital: what moved shared among them by
     * their capital, each one's eligible share by what it moved, at the cent as the parts add up (the household's books
     * and its payer's, alike).
     *
     * @param capital each dividend's capital, in the order the household's books keep them
     */
    public <K> Map<K, Dividends> shared(Map<K, Money> capital) {
        var weights = new LinkedHashMap<K, WorkingMoney>();
        capital.forEach((k, amount) -> weights.put(k, amount.toWorking()));
        var out = moved.total().sharedAtTheCentByFigures(weights);
        var movedWeights = new LinkedHashMap<K, WorkingMoney>();
        out.forEach((k, amount) -> movedWeights.put(k, amount.toWorking()));
        var eligible = moved.eligible().sharedAtTheCentByFigures(movedWeights);
        var shared = new LinkedHashMap<K, Dividends>();
        out.forEach((k, amount) -> {
            Money asEligible = getRequired(eligible, k);
            shared.put(
                    k,
                    Dividends.NONE.toBuilder()
                            .eligible(asEligible)
                            .nonEligible(amount.minus(asEligible))
                            .build());
        });
        return shared;
    }
}
