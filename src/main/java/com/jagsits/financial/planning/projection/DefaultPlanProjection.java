package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;
import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.estate.PropertyAtDeathCalculator;
import com.jagsits.financial.estate.ProvincialSuccession;
import com.jagsits.financial.hst.HstCalculator;
import com.jagsits.financial.personal.attribution.SpousalAttributionCalculator;
import com.jagsits.financial.personal.benefit.child.ChildBenefitRules;
import com.jagsits.financial.personal.benefit.cpp.CppEstimateRequest;
import com.jagsits.financial.personal.benefit.oas.OasCalculator;
import com.jagsits.financial.personal.benefit.oas.OasOneStartResponse;
import com.jagsits.financial.personal.shareholder.ShareholderDebtCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxEngine;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.budget.BudgetProjector;
import com.jagsits.financial.planning.budget.Expense;
import com.jagsits.financial.planning.common.AmountTables;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.Normalized;
import com.jagsits.financial.planning.common.RoundChange;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.model.SharesAtDeaths;
import com.jagsits.financial.planning.corporation.projector.ClosingFreezeClasses;
import com.jagsits.financial.planning.debt.DebtProjector;
import com.jagsits.financial.planning.debt.DebtYear;
import com.jagsits.financial.planning.debt.RevolvingFacility;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.account.AccountConversions;
import com.jagsits.financial.planning.household.business.BusinessYears;
import com.jagsits.financial.planning.household.drawdown.DrawdownPlanner;
import com.jagsits.financial.planning.household.drawdown.FundingEntry;
import com.jagsits.financial.planning.household.funding.DrawdownPolicy;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.income.IncomeProjector;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.insurance.LifeInsurancePolicy;
import com.jagsits.financial.planning.insurance.LifeInsuranceProjector;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Markets;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.projection.trust.ContributionTerms;
import com.jagsits.financial.planning.projection.trust.TrustDividendsPaid;
import com.jagsits.financial.planning.projection.trust.TrustProjector;
import com.jagsits.financial.planning.projection.trust.TrustRoundState;
import com.jagsits.financial.planning.property.PropertyProjector;
import com.jagsits.financial.planning.shareholder.ClassDividendPayouts;
import com.jagsits.financial.planning.shareholder.Freezes;
import com.jagsits.financial.planning.shareholder.ShareholderDebts;
import com.jagsits.financial.planning.shareholder.SharesAtLastDeath;
import com.jagsits.financial.planning.shareholder.Tosi;
import com.jagsits.financial.realty.LandTransferTaxCalculator;
import com.jagsits.financial.realty.RealPropertyCalculator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
final class DefaultPlanProjection implements PlanProjection {

    /**
     * Runs projecting at once, each holding its run's state while it goes: as many as there are cores, however many a
     * stress request or a search starts together. A projection never waits on another, so none holds a permit while
     * waiting (a fixed pool of the callers' threads would deadlock: they wait on the runs they started).
     */
    private static final Semaphore RUNNING = new Semaphore(Runtime.getRuntime().availableProcessors());

    private final PlanNormalizer normalizer;
    private final BudgetProjector budgetProjector;
    private final IncomeProjector incomeProjector;
    private final PersonalTaxEngine taxEngine;
    private final PersonalTaxCalculator personalTaxCalculator;
    private final PersonalTaxRules taxRules;
    private final Tosi tosi;
    private final AccountConversions accountConversions;

    private final DrawdownPlanner drawdownPlanner;
    private final LifeInsuranceProjector lifeInsuranceProjector;
    private final PropertyProjector propertyProjector;
    private final DebtProjector debtProjector;
    private final ShareholderDebtCalculator shareholderDebtCalculator;
    private final PaidIncomes paidIncomes;
    private final FreezeTerms freezeTerms;
    private final PlanEstates estates;
    private final YearRunner yearRunner;
    private final OasCalculator oasCalculator;
    private final ChildBenefitRules childBenefitRules;
    private final PropertyAtDeathCalculator propertyAtDeath;
    private final Money separateClassCost;
    private final RealPropertyCalculator realPropertyCalculator;
    private final LandTransferTaxCalculator landTransferTaxCalculator;
    private final ByProvince<ProvincialSuccession> succession;
    private final TrustProjector trustProjector;
    private final SpousalAttributionCalculator spousalAttribution;
    private final Undated<PrescribedRates> prescribedRates;
    private final AmountTables amountTables;
    private final HstCalculator hstCalculator;

    @Override
    public DatedPlan dated(ProjectionRequest request, RunInputs inputs) {
        var normalized = inputs.decisions().decided(normalized(request, inputs));
        var resolved = normalized.value();
        var timeline = Timeline.of(resolved.getStartDate(), resolved.getTaxpayers());
        var market = inputs.market().of(resolved.getAssumptions(), timeline);
        var policy = drawdownPlanner.policy(resolved.getDrawdown(), market);
        var events = PlanEvents.of(resolved, timeline, policy, incomeProjector, accountConversions, succession);
        EarlierEstates.refuseHoldingsInPart(resolved, events, timeline.getLastYear());
        // Starts and ends that follow the calendar (a retirement, a death, a closing) are dates from here on.
        var dated = EventDates.resolve(resolved, events, Years.lastDay(timeline.getLastYear()));
        EarlierEstates.refuseAfterTheWindUp(dated, events, timeline.getLastYear());
        refuseRealPropertyDistributedOnWindingUp(dated, events);
        return DatedPlan.builder()
                .normalized(normalized)
                .timeline(timeline)
                .market(market)
                .policy(policy)
                .events(events)
                .request(dated)
                .contributionTerms(ContributionTerms.of(
                        Year.from(dated.getStartDate()),
                        dated.getTrusts(),
                        dated.getAccounts(),
                        spousalAttribution,
                        prescribedRates))
                .charitableGiftsByWill(charitableGiftsByWill(timeline, events, market))
                .build();
    }

    /**
     * Refuses {@code distributedOnWindingUp: true} on a corporation that holds unsold real property on its resolved
     * closing date (including indirect PlanDate references such as PensionStart, Conversion, or multi-hop Sale dates
     * that Bean Validation cannot resolve before {@link PlanEvents}).
     */
    private static void refuseRealPropertyDistributedOnWindingUp(ProjectionRequest plan, LifeEvents events) {
        List<ValidationError> errors = null;
        var corporations = plan.getCorporations();
        for (int cIdx = 0; cIdx < corporations.size(); cIdx++) {
            var corp = corporations.get(cIdx);
            if (!corp.isDistributedOnWindingUp() || corp.getProperties().isEmpty()) {
                continue;
            }
            var closingDate = events.findClosing(corp.getId()).orElse(null);
            if (closingDate == null) {
                continue;
            }
            var properties = corp.getProperties();
            for (int pIdx = 0; pIdx < properties.size(); pIdx++) {
                var soldDate = events.findSale(properties.get(pIdx).getId()).orElse(null);
                if (soldDate == null || soldDate.isAfter(closingDate)) {
                    if (errors == null) {
                        errors = new ArrayList<>();
                    }
                    errors.add(ValidationError.of(
                            "corporations[" + cIdx + "].properties[" + pIdx + "]",
                            "in-kind distribution of corporate real estate on winding-up under ITA s."
                                    + " 88(1)(a) is not supported; sell the property on or before closing or"
                                    + " omit distributedOnWindingUp"));
                }
            }
        }
        if (errors != null) {
            throw new InvalidRequestException(errors);
        }
    }

    /** By each who dies in the plan's years, their will's gifts to charities at the death, where it gives any. */
    private static Map<PersonId, Money> charitableGiftsByWill(Timeline timeline, LifeEvents events, Market market) {
        var gifts = new LinkedHashMap<PersonId, Money>();
        for (var person : timeline.people()) {
            events.findDeath(person.getId())
                    .filter(death -> !Year.from(death).isAfter(timeline.getLastYear()))
                    .map(death -> person.charitableGiftsByWillAt(timeline.startDate(), death, market))
                    .filter(Money::isPositive)
                    .ifPresent(given -> gifts.put(person.getId(), given));
        }
        return gifts;
    }

    private Normalized<ProjectionRequest> normalized(ProjectionRequest request, RunInputs inputs) {
        return inputs.plans().normalized(request, inputs, () -> normalizer.normalize(inputs.withMortality(request)));
    }

    private PreparedPlan prepared(ProjectionRequest request, RunInputs inputs) {
        var prepared = inputs.plans().prepared(request, inputs, () -> prepare(request, inputs));
        var plan = prepared.basis().plan();
        var runMarket = inputs.market().of(plan.request().getAssumptions(), plan.timeline());
        var drawdownSplit = inputs.decisions().drawdownSplit();
        boolean marketChanged = !runMarket.equals(plan.market());
        boolean splitChanged = drawdownSplit != null
                && !drawdownSplit.equals(plan.request().getDrawdown().getSplit());
        if (!marketChanged && !splitChanged) {
            return prepared;
        }
        var datedRequest = drawdownSplit != null && splitChanged
                ? plan.request().withDrawdown(plan.request().getDrawdown().withSplit(drawdownSplit))
                : plan.request();
        var policy = splitChanged ? drawdownPlanner.policy(datedRequest.getDrawdown(), runMarket) : plan.policy();
        return prepared.toBuilder()
                .basis(prepared.basis().toBuilder()
                        .plan(plan.toBuilder()
                                .request(datedRequest)
                                .market(runMarket)
                                .policy(policy)
                                .build())
                        .build())
                .build();
    }

    /**
     * The province a policy's contract was made in, whose insurance law it follows: where its owner lived when it
     * started (a corporation, its province).
     */
    private static Province madeIn(LifeInsurancePolicy policy, ProjectionRequest plan, Timeline timeline) {
        var owner = policy.getOwnerId();
        return owner.findCorporation()
                .map(c -> plan.getCorporation(c).getProvince())
                .orElseGet(() ->
                        timeline.getPerson(owner.findPerson().orElseThrow()).provinceOn(policy.getStartDate()));
    }

    private PreparedPlan prepare(ProjectionRequest request, RunInputs inputs) {
        var base = inputs.plans().base(request, inputs, () -> prepareBase(request, inputs));
        var timeline = base.timeline();
        var dated = base.dated();
        var events = base.events();
        var market = inputs.market().of(dated.getAssumptions(), timeline);
        var policy = market.equals(base.assumedMarket())
                ? base.assumedPolicy()
                : drawdownPlanner.policy(dated.getDrawdown(), market);
        var calendar = DatedPlan.builder()
                .normalized(base.normalized())
                .timeline(timeline)
                .market(market)
                .policy(policy)
                .events(events)
                .request(dated)
                .contributionTerms(base.contributionTerms())
                .charitableGiftsByWill(charitableGiftsByWill(timeline, events, market))
                .build();
        var budgetYears = budgetProjector.project(dated.getBudget(), market, timeline, events);
        // Dividends declared on share classes become incomes for the people holding them, and corporate payments for
        // the corporations, trusts and dependants holding them.
        var payouts = ClassDividendPayouts.of(ClassDividendPayouts.Inputs.builder()
                .corporations(dated.getCorporations())
                .taxpayers(dated.getTaxpayers())
                .planIncomeIds(dated.getIncomes().stream().map(Income::getId).toList())
                .cashFlowAccountId(base.cashFlowAccountId())
                .timeline(timeline)
                .events(events)
                .market(market)
                .shareholders(base.initialShareholders())
                .build());
        var dependantIncomes = DependantIncomes.of(
                dated.getIncomes().stream()
                        .filter(i -> dated.findDependant(i.getPersonId()).isPresent())
                        .toList(),
                dated.getDependants(),
                timeline,
                market,
                amountTables);
        var plan = calendar.toBuilder()
                .request(dated.withIncomes(Stream.concat(base.taxpayerIncomes().stream(), payouts.incomes().stream())
                        .toList()))
                .build();
        var associations = base.associations();
        var hstAssociates = HstAssociates.of(plan, associations, hstCalculator);
        var businessYears = BusinessYears.of(BusinessYears.Inputs.builder()
                .businesses(dated.getBusinesses())
                .budgetYears(budgetYears)
                .timeline(timeline)
                .events(events)
                .market(market)
                .taxRules(taxRules)
                .hstLookup(hstAssociates::forBusiness)
                .build());
        var allProperties = Stream.concat(
                        plan.request().getProperties().stream(),
                        plan.request().getCorporations().stream().flatMap(c -> c.getProperties().stream()))
                .toList();
        var projectedPropertyValues = propertyProjector.project(allProperties, timeline, market);
        var realPropertySales = RealPropertySales.project(RealPropertySales.Inputs.builder()
                .plan(plan)
                .projectedValues(projectedPropertyValues)
                .mortgagePayoffsAtSale(base.mortgagePayoffsAtSale())
                .mortgageInterestByProperty(base.mortgageInterestByProperty())
                .mortgageAdvancesByProperty(base.mortgageAdvancesByProperty())
                .cashFlowAccountId(base.lifeInsurance().cashFlowAccountId())
                .propertyAtDeath(propertyAtDeath)
                .separateClassCost(separateClassCost)
                .realPropertyCalculator(realPropertyCalculator)
                .landTransferTaxCalculator(landTransferTaxCalculator)
                .taxRules(taxRules)
                .build());
        var mergedBusinessYears = businessYears.plusAdditionalForms(realPropertySales.flippedPropertyForms(), taxRules);
        var basis = PlanBasis.builder()
                .plan(plan)
                .budgetYears(budgetYears)
                .payouts(payouts)
                .lifeInsurance(base.lifeInsurance())
                .debts(base.debts())
                .householdDebts(base.householdDebts())
                .tosiFree(base.tosiFree())
                .tosiFreeThroughTrusts(base.tosiFreeThroughTrusts())
                .associations(associations)
                .cppPensions(cppPensions(plan))
                .oasPensions(oasPensions(plan))
                .dependantIncomes(dependantIncomes)
                .businessYears(mergedBusinessYears)
                .extraHstAssociates(hstAssociates.hasBusinessHst() ? hstAssociates::forCorporation : null)
                .build();
        return PreparedPlan.builder()
                .basis(basis)
                .incomes(paidIncomes.declared(basis))
                .realPropertySales(realPropertySales)
                .projectedPropertyValues(projectedPropertyValues)
                .propertyValues(Estates.heldValues(
                        plan.request().getTaxpayers(),
                        plan.request().getProperties(),
                        plan.events(),
                        projectedPropertyValues))
                .debtYears(base.debtYears())
                .corporateDebtYears(base.corporateDebtYears())
                .encumbrances(base.encumbrances())
                .mortgagePayoffsAtSale(base.mortgagePayoffsAtSale())
                .mortgageInterestByProperty(base.mortgageInterestByProperty())
                .mortgageAdvancesByProperty(base.mortgageAdvancesByProperty())
                .estateDebtPayoffs(base.estateDebtPayoffs())
                .build();
    }

    /** Market-independent preparation shared across every market and historical stress run of the same plan. */
    @Builder(toBuilder = true)
    record PlanBase(
            Normalized<ProjectionRequest> normalized,
            Timeline timeline,
            Market assumedMarket,
            DrawdownPolicy assumedPolicy,
            LifeEvents events,
            ProjectionRequest dated,
            ContributionTerms contributionTerms,
            AccountId cashFlowAccountId,
            Shareholders initialShareholders,
            LifeInsuranceFlows lifeInsurance,
            List<Income> taxpayerIncomes,
            Associations associations,
            ShareholderDebtFlows debts,
            DebtFlows householdDebts,
            Map<CorporationId, TosiFree> tosiFree,
            Map<CorporationId, TosiFree> tosiFreeThroughTrusts,
            Map<Year, Map<DebtId, DebtYear>> debtYears,
            Map<CorporationId, Map<Year, Map<DebtId, DebtYear>>> corporateDebtYears,
            Map<Year, Map<PropertyId, Money>> encumbrances,
            Map<PropertyId, Money> mortgagePayoffsAtSale,
            Map<Year, Map<PropertyId, Money>> mortgageInterestByProperty,
            Map<PropertyId, Money> mortgageAdvancesByProperty,
            Map<PersonId, Money> estateDebtPayoffs) {

        PlanBase {
            Objects.requireNonNull(normalized);
            Objects.requireNonNull(timeline);
            Objects.requireNonNull(assumedMarket);
            Objects.requireNonNull(assumedPolicy);
            Objects.requireNonNull(events);
            Objects.requireNonNull(dated);
            Objects.requireNonNull(contributionTerms);
            Objects.requireNonNull(cashFlowAccountId);
            Objects.requireNonNull(initialShareholders);
            Objects.requireNonNull(lifeInsurance);
            taxpayerIncomes = List.copyOf(taxpayerIncomes);
            Objects.requireNonNull(associations);
            Objects.requireNonNull(debts);
            Objects.requireNonNull(householdDebts);
            tosiFree = Map.copyOf(tosiFree);
            tosiFreeThroughTrusts = Map.copyOf(tosiFreeThroughTrusts);
            debtYears = Map.copyOf(debtYears);
            corporateDebtYears = Map.copyOf(corporateDebtYears);
            encumbrances = Map.copyOf(encumbrances);
            mortgagePayoffsAtSale = Map.copyOf(mortgagePayoffsAtSale);
            mortgageInterestByProperty = Map.copyOf(mortgageInterestByProperty);
            mortgageAdvancesByProperty = Map.copyOf(mortgageAdvancesByProperty);
            estateDebtPayoffs = Map.copyOf(estateDebtPayoffs);
        }
    }

    private PlanBase prepareBase(ProjectionRequest request, RunInputs inputs) {
        var normalized = inputs.decisions().decided(normalized(request, inputs));
        var resolved = normalized.value();
        var timeline = Timeline.of(resolved.getStartDate(), resolved.getTaxpayers());
        var assumedMarket = Market.constant(resolved.getAssumptions(), timeline.getStartYear());
        var policy = drawdownPlanner.policy(resolved.getDrawdown(), assumedMarket);
        var events = PlanEvents.of(resolved, timeline, policy, incomeProjector, accountConversions, succession);
        EarlierEstates.refuseHoldingsInPart(resolved, events, timeline.getLastYear());
        var dated = EventDates.resolve(resolved, events, Years.lastDay(timeline.getLastYear()));
        EarlierEstates.refuseAfterTheWindUp(dated, events, timeline.getLastYear());
        refuseRealPropertyDistributedOnWindingUp(dated, events);
        var contributionTerms = ContributionTerms.of(
                Year.from(dated.getStartDate()),
                dated.getTrusts(),
                dated.getAccounts(),
                spousalAttribution,
                prescribedRates);
        var cashFlowAccountId =
                CashAccount.getCashFlowAccount(dated.getAccounts()).getId();
        var initialShareholders =
                Shareholders.of(dated.getTrusts(), dated.getCorporations(), events, SharesAtDeaths.redeemedIn(events));
        var lifeInsurance = LifeInsuranceFlows.builder()
                .events(lifeInsuranceProjector.project(
                        dated.getLifeInsurance(),
                        timeline,
                        events,
                        Estates.corporationsWoundUp(dated, timeline),
                        policy1 -> madeIn(policy1, dated, timeline),
                        (corp, day) -> individualShareholderWeights(dated, initialShareholders, events, corp, day)))
                .cashFlowAccountId(cashFlowAccountId)
                .lastDay(Years.lastDay(timeline.getLastYear()))
                .build();
        var corporateDependants = corporateDependants(dated);
        var taxpayerIncomes = dated.getIncomes().stream()
                .filter(i -> dated.findTaxpayer(i.getPersonId()).isPresent())
                .toList();
        var baseCalendar = DatedPlan.builder()
                .normalized(normalized)
                .timeline(timeline)
                .market(assumedMarket)
                .policy(policy)
                .events(events)
                .request(dated)
                .contributionTerms(contributionTerms)
                .charitableGiftsByWill(Map.of())
                .build();
        var associations = yearRunner.associations(baseCalendar);
        var drawnDebtIds = dated.getDrawdown().findSources().orElse(List.of()).stream()
                .filter(FundingEntry.Debt.class::isInstance)
                .map(e -> ((FundingEntry.Debt) e).getDebtId())
                .collect(toSet());
        var staticHouseholdDebts = dated.getDebts().stream()
                .filter(d -> !RevolvingFacility.isDynamic(d, drawnDebtIds.contains(d.getId())))
                .toList();
        var primeRate = dated.getAssumptions().findPrimeRate().orElse(null);
        var householdDebts = staticHouseholdDebts.isEmpty()
                ? DebtProjector.Result.NONE
                : debtProjector.project(DebtProjector.Inputs.builder()
                        .debts(staticHouseholdDebts)
                        .cashFlowAccountId(cashFlowAccountId)
                        .timeline(timeline)
                        .events(events)
                        .properties(dated.getProperties())
                        .taxpayers(dated.getTaxpayers())
                        .primeRate(primeRate)
                        .build());
        var staticCorporateDebts =
                new LinkedHashMap<CorporationId, List<com.jagsits.financial.planning.debt.CorporateDebt>>();
        dated.getCorporations().forEach(c -> {
            var statics = c.getDebts().stream()
                    .filter(d ->
                            !RevolvingFacility.isDynamic(d, d.findDrawOrder().isPresent()))
                    .toList();
            if (!statics.isEmpty()) {
                staticCorporateDebts.put(c.getId(), statics);
            }
        });
        var corporateDebts = staticCorporateDebts.isEmpty()
                ? DebtProjector.CorporateResult.NONE
                : debtProjector.projectCorporate(
                        staticCorporateDebts, id -> events.findClosing(id).orElse(null), timeline, events, primeRate);
        var debts = ShareholderDebtFlows.of(new ShareholderDebts(
                dated.getCorporations(),
                dated.getAccounts(),
                taxpayerIncomes,
                dated.getTrusts(),
                dated.getTaxpayers(),
                dated.getOutsidePeople(),
                timeline,
                events,
                associations,
                shareholderDebtCalculator));
        var debtFlows = DebtFlows.builder()
                .payments(householdDebts.payments())
                .corporatePayments(corporateDebts.payments())
                .corporations(dated.getCorporations().stream().collect(toMap(Corporation::getId, identity())))
                .build();
        var tosiInputs = Tosi.FreeInputs.builder()
                .corporations(dated.getCorporations())
                .taxpayers(dated.getTaxpayers())
                .dependants(corporateDependants)
                .trusts(dated.getTrusts())
                .events(events)
                .timeline(timeline)
                .associations(associations)
                .build();
        var tosiFree = tosi.free(tosiInputs);
        var tosiFreeThroughTrusts =
                dated.getTrusts().isEmpty() ? Map.<CorporationId, TosiFree>of() : tosi.freeThroughTrusts(tosiInputs);
        var mergedPayoffs = new LinkedHashMap<>(householdDebts.payoffsAtSale());
        corporateDebts.payoffsAtSale().forEach((k, v) -> mergedPayoffs.merge(k, v, Money::plus));
        var mergedAdvances = new LinkedHashMap<>(householdDebts.mortgageAdvancesByProperty());
        corporateDebts.mortgageAdvancesByProperty().forEach((k, v) -> mergedAdvances.merge(k, v, Money::plus));
        var mergedInterest = new LinkedHashMap<Year, Map<PropertyId, Money>>();
        householdDebts.interestByBorrowedProperty().forEach((y, m) -> mergedInterest.put(y, new LinkedHashMap<>(m)));
        corporateDebts
                .interestByBorrowedProperty()
                .forEach((y, m) -> m.forEach((p, v) -> mergedInterest
                        .computeIfAbsent(y, _ -> new LinkedHashMap<>())
                        .merge(p, v, Money::plus)));
        return PlanBase.builder()
                .normalized(normalized)
                .timeline(timeline)
                .assumedMarket(assumedMarket)
                .assumedPolicy(policy)
                .events(events)
                .dated(dated)
                .contributionTerms(contributionTerms)
                .cashFlowAccountId(cashFlowAccountId)
                .initialShareholders(initialShareholders)
                .lifeInsurance(lifeInsurance)
                .taxpayerIncomes(taxpayerIncomes)
                .associations(associations)
                .debts(debts)
                .householdDebts(debtFlows)
                .tosiFree(tosiFree)
                .tosiFreeThroughTrusts(tosiFreeThroughTrusts)
                .debtYears(householdDebts.years())
                .corporateDebtYears(corporateDebts.years())
                .encumbrances(householdDebts.encumbrances())
                .mortgagePayoffsAtSale(mergedPayoffs)
                .mortgageInterestByProperty(mergedInterest)
                .mortgageAdvancesByProperty(mergedAdvances)
                .estateDebtPayoffs(householdDebts.estatePayoffs())
                .build();
    }

    private Map<PersonId, CppEstimateRequest> cppPensions(DatedPlan plan) {
        var pensions = new LinkedHashMap<PersonId, CppEstimateRequest>();
        plan.request().getTaxpayers().stream()
                .filter(person -> person.findCpp().isPresent())
                .forEach(person ->
                        pensions.put(person.getId(), CppRequests.cppPension(person, plan, childBenefitRules)));
        return pensions;
    }

    private Map<PersonId, OasOneStartResponse> oasPensions(DatedPlan plan) {
        var pensions = new LinkedHashMap<PersonId, OasOneStartResponse>();
        plan.request().getTaxpayers().stream()
                .filter(person -> person.findOas().isPresent())
                .forEach(person -> pensions.put(
                        person.getId(),
                        switch (oasCalculator.calculate(OasRequests.oasPension(person, plan))) {
                            case OasOneStartResponse one -> one;
                            case OasCalculator.EachAgeResponse _ ->
                                throw new IllegalStateException("A ONE_START request's response");
                        }));
        return pensions;
    }

    @Override
    public Associations associations(DatedPlan plan) {
        return yearRunner.associations(plan);
    }

    @Override
    public ProjectedPlan projected(ProjectionRequest request, RunInputs inputs) {
        RUNNING.acquireUninterruptibly();
        try {
            return run(request, inputs);
        } finally {
            RUNNING.release();
        }
    }

    @Override
    public TablesUsed tablesUsed(ProjectionRequest entered, ProjectedPlan projected, TablesUsed taxTables) {
        return Stream.of(
                        projected.run().tablesUsed().stream(),
                        Stream.of(
                                taxTables,
                                projected.shares().tables(),
                                projected.freezes().tables(),
                                projected.realPropertyTables() != null
                                        ? projected.realPropertyTables()
                                        : TablesUsed.NONE,
                                projected.trusts().stream()
                                        .map(t -> t.tax().tables())
                                        .collect(TablesUsed.summing()),
                                projected.estates().stream()
                                        .map(Estate::estateReturn)
                                        .filter(Objects::nonNull)
                                        .map(GraduatedRateEstateTax::tables)
                                        .collect(TablesUsed.summing()),
                                projected.earlierShares().values().stream()
                                        .map(SharesAtLastDeath.Result::tables)
                                        .collect(TablesUsed.summing()),
                                normalizer.defaultsTablesUsed(
                                        entered, projected.plan().timeline().getStartYear()),
                                specifiedClassTermsRead(entered) ? prescribedRates.used() : TablesUsed.NONE),
                        projected.incomeYears().stream().map(IncomeYear::checked))
                .flatMap(identity())
                .collect(TablesUsed.summing());
    }

    /**
     * A specified class's terms, a preferred class's or a freeze's frozen shares', read the prescribed rate when its
     * shares were issued (s. 256(1.1)(d)).
     */
    private static boolean specifiedClassTermsRead(ProjectionRequest entered) {
        return entered.getCorporations().stream()
                .anyMatch(c -> c.findFreeze()
                                .flatMap(Corporation.Freeze::findSpecifiedClassTerms)
                                .isPresent()
                        || c.getShareClasses().stream()
                                .anyMatch(k -> k instanceof Corporation.ShareClass.Preferred p
                                        && p.findSpecifiedClassTerms().isPresent()));
    }

    private ProjectedPlan run(ProjectionRequest request, RunInputs inputs) {
        var prepared = prepared(request, inputs);
        var context = ProjectionRun.of(
                request,
                prepared,
                inputs,
                ProjectionRun.Support.builder()
                        .capitalPropertyCache(yearRunner.capitalPropertyCache())
                        .corporateCaches(inputs.plans().corporateCaches(yearRunner::corporateCaches))
                        .build());
        var round = TrustRounds.settle(
                context.plan().request(),
                context.hasFirstDeaths(),
                trustProjector.start(),
                (ranWith, from) -> trustRound(request, context, ranWith, from));
        var ends = PostRunEstates.settle(
                context.plan(), round, context.realEstateGains(), before -> estatesOf(context, round, before));
        return context.build(round, ends);
    }

    private TrustRounds.Round trustRound(
            ProjectionRequest entered,
            ProjectionRun context,
            TrustRoundState ranWith,
            PaymentRounds.@Nullable Left from) {
        var basis = context.prepared().basis();
        var plan = basis.plan();
        var lawChanges = context.inputs().lawChanges();
        Year cutYear = null;
        PreparedPlans.SettledPrefix settledPrefix = null;
        Decisions prefixDecisions = context.inputs().decisions();
        if (from == null
                && context.inputs().plans().isShared()
                && lawChanges.equals(LawChanges.NONE)
                && (plan.request().getCorporations().isEmpty()
                        || !context.planInputs().corporationsApart())) {
            var market = context.inputs().market();
            var decisions = context.inputs().decisions();
            var plans = context.inputs().plans();
            boolean inStepCorporations = !plan.request().getCorporations().isEmpty()
                    && !context.planInputs().corporationsApart();
            Year marketCut = inStepCorporations ? market.divergesFromAssumedAt(plan.timeline()) : null;
            Year expenseCut = addedExpensesDivergesAt(decisions, plan.events(), plan.timeline());
            boolean sharePensionPrefix = !decisions.pensionSplits().isEmpty() || plans.isPensionSplitVaried();
            Year pensionCut = sharePensionPrefix ? pensionSplitsDivergesAt(decisions, plan, taxRules) : null;
            var calendarPrefix = calendarPrefix(entered, context.inputs(), plan, decisions, plans);
            Year calendarCut = calendarPrefix == null ? null : calendarPrefix.cutYear();
            boolean settlePrefix = pensionCut != null || expenseCut != null || calendarCut != null;
            Year diverges = (marketCut != null || (settlePrefix && market.equals(Markets.ASSUMED)))
                    ? earliestYear(earliestYear(earliestYear(marketCut, expenseCut), pensionCut), calendarCut)
                    : null;
            if (diverges != null && diverges.isAfter(plan.timeline().getStartYear())) {
                cutYear = diverges;
                Year finalCut = diverges;
                if (expenseCut != null) {
                    prefixDecisions =
                            prefixDecisions.toBuilder().addedExpenses(List.of()).build();
                }
                if (pensionCut != null && !decisions.pensionSplits().isEmpty()) {
                    prefixDecisions =
                            prefixDecisions.toBuilder().pensionSplits(Map.of()).build();
                }
                if (calendarPrefix != null
                        && (expenseCut == null || calendarPrefix.cutYear().isBefore(expenseCut))
                        && !calendarPrefix.calendar().equals(decisions.calendar())) {
                    prefixDecisions = prefixDecisions.toBuilder()
                            .calendar(calendarPrefix.calendar())
                            .build();
                }
                var prefixInputs = prefixDecisions.equals(decisions)
                        ? context.inputs()
                        : context.inputs().toBuilder()
                                .decisions(prefixDecisions)
                                .build();
                // Full multi-round prefix settling pays off when multiple optimization runs share a deep cut
                // (pension splits / added expenses / calendar decisions); market-only stress presets use the 1-pass
                // fast snapshot so a single preset never pays extra prefix passes when early years have CDA elections.
                settledPrefix = plans.prefixSnapshot(
                        entered,
                        prefixInputs,
                        ranWith,
                        finalCut,
                        () -> settlePrefix
                                ? computePrefixSnapshot(entered, prefixInputs, ranWith, finalCut)
                                : computeFastPrefixSnapshot(entered, prefixInputs, ranWith, finalCut));
            }
        }
        Year resumeFrom = settledPrefix == null ? null : cutYear;
        YearRunner.PrefixSnapshot resumeSnapshot = settledPrefix == null ? null : settledPrefix.snapshot();
        PaymentRounds.Left settledFrom;
        if (from != null) {
            settledFrom = from;
        } else if (settledPrefix == null) {
            settledFrom = null;
        } else if (prefixDecisions
                .calendar()
                .equals(context.inputs().decisions().calendar())) {
            settledFrom = settledPrefix.left().copy();
        } else {
            var left = settledPrefix.left();
            var candidateIncomes =
                    left.paidCaps().isEmpty() && !left.carried().elections().hasNonEligibleElections()
                            ? context.prepared().incomes()
                            : paidIncomes.of(
                                    basis,
                                    left.paidCaps(),
                                    left.carried().elections(),
                                    context.prepared().incomes().years());
            settledFrom = left.copyWithIncomes(candidateIncomes);
        }
        var prefixFoundLater = settledPrefix == null || resumeFrom == null
                ? Map.of()
                : settledPrefix.left().carried().elections().foundLaterBefore(resumeFrom);
        var prefixResume = new PrefixResume(resumeFrom, resumeSnapshot, prefixFoundLater);
        // On the initial trust discovery round (empty trust state, trusts present), run one payment round first to see
        // if trusts move: if they do, the next trust round settles payments on the real trust payouts instead of
        // wasting full passes settling on empty trust payouts.
        boolean trustDiscovery =
                from == null && ranWith.isEmpty() && !plan.request().getTrusts().isEmpty();
        var settled = settlePayments(context, ranWith, settledFrom, prefixResume, trustDiscovery);
        var freezes = estates.freezes(plan, settled.run(), lawChanges, settled.atDeaths());
        var trusts = trustProjector.project(TrustProjector.Inputs.builder()
                .plan(plan)
                .run(settled.run())
                .dividends(settled.trustDividends())
                .tosiFree(basis.tosiFreeThroughTrusts())
                .frozen(freezes.frozen())
                .lawChanges(lawChanges)
                .ranWith(ranWith)
                .build());
        if (trustDiscovery
                && trusts.same()
                && (!context.hasFirstDeaths() || trusts.found().sameCosts(ranWith))
                && !settled.unsettled().isEmpty()) {
            // Trusts didn't change on round 1, but payments still had changes: continue settling from round 1's left.
            settled = settlePayments(context, ranWith, settled.left(), prefixResume, false);
            freezes = estates.freezes(plan, settled.run(), lawChanges, settled.atDeaths());
            trusts = trustProjector.project(TrustProjector.Inputs.builder()
                    .plan(plan)
                    .run(settled.run())
                    .dividends(settled.trustDividends())
                    .tosiFree(basis.tosiFreeThroughTrusts())
                    .frozen(freezes.frozen())
                    .lawChanges(lawChanges)
                    .ranWith(ranWith)
                    .build());
        }
        return TrustRounds.Round.builder()
                .ranWith(ranWith)
                .settled(settled)
                .freezes(freezes)
                .trusts(trusts)
                .build();
    }

    @RequiredArgsConstructor
    private static final class PrefixResume {
        private final @Nullable Year resumeFrom;
        private final YearRunner.@Nullable PrefixSnapshot resumeSnapshot;
        private final Map<?, ?> foundLater;
        private boolean clean = true;
    }

    private PaymentRounds.Settled settlePayments(
            ProjectionRun context,
            TrustRoundState ranWith,
            PaymentRounds.@Nullable Left settledFrom,
            PrefixResume prefix,
            boolean discoveryOnly) {
        var basis = context.prepared().basis();
        var plan = basis.plan();
        var lawChanges = context.inputs().lawChanges();
        var resumeFrom = prefix.resumeFrom;
        var resumeSnapshot = prefix.resumeSnapshot;
        var prefixFoundLater = prefix.foundLater;
        return PaymentRounds.settle(PaymentRounds.Inputs.builder()
                .plan(plan)
                .declared(context.prepared().incomes())
                .run((incomes, carried) -> {
                    boolean usePrefix = prefix.clean
                            && resumeFrom != null
                            && carried.elections().foundLaterBefore(resumeFrom).equals(prefixFoundLater);
                    if (!usePrefix) {
                        prefix.clean = false;
                    }
                    return yearRound(
                            context,
                            incomes,
                            carried,
                            ranWith,
                            usePrefix ? resumeFrom : null,
                            usePrefix ? resumeSnapshot : null);
                })
                .rework((paidCaps, nonEligible) -> paidIncomes.of(
                        basis,
                        paidCaps,
                        nonEligible,
                        context.prepared().incomes().years()))
                .closingFreezes(
                        context.hasFrozenClosing()
                                ? (run, atDeaths) -> closingFreezeClasses(plan, run, lawChanges, atDeaths)
                                : null)
                .firstDeaths(
                        !context.hasFirstDeaths()
                                ? null
                                : (run, tax, booked) -> estates.firstDeaths(
                                        PlanEstates.RunContext.builder()
                                                .plan(plan)
                                                .run(run)
                                                .householdTax(tax)
                                                .associations(basis.associations())
                                                .lifeInsurance(basis.lifeInsurance())
                                                .lawChanges(lawChanges)
                                                .sharesAtDeathPolicy(context.inputs()
                                                        .estateObjective()
                                                        .sharesAtDeathPolicy())
                                                .build(),
                                        booked.gains(),
                                        ranWith.distributedCosts()))
                .earlierRedemptions(
                        !context.hasEarlierRedemptions()
                                ? null
                                : (round, atDeaths, held) -> estates.earlierRedemptions(
                                        PlanEstates.RunContext.builder()
                                                .plan(plan)
                                                .run(round.run())
                                                .householdTax(round.householdTax())
                                                .associations(basis.associations())
                                                .lifeInsurance(basis.lifeInsurance())
                                                .lawChanges(lawChanges)
                                                .sharesAtDeathPolicy(context.inputs()
                                                        .estateObjective()
                                                        .sharesAtDeathPolicy())
                                                .build(),
                                        round.incomes().years(),
                                        atDeaths,
                                        ranWith.distributedCosts(),
                                        held))
                .from(settledFrom)
                .discoveryOnly(discoveryOnly)
                .onChange(change -> {
                    if (resumeFrom != null && change.years().stream().anyMatch(y -> y.isBefore(resumeFrom))) {
                        prefix.clean = false;
                    }
                })
                .build());
    }

    /**
     * Earliest year in which any {@link Decisions#addedExpenses()} takes effect, when every added expense has a
     * resolved start date strictly after {@code timeline.getStartYear()}; {@code null} otherwise.
     */
    private static @Nullable Year addedExpensesDivergesAt(Decisions decisions, LifeEvents events, Timeline timeline) {
        var added = decisions.addedExpenses();
        if (added.isEmpty()) {
            return null;
        }
        Year earliest = null;
        for (var expense : added) {
            var starts = expense.findStarts().flatMap(s -> s.findFirstDay(events));
            if (starts.isEmpty()) {
                return null;
            }
            Year year = Year.from(starts.get());
            if (earliest == null || year.isBefore(earliest)) {
                earliest = year;
            }
        }
        return earliest != null
                        && earliest.isAfter(timeline.getStartYear())
                        && !earliest.isAfter(timeline.getLastYear())
                ? earliest
                : null;
    }

    /**
     * Earliest year in which {@link Decisions#pensionSplits()} can affect a couple's returns: when there is no pre-65
     * pension income stream, the earliest year any taxpayer reaches the pension income credit age (65) and has an
     * entry in {@code pensionSplits}.
     */
    private static @Nullable Year pensionSplitsDivergesAt(
            Decisions decisions, DatedPlan plan, PersonalTaxRules taxRules) {
        var splits = decisions.pensionSplits();
        var request = plan.request();
        if (request.getTaxpayers().size() < 2) {
            return null;
        }
        // Any OTHER income stream could be a DB pension eligible for splitting before age 65.
        for (var income : request.getIncomes()) {
            if (income.getType() == Income.Type.OTHER) {
                return null;
            }
        }
        Year startYear = plan.timeline().getStartYear();
        int pensionAge = taxRules.pensionIncomeFromAge(startYear);
        Year earliestAge = null;
        for (var taxpayer : request.getTaxpayers()) {
            Year atAge = Year.of(taxpayer.getBirthDate().getYear() + pensionAge);
            if (earliestAge == null || atAge.isBefore(earliestAge)) {
                earliestAge = atAge;
            }
        }
        Year earliestSplit = null;
        for (Year y : splits.keySet()) {
            if (earliestSplit == null || y.isBefore(earliestSplit)) {
                earliestSplit = y;
            }
        }
        Year cut = earliestAge == null
                ? earliestSplit
                : earliestSplit == null
                        ? earliestAge
                        : earliestAge.isAfter(earliestSplit) ? earliestAge : earliestSplit;
        return cut != null
                        && cut.isAfter(startYear)
                        && !cut.isAfter(plan.timeline().getLastYear())
                ? cut
                : null;
    }

    private static @Nullable Year earliestYear(@Nullable Year a, @Nullable Year b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return a.isBefore(b) ? a : b;
    }

    @Builder(toBuilder = true)
    private record CalendarPrefix(Year cutYear, Decisions.Calendar calendar) {

        private CalendarPrefix {
            requireNonNull(cutYear);
            requireNonNull(calendar);
        }
    }

    /**
     * Earliest year in which {@link Decisions#calendar()} can affect the projection, and the stripped calendar to share
     * the prefix under. Prefers stripping CPP/OAS start ages (preserving any fixed retirement dates for a deeper cut)
     * before stripping retirement dates.
     */
    private @Nullable CalendarPrefix calendarPrefix(
            ProjectionRequest entered, RunInputs inputs, DatedPlan plan, Decisions decisions, PreparedPlans plans) {
        var calendar = decisions.calendar();
        var timeline = plan.timeline();
        var events = plan.events();
        boolean hasPensionOverrides =
                !calendar.cppStartAges().isEmpty() || !calendar.oasStartAges().isEmpty();
        Year markedPension = plans.pensionCalendarCut();
        if (hasPensionOverrides || markedPension != null) {
            Year cut = markedPension;
            if (hasPensionOverrides) {
                var basePlan = normalized(entered, inputs).value();
                for (var entry : calendar.cppStartAges().entrySet()) {
                    var person = basePlan.getTaxpayer(entry.getKey());
                    var candDay = person.getBirthDate().plusYears(entry.getValue());
                    var cpp = person.findCpp();
                    LocalDate baseDay;
                    if (cpp.isPresent()) {
                        var resolved = cpp.get().findStarts().flatMap(d -> d.findDay(events));
                        if (resolved.isEmpty()) {
                            return null;
                        }
                        baseDay = resolved.get();
                    } else {
                        baseDay = candDay;
                    }
                    var earliest = candDay.isBefore(baseDay) ? candDay : baseDay;
                    cut = earliestYear(cut, Year.from(earliest.minusDays(1)));
                }
                for (var entry : calendar.oasStartAges().entrySet()) {
                    var person = basePlan.getTaxpayer(entry.getKey());
                    var candDay = person.getBirthDate().plusYears(entry.getValue());
                    var oas = person.findOas();
                    LocalDate baseDay;
                    if (oas.isPresent()) {
                        var resolved = oas.get().findStarts().flatMap(d -> d.findDay(events));
                        if (resolved.isEmpty()) {
                            return null;
                        }
                        baseDay = resolved.get();
                    } else {
                        baseDay = candDay;
                    }
                    var earliest = candDay.isBefore(baseDay) ? candDay : baseDay;
                    cut = earliestYear(cut, Year.from(earliest.minusDays(1)));
                }
            }
            if (cut != null && cut.isAfter(timeline.getStartYear()) && !cut.isAfter(timeline.getLastYear())) {
                var stripped = calendar.toBuilder()
                        .cppStartAges(Map.of())
                        .oasStartAges(Map.of())
                        .build();
                return CalendarPrefix.builder().cutYear(cut).calendar(stripped).build();
            }
        }
        boolean hasRetirementOverrides = !calendar.retirementDates().isEmpty();
        Year markedRetirement = plans.retirementCalendarCut();
        if (hasRetirementOverrides || markedRetirement != null) {
            Year cut = markedRetirement;
            if (hasRetirementOverrides) {
                var basePlan = normalized(entered, inputs).value();
                for (var entry : calendar.retirementDates().entrySet()) {
                    var baseDate = basePlan.getTaxpayer(entry.getKey()).getRetirementDate();
                    var candDate = entry.getValue();
                    var earliest = candDate.isBefore(baseDate) ? candDate : baseDate;
                    cut = earliestYear(cut, Year.from(earliest.minusDays(1)));
                }
            }
            if (cut != null && cut.isAfter(timeline.getStartYear()) && !cut.isAfter(timeline.getLastYear())) {
                var stripped = calendar.toBuilder().retirementDates(Map.of()).build();
                return CalendarPrefix.builder().cutYear(cut).calendar(stripped).build();
            }
        }
        return null;
    }

    private PreparedPlans.@Nullable SettledPrefix computePrefixSnapshot(
            ProjectionRequest entered, RunInputs inputs, TrustRoundState ranWith, Year cutYear) {
        var assumedInputs = inputs.toBuilder().market(Markets.ASSUMED).build();
        var assumedPrepared = prepared(entered, assumedInputs);
        var assumedContext = ProjectionRun.of(
                entered,
                assumedPrepared,
                assumedInputs,
                ProjectionRun.Support.builder()
                        .capitalPropertyCache(yearRunner.capitalPropertyCache())
                        .corporateCaches(assumedInputs.plans().corporateCaches(yearRunner::corporateCaches))
                        .build());
        var basis = assumedPrepared.basis();
        var plan = basis.plan();
        var events = plan.events();
        // Prefix runs stop before cutYear; bail out if any closing freeze, first death, or earlier-estate redemption
        // falls before cutYear so those post-run hooks never read a partial run.
        if (assumedContext.hasFrozenClosing()
                && plan.request().getCorporations().stream()
                        .filter(c -> c.findFreeze().isPresent())
                        .anyMatch(c -> events.findClosing(c.getId())
                                .map(d -> Year.from(d).isBefore(cutYear))
                                .orElse(false))) {
            return null;
        }
        if ((assumedContext.hasFirstDeaths() || assumedContext.hasEarlierRedemptions())
                && plan.request().getTaxpayers().stream()
                        .anyMatch(t -> events.findDeath(t.getId())
                                .map(d -> Year.from(d).isBefore(cutYear))
                                .orElse(false))) {
            return null;
        }
        var lastSnap = new java.util.concurrent.atomic.AtomicReference<YearRunner.@Nullable PrefixSnapshot>();
        var settled = PaymentRounds.settle(PaymentRounds.Inputs.builder()
                .plan(plan)
                .declared(assumedPrepared.incomes())
                .run((incomes, carried) -> {
                    var tax = new HouseholdTax(
                            taxEngine,
                            personalTaxCalculator,
                            taxRules,
                            assumedContext.householdTaxFacts(),
                            year -> incomes.splitDividends().in(year, assumedContext.tosiFree()),
                            incomes.arrears().owedAtDeath(),
                            amendedSlips(incomes.years()),
                            estateT3Claim(plan, incomes.years()),
                            HouseholdReturns.RoundPayroll.of(incomes.years()),
                            assumedContext.householdReturnsCache());
                    var payments = householdFlows(
                            plan, incomes, assumedInputs.decisions().addedExpenses());
                    var roundInputs = assumedContext.roundInputs(incomes, carried, ranWith, tax, freezeTerms, payments);
                    var prefixRun = yearRunner.runPrefix(assumedContext.planInputs(), roundInputs, cutYear);
                    lastSnap.set(prefixRun.snapshot());
                    return PaymentRounds.Round.builder()
                            .incomes(incomes)
                            .householdTax(tax)
                            .run(prefixRun.run())
                            .change(RoundChange.NONE)
                            .build();
                })
                .rework((paidCaps, nonEligible) -> paidIncomes.of(
                        basis, paidCaps, nonEligible, assumedPrepared.incomes().years()))
                .build());
        var snap = lastSnap.get();
        if (!settled.unsettled().isEmpty() || snap == null) {
            return null;
        }
        return PreparedPlans.SettledPrefix.builder()
                .snapshot(snap)
                .left(settled.left())
                .build();
    }

    private PreparedPlans.@Nullable SettledPrefix computeFastPrefixSnapshot(
            ProjectionRequest entered, RunInputs inputs, TrustRoundState ranWith, Year cutYear) {
        var assumedInputs = inputs.toBuilder().market(Markets.ASSUMED).build();
        var assumedPrepared = prepared(entered, assumedInputs);
        var assumedContext = ProjectionRun.of(
                entered,
                assumedPrepared,
                assumedInputs,
                ProjectionRun.Support.builder()
                        .capitalPropertyCache(yearRunner.capitalPropertyCache())
                        .corporateCaches(assumedInputs.plans().corporateCaches(yearRunner::corporateCaches))
                        .build());
        var plan = assumedPrepared.basis().plan();
        var given = plan.request();
        var carried = PaymentRounds.Carried.builder()
                .drawLimits(new DrawLimits())
                .elections(new DividendElections())
                .trustDividends(new TrustDividendsPaid(given.getTrusts()))
                .closingPayouts(new ClosingPayouts())
                .firstDeaths(new FirstDeaths())
                .earlierRedemptions(new EarlierRedemptions(EarlierEstates.redeemedHolders(
                        given, plan.events(), plan.timeline().getLastYear())))
                .reassessedAcross(new YearsReassessedAcross())
                .build();
        var incomes = assumedPrepared.incomes();
        var tax = new HouseholdTax(
                taxEngine,
                personalTaxCalculator,
                taxRules,
                assumedContext.householdTaxFacts(),
                year -> incomes.splitDividends().in(year, assumedContext.tosiFree()),
                incomes.arrears().owedAtDeath(),
                amendedSlips(incomes.years()),
                estateT3Claim(plan, incomes.years()),
                HouseholdReturns.RoundPayroll.of(incomes.years()),
                assumedContext.householdReturnsCache());
        var payments = householdFlows(plan, incomes, assumedInputs.decisions().addedExpenses());
        var roundInputs = assumedContext.roundInputs(incomes, carried, ranWith, tax, freezeTerms, payments);
        var snap = yearRunner.prefixSnapshot(assumedContext.planInputs(), roundInputs, cutYear);
        if (snap == null) {
            return null;
        }
        var left = PaymentRounds.Left.builder()
                .paidCaps(new java.util.HashMap<>())
                .ceilings(new java.util.HashMap<>())
                .moves(new java.util.HashMap<>())
                .turning(new HashSet<>())
                .carried(carried)
                .incomes(incomes)
                .build();
        return PreparedPlans.SettledPrefix.builder().snapshot(snap).left(left).build();
    }

    private PaymentRounds.Round yearRound(
            ProjectionRun context,
            PlanIncomes incomes,
            PaymentRounds.Carried carried,
            TrustRoundState ranWith,
            @Nullable Year resumeFrom,
            YearRunner.@Nullable PrefixSnapshot resumeSnapshot) {
        var basis = context.prepared().basis();
        var plan = basis.plan();
        var tax = new HouseholdTax(
                taxEngine,
                personalTaxCalculator,
                taxRules,
                context.householdTaxFacts(),
                year -> incomes.splitDividends().in(year, context.tosiFree()),
                incomes.arrears().owedAtDeath(),
                amendedSlips(incomes.years()),
                estateT3Claim(plan, incomes.years()),
                HouseholdReturns.RoundPayroll.of(incomes.years()),
                context.householdReturnsCache());
        var payments =
                householdFlows(plan, incomes, context.inputs().decisions().addedExpenses());
        var roundInputs = context.roundInputs(incomes, carried, ranWith, tax, freezeTerms, payments);
        if (resumeFrom != null && resumeSnapshot != null) {
            roundInputs = roundInputs.toBuilder()
                    .resumeFrom(resumeFrom)
                    .resumeSnapshot(resumeSnapshot)
                    .build();
        }
        var run = yearRunner.run(context.planInputs(), roundInputs);
        return PaymentRounds.Round.builder()
                .incomes(incomes)
                .householdTax(tax)
                .run(run)
                .change(RoundChange.NONE)
                .build();
    }

    private PlanEstates.Result estatesOf(
            ProjectionRun context, TrustRounds.Settled round, PlanEstates.@Nullable Result before) {
        var basis = context.prepared().basis();
        var plan = basis.plan();
        var given = plan.request();
        var settled = round.payments();
        return estates.of(PlanEstates.Inputs.builder()
                .context(PlanEstates.RunContext.builder()
                        .plan(plan)
                        .run(settled.run())
                        .householdTax(settled.householdTax())
                        .associations(basis.associations())
                        .lifeInsurance(basis.lifeInsurance())
                        .lawChanges(context.inputs().lawChanges())
                        .sharesAtDeathPolicy(context.inputs().estateObjective().sharesAtDeathPolicy())
                        .build())
                .freezes(round.freezes())
                .shareholders(
                        Shareholders.of(given.getTrusts(), given.getCorporations(), plan.events(), settled.atDeaths())
                                .withCosts(round.trusts().distributedCosts()))
                .firstDeathSharesGains(settled.firstDeaths().gains())
                .realEstateGains(context.realEstateGains())
                .incomeYears(settled.incomes().years())
                .before(before)
                .heldRedemptions(settled.earlierRedemptions().held())
                .estateDebtPayoffs(context.prepared().estateDebtPayoffs())
                .build());
    }

    private List<HouseholdFlow.Scheduled> householdFlows(DatedPlan plan, PlanIncomes incomes, List<Expense> added) {
        if (added.isEmpty()) {
            return incomes.householdFlows();
        }
        var budget = EventDates.budget(
                normalizer.added(plan.request(), added),
                plan.events(),
                Years.lastDay(plan.timeline().getLastYear()));
        var extra = new PlanFlows();
        BudgetFlows.builder()
                .plan(plan)
                .years(budgetProjector.project(budget, plan.market(), plan.timeline(), plan.events()))
                .build()
                .addTo(extra);
        return incomes.householdFlowsWith(extra.household());
    }

    private Map<CorporationId, ClosingFreezeClasses> closingFreezeClasses(
            DatedPlan plan, PlanRun run, LawChanges lawChanges, SharesAtDeaths atDeaths) {
        var given = plan.request();
        var events = plan.events();
        var freezes = estates.freezes(plan, run, lawChanges, atDeaths).frozen();
        var shareholders = Shareholders.of(given.getTrusts(), given.getCorporations(), events, atDeaths);
        var result = new LinkedHashMap<CorporationId, ClosingFreezeClasses>();
        for (var c : given.getCorporations()) {
            var closing = events.findClosing(c.getId());
            var frozen = freezes.get(c.getId());
            if (closing.isPresent() && frozen != null && !frozen.year().isAfter(Year.from(closing.get()))) {
                result.put(c.getId(), Freezes.closingClasses(c, frozen, shareholders, events, closing.get()));
            }
        }
        return result;
    }

    /**
     * Dependants who hold shares (directly, in an estate freeze, or as trust beneficiaries): only those dependants need
     * TOSI evaluation.
     */
    static List<Dependant> corporateDependants(ProjectionRequest plan) {
        if (plan.getDependants().isEmpty() || plan.getCorporations().isEmpty()) {
            return List.of();
        }
        var relevant = new java.util.HashSet<PersonId>();
        for (var c : plan.getCorporations()) {
            c.getShareholders().forEach(h -> h.getHolderId().findPerson().ifPresent(relevant::add));
            c.findFreeze()
                    .ifPresent(f -> f.getShareholders()
                            .forEach(h -> h.getHolderId().findPerson().ifPresent(relevant::add)));
        }
        for (var t : plan.getTrusts()) {
            t.getBeneficiaries().forEach(b -> b.getBeneficiaryId().findPerson().ifPresent(relevant::add));
        }
        if (relevant.isEmpty()) {
            return List.of();
        }
        return plan.getDependants().stream()
                .filter(d -> relevant.contains(d.getId()))
                .toList();
    }

    /** By the year each amends, what each year's pays amended of the year before's T4s (IncomeYear.yearBeforeAmended). */
    private static Map<Year, Map<PersonId, IncomeProjector.YearBeforeAmended>> amendedSlips(
            List<IncomeProjector.IncomeYear> years) {
        var amended = new LinkedHashMap<Year, Map<PersonId, IncomeProjector.YearBeforeAmended>>();
        years.forEach(y -> y.yearBeforeAmended()
                .forEach((personId, slips) -> amended.computeIfAbsent(slips.year(), _ -> new LinkedHashMap<>())
                        .put(personId, slips)));
        return amended;
    }

    /** By the year each amends, what each year's pays amended of the year before's T4s (IncomeYear.yearBeforeAmended). */
    private CarryBackBook.EstateT3Claim estateT3Claim(DatedPlan plan, List<IncomeYear> incomeYears) {
        var benefits = new LinkedHashMap<PersonId, IncomeProjector.EstateDeathBenefit>();
        incomeYears.forEach(year -> benefits.putAll(year.deathBenefits()));
        var noDeathBenefit = IncomeProjector.EstateDeathBenefit.builder()
                .amount(Money.ZERO)
                .paidTo(Map.of())
                .build();
        return (deceased, fhsaToEstate, claimedByTheDeceased) -> estates.estateReturnDonationsClaimed(
                plan,
                deceased,
                benefits.getOrDefault(deceased, noDeathBenefit),
                fhsaToEstate,
                plan.charitableGiftsByWill().getOrDefault(deceased, Money.ZERO),
                claimedByTheDeceased);
    }

    /**
     * Each living individual taxpayer shareholder's share weight in {@code corporationId} on {@code day} (looking
     * through corporate parents in the plan), for ITA s. 15(1) / s. 56(2) life insurance premium benefits.
     */
    private static Map<PersonId, BigDecimal> individualShareholderWeights(
            ProjectionRequest plan,
            Shareholders shareholders,
            LifeEvents events,
            CorporationId corporationId,
            LocalDate day) {
        var collector = new ShareholderWeightCollector(plan, shareholders, events, day);
        collector.collect(corporationId, BigDecimal.ONE);
        return collector.weights;
    }

    @RequiredArgsConstructor
    private static final class ShareholderWeightCollector {

        private final ProjectionRequest plan;
        private final Shareholders shareholders;
        private final LifeEvents events;
        private final LocalDate day;
        private final Set<CorporationId> visited = new HashSet<>();
        private final Map<PersonId, BigDecimal> weights = new LinkedHashMap<>();

        private void collect(CorporationId corporationId, BigDecimal scale) {
            if (!visited.add(corporationId)) {
                return;
            }
            var corp = plan.getCorporations().stream()
                    .filter(c -> c.getId().equals(corporationId))
                    .findFirst()
                    .orElse(null);
            if (corp == null) {
                return;
            }
            var holders = shareholders.on(corp, day);
            if (holders.isEmpty()) {
                return;
            }
            BigDecimal totalShares = BigDecimal.ZERO;
            for (var holder : holders) {
                for (var holding : holder.getHoldings()) {
                    totalShares = totalShares.add(holding.getShares());
                }
            }
            boolean byHoldings = totalShares.signum() > 0;
            BigDecimal denom = byHoldings ? totalShares : BigDecimal.valueOf(holders.size());
            Year year = Year.from(day);
            for (var holder : holders) {
                BigDecimal shares;
                if (byHoldings) {
                    shares = BigDecimal.ZERO;
                    for (var holding : holder.getHoldings()) {
                        shares = shares.add(holding.getShares());
                    }
                } else {
                    shares = BigDecimal.ONE;
                }
                if (shares.signum() <= 0) {
                    continue;
                }
                BigDecimal part = scale.multiply(shares).divide(denom, java.math.MathContext.DECIMAL128);
                var person = holder.getHolderId().findPerson();
                if (person.isPresent()
                        && plan.findTaxpayer(person.get()).isPresent()
                        && events.isAlive(person.get(), year)) {
                    weights.merge(person.get(), part, BigDecimal::add);
                    continue;
                }
                var parentCorp = holder.getHolderId().findCorporation();
                if (parentCorp.isPresent()) {
                    collect(parentCorp.get(), part);
                }
            }
        }
    }
}
