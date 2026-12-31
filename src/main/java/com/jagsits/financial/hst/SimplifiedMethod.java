package com.jagsits.financial.hst;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

/** The simplified method (Streamlined Accounting (GST/HST) Regulations Part V.1). */
final class SimplifiedMethod {

    private SimplifiedMethod() {}

    /**
     * The simplified method: last year's supplies (with associates) and purchases under its limits; credits by the
     * factor on every personal property and service bought, capital property and meals included (the regulations'
     * s. 21.3(2); s. 21.3(3)'s passenger vehicles and aircraft are an individual's or a partnership's, not a
     * corporation's), less a passenger vehicle's above its capital cost limit's (s. 21.3(4)), real property's claimed
     * as the regular method claims them. When it ends during the year, the
     * purchases after are claimed as the regular method claims them too (s. 21.4(2)), and the meals' credits added back
     * (ETA s. 236(1)) are those the method gives.
     */
    static HstComparison.Simplified simplified(
            HstTables tables, PassengerVehicleLimits limits, HstRequest request, Money collected) {
        var rules = tables.getSimplifiedMethod();
        Rate rate = tables.getRate();
        var reasons = new ArrayList<String>();
        boolean overSupplies = thresholdAmount(request)
                .isGreaterThan(rules.getMaximumAnnualSupplies().toWorking());
        // An election in effect isn't tested as one being made (the regulations' s. 21.2(1)): it ends only as s.
        // 21.2(2) says.
        boolean elected = request.isSimplifiedMethodElected();
        if (overSupplies && !elected) {
            reasons.add(String.format(
                    "Taxable supplies before HST (with associated businesses) %s are over $%s.",
                    request.findPriorSupplies().isPresent() ? "last fiscal year" : "this year",
                    rules.getMaximumAnnualSupplies().inWholeDollars()));
        }
        // The purchase threshold counts the tax paid on them as well as their cost (the regulations' s. 21.1(3)(b),
        // (4)(b)).
        Ratio withTax = Ratio.of(Rate.ONE.plus(rate));
        Ratio yearPurchases = Ratio.inDollars(request.yearPurchases()).times(withTax);
        if (!elected
                && request.findPriorPurchases()
                                .map(Ratio::inDollars)
                                .orElse(yearPurchases)
                                .compareTo(Ratio.inDollars(rules.getMaximumAnnualPurchases()))
                        > 0) {
            reasons.add(String.format(
                    "Taxable purchases including HST %s are over $%s.",
                    request.findPriorPurchases().isPresent() ? "last fiscal year" : "this year",
                    rules.getMaximumAnnualPurchases().inWholeDollars()));
        }
        HstComparison.@Nullable Ending ending =
                reasons.isEmpty() ? ending(rules, withTax, request, yearPurchases, elected && overSupplies) : null;
        Money meals = request.getMealsAndEntertainment();
        Money truckerMeals = request.getLongHaulTruckDriverMeals();
        Money vehicles = request.vehicles();
        Money purchases = request.getTaxableExpenses()
                .plus(request.getCapitalPurchases())
                .plus(meals)
                .plus(truckerMeals)
                .plus(vehicles);
        Money overLimits = vehicles.minus(request.vehiclesWithinLimits(limits));
        // Line 106 to the cent; its parts (while the method applies and after) are the books', not a rule's.
        Money itcs = cents(credits(rules, rate, request, ending, purchases)
                .minus(credits(rules, rate, request, ending, overLimits))
                .plus(request.getRealPropertyPurchases().toWorking().times(rate)));

        Money adjustments = cents(credits(rules, rate, request, ending, meals)
                .times(tables.getMealsAndEntertainmentRecaptureShare())
                .plus(credits(rules, rate, request, ending, truckerMeals)
                        .times(tables.getLongHaulTruckDriverMealsRecaptureShare())));
        return HstComparison.Simplified.builder()
                .eligible(reasons.isEmpty())
                .reasons(reasons)
                .ending(ending)
                .purchasesIncludingTax(
                        cents(underMethod(request, ending, purchases).times(Rate.ONE.plus(rate))))
                .salesAndOtherRevenue(RegularMethod.salesAndOtherRevenue(request))
                .collected(collected)
                .adjustmentsAdded(adjustments)
                .inputTaxCredits(itcs)
                .adjustmentsDeducted(Money.ZERO)
                .build();
    }

    /**
     * The part of the year's purchases of something made while the simplified method applies: by the quarters'
     * purchases when they're given (each kind in the same proportion), else the year's spread evenly.
     */
    private static WorkingMoney underMethod(
            HstRequest request, HstComparison.@Nullable Ending ending, Money purchases) {
        if (ending == null) {
            return purchases.toWorking();
        }
        return request.findQuarterlyPurchases()
                .filter(quarters -> quarters.stream().anyMatch(Money::isPositive))
                .map(quarters -> purchases
                        .toWorking()
                        .proRata(ending.partOf(quarters), quarters.stream().collect(Money.summing())))
                .orElseGet(() -> ending.partOf(purchases));
    }

    /** Half up to the cent, as a line is written. */
    private static Money cents(WorkingMoney amount) {
        return amount.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * The simplified method's credits on the year's purchases of something: the part while it applies with its tax ×
     * the factor (the regulations' s. 21.3(2)), the rest at the rate (s. 21.4(2)), unrounded: parts of a line.
     */
    private static WorkingMoney credits(
            HstTables.SimplifiedMethod rules,
            Rate rate,
            HstRequest request,
            HstComparison.@Nullable Ending ending,
            Money purchases) {
        WorkingMoney under = underMethod(request, ending, purchases);
        return under.times(Rate.ONE.plus(rate))
                .times(rules.getFactorNumerator())
                .dividedBy(rules.getFactorDenominator())
                .plus(purchases.toWorking().minus(under).times(rate));
    }

    /**
     * When the simplified method ends during the year, the earliest of its in-year tests, by the quarters' amounts when
     * they're given, else the year's spread evenly through it: an election in effect whose year's threshold amount is
     * over the supplies limit, at the end of the first quarter (the regulations' s. 21.2(2)(b)); the second or third
     * quarter's threshold amount, this year's supplies before the quarter, exports in, its real property that is
     * capital property out, with the associates' (by the quarters, else last year's spread evenly), over the supplies
     * limit (s. 21.2(2)(a), 21.1(2)); this year's
     * purchases to date with their tax over the purchase limit (s. 21.2(2)(c), 21.1(4)).
     */
    private static HstComparison.@Nullable Ending ending(
            HstTables.SimplifiedMethod rules,
            Ratio withTax,
            HstRequest request,
            Ratio yearPurchases,
            boolean endsAfterFirstQuarter) {
        int days = HstComparison.PurchaseThreshold.DAYS_IN_YEAR;
        int quarters = HstComparison.QuarterThreshold.QUARTERS;
        int lastQuarter = endsAfterFirstQuarter
                ? 1
                : IntStream.rangeClosed(2, 3)
                        .filter(q -> ReportingPeriods.suppliesBefore(
                                        request,
                                        q,
                                        quarter -> quarter.sales()
                                                .plus(quarter.exports())
                                                .plus(quarter.basicGrocerySales()),
                                        request.getSales()
                                                .plus(request.getExports())
                                                .plus(request.getBasicGrocerySales()),
                                        quarter ->
                                                quarter.findAssociatedSupplies().orElse(Money.ZERO),
                                        request.getAssociatedSupplies())
                                .minus(request.capitalRealPropertySalesIn(q - 1))
                                .isGreaterThan(rules.getMaximumAnnualSupplies().toWorking()))
                        .findFirst()
                        .orElse(quarters);
        int lastDay = request.findQuarterlyPurchases()
                .map(q -> lastDay(
                        rules.getMaximumAnnualPurchases(),
                        q.stream().map(p -> Ratio.inDollars(p).times(withTax)).toList()))
                .orElseGet(() -> lastDay(rules.getMaximumAnnualPurchases(), yearPurchases));
        if ((long) lastDay * quarters < (long) lastQuarter * days) {
            return HstComparison.PurchaseThreshold.builder().lastDay(lastDay).build();
        }
        if (endsAfterFirstQuarter) {
            return HstComparison.YearThreshold.builder().build();
        }
        return lastQuarter < quarters
                ? HstComparison.QuarterThreshold.builder()
                        .lastQuarter(lastQuarter)
                        .build()
                : null;
    }

    private static int lastDay(Money limit, Ratio yearPurchases) {
        int days = HstComparison.PurchaseThreshold.DAYS_IN_YEAR;
        return yearPurchases.isPositive()
                ? (int) Math.min(
                        days,
                        Ratio.inDollars(limit)
                                .times(days)
                                .dividedBy(yearPurchases)
                                .floor())
                : days;
    }

    /**
     * The last day whose purchases to date don't pass the limit, each quarter's spread evenly through its quarter of
     * the year: in the first quarter whose purchases take the total past it, the day it's passed, 365 × ((q − 1) × P +
     * (limit − before)) / (4 × P), rounded down.
     */
    private static int lastDay(Money limit, List<Ratio> quarterPurchases) {
        int days = HstComparison.PurchaseThreshold.DAYS_IN_YEAR;
        int quarters = HstComparison.QuarterThreshold.QUARTERS;
        Ratio limitDollars = Ratio.inDollars(limit);
        Ratio before = Ratio.ZERO;
        for (int q = 1; q <= quarters; q++) {
            Ratio purchases = quarterPurchases.get(q - 1);
            if (before.plus(purchases).compareTo(limitDollars) > 0) {
                return (int) purchases
                        .times(q - 1)
                        .plus(limitDollars.minus(before))
                        .times(days)
                        .dividedBy(purchases.times(quarters))
                        .floor();
            }
            before = before.plus(purchases);
        }
        return days;
    }

    /**
     * The simplified method's threshold amount: last fiscal year's taxable supplies before HST, wherever made, without
     * sales of real property that is capital property (this year's, exports and basic groceries in, when not given),
     * and its associates' (Streamlined Accounting (GST/HST) Regulations s. 21.1(1)).
     */
    private static WorkingMoney thresholdAmount(HstRequest request) {
        return request.findPriorSupplies()
                .map(request::perYear)
                .orElseGet(() -> request.getSales()
                        .plus(request.getExports())
                        .plus(request.getBasicGrocerySales())
                        .minus(request.getCapitalRealPropertySales())
                        .toWorking())
                .plus(request.getAssociatedSupplies().toWorking());
    }
}
