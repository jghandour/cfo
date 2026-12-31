package com.jagsits.financial.corporate.association;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.id.UnresolvedId;
import com.jagsits.financial.common.validation.ValidatingNormalizer;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Year;
import java.util.HashSet;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The year, this one when left out; each holder named as the individual, the corporation or the trust of the request it
 * is, each beneficiary and trustee as the individual or the trust.
 */
class DefaultAssociationNormalizer extends ValidatingNormalizer<AssociationRequest> implements AssociationNormalizer {

    private final Clock clock;

    DefaultAssociationNormalizer(Validator validator, Clock clock) {
        super(validator);
        this.clock = clock;
    }

    @Override
    @SuppressWarnings("ConstantValue")
    protected AssociationRequest complete(AssociationRequest request) {
        var completed = request.findYear().isPresent()
                        || request.findTaxYearStart().isPresent()
                        || request.findTaxYearEnd().isPresent()
                ? request
                : request.withYear(Year.now(clock));
        if (completed.getPeriods() == null) {
            return completed;
        }
        var individuals = new HashSet<String>();
        if (completed.getIndividuals() != null) {
            completed.getIndividuals().stream()
                    .filter(i -> i != null && i.getId() != null)
                    .forEach(i -> individuals.add(i.getId().value()));
        }
        var corporations = new HashSet<String>();
        if (completed.getCorporations() != null) {
            completed.getCorporations().stream()
                    .filter(c -> c != null && c.getId() != null)
                    .forEach(c -> corporations.add(c.getId().value()));
        }
        var trusts = new HashSet<String>();
        if (completed.getTrusts() != null) {
            completed.getTrusts().stream()
                    .filter(t -> t != null && t.getId() != null)
                    .forEach(t -> trusts.add(t.getId().value()));
        }
        var ids = Ids.builder()
                .individuals(individuals)
                .corporations(corporations)
                .trusts(trusts)
                .build();
        var resolvedTrusts = completed.getTrusts() == null
                ? completed
                : completed.withTrusts(completed.getTrusts().stream()
                        .map(trust -> resolved(trust, ids))
                        .toList());
        return resolvedTrusts.withPeriods(completed.getPeriods().stream()
                .map(period -> resolved(period, ids))
                .toList());
    }

    @SuppressWarnings("ConstantValue")
    private static AssociationRequest.@Nullable Trust resolved(AssociationRequest.@Nullable Trust trust, Ids ids) {
        if (trust == null) {
            return null;
        }
        return trust.getBeneficiaries() == null
                ? trust
                : trust.withBeneficiaries(trust.getBeneficiaries().stream()
                        .map(b -> b == null || b.getId() == null ? b : b.withId(resolved(b.getId(), ids)))
                        .toList());
    }

    @Builder(toBuilder = true)
    private record Ids(Set<String> individuals, Set<String> corporations, Set<String> trusts) {

        Ids {
            individuals = Set.copyOf(individuals);
            corporations = Set.copyOf(corporations);
            trusts = Set.copyOf(trusts);
        }
    }

    @SuppressWarnings("ConstantValue")
    private static AssociationRequest.@Nullable Period resolved(AssociationRequest.@Nullable Period period, Ids ids) {
        if (period == null) {
            return null;
        }
        var withTrustees = period.getTrustees() == null
                ? period
                : period.withTrustees(period.getTrustees().stream()
                        .map(t -> t == null || t.getTrusteeIds() == null
                                ? t
                                : t.withTrusteeIds(t.getTrusteeIds().stream()
                                        .map(id -> id == null ? null : resolved(id, ids))
                                        .toList()))
                        .toList());
        return period.getCorporations() == null
                ? withTrustees
                : withTrustees.withCorporations(period.getCorporations().stream()
                        .map(held -> held == null || held.getShareholders() == null
                                ? held
                                : held.withShareholders(held.getShareholders().stream()
                                        .map(h -> h == null || h.getHolderId() == null
                                                ? h
                                                : h.withHolderId(resolved(h.getHolderId(), ids)))
                                        .toList()))
                        .toList());
    }

    /** Left unresolved when it names none, or more than one, for validation to report. */
    private static PartyId resolved(PartyId id, Ids ids) {
        if (!(id instanceof UnresolvedId unresolved)) {
            return id;
        }
        String value = unresolved.value();
        boolean individual = ids.individuals().contains(value);
        boolean corporation = ids.corporations().contains(value);
        boolean trust = ids.trusts().contains(value);
        if ((individual ? 1 : 0) + (corporation ? 1 : 0) + (trust ? 1 : 0) != 1) {
            return id;
        }
        if (trust) {
            return TrustId.of(value);
        }
        return individual ? PersonId.of(value) : CorporationId.of(value);
    }
}
