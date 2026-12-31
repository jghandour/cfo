package com.jagsits.financial.planning.corporation.model;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.corporate.association.AssociationRequest;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;

/**
 * What each will names for the estate (Associations' estates): its trustees (ITA s. 104(1)), who act too for the
 * trusts the testator was the last trustee of where the province's law has them do so, and its gift over's
 * beneficiaries (s. 256(1.2)(f)(iii)); and whom those outside the plan are related to (s. 251(2)(a)): the plan's
 * people or each other.
 *
 * @param byTestator     each will by the one who made it; none for a will that names neither
 * @param outsideRelated each person outside the plan, by those they're named as related to
 */
@Builder(toBuilder = true)
public record EstateWills(Map<PersonId, Will> byTestator, Map<PersonId, Set<PersonId>> outsideRelated) {

    public static final EstateWills NONE =
            EstateWills.builder().byTestator(Map.of()).outsideRelated(Map.of()).build();

    public EstateWills {
        byTestator = Map.copyOf(byTestator);
        outsideRelated = Map.copyOf(outsideRelated);
    }

    /**
     * A will's estate trustees and its gift over's beneficiaries, their interests fixed by it ((iii)).
     *
     * @param newTrusteeIds      the estate trustees appointed in place of the last of its trustees to die
     * @param representativesAct whether the province's trustee law at the testator's death gives their estate
     *                           trustees the powers of a trust, an estate among them, the testator was the sole or
     *                           last surviving trustee of, until new trustees are appointed (ProvincialTrustees)
     */
    @Builder(toBuilder = true)
    public record Will(
            List<PersonId> trusteeIds,
            List<PersonId> newTrusteeIds,
            List<AssociationRequest.Trust.Beneficiary> giftOver,
            boolean representativesAct) {
        public Will {
            trusteeIds = List.copyOf(trusteeIds);
            newTrusteeIds = List.copyOf(newTrusteeIds);
            giftOver = List.copyOf(giftOver);
        }

        public static WillBuilder builder() {
            return new WillBuilder().newTrusteeIds(List.of());
        }
    }

    Optional<Will> of(PersonId testator) {
        return Optional.ofNullable(byTestator.get(testator));
    }

    /** Whether one of them is outside the plan and named as related to the other, on either side. */
    boolean relatedOutside(PersonId a, PersonId b) {
        return outsideRelated.getOrDefault(a, Set.of()).contains(b)
                || outsideRelated.getOrDefault(b, Set.of()).contains(a);
    }
}
