package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Each T2125 Part's arithmetic as the form has it, worked by hand (s. 67.1's shares the 2026 ones: 50% and 80%). */
class T2125LinesTest implements WithAssertions {

    private static final Rate MEALS = Rate.of("0.5");
    private static final Rate LONG_HAUL_MEALS = Rate.of("0.8");

    private static T2125Lines of(PersonalTaxRequest.T2125 form) {
        return T2125Lines.of(form, MEALS, LONG_HAUL_MEALS);
    }

    @Test
    void businessIncomeThroughPartsThreeToSeven() {
        var lines = of(PersonalTaxRequest.T2125
                .builder()
                .grossSales(Money.of(61_000))
                .salesTaxAndAdjustments(Money.of(1_000))
                .reservesDeductedLastYear(Money.of(500))
                .otherIncome(Money.of(250))
                .openingInventory(Money.of(2_000))
                .purchases(Money.of(10_000))
                .directWageCosts(Money.of(1_000))
                .subcontracts(Money.of(500))
                .otherCosts(Money.of(500))
                .closingInventory(Money.of(3_000))
                .advertising(Money.of(1_000))
                .mealsAndEntertainment(Money.of("2000.01"))
                .longHaulTruckDriverMeals(Money.of(1_000))
                .rent(Money.of(6_000))
                .workSpaceInHomeExpenses(Money.of(1_000))
                .workSpaceInHomeCarriedForward(Money.of(500))
                .build());

        // 3C 61,000 − 1,000; 3O 500 + 250; 8299 60,000 + 750; 3V 2,000 + 10,000 + 1,000 + 500 + 500; 8518 less the
        // closing 3,000; 8519 60,750 − 11,000.
        assertThat(lines.netSales()).isEqualTo(Money.of(60_000));
        assertThat(lines.quickMethodAssistance()).isEqualTo(Money.ZERO);
        assertThat(lines.adjustedGrossSales()).isEqualTo(Money.of(60_000));
        assertThat(lines.adjustedSales()).isEqualTo(Money.of(60_000));
        assertThat(lines.reservesAndOtherIncome()).isEqualTo(Money.of(750));
        assertThat(lines.grossIncome()).isEqualTo(Money.of(60_750));
        assertThat(lines.grossBusinessIncome()).isEqualTo(Money.of(60_750));
        assertThat(lines.costs()).isEqualTo(Money.of(14_000));
        assertThat(lines.costOfGoodsSold()).isEqualTo(Money.of(11_000));
        assertThat(lines.grossProfit()).isEqualTo(Money.of(49_750));
        assertThat(lines.incomeBeforeExpenses()).isEqualTo(Money.of(49_750));
        // 8523: 50% of 2,000.01 is 1,000.005, to the cent 1,000.01; 80% of 1,000 is 800.
        assertThat(lines.mealsAndEntertainment()).isEqualTo(Money.of("1800.01"));
        // 9368: 1,000 + 1,800.01 + 6,000; 9369 49,750 − 8,800.01.
        assertThat(lines.totalExpenses()).isEqualTo(Money.of("8800.01"));
        assertThat(lines.netIncomeBeforeAdjustments()).isEqualTo(Money.of("40949.99"));
        assertThat(lines.netIncomeAfterAdjustments()).isEqualTo(Money.of("40949.99"));
        // Part 7: 7M 1,000 + 500, all of it allowed under 7N.
        assertThat(lines.workSpaceInHomeSubtotal()).isEqualTo(Money.of(1_500));
        assertThat(lines.workSpaceInHomeIncomeLimit()).isEqualTo(Money.of("40949.99"));
        assertThat(lines.workSpaceInHomeCarryForward()).isEqualTo(Money.ZERO);
        assertThat(lines.workSpaceInHomeAllowable()).isEqualTo(Money.of(1_500));
        assertThat(lines.workSpaceInHome()).isEqualTo(Money.of(1_500));
        assertThat(lines.netIncome()).isEqualTo(Money.of("39449.99"));
    }

    @Test
    void professionalIncomeUnderTheQuickMethodHasNoCostOfGoodsSold() {
        var lines = of(PersonalTaxRequest.T2125
                .builder()
                .type(PersonalTaxRequest.T2125.Type.PROFESSIONAL)
                .grossSales(Money.of(11_300))
                .salesTaxAndAdjustments(Money.of(1_300))
                .quickMethodTaxCollected(Money.of(1_300))
                .quickMethodTaxRemitted(Money.of("994.40"))
                .build());

        // 3J 11,300 − 1,300; 3M 1,300 − 994.40; 3N and 8299 10,305.60; 4A is 8299 (Part 3D not filled).
        assertThat(lines.netSales()).isEqualTo(Money.of(10_000));
        assertThat(lines.quickMethodAssistance()).isEqualTo(Money.of("305.60"));
        assertThat(lines.adjustedGrossSales()).isEqualTo(Money.of("10305.60"));
        assertThat(lines.grossIncome()).isEqualTo(Money.of("10305.60"));
        assertThat(lines.grossBusinessIncome()).isNull();
        assertThat(lines.costs()).isNull();
        assertThat(lines.costOfGoodsSold()).isNull();
        assertThat(lines.grossProfit()).isNull();
        assertThat(lines.incomeBeforeExpenses()).isEqualTo(Money.of("10305.60"));
        assertThat(lines.netIncome()).isEqualTo(Money.of("10305.60"));
    }

    @Test
    void workSpaceInHomeLimitedToTheIncomeBeforeItTheRestCarriedForward() {
        var lines = of(PersonalTaxRequest.T2125
                .builder()
                .grossSales(Money.of(20_000))
                .motorVehicleExpenses(Money.of(16_000))
                .workSpaceInHomeExpenses(Money.of(3_000))
                .workSpaceInHomeCapitalCostAllowance(Money.of(500))
                .workSpaceInHomeCarriedForward(Money.of(2_000))
                .build());

        // 5D 4,000; 7M 3,000 + 500 + 2,000; 7P the lesser of 7M and 7N; 7O 5,500 − 4,000 (s. 18(12)(b), (c)).
        assertThat(lines.netIncomeAfterAdjustments()).isEqualTo(Money.of(4_000));
        assertThat(lines.workSpaceInHomeSubtotal()).isEqualTo(Money.of(5_500));
        assertThat(lines.workSpaceInHomeIncomeLimit()).isEqualTo(Money.of(4_000));
        assertThat(lines.workSpaceInHomeAllowable()).isEqualTo(Money.of(4_000));
        assertThat(lines.workSpaceInHome()).isEqualTo(Money.of(4_000));
        assertThat(lines.workSpaceInHomeCarryForward()).isEqualTo(Money.of(1_500));
        assertThat(lines.netIncome()).isEqualTo(Money.ZERO);
    }

    @Test
    void lossMakesNoWorkSpaceClaimAndCarriesItAll() {
        var lines = of(PersonalTaxRequest.T2125
                .builder()
                .grossSales(Money.of(2_000))
                .rent(Money.of(12_000))
                .workSpaceInHomeExpenses(Money.of(1_000))
                .build());

        // 9369 −10,000: 7N nil, so 7P nil and 7O 1,000; the loss is 9946's whole.
        assertThat(lines.netIncomeBeforeAdjustments()).isEqualTo(Money.of(-10_000));
        assertThat(lines.workSpaceInHomeIncomeLimit()).isEqualTo(Money.ZERO);
        assertThat(lines.workSpaceInHomeAllowable()).isEqualTo(Money.ZERO);
        assertThat(lines.workSpaceInHomeCarryForward()).isEqualTo(Money.of(1_000));
        assertThat(lines.netIncome()).isEqualTo(Money.of(-10_000));
    }

    @Test
    void longHaulTruckDriverMealsAtTheSpecifiedPercentage() {
        var lines = of(PersonalTaxRequest.T2125
                .builder()
                .grossSales(Money.of(20_000))
                .longHaulTruckDriverMeals(Money.of(5_000))
                .build());

        assertThat(lines.mealsAndEntertainment()).isEqualTo(Money.of(4_000));
        assertThat(lines.netIncome()).isEqualTo(Money.of(16_000));
    }
}
