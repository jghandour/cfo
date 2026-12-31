package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.common.DividendPool;
import java.time.Year;
import java.util.List;

public interface FundingDividendPools {

    /**
     * By run of its entries in the funding order (DividendRun), each run's entries that apply in the household's
     * calendar year: the household's funding order, a household decision.
     */
    List<List<DividendPool>> of(CorporationId corporationId, Year year);

    List<List<DividendPool>> topUps(CorporationId corporationId);
}
