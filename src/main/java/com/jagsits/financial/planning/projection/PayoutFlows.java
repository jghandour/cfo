package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.shareholder.ClassDividendPayouts;
import com.jagsits.financial.planning.shareholder.ClassDividendPayouts.NonEligibleShares;
import java.time.Year;
import java.util.Map;
import java.util.function.Function;
import lombok.Builder;

@Builder(toBuilder = true)
record PayoutFlows(
        ClassDividendPayouts payouts,
        NonEligibleShares nonEligible,
        Map<PersonId, Dependant> dependants,
        Function<PersonId, AccountId> cashAccountOf)
        implements FlowContributor {

    PayoutFlows {
        requireNonNull(payouts);
        requireNonNull(nonEligible);
        dependants = dependants == null ? Map.of() : Map.copyOf(dependants);
        requireNonNull(cashAccountOf);
    }

    @Override
    public void addTo(PlanFlows flows) {
        for (var dividend : payouts.flows(nonEligible)) {
            flows.add(dividend);
            if (dividend.recipientId() != null
                    || dividend.holderId() == null
                    || !dividend.amount().isPositive()) {
                continue;
            }
            dividend.holderId().findPerson().ifPresent(personId -> {
                var dependant = dependants.get(personId);
                Year year = Year.from(dividend.date());
                if (dependant == null || dependant.ageIn(year) < 0 || !dependant.isAliveIn(year)) {
                    return;
                }
                flows.add(HouseholdFlow.Income.builder()
                        .date(dividend.date())
                        .amount(dividend.amount())
                        .toAccountId(cashAccountOf.apply(personId))
                        .personId(personId)
                        .payerId(dividend.corporationId())
                        .gross(dividend.amount())
                        .withheld(Money.ZERO)
                        .deductions(TaxableAmounts.NONE)
                        .origin(FlowOrigin.SCHEDULED)
                        .character(TaxCharacter.of(dividend.type()))
                        .build());
            });
        }
    }
}
