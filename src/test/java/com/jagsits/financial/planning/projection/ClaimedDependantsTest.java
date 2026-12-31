package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.projector.SalesTaxCreditRequests;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * {@link ClaimedDependants} and {@link SalesTaxCreditRequests} rules for {@link Dependant.Type#PARENT_OR_GRANDPARENT}:
 * claimants from {@code descendantIds} and spouses, s. 118(1)(b) and s. 118(4)(b) eligible dependant entitlement
 * (including Dec 31 widowhood), infirmity ranges, life expectancy cutoffs, and exclusion from sales tax credits.
 */
class ClaimedDependantsTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final PersonId JORDAN = PersonId.of("jordan");
    private static final PersonId PAT = PersonId.of("pat");

    @Test
    void parentOrGrandparentClaimantsEligibleDependantAndWidowhood() {
        var pat = Dependant.builder()
                .id(PAT)
                .name("Pat")
                .type(Dependant.Type.PARENT_OR_GRANDPARENT)
                .descendantIds(List.of(ALEX, JORDAN))
                .eligibleDependantClaimantId(JORDAN)
                .birthDate(LocalDate.parse("1946-01-01"))
                .lifeExpectancy(80)
                .infirmFrom(LocalDate.parse("2026-12-31"))
                .build();
        var alex = taxpayer(ALEX);
        var sam = taxpayer(SAM);
        var jordan = taxpayer(JORDAN);
        // Alex married to Sam until Sam dies Dec 31, 2026 -> Alex is without a spouse at some time in 2026;
        // Jordan is also single -> both are entitled under s. 118(1)(b)(ii)(D), so s. 118(4)(b) selects Jordan.
        var events = LifeEvents.of(List.of(
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2010-01-01"))
                        .build(),
                death(ALEX, LocalDate.parse("2050-12-31")),
                death(SAM, LocalDate.parse("2026-12-31")),
                death(JORDAN, LocalDate.parse("2050-12-31"))));

        var claimed2026 = ClaimedDependants.in(Year.of(2026), List.of(pat), List.of(alex, sam, jordan), events);
        assertThat(claimed2026).singleElement().satisfies(c -> {
            assertThat(c.type()).isEqualTo(PersonalTaxRequest.Dependant.Type.PARENT_OR_GRANDPARENT);
            assertThat(c.infirm()).isTrue();
            assertThat(c.eligibleIndividual()).isNull();
            assertThat(c.claimants()).containsExactlyInAnyOrder(ALEX, SAM, JORDAN);
            assertThat(c.eligibleDependantClaimants()).containsExactly(JORDAN);
        });

        // Without eligibleDependantClaimantId, two entitled descendants cancel under s. 118(4)(b).
        var withoutAgreement = pat.toBuilder().eligibleDependantClaimantId(null).build();
        var tied = ClaimedDependants.in(Year.of(2026), List.of(withoutAgreement), List.of(alex, sam, jordan), events);
        assertThat(tied.getFirst().eligibleDependantClaimants()).isEmpty();

        // After Pat's lifeExpectancy (lastYear 2026), Pat is no longer claimed in 2027.
        assertThat(ClaimedDependants.in(Year.of(2027), List.of(pat), List.of(alex, sam, jordan), events))
                .isEmpty();

        // Sales tax credits ignore PARENT_OR_GRANDPARENT (even for single claimants).
        assertThat(SalesTaxCreditRequests.eligibleDependantClaimant(pat, events, Year.of(2026)))
                .isEmpty();
    }

    @Test
    void marriedDescendantDyingMidYearDoesNotQualifyAsWithoutSpouse() {
        var pat = Dependant.builder()
                .id(PAT)
                .name("Pat")
                .type(Dependant.Type.PARENT_OR_GRANDPARENT)
                .descendantIds(List.of(ALEX))
                .birthDate(LocalDate.parse("1946-01-01"))
                .build();
        var alex = taxpayer(ALEX);
        var sam = taxpayer(SAM);

        // Alex dies June 30 while married to Sam -> Alex had a spouse throughout life in 2026.
        var marriedUntilDeath = LifeEvents.of(List.of(
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2010-01-01"))
                        .build(),
                death(ALEX, LocalDate.parse("2026-06-30")),
                death(SAM, LocalDate.parse("2050-12-31"))));
        assertThat(ClaimedDependants.in(Year.of(2026), List.of(pat), List.of(alex, sam), marriedUntilDeath)
                        .getFirst()
                        .eligibleDependantClaimants())
                .isEmpty();

        // Sam dies May 1 before Alex dies June 30 -> Alex was widowed and lived without a spouse in 2026.
        var widowedBeforeDeath = LifeEvents.of(List.of(
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2010-01-01"))
                        .build(),
                death(ALEX, LocalDate.parse("2026-06-30")),
                death(SAM, LocalDate.parse("2026-05-01"))));
        assertThat(ClaimedDependants.in(Year.of(2026), List.of(pat), List.of(alex, sam), widowedBeforeDeath)
                        .getFirst()
                        .eligibleDependantClaimants())
                .containsExactly(ALEX);
    }

    private static Taxpayer taxpayer(PersonId id) {
        return Taxpayer.builder()
                .id(id)
                .name(id.value())
                .birthDate(LocalDate.parse("1976-01-01"))
                .retirementDate(LocalDate.parse("2040-01-01"))
                .lifeExpectancy(74)
                .build();
    }

    private static LifeEvent.Death death(PersonId person, LocalDate date) {
        return LifeEvent.Death.builder().personId(person).date(date).build();
    }
}
