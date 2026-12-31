package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.Optimum;
import com.jagsits.financial.common.solver.Threshold;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.CapitalDividendFound;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.CapitalDividendScope;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.CapitalDividendSearcher;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Held;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.LevelledOutcome;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.PipelineHeld;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.personal.tax.*;
import java.math.RoundingMode;
import java.util.*;
import java.util.function.Function;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * One run's line 100 searches (s. 83(2), T2054 line 100): each deceased's holdings' 50% solution capital dividend
 * that leaves the heirs the most, given or searched once for the asking, the wind-ups derived inside a tooth where the
 * filings show them.
 */
@RequiredArgsConstructor
final class CapitalDividendsChosen {

    /** What the search asks of its run: a holding as given wind-ups pay it. */
    interface Work extends WayOutcomes {

        /** The holding at {@code value} on the wind-up {@code wholeTax} and the 50% solution's {@code limitedGroup}. */
        Held held(
                Holding holding,
                Money value,
                CorporateTax wholeTax,
                Map<CorporationId, CorporateTax> limitedGroup,
                @Nullable PipelineHeld pipeline);

        /**
         * The most the estate's net capital loss can be on the 50% solution of {@code held}, whatever line 100 is
         * for the holding {@code searched}.
         */
        Money mostCarriedBack(List<Held> held, int searched);

        /** {@code way}'s outcome of {@code held} with the whole of the estate's net capital loss carried back. */
        WholeCarriedBack wholeCarriedBack(
                Way way, PersonId person, List<Held> held, Province province, PersonalTaxResponse withoutShares);

        /** Each of {@code held}'s classes' s. 112(3.2) reduction on its 50% solution. */
        List<Money> stopLossReductions(Held held);
    }

    /**
     * The 50% solution's outcome with the whole excess carried back: the heirs' amount, the excess (s. 164(6)(a)),
     * the household's tax on the final returns (DefaultSharesAtDeathCalculator.householdTax), and what the wind-ups pay
     * the estate.
     */
    @Builder
    record WholeCarriedBack(
            Money toHeirs, Money excess, Money finalReturnsTax, Money payout, WorkingMoney raiseBound) {}

    /**
     * How far one class's s. 112(3.2) stop-loss can fall as line 100 rises, against its exact one-way move: its
     * capital and taxable dividends are its parts of the corporation's, each within a cent of its exact share by the
     * largest remainder (a cent each way), and the reduction is written at the cent (a cent).
     */
    private static final Money EXCESS_PART_ROUNDING = Money.of("0.03");

    /**
     * A line 100's outcome for the search, the estate's net capital loss it leaves (s. 164(6)(a)), and the tax on the
     * shares.
     */
    @Builder
    private record Evaluated(LevelledOutcome outcome, Money excess, Money taxOnShares) {}

    private final RunContext context;
    private final WindUpFiler windUps;
    private final EstateReturns estateReturns;
    private final LossCarriedBackChosen lossCarriedBack;
    private final @Nullable CapitalDividendSearcher searcher;

    /** Evaluations for one holding's search (the calculator's capitalDividendLimit). */
    private final int capitalDividendLimit;

    /** Whether each wind-up derived inside a tooth is also filed and checked (a test's check; the beans' never). */
    private final boolean derivedWindUpsChecked;

    private final Work work;

    /**
     * {@code person}'s holdings, each one's 50% solution on its corporation's wind-up with the capital dividend
     * that leaves the most to the heirs, from none to all the CDA allows (a planner's convention: the s. 83(2)
     * election's amount is the corporation's to choose, docs/model/shares-at-death.md), as the estate's own 50%
     * solution measures it, its other holdings as they are: one at a time, in order, the greatest of equal ones; on
     * the calculator's own wind-up, distributions given measured against it after (the refund kept). One whose
     * 50% solution's election the request gives (its fiftyPercentSolutionCapitalDividend, T2054 line 100) at it;
     * one whose wind-up pays no capital dividend, or whose corporation's election the request gives, as it is: no
     * search.
     */
    List<Held> withBestCapitalDividends(PersonId person, List<Held> held, PersonalTaxResponse withoutShares) {
        var holdings = getRequired(context.holdings(), person);
        var best = new ArrayList<>(held);
        var cached = context.asking().heldCache.get(person);
        if (cached != null) {
            return cached;
        }
        var searched = context.asking().capitalDividendLimits.get(person);
        if (searched != null) {
            for (int j = 0; j < best.size(); j++) {
                var at = best.get(j);
                Money limit = searched.get(j);
                if (limit != null) {
                    best.set(
                            j,
                            work.held(
                                    holdings.get(j),
                                    at.value(),
                                    at.wholeTax(),
                                    windUps.limitedTo(holdings.get(j), limit),
                                    at.pipeline()));
                }
            }
            context.asking().heldCache.put(person, best);
            return best;
        }
        var limits = new ArrayList<@Nullable Money>();
        var searches = new ArrayList<@Nullable Convergence>();
        var province = context.province(person);
        for (int j = 0; j < best.size(); j++) {
            var holding = holdings.get(j);
            var at = best.get(j);
            Money all = at.whole().capitalDividend();
            limits.add(null);
            searches.add(null);
            var elected = holding.findFiftyPercentSolutionCapitalDividend();
            if (elected.isPresent() && at.whole().fundsDistributed().isGreaterThan(Money.ZERO)) {
                // The request states the 50% solution's s. 83(2) election (T2054 line 100), past the CDA too.
                limits.set(j, elected.get());
                best.set(
                        j,
                        work.held(
                                holding,
                                at.value(),
                                at.wholeTax(),
                                windUps.limitedTo(holding, elected.get()),
                                at.pipeline()));
                continue;
            }
            if (!all.isGreaterThan(Money.ZERO) || !at.whole().fundsDistributed().isGreaterThan(Money.ZERO)) {
                continue;
            }
            if (windUps.electsCapitalDividend(holding.getCorporationId())) {
                // The request states the corporation's s. 83(2) election (T2054 line 100): its wind-up pays it.
                continue;
            }
            var given = holding.findDistributions()
                    .flatMap(SharesAtDeathCalculator.Distributions::findFiftyPercentSolution);
            if (given.isPresent()) {
                // The request states the s. 83(2) election's amount: the corporation's, the given capital dividend
                // this holding's part of it.
                Ratio share = holding.getPayoutRatio();
                Money limit = share.isPositive()
                        ? given.get()
                                .capital()
                                .times(Ratio.ONE.dividedBy(share))
                                .min(all)
                        : all;
                limits.set(j, limit);
                best.set(
                        j,
                        work.held(
                                holding, at.value(), at.wholeTax(), windUps.limitedTo(holding, limit), at.pipeline()));
                continue;
            }
            if (searcher == null) {
                throw new IllegalStateException("50% solution capital dividend not given on pure path");
            }
            var own = holding.withDistributions(null);
            int k = j;
            WorkingMoney noise = searchNoise(person, province, best);
            var filedAt = new TreeMap<Money, Map<CorporationId, CorporateTax>>();
            var atNil = getRequired(limitedToWithin(holding, Money.ZERO, filedAt), holding.getCorporationId())
                    .getWindUp();
            // Each line 100 evaluated once across the searches, with the estate's net capital loss it leaves (s.
            // 164(6)(a)): a second search with a tighter ceiling asks again what the first already worked out.
            Function<Money, List<Held>> trialAt = x -> {
                var trial = new ArrayList<>(best);
                trial.set(
                        k,
                        work.held(own, at.value(), at.wholeTax(), limitedToWithin(holding, x, filedAt), at.pipeline()));
                return trial;
            };
            var evaluated = new HashMap<Money, Evaluated>();
            Function<Money, Evaluated> evaluateOnce = limitOfWhole -> evaluated.computeIfAbsent(limitOfWhole, x -> {
                var trial = trialAt.apply(x);
                var outcome = work.trialOutcome(Way.FIFTY_PERCENT_SOLUTION, person, trial, province, withoutShares);
                var corporation = getRequired(limitedToWithin(holding, x, filedAt), holding.getCorporationId())
                        .getWindUp();
                return Evaluated.builder()
                        .outcome(LevelledOutcome.builder()
                                .value(outcome.toHeirs().toWorking())
                                .level(capitalDividendLevel(
                                        corporation, trial.get(k).limitedWindUp()))
                                .tooth(corporation.fundsDistributed())
                                .build())
                        .excess(outcome.estateDisposition().carriedBack())
                        .taxOnShares(outcome.taxOnShares())
                        .build();
            });
            var holdingSearch = new HoldingSearch(person, province, withoutShares, best, k, holding);
            Money ceiling = holdingSearch.toHeirsCeiling(
                    atNil, trialAt.apply(Money.ZERO).get(k).limitedWindUp());
            // The convention (docs/model/shares-at-death.md, Conventions): the best of the line 100s where the law of
            // the heirs' amount turns, unless a line 100 is proved to leave them more by more than the band, the
            // search's own and the loss carried back's margin; then the line 100 that leaves the most, to the cent.
            var anchors =
                    breakpoints(holding, all, filedAt, x -> trialAt.apply(x).get(k));
            Money anchor = anchors.getFirst();
            for (Money x : anchors) {
                if (!evaluateOnce
                        .apply(x)
                        .outcome()
                        .value()
                        .isLessThan(evaluateOnce.apply(anchor).outcome().value())) {
                    anchor = x;
                }
            }
            WorkingMoney lossCarriedBackMargin = lossCarriedBack.margin(person, province, work.filingNoise());
            WorkingMoney band = ElectingSharesAtDeathCalculator.capitalDividendBand(holding, noise)
                    .plus(lossCarriedBackMargin);
            @Nullable CapitalDividendFound found = null;
            if (lossCarriedBack.floorsApply(Way.FIFTY_PERCENT_SOLUTION, person, withoutShares)) {
                Function<Money, WholeCarriedBack> wholeAt = x -> work.wholeCarriedBack(
                        Way.FIFTY_PERCENT_SOLUTION, person, trialAt.apply(x), province, withoutShares);
                boolean raises = lossCarriedBack.raisesGifts(Way.FIFTY_PERCENT_SOLUTION, person);
                boolean useRaisedFloor =
                        raises && wholeAt.apply(anchor).raiseBound().isGreaterThan(lossCarriedBackMargin);
                var proofScope = LossCarriedBackChosen.ProofScope.builder()
                        .way(Way.FIFTY_PERCENT_SOLUTION)
                        .person(person)
                        .estateProvince(province)
                        .gainAtDeath(best.stream().map(Held::gain).collect(Money.summing()))
                        .filingNoise(work.filingNoise())
                        .build();
                var bounds = new HeirsBounds(
                        proofScope,
                        EXCESS_PART_ROUNDING.times(
                                best.get(k).classes(Way.FIFTY_PERCENT_SOLUTION).size()),
                        wholeAt,
                        x -> getRequired(limitedToWithin(holding, x, filedAt), holding.getCorporationId())
                                .getWindUp()
                                .fundsDistributed(),
                        DefaultSharesAtDeathCalculator.householdTax(withoutShares)
                                .plus(estateReturns.otherIncomeTax(person, province, withoutShares)),
                        raises,
                        useRaisedFloor);
                var bounded = ElectingSharesAtDeathCalculator.searchCapitalDividendBounded(
                        holding,
                        noise,
                        all,
                        ceiling,
                        capitalDividendLimit,
                        ElectingSharesAtDeathCalculator.BoundedCapitalDividend.builder()
                                .ceilings(bounds)
                                .toHeirs(x -> evaluateOnce.apply(x).outcome().value())
                                .anchoring(Optimum.Anchoring.builder()
                                        .anchors(anchors)
                                        .within(band)
                                        .build())
                                .lossCarriedBackMargin(lossCarriedBackMargin)
                                .build());
                if (!bounded.convergence().missed().isPositive()) {
                    found = bounded;
                }
            }
            if (found == null) {
                found = anchored(
                        holdingSearch.searched(noise, ceiling, anchors, band, evaluateOnce),
                        anchor,
                        band,
                        evaluateOnce);
            }
            Money limit = found.value();
            searches.set(j, found.convergence());
            limits.set(j, limit);
            best.set(
                    j, work.held(holding, at.value(), at.wholeTax(), windUps.limitedTo(holding, limit), at.pipeline()));
        }
        context.asking().capitalDividendLimits.put(person, limits);
        context.asking().capitalDividendSearches.put(person, searches);
        context.asking().heldCache.put(person, best);
        return best;
    }

    /** One holding's line 100 ceiling and levelled search context. */
    @RequiredArgsConstructor
    private final class HoldingSearch {

        private final PersonId person;
        private final Province province;
        private final PersonalTaxResponse withoutShares;
        private final List<Held> best;
        private final int k;
        private final Holding holding;

        /**
         * The line 100 that leaves the heirs the most to the cent ({@code searcher}'s levelled search), on the ceiling
         * {@code ceiling} at nil, then, where that doesn't settle, on the final returns' proved least.
         */
        private CapitalDividendFound searched(
                WorkingMoney noise,
                @Nullable Money ceiling,
                List<Money> anchors,
                WorkingMoney band,
                Function<Money, Evaluated> evaluateOnce) {
            var searcher = Objects.requireNonNull(CapitalDividendsChosen.this.searcher);
            Money all = best.get(k).whole().capitalDividend();
            // Where line 100 nil already leaves the heirs the payout or more (the shares taxed nil) and the ceiling
            // is above it, the ceiling that takes the final returns' tax at nil can close no range at the best: the
            // search on it walks to its limit, so the proved least is asked first. Else it's asked only where that
            // search doesn't settle. Either way the settled answer is the same; this decides only what it costs.
            var nil = evaluateOnce.apply(Money.ZERO);
            boolean cheapLeastTax = ceiling != null
                    && !DefaultSharesAtDeathCalculator.hasNonMonotoneFeature(
                            context.request().getFinalReturns());
            boolean atTheBestUnreachable = ceiling != null
                    && (cheapLeastTax
                            || (!nil.taxOnShares().isPositive()
                                    && ceiling.toWorking()
                                            .isGreaterThan(nil.outcome().value())));
            var anchoring =
                    Optimum.Anchoring.builder().anchors(anchors).within(band).build();
            @Nullable CapitalDividendFound found = null;
            if (!atTheBestUnreachable) {
                found = searcher.searchAnchored(
                        CapitalDividendScope.builder()
                                .holding(holding)
                                .filingNoise(noise)
                                .high(all)
                                .ceiling(ceiling)
                                .anchoring(anchoring)
                                .limit(capitalDividendLimit)
                                .build(),
                        x -> evaluateOnce.apply(x).outcome());
            }
            // Any cent still at stake is a search stopped short (Solver.CAPITAL_DIVIDEND warns on it), not the
            // measure's dollar of tolerance.
            if ((found == null || found.convergence().missed().isPositive()) && ceiling != null) {
                Money most = work.mostCarriedBack(best, k);
                var least = lossCarriedBack.leastTax(
                        Way.FIFTY_PERCENT_SOLUTION,
                        person,
                        most,
                        best.stream().map(Held::gain).collect(Money.summing()),
                        work.filingNoise());
                WorkingMoney base = ceiling.toWorking();
                Money margin = EXCESS_PART_ROUNDING.times(
                        best.get(k).classes(Way.FIFTY_PERCENT_SOLUTION).size());
                Money tighter = base.minus(least.least()).toMoney(Precision.CENTS, RoundingMode.CEILING);
                if (found == null || tighter.isLessThan(ceiling)) {
                    found = searcher.searchAnchored(
                            CapitalDividendScope.builder()
                                    .holding(holding)
                                    .filingNoise(noise)
                                    .high(all)
                                    .ceiling(tighter)
                                    .anchoring(anchoring)
                                    .limit(capitalDividendLimit)
                                    .build(),
                            x -> {
                                var at100 = evaluateOnce.apply(x);
                                Money upTo = at100.excess().plus(margin).min(most);
                                return at100.outcome().toBuilder()
                                        .ceilingOnward(base.minus(least.upTo(upTo)))
                                        .build();
                            });
                }
            }
            return Objects.requireNonNull(found);
        }

        /**
         * The most the heirs can be left by {@code person}'s 50% solution over the line 100 search's range; null where
         * the final returns reassess a preceding year. The heirs' amount is what the wind-ups pay the estate less the
         * tax on the shares ({@code outcome}): the final returns' tax with the gain at death less without the shares
         * ({@code withoutShares}), and the estate's T3 tax with the wind-ups' dividends and gains less with its other
         * income alone.
         *
         * <ul>
         *   <li>The payout is at most the other holdings' as they are ({@code best} but the searched one, at {@code
         *       k}) and all the searched holding's corporation pays out at line 100 nil ({@code atNil}): a
         *       holder's part of the funds distributed is never more than the whole (s. 84(2): each holder's part of
         *       the excess), and the funds can't rise with line 100: a dollar more of capital dividend is a dollar less
         *       of taxable dividend, so the refund in them (s. 129(1)(a)) can't rise (the search's tooth, {@link
         *       #limitedToWithin}'s derivation).
         *   <li>The final returns' tax with the shares is never below nil (T1 line 43500).
         *   <li>The estate's tax with the shares is never below nil: its T3's total payable (line 50), non-refundable
         *       credits only bringing it to nil (the dividend tax credit, s. 121; the gifts', s. 118.1). So its tax on
         *       the shares is never below minus its tax with its other income alone.
         *   <li>A preceding year reassessed (a loss of the final return carried back to it, s. 111(1), or its gifts, s.
         *       118.1(1) "total charitable gifts" (c)(i)(B)) is a change that can be below nil, so none is bounded.
         * </ul>
         *
         * <p>Where nothing is owed without the shares and the holding is paid the corporation's whole payout, the
         * ceiling is reached where the tax on the shares is nil (the gifts' credits taking it all). A range at the
         * ceiling whose level moves every cent closes by halving to its last cent (the search's floor, ties to the
         * largest), not at the grid. Where the search doesn't settle on it, the final returns' part is tightened by
         * their proved least ({@link #withBestCapitalDividends}).
         */
        private @Nullable Money toHeirsCeiling(WindUpPaidOut atNil, WindUpPaidOut atNilHolding) {
            if (!context.request().getFinalReturns().getPrecedingYears().isEmpty()
                    || !withoutShares.precedingYears().isEmpty()) {
                return null;
            }
            WindUpPaidOut atAll = best.get(k).whole();
            Money holdingCeiling;
            if (atNil.fundsDistributed().equals(atAll.fundsDistributed())) {
                holdingCeiling = atNilHolding.fundsDistributed();
            } else {
                int splitSteps = atNil.shareClasses().size() * 2
                        + holding.getFixedClaimShares().size()
                        + 2;
                holdingCeiling = atNil.fundsDistributed()
                        .min(atNilHolding.fundsDistributed().plus(Money.CENT.times(splitSteps)));
            }
            Money payout = holdingCeiling;
            for (int i = 0; i < best.size(); i++) {
                if (i != k) {
                    payout = payout.plus(best.get(i)
                            .dividendsPaid(Way.FIFTY_PERCENT_SOLUTION)
                            .fundsDistributed());
                }
            }
            return payout.plus(DefaultSharesAtDeathCalculator.householdTax(withoutShares))
                    .plus(estateReturns.otherIncomeTax(person, province, withoutShares));
        }
    }

    /**
     * The convention's election from the search's {@code found}: the {@code anchor} unless {@code found} leaves the
     * heirs more than it by more than {@code band}, the search's convergence kept either way.
     */
    private static CapitalDividendFound anchored(
            CapitalDividendFound found, Money anchor, WorkingMoney band, Function<Money, Evaluated> evaluateOnce) {
        WorkingMoney atAnchor = evaluateOnce.apply(anchor).outcome().value();
        if (evaluateOnce.apply(found.value()).outcome().value().isGreaterThan(atAnchor.plus(band))) {
            return found;
        }
        return found.toBuilder().value(anchor).build();
    }

    /**
     * The line 100s where the law of the heirs' amount turns, the convention's anchors (docs/model/shares-at-death.md,
     * Conventions): nil; all the CDA; the greatest at which the corporation's funds are still those at nil, past
     * which the refund on the taxable dividend falls (s. 129(1)(a): 38⅓% of the taxable dividends below the
     * refundable dividend tax on hand); and for each class of the holding, the greatest at which its s. 112(3.2)(a)
     * reduction is still nil, past which its capital dividends are more than the (a)(iii) half of the lesser of its
     * loss and the gain at death, with what its taxable dividends take off the loss in (a)(ii): for a class with
     * share s of the dividend D, its loss L and the gain at death G, [½·min(L, G) + max(0, s·D − L)] / s. Each is found
     * by halving on the engine's own figures ({@code heldAt}, the holding at a line 100), the funds and each reduction
     * moving one way as line 100 rises ({@link #capitalDividendLevel}).
     */
    private List<Money> breakpoints(
            Holding holding,
            Money all,
            NavigableMap<Money, Map<CorporationId, CorporateTax>> filedAt,
            Function<Money, Held> heldAt) {
        var points = new TreeSet<Money>(List.of(Money.ZERO, all));
        var id = holding.getCorporationId();
        Function<Money, Money> funds = x -> getRequired(limitedToWithin(holding, x, filedAt), id)
                .getWindUp()
                .fundsDistributed();
        Money fundsAtNil = funds.apply(Money.ZERO);
        if (funds.apply(all).isLessThan(fundsAtNil)) {
            points.add(Threshold.greatest(
                            Money.ZERO, all, x -> !funds.apply(x).isLessThan(fundsAtNil), Threshold.EVERY_HALVING)
                    .value());
        }
        var atNil = work.stopLossReductions(heldAt.apply(Money.ZERO));
        var atAll = work.stopLossReductions(heldAt.apply(all));
        for (int i = 0; i < atNil.size(); i++) {
            int c = i;
            if (!atNil.get(c).isPositive() && atAll.get(c).isPositive()) {
                points.add(Threshold.greatest(
                                Money.ZERO,
                                all,
                                x -> !work.stopLossReductions(heldAt.apply(x))
                                        .get(c)
                                        .isPositive(),
                                Threshold.EVERY_HALVING)
                        .value());
            }
        }
        return List.copyOf(points);
    }

    /**
     * A ceiling on the heirs' amount at each line 100 from a cheap filing, for the search's bound
     * (Optimum.Bounds, on the negated amount). The heirs' amount is the payout less the final returns' tax F(c) and
     * the T3's T(c) with the part c carried back, each less its tax without the shares. On the premise
     * LossCarriedBackChosen.floorsApply takes, T(c) is never below T(e), its tax with the whole excess e carried back
     * (LossCarriedBackChosen.wholeExcessStands), so whatever part the loss carried back chooses, the heirs' amount is
     * at most the amount with the whole carried back plus F(e) less the least F is proved never below over every part
     * from nil to e: the bound is minus the first two, its floor onward that least. And whatever part is chosen, at most
     * the payout plus the tax without the shares ({@code taxWithout}: the final returns' and the T3's on its other
     * income) less that least, the T3's tax never below nil (line 50); the payout never rising with line 100 ({@link
     * HoldingSearch#toHeirsCeiling}), that holds from this line 100 up with no slope or noise taken off (the bound onward), so a
     * range where the shares are taxed nil, the heirs the payout, closes at once. Every line 100 above this one
     * leaves an excess no greater but for the classes' cents ({@code rounding}, {@link #EXCESS_PART_ROUNDING}), and
     * the least over a range never rises as the range grows, so the least up to this one's excess and those cents
     * serves every line 100 above it. Its shape: the payout falls under 38⅓ cents a dollar of line 100 (the refund,
     * s. 129(1)(a)), the T3's tax on the dividends and its gifts' limit (75% of its net income, s. 118.1(1) "total
     * gifts" (a)) move it under a dollar, and the gifts the final returns leave it (their claim moving under 78 cents
     * a dollar of their income, half a dollar of the excess, each gift worth under 51 cents to the T3) under 20
     * cents: under two dollars a dollar.
     */
    @RequiredArgsConstructor
    private final class HeirsBounds implements Optimum.Bounds {

        private final LossCarriedBackChosen.ProofScope proofScope;
        private final Money rounding;
        private final Function<Money, WholeCarriedBack> whole;
        private final Function<Money, Money> tooth;
        private final Money taxWithout;
        private final boolean raises;
        private final boolean useRaisedFloor;
        private final Map<Money, WholeCarriedBack> read = new HashMap<>();

        @Override
        public Optimum.Bounded at(Money x) {
            var filed = read.computeIfAbsent(x, whole);
            WorkingMoney base = filed.toHeirs().plus(filed.finalReturnsTax()).toWorking();
            WorkingMoney value =
                    raises && !useRaisedFloor ? base.minus(filed.raiseBound()).negate() : base.negate();
            return Optimum.Bounded.builder()
                    .value(value)
                    .tooth(tooth.apply(x))
                    .onward(
                            raises && !useRaisedFloor
                                    ? null
                                    : filed.payout()
                                            .plus(taxWithout)
                                            .toWorking()
                                            .negate())
                    .build();
        }

        @Override
        public @Nullable WorkingMoney floorOnward(Money x) {
            return lossCarriedBack.floorUpTo(
                    proofScope.way(), proofScope.person(), proofScope.gainAtDeath(), upTo(x), useRaisedFloor);
        }

        /**
         * Proves the floor onward from {@code x} at the level the loss carried back proves its whole excess at
         * (LossCarriedBackChosen.proveFloor): F at the excess (plus its raiseBound when bounding unraised F_base) less
         * the outcome's margin, so the next ask's proof takes its parts; where {@code wanted} is above that, none is
         * asked, the search reading the heirs' amount there instead (a level nearer F's least walks every cent near
         * it).
         */
        @Override
        public void tighter(Money x, WorkingMoney wanted) {
            var filed = getRequired(read, x);
            WorkingMoney target = raises && !useRaisedFloor
                    ? filed.finalReturnsTax().toWorking().plus(filed.raiseBound())
                    : filed.finalReturnsTax().toWorking();
            lossCarriedBack.proveFloor(proofScope, upTo(x), target, wanted, useRaisedFloor);
        }

        @Override
        public boolean holds() {
            return lossCarriedBack.floorsHold(
                    proofScope.way(), proofScope.person(), proofScope.gainAtDeath(), useRaisedFloor);
        }

        private Money upTo(Money x) {
            return getRequired(read, x).excess().plus(rounding);
        }
    }

    /**
     * The total rounding noise for the line 100 search: the base return noise (final return and T3 dividends), what
     * the request's final returns add ({@link WayOutcomes#filingNoise}), the T3's gift lines where the estate has
     * gifts to claim, and the T3's gains lines where its taxable capital gains can be above nil at some line 100
     * (a class of {@code held} returned more paid-up capital than its value).
     */
    private WorkingMoney searchNoise(PersonId person, Province province, List<Held> held) {
        WorkingMoney noise = work.baseReturnNoise(person, province).plus(work.filingNoise());
        if (estateReturns.hasGifts(person)) {
            noise = noise.plus(estateReturns.giftsNoise(province));
        }
        boolean gains = held.stream()
                .flatMap(h -> h.classes(Way.FIFTY_PERCENT_SOLUTION).stream())
                .anyMatch(c -> c.dividends().paidUpCapitalReturned().isGreaterThan(c.value()));
        if (gains) {
            noise = noise.plus(estateReturns.gainsNoise(province));
        }
        return noise;
    }

    /**
     * The figures through which the estate's 50% solution reads line 100, for the search's level
     * (Optimum.Levelled): the corporation's wind-up's ({@code corporation}) funds distributed, paid-up capital
     * returned and eligible dividend, then the holding's part of it ({@code paid}): its funds, paid-up capital
     * returned and dividend, then the corporation's capital dividend (negated) where the holding has a dividend to
     * take part of it in, nil where it has none, then the holding's capital, eligible and non-eligible dividends.
     *
     * <p>The estate's outcome reads line 100 only through what the wind-up pays the holding (its 50% solution's
     * disposition, s. 112(3.2), the loss it carries back, s. 164(6), its T3's dividends, its payout: {@code
     * outcome} reads the holding's {@code limitedWindUp} and the classes made of it, nothing else that line 100
     * moves), and every figure of that is in the list, so the heirs' amount is a function of the list alone.
     *
     * <p>The list moves one way (down) as line 100 rises. On a winding-up the distribution beyond the paid-up
     * capital is a dividend (s. 84(2)), line 100 the part of it elected a capital dividend (s. 83(2), T2054), the
     * rest taxable, its eligible part as designated (s. 89(14)): a dollar more of capital dividend is a dollar less
     * of taxable dividend, so neither the refund on it (s. 129(1)(a), in the funds) nor the eligible part of it can
     * rise, nor the paid-up capital returned with the funds ({@link #limitedToWithin}'s derivation, the same
     * premise as the search's tooth). Where those hold still, the holding's funds, paid-up capital and dividend are
     * its part of them, split by the holders' values and paid-up capital, which line 100 doesn't move (s. 84(2):
     * each class's part, then each holder's by its shares). Where those hold still too, either the holding has a
     * dividend, and the capital dividend paid (line 100, within the dividend) rises with line 100, so its negation
     * moves down, or the holding has none, so no capital, eligible or non-eligible part of one (each kind within
     * the holder's dividend, WindUpPaidOut.kindsWithin): all nil, held still. Where the capital dividend
     * holds still too, it and the corporation's other figures are those its holders' parts are cut from, so the
     * holding's kinds hold still. So two line 100s at one level have every one between them at it, and the heirs'
     * amount the same there: a range where the holding is paid no dividend, or where the capital dividend paid no
     * longer rises (a constant heirs' amount, the search's plateau), closes at once, its ends evaluated.
     */
    private static List<Money> capitalDividendLevel(WindUpPaidOut corporation, WindUpPaidOut paid) {
        Money dividend = paid.capitalDividend().plus(paid.eligibleDividend()).plus(paid.nonEligibleDividend());
        return List.of(
                corporation.fundsDistributed(),
                corporation.paidUpCapitalReturned(),
                corporation.eligibleDividend(),
                paid.fundsDistributed(),
                paid.paidUpCapitalReturned(),
                dividend,
                dividend.isPositive() ? corporation.capitalDividend().negate() : Money.ZERO,
                paid.capitalDividend(),
                paid.eligibleDividend(),
                paid.nonEligibleDividend());
    }

    /**
     * The wind-ups {@link WindUpFiler#limitedTo} files at {@code limit}, derived where two line 100s filed for this search
     * ({@code filedAt}, each line 100 filed added to it) bracket it inside one tooth; else filed.
     *
     * <p>The derivation, from the provisions. On a winding-up the distribution beyond the paid-up capital is a
     * dividend (s. 84(2)); line 100 elects the part of it that is a capital dividend (s. 83(2), within the CDA: the
     * search runs to the plain wind-up's capital dividend, all the CDA, so no election exceeds it and Part III's
     * tax on an excess, s. 184(2), never arises in it); the rest is a taxable dividend, its eligible part as
     * designated (s. 89(14)). So with the funds distributed, the paid-up capital and the eligible dividend fixed,
     * the capital dividend is line 100 and the non-eligible dividend is the funds less the paid-up capital, the
     * eligible dividend and line 100, to the cent. Those fixed figures (the funds with the refund, s. 129(1)(a),
     * the eligible designation within the GRIP, the gain, the paid-up capital, each class's part) each move one
     * way as line 100 rises: a dollar more of capital dividend is a dollar less of taxable dividend, so neither the
     * refund on it nor the eligible part of it can rise. Equal at two filed line 100s, each is the same between
     * them. Derived only where the two filings show it: the wind-up's figures but its capital and non-eligible
     * dividends equal, each capital dividend its line 100, each non-eligible dividend the rest of the deemed
     * dividend, no corporation holding its shares and none it's wound into (its figures then reach no other
     * filing), and every other corporation's filing the same at both. Where {@code derivedWindUpsChecked}, the
     * wind-up is filed too and must be the derived one.
     */
    private Map<CorporationId, CorporateTax> limitedToWithin(
            Holding holding, Money limit, NavigableMap<Money, Map<CorporationId, CorporateTax>> filedAt) {
        var known = filedAt.get(limit);
        if (known != null) {
            return known;
        }
        var below = filedAt.lowerEntry(limit);
        var above = filedAt.higherEntry(limit);
        var id = holding.getCorporationId();
        if (below != null && above != null && sameTooth(id, below, above)) {
            var at = getRequired(below.getValue(), id);
            var windUp = at.getWindUp();
            var derived = windUp.toBuilder()
                    .capitalDividend(limit)
                    .nonEligibleDividend(windUp.nonEligibleDividend()
                            .plus(windUp.capitalDividend())
                            .minus(limit))
                    .build();
            if (derivedWindUpsChecked) {
                var filed = getRequired(windUps.limitedTo(holding, limit), id).getWindUp();
                if (!filed.equals(derived)) {
                    throw new IllegalStateException("line 100 " + limit + ": derived " + derived + ", filed " + filed);
                }
            }
            var group = new LinkedHashMap<>(below.getValue());
            group.put(id, at.toBuilder().windUp(derived).build());
            return group;
        }
        var filed = windUps.limitedTo(holding, limit);
        filedAt.put(limit, filed);
        return filed;
    }

    /** Whether the wind-ups filed at two line 100s lie in one tooth, so those between derive ({@link #limitedToWithin}). */
    private static boolean sameTooth(
            CorporationId id,
            Map.Entry<Money, Map<CorporationId, CorporateTax>> below,
            Map.Entry<Money, Map<CorporationId, CorporateTax>> above) {
        var a = getRequired(below.getValue(), id).getWindUp();
        var b = getRequired(above.getValue(), id).getWindUp();
        if (!a.shareholders().isEmpty() || a.parentId() != null || a.transferredToParent() != null) {
            return false;
        }
        if (!a.capitalDividend().equals(below.getKey()) || !b.capitalDividend().equals(above.getKey())) {
            return false;
        }
        for (var w : List.of(a, b)) {
            if (!w.nonEligibleDividend()
                    .equals(w.fundsDistributed()
                            .minus(w.paidUpCapitalReturned())
                            .minus(w.eligibleDividend())
                            .minus(w.capitalDividend()))) {
                return false;
            }
        }
        if (!fixedPart(a).equals(fixedPart(b))) {
            return false;
        }
        for (var entry : below.getValue().entrySet()) {
            if (!entry.getKey().equals(id)
                    && !entry.getValue().equals(above.getValue().get(entry.getKey()))) {
                return false;
            }
        }
        return below.getValue().size() == above.getValue().size();
    }

    /** The wind-up's figures that don't move with line 100 inside a tooth: all but its capital and non-eligible dividends. */
    private static WindUpPaidOut fixedPart(WindUpPaidOut windUp) {
        return windUp.toBuilder()
                .capitalDividend(Money.ZERO)
                .nonEligibleDividend(Money.ZERO)
                .build();
    }
}
