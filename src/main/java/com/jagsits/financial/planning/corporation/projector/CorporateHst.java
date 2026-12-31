package com.jagsits.financial.planning.corporation.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.hst.HstCalculator;
import com.jagsits.financial.hst.HstRequest;
import com.jagsits.financial.planning.business.BusinessAccruals;
import com.jagsits.financial.planning.business.Hst;
import com.jagsits.financial.planning.business.HstMethod;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.corporation.model.Corporation;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The year's method works on the fiscal year's supplies and expenses, the year's as the plan has them (HstRequests) for
 * the days its business earns in it (from its start, to its end or a wind-up's), the plan's start not counted: the
 * quick method's 1% credit is on the first $30,000 of the fiscal year's supplies (Streamlined Accounting (GST/HST)
 * Regulations s. 17(1) D(c)), whatever its days; last year's and the year before's alike, and its associates' last
 * fiscal year's supplies (HstRequests.ofFiscalYear, withAssociatesFiscalYears). What it keeps is booked for the plan's
 * part of those days, pro rata to the business income; the rest, kept before the plan's start, is the start year's
 * return's alone (BusinessAccruals.beforeStart).
 */
@AllArgsConstructor(access = AccessLevel.PRIVATE)
final class CorporateHst {

    private final HstCalculator calculator;
    private final HstMethod regular;
    private final HstMethod quick;
    private final BiFunction<CorporationId, TaxYear, HstMethod.AssociateSupply> extraAssociates;

    CorporateHst(HstCalculator hstCalculator) {
        this(
                hstCalculator,
                HstMethod.Regular.builder().build(),
                HstMethod.Quick.builder().calculator(hstCalculator).build(),
                CorporatePlan.NO_EXTRA_HST_ASSOCIATES);
    }

    CorporateHst withExtraAssociates(BiFunction<CorporationId, TaxYear, HstMethod.AssociateSupply> extra) {
        return extra.equals(CorporatePlan.NO_EXTRA_HST_ASSOCIATES)
                ? this
                : new CorporateHst(calculator, regular, quick, extra);
    }

    /**
     * Inputs to {@link #kept(Inputs)}.
     *
     * @param businessIncome the year's business income from the plan's start; none where its business ended before it
     * @param closes         the last day it earns in the year (a wind-up's day before it)
     * @param associates     each corporation associated with it at the end of that associate's own last fiscal year
     *                       ending in the threshold period, with that fiscal year
     */
    @Builder(toBuilder = true)
    record Inputs(
            Corporation corporation,
            TaxYear taxYear,
            Market market,
            Money businessIncome,
            LocalDate closes,
            HstMethod.@Nullable Carry carried,
            Function<TaxYear, List<HstRequests.AssociateYear>> associates) {
        Inputs {
            requireNonNull(corporation);
            requireNonNull(taxYear);
            requireNonNull(market);
            requireNonNull(businessIncome);
            requireNonNull(closes);
            requireNonNull(associates);
        }
    }

    /** Empty in the plan's first year or after a year without HST business income. */
    HstMethod.Kept kept(Inputs inputs) {
        var c = inputs.corporation();
        var taxYear = inputs.taxYear();
        var market = inputs.market();
        var businessIncome = inputs.businessIncome();
        var closes = inputs.closes();
        var carried = inputs.carried();
        var associates = inputs.associates();
        var income = c.getBusinessIncome();
        if (income == null
                || income.getHst() == null
                || income.getAmount().getValue().isZero()) {
            return HstMethod.Kept.NONE;
        }
        Money fiscalYear = BusinessAccruals.fiscalYearIncome(c, closes, taxYear, market);
        if (fiscalYear.isZero()) {
            return HstMethod.Kept.NONE;
        }
        var method = income.getHst().methodIn(Year.from(taxYear.end()));
        var asked = request(c, taxYear, closes, market);
        var lastYear = HstRequests.yearBefore(c, taxYear);
        var yearBefore = HstRequests.yearBefore(c, lastYear);
        return method(method)
                .kept(
                        HstMethod.Requests.builder()
                                .year(
                                        method == Hst.Method.QUICK
                                                ? HstRequests.withAssociatesFiscalYears(
                                                        asked,
                                                        associates.apply(lastYear),
                                                        market,
                                                        calculator,
                                                        extraAssociates.apply(c.getId(), lastYear))
                                                : asked)
                                .lastYear(() -> request(c, lastYear, closes, market))
                                .yearBefore(() -> request(c, yearBefore, closes, market))
                                .build(),
                        carried)
                .fromStart(businessIncome.shareOf(fiscalYear));
    }

    private static HstRequest request(Corporation c, TaxYear taxYear, LocalDate closes, Market market) {
        return HstRequests.ofFiscalYear(c, taxYear, closes, market)
                .orElseThrow(() -> new IllegalStateException("Only asked of a business that charges HST"));
    }

    private HstMethod method(Hst.Method method) {
        return switch (method) {
            case REGULAR -> regular;
            case QUICK -> quick;
        };
    }
}
