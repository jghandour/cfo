package com.jagsits.financial.common.reference;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import java.time.Year;
import java.time.YearMonth;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * A table published for one quarter (OAS and GIS amounts), adjusted each quarter by the index since its quarter and
 * never below the quarter before (OAS Act s. 7, 12: when prices fall nothing changes until they are back above where
 * they were). The amounts aren't rounded: each quarter's is the published amount × the highest ratio reached. A month
 * before its table's quarter is indexed back.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class IndexedByQuarter<T extends Indexable<T>> {

    private final ByYear<T> tables;
    private final Function<T, YearMonth> quarter;

    public static <T extends Indexable<T>> IndexedByQuarter<T> of(ByYear<T> tables, Function<T, YearMonth> quarter) {
        return new IndexedByQuarter<>(tables, quarter);
    }

    public ByYear<T> published() {
        return tables;
    }

    public TablesUsed used(YearMonth month) {
        return tables.used(Year.from(month));
    }

    public T forMonth(YearMonth month, InflationIndex index) {
        Map<YearMonth, T> quarters = index.tables().of(this, ConcurrentHashMap::new);
        return quarters.computeIfAbsent(
                quarterOf(month), _ -> tables.forYear(Year.from(month)).indexed(factor(month, index)));
    }

    public Factor factor(YearMonth month, InflationIndex index) {
        T table = tables.forYear(Year.from(month));
        YearMonth published = quarter.apply(table);
        YearMonth target = quarterOf(month);
        if (!target.isAfter(published)) {
            return index.between(published, target);
        }
        Factor highest = Factor.ONE;
        for (YearMonth q = published.plusMonths(3); !q.isAfter(target); q = q.plusMonths(3)) {
            highest = highest.max(index.between(published, q));
        }
        return highest;
    }

    /**
     * The month's quarter's prices of its table's published quarter's, falling as well as rising: what an amount that
     * follows prices both ways is restated by (factor's floor is the amounts' own, never below the quarter before).
     */
    public Factor prices(YearMonth month, InflationIndex index) {
        return index.between(quarter.apply(tables.forYear(Year.from(month))), quarterOf(month));
    }

    private static YearMonth quarterOf(YearMonth month) {
        return month.withMonth((month.getMonthValue() - 1) / 3 * 3 + 1);
    }
}
