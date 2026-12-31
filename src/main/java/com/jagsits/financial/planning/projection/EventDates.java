package com.jagsits.financial.planning.projection;

import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.budget.Budget;
import com.jagsits.financial.planning.budget.Expense;
import com.jagsits.financial.planning.budget.GroupShare;
import com.jagsits.financial.planning.budget.Transfer;
import com.jagsits.financial.planning.business.BusinessIncome;
import com.jagsits.financial.planning.business.RunningCost;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.household.drawdown.Drawdown;
import com.jagsits.financial.planning.household.drawdown.FundingEntry;
import com.jagsits.financial.planning.household.income.Income;
import java.time.LocalDate;
import java.util.Optional;

/**
 * Every start and end made a date (PlanDate) once the calendar is known, and with them gains realized on purpose and a
 * freeze's January 1: what reads them then reads them as it would dates the plan gave. A start the calendar doesn't
 * reach (a corporation that doesn't close) is after the plan's end, so nothing is paid. An end it doesn't reach is the
 * plan's end: an income's and a class dividend's, which always have one; the others stay empty, which means the same.
 * A freeze whose event doesn't happen in the plan is none.
 */
final class EventDates {

    private EventDates() {}

    static ProjectionRequest resolve(ProjectionRequest plan, LifeEvents events, LocalDate planEnd) {
        return plan.withBudget(budget(plan.getBudget(), events, planEnd))
                .withIncomes(plan.getIncomes().stream()
                        .map(i -> income(
                                i,
                                events,
                                planEnd,
                                plan.findDependant(i.getPersonId()).isPresent()))
                        .toList())
                .withAccounts(plan.getAccounts().stream()
                        .map(a -> account(a, events, planEnd))
                        .toList())
                .withBusinesses(plan.getBusinesses().stream()
                        .map(b -> b.withBusinessIncome(businessIncome(b.getBusinessIncome(), events, planEnd))
                                .withRunningCosts(b.getRunningCosts().stream()
                                        .map(r -> runningCost(r, events, planEnd))
                                        .toList()))
                        .toList())
                .withCorporations(plan.getCorporations().stream()
                        .map(c -> c.withAccounts(c.getAccounts().stream()
                                        .map(a -> account(a, events, planEnd))
                                        .toList())
                                .withFreeze(c.findFreeze()
                                        .flatMap(f -> freeze(f, events))
                                        .orElse(null))
                                .withBusinessIncome(
                                        c.getBusinessIncome() == null
                                                ? null
                                                : businessIncome(c.getBusinessIncome(), events, planEnd))
                                .withRunningCosts(c.getRunningCosts().stream()
                                        .map(r -> runningCost(r, events, planEnd))
                                        .toList())
                                .withDividends(c.getDividends().stream()
                                        .map(d -> dividend(d, events, planEnd))
                                        .toList()))
                        .toList())
                .withDrawdown(drawdown(plan.getDrawdown(), events, planEnd));
    }

    private static Drawdown drawdown(Drawdown drawdown, LifeEvents events, LocalDate planEnd) {
        return drawdown.withSources(drawdown.getSources().stream()
                .map(entry -> switch (entry) {
                    case FundingEntry.Account account -> account;
                    case FundingEntry.Debt debt -> debt;
                    case FundingEntry.Dividends dividends ->
                        dividends.withSpan(dividends.getSpan().dated(events, planEnd));
                })
                .toList());
    }

    static Budget budget(Budget budget, LifeEvents events, LocalDate planEnd) {
        return budget.withExpenses(budget.getExpenses().stream()
                        .map(e -> expense(e, events, planEnd))
                        .toList())
                .withGroupShares(budget.getGroupShares().stream()
                        .map(s -> groupShare(s, events, planEnd))
                        .toList())
                .withTransfers(budget.getTransfers().stream()
                        .map(t -> transfer(t, events, planEnd))
                        .toList());
    }

    private static GroupShare groupShare(GroupShare share, LifeEvents events, LocalDate planEnd) {
        var span = share.getSpan().dated(events, planEnd);
        return share.withStarts(span.starts()).withEnds(span.ends());
    }

    private static Expense expense(Expense expense, LifeEvents events, LocalDate planEnd) {
        var span = expense.getSpan().dated(events, planEnd);
        return expense.withStarts(span.starts()).withEnds(span.ends());
    }

    private static Transfer transfer(Transfer transfer, LifeEvents events, LocalDate planEnd) {
        var span = transfer.getSpan().dated(events, planEnd);
        return transfer.withStarts(span.starts()).withEnds(span.ends());
    }

    private static BusinessIncome businessIncome(BusinessIncome income, LifeEvents events, LocalDate planEnd) {
        var span = income.getSpan().dated(events, planEnd);
        return income.withStarts(span.starts()).withEnds(span.ends());
    }

    private static RunningCost runningCost(RunningCost cost, LifeEvents events, LocalDate planEnd) {
        var span = cost.getSpan().dated(events, planEnd);
        return cost.withStarts(span.starts()).withEnds(span.ends());
    }

    private static Corporation.ClassDividend dividend(
            Corporation.ClassDividend dividend, LifeEvents events, LocalDate planEnd) {
        var dated =
                dividend.withStarts(dividend.getSpan().dated(events, planEnd).starts());
        return dated.withEnds(PlanDate.of(dividend.getFrequency()
                .lastDate(
                        dated.getStartDate(),
                        dividend.getSpan().findLastDay(events).orElse(planEnd))));
    }

    private static Income income(Income income, LifeEvents events, LocalDate planEnd, boolean dependant) {
        LocalDate end = dependant && income.findEnds().isEmpty()
                ? planEnd
                : income.getEnds().findLastDay(events).orElse(planEnd);
        return income.toBuilder()
                .starts(income.getSpan().dated(events, planEnd).starts())
                .ends(PlanDate.of(end))
                .build();
    }

    private static Account account(Account account, LifeEvents events, LocalDate planEnd) {
        return account.withGainsToRealizeChanged(
                gains -> gains.withSpan(gains.getSpan().dated(events, planEnd)));
    }

    private static Optional<Corporation.Freeze> freeze(Corporation.Freeze freeze, LifeEvents events) {
        return freeze.getFreezes()
                .findFirstDay(events)
                .map(day -> freeze.withFreezes(
                        PlanDate.of(Corporation.Freeze.effectiveYear(day).atDay(1))));
    }
}
