package com.jagsits.financial.personal.tosi;

import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.UnresolvedId;
import com.jagsits.financial.common.validation.ValidatingNormalizer;
import jakarta.validation.Validator;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Each holder of a holding's shareholdings named as the corporation of the request it is, else as an individual (the
 * request has no trusts): "excluded shares" (b) reads the individual's own shares among them.
 */
class DefaultTosiNormalizer extends ValidatingNormalizer<TosiRequest> implements TosiNormalizer {

    DefaultTosiNormalizer(Validator validator) {
        super(validator);
    }

    @Override
    @SuppressWarnings("ConstantValue")
    protected TosiRequest complete(TosiRequest request) {
        Set<String> corporations = request.getCorporations() == null
                ? Set.of()
                : request.getCorporations().stream()
                        .filter(c -> c != null && c.getId() != null)
                        .map(c -> c.getId().value())
                        .collect(Collectors.toSet());
        var completed = (request.getIndividual() == null
                        ? request
                        : request.withIndividual(resolved(request.getIndividual(), corporations)))
                .withSpouse(
                        request.findSpouse().map(s -> resolved(s, corporations)).orElse(null))
                .withDeceasedSpouse(request.findDeceasedSpouse()
                        .map(d -> resolved(d, corporations))
                        .orElse(null));
        if (request.getOtherSpouses() != null) {
            completed = completed.withOtherSpouses(request.getOtherSpouses().stream()
                    .map(s -> s == null ? null : resolved(s, corporations))
                    .toList());
        }
        if (request.getDividends() != null) {
            completed = completed.withDividends(request.getDividends().stream()
                    .map(d -> d == null
                            ? null
                            : d.withInheritedFrom(d.findInheritedFrom()
                                    .map(from -> resolved(from, corporations))
                                    .orElse(null)))
                    .toList());
        }
        return completed;
    }

    @SuppressWarnings("ConstantValue")
    private static TosiRequest.Individual resolved(TosiRequest.Individual individual, Set<String> corporations) {
        if (individual.getHoldings() == null) {
            return individual;
        }
        return individual.withHoldings(individual.getHoldings().stream()
                .map(h -> h == null
                        ? null
                        : h.withShareholdings(h.findShareholdings()
                                .map(held -> resolved(held, corporations))
                                .orElse(null)))
                .toList());
    }

    @SuppressWarnings("ConstantValue")
    private static Shareholdings resolved(Shareholdings held, Set<String> corporations) {
        if (held.getShareholders() == null) {
            return held;
        }
        return held.withShareholders(held.getShareholders().stream()
                .map(h -> h == null || h.getHolderId() == null
                        ? h
                        : h.withHolderId(resolved(h.getHolderId(), corporations)))
                .toList());
    }

    private static PartyId resolved(PartyId id, Set<String> corporations) {
        if (!(id instanceof UnresolvedId unresolved)) {
            return id;
        }
        return corporations.contains(unresolved.value())
                ? CorporationId.of(unresolved.value())
                : PersonId.of(unresolved.value());
    }
}
