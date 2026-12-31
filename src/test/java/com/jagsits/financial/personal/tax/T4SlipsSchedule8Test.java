package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils.calculate;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.payroll.ContributionTablesTestUtils;
import com.jagsits.financial.payroll.PayrollDeductionCalculator;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Per-employer T4 boxes ({@link PersonalTaxRequest.T4Slip}) on {@link PersonalTaxRequest}: Schedule 8 Part 3 (without
 * self-employment), Schedule 8 Part 5 (with self-employment), multi-employer overpayments, and validation boundaries.
 */
class T4SlipsSchedule8Test implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final PersonId ALEX = PersonId.of("p1");
    private static final LocalDate BIRTH = LocalDate.parse("1985-04-15");
    private static final InflationIndex FLAT = InflationIndex.of(YEAR, Rate.ZERO);

    private final PayrollDeductionCalculator payroll = ContributionTablesTestUtils.deductions();

    @Test
    void singleT4SlipWithSelfEmploymentMatchesSchedule8Part5() {
        var slip = PersonalTaxRequest.T4Slip.builder()
                .pensionableEarnings(Money.of(50_000))
                .insurableEarnings(Money.of(50_000))
                .cpp(Money.of("2766.75"))
                .secondAdditionalCpp(Money.ZERO)
                .eiPremiums(Money.of("815.00"))
                .build();
        var request = PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(41)
                        .birthDate(BIRTH)
                        .employmentIncome(Money.of(50_000))
                        .t4Slips(List.of(slip))
                        .businesses(List.of(PersonalTaxRequest.T2125
                                .builder()
                                .grossSales(Money.of(40_000))
                                .build()))
                        .build()))
                .build();

        var response = calculate(request);
        var tax = response.people().get(ALEX).tax();

        var expected = payroll.onReturn(
                YEAR,
                PayrollDeductionCalculator.Contributor.builder()
                        .birthDate(BIRTH)
                        .build(),
                List.of(PayrollDeductionCalculator.T4Earnings.builder()
                        .pensionableEarnings(Money.of(50_000))
                        .insurableEarnings(Money.of(50_000))
                        .deducted(PayrollDeductionCalculator.Deducted.NONE.toBuilder()
                                .cpp(Money.of("2766.75"))
                                .eiPremiums(Money.of("815.00"))
                                .build())
                        .build()),
                Money.of(40_000),
                FLAT);

        assertThat(tax.selfEmployedCppPayable()).isEqualTo(expected.selfEmployedPayable());
        assertThat(tax.selfEmployedCppDeduction()).isEqualTo(expected.selfEmployedDeduction());
        assertThat(tax.federalCredits().selfEmployedCppContributions()).isEqualTo(expected.selfEmployedBaseCpp());
        assertThat(tax.federalCredits().cppContributions()).isEqualTo(expected.baseCpp());
        assertThat(tax.cppDeduction()).isEqualTo(expected.enhancedCpp());
        assertThat(tax.federalCredits().eiPremiums()).isEqualTo(expected.eiPremiums());
        assertThat(tax.selfEmployedCppPayable()).isGreaterThan(Money.ZERO);
    }

    @Test
    void twoEmployersOverMaximumProduceOverpaymentsAndZeroSelfEmployedCpp() {
        var slip1 = PersonalTaxRequest.T4Slip.builder()
                .pensionableEarnings(Money.of(90_000))
                .insurableEarnings(Money.of(68_900))
                .cpp(Money.of("4230.45"))
                .secondAdditionalCpp(Money.of("416.00"))
                .eiPremiums(Money.of("1123.07"))
                .build();
        var slip2 = PersonalTaxRequest.T4Slip.builder()
                .pensionableEarnings(Money.of(50_000))
                .insurableEarnings(Money.of(50_000))
                .cpp(Money.of("2766.75"))
                .secondAdditionalCpp(Money.ZERO)
                .eiPremiums(Money.of("815.00"))
                .build();
        var request = PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(41)
                        .birthDate(BIRTH)
                        .employmentIncome(Money.of(140_000))
                        .t4Slips(List.of(slip1, slip2))
                        .businesses(List.of(PersonalTaxRequest.T2125
                                .builder()
                                .grossSales(Money.of(25_000))
                                .build()))
                        .build()))
                .build();

        var person = calculate(request).people().get(ALEX);
        var tax = person.tax();

        assertThat(tax.selfEmployedCppPayable()).isEqualTo(Money.ZERO);
        assertThat(tax.selfEmployedCppDeduction()).isEqualTo(Money.ZERO);
        assertThat(person.step6().cppOverpayment()).isGreaterThan(Money.ZERO);
        assertThat(person.step6().eiOverpayment()).isGreaterThan(Money.ZERO);
    }

    @Test
    void t4SlipsWithoutSelfEmploymentRunsSchedule8Part3() {
        var slip = PersonalTaxRequest.T4Slip.builder()
                .pensionableEarnings(Money.of(40_000))
                .insurableEarnings(Money.of(40_000))
                .cpp(Money.of("2171.75"))
                .secondAdditionalCpp(Money.ZERO)
                .eiPremiums(Money.of("652.00"))
                .build();
        var request = PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(41)
                        .birthDate(BIRTH)
                        .employmentIncome(Money.of(40_000))
                        .t4Slips(List.of(slip))
                        .build()))
                .build();

        var tax = calculate(request).people().get(ALEX).tax();

        assertThat(tax.federalCredits().cppContributions()).isGreaterThan(Money.ZERO);
        assertThat(tax.cppDeduction()).isGreaterThan(Money.ZERO);
        assertThat(tax.federalCredits().eiPremiums()).isEqualTo(Money.of("652.00"));
        assertThat(tax.selfEmployedCppPayable()).isEqualTo(Money.ZERO);
    }

    @Test
    void t4SlipsRefusedWithPayDeductions() {
        var request = PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(41)
                        .birthDate(BIRTH)
                        .employmentIncome(Money.of(50_000))
                        .payDeductions(PersonalTaxRequest.PayDeductions.builder()
                                .baseCppContributions(Money.of(2_000))
                                .enhancedCppContributions(Money.of(400))
                                .eiPremiums(Money.of(800))
                                .build())
                        .t4Slips(List.of(PersonalTaxRequest.T4Slip.builder()
                                .pensionableEarnings(Money.of(50_000))
                                .insurableEarnings(Money.of(50_000))
                                .cpp(Money.of("2766.75"))
                                .eiPremiums(Money.of("815.00"))
                                .build()))
                        .build()))
                .build();

        assertThatThrownBy(() -> calculate(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("payDeductions");
    }

    @Test
    void t4SlipsInPartYearDoesNotRequirePensionableEarnings() {
        // Turns 70 in May 2026: part year for CPP, but T4 box 26 gives pensionable earnings directly.
        var request = PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(70)
                        .birthDate(LocalDate.parse("1956-05-10"))
                        .employmentIncome(Money.of(30_000))
                        .t4Slips(List.of(PersonalTaxRequest.T4Slip.builder()
                                .pensionableEarnings(Money.of(12_500))
                                .insurableEarnings(Money.of(30_000))
                                .cpp(Money.of("657.76"))
                                .eiPremiums(Money.of("489.00"))
                                .build()))
                        .build()))
                .build();

        var tax = calculate(request).people().get(ALEX).tax();
        assertThat(tax.federalCredits().cppContributions()).isGreaterThan(Money.ZERO);
    }
}
