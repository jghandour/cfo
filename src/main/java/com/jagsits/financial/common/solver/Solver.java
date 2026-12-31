package com.jagsits.financial.common.solver;

import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.Id;
import com.jagsits.financial.common.solver.Convergence.Measure;
import java.time.Year;
import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;

/**
 * The engine's solvers, each with its warning ({@code <name>_NOT_SETTLED}) for when it stops short, and the measure of
 * its miss (its solver's: a warning is made only from a convergence in that measure): the books then approximate (a
 * payment that didn't settle), or a strategy's target only missed (a fill drawing beside its target, a split short of
 * the least tax), every amount still booked as the rules say.
 */
@RequiredArgsConstructor
public enum Solver {
    FILL(
            "The bracket fill didn't reach its target in %s steps: it drew the last step's amount, this far from the"
                    + " target taxable income.",
            Measure.OFF_TARGET, false),
    TAX(
            "The final returns' tax didn't settle in %s rounds of paying it: the last round still paid or refunded this"
                    + " much.",
            Measure.LAST_CHANGE, true),
    CORPORATE_TAX(
            "The corporations' tax payments didn't settle in %s rounds: the year uses the last round's, which"
                    + " still changed this much.",
            Measure.LAST_CHANGE, true),
    WIND_UP(
            "The wind-up's dividends didn't settle in %s rounds: it pays the last round's, which still changed this"
                    + " much (less than a cent where it reads $0.00).",
            Measure.NO_CHANGE, true),
    CORPORATE_YEARS(
            "A corporation's return, filed at its year end on its associated group's agreement as the plan's last run"
                    + " had it, was reassessed on the agreement as the calendar year's last return filed it (s. 125(3)),"
                    + " and the reassessment didn't come to nil in %s runs of the plan: it stands as booked, owed with"
                    + " the next year's balance, which opened on the return as reassessed; its net tax or a pool at the"
                    + " year's end moved this much.",
            Measure.LAST_CHANGE, false),
    PAYMENTS(
            "The corporations' payments to the household didn't settle in %s reruns of the plan: the last run's"
                    + " short payments and draws stay shortfalls, and the round before it still changed a payment, a draw"
                    + " limit, an elected dividend or a pool's year-end figure this much.",
            Measure.LAST_CHANGE, false),
    PENSION_SPLIT(
            "The pension split search ran out of its %s couple filings on a part of the range: it uses the split"
                    + " with the least tax it found, the tax at most this much more than the least.",
            Measure.UNEXPLORED, false),
    CAPITAL_DIVIDEND(
            "The search for the 50%% solution's capital dividend (T2054 line 100) ran out of its %s evaluations: it"
                    + " elects the best amount it found, the heirs' share still this much more at stake.",
            Measure.UNEXPLORED, false),
    LOSS_CARRIED_BACK(
            "The search for the part of the estate's net capital loss carried back to the final return (s. 164(6)(c))"
                    + " ran out of its %s evaluations: it carries back the whole excess, or the part it found leaving the"
                    + " estate more by more than the returns' rounding, the estate's outcome still this much more at"
                    + " stake.",
            Measure.UNEXPLORED, false),
    LOSS_YEAR_RATE(
            "The loss year's blended inclusion rate didn't settle in %s workings of its net capital loss carried back"
                    + " (its gains follow what the carry-back refunds): the year files the last working's, carrying back"
                    + " the loss at the rate that working used, its net capital loss still moved this much.",
            Measure.NO_CHANGE, true),
    REFUND_KEPT(
            "The refund kept by a corporation didn't settle in %s rounds: its holders are paid the last round's, which"
                    + " still changed this much.",
            Measure.NO_CHANGE, true),
    CHILD_CARE(
            "Child care's elections didn't settle in %s rounds of filing the supporting person's incomes: the year files"
                    + " the last round's, the household's tax this much from the round before's.",
            Measure.NO_CHANGE, false),
    LOST_GIFTS(
            "The search for the least claim of a dying person's gifts that leaves the household's tax least ran out of"
                    + " its %s evaluations: it claims the least it found leaving that tax, at most this much more than"
                    + " the least.",
            Measure.OFF_TARGET, false),
    GIFT_CLAIM(
            "The search for the claim of an estate's gifts that leaves its T3 tax least (Schedule 9) ran out of its %s"
                    + " evaluations: it claims the least it found leaving the least tax it found, the tax at most this"
                    + " much more than the least.",
            Measure.UNEXPLORED, false),
    FOREIGN_TAX_DEDUCTION(
            "The deduction of the foreign tax the credits leave (T1 line 23200, s. 20(12)) didn't settle in %s rounds:"
                    + " the return claims from the last round's, which still changed this much.",
            Measure.NO_CHANGE, false),
    WORKERS_BENEFIT_ADD_BACK(
            "The Canada workers benefit advances' amount in the foreign tax credit's tax otherwise payable (s. 120.4(3)'s"
                    + " B in s. 126(7)) didn't settle in %s rounds of filing the year: the returns file the last"
                    + " round's, which still moved it this much.",
            Measure.NO_CHANGE, false);

    private final String message;

    private final Measure measure;
    private final boolean booksApproximate;

    public Warning notSettled(Year year, List<? extends Id> about, Convergence convergence) {
        if (convergence.measure() != measure) {
            throw new IllegalArgumentException(name() + " misses by " + measure + ", not " + convergence.measure());
        }
        return Warning.builder()
                .year(year)
                .code(code())
                .about(List.copyOf(about))
                .amount(convergence.missed())
                .message(String.format(message, convergence.limit()))
                .build();
    }

    /** Whether the warning is this solver's. */
    public boolean warned(Warning warning) {
        return code().equals(warning.code());
    }

    public static boolean isNotSettled(Warning warning) {
        return Arrays.stream(values()).anyMatch(s -> s.code().equals(warning.code()));
    }

    /** Whether the warning is a solver's that left a year's books approximate, not only a target missed. */
    public static boolean leavesBooksApproximate(Warning warning) {
        return Arrays.stream(values())
                .anyMatch(s -> s.booksApproximate && s.code().equals(warning.code()));
    }

    /** The measure of the solver's miss, the one its warning's convergence is in. */
    public Measure measure() {
        return measure;
    }

    private String code() {
        return name() + "_NOT_SETTLED";
    }
}
