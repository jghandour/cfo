package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.funding.DrawdownPolicy;
import com.jagsits.financial.planning.investment.LossHarvesting;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.Year;
import java.util.Map;
import lombok.Builder;

/**
 * Each list in order; a step whose results the year reports (deaths, tax) hands them to the report through the books.
 */
@FunctionalInterface
interface YearStep {

    void run(YearContext context, YearBooks books, LocalDate date);

    @Builder(toBuilder = true)
    record YearContext(
            Year year,
            Timeline timeline,
            LifeEvents events,
            Market market,
            DrawdownPolicy policy,
            Earnings earnings,
            YearIncome plannedIncome,
            RetirementAccountStages stages,
            LossHarvesting lossHarvesting,
            Map<PersonId, Money> charitableGiftsByWill) {

        public YearContext {
            requireNonNull(year);
            requireNonNull(timeline);
            requireNonNull(events);
            requireNonNull(market);
            requireNonNull(policy);
            requireNonNull(earnings);
            requireNonNull(plannedIncome);
            requireNonNull(stages);
            requireNonNull(lossHarvesting);
            charitableGiftsByWill = Maps.copyOf(charitableGiftsByWill);
        }

        Factor inflationFactor() {
            return market.prices().at(year);
        }
    }
}
