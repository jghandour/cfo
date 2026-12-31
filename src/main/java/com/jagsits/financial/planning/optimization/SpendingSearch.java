package com.jagsits.financial.planning.optimization;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Futures;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.Threshold;
import com.jagsits.financial.planning.optimization.DecisionVariable.Variant;
import com.jagsits.financial.planning.optimization.Evaluation.Run;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.function.IntSupplier;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The highest spending's run of a candidate: the most extra spending a year its plan stays feasible with, to the
 * dollar step, each guess run under the stress cases (they decide the score); none when it isn't without any. The plan
 * as given searches from nothing; subsequent steps gallop from the latest settled feasible trial's answer
 * (Threshold.Bracket, in steps). The guesses the next few steps could take, as many as its lanes, are run together,
 * then the steps taken from their results: the same steps, so the same answer and the same tables, sooner while cores
 * would sit idle.
 */
@RequiredArgsConstructor
final class SpendingSearch implements CandidateRun {

    private static final Money STEP_MONEY = Money.of(ExtraSpending.STEP);

    private final Goal goal;
    private final Evaluation evaluation;
    private final ExtraSpending.From from;
    /** Latest settled feasible trial's answer, in steps; updated between batches on the search thread. */
    private volatile @Nullable Long hint;

    @Override
    public Trial run(List<Integer> choices, Variant variant, IntSupplier lanes) {
        var none = evaluation.underStress(choices, ExtraSpending.added(variant, BigDecimal.ZERO, from));
        if (!none.feasible()) {
            return none.trial(goal, choices, Money.ZERO, TablesUsed.NONE);
        }
        var runs = new HashMap<Long, Run>();
        runs.put(0L, none);
        var tables = TablesUsed.NONE;
        boolean asGiven = evaluation.isAsGiven(choices);
        var bracket = bracket(asGiven ? null : hint);
        for (var guess = bracket.findNext(); guess.isPresent(); guess = bracket.findNext()) {
            if (!runs.containsKey(guess.getAsLong())) {
                int currentLanes = lanes.getAsInt();
                int depth = 1;
                while ((1 << (depth + 1)) - 1 <= currentLanes) {
                    depth++;
                }
                var ahead = bracket.ahead(depth).stream()
                        .filter(g -> !runs.containsKey(g))
                        .toList();
                var ran = Futures.joinAll(ahead.stream()
                        .map(g -> evaluation.submit(
                                choices,
                                () -> evaluation.underStress(choices, ExtraSpending.added(variant, dollars(g), from))))
                        .toList());
                for (int i = 0; i < ahead.size(); i++) {
                    runs.put(ahead.get(i), ran.get(i));
                }
            }
            var run = getRequired(runs, guess.getAsLong());
            tables = tables.plus(run.tables());
            bracket = bracket.after(guess.getAsLong(), run.feasible());
        }
        return getRequired(runs, bracket.found()).trial(goal, choices, Money.of(dollars(bracket.found())), tables);
    }

    @Override
    public void observed(Trial best) {
        if (best.feasible() && best.extraSpending().isPositive()) {
            hint = best.extraSpending().wholeSteps(STEP_MONEY, RoundingMode.UNNECESSARY);
        }
    }

    /** Without a hint (or a hint of none), doubling from the first guess; from one, galloping from it. */
    private static Threshold.Bracket bracket(@Nullable Long hint) {
        long most = steps(ExtraSpending.MOST);
        return hint == null || hint == 0
                ? Threshold.Bracket.doubling(steps(ExtraSpending.FIRST_GUESS), most)
                : Threshold.Bracket.galloping(hint, most);
    }

    private static long steps(BigDecimal dollars) {
        return dollars.divide(ExtraSpending.STEP).longValueExact();
    }

    private static BigDecimal dollars(long steps) {
        return ExtraSpending.STEP.multiply(BigDecimal.valueOf(steps));
    }
}
