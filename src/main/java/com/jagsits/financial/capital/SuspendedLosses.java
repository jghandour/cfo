package com.jagsits.financial.capital;

import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyRequest.Disposition;
import com.jagsits.financial.capital.CapitalPropertyRequest.WindingUp;
import com.jagsits.financial.capital.CapitalPropertyRequest.YearAffiliations;
import com.jagsits.financial.capital.CapitalPropertyResponse.Realization;
import com.jagsits.financial.capital.CapitalPropertyResponse.SuspendedLoss;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Units;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PartyId;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * When each suspended loss is realized (s. 40(3.4)(b)), unit by unit as s. 40(3.3) is read: each disposed unit's loss
 * is the transferor's immediately before the first time a 30-day period begins throughout which neither it nor a
 * person affiliated with it owns that unit's substitute or identical property acquired after the day 31 days before
 * the period begins ((i)), so at each time a period could begin, the units no longer covered at any time in it are
 * realized, their share of the loss; what's left, as its winding-up begins, unless s. 88(1) applies ((v)(B)); a parent
 * continues its subsidiary (s. 88(1)(e.2), 87(2)(g.3)). Days, not hours: a period begins just after a trade, or at a
 * day's first instant (the day after the disposition's own period, or a year's or a death's next, where its
 * affiliations change), the time immediately before then the day before; it runs through its 29th day after.
 */
final class SuspendedLosses {

    /** A day's first instant before the trades on it, those in their order. */
    private static final Comparator<Start> START_ORDER =
            comparing(Start::day).thenComparing((Start st) -> !st.dayStart()).thenComparingInt(Start::position);

    private final HeldProperty property;
    private final YearlyAffiliations affiliated;
    /** Each security's type as the request gives it: a share where it gives none. */
    private final Map<String, CapitalPropertyRequest.Property.Type> types;

    private final int periodDays;
    /** Each corporation's winding-up s. 88(1) doesn't apply to: its position. */
    private final Map<PartyId, HeldProperty.Event> windingUps = new HashMap<>();
    /** What the acquisitions from one on keep covered at a position, for any suspension of theirs (recentlyCovered). */
    private final Map<Recent, Units> recentlyCoveredCache = new HashMap<>();
    /** Each security's starts every suspension of it shares (sharedStarts). */
    private final Map<String, List<Start>> sharedStartsCache = new HashMap<>();
    /** Cached year-wide affiliated lowest balances for {@link #staysFullyCoveredThrough}. */
    private final Map<RangeLowKey, Units> rangeLowCache = new HashMap<>();

    SuspendedLosses(
            HeldProperty property,
            YearlyAffiliations affiliated,
            Map<String, CapitalPropertyRequest.Property.Type> types,
            int periodDays) {
        this.property = property;
        this.affiliated = affiliated;
        this.types = types;
        this.periodDays = periodDays;
        for (HeldProperty.Event e : property.events()) {
            WindingUp w = e.windingUp();
            if (w != null && w.parent().isEmpty()) {
                windingUps.putIfAbsent(w.getCorporationId(), e);
            }
        }
    }

    /**
     * @param units      the units disposed of that have a substitute, each its own particular property; a loss carried
     *                   in its own, else one (realized whole)
     * @param carriedIn  suspended before the first trade: what anyone held then may be the substituted property
     * @param unrealized where an earlier request worked it out to, which the trades on or before then are read as
     */
    @Builder(toBuilder = true)
    record Suspension(
            PartyId transferor,
            String security,
            LocalDate disposedOn,
            Money loss,
            Units units,
            boolean carriedIn,
            CapitalPropertyRequest.@Nullable Unrealized unrealized) {
        Suspension {
            requireNonNull(transferor);
            requireNonNull(security);
            requireNonNull(disposedOn);
            requireNonNull(loss);
            requireNonNull(units);
        }

        static Suspension carriedIn(CapitalPropertyRequest.SuspendedLoss loss) {
            return Suspension.builder()
                    .transferor(loss.getTransferorId())
                    .security(loss.getSecurity())
                    .disposedOn(loss.getDisposedOn())
                    .loss(loss.getLoss())
                    .units(Units.of(loss.findUnits().orElse(BigDecimal.ONE)))
                    .carriedIn(true)
                    .unrealized(loss.findUnrealized().orElse(null))
                    .build();
        }

        static Suspension of(PartyId transferor, Disposition disposition, Money loss, BigDecimal units) {
            return Suspension.builder()
                    .transferor(transferor)
                    .security(disposition.getSecurity())
                    .disposedOn(disposition.getDate())
                    .loss(loss)
                    .units(Units.of(units))
                    .build();
        }

        /** The day it's worked out to: none, for one not yet. */
        LocalDate through() {
            return unrealized == null ? LocalDate.MIN : unrealized.getThrough();
        }
    }

    /**
     * A time a period could begin: just after an event ({@code position} its), or a day's first instant ({@code
     * position} the last event before it).
     */
    @Builder(toBuilder = true)
    private record Start(LocalDate day, int position, boolean dayStart) {
        Start {
            requireNonNull(day);
        }

        /** The time immediately before it. */
        LocalDate realized() {
            return dayStart ? day.minusDays(1) : day;
        }
    }

    /**
     * An acquisition that may keep a loss suspended: its units as many as its account has held at the least since
     * {@code from}.
     *
     * @param substituted (A) the substituted property, counted whenever acquired; else (B), only once acquired after the
     *                    day 31 days before the period begins
     */
    @Builder(toBuilder = true)
    private record Candidate(AccountId account, LocalDate date, Units units, int from, boolean substituted) {
        Candidate {
            requireNonNull(account);
            requireNonNull(date);
            requireNonNull(units);
        }
    }

    /**
     * A suspension's candidates: the substituted property, the request's acquisitions that may be identical property
     * (those from {@code firstNew}, but the substituted property's, {@code substitutedAt}), and the identical property
     * an earlier request found.
     */
    @Builder(toBuilder = true)
    private record Candidates(
            List<Candidate> substituted, int firstNew, Set<Integer> substitutedAt, List<Candidate> identical) {
        Candidates {
            substituted = List.copyOf(substituted);
            substitutedAt = Set.copyOf(substitutedAt);
            identical = List.copyOf(identical);
        }
    }

    /**
     * The acquisitions of a security from {@code from} on, as a period's identical property, held at a position by
     * those affiliated with the transferor then.
     */
    @Builder(toBuilder = true)
    private record Recent(PartyId transferor, String security, int from, int position, YearlyAffiliations.When when) {
        Recent {
            requireNonNull(transferor);
            requireNonNull(security);
            requireNonNull(when);
        }
    }

    @Builder(toBuilder = true)
    private record RangeLowKey(
            PartyId transferor, String security, AccountId account, int at, int endPos, Year firstYear, Year lastYear) {
        RangeLowKey {
            requireNonNull(transferor);
            requireNonNull(security);
            requireNonNull(account);
            requireNonNull(firstYear);
            requireNonNull(lastYear);
        }
    }

    /**
     * {@code endingBy}: the last day a 30-day period tested may end (the request's thirtyDayPeriodsEndingBy); {@code
     * ownersOn}: the days the affiliated owners alone are asked of, beside the states'.
     */
    List<SuspendedLoss> realize(
            List<Suspension> suspensions,
            List<YearAffiliations> facts,
            List<LocalDate> statesOn,
            List<LocalDate> ownersOn,
            LocalDate endingBy) {
        int lastYear =
                facts.stream().mapToInt(f -> f.getYear().getValue()).max().orElse(0);
        if (!property.events().isEmpty()) {
            lastYear = Math.max(lastYear, property.events().getLast().date().getYear());
        }
        var days = Stream.concat(statesOn.stream(), ownersOn.stream())
                .sorted()
                .distinct()
                .toList();
        var stateDays = Set.copyOf(statesOn);
        var losses = new ArrayList<SuspendedLoss>(suspensions.size());
        for (Suspension s : suspensions) {
            losses.add(realize(s, Math.max(lastYear, s.disposedOn().getYear()), days, stateDays, endingBy));
        }
        return losses;
    }

    private SuspendedLoss realize(
            Suspension s, int lastYear, List<LocalDate> statesOn, Set<LocalDate> stateDays, LocalDate endingBy) {
        var realizations = new ArrayList<Realization>();
        var unrealized = s.unrealized();
        Units left = unrealized == null ? s.units() : Units.of(unrealized.getUnits());
        Money lossLeft = unrealized == null ? s.loss() : unrealized.getLoss();
        LocalDate through = s.through();
        var days = statesOn.stream()
                .filter(d -> !d.isBefore(s.disposedOn()) && d.isAfter(through))
                .toList();
        var states = new ArrayList<CapitalPropertyRequest.SuspendedLoss>();
        if (days.isEmpty() && s.disposedOn().isAfter(endingBy)) {
            return buildSuspendedLoss(s, realizations, List.of(), stateDays);
        }
        if (unrealized != null && staysFullyCoveredThrough(s, unrealized, through, endingBy, left)) {
            if (!days.isEmpty()) {
                var candidates = candidates(s);
                for (LocalDate d : days) {
                    states.add(state(s, candidates, d, left, lossLeft));
                }
            }
            return buildSuspendedLoss(s, realizations, states, stateDays);
        }
        var candidates = candidates(s);
        if (unrealized == null && staysFullyCoveredThroughNew(s, candidates, endingBy, left)) {
            for (LocalDate d : days) {
                states.add(state(s, candidates, d, left, lossLeft));
            }
            return buildSuspendedLoss(s, realizations, states, stateDays);
        }
        Units guaranteed = null;
        int day = 0;
        for (Start start : starts(s, lastYear)) {
            for (; day < days.size() && start.realized().isAfter(days.get(day)); day++) {
                if (left.signum() > 0) {
                    states.add(state(s, candidates, days.get(day), left, lossLeft));
                }
            }
            if (left.signum() <= 0) {
                break;
            }
            PartyId transferor = property.ownerAt(s.transferor(), start.position());
            HeldProperty.Event windingUp = windingUpAfter(s, transferor);
            // Which time is "the first" of (b)'s isn't known for a unit while a period begun before may still be one
            // (i) names, nor before the trades to a winding-up's day; any unit covered in every such period is known
            // to reach the winding-up ((v)(B)).
            if (windingUp != null && windingUp.position() <= start.position()) {
                LocalDate begins = requireNonNull(windingUp.windingUp()).getDate();
                if (!begins.isAfter(endingBy)) {
                    if (guaranteed == null) {
                        realizations.add(realization(begins, transferor, lossLeft));
                        left = Units.ZERO;
                        lossLeft = Money.ZERO;
                    } else if (guaranteed.signum() > 0) {
                        Money amount =
                                s.loss().times(guaranteed.ratioTo(s.units())).min(lossLeft);
                        if (amount.isPositive()) {
                            realizations.add(realization(begins, transferor, amount));
                        }
                        lossLeft = lossLeft.minus(amount);
                        left = lossLeft.isPositive() ? left.minus(guaranteed) : Units.ZERO;
                    }
                }
                break;
            }
            LocalDate last = start.day().plusDays(periodDays - 1L);
            if (last.isAfter(endingBy)) {
                // A unit whose substitute is owned at a time known in the period isn't one owned by no one throughout
                // it, whatever the later trades; any other may be, so its first time isn't known.
                if (start.day().isAfter(endingBy)) {
                    break;
                }
                Units bound = guaranteed == null ? left : guaranteed;
                Units knownCovered = coveredDuring(s, candidates, start, endingBy, bound);
                if (knownCovered.compareTo(bound) < 0) {
                    guaranteed = knownCovered;
                    if (guaranteed.signum() <= 0) {
                        break;
                    }
                }
                continue;
            }
            Units covered = coveredDuring(s, candidates, start, last, left);
            Units gone = left.minus(covered);
            if (gone.signum() > 0) {
                // What stays suspended is the covered units' share of the loss at the cent, so the parts realized add
                // up to the loss; where that share is nil, no loss is left on them and the rest is realized now.
                Money kept = s.loss().times(covered.ratioTo(s.units())).min(lossLeft);
                Money amount = lossLeft.minus(kept);
                if (amount.isPositive()) {
                    realizations.add(realization(start.realized(), transferor, amount));
                }
                left = kept.isPositive() ? covered : Units.ZERO;
                lossLeft = kept;
            }
        }
        for (; day < days.size() && left.signum() > 0; day++) {
            states.add(state(s, candidates, days.get(day), left, lossLeft));
        }
        return buildSuspendedLoss(s, realizations, states, stateDays);
    }

    private SuspendedLoss buildSuspendedLoss(
            Suspension s,
            List<Realization> realizations,
            List<CapitalPropertyRequest.SuspendedLoss> states,
            Set<LocalDate> stateDays) {
        return SuspendedLoss.builder()
                .transferorId(property.ownerAt(s.transferor(), Integer.MAX_VALUE))
                .security(s.security())
                .type(types.getOrDefault(s.security(), CapitalPropertyRequest.Property.Type.SHARE))
                .disposedOn(s.disposedOn())
                .loss(s.loss())
                .realizations(realizations)
                .states(
                        states.isEmpty()
                                ? List.of()
                                : states.stream()
                                        .filter(state -> stateDays.contains(state.findUnrealized()
                                                .orElseThrow()
                                                .getThrough()))
                                        .toList())
                .affiliatedOwners(
                        states.isEmpty()
                                ? List.of()
                                : states.stream()
                                        .map(state -> affiliatedOwners(
                                                state.getTransferorId(),
                                                state.findUnrealized().orElseThrow()))
                                        .toList())
                .build();
    }

    /**
     * Exact lower-bound check for a carried-in suspension: when the transferor does not wind up or merge, no death
     * changes affiliations in {@code [firstYear-01-01, endingBy]}, and each affiliated account's lowest unit balance
     * across the entire range {@code [at, endPos]} already covers {@code left} from substituted property carried in at
     * {@code at}, then {@code covered} is at least {@code left} at every start and position through {@code endingBy}
     * and no units can realize.
     */
    private boolean staysFullyCoveredThrough(
            Suspension s,
            CapitalPropertyRequest.Unrealized unrealized,
            LocalDate through,
            LocalDate endingBy,
            Units left) {
        if (endingBy.equals(LocalDate.MAX) || !endingBy.isAfter(through)) {
            return false;
        }
        int firstYear = through.plusDays(1).getYear();
        if (!hasCleanAffiliationRange(s, firstYear, endingBy)) {
            return false;
        }
        int at = property.lastOnOrBefore(through);
        int endPos = property.lastOnOrBefore(endingBy);
        int lastYear = endingBy.getYear();
        Map<AccountId, Units> lowByAccount = null;
        Map<AccountId, Units> sumByAccount = null;
        for (CapitalPropertyRequest.Owned o : unrealized.getOwnedProperties()) {
            if (!o.isSubstituted()) {
                continue;
            }
            AccountId account = o.getAccountId();
            if (!property.hasFixedHolder(account)) {
                continue;
            }
            Units low = rangeLow(RangeLowKey.builder()
                    .transferor(s.transferor())
                    .security(s.security())
                    .account(account)
                    .at(at)
                    .endPos(endPos)
                    .firstYear(Year.of(firstYear))
                    .lastYear(Year.of(lastYear))
                    .build());
            if (low.signum() <= 0) {
                continue;
            }
            Units k = Units.of(o.getUnits()).min(low);
            if (k.compareTo(left) >= 0) {
                return true;
            }
            if (lowByAccount == null) {
                lowByAccount = new HashMap<>();
                sumByAccount = new HashMap<>();
            }
            lowByAccount.putIfAbsent(account, low);
            requireNonNull(sumByAccount).merge(account, k, Units::plus);
        }
        return coversByAccount(lowByAccount, sumByAccount, left);
    }

    /**
     * Exact lower-bound check for a newly suspended loss: when the transferor does not wind up or merge, no death
     * changes affiliations in {@code [firstYear-01-01, endingBy]}, and substituted acquisitions made on or before
     * {@code disposedOn} in fixed-holder affiliated accounts stay at or above {@code left} through {@code endingBy},
     * then {@code covered} is at least {@code left} at every start and position through {@code endingBy} and no units
     * can realize.
     */
    private boolean staysFullyCoveredThroughNew(Suspension s, Candidates candidates, LocalDate endingBy, Units left) {
        LocalDate disposedOn = s.disposedOn();
        if (endingBy.equals(LocalDate.MAX) || endingBy.isBefore(disposedOn)) {
            return false;
        }
        int firstYear = disposedOn.getYear();
        if (!hasCleanAffiliationRange(s, firstYear, endingBy)) {
            return false;
        }
        int at = property.lastOnOrBefore(disposedOn);
        int endPos = property.lastOnOrBefore(endingBy);
        int lastYear = endingBy.getYear();
        Map<AccountId, Units> lowByAccount = null;
        Map<AccountId, Units> sumByAccount = null;
        for (Candidate c : candidates.substituted()) {
            if (c.from() > at) {
                continue;
            }
            AccountId account = c.account();
            if (!property.hasFixedHolder(account)) {
                continue;
            }
            Units low = rangeLow(RangeLowKey.builder()
                    .transferor(s.transferor())
                    .security(s.security())
                    .account(account)
                    .at(c.from())
                    .endPos(endPos)
                    .firstYear(Year.of(firstYear))
                    .lastYear(Year.of(lastYear))
                    .build());
            if (low.signum() <= 0) {
                continue;
            }
            Units k = c.units().min(low);
            if (k.compareTo(left) >= 0) {
                return true;
            }
            if (lowByAccount == null) {
                lowByAccount = new HashMap<>();
                sumByAccount = new HashMap<>();
            }
            lowByAccount.merge(account, low, Units::min);
            requireNonNull(sumByAccount).merge(account, k, Units::plus);
        }
        return coversByAccount(lowByAccount, sumByAccount, left);
    }

    private boolean hasCleanAffiliationRange(Suspension s, int firstYear, LocalDate endingBy) {
        if (!property.hasNoMerges(s.transferor())) {
            return false;
        }
        HeldProperty.Event windingUp = windingUpAfter(s, s.transferor());
        if (windingUp != null
                && !requireNonNull(windingUp.windingUp()).getDate().isAfter(endingBy)) {
            return false;
        }
        LocalDate yearStart = LocalDate.of(firstYear, 1, 1);
        for (LocalDate death : affiliated.deaths()) {
            if (!death.isBefore(yearStart) && !death.isAfter(endingBy)) {
                return false;
            }
        }
        return true;
    }

    private static boolean coversByAccount(
            @Nullable Map<AccountId, Units> lowByAccount, @Nullable Map<AccountId, Units> sumByAccount, Units left) {
        if (sumByAccount == null) {
            return false;
        }
        var lows = requireNonNull(lowByAccount);
        Units total = Units.ZERO;
        for (var entry : sumByAccount.entrySet()) {
            Units low = requireNonNull(lows.get(entry.getKey()));
            total = total.plus(entry.getValue().min(low));
            if (total.compareTo(left) >= 0) {
                return true;
            }
        }
        return false;
    }

    private Units rangeLow(RangeLowKey key) {
        return rangeLowCache.computeIfAbsent(key, _ -> {
            Holder transferor = Holder.taxpayer(key.transferor());
            Holder holder = property.holderOf(key.account(), key.at());
            for (int y = key.firstYear().getValue(); y <= key.lastYear().getValue(); y++) {
                if (!affiliated.affiliated(transferor, holder, affiliated.at(LocalDate.of(y, 1, 1), false))) {
                    return Units.ZERO;
                }
            }
            return property.lowest(key.account(), key.security(), key.at(), key.endPos())
                    .max(Units.ZERO);
        });
    }

    /**
     * The transferor's winding-up that realizes the loss ((v)(B): "the first time, after the disposition, ... at which
     * the winding-up ... begins"): none for one that began before the disposition (a day's windings-up come after its
     * trades).
     */
    private HeldProperty.@Nullable Event windingUpAfter(Suspension s, PartyId transferor) {
        HeldProperty.Event windingUp = windingUps.get(transferor);
        if (windingUp == null || requireNonNull(windingUp.windingUp()).getDate().isBefore(s.disposedOn())) {
            return null;
        }
        return windingUp;
    }

    /**
     * The persons affiliated with the transferor, other than it, who own at the end of the state's day what would keep
     * a 30-day period beginning the next day from realizing the rest (s. 40(3.4)(b)(i)): the substituted property, or
     * identical property acquired after the day 31 days before the period begins, by their accounts' lowest balance
     * since they acquired it; affiliated as of that next day.
     */
    private SuspendedLoss.AffiliatedOwners affiliatedOwners(
            PartyId transferorId, CapitalPropertyRequest.Unrealized unrealized) {
        LocalDate day = unrealized.getThrough();
        int position = property.lastOnOrBefore(day);
        Holder transferor = Holder.taxpayer(transferorId);
        var when = affiliated.at(day.plusDays(1), false);
        var owners = new LinkedHashSet<PartyId>();
        for (var owned : unrealized.getOwnedProperties()) {
            if (owned.getUnits().signum() > 0
                    && (owned.isSubstituted() || owned.getAcquiredOn().isAfter(day.minusDays(periodDays)))) {
                Holder holder = property.holderOf(owned.getAccountId(), position);
                if (!holder.party().equals(transferor.party()) && affiliated.affiliated(transferor, holder, when)) {
                    owners.add(holder.party());
                }
            }
        }
        return SuspendedLoss.AffiliatedOwners.builder()
                .through(day)
                .ownerIds(List.copyOf(owners))
                .unrealized(unrealized.getLoss())
                .build();
    }

    private static Realization realization(LocalDate date, PartyId transferor, Money loss) {
        return Realization.builder()
                .date(date)
                .transferorId(transferor)
                .loss(loss)
                .build();
    }

    /**
     * The loss at the end of a day, as a request takes it: what's unrealized, and each candidate held then or acquired
     * in the 30 days before, its units as many as its account has held at the least since.
     */
    private CapitalPropertyRequest.SuspendedLoss state(
            Suspension s, Candidates candidates, LocalDate day, Units left, Money lossLeft) {
        int position = property.lastOnOrBefore(day);
        LocalDate recent = day.minusDays(periodDays);
        var owned = new ArrayList<CapitalPropertyRequest.Owned>();
        for (Candidate c : candidates.substituted()) {
            Units units = kept(s, c, position);
            if (c.from() <= position && (units.signum() > 0 || !c.date().isBefore(recent))) {
                owned.add(owned(c, units));
            }
        }
        var acquisitions = property.acquisitions(s.security());
        for (int i = Math.max(HeldProperty.firstOnOrAfter(acquisitions, recent), candidates.firstNew());
                i < acquisitions.size() && acquisitions.get(i).position() <= position;
                i++) {
            if (!candidates.substitutedAt().contains(i)) {
                Candidate c = candidate(acquisitions.get(i), false);
                owned.add(owned(c, kept(s, c, position)));
            }
        }
        for (Candidate c : candidates.identical()) {
            if (!c.date().isBefore(recent)) {
                owned.add(owned(c, kept(s, c, position)));
            }
        }
        return CapitalPropertyRequest.SuspendedLoss.builder()
                .transferorId(property.ownerAt(s.transferor(), position))
                .security(s.security())
                .disposedOn(s.disposedOn())
                .loss(s.loss())
                .units(s.units().value())
                .unrealized(CapitalPropertyRequest.Unrealized.builder()
                        .through(day)
                        .loss(lossLeft)
                        .units(left.value())
                        .ownedProperties(owned)
                        .build())
                .build();
    }

    private static CapitalPropertyRequest.Owned owned(Candidate c, Units units) {
        return CapitalPropertyRequest.Owned.builder()
                .accountId(c.account())
                .acquiredOn(c.date())
                .units(units.value())
                .substituted(c.substituted())
                .build();
    }

    private static Candidate candidate(HeldProperty.Acquired a, boolean substituted) {
        return Candidate.builder()
                .account(a.account())
                .date(a.date())
                .units(a.units())
                .from(a.position())
                .substituted(substituted)
                .build();
    }

    /**
     * What may be a suspension's substituted property: acquired in the disposition's period by the transferor or a
     * person affiliated with it then (s. 40(3.3)(b): another's acquisition is identical property at most, (i)(B)), or,
     * for a loss carried in, held before the first trade; for one worked out to a day, what was found then and acquired
     * since.
     */
    private Candidates candidates(Suspension s) {
        var acquisitions = property.acquisitions(s.security());
        var unrealized = s.unrealized();
        int firstNew = unrealized == null
                ? 0
                : HeldProperty.firstOnOrAfter(acquisitions, s.through().plusDays(1));
        int periodFrom = Math.max(
                HeldProperty.firstOnOrAfter(acquisitions, s.disposedOn().minusDays(periodDays)), firstNew);
        int periodTo = periodFrom;
        LocalDate periodEnd = s.disposedOn().plusDays(periodDays);
        while (periodTo < acquisitions.size()
                && !acquisitions.get(periodTo).date().isAfter(periodEnd)) {
            periodTo++;
        }
        var substituted = new ArrayList<Candidate>();
        var identical = new ArrayList<Candidate>();
        if (unrealized != null) {
            int at = property.lastOnOrBefore(unrealized.getThrough());
            for (CapitalPropertyRequest.Owned o : unrealized.getOwnedProperties()) {
                var c = Candidate.builder()
                        .account(o.getAccountId())
                        .date(o.getAcquiredOn())
                        .units(Units.of(o.getUnits()))
                        .from(at)
                        .substituted(o.isSubstituted())
                        .build();
                (o.isSubstituted() ? substituted : identical).add(c);
            }
        } else if (s.carriedIn()) {
            int opened = HeldProperty.firstOnOrAfter(acquisitions, LocalDate.MIN);
            for (int i = 0; i < opened; i++) {
                substituted.add(candidate(acquisitions.get(i), true));
            }
        }
        var substitutedAt = new HashSet<Integer>();
        for (int i = periodFrom; i < periodTo; i++) {
            HeldProperty.Acquired a = acquisitions.get(i);
            Holder transferor = Holder.taxpayer(property.ownerAt(s.transferor(), a.position()));
            if (affiliated.affiliated(transferor, a.holder(), affiliated.at(a.date(), a.atDeath()))) {
                substituted.add(candidate(a, true));
                substitutedAt.add(i);
            }
        }
        return Candidates.builder()
                .substituted(substituted)
                .firstNew(firstNew)
                .substitutedAt(substitutedAt)
                .identical(identical)
                .build();
    }

    /**
     * Only a trade of the security or a winding-up changes who owns it, a year's start or a death who's affiliated, and
     * the first instant of the 31st day after an acquisition whether it was "acquired after the day that is 31 days
     * before the period begins" ((i)(B)); for a loss worked out to a day, only those after it.
     */
    private List<Start> starts(Suspension s, int lastYear) {
        LocalDate periodEnd = s.disposedOn().plusDays(periodDays);
        LocalDate through = s.through();
        var starts = new ArrayList<Start>();
        LocalDate first = periodEnd.plusDays(1);
        starts.add(dayStart(first));
        for (int y = Math.max(first.getYear() + 1, through.getYear()); y <= lastYear + 1; y++) {
            starts.add(dayStart(LocalDate.of(y, 1, 1)));
        }
        for (LocalDate death : affiliated.deaths()) {
            if (death.plusDays(1).isAfter(first)) {
                starts.add(dayStart(death.plusDays(1)));
            }
        }
        var unrealized = s.unrealized();
        if (unrealized != null) {
            for (CapitalPropertyRequest.Owned o : unrealized.getOwnedProperties()) {
                LocalDate aged = o.getAcquiredOn().plusDays(periodDays + 1L);
                if (aged.isAfter(first)) {
                    starts.add(dayStart(aged));
                }
            }
        }
        // The trades after its period and the acquisitions aged after its first day.
        var shared = sharedStarts(s.security());
        for (int i = firstAfter(shared, periodEnd); i < shared.size(); i++) {
            Start st = shared.get(i);
            if (!st.dayStart() || st.day().isAfter(first)) {
                starts.add(st);
            }
        }
        starts.sort(START_ORDER);
        if (unrealized == null) {
            return starts;
        }
        var after = new ArrayList<Start>();
        for (Start st : starts) {
            if (st.realized().isAfter(through)
                    && (after.isEmpty() || !after.getLast().equals(st))) {
                after.add(st);
            }
        }
        return after;
    }

    /**
     * Every suspension's of a security, whatever its disposition, in order: just after each event, and the first instant
     * of the 31st day after each acquisition but those held before the first trade.
     */
    private List<Start> sharedStarts(String security) {
        return sharedStartsCache.computeIfAbsent(security, _ -> {
            var starts = new ArrayList<Start>();
            for (HeldProperty.Event e : property.eventsOf(security)) {
                // A death's own time is its next day's first instant (starts).
                if (e.died() == null) {
                    starts.add(
                            Start.builder().day(e.date()).position(e.position()).build());
                }
            }
            for (HeldProperty.Acquired a : property.acquisitions(security)) {
                if (!a.opening()) {
                    starts.add(dayStart(a.date().plusDays(periodDays + 1L)));
                }
            }
            starts.sort(START_ORDER);
            return starts;
        });
    }

    /** The first start after a day (they're in order). */
    private static int firstAfter(List<Start> starts, LocalDate day) {
        int low = 0;
        int high = starts.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (starts.get(mid).day().isAfter(day)) {
                high = mid;
            } else {
                low = mid + 1;
            }
        }
        return low;
    }

    private Start dayStart(LocalDate day) {
        return Start.builder()
                .day(day)
                .position(property.lastOnOrBefore(day.minusDays(1)))
                .dayStart(true)
                .build();
    }

    /**
     * The most units still covered at any time in the period beginning then, to its day {@code last}, as far as {@code
     * left}: once that many are, no time later in it can realize any.
     */
    private Units coveredDuring(Suspension s, Candidates candidates, Start start, LocalDate last, Units left) {
        if (recentlyCovered(s, candidates, start).compareTo(left) >= 0) {
            return left;
        }
        Units most = covered(s, candidates, start, start.position(), affiliated.at(start.day(), false), left);
        var events = property.eventsOf(s.security());
        for (int i = firstAfter(events, start.position());
                most.compareTo(left) < 0
                        && i < events.size()
                        && !events.get(i).date().isAfter(last);
                i++) {
            HeldProperty.Event e = events.get(i);
            // A death is at its day's end, its affiliations then.
            most = most.max(
                    covered(s, candidates, start, e.position(), affiliated.at(e.date(), e.died() != null), left));
        }
        for (int y = start.day().getYear() + 1; most.compareTo(left) < 0 && y <= last.getYear(); y++) {
            LocalDate yearStart = LocalDate.of(y, 1, 1);
            most = most.max(covered(
                    s,
                    candidates,
                    start,
                    property.lastOnOrBefore(yearStart.minusDays(1)),
                    affiliated.at(yearStart, false),
                    left));
        }
        return most.min(left);
    }

    /**
     * The units the transferor and affiliated holders own at a position that may be substitutes (acquired in the
     * disposition's period; for a loss carried in, held before the first trade) or identical property acquired after
     * the day 31 days before the period begins: in each account, of each such acquisition, as many units as the account
     * has held at the least since (identical units within it being indistinguishable, its holding shows them gone only
     * by falling below them), at most what it holds.
     */
    private Units covered(
            Suspension s, Candidates candidates, Start start, int position, YearlyAffiliations.When when, Units limit) {
        Holder transferor = Holder.taxpayer(property.ownerAt(s.transferor(), position));
        Map<AccountId, Units> byAccount = null;
        for (Candidate c : candidates.substituted()) {
            if (c.from() <= position
                    && affiliated.affiliated(transferor, property.holderOf(c.account(), position), when)) {
                Units k = kept(s, c, position);
                if (k.compareTo(limit) >= 0) {
                    return limit;
                }
                if (k.signum() > 0) {
                    if (byAccount == null) {
                        byAccount = new HashMap<>();
                    }
                    byAccount.merge(c.account(), k, Units::plus);
                }
            }
        }
        LocalDate recent = start.day().minusDays(periodDays);
        var acquisitions = property.acquisitions(s.security());
        for (int i = Math.max(HeldProperty.firstOnOrAfter(acquisitions, recent), candidates.firstNew());
                i < acquisitions.size() && acquisitions.get(i).position() <= position;
                i++) {
            if (!candidates.substitutedAt().contains(i)) {
                if (byAccount == null) {
                    byAccount = new HashMap<>();
                }
                keep(byAccount, s, transferor, candidate(acquisitions.get(i), false), position, when);
            }
        }
        for (Candidate c : candidates.identical()) {
            if (!c.date().isBefore(recent)) {
                if (byAccount == null) {
                    byAccount = new HashMap<>();
                }
                keep(byAccount, s, transferor, c, position, when);
            }
        }
        if (byAccount == null) {
            return Units.ZERO;
        }
        Units total = Units.ZERO;
        for (var entry : byAccount.entrySet()) {
            total = total.plus(entry.getValue().min(property.units(entry.getKey(), s.security(), position)));
            if (total.compareTo(limit) >= 0) {
                return limit;
            }
        }
        return total;
    }

    /**
     * What the acquisitions since the day 31 days before a period begins keep covered as it begins, at least: every
     * suspension counts each of them there (as identical property, or substituted where acquired in its disposition's
     * period), so where they cover what's left, {@link #covered} would too. Worked out once for every suspension of
     * the security a transferor's losses share them with: a corporation buying back each month carries a loss for
     * each of its sales, each tested at every trade.
     */
    private Units recentlyCovered(Suspension s, Candidates candidates, Start start) {
        var acquisitions = property.acquisitions(s.security());
        int from = Math.max(
                HeldProperty.firstOnOrAfter(acquisitions, start.day().minusDays(periodDays)), candidates.firstNew());
        var recent = Recent.builder()
                .transferor(property.ownerAt(s.transferor(), start.position()))
                .security(s.security())
                .from(from)
                .position(start.position())
                .when(affiliated.at(start.day(), false))
                .build();
        return recentlyCoveredCache.computeIfAbsent(recent, r -> {
            Holder transferor = Holder.taxpayer(r.transferor());
            var byAccount = new HashMap<AccountId, Units>();
            for (int i = r.from();
                    i < acquisitions.size() && acquisitions.get(i).position() <= r.position();
                    i++) {
                keep(byAccount, s, transferor, candidate(acquisitions.get(i), false), r.position(), r.when());
            }
            Units total = Units.ZERO;
            for (var entry : byAccount.entrySet()) {
                total = total.plus(entry.getValue().min(property.units(entry.getKey(), s.security(), r.position())));
            }
            return total;
        });
    }

    /** Adds to its account's units what a candidate still has at a position, if an affiliated holder's then. */
    private void keep(
            Map<AccountId, Units> byAccount,
            Suspension s,
            Holder transferor,
            Candidate c,
            int position,
            YearlyAffiliations.When when) {
        if (c.from() <= position && affiliated.affiliated(transferor, property.holderOf(c.account(), position), when)) {
            byAccount.merge(c.account(), kept(s, c, position), Units::plus);
        }
    }

    /** As many of a candidate's units as its account has held at the least since, at a position. */
    private Units kept(Suspension s, Candidate c, int position) {
        return c.units()
                .min(property.lowest(c.account(), s.security(), c.from(), position))
                .max(Units.ZERO);
    }

    /** The first event after a position (they're in its order). */
    private static int firstAfter(List<HeldProperty.Event> events, int position) {
        int low = 0;
        int high = events.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (events.get(mid).position() <= position) {
                low = mid + 1;
            } else {
                high = mid;
            }
        }
        return low;
    }
}
