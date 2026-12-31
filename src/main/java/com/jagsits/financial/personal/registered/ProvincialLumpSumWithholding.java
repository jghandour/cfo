package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.TablesUsed;
import java.util.List;

/**
 * A province's part of the tax withheld on a lump-sum RRSP or RRIF withdrawal, beside the federal part ({@link
 * RrspRules#withholdingRate}); a bean of the province's own config.
 */
public interface ProvincialLumpSumWithholding {

    Province province();

    Rate rate(Money amount);

    List<Money> tierLimits();

    TablesUsed tablesUsed();
}
