package com.jagsits.financial.planning.household.drawdown;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.funding.FundingPolicy;
import com.jagsits.financial.planning.household.funding.DrawdownPolicy;
import java.util.Map;

public interface DrawdownPlanner {

    DrawdownPolicy policy(Drawdown drawdown, Market market);

    Map<CorporationId, FundingPolicy> corporateFunding(Drawdown drawdown);
}
