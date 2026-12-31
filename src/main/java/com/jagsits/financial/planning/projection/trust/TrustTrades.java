package com.jagsits.financial.planning.projection.trust;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.investment.PropertyTrades;
import com.jagsits.financial.planning.investment.TradeRecord;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;

/**
 * The trusts' investments' trades in each year, as a trust round left them: the next run's household tests its
 * superficial losses against them (s. 54, s. 251.1(1)(g)), as the trusts' T3s are worked only once a run is done.
 */
@Builder(toBuilder = true)
public record TrustTrades(Map<TrustId, Map<Year, PropertyTrades>> byTrust) {

    static final TrustTrades NONE = TrustTrades.builder().byTrust(Map.of()).build();

    public TrustTrades {
        var copy = new LinkedHashMap<TrustId, Map<Year, PropertyTrades>>();
        byTrust.forEach((trust, years) -> copy.put(trust, Map.copyOf(years)));
        byTrust = Map.copyOf(copy);
    }

    public void publishTo(TradeRecord record) {
        byTrust.forEach((trust, years) -> years.forEach((year, trades) -> record.publishTrust(trust, year, trades)));
    }

    /** Whether every trust's every year traded as in another round: the household's losses test the same. */
    boolean same(TrustTrades other) {
        if (!byTrust.keySet().equals(other.byTrust.keySet())) {
            return false;
        }
        for (var entry : byTrust.entrySet()) {
            var theirs = other.byTrust.get(entry.getKey());
            if (theirs == null || !entry.getValue().keySet().equals(theirs.keySet())) {
                return false;
            }
            for (var year : entry.getValue().entrySet()) {
                if (!year.getValue().sameTrades(getRequired(theirs, year.getKey()))) {
                    return false;
                }
            }
        }
        return true;
    }
}
