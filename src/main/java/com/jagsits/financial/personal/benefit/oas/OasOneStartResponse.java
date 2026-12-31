package com.jagsits.financial.personal.benefit.oas;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonTypeName;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.personal.benefit.oas.OasCalculator.OasEstimateResponse;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.Builder;
import lombok.With;

@JsonTypeName("ONE_START")
@With
@Builder(toBuilder = true)
public record OasOneStartResponse(
        Engine engine,
        Year asOfYear,

        @Statute(act = Act.INCOME_TAX_ACT, section = "180.2(2)(b)", name = "Social benefits repayment threshold")
        Money recoveryThreshold,

        OasEstimate pension,
        List<OasPayment> schedule,
        List<Warning> warnings)
        implements OasEstimateResponse {

    @Override
    public OasOneStartResponse withAmountsTaken(List<Warning> taken) {
        return toBuilder().warnings(Warned.plus(warnings, taken)).build();
    }

    public static OasOneStartResponseBuilder builder() {
        return new OasOneStartResponseBuilder().warnings(List.of());
    }

    public OasOneStartResponse {
        warnings = List.copyOf(warnings);
        requireNonNull(engine);
        requireNonNull(asOfYear);
        requireNonNull(recoveryThreshold);
        requireNonNull(pension);
        schedule = List.copyOf(schedule);
    }

    /** Whether the schedule reaches the month (it ends with the pensioner's life). */
    public boolean scheduled(YearMonth month) {
        return !schedule.isEmpty() && !month.isAfter(schedule.getLast().month());
    }

    public OasPayment payment(YearMonth month) {
        if (schedule.isEmpty()) {
            throw new IllegalArgumentException("No OAS payment scheduled for " + month);
        }
        int index = (int) schedule.getFirst().month().until(month, ChronoUnit.MONTHS);
        if (index < 0 || index >= schedule.size()) {
            throw new IllegalArgumentException("No OAS payment scheduled for " + month);
        }
        return schedule.get(index);
    }
}
