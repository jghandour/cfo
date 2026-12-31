package com.jagsits.financial.planning.optimization;

import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.projection.ProjectionOutcome;
import com.jagsits.financial.planning.projection.RunInputs.EstateObjective;
import java.time.Year;
import java.util.Comparator;

/**
 * What a search makes the most of, in real (startDate) dollars: the higher a plan's score, the better (its amount, or
 * for tax the amount negated).
 */
enum Goal {
    MOST_TO_ESTATE {
        @Override
        Money amount(ProjectionOutcome outcome, Money extraSpending) {
            return requireNonNull(outcome.end().real().afterTaxEstate(), "the end of the plan has one");
        }

        @Override
        EstateObjective estateObjective() {
            return EstateObjective.MOST_TO_ESTATE;
        }
    },

    MOST_TO_HEIRS {
        @Override
        Money amount(ProjectionOutcome outcome, Money extraSpending) {
            return requireNonNull(outcome.end().real().toHeirs(), "the end of the plan has one");
        }
    },

    /**
     * The household fully retired soonest (its last taxpayer's retirement); among plans retiring then, the least
     * working time in all (which also lets a search move one taxpayer at a time), then the largest after-tax estate.
     */
    EARLIEST_RETIREMENT {
        @Override
        Money amount(ProjectionOutcome outcome, Money extraSpending) {
            return MOST_TO_ESTATE.amount(outcome, extraSpending);
        }

        @Override
        Comparator<Trial> order() {
            return comparing((Trial t) -> t.outcome().retired())
                    .thenComparingLong(t -> t.outcome().daysToRetirement())
                    .thenComparing(Trial.HIGHER_SCORE);
        }

        @Override
        EstateObjective estateObjective() {
            return EstateObjective.MOST_TO_ESTATE;
        }
    },

    /**
     * The most extra spending a year, in startDate dollars, from when the household is fully retired (ExtraSpending),
     * to the nearest $1,000.
     */
    HIGHEST_SPENDING {
        @Override
        Money amount(ProjectionOutcome outcome, Money extraSpending) {
            return extraSpending;
        }

        @Override
        CandidateRun runs(Evaluation evaluation, ExtraSpending.From spendingFrom) {
            return new SpendingSearch(this, evaluation, spendingFrom);
        }
    },

    LEAST_TAX {
        @Override
        Money amount(ProjectionOutcome outcome, Money extraSpending) {
            return outcome.totals().real().totalTax();
        }

        @Override
        Money score(ProjectionOutcome outcome, Money extraSpending) {
            return amount(outcome, extraSpending).negate();
        }

        @Override
        EstateObjective estateObjective() {
            return EstateObjective.LEAST_TAX;
        }
    },

    /**
     * For a plan that can't pay for everything: its first short year as late as possible (none, latest of all), then
     * the most to heirs.
     */
    LATEST_SHORTFALL {
        @Override
        Money amount(ProjectionOutcome outcome, Money extraSpending) {
            return MOST_TO_HEIRS.amount(outcome, extraSpending);
        }

        @Override
        Comparator<Trial> order() {
            Comparator<Trial> later = (a, b) -> firstShort(b).compareTo(firstShort(a));
            return later.thenComparing(Trial.HIGHER_SCORE);
        }

        // A plan that pays for everything is short latest of all.
        private static Year firstShort(Trial trial) {
            return trial.outcome().findFirstShortfallYear().orElse(Year.of(Year.MAX_VALUE));
        }
    };

    /**
     * The shares-at-death objective aligned with this goal: {@code MOST_TO_HEIRS}, {@code LATEST_SHORTFALL} and
     * {@code HIGHEST_SPENDING} keep the default ({@code MOST_TO_HEIRS}); {@code MOST_TO_ESTATE} and
     * {@code EARLIEST_RETIREMENT} measure the estate alone ({@code MOST_TO_ESTATE}); {@code LEAST_TAX} minimizes tax
     * ({@code LEAST_TAX}).
     */
    EstateObjective estateObjective() {
        return EstateObjective.MOST_TO_HEIRS;
    }

    /**
     * {@code extraSpending}: the highest sustainable spending's, found for the plan (zero for the other goals).
     */
    abstract Money amount(ProjectionOutcome outcome, Money extraSpending);

    Comparator<Trial> order() {
        return Trial.HIGHER_SCORE;
    }

    Money score(ProjectionOutcome outcome, Money extraSpending) {
        return amount(outcome, extraSpending);
    }

    CandidateRun runs(Evaluation evaluation, ExtraSpending.From spendingFrom) {
        return (choices, variant, _) -> evaluation.alone(variant).trial(this, choices, Money.ZERO, TablesUsed.NONE);
    }
}
