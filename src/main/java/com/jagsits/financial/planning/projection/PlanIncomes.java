package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.payroll.PayrollRequest;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import com.jagsits.financial.planning.household.income.PersonIncome;
import com.jagsits.financial.planning.household.projector.Earnings;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lombok.Builder;

/**
 * A run's incomes. Public as {@link PaidIncomes}' answer, which a proxy of the bean (the counts' test) must reach.
 *
 * @param splitDividends the fixed dividend incomes from plan corporations each person receives in a TOSI year, by the
 *                       year's TOSI as the run knows it (a frozen corporation's decided as the year starts)
 */
@Builder(toBuilder = true)
public record PlanIncomes(
        List<IncomeYear> years,
        List<HouseholdFlow.Scheduled> householdFlows,
        int budgetFlows,
        List<CorporateFlow.Scheduled> corporateFlows,
        FixedSplitIncome splitDividends,
        SalaryArrears arrears) {

    public PlanIncomes {
        years = List.copyOf(years);
        householdFlows = List.copyOf(householdFlows);
        corporateFlows = List.copyOf(corporateFlows);
        requireNonNull(splitDividends);
        requireNonNull(arrears);
    }

    @FunctionalInterface
    interface FixedSplitIncome {
        Map<PersonId, SplitDividends> in(Year year, Map<CorporationId, TosiFree> free);
    }

    /**
     * The household flows with a budget's payments added after the budget's own, as they'd be in it: a day's bills are
     * paid in the same groups.
     */
    List<HouseholdFlow.Scheduled> householdFlowsWith(List<HouseholdFlow.Scheduled> budget) {
        if (budget.isEmpty()) {
            return householdFlows;
        }
        var flows = new ArrayList<HouseholdFlow.Scheduled>(householdFlows.size() + budget.size());
        flows.addAll(householdFlows.subList(0, budgetFlows));
        flows.addAll(budget);
        flows.addAll(householdFlows.subList(budgetFlows, householdFlows.size()));
        return flows;
    }

    /** Each year's plan corporations' years of payroll of the salaries they pay. */
    Map<Year, Map<CorporationId, PayrollRequest>> payrolls() {
        var payrolls = new LinkedHashMap<Year, Map<CorporationId, PayrollRequest>>();
        years.forEach(y -> payrolls.put(y.year(), y.payrolls()));
        return payrolls;
    }

    /** @param incomes the plan's incomes, whose dividends before the start name their payers */
    Earnings earnings(List<Income> incomes, DependantIncomes dependantIncomes) {
        var earnedByYear = new LinkedHashMap<Year, Map<PersonId, Money>>();
        var cppDisability = new LinkedHashMap<Year, Map<PersonId, Money>>();
        var pensionAdjustment = new LinkedHashMap<Year, Map<PersonId, Money>>();
        var paidBeforeStart = new LinkedHashMap<Year, List<HouseholdFlow.Income>>();
        var depEarned = dependantIncomes.earnedIncomeByYear();
        years.forEach(y -> {
            var earned = new LinkedHashMap<>(mapValues(y.byPerson(), PersonIncome::earnedIncome));
            depEarned.getOrDefault(y.year(), Map.of()).forEach((id, amt) -> earned.merge(id, amt, Money::plus));
            earnedByYear.put(y.year(), earned);
            cppDisability.put(y.year(), mapValues(y.byPerson(), PersonIncome::cppDisability));
            pensionAdjustment.put(y.year(), mapValues(y.byPerson(), PersonIncome::pensionAdjustment));
            if (!y.paidBeforeStart().isEmpty()) {
                paidBeforeStart.put(y.year(), IncomeFlows.paidBeforeStart(incomes, y));
            }
        });
        return Earnings.builder()
                .earned(earnedByYear)
                .cppDisability(cppDisability)
                .pensionAdjustment(pensionAdjustment)
                .paidBeforeStart(paidBeforeStart)
                .build();
    }

    private static <K, V, R> Map<K, R> mapValues(Map<K, V> map, Function<V, R> value) {
        var result = new LinkedHashMap<K, R>();
        map.forEach((k, v) -> result.put(k, value.apply(v)));
        return result;
    }
}
