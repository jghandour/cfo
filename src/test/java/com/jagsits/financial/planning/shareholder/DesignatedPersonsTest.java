package com.jagsits.financial.planning.shareholder;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.personal.attribution.CorporateAttributionBeanConfig;
import com.jagsits.financial.personal.attribution.Designation;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * s. 74.5(5)'s designated person and s. 74.5(4)'s living apart, worked from the Act (ITA s. 74.5(4), (5), s. 248(1)
 * "common-law partner", read in src/test/resources/law/) before the engine ran (2026-11-12).
 */
class DesignatedPersonsTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final LocalDate ADULT = LocalDate.parse("1980-01-01");
    private static final int DESIGNATED_PERSON_UNDER_AGE = CorporateAttributionBeanConfig.corporateAttributionRules(
                    ReferenceDataTestUtils.of())
            .file()
            .getDesignatedPersonUnderAge();

    /**
     * Alex and Sam, married January 1 2020, separate March 1 2026 (their first day apart) and divorce June 1 2027. Sam is
     * Alex's spouse, and so a designated person (s. 74.5(5)(a)), to May 31 2027; from March 1 2026 s. 74.5(4) includes
     * no amount in respect of her, so s. 74.4(2)'s days end on February 28 2026. s. 74.4(4)(b) and (c) ask the status:
     * a trust that bars her while a designated person bars her to the divorce.
     */
    @Test
    void aMarriedSpouseLivingApartIsOneUntilTheDivorce() {
        var events = LifeEvents.of(List.of(
                union(false),
                LifeEvent.Separation.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2026-03-01"))
                        .build(),
                LifeEvent.Divorce.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2027-06-01"))
                        .build()));

        assertThat(attributedOn("2026-01-01", events)).isTrue();
        assertThat(attributedOn("2026-02-28", events)).isTrue();
        assertThat(attributedOn("2026-03-01", events)).isFalse();
        assertThat(attributedOn("2026-12-31", events)).isFalse();
        assertThat(attributedOn("2027-01-01", events)).isFalse();
        assertThat(attributedOn("2027-05-31", events)).isFalse();
        assertThat(designatedOn("2026-02-28", events)).isTrue();
        assertThat(designatedOn("2026-03-01", events)).isTrue();
        assertThat(designatedOn("2027-05-31", events)).isTrue();
        assertThat(designatedOn("2027-06-01", events)).isFalse();
    }

    /**
     * Alex and Sam, common-law partners from January 1 2020, separate March 1 2026. Apart 90 days by reason of a
     * breakdown, they aren't cohabiting at any time in those 90 days (s. 248(1) "common-law partner"), so Sam isn't
     * one from March 1. Together again on April 15 (45 days on), they're deemed to have cohabited throughout: Sam is one
     * on March 1, though s. 74.5(4) still includes nothing in respect of her to April 14.
     */
    @Test
    void aCommonLawPartnerApartIsOneOnlyIfBackWithinNinetyDays() {
        var apart = List.<LifeEvent>of(
                union(true),
                LifeEvent.Separation.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2026-03-01"))
                        .build());
        assertThat(designatedOn("2026-02-28", LifeEvents.of(apart))).isTrue();
        assertThat(designatedOn("2026-03-01", LifeEvents.of(apart))).isFalse();

        var back = new ArrayList<>(apart);
        back.add(union(true).toBuilder().date(LocalDate.parse("2026-04-15")).build());
        var events = LifeEvents.of(back);
        assertThat(designatedOn("2026-03-01", events)).isTrue();
        assertThat(attributedOn("2026-02-28", events)).isTrue();
        assertThat(attributedOn("2026-03-01", events)).isFalse();
        assertThat(attributedOn("2026-04-14", events)).isFalse();
        assertThat(attributedOn("2026-04-15", events)).isTrue();
        assertThat(attributedOn("2026-12-31", events)).isTrue();
    }

    private static boolean designatedOn(String day, LifeEvents events) {
        return DesignatedPersons.isDesignatedOn(
                SAM, ALEX, LocalDate.parse(day), events, ADULT, DESIGNATED_PERSON_UNDER_AGE);
    }

    /** s. 74.4(2)'s day: a designated person in respect of whom an amount is included (s. 74.5(4)). */
    private static boolean attributedOn(String day, LifeEvents events) {
        LocalDate date = LocalDate.parse(day);
        return Designation.attributedOn(
                DesignatedPersons.facts(SAM, ALEX, Year.from(date), events, ADULT), date, DESIGNATED_PERSON_UNDER_AGE);
    }

    private static LifeEvent.Union union(boolean commonLaw) {
        return LifeEvent.Union.builder()
                .first(ALEX)
                .second(SAM)
                .date(LocalDate.parse("2020-01-01"))
                .commonLaw(commonLaw)
                .build();
    }
}
