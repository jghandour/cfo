package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Deflatable.deflateNullable;
import static com.jagsits.financial.common.form.Form.T2125;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One business's Form T2125, worked from its request (ITA s. 9, 18(1)(a), (h), 67.1, 18(12)): net income is the
 * profit, expenses the business part only, meals at their deductible share and the work space in the home limited to
 * the income before it, the rest carried forward. Part 3D's lines are left out of a professional's (none filled).
 *
 * @param workSpaceInHomeIncomeLimit 5D at least nil: s. 18(12)(b)'s income from the business before the work space
 * @param workSpaceInHomeCarryForward what s. 18(12)(b) denies, deductible next year (s. 18(12)(c)): next year's 7L
 */
@Builder(toBuilder = true)
public record T2125Lines(
        @FormLine(form = T2125, line = "Part 1", name = "Business name") @Nullable
        String name,

        PersonalTaxRequest.T2125.Type type,

        @FormLine(form = T2125, line = "3C", name = "Subtotal: Amount 3A minus amount 3B", precision = Precision.CENTS)
        @FormLine(form = T2125, line = "3J", name = "Subtotal: Amount 3H minus amount 3I", precision = Precision.CENTS)
        Money netSales,

        @FormLine(form = T2125, line = "3F", name = "Subtotal: Amount 3D minus amount 3E", precision = Precision.CENTS)
        @FormLine(form = T2125, line = "3M", name = "Subtotal: Amount 3K minus amount 3L", precision = Precision.CENTS)
        Money quickMethodAssistance,

        @FormLine(form = T2125, line = "3G", name = "Adjusted gross sales", precision = Precision.CENTS)
        @FormLine(form = T2125, line = "3N", name = "Adjusted professional fees", precision = Precision.CENTS)
        Money adjustedGrossSales,

        @FormLine(
                form = T2125,
                line = "8000",
                name = "Adjusted gross sales (amount 3G) or adjusted professional fees (amount 3N)",
                precision = Precision.CENTS)
        Money adjustedSales,

        @FormLine(form = T2125, line = "3O", name = "Subtotal: Line 8290 plus line 8230", precision = Precision.CENTS)
        Money reservesAndOtherIncome,

        @FormLine(
                form = T2125,
                line = "8299",
                name = "Gross business or professional income",
                precision = Precision.CENTS)
        Money grossIncome,

        @FormLine(
                form = T2125,
                line = "3P",
                name = "Gross business income (line 8299 of Part 3C)",
                precision = Precision.CENTS)
        @Nullable
        Money grossBusinessIncome,

        @FormLine(form = T2125, line = "3V", name = "Subtotal: Add amounts 3Q to 3U.", precision = Precision.CENTS)
        @Nullable
        Money costs,

        @FormLine(form = T2125, line = "8518", name = "Cost of goods sold", precision = Precision.CENTS) @Nullable
        Money costOfGoodsSold,

        @FormLine(form = T2125, line = "8519", name = "Gross profit (or loss)", precision = Precision.CENTS) @Nullable
        Money grossProfit,

        @FormLine(
                form = T2125,
                line = "4A",
                name =
                        "Gross business or professional income (line 8299 of Part 3C) or Gross profit (line 8519 of Part 3D)",
                precision = Precision.CENTS)
        Money incomeBeforeExpenses,

        @FormLine(form = T2125, line = "8523", name = "Meals and entertainment", precision = Precision.CENTS)
        Money mealsAndEntertainment,

        @FormLine(form = T2125, line = "9368", name = "Total expenses", precision = Precision.CENTS)
        Money totalExpenses,

        @FormLine(
                form = T2125,
                line = "9369",
                name = "Net income (loss) before adjustments",
                precision = Precision.CENTS)
        Money netIncomeBeforeAdjustments,

        @FormLine(form = T2125, line = "5D", name = "Net income (loss) after adjustments", precision = Precision.CENTS)
        Money netIncomeAfterAdjustments,

        @FormLine(form = T2125, line = "7M", name = "Subtotal: Add amounts 7J to 7L.", precision = Precision.CENTS)
        Money workSpaceInHomeSubtotal,

        @FormLine(
                form = T2125,
                line = "7N",
                name = "Net income (loss) after adjustments (amount 5D)",
                precision = Precision.CENTS)
        Money workSpaceInHomeIncomeLimit,

        @FormLine(
                form = T2125,
                line = "7O",
                name = "Business-use-of-home expenses available to carry forward",
                precision = Precision.CENTS)
        Money workSpaceInHomeCarryForward,

        @FormLine(form = T2125, line = "7P", name = "Allowable claim", precision = Precision.CENTS)
        Money workSpaceInHomeAllowable,

        @FormLine(form = T2125, line = "9945", name = "Business-use-of-home expenses", precision = Precision.CENTS)
        Money workSpaceInHome,

        @FormLine(form = T2125, line = "9946", name = "Your net income (loss)", precision = Precision.CENTS)
        Money netIncome)
        implements Deflatable<T2125Lines> {

    public T2125Lines {
        requireNonNull(type);
        requireNonNull(netSales);
        requireNonNull(quickMethodAssistance);
        requireNonNull(adjustedGrossSales);
        requireNonNull(adjustedSales);
        requireNonNull(reservesAndOtherIncome);
        requireNonNull(grossIncome);
        requireNonNull(incomeBeforeExpenses);
        requireNonNull(mealsAndEntertainment);
        requireNonNull(totalExpenses);
        requireNonNull(netIncomeBeforeAdjustments);
        requireNonNull(netIncomeAfterAdjustments);
        requireNonNull(workSpaceInHomeSubtotal);
        requireNonNull(workSpaceInHomeIncomeLimit);
        requireNonNull(workSpaceInHomeCarryForward);
        requireNonNull(workSpaceInHomeAllowable);
        requireNonNull(workSpaceInHome);
        requireNonNull(netIncome);
    }

    /**
     * The T2125 of {@code form}: Parts 3A or 3B to 5 and 7, each line as the form works it, at the cent. Food,
     * beverages and entertainment are deemed their deductible share of the amount paid (s. 67.1(1); a long-haul truck
     * driver's at the specified percentage, s. 67.1(1.1)), each kind's written to the cent half up before line 8523
     * adds them.
     *
     * @param mealsShare         s. 67.1(1)'s 50%
     * @param longHaulMealsShare s. 67.1(5)'s specified percentage
     */
    public static T2125Lines of(PersonalTaxRequest.T2125 form, Rate mealsShare, Rate longHaulMealsShare) {
        Money netSales = form.getGrossSales().minus(form.getSalesTaxAndAdjustments());
        Money assistance = form.getQuickMethodTaxCollected().minus(form.getQuickMethodTaxRemitted());
        Money adjusted = netSales.plus(assistance);
        Money reservesAndOther = form.getReservesDeductedLastYear().plus(form.getOtherIncome());
        Money gross = adjusted.plus(reservesAndOther);
        boolean costOfGoods = !form.getType().professional();
        Money costs = costs(form);
        Money costOfGoodsSold = costs.minus(form.getClosingInventory());
        Money grossProfit = gross.minus(costOfGoodsSold);
        Money incomeBeforeExpenses = costOfGoods ? grossProfit : gross;
        Money meals = deductible(form.getMealsAndEntertainment(), mealsShare)
                .plus(deductible(form.getLongHaulTruckDriverMeals(), longHaulMealsShare));
        Money expenses = expenses(form).plus(meals);
        Money beforeAdjustments = incomeBeforeExpenses.minus(expenses);
        Money workSpace = form.getWorkSpaceInHomeExpenses()
                .plus(form.getWorkSpaceInHomeCapitalCostAllowance())
                .plus(form.getWorkSpaceInHomeCarriedForward());
        Money limit = beforeAdjustments.atLeastZero();
        Money allowable = workSpace.min(limit);
        return builder()
                .name(form.getName())
                .type(form.getType())
                .netSales(netSales)
                .quickMethodAssistance(assistance)
                .adjustedGrossSales(adjusted)
                .adjustedSales(adjusted)
                .reservesAndOtherIncome(reservesAndOther)
                .grossIncome(gross)
                .grossBusinessIncome(costOfGoods ? gross : null)
                .costs(costOfGoods ? costs : null)
                .costOfGoodsSold(costOfGoods ? costOfGoodsSold : null)
                .grossProfit(costOfGoods ? grossProfit : null)
                .incomeBeforeExpenses(incomeBeforeExpenses)
                .mealsAndEntertainment(meals)
                .totalExpenses(expenses)
                .netIncomeBeforeAdjustments(beforeAdjustments)
                .netIncomeAfterAdjustments(beforeAdjustments)
                .workSpaceInHomeSubtotal(workSpace)
                .workSpaceInHomeIncomeLimit(limit)
                .workSpaceInHomeCarryForward(workSpace.minus(limit).atLeastZero())
                .workSpaceInHomeAllowable(allowable)
                .workSpaceInHome(allowable)
                .netIncome(beforeAdjustments.minus(allowable))
                .build();
    }

    @Override
    public T2125Lines deflate(Factor inflationFactor) {
        return toBuilder()
                .netSales(netSales.deflate(inflationFactor))
                .quickMethodAssistance(quickMethodAssistance.deflate(inflationFactor))
                .adjustedGrossSales(adjustedGrossSales.deflate(inflationFactor))
                .adjustedSales(adjustedSales.deflate(inflationFactor))
                .reservesAndOtherIncome(reservesAndOtherIncome.deflate(inflationFactor))
                .grossIncome(grossIncome.deflate(inflationFactor))
                .grossBusinessIncome(deflateNullable(grossBusinessIncome, inflationFactor))
                .costs(deflateNullable(costs, inflationFactor))
                .costOfGoodsSold(deflateNullable(costOfGoodsSold, inflationFactor))
                .grossProfit(deflateNullable(grossProfit, inflationFactor))
                .incomeBeforeExpenses(incomeBeforeExpenses.deflate(inflationFactor))
                .mealsAndEntertainment(mealsAndEntertainment.deflate(inflationFactor))
                .totalExpenses(totalExpenses.deflate(inflationFactor))
                .netIncomeBeforeAdjustments(netIncomeBeforeAdjustments.deflate(inflationFactor))
                .netIncomeAfterAdjustments(netIncomeAfterAdjustments.deflate(inflationFactor))
                .workSpaceInHomeSubtotal(workSpaceInHomeSubtotal.deflate(inflationFactor))
                .workSpaceInHomeIncomeLimit(workSpaceInHomeIncomeLimit.deflate(inflationFactor))
                .workSpaceInHomeCarryForward(workSpaceInHomeCarryForward.deflate(inflationFactor))
                .workSpaceInHomeAllowable(workSpaceInHomeAllowable.deflate(inflationFactor))
                .workSpaceInHome(workSpaceInHome.deflate(inflationFactor))
                .netIncome(netIncome.deflate(inflationFactor))
                .build();
    }

    /** Amount 3V: amounts 3Q to 3U. */
    private static Money costs(PersonalTaxRequest.T2125 form) {
        return form.getOpeningInventory()
                .plus(form.getPurchases())
                .plus(form.getDirectWageCosts())
                .plus(form.getSubcontracts())
                .plus(form.getOtherCosts());
    }

    /** Line 9368 but line 8523: amounts 4B to 4V. */
    private static Money expenses(PersonalTaxRequest.T2125 form) {
        return form.getAdvertising()
                .plus(form.getBadDebts())
                .plus(form.getInsurance())
                .plus(form.getInterestAndBankCharges())
                .plus(form.getBusinessTaxesLicencesAndMemberships())
                .plus(form.getOfficeExpenses())
                .plus(form.getOfficeStationeryAndSupplies())
                .plus(form.getProfessionalFees())
                .plus(form.getManagementAndAdministrationFees())
                .plus(form.getRent())
                .plus(form.getRepairsAndMaintenance())
                .plus(form.getSalariesWagesAndBenefits())
                .plus(form.getPropertyTaxes())
                .plus(form.getTravelExpenses())
                .plus(form.getUtilities())
                .plus(form.getFuelCosts())
                .plus(form.getDeliveryFreightAndExpress())
                .plus(form.getMotorVehicleExpenses())
                .plus(form.getCapitalCostAllowance())
                .plus(form.getOtherExpenses());
    }

    private static Money deductible(Money paid, Rate share) {
        return paid.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }
}
