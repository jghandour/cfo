package com.jagsits.financial.realty;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Shared real-property disposition rules (ITA ss. 13(1), 13(7)(c), 13(21), 13(21.1), 20(16), 39(1)(b), 40(2)(b),
 * 40(2)(g)(iii), 45(1)(b), 46(1), 70(5), 70(6), 248(1), 257), used by {@code estate} at death and by the standalone
 * real-property calculator.
 */
public interface RealPropertyDispositions {

    /**
     * Principal residence exemption under s. 40(2)(b): {@code A × B / C}, where {@code B} is one plus the years
     * designated when resident in Canada in the acquisition year, written to the cent and floored at nil (s. 257).
     * Zero when {@code gain <= 0} or {@code yearsDesignated == 0} (s. 54 "principal residence" (c)).
     */
    Money principalResidenceExemption(
            Money gain, int yearsOwned, int yearsDesignated, boolean residentInAcquisitionYear);

    /**
     * Principal residence exemption under s. 40(2)(b) when designated years may include non-resident years:
     * {@code designatedAtAnyTime} tracks whether the property was designated for at least one year (s. 54 "principal
     * residence" (c)), while {@code residentYearsDesignated} counts only designated years in which the taxpayer was
     * resident in Canada (so designating a non-resident year still unlocks the {@code +1} when resident in the
     * acquisition year).
     */
    Money principalResidenceExemption(
            Money gain,
            int yearsOwned,
            int residentYearsDesignated,
            boolean designatedAtAnyTime,
            boolean residentInAcquisitionYear);

    /**
     * Personal-use residence gain under ss. 46(1), 40(2)(b), and 40(2)(g)(iii): proceeds and cost each floored at
     * {@code personalUseFloor} ($1,000), reduced by the principal residence exemption, with a loss floored at nil.
     */
    PersonalUseGain personalUseGain(
            Money proceeds,
            Money cost,
            Money personalUseFloor,
            int yearsOwned,
            int yearsDesignated,
            boolean residentInAcquisitionYear);

    /**
     * Splits a residence regularly used in part to earn income into its personal residence share, its building's
     * depreciable income share (s. 13(7)(c)), and its land's capital income share (s. 45(1)(b)), each rounded to cents
     * as whole figures.
     */
    IncomeUseSplit splitIncomeUse(
            Money totalValue, Money totalCost, Money buildingValue, Money buildingCost, Rate incomeUseShare);

    /**
     * Disposes of every property in one prescribed depreciable class in request order: computes each property's cost
     * amount (s. 248(1)), rollover or FMV proceeds, s. 13(21.1)(a) / (b) building terminal-loss restriction and land
     * reallocation, capital gain, recipient cost/capital cost/deemed CCA (ss. 70(5)(c)-(d), 70(6)(d)-(e)), and the
     * class's recapture (s. 13(1)) or terminal loss (s. 20(16)).
     */
    DepreciableClassDisposition disposeDepreciableClass(DepreciableClassDispositionRequest request);

    @Builder(toBuilder = true)
    record PersonalUseGain(Money exemption, Money capitalGain) {
        public PersonalUseGain {
            requireNonNull(exemption);
            requireNonNull(capitalGain);
        }
    }

    @Builder(toBuilder = true)
    record IncomeUseSplit(
            Money personalValue,
            Money personalCost,
            Money buildingValue,
            Money buildingCost,
            Money landValue,
            Money landCost) {
        public IncomeUseSplit {
            requireNonNull(personalValue);
            requireNonNull(personalCost);
            requireNonNull(buildingValue);
            requireNonNull(buildingCost);
            requireNonNull(landValue);
            requireNonNull(landCost);
        }
    }

    @Builder(toBuilder = true)
    record DepreciableClassDispositionRequest(
            Money undepreciatedCapitalCost,
            Money additions,
            @Nullable Money totalClassCapitalCost,
            List<DepreciableItem> items) {
        public DepreciableClassDispositionRequest {
            requireNonNull(undepreciatedCapitalCost);
            requireNonNull(additions);
            items = List.copyOf(items);
        }
    }

    @Builder(toBuilder = true)
    record DepreciableItem(
            String id,
            Money fairMarketValue,
            Money capitalCost,
            @Nullable Money outlaysAndExpenses,
            boolean rolledOver,
            boolean subjacentLandOwnedNotAtArmsLength,
            @Nullable SubjacentLand subjacentLand) {
        public DepreciableItem {
            requireNonNull(id);
            requireNonNull(fairMarketValue);
            requireNonNull(capitalCost);
        }

        Money outlays() {
            return outlaysAndExpenses == null ? Money.ZERO : outlaysAndExpenses;
        }
    }

    @Builder(toBuilder = true)
    record SubjacentLand(String id, Money fairMarketValue, Money adjustedCostBase, Money capitalGainsWithinThreeYears) {
        public SubjacentLand {
            requireNonNull(id);
            requireNonNull(fairMarketValue);
            requireNonNull(adjustedCostBase);
            requireNonNull(capitalGainsWithinThreeYears);
        }
    }

    @Builder(toBuilder = true)
    record DepreciableItemDisposition(
            String id,
            Money deemedProceeds,
            Money capitalGain,
            Money recipientCost,
            Money recipientCapitalCost,
            Money depreciationDeemedAllowed,
            boolean rolledOver) {
        public DepreciableItemDisposition {
            requireNonNull(id);
            requireNonNull(deemedProceeds);
            requireNonNull(capitalGain);
            requireNonNull(recipientCost);
            requireNonNull(recipientCapitalCost);
            requireNonNull(depreciationDeemedAllowed);
        }
    }

    @Builder(toBuilder = true)
    record DepreciableClassDisposition(
            List<DepreciableItemDisposition> items,
            Map<String, Money> landReallocated,
            Money proceedsOfDispositions,
            Money undepreciatedCapitalCostAfter,
            Money recapturedCapitalCostAllowance,
            Money terminalLoss) {
        public DepreciableClassDisposition {
            items = List.copyOf(items);
            landReallocated = Map.copyOf(landReallocated);
            requireNonNull(proceedsOfDispositions);
            requireNonNull(undepreciatedCapitalCostAfter);
            requireNonNull(recapturedCapitalCostAllowance);
            requireNonNull(terminalLoss);
        }
    }
}
