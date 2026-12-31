package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.MonthPeriod;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest.MaritalStatusChange.Status;
import com.jagsits.financial.personal.benefit.child.ChildBenefitRules;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.OasPension;
import com.jagsits.financial.planning.person.ResidenceInCanada;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

/**
 * Each recipient's child benefits request for a benefit year as the plan has it, its spouses and marital status changes
 * among it, their incomes left for the projection to complete: what the account projector asks the calculator, and what
 * the child benefits page fills from the plan.
 */
public final class ChildBenefitRequests {

    private ChildBenefitRequests() {}

    /**
     * A month's benefits are the eligible individual's "at the beginning of the month" (ITA s. 122.61(1)), the first of
     * the child's parents alive then: a parent's death passes the child to the next from the month after it. In a month
     * of the child's shared custody, each of its parents alive then, each a shared-custody parent (s. 122.6), while both
     * are. A recipient's period of non-residence in the plan's OAS (its first ceasing to reside that reaches the
     * benefit year) is the request's: the children are taken to go with them.
     */
    public static Map<PersonId, ChildBenefitRequest> of(
            Year benefitYear,
            Function<PersonId, Province> province,
            Function<PersonId, List<PeriodAbroad>> periodsAbroad,
            Rate inflation,
            List<Dependant> dependants,
            LifeEvents events) {
        var months = BenefitYear.starting(benefitYear).months();
        var childrenByRecipient = new LinkedHashMap<PersonId, List<ChildBenefitRequest.Child>>();
        for (var child : dependants) {
            if (child.getType() != Dependant.Type.CHILD) {
                continue;
            }
            var recipients = months.stream()
                    .map(month -> recipientsIn(child, month, events))
                    .toList();
            recipients.stream()
                    .flatMap(List::stream)
                    .distinct()
                    .forEach(recipient -> childrenByRecipient
                            .computeIfAbsent(recipient, _ -> new ArrayList<>())
                            .add(child(
                                    child,
                                    recipient,
                                    months,
                                    recipients,
                                    child.findLastYear().map(Years::lastDay).orElse(null),
                                    events)));
        }
        var built = new LinkedHashMap<PersonId, ChildBenefitRequest>();
        childrenByRecipient.forEach((recipient, children) -> {
            var abroad = ResidenceInCanada.of(periodsAbroad.apply(recipient)).firstNonResidentAtStartOfAny(months);
            var request = ChildBenefitRequest.builder()
                    .benefitYear(BenefitYear.starting(benefitYear))
                    .netIncome(Money.ZERO)
                    .inflationRate(inflation)
                    .province(province.apply(recipient))
                    .leftCanada(abroad.map(PeriodAbroad::getFrom).orElse(null))
                    .returnedToCanada(abroad.flatMap(PeriodAbroad::findTo).orElse(null))
                    .children(children)
                    .build();
            built.put(recipient, withCohabitation(request, recipient, events, ChildBenefitRequests::incomesLeftOut));
        });
        return built;
    }

    /**
     * The recipient's cohabiting spouse at the base year's end and each change of who it is after the base year that
     * the benefit year's months can reach (RC65's statuses): a union, married or common-law; a separation, dated its
     * first day apart; the spouse's death. Each spouse's incomes are {@code incomes}'.
     */
    static ChildBenefitRequest withCohabitation(
            ChildBenefitRequest request,
            PersonId recipient,
            LifeEvents events,
            Function<PersonId, ChildBenefitRequest.Spouse> incomes) {
        var benefitYear = request.getBenefitYear();
        LocalDate baseYearEnd = Years.lastDay(benefitYear.baseYear());
        var initialSpouse = events.findSpouseAtEndOf(recipient, baseYearEnd);
        var spouse = initialSpouse;
        var maritalStatusChanges = new ArrayList<ChildBenefitRequest.MaritalStatusChange>();
        // A change counts from the month after it.
        LocalDate last = benefitYear.months().getLast().minusMonths(1).atEndOfMonth();
        var changes = events.between(baseYearEnd.plusDays(1), last).stream()
                .sorted(Comparator.comparing(LifeEvent::date).thenComparing(ChildBenefitRequests::unionsLast))
                .toList();
        for (var event : changes) {
            var cohabiting = spouse;
            var change = switch (event) {
                case LifeEvent.Union u
                when cohabiting.isEmpty()
                        && (u.first().equals(recipient) || u.second().equals(recipient)) -> {
                    var partner = u.first().equals(recipient) ? u.second() : u.first();
                    spouse = Optional.of(partner);
                    yield Optional.of(statusChange(u.commonLaw() ? Status.LIVING_COMMON_LAW : Status.MARRIED, u.date())
                            .spouse(incomes.apply(partner))
                            .build());
                }
                case LifeEvent.Separation s
                when cohabiting.filter(p -> isCouple(s, recipient, p)).isPresent() -> {
                    spouse = Optional.empty();
                    yield Optional.of(statusChange(Status.SEPARATED, s.date()).build());
                }
                case LifeEvent.Death d
                when cohabiting.filter(d.personId()::equals).isPresent() -> {
                    spouse = Optional.empty();
                    yield Optional.of(statusChange(Status.WIDOWED, d.date()).build());
                }
                default -> Optional.<ChildBenefitRequest.MaritalStatusChange>empty();
            };
            change.ifPresent(maritalStatusChanges::add);
        }
        return request.toBuilder()
                .spouse(initialSpouse.map(incomes).orElse(null))
                .maritalStatusChanges(maritalStatusChanges)
                .build();
    }

    private static ChildBenefitRequest.MaritalStatusChange.MaritalStatusChangeBuilder statusChange(
            Status status, LocalDate date) {
        return ChildBenefitRequest.MaritalStatusChange.builder().status(status).date(date);
    }

    /** On one day, a separation or a death ends the cohabitation before a union starts the next. */
    private static boolean unionsLast(LifeEvent event) {
        return switch (event) {
            case LifeEvent.Union _ -> true;
            default -> false;
        };
    }

    /** The page's to fill in. */
    @SuppressWarnings("unused") // Every spouse's alike.
    private static ChildBenefitRequest.Spouse incomesLeftOut(PersonId spouse) {
        return ChildBenefitRequest.Spouse.builder().netIncome(Money.ZERO).build();
    }

    private static boolean isCouple(LifeEvent.Separation separation, PersonId a, PersonId b) {
        return (separation.first().equals(a) && separation.second().equals(b))
                || (separation.first().equals(b) && separation.second().equals(a));
    }

    /**
     * The child in {@code recipient}'s request: the runs of months they are its eligible individual (none where they
     * are in all of them), so a parent paid in the shared months and again after the other's death isn't paid between,
     * and the runs of those months it is shared.
     */
    private static ChildBenefitRequest.Child child(
            Dependant child,
            PersonId recipient,
            List<YearMonth> months,
            List<List<PersonId>> recipients,
            @Nullable LocalDate died,
            LifeEvents events) {
        var theirs = IntStream.range(0, months.size())
                .filter(i -> recipients.get(i).contains(recipient))
                .mapToObj(months::get)
                .toList();
        var shared =
                theirs.stream().filter(month -> isShared(child, month, events)).toList();
        return ChildBenefitRequest.Child.builder()
                .name(child.getName())
                .birthDate(child.getBirthDate())
                .died(died)
                .eligibleImmediatelyBeforeDeath(
                        died == null ? null : isRecipient(child, recipient, YearMonth.from(died), events))
                .disabilityTaxCredit(child.isDisabilityTaxCredit())
                .eligible(theirs.size() == months.size() ? List.of() : MonthPeriod.runsOf(theirs, months.getLast()))
                .sharedCustody(MonthPeriod.runsOf(shared, months.getLast()))
                .build();
    }

    /**
     * The child as {@code recipient}'s requests have it over {@code months} (any months, a benefit year's or more), with
     * {@code died}, the death the plan gives it; none where they are its recipient in none of them.
     */
    public static Optional<ChildBenefitRequest.Child> child(
            Dependant child, PersonId recipient, List<YearMonth> months, @Nullable LocalDate died, LifeEvents events) {
        var recipients =
                months.stream().map(month -> recipientsIn(child, month, events)).toList();
        if (recipients.stream().noneMatch(those -> those.contains(recipient))) {
            return Optional.empty();
        }
        return Optional.of(child(child, recipient, months, recipients, died, events));
    }

    /**
     * The months in {@code span} that {@code rules.countedMonths} counts for {@code child} while the recipient is
     * resident in Canada across every period of non-residence in {@code abroad}.
     */
    public static Set<YearMonth> countedWhileResident(
            List<YearMonth> span, ChildBenefitRequest.Child child, List<PeriodAbroad> abroad, ChildBenefitRules rules) {
        var residences = abroad.isEmpty()
                ? List.of(ChildBenefitRequest.builder().netIncome(Money.ZERO).build())
                : abroad.stream()
                        .map(period -> ChildBenefitRequest.builder()
                                .netIncome(Money.ZERO)
                                .leftCanada(period.getFrom())
                                .returnedToCanada(period.findTo().orElse(null))
                                .build())
                        .toList();
        var counted = new HashSet<>(span);
        residences.forEach(residence -> counted.retainAll(rules.countedMonths(residence, child)));
        return counted;
    }

    public static List<PersonId> recipientsIn(Dependant child, YearMonth month, LifeEvents events) {
        if (child.getType() != Dependant.Type.CHILD) {
            return List.of();
        }
        LocalDate start = month.atDay(1);
        var parents = events.parentsOf(child.getId());
        if (parents.isEmpty()) {
            return List.of();
        }
        if (!isShared(child, month, events)) {
            for (int i = 0; i < parents.size(); i++) {
                var parent = parents.get(i);
                if (!events.getDeath(parent).isBefore(start)) {
                    return List.of(parent);
                }
            }
            return List.of();
        }
        PersonId first = null;
        java.util.ArrayList<PersonId> many = null;
        for (int i = 0; i < parents.size(); i++) {
            var parent = parents.get(i);
            if (!events.getDeath(parent).isBefore(start)) {
                if (first == null) {
                    first = parent;
                } else {
                    if (many == null) {
                        many = new java.util.ArrayList<>(parents.size());
                        many.add(first);
                    }
                    many.add(parent);
                }
            }
        }
        if (many != null) {
            return many;
        }
        return first == null ? List.of() : List.of(first);
    }

    /** Whether {@code parent} is among {@link #recipientsIn}, worked out without its lists. */
    static boolean isRecipient(Dependant child, PersonId parent, YearMonth month, LifeEvents events) {
        if (child.getType() != Dependant.Type.CHILD) {
            return false;
        }
        LocalDate start = month.atDay(1);
        if (events.getDeath(parent).isBefore(start)) {
            return false;
        }
        var parents = events.parentsOf(child.getId());
        if (isShared(child, month, events)) {
            return parents.contains(parent);
        }
        for (var first : parents) {
            if (!events.getDeath(first).isBefore(start)) {
                return first.equals(parent);
            }
        }
        return false;
    }

    /**
     * In the plan's shared custody at the month's beginning, while it is "one of the two parents" who reside with the
     * child (s. 122.6 "shared-custody parent"): both of its parents in the plan alive then, or its one in the plan (the
     * other outside it). After a parent's death the survivor primarily fulfils the responsibility ((b)(i) of "eligible
     * individual").
     */
    static boolean isShared(Dependant child, YearMonth month, LifeEvents events) {
        if (!MonthPeriod.anyCovers(child.getSharedCustody(), month)) {
            return false;
        }
        var parents = events.parentsOf(child.getId());
        if (parents.size() < 2) {
            return true;
        }
        LocalDate start = month.atDay(1);
        for (int i = 0; i < parents.size(); i++) {
            if (events.getDeath(parents.get(i)).isBefore(start)) {
                return false;
            }
        }
        return true;
    }

    /**
     * The first recipient's request for the benefit year the plan starts in, as the projection makes each recipient's
     * (ChildBenefitRequests.of), or the first taxpayer's with no children; the family's income, the base year's before
     * the plan, is the page's.
     */
    public static ChildBenefitRequest pageRequest(
            List<Taxpayer> taxpayers,
            List<Dependant> dependants,
            LocalDate startDate,
            Rate inflation,
            LifeEvents events) {
        var first = taxpayers.getFirst();
        Year start = Year.from(startDate);
        BenefitYear benefitYear = BenefitYear.of(YearMonth.from(startDate));
        var requests = of(
                benefitYear.startYear(),
                id -> taxpayerIn(taxpayers, id).provinceIn(start),
                id -> taxpayerIn(taxpayers, id)
                        .findOas()
                        .map(OasPension::getPeriodsAbroad)
                        .orElse(List.of()),
                inflation,
                dependants,
                events);
        return requests.values().stream()
                .findFirst()
                .orElseGet(() -> ChildBenefitRequest.builder()
                        .benefitYear(benefitYear)
                        .netIncome(Money.ZERO)
                        .inflationRate(inflation)
                        .province(first.provinceIn(start))
                        .build());
    }

    private static Taxpayer taxpayerIn(List<Taxpayer> taxpayers, PersonId id) {
        return taxpayers.stream()
                .filter(p -> p.getId().equals(id))
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("No person with id " + id));
    }
}
