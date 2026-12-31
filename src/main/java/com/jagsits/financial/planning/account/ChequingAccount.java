package com.jagsits.financial.planning.account;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.planning.common.AccountType;
import com.jagsits.financial.planning.common.Assumptions;
import java.util.Optional;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
public final class ChequingAccount extends CashAccount {

    @Override
    public AccountType getType() {
        return AccountType.CHEQUING;
    }

    @Override
    public boolean isChequing() {
        return true;
    }

    @Override
    public Optional<Rate> findAssumedReturn(Assumptions assumptions) {
        return Optional.of(assumptions.getChequingReturnRate());
    }
}
