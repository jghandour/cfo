package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import java.math.BigDecimal;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * {@link T3Policy.ForeignTaxDeduction#CREDIT_FIRST}'s search past its first round (ElectingT3Return's creditFirst), each
 * case a graduated rate estate in Ontario in 2026 worked by hand from the Acts: the tax 14% (ITA s. 117(2)) and 5.05%
 * (Taxation Act, 2007 s. 6(1)), the gift credit 14% of the first $200 and 29% of the rest (s. 118.1(3)), Ontario's
 * 5.05% and 11.16% (s. 9(21)), the gifts at most 75% of income (s. 118.1(1) "total gifts"), the foreign tax credit the
 * lesser of the tax paid and the tax otherwise payable times the foreign income over income (s. 126(1)), Ontario's the
 * lesser of the tax that leaves and its own tax times that ratio (s. 21(2)), and what s. 20(12) deducts no longer tax
 * to credit (s. 126(7) "non-business-income tax" (c)).
 */
class T3ForeignTaxDeductionSearchTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);

    private static final InflationIndex PRICES = InflationIndex.of(YEAR, Rate.ZERO);

    private static final PersonalTaxEngine engine = PersonalTaxEngineTestUtils.taxEngine();

    /**
     * A round's deduction falling: $400 of foreign income, $60 of foreign tax (15%, all creditable, s. 20(11)), and
     * $1,000 of gifts claimed, which s. 118.1(1) holds to 75% of income. Worked before the engine ran.
     *
     * <p>Nothing deducted: income $400, gifts $300, tax $56.00 less a credit of $28 + 29% × $100 = $57, so nil;
     * Ontario $20.20 less $10.10 + 11.16% × $100 = $21.26, nil. No tax, so no credit: all $60 is uncovered.
     *
     * <p>$60 deducted: income $340, gifts $255, tax $47.60 less $28 + 29% × $55 = $43.95 leaves $3.65, which a credit
     * would take: only $56.35 uncovered, less than was deducted. A dollar deducted takes 14 cents off the tax and 21.75
     * off the gift credit (29% of 75 cents), so the tax rises as the income falls.
     *
     * <p>The least deduction the credits cover the rest of is $55.87: income $344.13, gifts $258.09 (75% is
     * $258.0975), tax $48.18 less $28 + 29% × $58.09 = $44.85 leaves $3.33, the federal credit, of the $4.13 left
     * creditable; Ontario $17.38 less $10.10 + 11.16% × $58.09 = $16.58 leaves $0.80, the lesser with the $0.80 left
     * ($4.13 − $3.33): $3.33 + $0.80 is the $4.13, no tax. At $55.86 the same credits ($3.33 and $0.80) leave a cent
     * of $4.14.
     */
    @Test
    void aDeductionPastWhatTheCreditsLeaveComesBackToTheLeastTheyCover() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .foreignIncome(Money.of(400))
                .foreignTaxPaid(Money.of(60))
                .donations(Money.of(1_000))
                .donationsClaimed(new Claim.Given(Money.of(1_000)))
                .build();

        var chosen = engine.graduatedRateEstate(YEAR, income, PRICES);

        assertThat(chosen.foreignNonBusinessIncomeTaxDeducted()).isEqualTo(Money.of("55.87"));
        assertThat(chosen.netIncome()).isEqualTo(Money.of("344.13"));
        assertThat(chosen.donationsClaimed()).isEqualTo(Money.of("258.09"));
        assertThat(chosen.federalTaxOnTaxableIncome()).isEqualTo(Money.of("48.18"));
        assertThat(chosen.federalDonationCredit()).isEqualTo(Money.of("44.85"));
        assertThat(chosen.federalForeignTaxCredit()).isEqualTo(Money.of("3.33"));
        assertThat(chosen.federalTax()).isEqualTo(Money.ZERO);
        var ontario = (OntarioEstateTaxAmounts) chosen.provincial();
        assertThat(ontario.taxOnTaxableIncome()).isEqualTo(Money.of("17.38"));
        assertThat(ontario.donationCredit()).isEqualTo(Money.of("16.58"));
        assertThat(ontario.foreignTaxCredit()).isEqualTo(Money.of("0.80"));
        assertThat(chosen.totalTax()).isEqualTo(Money.ZERO);
        assertThat(leftUncredited(chosen, Money.of(60))).isEqualTo(Money.ZERO);
        // No lesser deduction has its credits take all the foreign tax it leaves.
        for (int cents = 0; cents < 5_587; cents++) {
            Money deducted = Money.of(BigDecimal.valueOf(cents, 2));
            assertThat(leftUncredited(deducting(income, deducted), Money.of(60)))
                    .as("deducting %s", deducted)
                    .isGreaterThan(Money.ZERO);
        }
    }

    /**
     * A probe refused past the first: $1,000 of foreign income with $150 of foreign tax and $1,000 of interest, less
     * $950 of carrying charges (s. 20(1)(c)), $1,000 paid to Alex and claimed on line 29, line 28 nil. Worked before
     * the engine ran.
     *
     * <p>Nothing deducted: income before the allocations $1,050, line 27 $1,000, net income $50, tax $7.00 and Ontario
     * $2.53. s. 126(1) allows the lesser of $150 and $7.00 × 1,000 / 50 = $140, of which the tax takes $7.00; Ontario
     * the lesser of the $10 that leaves and $2.53 × 1,000 / 50, so $10, of which its tax takes $2.53: $140.47
     * uncovered.
     *
     * <p>$140.47 deducted leaves $909.53 of income before the allocations, less than the $1,000 line 29 claims (s.
     * 104(6)(b): at most the income paid out): refused. The most that leaves line 29 its $1,000 is $50, the income
     * $1,000; a cent more and the request is refused. At $50 the income is nil and so the tax, as with nothing
     * deducted.
     */
    @Test
    void aDeductionThatLineTwentyNineRefusesStopsAtTheMostItAllows() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .foreignIncome(Money.of(1_000))
                .foreignTaxPaid(Money.of(150))
                .investmentIncome(Money.of(1_000))
                .carryingCharges(Money.of(950))
                .amountsDesignated(T3Return.NOT_DESIGNATED)
                .incomeAllocations(Money.of(1_000))
                .allocations(List.of(EstateAllocation.builder()
                        .name("Alex")
                        .otherIncome(Money.of(1_000))
                        .build()))
                .build();

        var chosen = engine.graduatedRateEstate(YEAR, income, PRICES);

        assertThat(chosen.foreignNonBusinessIncomeTaxDeducted()).isEqualTo(Money.of(50));
        assertThat(chosen.incomeAllocations()).isEqualTo(Money.of(1_000));
        assertThat(chosen.netIncome()).isEqualTo(Money.ZERO);
        assertThat(chosen.federalForeignTaxCredit()).isEqualTo(Money.ZERO);
        assertThat(chosen.totalTax()).isEqualTo(Money.ZERO);
        var atNil = deducting(income, Money.ZERO);
        assertThat(atNil.netIncome()).isEqualTo(Money.of(50));
        assertThat(atNil.federalForeignTaxCredit()).isEqualTo(Money.of(7));
        var ontarioAtNil = (OntarioEstateTaxAmounts) atNil.provincial();
        assertThat(ontarioAtNil.taxOnTaxableIncome()).isEqualTo(Money.of("2.53"));
        assertThat(ontarioAtNil.foreignTaxCredit()).isEqualTo(Money.of(10));
        assertThat(atNil.totalTax()).isEqualTo(Money.ZERO);
        assertThatThrownBy(() -> deducting(income, Money.of("50.01")))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("incomeAllocations"));
        // Same request with line 28 left out (null): probes refuse deductions above $50 just as when line 28 is nil.
        var withoutLine28 = income.toBuilder().amountsDesignated(null).build();
        var chosenWithoutLine28 = engine.graduatedRateEstate(YEAR, withoutLine28, PRICES);
        assertThat(chosenWithoutLine28.foreignNonBusinessIncomeTaxDeducted()).isEqualTo(Money.of(50));
        assertThat(chosenWithoutLine28.incomeAllocations()).isEqualTo(Money.of(1_000));
        assertThat(chosenWithoutLine28.totalTax()).isEqualTo(Money.ZERO);
    }

    /**
     * A cap that moves under the deduction, the rounds running out and a cent more past its cap: $270 of eligible
     * dividends and $100 of foreign income with $7 of foreign tax, less $150 of carrying charges, all of both paid to
     * Alex. The payouts pass the income, so the slip is their part within it (s. 104(6)(b) A), the foreign tax the
     * trust keeps that on the foreign income it keeps (s. 104(22)), and with no income left there is no tax to credit:
     * all the tax kept is uncovered. Worked after the engine ran.
     *
     * <p>The income before the allocations is $220 less the deduction; a dollar of dividends paid takes $1.38 off the
     * income left (its 38% gross-up with it, s. 82(1)(b)), a dollar of foreign income $1. With $2.25 deducted, $217.75:
     * $183.02 of dividends and $67.78 of foreign income leave $86.98 of dividends kept, grossed up $33.05 (to
     * $120.03), and $217.75 − $183.02 − $67.78 + $33.05 = nil; the trust keeps $32.22 of the foreign income, so
     * $7 × 32.22% = $2.26 of the tax. With $2.26 deducted, $217.74: a cent of dividends less ($183.01, the gross-up
     * $33.06 on $86.99) makes room for a cent of foreign income more ($67.79), nil left again; the trust keeps $32.21,
     * so $2.25 of the tax, less than was deducted. So $2.25 is the most the trust can deduct: the rounds go from one to
     * the other until they run out, and the cent more is past the tax kept.
     */
    @Test
    void theDeductionStaysWithinTheTaxKeptWhereACentMoreMovesThePayouts() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .eligibleDividends(Money.of(270))
                .foreignIncome(Money.of(100))
                .foreignTaxPaid(Money.of(7))
                .carryingCharges(Money.of(150))
                .allocations(List.of(EstateAllocation.builder()
                        .name("Alex")
                        .eligibleDividends(Money.of(270))
                        .foreignIncome(Money.of(100))
                        .build()))
                .build();

        var chosen = engine.graduatedRateEstate(YEAR, income, PRICES);

        assertThat(chosen.foreignNonBusinessIncomeTaxDeducted()).isEqualTo(Money.of("2.25"));
        assertThat(chosen.slips().getFirst().eligibleDividends()).isEqualTo(Money.of("183.02"));
        assertThat(chosen.slips().getFirst().foreignIncome()).isEqualTo(Money.of("67.78"));
        assertThat(chosen.incomeAllocations()).isEqualTo(Money.of("250.80"));
        assertThat(chosen.dividendGrossUp()).isEqualTo(Money.of("33.05"));
        assertThat(chosen.netIncome()).isEqualTo(Money.ZERO);
        assertThat(chosen.totalTax()).isEqualTo(Money.ZERO);
        assertThatThrownBy(() -> deducting(income, Money.of("2.26")))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("foreignNonBusinessIncomeTaxDeducted"));
    }

    /**
     * Slow fixed-point convergence resolved by galloping past the fixed-point rounds: $800 of foreign income with $120
     * of foreign tax, $14.80 of carrying charges and $5,000 of gifts, the claim left to the return (the least that
     * leaves the tax least). The foreign income is more than the income, so s. 126(1)'s limit is more than the tax and
     * what it allows past the tax taken is no longer Ontario's to credit (s. 21(2) D); each round's gift claim, set by
     * Ontario's tax, leaves a little less federal tax than the tax left creditable, so each round finds a little more
     * uncovered and once the fixed-point rounds run out the search gallops to $115.87. Worked after the engine ran.
     *
     * <p>$115.87 deducted: income $669.33, tax $93.71, Ontario $33.80, $4.13 of the foreign tax left. Ontario's tax is
     * nil from a gift credit of $33.795, so from $200 + ($33.795 − $10.10) / 11.16% = $412.33 of gifts; their federal
     * credit, $28 + 29% × $212.33 = $89.58, leaves $4.13 of tax, the $4.13 left creditable: nothing uncovered, no tax,
     * and a cent less of gifts leaves a cent of federal tax. At $115.86 the same gifts leave the same $4.13 of tax, a
     * cent less than the $4.14 left.
     */
    @Test
    void theSearchGoesOnACentAtATimeOnceItsRoundsRunOut() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .foreignIncome(Money.of(800))
                .foreignTaxPaid(Money.of(120))
                .carryingCharges(Money.of("14.80"))
                .donations(Money.of(5_000))
                .build();

        var chosen = engine.graduatedRateEstate(YEAR, income, PRICES);

        assertThat(chosen.foreignNonBusinessIncomeTaxDeducted()).isEqualTo(Money.of("115.87"));
        assertThat(chosen.netIncome()).isEqualTo(Money.of("669.33"));
        assertThat(chosen.donationsClaimed()).isEqualTo(Money.of("412.33"));
        assertThat(chosen.federalTaxOnTaxableIncome()).isEqualTo(Money.of("93.71"));
        assertThat(chosen.federalDonationCredit()).isEqualTo(Money.of("89.58"));
        assertThat(chosen.federalForeignTaxCredit()).isEqualTo(Money.of("4.13"));
        assertThat(chosen.federalTax()).isEqualTo(Money.ZERO);
        var ontario = (OntarioEstateTaxAmounts) chosen.provincial();
        assertThat(ontario.taxOnTaxableIncome()).isEqualTo(Money.of("33.80"));
        assertThat(ontario.donationCredit()).isEqualTo(Money.of("33.80"));
        assertThat(ontario.foreignTaxCredit()).isEqualTo(Money.ZERO);
        assertThat(chosen.totalTax()).isEqualTo(Money.ZERO);
        assertThat(leftUncredited(chosen, Money.of(120))).isEqualTo(Money.ZERO);
        var aCentLess = deducting(income, Money.of("115.86"));
        assertThat(aCentLess.donationsClaimed()).isEqualTo(Money.of("412.33"));
        assertThat(leftUncredited(aCentLess, Money.of(120))).isEqualTo(Money.CENT);
    }

    /**
     * Zero deduction when a single cent deducted already violates explicit line 29: $1,000 foreign income with $150
     * foreign tax, $1,000 investment income, $1,000 carrying charges, and line 29 given as $1,000. At nil deducted the
     * income is $1,000 (valid), so any positive s. 20(12) deduction shrinks line 27 below $1,000 and is refused; the
     * search resolves back to nil.
     */
    @Test
    void aSingleCentRefusedByLineTwentyNineLeavesNoDeduction() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .foreignIncome(Money.of(1_000))
                .foreignTaxPaid(Money.of(150))
                .investmentIncome(Money.of(1_000))
                .carryingCharges(Money.of(1_000))
                .amountsDesignated(T3Return.NOT_DESIGNATED)
                .incomeAllocations(Money.of(1_000))
                .allocations(List.of(EstateAllocation.builder()
                        .name("Alex")
                        .otherIncome(Money.of(1_000))
                        .build()))
                .build();

        var chosen = engine.graduatedRateEstate(YEAR, income, PRICES);

        assertThat(chosen.foreignNonBusinessIncomeTaxDeducted()).isEqualTo(Money.ZERO);
        assertThat(chosen.incomeAllocations()).isEqualTo(Money.of(1_000));
        assertThat(chosen.netIncome()).isEqualTo(Money.ZERO);
    }

    /**
     * Explicit foreign tax credit claim bounds the s. 20(12) deduction: $1,000 foreign income with $100 foreign tax,
     * $440 of gifts claimed (leaving $42.40 federal and $13.62 Ontario tax at nil deducted, so $43.98 is uncovered),
     * and an explicit federal credit claim of $60: s. 20(12) is capped at the $40 left creditable after the given $60
     * credit claim ($40.00 deducted, $36.80 federal and $11.60 Ontario credit on the remaining $960, zero tax).
     */
    @Test
    void anExplicitForeignTaxCreditClaimBoundsTheDeduction() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .foreignIncome(Money.of(1_000))
                .foreignTaxPaid(Money.of(100))
                .donations(Money.of(440))
                .donationsClaimed(new Claim.Given(Money.of(440)))
                .foreignTaxCreditClaimed(new Claim.Given(Money.of(60)))
                .build();

        var chosen = engine.graduatedRateEstate(YEAR, income, PRICES);

        assertThat(chosen.foreignNonBusinessIncomeTaxDeducted()).isEqualTo(Money.of(40));
        assertThat(chosen.federalForeignTaxCredit()).isEqualTo(Money.of("36.80"));
        assertThat(((OntarioEstateTaxAmounts) chosen.provincial()).foreignTaxCredit())
                .isEqualTo(Money.of("11.60"));
        assertThat(chosen.totalTax()).isEqualTo(Money.ZERO);
    }

    private static GraduatedRateEstateTax deducting(EstateIncome income, Money deducted) {
        return engine.graduatedRateEstate(
                YEAR,
                income.toBuilder().foreignNonBusinessIncomeTaxDeducted(deducted).build(),
                PRICES);
    }

    /**
     * What of the creditable foreign tax the return neither deducts (s. 20(12)) nor credits, federally or in Ontario:
     * read where Ontario's credit is no more than its tax.
     */
    private static Money leftUncredited(GraduatedRateEstateTax tax, Money creditable) {
        return creditable
                .minus(tax.foreignNonBusinessIncomeTaxDeducted())
                .minus(tax.federalForeignTaxCredit())
                .minus(((OntarioEstateTaxAmounts) tax.provincial()).foreignTaxCredit());
    }
}
