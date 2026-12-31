package com.jagsits.financial.hst;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Each reporting period's return (ETA s. 238(1)) on its own fiscal months' amounts, by the request's months, each line
 * rounded as the return writes it, and the year's lines as their sums.
 */
@RequiredArgsConstructor
final class Gst34Returns {

    private final HstRequest request;
    private final HstTables tables;
    private final PassengerVehicleLimits limits;

    /**
     * The year's returns by the regular method in every period ({@code regular}), and with the quick method in the
     * periods its election is in effect during ({@code quick}; the regular method in the others).
     */
    @Builder(toBuilder = true)
    record Returns(List<HstComparison.Gst34> regular, List<HstComparison.Gst34> quick) {

        Returns {
            regular = List.copyOf(regular);
            quick = List.copyOf(quick);
        }
    }

    /**
     * The amounts of fiscal months {@code from} (from 0) to {@code to} (exclusive): their months', the passenger
     * vehicles whose credits are claimed in them each within its capital cost limit (ETA s. 201).
     */
    @Builder(toBuilder = true)
    private record Amounts(
            Money sales,
            Money zeroRated,
            Money ineligibleSales,
            Money toRegistrants,
            Money taxableExpenses,
            Money meals,
            Money truckerMeals,
            Money capitalCreditable) {

        static Amounts of(HstRequest request, PassengerVehicleLimits limits, int from, int to) {
            var months = request.getMonths().subList(from, to);
            Money vehicles = Stream.concat(
                            request.vehiclesIn(request.getPassengerVehicles(), from, to)
                                    .map(v -> v.getCost().min(limits.limit(v.getYear()))),
                            request.vehiclesIn(request.getZeroEmissionPassengerVehicles(), from, to)
                                    .map(v -> v.getCost().min(limits.zeroEmissionLimit(v.getYear()))))
                    .collect(Money.summing());
            return Amounts.builder()
                    .sales(sum(months, HstRequest.Month::getSales))
                    .zeroRated(sum(months, HstRequest.Month::getExports)
                            .plus(sum(months, HstRequest.Month::getBasicGrocerySales)))
                    .ineligibleSales(sum(months, HstRequest.Month::getRealPropertySales)
                            .plus(sum(months, HstRequest.Month::getCapitalAssetSales)))
                    .toRegistrants(sum(months, HstRequest.Month::getRealPropertySalesToRegistrants))
                    .taxableExpenses(sum(months, HstRequest.Month::getTaxableExpenses))
                    .meals(sum(months, HstRequest.Month::getMealsAndEntertainment))
                    .truckerMeals(sum(months, HstRequest.Month::getLongHaulTruckDriverMeals))
                    .capitalCreditable(sum(months, HstRequest.Month::getCapitalPurchases)
                            .plus(sum(months, HstRequest.Month::getRealPropertyPurchases))
                            .plus(vehicles))
                    .build();
        }

        private static Money sum(List<HstRequest.Month> months, Function<HstRequest.Month, Money> amount) {
            return months.stream().map(amount).collect(Money.summing());
        }

        /** The net specified supplies with their tax (the regulations' s. 15(5.1)), to the cent. */
        Money revenue(Rate rate) {
            return cents(sales.minus(ineligibleSales).times(Rate.ONE.plus(rate)));
        }
    }

    /**
     * The year's returns. The quick method's periods are those its election is in effect during (s. 17(1): from the
     * month {@code window} takes effect to the one it ends before when part-year, else the full year); with an election
     * in effect on the year's first day (D(a)), each takes the 1% credit on its net specified supplies to what the
     * year's earlier periods left of the first $30,000 (D(b), (c)). The year's first period by the regular method adds
     * the meals' addition: last year's (ETA s. 236(1.1)(c)), this year's where the period is the fiscal year ((b)).
     */
    Returns returns(
            List<ReportingPeriods.Span> spans,
            QuickElectionWindow window,
            HstComparison.Quick yearQuick,
            Money thisYearAddition) {
        boolean partYear = yearQuick.regularPeriodsNetTax() != null;
        int quickFrom = partYear ? window.from() : 0;
        int quickTo = partYear ? window.to() : QuickElectionWindow.MONTHS;
        Rate remittanceRate = yearQuick.remittanceRate();
        boolean credit = window.from() == 0;
        var regular = new ArrayList<HstComparison.Gst34>();
        var quick = new ArrayList<HstComparison.Gst34>();
        Money creditLeft = credit ? tables.getQuickMethod().getCreditOnFirst() : Money.ZERO;
        for (int i = 0; i < spans.size(); i++) {
            var span = spans.get(i);
            var amounts = Amounts.of(request, limits, span.from(), span.to());
            Money addition = i == 0
                    ? (span.fiscalYear() ? thisYearAddition : priorAddition(request, thisYearAddition))
                    : Money.ZERO;
            var byRegular = regular(amounts, tables, addition);
            regular.add(byRegular);
            if (span.from() < quickTo && span.to() > quickFrom) {
                Money revenue = amounts.revenue(tables.getRate());
                quick.add(quick(amounts, tables, remittanceRate, revenue.min(creditLeft)));
                creditLeft = creditLeft.minus(revenue).atLeastZero();
            } else {
                quick.add(byRegular);
            }
        }
        return Returns.builder()
                .regular(List.copyOf(regular))
                .quick(List.copyOf(quick))
                .build();
    }

    /** The return of fiscal months 0 to {@code to}: by the quick method with {@code quick}, else the regular. */
    HstComparison.Gst34 firstPeriod(int to, Money thisYearAddition, HstComparison.@Nullable Quick quick) {
        var amounts = Amounts.of(request, limits, 0, to);
        if (quick == null) {
            return regular(amounts, tables, priorAddition(request, thisYearAddition));
        }
        Money revenue = amounts.revenue(tables.getRate());
        return quick(
                amounts,
                tables,
                quick.remittanceRate(),
                revenue.min(tables.getQuickMethod().getCreditOnFirst()));
    }

    /** Last fiscal year's addition, the request's; else this year's, none after an annual period (s. 236(1.1)(b)). */
    static Money priorAddition(HstRequest request, Money thisYearAddition) {
        return request.findPriorMealsAddition()
                .orElseGet(() -> request.findPriorPeriod()
                                .filter(p -> p == HstComparison.Period.ANNUAL)
                                .isPresent()
                        ? Money.ZERO
                        : thisYearAddition);
    }

    /** ETA s. 165, 169, 236(1): lines 101 to 109, the credits on each kind of purchase to the cent. */
    private static HstComparison.Gst34 regular(Amounts amounts, HstTables tables, Money addition) {
        Rate rate = tables.getRate();
        return HstComparison.Gst34.builder()
                .method(HstComparison.Method.REGULAR)
                .salesAndOtherRevenue(RegularMethod.toTheDollar(amounts.sales().plus(amounts.zeroRated())))
                .collected(RegularMethod.collected(amounts.sales(), amounts.toRegistrants(), rate))
                .adjustmentsAdded(addition)
                .inputTaxCredits(tax(amounts.taxableExpenses(), rate)
                        .plus(tax(amounts.capitalCreditable(), rate))
                        .plus(tax(amounts.meals(), rate))
                        .plus(tax(amounts.truckerMeals(), rate)))
                .adjustmentsDeducted(Money.ZERO)
                .build();
    }

    /**
     * The regulations' s. 17(1), A + B − C − 1% × D: line 101 the net specified supplies with their tax, to the dollar
     * (RC4058), at the remittance rate; the tax on the rest of its sales; the credits on capital property; the credit
     * on {@code creditable}. No meals' addition: s. 236 doesn't apply in a period the election is in effect during (ETA
     * s. 227(6)).
     */
    private static HstComparison.Gst34 quick(Amounts amounts, HstTables tables, Rate remittanceRate, Money creditable) {
        Rate rate = tables.getRate();
        Money line101 = RegularMethod.toTheDollar(amounts.revenue(rate));
        Money remitted = line101.times(remittanceRate).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money ineligibleTax = RegularMethod.collected(amounts.ineligibleSales(), amounts.toRegistrants(), rate);
        return HstComparison.Gst34.builder()
                .method(HstComparison.Method.QUICK)
                .salesAndOtherRevenue(line101)
                .remittedOnRevenue(remitted)
                .ineligibleSuppliesTax(ineligibleTax)
                .collected(remitted.plus(ineligibleTax))
                .adjustmentsAdded(Money.ZERO)
                .inputTaxCredits(tax(amounts.capitalCreditable(), rate))
                .adjustmentsDeducted(creditable
                        .times(tables.getQuickMethod().getCreditRate())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .build();
    }

    /**
     * Without the request's months, the return of a year that is one reporting period, the fiscal year: the year's
     * lines by the method used; else none for any period.
     */
    static @Nullable List<HstComparison.Gst34> ofYear(
            List<ReportingPeriods.Span> spans, HstComparison.Regular regular, HstComparison.@Nullable Quick used) {
        if (spans.size() != 1 || !spans.getFirst().fiscalYear()) {
            return null;
        }
        if (used == null) {
            return List.of(HstComparison.Gst34.builder()
                    .method(HstComparison.Method.REGULAR)
                    .salesAndOtherRevenue(regular.salesAndOtherRevenue())
                    .collected(regular.collected())
                    .adjustmentsAdded(regular.adjustmentsAdded())
                    .inputTaxCredits(regular.inputTaxCredits())
                    .adjustmentsDeducted(Money.ZERO)
                    .build());
        }
        if (used.regularPeriodsNetTax() != null) {
            return null;
        }
        return List.of(HstComparison.Gst34.builder()
                .method(HstComparison.Method.QUICK)
                .salesAndOtherRevenue(used.salesAndOtherRevenue())
                .remittedOnRevenue(used.remittedOnRevenue())
                .ineligibleSuppliesTax(used.ineligibleSuppliesTax())
                .collected(used.collected())
                .adjustmentsAdded(Money.ZERO)
                .inputTaxCredits(used.inputTaxCredits())
                .adjustmentsDeducted(used.adjustmentsDeducted())
                .build());
    }

    /** The year's regular-method lines: its returns' summed. */
    static HstComparison.Regular regularYear(List<HstComparison.Gst34> returns) {
        return HstComparison.Regular.builder()
                .salesAndOtherRevenue(sum(returns, HstComparison.Gst34::salesAndOtherRevenue))
                .collected(sum(returns, HstComparison.Gst34::collected))
                .adjustmentsAdded(sum(returns, HstComparison.Gst34::adjustmentsAdded))
                .inputTaxCredits(sum(returns, HstComparison.Gst34::inputTaxCredits))
                .adjustmentsDeducted(sum(returns, HstComparison.Gst34::adjustmentsDeducted))
                .build();
    }

    /**
     * The year's quick-method lines: its quick returns' summed, the regular ones' net tax where the election covers
     * only some; what it keeps and the credits it forgoes, the regular returns' against the quick ones'.
     */
    static HstComparison.Quick quickYear(HstComparison.Quick year, Returns returns) {
        var quick = returns.quick();
        var covered = IntStream.range(0, quick.size())
                .filter(i -> quick.get(i).method() == HstComparison.Method.QUICK)
                .boxed()
                .toList();
        var byQuick = covered.stream().map(quick::get).toList();
        var byRegular = covered.stream().map(returns.regular()::get).toList();
        var outside = quick.stream()
                .filter(r -> r.method() == HstComparison.Method.REGULAR)
                .toList();
        Money credit = sum(byQuick, HstComparison.Gst34::adjustmentsDeducted);
        return year.toBuilder()
                .salesAndOtherRevenue(sum(byQuick, HstComparison.Gst34::salesAndOtherRevenue))
                .remittedOnRevenue(sum(byQuick, r -> requireAmount(r.remittedOnRevenue())))
                .ineligibleSuppliesTax(sum(byQuick, r -> requireAmount(r.ineligibleSuppliesTax())))
                .adjustmentsAdded(sum(byQuick, HstComparison.Gst34::adjustmentsAdded))
                .adjustmentsDeducted(credit)
                .inputTaxCredits(sum(byQuick, HstComparison.Gst34::inputTaxCredits))
                .regularPeriodsNetTax(outside.isEmpty() ? null : sum(outside, HstComparison.Gst34::netTax))
                .kept(sum(byRegular, HstComparison.Gst34::collected)
                        .minus(sum(byQuick, HstComparison.Gst34::collected))
                        .plus(credit))
                .forgoneInputTaxCredits(sum(byRegular, HstComparison.Gst34::inputTaxCredits)
                        .minus(sum(byQuick, HstComparison.Gst34::inputTaxCredits)))
                .build();
    }

    private static Money requireAmount(@Nullable Money amount) {
        if (amount == null) {
            throw new IllegalStateException("A quick-method return has its line 103 steps");
        }
        return amount;
    }

    private static Money sum(List<HstComparison.Gst34> returns, Function<HstComparison.Gst34, Money> line) {
        return returns.stream().map(line).collect(Money.summing());
    }

    private static Money tax(Money amount, Rate rate) {
        return cents(amount.times(rate));
    }

    private static Money cents(WorkingMoney amount) {
        return amount.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }
}
