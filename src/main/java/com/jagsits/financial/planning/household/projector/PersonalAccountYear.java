package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DatePeriod;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.planning.account.AccountYear;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Zero (left out) or empty where it has none (a RRIF's minimum of zero is one). In the owner's death year, what rolled
 * over to the surviving spouse (an RRSP's to theirs, s. 60(l); a non-registered account, or the deceased's share of a
 * joint one, at its cost, s. 70(6); a TFSA) or was taxed on the final return, and a non-registered account's gain taxed
 * as sold at death (s. 70(5)).
 */
@Builder(toBuilder = true)
public record PersonalAccountYear(
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.3(1)", name = "RRIF minimum amount") @Nullable
        Money minimumWithdrawal,

        @Planner @Nullable Money forcedWithdrawal,
        @Nullable List<DatePeriod> lockedPeriods,

        @StatuteByJurisdiction(by = LockedInJurisdiction.class) @Nullable
        Money maximumWithdrawal,

        @Planner Money unlocked,
        @Planner Money transferredDirectly,
        @Planner Money rolledOverAtDeath,
        @Planner Money taxedAtDeath,

        @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
        Money gainAtDeath)
        implements AccountYear.Personal {

    public PersonalAccountYear {
        lockedPeriods = lockedPeriods == null ? null : List.copyOf(lockedPeriods);
        requireNonNull(unlocked);
        requireNonNull(transferredDirectly);
        requireNonNull(rolledOverAtDeath);
        requireNonNull(taxedAtDeath);
        requireNonNull(gainAtDeath);
    }

    @Override
    public AccountYear.Personal deflate(Factor inflationFactor) {
        return toBuilder()
                .minimumWithdrawal(Deflatable.deflateNullable(minimumWithdrawal, inflationFactor))
                .forcedWithdrawal(Deflatable.deflateNullable(forcedWithdrawal, inflationFactor))
                .maximumWithdrawal(Deflatable.deflateNullable(maximumWithdrawal, inflationFactor))
                .unlocked(unlocked.deflate(inflationFactor))
                .transferredDirectly(transferredDirectly.deflate(inflationFactor))
                .rolledOverAtDeath(rolledOverAtDeath.deflate(inflationFactor))
                .taxedAtDeath(taxedAtDeath.deflate(inflationFactor))
                .gainAtDeath(gainAtDeath.deflate(inflationFactor))
                .build();
    }
}
