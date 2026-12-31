package com.jagsits.financial.planning.corporation.projector;

import static java.util.Collections.unmodifiableSortedMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.ByCalendarYear;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.payroll.PayrollTax;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The province's tax on a calendar year's payroll, as its year of payroll's return has it, booked on that year's last
 * day, so deducted in the taxation year holding it (a planner's convention), and paid by its days: last year's still
 * owing when it's due, its instalments due in the taxation year, the balance of a return due in it, and what's left
 * after it: the return's balance, owing where positive, overpaid where negative and then refunded with the return, on
 * its day, a remittance's negative (the province's Act refunding an overpayment once the return is delivered:
 * docs/model/payroll.md).
 */
final class PayrollTaxFlows {

    private PayrollTaxFlows() {}

    /**
     * The calendar year whose payroll tax the taxation year books: the one its first day is in. A taxation year deducts
     * the tax of the calendar year whose December 31, the day it's booked, it holds (the province's tax is a calendar
     * year's), which is that one where it holds one; a short year holding none runs in it.
     */
    static Year calendarYear(TaxYear taxYear) {
        return Year.from(taxYear.start());
    }

    /**
     * @param owing what the return leaves of the year's tax after this year; negative, refunded
     * @param instalmentsOwing the instalments due after the taxation year (December's), by the day each is due
     * @param instalmentsBeforeStart the instalments due before the plan's start, paid before it from what the opening
     *     cash was then: none of them is booked
     * @param checked the tables read on remuneration that owed no tax
     */
    @Builder(toBuilder = true)
    record Owed(
            List<CorporateFlow> flows,
            SortedMap<LocalDate, Money> instalmentsOwing,
            Money instalmentsBeforeStart,
            Money owing,
            @Nullable LocalDate owingDue,
            TablesUsed checked) {

        Owed {
            flows = List.copyOf(flows);
            instalmentsOwing = unmodifiableSortedMap(new TreeMap<>(instalmentsOwing));
            requireNonNull(instalmentsBeforeStart);
            requireNonNull(owing);
            requireNonNull(checked);
        }
    }

    /**
     * Inputs to {@link #of(Inputs)}.
     *
     * @param opened the taxation year's first day in the plan
     * @param payrolls each calendar year's payroll its days touch, its return none where it pays no remuneration
     * @param lastYearOwing what last year's return left owing; negative, refunded
     * @param lastYearOwingDue the day last year's return was due, with what it left owing
     * @param closingDay the corporation's closing day inside {@code taxYear}, or null if it does not close in this year
     */
    @Builder(toBuilder = true)
    record Inputs(
            TaxYear taxYear,
            LocalDate opened,
            LocalDate planStart,
            CorporationId id,

            @ByCalendarYear("payroll is settled on calendar years")
            @SharedMutable("transient read-once parameter record")
            Map<Year, CorporatePayrolls.Paid> payrolls,

            Money lastYearOwing,
            @Nullable LocalDate lastYearOwingDue,
            @Nullable LocalDate closingDay) {
        Inputs {
            requireNonNull(taxYear);
            requireNonNull(opened);
            requireNonNull(planStart);
            requireNonNull(id);
            requireNonNull(payrolls);
            requireNonNull(lastYearOwing);
        }
    }

    /**
     * The tax of the calendar year it books ({@link #calendarYear}), and the instalments of the next calendar year's
     * due on its days, that year's tax the next taxation year's to book; an instalment of the booked year's due before
     * the taxation year, in the plan, was the year before's to pay. When {@code closingDay} is set (the corporation's
     * final taxation year): when a closing taxation year spans January 1, the closing calendar year's payroll tax is
     * also booked on {@code taxYear.end()} and its unpaid instalments and balance due settle at close, since no later
     * taxation year will book them; when a closing taxation year ends before December 31 of its starting calendar year,
     * that year's payroll tax is booked on {@code taxYear.end()} (the year's last day).
     */
    static Owed of(Inputs inputs) {
        var taxYear = inputs.taxYear();
        var opened = inputs.opened();
        var planStart = inputs.planStart();
        var id = inputs.id();
        var payrolls = inputs.payrolls();
        var lastYearOwing = inputs.lastYearOwing();
        var lastYearOwingDue = inputs.lastYearOwingDue();
        var closingDay = inputs.closingDay();
        Year payrollTaxYear = calendarYear(taxYear);
        var booked = payrolls.get(payrollTaxYear);
        var tax = booked == null ? null : booked.response().payrollTax();
        var flows = new ArrayList<CorporateFlow>();
        if (!lastYearOwing.isZero()) {
            CorporateFlow.addIfAny(
                    flows,
                    CorporateFlow.PayrollRemittance.builder()
                            .date(requireNonNull(lastYearOwingDue, "Last year's payroll tax owing has its day"))
                            .amount(lastYearOwing)
                            .corporationId(id)
                            .build());
        }
        var instalmentsOwing = new TreeMap<LocalDate, Money>();
        Money owing = Money.ZERO;
        LocalDate owingDue = null;
        Money beforeStart = Money.ZERO;
        TablesUsed checked = TablesUsed.NONE;
        Year closingCalendarYear = closingDay != null ? Year.from(closingDay) : null;
        if (payrolls.size() > (booked == null ? 0 : 1)) {
            for (var entry : payrolls.entrySet()) {
                Year year = entry.getKey();
                if (year.equals(payrollTaxYear)) {
                    continue;
                }
                var next = entry.getValue().response().payrollTax();
                if (closingCalendarYear != null && year.equals(closingCalendarYear)) {
                    if (next.remuneration().isPositive() && !next.tax().isPositive()) {
                        checked = checked.plus(next.tables());
                    }
                    if (next.tax().isPositive()) {
                        LocalDate nextTaxDate =
                                Years.lastDay(year).isAfter(taxYear.end()) ? taxYear.end() : Years.lastDay(year);
                        CorporateFlow.addIfAny(
                                flows,
                                CorporateFlow.PayrollTax.builder()
                                        .date(nextTaxDate)
                                        .amount(next.tax())
                                        .corporationId(id)
                                        .tables(next.tables())
                                        .build());
                        for (var instalment : next.instalments()) {
                            if (instalment.paymentDate().isBefore(opened)) {
                                beforeStart = beforeStart.plus(instalment.amount());
                            } else if (taxYear.contains(instalment.paymentDate())) {
                                CorporateFlow.addIfAny(
                                        flows,
                                        CorporateFlow.PayrollRemittance.builder()
                                                .date(instalment.paymentDate())
                                                .amount(instalment.amount())
                                                .corporationId(id)
                                                .tables(next.tables())
                                                .build());
                            } else {
                                instalmentsOwing.merge(instalment.paymentDate(), instalment.amount(), Money::plus);
                            }
                        }
                        if (!next.balanceDue().isZero()) {
                            if (taxYear.contains(next.due().paymentDate())) {
                                if (next.due().paymentDate().isBefore(opened)) {
                                    beforeStart = beforeStart.plus(next.balanceDue());
                                } else {
                                    CorporateFlow.addIfAny(
                                            flows,
                                            CorporateFlow.PayrollRemittance.builder()
                                                    .date(next.due().paymentDate())
                                                    .amount(next.balanceDue())
                                                    .corporationId(id)
                                                    .tables(next.tables())
                                                    .build());
                                }
                            } else {
                                owing = owing.plus(next.balanceDue());
                                owingDue = next.due().paymentDate();
                            }
                        }
                    }
                } else if (next.tax().isPositive()) {
                    instalmentsOfTheNextYear(taxYear, opened, id, next, flows);
                }
            }
        }
        if (tax != null) {
            TablesUsed tables = tax.tables();
            if (tax.remuneration().isPositive() && !tax.tax().isPositive()) {
                checked = checked.plus(tables);
            }
            if (tax.tax().isPositive()) {
                LocalDate lastDay = Years.lastDay(payrollTaxYear);
                LocalDate taxDate = lastDay.isAfter(taxYear.end()) ? taxYear.end() : lastDay;
                CorporateFlow.addIfAny(
                        flows,
                        CorporateFlow.PayrollTax.builder()
                                .date(taxDate)
                                .amount(tax.tax())
                                .corporationId(id)
                                .tables(tables)
                                .build());
                for (var instalment : tax.instalments()) {
                    if (instalment.paymentDate().isBefore(taxYear.start())
                            && !instalment.paymentDate().isBefore(planStart)) {
                        continue;
                    }
                    if (instalment.paymentDate().isBefore(opened)) {
                        beforeStart = beforeStart.plus(instalment.amount());
                    } else if (taxYear.contains(instalment.paymentDate())) {
                        CorporateFlow.addIfAny(
                                flows,
                                CorporateFlow.PayrollRemittance.builder()
                                        .date(instalment.paymentDate())
                                        .amount(instalment.amount())
                                        .corporationId(id)
                                        .tables(tables)
                                        .build());
                    } else {
                        instalmentsOwing.merge(instalment.paymentDate(), instalment.amount(), Money::plus);
                    }
                }
                Money balance = tax.balanceDue();
                // A return due in the taxation year (one that ceased to have its establishment before the year's end):
                // its balance is paid with it, in this taxation year.
                if (!balance.isZero()) {
                    if (taxYear.contains(tax.due().paymentDate())) {
                        if (tax.due().paymentDate().isBefore(opened)) {
                            beforeStart = beforeStart.plus(balance);
                        } else {
                            CorporateFlow.addIfAny(
                                    flows,
                                    CorporateFlow.PayrollRemittance.builder()
                                            .date(tax.due().paymentDate())
                                            .amount(balance)
                                            .corporationId(id)
                                            .tables(tables)
                                            .build());
                        }
                    } else {
                        owing = owing.plus(balance);
                        if (owingDue == null) {
                            owingDue = tax.due().paymentDate();
                        }
                    }
                }
            }
        }
        return Owed.builder()
                .flows(flows)
                .instalmentsOwing(instalmentsOwing)
                .instalmentsBeforeStart(beforeStart)
                .owing(owing)
                .owingDue(owing.isZero() ? null : owingDue)
                .checked(checked)
                .build();
    }

    /**
     * The next calendar year's instalments due on its days in the plan: the rest, before the plan's start or after the
     * taxation year, the next taxation year's, which books that year's tax.
     */
    private static void instalmentsOfTheNextYear(
            TaxYear taxYear, LocalDate opened, CorporationId id, PayrollTax next, List<CorporateFlow> flows) {
        for (var instalment : next.instalments()) {
            if (!instalment.paymentDate().isBefore(opened) && taxYear.contains(instalment.paymentDate())) {
                CorporateFlow.addIfAny(
                        flows,
                        CorporateFlow.PayrollRemittance.builder()
                                .date(instalment.paymentDate())
                                .amount(instalment.amount())
                                .corporationId(id)
                                .tables(next.tables())
                                .build());
            }
        }
    }
}
