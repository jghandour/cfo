package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The CPP death benefit is on the wind-up's T3 only where the wind-up day is in the estate's first taxation year,
 * which ends the day before the death's anniversary (EstateTaxationYears): an earlier death's wind-up is the day after
 * its year ends (DefaultPlanEstates.sameReturn).
 */
class SameReturnTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final Map<PersonId, Money> BENEFIT = Map.of(ALEX, Money.of(2_500));
    private static final LocalDate WIND_UP = LocalDate.parse("2031-01-01");

    @Test
    void aDeathOnDecember31WindsUpInTheFirstYear() {
        assertThat(DefaultPlanEstates.sameReturn(BENEFIT, diesOn("2030-12-31"), WIND_UP))
                .isEqualTo(BENEFIT);
    }

    /** Alex dies January 1, 2030: the first taxation year ends December 31, 2030, before the wind-up. */
    @Test
    void aDeathOnJanuary1WindsUpInTheSecondYear() {
        assertThat(DefaultPlanEstates.sameReturn(BENEFIT, diesOn("2030-01-01"), WIND_UP))
                .isEmpty();
    }

    private static LifeEvents diesOn(String date) {
        return LifeEvents.of(List.of(LifeEvent.Death.builder()
                .personId(ALEX)
                .date(LocalDate.parse(date))
                .build()));
    }
}
