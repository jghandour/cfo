package com.jagsits.financial.planning.projection;

import com.jagsits.financial.personal.registered.WithdrawalLimitsRequest;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.AccountStage;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.util.Optional;

final class WithdrawalLimitsRequests {

    private WithdrawalLimitsRequests() {}

    /**
     * A household RRSP's or locked-in account's fund (the RRIF or LIF it becomes) at the start, as the projection asks
     * for its limits: the owner's age on January 1, the younger spouse's when its minimum is elected on it, today's
     * value, a LIF's jurisdiction. None for an account that doesn't become one.
     */
    static Optional<WithdrawalLimitsRequest> pageRequest(Account account, DatedPlan dated) {
        var plan = dated.request();
        var ownerId = account.findOwnerId();
        if (!account.isRetirementIncomeFund(AccountStage.CONVERTED) || ownerId.isEmpty()) {
            return Optional.empty();
        }
        LocalDate january1 = plan.getStartDate().withDayOfYear(1);
        var owner = plan.getTaxpayer(ownerId.get());
        var spouse = dated.policy().youngerSpouseAge().contains(account.getId())
                ? dated.events()
                        .findMinimumSpouse(account.getId(), owner.getId(), Year.from(january1))
                        .map(plan::getTaxpayer)
                : Optional.<Taxpayer>empty();
        Year year = Year.from(january1);
        // A fund the plan sets up later (or on the start year's December 31) is asked for as it would stand at the
        // start, so with no year it was set up in; one set up before is past its first year.
        var established =
                dated.events().findConversion(account.getId()).map(Year::from).filter(year::isAfter);
        WithdrawalLimitsRequest.WithdrawalLimitsRequestBuilder<?, ?> builder = account.lockedIn()
                ? WithdrawalLimitsRequest.Lif.builder()
                        .ageAtYearEnd(owner.ageOn(january1.withMonth(12).withDayOfMonth(31)))
                        .jurisdiction(account.getLockedInJurisdiction())
                        .fund(account.findLockedInFund().orElse(null))
                        .yearEstablished(established.orElse(null))
                : WithdrawalLimitsRequest.Rrif.builder();
        return Optional.of(builder.year(year)
                .age(owner.ageOn(january1))
                .spouseAge(spouse.filter(s -> s.getBirthDate().isAfter(owner.getBirthDate()))
                        .map(s -> s.ageOn(january1))
                        .orElse(null))
                .balance(account.openingValue())
                .qualifyingFund(dated.policy().qualifyingFunds().contains(account.getId()))
                .build());
    }
}
