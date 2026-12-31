package com.jagsits.financial.common.specification.property;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A {@link Property}'s parameter, drawn for each try from the arbitrary its class's {@link Provide} method of this name
 * gives; with no name, a boolean either way or any of an enum's constants.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.PARAMETER)
public @interface ForAll {

    String value() default "";
}
