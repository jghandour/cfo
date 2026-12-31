package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NetCapitalLossBalances.InclusionRates;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import java.math.RoundingMode;
import java.time.Year;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * T1 steps 2 and 3: total income (with Schedule 3's taxable capital gains) and net income, with the year's losses they
 * leave.
 *
 * @param eligibleDividends    grossed up (line 12000's taxable amount), as are nonEligibleDividends and the split ones
 * @param eligibleGrossUp      what s. 82(1)(b)(ii) adds (the taxable amount less the dividends), as do
 *     nonEligibleGrossUp (s. 82(1)(b)(i)) and the split ones: the dividend credits' base (s. 121)
 * @param splitIncome          the split dividends grossed up and the split other income (TOSI): in total income,
 *     deducted from net income
 * @param splitDividends       of it, the dividends
 * @param yearsNetCapitalLoss  its taxable part
 * @param carriedLosses        net capital losses of other years, at the year's inclusion rate
 * @param inclusionRates       the year's and the loss years' capital gains inclusion rates (s. 111(1.1)(a))
 * @param creditableForeignTax up to 15% of foreign property income, less what s. 20(12) deducted, and a U.S. state's
 *     tax on the U.S. social security benefits less its part relating to s. 110(1)(f)(i)'s exempt share: the
 *     non-business-income tax
 * @param foreignIncome        the income from the foreign property as computed, less what s. 20(11) and (12) deduct
 *     from it, and the portion of the U.S. social security benefits a state taxed less s. 110(1)(f)(i)'s part of it:
 *     s. 126(1)(b)(i)'s qualifying income
 * @param specialCreditForeignIncome s. 127.54(1) "foreign income": the income from the foreign property as in
 *     foreignIncome, never the U.S. social security benefits (a state's tax isn't s. 127.54's)
 * @param specialCreditForeignTaxes s. 127.54(1) "foreign taxes" before its 2/3: the non-business-income tax on the
 *     foreign property, as in creditableForeignTax, never a U.S. state's
 * @param yearsNonCapitalLoss  s. 111(8)
 * @param incomeBeforeFloor    net income before s. 3(f) floors it at nil: s. 127.52(1) computes it anew from here
 * @param adjustedIncome       net income as if nothing were deductible under s. 20(1)(ww): the person's part of s.
 *     122.5(1)'s and s. 122.6's adjusted income
 * @param incomeBeforeChildCare income as if nothing were deductible under s. 20(1)(ww), 60(v.1), 60(w) or 63: what a
 *     province's credit on child care expenses may read
 * @param withoutEstateLosses  where the final return takes losses the estate elects under s. 164(6)(c) or (d), the year
 *     worked out again without them: what s. 164(6)(f) lets the years before deduct; null where it takes none
 */
@Builder(toBuilder = true)
record T1NetIncome(
        T1Income lines,
        DividendSlip.Totals slips,
        Money eligibleDividends,
        Money nonEligibleDividends,

        @FormLine(
                form = Form.T1206,
                line = "18",
                name = "Taxable amount of eligible split dividends",
                precision = Precision.CENTS)
        @FormLine(form = Form.T1206, line = "40", name = "Amount from line 18", precision = Precision.CENTS)
        Money splitEligibleDividends,

        @FormLine(
                form = Form.T1206,
                line = "68340",
                name = "Part of the taxable amount of dividends other than eligible dividends",
                precision = Precision.CENTS)
        @FormLine(form = Form.T1206, line = "17", name = "Amount from line 2 of Part 1", precision = Precision.CENTS)
        @FormLine(form = Form.T1206, line = "43", name = "Amount from line 17", precision = Precision.CENTS)
        Money splitNonEligibleDividends,

        Money eligibleGrossUp,
        Money nonEligibleGrossUp,
        Money splitEligibleGrossUp,
        Money splitNonEligibleGrossUp,

        @FormLine(form = Form.T1206, line = "7", name = "Total split income from line 4", precision = Precision.CENTS)
        Money splitIncome,

        @FormLine(form = Form.T1206, line = "16", name = "Amount from line 1 of Part 1", precision = Precision.CENTS)
        Money splitDividends,

        Money taxableGains,
        Money yearsNetCapitalLoss,
        Money carriedLosses,
        InclusionRates<Year> inclusionRates,
        Money totalIncome,
        Money creditableForeignTax,
        Money foreignTaxDeduction,
        Money foreignIncome,

        @FormLine(
                form = Form.T691,
                line = "Part 4 line 2",
                name = "Foreign non-business income",
                precision = Precision.CENTS)
        Money specialCreditForeignIncome,

        Money specialCreditForeignTaxes,
        Money loanRepaid,
        Money yearsNonCapitalLoss,
        Money oasRecovery,
        Money netIncome,

        @FormLine(
                form = Form.T1206,
                line = "5",
                name = "Net income from line 23600 of your tax return",
                precision = Precision.CENTS)
        Money incomeBeforeFloor,

        Money adjustedIncome,
        Money incomeBeforeChildCare,
        @Nullable T1NetIncome withoutEstateLosses) {

    T1NetIncome {
        requireNonNull(lines);
        requireNonNull(slips);
        requireNonNull(eligibleDividends);
        requireNonNull(nonEligibleDividends);
        requireNonNull(splitEligibleDividends);
        requireNonNull(splitNonEligibleDividends);
        requireNonNull(eligibleGrossUp);
        requireNonNull(nonEligibleGrossUp);
        requireNonNull(splitEligibleGrossUp);
        requireNonNull(splitNonEligibleGrossUp);
        requireNonNull(splitIncome);
        requireNonNull(splitDividends);
        requireNonNull(taxableGains);
        requireNonNull(yearsNetCapitalLoss);
        requireNonNull(carriedLosses);
        requireNonNull(inclusionRates);
        requireNonNull(totalIncome);
        requireNonNull(creditableForeignTax);
        requireNonNull(foreignTaxDeduction);
        requireNonNull(foreignIncome);
        requireNonNull(specialCreditForeignIncome);
        requireNonNull(specialCreditForeignTaxes);
        requireNonNull(loanRepaid);
        requireNonNull(yearsNonCapitalLoss);
        requireNonNull(oasRecovery);
        requireNonNull(netIncome);
        requireNonNull(incomeBeforeFloor);
        requireNonNull(adjustedIncome);
        requireNonNull(incomeBeforeChildCare);
    }

    /**
     * @param extra              ordinary income added (for the marginal rate)
     * @param foreignTaxDeducted the foreign tax deducted though it could be credited (s. 20(12))
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "3(d)", name = "Income for taxation year")
    static T1NetIncome of(
            Year year, TaxTables.Federal federal, TaxpayerIncome income, Money extra, Money foreignTaxDeducted) {
        var grossUp = federal.getDividendGrossUp();
        var lines = income.lines();
        var split = income.splitIncome();
        var sources = income.sources();
        var deductions = income.deductions();
        // Each taxable amount written to the cent (lines 12000 and 12010, T1206's), its gross-up the rest.
        Money splitEligibleGrossUp = grossUp(split.eligible(), grossUp.getEligibleRate());
        Money splitNonEligibleGrossUp = grossUp(split.nonEligible(), grossUp.getNonEligibleRate());
        var slips = DividendSlip.worked(year, federal, sources.t5Slips(), sources.t3Slips());
        Money eligibleGrossUp;
        Money nonEligibleGrossUp;
        if (!sources.t5Slips().isEmpty() || !sources.t3Slips().isEmpty()) {
            Money unslippedEligible = unslippedEligibleDividends(lines, income, slips);
            Money unslippedNonEligible = unslippedNonEligibleDividends(lines, income, slips);
            eligibleGrossUp = slips.eligibleGrossUp()
                    .plus(grossUp(unslippedEligible, grossUp.getEligibleRate()))
                    .minus(splitEligibleGrossUp)
                    .atLeastZero();
            nonEligibleGrossUp = slips.nonEligibleGrossUp()
                    .plus(grossUp(unslippedNonEligible, grossUp.getNonEligibleRate()))
                    .minus(splitNonEligibleGrossUp)
                    .atLeastZero();
        } else {
            eligibleGrossUp = grossUp(lines.eligibleDividends(), grossUp.getEligibleRate());
            nonEligibleGrossUp = grossUp(lines.nonEligibleDividends(), grossUp.getNonEligibleRate());
        }
        Money eligible = lines.eligibleDividends().plus(eligibleGrossUp);
        Money nonEligible = lines.nonEligibleDividends().plus(nonEligibleGrossUp);
        Money splitEligible = split.eligible().plus(splitEligibleGrossUp);
        Money splitNonEligible = split.nonEligible().plus(splitNonEligibleGrossUp);
        Money splitDividends = splitEligible.plus(splitNonEligible);
        Money splitIncome = splitDividends.plus(split.other());
        // The inclusion rate in force (a stress case's change, with its lower rate on the year's net gains up to its
        // threshold: the 2024 proposal's s. 38.01); losses of other years are carried at their loss years' and used at
        // the year's (s. 111(1.1)(a)).
        var law = income.lawChanges();
        Rate lawRate = federal.getCapitalGainsInclusionRate();
        Rate inclusion = law.capitalGainsInclusionRate(year, lawRate);
        var rates = InclusionRates.ofCalendarYears(year, lawRate, law);
        // Schedule 3's total takes in the capital losses the estate transfers (s. 164(6)(c)).
        Money totalCapitalGains = lines.totalCapitalGains();
        Money taxableGains = totalCapitalGains
                .atLeastZero()
                .times(inclusion)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                .minus(law.capitalGainsReduction(year, totalCapitalGains)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        // Line 12600 as amended for the estate's terminal loss on the rental property (s. 164(6)(d), (e)).
        Money rental = lines.rentalIncome().minus(deductions.rentalTerminalLossTransferred());
        Money totalIncome = lines.atFaceValue()
                .minus(deductions.rentalTerminalLossTransferred())
                .plus(eligible)
                .plus(nonEligible)
                .plus(splitIncome)
                .plus(taxableGains)
                .plus(extra);
        // Foreign tax above 15% of each foreign property's income is deducted (s. 20(11)), and what's deducted under s.
        // 20(12); the rest is credited, against the foreign income less that deduction and applicable carrying charges.
        Money creditableForeignTax = creditableForeignTax(federal, income).minus(foreignTaxDeducted);
        Money foreignTaxDeduction = lines.foreignNonBusinessTaxPaid().minus(creditableForeignTax);
        Money loanRepaid = deductions.shareholderLoanRepaid();
        // The estate's terminal loss the final return takes (s. 164(6)(d)) keeps the character paragraph (b) gives it:
        // s. 20(16)'s deduction in computing income from the source the class belonged to (s. 20(1): "wholly applicable
        // to that source"), so the rental property's comes off its rents (above), and one of a source with no income on
        // the return is a loss from it (s. 3(d), s. 9(2), s. 111(8) E(a)), never set against another source's income.
        Money terminalLoss = deductions.terminalLossTransferred();
        Money splitPensionDeduction = income.pension().splitDeduction();
        // Split income (TOSI) is deducted in computing net income (s.20(1)(ww), T1 line 23200) and taxed on its own.
        Money beforeSplitIncome = totalIncome
                .minus(deductions.rrsp())
                .minus(deductions.fhsa())
                .minus(deductions.carryingCharges())
                .minus(loanRepaid)
                .minus(deductions.unionDues())
                .minus(deductions.employmentExpenses())
                .minus(deductions.supportPayments())
                .minus(deductions.childCare())
                .minus(deductions.disabilitySupports())
                .minus(deductions.movingExpenses())
                .minus(splitPensionDeduction)
                .minus(deductions.enhancedCppContributions())
                .minus(deductions.selfEmployedCpp().deduction())
                .minus(foreignTaxDeduction)
                .minus(terminalLoss);
        // The year's non-capital loss (s. 3, 111(8)): what the losses from property (carrying charges, a shareholder's
        // loan repaid and the foreign tax deducted beyond investment income, a rental loss), from employment and the
        // estate's terminal loss of a source with no income leave after the year's other income less the deductions
        // that can't make a loss (the RRSP, the pension split, the CPP deductions: subdivision e).
        Money investment =
                investmentIncomeOrLoss(lines, income, eligible, nonEligible, loanRepaid, foreignTaxDeduction);
        // Employment is a source of its own (s. 5(2)): union dues and the other employment expenses come off its income
        // (s. 8(1)), and what they pass it by is a loss from it, in E(a) as the property's and the rental's are (T1A
        // Part 2: "Employment income or loss (lines 10100 and 10400 minus lines 20700, 21200, 22900, and 23100)"; the
        // request has neither 10400, 20700 nor 23100). Support (s. 60(b)), child care (s. 63), moving expenses (s. 62),
        // and disability supports (s. 64) can't make a loss.
        Money employment = employmentIncomeOrLoss(lines, income);
        Money otherSources = otherSourcesIncome(lines, totalIncome, eligible, nonEligible, rental, splitIncome);
        // OAS recovery tax (s. 180.2(2)): up to the OAS pension, GIS and Allowance in income (A(a)); deducted under s.
        // 60(w) in Subdivision e. Adjusted income (s. 180.2(1)) is income without the s. 20(1)(ww) and 60(w)
        // deductions, so split income stays in it, where the 5000-D1 chart starts from line 23400.
        Money oasRecovery = federal.getOasRecovery()
                .tax(beforeSplitIncome, lines.oasPension().plus(lines.netFederalSupplements()));
        Money subdivisionE = deductions
                .rrsp()
                .plus(deductions.fhsa())
                .plus(splitPensionDeduction)
                .plus(deductions.enhancedCppContributions())
                .plus(deductions.selfEmployedCpp().deduction())
                .plus(deductions.supportPayments())
                .plus(deductions.childCare())
                .plus(deductions.disabilitySupports())
                .plus(deductions.movingExpenses())
                .plus(oasRecovery);
        // s. 111(8) "non-capital loss": E(a), the losses from each source, less F, s. 3(c)'s amount (each source's
        // income where positive, the taxable gains, less subdivision e), at least nil. Each business is a source of its
        // own: its loss is E(a)'s whatever another's income, which is F's.
        Money yearsNonCapitalLoss = investment
                .negate()
                .atLeastZero()
                .plus(rental.negate().atLeastZero())
                .plus(employment.negate().atLeastZero())
                .plus(income.businessLosses())
                .plus(terminalLoss)
                .minus(otherSources
                        .plus(investment.atLeastZero())
                        .plus(rental.atLeastZero())
                        .plus(employment.atLeastZero())
                        .plus(income.businessIncomes())
                        .minus(subdivisionE)
                        .atLeastZero())
                .atLeastZero();
        return T1NetIncome.builder()
                .lines(lines)
                .slips(slips)
                .eligibleDividends(eligible)
                .nonEligibleDividends(nonEligible)
                .splitEligibleDividends(splitEligible)
                .splitNonEligibleDividends(splitNonEligible)
                .eligibleGrossUp(eligibleGrossUp)
                .nonEligibleGrossUp(nonEligibleGrossUp)
                .splitEligibleGrossUp(splitEligibleGrossUp)
                .splitNonEligibleGrossUp(splitNonEligibleGrossUp)
                .splitIncome(splitIncome)
                .splitDividends(splitDividends)
                .taxableGains(taxableGains)
                .yearsNetCapitalLoss(totalCapitalGains
                        .negate()
                        .atLeastZero()
                        .times(inclusion)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .carriedLosses(income.taxableDeductions().netCapitalLosses().atTheYearsRate(rates))
                .inclusionRates(rates)
                .totalIncome(totalIncome)
                .creditableForeignTax(creditableForeignTax.plus(usSocialSecurityForeignTax(federal, income)))
                .foreignTaxDeduction(foreignTaxDeduction)
                .foreignIncome(lines.foreignNonBusinessIncome()
                        .minus(foreignTaxDeduction)
                        .minus(deductions.foreignCarryingCharges())
                        .plus(usSocialSecurityForeignIncome(federal, income))
                        .atLeastZero())
                // s. 127.54(1) "foreign taxes" and "foreign income" (b) take the non-business-income taxes "as defined
                // in subsection 126(7)" paid "to the governments of countries other than Canada": that definition's
                // own words never reach a state's tax, which comes in through s. 126(6)(a), "For the purposes of this
                // section" alone (where the Act means a political subdivision outside s. 126 it says so: s.
                // 152(4)(b)(iii), s. 161(6.1)(a)). So the state's tax on the U.S. social security benefits is in
                // neither, and the benefits not in the foreign income; it reaches the minimum tax through (2)(a), the
                // s. 126 credit.
                .specialCreditForeignIncome(lines.foreignNonBusinessIncome()
                        .minus(foreignTaxDeduction)
                        .minus(deductions.foreignCarryingCharges())
                        .atLeastZero())
                .specialCreditForeignTaxes(creditableForeignTax)
                .loanRepaid(loanRepaid)
                .yearsNonCapitalLoss(yearsNonCapitalLoss)
                .oasRecovery(oasRecovery)
                // Income is nil only once every deduction is taken (s. 3(c), (f)): s. 20(1)(ww)'s from its source, s.
                // 60(w)'s with subdivision e; adjusted income, without the first, isn't floored with it.
                .netIncome(
                        beforeSplitIncome.minus(splitIncome).minus(oasRecovery).atLeastZero())
                .incomeBeforeFloor(beforeSplitIncome.minus(splitIncome).minus(oasRecovery))
                .adjustedIncome(beforeSplitIncome.minus(oasRecovery).atLeastZero())
                .incomeBeforeChildCare(
                        beforeSplitIncome.plus(deductions.childCare()).atLeastZero())
                .withoutEstateLosses(
                        income.takesEstateLosses()
                                ? of(year, federal, income.withoutEstateLosses(), extra, foreignTaxDeducted)
                                : null)
                .build();
    }

    /**
     * The foreign tax paid less s. 20(11)'s deduction across each foreign property: each T5 slip (boxes 15 and 16),
     * each T3 slip (boxes 25 and 34), and any unslipped foreign income and tax together. Each property's excess over
     * 15% of its own income is deducted on line 23200, never offset against another property's unused 15% room.
     */
    static Money creditableForeignTax(TaxTables.Federal federal, TaxpayerIncome income) {
        var lines = income.lines();
        var sources = income.sources();
        if (!lines.foreignNonBusinessTaxPaid().isPositive()
                && sources.t5Slips().isEmpty()
                && sources.t3Slips().isEmpty()) {
            return Money.ZERO;
        }
        Money slipIncome = Money.ZERO;
        Money slipTax = Money.ZERO;
        Money creditable = Money.ZERO;
        for (var slip : sources.t5Slips()) {
            slipIncome = slipIncome.plus(slip.getForeignIncome());
            Money taxPaid = slip.getForeignTaxPaid();
            if (taxPaid.isPositive()) {
                slipTax = slipTax.plus(taxPaid);
                creditable = creditable.plus(creditableForeignTax(federal, slip.getForeignIncome(), taxPaid));
            }
        }
        for (var slip : sources.t3Slips()) {
            slipIncome = slipIncome.plus(slip.getForeignNonBusinessIncome());
            Money taxPaid = slip.getForeignNonBusinessIncomeTaxPaid();
            if (taxPaid.isPositive()) {
                slipTax = slipTax.plus(taxPaid);
                creditable =
                        creditable.plus(creditableForeignTax(federal, slip.getForeignNonBusinessIncome(), taxPaid));
            }
        }
        Money unslippedTax = lines.foreignNonBusinessTaxPaid().minus(slipTax).atLeastZero();
        if (!unslippedTax.isPositive()) {
            return creditable;
        }
        Money unslippedIncome =
                lines.foreignNonBusinessIncome().minus(slipIncome).atLeastZero();
        return creditable.plus(creditableForeignTax(federal, unslippedIncome, unslippedTax));
    }

    /**
     * The foreign tax paid less s. 20(11)'s deduction, "the amount, if any, by which" it "exceeds" 15% of the income:
     * the deduction is the line 23200 amount written to the cent (half up), so the 15% itself is never rounded.
     */
    static Money creditableForeignTax(TaxTables.Federal federal, Money foreignIncome, Money foreignTaxPaid) {
        if (!foreignTaxPaid.isPositive()) {
            return Money.ZERO;
        }
        Money deduction = foreignTaxPaid
                .toWorking()
                .minus(foreignIncome.times(federal.getForeignTaxCredit().getPropertyIncomeLimitRate()))
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                .atLeastZero();
        return foreignTaxPaid.minus(deduction);
    }

    /**
     * The U.S. social security benefits as U.S. qualifying income (s. 126(1)(b)(i)). They are tax-exempt income (s.
     * 126(7), the convention's Art. XVIII(5) leaving them taxable only in Canada), left out by s. 126(9)(a)(iii), but
     * for the portion a state taxes: "the portion is deemed to be income from a separate source" (s. 126(6)(c)), not
     * tax-exempt, counted "without reference to ... any portion of income that was deductible under subparagraph
     * 110(1)(f)(i)" (s. 126(9)(a)(i)): the portion less its exempt share, written to the cent (half up).
     */
    static Money usSocialSecurityForeignIncome(TaxTables.Federal federal, TaxpayerIncome income) {
        Money taxed = income.usSocialSecurity().benefitsStateTaxed();
        return taxed.isPositive() ? taxed.minus(usSocialSecurityExempt(federal, taxed)) : Money.ZERO;
    }

    /**
     * A U.S. state's tax on the U.S. social security benefits as non-business-income tax (s. 126(7)): less the part
     * "that can reasonably be regarded as relating to an amount that was deductible under subparagraph 110(1)(f)(i)"
     * ((i)). The tax falls on the portion the state taxes, of which the exempt share is deductible under (f)(i) like
     * every dollar of the benefits, so that part is the exempt share of the tax, written to the cent (half up).
     */
    static Money usSocialSecurityForeignTax(TaxTables.Federal federal, TaxpayerIncome income) {
        Money paid = income.usSocialSecurity().stateTaxPaid();
        return paid.isPositive() ? paid.minus(usSocialSecurityExempt(federal, paid)) : Money.ZERO;
    }

    /** The share s. 110(1)(f)(i) exempts (the convention's Art. XVIII(5)(a): 15%), written to the cent (half up). */
    private static Money usSocialSecurityExempt(TaxTables.Federal federal, Money amount) {
        return amount.times(federal.getUsSocialSecurityExemptRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /** The taxable amount less the dividends, the taxable amount written to the cent. */
    static Money grossUp(Money dividends, Rate rate) {
        return dividends
                .plus(dividends.times(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .minus(dividends);
    }

    @FormLine(
            form = Form.T1_FEDERAL_WORKSHEET,
            line = "12000 line 11",
            name = "Actual amount of eligible dividends received",
            precision = Precision.CENTS)
    static Money unslippedEligibleDividends(T1Income lines, TaxpayerIncome income, DividendSlip.Totals slips) {
        return lines.eligibleDividends()
                .plus(income.splitIncome().eligible())
                .minus(slips.eligibleDividends())
                .atLeastZero();
    }

    @FormLine(
            form = Form.T1_FEDERAL_WORKSHEET,
            line = "12000 line 14",
            name = "Actual amount of dividends other than eligible dividends received",
            precision = Precision.CENTS)
    static Money unslippedNonEligibleDividends(T1Income lines, TaxpayerIncome income, DividendSlip.Totals slips) {
        return lines.nonEligibleDividends()
                .plus(income.splitIncome().nonEligible())
                .minus(slips.nonEligibleDividends())
                .atLeastZero();
    }

    @FormLine(
            form = Form.T1A,
            line = "Part 2 Investment income or loss",
            name = "Investment income or loss",
            precision = Precision.CENTS)
    static Money investmentIncomeOrLoss(
            T1Income lines,
            TaxpayerIncome income,
            Money eligible,
            Money nonEligible,
            Money loanRepaid,
            Money foreignTaxDeduction) {
        return lines.interestAndInvestmentIncome()
                .plus(eligible)
                .plus(nonEligible)
                .minus(income.deductions().carryingCharges())
                .minus(loanRepaid)
                .minus(foreignTaxDeduction);
    }

    @FormLine(
            form = Form.T1A,
            line = "Part 2 Employment income or loss",
            name = "Employment income or loss",
            precision = Precision.CENTS)
    static Money employmentIncomeOrLoss(T1Income lines, TaxpayerIncome income) {
        return lines.employmentIncome()
                .minus(income.deductions().unionDues())
                .minus(income.deductions().employmentExpenses());
    }

    @FormLine(
            form = Form.T1A,
            line = "Part 2 Income from other sources",
            name = "Income from other sources",
            precision = Precision.CENTS)
    static Money otherSourcesIncome(
            T1Income lines, Money totalIncome, Money eligible, Money nonEligible, Money rental, Money splitIncome) {
        return totalIncome
                .minus(lines.interestAndInvestmentIncome())
                .minus(eligible)
                .minus(nonEligible)
                .minus(rental)
                .minus(splitIncome)
                .minus(lines.employmentIncome())
                .minus(lines.netSelfEmploymentIncome());
    }
}
