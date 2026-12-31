package com.jagsits.financial.personal.attribution;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import java.time.LocalDate;
import java.util.List;
import java.util.NavigableSet;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * A designated person in respect of an individual (s. 74.5(5)), from a person's facts
 * ({@link CorporateAttributionRequest.Person}): their spouse or common-law partner, or under 18 and not dealing with
 * the individual at arm's length, or their niece or nephew. One is under 18 until the start of the 18th anniversary of
 * their birth (Interpretation Act s. 30). The calculator's test, which its callers ask rather than repeat.
 */
public final class Designation {

    private Designation() {}

    /** A designated person on the day (s. 74.5(5)), as s. 74.4(4)(b) and (c) ask it, a spouse living apart included. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(5)", name = "Designated person")
    public static boolean designatedOn(
            CorporateAttributionRequest.Person person, LocalDate day, int designatedPersonUnderAge) {
        return includes(person.getSpousePeriods(), day) || minor(person, day, designatedPersonUnderAge);
    }

    /**
     * A designated person on the day in respect of whom s. 74.4(2) includes an amount: not as a spouse the individual
     * lives separate and apart from by reason of a breakdown of their union (s. 74.5(4)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(4)", name = "Spouse living apart")
    public static boolean attributedOn(
            CorporateAttributionRequest.Person person, LocalDate day, int designatedPersonUnderAge) {
        boolean spouse = includes(person.getSpousePeriods(), day) && !includes(person.getLivingApartPeriods(), day);
        return spouse || minor(person, day, designatedPersonUnderAge);
    }

    /** Whether {@link #attributedOn} holds on a day from {@code first} to {@code last}, both included. */
    public static boolean attributedBetween(
            CorporateAttributionRequest.Person person, LocalDate first, LocalDate last, int designatedPersonUnderAge) {
        var days = new TreeSet<LocalDate>();
        days.add(first);
        days.addAll(changes(person, designatedPersonUnderAge).subSet(first, false, last, true));
        return days.stream().anyMatch(day -> attributedOn(person, day, designatedPersonUnderAge));
    }

    /**
     * The days a designation may change: turning {@code designatedPersonUnderAge}, and each period's first day and
     * the day after its last.
     */
    static NavigableSet<LocalDate> changes(CorporateAttributionRequest.Person person, int designatedPersonUnderAge) {
        var days = new TreeSet<LocalDate>();
        days.add(person.getBirthDate().plusYears(designatedPersonUnderAge));
        Stream.concat(person.getSpousePeriods().stream(), person.getLivingApartPeriods().stream())
                .forEach(dates -> {
                    days.add(dates.getStartDate());
                    days.add(dates.getEndDate().plusDays(1));
                });
        return days;
    }

    private static boolean minor(
            CorporateAttributionRequest.Person person, LocalDate day, int designatedPersonUnderAge) {
        return day.isBefore(person.getBirthDate().plusYears(designatedPersonUnderAge))
                && (!person.isAtArmsLength() || person.isNieceOrNephew());
    }

    private static boolean includes(List<CorporateAttributionRequest.Dates> periods, LocalDate day) {
        return periods.stream().anyMatch(p -> !day.isBefore(p.getStartDate()) && !day.isAfter(p.getEndDate()));
    }
}
