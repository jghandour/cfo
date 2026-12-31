package com.jagsits.financial.planning.projection.trust;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.projection.DatedPlan;
import com.jagsits.financial.planning.trust.Trust;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * A plan's trust's majority-interest beneficiaries (s. 251.1(3)), with whom s. 251.1(1)(g) affiliates it: a family
 * trust's beneficiaries are discretionary, each one ((4)(d)(i)); an alter ego or joint trust's are by their interests'
 * values. A person whose interests, with those of everyone affiliated with them, are worth more than half is one, their
 * own interest "if any": a beneficiary's spouse ((1)(a)) too.
 */
final class MajorityInterest {

    private MajorityInterest() {}

    /**
     * Whether the person is one on the day. An alter ego or joint trust's: one with an income interest alive on the day
     * holds it with their spouse's, all of its income ((3)(a)); else a capital beneficiary whose `interestValue`, with
     * their spouse's, is more than half the capital beneficiaries' alive on the day ((3)(b); one left out an equal share
     * of what the given leave, as association's (iii)).
     */
    static boolean on(Trust trust, PartyId beneficiary, LocalDate date, DatedPlan plan) {
        if (!TrustPayouts.isThere(beneficiary, date, plan)) {
            return false;
        }
        var alive = trust.getBeneficiaries().stream()
                .filter(b -> TrustPayouts.isThere(b.getBeneficiaryId(), date, plan))
                .toList();
        if (!trust.getTrustType().isLifetimeBenefit()) {
            var spouses = beneficiary
                    .findPerson()
                    .map(p -> plan.events().affiliatedSpousesOn(p, date))
                    .orElse(Set.of());
            return alive.stream()
                    .anyMatch(b -> b.getBeneficiaryId().equals(beneficiary) || spouses.contains(b.getBeneficiaryId()));
        }
        // An alter ego or joint trust names no corporation (LifetimeBenefitTrusts).
        var person = beneficiary.requirePerson();
        var spouses = plan.events().affiliatedSpousesOn(person, date);
        Predicate<Trust.Beneficiary> theirs =
                b -> b.getBeneficiaryId().equals(beneficiary) || spouses.contains(b.getBeneficiaryId());
        if (alive.stream().anyMatch(b -> b.isIncome() && theirs.test(b))) {
            return true;
        }
        var capital = alive.stream().filter(Trust.Beneficiary::isCapital).toList();
        var values = capitalValues(capital);
        BigDecimal all = BigDecimal.ZERO;
        BigDecimal held = BigDecimal.ZERO;
        for (var b : capital) {
            var value = values.getOrDefault(b.getBeneficiaryId(), BigDecimal.ZERO);
            all = all.add(value);
            if (theirs.test(b)) {
                held = held.add(value);
            }
        }
        return all.signum() > 0 && held.multiply(BigDecimal.TWO).compareTo(all) > 0;
    }

    /** Each capital beneficiary's `interestValue`; one left out an equal share of what the given leave. */
    private static Map<PersonId, BigDecimal> capitalValues(List<Trust.Beneficiary> capital) {
        BigDecimal left = BigDecimal.ONE;
        int unvalued = 0;
        for (var b : capital) {
            var value = b.findInterestValue();
            if (value.isPresent()) {
                left = left.subtract(value.get().value());
            } else {
                unvalued++;
            }
        }
        BigDecimal each = unvalued == 0
                ? BigDecimal.ZERO
                : left.max(BigDecimal.ZERO).divide(BigDecimal.valueOf(unvalued), MathContext.DECIMAL128);
        var values = new HashMap<PersonId, BigDecimal>();
        for (var b : capital) {
            values.merge(
                    b.getBeneficiaryId().requirePerson(),
                    b.findInterestValue().map(Rate::value).orElse(each),
                    BigDecimal::add);
        }
        return values;
    }

    /**
     * Its majority-interest groups of beneficiaries (s. 251.1(3)) at a time in the year, as {@link #in} finds its
     * beneficiaries: each group of beneficiaries whose interests, held by one person, would be worth more than half of
     * the income or the capital interests, and no smaller group of them would. A family trust's are each beneficiary
     * alone, each deemed to receive it all ((4)(d)(i)); an alter ego or joint trust's from its income beneficiaries
     * alive (their interests equal, the income all theirs) and its capital beneficiaries' values.
     */
    static List<Set<PartyId>> groups(Trust trust, Year year, DatedPlan plan) {
        if (Year.from(trust.getCreated()).isAfter(year)) {
            return List.of();
        }
        var found = new LinkedHashSet<Set<PartyId>>();
        for (var day : times(trust, year, plan)) {
            found.addAll(groupsOn(trust, day, plan));
        }
        return List.copyOf(found);
    }

    private static List<Set<PartyId>> groupsOn(Trust trust, LocalDate date, DatedPlan plan) {
        var alive = trust.getBeneficiaries().stream()
                .filter(b -> TrustPayouts.isThere(b.getBeneficiaryId(), date, plan))
                .toList();
        if (!trust.getTrustType().isLifetimeBenefit()) {
            return alive.stream()
                    .map(b -> Set.<PartyId>of(b.getBeneficiaryId()))
                    .distinct()
                    .toList();
        }
        var groups = new ArrayList<Set<PartyId>>();
        var income = new HashMap<PersonId, BigDecimal>();
        alive.stream()
                .filter(Trust.Beneficiary::isIncome)
                .forEach(b -> income.put(b.getBeneficiaryId().requirePerson(), BigDecimal.ONE));
        groups.addAll(minimalMajorities(income));
        groups.addAll(minimalMajorities(capitalValues(
                alive.stream().filter(Trust.Beneficiary::isCapital).toList())));
        return groups;
    }

    /** The groups worth more than half of all, none of whose members could be left out. */
    private static List<Set<PartyId>> minimalMajorities(Map<PersonId, BigDecimal> values) {
        var people = new ArrayList<>(values.keySet());
        var all = values.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        var groups = new ArrayList<Set<PartyId>>();
        if (all.signum() <= 0 || people.size() > 16) {
            return groups;
        }
        for (int mask = 1; mask < 1 << people.size(); mask++) {
            BigDecimal held = BigDecimal.ZERO;
            BigDecimal least = null;
            var group = new LinkedHashSet<PartyId>();
            for (int i = 0; i < people.size(); i++) {
                if ((mask & 1 << i) != 0) {
                    var value = values.getOrDefault(people.get(i), BigDecimal.ZERO);
                    held = held.add(value);
                    least = least == null || value.compareTo(least) < 0 ? value : least;
                    group.add(people.get(i));
                }
            }
            if (least != null
                    && held.multiply(BigDecimal.TWO).compareTo(all) > 0
                    && held.subtract(least).multiply(BigDecimal.TWO).compareTo(all) <= 0) {
                groups.add(Set.copyOf(group));
            }
        }
        return groups;
    }

    /**
     * Those who are one at a time in the year, as the year's other affiliations hold all year (the capital property
     * calculator's convention): its beneficiaries and their spouses, on its first day and after each of their deaths
     * in it (one alive then: a December 31 death's after it, the rest of that day); none before the trust is created.
     */
    static List<PartyId> in(Trust trust, Year year, DatedPlan plan) {
        if (Year.from(trust.getCreated()).isAfter(year)) {
            return List.of();
        }
        var candidates = new LinkedHashSet<PartyId>();
        trust.getBeneficiaries().forEach(b -> {
            candidates.add(b.getBeneficiaryId());
            b.getBeneficiaryId()
                    .findPerson()
                    .ifPresent(person -> candidates.addAll(plan.events().affiliatedSpouses(person, year)));
        });
        var times = times(trust, year, plan);
        LocalDate yearEnd = Years.lastDay(year);
        var majority = new ArrayList<PartyId>();
        for (var person : candidates) {
            if (times.stream()
                    .anyMatch(day -> (!day.isAfter(yearEnd) || TrustPayouts.isThere(person, yearEnd, plan))
                            && on(trust, person, day, plan))) {
                majority.add(person);
            }
        }
        return majority;
    }

    /**
     * The times in the year its beneficiaries are read at: its first day (or the trust's creation), each mid-year
     * birth of a dependant beneficiary, and after each death (or dependant {@code lifeExpectancy} end) in it of a
     * beneficiary or a beneficiary's spouse. The rest of a death's day is a time in the year too (s. 251.1(3): "at
     * that time"), the deceased's interest gone: read as the next day's start.
     */
    private static List<LocalDate> times(Trust trust, Year year, DatedPlan plan) {
        LocalDate start = trust.getCreated().isAfter(year.atDay(1)) ? trust.getCreated() : year.atDay(1);
        // A corporate beneficiary doesn't die.
        var candidates = new LinkedHashSet<PersonId>();
        trust.getBeneficiaries()
                .forEach(b -> b.getBeneficiaryId().findPerson().ifPresent(person -> {
                    candidates.add(person);
                    candidates.addAll(plan.events().affiliatedSpouses(person, year));
                }));
        var events = new TreeSet<LocalDate>();
        for (var person : candidates) {
            var dependant = plan.request().findDependant(person);
            if (dependant.isPresent()) {
                var birth = dependant.get().getBirthDate();
                if (Year.from(birth).equals(year) && birth.isAfter(start)) {
                    events.add(birth);
                }
                dependant
                        .get()
                        .findLastYear()
                        .filter(year::equals)
                        .ifPresent(last -> events.add(Years.lastDay(last).plusDays(1)));
                continue;
            }
            var death = plan.events().deathIn(person, year);
            if (death != null) {
                events.add(death.plusDays(1));
            }
        }
        var times = new ArrayList<LocalDate>();
        times.add(start);
        times.addAll(events);
        return times;
    }
}
