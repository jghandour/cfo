package com.jagsits.financial.common.specification.property;

/** Whole numbers of a range ({@link Whole}); a billion billion either side of nil until {@link #between}. */
public final class LongArbitrary implements Arbitrary<Long> {

    static final long WIDEST = 1_000_000_000_000_000_000L;

    private final long min;
    private final long max;
    private final boolean uniform;

    LongArbitrary(long min, long max, boolean uniform) {
        this.min = min;
        this.max = max;
        this.uniform = uniform;
    }

    public LongArbitrary between(long min, long max) {
        return new LongArbitrary(min, max, uniform);
    }

    /** Each number of the range as often, whatever its width. */
    public LongArbitrary uniform() {
        return new LongArbitrary(min, max, true);
    }

    @Override
    public Long draw(Source source) {
        return Whole.draw(source, min, max, uniform);
    }
}
