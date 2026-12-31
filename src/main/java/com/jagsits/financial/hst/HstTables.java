package com.jagsits.financial.hst;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;
import lombok.Value;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/** reference/tax/hst/<province>.json (rate, quick method) and reporting.json (reporting periods, instalments). */
@SuppressWarnings("ClassCanBeRecord")
@Value
@Builder
class HstTables implements ReferenceFile {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    Rate rate;
    QuickMethod quickMethod;
    SimplifiedMethod simplifiedMethod;
    /** What's added back to net tax of the credits on food, beverages and entertainment (ETA s. 236(1)). */
    Rate mealsAndEntertainmentRecaptureShare;
    /** What's added back of the credits on long-haul truck drivers' food and beverages (ETA s. 236(1), D). */
    Rate longHaulTruckDriverMealsRecaptureShare;

    @Value
    @Builder
    static class Reporting implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        /** In order of upTo; the last has none. */
        List<Period> reportingPeriods;

        Map<HstComparison.Period, Integer> returnDueMonthsAfterPeriod;
        AnnualFilerInstalments annualFilerInstalments;

        /**
         * A calendar quarter's taxable supplies, or the last four's, over it end small supplier status (ETA s.
         * 148(1)(b), (2)(b)).
         */
        Money smallSupplierLimit;

        Optional<Period> findPeriod(WorkingMoney supplies) {
            return reportingPeriods.stream()
                    .filter(p -> p.getUpTo() == null
                            || !supplies.isGreaterThan(p.getUpTo().toWorking()))
                    .findFirst();
        }

        /** The last period has no upTo, so there always is one. */
        Period getPeriod(WorkingMoney supplies) {
            return findPeriod(supplies)
                    .orElseThrow(() -> new IllegalStateException("The last reporting period must have no upTo"));
        }
    }

    @Value
    @Builder
    static class Period {
        @Nullable
        Money upTo;
        /** Without an election (ETA s. 245(2)). */
        HstComparison.Period period;

        List<HstComparison.Period> elections;
    }

    @Value
    @Builder
    static class AnnualFilerInstalments {
        Money threshold;
        int dueMonthsAfterQuarter;
        Rate share;
    }

    @Value
    @Builder
    static class SimplifiedMethod {
        Money maximumAnnualSupplies;
        Money maximumAnnualPurchases;
        int factorNumerator;
        int factorDenominator;
    }

    @Value
    @Builder
    static class QuickMethod {
        Money maximumAnnualSupplies;
        Rate creditRate;
        Money creditOnFirst;
        Rate goodsForResaleMinimumShare;
        Map<HstRequest.BusinessType, Rate> rates;

        Rate rate(HstRequest.BusinessType type) {
            return getRequired(rates, type);
        }

        void check() {
            var missing = EnumSet.allOf(HstRequest.BusinessType.class);
            missing.removeAll(rates.keySet());
            if (!missing.isEmpty()) {
                throw new IllegalStateException("The quick method has no rate for " + missing);
            }
        }
    }
}
