package com.jagsits.financial.planning.corporation.model;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.trust.Rollout;
import com.jagsits.financial.planning.trust.Trust;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Who holds a corporation's shares on a day: the plan's holders, but a trust's from its rollout's day (s. 107(2)), each
 * beneficiary it distributes to holding their share of each of its holdings, the trust the rest; and a freeze's new
 * shares the same, a trust's distributed where it subscribed for them by its rollout's day. A beneficiary already
 * holding shares keeps their entry, the distributed holdings added to it. What the distributed shares cost them is the
 * trust's cost amount immediately before (s. 107(2)(b)), or their fair market value where s. 107(4.1) applies (s.
 * 107(2.1)(b)): as the trust's year works it, where given ({@code costs}); else its adjusted cost base as entered, their
 * share of it. An alter ego or joint trust's shares are its settlor's until the day it was created, the settlor's
 * transfer to it (s. 73(1.01)): at their cost, the trust's as entered (s. 73(1.02)(b)(i)). A corporation of the plan's
 * wound up into its parent, the corporation holding all its shares (KnownCorporationReferences), has distributed its
 * shares of the others to it by its closing day's end (s. 88(1)(a)): from the day after, they're the parent's (up a
 * chain, a parent wound up in turn passing them on), at their cost amount, the adjusted cost base entered (s.
 * 88(1)(c)(ii): the plan has no figures at control, so no bump), with no dividends received on them before. A first
 * death's shares the spouse takes (InheritedShares) cost the spouse, from the year after it (the plan's convention: the
 * heir's from the next year), what the shares at death calculator worked out ({@code inherited}, its recipientCost: the
 * shares deemed sold at their value at it, the rest at the deceased's cost, s. 70(5)(b), 70(6)(d)), each of the
 * deceased's holdings of the class its part by their cost as entered (by their shares where it's nil). An earlier
 * death's estate with no heir to the shares holding part of a corporation has them redeemed (s. 84(3)): from the day
 * ({@code redeemed}), the holders whose shares it holds hold none of the corporation, each class's issued shares and
 * paid-up capital less theirs (s. 84(3)(a), T2 Schedule 50's holders and Schedule 33 line 103), the freeze's new shares
 * they held among them.
 *
 * @param rollouts    each trust's that has one
 * @param costs       trust → beneficiary → corporation → their cost of what it distributed them, shared among the
 *                    holdings and new shares by their adjusted cost base as entered (by their shares where it's nil)
 * @param settlements each alter ego or joint trust's settlor and the day it was created
 * @param windingsUp  each corporation wound up into its parent, its closing day and that parent
 * @param closings    each of the plan's corporations that closes, its closing day: wound up and dissolved by its end
 * @param inherited   by a deceased whose shares the spouse takes at a first death, what each class of each corporation
 *                    costs the spouse (the plan's round input, none until the first deaths are worked out)
 * @param redeemed    by corporation, the holders whose shares an earlier estate holds and the day it redeems them
 *                    (SharesAtDeaths.redeemed, the plan's round input too)
 */
@Builder(toBuilder = true)
public record Shareholders(
        Map<TrustId, Rollout> rollouts,
        Map<TrustId, Map<PersonId, Map<CorporationId, Money>>> costs,
        Map<TrustId, Settlement> settlements,
        Map<CorporationId, WindingUp> windingsUp,
        Map<CorporationId, LocalDate> closings,
        Map<PersonId, Inherited> inherited,
        Map<CorporationId, Map<PartyId, LocalDate>> redeemed) {

    public static final Shareholders AS_ENTERED = Shareholders.builder()
            .rollouts(Map.of())
            .costs(Map.of())
            .settlements(Map.of())
            .windingsUp(Map.of())
            .closings(Map.of())
            .inherited(Map.of())
            .redeemed(Map.of())
            .build();

    @SuppressWarnings("ConstantValue") // a builder leaving windingsUp, closings, inherited or redeemed out passes null
    public Shareholders {
        rollouts = unmodifiableMap(new LinkedHashMap<>(rollouts));
        costs = Map.copyOf(costs);
        settlements = Map.copyOf(settlements);
        windingsUp = windingsUp == null ? Map.of() : Map.copyOf(windingsUp);
        closings = closings == null ? Map.of() : Map.copyOf(closings);
        inherited = inherited == null ? Map.of() : Map.copyOf(inherited);
        redeemed = redeemed == null
                ? Map.of()
                : SharesAtDeaths.builder()
                        .inherited(Map.of())
                        .redeemed(redeemed)
                        .build()
                        .redeemed();
    }

    /** The day the corporation redeems the holder's shares from an earlier death's estate on or before {@code date}. */
    public Optional<LocalDate> findRedeemedBy(CorporationId corporation, PartyId holder, LocalDate date) {
        return Optional.ofNullable(redeemed.getOrDefault(corporation, Map.of()).get(holder))
                .filter(day -> !day.isAfter(date));
    }

    /**
     * A first death's shares the spouse took: the day of the death, and by corporation and class what they cost the
     * spouse (the shares at death calculator's recipientCost; a freeze's frozen and new shares by the classes its
     * wind-up names them, which FrozenShares reads).
     *
     * @param frozenShares by corporation with a freeze, the deceased's shares it froze: their first growth shares in
     *                     order, as many as that (ShareValues.frozenOf), the frozen shares' holdings, which keep their
     *                     cost as entered
     */
    @Builder(toBuilder = true)
    public record Inherited(
            LocalDate death,
            Map<CorporationId, Map<ShareClassId, Money>> costs,
            Map<CorporationId, BigDecimal> frozenShares) {

        public Inherited {
            requireNonNull(death);
            var copied = new LinkedHashMap<CorporationId, Map<ShareClassId, Money>>();
            costs.forEach((id, byClass) -> copied.put(id, unmodifiableMap(new LinkedHashMap<>(byClass))));
            costs = unmodifiableMap(copied);
            frozenShares = Map.copyOf(frozenShares);
        }

        /** What the class of the corporation costs the spouse; none where the deceased held none at the death. */
        public Optional<Money> findCost(CorporationId corporation, ShareClassId shareClass) {
            return Optional.ofNullable(costs.getOrDefault(corporation, Map.of()).get(shareClass));
        }
    }

    /**
     * A first death's shares the spouse took ({@code inherited}) of the person who died before {@code date}: from the
     * day after the death, as a freeze's redemptions take them (FreezeRedemptionTracker).
     */
    public Optional<Inherited> findInheritedBefore(PartyId deceased, LocalDate date) {
        return deceased.findPerson()
                .flatMap(p -> Optional.ofNullable(inherited.get(p)))
                .filter(i -> i.death().isBefore(date));
    }

    /** A corporation's winding-up into its parent under s. 88(1): its closing day, by whose end it has distributed. */
    @Builder(toBuilder = true)
    public record WindingUp(LocalDate day, CorporationId parentId) {}

    /**
     * These, with each of the plan's corporations that closes held by one corporation alone (no freeze's growth shares
     * beside it) wound up into it on its closing day, and every closing day.
     */
    public Shareholders woundUp(List<Corporation> corporations, LifeEvents events) {
        var woundUp = new LinkedHashMap<CorporationId, WindingUp>();
        var closed = new LinkedHashMap<CorporationId, LocalDate>();
        for (var c : corporations) {
            events.findClosing(c.getId()).ifPresent(day -> closed.put(c.getId(), day));
            var holders = c.getShareholders().stream()
                    .map(Corporation.Shareholder::getHolderId)
                    .distinct()
                    .toList();
            if (holders.size() != 1 || c.findFreeze().isPresent()) {
                continue;
            }
            holders.getFirst()
                    .findCorporation()
                    .ifPresent(parent -> events.findClosing(c.getId())
                            .ifPresent(day -> woundUp.put(
                                    c.getId(),
                                    WindingUp.builder()
                                            .day(day)
                                            .parentId(parent)
                                            .build())));
        }
        return toBuilder().windingsUp(woundUp).closings(closed).build();
    }

    /**
     * The corporations standing on the day: one closed before it was wound up and dissolved then, its shares no one's
     * property and what it had paid out, so a later value doesn't wind it up again (its parent took what its winding-up
     * passes, s. 88(1)(e.2), once).
     */
    public List<Corporation> standingOn(List<Corporation> corporations, LocalDate date) {
        if (closings.isEmpty()) {
            return corporations;
        }
        return corporations.stream().filter(c -> !closedBefore(c.getId(), date)).toList();
    }

    /** Whether the corporation closed before the day. */
    public boolean closedBefore(CorporationId id, LocalDate date) {
        return closedBefore(closings.get(id), date);
    }

    /**
     * Whether a corporation closing on {@code closing} (none: it doesn't close) has closed before the day: wound up and
     * dissolved by the end of its closing day, it stands on that day, so one closing on the day of a death stands
     * immediately before it (s. 70(5)(a)), a convention (docs/model/shares-at-death.md).
     */
    public static boolean closedBefore(@Nullable LocalDate closing, LocalDate date) {
        return closing != null && closing.isBefore(date);
    }

    /**
     * Who holds what {@code holder} held on the day: a corporation wound up before it, its parent (up a chain); the
     * corporation whose winding-up passed the shares to it, the latest closing on the way (a parent closing before its
     * subsidiary has passed the subsidiary's shares on by then, so the subsidiary's distribute to whoever holds it on
     * its closing day), and that day; else the holder itself, and none.
     */
    public Passed passedOn(PartyId holder, LocalDate date) {
        PartyId now = holder;
        CorporationId from = null;
        LocalDate day = null;
        var w = woundUpBefore(now, date);
        while (w.isPresent()) {
            if (day == null || w.get().day().isAfter(day)) {
                from = now.findCorporation().orElseThrow();
                day = w.get().day();
            }
            now = w.get().parentId();
            w = woundUpBefore(now, date);
        }
        return Passed.builder().holderId(now).fromId(from).day(day).build();
    }

    /**
     * Who holds a holder's shares on a day, the corporation whose winding-up passed them to it and that day; none:
     * never passed.
     */
    @Builder
    public record Passed(
            PartyId holderId,
            @Nullable CorporationId fromId,
            @Nullable LocalDate day) {

        public Optional<CorporationId> findFromId() {
            return Optional.ofNullable(fromId);
        }

        public Optional<LocalDate> findDay() {
            return Optional.ofNullable(day);
        }
    }

    private Optional<WindingUp> woundUpBefore(PartyId holder, LocalDate date) {
        return holder.findCorporation()
                .flatMap(id -> Optional.ofNullable(windingsUp.get(id)))
                .filter(w -> w.day().isBefore(date));
    }

    /** The settlor who transferred the trust its shares, and the day they did: the day it was created. */
    @Builder(toBuilder = true)
    public record Settlement(PersonId settlorId, LocalDate date) {}

    /** Their trusts' rollouts and settlements: who ever held, with no cost read. */
    public static Shareholders of(List<Trust> trusts) {
        var rollouts = new LinkedHashMap<TrustId, Rollout>();
        var settlements = new LinkedHashMap<TrustId, Settlement>();
        trusts.forEach(trust -> {
            trust.findRollout().ifPresent(rollout -> rollouts.put(trust.getId(), rollout));
            trust.findSettlorId()
                    .ifPresent(settlor -> settlements.put(
                            trust.getId(),
                            Settlement.builder()
                                    .settlorId(settlor)
                                    .date(trust.getCreated())
                                    .build()));
        });
        return Shareholders.builder()
                .rollouts(rollouts)
                .costs(Map.of())
                .settlements(settlements)
                .inherited(Map.of())
                .build();
    }

    /**
     * Their trusts' rollouts and settlements, the corporations' windings-up into their parents (woundUp), and what the
     * deaths' shares became ({@code atDeaths}, the run's round input): the first deaths' shares the spouses took at what
     * they cost them, and the earlier estates' shares the corporations redeemed.
     */
    public static Shareholders of(
            List<Trust> trusts, List<Corporation> corporations, LifeEvents events, SharesAtDeaths atDeaths) {
        return of(trusts).woundUp(corporations, events).toBuilder()
                .inherited(atDeaths.inherited())
                .redeemed(atDeaths.redeemed())
                .build();
    }

    /** These, the distributed shares costing the beneficiaries what the trusts' years worked out. */
    public Shareholders withCosts(Map<TrustId, Map<PersonId, Map<CorporationId, Money>>> costs) {
        return toBuilder().costs(costs).build();
    }

    /** These but the trust's rollout: who holds the shares immediately before it. */
    public Shareholders before(TrustId trust) {
        var others = new LinkedHashMap<>(rollouts);
        others.remove(trust);
        return toBuilder().rollouts(others).build();
    }

    /** The corporations with their holders on the day. */
    public List<Corporation> on(List<Corporation> corporations, LocalDate date) {
        if (rollouts.isEmpty()
                && settlements.isEmpty()
                && windingsUp.isEmpty()
                && inherited.isEmpty()
                && redeemed.isEmpty()) {
            return corporations;
        }
        return corporations.stream()
                .map(c -> redeemedBy(c, date).withShareholders(on(c, date)))
                .toList();
    }

    /** What a class's capital keeps of the {@code redeemed} part of its shares cancelled. */
    private static Money left(Money capital, Ratio redeemed) {
        return capital.minus(capital.times(redeemed, RoundingMode.HALF_UP)).atLeastZero();
    }

    /**
     * The corporation with each class's paid-up capital less the redeemed shares' part of it by {@code date}, split
     * equally among the class's shares issued (s. 89(1) "paid-up capital"; s. 84(3), the shares redeemed cancelled),
     * and its stated capital account where given less the same part of it (its corporations statute's rule reducing the
     * stated capital account by the shares redeemed over the class's issued shares).
     */
    private Corporation redeemedBy(Corporation corporation, LocalDate date) {
        var byHolder = redeemed.get(corporation.getId());
        if (byHolder == null || byHolder.values().stream().allMatch(day -> day.isAfter(date))) {
            return corporation;
        }
        var issued = new LinkedHashMap<ShareClassId, BigDecimal>();
        var gone = new LinkedHashMap<ShareClassId, BigDecimal>();
        // With no holdings entered, each holder holds one share of the one class (IssuedShares.of).
        boolean entered = corporation.getShareholders().stream()
                .anyMatch(h -> !h.getHoldings().isEmpty());
        var only = corporation.getShareClasses().size() == 1
                ? corporation.getShareClasses().getFirst().getId()
                : null;
        for (var holder : corporation.getShareholders()) {
            boolean redeemedFrom = findRedeemedBy(corporation.getId(), holder.getHolderId(), date)
                    .isPresent();
            if (!entered && only != null) {
                issued.merge(only, BigDecimal.ONE, BigDecimal::add);
                if (redeemedFrom) {
                    gone.merge(only, BigDecimal.ONE, BigDecimal::add);
                }
            }
            for (var h : holder.getHoldings()) {
                issued.merge(h.getShareClassId(), h.getShares(), BigDecimal::add);
                if (redeemedFrom) {
                    gone.merge(h.getShareClassId(), h.getShares(), BigDecimal::add);
                }
            }
        }
        if (gone.isEmpty()) {
            return corporation;
        }
        return corporation.withShareClasses(corporation.getShareClasses().stream()
                .map(c -> {
                    var out = gone.get(c.getId());
                    var of = issued.get(c.getId());
                    if (out == null || of == null || of.signum() <= 0) {
                        return c;
                    }
                    var redeemed = Ratio.of(out, of);
                    return c.toBuilder()
                            .paidUpCapital(left(c.getPaidUpCapital(), redeemed))
                            .statedCapital(c.findStatedCapital()
                                    .map(stated -> left(stated, redeemed))
                                    .orElse(null))
                            .build();
                })
                .toList());
    }

    /**
     * The corporations with their holders as entered but the windings-up's: a corporation wound up before the day
     * holding nothing, its parent what it held.
     */
    public List<Corporation> woundUpBy(List<Corporation> corporations, LocalDate date) {
        if (windingsUp.isEmpty()) {
            return corporations;
        }
        return corporations.stream()
                .map(c -> c.withShareholders(passed(c.getShareholders(), date)))
                .toList();
    }

    public List<Corporation.Shareholder> on(Corporation corporation, LocalDate date) {
        return redeemed(corporation, inherited(corporation, distributed(corporation, date), date), date);
    }

    /** The holders, those whose shares an earlier estate held gone from the day the corporation redeemed them. */
    private List<Corporation.Shareholder> redeemed(
            Corporation corporation, List<Corporation.Shareholder> holders, LocalDate date) {
        if (!redeemed.containsKey(corporation.getId())) {
            return holders;
        }
        return holders.stream()
                .filter(h -> findRedeemedBy(corporation.getId(), h.getHolderId(), date)
                        .isEmpty())
                .toList();
    }

    /** The holders on the day, a trust's shares distributed from its rollout's day. */
    private List<Corporation.Shareholder> distributed(Corporation corporation, LocalDate date) {
        var holders = passed(settled(corporation.getShareholders(), date), date);
        if (holders.stream().noneMatch(h -> rolledOutBy(h, date).isPresent())) {
            return holders;
        }
        var on = new ArrayList<Corporation.Shareholder>();
        for (var holder : holders) {
            var rollout = rolledOutBy(holder, date);
            if (rollout.isEmpty()) {
                on.add(holder);
                continue;
            }
            Rate kept = Rate.ONE;
            for (var distribution : rollout.get().getDistributions()) {
                kept = kept.minus(distribution.getShare());
            }
            if (kept.isPositive()) {
                on.add(holder.withHoldings(part(holder.getHoldings(), kept)));
            }
        }
        // What each beneficiary received, after what they held, in the order of the rollouts' days (a freezor's frozen
        // shares are the first they hold: ShareValues).
        var received = new LinkedHashMap<PartyId, List<Corporation.Holding>>();
        var rolledOut = holders.stream()
                .filter(h -> rolledOutBy(h, date).isPresent())
                .sorted(Comparator.comparing(
                        h -> rolledOutBy(h, date).orElseThrow().getDate()))
                .toList();
        for (var holder : rolledOut) {
            var rollout = rolledOutBy(holder, date).orElseThrow();
            for (var distribution : rollout.getDistributions()) {
                var cost = cost(holder.getHolderId(), distribution.getPersonId(), corporation);
                var part = part(holder.getHoldings(), distribution.getShare());
                var entered = Entered.of(corporation, holder.getHolderId(), rollout);
                received.computeIfAbsent(distribution.getPersonId(), _ -> new ArrayList<>())
                        .addAll(cost.map(c -> costing(holder.getHoldings(), part, c, entered))
                                .orElse(part));
            }
        }
        for (int i = 0; i < on.size(); i++) {
            var holder = on.get(i);
            var more = received.remove(holder.getHolderId());
            if (more != null) {
                var combined =
                        new ArrayList<Corporation.Holding>(holder.getHoldings().size() + more.size());
                combined.addAll(holder.getHoldings());
                combined.addAll(more);
                on.set(i, holder.toBuilder().holdings(combined).build());
            }
        }
        received.forEach((id, holdings) -> on.add(Corporation.Shareholder.builder()
                .holderId(id)
                .holdings(holdings)
                .build()));
        return List.copyOf(on);
    }

    /**
     * The holders, a deceased's shares the spouse took at a first death before the day's year costing what they cost
     * the spouse: each class's {@code inherited} cost over the deceased's holdings of it, by their cost (by their
     * shares where it's nil); the holdings a freeze froze keep theirs (the frozen shares' cost is FrozenShares').
     */
    private List<Corporation.Shareholder> inherited(
            Corporation corporation, List<Corporation.Shareholder> holders, LocalDate date) {
        if (inherited.isEmpty()) {
            return holders;
        }
        Year year = Year.from(date);
        var on = new ArrayList<Corporation.Shareholder>(holders.size());
        for (var holder : holders) {
            var death = holder.getHolderId()
                    .findPerson()
                    .flatMap(p -> Optional.ofNullable(inherited.get(p)))
                    .filter(i -> Year.from(i.death()).isBefore(year))
                    .filter(i -> i.costs().containsKey(corporation.getId()));
            on.add(death.map(i -> holder.withHoldings(costing(
                            corporation,
                            holder.getHoldings(),
                            getRequired(i.costs(), corporation.getId()),
                            i.frozenShares().getOrDefault(corporation.getId(), BigDecimal.ZERO))))
                    .orElse(holder));
        }
        return List.copyOf(on);
    }

    /**
     * Each holding of a class {@code byClass} costs costing its part of that cost, weighed within the class among the
     * holdings with none of the {@code frozen} first growth shares, which keep theirs.
     */
    private static List<Corporation.Holding> costing(
            Corporation corporation,
            List<Corporation.Holding> holdings,
            Map<ShareClassId, Money> byClass,
            BigDecimal frozen) {
        var unfrozen = new ArrayList<Corporation.Holding>(holdings.size());
        var isFrozen = new boolean[holdings.size()];
        BigDecimal left = frozen;
        for (int i = 0; i < holdings.size(); i++) {
            var holding = holdings.get(i);
            if (left.signum() > 0 && corporation.isGrowthClass(holding.getShareClassId())) {
                left = left.subtract(holding.getShares());
                isFrozen[i] = true;
            } else {
                unfrozen.add(holding);
            }
        }
        var costed = new ArrayList<Corporation.Holding>(holdings.size());
        for (int i = 0; i < holdings.size(); i++) {
            var holding = holdings.get(i);
            var cost = byClass.get(holding.getShareClassId());
            if (cost == null || isFrozen[i]) {
                costed.add(holding);
                continue;
            }
            var ofClass = unfrozen.stream()
                    .filter(h -> h.getShareClassId().equals(holding.getShareClassId()))
                    .toList();
            Money costBase = Money.sum(ofClass.stream()
                    .map(Corporation.Holding::getAdjustedCostBase)
                    .toList());
            BigDecimal shares =
                    ofClass.stream().map(Corporation.Holding::getShares).reduce(BigDecimal.ZERO, BigDecimal::add);
            var weight = Entered.builder().costBase(costBase).shares(shares).build();
            costed.add(holding.withAdjustedCostBase(
                    cost.times(weight.weight(holding.getAdjustedCostBase(), holding.getShares()))));
        }
        return costed;
    }

    /**
     * The freeze's new shares by holder on the day, each holder once, but a trust's distributed from its rollout's day
     * where the freeze took effect by then (its day, the first January 1 on or after its date): a rollout before it
     * leaves the trust subscribing for them itself and keeping them.
     */
    public Map<PartyId, Corporation.Freeze.NewShares> newShares(Corporation corporation, LocalDate date) {
        var shares = new LinkedHashMap<PartyId, Corporation.Freeze.NewShares>();
        var freeze = corporation.findFreeze();
        if (freeze.isEmpty()) {
            return shares;
        }
        var freezeDay = freeze.get().getYear().atDay(1);
        for (var h : freeze.get().getShareholders()) {
            if (findRedeemedBy(corporation.getId(), h.getHolderId(), date).isPresent()) {
                continue;
            }
            var rollout =
                    rolledOutBy(h.getHolderId(), date).filter(r -> !r.getDate().isBefore(freezeDay));
            if (rollout.isEmpty()) {
                shares.merge(h.getHolderId(), h, Shareholders::plus);
                continue;
            }
            var entered = Entered.of(corporation, h.getHolderId(), rollout.get());
            Rate kept = Rate.ONE;
            for (var distribution : rollout.get().getDistributions()) {
                kept = kept.minus(distribution.getShare());
                var part = part(h, distribution.getShare()).withHolderId(distribution.getPersonId());
                var cost = cost(h.getHolderId(), distribution.getPersonId(), corporation);
                if (cost.isPresent()) {
                    part = part.withAdjustedCostBase(
                            cost.get().times(entered.weight(h.getAdjustedCostBase(), h.getShares())));
                }
                shares.merge(distribution.getPersonId(), part, Shareholders::plus);
            }
            if (kept.isPositive()) {
                shares.merge(h.getHolderId(), part(h, kept), Shareholders::plus);
            }
        }
        return shares;
    }

    /** The days from which the corporation's holders differ from the day before's, in order. */
    public List<LocalDate> changes(Corporation corporation) {
        if (rollouts.isEmpty() && settlements.isEmpty() && windingsUp.isEmpty() && redeemed.isEmpty()) {
            return List.of();
        }
        var days = new java.util.TreeSet<LocalDate>();
        var holders = corporation.getShareholders();
        for (int i = 0; i < holders.size(); i++) {
            var holderId = holders.get(i).getHolderId();
            var trust = holderId.findTrust();
            if (trust.isPresent()) {
                var tid = trust.get();
                var settlement = settlements.get(tid);
                if (settlement != null) {
                    days.add(settlement.date());
                }
                var rollout = rollouts.get(tid);
                if (rollout != null) {
                    days.add(rollout.getDate());
                }
            }
            if (!windingsUp.isEmpty()) {
                days.addAll(woundUpDays(holderId));
            }
        }
        if (!rollouts.isEmpty()) {
            var freeze = corporation.findFreeze();
            if (freeze.isPresent()) {
                for (var ns : freeze.get().getShareholders()) {
                    var trust = ns.getHolderId().findTrust();
                    if (trust.isPresent()) {
                        var rollout = rollouts.get(trust.get());
                        if (rollout != null) {
                            days.add(rollout.getDate());
                        }
                    }
                }
            }
        }
        var redeemedMap = redeemed.get(corporation.getId());
        if (redeemedMap != null) {
            days.addAll(redeemedMap.values());
        }
        return days.isEmpty() ? List.of() : List.copyOf(days);
    }

    /** Those a trust holding its shares or subscribing for its freeze's new shares distributes them to (Rollout). */
    public Set<PersonId> recipients(Corporation corporation) {
        var recipients = new LinkedHashSet<PersonId>();
        if (rollouts.isEmpty()) {
            return recipients;
        }
        var newHolders = corporation.findFreeze().stream()
                .flatMap(f -> f.getShareholders().stream())
                .map(Corporation.Freeze.NewShares::getHolderId);
        Stream.concat(corporation.getShareholders().stream().map(Corporation.Shareholder::getHolderId), newHolders)
                .flatMap(h -> h.findTrust().stream())
                .flatMap(id -> Optional.ofNullable(rollouts.get(id)).stream())
                .forEach(rollout -> rollout.getDistributions().forEach(d -> recipients.add(d.getPersonId())));
        return recipients;
    }

    /** The holders on the day, a corporation wound up before it holding nothing: its shares its parent's (WindingUp). */
    private List<Corporation.Shareholder> passed(List<Corporation.Shareholder> holders, LocalDate date) {
        if (holders.stream().noneMatch(h -> woundUpBefore(h.getHolderId(), date).isPresent())) {
            return holders;
        }
        var on = new LinkedHashMap<PartyId, Corporation.Shareholder>();
        for (var holder : holders) {
            var now = passedOn(holder.getHolderId(), date).holderId();
            var passed = now.equals(holder.getHolderId())
                    ? holder
                    : Corporation.Shareholder.builder()
                            .holderId(now)
                            .holdings(holder.getHoldings().stream()
                                    .map(Shareholders::receivedNothing)
                                    .toList())
                            .build();
            on.merge(
                    now,
                    passed,
                    (a, b) -> a.toBuilder()
                            .holdings(Stream.concat(a.getHoldings().stream(), b.getHoldings().stream())
                                    .toList())
                            .build());
        }
        return List.copyOf(on.values());
    }

    /** The holders on the day, a trust not yet created holding nothing: its shares its settlor's (Settlement). */
    private List<Corporation.Shareholder> settled(List<Corporation.Shareholder> holders, LocalDate date) {
        if (holders.stream().noneMatch(h -> unsettled(h.getHolderId(), date).isPresent())) {
            return holders;
        }
        var on = new ArrayList<Corporation.Shareholder>();
        var transferred = new LinkedHashMap<PartyId, List<Corporation.Holding>>();
        for (var holder : holders) {
            var settlement = unsettled(holder.getHolderId(), date);
            if (settlement.isPresent()) {
                transferred
                        .computeIfAbsent(settlement.get().settlorId(), _ -> new ArrayList<>())
                        .addAll(holder.getHoldings());
            } else {
                on.add(holder);
            }
        }
        for (int i = 0; i < on.size(); i++) {
            var holder = on.get(i);
            var more = transferred.remove(holder.getHolderId());
            if (more != null) {
                var combined =
                        new ArrayList<Corporation.Holding>(holder.getHoldings().size() + more.size());
                combined.addAll(holder.getHoldings());
                combined.addAll(more);
                on.set(i, holder.toBuilder().holdings(combined).build());
            }
        }
        transferred.forEach((id, holdings) -> on.add(Corporation.Shareholder.builder()
                .holderId(id)
                .holdings(holdings)
                .build()));
        return List.copyOf(on);
    }

    /** The days after which the holder's shares pass on, up a chain of windings-up: each the day after a closing. */
    private List<LocalDate> woundUpDays(PartyId holder) {
        var days = new ArrayList<LocalDate>();
        var w = holder.findCorporation().flatMap(id -> Optional.ofNullable(windingsUp.get(id)));
        while (w.isPresent() && days.size() <= windingsUp.size()) {
            days.add(w.get().day().plusDays(1));
            w = Optional.ofNullable(windingsUp.get(w.get().parentId()));
        }
        return days;
    }

    private Optional<Settlement> unsettled(PartyId holder, LocalDate date) {
        return holder.findTrust()
                .flatMap(id -> Optional.ofNullable(settlements.get(id)))
                .filter(settlement -> date.isBefore(settlement.date()));
    }

    private Optional<Money> cost(PartyId trust, PersonId person, Corporation corporation) {
        return Optional.ofNullable(costs.get(trust.findTrust().orElseThrow()))
                .map(byPerson -> byPerson.get(person))
                .map(byCorporation -> byCorporation.get(corporation.getId()));
    }

    private Optional<Rollout> rolledOutBy(Corporation.Shareholder holder, LocalDate date) {
        return rolledOutBy(holder.getHolderId(), date);
    }

    private Optional<Rollout> rolledOutBy(PartyId holder, LocalDate date) {
        return holder.findTrust()
                .flatMap(id -> Optional.ofNullable(rollouts.get(id)))
                .filter(rollout -> !rollout.getDate().isAfter(date));
    }

    private static List<Corporation.Holding> part(List<Corporation.Holding> holdings, Rate share) {
        return holdings.stream()
                .map(h -> h.toBuilder()
                        .shares(h.getShares().multiply(share.value()))
                        .adjustedCostBase(
                                h.getAdjustedCostBase().times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .dividendsReceivedBefore(h.getDividendsReceivedBefore()
                                .times(share)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .capitalDividendsReceivedBefore(Money.ZERO)
                        .taxableDividendsReceivedBefore(Money.ZERO)
                        .ownedSince(null)
                        .build())
                .toList();
    }

    /**
     * A holding passed to another holder: what was received on it before the plan was the one passing it's, not the
     * receiver's (s. 112(3): "received by the taxpayer"), and the receiver acquired it when it passed, not on the day
     * the one passing it did (s. 112(3.01)(b)).
     */
    private static Corporation.Holding receivedNothing(Corporation.Holding holding) {
        return holding.toBuilder()
                .ownedSince(null)
                .dividendsReceivedBefore(Money.ZERO)
                .capitalDividendsReceivedBefore(Money.ZERO)
                .taxableDividendsReceivedBefore(Money.ZERO)
                .build();
    }

    private static Corporation.Freeze.NewShares part(Corporation.Freeze.NewShares shares, Rate share) {
        return shares.toBuilder()
                .shares(shares.getShares().multiply(share.value()))
                .adjustedCostBase(
                        shares.getAdjustedCostBase().times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .build();
    }

    private static Corporation.Freeze.NewShares plus(Corporation.Freeze.NewShares a, Corporation.Freeze.NewShares b) {
        return a.toBuilder()
                .shares(a.getShares().add(b.getShares()))
                .adjustedCostBase(a.getAdjustedCostBase().plus(b.getAdjustedCostBase()))
                .build();
    }

    /** Each part of a holding costing its share of {@code cost}, weighed by the whole holding as entered. */
    private static List<Corporation.Holding> costing(
            List<Corporation.Holding> holdings, List<Corporation.Holding> parts, Money cost, Entered entered) {
        var costed = new ArrayList<Corporation.Holding>();
        for (int i = 0; i < parts.size(); i++) {
            var whole = holdings.get(i);
            costed.add(parts.get(i)
                    .withAdjustedCostBase(cost.times(entered.weight(whole.getAdjustedCostBase(), whole.getShares()))));
        }
        return costed;
    }

    /**
     * What a trust distributes of a corporation, as entered: its holdings, and its new shares where the freeze took
     * effect by the rollout. A beneficiary's cost of it is shared among them by their adjusted cost base (by their
     * shares where it's nil); a share's weight is the same in any part of them.
     */
    @Builder(toBuilder = true)
    private record Entered(Money costBase, BigDecimal shares) {

        static Entered of(Corporation corporation, PartyId trust, Rollout rollout) {
            Money costBase = Money.ZERO;
            BigDecimal shares = BigDecimal.ZERO;
            for (var holder : corporation.getShareholders()) {
                if (holder.getHolderId().equals(trust)) {
                    for (var h : holder.getHoldings()) {
                        costBase = costBase.plus(h.getAdjustedCostBase());
                        shares = shares.add(h.getShares());
                    }
                }
            }
            var freeze = corporation
                    .findFreeze()
                    .filter(f -> !rollout.getDate().isBefore(f.getYear().atDay(1)));
            for (var h : freeze.map(Corporation.Freeze::getShareholders).orElse(List.of())) {
                if (h.getHolderId().equals(trust)) {
                    costBase = costBase.plus(h.getAdjustedCostBase());
                    shares = shares.add(h.getShares());
                }
            }
            return Entered.builder().costBase(costBase).shares(shares).build();
        }

        Ratio weight(Money costBaseOf, BigDecimal sharesOf) {
            if (costBase.isPositive()) {
                return Ratio.of(costBaseOf, costBase);
            }
            return shares.signum() > 0 ? Ratio.of(sharesOf, shares) : Ratio.ONE;
        }
    }
}
