package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.trust.EqualAllocation;
import com.jagsits.financial.planning.trust.KeepAllocation;
import com.jagsits.financial.planning.trust.SharesAllocation;
import com.jagsits.financial.planning.trust.Trust;
import com.jagsits.financial.planning.trust.TrustAllocation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * How a discretionary family trust allocates its income each year: equal among adult beneficiaries, kept in the trust,
 * or all to one taxpayer beneficiary (TOSI-free ones offered first), then all to one corporate income beneficiary.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class TrustAllocationChoice implements DecisionVariable {

    @NotNull
    @NotBlank
    TrustId trustId;

    @NotEmpty
    @Builder.Default
    List<@Valid @NotNull TrustAllocation> allocations = List.of();

    @Override
    public int size() {
        return allocations.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var allocation = allocations.get(choice - 1);
        var plan = variant.plan();
        return variant.toBuilder()
                .plan(plan.withTrusts(plan.getTrusts().stream()
                        .map(t -> t.getId().equals(trustId) ? t.withAllocation(allocation) : t)
                        .toList()))
                .build();
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withAllocations(choice == 0 ? List.of() : List.of(allocations.get(choice - 1)));
    }

    static List<Offer> offers(PlanCalendar calendar) {
        var plan = calendar.normalized();
        var offers = new ArrayList<Offer>();
        for (var trust : plan.getTrusts()) {
            offer(trust, plan).ifPresent(offers::add);
        }
        return offers;
    }

    static Optional<Offer> offer(Trust trust, ProjectionRequest plan) {
        if (trust.getTrustType() != Trust.TrustType.INTER_VIVOS_TRUST) {
            return Optional.empty();
        }
        var own = trust.getAllocation();
        var offered = new ArrayList<TrustAllocation>();
        offered.add(EqualAllocation.builder().build());
        offered.add(KeepAllocation.builder().build());
        var corporations = trustCorporations(trust, plan);
        var incomeTaxpayers = trust.getBeneficiaries().stream()
                .filter(Trust.Beneficiary::isIncome)
                .flatMap(b -> b.getBeneficiaryId().findPerson().stream())
                .filter(id -> plan.findTaxpayer(id).isPresent())
                .distinct()
                .toList();
        var tosiFree = new ArrayList<PersonId>();
        var others = new ArrayList<PersonId>();
        for (var personId : incomeTaxpayers) {
            if (isTosiFree(personId, corporations)) {
                tosiFree.add(personId);
            } else {
                others.add(personId);
            }
        }
        for (var personId : tosiFree) {
            offered.add(allTo(personId));
        }
        for (var personId : others) {
            offered.add(allTo(personId));
        }
        trust.getBeneficiaries().stream()
                .filter(Trust.Beneficiary::isIncome)
                .flatMap(b -> b.getBeneficiaryId().findCorporation().stream())
                .distinct()
                .forEach(corporationId -> offered.add(allTo(corporationId)));
        offered.removeIf(own::equals);
        if (offered.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(Offer.builder()
                .values(TrustAllocationChoice.builder()
                        .trustId(trust.getId())
                        .allocations(offered)
                        .build())
                .own(TrustAllocationChoice.builder()
                        .trustId(trust.getId())
                        .allocations(List.of(own))
                        .build())
                .build());
    }

    private static TrustAllocation allTo(PartyId beneficiaryId) {
        return SharesAllocation.builder()
                .shares(List.of(SharesAllocation.Share.builder()
                        .beneficiaryId(beneficiaryId)
                        .share(Rate.ONE)
                        .build()))
                .build();
    }

    private static List<Corporation> trustCorporations(Trust trust, ProjectionRequest plan) {
        return plan.getCorporations().stream()
                .filter(c ->
                        c.getShareholders().stream().anyMatch(s -> trust.getId().equals(s.getHolderId()))
                                || c.findFreeze()
                                        .map(f -> f.getShareholders().stream()
                                                .anyMatch(s -> trust.getId().equals(s.getHolderId())))
                                        .orElse(false))
                .toList();
    }

    private static boolean isTosiFree(PersonId personId, List<Corporation> corporations) {
        return corporations.stream()
                .flatMap(c -> c.getShareholders().stream())
                .anyMatch(s -> personId.equals(s.getHolderId()) && (s.isActiveInBusiness() || s.isTosiExcluded()));
    }
}
