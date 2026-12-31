package com.jagsits.financial.common;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * The statute a corporation is incorporated under, which says what the shares of a class carry (one class at least the
 * right to the remaining property on dissolution), the stated capital account it keeps for each class, what it may add
 * to a class's stated capital on issuing shares (no more than the consideration it receives), when it may pay a
 * dividend, when it may purchase or redeem its shares, and the employee wages paid in priority to ordinary creditors on
 * a winding-up: taken as its province's (docs/model/corporations.md, Conventions).
 */
@Getter
@RequiredArgsConstructor
public enum CorporationsStatute {
    @Statute(act = Act.ONTARIO_BUSINESS_CORPORATIONS_ACT, section = "22(3)", name = "Rights of shareholders")
    @Statute(act = Act.ONTARIO_BUSINESS_CORPORATIONS_ACT, section = "22(4)", name = "Classes of shares")
    @Statute(act = Act.ONTARIO_BUSINESS_CORPORATIONS_ACT, section = "22(6)", name = "Shares within a class equal")
    @Statute(act = Act.ONTARIO_BUSINESS_CORPORATIONS_ACT, section = "24(1)", name = "Separate capital account")
    @Statute(
            act = Act.ONTARIO_BUSINESS_CORPORATIONS_ACT,
            section = "24(4)",
            name = "Addition to stated capital account")
    @Statute(act = Act.ONTARIO_BUSINESS_CORPORATIONS_ACT, section = "30(2)", name = "Where prohibited")
    @Statute(act = Act.ONTARIO_BUSINESS_CORPORATIONS_ACT, section = "32(2)", name = "Restriction on redemption")
    @Statute(
            act = Act.ONTARIO_BUSINESS_CORPORATIONS_ACT,
            section = "35(1)",
            name = "Amount deducted from account upon purchase, etc., of shares")
    @Statute(act = Act.ONTARIO_BUSINESS_CORPORATIONS_ACT, section = "38(3)", name = "When dividend not to be declared")
    @Statute(act = Act.ONTARIO_BUSINESS_CORPORATIONS_ACT, section = "221(1)(a)", name = "Distribution of property")
    @Statute(act = Act.ONTARIO_BUSINESS_CORPORATIONS_ACT, section = "221(1)(b)", name = "Priority of employee wages")
    ON("OBCA s. 38(3)", "OBCA s. 24(4)", "OBCA s. 30(2)(b)", "OBCA s. 32(2)(b)", 3, true);

    /** Its dividend solvency test, as a warning cites it. */
    private final String solvencyTest;

    /** Its limit on what a share's issue adds to stated capital (the consideration received), as a refusal cites it. */
    private final String statedCapitalLimit;

    /**
     * Its test of a purchase of its shares not redeemable by their terms: after the payment, its assets' realizable
     * value at least its liabilities and the stated capital of all classes left (the purchased shares' deducted), as a
     * refusal cites it.
     */
    private final String purchaseSolvencyTest;

    /**
     * Its test of a redemption of redeemable shares: after the payment, its assets' realizable value at least its
     * liabilities and what the shares ranking with or before them would be paid, as a refusal cites it.
     */
    private final String redemptionSolvencyTest;

    /**
     * Months of unpaid wages paid in priority to ordinary creditors on a winding-up (the residue ranks with ordinary
     * creditors).
     */
    private final int windingUpWagePriorityMonths;

    /** Whether the statute's balance-sheet dividend solvency test includes stated capital alongside liabilities. */
    private final boolean dividendSolvencyIncludesStatedCapital;

    /**
     * The realizable-assets floor for paying a dividend under this statute: liabilities plus stated capital where the
     * statute requires it.
     */
    public Money dividendSolvencyFloor(Money liabilities, Money statedCapital) {
        return dividendSolvencyIncludesStatedCapital ? liabilities.plus(statedCapital) : liabilities;
    }

    /**
     * The part of an employee's unpaid wages paid in priority to ordinary creditors on a winding-up: up to
     * {@link #windingUpWagePriorityMonths} months of their annual wage rate.
     */
    public Money windingUpPriorityWages(Money annualWage) {
        return annualWage.times(Ratio.of(windingUpWagePriorityMonths, 12));
    }

    /** The province's: its constant here bears the province's name (ProvincialRulesTest holds every one has one). */
    public static CorporationsStatute of(Province province) {
        return valueOf(province.name());
    }
}
