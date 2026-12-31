package com.jagsits.financial.planning.event;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** s. 251.1(1)(a)'s spouse and s. 251(6)(b)'s marriage, worked from the Act before the engine ran. */
class LifeEventsTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");

    /**
     * Alex and Sam, married in 2010, separate on June 30, 2022 and divorce on March 1, 2025: a married spouse until the
     * divorce, separated or not (s. 251.1(1)(a)); not a spouse once apart (findSpouse); none in 2025.
     */
    @Test
    void aSeparatedMarriedSpouseIsAffiliatedUntilTheDivorce() {
        var events = LifeEvents.of(List.of(
                union(false),
                new LifeEvent.Separation(ALEX, SAM, LocalDate.parse("2022-06-30")),
                new LifeEvent.Divorce(ALEX, SAM, LocalDate.parse("2025-03-01"))));

        assertThat(events.findSpouse(ALEX, Year.of(2023))).isEmpty();
        assertThat(events.affiliatedSpouses(ALEX, Year.of(2023))).containsExactly(SAM);
        assertThat(events.affiliatedSpousesOn(SAM, LocalDate.parse("2025-02-28")))
                .containsExactly(ALEX);
        assertThat(events.affiliatedSpouses(ALEX, Year.of(2025))).isEmpty();
        assertThat(events.affiliatedSpousesOn(SAM, LocalDate.parse("2025-03-01")))
                .isEmpty();
    }

    /** The same couple common-law: apart from the separation's day, no longer a common-law partner (s. 248(1)). */
    @Test
    void aSeparatedCommonLawPartnerIsNot() {
        var events =
                LifeEvents.of(List.of(union(true), new LifeEvent.Separation(ALEX, SAM, LocalDate.parse("2022-06-30"))));

        assertThat(events.affiliatedSpouses(ALEX, Year.of(2023))).isEmpty();
        assertThat(events.affiliatedSpousesOn(ALEX, LocalDate.parse("2022-06-30")))
                .isEmpty();
    }

    /**
     * Alex dies on December 31, 2026, married to Sam: each is the other's spouse in 2026 (s. 251.1(1)(a)) and connected
     * by marriage (s. 251(6)(b)), and neither in 2027, a death ending the marriage.
     */
    @Test
    void aDeathEndsTheMarriage() {
        var events = LifeEvents.of(List.of(
                union(false),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2026-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2080-12-31"))
                        .build()));

        assertThat(events.affiliatedSpouses(SAM, Year.of(2026))).containsExactly(ALEX);
        assertThat(events.isRelated(SAM, ALEX, Year.of(2026))).isTrue();
        assertThat(events.affiliatedSpouses(SAM, Year.of(2027))).isEmpty();
        assertThat(events.isRelated(SAM, ALEX, Year.of(2027))).isFalse();
    }

    /**
     * Alex, married to Sam in 2010, separates on June 30, 2022 without a divorce and lives common-law with Pat from 2024:
     * in 2025 each is Alex's spouse or common-law partner (s. 251.1(1)(a): "a spouse", separated or not, until the
     * divorce; s. 248(1) "common-law partner", cohabiting), so Alex is affiliated with both, whoever asks, and related to
     * both (s. 251(6)(b)).
     */
    @Test
    void aLaterUnionLeavesAnUndivorcedSpouse() {
        var pat = PersonId.of("pat");
        var events = LifeEvents.of(List.of(
                union(false),
                new LifeEvent.Separation(ALEX, SAM, LocalDate.parse("2022-06-30")),
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(pat)
                        .date(LocalDate.parse("2024-01-01"))
                        .commonLaw(true)
                        .cohabitedFrom(LocalDate.parse("2024-01-01"))
                        .build()));

        assertThat(events.affiliatedSpouses(ALEX, Year.of(2025))).containsExactlyInAnyOrder(SAM, pat);
        assertThat(events.affiliatedSpouses(SAM, Year.of(2025))).containsExactly(ALEX);
        assertThat(events.affiliatedSpouses(pat, Year.of(2025))).containsExactly(ALEX);
        assertThat(events.affiliatedSpousesOn(ALEX, LocalDate.parse("2025-06-01")))
                .containsExactlyInAnyOrder(SAM, pat);
        assertThat(events.isRelated(ALEX, SAM, Year.of(2025))).isTrue();
        assertThat(events.isRelatedOn(ALEX, SAM, LocalDate.parse("2025-06-01"))).isTrue();
    }

    /**
     * ITA s. 146.3(1) "minimum amount" B(b): the spouse "at the time of the election", made before the fund's first
     * payment. Alex and Sam married in 2010, Alex's RRIF converted at the end of 2030, Sam dying in 2035 and Alex
     * marrying Pat in 2037: Sam stays the one, the later union never replacing them; a fund the plan doesn't convert,
     * the spouse at the plan's start.
     */
    @Test
    void theMinimumsSpouseIsTheOneAtTheElection() {
        var pat = PersonId.of("pat");
        var fund = AccountId.of("rrif");
        var other = AccountId.of("rrif-at-start");
        var events = LifeEvents.of(List.of(
                union(false),
                new LifeEvent.RrifConversion(fund, LocalDate.parse("2030-12-31")),
                new LifeEvent.Death(SAM, LocalDate.parse("2035-12-31")),
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(pat)
                        .date(LocalDate.parse("2037-01-01"))
                        .commonLaw(false)
                        .build()));

        assertThat(events.findMinimumSpouse(fund, ALEX, Year.of(2026))).contains(SAM);
        assertThat(events.findMinimumSpouse(other, ALEX, Year.of(2026))).contains(SAM);
        assertThat(events.findMinimumSpouse(other, ALEX, Year.of(2038))).contains(pat);
    }

    /**
     * A parent or grandparent dependant (s. 251(6)(a), s. 252(2)): related by blood to each named descendant, by
     * marriage to their spouse only while the marriage lasts, and never connecting two descendants as siblings.
     */
    @Test
    void linealAncestorsRelateByBloodAndThroughSpouseWithoutSiblingLink() {
        var pat = PersonId.of("pat");
        var jordan = PersonId.of("jordan");
        var events = LifeEvents.of(List.of(
                        union(false),
                        new LifeEvent.Separation(ALEX, SAM, LocalDate.parse("2027-01-01")),
                        new LifeEvent.Divorce(ALEX, SAM, LocalDate.parse("2028-06-01")),
                        LifeEvent.Birth.builder()
                                .personId(pat)
                                .date(LocalDate.parse("1946-01-01"))
                                .parents(List.of())
                                .build()))
                .withLinealAncestors(Map.of(ALEX, List.of(pat), jordan, List.of(pat)));

        assertThat(events.isRelated(pat, ALEX, Year.of(2026))).isTrue();
        assertThat(events.isRelated(pat, jordan, Year.of(2026))).isTrue();
        assertThat(events.isRelated(pat, SAM, Year.of(2026))).isTrue();
        assertThat(events.isRelated(ALEX, jordan, Year.of(2026))).isFalse();

        // Two unrelated taxpayers both sharing a lineal ancestor (as when descendantIds is empty) are not siblings.
        assertThat(events.isRelatedOn(pat, ALEX, LocalDate.parse("2028-06-01"))).isTrue();
        assertThat(events.isRelatedOn(pat, jordan, LocalDate.parse("2028-06-01")))
                .isTrue();
        assertThat(events.isRelatedOn(ALEX, jordan, LocalDate.parse("2028-06-01")))
                .isFalse();

        // Blood tie with Alex survives divorce; marriage tie with Sam ends.
        assertThat(events.isRelated(pat, ALEX, Year.of(2029))).isTrue();
        assertThat(events.isRelatedOn(pat, SAM, LocalDate.parse("2028-06-01"))).isFalse();
    }

    private static LifeEvent.Union union(boolean commonLaw) {
        return LifeEvent.Union.builder()
                .first(ALEX)
                .second(SAM)
                .date(LocalDate.parse("2010-05-01"))
                .commonLaw(commonLaw)
                .cohabitedFrom(LocalDate.parse("2010-05-01"))
                .build();
    }
}
