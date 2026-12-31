package com.jagsits.financial.planning.flow;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.ExpenseId;
import com.jagsits.financial.common.id.PolicyId;
import java.time.LocalDate;

/** Told by each kind ({@link MoneyFlow#tally}), so the kinds stay their own package's to branch on. */
public interface Spending {

    void expense(ExpenseId expense, Money amount);

    void premium(PolicyId policy, LocalDate date, Money amount);

    void deathBenefit(PolicyId policy, LocalDate date, Money amount);
}
