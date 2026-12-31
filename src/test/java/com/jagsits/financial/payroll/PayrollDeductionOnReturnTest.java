package com.jagsits.financial.payroll;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * ITA s. 118.7(a) and EI Act ss. 67, 96(5) (A5): when EI overpayment is $1.00 or less, s. 96(5) denies the refund and
 * s. 118.7(a) lets the taxpayer claim all premiums paid ({@code paid - overpayment}), not the T2204 line 16 shortcut.
 */
class PayrollDeductionOnReturnTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final PayrollDeductionCalculator CALCULATOR = PayrollTestUtils.DEDUCTIONS;

    @Test
    void eiOverpaymentOfOneDollarOrLessIsClaimedInFull() {
        // 2026 EI rate 1.63%: on $2,032.64 insurable earnings (above the $2,000 refund floor), required premium is
        // $33.13 while T2204 line 7 is $32.64; line 8 = $33.13 - $32.64 = $0.49 <= $1.00 -> s. 96(5) denies the refund
        // ($0.00), so T1 line 31200 / ON428 line 58300 claim the full $33.13 paid (not T2204 line 16's $32.64).
        var contributor = PayrollDeductionCalculator.Contributor.builder()
                .birthDate(LocalDate.parse("1986-01-01"))
                .build();
        var slip = PayrollDeductionCalculator.T4Earnings.builder()
                .pensionableEarnings(Money.ZERO)
                .insurableEarnings(Money.of("2032.64"))
                .deducted(PayrollDeductionCalculator.Deducted.NONE.toBuilder()
                        .eiPremiums(Money.of("33.13"))
                        .build())
                .build();
        var onReturn = CALCULATOR.onReturn(YEAR, contributor, List.of(slip), InflationIndex.of(YEAR, Rate.ZERO));

        assertThat(onReturn.eiOverpayment()).isEqualByComparingTo(Money.ZERO);
        assertThat(onReturn.eiPremiums()).isEqualByComparingTo(Money.of("33.13"));
    }

    /**
     * CPP Act s. 10 beside a salary, 2026 (maximum pensionable earnings $74,600, additional maximum $85,000, basic
     * exemption $3,500): a $50,000 salary contributed on ($46,500 after the exemption, $2,766.75) and $80,000 of
     * self-employed earnings. (1), (1.1): the lesser of $80,000 and $71,100 - $46,500 = $24,600, at 9.9% $2,435.40 and
     * at 2% $492.00. (1.2): the earnings alone, not exceeding $85,000, over $74,600, $5,400, less no salary a second
     * additional contribution was made on, at 8% $432.00; Schedule 8 Part 5 has $832.00, on the $10,400 the salary and
     * the earnings reach together.
     */
    @Test
    void theSecondAdditionalContributionIsOnTheSelfEmployedEarningsAlone() {
        var contributor = PayrollDeductionCalculator.Contributor.builder()
                .birthDate(LocalDate.parse("1986-01-01"))
                .build();
        var slip = PayrollDeductionCalculator.T4Earnings.builder()
                .pensionableEarnings(Money.of(50_000))
                .insurableEarnings(Money.of(50_000))
                .deducted(PayrollDeductionCalculator.Deducted.NONE.toBuilder()
                        .cpp(Money.of("2766.75"))
                        .eiPremiums(Money.of("815.00"))
                        .build())
                .build();
        var onReturn = CALCULATOR.onReturn(
                YEAR, contributor, List.of(slip), Money.of(80_000), InflationIndex.of(YEAR, Rate.ZERO));

        assertThat(onReturn.selfEmployedRequired().base()).isEqualTo(Money.of("2435.40"));
        assertThat(onReturn.selfEmployedRequired().firstAdditional()).isEqualTo(Money.of("492.00"));
        assertThat(onReturn.selfEmployedRequired().secondAdditional()).isEqualTo(Money.of("432.00"));
    }

    /**
     * ITA s. 118.7 B(c): the credit is what the contributions "exceed ... the amount deductible under paragraph 60(e)"
     * by, so an odd cent's half is the deduction's alone. 2026, $47,500.10 of self-employed earnings and no salary:
     * ($47,500.10 - $3,500) x 9.9% = $4,356.01 of base contribution and x 2% = $880.00 of first additional; s. 60(e)
     * deducts half the base, $2,178.005, written $2,178.01, with the $880.00: $3,058.01; the credit is $4,356.01 -
     * $2,178.01 = $2,178.00, and the two make the $5,236.01 payable. Schedule 8 Part 4's line 15 has $2,178.01 for
     * both, a cent over.
     */
    @Test
    void theCreditIsWhatTheDeductionLeavesOfTheBaseContribution() {
        var contributor = PayrollDeductionCalculator.Contributor.builder()
                .birthDate(LocalDate.parse("1986-01-01"))
                .build();
        var onReturn = CALCULATOR.onReturn(
                YEAR, contributor, List.of(), Money.of("47500.10"), InflationIndex.of(YEAR, Rate.ZERO));

        assertThat(onReturn.selfEmployedPayable()).isEqualTo(Money.of("5236.01"));
        assertThat(onReturn.selfEmployedDeduction()).isEqualTo(Money.of("3058.01"));
        assertThat(onReturn.selfEmployedBaseCpp()).isEqualTo(Money.of("2178.00"));
    }
}
