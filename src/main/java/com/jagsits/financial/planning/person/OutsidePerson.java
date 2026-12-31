package com.jagsits.financial.planning.person;

import com.jagsits.financial.common.Identifiable;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.PlanReference;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * Someone outside the plan a will names (an estate trustee, a gift-over beneficiary): no income, accounts or tax the plan
 * holds, only whom they're related to.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class OutsidePerson implements Identifiable<PersonId> {

    @NotNull
    @NotBlank
    PersonId id;

    /**
     * Whom they're related to by blood, marriage, common-law partnership or adoption (ITA s. 251(2)(a), (6)): the plan's
     * people or its other outside people, each pair read both ways, so named on either side. Left out, none but those
     * naming them.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "251(2)", name = "Related persons")
    @Builder.Default
    List<
                    @NotNull @NotBlank
                    @PlanReference(
                            value = PlanReference.Kind.PERSON_OR_OUTSIDE_PERSON,
                            message = "must be a person id or an outsidePeople id")
                    PersonId>
            relatedPersonIds = List.of();
}
