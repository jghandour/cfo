package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * The policy each election the request leaves out is chosen by ({@link ElectingCorporateTaxCalculator}): one field per
 * election with more than one way to choose it, each left out its default.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class CorporateTaxPolicy {

    static final CorporateTaxPolicy DEFAULT = builder().build();

    /** How a wind-up's payout is chosen where windUp.fundsDistributed is left out. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
    @NotNull
    @Builder.Default
    WindUpPayout windUpPayout = WindUpPayout.MOST_TO_HOLDERS;

    /** How the s. 20(12) deduction is chosen where claims.foreignNonBusinessIncomeTaxDeducted is left out. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "20(12)", name = "Foreign non-business income tax deduction")
    @NotNull
    @Builder.Default
    ForeignTaxDeduction foreignTaxDeduction = ForeignTaxDeduction.CREDIT_FIRST;

    /** How the instalment option is chosen where instalmentOption is left out. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "157(1)", name = "Instalments")
    @NotNull
    @Builder.Default
    InstalmentOption instalmentOption = InstalmentOption.FIRST_INSTALMENT_BASE;

    /**
     * How the s. 88(1)(d) amount is chosen where windUp.subsidiaries[].bumpDesignated or
     * windUp.sharesDistributed[].bumpDesignated is left out.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    @NotNull
    @Builder.Default
    BumpDesignation bumpDesignation = BumpDesignation.IN_FULL;

    /** Whether a wind-up's capital dividend past the CDA is elected separate where windUp.separateDividend is left out. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "184(3)", name = "Election to treat excess as separate dividend")
    @NotNull
    @Builder.Default
    SeparateDividend separateDividend = SeparateDividend.NOT_ELECTED;

    /**
     * Whether a subsidiary's losses deemed the corporation's for a year beginning after the winding-up commenced are
     * elected its preceding year's where subsidiaryDistributions[].lossesToPrecedingYear is left out.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
    @NotNull
    @Builder.Default
    LossesToPrecedingYear lossesToPrecedingYear = LossesToPrecedingYear.ELECTED;

    /**
     * How a wind-up's capital dividend is chosen where windUp.capitalDividendElected is left out, a deemed
     * dividend being paid.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "83(2)", name = "Capital dividend")
    @NotNull
    @Builder.Default
    CapitalDividend capitalDividend = CapitalDividend.UP_TO_THE_ACCOUNT;

    /**
     * How a wind-up's eligible designation is chosen where windUp.eligibleDividendDesignated is left out, a
     * deemed dividend being paid.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "89(14)", name = "Eligible dividend designation")
    @NotNull
    @Builder.Default
    EligibleDesignation eligibleDesignation = EligibleDesignation.UP_TO_THE_POOL;

    /** How the associated group's agreement is chosen where no member gives businessLimitShare. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "125(3)", name = "Associated corporations' business limit")
    @NotNull
    @Builder.Default
    BusinessLimitAgreement businessLimitAgreement = BusinessLimitAgreement.LEAST_TAX;

    /** How the instalment frequency is chosen where instalments is left out. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "157(1.1)", name = "Small-CCPC quarterly instalments")
    @NotNull
    @Builder.Default
    InstalmentFrequency instalmentFrequency = InstalmentFrequency.QUARTERLY_WHERE_IT_QUALIFIES;

    /** How the province's instalment option is chosen where provincialInstalments.instalmentOption is left out. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "157(1)", name = "Instalments")
    @NotNull
    @Builder.Default
    ProvincialInstalmentOption provincialInstalmentOption = ProvincialInstalmentOption.AS_THE_FEDERAL;

    /** How the federal foreign tax credit is chosen where claims.foreignTaxCredit is left out. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "126(1)", name = "Foreign tax credit")
    @NotNull
    @Builder.Default
    ForeignTaxCredit foreignTaxCredit = ForeignTaxCredit.MOST_THE_TAX_CAN_USE;

    /**
     * How the loss and gift claims are chosen where claims.capitalLosses, claims.donations or
     * claims.nonCapitalLosses is left out.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
    @Statute(act = Act.INCOME_TAX_ACT, section = "110.1(1)(a)", name = "Charitable gifts")
    @NotNull
    @Builder.Default
    LossAndGiftClaims lossAndGiftClaims = LossAndGiftClaims.MOST_THE_YEAR_CAN_USE;

    /**
     * How the year's own non-capital and net capital losses are carried back to precedingYears where
     * claims.carryBack's fields for them are left out.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
    @NotNull
    @Builder.Default
    CarryBack carryBack = CarryBack.MOST_TAX_A_DOLLAR_FIRST;

    public enum LossesToPrecedingYear {
        /**
         * Elected (s. 88(1.1)(f), (1.2)(d)): a loss of the year the winding-up's last loss year ended in isn't
         * deductible in that year itself, its preceding year's is.
         */
        ELECTED
    }

    public enum SeparateDividend {
        /** No election: the excess bears Part III tax (s. 184(2)). */
        NOT_ELECTED
    }

    public enum ForeignTaxDeduction {
        /**
         * Credit what fits, deduct the rest (the foreign tax the credits leave unused), unless deducting it raises the
         * corporation's own Part I tax, federal and provincial.
         */
        CREDIT_FIRST
    }

    public enum InstalmentOption {
        /** Option 2, s. 157(1)(a)(ii) and (1.1)(a)(ii): last year's tax, the first instalment base. */
        FIRST_INSTALMENT_BASE
    }

    public enum BumpDesignation {
        /** The most s. 88(1)(d) allows on each capital property distributed: the least of (d)(ii) and (iii). */
        IN_FULL
    }

    public enum WindUpPayout {
        /**
         * Of the payouts that are each all the corporation has (the refund lines in whole dollars can make more than
         * one, a dollar apart), one keeping the capital dividend elected whole first (s. 83(2): the owner's convention,
         * 2026-11-30), then the largest: the most to the holders.
         */
        MOST_TO_HOLDERS
    }

    /** The capital dividend's one rule: the wind-up's deemed dividend elected up to the CDA immediately before it. */
    public enum CapitalDividend {
        UP_TO_THE_ACCOUNT
    }

    /** The eligible designation's one rule: what the capital dividend leaves, up to the GRIP left. */
    public enum EligibleDesignation {
        UP_TO_THE_POOL
    }

    /**
     * The associated group's agreement on the business limit (s. 125(3)) where no member gives its percentage, as
     * percentages at Schedule 23 column 5's precision, never past 100% less the outside associates' given percentages
     * (nil for every member where theirs isn't given).
     */
    public enum BusinessLimitAgreement {
        /**
         * The group's tax made least as the law works it on the unrounded limits, before the lines' whole-dollar
         * rounding, ties to {@code LARGEST_INCOME_FIRST}'s agreement, filed only where the net tax as filed is less
         * than with that one ({@link LeastTaxAgreement}).
         */
        LEAST_TAX,
        /** The group's limit after the grinds to the largest business income first, each covering its own. */
        LARGEST_INCOME_FIRST
    }

    /** The instalment frequency's one rule (s. 157(1.1): "a small-CCPC may" pay by quarters). */
    public enum InstalmentFrequency {
        QUARTERLY_WHERE_IT_QUALIFIES
    }

    /** The province's instalment option's one rule: the federal option, given or chosen. */
    public enum ProvincialInstalmentOption {
        AS_THE_FEDERAL
    }

    /**
     * The federal foreign tax credit's one rule: the largest whole dollar up to Schedule 21's column 1I that the tax its
     * own filing's other deductions leave covers (s. 126(1)(a), "such part ... as the taxpayer may claim").
     */
    public enum ForeignTaxCredit {
        MOST_THE_TAX_CAN_USE
    }

    /** The loss and gift claims' one rule: the year's, each up to what it can take of what the others leave. */
    public enum LossAndGiftClaims {
        MOST_THE_YEAR_CAN_USE
    }

    /**
     * The loss carry-back's one rule, net capital loss first: of the preceding years filed, each time the year giving back the most
     * net tax per dollar of the loss it deducts, as much as it deducts, and only where it gives some.
     */
    public enum CarryBack {
        MOST_TAX_A_DOLLAR_FIRST
    }
}
