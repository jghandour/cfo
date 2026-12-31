package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;
import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;

import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.capital.CapitalPropertyResponse;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.budget.BudgetProjector.BudgetYear;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.corporation.projector.CorporateCaches;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.projection.trust.TrustRoundState;
import com.jagsits.financial.planning.shareholder.ShareValuesAtYearEnd;
import com.jagsits.financial.planning.shareholder.ShareholderLoans;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import lombok.Builder;

/** Per-projection immutable facts, flows, and year-runner inputs shared across payment and trust rounds. */
@Builder(toBuilder = true)
record ProjectionRun(
        PreparedPlan prepared,
        RunInputs inputs,
        Map<CorporationId, TosiFree> tosiFree,
        RealPropertySales.Result realPropertySales,
        HouseholdTaxFacts householdTaxFacts,
        HouseholdTax.ReturnsCache householdReturnsCache,
        List<HouseholdFlow.Scheduled> saleFlows,
        List<CorporateFlow.Scheduled> corporateSaleFlows,
        YearRunner.PlanInputs planInputs,
        boolean hasFrozenClosing,
        boolean hasFirstDeaths,
        boolean hasEarlierRedemptions) {

    ProjectionRun {
        requireNonNull(prepared);
        requireNonNull(inputs);
        tosiFree = unmodifiableMap(new LinkedHashMap<>(tosiFree));
        requireNonNull(realPropertySales);
        requireNonNull(householdTaxFacts);
        requireNonNull(householdReturnsCache);
        saleFlows = List.copyOf(saleFlows);
        corporateSaleFlows = List.copyOf(corporateSaleFlows);
        requireNonNull(planInputs);
    }

    static ProjectionRun of(ProjectionRequest entered, PreparedPlan prepared, RunInputs inputs, Support support) {
        var basis = prepared.basis();
        var tosiFree = TosiFree.forProjection(basis.tosiFree());
        var plan = basis.plan();
        var timeline = plan.timeline();
        var market = plan.market();
        var events = plan.events();
        var given = plan.request();
        var lawChanges = inputs.lawChanges();
        var decisions = inputs.decisions();
        var realPropertySales = prepared.realPropertySales();
        var householdTaxFacts = HouseholdTaxFacts.builder()
                .timeline(timeline)
                .events(events)
                .market(market)
                .lawChanges(lawChanges)
                .pensionSplitting(year -> decisions.pensionSplitting(year, given.getPensionIncomeSplitting()))
                .dependants(given.getDependants())
                .dependantIncomes(basis.dependantIncomes())
                .supporters(given.findSupporterIds().map(Set::copyOf).orElse(Set.of()))
                .charitableGiftsByWill(plan.charitableGiftsByWill())
                .decidedAfterRun(HouseholdTaxFacts.decidedAfterRun(
                        timeline, events, !given.getCorporations().isEmpty()))
                .homeBuyersAmounts(realPropertySales.homeBuyersAmountByYear())
                .tosiFree(tosiFree)
                .businessYears(basis.businessYears())
                .build();
        var saleFlowBucket = new PlanFlows();
        realPropertySales.flows().addTo(saleFlowBucket);
        var planInputs = YearRunner.PlanInputs.builder()
                .plan(plan)
                .tosiFree(tosiFree)
                .tosiFreeThroughTrusts(basis.tosiFreeThroughTrusts())
                .shareholderLoans(new ShareholderLoans(
                        given.getCorporations(), given.getAccounts(), basis.budgetYears(), timeline, events))
                .realEstateAtDeath(Estates.realEstateAtDeath(
                        given.getTaxpayers(),
                        given.getProperties(),
                        events,
                        prepared.propertyValues(),
                        prepared.encumbrances(),
                        realPropertySales.realEstateGainsAtDeath()))
                .oasPensions(basis.oasPensions())
                .lawChanges(lawChanges)
                .associations(basis.associations())
                .capitalPropertyCache(support.capitalPropertyCache())
                .corporateCaches(support.corporateCaches())
                .corporationsApart(YearRunner.PlanInputs.corporationsApart(given))
                .businessYears(basis.businessYears())
                .extraHstAssociates(basis.extraHstAssociatesOrNone())
                .propertyValues(prepared.propertyValues())
                .corporatePropertyValues(prepared.projectedPropertyValues())
                .corporatePropertyBases(realPropertySales.corporatePropertyBases())
                .staticPropertyEncumbrances(prepared.encumbrances())
                .staticPropertyPayoffsAtSale(prepared.mortgagePayoffsAtSale())
                .corporateDebtYears(prepared.corporateDebtYears())
                .build();
        boolean hasFrozenClosing = given.getCorporations().stream()
                .anyMatch(c -> c.findFreeze().isPresent()
                        && events.findClosing(c.getId()).isPresent());
        boolean hasFirstDeaths = !FirstDeathsAsked.of(given, timeline, events).isEmpty();
        boolean hasEarlierRedemptions = !EarlierEstates.redeemedHolders(given, events, timeline.getLastYear())
                .isEmpty();
        return ProjectionRun.builder()
                .prepared(prepared)
                .inputs(inputs)
                .tosiFree(tosiFree)
                .realPropertySales(realPropertySales)
                .householdTaxFacts(householdTaxFacts)
                .householdReturnsCache(inputs.plans().returnsCache(entered, inputs))
                .saleFlows(saleFlowBucket.household())
                .corporateSaleFlows(saleFlowBucket.corporate())
                .planInputs(planInputs)
                .hasFrozenClosing(hasFrozenClosing)
                .hasFirstDeaths(hasFirstDeaths)
                .hasEarlierRedemptions(hasEarlierRedemptions)
                .build();
    }

    DatedPlan plan() {
        return prepared.basis().plan();
    }

    Map<Year, Map<PersonId, Money>> realEstateGains() {
        return realPropertySales.realEstateGainsAtDeath();
    }

    YearRunner.RoundInputs roundInputs(
            PlanIncomes incomes,
            PaymentRounds.Carried carried,
            TrustRoundState ranWith,
            HouseholdTax tax,
            FreezeTerms freezeTerms,
            List<HouseholdFlow.Scheduled> householdPayments) {
        var basis = prepared.basis();
        var plan = basis.plan();
        var given = plan.request();
        var events = plan.events();
        var market = plan.market();
        var lawChanges = inputs.lawChanges();
        var timeline = plan.timeline();
        var atDeaths = carried.atDeaths();
        var freezes = freezeTerms.freezesInRun(given, events, market, lawChanges, atDeaths);
        var yearEndCache = new ShareValuesAtYearEnd.Cache();
        var caches = planInputs.corporateCaches();
        var freezeRun = FreezeTerms.RunContext.builder()
                .plan(given)
                .events(events)
                .associations(basis.associations())
                .tosiFree(tosiFree)
                .freezes(freezes)
                .lawChanges(lawChanges)
                .firstYear(timeline.getStartYear())
                .caches(caches)
                .yearEndCache(yearEndCache)
                .build();
        return YearRunner.RoundInputs.builder()
                .payments(Stream.of(householdPayments, saleFlows, ranWith.household())
                        .<HouseholdFlow.Scheduled>flatMap(List::stream)
                        .toList())
                .earnings(incomes.earnings(given.getIncomes(), basis.dependantIncomes()).toBuilder()
                        .rentalIncome(realPropertySales.rentalIncomeByYear())
                        .businessIncome(basis.businessYears().rrspBusinessIncomeByYear())
                        .businessLoss(basis.businessYears().rrspBusinessLossByYear())
                        .build())
                .householdTax(tax)
                // An earlier estate's shares redeemed: the corporation's first payment of its year
                // (EarlierRedemptions).
                .corporateFlows(Stream.of(
                                carried.earlierRedemptions().flows(),
                                incomes.corporateFlows(),
                                corporateSaleFlows,
                                ranWith.corporations())
                        .<CorporateFlow.Scheduled>flatMap(List::stream)
                        .toList())
                .payrolls(incomes.payrolls())
                .attributions(freezeTerms.attributions(
                        freezeRun,
                        basis.payouts().incomeClasses(),
                        incomes.years(),
                        market,
                        basis.payouts().toDependants(),
                        atDeaths))
                .tosiDecisions(freezeTerms.tosiDecisions(freezeRun))
                .dividendLimits(freezeTerms.dividendLimits(given, events, market, lawChanges, atDeaths))
                .yearEnds(freezeTerms.yearEnds(freezeRun, atDeaths))
                .freezeRedemptions(freezeTerms.redemptionTracker(freezeRun, market, timeline.startDate(), atDeaths))
                .drawLimits(carried.drawLimits())
                .elections(carried.elections())
                .trustDividends(carried.trustDividends())
                .closingPayouts(carried.closingPayouts())
                .firstDeaths(carried.firstDeaths())
                .earlierRedemptions(carried.earlierRedemptions())
                .trustInvestments(ranWith.earned())
                .trustTrades(ranWith.traded())
                .build();
    }

    ProjectedPlan build(TrustRounds.Settled round, PlanEstates.Result ends) {
        var basis = prepared.basis();
        var plan = basis.plan();
        var settled = round.payments();
        return ProjectedPlan.builder()
                .plan(plan)
                .budgetYears(basis.budgetYears().stream().collect(toMap(BudgetYear::year, identity())))
                .incomeYears(settled.incomes().years())
                .dependantIncomes(basis.dependantIncomes())
                .payouts(basis.payouts())
                .lifeInsurance(basis.lifeInsurance())
                .tosiFree(tosiFree)
                .householdTax(settled.householdTax())
                .run(settled.run())
                .unpaidIncomes(settled.unpaid())
                .dividendElections(settled.dividendElections())
                .unsettledPayments(round.unsettled())
                .freezes(ends.freezes())
                .shares(ends.shares())
                .earlierShares(ends.earlierShares())
                .lastRealEstateGains(
                        realEstateGains().getOrDefault(plan.timeline().getLastYear(), Map.of()))
                .propertyValues(prepared.propertyValues())
                .debtYears(prepared.debtYears())
                .corporateDebtYears(prepared.corporateDebtYears())
                .estates(ends.estates())
                .trusts(round.trusts().years())
                .realPropertyTables(realPropertySales
                        .tablesUsed()
                        .plus(basis.businessYears().tablesUsed()))
                .build();
    }

    @Builder(toBuilder = true)
    record Support(
            RequestCache<CapitalPropertyRequest, CapitalPropertyResponse> capitalPropertyCache,
            CorporateCaches corporateCaches) {

        Support {
            requireNonNull(capitalPropertyCache);
            requireNonNull(corporateCaches);
        }
    }
}
