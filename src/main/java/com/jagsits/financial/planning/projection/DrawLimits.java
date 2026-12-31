package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.common.RoundChange;
import java.time.Year;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The most the household may draw on a corporation in a year (its dividends and the repayments it draws on its
 * loans), found by running the plan: a corporation the household drew on that then couldn't pay what it owes gave the
 * draws money its own payments needed (a corporation can't pay a dividend while it can't pay its liabilities as they
 * come due, its corporations statute's solvency test), so the plan runs again with that year's draws capped at what
 * was drawn less what it was short. A cap only comes down. Keyed by the corporation's taxation year, the one whose
 * draws were short; the round's change by the calendar year it ends in.
 */
final class DrawLimits {

    private final Map<CorporationId, Map<TaxYear, Money>> limits = new HashMap<>();
    private RoundChange tightened = RoundChange.NONE;

    Optional<Money> find(CorporationId corporationId, TaxYear taxYear) {
        return Optional.ofNullable(limits.getOrDefault(corporationId, Map.of()).get(taxYear));
    }

    void drewShort(CorporationId corporationId, TaxYear taxYear, Money drawn, Money shortfall) {
        Money limit = drawn.minus(shortfall).atLeastZero();
        var years = limits.computeIfAbsent(corporationId, _ -> new HashMap<>());
        Money before = years.get(taxYear);
        if (before == null || limit.isLessThan(before)) {
            years.put(taxYear, limit);
            tightened = tightened.plus(
                    RoundChange.of(Year.from(taxYear.end()), (before == null ? drawn : before).minus(limit)));
        }
    }

    boolean hasTightened(Year year) {
        return tightened.years().contains(year);
    }

    RoundChange tightened() {
        var was = tightened;
        tightened = RoundChange.NONE;
        return was;
    }

    DrawLimits copy() {
        var out = new DrawLimits();
        limits.forEach((corp, byYear) -> out.limits.put(corp, new HashMap<>(byYear)));
        out.tightened = tightened;
        return out;
    }
}
