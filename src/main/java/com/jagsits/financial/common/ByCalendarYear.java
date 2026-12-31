package com.jagsits.financial.common;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.RECORD_COMPONENT;
import static java.lang.annotation.RetentionPolicy.CLASS;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * State kept by {@code java.time.Year} among taxation-year state because it is a calendar year's in itself, not a
 * taxation year's: a payroll's year (the T4's and the remittances', whatever the employer's year end). A taxation
 * year's state is keyed by {@link TaxYear} (docs/code.md, Money and dates; {@code TimeKeyRulesTest}).
 */
@Documented
@Retention(CLASS)
@Target({FIELD, RECORD_COMPONENT})
public @interface ByCalendarYear {

    /** What makes it a calendar year's. */
    String value();
}
