package com.jagsits.financial.planning.household.account;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.common.Normalized;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.Year;
import java.util.List;
import java.util.Set;

/**
 * The first taxpayer-owned chequing account is the cash-flow account when none is flagged, and one is added, owned by
 * the first taxpayer, when the plan has none.
 */
public interface HouseholdAccountsNormalizer {

    /**
     * `taken`: every account id in the plan, the corporations' too.
     */
    Normalized<List<Account>> normalize(
            List<Account> accounts, Taxpayer owner, Set<PersonId> taxpayers, Set<AccountId> taken, Year startYear);
}
