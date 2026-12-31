package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * The policy each election the request leaves out is chosen by: one field per election, one with a single way to
 * choose it too, each left out its default.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class PersonalTaxPolicy {

    public static final PersonalTaxPolicy DEFAULT = builder().build();

    /** How each pensioner's split-pension amount is chosen where their T1032 is left out (people[].t1032). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "60.03(1) \"split-pension amount\"", name = "Split-pension amount")
    @NotNull
    @Valid
    @Builder.Default
    PensionSplitting pensionSplit = PensionSplitting.LEAST_TAX;

    /** How the separate return of rights or things is elected where a person's rightsOrThingsReturn is left out. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "70(2)", name = "Rights or things return")
    @NotNull
    @Builder.Default
    RightsOrThingsReturn rightsOrThingsReturn = RightsOrThingsReturn.LEAST_TAX;

    /** How a final return's claim of what it shares is chosen where a person's finalReturnClaims is left out. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "118.93", name = "Credits in separate returns")
    @NotNull
    @Builder.Default
    FinalReturnClaims finalReturnClaims = FinalReturnClaims.LEAST_TAX;

    /** How the household's claimants are chosen where the request leaves who claims what to choose. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "118(4)(b)", name = "Individual by whom the deduction may be made")
    @NotNull
    @Builder.Default
    HouseholdClaims householdClaims = HouseholdClaims.LEAST_TAX;

    /**
     * How the s. 20(12) deduction is chosen where a person's foreignNonBusinessIncomeTaxDeducted is left out.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "20(12)", name = "Foreign non-business income tax deduction")
    @NotNull
    @Builder.Default
    ForeignTaxDeduction foreignTaxDeduction = ForeignTaxDeduction.CREDIT_FIRST;

    /**
     * How the losses of other years and the minimum tax carryover are claimed where a person's * netCapitalLossesClaimed, nonCapitalLossesClaimed or minimumTaxCarryoverClaimed is left
     * out.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
    @Statute(act = Act.INCOME_TAX_ACT, section = "120.2(1)", name = "Minimum tax carry-over")
    @NotNull
    @Builder.Default
    LossesClaimed lossesClaimed = LossesClaimed.MOST_THE_YEAR_CAN_USE;

    /**
     * How a person's losses are carried back to precedingYears where their lossCarryback leaves a kind's lines out
     * (Form T1A).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
    @NotNull
    @Builder.Default
    LossCarryBack lossCarryBack = LossCarryBack.MOST_TAX_A_DOLLAR_FIRST;

    /** How the gifts are claimed where a person's giftsClaimed is left out. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(3)", name = "Deduction by individuals for gifts")
    @NotNull
    @Builder.Default
    GiftsClaimed giftsClaimed = GiftsClaimed.LEAST_TAX;

    /**
     * How a final return's gifts are carried back to the year before where a person's giftsClaimedInYearBefore is left
     * out.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(3)", name = "Deduction by individuals for gifts")
    @NotNull
    @Builder.Default
    GiftsCarriedBack giftsCarriedBack = GiftsCarriedBack.YEAR_OF_DEATH_FIRST;

    /** How the federal foreign tax credit is claimed where a person's foreignTaxCreditClaimed is left out. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "126(1)", name = "Foreign tax credit")
    @NotNull
    @Builder.Default
    ForeignTaxCredit foreignTaxCredit = ForeignTaxCredit.IN_FULL;

    /**
     * How a province's own spouse or eligible dependant claim is chosen where a person's * claimsProvincialSpouseAmount and the dependants' provincialEligibleDependantClaimantId are left
     * out and the province's law leaves it to the person.
     */
    @StatuteByJurisdiction(by = PersonalTax.Provincial.class, method = "spouseAmount")
    @NotNull
    @Builder.Default
    ProvincialChoice provincialChoice = ProvincialChoice.LARGEST_AMOUNTS_FIRST;

    /**
     * How a separate return of rights or things' own spouse amount or amount for an eligible dependant is chosen where
     * a person's rightsOrThingsReturn.claimsSpouseAmount is left out.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "70(2)", name = "Rights or things return")
    @NotNull
    @Builder.Default
    SeparateReturnClaims separateReturnClaims = SeparateReturnClaims.LEAST_TAX;

    /**
     * The separate return of rights or things (s. 70(2)) where the request leaves its election out: the elections, of
     * every combination of the deceased's, leaving the household the least tax less the workers benefit, fewer first, a
     * later one only where it leaves less than every earlier.
     */
    public enum RightsOrThingsReturn {
        LEAST_TAX
    }

    /**
     * What a final return claims of the amounts it shares with a separate return of rights or things (s. 118.93) where
     * the request leaves it out: jointly weighed with the household's claims for the exact least household tax,
     * keeping the separate-return share on a tie.
     */
    public enum FinalReturnClaims {
        LEAST_TAX
    }

    /**
     * Who claims what among the household's returns (the spouse amount, the gifts, each dependant's amounts, the amount
     * for an eligible dependant and an agreement for it, s. 118(4)(b)) where the request leaves it to choose: of every
     * option, the one leaving the household the exact least tax, the separate returns' with the final returns', ties
     * broken by total claims then the household's order.
     */
    public enum HouseholdClaims {
        LEAST_TAX
    }

    /**
     * The s. 20(12) deduction where a return leaves it out (foreignNonBusinessIncomeTaxDeducted): the foreign
     * non-business-income tax credited as far as the year's tax leaves room, federally (s. 126(1)) and then in the
     * province, the rest deducted.
     */
    public enum ForeignTaxDeduction {
        CREDIT_FIRST
    }

    /**
     * The losses of other years and the minimum tax carryover a return leaves out (netCapitalLossesClaimed,
     * nonCapitalLossesClaimed, minimumTaxCarryoverClaimed): lines 25300 and 40427 the pool, each up to the year's room
     * by "shall not exceed" (s. 111(1.1), s. 120.2(1)(b)), line 25200 the least of the pool and the taxable income the
     * other deductions leave.
     */
    public enum LossesClaimed {
        MOST_THE_YEAR_CAN_USE
    }

    /**
     * The losses a person leaves out of their T1A carry-back: of the preceding years they filed in, each time the one
     * giving the household back the most tax per dollar of the loss it deducts, as much as it deducts, and only where
     * it gives some, the net capital loss before the non-capital loss, the household's people in their order.
     */
    public enum LossCarryBack {
        MOST_TAX_A_DOLLAR_FIRST
    }

    /**
     * How a return's gifts are claimed where it leaves giftsClaimed out (Schedule 9 line 34000).
     */
    public enum GiftsClaimed {
        /**
         * The least tax over the returns that can claim the gifts, keeping for a later return what one can still claim
         * (docs/api.md, Policy names: an objective): the least claim whose credit takes the
         * federal tax the other credits leave, up to line 9's limit, so the rest carries forward; a final return whose
         * year before the request gives claims past it where the gifts it leaves are lost, after the year before's
         * carry-back, the least claim leaving the household's tax least, the province's credit being on the gifts the
         * federal claim uses (docs/model/personal-tax.md, Conventions, Gifts claimed at a death).
         */
        LEAST_TAX {
            @Override
            boolean pastTheFederalTaxWhereLost() {
                return true;
            }
        },
        /**
         * As LEAST_TAX, but never past the federal tax, the final return's, its separate return's or
         * the year before's: for a filing whose gifts left aren't lost though the request can't show it (a later filing
         * of the same final return claims them: the projection's gifts before the shares at death, docs/model/estates.md).
         */
        UP_TO_THE_FEDERAL_TAX {
            @Override
            boolean pastTheFederalTaxWhereLost() {
                return false;
            }
        };

        /** Whether a dying person's claims rise past the federal tax where the gifts they leave are lost. */
        abstract boolean pastTheFederalTaxWhereLost();
    }

    /**
     * A final return's gifts carried back to the year before where it leaves giftsClaimedInYearBefore out (s. 118.1(1)
     * "total charitable gifts" (c)(i)(B)): the year of death's returns claim first, as with none carried back, and keep
     * their claims; of the gifts they leave, the year before's line 34000 rises to the least whose credit takes the
     * federal tax its other credits leave, up to its limit, earlier years' gifts first, never taking what the year of
     * death claimed; the year of death then filed again with what is left, its minimum tax carryover chosen again.
     */
    public enum GiftsCarriedBack {
        YEAR_OF_DEATH_FIRST
    }

    /**
     * The foreign tax credit a return leaves out (foreignTaxCreditClaimed): T2209 line 1 in full, line 40500 the least
     * of it and line 2 (s. 126(1)).
     */
    public enum ForeignTaxCredit {
        IN_FULL
    }

    /**
     * A province's own spouse or eligible dependant choice a return leaves out (provincialClaim, where the province's
     * law leaves it to the person): of the claims the return is entitled to, the one giving the largest credit amounts
     * first, the federal claim on a tie.
     */
    public enum ProvincialChoice {
        LARGEST_AMOUNTS_FIRST
    }

    /**
     * A separate return of rights or things' own spouse amount or amount for an eligible dependant where the request
     * leaves it out (rightsOrThingsReturn.claimsSpouseAmount): of those it may claim (s. 70(2)(c)), the one leaving it
     * the least tax, the final return's on a tie.
     */
    public enum SeparateReturnClaims {
        LEAST_TAX
    }
}
