package com.jagsits.financial.planning.projection;

import static java.util.Comparator.naturalOrder;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.ClaimedDependant;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.projector.ChildBenefitRequests;
import com.jagsits.financial.planning.household.projector.SalesTaxCreditRequests;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.time.YearMonth;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** The plan's dependants as a year's returns claim them: the projection's years and the page's start alike. */
final class ClaimedDependants {

    private ClaimedDependants() {}

    /** Those born by the year's end and still alive, with who may claim them. */
    static List<ClaimedDependant> in(
            Year year, List<Dependant> dependants, List<Taxpayer> taxpayers, LifeEvents events) {
        return dependants.stream()
                .filter(d -> d.ageIn(year) >= 0 && d.isAliveIn(year))
                .map(d -> ClaimedDependant.builder()
                        .id(d.getId())
                        .age(d.ageIn(year))
                        .type(
                                switch (d.getType()) {
                                    case CHILD -> PersonalTaxRequest.Dependant.Type.CHILD;
                                    case PARENT_OR_GRANDPARENT ->
                                        PersonalTaxRequest.Dependant.Type.PARENT_OR_GRANDPARENT;
                                })
                        .disabilityTaxCredit(d.isDisabilityTaxCredit())
                        .infirm(d.isInfirmIn(year))
                        .netIncome(Money.ZERO)
                        .claimants(claimants(d, year, taxpayers, events))
                        // The same claimant as the sales tax credits read for children (s. 118(1)(b), (4)(b)).
                        .eligibleDependantClaimants(eligibleDependantClaimants(d, year, taxpayers, events))
                        .eligibleIndividual(
                                d.getType() == Dependant.Type.CHILD
                                        ? lastEligibleIndividual(d, year, events)
                                                .orElse(null)
                                        : null)
                        .build())
                .toList();
    }

    private static Set<PersonId> eligibleDependantClaimants(
            Dependant d, Year year, List<Taxpayer> taxpayers, LifeEvents events) {
        if (d.getType() == Dependant.Type.CHILD) {
            return SalesTaxCreditRequests.eligibleDependantClaimant(d, events, year)
                    .map(Set::of)
                    .orElse(Set.of());
        }
        // Parent or grandparent (ITA s. 118(1)(b)(ii)(D)): any descendant unmarried or living apart at some time in
        // the year (including widowed on December 31) qualifies at any age, infirm or not; s. 118(4)(b) if > 1.
        var entitled = descendants(d, taxpayers).stream()
                .filter(id -> events.isAlive(id, year) && withoutSpouseAtSomeTimeIn(id, year, events))
                .toList();
        var agreed = d.findEligibleDependantClaimantId();
        if (agreed.isPresent()) {
            return agreed.filter(entitled::contains).map(Set::of).orElse(Set.of());
        }
        return entitled.size() == 1 ? Set.of(entitled.getFirst()) : Set.of();
    }

    private static boolean withoutSpouseAtSomeTimeIn(PersonId person, Year year, LifeEvents events) {
        LocalDate jan1 = year.atDay(1);
        LocalDate dec31 = Years.lastDay(year);
        LocalDate end = events.findDeath(person).filter(d -> d.isBefore(dec31)).orElse(dec31);
        if (events.findSpouseOn(person, jan1).isEmpty()
                || events.findSpouseOn(person, end).isEmpty()) {
            return true;
        }
        if (events.separationsIn(year).stream()
                .anyMatch(s -> !s.date().isAfter(end)
                        && (s.first().equals(person) || s.second().equals(person))
                        && events.findSpouseOn(person, s.date()).isEmpty())) {
            return true;
        }
        return !end.equals(events.deathIn(person, year))
                && events.findSpouseOn(person, end)
                        .filter(spouse -> end.equals(events.deathIn(spouse, year)))
                        .isPresent();
    }

    /**
     * The child's eligible individual (ITA s. 122.6) last in the year, the one the child benefits pay at a month's
     * beginning ({@link ChildBenefitRequests#recipientsIn}, docs/model/child-benefits.md, Conventions): at the year's
     * end, the next January's; where the child turns 18 in the year (s. 122.6 "qualified dependant" (a)), the month
     * of the day before; where no parent is alive then, the month of the last one's death. None where two are (shared
     * custody), or where the child was no one's in the year.
     */
    private static Optional<PersonId> lastEligibleIndividual(Dependant child, Year year, LifeEvents events) {
        LocalDate end = year.atMonth(Month.DECEMBER).atEndOfMonth();
        LocalDate lastUnder18 = child.getBirthDate().plusYears(18).minusDays(1);
        LocalDate at = lastUnder18.isBefore(end) ? lastUnder18 : end;
        if (at.isBefore(year.atDay(1)) || child.getBirthDate().isAfter(at)) {
            return Optional.empty();
        }
        var recipients = ChildBenefitRequests.recipientsIn(
                child, at.equals(end) ? YearMonth.from(end).plusMonths(1) : YearMonth.from(at), events);
        if (recipients.isEmpty()) {
            var lastDeath = events.parentsOf(child.getId()).stream()
                    .map(events::getDeath)
                    .max(naturalOrder())
                    .filter(death -> !death.isBefore(year.atDay(1)) && !death.isAfter(at));
            if (lastDeath.isPresent()) {
                recipients = ChildBenefitRequests.recipientsIn(child, YearMonth.from(lastDeath.get()), events);
            }
        }
        return recipients.size() == 1 ? Optional.of(recipients.getFirst()) : Optional.empty();
    }

    private static Set<PersonId> claimants(
            Dependant dependant, Year year, List<Taxpayer> taxpayers, LifeEvents events) {
        var claimants = new LinkedHashSet<PersonId>();
        var roots = dependant.getType() == Dependant.Type.PARENT_OR_GRANDPARENT
                ? descendants(dependant, taxpayers).stream()
                        .filter(id -> events.isAlive(id, year))
                        .toList()
                : events.parentsOf(dependant.getId());
        for (var root : roots) {
            claimants.add(root);
            events.findSpouse(root, year).ifPresent(claimants::add);
        }
        return claimants;
    }

    private static List<PersonId> descendants(Dependant dependant, List<Taxpayer> taxpayers) {
        return dependant.getDescendantIds().isEmpty()
                ? taxpayers.stream().map(Taxpayer::getId).toList()
                : dependant.getDescendantIds();
    }
}
