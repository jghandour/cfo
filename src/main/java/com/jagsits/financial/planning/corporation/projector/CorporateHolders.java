package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.ShareLoss;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.corporate.tax.DividendOnShares;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.IssuedShares;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Who a closing corporation pays up to: its holders and their shares, as the calculator's wind-up takes them, and each
 * one's part and gain or loss on the shares as it gives them back (s. 84(2), s. 54 "proceeds of disposition" (j)).
 *
 * @param holders     the plan corporations holding it, in order; none: what it pays leaves the plan
 * @param classes     its classes the holders hold shares of, each a class with a redemption value paid it first
 * @param shareClasses  every class of its shares, as the calculator's wind-up takes them
 * @param costBases     each holder's adjusted cost base of its shares, all classes together
 * @param dividendsBefore each holder's dividends received on its shares before the plan that s. 112(3)(b) counts
 * @param notAtArmsLength each holder's persons not at arm's length immediately before the winding-up (s. 251(1))
 * @param atTheDistribution each holder's persons not at arm's length when it receives the winding-up's dividends (s.
 *     112(3.01)(a))
 * @param facts         what s. 112(3.01)(a) asks of each dividend it pays a holder, on its day
 * @param planStart     the plan's start: when the holders last acquired shares of a class (s. 112(3.01)(b)) where the
 *     holding gives no ownedSince, a closing corporation's holders being plan corporations whose shares no plan event
 *     adds to (ParentCorporation.atClosing), but {@code acquiredOn}'s; the day s. 112(3.01)(a) is read on for the
 *     dividends received before it
 * @param acquiredOn      each holder that received its shares on a holder's winding-up before it (s. 88(1)(a)): that
 *     closing day, the last it acquired them
 * @param sharesDistributed the shares it holds of the plan's corporations still open after its closing day, passing to
 *     its parent as they are (s. 88(1)(a)), at their cost amount: the parent holds all its shares
 *     (KnownCorporationReferences), so no value is read
 * @param otherHeld       each person's shares of each class it cancels, as {@link OtherHeld}
 * @param freeze          its estate freeze in effect on its closing day; none: none is
 */
@Builder(toBuilder = true)
record CorporateHolders(
        CorporationId payer,
        List<CorporationId> holders,
        List<ClassHeld> classes,
        List<WindUpYear.ClassOfShares> shareClasses,
        Map<CorporationId, Money> costBases,
        Map<CorporationId, Money> dividendsBefore,
        Map<CorporationId, List<PartyId>> notAtArmsLength,
        Map<CorporationId, List<PartyId>> atTheDistribution,
        DividendFacts facts,
        LocalDate planStart,
        Map<CorporationId, LocalDate> acquiredOn,
        List<WindUpYear.SharesDistributed> sharesDistributed,
        List<WindUpYear.OtherShareholder> otherShareholders,
        Map<PartyId, Money> otherCostBases,
        Map<PartyId, Map<ShareClassId, OtherHeld>> otherHeld,
        @Nullable ClosingFreezeClasses freeze) {

    CorporateHolders {
        requireNonNull(payer);
        holders = List.copyOf(holders);
        classes = List.copyOf(classes);
        shareClasses = List.copyOf(shareClasses);
        costBases = unmodifiableMap(new LinkedHashMap<>(costBases));
        dividendsBefore = unmodifiableMap(new LinkedHashMap<>(dividendsBefore));
        notAtArmsLength = unmodifiableMap(new LinkedHashMap<>(notAtArmsLength));
        atTheDistribution = unmodifiableMap(new LinkedHashMap<>(atTheDistribution));
        requireNonNull(facts);
        requireNonNull(planStart);
        acquiredOn = unmodifiableMap(new LinkedHashMap<>(acquiredOn));
        sharesDistributed = List.copyOf(sharesDistributed);
        otherShareholders = List.copyOf(otherShareholders);
        otherCostBases = unmodifiableMap(new LinkedHashMap<>(otherCostBases));
        otherHeld = unmodifiableMap(new LinkedHashMap<>(otherHeld));
    }

    /**
     * What each person received on its shares in the plan's years before its winding-up (PersonsDividendsOnShares), by
     * the class they hold at the closing, and every class together.
     *
     * @param carried by the class they hold at the closing, those received on the shares a freeze exchanged for it
     *     (s. 112(7)), apart from {@code byClass}
     * @param excludedAtTheClosing the persons whose capital dividend on the winding-up s. 112(3.01) leaves out of
     *     (3)(a)(i) (PersonsExcludedDividends); the others above are already without those it leaves out
     * @param excludedBefore the persons whose capital dividends before the plan s. 112(3.01) leaves out at the closing
     *     (PersonsExcludedDividends.leftOutBefore)
     */
    @Builder
    record PlanDividends(
            Map<PartyId, Dividends> total,
            Map<PartyId, Map<ShareClassId, Dividends>> byClass,
            Map<PartyId, Map<ShareClassId, Dividends>> carried,
            Set<PartyId> excludedAtTheClosing,
            Set<PartyId> excludedBefore) {

        static final PlanDividends NONE = PlanDividends.builder()
                .total(Map.of())
                .byClass(Map.of())
                .carried(Map.of())
                .excludedAtTheClosing(Set.of())
                .excludedBefore(Set.of())
                .build();

        PlanDividends {
            total = unmodifiableMap(new LinkedHashMap<>(total));
            byClass = unmodifiableMap(new LinkedHashMap<>(byClass));
            carried = unmodifiableMap(new LinkedHashMap<>(carried));
            excludedAtTheClosing = Set.copyOf(excludedAtTheClosing);
            excludedBefore = Set.copyOf(excludedBefore);
        }
    }

    /** Each person's classes they hold on the closing day. */
    Map<PartyId, Set<ShareClassId>> classesHeld() {
        var held = new LinkedHashMap<PartyId, Set<ShareClassId>>();
        otherHeld.forEach((id, byClass) -> held.put(id, byClass.keySet()));
        return held;
    }

    /**
     * A person's shares of a class on the closing day, as the plan enters them: their adjusted cost base and the
     * dividends received on them before the plan that s. 112(3)(a) reads.
     *
     * @param capitalBefore (i): the capital dividends, but those s. 112(3.01) leaves out
     * @param taxableBefore (ii): every taxable dividend
     * @param carriedCapital (i): those received on the shares a freeze exchanged for them (s. 112(7))
     * @param carriedTaxable (ii): the same
     */
    @Builder(toBuilder = true)
    record OtherHeld(Money cost, Money capitalBefore, Money taxableBefore, Money carriedCapital, Money carriedTaxable) {

        static final OtherHeld NONE = OtherHeld.builder()
                .cost(Money.ZERO)
                .capitalBefore(Money.ZERO)
                .taxableBefore(Money.ZERO)
                .carriedCapital(Money.ZERO)
                .carriedTaxable(Money.ZERO)
                .build();

        OtherHeld {
            requireNonNull(cost);
            requireNonNull(capitalBefore);
            requireNonNull(taxableBefore);
            requireNonNull(carriedCapital);
            requireNonNull(carriedTaxable);
        }

        OtherHeld plus(OtherHeld other) {
            return toBuilder()
                    .cost(cost.plus(other.cost()))
                    .capitalBefore(capitalBefore.plus(other.capitalBefore()))
                    .taxableBefore(taxableBefore.plus(other.taxableBefore()))
                    .carriedCapital(carriedCapital.plus(other.carriedCapital()))
                    .carriedTaxable(carriedTaxable.plus(other.carriedTaxable()))
                    .build();
        }
    }

    /**
     * Each holder's persons not at arm's length immediately before a winding-up that begins by its closing day: as the
     * plan has them at the end of the day before (ParentCorporation.atClosing).
     */
    static Map<CorporationId, List<PartyId>> notAtArmsLength(
            List<CorporationId> holders, Associations associations, LocalDate closing) {
        var persons = new LinkedHashMap<CorporationId, List<PartyId>>();
        holders.forEach(h -> persons.put(h, associations.notAtArmsLengthPersonsOn(h, closing.minusDays(1))));
        return persons;
    }

    /**
     * Each holder's persons not at arm's length when it receives the winding-up's dividends: on its closing day, the
     * corporation's last, by which it distributes its property (s. 112(3.01)(a) "when it was received"), as the plan
     * has them at the end of that day.
     */
    static Map<CorporationId, List<PartyId>> atTheDistribution(
            List<CorporationId> holders, Associations associations, LocalDate closing) {
        var persons = new LinkedHashMap<CorporationId, List<PartyId>>();
        holders.forEach(h -> persons.put(h, associations.notAtArmsLengthPersonsOn(h, closing)));
        return persons;
    }

    /**
     * @param fixedValue its redemption value, paid before the classes without one
     * @param shares     each holder's shares of it
     * @param costBases  each holder's adjusted cost base of them
     * @param dividendsBefore each holder's dividends received on them before the plan that s. 112(3)(b) counts
     * @param lots      each holder's shares of it by the day it last acquired them (s. 112(3.01)(b), share by share),
     *     in the order of those days
     */
    @Builder(toBuilder = true)
    record ClassHeld(
            ShareClassId id,
            Money paidUpCapital,
            @Nullable Money fixedValue,
            Map<CorporationId, BigDecimal> shares,
            Map<CorporationId, Money> costBases,
            Map<CorporationId, Money> dividendsBefore,
            Map<CorporationId, List<Lot>> lots) {

        ClassHeld {
            requireNonNull(id);
            requireNonNull(paidUpCapital);
            shares = unmodifiableMap(new LinkedHashMap<>(shares));
            costBases = unmodifiableMap(new LinkedHashMap<>(costBases));
            dividendsBefore = unmodifiableMap(new LinkedHashMap<>(dividendsBefore));
            lots = unmodifiableMap(new LinkedHashMap<>(lots));
        }

        BigDecimal issued() {
            return shares.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        }
    }

    /**
     * A holder's shares of a class it last acquired on one day: their adjusted cost base and the dividends received on
     * them before the plan.
     */
    @Builder(toBuilder = true)
    record Lot(LocalDate acquired, BigDecimal shares, Money cost, Money dividendsBefore) {

        Lot {
            requireNonNull(acquired);
            requireNonNull(shares);
            requireNonNull(cost);
            requireNonNull(dividendsBefore);
        }

        /** Its shares of one day's and another's of the same day together. */
        Lot plus(Lot other) {
            return toBuilder()
                    .shares(shares.add(other.shares()))
                    .cost(cost.plus(other.cost()))
                    .dividendsBefore(dividendsBefore.plus(other.dividendsBefore()))
                    .build();
        }
    }

    /**
     * What the plan gives of a corporation's holders, fixed through a run: the facts {@link #of} reads beside a round's
     * costs.
     *
     * @param holders           the plan corporations holding it, in order; none: what it pays leaves the plan
     * @param notAtArmsLength   closing: each holder's persons not at arm's length immediately before the winding-up
     * @param atTheDistribution closing: each holder's persons not at arm's length when it receives the winding-up's
     *     dividends
     * @param planStart         the plan's start ({@link CorporateHolders})
     * @param passedTo          each holder the plan names that closed before it, and the holder its shares passed to
     *     then
     * @param acquiredOn        each holder that received its shares on a holder's winding-up before it: that closing
     *     day
     * @param shareholdersOnDay who holds its shares on a day, for the persons' shares at its closing
     * @param closingDay        its closing day; none: it doesn't close
     * @param freeze            its estate freeze in effect on its closing day; none: none is
     */
    @Builder(toBuilder = true)
    record Facts(
            Corporation corporation,
            List<CorporationId> holders,
            Map<CorporationId, List<PartyId>> notAtArmsLength,
            Map<CorporationId, List<PartyId>> atTheDistribution,
            DividendFacts dividendFacts,
            LocalDate planStart,
            Map<CorporationId, CorporationId> passedTo,
            Map<CorporationId, LocalDate> acquiredOn,
            Shareholders shareholdersOnDay,
            LifeEvents events,
            @Nullable LocalDate closingDay,
            @Nullable ClosingFreezeClasses freeze) {

        Facts {
            requireNonNull(corporation);
            holders = List.copyOf(holders);
            notAtArmsLength = unmodifiableMap(new LinkedHashMap<>(notAtArmsLength));
            atTheDistribution = unmodifiableMap(new LinkedHashMap<>(atTheDistribution));
            requireNonNull(dividendFacts);
            requireNonNull(planStart);
            passedTo = unmodifiableMap(new LinkedHashMap<>(passedTo));
            acquiredOn = unmodifiableMap(new LinkedHashMap<>(acquiredOn));
            requireNonNull(shareholdersOnDay);
            requireNonNull(events);
        }
    }

    /**
     * @param costsReceived each closed holder's ({@link Facts#passedTo}): the parent's cost of what it passed, as the
     *     calculator's wind-up of it gives it ({@code sharesReceived}), one by one in the order of its holdings (none
     *     entered: its one share); none, or before the calculator's first round, their cost amount, the adjusted cost
     *     base entered (s. 88(1)(c)(ii), the plan having no figures at control)
     */
    static CorporateHolders of(
            Facts given,
            Map<CorporationId, List<Money>> costsReceived,
            List<WindUpYear.SharesDistributed> sharesDistributed) {
        var c = given.corporation();
        var holders = given.holders();
        var planStart = given.planStart();
        var passedTo = given.passedTo();
        var acquiredOn = given.acquiredOn();
        var shareholdersOnDay = given.shareholdersOnDay();
        var events = given.events();
        var closingDay = given.closingDay();
        var freezeClasses = given.freeze();
        // A holder closed before it: its shares are its parent's, with no dividends received on them before.
        var costBases = new LinkedHashMap<CorporationId, Money>();
        var dividendsBefore = new LinkedHashMap<CorporationId, Money>();
        var classes = new ArrayList<ClassHeld>();
        var held = new ArrayList<HeldBy>();
        for (var h : c.getShareholders()) {
            var entered = h.getHolderId().findCorporation().orElse(null);
            if (entered == null) {
                continue;
            }
            var holder = passedTo.getOrDefault(entered, entered);
            if (!holders.contains(holder)) {
                continue;
            }
            var received = passedTo.containsKey(entered) ? costsReceived.get(entered) : null;
            for (int i = 0; i < h.getHoldings().size(); i++) {
                var holding = h.getHoldings().get(i);
                held.add(HeldBy.builder()
                        .holder(holder)
                        .holding(holding)
                        .acquired(
                                passedTo.containsKey(entered)
                                        ? acquiredOn.getOrDefault(holder, planStart)
                                        : holding.findOwnedSince().orElse(planStart))
                        .cost(received != null && i < received.size() ? received.get(i) : holding.getAdjustedCostBase())
                        .dividendsBefore(
                                passedTo.containsKey(entered) ? Money.ZERO : holding.getDividendsReceivedBefore())
                        .build());
            }
        }
        held.forEach(h -> {
            costBases.merge(h.holder(), h.cost(), Money::plus);
            dividendsBefore.merge(h.holder(), h.dividendsBefore(), Money::plus);
        });
        for (var shareClass : c.getShareClasses()) {
            var shares = new LinkedHashMap<CorporationId, BigDecimal>();
            var classCosts = new LinkedHashMap<CorporationId, Money>();
            var classDividends = new LinkedHashMap<CorporationId, Money>();
            var lots = new LinkedHashMap<CorporationId, Map<LocalDate, Lot>>();
            held.stream()
                    .filter(h -> h.holding().getShareClassId().equals(shareClass.getId()))
                    .forEach(h -> {
                        shares.merge(h.holder(), h.holding().getShares(), BigDecimal::add);
                        classCosts.merge(h.holder(), h.cost(), Money::plus);
                        classDividends.merge(h.holder(), h.dividendsBefore(), Money::plus);
                        lots.computeIfAbsent(h.holder(), _ -> new TreeMap<>())
                                .merge(
                                        h.acquired(),
                                        Lot.builder()
                                                .acquired(h.acquired())
                                                .shares(h.holding().getShares())
                                                .cost(h.cost())
                                                .dividendsBefore(h.dividendsBefore())
                                                .build(),
                                        Lot::plus);
                    });
            if (!shares.isEmpty()) {
                classes.add(ClassHeld.builder()
                        .id(shareClass.getId())
                        .paidUpCapital(shareClass.getPaidUpCapital())
                        .fixedValue(shareClass.findFixedValue().orElse(null))
                        .shares(shares)
                        .costBases(classCosts)
                        .dividendsBefore(classDividends)
                        .lots(byDay(lots))
                        .build());
            }
        }
        if (c.getShareholders().stream().allMatch(h -> h.getHoldings().isEmpty())) {
            // None entered: its one share, passed to the parent at its cost amount, nil, or the calculator's cost.
            passedTo.forEach((closed, parent) -> Optional.ofNullable(costsReceived.get(closed))
                    .filter(received -> !received.isEmpty())
                    .ifPresent(received -> costBases.merge(parent, received.getFirst(), Money::plus)));
        }
        var shareClasses = new ArrayList<>(IssuedShares.windUpClasses(c));
        if (c.getShareholders().stream().allMatch(h -> h.getHoldings().isEmpty()) && !holders.isEmpty()) {
            // None entered: one share each of one class (IssuedShares), as facts.
            var one = new LinkedHashMap<CorporationId, BigDecimal>();
            var lots = new LinkedHashMap<CorporationId, List<Lot>>();
            holders.forEach(h -> {
                one.put(h, BigDecimal.ONE);
                lots.put(
                        h,
                        List.of(Lot.builder()
                                .acquired(acquiredOn.getOrDefault(h, planStart))
                                .shares(BigDecimal.ONE)
                                .cost(costBases.getOrDefault(h, Money.ZERO))
                                .dividendsBefore(dividendsBefore.getOrDefault(h, Money.ZERO))
                                .build()));
            });
            classes.add(ClassHeld.builder()
                    .id(IssuedShares.ONE_CLASS)
                    .paidUpCapital(Money.ZERO)
                    .shares(one)
                    .costBases(costBases)
                    .dividendsBefore(dividendsBefore)
                    .lots(lots)
                    .build());
        }
        List<WindUpYear.OtherShareholder> otherShareholders;
        Map<PartyId, Money> otherCostBases;
        Map<PartyId, Map<ShareClassId, OtherHeld>> otherHeld = closingDay == null
                ? Map.of()
                : freezeClasses == null
                        ? otherHeld(c, shareholdersOnDay, events, closingDay)
                        : otherHeld(c, shareholdersOnDay, events, closingDay, freezeClasses);
        if (freezeClasses != null) {
            shareClasses.clear();
            shareClasses.addAll(freezeClasses.shareClasses());
            otherShareholders = freezeClasses.otherShareholders();
            var costs = new LinkedHashMap<PartyId, Money>();
            freezeClasses.costs().forEach((holder, byClass) -> costs.put(holder, Money.sum(byClass.values())));
            otherCostBases = costs;
        } else if (closingDay != null) {
            var resolved = otherHolders(c, holders, shareholdersOnDay, events, closingDay);
            otherShareholders = resolved.shareholders();
            otherCostBases = resolved.costBases();
        } else {
            otherShareholders = List.of();
            otherCostBases = Map.of();
        }
        return CorporateHolders.builder()
                .payer(c.getId())
                .holders(holders)
                .classes(classes)
                .shareClasses(shareClasses)
                .costBases(costBases)
                .dividendsBefore(dividendsBefore)
                .notAtArmsLength(given.notAtArmsLength())
                .atTheDistribution(given.atTheDistribution())
                .facts(given.dividendFacts())
                .planStart(planStart)
                .acquiredOn(acquiredOn)
                .sharesDistributed(sharesDistributed)
                .otherShareholders(otherShareholders)
                .otherCostBases(otherCostBases)
                .otherHeld(otherHeld)
                .freeze(freezeClasses)
                .build();
    }

    /**
     * Each person's shares of each class on the closing day, as {@link #otherHolders} finds their holders (a holder dead
     * before the closing year its heir): their cost and the dividends received on them before the plan, the holder's
     * own (an heir didn't receive the deceased's).
     */
    private static Map<PartyId, Map<ShareClassId, OtherHeld>> otherHeld(
            Corporation c, Shareholders shareholdersOnDay, LifeEvents events, LocalDate closingDay) {
        var held = new LinkedHashMap<PartyId, Map<ShareClassId, OtherHeld>>();
        Year closingYear = Year.from(closingDay);
        for (var h : shareholdersOnDay.on(c, closingDay)) {
            var person = h.getHolderId().findPerson();
            if (person.isEmpty()) {
                continue;
            }
            PersonId p = person.get();
            while (deadBefore(events, p, closingYear)) {
                var heir = events.findHeir(p);
                if (heir.isEmpty()) {
                    break;
                }
                p = heir.get();
            }
            boolean theirs = p.equals(person.get());
            var byClass = held.computeIfAbsent(p, _ -> new LinkedHashMap<>());
            for (var holding : h.getHoldings()) {
                byClass.merge(
                        holding.getShareClassId(),
                        OtherHeld.NONE.toBuilder()
                                .cost(holding.getAdjustedCostBase())
                                .capitalBefore(theirs ? holding.getCapitalDividendsReceivedBefore() : Money.ZERO)
                                .taxableBefore(theirs ? holding.getTaxableDividendsReceivedBefore() : Money.ZERO)
                                .build(),
                        OtherHeld::plus);
            }
        }
        return held;
    }

    private static boolean deadBefore(LifeEvents events, PersonId person, Year year) {
        return events.findDeath(person)
                .map(Year::from)
                .filter(y -> y.isBefore(year))
                .isPresent();
    }

    /**
     * Each person's shares of each class on the closing day with a freeze in effect, as the freeze's wind-up lists their
     * holders: their cost as the freeze leaves it ({@link ClosingFreezeClasses#costs}), and the dividends received
     * before the plan on the shares as the plan enters them, on the classes the closing cancels as the freeze places
     * them (before it, a frozen share's on the frozen shares, s. 112(7)); a holder dead before the closing year its
     * heir, who didn't receive the deceased's.
     */
    private static Map<PartyId, Map<ShareClassId, OtherHeld>> otherHeld(
            Corporation c,
            Shareholders shareholdersOnDay,
            LifeEvents events,
            LocalDate closingDay,
            ClosingFreezeClasses freeze) {
        var before = new LinkedHashMap<PartyId, Map<ShareClassId, OtherHeld>>();
        LocalDate beforeTheFreeze = freeze.frozenOn().minusDays(1);
        for (var h : shareholdersOnDay.on(c, closingDay)) {
            var person = h.getHolderId().findPerson();
            if (person.isEmpty()
                    || (events.findDeath(person.get())
                                    .filter(d -> Year.from(d).isBefore(Year.from(closingDay)))
                                    .isPresent()
                            && events.findHeir(person.get()).isPresent())) {
                continue;
            }
            var byClass = before.computeIfAbsent(h.getHolderId(), _ -> new LinkedHashMap<>());
            for (var holding : h.getHoldings()) {
                var received = Dividends.builder()
                        .capital(holding.getCapitalDividendsReceivedBefore())
                        .eligible(Money.ZERO)
                        .nonEligible(holding.getTaxableDividendsReceivedBefore())
                        .build();
                for (var r :
                        freeze.received(h.getHolderId(), holding.getShareClassId(), beforeTheFreeze, true, received)) {
                    var on = OtherHeld.NONE.toBuilder();
                    if (r.carried()) {
                        on.carriedCapital(r.dividends().capital())
                                .carriedTaxable(r.dividends().taxable());
                    } else {
                        on.capitalBefore(r.dividends().capital())
                                .taxableBefore(r.dividends().taxable());
                    }
                    byClass.merge(r.shareClassId(), on.build(), OtherHeld::plus);
                }
            }
        }
        var held = new LinkedHashMap<PartyId, Map<ShareClassId, OtherHeld>>();
        freeze.costs().forEach((holder, costs) -> {
            if (holder.findPerson().isPresent()) {
                var byClass = new LinkedHashMap<ShareClassId, OtherHeld>();
                var figures = before.getOrDefault(holder, Map.of());
                costs.forEach((k, cost) -> byClass.put(
                        k,
                        figures.getOrDefault(k, OtherHeld.NONE).toBuilder()
                                .cost(cost)
                                .build()));
                held.put(holder, byClass);
            }
        });
        return held;
    }

    @Builder
    private record OtherHolders(List<WindUpYear.OtherShareholder> shareholders, Map<PartyId, Money> costBases) {
        OtherHolders {
            shareholders = List.copyOf(shareholders);
            costBases = Maps.copyOf(costBases);
        }
    }

    private static OtherHolders otherHolders(
            Corporation c,
            List<CorporationId> corporateHolders,
            Shareholders shareholdersOnDay,
            LifeEvents events,
            LocalDate closingDay) {
        var onDay = shareholdersOnDay.on(c, closingDay);
        boolean noHoldingsEntered = onDay.stream().allMatch(h -> h.getHoldings().isEmpty());
        var holdingsByHolder = new LinkedHashMap<PartyId, Map<ShareClassId, BigDecimal>>();
        var costBases = new LinkedHashMap<PartyId, Money>();
        Year closingYear = Year.from(closingDay);
        for (var h : onDay) {
            if (h.getHolderId()
                    .findCorporation()
                    .filter(corporateHolders::contains)
                    .isPresent()) {
                continue;
            }
            PartyId owner = h.getHolderId();
            var person = owner.findPerson();
            if (person.isPresent()) {
                PersonId p = person.get();
                while (deadBefore(events, p, closingYear)) {
                    var heir = events.findHeir(p);
                    if (heir.isEmpty()) {
                        break;
                    }
                    p = heir.get();
                }
                owner = p;
            }
            var byClass = holdingsByHolder.computeIfAbsent(owner, _ -> new LinkedHashMap<>());
            if (noHoldingsEntered) {
                byClass.merge(IssuedShares.ONE_CLASS, BigDecimal.ONE, BigDecimal::add);
                costBases.merge(owner, Money.ZERO, Money::plus);
            } else {
                for (var holding : h.getHoldings()) {
                    byClass.merge(holding.getShareClassId(), holding.getShares(), BigDecimal::add);
                    costBases.merge(owner, holding.getAdjustedCostBase(), Money::plus);
                }
            }
        }
        var others = new ArrayList<WindUpYear.OtherShareholder>();
        holdingsByHolder.forEach((holderId, byClass) -> {
            if (!byClass.isEmpty()) {
                var shares = byClass.entrySet().stream()
                        .map(e -> WindUpYear.SharesOfAClass.builder()
                                .shareClassId(e.getKey())
                                .shares(e.getValue())
                                .build())
                        .toList();
                others.add(WindUpYear.OtherShareholder.builder()
                        .holderId(holderId)
                        .kind(WindUpYear.HolderKind.of(holderId))
                        .holdings(shares)
                        .build());
            }
        });
        return OtherHolders.builder().shareholders(others).costBases(costBases).build();
    }

    private static Map<CorporationId, List<Lot>> byDay(Map<CorporationId, Map<LocalDate, Lot>> lots) {
        var byDay = new LinkedHashMap<CorporationId, List<Lot>>();
        lots.forEach((holder, days) -> byDay.put(holder, List.copyOf(days.values())));
        return byDay;
    }

    /**
     * A holding of it as the plan enters it, and the holder whose it is now, when it acquired it (the plan's start, or
     * the day a holder closed before it passed it on), its cost and dividends before to it.
     */
    @Builder
    private record HeldBy(
            CorporationId holder, Corporation.Holding holding, LocalDate acquired, Money cost, Money dividendsBefore) {}

    /**
     * The holders as the calculator's wind-up takes them: each one's shares by class and by the day it last acquired
     * them (s. 112(3.01)(b), share by share), its adjusted cost base of them, and the dividends received on them (s.
     * 112(3)(b)): those before the plan with the facts the plan's start has ({@link #before}), and the plan's earlier
     * years' and this year's before the winding-up, each with its day's facts for s. 112(3.01) ({@code dividends}, all its dividends from it
     * where it holds one class; by class, {@code byClass}, where it holds more; a class's shared among its holdings
     * owned that day by their shares); the calculator decides which count.
     */
    List<WindUpYear.Shareholder> shareholders(
            Function<CorporationId, List<DividendOnShares>> dividends,
            Function<CorporationId, Map<ShareClassId, List<DividendOnShares>>> byClass) {
        return holders.stream()
                .map(holder -> WindUpYear.Shareholder.builder()
                        .corporationId(holder)
                        .holdings(holdings(holder, dividends, byClass))
                        .notAtArmsLengthPersons(notAtArmsLength.getOrDefault(holder, List.of()))
                        .notAtArmsLengthPersonsAtTheDistribution(atTheDistribution.get(holder))
                        .build())
                .toList();
    }

    /**
     * The holder's holdings as {@link #shareholders} gives them: by class, and in a class by the day it last acquired
     * them, each with the dividends received on them.
     */
    List<WindUpYear.Holding> holdings(
            CorporationId holder,
            Function<CorporationId, List<DividendOnShares>> dividends,
            Function<CorporationId, Map<ShareClassId, List<DividendOnShares>>> byClass) {
        var held = classes.stream().filter(k -> k.shares().containsKey(holder)).toList();
        var onClasses = held.size() > 1 ? byClass.apply(holder) : Map.<ShareClassId, List<DividendOnShares>>of();
        var holdings = new ArrayList<WindUpYear.Holding>();
        for (var k : held) {
            var lots = getRequired(k.lots(), holder);
            var received = held.size() > 1 ? onClasses.getOrDefault(k.id(), List.of()) : dividends.apply(holder);
            var onLots = onLots(lots, received);
            for (int i = 0; i < lots.size(); i++) {
                var lot = lots.get(i);
                var lotDividends = onLots.get(i);
                var priorDividends = before(
                        holder,
                        lot,
                        held.size() > 1 || lots.size() > 1
                                ? lot.dividendsBefore()
                                : dividendsBefore.getOrDefault(holder, Money.ZERO));
                List<DividendOnShares> combinedDividends;
                if (priorDividends.isEmpty()) {
                    combinedDividends = lotDividends;
                } else if (lotDividends.isEmpty()) {
                    combinedDividends = priorDividends;
                } else {
                    var all = new ArrayList<DividendOnShares>(lotDividends.size() + priorDividends.size());
                    all.addAll(lotDividends);
                    all.addAll(priorDividends);
                    combinedDividends = all;
                }
                holdings.add(WindUpYear.Holding.builder()
                        .shareClassId(k.id())
                        .shares(lot.shares())
                        .adjustedCostBase(
                                held.size() > 1 || lots.size() > 1
                                        ? lot.cost()
                                        : costBases.getOrDefault(holder, Money.ZERO))
                        .dividends(combinedDividends)
                        .ownedSince(lot.acquired())
                        .build());
            }
        }
        return holdings;
    }

    /**
     * The dividends received on a lot before the plan, as one with s. 112(3.01)'s facts: (a) read on the plan's holders
     * at its start, the plan having none before (a convention, docs/model/corporations.md), dated the day the lot was
     * acquired, which (b) reads (the plan has no day for them, and they were received on the shares held since); none,
     * none.
     */
    private List<DividendOnShares> before(CorporationId holder, Lot lot, Money amount) {
        return amount.isPositive()
                ? List.of(facts.dividend(holder, planStart, amount).withDate(lot.acquired()))
                : List.of();
    }

    /**
     * Each of a class's dividends on the holdings that held it on its day, shared by their shares at the cent (largest
     * remainder, docs/model/conventions.md): s. 112(3)(b)'s "on the share". One holding: all.
     */
    private static List<List<DividendOnShares>> onLots(List<Lot> lots, List<DividendOnShares> received) {
        var onLots = new ArrayList<List<DividendOnShares>>();
        lots.forEach(_ -> onLots.add(new ArrayList<>()));
        if (lots.size() == 1) {
            onLots.getFirst().addAll(received);
            return onLots;
        }
        for (var dividend : received) {
            var weights = new LinkedHashMap<Integer, BigDecimal>();
            for (int i = 0; i < lots.size(); i++) {
                if (!lots.get(i).acquired().isAfter(dividend.getDate())) {
                    weights.put(i, lots.get(i).shares());
                }
            }
            if (weights.isEmpty()) {
                weights.put(0, BigDecimal.ONE);
            }
            dividend.getAmount()
                    .sharedAmong(weights)
                    .forEach((i, amount) -> onLots.get(i).add(dividend.withAmount(amount)));
        }
        return onLots;
    }

    /** Each holder's capital gain on the shares it gives up (negative: its loss), as the calculator's wind-up gives it. */
    static void sharesDisposed(
            List<CorporateFlow> flows,
            LocalDate date,
            CorporationId payer,
            List<WindUpPaidOut.Shareholder> fromCalculator) {
        for (var shareholder : fromCalculator) {
            Money less = shareholder.findLessDividendsReceived().orElse(Money.ZERO);
            // A loss the dividends took off whole is still its statements' loss.
            if (shareholder.sharesGainOrLoss().isZero() && less.isZero()) {
                continue;
            }
            flows.add(CorporateFlow.SharesDisposed.builder()
                    .date(date)
                    .amount(shareholder.sharesGainOrLoss())
                    .lessDividendsReceived(less)
                    .corporationId(payer)
                    .recipientId(shareholder.corporationId())
                    .build());
        }
    }

    /**
     * Books a s. 88(1) in-kind winding-up distribution ({@code distributedOnWindingUp}): all funds after tax pass to
     * the parent corporation tax-free, with no paid-up capital returned and no dividend (s. 88(1)(d.1)).
     */
    void distributeOnWindingUp(List<CorporateFlow> flows, LocalDate date, WindUpPaidOut windUp) {
        if (!windUp.fundsDistributed().isPositive() || windUp.parentId() == null) {
            return;
        }
        flows.add(CorporateFlow.WindingUpDistribution.builder()
                .date(date)
                .amount(windUp.fundsDistributed())
                .corporationId(payer)
                .recipientId(windUp.parentId())
                .build());
    }

    /**
     * Books what the calculator's wind-up pays up as it writes it: each holder's paid-up capital returned (s. 84(2)),
     * then its capital, eligible and non-eligible dividends (s. 83(2), s. 89(14), s. 84(2)), a kind's flows only where it
     * pays that kind; returns each individual shareholder's closing payout (PUC returned, dividends by type, and
     * capital gain or loss on their shares, s. 54).
     */
    List<CorporateYear.ClosingPayout> payUp(
            List<CorporateFlow> flows,
            LocalDate date,
            WindUpPaidOut windUp,
            WindUpYear requestWindUp,
            PlanDividends planDividends) {
        if (otherShareholders.isEmpty()) {
            payUpCorporateOnly(flows, date, windUp);
            return List.of();
        }
        var paidTo = requestWindUp.paidTo(windUp.fundsDistributed());
        var dividendsTo = requestWindUp.dividendsTo(windUp.fundsDistributed());
        var allHolders = new LinkedHashMap<PartyId, WindUpPaidOut.Holder>();
        for (var h : holders) {
            allHolders.put(
                    h,
                    WindUpPaidOut.Holder.builder()
                            .value(paidTo.getOrDefault(h, Money.ZERO))
                            .split(WindUpPaidOut.Split.OfItsClasses.builder()
                                    .dividend(dividendsTo.getOrDefault(h, Money.ZERO))
                                    .build())
                            .build());
        }
        for (var o : otherShareholders) {
            PartyId id = o.getHolderId();
            allHolders.put(
                    id,
                    WindUpPaidOut.Holder.builder()
                            .value(paidTo.getOrDefault(id, Money.ZERO))
                            .split(WindUpPaidOut.Split.OfItsClasses.builder()
                                    .dividend(dividendsTo.getOrDefault(id, Money.ZERO))
                                    .build())
                            .build());
        }
        var byHolder = windUp.parts(allHolders);
        var parts = new ArrayList<HolderPart>();
        for (var h : holders) {
            var given = windUp.shareholders().stream()
                    .filter(s -> s.corporationId().equals(h))
                    .findFirst();
            Money capital = given.map(WindUpPaidOut.Shareholder::paidUpCapitalReturned)
                    .orElseGet(() -> getRequired(byHolder, h).paidUpCapitalReturned());
            var dividends = given.map(s -> Dividends.builder()
                            .capital(s.capitalDividend())
                            .eligible(s.eligibleDividend())
                            .nonEligible(s.nonEligibleDividend())
                            .build())
                    .orElseGet(() -> dividendsOf(getRequired(byHolder, h)));
            parts.add(HolderPart.builder()
                    .recipient(h)
                    .capitalReturned(capital)
                    .dividends(dividends)
                    .build());
        }
        var personPayouts = new ArrayList<CorporateYear.ClosingPayout>();
        for (var o : otherShareholders) {
            PartyId id = o.getHolderId();
            var part = getRequired(byHolder, id);
            var dividends = dividendsOf(part);
            if (o.getKind() == WindUpYear.HolderKind.TRUST) {
                parts.add(HolderPart.builder()
                        .recipient(id)
                        .capitalReturned(part.paidUpCapitalReturned())
                        .dividends(dividends)
                        .build());
            } else {
                parts.add(HolderPart.builder()
                        .holder(id)
                        .capitalReturned(part.paidUpCapitalReturned())
                        .dividends(dividends)
                        .build());
                id.findPerson().ifPresent(personId -> {
                    Money gainOrLoss = personsGainOrLoss(
                            id, part, dividends, requestWindUp, windUp.fundsDistributed(), planDividends);
                    if (part.paidUpCapitalReturned().isPositive()
                            || dividends.total().isPositive()
                            || !gainOrLoss.isZero()) {
                        personPayouts.add(CorporateYear.ClosingPayout.builder()
                                .date(date)
                                .corporationId(payer)
                                .personId(personId)
                                .paidUpCapitalReturned(part.paidUpCapitalReturned())
                                .dividends(dividends)
                                .shareGainOrLoss(gainOrLoss)
                                .build());
                    }
                });
            }
        }
        if (parts.stream().anyMatch(p -> !p.capitalReturned().isZero())) {
            parts.forEach(part -> {
                if (!part.capitalReturned().isZero()) {
                    CorporationId corpRecipient = part.recipient() != null
                            ? part.recipient().findCorporation().orElse(null)
                            : null;
                    PartyId nonCorpHolder = corpRecipient == null
                            ? (part.recipient() != null ? part.recipient() : part.holder())
                            : null;
                    flows.add(CorporateFlow.CapitalReturned.builder()
                            .date(date)
                            .amount(part.capitalReturned())
                            .corporationId(payer)
                            .recipientId(corpRecipient)
                            .holderId(nonCorpHolder)
                            .build());
                }
            });
        }
        for (var type : List.of(DividendType.CAPITAL, DividendType.ELIGIBLE, DividendType.NON_ELIGIBLE)) {
            if (parts.stream().allMatch(p -> p.dividends().amountOf(type).isZero())) {
                continue;
            }
            parts.forEach(part -> {
                Money amount = part.dividends().amountOf(type);
                if (!amount.isZero()) {
                    flows.add(CorporateFlow.Dividend.builder()
                            .date(date)
                            .amount(amount)
                            .corporationId(payer)
                            .type(type)
                            .recipientId(part.recipient())
                            .holderId(part.holder())
                            .origin(FlowOrigin.MANDATORY)
                            .build());
                }
            });
        }
        return personPayouts;
    }

    /**
     * A person's capital gain on the shares the winding-up cancels (negative: their loss): the paid-up capital returned
     * on them is their proceeds, the s. 84(2) dividend left out (s. 54 "proceeds of disposition" (j)), less their
     * adjusted cost base; a loss less the lesser of the capital dividends received on them and the loss less the
     * taxable dividends received on them (s. 112(3)(a)), share by share: class by class, each class's part of the payout
     * as the calculator gives it. Those received on them are the plan's opening's, the plan's years' before the
     * winding-up ({@code planDividends}) and the winding-up's own, but the capital dividends s. 112(3.01) leaves out
     * (PersonsExcludedDividends: {@code planDividends} without them, the winding-up's by {@code excludedAtTheClosing},
     * the opening's by {@code excludedBefore}). A freeze's frozen shares count those received on the shares they
     * were exchanged for too, what those take off no more than those shares' cost (s. 112(7)).
     */
    private Money personsGainOrLoss(
            PartyId id,
            WindUpPaidOut part,
            Dividends dividends,
            WindUpYear requestWindUp,
            Money payout,
            PlanDividends planDividends) {
        var held = otherHeld.getOrDefault(id, Map.of());
        boolean excluded = planDividends.excludedAtTheClosing().contains(id);
        boolean excludedBefore = planDividends.excludedBefore().contains(id);
        if (held.isEmpty()) {
            var plan = planDividends.total().getOrDefault(id, Dividends.NONE);
            Money gain = part.paidUpCapitalReturned().minus(otherCostBases.getOrDefault(id, Money.ZERO));
            return ShareLoss.ofAnIndividual(
                    gain,
                    plan.capital().plus(excluded ? Money.ZERO : dividends.capital()),
                    plan.taxable().plus(dividends.taxable()));
        }
        var planOnClasses = planDividends.byClass().getOrDefault(id, Map.of());
        var carriedOnClasses = planDividends.carried().getOrDefault(id, Map.of());
        var exchange = freeze == null ? null : freeze.exchanged().get(id);
        Money gain = Money.ZERO;
        for (var k : requestWindUp.classPartsOf(payout, id, dividends)) {
            var shares = held.getOrDefault(k.shareClassId(), OtherHeld.NONE);
            var plan = planOnClasses.getOrDefault(k.shareClassId(), Dividends.NONE);
            var carried = carriedOnClasses.getOrDefault(k.shareClassId(), Dividends.NONE);
            Money classGain = k.paidUpCapitalReturned().minus(shares.cost());
            Money capital = (excludedBefore ? Money.ZERO : shares.capitalBefore())
                    .plus(plan.capital())
                    .plus(excluded ? Money.ZERO : k.dividends().capital());
            Money taxable = shares.taxableBefore()
                    .plus(plan.taxable())
                    .plus(k.dividends().taxable());
            gain = gain.plus(
                    exchange != null
                                    && k.shareClassId()
                                            .equals(requireNonNull(freeze).frozenClass())
                            ? ShareLoss.ofAnIndividualOnAnExchangedShare(
                                    classGain,
                                    capital,
                                    taxable,
                                    (excludedBefore ? Money.ZERO : shares.carriedCapital()).plus(carried.capital()),
                                    shares.carriedTaxable().plus(carried.taxable()),
                                    exchange.oldCost())
                            : ShareLoss.ofAnIndividual(classGain, capital, taxable));
        }
        return gain;
    }

    @Builder
    private record HolderPart(
            @Nullable PartyId recipient, @Nullable PartyId holder, Money capitalReturned, Dividends dividends) {}

    private static Dividends dividendsOf(WindUpPaidOut part) {
        return Dividends.builder()
                .capital(part.capitalDividend())
                .eligible(part.eligibleDividend())
                .nonEligible(part.nonEligibleDividend())
                .build();
    }

    private void payUpCorporateOnly(List<CorporateFlow> flows, LocalDate date, WindUpPaidOut windUp) {
        var parts = parts(windUp);
        if (parts.stream().anyMatch(p -> !p.capitalReturned().isZero())) {
            parts.forEach(part -> flows.add(CorporateFlow.CapitalReturned.builder()
                    .date(date)
                    .amount(part.capitalReturned())
                    .corporationId(payer)
                    .recipientId(part.holder())
                    .build()));
        }
        for (var type : List.of(DividendType.CAPITAL, DividendType.ELIGIBLE, DividendType.NON_ELIGIBLE)) {
            if (parts.stream().allMatch(p -> p.dividends().amountOf(type).isZero())) {
                continue;
            }
            parts.forEach(part -> flows.add(CorporateFlow.Dividend.builder()
                    .date(date)
                    .amount(part.dividends().amountOf(type))
                    .corporationId(payer)
                    .type(type)
                    .recipientId(part.holder())
                    .origin(FlowOrigin.MANDATORY)
                    .build()));
        }
    }

    /** A holder's paid-up capital returned and dividends of each kind; none: the holders outside the plan's. */
    @Builder
    private record Part(@Nullable CorporationId holder, Money capitalReturned, Dividends dividends) {}

    private List<Part> parts(WindUpPaidOut windUp) {
        var totals = Dividends.builder()
                .capital(windUp.capitalDividend())
                .eligible(windUp.eligibleDividend())
                .nonEligible(windUp.nonEligibleDividend())
                .build();
        if (holders.isEmpty()) {
            return List.of(Part.builder()
                    .capitalReturned(windUp.paidUpCapitalReturned())
                    .dividends(totals)
                    .build());
        }
        var parts = new ArrayList<Part>();
        Money capitalLeft = windUp.paidUpCapitalReturned();
        var left = totals;
        for (var h : holders) {
            var given = windUp.shareholders().stream()
                    .filter(s -> s.corporationId().equals(h))
                    .findFirst();
            Money capital =
                    given.map(WindUpPaidOut.Shareholder::paidUpCapitalReturned).orElse(Money.ZERO);
            var dividends = given.map(s -> Dividends.builder()
                            .capital(s.capitalDividend())
                            .eligible(s.eligibleDividend())
                            .nonEligible(s.nonEligibleDividend())
                            .build())
                    .orElse(Dividends.NONE);
            parts.add(Part.builder()
                    .holder(h)
                    .capitalReturned(capital)
                    .dividends(dividends)
                    .build());
            capitalLeft = capitalLeft.minus(capital);
            left = Dividends.builder()
                    .capital(left.capital().minus(dividends.capital()))
                    .eligible(left.eligible().minus(dividends.eligible()))
                    .nonEligible(left.nonEligible().minus(dividends.nonEligible()))
                    .build();
        }
        if (capitalLeft.isPositive() || left.total().isPositive()) {
            parts.add(
                    Part.builder().capitalReturned(capitalLeft).dividends(left).build());
        }
        return parts;
    }
}
