package com.jagsits.financial.common.form;

import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.Province;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

public enum Form {
    /** The income tax and benefit return (federal tax is its Step 5). */
    T1("T1", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Federal amounts transferred from your spouse or common-law partner. */
    T1_SCHEDULE_2("T1 Schedule 2", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Capital gains (or losses). */
    T1_SCHEDULE_3("T1 Schedule 3", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Amounts for spouse or common-law partner and dependants. */
    T1_SCHEDULE_5("T1 Schedule 5", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Canada workers benefit. */
    T1_SCHEDULE_6("T1 Schedule 6", Issuer.CRA, Jurisdiction.FEDERAL),
    /** RRSP, PRPP and SPP contributions and transfers. */
    T1_SCHEDULE_7("T1 Schedule 7", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Canada Pension Plan contributions and overpayment. */
    T1_SCHEDULE_8("T1 Schedule 8", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Federal tuition amount and Canada training credit. */
    T1_SCHEDULE_11("T1 Schedule 11", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Donations and gifts. */
    T1_SCHEDULE_9("T1 Schedule 9", Issuer.CRA, Jurisdiction.FEDERAL),
    /** FHSA contributions, transfers, and activities (5000-S15). */
    T1_SCHEDULE_15("T1 Schedule 15", Issuer.CRA, Jurisdiction.FEDERAL),
    /** The Federal Worksheet (5000-D1): the T1's working lines, line 45200's refundable medical expense supplement. */
    T1_FEDERAL_WORKSHEET("Federal Worksheet", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Joint election to split pension income: the pensioner's split-pension amount and its maximum. */
    T1032("T1032", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Request for loss carryback: a year's own losses applied to the three years before. */
    T1A("T1A", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Alternative minimum tax. */
    T691("T691", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Child care expenses deduction. */
    T778("T778", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Federal foreign tax credits. */
    T2209("T2209", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Provincial or territorial foreign tax credit. */
    T2036("T2036", Issuer.CRA, Jurisdiction.FEDERAL),
    ON428("ON428", Issuer.CRA, Province.ON),
    /** Ontario amounts transferred from your spouse or common-law partner (Schedule ON(S2)). */
    ON_S2("ON(S2)", Issuer.CRA, Province.ON),
    /** Ontario tuition and education amounts (Schedule ON(S11)): the unused amounts claimed and carried forward. */
    ON_S11("ON(S11)", Issuer.CRA, Province.ON),
    /** Ontario's refundable credits (ON479), its CARE credit worked on Schedule ON479-A. */
    ON479("ON479", Issuer.CRA, Province.ON),
    /** The trust income tax and information return (a graduated rate estate's too). */
    T3("T3", Issuer.CRA, Jurisdiction.FEDERAL),
    /** A trust's dispositions of capital property (T3 Schedule 1), the capital losses transferred under s. 164(6). */
    T3_SCHEDULE_1("T3 Schedule 1", Issuer.CRA, Jurisdiction.FEDERAL),
    /** A trust's federal income tax. */
    T3_SCHEDULE_11("T3 Schedule 11", Issuer.CRA, Jurisdiction.FEDERAL),
    /** A trust's donations and gifts tax credit: the gifts claimed and the credit on them. */
    T3_SCHEDULE_11A("T3 Schedule 11A", Issuer.CRA, Jurisdiction.FEDERAL),
    /** A trust's minimum tax (Division E.1) and its carryover. */
    T3_SCHEDULE_12("T3 Schedule 12", Issuer.CRA, Jurisdiction.FEDERAL),
    /** A trust's investment income, carrying charges and the gross-up of the dividends it didn't designate. */
    T3_SCHEDULE_8("T3 Schedule 8", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Income allocations and designations to beneficiaries (T3 Schedule 9). */
    T3_SCHEDULE_9("T3 Schedule 9", Issuer.CRA, Jurisdiction.FEDERAL),
    T3ON("T3ON", Issuer.CRA, Province.ON),
    /** Statement of trust income allocations and designations: what a trust paid a beneficiary, by box. */
    T3_SLIP("T3 slip", Issuer.CRA, Jurisdiction.FEDERAL),
    /**
     * The corporation income tax return. It and each of its schedules here are in dollars: their fillable copies'
     * amount fields are whole dollars ({@code num{z,zzz,zzz,zz9}}), but for percentages and Schedule 500's Ontario
     * domestic factor, none an amount.
     */
    T2("T2", Issuer.CRA, Jurisdiction.FEDERAL),
    /**
     * Net income (loss) for income tax purposes (T2 Schedule 1): the financial statements' income with what the Act
     * doesn't deduct added back.
     */
    T2_SCHEDULE_1("T2 Schedule 1", Issuer.CRA, Jurisdiction.FEDERAL),
    /**
     * Tax calculation supplementary (T2 Schedule 5): each province's tax, credits and net tax payable, to T2 line 760.
     */
    T2_SCHEDULE_5("T2 Schedule 5", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Charitable donations and gifts (T2 Schedule 2): this year's, those carried forward and their limit. */
    T2_SCHEDULE_2("T2 Schedule 2", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Continuity of losses carried forward and request for a carryback (T2 Schedule 4). */
    T2_SCHEDULE_4("T2 Schedule 4", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Aggregate investment income and income eligible for the small business deduction (T2 Schedule 7). */
    T2_SCHEDULE_7("T2 Schedule 7", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Capital cost allowance (CCA) (T2 Schedule 8). */
    T2_SCHEDULE_8("T2 Schedule 8", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Related and associated corporations (T2 Schedule 9). */
    T2_SCHEDULE_9("T2 Schedule 9", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Shareholder information (T2 Schedule 50): shareholders holding 10% or more of common or preferred shares. */
    T2_SCHEDULE_50("T2 Schedule 50", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Balance sheet information (T2 Schedule 100, GIFI). */
    T2_SCHEDULE_100("T2 Schedule 100", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Income statement information (T2 Schedule 125, GIFI). */
    T2_SCHEDULE_125("T2 Schedule 125", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Agreement among associated CCPCs to allocate the business limit (T2 Schedule 23). */
    T2_SCHEDULE_23("T2 Schedule 23", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Taxable capital employed in Canada – large corporations (T2 Schedule 33). */
    T2_SCHEDULE_33("T2 Schedule 33", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Summary of dispositions of capital property (T2 Schedule 6). */
    T2_SCHEDULE_6("T2 Schedule 6", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Ontario corporation tax calculation (T2 Schedule 500). */
    T2_SCHEDULE_500("T2 Schedule 500", Issuer.CRA, Province.ON),
    /** General rate income pool (T2 Schedule 53). */
    T2_SCHEDULE_53("T2 Schedule 53", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Dividends received, taxable dividends paid and Part IV tax (T2 Schedule 3). */
    T2_SCHEDULE_3("T2 Schedule 3", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Part III.1 tax on excessive eligible dividend designations (T2 Schedule 55). */
    T2_SCHEDULE_55("T2 Schedule 55", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Request for capital dividend account balance verification (T2 Schedule 89). */
    T2_SCHEDULE_89("T2 Schedule 89", Issuer.CRA, Jurisdiction.FEDERAL),
    /**
     * Election for a capital dividend under subsection 83(2) (T2054): the dividend elected and each holder's share. In
     * dollars: its fillable copy's amount fields are whole dollars.
     */
    T2054("T2054", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Election on disposition of property by a taxpayer to a taxable Canadian corporation (T2057, ITA s. 85(1)). */
    T2057("T2057", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Foreign income verification statement (T1135, ITA s. 233.3). */
    T1135("T1135", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Statement of remuneration paid (employment income), by box. */
    T4("T4", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Statement of Pension, Retirement, Annuity, and Other Income (T4A), by box (RESP AIP box 040, EAP box 042). */
    T4A("T4A", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Additional Tax on Accumulated Income Payments from RESPs (Part X.5, 20% -> T1 line 41800). */
    T1172("T1172", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Individual Tax Return for RESP Excess Contributions (Part X.4, 1% a month). */
    T1E_OVP("T1E-OVP", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Statement of RRSP income, by box. */
    T4RSP("T4RSP", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Statement of income from a registered retirement income fund, by box. */
    T4RIF("T4RIF", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Statement of real estate rentals: its CCA schedule (Area A) and its recapture and terminal loss. */
    T776("T776", Issuer.CRA, Jurisdiction.FEDERAL),
    /**
     * Statement of business or professional activities: its CCA schedule (Area A), a recapture on line 8230 and a
     * terminal loss on line 9270.
     */
    T2125("T2125", Issuer.CRA, Jurisdiction.FEDERAL),
    /** The TFSA return (RC243): the taxes on a TFSA, the 1% a month on an excess among them. */
    RC243("RC243", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Excess TFSA amounts (RC243 Schedule A): the excess after each transaction, each month's highest. */
    RC243_SCHEDULE_A("RC243 Schedule A", Issuer.CRA, Jurisdiction.FEDERAL),
    /** First Home Savings Account Statement (T4FHSA), by box. */
    T4FHSA("T4FHSA", Issuer.CRA, Jurisdiction.FEDERAL),
    /** First Home Savings Account (FHSA) Return (RC728): the 1% a month on an excess FHSA amount. */
    RC728("RC728", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Excess FHSA amounts (RC728 Schedule A): the excess after each transaction, each month's highest and tax. */
    RC728_SCHEDULE_A("RC728 Schedule A", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Tax on split income: the split income (Part 1) and the tax on it. */
    T1206("T1206", Issuer.CRA, Jurisdiction.FEDERAL),
    /** The return for RRSP excess contributions: the 1% tax a month. */
    T1_OVP("T1-OVP", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Statement of investment income, by box. */
    T5("T5", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Return of investment income summary (T5 Summary). */
    T5_SUMMARY("T5 Summary", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Statement of Canada Pension Plan benefits, by box. */
    T4A_P("T4A(P)", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Statement of old age security, by box. */
    T4A_OAS("T4A(OAS)", Issuer.CRA, Jurisdiction.FEDERAL),
    /** The GST/HST return. */
    GST34("GST34", Issuer.CRA, Jurisdiction.FEDERAL),
    /** The GST/HST return filled out by the quick method, by its lines as RC4058 has them (Step 1 and 2 of 103). */
    GST34_QUICK_METHOD("GST34 (quick method)", Issuer.CRA, Jurisdiction.FEDERAL),
    /**
     * The federal personal tax credits return an employee gives their employer. In dollars: its fillable copy shows its
     * amounts as whole dollars ({@code num{z,zzz,zzz,zz9}}).
     */
    TD1("TD1", Issuer.CRA, Jurisdiction.FEDERAL),
    /** In dollars: its fillable copy's amount fields are whole dollars. */
    TD1ON("TD1ON", Issuer.CRA, Province.ON),
    /**
     * The payroll deductions formulas (Option 1), by their factors (A, T3, T1, ...): how an employer works out a pay's.
     * A guide, not a form filed: its factors are working figures it doesn't round; the pay period's tax, CPP, CPP2 and
     * EI it rounds to the cent (chapter 1, rounding procedures), so their lines say so.
     */
    T4127("T4127", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Income Tax Folio S3-F1-C1, Shareholder Loans and Debts, by its paragraphs: CRA's reading of s. 15(2) to (2.6). */
    CRA_FOLIO_S3_F1_C1("Folio S3-F1-C1", Issuer.CRA, Jurisdiction.FEDERAL),
    /** The statement of account for current source deductions, by its remittance voucher's boxes (T4001). */
    PD7A("PD7A", Issuer.CRA, Jurisdiction.FEDERAL),
    /** The employer's summary of its T4 slips for a year, by line (RC4120). */
    T4_SUMMARY("T4 Summary", Issuer.CRA, Jurisdiction.FEDERAL),
    /** Ontario's Employer Health Tax annual return, by its line (2272E). */
    ON_EHT_RETURN("EHT return", Issuer.PROVINCE, Province.ON),
    /**
     * Ontario's Associated Employers Exemption Allocation (2262E): what the group allocates each member, by column. In
     * dollars: its fillable copy's amount fields are whole dollars.
     */
    ON_EHT_ASSOCIATED_EMPLOYERS_ALLOCATION("EHT allocation", Issuer.PROVINCE, Province.ON),
    /** The CPP Statement of Contributions (My Service Canada Account), by its column. */
    CPP_STATEMENT_OF_CONTRIBUTIONS("Statement of Contributions", Issuer.ESDC, Jurisdiction.FEDERAL),
    /** The application for the OAS pension and the GIS (ISP-3550), by its question. */
    ISP_3550("ISP-3550", Issuer.ESDC, Jurisdiction.FEDERAL),
    /** The application for the Allowance or the Allowance for the Survivor (ISP-3008), by its question. */
    ISP_3008("ISP-3008", Issuer.ESDC, Jurisdiction.FEDERAL),
    /**
     * Ontario's Estate Information Return (9955E): the estate's assets by kind and its estate administration tax. Its
     * summary, the lines here, in dollars: "Enter Dollars only".
     */
    ON_ESTATE_INFORMATION_RETURN("Estate Information Return", Issuer.PROVINCE, Province.ON),
    /** The Ontario trillium benefit's application (5006-TG ON-BEN): a residence's costs and the credits applied for. */
    ON_BEN("ON-BEN", Issuer.CRA, Province.ON),
    /** Marital Status Change (RC65): the new status and the date it began, by its step. */
    RC65("RC65", Issuer.CRA, Jurisdiction.FEDERAL),
    /**
     * The Canada Child Benefit Application (RC66): the recipient's marital status and spouse, home address and, for each
     * child, the date they began living with the recipient (more than 60%, or 40% to 60% in shared custody).
     */
    RC66("RC66", Issuer.CRA, Jurisdiction.FEDERAL),
    /** The Home Buyers' Plan request to withdraw funds from an RRSP: the participant's questionnaire and the issuer's area. */
    T1036("T1036", Issuer.CRA, Jurisdiction.FEDERAL),
    /** The Lifelong Learning Plan request to withdraw funds from an RRSP: the participant's questions and the issuer's part. */
    RC96("RC96", Issuer.CRA, Jurisdiction.FEDERAL),
    /** The employee's election to stop contributing to the Canada Pension Plan, or revocation of it. */
    CPT30("CPT30", Issuer.CRA, Jurisdiction.FEDERAL),
    /** The pension adjustment reversal or correction slip: the year and the amount. */
    T10("T10", Issuer.CRA, Jurisdiction.FEDERAL);

    /** As the form names itself ("T1 Schedule 3", "T4A(P)"): what a page shows beside an amount's line. */
    @Getter
    private final String title;

    @Getter
    private final Issuer issuer;
    /** Its province's; null for a federal form (a Province, which Error Prone knows is immutable). */
    private final @Nullable Province province;

    Form(String title, Issuer issuer, Jurisdiction jurisdiction) {
        this.title = title;
        this.issuer = issuer;
        this.province = jurisdiction.findProvince().orElse(null);
    }

    /** Whose rules it reports: federal, or a province's (its own tax, filed with CRA). */
    public Jurisdiction getJurisdiction() {
        return province != null ? province : Jurisdiction.FEDERAL;
    }

    public enum Issuer {
        CRA,
        /** Employment and Social Development Canada (Service Canada). */
        ESDC,
        /** The form's own province, for a tax it administers itself. */
        PROVINCE
    }
}
