package com.jagsits.financial.planning.shareholder;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.model.SharesAtDeaths;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.trust.Trust;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;

/**
 * A frozen corporation's TOSI each year from its freeze, decided in the year: its holders by their part of its value
 * (ITA s. 120.4(1) "related business" (c), "0.1A ≤ B + C"), the freezors' preferred shares at the frozen value less
 * what's redeemed, the new shareholders sharing the rest of its wind-up value at the last year end by their shares.
 * A year with no year end before it in the plan keeps the pre-pass's answer.
 */
@RequiredArgsConstructor
public final class FrozenTosi {

    private final Tosi tosi;
    private final CorporateTaxCalculator corporateTax;
    private final FreezesInRun freezes;
    private final List<Corporation> corporations;
    private final List<Taxpayer> taxpayers;
    private final List<Dependant> dependants;
    private final List<Trust> trusts;
    private final LifeEvents events;
    private final Associations associations;
    private final LawChanges lawChanges;
    /** The plan's first year (Tosi.freeIn). */
    private final Year firstYear;

    private final ShareValuesAtYearEnd.Cache yearEndCache;

    public FrozenTosi(
            Tosi tosi,
            CorporateTaxCalculator corporateTax,
            FreezesInRun freezes,
            List<Corporation> corporations,
            List<Taxpayer> taxpayers,
            List<Dependant> dependants,
            List<Trust> trusts,
            LifeEvents events,
            Associations associations,
            LawChanges lawChanges,
            Year firstYear) {
        this(
                tosi,
                corporateTax,
                freezes,
                corporations,
                taxpayers,
                dependants,
                trusts,
                events,
                associations,
                lawChanges,
                firstYear,
                new ShareValuesAtYearEnd.Cache());
    }

    public boolean any() {
        return corporations.stream().anyMatch(c -> c.findFreeze().isPresent() || hasFixedValueClass(c));
    }

    private static boolean hasFixedValueClass(Corporation c) {
        return c.getShareClasses().stream().anyMatch(k -> k.findFixedValue().isPresent());
    }

    public void decide(Year year, Supplier<CorporateAttributions.SoFar> soFar, Map<CorporationId, TosiFree> free) {
        if (corporations.stream().noneMatch(c -> Associations.valued(c, year))) {
            return;
        }
        var run = soFar.get();
        Year before = year.minusYears(1);
        var lastYear =
                run.corporations().stream().filter(y -> y.year().equals(before)).findFirst();
        if (lastYear.isEmpty()) {
            return;
        }
        var last = lastYear.get();
        var lastYearEnd = last.atYearEnd();
        // The new shares' holders at the year's end, as a direct holder's TOSI reads them (DefaultTosi): who holds
        // alone, no cost read, so no first death's shares' cost; an earlier estate's redeemed.
        var shareholders = Shareholders.of(trusts, corporations, events, SharesAtDeaths.redeemedIn(events));
        var frozen = corporations.stream()
                        .anyMatch(c -> c.findFreeze()
                                .filter(f -> !f.getYear().isAfter(year))
                                .isPresent())
                ? FrozenShares.on(freezes.in(year, run).frozen(), corporations, shareholders, year.atDay(year.length()))
                : Map.<CorporationId, FrozenShares>of();
        var inEffect = new LinkedHashMap<CorporationId, FrozenShares>();
        frozen.forEach((id, f) -> {
            if (!f.year().isAfter(before)) {
                inEffect.put(id, f);
            }
        });
        var standing = shareholders.standingOn(shareholders.woundUpBy(corporations, year.atDay(1)), year.atDay(1));
        var cachedWorth = yearEndCache.find(last, standing, inEffect, run.windUpLosses());
        ShareValues values = null;
        Associations.Worth worth;
        if (cachedWorth != null) {
            var frozenValues = new LinkedHashMap<CorporationId, Money>();
            frozen.forEach((id, f) -> {
                if (!f.year().isAfter(year)) {
                    frozenValues.put(id, f.value());
                }
            });
            worth = cachedWorth.frozen().equals(frozenValues)
                    ? cachedWorth
                    : Associations.Worth.builder()
                            .paidOut(cachedWorth.paidOut())
                            .frozen(frozenValues)
                            .build();
        } else {
            values = new ShareValues(
                    corporateTax, standing, lastYearEnd, year, inEffect, lawChanges, run.windUpLosses(), null);
            // The year's classes valued at the year before's end: "excluded shares" (b) and "related business" (c) ask
            // the value at the time. A corporation's worth is its own, whoever holds its new shares
            // (ShareValuesAtYearEnd's).
            worth = worth(year, lastYearEnd, frozen, values, shareholders);
            yearEndCache.put(last, standing, inEffect, run.windUpLosses(), worth);
        }
        for (var corporation : corporations) {
            if (shareholders.closedBefore(corporation.getId(), year.atDay(1))) {
                continue;
            }
            var shares = frozen.get(corporation.getId());
            Function<LocalDate, Map<PersonId, Rate>> holdingsOn;
            if (shares != null && !shares.year().isAfter(year)) {
                Money total = worth.paidOut().get(corporation.getId());
                if (total == null) {
                    if (values == null) {
                        values = new ShareValues(
                                corporateTax,
                                standing,
                                lastYearEnd,
                                year,
                                inEffect,
                                lawChanges,
                                run.windUpLosses(),
                                null);
                    }
                    total = values.windUp(corporation).fundsDistributed();
                }
                if (!total.isPositive()) {
                    continue;
                }
                Money totalWorth = total;
                holdingsOn = day -> holdings(shares.on(corporation, shareholders, day), totalWorth);
            } else if (hasFixedValueClass(corporation)) {
                holdingsOn = day -> associations
                        .shareholdingsReceivingOn(corporation.getId(), day, worth)
                        .map(this::holdings)
                        .orElse(Map.of());
            } else {
                continue;
            }
            decide(year, corporation, shareholders, holdingsOn, worth, free);
        }
    }

    /**
     * What the corporations were worth at the year before's end, as ShareValuesAtYearEnd values them: each one valued
     * in the year its wind-up payout, each freeze in effect its frozen shares' value.
     */
    private Associations.Worth worth(
            Year year,
            CorporationsYear closed,
            Map<CorporationId, FrozenShares> frozen,
            ShareValues values,
            Shareholders shareholders) {
        var paidOut = new LinkedHashMap<CorporationId, Money>();
        corporations.stream()
                .filter(c -> closed.corporations().containsKey(c.getId())
                        && !shareholders.closedBefore(c.getId(), year.atDay(1))
                        && Associations.valued(c, year))
                .forEach(c -> paidOut.put(c.getId(), values.windUp(c).fundsDistributed()));
        var frozenValues = new LinkedHashMap<CorporationId, Money>();
        frozen.forEach((id, f) -> {
            if (!f.year().isAfter(year)) {
                frozenValues.put(id, f.value());
            }
        });
        return Associations.Worth.builder()
                .paidOut(paidOut)
                .frozen(frozenValues)
                .build();
    }

    /**
     * Its TOSI in the year on its holders by their part of its value: "related business" (c) is met "at any time in the
     * year", so the holders in each part of it.
     */
    private void decide(
            Year year,
            Corporation corporation,
            Shareholders shareholders,
            Function<LocalDate, Map<PersonId, Rate>> holdingsOn,
            Associations.Worth worth,
            Map<CorporationId, TosiFree> free) {
        var holdings = new LinkedHashMap<LocalDate, Map<PersonId, Rate>>();
        holdings.put(year.atDay(1), holdingsOn.apply(year.atDay(1)));
        shareholders.changes(corporation).stream()
                .filter(day -> Year.from(day).equals(year) && day.isAfter(year.atDay(1)))
                .forEach(day -> holdings.put(day, holdingsOn.apply(day)));
        // A dividend is asked of on the holders immediately before it ("excluded shares" (b)), and on the spouse on
        // the day ((1.1)(c)(i)): each part before the holders or a union change on its last day, the last on
        // December 31 (DefaultTosi).
        var base = Tosi.FreeInInputs.builder()
                .year(year)
                .firstYear(firstYear)
                .asOf(year.atDay(year.length()))
                .shareholders(shareholders)
                .payer(corporation)
                .holdings(holdings)
                .corporations(corporations)
                .taxpayers(taxpayers)
                .dependants(dependants)
                .trusts(trusts)
                .events(events)
                .associations(associations)
                .worth(worth)
                .build();
        var partsBefore = new LinkedHashMap<LocalDate, Set<PersonId>>();
        Stream.concat(holdings.keySet().stream(), events.spouseChanges().stream())
                .filter(day -> Year.from(day).equals(year) && day.isAfter(year.atDay(1)))
                .map(day -> day.minusDays(1))
                .distinct()
                .sorted()
                .forEach(day -> partsBefore.put(
                        day, tosi.freeIn(base.toBuilder().asOf(day).build())));
        getRequired(free, corporation.getId()).decide(year, tosi.freeIn(base), partsBefore);
    }

    /** The holders by their part of its value: the freezors' frozen parts first, the new shares sharing the rest. */
    private Map<PersonId, Rate> holdings(FrozenShares shares, Money total) {
        var exact = new LinkedHashMap<PersonId, Ratio>();
        Money frozenValue = Money.ZERO;
        for (var part : shares.parts().entrySet()) {
            Money held = part.getValue().min(total).atLeastZero();
            exact.merge(part.getKey(), Ratio.of(held, total), Ratio::plus);
            frozenValue = frozenValue.plus(held);
        }
        Money growth = total.minus(frozenValue).atLeastZero();
        BigDecimal issued = shares.newShares().values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (growth.isPositive() && issued.signum() > 0) {
            Ratio growthShare = Ratio.of(growth, total);
            shares.newShares()
                    .forEach((holder, n) -> owners(holder)
                            .forEach((person, part) -> exact.merge(
                                    person,
                                    growthShare.times(Ratio.of(n, issued)).times(part),
                                    Ratio::plus)));
        }
        return rates(exact);
    }

    /**
     * The holders by their part of its value, each class at its value per share: a trust's part its beneficiaries'
     * (owners); a corporation's is no person's.
     */
    private Map<PersonId, Rate> holdings(Shareholdings held) {
        var values = new HashMap<ShareClassId, UnitPrice>();
        Ratio total = Ratio.ZERO;
        for (var k : held.getShareClasses()) {
            values.put(k.getId(), k.getFairMarketValuePerShare());
            total = total.plus(Ratio.of(k.getFairMarketValuePerShare().value()).times(Ratio.of(k.getIssuedShares())));
        }
        if (!total.isPositive()) {
            return Map.of();
        }
        var exact = new LinkedHashMap<PersonId, Ratio>();
        for (var h : held.getShareholders()) {
            if (h.getHolderId().findCorporation().isPresent()) {
                continue;
            }
            Ratio part = Ratio.of(getRequired(values, h.getShareClassId()).value())
                    .times(Ratio.of(h.getShares()))
                    .dividedBy(total);
            owners(h.getHolderId()).forEach((person, share) -> exact.merge(person, part.times(share), Ratio::plus));
        }
        return rates(exact);
    }

    private static Map<PersonId, Rate> rates(Map<PersonId, Ratio> exact) {
        var holdings = new LinkedHashMap<PersonId, Rate>();
        exact.forEach((person, share) -> holdings.put(person, Rate.of(share)));
        return holdings;
    }

    /**
     * A person's new shares are theirs; a trust's, each beneficiary's interest deriving its value from them ("related
     * business" (c)(i)(B)), its interestValue share of them (the whole, left out).
     */
    private Map<PersonId, Ratio> owners(PartyId holder) {
        var person = holder.findPerson();
        if (person.isPresent()) {
            return Map.of(person.get(), Ratio.ONE);
        }
        var owners = new LinkedHashMap<PersonId, Ratio>();
        trusts.stream()
                .filter(t -> holder.findTrust().filter(t.getId()::equals).isPresent())
                .flatMap(t -> t.getBeneficiaries().stream())
                .forEach(b -> b.getBeneficiaryId()
                        .findPerson()
                        .ifPresent(beneficiary -> owners.merge(
                                beneficiary,
                                b.findInterestValue().map(Ratio::of).orElse(Ratio.ONE),
                                Ratio::plus)));
        return owners;
    }
}
