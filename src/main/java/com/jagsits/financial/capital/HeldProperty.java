package com.jagsits.financial.capital;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyRequest.Account;
import com.jagsits.financial.capital.CapitalPropertyRequest.Disposition;
import com.jagsits.financial.capital.CapitalPropertyRequest.Holding;
import com.jagsits.financial.capital.CapitalPropertyRequest.Trade;
import com.jagsits.financial.capital.CapitalPropertyRequest.WindingUp;
import com.jagsits.financial.common.Units;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.util.*;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Who held what of each security after each trade: the request's trades, windings-up and deaths in time order (a day's
 * trades in their order, its windings-up after, its deaths at its end in the order they came (SameDayDeaths), each
 * death's deemed dispositions just before it), and each account's units from its statements
 * and its trades since; an account's holder its owner then, a wound-up subsidiary's parent from its s. 88(1)
 * winding-up, whoever takes it at its owner's death from then (s. 70(5)(b)). A position is the time just after an
 * event, -1 before the first.
 */
final class HeldProperty {

    @Builder(toBuilder = true)
    record Event(
            int position,
            LocalDate date,
            @Nullable Trade trade,
            @Nullable WindingUp windingUp,
            @Nullable PersonId died) {
        Event {
            requireNonNull(date);
        }
    }

    /**
     * An acquisition, by the holder of its account then.
     *
     * @param opening what an account held before the first trade, its acquisition unknown
     * @param atDeath what its holder took at its owner's death (s. 70(5)(b)), at the day's end
     */
    @Builder(toBuilder = true)
    record Acquired(
            int position,
            LocalDate date,
            Holder holder,
            AccountId account,
            Units units,
            boolean opening,
            boolean atDeath) {
        Acquired {
            requireNonNull(date);
            requireNonNull(holder);
            requireNonNull(account);
            requireNonNull(units);
        }
    }

    @Builder(toBuilder = true)
    private record Key(AccountId account, String security) {
        Key {
            requireNonNull(account);
            requireNonNull(security);
        }
    }

    @Builder(toBuilder = true)
    private record Merge(PartyId parent, int position) {
        Merge {
            requireNonNull(parent);
        }
    }

    private final List<Event> events = new ArrayList<>();
    private final Map<AccountId, Account> accounts = new LinkedHashMap<>();
    /** Each security's units in each account by position. */
    private final Map<String, Map<AccountId, NavigableMap<Integer, Units>>> units = new HashMap<>();

    private final Map<String, List<Acquired>> acquisitions = new HashMap<>();
    private final Map<PartyId, Merge> merges = new HashMap<>();
    /** Each account that passes at its owner's death, and again at each later taker's: to whom, from each position. */
    private final Map<AccountId, List<Merge>> passes = new HashMap<>();

    private final Map<String, List<Event>> eventsCache = new HashMap<>();
    private final Map<String, Map<AccountId, RangeMin>> rangeMinCache = new HashMap<>();
    /** An account's holder where no winding-up or death passes it on: the same at every position. */
    private final Map<AccountId, Holder> holderCache = new HashMap<>();

    HeldProperty(CapitalPropertyRequest request) {
        request.getAccounts().forEach(a -> accounts.put(a.getId(), a));
        order(request);
        for (Event e : events) {
            WindingUp w = e.windingUp();
            if (w != null) {
                w.parent()
                        .ifPresent(parent -> merges.put(
                                w.getCorporationId(),
                                Merge.builder()
                                        .parent(parent)
                                        .position(e.position())
                                        .build()));
            }
            PersonId died = e.died();
            if (died != null) {
                for (Account a : accounts.values()) {
                    a.passings().stream()
                            .filter(passing -> passing.getDeceasedId().equals(died))
                            .forEach(passing -> passes.computeIfAbsent(a.getId(), _ -> new ArrayList<>())
                                    .add(Merge.builder()
                                            .parent(passing.getAcquiredById())
                                            .position(e.position())
                                            .build()));
                }
            }
        }
        recordUnits(request);
    }

    private void order(CapitalPropertyRequest request) {
        var deaths = new HashMap<PersonId, LocalDate>();
        request.getPeople().forEach(p -> p.findDateOfDeath().ifPresent(d -> deaths.put(p.getId(), d)));
        var rank = new HashMap<PersonId, Integer>();
        var died = request.sameDayDeaths().order(request.getPeople());
        for (int i = 0; i < died.size(); i++) {
            rank.put(died.get(i), i);
        }
        var deemed = deemedAt(request, deaths);
        int maxEvents = request.getTrades().size() + request.getWindingUps().size() + died.size();
        var dated = new ArrayList<Event>(maxEvents);
        int[] slots = new int[maxEvents];
        for (var t : request.getTrades()) {
            PersonId at = deemed.get(t);
            int idx = dated.size();
            slots[idx] = at == null ? 0 : 2 + 2 * requireNonNull(rank.get(at));
            dated.add(Event.builder().position(idx).date(t.getDate()).trade(t).build());
        }
        for (var w : request.getWindingUps()) {
            int idx = dated.size();
            slots[idx] = 1;
            dated.add(
                    Event.builder().position(idx).date(w.getDate()).windingUp(w).build());
        }
        // Only a death an account passes at is an event: the rest change only who's affiliated (YearlyAffiliations).
        for (PersonId p : died) {
            if (request.getAccounts().stream()
                    .anyMatch(a -> a.passings().stream()
                            .anyMatch(passing -> passing.getDeceasedId().equals(p)))) {
                int idx = dated.size();
                slots[idx] = 3 + 2 * requireNonNull(rank.get(p));
                dated.add(Event.builder()
                        .position(idx)
                        .date(requireNonNull(deaths.get(p)))
                        .died(p)
                        .build());
            }
        }
        dated.sort((a, b) -> {
            int cmp = a.date().compareTo(b.date());
            if (cmp != 0) {
                return cmp;
            }
            cmp = Integer.compare(slots[a.position()], slots[b.position()]);
            return cmp != 0 ? cmp : Integer.compare(a.position(), b.position());
        });
        for (int i = 0; i < dated.size(); i++) {
            events.add(dated.get(i).toBuilder().position(i).build());
        }
    }

    /**
     * Each disposition deemed at a death its account passes at, and whose death: on a day it passes at several, an
     * account's deemed dispositions of a security in the order of those deaths, the last taking any more.
     */
    static Map<Trade, PersonId> deemedAt(CapitalPropertyRequest request, Map<PersonId, LocalDate> deaths) {
        var deemed = new IdentityHashMap<Trade, PersonId>();
        var seen = new HashMap<List<Object>, Integer>();
        var accounts = new HashMap<AccountId, Account>();
        request.getAccounts().forEach(a -> accounts.put(a.getId(), a));
        for (Trade t : request.getTrades()) {
            Account a = accounts.get(t.getAccountId());
            if (!(t instanceof Disposition d) || !d.isAtDeath() || a == null) {
                continue;
            }
            var thatDay = a.passings().stream()
                    .map(CapitalPropertyRequest.LaterDeath::getDeceasedId)
                    .filter(p -> t.getDate().equals(deaths.get(p)))
                    .toList();
            if (!thatDay.isEmpty()) {
                int nth = seen.merge(List.of(a.getId(), t.getSecurity(), t.getDate()), 1, Integer::sum) - 1;
                deemed.put(t, thatDay.get(Math.min(nth, thatDay.size() - 1)));
            }
        }
        return deemed;
    }

    private void recordUnits(CapitalPropertyRequest request) {
        var statements = new HashMap<Integer, List<Holding>>();
        for (Holding h : request.getHoldings()) {
            statements
                    .computeIfAbsent(lastOnOrBefore(h.getDate()), _ -> new ArrayList<>())
                    .add(h);
        }
        var current = new HashMap<Key, Units>();
        statements.getOrDefault(-1, List.of()).forEach(h -> record(current, h, -1));
        for (Event e : events) {
            Trade t = e.trade();
            // A disposition deemed immediately before a death its account passes at moves no units: the same property
            // its taker acquires at it. Nor does a trust's deemed one, the property "reacquired ... immediately after"
            // (s. 104(4)), nor a winding-up: its accounts are the parent's from then (holderOf).
            if (t != null && !passesAt(t) && !reacquiredByItsTrust(t, e.position())) {
                var key = Key.builder()
                        .account(t.getAccountId())
                        .security(t.getSecurity())
                        .build();
                boolean acquired = t.getType() == Trade.Type.ACQUISITION;
                Units change = Units.of(acquired ? t.getUnits() : t.getUnits().negate());
                Units after = current.merge(key, change, Units::plus);
                set(key, e.position(), requireNonNull(after));
                if (acquired) {
                    acquisitions
                            .computeIfAbsent(t.getSecurity(), _ -> new ArrayList<>())
                            .add(Acquired.builder()
                                    .position(e.position())
                                    .date(t.getDate())
                                    .holder(holderOf(t.getAccountId(), e.position()))
                                    .account(t.getAccountId())
                                    .units(Units.of(t.getUnits()))
                                    .build());
                }
            } else if (e.died() != null) {
                passedAtDeath(current, e);
            }
            statements.getOrDefault(e.position(), List.of()).forEach(h -> record(current, h, e.position()));
        }
    }

    /** Whether a trade is a disposition deemed at its account's owner's death, the account passing at it. */
    private boolean passesAt(Trade t) {
        if (!(t instanceof Disposition d) || !d.isAtDeath()) {
            return false;
        }
        return passes.getOrDefault(t.getAccountId(), List.of()).stream()
                .anyMatch(pass -> events.get(pass.position()).date().equals(t.getDate()));
    }

    /**
     * Whether a trade is a trust's deemed disposition: the trust goes on owning the property, with no time between for
     * s. 40(3.4)(b)(i)'s 30 days without it to begin in.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "104(4)", name = "Deemed disposition by trust")
    private boolean reacquiredByItsTrust(Trade t, int position) {
        return t instanceof Disposition d
                && d.isAtDeath()
                && holderOf(t.getAccountId(), position) instanceof Holder.Taxpayer taxpayer
                && taxpayer.party().findTrust().isPresent();
    }

    /** What each account passing at a death holds then, acquired at it by whoever takes it (s. 70(5)(b), 70(6)). */
    private void passedAtDeath(Map<Key, Units> current, Event e) {
        current.forEach((key, held) -> {
            if (passes.getOrDefault(key.account(), List.of()).stream()
                    .noneMatch(pass -> pass.position() == e.position())) {
                return;
            }
            if (held.signum() > 0) {
                acquisitions
                        .computeIfAbsent(key.security(), _ -> new ArrayList<>())
                        .add(Acquired.builder()
                                .position(e.position())
                                .date(e.date())
                                .holder(holderOf(key.account(), e.position()))
                                .account(key.account())
                                .units(held)
                                .atDeath(true)
                                .build());
            }
        });
    }

    private void record(Map<Key, Units> current, Holding h, int position) {
        var key = Key.builder()
                .account(h.getAccountId())
                .security(h.getSecurity())
                .build();
        Units held = Units.of(h.getUnits());
        current.put(key, held);
        set(key, position, held);
        if (position < 0 && h.getUnits().signum() > 0) {
            acquisitions
                    .computeIfAbsent(h.getSecurity(), _ -> new ArrayList<>())
                    .add(Acquired.builder()
                            .position(position)
                            .date(h.getDate())
                            .holder(holderOf(h.getAccountId(), position))
                            .account(h.getAccountId())
                            .units(held)
                            .opening(true)
                            .build());
        }
    }

    private void set(Key key, int position, Units value) {
        units.computeIfAbsent(key.security(), _ -> new HashMap<>())
                .computeIfAbsent(key.account(), _ -> new TreeMap<>())
                .put(position, value);
    }

    List<Event> events() {
        return Collections.unmodifiableList(events);
    }

    /** The events that trade a security, wind a corporation up, or pass an account at a death. */
    List<Event> eventsOf(String security) {
        return eventsCache.computeIfAbsent(
                security,
                _ -> events.stream()
                        .filter(e -> e.trade() == null
                                || requireNonNull(e.trade()).getSecurity().equals(security))
                        .toList());
    }

    List<Acquired> acquisitions(String security) {
        return acquisitions.getOrDefault(security, List.of());
    }

    Account account(AccountId id) {
        return requireNonNull(accounts.get(id));
    }

    /** The first acquisition, past those held before the first trade, on or after a day (they're in time order). */
    static int firstOnOrAfter(List<Acquired> acquisitions, LocalDate day) {
        int low = 0;
        int high = acquisitions.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            Acquired a = acquisitions.get(mid);
            if (a.opening() || a.date().isBefore(day)) {
                low = mid + 1;
            } else {
                high = mid;
            }
        }
        return low;
    }

    /** The last event on or before a day: -1 for none. */
    int lastOnOrBefore(LocalDate day) {
        int low = 0;
        int high = events.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (events.get(mid).date().isAfter(day)) {
                high = mid;
            } else {
                low = mid + 1;
            }
        }
        return low - 1;
    }

    /**
     * An account's holder at a position: a plan's trust, or its owner, a wound-up subsidiary's parent from then, whoever
     * takes it at its owner's death from then, and at each later taker's death whoever takes it then.
     */
    Holder holderOf(AccountId id, int position) {
        Holder cached = holderCache.get(id);
        if (cached != null) {
            return cached;
        }
        Account account = account(id);
        if (account.isRegistered()) {
            Holder plan = Holder.Plan.builder()
                    .account(id)
                    .party(account.getOwnerId())
                    .build();
            holderCache.put(id, plan);
            return plan;
        }
        var passed = passes.get(id);
        if (passed != null) {
            PartyId holder = account.getOwnerId();
            for (Merge pass : passed) {
                if (pass.position() <= position) {
                    holder = pass.parent();
                }
            }
            return Holder.taxpayer(ownerAt(holder, position));
        }
        if (merges.containsKey(account.getOwnerId())) {
            return Holder.taxpayer(ownerAt(account.getOwnerId(), position));
        }
        Holder fixed = Holder.taxpayer(account.getOwnerId());
        holderCache.put(id, fixed);
        return fixed;
    }

    /** Whether the account's holder never changes (no death passing or corporate winding-up merge). */
    boolean hasFixedHolder(AccountId id) {
        Account account = account(id);
        if (account.isRegistered()) {
            return true;
        }
        return !passes.containsKey(id) && !merges.containsKey(account.getOwnerId());
    }

    /** Whether the owner never merges into a parent corporation. */
    boolean hasNoMerges(PartyId owner) {
        return !merges.containsKey(owner);
    }

    /** A corporation's continuation at a position: itself, or the parent a s. 88(1) winding-up passed it to. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)(e.2)", name = "Winding-up")
    @Statute(act = Act.INCOME_TAX_ACT, section = "87(2)(g.3)", name = "Continuation — suspended losses")
    PartyId ownerAt(PartyId owner, int position) {
        PartyId current = owner;
        for (Merge m = merges.get(current); m != null && m.position() <= position; m = merges.get(current)) {
            current = m.parent();
        }
        return current;
    }

    /** An account's units of a security after a position. */
    Units units(AccountId account, String security, int position) {
        var rm = rangeMinOf(account, security);
        return rm == null ? Units.ZERO : rm.unitsAt(position);
    }

    /** The fewest units an account held of a security from just after one position through another. */
    Units lowest(AccountId account, String security, int from, int to) {
        var rm = rangeMinOf(account, security);
        return rm == null ? Units.ZERO : rm.lowestIncluding(from, to);
    }

    private @Nullable RangeMin rangeMinOf(AccountId account, String security) {
        var byAccount = rangeMinCache.get(security);
        if (byAccount != null) {
            var rm = byAccount.get(account);
            if (rm != null) {
                return rm;
            }
        }
        var byPosition = units.getOrDefault(security, Map.of()).get(account);
        if (byPosition == null) {
            return null;
        }
        var rm = new RangeMin(byPosition);
        rangeMinCache.computeIfAbsent(security, _ -> new HashMap<>()).put(account, rm);
        return rm;
    }

    /** The least of a holding's units over a range of its positions, each range answered at once (a sparse table). */
    private static final class RangeMin {
        private final int[] positions;
        private final Units[][] least;

        RangeMin(NavigableMap<Integer, Units> byPosition) {
            int n = byPosition.size();
            positions = new int[n];
            int levels = 32 - Integer.numberOfLeadingZeros(Math.max(n, 1));
            least = new Units[levels][];
            least[0] = new Units[n];
            int i = 0;
            for (var entry : byPosition.entrySet()) {
                positions[i] = entry.getKey();
                least[0][i] = entry.getValue();
                i++;
            }
            for (int level = 1; level < levels; level++) {
                int span = 1 << level;
                least[level] = new Units[n - span + 1];
                for (int j = 0; j + span <= n; j++) {
                    least[level][j] = least[level - 1][j].min(least[level - 1][j + span / 2]);
                }
            }
        }

        Units unitsAt(int position) {
            int idx = floorIndex(position);
            return idx < 0 ? Units.ZERO : least[0][idx];
        }

        /** The least from {@code from} (at or before {@code from}) through {@code to} inclusive. */
        Units lowestIncluding(int from, int to) {
            int fromIdx = floorIndex(from);
            int toIdx = floorIndex(to);
            if (fromIdx > toIdx) {
                return fromIdx < 0 ? Units.ZERO : least[0][fromIdx];
            }
            if (toIdx < 0) {
                return Units.ZERO;
            }
            if (fromIdx < 0) {
                return Units.ZERO.min(query(0, toIdx));
            }
            return query(fromIdx, toIdx);
        }

        private Units query(int first, int last) {
            int level = 31 - Integer.numberOfLeadingZeros(last - first + 1);
            return least[level][first].min(least[level][last - (1 << level) + 1]);
        }

        private int floorIndex(int position) {
            int found = Arrays.binarySearch(positions, position);
            return found >= 0 ? found : -found - 2;
        }
    }
}
