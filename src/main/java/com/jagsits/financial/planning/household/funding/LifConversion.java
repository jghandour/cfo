package com.jagsits.financial.planning.household.funding;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.planning.event.PlanDate;
import java.util.Optional;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * The funding side's resolved form of the request's {@code LifConversionRule} (accounts, not ids). Not the
 * optimizer's {@link com.jagsits.financial.planning.optimization.LifConversion}, a decision that edits the rule.
 *
 * @param converts a LIF from December 31 of the year it falls in; null: as late as allowed, or an account that is
 *     already a LIF
 * @param smallBalanceFrom not before the year it falls in (null: the jurisdiction's minimum age)
 * @param shortenedLifeExpectancyFrom withdrawn each January 1 from the year it falls in (null: never)
 * @param shortenedLifeExpectancyWithdrawal at most this much a year, in start-date dollars (null: all of it)
 * @param unlockOnNonResidency withdrawn each January 1 once the owner has been a non-resident long enough
 * @param nonResidencyWithdrawal at most this much a year, in start-date dollars (null: all of it)
 * @param nonResidencyFrom not before the year it falls in (null: as soon as allowed)
 */
@With
@Builder(toBuilder = true)
public record LifConversion(
        AccountId accountId,
        @Nullable PlanDate converts,
        OneTimeUnlock oneTimeUnlock,
        @Nullable AccountId unlockTo,
        boolean unlockSmallBalance,
        @Nullable PlanDate smallBalanceFrom,
        @Nullable PlanDate shortenedLifeExpectancyFrom,
        @Nullable Money shortenedLifeExpectancyWithdrawal,
        boolean unlockOnNonResidency,
        @Nullable PlanDate nonResidencyFrom,
        @Nullable Money nonResidencyWithdrawal) {

    public LifConversion {
        requireNonNull(accountId);
        requireNonNull(oneTimeUnlock);
    }

    public Optional<PlanDate> findConverts() {
        return Optional.ofNullable(converts);
    }

    public Optional<PlanDate> findShortenedLifeExpectancyFrom() {
        return Optional.ofNullable(shortenedLifeExpectancyFrom);
    }

    public Optional<Money> findShortenedLifeExpectancyWithdrawal() {
        return Optional.ofNullable(shortenedLifeExpectancyWithdrawal);
    }

    public Optional<Money> findNonResidencyWithdrawal() {
        return Optional.ofNullable(nonResidencyWithdrawal);
    }

    public Optional<AccountId> findUnlockTo() {
        return Optional.ofNullable(unlockTo);
    }
}
