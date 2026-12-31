package com.jagsits.financial.planning.account;

import com.jagsits.financial.planning.common.AccountType;
import com.jagsits.financial.planning.flow.TaxCharacter;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
public final class LifAccount extends LockedInAccount {

    @Override
    public AccountType getType() {
        return AccountType.LIF;
    }

    @Override
    public TaxCharacter withdrawalCharacter(AccountStage stage) {
        return TaxCharacter.RRIF_WITHDRAWAL;
    }

    @Override
    public boolean isRetirementIncomeFund(AccountStage stage) {
        return true;
    }
}
