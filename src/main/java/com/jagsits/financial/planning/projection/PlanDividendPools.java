package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.common.DividendPool;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.projector.FundingDividendPools;
import com.jagsits.financial.planning.household.drawdown.FundingEntry;
import java.time.Year;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A dated plan's pools: each corporation's entries in the funding order, and in the income targets for its top-ups (the
 * first target listing it; they all list the same). One with none in the order pays capital up to the CDA, then
 * eligible up to the GRIP, then non-eligible; with none in a target, its top-ups are eligible up to the GRIP, then
 * non-eligible.
 */
final class PlanDividendPools implements FundingDividendPools {

    private static final List<DividendPool> SHORTFALLS = List.of(
            DividendPool.CAPITAL_DIVIDEND_ACCOUNT, DividendPool.GENERAL_RATE_INCOME_POOL, DividendPool.NON_ELIGIBLE);
    private static final List<List<DividendPool>> TOP_UPS =
            List.of(List.of(DividendPool.GENERAL_RATE_INCOME_POOL, DividendPool.NON_ELIGIBLE));

    private final Map<CorporationId, List<List<FundingEntry.Dividends>>> runs = new HashMap<>();
    private final Map<CorporationId, List<List<DividendPool>>> topUps = new HashMap<>();

    PlanDividendPools(ProjectionRequest plan) {
        var drawdown = plan.getDrawdown();
        for (var corporation :
                plan.getCorporations().stream().map(Corporation::getId).toList()) {
            runs.put(corporation, drawdown.dividendRuns(corporation));
            topUps.put(
                    corporation,
                    drawdown.getIncomeTargets().stream()
                            .map(target -> target.pools(corporation))
                            .filter(pools -> !pools.isEmpty())
                            .findFirst()
                            .orElse(TOP_UPS));
        }
    }

    @Override
    public List<List<DividendPool>> of(CorporationId corporationId, Year year) {
        var listed = getRequired(runs, corporationId);
        return listed.isEmpty()
                ? List.of(SHORTFALLS)
                : listed.stream()
                        .map(run -> run.stream()
                                .filter(entry -> entry.appliesIn(year))
                                .map(FundingEntry.Dividends::getPool)
                                .toList())
                        .toList();
    }

    @Override
    public List<List<DividendPool>> topUps(CorporationId corporationId) {
        return getRequired(topUps, corporationId);
    }
}
