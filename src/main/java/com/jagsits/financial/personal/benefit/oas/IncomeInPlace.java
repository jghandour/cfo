package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import java.time.YearMonth;

/**
 * A statement of estimated income as it applies, the OAS Act's (s. 14) or a province's: from its first month, its
 * income and employment income take the base year's place, the income at the cent as the response shows it and
 * unrounded as the formula steps it.
 */
interface IncomeInPlace {

    boolean appliesIn(YearMonth month);

    Money shownIncome();

    WorkingMoney income();

    Money employmentIncome();
}
