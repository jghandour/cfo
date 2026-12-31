package com.jagsits.financial.common.specification.corporate;

import com.jagsits.financial.common.specification.property.Arbitraries;
import com.jagsits.financial.common.specification.property.Arbitrary;
import java.math.BigDecimal;

/** What the groups' properties draw from. */
public final class CorporateTaxArbitraries {

    private CorporateTaxArbitraries() {}

    public static Arbitrary<BigDecimal> amounts() {
        return Arbitraries.bigDecimals()
                .between(BigDecimal.ZERO, new BigDecimal("2000000"))
                .ofScale(2);
    }

    public static Arbitrary<BigDecimal> shares() {
        return Arbitraries.bigDecimals()
                .between(BigDecimal.ZERO, BigDecimal.ONE)
                .ofScale(4);
    }

    public static Arbitrary<BigDecimal> signed() {
        return Arbitraries.bigDecimals()
                .between(new BigDecimal("-500000"), new BigDecimal("2000000"))
                .ofScale(2);
    }
}
