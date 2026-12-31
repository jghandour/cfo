package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.funding.DividendReceived;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Where the dividends each person received on a corporation's shares were received, of the classes they hold on the
 * day the shares are disposed of: its closing, or their death (s. 70(5)), which s. 112(3)(a) reads share by share. One
 * declared on a class goes on that class; one on no class on the class they hold where they hold one, else shared over
 * the classes they held that day by their shares of each, each kind at the cent by the largest remainder (a
 * convention, docs/model/corporations.md). What was received on a class they no longer hold wasn't received on the
 * shares disposed of. With a freeze in effect ({@code freeze}, its classes as they stand that day), each goes on its
 * classes as the freeze places it (ClosingFreezeClasses.on), the new shares counted among those held from the freeze's
 * day; those received on the shares it exchanged apart (s. 112(7)).
 */
@RequiredArgsConstructor
public final class DividendsOnClasses {

    private final Corporation corporation;
    private final Shareholders shareholders;
    private final LifeEvents events;

    /**
     * Each person's dividends on each class they hold that day.
     *
     * @param byClass by the class they hold that day, those received on its shares
     * @param carried by the class they hold that day, those received on the shares a freeze exchanged for it (s.
     *     112(7)), apart from {@code byClass}
     */
    @Builder
    public record Placed(
            Map<PartyId, Map<ShareClassId, Dividends>> byClass, Map<PartyId, Map<ShareClassId, Dividends>> carried) {

        public Placed {
            byClass = unmodifiableMap(new LinkedHashMap<>(byClass));
            carried = unmodifiableMap(new LinkedHashMap<>(carried));
        }
    }

    /**
     * Each person's dividends of {@code received} on each class they hold that day ({@code held}), as the class doc
     * places them; {@code received} already without what the disposition leaves out ({@link #lessRedemptions},
     * s. 112(3.01)).
     */
    public Placed placed(
            List<DividendReceived> received,
            Map<PartyId, Set<ShareClassId>> held,
            @Nullable ClosingFreezeClasses freeze) {
        var byClass = new LinkedHashMap<PartyId, Map<ShareClassId, Dividends>>();
        var carried = new LinkedHashMap<PartyId, Map<ShareClassId, Dividends>>();
        var placer = new Placer(freeze, byClass, carried);
        for (var r : received) {
            var theirs = held.get(r.personId());
            if (theirs == null) {
                continue;
            }
            var declaredOn = r.findShareClassId();
            if (declaredOn.isPresent() || (theirs.size() == 1 && freeze == null)) {
                var k = declaredOn.orElseGet(() -> theirs.iterator().next());
                placer.on(k, r, declaredOn.isPresent(), r.dividends(), theirs);
                continue;
            }
            var weights = sharesOn(r.personId(), r.date(), freeze);
            if (weights.isEmpty()) {
                continue;
            }
            var capital = r.dividends().capital().sharedAmongByRatios(weights);
            var eligible = r.dividends().eligible().sharedAmongByRatios(weights);
            var nonEligible = r.dividends().nonEligible().sharedAmongByRatios(weights);
            for (var k : weights.keySet()) {
                var part = Dividends.builder()
                        .capital(getRequired(capital, k))
                        .eligible(getRequired(eligible, k))
                        .nonEligible(getRequired(nonEligible, k))
                        .build();
                placer.on(k, r, false, part, theirs);
            }
        }
        return Placed.builder().byClass(byClass).carried(carried).build();
    }

    /**
     * {@code received} less the dividends s. 84(3) deemed received on the frozen shares redemptions redeemed: received
     * on those shares, none on those the disposition takes. A redemption's dividend was paid with the day's dividends
     * on the frozen shares or on no class and typed with them, so it comes off them by their parts of it, each kind by
     * its part of each ({@link Dividends#part}).
     */
    public static List<DividendReceived> lessRedemptions(
            List<DividendReceived> received, @Nullable ClosingFreezeClasses freeze) {
        if (freeze == null || freeze.redemptionDividends().isEmpty()) {
            return received;
        }
        var less = new ArrayList<>(received);
        freeze.redemptionDividends()
                .forEach((holder, byDay) -> byDay.forEach((day, deemed) -> {
                    var paidWith = new LinkedHashMap<Integer, WorkingMoney>();
                    for (int i = 0; i < less.size(); i++) {
                        var r = less.get(i);
                        if (r.personId().equals(holder)
                                && r.date().equals(day)
                                && r.findShareClassId()
                                        .map(Associations.FROZEN::equals)
                                        .orElse(true)
                                && r.dividends().total().isPositive()) {
                            paidWith.put(i, r.dividends().total().toWorking());
                        }
                    }
                    if (paidWith.isEmpty()) {
                        return;
                    }
                    Money paid = Money.sum(paidWith.keySet().stream()
                            .map(i -> less.get(i).dividends().total())
                            .toList());
                    deemed.min(paid).sharedAmongByFigures(paidWith).forEach((i, part) -> {
                        var r = less.get(i);
                        less.set(
                                i,
                                r.toBuilder()
                                        .dividends(r.dividends()
                                                .minus(r.dividends().part(part)))
                                        .build());
                    });
                }));
        return less;
    }

    /** Places each dividend part on the classes the person holds that day. */
    @RequiredArgsConstructor
    private static final class Placer {
        private final @Nullable ClosingFreezeClasses freeze;
        private final Map<PartyId, Map<ShareClassId, Dividends>> byClass;
        private final Map<PartyId, Map<ShareClassId, Dividends>> carried;

        void on(ShareClassId k, DividendReceived r, boolean declaredOnIt, Dividends dividends, Set<ShareClassId> held) {
            var person = r.personId();
            if (freeze == null) {
                if (held.contains(k)) {
                    byClass.computeIfAbsent(person, _ -> new LinkedHashMap<>()).merge(k, dividends, Dividends::plus);
                }
                return;
            }
            for (var part : freeze.received(person, k, r.date(), declaredOnIt, dividends)) {
                if (held.contains(part.shareClassId())) {
                    (part.carried() ? carried : byClass)
                            .computeIfAbsent(person, _ -> new LinkedHashMap<>())
                            .merge(part.shareClassId(), part.dividends(), Dividends::plus);
                }
            }
        }
    }

    /**
     * The person's shares of each class on the day, in the order of its holdings: a holder dead before it, their heir's
     * (the dividends the day paid on them, theirs); from a freeze's day, its new shares they hold first, and of a class
     * they froze some of, the frozen ones redemptions had redeemed by the day's end gone
     * (ClosingFreezeClasses.Exchanged.classHeldOn).
     */
    private Map<ShareClassId, Ratio> sharesOn(PersonId person, LocalDate day, @Nullable ClosingFreezeClasses freeze) {
        var shares = new LinkedHashMap<ShareClassId, Ratio>();
        if (freeze != null && !day.isBefore(freeze.frozenOn())) {
            var newShares = shareholders.newShares(corporation, day).get(person);
            if (newShares != null && newShares.getShares().signum() > 0) {
                shares.put(Associations.NEW_SHARES, Ratio.of(newShares.getShares()));
            }
        }
        for (var h : shareholders.on(corporation, day)) {
            var holder = h.getHolderId().findPerson();
            if (holder.isEmpty()) {
                continue;
            }
            PersonId p = holder.get();
            // A holder with no death in the plan (a dependant) holds their own throughout.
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
                        shares.merge(holding.getShareClassId(), Ratio.of(holding.getShares()), Ratio::plus);
                    }
                });
            }
        }
        var exchange = freeze == null || day.isBefore(freeze.frozenOn())
                ? null
                : freeze.exchanged().get(person);
        if (exchange != null) {
            exchange.frozenParts()
                    .forEach((k, frozen) ->
                            shares.computeIfPresent(k, (_, n) -> n.times(exchange.classHeldOn(frozen, day))));
        }
        return shares;
    }
}
