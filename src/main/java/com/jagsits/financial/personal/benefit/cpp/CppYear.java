package com.jagsits.financial.personal.benefit.cpp;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.*;
import com.jagsits.financial.common.form.Precision;
import java.time.Year;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * One year (or, around age 65, part of one) of the contributory period and how the base calculation used it.
 *
 * @param ympeShare earnings ÷ YMPE (prorated for partial years), capped at 1; 0 below the basic exemption
 * @param excluded  why the months not counted were left out; null when fully counted
 */
@With
@Builder(toBuilder = true)
record CppYear(
        Year year,
        int months,

        @FormLine(
                form = Form.CPP_STATEMENT_OF_CONTRIBUTIONS,
                line = "Your pensionable earnings",
                name = "Your pensionable earnings: base and second additional portions",
                precision = Precision.CENTS)
        Money earnings,

        @Statute(act = Act.CANADA_PENSION_PLAN, section = "18", name = "Year's Maximum Pensionable Earnings")
        Money ympe,

        @Planner Rate ympeShare,
        int countedMonths,
        @Nullable Type excluded) {

    CppYear {
        requireNonNull(year);
        requireNonNull(earnings);
        requireNonNull(ympe);
        requireNonNull(ympeShare);
    }

    enum Type {
        DROPOUT,
        CHILD_REARING,
        AFTER_65,
        DISABILITY
    }
}
