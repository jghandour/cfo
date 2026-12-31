package com.jagsits.financial.corporate.tax;

import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.id.CorporationId;
import org.junit.jupiter.api.Test;

/** s. 88(1)'s 90% over each class's issued shares, not only those its holders listed hold. */
class ParentsOfTheWindUpsTest {

    private static WindUpYear windUp(int issuedShares) {
        return Json.mapper().readValue("""
                {
                  "cash": 1000,
                  "shareClasses": [{"id": "common", "paidUpCapital": 100, "issuedShares": %d}],
                  "shareholders": [
                    {"corporationId": "holdco", "holdings": [{"shareClassId": "common", "shares": 90}]}
                  ]
                }
                """.formatted(issuedShares), WindUpYear.class);
    }

    @Test
    void ninetyPercentOfTheIssuedSharesMakesTheParent() {
        assertThat(ParentsOfTheWindUps.parent(windUp(100))).contains(CorporationId.of("holdco"));
    }

    @Test
    void allTheHoldingsButUnderNinetyPercentOfTheIssuedSharesMakeNone() {
        assertThat(ParentsOfTheWindUps.parent(windUp(101))).isEmpty();
    }
}
