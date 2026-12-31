package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.funding.DividendCapacity;
import com.jagsits.financial.planning.funding.DividendReceived;
import com.jagsits.financial.planning.household.funding.DividendSplit;
import com.jagsits.financial.planning.household.funding.FundingClass;
import com.jagsits.financial.planning.household.funding.TosiFree;
import java.time.LocalDate;
import java.util.*;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A corporation's dividends of a kind (its draws, or its top-ups), each typed when it was paid (s. 89(14), s.
 * 83(2)), by whom it was paid to and day: a class's, each of its holders' parts of each dividend's kinds as the
 * dividend was split among them when paid ({@link FundingClass#split}: what each holder is paid), or a person's,
 * where it's on no class. Each holder reads their own dividend's types, so a later dividend to someone else never
 * moves them.
 */
@RequiredArgsConstructor
final class TypedDividends {

    static final TypedDividends NONE = new TypedDividends(Map.of(), Map.of());

    private final Map<FundingClass, SortedMap<LocalDate, Map<PartyId, Dividends>>> onClasses;
    private final Map<PersonId, SortedMap<LocalDate, Dividends>> toPeople;

    static TypedDividends empty() {
        return new TypedDividends(new LinkedHashMap<>(), new LinkedHashMap<>());
    }

    void onClass(FundingClass c, LocalDate date, Map<PartyId, Dividends> split) {
        onClasses.computeIfAbsent(c, _ -> new TreeMap<>()).merge(date, split, TypedDividends::plus);
    }

    void to(PersonId personId, LocalDate date, Dividends types) {
        toPeople.computeIfAbsent(personId, _ -> new TreeMap<>()).merge(date, types, Dividends::plus);
    }

    /** As though these were declared on the class on the day too, this left as it is. */
    TypedDividends withOnClass(FundingClass c, LocalDate date, Map<PartyId, Dividends> split) {
        var classes = new LinkedHashMap<>(onClasses);
        var days = new TreeMap<>(onClasses.getOrDefault(c, Collections.emptySortedMap()));
        days.merge(date, split, TypedDividends::plus);
        classes.put(c, days);
        return new TypedDividends(classes, toPeople);
    }

    private static Map<PartyId, Dividends> plus(Map<PartyId, Dividends> a, Map<PartyId, Dividends> b) {
        var sum = new LinkedHashMap<>(a);
        b.forEach((holder, kinds) -> sum.merge(holder, kinds, Dividends::plus));
        return sum;
    }

    /** As though these were paid the person on the day too, this left as it is. */
    TypedDividends withTo(PersonId personId, LocalDate date, Dividends types) {
        var people = new LinkedHashMap<>(toPeople);
        var days = new TreeMap<>(toPeople.getOrDefault(personId, Collections.emptySortedMap()));
        days.merge(date, types, Dividends::plus);
        people.put(personId, days);
        return new TypedDividends(onClasses, people);
    }

    /** The days any of these was paid on, added to {@code into}. */
    void days(SortedSet<LocalDate> into) {
        onClasses.values().forEach(days -> into.addAll(days.keySet()));
        toPeople.values().forEach(days -> into.addAll(days.keySet()));
    }

    /** Those paid from {@code from} through {@code through}, to read (a view of these). */
    TypedDividends within(LocalDate from, LocalDate through) {
        var classes = new LinkedHashMap<FundingClass, SortedMap<LocalDate, Map<PartyId, Dividends>>>();
        onClasses.forEach((c, days) -> classes.put(c, days.subMap(from, through.plusDays(1))));
        var people = new LinkedHashMap<PersonId, SortedMap<LocalDate, Dividends>>();
        toPeople.forEach((person, days) -> people.put(person, days.subMap(from, through.plusDays(1))));
        return new TypedDividends(classes, people);
    }

    /**
     * The day's dividends with capital in them paid the holder ({@code holderId}; none: the taxpayers, on a class
     * or on none), each a slot to retype.
     */
    void capitalOn(LocalDate day, @Nullable PartyId holderId, List<Slot> into) {
        if (holderId == null) {
            toPeople.forEach((person, days) -> {
                var paid = days.get(day);
                if (paid != null && paid.capital().isPositive()) {
                    into.add(Slot.builder()
                            .typed(this)
                            .holder(person)
                            .day(day)
                            .paid(paid)
                            .build());
                }
            });
        }
        onClasses.forEach((c, days) -> {
            var split = days.get(day);
            if (split == null) {
                return;
            }
            split.forEach((holder, paid) -> {
                boolean theirs = holderId == null
                        ? holder.findPerson().filter(c.holders()::containsKey).isPresent()
                        : holder.equals(holderId);
                if (theirs && paid.capital().isPositive()) {
                    into.add(Slot.builder()
                            .typed(this)
                            .onClass(c)
                            .holder(holder)
                            .day(day)
                            .paid(paid)
                            .build());
                }
            });
        });
    }

    /**
     * Each taxpayer's dividends of the payer's of each day, as typed: theirs on no class, then their parts of each
     * class's, in the order {@link #capitalOn} takes them as slots.
     */
    void receipts(CorporationId payerId, List<DividendReceived> into) {
        toPeople.forEach((person, days) -> days.forEach((day, types) -> into.add(DividendReceived.builder()
                .personId(person)
                .payerId(payerId)
                .date(day)
                .dividends(types)
                .build())));
        onClasses.forEach((c, days) -> days.forEach((day, split) -> split.forEach((holder, paid) -> holder.findPerson()
                .filter(c.holders()::containsKey)
                .ifPresent(person -> into.add(DividendReceived.builder()
                        .personId(person)
                        .payerId(payerId)
                        .date(day)
                        .shareClassId(c.shareClassId())
                        .dividends(paid)
                        .build())))));
    }

    /** The slot's capital less what moved, paid as the types it moved to. */
    void retype(Slot slot, Dividends moved) {
        var was = slot.paid();
        var now = was.toBuilder()
                .capital(was.capital().minus(moved.total()))
                .eligible(was.eligible().plus(moved.eligible()))
                .nonEligible(was.nonEligible().plus(moved.nonEligible()))
                .build();
        var c = slot.onClass();
        if (c == null) {
            getRequired(toPeople, (PersonId) slot.holder()).put(slot.day(), now);
            return;
        }
        var days = getRequired(onClasses, c);
        var split = new LinkedHashMap<>(getRequired(days, slot.day()));
        split.put(slot.holder(), now);
        days.put(slot.day(), split);
    }

    /**
     * The other holders' parts of the dividends on the classes, as each was split among the holders when paid: from the
     * day where one is given.
     */
    Money othersPart(@Nullable LocalDate from) {
        Money total = Money.ZERO;
        for (var byClass : onClasses.entrySet()) {
            var c = byClass.getKey();
            var days = from == null ? byClass.getValue() : byClass.getValue().tailMap(from);
            for (var split : days.values()) {
                for (var part : split.entrySet()) {
                    if (!c.heldByTaxpayer(part.getKey())) {
                        total = total.plus(part.getValue().total());
                    }
                }
            }
        }
        return total;
    }

    /**
     * Each other holder's part of the draws and top-ups on the corporation's classes, as the corporation books it
     * (DividendSplit.toOthers) and the trusts receive it (trustReceipts): one iteration, so the two can't differ. Each
     * holder's part is its parts of the kinds of the dividends it's paid, as each was split when paid.
     */
    static List<DividendSplit.ToHolder> toOthers(
            DividendCapacity capacity, TypedDividends drawsTyped, TypedDividends topUpsTyped) {
        var toOthers = new ArrayList<DividendSplit.ToHolder>();
        toOthers(capacity, drawsTyped, toOthers);
        toOthers(capacity, topUpsTyped, toOthers);
        return toOthers;
    }

    private static void toOthers(
            DividendCapacity capacity, TypedDividends typed, List<DividendSplit.ToHolder> toOthers) {
        typed.onClasses.forEach((c, days) -> days.forEach((day, split) -> split.forEach((holder, part) -> {
            if (!c.heldByTaxpayer(holder)) {
                toOthers.add(toHolder(capacity, c, holder, day, part));
            }
        })));
    }

    /** A holder's part of a dividend, of its types as elected, at the cent. */
    private static DividendSplit.ToHolder toHolder(
            DividendCapacity capacity, FundingClass c, PartyId holder, LocalDate day, Dividends part) {
        return DividendSplit.ToHolder.builder()
                .holderId(holder)
                .shareClassId(c.shareClassId())
                .date(day)
                .dividends(atTheCent(capacity.elected(day, part)))
                .elected(capacity.electedOf(day, part))
                .build();
    }

    /**
     * Each taxpayer's part of the dividends of the types of each they were paid: their parts of each class's dividends'
     * kinds, as each was split when paid, and their own where on no class; the household's of each day added to
     * {@code byDate}.
     */
    static Map<PersonId, Dividends> typesReceived(TypedDividends typed, SortedMap<LocalDate, Dividends> byDate) {
        var received = new LinkedHashMap<PersonId, Dividends>();
        typed.onClasses.forEach((c, days) -> days.forEach((day, split) -> split.forEach((holder, part) ->
                holder.findPerson().filter(c.holders()::containsKey).ifPresent(person -> {
                    received.merge(person, part, Dividends::plus);
                    byDate.merge(day, part, Dividends::plus);
                }))));
        typed.toPeople.forEach((person, days) -> days.forEach((day, types) -> {
            received.merge(person, types, Dividends::plus);
            byDate.merge(day, types, Dividends::plus);
        }));
        return received;
    }

    /**
     * For each taxpayer paid on any day in these dividends, records whether they received a dividend on a TOSI-free day
     * or a non-TOSI-free day, and sums the elected dividends received on non-TOSI-free days.
     */
    static void splitByDate(
            TypedDividends typed,
            TosiFree tosiFree,
            DividendCapacity capacity,
            Map<PersonId, Dividends> onSplitDays,
            Set<PersonId> hasFreeDay,
            Set<PersonId> hasSplitDay) {
        typed.onClasses.forEach((c, days) -> days.forEach((day, split) -> split.forEach((holder, part) ->
                holder.findPerson().filter(c.holders()::containsKey).ifPresent(person -> {
                    if (!part.total().isPositive()) {
                        return;
                    }
                    if (tosiFree.isFree(person, day)) {
                        hasFreeDay.add(person);
                    } else {
                        hasSplitDay.add(person);
                        onSplitDays.merge(person, atTheCent(capacity.elected(day, part)), Dividends::plus);
                    }
                }))));
        typed.toPeople.forEach((person, days) -> days.forEach((day, types) -> {
            if (!types.total().isPositive()) {
                return;
            }
            if (tosiFree.isFree(person, day)) {
                hasFreeDay.add(person);
            } else {
                hasSplitDay.add(person);
                onSplitDays.merge(person, atTheCent(capacity.elected(day, types)), Dividends::plus);
            }
        }));
    }

    /** Each taxpayer holder's part of each class's dividends of each day (receivedOn). */
    void receivedOn(List<DividendSplit.ReceivedOn> into) {
        onClasses.forEach((c, days) -> days.forEach((day, split) -> receivedOn(c, day, split, into)));
    }

    /** What each taxpayer holder was paid of the class's dividends on the day: the sum of their parts. */
    static void receivedOn(
            FundingClass c, LocalDate day, Map<PartyId, Dividends> split, List<DividendSplit.ReceivedOn> receivedOn) {
        taxpayersPaid(c, split)
                .forEach((holder, part) -> receivedOn.add(DividendSplit.ReceivedOn.builder()
                        .personId(holder)
                        .shareClassId(c.shareClassId())
                        .date(day)
                        .amount(part)
                        .build()));
    }

    /** What a dividend on the class split among its holders pays each taxpayer holder: the sum of their parts. */
    static Map<PersonId, Money> taxpayersPaid(FundingClass c, Map<PartyId, Dividends> split) {
        var holders = c.holders();
        var paid = LinkedHashMap.<PersonId, Money>newLinkedHashMap(holders.size());
        for (var entry : split.entrySet()) {
            if (entry.getKey() instanceof PersonId person && holders.containsKey(person)) {
                paid.put(person, entry.getValue().total());
            }
        }
        return paid;
    }

    /** The types to the cent, rounded as they add up: their total to the cent. */
    static Dividends atTheCent(Dividends d) {
        Money capital = d.capital();
        Money eligible = d.capital().plus(d.eligible()).minus(capital);
        return Dividends.builder()
                .capital(capital)
                .eligible(eligible)
                .nonEligible(d.total().minus(capital).minus(eligible))
                .build();
    }

    /** A dividend of a day as typed: paid a person on no class ({@code onClass} none), or a holder's part of a class's. */
    @Builder
    record Slot(TypedDividends typed, @Nullable FundingClass onClass, PartyId holder, LocalDate day, Dividends paid) {}
}
