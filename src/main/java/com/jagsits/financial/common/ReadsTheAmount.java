package com.jagsits.financial.common;

import static java.lang.annotation.ElementType.CONSTRUCTOR;
import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.RetentionPolicy.CLASS;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * A method outside {@code common} that reads a {@link Money}'s {@code amount()} for what isn't amount arithmetic: a search
 * variable or a count kept as a plain {@code BigDecimal} (an income level, an optimization's position or step, a trade's
 * units), a search's fitted points, an exact search's own arithmetic (the T3's rationals), a request's plain weight
 * (what another calculator shares by) or a unit price. A message's figure is written by {@code Money} itself
 * ({@code inWholeDollars}, {@code asWritten}) and a count of cents or steps is {@code Money}'s ({@code cents},
 * {@code wholeSteps}). Each annotated method is the narrowest that reads it. Amount arithmetic, and sharing an amount by others, go through {@code Money},
 * {@code WorkingMoney} and {@code Ratio} (docs/code.md, Money and dates; {@code ConventionRulesTest}).
 */
@Documented
@Retention(CLASS)
@Target({METHOD, CONSTRUCTOR})
public @interface ReadsTheAmount {

    /** What the amount is read for. */
    String value();
}
