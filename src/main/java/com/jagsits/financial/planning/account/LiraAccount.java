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
public final class LiraAccount extends LockedInAccount {

    @Override
    public AccountType getType() {
        return AccountType.LIRA;
    }

    @Override
    public TaxCharacter withdrawalCharacter(AccountStage stage) {
        return stage.isConverted() ? TaxCharacter.RRIF_WITHDRAWAL : TaxCharacter.RRSP_WITHDRAWAL;
    }

    @Override
    public boolean locksWithdrawals(AccountStage stage) {
        return !stage.isConverted();
    }

    @Override
    public boolean becomesLif() {
        return true;
    }
}
