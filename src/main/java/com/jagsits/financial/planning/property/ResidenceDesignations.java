package com.jagsits.financial.planning.property;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.PropertyId;
import java.time.LocalDate;
import java.time.Year;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;

/**
 * The spousal pair's principal residence designation ledger across the plan's timeline: years already spent on earlier
 * dispositions (ITA s. 54 "principal residence" (c)(ii)(B)) and s. 40(4) spousal rollover history after a s. 70(6)
 * transfer at a death.
 */
public final class ResidenceDesignations {

    private final Set<Year> spentYears = new HashSet<>();
    private final Map<PropertyId, RolledOverHistory> rolledOver = new HashMap<>();

    public ResidenceDesignations(Collection<Year> openingYearsDesignated) {
        spentYears.addAll(openingYearsDesignated);
    }

    public Set<Year> spentYears() {
        return Collections.unmodifiableSet(spentYears);
    }

    public void recordDesignated(Collection<Year> years) {
        spentYears.addAll(years);
    }

    public void recordRollover(PropertyId propertyId, LocalDate acquisitionDate, Collection<Year> deemedYears) {
        rolledOver.put(
                propertyId,
                RolledOverHistory.builder()
                        .acquisitionDate(acquisitionDate)
                        .deemedPrincipalResidenceYears(Set.copyOf(deemedYears))
                        .build());
    }

    public Optional<RolledOverHistory> findRolledOver(PropertyId propertyId) {
        return Optional.ofNullable(rolledOver.get(propertyId));
    }

    @Builder(toBuilder = true)
    public record RolledOverHistory(LocalDate acquisitionDate, Set<Year> deemedPrincipalResidenceYears) {
        public RolledOverHistory {
            requireNonNull(acquisitionDate);
            deemedPrincipalResidenceYears = Set.copyOf(deemedPrincipalResidenceYears);
        }
    }
}
