package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.Predicate;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The pieces a pension split's range is cut into, on each of which the couple's tax is convex in the split
 * (docs/model/personal-tax.md, Pension split stability): cut wherever either spouse's return passes one of its
 * {@link RateChange}s, and wherever minimum tax starts or stops applying to it (ITA s. 127.5; with it a province's tax
 * may jump). A cut is the first whole cent of the split at which the return is past it, found on the return's own
 * lines, so a level on line 23600 or 26000 maps to a split through the lines before it. A piece where a return's s.
 * 20(12) deduction may move with the split is convex all the same where the return meets the proof's conditions
 * ({@link Side#deductionBound}), on a noise of its own; else it is marked for the fallback ({@link
 * PensionSplitSearch.Fallback}).
 */
final class PensionSplitPieces {

    private PensionSplitPieces() {}

    /** The couple's two returns at one split: each claimed income and its filed return. */
    @Builder(toBuilder = true)
    record CoupleReturns(
            TaxpayerIncome giverIncome, PersonalTax giver, TaxpayerIncome receiverIncome, PersonalTax receiver) {

        CoupleReturns {
            requireNonNull(giverIncome);
            requireNonNull(giver);
            requireNonNull(receiverIncome);
            requireNonNull(receiver);
        }
    }

    /**
     * A level on a figure read from both returns at which the couple's tax stops being convex or jumps as the split
     * moves, found by the same guess-and-halve search as {@link RateChange}.
     *
     * @param phase     which pass cuts this level ({@link Phase#CLAIM} when omitted)
     * @param provision the rule the level is of, as a message names it
     * @param line      the figure read from the couple's two returns, moving one way with the split on its pass's
     *     sub-pieces
     * @param level     the line's value at the change: past it where the line is at least the level
     * @param when      where the change applies only under a condition on the sub-piece's two ends {@code (atFirst,
     *     atLast)}; null always
     * @param guide     a line moving with the split throughout and its value about the change, where {@code line} holds
     *     still on one side; null where {@code line} itself moves
     */
    @Builder(toBuilder = true)
    record CoupleChange(
            @Nullable Phase phase,
            String provision,
            Function<CoupleReturns, Money> line,
            Money level,
            @Nullable BiPredicate<CoupleReturns, CoupleReturns> when,
            @Nullable Guide guide) {

        /** The order in which couple-level cuts are searched so each pass's lines are monotone on every sub-piece. */
        enum Phase {
            /** Jumps and structural boundaries cut across the full range first. */
            JUMP,
            /** Claim falls and switches cut on each {@link #JUMP} sub-piece. */
            CLAIM,
            /** Inner claim slope kinks cut on each {@link #CLAIM} sub-piece (such as Schedule 2's reduction start). */
            CLAIM_INNER,
            /** Tax- and credit-balance levels cut on each {@link #CLAIM_INNER} sub-piece. */
            BALANCE
        }

        CoupleChange {
            phase = phase == null ? Phase.CLAIM : phase;
            requireNonNull(provision);
            requireNonNull(line);
            requireNonNull(level);
        }

        @Builder(toBuilder = true)
        record Guide(Function<CoupleReturns, Money> line, Money level) {

            Guide {
                requireNonNull(line);
                requireNonNull(level);
            }

            /**
             * Where {@code rate} of the line over {@code from}, written to the nearer cent, reaches {@code amount}: the
             * first cent of the line there, half a cent short of the amount at the rate.
             */
            static Guide reaching(Function<CoupleReturns, Money> line, Money from, Money amount, Rate rate) {
                return Guide.builder()
                        .line(line)
                        .level(from.plus(amount.toWorking()
                                .minus(HALF_CENT)
                                .dividedBy(rate)
                                .toMoney(Precision.CENTS, RoundingMode.CEILING)))
                        .build();
            }

            private static final WorkingMoney HALF_CENT = WorkingMoney.of(new BigDecimal("0.005"));
        }

        boolean reached(CoupleReturns couple) {
            return !line.apply(couple).isLessThan(level);
        }
    }

    /**
     * The pieces of {@code [0, maximum]} for {@code giver} splitting to {@code receiver}, their incomes before the
     * household's claims.
     */
    static List<PensionSplitSearch.Piece> of(
            YearReturns returns,
            TaxTables.Federal federal,
            TaxpayerIncome giver,
            TaxpayerIncome receiver,
            Money maximum) {
        if (!giver.claims().equals(TaxpayerIncome.Claims.NONE)
                || !receiver.claims().equals(TaxpayerIncome.Claims.NONE)) {
            throw new IllegalStateException("The pension split is searched on the incomes before the claims");
        }
        long max = cents(maximum);
        var sides = List.of(Side.giver(returns, federal, giver), Side.receiver(returns, federal, giver, receiver));
        return pieces(returns, federal, sides, max, new TreeSet<>(), false);
    }

    /**
     * The pieces of {@code [0, maximum]} for {@code giver} splitting to {@code receiver} with independent own-return
     * claims (such as medical expenses when no cross-return claim applies): cuts on each return's own {@link
     * RateChange}s (including F3 medical and F4 top-up credit), uses claim line noise, and enforces unchanged own
     * claims on s. 20(12) pieces.
     */
    static List<PensionSplitSearch.Piece> ofIndependent(
            YearReturns returns,
            TaxTables.Federal federal,
            TaxpayerIncome giver,
            TaxpayerIncome receiver,
            Money maximum) {
        long max = cents(maximum);
        var sides = List.of(
                Side.giver(returns, federal, giver, true), Side.receiver(returns, federal, giver, receiver, true));
        return pieces(returns, federal, sides, max, new TreeSet<>(), true);
    }

    /**
     * The pieces of {@code [0, maximum]} for one way of claiming, reading both returns as {@code coupleFiled} files
     * them and cutting at each return's own {@link RateChange}s, minimum tax crossings, and {@code coupleChanges}.
     */
    static List<PensionSplitSearch.Piece> of(
            YearReturns returns,
            TaxTables.Federal federal,
            Money maximum,
            Function<Money, CoupleReturns> coupleFiled,
            List<CoupleChange> coupleChanges) {
        long max = cents(maximum);
        var coupleCache = new HashMap<Long, CoupleReturns>();
        LongFunction<CoupleReturns> at = c -> coupleCache.computeIfAbsent(c, k -> coupleFiled.apply(toMoney(k)));
        var atZero = at.apply(0);
        var atMax = at.apply(max);
        var sides = List.of(
                Side.of(
                        returns,
                        federal,
                        atZero.giverIncome(),
                        s -> at.apply(cents(s)).giver(),
                        false,
                        false),
                Side.of(
                        returns,
                        federal,
                        atMax.receiverIncome(),
                        s -> at.apply(cents(s)).receiver(),
                        true,
                        false));
        var cuts = new TreeSet<Long>();
        applyPhase(at, coupleChanges, CoupleChange.Phase.JUMP, max, cuts);
        applyPhase(at, coupleChanges, CoupleChange.Phase.CLAIM, max, cuts);
        applyPhase(at, coupleChanges, CoupleChange.Phase.CLAIM_INNER, max, cuts);
        applyPhase(at, coupleChanges, CoupleChange.Phase.BALANCE, max, cuts);
        return pieces(returns, federal, sides, max, cuts, false);
    }

    /** The giver and receiver ids for a couple's pension split. */
    @Builder(toBuilder = true)
    record CoupleIds(PersonId giver, PersonId receiver) {

        CoupleIds {
            requireNonNull(giver);
            requireNonNull(receiver);
        }
    }

    /**
     * The pieces of {@code [0, maximum]} for one way of claiming with all household claim cuts (F1 to F6, CWB, federal
     * and provincial), claim-aware s. 20(12) proof conditions, and derived fallback slope bounds.
     */
    static List<PensionSplitSearch.Piece> ofWithClaims(
            YearReturns returns,
            TaxTables.Federal federal,
            CoupleIds ids,
            Money maximum,
            List<ClaimedDependant> dependants,
            Function<Money, CoupleReturns> coupleFiled) {
        long max = cents(maximum);
        var coupleCache = new HashMap<Long, CoupleReturns>();
        LongFunction<CoupleReturns> at = c -> coupleCache.computeIfAbsent(c, k -> coupleFiled.apply(toMoney(k)));
        var atZero = at.apply(0);
        var atMax = at.apply(max);
        var sides = List.of(
                Side.of(
                        returns,
                        federal,
                        atZero.giverIncome(),
                        s -> at.apply(cents(s)).giver(),
                        false,
                        true),
                Side.of(
                        returns,
                        federal,
                        atMax.receiverIncome(),
                        s -> at.apply(cents(s)).receiver(),
                        true,
                        true));
        var coupleChanges = new ArrayList<>(federalCoupleChanges(returns, federal, ids, atZero, atMax, dependants));
        var giverProvince = returns.provincial(atZero.giverIncome());
        var receiverProvince = returns.provincial(atMax.receiverIncome());
        boolean sameProvince = giverProvince.province() == receiverProvince.province();
        coupleChanges.addAll(
                giverProvince.coupleChanges(returns.year(), returns.inflation(), atZero, atMax, true, sameProvince));
        coupleChanges.addAll(receiverProvince.coupleChanges(
                returns.year(), returns.inflation(), atZero, atMax, false, sameProvince));

        var cuts = new TreeSet<Long>();
        // Phase 1: structural boundaries and jumps (F5 equal incomes, pension credit caps, carried tuition).
        applyPhase(at, coupleChanges, CoupleChange.Phase.JUMP, max, cuts);
        // Side own-income rate falls (OAS recovery, age nil, BPA phase-out end, F3 medical, provincial health levy,
        // provincial low-income credit).
        for (var side : sides) {
            for (var fall : returns.rateFalls(side.income())) {
                var when = fall.when();
                if (when == null || when.test(side.at(side.receives() ? max : 0))) {
                    for (var span : spans(cuts, max)) {
                        side.cut(fall::reached, fall, span[0], span[1]).ifPresent(cuts::add);
                    }
                }
            }
        }
        // Phase 2: claim falls and switches (F1 spouse/caregiver/choice, F2 Schedule 2 & s. 118.81, F6 provincial
        // low-income credit, CWB).
        applyPhase(at, coupleChanges, CoupleChange.Phase.CLAIM, max, cuts);
        // Phase 2b: inner claim slope kinks on active Schedule 2 sub-pieces.
        applyPhase(at, coupleChanges, CoupleChange.Phase.CLAIM_INNER, max, cuts);
        // Phase 3: balance cuts (F4 top-up credit, provincial tax reduction with actual dependants, carryover rooms).
        applyPhase(at, coupleChanges, CoupleChange.Phase.BALANCE, max, cuts);
        // Side federal regular rate rises on each Phase 3 piece where carryover or minimum amount is active.
        for (var side : sides) {
            boolean needsRises = side.income().credits().minimumTaxCarryover().isPositive()
                    || side.at(0).t691().minimumAmount().isPositive()
                    || side.at(max).t691().minimumAmount().isPositive();
            if (needsRises) {
                var rises = returns.regularRateRises(side.income());
                for (var span : spans(cuts, max)) {
                    for (var rise : rises) {
                        side.cut(rise::reached, rise, span[0], span[1]).ifPresent(cuts::add);
                    }
                }
            }
        }
        // Minimum tax crossings seeded with all cuts found so far, and pension credit caps on deducting sides.
        for (var side : sides) {
            cuts.addAll(minimumTaxCuts(returns, side, max, cuts));
            pensionCapCut(side, max).ifPresent(cuts::add);
        }
        cuts.remove(0L);
        var pieces = new ArrayList<PensionSplitSearch.Piece>();
        long from = 0;
        for (long cut : cuts) {
            pieces.addAll(piecesWithClaims(returns, federal, sides, at, from, cut - 1));
            from = cut;
        }
        pieces.addAll(piecesWithClaims(returns, federal, sides, at, from, max));
        return withDeemedPayments(
                federal,
                sides,
                max,
                pieces,
                piece -> steepestWithClaims(
                        returns,
                        federal,
                        sides,
                        at.apply(cents(piece.low())),
                        at.apply(cents(piece.high())),
                        BigDecimal.ZERO));
    }

    private static void applyPhase(
            LongFunction<CoupleReturns> at,
            List<CoupleChange> coupleChanges,
            CoupleChange.Phase phase,
            long max,
            NavigableSet<Long> cuts) {
        var matching = coupleChanges.stream().filter(c -> c.phase() == phase).toList();
        if (matching.isEmpty()) {
            return;
        }
        var currentSpans = spans(cuts, max);
        for (var span : currentSpans) {
            long first = span[0];
            long last = span[1];
            if (last <= first) {
                continue;
            }
            var atFirst = at.apply(first);
            var atLast = at.apply(last);
            for (var change : matching) {
                var when = change.when();
                if (when == null || when.test(atFirst, atLast)) {
                    var guide = change.guide();
                    new CutSearch<>(
                                    at,
                                    change::reached,
                                    change.line(),
                                    change.level(),
                                    guide == null ? null : guide.line(),
                                    guide == null ? null : guide.level())
                            .find(first, last)
                            .ifPresent(cuts::add);
                }
            }
        }
    }

    private static List<long[]> spans(NavigableSet<Long> cuts, long max) {
        var spans = new ArrayList<long[]>();
        long from = 0;
        for (long cut : cuts) {
            if (cut > from && cut <= max) {
                spans.add(new long[] {from, cut - 1});
                from = cut;
            }
        }
        spans.add(new long[] {from, max});
        return spans;
    }

    private static List<CoupleChange> federalCoupleChanges(
            YearReturns returns,
            TaxTables.Federal federal,
            CoupleIds ids,
            CoupleReturns atZero,
            CoupleReturns atMax,
            List<ClaimedDependant> dependants) {
        PersonId giverId = ids.giver();
        PersonId receiverId = ids.receiver();
        var changes = new ArrayList<CoupleChange>();
        for (boolean forGiver : List.of(true, false)) {
            Function<CoupleReturns, PersonalTax> ownTax = forGiver ? CoupleReturns::giver : CoupleReturns::receiver;
            Function<CoupleReturns, PersonalTax> otherTax = forGiver ? CoupleReturns::receiver : CoupleReturns::giver;
            Function<CoupleReturns, TaxpayerIncome> ownIncome =
                    forGiver ? CoupleReturns::giverIncome : CoupleReturns::receiverIncome;
            Function<CoupleReturns, TaxpayerIncome> otherIncome =
                    forGiver ? CoupleReturns::receiverIncome : CoupleReturns::giverIncome;

            // Phase JUMP: federal pension credit cap (s. 118(3)) and carried tuition room (s. 118.61).
            changes.add(CoupleChange.builder()
                    .phase(CoupleChange.Phase.JUMP)
                    .provision("ITA s. 118(3), the pension credit's cap")
                    .line(c -> ownTax.apply(c).federalCredits().pension())
                    .level(federal.getCredits().getPensionIncomeMax())
                    .build());
            Money carriedTuition = ownIncome.apply(atZero).tuition().carriedForward();
            if (carriedTuition.isPositive()) {
                changes.add(CoupleChange.builder()
                        .phase(CoupleChange.Phase.JUMP)
                        .provision("ITA s. 118.61, carried tuition fully used")
                        .line(c -> Optional.ofNullable(ownTax.apply(c).schedule11())
                                .map(Schedule11Lines::room)
                                .orElse(Money.ZERO))
                        .level(carriedTuition)
                        .build());
            }

            // Phase CLAIM: F1 (spouse amount & infirm spouse caregiver excess, ss. 118(1)(a), (d), (e)).
            var zeroClaims = ownIncome.apply(atZero).claims();
            var maxClaims = ownIncome.apply(atMax).claims();
            boolean infirm = zeroClaims.infirmSpouseIncome() != null
                    || maxClaims.infirmSpouseIncome() != null
                    || zeroClaims.entitledInfirmSpouseIncome() != null
                    || maxClaims.entitledInfirmSpouseIncome() != null;
            if (!infirm) {
                changes.add(CoupleChange.builder()
                        .phase(CoupleChange.Phase.CLAIM)
                        .provision("ITA s. 118(1)(a), the spouse amount at nil")
                        .line(c -> ownTax.apply(c).federalCredits().spouse().negate())
                        .level(Money.ZERO)
                        .guide(CoupleChange.Guide.builder()
                                .line(c -> otherTax.apply(c)
                                        .adjustedIncome()
                                        .atLeastZero()
                                        .minus(ownTax.apply(c).federalCredits().basicPersonal()))
                                .level(Money.ZERO)
                                .build())
                        .build());
            } else if (federal.getCredits().getCaregiver().isInfirmSpouse()) {
                var spouseTable = federal.getCredits().getSpouse();
                var infirmAdult = federal.getCredits().getCaregiver().getInfirmAdult();
                Money caregiverAmount = requireNonNull(infirmAdult.getAmount());
                Money caregiverThreshold = infirmAdult.getReducedWhenIncomeExceeds();
                changes.add(CoupleChange.builder()
                        .phase(CoupleChange.Phase.CLAIM)
                        .provision("ITA s. 118(1)(e), the infirm spouse caregiver excess starts")
                        .line(c -> otherTax.apply(c)
                                .adjustedIncome()
                                .atLeastZero()
                                .minus(ownTax.apply(c).federalCredits().basicPersonal()))
                        .level(spouseTable
                                .getInfirmAddition()
                                .minus(caregiverAmount)
                                .plus(Money.CENT))
                        .build());
                changes.add(CoupleChange.builder()
                        .phase(CoupleChange.Phase.CLAIM)
                        .provision("ITA s. 118(1)(d), the infirm spouse caregiver amount at nil")
                        .line(c -> otherTax.apply(c).adjustedIncome().atLeastZero())
                        .level(caregiverThreshold.plus(caregiverAmount))
                        .build());
                // Splits the rising and falling sides of declined infirm-spouse excess (s. 118(1)(e)), so F4 top-up
                // credit and provincial carryover/AMT cuts see monotone credits and federal tax on each sub-piece.
                changes.add(CoupleChange.builder()
                        .phase(CoupleChange.Phase.CLAIM)
                        .provision("ITA s. 118(1)(d), the infirm spouse caregiver threshold")
                        .line(c -> otherTax.apply(c).adjustedIncome().atLeastZero())
                        .level(caregiverThreshold)
                        .build());
                changes.add(CoupleChange.builder()
                        .phase(CoupleChange.Phase.CLAIM)
                        .provision("ITA s. 118(1)(a), the infirm spouse amount at nil")
                        .line(c -> otherTax.apply(c)
                                .adjustedIncome()
                                .atLeastZero()
                                .minus(ownTax.apply(c).federalCredits().basicPersonal()))
                        .level(spouseTable.getInfirmAddition())
                        .build());
            }

            // Phase CLAIM: F2 (Schedule 2 reaching nil, s. 118.8; tuition transfer reaching nil, s. 118.81).
            changes.add(CoupleChange.builder()
                    .phase(CoupleChange.Phase.CLAIM)
                    .provision("ITA s. 118.8, amounts transferred from spouse at nil")
                    .line(c -> ownTax.apply(c)
                            .federalCredits()
                            .transferFromSpouse()
                            .negate())
                    .level(Money.ZERO)
                    .build());
            var otherTuition = otherIncome.apply(atZero).tuition();
            if (otherTuition.fees().isPositive() && otherTuition.designated().isPositive()) {
                changes.add(CoupleChange.builder()
                        .phase(CoupleChange.Phase.CLAIM)
                        .provision("ITA s. 118.81, tuition transferred from spouse at nil")
                        .line(c -> Optional.ofNullable(otherTax.apply(c).schedule11())
                                .map(Schedule11Lines::transferred)
                                .orElse(Money.ZERO)
                                .negate())
                        .level(Money.ZERO)
                        .build());
                Money designated = otherTuition.designated();
                changes.add(CoupleChange.builder()
                        .phase(CoupleChange.Phase.CLAIM)
                        .provision("ITA s. 118.81, tuition transfer starts falling")
                        .line(c -> Optional.ofNullable(otherTax.apply(c).schedule11())
                                .map(Schedule11Lines::availableToTransfer)
                                .orElse(Money.ZERO)
                                .negate())
                        .level(designated.negate())
                        .build());
            }

            // Phase CLAIM_INNER: Schedule 2 needed passing nil where Schedule 2 is positive across the sub-piece.
            changes.add(CoupleChange.builder()
                    .phase(CoupleChange.Phase.CLAIM_INNER)
                    .provision("ITA s. 118.8, spouse transfer reduction starts")
                    .line(c -> requireNonNull(ownTax.apply(c).schedule2()).spouseAdjustedTaxableIncome())
                    .level(Money.CENT)
                    .when((a, b) -> ownTax.apply(a).schedule2() != null
                            && ownTax.apply(b).schedule2() != null)
                    .build());

            // Phase BALANCE: F4 (top-up credit, s. 118(11)), carryover room, and basic federal tax passing nil.
            if (Schedule1.toppedUp(returns.year(), federal)) {
                Money threshold = Schedule1.topUpThreshold(federal);
                Money cap = Schedule1.topUpDonationCap(federal);
                Rate rate = federal.getTopUpCredit().getRate();
                changes.add(CoupleChange.builder()
                        .phase(CoupleChange.Phase.BALANCE)
                        .provision("ITA s. 118(11), the top-up credit")
                        .line(c -> ownTax.apply(c).federalTopUpCredit())
                        .level(Money.CENT)
                        .guide(CoupleChange.Guide.reaching(
                                c -> ownTax.apply(c)
                                        .federalCreditsAtRate()
                                        .plus(ownTax.apply(c)
                                                .federalDonationCredit()
                                                .min(cap)),
                                threshold,
                                Money.CENT,
                                rate))
                        .build());
            }
            if (ownIncome.apply(atZero).credits().minimumTaxCarryover().isPositive()) {
                changes.add(CoupleChange.builder()
                        .phase(CoupleChange.Phase.BALANCE)
                        .provision("ITA s. 120.2(1)(b), the minimum tax carryover's room passing nil")
                        .line(c -> ownTax.apply(c).minimumTaxCarryoverRoom())
                        .level(Money.CENT)
                        .build());
            }
            boolean needsBasicNil =
                    ownIncome.apply(atZero).credits().minimumTaxCarryover().isPositive()
                            || ownTax.apply(atZero).t691().minimumAmount().isPositive()
                            || ownTax.apply(atMax).t691().minimumAmount().isPositive();
            if (needsBasicNil) {
                changes.add(CoupleChange.builder()
                        .phase(CoupleChange.Phase.BALANCE)
                        .provision("Basic federal tax before the minimum tax carryover passing nil")
                        .line(c -> ownTax.apply(c)
                                .basicFederalTax()
                                .plus(ownTax.apply(c)
                                        .findMinimumTaxCarryoverApplied()
                                        .orElse(Money.ZERO)))
                        .level(Money.CENT)
                        .build());
            }
        }
        // CWB basic and disability supplement reaching nil when adjusted net income moves (e.g. child care deduction).
        if (atZero.giverIncome().lines().employmentIncome().isPositive()
                || atZero.receiverIncome().lines().employmentIncome().isPositive()) {
            var cwb = federal.getWorkersBenefit();
            changes.add(CoupleChange.builder()
                    .phase(CoupleChange.Phase.CLAIM)
                    .provision("ITA s. 122.7(2), Canada workers benefit basic amount at nil")
                    .line(c -> cwbTotal(cwb, giverId, receiverId, c, dependants, Schedule6Lines::basicBenefit)
                            .negate())
                    .level(Money.ZERO)
                    .build());
            changes.add(CoupleChange.builder()
                    .phase(CoupleChange.Phase.CLAIM)
                    .provision("ITA s. 122.7(3), Canada workers benefit disability supplement at nil")
                    .line(c -> cwbTotal(cwb, giverId, receiverId, c, dependants, Schedule6Lines::disabilitySupplement)
                            .negate())
                    .level(Money.ZERO)
                    .build());
        }
        return List.copyOf(changes);
    }

    private static Money cwbTotal(
            TaxTables.CanadaWorkersBenefit cwb,
            PersonId giverId,
            PersonId receiverId,
            CoupleReturns couple,
            List<ClaimedDependant> dependants,
            Function<Schedule6Lines, Money> part) {
        var incomes = new LinkedHashMap<PersonId, TaxpayerIncome>();
        incomes.put(giverId, couple.giverIncome());
        incomes.put(receiverId, couple.receiverIncome());
        return Schedule6.benefits(
                        cwb, Map.of(giverId, couple.giver(), receiverId, couple.receiver()), incomes, true, dependants)
                .values()
                .stream()
                .map(part)
                .collect(Money.summing());
    }

    private static List<PensionSplitSearch.Piece> pieces(
            YearReturns returns,
            TaxTables.Federal federal,
            List<Side> sides,
            long max,
            NavigableSet<Long> cuts,
            boolean checkOwnClaims) {
        for (var side : sides) {
            for (var fall : returns.rateFalls(side.income())) {
                var when = fall.when();
                if (when == null || when.test(side.at(side.receives() ? max : 0))) {
                    side.cut(fall::reached, fall, 0, max).ifPresent(cuts::add);
                }
            }
            cuts.addAll(minimumTaxCuts(returns, side, max, Set.of()));
            pensionCapCut(side, max).ifPresent(cuts::add);
        }
        cuts.remove(0L);
        var pieces = new ArrayList<PensionSplitSearch.Piece>();
        long from = 0;
        for (long cut : cuts) {
            pieces.addAll(piecesForSpan(federal, sides, from, cut - 1, checkOwnClaims));
            from = cut;
        }
        pieces.addAll(piecesForSpan(federal, sides, from, max, checkOwnClaims));
        return withDeemedPayments(
                federal, sides, max, pieces, _ -> steepest(federal.getWorkersBenefit(), sides, BigDecimal.ZERO));
    }

    /**
     * Where a payment the returns deem other than the workers benefit may move across the range, no piece is proved and
     * each takes the fallback (docs/model/personal-tax.md, Pension split stability): the refundable medical expense
     * supplement, which moves with each payer's 3% threshold (s. 118.2(1) C) and the family's income the deductions
     * move (s. 122.51(2) B), and a province's refundable credits. The slope bound takes the supplement's in (25% of 3%
     * a return, and 5% of what the family's income moves, {@link #moved}) over the bound a proved piece's fallback
     * would take ({@code proved}); the floor, the most they could pay.
     */
    private static List<PensionSplitSearch.Piece> withDeemedPayments(
            TaxTables.Federal federal,
            List<Side> sides,
            long max,
            List<PensionSplitSearch.Piece> pieces,
            Function<PensionSplitSearch.Piece, BigDecimal> proved) {
        var table = federal.getMedicalExpenseSupplement();
        var first = sides.get(0);
        var second = sides.get(1);
        Money deductible = Money.ZERO;
        Money provincial = Money.ZERO;
        for (var side : sides) {
            deductible = deductible.plus(side.income().lines().foreignNonBusinessTaxPaid());
            provincial = provincial
                    .max(side.at(0).provincial().refundableCredits())
                    .max(side.at(max).provincial().refundableCredits());
        }
        boolean supplement = MedicalExpenseSupplement.mayReach(
                table,
                MedicalExpenseSupplement.Range.builder()
                        .income(first.income())
                        .low(first.at(0))
                        .high(first.at(max))
                        .build(),
                MedicalExpenseSupplement.Range.builder()
                        .income(second.income())
                        .low(second.at(0))
                        .high(second.at(max))
                        .build(),
                deductible);
        if (!supplement && !provincial.isPositive()) {
            return List.copyOf(pieces);
        }
        var cwb = federal.getWorkersBenefit();
        Money most = cwb.getFamilyMax()
                .plus(cwb.getDisabilityMax().times(2))
                .plus(table.getMaximum().times(2))
                .plus(provincial.times(2));
        BigDecimal supplementSlope =
                table.getRate().value().multiply(MEDICAL_THRESHOLD_RATE).multiply(BigDecimal.TWO);
        var out = new ArrayList<PensionSplitSearch.Piece>(pieces.size());
        for (var piece : pieces) {
            var fallback = piece.fallback();
            BigDecimal steepest;
            if (fallback == null) {
                steepest = proved.apply(piece).add(supplementSlope);
            } else if (fallback.steepest() == null) {
                steepest = null;
            } else {
                BigDecimal share = shareOf(sides, piece);
                steepest = fallback.steepest()
                        .add(supplementSlope)
                        .add(table.getReductionRate().value().multiply(moved(share)));
            }
            out.add(piece.toBuilder()
                    .deductionNoise(null)
                    .fallback(PensionSplitSearch.Fallback.builder()
                            .steepest(steepest)
                            .floor(most.negate())
                            .build())
                    .build());
        }
        return List.copyOf(out);
    }

    /** s. 118.2(1) C: 3% of net income, the rate at which a payer's line 33200 falls as their income rises. */
    private static final BigDecimal MEDICAL_THRESHOLD_RATE = new BigDecimal("0.03");

    /** The largest foreign income share of a side deducting under s. 20(12) on the piece; nil where none does. */
    private static BigDecimal shareOf(List<Side> sides, PensionSplitSearch.Piece piece) {
        BigDecimal share = BigDecimal.ZERO;
        for (var side : sides) {
            var deducting = side.deducting(cents(piece.low()), cents(piece.high()));
            if (deducting.isPresent()) {
                share = share.max(deducting.get());
            }
        }
        return share;
    }

    /** What the family's income moves a dollar of split where a side deducts under s. 20(12): 2q / (1 − q²). */
    private static BigDecimal moved(BigDecimal share) {
        return share.multiply(BigDecimal.TWO)
                .divide(BigDecimal.ONE.subtract(share.multiply(share)), MathContext.DECIMAL64);
    }

    /**
     * Where a side with a s. 20(12) deduction has a pension amount that moves with the split, cuts where both its
     * federal and provincial pension amounts reach their maximum over the range, isolating the moving-pension part to
     * at most the credit's cap ($2,000 federally).
     */
    private static Optional<Long> pensionCapCut(Side side, long max) {
        if (side.deducting(0, max).isEmpty() || !side.pensionMoves(0, max)) {
            return Optional.empty();
        }
        var most = side.at(side.receives() ? max : 0);
        Money mostFed = most.federalCredits().pension();
        Money mostProv = most.provincial().pensionAmount();
        return side.cut(
                t -> t.federalCredits().pension().compareTo(mostFed) == 0
                        && t.provincial().pensionAmount().compareTo(mostProv) == 0,
                null,
                0,
                max);
    }

    /**
     * Where minimum tax starts or stops applying to the side's return (T691 Part 5 line 11 positive): regular tax less
     * the minimum amount needn't be monotone, so the range is split where either one's rate changes (the regular tax's
     * rises and falls, the minimum amount's kinks, and any {@code existingCuts}); on each part both are linear, their
     * difference crosses nil once at most, and a part whose ends differ is halved to the cent. None where the minimum
     * amount is nil at both ends (it never falls as the return's income rises).
     */
    private static List<Long> minimumTaxCuts(YearReturns returns, Side side, long max, Collection<Long> existingCuts) {
        if (!side.at(0).t691().minimumAmount().isPositive()
                && !side.at(max).t691().minimumAmount().isPositive()) {
            return List.of();
        }
        var points = new TreeSet<Long>(existingCuts);
        points.add(0L);
        var kinks = new ArrayList<RateChange>(returns.rateFalls(side.income()));
        kinks.addAll(returns.regularRateRises(side.income()));
        kinks.addAll(returns.minimumAmountKinks(side.income()));
        for (var kink : kinks) {
            side.cut(kink::reached, kink, 0, max).ifPresent(points::add);
        }
        var cuts = new ArrayList<Long>();
        var starts = List.copyOf(points);
        for (int i = 0; i < starts.size(); i++) {
            long first = starts.get(i);
            long last = i + 1 < starts.size() ? starts.get(i + 1) - 1 : max;
            side.cut(T1Return::minimumTaxApplies, null, first, last).ifPresent(cuts::add);
        }
        return cuts;
    }

    /**
     * The piece(s) of {@code [low, high]}: where a side's s. 20(12) deduction may be positive in it, convex on the
     * noise the deductions add (and subdivided where a moving pension amount introduces bounded concavity) where each
     * such side's tax is proved convex and the family is past the workers benefit's phase-out at every deduction; else
     * marked for the fallback.
     */
    private static List<PensionSplitSearch.Piece> piecesForSpan(
            TaxTables.Federal federal, List<Side> sides, long low, long high, boolean checkOwnClaims) {
        BigDecimal share = BigDecimal.ZERO;
        boolean fallback = false;
        boolean proved = true;
        WorkingMoney deductionNoise = WorkingMoney.ZERO;
        BigDecimal curvature = BigDecimal.ZERO;
        for (var side : sides) {
            var deducting = side.deducting(low, high);
            if (deducting.isPresent()) {
                fallback = true;
                share = share.max(deducting.get());
                var bound = side.deductionBound(low, high, deducting.get());
                if (bound.isPresent() && (!checkOwnClaims || sideOwnClaimsUnchanged(side.at(low), side.at(high)))) {
                    deductionNoise = deductionNoise.plus(bound.get().baseNoise());
                    curvature = curvature.add(bound.get().curvature());
                } else {
                    proved = false;
                }
            }
        }
        boolean unbounded = share.compareTo(BigDecimal.ONE) >= 0;
        if (!fallback) {
            return List.of(PensionSplitSearch.Piece.builder()
                    .low(toMoney(low))
                    .high(toMoney(high))
                    .fallback(null)
                    .build());
        }
        var cwb = federal.getWorkersBenefit();
        if (proved && phasedOut(cwb, sides)) {
            var convex = convexPieces(low, high, deductionNoise, curvature);
            if (convex.isPresent()) {
                return convex.get();
            }
        }
        Money most = cwb.getFamilyMax().plus(cwb.getDisabilityMax().times(2));
        if (unbounded) {
            return List.of(PensionSplitSearch.Piece.builder()
                    .low(toMoney(low))
                    .high(toMoney(high))
                    .fallback(PensionSplitSearch.Fallback.builder()
                            .steepest(null)
                            .floor(most.negate())
                            .build())
                    .build());
        }
        return List.of(PensionSplitSearch.Piece.builder()
                .low(toMoney(low))
                .high(toMoney(high))
                .fallback(PensionSplitSearch.Fallback.builder()
                        .steepest(steepest(cwb, sides, share))
                        .floor(most.negate())
                        .build())
                .build());
    }

    /**
     * With-claims counterpart of {@link #piecesForSpan}: where a side's s. 20(12) deduction may move, convex on the
     * noise the deductions add (and subdivided where a moving pension amount introduces bounded concavity) only where
     * each deducting side passes {@link Side#deductionBound}, its own claims are unchanged across the piece, the
     * partner's cross-return claims and provincial dependants are unchanged across the piece, and the family is past
     * the workers benefit's phase-out; else marked for the fallback with a claim-aware slope bound.
     */
    private static List<PensionSplitSearch.Piece> piecesWithClaims(
            YearReturns returns,
            TaxTables.Federal federal,
            List<Side> sides,
            LongFunction<CoupleReturns> at,
            long low,
            long high) {
        BigDecimal share = BigDecimal.ZERO;
        boolean fallback = false;
        boolean proved = true;
        WorkingMoney deductionNoise = WorkingMoney.ZERO;
        BigDecimal curvature = BigDecimal.ZERO;
        CoupleReturns atLow = null;
        CoupleReturns atHigh = null;
        for (var side : sides) {
            var deducting = side.deducting(low, high);
            if (deducting.isPresent()) {
                fallback = true;
                share = share.max(deducting.get());
                if (atLow == null) {
                    atLow = at.apply(low);
                    atHigh = at.apply(high);
                }
                var bound = side.deductionBound(low, high, deducting.get());
                if (bound.isPresent()
                        && ownClaimsUnchanged(atLow, requireNonNull(atHigh), side.receives())
                        && partnerClaimsUnchanged(atLow, atHigh, !side.receives())
                        && dependantsUnchanged(atLow, atHigh)) {
                    deductionNoise = deductionNoise.plus(bound.get().baseNoise());
                    curvature = curvature.add(bound.get().curvature());
                } else {
                    proved = false;
                }
            }
        }
        boolean unbounded = share.compareTo(BigDecimal.ONE) >= 0;
        if (!fallback) {
            return List.of(PensionSplitSearch.Piece.builder()
                    .low(toMoney(low))
                    .high(toMoney(high))
                    .fallback(null)
                    .build());
        }
        var cwb = federal.getWorkersBenefit();
        if (proved && phasedOut(cwb, sides)) {
            var convex = convexPieces(low, high, deductionNoise, curvature);
            if (convex.isPresent()) {
                return convex.get();
            }
        }
        Money most = cwb.getFamilyMax().plus(cwb.getDisabilityMax().times(2));
        if (unbounded) {
            return List.of(PensionSplitSearch.Piece.builder()
                    .low(toMoney(low))
                    .high(toMoney(high))
                    .fallback(PensionSplitSearch.Fallback.builder()
                            .steepest(null)
                            .floor(most.negate())
                            .build())
                    .build());
        }
        return List.of(PensionSplitSearch.Piece.builder()
                .low(toMoney(low))
                .high(toMoney(high))
                .fallback(PensionSplitSearch.Fallback.builder()
                        .steepest(steepestWithClaims(
                                returns, federal, sides, requireNonNull(atLow), requireNonNull(atHigh), share))
                        .floor(most.negate())
                        .build())
                .build());
    }

    private static final BigDecimal MAX_AVERAGE_RATE = new BigDecimal("0.9");
    private static final BigDecimal ONE_THIRD = BigDecimal.ONE.divide(BigDecimal.valueOf(3), MathContext.DECIMAL64);
    private static final BigDecimal FOUR_TWENTY_SEVENTHS =
            BigDecimal.valueOf(4).divide(BigDecimal.valueOf(27), MathContext.DECIMAL64);
    private static final BigDecimal SIXTEEN = BigDecimal.valueOf(16);
    private static final WorkingMoney SAG_BUDGET = WorkingMoney.of(new BigDecimal("0.02"));
    private static final int MAX_CURVATURE_SPLITS = 16;

    /**
     * Subdivides {@code [low, high]} into convex pieces when a moving pension amount introduces bounded concavity
     * ({@code curvature = M2} on {@code -Φ''(x)}): adding {@code (M2/2)(x − m)² − (M2/16)W²} makes {@code Φ} convex
     * while perturbing it by at most {@code (M2/16)W²}. Splits evenly until each sub-piece's sag fits within {@link
     * #SAG_BUDGET}; empty if that would take more than {@link #MAX_CURVATURE_SPLITS} sub-pieces.
     */
    private static Optional<List<PensionSplitSearch.Piece>> convexPieces(
            long low, long high, WorkingMoney baseNoise, BigDecimal curvature) {
        if (curvature.signum() == 0 || high <= low) {
            return Optional.of(List.of(PensionSplitSearch.Piece.builder()
                    .low(toMoney(low))
                    .high(toMoney(high))
                    .fallback(null)
                    .deductionNoise(baseNoise)
                    .build()));
        }
        BigDecimal width = toMoney(high - low).ratioTo(Money.DOLLAR);
        BigDecimal sag = curvature
                .multiply(width, MathContext.DECIMAL64)
                .multiply(width, MathContext.DECIMAL64)
                .divide(SIXTEEN, 6, RoundingMode.CEILING);
        if (!WorkingMoney.of(sag).isGreaterThan(SAG_BUDGET)) {
            return Optional.of(List.of(PensionSplitSearch.Piece.builder()
                    .low(toMoney(low))
                    .high(toMoney(high))
                    .fallback(null)
                    .deductionNoise(baseNoise.plus(WorkingMoney.of(sag)))
                    .build()));
        }
        double needed = Math.ceil(width.doubleValue() * Math.sqrt(curvature.doubleValue() / (16.0 * 0.02)));
        if (needed > MAX_CURVATURE_SPLITS) {
            return Optional.empty();
        }
        int parts = (int) Math.min(high - low + 1, Math.max(2, (long) needed));
        var result = new ArrayList<PensionSplitSearch.Piece>(parts);
        long span = high - low + 1;
        long cursor = low;
        for (int i = 0; i < parts; i++) {
            long subEnd = i == parts - 1 ? high : low + ((i + 1L) * span) / parts - 1;
            BigDecimal subWidth = toMoney(subEnd - cursor).ratioTo(Money.DOLLAR);
            BigDecimal subSag = curvature
                    .multiply(subWidth, MathContext.DECIMAL64)
                    .multiply(subWidth, MathContext.DECIMAL64)
                    .divide(SIXTEEN, 6, RoundingMode.CEILING);
            result.add(PensionSplitSearch.Piece.builder()
                    .low(toMoney(cursor))
                    .high(toMoney(subEnd))
                    .fallback(null)
                    .deductionNoise(baseNoise.plus(WorkingMoney.of(subSag)))
                    .build());
            cursor = subEnd + 1;
        }
        return Optional.of(List.copyOf(result));
    }

    private static boolean ownClaimsUnchanged(CoupleReturns atLow, CoupleReturns atHigh, boolean receiver) {
        var low = receiver ? atLow.receiver() : atLow.giver();
        var high = receiver ? atHigh.receiver() : atHigh.giver();
        return sideOwnClaimsUnchanged(low, high);
    }

    private static boolean sideOwnClaimsUnchanged(PersonalTax low, PersonalTax high) {
        return federalPartnerClaimsUnchanged(low, high)
                && low.federalCredits()
                        .medicalExpenses()
                        .equals(high.federalCredits().medicalExpenses())
                && low.federalTopUpCredit().equals(high.federalTopUpCredit())
                && low.federalDonationCredit().equals(high.federalDonationCredit())
                && low.provincial().claimsUnchanged(high.provincial());
    }

    private static boolean partnerClaimsUnchanged(CoupleReturns atLow, CoupleReturns atHigh, boolean receiver) {
        var low = receiver ? atLow.receiver() : atLow.giver();
        var high = receiver ? atHigh.receiver() : atHigh.giver();
        return federalPartnerClaimsUnchanged(low, high) && low.provincial().partnerClaimsUnchanged(high.provincial());
    }

    private static boolean federalPartnerClaimsUnchanged(PersonalTax low, PersonalTax high) {
        return low.federalCredits().spouse().equals(high.federalCredits().spouse())
                && low.federalCredits()
                        .caregiverEligibleDependant()
                        .equals(high.federalCredits().caregiverEligibleDependant())
                && low.federalCredits()
                        .transferFromSpouse()
                        .equals(high.federalCredits().transferFromSpouse());
    }

    private static boolean dependantsUnchanged(CoupleReturns atLow, CoupleReturns atHigh) {
        return atLow.giverIncome()
                        .claims()
                        .provincialDependants()
                        .at(atLow.giver().netIncome())
                        .equals(atHigh.giverIncome()
                                .claims()
                                .provincialDependants()
                                .at(atHigh.giver().netIncome()))
                && atLow.receiverIncome()
                        .claims()
                        .provincialDependants()
                        .at(atLow.receiver().netIncome())
                        .equals(atHigh.receiverIncome()
                                .claims()
                                .provincialDependants()
                                .at(atHigh.receiver().netIncome()));
    }

    /**
     * The fallback's slope bound with claims: starts from {@link #steepest} and adds each active cross-return claim's
     * contribution, where each spouse's income after s. 20(12) moves by at most {@code 1 / (1 − q)} a dollar of split
     * and the family's adjusted income by at most {@code 2q / (1 − q²)}.
     */
    private static BigDecimal steepestWithClaims(
            YearReturns returns,
            TaxTables.Federal federal,
            List<Side> sides,
            CoupleReturns atLow,
            CoupleReturns atHigh,
            BigDecimal share) {
        BigDecimal bound = steepest(federal.getWorkersBenefit(), sides, share);
        BigDecimal inv = BigDecimal.ONE.divide(BigDecimal.ONE.subtract(share), MathContext.DECIMAL64);
        BigDecimal moved = share.multiply(BigDecimal.TWO)
                .divide(BigDecimal.ONE.subtract(share.multiply(share)), MathContext.DECIMAL64);
        BigDecimal topUpMultiplier = Schedule1.toppedUp(returns.year(), federal)
                ? BigDecimal.ONE.add(federal.getTopUpCredit().getRate().value())
                : BigDecimal.ONE;
        BigDecimal fedCreditMax = federal.getCreditRate().value().multiply(topUpMultiplier);
        BigDecimal fedTopBracket = federal.getBrackets().getLast().getRate().value();
        BigDecimal fedAgeEffect = federal.getCredits()
                .getAge()
                .getReductionRate()
                .value()
                .multiply(federal.getCreditRate().value());
        BigDecimal fedTransferMax = fedTopBracket.add(fedAgeEffect).multiply(topUpMultiplier);
        Year year = returns.year();
        var inflation = returns.inflation();
        for (boolean giver : List.of(true, false)) {
            var lowTax = giver ? atLow.giver() : atLow.receiver();
            var highTax = giver ? atHigh.giver() : atHigh.receiver();
            var income = giver ? atLow.giverIncome() : atLow.receiverIncome();
            var provincial = returns.provincial(income);
            boolean spouseActive = lowTax.federalCredits().spouse().isPositive()
                    || highTax.federalCredits().spouse().isPositive()
                    || lowTax.federalCredits().caregiverEligibleDependant().isPositive()
                    || highTax.federalCredits().caregiverEligibleDependant().isPositive()
                    || lowTax.provincial().spouseAmount().isPositive()
                    || highTax.provincial().spouseAmount().isPositive();
            if (spouseActive) {
                bound = bound.add(fedCreditMax
                        .add(provincial.maxCreditSlopeRate(year, inflation))
                        .multiply(inv));
            }
            boolean transferActive =
                    lowTax.federalCredits().transferFromSpouse().isPositive()
                            || highTax.federalCredits().transferFromSpouse().isPositive()
                            || lowTax.provincial().transferFromSpouse().isPositive()
                            || highTax.provincial().transferFromSpouse().isPositive();
            if (transferActive) {
                bound = bound.add(fedTransferMax
                        .add(provincial.maxTransferSlopeRate(year, inflation))
                        .multiply(inv));
            }
            if (provincial.partnerIncomeCreditActive(lowTax.provincial(), highTax.provincial())) {
                bound = bound.add(
                        provincial.partnerIncomeSlopeRate(year, inflation).multiply(moved));
            }
        }
        return bound;
    }

    /**
     * The fallback's slope bound (docs/model/personal-tax.md, Pension split stability): each return's tax moves between
     * nil and a dollar a dollar of its income while its foreign income's share {@code q} of its income is under 1, so
     * the couple's by at most a dollar a dollar of split; the workers benefit, on the family's adjusted net income,
     * which moves at most {@code 2q / (1 − q²)} a dollar of split, by its phase-out rate on that: none where the
     * family's income less all the foreign tax both may deduct is past the benefit's phase-out.
     */
    private static BigDecimal steepest(TaxTables.CanadaWorkersBenefit cwb, List<Side> sides, BigDecimal share) {
        if (phasedOut(cwb, sides)) {
            return BigDecimal.ONE;
        }
        BigDecimal rate = cwb.getPhaseOutRate()
                .value()
                .max(cwb.getDisabilityBothPhaseOutRate().value());
        return BigDecimal.ONE.add(rate.multiply(moved(share)));
    }

    /**
     * Whether the family's income less all the foreign tax both may deduct is past the workers benefit's phase-out:
     * the benefit nil at every split and every deduction.
     */
    private static boolean phasedOut(TaxTables.CanadaWorkersBenefit cwb, List<Side> sides) {
        Money family = Money.ZERO;
        Money deductible = Money.ZERO;
        for (var side : sides) {
            family = family.plus(side.at(0).adjustedIncome());
            deductible = deductible.plus(side.income().lines().foreignNonBusinessTaxPaid());
        }
        Money phasedOut = cwb.getFamilyThreshold()
                .plus(cwb.getFamilyMax()
                        .toWorking()
                        .dividedBy(cwb.getPhaseOutRate())
                        .toMoney(Precision.CENTS, RoundingMode.CEILING))
                .max(cwb.getDisabilityFamilyThreshold()
                        .plus(cwb.getDisabilityMax()
                                .toWorking()
                                .dividedBy(cwb.getDisabilityBothPhaseOutRate())
                                .toMoney(Precision.CENTS, RoundingMode.CEILING)));
        return !family.minus(deductible).isLessThan(phasedOut);
    }

    /** The guesses a cut is looked for by before it is halved. */
    private static final int GUESSES = 12;

    /**
     * Searches for the first cent in {@code (first, last]} at which {@code past} differs from its value at {@code
     * first}, where it differs at {@code last}, changing once between. Where {@code line} and {@code level} are given
     * ({@code past} its level reached), each step guesses where it reaches the level ({@link #guess}), no nearer the
     * end the last step moved than 1, 2, 4, ... cents while the steps keep moving that end: at once where the guess is
     * exact (a guide, a line moving linearly with the split), a few filings where nearly (a line written to the cent),
     * and where a guess is far out (a kink between the ends) the next is made from nearer. Else, where no guess can be
     * made, after {@link PensionSplitPieces#GUESSES} of them, or once those steps have walked past the change, halved.
     */
    @RequiredArgsConstructor
    private static final class CutSearch<T> {

        private final LongFunction<T> at;
        private final Predicate<T> past;
        private final @Nullable Function<T, Money> line;
        private final @Nullable Money level;
        private final @Nullable Function<T, Money> guideLine;
        private final @Nullable Money guideLevel;

        Optional<Long> find(long first, long last) {
            boolean from = past.test(at.apply(first));
            if (last <= first || past.test(at.apply(last)) == from) {
                return Optional.empty();
            }
            // The side short of the level: below the cut where the level isn't reached at first, else above it.
            boolean shortBelow = !from;
            long lo = first;
            long hi = last;
            Long shortBefore = null;
            Long pastBefore = null;
            int guesses = 0;
            // The least the next guess is from the end last moved, nil before any is.
            long step = 0;
            boolean movedLo = false;
            boolean walked = false;
            boolean halve = false;
            while (hi - lo > 1) {
                Long guess;
                if (line == null || level == null || halve || guesses >= GUESSES) {
                    guess = null;
                } else if (guideLine != null && guideLevel != null) {
                    guess = interpolated(guideLine, guideLevel, lo, hi);
                } else {
                    guess = guess(shortBefore, pastBefore, shortBelow, lo, hi);
                }
                long probe = lo + (hi - lo) / 2;
                if (guess != null) {
                    guesses++;
                    probe = guess;
                    if (step > 0) {
                        long least = movedLo ? Math.min(hi - 1, lo + step) : Math.max(lo + 1, hi - step);
                        if (movedLo ? guess < least : guess > least) {
                            probe = least;
                            walked = walked || step > 1;
                        }
                    }
                }
                boolean before = past.test(at.apply(probe)) == from;
                if (before == shortBelow) {
                    shortBefore = before ? lo : hi;
                } else {
                    pastBefore = before ? lo : hi;
                }
                if (before) {
                    lo = probe;
                } else {
                    hi = probe;
                }
                // Walked past the change from a guess that had no more to say: the cents between are halved.
                halve = halve || (walked && step > 0 && movedLo != before);
                step = step > 0 && movedLo == before ? step * 2 : 1;
                movedLo = before;
            }
            return Optional.of(hi);
        }

        private @Nullable Long guess(
                @Nullable Long shortBefore, @Nullable Long pastBefore, boolean shortBelow, long lo, long hi) {
            var targetLine = requireNonNull(line);
            var targetLevel = requireNonNull(level);
            long shortEnd = shortBelow ? lo : hi;
            long pastEnd = shortBelow ? hi : lo;
            if (shortBefore != null
                    && targetLine.apply(at.apply(shortBefore)).compareTo(targetLine.apply(at.apply(shortEnd))) == 0) {
                return pastBefore == null ? null : extrapolated(pastBefore, pastEnd, lo, hi);
            }
            if (!targetLine.apply(at.apply(pastEnd)).isGreaterThan(targetLevel)) {
                return shortBefore == null ? null : extrapolated(shortBefore, shortEnd, lo, hi);
            }
            return interpolated(targetLine, targetLevel, lo, hi);
        }

        private @Nullable Long interpolated(Function<T, Money> targetLine, Money targetLevel, long lo, long hi) {
            Money atLo = targetLine.apply(at.apply(lo));
            Money atHi = targetLine.apply(at.apply(hi));
            if (atHi.compareTo(atLo) == 0) {
                return null;
            }
            long guess = lo
                    + targetLevel
                            .minus(atLo)
                            .ratioTo(atHi.minus(atLo))
                            .multiply(BigDecimal.valueOf(hi - lo))
                            .setScale(0, RoundingMode.HALF_UP)
                            .longValue();
            return Math.max(lo + 1, Math.min(hi - 1, guess));
        }

        private @Nullable Long extrapolated(long far, long near, long lo, long hi) {
            var targetLine = requireNonNull(line);
            var targetLevel = requireNonNull(level);
            Money atFar = targetLine.apply(at.apply(far));
            Money atNear = targetLine.apply(at.apply(near));
            if (atNear.compareTo(atFar) == 0) {
                return null;
            }
            long guess = near
                    + targetLevel
                            .minus(atNear)
                            .ratioTo(atNear.minus(atFar))
                            .multiply(BigDecimal.valueOf(near - far))
                            .setScale(0, RoundingMode.HALF_UP)
                            .longValue();
            return Math.max(lo + 1, Math.min(hi - 1, guess));
        }
    }

    private static long cents(Money amount) {
        return amount.ratioTo(Money.CENT).longValueExact();
    }

    private static Money toMoney(long cents) {
        return Money.CENT.times(cents);
    }

    /**
     * One spouse's return as the split moves: the giver's with {@code s} off (line 21000), the receiver's with it
     * added (line 11600).
     */
    @Builder(toBuilder = true)
    private record Side(
            TaxpayerIncome income,
            LongFunction<PersonalTax> filed,
            boolean receives,
            WorkingMoney lineNoise,
            boolean stateTaxedBenefits) {

        static Side of(
                YearReturns returns,
                TaxTables.Federal federal,
                TaxpayerIncome income,
                Function<Money, PersonalTax> filed,
                boolean receives,
                boolean withClaims) {
            var cache = new HashMap<Long, PersonalTax>();
            return Side.builder()
                    .income(income)
                    .lineNoise(withClaims ? returns.lineNoiseWithClaims(income) : returns.lineNoise(income))
                    .stateTaxedBenefits(T1NetIncome.usSocialSecurityForeignTax(federal, income)
                            .isPositive())
                    .filed(cents -> cache.computeIfAbsent(cents, c -> filed.apply(toMoney(c))))
                    .receives(receives)
                    .build();
        }

        static Side giver(YearReturns returns, TaxTables.Federal federal, TaxpayerIncome giver) {
            return giver(returns, federal, giver, false);
        }

        static Side giver(YearReturns returns, TaxTables.Federal federal, TaxpayerIncome giver, boolean withClaims) {
            return of(
                    returns,
                    federal,
                    giver,
                    s -> returns.of(T1032.withSplit(
                            giver,
                            s.negate(),
                            T1032.qualifiedSplit(federal, giver, s).negate())),
                    false,
                    withClaims);
        }

        static Side receiver(
                YearReturns returns, TaxTables.Federal federal, TaxpayerIncome giver, TaxpayerIncome receiver) {
            return receiver(returns, federal, giver, receiver, false);
        }

        static Side receiver(
                YearReturns returns,
                TaxTables.Federal federal,
                TaxpayerIncome giver,
                TaxpayerIncome receiver,
                boolean withClaims) {
            return of(
                    returns,
                    federal,
                    receiver,
                    s -> returns.of(T1032.withSplit(receiver, s, T1032.qualifiedSplit(federal, giver, s))),
                    true,
                    withClaims);
        }

        PersonalTax at(long cents) {
            return filed.apply(cents);
        }

        Optional<Long> cut(Predicate<PersonalTax> past, @Nullable RateChange line, long first, long last) {
            var guide = line == null ? null : line.guide();
            return new CutSearch<>(
                            this::at,
                            past,
                            line == null ? null : line.line(),
                            line == null ? null : line.level(),
                            guide == null ? null : guide.line(),
                            guide == null ? null : guide.level())
                    .find(first, last);
        }

        /**
         * Whether the credits for its foreign non-business-income tax may be held to their room between the cents, the
         * room (s. 126(1)(b), and the province's) moving with the income as the tax otherwise payable times the foreign
         * income's share of the income, not convex; and so, where the return leaves its s. 20(12) deduction to choose,
         * whether the deduction may be positive. Empty where not; else the most share its foreign income can be of its
         * income there (1 or more where nothing bounds it under 1). Where it deducts nothing it may choose at either
         * end, the room is at least the room at its lower income times the ratio of its incomes, the tax otherwise
         * payable never falling as income rises (but where a province's credit for a minimum tax carryover, rising with
         * the federal tax, is in it: no bound then): the tax left to credit within that bound, the credits
         * take it all throughout.
         */
        Optional<BigDecimal> deducting(long low, long high) {
            var lines = income.lines();
            Money given = income.elections().foreignTaxDeduction();
            Money credited = lines.foreignNonBusinessTaxPaid().minus(given == null ? Money.ZERO : given);
            if (!credited.isPositive()) {
                return Optional.empty();
            }
            var least = at(receives ? low : high);
            var most = at(receives ? high : low);
            Money taken = deductions(least);
            Money leastIncome = least.adjustedIncome().minus(taken);
            Money mostIncome = most.adjustedIncome().minus(taken);
            if (!leastIncome.isPositive()) {
                return Optional.of(BigDecimal.ONE);
            }
            BigDecimal share = lines.foreignNonBusinessIncome().ratioTo(leastIncome);
            if (given == null
                    && (least.findForeignNonBusinessIncomeTaxDeducted().isPresent()
                            || most.findForeignNonBusinessIncomeTaxDeducted().isPresent())) {
                return Optional.of(share);
            }
            // A minimum tax carryover: a province's credit for it, rising with the federal tax, can take its tax
            // otherwise payable down as income rises.
            if (income.credits().minimumTaxCarryover().isPositive()) {
                return Optional.of(share);
            }
            Money room = foreignRoom(least).min(foreignRoom(most));
            Money roomBound =
                    room.toWorking().proRata(leastIncome, mostIncome).toMoney(Precision.CENTS, RoundingMode.FLOOR);
            return credited.isGreaterThan(roomBound) ? Optional.of(share) : Optional.empty();
        }

        private static Money foreignRoom(PersonalTax tax) {
            return Optional.ofNullable(tax.t2209())
                    .map(T2209Lines::taxOtherwisePayableLimit)
                    .orElse(Money.ZERO)
                    .plus(tax.provincial().foreignTaxLimit());
        }

        /** Rounding noise and curvature bound ({@code M2 >= 0} on {@code -Φ''(x)}) for a deducting piece. */
        @Builder
        private record DeductionBound(WorkingMoney baseNoise, BigDecimal curvature) {}

        boolean pensionMoves(long low, long high) {
            var a = at(low);
            var b = at(high);
            return a.federalCredits().pension().compareTo(b.federalCredits().pension()) != 0
                    || a.provincial().pensionAmount().compareTo(b.provincial().pensionAmount()) != 0;
        }

        /**
         * Where its s. 20(12) deduction may move between the cents ({@link #deducting}, {@code share} the most its
         * foreign income may be of its income there), whether its tax is convex up to a declared noise
         * (docs/model/personal-tax.md, Pension split stability, The s. 20(12) pieces), and if so the rounding noise and
         * non-convexity curvature bound: none where not. Where the pension income amounts are fixed across the piece,
         * curvature is zero; where a pension amount moves, {@code p = m − a} can be negative and {@code -Φ''(x)} is
         * bounded by {@code (2 / y_least) · max(q · a_hi, v(1 − v)² · (1 + a_hi / (1 − a_hi)))}, so subdividing the
         * piece keeps the sag within {@link #SAG_BUDGET} and preserves Δ.
         */
        Optional<DeductionBound> deductionBound(long low, long high, BigDecimal share) {
            var splitIncome = income.splitIncome();
            if (share.compareTo(BigDecimal.ONE) >= 0
                    || stateTaxedBenefits
                    || income.credits().minimumTaxCarryover().isPositive()
                    || splitIncome.eligible().isPositive()
                    || splitIncome.nonEligible().isPositive()
                    || splitIncome.other().isPositive()) {
                return Optional.empty();
            }
            var least = at(receives ? low : high);
            var most = at(receives ? high : low);
            if (T1Return.minimumTaxApplies(least) || T1Return.minimumTaxApplies(most)) {
                return Optional.empty();
            }
            var t2209 = least.t2209();
            var provincial = least.provincial();
            if (t2209 == null
                    || least.basicFederalTax().isLessThan(t2209.taxOtherwisePayableLimit())
                    || !provincial.tax().isPositive()
                    || provincial.tax().plus(provincial.foreignTaxCredit()).isLessThan(provincial.foreignTaxLimit())
                    || !provincial.foreignTaxRoomFollowsTax()) {
                return Optional.empty();
            }
            WorkingMoney baseNoise =
                    lineNoise.times(share).plus(Money.CENT.times(2).toWorking());
            if (!pensionMoves(low, high)) {
                return Optional.of(DeductionBound.builder()
                        .baseNoise(baseNoise)
                        .curvature(BigDecimal.ZERO)
                        .build());
            }
            Money yLeast = least.adjustedIncome().minus(deductions(least));
            if (!yLeast.isPositive()) {
                return Optional.empty();
            }
            Money tMost = most.basicFederalTax()
                    .plus(most.federalDividendTaxCredit())
                    .plus(most.provincial().tax())
                    .plus(most.provincial().foreignTaxCredit())
                    .plus(most.provincial().dividendTaxCredit());
            BigDecimal aHi = tMost.ratioTo(yLeast);
            if (aHi.compareTo(MAX_AVERAGE_RATE) >= 0) {
                return Optional.empty();
            }
            BigDecimal oneMinusA = BigDecimal.ONE.subtract(aHi);
            BigDecimal vHi = share.multiply(aHi, MathContext.DECIMAL64)
                    .divide(oneMinusA, MathContext.DECIMAL64)
                    .min(BigDecimal.ONE);
            BigDecimal vFactor = vHi.compareTo(ONE_THIRD) <= 0
                    ? vHi.multiply(BigDecimal.ONE.subtract(vHi).pow(2), MathContext.DECIMAL64)
                    : FOUR_TWENTY_SEVENTHS;
            BigDecimal slopeTerm = share.multiply(aHi, MathContext.DECIMAL64)
                    .max(vFactor.multiply(
                            BigDecimal.ONE.add(aHi.divide(oneMinusA, MathContext.DECIMAL64)), MathContext.DECIMAL64));
            BigDecimal curvature = BigDecimal.TWO
                    .multiply(slopeTerm, MathContext.DECIMAL64)
                    .divide(yLeast.ratioTo(Money.DOLLAR), MathContext.DECIMAL64);
            return Optional.of(DeductionBound.builder()
                    .baseNoise(baseNoise)
                    .curvature(curvature)
                    .build());
        }

        /**
         * At least what s. 126(1)(b)(ii)(A)(III) takes off the income the share is on (and the province's like
         * figure): the supplements', the treaty-exempt and U.S. social security deductions, and the net capital losses
         * claimed, none of which the split moves.
         */
        private static Money deductions(PersonalTax tax) {
            return Optional.ofNullable(tax.supplementsDeduction())
                    .orElse(Money.ZERO)
                    .plus(Optional.ofNullable(tax.additionalDeductions()).orElse(Money.ZERO))
                    .plus(Optional.ofNullable(tax.netCapitalLossDeduction()).orElse(Money.ZERO));
        }
    }
}
