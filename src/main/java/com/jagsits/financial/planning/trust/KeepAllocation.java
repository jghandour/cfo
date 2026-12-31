package com.jagsits.financial.planning.trust;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import java.util.List;
import java.util.Map;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

/** Nothing paid out: all of it taxed in the trust. */
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
public final class KeepAllocation extends TrustAllocation {

    @Override
    public Type getType() {
        return Type.KEEP;
    }

    @Override
    public Map<PartyId, Rate> parts(List<Trust.Beneficiary> alive, List<PersonId> dependants) {
        return Map.of();
    }

    @Override
    public Map<PartyId, Money> paid(
            TrustId trustId, Money amount, List<Trust.Beneficiary> alive, List<PersonId> dependants) {
        return Map.of();
    }
}
