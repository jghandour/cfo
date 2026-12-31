package com.jagsits.financial.common.specification.property;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * A test run once for each of many cases: each {@link ForAll} parameter drawn anew for every try
 * ({@link PropertyRunner}), the property failing at the first try that does, with that try's case shrunk and the run's
 * seed.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@Test
@ExtendWith(PropertyRunner.class)
public @interface Property {

    /** {@link #tries} left to the build: {@code -Dspecification.cases}, a hundred without it. */
    int TRIES_NOT_SET = 0;

    /** How many cases are drawn. */
    int tries() default TRIES_NOT_SET;

    /** The seed of a run to draw again, as its failure reported it; a random one where blank. */
    String seed() default "";

    /** Whether numbers are drawn from their ranges' edge cases now and then. */
    boolean edgeCases() default true;

    /** The most tries drawn for each one checked, the rest discarded by an {@link Assume}, before the run fails. */
    int maxDiscardRatio() default 5;
}
