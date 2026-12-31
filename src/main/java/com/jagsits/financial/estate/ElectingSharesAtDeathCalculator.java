package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Election;
import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.OptimizingCalculator;
import com.jagsits.financial.common.Policy;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.Optimum;
import com.jagsits.financial.common.solver.Solved;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import java.math.BigDecimal;
import java.time.Year;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The calculator the endpoint, the MCP tool and the projection use: each election the holdings leave out chosen by the
 * policy the request names ({@link SharesAtDeathRequest#getPolicy}), then the pure calculator ({@link
 * DefaultSharesAtDeathCalculator}) given them all (docs/architecture.md). A request giving every election is one
 * pure call; the response names each election chosen and the policy that chose it.
 */
@RequiredArgsConstructor
final class ElectingSharesAtDeathCalculator implements SharesAtDeathCalculator {

    /** The planner's choice among s. 164(6)'s loss carried back, s. 83(2)'s 50% solution and neither. */
    static final String WAY_OUT = "ITA s. 164(6) and 83(2)";

    /** s. 83(2): "elects in prescribed manner" on the full amount of the 50% solution's wind-up's capital dividend. */
    static final String CAPITAL_DIVIDEND = "T2054 line 100";

    /** s. 83(2) on a redemption's dividend in full (s. 84(3)), the corporation's: elected or not. */
    static final String REDEMPTION_CAPITAL_DIVIDEND = "ITA s. 83(2)";

    /** s. 89(14): the part of a redemption's taxable dividends not elected the corporation designates eligible. */
    static final String REDEMPTION_ELIGIBLE_DIVIDEND = "ITA s. 89(14)";

    /** s. 164(6)(c): part of the estate's net capital loss elected on the deceased's final return. */
    static final String LOSS_CARRIED_BACK = "T3 Schedule 1 line 1646";

    /** Each wind-up's corporate elections, the corporations' (docs/model/shares-at-death.md, Sources). */
    static final String WIND_UP = "T2";

    /** Each reported final return filing's elections, the legal representative's (docs/model/shares-at-death.md). */
    static final String FINAL_RETURNS = "T1";

    /**
     * How each s. 88(1) subsidiary subsidiariesWoundUp lists winds up into its parent: in kind (s. 88(1)(a)) or not,
     * the corporations' choice, no form's.
     */
    static final String ROUTE = SharesAtDeathCalculator.ROUTE_ELECTION;

    /** Each listed subsidiary's route, every one given. */
    static final Election<SharesAtDeathRequest> ROUTES = election(
            ROUTE,
            r -> r.getSubsidiariesWoundUp().stream()
                    .allMatch(s -> s.findPropertyDistributed().isPresent()));

    /** Each holding's way out, every holding naming one. */
    static final Election<SharesAtDeathRequest> WAYS = election(
            WAY_OUT, r -> r.getHoldings().stream().allMatch(h -> h.findWay().isPresent()));

    /** Post-mortem pipeline promissory note D (ITA s. 84.1(1)(b)). */
    static final String PIPELINE_NOTE = SharesAtDeathCalculator.PIPELINE_NOTE_ELECTION;

    /** Each pipeline holding's s. 88(1)(a) route, every one given. */
    static final Election<SharesAtDeathRequest> PIPELINE_ROUTES = election(
            ROUTE,
            r -> r.getHoldings().stream()
                    .noneMatch(h -> h.findPipeline()
                            .filter(p -> p.findPropertyDistributed().isEmpty())
                            .isPresent()));

    /** Each pipeline holding's promissory note D (s. 84.1(1)(b)), every one given. */
    static final Election<SharesAtDeathRequest> PIPELINE_NOTES = election(
            PIPELINE_NOTE,
            r -> r.getHoldings().stream()
                    .noneMatch(h ->
                            h.findPipeline().filter(p -> p.findNote().isEmpty()).isPresent()));

    private final DefaultSharesAtDeathCalculator pure;

    /** s. 70(6.2): the number of a class's shares passing to the spouse the legal representative elects. */
    static final String SUBSECTION_70_5_ELECTED_SHARES = "ITA s. 70(6.2)";

    /** Each holding passing to the spouse or a spouse trust giving its number elected. */
    static final Election<SharesAtDeathRequest> SUBSECTION_70_5_ELECTED = election(
            SUBSECTION_70_5_ELECTED_SHARES,
            r -> r.getHoldings().stream()
                    .allMatch(h -> r.passesToTheEstate(h)
                            || h.findSubsection70_5ElectedShares().isPresent()));

    /**
     * The number elected on each holding passing to the spouse that leaves it out, by the policy's
     * subsection70_5ElectedShares, outermost: nothing else reads it but the final returns, which take the rows' gains as
     * the household's own; then the estate's holdings' elections ({@link #estates}), on the request without the
     * spouse's (DefaultSharesAtDeathCalculator.withTheSpouse).
     */
    @Override
    public SharesAtDeath calculate(SharesAtDeathRequest request) {
        var elected = new OptimizingCalculator<SharesAtDeathRequest, SharesAtDeath>(
                        e -> pure.withTheSpouse(
                                e.request(), new DefaultSharesAtDeathCalculator.Asking(), this::estates),
                        List.of(OptimizingCalculator.Step.of(
                                SUBSECTION_70_5_ELECTED,
                                Policy.Rule.of(
                                        request.getPolicy()
                                                .getSubsection70_5ElectedShares()
                                                .name(),
                                        (r, _) -> electedShares(r)))))
                .calculate(request);
        return withElectedShares(request, elected.result());
    }

    /** Each number left out as the policy has it: NOT_ELECTED, none. */
    private static SharesAtDeathRequest electedShares(SharesAtDeathRequest request) {
        return request.withHoldings(request.getHoldings().stream()
                .map(h -> request.passesToTheEstate(h)
                                || h.findSubsection70_5ElectedShares().isPresent()
                        ? h
                        : h.withSubsection70_5ElectedShares(
                                switch (request.getPolicy().getSubsection70_5ElectedShares()) {
                                    case NOT_ELECTED -> BigDecimal.ZERO;
                                }))
                .toList());
    }

    /** Each row whose number the request left out, with the election and the policy that chose it. */
    private static SharesAtDeath withElectedShares(SharesAtDeathRequest request, SharesAtDeath result) {
        var leftOut = new HashMap<PersonId, ArrayDeque<Boolean>>();
        for (var h : request.getHoldings()) {
            if (!request.passesToTheEstate(h)) {
                leftOut.computeIfAbsent(h.getHolderId(), _ -> new ArrayDeque<>())
                        .add(h.findSubsection70_5ElectedShares().isEmpty());
            }
        }
        var rows = new LinkedHashMap<PersonId, List<SharesAtDeath.RolledOver>>();
        result.rolledOver().forEach((person, list) -> {
            var left = getRequired(leftOut, person);
            rows.put(
                    person,
                    list.stream()
                            .map(row -> Boolean.TRUE.equals(left.poll())
                                    ? row.toBuilder()
                                            .elections(List.of(ElectionMade.builder()
                                                    .election(SUBSECTION_70_5_ELECTED_SHARES)
                                                    .option(row.subsection70_5ElectedShares()
                                                            .toPlainString())
                                                    .policy(request.getPolicy()
                                                            .getSubsection70_5ElectedShares()
                                                            .name())
                                                    .build()))
                                            .build()
                                    : row)
                            .toList());
        });
        return result.toBuilder().rolledOver(rows).build();
    }

    /**
     * The estate's holdings' elections. The routes outermost, since a route changes every wind-up the other steps read:
     * each route tried is a whole run of the steps inside it with its own {@link DefaultSharesAtDeathCalculator.Asking},
     * sharing only what no wind-up moves (Asking.route), and the run of the routes taken is the answer, not worked
     * again: what personal tax refuses of its final returns refuses the request, a route not taken's refusing nothing.
     */
    private SharesAtDeath estates(SharesAtDeathRequest request) {
        var shared = new DefaultSharesAtDeathCalculator.Asking();
        var runs = new Runs(r -> redeemed(r, shared));
        // The wind-ups' classes' figures filled in first, so every route and election is made on the same holdings.
        var fixed = fixedRoutes(DefaultSharesAtDeathCalculator.classed(request));
        var routed = new OptimizingCalculator<SharesAtDeathRequest, Run>(
                        elected -> runs.of(elected.request()),
                        List.of(OptimizingCalculator.Step.of(
                                ROUTES,
                                Policy.Rule.of(
                                        request.getPolicy()
                                                .getPropertyDistributed()
                                                .name(),
                                        (r, _) -> routes(r, runs)))))
                .calculate(fixed)
                .result();
        routed.asking().refuseLossCarriedBack();
        routed.asking().refuseFinalReturns();
        return reported(request, fixed, routed.elected(), routed.result());
    }

    /**
     * A route's run with each redemption's s. 83(2) election the request leaves out chosen by the policy's
     * redemptionCapitalDividend (MOST_TO_ESTATE): every combination of them tried, fewer elections first, each a whole
     * run of the elections inside it with its own asking (Asking.route), the one leaving the estates whose holdings are
     * redeemed the most kept, a later one only where it leaves more to the cent, one the rest of the request refuses
     * (a loss carried back given past what an election leaves) not a choice; then each eligible part left out by
     * redemptionEligibleDividend (UP_TO_THE_ROOM). A redemption giving its eligible designation isn't elected.
     */
    private Run redeemed(SharesAtDeathRequest request, DefaultSharesAtDeathCalculator.Asking shared) {
        var open = new ArrayList<Integer>();
        for (int i = 0; i < request.getHoldings().size(); i++) {
            var redemption = request.getHoldings().get(i).findRedemption();
            if (redemption.filter(r -> r.findSubsection83_2Elected().isEmpty()).isPresent()) {
                open.add(i);
            }
        }
        Run best = null;
        Run firstRefused = null;
        Money most = Money.ZERO;
        for (var elected : combinations(request, open)) {
            var holdings = new ArrayList<>(request.getHoldings());
            for (int j = 0; j < open.size(); j++) {
                var holding = holdings.get(open.get(j));
                var redemption = holding.findRedemption().orElseThrow();
                holdings.set(open.get(j), holding.withRedemption(redemption.withSubsection83_2Elected(elected[j])));
            }
            var asking = shared.route();
            var tried = pure.withRedemptionEligibleDividends(request.withHoldings(holdings), asking);
            var run = run(tried, asking);
            if (refuses(run)) {
                firstRefused = firstRefused == null ? run : firstRefused;
                continue;
            }
            Money toEstates = redeemedEstates(tried, run.result());
            if (best == null || toEstates.minus(most).isPositive()) {
                best = run;
                most = toEstates;
            }
        }
        // None the rest of the request allows: the first's refusals are the request's.
        return best != null ? best : Objects.requireNonNull(firstRefused);
    }

    /**
     * Whether the run's request is refused once its elections are chosen (a loss carried back given past the excess an
     * election leaves, a final return's): not a choice the policy has.
     */
    private static boolean refuses(Run run) {
        try {
            run.asking().refuseLossCarriedBack();
            run.asking().refuseFinalReturns();
            return false;
        } catch (InvalidRequestException refused) {
            return true;
        }
    }

    /**
     * The s. 83(2) elections to try on the redemptions {@code open}, fewer elections first, then the earlier holdings
     * elected first; a redemption giving its eligible designation never elected.
     */
    private static List<boolean[]> combinations(SharesAtDeathRequest request, List<Integer> open) {
        var all = new ArrayList<boolean[]>();
        for (int mask = 0; mask < 1 << open.size(); mask++) {
            var elected = new boolean[open.size()];
            boolean allowed = true;
            for (int j = 0; j < open.size(); j++) {
                elected[j] = (mask & 1 << (open.size() - 1 - j)) != 0;
                allowed &= !elected[j]
                        || request.getHoldings()
                                .get(open.get(j))
                                .findRedemption()
                                .orElseThrow()
                                .findEligibleDividendDesignated()
                                .isEmpty();
            }
            if (allowed) {
                all.add(elected);
            }
        }
        all.sort(Comparator.comparingInt(ElectingSharesAtDeathCalculator::count));
        return all;
    }

    private static int count(boolean[] elected) {
        int count = 0;
        for (boolean each : elected) {
            count += each ? 1 : 0;
        }
        return count;
    }

    /** What the shares leave the estates whose holdings are redeemed, each the way it takes. */
    private static Money redeemedEstates(SharesAtDeathRequest request, SharesAtDeath result) {
        Money total = Money.ZERO;
        for (var entry : result.deceased().entrySet()) {
            boolean redeemed = request.getHoldings().stream()
                    .anyMatch(h -> h.isRedeemed() && h.getHolderId().equals(entry.getKey()));
            if (redeemed) {
                var d = entry.getValue();
                total = total.plus(d.outcome(d.way()).toHeirs());
            }
        }
        return total;
    }

    /** Each route's run, by its request, worked once (the request the rule writes is the run it kept's). */
    @RequiredArgsConstructor
    private static final class Runs {

        private final Function<SharesAtDeathRequest, Run> run;
        private final IdentityHashMap<SharesAtDeathRequest, Run> runs = new IdentityHashMap<>();

        Run of(SharesAtDeathRequest request) {
            return runs.computeIfAbsent(request, run);
        }
    }

    /**
     * The routes the request leaves out, by {@link SharesAtDeathPolicy.PropertyDistributed}: every combination of them
     * tried, since one subsidiary's route can change what another's is worth (a loss distributed in kind netting a gain
     * another distributes, at their parent, s. 3(b)), the one best by the policy's measure ({@link #routeScore}) kept.
     * The combinations go as a tie does: each route not in kind before in kind, the first listed deciding first (the
     * last turning fastest), a later one kept only where it scores higher to the cent: 2^k runs for k routes left out,
     * as WindUpGroups weighs a parent's holders' ways.
     */
    private static SharesAtDeathRequest routes(SharesAtDeathRequest request, Runs runs) {
        var listed = request.getSubsidiariesWoundUp();
        var open = new ArrayList<Integer>();
        for (int i = 0; i < listed.size(); i++) {
            if (listed.get(i).findPropertyDistributed().isEmpty()) {
                open.add(i);
            }
        }
        var inKind = new boolean[open.size()];
        SharesAtDeathRequest best = null;
        Money bestScore = Money.ZERO;
        do {
            var routes = new ArrayList<>(listed);
            for (int j = 0; j < open.size(); j++) {
                int i = open.get(j);
                routes.set(i, listed.get(i).withPropertyDistributed(inKind[j]));
            }
            var tried = request.withSubsidiariesWoundUp(routes);
            Money score = routeScore(tried, runs.of(tried).result());
            if (best == null || score.minus(bestScore).isPositive()) {
                best = tried;
                bestScore = score;
            }
        } while (next(inKind));
        return best;
    }

    /** The next combination after {@code inKind}, the last route turning fastest; false past the last. */
    private static boolean next(boolean[] inKind) {
        for (int j = inKind.length - 1; j >= 0; j--) {
            if (!inKind[j]) {
                inKind[j] = true;
                return true;
            }
            inKind[j] = false;
        }
        return false;
    }

    /** The policy's score for a route combination: higher is better. */
    private static Money routeScore(SharesAtDeathRequest request, SharesAtDeath result) {
        return switch (request.getPolicy().getPropertyDistributed()) {
            case MOST_TO_HEIRS -> toHeirs(request, result);
            case MOST_TO_ESTATE -> toEstate(result);
            case LEAST_TAX -> totalTax(result).negate();
        };
    }

    /**
     * What the shares leave the heirs: each deceased's estate the way taken, and the family's other holdings what
     * they're paid; a corporation outside the request no route here moves.
     */
    private static Money toHeirs(SharesAtDeathRequest request, SharesAtDeath result) {
        Money toHeirs = toEstate(result);
        for (int i = 0; i < request.getOtherHoldings().size(); i++) {
            if (request.getOtherHoldings().get(i).isFamily()) {
                toHeirs = toHeirs.plus(result.otherHoldings().get(i).paid().paidOut());
            }
        }
        return toHeirs;
    }

    /** What the shares leave the deceased's estates alone, the way each took. */
    private static Money toEstate(SharesAtDeath result) {
        Money total = Money.ZERO;
        for (var d : result.deceased().values()) {
            total = total.plus(d.outcome(d.way()).toHeirs());
        }
        return total;
    }

    /** Total tax across the wound-up corporations' net tax and the deceaseds' tax on the shares. */
    private static Money totalTax(SharesAtDeath result) {
        Money total = Money.ZERO;
        for (var c : result.corporations().values()) {
            total = total.plus(c.netTax());
        }
        for (var d : result.deceased().values()) {
            total = total.plus(d.outcome(d.way()).taxOnShares());
        }
        return total;
    }

    /**
     * The request with each route a given wind-up election fixes written (SharesAtDeathRequest.findRouteFixed): one
     * only a single route takes, so no route chosen ignores it.
     */
    private static SharesAtDeathRequest fixedRoutes(SharesAtDeathRequest request) {
        var fixed = request;
        if (!fixed.getSubsidiariesWoundUp().stream()
                .allMatch(s -> s.findPropertyDistributed().isPresent())) {
            fixed = fixed.withSubsidiariesWoundUp(fixed.getSubsidiariesWoundUp().stream()
                    .map(s -> s.findPropertyDistributed().isPresent()
                            ? s
                            : request.findRouteFixed(s.getCorporationId())
                                    .map(s::withPropertyDistributed)
                                    .orElse(s))
                    .toList());
        }
        if (fixed.getHoldings().stream()
                .anyMatch(h -> h.findPipeline()
                        .filter(p -> p.findPropertyDistributed().isEmpty())
                        .isPresent())) {
            fixed = fixed.withHoldings(fixed.getHoldings().stream()
                    .map(h -> h.findPipeline()
                            .filter(p -> p.findPropertyDistributed().isEmpty())
                            .flatMap(p -> PipelineRules.findRouteFixed(request, h)
                                    .map(r -> h.withPipeline(p.withPropertyDistributed(r))))
                            .orElse(h))
                    .toList());
        }
        return fixed;
    }

    /**
     * One route's run: the final returns' elections innermost, since which final returns are filed follows the
     * wind-ups' elections, the line 100s and the ways: each as personal tax's electing calculator chose it while the
     * rule's calculation filed it, and that calculation is the pure one's (DefaultSharesAtDeathCalculator.calculate
     * takes it). Then the wind-ups' own elections, since which wind-ups are filed follows the line 100s and the
     * pipeline note/route: each as corporate tax's electing calculator chose it while the rules filed it (the Asking
     * keeps it), so the pure calculation files it on corporate tax's pure path at no cost. Then the 50% solutions'
     * capital dividends, then the pipeline note and route, and outermost the ways.
     */
    private Run run(SharesAtDeathRequest request, DefaultSharesAtDeathCalculator.Asking asking) {
        var policy = request.getPolicy();
        var finalReturns = election(FINAL_RETURNS, r -> pure.finalReturnsGiven(r, asking));
        var windUps = election(WIND_UP, r -> pure.windUpsGiven(r, asking));
        var lossCarriedBack = election(
                LOSS_CARRIED_BACK,
                r -> pure.lossCarriedBackLeft(r, asking, ElectingSharesAtDeathCalculator::searchLossCarriedBack)
                        .isEmpty());
        var capitalDividends = election(
                CAPITAL_DIVIDEND, r -> pure.capitalDividendsLeft(r, asking).isEmpty());
        var optimized = new OptimizingCalculator<SharesAtDeathRequest, SharesAtDeath>(
                        elected -> pure.calculate(elected, asking),
                        List.of(
                                OptimizingCalculator.Step.of(
                                        finalReturns,
                                        Policy.Rule.of(
                                                policy.getFinalReturns().name(),
                                                (r, _) -> pure.withFinalReturnElections(r, asking))),
                                OptimizingCalculator.Step.of(
                                        windUps,
                                        Policy.Rule.of(
                                                policy.getWindUps().name(),
                                                (r, _) -> pure.withWindUpElections(r, asking))),
                                OptimizingCalculator.Step.of(
                                        lossCarriedBack,
                                        Policy.Rule.of(
                                                policy.getLossCarriedBack().name(),
                                                (r, _) -> pure.withLossCarriedBack(
                                                        r,
                                                        asking,
                                                        ElectingSharesAtDeathCalculator::searchLossCarriedBack))),
                                OptimizingCalculator.Step.of(
                                        capitalDividends,
                                        Policy.Rule.of(
                                                policy.getFiftyPercentSolutionCapitalDividend()
                                                        .name(),
                                                (r, _) -> pure.withCapitalDividends(
                                                        r,
                                                        asking,
                                                        CAPITAL_DIVIDEND_SEARCHER,
                                                        ElectingSharesAtDeathCalculator::searchLossCarriedBack))),
                                OptimizingCalculator.Step.of(
                                        PIPELINE_NOTES,
                                        Policy.Rule.of(
                                                policy.getPipelineNote().name(),
                                                (r, _) -> pure.withPipelineNotes(
                                                        r,
                                                        asking,
                                                        CAPITAL_DIVIDEND_SEARCHER,
                                                        ElectingSharesAtDeathCalculator::searchLossCarriedBack,
                                                        ElectingSharesAtDeathCalculator::searchPipelineNote))),
                                OptimizingCalculator.Step.of(
                                        PIPELINE_ROUTES,
                                        Policy.Rule.of(
                                                policy.getPropertyDistributed().name(),
                                                (r, _) -> pure.withPipelineRoutes(
                                                        r,
                                                        asking,
                                                        CAPITAL_DIVIDEND_SEARCHER,
                                                        ElectingSharesAtDeathCalculator::searchLossCarriedBack,
                                                        ElectingSharesAtDeathCalculator::searchPipelineNote))),
                                OptimizingCalculator.Step.of(
                                        WAYS,
                                        Policy.Rule.of(
                                                policy.getWayOut().name(),
                                                (r, _) -> pure.withWaysOut(
                                                        r,
                                                        asking,
                                                        CAPITAL_DIVIDEND_SEARCHER,
                                                        ElectingSharesAtDeathCalculator::searchLossCarriedBack,
                                                        ElectingSharesAtDeathCalculator::searchPipelineNote)))))
                .calculate(request);
        return Run.builder()
                .elected(optimized.request().request())
                .result(optimized.result())
                .asking(asking)
                .build();
    }

    /** One route's run: its request with every election chosen, its answer, and its asking (its refusals). */
    @Builder
    private record Run(
            SharesAtDeathRequest elected, SharesAtDeath result, DefaultSharesAtDeathCalculator.Asking asking) {}

    /**
     * Each election the request leaves out, as chosen, with the policy that chose it: a route on the subsidiary's own
     * year ({@code corporations}), none where a given wind-up election fixed it ({@code fixed}).
     */
    private static SharesAtDeath reported(
            SharesAtDeathRequest request,
            SharesAtDeathRequest fixed,
            SharesAtDeathRequest elected,
            SharesAtDeath result) {
        var policy = request.getPolicy();
        var corporations = new LinkedHashMap<>(result.corporations());
        for (int i = 0; i < fixed.getSubsidiariesWoundUp().size(); i++) {
            if (fixed.getSubsidiariesWoundUp().get(i).findPropertyDistributed().isPresent()) {
                continue;
            }
            var chosen = elected.getSubsidiariesWoundUp().get(i);
            corporations.computeIfPresent(chosen.getCorporationId(), (_, tax) -> {
                var elections = new ArrayList<>(tax.elections());
                elections.add(ElectionMade.builder()
                        .election(ROUTE)
                        .option(String.valueOf(chosen.findPropertyDistributed().orElseThrow()))
                        .policy(policy.getPropertyDistributed().name())
                        .build());
                return tax.toBuilder().elections(elections).build();
            });
        }
        var deceased = new LinkedHashMap<PersonId, SharesAtDeath.Deceased>();
        result.deceased().forEach((person, d) -> {
            var holdings = new LinkedHashMap<>(d.holdings());
            if (d.way() == SharesAtDeath.Way.FIFTY_PERCENT_SOLUTION) {
                for (int i = 0; i < request.getHoldings().size(); i++) {
                    var given = request.getHoldings().get(i);
                    var chosen = elected.getHoldings().get(i);
                    if (!given.getHolderId().equals(person)
                            || given.findFiftyPercentSolutionCapitalDividend().isPresent()
                            || chosen.findFiftyPercentSolutionCapitalDividend().isEmpty()) {
                        continue;
                    }
                    boolean workedBack = given.findDistributions()
                            .flatMap(SharesAtDeathCalculator.Distributions::findFiftyPercentSolution)
                            .isPresent();
                    CorporationId corporation = given.getCorporationId();
                    holdings.put(
                            corporation,
                            getRequired(holdings, corporation).toBuilder()
                                    .elections(List.of(ElectionMade.builder()
                                            .election(CAPITAL_DIVIDEND)
                                            .amount(chosen.findFiftyPercentSolutionCapitalDividend()
                                                    .orElseThrow())
                                            .policy(
                                                    workedBack
                                                            ? null
                                                            : policy.getFiftyPercentSolutionCapitalDividend()
                                                                    .name())
                                            .build()))
                                    .build());
                }
            }
            for (int i = 0; i < request.getHoldings().size(); i++) {
                var given = request.getHoldings().get(i);
                var fixedHolding = fixed.getHoldings().get(i);
                var chosen = elected.getHoldings().get(i);
                if (!given.getHolderId().equals(person)
                        || given.findPipeline().isEmpty()
                        || chosen.findPipeline().isEmpty()) {
                    continue;
                }
                var givenP = given.findPipeline().get();
                var fixedP = fixedHolding.findPipeline().orElseThrow();
                var chosenP = chosen.findPipeline().get();
                var hResp = getRequired(holdings, given.getCorporationId());
                var pResp = hResp.pipeline();
                if (pResp == null) {
                    continue;
                }
                var pElections = new ArrayList<ElectionMade>();
                if (givenP.findNote().isEmpty()) {
                    pElections.add(ElectionMade.builder()
                            .election(PIPELINE_NOTE)
                            .amount(pResp.note())
                            .policy(policy.getPipelineNote().name())
                            .build());
                }
                if (fixedP.findPropertyDistributed().isEmpty()) {
                    pElections.add(ElectionMade.builder()
                            .election(ROUTE)
                            .option(String.valueOf(
                                    chosenP.findPropertyDistributed().orElseThrow()))
                            .policy(policy.getPropertyDistributed().name())
                            .build());
                }
                if (!pElections.isEmpty()) {
                    holdings.put(
                            given.getCorporationId(),
                            hResp.toBuilder()
                                    .pipeline(pResp.toBuilder()
                                            .elections(pElections)
                                            .build())
                                    .build());
                }
            }
            for (int i = 0; i < request.getHoldings().size(); i++) {
                var given = request.getHoldings().get(i);
                var chosen = elected.getHoldings().get(i);
                if (!given.getHolderId().equals(person)
                        || given.findRedemption().isEmpty()) {
                    continue;
                }
                var elections = redemptionElections(
                        policy,
                        given.findRedemption().get(),
                        chosen.findRedemption().orElseThrow());
                if (!elections.isEmpty()) {
                    var row = getRequired(holdings, given.getCorporationId());
                    holdings.put(
                            given.getCorporationId(),
                            row.toBuilder()
                                    .redemption(Objects.requireNonNull(row.redemption()).toBuilder()
                                            .elections(elections)
                                            .build())
                                    .build());
                }
            }
            boolean wayLeft = request.getHoldings().stream()
                    .anyMatch(h -> h.getHolderId().equals(person) && h.findWay().isEmpty());
            boolean lossLeft = request.getEstates().stream()
                    .noneMatch(e -> e.getDeceasedId().equals(person)
                            && e.findLossCarriedBack().isPresent());
            var reported = d.toBuilder().holdings(holdings);
            var elections = new ArrayList<ElectionMade>();
            if (wayLeft) {
                elections.add(ElectionMade.builder()
                        .election(WAY_OUT)
                        .option(d.way().name())
                        .policy(policy.getWayOut().name())
                        .build());
            }
            if (lossLeft && d.way().carriesTheLossBack()) {
                var outcome = d.outcome(d.way());
                if (outcome.capitalLossesTransferred().isLessThan(outcome.capitalLossesTransferable())) {
                    elections.add(ElectionMade.builder()
                            .election(LOSS_CARRIED_BACK)
                            .amount(outcome.capitalLossesTransferred())
                            .policy(policy.getLossCarriedBack().name())
                            .build());
                }
            }
            if (!elections.isEmpty()) {
                reported.elections(elections);
            }
            deceased.put(person, reported.build());
        });
        return result.toBuilder().corporations(corporations).deceased(deceased).build();
    }

    /**
     * The redemption's elections the request left out, as {@code chosen} files them, each with the policy that chose
     * it: s. 83(2)'s, and s. 89(14)'s designation where not elected.
     */
    private static List<ElectionMade> redemptionElections(
            SharesAtDeathPolicy policy,
            SharesAtDeathCalculator.Redemption given,
            SharesAtDeathCalculator.Redemption chosen) {
        var elections = new ArrayList<ElectionMade>();
        if (given.findSubsection83_2Elected().isEmpty()) {
            elections.add(ElectionMade.builder()
                    .election(REDEMPTION_CAPITAL_DIVIDEND)
                    .option(String.valueOf(chosen.isElected()))
                    .policy(policy.getRedemptionCapitalDividend().name())
                    .build());
        }
        if (!chosen.isElected() && given.findEligibleDividendDesignated().isEmpty()) {
            elections.add(ElectionMade.builder()
                    .election(REDEMPTION_ELIGIBLE_DIVIDEND)
                    .amount(chosen.findEligibleDividendDesignated().orElse(Money.ZERO))
                    .policy(policy.getRedemptionEligibleDividend().name())
                    .build());
        }
        return elections;
    }

    /** A share's capital and taxable dividends each cut to the cent by the largest remainder: a cent each at most. */
    private static final WorkingMoney PART_ROUNDING = Money.of("0.02").toWorking();

    /** Standard line 100 searcher supporting anchored band pruning. */
    static final DefaultSharesAtDeathCalculator.CapitalDividendSearcher CAPITAL_DIVIDEND_SEARCHER =
            new DefaultSharesAtDeathCalculator.CapitalDividendSearcher() {
                @Override
                public DefaultSharesAtDeathCalculator.CapitalDividendFound search(
                        Holding holding,
                        WorkingMoney returnNoise,
                        Money high,
                        @Nullable Money ceiling,
                        int limit,
                        Function<Money, DefaultSharesAtDeathCalculator.LevelledOutcome> evaluate) {
                    return searchCapitalDividend(holding, returnNoise, high, ceiling, limit, evaluate);
                }

                @Override
                public DefaultSharesAtDeathCalculator.CapitalDividendFound searchAnchored(
                        DefaultSharesAtDeathCalculator.CapitalDividendScope search,
                        Function<Money, DefaultSharesAtDeathCalculator.LevelledOutcome> evaluate) {
                    return searchCapitalDividendAnchored(search, evaluate);
                }
            };

    static DefaultSharesAtDeathCalculator.CapitalDividendFound searchCapitalDividend(
            Holding holding,
            WorkingMoney returnNoise,
            Money high,
            @Nullable Money ceiling,
            int limit,
            Function<Money, DefaultSharesAtDeathCalculator.LevelledOutcome> evaluate) {
        // The greatest heirs' amount as the least of its negation: the tie order, the teeth and the noise as they were,
        // the heirs' ceiling its floor, and a line 100's ceiling from it up its floor onward.
        var shape = capitalDividendShape(holding, returnNoise).toBuilder()
                .floor(ceiling == null ? null : ceiling.toWorking().negate())
                .build();
        var found = Optimum.lowestLevelled(
                x -> {
                    var outcome = evaluate.apply(x);
                    var ceilingOnward = outcome.ceilingOnward();
                    return Optimum.Levelled.builder()
                            .value(outcome.value().negate())
                            .level(outcome.level())
                            .tooth(outcome.tooth())
                            .floorOnward(ceilingOnward == null ? null : ceilingOnward.negate())
                            .build();
                },
                Money.ZERO,
                high,
                shape,
                limit);
        return DefaultSharesAtDeathCalculator.CapitalDividendFound.builder()
                .value(found.value())
                .convergence(found.convergence())
                .build();
    }

    static DefaultSharesAtDeathCalculator.CapitalDividendFound searchCapitalDividendAnchored(
            DefaultSharesAtDeathCalculator.CapitalDividendScope search,
            Function<Money, DefaultSharesAtDeathCalculator.LevelledOutcome> evaluate) {
        var ceiling = search.ceiling();
        var shape = capitalDividendShape(search.holding(), search.filingNoise()).toBuilder()
                .floor(ceiling == null ? null : ceiling.toWorking().negate())
                .build();
        var found = Optimum.lowestLevelledAnchored(
                x -> {
                    var outcome = evaluate.apply(x);
                    var ceilingOnward = outcome.ceilingOnward();
                    return Optimum.Levelled.builder()
                            .value(outcome.value().negate())
                            .level(outcome.level())
                            .tooth(outcome.tooth())
                            .floorOnward(ceilingOnward == null ? null : ceilingOnward.negate())
                            .build();
                },
                search.anchoring(),
                Money.ZERO,
                search.high(),
                shape,
                search.limit());
        return DefaultSharesAtDeathCalculator.CapitalDividendFound.builder()
                .value(found.value())
                .convergence(found.convergence())
                .build();
    }

    /** The line 100 search's band: twice its noise, a line 100's heirs' amount within it of another's alike. */
    static WorkingMoney capitalDividendBand(Holding holding, WorkingMoney returnNoise) {
        return capitalDividendShape(holding, returnNoise).noise().times(2);
    }

    /** Inputs for a bounded line 100 search ({@link #searchCapitalDividendBounded}). */
    @Builder(toBuilder = true)
    record BoundedCapitalDividend(
            Optimum.Bounds ceilings,
            Function<Money, WorkingMoney> toHeirs,
            Optimum.Anchoring anchoring,
            WorkingMoney lossCarriedBackMargin) {

        BoundedCapitalDividend {
            Objects.requireNonNull(ceilings);
            Objects.requireNonNull(toHeirs);
            Objects.requireNonNull(anchoring);
            Objects.requireNonNull(lossCarriedBackMargin);
        }
    }

    /**
     * The line 100 the convention elects, where a cheap ceiling on the heirs' amount bounds it ({@link
     * Optimum#lowestBounded} on the negated amount): the best of {@code bounded.anchoring().anchors()} unless a line
     * 100 is proved to leave the heirs more by more than {@code bounded.anchoring().within()}, then the one leaving
     * the most to the cent; the heirs' {@code ceiling} the floor. The bounds' shape is the search's at twice its slope
     * (CapitalDividendsChosen.HeirsBounds). The heirs' amount, with the part carried back chosen by its margin
     * ({@code bounded.lossCarriedBackMargin()}, LossCarriedBackChosen), can jump by up to that margin between
     * neighbouring line 100s as the choice flips between the whole and a part proved better: its shape's noise takes
     * half of it, so two values a cent apart are bounded within it; the bounds read the whole carried back and have no
     * such jump.
     */
    static DefaultSharesAtDeathCalculator.CapitalDividendFound searchCapitalDividendBounded(
            Holding holding,
            WorkingMoney filingNoise,
            Money high,
            @Nullable Money ceiling,
            int limit,
            BoundedCapitalDividend bounded) {
        var boundShape = capitalDividendShape(holding, filingNoise).toBuilder()
                .floor(ceiling == null ? null : ceiling.toWorking().negate())
                .build();
        var shape = boundShape.toBuilder()
                .noise(boundShape.noise().plus(bounded.lossCarriedBackMargin().dividedBy(2)))
                .build();
        var found = Optimum.lowestBounded(
                bounded.ceilings(),
                x -> bounded.toHeirs().apply(x).negate(),
                bounded.anchoring(),
                Optimum.Range.builder().low(Money.ZERO).high(high).build(),
                Optimum.BoundedShapes.builder()
                        .value(shape)
                        .bound(boundShape.toBuilder()
                                .steepest(boundShape.steepest().multiply(BigDecimal.TWO))
                                .build())
                        .build(),
                limit);
        return DefaultSharesAtDeathCalculator.CapitalDividendFound.builder()
                .value(found.value())
                .convergence(found.convergence())
                .build();
    }

    static DefaultSharesAtDeathCalculator.CapitalDividendFound searchPipelineNote(
            DefaultSharesAtDeathCalculator.PipelineNoteSearchScope scope,
            Function<Money, DefaultSharesAtDeathCalculator.LevelledOutcome> evaluate) {
        var shape = Optimum.Shape.builder()
                .noise(scope.filingNoise())
                .steepest(BigDecimal.ONE)
                .stepJump(Money.of("0.02").toWorking())
                .tieOrder(Optimum.TieOrder.LARGEST_X)
                .build();
        Solved<Money> found;
        if (scope.levelled()) {
            var ceiling = scope.ceiling();
            var levelledShape = shape.toBuilder()
                    .floor(ceiling == null ? null : ceiling.toWorking().negate())
                    .build();
            found = Optimum.lowestLevelled(
                    x -> {
                        var outcome = evaluate.apply(x);
                        var ceilingOnward = outcome.ceilingOnward();
                        return Optimum.Levelled.builder()
                                .value(outcome.value().negate())
                                .level(outcome.level())
                                .tooth(outcome.tooth())
                                .floorOnward(ceilingOnward == null ? null : ceilingOnward.negate())
                                .build();
                    },
                    scope.low(),
                    scope.high(),
                    levelledShape,
                    scope.limit());
        } else {
            found = Optimum.highestToothed(
                    x -> {
                        var outcome = evaluate.apply(x);
                        return Optimum.Toothed.builder()
                                .value(outcome.value())
                                .tooth(outcome.tooth())
                                .build();
                    },
                    scope.low(),
                    scope.high(),
                    shape,
                    scope.limit());
        }
        return DefaultSharesAtDeathCalculator.CapitalDividendFound.builder()
                .value(found.value())
                .convergence(found.convergence())
                .build();
    }

    /**
     * The loss carried back's search's evaluations at most: run out (or its shape seen not to hold), the least it found,
     * its convergence how much lower the estate's outcome could still be (Solver.LOSS_CARRIED_BACK warns).
     */
    private static final int LOSS_CARRIED_BACK_LIMIT = 20_000;

    static Solved<Money> searchLossCarriedBack(
            Money excess, Optimum.Shape shape, Function<Money, WorkingMoney> outcomeTax) {
        return Optimum.lowest(outcomeTax, Money.ZERO, excess, shape, LOSS_CARRIED_BACK_LIMIT);
    }

    private static Optimum.Shape capitalDividendShape(Holding holding, WorkingMoney returnNoise) {
        Rate part = holding.getPayoutShare();
        int shared = (part.compareTo(Rate.ONE) < 0 ? 1 : 0)
                + holding.getFixedClaimShares().size();
        var shape = Optimum.Shape.builder()
                .noise(returnNoise.plus(PART_ROUNDING.times(shared)))
                .steepest(BigDecimal.ONE)
                .stepJump(Money.of("0.02").toWorking())
                .tieOrder(Optimum.TieOrder.LARGEST_X)
                .build();
        if (!holding.getFixedClaimShares().isEmpty() || !part.isPositive() || part.compareTo(Rate.ONE) >= 0) {
            return shape;
        }
        return shape.toBuilder()
                .steepest(shape.steepest().multiply(part.value()))
                .stepJump(shape.stepJump().times(part))
                .build();
    }

    private static Election<SharesAtDeathRequest> election(String formLine, Predicate<SharesAtDeathRequest> given) {
        return new Election<>() {
            @Override
            public String formLine() {
                return formLine;
            }

            @Override
            public boolean given(SharesAtDeathRequest request) {
                return given.test(request);
            }
        };
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return pure.tablesUsed(year);
    }
}
