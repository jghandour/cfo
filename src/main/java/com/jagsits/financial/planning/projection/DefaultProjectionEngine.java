package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.account.RespAccount;
import com.jagsits.financial.planning.common.NominalAndReal;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.household.income.IncomePayment;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import com.jagsits.financial.planning.household.projector.AccountSimulation.AccountsYear;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.shareholder.Tosi;
import jakarta.validation.Validator;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
class DefaultProjectionEngine implements ProjectionEngine {

    private final PlanNormalizer normalizer;
    private final PlanProjection projection;
    private final Tosi tosi;
    private final String engineVersion;

    @Override
    public void validate(ProjectionRequest plan) {
        normalizer.validate(plan);
    }

    @Override
    public Validator validator(@Nullable ProjectionRequest plan) {
        return normalizer.validator(plan);
    }

    @Override
    public ProjectionResponse project(ProjectionRequest request, RunInputs inputs, boolean explain) {
        var projected = projection.projected(request, inputs);
        var plan = projected.plan();
        var timeline = plan.timeline();
        var events = plan.events();
        var freezes = projected.freezes();
        var years = timeline.years()
                .map(year -> YearResults.of(plan, projected.inputs(year, explain)))
                .toList();
        var indexes = years.stream().collect(toMap(YearProjection::year, YearProjection::inflationFactor));
        var estates = projected.estates();
        var totals = ProjectionSummary.totals(years);
        var allWarnings = Arrays.stream(WarningSource.values())
                .flatMap(source -> warnings(source, projected))
                .map(w -> within(w, timeline))
                .map(w -> NominalAndReal.of(w, getRequired(indexes, requireNonNull(w.year()))))
                .toList();
        var reserveAccountIds = reserveAccountIds(plan.request());
        var lowestReserveNominal = years.stream()
                .map(y -> taxpayerReserveNominal(y, reserveAccountIds))
                .reduce(Money::min)
                .orElse(Money.ZERO);
        var lowestReserveReal = years.stream()
                .map(y -> taxpayerReserveNominal(y, reserveAccountIds).deflate(y.inflationFactor()))
                .reduce(Money::min)
                .orElse(Money.ZERO);
        Year firstFailureYear = firstFailureYear(projected, years, totals.firstShortfallYear(), allWarnings);
        return ProjectionResponse.builder()
                .engine(Engine.of(
                        engineVersion,
                        projection.tablesUsed(inputs.decisions().decided(request), projected, taxTables(years))))
                .summary(ProjectionResponse.Summary.builder()
                        .startDate(timeline.startDate())
                        .retirementStartDate(timeline.getRetirementStartDate())
                        .cashFlowAccountId(
                                CashAccount.getCashFlowAccount(plan.request().getAccounts())
                                        .getId())
                        .lastYear(timeline.getLastYear())
                        .milestones(ProjectionSummary.milestones(plan, years, estates, projected.familyShares()))
                        .events(ProjectionSummary.events(
                                plan, events.between(timeline.startDate(), Years.lastDay(timeline.getLastYear()))))
                        .estates(estates.stream()
                                .map(e -> NominalAndReal.of(e, getRequired(indexes, Year.from(e.date()))))
                                .toList())
                        .freezes(freezes.frozen().entrySet().stream()
                                .map(e -> NominalAndReal.of(
                                        EstateFreezeOutcome.of(e.getKey(), e.getValue()),
                                        getRequired(indexes, timeline.getLastYear())))
                                .toList())
                        .totals(totals)
                        .firstFailureYear(firstFailureYear)
                        .lowestReserve(NominalAndReal.<Money>builder()
                                .nominal(lowestReserveNominal)
                                .real(lowestReserveReal)
                                .build())
                        .build())
                .years(years)
                .warnings(allWarnings)
                .build();
    }

    private static List<com.jagsits.financial.common.id.AccountId> reserveAccountIds(ProjectionRequest plan) {
        return plan.getAccounts().stream()
                .filter(a -> !a.taxedOnWithdrawal()
                        && !(a instanceof RespAccount)
                        && a.findOwnerId().flatMap(plan::findTaxpayer).isPresent())
                .map(Account::getId)
                .toList();
    }

    private static Money taxpayerReserveNominal(
            YearProjection year, List<com.jagsits.financial.common.id.AccountId> reserveAccountIds) {
        var accounts = year.household().accounts();
        return reserveAccountIds.stream()
                .filter(accounts::containsKey)
                .map(id -> getRequired(accounts, id).nominal().closing())
                .reduce(Money.ZERO, Money::plus);
    }

    private static @Nullable Year firstFailureYear(
            ProjectedPlan projected,
            List<YearProjection> years,
            @Nullable Year firstHouseholdShortfall,
            List<NominalAndReal<Warning>> warnings) {
        Year firstCorporateShortfall = years.stream()
                .filter(y -> y.corporations().values().stream().anyMatch(nr -> hasShortfall(nr.nominal()))
                        || projected
                                .unpaidIncomes()
                                .findFirstSalaryYear()
                                .filter(y.year()::equals)
                                .isPresent())
                .map(YearProjection::year)
                .findFirst()
                .orElse(null);
        Year firstApproximate = warnings.stream()
                .map(NominalAndReal::nominal)
                .filter(Solver::leavesBooksApproximate)
                .map(Warning::year)
                .filter(Objects::nonNull)
                .min(Comparator.naturalOrder())
                .orElse(null);
        return Stream.of(firstHouseholdShortfall, firstCorporateShortfall, firstApproximate)
                .filter(Objects::nonNull)
                .min(Comparator.naturalOrder())
                .orElse(null);
    }

    private static boolean hasShortfall(com.jagsits.financial.planning.corporation.projector.CorporateYear row) {
        for (var cur = row; cur != null; cur = cur.earlierYear()) {
            if (!cur.shortfall().isZero()) {
                return true;
            }
        }
        return false;
    }

    /** Where a projection's warnings come from, in the order its response lists them. */
    private enum WarningSource {
        ADDED,
        ACCOUNTS,
        CORPORATIONS,
        UNPAID_INCOMES,
        DIVIDEND_ELECTIONS,
        UNSETTLED_PAYMENTS,
        TOSI,
        POOL_TOSI,
        NEVER_PAID,
        PAYOUTS,
        TRUSTS,
        HOUSEHOLD_TAX,
        SHARES_AT_DEATH,
        ESTATES,
        FREEZES,
        CONVERSIONS,
        BENEFICIARY_WOUND_UP;

        /**
         * The sources a solver's warning ({@link Solver#notSettled}) comes from, what a search reads of the warnings (a
         * plan whose books are approximate isn't feasible), in the outcome's order: the others' aren't worked out for it.
         */
        static final List<WarningSource> SOLVERS =
                List.of(ACCOUNTS, CORPORATIONS, UNSETTLED_PAYMENTS, TRUSTS, HOUSEHOLD_TAX, SHARES_AT_DEATH, ESTATES);
    }

    private Stream<Warning> warnings(WarningSource source, ProjectedPlan projected) {
        var plan = projected.plan();
        var request = plan.request();
        var run = projected.run();
        return switch (source) {
            case ADDED -> plan.normalized().added().stream();
            case ACCOUNTS -> run.accounts().stream().flatMap(y -> y.warnings().stream());
            case CORPORATIONS -> run.corporations().stream().flatMap(y -> y.warnings().stream());
            case UNPAID_INCOMES -> projected.unpaidIncomes().warnings(request::getCorporation).stream();
            case DIVIDEND_ELECTIONS -> projected.dividendElections().stream();
            case UNSETTLED_PAYMENTS -> projected.unsettledPayments().stream();
            case TOSI ->
                tosi
                        .warnings(
                                request.getIncomes(),
                                projected.tosiFree(),
                                projected.incomeYears(),
                                id -> request.getTaxpayer(id).displayName(),
                                id -> request.getCorporation(id).displayName())
                        .stream();
            case POOL_TOSI -> poolTosiWarnings(run, projected.tosiFree(), request).stream();
            case NEVER_PAID ->
                neverPaid(request, projected.incomeYears(), plan.timeline().startDate()).stream();
            case PAYOUTS -> projected.payouts().warnings().stream();
            case TRUSTS -> projected.trusts().stream().flatMap(t -> t.warnings().stream());
            case HOUSEHOLD_TAX -> projected.householdTax().warnings().stream();
            case SHARES_AT_DEATH ->
                Stream.concat(Stream.of(projected.shares()), projected.earlierShares().values().stream())
                        .flatMap(shares -> shares.unsettled().stream());
            case ESTATES ->
                projected.estates().stream()
                        .map(Estate::estateReturn)
                        .filter(Objects::nonNull)
                        .flatMap(t3 -> t3.warnings().stream());
            case FREEZES -> projected.freezes().warnings().stream();
            case CONVERSIONS -> PlanEvents.conversionWarnings(request, plan.events()).stream();
            case BENEFICIARY_WOUND_UP ->
                EarlierEstates.beneficiaryWoundUp(projected.lifeInsurance().events(), request, plan.events()).stream();
        };
    }

    private static Warning within(Warning warning, Timeline timeline) {
        Year warned = requireNonNull(warning.year());
        Year year = warned.isBefore(timeline.getStartYear())
                ? timeline.getStartYear()
                : warned.isAfter(timeline.getLastYear()) ? timeline.getLastYear() : warned;
        return year.equals(warned) ? warning : warning.toBuilder().year(year).build();
    }

    /**
     * An income starting in the plan that pays nothing in it: its start falls after its end (a salary's is its earner's
     * retirement unless it says otherwise) or its earner's death. One dated before the plan is a record of what was
     * paid (an earlier pay that counts for RRSP room), not a slip.
     */
    private static List<Warning> neverPaid(ProjectionRequest plan, List<IncomeYear> incomeYears, LocalDate startDate) {
        var paid = incomeYears.stream()
                .flatMap(y -> y.payments().stream())
                .map(IncomePayment::findIncomeId)
                .flatMap(Optional::stream)
                .collect(toSet());
        return plan.getIncomes().stream()
                .filter(i -> !paid.contains(i.getId()) && !i.getStartDate().isBefore(startDate))
                .map(i -> Warning.builder()
                        .year(Year.from(i.getStartDate()))
                        .code("INCOME_NEVER_PAID")
                        .about(List.of(i.getId(), i.getPersonId()))
                        .message(String.format(
                                "%s pays nothing: it starts after its end (a salary ends at"
                                        + " retirement unless it says otherwise) or its earner's death.",
                                i.displayName()))
                        .build())
                .toList();
    }

    private static List<Warning> poolTosiWarnings(
            PlanRun run, Map<CorporationId, TosiFree> tosiFree, ProjectionRequest plan) {
        var warned = new HashMap<PersonId, Set<CorporationId>>();
        var warnings = new ArrayList<Warning>();
        for (var year : run.accounts()) {
            for (var income : year.incomes()) {
                var payer = income.findPayerId();
                if (payer.isEmpty()
                        || income.findIncomeId().isPresent()
                        || income.character()
                                .findDividendType()
                                .filter(type -> type != DividendType.CAPITAL)
                                .isEmpty()
                        || getRequired(tosiFree, payer.get()).isFree(income.personId(), income.date())
                        || !warned.computeIfAbsent(income.personId(), _ -> new HashSet<>())
                                .add(payer.get())) {
                    continue;
                }
                warnings.add(tosiWarning(year.year(), income.personId(), payer.get(), income.gross(), plan));
            }
        }
        return warnings;
    }

    private static Warning tosiWarning(
            Year year, PersonId personId, CorporationId payerId, Money amount, ProjectionRequest plan) {
        return Warning.builder()
                .year(year)
                .code("TOSI")
                .about(List.of(personId, payerId))
                .amount(amount)
                .message(String.format(
                        "%s's dividends from %s are split income (TOSI): no exclusion applies, so "
                                + "they're taxed at the top rate with only the dividend tax credit.",
                        plan.getPerson(personId).displayName(),
                        plan.getCorporation(payerId).displayName()))
                .build();
    }

    @Override
    public ProjectionOutcome outcome(ProjectionRequest request, RunInputs inputs) {
        var projected = projection.projected(request, inputs);
        var plan = projected.plan();
        var timeline = plan.timeline();
        var run = projected.run();
        var reserveAccounts = plan.request().getAccounts().stream()
                .filter(a -> !a.taxedOnWithdrawal()
                        && !(a instanceof RespAccount)
                        && a.findOwnerId().flatMap(plan.request()::findTaxpayer).isPresent())
                .map(Account::getId)
                .toList();
        var closings = run.accounts().stream().collect(toMap(AccountsYear::year, AccountsYear::accounts));
        var reserves = new ArrayList<Money>();
        Year firstCorporateShortfall = null;
        var flowYears = new ArrayList<ProjectionSummary.FlowYear>();
        var taxTables = new ArrayList<TablesUsed>();
        for (Year year : timeline.years().toList()) {
            var yearInputs = projected.inputs(year, false);
            var yearFlows = YearResults.flows(plan, yearInputs);
            var flows = yearFlows.amounts();
            if (firstCorporateShortfall == null
                    && (yearInputs
                                    .corporations()
                                    .allRows()
                                    .anyMatch(c -> !c.shortfall().isZero())
                            || projected
                                    .unpaidIncomes()
                                    .findFirstSalaryYear()
                                    .filter(year::equals)
                                    .isPresent())) {
                firstCorporateShortfall = year;
            }
            flowYears.add(ProjectionSummary.FlowYear.builder()
                    .year(year)
                    .nominal(flows)
                    .real(flows.deflate(yearInputs.budget().inflationFactor()))
                    .build());
            taxTables.add(yearFlows.tables());
            var accounts = closings.getOrDefault(year, Map.of());
            reserves.add(reserveAccounts.stream()
                    .filter(accounts::containsKey)
                    .map(id -> getRequired(accounts, id).closing())
                    .reduce(Money.ZERO, Money::plus)
                    .deflate(yearInputs.budget().inflationFactor()));
        }
        var flows = ProjectionSummary.flowsInAll(flowYears);
        var last = YearResults.of(plan, projected.inputs(timeline.getLastYear(), false));
        return ProjectionOutcome.builder()
                .startYear(timeline.getStartYear())
                .lastYear(timeline.getLastYear())
                .firstShortfallYear(flows.firstShortfallYear())
                .firstCorporateShortfallYear(firstCorporateShortfall)
                .unsettled(WarningSource.SOLVERS.stream()
                        .flatMap(source -> warnings(source, projected))
                        .filter(Solver::isNotSettled)
                        .toList())
                .end(ProjectionSummary.endOfPlan(last, projected.estates(), projected.familyShares()))
                .totals(NominalAndReal.<FlowAmounts>builder()
                        .nominal(flows.nominal())
                        .real(flows.real())
                        .build())
                .retired(timeline.getRetiredDate())
                .daysToRetirement(timeline.daysToRetirement())
                .lowestReserve(reserves.stream().reduce(Money::min).orElseThrow())
                .tables(projection.tablesUsed(
                        inputs.decisions().decided(request),
                        projected,
                        taxTables.stream().collect(TablesUsed.summing())))
                .build();
    }

    @Override
    public PlanCalendar calendar(ProjectionRequest request, RunInputs inputs) {
        var dated = projection.dated(request, inputs);
        return PlanCalendar.builder()
                .startDate(dated.timeline().startDate())
                .lastYear(dated.timeline().getLastYear())
                .events(dated.events())
                .normalized(dated.normalized().value())
                .build();
    }

    private static TablesUsed taxTables(List<YearProjection> years) {
        return Stream.of(
                        years.stream()
                                .flatMap(y -> y.household().taxes().values().stream())
                                .map(tax -> tax.nominal().tables()),
                        years.stream()
                                .flatMap(y -> Optional.ofNullable(y.household().dependantTaxes()).stream())
                                .flatMap(m -> m.values().stream())
                                .map(tax -> tax.nominal().tables()),
                        years.stream()
                                .flatMap(y -> y.household().contributionRoom().values().stream())
                                .map(room -> room.nominal().tables()))
                .flatMap(s -> s)
                .collect(TablesUsed.summing());
    }
}
