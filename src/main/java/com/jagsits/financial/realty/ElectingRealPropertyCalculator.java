package com.jagsits.financial.realty;

import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;

/**
 * The calculator the endpoint, the MCP tool and the projection use: chooses change-of-use elections, principal
 * residence designation years, and CCA claims left out of the request by {@link RealPropertyPolicy}, then calls
 * {@link DefaultRealPropertyCalculator} with the pure request.
 */
@RequiredArgsConstructor
final class ElectingRealPropertyCalculator implements RealPropertyCalculator {

    private final DefaultRealPropertyCalculator pure;
    private final RealPropertyRules rules;

    @Override
    public RealProperty calculate(RealPropertyRequest request) {
        var policy = request.getPolicy();
        var owner = request.getOwner();
        var elections = new ArrayList<ElectionMade>();

        // 1. Elect change-of-use elections left out (s. 45(2) / s. 45(3)).
        var afterChangeOfUse = new ArrayList<Property>(request.getProperties().size());
        for (var property : request.getProperties()) {
            var changeOfUse = property.findChangeOfUse().orElse(null);
            if (changeOfUse == null || changeOfUse.findElection().isPresent()) {
                afterChangeOfUse.add(property);
                continue;
            }
            boolean canElect = changeOfUse.isToIncome()
                    || (owner.getType() == OwnerType.INDIVIDUAL
                            && property.getType() == PropertyType.HOUSING_UNIT
                            && !changeOfUse.isCapitalCostAllowanceAllowedAfter1984());
            boolean chosen = policy.getChangeOfUse() == RealPropertyPolicy.ChangeOfUse.ELECTED && canElect;
            afterChangeOfUse.add(property.withChangeOfUse(changeOfUse.withElection(chosen)));
            elections.add(ElectionMade.builder()
                    .election(changeOfUse.isToIncome() ? "ITA s. 45(2)" : "ITA s. 45(3)")
                    .option(property.getId() + ":" + (chosen ? "ELECTED" : "NOT_ELECTED"))
                    .policy(policy.getChangeOfUse().name())
                    .build());
        }

        // 2. Elect principal residence designation years left out (T2091(IND) / T1255).
        var prePolicy = policy.getPrincipalResidenceDesignation();
        var usedYears = new HashSet<Integer>(request.getFamilyUnitYearsDesignated());
        for (var property : afterChangeOfUse) {
            property.findYearsDesignated().ifPresent(usedYears::addAll);
        }
        var candidates = request.findFamilyUnit().orElse(List.of());
        var chooser = new PrincipalResidenceChooser(owner, candidates, prePolicy, request.getYear());
        var updatedProperties = new ArrayList<Property>(afterChangeOfUse.size());

        for (var property : afterChangeOfUse) {
            var disposition = DefaultRealPropertyCalculator.effectiveDisposition(property);
            if (owner.getType() != OwnerType.INDIVIDUAL
                    || property.getType() != PropertyType.HOUSING_UNIT
                    || disposition == null
                    || property.effectiveIncomeUseShare().compareTo(Rate.ONE) == 0
                    || property.findYearsDesignated().isPresent()) {
                updatedProperties.add(property);
                continue;
            }
            var chosen = chooser.chooseYears(property, disposition, usedYears);
            usedYears.addAll(chosen);
            updatedProperties.add(property.withYearsDesignated(chosen));
            elections.add(ElectionMade.builder()
                    .election(disposition.getKind() == DispositionKind.DEATH ? "T1255" : "T2091(IND)")
                    .option(property.getId() + ":" + chosen)
                    .policy(prePolicy.name())
                    .build());
        }

        // 3. Elect CCA claims left out (Reg. 1100(1), (2), (3), (11)).
        var intermediateRequest = request.withProperties(updatedProperties).withFamilyUnit(null);
        var updatedClasses = chooseCcaClaims(intermediateRequest, policy.getCapitalCostAllowance(), elections);

        var pureRequest = intermediateRequest.withDepreciableClasses(updatedClasses);
        var result = pure.calculate(Elected.of(pureRequest, List.of()));
        return result.toBuilder().elections(elections).build();
    }

    private List<DepreciableClass> chooseCcaClaims(
            RealPropertyRequest request,
            RealPropertyPolicy.CapitalCostAllowance ccaPolicy,
            List<ElectionMade> elections) {
        boolean anyMissing = request.getDepreciableClasses().stream()
                .anyMatch(c -> c.findCapitalCostAllowanceClaimed().isEmpty());
        if (!anyMissing) {
            return request.getDepreciableClasses();
        }
        var analysis = pure.analyzeRentalsAndClasses(request);
        Money explicitClaimed = Money.ZERO;
        for (var cls : request.getDepreciableClasses()) {
            explicitClaimed =
                    explicitClaimed.plus(cls.findCapitalCostAllowanceClaimed().orElse(Money.ZERO));
        }
        Money remainingLimit = analysis.ccaRentalLimit() != null
                ? analysis.ccaRentalLimit().minus(explicitClaimed).atLeastZero()
                : null;

        var updated = new ArrayList<DepreciableClass>(analysis.classesPreCca().size());
        for (var pre : analysis.classesPreCca()) {
            var cls = pre.cls();
            if (cls.findCapitalCostAllowanceClaimed().isPresent()) {
                updated.add(cls);
                continue;
            }
            Money chosen;
            if (ccaPolicy == RealPropertyPolicy.CapitalCostAllowance.NOT_ELECTED) {
                chosen = Money.ZERO;
            } else if (remainingLimit != null) {
                chosen = pre.maximumCca().min(remainingLimit);
                remainingLimit = remainingLimit.minus(chosen);
            } else {
                chosen = pre.maximumCca();
            }
            updated.add(cls.withCapitalCostAllowanceClaimed(chosen));
            elections.add(ElectionMade.builder()
                    .election("Reg. 1100 CCA")
                    .option(cls.getId() + ":" + chosen)
                    .policy(ccaPolicy.name())
                    .build());
        }
        return updated;
    }

    @Override
    public boolean isFlippedHoldingPeriod(java.time.LocalDate acquisitionDate, java.time.LocalDate dispositionDate) {
        return pure.isFlippedHoldingPeriod(acquisitionDate, dispositionDate);
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return pure.tablesUsed(year);
    }

    @RequiredArgsConstructor
    private final class PrincipalResidenceChooser {
        private final Owner owner;
        private final List<ResidenceCandidate> candidates;
        private final RealPropertyPolicy.PrincipalResidenceDesignation policy;
        private final Year requestYear;

        List<Integer> chooseYears(Property property, Disposition disposition, Set<Integer> usedYears) {
            Money personalRawGain =
                    DefaultRealPropertyCalculator.personalRawGain(property, disposition, rules.getPersonalUseFloor());
            if (!personalRawGain.isGreaterThan(Money.ZERO)
                    || DefaultRealPropertyCalculator.isFlippedProperty(property, disposition, rules)) {
                return List.of();
            }
            var effectiveAcq = DefaultRealPropertyCalculator.effectiveAcquisitionDate(property);
            int yearsOwned = disposition.getDate().getYear() - effectiveAcq.getYear() + 1;
            boolean residentInAcqYear = owner.residentIn(effectiveAcq.getYear());
            int needed = residentInAcqYear ? Math.max(1, yearsOwned - 1) : yearsOwned;

            var allOpen = DefaultRealPropertyCalculator.eligibleDesignationYears(property, disposition).stream()
                    .filter(y -> !usedYears.contains(y))
                    .sorted()
                    .toList();
            var openResidentYears = allOpen.stream().filter(owner::residentIn).toList();
            var chosen = selectYears(property, openResidentYears, needed, personalRawGain, yearsOwned);
            if (chosen.isEmpty() && residentInAcqYear) {
                var openNonResidentYears =
                        allOpen.stream().filter(y -> !owner.residentIn(y)).toList();
                // Designating one non-resident year makes the property a principal residence at some time after
                // acquisition (s. 54), unlocking the +1 in s. 40(2)(b) B when resident in the acquisition year.
                chosen = selectYears(property, openNonResidentYears, 1, personalRawGain, yearsOwned);
            }
            return chosen;
        }

        private List<Integer> selectYears(
                Property property, List<Integer> openYears, int needed, Money personalRawGain, int yearsOwned) {
            if (openYears.isEmpty()) {
                return List.of();
            }
            if (policy == RealPropertyPolicy.PrincipalResidenceDesignation.PROPERTY_SOLD_FIRST
                    || candidates.isEmpty()) {
                return openYears.subList(0, Math.min(needed, openYears.size()));
            }

            var gainPerYear = personalRawGain.toWorking().dividedBy(yearsOwned);
            var solo = new ArrayList<Integer>();
            var wonOverlap = new ArrayList<Integer>();
            int yearValue = requestYear.getValue();
            for (int year : openYears) {
                boolean overlaps = false;
                boolean outbid = false;
                for (var candidate : candidates) {
                    if (candidate.getPropertyId().equals(property.getId())
                            || !candidate.getEligibleYears().contains(Year.of(year))) {
                        continue;
                    }
                    overlaps = true;
                    int candidateYears = Math.max(
                            1, yearValue - candidate.getAcquisitionDate().getYear() + 1);
                    var candidateGainPerYear =
                            candidate.getProjectedGain().toWorking().dividedBy(candidateYears);
                    if (candidateGainPerYear.compareTo(gainPerYear) > 0) {
                        outbid = true;
                        break;
                    }
                }
                if (!overlaps) {
                    solo.add(year);
                } else if (!outbid) {
                    wonOverlap.add(year);
                }
            }
            var chosen = new ArrayList<Integer>(needed);
            for (int year : solo) {
                if (chosen.size() >= needed) {
                    break;
                }
                chosen.add(year);
            }
            for (int year : wonOverlap) {
                if (chosen.size() >= needed) {
                    break;
                }
                chosen.add(year);
            }
            chosen.sort(Integer::compareTo);
            return List.copyOf(chosen);
        }
    }
}
