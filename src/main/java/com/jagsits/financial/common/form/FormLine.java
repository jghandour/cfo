package com.jagsits.financial.common.form;

import static java.lang.annotation.ElementType.*;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Documented;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * The form and line an amount goes on (in a result) or comes from (in a request). On a type that more than one form
 * uses (a jurisdiction's credit amounts), each form's line is given and {@link OnForm} on the component holding it says
 * which applies.
 */
@Documented
@Retention(RUNTIME)
@Target({FIELD, METHOD, RECORD_COMPONENT})
@Repeatable(FormLine.List.class)
public @interface FormLine {

    Form form();

    /** As the form numbers it: CRA's five-digit code where it has one, else its line or box ("8", "Part 5 line 11"). */
    String line();

    /** As the form words it, shortened where it runs on; the same wherever the line is named. */
    String name();

    /**
     * How the form has its filer write the line ({@link Precision}; a line unlike the rest of its form, its source cited
     * beside it). Only money has one: a count's line (pay periods, months) leaves it out.
     */
    Precision precision() default Precision.CENTS;

    @Documented
    @Retention(RUNTIME)
    @Target({FIELD, METHOD, RECORD_COMPONENT})
    @interface List {
        FormLine[] value();
    }
}
