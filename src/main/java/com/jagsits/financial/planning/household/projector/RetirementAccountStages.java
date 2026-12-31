package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.AccountStage;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.funding.DrawdownPolicy;
import com.jagsits.financial.planning.household.funding.LifConversion;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.Year;
import java.util.Optional;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class RetirementAccountStages {

    private final Year year;
    private final Timeline timeline;
    private final DrawdownPolicy policy;
    private final LifeEvents events;

    LocalDate minimumBirthDate(Account account, Taxpayer owner) {
        if (!policy.youngerSpouseAge().contains(account.getId())) {
            return owner.getBirthDate();
        }
        return events.findMinimumSpouse(account.getId(), owner.getId(), Year.from(timeline.startDate()))
                .map(timeline::getPerson)
                .map(Taxpayer::getBirthDate)
                .filter(spouse -> spouse.isAfter(owner.getBirthDate()))
                .orElse(owner.getBirthDate());
    }

    boolean isQualifyingFund(AccountId id) {
        return policy.qualifyingFunds().contains(id);
    }

    Optional<LifConversion> lifConversion(AccountId id) {
        return policy.lifConversions().stream()
                .filter(c -> c.accountId().equals(id))
                .findFirst();
    }

    AccountStage stageOf(Account account) {
        if (events.convertsIn(account.getId(), year)) {
            return AccountStage.CONVERTING;
        }
        return events.isConverted(account.getId(), year) ? AccountStage.CONVERTED : AccountStage.ENTERED;
    }
}
