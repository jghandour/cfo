package com.jagsits.financial.common.specification.property;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** On an annotation of a {@link Property}'s: the {@link PropertyHook} its runs go through. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.ANNOTATION_TYPE)
public @interface AroundProperty {

    Class<? extends PropertyHook> value();
}
