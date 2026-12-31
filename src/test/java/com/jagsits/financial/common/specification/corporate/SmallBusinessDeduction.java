package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import lombok.Builder;

/** The T2's page 4: the small business deduction (ITA s. 125(1), (3.1), (5.1)). */
public final class SmallBusinessDeduction {

    private SmallBusinessDeduction() {}

    /**
     * The small business deduction's lines.
     *
     * @param least the least of lines 400, 405, 410 and 428: s. 125(1)(a) to (c), which ss. 123.3(b) and
     *              123.4(1) "full rate taxable income" (b)(ii) take (the T2's amounts 5E, 6G and 8H)
     */
    @Form("T2")
    @Builder(toBuilder = true)
    public record Lines(
            @Line("400") BigDecimal incomeEligible,
            @Line("405") BigDecimal taxableIncomeLimit,
            @Line("410") BigDecimal businessLimit,
            @Line("415") BigDecimal largeCorporationAmount,
            @Line("E") BigDecimal taxableCapitalReduction,
            @Line("417") BigDecimal adjustedAggregateInvestmentIncome,
            @Line("F") BigDecimal investmentIncomeOverThreshold,
            @Line("G") BigDecimal passiveIncomeReduction,
            @Line("422") BigDecimal reduction,
            @Line("426") BigDecimal reducedBusinessLimit,
            @Line("515") BigDecimal businessLimitAssigned,
            @Line("428") BigDecimal businessLimitAfterAssignment,
            @Line("430") BigDecimal smallBusinessDeduction,
            BigDecimal least) {

        public Lines {
            requireNonNull(incomeEligible);
            requireNonNull(taxableIncomeLimit);
            requireNonNull(businessLimit);
            requireNonNull(largeCorporationAmount);
            requireNonNull(taxableCapitalReduction);
            requireNonNull(adjustedAggregateInvestmentIncome);
            requireNonNull(investmentIncomeOverThreshold);
            requireNonNull(passiveIncomeReduction);
            requireNonNull(reduction);
            requireNonNull(reducedBusinessLimit);
            requireNonNull(businessLimitAssigned);
            requireNonNull(businessLimitAfterAssignment);
            requireNonNull(smallBusinessDeduction);
            requireNonNull(least);
        }
    }

    /**
     * The small business deduction's lines for a case.
     *
     * @param foreignTaxCredit Schedule 21's credit worked without s. 123.3's tax (line 405's note 2; s. 125(1)(b)(i))
     */
    public static Lines of(
            CorporateTaxCase c,
            TaxableIncome.Lines taxableIncome,
            Schedule7.Lines schedule7,
            Schedule23.Lines schedule23,
            Schedule33.Lines schedule33,
            Schedule21.Lines foreignTaxCredit) {
        BigDecimal incomeEligible = schedule7.incomeEligible();
        BigDecimal taxableIncomeLimit = Amounts.line(Amounts.excess(
                taxableIncome.taxableIncome(),
                CorporateTaxLaw.foreignTaxCreditGrossedUp(foreignTaxCredit.foreignNonBusinessIncomeTaxCredit())));
        BigDecimal businessLimit = schedule23.businessLimit();
        BigDecimal largeCorporationAmount = Amounts.line(largeCorporationAmount(c, schedule33));
        BigDecimal investmentIncome = Amounts.line(adjustedAggregateInvestmentIncome(c));
        BigDecimal assigned = Amounts.line(c.association().businessLimitItAssigns());
        BigDecimal grindsA = grindsA(c, schedule23, assigned);
        BigDecimal capitalReduction = Amounts.line(
                Amounts.ratio(Amounts.times(grindsA, largeCorporationAmount), CorporateTaxLaw.CAPITAL_DIVISOR));
        BigDecimal passiveReduction = Amounts.line(passiveIncomeReduction(grindsA, investmentIncome));
        BigDecimal reduction = capitalReduction.max(passiveReduction);
        BigDecimal reduced = Amounts.excess(businessLimit, reduction);
        BigDecimal afterAssignment = Amounts.line(Amounts.excess(grindsA, reduction));
        BigDecimal least = Amounts.least(incomeEligible, taxableIncomeLimit, businessLimit, afterAssignment);
        return Lines.builder()
                .incomeEligible(incomeEligible)
                .taxableIncomeLimit(taxableIncomeLimit)
                .businessLimit(businessLimit)
                .largeCorporationAmount(largeCorporationAmount)
                .taxableCapitalReduction(capitalReduction)
                .adjustedAggregateInvestmentIncome(investmentIncome)
                .investmentIncomeOverThreshold(Amounts.excess(investmentIncome, CorporateTaxLaw.PASSIVE_THRESHOLD))
                .passiveIncomeReduction(passiveReduction)
                .reduction(reduction)
                .reducedBusinessLimit(reduced)
                .businessLimitAssigned(assigned)
                .businessLimitAfterAssignment(afterAssignment)
                .smallBusinessDeduction(Amounts.line(Amounts.times(
                        least, CorporateTaxLaw.smallBusinessDeductionRate(c.taxYearStart(), c.taxYearEnd()))))
                .least(least)
                .build();
    }

    /**
     * s. 125(5.1)'s A, "the amount that would, but for this subsection, be the corporation's business limit"
     * ({@link Schedule23#ofTheYear}): its limit under (2) or (3), of which (3.2) assigns, (5)(a)'s lesser, less what it
     * assigns (line 515, (3.1)), for (5)(b)'s days; unrounded. Page 4's E and G grind it, H (line 422) the greater: line 428 is A less H, the Act's
     * limit, line 426 line 410 less H as the form has it.
     */
    private static BigDecimal grindsA(CorporateTaxCase c, Schedule23.Lines schedule23, BigDecimal assigned) {
        return Schedule23.ofTheYear(c, schedule23.limit(), assigned);
    }

    /**
     * Line 415: s. 125(5.1)(a)'s B, C by the year's association and last year's; nil below $10 million (s. 257). The
     * case's association is with corporations the household owns, so "associated with any corporation" in (i) to
     * (iii) is its {@code associated}.
     */
    private static BigDecimal largeCorporationAmount(CorporateTaxCase c, Schedule33.Lines schedule33) {
        var a = c.association();
        BigDecimal capital;
        if (a.associated()) {
            capital = c.taxableCapitalOfTheCalendarYearBefore().add(a.associatesTaxableCapital());
        } else if (a.associatedLastYear()) {
            capital = schedule33.taxableCapitalEmployedInCanada();
        } else {
            capital = a.taxableCapitalLastYear();
        }
        return Amounts.times(Amounts.excess(capital, CorporateTaxLaw.CAPITAL_THRESHOLD), CorporateTaxLaw.CAPITAL_RATE);
    }

    /** Line 417: s. 125(5.1)(b)'s E, the associates' only of a year it's associated. */
    private static BigDecimal adjustedAggregateInvestmentIncome(CorporateTaxCase c) {
        var a = c.association();
        BigDecimal own = c.adjustedAggregateInvestmentIncomeOfTheCalendarYearBefore();
        return a.associated() ? own.add(a.associatesAdjustedAggregateInvestmentIncome()) : own;
    }

    /** s. 125(5.1)(b): D/$500,000 × 5(E - $50,000), nil below $50,000 (s. 257). */
    private static BigDecimal passiveIncomeReduction(BigDecimal businessLimit, BigDecimal investmentIncome) {
        return Amounts.ratio(
                Amounts.times(
                        businessLimit,
                        Amounts.times(
                                Amounts.excess(investmentIncome, CorporateTaxLaw.PASSIVE_THRESHOLD),
                                CorporateTaxLaw.PASSIVE_MULTIPLE)),
                CorporateTaxLaw.PASSIVE_DIVISOR);
    }
}
