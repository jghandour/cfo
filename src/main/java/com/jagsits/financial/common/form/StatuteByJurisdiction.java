package com.jagsits.financial.common.form;

import static java.lang.annotation.ElementType.*;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * An official amount each jurisdiction's own statute defines, which each jurisdiction's rules name with its
 * {@link Statute}: each implementation of {@code by} on its {@code method}, or each constant of {@code by} when it's an
 * enum (a LIF's jurisdiction). Shared code so names no jurisdiction's statute.
 */
@Documented
@Retention(RUNTIME)
@Target({FIELD, METHOD, RECORD_COMPONENT})
public @interface StatuteByJurisdiction {

    Class<?> by();

    /** The method of {@code by} that works the amount out; empty for an enum. */
    String method() default "";
}
