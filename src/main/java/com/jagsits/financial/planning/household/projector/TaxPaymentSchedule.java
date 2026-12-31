package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.tax.InstalmentDay;
import com.jagsits.financial.personal.tax.InstalmentReminder;
import com.jagsits.financial.personal.tax.Instalments;
import com.jagsits.financial.personal.tax.PersonalTaxEngine;
import com.jagsits.financial.personal.tax.TaxPayments;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.InstalmentMethod;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * When personal tax is paid, as CRA collects it (reference/tax/personal/payments.json): last year's balance or refund
 * on the balance-due date, and quarterly instalments when last year's net tax owing called for them.
 */
@RequiredArgsConstructor
public final class TaxPaymentSchedule {

    private final PersonalTaxEngine engine;
    private final TaxPayments rules;

    TablesUsed rulesTablesUsed() {
        return rules.tablesUsed();
    }

    /**
     * The first year's instalments, by the person's method, from the reminder last year's notice brings (the opening's
     * figures).
     */
    InstalmentPlan opening(Taxpayer person, Year lastYear, InstalmentReminder.Facts facts) {
        if (person.getInstalments() == InstalmentMethod.NONE) {
            return InstalmentPlan.NONE;
        }
        return of(person.getInstalments(), engine.instalmentReminder(lastYear, facts));
    }

    /** Next year's instalments by a taxpayer's method, from the year's reminder (where it's sent, AUTO's). */
    static InstalmentPlan of(InstalmentMethod method, InstalmentReminder reminder) {
        return of(method, reminder.sent(), reminder.instalments());
    }

    /**
     * Next year's instalments including CPP contributions on self-employment earnings (CPP Act s. 33(1), (3)) whenever
     * tax instalments apply and contributions exceed s. 33(1)'s threshold.
     */
    InstalmentPlan withSelfEmployedContributions(
            InstalmentMethod method,
            InstalmentReminder reminder,
            Money netTaxOwingLastYear,
            Money selfEmployedCpp,
            Money selfEmployedCppLastYear,
            LocalDate dateOfDeath) {
        var base = of(method, reminder);
        if (method == InstalmentMethod.NONE
                || (!selfEmployedCpp.isPositive() && !selfEmployedCppLastYear.isPositive())
                || (method == InstalmentMethod.AUTO && !reminder.sent())) {
            return base;
        }
        var cppDue = rules.instalments(
                reminder.year(),
                Instalments.Facts.builder()
                        .netTaxOwing(rules.instalmentThreshold().plus(Money.of(1)))
                        .lastYearNetTaxOwing(reminder.netTaxOwing())
                        .yearBeforeNetTaxOwing(netTaxOwingLastYear)
                        .contributions(selfEmployedCpp.max(selfEmployedCppLastYear))
                        .contributionsLastYear(selfEmployedCpp)
                        .contributionsYearBefore(selfEmployedCppLastYear)
                        .dateOfDeath(dateOfDeath)
                        .build());
        if (!cppDue.selfEmployedContributionsByInstalments()
                || cppDue.instalments().isEmpty()) {
            return base;
        }
        var byDate = new java.util.LinkedHashMap<LocalDate, Money>();
        base.instalments().forEach(d -> byDate.merge(d.paymentDate(), d.amount(), Money::plus));
        for (var i : cppDue.instalments()) {
            Money added = method == InstalmentMethod.AUTO
                    ? i.contributions().reminders()
                    : i.contributions().priorYear();
            if (added.isPositive()) {
                byDate.merge(i.paymentDate(), added, Money::plus);
            }
        }
        var merged = byDate.entrySet().stream()
                .map(e -> InstalmentPlan.Due.builder()
                        .paymentDate(e.getKey())
                        .amount(e.getValue())
                        .build())
                .toList();
        return InstalmentPlan.builder()
                .instalments(merged)
                .lessWithheld(base.lessWithheld())
                .build();
    }

    /**
     * A year's instalments by an individual's method, a taxpayer's or a trust's, from what the calculator gives (AUTO's
     * where either preceding year's net tax owing is over the threshold, when CRA sends its reminders).
     */
    public static InstalmentPlan of(InstalmentMethod method, Instalments due) {
        return of(method, due.precedingYearsOverThreshold(), due.instalments());
    }

    /**
     * Instalments by a method (each a method of s. 161(4.01)): AUTO, what CRA's reminders ask (its (d)), where they're
     * sent; QUARTERLY, the prior-year option (its (b)), toward which what's withheld as the year goes counts (s.
     * 153(1)); NONE, never.
     */
    private static InstalmentPlan of(
            InstalmentMethod method, boolean remindersSent, List<? extends InstalmentDay> days) {
        return switch (method) {
            case AUTO ->
                remindersSent
                        ? InstalmentPlan.of(days, InstalmentDay::paymentDate, InstalmentDay::reminders, false)
                        : InstalmentPlan.NONE;
            case QUARTERLY -> InstalmentPlan.of(days, InstalmentDay::paymentDate, InstalmentDay::priorYear, true);
            case NONE -> InstalmentPlan.NONE;
        };
    }

    /**
     * A year's instalments as the calculator gives them, each on its payment day (none on or after a death, s.
     * 156.1(3)), and whether what's withheld by a day counts toward it.
     */
    @Builder
    public record InstalmentPlan(List<Due> instalments, boolean lessWithheld) {
        static final InstalmentPlan NONE = InstalmentPlan.builder()
                .instalments(List.of())
                .lessWithheld(false)
                .build();

        public InstalmentPlan {
            instalments = List.copyOf(instalments);
        }

        /** An instalment's payment day and amount. */
        @Builder
        public record Due(LocalDate paymentDate, Money amount) {
            public Due {
                requireNonNull(paymentDate);
                requireNonNull(amount);
            }
        }

        static InstalmentPlan of(
                List<? extends InstalmentDay> instalments,
                Function<InstalmentDay, LocalDate> paidOn,
                Function<InstalmentDay, Money> amount,
                boolean lessWithheld) {
            return InstalmentPlan.builder()
                    .instalments(instalments.stream()
                            .map(i -> Due.builder()
                                    .paymentDate(paidOn.apply(i))
                                    .amount(amount.apply(i))
                                    .build())
                            .toList())
                    .lessWithheld(lessWithheld)
                    .build();
        }

        /** What's due on the day: nil on a day with no instalment. */
        public Money on(LocalDate day) {
            Money due = Money.ZERO;
            for (var instalment : instalments) {
                if (instalment.paymentDate().equals(day)) {
                    due = due.plus(instalment.amount());
                }
            }
            return due;
        }

        public boolean any() {
            return instalments.stream().anyMatch(i -> i.amount().isPositive());
        }
    }

    /**
     * This year's tax payments for each person: last year's balance (or refund) on the balance-due date, or on `from`
     * (the projection start) when the day is before it and it's still owing, with the probate a final return's refund
     * adds (additional probate tax on the estate's actual value per {@code ProbateCalculator}), and, with an instalment
     * base, an equal share of it on each instalment date
     * they're alive on; instalments due before `from` are left to paidBefore.
     *
     * @param ledgers personId → the person's ledger
     */
    List<HouseholdFlow.Scheduled> payments(
            Year year,
            LocalDate from,
            List<Taxpayer> people,
            List<Dependant> dependants,
            LifeEvents events,
            Function<PersonId, PersonLedger> ledgers) {
        var payments = new ArrayList<HouseholdFlow.Scheduled>();
        Year priorYear = year.minusYears(1);
        for (var person : people) {
            var id = person.getId();
            var ledger = ledgers.apply(id);
            Money balance = ledger.taxBalance();
            LocalDate due = rules.balanceDueDay(priorYear, events.getDeath(id)).paymentDate();
            if (!balance.isZero()) {
                payments.add(HouseholdFlow.TaxBalance.builder()
                        .date(due.isBefore(from) ? from : due)
                        .amount(balance)
                        .personId(id)
                        .tables(ledger.taxTables().plus(rules.tablesUsed()))
                        .build());
            }
            addExcessTaxPayments(payments, priorYear, from, id, ledger.takeExcessTaxesDue());
            var probateDue = ledger.probateDue();
            if (probateDue.deposit().isPositive() && probateDue.depositPaid() != null) {
                LocalDate paid = probateDue.depositPaid();
                payments.add(HouseholdFlow.Probate.builder()
                        .date(paid.isBefore(from) ? from : paid)
                        .amount(probateDue.deposit())
                        .personId(id)
                        .tables(probateDue.tables())
                        .build());
            }
            if (probateDue.amount().isPositive()) {
                // With the refund, or with a deposit made after it.
                LocalDate paid = probateDue.paid() != null && probateDue.paid().isAfter(due) ? probateDue.paid() : due;
                payments.add(HouseholdFlow.Probate.builder()
                        .date(paid.isBefore(from) ? from : paid)
                        .amount(probateDue.amount())
                        .personId(id)
                        .tables(probateDue.tables())
                        .build());
            }
            var plan = ledger.instalments();
            if (plan.any()) {
                for (var instalment : plan.instalments()) {
                    LocalDate d = instalment.paymentDate();
                    if (!d.isBefore(from)
                            && Year.from(d).equals(year)
                            && instalment.amount().isPositive()) {
                        payments.add(HouseholdFlow.TaxInstalment.builder()
                                .date(d)
                                .amount(instalment.amount())
                                .personId(id)
                                .tables(ledger.taxTables().plus(rules.tablesUsed()))
                                .build());
                    }
                }
            }
        }
        for (var dependant : dependants) {
            var id = dependant.getId();
            var ledger = ledgers.apply(id);
            Money balance = ledger.taxBalance();
            if (!balance.isZero()) {
                LocalDate due = rules.balanceDueDay(
                                priorYear, events.findDeath(id).orElse(LocalDate.MAX))
                        .paymentDate();
                payments.add(HouseholdFlow.TaxBalance.builder()
                        .date(due.isBefore(from) ? from : due)
                        .amount(balance)
                        .personId(id)
                        .tables(ledger.taxTables().plus(rules.tablesUsed()))
                        .build());
            }
            addExcessTaxPayments(payments, priorYear, from, id, ledger.takeExcessTaxesDue());
        }
        return payments;
    }

    private void addExcessTaxPayments(
            List<HouseholdFlow.Scheduled> payments,
            Year priorYear,
            LocalDate from,
            PersonId id,
            PersonLedger.ExcessTaxesDue due) {
        if (!due.any()) {
            return;
        }
        if (due.tfsa().isPositive() || due.fhsa().isPositive()) {
            LocalDate partXI01 = rules.partXI01DueDay(priorYear).paymentDate();
            LocalDate day = partXI01.isBefore(from) ? from : partXI01;
            if (due.tfsa().isPositive()) {
                payments.add(HouseholdFlow.TfsaExcessTax.builder()
                        .date(day)
                        .amount(due.tfsa())
                        .personId(id)
                        .build());
            }
            if (due.fhsa().isPositive()) {
                payments.add(HouseholdFlow.FhsaExcessTax.builder()
                        .date(day)
                        .amount(due.fhsa())
                        .personId(id)
                        .build());
            }
        }
        if (due.rrsp().isPositive() || due.resp().isPositive()) {
            LocalDate partX = rules.partXExcessTaxDueDay(priorYear).paymentDate();
            LocalDate day = partX.isBefore(from) ? from : partX;
            if (due.rrsp().isPositive()) {
                payments.add(HouseholdFlow.RrspExcessTax.builder()
                        .date(day)
                        .amount(due.rrsp())
                        .personId(id)
                        .build());
            }
            if (due.resp().isPositive()) {
                payments.add(HouseholdFlow.RespExcessTax.builder()
                        .date(day)
                        .amount(due.resp())
                        .personId(id)
                        .build());
            }
        }
    }

    /**
     * The year's instalments due before `from` (the projection start): paid before it, they count against the year's
     * tax but aren't flows.
     */
    Money paidBefore(Year year, LocalDate from, InstalmentPlan plan) {
        Money paid = Money.ZERO;
        for (var instalment : plan.instalments()) {
            LocalDate d = instalment.paymentDate();
            if (d.isBefore(from) && Year.from(d).equals(year)) {
                paid = paid.plus(instalment.amount());
            }
        }
        return paid;
    }
}
