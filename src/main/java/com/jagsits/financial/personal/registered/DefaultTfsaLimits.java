package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.reference.*;
import java.math.BigDecimal;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/**
 * From reference/registered/tfsa.json. Indexed as s. 117.1 does (each year's CPI ratio to three decimals, from last
 * year's unrounded amount), rounded to $500 (s. 207.01(1)); past the published years the unrounded amount grows with
 * the plan's inflation.
 */
@RequiredArgsConstructor
@SuppressWarnings("ClassCanBeRecord")
class DefaultTfsaLimits implements TfsaLimits {

    private final IndexedByYear<DollarLimit> limits;
    private final Rate overContributionTaxPerMonthRate;
    private final int minimumAge;
    private final TablesUsed tables;

    static DefaultTfsaLimits of(Undated<Reference> read) {
        var reference = read.file();
        var rules = reference.getRules();
        var indexed = rules.getIndexedLimit();
        var limits = new TreeMap<Year, DollarLimit>();
        reference.getAnnualLimit().forEach((key, limit) -> {
            Year year = Year.parse(key);
            limits.put(
                    year,
                    DollarLimit.builder()
                            .limit(limit)
                            .unrounded(
                                    year.equals(indexed.getYear())
                                            ? WorkingMoney.of(indexed.getAmount())
                                            : limit.toWorking())
                            .indexing(rules.getIndexing())
                            .build());
        });
        return new DefaultTfsaLimits(
                IndexedByYear.of(ByYear.of(limits)),
                rules.getOverContributionTax().getPerMonthRate(),
                rules.getMinimumAge(),
                read.used());
    }

    @Override
    public TablesUsed tablesUsed() {
        return tables;
    }

    @Override
    public Money annualLimit(Year year, InflationIndex inflation) {
        if (year.isBefore(limits.published().yearFor(year))) {
            return Money.ZERO;
        }
        return limits.forYear(year, inflation).limit();
    }

    @Override
    public Rate overContributionTaxPerMonthRate() {
        return overContributionTaxPerMonthRate;
    }

    @Override
    public int minimumAge() {
        return minimumAge;
    }

    @Value
    @Builder
    static class Reference implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        Map<String, Money> annualLimit;
        Rules rules;
    }

    @Value
    @Builder
    static class Rules {
        int minimumAge;
        Indexing indexing;
        IndexedLimit indexedLimit;
        OverContributionTax overContributionTax;
    }

    @Value
    @Builder
    static class IndexedLimit {
        Year year;
        BigDecimal amount;
    }

    @Value
    @Builder
    static class OverContributionTax {
        Rate perMonthRate;
    }
}
