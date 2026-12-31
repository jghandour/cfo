package com.jagsits.financial.planning.household.income;

import com.jagsits.financial.payroll.ContributionTables;
import com.jagsits.financial.personal.benefit.cpp.CppRules;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.CppPension;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.Year;
import java.time.YearMonth;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * The month the plan makes a person's election to stop contributing (CPT30, CPP Act s. 12(1)(c)(ii), or Schedule 8
 * Part 1, s. 13(1)(b), where the person has no pensionable employment income in the election year): where its CPP
 * `stopsContributing`, the first one it can exclude anything in, the month they're first both past the 65th birthday
 * and receiving the pension; none where 70 is reached or they die by then (s. 12(1)(d), 49(b)(ii)).
 */
public final class CppElection {

    private CppElection() {}

    public static Optional<YearMonth> findMade(Taxpayer person, LifeEvents events, CppRules rules) {
        return findMade(person, events, rules, _ -> true);
    }

    /**
     * With {@code hasEmploymentIn} stating whether the person has pensionable employment income in a year: without it,
     * the election is Schedule 8's (CPP Act s. 13(1.2)), whose earliest month is the month after the 65th birthday's.
     */
    public static Optional<YearMonth> findMade(
            Taxpayer person, LifeEvents events, CppRules rules, Predicate<Year> hasEmploymentIn) {
        if (person.findCpp().filter(CppPension::isStopsContributing).isEmpty()) {
            return Optional.empty();
        }
        YearMonth pension = YearMonth.from(events.getPensionStart(person.getId(), LifeEvent.Pension.CPP));
        YearMonth cpt30First = ContributionTables.firstStopElectionMonth(person.getBirthDate(), rules.standardAge());
        YearMonth cpt30Made = cpt30First.isAfter(pension) ? cpt30First : pension;
        YearMonth first = hasEmploymentIn.test(Year.from(cpt30Made))
                ? cpt30First
                : ContributionTables.firstSelfEmployedStopElectionMonth(person.getBirthDate(), rules.standardAge());
        YearMonth made = first.isAfter(pension) ? first : pension;
        YearMonth at70 = YearMonth.from(person.getBirthDate().plusYears(rules.latestAge()));
        YearMonth death = YearMonth.from(events.getDeath(person.getId()));
        return made.isBefore(at70) && made.isBefore(death) ? Optional.of(made) : Optional.empty();
    }
}
