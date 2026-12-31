package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import java.time.Year;
import lombok.Builder;

/**
 * Taxable income (T2 line 360): net income (line 300) less the taxable dividends received (s. 112, line 320), the net
 * capital losses of other years (Schedule 4 Part 2), the gifts (Schedule 2) and the non-capital losses of other years
 * (Schedule 4 Part 1), in that order, each as the request claims it. Each line is written in whole dollars, half up, the next reading the written
 * figure.
 *
 * @param netIncome                   line 300: Schedule 1's net income as written, with the taxable dividends received
 * @param dividends                   line 320
 * @param incomeAfterNetCapitalLosses net income less the net capital losses deducted (the s. 112 dividends are never in
 *                                    it): what the year's loss and the foreign tax credit's share read
 */
@Builder(toBuilder = true)
record T2TaxableIncome(
        Money netIncome,
        Money dividends,
        T2Schedule4.NetCapitalLosses netCapitalLosses,
        Money incomeAfterNetCapitalLosses,
        T2Schedule2 gifts,
        T2Schedule4.NonCapitalLosses nonCapitalLosses,
        Money taxableIncome) {

    T2TaxableIncome {
        requireNonNull(netIncome);
        requireNonNull(dividends);
        requireNonNull(netCapitalLosses);
        requireNonNull(incomeAfterNetCapitalLosses);
        requireNonNull(gifts);
        requireNonNull(nonCapitalLosses);
        requireNonNull(taxableIncome);
    }

    @Builder(toBuilder = true)
    record Inputs(
            Year year,
            LawChanges law,
            CorporateTaxTables.Federal fed,
            T2Schedule1 net,
            T2Schedule6 gains,
            T2Schedule3 received) {
        Inputs {
            requireNonNull(year);
            requireNonNull(law);
            requireNonNull(fed);
            requireNonNull(net);
            requireNonNull(gains);
            requireNonNull(received);
        }
    }

    static T2TaxableIncome of(Inputs inputs, CorporateTaxYear c) {
        Year year = inputs.year();
        var law = inputs.law();
        var fed = inputs.fed();
        var net = inputs.net();
        var gains = inputs.gains();
        var received = inputs.received();
        Money dividends = received.taxableDividendsDeductible();
        Money netIncome = net.lines().netIncome();
        var netCapitalLosses = T2Schedule4.NetCapitalLosses.of(year, law, c, gains);
        Money income = netIncome.minus(dividends).minus(netCapitalLosses.deduction());
        var gifts = T2Schedule2.of(year, c, fed.getDonations(), netIncome);
        var nonCapitalLosses = T2Schedule4.NonCapitalLosses.of(year, c, income);
        return T2TaxableIncome.builder()
                .netIncome(netIncome)
                .dividends(dividends)
                .netCapitalLosses(netCapitalLosses)
                .incomeAfterNetCapitalLosses(income)
                .gifts(gifts)
                .nonCapitalLosses(nonCapitalLosses)
                .taxableIncome(income.atLeastZero()
                        .minus(gifts.deducted())
                        .minus(nonCapitalLosses.deduction())
                        .atLeastZero())
                .build();
    }

    /** Schedule 4 as the return files it. */
    T2Schedule4.Lines schedule4() {
        return T2Schedule4.Lines.builder()
                .loss(T2Schedule4.Part1Loss.builder()
                        .netIncome(netIncome)
                        .netCapitalLossesDeducted(netCapitalLosses.deduction())
                        .taxableDividendsDeductible(dividends)
                        .currentYearLoss(nonCapitalLosses.loss().negate())
                        .build())
                .nonCapital(nonCapitalLosses.lines())
                .capital(netCapitalLosses.lines())
                .build();
    }
}
