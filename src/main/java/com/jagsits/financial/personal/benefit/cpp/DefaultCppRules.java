package com.jagsits.financial.personal.benefit.cpp;

import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class DefaultCppRules implements CppRules {

    private final CppPensionTables pension;

    @Override
    public int earliestAge() {
        return pension.getEarliestAge();
    }

    @Override
    public int standardAge() {
        return pension.getStandardAge();
    }

    @Override
    public int latestAge() {
        return pension.getLatestAge();
    }

    @Override
    public int sharingAge() {
        return pension.getAssignment().getNonContributorAge();
    }

    @Override
    public YearMonth postRetirementDisabilityBenefitFrom() {
        return pension.getDisability().getPostRetirementBenefitYear().atMonth(1).plusMonths(1);
    }

    @Override
    public YearMonth firstPaymentAt(LocalDate birthDate, int age) {
        return YearMonth.from(birthDate.plusYears(age)).plusMonths(1);
    }

    @Override
    public Year modelledFrom() {
        var ratios = pension.getPensionIndexRatios();
        Year latestMissing = ratios.firstKey().minusYears(1);
        for (Year year = ratios.firstKey(); year.isBefore(ratios.lastKey()); year = year.plusYears(1)) {
            if (!ratios.containsKey(year)) {
                latestMissing = year;
            }
        }
        return latestMissing;
    }

    @Override
    public YearMonth sharingCircumstancesFrom(YearMonth firstPayment, CppCalculator.AssignmentSpouse spouse) {
        YearMonth spouseFrom = switch (spouse) {
            case CppCalculator.ContributingSpouse contributor -> contributor.getFirstPayment();
            case CppCalculator.NonContributingSpouse other ->
                YearMonth.from(other.getBirthDate().plusYears(sharingAge())).plusMonths(1);
        };
        return spouseFrom.isAfter(firstPayment) ? spouseFrom : firstPayment;
    }
}
