package com.jagsits.financial.planning.household.funding;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.CorporationsStatute;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import lombok.Builder;

/**
 * The class a taxpayer's funding dividends are declared on: a dividend declared on a class is paid on each of its
 * shares alike (each share of a class the same as every other, the corporations statute's), so each of its taxpayer
 * holders receives their shares' part and the others are paid theirs.
 *
 * @param holders   each taxpayer holding it (alive in the year) → their shares of the class
 * @param others    each other holder (a trust, a dependant, a corporation) → its shares of the class
 * @param allocated each taxpayer a trust among the others allocates its income to (TrustAllocation, the planner's
 *                  choice) → the trust's shares by their part of its allocation: what the funding's levelling reads of
 *                  what a dollar adds to their income, choosing the draws only (what the trust pays is TrustPaying's)
 * @param taxpayers the class's shares the household's taxpayers hold: worked out from {@code holders} once, what's
 *                  built with it ignored (every share of a dividend reads it)
 * @param issued    the class's shares issued: worked out from {@code holders} and {@code others} once, the same
 * @param frozen    whether dividends declared on this class redeem estate-freeze preferred shares (s. 84(3))
 */
@Builder(toBuilder = true)
public record FundingClass(
        ShareClassId shareClassId,
        Map<PersonId, BigDecimal> holders,
        Map<PartyId, BigDecimal> others,
        Map<PersonId, BigDecimal> allocated,
        BigDecimal taxpayers,
        BigDecimal issued,
        boolean frozen) {

    public static FundingClassBuilder builder() {
        return new FundingClassBuilder().holders(Map.of()).others(Map.of()).allocated(Map.of());
    }

    public FundingClass {
        requireNonNull(shareClassId);
        holders = unmodifiableMap(new LinkedHashMap<>(holders));
        others = unmodifiableMap(new LinkedHashMap<>(others));
        allocated = unmodifiableMap(new LinkedHashMap<>(allocated));
        taxpayers = holders.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        issued = others.values().stream().reduce(taxpayers, BigDecimal::add);
        if (taxpayers.signum() <= 0) {
            throw new IllegalArgumentException("The taxpayers hold none of " + shareClassId);
        }
    }

    /** The dividend declared on the class whose taxpayers' shares' part is this: every share's at its rate. */
    public Money declared(Money toTaxpayers) {
        if (others.isEmpty() || toTaxpayers.isZero()) {
            return toTaxpayers;
        }
        return toTaxpayers.plus(toTaxpayers.times(Ratio.of(issued.subtract(taxpayers), taxpayers)));
    }

    /**
     * Each holder's part of a dividend declared on the class, of these kinds: each kind its own dividend (s. 83(2)
     * elects on its full amount, s. 89(14) designates it), shared among every holder of the class, taxpayers and
     * others alike, by their shares at the cent by the largest remainder (docs/model/conventions.md), a tie to the
     * holder of more shares, then the first listed. A holder is paid the sum of its parts.
     */
    @StatuteByJurisdiction(by = CorporationsStatute.class)
    public Map<PartyId, Dividends> split(Dividends kinds) {
        if (others.isEmpty() && holders.size() == 1) {
            return Map.of(holders.keySet().iterator().next(), kinds);
        }
        var shares = new LinkedHashMap<PartyId, BigDecimal>(holders.size() + others.size() + 1);
        shares.putAll(holders);
        shares.putAll(others);
        Map<PartyId, Money> capital =
                kinds.capital().isZero() ? null : kinds.capital().sharedAmong(shares);
        Map<PartyId, Money> eligible =
                kinds.eligible().isZero() ? null : kinds.eligible().sharedAmong(shares);
        Map<PartyId, Money> nonEligible =
                kinds.nonEligible().isZero() ? null : kinds.nonEligible().sharedAmong(shares);
        var parts = LinkedHashMap.<PartyId, Dividends>newLinkedHashMap(shares.size());
        for (var holder : shares.keySet()) {
            parts.put(
                    holder,
                    Dividends.builder()
                            .capital(capital == null ? Money.ZERO : getRequired(capital, holder))
                            .eligible(eligible == null ? Money.ZERO : getRequired(eligible, holder))
                            .nonEligible(nonEligible == null ? Money.ZERO : getRequired(nonEligible, holder))
                            .build());
        }
        return parts;
    }

    /** Whether the holder is one of the household's taxpayers holding it (the others are paid on their own). */
    public boolean heldByTaxpayer(PartyId holder) {
        return holder.findPerson().filter(holders::containsKey).isPresent();
    }

    /** The taxpayers' part of a dividend that pays this holder this. */
    public Money toTaxpayersPaying(PersonId holder, Money toHolder) {
        return toHolder.times(Ratio.of(taxpayers, sharesOf(holder)));
    }

    /** The taxpayer's shares of the class; none where they hold none. */
    public BigDecimal sharesOf(PersonId holder) {
        return holders.getOrDefault(holder, BigDecimal.ZERO);
    }

    /**
     * The taxpayer's shares and the trusts' they're allocated (allocated): what a dollar to the taxpayers adds to their
     * income, as the levelling counts it.
     */
    public BigDecimal receiving(PersonId person) {
        return sharesOf(person).add(allocated.getOrDefault(person, BigDecimal.ZERO));
    }

    /** The taxpayers its dividends are the income of, as the levelling counts it: its holders, then those allocated. */
    public Set<PersonId> receivers() {
        var receivers = new LinkedHashSet<>(holders.keySet());
        receivers.addAll(allocated.keySet());
        return receivers;
    }

    /** Whether a trust holds some of it: what it pays out of its part is TrustPaying's. */
    public boolean heldByTrusts() {
        return others.keySet().stream().anyMatch(holder -> holder.findTrust().isPresent());
    }

    /** Whether another taxpayer holds some of it too. */
    public boolean shared() {
        return holders.size() > 1;
    }
}
