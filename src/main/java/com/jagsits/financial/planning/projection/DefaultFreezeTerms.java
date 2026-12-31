package com.jagsits.financial.planning.projection;

import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.capital.CapitalPropertyRules;
import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.OptimizingCalculator.Optimized;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxResponse;
import com.jagsits.financial.personal.attribution.CorporateAttributionRules;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.model.SharesAtDeaths;
import com.jagsits.financial.planning.corporation.projector.CorporateCaches;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.shareholder.ClassDividendPayouts;
import com.jagsits.financial.planning.shareholder.CorporateAttributions;
import com.jagsits.financial.planning.shareholder.DesignatedPersons;
import com.jagsits.financial.planning.shareholder.FreezeRedemptionTracker;
import com.jagsits.financial.planning.shareholder.Freezes;
import com.jagsits.financial.planning.shareholder.FreezesInRun;
import com.jagsits.financial.planning.shareholder.FrozenShares;
import com.jagsits.financial.planning.shareholder.FrozenTosi;
import com.jagsits.financial.planning.shareholder.ShareValuesAtYearEnd;
import com.jagsits.financial.planning.shareholder.Tosi;
import java.time.LocalDate;
import java.time.Year;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class DefaultFreezeTerms implements FreezeTerms {

    private final CorporateTaxCalculator corporateTaxCalculator;
    private final Undated<PrescribedRates> prescribedRates;
    private final Tosi tosi;
    private final CapitalPropertyRules capitalPropertyRules;
    private final CorporateAttributionRules corporateAttributionRules;

    @Override
    public FreezesInRun freezesInRun(
            ProjectionRequest plan, LifeEvents events, Market market, LawChanges lawChanges, SharesAtDeaths atDeaths) {
        return new FreezesInRun(
                corporateTaxCalculator,
                plan.getCorporations(),
                plan.getTaxpayers().stream().map(Taxpayer::getId).collect(toSet()),
                events,
                market,
                lawChanges,
                Shareholders.of(plan.getTrusts(), plan.getCorporations(), events, atDeaths));
    }

    @Override
    public FreezeRedemptionTracker redemptionTracker(
            RunContext run, Market market, LocalDate planStart, SharesAtDeaths atDeaths) {
        var plan = run.plan();
        var events = run.events();
        var tracker = new FreezeRedemptionTracker(
                corporateTaxCalculator,
                plan.getCorporations(),
                plan.getTaxpayers().stream().map(Taxpayer::getId).collect(toSet()),
                events,
                market,
                run.lawChanges(),
                Shareholders.of(plan.getTrusts(), plan.getCorporations(), events, atDeaths),
                run.associations(),
                planStart,
                capitalPropertyRules.getSmallHoldingThreshold());
        // A close in a year can retype a dividend of the year before (AccountPlan.retypesReachTheYearBefore).
        if (plan.getCorporations().stream().anyMatch(c -> c.findTaxYearEnd().isPresent())) {
            tracker.keepTheYearBefore();
        }
        return tracker;
    }

    private CorporateTaxCalculator cached(CorporateCaches caches) {
        return new CorporateTaxCalculator() {
            @Override
            public CorporateTaxResponse calculate(CorporateTaxRequest request) {
                return caches.answer(request);
            }

            @Override
            public Optimized<CorporateTaxRequest, CorporateTaxResponse> optimized(CorporateTaxRequest request) {
                return corporateTaxCalculator.optimized(request);
            }

            @Override
            public CorporateTaxResponse tried(CorporateTaxRequest request, Set<CorporationId> tried) {
                return corporateTaxCalculator.tried(request, tried);
            }

            @Override
            public CorporateTaxResponse calculate(Elected<CorporateTaxRequest> request) {
                return corporateTaxCalculator.calculate(request);
            }

            @Override
            public TablesUsed tablesUsed(Year year) {
                return corporateTaxCalculator.tablesUsed(year);
            }
        };
    }

    @Override
    public TosiDecisions tosiDecisions(RunContext run) {
        var plan = run.plan();
        var frozen = new FrozenTosi(
                tosi,
                cached(run.caches()),
                run.freezes(),
                plan.getCorporations(),
                plan.getTaxpayers(),
                DefaultPlanProjection.corporateDependants(plan),
                plan.getTrusts(),
                run.events(),
                run.associations(),
                run.lawChanges(),
                run.firstYear(),
                run.yearEndCache());
        if (!frozen.any()) {
            return (_, _) -> {};
        }
        return (year, soFar) -> frozen.decide(year, soFar::attributions, run.tosiFree());
    }

    @Override
    public YearEnds yearEnds(RunContext run, SharesAtDeaths atDeaths) {
        var plan = run.plan();
        return paid -> new ShareValuesAtYearEnd(
                cached(run.caches()),
                plan.getCorporations(),
                run.lawChanges(),
                run.freezes(),
                Shareholders.of(plan.getTrusts(), plan.getCorporations(), run.events(), atDeaths),
                paid,
                run.yearEndCache());
    }

    @Override
    public Attributions attributions(
            RunContext run,
            Map<IncomeId, ShareClassId> incomeClasses,
            List<IncomeYear> incomeYears,
            Market market,
            List<ClassDividendPayouts.ToDependant> toDependants,
            SharesAtDeaths atDeaths) {
        var plan = run.plan();
        var yearEnds = yearEnds(run, atDeaths);
        var attributions = new CorporateAttributions(
                plan.getCorporations(),
                plan.getIncomes(),
                incomeClasses,
                DesignatedPersons.birthDates(plan.getDependants(), plan.getTaxpayers()),
                plan.getTaxpayers(),
                run.events(),
                prescribedRates,
                run.tosiFree(),
                incomeYears.stream().collect(toMap(IncomeYear::year, identity())),
                market,
                run.freezes(),
                plan.getTrusts(),
                toDependants,
                Shareholders.of(plan.getTrusts(), plan.getCorporations(), run.events(), atDeaths),
                run.associations(),
                r -> yearEnds.paying(r::paidByCorporations),
                run.firstYear(),
                corporateAttributionRules.getDesignatedPersonUnderAge());
        return (year, soFar) -> attributions.in(year, soFar::attributions);
    }

    @Override
    public DividendLimits dividendLimits(
            ProjectionRequest plan, LifeEvents events, Market market, LawChanges lawChanges, SharesAtDeaths atDeaths) {
        var limited = plan.getCorporations().stream()
                .filter(c -> c.findFreeze().isPresent()
                        && c.getFreezePayouts().findDividendRate().isPresent())
                .map(Corporation::getId)
                .collect(toSet());
        if (limited.isEmpty()) {
            return (_, _) -> Map.of();
        }
        var taxpayers = plan.getTaxpayers().stream().map(Taxpayer::getId).collect(toSet());
        var frozen = new HashMap<CorporationId, FrozenShares>();
        return (year, soFar) -> {
            boolean due = plan.getCorporations().stream()
                    .anyMatch(c -> limited.contains(c.getId())
                            && !frozen.containsKey(c.getId())
                            && !c.getFreeze().getYear().isAfter(year));
            if (due) {
                var run = soFar.run();
                Freezes.of(Freezes.Inputs.builder()
                                .corporateTax(corporateTaxCalculator)
                                .corporations(plan.getCorporations())
                                .taxpayers(taxpayers)
                                .lastYear(year)
                                .years(run.corporations())
                                .paidIn(run.paidByCorporations(plan))
                                .events(events)
                                .market(market)
                                .lawChanges(lawChanges)
                                .windUpLosses(run.windUpLosses())
                                .shareholders(
                                        Shareholders.of(plan.getTrusts(), plan.getCorporations(), events, atDeaths))
                                .build())
                        .frozen()
                        .forEach((id, shares) -> {
                            if (limited.contains(id)) {
                                frozen.putIfAbsent(id, shares);
                            }
                        });
            }
            return Freezes.dividendLimits(frozen, events, year);
        };
    }
}
