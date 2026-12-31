package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.DatePeriod;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.attribution.PropertyIncome;
import com.jagsits.financial.personal.attribution.SpousalAttributionRequest;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.ResidenceInCanada;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Single {@code *Requests} seam for building {@link SpousalAttributionRequest}s across the household and trust
 * projectors.
 */
public final class SpousalAttributionRequests {

    private static final int ADULT_AGE = 18;

    private SpousalAttributionRequests() {}

    /** A bare request builder for {@code year} when attribution periods do not apply. */
    public static SpousalAttributionRequest.SpousalAttributionRequestBuilder forYear(Year year) {
        return SpousalAttributionRequest.builder().year(year);
    }

    /** A trust-only request for {@code year} covering the given lent or transferred properties. */
    public static SpousalAttributionRequest forTrust(
            Year year, List<SpousalAttributionRequest.Contributed> lentOrTransferredProperty) {
        return SpousalAttributionRequest.builder()
                .year(year)
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .lentOrTransferredProperty(lentOrTransferredProperty)
                        .build())
                .build();
    }

    /** A trust-only request for {@code year} with keyed payers and lent or transferred properties. */
    public static SpousalAttributionRequest forTrust(
            Year year,
            List<SpousalAttributionRequest.Payer> payers,
            List<SpousalAttributionRequest.Contributed> lentOrTransferredProperty) {
        return SpousalAttributionRequest.builder()
                .year(year)
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .payers(payers)
                        .lentOrTransferredProperty(lentOrTransferredProperty)
                        .build())
                .build();
    }

    /** A probe request testing whether a direct spousal loan qualifies under s. 74.5(2) for {@code year}. */
    public static SpousalAttributionRequest forDirectLoanCheck(Year year, SpousalAttributionRequest.DirectLoan loan) {
        LocalDate end = year.atDay(year.length());
        return SpousalAttributionRequest.builder()
                .year(year)
                .attributionPeriods(List.of(period(year.atDay(1), end)))
                .earnings(List.of(SpousalAttributionRequest.Earned.builder()
                        .date(end)
                        .amounts(PropertyIncome.builder()
                                .interestAndInvestmentIncome(Money.of(1))
                                .build())
                        .loan(loan)
                        .build()))
                .build();
    }

    /**
     * The attribution periods: the year from the day they become spouses, while the funder is resident in Canada, ended
     * by either's death (the deceased is no one's spouse, the day of death the last lived). A married couple apart are
     * spouses until their divorce (s. 74.1(1), 74.2(1)), living apart from the separation's day (s. 74.5(3)), their
     * gains attributed unless they've elected; common-law partners apart (for 90 days, a plan's separation lasting) are
     * no longer partners from its first day (s. 248(1) "common-law partner": not deemed to cohabit at a time in such a
     * period).
     */
    public static SpousalAttributionRequest.SpousalAttributionRequestBuilder of(
            Year year, PersonId funder, PersonId owner, LifeEvents events, List<Taxpayer> people) {
        var request = SpousalAttributionRequest.builder().year(year);
        var union = findUnion(year, funder, owner, events);
        if (union.isEmpty()) {
            return request;
        }
        LocalDate start =
                union.get().date().isAfter(year.atDay(1)) ? union.get().date() : year.atDay(1);
        LocalDate end = year.atMonth(12).atEndOfMonth();
        for (var id : List.of(funder, owner)) {
            if (!events.isAliveAfter(id, end)) {
                end = events.getDeath(id);
            }
        }
        var apart = events.findSeparation(union.get());
        LocalDate over = union.get().commonLaw()
                ? apart.orElse(null)
                : events.findDivorce(union.get()).orElse(null);
        if (over != null && !over.isAfter(end)) {
            end = over.minusDays(1);
        }
        if (end.isBefore(start)) {
            return request;
        }
        request.attributionPeriods(whileResident(year, funder, people, period(start, end)));
        if (!union.get().commonLaw() && apart.isPresent() && !apart.get().isAfter(end)) {
            request.livingApartPeriods(List.of(period(apart.get().isAfter(start) ? apart.get() : start, end)))
                    .livingApartElection(union.get().livingApartElection());
        }
        return request;
    }

    /**
     * The period s. 74.1(2) attributes a minor's income from what the funder lent or transferred: the year while the
     * funder is resident in Canada, ended by their death, unless the minor turns 18 before its end (none then).
     */
    public static SpousalAttributionRequest.SpousalAttributionRequestBuilder ofMinor(
            Year year, PersonId funder, LocalDate minorBirthDate, LifeEvents events, List<Taxpayer> people) {
        var request = SpousalAttributionRequest.builder().year(year);
        LocalDate end = year.atMonth(12).atEndOfMonth();
        if (!minorBirthDate.plusYears(ADULT_AGE).isAfter(end)) {
            return request;
        }
        if (!events.isAliveAfter(funder, end)) {
            end = events.getDeath(funder);
        }
        if (end.isBefore(year.atDay(1))) {
            return request;
        }
        request.attributionPeriods(whileResident(year, funder, people, period(year.atDay(1), end)));
        return request;
    }

    /**
     * The period s. 75(2) attributes income and capital gains from a revocable in-trust account to its funder: the year
     * while the funder is alive and resident in Canada, regardless of the beneficiary's age.
     */
    public static SpousalAttributionRequest.SpousalAttributionRequestBuilder ofRevocable(
            Year year, PersonId funder, LifeEvents events, List<Taxpayer> people) {
        var request = SpousalAttributionRequest.builder().year(year);
        LocalDate end = year.atMonth(12).atEndOfMonth();
        if (!events.isAliveAfter(funder, end)) {
            end = events.getDeath(funder);
        }
        if (end.isBefore(year.atDay(1))) {
            return request;
        }
        request.attributionPeriods(whileResident(year, funder, people, period(year.atDay(1), end)));
        return request;
    }

    /** {@code period} less the funder's absences from Canada (ss. 74.1(1), 74.2(1)(a)(i): "resident in Canada"). */
    private static List<SpousalAttributionRequest.Period> whileResident(
            Year year, PersonId funder, List<Taxpayer> people, SpousalAttributionRequest.Period period) {
        var periods = new ArrayList<SpousalAttributionRequest.Period>();
        LocalDate from = period.getStartDate();
        LocalDate end = period.getEndDate();
        var abroad = people.stream()
                .filter(p -> p.getId().equals(funder))
                .flatMap(p -> ResidenceInCanada.of(p).nonResidentPeriodsIn(year).stream())
                .sorted(Comparator.comparing(DatePeriod::getFrom))
                .toList();
        for (var away : abroad) {
            LocalDate last = away.getFrom().minusDays(1);
            if (!last.isBefore(from) && !from.isAfter(end)) {
                periods.add(period(from, last.isBefore(end) ? last : end));
            }
            if (away.getTo().isAfter(from)) {
                from = away.getTo();
            }
        }
        if (!from.isAfter(end)) {
            periods.add(period(from, end));
        }
        return periods;
    }

    private static SpousalAttributionRequest.Period period(LocalDate start, LocalDate end) {
        return SpousalAttributionRequest.Period.builder()
                .startDate(start)
                .endDate(end)
                .build();
    }

    /** Their union, formed by the year's end. */
    private static Optional<LifeEvent.Union> findUnion(Year year, PersonId funder, PersonId owner, LifeEvents events) {
        return events.unions().reversed().stream()
                .filter(u -> (u.first().equals(funder) && u.second().equals(owner))
                        || (u.first().equals(owner) && u.second().equals(funder)))
                .findFirst()
                .filter(u -> !Year.from(u.date()).isAfter(year));
    }
}
