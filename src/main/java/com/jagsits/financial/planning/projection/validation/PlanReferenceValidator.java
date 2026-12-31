package com.jagsits.financial.planning.projection.validation;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.Id;
import com.jagsits.financial.planning.common.PlanReference;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import org.jspecify.annotations.Nullable;

/**
 * {@link PlanReference}'s validator: the id is one of the plan's of its kind, as the validation's payload has them
 * ({@link PlanIds#of(ConstraintValidatorContext)}). Registered in {@code META-INF/services}, as the model that carries
 * the annotation can't name it.
 */
public final class PlanReferenceValidator implements ConstraintValidator<PlanReference, Id> {

    private PlanReference.@Nullable Kind kind;

    @Override
    public void initialize(PlanReference reference) {
        kind = reference.value();
    }

    @Override
    public boolean isValid(@Nullable Id id, ConstraintValidatorContext context) {
        return id == null || named(PlanIds.of(context), id);
    }

    private boolean named(PlanIds ids, Id id) {
        return switch (requireNonNull(kind)) {
            case PERSON -> ids.people().contains(id);
            case TAXPAYER -> ids.taxpayers().contains(id);
            case OUTSIDE_PERSON -> ids.outsidePeople().contains(id);
            case PERSON_OR_OUTSIDE_PERSON ->
                ids.people().contains(id) || ids.outsidePeople().contains(id);
            case TAXPAYER_OR_CORPORATION ->
                ids.taxpayers().contains(id) || ids.corporations().contains(id);
            case CORPORATION -> ids.corporations().contains(id);
            case TRUST -> ids.trusts().contains(id);
            case ACCOUNT -> ids.accounts().contains(id);
            case TRANSFER_ACCOUNT -> ids.transferAccounts().contains(id);
            case NON_REGISTERED_ACCOUNT -> ids.nonRegisteredAccounts().contains(id);
            case PROPERTY -> ids.properties().contains(id);
            case BUSINESS -> ids.businesses().contains(id);
        };
    }
}
