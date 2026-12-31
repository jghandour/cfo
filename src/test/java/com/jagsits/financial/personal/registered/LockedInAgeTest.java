package com.jagsits.financial.personal.registered;

import java.time.LocalDate;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A February 29 birthday's age on an application signed in a common year: reached on February 28 (for Ontario's
 * Regulation 909, the Legislation Act, 2006 s. 89(7), 90: registered/locked-in/on.json), as Person.ageOn has it.
 * Reached here, not by a scenario: the projection signs on January 1, where the two readings agree.
 */
class LockedInAgeTest implements WithAssertions {

    private static final LocalDate BORN = LocalDate.parse("1972-02-29");

    @Test
    void aLeapDayBirthdayIsReachedOnFebruary28() {
        var onApplication = DefaultLockedInRules.AgeTest.ON_APPLICATION;

        assertThat(onApplication.age(BORN, LocalDate.parse("2027-02-27"))).isEqualTo(54);
        assertThat(onApplication.age(BORN, LocalDate.parse("2027-02-28"))).isEqualTo(55);
        assertThat(onApplication.age(BORN, LocalDate.parse("2028-02-28"))).isEqualTo(55);
        assertThat(onApplication.age(BORN, LocalDate.parse("2028-02-29"))).isEqualTo(56);
        // A day before the birth is no age at all.
        assertThat(onApplication.age(BORN, LocalDate.parse("1972-02-28"))).isZero();
    }
}
