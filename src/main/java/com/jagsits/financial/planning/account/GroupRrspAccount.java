package com.jagsits.financial.planning.account;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.planning.common.AccountType;
import java.util.OptionalInt;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
public final class GroupRrspAccount extends RrspAccount {

    /**
     * Whether its owner could have stopped the pay going into it within the 12 months before each payment: what they
     * could have stopped isn't a qualifying group plan amount (ITA s. 204.2(1.31)), so none of it is in the group plan
     * amount that lets the pay put them over their limit untaxed. Most plans let members change what they put in; left
     * out, they could.
     */
    @Builder.Default
    @Statute(act = Act.INCOME_TAX_ACT, section = "204.2(1.31)", name = "Qualifying group plan amount")
    boolean couldStopContributions = true;

    @Override
    public boolean takesQualifyingGroupPlanAmounts() {
        return !couldStopContributions;
    }

    @Override
    public AccountType getType() {
        return AccountType.GROUP_RRSP;
    }

    @Override
    public OptionalInt rolloverRank() {
        return OptionalInt.of(2);
    }

    @Override
    public boolean takesUnlockedFunds() {
        return false;
    }

    @Override
    public boolean lockedUntilRetirement() {
        return true;
    }
}
