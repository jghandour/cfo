package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.reference.TablesUsed;

/**
 * The federal part (Reg. 103(4)) and the province's, by where the annuitant lives when it's paid (Reg. 100(4)(b)).
 */
public interface LumpSumWithholding {

    /** One rate on all of a payment, by its size: the federal tiers' and the province's together. */
    WithholdingSchedule schedule(Province province);

    TablesUsed tablesUsed(Province province);

    /** The federal and all offered provincial withholding tables. */
    TablesUsed tablesUsed();
}
