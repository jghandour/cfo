package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Comparator.naturalOrder;
import static java.util.Objects.requireNonNull;
import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.common.NominalAndReal;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.projector.CorporateYear;
import com.jagsits.financial.planning.debt.Debt;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.person.Person;
import com.jagsits.financial.planning.property.Property;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

final class ProjectionSummary {

    private ProjectionSummary() {}

    static PlanTotals totals(List<YearProjection> years) {
        var last = years.getLast();
        var closingBalances = new LinkedHashMap<AccountId, Money>();
        last.household()
                .accounts()
                .forEach((id, a) -> closingBalances.put(id, a.nominal().closing()));
        var flows = flowsInAll(years.stream()
                .map(y -> FlowYear.builder()
                        .year(y.year())
                        .nominal(y.nominal().flows())
                        .real(y.real().flows())
                        .build())
                .toList());
        return PlanTotals.builder()
                .firstShortfallYear(flows.firstShortfallYear())
                .closingBalances(NominalAndReal.amounts(closingBalances, last.inflationFactor()))
                .closingContributionRoom(last.household().contributionRoom())
                .nominal(flows.nominal())
                .real(flows.real())
                .dependants(dependantTotals(years))
                .corporations(corporateTotals(years))
                .build();
    }

    private static @Nullable Map<CorporationId, NominalAndReal<CorporateTotals>> corporateTotals(
            List<YearProjection> years) {
        var corpIds = new LinkedHashSet<CorporationId>();
        for (var y : years) {
            corpIds.addAll(y.corporations().keySet());
        }
        if (corpIds.isEmpty()) {
            return null;
        }
        var result = new LinkedHashMap<CorporationId, NominalAndReal<CorporateTotals>>();
        for (var corpId : corpIds) {
            result.put(
                    corpId,
                    NominalAndReal.<CorporateTotals>builder()
                            .nominal(sumCorporation(years, corpId, true))
                            .real(sumCorporation(years, corpId, false))
                            .build());
        }
        return result;
    }

    private static CorporateTotals sumCorporation(List<YearProjection> years, CorporationId corpId, boolean nominal) {
        var totalTax = Money.ZERO;
        var totalDividendsPaid = Money.ZERO;
        @Nullable CorporateYear last = null;
        for (var y : years) {
            var nr = y.corporations().get(corpId);
            if (nr == null) {
                continue;
            }
            var c = nominal ? nr.nominal() : nr.real();
            last = c;
            totalTax = totalTax.plus(c.tax().totalTax());
            totalDividendsPaid = totalDividendsPaid
                    .plus(c.dividendsPaid().toPeople().total())
                    .plus(c.dividendsPaid().toCorporations().total());
            var earlier = c.earlierYear();
            if (earlier != null) {
                totalTax = totalTax.plus(earlier.tax().totalTax());
                totalDividendsPaid = totalDividendsPaid
                        .plus(earlier.dividendsPaid().toPeople().total())
                        .plus(earlier.dividendsPaid().toCorporations().total());
            }
        }
        var closingNetAssets = last != null ? last.netAssets() : Money.ZERO;
        var closingCash = last != null ? last.cash() : Money.ZERO;
        var closingCda = last != null ? last.tax().cda().closing() : Money.ZERO;
        var closingGrip = last != null ? last.tax().grip().closing() : Money.ZERO;
        var closingErdtoh = last != null ? last.tax().eligibleRdtoh().closing() : Money.ZERO;
        var closingNerdtoh = last != null ? last.tax().nonEligibleRdtoh().closing() : Money.ZERO;
        var closingRdtoh = closingErdtoh.plus(closingNerdtoh);
        var closingNotionalTotal = closingCda.plus(closingGrip).plus(closingRdtoh);
        return CorporateTotals.builder()
                .closingNetAssets(closingNetAssets)
                .closingCash(closingCash)
                .totalTax(totalTax)
                .totalDividendsPaid(totalDividendsPaid)
                .closingCda(closingCda)
                .closingGrip(closingGrip)
                .closingRdtoh(closingRdtoh)
                .closingNotionalTotal(closingNotionalTotal)
                .build();
    }

    private static @Nullable Map<PersonId, NominalAndReal<DependantTotals>> dependantTotals(
            List<YearProjection> years) {
        var lastDeps = years.getLast().household().dependants();
        if (lastDeps == null || lastDeps.isEmpty()) {
            return null;
        }
        var result = new LinkedHashMap<PersonId, NominalAndReal<DependantTotals>>();
        for (var entry : lastDeps.entrySet()) {
            var depId = entry.getKey();
            var lastNom = entry.getValue().nominal();
            var lastReal = entry.getValue().real();
            result.put(
                    depId,
                    NominalAndReal.<DependantTotals>builder()
                            .nominal(sumDependant(years, depId, true, lastNom))
                            .real(sumDependant(years, depId, false, lastReal))
                            .build());
        }
        return result;
    }

    private static DependantTotals sumDependant(
            List<YearProjection> years, PersonId depId, boolean nominal, DependantYear last) {
        var deposits = Money.ZERO;
        var withdrawals = Money.ZERO;
        var growth = Money.ZERO;
        var accountIncome = Money.ZERO;
        var dividends = Money.ZERO;
        var trustDistributions = Money.ZERO;
        var income = Money.ZERO;
        var tax = Money.ZERO;
        for (var y : years) {
            var deps = y.household().dependants();
            if (deps == null) {
                continue;
            }
            var nr = deps.get(depId);
            if (nr == null) {
                continue;
            }
            var dy = nominal ? nr.nominal() : nr.real();
            deposits = deposits.plus(dy.deposits());
            withdrawals = withdrawals.plus(dy.withdrawals());
            growth = growth.plus(dy.growth());
            accountIncome = accountIncome.plus(dy.accountIncome());
            dividends = dividends.plus(dy.dividends());
            trustDistributions = trustDistributions.plus(dy.trustDistributions());
            income = income.plus(dy.income());
            tax = tax.plus(dy.tax());
        }
        return DependantTotals.builder()
                .closingCash(last.cash())
                .closingRegistered(last.registered())
                .closingNonRegistered(last.nonRegistered())
                .closing(last.closing())
                .deposits(deposits)
                .withdrawals(withdrawals)
                .growth(growth)
                .accountIncome(accountIncome)
                .dividends(dividends)
                .trustDistributions(trustDistributions)
                .income(income)
                .tax(tax)
                .build();
    }

    /** A year's flows, nominal and real: a projection's from its year's report, a search's from the flows alone. */
    @Builder(toBuilder = true)
    record FlowYear(Year year, FlowAmounts nominal, FlowAmounts real) {

        FlowYear {
            requireNonNull(year);
            requireNonNull(nominal);
            requireNonNull(real);
        }
    }

    /** The plan's flows summed over its years, and the first year one fell short. */
    @Builder(toBuilder = true)
    record FlowsInAll(@Nullable Year firstShortfallYear, FlowAmounts nominal, FlowAmounts real) {

        FlowsInAll {
            requireNonNull(nominal);
            requireNonNull(real);
        }
    }

    static FlowsInAll flowsInAll(List<FlowYear> years) {
        Year firstShortfall = null;
        var nominal = FlowAmounts.NONE;
        var real = FlowAmounts.NONE;
        for (var year : years) {
            if (firstShortfall == null && !year.nominal().shortfall().isZero()) {
                firstShortfall = year.year();
            }
            nominal = nominal.plus(year.nominal());
            real = real.plus(year.real());
        }
        return FlowsInAll.builder()
                .firstShortfallYear(firstShortfall)
                .nominal(nominal)
                .real(real)
                .build();
    }

    /** {@code familyShares}: SharesAtLastDeath's. */
    static List<Milestone> milestones(
            DatedPlan plan, List<YearProjection> years, List<Estate> estates, Money familyShares) {
        var request = plan.request();
        var timeline = plan.timeline();
        var milestones = new ArrayList<Milestone>();
        var first = years.getFirst();
        var taxpayerAccountIds = request.getAccounts().stream()
                .filter(a -> a.findOwnerId().flatMap(request::findTaxpayer).isPresent())
                .map(Account::getId)
                .collect(java.util.stream.Collectors.toSet());
        LocalDate startDate = timeline.startDate();
        var events = plan.events();
        Money household = first.household().accounts().entrySet().stream()
                .filter(e -> taxpayerAccountIds.contains(e.getKey()))
                .map(e -> e.getValue().nominal().opening())
                .collect(Money.summing())
                .plus(request.getCorporations().stream()
                        .flatMap(c -> c.shareholderLoans().stream())
                        .map(Account::getBalance)
                        .collect(Money.summing()))
                .minus(request.getCorporations().stream()
                        .flatMap(c -> c.dueFromShareholders().stream())
                        .map(Account::openingValue)
                        .collect(Money.summing()))
                .minus(request.getDebts().stream()
                        .filter(d -> Corporation.heldBefore(d.findAdvanced().orElse(null), startDate, events))
                        .map(Debt::getBalance)
                        .collect(Money.summing()))
                .minus(request.getTaxpayers().stream()
                        .map(p -> p.getOpening().getTaxOwing())
                        .collect(Money.summing()));
        Money corporations = request.getCorporations().stream()
                .map(c ->
                        c.openingAssets(startDate, events).minus(c.getOpening().lastYearBalance()))
                .collect(Money.summing());
        Money property = request.getProperties().stream()
                .filter(p -> Corporation.heldBefore(p.findAcquired().orElse(null), startDate, events))
                .map(Property::getValue)
                .collect(Money.summing());
        var today = NetWorth.of(household, corporations, property);
        milestones.add(milestone(Milestone.Type.TODAY, timeline.startDate(), plan, today, today));

        LocalDate retired = timeline.people().stream()
                .map(p -> plan.events().getRetirement(p.getId()))
                .max(naturalOrder())
                .orElseThrow();
        Year retirementYear = retired.getMonthValue() >= 7
                ? Year.from(retired)
                : Year.from(retired).minusYears(1);
        years.stream()
                .filter(y -> y.year().equals(retirementYear))
                .findFirst()
                .ifPresent(y -> milestones.add(milestone(
                        Milestone.Type.RETIREMENT,
                        Years.lastDay(y.year()),
                        plan,
                        y.nominal().netWorth(),
                        y.real().netWorth())));
        var last = years.getLast();
        var end = endOfPlan(last, estates, familyShares);
        milestones.add(
                milestone(Milestone.Type.END_OF_PLAN, Years.lastDay(last.year()), plan, end.nominal(), end.real()));
        return milestones;
    }

    /**
     * The net worth at the end of the plan, the last year's: the corporations at what the last estate's shares leave
     * after their tax, less its probate and the tax on its real estate's gain (what a late rework of its returns added
     * is off the household's net worth already), with the family's shares.
     */
    static NominalAndReal<NetWorth> endOfPlan(YearProjection last, List<Estate> estates, Money familyShares) {
        var atLastDeath = estates.stream()
                .filter(e -> Year.from(e.date()).equals(last.year()))
                .toList();
        // What the estate keeps of the CPP death benefit after its own tax joins what the shares leave it.
        Money sharesAfterTax =
                atLastDeath.stream().map(Estate::sharesAndDeathBenefitAfterTax).collect(Money.summing());
        // The last death's probate and its will's gifts to charities are the estate's to pay from all that's left, so
        // they aren't paid in the plan.
        Money probate = atLastDeath.stream()
                .map(e -> e.probate().tax().plus(e.giftsByWill()))
                .collect(Money.summing());
        var factor = last.inflationFactor();
        return NominalAndReal.<NetWorth>builder()
                .nominal(last.nominal()
                        .netWorth()
                        .atLastDeath(
                                sharesAfterTax,
                                probate,
                                last.nominal().flows().realEstateFinalReturnTax(),
                                familyShares))
                .real(last.real()
                        .netWorth()
                        .atLastDeath(
                                sharesAfterTax.deflate(factor),
                                probate.deflate(factor),
                                last.real().flows().realEstateFinalReturnTax(),
                                familyShares.deflate(factor)))
                .build();
    }

    /**
     * Its ages only for those born and alive on its date: at the end, December 31 of the last death's year, not the
     * dead.
     */
    private static Milestone milestone(
            Milestone.Type type, LocalDate date, DatedPlan plan, NetWorth nominal, NetWorth real) {
        var living = new LinkedHashMap<PersonId, Integer>();
        Stream.concat(plan.request().getTaxpayers().stream(), plan.request().getDependants().stream())
                .filter(p -> !p.getBirthDate().isAfter(date)
                        && (p instanceof com.jagsits.financial.planning.person.Dependant d
                                ? d.isAliveAfter(date)
                                : plan.events().isAliveAfter(p.getId(), date)))
                .forEach(p -> living.put(p.getId(), p.ageOn(date)));
        return Milestone.builder()
                .type(type)
                .date(date)
                .ages(living)
                .nominal(nominal)
                .real(real)
                .build();
    }

    static List<ProjectedEvent> events(DatedPlan plan, List<LifeEvent> events) {
        var request = plan.request();
        var people = request.getPeople().stream().collect(toMap(Person::getId, identity()));
        var owners = request.getAccounts().stream().collect(toMap(Account::getId, Account::getOwnerId));
        return events.stream()
                .map(event -> {
                    var ages = new LinkedHashMap<PersonId, Integer>();
                    about(event, owners)
                            .forEach(id -> ages.put(id, getRequired(people, id).ageOn(event.date())));
                    return ProjectedEvent.builder().event(event).ages(ages).build();
                })
                .toList();
    }

    private static List<PersonId> about(LifeEvent event, Map<AccountId, PersonId> owners) {
        return switch (event) {
            case LifeEvent.Retirement e -> List.of(e.personId());
            case LifeEvent.Union e -> List.of(e.first(), e.second());
            case LifeEvent.Separation e -> List.of(e.first(), e.second());
            case LifeEvent.Divorce e -> List.of(e.first(), e.second());
            case LifeEvent.Death e -> List.of(e.personId());
            case LifeEvent.PensionStart e -> List.of(e.personId());
            case LifeEvent.RrifConversion e -> List.of(getRequired(owners, e.accountId()));
            case LifeEvent.LifConversion e -> List.of(getRequired(owners, e.accountId()));
            case LifeEvent.Birth _, LifeEvent.CorporationClosing _, LifeEvent.Sale _, LifeEvent.Purchase _ -> List.of();
        };
    }
}
