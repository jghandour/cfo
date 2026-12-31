package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.Household;
import java.time.Year;
import java.util.*;
import lombok.RequiredArgsConstructor;

/**
 * What a household's returns carry into the next year, and what the year's opening pools let it claim: the gifts' five
 * years (s. 118.1(1) "total charitable gifts"), the losses (s. 111), the minimum tax carry-over (s. 120.2), the
 * tuition, on the published federal tables: the engine's work behind {@link PersonalTaxEngine#carriedForward} and
 * {@link PersonalTaxEngine#carriedIn}, whose result is a {@link CarriedForward}.
 */
@RequiredArgsConstructor
final class CarryForwards {

    private final IndexedByYear<TaxTables.Federal> federalTables;

    /** See {@link PersonalTaxEngine#carriedForward}. */
    CarriedForward carriedForward(Year year, PersonalTaxEngine.CarryForwardInputs inputs, Household household) {
        var donations = inputs.donations();
        Money donated = inputs.donated();
        var ownDonations = inputs.ownDonations();
        var ownDonated = inputs.ownDonated();
        var minimumTax = inputs.minimumTax();
        var carrybacks = inputs.carrybacks();
        var federal = federalTables.published().forYear(year);
        int giftYears = federal.getDonationCarryForwardYears();
        var pool = new TreeMap<>(donations);
        pool.merge(year, donated, Money::plus);
        var poolRemaining = new TreeMap<>(pool);
        var entries = List.copyOf(household.taxes().entrySet());
        var ownByPerson = new ArrayList<TreeMap<Year, Money>>(entries.size());
        var claimedByPerson = new ArrayList<Money>(entries.size());
        var requiredFromPool = new ArrayList<Money>(entries.size());
        for (var entry : entries) {
            var id = entry.getKey();
            var own = new TreeMap<>(ownDonations.getOrDefault(id, Map.of()));
            own.merge(year, ownDonated.getOrDefault(id, Money.ZERO), Money::plus);
            Money claimed = entry.getValue()
                    .findAllowableDonations()
                    .orElse(Money.ZERO)
                    .plus(entry.getValue().findRightsOrThingsDonations().orElse(Money.ZERO));
            ownByPerson.add(own);
            claimedByPerson.add(claimed);
            // The least the claim takes of the pool: its estate's gifts are taken past it.
            requiredFromPool.add(claimed.minus(Money.sum(own.values()))
                    .minus(getRequired(household.claimed(), id).credits().estateGifts())
                    .atLeastZero());
        }
        Money poolUsed = Money.ZERO;
        Money expired = Money.ZERO;
        var ownCarried = new LinkedHashMap<PersonId, Map<Year, Money>>();
        var estateDrawn = new LinkedHashMap<PersonId, Money>();
        for (int i = 0; i < entries.size(); i++) {
            var id = entries.get(i).getKey();
            var own = ownByPerson.get(i);
            Money claimed = claimedByPerson.get(i);
            var claims = getRequired(household.claimed(), id);
            Money maxFromPool = Money.ZERO;
            if (claims.claims().claimsHouseholdDonations()) {
                Money laterRequired = Money.ZERO;
                for (int j = i + 1; j < entries.size(); j++) {
                    laterRequired = laterRequired.plus(requiredFromPool.get(j));
                }
                maxFromPool =
                        Money.sum(poolRemaining.values()).minus(laterRequired).atLeastZero();
            }
            Money fromEstate = claims.credits()
                    .estateGifts()
                    .min(claimed.minus(Money.sum(own.values())).minus(maxFromPool))
                    .atLeastZero();
            estateDrawn.put(id, fromEstate);
            Money rest = claimed.minus(fromEstate);
            Money fromOwn =
                    claims.claims().claimsHouseholdDonations() ? fromOwn(own, poolRemaining, rest, maxFromPool) : rest;
            poolUsed = poolUsed.plus(rest.minus(fromOwn));
            var carried = CarryForward.after(own, fromOwn, year, giftYears);
            expired = expired.plus(carried.expired());
            if (!carried.carried().isEmpty()) {
                ownCarried.put(id, carried.carried());
            }
        }
        // s. 118.1(2.1): the estate's gifts, made after the year's, are taken only once the pool's that the claims
        // leave are, so what a claim drew of its estate's past the pool left is the pool's instead.
        Money poolLeft = Money.sum(pool.values()).minus(poolUsed);
        var estateLeft = new LinkedHashMap<PersonId, Money>();
        for (var entry : estateDrawn.entrySet()) {
            Money swapped = entry.getValue().min(poolLeft);
            poolLeft = poolLeft.minus(swapped);
            poolUsed = poolUsed.plus(swapped);
            Money left = getRequired(household.claimed(), entry.getKey())
                    .credits()
                    .estateGifts()
                    .minus(entry.getValue().minus(swapped));
            if (left.isPositive()) {
                estateLeft.put(entry.getKey(), left);
            }
        }
        var gifts = CarryForward.after(pool, poolUsed, year, giftYears);
        var minimumTaxCarried = new LinkedHashMap<PersonId, Map<Year, Money>>();
        var minimumTaxExpired = new LinkedHashMap<PersonId, Money>();
        household.taxes().forEach((id, tax) -> {
            var carried = carry(
                    minimumTax.getOrDefault(id, Map.of()),
                    year,
                    tax.t691().additionalTaxes(),
                    tax.findMinimumTaxCarryoverApplied().orElse(Money.ZERO),
                    federal.getMinimumTax().getCarryForwardYears());
            minimumTaxCarried.put(id, carried.carried());
            minimumTaxExpired.put(id, carried.expired());
        });
        // s. 118.61(1): A + (B − C) − (D + E), the amount carried in and the year's fees less what the return (and
        // any separate return of rights or things) claimed and what it transferred (s. 118.81).
        var tuition = new LinkedHashMap<PersonId, Money>();
        var provincialTuition = new LinkedHashMap<PersonId, Money>();
        household.taxes().forEach((id, tax) -> {
            var income = getRequired(household.claimed(), id);
            Money claimed = tax.federalCredits()
                    .tuition()
                    .plus(tax.findRightsOrThingsCredits()
                            .map(CreditAmounts::tuition)
                            .orElse(Money.ZERO));
            var schedule11 = tax.schedule11();
            Money unused = income.tuition()
                    .carriedForward()
                    .plus(income.tuition().fees())
                    .minus(claimed)
                    // s. 118.81 as the return's Schedule 11 transfers it.
                    .minus(schedule11 == null ? Money.ZERO : schedule11.transferred())
                    .atLeastZero();
            if (unused.isGreaterThan(Money.ZERO)) {
                tuition.put(id, unused);
            }
            if (income.tuition().provincialCarriedForward().isGreaterThan(Money.ZERO)) {
                var rotProvincial = tax.rightsOrThingsProvincial();
                Money provincialClaimed = tax.provincial()
                        .tuitionClaimed()
                        .plus(rotProvincial == null ? Money.ZERO : rotProvincial.tuitionClaimed());
                Money provincialUnused = income.tuition()
                        .provincialCarriedForward()
                        .minus(provincialClaimed)
                        .atLeastZero();
                if (provincialUnused.isGreaterThan(Money.ZERO)) {
                    provincialTuition.put(id, provincialUnused);
                }
            }
        });
        // T1A: what's granted of each one's carry-back comes off the year's own balances, the net capital lines at the
        // year's rate; never what the losses an estate transfers add to the year's loss (s. 164(6)(f)).
        var netCapitalLosses = new LinkedHashMap<PersonId, Map<Year, Money>>();
        var nonCapitalLosses = new LinkedHashMap<PersonId, Map<Year, Money>>();
        var nonCapitalLossesExpired = new LinkedHashMap<PersonId, Money>();
        var lossCarrybacks = new LinkedHashMap<PersonId, T1ALossCarryback>();
        household.taxes().forEach((id, tax) -> {
            var granted = carrybacks
                    .getOrDefault(id, T1ALossCarryback.NONE)
                    .within(tax.nonCapitalLossCarryBackLimit(), tax.netCapitalLossCarryBackLimit());
            netCapitalLosses.put(
                    id,
                    NetCapitalLosses.of(tax.netCapitalLosses())
                            .minus(Map.of(year, granted.netCapitalLoss()))
                            .balances());
            nonCapitalLosses.put(
                    id,
                    NonCapitalLosses.plus(
                            tax.nonCapitalLosses(),
                            year,
                            granted.nonCapitalLoss().negate()));
            // What the claim left of a balance 20 years old expires at the year's end (s. 111(1)(a)).
            Money expiredAtEnd = NonCapitalLosses.afterClaim(
                            year,
                            getRequired(household.claimed(), id)
                                    .taxableDeductions()
                                    .nonCapitalLosses(),
                            tax.findNonCapitalLossDeduction().orElse(Money.ZERO))
                    .expired();
            if (expiredAtEnd.isPositive()) {
                nonCapitalLossesExpired.put(id, expiredAtEnd);
            }
            if (!granted.isNone()) {
                lossCarrybacks.put(id, granted);
            }
        });
        return CarriedForward.builder()
                .netCapitalLosses(netCapitalLosses)
                .pre1986CapitalLossBalance(pre1986CapitalLossBalances(household))
                .nonCapitalLosses(nonCapitalLosses)
                .nonCapitalLossesExpired(nonCapitalLossesExpired)
                .lossCarrybacks(lossCarrybacks)
                .tuition(tuition)
                .provincialTuition(provincialTuition)
                .donations(gifts.carried())
                .ownDonations(ownCarried)
                .estateGifts(estateLeft)
                .donationsExpired(gifts.expired().plus(expired))
                .minimumTax(minimumTaxCarried)
                .minimumTaxExpired(minimumTaxExpired)
                .build();
    }

    /**
     * Of a return's gifts {@code claimed}, those that were its own: the oldest of those it claimed first (s.
     * 118.1(2.1)), and in a year where it claimed both, its own before the pool's (the owner's convention,
     * docs/model/personal-tax.md, Conventions), consuming {@code pool} in place up to {@code maxFromPool}.
     */
    private static Money fromOwn(
            SortedMap<Year, Money> own, SortedMap<Year, Money> pool, Money claimed, Money maxFromPool) {
        var years = new TreeSet<>(own.keySet());
        years.addAll(pool.keySet());
        Money left = claimed;
        Money poolLeft = maxFromPool;
        Money fromOwn = Money.ZERO;
        for (var year : years) {
            Money takeOwn = own.getOrDefault(year, Money.ZERO).min(left);
            fromOwn = fromOwn.plus(takeOwn);
            left = left.minus(takeOwn);
            Money availablePool = pool.getOrDefault(year, Money.ZERO);
            Money takePool = availablePool.min(left).min(poolLeft);
            if (takePool.isPositive()) {
                Money remaining = availablePool.minus(takePool);
                if (remaining.isPositive()) {
                    pool.put(year, remaining);
                } else {
                    pool.remove(year);
                }
                left = left.minus(takePool);
                poolLeft = poolLeft.minus(takePool);
            }
            if (!left.isGreaterThan(Money.ZERO)) {
                break;
            }
        }
        return fromOwn;
    }

    /** See {@link PersonalTaxEngine#carriedIn}. */
    CarriedForward carriedIn(
            Year year,
            Map<Year, Money> donations,
            Map<PersonId, Map<Year, Money>> ownDonations,
            Map<PersonId, Map<Year, Money>> minimumTax) {
        var federal = federalTables.published().forYear(year);
        var gifts = claimable(donations, year, federal.getDonationCarryForwardYears());
        Money expired = gifts.expired();
        var ownClaimable = new LinkedHashMap<PersonId, Map<Year, Money>>();
        for (var entry : ownDonations.entrySet()) {
            var claimable = claimable(entry.getValue(), year, federal.getDonationCarryForwardYears());
            expired = expired.plus(claimable.expired());
            if (!claimable.carried().isEmpty()) {
                ownClaimable.put(entry.getKey(), claimable.carried());
            }
        }
        var minimumTaxClaimable = new LinkedHashMap<PersonId, Map<Year, Money>>();
        var minimumTaxExpired = new LinkedHashMap<PersonId, Money>();
        minimumTax.forEach((id, pool) -> {
            var claimable = claimable(pool, year, federal.getMinimumTax().getCarryForwardYears());
            minimumTaxClaimable.put(id, claimable.carried());
            minimumTaxExpired.put(id, claimable.expired());
        });
        return CarriedForward.builder()
                .donations(gifts.carried())
                .ownDonations(ownClaimable)
                .donationsExpired(expired)
                .minimumTax(minimumTaxClaimable)
                .minimumTaxExpired(minimumTaxExpired)
                .tuition(Map.of())
                .provincialTuition(Map.of())
                .netCapitalLosses(Map.of())
                .pre1986CapitalLossBalance(Map.of())
                .nonCapitalLosses(Map.of())
                .nonCapitalLossesExpired(Map.of())
                .lossCarrybacks(Map.of())
                .build();
    }

    /**
     * Each one's pre-1986 capital loss balance for the next year (s. 111(8)): the year's less what its claim took of the
     * losses of the loss years before 1986 (A's G, B's I: claimed "for taxation years preceding the particular
     * year"), the capital gains deductions (C to E.1) none (line 25400 nil); none where nil (s. 257).
     */
    private static Map<PersonId, Money> pre1986CapitalLossBalances(Household household) {
        Map<PersonId, Money> balances = null;
        for (var entry : household.taxes().entrySet()) {
            var id = entry.getKey();
            Money pre1986 =
                    getRequired(household.claimed(), id).taxableDeductions().pre1986CapitalLossBalance();
            if (!pre1986.isPositive()) {
                continue;
            }
            Money claimed = Money.ZERO;
            for (var applied : entry.getValue().netCapitalLossesApplied().entrySet()) {
                if (PersonalTaxRequest.Taxpayer.inPre1986Balance(applied.getKey())) {
                    claimed = claimed.plus(applied.getValue());
                }
            }
            Money balance = pre1986.minus(claimed).atLeastZero();
            if (balance.isPositive()) {
                if (balances == null) {
                    balances = new LinkedHashMap<>();
                }
                balances.put(id, balance);
            }
        }
        return balances == null ? Map.of() : balances;
    }

    /** {@code pool}'s amounts {@code year} may claim, of the {@code years} before it; the older expired. */
    private static CarryForward<Year> claimable(Map<Year, Money> pool, Year year, int years) {
        if (pool.isEmpty()) {
            return CarryForward.none();
        }
        var claimable = new TreeMap<Year, Money>();
        Money expired = Money.ZERO;
        for (var entry : new TreeMap<>(pool).entrySet()) {
            if (Years.between(entry.getKey(), year) > years) {
                expired = expired.plus(entry.getValue());
            } else {
                claimable.put(entry.getKey(), entry.getValue());
            }
        }
        return CarryForward.<Year>builder().carried(claimable).expired(expired).build();
    }

    private static CarryForward<Year> carry(Map<Year, Money> pool, Year year, Money added, Money used, int years) {
        if (pool.isEmpty() && !added.isPositive()) {
            return CarryForward.none();
        }
        var available = new TreeMap<>(minimumTaxCarryoverBalance(pool, used));
        available.merge(year, added, Money::plus);
        return CarryForward.after(available, Money.ZERO, year, years);
    }

    @FormLine(
            form = Form.T691,
            line = "Part 8 line 13",
            name = "Balance of minimum tax carryover available for later years",
            precision = Precision.CENTS)
    static Map<Year, Money> minimumTaxCarryoverBalance(Map<Year, Money> pool, Money used) {
        if (pool.isEmpty()) {
            return Map.of();
        }
        return CarryForward.oldestFirst(new TreeMap<>(pool), used);
    }
}
