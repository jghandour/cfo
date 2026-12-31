package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import java.time.Year;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;

/**
 * One year's returns, each worked out once: a household's searches ask for the same ones again (a point's slope taken
 * twice, no split before the search and in it, a claim that changes one return of the two, the answer).
 */
@RequiredArgsConstructor
final class YearReturns {

    private static final Money HUNDRED = Money.of(100);

    private final T1Return t1;

    /** How a return leaving its s. 20(12) deduction out is worked: refused, or chosen by the electing engine's rule. */
    private final Choosing choosing;

    private final Year year;
    private final InflationIndex inflation;
    private final Map<TaxpayerIncome, PersonalTax> returnsCache = new HashMap<>();

    Year year() {
        return year;
    }

    InflationIndex inflation() {
        return inflation;
    }

    PersonalTax of(TaxpayerIncome income) {
        return returnsCache.computeIfAbsent(income, i -> choosing.tax(t1, year, i, Money.ZERO, inflation));
    }

    /**
     * Only the return's total tax and whether minimum tax applies, reusing a cached full filing when already computed
     * and skipping report-only objects when no foreign non-business-income tax search is needed.
     */
    T1Return.TaxTotal taxTotal(TaxpayerIncome income) {
        var cached = returnsCache.get(income);
        if (cached != null) {
            return T1Return.TaxTotal.of(cached);
        }
        if (income.lines().foreignNonBusinessTaxPaid().isPositive()) {
            return T1Return.TaxTotal.of(of(income));
        }
        return t1.taxTotal(year, income, inflation);
    }

    /** {@link T1Return#lineNoise}, in the return's province. */
    WorkingMoney lineNoise(TaxpayerIncome income) {
        return t1.lineNoise(income.province());
    }

    /** {@link T1Return#lineNoiseWithClaims}, in the return's province. */
    WorkingMoney lineNoiseWithClaims(TaxpayerIncome income) {
        return t1.lineNoiseWithClaims(income.province());
    }

    ProvincialTax provincial(TaxpayerIncome income) {
        return t1.provincial(income.province());
    }

    /** {@link T1Return#rateFalls}. */
    List<RateChange> rateFalls(TaxpayerIncome income) {
        return t1.rateFalls(year, inflation, income);
    }

    /** {@link T1Return#regularRateRises}. */
    List<RateChange> regularRateRises(TaxpayerIncome income) {
        return t1.regularRateRises(year, inflation, income);
    }

    /** {@link T1Return#minimumAmountKinks}. */
    List<RateChange> minimumAmountKinks(TaxpayerIncome income) {
        return t1.minimumAmountKinks(year, inflation, income);
    }

    PersonalTax withMarginalRate(TaxpayerIncome income) {
        return of(income).withMarginalRate(marginalRate(income));
    }

    /**
     * The return with $100 more counts the dependants the return does: the order of the spouses' incomes a province's
     * rule reads is the return's, as the spouse's return reads it (TaxpayerIncome.ProvincialDependants).
     */
    Rate marginalRate(TaxpayerIncome income) {
        return marginalRate(income, of(income));
    }

    /**
     * {@link #marginalRate(TaxpayerIncome)} when {@code tax} is already the filed return of {@code income}: its line 41500
     * is the household filing's, which the return with $100 more isn't, so it's left out of both.
     */
    Rate marginalRate(TaxpayerIncome income, PersonalTax tax) {
        var next = choosing.tax(t1, year, withDependantsCounted(income, tax), HUNDRED, inflation);
        Money filed = tax.totalTax().minus(tax.advancedWorkersBenefitAddBack());
        return Rate.of(next.totalTax().minus(filed).ratioTo(HUNDRED));
    }

    private static TaxpayerIncome withDependantsCounted(TaxpayerIncome income, PersonalTax tax) {
        var dependants = income.claims().provincialDependants();
        if (dependants.spouseIncome() == null) {
            return income;
        }
        return income.withClaims(income.claims()
                .withProvincialDependants(TaxpayerIncome.ProvincialDependants.of(dependants.at(tax.netIncome()))));
    }
}
