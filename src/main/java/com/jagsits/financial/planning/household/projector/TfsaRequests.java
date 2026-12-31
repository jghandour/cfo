package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.personal.registered.TfsaCalculator.TfsaRequest;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import lombok.Builder;

/** Builds {@link TfsaRequest} instances for the household projection. */
final class TfsaRequests {

    private TfsaRequests() {}

    @Builder(toBuilder = true)
    record Activity(
            Money unusedRoom, Money distributionsLastYear, Money deposited, Function<Month, Money> withdrawnByMonth) {
        Activity {
            requireNonNull(unusedRoom);
            requireNonNull(distributionsLastYear);
            requireNonNull(deposited);
            requireNonNull(withdrawnByMonth);
        }
    }

    /** A minimal request to read the year's TFSA dollar limit (or resident excess limit). */
    static TfsaRequest forLimit(Year year, LocalDate birthDate, boolean resident, InflationIndex inflation) {
        return TfsaRequest.builder()
                .year(year)
                .birthDate(birthDate)
                .residentInCanada(resident)
                .dateOfDeath(null)
                .prices(InflationIndexRequest.of(inflation))
                .build();
    }

    /**
     * A person's full year request for excess-tax calculation: January 1 opening room, regular deposit on January 1,
     * and regular monthly withdrawals on the first of each month. Plan deaths occur on December 31, so no post-death
     * months exist in the year.
     */
    static TfsaRequest forYear(
            Year year, LocalDate birthDate, boolean resident, InflationIndex inflation, Activity activity) {
        var request = TfsaRequest.builder()
                .year(year)
                .birthDate(birthDate)
                .residentInCanada(resident)
                .unusedRoom(activity.unusedRoom())
                .distributionsLastYear(activity.distributionsLastYear())
                .dateOfDeath(null)
                .prices(InflationIndexRequest.of(inflation));
        if (activity.deposited().isPositive()) {
            request.contributions(List.of(TfsaRequest.Contribution.builder()
                    .date(year.atDay(1))
                    .amount(activity.deposited())
                    .type(TfsaRequest.Contribution.Type.REGULAR)
                    .build()));
        }
        var distributions = new ArrayList<TfsaRequest.Distribution>();
        for (Month month : Month.values()) {
            Money out = activity.withdrawnByMonth().apply(month);
            if (out.isPositive()) {
                distributions.add(TfsaRequest.Distribution.builder()
                        .date(year.atMonth(month).atDay(1))
                        .amount(out)
                        .type(TfsaRequest.Distribution.Type.REGULAR)
                        .build());
            }
        }
        if (!distributions.isEmpty()) {
            request.distributions(distributions);
        }
        return request.build();
    }
}
