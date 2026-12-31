package com.jagsits.financial.planning.household.funding;

import static java.util.Comparator.naturalOrder;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.funding.FundingPolicy;
import com.jagsits.financial.planning.funding.TopUp;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * Qualifying funds: Income Tax Regulations s. 7308(2).
 * @param rrifConversions RRSP-family accountId → its rule's converts; others convert as late as allowed
 * @param fills income floors, applied in order on December 31 before tax
 * @param caps income ceilings: limits on RRSP/RRIF draws when funding shortfalls (other accounts cover the rest; RRIF
 *     minimums still apply)
 * @param gisCeiling household GIS ceiling on combined GIS-countable income when funding shortfalls (null when none)
 * @param spousalAttributionAllowed spousal RRSPs may be drawn while withdrawals are attributed to the contributor (the
 *     drawdown's ALLOW)
 * @param topUp when the cash-flow account is topped up ahead of its payments (DAILY: never)
 * @param equalizedSources the drawdown's sources where its split levels the owners' incomes (EQUALIZE), else none: what
 *     a couple's tie on net incomes is broken from (docs/model/projection.md)
 */
@With
@Builder(toBuilder = true)
public record DrawdownPolicy(
        FundingPolicy funding,
        Map<AccountId, PlanDate> rrifConversions,
        List<LifConversion> lifConversions,
        Set<AccountId> youngerSpouseAge,
        Set<AccountId> qualifyingFunds,
        List<IncomeFill> fills,
        List<PersonBound> caps,
        @Nullable HouseholdGisCeiling gisCeiling,
        List<PersonBound> deductionFloors,
        boolean spousalAttributionAllowed,
        TopUp topUp,
        List<FundingSourceId> equalizedSources) {

    public DrawdownPolicy {
        requireNonNull(funding);
        rrifConversions = Maps.copyOf(rrifConversions);
        lifConversions = List.copyOf(lifConversions);
        youngerSpouseAge = Set.copyOf(youngerSpouseAge);
        qualifyingFunds = Set.copyOf(qualifyingFunds);
        fills = List.copyOf(fills);
        caps = List.copyOf(caps);
        deductionFloors = List.copyOf(deductionFloors);
        requireNonNull(topUp);
        equalizedSources = List.copyOf(equalizedSources);
    }

    public static DrawdownPolicyBuilder builder() {
        return new DrawdownPolicyBuilder()
                .rrifConversions(Map.of())
                .lifConversions(List.of())
                .youngerSpouseAge(Set.of())
                .qualifyingFunds(Set.of())
                .fills(List.of())
                .caps(List.of())
                .deductionFloors(List.of())
                .topUp(TopUp.DAILY)
                .equalizedSources(List.of());
    }

    public Optional<Money> findDeductionFloor(Taxpayer person, Year year, LifeEvents events) {
        return deductionFloors.stream()
                .filter(f -> f.appliesTo(person, year, events))
                .map(f -> f.in(person, year))
                .max(naturalOrder());
    }

    /** The highest that applies (each fill reaches its own in turn). */
    public Optional<Money> findFloor(Taxpayer person, Year year, LifeEvents events) {
        return fills.stream()
                .map(IncomeFill::target)
                .filter(f -> f.appliesTo(person, year, events))
                .map(f -> f.in(person, year))
                .max(naturalOrder());
    }

    public Optional<Money> findCeiling(Taxpayer person, Year year, LifeEvents events) {
        return caps.stream()
                .filter(c -> c.appliesTo(person, year, events))
                .map(c -> c.in(person, year))
                .min(naturalOrder());
    }
}
