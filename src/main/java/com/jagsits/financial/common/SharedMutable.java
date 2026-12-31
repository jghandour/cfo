package com.jagsits.financial.common;

import static java.lang.annotation.ElementType.RECORD_COMPONENT;
import static java.lang.annotation.RetentionPolicy.CLASS;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * A collection or map component on a non-public internal record that intentionally skips defensive copying in the
 * compact constructor—either because it holds shared mutable state (such as a simulation's live book or a cache map)
 * or because it is a transient read-once internal parameter record. Public and protected records and API types never
 * carry this annotation ({@code ConventionRulesTest}).
 */
@Documented
@Retention(CLASS)
@Target(RECORD_COMPONENT)
public @interface SharedMutable {

    /** Why the collection or map is kept as shared mutable state. */
    String value();
}
