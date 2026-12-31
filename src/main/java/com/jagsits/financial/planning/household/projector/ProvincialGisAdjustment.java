package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.oas.GisCalculator;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import com.jagsits.financial.personal.benefit.oas.ProvincialGisSupplement;
import com.jagsits.financial.personal.benefit.payment.BenefitPaymentDates;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The province's adjustment of its top-up to the GIS paid on a statement of estimated income whose year hadn't run when
 * it was filed: what was paid kept, the calculator asked once the year has run (its request's paid, the statement on
 * the year's actual figures), what it finds owed paid with January's payment, and what it recovers withheld by the
 * calculator out of later top-ups (its request's recovering).
 */
@RequiredArgsConstructor
final class ProvincialGisAdjustment {

    private final GisCalculator calculator;
    private final BenefitPaymentDates paymentDates;
    private final ByProvince<ProvincialGisSupplement> supplements;

    /**
     * Keeps what was paid for the month on the applicant's own statement with the province where the year it
     * estimates is the one being projected: its other income and the supplements of months not yet paid are stand-ins
     * the year's actual income may not accord with, so it is adjusted once the year has run ({@link #determine}).
     */
    void shownOnAYearNotRun(
            BenefitSchedule.Inputs inputs, GisFiling filing, PersonId id, YearMonth month, GisCalculator.GisMonth gis) {
        var event = filing.own();
        var estimate = filing.response().provincialEstimatedIncome();
        if (event == null || estimate == null || !estimate.year().equals(inputs.year())) {
            return;
        }
        inputs.gisAdjustments()
                .paid(
                        GisAdjustments.Filing.builder()
                                .request(filing.request())
                                .applicant(id)
                                .event(event)
                                .half(filing.request().getMonth())
                                .estimated(estimate.year())
                                .build(),
                        GisRequest.PaidMonth.builder()
                                .month(month)
                                .supplement(gis.gis().total())
                                .provincialSupplement(gis.provincialSupplement())
                                .build());
    }

    /**
     * The province's adjustment of the top-up paid on a statement whose year has just run, worked out at the year's
     * end, once its return is done: for each filing, the calculator's overpaid on what it paid, the statement on the
     * year's actual figures. What is owed is paid with the first payment after the year, January's, and what is
     * recovered is withheld from the top-up paid from then. For a person who died by the year's
     * end, the province says what their estate is owed; with what was still owed to one who died in the year before it
     * was paid, it is the estate's, paid into the household's cash-flow account as a final return's refund is and
     * probated with the estate.
     *
     * @param next the inputs as the next year's schedule reads them: the year that ran is the one before
     * @return what is owed to each person who died in the year that ran, their estate's
     */
    Map<PersonId, Money> determine(BenefitSchedule.Inputs next) {
        Year ran = next.year().minusYears(1);
        var adjustments = next.gisAdjustments();
        var estates = new LinkedHashMap<>(adjustments.takeOwed(id -> diedBy(next, id, ran)));
        var year = new GisYear(calculator::calculate);
        adjustments.estimating(ran).forEach((filing, months) -> {
            var adjustment = adjusted(next, filing, months, year);
            if (adjustment == null) {
                return;
            }
            var id = filing.applicant();
            if (diedBy(next, id, ran)) {
                estates.merge(id, adjustment.payment(), Money::plus);
            } else {
                adjustments.owe(id, adjustment.payment());
                if (adjustment.recovery().isPositive()) {
                    adjustments.recover(id, adjustment);
                }
            }
        });
        estates.values().removeIf(amount -> !amount.isPositive());
        estates.forEach(adjustments::oweEstate);
        return estates;
    }

    private static boolean diedBy(BenefitSchedule.Inputs inputs, PersonId id, Year year) {
        return inputs.events().getDeath(id).isBefore(year.plusYears(1).atDay(1));
    }

    /**
     * What the year's end found owed ({@link #determine}), paid with January's payment: to a person alive then, and to
     * an estate; one who has died by then without its being paid keeps it owed, their estate's at the year's end.
     */
    void payOwed(List<HouseholdFlow.Scheduled> payments, BenefitSchedule.Inputs inputs, GisYear year) {
        LocalDate date = paymentDates.paymentDate(inputs.year().atMonth(1));
        var adjustments = inputs.gisAdjustments();
        var paying = new LinkedHashMap<>(adjustments.takeEstatesOwed());
        adjustments.takeOwed(id -> inputs.isAliveOn(id, date)).forEach((id, amount) -> {
            paying.merge(id, amount, Money::plus);
            year.receivedProvincially(id, YearMonth.from(date), amount);
        });
        paying.forEach((id, amount) -> inputs.deposit(
                payments,
                date,
                id,
                HouseholdFlow.Benefit.Program.PROVINCIAL_GIS_SUPPLEMENT,
                amount,
                paymentDates.tablesUsed()));
    }

    /**
     * The calculator's adjustment of what the filing paid, on its statement filled again on the year's booked figures
     * and its return; none where it gives no statement.
     */
    private ProvincialGisSupplement.@Nullable Adjustment adjusted(
            BenefitSchedule.Inputs inputs,
            GisAdjustments.Filing filing,
            Map<YearMonth, GisRequest.PaidMonth> months,
            GisYear year) {
        var supplement = supplements.get(filing.request().getProvince());
        var expected = new GisExpected(inputs, filing.applicant(), filing.half(), null, year);
        var statement = inputs.estimatedIncomes()
                .provincialStatement(
                        filing.applicant(), filing.half(), filing.event(), inputs.year(), supplement, expected);
        if (statement.isEmpty()) {
            return null;
        }
        var shown = filing.request();
        var overpaid = year.answer(shown.withProvincialEstimatedIncome(statement.get())
                        .withPaid(GisRequest.Paid.onTheIncomesOf(shown, List.copyOf(months.values()))))
                .overpaid();
        return overpaid == null ? null : overpaid.provincialSupplement();
    }
}
