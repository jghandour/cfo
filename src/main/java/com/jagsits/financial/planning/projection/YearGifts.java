package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.Claim;
import com.jagsits.financial.planning.common.CarriedBack;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;

/**
 * A year's gifts as its returns claim them ({@link HouseholdGifts#in}): what the run booked, and what the final returns
 * of those dying in it hold of them.
 *
 * @param donations       the household's gifts of the year, each one's own among them
 * @param own             each person's own gifts: given after separating from their spouse (s. 118.1(1))
 * @param madeByThem      of the household's gifts, those each person dying in the year made
 *                        ({@link HouseholdTaxFacts#madeByThem})
 * @param sentBack        each person's gifts of the year their final return carried back to the year before, less what
 *                        the year before left of them (a rework lowered what it may claim): the pooled ones back first,
 *                        as the own went first
 * @param raisedWillGifts each dying person's claim raised with the will's gifts their estate's T3 leaves lost
 * @param decidedAfterRun whether the year's final returns are decided after the run
 */
@Builder(toBuilder = true)
record YearGifts(
        Money donations,
        Map<PersonId, Money> own,
        Map<PersonId, Money> madeByThem,
        Map<PersonId, GiftsSentBack> sentBack,
        Map<PersonId, CarryBackBook.RaisedWillGift> raisedWillGifts,
        boolean decidedAfterRun) {

    YearGifts {
        requireNonNull(donations);
        own = Map.copyOf(own);
        madeByThem = Map.copyOf(madeByThem);
        sentBack = Map.copyOf(sentBack);
        raisedWillGifts = Map.copyOf(raisedWillGifts);
    }

    /**
     * The gifts the household pools: all less each one's own, and less those a final return carried back to the year
     * before (s. 118.1(1) "total charitable gifts": a gift is claimed once).
     */
    Money pooled() {
        Money back = Money.sum(
                sentBack.values().stream().map(GiftsSentBack::pooledGifts).toList());
        return donations.minus(Money.sum(own.values())).minus(back);
    }

    /** Each one's own gifts, less those their final return carried back to the year before. */
    Map<PersonId, Money> ownLeft() {
        if (sentBack.isEmpty()) {
            return own;
        }
        var left = new HashMap<>(own);
        sentBack.forEach((id, sent) -> left.computeIfPresent(id, (_, gifts) -> gifts.minus(sent.ownGifts())));
        return left;
    }

    /** Those each one dying in the year made, less those their final return carried back to the year before. */
    Map<PersonId, Money> madeByThemLeft() {
        if (sentBack.isEmpty()) {
            return madeByThem;
        }
        var left = new HashMap<>(madeByThem);
        sentBack.forEach((id, sent) -> left.computeIfPresent(id, (_, gifts) -> gifts.minus(sent.pooledGifts())));
        return left;
    }

    /**
     * Each one dying in the year, their will's gifts to charities (s. 118.1(4.1)(a): their graduated rate estate's,
     * brought to their final return, s. 118.1(1) "total charitable gifts" (c)(i)(C)), less those it carried back to the
     * year before.
     *
     * @param byWill the will's gifts of those dying in the year ({@link HouseholdTaxFacts#willGiftsOfThoseDyingIn})
     */
    Map<PersonId, Money> ofEstates(Map<PersonId, Money> byWill) {
        var gifts = new HashMap<PersonId, Money>();
        for (var given : byWill.entrySet()) {
            var id = given.getKey();
            Money left = given.getValue()
                    .minus(Optional.ofNullable(sentBack.get(id))
                            .map(GiftsSentBack::estateGifts)
                            .orElse(Money.ZERO));
            if (left.isPositive()) {
                gifts.put(id, left);
            }
        }
        return gifts;
    }

    /** Each one's estate's gifts the year has: of their year of death, or carried back to it from there. */
    Map<PersonId, Money> ofEstates(Map<PersonId, Money> byWill, Map<PersonId, CarriedBack> carriedBack) {
        var gifts = ofEstates(byWill);
        carriedBack.forEach((id, back) -> {
            if (back.estateGifts().isPositive()) {
                gifts.merge(id, back.estateGifts(), Money::plus);
            }
        });
        return gifts;
    }

    /**
     * The person's Schedule 9 line 34000 where a final return's gifts carried back hold it (s. 118.1(3)): in the year
     * before as the carry-back reassessed it, in the year of death as it first chose it; else left out, chosen with the
     * year's other claims. A final return decided after the run isn't held: its gifts went back before the gains the
     * shares at the death deem, and each filing of it, with or without them, claims its own of what they leave.
     */
    Claim claimHeld(PersonId personId, Map<PersonId, CarriedBack> carriedBack, boolean diesInYear) {
        var back = carriedBack.get(personId);
        if (back != null && back.giftsClaimed() != null) {
            return Claim.Given.builder().amount(back.giftsClaimed()).build();
        }
        var raised = raisedWillGifts.get(personId);
        if (raised != null) {
            return Claim.Given.builder().amount(raised.finalReturn()).build();
        }
        var sent = sentBack.get(personId);
        if (sent == null || (decidedAfterRun && diesInYear)) {
            return Claim.LeftOut.LEFT_OUT;
        }
        return Claim.Given.builder().amount(sent.claimed()).build();
    }

    /** Each one's gifts of the year after carried back to the year's pool. */
    static Map<PersonId, Money> ofYearAfter(Map<PersonId, CarriedBack> carriedBack) {
        var gifts = new LinkedHashMap<PersonId, Money>();
        carriedBack.forEach((id, back) -> {
            if (back.gifts().isPositive()) {
                gifts.put(id, back.gifts());
            }
        });
        return gifts;
    }
}
