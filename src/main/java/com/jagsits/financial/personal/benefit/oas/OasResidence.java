package com.jagsits.financial.personal.benefit.oas;

import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.AgreementPeriod;
import com.jagsits.financial.common.DatePeriod;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.StatusOnJuly1977;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Where a person lives, as the pension reads it (s. 3, 9).
 *
 * @param onJuly1977       what they were on July 1, 1977 of what s. 3(1)(a), (b)(i) names; null, none
 * @param monthsBefore1952 those of them before January 1, 1952, which an agreement counting residence from then leaves
 *     out
 * @param nonResidence     the periods not residing in Canada (s. 9(3)), in order
 * @param absences         the periods outside Canada while residing there (s. 9(1)), in order
 * @param stays            the periods resided in Canada from 65 (to LocalDate.MAX: on), in order, each month a month of
 *     residence
 * @param credits          s. 40(1)(d)
 */
@Builder(toBuilder = true)
record OasResidence(
        LocalDate birthDate,
        int monthsAt65,
        @Nullable StatusOnJuly1977 onJuly1977,
        LocalDate residentSince,
        int presenceBeforeResidenceMonths,
        int monthsBefore1952,
        List<PeriodAbroad> nonResidence,
        List<PeriodAbroad> absences,
        List<DatePeriod> stays,
        List<Credit> credits) {
    OasResidence {
        requireNonNull(birthDate);
        requireNonNull(residentSince);
        nonResidence = List.copyOf(nonResidence);
        absences = List.copyOf(absences);
        stays = List.copyOf(stays);
        credits = List.copyOf(credits);
    }

    static List<DatePeriod> stays(LocalDate at65, List<PeriodAbroad> nonResidence) {
        var stays = new ArrayList<DatePeriod>();
        LocalDate from = at65;
        for (var period : nonResidence) {
            if (period.getFrom().isAfter(from)) {
                stays.add(DatePeriod.builder().from(from).to(period.getFrom()).build());
            }
            if (period.until().isAfter(from)) {
                from = period.until();
            }
        }
        if (!from.equals(LocalDate.MAX)) {
            stays.add(DatePeriod.builder().from(from).to(LocalDate.MAX).build());
        }
        return stays;
    }

    boolean residentOn(LocalDate day) {
        for (var period : nonResidence) {
            if (!day.isBefore(period.getFrom()) && day.isBefore(period.until())) {
                return false;
            }
        }
        return true;
    }

    Optional<StatusOnJuly1977> findOnJuly1977() {
        return Optional.ofNullable(onJuly1977);
    }

    /**
     * Resident in Canada every day from one (inclusive) to the other (exclusive): from residentSince, and in no period
     * of non-residence.
     */
    boolean residedThroughout(LocalDate from, LocalDate to) {
        return !from.isBefore(residentSince)
                && nonResidence.stream()
                        .noneMatch(p -> p.getFrom().isBefore(to) && p.until().isAfter(from));
    }

    /**
     * The days from one day (inclusive) to another (exclusive) not present in Canada for s. 3(1)(b)(iii): not resident
     * (before residentSince, the periods of non-residence), or away while resident for more than a year (OAS
     * Regulations s. 21(4)(a): a temporary absence not exceeding one year does not interrupt residence or presence in
     * Canada), each from the day left to the day back.
     */
    long absentDays(LocalDate from, LocalDate to) {
        var away = new ArrayList<DatePeriod>();
        away.add(DatePeriod.builder().from(LocalDate.MIN).to(residentSince).build());
        for (var period : nonResidence) {
            away.add(DatePeriod.builder()
                    .from(period.getFrom())
                    .to(period.until())
                    .build());
        }
        for (var period : absences) {
            if (period.until().isAfter(period.getFrom().plusYears(1))) {
                away.add(DatePeriod.builder()
                        .from(period.getFrom())
                        .to(period.until())
                        .build());
            }
        }
        away.sort(comparing(DatePeriod::getFrom));
        long days = 0;
        LocalDate counted = from;
        for (var period : away) {
            LocalDate start = period.getFrom().isBefore(counted) ? counted : period.getFrom();
            LocalDate end = period.getTo().isAfter(to) ? to : period.getTo();
            if (start.isBefore(end)) {
                days += ChronoUnit.DAYS.between(start, end);
                counted = end;
            }
        }
        return days;
    }

    @Builder(toBuilder = true)
    record Credit(OasAgreements.Agreement agreement, AgreementPeriod period) {
        Credit {
            requireNonNull(agreement);
            requireNonNull(period);
        }
    }
}
