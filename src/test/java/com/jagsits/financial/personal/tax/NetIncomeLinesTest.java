package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * T1 line 23200 as the total of its parts by their provisions, and the lines the T1 adds from the others (23300, 23400,
 * 25700, 40400, 40600): every deduction is written, so line 23600 is line 23400 less line 23500 and line 26000 line 23600
 * less line 25700. Worked from the form before the engine ran: total income $60,000 (employment $57,000, split income
 * $2,000, foreign income $1,000); line 23200 the split income $2,000, s. 20(11)'s $300 − 15% × $1,000 = $150 and a
 * shareholder's loan repaid $1,000, $3,150.00.
 */
class NetIncomeLinesTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();

    @Test
    void lineTwentyThreeTwoHundredIsItsPartsAndEveryDeductionIsWritten() {
        var tax = tax(PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .age(50)
                .province(Province.ON)
                .employmentIncome(Money.of(57_000))
                .otherIncome(Money.of(2_000))
                .splitOtherIncome(Money.of(2_000))
                .interestAndInvestmentIncome(Money.of(1_000))
                .foreignNonBusinessIncome(Money.of(1_000))
                .foreignNonBusinessTaxPaid(Money.of(300))
                .foreignNonBusinessIncomeTaxDeducted(Money.ZERO)
                .shareholderLoanRepaid(Money.of(1_000))
                .rrspDeduction(Money.of(5_000))
                .unionDues(Money.of(500))
                .build());

        assertThat(tax.totalIncome()).isEqualTo(Money.of(60_000));
        assertThat(tax.otherDeductions()).isEqualTo(Money.of("3150.00"));
        assertThat(tax.unionDues()).isEqualTo(Money.of(500));
        assertThat(tax.netIncomeDeductions()).isEqualTo(Money.of("8650.00").plus(requireNonNull(tax.cppDeduction())));
        assertLinesAddUp(tax);
    }

    @Test
    void theEstatesTerminalLossIsOnLineTwentyThreeTwoHundred() {
        var tax = tax(PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .age(70)
                .province(Province.ON)
                .dateOfDeath(LocalDate.parse("2026-08-01"))
                .pensionPlanIncome(Money.of(30_000))
                .terminalLossTransferred(Money.of(400))
                .build());

        assertThat(tax.terminalLossTransferred()).isEqualTo(Money.of(400));
        assertThat(tax.otherDeductions()).isEqualTo(Money.of(400));
        assertLinesAddUp(tax);
    }

    private void assertLinesAddUp(PersonalTax tax) {
        assertThat(tax.netIncome())
                .isEqualTo(tax.netIncomeBeforeAdjustments()
                        .minus(tax.oasRecovery())
                        .atLeastZero());
        assertThat(tax.taxableIncome())
                .isEqualTo(tax.netIncome().minus(tax.taxableIncomeDeductions()).atLeastZero());
        assertThat(tax.federalTaxWithSplitIncome())
                .isEqualTo(tax.federalTaxOnTaxableIncome().plus(tax.federalSplitIncomeTax()));
        assertThat(tax.federalTax()).isEqualTo(tax.basicFederalTax().minus(tax.federalForeignTaxCredit()));
        assertThat(tax.federalTaxAfterCredits()).isEqualTo(tax.federalTax());
    }

    private PersonalTax tax(PersonalTaxRequest.Taxpayer taxpayer) {
        return calculator
                .calculate(normalizer.normalize(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(taxpayer))
                        .build()))
                .people()
                .get(ALEX)
                .tax();
    }
}
