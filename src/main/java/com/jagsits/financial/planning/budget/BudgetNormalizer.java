package com.jagsits.financial.planning.budget;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.util.function.BiPredicate;
import java.util.function.UnaryOperator;

/**
 * The account an item is paid from when it names none: an expense's, the cash-flow account; a transfer's, that of its
 * receiving account's owner (cashFlowAccountOf). A taxable benefit a corporation pays is an employee's when it pays
 * them a salary (employs), else a shareholder's.
 */
public interface BudgetNormalizer {

    Budget normalize(
            Budget budget,
            LocalDate startDate,
            AccountId cashFlowAccountId,
            UnaryOperator<AccountId> cashFlowAccountOf,
            BiPredicate<CorporationId, PersonId> employs);
}
