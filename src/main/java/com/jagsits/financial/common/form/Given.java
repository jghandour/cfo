package com.jagsits.financial.common.form;

import static java.lang.annotation.ElementType.*;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * A figure the request gives that no form or statute defines: a balance from the household's own records, an
 * assumption (a rate of return, inflation), a share or a limit the planner chooses.
 */
@Documented
@Retention(RUNTIME)
@Target({FIELD, METHOD, RECORD_COMPONENT})
public @interface Given {}
