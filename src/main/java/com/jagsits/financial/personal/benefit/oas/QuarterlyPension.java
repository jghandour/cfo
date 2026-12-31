package com.jagsits.financial.personal.benefit.oas;

import static com.jagsits.financial.common.Money.MC;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.reference.ByYear;
import java.math.BigDecimal;
import java.time.Year;
import java.time.YearMonth;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * OAS Act s. 7(2) to (4), OAS Regulations s. 8, 9: the quarter before's × the ratio of the Consumer Price Index for
 * the first adjustment quarter to the highest such index reached, the ratio and product rounded as the table's
 * pensionIndexing says; no adjustment while the index is not above that highest (s. 7(4)). The months Statistics
 * Canada has published are the table's; later ones grow from the last with the plan's inflation, to one decimal as
 * published.
 */
@RequiredArgsConstructor
final class QuarterlyPension {

    private final ByYear<OasTables> tables;

    Optional<Step> findLater(YearMonth month, InflationIndex index) {
        var table = tables.forYear(Year.from(month));
        YearMonth quarter = quarterOf(month);
        if (!quarter.isAfter(table.getQuarter())) {
            return Optional.empty();
        }
        return Optional.of(adjusted(table, quarter, index));
    }

    private Step adjusted(OasTables table, YearMonth target, InflationIndex index) {
        YearMonth published = table.getQuarter();
        var steps = steps(index);
        var known = steps.get(Key.builder().published(published).quarter(target).build());
        if (known != null) {
            return known;
        }
        Factor own = adjustmentIndex(table, published, index);
        Factor highest = findPublishedSecondAdjustmentIndex(table, published)
                .filter(second -> second.compareTo(own) > 0)
                .orElse(own);
        Step step = Step.builder()
                .amount(table.getMaximumMonthly())
                .product(table.getMaximumMonthly().toWorking())
                .ratio(Factor.ONE)
                .highest(highest)
                .build();
        for (YearMonth q = published.plusMonths(3); !q.isAfter(target); q = q.plusMonths(3)) {
            var key = Key.builder().published(published).quarter(q).build();
            Step previous = step;
            YearMonth at = q;
            step = steps.computeIfAbsent(key, _ -> previous.next(adjustmentIndex(table, at, index), table));
        }
        return step;
    }

    /**
     * A published quarter's product, which a deferred full pension rounds from once (Regulations s. 8(2)): it was an
     * adjustment too, the quarter before's published amount × the ratio its CPI months give (October 2026: $751.97 ×
     * 1.014 = $762.49758); its amount where the table doesn't have them, or the index didn't rise (s. 7(4)).
     */
    WorkingMoney publishedProduct(OasTables table, YearMonth quarter) {
        WorkingMoney amount = table.findPublishedMaximumMonthly(quarter)
                .orElse(table.getMaximumMonthly())
                .toWorking();
        var before = table.findPublishedMaximumMonthly(quarter.minusMonths(3));
        var first = publishedAdjustmentIndex(table, quarter);
        var second = findPublishedSecondAdjustmentIndex(table, quarter);
        if (before.isEmpty()
                || first.isEmpty()
                || second.isEmpty()
                || first.get().compareTo(second.get()) <= 0) {
            return amount;
        }
        return before.get()
                .toWorking()
                .times(table.getPensionIndexing().yearlyFactor(first.get().dividedBy(second.get())));
    }

    /**
     * The payment quarter's second adjustment quarter's index: the quarter before's first, unless the index fell since
     * a higher one, which s. 7(4)(b) deems the second until the index is above it again; the highest of the quarters
     * before whose months the table has.
     */
    private static Optional<Factor> findPublishedSecondAdjustmentIndex(OasTables table, YearMonth paymentQuarter) {
        Optional<Factor> highest = Optional.empty();
        for (YearMonth q = paymentQuarter.minusMonths(3); ; q = q.minusMonths(3)) {
            var index = publishedAdjustmentIndex(table, q);
            if (index.isEmpty()) {
                return highest;
            }
            if (highest.isEmpty() || index.get().compareTo(highest.get()) > 0) {
                highest = index;
            }
        }
    }

    private static Optional<Factor> publishedAdjustmentIndex(OasTables table, YearMonth paymentQuarter) {
        YearMonth first = firstAdjustmentMonth(table, paymentQuarter);
        BigDecimal sum = BigDecimal.ZERO;
        for (int m = 0; m < 3; m++) {
            var month = table.findConsumerPriceIndex(first.plusMonths(m));
            if (month.isEmpty()) {
                return Optional.empty();
            }
            sum = sum.add(month.get().value());
        }
        return Optional.of(average(table, sum));
    }

    /** s. 2. */
    private static Factor adjustmentIndex(OasTables table, YearMonth paymentQuarter, InflationIndex index) {
        YearMonth first = firstAdjustmentMonth(table, paymentQuarter);
        BigDecimal sum = BigDecimal.ZERO;
        for (int m = 0; m < 3; m++) {
            sum = sum.add(consumerPriceIndex(table, first.plusMonths(m), index).value());
        }
        return average(table, sum);
    }

    private static YearMonth firstAdjustmentMonth(OasTables table, YearMonth paymentQuarter) {
        return paymentQuarter.minusMonths(table.getFirstAdjustmentQuarterMonthsBefore());
    }

    /** Regulations s. 9(2). */
    private static Factor average(OasTables table, BigDecimal sum) {
        return Factor.of(sum.divide(BigDecimal.valueOf(3), MC)).roundedTo(table.getCpiAverageDecimals());
    }

    /**
     * A month's index: published, or the last published grown with the plan's inflation, to the decimals published.
     */
    private static Factor consumerPriceIndex(OasTables table, YearMonth month, InflationIndex index) {
        var published = table.findConsumerPriceIndex(month);
        if (published.isPresent()) {
            return published.get();
        }
        var last = table.getConsumerPriceIndex().getLast();
        return last.getIndexFactor()
                .times(index.between(last.getMonth(), month))
                .roundedTo(table.getCpiPublishedDecimals());
    }

    private Map<Key, Step> steps(InflationIndex index) {
        return index.tables().of(this, ConcurrentHashMap::new);
    }

    static YearMonth quarterOf(YearMonth month) {
        return month.withMonth((month.getMonthValue() - 1) / 3 * 3 + 1);
    }

    @Builder(toBuilder = true)
    private record Key(YearMonth published, YearMonth quarter) {
        Key {
            requireNonNull(published);
            requireNonNull(quarter);
        }
    }

    /**
     * A quarter's full pension.
     *
     * @param product the quarter before's × the ratio, unrounded, that Regulations s. 8(2) rounds once with a s. 7.1(1)
     *                increase; the amount where nothing was adjusted (or the table's published)
     * @param ratio   the CPI ratio the quarter adjusted by (Regulations s. 8(3)), the same for every amount the Act
     *                adjusts quarterly (s. 7(2), 12(2), 12.1(3), 22(4.2), 22.1(4)); 1 where nothing was adjusted
     * @param highest the highest first adjustment quarter's index reached so far: s. 7(4)'s second adjustment quarter
     */
    @Builder(toBuilder = true)
    record Step(Money amount, WorkingMoney product, Factor ratio, Factor highest) {
        Step {
            requireNonNull(amount);
            requireNonNull(product);
            requireNonNull(ratio);
            requireNonNull(highest);
        }

        /**
         * At the quarter's index: s. 7(4) adjusts only above the highest reached before, by the ratio to it.
         */
        Step next(Factor index, OasTables table) {
            if (index.compareTo(highest) <= 0) {
                return toBuilder().product(amount.toWorking()).ratio(Factor.ONE).build();
            }
            var rule = table.getPensionIndexing();
            Factor ratio = rule.yearlyFactor(index.dividedBy(highest));
            WorkingMoney product = amount.toWorking().times(ratio);
            return Step.builder()
                    .amount(rule.round(product))
                    .product(product)
                    .ratio(ratio)
                    .highest(index)
                    .build();
        }
    }
}
