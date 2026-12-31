package com.jagsits.financial.hst;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import lombok.Builder;

/** The quick method (Streamlined Accounting (GST/HST) Regulations Part IV) for the year's election. */
final class QuickMethod {

    private QuickMethod() {}

    /**
     * The quick method (the regulations' s. 17(1), A + B − C − D) for the reporting periods its election covers: the
     * remittance rate on the net specified supplies with their tax (s. 15(5.1): sales but the business's real
     * property's and capital assets'), the tax on those in full, less the credit and the credits on capital property;
     * the regular method for the periods outside it. Ending in the first fiscal quarter, by s. 16(2)(c) or a
     * revocation, the quarter's periods remit at last period's rate (s. 15(6)). The 1% credit only for an election in
     * effect on the year's first day (D(a)(ii)).
     */
    static HstComparison.Quick quick(
            HstRequest request,
            HstTables tables,
            QuickElectionWindow window,
            HstComparison.Regular regular,
            Money capitalCredits,
            Money capitalCreditable) {
        var rules = tables.getQuickMethod();
        int from = window.from();
        int to = window.to();
        var lines = QuickLines.of(
                FiscalMonths.of(request, 0, QuickElectionWindow.MONTHS), tables.getRate(), rules, from == 0);
        Money revenue = lines.revenue();
        Rate remittanceRate = request.getBusinessType().effectiveRate(rules, request);
        var reasons = reasons(request, rules, window, to <= from);
        boolean inEffectNextYear = reasons.isEmpty()
                && !window.ceases()
                && window.findRevokedFrom().isEmpty()
                && !window.endsWithThisYear();
        Money yearRevenue = yearRevenue(request, revenue);
        if (reasons.isEmpty() && (from > 0 || to < QuickElectionWindow.MONTHS)) {
            boolean firstQuarter = (window.ceases() && window.ceasesAfter() <= FiscalCalendar.MONTHS_A_QUARTER)
                    || window.findRevokedFrom()
                            .filter(m -> m < FiscalCalendar.MONTHS_A_QUARTER)
                            .isPresent();
            Rate periodsRate =
                    firstQuarter ? request.findPriorQuickMethodRate().orElse(remittanceRate) : remittanceRate;
            return partYear(
                            request,
                            tables,
                            periodsRate,
                            capitalCreditable,
                            regular.adjustmentsAdded(),
                            FiscalMonths.of(request, from, to))
                    .toBuilder()
                    .lastQuarter(window.ceases() && to == window.ceasesAfter() ? window.lastQuarter() : null)
                    .inEffectNextYear(inEffectNextYear)
                    .fiscalYearRevenue(yearRevenue)
                    .build();
        }
        return HstComparison.Quick.builder()
                .eligible(reasons.isEmpty())
                .reasons(reasons)
                .remittanceRate(remittanceRate)
                .salesAndOtherRevenue(lines.line101())
                .remittedOnRevenue(lines.remitted(remittanceRate))
                .fiscalYearRevenue(yearRevenue)
                .ineligibleSuppliesTax(lines.ineligibleTax())
                .adjustmentsAdded(Money.ZERO)
                .adjustmentsDeducted(lines.credit())
                .inputTaxCredits(capitalCredits)
                .kept(regular.collected().minus(lines.collected(remittanceRate)).plus(lines.credit()))
                .forgoneInputTaxCredits(regular.inputTaxCredits().minus(capitalCredits))
                .inEffectNextYear(inEffectNextYear)
                .build();
    }

    /**
     * The quick method for the fiscal months the election covers (s. 17(1) applies to each reporting period "during
     * which" it is in effect): its lines on their sales and their share of the year's purchases, and the regular
     * method's net tax for the months outside, each line rounded once. Its credit only where it covers the year's first
     * month (D(a)).
     */
    private static HstComparison.Quick partYear(
            HstRequest request,
            HstTables tables,
            Rate remittanceRate,
            Money capitalCreditable,
            Money thisYearAddition,
            FiscalMonths span) {
        Rate rate = tables.getRate();
        var lines = QuickLines.of(span, rate, tables.getQuickMethod(), span.from() == 0);
        Money collected =
                cents(span.sales().toWorking().minus(span.toRegistrants()).times(rate));
        Money operating = operatingCreditable(request);
        // ETA ss. 236(1.1)(c) and 227(6): meals recapture falls in the year's first reporting period only if that
        // period is regular-method (span.from() > 0); none when the election is in effect in period 0.
        Money mealsAddition = span.from() > 0 ? Gst34Returns.priorAddition(request, thisYearAddition) : Money.ZERO;
        Money salesOutside = request.getSales().minus(span.sales());
        WorkingMoney toRegistrantsOutside =
                request.getRealPropertySalesToRegistrants().toWorking().minus(span.toRegistrants());
        Money outsideNetTax = cents(
                        salesOutside.toWorking().minus(toRegistrantsOutside).times(rate))
                .plus(mealsAddition)
                .minus(cents(span.outside(
                        operating.plus(capitalCreditable).toWorking().times(rate))));
        return HstComparison.Quick.builder()
                .eligible(true)
                .reasons(List.of())
                .inEffectNextYear(false)
                .fiscalYearRevenue(Money.ZERO)
                .remittanceRate(remittanceRate)
                .salesAndOtherRevenue(lines.line101())
                .remittedOnRevenue(lines.remitted(remittanceRate))
                .ineligibleSuppliesTax(lines.ineligibleTax())
                .adjustmentsAdded(Money.ZERO)
                .adjustmentsDeducted(lines.credit())
                .inputTaxCredits(
                        cents(span.purchased(capitalCreditable.toWorking().times(rate))))
                .regularPeriodsNetTax(outsideNetTax)
                .kept(collected.minus(lines.collected(remittanceRate)).plus(lines.credit()))
                .forgoneInputTaxCredits(
                        cents(span.purchased(operating.toWorking().times(rate))))
                .build();
    }

    /**
     * The quick method's net tax for the year's first quarters, a reporting period of their own (ETA s. 248(3)),
     * which s. 17(1) works wholly by its formula (the election ends no earlier): the credit on the period's own net
     * specified supplies, the year's first period (the regulations' s. 17(1), D(c)(i)).
     */
    static Money shortPeriodNetTax(
            FiscalMonths period,
            Rate rate,
            HstTables.QuickMethod rules,
            Money capitalCreditable,
            HstComparison.Quick quick) {
        var lines = QuickLines.of(period, rate, rules, true);
        return lines.collected(quick.remittanceRate())
                .minus(lines.credit())
                .minus(cents(period.purchased(capitalCreditable.toWorking().times(rate))));
    }

    /**
     * The quick method's lines on fiscal months' sales (the whole year's from 0 to 12), each written once: their net
     * specified supplies with their tax (s. 15(5.1)), the tax on the business's real property's and capital assets'
     * sales in full (s. 17(1), B), and the 1% credit where they cover the year's first month (D(a), (c)(i)).
     *
     * @param revenue       the net specified supplies with their tax, at the cent (line 101 before its rounding)
     * @param ineligibleTax line 103 Step 2: the tax collected on the supplies that aren't specified
     * @param credit        line 107's 1% credit, or nil
     */
    @Builder
    private record QuickLines(Money revenue, Money ineligibleTax, Money credit) {

        static QuickLines of(FiscalMonths span, Rate rate, HstTables.QuickMethod rules, boolean coversFirstMonth) {
            Money revenue =
                    cents(span.sales().toWorking().minus(span.ineligibleSales()).times(Rate.ONE.plus(rate)));
            return QuickLines.builder()
                    .revenue(revenue)
                    .ineligibleTax(cents(
                            span.ineligibleSales().minus(span.toRegistrants()).times(rate)))
                    .credit(coversFirstMonth ? QuickMethod.credit(revenue, rules) : Money.ZERO)
                    .build();
        }

        /** Line 101 as written. */
        Money line101() {
            return QuickMethod.line101(revenue);
        }

        /** RC4058 line 103 Step 1: line 101 at the remittance rate. */
        Money remitted(Rate remittanceRate) {
            return cents(line101().times(remittanceRate));
        }

        /** Line 103: Step 1 and Step 2. */
        Money collected(Rate remittanceRate) {
            return HstComparison.Quick.collected(line101(), remittanceRate, ineligibleTax);
        }
    }

    /** The running costs a regular method would claim credits on, each line to the cent. */
    static Money operatingCreditable(HstRequest request) {
        return request.getTaxableExpenses()
                .plus(request.getMealsAndEntertainment())
                .plus(request.getLongHaulTruckDriverMeals());
    }

    /**
     * The year's own part of next year's total threshold amount (the regulations' s. 2(3)(a)): its net specified
     * supplies with their tax, all year, and its zero-rated exports and basic groceries.
     */
    private static Money yearRevenue(HstRequest request, Money revenue) {
        return revenue.plus(request.getExports()).plus(request.getBasicGrocerySales());
    }

    /** Half up to the cent, as each line is written. */
    private static Money cents(WorkingMoney amount) {
        return amount.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * Line 101 as written, the revenue "rounded off to the nearest dollar" (RC4058), which line 103 Step 1 multiplies
     * by the remittance rate; the credit (D(c)(i)) and the threshold amounts take the consideration itself.
     */
    private static Money line101(Money revenue) {
        return RegularMethod.toTheDollar(revenue);
    }

    /**
     * The credit on the first of the net specified supplies (the regulations' s. 17(1), D(c)(i)), for an election in
     * effect on the year's first day (D(a)(ii)).
     */
    private static Money credit(Money revenue, HstTables.QuickMethod rules) {
        return revenue.min(rules.getCreditOnFirst())
                .times(rules.getCreditRate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    private static List<String> reasons(
            HstRequest request, HstTables.QuickMethod rules, QuickElectionWindow window, boolean revokedFromStart) {
        var reasons = new ArrayList<String>();
        if (request.isExcludedBusiness()) {
            reasons.add(
                    "This kind of business (legal, accounting, bookkeeping, financial or tax consulting...) can't use it.");
        }
        if (window.endedBefore()) {
            reasons.add(String.format(
                    "The election ended before the fiscal year: an earlier year's revenue including HST (with"
                            + " associated businesses) it was tested on is over $%s.",
                    rules.getMaximumAnnualSupplies().inWholeDollars()));
        } else if (window.overLimit() && !window.ceases()) {
            reasons.add(String.format(
                    "Revenue including HST (with associated businesses) %s is over $%s.",
                    request.findPriorRevenueEarlier().isPresent()
                                    || (!request.isQuickMethodElected()
                                            && !request.getPriorQuarterRevenue().isEmpty())
                            ? "in each four-quarter period it may test"
                            : request.findPriorRevenue().isPresent() ? "in the last four fiscal quarters" : "this year",
                    rules.getMaximumAnnualSupplies().inWholeDollars()));
        }
        if (revokedFromStart && reasons.isEmpty()) {
            reasons.add("The election is revoked from the fiscal year's first day.");
        }
        return reasons;
    }
}
