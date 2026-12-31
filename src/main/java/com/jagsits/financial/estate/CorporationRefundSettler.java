package com.jagsits.financial.estate;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.Convergence.Measure;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.DividendRefundLines;
import com.jagsits.financial.estate.RefundKept.DividendPools;
import com.jagsits.financial.estate.RefundKept.Payee;
import com.jagsits.financial.estate.RefundKept.Pools;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Distribution;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Settles one corporation's wind-up refund kept, Part III.1 tax, and payout-past-means across its payees: prepares the
 * corporation's pools and rounding tolerance, runs the fixed-point rounds (with the 2-cycle payable-side rule), and
 * allocates the resulting cuts back to each payee.
 */
final class CorporationRefundSettler {

    /**
     * The kinds a holder's part of a wind-up is paid in, each at the cent (the paid-up capital returned and the
     * capital, eligible and non-eligible dividends): each part can be half a cent past or short of its share by each.
     */
    private static final int KINDS = 4;

    @Builder(toBuilder = true)
    record Target(
            Year year,
            int rounds,
            CorporationId corporation,
            CorporateTax tax,
            CorporateTaxYear corporationYear,
            Distribution ownDistribution,
            boolean limited) {

        Target {
            requireNonNull(year);
            requireNonNull(corporation);
            requireNonNull(tax);
            requireNonNull(corporationYear);
            requireNonNull(ownDistribution);
        }

        static TargetBuilder builder() {
            return new TargetBuilder().rounds(RefundKept.ROUNDS);
        }
    }

    @Builder(toBuilder = true)
    record Changes(Money passed, Pools partIV, Money grip, Money capital) {

        static final Changes NONE = Changes.builder().build();

        Changes {
            requireNonNull(passed);
            requireNonNull(partIV);
            requireNonNull(grip);
            requireNonNull(capital);
        }

        static ChangesBuilder builder() {
            return new ChangesBuilder()
                    .passed(Money.ZERO)
                    .partIV(Pools.NONE)
                    .grip(Money.ZERO)
                    .capital(Money.ZERO);
        }
    }

    @Builder
    record Settled(
            List<Money> off,
            List<Distribution> paidNow,
            List<Money> partIII1,
            List<Money> pastMeans,
            DividendRefundLines refund,
            Money taxable,
            Money eligiblePaid,
            @Nullable Warning warning) {

        Settled {
            off = List.copyOf(off);
            paidNow = List.copyOf(paidNow);
            partIII1 = List.copyOf(partIII1);
            pastMeans = List.copyOf(pastMeans);
        }
    }

    @Builder
    private record Step(Money kept, List<Money> next) {
        private Step {
            next = List.copyOf(next);
        }
    }

    private final Year year;
    private final int rounds;
    private final CorporationId corporation;
    private final CorporateTax tax;
    private final DividendPools pools;
    private final Dividends taxableBefore;
    private final Dividends ownBefore;
    private final Distribution ownDistribution;
    private final Money refund;
    private final Money withoutTheWindUp;
    private final Money pastWhatItPays;
    private final Money passed;
    private final Pools partIVChange;
    private final Money gripChange;
    private final Money capitalChange;
    private final List<Distribution> dividends;
    private final List<Money> residuals;
    private final List<Money> claims;
    private final List<Ratio> residualShares;
    private final List<Boolean> given;
    private final Money payout;
    private final boolean anyGiven;

    private CorporationRefundSettler(Target target, Changes changes, List<Integer> indices, List<Payee> payees) {
        this.year = target.year();
        this.rounds = target.rounds();
        this.corporation = target.corporation();
        this.tax = target.tax();
        this.ownDistribution = target.ownDistribution();
        this.passed = changes.passed();
        this.partIVChange = changes.partIV();
        this.gripChange = changes.grip();
        this.capitalChange = changes.capital();
        var corporationYear = target.corporationYear();
        boolean limited = target.limited();
        this.dividends = new ArrayList<>(indices.size());
        this.residuals = new ArrayList<>(indices.size());
        this.claims = new ArrayList<>(indices.size());
        this.residualShares = new ArrayList<>(indices.size());
        this.given = new ArrayList<>(indices.size());
        Ratio shares = Ratio.ZERO;
        long worked = 0;
        boolean anyPaidAsGiven = false;
        for (int i : indices) {
            var payee = payees.get(i);
            dividends.add(payee.paid());
            residuals.add(payee.residual());
            claims.add(payee.paid().paidOut().minus(payee.residual()).atLeastZero());
            residualShares.add(payee.residualShare());
            given.add(payee.given());
            shares = shares.plus(payee.residualShare());
            if (payee.given()) {
                anyPaidAsGiven = true;
            } else {
                worked++;
            }
        }
        var before = corporationYear.getDividendsPaid();
        this.pools = DividendPools.builder()
                .capital(
                        limited
                                ? Money.ZERO
                                : RefundKept.capitalDividendAccount(tax, before)
                                        .plus(capitalChange)
                                        .atLeastZero())
                .grip(tax.grip().closing().minus(before.eligible()).plus(gripChange))
                .elected(corporationYear.getExcessiveDesignationElected())
                .earlierEligible(before.eligible())
                .earlierElected(tax.separateDividend())
                .earlierPartIII1Tax(tax.schedule55().partIII1Tax())
                .artificial(tax.artificialEligibleDesignation())
                .build();
        // As its refund takes them: what it elected separate of its eligible and capital dividends among the others.
        this.taxableBefore = tax.asTaxable(before);
        this.ownBefore = pools.designated(List.of(ownDistribution), List.of(true), List.of(Money.ZERO))
                .before(taxableBefore);
        // s. 129(1)(a): one refund for the year on all its taxable dividends, so what the wind-up the way taken
        // would bring is the year's on it, the dividends earlier in the year with it (whatever the year's refund
        // without the wind-up, it's the same either way).
        this.refund = RefundKept.yearRefund(tax, ownBefore, List.of(ownDistribution), Pools.NONE)
                .total();
        this.withoutTheWindUp =
                RefundKept.yearRefund(tax, taxableBefore, List.of(), Pools.NONE).total();
        // What the shares are paid past what the wind-up the way taken pays (negative: less): it has only its
        // assets and the refund on the taxable dividends it does pay (s. 129(1)(a)), so that comes off too; what
        // it pays less in cash is there for the refund it doesn't get.
        this.payout = dividends.stream().map(Distribution::paidOut).collect(Money.summing());
        Money ownPayout = ownDistribution.paidOut();
        Money rawPast = payout.minus(ownPayout);
        // Within what the holders' shares take past all of it (written to the millionth, KnownOtherHoldings),
        // nothing is past it, and where every part is worked, within their rounding too (each kind of each part at
        // the cent, as its slip has it: WindUpPaidOut.parts). Where a part is given, the worked parts are the rest of
        // the one split the given holder's own part is of, so what's past is the given parts past their own, to the
        // cent: given distributions are written as given, so a cent past the means is past it (its corporations
        // statute's solvency rule). Allowing the worked parts' rounding there paid a given part up to two cents past
        // the means out of nothing.
        Ratio overShares = shares.minus(Ratio.ONE);
        WorkingMoney rounding = (overShares.isPositive() ? ownPayout.toWorking().times(overShares) : WorkingMoney.ZERO)
                .plus(
                        anyPaidAsGiven
                                ? WorkingMoney.ZERO
                                : Money.CENT.times(KINDS * worked).dividedBy(2));
        this.pastWhatItPays = rawPast.abs().toWorking().isGreaterThan(rounding) ? rawPast : Money.ZERO;
        this.anyGiven = anyPaidAsGiven;
    }

    static CorporationRefundSettler prepare(Target target, Changes changes, List<Integer> indices, List<Payee> payees) {
        return new CorporationRefundSettler(target, changes, indices, payees);
    }

    /**
     * Nothing to settle where neither the wind-up the way taken nor the dividends as paid bring any refund (so no
     * holder's Part IV moves either) and nothing else changes.
     */
    boolean isNoOp() {
        return passed.equals(Money.ZERO)
                && pastWhatItPays.equals(Money.ZERO)
                && partIVChange.equals(Pools.NONE)
                && gripChange.equals(Money.ZERO)
                && capitalChange.equals(Money.ZERO)
                && !pools.givenPast(dividends, given, ownDistribution)
                && refund.equals(withoutTheWindUp)
                && refund.equals(RefundKept.yearRefund(tax, ownBefore, dividends, Pools.NONE)
                        .total());
    }

    Settled settle() {
        // What comes off the shares comes off the taxable dividends they're paid, which bring less of the refund;
        // what's more is more of them, which bring more: worked out until it settles.
        // The most it can keep: what it pays the shares (s. 129(1)(a) refunds only on the dividends it does pay,
        // so it can't take back more than it pays).
        List<Money> off = new ArrayList<>(Collections.nCopies(dividends.size(), Money.ZERO));
        boolean settled = false;
        Money moved = Money.ZERO;
        for (int round = 0; round < rounds && !settled; round++) {
            var next = step(off);
            moved = Money.ZERO;
            for (int i = 0; i < dividends.size(); i++) {
                moved = moved.max(next.next().get(i).minus(off.get(i)).abs());
                off.set(i, next.next().get(i));
            }
            settled = Measure.NO_CHANGE.settles(moved);
        }
        if (!settled) {
            var twoCycle = settleTwoCycle(off);
            if (twoCycle != null) {
                off = twoCycle;
                settled = true;
            }
        }
        Warning warning = settled
                ? null
                : Solver.REFUND_KEPT.notSettled(
                        year,
                        List.of(corporation),
                        Convergence.builder()
                                .measure(Measure.NO_CHANGE)
                                .steps(rounds)
                                .limit(rounds)
                                .missed(moved)
                                .build());
        return allocate(off, warning);
    }

    /**
     * T2 lines in whole dollars (Schedule 55 line 190's Part III.1 tax, or the refund) can turn a dollar between two
     * amounts a dollar apart so neither is its own fixed point: at the smaller off the corporation would pay past what
     * its means cover (CorporationsStatute, ITA s. 129(1)(a)), while at the larger off its means cover both the payout
     * and the tax (as WindingUp.payableOfTwo settles a wind-up).
     */
    private @Nullable List<Money> settleTwoCycle(List<Money> off) {
        var first = step(off);
        var second = step(first.next());
        if (!second.next().equals(off)) {
            return null;
        }
        if (!first.kept().isGreaterThan(Money.sum(off))) {
            return off;
        }
        if (!second.kept().isGreaterThan(Money.sum(first.next()))) {
            return first.next();
        }
        return null;
    }

    private Step step(List<Money> off) {
        var designated = pools.designated(dividends, given, off);
        var refunded = RefundKept.yearRefund(tax, designated.before(taxableBefore), designated.paid(), partIVChange);
        Money kept = refund.minus(refunded.total())
                .plus(pastWhatItPays)
                .plus(passed)
                .plus(partIVChange.total())
                .plus(pools.partIII1Tax(
                        designated, ownDistribution, tax.partIII1TaxRate(), tax.artificialDesignationTaxRate()));
        if (anyGiven) {
            kept = kept.atLeastZero();
        }
        var next = RefundKept.next(kept.min(payout), residuals, claims, residualShares);
        return Step.builder().kept(kept.min(payout)).next(next).build();
    }

    private Settled allocate(List<Money> off, @Nullable Warning warning) {
        var designated = pools.designated(dividends, given, off);
        var paidNow = designated.paid();
        Money allOff = Money.sum(off);
        // s. 185.1(1)(a): the Part III.1 tax is its own debt, in what's kept, so off the holders only as far as
        // anything is kept; where its means cover what's given and the tax, it's paid from them.
        Money partIII1Tax = pools.partIII1Tax(
                        designated, ownDistribution, tax.partIII1TaxRate(), tax.artificialDesignationTaxRate())
                .min(allOff.atLeastZero());
        var yearBefore = designated.before(taxableBefore);
        var yearRefund = RefundKept.yearRefund(tax, yearBefore, paidNow, partIVChange);
        // Of what's kept but the Part III.1 tax, the refund it doesn't get (and what its subsidiaries kept back and
        // the Part IV tax beyond the wind-up's) is that, within it and never less than nil: more refund only
        // offsets what the shares are paid past its payout. The rest is that payout, past its means (or the dollar
        // a whole-dollar T2 line leaves unspent on a 2-cycle), never refund forgone.
        Money ofIt = allOff.minus(partIII1Tax);
        Money notPast = refund.minus(yearRefund.total())
                .plus(passed)
                .plus(partIVChange.total())
                .min(ofIt)
                .atLeastZero();
        Money pastItsMeans = ofIt.minus(notPast).atLeastZero();
        Money taxable = yearBefore.taxable();
        Money eligiblePaid = yearBefore.eligible();
        for (var received : paidNow) {
            taxable = taxable.plus(received.eligible()).plus(received.nonEligible());
            eligiblePaid = eligiblePaid.plus(received.eligible());
        }
        var partIII1 = RefundKept.sharedByOff(partIII1Tax, allOff, off);
        var pastMeans = RefundKept.pastMeans(pastItsMeans, allOff, off, partIII1);
        return Settled.builder()
                .off(off)
                .paidNow(paidNow)
                .partIII1(partIII1)
                .pastMeans(pastMeans)
                .refund(yearRefund)
                .taxable(taxable)
                .eligiblePaid(eligiblePaid)
                .warning(warning)
                .build();
    }
}
