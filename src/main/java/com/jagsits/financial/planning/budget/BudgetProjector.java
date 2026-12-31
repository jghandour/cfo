package com.jagsits.financial.planning.budget;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Timeline;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.With;

public interface BudgetProjector {

    List<BudgetYear> project(Budget budget, Market market, Timeline timeline, LifeEvents events);

    /**
     * Unrounded spending for one year.
     *
     * @param taxableBenefits  personId → corporation-paid spending that is a taxable benefit to them
     * @param employeeBenefits of those, the ones the corporation deducts (an employee's, not a shareholder's), by the
     *                         corporation giving them: pensionable for CPP
     */
    @With
    @Builder(toBuilder = true)
    record BudgetYear(
            Year year,
            Map<PersonId, Integer> ages,
            boolean survivor,
            Factor inflationFactor,
            List<Payment> payments,
            Map<PersonId, Money> taxableBenefits,
            Map<PersonId, Map<CorporationId, Money>> employeeBenefits) {

        public BudgetYear {
            requireNonNull(year);
            ages = unmodifiableMap(new LinkedHashMap<>(ages));
            requireNonNull(inflationFactor);
            payments = List.copyOf(payments);
            taxableBenefits = unmodifiableMap(new LinkedHashMap<>(taxableBenefits));
            var byPerson = new LinkedHashMap<PersonId, Map<CorporationId, Money>>();
            employeeBenefits.forEach((person, byCorporation) ->
                    byPerson.put(person, unmodifiableMap(new LinkedHashMap<>(byCorporation))));
            employeeBenefits = unmodifiableMap(byPerson);
        }
    }
}
