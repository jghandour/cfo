package com.jagsits.financial.payroll;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.Indexing;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.math.BigDecimal;
import java.time.Month;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/** reference/payroll/payroll-tax/on.json. */
@Value
@Builder
@SuppressWarnings("ClassCanBeRecord")
class OntarioEmployerHealthTaxTables implements ReferenceFile {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    /** In order; the last has no upper bound. */
    List<RateBand> rates;
    /** The exemption amount before exemptionIndexing's first period. */
    Money exemption;

    ExemptionIndexing exemptionIndexing;
    /** Ontario's Consumer Price Index by month as published (Employer Health Tax Act s. 2.1.1(4)), in order. */
    List<MonthlyIndex> consumerPriceIndex;

    /**
     * s. 2.1.1(4): a 12-month period's index is its months' sum "divided by 12", rounded "to the
     * nearest one-thousandth".
     */
    private static final int MONTHS = 12;

    private static final int INDEX_DECIMALS = 3;

    /** No exemption when the payroll, with associated employers', is more than this. */
    Money exemptionPayrollLimit;
    /** Payroll above which EHT is paid by monthly instalments. */
    Money instalmentThreshold;

    /** The rate for a year's remuneration: the first band it's within (it applies to all of it). */
    Rate rate(Money remuneration) {
        return rates.stream()
                .filter(r -> r.getUpTo() == null || !remuneration.isGreaterThan(r.getUpTo()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("The last EHT rate must have no bound"))
                .getRate();
    }

    /**
     * The exemption amount for {@code year}: from each period's first year, last period's unrounded amount × Y/Z, the
     * Consumer Price Index for the 12 months to September 30 of the year before over the one periodYears before it, the
     * ratio and the result rounded as indexing says (Employer Health Tax Act s. 2.1.1(1) to (3)).
     */
    Money exemptionAmount(Year year, InflationIndex prices) {
        var rule = exemptionIndexing;
        if (year.isBefore(rule.getFrom())) {
            return exemption;
        }
        Factor factor = Factor.ONE;
        for (Year first = rule.getFrom(); !first.isAfter(year); first = first.plusYears(rule.getPeriodYears())) {
            Year last = first.minusYears(1);
            Factor ratio = consumerPriceIndex(last, prices)
                    .dividedBy(consumerPriceIndex(last.minusYears(rule.getPeriodYears()), prices));
            factor = factor.times(rule.getIndexing().yearlyFactor(ratio));
        }
        return rule.getIndexing().indexed(exemption, factor);
    }

    /**
     * The Consumer Price Index for the 12 months to September 30 of {@code year}: the months' sum ÷ 12, to the
     * thousandth, half up (s. 2.1.1(4)); for a year not yet published, the latest published such period's grown by
     * {@code prices} to it, rounded the same.
     */
    private Factor consumerPriceIndex(Year year, InflationIndex prices) {
        Year published = year;
        while (twelveMonthsTo(published).size() < MONTHS) {
            published = published.minusYears(1);
            if (published.isBefore(Year.from(consumerPriceIndex.getFirst().getMonth()))) {
                throw new IllegalStateException("No published Consumer Price Index for the year to September " + year);
            }
        }
        Factor sum = Factor.of(twelveMonthsTo(published).stream()
                .map(m -> m.getIndexFactor().value())
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        Factor average = sum.dividedBy(Factor.of(MONTHS)).roundedTo(INDEX_DECIMALS);
        return published.equals(year)
                ? average
                : average.times(prices.between(published, year)).roundedTo(INDEX_DECIMALS);
    }

    private List<MonthlyIndex> twelveMonthsTo(Year year) {
        YearMonth from = year.minusYears(1).atMonth(Month.OCTOBER);
        YearMonth to = year.atMonth(Month.SEPTEMBER);
        return consumerPriceIndex.stream()
                .filter(m -> !m.getMonth().isBefore(from) && !m.getMonth().isAfter(to))
                .toList();
    }

    @Value
    @Builder
    static class MonthlyIndex {
        YearMonth month;
        Factor indexFactor;
    }

    /**
     * The exemption amount's indexing: for each period of periodYears from the year from, by the index's growth over
     * the period's years before it, the ratio and the result rounded as indexing says.
     */
    @Value
    @Builder
    static class ExemptionIndexing {
        Year from;
        int periodYears;
        Indexing indexing;
    }

    @Value
    @Builder
    static class RateBand {
        /** Remuneration up to and including this; null: no bound. */
        @Nullable
        Money upTo;

        Rate rate;
    }
}
