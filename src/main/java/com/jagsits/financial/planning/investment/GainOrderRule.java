package com.jagsits.financial.planning.investment;

import static java.util.Comparator.comparing;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/** Cash holdings are sold first; otherwise each sold out before the next, ties in the order listed. */
final class GainOrderRule implements TradingRule {

    private final boolean mostFirst;
    private final boolean[] cash;

    GainOrderRule(boolean mostFirst, List<Investment> investments) {
        this.mostFirst = mostFirst;
        this.cash = new boolean[investments.size()];
        for (int i = 0; i < investments.size(); i++) {
            this.cash[i] = investments.get(i).isCash();
        }
    }

    @Override
    public void sell(Money[] values, Money[] costBases, Money value, Money amount) {
        var takes = takes(values, costBases, value, amount);
        for (int i = 0; i < values.length; i++) {
            if (takes[i].isPositive()) {
                costBases[i] = cash[i]
                        ? values[i].minus(takes[i])
                        : costBases[i].minus(costBases[i]
                                .proRata(takes[i], values[i])
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                values[i] = values[i].minus(takes[i]);
            }
        }
    }

    private Money[] takes(Money[] values, Money[] costBases, Money value, Money amount) {
        var takes = new Money[values.length];
        Arrays.fill(takes, Money.ZERO);
        Comparator<Integer> byGain =
                comparing(i -> values[i].minus(costBases[i]).shareOf(values[i]));
        Comparator<Integer> orderBy = Comparator.<Integer, Boolean>comparing(i -> !cash[i])
                .thenComparing(mostFirst ? byGain.reversed() : byGain);
        var order = IntStream.range(0, values.length)
                .filter(i -> values[i].isPositive())
                .boxed()
                .sorted(orderBy)
                .toList();
        Money left = amount.min(value);
        for (int i : order) {
            if (!left.isPositive()) {
                break;
            }
            takes[i] = left.min(values[i]);
            left = left.minus(takes[i]);
        }
        return takes;
    }
}
