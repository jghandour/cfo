package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.*;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/**
 * From reference/registered/fhsa.json. The FHSA limits ($8,000 annual, $8,000 max carryforward, $40,000 lifetime) are
 * fixed in ITA s. 146.6 and s. 207.01(1) and are not indexed.
 */
@RequiredArgsConstructor
@SuppressWarnings("ClassCanBeRecord")
class DefaultFhsaRules implements FhsaRules {

    static final String FILE = "registered/fhsa.json";

    private final Year firstYear;
    private final ByYear<Money> annualLimits;
    private final Money maxCarryforward;
    private final Money lifetimeLimit;
    private final int minimumAge;
    private final int maxAge;
    private final int maxParticipationYears;
    private final Rate overContributionTaxPerMonthRate;
    private final TablesUsed tables;

    static DefaultFhsaRules of(Undated<Reference> read) {
        var reference = read.file();
        var rules = reference.getRules();
        var limits = new TreeMap<Year, Money>();
        reference.getAnnualLimit().forEach((key, limit) -> limits.put(Year.parse(key), limit));
        return new DefaultFhsaRules(
                limits.firstKey(),
                ByYear.of(limits),
                rules.getMaxCarryforward(),
                rules.getLifetimeLimit(),
                rules.getMinimumAge(),
                rules.getMaxAge(),
                rules.getMaxParticipationYears(),
                rules.getOverContributionTax().getPerMonthRate(),
                read.used());
    }

    @Override
    public Year firstYear() {
        return firstYear;
    }

    @Override
    public Money annualLimit(Year year) {
        if (year.isBefore(firstYear)) {
            return Money.ZERO;
        }
        return annualLimits.forYear(year);
    }

    @Override
    public Money maxCarryforward() {
        return maxCarryforward;
    }

    @Override
    public Money lifetimeLimit() {
        return lifetimeLimit;
    }

    @Override
    public int minimumAge() {
        return minimumAge;
    }

    @Override
    public int maxAge() {
        return maxAge;
    }

    @Override
    public int maxParticipationYears() {
        return maxParticipationYears;
    }

    @Override
    public Rate overContributionTaxPerMonthRate() {
        return overContributionTaxPerMonthRate;
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tables;
    }

    @Value
    @Builder
    static class Reference implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        Map<String, Money> annualLimit;
        Rules rules;
    }

    @Value
    @Builder
    static class Rules {
        Money maxCarryforward;
        Money lifetimeLimit;
        int minimumAge;
        int maxAge;
        int maxParticipationYears;
        OverContributionTax overContributionTax;
    }

    @Value
    @Builder
    static class OverContributionTax {
        Rate perMonthRate;
    }
}
