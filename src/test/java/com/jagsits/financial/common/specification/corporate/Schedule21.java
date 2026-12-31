package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import lombok.Builder;

/**
 * Schedule 21's federal foreign non-business income tax credit, one country's (ITA s. 126(1), (7); T2 line 632), and
 * what its Part 9 takes of it for the province's credit.
 */
public final class Schedule21 {

    private Schedule21() {}

    /**
     * Line 632 and the columns of Schedule 21's Part 1 the other lines read.
     *
     * @param foreignNonBusinessIncomeTaxCredit line 632: the claim, no more than {@code deductible}
     * @param deductible          column 1I, the most s. 126(1) allows
     * @param pastTheLimit        the claim past {@code deductible}, which line 632 doesn't take
     * @param netForeignIncome    column 1B, s. 126(1)(b)(i)'s qualifying incomes less losses from the country
     * @param taxAvailable        column 1E: the tax paid less what s. 20(12) deducted (s. 126(7) "non-business-income
     *                            tax" (c))
     * @param taxOtherwisePayable s. 126(7) "tax for the year otherwise payable under this Part" (a)
     */
    @Form("T2")
    @Builder(toBuilder = true)
    public record Lines(
            @Line("632") BigDecimal foreignNonBusinessIncomeTaxCredit,
            BigDecimal deductible,
            BigDecimal pastTheLimit,
            BigDecimal netForeignIncome,
            BigDecimal taxAvailable,
            BigDecimal taxOtherwisePayable) {
        public Lines {
            requireNonNull(foreignNonBusinessIncomeTaxCredit);
            requireNonNull(deductible);
            requireNonNull(pastTheLimit);
            requireNonNull(netForeignIncome);
            requireNonNull(taxAvailable);
            requireNonNull(taxOtherwisePayable);
        }
    }

    /**
     * Line 632 at the case's claim: s. 126(1) deducts "such part ... as the taxpayer may claim, not exceeding" (b), so
     * the least of the claim and the most; with no claim given, the most.
     *
     * @param refundableTax s. 123.3's (T2 line 604); nil for the small business deduction's line 405, whose "amount
     *                      that would be deductible under subsection 126(1)" (s. 125(1)(b)(i)) is the claim within the
     *                      most worked without it (line 405's note 2)
     */
    public static Lines of(
            CorporateTaxCase c,
            Schedule1.Lines schedule1,
            TaxableIncome.Lines taxableIncome,
            BigDecimal refundableTax) {
        BigDecimal taxOtherwisePayable = Amounts.sum(
                        PartITax.baseAmount(taxableIncome),
                        PartITax.personalServicesTax(schedule1, taxableIncome),
                        refundableTax)
                .subtract(PartITax.abatement(taxableIncome));
        BigDecimal netForeignIncome = schedule1.sources().foreignPropertyIncome();
        BigDecimal taxAvailable =
                Amounts.excess(c.statements().foreignNonBusinessTaxPaid(), Schedule1.foreignTaxDeduction(c));
        BigDecimal deductible =
                Amounts.line(credit(schedule1, taxableIncome, netForeignIncome, taxAvailable, taxOtherwisePayable));
        BigDecimal claim = c.foreignTaxCredit();
        BigDecimal claimed = claim == null ? deductible : Amounts.line(claim).min(deductible);
        return Lines.builder()
                .foreignNonBusinessIncomeTaxCredit(claimed)
                .deductible(deductible)
                .pastTheLimit(claim == null ? BigDecimal.ZERO : Amounts.excess(Amounts.line(claim), deductible))
                .netForeignIncome(netForeignIncome)
                .taxAvailable(taxAvailable)
                .taxOtherwisePayable(taxOtherwisePayable)
                .build();
    }

    /**
     * s. 126(1): the tax available, no more than (b)'s proportion of the tax otherwise payable, nil where (ii) is.
     * Readings: (i) can exceed (ii) where another source has a loss, and the proportion is then taken as the words
     * give it, above one; a deduction "from the tax ... otherwise payable" is no more than that tax.
     */
    private static BigDecimal credit(
            Schedule1.Lines schedule1,
            TaxableIncome.Lines taxableIncome,
            BigDecimal foreignIncome,
            BigDecimal taxAvailable,
            BigDecimal taxOtherwisePayable) {
        BigDecimal income = Amounts.excess(
                schedule1.income(), taxableIncome.netCapitalLosses().add(taxableIncome.taxableDividendsDeductible()));
        if (foreignIncome.signum() == 0 || income.signum() == 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal limit = Amounts.ratio(Amounts.times(taxOtherwisePayable, foreignIncome), income);
        return Amounts.least(taxAvailable, limit, Amounts.nil(taxOtherwisePayable));
    }
}
