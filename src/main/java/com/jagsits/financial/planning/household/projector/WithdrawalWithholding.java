package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.personal.registered.RrspRequest;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.util.ArrayList;
import lombok.RequiredArgsConstructor;

/**
 * On a RRIF's (a LIF's) its part past the rest of the fund's minimum after its earlier days' payments this year (Reg.
 * 103(4), (6)(c), (d.1)), by where the annuitant lives that day (Reg. 100(4)(b)). The funding solves for a payment with
 * the calculator's own schedule ({@link WithholdingTax}); what's booked is the calculator's. Reg. 103.
 */
@RequiredArgsConstructor
final class WithdrawalWithholding {

    private final RrspRoomBook rrsp;
    private final Timeline timeline;
    private final LifeEvents events;
    private final BookedFlows booked;

    /** What else the plan paid this year (that day too) comes before it. */
    Money onDay(HouseholdLedger ledger, LocalDate date, Money dayTotal, Money dayBooked) {
        var ownerId = ledger.ownerId();
        var taxpayer = timeline.findPerson(ownerId);
        LocalDate birthDate = taxpayer.map(Taxpayer::getBirthDate)
                .orElseGet(() -> events.findBirthDate(ownerId).orElseThrow());
        Province province =
                taxpayer.orElseGet(() -> timeline.people().getFirst()).provinceOn(date);
        var minimum = ledger.findMinimum();
        if (minimum.isEmpty()) {
            return rrsp.compute(RrspRequests.withdrawalOn(birthDate, province, date, dayTotal))
                    .withdrawals()
                    .getFirst()
                    .withheld();
        }
        // What it paid before the day's payment, as one earlier payment: reduces the minimum's rest without aggregating
        // into date's same-day lump-sum withholding.
        Money before = Money.sum(booked.withdrawalsFrom(ledger.account().getId()).stream()
                        .map(HouseholdFlow.Withdrawal::amount)
                        .toList())
                .minus(dayBooked);
        var payments = new ArrayList<RrspRequest.RrifPayment>();
        if (before.isPositive()) {
            payments.add(payment(date.minusDays(1), before));
        }
        payments.add(payment(date, dayTotal));
        return rrsp.compute(RrspRequests.rrifPaymentsOn(birthDate, province, date, minimum.get(), payments))
                .rrifs()
                .getFirst()
                .payments()
                .getLast()
                .withheld();
    }

    private static RrspRequest.RrifPayment payment(LocalDate date, Money amount) {
        return RrspRequest.RrifPayment.builder()
                .date(date)
                .amount(amount)
                .spousal(false)
                .build();
    }
}
