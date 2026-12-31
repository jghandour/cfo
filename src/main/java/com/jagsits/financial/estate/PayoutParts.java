package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.estate.PayoutSplit.PayoutHolder;
import com.jagsits.financial.estate.PayoutSplit.PayoutPart;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;

/** One run's holdings' parts of their corporations' wind-ups (PayoutSplit), each wind-up's split worked once. */
@RequiredArgsConstructor
final class PayoutParts {

    private final RunContext context;

    /** Each wind-up's split among its corporation's holders (payout), worked once a wind-up: the searches ask often. */
    private final Map<CorporationId, Map<WindUpPaidOut, Map<PayoutHolder, PayoutPart>>> payoutsCache = new HashMap<>();

    /** The holding's part of the corporation's wind-up {@code whole}. */
    WindUpPaidOut part(WindUpPaidOut whole, Holding holding) {
        return partOf(whole, holding).windUp();
    }

    /** The holding's part of the corporation's payout of {@code whole}, of every holder's at once (payout). */
    PayoutPart partOf(WindUpPaidOut whole, Holding holding) {
        var corporation = holding.getCorporationId();
        var parts = payoutsCache
                .computeIfAbsent(corporation, _ -> new IdentityHashMap<>())
                .computeIfAbsent(whole, w -> PayoutSplit.payout(context.request(), corporation, w));
        return getRequired(parts, PayoutHolder.of(context.request(), holding));
    }
}
