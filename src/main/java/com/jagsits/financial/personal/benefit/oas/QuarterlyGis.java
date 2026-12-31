package com.jagsits.financial.personal.benefit.oas;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.reference.IndexedByQuarter;
import java.time.Year;
import java.time.YearMonth;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * The tables a month's GIS and Allowances read: its full pension as paid (the pension equivalent, s. 22(1)) and the
 * GIS's amounts for its quarter, those published for the table's quarter and the ones before it a payment period of
 * its year reaches (OAS Act s. 12(2), 12.1(3), 22(4.2)), each later one the quarter before's adjusted by the pension's
 * ratio for the quarter (OAS Regulations s. 8(1)(a)(ii) to (v)); a quarter before those is indexed back.
 */
@RequiredArgsConstructor
final class QuarterlyGis {

    private final Object monthsCacheKey = new Object();
    private final IndexedByQuarter<OasTables> indexed;
    private final QuarterlyPension pension;
    private final OasPensionSteps steps;

    OasTables forMonth(YearMonth month, InflationIndex prices) {
        var months = monthCache(prices);
        var cached = months.get(month);
        if (cached != null) {
            return cached;
        }
        var tables = steps.withFullPension(month, prices);
        var resolved = tables.withGis(gis(month, prices, tables));
        months.putIfAbsent(month, resolved);
        return resolved;
    }

    private Map<YearMonth, OasTables> monthCache(InflationIndex index) {
        return index.tables().of(monthsCacheKey, ConcurrentHashMap::new);
    }

    private OasTables.Gis gis(YearMonth month, InflationIndex prices, OasTables tables) {
        var published = indexed.published().forYear(Year.from(month));
        YearMonth quarter = QuarterlyPension.quarterOf(month);
        if (quarter.isAfter(published.getQuarter())) {
            return adjusted(published, quarter, prices);
        }
        if (quarter.equals(published.getQuarter())) {
            return published.getGis();
        }
        return published.getGis().findEarlier(month).orElse(tables.getGis());
    }

    private OasTables.Gis adjusted(OasTables published, YearMonth target, InflationIndex prices) {
        var cache = cache(prices);
        var known = cache.get(
                Key.builder().published(published.getQuarter()).quarter(target).build());
        if (known != null) {
            return known;
        }
        var gis = published.getGis();
        for (YearMonth q = published.getQuarter().plusMonths(3); !q.isAfter(target); q = q.plusMonths(3)) {
            var key = Key.builder().published(published.getQuarter()).quarter(q).build();
            var kept = cache.get(key);
            if (kept != null) {
                gis = kept;
                continue;
            }
            var step = pension.findLater(q, prices)
                    .orElseThrow(() -> new IllegalStateException("No adjustment after the table's quarter"));
            gis = gis.adjusted(step.ratio(), published.getPensionIndexing());
            cache.put(key, gis);
        }
        return gis;
    }

    private Map<Key, OasTables.Gis> cache(InflationIndex index) {
        return index.tables().of(this, ConcurrentHashMap::new);
    }

    @Builder(toBuilder = true)
    private record Key(YearMonth published, YearMonth quarter) {
        Key {
            requireNonNull(published);
            requireNonNull(quarter);
        }
    }
}
