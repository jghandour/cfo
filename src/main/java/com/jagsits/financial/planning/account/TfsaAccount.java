package com.jagsits.financial.planning.account;

import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.planning.common.AccountType;
import java.util.Optional;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
public final class TfsaAccount extends InvestmentAccount {

    @Override
    public AccountType getType() {
        return AccountType.TFSA;
    }

    @Override
    public Optional<ContributionRoom> findRoom() {
        return findOwnerId().map(ContributionRoom.Tfsa::of);
    }

    /** A registered plan usually names a beneficiary, so it passes outside the estate. */
    @Override
    public PassesBy defaultPassesBy() {
        return PassesBy.OUTSIDE_ESTATE;
    }

    @Override
    public boolean heldByPeople() {
        return true;
    }

    @Override
    public boolean pledgeable() {
        return true;
    }

    @Override
    public AtDeath atDeath() {
        return AtDeath.SUCCESSOR_HOLDER;
    }
}
