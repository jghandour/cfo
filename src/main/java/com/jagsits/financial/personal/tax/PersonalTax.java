package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Deflatable.deflateNullable;
import static com.jagsits.financial.common.form.Form.*;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InstalmentBases;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.ProvincialTuitionCarriedIn;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.*;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.Convergence;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * One person's federal and provincial tax for a year. Every form line is written (with each supporting schedule in its
 * own record when it applies); only internal working figures are omitted ({@code @JsonIgnore}).
 *
 * @param totalIncome                     with dividends grossed up
 * @param taxableCapitalGains             the inclusion rate × net gains, included in totalIncome; on the final return a
 *     net loss's taxable part, negative, as far as net income takes it
 * @param taxableDividends                grossed up, included in totalIncome
 * @param nonEligibleTaxableDividends     the non-eligible ones among them
 * @param medicalExpensesClaimed          the household's, by one person
 * @param allowableDonations              the household's, by one person: what federal tax can use, up to the net income
 *     limit
 * @param electedSplitPensionAmount       pension income the spouse elected to split to this person (T1032)
 * @param splitPensionDeduction           pension income this person elected to split to the spouse, deducted (T1032)
 * @param oasRecovery                     included in totalTax, and deducted from income
 * @param netCapitalLossDeduction         net capital losses of other years deducted (T1 line 25300): off taxable
 *     income, not net income, up to the year's taxable gains (on the final return, any income), by the rule never past
 *     net income, a claim given past it a non-capital loss of the year; null when none
 * @param netCapitalLossesClaimed         what line 25300 claims of the balances carried in, at the year's rate (the
 *     request's netCapitalLossesClaimed as the return filed it): line 25300 less the year's own loss claimed (s. 111(2))
 * @param netCapitalLossesApplied         by loss year, what comes off each balance carried in, at its rate: the claim,
 *     all of it, the oldest first (s. 111(3)(a)(i.1), (b)(ii)), of which the deduction is what s. 111(1.1) lets be
 *     deducted; what a loss carried back to the year is used by, its own loss year's
 * @param netCapitalLosses                carried forward at year end, one balance a loss year at its rate (the taxable
 *     part, keyed by the loss year as the request's are): those carried in less what the claim took of each, and the
 *     year's own net capital loss at the year's rate (less what the year claimed of it, s. 111(2))
 * @param netCapitalLossForYear           the year's own net capital loss less what the year claimed of it (s. 111(2)),
 *     at the year's rate (Schedule 3 line 19900): what may be carried back to the three years before (s. 111(1)(b), T1A
 *     amount R)
 * @param foreignNonBusinessIncomeTaxDeducted of foreignTaxDeduction, the part deducted under s. 20(12)
 * @param foreignTaxDeduction             foreign tax deducted from income: above 15% of foreign property income, and
 *     what the credits couldn't use (of line 23200)
 * @param shareholderLoanDeduction        what was repaid of a shareholder's loans that were income in an earlier year
 *     (of line 23200); null when none
 * @param terminalLossTransferred         the estate's terminal loss the final return deducts of a source with no income
 *     on the return (of line 23200: CRA's statement of the source not modelled; the rental property's is in line
 *     12600); null when none
 * @param taxableIncome                   totalIncome − rrspDeduction − carryingCharges − cppDeduction −
 *     foreignTaxDeduction − shareholderLoanDeduction − splitIncome (line 23200) − oasRecovery (net income) −
 *     supplementsDeduction − additionalDeductions − netCapitalLossDeduction − nonCapitalLossDeduction − northernResidentsDeduction (and union
 *     dues, support and the deductions a tax services office authorized, off net income: the payroll calculator's
 *     return)
 * @param northernResidentsDeduction      what's claimed (ITA s. 110.7(1)(b))
 * @param supplementsDeduction            the GIS and the Allowance in net income, taken off again (line 25000); null
 *     when none
 * @param additionalDeductions            line 25600: the U.S. social security benefits' treaty-exempt 15% (s.
 *     110(1)(f)(i)) and usSocialSecurityDeduction; null when none
 * @param usSocialSecurityDeduction       of additionalDeductions, s. 110(1)(h)'s 35%, which minimum tax adds back (s.
 *     127.52(1)(h)); null when none
 * @param nonCapitalLossDeduction         after the net capital losses, up to what's left of net income, a given claim
 *     whole (s. 111(1)(a)); null when none
 * @param nonCapitalLosses                carried forward at year end, one balance a loss year: those carried in less
 *     the deduction, oldest first, and the year's own (s. 111(8))
 * @param nonCapitalLossForYear           the year's own (s. 111(8)): what may be carried back to the three years
 *     before (s. 111(1)(a), T1A)
 * @param netCapitalLossCarryBackLimit    what the T1A's net capital lines may total: netCapitalLossForYear, at most the
 *     year's net capital loss without the capital losses the estate transfers (s. 164(6)(f))
 * @param nonCapitalLossCarryBackLimit    what the T1A's non-capital lines may total: nonCapitalLossForYear, at most the
 *     year's non-capital loss worked out again without the losses the estate transfers (s. 164(6)(f))
 * @param adjustedIncome                  net income as if split income weren't deducted (s. 20(1)(ww)): the person's
 *     part of s. 122.5(1)'s and s. 122.6's adjusted income
 * @param incomeBeforeChildCare           income as if nothing were deductible under s. 20(1)(ww), 60(v.1), 60(w) or
 *     63: what a province's credit on child care expenses reads of a supporting person's
 * @param splitIncome                     split income (TOSI), deducted (of line 23200)
 * @param federalTopUpCredit              s. 118(11), on its own line
 * @param basicFederalTax                 after the credits and the minimum tax carryover, before the foreign tax credit
 * @param federalTaxAfterCredits          line 40600 less lines 41000 to 41600 (none drawn), or where the minimum tax
 *     applies T691 Part 6 line 14 (line 40600 with minimumTax)
 * @param t691                            Form T691 Parts 1, 4 and 7 working lines (minimum amount zero in the year of
 *     death): Part 7's additional taxes carried forward seven years
 * @param minimumTax                      federal alternative minimum tax above regular tax (in federalTaxAfterCredits,
 *     T691 Part 5 line 11)
 * @param minimumTaxCarryoverApplied      minimum tax of earlier years recovered (already off federalTaxAfterCredits)
 * @param minimumTaxCarryoverRoom         what the carryover may take off (s. 120.2(1)(b)): the tax less the dividend
 *     tax credits, the split dividends' too, and the minimum amount, never below nil
 * @param marginalRate                    tax (including OAS recovery) on the next $100 of ordinary income
 * @param pensionSplitSearch              how the search for the couple's pension split ended (Convergence.NONE: no
 *     search)
 * @param foreignTaxSearch                how the rounds of the s. 20(12) deduction the return chose ended where they
 *     stopped short (T1Return#creditFirst); Convergence.NONE otherwise
 * @param workersBenefitAddBackSearch     how the rounds of s. 117(2.1)'s B in s. 126(7)'s and s. 127.5's bases ended
 *     where they stopped short (DefaultPersonalTaxEngine.filed); Convergence.NONE otherwise
 * @param t5Slips                         each T5 slip the dividends came on, by payer, its boxes 25, 26, 11 and 12
 *     worked: lines 12000 and 12010 are their taxable amounts and the T3 slips' (the split income's included), line
 *     40425 their credits (less the split income's, which its own tax takes); none where the request gave no slips
 * @param t3Slips                         each T3 slip a trust's dividends came on, its boxes 50, 51, 32 and 39 worked
 *     as the T5s' are; none where the request gave none
 * @param income                          the return's income lines as it placed them (T1 lines 10100 to 14600,
 *     Schedule 3's gains, the T5's foreign income and tax): what the total income is of
 * @param splitEligibleDividends          actual eligible dividends that are split income (TOSI), not in income's
 * @param splitNonEligibleDividends       actual other dividends that are split income, not in income's
 * @param splitOtherIncome                other income that is split income (s. 120.4(1) "split income" (c)), included
 *     in income's line 13000 and deducted on line 23200
 * @param rightsOrThingsTax               a final return's rights or things filed on a separate return instead (ITA s.
 *     70(2)): that return's tax, not in totalTax; none when they're on the final return or there are none
 * @param rightsOrThingsDonations         the gifts that separate return claims (its Schedule 9 line 34000) of those the
 *     final return leaves (s. 70(2)(c)); none where it claims none
 * @param rightsOrThingsCredits           that separate return's federal non-refundable credit amounts (its Schedule 1,
 *     T1 lines 30000 to 33500): what it claims of s. 118.93's listed lines beside the final return's federalCredits;
 *     none where there's no such return
 * @param rightsOrThingsProvincial        that separate return's provincial tax, its credit amounts (s. 118.93's
 *     counterpart, the province's) among its lines; none where there's no such return
 * @param rightsOrThingsClaims            that separate return's federal claims as filed (its spouse amount or amount
 *     for an eligible dependant, s. 70(2)(c)), for the elections written in; none where there's no such return
 * @param workersBenefit                  the Canada workers benefit and its disability supplement deemed paid
 *     (ITA s. 122.7(2), (3)), on the return of the one of a couple who claims the basic amount (s. 122.7(5)); none
 *     where nil
 * @param medicalExpenseSupplement        the refundable medical expense supplement deemed paid at the end of the year
 *     (ITA s. 122.51(2)), worked after the returns; none where nil
 * @param line45200Worksheet              the Federal Worksheet's lines for it; none where the person isn't an eligible
 *     individual or has nothing on lines 21500 and 33200
 * @param advancedWorkersBenefit          line 41500: the lesser of the year's benefit and the advances paid on account
 *     of its tax (ITA s. 117(2.1), s. 122.72(1)), Schedule 6 Step 4, worked as the returns are filed; none where nil
 */
@With
@Builder(toBuilder = true)
public record PersonalTax(
        @FormLine(form = T1, line = "15000", name = "Total income", precision = Precision.CENTS) @Nullable
        Money totalIncome,

        @FormLine(form = T1, line = "12700", name = "Taxable capital gains", precision = Precision.CENTS)
        @FormLine(
                form = T1_SCHEDULE_3,
                line = "19900",
                name = "Taxable capital gains (or net capital loss)",
                precision = Precision.CENTS)
        @FormLine(
                form = T1A,
                line = "Part 2 Taxable capital gains",
                name = "Taxable capital gains",
                precision = Precision.CENTS)
        @Nullable
        Money taxableCapitalGains,

        @FormLine(
                form = T1,
                line = "12000",
                name = "Taxable amount of dividends from taxable Canadian corporations",
                precision = Precision.CENTS)
        @FormLine(
                form = T1_FEDERAL_WORKSHEET,
                line = "12000 line 10",
                name = "Taxable amount of dividends (eligible and other than eligible)",
                precision = Precision.CENTS)
        @Nullable
        Money taxableDividends,

        @FormLine(
                form = T1,
                line = "12010",
                name = "Taxable amount of dividends other than eligible dividends",
                precision = Precision.CENTS)
        @FormLine(
                form = T1_FEDERAL_WORKSHEET,
                line = "12000 line 5",
                name = "Taxable amount of dividends (other than eligible)",
                precision = Precision.CENTS)
        Money nonEligibleTaxableDividends,

        @Nullable List<T5SlipLines> t5Slips,

        @Nullable List<T3SlipLines> t3Slips,

        @FormLine(form = T1, line = "20800", name = "RRSP deduction", precision = Precision.CENTS) @Nullable
        Money rrspDeduction,

        @FormLine(form = T1, line = "20805", name = "FHSA deduction", precision = Precision.CENTS) @Nullable
        Money fhsaDeduction,

        @FormLine(
                form = T1,
                line = "22100",
                name = "Carrying charges, interest expenses and other expenses",
                precision = Precision.CENTS)
        @FormLine(
                form = T1_FEDERAL_WORKSHEET,
                line = "22100 line 4",
                name = "Add lines 1 to 3",
                precision = Precision.CENTS)
        @Nullable
        Money carryingCharges,

        @Statute(act = Act.INCOME_TAX_ACT, section = "20(11)", name = "Foreign tax deduction")
        @Statute(act = Act.INCOME_TAX_ACT, section = "20(12)", name = "Foreign non-business income tax deduction")
        @Nullable
        Money foreignTaxDeduction,

        @Statute(act = Act.INCOME_TAX_ACT, section = "20(12)", name = "Foreign non-business income tax deduction")
        @Nullable
        Money foreignNonBusinessIncomeTaxDeducted,

        @Statute(act = Act.INCOME_TAX_ACT, section = "20(1)(j)", name = "Shareholder's loan repaid") @Nullable
        Money shareholderLoanDeduction,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "164(6)(d)",
                name = "Graduated rate estate's terminal loss carried back")
        @Nullable
        Money terminalLossTransferred,

        @FormLine(
                form = T1,
                line = "21200",
                name = "Annual union, professional, or like dues",
                precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 1 line 51",
                name = "Union, professional, or like dues",
                precision = Precision.CENTS)
        @Nullable
        Money unionDues,

        @FormLine(form = T1, line = "22000", name = "Support payments made", precision = Precision.CENTS) @Nullable
        Money supportPaymentsDeduction,

        @FormLine(
                form = T1,
                line = "22215",
                name = "Deduction for CPP or QPP enhanced contributions on employment income",
                precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 1 line 58",
                name = "Deduction for CPP or QPP enhanced contributions on employment income",
                precision = Precision.CENTS)
        @Nullable
        Money cppDeduction,

        @FormLine(
                form = T1,
                line = "22200",
                name = "Deduction for CPP or QPP contributions on self-employment income and other earnings",
                precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 1 line 57",
                name = "Deduction for CPP or QPP contributions on self-employment income and other earnings",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "60(e)", name = "CPP/QPP contributions on self-employed earnings")
        Money selfEmployedCppDeduction,

        @FormLine(
                form = T1,
                line = "42100",
                name = "CPP contributions payable on self-employment income and other earnings",
                precision = Precision.CENTS)
        Money selfEmployedCppPayable,

        @Nullable List<T2125Lines> businesses,

        boolean spouseAmountClaimed,

        @FormLine(
                form = T1,
                line = "33099",
                name = "Medical expenses for self, spouse or common-law partner, and children under 18",
                precision = Precision.CENTS)
        @Nullable
        Money medicalExpensesClaimed,

        @FormLine(
                form = T1_SCHEDULE_9,
                line = "34000",
                name = "Charitable donations up to the limit",
                precision = Precision.CENTS)
        @Nullable
        Money allowableDonations,

        // Line 11600 is income's (electedSplitPensionAmount there).
        @JsonIgnore @Planner Money electedSplitPensionAmount,

        @FormLine(
                form = T1,
                line = "21000",
                name = "Deduction for elected split-pension amount",
                precision = Precision.CENTS)
        Money splitPensionDeduction,

        @Nullable T1032Lines t1032,

        @FormLine(form = T1, line = "23500", name = "Social benefits repayment", precision = Precision.CENTS)
        @FormLine(form = T1, line = "42200", name = "Social benefits repayment", precision = Precision.CENTS)
        @FormLine(
                form = T1_FEDERAL_WORKSHEET,
                line = "23500 line 21",
                name = "Social benefits repayment",
                precision = Precision.CENTS)
        Money oasRecovery,

        @FormLine(form = T1, line = "23600", name = "Net income", precision = Precision.CENTS)
        @FormLine(
                form = T1_FEDERAL_WORKSHEET,
                line = "30000 line 3",
                name = "Amount from line 23600 of your return",
                precision = Precision.CENTS)
        @FormLine(
                form = T1_FEDERAL_WORKSHEET,
                line = "30100 line 2",
                name = "Amount from line 23600 of your return",
                precision = Precision.CENTS)
        @FormLine(form = T1_SCHEDULE_6, line = "7", name = "Net income", precision = Precision.CENTS)
        Money netIncome,

        @JsonIgnore
        @FormLine(form = T1206, line = "6", name = "TOSI-adjusted net income", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "122.6", name = "Adjusted income")
        Money adjustedIncome,

        @JsonIgnore @StatuteByJurisdiction(by = ProvincialTax.class, method = "tax")
        Money incomeBeforeChildCare,

        @FormLine(form = T1, line = "25000", name = "Other payments deduction", precision = Precision.CENTS)
        @FormLine(
                form = T1A,
                line = "Part 2 Other payments deduction",
                name = "Other payments deduction",
                precision = Precision.CENTS)
        @Nullable
        Money supplementsDeduction,

        @FormLine(form = T1, line = "25300", name = "Net capital losses of other years", precision = Precision.CENTS)
        @FormLine(
                form = T1A,
                line = "Part 2 Net capital losses of other years",
                name = "Net capital losses of other years",
                precision = Precision.CENTS)
        @Nullable
        Money netCapitalLossDeduction,

        @JsonIgnore @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
        Money netCapitalLossesClaimed,

        @JsonIgnore @Statute(act = Act.INCOME_TAX_ACT, section = "111(1.1)", name = "Net capital losses")
        Map<Year, Money> netCapitalLossesApplied,

        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
        Map<Year, Money> netCapitalLosses,

        @JsonIgnore
        @FormLine(
                form = T1A,
                line = "R",
                name = "Net capital loss available for carryback",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(8) \"net capital loss\"", name = "Net capital loss")
        Money netCapitalLossForYear,

        @FormLine(form = T1, line = "25200", name = "Non-capital losses of other years", precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 1 line 48",
                name = "Non-capital losses of other years",
                precision = Precision.CENTS)
        @Nullable
        Money nonCapitalLossDeduction,

        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
        Map<Year, Money> nonCapitalLosses,

        @JsonIgnore
        @FormLine(
                form = T1A,
                line = "L",
                name = "Total non-capital loss for the year available for carryback",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(8) \"non-capital loss\"", name = "Non-capital loss")
        Money nonCapitalLossForYear,

        @JsonIgnore
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "164(6)(f)",
                name = "Graduated rate estate's losses carried back, earlier years")
        Money netCapitalLossCarryBackLimit,

        @JsonIgnore
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "164(6)(f)",
                name = "Graduated rate estate's losses carried back, earlier years")
        Money nonCapitalLossCarryBackLimit,

        @FormLine(form = T1, line = "25500", name = "Northern residents deductions", precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 1 line 62",
                name = "Northern residents deductions",
                precision = Precision.CENTS)
        Money northernResidentsDeduction,

        @FormLine(form = T1, line = "25600", name = "Additional deductions", precision = Precision.CENTS) @Nullable
        Money additionalDeductions,

        @Statute(act = Act.INCOME_TAX_ACT, section = "110(1)(h)", name = "U.S. social security benefits") @Nullable
        Money usSocialSecurityDeduction,

        @FormLine(form = T1, line = "26000", name = "Taxable income", precision = Precision.CENTS)
        Money taxableIncome,

        @FormLine(form = T1206, line = "68360", name = "Total split income", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "20(1)(ww)", name = "Split income")
        @Nullable
        Money splitIncome,

        @FormLine(form = T1, line = "76", name = "Federal tax on taxable income", precision = Precision.CENTS)
        Money federalTaxOnTaxableIncome,

        @FormLine(form = T1, line = "40424", name = "Federal tax on split income", precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 8 line 5",
                name = "Federal tax on split income from Form T1206",
                precision = Precision.CENTS)
        Money federalSplitIncomeTax,

        @Nullable T1206Lines t1206,

        @OnForm(T1) CreditAmounts federalCredits,

        @FormLine(
                form = T1,
                line = "33800",
                name = "Federal non-refundable tax credits at the lowest rate",
                precision = Precision.CENTS)
        @FormLine(
                form = T1_FEDERAL_WORKSHEET,
                line = "34990 line 1",
                name = "Amount from line 33800 of your return",
                precision = Precision.CENTS)
        Money federalCreditsAtRate,

        @FormLine(form = T1, line = "34990", name = "Top-up tax credit", precision = Precision.CENTS)
        @FormLine(
                form = T1_FEDERAL_WORKSHEET,
                line = "34990 line 7",
                name = "Top-up tax credit",
                precision = Precision.CENTS)
        Money federalTopUpCredit,

        @FormLine(form = T1, line = "34900", name = "Donations and gifts", precision = Precision.CENTS)
        Money federalDonationCredit,

        @Nullable Schedule2Lines schedule2,

        @Nullable Schedule6Lines schedule6,

        @Nullable Schedule8Lines schedule8,

        @Nullable Schedule9Lines schedule9,

        @Nullable Schedule11Lines schedule11,

        @Nullable T2209Lines t2209,

        @Nullable T778Lines t778,

        @FormLine(form = T1, line = "40425", name = "Federal dividend tax credit", precision = Precision.CENTS)
        @FormLine(
                form = T1_FEDERAL_WORKSHEET,
                line = "40425 line 9",
                name = "Federal dividend tax credit",
                precision = Precision.CENTS)
        @FormLine(form = T691, line = "Part 2 line 3", name = "Dividend tax credit", precision = Precision.CENTS)
        Money federalDividendTaxCredit,

        @FormLine(form = T1, line = "42900", name = "Basic federal tax", precision = Precision.CENTS)
        @FormLine(form = T691, line = "Part 2 line 7", name = "Basic federal tax", precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 3 line 1",
                name = "Basic federal tax from Part 2",
                precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 6 line 1",
                name = "Basic federal tax from Part 2 (Part 6)",
                precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 7 line 2",
                name = "Basic federal tax from Part 2 (Part 7)",
                precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 7 line 8",
                name = "Regular tax before foreign tax credit",
                precision = Precision.CENTS)
        Money basicFederalTax,

        @FormLine(form = T1, line = "40500", name = "Federal foreign tax credit", precision = Precision.CENTS)
        @FormLine(form = T691, line = "Part 3 line 7", name = "Federal foreign tax credit", precision = Precision.CENTS)
        Money federalForeignTaxCredit,

        @FormLine(form = T1, line = "41800", name = "Special taxes", precision = Precision.CENTS)
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "204.94(2)",
                name = "Additional tax on accumulated income payments")
        @Nullable
        Money respAipAdditionalTax,

        @FormLine(form = T1, line = "41700", name = "Line 134 minus line 138", precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "67930",
                name = "Federal tax payable under alternative minimum tax",
                precision = Precision.CENTS)
        Money federalTaxAfterCredits,

        Provincial provincial,

        @JsonIgnore @StatuteByJurisdiction(by = ProvincialTax.class, method = "instalmentBase") @Nullable
        Money provincialInstalmentBase,

        T691Lines t691,

        @FormLine(
                form = T691,
                line = "Part 5 line 11",
                name = "Additional tax for minimum tax purposes",
                precision = Precision.CENTS)
        @Nullable
        Money minimumTax,

        @FormLine(form = T1, line = "40427", name = "Minimum tax carryover", precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 2 line 6",
                name = "Minimum tax carryover applied from Part 8",
                precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 8 line 12",
                name = "Minimum tax carryover applied",
                precision = Precision.CENTS)
        @Nullable
        Money minimumTaxCarryoverApplied,

        @FormLine(
                form = T691,
                line = "Part 8 line 11",
                name = "Maximum carryover that can be applied",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.2(1)(b)", name = "Minimum tax carry-over")
        @JsonIgnore
        Money minimumTaxCarryoverRoom,

        @Planner Rate marginalRate,
        @JsonIgnore TablesUsed tables,
        @JsonIgnore Convergence pensionSplitSearch,
        @JsonIgnore Convergence foreignTaxSearch,
        @JsonIgnore Convergence workersBenefitAddBackSearch,

        @Statute(act = Act.INCOME_TAX_ACT, section = "70(2)", name = "Rights or things return") @Nullable
        Money rightsOrThingsTax,

        @Statute(act = Act.INCOME_TAX_ACT, section = "70(2)", name = "Rights or things return") @Nullable
        Money rightsOrThingsDonations,

        @Statute(act = Act.INCOME_TAX_ACT, section = "110(1)(f)", name = "Deductions for payments") @Nullable
        Money rightsOrThingsOtherPaymentsDeduction,

        @Statute(act = Act.INCOME_TAX_ACT, section = "110(1)(f)", name = "Deductions for payments") @Nullable
        Money rightsOrThingsTreatyExemptDeduction,

        @Statute(act = Act.INCOME_TAX_ACT, section = "110(1)(h)", name = "U.S. social security benefits") @Nullable
        Money rightsOrThingsUsSocialSecurityDeduction,

        @OnForm(T1) @Nullable CreditAmounts rightsOrThingsCredits,

        @Nullable Provincial rightsOrThingsProvincial,

        @JsonIgnore @Statute(act = Act.INCOME_TAX_ACT, section = "70(2)", name = "Rights or things return")
        TaxpayerIncome.@Nullable Claims rightsOrThingsClaims,

        @Nullable T1Income income,

        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"split income\"", name = "Split income") @Nullable
        Money splitEligibleDividends,

        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"split income\"", name = "Split income") @Nullable
        Money splitNonEligibleDividends,

        @FormLine(form = T1206, line = "3", name = "All other split income", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"split income\"", name = "Split income")
        @Nullable
        Money splitOtherIncome,

        @FormLine(form = T1, line = "21400", name = "Child care expenses", precision = Precision.CENTS)
        @FormLine(form = T691, line = "Part 1 line 52", name = "Child care expenses", precision = Precision.CENTS)
        @Nullable
        Money childCareDeduction,

        @FormLine(form = T1, line = "21500", name = "Disability supports deduction", precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 1 line 55",
                name = "Disability supports deduction",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "64", name = "Disability supports deduction")
        @Nullable
        Money disabilitySupportsDeduction,

        @FormLine(form = T1, line = "21900", name = "Moving expenses", precision = Precision.CENTS)
        @FormLine(form = T691, line = "Part 1 line 56", name = "Moving expenses deduction", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "62(1)", name = "Moving expenses")
        @Nullable
        Money movingExpenses,

        @FormLine(form = T1, line = "22900", name = "Other employment expenses", precision = Precision.CENTS)
        @FormLine(form = T691, line = "Part 1 line 69", name = "Other employment expenses", precision = Precision.CENTS)
        @Nullable
        Money employmentExpenses,

        @FormLine(form = T1, line = "45300", name = "Canada workers benefit (CWB)", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "122.7(2)", name = "Canada workers benefit")
        @Statute(act = Act.INCOME_TAX_ACT, section = "122.7(3)", name = "Canada workers benefit disability supplement")
        @Nullable
        Money workersBenefit,

        @FormLine(
                form = T1,
                line = "41500",
                name = "Advanced Canada workers benefit (ACWB)",
                precision = Precision.CENTS)
        @FormLine(form = T1206, line = "9", name = "Amount from line 41500 of your return", precision = Precision.CENTS)
        @FormLine(
                form = T1206,
                line = "28",
                name = "Amount from line 41500 of your return (line 28)",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "122.72(1)", name = "Canada workers benefit advance payments")
        @Nullable
        Money advancedWorkersBenefit,

        @FormLine(
                form = T1,
                line = "45200",
                name = "Refundable medical expense supplement",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "122.51(2)", name = "Deemed payment on account of tax")
        @Nullable
        Money medicalExpenseSupplement,

        @Nullable MedicalExpenseSupplementLines line45200Worksheet)
        implements Deflatable<PersonalTax> {

    public PersonalTax {
        // marginalRate comes from a second run with $100 more income, so the engine adds it after the first.
        requireNonNull(nonEligibleTaxableDividends);
        t5Slips = t5Slips == null ? null : List.copyOf(t5Slips);
        t3Slips = t3Slips == null ? null : List.copyOf(t3Slips);
        requireNonNull(electedSplitPensionAmount);
        requireNonNull(splitPensionDeduction);
        requireNonNull(selfEmployedCppDeduction);
        requireNonNull(selfEmployedCppPayable);
        businesses = businesses == null || businesses.isEmpty() ? null : List.copyOf(businesses);
        requireNonNull(netIncome);
        requireNonNull(adjustedIncome);
        requireNonNull(incomeBeforeChildCare);
        requireNonNull(northernResidentsDeduction);
        requireNonNull(taxableIncome);
        requireNonNull(netCapitalLossesClaimed);
        netCapitalLossesApplied = Maps.copyOf(netCapitalLossesApplied);
        netCapitalLosses = Maps.copyOf(netCapitalLosses);
        requireNonNull(netCapitalLossForYear);
        nonCapitalLosses = Maps.copyOf(nonCapitalLosses);
        requireNonNull(nonCapitalLossForYear);
        requireNonNull(netCapitalLossCarryBackLimit);
        requireNonNull(nonCapitalLossCarryBackLimit);
        requireNonNull(federalTaxOnTaxableIncome);
        requireNonNull(federalSplitIncomeTax);
        requireNonNull(federalCredits);
        requireNonNull(federalCreditsAtRate);
        requireNonNull(federalTopUpCredit);
        requireNonNull(federalDonationCredit);
        requireNonNull(minimumTaxCarryoverRoom);
        requireNonNull(federalDividendTaxCredit);
        requireNonNull(basicFederalTax);
        requireNonNull(federalForeignTaxCredit);
        requireNonNull(federalTaxAfterCredits);
        requireNonNull(provincial);
        requireNonNull(oasRecovery);
        requireNonNull(t691);
        requireNonNull(tables);
        requireNonNull(pensionSplitSearch);
        requireNonNull(foreignTaxSearch);
        requireNonNull(workersBenefitAddBackSearch);
    }

    /**
     * The year's instalment bases, one a tax: Part I's (Reg. 5300: its tax, line 41500 in it by s. 117(2.1), nothing
     * deemed paid under s. 120(2) in a province with a collection agreement), Part I.2's (s. 180.2(6)), Part X.5's (s.
     * 204.94(4)) and the province's under its own rule. This return's alone: a s. 70(2) return is another person's.
     */
    @JsonIgnore
    public InstalmentBases instalmentBases() {
        return InstalmentBases.builder()
                .partI(federalTaxBeforeSpecialTaxes())
                .partI2(oasRecovery)
                .partX5(specialTaxes())
                .provincial(provincialInstalmentBase == null ? provincial.total() : provincialInstalmentBase)
                .build();
    }

    @JsonIgnore
    @FormLine(
            form = T1206,
            line = "30",
            name = "Greater of federal tax on split income floor and regular federal tax",
            precision = Precision.CENTS)
    public Money federalTaxBeforeSpecialTaxes() {
        return federalTaxAfterCredits.plus(advancedWorkersBenefitAddBack());
    }

    @JsonIgnore
    @FormLine(
            form = T691,
            line = "Part 2 line 5",
            name = "Tax payable before minimum tax carryover",
            precision = Precision.CENTS)
    @FormLine(
            form = T691,
            line = "Part 8 line 2",
            name = "Tax payable before minimum tax carryover from Part 2",
            precision = Precision.CENTS)
    public Money taxPayableBeforeMinimumTaxCarryover() {
        return federalTaxWithSplitIncome()
                .minus(federalNonRefundableCredits())
                .minus(federalDividendTaxCredit)
                .atLeastZero();
    }

    /**
     * s. 156.1(1)'s A + B − C − E: the taxes of Parts I (line 41500 with it, s. 117(2.1)), I.2 and X.5 and the
     * province's (line 43500 without line 42100: CPP contributions aren't tax), less the tax deducted, and less, by
     * (1.1)(b), the credits relating to them that are payable by the balance-due day: lines 45300, 45200 and the
     * province's (line 47900). This return's alone: a s. 70(2) return is another person's (s. 70(2)(a)). Never below
     * nil (s. 257: a formula's negative amount is nil), so a year whose credits pass its tax asks no reminder of later
     * years more, whatever the province's base (its own Act's, which may be negative).
     *
     * @param taxDeducted line 43700
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "156.1(1) \"net tax owing\"", name = "Net tax owing")
    @Statute(act = Act.INCOME_TAX_ACT, section = "156.1(1.1)", name = "Net tax owing")
    public Money netTaxOwing(Money taxDeducted) {
        return totalTax()
                .minus(selfEmployedCppPayable)
                .minus(taxDeducted)
                .minus(paymentsDeemed().total())
                .atLeastZero();
    }

    @JsonProperty
    @FormLine(form = T1, line = "42000", name = "Net federal tax", precision = Precision.CENTS)
    public Money netFederalTax() {
        return federalTaxBeforeSpecialTaxes().plus(specialTaxes());
    }

    @JsonProperty
    @FormLine(form = T1, line = "43500", name = "Total payable", precision = Precision.CENTS)
    public Money totalTax() {
        return netFederalTax()
                .plus(selfEmployedCppPayable)
                .plus(provincial.total())
                .plus(oasRecovery);
    }

    /** Its parts by their provisions; none where nil. */
    @JsonProperty
    @FormLine(form = T1, line = "23200", name = "Other deductions", precision = Precision.CENTS)
    public @Nullable Money otherDeductions() {
        Money total = sumOf(splitIncome, foreignTaxDeduction, shareholderLoanDeduction, terminalLossTransferred);
        return total.isZero() ? null : total;
    }

    @JsonProperty
    @FormLine(form = T1, line = "23300", name = "Add lines 35 to 52", precision = Precision.CENTS)
    public Money netIncomeDeductions() {
        return sumOf(
                rrspDeduction,
                fhsaDeduction,
                splitPensionDeduction,
                unionDues,
                childCareDeduction,
                disabilitySupportsDeduction,
                movingExpenses,
                supportPaymentsDeduction,
                carryingCharges,
                cppDeduction,
                selfEmployedCppDeduction,
                employmentExpenses,
                otherDeductions());
    }

    /** Negative where the deductions pass total income. */
    @JsonProperty
    @FormLine(form = T1, line = "23400", name = "Net income before adjustments", precision = Precision.CENTS)
    @FormLine(
            form = T1_FEDERAL_WORKSHEET,
            line = "23500 line 6",
            name = "Net income before adjustments from line 23400 of your return",
            precision = Precision.CENTS)
    @FormLine(
            form = T1_FEDERAL_WORKSHEET,
            line = "25000 line 1",
            name = "Amount from line 23400 of your return",
            precision = Precision.CENTS)
    public Money netIncomeBeforeAdjustments() {
        return sumOf(totalIncome).minus(netIncomeDeductions());
    }

    @JsonProperty
    @FormLine(form = T1, line = "25700", name = "Add lines 58 to 67", precision = Precision.CENTS)
    public Money taxableIncomeDeductions() {
        return sumOf(
                supplementsDeduction,
                nonCapitalLossDeduction,
                netCapitalLossDeduction,
                northernResidentsDeduction,
                additionalDeductions);
    }

    @JsonProperty
    @FormLine(form = T1, line = "40400", name = "Line 119 plus line 120", precision = Precision.CENTS)
    @FormLine(form = T691, line = "Part 2 line 1", name = "Federal tax from line 40400", precision = Precision.CENTS)
    public Money federalTaxWithSplitIncome() {
        return federalTaxOnTaxableIncome.plus(federalSplitIncomeTax);
    }

    /** Line 42900 less line 40500: no surtax on income earned outside Canada, recapture or logging credit is drawn. */
    @JsonProperty
    @FormLine(form = T1, line = "40600", name = "Federal tax", precision = Precision.CENTS)
    @FormLine(form = T1206, line = "25", name = "Amount from line 40600 of your return", precision = Precision.CENTS)
    @FormLine(form = T691, line = "Part 3 line 10", name = "Federal tax payable", precision = Precision.CENTS)
    @FormLine(
            form = T691,
            line = "Part 3 line 15",
            name = "Regular net federal tax payable",
            precision = Precision.CENTS)
    public Money federalTax() {
        return basicFederalTax.minus(federalForeignTaxCredit).atLeastZero();
    }

    /** The lines given, a line left out nil. */
    private static Money sumOf(@Nullable Money... lines) {
        Money total = Money.ZERO;
        for (Money line : lines) {
            if (line != null) {
                total = total.plus(line);
            }
        }
        return total;
    }

    /** Line 41500 (s. 117(2.1)); nil where none. */
    @JsonIgnore
    public Money advancedWorkersBenefitAddBack() {
        return advancedWorkersBenefit == null ? Money.ZERO : advancedWorkersBenefit;
    }

    private Money specialTaxes() {
        return respAipAdditionalTax == null ? Money.ZERO : respAipAdditionalTax;
    }

    /**
     * Part of {@link #totalTax()} that non-refundable credits cannot reduce and that never falls as taxable income
     * rises (Part I.2 OAS recovery, s. 180.2, and any province's non-decreasing floor on taxable income).
     */
    @JsonIgnore
    public Money nonDecreasingTaxFloor() {
        return oasRecovery.plus(provincial.nonDecreasingTaxFloor());
    }

    /** Line 43500 without line 42100's CPP contributions, which are no tax, over taxable income. */
    @Planner
    @JsonProperty
    public Rate averageRate() {
        return taxableIncome.isPositive()
                ? Rate.of(totalTax().minus(selfEmployedCppPayable).ratioTo(taxableIncome))
                : Rate.ZERO;
    }

    /**
     * The relief the return gives the foreign tax, for the s. 20(12) rule's room
     * ({@link PersonalTaxPolicy.ForeignTaxDeduction#CREDIT_FIRST}, the owner's convention, 2026-11-29): the province's
     * credit and the federal part, line 40500's credit (s. 126(1)) or, where the minimum tax applies (T691 Part 5 line
     * 11 positive: the tax is determined under s. 127.5), the special foreign tax credit (s. 127.54(2), T691 Part 4
     * line 11), the relief that tax gives.
     */
    Money foreignTaxRelief() {
        Money federalPart = minimumTaxApplies() ? t691.specialForeignTaxCredit() : federalForeignTaxCredit;
        return federalPart.plus(provincial.foreignTaxCredit());
    }

    /** Whether the minimum tax applies (T691 Part 5 line 11 positive: the tax is determined under s. 127.5). */
    boolean minimumTaxApplies() {
        return minimumTax != null && minimumTax.isPositive();
    }

    /**
     * The federal dividend tax credit past the tax it's taken from (Schedule 1's order: the tax on taxable income less
     * the credits before it, excluding the split dividends' credit used against line 40424), which the GIS's income
     * counts (d).
     */
    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "2", name = "Income")
    @JsonProperty
    public Money unusedDividendTaxCredit() {
        Money splitDtc = t1206 == null ? Money.ZERO : t1206.dividendTaxCredit();
        return federalDividendTaxCredit
                .minus(splitDtc)
                .atLeastZero()
                .minus(federalTaxOnTaxableIncome
                        .minus(federalCreditsAtRate)
                        .minus(federalTopUpCredit)
                        .minus(federalDonationCredit)
                        .atLeastZero())
                .atLeastZero();
    }

    /**
     * Pension income received from the spouse (+) or given to them (−).
     */
    @Planner
    @JsonProperty
    public Money pensionSplit() {
        return electedSplitPensionAmount.minus(splitPensionDeduction);
    }

    @JsonProperty
    @FormLine(form = T1, line = "35000", name = "Total federal non-refundable tax credits", precision = Precision.CENTS)
    @FormLine(
            form = T691,
            line = "Part 2 line 2",
            name = "Total non-refundable tax credits",
            precision = Precision.CENTS)
    public Money federalNonRefundableCredits() {
        return federalCreditsAtRate.plus(federalDonationCredit).plus(federalTopUpCredit);
    }

    public Optional<Money> findAllowableDonations() {
        return Optional.ofNullable(allowableDonations);
    }

    public Optional<Money> findMinimumTax() {
        return Optional.ofNullable(minimumTax);
    }

    public Optional<Money> findMinimumTaxCarryoverApplied() {
        return Optional.ofNullable(minimumTaxCarryoverApplied);
    }

    public Optional<Money> findRightsOrThingsTax() {
        return Optional.ofNullable(rightsOrThingsTax);
    }

    public Optional<Money> findRightsOrThingsDonations() {
        return Optional.ofNullable(rightsOrThingsDonations);
    }

    public Optional<Money> findRightsOrThingsOtherPaymentsDeduction() {
        return Optional.ofNullable(rightsOrThingsOtherPaymentsDeduction);
    }

    public Optional<Money> findRightsOrThingsTreatyExemptDeduction() {
        return Optional.ofNullable(rightsOrThingsTreatyExemptDeduction);
    }

    public Optional<Money> findRightsOrThingsUsSocialSecurityDeduction() {
        return Optional.ofNullable(rightsOrThingsUsSocialSecurityDeduction);
    }

    /**
     * The person's tax for the year on every return filed for them: totalTax and, with a separate return of rights or
     * things, that return's (s. 70(2)), which the deceased owes beside the final return's.
     */
    @JsonIgnore
    public Money everyReturnsTax() {
        return rightsOrThingsTax == null ? totalTax() : totalTax().plus(rightsOrThingsTax);
    }

    /**
     * Deemed paid at the end of the year (s. 122.7(2), (3)): off the balance (T1 Step 6), not the tax; nil where none.
     */
    @JsonIgnore
    public Money workersBenefitDeemedPaid() {
        return workersBenefit == null ? Money.ZERO : workersBenefit;
    }

    /** Deemed paid at the end of the year (s. 122.51(2)): off the balance (T1 Step 6), not the tax; nil where none. */
    @JsonIgnore
    public Money medicalExpenseSupplementDeemedPaid() {
        return medicalExpenseSupplement == null ? Money.ZERO : medicalExpenseSupplement;
    }

    /**
     * Every payment the year's returns deem paid on account of its tax (T1 lines 45300, 45200 and the province's
     * refundable credits, line 47900): what the least-tax choices take off the tax (docs/model/personal-tax.md,
     * Conventions).
     */
    @JsonIgnore
    public PaymentsDeemed paymentsDeemed() {
        return PaymentsDeemed.builder()
                .workersBenefit(workersBenefitDeemedPaid())
                .medicalExpenseSupplement(medicalExpenseSupplementDeemedPaid())
                .provincialCredits(provincial().refundableCredits())
                .build();
    }

    public Optional<CreditAmounts> findRightsOrThingsCredits() {
        return Optional.ofNullable(rightsOrThingsCredits);
    }

    /** Of it, the disability supplement (s. 122.7(3), Schedule 6 line 40); nil where none. */
    @JsonIgnore
    public Money workersBenefitDisabilitySupplement() {
        return schedule6 == null ? Money.ZERO : schedule6.disabilitySupplement();
    }

    public Optional<Money> findNetCapitalLossDeduction() {
        return Optional.ofNullable(netCapitalLossDeduction);
    }

    public Optional<Money> findNonCapitalLossDeduction() {
        return Optional.ofNullable(nonCapitalLossDeduction);
    }

    public Optional<Money> findTaxableCapitalGains() {
        return Optional.ofNullable(taxableCapitalGains);
    }

    public Optional<Money> findForeignTaxDeduction() {
        return Optional.ofNullable(foreignTaxDeduction);
    }

    public Optional<Money> findForeignNonBusinessIncomeTaxDeducted() {
        return Optional.ofNullable(foreignNonBusinessIncomeTaxDeducted);
    }

    /** Line 23400 with split income added back (before s. 60(w) OAS recovery). */
    @JsonIgnore
    @FormLine(
            form = T1_FEDERAL_WORKSHEET,
            line = "23500 line 15",
            name = "Adjusted net income",
            precision = Precision.CENTS)
    @FormLine(
            form = T1_FEDERAL_WORKSHEET,
            line = "25000 line 9",
            name = "Line 5 plus line 8",
            precision = Precision.CENTS)
    public Money adjustedIncomeBeforeRecovery() {
        return adjustedIncome.plus(oasRecovery);
    }

    /** Reflects Step 6's CPP overpayment (T1 line 44800, Schedule 8) on this return's Schedule 8. */
    public PersonalTax withStep6Lines(Money cppOverpayment) {
        if (!cppOverpayment.isPositive()) {
            return this;
        }
        return toBuilder()
                .schedule8(
                        schedule8 == null
                                ? Schedule8Lines.builder()
                                        .baseContributions(Money.ZERO)
                                        .enhancedDeduction(Money.ZERO)
                                        .overpayment(cppOverpayment)
                                        .build()
                                : schedule8.toBuilder()
                                        .overpayment(cppOverpayment)
                                        .build())
                .build();
    }

    /** Line 41500 and Schedule 6's line for it, from the filing ({@code addBack} nil: none). */
    PersonalTax withAdvancedWorkersBenefit(Money addBack) {
        if (!addBack.isPositive()) {
            return this;
        }
        return toBuilder()
                .advancedWorkersBenefit(addBack)
                .schedule6(
                        schedule6 == null
                                ? null
                                : schedule6.toBuilder()
                                        .advancedWorkersBenefit(addBack)
                                        .build())
                .build();
    }

    @Override
    public PersonalTax deflate(Factor inflationFactor) {
        return toBuilder()
                .rightsOrThingsTax(deflateNullable(rightsOrThingsTax, inflationFactor))
                .rightsOrThingsDonations(deflateNullable(rightsOrThingsDonations, inflationFactor))
                .rightsOrThingsOtherPaymentsDeduction(
                        deflateNullable(rightsOrThingsOtherPaymentsDeduction, inflationFactor))
                .rightsOrThingsTreatyExemptDeduction(
                        deflateNullable(rightsOrThingsTreatyExemptDeduction, inflationFactor))
                .rightsOrThingsUsSocialSecurityDeduction(
                        deflateNullable(rightsOrThingsUsSocialSecurityDeduction, inflationFactor))
                .rightsOrThingsCredits(deflateNullable(rightsOrThingsCredits, inflationFactor))
                .rightsOrThingsProvincial(
                        rightsOrThingsProvincial == null ? null : rightsOrThingsProvincial.deflate(inflationFactor))
                .income(income == null ? null : income.deflate(inflationFactor))
                .splitEligibleDividends(deflateNullable(splitEligibleDividends, inflationFactor))
                .splitNonEligibleDividends(deflateNullable(splitNonEligibleDividends, inflationFactor))
                .splitOtherIncome(deflateNullable(splitOtherIncome, inflationFactor))
                .childCareDeduction(deflateNullable(childCareDeduction, inflationFactor))
                .disabilitySupportsDeduction(deflateNullable(disabilitySupportsDeduction, inflationFactor))
                .movingExpenses(deflateNullable(movingExpenses, inflationFactor))
                .employmentExpenses(deflateNullable(employmentExpenses, inflationFactor))
                .workersBenefit(deflateNullable(workersBenefit, inflationFactor))
                .advancedWorkersBenefit(deflateNullable(advancedWorkersBenefit, inflationFactor))
                .medicalExpenseSupplement(deflateNullable(medicalExpenseSupplement, inflationFactor))
                .line45200Worksheet(deflateNullable(line45200Worksheet, inflationFactor))
                .totalIncome(deflateNullable(totalIncome, inflationFactor))
                .taxableCapitalGains(deflateNullable(taxableCapitalGains, inflationFactor))
                .taxableDividends(deflateNullable(taxableDividends, inflationFactor))
                .nonEligibleTaxableDividends(nonEligibleTaxableDividends.deflate(inflationFactor))
                .t5Slips(
                        t5Slips == null
                                ? null
                                : t5Slips.stream()
                                        .map(slip -> slip.deflate(inflationFactor))
                                        .toList())
                .t3Slips(
                        t3Slips == null
                                ? null
                                : t3Slips.stream()
                                        .map(slip -> slip.deflate(inflationFactor))
                                        .toList())
                .rrspDeduction(deflateNullable(rrspDeduction, inflationFactor))
                .fhsaDeduction(deflateNullable(fhsaDeduction, inflationFactor))
                .carryingCharges(deflateNullable(carryingCharges, inflationFactor))
                .foreignTaxDeduction(deflateNullable(foreignTaxDeduction, inflationFactor))
                .foreignNonBusinessIncomeTaxDeducted(
                        deflateNullable(foreignNonBusinessIncomeTaxDeducted, inflationFactor))
                .shareholderLoanDeduction(deflateNullable(shareholderLoanDeduction, inflationFactor))
                .terminalLossTransferred(deflateNullable(terminalLossTransferred, inflationFactor))
                .unionDues(deflateNullable(unionDues, inflationFactor))
                .supportPaymentsDeduction(deflateNullable(supportPaymentsDeduction, inflationFactor))
                .cppDeduction(deflateNullable(cppDeduction, inflationFactor))
                .selfEmployedCppDeduction(selfEmployedCppDeduction.deflate(inflationFactor))
                .selfEmployedCppPayable(selfEmployedCppPayable.deflate(inflationFactor))
                .businesses(
                        businesses == null
                                ? null
                                : businesses.stream()
                                        .map(b -> b.deflate(inflationFactor))
                                        .toList())
                .medicalExpensesClaimed(deflateNullable(medicalExpensesClaimed, inflationFactor))
                .allowableDonations(deflateNullable(allowableDonations, inflationFactor))
                .electedSplitPensionAmount(electedSplitPensionAmount.deflate(inflationFactor))
                .splitPensionDeduction(splitPensionDeduction.deflate(inflationFactor))
                .t1032(deflateNullable(t1032, inflationFactor))
                .oasRecovery(oasRecovery.deflate(inflationFactor))
                .netCapitalLossDeduction(deflateNullable(netCapitalLossDeduction, inflationFactor))
                .netCapitalLossesClaimed(netCapitalLossesClaimed.deflate(inflationFactor))
                .netCapitalLossesApplied(Deflatable.deflateEach(netCapitalLossesApplied, inflationFactor))
                .netCapitalLosses(Deflatable.deflateEach(netCapitalLosses, inflationFactor))
                .netCapitalLossForYear(netCapitalLossForYear.deflate(inflationFactor))
                .nonCapitalLossDeduction(deflateNullable(nonCapitalLossDeduction, inflationFactor))
                .netIncome(netIncome.deflate(inflationFactor))
                .adjustedIncome(adjustedIncome.deflate(inflationFactor))
                .incomeBeforeChildCare(incomeBeforeChildCare.deflate(inflationFactor))
                .supplementsDeduction(deflateNullable(supplementsDeduction, inflationFactor))
                .nonCapitalLosses(Deflatable.deflateEach(nonCapitalLosses, inflationFactor))
                .nonCapitalLossForYear(nonCapitalLossForYear.deflate(inflationFactor))
                .netCapitalLossCarryBackLimit(netCapitalLossCarryBackLimit.deflate(inflationFactor))
                .nonCapitalLossCarryBackLimit(nonCapitalLossCarryBackLimit.deflate(inflationFactor))
                .northernResidentsDeduction(northernResidentsDeduction.deflate(inflationFactor))
                .additionalDeductions(deflateNullable(additionalDeductions, inflationFactor))
                .usSocialSecurityDeduction(deflateNullable(usSocialSecurityDeduction, inflationFactor))
                .taxableIncome(taxableIncome.deflate(inflationFactor))
                .splitIncome(deflateNullable(splitIncome, inflationFactor))
                .federalTaxOnTaxableIncome(federalTaxOnTaxableIncome.deflate(inflationFactor))
                .federalSplitIncomeTax(federalSplitIncomeTax.deflate(inflationFactor))
                .t1206(deflateNullable(t1206, inflationFactor))
                .federalCredits(federalCredits.deflate(inflationFactor))
                .federalCreditsAtRate(federalCreditsAtRate.deflate(inflationFactor))
                .federalTopUpCredit(federalTopUpCredit.deflate(inflationFactor))
                .federalDonationCredit(federalDonationCredit.deflate(inflationFactor))
                .schedule2(deflateNullable(schedule2, inflationFactor))
                .schedule6(deflateNullable(schedule6, inflationFactor))
                .schedule8(deflateNullable(schedule8, inflationFactor))
                .schedule9(deflateNullable(schedule9, inflationFactor))
                .schedule11(deflateNullable(schedule11, inflationFactor))
                .t2209(deflateNullable(t2209, inflationFactor))
                .t778(deflateNullable(t778, inflationFactor))
                .federalDividendTaxCredit(federalDividendTaxCredit.deflate(inflationFactor))
                .basicFederalTax(basicFederalTax.deflate(inflationFactor))
                .federalForeignTaxCredit(federalForeignTaxCredit.deflate(inflationFactor))
                .respAipAdditionalTax(deflateNullable(respAipAdditionalTax, inflationFactor))
                .federalTaxAfterCredits(federalTaxAfterCredits.deflate(inflationFactor))
                .provincial(provincial.deflate(inflationFactor))
                .provincialInstalmentBase(deflateNullable(provincialInstalmentBase, inflationFactor))
                .t691(t691.deflate(inflationFactor))
                .minimumTax(deflateNullable(minimumTax, inflationFactor))
                .minimumTaxCarryoverApplied(deflateNullable(minimumTaxCarryoverApplied, inflationFactor))
                .minimumTaxCarryoverRoom(minimumTaxCarryoverRoom.deflate(inflationFactor))
                .build();
    }

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    public interface Provincial extends Deflatable<Provincial>, ProvincialTuitionCarriedIn {

        /**
         * Its income tax, without what it adds that isn't (such as a provincial health levy).
         */
        @JsonProperty
        Money tax();

        @JsonProperty
        Money minimumTax();

        @JsonProperty
        Money minimumTaxCredit();

        /**
         * T1 line 42800.
         */
        @JsonProperty
        @FormLine(
                form = T1206,
                line = "52",
                name = "Provincial or territorial tax payable with split income",
                precision = Precision.CENTS)
        Money total();

        /**
         * On all taxable dividends, regular and split.
         */
        Money dividendTaxCredit();

        /**
         * On the donations claimed federally.
         */
        Money donationCredit();

        /** The s. 118.3 amounts' counterparts claimed, the person's and a dependant's. */
        @JsonIgnore
        Money disabilityAmounts();

        /** The person's own disability amount counterpart claimed (s. 118.3(1)). */
        @JsonIgnore
        @FormLine(
                form = T1206,
                line = "34",
                name = "Provincial or territorial disability tax credit for self",
                precision = Precision.CENTS)
        Money ownDisabilityAmount();

        /** The dependant disability amount transferred counterpart claimed (s. 118.3(2)). */
        @JsonIgnore
        @FormLine(
                form = T1206,
                line = "35",
                name = "Provincial or territorial disability tax credit transferred from a dependant",
                precision = Precision.CENTS)
        Money dependantDisabilityAmount();

        /** The s. 118.2 amount's counterpart claimed. */
        @JsonIgnore
        Money medicalExpenseAmount();

        /** Whether a provincial surtax increases the value of non-refundable credits on this return. */
        @JsonIgnore
        default boolean hasSurtax() {
            return false;
        }

        /** Whether this return is at the province's highest surtax tier (no higher surtax multiplier on credits). */
        @JsonIgnore
        default boolean atTopSurtaxTier() {
            return !hasSurtax();
        }

        /** The adoption expenses amount counterpart claimed (s. 118.01). */
        @JsonIgnore
        Money adoptionExpensesAmount();

        /** The pension income amount counterpart claimed (s. 118(3)). */
        @JsonIgnore
        Money pensionAmount();

        /** Amounts transferred from the spouse counterpart claimed (s. 118.8). */
        @JsonIgnore
        Money transferFromSpouse();

        /** The CPP and EI amounts counterparts claimed (s. 118.7). */
        @JsonIgnore
        Money cppEiAmounts();

        Money foreignTaxCredit();

        /**
         * The most its foreign tax credit may be, its tax otherwise payable times the foreign income's share (as ITA s.
         * 126(1)(b) for the federal credit); nil where no non-business-income tax is left for it to credit.
         */
        @JsonIgnore
        Money foreignTaxLimit();

        /**
         * Whether its foreign tax credit's tax otherwise payable is, as filed, its tax before the dividend tax credit:
         * nothing worked on the one that the other takes otherwise (a reduction on the tax, a carryover's credit, a tax
         * added under the minimum tax), so the credit's room and the tax move alike with the income (the pension
         * split's s. 20(12) pieces, docs/model/personal-tax.md, Pension split stability). A province's relief that
         * reads the tax works the same either way only where it is nil on the lower of the two, and never grows as
         * that tax does past nil.
         */
        @JsonIgnore
        boolean foreignTaxRoomFollowsTax();

        /**
         * Whether every provincial claim on this return that can move with either spouse's income (spouse, eligible
         * dependant, caregiver, spouse transfer, medical expenses, donations, partner-income credits) is equal to
         * {@code other}'s (the pension split's s. 20(12) pieces with claims).
         */
        @JsonIgnore
        boolean claimsUnchanged(Provincial other);

        /**
         * Whether every provincial claim on this return that reads the partner's income or transfer (spouse, eligible
         * dependant, spouse transfer, partner-income credits) is equal to {@code other}'s (the pension split's s.
         * 20(12) pieces with claims).
         */
        @JsonIgnore
        boolean partnerClaimsUnchanged(Provincial other);

        /**
         * Gross provincial tax on split income (before its dividend tax credit).
         */
        Money splitIncomeTax();

        /** Its spouse amount (s. 118(1)(a)'s like credit). */
        // Named by the request's @StatuteByJurisdiction, which reads it reflectively.
        @SuppressWarnings("unused")
        @JsonIgnore
        Money spouseAmount();

        /** Its amount for an eligible dependant (s. 118(1)(b)'s like credit). */
        // Named by the request's @StatuteByJurisdiction, which reads it reflectively.
        @SuppressWarnings("unused")
        @JsonIgnore
        Money eligibleDependantAmount();

        /**
         * Where its like credits for a spouse or an eligible dependant are the person's own choice and the return had
         * more than one ({@link TaxpayerIncome.Claims#provincialChoicesAsGiven}), the claims its rule chose; else null.
         */
        @JsonIgnore
        TaxpayerIncome.@Nullable Claims spouseOrDependantChosen();

        /** Its unused tuition credits carried in from the year before, as an amount. */
        // Named by the request's @FormLineByJurisdiction and @StatuteByJurisdiction, which read it reflectively.
        @Override
        @SuppressWarnings("unused")
        @JsonIgnore
        Money tuitionCarriedIn();

        /** Of its unused tuition credits carried in, what it claimed, as an amount. */
        @JsonIgnore
        Money tuitionClaimed();

        /** Its tuition room before claiming unused provincial tuition, as an amount; null where none is carried in. */
        @JsonIgnore
        default @Nullable Money tuitionRoom() {
            return null;
        }

        /** Its refundable credits, deemed paid on account of the year's tax: Step 6's (T1 line 47900), not the tax. */
        Money refundableCredits();

        /**
         * Part of {@link #total()} that non-refundable credits cannot reduce and that never falls as taxable income
         * rises (e.g. a provincial health levy).
         */
        @JsonIgnore
        default Money nonDecreasingTaxFloor() {
            return Money.ZERO;
        }
    }
}
