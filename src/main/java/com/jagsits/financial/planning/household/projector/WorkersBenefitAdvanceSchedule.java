package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.payment.BenefitPaymentDates;
import com.jagsits.financial.personal.tax.WorkersBenefitAdvances;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;

/**
 * The Canada workers benefit's advance payments paid in a year, on CRA's dates (ITA s. 122.72): January's on account of
 * last year's tax, from the year before's benefit, July's and October's on account of this year's, from last year's.
 * None from a year before the projection, whose benefit the books don't have.
 */
@RequiredArgsConstructor
final class WorkersBenefitAdvanceSchedule {

    private final BenefitPaymentDates paymentDates;

    List<HouseholdFlow.Scheduled> payments(
            Year year, LocalDate from, List<Taxpayer> people, LifeEvents events, BaseYearIncomes incomes) {
        var payments = new ArrayList<HouseholdFlow.Scheduled>();
        for (var person : people) {
            var id = person.getId();
            var lastYears = advances(incomes, id, year.minusYears(1), events.getDeath(id));
            var thisYears = advances(incomes, id, year, events.getDeath(id));
            for (var month : List.of(Month.JANUARY, Month.JULY, Month.OCTOBER)) {
                var paid = month == Month.JANUARY ? lastYears : thisYears;
                YearMonth when = year.atMonth(month);
                var amount = paid.paidIn(when);
                if (!amount.isPositive()) {
                    continue;
                }
                LocalDate date = paymentDates.workersBenefitAdvancePaymentDate(when);
                if (!date.isBefore(from)) {
                    payments.add(HouseholdFlow.WorkersBenefitAdvance.builder()
                            .date(date)
                            .amount(amount)
                            .personId(id)
                            .tables(paymentDates.tablesUsed())
                            .build());
                }
            }
        }
        return payments;
    }

    /** None for one who dies in the year before July, or died before it (s. 122.72(5)(a)). */
    static WorkersBenefitAdvances advances(BaseYearIncomes incomes, PersonId id, Year year, LocalDate death) {
        return incomes.workersBenefitAdvances(
                id, year, death.isBefore(year.atMonth(Month.JULY).atDay(1)));
    }
}
