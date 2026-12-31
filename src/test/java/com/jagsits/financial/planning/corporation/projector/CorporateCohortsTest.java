package com.jagsits.financial.planning.corporation.projector;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A calendar year's cohorts (design "A cohort"): the years ending on one day, each closing in the earliest of them
 * ending on or after its day, else its own year end's (ApartRun.cohorts).
 */
class CorporateCohortsTest implements WithAssertions {

    private static final LocalDate JUNE_30 = LocalDate.parse("2027-06-30");
    private static final LocalDate DECEMBER_31 = LocalDate.parse("2027-12-31");

    @Test
    void aClosingJoinsTheEarliestCohortEndingOnOrAfterItsDay() {
        // OpCo (June 30) closes March 1: it joins HoldCo's December 31 cohort, the one year end on or after it, not a
        // June 30 cohort of its own.
        var lastDays = new LinkedHashMap<String, LocalDate>();
        lastDays.put("opco", LocalDate.parse("2027-03-01"));
        lastDays.put("holdco", DECEMBER_31);

        assertThat(ApartRun.cohorts(lastDays, Map.of("opco", JUNE_30, "holdco", DECEMBER_31)))
                .containsExactly(List.of("opco", "holdco"));
    }

    @Test
    void eachClosingJoinsTheFirstYearEndOnOrAfterIt() {
        // A June 30 year end and a December 31 one; a December 31 corporation closing March 1 joins June 30's, one
        // closing August 1 December 31's.
        var lastDays = new LinkedHashMap<String, LocalDate>();
        lastDays.put("june", JUNE_30);
        lastDays.put("december", DECEMBER_31);
        lastDays.put("march", LocalDate.parse("2027-03-01"));
        lastDays.put("august", LocalDate.parse("2027-08-01"));

        assertThat(ApartRun.cohorts(
                        lastDays,
                        Map.of("june", JUNE_30, "december", DECEMBER_31, "march", DECEMBER_31, "august", DECEMBER_31)))
                .containsExactly(List.of("june", "march"), List.of("december", "august"));
    }

    @Test
    void aClosingWithNoYearEndOnOrAfterItIsItsOwnYearEndsCohort() {
        // A June 30 year end, and a December 31 corporation closing September 1, after it: no year end on or after it,
        // so its cohort is its own year end's.
        var lastDays = new LinkedHashMap<String, LocalDate>();
        lastDays.put("closing", LocalDate.parse("2027-09-01"));
        lastDays.put("june", JUNE_30);

        assertThat(ApartRun.cohorts(lastDays, Map.of("closing", DECEMBER_31, "june", JUNE_30)))
                .containsExactly(List.of("june"), List.of("closing"));
    }

    @Test
    void closingsAloneInADecember31PlanAreOneCohort() {
        // Two December 31 corporations closing March 1 and April 1, nothing else: one December 31 cohort, as before.
        var lastDays = new LinkedHashMap<String, LocalDate>();
        lastDays.put("b", LocalDate.parse("2027-04-01"));
        lastDays.put("a", LocalDate.parse("2027-03-01"));

        assertThat(ApartRun.cohorts(lastDays, Map.of("a", DECEMBER_31, "b", DECEMBER_31)))
                .containsExactly(List.of("b", "a"));
    }
}
