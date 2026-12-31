package com.jagsits.financial.planning.projection;

import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.payroll.PayPeriodRequest;
import com.jagsits.financial.payroll.PayrollRequest;
import com.jagsits.financial.personal.benefit.cpp.CppRules;
import com.jagsits.financial.planning.business.PayrollYearRequests;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.household.income.CppElection;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.income.IncomeProjector;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The plan as the payroll page's request (Fill from plan). Not {@code planning.household.income.PayrollRequests}, the
 * projection's own: it reads the corporation model, which the household side can't see.
 */
final class PayrollRequests {

    private PayrollRequests() {}

    /**
     * The person's year of pay as their employer's payroll: their first recurring salary of a fixed amount's on each of
     * its pay dates in the plan's first year, those before the plan's start among them (Income Tax Regulations s.
     * 106(1): the year's pays are the employer's whole year's; undated, the frequency's pays; one of nothing without a
     * salary), their name, birth date, its province of employment (where they live, for none) and CPP election (its
     * month in the year it's made, stopped from the next), and the plan's inflation; a plan corporation paying it, how
     * it remits (its remittances of the two years before the plan, its opt-in to quarterly remitting, its election
     * under Income Tax Regulations s. 108(1.11)) and the two years before the plan as years subject to its payroll tax,
     * as the projection takes them (CorporatePayrolls: an employer in the plan's first year is past its first two).
     */
    static PayrollRequest pageRequest(
            Taxpayer person, DatedPlan dated, CppRules rules, IncomeProjector.ExcludedEmployment excluded) {
        var plan = dated.request();
        Year year = Year.from(plan.getStartDate());
        var elected = CppElection.findMade(person, dated.events(), rules);
        var pay = PayrollYearRequests.pay(year, person.getBirthDate(), elected.orElse(null))
                .province(person.provinceIn(year))
                .inflationRate(plan.getAssumptions().getInflationRate())
                .grossPay(Money.ZERO);
        var pays = new ArrayList<PayPeriodRequest>();
        fixedSalaries(person, plan)
                .findFirst()
                .ifPresent(salary -> salary.getAmount().findValue().ifPresent(gross -> {
                    pay.grossPay(gross)
                            .frequency(salary.getFrequency())
                            .province(salary.findProvinceOfEmployment().orElseGet(() -> person.provinceIn(year)));
                    var dates = payDates(salary, year);
                    if (dates.isEmpty()) {
                        pays.addAll(Collections.nCopies(
                                salary.getFrequency().getPaymentsPerYear(),
                                pay.eiExempt(eiExempt(salary, person, plan.getStartDate(), excluded))
                                        .build()));
                    } else {
                        dates.forEach(date -> pays.add(pay.payDate(date)
                                .eiExempt(eiExempt(salary, person, date, excluded))
                                .build()));
                    }
                }));
        if (pays.isEmpty()) {
            pays.add(pay.build());
        }
        return PayrollYearRequests.year(List.of(PayrollRequest.Employee.builder()
                        .name(person.getName())
                        .pays(pays)
                        .build()))
                .toBuilder()
                .remitting(fixedSalaries(person, plan)
                        .findFirst()
                        .flatMap(Income::findPayerId)
                        .flatMap(plan::findCorporation)
                        .map(corporation -> remitting(corporation, year))
                        .orElseGet(() -> PayrollRequest.Remitting.builder().build()))
                .payrollTax(PayrollRequest.PayrollTaxFacts.builder()
                        .yearsSubjectToTax(fixedSalaries(person, plan)
                                .findFirst()
                                .flatMap(Income::findPayerId)
                                .flatMap(plan::findCorporation)
                                .map(corporation -> Set.copyOf(corporation
                                        .getPayrollTaxBefore()
                                        .findYearsSubjectToTax()
                                        .orElse(List.of(year.minusYears(2), year.minusYears(1)))))
                                .orElse(Set.of()))
                        .priorYearRemuneration(fixedSalaries(person, plan)
                                .findFirst()
                                .flatMap(Income::findPayerId)
                                .flatMap(plan::findCorporation)
                                .flatMap(corporation ->
                                        corporation.getPayrollTaxBefore().findRemuneration())
                                .orElse(null))
                        .groups(fixedSalaries(person, plan)
                                .findFirst()
                                .flatMap(salary -> groupRemuneration(salary, plan, year))
                                .map(group -> PayrollRequest.AssociatedGroup.builder()
                                        .remuneration(group)
                                        .build())
                                .stream()
                                .toList())
                        .build())
                .build();
    }

    /**
     * As the projection's pays have it: ticked, or its payer a plan corporation whose employment of the person EI Act s.
     * 5(2)(b) or (i) excludes on the day.
     */
    private static boolean eiExempt(
            Income salary, Taxpayer person, LocalDate day, IncomeProjector.ExcludedEmployment excluded) {
        return salary.eiExempt()
                || salary.findPayerId()
                        .filter(payer -> excluded.excluded(person.getId(), payer, day, salary.deemedAtArmsLength()))
                        .isPresent();
    }

    /** The plan's first year's: its two years before are the corporation's opening figures. */
    private static PayrollRequest.Remitting remitting(Corporation corporation, Year start) {
        var before = corporation.getRemittedBefore().byYear(start);
        return PayrollRequest.Remitting.builder()
                .secondYearBefore(before.get(start.minusYears(2)))
                .firstYearBefore(before.get(start.minusYears(1)))
                .remitsQuarterly(corporation.isQuarterlyRemitter())
                .precedingYearElection(corporation.isPrecedingYearElection())
                .build();
    }

    /**
     * When the salary's payer is in an associated group: the fixed salaries every corporation in the group pays from
     * in the plan's first year: a lower bound of the group's remuneration (the province's employer health tax), without
     * bonuses, salaries set by a target or the group's other employees, which the page's hint and help say.
     */
    private static Optional<Money> groupRemuneration(Income salary, ProjectionRequest plan, Year year) {
        var group = salary.findPayerId()
                .flatMap(plan::findCorporation)
                .flatMap(c -> Optional.ofNullable(c.getAssociatedGroup()));
        if (group.isEmpty()) {
            return Optional.empty();
        }
        var members = plan.getCorporations().stream()
                .filter(c -> group.get().equals(c.getAssociatedGroup()))
                .map(Corporation::getId)
                .collect(toSet());
        return Optional.of(plan.getIncomes().stream()
                .filter(i -> i.getType() == Income.Type.SALARY
                        && i.getFrequency().isRecurring()
                        && i.findPayerId().filter(members::contains).isPresent())
                .map(i -> i.getAmount()
                        .findValue()
                        .orElse(Money.ZERO)
                        .times(payDates(i, year).size()))
                .collect(Money.summing()));
    }

    /** The salary's pay dates in the year, to its end where it's dated: none for a salary with no dated start. */
    private static List<LocalDate> payDates(Income salary, Year year) {
        LocalDate yearEnd = year.atDay(year.length());
        LocalDate last = salary.findEnds()
                .flatMap(PlanDate::findDate)
                .filter(end -> end.isBefore(yearEnd))
                .orElse(yearEnd);
        return salary.findStarts()
                .flatMap(PlanDate::findDate)
                .map(first -> salary.getFrequency()
                        .paymentDates(first)
                        .takeWhile(date -> !date.isAfter(last))
                        .filter(date -> Year.from(date).equals(year))
                        .toList())
                .orElse(List.of());
    }

    static Stream<Income> fixedSalaries(Taxpayer person, ProjectionRequest plan) {
        return plan.getIncomes().stream()
                .filter(i -> i.getPersonId().equals(person.getId())
                        && i.getType() == Income.Type.SALARY
                        && i.findBonusToId().isEmpty()
                        && i.getFrequency().isRecurring()
                        && i.getAmount().findValue().isPresent());
    }
}
