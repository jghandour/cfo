package com.jagsits.financial.planning.corporation.projector;

import static java.util.Collections.unmodifiableSet;

import com.jagsits.financial.planning.common.DividendPool;
import java.util.EnumSet;
import java.util.Set;
import lombok.Builder;

/**
 * The pools at the year's end (PoolAdditions) a payer's dividends of the year are sized by, as far as their room can
 * type a dividend: what a move of the room would change in the next run.
 *
 * @param draws   the funding's and top-ups' pools whose room decides a draw's type: the GRIP and the ERDTOH (a draw
 *     past them is non-eligible), the NERDTOH only where a pool of another type follows it (past it a draw is
 *     non-eligible anyway)
 * @param classes the pools a class dividend pays out of whole, its amount their room
 */
@Builder(toBuilder = true)
public record YearEndSizing(Set<DividendPool> draws, Set<DividendPool> classes) {

    public YearEndSizing {
        draws = unmodifiableSet(draws.isEmpty() ? EnumSet.noneOf(DividendPool.class) : EnumSet.copyOf(draws));
        classes = unmodifiableSet(classes.isEmpty() ? EnumSet.noneOf(DividendPool.class) : EnumSet.copyOf(classes));
    }

    public boolean isEmpty() {
        return draws.isEmpty() && classes.isEmpty();
    }

    /** Whether either reads the pool. */
    public boolean reads(DividendPool pool) {
        return draws.contains(pool) || classes.contains(pool);
    }

    /** The two together, each pool read by either. */
    public YearEndSizing plus(YearEndSizing other) {
        var allDraws = EnumSet.noneOf(DividendPool.class);
        allDraws.addAll(draws);
        allDraws.addAll(other.draws);
        var allClasses = EnumSet.noneOf(DividendPool.class);
        allClasses.addAll(classes);
        allClasses.addAll(other.classes);
        return YearEndSizing.builder().draws(allDraws).classes(allClasses).build();
    }
}
