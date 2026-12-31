package com.jagsits.financial.common.reference;

import com.jagsits.financial.common.Money;

/**
 * A table's amounts visited by path, as its file names them ({@code credits.age.amount}, {@code brackets[1].from}),
 * each made anew: how an indexed table finds each amount's figure before rounding ({@link Unrounded}).
 */
@FunctionalInterface
public interface Amounts {

    Money at(String path, Money amount);

    /** The amounts of a section named {@code name}. */
    default Amounts in(String name) {
        return (path, amount) -> at(name + "." + path, amount);
    }

    /** The amounts of the {@code index}th of a list named {@code name}. */
    default Amounts in(String name, int index) {
        return (path, amount) -> at(name + "[" + index + "]." + path, amount);
    }
}
