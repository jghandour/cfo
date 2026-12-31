package com.jagsits.financial.planning.household.account;

import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.personal.registered.WithdrawalLimitsCalculator;
import com.jagsits.financial.personal.registered.WithdrawalLimitsRequest;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A locked-in account's owner as the withdrawal limits calculator takes them for its unlocking rules alone (the first
 * year a LIF may be held, what each way out allows), asked on December 31 of a year, the day a plan's conversions fall
 * on: the plan's checks, its conversions and the optimizer's choices ask the same.
 */
public final class LockedInRequests {

    private LockedInRequests() {}

    /**
     * For a plan's checks, which run before the rest of its validation: none where the request it builds isn't one the
     * calculator takes (an age on January 1 out of its range, as a birth after the year gives), which the plan's other
     * constraints report.
     */
    public static Optional<WithdrawalLimitsCalculator.Unlocking> findUnlocking(
            WithdrawalLimitsCalculator calculator,
            Taxpayer owner,
            LockedInJurisdiction jurisdiction,
            @Nullable String fund,
            Year year) {
        int age = owner.ageOn(year.atDay(1));
        return age < 0 || age > WithdrawalLimitsRequest.MAXIMUM_AGE
                ? Optional.empty()
                : Optional.of(unlocking(calculator, owner, jurisdiction, fund, year));
    }

    public static WithdrawalLimitsCalculator.Unlocking unlocking(
            WithdrawalLimitsCalculator calculator,
            Taxpayer owner,
            LockedInJurisdiction jurisdiction,
            @Nullable String fund,
            Year year) {
        return ((WithdrawalLimitsCalculator.LifLimits) calculator.calculate(request(owner, jurisdiction, fund, year)))
                .findUnlocking()
                .orElseThrow();
    }

    static WithdrawalLimitsRequest.Lif request(
            Taxpayer owner, LockedInJurisdiction jurisdiction, @Nullable String fund, Year year) {
        LocalDate december31 = year.atMonth(Month.DECEMBER).atEndOfMonth();
        return WithdrawalLimitsRequest.Lif.builder()
                .year(year)
                .age(owner.ageOn(year.atDay(1)))
                .ageAtYearEnd(owner.ageOn(december31))
                .jurisdiction(jurisdiction)
                .fund(fund)
                .balance(Money.ZERO)
                .unlocking(WithdrawalLimitsRequest.Unlocking.builder()
                        .birthDate(owner.getBirthDate())
                        .applicationDate(december31)
                        .build())
                .build();
    }
}
