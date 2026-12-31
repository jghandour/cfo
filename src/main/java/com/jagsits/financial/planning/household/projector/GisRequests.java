package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import com.jagsits.financial.personal.benefit.oas.OasEstimate;
import com.jagsits.financial.personal.benefit.oas.OasOneStartResponse;
import com.jagsits.financial.personal.benefit.oas.OasRules;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.MaritalStatus;
import com.jagsits.financial.planning.person.OasPension;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/** Maps the plan's facts and base-year returns into {@link GisRequest}s for the projection and the GIS page. */
public final class GisRequests {

    private GisRequests() {}

    /**
     * The person's GIS as the plan has them at its start: its month; their spouse then, receiving the OAS pension (it
     * started by the month), of the Allowance's age (the month after the 60th birthday to the month of the 65th) or
     * neither; a survivor of the Allowance's age without the pension, the Allowance for the Survivor; their province,
     * residence and the plan's inflation; a spouse without the pension, the first month the plan pays them one. The
     * base year's incomes are the page's, and so are the spouse's other benefits in the payment period and their
     * top-up.
     */
    public static GisRequest pageRequest(
            Taxpayer person,
            LocalDate startDate,
            Rate inflationRate,
            LifeEvents events,
            Function<PersonId, Optional<Taxpayer>> findTaxpayer,
            OasRules oasRules) {
        YearMonth start = YearMonth.from(startDate);
        Year year = Year.from(start);
        var id = person.getId();
        boolean pensioner = pensionPaid(person, events, start);
        var spouse = events.findSpouse(id, year)
                .flatMap(findTaxpayer)
                .map(s -> pensionPaid(s, events, start)
                        ? GisRequest.Spouse.RECEIVES_OAS
                        : oasRules.allowanceAge(s.getBirthDate(), start)
                                ? GisRequest.Spouse.RECEIVES_ALLOWANCE
                                : GisRequest.Spouse.WITHOUT_OAS)
                .orElse(GisRequest.Spouse.NONE);
        boolean survivor = !pensioner
                && spouse == GisRequest.Spouse.NONE
                && events.maritalStatus(id, year) == MaritalStatus.WIDOWED
                && oasRules.allowanceAge(person.getBirthDate(), start);
        var request = GisRequest.builder()
                .month(start)
                .applicant(survivor ? GisRequest.Applicant.SURVIVOR : GisRequest.Applicant.PENSIONER)
                .spouse(spouse)
                .province(person.provinceIn(year))
                .income(Money.ZERO)
                .inflationRate(inflationRate);
        person.findOas().ifPresent(oas -> request.residencyYears(oas.getResidencyYears()));
        if (spouse == GisRequest.Spouse.WITHOUT_OAS) {
            events.findSpouse(id, year)
                    .flatMap(findTaxpayer)
                    .filter(s -> s.findOas().isPresent())
                    .map(s -> YearMonth.from(events.getPensionStart(s.getId(), LifeEvent.Pension.OAS)))
                    .ifPresent(from -> request.spousePensionFrom(from));
        }
        return request.build();
    }

    private static boolean pensionPaid(Taxpayer person, LifeEvents events, YearMonth month) {
        return person.findOas().isPresent()
                && !month.isBefore(YearMonth.from(events.getPensionStart(person.getId(), LifeEvent.Pension.OAS)));
    }

    /**
     * A person's request for the month, on the base year's incomes, with their facts and their spouse's (or a late
     * spouse's); none without their income. In a month their own pension is paid, its figures: the full pension, with
     * the 75+ increase, and their own without a deferral's increase (s. 2.1(2)), a deferred one's left to the
     * calculator, and whether a spouse on the pension is paid the province's top-up, from the spouse's own request
     * (taking the person as on it too: both read the couple's income, so each is paid one where the other is).
     *
     * @param spouseTopUp the spouse's own top-up for the month; none: not asked
     */
    static Optional<GisRequest.GisRequestBuilder> request(
            BenefitSchedule.Inputs inputs,
            PersonId id,
            @Nullable PersonId spouse,
            YearMonth month,
            @Nullable SpouseTopUp spouseTopUp) {
        return request(inputs, id, spouse, month, spouseTopUp, null);
    }

    static Optional<GisRequest.GisRequestBuilder> request(
            BenefitSchedule.Inputs inputs,
            PersonId id,
            @Nullable PersonId spouse,
            YearMonth month,
            @Nullable SpouseTopUp spouseTopUp,
            @Nullable GisYear year) {
        var paymentPeriod = BenefitYear.of(month);
        var incomes = inputs.baseYearIncomes();
        var own = incomes.gisBaseCalendarYear(id, paymentPeriod);
        if (own.isEmpty()) {
            return Optional.empty();
        }
        var facts = year != null
                ? year.factsCache.computeIfAbsent(GisYear.PersonPair.of(id, spouse), _ -> facts(inputs, id, spouse))
                : facts(inputs, id, spouse);
        var spouseFacts = spouse == null
                ? Optional.<GisRequest.PersonalInformation>empty()
                : Optional.of(
                        year != null
                                ? year.factsCache.computeIfAbsent(
                                        GisYear.PersonPair.of(spouse, id), _ -> facts(inputs, spouse, id))
                                : facts(inputs, spouse, id));
        var late = spouse != null
                ? Optional.<GisRequest.DeceasedSpouse>empty()
                : year != null
                        ? year.deceasedSpouseCache.computeIfAbsent(id, _ -> deceasedSpouse(inputs, id))
                        : deceasedSpouse(inputs, id);
        var request = GisRequest.builder()
                .province(inputs.provinceOf(id))
                .baseYearReturn(own.get())
                .spouseBaseYearReturn(
                        spouse == null
                                ? null
                                : incomes.gisBaseCalendarYear(spouse, paymentPeriod)
                                        .orElse(null))
                .personalInformation(facts)
                .spouseInformation(spouseFacts.orElse(null))
                .deceasedSpouse(late.orElse(null));
        if (pensionFrom(facts, month) && scheduled(inputs, id, month)) {
            var entitlement = findOasPension(inputs, id).orElseThrow();
            var payment = entitlement.payment(month);
            request.residencyYears(entitlement.pension().residencyYears()).fullOasPension(payment.fullPension());
            if (entitlement.pension().deferredMonths() == 0) {
                request.oasPension(payment.paid());
            }
        }
        if (spouseTopUp != null
                && spouse != null
                && spouseFacts.filter(s -> pensionFrom(s, month)).isPresent()) {
            request.spouseReceivesProvincialSupplement(spouseTopUp.receives(spouse, id, month));
        }
        return Optional.of(request);
    }

    /** Whether the spouse is paid the province's top-up for the month, as the calculator pays it on their request. */
    @FunctionalInterface
    interface SpouseTopUp {
        boolean receives(PersonId spouse, PersonId pensioner, YearMonth month);
    }

    /** The OAS calculator's schedule reaches the month (it ends with their life). */
    private static boolean scheduled(BenefitSchedule.Inputs inputs, PersonId id, YearMonth month) {
        return findOasPension(inputs, id).filter(oas -> oas.scheduled(month)).isPresent();
    }

    private static boolean pensionFrom(GisRequest.PersonalInformation facts, YearMonth month) {
        return facts.findOasPensionFrom().filter(from -> !month.isBefore(from)).isPresent();
    }

    /**
     * What the plan says of the person: birth, death, the OAS pension as the OAS calculator pays it (from its first
     * payment where payable, and its suspensions), their periods abroad and residence at 65; for a spouse, when they
     * marry again after the other's death. No Allowance application's date: the plan takes it as made as soon as
     * they were entitled, which the calculator works out.
     */
    private static GisRequest.PersonalInformation facts(
            BenefitSchedule.Inputs inputs, PersonId id, @Nullable PersonId other) {
        var person = person(inputs, id);
        var oas = findOasPension(inputs, id).map(OasOneStartResponse::pension);
        var plan = person.findOas();
        var facts = GisRequest.PersonalInformation.builder()
                .birthDate(person.getBirthDate())
                .dateOfDeath(inputs.events().getDeath(id))
                .oasPensionFrom(oas.filter(OasEstimate::payable)
                        .map(OasEstimate::firstPayment)
                        .orElse(null))
                .oasSuspensions(oas.map(OasEstimate::suspensions).orElse(List.of()))
                .periodsAbroad(plan.map(OasPension::getPeriodsAbroad).orElse(List.of()))
                .residencyMonths(plan.map(OasPension::getResidencyMonths).orElse(0));
        plan.ifPresent(o -> facts.residencyYears(o.getResidencyYears()));
        if (other != null) {
            facts.marriedSinceDeath(marriedSinceDeath(inputs, id, other));
        }
        return facts.build();
    }

    /**
     * The first of the years the person's requests reach, after the other's death, in which they have a spouse again or
     * are no longer widowed.
     */
    private static @Nullable LocalDate marriedSinceDeath(BenefitSchedule.Inputs inputs, PersonId id, PersonId late) {
        var events = inputs.events();
        Year died = Year.from(events.getDeath(late));
        for (Year year = inputs.year().minusYears(1);
                !year.isAfter(inputs.year().plusYears(1));
                year = year.plusYears(1)) {
            if (year.isAfter(died)
                    && (events.findSpouse(id, year).isPresent()
                            || events.maritalStatus(id, year) != MaritalStatus.WIDOWED)) {
                return year.atDay(1);
            }
        }
        return null;
    }

    /**
     * A widow or widower's late spouse, in a year they have no spouse: the death, and the OAS pension's first month
     * where it was payable.
     */
    private static Optional<GisRequest.DeceasedSpouse> deceasedSpouse(BenefitSchedule.Inputs inputs, PersonId id) {
        var events = inputs.events();
        Year year = inputs.year();
        if (events.findSpouse(id, year).isPresent() || events.maritalStatus(id, year) != MaritalStatus.WIDOWED) {
            return Optional.empty();
        }
        return events.findPartner(id)
                .map(late -> GisRequest.DeceasedSpouse.builder()
                        .dateOfDeath(events.getDeath(late))
                        .oasPensionFrom(findOasPension(inputs, late)
                                .map(OasOneStartResponse::pension)
                                .filter(OasEstimate::payable)
                                .map(OasEstimate::firstPayment)
                                .orElse(null))
                        .build());
    }

    private static Taxpayer person(BenefitSchedule.Inputs inputs, PersonId id) {
        var people = inputs.people();
        for (int i = 0; i < people.size(); i++) {
            var p = people.get(i);
            if (p.getId().equals(id)) {
                return p;
            }
        }
        throw new IllegalArgumentException(id + " isn't a taxpayer");
    }

    private static Optional<OasOneStartResponse> findOasPension(BenefitSchedule.Inputs inputs, PersonId id) {
        return Optional.ofNullable(inputs.oasPensions().get(id));
    }
}
