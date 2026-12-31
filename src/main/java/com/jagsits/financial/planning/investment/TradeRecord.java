package com.jagsits.financial.planning.investment;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableSortedMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.capital.CapitalPropertyResponse;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.common.RequestCache;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Every owner's trades of each property through a projection, for the superficial loss rule across owners (ITA s. 54,
 * s. 251.1(1)): the household's and each corporation's, a year at a time as each publishes them (a corporation's year
 * run again replaces its last), and each trust's, as the last trust round left them (its T3s are worked once a run is
 * done). A loss is matched against every owner's trades known when it's asked, the year before and after its own
 * included; what a denied loss adds to the cost base of a property another owner bought waits here, by its day, until
 * that owner's year takes it, a trust's by the year it starts in, for its next round.
 */
@RequiredArgsConstructor
public final class TradeRecord implements TradeQueries {

    private final Affiliation affiliation;
    private final Map<CorporationId, WindingUp> windingUp;
    private final RequestCache<CapitalPropertyRequest, CapitalPropertyResponse> capitalPropertyCache;
    private final int superficialLossPeriodDays;

    @Override
    public int superficialLossPeriodDays() {
        return superficialLossPeriodDays;
    }

    private final Map<Segment, PropertyTrades> published = new LinkedHashMap<>();
    /**
     * Cost base to add to a property another owner bought, by the day it's added on, until that owner takes it.
     */
    private final Map<PropertyTrades.Held, TreeMap<LocalDate, Money>> waiting = new LinkedHashMap<>();
    /** The trusts' accounts, as their published trades hold them. */
    private final Set<AccountId> trustAccounts = new HashSet<>();
    /** Cost base to add to a property a trust bought, by the day it's added on. */
    private final Map<LocalDate, Map<PropertyTrades.Held, Money>> toTrusts = new TreeMap<>();
    /**
     * What each owner's return for a year denied, as it was filed (or last reworked).
     */
    private final Map<Segment, PropertyTrades.Denied> used = new LinkedHashMap<>();
    /**
     * Each corporation's gains and losses beside Schedule 6 its return for a year took, as filed (or last reworked).
     */
    private final Map<Segment, Money> filedSchedule6 = new HashMap<>();

    private final Map<Segment, CapitalPropertyResponse.Schedule6> filedSchedule6Lines = new HashMap<>();
    /**
     * What an addition to a cost base found once a corporation's year was filed moved into its sales' cost bases that
     * year (s. 53(1)(f)), by day, until its return is reworked with it.
     */
    private final Map<Segment, SortedMap<LocalDate, Money>> costMoved = new HashMap<>();
    /**
     * What such an addition left in what the corporation still held at that year's end, by holding: its cost base then
     * as the law has it, which its year's row shows.
     */
    private final Map<Segment, Map<PropertyTrades.Held, Money>> costLeftAtEnd = new HashMap<>();
    /** What such additions moved into the year's sales' cost bases, by the account sold from: its gains less by it. */
    private final Map<Segment, Map<AccountId, Money>> costIntoSales = new HashMap<>();
    /**
     * What each corporation's year left suspended at its end, as its denied losses were last asked.
     */
    private final Map<Segment, List<SuspendedLoss>> stillSuspended = new HashMap<>();
    /**
     * Each corporation's or trust's losses of earlier years still suspended at its year's start, their states then as
     * the calculator gives them, as its denied losses were last asked: the opening of its year's request.
     */
    private final Map<Segment, List<CapitalPropertyRequest.SuspendedLoss>> openings = new HashMap<>();
    /**
     * Those of a s. 88(1) subsidiary's closing year, which its winding-up passes to its parent.
     */
    private final Map<CorporationId, List<Pending>> passing = new HashMap<>();

    private final Map<CorporationId, List<SuspendedLoss>> passedOn = new HashMap<>();
    /**
     * Each segment's last denied answer, until anything is published: in between the trades only grow, so its count of
     * them says whether any came.
     */
    private final Map<Segment, Cached> deniedCache = new HashMap<>();
    /** Each segment's last schedules asked, until anything is published or its trades grow. */
    private final Map<Segment, SchedulesCached> schedulesCache = new HashMap<>();
    /** Indexed view of {@link #published} values for fast iteration in {@link #denied}. */
    private final List<PropertyTrades> publishedList = new ArrayList<>();
    /** Each corporation's or trust's last realized answer, until anything published, filed or passed on changes. */
    private final Map<Segment, RealizedCached> realizedCache = new HashMap<>();
    /**
     * Prior-year suspended losses already fully realized before a date whose 30-day window has closed, mapped to the
     * last day ({@link Checkpoint#readTo}) whose trades could affect that realization.
     */
    private final Map<PropertyTrades.Suspended, LocalDate> settledRealizedCache = new HashMap<>();
    /**
     * The calculator's last answer for each property's suspended losses by the day it gave their states, and its
     * trades.
     */
    private final Map<PropertyTrades.Held, Map<StatesOn, Asked>> askedCache = new HashMap<>();
    /** Merged published trades per property, updated incrementally as new segments are published. */
    private final Map<PropertyTrades.Held, PropertyTrades> publishedByProperty = new HashMap<>();
    /**
     * Where each property's suspended losses were last worked out to, by the day: the latest few, so that a year asked
     * again once the next is published (its rework) starts from the one before its opening.
     */
    private static final int CHECKPOINTS_KEPT = 3;

    private final Map<PropertyTrades.Held, NavigableMap<LocalDate, Checkpoint>> checkpointCache = new HashMap<>();

    /** Latest end date among all published segments, maintained incrementally in {@link #publish}. */
    private LocalDate maxPublishedEnd = LocalDate.MIN;

    /** Each published year's trades, for the lots each year leaves held (s. 112(3)). */
    private final NavigableMap<Year, Map<Segment, PropertyTrades>> publishedByYear = new TreeMap<>();
    /** Monotonic counter bumped whenever {@link #published} segments are added, replaced, or restored. */
    private int publishedVersion;
    /** Per-year version bumped only when {@link #publishedByYear} segments change, using {@link #publishedVersion}. */
    private final Map<Year, Integer> yearLotsVersion = new HashMap<>();

    private void bumpLotsVersion(Year year) {
        yearLotsVersion.put(year, publishedVersion);
    }

    private int maxLotsVersionThrough(Year year) {
        int max = 0;
        for (var entry : yearLotsVersion.entrySet()) {
            if (!entry.getKey().isAfter(year) && entry.getValue() > max) {
                max = entry.getValue();
            }
        }
        return max;
    }

    /** Current published-segments version, for invalidating cross-day quote caches. */
    @Override
    public int publishedVersion() {
        return publishedVersion;
    }

    /** The lots of each property each year's trades left held, by year, while its sources and opening are the same. */
    private final Map<PropertyTrades.Held, Map<Year, LotsLeft>> lotsLeftCache = new HashMap<>();
    /** Cached dividend lots of published trades at a checkpoint {@code cut} date, cleared when {@link #published} changes. */
    private final Map<PropertyTrades.Held, Map<LocalDate, Optional<SortedMap<LocalDate, PropertyTrades.Lot>>>>
            lotsAtCutCache = new HashMap<>();
    /** The lots of s. 112(3)'s replays at each year's end, by the days replayed (DividendsReplay). */
    private final DividendsReplay.Checkpoints dividendsReplayCache = new DividendsReplay.Checkpoints();

    /**
     * A corporation's closing: its suspended losses are realized as its winding-up begins (s. 40(3.4)(b)(v)(B)), but
     * for a winding-up into a parent (s. 88(1)), which passes to the parent those losses still suspended at its end
     * (s. 88(1)(e.2), 87(2)(g.3)). Holds the facts the capital property calculator takes and asks it for the parent.
     */
    @Builder(toBuilder = true)
    public record WindingUp(CapitalPropertyRequest.WindingUp request) {

        public WindingUp {
            requireNonNull(request);
        }

        LocalDate day() {
            return request.getDate();
        }

        Optional<CorporationId> findInto() {
            return request.parent();
        }
    }

    /**
     * The household's year, or a corporation's or a trust's: a corporation's segment is keyed by its exact
     * {@code corpTaxYear} (so two taxation years ending in one calendar year or a shortened closing year keep distinct
     * windows and never collide), while a person's and a trust's segment use the calendar {@code year}.
     */
    @Builder(toBuilder = true)
    private record Segment(
            @Nullable CorporationId corporation,
            @Nullable TrustId trust,
            Year year,
            @Nullable TaxYear corpTaxYear) {

        Segment {
            requireNonNull(year);
        }
    }

    private Segment corpSegment(CorporationId corporation, TaxYear taxYear) {
        return Segment.builder()
                .corporation(corporation)
                .year(Year.from(taxYear.end()))
                .corpTaxYear(taxYear)
                .build();
    }

    private Segment corpSegment(CorporationId corporation, Year year) {
        var end = affiliation.findTaxYearEnd(corporation);
        var taxYear = end.isPresent() ? TaxYear.endingIn(year, end.get()) : TaxYear.calendar(year);
        return corpSegment(corporation, taxYear);
    }

    /**
     * The lots of a property a year's trades ({@code sources}, as they stood at {@code tradesAt}) left held, having
     * opened with {@code opened} (none: the year was the first to hold it). Mutable cache entry so bumping
     * {@code version} on a hit avoids re-copying the unmodifiable {@code opened} and {@code left} maps.
     */
    private static final class LotsLeft {
        int version;
        final List<PropertyTrades> sources;
        final List<Integer> tradesAt;
        final @Nullable SortedMap<LocalDate, PropertyTrades.Lot> opened;
        final @Nullable SortedMap<LocalDate, PropertyTrades.Lot> left;

        LotsLeft(
                int version,
                List<PropertyTrades> sources,
                List<Integer> tradesAt,
                @Nullable SortedMap<LocalDate, PropertyTrades.Lot> opened,
                @Nullable SortedMap<LocalDate, PropertyTrades.Lot> left) {
            this.version = version;
            this.sources = sources;
            this.tradesAt = tradesAt;
            this.opened = opened;
            this.left = left;
        }
    }

    @Builder(toBuilder = true)
    private record Cached(
            Segment live,
            PropertyTrades trades,
            int tradesAt,
            int liveTradesAt,
            int liveMetadataAt,
            PropertyTrades.Denied denied) {

        Cached {
            requireNonNull(live);
            requireNonNull(trades);
            requireNonNull(denied);
        }
    }

    @Builder(toBuilder = true)
    private record SchedulesCached(
            Segment live, PropertyTrades trades, int tradesAt, CapitalPropertyResponse response) {

        SchedulesCached {
            requireNonNull(live);
            requireNonNull(trades);
            requireNonNull(response);
        }
    }

    @Builder(toBuilder = true)
    private record RealizedCached(
            PropertyTrades trades,
            int tradesAt,
            int metadataAt,
            long publishedTrades,
            long publishedMetadata,
            PropertyTrades.Denied denied) {

        RealizedCached {
            requireNonNull(trades);
            requireNonNull(denied);
        }
    }

    /**
     * A property's trades in its sources and their calculator response, while no source is replaced and none has
     * traded since.
     */
    @Builder(toBuilder = true)
    private record Asked(
            List<PropertyTrades> sources,
            List<Integer> tradesAt,
            List<Integer> metadataAt,
            StatesOn on,
            PropertyTrades property,
            boolean sliced,
            PropertyTrades.Realizations realizations) {

        Asked {
            sources = List.copyOf(sources);
            tradesAt = List.copyOf(tradesAt);
            metadataAt = List.copyOf(metadataAt);
            requireNonNull(on);
            requireNonNull(property);
            requireNonNull(realizations);
        }

        boolean of(PropertyTrades.Held held, List<PropertyTrades> now, StatesOn day) {
            if (now.size() != sources.size() || !day.equals(on)) {
                return false;
            }
            for (int i = 0; i < now.size(); i++) {
                var source = now.get(i);
                if (source != sources.get(i)
                        || source.tradesOf(held) != tradesAt.get(i)
                        || source.metadataVersion() != metadataAt.get(i)) {
                    return false;
                }
            }
            return true;
        }

        boolean samePublished(PropertyTrades.Held held, List<PropertyTrades> now, StatesOn day) {
            if (now.size() != sources.size() || now.isEmpty() || !day.equals(on)) {
                return false;
            }
            for (int i = 1; i < now.size(); i++) {
                var source = now.get(i);
                if (source != sources.get(i)
                        || source.tradesOf(held) != tradesAt.get(i)
                        || source.metadataVersion() != metadataAt.get(i)) {
                    return false;
                }
            }
            return true;
        }

        boolean samePublishedAndLiveSlice(PropertyTrades.Held held, List<PropertyTrades> now, StatesOn day) {
            if (!samePublished(held, now, day)) {
                return false;
            }
            var prevLive = sources.getFirst();
            var liveNow = now.getFirst();
            return prevLive.tradesOf(held) == tradesAt.getFirst()
                    && prevLive.metadataVersion() == metadataAt.getFirst()
                    && liveNow.tradesOf(held) == tradesAt.getFirst()
                    && liveNow.samePropertySlice(held, prevLive);
        }
    }

    /**
     * The days a property's suspended losses' states are asked of: the end of the year before the one asked (its
     * opening) and the end of the day they're held on (its last, or a s. 88(1) winding-up's day).
     */
    @Builder(toBuilder = true)
    private record StatesOn(LocalDate opensOn, LocalDate heldOn, boolean quoteOnly) {
        StatesOn {
            requireNonNull(opensOn);
            requireNonNull(heldOn);
        }
    }

    public void publishHousehold(Year year, PropertyTrades trades) {
        publish(Segment.builder().year(year).build(), trades);
    }

    public void publishCorporation(CorporationId corporation, Year year, PropertyTrades trades) {
        publish(corpSegment(corporation, year), trades);
    }

    public void publishCorporation(CorporationId corporation, TaxYear taxYear, PropertyTrades trades) {
        publish(corpSegment(corporation, taxYear), trades);
    }

    public void publishTrust(TrustId trust, Year year, PropertyTrades trades) {
        trustAccounts.addAll(trades.accounts());
        publish(Segment.builder().trust(trust).year(year).build(), trades);
    }

    private void publish(Segment segment, PropertyTrades trades) {
        var previous = published.put(segment, trades);
        publishedByYear
                .computeIfAbsent(segment.year(), _ -> new LinkedHashMap<>())
                .put(segment, trades);
        LocalDate end = taxYear(segment).end();
        if (end.isAfter(maxPublishedEnd)) {
            maxPublishedEnd = end;
        }
        if (previous != null) {
            publishedByProperty.clear();
            publishedList.clear();
            publishedList.addAll(published.values());
            settledRealizedCache.clear();
        } else {
            publishedList.add(trades);
            publishedByProperty.forEach((held, merged) -> merged.mergePropertyFrom(held, trades));
            if (!settledRealizedCache.isEmpty()) {
                LocalDate segStart = taxYear(segment).start();
                settledRealizedCache.values().removeIf(readTo -> !segStart.isAfter(readTo));
            }
        }
        deniedCache.clear();
        schedulesCache.clear();
        realizedCache.clear();
        lotsAtCutCache.clear();
        publishedVersion++;
        bumpLotsVersion(segment.year());
    }

    /**
     * The household's losses in the year that its trades so far ({@code live}) and every owner's published deny.
     */
    public PropertyTrades.Denied householdDenied(Year year, PropertyTrades live) {
        return denied(Segment.builder().year(year).build(), live);
    }

    /**
     * A corporation's open taxation year valued as though it ended on a day (December 31): its denied and realized
     * losses, Schedule 6 and losses still suspended on that day, asked without publishing or mutating the trade record.
     */
    @Builder(toBuilder = true)
    public record Valued(
            PropertyTrades.Denied denied,
            CapitalPropertyResponse.@Nullable Schedule6 schedule6,
            List<SuspendedLoss> suspendedAtEnd) {

        public Valued {
            requireNonNull(denied);
            suspendedAtEnd = List.copyOf(suspendedAtEnd);
        }

        public Money schedule6Gains() {
            return schedule6 == null ? Money.ZERO : schedule6.capitalGainsOrLosses();
        }
    }

    /**
     * Evaluates a corporation's open taxation year through {@code valuedYear.end()} (December 31) without publishing
     * {@code trades} or mutating {@link #stillSuspended}, {@link #openings} or the per-year caches.
     */
    @Override
    public Valued corporationValued(CorporationId corporation, TaxYear valuedYear, PropertyTrades trades) {
        var live = corpSegment(corporation, valuedYear);
        LocalDate yearStart = valuedYear.start();
        LocalDate yearEnd = valuedYear.end();
        PropertyTrades.Denied denied = trades.noLossesIn(yearStart, yearEnd)
                ? PropertyTrades.Denied.NONE
                : around(live, trades)
                        .denied(PropertyTrades.DeniedInputs.builder()
                                .first(yearStart)
                                .last(yearEnd)
                                .affiliation(affiliation)
                                .own(trades.accounts())
                                .windingUps(windingUp)
                                .capitalPropertyCache(capitalPropertyCache)
                                .superficialLossPeriodDays(superficialLossPeriodDays)
                                .build());
        var winding = Optional.ofNullable(windingUp.get(corporation));
        var intoParent = winding.filter(w -> w.findInto().isPresent());
        var pending = new ArrayList<Pending>();
        denied.suspended()
                .forEach(loss -> pending.add(
                        Pending.builder().loss(loss).from(LocalDate.MIN).build()));
        if (intoParent.filter(w -> yearStart.isAfter(w.day())).isEmpty()) {
            used.forEach((segment, filed) -> {
                if (Objects.equals(corporation, segment.corporation())
                        && segment.trust() == null
                        && taxYear(segment).end().isBefore(yearStart)) {
                    filed.suspended()
                            .forEach(loss -> pending.add(Pending.builder()
                                    .loss(loss)
                                    .from(LocalDate.MIN)
                                    .build()));
                }
            });
        }
        for (var passed : passedTo(corporation, valuedYear)) {
            if (!passed.from().isAfter(yearEnd)) {
                pending.add(passed);
            }
        }
        var opening = new ArrayList<CapitalPropertyRequest.SuspendedLoss>();
        var still = new ArrayList<SuspendedLoss>();
        if (!pending.isEmpty()) {
            var sources = new LinkedHashMap<Segment, PropertyTrades>(published.size() + 1);
            sources.put(live, trades);
            for (var entry : published.entrySet()) {
                if (!entry.getKey().equals(live)) {
                    sources.put(entry.getKey(), entry.getValue());
                }
            }
            LocalDate horizon = maxPublishedEnd.isAfter(yearEnd) ? maxPublishedEnd : yearEnd;
            var sourcesList = List.copyOf(sources.values());
            LocalDate until = intoParent.map(WindingUp::day).orElse(LocalDate.MAX);
            var losses = new LinkedHashMap<>(denied.losses());
            var byDay = new TreeMap<>(denied.byDay());
            var realizedParts = new ArrayList<PropertyTrades.RealizedPart>();
            var on = StatesOn.builder()
                    .opensOn(yearStart.minusDays(1))
                    .heldOn(yearEnd)
                    .build();
            var askedScope = AskedScope.builder()
                    .live(live)
                    .liveTrades(trades)
                    .sources(sources)
                    .list(sourcesList)
                    .on(on)
                    .horizon(horizon)
                    .build();
            for (var pendingLoss : pending) {
                var loss = pendingLoss.loss();
                var answer = asked(loss.held(), askedScope);
                if (loss.day().isBefore(yearStart)) {
                    answer.realizations().stateOn(loss, on.opensOn()).ifPresent(opening::add);
                }
                var property = answer.property();
                Set<PartyId> parties =
                        pendingLoss.findPassedTo().map(Set::<PartyId>of).orElseGet(() -> property.seller(loss));
                var transferor = PropertyTrades.Transferor.builder()
                        .parties(parties)
                        .from(pendingLoss.from())
                        .until(until)
                        .build();
                for (var part : answer.realizations().of(loss, transferor)) {
                    if (valuedYear.contains(part.day())) {
                        PartyId lossOwner = parties.stream().findFirst().orElse(corporation);
                        losses.merge(
                                PropertyTrades.AccountOwner.builder()
                                        .account(loss.held().account())
                                        .owner(lossOwner)
                                        .build(),
                                part.loss().negate(),
                                Money::plus);
                        byDay.merge(part.day(), part.loss().negate(), Money::plus);
                        realizedParts.add(PropertyTrades.RealizedPart.builder()
                                .sold(loss.day())
                                .day(part.day())
                                .loss(part.loss())
                                .build());
                    }
                }
                Money left = answer.realizations().unrealizedOn(loss, on.heldOn());
                if (left.isPositive()) {
                    still.add(SuspendedLoss.builder()
                            .loss(left)
                            .type(answer.realizations().typeOf(loss))
                            .heldBy(answer.realizations().heldBy(loss, parties, yearEnd))
                            .build());
                }
            }
            denied = denied.toBuilder()
                    .losses(losses)
                    .byDay(byDay)
                    .realized(realizedParts)
                    .build();
        }
        CapitalPropertyResponse.Schedule6 schedule6 = null;
        var around = trades.noLossesIn(yearStart, yearEnd) && opening.isEmpty() ? null : around(live, trades);
        boolean alone = around == null || (around.noLossesIn(yearStart, yearEnd) && opening.isEmpty());
        if (!(alone && trades.noDispositionsIn(yearStart, yearEnd))) {
            var all = around == null || alone ? trades : around;
            LocalDate known = yearEnd;
            for (var segment : published.keySet()) {
                LocalDate end = taxYear(segment).end();
                if (!end.isAfter(yearEnd) && end.isAfter(known)) {
                    known = end;
                }
            }
            var request = new CapitalPropertyRequests(
                    all,
                    affiliation,
                    windingUp,
                    CapitalPropertyRequests.Opening.builder()
                            .through(yearStart.minusDays(1))
                            .losses(opening)
                            .build(),
                    List.of(),
                    List.of(),
                    alone,
                    known,
                    superficialLossPeriodDays);
            LocalDate openTaxYearEnd = taxYear(live).end();
            schedule6 = capitalPropertyCache.answer(request.request()).schedule6().stream()
                    .filter(s -> s.corporationId().equals(corporation)
                            && s.taxYearEnd().equals(openTaxYearEnd))
                    .findFirst()
                    .orElse(null);
        }
        return Valued.builder()
                .denied(denied)
                .schedule6(schedule6)
                .suspendedAtEnd(still)
                .build();
    }

    @Override
    public PropertyTrades.Denied corporationDenied(CorporationId corporation, Year year, PropertyTrades live) {
        return denied(corpSegment(corporation, year), live);
    }

    @Override
    public PropertyTrades.Denied corporationDenied(CorporationId corporation, TaxYear taxYear, PropertyTrades live) {
        return denied(corpSegment(corporation, taxYear), live);
    }

    /** Whether {@code corporation} has a winding-up recorded on {@code day}. */
    @Override
    public boolean hasWindingUpOn(CorporationId corporation, LocalDate day) {
        var w = windingUp.get(corporation);
        return w != null && w.day().equals(day);
    }

    /**
     * Realized suspended-loss adjustments on or before the quoted day, whether any loss was pending, and (when valid)
     * per-holding balance floors on the quoted day above which no pending loss can realize on that day.
     */
    @Builder(toBuilder = true)
    public record QuoteRealized(
            SortedMap<LocalDate, Money> byDay,
            boolean hasPending,
            boolean safeFloorsValid,
            boolean safeFloorsRequireSameBought,
            boolean yearSafeValid,
            Map<PropertyTrades.Held, Money> safeFloors) {
        public QuoteRealized {
            byDay = unmodifiableSortedMap(new TreeMap<>(byDay));
            safeFloors = Map.copyOf(safeFloors);
        }
    }

    /**
     * Only the realized suspended-loss adjustments by day (negative amounts, on or before {@code throughDay}) for a
     * disposable CDA quote, skipping year-end state snapshots and checkpoint advances.
     */
    @Override
    public QuoteRealized corporationRealizedByDayForQuote(
            CorporationId corporation, TaxYear taxYear, PropertyTrades live, LocalDate throughDay) {
        var segment = corpSegment(corporation, taxYear);
        var denied = matched(segment, live);
        return realizedDeltaByDayForQuote(segment, live, denied, throughDay);
    }

    /**
     * Combines current-year matched superficial/suspended losses with precomputed realized suspended-loss adjustments
     * for days on or before the quoted day.
     */
    @Override
    public SortedMap<LocalDate, Money> corporationDeniedByDayWithRealized(
            CorporationId corporation,
            TaxYear taxYear,
            PropertyTrades live,
            SortedMap<LocalDate, Money> realizedByDay) {
        var denied = matched(corpSegment(corporation, taxYear), live);
        if (realizedByDay.isEmpty()) {
            return denied.byDay();
        }
        var byDay = new TreeMap<>(denied.byDay());
        realizedByDay.forEach((day, delta) -> byDay.merge(day, delta, Money::plus));
        return byDay;
    }

    /**
     * A corporation's superficial/suspended losses denied and realized by day during a disposable CDA quote: skips
     * year-end state snapshots, affiliated-owner queries, and checkpoint advances that CDA quoting never reads.
     */
    @Override
    public SortedMap<LocalDate, Money> corporationDeniedByDayForQuote(
            CorporationId corporation, TaxYear taxYear, PropertyTrades live) {
        var segment = corpSegment(corporation, taxYear);
        var cached = realizedCache.get(segment);
        long publishedTrades = 0;
        long publishedMetadata = 0;
        for (int i = 0; i < publishedList.size(); i++) {
            var t = publishedList.get(i);
            publishedTrades += t.trades();
            publishedMetadata += t.metadataVersion();
        }
        if (cached != null
                && cached.publishedTrades() == publishedTrades
                && cached.publishedMetadata() == publishedMetadata
                && cached.tradesAt() == live.trades()
                && cached.metadataAt() == live.metadataVersion()
                && (cached.trades() == live
                        || (cached.trades().trades() == cached.tradesAt()
                                && cached.trades().metadataVersion() == cached.metadataAt()
                                && cached.trades().sameTrades(live)))) {
            return cached.denied().byDay();
        }
        var denied = matched(segment, live);
        var realized = realizedDeltaByDayForQuote(segment, live, denied, null).byDay();
        if (realized.isEmpty()) {
            return denied.byDay();
        }
        var byDay = new TreeMap<>(denied.byDay());
        realized.forEach((day, delta) -> byDay.merge(day, delta, Money::plus));
        return byDay;
    }

    private QuoteRealized realizedDeltaByDayForQuote(
            Segment live, PropertyTrades trades, PropertyTrades.Denied denied, @Nullable LocalDate throughDay) {
        var corporation = live.corporation();
        var winding = Optional.ofNullable(corporation == null ? null : windingUp.get(corporation));
        var intoParent = winding.filter(w -> w.findInto().isPresent());
        var liveYear = taxYear(live);
        boolean passesOn = intoParent.filter(w -> liveYear.contains(w.day())).isPresent();
        var pending = new ArrayList<Pending>();
        denied.suspended()
                .forEach(loss -> pending.add(
                        Pending.builder().loss(loss).from(LocalDate.MIN).build()));
        boolean hasPriorPending = false;
        if (intoParent.filter(w -> liveYear.start().isAfter(w.day())).isEmpty()) {
            for (var entry : used.entrySet()) {
                var segment = entry.getKey();
                if (Objects.equals(corporation, segment.corporation())
                        && Objects.equals(live.trust(), segment.trust())
                        && taxYear(segment).end().isBefore(liveYear.start())) {
                    for (var loss : entry.getValue().suspended()) {
                        LocalDate settledReadTo = settledRealizedCache.get(loss);
                        if (settledReadTo != null && settledReadTo.isBefore(liveYear.start())) {
                            continue;
                        }
                        pending.add(
                                Pending.builder().loss(loss).from(LocalDate.MIN).build());
                        hasPriorPending = true;
                    }
                }
            }
        }
        if (corporation != null) {
            var passed = passedTo(corporation, liveYear);
            if (!passed.isEmpty()) {
                pending.addAll(passed);
                hasPriorPending = true;
            }
        }
        LocalDate maxHorizon = maxPublishedEnd.isAfter(liveYear.end()) ? maxPublishedEnd : liveYear.end();
        LocalDate yearEndPlusPeriod = liveYear.end().plusDays(superficialLossPeriodDays);
        LocalDate yearEndHorizon = yearEndPlusPeriod.isBefore(maxHorizon) ? yearEndPlusPeriod : maxHorizon;
        boolean noWindingThroughYearEnd =
                winding.filter(w -> !w.day().isAfter(yearEndHorizon)).isEmpty();
        // A loss in [throughDay - periodDays, throughDay - 1] may still be unsuspended on throughDay and later become
        // suspended by an acquisition inside its 30-day window; refuse cross-day reuse while any such window is open.
        boolean noRecentLosses = throughDay != null
                && trades.noLossesIn(throughDay.minusDays(superficialLossPeriodDays), throughDay.minusDays(1));
        if (pending.isEmpty()) {
            return QuoteRealized.builder()
                    .byDay(new TreeMap<>())
                    .hasPending(false)
                    .safeFloorsValid(false)
                    .yearSafeValid(
                            throughDay != null && corporation != null && noWindingThroughYearEnd && noRecentLosses)
                    .safeFloors(Map.of())
                    .build();
        }
        boolean hasPending = hasPriorPending || !denied.suspended().isEmpty();
        var sources = new LinkedHashMap<Segment, PropertyTrades>(published.size() + 1);
        sources.put(live, trades);
        for (var entry : published.entrySet()) {
            if (!entry.getKey().equals(live)) {
                sources.put(entry.getKey(), entry.getValue());
            }
        }
        LocalDate horizon = throughDay == null
                ? maxHorizon
                : throughDay.plusDays(superficialLossPeriodDays).isBefore(maxHorizon)
                        ? throughDay.plusDays(superficialLossPeriodDays)
                        : maxHorizon;
        var sourcesList = List.copyOf(sources.values());
        LocalDate until = intoParent.map(WindingUp::day).orElse(LocalDate.MAX);
        var realizedByDay = new TreeMap<LocalDate, Money>();
        LocalDate yearStart = liveYear.start();
        LocalDate yearEnd = liveYear.end();
        var on = StatesOn.builder()
                .opensOn(yearStart.minusDays(1))
                .heldOn(passesOn ? until : yearEnd)
                .quoteOnly(true)
                .build();
        var byProperty = new HashMap<PropertyTrades.Held, Asked>();
        var askedScope = AskedScope.builder()
                .live(live)
                .liveTrades(trades)
                .sources(sources)
                .list(sourcesList)
                .on(on)
                .horizon(horizon)
                .build();
        for (var pendingLoss : pending) {
            var loss = pendingLoss.loss();
            var propertyKey = PropertyTrades.propertyOf(loss.held());
            var answer = byProperty.computeIfAbsent(propertyKey, _ -> asked(loss.held(), askedScope));
            Set<PartyId> parties = pendingLoss
                    .findPassedTo()
                    .map(Set::<PartyId>of)
                    .orElseGet(() -> answer.property().seller(loss));
            var transferor = PropertyTrades.Transferor.builder()
                    .parties(parties)
                    .from(pendingLoss.from())
                    .until(until)
                    .build();
            var realized = answer.realizations().of(loss, transferor);
            for (var part : realized) {
                if (liveYear.contains(part.day())
                        && (throughDay == null || !part.day().isAfter(throughDay))) {
                    realizedByDay.merge(part.day(), part.loss().negate(), Money::plus);
                }
            }
        }
        var safeFloors = throughDay != null
                        && corporation != null
                        && winding.filter(w -> !w.day().isAfter(horizon)).isEmpty()
                ? computeSafeFloors(SafeFloorsInputs.builder()
                        .corporation(corporation)
                        .liveYear(liveYear)
                        .throughDay(throughDay)
                        .yearEndHorizon(
                                realizedByDay.isEmpty() && noWindingThroughYearEnd && noRecentLosses
                                        ? yearEndHorizon
                                        : null)
                        .liveTrades(trades)
                        .sources(sources)
                        .pending(pending)
                        .byProperty(byProperty)
                        .build())
                : null;
        return QuoteRealized.builder()
                .byDay(realizedByDay)
                .hasPending(hasPending)
                .safeFloorsValid(safeFloors != null)
                .safeFloorsRequireSameBought(safeFloors != null && safeFloors.requireSameBought())
                .yearSafeValid(safeFloors != null && safeFloors.yearSafe())
                .safeFloors(safeFloors != null ? safeFloors.floors() : Map.of())
                .build();
    }

    @Builder(toBuilder = true)
    private record SafeFloors(Map<PropertyTrades.Held, Money> floors, boolean requireSameBought, boolean yearSafe) {
        SafeFloors {
            floors = Map.copyOf(floors);
        }
    }

    @Builder(toBuilder = true)
    private record PendingLossKey(String security, LocalDate day) {
        PendingLossKey {
            requireNonNull(security);
            requireNonNull(day);
        }
    }

    private enum OpeningMatchKind {
        NONE,
        UNIQUE,
        AMBIGUOUS
    }

    @Builder(toBuilder = true)
    private record OpeningMatch(OpeningMatchKind kind, CapitalPropertyRequest.@Nullable SuspendedLoss loss) {
        private static final OpeningMatch NONE =
                OpeningMatch.builder().kind(OpeningMatchKind.NONE).build();
        private static final OpeningMatch AMBIGUOUS =
                OpeningMatch.builder().kind(OpeningMatchKind.AMBIGUOUS).build();

        OpeningMatch {
            requireNonNull(kind);
        }

        private static OpeningMatch unique(CapitalPropertyRequest.SuspendedLoss loss) {
            return OpeningMatch.builder()
                    .kind(OpeningMatchKind.UNIQUE)
                    .loss(requireNonNull(loss))
                    .build();
        }
    }

    @Builder(toBuilder = true)
    private record SafeFloorsInputs(
            CorporationId corporation,
            TaxYear liveYear,
            LocalDate throughDay,
            @Nullable LocalDate yearEndHorizon,
            PropertyTrades liveTrades,

            @SharedMutable("transient read-once parameter record")
            Map<Segment, PropertyTrades> sources,

            @SharedMutable("transient read-once parameter record")
            List<Pending> pending,

            @SharedMutable("transient read-once parameter record")
            Map<PropertyTrades.Held, Asked> byProperty) {

        SafeFloorsInputs {
            requireNonNull(corporation);
            requireNonNull(liveYear);
            requireNonNull(throughDay);
            requireNonNull(liveTrades);
            requireNonNull(sources);
            requireNonNull(pending);
            requireNonNull(byProperty);
        }
    }

    /**
     * Computes per-holding unit floors on {@code throughDay} above which any trial trade on {@code throughDay} leaves
     * every pending suspended loss's realizations on or before {@code throughDay} identical to {@code liveTrades}.
     *
     * <p>First tries the tight floor ({@code left} for carried-in losses, {@code soldOn} for current-year losses) when
     * the corporation's own sole-owned taxed account carries substituted lots acquired before {@code throughDay} that
     * cover the loss through {@code horizon}: in that case, neither buys nor sales on {@code throughDay} can realize
     * the loss as long as the holding stays at or above the floor. Otherwise falls back to the algebraic candidate-sum
     * bound (which requires identical acquisitions between the base and trial runs). Returns {@code null} (fail closed)
     * whenever any pending loss cannot be uniquely matched or the base run itself does not satisfy the computed floors.
     */
    private @Nullable SafeFloors computeSafeFloors(SafeFloorsInputs inputs) {
        CorporationId corporation = inputs.corporation();
        TaxYear liveYear = inputs.liveYear();
        LocalDate throughDay = inputs.throughDay();
        @Nullable LocalDate yearEndHorizon = inputs.yearEndHorizon();
        PropertyTrades liveTrades = inputs.liveTrades();
        Map<Segment, PropertyTrades> sources = inputs.sources();
        List<Pending> pending = inputs.pending();
        Map<PropertyTrades.Held, Asked> byProperty = inputs.byProperty();
        LocalDate yearStart = liveYear.start();
        LocalDate opensOn = yearStart.minusDays(1);
        LocalDate maxHorizon = maxPublishedEnd.isAfter(liveYear.end()) ? maxPublishedEnd : liveYear.end();
        LocalDate throughPlusPeriod = throughDay.plusDays(superficialLossPeriodDays);
        LocalDate horizon = throughPlusPeriod.isBefore(maxHorizon) ? throughPlusPeriod : maxHorizon;
        Set<AccountId> ownAccounts = liveTrades.accounts();
        var safeFloors = new HashMap<PropertyTrades.Held, Money>();
        var checkpointsByProperty = new HashMap<PropertyTrades.Held, Optional<Checkpoint>>();
        var seenPending = new HashSet<PendingLossKey>(pending.size());
        boolean requireSameBought = false;
        @Nullable LocalDate safeYearEnd = yearEndHorizon;
        for (var pendingLoss : pending) {
            if (pendingLoss.findPassedTo().isPresent()) {
                return null;
            }
            var loss = pendingLoss.loss();
            if (!loss.day().isBefore(throughDay)) {
                // A loss disposed on throughDay cannot realize on throughDay under s. 40(3.4)(b)(i) without winding up.
                continue;
            }
            String securityKey = CapitalPropertyRequests.securityKey(loss.held());
            if (!seenPending.add(PendingLossKey.builder()
                    .security(securityKey)
                    .day(loss.day())
                    .build())) {
                return null;
            }
            String security = loss.held().security();
            List<PropertyTrades.Held> candidates;
            if (security != null) {
                candidates = new ArrayList<>(ownAccounts.size());
                for (var account : ownAccounts) {
                    candidates.add(PropertyTrades.Held.builder()
                            .account(account)
                            .security(security)
                            .build());
                }
            } else if (ownAccounts.contains(loss.held().account())) {
                candidates = List.of(loss.held());
            } else {
                candidates = List.of();
            }
            var propertyKey = PropertyTrades.propertyOf(loss.held());
            var answer = requireNonNull(byProperty.get(propertyKey));
            var property = answer.property();
            boolean handledFromCheckpoint = false;
            if (loss.day().isBefore(yearStart)) {
                var checkpoint = checkpointsByProperty.computeIfAbsent(
                        propertyKey,
                        key -> holdingCheckpoints(key, sources).stream()
                                .filter(c -> !c.through().isAfter(opensOn))
                                .findFirst());
                if (checkpoint.isPresent()) {
                    var cp = checkpoint.get();
                    if (!loss.day().isAfter(cp.through())) {
                        handledFromCheckpoint = true;
                        var match = findOpeningLoss(cp.opening().losses(), corporation, securityKey, loss.day());
                        if (match.kind() == OpeningMatchKind.AMBIGUOUS) {
                            return null;
                        }
                        if (match.kind() == OpeningMatchKind.NONE) {
                            // Already fully realized on or before cp.through(); cannot realize on throughDay.
                            continue;
                        }
                        var unrealized =
                                requireNonNull(match.loss()).findUnrealized().orElse(null);
                        if (unrealized == null) {
                            return null;
                        }
                        Money left = Money.of(unrealized.getUnits());
                        PropertyTrades.Held tightCovering = null;
                        for (var held : candidates) {
                            var account = held.account();
                            if (!liveTrades.isSoleCorporateOwner(account, corporation)) {
                                continue;
                            }
                            Money minPos = property.minPositionBetween(held, cp.through(), horizon);
                            if (minPos.isLessThan(left)) {
                                continue;
                            }
                            Money subSum = Money.ZERO;
                            for (var owned : unrealized.getOwnedProperties()) {
                                if (owned.isSubstituted()
                                        && owned.getAccountId().equals(account)) {
                                    subSum = subSum.plus(
                                            Money.of(owned.getUnits()).min(minPos));
                                }
                            }
                            if (!subSum.isLessThan(left)) {
                                tightCovering = held;
                                break;
                            }
                        }
                        if (tightCovering != null) {
                            if (safeYearEnd != null
                                    && property.minPositionBetween(tightCovering, cp.through(), safeYearEnd)
                                            .isLessThan(left)) {
                                safeYearEnd = null;
                            }
                            safeFloors.merge(tightCovering, left, Money::max);
                            continue;
                        }
                        requireSameBought = true;
                        safeYearEnd = null;
                        LocalDate newFrom = cp.through().plusDays(1);
                        for (var held : candidates) {
                            var account = held.account();
                            Money carriedUnits = Money.ZERO;
                            for (var owned : unrealized.getOwnedProperties()) {
                                if (owned.getAccountId().equals(account)) {
                                    carriedUnits = carriedUnits.plus(Money.of(owned.getUnits()));
                                }
                            }
                            Money boughtSince = property.totalBoughtBetween(held, newFrom, throughDay);
                            Money floor = carriedUnits.plus(boughtSince);
                            if (floor.isPositive()) {
                                safeFloors.merge(held, floor, Money::max);
                            }
                        }
                    }
                }
            }
            if (!handledFromCheckpoint) {
                LocalDate windowStart = loss.day().minusDays(superficialLossPeriodDays);
                Money soldOnDay = property.soldOn(loss.held(), loss.day());
                PropertyTrades.Held tightCovering = null;
                if (soldOnDay.isPositive()) {
                    for (var held : candidates) {
                        if (!liveTrades.isSoleCorporateOwner(held.account(), corporation)) {
                            continue;
                        }
                        if (!property.totalBoughtBetween(held, windowStart, loss.day())
                                        .isLessThan(soldOnDay)
                                && !property.minPositionBetween(held, windowStart, horizon)
                                        .isLessThan(soldOnDay)) {
                            tightCovering = held;
                            break;
                        }
                    }
                }
                if (tightCovering != null) {
                    if (safeYearEnd != null
                            && property.minPositionBetween(tightCovering, windowStart, safeYearEnd)
                                    .isLessThan(soldOnDay)) {
                        safeYearEnd = null;
                    }
                    safeFloors.merge(tightCovering, soldOnDay, Money::max);
                    continue;
                }
                requireSameBought = true;
                safeYearEnd = null;
                for (var held : candidates) {
                    Money floor = property.totalBoughtBetween(held, windowStart, throughDay);
                    if (floor.isPositive()) {
                        safeFloors.merge(held, floor, Money::max);
                    }
                }
            }
        }
        return liveTrades.holdsAtLeast(safeFloors, throughDay)
                ? SafeFloors.builder()
                        .floors(safeFloors)
                        .requireSameBought(requireSameBought)
                        .yearSafe(safeYearEnd != null && !requireSameBought)
                        .build()
                : null;
    }

    private static OpeningMatch findOpeningLoss(
            List<CapitalPropertyRequest.SuspendedLoss> losses,
            CorporationId corp,
            String security,
            LocalDate disposedOn) {
        CapitalPropertyRequest.SuspendedLoss match = null;
        for (var candidate : losses) {
            if (candidate.getTransferorId().equals(corp)
                    && candidate.getSecurity().equals(security)
                    && candidate.getDisposedOn().equals(disposedOn)) {
                if (match != null) {
                    return OpeningMatch.AMBIGUOUS;
                }
                match = candidate;
            }
        }
        return match == null ? OpeningMatch.NONE : OpeningMatch.unique(match);
    }

    /**
     * A trust's losses suspended in the year (s. 40(3.3)(a): "a corporation, trust or partnership"), net of those
     * realized in it, its own and earlier years' as filed ({@link #trustFiled}), as a corporation's: its trades so far
     * ({@code live}) and every owner's published.
     */
    public PropertyTrades.Denied trustDenied(TrustId trust, Year year, PropertyTrades live) {
        return denied(Segment.builder().trust(trust).year(year).build(), live);
    }

    /** A trust's year as its T3 took it: its trades, for the years after, and the losses it suspended and realized. */
    public void trustFiled(TrustId trust, Year year, PropertyTrades trades, PropertyTrades.Denied denied) {
        var segment = Segment.builder().trust(trust).year(year).build();
        publish(segment, trades);
        used.put(segment, denied);
        realizedCache.clear();
    }

    private PropertyTrades.Denied denied(Segment live, PropertyTrades trades) {
        if (live.corporation() == null && live.trust() == null) {
            return matched(live, trades);
        }
        var cached = realizedCache.get(live);
        long publishedTrades = 0;
        long publishedMetadata = 0;
        for (int i = 0; i < publishedList.size(); i++) {
            var t = publishedList.get(i);
            publishedTrades += t.trades();
            publishedMetadata += t.metadataVersion();
        }
        if (cached != null
                && cached.publishedTrades() == publishedTrades
                && cached.publishedMetadata() == publishedMetadata
                && cached.tradesAt() == trades.trades()
                && cached.metadataAt() == trades.metadataVersion()
                && (cached.trades() == trades
                        || (cached.trades().trades() == cached.tradesAt()
                                && cached.trades().metadataVersion() == cached.metadataAt()
                                && cached.trades().sameTrades(trades)))) {
            return cached.denied();
        }
        var result = realized(live, trades, matched(live, trades));
        // passedTo inside realized may call denied on a closing subsidiary, so recompute only if needed; published did
        // not change structurally here.
        realizedCache.put(
                live,
                RealizedCached.builder()
                        .trades(trades)
                        .tradesAt(trades.trades())
                        .metadataAt(trades.metadataVersion())
                        .publishedTrades(publishedTrades)
                        .publishedMetadata(publishedMetadata)
                        .denied(result)
                        .build());
        return result;
    }

    /**
     * The segment's year: a corporation's taxation year ending on its year end (T2 line 061, {@link
     * Affiliation#findTaxYearEnd}), else the calendar year, a person's and a trust's year being the calendar year.
     */
    private TaxYear taxYear(Segment segment) {
        if (segment.corpTaxYear() != null) {
            return segment.corpTaxYear();
        }
        var end = yearEnd(segment);
        return end.isPresent() ? TaxYear.endingIn(segment.year(), end.get()) : TaxYear.calendar(segment.year());
    }

    private Optional<MonthDay> yearEnd(Segment segment) {
        var corporation = segment.corporation();
        return corporation == null ? Optional.empty() : affiliation.findTaxYearEnd(corporation);
    }

    private boolean noLossesIn(PropertyTrades trades, Segment segment) {
        var taxYear = taxYear(segment);
        return trades.noLossesIn(taxYear.start(), taxYear.end());
    }

    /**
     * Whether a segment's days reach within 30 days of the live one's (s. 54 "superficial loss": a disposition's
     * substitutes from 30 days before it to 30 days after), so its trades are among those the live one's sales read.
     * Two calendar years do where they're at most a year apart; a fiscal year's, by its days.
     */
    private boolean near(Segment segment, Segment live) {
        if (yearEnd(segment).isEmpty() && yearEnd(live).isEmpty()) {
            return Math.abs(segment.year().getValue() - live.year().getValue()) <= 1;
        }
        var its = taxYear(segment);
        var liveYear = taxYear(live);
        return !its.start().isAfter(liveYear.end().plusDays(superficialLossPeriodDays))
                && !its.end().isBefore(liveYear.start().minusDays(superficialLossPeriodDays));
    }

    /**
     * A corporation's or a trust's losses denied in the year, net of the suspended ones realized in it, its own and
     * earlier years' as filed (s. 40(3.4)(b)): each is realized once, on the day every owner's trades known so far say.
     * What the calculator leaves unrealized at the year end is kept for its row (suspendedAtEnd); a s.
     * 88(1) subsidiary's, at the end of its winding-up's day, pass to its parent then (passedOn), held by those the
     * calculator finds affiliated owners on the day. A trust has no winding-up ((v): "if the
     * transferor is a corporation").
     */
    private PropertyTrades.Denied realized(Segment live, PropertyTrades trades, PropertyTrades.Denied denied) {
        var corporation = live.corporation();
        var winding = Optional.ofNullable(corporation == null ? null : windingUp.get(corporation));
        var intoParent = winding.filter(w -> w.findInto().isPresent());
        var liveYear = taxYear(live);
        boolean passesOn = intoParent.filter(w -> liveYear.contains(w.day())).isPresent();
        var pending = new ArrayList<Pending>();
        denied.suspended()
                .forEach(loss -> pending.add(
                        Pending.builder().loss(loss).from(LocalDate.MIN).build()));
        // After its closing year, a subsidiary's losses are its parent's.
        if (intoParent.filter(w -> liveYear.start().isAfter(w.day())).isEmpty()) {
            used.forEach((segment, filed) -> {
                if (Objects.equals(corporation, segment.corporation())
                        && Objects.equals(live.trust(), segment.trust())
                        && taxYear(segment).end().isBefore(liveYear.start())) {
                    filed.suspended().forEach(loss -> {
                        LocalDate settledReadTo = settledRealizedCache.get(loss);
                        if (settledReadTo != null && settledReadTo.isBefore(liveYear.start())) {
                            return;
                        }
                        pending.add(
                                Pending.builder().loss(loss).from(LocalDate.MIN).build());
                    });
                }
            });
        }
        if (corporation != null) {
            pending.addAll(passedTo(corporation, liveYear));
        }
        if (pending.isEmpty()) {
            stillSuspended.remove(live);
            openings.remove(live);
            if (passesOn && corporation != null) {
                var had = passing.remove(corporation);
                passedOn.remove(corporation);
                if (had != null) {
                    realizedCache.clear();
                    publishedVersion++;
                }
            }
            return denied;
        }
        var sources = new LinkedHashMap<Segment, PropertyTrades>(published.size() + 1);
        sources.put(live, trades);
        for (var entry : published.entrySet()) {
            if (!entry.getKey().equals(live)) {
                sources.put(entry.getKey(), entry.getValue());
            }
        }
        LocalDate horizon = maxPublishedEnd.isAfter(liveYear.end()) ? maxPublishedEnd : liveYear.end();
        var sourcesList = List.copyOf(sources.values());
        LocalDate until = intoParent.map(WindingUp::day).orElse(LocalDate.MAX);
        var losses = new LinkedHashMap<>(denied.losses());
        var byDay = new TreeMap<>(denied.byDay());
        var realizedParts = new ArrayList<PropertyTrades.RealizedPart>();
        var still = new ArrayList<SuspendedLoss>();
        var passes = new ArrayList<Pending>();
        var passesRow = new ArrayList<SuspendedLoss>();
        LocalDate yearStart = liveYear.start();
        LocalDate yearEnd = liveYear.end();
        var on = StatesOn.builder()
                .opensOn(yearStart.minusDays(1))
                .heldOn(passesOn ? until : yearEnd)
                .build();
        var opening = new ArrayList<CapitalPropertyRequest.SuspendedLoss>();
        var askedScope = AskedScope.builder()
                .live(live)
                .liveTrades(trades)
                .sources(sources)
                .list(sourcesList)
                .on(on)
                .horizon(horizon)
                .build();
        for (var pendingLoss : pending) {
            var loss = pendingLoss.loss();
            var answer = asked(loss.held(), askedScope);
            if (loss.day().isBefore(yearStart)) {
                answer.realizations().stateOn(loss, on.opensOn()).ifPresent(opening::add);
            }
            Set<PartyId> parties = pendingLoss
                    .findPassedTo()
                    .map(Set::<PartyId>of)
                    .orElseGet(() -> answer.property().seller(loss));
            var transferor = PropertyTrades.Transferor.builder()
                    .parties(parties)
                    .from(pendingLoss.from())
                    .until(until)
                    .build();
            var realized = answer.realizations().of(loss, transferor);
            LocalDate maxRealizedDay = null;
            for (var part : realized) {
                if (maxRealizedDay == null || part.day().isAfter(maxRealizedDay)) {
                    maxRealizedDay = part.day();
                }
                if (liveYear.contains(part.day())) {
                    PartyId lossOwner = parties.stream()
                            .findFirst()
                            .or(() -> Optional.ofNullable(corporation))
                            .or(() -> Optional.ofNullable(live.trust()))
                            .orElseThrow();
                    losses.merge(
                            PropertyTrades.AccountOwner.builder()
                                    .account(loss.held().account())
                                    .owner(lossOwner)
                                    .build(),
                            part.loss().negate(),
                            Money::plus);
                    byDay.merge(part.day(), part.loss().negate(), Money::plus);
                    realizedParts.add(PropertyTrades.RealizedPart.builder()
                            .sold(loss.day())
                            .day(part.day())
                            .loss(part.loss())
                            .build());
                }
            }
            if (loss.day().isBefore(yearStart)
                    && pendingLoss.findPassedTo().isEmpty()
                    && maxRealizedDay != null
                    && answer.realizations().unrealizedOn(loss, on.opensOn()).isZero()) {
                LocalDate readTo = Checkpoint.readTo(maxRealizedDay, superficialLossPeriodDays);
                if (readTo.isBefore(yearStart)) {
                    settledRealizedCache.put(loss, readTo);
                }
            }
            // The calculator's: what's left at the end of the day it's held on, its parts known realized off.
            Money left = answer.realizations().unrealizedOn(loss, on.heldOn());
            if (!left.isPositive()) {
                continue;
            }
            if (passesOn) {
                passes.add(Pending.builder().loss(loss).from(until).build());
                passesRow.add(SuspendedLoss.builder()
                        .loss(left)
                        .type(answer.realizations().typeOf(loss))
                        .heldBy(answer.realizations().heldBy(loss, parties, until))
                        .build());
            } else {
                still.add(SuspendedLoss.builder()
                        .loss(left)
                        .type(answer.realizations().typeOf(loss))
                        .heldBy(answer.realizations().heldBy(loss, parties, yearEnd))
                        .build());
            }
        }
        stillSuspended.put(live, still);
        openings.put(live, opening);
        if (passesOn && corporation != null) {
            var had = passing.put(corporation, passes);
            passedOn.put(corporation, passesRow);
            if (!passes.equals(had)) {
                realizedCache.clear();
                publishedVersion++;
            }
        }
        return denied.toBuilder()
                .losses(losses)
                .byDay(byDay)
                .realized(realizedParts)
                .build();
    }

    @Builder(toBuilder = true)
    private record AskedScope(
            Segment live,
            PropertyTrades liveTrades,

            @SharedMutable("transient read-once parameter record")
            Map<Segment, PropertyTrades> sources,

            @SharedMutable("transient read-once parameter record")
            List<PropertyTrades> list,

            StatesOn on,
            LocalDate horizon) {

        AskedScope {
            requireNonNull(live);
            requireNonNull(liveTrades);
            requireNonNull(sources);
            requireNonNull(list);
            requireNonNull(on);
            requireNonNull(horizon);
        }
    }

    /**
     * The calculator's answer for a property, its suspended losses' states given on those days, the trades known to
     * {@code horizon}: one for other trades is kept while this property's trades are the same, and the horizon too,
     * unless every loss was realized whole by periods it tested whole (a later one changes nothing then).
     */
    private Asked asked(PropertyTrades.Held held, AskedScope scope) {
        Segment live = scope.live();
        PropertyTrades liveTrades = scope.liveTrades();
        Map<Segment, PropertyTrades> sources = scope.sources();
        List<PropertyTrades> list = scope.list();
        StatesOn on = scope.on();
        LocalDate horizon = scope.horizon();
        var propertyKey = PropertyTrades.propertyOf(held);
        var last = askedCache.getOrDefault(propertyKey, Map.of()).get(on);
        if (last != null
                && last.of(propertyKey, list, on)
                && (last.realizations().endingBy().equals(horizon)
                        || last.realizations().settled())) {
            return last;
        }
        var existingPublished = published.get(live);
        boolean samePublished = existingPublished == null && last != null && last.samePublished(propertyKey, list, on);
        if (last != null
                && samePublished
                && last.samePublishedAndLiveSlice(propertyKey, list, on)
                && (last.realizations().endingBy().equals(horizon)
                        || last.realizations().settled())) {
            return last;
        }
        PropertyTrades property;
        boolean sliced = false;
        @Nullable List<Checkpoint> holding = null;
        if (existingPublished == null) {
            var base = publishedByProperty.computeIfAbsent(
                    propertyKey, h -> PropertyTrades.inProperty(h, published.values()));
            holding = holdingCheckpoints(propertyKey, sources);
            var checkpoint = holding.stream()
                    .filter(c -> c.through().isBefore(on.opensOn()))
                    .findFirst();
            if (checkpoint.isPresent()) {
                LocalDate cut = checkpoint.get().opening().cut(superficialLossPeriodDays);
                if (!base.hasDeemedSoldOn(propertyKey, cut)) {
                    property = PropertyTrades.inPropertyFrom(
                            propertyKey, liveTrades, base, cut, h -> lotsAtCut(base, h, cut));
                    sliced = true;
                } else {
                    property = PropertyTrades.inProperty(propertyKey, liveTrades, base);
                }
            } else {
                property = PropertyTrades.inProperty(propertyKey, liveTrades, base);
            }
        } else if (existingPublished == liveTrades) {
            property = publishedByProperty.computeIfAbsent(
                    propertyKey, h -> PropertyTrades.inProperty(h, published.values()));
        } else {
            property = PropertyTrades.inProperty(propertyKey, list);
        }
        property.dividendsReplayCache(dividendsReplayCache);
        var tradesAt = new ArrayList<Integer>(list.size());
        var metadataAt = new ArrayList<Integer>(list.size());
        for (var s : list) {
            tradesAt.add(s.tradesOf(propertyKey));
            metadataAt.add(s.metadataVersion());
        }
        // Another property's trades change no answer of this one's.
        var answer = Asked.builder()
                .sources(list)
                .tradesAt(tradesAt)
                .metadataAt(metadataAt)
                .on(on)
                .property(property)
                .sliced(sliced)
                .realizations(
                        last != null
                                        && !samePublished
                                        && !sliced
                                        && !last.sliced()
                                        && (last.realizations().endingBy().equals(horizon)
                                                || last.realizations().settled())
                                        && last.property().sameTrades(property)
                                ? last.realizations()
                                : realizations(propertyKey, property, sources, on, horizon, holding))
                .build();
        askedCache.computeIfAbsent(propertyKey, _ -> new HashMap<>()).put(on, answer);
        return answer;
    }

    private List<Checkpoint> holdingCheckpoints(PropertyTrades.Held held, Map<Segment, PropertyTrades> sources) {
        var checkpoints = checkpointCache.get(held);
        if (checkpoints == null || checkpoints.isEmpty()) {
            return List.of();
        }
        return checkpoints.descendingMap().values().stream()
                .filter(c -> c.holds(sources, this::taxYear, superficialLossPeriodDays))
                .toList();
    }

    /**
     * The calculator's answer for a property's trades, from where its last checkpoint left the suspended losses if no
     * source it read up to 30 days past then has changed since; and a new checkpoint at the end of November of the
     * year before the last published, so that what it reads (that year's trades) a year run again no longer replaces.
     */
    private PropertyTrades.Realizations realizations(
            PropertyTrades.Held held,
            PropertyTrades property,
            Map<Segment, PropertyTrades> sources,
            StatesOn on,
            LocalDate horizon,
            @Nullable List<Checkpoint> precomputedHolding) {
        Year newest = sources.keySet().stream()
                .map(Segment::year)
                .max(Year::compareTo)
                .orElseThrow();
        // Where to keep the next checkpoint is a cache's choice, not a year's days: any day serves, as a checkpoint
        // holds only while every segment it read is unchanged (Checkpoint.holds, by each segment's own days).
        LocalDate target = newest.minusYears(1).atMonth(11).atEndOfMonth();
        var checkpoints = checkpointCache.computeIfAbsent(held, _ -> new TreeMap<>());
        var holding = precomputedHolding != null
                ? precomputedHolding
                : checkpoints.descendingMap().values().stream()
                        .filter(c -> c.holds(sources, this::taxYear, superficialLossPeriodDays))
                        .toList();
        LocalDate through =
                holding.isEmpty() ? LocalDate.MIN : holding.getFirst().through();
        boolean advance = target.isAfter(through) && known(target, horizon, superficialLossPeriodDays);
        // A checkpoint at or after the opening can't give the state then (a year reworked once the next is published):
        // the latest before it, or the whole history.
        var from =
                holding.stream().filter(c -> c.through().isBefore(on.opensOn())).findFirst();
        if (on.quoteOnly()) {
            var answer = property.realizations(PropertyTrades.RealizationsInputs.builder()
                    .affiliation(affiliation)
                    .windingUps(windingUp)
                    .capitalPropertyCache(capitalPropertyCache)
                    .opening(from.map(Checkpoint::opening).orElse(null))
                    .statesOn(List.of())
                    .ownersOn(List.of())
                    .endingBy(horizon)
                    .superficialLossPeriodDays(superficialLossPeriodDays)
                    .build());
            var losses = from.map(c -> c.merged(answer.losses())).orElse(answer.losses());
            return answer.toBuilder().losses(losses).build();
        }
        var statesOn = new TreeSet<>(List.of(on.opensOn()));
        if (known(on.heldOn(), horizon, superficialLossPeriodDays)) {
            statesOn.add(on.heldOn());
        }
        if (advance) {
            statesOn.add(target);
        }
        var answer = property.realizations(PropertyTrades.RealizationsInputs.builder()
                .affiliation(affiliation)
                .windingUps(windingUp)
                .capitalPropertyCache(capitalPropertyCache)
                .opening(from.map(Checkpoint::opening).orElse(null))
                .statesOn(List.copyOf(statesOn))
                .ownersOn(List.of(on.heldOn()))
                .endingBy(horizon)
                .superficialLossPeriodDays(superficialLossPeriodDays)
                .build());
        var losses = from.map(c -> c.merged(answer.losses())).orElse(answer.losses());
        if (advance) {
            checkpoints.put(target, Checkpoint.of(target, losses, sources, this::taxYear, superficialLossPeriodDays));
            while (checkpoints.size() > CHECKPOINTS_KEPT) {
                checkpoints.pollFirstEntry();
            }
        }
        return answer.toBuilder().losses(losses).build();
    }

    /**
     * Whether a suspended loss's state at the end of the day is known with the trades to {@code horizon}: once they
     * reach 30 days past it (a 30-day period begun by then is tested whole).
     */
    static boolean known(LocalDate day, LocalDate horizon, int superficialLossPeriodDays) {
        return !day.isAfter(horizon.minusDays(superficialLossPeriodDays));
    }

    /**
     * A property's suspended losses worked out to the end of a day: each one disposed of by then with its parts
     * realized by then, the opening's state of those still unrealized, and the sources it read through 30 days past it
     * (those of its year and the next).
     *
     * @param openingOf each opening loss's place among {@code worked}
     */
    @Builder(toBuilder = true)
    private record Checkpoint(
            LocalDate through,
            List<CapitalPropertyResponse.SuspendedLoss> worked,
            CapitalPropertyRequests.Opening opening,
            List<Integer> openingOf,
            Map<Segment, PropertyTrades> read,
            Map<Segment, Integer> tradesAt) {

        Checkpoint {
            requireNonNull(through);
            worked = List.copyOf(worked);
            requireNonNull(opening);
            openingOf = List.copyOf(openingOf);
            read = Map.copyOf(read);
            tradesAt = Map.copyOf(tradesAt);
        }

        static Checkpoint of(
                LocalDate through,
                List<CapitalPropertyResponse.SuspendedLoss> losses,
                Map<Segment, PropertyTrades> sources,
                Function<Segment, TaxYear> taxYear,
                int superficialLossPeriodDays) {
            var worked = new ArrayList<CapitalPropertyResponse.SuspendedLoss>();
            var opening = new ArrayList<CapitalPropertyRequest.SuspendedLoss>();
            var openingOf = new ArrayList<Integer>();
            for (var loss : losses) {
                if (loss.disposedOn().isAfter(through)) {
                    continue;
                }
                loss.states().stream()
                        .filter(s -> s.findUnrealized()
                                .filter(u -> u.getThrough().equals(through))
                                .isPresent())
                        .findFirst()
                        .ifPresent(state -> {
                            opening.add(state);
                            openingOf.add(worked.size());
                        });
                worked.add(loss.toBuilder()
                        .realizations(loss.realizations().stream()
                                .filter(r -> !r.date().isAfter(through))
                                .toList())
                        .states(List.of())
                        .build());
            }
            var read = new HashMap<Segment, PropertyTrades>();
            var tradesAt = new HashMap<Segment, Integer>();
            LocalDate readTo = readTo(through, superficialLossPeriodDays);
            sources.forEach((segment, trades) -> {
                if (read(segment, readTo, taxYear)) {
                    read.put(segment, trades);
                    tradesAt.put(segment, trades.trades());
                }
            });
            return Checkpoint.builder()
                    .through(through)
                    .worked(worked)
                    .opening(CapitalPropertyRequests.Opening.builder()
                            .through(through)
                            .losses(opening)
                            .build())
                    .openingOf(openingOf)
                    .read(read)
                    .tradesAt(tradesAt)
                    .build();
        }

        /**
         * Whether a state at the end of the day reads the segment's trades: its 30-day periods' trades, and those of
         * the 30 days after a sale on it (its substitutes), so each segment whose year begins by then.
         */
        static boolean read(Segment segment, LocalDate readTo, Function<Segment, TaxYear> taxYear) {
            return !taxYear.apply(segment).start().isAfter(readTo);
        }

        /** The last day whose trades a state at the end of {@code through} reads. */
        static LocalDate readTo(LocalDate through, int superficialLossPeriodDays) {
            return through.plusDays(superficialLossPeriodDays + 1L);
        }

        /** Whether the sources it read are those now, unchanged. */
        boolean holds(
                Map<Segment, PropertyTrades> sources,
                Function<Segment, TaxYear> taxYear,
                int superficialLossPeriodDays) {
            LocalDate readTo = readTo(through, superficialLossPeriodDays);
            int count = 0;
            for (var entry : sources.entrySet()) {
                if (!read(entry.getKey(), readTo, taxYear)) {
                    continue;
                }
                count++;
                Integer at = tradesAt.get(entry.getKey());
                if (read.get(entry.getKey()) != entry.getValue()
                        || at == null
                        || at != entry.getValue().trades()) {
                    return false;
                }
            }
            return count == read.size();
        }

        /**
         * Its worked losses with the parts the calculator realized after it for those it carried in (the response's
         * first), and those disposed of after it.
         */
        List<CapitalPropertyResponse.SuspendedLoss> merged(List<CapitalPropertyResponse.SuspendedLoss> answered) {
            var losses = new ArrayList<>(worked);
            for (int i = 0; i < openingOf.size(); i++) {
                var was = losses.get(openingOf.get(i));
                var now = answered.get(i);
                var realizations = new ArrayList<>(was.realizations());
                realizations.addAll(now.realizations());
                losses.set(
                        openingOf.get(i),
                        now.toBuilder().realizations(realizations).build());
            }
            losses.addAll(answered.subList(openingOf.size(), answered.size()));
            return losses;
        }
    }

    /**
     * A suspended loss to realize: the corporation's own, or one a s. 88(1) subsidiary's winding-up passed to it.
     *
     * @param from the first day a 30-day period can begin for it: the day it was passed on
     */
    @Builder(toBuilder = true)
    private record Pending(
            PropertyTrades.Suspended loss, @Nullable CorporationId passedTo, LocalDate from) {

        Pending {
            requireNonNull(loss);
            requireNonNull(from);
        }

        Optional<CorporationId> findPassedTo() {
            return Optional.ofNullable(passedTo);
        }
    }

    /**
     * The losses still suspended that the subsidiaries wound up into a corporation (s. 88(1)) by the year passed to it,
     * theirs and those passed to them, from the day each winding-up began. A subsidiary closing in the year is asked
     * first, so its own year's trades are in.
     */
    private List<Pending> passedTo(CorporationId parent, TaxYear parentYear) {
        var passed = new ArrayList<Pending>();
        windingUp.forEach((subsidiary, winding) -> {
            if (winding.findInto().filter(parent::equals).isEmpty()) {
                return;
            }
            LocalDate day = winding.day();
            if (day.isAfter(parentYear.end())) {
                return;
            }
            if (parentYear.contains(day)) {
                for (var entry : published.entrySet()) {
                    var seg = entry.getKey();
                    if (subsidiary.equals(seg.corporation()) && taxYear(seg).contains(day)) {
                        denied(seg, entry.getValue());
                        break;
                    }
                }
            }
            passing.getOrDefault(subsidiary, List.of())
                    .forEach(
                            loss -> passed.add(loss.toBuilder().passedTo(parent).build()));
        });
        return passed;
    }

    /**
     * A corporation's losses still suspended at the year end (s. 40(3.4)(b)): those its return for the year, as last
     * worked out (filed, or reworked in the 30 days after its year end), doesn't find realized by then, those its
     * s. 88(1) subsidiaries' winding-up passed to it among them. A winding-up begun after it would realize them
     * ((v)(B)), but one into a parent under s. 88(1).
     */
    @Override
    public List<SuspendedLoss> suspendedAtEnd(CorporationId corporation, Year year) {
        return stillSuspended.getOrDefault(corpSegment(corporation, year), List.of());
    }

    @Override
    public List<SuspendedLoss> suspendedAtEnd(CorporationId corporation, TaxYear taxYear) {
        return stillSuspended.getOrDefault(corpSegment(corporation, taxYear), List.of());
    }

    /**
     * A s. 88(1) subsidiary's losses still suspended as its winding-up into its parent began (s. 88(1)), in the
     * year it began: the parent's from then (88(1)(e.2), 87(2)(g.3)), and none of its own at the year end.
     */
    @Override
    public List<SuspendedLoss> passedOn(CorporationId corporation, Year year) {
        return passedOn(corporation, taxYear(corpSegment(corporation, year)));
    }

    @Override
    public List<SuspendedLoss> passedOn(CorporationId corporation, TaxYear taxYear) {
        boolean closes = Optional.ofNullable(windingUp.get(corporation))
                .filter(w -> w.findInto().isPresent() && taxYear.contains(w.day()))
                .isPresent();
        return closes ? passedOn.getOrDefault(corporation, List.of()) : List.of();
    }

    private PropertyTrades.Denied matched(Segment live, PropertyTrades trades) {
        if (noLossesIn(trades, live)) {
            return PropertyTrades.Denied.NONE;
        }
        int seen = trades.trades();
        for (var yearMap : publishedByYear
                .subMap(live.year().minusYears(2), true, live.year().plusYears(2), true)
                .values()) {
            for (var entry : yearMap.entrySet()) {
                if (near(entry.getKey(), live)) {
                    seen += entry.getValue().trades();
                }
            }
        }
        var last = deniedCache.get(live);
        if (last != null
                && last.tradesAt() == seen
                && (last.trades() == trades
                        || (last.liveTradesAt() == trades.trades()
                                && last.liveMetadataAt() == trades.metadataVersion()
                                && last.trades().trades() == last.liveTradesAt()
                                && last.trades().metadataVersion() == last.liveMetadataAt()
                                && last.trades().sameTrades(trades)))) {
            return last.denied();
        }
        var all = around(live, trades);
        var year = taxYear(live);
        var denied = all.denied(PropertyTrades.DeniedInputs.builder()
                .first(year.start())
                .last(year.end())
                .affiliation(affiliation)
                .own(trades.accounts())
                .windingUps(windingUp)
                .capitalPropertyCache(capitalPropertyCache)
                .superficialLossPeriodDays(superficialLossPeriodDays)
                .build());
        deniedCache.put(
                live,
                Cached.builder()
                        .live(live)
                        .trades(trades)
                        .tradesAt(seen)
                        .liveTradesAt(trades.trades())
                        .liveMetadataAt(trades.metadataVersion())
                        .denied(denied)
                        .build());
        return denied;
    }

    /**
     * The household's Schedule 3 for {@code year} as the capital property calculator gives it from the year's trades
     * (from 30 days before it, the holdings then): asked once, at filing; a year with no loss to test asks with the
     * trades alone (nothing to deny, so no holdings or affiliations).
     */
    public List<CapitalPropertyResponse.Schedule3> householdSchedule3(Year year, PropertyTrades trades) {
        if (trades.trades() == 0) {
            return List.of();
        }
        var live = Segment.builder().year(year).build();
        var all = around(live, trades);
        var request = new CapitalPropertyRequests(
                all,
                affiliation,
                windingUp,
                CapitalPropertyRequests.Opening.builder()
                        .through(year.atDay(1).minusDays(1))
                        .losses(List.of())
                        .build(),
                List.of(),
                List.of(),
                noLossesIn(all, live),
                null,
                superficialLossPeriodDays);
        return capitalPropertyCache.answer(request.request()).schedule3().stream()
                .filter(s -> s.year().equals(year))
                .toList();
    }

    /**
     * A corporation's gains and losses for {@code year} from its trades (on shares, bonds and other property), at the
     * cent, as the capital property calculator gives them beside its Schedule 6 (schedules): the law's figure, whose
     * lines A, C and D are in dollars.
     */
    @Override
    public Money corporationSchedule6Gains(CorporationId corporation, Year year, PropertyTrades trades) {
        return corporationSchedule6(corporation, year, trades)
                .map(CapitalPropertyResponse.Schedule6::capitalGainsOrLosses)
                .orElse(Money.ZERO);
    }

    @Override
    public Money corporationSchedule6Gains(CorporationId corporation, TaxYear taxYear, PropertyTrades trades) {
        return corporationSchedule6(corporation, taxYear, trades)
                .map(CapitalPropertyResponse.Schedule6::capitalGainsOrLosses)
                .orElse(Money.ZERO);
    }

    /** A corporation's Schedule 6 for {@code year} from its trades as the capital property calculator gives it. */
    @Override
    public Optional<CapitalPropertyResponse.Schedule6> corporationSchedule6(
            CorporationId corporation, Year year, PropertyTrades trades) {
        return corporationSchedule6(corpSegment(corporation, year), trades);
    }

    @Override
    public Optional<CapitalPropertyResponse.Schedule6> corporationSchedule6(
            CorporationId corporation, TaxYear taxYear, PropertyTrades trades) {
        return corporationSchedule6(corpSegment(corporation, taxYear), trades);
    }

    private Optional<CapitalPropertyResponse.Schedule6> corporationSchedule6(Segment segment, PropertyTrades trades) {
        var corporation = requireNonNull(segment.corporation());
        var ty = taxYear(segment);
        // CapitalPropertyCalculator keys each corporation's Schedule 6 row by its regular taxYearEnd containing the
        // disposition date (CapitalPropertyRequest.Corporation.taxYearEndOf), which matches TaxYear.containing(start).
        var regularEnd = affiliation
                .findTaxYearEnd(corporation)
                .map(end -> TaxYear.containing(ty.start(), end).end())
                .orElseGet(() -> Years.lastDay(Year.from(ty.start())));
        return schedules(segment, trades).stream()
                .flatMap(response -> response.schedule6().stream())
                .filter(s ->
                        s.corporationId().equals(corporation) && s.taxYearEnd().equals(regularEnd))
                .findFirst();
    }

    /**
     * A trust's T3 Schedule 1 lines 3 and 4 for its taxation year ending December 31 of {@code year} (its gains and
     * losses on shares and units, and bonds; not its s. 104(4) day's, Form T1055's) as the capital property calculator
     * gives them (schedules): the plan's deaths are on December 31, so its years are calendar years.
     */
    public Money trustSchedule1Gains(TrustId trust, Year year, PropertyTrades trades) {
        return schedules(Segment.builder().trust(trust).year(year).build(), trades).stream()
                .flatMap(response -> response.t3Schedule1().stream())
                .filter(s -> s.trustId().equals(trust) && s.taxYearEnd().equals(Years.lastDay(year)))
                .findFirst()
                .map(s -> s.sharesGainOrLoss().plus(s.bondsGainOrLoss()))
                .orElse(Money.ZERO);
    }

    /**
     * The capital property calculator's answer for a corporation's or a trust's year from the year's trades (from 30
     * days before it, the holdings then), the trades known to the end of the last year published within a year after
     * it: its suspended losses of the year, and those realized in it (its opening those still suspended at the year's
     * start, as its denied losses were last asked). With no loss to test its schedules are its own dispositions': its
     * trades alone are asked, and none when it disposed of nothing in the year.
     */
    private Optional<CapitalPropertyResponse> schedules(Segment live, PropertyTrades trades) {
        var cached = schedulesCache.get(live);
        if (cached != null && cached.trades() == trades && cached.tradesAt() == trades.trades()) {
            return Optional.of(cached.response());
        }
        // Its openings as these trades leave them.
        denied(live, trades);
        var opening = openings.getOrDefault(live, List.of());
        Year year = live.year();
        var liveYear = taxYear(live);
        LocalDate first = liveYear.start();
        // Another owner's losses change none of its gains while it has none of its own to realize: no loss in the
        // year and none earlier or passed to it by a s. 88(1) winding-up still to realize (realized found none).
        var around = noLossesIn(trades, live) && !openings.containsKey(live) ? null : around(live, trades);
        boolean alone = around == null || (noLossesIn(around, live) && opening.isEmpty());
        if (alone && trades.noDispositionsIn(first, liveYear.end())) {
            return Optional.empty();
        }
        var all = around == null || alone ? trades : around;
        LocalDate known = liveYear.end();
        for (var yearEntry :
                publishedByYear.headMap(year.plusYears(1), true).descendingMap().entrySet()) {
            if (yearEntry.getKey().atMonth(12).atDay(31).isBefore(known)) {
                break;
            }
            for (var segment : yearEntry.getValue().keySet()) {
                LocalDate end = taxYear(segment).end();
                known = end.isAfter(known) ? end : known;
            }
        }
        var request = new CapitalPropertyRequests(
                all,
                affiliation,
                windingUp,
                CapitalPropertyRequests.Opening.builder()
                        .through(first.minusDays(1))
                        .losses(opening)
                        .build(),
                List.of(),
                List.of(),
                alone,
                known,
                superficialLossPeriodDays);
        var response = capitalPropertyCache.answer(request.request());
        schedulesCache.put(
                live,
                SchedulesCached.builder()
                        .live(live)
                        .trades(trades)
                        .tradesAt(trades.trades())
                        .response(response)
                        .build());
        return Optional.of(response);
    }

    /**
     * A trust's loss s. 40(3.4)(a) suspended at its rollout, as the capital property calculator realizes it ((b)(i)):
     * carried in, the trust its transferor, its substituted property the shares distributed ({@code shares}), each
     * year's affiliations through {@code last} given. Each part realized, by its day; none while it stays suspended.
     */
    public List<CapitalPropertyResponse.Realization> rolloutLossRealized(
            TrustId trust, PropertyTrades shares, String security, LocalDate rolledOut, Money loss, Year last) {
        var base = new CapitalPropertyRequests(shares, affiliation, windingUp).request();
        var parties = new LinkedHashSet<PartyId>();
        parties.add(trust);
        base.getPeople().forEach(p -> parties.add(p.getId()));
        base.getCorporations().forEach(c -> parties.add(c.getId()));
        base.getTrusts().forEach(t -> parties.add(t.getId()));
        base.getAccounts().forEach(a -> {
            a.findAcquiredAtDeathById().ifPresent(parties::add);
            a.getAcquiredAtLaterDeaths().forEach(later -> parties.add(later.getAcquiredById()));
        });
        var years = new ArrayList<CapitalPropertyRequest.YearAffiliations>();
        for (Year year = Year.from(rolledOut); !year.isAfter(last); year = year.plusYears(1)) {
            var facts = affiliation.facts(year, parties);
            years.add(facts);
            facts.getSpouses().forEach(s -> {
                parties.add(s.getFirst());
                parties.add(s.getSecond());
            });
            facts.getCorporations().forEach(held -> {
                parties.add(held.getCorporationId());
                held.getShareholders().forEach(h -> parties.add(h.getHolderId()));
            });
            facts.getTrusts().forEach(t -> {
                parties.add(t.getTrustId());
                parties.addAll(t.getMajorityInterestBeneficiaryIds());
                t.getMajorityInterestGroups().forEach(g -> parties.addAll(g.getBeneficiaryIds()));
                parties.addAll(t.getContributorIds());
            });
            facts.getConnectedIndividuals().forEach(c -> {
                parties.add(c.getFirst());
                parties.add(c.getSecond());
            });
        }
        var request = base.toBuilder();
        request.affiliations(years);
        var people = new ArrayList<CapitalPropertyRequest.Person>();
        var corporations = new ArrayList<CapitalPropertyRequest.Corporation>();
        var trusts = new ArrayList<CapitalPropertyRequest.Trust>();
        parties.forEach(party -> {
            party.findPerson()
                    .ifPresent(person -> people.add(CapitalPropertyRequest.Person.builder()
                            .id(person)
                            .dateOfDeath(affiliation.findDateOfDeath(person).orElse(null))
                            .build()));
            party.findCorporation()
                    .ifPresent(corporation -> corporations.add(CapitalPropertyRequest.Corporation.builder()
                            .id(corporation)
                            .taxYearEnd(affiliation.findTaxYearEnd(corporation).orElse(null))
                            .build()));
            party.findTrust()
                    .ifPresent(t -> trusts.add(CapitalPropertyRequest.Trust.builder()
                            .id(t)
                            .lifetimeBeneficiaryDateOfDeath(affiliation
                                    .findLifetimeBeneficiaryDateOfDeath(t)
                                    .orElse(null))
                            .build()));
        });
        request.people(people).corporations(corporations).trusts(trusts);
        var suspendedLoss = CapitalPropertyRequest.SuspendedLoss.builder()
                .transferorId(trust)
                .security(security)
                .disposedOn(rolledOut)
                .loss(loss)
                .build();
        if (base.getSuspendedLosses().isEmpty()) {
            request.suspendedLosses(List.of(suspendedLoss));
        } else {
            var suspendedLosses = new ArrayList<>(base.getSuspendedLosses());
            suspendedLosses.add(suspendedLoss);
            request.suspendedLosses(suspendedLosses);
        }
        return capitalPropertyCache.answer(request.build()).suspendedLosses().stream()
                .filter(s -> s.disposedOn().equals(rolledOut) && s.security().equals(security))
                .flatMap(s -> s.realizations().stream())
                .toList();
    }

    /**
     * A segment's trades with every other published whose days reach within 30 days of it ({@link #near}: the
     * affiliated holders' substitutes), each property disposed of opening with the lots its holder's years before them
     * left (s. 112(3)): found only for one a loss takes dividends of, while the request is built from it, before
     * anything more is published.
     */
    private PropertyTrades around(Segment live, PropertyTrades trades) {
        var all = trades.copy();
        var merged = new ArrayList<Segment>();
        merged.add(live);
        Year first = live.year();
        boolean calendar = yearEnd(live).isEmpty();
        for (var yearMap : publishedByYear
                .subMap(live.year().minusYears(2), true, live.year().plusYears(2), true)
                .values()) {
            for (var entry : yearMap.entrySet()) {
                var segment = entry.getKey();
                if (near(segment, live) && !segment.equals(live)) {
                    all.merge(entry.getValue());
                    merged.add(segment);
                    first = segment.year().isBefore(first) ? segment.year() : first;
                    calendar &= yearEnd(segment).isEmpty();
                }
            }
        }
        // Calendar years all, the lots left before the earliest merged are each holder's before its first.
        Year earliest = first;
        all.carriedFrom(
                calendar
                        ? held -> lotsLeft(held, earliest.minusYears(1))
                        : held -> lotsLeft(
                                held, firstHolding(held, merged, live, trades).minusYears(1)));
        all.dividendsReplayCache(dividendsReplayCache);
        return all;
    }

    /**
     * The earliest year of those merged whose trades hold {@code held}: a property is one holder's, its years that
     * holder's own, so the lots carried in are those its years before the first merged left.
     */
    private Year firstHolding(PropertyTrades.Held held, List<Segment> merged, Segment live, PropertyTrades trades) {
        Year first = live.year();
        for (var segment : merged) {
            var segmentTrades = segment.equals(live) ? trades : published.get(segment);
            if (segment.year().isBefore(first) && segmentTrades != null && segmentTrades.holds(held)) {
                first = segment.year();
            }
        }
        return first;
    }

    /**
     * The lots of {@code held} the published trades through {@code year} left held, each year's replayed from the lots
     * the year before left (s. 112(3)); none where no year through it held it.
     */
    private @Nullable SortedMap<LocalDate, PropertyTrades.Lot> lotsAtCut(
            PropertyTrades base, PropertyTrades.Held held, LocalDate cut) {
        return lotsAtCutCache
                .computeIfAbsent(held, _ -> new HashMap<>())
                .computeIfAbsent(cut, _ -> {
                    base.dividendsReplayCache(dividendsReplayCache);
                    return Optional.ofNullable(base.lotsAt(held, cut));
                })
                .orElse(null);
    }

    private @Nullable SortedMap<LocalDate, PropertyTrades.Lot> lotsLeft(PropertyTrades.Held held, Year year) {
        if (publishedByYear.isEmpty() || year.isBefore(publishedByYear.firstKey())) {
            return null;
        }
        int versionThrough = maxLotsVersionThrough(year);
        var byYear = lotsLeftCache.get(held);
        var last = byYear == null ? null : byYear.get(year);
        if (last != null && last.version == versionThrough) {
            return last.left;
        }
        var opened = lotsLeft(held, year.minusYears(1));
        var yearSegments = publishedByYear.get(year);
        List<PropertyTrades> sources;
        List<Integer> tradesAt;
        if (yearSegments == null || yearSegments.isEmpty()) {
            sources = List.of();
            tradesAt = List.of();
        } else {
            sources = new ArrayList<>();
            tradesAt = new ArrayList<>();
            for (var trades : yearSegments.values()) {
                if (trades.holds(held)) {
                    sources.add(trades);
                    tradesAt.add(trades.trades());
                }
            }
        }
        if (last != null
                && last.sources.equals(sources)
                && last.tradesAt.equals(tradesAt)
                && Objects.equals(last.opened, opened)) {
            last.version = versionThrough;
            return last.left;
        }
        SortedMap<LocalDate, PropertyTrades.Lot> left = opened;
        if (!sources.isEmpty()) {
            var property = PropertyTrades.inProperty(held, sources);
            property.dividendsReplayCache(dividendsReplayCache);
            if (opened != null) {
                property.carried(held, opened);
            }
            left = property.dividendsTaken(held).held();
        }
        lotsLeftCache
                .computeIfAbsent(held, _ -> new HashMap<>())
                .put(year, new LotsLeft(versionThrough, sources, tradesAt, opened, left));
        return left;
    }

    public void householdFiled(Year year, PropertyTrades.Denied denied) {
        used.put(Segment.builder().year(year).build(), denied);
        realizedCache.clear();
    }

    /**
     * What the household's losses of the year deny now, every owner's trades since known, beyond what its return did
     * (none when nothing changed); its return is taken to be reworked with it.
     */
    public PropertyTrades.Denied householdChange(Year year) {
        return change(Segment.builder().year(year).build());
    }

    /**
     * Count of household loss dispositions in {@code year} whose 30-day superficial-loss period has ended before
     * {@code day}.
     */
    public int householdLossesSettledBefore(Year year, LocalDate day) {
        var trades = published.get(Segment.builder().year(year).build());
        return trades == null ? 0 : trades.lossesSettledBefore(day, superficialLossPeriodDays);
    }

    /**
     * Read-only preview of {@link #householdChange(Year)} without marking {@code year} as reworked: used to apply
     * cross-year s. 53(1)(f) cost-base additions as soon as their 30-day windows close in the next year.
     */
    public PropertyTrades.Denied householdPendingChange(Year year) {
        var segment = Segment.builder().year(year).build();
        var trades = published.get(segment);
        if (trades == null || noLossesIn(trades, segment)) {
            return PropertyTrades.Denied.NONE;
        }
        return denied(segment, trades).minus(used.getOrDefault(segment, PropertyTrades.Denied.NONE));
    }

    /** A corporation's year as its T2 took it: the losses it suspended and realized, and its Schedule 6. */
    public void corporationFiled(CorporationId corporation, Year year, PropertyTrades trades) {
        corporationFiled(corpSegment(corporation, year), trades);
    }

    public void corporationFiled(CorporationId corporation, TaxYear taxYear, PropertyTrades trades) {
        corporationFiled(corpSegment(corporation, taxYear), trades);
    }

    private void corporationFiled(Segment segment, PropertyTrades trades) {
        used.put(segment, denied(segment, trades));
        realizedCache.clear();
        publishedVersion++;
        var s6 = corporationSchedule6(segment, trades);
        filedSchedule6.put(
                segment,
                s6.map(CapitalPropertyResponse.Schedule6::capitalGainsOrLosses).orElse(Money.ZERO));
        s6.ifPresent(lines -> filedSchedule6Lines.put(segment, lines));
    }

    /** A corporation's Schedule 6 for {@code year} as its return last took it (filed or reworked); none: none. */
    public Optional<CapitalPropertyResponse.Schedule6> corporationSchedule6Taken(CorporationId corporation, Year year) {
        return Optional.ofNullable(filedSchedule6Lines.get(corpSegment(corporation, year)));
    }

    public Optional<CapitalPropertyResponse.Schedule6> corporationSchedule6Taken(
            CorporationId corporation, TaxYear taxYear) {
        return Optional.ofNullable(filedSchedule6Lines.get(corpSegment(corporation, taxYear)));
    }

    /**
     * What a corporation's gains beside its Schedule 6 for the year give now, every owner's trades since known, beyond
     * what its return took (none when nothing changed), and its losses denied and realized by the day as they moved;
     * its return is taken to be reworked with it.
     */
    public Schedule6Change corporationChange(CorporationId corporation, Year year) {
        return corporationChange(corpSegment(corporation, year));
    }

    public Schedule6Change corporationChange(CorporationId corporation, TaxYear taxYear) {
        return corporationChange(corpSegment(corporation, taxYear));
    }

    private Schedule6Change corporationChange(Segment segment) {
        var denied = change(segment);
        var trades = published.get(segment);
        var costs = costMoved.remove(segment);
        if ((denied.isEmpty() && costs == null) || trades == null) {
            return Schedule6Change.NONE;
        }
        // A sale's cost base found more takes as much off the day's gains for its capital dividends, as a loss
        // realized does.
        var byDay = new TreeMap<>(denied.byDay());
        if (costs != null) {
            costs.forEach((day, cost) -> byDay.merge(day, cost.negate(), Money::plus));
            byDay.values().removeIf(Money::isZero);
        }
        var lines = corporationSchedule6(segment, trades).orElse(null);
        Money now = lines == null ? Money.ZERO : lines.capitalGainsOrLosses();
        Money gains = now.minus(filedSchedule6.getOrDefault(segment, Money.ZERO));
        filedSchedule6.put(segment, now);
        var filed = filedSchedule6Lines.remove(segment);
        if (lines != null) {
            filedSchedule6Lines.put(segment, lines);
        }
        return Schedule6Change.builder()
                .gains(gains)
                .filed(filed)
                .now(lines)
                .byDay(byDay)
                .build();
    }

    /**
     * A corporation's year reworked.
     *
     * @param gains the change in the gains and losses beside Schedule 6, at the cent
     * @param filed its Schedule 6 from the capital property calculator as its return took it (none: none)
     * @param now   and as it is now
     * @param byDay the change in the losses denied (realized: negative) by the day, for its capital dividends' days
     *     (s. 83(2)(a))
     */
    @Builder(toBuilder = true)
    public record Schedule6Change(
            Money gains,
            CapitalPropertyResponse.@Nullable Schedule6 filed,
            CapitalPropertyResponse.@Nullable Schedule6 now,
            SortedMap<LocalDate, Money> byDay) {

        public static final Schedule6Change NONE = Schedule6Change.builder()
                .gains(Money.ZERO)
                .byDay(new TreeMap<>())
                .build();

        public Schedule6Change {
            requireNonNull(gains);
            byDay = unmodifiableSortedMap(new TreeMap<>(byDay));
        }

        public boolean isEmpty() {
            return gains.isZero() && byDay.isEmpty();
        }
    }

    /**
     * What a corporation's return for the year took into its gains of its losses suspended (s. 40(3.4)(a)), less those
     * earlier suspended it realized ((b)): as it was filed, or last reworked.
     */
    public Money corporationSuspended(CorporationId corporation, Year year) {
        return corporationSuspended(corpSegment(corporation, year));
    }

    public Money corporationSuspended(CorporationId corporation, TaxYear taxYear) {
        return corporationSuspended(corpSegment(corporation, taxYear));
    }

    private Money corporationSuspended(Segment segment) {
        var filed = used.get(segment);
        return filed == null ? Money.ZERO : Money.sum(filed.losses().values());
    }

    private PropertyTrades.Denied change(Segment segment) {
        var trades = published.get(segment);
        if (trades == null || (noLossesIn(trades, segment) && !suspendedBefore(segment))) {
            return PropertyTrades.Denied.NONE;
        }
        var now = denied(segment, trades);
        var change = now.minus(used.getOrDefault(segment, PropertyTrades.Denied.NONE));
        if (!change.isEmpty()) {
            used.put(segment, now);
            realizedCache.clear();
            publishedVersion++;
        }
        return change;
    }

    /**
     * Whether a corporation's returns before the year left losses suspended, which the year's trades and the next
     * year's may realize in it (s. 40(3.4)(b): a day near its year end whose 30-day period ends in the next).
     */
    private boolean suspendedBefore(Segment segment) {
        var corporation = segment.corporation();
        if (corporation == null) {
            return false;
        }
        var liveYear = taxYear(segment);
        return !passedTo(corporation, liveYear).isEmpty()
                || used.entrySet().stream()
                        .anyMatch(e -> corporation.equals(e.getKey().corporation())
                                && taxYear(e.getKey()).end().isBefore(liveYear.start())
                                && !e.getValue().suspended().isEmpty());
    }

    /**
     * What the household's denied losses add to other owners' cost bases, by the day they do: a corporation's taken by
     * its year's runs, each added on its day; a trust's on its day, in its next round (its years are worked once a run
     * is done).
     */
    public void forOthers(Map<PropertyTrades.Held, ? extends SortedMap<LocalDate, Money>> toCostBase) {
        toCostBase.forEach((held, days) -> days.forEach((day, amount) -> {
            if (trustAccounts.contains(held.account())) {
                toTrusts.computeIfAbsent(day, _ -> new LinkedHashMap<>()).merge(held, amount, Money::plus);
                return;
            }
            Money left = amount;
            var closed = closedCorporationYear(held.account(), day);
            if (closed != null) {
                // Its year already filed: the sales after the day take their share, its return reworked with them;
                // what's left goes into what's still held as its next year starts.
                var trades = getRequired(published, closed);
                var moved = trades.costMoved(held, day, amount);
                if (!moved.sales().isEmpty()) {
                    if (trades.isShared()) {
                        // Copy before mutating so a frozen PropertyTrades shared via Snapshot.published stays
                        // immutable.
                        trades = replacePublished(closed, trades.copy());
                    } else {
                        publishedByProperty.clear();
                        lotsAtCutCache.clear();
                        publishedVersion++;
                        bumpLotsVersion(closed.year());
                    }
                }
                var targetTrades = trades;
                var more = costMoved.computeIfAbsent(closed, _ -> new TreeMap<>());
                moved.sales()
                        .forEach((sale, saleDays) -> saleDays.forEach((on, cost) -> {
                            targetTrades.costSoldMore(sale, on, cost);
                            more.merge(on, cost, Money::plus);
                            costIntoSales
                                    .computeIfAbsent(closed, _ -> new LinkedHashMap<>())
                                    .merge(sale.account(), cost, Money::plus);
                        }));
                left = moved.left();
                costLeftAtEnd
                        .computeIfAbsent(closed, _ -> new LinkedHashMap<>())
                        .merge(held, left, Money::plus);
                deniedCache.clear();
                schedulesCache.clear();
                realizedCache.clear();
                settledRealizedCache.clear();
            }
            if (!left.isZero()) {
                waiting.computeIfAbsent(held, _ -> new TreeMap<>()).merge(day, left, Money::plus);
            }
        }));
    }

    /**
     * What additions to its cost bases found once a corporation's year had closed (s. 53(1)(f)) left in what it held at
     * that year's end, by holding; none: none.
     */
    public Map<PropertyTrades.Held, Money> costAddedAtEnd(CorporationId corporation, Year year) {
        return Map.copyOf(costLeftAtEnd.getOrDefault(corpSegment(corporation, year), Map.of()));
    }

    public Map<PropertyTrades.Held, Money> costAddedAtEnd(CorporationId corporation, TaxYear taxYear) {
        return Map.copyOf(costLeftAtEnd.getOrDefault(corpSegment(corporation, taxYear), Map.of()));
    }

    /**
     * What additions to its cost bases found once a corporation's year had closed (s. 53(1)(f)) moved into that year's
     * sales' cost bases, by the account sold from: what its gains realized are less by, as its reworked return has
     * them; none: none.
     */
    public Map<AccountId, Money> costMovedIntoSales(CorporationId corporation, Year year) {
        return Map.copyOf(costIntoSales.getOrDefault(corpSegment(corporation, year), Map.of()));
    }

    public Map<AccountId, Money> costMovedIntoSales(CorporationId corporation, TaxYear taxYear) {
        return Map.copyOf(costIntoSales.getOrDefault(corpSegment(corporation, taxYear), Map.of()));
    }

    /** The corporation's year holding {@code day}, already filed, whose trades hold this account, where there's one. */
    private @Nullable Segment closedCorporationYear(AccountId account, LocalDate day) {
        for (var entry : published.entrySet()) {
            var segment = entry.getKey();
            if (segment.corporation() != null
                    && taxYear(segment).contains(day)
                    && filedSchedule6.containsKey(segment)
                    && entry.getValue().accounts().contains(account)) {
                return segment;
            }
        }
        return null;
    }

    /** What the household's superficial losses added to the cost base of what the trusts bought, by the day. */
    public Map<LocalDate, Map<PropertyTrades.Held, Money>> toTrusts() {
        var copy = new TreeMap<LocalDate, Map<PropertyTrades.Held, Money>>();
        toTrusts.forEach((day, held) -> copy.put(day, Map.copyOf(held)));
        return copy;
    }

    /**
     * What waits for these accounts' properties dated before {@code before}, by the day each is added on (the 30-day
     * period's end, s. 53(1)(f)); those dated later wait on for the owner's next year.
     */
    public Map<PropertyTrades.Held, SortedMap<LocalDate, Money>> take(Set<AccountId> accounts, LocalDate before) {
        var taken = new LinkedHashMap<PropertyTrades.Held, SortedMap<LocalDate, Money>>();
        waiting.entrySet().removeIf(entry -> {
            if (!accounts.contains(entry.getKey().account())) {
                return false;
            }
            var due = entry.getValue().headMap(before);
            if (!due.isEmpty()) {
                taken.put(entry.getKey(), unmodifiableSortedMap(new TreeMap<>(due)));
                due.clear();
            }
            return entry.getValue().isEmpty();
        });
        return taken;
    }

    private PropertyTrades replacePublished(Segment segment, PropertyTrades replacement) {
        published.put(segment, replacement);
        publishedByYear
                .computeIfAbsent(segment.year(), _ -> new LinkedHashMap<>())
                .put(segment, replacement);
        publishedList.clear();
        publishedList.addAll(published.values());
        publishedByProperty.clear();
        lotsAtCutCache.clear();
        publishedVersion++;
        bumpLotsVersion(segment.year());
        return replacement;
    }

    public Snapshot snapshot() {
        published.values().forEach(PropertyTrades::freezeForSharing);
        return new Snapshot(
                new LinkedHashMap<>(published),
                copyWaiting(waiting),
                new HashSet<>(trustAccounts),
                copyToTrusts(toTrusts),
                new LinkedHashMap<>(used),
                new HashMap<>(filedSchedule6),
                new HashMap<>(filedSchedule6Lines),
                copySortedMapValues(costMoved),
                copyMapValues(costLeftAtEnd),
                copyMapValues(costIntoSales),
                copyListValues(stillSuspended),
                copyListValues(openings),
                copyListValues(passing),
                copyListValues(passedOn),
                maxPublishedEnd,
                copyCheckpoints(checkpointCache),
                new HashMap<>(settledRealizedCache));
    }

    public void restore(Snapshot snapshot) {
        published.clear();
        published.putAll(snapshot.published);
        waiting.clear();
        snapshot.waiting.forEach((held, byDay) -> waiting.put(held, new TreeMap<>(byDay)));
        trustAccounts.clear();
        trustAccounts.addAll(snapshot.trustAccounts);
        toTrusts.clear();
        toTrusts.putAll(copyToTrusts(snapshot.toTrusts));
        used.clear();
        used.putAll(snapshot.used);
        filedSchedule6.clear();
        filedSchedule6.putAll(snapshot.filedSchedule6);
        filedSchedule6Lines.clear();
        filedSchedule6Lines.putAll(snapshot.filedSchedule6Lines);
        costMoved.clear();
        costMoved.putAll(copySortedMapValues(snapshot.costMoved));
        costLeftAtEnd.clear();
        costLeftAtEnd.putAll(copyMapValues(snapshot.costLeftAtEnd));
        costIntoSales.clear();
        costIntoSales.putAll(copyMapValues(snapshot.costIntoSales));
        stillSuspended.clear();
        stillSuspended.putAll(copyListValues(snapshot.stillSuspended));
        openings.clear();
        openings.putAll(copyListValues(snapshot.openings));
        passing.clear();
        passing.putAll(copyListValues(snapshot.passing));
        passedOn.clear();
        passedOn.putAll(copyListValues(snapshot.passedOn));
        maxPublishedEnd = snapshot.maxPublishedEnd;

        deniedCache.clear();
        schedulesCache.clear();
        realizedCache.clear();
        settledRealizedCache.clear();
        settledRealizedCache.putAll(snapshot.settledRealized);
        askedCache.clear();
        checkpointCache.clear();
        snapshot.checkpoints.forEach((held, byDay) -> checkpointCache.put(held, new TreeMap<>(byDay)));
        lotsLeftCache.clear();
        lotsAtCutCache.clear();
        yearLotsVersion.clear();
        publishedVersion++;

        publishedList.clear();
        publishedList.addAll(published.values());
        publishedByYear.clear();
        published.forEach((segment, trades) -> publishedByYear
                .computeIfAbsent(segment.year(), _ -> new LinkedHashMap<>())
                .put(segment, trades));
        publishedByProperty.clear();
    }

    private static Map<PropertyTrades.Held, NavigableMap<LocalDate, Checkpoint>> copyCheckpoints(
            Map<PropertyTrades.Held, NavigableMap<LocalDate, Checkpoint>> source) {
        var copy = new HashMap<PropertyTrades.Held, NavigableMap<LocalDate, Checkpoint>>(source.size());
        source.forEach((held, byDay) -> copy.put(held, new TreeMap<>(byDay)));
        return copy;
    }

    private static Map<PropertyTrades.Held, NavigableMap<LocalDate, Money>> copyWaiting(
            Map<PropertyTrades.Held, ? extends NavigableMap<LocalDate, Money>> source) {
        var copy = new LinkedHashMap<PropertyTrades.Held, NavigableMap<LocalDate, Money>>(source.size());
        source.forEach((held, byDay) -> copy.put(held, new TreeMap<>(byDay)));
        return copy;
    }

    private static Map<LocalDate, Map<PropertyTrades.Held, Money>> copyToTrusts(
            Map<LocalDate, Map<PropertyTrades.Held, Money>> source) {
        var copy = new TreeMap<LocalDate, Map<PropertyTrades.Held, Money>>();
        source.forEach((day, byHeld) -> copy.put(day, new LinkedHashMap<>(byHeld)));
        return copy;
    }

    private static Map<Segment, SortedMap<LocalDate, Money>> copySortedMapValues(
            Map<Segment, SortedMap<LocalDate, Money>> source) {
        var copy = new HashMap<Segment, SortedMap<LocalDate, Money>>(source.size());
        source.forEach((segment, byDay) -> copy.put(segment, new TreeMap<>(byDay)));
        return copy;
    }

    private static <K, V1, V2> Map<K, Map<V1, V2>> copyMapValues(Map<K, Map<V1, V2>> source) {
        var copy = new HashMap<K, Map<V1, V2>>(source.size());
        source.forEach((key, inner) -> copy.put(key, new LinkedHashMap<>(inner)));
        return copy;
    }

    private static <K, V> Map<K, List<V>> copyListValues(Map<K, List<V>> source) {
        var copy = new HashMap<K, List<V>>(source.size());
        source.forEach((key, list) -> copy.put(key, new ArrayList<>(list)));
        return copy;
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Snapshot {
        private final Map<Segment, PropertyTrades> published;
        private final Map<PropertyTrades.Held, NavigableMap<LocalDate, Money>> waiting;
        private final Set<AccountId> trustAccounts;
        private final Map<LocalDate, Map<PropertyTrades.Held, Money>> toTrusts;
        private final Map<Segment, PropertyTrades.Denied> used;
        private final Map<Segment, Money> filedSchedule6;
        private final Map<Segment, CapitalPropertyResponse.Schedule6> filedSchedule6Lines;
        private final Map<Segment, SortedMap<LocalDate, Money>> costMoved;
        private final Map<Segment, Map<PropertyTrades.Held, Money>> costLeftAtEnd;
        private final Map<Segment, Map<AccountId, Money>> costIntoSales;
        private final Map<Segment, List<SuspendedLoss>> stillSuspended;
        private final Map<Segment, List<CapitalPropertyRequest.SuspendedLoss>> openings;
        private final Map<CorporationId, List<Pending>> passing;
        private final Map<CorporationId, List<SuspendedLoss>> passedOn;
        private final LocalDate maxPublishedEnd;
        private final Map<PropertyTrades.Held, NavigableMap<LocalDate, Checkpoint>> checkpoints;
        private final Map<PropertyTrades.Suspended, LocalDate> settledRealized;
    }
}
