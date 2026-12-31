package com.jagsits.financial.planning.household.projector;

import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.registered.RrspCalculator.RrspResponse;
import com.jagsits.financial.personal.registered.RrspRequest;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * An annuitant's year of payments out of the plans that are spousal plans of one contributor, as the RRSP calculator
 * is asked it (s. 146(8.3), 146.3(5.1)), and what it attributes of them, plan by plan. A plan's withdrawals of its
 * character this year count: an RRSP's each a withdrawal, a RRIF's (a LIF's) each a payment of the fund, its minimum
 * amount the year's. Each is spousal on its day where the plan then is the contributor's spousal plan; whether they're
 * then spouses is the calculator's (the request's spouse periods).
 */
@RequiredArgsConstructor
final class SpousalYear {

    private final PersonId contributor;
    private final List<Paid> withdrawals = new ArrayList<>();
    private final List<Fund> funds = new ArrayList<>();

    void add(HouseholdLedger ledger, List<HouseholdFlow.Withdrawal> booked, Money take, LocalDate takeDate) {
        var character = ledger.withdrawalCharacter();
        var paid = new ArrayList<Paid>();
        for (var w : booked) {
            if (w.character() == character) {
                paid.add(paid(ledger, w.date(), w.amount()));
            }
        }
        if (take.isPositive()) {
            paid.add(paid(ledger, takeDate, take));
        }
        if (character == TaxCharacter.RRIF_WITHDRAWAL) {
            funds.add(Fund.builder()
                    .ledger(ledger)
                    .minimum(ledger.findMinimum().orElse(Money.ZERO))
                    .payments(paid)
                    .build());
        } else {
            withdrawals.addAll(paid);
        }
    }

    private Paid paid(HouseholdLedger ledger, LocalDate date, Money amount) {
        return Paid.builder()
                .ledger(ledger)
                .date(date)
                .amount(amount)
                .spousal(ledger.isSpousalTo(contributor, date))
                .build();
    }

    boolean anySpousal() {
        return withdrawals.stream().anyMatch(Paid::spousal)
                || funds.stream().flatMap(f -> f.payments().stream()).anyMatch(Paid::spousal);
    }

    RrspRequest request(Taxpayer annuitant, Year year, RrspRequest.SpousalPlans spousalPlans) {
        // The calculator answers its withdrawals in date order: asked in it, its answers line up with them.
        withdrawals.sort(comparing(Paid::date));
        var asked = new ArrayList<RrspRequest.Withdrawal>();
        withdrawals.forEach(w -> asked.add(RrspRequest.OrdinaryWithdrawal.builder()
                .date(w.date())
                .amount(w.amount())
                .spousal(w.spousal())
                .build()));
        var rrifs = new ArrayList<RrspRequest.Rrif>();
        for (var fund : funds) {
            rrifs.add(RrspRequests.rrif(
                    fund.minimum(),
                    fund.payments().stream()
                            .map(p -> RrspRequest.RrifPayment.builder()
                                    .date(p.date())
                                    .amount(p.amount())
                                    .spousal(p.spousal())
                                    .build())
                            .toList()));
        }
        return RrspRequests.spousalYear(annuitant, year, spousalPlans, asked, rrifs);
    }

    Map<HouseholdLedger, Money> attributed(RrspResponse response) {
        var byLedger = new LinkedHashMap<HouseholdLedger, Money>();
        for (int i = 0; i < withdrawals.size(); i++) {
            byLedger.merge(
                    withdrawals.get(i).ledger(), response.withdrawals().get(i).attributedToSpouse(), Money::plus);
        }
        for (int f = 0; f < funds.size(); f++) {
            var paid = response.rrifs().get(f).payments();
            for (var payment : paid) {
                byLedger.merge(funds.get(f).ledger(), payment.attributedToSpouse(), Money::plus);
            }
        }
        return byLedger;
    }

    @Builder(toBuilder = true)
    private record Paid(HouseholdLedger ledger, LocalDate date, Money amount, boolean spousal) {

        private Paid {
            requireNonNull(ledger);
            requireNonNull(date);
            requireNonNull(amount);
        }
    }

    @Builder(toBuilder = true)
    private record Fund(HouseholdLedger ledger, Money minimum, List<Paid> payments) {

        private Fund {
            requireNonNull(ledger);
            requireNonNull(minimum);
            payments = List.copyOf(payments);
        }
    }
}
