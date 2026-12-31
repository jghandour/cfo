package com.jagsits.financial.app;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.corporate.tax.NotionalAccountYear;
import com.jagsits.financial.planning.corporation.projector.CorporateYear;
import java.time.Year;
import org.assertj.core.api.WithAssertions;

/**
 * What a corporation pays out of its notional accounts stays within them, every year of every plan the scenarios and
 * the benchmark run: capital dividends within the CDA (an excess is taxed under Part III, s. 184), eligible dividends
 * within the GRIP (an excessive designation, s. 185.1), each dividend refund within the RDTOH it's drawn from
 * (s. 129(1)). A pool may still close below zero where the law takes it there after it's paid out (a loss carried back
 * off the GRIP, losses undoing the CDA's gains).
 */
final class CorporatePoolsChecks implements WithAssertions {

    void payoutsStayWithinThePools(PlanCase plan) {
        var response = plan.projection();
        for (var year : response.years()) {
            year.corporations().forEach((id, corporation) -> {
                var nominal = corporation.nominal();
                nominal.findEarlierYear().ifPresent(earlier -> checkRow(plan, year.year(), id.value(), earlier));
                checkRow(plan, year.year(), id.value(), nominal);
            });
        }
    }

    private void checkRow(PlanCase plan, Year year, String id, CorporateYear row) {
        var tax = row.tax();
        String at = "%s %s %s: ".formatted(plan, year, id);
        assertWithin(at + "capital dividends", tax.cda().reductions(), available(tax.cda()));
        // Its GRIP's reductions also take a loss carried back (s. 89(1) B): the dividends paid, less an excess
        // designated.
        var paid = row.dividendsPaid();
        assertWithin(
                at + "eligible dividends",
                paid.toPeople()
                        .eligible()
                        .plus(paid.toCorporations().eligible())
                        .minus(tax.excessEligibleDividends()),
                available(tax.grip()));
        var refund = tax.dividendRefund();
        Money eligible = available(tax.eligibleRdtoh());
        assertWithin(at + "the eligible dividends' refund", refund.eligible(), eligible);
        assertWithin(at + "the dividend refund", refund.total(), eligible.plus(available(tax.nonEligibleRdtoh())));
    }

    private static Money available(NotionalAccountYear pool) {
        return pool.opening().atLeastZero().plus(pool.additions().atLeastZero());
    }

    private void assertWithin(String what, Money paid, Money available) {
        assertThat(paid.minus(available).isPositive())
                .as("%s %s past %s", what, paid, available)
                .isFalse();
    }
}
