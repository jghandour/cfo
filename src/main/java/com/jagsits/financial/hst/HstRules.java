package com.jagsits.financial.hst;

import com.jagsits.financial.common.Money;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;

public interface HstRules {

    /** ETA s. 148. */
    Money smallSupplierLimit();

    /** The first days of the request's reporting periods in its fiscal year (ETA s. 245(2)); none without one. */
    List<LocalDate> reportingPeriodStarts(HstRequest request);

    /** First acquisition year of a zero-emission vehicle (ITA s. 248(1) "zero-emission vehicle" (b)). */
    Year zeroEmissionVehicleFirstYear();

    /** Last acquisition year of a zero-emission vehicle (ITA s. 248(1) "zero-emission vehicle" (b)). */
    Year zeroEmissionVehicleLastYear();
}
