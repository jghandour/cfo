package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.MonthPeriod;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest;
import com.jagsits.financial.personal.benefit.child.ChildBenefitsTestUtils;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Residence;
import com.jagsits.financial.planning.person.Taxpayer;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * The child benefits requests the projection makes each recipient's with (ChildBenefitRequests): who is the eligible
 * individual for each child month by month, across deaths, separations, unions, shared custody and periods abroad.
 */
class ChildBenefitRequestsTest implements WithAssertions {

    private final ChildBenefitCalculator calculator = ChildBenefitsTestUtils.CALCULATOR;

    /**
     * A recipient's death passes the child to the other parent from the month after it, the month of death being the
     * eligible individual's "at the beginning of the month" (ITA s. 122.61(1)): a death on December 31, on September 10
     * and on October 1 (alive at its first instant, dying during the day); a separation leaves the child with its first
     * parent.
     */
    @Test
    void aDeathPassesTheChildFromTheMonthAfterIt() {
        var alex = PersonId.of("alex");
        var sam = PersonId.of("sam");
        var kid = Dependant.builder()
                .id(PersonId.of("kid"))
                .name("Jordan")
                .birthDate(LocalDate.parse("2016-05-10"))
                .build();
        record Case(LocalDate death, YearMonth alexTo) {}
        for (var c : List.of(
                new Case(LocalDate.parse("2027-12-31"), YearMonth.parse("2027-12")),
                new Case(LocalDate.parse("2027-09-10"), YearMonth.parse("2027-09")),
                new Case(LocalDate.parse("2027-10-01"), YearMonth.parse("2027-10")))) {
            var events = LifeEvents.of(List.of(
                    LifeEvent.Birth.builder()
                            .personId(kid.getId())
                            .parents(List.of(alex, sam))
                            .date(kid.getBirthDate())
                            .build(),
                    LifeEvent.Death.builder().personId(alex).date(c.death()).build(),
                    LifeEvent.Death.builder()
                            .personId(sam)
                            .date(LocalDate.parse("2060-12-31"))
                            .build()));
            var requests = ChildBenefitRequests.of(
                    Year.of(2027), _ -> Province.ON, _ -> List.of(), Rate.ZERO, List.of(kid), events);
            assertThat(requests.keySet()).as("%s", c).containsExactly(alex, sam);
            var alexs = requests.get(alex).getChildren().getFirst();
            var sams = requests.get(sam).getChildren().getFirst();
            assertThat(alexs.getEligible()).as("%s", c).containsExactly(period(YearMonth.parse("2027-07"), c.alexTo()));
            assertThat(sams.getEligible())
                    .as("%s", c)
                    .containsExactly(period(c.alexTo().plusMonths(1), null));
        }
        var separated = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(kid.getId())
                        .parents(List.of(alex, sam))
                        .date(kid.getBirthDate())
                        .build(),
                LifeEvent.Separation.builder()
                        .first(alex)
                        .second(sam)
                        .date(LocalDate.parse("2027-09-10"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(alex)
                        .date(LocalDate.parse("2060-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(sam)
                        .date(LocalDate.parse("2060-12-31"))
                        .build()));
        var requests = ChildBenefitRequests.of(
                Year.of(2027), _ -> Province.ON, _ -> List.of(), Rate.ZERO, List.of(kid), separated);
        assertThat(requests.keySet()).containsExactly(alex);
        assertThat(requests.get(alex).getChildren().getFirst().getEligible()).isEmpty();
    }

    /**
     * A recipient who dies in a year paid at once: each person's own s. 122.61(2). The deceased's July lump takes the
     * whole year as July expected it (the death unforeseen), and the survivor's first month under $20, January, takes
     * January to June again: one child of 6 to 17 at $200,000, $11.10 a year, $11.10 in July and $5.55 in January.
     */
    @Test
    void aRecipientDyingInAYearPaidAtOnce() {
        var alex = PersonId.of("alex");
        var sam = PersonId.of("sam");
        var kid = Dependant.builder()
                .id(PersonId.of("kid"))
                .name("Jordan")
                .birthDate(LocalDate.parse("2016-05-10"))
                .build();
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(kid.getId())
                        .parents(List.of(alex, sam))
                        .date(kid.getBirthDate())
                        .build(),
                LifeEvent.Death.builder()
                        .personId(alex)
                        .date(LocalDate.parse("2026-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(sam)
                        .date(LocalDate.parse("2060-12-31"))
                        .build()));
        var requests = ChildBenefitRequests.of(
                Year.of(2026), _ -> Province.ON, _ -> List.of(), Rate.ZERO, List.of(kid), events);
        var deceased = calculator.calculate(
                requests.get(alex).toBuilder().netIncome(Money.of(200000)).build());
        var survivor = calculator.calculate(
                requests.get(sam).toBuilder().netIncome(Money.of(200000)).build());
        assertThat(cents(deceased.months().getFirst().monthly().canadaChildBenefit()))
                .isEqualByComparingTo("11.10");
        assertThat(cents(deceased.annual().canadaChildBenefit())).isEqualByComparingTo("11.10");
        assertThat(cents(survivor.months().get(6).monthly().canadaChildBenefit()))
                .isEqualByComparingTo("5.55");
        assertThat(cents(survivor.annual().canadaChildBenefit())).isEqualByComparingTo("5.55");
    }

    /**
     * The recipient's first ceasing to reside in Canada that leaves them a non-resident at one of the benefit year's
     * months' beginnings is the request's leftCanada and returnedToCanada (ITA s. 122.6 "eligible individual" (c)): an
     * absence while still resident, a period within one month, one back the day before the benefit year and one begun
     * on its last month's are none of them; one back on July 1 is (not yet resident at its beginning), as is one never
     * back.
     */
    @Test
    void aRecipientAbroadIsTheRequests() {
        var alex = PersonId.of("alex");
        var kid = Dependant.builder()
                .id(PersonId.of("kid"))
                .name("Jordan")
                .birthDate(LocalDate.parse("2016-05-10"))
                .build();
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(kid.getId())
                        .parents(List.of(alex))
                        .date(kid.getBirthDate())
                        .build(),
                LifeEvent.Death.builder()
                        .personId(alex)
                        .date(LocalDate.parse("2060-12-31"))
                        .build()));
        record Case(
                List<PeriodAbroad> periods,
                @Nullable LocalDate left,
                @Nullable LocalDate back) {}
        var absent = abroad(PeriodAbroad.Type.ABSENT, LocalDate.parse("2027-01-10"), LocalDate.parse("2027-05-01"));
        var withinAMonth = abroad(LocalDate.parse("2026-08-02"), LocalDate.parse("2026-08-30"));
        var backByJuly = abroad(LocalDate.parse("2025-03-01"), LocalDate.parse("2026-06-30"));
        var fromJune = abroad(LocalDate.parse("2027-06-01"), null);
        var backOnJuly1 = abroad(LocalDate.parse("2025-03-01"), LocalDate.parse("2026-07-01"));
        var gone = abroad(LocalDate.parse("2026-11-15"), null);
        for (var c : List.of(
                new Case(List.of(absent, withinAMonth, backByJuly, fromJune), null, null),
                new Case(List.of(backByJuly, backOnJuly1), backOnJuly1.getFrom(), backOnJuly1.until()),
                new Case(List.of(withinAMonth, gone), gone.getFrom(), null))) {
            var request = ChildBenefitRequests.of(
                            Year.of(2026), _ -> Province.ON, _ -> c.periods(), Rate.ZERO, List.of(kid), events)
                    .get(alex);
            assertThat(request.findLeftCanada()).as("%s", c).isEqualTo(Optional.ofNullable(c.left()));
            assertThat(request.findReturnedToCanada()).as("%s", c).isEqualTo(Optional.ofNullable(c.back()));
        }
    }

    private static PeriodAbroad abroad(LocalDate from, @Nullable LocalDate to) {
        return abroad(PeriodAbroad.Type.CEASED_TO_RESIDE, from, to);
    }

    private static PeriodAbroad abroad(PeriodAbroad.Type type, LocalDate from, @Nullable LocalDate to) {
        return PeriodAbroad.builder().type(type).from(from).to(to).build();
    }

    /**
     * In the months of a child's shared custody each of its parents alive is its eligible individual, a shared-custody
     * parent of it (ITA s. 122.6), the first one's months outside them kept: shared October 2027 to March 2028, Alex is
     * paid all year, shared October to March, Sam October to March; and shared from before the year with no end, each
     * all year, shared throughout.
     */
    @Test
    void sharedCustodyMakesEachParentARecipient() {
        var alex = PersonId.of("alex");
        var sam = PersonId.of("sam");
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(PersonId.of("kid"))
                        .parents(List.of(alex, sam))
                        .date(LocalDate.parse("2016-05-10"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(alex)
                        .date(LocalDate.parse("2060-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(sam)
                        .date(LocalDate.parse("2060-12-31"))
                        .build()));
        var kid = Dependant.builder()
                .id(PersonId.of("kid"))
                .birthDate(LocalDate.parse("2016-05-10"))
                .sharedCustody(List.of(period(YearMonth.parse("2027-10"), YearMonth.parse("2028-03"))))
                .build();
        var requests = ChildBenefitRequests.of(
                Year.of(2027), _ -> Province.ON, _ -> List.of(), Rate.ZERO, List.of(kid), events);
        assertThat(requests.keySet()).containsExactly(alex, sam);
        var alexs = requests.get(alex).getChildren().getFirst();
        assertThat(alexs.getEligible()).isEmpty();
        assertThat(alexs.getSharedCustody())
                .containsExactly(period(YearMonth.parse("2027-10"), YearMonth.parse("2028-03")));
        var sams = requests.get(sam).getChildren().getFirst();
        assertThat(sams.getEligible()).containsExactly(period(YearMonth.parse("2027-10"), YearMonth.parse("2028-03")));
        assertThat(sams.getSharedCustody())
                .containsExactly(period(YearMonth.parse("2027-10"), YearMonth.parse("2028-03")));

        var always = kid.withSharedCustody(List.of(period(YearMonth.parse("2020-01"), null)));
        var throughout = ChildBenefitRequests.of(
                Year.of(2027), _ -> Province.ON, _ -> List.of(), Rate.ZERO, List.of(always), events);
        assertThat(throughout.keySet()).containsExactly(alex, sam);
        assertThat(throughout.values()).allSatisfy(r -> {
            var child = r.getChildren().getFirst();
            assertThat(child.getEligible()).isEmpty();
            assertThat(child.getSharedCustody()).containsExactly(period(YearMonth.parse("2027-07"), null));
        });
    }

    /**
     * A parent's death ends shared custody: a shared-custody parent is "one of the two parents" residing with the child
     * (ITA s. 122.6), and the survivor then primarily fulfils its care ((b)(i)). Shared throughout, Alex dying December
     * 31, 2027: both share July to December, Sam alone from January 2028, not shared.
     */
    @Test
    void aParentsDeathEndsSharedCustody() {
        var alex = PersonId.of("alex");
        var sam = PersonId.of("sam");
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(PersonId.of("kid"))
                        .parents(List.of(alex, sam))
                        .date(LocalDate.parse("2016-05-10"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(alex)
                        .date(LocalDate.parse("2027-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(sam)
                        .date(LocalDate.parse("2060-12-31"))
                        .build()));
        var kid = Dependant.builder()
                .id(PersonId.of("kid"))
                .birthDate(LocalDate.parse("2016-05-10"))
                .sharedCustody(List.of(period(YearMonth.parse("2020-01"), null)))
                .build();
        var requests = ChildBenefitRequests.of(
                Year.of(2027), _ -> Province.ON, _ -> List.of(), Rate.ZERO, List.of(kid), events);
        assertThat(requests.keySet()).containsExactly(alex, sam);
        var alexs = requests.get(alex).getChildren().getFirst();
        assertThat(alexs.getEligible()).containsExactly(period(YearMonth.parse("2027-07"), YearMonth.parse("2027-12")));
        assertThat(alexs.getSharedCustody())
                .containsExactly(period(YearMonth.parse("2027-07"), YearMonth.parse("2027-12")));
        var sams = requests.get(sam).getChildren().getFirst();
        assertThat(sams.getEligible()).isEmpty();
        assertThat(sams.getSharedCustody())
                .containsExactly(period(YearMonth.parse("2027-07"), YearMonth.parse("2027-12")));
        var next = ChildBenefitRequests.of(
                Year.of(2028), _ -> Province.ON, _ -> List.of(), Rate.ZERO, List.of(kid), events);
        assertThat(next.keySet()).containsExactly(sam);
        assertThat(next.get(sam).getChildren().getFirst().getSharedCustody()).isEmpty();
    }

    /**
     * A second parent paid in the shared months and again after the first's death: shared July to September 2027,
     * Alex's alone from October, Alex dying December 31: Sam's months are July to September and January to June, not
     * October to December.
     */
    @Test
    void aSecondParentIsPaidInTheSharedMonthsAndAfterTheFirstsDeath() {
        var alex = PersonId.of("alex");
        var sam = PersonId.of("sam");
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(PersonId.of("kid"))
                        .parents(List.of(alex, sam))
                        .date(LocalDate.parse("2016-05-10"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(alex)
                        .date(LocalDate.parse("2027-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(sam)
                        .date(LocalDate.parse("2060-12-31"))
                        .build()));
        var kid = Dependant.builder()
                .id(PersonId.of("kid"))
                .birthDate(LocalDate.parse("2016-05-10"))
                .sharedCustody(List.of(period(YearMonth.parse("2027-01"), YearMonth.parse("2027-09"))))
                .build();
        var requests = ChildBenefitRequests.of(
                Year.of(2027), _ -> Province.ON, _ -> List.of(), Rate.ZERO, List.of(kid), events);
        var sams = requests.get(sam).getChildren().getFirst();
        assertThat(sams.getEligible())
                .containsExactly(
                        period(YearMonth.parse("2027-07"), YearMonth.parse("2027-09")),
                        period(YearMonth.parse("2028-01"), null));
        assertThat(sams.getSharedCustody())
                .containsExactly(period(YearMonth.parse("2027-07"), YearMonth.parse("2027-09")));
        var alexs = requests.get(alex).getChildren().getFirst();
        assertThat(alexs.getEligible()).containsExactly(period(YearMonth.parse("2027-07"), YearMonth.parse("2027-12")));
        assertThat(alexs.getSharedCustody())
                .containsExactly(period(YearMonth.parse("2027-07"), YearMonth.parse("2027-09")));
    }

    /**
     * Alex lives with Sam, a new spouse, and shares custody of Riley with an ex outside the plan; Jordan is theirs. Alex
     * is the recipient of both, Riley shared (its one parent in the plan) and Jordan not; Sam is no one's. Their family
     * income is Alex's and Sam's (ChildBenefitSchedule), on which s. 122.61(1.1) halves A with both children and B with
     * Jordan alone: at $60,000, Jordan under 6 and Riley 6 to 17, as shared-custody-with-full-time-child, $780.65 a month.
     */
    @Test
    void sharedWithAnExOutsideThePlan() {
        var alex = PersonId.of("alex");
        var sam = PersonId.of("sam");
        var riley = Dependant.builder()
                .id(PersonId.of("riley"))
                .birthDate(LocalDate.parse("2016-05-10"))
                .sharedCustody(List.of(period(YearMonth.parse("2020-01"), null)))
                .build();
        var jordan = Dependant.builder()
                .id(PersonId.of("jordan"))
                .birthDate(LocalDate.parse("2022-03-15"))
                .build();
        var events = LifeEvents.of(List.of(
                LifeEvent.Union.builder()
                        .first(alex)
                        .second(sam)
                        .date(LocalDate.parse("2021-01-01"))
                        .cohabitedFrom(LocalDate.parse("2021-01-01"))
                        .build(),
                LifeEvent.Birth.builder()
                        .personId(riley.getId())
                        .parents(List.of(alex))
                        .date(riley.getBirthDate())
                        .build(),
                LifeEvent.Birth.builder()
                        .personId(jordan.getId())
                        .parents(List.of(alex, sam))
                        .date(jordan.getBirthDate())
                        .build(),
                LifeEvent.Death.builder()
                        .personId(alex)
                        .date(LocalDate.parse("2060-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(sam)
                        .date(LocalDate.parse("2060-12-31"))
                        .build()));
        var requests = ChildBenefitRequests.of(
                Year.of(2026), _ -> Province.ON, _ -> List.of(), Rate.ZERO, List.of(riley, jordan), events);
        assertThat(requests.keySet()).containsExactly(alex);
        var children = requests.get(alex).getChildren();
        assertThat(children)
                .extracting(ChildBenefitRequest.Child::getSharedCustody)
                .containsExactly(List.of(period(YearMonth.parse("2026-07"), null)), List.of());
        assertThat(children).allSatisfy(child -> assertThat(child.getEligible()).isEmpty());
        var paid = calculator.calculate(
                requests.get(alex).toBuilder().netIncome(Money.of(60000)).build());
        assertThat(cents(paid.months().getFirst().monthly().canadaChildBenefit()))
                .isEqualByComparingTo("780.65");
    }

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final PersonId PAT = PersonId.of("pat");

    /** A union from the base year's end alone: a marriage dated its day, the new spouse with it. */
    @Test
    void aUnionWhileAlone() {
        var request = cohabitation(unionWithAlex(PAT, LocalDate.parse("2026-09-10")));
        assertThat(request.findSpouse()).isEmpty();
        assertThat(changes(request)).containsExactly("MARRIED 2026-09-10 with a spouse");
    }

    @Test
    void aSeparationFromTheSpouseAndOneFromSomeoneElse() {
        var fromTheSpouse = cohabitation(
                unionWithAlex(SAM, LocalDate.parse("2010-01-01")),
                separationFromAlex(SAM, LocalDate.parse("2026-10-01")));
        assertThat(fromTheSpouse.findSpouse()).isPresent();
        assertThat(changes(fromTheSpouse)).containsExactly("SEPARATED 2026-10-01");
        var fromSomeoneElse = cohabitation(
                unionWithAlex(PAT, LocalDate.parse("2000-01-01")),
                unionWithAlex(SAM, LocalDate.parse("2010-01-01")),
                separationFromAlex(PAT, LocalDate.parse("2026-10-01")));
        assertThat(fromSomeoneElse.findSpouse()).isPresent();
        assertThat(changes(fromSomeoneElse)).isEmpty();
    }

    @Test
    void theSpousesDeathAndAnotherPersons() {
        var spouse = cohabitation(
                unionWithAlex(SAM, LocalDate.parse("2010-01-01")), death(SAM, LocalDate.parse("2026-11-15")));
        assertThat(changes(spouse)).containsExactly("WIDOWED 2026-11-15");
        var another = cohabitation(
                unionWithAlex(SAM, LocalDate.parse("2010-01-01")), death(PAT, LocalDate.parse("2026-11-15")));
        assertThat(changes(another)).isEmpty();
    }

    /**
     * On one day the separation goes first, whatever order the plan lists them in, so the union after it is one; in one
     * month (s. 122.62(8)) both are there, the calculator taking the last.
     */
    @Test
    void aUnionAndASeparationInOneMonth() {
        var sameDay = cohabitation(
                unionWithAlex(SAM, LocalDate.parse("2010-01-01")),
                unionWithAlex(PAT, LocalDate.parse("2026-10-05")),
                separationFromAlex(SAM, LocalDate.parse("2026-10-05")));
        assertThat(changes(sameDay)).containsExactly("SEPARATED 2026-10-05", "MARRIED 2026-10-05 with a spouse");
        var sameMonth = cohabitation(
                unionWithAlex(SAM, LocalDate.parse("2010-01-01")),
                separationFromAlex(SAM, LocalDate.parse("2026-10-03")),
                unionWithAlex(PAT, LocalDate.parse("2026-10-20")));
        assertThat(changes(sameMonth)).containsExactly("SEPARATED 2026-10-03", "MARRIED 2026-10-20 with a spouse");
    }

    /**
     * From the day after the base year's end (a union on its last day is its spouse) to the May 31 before the benefit
     * year's last month, whose change counts from June; one on June 1 reaches no month of it.
     */
    @Test
    void theWindowEnds() {
        var ends = cohabitation(
                unionWithAlex(SAM, LocalDate.parse("2026-01-01")).toBuilder()
                        .commonLaw(true)
                        .build(),
                separationFromAlex(SAM, LocalDate.parse("2027-05-31")),
                unionWithAlex(PAT, LocalDate.parse("2027-06-01")));
        assertThat(ends.findSpouse()).isEmpty();
        assertThat(changes(ends)).containsExactly("LIVING_COMMON_LAW 2026-01-01 with a spouse", "SEPARATED 2027-05-31");
        var atTheBaseYearsEnd = cohabitation(unionWithAlex(SAM, LocalDate.parse("2025-12-31")));
        assertThat(atTheBaseYearsEnd.findSpouse()).isPresent();
        assertThat(changes(atTheBaseYearsEnd)).isEmpty();
    }

    /** A parent or grandparent dependant is never a child for child benefits (ITA s. 122.6). */
    @Test
    void parentOrGrandparentDependantsReceiveNoChildBenefits() {
        var parent = Dependant.builder()
                .id(PersonId.of("pat"))
                .name("Pat")
                .type(Dependant.Type.PARENT_OR_GRANDPARENT)
                .birthDate(LocalDate.parse("1946-01-01"))
                .disabilityTaxCredit(true)
                .build();
        var taxpayer = Taxpayer.builder()
                .id(ALEX)
                .name("Alex")
                .birthDate(LocalDate.parse("1976-01-01"))
                .retirementDate(LocalDate.parse("2040-01-01"))
                .lifeExpectancy(85)
                .residences(List.of(new Residence(LocalDate.parse("2026-01-01"), Province.ON)))
                .build();
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(parent.getId())
                        .parents(List.of())
                        .date(parent.getBirthDate())
                        .build(),
                death(ALEX, LocalDate.parse("2070-12-31"))));

        var requests = ChildBenefitRequests.of(
                Year.of(2026), _ -> Province.ON, _ -> List.of(), Rate.ZERO, List.of(parent), events);
        assertThat(requests).isEmpty();

        var page = ChildBenefitRequests.pageRequest(
                List.of(taxpayer), List.of(parent), LocalDate.parse("2026-01-01"), Rate.ZERO, events);
        assertThat(page.getChildren()).isEmpty();
    }

    /** Alex's request for July 2026 to June 2027, Alex the one parent of a child born 2016, with these events. */
    private static ChildBenefitRequest cohabitation(LifeEvent... events) {
        var kid = Dependant.builder()
                .id(PersonId.of("kid"))
                .birthDate(LocalDate.parse("2016-05-10"))
                .build();
        var all = new ArrayList<>(List.of(events));
        all.add(LifeEvent.Birth.builder()
                .personId(kid.getId())
                .parents(List.of(ALEX))
                .date(kid.getBirthDate())
                .build());
        var dying = all.stream().flatMap(e -> whoDies(e).stream()).toList();
        for (var person : List.of(ALEX, SAM, PAT)) {
            if (!dying.contains(person)) {
                all.add(death(person, LocalDate.parse("2070-12-31")));
            }
        }
        return ChildBenefitRequests.of(
                        Year.of(2026), _ -> Province.ON, _ -> List.of(), Rate.ZERO, List.of(kid), LifeEvents.of(all))
                .get(ALEX);
    }

    private static Optional<PersonId> whoDies(LifeEvent event) {
        // A pattern switch, not instanceof (docs/code.md, Value classes).
        //noinspection SwitchStatementWithTooFewBranches
        return switch (event) {
            case LifeEvent.Death d -> Optional.of(d.personId());
            default -> Optional.empty();
        };
    }

    private static List<String> changes(ChildBenefitRequest request) {
        return request.getMaritalStatusChanges().stream()
                .map(c -> c.getStatus() + " " + c.getDate() + (c.findSpouse().isPresent() ? " with a spouse" : ""))
                .toList();
    }

    private static LifeEvent.Union unionWithAlex(PersonId second, LocalDate date) {
        return LifeEvent.Union.builder().first(ALEX).second(second).date(date).build();
    }

    private static LifeEvent.Separation separationFromAlex(PersonId second, LocalDate date) {
        return LifeEvent.Separation.builder()
                .first(ALEX)
                .second(second)
                .date(date)
                .build();
    }

    private static LifeEvent.Death death(PersonId person, LocalDate date) {
        return LifeEvent.Death.builder().personId(person).date(date).build();
    }

    private static MonthPeriod period(YearMonth from, @Nullable YearMonth to) {
        return MonthPeriod.builder().from(from).to(to).build();
    }

    private static BigDecimal cents(Money amount) {
        return amount.amount();
    }
}
