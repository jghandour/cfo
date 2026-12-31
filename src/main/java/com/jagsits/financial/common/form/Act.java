package com.jagsits.financial.common.form;

import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.Province;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

public enum Act {
    INCOME_TAX_ACT("ITA", Jurisdiction.FEDERAL),
    INCOME_TAX_REGULATIONS("ITR", Jurisdiction.FEDERAL),
    CANADA_PENSION_PLAN("CPP", Jurisdiction.FEDERAL),
    /** Canada Pension Plan Regulations: among them the annual adjustment's rounding (s. 62). */
    CANADA_PENSION_PLAN_REGULATIONS("CPP Regulations", Jurisdiction.FEDERAL),
    OLD_AGE_SECURITY_ACT("OAS Act", Jurisdiction.FEDERAL),
    OLD_AGE_SECURITY_REGULATIONS("OAS Regulations", Jurisdiction.FEDERAL),
    EMPLOYMENT_INSURANCE_ACT("EI Act", Jurisdiction.FEDERAL),
    EXCISE_TAX_ACT("ETA", Jurisdiction.FEDERAL),
    /** The Canada–United States Tax Convention: a U.S. social security benefit taxed in Canada (Art. XVIII(5)(a)). */
    CANADA_UNITED_STATES_TAX_CONVENTION("Canada–U.S. Tax Convention", Jurisdiction.FEDERAL),
    /** Streamlined Accounting (GST/HST) Regulations: the quick method and the streamlined input tax credit method. */
    STREAMLINED_ACCOUNTING_REGULATIONS("Streamlined Accounting Regulations", Jurisdiction.FEDERAL),
    /** Interpretation Act: the holidays, and a time limit on one. */
    INTERPRETATION_ACT("Interpretation Act", Jurisdiction.FEDERAL),
    /** Holidays Act: Canada Day, Remembrance Day, Victoria Day. */
    HOLIDAYS_ACT("Holidays Act", Jurisdiction.FEDERAL),
    /**
     * Canada Business Corporations Act: what a class's shares carry (s. 24), a federal corporation's as its province's
     * act has them.
     */
    CANADA_BUSINESS_CORPORATIONS_ACT("CBCA", Jurisdiction.FEDERAL),
    EMPLOYER_HEALTH_TAX_ACT("EHT Act", Province.ON),
    /** Taxation Act, 2007 (Ontario): its benefits paid with the federal ones (the Ontario child benefit, s. 104). */
    ONTARIO_TAXATION_ACT("Taxation Act, 2007", Province.ON),
    /** Ontario Guaranteed Annual Income Act: GAINS, Ontario's top-up for GIS recipients (the "increment", s. 3). */
    ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT("Guaranteed Annual Income Act", Province.ON),
    /** R.R.O. 1990, Reg. 874 under the Ontario Guaranteed Annual Income Act: private pension income (s. 1(1)). */
    ONTARIO_GUARANTEED_ANNUAL_INCOME_REGULATION("Reg. 874", Province.ON),
    ESTATE_ADMINISTRATION_TAX_ACT("Estate Administration Tax Act", Province.ON),
    /** Land Transfer Tax Act (Ontario): tax on conveyances of land (s. 2(1)) and first-time homebuyer refund (s. 9.2). */
    ONTARIO_LAND_TRANSFER_TAX_ACT("Land Transfer Tax Act", Province.ON),
    /**
     * Toronto Municipal Code Chapter 760: municipal land transfer tax on conveyances of land in the City of Toronto
     * (§§ 760-9.1, 760-9.2, 760-10) and first-time purchaser rebate (§ 760-60).
     */
    TORONTO_MUNICIPAL_LAND_TRANSFER_TAX("Toronto Municipal Code Ch. 760", Province.ON),
    /** O. Reg. 310/14 under the Estate Administration Tax Act, 1998: the Estate Information Return and when it is due. */
    ONTARIO_ESTATE_INFORMATION_REGULATION("O. Reg. 310/14", Province.ON),
    /** Estates Act (Ontario): the value of the estate an application for a grant discloses (s. 32), which probate is on. */
    ONTARIO_ESTATES_ACT("Estates Act", Province.ON),
    /** Succession Law Reform Act (Ontario): a will's gifts to a spouse revoked by a divorce or a separation (s. 17). */
    ONTARIO_SUCCESSION_LAW_REFORM_ACT("Succession Law Reform Act", Province.ON),
    /** Legislation Act, 2006 (Ontario): how a period of time counts its days (s. 89). */
    ONTARIO_LEGISLATION_ACT("Legislation Act, 2006", Province.ON),
    /** Family Law Act (Ontario): who is a spouse (s. 1(1)). */
    ONTARIO_FAMILY_LAW_ACT("Family Law Act", Province.ON),
    /**
     * Trustee Act (Ontario): who may act for a trust whose sole or last trustee has died, until new trustees are
     * appointed (s. 3(2)); a personal representative's office a trust (s. 1).
     */
    ONTARIO_TRUSTEE_ACT("Trustee Act", Province.ON),
    /** Business Corporations Act (Ontario): what a class's shares carry (s. 22), when a dividend is paid (s. 38). */
    ONTARIO_BUSINESS_CORPORATIONS_ACT("OBCA", Province.ON),
    /**
     * Insurance Act (Ontario), Part V: to whom a life insurance claim is payable where the beneficiary is gone (s. 194),
     * read by a hand check (docs/model/shares-at-death.md); no code cites it yet.
     */
    ONTARIO_INSURANCE_ACT("Insurance Act", Province.ON),
    /** R.R.O. 1990, Reg. 909 under the Pension Benefits Act (Ontario): an Ontario LIF's maximum (Schedule 1.1). */
    ONTARIO_PENSION_BENEFITS_REGULATION("Reg. 909", Province.ON),
    /** Canada Education Savings Act: Canada Education Savings Grant (s. 5) and Canada Learning Bond (s. 6). */
    CANADA_EDUCATION_SAVINGS_ACT("CESA", Jurisdiction.FEDERAL),
    /** Canada Education Savings Regulations (SOR/2005-151): CESG room, 16/17 rule, CLB and repayments. */
    CANADA_EDUCATION_SAVINGS_REGULATIONS("CESR", Jurisdiction.FEDERAL),
    /** Pension Benefits Standards Regulations (federal): a federal LIF's maximum. */
    PENSION_BENEFITS_STANDARDS_REGULATIONS("PBSR", Jurisdiction.FEDERAL),
    /**
     * Budget Implementation Act, 2004, No. 2 (S.C. 2005, c. 19): the non-capital loss carry-forward of 10 years, and
     * the losses it applies to (s. 20(1), (3)).
     */
    BUDGET_IMPLEMENTATION_ACT_2004_NO_2("S.C. 2005, c. 19", Jurisdiction.FEDERAL),
    /**
     * Budget Implementation Act, 2006 (S.C. 2006, c. 4): the non-capital loss carry-forward of 20 years, and the losses
     * it applies to (s. 57(1), (4)).
     */
    BUDGET_IMPLEMENTATION_ACT_2006("S.C. 2006, c. 4", Jurisdiction.FEDERAL);

    /** As it's cited short ("ITA", "CPP Regulations"): what a page shows before a section. */
    @Getter
    private final String title;

    /** Its province's; null for a federal act (a Province, which Error Prone knows is immutable). */
    private final @Nullable Province province;

    Act(String title, Jurisdiction jurisdiction) {
        this.title = title;
        this.province = jurisdiction.findProvince().orElse(null);
    }

    public Jurisdiction getJurisdiction() {
        return province != null ? province : Jurisdiction.FEDERAL;
    }
}
