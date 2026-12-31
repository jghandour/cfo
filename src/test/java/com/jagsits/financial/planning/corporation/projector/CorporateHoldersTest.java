package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.corporate.association.AssociationCalculator;
import com.jagsits.financial.corporate.association.AssociationTestUtils;
import com.jagsits.financial.corporate.tax.DividendOnShares;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.trust.Rollout;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** s. 112(3.01)(a)'s facts on each dividend's day, worked from the Act before the engine ran. */
class CorporateHoldersTest implements WithAssertions {

    private final AssociationCalculator calculator = AssociationTestUtils.calculator();

    private static final PersonId SAM = PersonId.of("sam");
    private static final TrustId TRUST = TrustId.of("family-trust");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final LocalDate ROLLOUT = LocalDate.parse("2026-07-01");

    /**
     * HoldCo, all Sam's, holds 4 of OpCo's 100 common shares, the family trust the other 96, until the trust distributes
     * them all to Sam on July 1, 2026. A dividend "received when" HoldCo and the persons it doesn't deal with at arm's
     * length own 5% or less of the class doesn't count against HoldCo's loss on the shares (s. 112(3.01)(a)): one
     * received on June 30 does not (4%: the trust's shares aren't Sam's yet), one received on July 1 does (Sam, who
     * controls HoldCo and so is related to it, s. 251(2)(b)(i), owns 96 more: 100%).
     */
    @Test
    void aDividendBeforeTheRolloutIsOnASmallHoldingAndOneAfterIsNot() throws Exception {
        var opco = corporation(OPCO, Map.of(HOLDCO, 4, TRUST, 96));
        var holdco = corporation(HOLDCO, Map.of(SAM, 100));
        var associations = Associations.of(calculator, List.of(opco, holdco), LifeEvents.of(List.of()), List.of(SAM));
        var rollout = Rollout.builder()
                .date(ROLLOUT)
                .distributions(List.of(Rollout.Distribution.builder()
                        .personId(SAM)
                        .share(Rate.ONE)
                        .build()))
                .build();
        var shareholders = Shareholders.builder()
                .rollouts(Map.of(TRUST, rollout))
                .costs(Map.of())
                .settlements(Map.of())
                .build();

        var facts = new DividendFacts(opco, associations, shareholders);

        assertThat(owned(facts.dividend(HOLDCO, ROLLOUT.minusDays(1), Money.of(100))))
                .isEqualByComparingTo("4");
        assertThat(owned(facts.dividend(HOLDCO, ROLLOUT, Money.of(100)))).isEqualByComparingTo("100");
        assertThat(owned(new DividendFacts(opco, associations, Shareholders.AS_ENTERED)
                        .dividend(HOLDCO, ROLLOUT, Money.of(100))))
                .isEqualByComparingTo("4");
    }

    /** What HoldCo and the persons it doesn't deal with at arm's length own of OpCo's common when it's received. */
    private static BigDecimal owned(DividendOnShares dividend) {
        var persons = dividend.getNotAtArmsLengthPersons().stream()
                .map(PartyId::value)
                .toList();
        return dividend.findPayerShareholdings().orElseThrow().getShareholders().stream()
                .filter(h -> h.getHolderId().equals(HOLDCO)
                        || persons.contains(h.getHolderId().value()))
                .map(h -> h.getShares())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static Corporation corporation(CorporationId id, Map<PartyId, Integer> holders) throws Exception {
        var shareClass =
                Json.mapper().readValue("{\"id\": \"common\", \"_type\": \"COMMON\"}", Corporation.ShareClass.class);
        var shareholders = holders.entrySet().stream()
                .map(entry -> Corporation.Shareholder.builder()
                        .holderId(entry.getKey())
                        .holdings(List.of(Corporation.Holding.builder()
                                .shareClassId(ShareClassId.of("common"))
                                .shares(BigDecimal.valueOf(entry.getValue()))
                                .build()))
                        .build())
                .toList();
        return Corporation.builder()
                .id(id)
                .name(id.value())
                .shareClasses(List.of(shareClass))
                .shareholders(shareholders)
                .build();
    }
}
