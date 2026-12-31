package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Set;
import lombok.Builder;

/**
 * What each estate freeze's new shares are subscribed for, paid into the corporation's cash on the freeze's day (their
 * paid-up capital): from the cash-flow account where a taxpayer living then subscribes, a bill as any other; from
 * outside the plan where a dependant, a trust or someone else does (docs/model/corporations.md, Conventions). None for a
 * freeze before the plan's start, after its last year, or of a corporation closed by then.
 */
@Builder
record FreezeSubscriptionFlows(
        List<Corporation> corporations,
        Set<PersonId> taxpayers,
        AccountId cashFlowAccountId,
        LocalDate startDate,
        Year lastYear,
        LifeEvents events)
        implements FlowContributor {

    FreezeSubscriptionFlows {
        corporations = List.copyOf(corporations);
        taxpayers = Set.copyOf(taxpayers);
    }

    @Override
    public void addTo(PlanFlows flows) {
        for (var corporation : corporations) {
            var freeze = corporation.findFreeze().orElse(null);
            if (freeze == null || freeze.getYear().isAfter(lastYear)) {
                continue;
            }
            LocalDate day = freeze.getYear().atDay(1);
            if (day.isBefore(startDate)
                    || events.findClosing(corporation.getId())
                            .filter(closing -> closing.isBefore(day))
                            .isPresent()) {
                continue;
            }
            for (var subscriber : freeze.getShareholders()) {
                var paid = subscriber.getAdjustedCostBase();
                if (!paid.isPositive()) {
                    continue;
                }
                flows.add(CorporateFlow.SharesIssued.builder()
                        .date(day)
                        .amount(paid)
                        .corporationId(corporation.getId())
                        .subscriberId(subscriber.getHolderId())
                        .build());
                subscriber
                        .getHolderId()
                        .findPerson()
                        .filter(taxpayers::contains)
                        .filter(person -> !day.isAfter(events.getDeath(person)))
                        .ifPresent(person -> flows.add(HouseholdFlow.SubscribedForShares.builder()
                                .date(day)
                                .amount(paid)
                                .fromAccountId(cashFlowAccountId)
                                .personId(person)
                                .corporationId(corporation.getId())
                                .build()));
            }
        }
    }
}
