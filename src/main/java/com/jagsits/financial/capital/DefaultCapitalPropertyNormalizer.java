package com.jagsits.financial.capital;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.validation.ValidatingNormalizer;
import jakarta.validation.Validator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Names each owner, controller and majority-interest beneficiary as the person, corporation or trust of the request it
 * is, before validation.
 */
class DefaultCapitalPropertyNormalizer extends ValidatingNormalizer<CapitalPropertyRequest>
        implements CapitalPropertyNormalizer {

    DefaultCapitalPropertyNormalizer(Validator validator) {
        super(validator);
    }

    @Override
    @SuppressWarnings("ConstantValue")
    protected CapitalPropertyRequest complete(CapitalPropertyRequest request) {
        if (request.getPeople() == null
                || request.getCorporations() == null
                || request.getAccounts() == null
                || request.getAffiliations() == null) {
            return request;
        }
        var people = new HashSet<PartyId>();
        request.getPeople().stream()
                .filter(Objects::nonNull)
                .map(CapitalPropertyRequest.Person::getId)
                .filter(Objects::nonNull)
                .forEach(people::add);
        var corporations = new HashSet<PartyId>();
        request.getCorporations().stream()
                .filter(Objects::nonNull)
                .map(CapitalPropertyRequest.Corporation::getId)
                .filter(Objects::nonNull)
                .forEach(corporations::add);
        var trusts = new HashSet<PartyId>();
        if (request.getTrusts() != null) {
            request.getTrusts().stream()
                    .filter(Objects::nonNull)
                    .map(CapitalPropertyRequest.Trust::getId)
                    .filter(Objects::nonNull)
                    .forEach(trusts::add);
        }
        var accounts = request.getAccounts().stream()
                .map(a -> a == null ? a : resolved(a, people, corporations, trusts))
                .toList();
        var affiliations = request.getAffiliations().stream()
                .map(y -> y == null || y.getCorporations() == null
                        ? y
                        : y.toBuilder()
                                .trusts(beneficiaries(y.getTrusts(), people, corporations, trusts))
                                .corporations(y.getCorporations().stream()
                                        .map(held -> held == null || held.getShareholders() == null
                                                ? held
                                                : held.toBuilder()
                                                        .shareholders(held.getShareholders().stream()
                                                                .map(h -> h == null || h.getHolderId() == null
                                                                        ? h
                                                                        : h.toBuilder()
                                                                                .holderId(resolve(
                                                                                        h.getHolderId(),
                                                                                        people,
                                                                                        corporations,
                                                                                        trusts))
                                                                                .build())
                                                                .toList())
                                                        .build())
                                        .toList())
                                .build())
                .toList();
        var windingUps = request.getWindingUps() == null
                ? List.<CapitalPropertyRequest.WindingUp>of()
                : request.getWindingUps().stream()
                        .map(w -> w == null
                                ? null
                                : w.toBuilder()
                                        .shareClasses(w.getShareClasses() == null ? List.of() : w.getShareClasses())
                                        .shareholders(
                                                w.getShareholders() == null
                                                        ? List.of()
                                                        : w.getShareholders().stream()
                                                                .map(h -> h == null || h.getHolderId() == null
                                                                        ? h
                                                                        : h.toBuilder()
                                                                                .holderId(resolve(
                                                                                        h.getHolderId(),
                                                                                        people,
                                                                                        corporations,
                                                                                        trusts))
                                                                                .build())
                                                                .toList())
                                        .notAtArmsLength(
                                                w.getNotAtArmsLength() == null
                                                        ? List.of()
                                                        : w.getNotAtArmsLength().stream()
                                                                .map(e -> e == null || e.getPersonIds() == null
                                                                        ? e
                                                                        : e.toBuilder()
                                                                                .personIds(resolveAll(
                                                                                        e.getPersonIds(),
                                                                                        people,
                                                                                        corporations,
                                                                                        trusts))
                                                                                .build())
                                                                .toList())
                                        .build())
                        .toList();
        var suspendedLosses = request.getSuspendedLosses() == null
                ? List.<CapitalPropertyRequest.SuspendedLoss>of()
                : request.getSuspendedLosses().stream()
                        .map(l -> l == null || l.getTransferorId() == null
                                ? l
                                : l.toBuilder()
                                        .transferorId(resolve(l.getTransferorId(), people, corporations, trusts))
                                        .build())
                        .toList();
        // An explicit null is none, as a list left out is.
        return request.toBuilder()
                .trusts(request.getTrusts() == null ? List.of() : request.getTrusts())
                .accounts(accounts)
                .affiliations(affiliations)
                .windingUps(windingUps)
                .suspendedLosses(suspendedLosses)
                .build();
    }

    /** An account with its owner and its takers named; an owner not given stays for validation to name. */
    @SuppressWarnings("ConstantValue")
    private static CapitalPropertyRequest.Account resolved(
            CapitalPropertyRequest.Account a, Set<PartyId> people, Set<PartyId> corporations, Set<PartyId> trusts) {
        var resolved = a.toBuilder()
                .acquiredAtDeathById(a.findAcquiredAtDeathById()
                        .map(taker -> resolve(taker, people, corporations, trusts))
                        .orElse(null))
                .acquiredAtLaterDeaths(a.getAcquiredAtLaterDeaths().stream()
                        .map(later -> later == null || later.getAcquiredById() == null
                                ? later
                                : later.toBuilder()
                                        .acquiredById(resolve(later.getAcquiredById(), people, corporations, trusts))
                                        .build())
                        .toList());
        if (a.getOwnerId() != null) {
            resolved.ownerId(resolve(a.getOwnerId(), people, corporations, trusts));
        }
        return resolved.build();
    }

    @SuppressWarnings({"ConstantValue", "NullableProblems"})
    private static List<CapitalPropertyRequest.TrustBeneficiaries> beneficiaries(
            List<CapitalPropertyRequest.TrustBeneficiaries> given,
            Set<PartyId> people,
            Set<PartyId> corporations,
            Set<PartyId> trusts) {
        if (given == null) {
            return List.of();
        }
        return given.stream()
                .map(t -> t == null
                                || t.getMajorityInterestBeneficiaryIds() == null
                                || t.getMajorityInterestGroups() == null
                                || t.getContributorIds() == null
                        ? t
                        : t.toBuilder()
                                .majorityInterestBeneficiaryIds(
                                        resolveAll(t.getMajorityInterestBeneficiaryIds(), people, corporations, trusts))
                                .majorityInterestGroups(t.getMajorityInterestGroups().stream()
                                        .map(g -> g == null || g.getBeneficiaryIds() == null
                                                ? g
                                                : g.toBuilder()
                                                        .beneficiaryIds(resolveAll(
                                                                g.getBeneficiaryIds(), people, corporations, trusts))
                                                        .build())
                                        .toList())
                                .contributorIds(resolveAll(t.getContributorIds(), people, corporations, trusts))
                                .build())
                .toList();
    }

    @SuppressWarnings({"ConstantValue", "NullableProblems"})
    private static List<PartyId> resolveAll(
            List<PartyId> ids, Set<PartyId> people, Set<PartyId> corporations, Set<PartyId> trusts) {
        return ids.stream()
                .map(id -> id == null ? null : resolve(id, people, corporations, trusts))
                .toList();
    }

    private static PartyId resolve(PartyId id, Set<PartyId> people, Set<PartyId> corporations, Set<PartyId> trusts) {
        if (id.resolved()) {
            return id;
        }
        String value = id.toString();
        PersonId person = PersonId.of(value);
        if (people.contains(person)) {
            return person;
        }
        CorporationId corporation = CorporationId.of(value);
        if (corporations.contains(corporation)) {
            return corporation;
        }
        TrustId trust = TrustId.of(value);
        return trusts.contains(trust) ? trust : id;
    }
}
