package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.util.Optional;
import lombok.Builder;

/**
 * A salary's end: the last day in respect of which its employee receives income from it (OAS Regulations s.
 * 13(a)(i)), the day it ends or, before it, the last day its last pay covers.
 */
@Builder(toBuilder = true)
public record EmploymentEnd(PersonId personId, IncomeId incomeId, LocalDate lastDay) {

    public EmploymentEnd {
        requireNonNull(personId);
        requireNonNull(incomeId);
        requireNonNull(lastDay);
    }

    /** None for a salary never paid by its end. */
    public static Optional<EmploymentEnd> of(
            PersonId personId, IncomeId incomeId, Frequency frequency, LocalDate start, LocalDate end) {
        var dates = frequency.paymentDates(start).iterator();
        LocalDate lastPay = null;
        LocalDate next = dates.next();
        while (!next.isAfter(end)) {
            lastPay = next;
            if (!dates.hasNext()) {
                break;
            }
            next = dates.next();
        }
        if (lastPay == null) {
            return Optional.empty();
        }
        LocalDate covered = next.isAfter(lastPay) ? next.minusDays(1) : end;
        return Optional.of(EmploymentEnd.builder()
                .personId(personId)
                .incomeId(incomeId)
                .lastDay(covered.isBefore(end) ? covered : end)
                .build());
    }
}
