package com.jagsits.financial.planning.trust;

import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PayerId;
import lombok.Builder;

/**
 * A trust's T3 slip to a taxpayer, one a slip part (TrustSlipPart.slip): its return designates the dividends paid on it
 * as the year's (s. 104(19)(a)(i)).
 *
 * @param trustId the trust, the slip's payer
 */
@Builder
public record TrustSlip(PartyId personId, PayerId trustId, TrustSlipPart part) {}
