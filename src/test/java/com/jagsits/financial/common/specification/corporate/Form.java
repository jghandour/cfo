package com.jagsits.financial.common.specification.corporate;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** The form (the T2 or one of its schedules) whose lines a record's {@link Line} components hold. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface Form {
    public String value();
}
