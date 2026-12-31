package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import com.jagsits.financial.planning.shareholder.ClassDividendPayouts.NonEligibleShares;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** The plan's incomes as their payers pay them, and their flows. */
public interface PaidIncomes {

    /** The incomes as declared: none capped, none elected non-eligible. */
    PlanIncomes declared(PlanBasis basis);

    /**
     * The incomes, each payment as far as its payer could pay it and of its declared eligible or capital dividends'
     * payments the share it elects to pay as non-eligible, and the salaries that leaves owed (against the incomes as declared,
     * none when nothing was capped).
     *
     * @param paidCaps incomeId → payment date → the most its payer could pay of it (IncomeProjector)
     */
    PlanIncomes of(
            PlanBasis basis,
            Map<IncomeId, Map<LocalDate, Money>> paidCaps,
            NonEligibleShares nonEligible,
            List<IncomeYear> declared);
}
