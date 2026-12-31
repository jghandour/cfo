package com.jagsits.financial.planning.household.funding;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;

/**
 * Tracks freeze preferred share redemptions as funding payments are drawn during a projection year (ITA ss. 84(3), 54,
 * 40(3.6)): returns how each cash payment splits between s. 84(3) deemed dividends, tax-free paid-up capital returned,
 * ordinary dividends past the annual room, and any capital gain or allowed capital loss on the redeemed shares.
 */
public interface FreezeRedemptions {

    FreezeRedemptions NONE = new FreezeRedemptions() {
        @Override
        public RedemptionSplit redeem(
                CorporationId corporationId, PersonId recipientId, Money cashPaid, LocalDate date) {
            return RedemptionSplit.ordinary(cashPaid);
        }

        @Override
        public RedemptionSplit quote(
                CorporationId corporationId, PersonId recipientId, Money cashPaid, LocalDate date) {
            return RedemptionSplit.ordinary(cashPaid);
        }
    };

    default boolean isRedeeming(CorporationId corporationId, LocalDate date) {
        return false;
    }

    /** Applies a cash payment on {@code date}, updating remaining freeze value, PUC, and ACB. */
    RedemptionSplit redeem(CorporationId corporationId, PersonId recipientId, Money cashPaid, LocalDate date);

    /** Quotes a trial cash payment on {@code date} without changing state (for income-fill searches). */
    RedemptionSplit quote(CorporationId corporationId, PersonId recipientId, Money cashPaid, LocalDate date);

    /**
     * A payment {@link #redeem} applied, once its dividends are typed ({@code paid}: the recipient's, deemed and
     * ordinary together, as typed when paid): its gain or loss as {@link RedemptionSplit#typed} works it, what s.
     * 40(3.6)(b) adds to the cost of the shares left of a loss denied, and, {@code onTheFrozenShares} (declared on
     * them), its ordinary dividend received on the frozen shares left.
     */
    default RedemptionSplit typed(
            CorporationId corporationId,
            PersonId recipientId,
            RedemptionSplit split,
            Dividends paid,
            boolean onTheFrozenShares) {
        return split.typed(paid);
    }

    /**
     * The payments {@link #typed} settled, settled again once their year paid taxable some of the day's capital
     * dividends some were paid with ({@code retyped}: each such payment's split as typed, by identity, its dividends as
     * retyped): each one's split as settled now, by its split as it was (by identity), and what that moved of each
     * person's gains or losses on the shares redeemed. With no shares to track, each retyped one as {@link
     * RedemptionSplit#typed} works it.
     */
    default Resettled resettled(CorporationId corporationId, Map<RedemptionSplit, Dividends> retyped) {
        var splits = new IdentityHashMap<RedemptionSplit, RedemptionSplit>();
        var gains = new LinkedHashMap<PersonId, Money>();
        retyped.forEach((was, now) -> splits.put(was, was.typed(now)));
        return Resettled.builder().splits(splits).gainsMoved(gains).build();
    }

    /**
     * The year's payments as {@link #resettled} settles them.
     *
     * @param splits     each payment's split as settled now, by its split as it was (by identity)
     * @param gainsMoved by person, what the settling moved of their gains or losses on the shares redeemed
     */
    @Builder
    record Resettled(Map<RedemptionSplit, RedemptionSplit> splits, Map<PersonId, Money> gainsMoved) {
        public Resettled {
            splits = Maps.copyOfIdentity(splits);
            gainsMoved = Maps.copyOf(gainsMoved);
        }
    }

    /**
     * Most total cash (up to {@code maxCash}) that can be paid to {@code recipients} on {@code date} without the
     * resulting deemed and ordinary dividends exceeding {@code maxDividend}.
     */
    default Money maxCashForDividend(
            CorporationId corporationId,
            Collection<PersonId> recipients,
            Money maxDividend,
            Money maxCash,
            LocalDate date) {
        return maxDividend.min(maxCash);
    }
}
