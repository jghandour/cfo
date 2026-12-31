package com.jagsits.financial.planning.household.funding;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.personal.registered.WithholdingSchedule;
import com.jagsits.financial.planning.funding.Withholding;
import java.util.List;
import lombok.Builder;

/** A registered account's withholding (the RRSP calculator's schedule) as the funding search reads it. */
@Builder(toBuilder = true)
public record ScheduledWithholding(WithholdingSchedule schedule) implements Withholding {

    public ScheduledWithholding {
        requireNonNull(schedule);
    }

    @Override
    public Money netOf(Money gross) {
        return schedule.netOf(gross);
    }

    @Override
    public List<Money> breaks() {
        return schedule.breaks();
    }
}
