package com.jagsits.financial.estate;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.PipelineBasis;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.PipelineHeld;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Memoized pipeline filings and linear interpolation between adjacent filed notes for a single pipeline note search.
 * Between two filed notes where every non-purchaser corporation's filing is unchanged (and no other corporation's
 * refund can turn with the note), derives NewCo's wind-up directly instead of refiling corporate tax.
 */
@RequiredArgsConstructor
final class PipelineNoteEvaluations {

    private final CorporationId opCoId;
    private final PipelineBasis basis;
    private final Holding.Pipeline pipeline;
    private final boolean distributed;
    private final boolean derivedWindUpsChecked;
    private final Function<Money, PipelineHeld> filer;
    private final NavigableMap<Money, PipelineHeld> filedAt = new TreeMap<>();

    /** Returns NewCo's filed or linearly interpolated pipeline at {@code note}. */
    PipelineHeld at(Money note) {
        var known = filedAt.get(note);
        if (known != null) {
            return known;
        }
        var below = filedAt.lowerEntry(note);
        var above = filedAt.higherEntry(note);
        if (below != null && above != null) {
            var derived = deriveWithin(note, below, above);
            if (derived != null) {
                if (derivedWindUpsChecked) {
                    var filed = filer.apply(note);
                    if (!filed.purchaserWhole().equals(derived.purchaserWhole())
                            || !filed.noteRepaid().equals(derived.noteRepaid())) {
                        throw new IllegalStateException(
                                "pipeline note " + note + ": derived " + derived.purchaserWhole()
                                        + "/" + derived.noteRepaid() + ", filed " + filed.purchaserWhole()
                                        + "/" + filed.noteRepaid());
                    }
                }
                return derived;
            }
        }
        var filed = filer.apply(note);
        filedAt.put(note, filed);
        return filed;
    }

    /**
     * Whether {@code aNote} and {@code bNote} lie on an invariant non-distributed tail where every dollar of note
     * replaces a dollar of NewCo's paid-up capital returned (or total payout) with unchanged non-purchaser group and
     * purchaser net tax.
     */
    boolean isInvariantNonDistributedTail(Money aNote, PipelineHeld a, Money bNote, PipelineHeld b) {
        if (!a.noteRepaid().equals(aNote) || !b.noteRepaid().equals(bNote)) {
            return false;
        }
        if (!sameNonPurchaserGroup(a, b)
                || !a.purchaserTax().netTax().equals(b.purchaserTax().netTax())) {
            return false;
        }
        var aw = a.purchaserWhole();
        var bw = b.purchaserWhole();
        if (!fixedPipelineWindUp(aw).equals(fixedPipelineWindUp(bw))
                || !aw.fundsDistributed()
                        .plus(aNote)
                        .equals(bw.fundsDistributed().plus(bNote))
                || !aw.nonEligibleDividend().equals(bw.nonEligibleDividend())
                || !nonEligMatches(aw)
                || !nonEligMatches(bw)
                || !a.opCoWhole(opCoId)
                        .fundsDistributed()
                        .equals(b.opCoWhole(opCoId).fundsDistributed())) {
            return false;
        }
        Money aPuc = basis.hardCost().minus(aNote).atLeastZero();
        Money bPuc = basis.hardCost().minus(bNote).atLeastZero();
        boolean fullPuc = aw.paidUpCapitalReturned().equals(aPuc)
                && bw.paidUpCapitalReturned().equals(bPuc);
        boolean shortPuc = aw.paidUpCapitalReturned().equals(aw.fundsDistributed())
                && bw.paidUpCapitalReturned().equals(bw.fundsDistributed())
                && aw.capitalDividend().isZero()
                && bw.capitalDividend().isZero();
        return fullPuc || shortPuc;
    }

    boolean otherCorpsIndependentOfNote(PipelineHeld p) {
        return noPurchaserRdtoh(p.purchaserTax()) || noOtherCorpRefundTurns(p, opCoId);
    }

    static boolean sameNonPurchaserGroup(PipelineHeld a, PipelineHeld b) {
        if (a.group().size() != b.group().size()) {
            return false;
        }
        var purchaserId = a.purchaserCorporationId();
        for (var entry : a.group().entrySet()) {
            if (!entry.getKey().equals(purchaserId)
                    && !entry.getValue().equals(b.group().get(entry.getKey()))) {
                return false;
            }
        }
        return true;
    }

    static boolean nonEligMatches(WindUpPaidOut w) {
        return w.nonEligibleDividend()
                .equals(w.fundsDistributed()
                        .minus(w.paidUpCapitalReturned())
                        .minus(w.capitalDividend())
                        .minus(w.eligibleDividend()));
    }

    /**
     * The purchaser's wind-up at {@code note} drawn from the filings either side, where every other corporation's
     * filing is the same at both; none where one of them has a dividend refund that can turn with the note.
     */
    private @Nullable PipelineHeld deriveWithin(
            Money note, Map.Entry<Money, PipelineHeld> below, Map.Entry<Money, PipelineHeld> above) {
        var aKey = below.getKey();
        var bKey = above.getKey();
        var aVal = below.getValue();
        var bVal = above.getValue();
        if (aVal.given() || bVal.given()) {
            return null;
        }
        var purchaserId = aVal.purchaserCorporationId();
        if (aVal.group().size() != bVal.group().size()) {
            return null;
        }
        boolean purchaserCanRefund = !noPurchaserRdtoh(aVal.purchaserTax()) || !noPurchaserRdtoh(bVal.purchaserTax());
        for (var entry : aVal.group().entrySet()) {
            if (!entry.getKey().equals(purchaserId)
                    && (!entry.getValue().equals(bVal.group().get(entry.getKey()))
                            || (purchaserCanRefund
                                    && corpRefundCanTurnByNote(entry.getKey(), entry.getValue(), opCoId)))) {
                return null;
            }
        }
        var aTax = aVal.purchaserTax();
        var bTax = bVal.purchaserTax();
        var aw = aTax.getWindUp();
        var bw = bTax.getWindUp();
        if (!aw.shareholders().isEmpty()
                || !bw.shareholders().isEmpty()
                || aw.parentId() != null
                || bw.parentId() != null
                || aw.transferredToParent() != null
                || bw.transferredToParent() != null) {
            return null;
        }
        if (!aTax.netTax().equals(bTax.netTax()) || !fixedPipelineWindUpBase(aw).equals(fixedPipelineWindUpBase(bw))) {
            return null;
        }
        Money givenPuc = pipeline.getPaidUpCapital();
        Money pucThreshold = basis.hardCost().minus(givenPuc).atLeastZero();
        if (bKey.isGreaterThan(pucThreshold) && aKey.isLessThan(pucThreshold)) {
            return null;
        }
        Money newCoPuc = givenPuc.min(basis.hardCost().minus(note).atLeastZero());
        Money aNewCoPuc = givenPuc.min(basis.hardCost().minus(aKey).atLeastZero());
        Money bNewCoPuc = givenPuc.min(basis.hardCost().minus(bKey).atLeastZero());
        Money derivedFunds;
        Money derivedPucRet;
        Money derivedCap = Money.ZERO;
        Money derivedElig = Money.ZERO;
        Money derivedNonElig = Money.ZERO;
        Money derivedNoteRepaid;
        boolean shortPuc = !distributed
                && aw.fundsDistributed().isPositive()
                && bw.fundsDistributed().isPositive()
                && aw.paidUpCapitalReturned().equals(aw.fundsDistributed())
                && bw.paidUpCapitalReturned().equals(bw.fundsDistributed())
                && !aw.fundsDistributed().isGreaterThan(aNewCoPuc)
                && !bw.fundsDistributed().isGreaterThan(bNewCoPuc)
                && aw.capitalDividend().isZero()
                && bw.capitalDividend().isZero()
                && aw.eligibleDividend().isZero()
                && bw.eligibleDividend().isZero()
                && aw.nonEligibleDividend().isZero()
                && bw.nonEligibleDividend().isZero();
        if (distributed) {
            if (!aw.fundsDistributed().equals(bw.fundsDistributed()) || !nonEligMatches(aw) || !nonEligMatches(bw)) {
                return null;
            }
            derivedFunds = aw.fundsDistributed();
            derivedNoteRepaid = note.min(derivedFunds).atLeastZero();
            if (aw.paidUpCapitalReturned().equals(aw.fundsDistributed())
                    && bw.paidUpCapitalReturned().equals(bw.fundsDistributed())
                    && !aw.fundsDistributed().isGreaterThan(aNewCoPuc)
                    && !bw.fundsDistributed().isGreaterThan(bNewCoPuc)
                    && !derivedFunds.isGreaterThan(newCoPuc)
                    && aw.capitalDividend().isZero()
                    && bw.capitalDividend().isZero()
                    && aw.eligibleDividend().isZero()
                    && bw.eligibleDividend().isZero()
                    && aw.nonEligibleDividend().isZero()
                    && bw.nonEligibleDividend().isZero()) {
                derivedPucRet = derivedFunds;
            } else {
                if (!aw.paidUpCapitalReturned().equals(aNewCoPuc)
                        || !bw.paidUpCapitalReturned().equals(bNewCoPuc)) {
                    return null;
                }
                derivedPucRet = newCoPuc;
                if (derivedFunds.isLessThan(derivedPucRet)) {
                    return null;
                }
            }
        } else if (aw.fundsDistributed().isZero() && bw.fundsDistributed().isZero()) {
            if (!aVal.noteRepaid().equals(bVal.noteRepaid())) {
                return null;
            }
            derivedFunds = Money.ZERO;
            derivedPucRet = Money.ZERO;
            derivedNoteRepaid = aVal.noteRepaid();
        } else if (shortPuc) {
            if (!aw.fundsDistributed().plus(aKey).equals(bw.fundsDistributed().plus(bKey))) {
                return null;
            }
            derivedFunds = aw.fundsDistributed().plus(aKey).minus(note);
            if (!derivedFunds.isPositive() || derivedFunds.isGreaterThan(newCoPuc)) {
                return null;
            }
            derivedPucRet = derivedFunds;
            derivedNoteRepaid = note;
        } else {
            if (!aw.fundsDistributed().isPositive()
                    || !bw.fundsDistributed().isPositive()
                    || !aw.fundsDistributed()
                            .plus(aKey)
                            .equals(bw.fundsDistributed().plus(bKey))
                    || !aw.paidUpCapitalReturned().equals(aNewCoPuc)
                    || !bw.paidUpCapitalReturned().equals(bNewCoPuc)
                    || !nonEligMatches(aw)
                    || !nonEligMatches(bw)) {
                return null;
            }
            derivedFunds = aw.fundsDistributed().plus(aKey).minus(note);
            derivedPucRet = newCoPuc;
            if (derivedFunds.isNegative() || derivedFunds.isLessThan(derivedPucRet)) {
                return null;
            }
            derivedNoteRepaid = note;
        }
        if (!derivedFunds.isZero() && !derivedFunds.equals(derivedPucRet)) {
            Money deemed = derivedFunds.minus(derivedPucRet);
            Money aDeemed = aw.fundsDistributed().minus(aw.paidUpCapitalReturned());
            Money bDeemed = bw.fundsDistributed().minus(bw.paidUpCapitalReturned());
            if (aw.capitalDividend().equals(bw.capitalDividend())
                    && aw.eligibleDividend().equals(bw.eligibleDividend())) {
                derivedCap = aw.capitalDividend();
                derivedElig = aw.eligibleDividend();
                derivedNonElig = deemed.minus(derivedCap).minus(derivedElig);
            } else if (aw.eligibleDividend().isZero()
                    && bw.eligibleDividend().isZero()
                    && aw.nonEligibleDividend().isZero()
                    && bw.nonEligibleDividend().isZero()
                    && aw.capitalDividend().equals(aDeemed)
                    && bw.capitalDividend().equals(bDeemed)) {
                derivedCap = deemed;
            } else if (aw.capitalDividend().equals(bw.capitalDividend())
                    && aw.nonEligibleDividend().isZero()
                    && bw.nonEligibleDividend().isZero()
                    && aw.eligibleDividend().equals(aDeemed.minus(aw.capitalDividend()))
                    && bw.eligibleDividend().equals(bDeemed.minus(bw.capitalDividend()))) {
                derivedCap = aw.capitalDividend();
                derivedElig = deemed.minus(derivedCap);
            } else {
                return null;
            }
            if (derivedCap.isNegative() || derivedElig.isNegative() || derivedNonElig.isNegative()) {
                return null;
            }
        }
        var derivedWindUp = aw.toBuilder()
                .fundsDistributed(derivedFunds)
                .paidUpCapitalReturned(derivedPucRet)
                .capitalDividend(derivedCap)
                .eligibleDividend(derivedElig)
                .nonEligibleDividend(derivedNonElig)
                .build();
        var group = new LinkedHashMap<>(aVal.group());
        group.put(purchaserId, aTax.withWindUp(derivedWindUp));
        var purchaserYear = aVal.purchaserYear()
                .withWindUp(aVal.purchaserYear().getWindUp().toBuilder()
                        .cash(distributed ? Money.ZERO : note.negate())
                        .paidUpCapital(newCoPuc)
                        .build());
        return aVal.toBuilder()
                .note(note)
                .paidUpCapitalDeducted(givenPuc.minus(newCoPuc))
                .noteRepaid(derivedNoteRepaid)
                .group(group)
                .purchaserYear(purchaserYear)
                .purchaserPaid(derivedWindUp)
                .build();
    }

    static boolean noPurchaserRdtoh(CorporateTax purchaserTax) {
        return !purchaserTax.eligibleRdtohBeforeRefund().isPositive()
                && !purchaserTax.nonEligibleRdtohBeforeRefund().isPositive();
    }

    private static boolean noOtherCorpRefundTurns(PipelineHeld p, CorporationId opCoId) {
        var purchaserId = p.purchaserCorporationId();
        for (var entry : p.group().entrySet()) {
            if (!entry.getKey().equals(purchaserId)
                    && corpRefundCanTurnByNote(entry.getKey(), entry.getValue(), opCoId)) {
                return false;
            }
        }
        return true;
    }

    private static boolean corpRefundCanTurnByNote(CorporationId id, CorporateTax tax, CorporationId opCoId) {
        var windUp = tax.findWindUp().orElse(null);
        if (windUp == null || !windUp.dividendRefund().isPositive()) {
            return false;
        }
        boolean oneTypeMoves = windUp.eligibleDividend().isZero()
                || windUp.nonEligibleDividend().isZero()
                || windUp.nonEligibleDividend().isGreaterThan(Money.of(2));
        return !(id.equals(opCoId)
                && oneTypeMoves
                && tax.dividendRefund().total().equals(windUp.dividendRefund()));
    }

    private static WindUpPaidOut fixedPipelineWindUpBase(WindUpPaidOut windUp) {
        return windUp.toBuilder()
                .fundsDistributed(Money.ZERO)
                .paidUpCapitalReturned(Money.ZERO)
                .capitalDividend(Money.ZERO)
                .eligibleDividend(Money.ZERO)
                .nonEligibleDividend(Money.ZERO)
                .build();
    }

    private static WindUpPaidOut fixedPipelineWindUp(WindUpPaidOut windUp) {
        return windUp.toBuilder()
                .fundsDistributed(Money.ZERO)
                .paidUpCapitalReturned(Money.ZERO)
                .nonEligibleDividend(Money.ZERO)
                .build();
    }
}
