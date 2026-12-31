package com.jagsits.financial.planning.shareholder;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.projector.ClosingFreezeClasses;
import com.jagsits.financial.planning.corporation.projector.CorporateYear;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.corporation.projector.WindUpLosses;
import com.jagsits.financial.planning.event.LifeEvents;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The plan's estate freezes that take effect by its last year, in order. Each freezor (a household taxpayer holding
 * growth shares) gets a part of the freeze's value: its given value by their growth shares, or what their growth
 * shares would get if the corporation wound up at the end of the year before (ShareValues, with the freezes already in
 * effect). Its freezors, and the holders its value is shared among, are those on its day, the first January 1 on or
 * after its date (Shareholders: a rollout's beneficiaries among them).
 */
public final class Freezes {

    private Freezes() {}

    /**
     * The freezes as they took effect.
     *
     * @param years each frozen corporation's preferred shares at each year end from its freeze
     */
    @Builder(toBuilder = true)
    public record Result(
            Map<CorporationId, FrozenShares> frozen,
            Map<CorporationId, Map<Year, CorporateYear.Freeze>> years,
            TablesUsed tables,
            List<Warning> warnings) {

        public Result {
            frozen = unmodifiableMap(new LinkedHashMap<>(frozen));
            years = unmodifiableMap(new LinkedHashMap<>(years));
            requireNonNull(tables);
            warnings = List.copyOf(warnings);
        }

        public Optional<CorporateYear.Freeze> findIn(CorporationId corporationId, Year year) {
            return Optional.ofNullable(
                    years.getOrDefault(corporationId, Map.of()).get(year));
        }
    }

    /**
     * Inputs to {@link #of(Inputs)}.
     *
     * @param paidIn what each corporation paid each taxpayer in a year (funding, dividend incomes, class dividends); a
     *     wasting freeze's payments to the household from its year on redeem the freezors' preferred shares, each one's
     *     own first, an heir's on the shares they inherited; a mixed one's within each year's room, the rest dividends
     */
    @Builder(toBuilder = true)
    public record Inputs(
            CorporateTaxCalculator corporateTax,
            List<Corporation> corporations,
            Set<PersonId> taxpayers,
            Year lastYear,
            List<CorporationsYear> years,
            Function<Year, Map<PersonId, Map<CorporationId, Money>>> paidIn,
            LifeEvents events,
            Market market,
            LawChanges lawChanges,
            WindUpLosses windUpLosses,
            Shareholders shareholders,
            Map<CorporationId, SortedMap<Year, FrozenShares.Redemptions>> redemptions) {

        public static InputsBuilder builder() {
            return new InputsBuilder().redemptions(Map.of());
        }

        public Inputs {
            requireNonNull(corporateTax);
            corporations = List.copyOf(corporations);
            taxpayers = Set.copyOf(taxpayers);
            requireNonNull(lastYear);
            years = List.copyOf(years);
            requireNonNull(paidIn);
            requireNonNull(events);
            requireNonNull(market);
            requireNonNull(lawChanges);
            requireNonNull(windUpLosses);
            requireNonNull(shareholders);
            redemptions = Maps.copyOf(redemptions);
        }
    }

    public static Result of(Inputs request) {
        return of(request, new HashMap<>());
    }

    /**
     * {@code valued}: each freeze's parts as it took effect, by corporation, from an earlier call of the same run (a
     * wind-up at the year end before it, which later years don't change); filled with those this one works out.
     */
    static Result of(Inputs request, Map<CorporationId, Valued> valued) {
        var corporateTax = request.corporateTax();
        var corporations = request.corporations();
        var taxpayers = request.taxpayers();
        var lastYear = request.lastYear();
        var years = request.years();
        var paidIn = request.paidIn();
        var events = request.events();
        var market = request.market();
        var lawChanges = request.lawChanges();
        var windUpLosses = request.windUpLosses();
        var shareholders = request.shareholders();
        var redemptions = request.redemptions();
        // Each year's payments are read once: a wasting freeze's redemptions are summed through each year.
        var paidByYear = new LinkedHashMap<Year, Map<PersonId, Map<CorporationId, Money>>>();
        Function<Year, Map<PersonId, Map<CorporationId, Money>>> paid =
                year -> paidByYear.computeIfAbsent(year, paidIn);
        var warnings = new ArrayList<Warning>();
        corporations.stream()
                .filter(c -> c.findFreeze()
                        .filter(f -> f.getYear().isAfter(lastYear))
                        .isPresent())
                .map(c -> Warning.of(
                        lastYear,
                        "FREEZE_AFTER_PLAN",
                        List.of(c.getId()),
                        String.format(
                                "%s's estate freeze in %s takes effect after the plan ends: it isn't applied",
                                c.displayName(), c.getFreeze().getYear())))
                .forEach(warnings::add);
        var freezing = corporations.stream()
                .filter(c -> c.findFreeze()
                        .filter(f -> !f.getYear().isAfter(lastYear))
                        .isPresent())
                .sorted(comparing(c -> c.getFreeze().getYear()))
                .toList();
        var frozen = new LinkedHashMap<CorporationId, FrozenShares>();
        var byYear = new LinkedHashMap<CorporationId, Map<Year, CorporateYear.Freeze>>();
        TablesUsed tables = TablesUsed.NONE;
        for (var entered : freezing) {
            var freeze = entered.getFreeze();
            Year year = freeze.getYear();
            var corporation = entered.withShareholders(shareholders.on(entered, year.atDay(1)));
            var freezors = corporation.getShareholders().stream()
                    .map(Corporation.Shareholder::getHolderId)
                    .flatMap(party -> party.findPerson().stream())
                    .filter(taxpayers::contains)
                    .distinct()
                    .filter(p -> ShareValues.growthShares(corporation, p).signum() > 0)
                    .toList();
            var parts = new LinkedHashMap<PersonId, Money>();
            var given = freeze.findValue();
            var known = valued.get(corporation.getId());
            if (known != null) {
                parts.putAll(known.parts());
                tables = tables.plus(known.tables());
            } else if (given.isPresent()) {
                BigDecimal total = freezors.stream()
                        .map(p -> ShareValues.growthShares(corporation, p))
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                freezors.forEach(p ->
                        parts.put(p, given.get().times(Ratio.of(ShareValues.growthShares(corporation, p), total))));
            } else {
                Year before = year.minusYears(1);
                var inEffect = new LinkedHashMap<CorporationId, FrozenShares>();
                frozen.forEach((id, f) -> {
                    if (!f.year().isAfter(before)) {
                        var priorRedemptions = redemptionsThrough(redemptions, id, before);
                        inEffect.put(
                                id,
                                f.payouts().redeemsShares()
                                        ? f.toBuilder()
                                                .redeemed(redeemed(id, f, before, paid, events, market)
                                                        .redeemed())
                                                .paidUpCapitalRemoved(priorRedemptions.paidUpCapitalRemoved())
                                                .statedCapitalRemoved(priorRedemptions.statedCapitalRemoved())
                                                .costBaseRemoved(priorRedemptions.costBaseRemoved())
                                                .costBaseAdded(priorRedemptions.costBaseAdded())
                                                .deemedDividends(priorRedemptions.deemedDividends())
                                                .valueLeft(priorRedemptions.valueLeft())
                                                .build()
                                        : f);
                    }
                });
                var values = new ShareValues(
                        corporateTax,
                        shareholders.standingOn(shareholders.on(corporations, year.atDay(1)), year.atDay(1)),
                        yearOf(years, before),
                        year,
                        FrozenShares.on(inEffect, corporations, shareholders, year.atDay(1)),
                        lawChanges,
                        windUpLosses,
                        null);
                freezors.forEach(p -> parts.put(p, values.growthValue(corporation, p)));
                tables = tables.plus(values.tables());
                valued.put(
                        corporation.getId(),
                        Valued.builder().parts(parts).tables(values.tables()).build());
            }
            var frozenShares = new LinkedHashMap<PersonId, BigDecimal>();
            freezors.forEach(p -> frozenShares.put(p, ShareValues.growthShares(corporation, p)));
            var newShares = new LinkedHashMap<PartyId, BigDecimal>();
            var newCostBases = new LinkedHashMap<PartyId, Money>();
            freeze.getShareholders().forEach(h -> {
                newShares.merge(h.getHolderId(), h.getShares(), BigDecimal::add);
                newCostBases.merge(h.getHolderId(), h.getAdjustedCostBase(), Money::plus);
            });
            var shares = FrozenShares.builder()
                    .year(year)
                    .payouts(corporation.getFreezePayouts())
                    .frozen(parts)
                    .frozenShares(frozenShares)
                    .redeemed(Map.of())
                    .newShares(newShares)
                    .newCostBases(newCostBases)
                    .build();
            var frozenOf = ShareValues.frozenOf(corporation, shares);
            Money initialPuc = ShareValues.frozenPaidUpCapitalOf(corporation, frozenOf, _ -> true);
            Money initialStated = ShareValues.frozenStatedCapitalOf(corporation, frozenOf, _ -> true);
            var initialAcb = new LinkedHashMap<PersonId, Money>();
            freezors.forEach(p -> initialAcb.put(p, ShareValues.frozenCostOf(corporation, p, frozenOf)));
            var initialDividends = new LinkedHashMap<PersonId, Dividends>();
            freezors.forEach(p -> initialDividends.put(p, ShareValues.frozenDividendsOf(corporation, p, frozenOf)));
            shares = shares.toBuilder()
                    .initialPaidUpCapital(initialPuc)
                    .initialStatedCapital(initialStated)
                    .initialCostBases(initialAcb)
                    .initialDividends(initialDividends)
                    .build();
            Redemptions redemptionsOf = null;
            if (shares.payouts().redeemsShares()) {
                redemptionsOf = redeemed(corporation.getId(), shares, lastYear, paid, events, market);
                var recorded = redemptionsThrough(redemptions, corporation.getId(), lastYear);
                shares = shares.toBuilder()
                        .redeemed(redemptionsOf.redeemed())
                        .paidUpCapitalRemoved(recorded.paidUpCapitalRemoved())
                        .statedCapitalRemoved(recorded.statedCapitalRemoved())
                        .costBaseRemoved(recorded.costBaseRemoved())
                        .costBaseAdded(recorded.costBaseAdded())
                        .deemedDividends(recorded.deemedDividends())
                        .valueLeft(recorded.valueLeft())
                        .build();
                redemptionsOf
                        .overdrawnIn()
                        .ifPresent(overdrawn -> warnings.add(Warning.of(
                                overdrawn,
                                "FREEZE_OVERDRAWN",
                                List.of(corporation.getId()),
                                String.format(
                                        "%s's payments to the household went past its frozen "
                                                + "preferred shares' value: the rest would need shares the freezors don't hold",
                                        corporation.displayName()))));
            }
            frozen.put(corporation.getId(), shares);
            Money value = Money.sum(shares.frozen().values());
            var each = new LinkedHashMap<Year, CorporateYear.Freeze>();
            var redeemedTotals = redemptionsOf == null ? Map.<Year, Money>of() : redemptionsOf.totalsByYear();
            for (Year y = year; !y.isAfter(lastYear); y = y.plusYears(1)) {
                Money redeemed = redeemedTotals.getOrDefault(y, Money.ZERO);
                each.put(
                        y,
                        CorporateYear.Freeze.builder()
                                .value(value)
                                .redeemed(redeemed)
                                .remaining(value.minus(redeemed))
                                .build());
            }
            byYear.put(corporation.getId(), each);
        }
        return Result.builder()
                .frozen(frozen)
                .years(byYear)
                .tables(tables)
                .warnings(warnings)
                .build();
    }

    @Builder(toBuilder = true)
    private record Redemptions(
            Map<PersonId, Money> redeemed,
            Map<Year, Money> totalsByYear,
            @Nullable Year overdrawn) {

        Redemptions {
            redeemed = unmodifiableMap(new LinkedHashMap<>(redeemed));
            totalsByYear = unmodifiableMap(new LinkedHashMap<>(totalsByYear));
        }

        Optional<Year> overdrawnIn() {
            return Optional.ofNullable(overdrawn);
        }
    }

    private static Redemptions redeemed(
            CorporationId corporationId,
            FrozenShares shares,
            Year through,
            Function<Year, Map<PersonId, Map<CorporationId, Money>>> paid,
            LifeEvents events,
            Market market) {
        return shares.payouts().mixed()
                ? mixed(corporationId, shares, through, paid, events, market)
                : wasted(corporationId, shares, through, paid, events);
    }

    /**
     * A mixed freeze, a year at a time: each freezor's payments redeem their own shares within the year's room (the
     * limit grown to the year, never into the shares kept), the rest dividends on them; an heir's payments, or a
     * survivor's past their own room, those of a freezor who has died, within that one's room. Never overdrawn.
     */
    private static Redemptions mixed(
            CorporationId corporationId,
            FrozenShares shares,
            Year through,
            Function<Year, Map<PersonId, Map<CorporationId, Money>>> paid,
            LifeEvents events,
            Market market) {
        var payouts = shares.payouts();
        var redeemed = new LinkedHashMap<PersonId, Money>();
        var totalsByYear = new LinkedHashMap<Year, Money>();
        Money cumulative = Money.ZERO;
        for (Year year = shares.year(); !year.isAfter(through); year = year.plusYears(1)) {
            var room = new LinkedHashMap<PersonId, Money>();
            for (var entry : shares.frozen().entrySet()) {
                room.put(
                        entry.getKey(),
                        payouts.findRoom(
                                        entry.getValue(),
                                        redeemed.getOrDefault(entry.getKey(), Money.ZERO),
                                        year,
                                        market)
                                .orElse(entry.getValue()));
            }
            Money inherited = Money.ZERO;
            for (var entry : paid.apply(year).entrySet()) {
                Money amount = entry.getValue().getOrDefault(corporationId, Money.ZERO);
                var person = entry.getKey();
                Money own = room.containsKey(person) ? amount.min(getRequired(room, person)) : Money.ZERO;
                if (own.isPositive()) {
                    redeemed.merge(person, own, Money::plus);
                    cumulative = cumulative.plus(own);
                    room.merge(person, own.negate(), Money::plus);
                }
                inherited = inherited.plus(amount.minus(own));
            }
            for (var entry : room.entrySet()) {
                if (events.isAlive(entry.getKey(), year)) {
                    continue;
                }
                Money take = inherited.min(entry.getValue());
                if (take.isPositive()) {
                    redeemed.merge(entry.getKey(), take, Money::plus);
                    cumulative = cumulative.plus(take);
                    inherited = inherited.minus(take);
                }
            }
            totalsByYear.put(year, cumulative);
        }
        return Redemptions.builder()
                .redeemed(redeemed)
                .totalsByYear(totalsByYear)
                .build();
    }

    static Money room(FrozenShares shares, PersonId freezor, Year year, Market market) {
        Money part = shares.frozen().getOrDefault(freezor, Money.ZERO);
        return shares.payouts()
                .findRoom(part, shares.redeemed().getOrDefault(freezor, Money.ZERO), year, market)
                .orElse(part);
    }

    /**
     * corporationId → personId → the most the household's dividends from it pay a living freezor in the year: a
     * classic freeze's dividend rate of their frozen part, and of the parts of freezors who have died (their heirs',
     * shared among the surviving freezors). The freezes in effect by the year; one without a rate limits nothing.
     */
    public static Map<CorporationId, Map<PersonId, Money>> dividendLimits(
            Map<CorporationId, FrozenShares> frozen, LifeEvents events, Year year) {
        var limits = new LinkedHashMap<CorporationId, Map<PersonId, Money>>();
        frozen.forEach((id, shares) -> shares.payouts()
                .findDividendRate()
                .filter(_ -> !shares.year().isAfter(year))
                .ifPresent(rate -> {
                    var alive = shares.frozen().keySet().stream()
                            .filter(p -> events.isAlive(p, year))
                            .toList();
                    if (alive.isEmpty()) {
                        return;
                    }
                    Money inherited = Money.sum(shares.frozen().entrySet().stream()
                            .filter(e -> !alive.contains(e.getKey()))
                            .map(Map.Entry::getValue)
                            .toList());
                    var each = new LinkedHashMap<PersonId, Money>();
                    alive.forEach(p -> each.put(
                            p,
                            getRequired(shares.frozen(), p)
                                    .plus(inherited
                                            .dividedBy(alive.size())
                                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                                    .times(rate)
                                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP)));
                    limits.put(id, each);
                }));
        return limits;
    }

    /**
     * A wasting freeze, a year at a time: each freezor's payments redeem their own shares; the rest (another's, or a
     * freezor's past their own) those of a freezor who has died before the year, as the redemptions do
     * (FreezeRedemptionTracker): a payment to someone holding none of a living freezor's is a dividend, not theirs.
     */
    private static Redemptions wasted(
            CorporationId corporationId,
            FrozenShares shares,
            Year through,
            Function<Year, Map<PersonId, Map<CorporationId, Money>>> paid,
            LifeEvents events) {
        var redeemed = new LinkedHashMap<PersonId, Money>();
        var totalsByYear = new LinkedHashMap<Year, Money>();
        Money cumulative = Money.ZERO;
        Year overdrawn = null;
        Money total = Money.sum(shares.frozen().values());
        Money paidSoFar = Money.ZERO;
        for (Year year = shares.year(); !year.isAfter(through); year = year.plusYears(1)) {
            Money rest = Money.ZERO;
            for (var entry : paid.apply(year).entrySet()) {
                Money amount = entry.getValue().getOrDefault(corporationId, Money.ZERO);
                paidSoFar = paidSoFar.plus(amount);
                var person = entry.getKey();
                Money own = shares.frozen().containsKey(person)
                        ? amount.min(
                                getRequired(shares.frozen(), person).minus(redeemed.getOrDefault(person, Money.ZERO)))
                        : Money.ZERO;
                if (shares.frozen().containsKey(person)) {
                    redeemed.merge(person, own, Money::plus);
                    cumulative = cumulative.plus(own);
                }
                rest = rest.plus(amount.minus(own));
            }
            for (var entry : shares.frozen().entrySet()) {
                if (events.isAlive(entry.getKey(), year)) {
                    continue;
                }
                Money left = entry.getValue()
                        .minus(redeemed.getOrDefault(entry.getKey(), Money.ZERO))
                        .min(rest);
                if (left.isPositive()) {
                    redeemed.merge(entry.getKey(), left, Money::plus);
                    cumulative = cumulative.plus(left);
                    rest = rest.minus(left);
                }
            }
            if (overdrawn == null && paidSoFar.minus(total).isPositive()) {
                overdrawn = year;
            }
            totalsByYear.put(year, cumulative);
        }
        return Redemptions.builder()
                .redeemed(redeemed)
                .totalsByYear(totalsByYear)
                .overdrawn(overdrawn)
                .build();
    }

    /**
     * The share classes and non-corporate holders of a closing corporation whose estate freeze is in effect on its
     * closing day: its frozen class (redemption value less redemptions through the closing day) and its new growth
     * class, with each non-corporate holder's adjusted cost base; a holder dead before the closing's year their heir.
     */
    public static ClosingFreezeClasses closingClasses(
            Corporation corporation,
            FrozenShares frozen,
            Shareholders shareholders,
            LifeEvents events,
            LocalDate closingDay) {
        return ShareValues.closingFreezeClasses(corporation, frozen, shareholders, events, closingDay);
    }

    /** A freeze's parts as it took effect, and the tables its wind-up read. */
    @Builder(toBuilder = true)
    record Valued(Map<PersonId, Money> parts, TablesUsed tables) {

        Valued {
            parts = unmodifiableMap(new LinkedHashMap<>(parts));
            requireNonNull(tables);
        }
    }

    /** What a run's redemptions of the corporation's frozen shares had done by the end of {@code through}. */
    public static FrozenShares.Redemptions redemptionsThrough(
            Map<CorporationId, SortedMap<Year, FrozenShares.Redemptions>> redemptions,
            CorporationId corporationId,
            Year through) {
        var byYear = redemptions.get(corporationId);
        if (byYear == null || byYear.isEmpty()) {
            return FrozenShares.Redemptions.NONE;
        }
        var entry = byYear.headMap(through.plusYears(1));
        var found = entry.isEmpty() ? null : entry.get(entry.lastKey());
        return found == null ? FrozenShares.Redemptions.NONE : found;
    }

    /** The corporations as they stood at the year's end, a freeze valued at it. */
    private static CorporationsYear yearOf(List<CorporationsYear> years, Year year) {
        return years.stream()
                .filter(y -> y.year().equals(year))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No corporations' year " + year + " to value a freeze at"))
                .atYearEnd();
    }
}
