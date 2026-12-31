package com.jagsits.financial.planning.household.drawdown;

import com.jagsits.financial.planning.account.Account;
import java.util.List;

/**
 * A drawdown with its sources filled in: every household account in listed order when it gives none, and for an income
 * target that gives none, the RRSPs, RRIFs and LIFs (each person's own are drawn for them).
 */
public interface DrawdownNormalizer {

    Drawdown normalize(Drawdown drawdown, List<Account> accounts);
}
