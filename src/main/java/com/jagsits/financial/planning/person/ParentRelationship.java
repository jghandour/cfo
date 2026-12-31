package com.jagsits.financial.planning.person;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.PlanReference;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/** A dependant with no parent in the plan is every taxpayer's child. */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class ParentRelationship implements Relationship {

    @NotNull
    @NotBlank
    @PlanReference(value = PlanReference.Kind.TAXPAYER, message = "must be a taxpayer id")
    PersonId parentId;

    @NotNull
    @NotBlank
    PersonId childId;
}
