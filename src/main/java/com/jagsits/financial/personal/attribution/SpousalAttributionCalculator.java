package com.jagsits.financial.personal.attribution;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Calculator;

/**
 * A year of one transfer or loan of property an individual made to their spouse or common-law partner: the income and
 * gains from it that are the individual's (ITA s. 74.1(1), 74.2(1)) and those left the recipient's. It reads no
 * tables.
 */
public interface SpousalAttributionCalculator extends Calculator {
    SpousalAttributionResponse calculate(SpousalAttributionRequest request);

    /**
     * s. 74.5(2): a loan the rules don't reach: its rate at least the lesser of the prescribed rate when it was made and
     * what parties at arm's length would have agreed ((a)), and each year's interest paid within 30 days after it ((b),
     * (c)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)", name = "Loans for value")
    boolean excepted(SpousalAttributionRequest.DirectLoan loan);

    /**
     * s. 20(1)(c)(i): of the interest paid in the year on the loan, what's deductible: the interest payable on the
     * borrowed money used to earn income from property, a payment short of the year's interest sharing it in proportion.
     *
     * @param paid               the interest paid in respect of the year
     * @param payable            the year's interest on the loan
     * @param payableOnMoneyUsed of it, the interest on the borrowed money used for the purpose of earning income
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "20(1)(c)(i)", name = "Interest")
    Money deductibleInterest(Money paid, Money payable, Money payableOnMoneyUsed);
}
