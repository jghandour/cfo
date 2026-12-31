package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.planning.account.FhsaAccount;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Person;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;

/**
 * Closes any FHSA reaching the end of its holder's maximum participation period on December 31 (ITA s. 146.6(1),
 * (7), (16)): rolls the remaining balance tax-free into the holder's highest-ranked RRSP or RRIF (without using RRSP
 * room), or withdraws it as taxable FHSA income (T4FHSA box 26, T1 line 12905) when the holder has no RRSP or RRIF.
 */
final class FhsaMaturity implements YearStep {

    @Override
    public void run(YearContext context, YearBooks books, LocalDate date) {
        var year = context.year();
        var events = context.events();
        for (var ledger : books.ledgers()) {
            if (!(ledger.account() instanceof FhsaAccount)) {
                continue;
            }
            var ownerId = ledger.ownerId();
            var owner = books.room().findPerson(ownerId);
            if (owner.isEmpty() || !aliveAfterYear(owner.get(), events, year)) {
                continue;
            }
            Money balance = ledger.balance();
            if (!balance.isPositive()) {
                continue;
            }
            boolean endsThisYear = books.room()
                    .findFhsaMaturityYear(owner.get())
                    .filter(mppEnd -> !year.isBefore(mppEnd))
                    .isPresent();
            if (!endsThisYear) {
                continue;
            }
            var rrspTarget = books.rolloverAccount(ownerId);
            if (rrspTarget.isPresent()) {
                books.transferTaxFree(
                        ledger, rrspTarget.get(), balance, date, HouseholdFlow.Reason.ROLLOVER, FlowOrigin.MANDATORY);
            } else {
                Money net = books.withdrawTaxable(
                        ledger, balance, date, HouseholdFlow.Reason.PAID_OUT, FlowOrigin.MANDATORY);
                if (net.isPositive()) {
                    var target = books.cashAccountOf(ownerId);
                    books.deposit(
                            target,
                            net,
                            date,
                            HouseholdFlow.Reason.PAID_OUT,
                            FlowOrigin.MANDATORY,
                            books.funderFor(ownerId, target));
                }
            }
        }
    }

    private static boolean aliveAfterYear(Person person, LifeEvents events, Year year) {
        return switch (person) {
            case Taxpayer taxpayer -> events.isAlive(taxpayer.getId(), year) && !events.diesIn(taxpayer.getId(), year);
            case Dependant dep ->
                dep.isAliveIn(year)
                        && dep.ageIn(year) >= 0
                        && dep.findLastYear().filter(year::equals).isEmpty();
        };
    }
}
