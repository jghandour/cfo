package com.jagsits.financial.corporate.tax.specification;

import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.corporate.Amounts;
import com.jagsits.financial.common.specification.corporate.CorporateTaxCase;
import com.jagsits.financial.common.specification.corporate.CorporateTaxLaw;
import com.jagsits.financial.common.specification.corporate.CorporateTaxModel;
import com.jagsits.financial.common.specification.corporate.CorporateTaxRequests;
import com.jagsits.financial.common.specification.corporate.Schedule23;
import com.jagsits.financial.common.specification.property.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.assertj.core.api.WithAssertions;

/** Group (2)'s schedules: bounds and shapes the Act gives the small business deduction and Part I tax. */
class PartIPropertiesTest implements WithAssertions {

    private static final BigDecimal CENT = new BigDecimal("0.01");

    /**
     * s. 125(1)(c): never more than the rate times the business limit, before or after its reductions, as line 430 is
     * written (to its dollar).
     */
    @Property(tries = Tries.NORMAL)
    void theDeductionIsWithinTheLimit(@ForAll("cases") CorporateTaxCase c) {
        var sbd = CorporateTaxModel.file(c).smallBusinessDeduction();
        BigDecimal rate = CorporateTaxLaw.smallBusinessDeductionRate(c.taxYearStart(), c.taxYearEnd());
        assertThat(sbd.smallBusinessDeduction())
                .isNotNegative()
                .isLessThanOrEqualTo(Amounts.line(Amounts.times(sbd.businessLimitAfterAssignment(), rate)))
                .isLessThanOrEqualTo(Amounts.line(Amounts.times(sbd.businessLimit(), rate)));
    }

    /**
     * s. 125(5.1)(b): nil from $150,000 of the group's last-year investment income, none at $50,000 or less. The grinds
     * are of A, the limit under s. 125(2) or (3) (the lesser of (5)(a)) less what (3.1) takes off it (line 515), for
     * the year's days (s. 125(5)(b)), and the limit they leave is line 428.
     */
    @Property(tries = Tries.NORMAL)
    void thePassiveIncomeGrind(@ForAll("cases") CorporateTaxCase c, @ForAll("amounts") BigDecimal income) {
        var unground = withInvestmentIncome(c, new BigDecimal("50000").subtract(income.min(new BigDecimal("50000"))));
        var ground = withInvestmentIncome(c, new BigDecimal("150000").add(income));
        var t2 = CorporateTaxModel.file(unground);
        var sbd = t2.smallBusinessDeduction();
        BigDecimal a = Schedule23.ofTheYear(unground, t2.schedule23().limit(), sbd.businessLimitAssigned());
        assertThat(sbd.reduction())
                .isEqualByComparingTo(Amounts.line(Amounts.ratio(
                        Amounts.times(a, sbd.largeCorporationAmount()), CorporateTaxLaw.CAPITAL_DIVISOR)));
        // The model's division carries 34 digits, so nil is checked at the cent the line is written to.
        assertThat(Amounts.cents(
                        CorporateTaxModel.file(ground).smallBusinessDeduction().businessLimitAfterAssignment()))
                .isEqualTo("0.00");
    }

    /** s. 125(5.1)(a): nil from $50 million of taxable capital, untouched at $10 million or less. */
    @Property(tries = Tries.NORMAL)
    void theTaxableCapitalGrind(@ForAll("cases") CorporateTaxCase c, @ForAll("amounts") BigDecimal capital) {
        var a = c.association().toBuilder().associated(false).associatedLastYear(false);
        var large = c.toBuilder()
                .association(a.taxableCapitalLastYear(new BigDecimal("50000000").add(capital))
                        .build())
                .build();
        var small = c.toBuilder()
                .association(
                        a.taxableCapitalLastYear(new BigDecimal("10000000")).build())
                .build();
        // As the passive grind's: a short year's limit times 90,000 over 90,000 can come back a 34th digit below it.
        assertThat(Amounts.cents(
                        CorporateTaxModel.file(large).smallBusinessDeduction().businessLimitAfterAssignment()))
                .isEqualTo("0.00");
        assertThat(CorporateTaxModel.file(small).smallBusinessDeduction().largeCorporationAmount())
                .isZero();
    }

    /**
     * No jump where the Act puts none: a cent more investment income moves the limit by no more than line 417's dollar
     * (the AAII as written) moves the grind, $5 for each $100,000 of the business limit's $500,000 (s. 125(5.1)(b)),
     * and line 422's own dollar: written to its dollar, the grind of one more dollar moves it by at most that grind
     * rounded up (a rounded a + g is less than g + 1 above a rounded a).
     */
    @Property(tries = Tries.NORMAL)
    void noStepInTheGrind(@ForAll("cases") CorporateTaxCase c, @ForAll("amounts") BigDecimal income) {
        BigDecimal at = new BigDecimal("50000").add(income.min(new BigDecimal("100000")));
        BigDecimal below = CorporateTaxModel.file(withInvestmentIncome(c, at))
                .smallBusinessDeduction()
                .reducedBusinessLimit();
        var aboveLines =
                CorporateTaxModel.file(withInvestmentIncome(c, at.add(CENT))).smallBusinessDeduction();
        BigDecimal above = aboveLines.reducedBusinessLimit();
        BigDecimal grindOnADollar = Amounts.ratio(aboveLines.businessLimit(), new BigDecimal("100000"));
        assertThat(below.subtract(above))
                .isNotNegative()
                .isLessThanOrEqualTo(grindOnADollar.setScale(0, RoundingMode.CEILING));
    }

    /**
     * Part I tax payable is never below nil, and more business income never less of it (but for a dollar for each line
     * subtracted, 430, 608, 632 and 638, written to its dollar while the lines it comes off are, and a dollar for line
     * 604, whose base is line 360 less the least of lines 400 to 427, two lines each written to its dollar: s. 123.3(b)'s
     * excess is the same for a dollar more of business income within the limit, but the two lines' roundings can take a
     * dollar off it), in a year with no gifts or losses to deduct. Where those deductions bring taxable income below the
     * investment income, the law makes more income cost less: s. 125(1)(b) lets the small business deduction take the
     * first claim on taxable income, and s. 123.3(b) taxes only what's left of it, so a dollar more of active business
     * income moves a dollar of taxable income from the 38 2/3% investment rate to the 9% small business rate.
     */
    @Property(tries = Tries.NORMAL)
    void moreIncomeNeverLessPartITax(@ForAll("cases") CorporateTaxCase generated, @ForAll("amounts") BigDecimal more) {
        assertMoreIncomeNeverLessPartITax(generated, more);
    }

    /**
     * The seed that found line 604 falling a dollar: $2.49 more business income took line 360 up $2 and line 400 up $3
     * ($219,002.26 to $219,004.75 rounded), so line 604's base fell from $270,802 to $270,801 and the line from $28,886
     * to $28,885, while lines 430 and 608 rose a dollar each: Part I tax $3 less, past the two lines subtracted.
     */
    @Property(tries = Tries.NORMAL, seed = "5011937207962515238")
    void moreIncomeNeverLessPartITaxWhereLine604Rounds(
            @ForAll("cases") CorporateTaxCase generated, @ForAll("amounts") BigDecimal more) {
        assertMoreIncomeNeverLessPartITax(generated, more);
    }

    private void assertMoreIncomeNeverLessPartITax(CorporateTaxCase generated, BigDecimal more) {
        var c = withoutDeductions(generated);
        var richer = c.toBuilder()
                .statements(c.statements().toBuilder()
                        .businessIncome(c.statements().businessIncome().add(more))
                        .build())
                .build();
        BigDecimal tax = CorporateTaxModel.file(c).partI().partITax();
        assertThat(tax).isGreaterThan(CENT.negate());
        var t2 = CorporateTaxModel.file(richer);
        long rounded = java.util.stream.Stream.of(
                        t2.partI().refundableTax(),
                        t2.smallBusinessDeduction().smallBusinessDeduction(),
                        t2.partI().abatement(),
                        t2.schedule21().foreignNonBusinessIncomeTaxCredit(),
                        t2.partI().generalTaxReduction())
                .filter(line -> line.signum() != 0)
                .count();
        assertThat(t2.partI().partITax()).isGreaterThanOrEqualTo(tax.subtract(BigDecimal.valueOf(rounded)));
    }

    static CorporateTaxCase withoutDeductions(CorporateTaxCase c) {
        return c.toBuilder()
                .statements(
                        c.statements().toBuilder().donations(BigDecimal.ZERO).build())
                .gifts(CorporateTaxCase.Gifts.builder().build())
                .losses(CorporateTaxCase.Losses.builder().build())
                .build();
    }

    private static CorporateTaxCase withInvestmentIncome(CorporateTaxCase c, BigDecimal income) {
        return c.toBuilder()
                .association(c.association().toBuilder()
                        .associated(false)
                        .adjustedAggregateInvestmentIncomeLastYear(income)
                        .earlierYearsAdjustedAggregateInvestmentIncome(BigDecimal.ZERO)
                        .adjustedAggregateInvestmentIncomeCalendarYearBefore(income)
                        .build())
                .build();
    }

    @Provide
    Arbitrary<CorporateTaxCase> cases() {
        return CorporateTaxRequests.years();
    }

    @Provide
    Arbitrary<BigDecimal> amounts() {
        return Arbitraries.longs().between(0, 50_000_000).map(c -> BigDecimal.valueOf(c, 2));
    }
}
