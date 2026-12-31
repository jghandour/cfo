package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.solver.Threshold;
import java.math.RoundingMode;

/**
 * Schedule 9, donations and gifts: the gifts allowable (line 34000) and, of them, what the year's federal tax claims;
 * and the credit on them, on each jurisdiction's tables (the province's on its Form 428).
 */
final class Schedule9 {

    private Schedule9() {}

    /**
     * Line 34000: the gifts up to the net income limit (all of them in the year of death and the year before).
     */
    static Money allowable(TaxTables.Federal federal, TaxpayerIncome income, Money netIncome) {
        return allowable(
                federal, income.claims().donations(), netIncome, income.status().diesThisYearOrNext());
    }

    /**
     * s. 118.1(1) "total gifts" (a)'s income: the return's, or on a separate return of rights or things the taxpayer's
     * as the final return has it, the deduction being the taxpayer's own (s. 70(2)(c)).
     */
    static Money giftsIncome(TaxpayerIncome income, Money returnNetIncome) {
        var taxpayers = income.claims().taxpayersFigures();
        return taxpayers == null ? returnNetIncome : taxpayers.netIncome();
    }

    /** s. 118.1(3) D (b)(ii)'s amount taxable, the taxpayer's on a separate return of rights or things alike. */
    static Money amountTaxable(TaxpayerIncome income, Money returnTaxableIncome) {
        var taxpayers = income.claims().taxpayersFigures();
        return taxpayers == null ? returnTaxableIncome : taxpayers.taxableIncome();
    }

    /** Line 9's limit: the most of its gifts a return's line 34000 takes, whatever it claims. */
    static Money limit(TaxTables.Federal federal, TaxpayerIncome income, Money netIncome) {
        return limit(federal, netIncome, income.status().diesThisYearOrNext());
    }

    private static final int GIFT_SEARCH_LIMIT = 64;

    /**
     * Only what federal tax can use ({@code room}: after the other credits and the dividend tax credit, which can't be
     * carried forward) is claimed; the rest carries forward. Each Form 428 takes the claim. Line 34000 has it written
     * in cents: the least cent whose credit, as its lines write it (each tier's to the cent, half up), takes the room,
     * up to the gifts allowable. The written credit is within a cent and a half of the exact one, so galloping via
     * {@link Threshold#least} from the inverted ceiling settles in a few evaluations.
     */
    static Money claimed(TaxTables.Federal federal, Money allowable, Money room, Money taxableIncome) {
        if (!allowable.isPositive() || !room.isPositive()) {
            return Money.ZERO;
        }
        Money hint =
                allowable.min(giftsForCredit(federal, room, taxableIncome).roundedTo(Money.CENT, RoundingMode.CEILING));
        return Threshold.least(
                        Money.ZERO,
                        allowable,
                        claim -> !writtenCredit(federal, claim, taxableIncome).isLessThan(room),
                        hint,
                        GIFT_SEARCH_LIMIT)
                .value();
    }

    private static Money writtenCredit(TaxTables.Federal federal, Money claim, Money taxableIncome) {
        return split(federal, claim, taxableIncome).credit();
    }

    /**
     * A graduated rate estate's credit: the first tier at the credit rate, the rest at the rate above it, or at the high
     * income rate (federal) on the part up to taxable income {@code t} above the top bracket's threshold.
     */
    static WorkingMoney credit(TaxTables tables, Money donations, Money t, Money netIncome, boolean atDeath) {
        var d = tables.getCredits().getDonations();
        if (!donations.isPositive()) {
            return WorkingMoney.ZERO;
        }
        WorkingMoney claimed = donations
                .toWorking()
                .min(netIncome
                        .atLeastZero()
                        .toWorking()
                        .times(atDeath ? d.getAtDeathNetIncomeLimitShare() : d.getNetIncomeLimitShare()));
        WorkingMoney first = claimed.min(d.getFirstTier().toWorking());
        WorkingMoney rest = claimed.minus(first);
        var highIncomeRate = d.getHighIncomeRate();
        WorkingMoney high = highIncomeRate == null
                ? WorkingMoney.ZERO
                : rest.min(t.minus(tables.getBrackets().getLast().getFrom())
                        .atLeastZero()
                        .toWorking());
        return (highIncomeRate == null ? WorkingMoney.ZERO : high.times(highIncomeRate))
                .plus(rest.minus(high).times(d.getAboveFirstTierRate()))
                .plus(first.times(tables.getCreditRate()));
    }

    /**
     * {@link #credit}'s tiers as Schedule 9's lines 13, 14, 19, F, 20, G, 21 and 22 give them federally, each written
     * to the cent (the net income limit, the three credits), the province's Form 428 lines alike.
     */
    static Schedule9Lines lines(TaxTables tables, Money donations, Money t, Money netIncome, boolean atDeath) {
        return tiers(tables, donations, t, netIncome, atDeath);
    }

    private static Schedule9Lines tiers(TaxTables tables, Money donations, Money t, Money netIncome, boolean atDeath) {
        if (!donations.isPositive()) {
            return Schedule9Lines.NONE;
        }
        return split(tables, allowable(tables, donations, netIncome, atDeath), t);
    }

    /** The tiers of gifts already within the net income limit. */
    private static Schedule9Lines split(TaxTables tables, Money claimed, Money t) {
        var d = tables.getCredits().getDonations();
        Money first = claimed.min(d.getFirstTier());
        Money rest = claimed.minus(first);
        Money aboveThreshold = t.minus(tables.getBrackets().getLast().getFrom()).atLeastZero();
        Money high = Money.ZERO;
        var highIncomeRate = d.getHighIncomeRate();
        if (highIncomeRate != null) {
            high = rest.min(aboveThreshold);
        }
        return Schedule9Lines.builder()
                .firstTier(first)
                .aboveFirstTier(rest)
                .taxableIncomeAboveThreshold(aboveThreshold)
                .atTopRate(high)
                .topRateCredit(high.times(highIncomeRate == null ? Rate.ZERO : highIncomeRate)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .atAboveFirstTierRate(rest.minus(high))
                .aboveFirstTierCredit(rest.minus(high)
                        .times(d.getAboveFirstTierRate())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .firstTierCredit(first.times(tables.getCreditRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .build();
    }

    /**
     * A trust other than a graduated rate estate's: the first tier at the credit rate, all the rest at the
     * jurisdiction's trust rate (ITA s. 118.1(3) D (a); each province's Act).
     */
    static WorkingMoney trustCredit(TaxTables tables, Money donations, Money netIncome) {
        var d = tables.getCredits().getDonations();
        if (!donations.isPositive()) {
            return WorkingMoney.ZERO;
        }
        WorkingMoney claimed =
                donations.toWorking().min(netIncome.atLeastZero().toWorking().times(d.getNetIncomeLimitShare()));
        WorkingMoney first = claimed.min(d.getFirstTier().toWorking());
        return first.times(tables.getCreditRate()).plus(claimed.minus(first).times(tables.trustDonationRate()));
    }

    /**
     * The most of the gifts a trust may claim in the year, in whole cents: 75% of net income (ITA s. 118.1(1) "total
     * gifts" (a)(iii)) taken down to the cent from the full product in one step, so a limit a hair under a cent isn't
     * rounded up to it first.
     */
    static Money trustLimit(TaxTables.Federal federal, Money donations, Money netIncome) {
        Money limit = netIncome
                .atLeastZero()
                .times(federal.getCredits().getDonations().getNetIncomeLimitShare())
                .toMoney(Precision.CENTS, RoundingMode.DOWN);
        return donations.roundedTo(Money.CENT, RoundingMode.DOWN).min(limit);
    }

    /** The rest can be carried forward. */
    private static Money allowable(TaxTables tables, Money donations, Money netIncome, boolean atDeath) {
        return donations.min(limit(tables, netIncome, atDeath));
    }

    private static Money limit(TaxTables tables, Money netIncome, boolean atDeath) {
        var d = tables.getCredits().getDonations();
        return netIncome
                .atLeastZero()
                .times(atDeath ? d.getAtDeathNetIncomeLimitShare() : d.getNetIncomeLimitShare())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /** {@link #credit}'s tiers inverted. */
    private static Money giftsForCredit(TaxTables.Federal federal, Money credit, Money t) {
        var d = federal.getCredits().getDonations();
        Rate rate = federal.getCreditRate();
        Money firstCredit = d.getFirstTier().times(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        if (!credit.isGreaterThan(firstCredit)) {
            return credit.dividedBy(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }
        Money rest = credit.minus(firstCredit);
        Money high = Money.ZERO;
        var highIncomeRate = d.getHighIncomeRate();
        if (highIncomeRate != null) {
            high = t.minus(federal.getBrackets().getLast().getFrom()).atLeastZero();
            if (!rest.isGreaterThan(high.times(highIncomeRate).toMoney(Precision.CENTS, RoundingMode.HALF_UP))) {
                return d.getFirstTier()
                        .plus(rest.dividedBy(highIncomeRate).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            }
            rest = rest.minus(high.times(highIncomeRate).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        }
        return d.getFirstTier()
                .plus(high)
                .plus(rest.dividedBy(d.getAboveFirstTierRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
    }
}
