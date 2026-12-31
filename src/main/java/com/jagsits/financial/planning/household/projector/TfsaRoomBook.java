package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.registered.TfsaCalculator;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Person;
import com.jagsits.financial.planning.person.ResidenceInCanada;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.Month;
import java.time.Year;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * Each person's TFSA room and excess year to year, as the TFSA calculator works them out: the year's dollar limit
 * (from 18, while resident in Canada at any time in the year) and last year's withdrawals added, an excess taxed
 * monthly until withdrawals or new room clear it. Deposits stop at the room, so an excess comes from a negative
 * starting room.
 */
final class TfsaRoomBook implements RoomBook<RoomBook.TfsaStatement> {

    private final TfsaCalculator calculator;
    private final InflationIndex inflation;
    private final LifeEvents events;
    private final Year startYear;
    private final List<PersonId> everyone;
    private final Map<PersonId, Money> room = new HashMap<>();
    private final Map<PersonId, Money> withdrawnLastYear = new HashMap<>();
    private final Map<PersonId, Money> excessTax = new HashMap<>();
    private final Map<PersonId, Money> limitsCache = new HashMap<>();
    private final Map<PersonId, TfsaStatement> closed = new HashMap<>();

    private Year year;
    private boolean firstYear;

    TfsaRoomBook(
            TfsaCalculator calculator,
            InflationIndex inflation,
            LifeEvents events,
            List<? extends Person> people,
            Year startYear) {
        this.year = startYear;
        this.startYear = startYear;
        this.firstYear = true;
        this.calculator = calculator;
        this.inflation = inflation;
        this.events = events;
        this.everyone = people.stream().map(Person::getId).toList();
        for (var person : people) {
            Money openingRoom = switch (person) {
                case Taxpayer taxpayer -> taxpayer.getOpening().getTfsaRoom();
                case Dependant dep ->
                    dep.isAliveIn(startYear) && dep.ageIn(startYear) >= 0
                            ? calculator
                                    .calculate(TfsaRequests.forLimit(startYear, dep.getBirthDate(), true, inflation))
                                    .dollarLimit()
                            : Money.ZERO;
            };
            room.put(person.getId(), openingRoom);
            withdrawnLastYear.put(person.getId(), Money.ZERO);
        }
    }

    @Override
    public void startYear(Year year) {
        this.year = year;
        this.firstYear = year.equals(startYear);
        excessTax.clear();
        everyone.forEach(id -> excessTax.put(id, Money.ZERO));
        limitsCache.clear();
        closed.clear();
    }

    /**
     * The room the year adds to last year's: its dollar limit and last year's withdrawals; none in the plan's first
     * year, whose opening room is January 1's (the year's limit and withdrawals already in it).
     */
    Money added(Person person) {
        if (firstYear) {
            return Money.ZERO;
        }
        return limit(person).plus(getRequired(withdrawnLastYear, person.getId()));
    }

    Money remaining(Person person, Money deposited) {
        return getRequired(room, person.getId())
                .plus(added(person))
                .minus(deposited)
                .atLeastZero();
    }

    /**
     * The calculator's tax on the year's excess (RC243 Schedule A), from firstMonth (months before the projection start
     * aren't counted) while the person is alive: the year's deposits on January 1 (they stop at room, so an excess is
     * the opening's), each month's withdrawals on its first day, so a month is charged before its withdrawals reduce
     * the excess.
     */
    Map<PersonId, Money> excessTax(
            List<? extends Person> people,
            int firstMonth,
            Function<PersonId, Money> deposited,
            BiFunction<PersonId, Month, Money> withdrawn) {
        var owed = new LinkedHashMap<PersonId, Money>();
        for (var person : people) {
            var id = person.getId();
            Money tax = Money.ZERO;
            if (isAlive(person, year)) {
                Money opening = getRequired(room, id);
                Money unusedRoom = firstYear ? opening.minus(limitAsResident(person)) : opening;
                Money lastYearDist = firstYear ? Money.ZERO : getRequired(withdrawnLastYear, id);
                var request = TfsaRequests.forYear(
                        year,
                        person.getBirthDate(),
                        isResidentIn(person, year),
                        inflation,
                        TfsaRequests.Activity.builder()
                                .unusedRoom(unusedRoom)
                                .distributionsLastYear(lastYearDist)
                                .deposited(deposited.apply(id))
                                .withdrawnByMonth(month -> withdrawn.apply(id, month))
                                .build());
                tax = calculator.calculate(request).months().stream()
                        .filter(m -> m.month().getValue() >= firstMonth)
                        .map(TfsaCalculator.MonthExcess::tax)
                        .reduce(Money.ZERO, Money::plus);
            }
            excessTax.put(id, tax);
            if (tax.isPositive()) {
                owed.put(id, tax);
            }
        }
        return owed;
    }

    void close(Person person, Money deposited, Money withdrawn) {
        var id = person.getId();
        var tfsa = TfsaStatement.of(
                getRequired(room, id), added(person), deposited, withdrawn, getRequired(excessTax, id));
        room.put(id, tfsa.roomRemaining());
        withdrawnLastYear.put(id, withdrawn);
        closed.put(id, tfsa);
    }

    @Override
    public TfsaStatement room(PersonId personId) {
        return getRequired(closed, personId);
    }

    /** The calculator's dollar limit for the year, none for someone not alive in it; asked once a person-year. */
    private Money limit(Person person) {
        if (!isAlive(person, year)) {
            return Money.ZERO;
        }
        return limitsCache.computeIfAbsent(
                person.getId(),
                _ -> calculator
                        .calculate(TfsaRequests.forLimit(
                                year, person.getBirthDate(), isResidentIn(person, year), inflation))
                        .dollarLimit());
    }

    /**
     * The limit the excess's room takes (s. 207.01(1) "excess TFSA amount" D: residence alone, no age): the room at the
     * year's start of a request with nothing else in it.
     */
    private Money limitAsResident(Person person) {
        return calculator
                .calculate(TfsaRequests.forLimit(year, person.getBirthDate(), isResidentIn(person, year), inflation))
                .roomAtStartOfYear();
    }

    private boolean isAlive(Person person, Year year) {
        return switch (person) {
            case Taxpayer taxpayer -> events.isAlive(taxpayer.getId(), year);
            case Dependant dep -> dep.isAliveIn(year) && dep.ageIn(year) >= 0;
        };
    }

    private static boolean isResidentIn(Person person, Year year) {
        return switch (person) {
            case Taxpayer taxpayer -> ResidenceInCanada.of(taxpayer).residentAtAnyTimeIn(year);
            case Dependant _ -> true;
        };
    }

    Snapshot snapshot() {
        return new Snapshot(new HashMap<>(room), new HashMap<>(withdrawnLastYear));
    }

    void restore(Snapshot snapshot) {
        room.clear();
        room.putAll(snapshot.room);
        withdrawnLastYear.clear();
        withdrawnLastYear.putAll(snapshot.withdrawnLastYear);
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    static final class Snapshot {
        private final Map<PersonId, Money> room;
        private final Map<PersonId, Money> withdrawnLastYear;
    }
}
