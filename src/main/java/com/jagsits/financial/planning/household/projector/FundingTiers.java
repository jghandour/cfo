package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.solver.Root;
import com.jagsits.financial.common.solver.Threshold;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.household.funding.CorporateFunding;
import com.jagsits.financial.planning.household.funding.CorporateSource;
import com.jagsits.financial.planning.household.funding.FundingClass;
import com.jagsits.financial.planning.household.funding.RedemptionSplit;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The corporations' funding dividends as they're paid: the classes drawn by tier and levelled, the rooms they're
 * paid within and the searches within them, each draw and top-up booked, typed (DividendTyping) and what the trusts
 * pay on of it booked (TrustPayoutBook).
 */
@RequiredArgsConstructor
final class FundingTiers {

    /** Enough for a room's search over whole cents from a hint (Threshold galloping). */
    private static final int ROOM_SEARCH_LIMIT = 80;

    /** The most steps the search for the draws within the taxpayers' rooms takes. */
    private static final int ROOM_STEPS = 30;

    private final Year year;
    private final CorporateFunding funding;
    private final Timeline timeline;
    private final LifeEvents events;
    private final Function<Taxpayer, Money> incomeSoFar;
    /**
     * What a person can still receive under their income ceiling; empty when uncapped.
     */
    private final Function<Taxpayer, Optional<Money>> capRoom;

    private final BookedFlows booked;
    /** The pools' typing: each dividend typed when it's paid, and retyped. */
    private final DividendTyping typing;
    /** The trusts' payouts to the household, booked and tried. */
    private final TrustPayoutBook trusts;
    /** What the household's year before drew on the taxation years still open at its end (DividendTyping's). */
    private final EarlierDraws earlier;

    private final Set<PersonId> dependantIds;
    private final Function<PersonId, AccountId> cashAccountIdOf;
    /** What the draws booked as the trusts' payouts to the household, since DividendSource last asked. */
    private Money paidOnBooked = Money.ZERO;
    /** What the top-ups booked as the trusts' payouts to each person, since DividendSource last asked. */
    private Map<PersonId, Money> topUpPaidOn = new LinkedHashMap<>();
    /** What the draws or top-ups booked as dividends to dependants, since DividendSource last asked. */
    private Map<PersonId, Money> dependantCashBooked = new LinkedHashMap<>();
    /**
     * Each source's living recipients free of TOSI, the same all year: asked for on every draw from it.
     */
    private final IdentityHashMap<CorporateSource, List<Taxpayer>> recipientsCache = new IdentityHashMap<>();
    /** Each day's classes (the same list for the same holders) → its drawable ones by tier, the same all year. */
    private final IdentityHashMap<List<FundingClass>, List<List<Drawable>>> tiersCache = new IdentityHashMap<>();
    /** Last {@link #runRoom} answer, so {@link DividendSource#withdraw} reuses what {@link DividendSource#offer} computed. */
    private @Nullable CorporationId lastRunCorp;

    private int lastRun = -1;
    private @Nullable LocalDate lastRunDate;
    private int lastRunBookedSize = -1;
    private @Nullable Money lastRunDeclared;
    private @Nullable Money lastRunPaid;
    private @Nullable Money lastRunRemaining;
    private @Nullable Money lastRunNeeded;
    private @Nullable Money lastRunResult;

    /**
     * The draws on the day's classes tried, each declared at its rate on every share, typed after every dividend before
     * it and the trial's before it (PoolUse's copy), and split among the class's holders as assignOnClasses pays them.
     */
    private DividendTrial drawsTrial(CorporationId corporationId, LocalDate date, Map<FundingClass, Money> draws) {
        var splits = new LinkedHashMap<FundingClass, Map<PartyId, Dividends>>();
        var cashSplits = new LinkedHashMap<FundingClass, Map<PersonId, Money>>();
        if (!draws.isEmpty()) {
            var tried = typing.trialUse(corporationId, date);
            var tranches = funding.capacity(corporationId, date).tranches();
            boolean corpRedeeming = funding.freezeRedemptions().isRedeeming(corporationId, date);
            draws.forEach((c, drawn) -> {
                if (c.frozen() && corpRedeeming) {
                    var result = classPayment(
                            c,
                            corporationId,
                            c.declared(drawn),
                            date,
                            false,
                            total -> tried.type(date, total, tranches));
                    splits.put(c, result.typedSplit());
                    cashSplits.put(c, result.taxpayersCash());
                } else {
                    splits.put(c, c.split(tried.type(date, c.declared(drawn), tranches)));
                }
            });
        }
        return DividendTrial.builder()
                .corporationId(corporationId)
                .date(date)
                .draws(splits)
                .cashDraws(cashSplits)
                .topUp(Map.of())
                .build();
    }

    /**
     * What the corporation can still pay in cash in its year holding the day, its other holders' parts with the
     * household's.
     */
    Money remaining(CorporateSource source, LocalDate date) {
        return funding.capacity(source.corporationId(), date)
                .maximum()
                .minus(cashDeclared(source, date))
                .atLeastZero();
    }

    /**
     * What a run of its entries in the funding order can still pay in cash on the day: the dividend tranches through it
     * (grossed up into total cash where a freeze redemption returns tax-free PUC), less what the corporation has paid;
     * none in a year none of the run's entries applies.
     */
    Money runRoom(CorporateSource source, int run, LocalDate date) {
        return runRoom(source, run, date, null);
    }

    /**
     * As {@link #runRoom(CorporateSource, int, LocalDate)}, stopping once the room is proven to cover {@code neededCash}
     * (for shortfall offers and draws that only need a capped amount) and returning the exact room otherwise.
     */
    Money runRoom(CorporateSource source, int run, LocalDate date, @Nullable Money neededCash) {
        var corporationId = source.corporationId();
        var capacity = funding.capacity(corporationId, date);
        if (!capacity.has(run)) {
            return Money.ZERO;
        }
        Money remaining = remaining(source, date);
        if (!remaining.isPositive()) {
            return Money.ZERO;
        }
        Money declared = declared(source, date);
        Money yearRoom = capacity.through(run).minus(declared).atLeastZero();
        if (!yearRoom.isPositive()) {
            return Money.ZERO;
        }
        Money paid = typing.paidOn(corporationId, date);
        int bookedSize = booked.flows().size();
        if (lastRunResult != null
                && lastRun == run
                && lastRunBookedSize == bookedSize
                && corporationId.equals(lastRunCorp)
                && date.equals(lastRunDate)
                && declared.equals(lastRunDeclared)
                && paid.equals(lastRunPaid)
                && remaining.equals(lastRunRemaining)
                && (Objects.equals(neededCash, lastRunNeeded)
                        || (lastRunNeeded == null)
                        || (neededCash != null && !neededCash.isGreaterThan(lastRunNeeded)))) {
            return lastRunResult;
        }
        boolean redeeming = funding.freezeRedemptions().isRedeeming(corporationId, date);
        List<PersonId> redeemingRecipients = !redeeming
                ? List.of()
                : source.classes().any() ? frozenRecipients(source, date) : recipientIds(source, date);
        boolean noRedeeming = redeemingRecipients.isEmpty();
        Money upper = noRedeeming ? yearRoom.min(remaining) : yearRoom;
        Money result;
        if (!capacity.hasLiveCda(run)) {
            Money roomAtPaid = capacity.through(run, date, paid).minus(declared).atLeastZero();
            Money dividendRoom =
                    !upper.roundedTo(Money.CENT, RoundingMode.FLOOR).isGreaterThan(roomAtPaid)
                            ? upper
                            : roomAtPaid.roundedTo(Money.CENT, RoundingMode.FLOOR);
            result = noRedeeming
                    ? dividendRoom.min(remaining).atLeastZero()
                    : funding.freezeRedemptions()
                            .maxCashForDividend(corporationId, redeemingRecipients, dividendRoom, remaining, date);
        } else {
            Money probe = probeForNeeded(source, neededCash, upper, date);
            if (probe != null && probe.isLessThan(upper)) {
                Money roomAtProbe = capacity.through(run, date, paid.plus(probe))
                        .minus(declared)
                        .atLeastZero();
                if (!probe.isGreaterThan(roomAtProbe)) {
                    // Since x - roomWith(x) is non-decreasing, the exact dividend room is at least probe.
                    result = probe.min(remaining).atLeastZero();
                } else {
                    Money dividendRoom = atItsOwnTotalFrom(
                            probe,
                            roomAtProbe,
                            x -> capacity.through(run, date, paid.plus(x))
                                    .minus(declared)
                                    .atLeastZero());
                    result = noRedeeming
                            ? dividendRoom.min(remaining).atLeastZero()
                            : funding.freezeRedemptions()
                                    .maxCashForDividend(
                                            corporationId, redeemingRecipients, dividendRoom, remaining, date);
                }
            } else {
                Money dividendRoom = atItsOwnTotal(
                        upper,
                        x -> capacity.through(run, date, paid.plus(x))
                                .minus(declared)
                                .atLeastZero());
                result = noRedeeming
                        ? dividendRoom.min(remaining).atLeastZero()
                        : funding.freezeRedemptions()
                                .maxCashForDividend(corporationId, redeemingRecipients, dividendRoom, remaining, date);
            }
        }
        lastRunCorp = corporationId;
        lastRun = run;
        lastRunDate = date;
        lastRunBookedSize = bookedSize;
        lastRunDeclared = declared;
        lastRunPaid = paid;
        lastRunRemaining = remaining;
        lastRunNeeded = neededCash;
        lastRunResult = result;
        return result;
    }

    /**
     * Upper bound on corporation-level cash declared needed to deliver {@code neededCash} to the household across the
     * drawable classes, so probing at it proves coverage without simulating a full liquidation.
     */
    private @Nullable Money probeForNeeded(
            CorporateSource source, @Nullable Money neededCash, Money upper, LocalDate date) {
        if (neededCash == null || !neededCash.isPositive()) {
            return null;
        }
        Money needed = neededCash;
        if (source.classes().any()) {
            Money maxDeclared = neededCash;
            boolean anyOthers = false;
            var tiers = tiers(source, date);
            for (int i = 0; i < tiers.size(); i++) {
                var tier = tiers.get(i);
                for (int j = 0; j < tier.size(); j++) {
                    var c = tier.get(j).fundingClass();
                    if (!c.others().isEmpty()) {
                        anyOthers = true;
                        maxDeclared = maxDeclared.max(c.declared(neededCash));
                    }
                }
            }
            needed = anyOthers ? maxDeclared.plus(Money.DOLLAR) : neededCash;
        }
        Money rounded = needed.roundedTo(Money.CENT, RoundingMode.CEILING);
        return rounded.isLessThan(upper) ? rounded : null;
    }

    /**
     * What a run of its pools in an income target can still top up in cash on the day: what its own top-up tranches have
     * left of their dividend types plus tax-free PUC returned with those redemptions, never past net assets.
     */
    Money topUpRoom(CorporateSource source, PersonId personId, int run, LocalDate date) {
        var tranches = funding.capacity(source.corporationId(), date).topUpTranches();
        var use = typing.used(source.corporationId(), date);
        Money paid = use.paidOn(date);
        Money dividendRoom =
                atItsOwnTotal(use.room(date, tranches, run, paid), x -> use.room(date, tranches, run, paid.plus(x)));
        boolean mayRedeem = !source.classes().any()
                || source.classes().of(personId, date).map(FundingClass::frozen).orElse(false);
        if (!mayRedeem) {
            return dividendRoom.min(remaining(source, date)).atLeastZero();
        }
        return funding.freezeRedemptions()
                .maxCashForDividend(
                        source.corporationId(), List.of(personId), dividendRoom, remaining(source, date), date);
    }

    private List<PersonId> frozenRecipients(CorporateSource source, LocalDate date) {
        var ids = new LinkedHashSet<PersonId>();
        for (var tier : tiers(source, date)) {
            for (var drawable : tier) {
                if (drawable.fundingClass().frozen()) {
                    ids.addAll(drawable.fundingClass().holders().keySet());
                }
            }
        }
        return List.copyOf(ids);
    }

    /** What the corporation has paid in cash in its taxation year holding the day: its dividends and capital returned. */
    private Money cashDeclared(CorporateSource source, LocalDate date) {
        var from = laterYearsStart(source.corporationId(), date);
        Money paid = declaredFrom(source, from)
                .plus(
                        from == null
                                ? booked.capitalReturnedTotal(source.corporationId())
                                : booked.capitalReturnedFrom(source.corporationId(), from));
        return from == null && !earlier.isEmpty()
                ? paid.plus(paidInTheYearBefore(source.corporationId(), date, true))
                : paid;
    }

    /**
     * What the corporation paid in the household's year before in its taxation year holding the day, one begun in that
     * year: its dividends (the household's and the other holders' parts) and, where {@code withCapitalReturned}, the
     * capital it returned. Asked only where that year drew on a year open past its end ({@code earlier}): never where
     * every year ends December 31.
     */
    private Money paidInTheYearBefore(CorporationId corporationId, LocalDate date, boolean withCapitalReturned) {
        Money declared = earlier.declaredIn(corporationId, date);
        return withCapitalReturned
                ? declared.plus(earlier.capitalReturnedFrom(
                        corporationId, funding.taxYearOf(corporationId, date).start()))
                : declared;
    }

    /**
     * The first day of the corporation's taxation year holding the day where it begins within the household's year
     * (a year ending on another day than December 31, its second in the household's); none where it holds the
     * household's first day, its dividends since then all the year's.
     */
    private @Nullable LocalDate laterYearsStart(CorporationId corporationId, LocalDate date) {
        var start = funding.taxYearOf(corporationId, date).start();
        return start.getYear() == year.getValue() && start.getDayOfYear() > 1 ? start : null;
    }

    private List<PersonId> recipientIds(CorporateSource source, LocalDate date) {
        return recipients(source, date).stream().map(Taxpayer::getId).toList();
    }

    /**
     * The most a dividend can be within the room it leaves itself, no more than {@code most}: the largest {@code x} with
     * {@code x <= roomWith(x)}, the room as it stands with {@code x} among the day's dividends. The room moves with the
     * dividend only by the CDA's gain or loss on the sale paying it, so {@code x - roomWith(x)} never falls and that
     * largest is where it first goes above nil, found in whole cents (Threshold) where {@code most} doesn't fit.
     */
    static Money atItsOwnTotal(Money most, UnaryOperator<Money> roomWith) {
        if (!most.isPositive()) {
            return most;
        }
        Money upper = most.roundedTo(Money.CENT, RoundingMode.FLOOR);
        Money roomAtUpper = roomWith.apply(upper);
        if (!upper.isGreaterThan(roomAtUpper)) {
            return most;
        }
        return atItsOwnTotalFrom(upper, roomAtUpper, roomWith);
    }

    private static Money atItsOwnTotalFrom(Money upper, Money roomAtUpper, UnaryOperator<Money> roomWith) {
        Money over = Threshold.least(
                        Money.ZERO,
                        upper,
                        x -> x.isGreaterThan(roomWith.apply(x)),
                        roomAtUpper.roundedTo(Money.CENT, RoundingMode.FLOOR).min(upper),
                        ROOM_SEARCH_LIMIT)
                .value();
        return over.minus(Money.CENT).atLeastZero();
    }

    /**
     * What the corporation has declared in its taxation year holding the day: the household's dividends and the other
     * holders' parts.
     */
    private Money declared(CorporateSource source, LocalDate date) {
        var from = laterYearsStart(source.corporationId(), date);
        Money declared = declaredFrom(source, from);
        return from == null && !earlier.isEmpty()
                ? declared.plus(paidInTheYearBefore(source.corporationId(), date, false))
                : declared;
    }

    /**
     * What the corporation has declared this year, from the day where one is given: the household's dividends and the
     * other holders' parts.
     */
    private Money declaredFrom(CorporateSource source, @Nullable LocalDate from) {
        var corporationId = source.corporationId();
        Money total =
                from == null ? booked.dividendsPaidTotal(corporationId) : booked.dividendsPaidFrom(corporationId, from);
        if (!source.classes().any()) {
            return total;
        }
        return total.plus(typing.others(corporationId).othersPart(from))
                .plus(typing.topUps(corporationId).othersPart(from));
    }

    /** What the person can receive of a dividend declared within this room on the day: all of it, or their part. */
    Money roomFor(CorporateSource source, PersonId personId, Money room, LocalDate date) {
        if (!source.classes().any()) {
            return room;
        }
        return source.classes()
                .of(personId, date)
                .map(c -> room.times(Ratio.of(c.sharesOf(personId), c.issued())))
                .orElse(room);
    }

    /**
     * What a shortfall dividend on the day's classes (assign) can pay the household within this room, the others'
     * parts of their classes declared with it.
     */
    Money payable(CorporateSource source, Money room, LocalDate date) {
        if (!source.classes().any() || !room.isPositive()) {
            return room;
        }
        Money household = Money.ZERO;
        Money left = room;
        var byClass = new LinkedHashMap<FundingClass, Money>();
        for (var tier : tiers(source, date)) {
            if (!left.isPositive()) {
                break;
            }
            var lines = lines(source, tier, true, date);
            var drawn = levelled(lines, left);
            for (int i = 0; i < drawn.size(); i++) {
                household = household.plus(drawn.get(i));
                left = left.minus(
                        drawn.get(i).times(lines.get(i).weight()).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                byClass.merge(tier.get(i).fundingClass(), drawn.get(i), Money::plus);
            }
            if (lines.stream().anyMatch(line -> line.cap() == null)) {
                break;
            }
        }
        if (byClass.isEmpty() || !trusts.hasTrusts(source.corporationId(), byClass.keySet())) {
            return household.min(room);
        }
        var paidOn = trusts.trialCash(drawsTrial(source.corporationId(), date, byClass));
        return household.plus(Money.sum(paidOn.values())).min(room);
    }

    Optional<Money> limitRoom(CorporationId corporationId, PersonId personId, LocalDate date) {
        return Optional.ofNullable(
                        funding.capacity(corporationId, date).recipientLimits().get(personId))
                .map(limit -> limit.minus(booked.dividendsPaid(corporationId).getOrDefault(personId, Money.ZERO))
                        .atLeastZero());
    }

    /**
     * The most a top-up to the person on the day can be that leaves each other taxpayer holder of their class within
     * their room (each paid their shares' part of it); empty where none has a room.
     */
    Optional<Money> coHoldersRoom(CorporateSource source, PersonId personId, LocalDate date) {
        if (!source.classes().any()) {
            return Optional.empty();
        }
        var fundingClass = source.classes().of(personId, date);
        if (fundingClass.isEmpty()) {
            return Optional.empty();
        }
        var c = fundingClass.get();
        Optional<Money> most = Optional.empty();
        for (var holder : c.holders().entrySet()) {
            if (holder.getKey().equals(personId)) {
                continue;
            }
            var room = room(source, timeline.getPerson(holder.getKey()), date);
            if (room.isPresent()) {
                Money fits = room.get().times(Ratio.of(c.sharesOf(personId), holder.getValue()));
                most = Optional.of(most.map(fits::min).orElse(fits));
            }
        }
        return most;
    }

    private Optional<Money> room(CorporateSource source, Taxpayer person, LocalDate date) {
        var cap = capRoom.apply(person);
        var limit = limitRoom(source.corporationId(), person.getId(), date);
        return cap.isEmpty() ? limit : limit.map(l -> l.min(cap.get())).or(() -> cap);
    }

    /**
     * A top-up on a class as it's paid, the one way fill, its search and its room work it: what the corporation declares
     * for the person's gross (the gross over the person's part of the class's taxpayers' shares, then every share's at
     * its rate), each kind of it split among every holder of the class, and what each taxpayer holder receives, the sum
     * of their parts, the person's first (within a cent or so of the gross).
     */
    @Builder
    record TopUpOnClass(Map<PartyId, Dividends> split, Map<PersonId, Money> parts, Money declared) {

        TopUpOnClass {
            split = Collections.unmodifiableMap(new LinkedHashMap<>(split));
            parts = Collections.unmodifiableMap(new LinkedHashMap<>(parts));
            requireNonNull(declared);
        }

        /** {@code type}: the declared dividend's kinds, typed after every dividend before it. */
        static TopUpOnClass of(FundingClass c, PersonId personId, Money gross, Function<Money, Dividends> type) {
            Money declared = c.declared(c.toTaxpayersPaying(personId, gross));
            var split = c.split(declared.isPositive() ? type.apply(declared) : Dividends.NONE);
            var paid = TypedDividends.taxpayersPaid(c, split);
            var parts = new LinkedHashMap<PersonId, Money>();
            parts.put(personId, getRequired(paid, personId));
            parts.putAll(paid);
            return TopUpOnClass.builder()
                    .split(split)
                    .parts(parts)
                    .declared(declared)
                    .build();
        }
    }

    /**
     * A top-up of this to the person: on their class, its other taxpayer holders paid their shares' part with it.
     * Returns what each holder receives, the person's first.
     */
    Map<PersonId, Money> fill(CorporateSource source, PersonId personId, Money asked, LocalDate date) {
        // Paid to the cent: what the search found, not its trials (splitWith takes a trial's gross as it's tried).
        Money gross = asked;
        var fundingClass =
                source.classes().any() ? source.classes().of(personId, date) : Optional.<FundingClass>empty();
        if (fundingClass.isEmpty()) {
            var redeemed = !source.classes().any()
                    ? funding.freezeRedemptions().redeem(source.corporationId(), personId, gross, date)
                    : RedemptionSplit.ordinary(gross);
            var paid = redeemed.totalDividend().isPositive()
                    ? typing.typeTopUp(source.corporationId(), date, redeemed.totalDividend())
                    : Dividends.NONE;
            var split = funding.freezeRedemptions().typed(source.corporationId(), personId, redeemed, paid, false);
            bookPayment(source, personId, split, date, HouseholdFlow.Reason.FILL);
            if (split.totalDividend().isPositive()) {
                typing.topUpsOf(source.corporationId()).to(personId, date, paid);
                typing.paidOnFreeze(
                        source.corporationId(),
                        DividendTyping.PaidOnFreeze.builder()
                                .typed(typing.topUpsOf(source.corporationId()))
                                .personId(personId)
                                .day(date)
                                .split(split)
                                .paid(paid)
                                .onTheFrozenShares(false)
                                .build());
            }
            return Map.of(personId, gross);
        }
        var c = fundingClass.get();
        if (c.frozen() && funding.freezeRedemptions().isRedeeming(source.corporationId(), date)) {
            Money declaredCash = c.declared(c.toTaxpayersPaying(personId, gross));
            var payment = classPayment(
                    c,
                    source.corporationId(),
                    declaredCash,
                    date,
                    true,
                    total -> typing.typeTopUp(source.corporationId(), date, total));
            payment.redemptions()
                    .forEach((holder, split) -> bookPayment(source, holder, split, date, HouseholdFlow.Reason.FILL));
            trusts.toppedUpOn(
                    source, c, date, Money.sum(payment.taxpayersDividends().values()));
            if (payment.totalDividends().isPositive()) {
                typing.topUpsOf(source.corporationId()).onClass(c, date, payment.typedSplit());
                typing.paidOnFreezes(
                        source.corporationId(),
                        typing.topUpsOf(source.corporationId()),
                        c,
                        date,
                        payment.redemptions(),
                        payment.paid());
                bookDependants(source.corporationId(), date, payment.typedSplit());
            }
            trusts.rebookTrusts(source.corporationId(), date)
                    .forEach((person, paidOn) -> topUpPaidOn.merge(person, paidOn, Money::plus));
            var parts = new LinkedHashMap<PersonId, Money>();
            parts.put(personId, payment.taxpayersCash().getOrDefault(personId, Money.ZERO));
            parts.putAll(payment.taxpayersCash());
            return parts;
        }
        var topUp = TopUpOnClass.of(
                c, personId, gross, declared -> typing.typeTopUp(source.corporationId(), date, declared));
        topUp.parts().forEach((holder, part) -> book(source, holder, part, date, HouseholdFlow.Reason.FILL));
        // Every holder, the trusts too, paid its parts of the one dividend's kinds: a class's shares rank equally under
        // corporate law, so a holder of as many shares is paid the same, but for a cent the largest remainder gives.
        trusts.toppedUpOn(source, c, date, Money.sum(topUp.parts().values()));
        if (topUp.declared().isPositive()) {
            typing.topUpsOf(source.corporationId()).onClass(c, date, topUp.split());
            bookDependants(source.corporationId(), date, topUp.split());
        }
        trusts.rebookTrusts(source.corporationId(), date)
                .forEach((person, paidOn) -> topUpPaidOn.merge(person, paidOn, Money::plus));
        return topUp.parts();
    }

    private void bookPayment(
            CorporateSource source,
            PersonId personId,
            RedemptionSplit split,
            LocalDate date,
            HouseholdFlow.Reason reason) {
        book(source, personId, split.totalDividend(), date, reason);
        if (split.paidUpCapitalReturned().isPositive()) {
            booked.book(HouseholdFlow.CorporateCapitalReturned.builder()
                    .date(date)
                    .amount(split.paidUpCapitalReturned())
                    .statedCapitalRemoved(split.statedCapitalRemoved())
                    .payerId(source.corporationId())
                    .recipientId(personId)
                    .reason(reason)
                    .origin(FlowOrigin.STRATEGY)
                    .build());
        }
        if (!split.shareGainOrLoss().isZero()) {
            booked.book(HouseholdFlow.DeemedIncome.builder()
                    .date(date)
                    .amount(split.shareGainOrLoss())
                    .personId(personId)
                    .character(TaxCharacter.CAPITAL_GAIN)
                    .build());
        }
    }

    private void book(
            CorporateSource source, PersonId personId, Money amount, LocalDate date, HouseholdFlow.Reason reason) {
        if (!amount.isPositive()) {
            return;
        }
        booked.book(HouseholdFlow.CorporateDividend.builder()
                .date(date)
                .amount(amount)
                .payerId(source.corporationId())
                .recipientId(personId)
                .reason(reason)
                .origin(FlowOrigin.STRATEGY)
                .build());
    }

    /**
     * A class the day's shortfall can be declared on: drawn only where a holder is free of TOSI that year, its holders
     * all free first (docs/model/corporations.md, Conventions).
     */
    @Builder
    private record Drawable(FundingClass fundingClass, List<Taxpayer> holders, List<Taxpayer> free) {

        Drawable {
            holders = List.copyOf(holders);
            free = List.copyOf(free);
        }

        boolean allFree() {
            return free.size() == holders.size();
        }
    }

    /** The day's drawable classes: those whose taxpayer holders are all free of TOSI, then the rest. */
    private List<List<Drawable>> tiers(CorporateSource source, LocalDate date) {
        var classes = source.classes().classes(date);
        if (!source.tosiFree().hasPartsIn(year)) {
            return tiersCache.computeIfAbsent(classes, list -> computeTiers(source, list, date));
        }
        return computeTiers(source, classes, date);
    }

    private List<List<Drawable>> computeTiers(CorporateSource source, List<FundingClass> list, LocalDate date) {
        var first = new ArrayList<Drawable>();
        var then = new ArrayList<Drawable>();
        for (var c : list) {
            var holders = c.receivers().stream().map(timeline::getPerson).toList();
            // Those a trust pays on to are paid with the holders, split income or not.
            var free = holders.stream()
                    .filter(p -> !c.holders().containsKey(p.getId())
                            || source.tosiFree().isFree(p.getId(), date))
                    .toList();
            if (free.stream().noneMatch(p -> c.holders().containsKey(p.getId()))) {
                continue;
            }
            var drawable = Drawable.builder()
                    .fundingClass(c)
                    .holders(holders)
                    .free(free)
                    .build();
            (drawable.allFree() ? first : then).add(drawable);
        }
        return List.of(first, then);
    }

    /**
     * Each class as a line for the levelling: drawn once the level passes its lowest free holder's income so far, a
     * dollar of level drawing what pays that holder a dollar; never past a holder's room. A taxpayer a trust holding
     * some of it pays on to is among its holders, with what the trust pays them (its capital dividends taken as paid
     * too: the levelling's convention, docs/model/corporations.md). {@code declared}: weighed by
     * what each dollar to the taxpayers declares.
     */
    private List<Line> lines(CorporateSource source, List<Drawable> tier, boolean declared, LocalDate date) {
        var lines = new ArrayList<Line>();
        for (var d : tier) {
            var c = d.fundingClass();
            BigDecimal taxpayers = c.taxpayers();
            Taxpayer lowest = d.free().getFirst();
            Money base = incomeSoFar.apply(lowest);
            for (var p : d.free()) {
                Money income = incomeSoFar.apply(p);
                if (income.isLessThan(base)) {
                    lowest = p;
                    base = income;
                }
            }
            BigDecimal slope = Ratio.of(taxpayers, c.receiving(lowest.getId())).decimal(MathContext.DECIMAL128);
            Money cap = null;
            for (var p : d.holders()) {
                var room = room(source, p, date);
                if (room.isPresent()) {
                    Money most = room.get().atLeastZero().times(Ratio.of(taxpayers, c.receiving(p.getId())));
                    cap = cap == null ? most : cap.min(most);
                }
            }
            BigDecimal weight =
                    declared ? Ratio.of(c.issued(), taxpayers).decimal(MathContext.DECIMAL128) : BigDecimal.ONE;
            lines.add(Line.builder()
                    .base(base)
                    .slope(slope)
                    .cap(cap)
                    .weight(weight)
                    .build());
        }
        return lines;
    }

    /**
     * @param cap    the most it can draw; null: no limit
     * @param weight what each dollar drawn counts toward the amount
     */
    @Builder
    private record Line(
            Money base, BigDecimal slope, @Nullable Money cap, BigDecimal weight) {

        Money drawn(Money level) {
            Money d = level.minus(base).atLeastZero().times(slope).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            return cap == null ? d : d.min(cap);
        }

        @Nullable
        Money full() {
            return cap == null ? null : base.plus(cap.dividedBy(slope).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        }
    }

    /**
     * What each line draws at the level whose weighed draws total the amount. The total is piecewise linear in the
     * level, bending at each line's base and where it reaches its cap; walking those points in order finds it exactly.
     */
    private static List<Money> levelled(List<Line> lines, Money amount) {
        if (lines.isEmpty() || !amount.isPositive()) {
            return lines.stream().map(_ -> Money.ZERO).toList();
        }
        var points = new TreeSet<Money>();
        for (var line : lines) {
            points.add(line.base());
            var full = line.full();
            if (full != null) {
                points.add(full);
            }
        }
        Money previous = points.first();
        Money total = Money.ZERO;
        Money level = null;
        for (var point : points) {
            Money mid = previous.plus(point).dividedBy(2).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            BigDecimal rate = rate(lines, mid);
            Money segment = point.minus(previous).times(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            if (rate.signum() > 0 && total.plus(segment).compareTo(amount) >= 0) {
                level = previous.plus(
                        amount.minus(total).dividedBy(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                break;
            }
            total = total.plus(segment);
            previous = point;
        }
        if (level == null) {
            BigDecimal uncapped = BigDecimal.ZERO;
            for (var line : lines) {
                if (line.cap() == null) {
                    uncapped = uncapped.add(line.slope().multiply(line.weight()));
                }
            }
            level = uncapped.signum() == 0
                    ? previous
                    : previous.plus(
                            amount.minus(total).dividedBy(uncapped).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        }
        Money at = level;
        return lines.stream().map(line -> line.drawn(at)).toList();
    }

    /** Each dollar of level draws this, weighed, between two points around this one. */
    private static BigDecimal rate(List<Line> lines, Money at) {
        BigDecimal rate = BigDecimal.ZERO;
        for (var line : lines) {
            var full = line.full();
            if (line.base().compareTo(at) < 0 && (full == null || full.compareTo(at) > 0)) {
                rate = rate.add(line.slope().multiply(line.weight()));
            }
        }
        return rate;
    }

    List<Taxpayer> recipients(CorporateSource source, LocalDate date) {
        if (!source.tosiFree().hasPartsIn(year)) {
            return recipientsCache.computeIfAbsent(source, s -> computeRecipients(s, date));
        }
        return computeRecipients(source, date);
    }

    private List<Taxpayer> computeRecipients(CorporateSource source, LocalDate date) {
        return source.recipientIds().stream()
                .map(timeline::getPerson)
                .filter(p ->
                        events.isAlive(p.getId(), year) && source.tosiFree().isFree(p.getId(), date))
                .toList();
    }

    Money recipientRoom(CorporateSource source, LocalDate date) {
        if (source.classes().any()) {
            Money total = Money.ZERO;
            var byClass = new LinkedHashMap<FundingClass, Money>();
            for (var tier : tiers(source, date)) {
                var lines = lines(source, tier, false, date);
                for (int i = 0; i < lines.size(); i++) {
                    Money cap = lines.get(i).cap();
                    if (cap == null) {
                        return remaining(source, date);
                    }
                    total = total.plus(cap);
                    byClass.merge(tier.get(i).fundingClass(), cap, Money::plus);
                }
            }
            if (byClass.keySet().stream().anyMatch(FundingClass::heldByTrusts)) {
                Money within = withinTheRooms(amount -> drawnIncome(source, date, amount), total, null);
                if (within.isLessThan(total)) {
                    return paying(source, date, drawsOnClasses(source, within, date));
                }
            }
            if (byClass.isEmpty() || !trusts.hasTrusts(source.corporationId(), byClass.keySet())) {
                return total;
            }
            return total.plus(Money.sum(trusts.trialCash(drawsTrial(source.corporationId(), date, byClass))
                    .values()));
        }
        var people = recipients(source, date);
        Money total = Money.ZERO;
        for (var person : people) {
            var room = room(source, person, date);
            if (room.isEmpty()) {
                return remaining(source, date);
            }
            total = total.plus(room.get());
        }
        return total;
    }

    /**
     * The most of a dividend, up to {@code most}, that takes no taxpayer past their income ceiling: what it adds to each
     * taxpayer's income, a holder's part and what s. 74.3 or s. 56(4.1) moves to a contributor of a trust's payout
     * alike (s. 74.3 and s. 56(4.1) reach a dividend whatever pays it, a draw shared across the classes drawn or a
     * top-up). Their income only grows with the dividend, so it's the most whose furthest past their room is still within
     * it: found where that reaches a cent past, then in cents below it (one exactly at a room of nil, the dividend
     * adding nothing of theirs, stops nothing). {@code except}: whose own ceiling is the caller's (a top-up's person, its
     * target).
     */
    private Money withinTheRooms(Function<Money, Map<PersonId, Money>> added, Money most, @Nullable PersonId except) {
        var atMost = added.apply(most);
        var whose = atMost.keySet().stream()
                .filter(p -> !p.equals(except))
                .filter(p -> capRoom.apply(timeline.getPerson(p)).isPresent())
                .toList();
        if (whose.isEmpty() || !pastTheRooms(atMost, whose).isGreaterThan(Money.ZERO)) {
            return most;
        }
        UnaryOperator<Money> past = amount -> pastTheRooms(added.apply(amount), whose);
        if (past.apply(Money.ZERO).isGreaterThan(Money.ZERO)) {
            return Money.ZERO;
        }
        long cents = cents(
                Root.rising(past, Money.CENT, Money.ZERO, most, ROOM_STEPS).value());
        return past.apply(ofCents(cents)).isGreaterThan(Money.ZERO) ? ofCents(mostWithin(past, cents)) : ofCents(cents);
    }

    /**
     * The most cents under {@code over}, which is past the rooms, that is within them: stepping down by doubling to a
     * cent within (nil is), then halving between via {@link Threshold#least}. The root's half cent is of how far past,
     * so where a dividend adds only a small share to the one furthest past, the cents within are many below it.
     */
    private static long mostWithin(UnaryOperator<Money> past, long over) {
        long drop = Threshold.least(
                        1L,
                        over,
                        step -> !past.apply(ofCents(over - step)).isGreaterThan(Money.ZERO),
                        1L,
                        ROOM_SEARCH_LIMIT)
                .value();
        return over - drop;
    }

    /** How far the taxpayer furthest past their income ceiling is with this added (negative: within it). */
    private Money pastTheRooms(Map<PersonId, Money> added, List<PersonId> whose) {
        Money most = null;
        for (var id : whose) {
            Money past = added.getOrDefault(id, Money.ZERO)
                    .minus(capRoom.apply(timeline.getPerson(id)).orElseThrow());
            most = most == null ? past : most.max(past);
        }
        return requireNonNull(most);
    }

    /**
     * What a trial adds to each taxpayer's income: the holders' parts, and what the trusts holding some of the classes
     * make each taxpayer's of theirs, contributors' included (TrustPaying).
     */
    private Map<PersonId, Money> addedIncome(DividendTrial trial, Map<PersonId, Money> parts) {
        var added = new LinkedHashMap<>(parts);
        trusts.trialIncome(trial)
                .values()
                .forEach(byTaxpayer -> byTaxpayer.forEach((taxpayer, bySlip) ->
                        bySlip.values().forEach(income -> added.merge(taxpayer, income.total(), Money::plus))));
        return added;
    }

    /** What the day's draws levelled to this amount add to each taxpayer's income. */
    private Map<PersonId, Money> drawnIncome(CorporateSource source, LocalDate date, Money amount) {
        var trial = drawsTrial(source.corporationId(), date, drawsOnClasses(source, amount, date));
        return addedIncome(trial, trial.paid());
    }

    /**
     * The most of a top-up to the person, up to {@code most}, that takes no other taxpayer past their income ceiling,
     * where a trust holds some of their class (withinTheRooms; the class's holders' parts as fill pays them).
     */
    Money topUpWithinTheRooms(CorporateSource source, PersonId personId, Money most, LocalDate date) {
        var fundingClass =
                source.classes().any() ? source.classes().of(personId, date) : Optional.<FundingClass>empty();
        if (fundingClass.isEmpty() || !fundingClass.get().heldByTrusts() || !most.isPositive()) {
            return most;
        }
        var c = fundingClass.get();
        boolean redeeming = c.frozen() && funding.freezeRedemptions().isRedeeming(source.corporationId(), date);
        return withinTheRooms(
                amount -> {
                    if (redeeming) {
                        var payment = classPayment(
                                c,
                                source.corporationId(),
                                c.declared(c.toTaxpayersPaying(personId, amount)),
                                date,
                                false,
                                declared -> typing.trialTopUp(source.corporationId(), date, declared));
                        return addedIncome(
                                DividendTrial.topUp(source.corporationId(), date, c, payment.typedSplit()),
                                payment.taxpayersDividends());
                    }
                    var topUp = TopUpOnClass.of(
                            c, personId, amount, declared -> typing.trialTopUp(source.corporationId(), date, declared));
                    return addedIncome(
                            DividendTrial.topUp(source.corporationId(), date, c, topUp.split()), topUp.parts());
                },
                most,
                personId);
    }

    /**
     * Shares a shortfall dividend among the living recipients: levels them up from their income so far, never past a
     * cap, as the classes' draws are levelled ({@link #levelled}). Returns each one's share (none without recipients).
     */
    Map<PersonId, Money> assign(CorporateSource source, Money amount, LocalDate date) {
        if (source.classes().any()) {
            return assignOnClasses(source, amount, date);
        }
        var people = recipients(source, date);
        if (people.isEmpty() || !amount.isPositive()) {
            return Map.of();
        }
        // Each recipient a line from their income so far, a dollar of level a dollar paid, capped at their room.
        var lines = people.stream()
                .map(person -> Line.builder()
                        .base(incomeSoFar.apply(person))
                        .slope(BigDecimal.ONE)
                        .cap(room(source, person, date).orElse(null))
                        .weight(BigDecimal.ONE)
                        .build())
                .toList();
        var drawn = levelled(lines, amount);
        // Each paid to the cent (a share that rounds to nothing books no dividend); what rounding leaves over or under
        // goes to the first recipient paid with room for it, so they add up to the shortfall to the cent.
        Money rest = amount.minus(drawn.stream().collect(Money.summing()));
        var shares = new LinkedHashMap<PersonId, Money>();
        for (int i = 0; i < people.size(); i++) {
            Money share = drawn.get(i);
            if (share.isPositive()) {
                Money cap = lines.get(i).cap();
                Money fits = cap != null ? cap.minus(share) : rest;
                Money adjust = rest.isLessThan(Money.ZERO) ? rest.max(share.negate()) : rest.min(fits);
                share = share.plus(adjust);
                rest = rest.minus(adjust);
            }
            shares.put(people.get(i).getId(), share);
        }
        var redemptions = funding.freezeRedemptions();
        var splits = new LinkedHashMap<PersonId, RedemptionSplit>();
        shares.forEach((id, share) -> {
            if (share.isPositive()) {
                splits.put(id, redemptions.redeem(source.corporationId(), id, share, date));
            }
        });
        Money paid = Money.ZERO;
        for (var split : splits.values()) {
            if (split.totalDividend().isPositive()) {
                paid = paid.plus(split.totalDividend());
            }
        }
        // One dividend, typed when it's paid; each person's share of it of its types alike.
        var types = paid.isPositive() ? typing.typeOthers(source.corporationId(), date, paid) : Dividends.NONE;
        var typed = paid.isPositive() ? typing.othersOf(source.corporationId()) : null;
        for (var entry : splits.entrySet()) {
            Money div = entry.getValue().totalDividend();
            var theirs = div.isPositive() ? partOf(types, div, paid) : Dividends.NONE;
            var split = redemptions.typed(source.corporationId(), entry.getKey(), entry.getValue(), theirs, false);
            bookPayment(source, entry.getKey(), split, date, HouseholdFlow.Reason.PAYMENT);
            if (typed != null && div.isPositive()) {
                typed.to(entry.getKey(), date, theirs);
                typing.paidOnFreeze(
                        source.corporationId(),
                        DividendTyping.PaidOnFreeze.builder()
                                .typed(typed)
                                .personId(entry.getKey())
                                .day(date)
                                .split(split)
                                .paid(theirs)
                                .onTheFrozenShares(false)
                                .build());
            }
        }
        return shares;
    }

    /**
     * A shortfall dividend on the day's classes (each share of a class paid alike): levelled
     * across the classes, each paying its taxpayer holders by their shares; the classes whose holders are all free of
     * TOSI first. Returns what each person receives.
     */
    private Map<PersonId, Money> assignOnClasses(CorporateSource source, Money amount, LocalDate date) {
        if (!amount.isPositive()) {
            return Map.of();
        }
        Map<FundingClass, Money> drawn = drawsOnClasses(source, amount, date);
        if (!trusts.trialCash(drawsTrial(source.corporationId(), date, drawn)).isEmpty()) {
            drawn = drawsReaching(source, amount, date);
        }
        boolean corpRedeeming = funding.freezeRedemptions().isRedeeming(source.corporationId(), date);
        var paid = new LinkedHashMap<PersonId, Money>();
        for (var draw : drawn.entrySet()) {
            var c = draw.getKey();
            if (c.frozen() && corpRedeeming) {
                var payment = classPayment(
                        c,
                        source.corporationId(),
                        c.declared(draw.getValue()),
                        date,
                        true,
                        total -> typing.typeOthers(source.corporationId(), date, total));
                payment.redemptions()
                        .forEach((holder, split) ->
                                bookPayment(source, holder, split, date, HouseholdFlow.Reason.PAYMENT));
                payment.taxpayersCash().forEach((holder, cash) -> paid.merge(holder, cash, Money::plus));
                trusts.drawnOn(
                        source, c, date, Money.sum(payment.taxpayersDividends().values()));
                if (payment.totalDividends().isPositive()) {
                    var typed = typing.othersOf(source.corporationId());
                    typed.onClass(c, date, payment.typedSplit());
                    typing.paidOnFreezes(source.corporationId(), typed, c, date, payment.redemptions(), payment.paid());
                    bookDependants(source.corporationId(), date, payment.typedSplit());
                }
            } else {
                // Declared to the cent, each kind its own dividend split among every holder: each taxpayer is paid the
                // sum of their parts (FundingClass.split), what's drawn.
                var split = c.split(typing.typeOthers(source.corporationId(), date, c.declared(draw.getValue())));
                var toTaxpayers = TypedDividends.taxpayersPaid(c, split);
                toTaxpayers.forEach((holder, part) -> {
                    book(source, holder, part, date, HouseholdFlow.Reason.PAYMENT);
                    paid.merge(holder, part, Money::plus);
                });
                trusts.drawnOn(source, c, date, Money.sum(toTaxpayers.values()));
                typing.othersOf(source.corporationId()).onClass(c, date, split);
                bookDependants(source.corporationId(), date, split);
            }
        }
        // What the trusts holding some of its classes pay out of the day's dividends, as their T3s decide it: their
        // money comes with the draw's deposit (DividendSource). The draw only adds to what each received: every
        // dividend is typed when it's paid (rebook).
        trusts.rebookTrusts(source.corporationId(), date).forEach((person, paidOn) -> {
            paid.merge(person, paidOn, Money::plus);
            paidOnBooked = paidOnBooked.plus(paidOn);
        });
        return paid;
    }

    @Builder
    record ClassPayment(
            Map<PersonId, RedemptionSplit> redemptions,
            Map<PersonId, Money> taxpayersCash,
            Map<PersonId, Money> taxpayersDividends,
            Money totalDividends,
            Map<PartyId, Dividends> typedSplit,
            Map<PersonId, Dividends> paid) {

        ClassPayment {
            redemptions = Maps.copyOf(redemptions);
            taxpayersCash = Maps.copyOf(taxpayersCash);
            taxpayersDividends = Maps.copyOf(taxpayersDividends);
            typedSplit = Maps.copyOf(typedSplit);
            paid = Maps.copyOf(paid);
        }
    }

    ClassPayment classPayment(
            FundingClass c,
            CorporationId corporationId,
            Money declaredCash,
            LocalDate date,
            boolean mutate,
            Function<Money, Dividends> type) {
        var cashSplit = c.split(Dividends.of(DividendType.NON_ELIGIBLE, declaredCash));
        var redemptions = new LinkedHashMap<PersonId, RedemptionSplit>();
        var taxpayersCash = new LinkedHashMap<PersonId, Money>();
        var taxpayersDividends = new LinkedHashMap<PersonId, Money>();
        var dividendTargets = new LinkedHashMap<PartyId, Money>();
        Money totalDividends = Money.ZERO;
        var tracker = funding.freezeRedemptions();
        for (var entry : cashSplit.entrySet()) {
            PartyId holder = entry.getKey();
            Money cash = entry.getValue().total();
            var person = holder.findPerson().filter(c.holders()::containsKey);
            if (person.isPresent()) {
                PersonId p = person.get();
                var split = mutate
                        ? tracker.redeem(corporationId, p, cash, date)
                        : tracker.quote(corporationId, p, cash, date);
                redemptions.put(p, split);
                taxpayersCash.put(p, cash);
                Money div = split.totalDividend();
                taxpayersDividends.put(p, div);
                dividendTargets.put(holder, div);
                totalDividends = totalDividends.plus(div);
            } else {
                dividendTargets.put(holder, cash);
                totalDividends = totalDividends.plus(cash);
            }
        }
        var typed = totalDividends.isPositive()
                ? apportionDividends(type.apply(totalDividends), dividendTargets)
                : emptyDividendsFor(dividendTargets.keySet());
        // Each redemption's loss once its dividend is typed (s. 112(3)(a)): a payment declared on the frozen shares.
        var settled = new LinkedHashMap<PersonId, RedemptionSplit>();
        var paidTo = new LinkedHashMap<PersonId, Dividends>();
        for (var entry : cashSplit.entrySet()) {
            entry.getKey().findPerson().filter(redemptions::containsKey).ifPresent(p -> {
                var split = getRequired(redemptions, p);
                var paid = typed.getOrDefault(entry.getKey(), Dividends.NONE);
                settled.put(p, mutate ? tracker.typed(corporationId, p, split, paid, true) : split.typed(paid));
                paidTo.put(p, paid);
            });
        }
        return ClassPayment.builder()
                .redemptions(settled)
                .taxpayersCash(taxpayersCash)
                .taxpayersDividends(taxpayersDividends)
                .totalDividends(totalDividends)
                .typedSplit(typed)
                .paid(paidTo)
                .build();
    }

    private static Map<PartyId, Dividends> emptyDividendsFor(Set<PartyId> holders) {
        var none = new LinkedHashMap<PartyId, Dividends>();
        holders.forEach(h -> none.put(h, Dividends.NONE));
        return none;
    }

    private static Map<PartyId, Dividends> apportionDividends(Dividends mix, Map<PartyId, Money> targets) {
        var weights = new LinkedHashMap<PartyId, WorkingMoney>();
        targets.forEach((holder, target) -> weights.put(holder, target.toWorking()));
        var capital =
                mix.capital().isPositive() ? mix.capital().sharedAtTheCentByFigures(weights) : Map.<PartyId, Money>of();
        var eligibleWeights = new LinkedHashMap<PartyId, WorkingMoney>();
        targets.forEach((holder, target) -> eligibleWeights.put(
                holder,
                target.minus(capital.getOrDefault(holder, Money.ZERO))
                        .atLeastZero()
                        .toWorking()));
        var eligible = mix.eligible().isPositive()
                ? mix.eligible().sharedAtTheCentByFigures(eligibleWeights)
                : Map.<PartyId, Money>of();
        var split = new LinkedHashMap<PartyId, Dividends>();
        targets.forEach((holder, target) -> {
            Money cap = capital.getOrDefault(holder, Money.ZERO);
            Money elig = eligible.getOrDefault(holder, Money.ZERO);
            split.put(
                    holder,
                    Dividends.builder()
                            .capital(cap)
                            .eligible(elig)
                            .nonEligible(target.minus(cap).minus(elig))
                            .build());
        });
        return split;
    }

    /** What the top-ups booked as the trusts' payouts to each person (the cash they bring), since last asked. */
    Map<PersonId, Money> topUpPaidOn() {
        var paid = topUpPaidOn;
        topUpPaidOn = new LinkedHashMap<>();
        return paid;
    }

    /** What the draws so far booked as the trusts' payouts to the household (the cash they bring), since last asked. */
    Money paidOnBooked() {
        Money booked = paidOnBooked;
        paidOnBooked = Money.ZERO;
        return booked;
    }

    /** What the draws or top-ups booked as dividends to dependants (the cash they bring), since last asked. */
    Map<PersonId, Money> dependantCashBooked() {
        if (dependantCashBooked.isEmpty()) {
            return Map.of();
        }
        var paid = dependantCashBooked;
        dependantCashBooked = new LinkedHashMap<>();
        return paid;
    }

    /**
     * Books a dependant holder's part of a class dividend into their cash account (or the cash-flow account) on the day
     * it is declared, typed as the capacity elects on that day.
     */
    private void bookDependants(CorporationId corporationId, LocalDate date, Map<PartyId, Dividends> split) {
        if (dependantIds.isEmpty()) {
            return;
        }
        var capacity = funding.capacity(corporationId, date);
        split.forEach((holder, part) -> holder.findPerson()
                .filter(dependantIds::contains)
                .ifPresent(dependantId -> {
                    var elected = TypedDividends.atTheCent(capacity.elected(date, part));
                    Money total = elected.total();
                    if (!total.isPositive()) {
                        return;
                    }
                    AccountId target = cashAccountIdOf.apply(dependantId);
                    for (var type : List.of(DividendType.CAPITAL, DividendType.ELIGIBLE, DividendType.NON_ELIGIBLE)) {
                        Money amt = elected.amountOf(type);
                        if (amt.isPositive()) {
                            booked.book(HouseholdFlow.Income.builder()
                                    .date(date)
                                    .amount(amt)
                                    .toAccountId(target)
                                    .personId(dependantId)
                                    .payerId(corporationId)
                                    .gross(amt)
                                    .withheld(Money.ZERO)
                                    .deductions(TaxableAmounts.NONE)
                                    .origin(FlowOrigin.STRATEGY)
                                    .character(TaxCharacter.of(type))
                                    .build());
                        }
                    }
                    dependantCashBooked.merge(dependantId, total, Money::plus);
                }));
    }

    /**
     * The least draws on the day's classes whose dividends, with what the trusts holding some of them pay the household
     * of them (TrustPaying, each payout at the cent), pay it at least the amount: the need is met, and what they pay
     * past it (a cent or so, as the trusts' payouts step) stays in the cash-flow account, cash the household holds. What
     * they pay is a step function of the draw, so it's found in cents, from the levelling's linear guess (the rate the
     * whole amount's draw pays at) with a small bracket around it, then halved; no further than the amount's own draw,
     * nor the classes' rooms.
     */
    private Map<FundingClass, Money> drawsReaching(CorporateSource source, Money amount, LocalDate date) {
        long most = cents(amount);
        Money paidMost = paying(source, date, drawsOnClasses(source, ofCents(most), date));
        if (!paidMost.isGreaterThan(amount)) {
            return drawsOnClasses(source, ofCents(most), date);
        }
        long guess = Math.min(
                most - 1, cents(amount.proRata(amount, paidMost).toMoney(Precision.CENTS, RoundingMode.HALF_UP)));
        long hi = Threshold.least(1L, most, c -> paysAtLeast(source, date, c, amount), guess, ROOM_SEARCH_LIMIT)
                .value();
        return drawsOnClasses(source, ofCents(hi), date);
    }

    /** Whether the draws levelled to these cents pay the household at least the amount. */
    private boolean paysAtLeast(CorporateSource source, LocalDate date, long cents, Money amount) {
        return !paying(source, date, drawsOnClasses(source, ofCents(cents), date))
                .isLessThan(amount);
    }

    private static long cents(Money amount) {
        return amount.cents();
    }

    private static Money ofCents(long cents) {
        return Money.of(BigDecimal.valueOf(cents, 2));
    }

    /**
     * What these draws pay the household: the taxpayers' dividends, each their parts of each class's split, and the
     * trusts' payouts.
     */
    private Money paying(CorporateSource source, LocalDate date, Map<FundingClass, Money> draws) {
        var trial = drawsTrial(source.corporationId(), date, draws);
        return Money.sum(trial.paidCash().values())
                .plus(Money.sum(trusts.trialCash(trial).values()));
    }

    /**
     * The draws on the day's classes that pay their taxpayer holders the amount, levelled, each at the cent
     * (assignOnClasses).
     */
    private Map<FundingClass, Money> drawsOnClasses(CorporateSource source, Money amount, LocalDate date) {
        var drawn = new LinkedHashMap<FundingClass, Money>();
        Money left = amount;
        for (var tier : tiers(source, date)) {
            if (!left.isPositive()) {
                break;
            }
            var lines = lines(source, tier, false, date);
            var draws = levelled(lines, left);
            for (int i = 0; i < draws.size(); i++) {
                if (!draws.get(i).isZero()) {
                    drawn.merge(tier.get(i).fundingClass(), draws.get(i), Money::plus);
                    left = left.minus(draws.get(i));
                }
            }
        }
        // Rounding leaves a sliver over or under; it goes to the first class drawn.
        if (left.isZero() && !drawn.isEmpty()) {
            var first = drawn.keySet().iterator().next();
            drawn.merge(first, left, Money::plus);
        }
        // Each declared to the cent: their total at the cent shared by the levelling's draws, so an amount in whole
        // cents is paid in full (one rounded each way could fall a cent short); where the tiers ran out before the
        // amount, their rooms' total in whole cents, never past them.
        var weights = new LinkedHashMap<FundingClass, WorkingMoney>();
        drawn.forEach((c, draw) -> weights.put(c, draw.toWorking()));
        Money total = Money.sum(drawn.values());
        boolean ranOut = left.isPositive() && !left.isZero();
        return (ranOut ? total.roundedTo(Money.CENT, RoundingMode.FLOOR) : total).sharedAmongByFigures(weights);
    }

    /**
     * This part of dividends of these types totalling the whole, each type's share alike: a dividend on no class typed
     * to the persons paid it, each one's part fixed by the levelling (assign), not shared among holders; the year's
     * DividendLedger.shared types what each was paid.
     */
    private static Dividends partOf(Dividends mix, Money part, Money whole) {
        if (!whole.isPositive()) {
            return Dividends.NONE;
        }
        return Dividends.builder()
                .capital(mix.capital().proRata(part, whole).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .eligible(mix.eligible().proRata(part, whole).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .nonEligible(mix.nonEligible().proRata(part, whole).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .build();
    }
}
