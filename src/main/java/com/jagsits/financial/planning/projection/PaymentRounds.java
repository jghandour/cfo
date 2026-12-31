package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.FixedPoint;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.planning.common.RoundChange;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.SharesAtDeaths;
import com.jagsits.financial.planning.corporation.projector.ClosingFreezeClasses;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import com.jagsits.financial.planning.projection.trust.TrustDividendsPaid;
import com.jagsits.financial.planning.shareholder.ClassDividendPayouts.NonEligibleShares;
import com.jagsits.financial.planning.shareholder.SharesAtFirstDeath;
import com.jagsits.financial.planning.shareholder.SharesAtLastDeath;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The plan run until every corporation pays what's asked of it. A corporation that couldn't pay a person all of a
 * salary or dividend pays them what it could: the incomes are worked out again with that paid (their CPP, EI and
 * withholding with them) and the plan run again; and one the household drew on that then couldn't pay what it owes has
 * that year's draws capped ({@link DrawLimits}) and the plan run again; and a trust it couldn't pay all of a dividend
 * has its payouts decided on what it was paid ({@link TrustDividendsPaid}) and the plan run again.
 *
 * <p>Which loop owns which state: the trust rounds own what the trusts paid and earned (TrustRoundState),
 * immutable, and call these rounds once each. These rounds own what they carry from one run of the plan to the next,
 * made afresh for the first trust round and handed by each settling to the next ({@link Left}), so a later trust round
 * runs the plan once where it moves none of it, not every round over: the payments' caps (each with its ceiling, its last move and whether
 * it turned) and {@link Carried}, which stays mutable because the runs write it as they go: the funding tightens the
 * draw limits ({@link LockstepFunding}), the corporate projector's rounds record what they quoted the CDA with in the
 * elections; between runs these rounds recap the trusts' dividends, the closings' payouts and the elections. The
 * corporations' own rounds (each year's tax payments, a wind-up's dividends) keep theirs within the year; the lockstep
 * funding has no rounds, only the draw limits it writes.
 */
final class PaymentRounds {

    static final int MOST_ROUNDS = 8;

    /**
     * A run of the plan with these incomes and what the rounds carry: the household's draws on a corporation held to the
     * limits, and the class dividends out of pools paid as the payers elect.
     */
    @FunctionalInterface
    interface Run {
        Round run(PlanIncomes incomes, Carried carried);
    }

    /**
     * What the rounds carry from one run of the plan to the next, theirs alone (made afresh for the first settling), written
     * by the runs as they go and recapped between them.
     *
     * @param drawLimits     the most the household may draw on a corporation in a year, tightened by the funding
     * @param elections      the dividends past their payers' pools elected, and the CDA the corporations' rounds quoted
     * @param trustDividends what the trusts were paid of the dividends declared to them
     * @param closingPayouts what each closing pays its freeze classes
     * @param firstDeaths    the first deaths' shares the spouses take, where the calculator is asked
     * @param earlierRedemptions the earlier estates' shares the corporations they hold part of redeem
     * @param reassessedAcross the returns reassessed across year ends, and those whose reassessment turned
     */
    @Builder(toBuilder = true)
    record Carried(
            DrawLimits drawLimits,
            DividendElections elections,
            TrustDividendsPaid trustDividends,
            ClosingPayouts closingPayouts,
            FirstDeaths firstDeaths,
            EarlierRedemptions earlierRedemptions,
            YearsReassessedAcross reassessedAcross) {
        Carried {
            requireNonNull(reassessedAcross);
            requireNonNull(drawLimits);
            requireNonNull(elections);
            requireNonNull(trustDividends);
            requireNonNull(closingPayouts);
            requireNonNull(firstDeaths);
            requireNonNull(earlierRedemptions);
        }

        /** What the deaths' shares became, as the rounds carry them (Shareholders). */
        SharesAtDeaths atDeaths() {
            return SharesAtDeaths.builder()
                    .inherited(firstDeaths.inherited())
                    .redeemed(earlierRedemptions.redeemed())
                    .build();
        }

        Carried copy() {
            return Carried.builder()
                    .drawLimits(drawLimits.copy())
                    .elections(elections.copy())
                    .trustDividends(trustDividends.copy())
                    .closingPayouts(closingPayouts.copy())
                    .firstDeaths(firstDeaths.copy())
                    .earlierRedemptions(earlierRedemptions.copy())
                    .reassessedAcross(reassessedAcross.copy())
                    .build();
        }
    }

    /** The earlier estates' redemptions as a run leaves them (PlanEstates.earlierRedemptions). */
    @FunctionalInterface
    interface EarlierRedemptionsOf {
        Map<Year, SharesAtLastDeath.Result> of(
                Round round, SharesAtDeaths atDeaths, Map<CorporationId, PlanEstates.HeldRedemption> held);
    }

    /** The first deaths' shares the spouses take as a run leaves them (PlanEstates.firstDeaths). */
    @FunctionalInterface
    interface FirstDeathsOf {
        Map<PersonId, SharesAtFirstDeath.Result> of(PlanRun run, HouseholdTax householdTax, FirstDeaths booked);
    }

    /**
     * The incomes worked out again, each payment as far as its payer could pay it and its declared eligible or capital
     * dividends as far as it elects to pay them as non-eligible.
     */
    @FunctionalInterface
    interface Rework {
        PlanIncomes incomes(Map<IncomeId, Map<LocalDate, Money>> paidCaps, NonEligibleShares nonEligible);
    }

    @Builder(toBuilder = true)
    record Round(PlanIncomes incomes, HouseholdTax householdTax, PlanRun run, RoundChange change) {
        Round {
            requireNonNull(incomes);
            requireNonNull(householdTax);
            requireNonNull(run);
            requireNonNull(change);
        }
    }

    /**
     * The last round, and what the rounds leave to warn of.
     *
     * @param dividendElections the declared dividends a payer elected to pay as non-eligible
     * @param unsettled         the rounds' last change, when they ran out before every corporation paid what's asked
     * @param firstDeaths       the first deaths' shares the spouses take, as the last run was given them
     * @param earlierRedemptions the earlier estates' shares redeemed, as the last run was given them
     */
    @Builder(toBuilder = true)
    record Settled(
            PlanIncomes incomes,
            HouseholdTax householdTax,
            PlanRun run,
            TrustDividendsPaid trustDividends,
            UnpaidIncomes unpaid,
            List<Warning> dividendElections,
            List<Warning> unsettled,
            FirstDeaths firstDeaths,
            EarlierRedemptions earlierRedemptions,
            Left left) {
        Settled {
            requireNonNull(incomes);
            requireNonNull(householdTax);
            requireNonNull(run);
            requireNonNull(trustDividends);
            requireNonNull(unpaid);
            dividendElections = List.copyOf(dividendElections);
            unsettled = List.copyOf(unsettled);
            requireNonNull(firstDeaths);
            requireNonNull(earlierRedemptions);
            requireNonNull(left);
        }

        /** What the deaths' shares became, as the last run was given them (Shareholders). */
        SharesAtDeaths atDeaths() {
            return SharesAtDeaths.builder()
                    .inherited(firstDeaths.inherited())
                    .redeemed(earlierRedemptions.redeemed())
                    .build();
        }
    }

    @Builder(toBuilder = true)
    record PaymentKey(IncomeId incomeId, LocalDate date) {
        PaymentKey {
            requireNonNull(incomeId);
            requireNonNull(date);
        }
    }

    /**
     * What a settling leaves the next one to start from (the trust rounds' next run of the plan), its alone from then:
     * the payments' caps, what the rounds carried and the incomes the last run ran with. The next settling's first run
     * is then one more round of these, which changes nothing where the trusts' round moved none of them. What it
     * settles on is held to the same test as any settling's (a run that leaves nothing to change); a cap, a draw limit
     * or a capital election that only tightens keeps what an earlier trust round set, as it keeps an earlier run's.
     */
    @Builder
    record Left(
            @SharedMutable("handed to the next trust round's PaymentRounds.settle, which updates it in place")
            Map<IncomeId, Map<LocalDate, Money>> paidCaps,

            @SharedMutable("handed to the next trust round's PaymentRounds.settle, which updates it in place")
            Map<PaymentKey, Money> ceilings,

            @SharedMutable("handed to the next trust round's PaymentRounds.settle, which updates it in place")
            Map<PaymentKey, Money> moves,

            @SharedMutable("handed to the next trust round's PaymentRounds.settle, which updates it in place")
            Set<PaymentKey> turning,

            Carried carried,
            PlanIncomes incomes) {
        Left {
            requireNonNull(paidCaps);
            requireNonNull(ceilings);
            requireNonNull(moves);
            requireNonNull(turning);
            requireNonNull(carried);
            requireNonNull(incomes);
        }

        Left copy() {
            return copyWithIncomes(incomes);
        }

        Left copyWithIncomes(PlanIncomes replacement) {
            var capsCopy = new HashMap<IncomeId, Map<LocalDate, Money>>(paidCaps.size());
            paidCaps.forEach((id, byDate) -> capsCopy.put(id, new HashMap<>(byDate)));
            return Left.builder()
                    .paidCaps(capsCopy)
                    .ceilings(new HashMap<>(ceilings))
                    .moves(new HashMap<>(moves))
                    .turning(new HashSet<>(turning))
                    .carried(carried.copy())
                    .incomes(replacement)
                    .build();
        }
    }

    private PaymentRounds() {}

    @Builder(toBuilder = true)
    record Inputs(
            DatedPlan plan,
            PlanIncomes declared,
            Run run,
            Rework rework,
            @Nullable BiFunction<PlanRun, SharesAtDeaths, Map<CorporationId, ClosingFreezeClasses>> closingFreezes,
            @Nullable FirstDeathsOf firstDeaths,
            @Nullable EarlierRedemptionsOf earlierRedemptions,
            @Nullable Left from,
            @Nullable Consumer<RoundChange> onChange,
            boolean discoveryOnly) {
        Inputs {
            requireNonNull(plan);
            requireNonNull(declared);
            requireNonNull(run);
            requireNonNull(rework);
        }
    }

    static Settled settle(Inputs request) {
        var plan = request.plan();
        var declared = request.declared();
        var run = request.run();
        var rework = request.rework();
        var closingFreezes = request.closingFreezes();
        var firstDeaths = request.firstDeaths();
        var earlierRedemptions = request.earlierRedemptions();
        var from = request.from();
        var onChange = request.onChange();
        var given = plan.request();
        var declaredPayments = payments(declared.years()).keySet();
        var paidCaps = from != null ? from.paidCaps() : new HashMap<IncomeId, Map<LocalDate, Money>>();
        var ceilings = from != null ? from.ceilings() : new HashMap<PaymentKey, Money>();
        var moves = from != null ? from.moves() : new HashMap<PaymentKey, Money>();
        var turning = from != null ? from.turning() : new HashSet<PaymentKey>();
        var carried = from != null
                ? from.carried()
                : Carried.builder()
                        .drawLimits(new DrawLimits())
                        .elections(new DividendElections())
                        .trustDividends(new TrustDividendsPaid(given.getTrusts()))
                        .closingPayouts(new ClosingPayouts())
                        .firstDeaths(new FirstDeaths())
                        .earlierRedemptions(new EarlierRedemptions(EarlierEstates.redeemedHolders(
                                given, plan.events(), plan.timeline().getLastYear())))
                        .reassessedAcross(new YearsReassessedAcross())
                        .build();
        var elections = carried.elections();
        // Each run kept with the first deaths and redemptions it was given: a recap replaces them after it, the last
        // one's included.
        Function<PlanIncomes, Ran> runWith = incomes -> {
            var ranWith = carried.firstDeaths().copy();
            var redeemedWith = carried.earlierRedemptions().copy();
            return Ran.builder()
                    .round(run.run(incomes, carried))
                    .firstDeaths(ranWith)
                    .earlierRedemptions(redeemedWith)
                    .build();
        };
        var first = runWith.apply(from != null ? from.incomes() : declared);
        if (request.discoveryOnly()) {
            var last = first.round();
            var recapped = recap(last, paidCaps, ceilings, moves, turning, declaredPayments);
            var elected =
                    elections.elect(last.run().corporations(), last.incomes().corporateFlows());
            var closingChange = carried.closingPayouts()
                    .recap(
                            last.run(),
                            plan,
                            closingFreezes == null ? null : () -> closingFreezes.apply(last.run(), carried.atDeaths()));
            var firstDeathsChange = firstDeaths == null
                    ? RoundChange.NONE
                    : carried.firstDeaths()
                            .recap(firstDeaths.of(last.run(), last.householdTax(), carried.firstDeaths()));
            var redemptionsChange = earlierRedemptions == null
                    ? RoundChange.NONE
                    : carried.earlierRedemptions()
                            .recap(elections, held -> earlierRedemptions.of(last, carried.atDeaths(), held));
            var change = recapped.plus(carried.drawLimits().tightened())
                    .plus(elected)
                    .plus(carried.trustDividends().recap(last.run()))
                    .plus(closingChange)
                    .plus(firstDeathsChange)
                    .plus(redemptionsChange)
                    .plus(carried.reassessedAcross().recap(last.run().corporations()));
            var nextIncomes = change.largest().isZero()
                            || (recapped.years().isEmpty() && elected.years().isEmpty())
                    ? last.incomes()
                    : rework.incomes(paidCaps, elections);
            if (!change.largest().isZero() && onChange != null) {
                onChange.accept(change);
            }
            var convergence = change.largest().isZero()
                    ? Convergence.NONE
                    : Convergence.builder()
                            .measure(Convergence.Measure.LAST_CHANGE)
                            .steps(1)
                            .limit(1)
                            .missed(change.largest())
                            .build();
            return Settled.builder()
                    .incomes(last.incomes())
                    .householdTax(last.householdTax())
                    .run(last.run())
                    .trustDividends(carried.trustDividends())
                    .unpaid(
                            paidCaps.isEmpty()
                                    ? UnpaidIncomes.NONE
                                    : UnpaidIncomes.of(
                                            given.getIncomes(),
                                            declared.years(),
                                            last.incomes().years(),
                                            last.incomes().arrears()))
                    .dividendElections(
                            elections.warnings(id -> given.getCorporation(id).displayName()))
                    .unsettled(unsettled(given, last.toBuilder().change(change).build(), convergence))
                    .firstDeaths(first.firstDeaths())
                    .earlierRedemptions(first.earlierRedemptions())
                    .left(Left.builder()
                            .paidCaps(paidCaps)
                            .ceilings(ceilings)
                            .moves(moves)
                            .turning(turning)
                            .carried(carried)
                            .incomes(nextIncomes)
                            .build())
                    .build();
        }
        // Each round pays and draws less, and so can leave a corporation short again (a drawdown drawing on it for what
        // the household no longer receives): the rounds' last short payment or draw stays a shortfall.
        var settled = FixedPoint.run(first, MOST_ROUNDS - 1, ran -> {
            var last = ran.round();
            var recapped = recap(last, paidCaps, ceilings, moves, turning, declaredPayments);
            var elected =
                    elections.elect(last.run().corporations(), last.incomes().corporateFlows());
            var closingChange = carried.closingPayouts()
                    .recap(
                            last.run(),
                            plan,
                            closingFreezes == null ? null : () -> closingFreezes.apply(last.run(), carried.atDeaths()));
            var firstDeathsChange = firstDeaths == null
                    ? RoundChange.NONE
                    : carried.firstDeaths()
                            .recap(firstDeaths.of(last.run(), last.householdTax(), carried.firstDeaths()));
            // The redemptions worked from the run as it was given them: its death years' close, and the
            // eligible
            // parts its year ends found excessive, as elected.
            var redemptionsChange = earlierRedemptions == null
                    ? RoundChange.NONE
                    : carried.earlierRedemptions()
                            .recap(elections, held -> earlierRedemptions.of(last, carried.atDeaths(), held));
            var change = recapped.plus(carried.drawLimits().tightened())
                    .plus(elected)
                    .plus(carried.trustDividends().recap(last.run()))
                    .plus(closingChange)
                    .plus(firstDeathsChange)
                    .plus(redemptionsChange)
                    .plus(carried.reassessedAcross().recap(last.run().corporations()));
            if (change.largest().isZero()) {
                return FixedPoint.Round.of(ran, change.largest());
            }
            if (onChange != null) {
                onChange.accept(change);
            }
            var incomes = recapped.years().isEmpty() && elected.years().isEmpty()
                    ? last.incomes()
                    : rework.incomes(paidCaps, elections);
            var next = runWith.apply(incomes);
            return FixedPoint.Round.of(
                    next.toBuilder()
                            .round(next.round().toBuilder().change(change).build())
                            .build(),
                    change.largest());
        });
        var last = settled.value().round();
        return Settled.builder()
                .incomes(last.incomes())
                .householdTax(last.householdTax())
                .run(last.run())
                .trustDividends(carried.trustDividends())
                .unpaid(
                        paidCaps.isEmpty()
                                ? UnpaidIncomes.NONE
                                : UnpaidIncomes.of(
                                        given.getIncomes(),
                                        declared.years(),
                                        last.incomes().years(),
                                        last.incomes().arrears()))
                .dividendElections(
                        elections.warnings(id -> given.getCorporation(id).displayName()))
                .unsettled(unsettled(given, last, settled.convergence()))
                .firstDeaths(settled.value().firstDeaths())
                .earlierRedemptions(settled.value().earlierRedemptions())
                .left(Left.builder()
                        .paidCaps(paidCaps)
                        .ceilings(ceilings)
                        .moves(moves)
                        .turning(turning)
                        .carried(carried)
                        .incomes(last.incomes())
                        .build())
                .build();
    }

    /** A run of the plan, and the first deaths and redemptions it was given (Settled). */
    @Builder(toBuilder = true)
    private record Ran(Round round, FirstDeaths firstDeaths, EarlierRedemptions earlierRedemptions) {
        private Ran {
            requireNonNull(round);
            requireNonNull(firstDeaths);
            requireNonNull(earlierRedemptions);
        }
    }

    /**
     * Where the rounds ran out, their last change and the capital dividends past the CDA the last run paid unelected;
     * and, settled or not, the reassessments across year ends the last run booked (one that turned, or the limit's).
     */
    private static List<Warning> unsettled(ProjectionRequest given, Round last, Convergence convergence) {
        var reassessed = YearsReassessedAcross.warnings(last.run().corporations(), MOST_ROUNDS);
        if (convergence.settled()) {
            return reassessed;
        }
        var warnings = new ArrayList<Warning>();
        warnings.addAll(reassessed);
        warnings.add(Solver.PAYMENTS.notSettled(
                last.change().firstYear(),
                given.getCorporations().stream().map(Corporation::getId).toList(),
                convergence));
        warnings.addAll(DividendElections.pastCdaUnelected(
                last.run().corporations(), id -> given.getCorporation(id).displayName()));
        return warnings;
    }

    private static Map<PaymentKey, Money> payments(List<IncomeYear> years) {
        var payments = new HashMap<PaymentKey, Money>();
        years.forEach(y -> y.payments().forEach(p -> {
            if (p.incomeId() != null) {
                payments.merge(
                        PaymentKey.builder()
                                .incomeId(p.incomeId())
                                .date(p.date())
                                .build(),
                        p.gross(),
                        Money::plus);
            }
        }));
        return payments;
    }

    private static Set<PaymentKey> dividends(List<IncomeYear> years) {
        var dividends = new HashSet<PaymentKey>();
        years.forEach(y -> y.payments().forEach(p -> {
            if (p.incomeId() != null && p.type().character().findDividendType().isPresent()) {
                dividends.add(PaymentKey.builder()
                        .incomeId(p.incomeId())
                        .date(p.date())
                        .build());
            }
        }));
        return dividends;
    }

    /**
     * What a round's payments cap, each at its asked amount scaled by the share of its cost (the CPP and withholdings
     * with it, which don't grow in step) its payer could cover: lower for a payment it couldn't pay, and for one capped
     * before, higher when it had room to spare, never above the most it was asked. A salary's arrears asked on a date
     * the incomes as declared don't pay are capped at what they asked, now known.
     *
     * <p>The rounds still converge: a cap moves only to the amount whose cost the payer's room covers, so a round that
     * leaves the cost equal to the room changes nothing (a share of one), the cap is held between 0 and the amount
     * asked, and {@link #MOST_ROUNDS} ends a run that keeps moving, as it did when caps only lowered.
     */
    private static RoundChange recap(
            Round round,
            Map<IncomeId, Map<LocalDate, Money>> caps,
            Map<PaymentKey, Money> ceilings,
            Map<PaymentKey, Money> moves,
            Set<PaymentKey> turning,
            Set<PaymentKey> declared) {
        var change = RoundChange.NONE;
        var asked = payments(round.incomes().years());
        var dividends = dividends(round.incomes().years());
        for (var p : round.run().corporations().stream()
                .flatMap(y -> y.allRows())
                .flatMap(c -> c.paymentRooms().stream())
                .toList()) {
            var key = PaymentKey.builder().incomeId(p.incomeId()).date(p.date()).build();
            Money uncapped = getRequired(asked, key);
            boolean isShort = p.affordableShare().compareTo(Rate.ONE) < 0;
            Money known = caps.getOrDefault(p.incomeId(), Map.of()).get(p.date());
            // Only a salary is raised: a dividend costs what it is, and raising one left its payer short again each
            // round.
            if (!isShort && (known == null || dividends.contains(key))) {
                continue;
            }
            // A payment is in cents: the cents its payer can pay of it, no more than it was ever asked.
            Money cap = uncapped.times(p.affordableShare())
                    .toMoney(Precision.CENTS, RoundingMode.DOWN)
                    .min(ceilings.getOrDefault(key, uncapped));
            // Once a cap turns back (it rose after falling, or fell after rising), the rounds are at what moves it a
            // step at a time (a return's whole-dollar lines): it only falls from then, so they end.
            if (known != null && !cap.equals(known)) {
                Money moved = cap.minus(known);
                Money before = moves.get(key);
                if (turning.contains(key) || (before != null && before.isPositive() != moved.isPositive())) {
                    turning.add(key);
                    cap = cap.min(known);
                }
                moves.put(key, moved);
            }
            ceilings.putIfAbsent(key, uncapped);
            change = change.plus(cap(caps, p.incomeId(), p.date(), cap, uncapped));
        }
        for (var entry : asked.entrySet()) {
            if (!declared.contains(entry.getKey())
                    && !caps.getOrDefault(entry.getKey().incomeId(), Map.of())
                            .containsKey(entry.getKey().date())) {
                ceilings.putIfAbsent(entry.getKey(), entry.getValue());
                change = change.plus(
                        cap(caps, entry.getKey().incomeId(), entry.getKey().date(), entry.getValue(), Money.ZERO));
            }
        }
        return change;
    }

    /**
     * A payment's cap, set when it differs from the last, and by how much it changed against it, else {@code uncapped}.
     */
    private static RoundChange cap(
            Map<IncomeId, Map<LocalDate, Money>> caps, IncomeId incomeId, LocalDate date, Money cap, Money uncapped) {
        var dates = caps.computeIfAbsent(incomeId, _ -> new HashMap<>());
        Money known = dates.get(date);
        if (cap.equals(known)) {
            return RoundChange.NONE;
        }
        dates.put(date, cap);
        return RoundChange.of(
                Year.from(date), (known == null ? uncapped : known).minus(cap).abs());
    }
}
