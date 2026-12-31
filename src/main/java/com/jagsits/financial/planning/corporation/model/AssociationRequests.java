package com.jagsits.financial.planning.corporation.model;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.corporate.association.AssociationRequest;
import com.jagsits.financial.planning.event.LifeEvents;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** Maps the plan's corporate shareholdings, trusts, trustees and relationships into an {@link AssociationRequest}. */
final class AssociationRequests {

    private AssociationRequests() {}

    @Builder(toBuilder = true)
    record PeriodInput(LocalDate startDate, List<Shareholdings> corporations, Map<TrustId, List<PersonId>> trustees) {
        PeriodInput {
            corporations = List.copyOf(corporations);
            trustees = Maps.copyOf(trustees);
        }
    }

    @Builder(toBuilder = true)
    record Input(
            TaxYear year,

            @SharedMutable("transient internal request input read once by build")
            List<PersonId> individuals,

            @SharedMutable("transient internal request input read once by build")
            Set<CorporationId> existingIds,

            @SharedMutable("transient internal request input read once by build")
            List<Corporation> existing,

            @SharedMutable("transient internal request input read once by build")
            List<AssociationRequest.Trust> trusts,

            LifeEvents events,
            Function<PersonId, List<CorporationId>> managed,
            BiPredicate<PersonId, PersonId> related,
            BiPredicate<PersonId, PersonId> areSpouses,

            @SharedMutable("transient internal request input read once by build")
            List<PeriodInput> periods) {
        Input {
            requireNonNull(year);
            requireNonNull(individuals);
            requireNonNull(existingIds);
            requireNonNull(existing);
            requireNonNull(trusts);
            requireNonNull(events);
            requireNonNull(managed);
            requireNonNull(related);
            requireNonNull(areSpouses);
            requireNonNull(periods);
        }
    }

    static AssociationRequest build(Input input) {
        var year = input.year();
        var individuals = input.individuals();
        var existingIds = input.existingIds();
        var existing = input.existing();
        var trusts = input.trusts();
        var events = input.events();
        var managed = input.managed();
        var related = input.related();
        var areSpouses = input.areSpouses();
        var periods = input.periods();
        var request = AssociationRequest.builder().year(Year.from(year.end())).trusts(trusts);
        if (!year.isACalendarYear()) {
            request.taxYearStart(year.start()).taxYearEnd(year.end());
        }
        var individualSet = Set.copyOf(individuals);
        var builtIndividuals = individuals.stream()
                .map(person -> AssociationRequest.Individual.builder()
                        .id(person)
                        .birthDate(events.findBirthDate(person).orElse(null))
                        .parentIds(events.parentsOf(person).stream()
                                .filter(individualSet::contains)
                                .toList())
                        .independentlyManagedCorporationIds(managed.apply(person).stream()
                                .filter(existingIds::contains)
                                .toList())
                        .build())
                .toList();
        var builtCorporations = existing.stream()
                .map(c -> AssociationRequest.Corporation.builder()
                        .id(c.getId())
                        .name(c.getName())
                        .build())
                .toList();
        var relatedIndividuals = new ArrayList<AssociationRequest.RelatedIndividuals>();
        var spouses = new ArrayList<AssociationRequest.Spouses>();
        for (int i = 0; i < individuals.size(); i++) {
            for (int j = i + 1; j < individuals.size(); j++) {
                if (related.test(individuals.get(i), individuals.get(j))) {
                    relatedIndividuals.add(AssociationRequest.RelatedIndividuals.builder()
                            .personIds(List.of(individuals.get(i), individuals.get(j)))
                            .build());
                }
                if (areSpouses.test(individuals.get(i), individuals.get(j))) {
                    spouses.add(AssociationRequest.Spouses.builder()
                            .personIds(List.of(individuals.get(i), individuals.get(j)))
                            .build());
                }
            }
        }
        var relationships = AssociationRequest.Period.builder()
                .relatedIndividuals(relatedIndividuals)
                .spouses(spouses)
                .build();
        var builtPeriods = new ArrayList<AssociationRequest.Period>(periods.size());
        for (var period : periods) {
            var periodTrustees = new ArrayList<AssociationRequest.Trustees>();
            period.trustees().forEach((trust, acting) -> {
                if (!acting.isEmpty()) {
                    periodTrustees.add(AssociationRequest.Trustees.builder()
                            .trustId(trust)
                            .trusteeIds(List.copyOf(acting))
                            .build());
                }
            });
            builtPeriods.add(relationships.toBuilder()
                    .startDate(period.startDate())
                    .corporations(period.corporations())
                    .trustees(periodTrustees)
                    .build());
        }
        return request.individuals(builtIndividuals)
                .corporations(builtCorporations)
                .periods(builtPeriods)
                .build();
    }

    static AssociationRequest.Trust estate(
            TrustId id, List<AssociationRequest.Trust.Beneficiary> beneficiaries, @Nullable PersonId aroseOnDeathOf) {
        var builder = AssociationRequest.Trust.builder().id(id).beneficiaries(beneficiaries);
        if (aroseOnDeathOf != null) {
            builder.aroseOnDeathOf(aroseOnDeathOf);
        }
        return builder.build();
    }

    static AssociationRequest.Trust.Beneficiary fixedBeneficiary(PersonId heir) {
        return AssociationRequest.Trust.Beneficiary.builder()
                .id(heir)
                .discretionary(false)
                .build();
    }
}
