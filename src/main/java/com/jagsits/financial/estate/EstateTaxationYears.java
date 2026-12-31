package com.jagsits.financial.estate;

import com.jagsits.financial.common.TaxYear;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A graduated rate estate's taxation years from its deceased's death: each the period its accounts are made up for, the
 * first beginning at the death (s. 249(1)(b)), none more than twelve months, and the day they end unchanged without the
 * Minister's concurrence (s. 249(5)). Given that day ({@code yearEnd}), each ends on it, the first on its first
 * occurrence on or after the death; else each is the longest the law allows, twelve months, a convention
 * (docs/model/shares-at-death.md, Conventions).
 *
 * @param death the deceased's death
 * @param yearEnd the day of the year the estate's accounts are made up to; null: twelve months from the death
 */
@Builder(toBuilder = true)
public record EstateTaxationYears(LocalDate death, @Nullable MonthDay yearEnd) {

    public EstateTaxationYears {
        Objects.requireNonNull(death);
    }

    /** The taxation years of the estate of someone who died on {@code death}, twelve months each. */
    public static EstateTaxationYears from(LocalDate death) {
        return builder().death(death).build();
    }

    /** The taxation years of the estate of someone who died on {@code death}, each ending on {@code yearEnd}. */
    public static EstateTaxationYears endingOn(LocalDate death, MonthDay yearEnd) {
        return builder().death(death).yearEnd(yearEnd).build();
    }

    /** The last day of the estate's first taxation year. */
    public LocalDate firstEnds() {
        return ends(1);
    }

    /** The last day of the estate's taxation year holding {@code day}, on or after the death. */
    public LocalDate holding(LocalDate day) {
        int year = 1;
        while (ends(year).isBefore(day)) {
            year++;
        }
        return ends(year);
    }

    /**
     * The last day of the estate's third taxation year, the last its legal representative's loss carries back from (s.
     * 164(6)).
     */
    public LocalDate thirdEnds() {
        return ends(3);
    }

    /**
     * The last day of the estate's {@code year}th taxation year (the first is 1): twelve months from the death, the day
     * before its anniversary; else {@code yearEnd} in the calendar year its first occurrence on or after the death is,
     * plus the years after.
     */
    public LocalDate ends(int year) {
        if (yearEnd == null) {
            return death.plusYears(year).minusDays(1);
        }
        Year first = Year.from(TaxYear.containing(death, yearEnd).end());
        return TaxYear.endingIn(first.plusYears(year - 1), yearEnd).end();
    }
}
