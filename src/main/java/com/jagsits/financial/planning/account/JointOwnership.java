package com.jagsits.financial.planning.account;

import static java.util.Collections.unmodifiableMap;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PersonId;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** Its interest, dividends and gains are split between the owners by ownerShare. */
interface JointOwnership {

    @Nullable
    PersonId getCoOwnerId();

    /** With a co-owner, the owner's share of the income follows who contributed the money (CRA). */
    static Map<PersonId, Rate> holderShares(PersonId owner, @Nullable PersonId coOwner, Rate ownerShare) {
        if (coOwner == null) {
            return Map.of(owner, Rate.ONE);
        }
        var shares = new LinkedHashMap<PersonId, Rate>();
        shares.put(owner, ownerShare);
        shares.put(coOwner, ownerShare.complement());
        return unmodifiableMap(shares);
    }
}
