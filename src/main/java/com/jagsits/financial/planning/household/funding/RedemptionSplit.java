package com.jagsits.financial.planning.household.funding;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.ShareLoss;
import com.jagsits.financial.common.CorporationsStatute;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import lombok.Builder;

/**
 * How a cash payment from a corporation on a redeeming estate freeze splits under ss. 84(3), 54, and 40(3.6).
 *
 * @param deemedDividend        amount paid on share redemption above the redeemed shares' paid-up capital (ITA s.
 *                              84(3)), typed against the corporation's dividend pools
 * @param ordinaryDividend      amount paid beyond what the freeze redeems this year (an ordinary dividend on the shares)
 * @param paidUpCapitalReturned cash returned tax-free up to the redeemed shares' paid-up capital (at most the legal PUC
 *                              cancelled)
 * @param statedCapitalRemoved  stated capital deducted from the frozen share class's account by the redemption (its
 *                              corporations statute's; the shares' part of the account, even where it exceeds the
 *                              redemption price, while cash returned stops at the amount paid)
 * @param shareGainOrLoss       capital gain or loss on the redeemed shares (proceeds under s. 54 "proceeds of disposition"
 *                              (j) less prorated ACB, a loss less the dividends received on them, s. 112(3)(a), once the
 *                              deemed dividend is typed ({@link #typed}); nil where s. 40(3.6) denies a loss to an
 *                              affiliated corporation immediately after)
 * @param redeemed              what s. 112(3)(a) reads of the shares redeemed but their deemed dividend's kinds
 */
@Builder(toBuilder = true)
public record RedemptionSplit(
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
        Money deemedDividend,

        @Planner Money ordinaryDividend,

        @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
        Money paidUpCapitalReturned,

        @StatuteByJurisdiction(by = CorporationsStatute.class)
        Money statedCapitalRemoved,

        @Statute(act = Act.INCOME_TAX_ACT, section = "54", name = "Proceeds of disposition")
        @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.6)", name = "Loss on shares")
        Money shareGainOrLoss,

        RedeemedShares redeemed) {

    public static final RedemptionSplit ZERO = RedemptionSplit.builder()
            .deemedDividend(Money.ZERO)
            .ordinaryDividend(Money.ZERO)
            .paidUpCapitalReturned(Money.ZERO)
            .statedCapitalRemoved(Money.ZERO)
            .shareGainOrLoss(Money.ZERO)
            .redeemed(RedeemedShares.NONE)
            .build();

    public RedemptionSplit {
        requireNonNull(deemedDividend);
        requireNonNull(ordinaryDividend);
        requireNonNull(paidUpCapitalReturned);
        requireNonNull(statedCapitalRemoved);
        requireNonNull(shareGainOrLoss);
        requireNonNull(redeemed);
    }

    /**
     * What s. 112(3)(a) reads of the shares a redemption redeemed, but its own deemed dividend's kinds (typed with the
     * day's dividends once it's paid), and whether s. 40(3.6) denies the loss.
     *
     * @param gainOrLoss  proceeds less their adjusted cost base, determined without reference to s. 112(3) or 40(3.6)
     * @param received    the dividends received on them before, since the freeze: their part of the plan's on the
     *     frozen shares
     * @param carried     those received on the shares the freeze exchanged for them, before the plan: their part (s.
     *     112(7)(a))
     * @param carriedCost their part of the exchanged shares' adjusted cost base immediately before the exchange, the
     *     most {@code carried} takes off ((7)(b))
     * @param lossDenied  the holder affiliated with the corporation immediately after (s. 40(3.6)(a))
     * @param capitalLeftOut s. 112(3.01) leaves the redemption's own capital dividend out of (3)(a)(i): a qualified
     *     dividend (s. 112(6.1)(b)(i)) received while the holder and those not at arm's length with them held 5% or less
     *     of each class, on shares owned throughout the 365 days before; {@code received} and {@code carried} are
     *     already without those it leaves out
     */
    @Builder
    public record RedeemedShares(
            Money gainOrLoss,
            Dividends received,
            Dividends carried,
            Money carriedCost,
            boolean lossDenied,
            boolean capitalLeftOut) {

        public static final RedeemedShares NONE = RedeemedShares.builder()
                .gainOrLoss(Money.ZERO)
                .received(Dividends.NONE)
                .carried(Dividends.NONE)
                .carriedCost(Money.ZERO)
                .build();

        public RedeemedShares {
            requireNonNull(gainOrLoss);
            requireNonNull(received);
            requireNonNull(carried);
            requireNonNull(carriedCost);
        }

        /**
         * The gain or loss s. 112(3)(a) leaves, the redemption's own dividend ({@code deemed}, s. 84(3)(b): received on
         * these shares) beside those received on them before, its capital none where s. 112(3.01) leaves it out
         * ({@code capitalLeftOut}).
         */
        public Money lessDividends(Dividends deemed) {
            return ShareLoss.ofAnIndividualOnAnExchangedShare(
                    gainOrLoss,
                    received.capital().plus(capitalLeftOut ? Money.ZERO : deemed.capital()),
                    received.taxable().plus(deemed.taxable()),
                    carried.capital(),
                    carried.taxable(),
                    carriedCost);
        }
    }

    /**
     * These once the payment's dividends are typed ({@code paid}: the deemed and ordinary dividends together, typed
     * when paid): the loss on the shares redeemed less the dividends received on them (s. 112(3)(a)), the deemed
     * dividend each kind by its part of {@code paid}; what's left nil where s. 40(3.6) denies it.
     */
    public RedemptionSplit typed(Dividends paid) {
        if (redeemed.equals(RedeemedShares.NONE)) {
            return this;
        }
        Money gainOrLoss = redeemed.lessDividends(paid.part(deemedDividend));
        return toBuilder()
                .shareGainOrLoss(redeemed.lossDenied() && gainOrLoss.isNegative() ? Money.ZERO : gainOrLoss)
                .build();
    }

    public static RedemptionSplit ordinary(Money dividend) {
        return ZERO.toBuilder().ordinaryDividend(dividend).build();
    }

    public Money totalDividend() {
        return deemedDividend.plus(ordinaryDividend);
    }
}
