package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.personal.benefit.oas.OasCalculator;
import com.jagsits.financial.personal.benefit.oas.OasEstimateRequest;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.Year;
import java.time.YearMonth;

final class OasRequests {

    private OasRequests() {}

    static OasEstimateRequest pageRequest(Taxpayer person, DatedPlan plan) {
        var request = OasEstimateRequest.builder()
                .birthDate(person.getBirthDate())
                .inflationRate(plan.request().getAssumptions().getInflationRate())
                .starts(OasCalculator.EachAge.builder().build());
        person.findOas()
                .ifPresent(oas -> request.residencyYears(oas.getResidencyYears())
                        .residencyMonths(oas.getResidencyMonths())
                        .residencyMonthsBefore1952(oas.getResidencyMonthsBefore1952())
                        .statusOnJuly1977(oas.findStatusOnJuly1977().orElse(null))
                        .residentInCanadaSince(oas.findResidentInCanadaSince().orElse(null))
                        .presenceBeforeResidenceMonths(oas.getPresenceBeforeResidenceMonths())
                        .periodsAbroad(oas.getPeriodsAbroad())
                        .agreementPeriods(oas.getAgreementPeriods()));
        return request.build();
    }

    /**
     * The person's OAS as the projection pays it: {@link #pageRequest}'s, on the plan's own start and prices, with its schedule
     * from the first payment to the December of the plan's last year or of their death, the earlier, none paid after
     * the month of death.
     */
    static OasEstimateRequest oasPension(Taxpayer person, DatedPlan plan) {
        YearMonth death = YearMonth.from(plan.events().getDeath(person.getId()));
        Year last = Year.from(death);
        if (last.isAfter(plan.timeline().getLastYear())) {
            last = plan.timeline().getLastYear();
        }
        YearMonth first = YearMonth.from(plan.events().getPensionStart(person.getId(), LifeEvent.Pension.OAS));
        YearMonth until = last.atMonth(12);
        // A pension starting after the plan or the death has no month scheduled.
        return pageRequest(person, plan).toBuilder()
                .starts(OasCalculator.OneStart.builder()
                        .firstPayment(first)
                        .scheduleUntil(until.isBefore(first) ? null : until)
                        .death(OasCalculator.Death.builder().month(death).build())
                        .build())
                .prices(InflationIndexRequest.of(plan.market().indexation()))
                .build();
    }
}
