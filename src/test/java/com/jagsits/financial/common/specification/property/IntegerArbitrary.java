package com.jagsits.financial.common.specification.property;

/** Whole numbers of a range ({@link Whole}); any {@code int} until {@link #between}. */
public final class IntegerArbitrary implements Arbitrary<Integer> {

    private final int min;
    private final int max;
    private final boolean uniform;

    IntegerArbitrary(int min, int max, boolean uniform) {
        this.min = min;
        this.max = max;
        this.uniform = uniform;
    }

    public IntegerArbitrary between(int min, int max) {
        return new IntegerArbitrary(min, max, uniform);
    }

    /** Each number of the range as often, whatever its width. */
    public IntegerArbitrary uniform() {
        return new IntegerArbitrary(min, max, true);
    }

    @Override
    public Integer draw(Source source) {
        return (int) Whole.draw(source, min, max, uniform);
    }
}
