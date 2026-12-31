package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;

/**
 * Ontario's low-income individuals and families tax (LIFT) credit (Schedule ON428-A, ON428 line 62140; Taxation Act,
 * 2007 s. 21.1).
 */
final class OntarioLiftCredit {

    private OntarioLiftCredit() {}

    /** s. 21.1; ITA s. 122.6's adjusted income, net income with split income. */
    static Money credit(OntarioTaxTables ontario, TaxpayerIncome income, Money adjustedIncome) {
        var l = ontario.getLift();
        if (!income.lines().employmentIncome().isPositive()) {
            return Money.ZERO;
        }
        Money net = adjustedIncome.atLeastZero();
        Money over = net.minus(l.getIndividualThreshold()).atLeastZero();
        if (income.claims().partnerAdjustedIncome() != null) {
            over = over.max(net.plus(income.claims().partnerAdjustedIncome().atLeastZero())
                    .minus(l.getFamilyThreshold())
                    .atLeastZero());
        }
        // ON428 Part C's lines, each written to the cent.
        return income.lines()
                .employmentIncome()
                .times(l.getRate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                .min(l.getMaximum())
                .minus(over.times(l.getReductionRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .atLeastZero();
    }
}
