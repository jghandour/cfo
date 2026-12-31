package com.jagsits.financial.planning.household.drawdown;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.planning.common.*;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.event.Span;
import com.jagsits.financial.planning.funding.FundingPolicy;
import com.jagsits.financial.planning.household.funding.*;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class DefaultDrawdownPlanner implements DrawdownPlanner {

    private final AmountTables tables;

    @Override
    public DrawdownPolicy policy(Drawdown drawdown, Market market) {
        var policy = DrawdownPolicy.builder()
                .funding(drawdown.getSplit().policy(drawdown.getSourceIds()))
                .spousalAttributionAllowed(drawdown.getSpousalAttribution() == Drawdown.SpousalAttribution.ALLOW)
                .topUp(drawdown.getTopUp())
                .equalizedSources(drawdown.getSplit().equalizedSources(drawdown.getSourceIds()));
        var rrifConversions = new LinkedHashMap<AccountId, PlanDate>();
        var youngerSpouseAge = new LinkedHashSet<AccountId>();
        var qualifyingFunds = new LinkedHashSet<AccountId>();
        var lifConversions = new ArrayList<LifConversion>();
        for (var rule : drawdown.getConversions()) {
            switch (rule) {
                case RrifConversionRule rrif -> {
                    if (rrif.getConverts() != null) {
                        rrifConversions.put(rrif.getAccountId(), rrif.getConverts());
                    }
                    if (rrif.isUseYoungerSpouseAge()) {
                        youngerSpouseAge.add(rrif.getAccountId());
                    }
                    if (rrif.isQualifyingFund()) {
                        qualifyingFunds.add(rrif.getAccountId());
                    }
                }
                case LifConversionRule lif ->
                    lifConversions.add(LifConversion.builder()
                            .accountId(lif.getAccountId())
                            .converts(lif.getConverts())
                            .oneTimeUnlock(lif.getOneTimeUnlock())
                            .unlockTo(lif.getUnlockToId())
                            .unlockSmallBalance(lif.isUnlockSmallBalance())
                            .smallBalanceFrom(lif.getSmallBalanceFrom())
                            .shortenedLifeExpectancyFrom(lif.getShortenedLifeExpectancyFrom())
                            .shortenedLifeExpectancyWithdrawal(lif.getShortenedLifeExpectancyWithdrawal())
                            .unlockOnNonResidency(lif.isUnlockOnNonResidency())
                            .nonResidencyFrom(lif.getNonResidencyFrom())
                            .nonResidencyWithdrawal(lif.getNonResidencyWithdrawal())
                            .build());
            }
        }
        var fills = new ArrayList<IncomeFill>();
        var caps = new ArrayList<PersonBound>();
        for (var target : drawdown.getIncomeTargets()) {
            target.findFloor()
                    .ifPresent(floor -> fills.add(IncomeFill.builder()
                            .target(PersonBound.builder()
                                    .personId(target.getPersonId())
                                    .bound(bound(floor, market))
                                    .span(Span.builder()
                                            .starts(target.getStarts())
                                            .ends(target.getEnds())
                                            .build())
                                    .build())
                            .depositTo(target.getDepositToId())
                            .sources(target.getSourceIds())
                            .build()));
            target.findCeiling()
                    .ifPresent(ceiling -> caps.add(PersonBound.builder()
                            .personId(target.getPersonId())
                            .bound(bound(ceiling, market))
                            .span(Span.builder()
                                    .starts(target.getStarts())
                                    .ends(target.getEnds())
                                    .build())
                            .build()));
        }
        drawdown.findGisCeiling()
                .ifPresent(gis -> policy.gisCeiling(HouseholdGisCeiling.builder()
                        .bound(gisBound(gis.getCeiling(), market))
                        .span(Span.builder()
                                .starts(gis.getStarts())
                                .ends(gis.getEnds())
                                .build())
                        .build()));
        var deductionFloors = drawdown.getRrspDeductions().stream()
                .map(deduction -> PersonBound.builder()
                        .personId(deduction.getPersonId())
                        .bound(bound(deduction.getFloor(), market))
                        .span(Span.builder()
                                .starts(deduction.getStarts())
                                .ends(deduction.getEnds())
                                .build())
                        .build())
                .toList();
        return policy.rrifConversions(rrifConversions)
                .youngerSpouseAge(youngerSpouseAge)
                .qualifyingFunds(qualifyingFunds)
                .lifConversions(lifConversions)
                .fills(fills)
                .caps(caps)
                .deductionFloors(deductionFloors)
                .build();
    }

    @Override
    public Map<CorporationId, FundingPolicy> corporateFunding(Drawdown drawdown) {
        var policies = new LinkedHashMap<CorporationId, FundingPolicy>();
        drawdown.getCorporations()
                .forEach(order -> policies.put(
                        order.getCorporationId(),
                        new InOrderFunding(order.getAccountIds().stream()
                                .<FundingSourceId>map(id -> id)
                                .toList())));
        return policies;
    }

    /** With inflation unless it says, read in their province that year: each province's rule bound once. */
    private IncomeBound bound(PlanAmount.ForPerson amount, Market market) {
        PlanAmount.ForPerson normalized = amount.findFixed()
                .<PlanAmount.ForPerson>map(fixed -> fixed.normalized(Growth.inflation()))
                .orElse(amount);
        var byProvince = new ConcurrentHashMap<Province, AmountRule.Scheduled>();
        return (person, year) -> byProvince
                .computeIfAbsent(person.provinceIn(year), province -> normalized.rule(tables, market, province))
                .payment(year, 1, 1);
    }

    private HouseholdGisCeiling.Bound gisBound(PlanAmount.ForGisCeiling amount, Market market) {
        return switch (amount) {
            case PlanAmount.Fixed fixed -> {
                var rule = fixed.normalized(Growth.inflation()).rule(market);
                yield (year, _, _) -> rule.payment(year, 1, 1);
            }
            case PlanAmount.GisThreshold _ ->
                (year, people, events) -> tables.gisThreshold(year, market, gisHouseholdKind(year, people, events));
        };
    }

    private static AmountTables.GisHousehold gisHouseholdKind(Year year, List<Taxpayer> people, LifeEvents events) {
        if (people.size() < 2
                || events.findSpouse(people.getFirst().getId(), year).isEmpty()) {
            return AmountTables.GisHousehold.SINGLE;
        }
        LocalDate yearEnd = year.atMonth(12).atEndOfMonth();
        long onOas = people.stream()
                .filter(p -> p.findOas().isPresent()
                        && !events.getPensionStart(p.getId(), LifeEvent.Pension.OAS)
                                .isAfter(yearEnd))
                .count();
        return onOas >= 2 ? AmountTables.GisHousehold.COUPLE_BOTH_ON_OAS : AmountTables.GisHousehold.COUPLE_ONE_ON_OAS;
    }
}
