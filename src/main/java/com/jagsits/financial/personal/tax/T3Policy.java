package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * The policy each election a trust's return leaves out is chosen by: one field per election with more than one way to
 * choose it, each left out its default (docs/model/estate-tax.md).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class T3Policy {

    public static final T3Policy DEFAULT = builder().build();

    /** How line 28 is chosen where {@code amountsDesignated} is left out. */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.INCOME_TAX_ACT, section = "104(13.1)", name = "Amounts deemed not paid")
    @Statute(act = Act.INCOME_TAX_ACT, section = "104(13.2)", name = "Idem")
    @NotNull
    @Builder.Default
    AmountsDesignated amountsDesignated = AmountsDesignated.NOT_ELECTED;

    /** How line 29 is chosen where {@code incomeAllocations} is left out. */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.INCOME_TAX_ACT, section = "104(6)(b)", name = "Deduction in computing income of trust")
    @NotNull
    @Builder.Default
    IncomeAllocations incomeAllocations = IncomeAllocations.IN_FULL;

    /** How each payout's part that is income is chosen where {@code allocations[].slip} is left out. */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.INCOME_TAX_ACT, section = "104(6)(b)", name = "Deduction in computing income of trust")
    @NotNull
    @Builder.Default
    IncomePayable incomePayable = IncomePayable.UP_TO_THE_INCOME;

    /** How that part's designations (box 21, 23, 49 and 25) are chosen where {@code allocations[].slip} is left out. */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.INCOME_TAX_ACT, section = "104(19)", name = "Designation in respect of taxable dividends")
    @Statute(act = Act.INCOME_TAX_ACT, section = "104(21)", name = "Designation in respect of taxable capital gains")
    @Statute(act = Act.INCOME_TAX_ACT, section = "104(22)", name = "Designation in respect of foreign source income")
    @NotNull
    @Builder.Default
    Designations designations = Designations.IN_FULL;

    /** How line 35 is chosen where {@code netCapitalLossDeduction} is left out. */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
    @NotNull
    @Builder.Default
    NetCapitalLossDeduction netCapitalLossDeduction = NetCapitalLossDeduction.UP_TO_THE_GAINS_KEPT;

    /** How line 34 is chosen where {@code nonCapitalLossDeduction} is left out. */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
    @NotNull
    @Builder.Default
    NonCapitalLossDeduction nonCapitalLossDeduction = NonCapitalLossDeduction.MOST_THE_YEAR_CAN_USE;

    /** How the gifts are claimed where {@code donationsClaimed} is left out. */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(3)", name = "Deduction by individuals for gifts")
    @NotNull
    @Builder.Default
    DonationsClaimed donationsClaimed = DonationsClaimed.LEAST_TAX;

    /** How Schedule 12 line 98 is chosen where {@code minimumTaxCarryoverClaimed} is left out. */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.INCOME_TAX_ACT, section = "120.2(1)", name = "Minimum tax carry-over")
    @NotNull
    @Builder.Default
    MinimumTaxCarryoverClaimed minimumTaxCarryoverClaimed = MinimumTaxCarryoverClaimed.MOST_THE_YEAR_CAN_USE;

    /** How the s. 20(12) deduction is chosen where {@code foreignNonBusinessIncomeTaxDeducted} is left out. */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.INCOME_TAX_ACT, section = "20(12)", name = "Foreign non-business income tax deduction")
    @NotNull
    @Builder.Default
    ForeignTaxDeduction foreignTaxDeduction = ForeignTaxDeduction.CREDIT_FIRST;

    /** How Schedule 11 line 11180 is chosen where {@code foreignTaxCreditClaimed} is left out. */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.INCOME_TAX_ACT, section = "126(1)", name = "Foreign tax credit")
    @NotNull
    @Builder.Default
    ForeignTaxCredit foreignTaxCredit = ForeignTaxCredit.IN_FULL;

    public enum IncomePayable {
        /**
         * One share of every kind of each payout but s. 75(2)'s, leaving the trust's income paid out, the parts at the
         * cent with the remainder by largest remainder.
         */
        UP_TO_THE_INCOME
    }

    public enum IncomeAllocations {
        /** Line 27 less line 28 as filed: every payout of income not designated, claimed in full. */
        IN_FULL
    }

    public enum Designations {
        /** Each kind's part of income designated in full, box 21 past s. 104(21)(d) taken to it by the return. */
        IN_FULL
    }

    public enum NetCapitalLossDeduction {
        /** Against the taxable capital gains the trust keeps, within net income. */
        UP_TO_THE_GAINS_KEPT
    }

    public enum NonCapitalLossDeduction {
        /** What net income less line 35 leaves, within the losses. */
        MOST_THE_YEAR_CAN_USE
    }

    public enum DonationsClaimed {
        /** The whole-cent claim that leaves the year's tax least, and of those the least. */
        LEAST_TAX
    }

    public enum MinimumTaxCarryoverClaimed {
        /** The most s. 120.2(1)(b) allows, within the carryover. */
        MOST_THE_YEAR_CAN_USE
    }

    public enum ForeignTaxDeduction {
        /**
         * What of the foreign tax the trust keeps past s. 20(11) the federal and provincial foreign tax credits leave
         * uncovered, deducted under s. 20(12) unless doing so leaves higher total tax.
         */
        CREDIT_FIRST,
        /** None deducted: what s. 20(11) leaves is credited. */
        NOT_ELECTED
    }

    public enum ForeignTaxCredit {
        /** The most s. 126(1)(b)'s limit allows. */
        IN_FULL
    }

    public enum AmountsDesignated {
        /** No designation: line 28 nil. */
        NOT_ELECTED,
        /**
         * What of the gains and other income paid out the losses of other years can absorb while taxable income stays
         * nil (s. 104(13.3)): already-claimed given losses past net income first, then ungiven net capital losses (s.
         * 104(13.2)) and ungiven non-capital losses (s. 104(13.1)), leaving given line 35 and line 34 untouched.
         */
        MOST_THE_LOSSES_CAN_USE
    }
}
