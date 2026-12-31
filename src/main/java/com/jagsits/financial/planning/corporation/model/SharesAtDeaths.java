package com.jagsits.financial.planning.corporation.model;

import static java.util.Collections.unmodifiableMap;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.event.LifeEvents;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;

/**
 * What the shares at death calculator's answers change of who holds a corporation's shares after a death: the run's
 * round input, none until the deaths are worked out (docs/model/shares-at-death.md, In the projection).
 *
 * @param inherited by a deceased whose shares the spouse takes at a first death, what each class of each corporation
 *     costs the spouse (Shareholders.Inherited)
 * @param redeemed  by corporation, the holders (as the plan lists them) whose shares an earlier death's estate with no
 *     heir to them holds, each with the day the corporation redeems them (s. 84(3)): theirs no more from that day
 */
@Builder(toBuilder = true)
public record SharesAtDeaths(
        Map<PersonId, Shareholders.Inherited> inherited, Map<CorporationId, Map<PartyId, LocalDate>> redeemed) {

    public static final SharesAtDeaths NONE =
            builder().inherited(Map.of()).redeemed(Map.of()).build();

    public SharesAtDeaths {
        inherited = Map.copyOf(inherited);
        var copied = new LinkedHashMap<CorporationId, Map<PartyId, LocalDate>>();
        redeemed.forEach((id, holders) -> copied.put(id, unmodifiableMap(new LinkedHashMap<>(holders))));
        redeemed = unmodifiableMap(copied);
    }

    /**
     * The earlier estates' shares redeemed as the plan has them (LifeEvents.redeemedHolders), no first death's cost:
     * who holds alone, for what reads the holders before any round (association, TOSI, funding).
     */
    public static SharesAtDeaths redeemedIn(LifeEvents events) {
        return builder().inherited(Map.of()).redeemed(events.redeemedHolders()).build();
    }

    /** The first deaths' shares the spouses took, none redeemed. */
    public static SharesAtDeaths inheritedOnly(Map<PersonId, Shareholders.Inherited> inherited) {
        return builder().inherited(inherited).redeemed(Map.of()).build();
    }
}
