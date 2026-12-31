package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.calculate;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.estate;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.ontario;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.trust;

import com.jagsits.financial.common.InstalmentBases;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator.EstateIncomeTax;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.Allocation;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.TrustType;
import com.jagsits.financial.personal.tax.EstateT3Slip;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.ListAssert;
import org.assertj.core.api.WithAssertions;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;

/**
 * The T3 calculator's return at whole cases worked by hand from the law before the engine ran, each with its working:
 * the rates of a graduated rate estate and of a trust past it (ITA s. 117(2), 122(1); Taxation Act, 2007 s. 6(1),
 * 7.1(1)), the gifts claimed (s. 118.1; s. 9(21)), the foreign tax credits and deduction (s. 20(11), (12), 126; s. 21),
 * net capital losses (s. 111(1)(b), (1.1)), the minimum tax and its carryover (s. 120.2, 127.5 to 127.55; s. 15, 19.2),
 * the instalments (s. 156, 156.1) and the year a lifetime benefit trust's beneficiary dies in (s. 104(4)(a), (6)(b),
 * (13.4)). The dividends, gains and losses a trust pays out, designates or disposes of are the other worked examples'
 * ({@code EstateIncomeTaxAllocationsWorkedExamplesTest}, {@code EstateIncomeTaxDispositionsWorkedExamplesTest}).
 */
class EstateIncomeTaxWorkedExamplesTest implements WithAssertions {

    /** Each instalment day: its due date, its payment date and what (a)(i), (a)(ii), (b) and the reminders ask. */
    private ListAssert<Tuple> assertInstalments(EstateIncomeTax response) {
        return assertThat(response.instalments().instalments().stream()
                .map(i -> tuple(
                        i.dueDate(), i.paymentDate(), i.currentYear(), i.priorYear(), i.noCalculation(), i.reminders()))
                .toList());
    }

    private Tuple instalment(
            String due, String paid, String currentYear, String priorYear, String noCalculation, String reminders) {
        return tuple(day(due), day(paid), money(currentYear), money(priorYear), money(noCalculation), money(reminders));
    }

    /** An instalment day on which only the current year's option asks anything: a year with no T3 before it. */
    private Tuple currentYearOnly(String due, String paid, String currentYear) {
        return instalment(due, paid, currentYear, "0", "0", "0");
    }

    // Gifts

    /**
     * A graduated rate estate (death June 30, 2025) with $10,000 of non-eligible dividends and $5,000 of gifts in 2026,
     * claiming $1,000 of them: a claim given is the estate's (s. 118.1(3), "such amount as the individual claims"),
     * taken as given though a larger one would leave less tax, its rest, $4,000, carried forward. Net income $11,500.
     * Federal: 14% × $11,500 = $1,610.00 less 9/13 of the $1,500 gross-up, $1,038.46; the gift credit $200 × 14% + $800
     * × 29% = $260.00; federal tax $311.54. Ontario: 5.05% × $11,500 = $580.75; the gift credit $200 × 5.05% + $800 ×
     * 11.16% = $99.38; the dividend tax credit 22.895% of the gross-up (s. 19.1(a.3)), $343.43; Ontario tax $137.94.
     * Total tax $449.48.
     */
    @Test
    void aGiftClaimGivenIsTakenAsGiven() {
        var response = calculate(estate(2026, "2025-06-30")
                .nonEligibleDividends(money("10000"))
                .donations(money("5000"))
                .donationsClaimed(money("1000")));

        var tax = response.tax();
        assertThat(tax.donationsClaimed()).isEqualTo(money("1000"));
        assertThat(tax.donationsCarriedForward()).isEqualTo(money("4000"));
        assertThat(tax.federalDividendTaxCredit()).isEqualTo(money("1038.46"));
        assertThat(tax.federalDonationCredit()).isEqualTo(money("260"));
        assertThat(tax.federalTax()).isEqualTo(money("311.54"));
        assertThat(ontario(response).donationCredit()).isEqualTo(money("99.38"));
        assertThat(ontario(response).dividendTaxCredit()).isEqualTo(money("343.43"));
        assertThat(ontario(response).tax()).isEqualTo(money("137.94"));
        assertThat(tax.totalTax()).isEqualTo(money("449.48"));
    }

    /**
     * $2,000 of other income in 2026 is the estate's net income, so at most 75% of it, $1,500, of its $5,000 of gifts
     * may be claimed (s. 118.1(1) "total gifts"); s. 118.1(3) deducts "such amount as the individual claims not
     * exceeding" the formula, so a claim of $1,500.01 is taken as $1,500 and $3,500 carries forward.
     */
    @Test
    void aGiftClaimPastTheLimitIsTakenToIt() {
        var tax = calculate(estate(2026, "2025-06-30")
                        .otherIncome(money("2000"))
                        .donations(money("5000"))
                        .donationsClaimed(money("1500.01")))
                .tax();

        assertThat(tax.donationsClaimed()).isEqualTo(money("1500"));
        assertThat(tax.donationsCarriedForward()).isEqualTo(money("3500"));
    }

    /**
     * A graduated rate estate (death June 30, 2024) with $2,000 of other income and $5,000 of gifts in 2025, none
     * claimed: federal tax 14.5% × $2,000 = $290.00. The gifts are limited to $1,500 (75% of net income); the least
     * claim leaving the least tax uses the $290: $1,099.99 claimed is $200 × 14.5% + 29% × $899.99 = $289.9971,
     * $290.00, federal tax nil (at $1,099.98 a cent is left), $3,900.01 carried forward. Ontario: 5.05% × $2,000 =
     * $101.00; s. 9(21)'s credit $200 × 5.05% + $899.99 × 11.16% = $110.54, more than the tax it comes off: Ontario tax
     * nil.
     */
    @Test
    void ontariosGiftCreditPastItsTaxLeavesItNil() {
        var response =
                calculate(estate(2025, "2024-06-30").otherIncome(money("2000")).donations(money("5000")));

        var tax = response.tax();
        assertThat(tax.federalTaxOnTaxableIncome()).isEqualTo(money("290"));
        assertThat(tax.donationsClaimed()).isEqualTo(money("1099.99"));
        assertThat(tax.donationsCarriedForward()).isEqualTo(money("3900.01"));
        assertThat(tax.federalDonationCredit()).isEqualTo(money("290"));
        assertThat(tax.federalTax()).isEqualTo(money("0"));
        assertThat(ontario(response).taxOnTaxableIncome()).isEqualTo(money("101"));
        assertThat(ontario(response).donationCredit()).isEqualTo(money("110.54"));
        assertThat(ontario(response).tax()).isEqualTo(money("0"));
    }

    /**
     * A graduated rate estate (death June 30, 2025) with $10,000 of non-eligible dividends and $5,000 of gifts in 2026,
     * none claimed: the claim is the least whole cent that leaves the year's tax least, Ontario's taken with the
     * federal. Net and taxable income $11,500. Federal tax on taxable income 14% × $11,500 = $1,610.00; s. 118.92 takes
     * the gift credit before the dividend tax credit, so it comes off the $1,610.00 whole. Ontario: 5.05% × $11,500 =
     * $580.75, its dividend tax credit (s. 19.1(a.3)) $343.43 coming off after the gift credit, which takes the $237.32
     * left: $10.10 + 11.16% × $2,035.98 = $237.3154, $237.32 (at $2,235.97 a cent is left). So $2,235.98 claimed,
     * $2,764.02 carried forward; the federal gift credit $28 + 29% × $2,035.98 = $618.43, the dividend tax credit
     * $1,038.46 taking the rest; the tax nil. The minimum amount 20.5% × $10,000 = $2,050.00 less 80% of $618.43,
     * $1,555.26, the year's additional taxes and the carryover for next year (s. 120.2(3)).
     */
    @Test
    void theGiftsClaimedAreAsManyAsOntariosTaxTakes() {
        var response = calculate(
                estate(2026, "2025-06-30").nonEligibleDividends(money("10000")).donations(money("5000")));

        var tax = response.tax();
        assertThat(tax.donationsClaimed()).isEqualTo(money("2235.98"));
        assertThat(tax.donationsCarriedForward()).isEqualTo(money("2764.02"));
        assertThat(tax.federalDonationCredit()).isEqualTo(money("618.43"));
        assertThat(tax.federalTax()).isEqualTo(money("0"));
        assertThat(ontario(response).dividendTaxCredit()).isEqualTo(money("343.43"));
        assertThat(ontario(response).donationCredit()).isEqualTo(money("237.32"));
        assertThat(ontario(response).tax()).isEqualTo(money("0"));
        assertThat(tax.totalTax()).isEqualTo(money("0"));
        assertThat(tax.minimumTax().additionalTaxes()).isEqualTo(money("1555.26"));
        assertThat(tax.minimumTax().carryoverForNextYear()).isEqualTo(money("1555.26"));
    }

    // A graduated rate estate's years

    /**
     * A graduated rate estate (death June 30, 2025) with $100,000 of investment income and a $10,000 minimum tax
     * carryover in 2026. Federal at the graduated rates: $58,523 × 14% + $41,477 × 20.5% = $16,696.01 (no minimum tax,
     * s. 127.55(f)(i)). The minimum amount 20.5% × $100,000 = $20,500.00 (s. 127.51): the carryover applied (s.
     * 120.2(1)(b)) is nil; the year's additional tax (s. 120.2(3), which s. 127.55 doesn't lift) $20,500 − $16,696.01 =
     * $3,803.99, the carryover for next year $13,803.99. Ontario: $53,891 × 5.05% + $46,109 × 9.15% = $6,940.47; no
     * minimum tax credit; surtax 20% × $1,122.47 = $224.49; Ontario tax $7,164.96. Total tax $23,860.97.
     */
    @Test
    void aGraduatedRateEstateUnderItsMinimumAmountAddsToItsCarryover() {
        var response = calculate(
                estate(2026, "2025-06-30").investmentIncome(money("100000")).minimumTaxCarryover(money("10000")));

        var tax = response.tax();
        assertThat(tax.federalTax()).isEqualTo(money("16696.01"));
        assertThat(tax.minimumTax().minimumAmount()).isEqualTo(money("20500"));
        assertThat(tax.minimumTax().carryoverApplied()).isEqualTo(money("0"));
        assertThat(tax.minimumTax().additionalTaxes()).isEqualTo(money("3803.99"));
        assertThat(tax.minimumTax().carryoverForNextYear()).isEqualTo(money("13803.99"));
        assertThat(ontario(response).taxOnTaxableIncome()).isEqualTo(money("6940.47"));
        assertThat(ontario(response).minimumTaxCarryover()).isEqualTo(money("0"));
        assertThat(ontario(response).surtax()).isEqualTo(money("224.49"));
        assertThat(ontario(response).tax()).isEqualTo(money("7164.96"));
        assertThat(tax.totalTax()).isEqualTo(money("23860.97"));
    }

    /**
     * A graduated rate estate (death June 30, 2025, within its 36 months) with $400,000 of investment income and a
     * $30,000 carryover in 2026 pays no minimum tax (s. 127.55(f)(i)) but deducts the carryover down to its minimum
     * amount (s. 120.2(1)). Federal at the graduated rates $105,976.05; the minimum amount 20.5% × $400,000 =
     * $82,000.00; the carryover applied the lesser of $30,000 and $105,976.05 − $82,000, $23,976.05; federal tax
     * $82,000.00; no additional tax, $6,023.95 carried to the next year. Ontario at s. 6(1)'s rates $44,563.99; the
     * minimum tax credit (s. 15(1)) $23,976.05 × 5.05% ÷ 20.5% = $5,906.30; the gross tax amount $38,657.69; surtax 20%
     * × $32,839.69 + 36% × $31,211.69 = $17,804.15; Ontario tax $56,461.84. Total tax $138,461.84.
     */
    @Test
    void aGraduatedRateEstateDeductsItsCarryoverDownToItsMinimumAmount() {
        var response = calculate(
                estate(2026, "2025-06-30").investmentIncome(money("400000")).minimumTaxCarryover(money("30000")));

        var tax = response.tax();
        assertThat(tax.federalTaxOnTaxableIncome()).isEqualTo(money("105976.05"));
        assertThat(tax.minimumTax().minimumAmount()).isEqualTo(money("82000"));
        assertThat(tax.minimumTax().carryoverApplied()).isEqualTo(money("23976.05"));
        assertThat(tax.minimumTax().additionalTaxes()).isEqualTo(money("0"));
        assertThat(tax.minimumTax().carryoverForNextYear()).isEqualTo(money("6023.95"));
        assertThat(tax.federalTax()).isEqualTo(money("82000"));
        assertThat(ontario(response).taxOnTaxableIncome()).isEqualTo(money("44563.99"));
        assertThat(ontario(response).minimumTaxCarryover()).isEqualTo(money("5906.30"));
        assertThat(ontario(response).surtax()).isEqualTo(money("17804.15"));
        assertThat(ontario(response).tax()).isEqualTo(money("56461.84"));
        assertThat(tax.totalTax()).isEqualTo(money("138461.84"));
    }

    /**
     * The death on June 15, 2023: the estate is a graduated rate estate until June 15, 2026, when its taxation year
     * ends (s. 248(1) "graduated rate estate" (a), s. 249(4.1)), taxed at the 2026 graduated rates. $10,000 of eligible
     * dividends and $20,000 of investment income: the 38% gross-up $3,800, net and taxable income $33,800. Federal 14% ×
     * $33,800 = $4,732.00 less 6/11 of the gross-up (s. 121), $2,072.73: $2,659.27. Ontario 5.05% × $33,800 = $1,706.90
     * less 36.3158% of the gross-up (s. 19.1(b)), $1,380.00: $326.90. Total tax $2,986.17. No minimum tax (s.
     * 127.55(f)(i)); the minimum amount 20.5% × $30,000 (no gross-up, s. 127.52(1)(f)) = $6,150.00, so the year's
     * additional taxes $3,490.73, carried under the year's last day.
     */
    @Test
    void aGraduatedRateEstatesLastYearEndsWithItsThirtySixMonths() {
        var response = calculate(estate(2026, "2023-06-15")
                .taxYearEnd(day("2026-06-15"))
                .eligibleDividends(money("10000"))
                .investmentIncome(money("20000")));

        var tax = response.tax();
        assertThat(tax.taxableIncome()).isEqualTo(money("33800"));
        assertThat(tax.federalTaxOnTaxableIncome()).isEqualTo(money("4732"));
        assertThat(tax.federalDividendTaxCredit()).isEqualTo(money("2072.73"));
        assertThat(tax.federalTax()).isEqualTo(money("2659.27"));
        assertThat(ontario(response).taxOnTaxableIncome()).isEqualTo(money("1706.90"));
        assertThat(ontario(response).dividendTaxCredit()).isEqualTo(money("1380"));
        assertThat(ontario(response).tax()).isEqualTo(money("326.90"));
        assertThat(tax.totalTax()).isEqualTo(money("2986.17"));
        assertThat(tax.minimumTax().minimumAmount()).isEqualTo(money("6150"));
        assertThat(tax.minimumTax().additionalTaxes()).isEqualTo(money("3490.73"));
        assertThat(tax.minimumTax().carryoverByYear()).containsExactly(Map.entry(day("2026-06-15"), money("3490.73")));
    }

    /**
     * The same estate's year after its 36 months, to December 31, 2026: it is taxed as a trust other than a graduated
     * rate estate. Net and taxable income $33,800. Federal 33% × $33,800 = $11,154.00 (s. 122(1)(a)) less $2,072.73:
     * $9,081.27. Ontario 20.53% × $33,800 = $6,939.14 (s. 7.1(1)(a)), no surtax (s. 16(5)), less $1,380.00: $5,559.14.
     * Total tax $14,640.41. The minimum amount $6,150.00 is under the tax: no minimum tax. Of s. 156(1)'s days "in the
     * year" (s. 249(4.1)(b)(i): it begins after June 15) only September 15 and December 15 are its, each a quarter of
     * the year's tax by (a)(i); with no T3 before, s. 156.1(2)(b) excepts the year. Each quarter, $3,660.11, is the
     * recorded figure, a regression's: the working's $3,660.10 was a quarter of the total, and a later re-record took
     * each tax's quarter rounded on its own ($2,270.32 + $1,389.79) without a new check.
     */
    @Test
    void anEstatePastItsThirtySixMonthsIsTaxedAsATrust() {
        var response = calculate(
                estate(2026, "2023-06-15").eligibleDividends(money("10000")).investmentIncome(money("20000")));

        var tax = response.tax();
        assertThat(tax.federalTaxOnTaxableIncome()).isEqualTo(money("11154"));
        assertThat(tax.federalTax()).isEqualTo(money("9081.27"));
        assertThat(ontario(response).taxOnTaxableIncome()).isEqualTo(money("6939.14"));
        assertThat(ontario(response).surtax()).isEqualTo(money("0"));
        assertThat(ontario(response).tax()).isEqualTo(money("5559.14"));
        assertThat(tax.totalTax()).isEqualTo(money("14640.41"));
        assertThat(tax.minimumTax().minimumAmount()).isEqualTo(money("6150"));
        assertThat(tax.minimumTax().additionalTaxes()).isEqualTo(money("0"));
        assertThat(response.instalments().required()).isFalse();
        assertThat(response.instalments().precedingYearsOverThreshold()).isFalse();
        assertInstalments(response)
                .containsExactly(
                        currentYearOnly("2026-09-15", "2026-09-15", "3660.11"),
                        currentYearOnly("2026-12-15", "2026-12-15", "3660.11"));
    }

    // Foreign tax and losses

    /**
     * 2026: $40,000 of other income, a $20,000 capital gain ($10,000 taxable), $10,000 of net capital losses of other
     * years and $10,000 of foreign income with $1,500 withheld (15%, nothing deducted under s. 20(11)). Net income
     * $60,000, taxable income $50,000. Federal 14% × $50,000 = $7,000; the credit's limit divides by income less the net
     * capital losses deducted (s. 126(1)(b)(ii)(III)): $7,000 × 10,000 / 50,000 = $1,400; federal tax $5,600. Ontario
     * 5.05% × $50,000 = $2,525, the $100 the federal credit left credited (s. 21(2), under $505): $2,425. In all
     * $8,025.
     */
    @Test
    void theForeignTaxCreditsLimitIsOnIncomeLessTheNetCapitalLossesDeducted() {
        var response = calculate(estate(2026, "2025-06-30")
                .otherIncome(money("40000"))
                .capitalGains(money("20000"))
                .netCapitalLosses(Map.of(day("2025-12-31"), money("10000")))
                .foreignIncome(money("10000"))
                .foreignTaxPaid(money("1500")));

        var tax = response.tax();
        assertThat(tax.netIncome()).isEqualTo(money("60000"));
        assertThat(tax.taxableIncome()).isEqualTo(money("50000"));
        assertThat(tax.federalForeignTaxCredit()).isEqualTo(money("1400"));
        assertThat(tax.federalTax()).isEqualTo(money("5600"));
        assertThat(ontario(response).foreignTaxCredit()).isEqualTo(money("100"));
        assertThat(ontario(response).tax()).isEqualTo(money("2425"));
        assertThat(tax.totalTax()).isEqualTo(money("8025"));
    }

    /**
     * A graduated rate estate (death June 30, 2025) with $20,000 of eligible dividends, $10,000 of foreign income with
     * $1,500 withheld and $100,000 of gifts in 2026. With X deducted under s. 20(12), the credit's foreign tax is $1,500
     * − X and net income $37,600 − X. Ontario's tax is nil before s. 21 at every X (its dividend tax credit $2,760.00 is
     * past 5.05% of the income). The foreign tax is covered only where the federal tax left after the dividend tax
     * credit ($4,145.45) reaches $1,500 − X: 14% × ($37,600 − X) − $4,145.45 ≥ $1,500 − X, X ≥ $443.5465; at $443.54 a
     * cent is uncovered, so s. 20(12) deducts $443.55 (CREDIT_FIRST). Net and taxable income $37,156.45; federal tax on
     * it $5,201.90; the credit deducted (line 11180) $1,056.45; federal tax nil; Ontario's s. 21(2) credit nil. Minimum
     * tax: adjusted taxable income $29,556.45, the minimum amount $6,059.07, the special foreign tax credit (s.
     * 127.54(2)) the $1,056.45 deductible, additional tax $6,059.07 − $1,056.45 = $5,002.62. No gift is claimed where
     * the tax is nil without one: the $100,000 carried forward whole.
     */
    @Test
    void theForeignTaxDeductionIsTheLeastLeavingNoForeignTaxUncovered() {
        var response = calculate(estate(2026, "2025-06-30")
                .eligibleDividends(money("20000"))
                .foreignIncome(money("10000"))
                .foreignTaxPaid(money("1500"))
                .donations(money("100000")));

        var tax = response.tax();
        assertThat(tax.foreignNonBusinessIncomeTaxDeducted()).isEqualTo(money("443.55"));
        assertThat(tax.netIncome()).isEqualTo(money("37156.45"));
        assertThat(tax.taxableIncome()).isEqualTo(money("37156.45"));
        assertThat(tax.federalTaxOnTaxableIncome()).isEqualTo(money("5201.90"));
        assertThat(tax.federalDividendTaxCredit()).isEqualTo(money("4145.45"));
        assertThat(tax.federalForeignTaxCredit()).isEqualTo(money("1056.45"));
        assertThat(tax.federalTax()).isEqualTo(money("0"));
        assertThat(ontario(response).taxOnTaxableIncome()).isEqualTo(money("1876.40"));
        assertThat(ontario(response).dividendTaxCredit()).isEqualTo(money("2760"));
        assertThat(ontario(response).foreignTaxCredit()).isEqualTo(money("0"));
        assertThat(tax.totalTax()).isEqualTo(money("0"));
        assertThat(tax.minimumTax().netAdjustedTaxableIncome()).isEqualTo(money("29556.45"));
        assertThat(tax.minimumTax().minimumAmount()).isEqualTo(money("6059.07"));
        assertThat(tax.minimumTax().specialForeignTaxCredit()).isEqualTo(money("1056.45"));
        assertThat(tax.minimumTax().additionalTaxes()).isEqualTo(money("5002.62"));
        assertThat(tax.donationsClaimed()).isEqualTo(money("0"));
        assertThat(tax.donationsCarriedForward()).isEqualTo(money("100000"));
    }

    /**
     * $20,000 of foreign income with $4,000 withheld and $30,000 of interest, $10,000 of the foreign income paid to
     * Alex. Of the $10,000 kept the estate deducts the tax past 15% (s. 20(11)), $500: net income $39,500. Federal 14% ×
     * $39,500 = $5,530; the credit the lesser of the $1,500 of non-business-income tax and $5,530 × 9,500 / 39,500 =
     * $1,330.00 (s. 126(1)(b)(i): the country's income after the deduction), federal tax $4,200. Ontario 5.05% × $39,500
     * = $1,994.75, the $170 left credited (s. 21(2), under $479.75): $1,824.75. In all $6,024.75.
     */
    @Test
    void foreignIncomePaidOutLeavesTheTaxOnTheIncomeKept() {
        var response = calculate(estate(2026, "2025-06-30")
                .investmentIncome(money("30000"))
                .foreignIncome(money("20000"))
                .foreignTaxPaid(money("4000"))
                .allocations(List.of(Allocation.builder()
                        .name("Alex")
                        .foreignIncome(money("10000"))
                        .build())));

        var tax = response.tax();
        assertThat(tax.incomeAllocations()).isEqualTo(money("10000"));
        assertThat(tax.foreignTaxDeduction()).isEqualTo(money("500"));
        assertThat(tax.netIncome()).isEqualTo(money("39500"));
        assertThat(tax.federalTaxOnTaxableIncome()).isEqualTo(money("5530"));
        assertThat(tax.federalForeignTaxCredit()).isEqualTo(money("1330"));
        assertThat(tax.federalTax()).isEqualTo(money("4200"));
        assertThat(ontario(response).taxOnTaxableIncome()).isEqualTo(money("1994.75"));
        assertThat(ontario(response).foreignTaxCredit()).isEqualTo(money("170"));
        assertThat(ontario(response).tax()).isEqualTo(money("1824.75"));
        assertThat(tax.totalTax()).isEqualTo(money("6024.75"));
    }

    /**
     * A $10,000 capital gain in 2026 is $5,000 of taxable capital gains; s. 111(1.1)(a) makes the deduction the lesser
     * of that and the claim, so a claim of $6,000 of $8,000 of net capital losses deducts $5,000 and taxable income is
     * nil; s. 111(3)(a)(i.1) takes "the amount that was claimed", the whole $6,000, off the losses: $2,000 carries
     * forward.
     */
    @Test
    void aNetCapitalLossClaimPastTheGainsDeductsTheGainsAndUsesTheClaim() {
        var tax = calculate(estate(2026, "2025-06-30")
                        .capitalGains(money("10000"))
                        .netCapitalLosses(Map.of(day("2025-12-31"), money("8000")))
                        .netCapitalLossDeduction(money("6000")))
                .tax();

        assertThat(tax.netCapitalLossDeduction()).isEqualTo(money("5000"));
        assertThat(tax.taxableIncome()).isEqualTo(money("0"));
        assertThat(tax.netCapitalLosses()).containsExactly(Map.entry(day("2025-12-31"), money("2000")));
    }

    // A trust's top rate and its minimum tax

    /**
     * An inter vivos trust with $100,000 of investment income and $1,000 of gifts pays the top rate on all of it and
     * the trusts' gift credit rate past the first $200. Federal 33% × $100,000 = $33,000.00 (s. 122(1)(a)). The least
     * claim at the least tax is $999.99: $28 + 33% × $799.99 = $292.00 federally (s. 118.1(3) D (a)), $10.10 + 17.41% ×
     * $799.99 = $149.38 in Ontario (s. 9(21) II (a)), the same as $1,000's; $0.01 carried forward. Federal tax
     * $32,708.00; Ontario 20.53% × $100,000 = $20,530.00 (s. 7.1(1)(a)), no surtax (s. 16(5)), $20,380.62. Total
     * $53,088.62. The minimum amount 20.5% × $100,000 − 80% × $292 = $20,266.40 is under the tax: none.
     */
    @Test
    void aTrustPaysTheTopRateAndTheTrustsGiftCreditRate() {
        var response = calculate(trust().investmentIncome(money("100000")).donations(money("1000")));

        var tax = response.tax();
        assertThat(tax.federalTaxOnTaxableIncome()).isEqualTo(money("33000"));
        assertThat(tax.donationsClaimed()).isEqualTo(money("999.99"));
        assertThat(tax.donationsCarriedForward()).isEqualTo(money("0.01"));
        assertThat(tax.federalDonationCredit()).isEqualTo(money("292"));
        assertThat(tax.federalTax()).isEqualTo(money("32708"));
        assertThat(ontario(response).taxOnTaxableIncome()).isEqualTo(money("20530"));
        assertThat(ontario(response).donationCredit()).isEqualTo(money("149.38"));
        assertThat(ontario(response).surtax()).isEqualTo(money("0"));
        assertThat(ontario(response).tax()).isEqualTo(money("20380.62"));
        assertThat(tax.totalTax()).isEqualTo(money("53088.62"));
        assertThat(tax.minimumTax().minimumAmount()).isEqualTo(money("20266.40"));
        assertThat(tax.minimumTax().additionalTaxes()).isEqualTo(money("0"));
    }

    /**
     * An inter vivos trust is none of s. 127.55's, so it pays the minimum tax where it is more. $200,000 of capital
     * gains, $100,000 taxable: regular federal 33% × $100,000 = $33,000.00, Ontario 20.53% × $100,000 = $20,530.00.
     * Adjusted taxable income with the gains whole (s. 127.52(1)(d)(i)) $200,000, no exemption (s. 127.51 C (b)); the
     * minimum amount $41,000.00, the federal tax (s. 127.5), $8,000.00 carried over (s. 120.2(3)). Ontario's additional
     * tax (s. 19.2(3.1)) $8,000 × 5.05% ÷ 20.5% = $1,970.7317 with 56% on it (s. 19.2(6)), $3,074.34; Ontario tax
     * $23,604.34. Total tax $64,604.34.
     */
    @Test
    void aTrustPaysTheMinimumTax() {
        assertPaysTheMinimumTaxOnItsGains(trust().capitalGains(money("200000")));
    }

    /**
     * An alter ego trust (created 2020 by a settlor then 70) is an inter vivos trust, and while its settlor lives no
     * year includes the day s. 104(4)(a) fixes, so s. 127.55(e) doesn't lift the minimum tax: $200,000 of capital
     * gains are taxed as an inter vivos trust's (aTrustPaysTheMinimumTax's figures).
     */
    @Test
    void anAlterEgoTrustPaysTheMinimumTaxWhileItsSettlorLives() {
        assertPaysTheMinimumTaxOnItsGains(EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .trustType(TrustType.ALTER_EGO_TRUST)
                .trustCreated(day("2020-01-01"))
                .settlorDateOfBirth(day("1950-01-01"))
                .capitalGains(money("200000")));
    }

    private void assertPaysTheMinimumTaxOnItsGains(EstateIncomeTaxRequest.EstateIncomeTaxRequestBuilder request) {
        var response = calculate(request);

        var tax = response.tax();
        assertThat(tax.taxableCapitalGains()).isEqualTo(money("100000"));
        assertThat(tax.federalTaxOnTaxableIncome()).isEqualTo(money("33000"));
        assertThat(tax.minimumTax().netAdjustedTaxableIncome()).isEqualTo(money("200000"));
        assertThat(tax.minimumTax().minimumAmount()).isEqualTo(money("41000"));
        assertThat(tax.federalTax()).isEqualTo(money("41000"));
        assertThat(tax.minimumTax().additionalTaxes()).isEqualTo(money("8000"));
        assertThat(ontario(response).taxOnTaxableIncome()).isEqualTo(money("20530"));
        assertThat(ontario(response).additionalTax()).isEqualTo(money("3074.34"));
        assertThat(ontario(response).tax()).isEqualTo(money("23604.34"));
        assertThat(tax.totalTax()).isEqualTo(money("64604.34"));
    }

    /**
     * An inter vivos trust with $100,000 of investment income and $10,000 of minimum tax carried over. Federal 33% ×
     * $100,000 = $33,000.00; the minimum amount $20,500.00; the carryover applied (s. 120.2(1)) the lesser of $10,000
     * and $12,500, $10,000.00; federal tax $23,000.00, nothing left for next year. Ontario 20.53% × $100,000 =
     * $20,530.00 less the minimum tax credit (s. 15(1), (4)) $10,000 × 5.05% ÷ 20.5% = $2,463.41: $18,066.59. Total tax
     * $41,066.59.
     */
    @Test
    void aTrustDeductsItsCarryoverFederallyAndInOntario() {
        var response = calculate(trust().investmentIncome(money("100000")).minimumTaxCarryover(money("10000")));

        var tax = response.tax();
        assertThat(tax.minimumTax().minimumAmount()).isEqualTo(money("20500"));
        assertThat(tax.minimumTax().carryoverApplied()).isEqualTo(money("10000"));
        assertThat(tax.minimumTax().carryoverForNextYear()).isEqualTo(money("0"));
        assertThat(tax.federalTax()).isEqualTo(money("23000"));
        assertThat(ontario(response).minimumTaxCarryover()).isEqualTo(money("2463.41"));
        assertThat(ontario(response).tax()).isEqualTo(money("18066.59"));
        assertThat(tax.totalTax()).isEqualTo(money("41066.59"));
    }

    /**
     * An inter vivos trust with $200,000 of capital gains ($100,000 taxable) and $120,000 of interest on money borrowed
     * to buy the property (s. 20(1)(c)): net income nil (s. 3(f)), no regular tax, a $20,000 non-capital loss (s.
     * 111(8)) under December 31, 2026. Adjusted taxable income is computed again on s. 127.52(1)'s assumptions: the
     * gains whole, $200,000, less half the interest ((j)(ii)), $60,000: $140,000. The minimum amount 20.5% × $140,000 =
     * $28,700.00, the federal tax and the additional tax carried over. Ontario's additional tax $28,700 × 5.05% ÷ 20.5%
     * = $7,070.00 with 56% on it, $11,029.20, the Ontario tax. Total tax $39,729.20.
     */
    @Test
    void aTrustWithNoRegularTaxPaysTheMinimumTaxOnHalfItsInterest() {
        var response = calculate(trust().capitalGains(money("200000")).carryingCharges(money("120000")));

        var tax = response.tax();
        assertThat(tax.netIncome()).isEqualTo(money("0"));
        assertThat(tax.taxableIncome()).isEqualTo(money("0"));
        assertThat(tax.nonCapitalLosses()).containsExactly(Map.entry(day("2026-12-31"), money("20000")));
        assertThat(tax.minimumTax().netAdjustedTaxableIncome()).isEqualTo(money("140000"));
        assertThat(tax.minimumTax().minimumAmount()).isEqualTo(money("28700"));
        assertThat(tax.federalTax()).isEqualTo(money("28700"));
        assertThat(tax.minimumTax().additionalTaxes()).isEqualTo(money("28700"));
        assertThat(ontario(response).additionalTax()).isEqualTo(money("11029.20"));
        assertThat(ontario(response).tax()).isEqualTo(money("11029.20"));
        assertThat(tax.totalTax()).isEqualTo(money("39729.20"));
    }

    // Instalments

    /**
     * An inter vivos trust with $20,000 of investment income: federal $6,600.00, Ontario $4,106.00, total $10,706.00;
     * its last two T3s' bases, Part I $12,000 and Ontario $1,000 for 2025, $9,000 and $6,000 for 2024. A trust is an
     * individual (s. 104(2)): instalments on March 15 (a Sunday, paid Monday March 16: Interpretation Act s. 26), June
     * 15, September 15 and December 15, each tax on its own base (s. 156(1); Taxation Act, 2007 s. 115(1)). (a)(i)
     * $1,650.00 + $1,026.50 = $2,676.50; (a)(ii) $3,000.00 + $250.00 = $3,250.00; (b) March and June $2,250.00 +
     * $1,500.00 = $3,750.00, September and December half of what $12,000 exceeds $4,500 by, $3,750.00, and Ontario's
     * nil: $3,750.00. The reminders (s. 161(4.01)(d)), (b) on net tax owing ($13,000 and $15,000): $3,750.00, then
     * ($13,000 − $7,500) / 2 = $2,750.00. Each year's net tax owing is over $3,000: instalments are required.
     */
    @Test
    void eachTaxsInstalmentsAreOnItsOwnBase() {
        var response = calculate(trust().investmentIncome(money("20000"))
                .instalmentBasesLastYear(InstalmentBases.builder()
                        .partI(money("12000"))
                        .provincial(money("1000"))
                        .build())
                .instalmentBasesYearBefore(InstalmentBases.builder()
                        .partI(money("9000"))
                        .provincial(money("6000"))
                        .build()));

        assertThat(response.tax().totalTax()).isEqualTo(money("10706"));
        assertThat(response.instalments().required()).isTrue();
        assertThat(response.instalments().precedingYearsOverThreshold()).isTrue();
        assertInstalments(response)
                .containsExactly(
                        instalment("2026-03-15", "2026-03-16", "2676.50", "3250", "3750", "3750"),
                        instalment("2026-06-15", "2026-06-15", "2676.50", "3250", "3750", "3750"),
                        instalment("2026-09-15", "2026-09-15", "2676.50", "3250", "3750", "2750"),
                        instalment("2026-12-15", "2026-12-15", "2676.50", "3250", "3750", "2750"));
    }

    // A lifetime beneficiary's death

    /**
     * An alter ego trust (created 2015 by a settlor of 70) whose settlor, Alex, dies on June 30, 2026: its year ends
     * that day (s. 104(13.4)(a)), at whose end it is deemed to dispose of its property (s. 104(4)(a)), a $200,000 gain.
     * It received $10,000 of eligible dividends, paid to Alex. Taxable capital gains $100,000; total income $110,000.
     * s. 104(6)(b): A $10,000 less B(i)(B), the $100,000 s. 104(4) included, is below nil: nothing deducted. The
     * dividends designated to Alex (s. 104(19)): no gross-up or credit in the trust. Federal 33% × $110,000 =
     * $36,300.00, no minimum tax (s. 127.55(e)); Ontario 20.53% × $110,000 = $22,583.00. Total tax $58,883.00. Schedule
     * 12: adjusted taxable income $210,000, the minimum amount $43,050.00, $6,750.00 carried over (s. 120.2(3)). Alex's
     * slip: $10,000 of eligible dividends, $13,800 taxable. Of s. 156(1)'s days only March 15 (paid March 16) and June
     * 15 are in the year, each a quarter of $58,883.00 by (a)(i), $14,720.75; with no T3 before, none required.
     */
    @Test
    void anAlterEgoTrustsYearEndsWithItsSettlorsDeath() {
        var response = calculate(EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .trustType(TrustType.ALTER_EGO_TRUST)
                .trustCreated(day("2015-03-01"))
                .settlorDateOfBirth(day("1945-01-15"))
                .lifetimeBeneficiaryDateOfDeath(day("2026-06-30"))
                .taxYearEnd(day("2026-06-30"))
                .deemedDispositionGains(money("200000"))
                .eligibleDividends(money("10000"))
                .allocations(List.of(Allocation.builder()
                        .name("Alex")
                        .eligibleDividends(money("10000"))
                        .build())));

        assertThat(response.findDeemedDisposition().orElseThrow().date()).isEqualTo(day("2026-06-30"));
        var tax = response.tax();
        assertThat(tax.totalIncome()).isEqualTo(money("110000"));
        assertThat(tax.incomeAllocations()).isEqualTo(money("0"));
        assertThat(tax.dividendGrossUp()).isEqualTo(money("0"));
        assertThat(tax.taxableIncome()).isEqualTo(money("110000"));
        assertThat(tax.federalTax()).isEqualTo(money("36300"));
        assertThat(ontario(response).tax()).isEqualTo(money("22583"));
        assertThat(tax.totalTax()).isEqualTo(money("58883"));
        assertThat(tax.minimumTax().netAdjustedTaxableIncome()).isEqualTo(money("210000"));
        assertThat(tax.minimumTax().minimumAmount()).isEqualTo(money("43050"));
        assertThat(tax.minimumTax().additionalTaxes()).isEqualTo(money("6750"));
        assertThat(tax.slips())
                .extracting(EstateT3Slip::name, EstateT3Slip::eligibleDividends, EstateT3Slip::taxableEligibleDividends)
                .containsExactly(tuple("Alex", money("10000"), money("13800")));
        assertThat(response.instalments().required()).isFalse();
        assertInstalments(response)
                .containsExactly(
                        currentYearOnly("2026-03-15", "2026-03-16", "14720.75"),
                        currentYearOnly("2026-06-15", "2026-06-15", "14720.75"));
    }

    /**
     * A joint spousal or common-law partner trust (created 2012 by a settlor of 66) whose last lifetime beneficiary,
     * Sam, dies on April 10, 2026: the year ends that day (s. 104(13.4)(a)) with a $20,000 deemed disposition gain (s.
     * 104(4)(a)(iv)(B)). It earned $50,000 of investment income, paid to Sam. Taxable capital gains $10,000; total
     * income $60,000. s. 104(6)(b): A $50,000 less B(i)(B) $10,000: $40,000 deducted. Net and taxable income $20,000.
     * Federal 33% × $20,000 = $6,600.00 (no minimum tax, s. 127.55(e)); Ontario 20.53% × $20,000 = $4,106.00; total
     * $10,706.00. Schedule 12: adjusted taxable income $30,000, the minimum amount $6,150.00, no additional tax. Sam's
     * slip: $50,000 of other income (box 26), all that became payable (s. 104(13)(a)). Only March 15 (paid March 16) is
     * in the year: a quarter of $10,706.00, $2,676.50.
     */
    @Test
    void aJointTrustDeductsWhatIsPaidPastTheGainAtTheLaterDeath() {
        var response = calculate(EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .trustType(TrustType.JOINT_SPOUSAL_OR_COMMON_LAW_PARTNER_TRUST)
                .trustCreated(day("2012-09-01"))
                .settlorDateOfBirth(day("1946-05-20"))
                .lifetimeBeneficiaryDateOfDeath(day("2026-04-10"))
                .taxYearEnd(day("2026-04-10"))
                .deemedDispositionGains(money("20000"))
                .investmentIncome(money("50000"))
                .allocations(List.of(Allocation.builder()
                        .name("Sam")
                        .otherIncome(money("50000"))
                        .build())));

        assertThat(response.findDeemedDisposition().orElseThrow().date()).isEqualTo(day("2026-04-10"));
        var tax = response.tax();
        assertThat(tax.totalIncome()).isEqualTo(money("60000"));
        assertThat(tax.incomeAllocations()).isEqualTo(money("40000"));
        assertThat(tax.taxableIncome()).isEqualTo(money("20000"));
        assertThat(tax.federalTax()).isEqualTo(money("6600"));
        assertThat(ontario(response).tax()).isEqualTo(money("4106"));
        assertThat(tax.totalTax()).isEqualTo(money("10706"));
        assertThat(tax.minimumTax().netAdjustedTaxableIncome()).isEqualTo(money("30000"));
        assertThat(tax.minimumTax().minimumAmount()).isEqualTo(money("6150"));
        assertThat(tax.minimumTax().additionalTaxes()).isEqualTo(money("0"));
        assertThat(tax.slips())
                .extracting(EstateT3Slip::name, EstateT3Slip::otherIncome)
                .containsExactly(tuple("Sam", money("50000")));
        assertInstalments(response).containsExactly(currentYearOnly("2026-03-15", "2026-03-16", "2676.50"));
    }
}
