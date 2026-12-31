package com.jagsits.financial.common;

import java.util.List;
import java.util.stream.Stream;

/**
 * A response that carries, among its warnings, those of the request's own amounts the read moved to their lines'
 * precision ({@code common.form.AmountsTaken}); each endpoint's response type has it, so its warnings are typed
 * ({@code ConventionRulesTest}).
 *
 * @param <R> the response's own type
 */
public interface Warned<R> {

    /** This response with {@code taken} added to its warnings ({@link #plus}). */
    R withAmountsTaken(List<Warning> taken);

    /** A response's warnings, then those added: the one way every response adds the amounts taken to its own. */
    static <W> List<W> plus(List<W> warnings, List<? extends W> added) {
        return Stream.concat(warnings.stream(), added.stream()).toList();
    }
}
