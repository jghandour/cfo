package com.jagsits.financial.common.specification.property;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Decimal numbers of a range at a scale, the cent until {@link #ofScale}: the whole numbers of that scale's units
 * ({@link Whole}), so an amount's edge cases are its ends, nil and a unit from each.
 */
public final class BigDecimalArbitrary implements Arbitrary<BigDecimal> {

    private final BigDecimal min;
    private final BigDecimal max;
    private final int scale;

    BigDecimalArbitrary(BigDecimal min, BigDecimal max, int scale) {
        this.min = min;
        this.max = max;
        this.scale = scale;
    }

    public BigDecimalArbitrary between(BigDecimal min, BigDecimal max) {
        return new BigDecimalArbitrary(min, max, scale);
    }

    public BigDecimalArbitrary ofScale(int scale) {
        return new BigDecimalArbitrary(min, max, scale);
    }

    @Override
    public BigDecimal draw(Source source) {
        long units = Whole.draw(source, units(min, RoundingMode.CEILING), units(max, RoundingMode.FLOOR), false);
        return BigDecimal.valueOf(units, scale);
    }

    private long units(BigDecimal bound, RoundingMode inward) {
        return bound.setScale(scale, inward).unscaledValue().longValueExact();
    }
}
