package com.jagsits.financial.planning.shareholder;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.emptySet;
import static java.util.Collections.unmodifiableMap;
import static java.util.Collections.unmodifiableSet;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.solver.Threshold;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.PersonsExcludedDividends;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.funding.DividendReceived;
import com.jagsits.financial.planning.household.funding.FreezeRedemptions;
import com.jagsits.financial.planning.household.funding.RedemptionSplit;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Tracks redeeming estate freezes across a projection run, computing each share redemption's paid-up capital returned
 * and deemed dividend under ITA s. 84(3), proceeds of disposition under s. 54 "proceeds of disposition" (j), capital
 * gain or loss against prorated ACB, and affiliated stop-loss denials and ACB bumps under s. 40(3.6).
 */
public final class FreezeRedemptionTracker implements FreezeRedemptions {

    private static final int CASH_SEARCH_LIMIT = 80;

    private final CorporateTaxCalculator corporateTaxCalculator;
    private final List<Corporation> corporations;
    private final Set<PersonId> taxpayers;
    private final LifeEvents events;
    private final Market market;
    private final LawChanges lawChanges;
    private final Shareholders shareholders;
    private final Associations associations;
    private final LocalDate planStart;
    private final Rate smallHoldingThreshold;
    /** By corporation, what s. 112(3.01) leaves out of a person's capital dividends on its shares. */
    private final Map<CorporationId, PersonsExcludedDividends> excluded = new HashMap<>();

    private final Map<CorporationId, CorpState> states = new LinkedHashMap<>();
    private final Map<CorporationId, SortedMap<Year, FrozenShares.Redemptions>> history = new LinkedHashMap<>();
    /**
     * By corporation, the year's redemptions and typings applied, in order, from its state as the year opened: a retype
     * settles them again (resettled).
     */
    private Map<CorporationId, YearLog> logs = new HashMap<>();
    /**
     * The year before's logs, kept only where a retype can reach it (keepTheYearBefore): a corporation's taxation year
     * that began in it, closed in this one.
     */
    private @Nullable Map<CorporationId, YearLog> earlierLogs;

    private boolean keepsTheYearBefore;

    private @Nullable BiFunction<CorporationId, LocalDate, @Nullable Money> netAssetsOnDay;
    private @Nullable Function<CorporationId, List<DividendReceived>> receivedOnShares;

    public FreezeRedemptionTracker(
            CorporateTaxCalculator corporateTaxCalculator,
            List<Corporation> corporations,
            Set<PersonId> taxpayers,
            LifeEvents events,
            Market market,
            LawChanges lawChanges,
            Shareholders shareholders,
            Associations associations,
            LocalDate planStart,
            Rate smallHoldingThreshold) {
        this.corporateTaxCalculator = requireNonNull(corporateTaxCalculator);
        this.corporations = List.copyOf(corporations);
        this.taxpayers = Set.copyOf(taxpayers);
        this.events = requireNonNull(events);
        this.market = requireNonNull(market);
        this.lawChanges = requireNonNull(lawChanges);
        this.shareholders = requireNonNull(shareholders);
        this.associations = requireNonNull(associations);
        this.planStart = requireNonNull(planStart);
        this.smallHoldingThreshold = requireNonNull(smallHoldingThreshold);
    }

    private PersonsExcludedDividends excluded(CorporationId id) {
        return excluded.computeIfAbsent(
                id,
                _ -> new PersonsExcludedDividends(
                        corporation(id), associations, shareholders, events, planStart, smallHoldingThreshold));
    }

    /** Supplies live pre-payment corporate net assets on {@code date} when running inside a lockstep projection. */
    public void netAssetsOnDay(BiFunction<CorporationId, LocalDate, @Nullable Money> netAssetsOnDay) {
        this.netAssetsOnDay = requireNonNull(netAssetsOnDay);
    }

    /**
     * Supplies what each person received on a corporation's shares in the plan's years closed so far, as its books keep
     * them for s. 112(3)(a), when running inside a lockstep projection.
     */
    public void receivedOnShares(Function<CorporationId, List<DividendReceived>> receivedOnShares) {
        this.receivedOnShares = requireNonNull(receivedOnShares);
    }

    /**
     * Keeps each year's redemptions and typings a year longer, for a retype of the year before at a close in the year
     * (resettled): where a corporation's taxation year ends on a day other than December 31.
     */
    public void keepTheYearBefore() {
        this.keepsTheYearBefore = true;
    }

    /** {@link #startYear(Year, Supplier, List)} with no dividends scheduled on no class. */
    public void startYear(Year year, Supplier<CorporateAttributions.SoFar> soFar) {
        startYear(year, soFar, List.of());
    }

    /**
     * Initializes any freeze whose effective year starts in {@code year} and opens each active freeze's annual
     * redemption room for {@code year}. {@code scheduledOnNoClass}: the year's dividends the plan schedules to persons on no
     * class, each received on the shares they hold on its day (ClosingFreezeClasses.on's convention), so on their
     * frozen shares by their part of them, which a later redemption takes its part of (s. 112(3)(a)).
     */
    public void startYear(
            Year year, Supplier<CorporateAttributions.SoFar> soFar, List<DividendReceived> scheduledOnNoClass) {
        boolean needsInit = corporations.stream()
                .anyMatch(c ->
                        c.findFreeze().filter(f -> !f.getYear().isAfter(year)).isPresent()
                                && c.getFreezePayouts().redeemsShares()
                                && !states.containsKey(c.getId()));
        if (needsInit) {
            var run = soFar.get();
            var result = Freezes.of(Freezes.Inputs.builder()
                    .corporateTax(corporateTaxCalculator)
                    .corporations(corporations)
                    .taxpayers(taxpayers)
                    .lastYear(year)
                    .years(run.corporations())
                    .paidIn(run.paidByCorporations())
                    .events(events)
                    .market(market)
                    .lawChanges(lawChanges)
                    .windUpLosses(run.windUpLosses())
                    .shareholders(shareholders)
                    .redemptions(snapshots())
                    .build());
            result.frozen().forEach((id, shares) -> {
                if (shares.payouts().redeemsShares() && !states.containsKey(id)) {
                    var before = receivedBeforeTheFreeze(corporation(id), shares);
                    states.put(id, CorpState.of(shares, before, smallOf(id, shares, before)));
                }
            });
        }
        if (keepsTheYearBefore) {
            earlierLogs = logs;
            logs = new HashMap<>();
        } else {
            logs.clear();
        }
        states.forEach((id, state) -> {
            closeRedeemed(state, id, year.atDay(1));
            state.openYear(year, market);
            state.pending.clear();
            if (!year.isBefore(state.year)) {
                scheduledOnNoClass.stream()
                        .filter(r -> r.payerId().equals(id)
                                && r.findShareClassId().isEmpty()
                                && Year.from(r.date()).equals(year))
                        .sorted(Comparator.comparing(DividendReceived::date))
                        .forEach(state.pending::add);
            }
            logs.put(id, new YearLog(year, state.copy(true)));
        });
    }

    /** Records end-of-year redemption state after all draws in {@code year} are complete. */
    public void endYear(Year year) {
        states.forEach((id, state) -> {
            passDeaths(state, id, year.atDay(year.length()).plusDays(1));
            receive(state, corporation(id), LocalDate.MAX);
            history.computeIfAbsent(id, _ -> new TreeMap<>()).put(year, state.snapshot());
        });
    }

    /**
     * Each freezor's dividends in the plan's years before the freeze on the shares they exchanged for the frozen ones
     * (s. 112(7)(a): received on the frozen shares): one declared on a class they froze some of, all of it (the frozen
     * shares the only new shares given for it); one on no class, the part of it on those classes by the shares they
     * held of each that day (ClosingFreezeClasses.on, as a closing takes them).
     */
    private List<DividendReceived> receivedBeforeTheFreeze(Corporation corporation, FrozenShares shares) {
        if (receivedOnShares == null) {
            return List.of();
        }
        var frozenOf = ShareValues.frozenOf(corporation, shares);
        var froze = new LinkedHashMap<PersonId, Set<ShareClassId>>();
        corporation
                .getShareholders()
                .forEach(holder -> holder.getHolderId()
                        .findPerson()
                        .ifPresent(person -> holder.getHoldings().forEach(h -> {
                            if (frozenOf.getOrDefault(h, BigDecimal.ZERO).signum() > 0) {
                                froze.computeIfAbsent(person, _ -> new LinkedHashSet<>())
                                        .add(h.getShareClassId());
                            }
                        })));
        LocalDate frozenOn = shares.year().atDay(1);
        var before = new ArrayList<DividendReceived>();
        for (var r : receivedOnShares.apply(corporation.getId())) {
            var classes = froze.get(r.personId());
            if (classes == null || !r.date().isBefore(frozenOn)) {
                continue;
            }
            var declared = r.findShareClassId();
            if (declared.isPresent()) {
                if (classes.contains(declared.get())) {
                    before.add(r);
                }
                continue;
            }
            var weights = sharesHeld(corporation, r.personId(), r.date());
            if (weights.isEmpty()) {
                continue;
            }
            var capital = r.dividends().capital().sharedAmong(weights);
            var eligible = r.dividends().eligible().sharedAmong(weights);
            var nonEligible = r.dividends().nonEligible().sharedAmong(weights);
            for (var k : classes) {
                if (weights.containsKey(k)) {
                    before.add(r.toBuilder()
                            .dividends(Dividends.builder()
                                    .capital(capital.getOrDefault(k, Money.ZERO))
                                    .eligible(eligible.getOrDefault(k, Money.ZERO))
                                    .nonEligible(nonEligible.getOrDefault(k, Money.ZERO))
                                    .build())
                            .build());
                }
            }
        }
        return before;
    }

    /**
     * Of each person's dividends {@code received}, and of those before the plan on the shares the freeze exchanged
     * ({@code shares}' initialDividends, (a) read on the plan's holders at its start: PersonsExcludedDividends), the
     * capital received while s. 112(3.01)(a) held: what (3.01) leaves out of (3)(a)(i) at a redemption on shares owned
     * throughout the 365 days before it.
     */
    private Map<PersonId, Money> smallOf(CorporationId id, FrozenShares shares, List<DividendReceived> received) {
        var small = new LinkedHashMap<PersonId, Money>();
        shares.initialDividends().forEach((p, before) -> {
            if (before.capital().isPositive() && excluded(id).smallHolding(p, planStart)) {
                small.merge(p, before.capital(), Money::plus);
            }
        });
        received.forEach(r -> {
            if (r.dividends().capital().isPositive() && excluded(id).smallHolding(r.personId(), r.date())) {
                small.merge(r.personId(), r.dividends().capital(), Money::plus);
            }
        });
        return small;
    }

    /** Each person's dividends of {@code received}, every kind together. */
    private static Map<PersonId, Dividends> byPerson(List<DividendReceived> received) {
        var by = new LinkedHashMap<PersonId, Dividends>();
        received.forEach(r -> by.merge(r.personId(), r.dividends(), Dividends::plus));
        return by;
    }

    /**
     * The year's dividends scheduled on no class before {@code before}, each on the frozen shares its recipient held
     * that day by their part of their shares ({@link #frozenPart}): received on them, a later redemption takes its
     * part.
     */
    private void receive(CorpState state, Corporation corporation, LocalDate before) {
        while (!state.pending.isEmpty() && state.pending.peekFirst().date().isBefore(before)) {
            var r = state.pending.pollFirst();
            BigDecimal part = frozenPart(state, corporation, r.personId(), r.date());
            if (part.signum() > 0) {
                var on = partOf(r.dividends(), part);
                state.received.merge(r.personId(), on, Dividends::plus);
                if (on.capital().isPositive() && excluded(corporation.getId()).smallHolding(r.personId(), r.date())) {
                    state.smallReceived.merge(r.personId(), on.capital(), Money::plus);
                }
            }
        }
    }

    /**
     * The part of the person's shares on the day that are their frozen shares left (a dividend on no class received
     * on the shares they held that day, by their shares of each, a convention: docs/model/corporations.md): those of
     * each freezor whose they are that year, as redemptions left them; the rest their other shares as the plan enters
     * them, the frozen ones as frozen, and the freeze's new shares they hold.
     */
    private BigDecimal frozenPart(CorpState state, Corporation corporation, PersonId person, LocalDate day) {
        Year year = Year.from(day);
        BigDecimal issued = BigDecimal.ZERO;
        BigDecimal held = BigDecimal.ZERO;
        for (var entry : state.frozen.entrySet()) {
            var freezor = entry.getKey();
            if (!entry.getValue().isPositive()
                    || !InheritedShares.holderIn(events, freezor, year).equals(person)) {
                continue;
            }
            BigDecimal shares = state.frozenShares.getOrDefault(freezor, BigDecimal.ZERO);
            issued = issued.add(shares);
            held = held.add(ShareValues.sharesLeft(
                    shares, state.remainingValue.getOrDefault(freezor, Money.ZERO), entry.getValue()));
        }
        if (held.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal entered =
                sharesHeld(corporation, person, day).values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        var newShares = shareholders.newShares(corporation, day).get(person);
        BigDecimal others = entered.subtract(issued).max(BigDecimal.ZERO);
        if (newShares != null) {
            others = others.add(newShares.getShares().max(BigDecimal.ZERO));
        }
        return Ratio.of(held, held.add(others)).decimal(MathContext.DECIMAL128);
    }

    /**
     * The person's shares of each class on the day as the plan enters them: a holder dead before it, their heir's (as
     * PersonsDividendsOnShares takes them for a closing).
     */
    private Map<ShareClassId, BigDecimal> sharesHeld(Corporation corporation, PersonId person, LocalDate day) {
        var shares = new LinkedHashMap<ShareClassId, BigDecimal>();
        for (var h : shareholders.on(corporation, day)) {
            var holder = h.getHolderId().findPerson();
            if (holder.isEmpty()) {
                continue;
            }
            PersonId p = holder.get();
            while (events.findDeath(p).filter(d -> d.isBefore(day)).isPresent()) {
                var heir = events.findHeir(p);
                if (heir.isEmpty()) {
                    break;
                }
                p = heir.get();
            }
            if (p.equals(person)) {
                h.getHoldings().forEach(holding -> {
                    if (holding.getShares().signum() > 0) {
                        shares.merge(holding.getShareClassId(), holding.getShares(), BigDecimal::add);
                    }
                });
            }
        }
        return shares;
    }

    private Corporation corporation(CorporationId id) {
        return corporations.stream()
                .filter(c -> c.getId().equals(id))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No corporation " + id));
    }

    /** Cumulative redemption snapshots by corporation and year end so far. */
    public Map<CorporationId, SortedMap<Year, FrozenShares.Redemptions>> snapshots() {
        var copy = new LinkedHashMap<CorporationId, SortedMap<Year, FrozenShares.Redemptions>>();
        history.forEach((id, byYear) -> copy.put(id, Collections.unmodifiableSortedMap(new TreeMap<>(byYear))));
        return unmodifiableMap(copy);
    }

    public @Nullable Snapshot snapshot() {
        var statesCopy = new LinkedHashMap<CorporationId, CorpState>(states.size());
        states.forEach((id, state) -> statesCopy.put(id, state.copy(true)));
        var historyCopy = new LinkedHashMap<CorporationId, SortedMap<Year, FrozenShares.Redemptions>>(history.size());
        history.forEach((id, byYear) -> historyCopy.put(id, new TreeMap<>(byYear)));
        return new Snapshot(
                statesCopy,
                historyCopy,
                keepsTheYearBefore ? copyLogs(logs) : null,
                keepsTheYearBefore && earlierLogs != null ? copyLogs(earlierLogs) : null);
    }

    public void restore(Snapshot snapshot) {
        states.clear();
        snapshot.states.forEach((id, state) -> states.put(id, state.copy(true)));
        history.clear();
        snapshot.history.forEach((id, byYear) -> history.put(id, new TreeMap<>(byYear)));
        logs.clear();
        if (snapshot.logs != null) {
            logs.putAll(copyLogs(snapshot.logs));
        }
        earlierLogs = snapshot.earlierLogs == null ? null : copyLogs(snapshot.earlierLogs);
    }

    private static Map<CorporationId, YearLog> copyLogs(Map<CorporationId, YearLog> source) {
        var copy = new HashMap<CorporationId, YearLog>(source.size());
        source.forEach((id, log) -> copy.put(id, log.copy()));
        return copy;
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Snapshot {
        private final Map<CorporationId, CorpState> states;
        private final Map<CorporationId, SortedMap<Year, FrozenShares.Redemptions>> history;
        private final @Nullable Map<CorporationId, YearLog> logs;
        private final @Nullable Map<CorporationId, YearLog> earlierLogs;
    }

    @Override
    public boolean isRedeeming(CorporationId corporationId, LocalDate date) {
        var state = states.get(corporationId);
        return state != null && !state.year.isAfter(Year.from(date));
    }

    @Override
    public RedemptionSplit redeem(CorporationId corporationId, PersonId recipientId, Money cashPaid, LocalDate date) {
        var step = new Redeemed(recipientId, cashPaid, date);
        step.split = apply(corporationId, recipientId, cashPaid, date, true, step);
        var log = logs.get(corporationId);
        if (log != null) {
            log.steps.add(step);
            log.bySplit.put(step.split, step);
        }
        return step.split;
    }

    @Override
    public RedemptionSplit quote(CorporationId corporationId, PersonId recipientId, Money cashPaid, LocalDate date) {
        return apply(corporationId, recipientId, cashPaid, date, true, null);
    }

    private RedemptionSplit quoteWithoutStopLoss(
            CorporationId corporationId, PersonId recipientId, Money cashPaid, LocalDate date) {
        return apply(corporationId, recipientId, cashPaid, date, false, null);
    }

    @Override
    public Money maxCashForDividend(
            CorporationId corporationId,
            Collection<PersonId> recipients,
            Money maxDividend,
            Money maxCash,
            LocalDate date) {
        Money cap = maxCash.atLeastZero();
        if (!cap.isPositive()) {
            return Money.ZERO;
        }
        var state = states.get(corporationId);
        if (state == null
                || Year.from(date).isBefore(state.year)
                || !state.remainingPuc.isPositive()
                || !state.totalRemainingValue().isPositive()) {
            return maxDividend.min(cap).atLeastZero();
        }
        Money upper = cap.roundedTo(Money.CENT, RoundingMode.FLOOR);
        if (recipients.size() == 1) {
            PersonId recipient = recipients.iterator().next();
            if (!quoteWithoutStopLoss(corporationId, recipient, upper, date)
                    .totalDividend()
                    .isGreaterThan(maxDividend)) {
                return upper;
            }
            Money guess = analyticCashGuess(state, recipient, Year.from(date), maxDividend, upper);
            // Step from exact guess with binary search if fractional rounding or multi-slice differs by more than
            // cents.
            Money atGuess =
                    quoteWithoutStopLoss(corporationId, recipient, guess, date).totalDividend();
            if (atGuess.compareTo(maxDividend) <= 0) {
                Money nextCent = guess.plus(Money.CENT);
                if (!nextCent.isGreaterThan(upper)
                        && !quoteWithoutStopLoss(corporationId, recipient, nextCent, date)
                                .totalDividend()
                                .isGreaterThan(maxDividend)) {
                    // Fallback search over [guess, min(upper, maxDividend + remainingPuc)].
                    return searchMaxCash(corporationId, recipient, maxDividend, guess, upper, date);
                }
                return guess;
            }
            Money prevCent = guess.minus(Money.CENT).atLeastZero();
            if (!quoteWithoutStopLoss(corporationId, recipient, prevCent, date)
                    .totalDividend()
                    .isGreaterThan(maxDividend)) {
                return prevCent;
            }
            return searchMaxCash(corporationId, recipient, maxDividend, Money.ZERO, guess, date);
        }
        // Multi-recipient draws: aggregate cash divided equally isn't strictly deterministic without levelling weights,
        // so bound conservatively: cannot spend more cash than maxDividend + available PUC on recipients.
        return maxDividend.plus(state.remainingPuc).min(cap).atLeastZero();
    }

    private Money searchMaxCash(
            CorporationId corpId, PersonId recipient, Money maxDividend, Money lo, Money hi, LocalDate date) {
        Money remainingPuc = getRequired(states, corpId).remainingPuc;
        Money upperBound = hi.min(maxDividend.plus(remainingPuc)).roundedTo(Money.CENT, RoundingMode.FLOOR);
        if (lo.isGreaterThan(upperBound)) {
            lo = Money.ZERO;
        }
        Money over = Threshold.least(
                        lo,
                        upperBound,
                        x -> quoteWithoutStopLoss(corpId, recipient, x, date)
                                .totalDividend()
                                .isGreaterThan(maxDividend),
                        upperBound,
                        CASH_SEARCH_LIMIT)
                .value();
        if (!quoteWithoutStopLoss(corpId, recipient, over, date).totalDividend().isGreaterThan(maxDividend)) {
            return over;
        }
        return over.minus(Money.CENT).atLeastZero();
    }

    private Money analyticCashGuess(CorpState state, PersonId recipient, Year year, Money maxDividend, Money upper) {
        Money totalV = state.totalRemainingValue();
        Money totalP = state.remainingPuc;
        Money room = availableRoom(state, recipient, year).min(totalV);
        if (!room.isPositive() || !totalP.isPositive() || !totalV.isPositive()) {
            return maxDividend.min(upper);
        }
        Money pucAtRoom = totalP.proRata(room, totalV)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                .min(totalP);
        Money divAtRoom = room.minus(pucAtRoom);
        if (!maxDividend.isGreaterThan(divAtRoom)) {
            if (!totalV.isGreaterThan(totalP)) {
                return room.min(upper);
            }
            Money denom = totalV.minus(totalP);
            return maxDividend
                    .proRata(totalV, denom)
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    .min(room)
                    .min(upper);
        }
        return maxDividend.plus(pucAtRoom).min(upper);
    }

    private RedemptionSplit apply(
            CorporationId corporationId,
            PersonId recipientId,
            Money cashPaid,
            LocalDate date,
            boolean checkStopLoss,
            @Nullable Redeemed step) {
        boolean mutate = step != null;
        if (!cashPaid.isPositive()) {
            return RedemptionSplit.ZERO;
        }
        var existing = states.get(corporationId);
        Year year = Year.from(date);
        if (existing == null || year.isBefore(existing.year)) {
            return RedemptionSplit.ordinary(cashPaid);
        }
        var state = mutate ? existing : existing.copy(false);
        passDeaths(state, corporationId, date);
        closeRedeemed(state, corporationId, date);
        receive(state, corporation(corporationId), date);
        if (mutate) {
            state.paidOn.put(recipientId, date);
        }
        Money ownRoom = state.room.getOrDefault(recipientId, Money.ZERO);
        Money own = state.frozen.containsKey(recipientId) ? cashPaid.min(ownRoom) : Money.ZERO;
        var slices = new LinkedHashMap<PersonId, Money>();
        if (own.isPositive()) {
            slices.put(recipientId, own);
            state.room.put(recipientId, ownRoom.minus(own));
        }
        Money rest = cashPaid.minus(own);
        if (rest.isPositive()) {
            for (var freezor : state.frozen.keySet()) {
                if (freezor.equals(recipientId) || !canRedeemOthers(state, freezor, recipientId, year)) {
                    continue;
                }
                Money freezorRoom = state.room.getOrDefault(freezor, Money.ZERO);
                Money take = rest.min(freezorRoom);
                if (take.isPositive()) {
                    slices.merge(freezor, take, Money::plus);
                    state.room.put(freezor, freezorRoom.minus(take));
                    rest = rest.minus(take);
                    if (!rest.isPositive()) {
                        break;
                    }
                }
            }
        }
        Money redeemTotal = Money.sum(slices.values());
        Money ordinaryDividend = cashPaid.minus(redeemTotal);
        if (!redeemTotal.isPositive()) {
            return RedemptionSplit.ordinary(cashPaid);
        }

        Money totalValueBefore = state.totalRemainingValue();
        Money totalPucBefore = state.remainingPuc;
        Money legalPucRemoved = redeemedPart(totalPucBefore, redeemTotal, totalValueBefore);
        Money statedCapitalRemoved = redeemedPart(state.remainingStated, redeemTotal, totalValueBefore);
        Money deemedDividend = redeemTotal.minus(legalPucRemoved).atLeastZero();
        Money pucCashReturned = redeemTotal.minus(deemedDividend);
        Money proceeds = pucCashReturned;

        var slotsHeld = heldSlots(state, recipientId, slices.keySet(), year);
        Money heldValueBefore = Money.ZERO;
        Money heldAcbBefore = Money.ZERO;
        for (var f : slotsHeld) {
            heldValueBefore = heldValueBefore.plus(state.remainingValue.getOrDefault(f, Money.ZERO));
            heldAcbBefore = heldAcbBefore.plus(state.remainingAcb.getOrDefault(f, Money.ZERO));
        }
        boolean fullHeld = redeemTotal.compareTo(heldValueBefore) == 0;
        Money acbRedeemed = fullHeld
                ? heldAcbBefore
                : (heldValueBefore.isPositive()
                        ? heldAcbBefore
                                .proRata(redeemTotal, heldValueBefore)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                                .min(heldAcbBefore)
                        : Money.ZERO);

        // s. 112(3)(a) on the shares redeemed, their part of what was received on the recipient's frozen shares (s.
        // 112(7): their own frozen shares the ones they exchanged).
        Dividends receivedOnThem = partOf(
                state.received.getOrDefault(recipientId, Dividends.NONE), fullHeld, redeemTotal, heldValueBefore);
        Money smallOnThem = partOf(
                        state.smallReceived.getOrDefault(recipientId, Money.ZERO),
                        fullHeld,
                        redeemTotal,
                        heldValueBefore)
                .min(receivedOnThem.capital());
        boolean ownShares = slotsHeld.contains(recipientId) && state.frozen.containsKey(recipientId);
        Dividends carried = ownShares
                ? partOf(
                        state.carried.getOrDefault(recipientId, Dividends.NONE), fullHeld, redeemTotal, heldValueBefore)
                : Dividends.NONE;
        Money smallCarried = ownShares
                ? partOf(
                                state.smallCarried.getOrDefault(recipientId, Money.ZERO),
                                fullHeld,
                                redeemTotal,
                                heldValueBefore)
                        .min(carried.capital())
                : Money.ZERO;
        Money carriedCost = ownShares
                ? partOf(
                        state.carriedCost.getOrDefault(recipientId, Money.ZERO), fullHeld, redeemTotal, heldValueBefore)
                : Money.ZERO;
        if (mutate) {
            state.received.computeIfPresent(recipientId, (_, d) -> d.minus(receivedOnThem));
            state.smallReceived.computeIfPresent(recipientId, (_, m) -> m.minus(smallOnThem));
            if (ownShares) {
                state.carried.computeIfPresent(recipientId, (_, d) -> d.minus(carried));
                state.smallCarried.computeIfPresent(recipientId, (_, m) -> m.minus(smallCarried));
                state.carriedCost.computeIfPresent(recipientId, (_, c) -> c.minus(carriedCost));
            }
        }
        // s. 112(3.01): the capital received while (a) held is left out of (i) on shares owned throughout the 365 days
        // before the redemption ((b)), the redemption's own among them where (a) holds on its day.
        boolean ownedThroughout = excluded(corporationId).ownedThroughout(recipientId, date);
        boolean capitalLeftOut = ownedThroughout && excluded(corporationId).smallHolding(recipientId, date);
        Dividends receivedCounted = ownedThroughout ? lessCapital(receivedOnThem, smallOnThem) : receivedOnThem;
        Dividends carriedCounted = ownedThroughout ? lessCapital(carried, smallCarried) : carried;
        if (mutate && deemedDividend.isPositive()) {
            state.deemedDividends
                    .computeIfAbsent(recipientId, _ -> new TreeMap<>())
                    .merge(date, deemedDividend, Money::plus);
        }
        state.remainingPuc = totalPucBefore.minus(legalPucRemoved);
        state.remainingStated = state.remainingStated.minus(statedCapitalRemoved);
        state.redeemedCashThisYear = state.redeemedCashThisYear.plus(redeemTotal);
        slices.forEach((f, amount) -> {
            Money left = state.remainingValue
                    .getOrDefault(f, Money.ZERO)
                    .minus(amount)
                    .atLeastZero();
            state.remainingValue.put(f, left);
            if (mutate) {
                state.valueLeft.computeIfAbsent(f, _ -> new TreeMap<>()).put(date, left);
            }
        });
        updateHeldAcb(state, slotsHeld, heldAcbBefore.minus(acbRedeemed));

        Money rawGainOrLoss = proceeds.minus(acbRedeemed);
        Money recognizedGainOrLoss = rawGainOrLoss;
        boolean lossDenied = false;
        if (checkStopLoss && rawGainOrLoss.isNegative()) {
            Money remainingFrozenValue = state.totalRemainingValue();
            var remainingShares = new LinkedHashMap<PersonId, BigDecimal>();
            state.frozen.forEach((f, initialPart) -> remainingShares.put(
                    f,
                    initialPart.isPositive()
                            ? ShareValues.sharesLeft(
                                    state.frozenShares.getOrDefault(f, BigDecimal.ZERO),
                                    state.remainingValue.getOrDefault(f, Money.ZERO),
                                    initialPart)
                            : BigDecimal.ZERO));
            // Settled again after a retype (resettled): affiliated or not immediately after, as it was found then.
            var after = step != null ? step.after : null;
            if (after == null) {
                Money livePrePaymentAssets = netAssetsOnDay == null ? null : netAssetsOnDay.apply(corporationId, date);
                Money postAssets = livePrePaymentAssets == null
                        ? null
                        : livePrePaymentAssets.minus(cashPaid).atLeastZero();
                after = associations.afterFreezeRedemption(Associations.FreezeRedemptionInputs.builder()
                        .corporationId(corporationId)
                        .shareholder(recipientId)
                        .day(date)
                        .remainingFrozenShares(remainingShares)
                        .remainingFrozenValue(remainingFrozenValue)
                        .redeemedCashThisYear(state.redeemedCashThisYear)
                        .currentNetAssets(postAssets)
                        .build());
                if (step != null) {
                    step.after = after;
                }
            }
            if (after.affiliated()) {
                recognizedGainOrLoss = Money.ZERO;
                lossDenied = true;
                if (mutate) {
                    // What s. 40(3.6)(b) adds is the loss as s. 112(3) leaves it, once the dividend is typed (typed).
                    state.denied.put(
                            recipientId,
                            Denied.builder().slotsHeld(slotsHeld).after(after).build());
                }
            }
        }

        return RedemptionSplit.builder()
                .deemedDividend(deemedDividend)
                .ordinaryDividend(ordinaryDividend)
                .paidUpCapitalReturned(pucCashReturned)
                // What the corporation's capital loses: its stated capital, which the corporations' books take off as
                // their capital stock and their solvency tests read (CorporateFlow.CapitalReturned).
                .statedCapitalRemoved(statedCapitalRemoved)
                .shareGainOrLoss(recognizedGainOrLoss)
                .redeemed(RedemptionSplit.RedeemedShares.builder()
                        .gainOrLoss(rawGainOrLoss)
                        .received(receivedCounted)
                        .carried(carriedCounted)
                        .carriedCost(carriedCost)
                        .lossDenied(lossDenied)
                        .capitalLeftOut(capitalLeftOut)
                        .build())
                .build();
    }

    /**
     * s. 40(3.6) runs on the loss s. 112(3) leaves: (a) denies it, and (b) adds it, "determined without reference to
     * paragraph 40(2)(g) and this subsection" but not without s. 112(3), to the cost of the shares the recipient owns
     * immediately after, as their fair market values share it ({@link #allocateDeniedLossToAcb}, as the redemption found
     * them). The ordinary dividend of a payment declared on the frozen shares was received on those left.
     */
    @Override
    public RedemptionSplit typed(
            CorporationId corporationId,
            PersonId recipientId,
            RedemptionSplit split,
            Dividends paid,
            boolean onTheFrozenShares) {
        var typed = typedOn(corporationId, recipientId, split, paid, onTheFrozenShares);
        var log = logs.get(corporationId);
        if (log != null) {
            var step = new TypedStep(
                    recipientId,
                    split,
                    log.bySplit.get(split) instanceof Redeemed r ? r : null,
                    paid,
                    onTheFrozenShares);
            step.split = typed;
            log.steps.add(step);
            log.bySplit.put(typed, step);
        }
        return typed;
    }

    private RedemptionSplit typedOn(
            CorporationId corporationId,
            PersonId recipientId,
            RedemptionSplit split,
            Dividends paid,
            boolean onTheFrozenShares) {
        var state = states.get(corporationId);
        var typed = split.typed(paid);
        if (state == null) {
            return typed;
        }
        var deemed = paid.part(split.deemedDividend());
        var denied = state.denied.remove(recipientId);
        if (denied != null) {
            Money loss = split.redeemed().lessDividends(deemed);
            Money added = loss.negate().atLeastZero();
            if (added.isPositive()) {
                allocateDeniedLossToAcb(state, recipientId, denied.slotsHeld(), denied.after(), added);
            }
        }
        var ordinary = paid.minus(deemed);
        LocalDate paidOn = getRequired(state.paidOn, recipientId);
        boolean small = excluded(corporationId).smallHolding(recipientId, paidOn);
        if (onTheFrozenShares) {
            if (ordinary.total().isPositive()) {
                receive(state, recipientId, ordinary, small);
            }
        } else if (ordinary.total().isPositive()) {
            // On no class: received on the shares they hold that day, after the redemption.
            BigDecimal part = frozenPart(state, corporation(corporationId), recipientId, paidOn);
            if (part.signum() > 0) {
                receive(state, recipientId, partOf(ordinary, part), small);
            }
        }
        return typed;
    }

    /**
     * The year's payments as its year retyped some of them ({@code retyped}: by the split as typed, its dividends as
     * retyped): every redemption and typing of the corporation's year applied again in order from the state the year
     * opened with, each affiliated or not immediately after as found then, the retyped ones typed as retyped. A retype
     * only pays capital taxable, so s. 112(3)(a) leaves a redemption's loss larger, and what s. 40(3.6)(b) adds of a
     * denied one goes on the shares left right after it: a later redemption that year takes its part, its own gain or
     * loss, and what it adds, moved with it.
     */
    @Override
    public Resettled resettled(CorporationId corporationId, Map<RedemptionSplit, Dividends> retyped) {
        var earlier = earlierLogs == null ? null : earlierLogs.get(corporationId);
        if (earlier != null && retyped.keySet().stream().anyMatch(earlier.bySplit::containsKey)) {
            return resettledYearBefore(corporationId, earlier, retyped);
        }
        var log = logs.get(corporationId);
        if (log == null) {
            return FreezeRedemptions.super.resettled(corporationId, retyped);
        }
        return replayed(corporationId, log, retyped);
    }

    /**
     * The year before's payments settled again ({@link #replayed}), its retyped ones as retyped, and the state the
     * year now opens with as its start did: the year before ended (endYear, its snapshot recorded again) and this one
     * opened (startYear), its dividends scheduled on no class as they were. This year's own payments are settled again
     * from it by the household's books of this year (resettled with none retyped), whose splits and gains they are.
     */
    private Resettled resettledYearBefore(
            CorporationId corporationId, YearLog earlier, Map<RedemptionSplit, Dividends> retyped) {
        var resettled = replayed(corporationId, earlier, retyped);
        var state = getRequired(states, corporationId);
        LocalDate opening = earlier.year.plusYears(1).atDay(1);
        passDeaths(state, corporationId, opening);
        receive(state, corporation(corporationId), LocalDate.MAX);
        history.computeIfAbsent(corporationId, _ -> new TreeMap<>()).put(earlier.year, state.snapshot());
        closeRedeemed(state, corporationId, opening);
        state.openYear(earlier.year.plusYears(1), market);
        state.pending.clear();
        var log = logs.get(corporationId);
        if (log != null) {
            state.pending.addAll(log.start.pending);
            logs.put(corporationId, log.openedWith(state.copy(true)));
        }
        return resettled;
    }

    /**
     * Every redemption and typing of {@code log}'s year applied again in order from the state it opened with, the
     * retyped ones typed as retyped (resettled).
     */
    private Resettled replayed(CorporationId corporationId, YearLog log, Map<RedemptionSplit, Dividends> retyped) {
        states.put(corporationId, log.start.copy(true));
        var splits = new IdentityHashMap<RedemptionSplit, RedemptionSplit>();
        var gains = new LinkedHashMap<PersonId, Money>();
        log.bySplit.clear();
        for (var step : log.steps) {
            switch (step) {
                case Redeemed r -> {
                    r.split = apply(corporationId, r.recipient, r.cash, r.date, true, r);
                    log.bySplit.put(r.split, r);
                }
                case TypedStep t -> {
                    var was = t.split;
                    var paid = retyped.getOrDefault(was, t.paid);
                    var now = typedOn(
                            corporationId,
                            t.recipient,
                            t.from != null ? t.from.split : t.given,
                            paid,
                            t.onTheFrozenShares);
                    Money moved = now.shareGainOrLoss().minus(was.shareGainOrLoss());
                    if (!moved.isZero()) {
                        gains.merge(t.recipient, moved, Money::plus);
                    }
                    splits.put(was, now);
                    t.split = now;
                    t.paid = paid;
                    log.bySplit.put(now, t);
                }
            }
        }
        return Resettled.builder().splits(splits).gainsMoved(gains).build();
    }

    /** A corporation's year of redemptions and typings, from the state it opened with (resettled). */
    @RequiredArgsConstructor
    private static final class YearLog {
        private final Year year;
        private final CorpState start;
        private final List<Step> steps = new ArrayList<>();
        /** Each step by the split it gave, by identity: two alike are two payments. */
        private final IdentityHashMap<RedemptionSplit, Step> bySplit = new IdentityHashMap<>();

        /** The same year's steps, from another state it opened with (the year before settled again). */
        YearLog openedWith(CorpState start) {
            var log = new YearLog(year, start);
            log.steps.addAll(steps);
            log.bySplit.putAll(bySplit);
            return log;
        }

        YearLog copy() {
            var log = new YearLog(year, start.copy(true));
            var redeemedCopies = new IdentityHashMap<Redeemed, Redeemed>();
            var stepCopies = new IdentityHashMap<Step, Step>();
            for (var step : steps) {
                Step copied;
                if (step instanceof Redeemed r) {
                    var rc = new Redeemed(r.recipient, r.cash, r.date);
                    rc.split = r.split;
                    rc.after = r.after;
                    redeemedCopies.put(r, rc);
                    copied = rc;
                } else {
                    var t = (TypedStep) step;
                    var tc = new TypedStep(
                            t.recipient,
                            t.given,
                            t.from == null ? null : redeemedCopies.get(t.from),
                            t.paid,
                            t.onTheFrozenShares);
                    tc.split = t.split;
                    copied = tc;
                }
                stepCopies.put(step, copied);
                log.steps.add(copied);
            }
            bySplit.forEach((split, step) -> log.bySplit.put(split, stepCopies.getOrDefault(step, step)));
            return log;
        }
    }

    private sealed interface Step permits Redeemed, TypedStep {}

    /** A payment {@link #redeem} applied, the split it gave, and whether its holder was affiliated after, once found. */
    @RequiredArgsConstructor
    private static final class Redeemed implements Step {
        private final PersonId recipient;
        private final Money cash;
        private final LocalDate date;
        private RedemptionSplit split = RedemptionSplit.ZERO;
        private Associations.@Nullable AfterFreezeRedemption after;
    }

    /** A payment {@link #typed}: the split given (from a redemption, {@code from}), its dividends, the split it gave. */
    private static final class TypedStep implements Step {
        private final PersonId recipient;
        private final RedemptionSplit given;
        private final @Nullable Redeemed from;
        private final boolean onTheFrozenShares;
        private Dividends paid;
        private RedemptionSplit split = RedemptionSplit.ZERO;

        private TypedStep(
                PersonId recipient,
                RedemptionSplit given,
                @Nullable Redeemed from,
                Dividends paid,
                boolean onTheFrozenShares) {
            this.recipient = recipient;
            this.given = given;
            this.from = from;
            this.paid = paid;
            this.onTheFrozenShares = onTheFrozenShares;
        }
    }

    /** A redemption's denied loss, to add to the cost of the shares left once the loss is known (typed). */
    @Builder
    private record Denied(Set<PersonId> slotsHeld, Associations.AfterFreezeRedemption after) {

        Denied {
            slotsHeld = slotsHeld.isEmpty() ? emptySet() : unmodifiableSet(new LinkedHashSet<>(slotsHeld));
        }
    }

    /**
     * Received on the recipient's frozen shares left, its capital among those s. 112(3.01) leaves out where (a) held on
     * its day ({@code small}); a retype's capital moved comes off both.
     */
    private static void receive(CorpState state, PersonId recipientId, Dividends on, boolean small) {
        state.received.merge(recipientId, on, Dividends::plus);
        if (small && !on.capital().isZero()) {
            state.smallReceived.merge(recipientId, on.capital(), Money::plus);
        }
    }

    private static Dividends lessCapital(Dividends dividends, Money capital) {
        return dividends.toBuilder().capital(dividends.capital().minus(capital)).build();
    }

    /** The part of what's on the recipient's frozen shares that the shares redeemed take: all, or by their value. */
    private static Dividends partOf(Dividends on, boolean all, Money redeemed, Money held) {
        if (all) {
            return on;
        }
        if (!held.isPositive()) {
            return Dividends.NONE;
        }
        return Dividends.builder()
                .capital(partOf(on.capital(), false, redeemed, held))
                .eligible(partOf(on.eligible(), false, redeemed, held))
                .nonEligible(partOf(on.nonEligible(), false, redeemed, held))
                .build();
    }

    /** Each kind's {@code part}, to the cent. */
    private static Dividends partOf(Dividends dividends, BigDecimal part) {
        return Dividends.builder()
                .capital(partOf(dividends.capital(), part))
                .eligible(partOf(dividends.eligible(), part))
                .nonEligible(partOf(dividends.nonEligible(), part))
                .build();
    }

    private static Money partOf(Money amount, BigDecimal part) {
        return part.compareTo(BigDecimal.ONE) == 0
                ? amount
                : amount.times(part).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    private static Money partOf(Money on, boolean all, Money redeemed, Money held) {
        if (all) {
            return on;
        }
        return held.isPositive()
                ? on.proRata(redeemed, held)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                        .min(on)
                : Money.ZERO;
    }

    /**
     * Each freezor who died before {@code date}: what their frozen shares left cost immediately before the death,
     * recorded; and where the spouse took them at a first death costing them otherwise (Shareholders.inherited, s.
     * 70(5)(b), 70(6)(d)), that cost, the redemptions after the death removing it, as costBaseRemoved then counts.
     */
    private void passDeaths(CorpState state, CorporationId corporationId, LocalDate date) {
        for (var freezor : state.frozen.keySet()) {
            var death = events.findDeath(freezor).filter(d -> d.isBefore(date));
            if (death.isEmpty() || state.atDeath.containsKey(freezor)) {
                continue;
            }
            state.atDeath.put(freezor, state.remainingAcb.getOrDefault(freezor, Money.ZERO));
            shareholders
                    .findInheritedBefore(freezor, date)
                    .flatMap(i -> i.findCost(corporationId, ShareValues.FREEZE))
                    .ifPresent(cost -> {
                        state.remainingAcb.put(freezor, cost);
                        state.initialAcb.put(freezor, cost);
                    });
        }
    }

    /**
     * What a redemption of {@code redeemed} of the frozen shares' {@code value} left takes of their {@code capital}: all
     * of it with every share, else the shares' part, at the cent (s. 89(1) "paid-up capital" (a): a class's paid-up
     * capital its shares' alike; its corporations statute's, the stated capital account by the shares redeemed over
     * the class's issued shares); a redemption pays every frozen share the same value, so the
     * shares' part is the value's.
     */
    private static Money redeemedPart(Money capital, Money redeemed, Money value) {
        if (redeemed.compareTo(value) == 0) {
            return capital;
        }
        return value.isPositive()
                ? capital.proRata(redeemed, value)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                        .min(capital)
                : Money.ZERO;
    }

    /**
     * Each dead freezor whose frozen shares an earlier estate held, redeemed whole by the corporation by {@code date}
     * (Shareholders.redeemed, s. 84(3)): their slot closed at nil, the redemption taking what's left, its paid-up capital
     * the slot's part of what's left by value (the shares' own, which the redemption cancels), so no later payment
     * redeems them again. The redemption is the estate's, outside the household: nothing of it is received here.
     */
    private void closeRedeemed(CorpState state, CorporationId corporationId, LocalDate date) {
        for (var freezor : state.frozen.keySet()) {
            Money left = state.remainingValue.getOrDefault(freezor, Money.ZERO);
            if (shareholders.findRedeemedBy(corporationId, freezor, date).isEmpty() || state.closed.contains(freezor)) {
                continue;
            }
            Money total = state.totalRemainingValue();
            state.remainingPuc = state.remainingPuc.minus(redeemedPart(state.remainingPuc, left, total));
            state.remainingStated = state.remainingStated.minus(redeemedPart(state.remainingStated, left, total));
            // The holders left's classes no longer count the freezor's frozen shares at all (Shareholders.redeemed
            // takes
            // their part of the paid-up capital out of the class): what the freeze gave them is no redemption's to
            // remove, so paidUpCapitalRemoved leaves it out.
            BigDecimal all = state.frozenShares.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            if (all.signum() > 0) {
                BigDecimal theirs = state.frozenShares.getOrDefault(freezor, BigDecimal.ZERO);
                state.closedPuc = state.closedPuc.plus(
                        state.initialPuc.proRata(theirs, all).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                state.closedStated = state.closedStated.plus(
                        state.initialStated.proRata(theirs, all).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            }
            state.remainingValue.put(freezor, Money.ZERO);
            state.remainingAcb.put(freezor, Money.ZERO);
            state.room.put(freezor, Money.ZERO);
            state.received.remove(freezor);
            state.smallReceived.remove(freezor);
            state.carried.remove(freezor);
            state.smallCarried.remove(freezor);
            state.carriedCost.remove(freezor);
            state.closed.add(freezor);
        }
    }

    private boolean canRedeemOthers(CorpState state, PersonId freezor, PersonId recipientId, Year year) {
        if (!events.isAlive(freezor, year)) {
            return true;
        }
        return !state.payouts.mixed()
                && InheritedShares.holderIn(events, freezor, year).equals(recipientId);
    }

    private Money availableRoom(CorpState state, PersonId recipientId, Year year) {
        Money total = state.room.getOrDefault(recipientId, Money.ZERO);
        for (var freezor : state.frozen.keySet()) {
            if (!freezor.equals(recipientId) && canRedeemOthers(state, freezor, recipientId, year)) {
                total = total.plus(state.room.getOrDefault(freezor, Money.ZERO));
            }
        }
        return total;
    }

    private Set<PersonId> heldSlots(CorpState state, PersonId recipientId, Set<PersonId> sliceFreezors, Year year) {
        var held = new LinkedHashSet<>(sliceFreezors);
        for (var freezor : state.frozen.keySet()) {
            if (InheritedShares.holderIn(events, freezor, year).equals(recipientId)) {
                held.add(freezor);
            }
        }
        return held;
    }

    private static void updateHeldAcb(CorpState state, Set<PersonId> slotsHeld, Money acbAfter) {
        if (slotsHeld.size() == 1) {
            PersonId single = slotsHeld.iterator().next();
            state.remainingAcb.put(single, acbAfter);
            return;
        }
        Money valueAfter = Money.ZERO;
        var weights = new LinkedHashMap<PersonId, WorkingMoney>();
        for (var f : slotsHeld) {
            Money v = state.remainingValue.getOrDefault(f, Money.ZERO);
            valueAfter = valueAfter.plus(v);
            weights.put(f, v.toWorking());
        }
        if (!valueAfter.isPositive()) {
            // All shares held by recipient are gone: keep first slot carrying any residual (zero after fullHeld).
            boolean first = true;
            for (var f : slotsHeld) {
                state.remainingAcb.put(f, first ? acbAfter : Money.ZERO);
                first = false;
            }
            return;
        }
        var distributed = acbAfter.sharedAtTheCentByFigures(weights);
        slotsHeld.forEach(f -> state.remainingAcb.put(f, distributed.getOrDefault(f, Money.ZERO)));
    }

    private static void allocateDeniedLossToAcb(
            CorpState state,
            PersonId recipientId,
            Set<PersonId> slotsHeld,
            Associations.AfterFreezeRedemption after,
            Money deniedLoss) {
        Shareholdings shareholdings = after.shareholdings();
        if (shareholdings == null || !after.assets().isPositive() || !deniedLoss.isPositive()) {
            return;
        }
        var byId = shareholdings.getShareClasses().stream()
                .collect(Collectors.toMap(ShareClass::getId, Function.identity()));
        var weights = new LinkedHashMap<ShareClassId, WorkingMoney>();
        Money totalFmv = Money.ZERO;
        for (var holding : shareholdings.getShareholders()) {
            if (!holding.getHolderId().equals(recipientId)
                    || holding.getShares().signum() <= 0) {
                continue;
            }
            var cls = byId.get(holding.getShareClassId());
            if (cls == null) {
                continue;
            }
            Money fmv = cls.getFairMarketValuePerShare()
                    .valueOf(holding.getShares())
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            if (fmv.isPositive()) {
                weights.merge(holding.getShareClassId(), fmv.toWorking(), WorkingMoney::plus);
                totalFmv = totalFmv.plus(fmv);
            }
        }
        if (!totalFmv.isPositive()) {
            return;
        }
        var allocated = deniedLoss.sharedAtTheCentByFigures(weights);
        allocated.forEach((shareClassId, bump) -> {
            if (!bump.isPositive()) {
                return;
            }
            if (Associations.FROZEN.equals(shareClassId)) {
                Money frozenBefore = Money.ZERO;
                for (var f : slotsHeld) {
                    frozenBefore = frozenBefore.plus(state.remainingAcb.getOrDefault(f, Money.ZERO));
                }
                updateHeldAcb(state, slotsHeld, frozenBefore.plus(bump));
            } else {
                state.costBaseAdded
                        .computeIfAbsent(recipientId, _ -> new LinkedHashMap<>())
                        .merge(shareClassId, bump, Money::plus);
            }
        });
    }

    private static final class CorpState {
        private final Year year;
        private final Corporation.FreezePayouts payouts;
        private final Map<PersonId, Money> frozen;
        private final Map<PersonId, BigDecimal> frozenShares;
        private final Money initialPuc;
        /** By freezor, the cost costBaseRemoved counts from: the freeze's, or what a first death's spouse took. */
        private final Map<PersonId, Money> initialAcb;
        /** By dead freezor, their frozen shares' cost left immediately before their death (passDeaths). */
        private final Map<PersonId, Money> atDeath;

        private Money remainingPuc;
        private final Map<PersonId, Money> remainingValue;
        private final Map<PersonId, Money> remainingAcb;
        private final Map<PersonId, Money> room;
        private final Map<PartyId, Map<ShareClassId, Money>> costBaseAdded;
        /** By recipient and day, the s. 84(3) dividends the redemptions deemed received (recorded only when applied). */
        private final Map<PersonId, SortedMap<LocalDate, Money>> deemedDividends;
        /** By freezor and day, their frozen value left after the day's redemptions (recorded only when applied). */
        private final Map<PersonId, SortedMap<LocalDate, Money>> valueLeft;
        /** By freezor, what s. 112(7) carries to their frozen shares left: the exchanged shares' dividends before. */
        private final Map<PersonId, Dividends> carried;
        /** By freezor, the exchanged shares' cost immediately before the exchange, their frozen shares left's part. */
        private final Map<PersonId, Money> carriedCost;
        /** By recipient, the ordinary dividends declared on the frozen shares, those left's part. */
        private final Map<PersonId, Dividends> received;
        /** By recipient, of {@code received}'s capital, that received while s. 112(3.01)(a) held. */
        private final Map<PersonId, Money> smallReceived;
        /** By freezor, of {@code carried}'s capital, that received while s. 112(3.01)(a) held. */
        private final Map<PersonId, Money> smallCarried;
        /** By recipient, a redemption's loss s. 40(3.6) denied, waiting for its dividend's kinds (typed). */
        private final Map<PersonId, Denied> denied;
        /** The year's dividends scheduled on no class not yet received, by day. */
        private final ArrayDeque<DividendReceived> pending = new ArrayDeque<>();
        /** By recipient, the day of the last payment applied, for its typing (typed). */
        private final Map<PersonId, LocalDate> paidOn = new HashMap<>();
        /** The dead freezors whose frozen shares an earlier estate held, redeemed whole (closeRedeemed). */
        private final Set<PersonId> closed = new HashSet<>();
        /** Of initialPuc, the closed freezors' frozen shares' part, by their number (closeRedeemed). */
        private Money closedPuc = Money.ZERO;
        /** The frozen shares' stated capital, as initialPuc, remainingPuc and closedPuc their paid-up capital. */
        private Money initialStated = Money.ZERO;

        private Money remainingStated = Money.ZERO;
        private Money closedStated = Money.ZERO;

        private Money redeemedCashThisYear = Money.ZERO;

        private CorpState(
                Year year,
                Corporation.FreezePayouts payouts,
                Map<PersonId, Money> frozen,
                Map<PersonId, BigDecimal> frozenShares,
                Money initialPuc,
                Map<PersonId, Money> initialAcb,
                Money remainingPuc,
                Map<PersonId, Money> remainingValue,
                Map<PersonId, Money> remainingAcb,
                Map<PersonId, Money> room,
                Map<PartyId, Map<ShareClassId, Money>> costBaseAdded,
                Map<PersonId, SortedMap<LocalDate, Money>> deemedDividends,
                Map<PersonId, SortedMap<LocalDate, Money>> valueLeft,
                Map<PersonId, Dividends> carried,
                Map<PersonId, Money> carriedCost,
                Map<PersonId, Dividends> received,
                Map<PersonId, Money> smallReceived,
                Map<PersonId, Money> smallCarried,
                Map<PersonId, Denied> denied,
                Map<PersonId, Money> atDeath,
                Money redeemedCashThisYear) {
            this.year = year;
            this.payouts = payouts;
            this.frozen = frozen;
            this.frozenShares = frozenShares;
            this.initialPuc = initialPuc;
            this.initialAcb = initialAcb;
            this.remainingPuc = remainingPuc;
            this.remainingValue = remainingValue;
            this.remainingAcb = remainingAcb;
            this.room = room;
            this.costBaseAdded = costBaseAdded;
            this.deemedDividends = deemedDividends;
            this.valueLeft = valueLeft;
            this.carried = carried;
            this.carriedCost = carriedCost;
            this.received = received;
            this.smallReceived = smallReceived;
            this.smallCarried = smallCarried;
            this.denied = denied;
            this.atDeath = atDeath;
            this.redeemedCashThisYear = redeemedCashThisYear;
        }

        /**
         * {@code received}: each freezor's dividends in the plan's years before the freeze carried to the frozen shares;
         * {@code small}: of their capital, that received while s. 112(3.01)(a) held.
         */
        static CorpState of(FrozenShares initial, List<DividendReceived> received, Map<PersonId, Money> small) {
            var before = byPerson(received);
            var remainingValue = new LinkedHashMap<>(initial.parts());
            var remainingAcb = new LinkedHashMap<PersonId, Money>();
            initial.initialCostBases()
                    .forEach((p, acb) -> remainingAcb.put(
                            p,
                            acb.minus(initial.costBaseRemoved().getOrDefault(p, Money.ZERO))
                                    .atLeastZero()));
            Money remainingPuc = initial.initialPaidUpCapital()
                    .minus(initial.paidUpCapitalRemoved())
                    .atLeastZero();
            var addedCopy = new LinkedHashMap<PartyId, Map<ShareClassId, Money>>();
            initial.costBaseAdded().forEach((h, byClass) -> addedCopy.put(h, new LinkedHashMap<>(byClass)));
            var deemedCopy = new LinkedHashMap<PersonId, SortedMap<LocalDate, Money>>();
            initial.deemedDividends().forEach((p, days) -> deemedCopy.put(p, new TreeMap<>(days)));
            var valueLeftCopy = new LinkedHashMap<PersonId, SortedMap<LocalDate, Money>>();
            initial.valueLeft().forEach((p, days) -> valueLeftCopy.put(p, new TreeMap<>(days)));
            // What's left of each freezor's after the redemptions before: by their part left.
            var carried = new LinkedHashMap<PersonId, Dividends>();
            var carriedCost = new LinkedHashMap<PersonId, Money>();
            var smallCarried = new LinkedHashMap<PersonId, Money>();
            initial.frozen().forEach((p, part) -> {
                Money left = remainingValue.getOrDefault(p, Money.ZERO);
                boolean all = left.compareTo(part) == 0;
                var onTheOld = initial.initialDividends()
                        .getOrDefault(p, Dividends.NONE)
                        .plus(before.getOrDefault(p, Dividends.NONE));
                carried.put(p, partOf(onTheOld, all, left, part));
                smallCarried.put(p, partOf(small.getOrDefault(p, Money.ZERO), all, left, part));
                carriedCost.put(p, partOf(initial.initialCostBases().getOrDefault(p, Money.ZERO), all, left, part));
            });
            var state = new CorpState(
                    initial.year(),
                    initial.payouts(),
                    initial.frozen(),
                    initial.frozenShares(),
                    initial.initialPaidUpCapital(),
                    new LinkedHashMap<>(initial.initialCostBases()),
                    remainingPuc,
                    remainingValue,
                    remainingAcb,
                    new LinkedHashMap<>(),
                    addedCopy,
                    deemedCopy,
                    valueLeftCopy,
                    carried,
                    carriedCost,
                    new LinkedHashMap<>(),
                    new LinkedHashMap<>(),
                    smallCarried,
                    new LinkedHashMap<>(),
                    new LinkedHashMap<>(),
                    Money.ZERO);
            state.initialStated = initial.initialStatedCapital();
            state.remainingStated = initial.initialStatedCapital()
                    .minus(initial.statedCapitalRemoved())
                    .atLeastZero();
            return state;
        }

        /** A copy to quote on; {@code deep}, one to apply on too (its records of days its own). */
        CorpState copy(boolean deep) {
            var addedCopy = new LinkedHashMap<PartyId, Map<ShareClassId, Money>>();
            costBaseAdded.forEach((h, byClass) -> addedCopy.put(h, new LinkedHashMap<>(byClass)));
            var copy = new CorpState(
                    year,
                    payouts,
                    frozen,
                    frozenShares,
                    initialPuc,
                    new LinkedHashMap<>(initialAcb),
                    remainingPuc,
                    new LinkedHashMap<>(remainingValue),
                    new LinkedHashMap<>(remainingAcb),
                    new LinkedHashMap<>(room),
                    addedCopy,
                    deep ? deepCopy(deemedDividends) : deemedDividends,
                    deep ? deepCopy(valueLeft) : valueLeft,
                    new LinkedHashMap<>(carried),
                    new LinkedHashMap<>(carriedCost),
                    new LinkedHashMap<>(received),
                    new LinkedHashMap<>(smallReceived),
                    new LinkedHashMap<>(smallCarried),
                    deep ? new LinkedHashMap<>(denied) : new LinkedHashMap<>(),
                    new LinkedHashMap<>(atDeath),
                    redeemedCashThisYear);
            copy.pending.addAll(pending);
            copy.closed.addAll(closed);
            copy.closedPuc = closedPuc;
            copy.initialStated = initialStated;
            copy.remainingStated = remainingStated;
            copy.closedStated = closedStated;
            return copy;
        }

        private static Map<PersonId, SortedMap<LocalDate, Money>> deepCopy(
                Map<PersonId, SortedMap<LocalDate, Money>> days) {
            var copy = new LinkedHashMap<PersonId, SortedMap<LocalDate, Money>>();
            days.forEach((p, byDay) -> copy.put(p, new TreeMap<>(byDay)));
            return copy;
        }

        void openYear(Year y, Market market) {
            redeemedCashThisYear = Money.ZERO;
            room.clear();
            if (y.isBefore(year)) {
                return;
            }
            frozen.forEach((person, part) -> {
                Money rem = remainingValue.getOrDefault(person, Money.ZERO);
                Money redeemedBefore = part.minus(rem).atLeastZero();
                Money r = payouts.mixed()
                        ? payouts.findRoom(part, redeemedBefore, y, market).orElse(rem)
                        : rem;
                room.put(person, r.min(rem).atLeastZero());
            });
        }

        Money totalRemainingValue() {
            return Money.sum(remainingValue.values());
        }

        FrozenShares.Redemptions snapshot() {
            Money pucRemoved = initialPuc.minus(closedPuc).minus(remainingPuc).atLeastZero();
            Money statedRemoved =
                    initialStated.minus(closedStated).minus(remainingStated).atLeastZero();
            var acbRemoved = new LinkedHashMap<PersonId, Money>();
            initialAcb.forEach((person, init) -> {
                Money rem = remainingAcb.getOrDefault(person, Money.ZERO);
                Money diff = init.minus(rem);
                if (!diff.isZero()) {
                    acbRemoved.put(person, diff);
                }
            });
            return FrozenShares.Redemptions.builder()
                    .paidUpCapitalRemoved(pucRemoved)
                    .statedCapitalRemoved(statedRemoved)
                    .costBaseRemoved(acbRemoved)
                    .costBaseAdded(costBaseAdded)
                    .deemedDividends(deemedDividends)
                    .valueLeft(valueLeft)
                    .costBaseLeftAtDeath(atDeath)
                    .build();
        }
    }
}
