package com.jagsits.financial.common.form;

import static java.lang.annotation.ElementType.*;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * An amount whose form line or statute differs from one value to the next, each naming its own in a component beside
 * it ({@code value}, a string: an election's "T2 line 632", "ITA s. 84(2)(a)", or a form line code paired with a
 * {@code Form} component named by {@link #form()}).
 */
@Documented
@Retention(RUNTIME)
@Target({FIELD, METHOD, RECORD_COMPONENT})
public @interface NamedBy {

    /** The string component that names the form line or statute. */
    String value();

    /** Optional {@link Form} component beside {@link #value()} when the form and line are separate fields. */
    String form() default "";
}
