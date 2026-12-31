package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jagsits.financial.common.CarryBackWindow;
import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.Election;
import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.LossesCarriedBack;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.OptimizingCalculator;
import com.jagsits.financial.common.Policy;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.Choice;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.FixedPoint;
import com.jagsits.financial.common.solver.Solved;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.common.solver.Threshold;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import java.math.RoundingMode;
import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The calculator the endpoint, the MCP tool, the passive income planner, shares at death and the projection use: each
 * election the request leaves out chosen by the policy it names ({@link CorporateTaxRequest#getPolicy}), then the pure
 * calculator ({@link DefaultCorporateTaxCalculator}) given them all (docs/architecture.md). A request giving every
 * election is one pure call; the response names each election chosen and the policy that chose it.
 */
@RequiredArgsConstructor
final class ElectingCorporateTaxCalculator implements CorporateTaxCalculator {

    /** s. 20(12): "any amount that the taxpayer claims that does not exceed the non-business-income tax paid". */
    static final String FOREIGN_TAX_DEDUCTION = "T2 Schedule 1 line 407";

    /** s. 126(1)(a): "such part of any non-business-income tax paid ... as the taxpayer may claim". */
    static final String FOREIGN_TAX_CREDIT = "T2 line 632";

    /** s. 84(2)(a): "the amount or value of the funds or property distributed". */
    static final String PAYOUT = "ITA s. 84(2)(a)";

    /** s. 111(1)(b): "such portion as the taxpayer may claim" of its net capital losses, in full. */
    static final String CAPITAL_LOSSES = "T2 Schedule 4 line 225";

    /** s. 110.1(1): "such of the following amounts as the corporation claims". */
    static final String DONATIONS = "T2 Schedule 2 line 260";

    /** s. 111(1)(a): "such portion as the taxpayer may claim" of its non-capital losses. */
    static final String NON_CAPITAL_LOSSES = "T2 Schedule 4 line 130";

    /** s. 88(1)(d): "such portion ... as is designated by the parent ... in its return". */
    static final String BUMP = "ITA s. 88(1)(d)";

    /** s. 83(2): "elects in prescribed manner" on the full amount of the wind-up's capital dividend. */
    static final String CAPITAL_DIVIDEND = "T2054 line 100";

    /** s. 184(3): "the corporation elects in prescribed manner" the wind-up's capital dividend's excess separate. */
    static final String SEPARATE_DIVIDEND = "ITA s. 184(3)";

    /** s. 89(14): "designates a portion of a dividend" eligible, the wind-up's part of Schedule 55 line 150. */
    static final String ELIGIBLE_DESIGNATION = "ITA s. 89(14)";

    /** s. 88(1.1)(f), (1.2)(d): "where the parent so elects in its return" its losses its preceding year's. */
    static final String LOSSES_TO_PRECEDING_YEAR = "ITA s. 88(1.1)(f) and (1.2)(d)";

    /** s. 125(3): the associated group's agreement assigning each member a percentage of the business limit. */
    static final String BUSINESS_LIMIT_SHARE = "T2 Schedule 23 column 5";

    /** s. 157(1.1): "a small-CCPC may" pay by quarters. */
    static final String INSTALMENT_FREQUENCY = "ITA s. 157(1.1)";

    /** s. 157(1)(a), (1.1)(a): "either (i) ... (ii) ... or (iii)". */
    static final String INSTALMENT_OPTION = "ITA s. 157(1)(a)";

    /** s. 111(1)(b): Schedule 4 Part 2 lines 951 to 953, net capital loss carried back to each of the 3 years before. */
    static final String CARRY_BACK_FIRST = "T2 Schedule 4 line 951";

    static final String CARRY_BACK_SECOND = "T2 Schedule 4 line 952";
    static final String CARRY_BACK_THIRD = "T2 Schedule 4 line 953";

    /** s. 111(1)(a): Schedule 4 Part 1 lines 901 to 903, non-capital loss carried back to each of the 3 years before. */
    static final String NON_CAPITAL_CARRY_BACK_FIRST = "T2 Schedule 4 line 901";

    static final String NON_CAPITAL_CARRY_BACK_SECOND = "T2 Schedule 4 line 902";
    static final String NON_CAPITAL_CARRY_BACK_THIRD = "T2 Schedule 4 line 903";

    private static final int ROUNDS = 100;

    /**
     * A wind-up's payout that is all the corporation has where the dividend refund, at the whole dollar, leaves
     * several, ranked: one keeping the capital dividend elected whole first (s. 83(2): a valid election never cut below
     * what's elected, or refused, for a refund dollar's rounding; the owner's convention, 2026-11-30); then, as {@link
     * CorporateTaxPolicy.WindUpPayout#MOST_TO_HOLDERS} has it (the owner's, 2026-11-18), the most dollars more tried
     * that are kept, then the largest.
     */
    @Builder
    record PayoutFound(Money payout, boolean capitalDividendWhole, int dollarsMore) {

        static final Comparator<PayoutFound> PREFERRED = Comparator.comparing(PayoutFound::capitalDividendWhole)
                .thenComparingInt(PayoutFound::dollarsMore)
                .thenComparing(PayoutFound::payout);
    }

    /** The dollars more each payout is tried at, one at a time: no year's refund lines step it further. */
    static final int LARGER_TRIED = 3;

    /** Each corporation's s. 20(12) deduction, where it has foreign tax it may deduct. */
    static final Election<CorporateTaxRequest> FOREIGN_TAX_DEDUCTIONS =
            election(FOREIGN_TAX_DEDUCTION, r -> deducting(r).isEmpty());

    /** Each corporation's federal foreign tax credit claimed, where it paid foreign tax. */
    static final Election<CorporateTaxRequest> FOREIGN_TAX_CREDITS =
            election(FOREIGN_TAX_CREDIT, r -> crediting(r).isEmpty());

    /** Each wind-up's s. 88(1)(d) designation on a subsidiary's property distributed to it, where it can be bumped. */
    static final Election<CorporateTaxRequest> BUMPS =
            election(BUMP, r -> unbumped(r).isEmpty() && unbumpedShares(r).isEmpty());

    /** Whether every wind-up that pays a deemed dividend has the field {@code given} reads. */
    private static boolean given(CorporateTaxRequest request, Predicate<WindUpYear> given) {
        var all = request.getCorporations();
        boolean anyWindUp = false;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).findWindUp().isPresent()) {
                anyWindUp = true;
                break;
            }
        }
        if (!anyWindUp) {
            return true;
        }
        var left = unsplit(request);
        for (int i = 0; i < left.size(); i++) {
            if (!given.test(CorporateTaxYear.get(all, left.get(i)).getWindUp())) {
                return false;
            }
        }
        return true;
    }

    /** Each wind-up's capital dividend (s. 83(2)), where it pays a deemed dividend. */
    static final Election<CorporateTaxRequest> CAPITAL_DIVIDENDS =
            election(CAPITAL_DIVIDEND, r -> given(r, WindUpYear::capitalDividendGiven));

    /** Each wind-up's s. 184(3) election, where it pays a deemed dividend. */
    static final Election<CorporateTaxRequest> SEPARATE_DIVIDENDS =
            election(SEPARATE_DIVIDEND, r -> given(r, WindUpYear::separateDividendGiven));

    /** Each wind-up's eligible designation (s. 89(14)), where it pays a deemed dividend. */
    static final Election<CorporateTaxRequest> ELIGIBLE_DESIGNATIONS =
            election(ELIGIBLE_DESIGNATION, r -> given(r, WindUpYear::eligibleDividendGiven));

    /** Each corporation's loss and gift claims, where it has losses or gifts to claim. */
    static final Election<CorporateTaxRequest> CLAIMS = election(
            "T2 Schedule 4 lines 225 and 130, Schedule 2 line 260",
            r -> claiming(r).isEmpty());

    /**
     * Each corporation's instalment frequency and options, federal and the province's: they move nothing the other
     * elections read (what a wind-up has reads the tax less the tax paid, not the instalments), so they're chosen after.
     */
    static final Election<CorporateTaxRequest> INSTALMENTS = election(
            "ITA s. 157(1), (1.1) and the province's Act",
            r -> r.getCorporations().stream().allMatch(ElectingCorporateTaxCalculator::instalmentsElected));

    /** Each wind-up's payout, but those distributing to their parent on the winding-up (their payout is fixed). */
    static final Election<CorporateTaxRequest> PAYOUTS =
            election(PAYOUT, r -> chosen(r).isEmpty());

    /**
     * Each corporation's loss carry-back (Schedule 4 lines 901 to 903 and 951 to 953), where {@code precedingYears} is
     * given and the corporation filed in at least one preceding year.
     */
    static final Election<CorporateTaxRequest> CARRY_BACK = election(
            "T2 Schedule 4 lines 901 to 903 and 951 to 953",
            r -> carryingBack(r).isEmpty());

    /** Every election the pure calculator takes. */
    static final List<Election<CorporateTaxRequest>> ELECTIONS = List.of(
            CLAIMS,
            FOREIGN_TAX_CREDITS,
            BUMPS,
            CAPITAL_DIVIDENDS,
            ELIGIBLE_DESIGNATIONS,
            SEPARATE_DIVIDENDS,
            FOREIGN_TAX_DEDUCTIONS,
            PAYOUTS,
            CARRY_BACK,
            INSTALMENTS);

    /** Bounded shared cache sizes for zero-payout wind-ups and zero-payout CDA/GRIP rooms (docs/architecture.md). */
    private static final int WIND_UP_CACHE_SIZE = 1_024;

    private final DefaultCorporateTaxCalculator pure;

    private final Cache<CorporateTaxRequest, WindingUp.Unpaid> unpaidCache =
            Caffeine.newBuilder().maximumSize(WIND_UP_CACHE_SIZE).build();

    private final Cache<CorporateTaxRequest, Map<CorporationId, WindingUpRooms>> roomsAtZeroCache =
            Caffeine.newBuilder().maximumSize(WIND_UP_CACHE_SIZE).build();

    /**
     * The elections nested innermost first: each payout tried has the s. 20(12) deductions chosen again for it, since
     * the deduction moves the tax and so what a wind-up has; each deduction tried the wind-ups' splits, since the split
     * moves the refund; each split the bumps, since a bump moves the parent's gain and so its accounts; each bump the
     * foreign tax credits and the claims, since a subsidiary's credit and claims move its tax and so what it
     * distributes; and each credit the claims, whose rooms it doesn't move but whose taxable income it reads.
     */
    @Override
    public OptimizingCalculator.Optimized<CorporateTaxRequest, CorporateTaxResponse> optimized(
            CorporateTaxRequest request) {
        return optimized(request, Set.of());
    }

    @Override
    public CorporateTaxResponse tried(CorporateTaxRequest request, Set<CorporationId> tried) {
        return optimized(request, tried).result();
    }

    private OptimizingCalculator.Optimized<CorporateTaxRequest, CorporateTaxResponse> optimized(
            CorporateTaxRequest request, Set<CorporationId> tried) {
        refuseBefore(request);
        var given = deductionsAtTheDollar(request);
        var stated = pure.largestIncomeFirst(given);
        return switch (given.getPolicy().getBusinessLimitAgreement()) {
            case LEAST_TAX -> leastTax(given, stated, tried);
            case LARGEST_INCOME_FIRST -> optimized(given, stated, tried);
        };
    }

    /**
     * {@code LEAST_TAX}: {@code LARGEST_INCOME_FIRST}'s agreement ({@code stated}), each group whose construction
     * differs from it ({@link LeastTaxAgreement}, which differs only where its figure saves strictly more) taking the
     * construction where the request's net tax as filed, every other election chosen for it, is strictly less too. Its
     * figure reads each member's business income as small business income up to its limits, where a member's taxable
     * income (line 405) can cap it lower: there the construction could save less than the old rule, so it is kept only
     * on the tax as filed. The net tax is every corporation's in the request; where several groups' agreements differ,
     * each is tried in turn, those before it as settled (kept or not). A run more for each such group; none where the
     * agreements agree.
     */
    private OptimizingCalculator.Optimized<CorporateTaxRequest, CorporateTaxResponse> leastTax(
            CorporateTaxRequest given, Map<CorporationId, Rate> stated, Set<CorporationId> tried) {
        var least = pure.leastTax(given);
        var shares = new LinkedHashMap<>(stated);
        var filed = optimized(given, shares, tried);
        for (var group :
                AssociatedMembers.of(given.getYear(), given.getCorporations()).values()) {
            if (!group.unagreed() || sameAgreement(group, least, shares)) {
                continue;
            }
            var other = new LinkedHashMap<>(shares);
            group.members().forEach(c -> other.put(c.getId(), getRequired(least, c.getId())));
            var otherFiled = optimized(given, other, tried);
            if (otherFiled.result().netTax().isLessThan(filed.result().netTax())) {
                shares = other;
                filed = otherFiled;
            }
        }
        return filed;
    }

    private static boolean sameAgreement(
            AssociatedMembers group, Map<CorporationId, Rate> one, Map<CorporationId, Rate> other) {
        return group.members().stream()
                .allMatch(c -> getRequired(one, c.getId()).compareTo(getRequired(other, c.getId())) == 0);
    }

    /** The elections chosen for the request with the business limit's agreement {@code shares} filed. */
    private OptimizingCalculator.Optimized<CorporateTaxRequest, CorporateTaxResponse> optimized(
            CorporateTaxRequest given, Map<CorporationId, Rate> shares, Set<CorporationId> tried) {
        var agreed = agreeing(given, shares);
        var run = new Run(agreed);
        var optimized = new OptimizingCalculator<CorporateTaxRequest, CorporateTaxResponse>(
                        run::worked,
                        run::workedSearch,
                        List.of(
                                OptimizingCalculator.Step.of(CLAIMS, run.mostTheYearCanUse()),
                                OptimizingCalculator.Step.of(FOREIGN_TAX_CREDITS, run.mostTheTaxCanUse()),
                                OptimizingCalculator.Step.of(BUMPS, run.inFull()),
                                OptimizingCalculator.Step.of(CAPITAL_DIVIDENDS, run.upToTheAccount()),
                                OptimizingCalculator.Step.of(ELIGIBLE_DESIGNATIONS, run.upToThePool()),
                                OptimizingCalculator.Step.of(SEPARATE_DIVIDENDS, run.notElectedSeparate()),
                                OptimizingCalculator.Step.of(FOREIGN_TAX_DEDUCTIONS, run.creditFirst()),
                                OptimizingCalculator.Step.of(PAYOUTS, run.mostToHolders()),
                                OptimizingCalculator.Step.of(CARRY_BACK, run.mostTaxADollarFirst())),
                        List.of(OptimizingCalculator.After.of(INSTALMENTS, run::instalmentsHeld, run.instalments())))
                .calculate(lossesToPrecedingYear(agreed));
        var response = optimized.result();
        var missing = DefaultCorporateTaxCalculator.missing(optimized.request().request(), response);
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Elections left unchosen: " + missing);
        }
        // Only what the request gave is refused; a payout chosen that the rounds didn't settle is warned of.
        var refused = pure.refused(given, optimized.request().request(), response, tried);
        if (!refused.isEmpty()) {
            throw new InvalidRequestException(refused);
        }
        return optimized.toBuilder()
                .result(agreementMade(
                        run.reported(agreed, optimized.request().request(), response), shares, given.getPolicy()))
                .build();
    }

    @Override
    public CorporateTaxResponse calculate(Elected<CorporateTaxRequest> request) {
        var given = deductionsAtTheDollar(request.request());
        refuseBefore(given);
        var session = given.getPrecedingYears().isEmpty()
                ? null
                : new PrecedingYears.Session(given, this::calculate, pure::lawInclusionRate);
        var response = pure.worked(CorporateTaxCalculator.elected(given), session, unpaidCache.asMap());
        var refused = new ArrayList<>(DefaultCorporateTaxCalculator.missing(given, response));
        refused.addAll(withoutPayableSteps(given, response, pure.refused(given, given, response, Set.of()), session));
        if (!refused.isEmpty()) {
            throw new InvalidRequestException(refused);
        }
        return response;
    }

    /**
     * Drops a {@code fundsDistributed} error where the payout leaves cash undistributed only because one cent more
     * crosses a whole-dollar tax line and leaves the corporation short ({@code CorporationsStatute}: no cent payout has
     * zero undistributed, so the highest payable cent is all the corporation can distribute).
     */
    private List<ValidationError> withoutPayableSteps(
            CorporateTaxRequest given,
            CorporateTaxResponse response,
            List<ValidationError> refused,
            PrecedingYears.@Nullable Session session) {
        if (refused.isEmpty()) {
            return refused;
        }
        var kept = new ArrayList<ValidationError>(refused.size());
        var all = given.getCorporations();
        Map<CorporationId, Money> undistributed = null;
        for (var error : refused) {
            if (!error.field().startsWith("corporations[") || !error.field().endsWith("].windUp.fundsDistributed")) {
                kept.add(error);
                continue;
            }
            int open = error.field().indexOf('[');
            int close = error.field().indexOf(']');
            int index = Integer.parseInt(error.field().substring(open + 1, close));
            var c = all.get(index);
            if (undistributed == null) {
                undistributed = DefaultCorporateTaxCalculator.undistributed(given, response);
            }
            Money left = undistributed.getOrDefault(c.getId(), Money.ZERO);
            if (!left.isPositive()) {
                kept.add(error);
                continue;
            }
            var windUp = c.getWindUp();
            Money payout = windUp.findFundsDistributed().orElseThrow();
            var baseTax = getRequired(response.corporations(), c.getId());
            boolean eligibleAll = windUp.findEligibleDividendDesignated().isPresent()
                    && baseTax.getWindUp().nonEligibleDividend().isZero()
                    && !payout.isLessThan(baseTax.getWindUp().paidUpCapitalReturned());
            var step = new PayableStep(given, c.getId(), baseTax, payout, left, session);
            if (!step.isStep(false) && !(eligibleAll && step.isStep(true))) {
                kept.add(error);
            }
        }
        return kept;
    }

    @RequiredArgsConstructor
    private final class PayableStep {
        private final CorporateTaxRequest given;
        private final CorporationId id;
        private final CorporateTax baseTax;
        private final Money payout;
        private final Money left;
        private final PrecedingYears.@Nullable Session session;

        boolean isStep(boolean growEligible) {
            var plusCent =
                    withFundsDistributed(given, id, payout.plus(Money.CENT), growEligible ? Money.CENT : Money.ZERO);
            if (!CorporateTaxCalculator.notGiven(plusCent).isEmpty()) {
                return false;
            }
            var plusResponse = pure.worked(CorporateTaxCalculator.elected(plusCent), session);
            Money leftPlus = DefaultCorporateTaxCalculator.undistributed(plusCent, plusResponse)
                    .getOrDefault(id, Money.ZERO);
            if (!leftPlus.isNegative() || !taxSteppedUp(baseTax, getRequired(plusResponse.corporations(), id))) {
                return false;
            }
            var atFull = withFundsDistributed(given, id, payout.plus(left), growEligible ? left : Money.ZERO);
            if (!CorporateTaxCalculator.notGiven(atFull).isEmpty()) {
                return false;
            }
            Money leftFull = DefaultCorporateTaxCalculator.undistributed(
                            atFull, pure.worked(CorporateTaxCalculator.elected(atFull), session))
                    .getOrDefault(id, Money.ZERO);
            return leftFull.isNegative();
        }
    }

    private static CorporateTaxRequest withFundsDistributed(
            CorporateTaxRequest request, CorporationId id, Money payout, Money extraEligible) {
        return request.withCorporations(request.getCorporations().stream()
                .map(corp -> {
                    if (!corp.getId().equals(id)) {
                        return corp;
                    }
                    var windUp = corp.getWindUp().withFundsDistributed(payout);
                    if (extraEligible.isPositive()) {
                        windUp = windUp.withEligibleDividendDesignated(windUp.findEligibleDividendDesignated()
                                .orElseThrow()
                                .plus(extraEligible));
                    }
                    return corp.withWindUp(windUp);
                })
                .toList());
    }

    /** Whether tax before dividend refund increased from {@code base} to {@code next} (a whole-dollar tax step). */
    private static boolean taxSteppedUp(CorporateTax base, CorporateTax next) {
        Money baseTax = base.netTax().plus(base.dividendRefund().total());
        Money nextTax = next.netTax().plus(next.dividendRefund().total());
        return nextTax.isGreaterThan(baseTax);
    }

    /** What's refused before any election is chosen: the wind-ups' parents and the bumps past their limit. */
    private static void refuseBefore(CorporateTaxRequest request) {
        var refused = new ArrayList<>(ParentsOfTheWindUps.refused(request));
        refused.addAll(WindingUp.bumpsPastTheirLimit(request));
        if (!refused.isEmpty()) {
            throw new InvalidRequestException(refused);
        }
    }

    /**
     * Each member of an associated group none of whose members gives its percentage of the business limit, with the
     * agreement its policy ({@link CorporateTaxPolicy.BusinessLimitAgreement}) files for it: the business limit's
     * allocation, chosen first, reads only the request (each member's business income, the group's grinds and the
     * rates), so no other election moves it.
     */
    private static CorporateTaxRequest agreeing(CorporateTaxRequest request, Map<CorporationId, Rate> shares) {
        if (shares.isEmpty()) {
            return request;
        }
        return request.withCorporations(request.getCorporations().stream()
                .map(c -> shares.containsKey(c.getId()) ? c.withBusinessLimitShare(getRequired(shares, c.getId())) : c)
                .toList());
    }

    /** The agreement's percentage named first in each member's elections. */
    private static CorporateTaxResponse agreementMade(
            CorporateTaxResponse response, Map<CorporationId, Rate> shares, CorporateTaxPolicy policy) {
        if (shares.isEmpty()) {
            return response;
        }
        var taxes = new LinkedHashMap<>(response.corporations());
        shares.forEach((id, share) -> {
            var tax = getRequired(taxes, id);
            var elections = new ArrayList<ElectionMade>();
            elections.add(ElectionMade.builder()
                    .election(BUSINESS_LIMIT_SHARE)
                    .option(share.value().stripTrailingZeros().toPlainString())
                    .policy(policy.getBusinessLimitAgreement().name())
                    .build());
            elections.addAll(tax.elections());
            taxes.put(id, tax.withElections(elections));
        });
        return response.withCorporations(taxes);
    }

    private static Election<CorporateTaxRequest> election(String formLine, Predicate<CorporateTaxRequest> given) {
        return new Election<>() {
            @Override
            public String formLine() {
                return formLine;
            }

            @Override
            public boolean given(CorporateTaxRequest request) {
                return given.test(request);
            }
        };
    }

    /**
     * Each s. 88(1.1)(f) and (1.2)(d) election left out where it can arise, as the policy has it
     * ({@link CorporateTaxPolicy.LossesToPrecedingYear#ELECTED}, the only policy): it moves only the year the losses
     * passed are the parent's for, which nothing in the year reads, so it's chosen before the rest.
     */
    private static CorporateTaxRequest lossesToPrecedingYear(CorporateTaxRequest request) {
        return request.withCorporations(request.getCorporations().stream()
                .map(c -> c.withSubsidiaryDistributions(c.getSubsidiaryDistributions().stream()
                        .map(d -> unelected(c, d, request.getYear()) ? d.withLossesToPrecedingYear(true) : d)
                        .toList()))
                .toList());
    }

    /** Whether the entry leaves out s. 88(1.1)(f) and (1.2)(d)'s election where it can arise. */
    private static boolean unelected(CorporateTaxYear c, SubsidiaryPropertyDistributed d, Year year) {
        return d.findLossesToPrecedingYear().isEmpty() && d.lossesToPrecedingYearArise(c.taxYear(year));
    }

    /**
     * Line 407 is a dollar line, so a deduction given with cents is taken at the dollar (docs/api.md), as a request read
     * from JSON already has it.
     */
    private static CorporateTaxRequest deductionsAtTheDollar(CorporateTaxRequest request) {
        return request.withCorporations(request.getCorporations().stream()
                .map(c -> c.getClaims()
                        .findForeignNonBusinessIncomeTaxDeducted()
                        .map(claim -> c.withClaims(
                                c.getClaims().withForeignNonBusinessIncomeTaxDeducted(claim.roundedToDollar())))
                        .orElse(c))
                .toList());
    }

    /** The bumpable subsidiaries whose designation the request leaves out. */
    private static List<WindingUpSubsidiaryOf> unbumped(CorporateTaxRequest request) {
        List<WindingUpSubsidiaryOf> left = null;
        for (var c : ParentsOfTheWindUps.withListedHoldings(request.getCorporations())) {
            var windUp = c.findWindUp().orElse(null);
            if (windUp == null) {
                continue;
            }
            var subsidiaries = windUp.getSubsidiaries();
            for (int k = 0; k < subsidiaries.size(); k++) {
                var subsidiary = subsidiaries.get(k);
                if (WindingUp.bumpable(subsidiary)
                        && subsidiary.findBumpDesignated().isEmpty()) {
                    if (left == null) {
                        left = new ArrayList<>();
                    }
                    left.add(WindingUpSubsidiaryOf.builder()
                            .parent(c.getId())
                            .subsidiary(k)
                            .build());
                }
            }
        }
        return left == null ? List.of() : left;
    }

    /** The shares distributed in kind whose parent's s. 88(1)(d) designation the request leaves out, where it can bump. */
    private static List<WindingUpDistributionOf> unbumpedShares(CorporateTaxRequest request) {
        List<WindingUpDistributionOf> left = null;
        var corporations = request.getCorporations();
        for (int i = 0; i < corporations.size(); i++) {
            var c = corporations.get(i);
            var windUp = c.findWindUp().orElse(null);
            if (windUp == null) {
                continue;
            }
            var distributed = windUp.getSharesDistributed();
            for (int k = 0; k < distributed.size(); k++) {
                var d = distributed.get(k);
                if (WindingUp.bumpable(windUp, d) && d.findBumpDesignated().isEmpty()) {
                    if (left == null) {
                        left = new ArrayList<>();
                    }
                    left.add(WindingUpDistributionOf.builder()
                            .corporation(c.getId())
                            .distribution(k)
                            .build());
                }
            }
        }
        return left == null ? List.of() : left;
    }

    private static CorporateTaxRequest bumpingShares(
            CorporateTaxRequest request, Map<WindingUpDistributionOf, Money> bumps) {
        return request.withCorporations(request.getCorporations().stream()
                .map(c -> c.findWindUp()
                        .map(windUp -> {
                            var distributed = new ArrayList<>(windUp.getSharesDistributed());
                            for (int k = 0; k < distributed.size(); k++) {
                                var bump = bumps.get(WindingUpDistributionOf.builder()
                                        .corporation(c.getId())
                                        .distribution(k)
                                        .build());
                                if (bump != null) {
                                    distributed.set(k, distributed.get(k).withBumpDesignated(bump));
                                }
                            }
                            return c.withWindUp(windUp.withSharesDistributed(distributed));
                        })
                        .orElse(c))
                .toList());
    }

    private static CorporateTaxRequest bumping(CorporateTaxRequest request, Map<WindingUpSubsidiaryOf, Money> bumps) {
        return request.withCorporations(request.getCorporations().stream()
                .map(c -> c.findWindUp()
                        .map(windUp -> {
                            var subsidiaries = new ArrayList<>(windUp.getSubsidiaries());
                            for (int k = 0; k < subsidiaries.size(); k++) {
                                var bump = bumps.get(WindingUpSubsidiaryOf.builder()
                                        .parent(c.getId())
                                        .subsidiary(k)
                                        .build());
                                if (bump != null) {
                                    subsidiaries.set(k, subsidiaries.get(k).withBumpDesignated(bump));
                                }
                            }
                            return c.withWindUp(windUp.withSubsidiaries(subsidiaries));
                        })
                        .orElse(c))
                .toList());
    }

    private static boolean instalmentsElected(CorporateTaxYear c) {
        return c.findInstalments().isPresent()
                && c.findInstalmentOption().isPresent()
                && c.findProvincialInstalments()
                        .flatMap(ProvincialInstalments::findInstalmentOption)
                        .isPresent();
    }

    /** The corporations whose s. 20(12) deduction the request leaves out where they have foreign tax to deduct. */
    private static List<CorporationId> deducting(CorporateTaxRequest request) {
        var corporations = request.getCorporations();
        List<CorporationId> ids = null;
        for (int i = 0; i < corporations.size(); i++) {
            var c = corporations.get(i);
            if (c.getClaims().findForeignNonBusinessIncomeTaxDeducted().isEmpty()
                    && c.foreignTaxDeductible().isPositive()) {
                if (ids == null) {
                    ids = new ArrayList<>();
                }
                ids.add(c.getId());
            }
        }
        return ids == null ? List.of() : ids;
    }

    private static CorporateTaxRequest deducting(CorporateTaxRequest request, Map<CorporationId, Money> deductions) {
        return request.withCorporations(request.getCorporations().stream()
                .map(c -> deductions.containsKey(c.getId())
                        ? c.withClaims(c.getClaims()
                                .withForeignNonBusinessIncomeTaxDeducted(getRequired(deductions, c.getId())))
                        : c)
                .toList());
    }

    /** T2 page 8: amount K less every deduction of amount M but line 632 (those not modelled nil), nil at least. */
    static Money roomFor(FederalPartI federal) {
        return federal.basicTax()
                .plus(federal.personalServicesTax())
                .plus(federal.refundableInvestmentTax())
                .minus(federal.abatement())
                .minus(federal.smallBusinessDeduction())
                .minus(federal.generalTaxReduction())
                .atLeastZero();
    }

    /** The corporations whose line 632 the request leaves out where they paid foreign tax. */
    private static List<CorporationId> crediting(CorporateTaxRequest request) {
        var corporations = request.getCorporations();
        List<CorporationId> ids = null;
        for (int i = 0; i < corporations.size(); i++) {
            var c = corporations.get(i);
            if (c.getClaims().findForeignTaxCredit().isEmpty()
                    && c.getInvestmentIncome().getForeignNonBusinessTaxPaid().isPositive()) {
                if (ids == null) {
                    ids = new ArrayList<>();
                }
                ids.add(c.getId());
            }
        }
        return ids == null ? List.of() : ids;
    }

    private static CorporateTaxRequest crediting(
            CorporateTaxRequest request, List<CorporationId> ids, Function<CorporateTaxYear, Money> credit) {
        return request.withCorporations(request.getCorporations().stream()
                .map(c ->
                        ids.contains(c.getId()) ? c.withClaims(c.getClaims().withForeignTaxCredit(credit.apply(c))) : c)
                .toList());
    }

    /** Which of a corporation's claims the request leaves out where it has something to claim. */
    @Builder(toBuilder = true)
    private record Unclaimed(boolean capitalLosses, boolean donations, boolean nonCapitalLosses) {

        static Unclaimed of(CorporateTaxYear c, Year year) {
            var claims = c.getClaims();
            var opening = c.openingWithLossesCarriedBack();
            // s. 88(1.1), (1.2): a subsidiary's losses passed in the year, deductible in it where its winding-up
            // commenced before the year began.
            boolean passed = false;
            var distributions = c.getSubsidiaryDistributions();
            if (!distributions.isEmpty()) {
                var taxYear = c.taxYear(year);
                for (var d : distributions) {
                    if (d.lossesToPrecedingYearArise(taxYear)) {
                        passed = true;
                        break;
                    }
                }
            }
            boolean capitalLosses = claims.findCapitalLosses().isEmpty()
                    && (passed || anyPositive(opening.getNetCapitalLosses().values()) || hasWoundUpCapital(opening));
            boolean donations = claims.findDonations().isEmpty()
                    && (c.getDonations().isPositive()
                            || anyPositive(opening.getDonations().values()));
            boolean nonCapitalLosses = claims.findNonCapitalLosses().isEmpty()
                    && (passed
                            || opening.getNonCapitalLosses().isPositive()
                            || anyPositive(opening.getNonCapitalLossesByYear().values())
                            || hasWoundUpNonCapital(opening));
            return Unclaimed.builder()
                    .capitalLosses(capitalLosses)
                    .donations(donations)
                    .nonCapitalLosses(nonCapitalLosses)
                    .build();
        }

        private static boolean anyPositive(Collection<Money> amounts) {
            for (var amount : amounts) {
                if (amount.isPositive()) {
                    return true;
                }
            }
            return false;
        }

        private static boolean hasWoundUpCapital(Opening opening) {
            for (var s : opening.getWoundUpSubsidiaries()) {
                if (anyPositive(s.getNetCapitalLosses().values())) {
                    return true;
                }
            }
            return false;
        }

        private static boolean hasWoundUpNonCapital(Opening opening) {
            for (var s : opening.getWoundUpSubsidiaries()) {
                if (anyPositive(s.getNonCapitalLosses().values())) {
                    return true;
                }
            }
            return false;
        }

        boolean any() {
            return capitalLosses || donations || nonCapitalLosses;
        }
    }

    /** The corporations with a claim the request leaves out where they have losses or gifts to claim. */
    private static List<CorporationId> claiming(CorporateTaxRequest request) {
        var corporations = request.getCorporations();
        var year = request.getYear();
        List<CorporationId> ids = null;
        for (int i = 0; i < corporations.size(); i++) {
            var c = corporations.get(i);
            if (Unclaimed.of(c, year).any()) {
                if (ids == null) {
                    ids = new ArrayList<>();
                }
                ids.add(c.getId());
            }
        }
        return ids == null ? List.of() : ids;
    }

    /**
     * The wind-ups paying out whose capital dividend or eligible designation the request leaves out, subsidiaries before
     * their parents: every one but those whose payout is given and pays no deemed dividend.
     */
    private static List<CorporationId> unsplit(CorporateTaxRequest request) {
        var all = request.getCorporations();
        var paying = WindingUp.paying(all);
        if (paying.isEmpty()) {
            return List.of();
        }
        var result = new ArrayList<CorporationId>(paying.size());
        for (var id : paying) {
            var windUp = CorporateTaxYear.get(all, id).getWindUp();
            if ((windUp.findCapitalDividendElected().isEmpty()
                            || windUp.findEligibleDividendDesignated().isEmpty()
                            || windUp.findSeparateDividend().isEmpty())
                    && windUp.findFundsDistributed()
                            .map(paid -> WindingUp.deemedDividend(windUp, paid).isPositive())
                            .orElse(true)) {
                result.add(id);
            }
        }
        return result;
    }

    /** The wind-ups below {@code id}'s, through every subsidiary winding up with it. */
    private static List<CorporationId> below(List<CorporateTaxYear> all, CorporationId id) {
        var below = new ArrayList<CorporationId>();
        CorporateTaxYear.get(all, id)
                .findWindUp()
                .ifPresent(windUp -> windUp.getSubsidiaries().forEach(subsidiary -> {
                    below.add(subsidiary.getCorporationId());
                    below.addAll(below(all, subsidiary.getCorporationId()));
                }));
        return below;
    }

    /**
     * The split of a deemed dividend left out, by the rules: the capital dividend {@link CorporateTaxPolicy.CapitalDividend#UP_TO_THE_ACCOUNT}, the
     * eligible designation {@link CorporateTaxPolicy.EligibleDesignation#UP_TO_THE_POOL} of what the capital dividend leaves, and no s. 184(3) election
     * ({@link CorporateTaxPolicy.SeparateDividend#NOT_ELECTED}, the only policy); at nil with no rooms. What the request
     * gives is kept.
     */
    private static WindUpYear split(WindUpYear windUp, @Nullable WindingUpRooms rooms, Money deemed) {
        Money capital = windUp.findCapitalDividendElected()
                .orElseGet(() -> rooms == null ? Money.ZERO : deemed.min(rooms.capitalDividendAccount()));
        Money eligible = windUp.findEligibleDividendDesignated()
                .orElseGet(() -> rooms == null
                        ? Money.ZERO
                        : deemed.minus(deemed.min(capital)).min(rooms.generalRateIncomePool()));
        return windUp.withCapitalDividendElected(capital)
                .withEligibleDividendDesignated(eligible)
                .withSeparateDividend(windUp.findSeparateDividend().orElse(false));
    }

    private static CorporateTaxRequest splitting(
            CorporateTaxRequest request, List<CorporationId> ids, @Nullable Map<CorporationId, WindingUpRooms> rooms) {
        return request.withCorporations(request.getCorporations().stream()
                .map(c -> {
                    if (!ids.contains(c.getId())) {
                        return c;
                    }
                    var room = rooms == null ? null : getRequired(rooms, c.getId());
                    return c.withWindUp(split(c.getWindUp(), room, room == null ? Money.ZERO : room.deemedDividend()));
                })
                .toList());
    }

    /** The wind-ups whose payout the request leaves out, subsidiaries before their parents. */
    private static List<CorporationId> chosen(CorporateTaxRequest request) {
        var all = request.getCorporations();
        var paying = WindingUp.paying(all);
        if (paying.isEmpty()) {
            return List.of();
        }
        List<CorporationId> ids = null;
        for (int i = 0; i < paying.size(); i++) {
            var id = paying.get(i);
            if (CorporateTaxYear.get(all, id).getWindUp().findFundsDistributed().isEmpty()) {
                if (ids == null) {
                    ids = new ArrayList<>();
                }
                ids.add(id);
            }
        }
        return ids == null ? List.of() : ids;
    }

    private static CorporateTaxRequest paying(CorporateTaxRequest request, Map<CorporationId, Money> payouts) {
        return request.withCorporations(request.getCorporations().stream()
                .map(c -> payouts.containsKey(c.getId())
                        ? c.withWindUp(c.getWindUp().withFundsDistributed(getRequired(payouts, c.getId())))
                        : c)
                .toList());
    }

    /**
     * The corporations in {@code request} that filed in at least one preceding year and leave a loss carry-back (lines
     * 901 to 903, or 951 to 953) out, ordered with subsidiaries before their parents so each subsidiary's carry-back
     * refund joins its payout before its parent's loss is read.
     */
    private static List<CorporationId> carryingBack(CorporateTaxRequest request) {
        if (request.getPrecedingYears().isEmpty()) {
            return List.of();
        }
        var filed = new HashSet<CorporationId>();
        request.getPrecedingYears().forEach(py -> py.getCorporations().forEach(c -> filed.add(c.getId())));
        var all = request.getCorporations();
        var eligible = new HashSet<CorporationId>();
        for (var c : all) {
            var carryBack = c.getClaims().getCarryBack();
            if (filed.contains(c.getId()) && !(carryBack.isCapitalGiven() && carryBack.isNonCapitalGiven())) {
                eligible.add(c.getId());
            }
        }
        if (eligible.isEmpty()) {
            return List.of();
        }
        var ordered = new ArrayList<CorporationId>(eligible.size());
        var visited = new HashSet<CorporationId>();
        for (var c : all) {
            addSubsidiariesFirst(c, all, eligible, visited, ordered);
        }
        return ordered;
    }

    private static void addSubsidiariesFirst(
            CorporateTaxYear c,
            List<CorporateTaxYear> all,
            Set<CorporationId> eligible,
            Set<CorporationId> visited,
            List<CorporationId> ordered) {
        if (!visited.add(c.getId())) {
            return;
        }
        c.findWindUp()
                .ifPresent(w -> w.getSubsidiaries()
                        .forEach(s -> all.stream()
                                .filter(other -> other.getId().equals(s.getCorporationId()))
                                .findFirst()
                                .ifPresent(sub -> addSubsidiariesFirst(sub, all, eligible, visited, ordered))));
        if (eligible.contains(c.getId())) {
            ordered.add(c.getId());
        }
    }

    /** {@code id}'s carry-back of {@code type} set to {@code byOffset}, the years before it goes back to. */
    private static CorporateTaxRequest withCarryBack(
            CorporateTaxRequest request, CorporationId id, LossesCarriedBack.Type type, Map<Integer, Money> byOffset) {
        return request.withCorporations(request.getCorporations().stream()
                .map(c -> c.getId().equals(id)
                        ? c.withClaims(c.getClaims()
                                .withCarryBack(carryBackWith(c.getClaims().getCarryBack(), type, byOffset)))
                        : c)
                .toList());
    }

    private static CarryBack carryBackWith(
            CarryBack carryBack, LossesCarriedBack.Type type, Map<Integer, Money> byOffset) {
        var builder = carryBack.toBuilder();
        switch (type) {
            case NON_CAPITAL ->
                builder.nonCapitalLossToFirstYear(byOffset.getOrDefault(1, Money.ZERO))
                        .nonCapitalLossToSecondYear(byOffset.getOrDefault(2, Money.ZERO))
                        .nonCapitalLossToThirdYear(byOffset.getOrDefault(3, Money.ZERO));
            case NET_CAPITAL ->
                builder.capitalLossToFirstYear(null)
                        .capitalLossToSecondYear(null)
                        .capitalLossToThirdYear(null)
                        .netCapitalLossToFirstYear(byOffset.getOrDefault(1, Money.ZERO))
                        .netCapitalLossToSecondYear(byOffset.getOrDefault(2, Money.ZERO))
                        .netCapitalLossToThirdYear(byOffset.getOrDefault(3, Money.ZERO));
        }
        return builder.build();
    }

    /** Whether {@code carryBack} gives {@code type}'s lines. */
    private static boolean given(CarryBack carryBack, LossesCarriedBack.Type type) {
        return switch (type) {
            case NON_CAPITAL -> carryBack.isNonCapitalGiven();
            case NET_CAPITAL -> carryBack.isCapitalGiven();
        };
    }

    /** The year's own loss of {@code type} in {@code tax}, what may be carried back. */
    private static Money ownLoss(CorporateTax tax, LossesCarriedBack.Type type) {
        return switch (type) {
            case NON_CAPITAL -> tax.nonCapitalLoss();
            case NET_CAPITAL -> tax.netCapitalLoss();
        };
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return pure.tablesUsed(year);
    }

    /** One request's choosing: each set of elections filed once, and how the payouts' rounds ended. */
    private final class Run {

        private final CorporateTaxRequest request;

        private final PrecedingYears.@Nullable Session preceding;

        private final Map<CorporateTaxRequest, CorporateTaxResponse> workedCache = new HashMap<>();

        private final Map<CorporateTaxRequest, CorporateTaxResponse> workedSearchCache = new HashMap<>();

        Run(CorporateTaxRequest request) {
            this.request = request;
            this.preceding = request.getPrecedingYears().isEmpty()
                    ? null
                    : new PrecedingYears.Session(
                            request, ElectingCorporateTaxCalculator.this::calculate, pure::lawInclusionRate);
        }

        @Nullable
        private Convergence convergence;

        @Nullable
        private CorporateTaxRequest lastWorkedRequest;

        @Nullable
        private CorporateTaxResponse lastWorkedResponse;

        CorporateTaxResponse worked(Elected<CorporateTaxRequest> elected) {
            var req = elected.request();
            var known = workedCache.get(req);
            if (known != null) {
                return known;
            }
            CorporateTaxResponse response;
            if (lastWorkedRequest != null
                    && lastWorkedResponse != null
                    && onlyInstalmentsRaisedFromMonthly(lastWorkedRequest, req)) {
                response = pure.withInstalments(lastWorkedRequest, req, lastWorkedResponse);
            } else {
                response = pure.worked(elected, preceding, unpaidCache.asMap());
            }
            workedCache.put(req, response);
            lastWorkedRequest = req;
            lastWorkedResponse = response;
            return response;
        }

        /**
         * Whether {@code next} differs from {@code prev} only in raising instalment frequencies from {@code MONTHLY},
         * so {@code prev}'s response had no {@code QUARTERLY_INSTALMENTS_NOT_ALLOWED} warning and only {@code payments}
         * needs recomputing.
         */
        private static boolean onlyInstalmentsRaisedFromMonthly(CorporateTaxRequest prev, CorporateTaxRequest next) {
            var prevCorps = prev.getCorporations();
            var nextCorps = next.getCorporations();
            if (prevCorps.size() != nextCorps.size()
                    || !prev.getYear().equals(next.getYear())
                    || !prev.getPolicy().equals(next.getPolicy())
                    || !prev.getLawChanges().equals(next.getLawChanges())
                    || !prev.getPrecedingYears().equals(next.getPrecedingYears())) {
                return false;
            }
            var adjusted = new ArrayList<CorporateTaxYear>(prevCorps.size());
            boolean anyChanged = false;
            for (int i = 0; i < prevCorps.size(); i++) {
                var p = prevCorps.get(i);
                var n = nextCorps.get(i);
                var pFreq = p.findInstalments().orElse(null);
                var nFreq = n.findInstalments().orElse(null);
                if (pFreq != nFreq) {
                    if (pFreq != InstalmentFrequency.MONTHLY || nFreq == null) {
                        return false;
                    }
                    adjusted.add(p.withInstalments(nFreq));
                    anyChanged = true;
                } else {
                    adjusted.add(p);
                }
            }
            return anyChanged && adjusted.equals(nextCorps);
        }

        CorporateTaxResponse workedSearch(Elected<CorporateTaxRequest> elected) {
            var known = workedCache.get(elected.request());
            if (known != null) {
                return known;
            }
            known = workedSearchCache.get(elected.request());
            if (known != null) {
                return known;
            }
            var response = pure.workedForSearch(elected, preceding, unpaidCache.asMap());
            workedSearchCache.put(elected.request(), response);
            return response;
        }

        /**
         * {@link CorporateTaxPolicy.BumpDesignation#IN_FULL}: each designation left out the most s. 88(1)(d) allows,
         * bottom up, since a subsidiary's bumps on its own subsidiaries move its net cost amount and so its parent's
         * most. Each level from one filing with it and those above at nil and those below set
         * ({@link WindingUp#mostBumps}); the claims are chosen in each, since a subsidiary's claims move its tax and so
         * what it distributes.
         */
        Policy<CorporateTaxRequest, CorporateTaxResponse> inFull() {
            return Policy.Rule.of(CorporateTaxPolicy.BumpDesignation.IN_FULL.name(), (request, evaluate) -> {
                var current = request;
                for (var left = unbumped(current); !left.isEmpty(); left = unbumped(current)) {
                    var nil = new LinkedHashMap<WindingUpSubsidiaryOf, Money>();
                    left.forEach(of -> nil.put(of, Money.ZERO));
                    var atNil = bumping(current, nil);
                    var filed = evaluate.apply(atNil);
                    var most = WindingUp.mostBumps(filed.appliedTo(atNil), filed);
                    var ready = new LinkedHashMap<WindingUpSubsidiaryOf, Money>();
                    for (var of : left) {
                        var below = CorporateTaxYear.get(current.getCorporations(), of.parent())
                                .getWindUp()
                                .getSubsidiaries()
                                .get(of.subsidiary())
                                .getCorporationId();
                        if (left.stream().noneMatch(other -> other.parent().equals(below))) {
                            ready.put(of, getRequired(most, of));
                        }
                    }
                    current = bumping(current, ready);
                }
                // A bump on shares distributed in kind moves only the parent's cost of them: one filing finds them all.
                var shares = unbumpedShares(current);
                if (!shares.isEmpty()) {
                    var nil = new LinkedHashMap<WindingUpDistributionOf, Money>();
                    shares.forEach(of -> nil.put(of, Money.ZERO));
                    var atNil = bumpingShares(current, nil);
                    var filed = evaluate.apply(atNil);
                    current = bumpingShares(current, WindingUp.mostSharesBumps(filed.appliedTo(atNil), filed, shares));
                }
                return current;
            });
        }

        /**
         * {@link CorporateTaxPolicy.CapitalDividend#UP_TO_THE_ACCOUNT}: each wind-up's capital dividend, set with its
         * eligible designation and s. 184(3) election by {@link #splitsLeftOut}.
         */
        Policy<CorporateTaxRequest, CorporateTaxResponse> upToTheAccount() {
            return switch (request.getPolicy().getCapitalDividend()) {
                case UP_TO_THE_ACCOUNT ->
                    Policy.Rule.of(CorporateTaxPolicy.CapitalDividend.UP_TO_THE_ACCOUNT.name(), this::splitsLeftOut);
            };
        }

        /**
         * {@link CorporateTaxPolicy.EligibleDesignation#UP_TO_THE_POOL}: what the capital dividend leaves, set in the
         * same pass, which the capital dividend's step runs first where both are left out.
         */
        Policy<CorporateTaxRequest, CorporateTaxResponse> upToThePool() {
            return switch (request.getPolicy().getEligibleDesignation()) {
                case UP_TO_THE_POOL ->
                    Policy.Rule.of(CorporateTaxPolicy.EligibleDesignation.UP_TO_THE_POOL.name(), this::splitsLeftOut);
            };
        }

        /** {@link CorporateTaxPolicy.SeparateDividend#NOT_ELECTED}: set in the same pass as the others. */
        Policy<CorporateTaxRequest, CorporateTaxResponse> notElectedSeparate() {
            return switch (request.getPolicy().getSeparateDividend()) {
                case NOT_ELECTED ->
                    Policy.Rule.of(CorporateTaxPolicy.SeparateDividend.NOT_ELECTED.name(), this::splitsLeftOut);
            };
        }

        /**
         * Each split left out, bottom up, a level of wind-ups a filing: a subsidiary's capital and eligible dividends
         * join its parent's CDA and GRIP. Each level from one filing with it and those above at nil and those below
         * set ({@link WindingUp#rooms}): its own dividend moves neither account before it (T2054 line 110 is the CDA
         * immediately before the dividend; the GRIP at the year end reads the year's eligible dividends only the next
         * year). The eligible designation reads the capital dividend, so one pass sets every election of the split and
         * whichever step runs first does it; the others then find them given.
         */
        private CorporateTaxRequest splitsLeftOut(
                CorporateTaxRequest request, Function<CorporateTaxRequest, CorporateTaxResponse> evaluate) {
            var current = request;
            for (var left = unsplit(current); !left.isEmpty(); left = unsplit(current)) {
                var all = current.getCorporations();
                var unset = left;
                var ready = left.stream()
                        .filter(id -> below(all, id).stream().noneMatch(unset::contains))
                        .toList();
                var atNil = splitting(current, left, null);
                Map<CorporationId, WindingUpRooms> rooms;
                if (allRoomsIndependentOfLeft(all, ready, left)) {
                    var atZero = atZeroPayout(atNil, left);
                    var baseRooms = roomsAtZeroCache.getIfPresent(atZero);
                    if (baseRooms == null) {
                        baseRooms = WindingUp.rooms(atZero, evaluate.apply(atZero));
                        roomsAtZeroCache.put(atZero, baseRooms);
                    }
                    rooms = new LinkedHashMap<>(ready.size());
                    for (var id : ready) {
                        var windUp = CorporateTaxYear.get(all, id).getWindUp();
                        Money paid = windUp.findFundsDistributed().orElse(Money.ZERO);
                        rooms.put(
                                id,
                                getRequired(baseRooms, id).toBuilder()
                                        .deemedDividend(WindingUp.deemedDividend(windUp, paid))
                                        .build());
                    }
                } else {
                    rooms = WindingUp.rooms(atNil, evaluate.apply(atNil));
                }
                current = splitting(current, ready, rooms);
            }
            return current;
        }

        private static CorporateTaxRequest atZeroPayout(CorporateTaxRequest request, List<CorporationId> ids) {
            var all = request.getCorporations();
            var updated = new ArrayList<CorporateTaxYear>(all.size());
            for (int i = 0; i < all.size(); i++) {
                var c = all.get(i);
                if (!ids.contains(c.getId())) {
                    updated.add(c);
                    continue;
                }
                var w = c.getWindUp();
                var wb = w.toBuilder()
                        .fundsDistributed(Money.ZERO)
                        .capitalDividendElected(Money.ZERO)
                        .eligibleDividendDesignated(Money.ZERO)
                        .separateDividend(false);
                if (w.getShareholders().isEmpty()
                        && w.getSharesDistributed().isEmpty()
                        && !isListedSubsidiary(all, c.getId())) {
                    wb.cash(Money.ZERO).paidUpCapital(Money.ZERO);
                }
                updated.add(c.withWindUp(wb.build()));
            }
            return request.withCorporations(updated);
        }

        private static boolean isListedSubsidiary(List<CorporateTaxYear> all, CorporationId id) {
            for (int i = 0; i < all.size(); i++) {
                var w = all.get(i).findWindUp().orElse(null);
                if (w == null) {
                    continue;
                }
                var subs = w.getSubsidiaries();
                for (int j = 0; j < subs.size(); j++) {
                    if (subs.get(j).getCorporationId().equals(id)) {
                        return true;
                    }
                }
            }
            return false;
        }

        private static boolean allRoomsIndependentOfLeft(
                List<CorporateTaxYear> all, List<CorporationId> ready, List<CorporationId> left) {
            for (var id : ready) {
                var c = CorporateTaxYear.get(all, id);
                var windUp = c.findWindUp().orElse(null);
                if (windUp == null
                        || !c.getDividendsPaid().capital().isZero()
                        || !windUp.getSharesDistributed().isEmpty()) {
                    return false;
                }
            }
            var affected = reachableFrom(all, left);
            for (var id : ready) {
                if (affected.contains(id)) {
                    return false;
                }
            }
            return true;
        }

        private static boolean allEligibleForWarmStart(List<CorporateTaxYear> all, List<CorporationId> ids) {
            for (var id : ids) {
                if (!independentOfOwnPayout(all, id)) {
                    return false;
                }
            }
            return true;
        }

        private static boolean independentOfOwnPayout(List<CorporateTaxYear> all, CorporationId id) {
            var c = CorporateTaxYear.get(all, id);
            var windUp = c.findWindUp().orElse(null);
            if (windUp == null
                    || !c.getDividendsPaid().capital().isZero()
                    || !windUp.getSharesDistributed().isEmpty()
                    || !windUp.getShareholders().isEmpty()) {
                return false;
            }
            return reachableFrom(all, List.of(id)).isEmpty();
        }

        /**
         * Corporations reachable in one or more hops from {@code sources} along directed dividend-payer, wind-up
         * shareholder, wind-up subsidiary, and subsidiary-distribution edges.
         */
        private static Set<CorporationId> reachableFrom(List<CorporateTaxYear> all, Collection<CorporationId> sources) {
            var reached = new HashSet<CorporationId>();
            var queue = new ArrayList<>(sources);
            for (int q = 0; q < queue.size(); q++) {
                var src = queue.get(q);
                var srcCorp = findCorporation(all, src);
                if (srcCorp != null) {
                    var srcWindUp = srcCorp.findWindUp().orElse(null);
                    if (srcWindUp != null) {
                        for (var h : srcWindUp.getShareholders()) {
                            if (reached.add(h.getCorporationId())) {
                                queue.add(h.getCorporationId());
                            }
                        }
                    }
                }
                for (var other : all) {
                    var otherId = other.getId();
                    if (reached.contains(otherId)) {
                        continue;
                    }
                    boolean edge = false;
                    for (var d : other.getDividendsReceived()) {
                        if (src.equals(d.getFromCorporationId())) {
                            edge = true;
                            break;
                        }
                    }
                    if (!edge) {
                        var otherWindUp = other.findWindUp().orElse(null);
                        if (otherWindUp != null) {
                            for (var s : otherWindUp.getSubsidiaries()) {
                                if (src.equals(s.getCorporationId())) {
                                    edge = true;
                                    break;
                                }
                            }
                        }
                    }
                    if (!edge) {
                        for (var dist : other.getSubsidiaryDistributions()) {
                            if (src.equals(dist.getCorporationId())) {
                                edge = true;
                                break;
                            }
                        }
                    }
                    if (edge && reached.add(otherId)) {
                        queue.add(otherId);
                    }
                }
            }
            return reached;
        }

        private static @Nullable CorporateTaxYear findCorporation(List<CorporateTaxYear> all, CorporationId id) {
            for (var c : all) {
                if (c.getId().equals(id)) {
                    return c;
                }
            }
            return null;
        }

        /**
         * The instalment elections left out, held while the others are chosen: monthly, and each option the one its
         * rule chooses (it reads nothing of the year), so only the frequency can move once they're chosen.
         */
        CorporateTaxRequest instalmentsHeld(CorporateTaxRequest held) {
            var option = held.getPolicy().getInstalmentOption();
            return held.withCorporations(held.getCorporations().stream()
                    .map(c -> {
                        var federal = c.findInstalmentOption().orElse(InstalmentOption.valueOf(option.name()));
                        var provincial = c.findProvincialInstalments().orElse(null);
                        return c.withInstalments(c.findInstalments().orElse(InstalmentFrequency.MONTHLY))
                                .withInstalmentOption(federal)
                                .withProvincialInstalments(
                                        provincial != null
                                                        && provincial
                                                                .findInstalmentOption()
                                                                .isPresent()
                                                ? provincial
                                                : pure.province(c.getProvince()).instalments(provincial, federal));
                    })
                    .toList());
        }

        /**
         * {@link CorporateTaxPolicy.InstalmentFrequency#QUARTERLY_WHERE_IT_QUALIFIES} for each frequency left out, read from the filing with every other
         * election chosen: quarterly where the corporation qualifies as a small-CCPC (s. 157(1.1)), else monthly.
         */
        Policy<CorporateTaxRequest, CorporateTaxResponse> instalments() {
            return switch (request.getPolicy().getInstalmentFrequency()) {
                case QUARTERLY_WHERE_IT_QUALIFIES ->
                    Policy.Rule.of(
                            CorporateTaxPolicy.InstalmentFrequency.QUARTERLY_WHERE_IT_QUALIFIES.name(),
                            (held, evaluate) -> {
                                var filed = evaluate.apply(held).corporations();
                                return held.withCorporations(held.getCorporations().stream()
                                        .map(c -> CorporateTaxYear.get(request.getCorporations(), c.getId())
                                                        .findInstalments()
                                                        .isPresent()
                                                ? c
                                                : c.withInstalments(
                                                        getRequired(filed, c.getId())
                                                                        .payments()
                                                                        .qualifiesForQuarterly()
                                                                ? InstalmentFrequency.QUARTERLY
                                                                : InstalmentFrequency.MONTHLY))
                                        .toList());
                            });
            };
        }

        /**
         * {@link CorporateTaxPolicy.LossAndGiftClaims#MOST_THE_YEAR_CAN_USE}. From one filing with every claim left out at nil, the rooms no claim moves
         * (s. 111(1.1)'s least, Schedule 2's 2H, Schedule 4's beginning balance and line 105, lines 300 and 320), each claim in the
         * rule's order, up to what the ones before leave of the income: the net capital losses (line 225, in full,
         * rounded up to the dollar so the return's least of it and s. 111(1.1)'s takes the least exactly), the gifts,
         * then the non-capital losses (and a later year's carried back to the year, in full, once they're all deducted).
         * A claim the request gives is read as filed. A corporation's own claims don't move those rooms; another's can,
         * through a dividend s. 55(2) reads from it, so there the rooms are read again with the claims chosen.
         */
        Policy<CorporateTaxRequest, CorporateTaxResponse> mostTheYearCanUse() {
            return switch (request.getPolicy().getLossAndGiftClaims()) {
                case MOST_THE_YEAR_CAN_USE ->
                    Policy.Rule.of(
                            CorporateTaxPolicy.LossAndGiftClaims.MOST_THE_YEAR_CAN_USE.name(), this::mostTheYearCanUse);
            };
        }

        private CorporateTaxRequest mostTheYearCanUse(
                CorporateTaxRequest request, Function<CorporateTaxRequest, CorporateTaxResponse> evaluate) {
            var unclaimed = new LinkedHashMap<CorporationId, Unclaimed>();
            request.getCorporations().forEach(c -> unclaimed.put(c.getId(), Unclaimed.of(c, request.getYear())));
            var nil = request.withCorporations(request.getCorporations().stream()
                    .map(c -> c.withClaims(claimed(c, getRequired(unclaimed, c.getId()), null)))
                    .toList());
            var claimed = claimed(request, unclaimed, evaluate.apply(nil).corporations());
            if (!readsALeftOutPayersRefund(request, unclaimed)) {
                return claimed;
            }
            // A payer's claims move its dividend refund, so the Part IV in respect of its dividend (s. 186(1)(b)) and
            // what s. 55(2) leaves of it a dividend: the holder's lines 300 and 320. Its rooms are read again from the
            // filing with the claims chosen, until they choose the same claims (a chain of payers a round each).
            for (int round = 0; round < request.getCorporations().size(); round++) {
                var again = claimed(request, unclaimed, evaluate.apply(claimed).corporations());
                if (again.equals(claimed)) {
                    break;
                }
                claimed = again;
            }
            return claimed;
        }

        /** The request with each corporation's claims left out set by the rule, read from {@code filed}. */
        private static CorporateTaxRequest claimed(
                CorporateTaxRequest request,
                Map<CorporationId, Unclaimed> unclaimed,
                Map<CorporationId, CorporateTax> filed) {
            return request.withCorporations(request.getCorporations().stream()
                    .map(c -> {
                        var left = getRequired(unclaimed, c.getId());
                        return left.any() ? c.withClaims(claimed(c, left, getRequired(filed, c.getId()))) : c;
                    })
                    .toList());
        }

        /**
         * Whether a corporation receives a dividend s. 55(2) reads (safe income given, or its payer's account's, not on a
         * winding-up) from one in
         * the request with claims left out: the only way one corporation's claims move another's income.
         */
        private static boolean readsALeftOutPayersRefund(
                CorporateTaxRequest request, Map<CorporationId, Unclaimed> unclaimed) {
            var all = request.getCorporations();
            return all.stream()
                    .flatMap(c -> c.getDividendsReceived().stream())
                    .anyMatch(d -> ((!d.isOnWindingUp() && d.findSafeIncome().isPresent())
                                    || SafeIncome.byThePayersAccount(
                                            d,
                                            all.stream()
                                                    .filter(o -> o.getId().equals(d.getFromCorporationId()))
                                                    .findFirst()
                                                    .orElse(null)))
                            && unclaimed.containsKey(d.getFromCorporationId())
                            && getRequired(unclaimed, d.getFromCorporationId()).any());
        }

        /** {@code c}'s claims left out set: at nil, or with {@code filed} by the rule. */
        private static Claims claimed(CorporateTaxYear c, Unclaimed left, @Nullable CorporateTax filed) {
            var claims = c.getClaims();
            if (filed == null) {
                return claims.withCapitalLosses(
                                left.capitalLosses()
                                        ? Money.ZERO
                                        : claims.findCapitalLosses().orElse(null))
                        .withDonations(
                                left.donations()
                                        ? Money.ZERO
                                        : claims.findDonations().orElse(null))
                        .withNonCapitalLosses(
                                left.nonCapitalLosses()
                                        ? Money.ZERO
                                        : claims.findNonCapitalLosses().orElse(null));
            }
            Money least = filed.netCapitalLossesDeductible();
            Money capital = filed.netCapitalLossDeduction();
            var set = claims;
            if (left.capitalLosses()) {
                capital = least.roundedToDollar();
                set = set.withCapitalLosses(
                        least.isPositive()
                                ? least.dividedBy(filed.capitalGainsInclusionRate())
                                        .toMoney(Precision.DOLLARS, RoundingMode.CEILING)
                                : Money.ZERO);
            }
            Money income = filed.netIncome()
                    .minus(filed.taxableDividendsDeductible())
                    .minus(capital)
                    .atLeastZero();
            Money gifts = filed.donationsDeducted();
            if (left.donations()) {
                gifts = filed.schedule2().maximumDeduction().min(income).roundedToDollar();
                set = set.withDonations(gifts);
            }
            if (left.nonCapitalLosses()) {
                // A later year's loss carried back is claimed by that year's request (its lines 901 to 903), so
                // deducted whole, past the income (s. 111(1)(a): "such portion as the taxpayer may claim"), once the
                // earlier losses are (s. 111(3)(b)(i)); the rule claims those, up to the income. A subsidiary's loss
                // deemed the corporation's for this year itself is on line 105 but no earlier loss: line 130 can't
                // take it (s. 88(1.1), s. 111(1)(a)).
                var lines = filed.schedule4().nonCapital();
                Money available = lines.beginning()
                        .plus(lines.transferred())
                        .minus(T2Schedule4.NonCapitalLosses.ofThisYear(
                                c, filed.taxYearStart().minusDays(1)));
                Money carriedBack =
                        c.getNonCapitalLossesCarriedBack().roundedToDollar().min(available);
                Money earlier = available.minus(carriedBack);
                Money claim = earlier.min(income.minus(gifts).atLeastZero()).roundedToDollar();
                set = set.withNonCapitalLosses(earlier.isGreaterThan(claim) ? claim : claim.plus(carriedBack));
            }
            return set;
        }

        /**
         * {@link CorporateTaxPolicy.ForeignTaxCredit#MOST_THE_TAX_CAN_USE}: each credit left out filed claiming all the foreign tax line 407 leaves, so
         * that filing's line 632 is column 1I; where its own room covers it (amount K less every deduction of M but
         * line 632), that's the claim, else the largest whole dollar below whose own filing's room covers it
         * ({@link MostTheTaxCanUse}, F17). Each corporation's room reads only its own line 632, so each is searched with
         * the others' claims held.
         */
        Policy<CorporateTaxRequest, CorporateTaxResponse> mostTheTaxCanUse() {
            return switch (request.getPolicy().getForeignTaxCredit()) {
                case MOST_THE_TAX_CAN_USE ->
                    Policy.Rule.of(
                            CorporateTaxPolicy.ForeignTaxCredit.MOST_THE_TAX_CAN_USE.name(), this::mostTheTaxCanUse);
            };
        }

        private CorporateTaxRequest mostTheTaxCanUse(
                CorporateTaxRequest request, Function<CorporateTaxRequest, CorporateTaxResponse> evaluate) {
            var ids = crediting(request);
            var filed =
                    evaluate.apply(crediting(request, ids, Run::foreignTaxLeft)).corporations();
            var claims = new LinkedHashMap<CorporationId, Money>();
            ids.forEach(id -> claims.put(id, getRequired(filed, id).federal().nonBusinessForeignTaxCredit()));
            for (var id : ids) {
                var most = getRequired(filed, id);
                if (MostTheTaxCanUse.fits(most, getRequired(claims, id))) {
                    continue;
                }
                Function<Money, CorporateTax> filing = claim -> {
                    var tried = new LinkedHashMap<>(claims);
                    tried.put(id, claim);
                    return getRequired(
                            evaluate.apply(crediting(request, ids, c -> getRequired(tried, c.getId())))
                                    .corporations(),
                            id);
                };
                claims.put(id, new MostTheTaxCanUse(most, pure.partI(request.getYear()), filing).claim());
            }
            return crediting(request, ids, c -> getRequired(claims, c.getId()));
        }

        /**
         * {@link CorporateTaxPolicy.ForeignTaxDeduction#CREDIT_FIRST}: filed with every deduction left out at nil, the
         * foreign tax each corporation's credits leave unused (at most what it may deduct), at the dollar rounded down
         * (line 407 is a dollar line, and one rounded up would pass the unused tax), is deducted, and kept unless
         * its own Part I tax, federal and provincial, is higher than with nil (a {@link Choice}, the tie to the
         * deduction). One choice for all: each corporation's Part I tax reads only its own line 407.
         */
        Policy<CorporateTaxRequest, CorporateTaxResponse> creditFirst() {
            return switch (request.getPolicy().getForeignTaxDeduction()) {
                case CREDIT_FIRST ->
                    Policy.Rule.of(CorporateTaxPolicy.ForeignTaxDeduction.CREDIT_FIRST.name(), this::creditFirst);
            };
        }

        private CorporateTaxRequest creditFirst(
                CorporateTaxRequest request, Function<CorporateTaxRequest, CorporateTaxResponse> evaluate) {
            var ids = deducting(request);
            var nil = new LinkedHashMap<CorporationId, Money>();
            ids.forEach(id -> nil.put(id, Money.ZERO));
            var credited = deducting(request, nil);
            var creditedTax = evaluate.apply(credited).corporations();
            var unused = new LinkedHashMap<CorporationId, Money>();
            for (var id : ids) {
                var c = CorporateTaxYear.get(request.getCorporations(), id);
                Money left = unusedForeignTax(c, getRequired(creditedTax, id))
                        .min(c.foreignTaxDeductible())
                        .roundedTo(Money.DOLLAR, RoundingMode.FLOOR);
                if (left.isPositive()) {
                    unused.put(id, left);
                }
            }
            if (unused.isEmpty()) {
                return credited;
            }
            var deductedTax = evaluate.apply(deducting(credited, unused)).corporations();
            var kept = new LinkedHashMap<>(nil);
            unused.forEach((id, deduction) -> kept.put(
                    id,
                    Choice.best(
                                    List.of(deduction, Money.ZERO),
                                    value -> partI(getRequired(value.isZero() ? creditedTax : deductedTax, id)),
                                    Comparator.<Money>reverseOrder())
                            .value()));
            return deducting(request, kept);
        }

        /**
         * {@link CorporateTaxPolicy.WindUpPayout#MOST_TO_HOLDERS}. Each payout left out is all the corporation has,
         * and the refund on what it pays is part of what it has, so it's settled in rounds from nothing paid, each
         * paying what the last left undistributed ({@link DefaultCorporateTaxCalculator#undistributed}). With the
         * refund written in whole dollars (T2 line 784's lines), a dollar more paid out can bring a dollar more of
         * refund and so pay itself out too: two payouts a dollar apart that are each all it has, of which the rounds,
         * rising from nothing, settle on the smaller. Of those, the largest: each corporation in turn, its subsidiaries
         * before it, its payout and those found from one to {@link #LARGER_TRIED} dollars more, each tried where its
         * refund lines written again on it rise ({@link WindingUp#refundsMore}) and the rest settled again on it, kept
         * where it still pays the try and the corporations it is wound up into, settled again on it, pay no less, short
         * of their debts (their cash below nil: the pipeline's note) no more ({@link #paysOut}; a holder's own payout
         * is tried past in its own turn). Where its payout cuts the capital dividend it elects
         * below the election, those found from the least payout keeping it whole and one to {@link #LARGER_TRIED}
         * dollars more are tried too. Of them, the one {@link PayoutFound#PREFERRED}.
         */
        Policy<CorporateTaxRequest, CorporateTaxResponse> mostToHolders() {
            return Policy.Rule.of(CorporateTaxPolicy.WindUpPayout.MOST_TO_HOLDERS.name(), this::mostToHolders);
        }

        private CorporateTaxRequest mostToHolders(
                CorporateTaxRequest request, Function<CorporateTaxRequest, CorporateTaxResponse> evaluate) {
            var ids = chosen(request);
            Function<Map<CorporationId, Money>, FixedPoint.Round<Map<CorporationId, Money>>> round =
                    payouts -> round(request, ids, payouts, evaluate);
            var start = warmStart(request, ids, round, evaluate);
            var settled = FixedPoint.exactly(start, ROUNDS, round);
            var kept = found(request, ids, settled, evaluate, round);
            if (kept == null) {
                convergence = settled.convergence();
                return paying(request, settled.value());
            }
            for (var id : ids) {
                var from = kept;
                var found = new ArrayList<Found>();
                found.add(from);
                var paid = paying(request, from.payouts());
                var filed = evaluate.apply(paid);
                var paidApplied = filed.appliedTo(paid);
                var c = CorporateTaxYear.get(paidApplied.getCorporations(), id);
                var room = getRequired(WindingUp.rooms(paid, filed), id);
                var tax = getRequired(filed.corporations(), id);
                var search = new LargerPayout(request, ids, from, c, room, tax, evaluate, round);
                for (int dollars = 1; dollars <= LARGER_TRIED; dollars++) {
                    var larger = search.tryDollarsMore(dollars);
                    if (larger != null) {
                        found.add(larger);
                    }
                }
                var reqWindUp =
                        CorporateTaxYear.get(request.getCorporations(), id).getWindUp();
                Money payout = getRequired(from.payouts(), id);
                var elected = reqWindUp.findCapitalDividendElected();
                if (elected.isPresent() && !capitalDividendWhole(reqWindUp, payout)) {
                    Money whole = leastDeeming(reqWindUp, payout, elected.get());
                    for (int dollars = 0; dollars <= LARGER_TRIED; dollars++) {
                        var value = search.settledFrom(whole.plus(Money.of(dollars)));
                        if (value != null
                                && capitalDividendWhole(reqWindUp, getRequired(value.payouts(), id))
                                && pays(request, value, from, ids, id, evaluate)) {
                            found.add(value);
                        }
                    }
                }
                kept = found.stream()
                        .max(Comparator.comparing(f -> f.ranked(reqWindUp, id), PayoutFound.PREFERRED))
                        .orElseThrow();
            }
            convergence = kept.convergence();
            return paying(request, kept.payouts());
        }

        /**
         * Starting payouts for {@link #mostToHolders}'s fixed-point loop. For a single top-level wind-up whose own
         * payout moves no other corporation's tax, jumps close to (and provably below) the least fixed point: two
         * whole-dollar refund lines can exceed exact {@code r * delta} by at most $2, so any candidate with at least
         * $3 undistributed is strictly below the least fixed point and converges to the exact same payout in a few
         * rounds instead of a geometric tail.
         */
        private Map<CorporationId, Money> warmStart(
                CorporateTaxRequest request,
                List<CorporationId> ids,
                Function<Map<CorporationId, Money>, FixedPoint.Round<Map<CorporationId, Money>>> round,
                Function<CorporateTaxRequest, CorporateTaxResponse> evaluate) {
            var nothing = new LinkedHashMap<CorporationId, Money>(ids.size());
            for (var id : ids) {
                nothing.put(id, Money.ZERO);
            }
            if (ids.isEmpty() || !allEligibleForWarmStart(request.getCorporations(), ids)) {
                return Map.copyOf(nothing);
            }
            var r1 = round.apply(Map.copyOf(nothing));
            if (r1.changed().isZero()) {
                return r1.value();
            }
            var r2 = round.apply(r1.value());
            if (r2.changed().isZero()) {
                return r2.value();
            }
            var taxes1 = evaluate.apply(paying(request, r1.value())).corporations();
            var candidate = new LinkedHashMap<CorporationId, Money>(ids.size());
            boolean anyJumped = false;
            for (var id : ids) {
                Money x2 = getRequired(r2.value(), id);
                Money next = x2;
                var tax1 = getRequired(taxes1, id);
                Money ownRefund = tax1.dividendRefund().total();
                if (ownRefund.isGreaterThan(Money.of(10))) {
                    var rate = tax1.dividendRefundRate();
                    long denom = rate.denominator() - rate.numerator();
                    if (rate.numerator() > 0 && denom > 0) {
                        var jumpRatio = Ratio.of(rate.numerator(), denom);
                        Money remainingRdtoh = tax1.eligibleRdtoh()
                                .closing()
                                .plus(tax1.nonEligibleRdtoh().closing());
                        Money estExtra = ownRefund.times(jumpRatio).min(remainingRdtoh);
                        Money jumped = x2.plus(estExtra).minus(Money.of(6)).roundedToDollar();
                        if (jumped.isGreaterThan(x2)) {
                            next = jumped;
                            anyJumped = true;
                        }
                    }
                }
                candidate.put(id, next);
            }
            if (!anyJumped) {
                return r2.value();
            }
            var rJump = round.apply(Map.copyOf(candidate));
            for (var id : ids) {
                Money cand = getRequired(candidate, id);
                Money x2 = getRequired(r2.value(), id);
                Money undist = getRequired(rJump.value(), id).minus(cand);
                if (cand.isGreaterThan(x2)) {
                    if (undist.isLessThan(Money.of(3))) {
                        return r2.value();
                    }
                } else if (undist.isNegative()) {
                    return r2.value();
                }
            }
            return rJump.value();
        }

        /**
         * The least payout from {@code payout} up whose deemed dividend is at least {@code elected}: each step pays the
         * shortfall more, and the deemed dividend, rising no faster than the payout (no faster still where a class's
         * paid-up capital is returned first), never passes it. Not simply the paid-up capital and the election, as a
         * class with a fixed claim returns its paid-up capital along the way, not before.
         */
        private static Money leastDeeming(WindUpYear windUp, Money payout, Money elected) {
            Money least = payout;
            for (int step = 0; step < ROUNDS; step++) {
                Money shortfall = elected.minus(WindingUp.deemedDividend(windUp, least));
                if (!shortfall.isPositive()) {
                    break;
                }
                least = least.plus(shortfall);
            }
            return least;
        }

        private static boolean capitalDividendWhole(WindUpYear windUp, Money payout) {
            return windUp.findCapitalDividendElected()
                    .map(elected -> !elected.isGreaterThan(WindingUp.deemedDividend(windUp, payout)))
                    .orElse(true);
        }

        /**
         * Whether {@code value} pays {@code id} more than {@code from} does, and its holders no less: the corporations
         * it's wound up into that pay out ({@link #payingHolders}), each settled again on it, judged by {@link
         * #paysOut}. Those above them, and its own subsidiaries, are judged in their own turns: a parent's payout
         * settled again can stand at the smaller of its own, which its turn then tries past.
         */
        private boolean pays(
                CorporateTaxRequest request,
                Found value,
                Found from,
                List<CorporationId> ids,
                CorporationId id,
                Function<CorporateTaxRequest, CorporateTaxResponse> evaluate) {
            return getRequired(value.payouts(), id).isGreaterThan(getRequired(from.payouts(), id))
                    && payingHolders(request.getCorporations(), ids, id).stream()
                            .noneMatch(holder -> paysOut(request, value, holder, evaluate)
                                    .isLessThan(paysOut(request, from, holder, evaluate)));
        }

        /**
         * What {@code holder} pays its holders and repays of its debts past what it can't pay them: its payout, and
         * where that is nil, less what it's short of its debts on its winding-up, which a dollar more paid it can leave
         * more or less of. Its debts are the same either way, so what it repays of them moves as this does. The only
         * debt a wind-up carries is its cash below nil, one net figure with no creditors of its own: the post-mortem
         * pipeline's note, which NewCo repays before distributing anything, put there as NewCo's cash, or a request's
         * cash given below nil; no creditor's claim or priority is modelled.
         */
        private Money paysOut(
                CorporateTaxRequest request,
                Found found,
                CorporationId holder,
                Function<CorporateTaxRequest, CorporateTaxResponse> evaluate) {
            Money payout = getRequired(found.payouts(), holder);
            if (payout.isPositive()) {
                return payout;
            }
            var paid = paying(request, found.payouts());
            return payout.minus(getRequired(WindingUp.shortOfItsDebts(paid, evaluate.apply(paid)), holder));
        }

        /**
         * The corporations {@code id} is wound up into whose payout is chosen: its parents listing it among their
         * subsidiaries, and where a parent distributes to its own on the winding-up (its payout fixed), that one's.
         */
        private static Set<CorporationId> payingHolders(
                List<CorporateTaxYear> all, List<CorporationId> ids, CorporationId id) {
            var holders = new LinkedHashSet<CorporationId>();
            for (var c : all) {
                boolean holds = c.findWindUp().stream()
                        .flatMap(w -> w.getSubsidiaries().stream())
                        .anyMatch(s -> s.getCorporationId().equals(id));
                if (holds) {
                    if (ids.contains(c.getId())) {
                        holders.add(c.getId());
                    } else {
                        holders.addAll(payingHolders(all, ids, c.getId()));
                    }
                }
            }
            return holders;
        }

        /**
         * Payouts that are each all their corporation has, as the rounds that found them settled ({@code
         * convergence}), from {@code dollarsMore} tried ({@link LargerPayout#tryDollarsMore}; none otherwise).
         */
        @Builder(toBuilder = true)
        private record Found(Map<CorporationId, Money> payouts, Convergence convergence, int dollarsMore) {

            Found {
                payouts = Maps.copyOf(payouts);
                requireNonNull(convergence);
            }

            PayoutFound ranked(WindUpYear windUp, CorporationId id) {
                Money payout = getRequired(payouts, id);
                return PayoutFound.builder()
                        .payout(payout)
                        .capitalDividendWhole(capitalDividendWhole(windUp, payout))
                        .dollarsMore(dollarsMore)
                        .build();
            }
        }

        /** What {@code settled} found: its payouts where they settled, else the payable side of its 2-cycle. */
        private @Nullable Found found(
                CorporateTaxRequest request,
                List<CorporationId> ids,
                Solved<Map<CorporationId, Money>> settled,
                Function<CorporateTaxRequest, CorporateTaxResponse> evaluate,
                Function<Map<CorporationId, Money>, FixedPoint.Round<Map<CorporationId, Money>>> round) {
            if (settled.convergence().settled()) {
                return Found.builder()
                        .payouts(settled.value())
                        .convergence(settled.convergence())
                        .build();
            }
            var payable = payableOnStep(request, ids, settled.value(), evaluate, round);
            return payable == null
                    ? null
                    : Found.builder()
                            .payouts(payable)
                            .convergence(settled.convergence().toBuilder()
                                    .missed(Money.ZERO)
                                    .build())
                            .build();
        }

        private FixedPoint.Round<Map<CorporationId, Money>> round(
                CorporateTaxRequest request,
                List<CorporationId> ids,
                Map<CorporationId, Money> payouts,
                Function<CorporateTaxRequest, CorporateTaxResponse> evaluate) {
            var paid = paying(request, payouts);
            var undistributed = DefaultCorporateTaxCalculator.undistributed(paid, evaluate.apply(paid));
            var next = new LinkedHashMap<CorporationId, Money>();
            Money changed = Money.ZERO;
            for (var id : ids) {
                Money left = getRequired(undistributed, id);
                next.put(id, getRequired(payouts, id).plus(left));
                changed = changed.max(left.abs());
            }
            return FixedPoint.Round.of(Map.copyOf(next), changed);
        }

        /**
         * Where fixed-point rounds enter a 2-cycle because a whole-dollar tax line (such as Schedule 55 Part III.1 tax
         * turning a dollar on an eligible dividend) leaves no exact zero undistributed amount, binary-searches the
         * bracket at the cent for the highest payable payout ({@code CorporationsStatute}: undistributed >= 0, one cent
         * more < 0). Where the corporations it's wound up into cycle with it (a dollar more paid them, a dollar more of
         * their Part IV tax or refund), the first that cycles, its subsidiaries before it, is searched so, its own
         * figures moving with its payout and its subsidiaries' alone, and the rest are settled again on it, held there.
         */
        private @Nullable Map<CorporationId, Money> payableOnStep(
                CorporateTaxRequest request,
                List<CorporationId> ids,
                Map<CorporationId, Money> one,
                Function<CorporateTaxRequest, CorporateTaxResponse> evaluate,
                Function<Map<CorporationId, Money>, FixedPoint.Round<Map<CorporationId, Money>>> round) {
            var other = round.apply(one).value();
            if (!round.apply(other).value().equals(one)) {
                return null;
            }
            var lows = new LinkedHashMap<CorporationId, Money>();
            var cycling = new ArrayList<CorporationId>();
            for (var id : ids) {
                Money a = getRequired(one, id);
                Money b = getRequired(other, id);
                lows.put(id, a.min(b));
                if (!a.equals(b)) {
                    cycling.add(id);
                }
            }
            if (cycling.isEmpty()) {
                return null;
            }
            var target = cycling.getFirst();
            Money low = getRequired(lows, target);
            Money high = getRequired(one, target).max(getRequired(other, target));
            Money leftLow = undistributedOf(request, lows, target, evaluate);
            var highs = new LinkedHashMap<>(lows);
            highs.put(target, high);
            Money leftHigh = undistributedOf(request, highs, target, evaluate);
            if (leftLow.isNegative() || !leftHigh.isNegative()) {
                return null;
            }
            Money payable = Threshold.greatest(
                            low,
                            high.minus(Money.CENT).max(low),
                            mid -> {
                                var trial = new LinkedHashMap<>(lows);
                                trial.put(target, mid);
                                return !undistributedOf(request, trial, target, evaluate)
                                        .isNegative();
                            },
                            Threshold.EVERY_HALVING)
                    .value();
            var searched = new LinkedHashMap<>(lows);
            searched.put(target, payable);
            var result = cycling.size() == 1 ? searched : settledHolding(searched, target, round);
            if (result == null) {
                return null;
            }
            var paid = paying(request, result);
            var left = DefaultCorporateTaxCalculator.undistributed(paid, evaluate.apply(paid));
            for (var id : ids) {
                if (id.equals(target)) {
                    if (getRequired(left, id).isNegative()) {
                        return null;
                    }
                } else if (!getRequired(left, id).isZero()) {
                    return null;
                }
            }
            return Map.copyOf(result);
        }

        /**
         * The payouts settled again from {@code from} with {@code target}'s held at its own; none where they don't
         * settle.
         */
        private static @Nullable Map<CorporationId, Money> settledHolding(
                Map<CorporationId, Money> from,
                CorporationId target,
                Function<Map<CorporationId, Money>, FixedPoint.Round<Map<CorporationId, Money>>> round) {
            Money held = getRequired(from, target);
            var settled = FixedPoint.exactly(Map.copyOf(from), ROUNDS, payouts -> {
                var next = round.apply(payouts);
                var holding = new LinkedHashMap<>(next.value());
                holding.put(target, held);
                Money changed = Money.ZERO;
                for (var e : holding.entrySet()) {
                    changed = changed.max(
                            e.getValue().minus(getRequired(payouts, e.getKey())).abs());
                }
                return FixedPoint.Round.of(Map.copyOf(holding), changed);
            });
            return settled.convergence().settled() ? settled.value() : null;
        }

        private Money undistributedOf(
                CorporateTaxRequest request,
                Map<CorporationId, Money> payouts,
                CorporationId id,
                Function<CorporateTaxRequest, CorporateTaxResponse> evaluate) {
            var paid = paying(request, payouts);
            return getRequired(DefaultCorporateTaxCalculator.undistributed(paid, evaluate.apply(paid)), id);
        }

        /**
         * Tries payouts {@code dollars} more for one corporation where its refund lines rise there; empty where they
         * don't, or that isn't all it has (it pays less than the try once settled, or a corporation it is wound up into
         * pays less).
         */
        @RequiredArgsConstructor
        private final class LargerPayout {

            private final CorporateTaxRequest request;
            private final List<CorporationId> ids;
            private final Found kept;
            private final CorporateTaxYear corporation;
            private final WindingUpRooms room;
            private final CorporateTax tax;
            private final Function<CorporateTaxRequest, CorporateTaxResponse> evaluate;
            private final Function<Map<CorporationId, Money>, FixedPoint.Round<Map<CorporationId, Money>>> round;

            private @Nullable Found tryDollarsMore(int dollars) {
                var id = corporation.getId();
                var windUp = corporation.getWindUp();
                Money tried = getRequired(kept.payouts(), id).plus(Money.of(dollars));
                // The split the rules give the payout tried, from the rooms of its filing at the payout kept.
                var split = corporation.withWindUp(split(windUp, room, WindingUp.deemedDividend(windUp, tried)));
                if (!WindingUp.refundsMore(split, tax, tried)) {
                    return null;
                }
                var value = settledFrom(tried);
                return value != null
                                && !getRequired(value.payouts(), id).isLessThan(tried)
                                && pays(request, value, kept, ids, id, evaluate)
                        ? value.toBuilder().dollarsMore(dollars).build()
                        : null;
            }

            /** The payouts settled from {@code kept.payouts()} with this corporation's at {@code start}. */
            private @Nullable Found settledFrom(Money start) {
                var from = new LinkedHashMap<>(kept.payouts());
                from.put(corporation.getId(), start);
                return found(request, ids, FixedPoint.exactly(Maps.copyOf(from), ROUNDS, round), evaluate, round);
            }
        }

        /**
         * {@link CorporateTaxPolicy.CarryBack#MOST_TAX_A_DOLLAR_FIRST}: for each corporation in the request's order
         * (subsidiaries before parents) that filed in at least one preceding year, its net capital loss and then its
         * non-capital loss, each of the year's own and left out of the request, each time carry back to the preceding
         * year returning the most net tax per dollar deducted, as much as it deducts, only where it returns some. The
         * net capital loss's carry-back is in the preceding years before the non-capital loss's is searched.
         */
        Policy<CorporateTaxRequest, CorporateTaxResponse> mostTaxADollarFirst() {
            return switch (request.getPolicy().getCarryBack()) {
                case MOST_TAX_A_DOLLAR_FIRST ->
                    Policy.Rule.of(
                            CorporateTaxPolicy.CarryBack.MOST_TAX_A_DOLLAR_FIRST.name(), this::mostTaxADollarFirst);
            };
        }

        private CorporateTaxRequest mostTaxADollarFirst(
                CorporateTaxRequest r, Function<CorporateTaxRequest, CorporateTaxResponse> evaluate) {
            var ids = carryingBack(r);
            if (ids.isEmpty() || preceding == null) {
                return r;
            }
            var noCarryBack = r.withCorporations(r.getCorporations().stream()
                    .map(c -> ids.contains(c.getId())
                            ? c.withClaims(c.getClaims()
                                    .withCarryBack(withNoneChosen(c.getClaims().getCarryBack())))
                            : c)
                    .toList());
            var currentResp = evaluate.apply(noCarryBack);
            var firstResp = currentResp;
            boolean anyLoss = ids.stream().anyMatch(id -> {
                var carryBack = CorporateTaxYear.get(r.getCorporations(), id)
                        .getClaims()
                        .getCarryBack();
                return Arrays.stream(LossesCarriedBack.Type.values())
                        .anyMatch(type -> !given(carryBack, type)
                                && ownLoss(getRequired(firstResp.corporations(), id), type)
                                        .isPositive());
            });
            if (!anyLoss) {
                return noCarryBack;
            }
            // The year's rate is its gains', which no carry-back changes: the year without one files it.
            var state = preceding.seedGiven(r, preceding.lossYearsRates(firstResp));
            var currentReq = noCarryBack;
            boolean anyChosenBefore = false;
            for (var id : ids) {
                if (anyChosenBefore) {
                    currentResp = evaluate.apply(currentReq);
                }
                var given = CorporateTaxYear.get(r.getCorporations(), id)
                        .getClaims()
                        .getCarryBack();
                for (var type : LossesCarriedBack.Type.values()) {
                    Money ownLoss = ownLoss(getRequired(currentResp.corporations(), id), type);
                    if (type == LossesCarriedBack.Type.NON_CAPITAL) {
                        Money forPartIV = Money.sum(given.nonCapitalLossesForPartIV().stream()
                                .map(Money::roundedToDollar)
                                .toList());
                        ownLoss = ownLoss.minus(forPartIV).atLeastZero();
                    }
                    if (given(given, type) || !ownLoss.isPositive()) {
                        continue;
                    }
                    var reworks = new HashMap<PrecedingFilings.Entry, PrecedingYears.TrialRework>();
                    var applied = com.jagsits.financial.common.CarryBack.search(
                            preceding.precedingYears(id),
                            _ -> true,
                            ownLoss,
                            (earlier, left) -> {
                                var rework = preceding.reworkThrough(earlier, id, type, left, state);
                                reworks.put(earlier, rework);
                                return com.jagsits.financial.common.CarryBack.Trial.builder()
                                        .used(rework.used())
                                        .saving(rework.saving())
                                        .build();
                            },
                            chosen -> {
                                state.addCarryBack(chosen.year(), id, type, chosen.used());
                                state.addOpenings(
                                        getRequired(reworks, chosen.year()).openings());
                            });
                    if (applied.isEmpty()) {
                        continue;
                    }
                    var byOffset = new HashMap<Integer, Money>();
                    applied.forEach(a -> byOffset.put(preceding.offset(id, a.year()), a.used()));
                    currentReq = withCarryBack(currentReq, id, type, byOffset);
                    anyChosenBefore = true;
                }
            }
            return currentReq;
        }

        /** {@code carryBack} with nil (explicitly) for each type it leaves out. */
        private static CarryBack withNoneChosen(CarryBack carryBack) {
            var none = carryBack;
            if (!carryBack.isCapitalGiven()) {
                none = none.withNoCapital();
            }
            if (!carryBack.isNonCapitalGiven()) {
                none = none.withNoNonCapital();
            }
            return none;
        }

        /** Each of a loss's three carry-back lines chosen, named for each preceding year {@code id} filed in. */
        private static void carryBackMade(
                List<ElectionMade> elections,
                PrecedingYears.Session preceding,
                CorporationId id,
                String policy,
                List<String> names,
                List<Money> amounts) {
            for (int offset = 1; offset <= CarryBackWindow.YEARS; offset++) {
                if (preceding.target(id, offset).isPresent()) {
                    elections.add(ElectionMade.builder()
                            .election(names.get(offset - 1))
                            .amount(amounts.get(offset - 1))
                            .policy(policy)
                            .build());
                }
            }
        }

        /**
         * Each election chosen named in its corporation's elections, innermost first, and each payout chosen warned of
         * where the rounds didn't settle.
         */
        CorporateTaxResponse reported(
                CorporateTaxRequest request, CorporateTaxRequest complete, CorporateTaxResponse response) {
            var claimed = claiming(request);
            var credited = crediting(request);
            var deducted = deducting(request);
            var paid = chosen(request);
            var carriedBack = carryingBack(request);
            var split = unsplit(request);
            boolean lossesElected = request.getCorporations().stream()
                    .anyMatch(c ->
                            c.getSubsidiaryDistributions().stream().anyMatch(d -> unelected(c, d, request.getYear())));
            if (claimed.isEmpty()
                    && !lossesElected
                    && credited.isEmpty()
                    && unbumped(request).isEmpty()
                    && unbumpedShares(request).isEmpty()
                    && split.isEmpty()
                    && deducted.isEmpty()
                    && paid.isEmpty()
                    && carriedBack.isEmpty()
                    && request.getCorporations().stream()
                            .allMatch(ElectingCorporateTaxCalculator::instalmentsElected)) {
                return response;
            }
            var policy = request.getPolicy();
            var taxes = new LinkedHashMap<>(response.corporations());
            for (var id : response.corporations().keySet()) {
                var tax = getRequired(taxes, id);
                var elections = new ArrayList<>(tax.elections());
                var warnings = new ArrayList<Warning>(tax.warnings());
                if (claimed.contains(id)) {
                    var left = Unclaimed.of(CorporateTaxYear.get(request.getCorporations(), id), request.getYear());
                    var claims =
                            CorporateTaxYear.get(complete.getCorporations(), id).getClaims();
                    if (left.capitalLosses()) {
                        elections.add(
                                rule(CAPITAL_LOSSES, claims.findCapitalLosses().orElseThrow(), policy));
                    }
                    if (left.donations()) {
                        elections.add(rule(DONATIONS, claims.findDonations().orElseThrow(), policy));
                    }
                    if (left.nonCapitalLosses()) {
                        elections.add(rule(
                                NON_CAPITAL_LOSSES,
                                claims.findNonCapitalLosses().orElseThrow(),
                                policy));
                    }
                }
                if (credited.contains(id)) {
                    elections.add(ElectionMade.builder()
                            .election(FOREIGN_TAX_CREDIT)
                            .amount(tax.federal().nonBusinessForeignTaxCredit())
                            .policy(policy.getForeignTaxCredit().name())
                            .build());
                }
                if (deducted.contains(id)) {
                    elections.add(ElectionMade.builder()
                            .election(FOREIGN_TAX_DEDUCTION)
                            .amount(tax.foreignTaxDeduction())
                            .policy(policy.getForeignTaxDeduction().name())
                            .build());
                }
                if (paid.contains(id)) {
                    elections.add(ElectionMade.builder()
                            .election(PAYOUT)
                            .amount(tax.getWindUp().fundsDistributed())
                            .policy(policy.getWindUpPayout().name())
                            .build());
                    if (convergence != null && !convergence.settled()) {
                        warnings.add(Solver.WIND_UP.notSettled(request.getYear(), List.of(id), convergence));
                    }
                }
                if (carriedBack.contains(id) && preceding != null) {
                    var asked = CorporateTaxYear.get(request.getCorporations(), id)
                            .getClaims()
                            .getCarryBack();
                    String carryPolicy = policy.getCarryBack().name();
                    if (!asked.isCapitalGiven() && tax.netCapitalLoss().isPositive()) {
                        var cap = tax.schedule4().capital();
                        carryBackMade(
                                elections,
                                preceding,
                                id,
                                carryPolicy,
                                List.of(CARRY_BACK_FIRST, CARRY_BACK_SECOND, CARRY_BACK_THIRD),
                                List.of(
                                        cap.carryBackToFirstYear(),
                                        cap.carryBackToSecondYear(),
                                        cap.carryBackToThirdYear()));
                    }
                    if (!asked.isNonCapitalGiven() && tax.nonCapitalLoss().isPositive()) {
                        var lines = tax.schedule4().nonCapital();
                        carryBackMade(
                                elections,
                                preceding,
                                id,
                                carryPolicy,
                                List.of(
                                        NON_CAPITAL_CARRY_BACK_FIRST,
                                        NON_CAPITAL_CARRY_BACK_SECOND,
                                        NON_CAPITAL_CARRY_BACK_THIRD),
                                List.of(
                                        lines.carryBackToFirstYear(),
                                        lines.carryBackToSecondYear(),
                                        lines.carryBackToThirdYear()));
                    }
                }
                var set = CorporateTaxYear.get(complete.getCorporations(), id);
                if (split.contains(id)) {
                    elections.addAll(splitMade(
                            CorporateTaxYear.get(request.getCorporations(), id).getWindUp(),
                            set.getWindUp(),
                            tax.getWindUp(),
                            policy));
                }
                for (var of : unbumped(request)) {
                    if (of.parent().equals(id)) {
                        elections.add(ElectionMade.builder()
                                .election(BUMP)
                                .amount(set.getWindUp()
                                        .getSubsidiaries()
                                        .get(of.subsidiary())
                                        .findBumpDesignated()
                                        .orElseThrow())
                                .policy(policy.getBumpDesignation().name())
                                .build());
                    }
                }
                for (var of : unbumpedShares(request)) {
                    var windUp = CorporateTaxYear.get(complete.getCorporations(), of.corporation())
                            .getWindUp();
                    if (windUp.findParent().filter(id::equals).isPresent()) {
                        elections.add(ElectionMade.builder()
                                .election(BUMP)
                                .amount(windUp.getSharesDistributed()
                                        .get(of.distribution())
                                        .findBumpDesignated()
                                        .orElseThrow())
                                .policy(policy.getBumpDesignation().name())
                                .build());
                    }
                }
                var left = CorporateTaxYear.get(request.getCorporations(), id);
                for (var distribution : left.getSubsidiaryDistributions()) {
                    if (unelected(left, distribution, request.getYear())) {
                        elections.add(option(
                                LOSSES_TO_PRECEDING_YEAR,
                                "true",
                                policy.getLossesToPrecedingYear().name()));
                    }
                }
                elections.addAll(instalments(
                        CorporateTaxYear.get(request.getCorporations(), id),
                        CorporateTaxYear.get(complete.getCorporations(), id),
                        tax.payments(),
                        policy));
                taxes.put(id, tax.withElections(elections).withWarnings(warnings));
            }
            return response.withCorporations(taxes);
        }

        /** The capital dividend, the eligible designation and the s. 184(3) election, each left out where a deemed dividend is paid. */
        private static List<ElectionMade> splitMade(
                WindUpYear left, WindUpYear set, WindUpPaidOut out, CorporateTaxPolicy policy) {
            var made = new ArrayList<ElectionMade>();
            if (!out.fundsDistributed().minus(out.paidUpCapitalReturned()).isPositive()) {
                return made;
            }
            if (left.findCapitalDividendElected().isEmpty()) {
                made.add(ElectionMade.builder()
                        .election(CAPITAL_DIVIDEND)
                        .amount(set.findCapitalDividendElected().orElseThrow())
                        .policy(policy.getCapitalDividend().name())
                        .build());
            }
            if (left.findEligibleDividendDesignated().isEmpty()) {
                made.add(ElectionMade.builder()
                        .election(ELIGIBLE_DESIGNATION)
                        .amount(set.findEligibleDividendDesignated().orElseThrow())
                        .policy(policy.getEligibleDesignation().name())
                        .build());
            }
            if (left.findSeparateDividend().isEmpty()) {
                made.add(option(
                        SEPARATE_DIVIDEND,
                        String.valueOf(set.separateDividendElected()),
                        policy.getSeparateDividend().name()));
            }
            return made;
        }

        /** The frequency where it was left out, and each option left out where instalments are required. */
        private List<ElectionMade> instalments(
                CorporateTaxYear left, CorporateTaxYear set, InstalmentSchedule payments, CorporateTaxPolicy policy) {
            var made = new ArrayList<ElectionMade>();
            if (left.findInstalments().isEmpty()) {
                made.add(option(
                        INSTALMENT_FREQUENCY,
                        payments.frequency().name(),
                        policy.getInstalmentFrequency().name()));
            }
            var federal = set.findInstalmentOption().orElseThrow();
            if (left.findInstalmentOption().isEmpty() && payments.federalInstalmentsRequired()) {
                made.add(option(
                        INSTALMENT_OPTION,
                        federal.name(),
                        policy.getInstalmentOption().name()));
            }
            if (left.findProvincialInstalments()
                            .flatMap(ProvincialInstalments::findInstalmentOption)
                            .isEmpty()
                    && payments.provincialInstalmentsRequired()) {
                made.add(option(
                        pure.province(set.getProvince()).instalmentOptionElection(),
                        set.findProvincialInstalments()
                                .flatMap(ProvincialInstalments::findInstalmentOption)
                                .orElseThrow()
                                .name(),
                        policy.getProvincialInstalmentOption().name()));
            }
            return made;
        }

        private static ElectionMade option(String election, String option, String policy) {
            return ElectionMade.builder()
                    .election(election)
                    .option(option)
                    .policy(policy)
                    .build();
        }

        private static ElectionMade rule(String election, Money claimed, CorporateTaxPolicy policy) {
            return ElectionMade.builder()
                    .election(election)
                    .amount(claimed)
                    .policy(policy.getLossAndGiftClaims().name())
                    .build();
        }

        /** The foreign tax line 407 leaves, at the dollar of line 632's claim. */
        private static Money foreignTaxLeft(CorporateTaxYear c) {
            return c.getInvestmentIncome()
                    .getForeignNonBusinessTaxPaid()
                    .minus(c.getClaims()
                            .findForeignNonBusinessIncomeTaxDeducted()
                            .orElse(Money.ZERO))
                    .atLeastZero()
                    .roundedToDollar();
        }

        /** The foreign tax neither credit took off the tax: the province's line 408 only as far as its tax went. */
        private static Money unusedForeignTax(CorporateTaxYear c, CorporateTax tax) {
            var provincial = tax.provincial();
            Money provincialUsed = provincial
                    .basicTax()
                    .minus(provincial.smallBusinessDeduction())
                    .atLeastZero()
                    .min(provincial.nonBusinessForeignTaxCredit());
            return c.getInvestmentIncome()
                    .getForeignNonBusinessTaxPaid()
                    .minus(tax.federal().nonBusinessForeignTaxCredit())
                    .minus(provincialUsed);
        }

        private static Money partI(CorporateTax tax) {
            return tax.federal().total().plus(tax.provincial().total());
        }
    }
}
