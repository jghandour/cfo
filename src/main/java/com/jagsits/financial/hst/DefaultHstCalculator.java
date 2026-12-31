package com.jagsits.financial.hst;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import java.time.Year;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The pure calculator: the quick method's election given ({@link Elected}: dated, or quickMethodElected), so it chooses
 * nothing ({@link ElectingHstCalculator} chooses it). ETA s. 225(1); Streamlined Accounting (GST/HST) Regulations Parts
 * IV and V.1.
 */
@RequiredArgsConstructor
class DefaultHstCalculator implements Calculator {

    private final TablesByYear tablesUsed = new TablesByYear();

    private final ByProvince<ProvincialHst> provinces;

    private final HstTables.Reporting reportingRules;
    private final TablesUsed reportingUsed;
    private final QuickElection quickElection;
    private final HstReporting reporting;
    private final Undated<PassengerVehicleLimits> vehicleLimits;
    private final TimeLimits timeLimits;
    private final String engineVersion;

    /**
     * Each method's lines (the regular, the quick for the periods its election covers, the simplified), then the
     * year's reporting by the method used: with a fiscal year and an election's day, each reporting period's net tax
     * is the method's in effect during it (s. 17(1)); without, the quick method's where the request elects it
     * (quickMethodElected), else the regular method's. With the request's months, each period's return is its own and
     * the year's lines their sums.
     */
    HstComparison compare(Elected<HstRequest> elected) {
        var request = elected.request();
        var province = provinces.get(request.getProvince());
        var tables = province.tables();
        Rate rate = tables.getRate();
        var limits = vehicleLimits.file();
        var window = quickElection.window(request, tables);
        Money capitalCredits = RegularMethod.capitalCredits(request, rate, limits);
        Money capitalCreditable = RegularMethod.capitalCreditable(request, limits);
        var yearRegular = RegularMethod.regular(request, tables, capitalCredits);
        var yearQuick = QuickMethod.quick(request, tables, window, yearRegular, capitalCredits, capitalCreditable);
        var spans = reporting.reportingPeriods().spans(request);
        boolean byMonths = request.getMonths().size() == QuickElectionWindow.MONTHS;
        var regular = yearRegular;
        var quick = yearQuick;
        var gst34 = byMonths ? new Gst34Returns(request, tables, limits) : null;
        Gst34Returns.@Nullable Returns returns = null;
        if (gst34 != null) {
            returns = gst34.returns(spans, window, yearQuick, yearRegular.adjustmentsAdded());
            regular = Gst34Returns.regularYear(returns.regular());
            quick = Gst34Returns.quickYear(yearQuick, returns);
        }
        boolean quickElected =
                window.byElection() || request.findQuickMethodElected().orElse(false);
        HstComparison.@Nullable Quick used = quickElected && quick.eligible() ? quick : null;
        var annualQuick = quickElection.annualPeriodQuick(request, window, used);
        return HstComparison.builder()
                .engine(Engine.of(engineVersion, tablesUsed(province, request)))
                .province(request.getProvince())
                .rate(rate)
                .regular(regular)
                .quick(quick)
                .simplified(SimplifiedMethod.simplified(tables, limits, request, regular.collected()))
                .reporting(reporting.reporting(
                        request,
                        used == null ? regular.netTax() : used.netTax(),
                        lastQuarter -> gst34 != null
                                ? gst34.firstPeriod(
                                                FiscalCalendar.MONTHS_A_QUARTER * lastQuarter,
                                                yearRegular.adjustmentsAdded(),
                                                annualQuick)
                                        .netTax()
                                : shortPeriodNetTax(request, lastQuarter, tables, capitalCreditable, annualQuick),
                        returns != null
                                ? (used == null ? returns.regular() : returns.quick())
                                : Gst34Returns.ofYear(spans, regular, used)))
                .smallSupplier(request.findSmallSupplier()
                        .map(quarters -> SmallSupplierStatus.of(quarters, reportingRules.getSmallSupplierLimit()))
                        .orElse(null))
                .quickMethodElection(QuickElection.election(request, window))
                .fiscalYear(request.findFiscalCalendar()
                        .map(calendar -> HstComparison.FiscalYear.builder()
                                .start(calendar.start())
                                .end(calendar.end())
                                .build())
                        .orElse(null))
                .build();
    }

    /**
     * The net tax of the year's quarters up to lastQuarter, a reporting period of their own (ETA s. 248(3)), by the
     * year's method, without the request's months: its sales and its input tax credits the year's spread evenly, each
     * line to the cent, without the meals' addition.
     */
    private static Money shortPeriodNetTax(
            HstRequest request,
            int lastQuarter,
            HstTables tables,
            Money capitalCreditable,
            HstComparison.@Nullable Quick quick) {
        var period = FiscalMonths.of(request, 0, FiscalCalendar.MONTHS_A_QUARTER * lastQuarter);
        Rate rate = tables.getRate();
        if (quick == null) {
            // The period's credits on its share of the year's purchases, each line rounded once (no rule rounds a
            // share).
            return RegularMethod.shortPeriodNetTax(
                    period, rate, QuickMethod.operatingCreditable(request).plus(capitalCreditable));
        }
        return QuickMethod.shortPeriodNetTax(period, rate, tables.getQuickMethod(), capitalCreditable, quick);
    }

    private TablesUsed tablesUsed(ProvincialHst province, HstRequest request) {
        var used = province.tablesUsed().plus(reportingUsed);
        if (request.findFiscalCalendar().isPresent()) {
            used = used.plus(timeLimits.tablesUsed(Jurisdiction.FEDERAL));
        }
        return request.vehicles().isPositive() ? used.plus(vehicleLimits.used()) : used;
    }

    /** Its tables don't change by year. */
    @Override
    public TablesUsed tablesUsed(Year year) {
        return tablesUsed.get(
                year,
                _ -> reportingUsed.plus(vehicleLimits.used()),
                provinces.all(),
                (province, _) -> province.tablesUsed());
    }
}
