package com.jagsits.financial.common.form;

import static java.lang.annotation.ElementType.*;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * An amount each jurisdiction's own form has a line for, which each jurisdiction's rules name with its
 * {@link FormLine}: each implementation of {@code by} on its {@code method}. Shared code so names no jurisdiction's
 * form; the precision its jurisdictions' lines share is given here, so a request's amount is read at it
 * ({@link FormMoneyDeserializer}) with no jurisdiction's line looked up.
 */
@Documented
@Retention(RUNTIME)
@Target({FIELD, METHOD, RECORD_COMPONENT})
public @interface FormLineByJurisdiction {

    Class<?> by();

    /** The method of {@code by} that works the amount out. */
    String method();

    /** The {@link FormLine#precision()} of every jurisdiction's line for it, which each must agree with. */
    Precision precision();
}
