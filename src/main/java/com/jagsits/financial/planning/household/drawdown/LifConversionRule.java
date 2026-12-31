package com.jagsits.financial.planning.household.drawdown;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.household.funding.OneTimeUnlock;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * On December 31 of the year converts falls in (not before the jurisdiction allows) the LIRA becomes a LIF, and up to
 * the jurisdiction's one-time limit moves tax-free to the owner's RRSP/RRIF (unlockToId). From the next year a LIF pays
 * at least the RRIF minimum and at most its yearly maximum (a transfer of LIF_MAXIMUM takes it). Without a rule a LIRA
 * becomes a LIF at the end of the year the owner turns 71 with nothing unlocked. The request's form, against ids; the
 * funding side's {@code LifConversion} is it resolved to accounts.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class LifConversionRule implements ConversionRule {

    @NotNull
    @NotBlank
    AccountId accountId;

    /**
     * Ignored for an account that's already a LIF.
     */
    @Valid
    @Nullable
    PlanDate converts;

    @NotNull
    @Valid
    @Builder.Default
    OneTimeUnlock oneTimeUnlock = OneTimeUnlock.MAXIMUM;

    /**
     * The owner's RRSP (or RRIF) that receives the unlocked share; empty means nothing is unlocked.
     */
    @Nullable
    AccountId unlockToId;

    /**
     * Once the owner is old enough and all their locked-in money in the jurisdiction is under its threshold (a share of
     * the YMPE), it all comes out on January 1: a LIF's minimum for the year first, as taxable cash, then the rest moves
     * to unlockToId, tax-free, or is withdrawn as taxable cash when there is no unlockToId or the jurisdiction's law
     * only pays it to the owner.
     */
    boolean unlockSmallBalance;

    /**
     * With unlockSmallBalance: not before the year this falls in (and never before the jurisdiction's minimum age).
     */
    @Valid
    @Nullable
    PlanDate smallBalanceFrom;

    /**
     * When a physician states that the owner's life expectancy is shortened as the account's pension law asks (its
     * locked-in rules file cites it): on January 1 of each year from the one it falls in,
     * shortenedLifeExpectancyWithdrawal (empty: all of the account) is withdrawn, taxable. Empty: never.
     */
    @Valid
    @Nullable
    PlanDate shortenedLifeExpectancyFrom;

    @Nullable
    @Positive
    @Given
    Money shortenedLifeExpectancyWithdrawal;

    /**
     * Non-residency unlocking: once the owner has been a non-resident of Canada (their oas.periodsAbroad's
     * CEASED_TO_RESIDE) as long after leaving as the account's pension law asks (its locked-in rules file), on January
     * 1 of each year nonResidencyWithdrawal (empty: all of the account) is withdrawn, taxable.
     */
    boolean unlockOnNonResidency;

    @Valid
    @Nullable
    PlanDate nonResidencyFrom;

    @Nullable
    @Positive
    @Given
    Money nonResidencyWithdrawal;

    @Override
    public String fundName() {
        return "LIF";
    }
}
