package com.jagsits.financial.hst;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;

/** The regular method (ETA s. 165, 169, 236(1), 201): GST34 lines 101 to 109. */
final class RegularMethod {

    private static final Money DOLLAR = Money.of(1);

    private RegularMethod() {}

    /** ETA s. 165, 236(1). */
    static HstComparison.Regular regular(HstRequest request, HstTables tables, Money capitalCredits) {
        Rate rate = tables.getRate();
        Money mealsCredits = tax(request.getMealsAndEntertainment(), rate);
        Money truckerCredits = tax(request.getLongHaulTruckDriverMeals(), rate);
        return HstComparison.Regular.builder()
                .salesAndOtherRevenue(salesAndOtherRevenue(request))
                .collected(collected(request.getSales(), request.getRealPropertySalesToRegistrants(), rate))
                .adjustmentsAdded(mealsCredits
                        .toWorking()
                        .times(tables.getMealsAndEntertainmentRecaptureShare())
                        .plus(truckerCredits.toWorking().times(tables.getLongHaulTruckDriverMealsRecaptureShare()))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .inputTaxCredits(tax(request.getTaxableExpenses(), rate)
                        .plus(capitalCredits)
                        .plus(mealsCredits)
                        .plus(truckerCredits))
                .adjustmentsDeducted(Money.ZERO)
                .build();
    }

    /**
     * GST34 line 101 (RC4022): the revenue from supplies, zero-rated ones in; exempt supplies aren't the request's.
     */
    static Money salesAndOtherRevenue(HstRequest request) {
        return toTheDollar(request.getSales().plus(request.getExports()).plus(request.getBasicGrocerySales()));
    }

    /** RC4022 and RC4058, line 101: "Round off the amount to the nearest dollar" (half up). */
    static Money toTheDollar(Money amount) {
        return amount.roundedTo(DOLLAR, RoundingMode.HALF_UP);
    }

    /**
     * Real property sold to a registrant is the buyer's to self-assess (ETA s. 221(2)(b), 228(4)): none collected on
     * it.
     */
    static Money collected(Money sales, Money toRegistrants, Rate rate) {
        return tax(sales.minus(toRegistrants), rate);
    }

    /**
     * The credits on capital property, which the quick method keeps too (the regulations' s. 17(1), C): a passenger
     * vehicle's only on its capital cost limit (ETA s. 201).
     */
    static Money capitalCredits(HstRequest request, Rate rate, PassengerVehicleLimits limits) {
        return tax(capitalCreditable(request, limits), rate);
    }

    static Money capitalCreditable(HstRequest request, PassengerVehicleLimits limits) {
        return request.getCapitalPurchases()
                .plus(request.getRealPropertyPurchases())
                .plus(request.vehiclesWithinLimits(limits));
    }

    /**
     * The regular method's net tax for the year's first quarters: the meals' addition is the period's after the fiscal
     * year, this not being it (ETA s. 236(1.1)(c)).
     */
    static Money shortPeriodNetTax(FiscalMonths period, Rate rate, Money creditable) {
        return period.sales()
                .toWorking()
                .minus(period.toRegistrants())
                .times(rate)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                .minus(period.purchased(creditable.toWorking().times(rate))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
    }

    private static Money tax(Money amount, Rate rate) {
        return amount.times(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }
}
