package com.jagsits.financial.common.form;

import static java.lang.annotation.ElementType.*;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Documented;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * The statute or regulation that defines an official amount no form shows (a balance CRA keeps, an instalment, a
 * benefit's rate), or one a form shows that the rule behind it is worth naming. An amount each jurisdiction's statute
 * defines names none here: {@link StatuteByJurisdiction}.
 */
@Documented
@Retention(RUNTIME)
@Target({FIELD, METHOD, RECORD_COMPONENT})
@Repeatable(Statute.List.class)
public @interface Statute {

    Act act();

    /** As the act numbers it ("157(1)", "7.1(5)"); empty where the act as a whole is the source. */
    String section() default "";

    /** What the provision defines or sets ("Instalments", "Capital dividend account"); the same wherever it's named. */
    String name();

    @Documented
    @Retention(RUNTIME)
    @Target({FIELD, METHOD, RECORD_COMPONENT})
    @interface List {
        Statute[] value();
    }
}
