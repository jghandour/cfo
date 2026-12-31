package com.jagsits.financial.planning.person;

import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Boundaries of {@link Person#isInfirmIn(Year)} and {@link Dependant#findLastYear()} / {@link Dependant#isAliveIn(Year)}. */
class PersonInfirmityAndDependantTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId PAT = PersonId.of("pat");

    @Test
    void infirmityMatchesAnyOverlapWithTheCalendarYearOrPlainBoolean() {
        var booleanInfirm = taxpayer(true, null, null);
        assertThat(booleanInfirm.isInfirmIn(Year.of(2026))).isTrue();
        assertThat(booleanInfirm.isInfirmIn(Year.of(2030))).isTrue();

        var healthy = taxpayer(false, null, null);
        assertThat(healthy.isInfirmIn(Year.of(2026))).isFalse();

        // Single day on Dec 31 counts for that year and all following years when open-ended.
        var fromDec31 = dependant(false, LocalDate.parse("2027-12-31"), null);
        assertThat(fromDec31.isInfirmIn(Year.of(2026))).isFalse();
        assertThat(fromDec31.isInfirmIn(Year.of(2027))).isTrue();
        assertThat(fromDec31.isInfirmIn(Year.of(2028))).isTrue();

        // Single day on Jan 1 counts for that year and earlier years when only infirmTo is set.
        var toJan1 = taxpayer(false, null, LocalDate.parse("2027-01-01"));
        assertThat(toJan1.isInfirmIn(Year.of(2026))).isTrue();
        assertThat(toJan1.isInfirmIn(Year.of(2027))).isTrue();
        assertThat(toJan1.isInfirmIn(Year.of(2028))).isFalse();

        var boundedSingleDay = taxpayer(false, LocalDate.parse("2027-07-01"), LocalDate.parse("2027-07-01"));
        assertThat(boundedSingleDay.isInfirmIn(Year.of(2026))).isFalse();
        assertThat(boundedSingleDay.isInfirmIn(Year.of(2027))).isTrue();
        assertThat(boundedSingleDay.isInfirmIn(Year.of(2028))).isFalse();
    }

    @Test
    void dependantLifeExpectancyCapsLastYearAndAliveChecks() {
        var endless = Dependant.builder()
                .id(PAT)
                .type(Dependant.Type.PARENT_OR_GRANDPARENT)
                .birthDate(LocalDate.parse("1946-06-01"))
                .build();
        assertThat(endless.findLastYear()).isEmpty();
        assertThat(endless.isAliveIn(Year.of(2050))).isTrue();
        assertThat(endless.isAliveAfter(LocalDate.parse("2050-12-31"))).isTrue();

        var bounded = endless.toBuilder().lifeExpectancy(80).build();
        assertThat(bounded.findLastYear()).contains(Year.of(2026));
        assertThat(bounded.isAliveIn(Year.of(2026))).isTrue();
        assertThat(bounded.isAliveIn(Year.of(2027))).isFalse();
        assertThat(bounded.isAliveAfter(LocalDate.parse("2026-12-30"))).isTrue();
        assertThat(bounded.isAliveAfter(LocalDate.parse("2026-12-31"))).isFalse();
    }

    private static Taxpayer taxpayer(boolean infirm, LocalDate from, LocalDate to) {
        return Taxpayer.builder()
                .id(ALEX)
                .name("Alex")
                .birthDate(LocalDate.parse("1976-01-01"))
                .retirementDate(LocalDate.parse("2040-01-01"))
                .lifeExpectancy(85)
                .infirm(infirm)
                .infirmFrom(from)
                .infirmTo(to)
                .build();
    }

    private static Dependant dependant(boolean infirm, LocalDate from, LocalDate to) {
        return Dependant.builder()
                .id(PAT)
                .name("Pat")
                .type(Dependant.Type.PARENT_OR_GRANDPARENT)
                .birthDate(LocalDate.parse("1946-01-01"))
                .infirm(infirm)
                .infirmFrom(from)
                .infirmTo(to)
                .build();
    }
}
