package com.jagsits.financial.hst;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import lombok.Builder;

/**
 * Fiscal months {@code from} to {@code to} (0 to 12) as a part of a year given without its months: the year's spread
 * evenly, its sales to the cent, its parts of the year's sales (real property and capital assets, to registrants) and
 * its share of the year's purchases unrounded, shares that no rule rounds. With months, each reporting period's return
 * is its own (Gst34Returns).
 */
@Builder(toBuilder = true)
record FiscalMonths(
        HstRequest request, int from, int to, Money sales, WorkingMoney toRegistrants, WorkingMoney ineligibleSales) {

    static FiscalMonths of(HstRequest request, int from, int to) {
        return FiscalMonths.builder()
                .request(request)
                .from(from)
                .to(to)
                .sales(spread(request.getSales(), from, to).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .toRegistrants(spread(request.getRealPropertySalesToRegistrants(), from, to))
                .ineligibleSales(spread(request.getRealPropertySales().plus(request.getCapitalAssetSales()), from, to))
                .build();
    }

    private static WorkingMoney spread(Money year, int from, int to) {
        return spread(year.toWorking(), from, to);
    }

    private static WorkingMoney spread(WorkingMoney year, int from, int to) {
        return year.times(to - from).dividedBy(QuickElectionWindow.MONTHS);
    }

    WorkingMoney purchased(WorkingMoney yearAmount) {
        return spread(yearAmount, from, to);
    }

    WorkingMoney outside(WorkingMoney yearAmount) {
        return yearAmount.minus(purchased(yearAmount));
    }
}
