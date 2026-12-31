package com.jagsits.financial.planning.investment;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.emptyNavigableMap;
import static java.util.Collections.unmodifiableMap;
import static java.util.Collections.unmodifiableSortedMap;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.capital.CapitalPropertyResponse;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.InvestmentId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.planning.common.RequestCache;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The year's sales and purchases of each property held in an owner's accounts, for the capital property calculator's
 * loss rules (ITA s. 54 "superficial loss", 40(2)(g)(i), 53(1)(f), 40(3.3), (3.4), 251.1): the request it builds of
 * them, and the year's denied, suspended and realized losses read back from its response. The plan's holdings have no
 * units, so a property is counted in dollars: what each trade bought or sold, and each holding's value after each day
 * it traded (the calculator's units and statements). A named security is the same property in every account; a holding
 * that names none is a property of its own account only. Who holds an account and who's affiliated with whom is the
 * owner's to say.
 */
public final class PropertyTrades {

    /** What a switched part's identity adds to the security (or holding) it was switched from. */
    private static final String SWITCHED = " (switched)";

    @Builder(toBuilder = true)
    public record Held(
            AccountId account,
            @Nullable String security,
            @Nullable InvestmentId holding) {

        public Held {
            requireNonNull(account);
        }

        public static Held of(AccountId account, Investment investment) {
            var security = investment.findSecurity().orElse(null);
            return security != null
                    ? Held.builder().account(account).security(security).build()
                    : Held.builder()
                            .account(account)
                            .holding(investment.getId())
                            .build();
        }

        /**
         * The units of {@code investment} a harvest switched into the similar fund: a different property from what it
         * names, identical to nothing else held.
         */
        static Held switchedOf(AccountId account, Investment investment) {
            var security = investment.findSecurity().orElse(null);
            return security != null
                    ? Held.builder()
                            .account(account)
                            .security(security + SWITCHED)
                            .build()
                    : Held.builder()
                            .account(account)
                            .holding(InvestmentId.of(investment.getId().value() + SWITCHED))
                            .build();
        }

        boolean sameProperty(Held other) {
            return security != null ? security.equals(other.security) : equals(other);
        }

        public boolean isSwitched() {
            return (security != null && security.endsWith(SWITCHED))
                    || (holding != null && holding.value().endsWith(SWITCHED));
        }

        public boolean holds(Investment investment) {
            return isSwitched() ? equals(switchedOf(account, investment)) : equals(of(account, investment));
        }
    }

    /** A substituted property and the acquiring owner whose cost base s. 53(1)(f) adjusts. */
    @Builder(toBuilder = true)
    public record HeldByOwner(Held held, PartyId owner) {

        public HeldByOwner {
            requireNonNull(held);
            requireNonNull(owner);
        }
    }

    @Builder(toBuilder = true)
    public record Position(Money value, Money costBase) {

        static final Position NONE =
                Position.builder().value(Money.ZERO).costBase(Money.ZERO).build();

        public Position {
            requireNonNull(value);
            requireNonNull(costBase);
        }

        Position plus(Position other) {
            return Position.builder()
                    .value(value.plus(other.value))
                    .costBase(costBase.plus(other.costBase))
                    .build();
        }
    }

    /** One owner's losses denied or suspended on an account in the year (ITA ss. 54, 40(3.4)). */
    @Builder(toBuilder = true)
    public record AccountOwner(AccountId account, PartyId owner) {

        public AccountOwner {
            requireNonNull(account);
            requireNonNull(owner);
        }
    }

    /**
     * What the year's superficial losses deny: each selling account owner's loss (a person's with what s. 112(3) took
     * off it for the dividends received on the shares), and what goes into the cost base of each property that
     * replaced it (s. 53(1)(f): nothing where a registered plan bought it, so the loss is lost).
     * A corporation's loss is suspended instead (s. 40(3.4)): nothing goes into a cost base, each sale's loss waits
     * in {@code suspended} to be realized later, and its {@code losses} are net of those realized in the year.
     *
     * @param toCostBaseOn what goes into each property's cost base, by the day it does: the 30-day period's end
     * @param byDay the losses by day: each denied on its sale's, a suspended one realized taken off on the day it's
     *              realized (s. 40(3.4)(b)), and what s. 112(3) takes off a share's loss for the dividends received on
     *              it on its sale's, for the CDA immediately before a dividend (s. 83(2)(a))
     * @param lessDividendsReceived what s. 112(3) took off the year's losses for the dividends received on the shares,
     *              in all (in {@code byDay}, and a person's in {@code losses} too)
     * @param lessDividendsReceivedOn the same by the sale's day (a trust's, s. 112(3.2), for its sales' gains)
     * @param lessDividendsReceivedDeemed a trust's on its s. 104(4) day's deemed disposition, by the day, for the day's
     *              gain
     * @param realized the parts of suspended losses realized in the year, each with its sale's day, earlier years'
     *     among them
     */
    @Builder(toBuilder = true)
    public record Denied(
            Map<AccountOwner, Money> losses,
            Map<AccountOwner, Money> bondLosses,
            Map<Held, SortedMap<LocalDate, Money>> toCostBaseOn,
            Map<HeldByOwner, SortedMap<LocalDate, Money>> toCostBaseByOwnerOn,
            List<Suspended> suspended,
            SortedMap<LocalDate, Money> byDay,
            Money lessDividendsReceived,
            SortedMap<LocalDate, Money> lessDividendsReceivedOn,
            SortedMap<LocalDate, Money> lessDividendsReceivedDeemed,
            List<RealizedPart> realized) {

        public static DeniedBuilder builder() {
            return new DeniedBuilder().bondLosses(Map.of()).toCostBaseByOwnerOn(Map.of());
        }

        public static final Denied NONE = Denied.builder()
                .losses(Map.of())
                .bondLosses(Map.of())
                .toCostBaseOn(Map.of())
                .toCostBaseByOwnerOn(Map.of())
                .suspended(List.of())
                .byDay(new TreeMap<>())
                .lessDividendsReceived(Money.ZERO)
                .lessDividendsReceivedOn(new TreeMap<>())
                .lessDividendsReceivedDeemed(new TreeMap<>())
                .realized(List.of())
                .build();

        public Denied {
            losses = unmodifiableMap(new LinkedHashMap<>(losses));
            bondLosses = unmodifiableMap(new LinkedHashMap<>(bondLosses));
            var costs = new LinkedHashMap<Held, SortedMap<LocalDate, Money>>();
            toCostBaseOn.forEach((held, days) -> costs.put(held, unmodifiableSortedMap(new TreeMap<>(days))));
            toCostBaseOn = unmodifiableMap(costs);
            var costsByOwner = new LinkedHashMap<HeldByOwner, SortedMap<LocalDate, Money>>();
            toCostBaseByOwnerOn.forEach(
                    (target, days) -> costsByOwner.put(target, unmodifiableSortedMap(new TreeMap<>(days))));
            toCostBaseByOwnerOn = unmodifiableMap(costsByOwner);
            suspended = List.copyOf(suspended);
            byDay = unmodifiableSortedMap(new TreeMap<>(byDay));
            requireNonNull(lessDividendsReceived);
            lessDividendsReceivedOn = unmodifiableSortedMap(new TreeMap<>(lessDividendsReceivedOn));
            lessDividendsReceivedDeemed = unmodifiableSortedMap(new TreeMap<>(lessDividendsReceivedDeemed));
            realized = List.copyOf(realized);
        }

        Denied minus(Denied other) {
            var lossesMore = new LinkedHashMap<>(losses);
            other.losses.forEach((owner, amount) -> lossesMore.merge(owner, amount.negate(), Money::plus));
            lossesMore.values().removeIf(Money::isZero);
            var bondLossesMore = new LinkedHashMap<>(bondLosses);
            other.bondLosses.forEach((owner, amount) -> bondLossesMore.merge(owner, amount.negate(), Money::plus));
            bondLossesMore.values().removeIf(Money::isZero);
            var costMore = new LinkedHashMap<Held, SortedMap<LocalDate, Money>>();
            toCostBaseOn.forEach((held, days) -> costMore.put(held, new TreeMap<>(days)));
            other.toCostBaseOn.forEach((held, days) -> days.forEach((day, amount) ->
                    costMore.computeIfAbsent(held, _ -> new TreeMap<>()).merge(day, amount.negate(), Money::plus)));
            costMore.values().forEach(days -> days.values().removeIf(Money::isZero));
            costMore.values().removeIf(Map::isEmpty);
            var costByOwnerMore = new LinkedHashMap<HeldByOwner, SortedMap<LocalDate, Money>>();
            toCostBaseByOwnerOn.forEach((target, days) -> costByOwnerMore.put(target, new TreeMap<>(days)));
            other.toCostBaseByOwnerOn.forEach((target, days) -> days.forEach((day, amount) -> costByOwnerMore
                    .computeIfAbsent(target, _ -> new TreeMap<>())
                    .merge(day, amount.negate(), Money::plus)));
            costByOwnerMore.values().forEach(days -> days.values().removeIf(Money::isZero));
            costByOwnerMore.values().removeIf(Map::isEmpty);
            var byDayMore = new TreeMap<>(byDay);
            other.byDay.forEach((day, amount) -> byDayMore.merge(day, amount.negate(), Money::plus));
            byDayMore.values().removeIf(Money::isZero);
            var lessOnMore = new TreeMap<>(lessDividendsReceivedOn);
            other.lessDividendsReceivedOn.forEach((day, amount) -> lessOnMore.merge(day, amount.negate(), Money::plus));
            lessOnMore.values().removeIf(Money::isZero);
            var lessDeemedMore = new TreeMap<>(lessDividendsReceivedDeemed);
            other.lessDividendsReceivedDeemed.forEach(
                    (day, amount) -> lessDeemedMore.merge(day, amount.negate(), Money::plus));
            lessDeemedMore.values().removeIf(Money::isZero);
            var realizedMore = new LinkedHashMap<List<LocalDate>, Money>();
            realized.forEach(r -> realizedMore.merge(List.of(r.sold(), r.day()), r.loss(), Money::plus));
            other.realized.forEach(
                    r -> realizedMore.merge(List.of(r.sold(), r.day()), r.loss().negate(), Money::plus));
            // The suspended losses as they stand now: what's realized of them is in the losses.
            return Denied.builder()
                    .losses(lossesMore)
                    .bondLosses(bondLossesMore)
                    .toCostBaseOn(costMore)
                    .toCostBaseByOwnerOn(costByOwnerMore)
                    .suspended(suspended)
                    .byDay(byDayMore)
                    .lessDividendsReceived(lessDividendsReceived.minus(other.lessDividendsReceived))
                    .lessDividendsReceivedOn(lessOnMore)
                    .lessDividendsReceivedDeemed(lessDeemedMore)
                    .realized(realizedMore.entrySet().stream()
                            .filter(e -> !e.getValue().isZero())
                            .map(e -> RealizedPart.builder()
                                    .sold(e.getKey().getFirst())
                                    .day(e.getKey().getLast())
                                    .loss(e.getValue())
                                    .build())
                            .toList())
                    .build();
        }

        public boolean isEmpty() {
            return losses.isEmpty()
                    && bondLosses.isEmpty()
                    && toCostBaseOn.isEmpty()
                    && toCostBaseByOwnerOn.isEmpty()
                    && byDay.isEmpty()
                    && lessDividendsReceived.isZero();
        }

        /** What goes into each property's cost base, whatever the day. */
        public Map<Held, Money> toCostBase() {
            var total = new LinkedHashMap<Held, Money>();
            toCostBaseOn.forEach((held, days) -> total.put(held, Money.sum(List.copyOf(days.values()))));
            return total;
        }
    }

    private final Map<Held, NavigableMap<LocalDate, Money>> bought = new LinkedHashMap<>();
    private final Map<Held, NavigableMap<LocalDate, Money>> sold = new LinkedHashMap<>();
    private final Map<Held, NavigableMap<LocalDate, Money>> losses = new LinkedHashMap<>();
    /** The adjusted cost base of what each day's sales took (s. 47(1)'s averaged cost, as the holdings keep it). */
    private final Map<Held, NavigableMap<LocalDate, Money>> costSold = new LinkedHashMap<>();
    /** What a return of capital took past each property's cost base, a gain s. 40(3) deems, by day. */
    private final Map<Held, NavigableMap<LocalDate, Money>> deemedGains = new LinkedHashMap<>();

    /** A joint holding's sales of one holder's units alone (their share at their death), by day. */
    private final Map<Held, NavigableMap<LocalDate, Map<PartyId, Money>>> ownersSold = new LinkedHashMap<>();

    /** A joint holding's sales, each holder's own cost base taken off, by day. */
    private final Map<Held, NavigableMap<LocalDate, Map<PartyId, Money>>> ownersCostSold = new LinkedHashMap<>();

    /**
     * The dispositions deemed at an owner's death (s. 70(5)(a)) or on a trust's s. 104(4) day, by day: their proceeds
     * and cost, a disposition of their own beside any sale that day, which s. 54 (c) names.
     */
    private final Map<Held, NavigableMap<LocalDate, Position>> deemedSold = new LinkedHashMap<>();

    /** A joint holding's deemed disposition of one holder's units alone (their share at their death), by day. */
    private final Map<Held, NavigableMap<LocalDate, Map<PartyId, Money>>> ownersDeemedSold = new LinkedHashMap<>();

    /** A joint holding's deemed dispositions, each holder's own cost base, by day. */
    private final Map<Held, NavigableMap<LocalDate, Map<PartyId, Money>>> ownersDeemedCost = new LinkedHashMap<>();

    /**
     * Each holder's units disposed of at their cost (s. 73(1)), so for no gain or loss, by day: their value and cost,
     * a disposition of its own beside any sale that day.
     */
    private final Map<Held, NavigableMap<LocalDate, Map<PartyId, Position>>> atCost = new LinkedHashMap<>();

    private final Map<Held, NavigableMap<LocalDate, Money>> positions = new LinkedHashMap<>();
    /** The taxable dividends each property paid, by the last day of the growth that paid them (s. 112(3)). */
    private final Map<Held, NavigableMap<LocalDate, Money>> dividends = new LinkedHashMap<>();
    /** Of those, the eligible dividends, each type designated apart under s. 104(19). */
    private final Map<Held, NavigableMap<LocalDate, Money>> eligibleDividends = new LinkedHashMap<>();
    /**
     * Of a trust's: the part of each day's taxable dividends it designated under s. 104(19) to a corporation,
     * partnership or trust, which s. 112(3.2)(b) takes off its loss on the shares ({@link #designatedToCorporations}).
     */
    private final Map<Held, NavigableMap<LocalDate, Money>> designatedDividends = new LinkedHashMap<>();
    /** The shares whose owner holds more than 5% of a class of their issuer (s. 112(3.01)(a)). */
    private final Set<Held> moreThanFivePercent = new HashSet<>();
    /** A trust's shares of whose issuer's class exactly 5% is owned: not less than 5% (s. 112(3.2)(a)(ii)(C)(II)). */
    private final Set<Held> exactlyFivePercent = new HashSet<>();
    /** The lots each property opened with, as its investments give them (s. 112(3), (3.01)(b)). */
    private final Map<Held, ReceivedBefore> receivedBefore = new LinkedHashMap<>();
    /** The lots each property opens with as the owner's earlier years left them, in place of those. */
    private final Map<Held, SortedMap<LocalDate, Lot>> carried = new LinkedHashMap<>();
    /**
     * Where no lots are {@link #carried} for a property, the lots the owner's earlier years left it, asked only of one
     * whose dividends a disposition at a loss takes ({@link #dividendsTaken}): finding them replays every earlier
     * year's trades of the property.
     */
    private @Nullable Function<Held, @Nullable SortedMap<LocalDate, Lot>> carriedFrom;
    /** The replays' states by year's end, shared by the requests of one run; none: replayed from the first day. */
    private DividendsReplay.@Nullable Checkpoints dividendsReplayCache;
    /**
     * Each property's value over all of the owner's accounts as it last stood (s. 47(1): its identical properties one
     * pool, averaged before each sale), keyed by the property ({@link #propertyOf}): taken before a sale, then moved by
     * the trades booked until the next is taken. Kept only by an owner that takes it (a corporation's runs).
     */
    private final Map<Held, Money> pool = new LinkedHashMap<>();

    /** Each sale of a property in the order booked, with the pool's value just before it, keyed by the property. */
    private final Map<Held, List<PoolSale>> poolSales = new LinkedHashMap<>();

    /** A sale of {@code sold} out of a pool worth {@code pool} just before it. */
    @Builder(toBuilder = true)
    private record PoolSale(Held held, LocalDate date, Money pool, Money sold) {
        PoolSale {
            requireNonNull(held);
            requireNonNull(date);
            requireNonNull(pool);
            requireNonNull(sold);
        }
    }

    private final Map<AccountId, Set<PartyId>> holders = new LinkedHashMap<>();
    /** Registered plans' accounts: their trusts' property, its gains no one's. */
    private final Set<AccountId> untaxed = new HashSet<>();
    /** A joint account's holders' shares: each holds that share of its property. */
    private final Map<AccountId, Map<PartyId, Rate>> shares = new HashMap<>();
    /** What kind of property each is, where the plan says (T1 Schedule 3's section, T2 Schedule 6's part). */
    private final Map<Held, CapitalPropertyRequest.Property.Type> types = new HashMap<>();
    /**
     * Each account passing at a holder's death: whoever takes that holder's part (s. 70(5)(b), 70(6)(d)), by holder.
     */
    private final Map<AccountId, Map<PartyId, PartyId>> takers = new HashMap<>();

    private int trades;
    private final Map<Held, Integer> propertyTrades = new HashMap<>();
    private int metadataVersion;
    private boolean shared;
    private @Nullable Set<Object> ownedDays;

    private <V> NavigableMap<LocalDate, V> mutableDays(Map<Held, NavigableMap<LocalDate, V>> map, Held held) {
        var existing = map.get(held);
        if (existing == null) {
            var created = new TreeMap<LocalDate, V>();
            map.put(held, created);
            if (shared) {
                owned().add(created);
            }
            return created;
        }
        if (shared && (ownedDays == null || !ownedDays.contains(existing))) {
            var copy = new TreeMap<>(existing);
            map.put(held, copy);
            owned().add(copy);
            return copy;
        }
        return existing;
    }

    private Set<Object> owned() {
        var set = ownedDays;
        if (set == null) {
            set = Collections.newSetFromMap(new IdentityHashMap<>());
            ownedDays = set;
        }
        return set;
    }

    boolean hasOwnersSold() {
        return !ownersSold.isEmpty();
    }

    boolean hasOwnersCostSold() {
        return !ownersCostSold.isEmpty();
    }

    boolean hasOwnersDeemedSold() {
        return !ownersDeemedSold.isEmpty();
    }

    boolean hasOwnersDeemedCost() {
        return !ownersDeemedCost.isEmpty();
    }

    public PropertyTrades(Map<AccountId, Set<PartyId>> holders, Set<AccountId> untaxed) {
        this(holders, untaxed, Map.of());
    }

    public PropertyTrades(
            Map<AccountId, Set<PartyId>> holders, Set<AccountId> untaxed, Map<AccountId, Map<PartyId, Rate>> shares) {
        this.holders.putAll(holders);
        this.untaxed.addAll(untaxed);
        this.shares.putAll(shares);
    }

    int trades() {
        return trades;
    }

    int tradesOf(Held held) {
        return propertyTrades.getOrDefault(propertyOf(held), 0);
    }

    int metadataVersion() {
        return metadataVersion;
    }

    Map<AccountId, Set<PartyId>> holders() {
        return unmodifiableMap(holders);
    }

    /** Whether no sale from {@code first} to {@code last}, a year's days, was at a loss. */
    public boolean noLossesIn(LocalDate first, LocalDate last) {
        return noneIn(losses, first, last);
    }

    /**
     * Whether nothing was disposed of from {@code first} to {@code last}, a year's days (sold, deemed sold, given at
     * cost), and no gain deemed: the year's capital property schedules then have nothing of its own to report.
     */
    boolean noDispositionsIn(LocalDate first, LocalDate last) {
        return noneIn(sold, first, last)
                && noneIn(deemedSold, first, last)
                && noneIn(atCost, first, last)
                && noneIn(deemedGains, first, last);
    }

    private static boolean noneIn(
            Map<Held, ? extends NavigableMap<LocalDate, ?>> byDay, LocalDate first, LocalDate last) {
        for (var days : byDay.values()) {
            if (!days.subMap(first, true, last, true).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    Set<AccountId> accounts() {
        return holders.keySet();
    }

    /**
     * Marks this instance as shared so concurrent {@link #copy()}, {@link #merge(PropertyTrades)}, and
     * {@link #inProperty(Held, PropertyTrades, PropertyTrades)} calls perform no writes on it. Any later mutation of a
     * published instance (e.g., {@code TradeRecord.forOthers}) must copy first.
     */
    void freezeForSharing() {
        if (!shared || ownedDays != null) {
            shared = true;
            ownedDays = null;
        }
    }

    boolean isShared() {
        return shared;
    }

    /**
     * Whether all non-sale trades and ownership metadata match {@code other}. Callers must guarantee that both
     * instances share identical trades strictly before the quoted day (e.g., copied from the same {@code dayRun}).
     */
    public boolean sameNonSaleTradesForQuote(PropertyTrades other) {
        return this == other || (sameMetadataForQuote(other) && bought.equals(other.bought));
    }

    /**
     * Whether ownership metadata, deemed sales, and rollover entries match {@code other} (both buys and sales on the
     * quoted day may differ). Callers must guarantee identical trades strictly before the quoted day.
     */
    public boolean sameMetadataForQuote(PropertyTrades other) {
        return this == other
                || (metadataVersion == other.metadataVersion
                        && deemedSold.equals(other.deemedSold)
                        && atCost.equals(other.atCost)
                        && holders.equals(other.holders)
                        && untaxed.equals(other.untaxed)
                        && shares.equals(other.shares)
                        && takers.equals(other.takers)
                        && types.equals(other.types));
    }

    /** Total proceeds sold of {@code held} on {@code date}, or zero. */
    Money soldOn(Held held, LocalDate date) {
        var days = sold.get(held);
        return days == null ? Money.ZERO : days.getOrDefault(date, Money.ZERO);
    }

    private Money boughtOn(Held held, LocalDate date) {
        var days = bought.get(held);
        return days == null ? Money.ZERO : days.getOrDefault(date, Money.ZERO);
    }

    private Money atCostOn(Held held, LocalDate date) {
        var days = atCost.get(held);
        if (days == null) {
            return Money.ZERO;
        }
        var byOwner = days.get(date);
        if (byOwner == null || byOwner.isEmpty()) {
            return Money.ZERO;
        }
        Money sum = Money.ZERO;
        for (var pos : byOwner.values()) {
            sum = sum.plus(pos.value());
        }
        return sum;
    }

    /**
     * Whether every holding in {@code floors} has a position on or before {@code day} (including any intraday
     * post-disposition dip on {@code day}) of at least its floor.
     */
    public boolean holdsAtLeast(Map<Held, Money> floors, LocalDate day) {
        for (var entry : floors.entrySet()) {
            var held = entry.getKey();
            var days = positions.get(held);
            if (days == null) {
                return false;
            }
            var floor = days.floorEntry(day);
            if (floor == null || floor.getValue().isLessThan(entry.getValue())) {
                return false;
            }
            Money disposed = soldOn(held, day).plus(atCostOn(held, day));
            if (disposed.isPositive()) {
                var prior = days.lowerEntry(day);
                Money preDay =
                        prior != null ? prior.getValue() : floor.getValue().minus(boughtOn(held, day));
                if (preDay.minus(disposed).isLessThan(entry.getValue())) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Whether every holding in {@code floors} stayed at or above its floor from {@code from} through {@code to}. */
    public boolean holdsAtLeastBetween(Map<Held, Money> floors, LocalDate from, LocalDate to) {
        for (var entry : floors.entrySet()) {
            if (minPositionBetween(entry.getKey(), from, to).isLessThan(entry.getValue())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether {@code this}'s recorded losses strictly before {@code day} match {@code other}'s recorded losses
     * strictly before {@code otherDay}.
     */
    public boolean sameLossesBefore(LocalDate day, PropertyTrades other, LocalDate otherDay) {
        if (losses.isEmpty() && other.losses.isEmpty()) {
            return true;
        }
        for (var entry : losses.entrySet()) {
            var mine = entry.getValue().headMap(day, false);
            var theirsDays = other.losses.get(entry.getKey());
            var theirs = theirsDays == null ? null : theirsDays.headMap(otherDay, false);
            if (mine.isEmpty()) {
                if (theirs != null && !theirs.isEmpty()) {
                    return false;
                }
            } else if (theirs == null || !mine.equals(theirs)) {
                return false;
            }
        }
        for (var entry : other.losses.entrySet()) {
            if (!losses.containsKey(entry.getKey())
                    && !entry.getValue().headMap(otherDay, false).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** Whether {@code account} is taxed and held solely by {@code corporation}. */
    boolean isSoleCorporateOwner(AccountId account, CorporationId corporation) {
        if (untaxed.contains(account)) {
            return false;
        }
        var owners = holders.get(account);
        return owners != null && owners.size() == 1 && owners.contains(corporation);
    }

    /**
     * Minimum position of {@code held} from {@code from} through {@code to} (inclusive), folding in intraday
     * post-disposition lower bounds ({@code prevPos - sold(d) - atCost(d)}) because {@link CapitalPropertyRequests}
     * orders dispositions before acquisitions on the same day.
     */
    Money minPositionBetween(Held held, LocalDate from, LocalDate to) {
        var days = positions.get(held);
        if (days == null || days.isEmpty()) {
            return Money.ZERO;
        }
        var start = days.floorEntry(from);
        Money prevPos = start == null ? Money.ZERO : start.getValue();
        Money min = prevPos;
        Money disposedOnFrom = soldOn(held, from).plus(atCostOn(held, from));
        if (disposedOnFrom.isPositive()) {
            var beforeFrom = days.lowerEntry(from);
            Money preFrom = beforeFrom != null ? beforeFrom.getValue() : prevPos.minus(boughtOn(held, from));
            Money intraday = preFrom.minus(disposedOnFrom);
            if (intraday.isLessThan(min)) {
                min = intraday;
            }
        }
        for (var entry : days.subMap(from, false, to, true).entrySet()) {
            LocalDate d = entry.getKey();
            Money pos = entry.getValue();
            Money disposed = soldOn(held, d).plus(atCostOn(held, d));
            if (disposed.isPositive()) {
                Money intraday = prevPos.minus(disposed);
                if (intraday.isLessThan(min)) {
                    min = intraday;
                }
            }
            if (pos.isLessThan(min)) {
                min = pos;
            }
            prevPos = pos;
        }
        return min;
    }

    /** Sum of all acquisitions of {@code held} in {@code [from, to]}. */
    Money totalBoughtBetween(Held held, LocalDate from, LocalDate to) {
        var days = bought.get(held);
        if (days == null) {
            return Money.ZERO;
        }
        Money sum = Money.ZERO;
        for (var amount : days.subMap(from, true, to, true).values()) {
            sum = sum.plus(amount);
        }
        return sum;
    }

    /** As it stands, to trade on apart from it. */
    public PropertyTrades copy() {
        return new PropertyTrades(this);
    }

    private PropertyTrades(PropertyTrades other) {
        other.freezeForSharing();
        this.shared = true;
        copyByDay(other.bought, bought);
        copyByDay(other.sold, sold);
        copyByDay(other.losses, losses);
        copyByDay(other.costSold, costSold);
        copyByDay(other.deemedGains, deemedGains);
        copyByDay(other.positions, positions);
        copyByDay(other.dividends, dividends);
        copyByDay(other.eligibleDividends, eligibleDividends);
        copyByDay(other.designatedDividends, designatedDividends);
        copyByDay(other.deemedSold, deemedSold);
        copyByOwnerDay(other.ownersSold, ownersSold);
        copyByOwnerDay(other.ownersCostSold, ownersCostSold);
        copyByOwnerDay(other.ownersDeemedSold, ownersDeemedSold);
        copyByOwnerDay(other.ownersDeemedCost, ownersDeemedCost);
        copyByOwnerDay(other.atCost, atCost);
        moreThanFivePercent.addAll(other.moreThanFivePercent);
        exactlyFivePercent.addAll(other.exactlyFivePercent);
        receivedBefore.putAll(other.receivedBefore);
        carried.putAll(other.carried);
        pool.putAll(other.pool);
        other.poolSales.forEach((property, sales) -> poolSales.put(property, new ArrayList<>(sales)));
        holders.putAll(other.holders);
        untaxed.addAll(other.untaxed);
        shares.putAll(other.shares);
        types.putAll(other.types);
        other.takers.forEach((account, byDeceased) -> takers.put(account, new HashMap<>(byDeceased)));
        trades = other.trades;
        propertyTrades.putAll(other.propertyTrades);
        metadataVersion = other.metadataVersion;
    }

    private static <V> void copyByDay(
            Map<Held, NavigableMap<LocalDate, V>> from, Map<Held, NavigableMap<LocalDate, V>> into) {
        if (!from.isEmpty()) {
            into.putAll(from);
        }
    }

    private static <V> void copyByOwnerDay(
            Map<Held, NavigableMap<LocalDate, Map<PartyId, V>>> from,
            Map<Held, NavigableMap<LocalDate, Map<PartyId, V>>> into) {
        if (from.isEmpty()) {
            return;
        }
        from.forEach((held, days) -> {
            var copiedDays = new TreeMap<LocalDate, Map<PartyId, V>>();
            days.forEach((day, byOwner) -> copiedDays.put(day, new HashMap<>(byOwner)));
            into.put(held, copiedDays);
        });
    }

    void merge(PropertyTrades other) {
        other.freezeForSharing();
        this.shared = true;
        mergeMoneyByDay(bought, other.bought);
        mergeMoneyByDay(sold, other.sold);
        mergeMoneyByDay(losses, other.losses);
        mergeMoneyByDay(costSold, other.costSold);
        if (!other.deemedSold.isEmpty()) {
            other.deemedSold.forEach(
                    (held, days) -> days.forEach((day, position) -> deemedSoldOf(held, day, position)));
        }
        if (!other.ownersDeemedSold.isEmpty()) {
            other.ownersDeemedSold.forEach((held, days) -> days.forEach((day, byOwner) ->
                    byOwner.forEach((owner, amount) -> byOwner(ownersDeemedSold, held, day, owner, amount))));
        }
        if (!other.ownersDeemedCost.isEmpty()) {
            other.ownersDeemedCost.forEach((held, days) -> days.forEach((day, byOwner) ->
                    byOwner.forEach((owner, amount) -> byOwner(ownersDeemedCost, held, day, owner, amount))));
        }
        if (!other.atCost.isEmpty()) {
            other.atCost.forEach((held, days) -> days.forEach(
                    (day, byOwner) -> byOwner.forEach((owner, position) -> atCostOf(held, day, owner, position))));
        }
        mergeMoneyByDay(deemedGains, other.deemedGains);
        if (!other.ownersSold.isEmpty()) {
            other.ownersSold.forEach((held, days) ->
                    days.forEach((day, byOwner) -> byOwner.forEach((owner, amount) -> ownersSold
                            .computeIfAbsent(held, _ -> new TreeMap<>())
                            .computeIfAbsent(day, _ -> new HashMap<>())
                            .merge(owner, amount, Money::plus))));
        }
        if (!other.ownersCostSold.isEmpty()) {
            other.ownersCostSold.forEach((held, days) ->
                    days.forEach((day, byOwner) -> byOwner.forEach((owner, cost) -> ownersCostSold
                            .computeIfAbsent(held, _ -> new TreeMap<>())
                            .computeIfAbsent(day, _ -> new HashMap<>())
                            .merge(owner, cost, Money::plus))));
        }
        if (!other.positions.isEmpty()) {
            for (var entry : other.positions.entrySet()) {
                var held = entry.getKey();
                var days = entry.getValue();
                if (!positions.containsKey(held)) {
                    positions.put(held, days);
                } else {
                    mutableDays(positions, held).putAll(days);
                }
            }
        }
        mergeMoneyByDay(dividends, other.dividends);
        mergeMoneyByDay(eligibleDividends, other.eligibleDividends);
        mergeMoneyByDay(designatedDividends, other.designatedDividends);
        if (!other.moreThanFivePercent.isEmpty()) {
            moreThanFivePercent.addAll(other.moreThanFivePercent);
        }
        if (!other.exactlyFivePercent.isEmpty()) {
            exactlyFivePercent.addAll(other.exactlyFivePercent);
        }
        if (!other.receivedBefore.isEmpty()) {
            other.receivedBefore.forEach(
                    (held, before) -> receivedBefore.merge(held, before, PropertyTrades::earlierOpened));
        }
        if (!other.carried.isEmpty()) {
            other.carried.forEach(carried::putIfAbsent);
        }
        if (!other.pool.isEmpty()) {
            pool.putAll(other.pool);
        }
        if (!other.poolSales.isEmpty()) {
            other.poolSales.forEach((property, sales) ->
                    poolSales.computeIfAbsent(property, _ -> new ArrayList<>()).addAll(sales));
        }
        holdersOf(other, this);
        if (!other.untaxed.isEmpty()) {
            untaxed.addAll(other.untaxed);
        }
        if (!other.types.isEmpty()) {
            other.types.forEach(types::putIfAbsent);
        }
    }

    private void mergeMoneyByDay(
            Map<Held, NavigableMap<LocalDate, Money>> target, Map<Held, NavigableMap<LocalDate, Money>> source) {
        if (source.isEmpty()) {
            return;
        }
        for (var entry : source.entrySet()) {
            var held = entry.getKey();
            var days = entry.getValue();
            int size = days.size();
            if (size == 0) {
                continue;
            }
            if (!target.containsKey(held)) {
                target.put(held, days);
            } else {
                var existing = mutableDays(target, held);
                if (existing.isEmpty()
                        || existing.lastKey().isBefore(days.firstKey())
                        || days.lastKey().isBefore(existing.firstKey())) {
                    existing.putAll(days);
                } else {
                    for (var dayEntry : days.entrySet()) {
                        existing.merge(dayEntry.getKey(), dayEntry.getValue(), Money::plus);
                    }
                }
            }
            trades += size;
            propertyTrades.merge(propertyOf(held), size, Integer::sum);
        }
    }

    /**
     * The holders of each account: the first source's, but one that passes at a death in any source is held as it was
     * before the first of its deaths (the holders of the source where its first deceased holds it), each death's taker
     * named, so a request that spans the deaths has each one's trades theirs: the deceased's before, each taker's
     * after.
     */
    private static void holdersOf(PropertyTrades source, PropertyTrades into) {
        source.holders.forEach((account, holders) -> {
            var takers = source.takers.get(account);
            if (takers != null) {
                var merged = into.takers.computeIfAbsent(account, _ -> new HashMap<>());
                takers.forEach(merged::putIfAbsent);
            }
            var held = into.holders.get(account);
            var all = into.takers.get(account);
            boolean earlier = held != null
                    && all != null
                    && firstDeceased(all).filter(holders::contains).isPresent()
                    && firstDeceased(all).filter(held::contains).isEmpty();
            if (held == null || earlier) {
                into.holders.put(account, holders);
                var shares = source.shares.get(account);
                if (shares == null) {
                    into.shares.remove(account);
                } else {
                    into.shares.put(account, shares);
                }
            } else if (all == null && source.shares.containsKey(account)) {
                into.shares.putIfAbsent(account, source.shares.get(account));
            }
        });
    }

    /** The first to die of an account's deceased holders: one who took it at no other's death. */
    private static Optional<PartyId> firstDeceased(Map<PartyId, PartyId> takers) {
        var taken = new HashSet<>(takers.values());
        return takers.keySet().stream()
                .filter(deceased -> !taken.contains(deceased))
                .min(comparing(Object::toString));
    }

    /**
     * The trades in {@code sources} of the property {@code held} holds, with every source's holders, merged in order as
     * {@link #merge} would (a holder's own sales and those at cost among them, so a joint holder's and a transfer at
     * cost read as they do in the year's request): all that {@link #realizations} reads, without copying every other
     * property's trades.
     */
    static PropertyTrades inProperty(Held held, Collection<PropertyTrades> sources) {
        var merged = new PropertyTrades(Map.of(), Set.of());
        for (var source : sources) {
            merged.mergePropertyFrom(held, source);
        }
        return merged;
    }

    /**
     * Whether this record has no loss dispositions (sales or deemed dispositions) for {@code held} strictly after
     * {@code cut} (conservatively false when joint-owner per-holder overrides are present).
     */
    boolean noLossesAfter(Held held, LocalDate cut) {
        if (!ownersSold.isEmpty()
                || !ownersCostSold.isEmpty()
                || !ownersDeemedSold.isEmpty()
                || !ownersDeemedCost.isEmpty()) {
            return false;
        }
        var found = new boolean[1];
        forSameProperty(held, losses, (_, days) -> {
            if (!days.tailMap(cut, false).isEmpty()) {
                found[0] = true;
            }
        });
        if (found[0]) {
            return false;
        }
        forSameProperty(held, deemedSold, (_, days) -> {
            for (var pos : days.tailMap(cut, false).values()) {
                if (pos.value().isLessThan(pos.costBase())) {
                    found[0] = true;
                    break;
                }
            }
        });
        return !found[0];
    }

    /**
     * Slice of {@link #inProperty(Held, PropertyTrades, PropertyTrades)} containing only entries strictly after
     * {@code cut} (plus {@code floorEntry(cut)} for {@code positions}), carrying the dividend lots at {@code cut} via
     * {@code carriedAtCut} so s. 112(3) dividend history replays only from {@code cut} even when losses occur after
     * {@code cut}.
     */
    static PropertyTrades inPropertyFrom(
            Held held,
            PropertyTrades live,
            PropertyTrades published,
            LocalDate cut,
            Function<Held, @Nullable SortedMap<LocalDate, Lot>> carriedAtCut) {
        var merged = new PropertyTrades(Map.of(), Set.of());
        forSameProperty(held, published.positions, (property, days) -> {
            var tail = days.tailMap(cut, false);
            var floor = days.floorEntry(cut);
            if (floor != null || !tail.isEmpty()) {
                var target = new TreeMap<LocalDate, Money>();
                if (floor != null) {
                    target.put(floor.getKey(), floor.getValue());
                }
                target.putAll(tail);
                merged.positions.put(property, target);
            }
        });
        // Precondition: live's trades fall strictly after cut (opensOn > cp.through() > cut).
        forSameProperty(held, live.positions, (property, days) -> {
            if (!days.isEmpty()) {
                var target = merged.positions.computeIfAbsent(property, _ -> new TreeMap<>());
                days.forEach(target::putIfAbsent);
            }
        });
        mergePropertyAfter(held, published.bought, live.bought, merged.bought, cut);
        mergePropertyAfter(held, published.sold, live.sold, merged.sold, cut);
        mergePropertyAfter(held, published.losses, live.losses, merged.losses, cut);
        mergePropertyAfter(held, published.costSold, live.costSold, merged.costSold, cut);
        mergePropertyAfter(held, published.dividends, live.dividends, merged.dividends, cut);
        mergePropertyAfter(
                held, published.designatedDividends, live.designatedDividends, merged.designatedDividends, cut);
        copySameProperty(held, live.moreThanFivePercent, merged.moreThanFivePercent);
        copySameProperty(held, published.moreThanFivePercent, merged.moreThanFivePercent);
        copySameProperty(held, live.exactlyFivePercent, merged.exactlyFivePercent);
        copySameProperty(held, published.exactlyFivePercent, merged.exactlyFivePercent);
        // Preserve pre-plan receivedBefore only for holdings first opened strictly after cut (holdings opened on or
        // before cut are already carried in via carriedAtCut).
        forSameProperty(held, live.receivedBefore, (property, before) -> {
            if (before.opened().isAfter(cut)) {
                merged.receivedBefore.merge(property, before, PropertyTrades::earlierOpened);
            }
        });
        forSameProperty(held, published.receivedBefore, (property, before) -> {
            if (before.opened().isAfter(cut)) {
                merged.receivedBefore.merge(property, before, PropertyTrades::earlierOpened);
            }
        });
        forSameProperty(
                held,
                live.atCost,
                (property, days) -> days.tailMap(cut, false)
                        .forEach((day, byOwner) ->
                                byOwner.forEach((owner, position) -> merged.atCostOf(property, day, owner, position))));
        forSameProperty(
                held,
                published.atCost,
                (property, days) -> days.tailMap(cut, false)
                        .forEach((day, byOwner) ->
                                byOwner.forEach((owner, position) -> merged.atCostOf(property, day, owner, position))));
        mergeOwnersAfter(held, published.ownersSold, merged.ownersSold, cut);
        mergeOwnersAfter(held, live.ownersSold, merged.ownersSold, cut);
        mergeOwnersAfter(held, published.ownersCostSold, merged.ownersCostSold, cut);
        mergeOwnersAfter(held, live.ownersCostSold, merged.ownersCostSold, cut);
        forSameProperty(
                held,
                live.deemedSold,
                (property, days) -> days.tailMap(cut, false)
                        .forEach((day, position) -> merged.deemedSoldOf(property, day, position)));
        forSameProperty(
                held,
                published.deemedSold,
                (property, days) -> days.tailMap(cut, false)
                        .forEach((day, position) -> merged.deemedSoldOf(property, day, position)));
        mergeOwnersAfter(held, published.ownersDeemedSold, merged.ownersDeemedSold, cut);
        mergeOwnersAfter(held, live.ownersDeemedSold, merged.ownersDeemedSold, cut);
        mergeOwnersAfter(held, published.ownersDeemedCost, merged.ownersDeemedCost, cut);
        mergeOwnersAfter(held, live.ownersDeemedCost, merged.ownersDeemedCost, cut);
        holdersOf(live, merged);
        holdersOf(published, merged);
        merged.untaxed.addAll(live.untaxed);
        merged.untaxed.addAll(published.untaxed);
        forSameProperty(held, live.types, merged.types::putIfAbsent);
        forSameProperty(held, published.types, merged.types::putIfAbsent);
        merged.carriedFrom(carriedAtCut);
        return merged;
    }

    boolean hasDeemedSoldOn(Held held, LocalDate day) {
        var key = propertyOf(held);
        for (var entry : deemedSold.entrySet()) {
            if (propertyOf(entry.getKey()).equals(key) && entry.getValue().containsKey(day)) {
                return true;
            }
        }
        return false;
    }

    private static void mergeOwnersAfter(
            Held held,
            Map<Held, NavigableMap<LocalDate, Map<PartyId, Money>>> source,
            Map<Held, NavigableMap<LocalDate, Map<PartyId, Money>>> into,
            LocalDate cut) {
        forSameProperty(held, source, (property, days) -> {
            var tail = days.tailMap(cut, false);
            if (!tail.isEmpty()) {
                var target = into.computeIfAbsent(property, _ -> new TreeMap<>());
                tail.forEach((day, byOwner) -> {
                    var targetOwners = target.computeIfAbsent(day, _ -> new HashMap<>());
                    byOwner.forEach((owner, amount) -> targetOwners.merge(owner, amount, Money::plus));
                });
            }
        });
    }

    private static void mergePropertyAfter(
            Held held,
            Map<Held, NavigableMap<LocalDate, Money>> publishedMap,
            Map<Held, NavigableMap<LocalDate, Money>> liveMap,
            Map<Held, NavigableMap<LocalDate, Money>> into,
            LocalDate cut) {
        forSameProperty(held, publishedMap, (property, days) -> {
            var tail = days.tailMap(cut, false);
            if (!tail.isEmpty()) {
                into.put(property, new TreeMap<>(tail));
            }
        });
        forSameProperty(held, liveMap, (property, days) -> {
            if (!days.isEmpty()) {
                var target = into.computeIfAbsent(property, _ -> new TreeMap<>());
                days.forEach((day, amount) -> target.merge(day, amount, Money::plus));
            }
        });
    }

    /**
     * Same as {@link #inProperty(Held, Collection)} for {@code live} followed by the already-merged {@code published}:
     * seeds each per-day map from {@code published} in linear time ({@code new TreeMap<>(SortedMap)}) and merges only
     * {@code live}'s year, keeping {@code live} first for {@code holdersOf}, {@code carried}, and {@code types}.
     */
    static PropertyTrades inProperty(Held held, PropertyTrades live, PropertyTrades published) {
        var merged = new PropertyTrades(Map.of(), Set.of());
        // Share published's and live's per-day TreeMaps lazily (copied on write): only maps touched by both are copied.
        published.freezeForSharing();
        live.freezeForSharing();
        merged.shared = true;
        forSameProperty(held, published.positions, merged.positions::put);
        forSameProperty(held, live.positions, (property, days) -> {
            if (!merged.positions.containsKey(property)) {
                merged.positions.put(property, days);
            } else if (!days.isEmpty()) {
                var target = merged.mutableDays(merged.positions, property);
                days.forEach(target::putIfAbsent);
            }
        });
        merged.shareAndMergeProperty(held, published.bought, live.bought, merged.bought);
        merged.shareAndMergeProperty(held, published.sold, live.sold, merged.sold);
        merged.shareAndMergeProperty(held, published.losses, live.losses, merged.losses);
        merged.shareAndMergeProperty(held, published.costSold, live.costSold, merged.costSold);
        merged.shareAndMergeProperty(held, published.dividends, live.dividends, merged.dividends);
        merged.shareAndMergeProperty(
                held, published.designatedDividends, live.designatedDividends, merged.designatedDividends);
        copySameProperty(held, live.moreThanFivePercent, merged.moreThanFivePercent);
        copySameProperty(held, published.moreThanFivePercent, merged.moreThanFivePercent);
        copySameProperty(held, live.exactlyFivePercent, merged.exactlyFivePercent);
        copySameProperty(held, published.exactlyFivePercent, merged.exactlyFivePercent);
        forSameProperty(
                held,
                live.receivedBefore,
                (property, before) -> merged.receivedBefore.merge(property, before, PropertyTrades::earlierOpened));
        forSameProperty(
                held,
                published.receivedBefore,
                (property, before) -> merged.receivedBefore.merge(property, before, PropertyTrades::earlierOpened));
        forSameProperty(held, live.carried, merged.carried::putIfAbsent);
        forSameProperty(held, published.carried, merged.carried::putIfAbsent);
        forSameProperty(
                held,
                live.atCost,
                (property, days) -> days.forEach((day, byOwner) ->
                        byOwner.forEach((owner, position) -> merged.atCostOf(property, day, owner, position))));
        forSameProperty(
                held,
                published.atCost,
                (property, days) -> days.forEach((day, byOwner) ->
                        byOwner.forEach((owner, position) -> merged.atCostOf(property, day, owner, position))));
        mergeOwners(held, published.ownersSold, merged.ownersSold);
        mergeOwners(held, live.ownersSold, merged.ownersSold);
        mergeOwners(held, published.ownersCostSold, merged.ownersCostSold);
        mergeOwners(held, live.ownersCostSold, merged.ownersCostSold);
        forSameProperty(
                held,
                live.deemedSold,
                (property, days) -> days.forEach((day, position) -> merged.deemedSoldOf(property, day, position)));
        forSameProperty(
                held,
                published.deemedSold,
                (property, days) -> days.forEach((day, position) -> merged.deemedSoldOf(property, day, position)));
        mergeOwners(held, published.ownersDeemedSold, merged.ownersDeemedSold);
        mergeOwners(held, live.ownersDeemedSold, merged.ownersDeemedSold);
        mergeOwners(held, published.ownersDeemedCost, merged.ownersDeemedCost);
        mergeOwners(held, live.ownersDeemedCost, merged.ownersDeemedCost);
        holdersOf(live, merged);
        holdersOf(published, merged);
        merged.untaxed.addAll(live.untaxed);
        merged.untaxed.addAll(published.untaxed);
        forSameProperty(held, live.types, merged.types::putIfAbsent);
        forSameProperty(held, published.types, merged.types::putIfAbsent);
        return merged;
    }

    void mergePropertyFrom(Held held, PropertyTrades source) {
        forSameProperty(held, source.positions, (property, days) -> {
            if (!days.isEmpty()) {
                mutableDays(positions, property).putAll(days);
            }
        });
        mergePropertyInto(held, source.bought, bought);
        mergePropertyInto(held, source.sold, sold);
        mergePropertyInto(held, source.losses, losses);
        mergePropertyInto(held, source.costSold, costSold);
        mergePropertyInto(held, source.dividends, dividends);
        mergePropertyInto(held, source.designatedDividends, designatedDividends);
        copySameProperty(held, source.moreThanFivePercent, moreThanFivePercent);
        copySameProperty(held, source.exactlyFivePercent, exactlyFivePercent);
        forSameProperty(
                held,
                source.receivedBefore,
                (property, before) -> receivedBefore.merge(property, before, PropertyTrades::earlierOpened));
        forSameProperty(held, source.carried, carried::putIfAbsent);
        forSameProperty(
                held,
                source.atCost,
                (property, days) -> days.forEach((day, byOwner) ->
                        byOwner.forEach((owner, position) -> atCostOf(property, day, owner, position))));
        mergeOwners(held, source.ownersSold, ownersSold);
        mergeOwners(held, source.ownersCostSold, ownersCostSold);
        forSameProperty(
                held,
                source.deemedSold,
                (property, days) -> days.forEach((day, position) -> deemedSoldOf(property, day, position)));
        mergeOwners(held, source.ownersDeemedSold, ownersDeemedSold);
        mergeOwners(held, source.ownersDeemedCost, ownersDeemedCost);
        holdersOf(source, this);
        untaxed.addAll(source.untaxed);
        forSameProperty(held, source.types, types::putIfAbsent);
    }

    /**
     * How many of its sales at a loss have their 30-day period ended before {@code day} (s. 54 "superficial loss"):
     * what a superficial one among them adds to a cost base is known by then.
     */
    public int lossesSettledBefore(LocalDate day, int superficialLossPeriodDays) {
        int settled = 0;
        for (var days : losses.values()) {
            for (var sold : days.keySet()) {
                if (sold.plusDays(superficialLossPeriodDays).isBefore(day)) {
                    settled++;
                }
            }
        }
        return settled;
    }

    /**
     * The owner's identical properties' values over all its accounts just before a sale (s. 47(1)'s pool, averaged
     * then): what the sale, and each after it until the next is taken, is the share of.
     */
    public void poolBefore(Map<Held, Position> everyAccount) {
        var pools = new LinkedHashMap<Held, Money>();
        everyAccount.forEach((held, position) -> pools.merge(propertyOf(held), position.value(), Money::plus));
        pool.putAll(pools);
    }

    /** What a trade did to its property's pool, where the owner keeps one. */
    private void pooled(Held held, Money change) {
        pool.computeIfPresent(propertyOf(held), (_, value) -> value.plus(change).atLeastZero());
    }

    /** One key per property: a named security's in any account, else the holding's own. */
    static Held propertyOf(Held held) {
        return held.security() == null || POOLED.equals(held.account())
                ? held
                : held.toBuilder().account(POOLED).build();
    }

    private static final AccountId POOLED = AccountId.of("pooled");

    /**
     * What an amount added to the cost base of {@code to}'s property at the end of {@code day} (s. 53(1)(f)) would have
     * gone into each later sale of it, had the year's runs known it then: each sale, in the order booked, taking what's
     * left of it by its share of the pool's value just before it (s. 47(1)), at the cent. What's left after the last is
     * {@link CostMoved#left}.
     */
    public CostMoved costMoved(Held to, LocalDate day, Money amount) {
        var moved = new LinkedHashMap<Held, NavigableMap<LocalDate, Money>>();
        Money left = amount;
        for (var sale : poolSales.getOrDefault(propertyOf(to), List.of())) {
            if (!sale.date().isAfter(day)) {
                continue;
            }
            if (left.isZero()) {
                break;
            }
            Money part = left.proRata(sale.sold(), sale.pool()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            moved.computeIfAbsent(sale.held(), _ -> new TreeMap<>()).merge(sale.date(), part, Money::plus);
            left = left.minus(part);
        }
        return CostMoved.builder().sales(moved).left(left).build();
    }

    /**
     * An addition to a cost base shared among the sales after it.
     *
     * @param sales what each later sale's cost base takes of the amount, by holding and day
     * @param left  what's left of it after them, in what's still held
     */
    @Builder(toBuilder = true)
    public record CostMoved(Map<Held, NavigableMap<LocalDate, Money>> sales, Money left) {
        public CostMoved {
            sales = unmodifiableMap(new LinkedHashMap<>(sales));
            requireNonNull(left);
        }
    }

    /**
     * A sale's cost base found more afterwards (s. 53(1)(f)'s addition before it, known once its year closed): its
     * gain and any loss on it as they now are.
     */
    public void costSoldMore(Held held, LocalDate date, Money more) {
        byDay(costSold, held, date, more);
        Money gain = getRequired(getRequired(sold, held), date).minus(getRequired(getRequired(costSold, held), date));
        var dayLosses = mutableDays(losses, held);
        if (gain.isNegative()) {
            dayLosses.put(date, gain.negate());
        } else {
            dayLosses.remove(date);
        }
    }

    /** Whether it holds the same trades, holdings and holders as another: the calculator answers both alike. */
    public boolean sameTrades(PropertyTrades other) {
        return bought.equals(other.bought)
                && sold.equals(other.sold)
                && losses.equals(other.losses)
                && costSold.equals(other.costSold)
                && ownersSold.equals(other.ownersSold)
                && ownersCostSold.equals(other.ownersCostSold)
                && atCost.equals(other.atCost)
                && deemedSold.equals(other.deemedSold)
                && ownersDeemedSold.equals(other.ownersDeemedSold)
                && ownersDeemedCost.equals(other.ownersDeemedCost)
                && positions.equals(other.positions)
                && dividends.equals(other.dividends)
                && eligibleDividends.equals(other.eligibleDividends)
                && designatedDividends.equals(other.designatedDividends)
                && moreThanFivePercent.equals(other.moreThanFivePercent)
                && exactlyFivePercent.equals(other.exactlyFivePercent)
                && receivedBefore.equals(other.receivedBefore)
                && carried.equals(other.carried)
                && holders.equals(other.holders)
                && untaxed.equals(other.untaxed)
                && shares.equals(other.shares)
                && takers.equals(other.takers)
                && types.equals(other.types);
    }

    /**
     * Whether {@code this} and {@code other} contribute the same trades, holdings, and holders for {@code held} to
     * {@link #inProperty(Held, PropertyTrades, PropertyTrades)}.
     */
    boolean samePropertySlice(Held held, PropertyTrades other) {
        if (this == other) {
            return true;
        }
        return holders.equals(other.holders)
                && untaxed.equals(other.untaxed)
                && shares.equals(other.shares)
                && takers.equals(other.takers)
                && samePropertyMap(held, positions, other.positions)
                && samePropertyMap(held, bought, other.bought)
                && samePropertyMap(held, sold, other.sold)
                && samePropertyMap(held, losses, other.losses)
                && samePropertyMap(held, costSold, other.costSold)
                && samePropertyMap(held, dividends, other.dividends)
                && samePropertyMap(held, designatedDividends, other.designatedDividends)
                && samePropertySet(held, moreThanFivePercent, other.moreThanFivePercent)
                && samePropertySet(held, exactlyFivePercent, other.exactlyFivePercent)
                && samePropertyMap(held, receivedBefore, other.receivedBefore)
                && samePropertyMap(held, carried, other.carried)
                && samePropertyMap(held, atCost, other.atCost)
                && samePropertyMap(held, ownersSold, other.ownersSold)
                && samePropertyMap(held, ownersCostSold, other.ownersCostSold)
                && samePropertyMap(held, deemedSold, other.deemedSold)
                && samePropertyMap(held, ownersDeemedSold, other.ownersDeemedSold)
                && samePropertyMap(held, ownersDeemedCost, other.ownersDeemedCost)
                && samePropertyMap(held, types, other.types);
    }

    private static <V> boolean samePropertyMap(Held held, Map<Held, V> a, Map<Held, V> b) {
        if (a.isEmpty() && b.isEmpty()) {
            return true;
        }
        if (held.security() == null) {
            return Objects.equals(a.get(held), b.get(held));
        }
        int matched = 0;
        for (var entry : a.entrySet()) {
            if (held.sameProperty(entry.getKey())) {
                matched++;
                V other = b.get(entry.getKey());
                if (!Objects.equals(entry.getValue(), other)) {
                    return false;
                }
            }
        }
        int otherMatched = 0;
        for (var key : b.keySet()) {
            if (held.sameProperty(key)) {
                otherMatched++;
            }
        }
        return matched == otherMatched;
    }

    private static boolean samePropertySet(Held held, Set<Held> a, Set<Held> b) {
        if (a.isEmpty() && b.isEmpty()) {
            return true;
        }
        if (held.security() == null) {
            return a.contains(held) == b.contains(held);
        }
        int matched = 0;
        for (var key : a) {
            if (held.sameProperty(key)) {
                matched++;
                if (!b.contains(key)) {
                    return false;
                }
            }
        }
        int otherMatched = 0;
        for (var key : b) {
            if (held.sameProperty(key)) {
                otherMatched++;
            }
        }
        return matched == otherMatched;
    }

    private static <V> void forSameProperty(Held held, Map<Held, V> map, BiConsumer<Held, V> action) {
        if (held.security() == null) {
            V value = map.get(held);
            if (value != null) {
                action.accept(held, value);
            }
            return;
        }
        map.forEach((property, value) -> {
            if (held.sameProperty(property)) {
                action.accept(property, value);
            }
        });
    }

    private static void copySameProperty(Held held, Set<Held> from, Set<Held> into) {
        if (held.security() == null) {
            if (from.contains(held)) {
                into.add(held);
            }
            return;
        }
        for (var property : from) {
            if (held.sameProperty(property)) {
                into.add(property);
            }
        }
    }

    private static void mergeOwners(
            Held held,
            Map<Held, NavigableMap<LocalDate, Map<PartyId, Money>>> from,
            Map<Held, NavigableMap<LocalDate, Map<PartyId, Money>>> into) {
        forSameProperty(held, from, (property, days) -> {
            var target = into.computeIfAbsent(property, _ -> new TreeMap<>());
            days.forEach((day, byOwner) -> {
                var dayTarget = target.computeIfAbsent(day, _ -> new HashMap<>());
                byOwner.forEach((owner, amount) -> dayTarget.merge(owner, amount, Money::plus));
            });
        });
    }

    private void shareAndMergeProperty(
            Held held,
            Map<Held, NavigableMap<LocalDate, Money>> publishedMap,
            Map<Held, NavigableMap<LocalDate, Money>> liveMap,
            Map<Held, NavigableMap<LocalDate, Money>> into) {
        forSameProperty(held, publishedMap, into::put);
        forSameProperty(held, liveMap, (property, days) -> {
            if (!into.containsKey(property)) {
                into.put(property, days);
            } else if (!days.isEmpty()) {
                var target = mutableDays(into, property);
                days.forEach((day, amount) -> target.merge(day, amount, Money::plus));
            }
        });
    }

    private void mergePropertyInto(
            Held held, Map<Held, NavigableMap<LocalDate, Money>> from, Map<Held, NavigableMap<LocalDate, Money>> into) {
        forSameProperty(held, from, (property, days) -> {
            if (!days.isEmpty()) {
                var target = mutableDays(into, property);
                days.forEach((day, amount) -> target.merge(day, amount, Money::plus));
            }
        });
    }

    /**
     * The shares a trust's rollout distributes to a beneficiary (s. 107(2)), held in an account of their own: acquired
     * on its day and kept (the plan has no sale of them), passing at each death to its taker in {@code takers}, by
     * deceased (s. 70(5)(b), 70(6)). One unit stands for them all: they're disposed of together.
     */
    public static PropertyTrades distributed(
            AccountId account, PartyId owner, String security, LocalDate date, Map<PartyId, PartyId> takers) {
        var trades = new PropertyTrades(Map.of(account, Set.of(owner)), Set.of());
        var held = Held.builder().account(account).security(security).build();
        trades.byDay(trades.bought, held, date, Money.of(1));
        trades.held(held, date, Money.of(1));
        trades.types.put(held, CapitalPropertyRequest.Property.Type.SHARE);
        if (!takers.isEmpty()) {
            trades.takers.put(account, new HashMap<>(takers));
        }
        return trades;
    }

    public static Map<Held, Position> positions(AccountId account, Portfolio portfolio) {
        var investments = portfolio.investments();
        int size = investments.size();
        var held = HashMap.<Held, Position>newHashMap(size);
        for (int i = 0; i < size; i++) {
            if (portfolio.isCashAt(i)) {
                continue;
            }
            Money value = portfolio.valueAt(i);
            Money costBase = portfolio.costBaseAt(i);
            if (portfolio.switchedAt(i).isPositive()) {
                Money switchedValue =
                        value.times(portfolio.switchedAt(i)).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                Money switchedCost = portfolio.switchedCostAt(i);
                var switchedKey = Held.switchedOf(account, investments.get(i));
                var switchedPos = Position.builder()
                        .value(switchedValue)
                        .costBase(switchedCost)
                        .build();
                var prevSwitched = held.putIfAbsent(switchedKey, switchedPos);
                if (prevSwitched != null) {
                    held.put(switchedKey, prevSwitched.plus(switchedPos));
                }
                value = value.minus(switchedValue);
                costBase = costBase.minus(switchedCost);
            }
            var key = Held.of(account, investments.get(i));
            var pos = Position.builder().value(value).costBase(costBase).build();
            var prev = held.putIfAbsent(key, pos);
            if (prev != null) {
                held.put(key, prev.plus(pos));
            }
        }
        return held;
    }

    /**
     * A joint holder's cost base of each property, as {@link #positions} keys them: {@code costAt} each holding's (the
     * holder's own), a holding with a switched part split between its two properties as the holding's cost base is.
     */
    public static Map<Held, Money> costs(AccountId account, Portfolio portfolio, IntFunction<Money> costAt) {
        var costs = new HashMap<Held, Money>();
        var investments = portfolio.investments();
        for (int i = 0; i < investments.size(); i++) {
            if (portfolio.isCashAt(i)) {
                continue;
            }
            Money cost = costAt.apply(i);
            Money holding = portfolio.costBaseAt(i);
            if (portfolio.switchedAt(i).isPositive() && holding.isPositive()) {
                Money switchedCost = cost.proRata(portfolio.switchedCostAt(i), holding)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                costs.merge(Held.switchedOf(account, investments.get(i)), switchedCost, Money::plus);
                cost = cost.minus(switchedCost);
            }
            costs.merge(Held.of(account, investments.get(i)), cost, Money::plus);
        }
        return costs;
    }

    /** An amount of each holding's value, the units a harvest switched taking their part of it (as positions). */
    public static Map<Held, Money> values(AccountId account, Portfolio portfolio, IntFunction<Money> valueAt) {
        var values = new HashMap<Held, Money>();
        var investments = portfolio.investments();
        for (int i = 0; i < investments.size(); i++) {
            if (portfolio.isCashAt(i)) {
                continue;
            }
            Money value = valueAt.apply(i);
            if (portfolio.switchedAt(i).isPositive()) {
                Money switchedValue =
                        value.times(portfolio.switchedAt(i)).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                values.merge(Held.switchedOf(account, investments.get(i)), switchedValue, Money::plus);
                value = value.minus(switchedValue);
            }
            values.merge(Held.of(account, investments.get(i)), value, Money::plus);
        }
        return values;
    }

    public void opened(AccountId account, Portfolio portfolio, LocalDate date) {
        typed(account, portfolio);
        positions(account, portfolio).forEach((held, position) -> held(held, date, position.value()));
        receivedBefore(account, portfolio, date);
    }

    /**
     * Books what a sale or purchase did to each property of an account: what a property's value rose by was bought,
     * what it fell by sold (in an account that taxes gains, with its share of the cost base). Returns the accounts
     * whose losses it may change.
     */
    public Set<AccountId> traded(
            AccountId account, Portfolio portfolio, Map<Held, Position> before, LocalDate date, boolean taxesGains) {
        if (!taxesGains && untaxed.add(account)) {
            metadataVersion++;
        }
        var changed = new HashSet<AccountId>();
        typed(account, portfolio);
        // A switched part sold whole is no longer among the positions (a fresh map): its sale is what it was.
        var positions = positions(account, portfolio);
        before.keySet().forEach(held -> positions.putIfAbsent(held, Position.NONE));
        positions.forEach((held, after) -> {
            held(held, date, after.value());
            var was = before.getOrDefault(held, Position.NONE);
            Money change = after.value().minus(was.value());
            if (change.isPositive()) {
                byDay(bought, held, date, change);
                pooled(held, change);
            } else if (change.isNegative() && taxesGains) {
                Money soldAmount = change.negate();
                Money gain = sale(held, date, soldAmount, was.costBase().minus(after.costBase()));
                if (gain.isNegative()) {
                    byDay(losses, held, date, gain.negate());
                }
                mergeExistingOwnersSold(held, date, account, soldAmount, null);
                changed.add(account);
            }
            changed.addAll(sellersOf(held));
        });
        return changed;
    }

    /**
     * A gain realized in place, each property's units sold and the same property bought back at once: what its cost
     * base rose by is the gain, so the units sold are that gain's share of its unrealized gain before, sold at their
     * value and bought back at it. Returns the accounts whose losses it may change.
     */
    public Set<AccountId> realizedInPlace(
            AccountId account, Portfolio portfolio, Map<Held, Position> before, LocalDate date) {
        var changed = new HashSet<AccountId>();
        positions(account, portfolio).forEach((held, after) -> {
            var was = before.getOrDefault(held, Position.NONE);
            Money gain = after.costBase().minus(was.costBase());
            Money unrealized = was.value().minus(was.costBase());
            if (!gain.isPositive() || !unrealized.isPositive()) {
                return;
            }
            Money proceeds = was.value().proRata(gain, unrealized).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            Money costSoldAmount =
                    was.costBase().proRata(gain, unrealized).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            sale(held, date, proceeds, costSoldAmount);
            mergeExistingOwnersSold(held, date, account, proceeds, costSoldAmount);
            byDay(bought, held, date, proceeds);
            pooled(held, proceeds);
            held(held, date, after.value());
            changed.add(account);
            changed.addAll(sellersOf(held));
        });
        return changed;
    }

    private void mergeExistingOwnersSold(
            Held held, LocalDate date, AccountId account, Money soldAmount, @Nullable Money costSoldAmount) {
        var soldDays = ownersSold.get(held);
        var existingSold = soldDays == null ? null : soldDays.get(date);
        if (existingSold == null) {
            return;
        }
        var weights = weightsOf(shares.get(account));
        if (!weights.isEmpty()) {
            soldAmount.sharedAmong(weights).forEach((owner, amt) -> existingSold.merge(owner, amt, Money::plus));
            if (costSoldAmount != null && !costSoldAmount.isZero()) {
                var costByOwner = ownersCostSold
                        .computeIfAbsent(held, _ -> new TreeMap<>())
                        .computeIfAbsent(date, _ -> new HashMap<>());
                costSoldAmount.sharedAmong(weights).forEach((owner, amt) -> costByOwner.merge(owner, amt, Money::plus));
            }
        }
    }

    private static Map<PartyId, BigDecimal> weightsOf(@Nullable Map<? extends PartyId, Rate> accountShares) {
        if (accountShares == null || accountShares.isEmpty()) {
            return Map.of();
        }
        var weights = new LinkedHashMap<PartyId, BigDecimal>();
        accountShares.forEach((owner, share) -> weights.put(owner, share.value()));
        return weights;
    }

    /**
     * What donating securities in-kind (ITA s. 38(a.1)) realized per property and holder: positive gains go to {@code
     * giftedTotal} / {@code giftedByOwner} (0% regular inclusion, pooled units removed via {@link #pooled} without
     * recording a taxable sale), while losses (s. 38(b)) go through {@link #sale} and {@link #losses} so the
     * capital property rules (ss. 54, 40(3.4)) test them and {@code ordinaryGains} / {@code ordinaryBondsGains} record
     * them.
     */
    @Builder(toBuilder = true)
    public record GiftedInKind(
            Money giftedTotal,
            Money ordinaryGains,
            Money ordinaryBondsGains,
            Map<PartyId, Money> giftedByOwner,
            Map<PartyId, Money> ordinaryByOwner,
            Map<PartyId, Money> ordinaryBondsByOwner,
            Set<AccountId> changed) {

        public GiftedInKind {
            requireNonNull(giftedTotal);
            requireNonNull(ordinaryGains);
            requireNonNull(ordinaryBondsGains);
            giftedByOwner = unmodifiableMap(new LinkedHashMap<>(giftedByOwner));
            ordinaryByOwner = unmodifiableMap(new LinkedHashMap<>(ordinaryByOwner));
            ordinaryBondsByOwner = unmodifiableMap(new LinkedHashMap<>(ordinaryBondsByOwner));
            changed = Set.copyOf(changed);
        }
    }

    /** Each joint holder's cost base per holding before and after a disposition. */
    @Builder(toBuilder = true)
    public record OwnersCosts(
            @Nullable Map<Held, ? extends Map<? extends PartyId, Money>> before,
            @Nullable Map<Held, ? extends Map<? extends PartyId, Money>> after) {

        public OwnersCosts {
            before = copyOwnersCosts(before);
            after = copyOwnersCosts(after);
        }

        private static @Nullable Map<Held, Map<PartyId, Money>> copyOwnersCosts(
                @Nullable Map<Held, ? extends Map<? extends PartyId, Money>> source) {
            if (source == null) {
                return null;
            }
            if (source.isEmpty()) {
                return Map.of();
            }
            var copy = new LinkedHashMap<Held, Map<PartyId, Money>>(source.size());
            source.forEach((held, byOwner) ->
                    copy.put(held, byOwner.isEmpty() ? Map.of() : unmodifiableMap(new LinkedHashMap<>(byOwner))));
            return unmodifiableMap(copy);
        }
    }

    public GiftedInKind giftedInKind(
            AccountId account,
            Portfolio portfolio,
            Map<Held, Position> before,
            LocalDate date,
            Map<? extends PartyId, Rate> holderShares,
            @Nullable OwnersCosts ownersCosts) {
        @Nullable
        Map<Held, ? extends Map<? extends PartyId, Money>> ownersCostsBefore =
                ownersCosts == null ? null : ownersCosts.before();
        @Nullable
        Map<Held, ? extends Map<? extends PartyId, Money>> ownersCostsAfter =
                ownersCosts == null ? null : ownersCosts.after();
        typed(account, portfolio);
        // A switched part donated whole is no longer among the positions (a fresh map): its disposition is what it was.
        var positions = positions(account, portfolio);
        before.keySet().forEach(held -> positions.putIfAbsent(held, Position.NONE));
        boolean splitByOwner = holderShares.size() > 1 && ownersCostsBefore != null && ownersCostsAfter != null;
        Map<Held, ? extends Map<? extends PartyId, Money>> beforeByOwner =
                ownersCostsBefore != null ? ownersCostsBefore : Map.of();
        Map<Held, ? extends Map<? extends PartyId, Money>> afterByOwner =
                ownersCostsAfter != null ? ownersCostsAfter : Map.of();
        var weights = weightsOf(holderShares);
        Money[] giftedTotal = {Money.ZERO};
        Money[] ordinaryGains = {Money.ZERO};
        Money[] ordinaryBondsGains = {Money.ZERO};
        var giftedByOwner = new LinkedHashMap<PartyId, Money>();
        var ordinaryByOwner = new LinkedHashMap<PartyId, Money>();
        var ordinaryBondsByOwner = new LinkedHashMap<PartyId, Money>();
        var changed = new HashSet<AccountId>();
        positions.forEach((held, after) -> {
            held(held, date, after.value());
            var was = before.getOrDefault(held, Position.NONE);
            Money proceeds = was.value().minus(after.value());
            if (!proceeds.isPositive()) {
                return;
            }
            Money cost = was.costBase().minus(after.costBase());
            boolean bond = types.get(held) == CapitalPropertyRequest.Property.Type.BOND;
            if (!splitByOwner) {
                Money gain = proceeds.minus(cost);
                PartyId soleOwner = holderShares.size() == 1
                        ? holderShares.keySet().iterator().next()
                        : null;
                if (gain.isPositive()) {
                    pooled(held, proceeds.negate());
                    giftedTotal[0] = giftedTotal[0].plus(gain);
                    if (soleOwner != null) {
                        giftedByOwner.merge(soleOwner, gain, Money::plus);
                    }
                } else {
                    if (gain.isNegative()) {
                        sale(held, date, proceeds, cost);
                        byDay(losses, held, date, gain.negate());
                        changed.add(account);
                        ordinaryGains[0] = ordinaryGains[0].plus(gain);
                        if (bond) {
                            ordinaryBondsGains[0] = ordinaryBondsGains[0].plus(gain);
                        }
                        if (soleOwner != null) {
                            ordinaryByOwner.merge(soleOwner, gain, Money::plus);
                            if (bond) {
                                ordinaryBondsByOwner.merge(soleOwner, gain, Money::plus);
                            }
                        }
                    } else {
                        pooled(held, proceeds.negate());
                    }
                }
            } else {
                var byOwnerProceeds = proceeds.sharedAmong(weights);
                Map<? extends PartyId, Money> foundBefore = beforeByOwner.get(held);
                Map<? extends PartyId, Money> costBefore = foundBefore != null ? foundBefore : Map.of();
                Map<? extends PartyId, Money> foundAfter = afterByOwner.get(held);
                Map<? extends PartyId, Money> costAfter = foundAfter != null ? foundAfter : Map.of();
                var lossOwners = new ArrayList<PartyId>();
                var ownerProceedsMap = new LinkedHashMap<PartyId, Money>();
                var ownerCostMap = new LinkedHashMap<PartyId, Money>();
                Money lossProceedsSum = Money.ZERO;
                Money lossCostSum = Money.ZERO;
                Money lossAmountSum = Money.ZERO;
                for (var owner : holderShares.keySet()) {
                    Money ownProceeds = byOwnerProceeds.getOrDefault(owner, Money.ZERO);
                    Money ownCost =
                            costBefore.getOrDefault(owner, Money.ZERO).minus(costAfter.getOrDefault(owner, Money.ZERO));
                    ownerProceedsMap.put(owner, ownProceeds);
                    ownerCostMap.put(owner, ownCost);
                    Money ownGain = ownProceeds.minus(ownCost);
                    if (ownGain.isPositive()) {
                        giftedTotal[0] = giftedTotal[0].plus(ownGain);
                        giftedByOwner.merge(owner, ownGain, Money::plus);
                    } else if (ownGain.isNegative()) {
                        lossOwners.add(owner);
                        lossProceedsSum = lossProceedsSum.plus(ownProceeds);
                        lossCostSum = lossCostSum.plus(ownCost);
                        lossAmountSum = lossAmountSum.plus(ownGain.negate());
                        ordinaryGains[0] = ordinaryGains[0].plus(ownGain);
                        ordinaryByOwner.merge(owner, ownGain, Money::plus);
                        if (bond) {
                            ordinaryBondsGains[0] = ordinaryBondsGains[0].plus(ownGain);
                            ordinaryBondsByOwner.merge(owner, ownGain, Money::plus);
                        }
                    }
                }
                if (lossOwners.isEmpty()) {
                    pooled(held, proceeds.negate());
                } else if (lossOwners.size() == holderShares.size()) {
                    var soldByOwner = ownersSold
                            .computeIfAbsent(held, _ -> new TreeMap<>())
                            .computeIfAbsent(date, _ -> {
                                var seeded = new HashMap<PartyId, Money>();
                                holderShares.keySet().forEach(h -> seeded.put(h, Money.ZERO));
                                var prevSoldDays = sold.get(held);
                                Money prevSold = prevSoldDays == null ? null : prevSoldDays.get(date);
                                if (prevSold != null && prevSold.isPositive()) {
                                    prevSold.sharedAmong(weights)
                                            .forEach((h, amt) -> seeded.merge(h, amt, Money::plus));
                                }
                                var prevCostSoldDays = costSold.get(held);
                                Money prevCost = prevCostSoldDays == null ? null : prevCostSoldDays.get(date);
                                var costByOwner = ownersCostSold
                                        .computeIfAbsent(held, _ -> new TreeMap<>())
                                        .computeIfAbsent(date, _ -> new HashMap<>());
                                if (costByOwner.isEmpty() && prevCost != null && !prevCost.isZero()) {
                                    prevCost.sharedAmong(weights)
                                            .forEach((h, amt) -> costByOwner.merge(h, amt, Money::plus));
                                }
                                return seeded;
                            });
                    sale(held, date, proceeds, cost);
                    byDay(losses, held, date, lossAmountSum);
                    ownerProceedsMap.forEach((owner, amt) -> soldByOwner.merge(owner, amt, Money::plus));
                    ownersCostSold(date, Map.of(held, ownerCostMap));
                    changed.add(account);
                } else {
                    var soldByOwner = ownersSold
                            .computeIfAbsent(held, _ -> new TreeMap<>())
                            .computeIfAbsent(date, _ -> {
                                var seeded = new HashMap<PartyId, Money>();
                                holderShares.keySet().forEach(h -> seeded.put(h, Money.ZERO));
                                var prevSoldDays = sold.get(held);
                                Money prevSold = prevSoldDays == null ? null : prevSoldDays.get(date);
                                if (prevSold != null && prevSold.isPositive()) {
                                    prevSold.sharedAmong(weights)
                                            .forEach((h, amt) -> seeded.merge(h, amt, Money::plus));
                                }
                                var prevCostSoldDays = costSold.get(held);
                                Money prevCost = prevCostSoldDays == null ? null : prevCostSoldDays.get(date);
                                var costByOwner = ownersCostSold
                                        .computeIfAbsent(held, _ -> new TreeMap<>())
                                        .computeIfAbsent(date, _ -> new HashMap<>());
                                if (costByOwner.isEmpty() && prevCost != null && !prevCost.isZero()) {
                                    prevCost.sharedAmong(weights)
                                            .forEach((h, amt) -> costByOwner.merge(h, amt, Money::plus));
                                }
                                return seeded;
                            });
                    sale(held, date, lossProceedsSum, lossCostSum);
                    pooled(held, proceeds.minus(lossProceedsSum).negate());
                    byDay(losses, held, date, lossAmountSum);
                    var costByOwner = ownersCostSold
                            .computeIfAbsent(held, _ -> new TreeMap<>())
                            .computeIfAbsent(date, _ -> new HashMap<>());
                    for (var owner : lossOwners) {
                        soldByOwner.merge(owner, requireNonNull(ownerProceedsMap.get(owner)), Money::plus);
                        costByOwner.merge(owner, requireNonNull(ownerCostMap.get(owner)), Money::plus);
                    }
                    changed.add(account);
                }
            }
            changed.addAll(sellersOf(held));
        });
        return GiftedInKind.builder()
                .giftedTotal(giftedTotal[0])
                .ordinaryGains(ordinaryGains[0])
                .ordinaryBondsGains(ordinaryBondsGains[0])
                .giftedByOwner(giftedByOwner)
                .ordinaryByOwner(ordinaryByOwner)
                .ordinaryBondsByOwner(ordinaryBondsByOwner)
                .changed(changed)
                .build();
    }

    /**
     * The deemed disposition at the owner's death (s. 70(5)(a)): each property disposed of at its value, its cost base
     * what it was (a joint holding's each holder's own, {@code ownersCosts}), a disposition of its own after the day's
     * sales, which s. 54(c) keeps from the superficial loss test. Whoever takes it acquires it at the death ({@link
     * #passesAtDeath}), the same property, so the disposition moves no units.
     */
    public void disposedAtDeath(
            AccountId account,
            Portfolio portfolio,
            Map<Held, Position> before,
            LocalDate date,
            Map<Held, ? extends Map<? extends PartyId, Money>> ownersCosts) {
        positions(account, portfolio).forEach((held, after) -> {
            var was = before.getOrDefault(held, Position.NONE);
            if (!was.value().isPositive()) {
                return;
            }
            deemedSoldOf(held, date, was);
            held(held, date, after.value());
        });
        ownersCosts.forEach((held, byOwner) ->
                byOwner.forEach((owner, cost) -> byOwner(ownersDeemedCost, held, date, owner, cost)));
    }

    /**
     * A trust's holdings deemed disposed of at their value at the end of {@code date} and reacquired at it immediately
     * after (s. 104(4)): each property sold that day and bought again the next, so the reacquisition is an acquisition,
     * as any is (s. 54 "superficial loss" (a)), the disposition itself one s. 54 (c) names; one on December 31 is dated
     * in the next year, its trades read with this year's.
     */
    public Set<AccountId> reacquired(
            AccountId account, Portfolio portfolio, Map<Held, Position> before, LocalDate date) {
        var changed = new HashSet<AccountId>();
        positions(account, portfolio).forEach((held, after) -> {
            var was = before.getOrDefault(held, Position.NONE);
            if (!was.value().isPositive()) {
                return;
            }
            // A disposition s. 54 (c) names, so neither superficial nor suspended (s. 40(3.3)(a)).
            deemedSoldOf(held, date, was);
            held(held, date, Money.ZERO);
            byDay(bought, held, date.plusDays(1), after.value());
            held(held, date.plusDays(1), after.value());
            changed.addAll(sellersOf(held));
        });
        return changed;
    }

    /**
     * An account's holder's part passing at their death on {@code date} to {@code taker}, who acquires what it holds
     * then (s. 70(5)(b), 70(6)(d)): its holdings at the day's end. Returns the accounts whose losses it may change.
     */
    public Set<AccountId> passesAtDeath(
            AccountId account, Portfolio portfolio, PartyId deceased, PartyId taker, LocalDate date) {
        var previous = takers.computeIfAbsent(account, _ -> new HashMap<>()).put(deceased, taker);
        if (!taker.equals(previous)) {
            metadataVersion++;
        }
        opened(account, portfolio, date);
        var changed = new HashSet<AccountId>();
        positions(account, portfolio).keySet().forEach(held -> changed.addAll(sellersOf(held)));
        return changed;
    }

    /** Whoever takes each holder's part of an account at their death, and at each later taker's; none, empty. */
    Map<PartyId, PartyId> takers(AccountId account) {
        return takers.getOrDefault(account, Map.of());
    }

    /** A joint account's sale on {@code date}: each holder's own cost base it took off each property, at the cent. */
    public void ownersCostSold(LocalDate date, Map<Held, ? extends Map<? extends PartyId, Money>> costs) {
        costs.forEach((held, byOwner) -> byOwner.forEach((owner, cost) -> ownersCostSold
                .computeIfAbsent(held, _ -> new TreeMap<>())
                .computeIfAbsent(date, _ -> new HashMap<>())
                .merge(owner, cost, Money::plus)));
    }

    /** A holder's own cost base a joint holding's sales on {@code day} took off; none recorded, empty. */
    Optional<Money> ownersCostSold(Held held, LocalDate day, PartyId owner) {
        var days = ownersCostSold.get(held);
        var byOwner = days == null ? null : days.get(day);
        return byOwner == null ? Optional.empty() : Optional.ofNullable(byOwner.get(owner));
    }

    /**
     * One holder's share of a joint account deemed disposed of at their death (s. 70(5)): their units of each property
     * sold at {@code values} at their own cost base {@code costs}, moving none (whoever takes them acquires them at the
     * death, {@link #passesAtDeath}).
     */
    public void ownerDisposedAtDeath(PartyId owner, Map<Held, Money> values, Map<Held, Money> costs, LocalDate date) {
        values.forEach((held, value) -> {
            if (!value.isPositive()) {
                return;
            }
            Money cost = costs.getOrDefault(held, Money.ZERO);
            deemedSoldOf(
                    held, date, Position.builder().value(value).costBase(cost).build());
            byOwner(ownersDeemedSold, held, date, owner, value);
            byOwner(ownersDeemedCost, held, date, owner, cost);
        });
    }

    private void deemedSoldOf(Held held, LocalDate day, Position position) {
        mutableDays(deemedSold, held).merge(day, position, Position::plus);
        traded(held);
    }

    private static void byOwner(
            Map<Held, NavigableMap<LocalDate, Map<PartyId, Money>>> totals,
            Held held,
            LocalDate day,
            PartyId owner,
            Money amount) {
        totals.computeIfAbsent(held, _ -> new TreeMap<>())
                .computeIfAbsent(day, _ -> new HashMap<>())
                .merge(owner, amount, Money::plus);
    }

    /** What a joint holding's deemed disposition of one holder's units alone on {@code day} was of each holder's. */
    Optional<Money> ownersDeemedSold(Held held, LocalDate day, PartyId owner) {
        var days = ownersDeemedSold.get(held);
        var byOwner = days == null ? null : days.get(day);
        return byOwner == null ? Optional.empty() : Optional.of(byOwner.getOrDefault(owner, Money.ZERO));
    }

    /** A holder's own cost base a joint holding's deemed disposition on {@code day} took; none recorded, empty. */
    Optional<Money> ownersDeemedCost(Held held, LocalDate day, PartyId owner) {
        var days = ownersDeemedCost.get(held);
        var byOwner = days == null ? null : days.get(day);
        return byOwner == null ? Optional.empty() : Optional.ofNullable(byOwner.get(owner));
    }

    /**
     * One holder's units of a joint account sold alone on {@code date} (their share given away, s. 69(1)(b)): their
     * units of each property sold at {@code values} at their own cost base {@code costs}, the other {@code holders}'
     * none. Returns the accounts whose losses it may change.
     */
    public Set<AccountId> ownerSold(
            PartyId owner,
            Map<Held, Money> values,
            Map<Held, Money> costs,
            LocalDate date,
            Set<? extends PartyId> holders) {
        var changed = new HashSet<AccountId>();
        values.forEach((held, value) -> {
            if (!value.isPositive()) {
                return;
            }
            Money proceeds = value;
            Money cost = costs.getOrDefault(held, Money.ZERO);
            Money gain = sale(held, date, proceeds, cost);
            if (gain.isNegative()) {
                byDay(losses, held, date, gain.negate());
            }
            var soldByOwner =
                    ownersSold.computeIfAbsent(held, _ -> new TreeMap<>()).computeIfAbsent(date, _ -> new HashMap<>());
            holders.forEach(holder -> soldByOwner.putIfAbsent(holder, Money.ZERO));
            soldByOwner.merge(owner, proceeds, Money::plus);
            ownersCostSold
                    .computeIfAbsent(held, _ -> new TreeMap<>())
                    .computeIfAbsent(date, _ -> new HashMap<>())
                    .merge(owner, cost, Money::plus);
            changed.add(held.account());
            changed.addAll(sellersOf(held));
        });
        return changed;
    }

    /**
     * One holder's units of an account transferred on {@code date} at their cost (s. 73(1): their share given to their
     * alter ego or joint trust): their units of each property disposed of at {@code values} for proceeds of their own
     * cost base {@code costs} at the cent, so no gain or loss, the other holders' none; the account's holdings after it
     * {@code portfolio}'s. Returns the accounts whose losses it may change.
     */
    public Set<AccountId> ownerTransferredAtCost(
            PartyId owner,
            AccountId account,
            Portfolio portfolio,
            Map<Held, Money> values,
            Map<Held, Money> costs,
            LocalDate date) {
        var changed = new HashSet<AccountId>();
        values.forEach((held, value) -> {
            if (!value.isPositive()) {
                return;
            }
            atCostOf(
                    held,
                    date,
                    owner,
                    Position.builder()
                            .value(value)
                            .costBase(costs.getOrDefault(held, Money.ZERO))
                            .build());
            changed.add(account);
            changed.addAll(sellersOf(held));
        });
        typed(account, portfolio);
        positions(account, portfolio).forEach((held, after) -> held(held, date, after.value()));
        return changed;
    }

    /** What a joint holding's sales of one holder's units alone on {@code day} sold of each holder's; none, empty. */
    Optional<Money> ownersSold(Held held, LocalDate day, PartyId owner) {
        var days = ownersSold.get(held);
        var byOwner = days == null ? null : days.get(day);
        return byOwner == null ? Optional.empty() : Optional.of(byOwner.getOrDefault(owner, Money.ZERO));
    }

    private void atCostOf(Held held, LocalDate day, PartyId owner, Position position) {
        atCost.computeIfAbsent(held, _ -> new TreeMap<>())
                .computeIfAbsent(day, _ -> new HashMap<>())
                .merge(owner, position, Position::plus);
        traded(held);
    }

    /** Each holder's units disposed of at their cost (s. 73(1)), by property and day. */
    Map<Held, NavigableMap<LocalDate, Map<PartyId, Position>>> atCost() {
        return unmodifiableMap(atCost);
    }

    /**
     * What growing bought into each property of an account: its distributions reinvested ({@link Portfolio#reinvestedAt},
     * unaffected by concurrent s. 53(2)(h)(i.1) ROC cost-base reductions). Returns the accounts whose losses it may
     * change.
     */
    public Set<AccountId> reinvested(
            AccountId account, Portfolio portfolio, Map<Held, Position> before, LocalDate date) {
        return reinvested(account, portfolio, date);
    }

    /**
     * What growing bought into each property of an account: its distributions reinvested ({@link Portfolio#reinvestedAt}).
     * Returns the accounts whose losses it may change.
     */
    public Set<AccountId> reinvested(AccountId account, Portfolio portfolio, LocalDate date) {
        var investments = portfolio.investments();
        int size = investments.size();
        LinkedHashMap<Held, Money> reinvestedByHeld = null;
        boolean anySwitched = false;
        for (int i = 0; i < size; i++) {
            if (portfolio.isCashAt(i)) {
                continue;
            }
            var investment = investments.get(i);
            Money gain = portfolio.returnOfCapitalGainAt(i);
            if (gain.isPositive()) {
                byDay(deemedGains, Held.of(account, investment), date, gain);
            }
            dividendsPaid(account, portfolio, i, date);
            if (portfolio.switchedAt(i).isPositive()) {
                anySwitched = true;
            }
            Money amount = portfolio.reinvestedAt(i);
            if (amount.isPositive()) {
                Held target = portfolio.switchedAt(i).isPositive()
                        ? Held.switchedOf(account, investment)
                        : Held.of(account, investment);
                if (reinvestedByHeld == null) {
                    reinvestedByHeld = new LinkedHashMap<>();
                }
                reinvestedByHeld.merge(target, amount, Money::plus);
            }
        }
        if (reinvestedByHeld == null) {
            return Set.of();
        }
        Set<AccountId> changed = null;
        Map<Held, Position> after = anySwitched ? positions(account, portfolio) : null;
        for (var entry : reinvestedByHeld.entrySet()) {
            var held = entry.getKey();
            var amount = entry.getValue();
            Money value = after != null
                    ? after.getOrDefault(held, Position.NONE).value()
                    : unswitchedValue(account, portfolio, held);
            held(held, date, value);
            byDay(bought, held, date, amount);
            var sellers = sellersOf(held);
            if (!sellers.isEmpty()) {
                if (changed == null) {
                    changed = new HashSet<>();
                }
                changed.addAll(sellers);
            }
        }
        return changed == null ? Set.of() : changed;
    }

    private static Money unswitchedValue(AccountId account, Portfolio portfolio, Held target) {
        var investments = portfolio.investments();
        Money total = Money.ZERO;
        for (int i = 0; i < investments.size(); i++) {
            if (!portfolio.isCashAt(i) && Held.of(account, investments.get(i)).equals(target)) {
                total = total.plus(portfolio.valueAt(i));
            }
        }
        return total;
    }

    /**
     * The taxable and capital dividends received on shares acquired on {@code ownedSince}, those a disposition took (s.
     * 112(3), (3.01)(b)).
     *
     * @param taxable    of a trust's, those it kept or designated to individuals (s. 112(3.2)(a)(ii)(A), (B))
     * @param designated a trust's designated to a corporation, partnership or trust (s. 112(3.2)(b)(i)); none another's
     * @param deemedGain a trust's shares acquired because of s. 104(4) (at a day before the plan or in it), its gain on
     *     them that day (s. 112(3.3)(a)(iii)(B)); null, not so acquired
     */
    @Builder(toBuilder = true)
    record OnShares(
            LocalDate ownedSince,
            WorkingMoney taxable,
            WorkingMoney capital,
            WorkingMoney designated,
            @Nullable WorkingMoney deemedGain) {
        OnShares {
            requireNonNull(ownedSince);
            requireNonNull(taxable);
            requireNonNull(capital);
            requireNonNull(designated);
        }

        Optional<WorkingMoney> findDeemedGain() {
            return Optional.ofNullable(deemedGain);
        }

        static OnSharesBuilder builder() {
            return new OnSharesBuilder().designated(WorkingMoney.ZERO);
        }
    }

    /**
     * What each disposition of a property took of the dividends received on it, by the day the shares taken were
     * acquired.
     *
     * @param sold   each day's sales (their total)
     * @param deemed each day's disposition deemed at a death, of all that was held
     * @param held   the lots still held after the last day: what the next year's trades open with
     */
    @Builder(toBuilder = true)
    record DividendsTaken(
            Map<LocalDate, List<OnShares>> sold,
            Map<LocalDate, List<OnShares>> deemed,
            SortedMap<LocalDate, Lot> held) {
        DividendsTaken {
            sold = Map.copyOf(sold);
            deemed = Map.copyOf(deemed);
            held = unmodifiableSortedMap(new TreeMap<>(held));
        }
    }

    /**
     * Shares of a property acquired on a day and still held: their part of its units, and the taxable and capital
     * dividends received on them (s. 112(3)).
     */
    @Builder(toBuilder = true)
    record Lot(
            BigDecimal part,
            WorkingMoney taxable,
            WorkingMoney capital,
            WorkingMoney designated,
            @Nullable WorkingMoney deemedGain) {

        /** All the units, nothing received on them yet. */
        static final Lot WHOLE = Lot.builder()
                .part(BigDecimal.ONE)
                .taxable(WorkingMoney.ZERO)
                .capital(WorkingMoney.ZERO)
                .build();

        Lot {
            requireNonNull(part);
            requireNonNull(taxable);
            requireNonNull(capital);
            requireNonNull(designated);
        }

        /** None of a trust's dividends designated to a corporation, partnership or trust unless given. */
        static LotBuilder builder() {
            return new LotBuilder().designated(WorkingMoney.ZERO);
        }

        boolean received() {
            return taxable.isPositive() || capital.isPositive() || designated.isPositive();
        }

        /** The dividends (and the s. 104(4) day's gain) on {@code share} of its units, the part left as it is. */
        Lot dividendsOn(BigDecimal share) {
            return toBuilder()
                    .taxable(taxable.times(share))
                    .capital(capital.times(share))
                    .designated(designated.times(share))
                    .deemedGain(deemedGain == null ? null : deemedGain.times(share))
                    .build();
        }

        Lot lessDividends(Lot taken) {
            return toBuilder()
                    .taxable(taxable.minus(taken.taxable))
                    .capital(capital.minus(taken.capital))
                    .designated(designated.minus(taken.designated))
                    .deemedGain(
                            deemedGain == null || taken.deemedGain == null
                                    ? deemedGain
                                    : deemedGain.minus(taken.deemedGain))
                    .build();
        }

        /** Shares acquired the same day: a s. 104(4) day's gain on either is the gain on them all. */
        Lot plus(Lot other) {
            return Lot.builder()
                    .part(part.add(other.part))
                    .taxable(taxable.plus(other.taxable))
                    .capital(capital.plus(other.capital))
                    .designated(designated.plus(other.designated))
                    .deemedGain(
                            deemedGain == null
                                    ? other.deemedGain
                                    : other.deemedGain == null ? deemedGain : deemedGain.plus(other.deemedGain))
                    .build();
        }

        /** Its part of {@code proceeds} of {@code out}: the dividends and the gain on the shares a sale took. */
        OnShares sold(LocalDate acquired, Money sales, Money out) {
            return OnShares.builder()
                    .ownedSince(acquired)
                    .taxable(taxable.proRata(sales, out))
                    .capital(capital.proRata(sales, out))
                    .designated(designated.proRata(sales, out))
                    .deemedGain(deemedGain == null ? null : deemedGain.proRata(sales, out))
                    .build();
        }

        /** The dividends and the gain on all of it, as a disposition of all of it takes them. */
        OnShares all(LocalDate acquired) {
            return OnShares.builder()
                    .ownedSince(acquired)
                    .taxable(taxable)
                    .capital(capital)
                    .designated(designated)
                    .deemedGain(deemedGain)
                    .build();
        }
    }

    /**
     * The lots of a property the trades open with, as its investments' {@code ownedSince} and dividends received before
     * the plan give them, on the day it was opened.
     */
    @Builder(toBuilder = true)
    record ReceivedBefore(LocalDate opened, SortedMap<LocalDate, Lot> lots) {
        ReceivedBefore {
            requireNonNull(opened);
            lots = unmodifiableSortedMap(new TreeMap<>(lots));
        }
    }

    /** Whether its owner holds more than 5% of a class of the issuer of the shares (s. 112(3.01)(a)). */
    boolean moreThanFivePercent(Held held) {
        return moreThanFivePercent.contains(held);
    }

    /**
     * Whether the owner (a trust's: with its corporate beneficiaries and their persons) owns less than 5% of each class
     * of the issuer of the shares (s. 112(3.2)(a)(ii)(C)(II)): not more than 5%, and not exactly 5%.
     */
    boolean lessThanFivePercent(Held held) {
        return !moreThanFivePercent.contains(held) && !exactlyFivePercent.contains(held);
    }

    /**
     * The lots of {@code held} the owner's earlier years left held, which the trades open with in place of those its
     * investments give ({@link #dividendsTaken}).
     */
    void carried(Held held, SortedMap<LocalDate, Lot> lots) {
        carried.put(held, lots);
        propertyTrades.merge(propertyOf(held), 1, Integer::sum);
    }

    /**
     * The lots of each property the owner's earlier years left held, as {@code earlier} gives them (none where none
     * did), asked only of a property whose dividends a disposition at a loss takes.
     */
    void carriedFrom(Function<Held, @Nullable SortedMap<LocalDate, Lot>> earlier) {
        carriedFrom = earlier;
    }

    /** Whether it holds {@code held} at some point, as its positions say. */
    boolean holds(Held held) {
        return positions.containsKey(held);
    }

    /**
     * s. 112(3): the taxable and capital dividends received on what each disposition of a property took, by the day the
     * shares taken were acquired (s. 112(3.01)(b)), its trades replayed in time order ({@link DividendsReplay}). What's
     * held when the trades open is what earlier years left ({@link #carried}), else what its investments say was
     * received before the plan ({@link ReceivedBefore}), else a lot from that day with nothing received.
     */
    DividendsTaken dividendsTaken(Held held) {
        return DividendsReplay.replayed(replayDays(held, null), () -> carriedIn(held), dividendsReplayCache);
    }

    /** The dividend lots of {@code held} left at the end of {@code cut}; null if none held on or before {@code cut}. */
    @Nullable
    SortedMap<LocalDate, Lot> lotsAt(Held held, LocalDate cut) {
        var days = replayDays(held, cut);
        if (days.isEmpty()) {
            return null;
        }
        var left = DividendsReplay.replayed(days, () -> carriedIn(held), dividendsReplayCache)
                .held();
        return left.isEmpty() ? null : Collections.unmodifiableSortedMap(left);
    }

    /** Each day of {@code held}'s trades (through {@code through}, or all if null), as {@link DividendsReplay} reads it. */
    private List<DividendsReplay.Day> replayDays(Held held, @Nullable LocalDate through) {
        var divHeld = headIfBounded(dividends.get(held), through);
        var desigHeld = headIfBounded(designatedDividends.get(held), through);
        var soldHeld = headIfBounded(sold.get(held), through);
        var boughtHeld = headIfBounded(bought.get(held), through);
        var values = headIfBounded(positions.get(held), through);
        if (values == null) {
            values = emptyNavigableMap();
        }
        var deemedHeld = headIfBounded(deemedSold.get(held), through);
        var atCostHeld = headIfBounded(atCost.get(held), through);
        var days = new TreeSet<LocalDate>();
        if (divHeld != null) {
            days.addAll(divHeld.keySet());
        }
        if (soldHeld != null) {
            days.addAll(soldHeld.keySet());
        }
        if (boughtHeld != null) {
            days.addAll(boughtHeld.keySet());
        }
        if (!values.isEmpty()) {
            days.addAll(values.keySet());
        }
        if (deemedHeld != null) {
            days.addAll(deemedHeld.keySet());
        }
        if (atCostHeld != null) {
            days.addAll(atCostHeld.keySet());
        }
        var replayed = new ArrayList<DividendsReplay.Day>(days.size());
        for (LocalDate day : days) {
            var earlier = values.lowerEntry(day);
            var atDay = values.floorEntry(day);
            Money givenAtCost = Money.ZERO;
            if (atCostHeld != null) {
                var byOwner = atCostHeld.get(day);
                if (byOwner != null) {
                    for (var pos : byOwner.values()) {
                        givenAtCost = givenAtCost.plus(pos.value());
                    }
                }
            }
            replayed.add(DividendsReplay.Day.builder()
                    .day(day)
                    .heldBefore(earlier != null && earlier.getValue().isPositive() ? earlier.getKey() : null)
                    .dividends(divHeld == null ? Money.ZERO : divHeld.getOrDefault(day, Money.ZERO))
                    .designated(desigHeld == null ? Money.ZERO : desigHeld.getOrDefault(day, Money.ZERO))
                    .sold(soldHeld == null ? Money.ZERO : soldHeld.getOrDefault(day, Money.ZERO))
                    .givenAtCost(givenAtCost)
                    .bought(boughtHeld == null ? Money.ZERO : boughtHeld.getOrDefault(day, Money.ZERO))
                    .deemed(deemedHeld == null ? null : deemedHeld.get(day))
                    .heldAfter(atDay == null ? Money.ZERO : atDay.getValue())
                    .build());
        }
        return replayed;
    }

    private static <V> @Nullable NavigableMap<LocalDate, V> headIfBounded(
            @Nullable NavigableMap<LocalDate, V> map, @Nullable LocalDate through) {
        return map == null || through == null ? map : map.headMap(through, true);
    }

    /** What earlier years left of {@code held}, else what its investments say was received before the plan. */
    private @Nullable SortedMap<LocalDate, Lot> carriedIn(Held held) {
        var earlier = carried.containsKey(held) || carriedFrom == null ? carried.get(held) : carriedFrom.apply(held);
        if (earlier != null) {
            return earlier;
        }
        var before = receivedBefore.get(held);
        return before == null ? null : before.lots();
    }

    /** Where {@link #dividendsTaken} resumes a replay of the same days from (a run's, {@code TradeRecord}'s). */
    void dividendsReplayCache(DividendsReplay.Checkpoints cache) {
        dividendsReplayCache = cache;
    }

    /**
     * What its investments say was received before the plan on each property of an account the trades open with on
     * {@code date} (s. 112(3)): a lot per investment, on the day its shares were acquired (no later than {@code date}),
     * by its part of the property's value. Kept only where an investment gives any of it.
     */
    private void receivedBefore(AccountId account, Portfolio portfolio, LocalDate date) {
        var investments = portfolio.investments();
        var byHeld = new LinkedHashMap<Held, List<Integer>>();
        for (int i = 0; i < investments.size(); i++) {
            if (portfolio.isCashAt(i)) {
                continue;
            }
            byHeld.computeIfAbsent(Held.of(account, investments.get(i)), _ -> new ArrayList<>())
                    .add(i);
        }
        byHeld.forEach((held, indexes) -> {
            boolean given = indexes.stream().map(investments::get).anyMatch(PropertyTrades::receivedBefore);
            Money value = Money.sum(indexes.stream().map(portfolio::valueAt).toList());
            if (!given || !value.isPositive()) {
                return;
            }
            var lots = new TreeMap<LocalDate, Lot>();
            for (int i : indexes) {
                var investment = investments.get(i);
                LocalDate acquired = investment
                        .findOwnedSince()
                        .filter(since -> since.isBefore(date))
                        .orElse(date);
                var lot = Lot.builder()
                        .part(portfolio.valueAt(i).toWorking().ratioTo(value))
                        .taxable(investment
                                .findTaxableDividendsReceivedBefore()
                                .orElse(Money.ZERO)
                                .toWorking())
                        .capital(investment
                                .findCapitalDividendsReceivedBefore()
                                .orElse(Money.ZERO)
                                .toWorking())
                        .designated(investment
                                .findDesignatedToCorporationsPartnershipsOrTrustsBefore()
                                .orElse(Money.ZERO)
                                .toWorking())
                        .deemedGain(investment
                                .findDeemedDispositionGain()
                                .map(Money::toWorking)
                                .orElse(null))
                        .build();
                lots.merge(acquired, lot, Lot::plus);
            }
            receivedBefore.merge(
                    held, ReceivedBefore.builder().opened(date).lots(lots).build(), PropertyTrades::earlierOpened);
            propertyTrades.merge(propertyOf(held), 1, Integer::sum);
        });
    }

    private static boolean receivedBefore(Investment investment) {
        return investment.findOwnedSince().isPresent()
                || investment.findTaxableDividendsReceivedBefore().isPresent()
                || investment.findCapitalDividendsReceivedBefore().isPresent()
                || investment
                        .findDesignatedToCorporationsPartnershipsOrTrustsBefore()
                        .isPresent()
                || investment.findDeemedDispositionGain().isPresent();
    }

    private static ReceivedBefore earlierOpened(ReceivedBefore a, ReceivedBefore b) {
        return b.opened().isBefore(a.opened()) ? b : a;
    }

    /**
     * The taxable dividends holding {@code index} paid in the growth that ended on {@code date}, on its property (a
     * switched part's on the fund switched into, by its share of the units).
     */
    private void dividendsPaid(AccountId account, Portfolio portfolio, int index, LocalDate date) {
        Money paid = portfolio.taxableDividendsAt(index);
        if (!paid.isPositive()) {
            return;
        }
        var investment = portfolio.investments().get(index);
        Money switched = paid.times(portfolio.switchedAt(index)).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money eligible = portfolio.eligibleDividendsAt(index);
        Money eligibleSwitched =
                eligible.times(portfolio.switchedAt(index)).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        if (switched.isPositive()) {
            byDay(dividends, Held.switchedOf(account, investment), date, switched);
        }
        if (eligibleSwitched.isPositive()) {
            byDay(eligibleDividends, Held.switchedOf(account, investment), date, eligibleSwitched);
        }
        if (paid.minus(switched).isPositive()) {
            byDay(dividends, Held.of(account, investment), date, paid.minus(switched));
        }
        if (eligible.minus(eligibleSwitched).isPositive()) {
            byDay(eligibleDividends, Held.of(account, investment), date, eligible.minus(eligibleSwitched));
        }
    }

    /**
     * A trust's s. 104(4) day: each property of {@code account} deemed disposed of at the end of {@code day}, its cost
     * amount and value then, the dividends received on it by the day its shares were acquired (its capital dividends,
     * its taxable dividends kept or designated to individuals, and those designated to a corporation), with the facts
     * s. 112(3.31), (3.32) and (3.2)(a)(ii)(C) ask of them (its listed holdings' dividends none under s. 84(3)), which
     * the T3 applies; and the gain on shares acquired because of s. 104(4) at an earlier day. The property's shares
     * taken together, as a sale's are (a convention, docs/model/trusts.md).
     */
    public List<DeemedProperty> trustDeemed(AccountId account, LocalDate day) {
        var properties = new ArrayList<DeemedProperty>();
        deemedSold.forEach((held, days) -> {
            var position = days.get(day);
            if (!held.account().equals(account) || position == null) {
                return;
            }
            boolean share = types().getOrDefault(held, CapitalPropertyRequest.Property.Type.SHARE)
                    == CapitalPropertyRequest.Property.Type.SHARE;
            var taken = share ? dividendsTaken(held).deemed().get(day) : null;
            var received = new ArrayList<DividendsOn>();
            @Nullable Money gain = null;
            for (var onShares : taken == null ? List.<OnShares>of() : taken) {
                received.add(DividendsOn.builder()
                        .ownedSince(onShares.ownedSince())
                        .capitalDividends(cents(onShares.capital()))
                        .taxableDividends(cents(onShares.taxable()))
                        .designatedToCorporations(cents(onShares.designated()))
                        .build());
                if (onShares.deemedGain() != null) {
                    gain = (gain == null ? Money.ZERO : gain).plus(cents(onShares.deemedGain()));
                }
            }
            properties.add(DeemedProperty.builder()
                    .security(held.security() != null ? held.security() : "holding " + held.holding())
                    .costBase(position.costBase())
                    .value(position.value())
                    .received(received)
                    .fivePercentOrLessOfEachClassOwned(!moreThanFivePercent(held))
                    .lessThanFivePercentOfEachClassOwned(lessThanFivePercent(held))
                    .deemedDispositionGain(gain)
                    .build());
        });
        return properties;
    }

    private static Money cents(WorkingMoney amount) {
        return amount.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * A property a trust's s. 104(4) day disposes of, as its T3 takes it: its cost amount and value, and the dividends
     * on it with the facts s. 112(3.2) or (3.3) asks (trustDeemed).
     *
     * @param received the dividends on its shares, by the day they were acquired
     * @param fivePercentOrLessOfEachClassOwned s. 112(3.31)(a), (3.32)(a): the trust (with its corporate beneficiaries
     *     and their persons) owned 5% or less of each class of the issuer
     * @param lessThanFivePercentOfEachClassOwned s. 112(3.2)(a)(ii)(C)(II): less than 5%
     * @param deemedDispositionGain (3.3)(a)(iii)(B)'s gain on shares acquired at an earlier s. 104(4) day; null, (3.2)
     */
    @Builder
    public record DeemedProperty(
            String security,
            Money costBase,
            Money value,
            List<DividendsOn> received,
            boolean fivePercentOrLessOfEachClassOwned,
            boolean lessThanFivePercentOfEachClassOwned,
            @Nullable Money deemedDispositionGain) {
        public DeemedProperty {
            requireNonNull(security);
            requireNonNull(costBase);
            requireNonNull(value);
            received = List.copyOf(received);
        }
    }

    /**
     * The dividends received on a property's shares acquired on {@code ownedSince}, at the cent.
     *
     * @param taxableDividends those kept or designated to individuals (s. 112(3.2)(a)(ii)(A), (B))
     * @param designatedToCorporations those designated to a corporation, partnership or trust (s. 112(3.2)(b)(i))
     */
    @Builder
    public record DividendsOn(
            LocalDate ownedSince, Money capitalDividends, Money taxableDividends, Money designatedToCorporations) {
        public DividendsOn {
            requireNonNull(ownedSince);
            requireNonNull(capitalDividends);
            requireNonNull(taxableDividends);
            requireNonNull(designatedToCorporations);
        }

        public boolean received() {
            return capitalDividends.isPositive()
                    || taxableDividends.isPositive()
                    || designatedToCorporations.isPositive();
        }
    }

    /**
     * A trust's year: of the taxable dividends its account's holdings paid in {@code year}, the part it designated
     * under s. 104(19) to a corporation, partnership or trust, each type its own: {@code eligibleShare} of the eligible
     * dividends, {@code nonEligibleShare} of the others (s. 104(19) designates a portion of each dividend, which keeps
     * its type; the return designates an amount of each type, so each dividend takes its type's share, a convention),
     * at the cent. Replaces what was given for the year.
     */
    public void designatedToCorporations(AccountId account, Year year, Ratio eligibleShare, Ratio nonEligibleShare) {
        for (var e : dividends.entrySet()) {
            var held = e.getKey();
            if (!held.account().equals(account)) {
                continue;
            }
            boolean heldChanged = false;
            var designated = mutableDays(designatedDividends, held);
            for (var paid : e.getValue().entrySet()) {
                if (!Year.from(paid.getKey()).equals(year)) {
                    continue;
                }
                Money eligible = eligibleDividends
                        .getOrDefault(held, emptyNavigableMap())
                        .getOrDefault(paid.getKey(), Money.ZERO);
                Money part = eligible.times(eligibleShare)
                        .plus(paid.getValue().minus(eligible).times(nonEligibleShare));
                Money was = part.isZero() ? designated.remove(paid.getKey()) : designated.put(paid.getKey(), part);
                heldChanged |= !part.minus(was == null ? Money.ZERO : was).isZero();
            }
            if (designated.isEmpty()) {
                designatedDividends.remove(held);
            }
            // A change to what a disposition took: the year's answers are asked again.
            if (heldChanged) {
                traded(held);
            }
        }
    }

    private void typed(AccountId account, Portfolio portfolio) {
        var investments = portfolio.investments();
        for (int i = 0; i < investments.size(); i++) {
            var investment = investments.get(i);
            if (investment.isCash()) {
                continue;
            }
            boolean switched = portfolio.switchedAt(i).isPositive();
            if (investment.isExactlyFivePercentOfAClassOwned()) {
                exactlyFivePercent.add(Held.of(account, investment));
            }
            if (investment.isMoreThanFivePercentOfAClassOwned()) {
                moreThanFivePercent.add(Held.of(account, investment));
            }
            investment.findType().flatMap(Investment.Type::findCapitalProperty).ifPresent(type -> {
                types.putIfAbsent(Held.of(account, investment), type);
                if (switched) {
                    types.putIfAbsent(Held.switchedOf(account, investment), type);
                }
            });
        }
    }

    Map<Held, CapitalPropertyRequest.Property.Type> types() {
        return unmodifiableMap(types);
    }

    private void held(Held held, LocalDate date, Money value) {
        mutableDays(positions, held).put(date, value);
        traded(held);
    }

    /**
     * A sale as its trade confirmation shows it: its proceeds and the cost base of what it sold, each at the cent (the
     * holding keeps the rest of its cost base exact). Returns its gain, a loss negative: their difference.
     */
    private Money sale(Held held, LocalDate date, Money proceeds, Money cost) {
        var property = propertyOf(held);
        var before = pool.get(property);
        if (before != null) {
            poolSales
                    .computeIfAbsent(property, _ -> new ArrayList<>())
                    .add(PoolSale.builder()
                            .held(held)
                            .date(date)
                            .pool(before.max(proceeds))
                            .sold(proceeds)
                            .build());
            pooled(held, proceeds.negate());
        }
        Money atTheCent = proceeds;
        Money costAtTheCent = cost;
        byDay(sold, held, date, atTheCent);
        byDay(costSold, held, date, costAtTheCent);
        return atTheCent.minus(costAtTheCent);
    }

    private void byDay(Map<Held, NavigableMap<LocalDate, Money>> totals, Held held, LocalDate date, Money amount) {
        mutableDays(totals, held).merge(date, amount, Money::plus);
        traded(held);
    }

    private void traded(Held held) {
        trades++;
        propertyTrades.merge(propertyOf(held), 1, Integer::sum);
    }

    private Set<AccountId> sellersOf(Held held) {
        if (losses.isEmpty()) {
            return Set.of();
        }
        var sellers = new HashSet<AccountId>();
        losses.keySet().stream().filter(held::sameProperty).forEach(h -> sellers.add(h.account()));
        return sellers;
    }

    /** Inputs to {@link #denied(DeniedInputs)}. */
    @Builder(toBuilder = true)
    record DeniedInputs(
            LocalDate first,
            LocalDate last,
            Affiliation affiliation,

            @SharedMutable("transient read-once parameter record")
            Set<AccountId> own,

            @SharedMutable("transient read-once parameter record")
            Map<CorporationId, TradeRecord.WindingUp> windingUps,

            RequestCache<CapitalPropertyRequest, CapitalPropertyResponse> capitalPropertyCache,
            int superficialLossPeriodDays) {

        DeniedInputs {
            requireNonNull(first);
            requireNonNull(last);
            requireNonNull(affiliation);
            requireNonNull(own);
            requireNonNull(windingUps);
            requireNonNull(capitalPropertyCache);
        }
    }

    /**
     * The losses on sales from {@code first} to {@code last}, a year's days, from {@code own} accounts the calculator
     * denies or suspends (a person's, a corporation's), as far as its trades go, and what a person's superficial loss
     * adds to the cost base of each property that replaced it (nothing where a registered plan bought it, which the
     * booking leaves out).
     */
    Denied denied(DeniedInputs inputs) {
        LocalDate first = inputs.first();
        LocalDate last = inputs.last();
        Affiliation affiliation = inputs.affiliation();
        Set<AccountId> own = inputs.own();
        Map<CorporationId, TradeRecord.WindingUp> windingUps = inputs.windingUps();
        RequestCache<CapitalPropertyRequest, CapitalPropertyResponse> capitalPropertyCache =
                inputs.capitalPropertyCache();
        int superficialLossPeriodDays = inputs.superficialLossPeriodDays();
        // Only the trades its sales need: from superficialLossPeriodDays before the year's first day (its first
        // sales' substitutes), the holdings then; the year before's losses were worked out by its own request.
        // Only dispositions and cost additions are read here (realizations of suspended losses are worked out by
        // TradeRecord.realized), so set thirtyDayPeriodsEndingBy before the earliest disposition to skip them.
        var request = new CapitalPropertyRequests(
                this,
                affiliation,
                windingUps,
                CapitalPropertyRequests.Opening.builder()
                        .through(first.minusDays(1))
                        .losses(List.of())
                        .build(),
                List.of(),
                List.of(),
                false,
                first.minusDays(superficialLossPeriodDays + 1L),
                superficialLossPeriodDays);
        var response = capitalPropertyCache.answer(request.request());
        var deniedLosses = new LinkedHashMap<AccountOwner, Money>();
        var deniedBondLosses = new LinkedHashMap<AccountOwner, Money>();
        var toCostBase = new LinkedHashMap<Held, SortedMap<LocalDate, Money>>();
        var toCostBaseByOwner = new LinkedHashMap<HeldByOwner, SortedMap<LocalDate, Money>>();
        var suspended = new ArrayList<Suspended>();
        var byDay = new TreeMap<LocalDate, Money>();
        Money lessDividendsReceived = Money.ZERO;
        var lessDividendsReceivedOn = new TreeMap<LocalDate, Money>();
        var lessDividendsReceivedDeemed = new TreeMap<LocalDate, Money>();
        for (var d : response.dispositions()) {
            Money held = d.superficialLoss().plus(d.suspendedLoss());
            AccountId account = request.account(d.accountId());
            if (d.date().isBefore(first) || d.date().isAfter(last) || !own.contains(account)) {
                continue;
            }
            // The loss is the disposer's (s. 54, 40(2)(g)(i), 112(3)): a part taken at a death is the taker's.
            PartyId owner = d.ownerId();
            var heldProp = request.held(account, d.security());
            var accountOwner =
                    AccountOwner.builder().account(account).owner(owner).build();
            // s. 112(3): what the dividends took off the loss is no loss either, for the CDA as for the return; a
            // person's books the loss whole, so it comes back with their denied losses.
            if (d.lessDividendsReceived().isPositive()) {
                byDay.merge(d.date(), d.lessDividendsReceived(), Money::plus);
                lessDividendsReceived = lessDividendsReceived.plus(d.lessDividendsReceived());
                // A sale's apart from a deemed disposition's (s. 70(5), 104(4)), whose loss is its return's own.
                boolean deemed =
                        deemedSold.getOrDefault(heldProp, emptyNavigableMap()).containsKey(d.date());
                (deemed ? lessDividendsReceivedDeemed : lessDividendsReceivedOn)
                        .merge(d.date(), d.lessDividendsReceived(), Money::plus);
                if (owner.findPerson().isPresent()) {
                    deniedLosses.merge(accountOwner, d.lessDividendsReceived(), Money::plus);
                }
            }
            if (!held.isPositive()) {
                continue;
            }
            deniedLosses.merge(accountOwner, held, Money::plus);
            if (isBond(heldProp)) {
                deniedBondLosses.merge(accountOwner, held, Money::plus);
            }
            byDay.merge(d.date(), held, Money::plus);
            if (d.suspendedLoss().isPositive()) {
                suspended.add(Suspended.builder()
                        .held(heldProp)
                        .day(d.date())
                        .loss(d.suspendedLoss())
                        .build());
            }
        }
        for (var a : response.costAdditions()) {
            if (!a.disposedOn().isBefore(first)
                    && !a.disposedOn().isAfter(last)
                    && own.contains(request.account(a.disposedFrom()))) {
                var targetHeld = request.held(request.account(a.accountId()), a.security());
                toCostBase.computeIfAbsent(targetHeld, _ -> new TreeMap<>()).merge(a.date(), a.amount(), Money::plus);
                toCostBaseByOwner
                        .computeIfAbsent(
                                HeldByOwner.builder()
                                        .held(targetHeld)
                                        .owner(a.ownerId())
                                        .build(),
                                _ -> new TreeMap<>())
                        .merge(a.date(), a.amount(), Money::plus);
            }
        }
        return Denied.builder()
                .losses(deniedLosses)
                .bondLosses(deniedBondLosses)
                .toCostBaseOn(toCostBase)
                .toCostBaseByOwnerOn(toCostBaseByOwner)
                .suspended(suspended)
                .byDay(byDay)
                .lessDividendsReceived(lessDividendsReceived)
                .lessDividendsReceivedOn(lessDividendsReceivedOn)
                .lessDividendsReceivedDeemed(lessDividendsReceivedDeemed)
                .realized(List.of())
                .build();
    }

    private boolean isBond(Held held) {
        var type = types.get(held);
        if (type != null) {
            return type == CapitalPropertyRequest.Property.Type.BOND;
        }
        if (held.security() != null) {
            for (var entry : types.entrySet()) {
                if (held.security().equals(entry.getKey().security())) {
                    return entry.getValue() == CapitalPropertyRequest.Property.Type.BOND;
                }
            }
        }
        return false;
    }

    /** A part of a suspended loss realized on its day (s. 40(3.4)(b)), the loss's sale on {@code sold}. */
    @Builder(toBuilder = true)
    public record RealizedPart(LocalDate sold, LocalDate day, Money loss) {

        public RealizedPart {
            requireNonNull(sold);
            requireNonNull(day);
            requireNonNull(loss);
        }
    }

    /**
     * A corporation's loss on a sale, deemed nil because it or a person affiliated with it bought the property within
     * 30 days and still owned it then (s. 40(3.3), (3.4)(a)).
     */
    @Builder(toBuilder = true)
    public record Suspended(Held held, LocalDate day, Money loss) {

        public Suspended {
            requireNonNull(held);
            requireNonNull(day);
            requireNonNull(loss);
        }
    }

    Set<PartyId> seller(Suspended loss) {
        return holders.getOrDefault(loss.held().account(), Set.of());
    }

    /**
     * Who holds a suspended loss over a stretch of time: the seller from the sale, or the parent its winding-up under
     * s. 88(1) passed the loss to from that day (88(1)(e.2), 87(2)(g.3)).
     *
     * @param from      the first day a 30-day period can begin for it
     * @param until     the day it stops holding the loss (its own winding-up under s. 88(1)); none: {@code MAX}
     */
    @Builder(toBuilder = true)
    record Transferor(Set<PartyId> parties, LocalDate from, LocalDate until) {

        Transferor {
            parties = Set.copyOf(parties);
            requireNonNull(from);
            requireNonNull(until);
        }
    }

    /** Inputs to {@link #realizations(RealizationsInputs)}. */
    @Builder(toBuilder = true)
    record RealizationsInputs(
            Affiliation affiliation,

            @SharedMutable("transient read-once parameter record")
            Map<CorporationId, TradeRecord.WindingUp> windingUps,

            RequestCache<CapitalPropertyRequest, CapitalPropertyResponse> capitalPropertyCache,
            CapitalPropertyRequests.@Nullable Opening opening,

            @SharedMutable("transient read-once parameter record")
            List<LocalDate> statesOn,

            @SharedMutable("transient read-once parameter record")
            List<LocalDate> ownersOn,

            LocalDate endingBy,
            int superficialLossPeriodDays) {

        RealizationsInputs {
            requireNonNull(affiliation);
            requireNonNull(windingUps);
            requireNonNull(capitalPropertyCache);
            requireNonNull(statesOn);
            requireNonNull(ownersOn);
            requireNonNull(endingBy);
        }
    }

    /**
     * The calculator's response to these trades, once for every suspended loss of the property it's asked of: from an
     * earlier one's opening, each loss's state on each of {@code statesOn} and its affiliated owners on those and each
     * of {@code ownersOn}, the trades known to {@code endingBy}.
     */
    Realizations realizations(RealizationsInputs inputs) {
        var request = new CapitalPropertyRequests(
                this,
                inputs.affiliation(),
                inputs.windingUps(),
                inputs.opening(),
                inputs.statesOn(),
                inputs.ownersOn(),
                false,
                inputs.endingBy(),
                inputs.superficialLossPeriodDays());
        var asked = request.request();
        // No trade since the opening and no loss carried in: no suspended loss to give.
        boolean nothing =
                asked.getTrades().isEmpty() && asked.getSuspendedLosses().isEmpty();
        return Realizations.builder()
                .request(request)
                .endingBy(inputs.endingBy())
                .superficialLossPeriodDays(inputs.superficialLossPeriodDays())
                .windingUps(inputs.windingUps())
                .losses(
                        nothing
                                ? List.of()
                                : inputs.capitalPropertyCache().answer(asked).suspendedLosses())
                .build();
    }

    /** A part of a suspended loss realized on its day (s. 40(3.4)(b)). */
    @Builder(toBuilder = true)
    record Realized(LocalDate day, Money loss) {

        Realized {
            requireNonNull(day);
            requireNonNull(loss);
        }
    }

    /**
     * @param losses     the calculator's suspended losses of the property, in its order: those the request carried in
     *                   first
     * @param endingBy   the last day the trades were known to: a 30-day period ending after it is not yet tested
     * @param byDisposal those losses by their disposition, in that order: made from them, whatever is given
     */
    @Builder(toBuilder = true)
    record Realizations(
            CapitalPropertyRequests request,
            LocalDate endingBy,
            int superficialLossPeriodDays,
            Map<CorporationId, TradeRecord.WindingUp> windingUps,
            List<CapitalPropertyResponse.SuspendedLoss> losses,
            Map<Disposal, List<CapitalPropertyResponse.SuspendedLoss>> byDisposal) {

        Realizations {
            requireNonNull(request);
            requireNonNull(endingBy);
            windingUps = Map.copyOf(windingUps);
            losses = List.copyOf(losses);
            var index = new HashMap<Disposal, List<CapitalPropertyResponse.SuspendedLoss>>();
            for (var s : losses) {
                index.computeIfAbsent(
                                Disposal.builder()
                                        .transferor(s.transferorId())
                                        .day(s.disposedOn())
                                        .security(s.security())
                                        .build(),
                                _ -> new ArrayList<>())
                        .add(s);
            }
            byDisposal = Map.copyOf(index);
        }

        /**
         * A suspended loss's disposition: its transferor (the parent its s. 88(1) windings-up pass it to, as the
         * calculator gives it), the day and the security.
         */
        @Builder(toBuilder = true)
        record Disposal(PartyId transferor, LocalDate day, String security) {
            Disposal {
                requireNonNull(transferor);
                requireNonNull(day);
                requireNonNull(security);
            }
        }

        /** Who holds a seller's suspended losses once every s. 88(1) winding-up has passed them on. */
        private PartyId holderAfterWindingsUp(PartyId seller) {
            PartyId holder = seller;
            for (var corporation = holder.findCorporation(); corporation.isPresent(); ) {
                var into =
                        Optional.ofNullable(windingUps.get(corporation.get())).flatMap(TradeRecord.WindingUp::findInto);
                if (into.isEmpty()) {
                    break;
                }
                holder = into.get();
                corporation = holder.findCorporation();
            }
            return holder;
        }

        /**
         * Whether the calculator realized each of the property's suspended losses whole, each part on a day whose
         * 30-day period the trades known reach: no later trade can move them.
         */
        boolean settled() {
            LocalDate tested = endingBy.minusDays(superficialLossPeriodDays - 1L);
            return losses.stream()
                    .allMatch(l -> !l.loss()
                                    .minus(Money.sum(l.realizations().stream()
                                            .map(CapitalPropertyResponse.Realization::loss)
                                            .toList()))
                                    .isPositive()
                            && l.realizations().stream().noneMatch(r -> r.date().isAfter(tested)));
        }

        /** A suspended loss's state at the end of a day, while some of it is unrealized. */
        Optional<CapitalPropertyRequest.SuspendedLoss> stateOn(Suspended loss, LocalDate day) {
            return answer(loss).stream()
                    .flatMap(l -> l.states().stream())
                    .filter(s -> s.findUnrealized()
                            .filter(u -> u.getThrough().equals(day))
                            .isPresent())
                    .findFirst();
        }

        /**
         * What the calculator leaves of a suspended loss at the end of a day it gives its affiliated owners on, its
         * parts realized by then taken off (nil once realized whole).
         */
        Money unrealizedOn(Suspended loss, LocalDate day) {
            return answer(loss).stream()
                    .flatMap(l -> l.affiliatedOwners().stream())
                    .filter(o -> o.through().equals(day))
                    .map(CapitalPropertyResponse.SuspendedLoss.AffiliatedOwners::unrealized)
                    .findFirst()
                    .orElse(Money.ZERO);
        }

        /** A suspended loss's property type as the calculator classes it: the part of Schedule 6 its loss is on. */
        CapitalPropertyRequest.Property.Type typeOf(Suspended loss) {
            return answer(loss).orElseThrow().type();
        }

        /** The parts of a suspended loss the calculator realizes while this transferor holds it. */
        List<Realized> of(Suspended loss, Transferor transferor) {
            return answer(loss).map(CapitalPropertyResponse.SuspendedLoss::realizations).orElse(List.of()).stream()
                    .filter(r -> transferor.parties().contains(r.transferorId()))
                    .filter(r ->
                            !r.date().isBefore(transferor.from()) && r.date().isBefore(transferor.until()))
                    .map(r -> Realized.builder().day(r.date()).loss(r.loss()).build())
                    .toList();
        }

        private Optional<CapitalPropertyResponse.SuspendedLoss> answer(Suspended loss) {
            var disposal = Disposal.builder()
                    .transferor(
                            holderAfterWindingsUp(request.ownerOf(loss.held().account())))
                    .day(loss.day())
                    .security(request.security(loss.held()))
                    .build();
            return byDisposal.getOrDefault(disposal, List.of()).stream()
                    .min(comparing(s -> s.loss().minus(loss.loss()).abs()));
        }

        /**
         * The persons affiliated with the transferor, other than {@code seller}, who would keep a 30-day period
         * beginning just after {@code date} from realizing the loss (s. 40(3.4)(b)(i)), as the calculator has them.
         */
        Set<PartyId> heldBy(Suspended loss, Set<PartyId> seller, LocalDate date) {
            var held = new HashSet<PartyId>();
            answer(loss).stream()
                    .flatMap(l -> l.affiliatedOwners().stream())
                    .filter(o -> o.through().equals(date))
                    .flatMap(o -> o.ownerIds().stream())
                    .filter(h -> !seller.contains(h))
                    .forEach(held::add);
            return held;
        }
    }

    Map<Held, NavigableMap<LocalDate, Money>> bought() {
        return unmodifiableMap(bought);
    }

    Map<Held, NavigableMap<LocalDate, Money>> deemedGains() {
        return unmodifiableMap(deemedGains);
    }

    Map<Held, NavigableMap<LocalDate, Money>> sold() {
        return unmodifiableMap(sold);
    }

    Map<Held, NavigableMap<LocalDate, Money>> costSold() {
        return unmodifiableMap(costSold);
    }

    Map<Held, NavigableMap<LocalDate, Position>> deemedSold() {
        return unmodifiableMap(deemedSold);
    }

    Map<Held, NavigableMap<LocalDate, Money>> positions() {
        return unmodifiableMap(positions);
    }

    Map<AccountId, Map<PartyId, Rate>> shares() {
        return unmodifiableMap(shares);
    }

    Set<AccountId> untaxed() {
        return Collections.unmodifiableSet(untaxed);
    }
}
