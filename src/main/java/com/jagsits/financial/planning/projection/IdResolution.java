package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Identifiable;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.id.UnresolvedId;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.insurance.LifeInsurancePolicy;
import com.jagsits.financial.planning.trust.SharesAllocation;
import com.jagsits.financial.planning.trust.Trust;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.NullUnmarked;

/**
 * Gives each id that may name more than one kind of thing (a policy's owner, a shareholder, a trust's beneficiary) the kind
 * it names in the plan. JSON can't say which (it reads them as {@link UnresolvedId}), so this runs before validation;
 * one that names nothing in the plan stays unresolved, and validation reports it. Runs on unvalidated input, so it
 * tolerates missing lists, items and ids.
 */
@NullUnmarked
final class IdResolution {

    private IdResolution() {}

    static ProjectionRequest resolve(ProjectionRequest request) {
        return request.withLifeInsurance(map(request.getLifeInsurance(), policy -> resolve(request, policy)))
                .withCorporations(map(request.getCorporations(), corporation -> resolve(request, corporation)))
                .withTrusts(map(request.getTrusts(), trust -> resolve(request, trust)));
    }

    private static Trust resolve(ProjectionRequest request, Trust trust) {
        var resolved = trust.withBeneficiaries(map(
                trust.getBeneficiaries(),
                beneficiary -> beneficiary.withBeneficiaryId(party(request, beneficiary.getBeneficiaryId()))));
        return resolved.getAllocation() instanceof SharesAllocation allocation && allocation.shares() != null
                ? resolved.withAllocation(allocation.toBuilder()
                        .shares(map(
                                allocation.shares(),
                                share -> share.withBeneficiaryId(party(request, share.getBeneficiaryId()))))
                        .build())
                : resolved;
    }

    private static LifeInsurancePolicy resolve(ProjectionRequest request, LifeInsurancePolicy policy) {
        PartyId owner = party(request, policy.getOwnerId());
        PartyId beneficiary = party(request, policy.findBeneficiaryId().orElse(null));
        return policy.toBuilder().ownerId(owner).beneficiaryId(beneficiary).build();
    }

    private static Corporation resolve(ProjectionRequest request, Corporation corporation) {
        var resolved = corporation.withShareholders(map(
                corporation.getShareholders(), holder -> holder.withHolderId(party(request, holder.getHolderId()))));
        return corporation
                .findFreeze()
                .map(freeze -> resolved.withFreeze(freeze.withShareholders(map(
                        freeze.getShareholders(),
                        holder -> holder.withHolderId(party(request, holder.getHolderId()))))))
                .orElse(resolved);
    }

    private static PartyId party(ProjectionRequest request, PartyId id) {
        if (!(id instanceof UnresolvedId unresolved)) {
            return id;
        }
        return Optional.<PartyId>empty()
                .or(() -> find(request.getPeople(), PersonId.of(unresolved.value())))
                .or(() -> find(request.getCorporations(), CorporationId.of(unresolved.value())))
                .or(() -> find(request.getTrusts(), TrustId.of(unresolved.value())))
                .orElse(id);
    }

    private static <I extends @NonNull Object> Optional<I> find(Collection<? extends Identifiable<?>> items, I id) {
        return items == null
                ? Optional.empty()
                : items.stream()
                        .filter(Objects::nonNull)
                        .map(Identifiable::getId)
                        .filter(id::equals)
                        .findFirst()
                        .map(_ -> id);
    }

    private static <T> List<T> map(List<T> items, Function<T, T> resolve) {
        return items == null
                ? null
                : items.stream()
                        .map(item -> item == null ? null : resolve.apply(item))
                        .toList();
    }
}
