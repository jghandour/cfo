package com.jagsits.financial.planning.event;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Frequency;
import java.time.LocalDate;
import java.util.Optional;

/**
 * A payment at a frequency (budget items, incomes, class dividends). Not a yearly accrual by days ({@code BusinessIncome}
 * or an accrued {@code RunningCost}); the CPP estimate's {@code Salary} is only the page's echo of a plan income.
 */
public interface Scheduled {

    Frequency getFrequency();

    /** Required for SINGLE; each kind of item has its own default when empty (its normalizer). */
    Optional<PlanDate> findStarts();

    Optional<PlanDate> findEnds();

    @JsonIgnore
    default Span getSpan() {
        return Span.builder()
                .starts(findStarts().orElse(null))
                .ends(findEnds().orElse(null))
                .build();
    }

    @JsonIgnore
    default LocalDate getStartDate() {
        return findStarts()
                .flatMap(PlanDate::findDate)
                .orElseThrow(() -> new IllegalStateException("A start isn't dated"));
    }

    default Optional<LocalDate> findEndDate() {
        return findEnds().map(PlanDate::getDate);
    }
}
