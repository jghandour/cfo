package com.jagsits.financial.common;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import java.time.LocalDate;
import java.time.Year;

/**
 * The statutory carry-forward period for non-capital losses (ITA s. 111(1)(a) and its 2006 transitional rule), shared
 * by corporate and personal tax calculators.
 */
public final class NonCapitalLossPeriod {

    /** A non-capital loss is deductible in the 20 taxation years after its own (s. 111(1)(a)). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
    @Statute(
            act = Act.BUDGET_IMPLEMENTATION_ACT_2006,
            section = "57(1)",
            name = "Non-capital loss carry-forward, 20 taxation years")
    public static final int YEARS = 20;

    /**
     * The first loss year the 20 years apply to: "losses that arise in the 2006 and subsequent taxation years" (S.C.
     * 2006, c. 4, s. 57(4)), taxation years ending in 2006 or later. One of a taxation year ending after March 22, 2004
     * and before 2006 had 10 taxation years (S.C. 2005, c. 19, s. 20(1), (3)), an earlier one fewer: 10 taxation years
     * end by early 2016, before any year the calculators take, so every pre-2006 loss has expired.
     */
    @Statute(
            act = Act.BUDGET_IMPLEMENTATION_ACT_2006,
            section = "57(4)",
            name = "Non-capital loss carry-forward, 20 taxation years, application")
    @Statute(
            act = Act.BUDGET_IMPLEMENTATION_ACT_2004_NO_2,
            section = "20(1)",
            name = "Non-capital loss carry-forward, 10 taxation years")
    @Statute(
            act = Act.BUDGET_IMPLEMENTATION_ACT_2004_NO_2,
            section = "20(3)",
            name = "Non-capital loss carry-forward, 10 taxation years, application")
    public static final Year TWENTY_YEARS_FROM = LossRules.current().getNonCapitalLossTwentyYearsFrom();

    private NonCapitalLossPeriod() {}

    /**
     * Whether a non-capital loss whose taxation year ended on {@code lossYearEnd} has expired after {@code yearsBack}
     * subsequent taxation years.
     */
    public static boolean expired(LocalDate lossYearEnd, int yearsBack) {
        return expired(Year.from(lossYearEnd), yearsBack);
    }

    /**
     * Whether a non-capital loss of {@code lossYear} has expired after {@code yearsBack} subsequent taxation years.
     */
    public static boolean expired(Year lossYear, int yearsBack) {
        return lossYear.isBefore(TWENTY_YEARS_FROM) || yearsBack > YEARS;
    }
}
