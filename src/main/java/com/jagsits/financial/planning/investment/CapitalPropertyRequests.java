package com.jagsits.financial.planning.investment;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.capital.ShareLoss;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.ReadsTheAmount;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The capital property calculator's request of an owner's trades: each account's owner (a joint account split into
 * each holder's share of it), its registered plans' accounts, each day's purchases and sales of each property (a day's
 * sales before its purchases) and its holding after each day it traded, in dollars as {@link PropertyTrades} counts
 * them, a sale's adjusted cost base what it took off the holding's; each year's affiliations from the year before the
 * first trade to the year after the last, and the corporations' windings-up.
 */
final class CapitalPropertyRequests {

    @Builder(toBuilder = true)
    private record Key(AccountId account, String security) {
        Key {
            requireNonNull(account);
            requireNonNull(security);
        }
    }

    /**
     * A holder's part of an account: the whole of it, or a joint account's holder's share.
     *
     * @param taker who takes it at its holder's death (s. 70(5)(b), 70(6)(d)); a registered plan's, no one (its trust's)
     * @param later who takes it at each later death of the one who took it before
     */
    @Builder(toBuilder = true)
    private record Part(
            AccountId id,
            PartyId owner,
            Rate share,
            @Nullable PartyId taker,
            List<CapitalPropertyRequest.LaterDeath> later) {
        Part {
            requireNonNull(id);
            requireNonNull(owner);
            requireNonNull(share);
            later = List.copyOf(later);
        }
    }

    @Builder(toBuilder = true)
    private record Dated(LocalDate date, int order, CapitalPropertyRequest.Trade trade) {
        Dated {
            requireNonNull(date);
            requireNonNull(trade);
        }
    }

    private final Map<Key, PropertyTrades.Held> held = new HashMap<>();
    /** A joint account's part for each holder: the account it's of. */
    private final Map<AccountId, AccountId> parts = new HashMap<>();
    /** Each request account's owner (ownerOf), asked for every acquisition that may keep a loss suspended. */
    private final Map<AccountId, PartyId> accountOwners = new HashMap<>();

    private final CapitalPropertyRequest request;

    /**
     * Where an earlier request worked the suspended losses out to: their states then, which a request carries in with
     * only the trades it needs since (from 30 days before, for a later sale's substitutes) and the holdings then.
     */
    @Builder(toBuilder = true)
    record Opening(LocalDate through, List<CapitalPropertyRequest.SuspendedLoss> losses) {
        Opening {
            requireNonNull(through);
            losses = List.copyOf(losses);
        }

        LocalDate cut(int superficialLossPeriodDays) {
            return through.minusDays(superficialLossPeriodDays + 1L);
        }
    }

    CapitalPropertyRequests(
            PropertyTrades trades, Affiliation affiliation, Map<CorporationId, TradeRecord.WindingUp> windingUps) {
        this(trades, affiliation, windingUps, null, List.of(), List.of(), false, null, 0);
    }

    /**
     * @param ownersOn    the days each suspended loss's affiliated owners alone are asked of (a day whose state isn't
     *                    known yet)
     * @param tradesAlone no loss to test: the trades without the holdings or the affiliations, which only losses need
     * @param endingBy    the last day the trades are known to (the calculator's thirtyDayPeriodsEndingBy); none: the
     *                    trades given are all there are
     */
    CapitalPropertyRequests(
            PropertyTrades trades,
            Affiliation affiliation,
            Map<CorporationId, TradeRecord.WindingUp> windingUps,
            @Nullable Opening opening,
            List<LocalDate> statesOn,
            List<LocalDate> ownersOn,
            boolean tradesAlone,
            @Nullable LocalDate endingBy,
            int superficialLossPeriodDays) {
        LocalDate cut = opening == null ? LocalDate.MIN : opening.cut(superficialLossPeriodDays);
        var owners = new LinkedHashMap<AccountId, List<Part>>();
        trades.holders().forEach((account, holders) -> {
            var shares = trades.shares().getOrDefault(account, Map.of());
            var takers = trades.untaxed().contains(account) ? Map.<PartyId, PartyId>of() : trades.takers(account);
            if (shares.size() > 1) {
                shares.forEach((holder, share) -> {
                    var part = AccountId.of(account.value() + " " + holder);
                    parts.put(part, account);
                    owners.computeIfAbsent(account, _ -> new ArrayList<>())
                            .add(Part.builder()
                                    .id(part)
                                    .owner(holder)
                                    .share(share)
                                    .taker(takers.get(holder))
                                    .later(laterDeaths(takers, takers.get(holder)))
                                    .build());
                });
            } else {
                holders.stream()
                        .min(comparing(Object::toString))
                        .ifPresent(owner -> owners.put(
                                account,
                                List.of(Part.builder()
                                        .id(account)
                                        .owner(owner)
                                        .share(Rate.ONE)
                                        .taker(takers.get(owner))
                                        .later(laterDeaths(takers, takers.get(owner)))
                                        .build())));
            }
        });
        var parties = new LinkedHashSet<PartyId>();
        owners.values()
                .forEach(list -> list.forEach(part -> {
                    parties.add(part.owner());
                    if (part.taker() != null) {
                        parties.add(part.taker());
                    }
                    part.later().forEach(later -> parties.add(later.getAcquiredById()));
                }));
        var dated = new ArrayList<Dated>();
        var dividendsTaken = new HashMap<PropertyTrades.Held, PropertyTrades.DividendsTaken>();
        boolean hasOwnersSold = trades.hasOwnersSold();
        boolean hasOwnersCostSold = trades.hasOwnersCostSold();
        boolean hasOwnersDeemedSold = trades.hasOwnersDeemedSold();
        boolean hasOwnersDeemedCost = trades.hasOwnersDeemedCost();
        trades.sold().forEach((property, days) -> {
            var parts = owners.getOrDefault(property.account(), List.of());
            if (parts.isEmpty()) {
                return;
            }
            var costDays = trades.costSold().get(property);
            String sec = security(property);
            Map<Part, BigDecimal> shares = null;
            if (parts.size() > 1) {
                shares = LinkedHashMap.newLinkedHashMap(parts.size());
                for (Part part : parts) {
                    shares.put(part, part.share().value());
                }
            }
            var finalShares = shares;
            days.tailMap(cut, false).forEach((day, amount) -> {
                Money dayCost = costDays == null ? Money.ZERO : costDays.getOrDefault(day, Money.ZERO);
                if (parts.size() == 1) {
                    Part part = parts.getFirst();
                    Money proceeds = hasOwnersSold
                            ? trades.ownersSold(property, day, part.owner()).orElse(amount)
                            : amount;
                    if (!proceeds.isPositive()) {
                        return;
                    }
                    Money costBase = hasOwnersCostSold
                            ? trades.ownersCostSold(property, day, part.owner()).orElse(dayCost)
                            : dayCost;
                    dated.add(Dated.builder()
                            .date(day)
                            .order(0)
                            .trade(CapitalPropertyRequest.Disposition.builder()
                                    .date(day)
                                    .accountId(part.id())
                                    .security(sec)
                                    .units(units(proceeds))
                                    .proceeds(proceeds)
                                    .adjustedCostBase(costBase)
                                    .dividendsReceived(
                                            proceeds.isLessThan(costBase)
                                                    ? dividendsReceived(
                                                            trades,
                                                            property,
                                                            day,
                                                            dividendsTaken
                                                                    .computeIfAbsent(property, trades::dividendsTaken)
                                                                    .sold()
                                                                    .get(day),
                                                            proceeds,
                                                            amount)
                                                    : List.of())
                                    .deemedDispositionGain(
                                            proceeds.isLessThan(costBase)
                                                    ? deemedDispositionGain(
                                                            dividendsTaken
                                                                    .computeIfAbsent(property, trades::dividendsTaken)
                                                                    .sold()
                                                                    .get(day),
                                                            proceeds,
                                                            amount)
                                                    : null)
                                    .build())
                            .build());
                    return;
                }
                // A joint sale's proceeds and cost each shared among its holders at the cent, adding up to it.
                var proceedsOf = amount.sharedAmong(requireNonNull(finalShares));
                var costsOf = dayCost.sharedAmong(finalShares);
                for (int i = 0; i < parts.size(); i++) {
                    Part part = parts.get(i);
                    Money proceeds = hasOwnersSold
                            ? trades.ownersSold(property, day, part.owner()).orElse(getRequired(proceedsOf, part))
                            : getRequired(proceedsOf, part);
                    if (!proceeds.isPositive()) {
                        continue;
                    }
                    Money costBase = hasOwnersCostSold
                            ? trades.ownersCostSold(property, day, part.owner()).orElse(getRequired(costsOf, part))
                            : getRequired(costsOf, part);
                    dated.add(Dated.builder()
                            .date(day)
                            .order(0)
                            .trade(CapitalPropertyRequest.Disposition.builder()
                                    .date(day)
                                    .accountId(part.id())
                                    .security(sec)
                                    .units(units(proceeds))
                                    .proceeds(proceeds)
                                    .adjustedCostBase(costBase)
                                    .dividendsReceived(
                                            proceeds.isLessThan(costBase)
                                                    ? dividendsReceived(
                                                            trades,
                                                            property,
                                                            day,
                                                            dividendsTaken
                                                                    .computeIfAbsent(property, trades::dividendsTaken)
                                                                    .sold()
                                                                    .get(day),
                                                            proceeds,
                                                            amount)
                                                    : List.of())
                                    .deemedDispositionGain(
                                            proceeds.isLessThan(costBase)
                                                    ? deemedDispositionGain(
                                                            dividendsTaken
                                                                    .computeIfAbsent(property, trades::dividendsTaken)
                                                                    .sold()
                                                                    .get(day),
                                                            proceeds,
                                                            amount)
                                                    : null)
                                    .build())
                            .build());
                }
            });
        });
        // After the day's sales: deemed immediately before the death (s. 70(5)(a)), or at the s. 104(4) day's end.
        trades.deemedSold().forEach((property, days) -> {
            var parts = owners.getOrDefault(property.account(), List.of());
            if (parts.isEmpty()) {
                return;
            }
            String sec = security(property);
            Map<Part, BigDecimal> shares = null;
            if (parts.size() > 1) {
                shares = LinkedHashMap.newLinkedHashMap(parts.size());
                for (Part part : parts) {
                    shares.put(part, part.share().value());
                }
            }
            var finalShares = shares;
            days.tailMap(cut, false).forEach((day, position) -> {
                if (parts.size() == 1) {
                    Part part = parts.getFirst();
                    Money proceeds = hasOwnersDeemedSold
                            ? trades.ownersDeemedSold(property, day, part.owner())
                                    .orElse(position.value())
                            : position.value();
                    if (!proceeds.isPositive()) {
                        return;
                    }
                    Money costBase = hasOwnersDeemedCost
                            ? trades.ownersDeemedCost(property, day, part.owner())
                                    .orElse(position.costBase())
                            : position.costBase();
                    dated.add(Dated.builder()
                            .date(day)
                            .order(0)
                            .trade(CapitalPropertyRequest.Disposition.builder()
                                    .date(day)
                                    .accountId(part.id())
                                    .security(sec)
                                    .units(units(proceeds))
                                    .proceeds(proceeds)
                                    .adjustedCostBase(costBase)
                                    .atDeath(true)
                                    .dividendsReceived(
                                            proceeds.isLessThan(costBase)
                                                    ? dividendsReceived(
                                                            trades,
                                                            property,
                                                            day,
                                                            dividendsTaken
                                                                    .computeIfAbsent(property, trades::dividendsTaken)
                                                                    .deemed()
                                                                    .get(day),
                                                            proceeds,
                                                            position.value())
                                                    : List.of())
                                    .deemedDispositionGain(
                                            proceeds.isLessThan(costBase)
                                                    ? deemedDispositionGain(
                                                            dividendsTaken
                                                                    .computeIfAbsent(property, trades::dividendsTaken)
                                                                    .deemed()
                                                                    .get(day),
                                                            proceeds,
                                                            position.value())
                                                    : null)
                                    .build())
                            .build());
                    return;
                }
                var proceedsOf = position.value().sharedAmong(requireNonNull(finalShares));
                var costsOf = position.costBase().sharedAmong(finalShares);
                for (Part part : parts) {
                    Money proceeds = hasOwnersDeemedSold
                            ? trades.ownersDeemedSold(property, day, part.owner())
                                    .orElse(getRequired(proceedsOf, part))
                            : getRequired(proceedsOf, part);
                    if (!proceeds.isPositive()) {
                        continue;
                    }
                    Money costBase = hasOwnersDeemedCost
                            ? trades.ownersDeemedCost(property, day, part.owner())
                                    .orElse(getRequired(costsOf, part))
                            : getRequired(costsOf, part);
                    dated.add(Dated.builder()
                            .date(day)
                            .order(0)
                            .trade(CapitalPropertyRequest.Disposition.builder()
                                    .date(day)
                                    .accountId(part.id())
                                    .security(sec)
                                    .units(units(proceeds))
                                    .proceeds(proceeds)
                                    .adjustedCostBase(costBase)
                                    .atDeath(true)
                                    .dividendsReceived(
                                            proceeds.isLessThan(costBase)
                                                    ? dividendsReceived(
                                                            trades,
                                                            property,
                                                            day,
                                                            dividendsTaken
                                                                    .computeIfAbsent(property, trades::dividendsTaken)
                                                                    .deemed()
                                                                    .get(day),
                                                            proceeds,
                                                            position.value())
                                                    : List.of())
                                    .deemedDispositionGain(
                                            proceeds.isLessThan(costBase)
                                                    ? deemedDispositionGain(
                                                            dividendsTaken
                                                                    .computeIfAbsent(property, trades::dividendsTaken)
                                                                    .deemed()
                                                                    .get(day),
                                                            proceeds,
                                                            position.value())
                                                    : null)
                                    .build())
                            .build());
                }
            });
        });
        // A holder's units given at their cost (s. 73(1)): their proceeds that cost, a disposition of its own.
        trades.atCost().forEach((property, days) -> {
            String sec = security(property);
            days.tailMap(cut, false)
                    .forEach((day, byOwner) -> byOwner.forEach((owner, given) ->
                            owners.getOrDefault(property.account(), List.of()).stream()
                                    .filter(part -> part.owner().equals(owner))
                                    .forEach(part -> dated.add(Dated.builder()
                                            .date(day)
                                            .order(0)
                                            .trade(CapitalPropertyRequest.Disposition.builder()
                                                    .date(day)
                                                    .accountId(part.id())
                                                    .security(sec)
                                                    .units(units(given.value()))
                                                    .proceeds(given.costBase())
                                                    .adjustedCostBase(given.costBase())
                                                    .build())
                                            .build()))));
        });
        trades.bought().forEach((property, days) -> {
            var parts = owners.getOrDefault(property.account(), List.of());
            if (parts.isEmpty()) {
                return;
            }
            String sec = security(property);
            days.tailMap(cut, false).forEach((day, amount) -> {
                for (Part part : parts) {
                    Money bought = part.share().equals(Rate.ONE)
                            ? amount
                            : amount.times(part.share()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                    if (bought.isPositive()) {
                        dated.add(Dated.builder()
                                .date(day)
                                .order(1)
                                .trade(CapitalPropertyRequest.Acquisition.builder()
                                        .date(day)
                                        .accountId(part.id())
                                        .security(sec)
                                        .units(units(bought))
                                        .build())
                                .build());
                    }
                }
            });
        });
        dated.sort(comparing(Dated::date).thenComparingInt(Dated::order));
        var deemed = new ArrayList<CapitalPropertyRequest.DeemedGain>();
        trades.deemedGains().forEach((property, days) -> {
            String sec = security(property);
            var parts = owners.getOrDefault(property.account(), List.of());
            if (parts.isEmpty()) {
                return;
            }
            var weights = new LinkedHashMap<AccountId, java.math.BigDecimal>(parts.size());
            parts.forEach(part -> weights.put(part.id(), part.share().value()));
            days.tailMap(cut, false).forEach((day, amount) -> {
                var split = parts.size() == 1 ? Map.of(parts.getFirst().id(), amount) : amount.sharedAmong(weights);
                for (Part part : parts) {
                    deemed.add(CapitalPropertyRequest.DeemedGain.builder()
                            .accountId(part.id())
                            .security(sec)
                            .date(day)
                            .amount(split.getOrDefault(part.id(), Money.ZERO))
                            .build());
                }
            });
        });
        var builder = CapitalPropertyRequest.builder();
        var tradeList = new ArrayList<CapitalPropertyRequest.Trade>(dated.size());
        dated.forEach(d -> tradeList.add(d.trade()));
        builder.trades(tradeList);
        var holdings = new ArrayList<CapitalPropertyRequest.Holding>();
        (tradesAlone ? Map.<PropertyTrades.Held, NavigableMap<LocalDate, Money>>of() : trades.positions())
                .forEach((property, days) -> {
                    for (Part part : owners.getOrDefault(property.account(), List.of())) {
                        if (opening != null) {
                            holdings.add(CapitalPropertyRequest.Holding.builder()
                                    .accountId(part.id())
                                    .security(security(property))
                                    .date(cut)
                                    .units(unitsAt(trades, property, part.share(), cut))
                                    .build());
                        }
                        boolean whole = part.share().equals(Rate.ONE);
                        String sec = security(property);
                        days.tailMap(cut, false)
                                .forEach((day, value) -> holdings.add(CapitalPropertyRequest.Holding.builder()
                                        .accountId(part.id())
                                        .security(sec)
                                        .date(day)
                                        .units(
                                                whole
                                                        ? units(value.atLeastZero())
                                                        : units(value.atLeastZero())
                                                                .multiply(part.share()
                                                                        .value()))
                                        .build()));
                    }
                });
        builder.holdings(holdings);
        var typed = new HashSet<String>();
        var properties = new ArrayList<CapitalPropertyRequest.Property>();
        trades.types().forEach((property, type) -> {
            String security = security(property);
            if (typed.add(security)) {
                properties.add(CapitalPropertyRequest.Property.builder()
                        .security(security)
                        .type(type)
                        .build());
            }
        });
        builder.properties(properties);
        var accounts = new ArrayList<CapitalPropertyRequest.Account>();
        owners.forEach((account, list) -> list.forEach(part -> accounts.add(CapitalPropertyRequest.Account.builder()
                .id(part.id())
                .ownerId(part.owner())
                .registered(trades.untaxed().contains(account))
                .acquiredAtDeathById(part.taker())
                .acquiredAtLaterDeaths(part.later())
                .build())));
        builder.accounts(accounts);
        var affiliations = new ArrayList<CapitalPropertyRequest.YearAffiliations>();
        LocalDate lastTraded = lastTraded(trades);
        if (!tradesAlone
                && (!dated.isEmpty()
                        || (opening != null
                                && (!lastTraded.equals(LocalDate.MIN)
                                        || !opening.losses().isEmpty())))) {
            Year first =
                    Year.from(opening != null ? cut : dated.getFirst().date()).minusYears(1);
            Year last = Year.from(opening == null ? dated.getLast().date() : lastTraded.isAfter(cut) ? lastTraded : cut)
                    .plusYears(1);
            for (Year year = first; !year.isAfter(last); year = year.plusYears(1)) {
                var facts = affiliation.facts(year, parties);
                facts.getSpouses().forEach(s -> {
                    parties.add(s.getFirst());
                    parties.add(s.getSecond());
                });
                facts.getCorporations().forEach(held -> {
                    parties.add(held.getCorporationId());
                    held.getShareholders().forEach(h -> parties.add(h.getHolderId()));
                });
                facts.getTrusts().forEach(trust -> {
                    parties.add(trust.getTrustId());
                    parties.addAll(trust.getMajorityInterestBeneficiaryIds());
                    trust.getMajorityInterestGroups().forEach(g -> parties.addAll(g.getBeneficiaryIds()));
                    parties.addAll(trust.getContributorIds());
                });
                affiliations.add(facts);
            }
        }
        builder.affiliations(affiliations);
        var windingUpList = new ArrayList<CapitalPropertyRequest.WindingUp>(windingUps.size());
        windingUps.forEach((corporation, windingUp) -> {
            var request = windingUp.request();
            parties.add(corporation);
            request.getShareholders().forEach(h -> parties.add(h.getHolderId()));
            request.getNotAtArmsLength().forEach(entry -> {
                parties.add(entry.getCorporationId());
                parties.addAll(entry.getPersonIds());
            });
            windingUpList.add(request);
        });
        builder.windingUps(windingUpList);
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
                    .ifPresent(trust -> trusts.add(CapitalPropertyRequest.Trust.builder()
                            .id(trust)
                            .lifetimeBeneficiaryDateOfDeath(affiliation
                                    .findLifetimeBeneficiaryDateOfDeath(trust)
                                    .orElse(null))
                            .build()));
        });
        builder.people(people).corporations(corporations).trusts(trusts);
        if (opening != null) {
            builder.suspendedLosses(opening.losses()).lossesWorkedOutThrough(opening.through());
        }
        builder.deemedGains(deemed);
        builder.statesOn(statesOn);
        builder.affiliatedOwnersOn(ownersOn);
        builder.thirtyDayPeriodsEndingBy(endingBy);
        this.request = builder.build();
        request.getAccounts().forEach(a -> accountOwners.putIfAbsent(a.getId(), a.getOwnerId()));
    }

    /**
     * Who takes the part at each later death: the one who took it at the death before dies too, and their taker takes
     * it (s. 70(5)(b), 70(6)(d) at that death).
     */
    private static List<CapitalPropertyRequest.LaterDeath> laterDeaths(
            Map<PartyId, PartyId> takers, @Nullable PartyId taker) {
        var later = new ArrayList<CapitalPropertyRequest.LaterDeath>();
        var seen = new HashSet<PartyId>();
        for (PartyId deceased = taker; deceased != null && seen.add(deceased); ) {
            PartyId next = takers.get(deceased);
            var person = deceased.findPerson();
            if (next == null || person.isEmpty()) {
                break;
            }
            later.add(CapitalPropertyRequest.LaterDeath.builder()
                    .deceasedId(person.get())
                    .acquiredById(next)
                    .build());
            deceased = next;
        }
        return later;
    }

    /**
     * A holder's part's units of a property at the end of a day, as the calculator counts them from every trade: its
     * last holding by then (its share of the position, unrounded, as each holding's units are), and what was bought and
     * sold on the days after it (its part of each trade at the cent, as the trades' units are).
     */
    private static BigDecimal unitsAt(PropertyTrades trades, PropertyTrades.Held property, Rate share, LocalDate day) {
        var held = trades.positions().getOrDefault(property, EMPTY).floorEntry(day);
        LocalDate from = held == null ? LocalDate.MIN : held.getKey();
        Money traded = Money.ZERO;
        for (Money sold : trades.sold()
                .getOrDefault(property, EMPTY)
                .subMap(from, false, day, true)
                .values()) {
            Money part = sold.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            if (part.isPositive()) {
                traded = traded.minus(part);
            }
        }
        for (Money bought : trades.bought()
                .getOrDefault(property, EMPTY)
                .subMap(from, false, day, true)
                .values()) {
            Money part = bought.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            if (part.isPositive()) {
                traded = traded.plus(part);
            }
        }
        BigDecimal units = held == null
                ? BigDecimal.ZERO
                : units(held.getValue().atLeastZero()).multiply(share.value());
        return units.add(units(traded));
    }

    /** A value's units: a dollar of the property's value each, as the calculator counts the trades and holdings. */
    @ReadsTheAmount("a count: a value's units, a dollar each")
    private static BigDecimal units(Money value) {
        return value.amount();
    }

    private static final NavigableMap<LocalDate, Money> EMPTY = Collections.emptyNavigableMap();

    /** The last day the property traded, none: {@code MIN}. */
    private static LocalDate lastTraded(PropertyTrades trades) {
        LocalDate last = LocalDate.MIN;
        for (var days : List.of(trades.sold(), trades.bought())) {
            for (var byDay : days.values()) {
                if (!byDay.isEmpty() && byDay.lastKey().isAfter(last)) {
                    last = byDay.lastKey();
                }
            }
        }
        for (var byDay : trades.atCost().values()) {
            if (!byDay.isEmpty() && byDay.lastKey().isAfter(last)) {
                last = byDay.lastKey();
            }
        }
        for (var byDay : trades.deemedSold().values()) {
            if (!byDay.isEmpty() && byDay.lastKey().isAfter(last)) {
                last = byDay.lastKey();
            }
        }
        return last;
    }

    CapitalPropertyRequest request() {
        return request;
    }

    /** Whose property a request's account holds: its owner, or a joint account's holder of the part. */
    PartyId ownerOf(AccountId requested) {
        return getRequired(accountOwners, requested);
    }

    /** The plan's account a request's account is, or is a holder's part of. */
    AccountId account(AccountId requested) {
        return parts.getOrDefault(requested, requested);
    }

    /** A named security is the same property in every account; a holding that names none, its own account's. */
    static String securityKey(PropertyTrades.Held property) {
        return property.security() != null
                ? property.security()
                : "holding " + requireNonNull(property.holding()) + " in " + property.account();
    }

    String security(PropertyTrades.Held property) {
        String security = securityKey(property);
        held.putIfAbsent(
                Key.builder().account(property.account()).security(security).build(), property);
        return security;
    }

    PropertyTrades.Held held(AccountId account, String security) {
        return Optional.ofNullable(held.get(
                        Key.builder().account(account).security(security).build()))
                .orElseGet(() -> PropertyTrades.Held.builder()
                        .account(account)
                        .security(security)
                        .build());
    }

    /**
     * s. 112(3): the taxable and capital dividends received on the shares a holder's part of a disposition at a loss
     * took (its part of {@code taken}, the disposition's, by its proceeds' part of the whole), each with the day those
     * shares were acquired (s. 112(3.01)(b)) and whether the owner held 5% or less of each class of their issuer ((a));
     * a trust's taxable dividends designated to a corporation apart (s. 112(3.2)(b), its (3.31), (3.32) tests the same
     * facts: the plan's holdings of a public corporation are the trust's, its beneficiaries' and their persons' alike);
     * none on a property that isn't a share or a registered plan's. Those the 365 days tell alike are merged into
     * buckets directly.
     */
    private static List<CapitalPropertyRequest.DividendReceived> dividendsReceived(
            PropertyTrades trades,
            PropertyTrades.Held property,
            LocalDate disposed,
            @Nullable List<PropertyTrades.OnShares> taken,
            Money proceeds,
            Money whole) {
        if (taken == null
                || !whole.isPositive()
                || trades.untaxed().contains(property.account())
                || trades.types().getOrDefault(property, CapitalPropertyRequest.Property.Type.SHARE)
                        != CapitalPropertyRequest.Property.Type.SHARE) {
            return List.of();
        }
        boolean fivePercentOrLess = !trades.moreThanFivePercent(property);
        @Nullable Boolean lessThanFivePercent = null;
        var buckets = new DividendBuckets();
        for (var onShares : taken) {
            boolean hasTaxable = onShares.taxable().isPositive();
            boolean hasCapital = onShares.capital().isPositive();
            boolean hasDesignated = onShares.designated().isPositive();
            if (!hasTaxable && !hasCapital && !hasDesignated) {
                continue;
            }
            @Nullable LocalDate ownedSince = onShares.ownedSince();
            int baseBucket = (ShareLoss.ownedThroughout(ownedSince, disposed) ? 2 : 0)
                    | (ShareLoss.ownedThroughoutToTheEndOf(ownedSince, disposed) ? 1 : 0);
            if (hasTaxable) {
                Money amount =
                        onShares.taxable().proRata(proceeds, whole).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                if (amount.isPositive()) {
                    buckets.accumulate(baseBucket, amount, ownedSince);
                }
            }
            if (hasCapital) {
                Money amount =
                        onShares.capital().proRata(proceeds, whole).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                if (amount.isPositive()) {
                    buckets.accumulate(4 + baseBucket, amount, ownedSince);
                }
            }
            if (hasDesignated) {
                Money designated =
                        onShares.designated().proRata(proceeds, whole).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                if (designated.isPositive()) {
                    buckets.accumulate(8 + baseBucket, designated, ownedSince);
                }
            }
        }
        if (buckets.count == 0) {
            return List.of();
        }
        var result = new ArrayList<CapitalPropertyRequest.DividendReceived>(buckets.count);
        for (int i = 0; i < buckets.count; i++) {
            int bucket = buckets.order[i];
            int kindBucket = bucket >>> 2;
            Money amount = requireNonNull(buckets.amounts[bucket]);
            if (kindBucket == 0) {
                result.add(CapitalPropertyRequest.DividendReceived.builder()
                        .kind(CapitalPropertyRequest.DividendReceived.Kind.TAXABLE)
                        .amount(amount)
                        .ownedSince(buckets.ownedSinces[bucket])
                        .fivePercentOrLessOfEachClassOwned(fivePercentOrLess)
                        .build());
            } else if (kindBucket == 1) {
                result.add(CapitalPropertyRequest.DividendReceived.builder()
                        .kind(CapitalPropertyRequest.DividendReceived.Kind.CAPITAL)
                        .amount(amount)
                        .ownedSince(buckets.ownedSinces[bucket])
                        .fivePercentOrLessOfEachClassOwned(fivePercentOrLess)
                        .build());
            } else {
                if (lessThanFivePercent == null) {
                    lessThanFivePercent = trades.lessThanFivePercent(property);
                }
                // (a)(ii)(C)'s "less than 5%": not more than 5% and not exactly 5% (exactlyFivePercentOfAClassOwned).
                result.add(CapitalPropertyRequest.DividendReceived.builder()
                        .kind(CapitalPropertyRequest.DividendReceived.Kind.TAXABLE)
                        .amount(amount)
                        .ownedSince(buckets.ownedSinces[bucket])
                        .fivePercentOrLessOfEachClassOwned(fivePercentOrLess)
                        .lessThanFivePercentOfEachClassOwned(lessThanFivePercent)
                        .designatedToACorporationPartnershipOrTrust(true)
                        .build());
            }
        }
        return List.copyOf(result);
    }

    /**
     * Merges a lot's dividend into its bucket, taking those alike but for the day their shares were acquired together
     * where s. 112(3.01)(b)'s 365 days (and (3.31)(b)'s, ending with a s. 104(4) day) tell those days alike: one
     * dividend of their amounts, on the latest of the days (ownedSince, "the latest, acquired on several").
     */
    private static final class DividendBuckets {
        private final @Nullable Money[] amounts = new Money[12];
        private final @Nullable LocalDate[] ownedSinces = new LocalDate[12];
        private final int[] order = new int[12];
        private int count;

        void accumulate(int bucket, Money amount, @Nullable LocalDate ownedSince) {
            Money existing = amounts[bucket];
            if (existing == null) {
                amounts[bucket] = amount;
                ownedSinces[bucket] = ownedSince;
                order[count++] = bucket;
                return;
            }
            amounts[bucket] = existing.plus(amount);
            ownedSinces[bucket] = latest(ownedSinces[bucket], ownedSince);
        }
    }

    private static @Nullable LocalDate latest(@Nullable LocalDate a, @Nullable LocalDate b) {
        return a == null || b == null ? null : a.isAfter(b) ? a : b;
    }

    /**
     * s. 112(3.3)(a)(iii)(B): of the shares a holder's part of a disposition at a loss took, those a trust acquired
     * because of s. 104(4) at a day before the plan, its gain on them from that day (their part of {@code taken}'s, by
     * its proceeds' part of the whole), at the cent; null where it took none, so (3.2) applies. Shares of one
     * disposition taken together, as their dividends are (a convention, docs/model/capital-property.md).
     */
    static @Nullable Money deemedDispositionGain(
            @Nullable List<PropertyTrades.OnShares> taken, Money proceeds, Money whole) {
        if (taken == null || !whole.isPositive()) {
            return null;
        }
        WorkingMoney sum = null;
        for (var onShares : taken) {
            var gain = onShares.findDeemedGain().orElse(null);
            if (gain != null) {
                sum = sum == null ? gain : sum.plus(gain);
            }
        }
        return sum == null ? null : sum.proRata(proceeds, whole).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }
}
