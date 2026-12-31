package com.jagsits.financial.planning.account;

import com.jagsits.financial.planning.common.Assumptions;

public interface AccountNormalizer {

    Account normalize(Account account, Assumptions assumptions);
}
