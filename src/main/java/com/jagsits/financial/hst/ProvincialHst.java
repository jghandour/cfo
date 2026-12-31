package com.jagsits.financial.hst;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.reference.TablesUsed;

interface ProvincialHst {

    Province province();

    String name();

    TablesUsed tablesUsed();

    HstTables tables();
}
