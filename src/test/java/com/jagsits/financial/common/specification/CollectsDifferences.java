package com.jagsits.financial.common.specification;

import com.jagsits.financial.common.specification.property.AroundProperty;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A model comparison whose run collects every difference instead of stopping at the first ({@link Differences}): a
 * differing try is recorded and passes, and the property fails once at its end with the differences grouped by cause.
 * Nothing is shrunk: the report's smallest cases stand in for it.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@AroundProperty(Differences.Collecting.class)
public @interface CollectsDifferences {}
