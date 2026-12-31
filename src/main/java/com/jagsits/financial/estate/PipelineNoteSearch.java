package com.jagsits.financial.estate;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.solver.Threshold;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.CapitalDividendFound;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Held;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.LevelledOutcome;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.PipelineBasis;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.PipelineHeld;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.PipelineNoteSearchScope;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.PipelineNoteSearcher;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.personal.tax.PersonalTaxResponse;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Searches the promissory note D (ITA s. 84.1(1)(b)) of a single pipeline holding from nil to {@code noteLimit},
 * maximizing what reaches the heirs (and taking the largest note on a tie). Splits the non-distributed and
 * monotone-distributed fast paths from the general levelled range search.
 */
@RequiredArgsConstructor
final class PipelineNoteSearch {

    /** Initial budget for a loose base ceiling when without-shares tax is positive before computing {@code leastTax}. */
    private static final int LOOSE_CEILING_PROBE = 100;

    @Builder
    private record NoteEvaluated(LevelledOutcome outcome, PipelineHeld held, Money taxOnShares) {}

    @Builder
    private record BestNote(Money note, Money heirs) {
        BestNote betterOf(Money candidateNote, Money candidateHeirs) {
            if (candidateHeirs.isGreaterThan(heirs)
                    || (candidateHeirs.equals(heirs) && candidateNote.isGreaterThan(note))) {
                return BestNote.builder()
                        .note(candidateNote)
                        .heirs(candidateHeirs)
                        .build();
            }
            return this;
        }
    }

    /** Evaluates raw and adjusted pipeline outcomes at a candidate trial holding list. */
    interface Evaluator {
        SharesAtDeath.Outcome raw(List<Held> trial);

        Money adjustedToHeirs(List<Held> trial, SharesAtDeath.Outcome raw);
    }

    private final PipelineNoteEvaluations evaluations;
    private final Holding holding;
    private final Money value;
    private final PipelineBasis basis;
    private final Holding.Pipeline pipeline;
    private final boolean distributed;
    private final boolean anyGiven;
    private final boolean monotoneFinal;
    private final PersonId person;
    private final PersonalTaxResponse withoutShares;
    private final List<Held> best;
    private final int index;
    private final PipelineNoteSearcher searcher;
    private final int capitalDividendLimit;
    private final boolean noPreceding;
    private final Money withoutTax;
    private final Money maxPrecedingRefund;
    private final WorkingMoney baseReturnNoise;
    private final WorkingMoney filingNoise;
    private final SharesAtDeathRules rules;
    private final LossCarriedBackChosen lossCarriedBack;
    private final Evaluator evaluator;

    Money choose(Money noteLimit) {
        if (!distributed && !anyGiven) {
            return searchNonDistributed(noteLimit);
        }
        if (monotoneFinal && distributed) {
            return searchDistributedMonotone(noteLimit);
        }
        return searchNoteRange(Money.ZERO, noteLimit);
    }

    private Money evalHeirs(Money note) {
        var trial = trialAt(evaluations.at(note));
        return evaluator.adjustedToHeirs(trial, evaluator.raw(trial));
    }

    private List<Held> trialAt(PipelineHeld p) {
        var trial = new ArrayList<>(best);
        trial.set(index, best.get(index).toBuilder().pipeline(p).build());
        return trial;
    }

    private Money searchNonDistributed(Money noteLimit) {
        Money pucStart = basis.hardCost()
                .minus(pipeline.getPaidUpCapital())
                .atLeastZero()
                .min(noteLimit);
        var atZero = evaluations.at(Money.ZERO);
        var atLimit = evaluations.at(noteLimit);
        Money atZeroFunds = atZero.purchaserWhole().fundsDistributed();
        Money zeroCap = atZero.opCoWhole(holding.getCorporationId())
                .fundsDistributed()
                .minus(atLimit.purchaserTax().netTax())
                .atLeastZero();
        if (atZeroFunds.isZero() && zeroCap.isZero()) {
            return largestNoteTying(Money.ZERO, noteLimit, evalHeirs(Money.ZERO));
        }
        Money cap = atZeroFunds.max(zeroCap).plus(Money.DOLLAR).min(noteLimit);
        Money tailLeft = pucStart.min(cap);
        Money tailRight = zeroCap.min(cap);
        Money invariantTail = findInvariantTail(tailLeft, tailRight);
        if (invariantTail != null) {
            var chosen = BestNote.builder()
                    .note(invariantTail)
                    .heirs(evalHeirs(invariantTail))
                    .build();
            if (tailLeft.isPositive()) {
                Money leftNote = searchNonDistributedLeft(Money.ZERO, tailLeft);
                chosen = chosen.betterOf(leftNote, evalHeirs(leftNote));
            }
            if (invariantTail.isLessThan(cap)) {
                Money tailEndNote = searchNoteRange(invariantTail, cap);
                chosen = chosen.betterOf(tailEndNote, evalHeirs(tailEndNote));
            }
            return searchPastCap(chosen, cap, noteLimit);
        }
        Money found = searchNonDistributedLeft(Money.ZERO, cap);
        if (cap.isLessThan(noteLimit)) {
            return searchPastCap(
                    BestNote.builder().note(found).heirs(evalHeirs(found)).build(), cap, noteLimit);
        }
        return found;
    }

    private @Nullable Money findInvariantTail(Money tailLeft, Money tailRight) {
        if (!tailLeft.isLessThan(tailRight)) {
            return null;
        }
        var aTail = evaluations.at(tailLeft);
        var bTail = evaluations.at(tailRight);
        if (evaluations.isInvariantNonDistributedTail(tailLeft, aTail, tailRight, bTail)) {
            return tailRight;
        }
        if (tailLeft.plus(Money.CENT).isLessThan(tailRight)) {
            var aPlus = evaluations.at(tailLeft.plus(Money.CENT));
            if (evaluations.isInvariantNonDistributedTail(tailLeft, aTail, tailLeft.plus(Money.CENT), aPlus)) {
                return Threshold.greatest(
                                tailLeft.plus(Money.CENT),
                                tailRight.minus(Money.CENT),
                                note -> evaluations.isInvariantNonDistributedTail(
                                        tailLeft, aTail, note, evaluations.at(note)),
                                Threshold.EVERY_HALVING)
                        .value();
            }
        }
        return null;
    }

    private Money searchPastCap(BestNote chosen, Money cap, Money noteLimit) {
        if (!cap.isLessThan(noteLimit)) {
            return chosen.note();
        }
        if (monotoneFinal) {
            Money hCap = evalHeirs(cap);
            if (!hCap.isLessThan(chosen.heirs())) {
                return largestNoteTying(cap, noteLimit, hCap);
            }
            return chosen.note();
        }
        Money pastCapNote = searchNoteRange(cap, noteLimit);
        return chosen.betterOf(pastCapNote, evalHeirs(pastCapNote)).note();
    }

    private Money searchNonDistributedLeft(Money low, Money high) {
        if (!low.isLessThan(high)) {
            return low;
        }
        Money reqPuc = pipeline.getPaidUpCapital();
        var atHigh = evaluations.at(high);
        Money zHigh = high.min(atHigh.payout());
        Money pucOnlyMatch = searchPurePucInterval(low, high, zHigh, atHigh, reqPuc);
        if (pucOnlyMatch != null) {
            return pucOnlyMatch;
        }
        Money flatZeroTaxableMatch = searchZeroTaxableDividendInterval(low, high, reqPuc);
        if (flatZeroTaxableMatch != null) {
            return flatZeroTaxableMatch;
        }
        return searchNoteRange(low, high);
    }

    private @Nullable Money searchPurePucInterval(
            Money low, Money high, Money zHigh, PipelineHeld atHigh, Money reqPuc) {
        if (!low.isLessThan(zHigh)) {
            return null;
        }
        var atZHigh = zHigh.equals(high) ? atHigh : evaluations.at(zHigh);
        var atZHighW = atZHigh.purchaserWhole();
        if (!atZHigh.noteRepaid().equals(zHigh)
                || !atZHighW.capitalDividend().isZero()
                || !atZHighW.eligibleDividend().isZero()
                || !atZHighW.nonEligibleDividend().isZero()
                || !atZHighW.paidUpCapitalReturned().equals(atZHighW.fundsDistributed())) {
            return null;
        }
        Money buffer = evaluations.otherCorpsIndependentOfNote(atZHigh) ? Money.ZERO : Money.of(10);
        Money zLow = low.max(atZHigh.payout().minus(reqPuc).plus(buffer));
        if (!zLow.isLessThan(zHigh)) {
            return null;
        }
        var atZLow = evaluations.at(zLow);
        var atZLowW = atZLow.purchaserWhole();
        Money zLowPuc = reqPuc.min(basis.hardCost().minus(zLow).atLeastZero());
        if (!atZLow.noteRepaid().equals(zLow)
                || !atZLowW.capitalDividend().isZero()
                || !atZLowW.eligibleDividend().isZero()
                || !atZLowW.nonEligibleDividend().isZero()
                || !atZLowW.paidUpCapitalReturned().equals(atZLowW.fundsDistributed())
                || !atZLow.payout().equals(atZHigh.payout())
                || !atZLow.purchaserTax().netTax().equals(atZHigh.purchaserTax().netTax())
                || !PipelineNoteEvaluations.sameNonPurchaserGroup(atZLow, atZHigh)
                || zLowPuc.minus(atZLowW.fundsDistributed()).isLessThan(buffer)) {
            return null;
        }
        var chosen = BestNote.builder().note(zHigh).heirs(evalHeirs(zHigh)).build();
        if (low.isLessThan(zLow)) {
            Money leftNote = searchNonDistributedLeft(low, zLow);
            chosen = chosen.betterOf(leftNote, evalHeirs(leftNote));
        }
        if (zHigh.isLessThan(high)) {
            Money rightNote = searchNoteRange(zHigh, high);
            chosen = chosen.betterOf(rightNote, evalHeirs(rightNote));
        }
        return chosen.note();
    }

    private @Nullable Money searchZeroTaxableDividendInterval(Money low, Money high, Money reqPuc) {
        Money pucStart = basis.hardCost().minus(reqPuc).atLeastZero();
        Money safeHigh =
                high.min(pucStart).min(basis.valueAtDeath().minus(reqPuc).atLeastZero());
        if (!low.isLessThan(safeHigh)) {
            return null;
        }
        var initialSafe = evaluations.at(safeHigh);
        var initialSafeW = initialSafe.purchaserWhole();
        if (!initialSafe.noteRepaid().equals(safeHigh)
                || initialSafeW.fundsDistributed().isLessThan(reqPuc)) {
            Money target = initialSafe
                    .noteRepaid()
                    .plus(initialSafeW.fundsDistributed())
                    .minus(reqPuc);
            if (target.isGreaterThan(low) && target.isLessThan(safeHigh)) {
                safeHigh = target;
                initialSafe = evaluations.at(safeHigh);
            }
        }
        var atSafe = initialSafe;
        var atSafeW = atSafe.purchaserWhole();
        if (!atSafe.noteRepaid().equals(safeHigh)
                || !atSafeW.nonEligibleDividend().isZero()
                || !atSafeW.eligibleDividend().isZero()
                || atSafeW.fundsDistributed().isLessThan(reqPuc)
                || !PipelineNoteEvaluations.nonEligMatches(atSafeW)) {
            return null;
        }
        var atLow = evaluations.at(low);
        Money flatStart;
        if (atLow.noteRepaid().equals(low)
                && atLow.purchaserWhole().nonEligibleDividend().isZero()
                && atLow.purchaserWhole().eligibleDividend().isZero()
                && atLow.purchaserTax().netTax().equals(atSafe.purchaserTax().netTax())
                && PipelineNoteEvaluations.sameNonPurchaserGroup(atLow, atSafe)) {
            flatStart = low;
        } else {
            flatStart = Threshold.leastGivenHigh(
                            low.plus(Money.CENT),
                            safeHigh,
                            note -> {
                                var atMid = evaluations.at(note);
                                var atMidW = atMid.purchaserWhole();
                                return atMid.noteRepaid().equals(note)
                                        && atMidW.nonEligibleDividend().isZero()
                                        && atMidW.eligibleDividend().isZero()
                                        && !atMidW.fundsDistributed().isLessThan(reqPuc)
                                        && atMid.purchaserTax()
                                                .netTax()
                                                .equals(atSafe.purchaserTax().netTax())
                                        && PipelineNoteEvaluations.sameNonPurchaserGroup(atMid, atSafe);
                            },
                            Threshold.EVERY_HALVING)
                    .value();
        }
        if (!evaluations.otherCorpsIndependentOfNote(atSafe) && flatStart.isGreaterThan(low)) {
            flatStart = flatStart.plus(Money.of(10)).min(safeHigh);
        }
        if (flatStart.isGreaterThan(safeHigh)) {
            return null;
        }
        var chosen =
                BestNote.builder().note(safeHigh).heirs(evalHeirs(safeHigh)).build();
        if (low.isLessThan(flatStart)) {
            Money leftNote = searchNoteRange(low, flatStart);
            chosen = chosen.betterOf(leftNote, evalHeirs(leftNote));
        }
        if (safeHigh.isLessThan(high)) {
            Money rightNote = searchNoteRange(safeHigh, high);
            chosen = chosen.betterOf(rightNote, evalHeirs(rightNote));
        }
        return chosen.note();
    }

    private Money searchDistributedMonotone(Money noteLimit) {
        Money pucStart = basis.hardCost()
                .minus(pipeline.getPaidUpCapital())
                .atLeastZero()
                .min(noteLimit);
        var atZero = evaluations.at(Money.ZERO);
        var atLimit = evaluations.at(noteLimit);
        Money minPuc = pipeline.getPaidUpCapital()
                .min(basis.hardCost().minus(noteLimit).atLeastZero());
        if (atZero.purchaserWhole().fundsDistributed().isZero()
                || !atLimit.purchaserWhole().fundsDistributed().isGreaterThan(minPuc)) {
            return largestNoteTying(Money.ZERO, noteLimit, evalHeirs(Money.ZERO));
        }
        if (pucStart.equals(noteLimit)
                || (!anyGiven
                        && atLimit.purchaserWhole().eligibleDividend().isZero()
                        && atLimit.purchaserWhole().nonEligibleDividend().isZero())) {
            return largestNoteTying(Money.ZERO, noteLimit, evalHeirs(Money.ZERO));
        }
        Money searchStart = pucStart;
        if (!anyGiven
                && atZero.purchaserWhole().capitalDividend().isZero()
                && atZero.purchaserWhole().eligibleDividend().isZero()
                && atZero.purchaserWhole().nonEligibleDividend().isZero()) {
            Money noDivEnd = basis.hardCost()
                    .minus(atZero.purchaserWhole().fundsDistributed())
                    .atLeastZero()
                    .min(noteLimit);
            if (noDivEnd.isGreaterThan(searchStart)) {
                var atNoDiv = evaluations.at(noDivEnd);
                if (atNoDiv.purchaserWhole().capitalDividend().isZero()
                        && atNoDiv.purchaserWhole().eligibleDividend().isZero()
                        && atNoDiv.purchaserWhole().nonEligibleDividend().isZero()
                        && atNoDiv.purchaserWhole()
                                .fundsDistributed()
                                .equals(atZero.purchaserWhole().fundsDistributed())
                        && PipelineNoteEvaluations.sameNonPurchaserGroup(atZero, atNoDiv)) {
                    searchStart = noDivEnd;
                }
            }
        }
        if (searchStart.equals(noteLimit)) {
            return largestNoteTying(Money.ZERO, noteLimit, evalHeirs(Money.ZERO));
        }
        if (searchStart.isPositive()) {
            Money h0 = evalHeirs(Money.ZERO);
            Money hStart = evalHeirs(searchStart);
            if (h0.equals(hStart)) {
                return searchNoteRange(searchStart, noteLimit);
            }
            Money bestLeft = largestNoteTying(Money.ZERO, searchStart, h0);
            Money right = searchNoteRange(searchStart, noteLimit);
            return !evalHeirs(right).isLessThan(h0) ? right : bestLeft;
        }
        return searchNoteRange(Money.ZERO, noteLimit);
    }

    private Money searchNoteRange(Money low, Money high) {
        var atLow = evaluations.at(low);
        var atHigh = evaluations.at(high);
        boolean levelled = !anyGiven
                && evaluations.otherCorpsIndependentOfNote(atLow)
                && evaluations.otherCorpsIndependentOfNote(atHigh)
                && PipelineNoteEvaluations.sameNonPurchaserGroup(atLow, atHigh);
        Money otherPayout = Money.ZERO;
        Money otherTransferable = pipeline.getOutlaysAndExpenses();
        for (int j = 0; j < best.size(); j++) {
            if (j != index) {
                var op = Objects.requireNonNull(best.get(j).pipeline());
                otherPayout = otherPayout.plus(op.payout());
                otherTransferable = otherTransferable
                        .plus(op.costs())
                        .plus(rules.pipelineDisposition(best.get(j).value(), op.note(), op.purchaserPaid())
                                .carriedBack());
            }
        }
        Money rdtohPad = levelled
                ? Money.ZERO
                : Money.of(10).times(Math.max(1, atLow.group().size() - 1));
        Money ceiling = !anyGiven
                ? otherPayout
                        .plus(distributed ? atHigh.payout() : atLow.payout())
                        .plus(rdtohPad)
                        .plus(withoutTax)
                        .plus(maxPrecedingRefund)
                : null;
        Money fixedOtherPayout = otherPayout;
        var evaluated = new HashMap<Money, NoteEvaluated>();
        Function<Money, NoteEvaluated> evalOnce = note -> evaluated.computeIfAbsent(note, x -> {
            var p = evaluations.at(x);
            var trial = trialAt(p);
            var raw = evaluator.raw(trial);
            Money heirs = evaluator.adjustedToHeirs(trial, raw);
            var w = p.purchaserWhole();
            List<Money> level = levelled ? pipelineLevel(x, p) : List.of(x);
            WorkingMoney ceilingOnward = !anyGiven && !distributed
                    ? fixedOtherPayout
                            .plus(p.payout())
                            .plus(rdtohPad)
                            .plus(withoutTax)
                            .plus(maxPrecedingRefund)
                            .toWorking()
                    : null;
            return NoteEvaluated.builder()
                    .outcome(LevelledOutcome.builder()
                            .value(heirs.toWorking())
                            .level(level)
                            .tooth(w.dividendRefund())
                            .ceilingOnward(ceilingOnward)
                            .build())
                    .held(p)
                    .taxOnShares(raw.taxOnShares())
                    .build();
        });
        WorkingMoney returnNoise = baseReturnNoise.plus(filingNoise);
        var baseScope = PipelineNoteSearchScope.builder()
                .holding(holding)
                .filingNoise(returnNoise)
                .low(low)
                .high(high)
                .limit(capitalDividendLimit)
                .build();
        if (anyGiven) {
            return searcher.search(
                            baseScope.toBuilder().levelled(false).build(),
                            x -> evalOnce.apply(x).outcome())
                    .value();
        }
        var endLow = evalOnce.apply(low);
        var endHigh = evalOnce.apply(high);
        Money most = otherTransferable.plus(value.minus(low).atLeastZero());
        Money totalGain = best.stream().map(Held::gain).collect(Money.summing());
        boolean cheapLeastTax = noPreceding
                && ceiling != null
                && lossCarriedBack.isMonotone(Way.PIPELINE, person, totalGain, most, withoutShares);
        boolean atTheBestUnreachable = noPreceding
                && ceiling != null
                && (cheapLeastTax
                        || (!endLow.taxOnShares().isPositive()
                                && ceiling.toWorking()
                                        .isGreaterThan(endLow.outcome().value()))
                        || (!endHigh.taxOnShares().isPositive()
                                && ceiling.toWorking()
                                        .isGreaterThan(endHigh.outcome().value())));
        @Nullable CapitalDividendFound found = null;
        if (!atTheBestUnreachable) {
            int firstLimit = noPreceding && ceiling != null && withoutTax.isPositive()
                    ? Math.min(capitalDividendLimit, LOOSE_CEILING_PROBE)
                    : capitalDividendLimit;
            found = searcher.search(
                    baseScope.toBuilder()
                            .ceiling(ceiling)
                            .levelled(true)
                            .limit(firstLimit)
                            .build(),
                    x -> evalOnce.apply(x).outcome());
        }
        if (noPreceding && (found == null || found.convergence().missed().isPositive()) && ceiling != null) {
            var least = lossCarriedBack.leastTax(Way.PIPELINE, person, most, totalGain, filingNoise);
            Money tighter = ceiling.toWorking().minus(least.least()).toMoney(Precision.CENTS, RoundingMode.CEILING);
            if (found == null
                    || tighter.isLessThan(ceiling)
                    || found.convergence().steps() < capitalDividendLimit) {
                Money fixedOtherTransferable = otherTransferable;
                Money highPayout = atHigh.payout();
                found = searcher.search(
                        baseScope.toBuilder()
                                .ceiling(tighter.min(ceiling))
                                .levelled(true)
                                .build(),
                        x -> {
                            var ev = evalOnce.apply(x);
                            Money boundPayout = fixedOtherPayout
                                    .plus(distributed ? highPayout : ev.held().payout())
                                    .plus(rdtohPad);
                            Money upTo = fixedOtherTransferable
                                    .plus(value.minus(x).atLeastZero())
                                    .min(most);
                            return ev.outcome().toBuilder()
                                    .ceilingOnward(boundPayout
                                            .plus(withoutTax)
                                            .toWorking()
                                            .minus(least.upTo(upTo)))
                                    .build();
                        });
            }
        }
        return Objects.requireNonNull(found).value();
    }

    /**
     * Figures through which the pipeline's outcome reads {@code note} when no other corporation has a refund and no
     * distributions are given: payout, non-eligible dividend, eligible dividend, and the shares' net capital gain/loss
     * after s. 112(3.2) (negated when repaid outside winding up so all four move monotonically down; unnegated when
     * distributed on winding up so all four move monotonically up).
     */
    private List<Money> pipelineLevel(Money note, PipelineHeld p) {
        var w = p.purchaserWhole();
        Money capitalGain = rules.pipelineDisposition(value, note, w).capitalGain();
        return List.of(
                p.payout(),
                w.nonEligibleDividend(),
                w.eligibleDividend(),
                distributed ? capitalGain : capitalGain.negate());
    }

    private Money largestNoteTying(Money left, Money right, Money targetHeirs) {
        return Threshold.greatest(
                        left,
                        right.max(left),
                        note -> !evalHeirs(note).isLessThan(targetHeirs),
                        Threshold.EVERY_HALVING)
                .value();
    }
}
