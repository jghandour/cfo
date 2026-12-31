package com.jagsits.financial.hst;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/**
 * reference/tax/passenger-vehicles.json: a passenger vehicle's capital cost limit before sales tax (Income Tax
 * Regulations s. 7307(1)(b) and (1.1), A), by the date it's acquired, in date order.
 */
@SuppressWarnings("ClassCanBeRecord")
@Value
@Builder
class PassengerVehicleLimits implements ReferenceFile {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    List<Limit> capitalCostLimits;
    List<Limit> zeroEmissionCapitalCostLimits;
    Year zeroEmissionVehicleLastYear;

    Year zeroEmissionVehicleFirstYear() {
        return Year.from(zeroEmissionCapitalCostLimits.getFirst().getFrom());
    }

    Money limit(Year acquired) {
        return in(capitalCostLimits, acquired);
    }

    Money zeroEmissionLimit(Year acquired) {
        return in(zeroEmissionCapitalCostLimits, acquired);
    }

    /**
     * The last limit from a date in the year or before: one from within it (the zero-emission limit's March 19, 2019)
     * is the year's, a zero-emission vehicle being one acquired after that day.
     */
    private static Money in(List<Limit> limits, Year acquired) {
        return limits.reversed().stream()
                .filter(l -> !Year.from(l.getFrom()).isAfter(acquired))
                .findFirst()
                .orElseThrow(
                        () -> new IllegalStateException("No capital cost limit for a vehicle acquired in " + acquired))
                .getAmount();
    }

    @SuppressWarnings("ClassCanBeRecord")
    @Value
    @Builder
    static class Limit {
        LocalDate from;
        Money amount;
    }
}
