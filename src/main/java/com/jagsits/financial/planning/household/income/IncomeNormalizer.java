package com.jagsits.financial.planning.household.income;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import java.time.Year;
import java.util.Map;

/**
 * An income with its defaults filled in: its first payment, January 1 of the start year when it has none; its last,
 * its type's (a salary's the day before its earner retires, the event, so a decided retirement moves it; a dividend's
 * their death; a dependant's the last taxpayer's death, since a dependant has neither retirement nor taxpayer death
 * event); its account, the cash-flow account when it names none; and a salary a plan corporation pays, its province of
 * employment the corporation's ({@code payerProvinces}: each corporation's) when it names none.
 */
public interface IncomeNormalizer {

    Income normalize(
            Income income,
            Year startYear,
            AccountId cashFlowAccountId,
            Map<CorporationId, Province> payerProvinces,
            boolean dependant);
}
