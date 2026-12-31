package com.jagsits.financial.hst;

import com.jagsits.financial.common.Money;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class DefaultHstRules implements HstRules {

    private final HstTables.Reporting reporting;
    private final ReportingPeriods periods;
    private final PassengerVehicleLimits vehicleLimits;

    @Override
    public Money smallSupplierLimit() {
        return reporting.getSmallSupplierLimit();
    }

    @Override
    public List<LocalDate> reportingPeriodStarts(HstRequest request) {
        return request.findFiscalCalendar()
                .map(calendar -> periods.dated(request, calendar).stream()
                        .map(ReportingPeriods.Dated::start)
                        .toList())
                .orElse(List.of());
    }

    @Override
    public Year zeroEmissionVehicleFirstYear() {
        return vehicleLimits.zeroEmissionVehicleFirstYear();
    }

    @Override
    public Year zeroEmissionVehicleLastYear() {
        return vehicleLimits.getZeroEmissionVehicleLastYear();
    }
}
