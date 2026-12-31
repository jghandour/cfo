package com.jagsits.financial.planning.household.account;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.payroll.ContributionTables;
import com.jagsits.financial.personal.benefit.oas.OasRules;
import com.jagsits.financial.personal.registered.RrspRules;
import com.jagsits.financial.personal.registered.TfsaLimits;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.planning.common.AmountRule;
import com.jagsits.financial.planning.common.AmountTables;
import com.jagsits.financial.planning.common.Market;
import java.time.Year;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class DefaultAmountTables implements AmountTables {

    private final TfsaLimits limits;
    private final IndexedByYear<ContributionTables.Cpp> cpp;
    private final RrspRules rrsp;
    private final PersonalTaxRules tax;
    private final OasRules oas;

    @Override
    public Money tfsaDollarLimit(Year year, InflationIndex inflation) {
        return limits.annualLimit(year, inflation);
    }

    @Override
    public AmountRule.Yearly ympe(Market market) {
        return AmountRule.Yearly.builder()
                .yearly(year -> cpp.forYear(year, market.wages()).getYmpe())
                .read(cpp::used)
                .build();
    }

    @Override
    public AmountRule.Yearly yampe(Market market) {
        return AmountRule.Yearly.builder()
                .yearly(year -> cpp.forYear(year, market.wages()).getYampe())
                .read(cpp::used)
                .build();
    }

    @Override
    public AmountRule.Yearly mostRrspRoom(Market market) {
        return AmountRule.Yearly.builder()
                .yearly(year -> rrsp.earnedIncomeForDollarLimit(year, market.wages()))
                .read(_ -> rrsp.tablesUsed())
                .build();
    }

    @Override
    public AmountRule.Yearly oasRecoveryThreshold(Market market) {
        return AmountRule.Yearly.builder()
                .yearly(year -> tax.oasRecoveryThreshold(year, market.indexation()))
                .read(tax::tablesUsed)
                .build();
    }

    @Override
    public AmountRule.Yearly provincialBracketTop(int bracket, Province province, Market market) {
        return AmountRule.Yearly.builder()
                .yearly(year -> tax.provincialBracketTop(province, year, market.indexation(), bracket))
                .read(year -> tax.provincialTablesUsed(province, year))
                .build();
    }

    @Override
    public AmountRule.Yearly federalBracketTop(int bracket, Market market) {
        return AmountRule.Yearly.builder()
                .yearly(year -> tax.bracketTop(year, market.indexation(), bracket))
                .read(tax::tablesUsed)
                .build();
    }

    @Override
    public Money gisThreshold(Year year, Market market, GisHousehold household) {
        var thresholds = oas.gisThresholds(year, market.indexation());
        return switch (household) {
            case SINGLE -> thresholds.single();
            case COUPLE_BOTH_ON_OAS -> thresholds.spouseReceivesOas();
            case COUPLE_ONE_ON_OAS -> thresholds.spouseWithoutOas();
        };
    }
}
