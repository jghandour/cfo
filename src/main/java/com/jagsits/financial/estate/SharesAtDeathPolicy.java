package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.NotNull;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Map;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * The policy each election the request leaves out is chosen by: one field per election, each left out its default
 * (docs/api.md, Policy names).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class SharesAtDeathPolicy {

    public static final SharesAtDeathPolicy DEFAULT = builder().build();

    /** How a deceased's way out is chosen where their holdings name no way: a planner's choice, the law's to leave. */
    @NotNull
    @Builder.Default
    WayOut wayOut = WayOut.MOST_TO_HEIRS;

    /**
     * How a holding's 50% solution capital dividend is chosen where its fiftyPercentSolutionCapitalDividend is left
     * out.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "83(2)", name = "Capital dividend")
    @NotNull
    @Builder.Default
    FiftyPercentSolutionCapitalDividend fiftyPercentSolutionCapitalDividend =
            FiftyPercentSolutionCapitalDividend.MOST_TO_ESTATE;

    /** How each wind-up's elections are chosen where windUpElections leaves the filing out. */
    @NotNull
    @Builder.Default
    WindUps windUps = WindUps.AS_THE_CORPORATE_TAX;

    /** How each reported final return filing's elections are chosen where finalReturnElections leaves it out. */
    @NotNull
    @Builder.Default
    FinalReturns finalReturns = FinalReturns.AS_THE_PERSONAL_TAX;

    /**
     * How each s. 88(1) subsidiary subsidiariesWoundUp lists is wound up into its parent where it leaves the route out:
     * a planner's choice, the law's to leave (s. 88(1)(a)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    @NotNull
    @Builder.Default
    PropertyDistributed propertyDistributed = PropertyDistributed.MOST_TO_HEIRS;

    /**
     * How much of the estate's net capital loss in the wind-up's year is carried back to the deceased's final return
     * (ITA s. 164(6)(c)) where {@code estates[].lossCarriedBack} is left out.
     */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "164(6)(c)",
            name = "Part of graduated rate estate's loss carried back")
    @NotNull
    @Builder.Default
    LossCarriedBack lossCarriedBack = LossCarriedBack.MOST_TO_ESTATE;

    /**
     * How the promissory note D (ITA s. 84.1(1)(b)) of a post-mortem pipeline is chosen where {@code
     * holdings[].pipeline.note} is left out.
     */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.INCOME_TAX_ACT, section = "84.1(1)", name = "Non-arm's length sale of shares")
    @NotNull
    @Builder.Default
    PipelineNote pipelineNote = PipelineNote.MOST_TO_ESTATE;

    /**
     * How many of a class's shares passing to the spouse or a spouse trust the legal representative elects to have
     * deemed sold at their value (s. 70(6.2)) where {@code holdings[].subsection70_5ElectedShares} is left out.
     */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.INCOME_TAX_ACT, section = "70(6.2)", name = "Election")
    @NotNull
    @Builder.Default
    Subsection70_5ElectedShares subsection70_5ElectedShares = Subsection70_5ElectedShares.NOT_ELECTED;

    /**
     * Whether the corporation elects s. 83(2) on a redemption's dividend in full where {@code
     * holdings[].redemption.subsection83_2Elected} is left out.
     */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.INCOME_TAX_ACT, section = "83(2)", name = "Capital dividend")
    @NotNull
    @Builder.Default
    RedemptionCapitalDividend redemptionCapitalDividend = RedemptionCapitalDividend.MOST_TO_ESTATE;

    /**
     * What of a redemption's taxable dividends not elected the corporation designates eligible where {@code
     * holdings[].redemption.eligibleDividendDesignated} is left out.
     */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.INCOME_TAX_ACT, section = "89(14)", name = "Eligible dividend designation")
    @NotNull
    @Builder.Default
    RedemptionEligibleDividend redemptionEligibleDividend = RedemptionEligibleDividend.UP_TO_THE_ROOM;

    public enum RedemptionCapitalDividend {
        /**
         * Elected or not, whichever leaves the estates with redeemed holdings more (each one's toHeirs the way it
         * takes, every other election chosen again for each); on a tie not elected (fewer elections first). A
         * redemption giving its eligibleDividendDesignated is not elected (an elected dividend's excess is
         * non-eligible).
         */
        MOST_TO_ESTATE
    }

    public enum RedemptionEligibleDividend {
        /**
         * Where not elected, the taxable dividends designated eligible up to the general rate income pool's room at
         * the end of the corporation's year in corporations (less the eligible dividends it paid in it, their
         * excessive designations excepted), the rest non-eligible.
         */
        UP_TO_THE_ROOM
    }

    public enum Subsection70_5ElectedShares {
        /** None: every share rolls over at its cost (s. 70(6)). */
        NOT_ELECTED
    }

    public enum PipelineNote {
        /**
         * The whole cent from nil to min(E, value at death less other consideration) leaving the estate the most under
         * the pipeline, and on a tie the greatest note.
         */
        MOST_TO_ESTATE,
        /** The greatest permitted note, min(E, value at death less other consideration), with no search. */
        UP_TO_THE_HARD_COST
    }

    public enum WayOut {
        /**
         * The way leaving the heirs the most: what the wind-ups pay the shares less the tax on them and the dividend
         * refund the corporations keep (s. 129(1)(a)), with what that refund kept takes off the family's other holdings
         * or pays them more; on a tie, the first in the order of Way.
         */
        MOST_TO_HEIRS {
            @Override
            Money measure(SharesAtDeath.Outcome outcome) {
                return outcome.toHeirs();
            }
        },
        /**
         * The way leaving the estate itself the most (its own toHeirs, ignoring what the refund kept takes off or adds
         * to the family's other holdings); on a tie, the first in the order of Way.
         */
        MOST_TO_ESTATE {
            @Override
            Money measure(SharesAtDeath.Outcome outcome) {
                return outcome.toHeirs();
            }
        },
        /**
         * The way with the least tax on the shares (final return and estate tax, ignoring dividend refund forgone); on
         * a tie, the first in the order of Way.
         */
        LEAST_TAX {
            @Override
            Money measure(SharesAtDeath.Outcome outcome) {
                return outcome.taxOnShares().negate();
            }
        };

        abstract Money measure(SharesAtDeath.Outcome outcome);

        SharesAtDeath.Way choose(Map<SharesAtDeath.Way, SharesAtDeath.Outcome> outcomes) {
            Money most = most(outcomes);
            return Arrays.stream(SharesAtDeath.Way.values())
                    .filter(outcomes::containsKey)
                    .filter(way ->
                            most.minus(measure(getRequired(outcomes, way))).isZero())
                    .findFirst()
                    .orElseThrow();
        }

        /**
         * The way chosen again where {@code taken} was chosen before: kept while it is still best by this policy's
         * measure, so a choice doesn't move on a tie (docs/model/shares-at-death.md).
         */
        SharesAtDeath.Way again(Map<SharesAtDeath.Way, SharesAtDeath.Outcome> outcomes, SharesAtDeath.Way taken) {
            return most(outcomes).minus(measure(getRequired(outcomes, taken))).isZero() ? taken : choose(outcomes);
        }

        private Money most(Map<SharesAtDeath.Way, SharesAtDeath.Outcome> outcomes) {
            return outcomes.values().stream()
                    .map(this::measure)
                    .max(Comparator.naturalOrder())
                    .orElseThrow();
        }
    }

    public enum WindUps {
        /** Each as the corporate tax calculator chooses them, by its own policy's defaults. */
        AS_THE_CORPORATE_TAX
    }

    public enum FinalReturns {
        /** Each as the personal tax calculator chooses them, by the policy finalReturns carries. */
        AS_THE_PERSONAL_TAX
    }

    public enum PropertyDistributed {
        /**
         * Every combination of the routes left out tried, the inner elections chosen again for each, the one where the
         * deceased's estates and the family's other holdings take the most kept; on a tie the earlier, each route not
         * in kind before in kind, the first listed deciding first (docs/model/shares-at-death.md).
         */
        MOST_TO_HEIRS,
        /**
         * Every combination tried, the one where the deceased's estates alone take the most (ignoring the family's other
         * holdings); same tie rule.
         */
        MOST_TO_ESTATE,
        /**
         * Every combination tried, the one with the least total tax across the wound-up corporations' net tax and the
         * deceaseds' tax on the shares; same tie rule.
         */
        LEAST_TAX
    }

    public enum FiftyPercentSolutionCapitalDividend {
        /**
         * The whole cent, from none to the CDA's part, leaving the estate the most (its own 50% solution's toHeirs, its
         * other holdings as they are), the greatest of equal ones (docs/model/shares-at-death.md).
         */
        MOST_TO_ESTATE
    }

    public enum LossCarriedBack {
        /**
         * The whole excess (s. 164(6)(a)), unless a smaller whole cent leaves the estate (its final returns' tax and
         * its T3's) more by more than twice their lines' rounding: then the one leaving it the most, where the search
         * for it settles; where it runs out, the best it found (the whole unless that's more by as much), with
         * LOSS_CARRIED_BACK_NOT_SETTLED.
         */
        MOST_TO_ESTATE,
        /** The whole excess of the estate's capital losses over its capital gains (s. 164(6)(a)). */
        IN_FULL
    }
}
