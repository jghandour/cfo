package com.jagsits.financial.personal.registered;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.reference.Indexable;
import com.jagsits.financial.common.reference.Indexing;
import lombok.Builder;

/**
 * A registered plan's dollar limit for a year, as IndexedByYear grows it past the published years: from the unrounded
 * amount, the years' ratios and the rounding as {@code indexing} says.
 *
 * @param unrounded  what later years grow from: the published unrounded amount where the file gives one, else the
 *                   limit itself
 * @param neverFalls whether a year's limit is at least the year before's (the money purchase limit, s. 147.1(1)
 *                   "money purchase limit" (o)(ii); the TFSA's dollar limit has no such floor, s. 207.01(1))
 */
@Builder(toBuilder = true)
record DollarLimit(Money limit, WorkingMoney unrounded, Indexing indexing, boolean neverFalls)
        implements Indexable<DollarLimit> {

    DollarLimit {
        requireNonNull(limit);
        requireNonNull(unrounded);
        requireNonNull(indexing);
    }

    /** The limit from the unrounded amount, which stays the one later years grow from. */
    @Override
    public DollarLimit indexed(Factor factor) {
        return toBuilder().limit(indexing.indexed(unrounded, factor)).build();
    }

    /** The same, at least the year before's where the limit never falls. */
    @Override
    public DollarLimit indexed(Factor factor, DollarLimit yearBefore) {
        DollarLimit indexed = indexed(factor);
        return neverFalls
                ? indexed.toBuilder()
                        .limit(indexed.limit().max(yearBefore.limit()))
                        .build()
                : indexed;
    }

    @Override
    public Factor yearlyFactor(Factor ratio) {
        return indexing.yearlyFactor(ratio);
    }
}
