package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;

/**
 * The arithmetic CRA's payroll deductions formulas (T4127) use for the federal and provincial steps alike.
 */
final class T4127 {

    private T4127() {}

    /**
     * R × A − K, T4127's form of bracket tax: R is the rate of the bracket A falls in, and K the tax that rate overcharges
     * on the brackets below it, rounded to the dollar as T4127's Table 8.1 publishes it. Where brackets overlap (an
     * indexed start past a fixed one), R is the rates of every band A falls in.
     */
    static WorkingMoney bracketTax(TaxTables tables, WorkingMoney income) {
        var brackets = tables.getBrackets();
        Rate rate = Rate.ZERO;
        for (int i = 0; i < brackets.size(); i++) {
            if (!income.isLessThan(brackets.get(i).getFrom().toWorking())
                    && (i + 1 == brackets.size()
                            || income.isLessThan(brackets.get(i + 1).getFrom().toWorking()))) {
                rate = rate.plus(brackets.get(i).getRate());
            }
        }
        WorkingMoney atRate = income.times(rate);
        Money overcharged =
                atRate.minus(tables.workingBracketTax(income)).toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        return atRate.minus(overcharged.toWorking());
    }
}
