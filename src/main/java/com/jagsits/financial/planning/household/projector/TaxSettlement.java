package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.FixedPoint;
import com.jagsits.financial.personal.tax.PaymentsDeemed;
import com.jagsits.financial.personal.tax.T1Step6;
import com.jagsits.financial.personal.tax.WorkersBenefitAdvancesPaid;
import com.jagsits.financial.planning.household.projector.YearStep.YearContext;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * The year's tax per person. Each person's balance (tax − withholding − instalments − the CPP and EI overpaid from
 * pay, which the return refunds) is settled on next year's balance-due date, and their net tax owing (tax −
 * withholding) sets next year's instalments. In the projection's last year each person's is settled on December 31
 * instead, refunds before balances owing (so a balance can be paid from a refund), in rounds until there's nothing left
 * to pay (paying it can mean RRSP withdrawals, which add income).
 */
@RequiredArgsConstructor
final class TaxSettlement {

    private static final int ROUNDS = 100;

    private final TaxPaymentSchedule schedule;

    @Builder(toBuilder = true)
    record Settled(Map<PersonId, Money> liability, Money dependantsLiability) {

        Settled {
            liability = Collections.unmodifiableMap(new LinkedHashMap<>(liability));
            requireNonNull(dependantsLiability);
        }
    }

    Settled run(
            YearContext context,
            YearBooks books,
            YearEndTax tax,
            Supplier<Map<PersonId, ReturnAmounts>> returnAmounts,
            LocalDate date) {
        Year year = context.year();
        books.syncDependantIncome();
        var initialReturns = returnAmounts.get();
        var liability = tax.byPerson(year, initialReturns);
        if (!year.equals(context.timeline().getLastYear())) {
            var deemed = tax.paymentsDeemed(year, initialReturns);
            var deducted = new LinkedHashMap<PersonId, Money>();
            var lastNetOwing = new LinkedHashMap<PersonId, Money>();
            var deaths = new LinkedHashMap<PersonId, LocalDate>();
            for (var person : context.timeline().people()) {
                var id = person.getId();
                deducted.put(id, withheldOnTheReturn(context, books, id));
                lastNetOwing.put(id, books.person(id).netTaxOwing());
                deaths.put(id, context.events().getDeath(id));
            }
            var reminders = tax.instalmentReminders(year, initialReturns, deducted, lastNetOwing, deaths);
            for (var person : context.timeline().people()) {
                var id = person.getId();
                var ledger = books.person(id);
                Money owed = getRequired(liability, id);
                var reminder = getRequired(reminders, id);
                if (reminder.netTaxOwing().isPositive()) {
                    books.booked().read(schedule.rulesTablesUsed());
                }
                Money selfEmployedCpp = tax.selfEmployedCppPayable(year, id);
                ledger.settled(
                        step6(context, books, id, owed, getRequired(deemed, id)).balance(),
                        schedule.withSelfEmployedContributions(
                                person.getInstalments(),
                                reminder,
                                getRequired(lastNetOwing, id),
                                selfEmployedCpp,
                                ledger.selfEmployedCppPayable(),
                                getRequired(deaths, id)),
                        reminder.netTaxOwing(),
                        selfEmployedCpp,
                        tax.tablesUsed(year));
            }
            Money dependantsLiability = Money.ZERO;
            var depTaxes = tax.dependantTaxes(year);
            for (var depId : books.dependantIds()) {
                var depTax = depTaxes.get(depId);
                if (depTax == null) {
                    books.person(depId)
                            .settled(Money.ZERO, TaxPaymentSchedule.InstalmentPlan.NONE, Money.ZERO, TablesUsed.NONE);
                } else {
                    dependantsLiability = dependantsLiability.plus(depTax.totalPayable());
                    books.person(depId)
                            .settled(
                                    step6(context, books, depId, depTax.totalPayable(), depTax.paymentsDeemed())
                                            .balance(),
                                    TaxPaymentSchedule.InstalmentPlan.NONE,
                                    Money.ZERO,
                                    tax.tablesUsed(year));
                }
            }
            return Settled.builder()
                    .liability(liability)
                    .dependantsLiability(dependantsLiability)
                    .build();
        }
        var paidBy = new LinkedHashMap<PersonId, Money>();
        var initial = Settled.builder()
                .liability(liability)
                .dependantsLiability(totalDependants(tax.dependantTaxes(year)))
                .build();
        var settled = FixedPoint.run(initial, ROUNDS, latest -> {
            books.syncDependantIncome();
            var current = returnAmounts.get();
            var depTaxes = tax.dependantTaxes(year);
            var parts = unpaid(context, books, latest.liability(), tax.paymentsDeemed(year, current), depTaxes, paidBy);
            books.settle(parts, date, tax.tablesUsed(year));
            parts.forEach((id, part) -> paidBy.merge(id, part, Money::plus));
            if (parts.isEmpty()) {
                return FixedPoint.Round.of(latest, Money.ZERO);
            }
            books.syncDependantIncome();
            return FixedPoint.Round.of(
                    Settled.builder()
                            .liability(tax.byPerson(year, returnAmounts.get()))
                            .dependantsLiability(totalDependants(tax.dependantTaxes(year)))
                            .build(),
                    parts.values().stream().map(Money::abs).collect(Money.summing()));
        });
        var convergence = settled.convergence();
        if (!convergence.settled()) {
            books.warnings().taxNotSettled(convergence);
        }
        context.timeline()
                .people()
                .forEach(p -> books.person(p.getId())
                        .settled(Money.ZERO, TaxPaymentSchedule.InstalmentPlan.NONE, Money.ZERO, TablesUsed.NONE));
        books.dependantIds()
                .forEach(id -> books.person(id)
                        .settled(Money.ZERO, TaxPaymentSchedule.InstalmentPlan.NONE, Money.ZERO, TablesUsed.NONE));
        return settled.value();
    }

    private static Money totalDependants(Map<PersonId, DependantTax> depTaxes) {
        Money total = Money.ZERO;
        for (var depTax : depTaxes.values()) {
            total = total.plus(depTax.totalPayable());
        }
        return total;
    }

    private Map<PersonId, Money> unpaid(
            YearContext context,
            YearBooks books,
            Map<PersonId, Money> liability,
            Map<PersonId, PaymentsDeemed> deemed,
            Map<PersonId, DependantTax> depTaxes,
            Map<PersonId, Money> paidBy) {
        var parts = new LinkedHashMap<PersonId, Money>();
        for (var person : context.timeline().people()) {
            var id = person.getId();
            Money part = step6(context, books, id, getRequired(liability, id), getRequired(deemed, id))
                    .balance()
                    .minus(advanceAfterPlan(context, books, id))
                    .minus(paidBy.getOrDefault(id, Money.ZERO));
            if (!part.isZero()) {
                parts.put(id, part);
            }
        }
        for (var depId : books.dependantIds()) {
            var depTax = depTaxes.get(depId);
            Money balance = depTax == null
                    ? Money.ZERO
                    : step6(context, books, depId, depTax.totalPayable(), depTax.paymentsDeemed())
                            .balance();
            Money part = balance.minus(paidBy.getOrDefault(depId, Money.ZERO));
            if (!part.isZero()) {
                parts.put(depId, part);
            }
        }
        return parts;
    }

    static T1Step6 step6(
            YearContext context, YearBooks books, PersonId id, Money totalPayable, PaymentsDeemed paymentsDeemed) {
        return books.booked().step6(id, totalPayable, withheldOnTheReturn(context, books, id), paymentsDeemed);
    }

    /**
     * Each person's raw Canada workers benefit advance payments for the year (RC210 boxes 10 and 11, ITA s. 122.72).
     */
    static Map<PersonId, WorkersBenefitAdvancesPaid> rawAdvances(YearContext context, YearBooks books) {
        var raw = new LinkedHashMap<PersonId, WorkersBenefitAdvancesPaid>();
        for (var person : context.timeline().people()) {
            var id = person.getId();
            raw.put(id, advancedWorkersBenefit(context, books, id));
        }
        return raw;
    }

    /** What was withheld in the year on account of the person's tax that the year's return claims (line 43700). */
    private static Money withheldOnTheReturn(YearContext context, YearBooks books, PersonId id) {
        return diedBefore(context, id)
                ? Money.ZERO
                : books.booked().withheld(id).plus(books.booked().withheldBeforeStart(id));
    }

    /**
     * What was withheld in the year from what a person who died in an earlier year had earned (a salary owed at the
     * death, paid after it): employment income of the year of death, its tax deducted claimed on line 43700 of that
     * year's final return, or of the rights or things return the income is on (T4011, Deceased persons; T4001, Death of
     * an employee; ITA s. 70(2)). The projection worked that return at that year's end, so it's reassessed now, the
     * credit with the person's next balance; negative, as a balance owed to them is.
     */
    static Map<PersonId, Money> creditedOnTheDeathsReturn(YearContext context, YearBooks books) {
        var credited = new LinkedHashMap<PersonId, Money>();
        for (var person : context.timeline().people()) {
            var id = person.getId();
            Money withheld = books.booked().withheld(id);
            if (diedBefore(context, id) && withheld.isPositive()) {
                credited.put(id, withheld.negate());
            }
        }
        return credited;
    }

    private static boolean diedBefore(YearContext context, PersonId id) {
        return context.events()
                .findDeath(id)
                .map(d -> Year.from(d).isBefore(context.year()))
                .orElse(false);
    }

    /**
     * RC210 boxes 10 and 11: the year's raw Canada workers benefit advances (ITA s. 122.72(1), (4)), the next January's
     * among them, before ITA s. 117(2.1)'s cap on T1 line 41500.
     */
    private static WorkersBenefitAdvancesPaid advancedWorkersBenefit(
            YearContext context, YearBooks books, PersonId id) {
        return WorkersBenefitAdvanceSchedule.advances(
                        books.baseYearIncomes(),
                        id,
                        context.year(),
                        context.events().getDeath(id))
                .paid();
    }

    /**
     * In the projection's last year, settled on December 31, the next January's advance: on line 41500, but paid after
     * the plan, so cash it never sees, and the balance settled nets it (what the return refunds then includes it).
     */
    static Money advanceAfterPlan(YearContext context, YearBooks books, PersonId id) {
        Year year = context.year();
        if (!year.equals(context.timeline().getLastYear())) {
            return Money.ZERO;
        }
        return WorkersBenefitAdvanceSchedule.advances(
                        books.baseYearIncomes(), id, year, context.events().getDeath(id))
                .paidIn(year.plusYears(1).atMonth(Month.JANUARY));
    }
}
