package com.jagsits.financial.planning.trust;

import com.jagsits.financial.common.id.CorporationId;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Set;

/**
 * What the plan's trusts pay its corporations of the dividends they receive, decided in one place, the T3's: a
 * corporation's year books what its trusts pay it, and the trust's return reads the same payouts. The corporations'
 * side declares nothing of the projection, so it asks through this.
 */
public interface TrustPayoutsToCorporations {

    /** A plan whose trusts name no corporation as a beneficiary. */
    TrustPayoutsToCorporations NONE = new TrustPayoutsToCorporations() {
        @Override
        public List<TrustPayout> paid(Year year, List<TrustReceipt> received) {
            return List.of();
        }

        @Override
        public List<TrustPayout> paidThrough(LocalDate through, List<TrustReceipt> funding) {
            return List.of();
        }

        @Override
        public Set<CorporationId> reachedFrom(CorporationId payerId) {
            return Set.of();
        }

        @Override
        public boolean paysAny() {
            return false;
        }
    };

    /** Whether any trust may pay one of the plan's corporations some of another's dividends. */
    boolean paysAny();

    /**
     * What the trusts pay the plan's corporations of these receipts (each trust's of the year, by payer, day and type),
     * as their T3s decide them: each a TO_CORPORATION payout, s. 75(2)'s part of one the contributor's income and the
     * corporation's cash.
     */
    List<TrustPayout> paid(Year year, List<TrustReceipt> received);

    /**
     * What the trusts have paid the plan's corporations through the day in the round running, with these funding
     * receipts of it so far (the household's draws, TrustPaying's): the corporations' year in step with the household's
     * (the owner's decision 2).
     */
    List<TrustPayout> paidThrough(LocalDate through, List<TrustReceipt> funding);

    /**
     * The plan's corporations the payer's dividends reach through the trusts holding its shares, on any day: those its
     * year waits for, payers first.
     */
    Set<CorporationId> reachedFrom(CorporationId payerId);
}
