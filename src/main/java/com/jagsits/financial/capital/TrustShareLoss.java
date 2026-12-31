package com.jagsits.financial.capital;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * s. 112(3.2), (3.3): a trust's loss on shares of a corporation that are its capital property, less the dividends
 * received on them, never past nil. Worked before s. 40(3.4), which suspends "a loss" as this deems it. Each dividend
 * counts where its facts say (Dividend.countedIn: (3.31) and (3.32)'s qualified dividends left out), the figures
 * given the totals.
 */
public final class TrustShareLoss {

    private TrustShareLoss() {}

    /**
     * The dividends on the shares disposed of: under (3.3), those received after the s. 104(4) day's end at which the
     * trust acquired them.
     *
     * @param capitalDividends (a)(i): received by the trust, s. 83(2) elected and not deemed taxable by s. 83(2.1)
     * @param taxableDividends (a)(ii)(A), (B), (C): received by the trust and kept, designated under s. 104(19) to an
     *     individual (other than a trust), or qualified and designated to a corporation, partnership or trust with
     *     (C)'s 365 days and less than 5%; s. 104(19) deems a designated portion not received by the trust for s. 112
     * @param designatedToCorporationsPartnershipsOrTrusts (b)(i): taxable dividends designated under s. 104(19) to a corporation,
     *     partnership or trust
     * @param lifeInsuranceCapitalDividendsDesignated (3.2)(b)(ii): designated under s. 104(20) to one; (3.3)(b) has
     *     none
     * @param deemedDispositionGain (3.3)(a)(iii)(B): the shares acquired because of s. 104(4), the trust's capital gain
     *     on them from that day's deemed disposition (nil where it gave a loss); null, (3.2)
     * @param capitalGainAtDeath (3.2)(a)(iii)(B): an individual's graduated rate estate's shares acquired as a
     *     consequence of the death, disposed of in its first three taxation years, the individual's capital gain from
     *     their disposition immediately before the death (nil where it was a loss); null, (iii) is nil. Never with a
     *     deemedDispositionGain: (3.3) applies "notwithstanding" (3.2)
     */
    @Builder(toBuilder = true)
    public record OnTheShares(
            Money capitalDividends,
            Money taxableDividends,
            Money designatedToCorporationsPartnershipsOrTrusts,
            Money lifeInsuranceCapitalDividendsDesignated,
            @Nullable Money deemedDispositionGain,
            @Nullable Money capitalGainAtDeath) {

        public OnTheShares {
            requireNonNull(capitalDividends);
            requireNonNull(taxableDividends);
            requireNonNull(designatedToCorporationsPartnershipsOrTrusts);
            requireNonNull(lifeInsuranceCapitalDividendsDesignated);
            if (deemedDispositionGain != null && capitalGainAtDeath != null) {
                throw new IllegalArgumentException("(3.3) applies notwithstanding (3.2): one of the gains only");
            }
        }

        Optional<Money> findDeemedDispositionGain() {
            return Optional.ofNullable(deemedDispositionGain);
        }

        /** (iii)(B)'s gain: (3.3)'s s. 104(4) day's, or (3.2)'s at the individual's death. */
        Optional<Money> findIiiGain() {
            return findDeemedDispositionGain().or(() -> Optional.ofNullable(capitalGainAtDeath));
        }
    }

    /** A dividend's kind, as s. 112(3.2) counts it. */
    public enum Kind {
        /** A capital dividend, s. 83(2) elected and not deemed taxable by s. 83(2.1). */
        CAPITAL,
        TAXABLE,
        LIFE_INSURANCE_CAPITAL
    }

    /** Where a dividend on the shares counts: OnTheShares' figures. */
    public enum Counted {
        /** (a)(i). */
        CAPITAL_DIVIDENDS,
        /** (a)(ii)(A), (B), (C). */
        TAXABLE_DIVIDENDS,
        /** (b)(i). */
        DESIGNATED_TO_CORPORATIONS_PARTNERSHIPS_OR_TRUSTS,
        /** (3.2)(b)(ii). */
        LIFE_INSURANCE_CAPITAL_DIVIDENDS_DESIGNATED
    }

    /**
     * A dividend the trust received on the shares, with the facts s. 112(6.1), (3.31), (3.32) and (3.2)(a)(ii)(C) ask
     * of it.
     *
     * @param designated designated under s. 104(19) (a taxable dividend) or s. 104(20) (a life insurance capital
     *     dividend) in respect of a beneficiary that was a corporation, partnership or trust; never a capital
     *     dividend's, whose designation (b) takes nothing of
     * @param receivedUnderSubsection84_3 received under s. 84(3): qualified only as (6.1)(b)(iii) says
     * @param designatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation (6.1)(b)(iii)(B)(II)
     * @param designatedToATrustThatDoesNotDesignateIt (6.1)(b)(iii)(B)(III)
     * @param designatedToAPartnershipWhoseMembersQualify (6.1)(b)(iii)(B)(IV)
     * @param receivedByAnIndividual a designated one the trust establishes an individual (other than a trust) received
     *     ((3.32), (6.1)(b)(iii)(C))
     * @param fivePercentOrLessOfEachClassOwned (3.31)(a), (3.32)(a): the trust and the persons the case names owned
     *     5% or less of each class of the payer when it was received
     * @param lessThanFivePercentOfEachClassOwned (3.2)(a)(ii)(C)(II): the trust, the beneficiary and its persons not at
     *     arm's length owned less than 5% of each class of the payer when it was received
     * @param ownedThroughout (3.31)(b), (3.32)(b), (3.2)(a)(ii)(C)(I): received on a share the trust owned throughout
     *     the 365 days that ended immediately before the disposition
     */
    @Builder
    public record Dividend(
            Kind kind,
            boolean designated,
            boolean receivedUnderSubsection84_3,
            boolean designatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation,
            boolean designatedToATrustThatDoesNotDesignateIt,
            boolean designatedToAPartnershipWhoseMembersQualify,
            boolean receivedByAnIndividual,
            boolean fivePercentOrLessOfEachClassOwned,
            boolean lessThanFivePercentOfEachClassOwned,
            boolean ownedThroughout) {

        public Dividend {
            requireNonNull(kind);
        }

        /**
         * s. 112(6.1)(a), (b)(iii): any but a s. 84(3) dividend; a s. 84(3) one if the trust received it ((A): kept, or
         * a dividend other than a taxable one, s. 104(20) deeming nothing about who received it, where s. 104(19) deems
         * a designated taxable dividend not received by the trust for s. 112), or designated it to an individual
         * ((B)(I)), a private corporation when it received it from another private corporation ((B)(II)), a trust that
         * doesn't designate it ((III)), a partnership of such members ((IV)), or one an individual received ((C)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(6.1)", name = "Interpretation — qualified dividend")
        public boolean qualified() {
            return !receivedUnderSubsection84_3
                    || kind != Kind.TAXABLE
                    || !designated
                    || designatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation
                    || designatedToATrustThatDoesNotDesignateIt
                    || designatedToAPartnershipWhoseMembersQualify
                    || receivedByAnIndividual;
        }

        /**
         * Where it counts: (a)(i) a capital dividend, and (3.2)(b)(ii) a designated life insurance capital dividend,
         * unless (3.31) leaves a qualified one out ((a) its 5% test, (b) owned throughout the 365 days); (a)(ii) a
         * taxable dividend kept or designated to an individual ((A), (B)), or a qualified one designated to a
         * corporation, partnership or trust owned throughout the 365 days at less than 5% ((C)); (b)(i) a taxable
         * dividend designated to one, unless (3.32) leaves a qualified one out (an individual received it, or its (a)
         * and (b), (a) established by (C)(II)'s less than 5% too: the same persons).
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "112(3.31)",
                name = "Loss on share held by trust — excluded dividends")
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "112(3.32)",
                name = "Loss on share held by trust — excluded dividends")
        public Set<Counted> countedIn() {
            boolean qualified = qualified();
            // (3.31)(a)(i) for a designated dividend names (C)(II)'s persons: less than 5% established is 5% or less
            // too; (a)(ii), a dividend kept, names others.
            boolean fivePercentOrLess =
                    fivePercentOrLessOfEachClassOwned || (designated && lessThanFivePercentOfEachClassOwned);
            boolean excluded = qualified && fivePercentOrLess && ownedThroughout;
            return switch (kind) {
                case CAPITAL -> excluded ? Set.of() : Set.of(Counted.CAPITAL_DIVIDENDS);
                case TAXABLE -> {
                    if (!designated) {
                        yield Set.of(Counted.TAXABLE_DIVIDENDS);
                    }
                    var counted = EnumSet.noneOf(Counted.class);
                    if (qualified && ownedThroughout && lessThanFivePercentOfEachClassOwned) {
                        counted.add(Counted.TAXABLE_DIVIDENDS);
                    }
                    // (C)(II) and (3.32)(a) name the same persons: less than 5% established is 5% or less too.
                    if (!(qualified && (receivedByAnIndividual || (fivePercentOrLess && ownedThroughout)))) {
                        counted.add(Counted.DESIGNATED_TO_CORPORATIONS_PARTNERSHIPS_OR_TRUSTS);
                    }
                    yield Set.copyOf(counted);
                }
                case LIFE_INSURANCE_CAPITAL ->
                    designated && !excluded ? Set.of(Counted.LIFE_INSURANCE_CAPITAL_DIVIDENDS_DESIGNATED) : Set.of();
            };
        }
    }

    /**
     * What comes off {@code loss} (a loss as a positive amount, "determined without reference to" (3.2) and (3.3)): (a)
     * and (b), "minus" a total past the loss leaving none, never a gain. Exact, written at the cent, half up.
     *
     * @param iiiShare (a)(iii)'s share of the lesser of the loss and (B)'s gain, 1/2 in (3.2) and (3.3) alike
     *     (CapitalPropertyRules' capitalDividendStopLossShare)
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.3)", name = "Loss on share held by trust — special cases")
    public static Money stopLoss(Money loss, OnTheShares dividends, Rate iiiShare) {
        return Money.ofDollars(exactStopLoss(loss, dividends, iiiShare));
    }

    /**
     * {@link #stopLoss}, exact, in dollars: a working figure, for a reduction made of several parts' (shares with
     * different dividends) that is written at the cent once, as their total (docs/model/conventions.md, A form's
     * precision).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.3)", name = "Loss on share held by trust — special cases")
    public static Ratio exactStopLoss(Money loss, OnTheShares dividends, Rate iiiShare) {
        if (!loss.isPositive()) {
            return Ratio.ZERO;
        }
        Ratio total = capitalDividendsPastTheTaxable(loss, dividends, iiiShare).plus(designatedToOthers(dividends));
        return total.min(Ratio.inDollars(loss));
    }

    /**
     * (a): the amount by which the lesser of (i) and (ii) (the loss less the taxable dividends, which may be below nil)
     * exceeds (iii): {@code iiiShare} of the lesser of the loss and (B)'s gain, under (3.3) the s. 104(4) day's, under
     * (3.2) the individual's at the death for a graduated rate estate's shares acquired as a consequence of it; else
     * nil.
     */
    private static Ratio capitalDividendsPastTheTaxable(Money loss, OnTheShares dividends, Rate iiiShare) {
        Money lesser = dividends.capitalDividends().min(loss.minus(dividends.taxableDividends()));
        Ratio exceeding = dividends
                .findIiiGain()
                .map(gain -> Ratio.inDollars(loss.min(gain)).times(Ratio.of(iiiShare)))
                .orElse(Ratio.ZERO);
        return Ratio.inDollars(lesser).minus(exceeding).atLeastZero();
    }

    /** (b): the dividends designated to a corporation, partnership or trust, (3.3)'s taxable ones alone. */
    private static Ratio designatedToOthers(OnTheShares dividends) {
        Money designated = dividends.designatedToCorporationsPartnershipsOrTrusts();
        if (dividends.findDeemedDispositionGain().isEmpty()) {
            designated = designated.plus(dividends.lifeInsuranceCapitalDividendsDesignated());
        }
        return Ratio.inDollars(designated);
    }
}
