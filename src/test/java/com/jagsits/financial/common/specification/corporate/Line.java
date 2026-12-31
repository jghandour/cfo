package com.jagsits.financial.common.specification.corporate;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The line (or lettered amount) of its record's {@link Form} a component holds; the comparison names it
 * {@code <form>.<line>}, as the engine's {@code @FormLine} does.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.RECORD_COMPONENT)
public @interface Line {
    public String value();
}
