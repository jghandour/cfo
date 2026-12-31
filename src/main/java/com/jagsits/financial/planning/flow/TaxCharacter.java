package com.jagsits.financial.planning.flow;

import com.jagsits.financial.common.DeductibleFrom;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.ExpenseCategory;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import java.util.Optional;

public enum TaxCharacter {
    EMPLOYMENT,
    BUSINESS_INCOME,
    /** A shareholder's benefit in kind (s. 15(1)): other income; an employee's is EMPLOYMENT (s. 6(1)(a)). */
    TAXABLE_BENEFIT,
    ELIGIBLE_DIVIDEND,
    NON_ELIGIBLE_DIVIDEND,
    CAPITAL_DIVIDEND,
    /** Typed with the payer's other dividends that year. */
    DIVIDEND,
    /**
     * A trust's designated to the beneficiary (s. 104(19), T3 slip box 49): line 12000 as a T5's, but split income
     * under s. 120.4(1) "split income" (c), not (a).
     */
    TRUST_ELIGIBLE_DIVIDEND,
    /** As TRUST_ELIGIBLE_DIVIDEND, box 23: line 12010. */
    TRUST_NON_ELIGIBLE_DIVIDEND,
    CPP,
    /** Taxed as CPP, never shared. */
    CPP_SURVIVOR,
    /** Taxed as CPP, never shared. */
    CPP_POST_RETIREMENT,
    /** Taxed as CPP (line 11400), never shared. */
    CPP_DISABILITY,
    /**
     * The child's income (ITA s. 56(1)(a)(i); the T4A(P) is in the child's name), and a child has no return in the
     * plan.
     */
    CPP_CHILD_BENEFIT,
    OAS,
    /**
     * Benefits under the United States' social security legislation (Canada-U.S. Tax Convention Art. XVIII(5)(a)):
     * line 11500, taxed as a CPP benefit (never eligible pension income), part deducted on line 25600.
     */
    US_SOCIAL_SECURITY,
    /** OAS Act Parts II and III: net income (T1 line 14600), not taxable income (line 25000). */
    NET_FEDERAL_SUPPLEMENTS,
    /**
     * What an estate or trust pays or makes payable to the beneficiary of its income in its year (ITA s. 104(13)(a)), on
     * its T3 slip's box 26: other income, line 13000; income from an interest in the trust, not from any other source,
     * so not the CPP death benefit it came from (OAS Act s. 2 "income" (c)(ii) leaves that out of the GIS's income).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "108(5)", name = "Interpretation")
    TRUST_OTHER_INCOME,
    /**
     * As TRUST_OTHER_INCOME (box 26, line 13000), a personal trust's income paid or payable to the beneficiary out of
     * what its investments earned that no designation keeps its kind (their interest).
     */
    TRUST_INCOME,
    INTEREST,
    FOREIGN_INCOME,
    /** Credited against tax, not income. */
    FOREIGN_TAX_WITHHELD,
    CAPITAL_GAIN,
    /** A gain or loss on bonds, debentures and notes: Schedule 3 line 15300 (CAPITAL_GAIN's are shares', 13200). */
    BOND_CAPITAL_GAIN,
    /** A mutual fund corporation's capital gains dividend (T5 box 18, s. 131(1)): Schedule 3 line 17400. */
    SLIP_CAPITAL_GAIN,
    /** A fund's capital gains distribution (a T3's box 21): Schedule 3 line 17600. */
    TRUST_CAPITAL_GAIN,
    RRSP_WITHDRAWAL,
    RRIF_WITHDRAWAL,
    /** Non-qualifying FHSA withdrawal or cessation amount included in income (s. 146.6(6), (17)(b), line 12905). */
    FHSA_WITHDRAWAL,
    /** FHSA beneficiary distribution on the holder's death (ITA s. 146.6(14), T4FHSA box 24, T1 line 12906). */
    FHSA_AT_DEATH,
    /**
     * Deemed received (s. 146.3(6)), not a payment out of the fund, so not pension income (s. 118(7)); other income,
     * line 13000 (CRA RC4178: T4RIF box 18).
     */
    RRIF_AT_DEATH,
    TFSA_CONTRIBUTION,
    FHSA_CONTRIBUTION,
    RESP_CONTRIBUTION,
    /** RESP Educational Assistance Payment (ITA s. 146.1(7), T4A box 042): taxed to the student beneficiary. */
    RESP_EAP,
    /** RESP Accumulated Income Payment (ITA s. 146.1(7.1), T4A box 040): taxed to the subscriber plus 20% Part X.5. */
    RESP_AIP,
    RRSP_CONTRIBUTION,
    DEDUCTIBLE_EXPENSE,
    /** Income in an earlier year (s. 15(2)); deducted in the year repaid (s. 20(1)(j), T1 line 23200). */
    SHAREHOLDER_LOAN_REPAID,
    /** A corporation deducts it from that income, a person as carrying charges (T1 line 22100). */
    INVESTMENT_EXPENSE,
    /** Half deducted (ITA s. 67.1(1)). */
    MEALS_AND_ENTERTAINMENT,
    /** Half deducted. */
    INVESTMENT_MEALS_AND_ENTERTAINMENT,
    /** 80% deducted (s. 67.1(1.1)). */
    LONG_HAUL_TRUCK_DRIVER_MEALS,
    /** A person claims a credit (Schedule 9), a corporation deducts it from taxable income (ITA s. 110.1). */
    DONATION,
    /** Claimed for the medical expense credit (line 33099). */
    MEDICAL_EXPENSE,
    /** Deducted by a parent for the household's eligible children (line 21400, ITA s. 63). */
    CHILD_CARE_EXPENSE,
    /** What the province's credits on its cost read, a year after. */
    PRINCIPAL_RESIDENCE_RENT,
    /** As rent. */
    PRINCIPAL_RESIDENCE_PROPERTY_TAX,
    /**
     * Tax-free; for a corporation, the benefit less the policy's ACB is added to its CDA.
     */
    LIFE_INSURANCE_BENEFIT,
    /** A prepayment of the owner's tax, not income. */
    TAX_WITHHELD,
    /** A non-refundable credit. */
    CPP_CONTRIBUTION,
    /** A deduction from income (first and second additional). */
    CPP_ENHANCED_CONTRIBUTION,
    /** A non-refundable credit. */
    EI_PREMIUM,
    /** Past what the year's pay requires (CPP Act s. 8(3)); refunded with the return (T1 line 44800). */
    CPP_OVERPAYMENT,
    /** Past what's required (EI Act s. 96); refunded with the return (T1 line 45000). */
    EI_OVERPAYMENT,
    /** That s. 96(5) alone would refund, $1 or less of them: neither claimed nor refunded. */
    EI_PREMIUM_NOT_REFUNDED,
    /** Unlocking to an RRSP, a rollover at death (s. 60(l)): neither a taxable withdrawal nor a contribution. */
    TAX_FREE_TRANSFER,
    NON_TAXABLE;

    /**
     * A capital gain, however it reached the owner: realized on shares or units (Schedule 3 line 13200), on bonds
     * (line 15300), or paid out by a fund (T5 box 18 on line 17400, T3 box 21 on line 17600; ITA s. 38, 131(1),
     * 104(21)). What a CDA gain (s. 89(1) "capital dividend account" (a)) and Schedule 6's line 890 total.
     */
    public boolean isCapitalGain() {
        return switch (this) {
            case CAPITAL_GAIN, BOND_CAPITAL_GAIN, SLIP_CAPITAL_GAIN, TRUST_CAPITAL_GAIN -> true;
            default -> false;
        };
    }

    /**
     * A capital gain a fund's slip reports: a mutual fund corporation's capital gains dividend (T5 box 18, Schedule 3
     * line 17400) or a trust's capital gains distribution (T3 box 21, line 17600).
     */
    public boolean isCapitalGainOnASlip() {
        return this == SLIP_CAPITAL_GAIN || this == TRUST_CAPITAL_GAIN;
    }

    /** A capital dividend a trust receives is no income of its own (s. 83(2)), so none designates one. */
    public static TaxCharacter fromTrust(DividendType type) {
        return switch (type) {
            case ELIGIBLE -> TRUST_ELIGIBLE_DIVIDEND;
            case NON_ELIGIBLE -> TRUST_NON_ELIGIBLE_DIVIDEND;
            case CAPITAL -> NON_TAXABLE;
        };
    }

    public static TaxCharacter of(DividendType type) {
        return switch (type) {
            case ELIGIBLE -> ELIGIBLE_DIVIDEND;
            case NON_ELIGIBLE -> NON_ELIGIBLE_DIVIDEND;
            case CAPITAL -> CAPITAL_DIVIDEND;
        };
    }

    /** None for DIVIDEND, typed only with its payer's year. */
    public Optional<DividendType> findDividendType() {
        return switch (this) {
            case ELIGIBLE_DIVIDEND -> Optional.of(DividendType.ELIGIBLE);
            case NON_ELIGIBLE_DIVIDEND -> Optional.of(DividendType.NON_ELIGIBLE);
            case CAPITAL_DIVIDEND -> Optional.of(DividendType.CAPITAL);
            default -> Optional.empty();
        };
    }

    public DividendType getDividendType() {
        return findDividendType().orElseThrow(() -> new IllegalStateException(this + " is not a typed dividend"));
    }

    /** A RRIF's is RRIF_AT_DEATH, an FHSA's FHSA_AT_DEATH, an RRSP's still RRSP income (s. 146(8.8)). */
    public TaxCharacter atDeath() {
        return switch (this) {
            case RRIF_WITHDRAWAL -> RRIF_AT_DEATH;
            case FHSA_WITHDRAWAL -> FHSA_AT_DEATH;
            default -> this;
        };
    }

    /** A business's cost by its category and what it's deducted from, whoever carries the business on. */
    public static TaxCharacter businessExpense(ExpenseCategory category, DeductibleFrom from) {
        return switch (category) {
            case GENERAL,
                    PRIVATE_HEALTH_SERVICES_PLAN,
                    STAFF_EVENT,
                    BILLED_TO_CLIENT,
                    CHARITY_FUNDRAISER,
                    REMOTE_WORK_SITE ->
                from == DeductibleFrom.BUSINESS_INCOME ? DEDUCTIBLE_EXPENSE : INVESTMENT_EXPENSE;
            case MEALS_AND_ENTERTAINMENT ->
                from == DeductibleFrom.BUSINESS_INCOME ? MEALS_AND_ENTERTAINMENT : INVESTMENT_MEALS_AND_ENTERTAINMENT;
            // Trucking is a business: there's no investment income it's spent to earn.
            case LONG_HAUL_TRUCK_DRIVER_MEALS -> LONG_HAUL_TRUCK_DRIVER_MEALS;
            // s. 20(10): only deductible in computing income from a business (capped at two per taxation year).
            case CONVENTION -> from == DeductibleFrom.BUSINESS_INCOME ? DEDUCTIBLE_EXPENSE : NON_TAXABLE;
            case CLUB_DUES, FINES_AND_PENALTIES, LIFE_INSURANCE_PREMIUM, NON_DEDUCTIBLE -> NON_TAXABLE;
        };
    }
}
