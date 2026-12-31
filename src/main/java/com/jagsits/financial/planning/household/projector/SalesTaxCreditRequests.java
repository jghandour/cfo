package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;
import static org.apache.commons.lang3.ObjectUtils.max;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.MonthPeriod;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Child;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Payments;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Person;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Residence;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.ProvincialHome;
import com.jagsits.financial.planning.person.ResidenceInCanada;
import com.jagsits.financial.planning.person.Taxpayer;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The sales tax credits' request as the plan has it for a person who claims them for a benefit year: the household as
 * it stands over the benefit year (from its base year's end, which the province's credits read, to its last June),
 * without the incomes, which the projection completes. Built from the benefit year alone, it is the same request in
 * both calendar years the benefit year's months fall in.
 */
public final class SalesTaxCreditRequests {

    private SalesTaxCreditRequests() {}

    @Builder(toBuilder = true)
    record Household(
            @SharedMutable("transient read-once parameter record")
            List<Taxpayer> people,

            @SharedMutable("transient read-once parameter record")
            List<Dependant> dependants,

            LifeEvents events,
            ByProvince<ProvincialResidenceMapping> mappings) {
        Household {
            requireNonNull(people);
            requireNonNull(dependants);
            requireNonNull(events);
            requireNonNull(mappings);
        }
    }

    /**
     * The person as the individual, and the spouse of their union over the benefit year (its date and separation the
     * request's cohabiting dates; designated for the couple when listed first, standing for the first return
     * assessed), each with the children who live with them, marked as eligible dependants for the base year.
     */
    public static SalesTaxCreditsRequest of(
            Taxpayer person,
            List<Taxpayer> people,
            List<Dependant> dependants,
            LifeEvents events,
            BenefitYear benefit,
            ByProvince<ProvincialResidenceMapping> mappings) {
        return of(
                person,
                benefit,
                Household.builder()
                        .people(people)
                        .dependants(dependants)
                        .events(events)
                        .mappings(mappings)
                        .build(),
                findUnion(person.getId(), events, benefit).orElse(null));
    }

    static SalesTaxCreditsRequest of(
            Taxpayer person, BenefitYear benefit, Household household, LifeEvent.@Nullable Union union) {
        var people = household.people();
        var dependants = household.dependants();
        var events = household.events();
        var mappings = household.mappings();
        var id = person.getId();
        var spouseId = union == null ? null : (union.first().equals(id) ? union.second() : union.first());
        var cohabitingFrom =
                union != null && !union.date().isBefore(benefit.baseYear().atDay(1)) ? union.date() : null;
        var separated = union == null ? null : events.findSeparation(union).orElse(null);
        var request = SalesTaxCreditsRequest.builder()
                .benefitYear(benefit)
                .cohabitingFrom(cohabitingFrom)
                .separated(separated)
                .spouseDesignated(spouseId != null && listedBefore(spouseId, id, people))
                .individual(person(person, spouseId, dependants, events, benefit, mappings));
        if (spouseId != null) {
            for (int i = 0; i < people.size(); i++) {
                var p = people.get(i);
                if (p.getId().equals(spouseId)) {
                    request.spouse(person(p, id, dependants, events, benefit, mappings));
                    break;
                }
            }
        }
        return request.build();
    }

    static Optional<PersonId> findSpouse(PersonId id, LifeEvents events, BenefitYear benefit) {
        return findUnion(id, events, benefit).map(u -> u.first().equals(id) ? u.second() : u.first());
    }

    /**
     * The parent a child lives with: the first of its parents alive at the benefit year's start (the child benefits'
     * recipient), its other parent marked as such where that is the request's other person. A child in the plan's
     * shared custody in any of the year's months is, month by month, the child benefits' recipients' (ChildBenefitRequests):
     * each parent alive in its shared months, a shared-custody parent of it (ITA s. 122.6), the first alive in the others.
     */
    private static List<Child> childrenOf(
            PersonId parent,
            @Nullable PersonId other,
            List<Dependant> dependants,
            LifeEvents events,
            BenefitYear benefit) {
        if (dependants.isEmpty()) {
            return List.of();
        }
        LocalDate start = benefit.firstMonth().atDay(1);
        var months = benefit.months();
        var children = new ArrayList<Child>();
        for (var d : dependants) {
            if (d.getType() != Dependant.Type.CHILD) {
                continue;
            }
            var shared = d.getSharedCustody().isEmpty()
                    ? List.<YearMonth>of()
                    : months.stream()
                            .filter(month -> ChildBenefitRequests.isShared(d, month, events))
                            .toList();
            if (shared.isEmpty()) {
                if (parent.equals(homeParent(d, events, start))) {
                    children.add(child(d, parent, other, events, benefit).build());
                }
                continue;
            }
            var child = child(d, parent, other, events, benefit);
            var theirs = months.stream()
                    .filter(month ->
                            ChildBenefitRequests.recipientsIn(d, month, events).contains(parent))
                    .toList();
            if (!theirs.isEmpty()) {
                children.add(child.eligible(
                                theirs.size() == months.size()
                                        ? List.of()
                                        : MonthPeriod.runsOf(theirs, months.getLast()))
                        .sharedCustody(MonthPeriod.runsOf(
                                shared.stream().filter(theirs::contains).toList(), months.getLast()))
                        .build());
            }
        }
        return children;
    }

    private static Child.ChildBuilder child(
            Dependant d, PersonId parent, @Nullable PersonId other, LifeEvents events, BenefitYear benefit) {
        return Child.builder()
                .birthDate(d.getBirthDate())
                .died(d.findLastYear().map(Years::lastDay).orElse(null))
                .eligibleDependant(eligibleDependantClaimant(d, events, benefit.baseYear())
                        .filter(parent::equals)
                        .isPresent())
                .childOfBoth(other != null && events.parentsOf(d.getId()).contains(other));
    }

    private static @Nullable PersonId homeParent(Dependant child, LifeEvents events, LocalDate start) {
        var parents = events.parentsOf(child.getId());
        return parents.stream()
                .filter(p -> !events.getDeath(p).isBefore(start))
                .findFirst()
                .orElse(parents.isEmpty() ? null : parents.getFirst());
    }

    private static Person person(
            Taxpayer person,
            @Nullable PersonId other,
            List<Dependant> dependants,
            LifeEvents events,
            BenefitYear benefit,
            ByProvince<ProvincialResidenceMapping> mappings) {
        var abroad = ResidenceInCanada.of(person).firstNotBackByEndOf(benefit.baseYear());
        var province = person.provinceOn(benefit.firstMonth().atDay(1));
        return Person.builder()
                .birthDate(person.getBirthDate())
                .province(province)
                .baseYearProvince(person.provinceOn(Years.lastDay(benefit.baseYear())))
                .netIncome(Money.ZERO)
                .marriedOrParentSince(marriedOrParentSince(person, dependants, events))
                .died(events.getDeath(person.getId()))
                .leftCanada(abroad.map(PeriodAbroad::getFrom).orElse(null))
                .returnedToCanada(abroad.flatMap(PeriodAbroad::findTo).orElse(null))
                .singlePayment(person.isProvincialCreditSinglePayment())
                .children(childrenOf(person.getId(), other, dependants, events, benefit))
                .residence(person.findProvincialHome()
                        .filter(home -> home.province() == province)
                        .map(home -> residence(home, mappings))
                        .orElse(null))
                .build();
    }

    private static Residence residence(ProvincialHome home, ByProvince<ProvincialResidenceMapping> mappings) {
        return Residence.builder()
                .provincial(mappings.get(home.province()).residence(home))
                .build();
    }

    /**
     * The request with the household's rent and property tax for the base year on the one who paid them, the occupant
     * (the plan's first taxpayer alive at the base year's end): of a couple who were qualified relations for only some
     * of the base year's months, with what of them was paid in those months, the year's pro-rated by month; and for a
     * person the occupant was a spouse of in the base year but the request doesn't name, theirs for the months
     * together, as a former partner's.
     */
    static SalesTaxCreditsRequest withResidenceCosts(
            SalesTaxCreditsRequest request,
            PersonId individual,
            @Nullable PersonId spouse,
            ResidenceCosts costs,
            List<Taxpayer> people,
            LifeEvents events) {
        if (costs.isNone()) {
            return request;
        }
        Year baseYear = request.getBenefitYear().baseYear();
        var occupant = occupant(people, events, baseYear);
        if (occupant == null) {
            return request;
        }
        if (occupant.equals(individual)) {
            return request.withIndividual(
                    withResidenceCosts(request.getIndividual(), costs, request.baseYearMonthsRelated()));
        }
        if (occupant.equals(spouse)) {
            return request.withSpouse(request.findSpouse()
                    .map(s -> withResidenceCosts(s, costs, request.baseYearMonthsRelated()))
                    .orElse(null));
        }
        int months = monthsRelated(request.getIndividual(), individual, occupant, people, events, baseYear);
        return months == 0
                ? request
                : request.withIndividual(withFormerPartner(request.getIndividual(), proRated(costs, months)));
    }

    private static Person withResidenceCosts(Person person, ResidenceCosts costs, int monthsRelated) {
        var residence = person
                .findResidence()
                .orElseGet(() -> Residence.builder().build())
                .toBuilder()
                .rent(costs.rent())
                .propertyTax(costs.propertyTax());
        if (monthsRelated > 0 && monthsRelated < 12) {
            residence.paidWhileRelated(proRated(costs, monthsRelated));
        }
        return person.withResidence(residence.build());
    }

    private static Person withFormerPartner(Person person, Payments paid) {
        var residence =
                person.findResidence().orElseGet(() -> Residence.builder().build());
        return person.withResidence(residence.withFormerPartner(paid));
    }

    private static Payments proRated(ResidenceCosts costs, int months) {
        return Payments.builder()
                .rent(costs.rent().times(months).dividedBy(12).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .propertyTax(
                        costs.propertyTax().times(months).dividedBy(12).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .build();
    }

    /** The base year's months the two were each other's qualified relation at the beginning of, over their unions. */
    private static int monthsRelated(
            Person person, PersonId id, PersonId other, List<Taxpayer> people, LifeEvents events, Year baseYear) {
        var partner = relation(
                people.stream().filter(p -> p.getId().equals(other)).findFirst().orElseThrow(), events, baseYear);
        return events.unions().stream()
                .filter(u -> (u.first().equals(id) && u.second().equals(other))
                        || (u.first().equals(other) && u.second().equals(id)))
                .mapToInt(u -> SalesTaxCreditsRequest.baseYearMonthsRelated(
                        baseYear,
                        person,
                        partner,
                        u.date(),
                        events.findSeparation(u).orElse(null)))
                .sum();
    }

    /** A spouse or partner the request doesn't name, as the qualified relation rule reads them. */
    private static Person relation(Taxpayer person, LifeEvents events, Year baseYear) {
        var abroad = ResidenceInCanada.of(person).firstNotBackByEndOf(baseYear);
        return Person.builder()
                .birthDate(person.getBirthDate())
                .netIncome(Money.ZERO)
                .died(events.getDeath(person.getId()))
                .leftCanada(abroad.map(PeriodAbroad::getFrom).orElse(null))
                .returnedToCanada(abroad.flatMap(PeriodAbroad::findTo).orElse(null))
                .build();
    }

    /**
     * The plan's first taxpayer alive at the end of the year, as the province's credits read a couple then (one dying
     * on December 31 isn't): the one the household's expenses are paid by then.
     */
    private static @Nullable PersonId occupant(List<Taxpayer> people, LifeEvents events, Year year) {
        LocalDate lastDay = Years.lastDay(year);
        for (int i = 0; i < people.size(); i++) {
            var id = people.get(i).getId();
            if (events.getDeath(id).isAfter(lastDay)) {
                return id;
            }
        }
        return null;
    }

    private static boolean listedBefore(PersonId first, PersonId second, List<Taxpayer> people) {
        for (int i = 0; i < people.size(); i++) {
            var id = people.get(i).getId();
            if (id.equals(first)) {
                return true;
            }
            if (id.equals(second)) {
                return false;
            }
        }
        return false;
    }

    /**
     * Their union over the benefit year: the latest formed by its last day, not separated before its base year's end,
     * both alive then (the province's credits read the couple at that end; one spouse a request, so a union formed
     * after a separation in that time leaves out the first).
     */
    static Optional<LifeEvent.Union> findUnion(PersonId id, LifeEvents events, BenefitYear benefit) {
        var unions = events.unions();
        if (unions.isEmpty()) {
            return Optional.empty();
        }
        LocalDate afterBaseYear = benefit.startYear().atDay(1);
        LocalDate last = benefit.firstMonth().plusMonths(11).atEndOfMonth();
        for (int i = unions.size() - 1; i >= 0; i--) {
            var u = unions.get(i);
            if ((u.first().equals(id) || u.second().equals(id))
                    && !u.date().isAfter(last)
                    && events.findSeparation(u)
                            .filter(s -> s.isBefore(afterBaseYear))
                            .isEmpty()
                    && !events.getDeath(u.first()).isBefore(afterBaseYear)
                    && !events.getDeath(u.second()).isBefore(afterBaseYear)) {
                return Optional.of(u);
            }
        }
        return Optional.empty();
    }

    /**
     * The one of the child's parents entitled to the amount for an eligible dependant (ITA s. 118(1)(b)) for it for the
     * base year, which s. 122.5(3.005)(c) reads: one who, at some time in the year, has no spouse and supports the child
     * in the home they live in (s. 118(1)(b)(i), (ii): "in that establishment"), which the plan says as the child
     * benefits' recipient at that time (living with it alone or in shared custody); not more than one (s. 118(4)(b)):
     * of two who could, the one they agree on (the dependant's eligibleDependantClaimantId), else neither. The months
     * are read at their beginning, the child's birth and the year's last day.
     */
    public static Optional<PersonId> eligibleDependantClaimant(Dependant child, LifeEvents events, Year baseYear) {
        if (child.getType() != Dependant.Type.CHILD || child.getBirthDate().isAfter(Years.lastDay(baseYear))) {
            return Optional.empty();
        }
        var agreed = child.findEligibleDependantClaimantId();
        if (agreed.isPresent()) {
            return agreed.filter(parent -> isEntitled(child, parent, events, baseYear));
        }
        PersonId entitled = null;
        for (var parent : events.parentsOf(child.getId())) {
            if (isEntitled(child, parent, events, baseYear)) {
                if (entitled != null) {
                    return Optional.empty();
                }
                entitled = parent;
            }
        }
        return Optional.ofNullable(entitled);
    }

    /** At the child's birth in the year, a month's beginning after it or the year's last day, alone with the child. */
    private static boolean isEntitled(Dependant child, PersonId parent, LifeEvents events, Year baseYear) {
        LocalDate born = child.getBirthDate();
        if (!born.isBefore(baseYear.atDay(1)) && livesAloneWith(child, parent, born, events)) {
            return true;
        }
        for (int month = 1; month <= 12; month++) {
            LocalDate day = baseYear.atMonth(month).atDay(1);
            if (!day.isBefore(born) && livesAloneWith(child, parent, day, events)) {
                return true;
            }
        }
        LocalDate last = Years.lastDay(baseYear);
        return livesAloneWith(child, parent, last, events) || widowedOn(child, parent, last, events);
    }

    /**
     * A parent whose spouse dies that day, the child living with the couple (either the child benefits' recipient):
     * unmarried for the rest of it, a time in the year (s. 118(1)(b)(i)(A)), the child then in the survivor's home, as
     * a death on the year's last day leaves them.
     */
    private static boolean widowedOn(Dependant child, PersonId parent, LocalDate day, LifeEvents events) {
        YearMonth month = YearMonth.from(day);
        return events.findSpouseOn(parent, day)
                .filter(spouse -> day.equals(events.deathIn(spouse, Year.from(day))))
                .filter(spouse -> ChildBenefitRequests.isRecipient(child, parent, month, events)
                        || ChildBenefitRequests.isRecipient(child, spouse, month, events))
                .isPresent();
    }

    private static boolean livesAloneWith(Dependant child, PersonId parent, LocalDate day, LifeEvents events) {
        return ChildBenefitRequests.isRecipient(child, parent, YearMonth.from(day), events)
                && events.findSpouseOn(parent, day).isEmpty();
    }

    /**
     * Since the first of their unions or children, a parent living with their child (assumed from the birth); a union
     * dated from the start of time, from their birth.
     */
    private static @Nullable LocalDate marriedOrParentSince(
            Taxpayer person, List<Dependant> dependants, LifeEvents events) {
        var id = person.getId();
        LocalDate birth = person.getBirthDate();
        LocalDate earliest = null;
        var unions = events.unions();
        for (int i = 0; i < unions.size(); i++) {
            var u = unions.get(i);
            if (u.first().equals(id) || u.second().equals(id)) {
                LocalDate since = max(u.date(), birth);
                if (earliest == null || since.isBefore(earliest)) {
                    earliest = since;
                }
            }
        }
        for (int i = 0; i < dependants.size(); i++) {
            var d = dependants.get(i);
            if (d.getType() == Dependant.Type.CHILD
                    && events.parentsOf(d.getId()).contains(id)) {
                LocalDate since = d.getBirthDate();
                if (earliest == null || since.isBefore(earliest)) {
                    earliest = since;
                }
            }
        }
        return earliest;
    }

    /**
     * The first taxpayer and their spouse and children as they stand over the start's benefit year, with the plan's
     * inflation; the incomes are the page's. None without a taxpayer.
     */
    public static Optional<SalesTaxCreditsRequest> pageRequest(
            List<Taxpayer> taxpayers,
            List<Dependant> dependants,
            LocalDate startDate,
            Rate inflation,
            LifeEvents events,
            ByProvince<ProvincialResidenceMapping> residenceMappings) {
        var benefitYear = BenefitYear.of(YearMonth.from(startDate));
        return taxpayers.stream()
                .findFirst()
                .map(person -> of(person, taxpayers, dependants, events, benefitYear, residenceMappings).toBuilder()
                        .inflationRate(inflation)
                        .build());
    }
}
