package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Money;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;

/**
 * December 31 RESP step: computes and deposits annual CESG/CLB grants via {@link RespBook} (delegated to
 * {@code RespCalculator}) and handles 35/40-year plan termination.
 */
final class RespYearStep implements YearStep {

    @Override
    public void run(YearContext context, YearBooks books, LocalDate date) {
        var resp = books.resp();
        if (resp.isEmpty()) {
            return;
        }
        Year year = context.year();
        // The Canada child benefit's base taxation year, January's and July's.
        Money januaryIncome = books.familyAdjustedIncome(BenefitYear.of(year.atMonth(Month.JANUARY)));
        Money benefitYearIncome = books.familyAdjustedIncome(BenefitYear.of(year.atMonth(Month.JULY)));
        resp.yearEnd(context, books, date, januaryIncome, benefitYearIncome);
    }
}
