package com.jagsits.financial.estate;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.registered.RrspRules;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import java.time.Year;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class DefaultPropertyAtDeathRules implements PropertyAtDeathRules {

    private final EstateRules estateRules;
    private final TablesUsed estateTablesUsed;
    private final PersonalTaxRules personalTaxRules;
    private final RrspRules rrspRules;

    @Override
    public int rrspAgeLimit() {
        return rrspRules.latestConversionAge();
    }

    @Override
    public boolean supports(Year deathYear) {
        if (!hasStoredYear(deathYear)) {
            return false;
        }
        Year preceding = deathYear.minusYears(1);
        return estateRules.findFinancialDependency(preceding).isPresent() || hasStoredYear(preceding);
    }

    @Override
    public Money financialDependencyThreshold(Year deathYear, InflationIndex inflation, boolean infirm) {
        Year preceding = deathYear.minusYears(1);
        var stored = estateRules.findFinancialDependency(preceding);
        if (stored.isPresent()) {
            var entry = stored.get();
            return infirm ? entry.getBasicPersonalMax().plus(entry.getDisability()) : entry.getBasicPersonalMax();
        }
        Money base = personalTaxRules.basicPersonalAmountMax(preceding, inflation);
        return infirm ? base.plus(personalTaxRules.disabilityAmount(preceding, inflation)) : base;
    }

    @Override
    public Money personalUseFloor() {
        return estateRules.getPersonalUseFloor();
    }

    @Override
    public Money separateClassCost() {
        return estateRules.getSeparateClassCost();
    }

    @Override
    public Year principalResidencesFrom() {
        return estateRules.getPrincipalResidencesFrom();
    }

    @Override
    public TablesUsed financialDependencyTablesUsed(Year deathYear) {
        Year preceding = deathYear.minusYears(1);
        return estateRules.findFinancialDependency(preceding).isPresent()
                ? estateTablesUsed
                : personalTaxRules.tablesUsed(preceding);
    }

    private boolean hasStoredYear(Year year) {
        return personalTaxRules.tablesUsed(year).read().stream()
                .noneMatch(t -> t.year() != null && t.year().isAfter(year));
    }
}
