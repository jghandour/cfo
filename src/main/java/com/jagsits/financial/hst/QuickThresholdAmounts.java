package com.jagsits.financial.hst;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import java.util.stream.IntStream;

/** The quick method's total threshold amount (the Streamlined Accounting (GST/HST) Regulations s. 2(3), 15(3)). */
final class QuickThresholdAmounts {

    private QuickThresholdAmounts() {}

    /**
     * The total threshold amount (s. 2(3)): the business's revenue with HST over the four fiscal quarters before the
     * year when it's given, otherwise this year's with its zero-rated exports and basic groceries (as s. 18 lets a new
     * registrant elect on what it expects), the lesser with the four quarters a quarter earlier when given (s. 15(3)(a)),
     * each annualized (× 365 / C), and its associates' supplies, each but sales of real property or capital assets, with
     * their tax.
     */
    static WorkingMoney total(HstRequest request, Rate rate) {
        WorkingMoney last = request.findPriorRevenue()
                .map(request::perYear)
                .orElseGet(() -> revenueIn(request, rate, FiscalCalendar.QUARTERS));
        // An election in effect before the year tests last fiscal year only (s. 15(3)(b)).
        WorkingMoney own = request.findPriorRevenueEarlier()
                .filter(_ -> !request.isQuickMethodElected())
                .map(request::perYear)
                .map(last::min)
                .orElse(last);
        return own.plus(associatesWithTax(request, rate));
    }

    /**
     * s. 2(3) for an election not in effect at the year's start, taking effect in quarter {@code quarter} (s. 15(3)(a)):
     * by the quarters before the year when given, the lesser of the four fiscal quarters ending with the one before and
     * the one before that, each (A + B) × 365 / C, C their days (undated, a 365-day year's four quarters), with the
     * associates'; else priorRevenue and priorRevenueEarlier.
     */
    static WorkingMoney newElection(HstRequest request, Rate rate, int quarter) {
        if (request.getPriorQuarterRevenue().isEmpty()) {
            return total(request, rate);
        }
        WorkingMoney own = fourQuarters(request, rate, quarter - 1).min(fourQuarters(request, rate, quarter - 2));
        return own.plus(associatesWithTax(request, rate));
    }

    private static WorkingMoney fourQuarters(HstRequest request, Rate rate, int last) {
        WorkingMoney revenue = IntStream.rangeClosed(last - 3, last)
                .mapToObj(q -> quarterRevenue(request, rate, q))
                .reduce(WorkingMoney.ZERO, WorkingMoney::plus);
        int days = HstComparison.PurchaseThreshold.DAYS_IN_YEAR;
        return request.findFiscalCalendar()
                .map(year -> revenue.times(days).dividedBy(year.days(last - 3, last)))
                .orElse(revenue);
    }

    /**
     * A fiscal quarter's revenue with HST (s. 2(3)(a)'s A + B): last year's and before as given, none before the first
     * given; this year's by the request's quarters, else the year's spread evenly.
     */
    private static WorkingMoney quarterRevenue(HstRequest request, Rate rate, int quarter) {
        if (quarter >= 1) {
            return revenueIn(request, rate, quarter).minus(revenueIn(request, rate, quarter - 1));
        }
        var prior = request.getPriorQuarterRevenue();
        int i = prior.size() - 1 + quarter;
        return i >= 0 ? prior.get(i).toWorking() : WorkingMoney.ZERO;
    }

    /** The revenue with HST of the year's first {@code count} quarters, as this year's stands in for priorRevenue. */
    private static WorkingMoney revenueIn(HstRequest request, Rate rate, int count) {
        WorkingMoney specified = request.partIn(count, HstRequest.Quarter::sales, request.getSales())
                .minus(request.partIn(count, HstRequest.Quarter::realPropertySales, request.getRealPropertySales()))
                .minus(request.partIn(count, HstRequest.Quarter::capitalAssetSales, request.getCapitalAssetSales()));
        return specified
                .times(Rate.ONE.plus(rate))
                .plus(request.partIn(count, HstRequest.Quarter::exports, request.getExports()))
                .plus(request.partIn(count, HstRequest.Quarter::basicGrocerySales, request.getBasicGrocerySales()));
    }

    /**
     * s. 2(3)(b): the associates' supplies but their sales of real property and capital assets, with their tax, else the
     * province's rate on them, unrounded: a stand-in for their own tax, not tax charged.
     */
    static WorkingMoney associatesWithTax(HstRequest request, Rate rate) {
        WorkingMoney associated = request.getAssociatedSupplies()
                .minus(request.getAssociatedCapitalAssetSales())
                .minus(request.getAssociatedRealPropertySales())
                .toWorking();
        return associated.plus(
                request.findAssociatedTax().map(Money::toWorking).orElseGet(() -> associated.times(rate)));
    }
}
