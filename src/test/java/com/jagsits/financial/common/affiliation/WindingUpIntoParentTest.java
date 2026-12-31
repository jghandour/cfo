package com.jagsits.financial.common.affiliation;

import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WindingUpIntoParentTest {

    private static final CorporationId SUBCO = CorporationId.of("subco");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final PersonId ALEX = PersonId.of("alex");
    private static final ShareClassId COMMON = ShareClassId.of("common");
    private static final ShareClassId PREFERRED = ShareClassId.of("preferred");

    private static Collection<PartyId> atArmsLength(CorporationId corporation) {
        return List.of();
    }

    @Test
    void ninetyPercentExactlyOfEachClassIsTheParent() {
        var shares = shares(Map.of(COMMON, "100"), holding(HOLDCO, COMMON, "90"), holding(ALEX, COMMON, "10"));

        assertThat(WindingUpIntoParent.parent(shares, WindingUpIntoParentTest::atArmsLength))
                .contains(HOLDCO);
    }

    @Test
    void aShareUnitUnderNinetyPercentIsNoParent() {
        var shares = shares(Map.of(COMMON, "100"), holding(HOLDCO, COMMON, "89.99"), holding(ALEX, COMMON, "10.01"));

        assertThat(WindingUpIntoParent.parent(shares, WindingUpIntoParentTest::atArmsLength))
                .isEmpty();
    }

    @Test
    void oneClassUnderNinetyPercentIsNoParent() {
        var shares = shares(
                Map.of(COMMON, "100", PREFERRED, "10"),
                holding(HOLDCO, COMMON, "100"),
                holding(HOLDCO, PREFERRED, "8"),
                holding(ALEX, PREFERRED, "2"));

        assertThat(WindingUpIntoParent.parent(shares, WindingUpIntoParentTest::atArmsLength))
                .isEmpty();
    }

    @Test
    void aClassWithNoneIssuedPasses() {
        var shares = shares(Map.of(COMMON, "100", PREFERRED, "0"), holding(HOLDCO, COMMON, "100"));

        assertThat(WindingUpIntoParent.parent(shares, WindingUpIntoParentTest::atArmsLength))
                .contains(HOLDCO);
    }

    @Test
    void sharesNoListedHolderHoldsAreHeldAtArmsLength() {
        var shares = shares(Map.of(COMMON, "100"), holding(HOLDCO, COMMON, "95"));

        assertThat(WindingUpIntoParent.parent(shares, _ -> List.of(ALEX))).contains(HOLDCO);
    }

    @Test
    void anotherHolderNotAtArmsLengthWithTheParentLeavesNoParent() {
        var shares = shares(Map.of(COMMON, "100"), holding(HOLDCO, COMMON, "95"), holding(ALEX, COMMON, "5"));

        assertThat(WindingUpIntoParent.parent(shares, c -> c.equals(HOLDCO) ? List.of(ALEX) : List.of()))
                .isEmpty();
    }

    @Test
    void anIndividualHoldingEveryShareIsNoParent() {
        var shares = shares(Map.of(COMMON, "100"), holding(ALEX, COMMON, "100"));

        assertThat(WindingUpIntoParent.parent(shares, WindingUpIntoParentTest::atArmsLength))
                .isEmpty();
    }

    @Test
    void noHoldingsEnteredIsNoParent() {
        var shares = shares(Map.of(COMMON, "100"));

        assertThat(WindingUpIntoParent.parent(shares, WindingUpIntoParentTest::atArmsLength))
                .isEmpty();
    }

    private static Shareholdings shares(Map<ShareClassId, String> issued, Shareholding... holdings) {
        var shareClasses = issued.entrySet().stream()
                .map(e -> ShareClass.builder()
                        .id(e.getKey())
                        .voting(true)
                        .common(true)
                        .issuedShares(new BigDecimal(e.getValue()))
                        .build())
                .toList();
        return Shareholdings.builder()
                .corporationId(SUBCO)
                .shareClasses(shareClasses)
                .shareholders(List.of(holdings))
                .build();
    }

    private static Shareholding holding(PartyId holder, ShareClassId shareClass, String shares) {
        return Shareholding.builder()
                .holderId(holder)
                .shareClassId(shareClass)
                .shares(new BigDecimal(shares))
                .build();
    }
}
