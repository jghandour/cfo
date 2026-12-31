package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Factor;
import java.time.LocalDate;
import java.time.Year;
import org.jspecify.annotations.Nullable;

/**
 * What a year's deaths make of a marriage on each spouse's return: whether the survivor was widowed in the year, and
 * the pension split's months (s. 60.03(1) B ÷ C).
 */
public final class MarriageInYear {

    private MarriageInYear() {}

    /**
     * Not married at some time in the year (s. 118(1)(b): "at any time in the year"): the spouse died in it, and they
     * outlived that day; a death on December 31 leaves the rest of that day, a time in the year, with the survivor
     * unmarried. So too the year after a death on December 31, where a request still names the spouse.
     */
    public static boolean widowed(Year year, @Nullable LocalDate death, @Nullable LocalDate spouseDeath) {
        return spouseDeath != null
                && (Year.from(spouseDeath).equals(year)
                        || Year.from(spouseDeath.plusDays(1)).equals(year))
                && (death == null || death.isAfter(spouseDeath));
    }

    /**
     * ITA s. 60.03(1) "split-pension amount", B ÷ C: the months of the pensioner's taxation year married (from the
     * month the union began, {@code unionMonths} before the year's end, to the month either died), over the months in
     * that year, which their death ends (T1032 line 18's note (1)).
     */
    public static Factor splitMonths(
            Year year, int unionMonths, @Nullable LocalDate death, @Nullable LocalDate spouseDeath) {
        int first = 13 - unionMonths;
        int months = monthOfDeathIn(year, death);
        int married = Math.min(months, monthOfDeathIn(year, spouseDeath)) - first + 1;
        return Factor.of(Math.max(0, married)).dividedBy(Factor.of(months));
    }

    private static int monthOfDeathIn(Year year, @Nullable LocalDate death) {
        return death != null && Year.from(death).equals(year) ? death.getMonthValue() : 12;
    }
}
