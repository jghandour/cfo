package com.jagsits.financial.planning.household.business;

import com.jagsits.financial.common.id.AccountId;
import java.time.LocalDate;

public interface BusinessNormalizer {

    Business normalize(Business business, LocalDate startDate, AccountId cashFlowAccountId);
}
