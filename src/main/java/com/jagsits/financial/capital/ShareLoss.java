package com.jagsits.financial.capital;

import com.jagsits.financial.common.AbstractMoney;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.ShareClassId;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * s. 112(3): the loss of a taxpayer other than a trust on a share that is its capital property, less the dividends
 * received on it, never past nil; and s. 112(3.01)'s tests for a qualified dividend left out of them. A trust's is
 * {@link TrustShareLoss}; a partnership's (3.1) is out of scope (scope/capital-property.json).
 */
public final class ShareLoss {

    private ShareLoss() {}

    /**
     * (a): an individual's gain or loss on the share ({@code gainOrLoss}, a loss negative, "determined without reference
     * to this subsection"), a loss less the lesser of (i) {@code capitalDividends} and (ii) the loss less {@code
     * taxableDividends}, nil at least. A gain is as given.
     *
     * @param capitalDividends (i): received by the individual on the share, s. 83(2) elected and not deemed taxable by s.
     *     83(2.1), but those s. 112(3.01) leaves out
     * @param taxableDividends (ii): every taxable dividend the individual received on it
     * @param <T>              Money on figures as written, WorkingMoney on working ones (a part of a holding's, kept
     *                         exact until the line is written)
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
    public static <T extends AbstractMoney<T>> T ofAnIndividual(T gainOrLoss, T capitalDividends, T taxableDividends) {
        if (!gainOrLoss.isNegative()) {
            return gainOrLoss;
        }
        T loss = gainOrLoss.negate();
        T off = capitalDividends.min(loss.minus(taxableDividends)).atLeastZero();
        return gainOrLoss.plus(off).atMostZero();
    }

    /**
     * (a) on a new share acquired in exchange for an old one in a transaction to which s. 51, 85.1, 86 or 87 applies,
     * deemed the same share as the old one (s. 112(7)): the dividends received on the old share count on it too, by the
     * new share's part of the cost of all the new shares the old one was exchanged for ((7)(a): {@code carried}, that
     * part already taken), and what they take off the loss is no more than the same part of the old share's cost
     * immediately before the exchange ((7)(b): {@code oldCost}).
     *
     * @param capitalDividends (i) received on the new share itself
     * @param taxableDividends (ii) received on the new share itself
     * @param carriedCapital   (i) received on the old share, the new share's part
     * @param carriedTaxable   (ii) received on the old share, the new share's part
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(7)", name = "Rules where shares exchanged")
    public static <T extends AbstractMoney<T>> T ofAnIndividualOnAnExchangedShare(
            T gainOrLoss, T capitalDividends, T taxableDividends, T carriedCapital, T carriedTaxable, T oldCost) {
        T own = ofAnIndividual(gainOrLoss, capitalDividends, taxableDividends);
        T all = ofAnIndividual(
                gainOrLoss, capitalDividends.plus(carriedCapital), taxableDividends.plus(carriedTaxable));
        return own.plus(all.minus(own).min(oldCost.atLeastZero()));
    }

    /**
     * (b): a corporation's gain or loss on the share (a loss negative), a loss less {@code dividends}, nil at least. A
     * gain is as given.
     *
     * @param dividends received by the corporation on the share, but those s. 112(3.01) leaves out: (i) taxable
     *     dividends to the extent deductible under s. 112 (or s. 115(1), 138(6)), (ii) capital dividends, s. 83(2)
     *     elected and not deemed taxable by s. 83(2.1), and (iii) life insurance capital dividends
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
    public static Money ofACorporation(Money gainOrLoss, Money dividends) {
        if (!gainOrLoss.isNegative()) {
            return gainOrLoss;
        }
        return gainOrLoss.plus(dividends).min(Money.ZERO);
    }

    /**
     * s. 112(3.01)(a): whether {@code holder} and {@code persons}, those it doesn't deal with at arm's length, own in
     * total at most {@code smallHoldingThreshold} of the issued shares of each class of {@code payer}, as held when the
     * dividend is received (ids compared by their values).
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "112(3.01)",
            name = "Loss on share that is capital property — excluded dividends")
    public static boolean smallHolding(
            Shareholdings payer, PartyId holder, Collection<? extends PartyId> persons, Rate smallHoldingThreshold) {
        var notAtArmsLength = persons.stream().map(PartyId::value).collect(Collectors.toSet());
        var owned = new HashMap<ShareClassId, BigDecimal>();
        payer.getShareholders().stream()
                .filter(h -> h.getHolderId().value().equals(holder.value())
                        || notAtArmsLength.contains(h.getHolderId().value()))
                .forEach(h -> owned.merge(h.getShareClassId(), h.getShares(), BigDecimal::add));
        return payer.getShareClasses().stream()
                .allMatch(k -> owned.getOrDefault(k.getId(), BigDecimal.ZERO)
                                .compareTo(k.getIssuedShares().multiply(smallHoldingThreshold.value()))
                        <= 0);
    }

    /**
     * s. 112(3.01)(b): whether shares owned from {@code ownedSince}, the latest acquisition, were owned throughout the
     * 365 days ended immediately before {@code disposition}: acquired on or before the day 365 days before it (days,
     * not a year: a period with a February 29 starts the day after the same date a year before). Not given: not
     * established.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "112(3.01)",
            name = "Loss on share that is capital property — excluded dividends")
    public static boolean ownedThroughout(@Nullable LocalDate ownedSince, LocalDate disposition) {
        return ownedSince != null && !ownedSince.isAfter(disposition.minusDays(365));
    }

    /**
     * s. 112(3.31)(b), (3.32)(b), (3.2)(a)(ii)(C)(I) for a disposition s. 104(4) deems at the end of {@code day}: the
     * 365 days end with it, so shares acquired on or before the day 364 days before it were owned throughout them.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.31)", name = "Loss on share held by trust — excluded dividends")
    public static boolean ownedThroughoutToTheEndOf(@Nullable LocalDate ownedSince, LocalDate day) {
        return ownedSince != null && !ownedSince.isAfter(day.minusDays(364));
    }
}
