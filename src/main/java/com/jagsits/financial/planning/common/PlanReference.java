package com.jagsits.financial.planning.common;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.TYPE_USE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * An id that names a {@link Kind} of the plan's: one of its accounts, people, corporations, trusts or properties. A
 * null passes ({@code @NotNull} reports it). The model can't see the plan around it, so its validator, which reads the
 * plan's ids from the validation's payload, is the projection's ({@code planning.projection.validation}, registered in
 * {@code META-INF/services}).
 */
@Documented
@Constraint(validatedBy = {})
@Target({FIELD, TYPE_USE})
@Retention(RUNTIME)
public @interface PlanReference {

    Kind value();

    String message() default "is not in the plan";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /** What the id names, one of the plan's. */
    enum Kind {
        /** A person, taxpayer or dependant. */
        PERSON,
        TAXPAYER,
        OUTSIDE_PERSON,
        /** A person, taxpayer or dependant, or an outside person (a trustee). */
        PERSON_OR_OUTSIDE_PERSON,
        /** A taxpayer or a corporation (a policy's owner or beneficiary). */
        TAXPAYER_OR_CORPORATION,
        CORPORATION,
        TRUST,
        /** One of the household's accounts. */
        ACCOUNT,
        NON_REGISTERED_ACCOUNT,
        /** A household account, or an asset account of a corporation (what a budget transfer moves between). */
        TRANSFER_ACCOUNT,
        PROPERTY,
        BUSINESS
    }
}
