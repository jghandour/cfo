package com.jagsits.financial.planning.corporation.projector;

import static java.util.Collections.unmodifiableSortedMap;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;

/**
 * Last year's remittances owing first (the opening's in the first year), each on its due day, one due after the
 * taxation year still owing; then each pay's, due as its calendar year's payroll's remitting period it falls in has
 * it; a remittance due after the taxation year is owed at its end.
 */
final class PayrollRemittances {

    private PayrollRemittances() {}

    /** @param owing what's remitted after the year, by the day it's due */
    @Builder(toBuilder = true)
    record Remitted(List<CorporateFlow> flows, SortedMap<LocalDate, Money> owing) {

        Remitted {
            flows = List.copyOf(flows);
            owing = unmodifiableSortedMap(new TreeMap<>(owing));
        }
    }

    static Remitted of(
            TaxYear taxYear,
            CorporationId id,
            List<CorporateFlow.Scheduled> own,
            SortedMap<LocalDate, Money> lastYearOwing,
            List<CorporatePayrolls.Paid> payrolls) {
        var flows = new ArrayList<CorporateFlow>();
        var owing = new TreeMap<LocalDate, Money>();
        lastYearOwing.forEach((due, amount) -> {
            if (!taxYear.contains(due)) {
                owing.merge(due, amount, Money::plus);
                return;
            }
            CorporateFlow.addIfAny(
                    flows,
                    CorporateFlow.PayrollRemittance.builder()
                            .date(due)
                            .amount(amount)
                            .corporationId(id)
                            .build());
        });
        var remitting = new CorporateFlow.Remitting() {
            @Override
            public void keep(CorporateFlow flow) {
                flows.add(flow);
            }

            @Override
            public void remit(CorporateFlow.Payroll p) {
                flows.add(p);
                if (!p.remitted().isPositive()) {
                    return;
                }
                var remittance = payrollOf(payrolls, p.date()).remittance(p.date());
                LocalDate due = remittance.paymentDate();
                if (taxYear.contains(due)) {
                    CorporateFlow.addIfAny(
                            flows,
                            CorporateFlow.PayrollRemittance.builder()
                                    .date(due)
                                    .amount(p.remitted())
                                    .corporationId(id)
                                    .tables(remittance.tables())
                                    .build());
                } else {
                    owing.merge(due, p.remitted(), Money::plus);
                }
            }
        };
        own.forEach(flow -> flow.remitTo(remitting));
        return Remitted.builder().flows(flows).owing(owing).build();
    }

    private static CorporatePayrolls.Paid payrollOf(List<CorporatePayrolls.Paid> payrolls, LocalDate day) {
        for (int i = 0; i < payrolls.size(); i++) {
            if (payrolls.get(i).year().getValue() == day.getYear()) {
                return payrolls.get(i);
            }
        }
        throw new IllegalStateException("A pay on " + day + " remitted without its calendar year's payroll");
    }
}
