package com.jagsits.financial.personal.tax.specification;

import com.jagsits.financial.common.specification.personal.InstalmentsModel;
import com.jagsits.financial.common.specification.personal.PersonalTaxCase;
import com.jagsits.financial.common.specification.personal.PersonalTaxModel;
import com.jagsits.financial.common.specification.personal.Step6Model;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Form T2125, the T1's self-employment lines and the CPP contributions on self-employed earnings (Schedule 8 Parts 4
 * and 5), each case worked by hand from the Acts and the forms before the model ran. 2026's CPP figures: the YMPE
 * $74,600 (T4127, 122nd edition, Table 8.3), the YAMPE 1.14 × $74,600 = $85,044, down to $85,000 (CPP Act s. 18.1), the
 * basic exemption $3,500 (s. 20(2)); the rates 9.9%, 2% and 8% for the self-employed and 4.95%, 1% and 4% for employees
 * (Schedules 1 and 2).
 */
class SelfEmploymentHandWorkedTest implements WithAssertions {

    private static final PersonalTaxCase.T2125.Type BUSINESS = PersonalTaxCase.T2125.Type.BUSINESS;

    /**
     * Part 3A: $56,500 of sales with $6,500 of HST collected in them, 3C $50,000, no quick method, so 3G and line 8000
     * $50,000, 3O nil, line 8299 $50,000; no cost of goods sold, line 8519 $50,000, 4A the same. Part 4: advertising
     * $2,000, meals $3,000 paid, 50% deemed (s. 67.1(1)), $1,500, a long-haul truck driver's $500 at 80% (s. 67.1(1.1),
     * (5) "specified percentage" (e)), $400, so line 8523 $1,900; office $1,500, professional fees $2,500, rent $30,000,
     * travel $2,000, CCA $8,000: line 9368 $47,900, line 9369 $2,100, 5D the same. Part 7: 7J $4,000, 7K $600, 7L
     * $900 carried in (s. 18(12)(c)), 7M $5,500; 7N, the income before them (s. 18(12)(b)), $2,100; 7P the lesser,
     * $2,100, line 9945; 7O, what (b) alone denies, $3,400 carried out. Line 9946 nil: lines 13499 $50,000 and 13500
     * nil, line 27 nil, so no self-employed earnings and no contributions (CPP Act s. 14, s. 10).
     */
    @Test
    void mealsAndAWorkSpaceTheIncomeLimits() {
        var business = PersonalTaxCase.T2125
                .of(BUSINESS)
                .grossSales(dollars(56_500))
                .salesTaxAndAdjustments(dollars(6_500))
                .advertising(dollars(2_000))
                .mealsAndEntertainment(dollars(3_000))
                .longHaulTruckDriverMeals(dollars(500))
                .officeExpenses(dollars(1_500))
                .professionalFees(dollars(2_500))
                .rent(dollars(30_000))
                .travelExpenses(dollars(2_000))
                .capitalCostAllowance(dollars(8_000))
                .workSpaceInHomeExpenses(dollars(4_000))
                .workSpaceInHomeCapitalCostAllowance(dollars(600))
                .workSpaceInHomeCarriedForward(dollars(900))
                .build();
        var c = PersonalTaxCase.nothing().businesses(List.of(business)).build();
        assertThat(PersonalTaxModel.compare(c))
                .containsAllEntriesOf(Map.ofEntries(
                        Map.entry("T2125[0].3C", "50000.00"),
                        Map.entry("T2125[0].8000", "50000.00"),
                        Map.entry("T2125[0].8299", "50000.00"),
                        Map.entry("T2125[0].8519", "50000.00"),
                        Map.entry("T2125[0].4A", "50000.00"),
                        Map.entry("T2125[0].8523", "1900.00"),
                        Map.entry("T2125[0].9368", "47900.00"),
                        Map.entry("T2125[0].9369", "2100.00"),
                        Map.entry("T2125[0].7M", "5500.00"),
                        Map.entry("T2125[0].7N", "2100.00"),
                        Map.entry("T2125[0].7O", "3400.00"),
                        Map.entry("T2125[0].7P", "2100.00"),
                        Map.entry("T2125[0].9945", "2100.00"),
                        Map.entry("T2125[0].9946", "0.00"),
                        Map.entry("T1.13499", "50000.00"),
                        Map.entry("T1.13500", "0.00"),
                        Map.entry("T1.27", "0.00"),
                        Map.entry("T1.22200", "0.00"),
                        Map.entry("T1.42100", "0.00")));
    }

    /**
     * A profession alone (Part 4): fees $90,000, expenses $10,000, line 9946 $80,000 on line 13700 (13699 $90,000), line
     * 27 $80,000, contributory all year (s. 13(1)). No employer deducted any of the $3,500 exemption, so (a) is $80,000
     * − $3,500 = $76,500 and (b) $74,600 − $3,500 = $71,100 (s. 10(1)): base 9.9% × $71,100 = $7,038.90, first 2% ×
     * $71,100 = $1,422.00 ((1.1)); second 8% × ($80,000 − $74,600) = $432.00 ((1.2)). Line 42100 $8,892.90; line 31000
     * half the base, $3,519.45 (s. 118.7 B(c)), ON428 line 58280 the same (s. 9(9)); line 22200 $3,519.45 + $1,422.00 +
     * $432.00 = $5,373.45 (s. 60(e)). Net income $80,000 − $5,373.45 = $74,626.55; line 33500 the basic personal
     * amount $16,452 and line 31000, $19,971.45. Instalments required (the tax over $3,000 this year and last): each
     * date's contributions a quarter of $8,892.90, $2,223.23 (CPP Act s. 33(3)(a)(i)), and net tax owing is line 43500
     * less them (s. 156.1(1)'s A naming taxes alone).
     */
    @Test
    void selfEmployedEarningsAlone() {
        var profession = PersonalTaxCase.T2125
                .of(PersonalTaxCase.T2125.Type.PROFESSIONAL)
                .grossSales(dollars(90_000))
                .otherExpenses(dollars(10_000))
                .build();
        var c = PersonalTaxCase.nothing()
                .businesses(List.of(profession))
                .netTaxOwingLastYear(dollars(10_000))
                .netTaxOwingYearBefore(dollars(10_000))
                .build();
        var lines = PersonalTaxModel.compare(c);
        assertThat(lines)
                .containsAllEntriesOf(Map.ofEntries(
                        Map.entry("T1.13699", "90000.00"),
                        Map.entry("T1.13700", "80000.00"),
                        Map.entry("T1.27", "80000.00"),
                        Map.entry("T1.42100", "8892.90"),
                        Map.entry("T1.31000", "3519.45"),
                        Map.entry("ON428.58280", "3519.45"),
                        Map.entry("T1.22200", "5373.45"),
                        Map.entry(PersonalTaxModel.NET_INCOME, "74626.55"),
                        Map.entry("T1.33500", "19971.45")));
        var step6 = Step6Model.step6(c, PersonalTaxModel.exactLines(c));
        assertThat(step6.totalPayable().subtract(InstalmentsModel.netTaxOwing(step6)))
                .isEqualByComparingTo("8892.90");
        var instalments = InstalmentsModel.instalments(c, step6);
        assertThat(instalments.required()).isTrue();
        assertThat(instalments.instalments())
                .extracting(i -> i.contributions().currentYear())
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(
                        new BigDecimal("2223.23"),
                        new BigDecimal("2223.23"),
                        new BigDecimal("2223.23"),
                        new BigDecimal("2223.23"));
    }

    /**
     * Beside a salary (Part 5): $50,000 of pay, its deductions worked as one employer's: (s. 8(1)) 4.95% × ($50,000 −
     * $3,500) = $2,301.75, 1% × $46,500 = $465.00, no second; the employer deducted the whole $3,500 exemption. The
     * business's $30,000 (line 27). s. 10(1): (a) $30,000 less no exemption left, (b) $71,100 less the salary on which
     * a base contribution was made, $2,301.75 ÷ 4.95% = $46,500 (s. 15(1)), $24,600: base 9.9% × $24,600 = $2,435.40;
     * first 2% × ($71,100 − $465.00 ÷ 1%) = $492.00. Second (s. 10(1.2)): the self-employed earnings alone, $30,000,
     * don't exceed $74,600: nil (Schedule 8 Part 5's lines 33 to 42 would take the band the two together reach, $5,400
     * at 8%: the form departs from the Act). Line 42100 $2,927.40; line 31000 $1,217.70; line 22200 $1,217.70 + $492.00
     * = $1,709.70; the salary's lines 30800 $2,301.75 and 22215 $465.00.
     */
    @Test
    void selfEmployedEarningsBesideASalary() {
        var business = PersonalTaxCase.T2125
                .of(BUSINESS)
                .grossSales(dollars(40_000))
                .otherExpenses(dollars(10_000))
                .build();
        var drawn = PersonalTaxCase.nothing()
                .employmentIncome(dollars(50_000))
                .payDeductionsWorked(true)
                .businesses(List.of(business))
                .build();
        var c = com.jagsits.financial.common.specification.personal.PayDeductionsModel.applied(drawn, null);
        assertThat(PersonalTaxModel.compare(c))
                .containsAllEntriesOf(Map.ofEntries(
                        Map.entry("T1.27", "30000.00"),
                        Map.entry("T1.30800", "2301.75"),
                        Map.entry("T1.42100", "2927.40"),
                        Map.entry("T1.31000", "1217.70"),
                        Map.entry("T1.22200", "1709.70")));
        assertThat(c.enhancedCppContributions()).isEqualByComparingTo("465.00");
    }

    /**
     * A business's loss beside a salary: $10,000 of pay (its deductions given: line 22215 $65), a business with $5,000
     * of sales and $20,000 of expenses, line 13500 −$15,000, line 27 the same, so no self-employed earnings (s. 14, nil
     * below). Total income $10,000 − $15,000 = −$5,000; net income nil (s. 3(f)). The non-capital loss (s. 111(8)): E(a)
     * the business's $15,000 less F, s. 3(c)'s $10,000 less s. 60(e.1)'s $65, $9,935: $5,065; T1A carries $2,000 of it
     * to the year before, $3,065 carried forward as 2026's.
     */
    @Test
    void aBusinessLossBesideASalary() {
        var business = PersonalTaxCase.T2125
                .of(BUSINESS)
                .grossSales(dollars(5_000))
                .otherExpenses(dollars(20_000))
                .build();
        var c = PersonalTaxCase.nothing()
                .employmentIncome(dollars(10_000))
                .baseCppContributions(new BigDecimal("321.75"))
                .enhancedCppContributions(dollars(65))
                .eiPremiums(dollars(163))
                .businesses(List.of(business))
                .nonCapitalLossCarriedBack(List.of(dollars(2_000)))
                .build();
        assertThat(PersonalTaxModel.nonCapitalLoss(c)).isEqualByComparingTo("5065.00");
        assertThat(PersonalTaxModel.compare(c))
                .containsAllEntriesOf(Map.ofEntries(
                        Map.entry("T1.13499", "5000.00"),
                        Map.entry("T1.13500", "-15000.00"),
                        Map.entry("T1.27", "-15000.00"),
                        Map.entry("T1.22200", "0.00"),
                        Map.entry(PersonalTaxModel.TOTAL_INCOME, "-5000.00"),
                        Map.entry(PersonalTaxModel.NET_INCOME, "0.00"),
                        Map.entry(PersonalTaxModel.NON_CAPITAL_LOSS_CARRIED_BACK, "2000.00"),
                        Map.entry(PersonalTaxModel.NON_CAPITAL_LOSSES_CARRIED_FORWARD + ".2026", "3065.00")));
    }

    private static BigDecimal dollars(long amount) {
        return BigDecimal.valueOf(amount);
    }
}
