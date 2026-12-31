package com.jagsits.financial.realty;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

class DefaultRealPropertyDispositions implements RealPropertyDispositions {

    @Override
    public Money principalResidenceExemption(
            Money gain, int yearsOwned, int yearsDesignated, boolean residentInAcquisitionYear) {
        return principalResidenceExemption(
                gain, yearsOwned, yearsDesignated, yearsDesignated > 0, residentInAcquisitionYear);
    }

    @Override
    public Money principalResidenceExemption(
            Money gain,
            int yearsOwned,
            int residentYearsDesignated,
            boolean designatedAtAnyTime,
            boolean residentInAcquisitionYear) {
        if (!gain.isGreaterThan(Money.ZERO) || !designatedAtAnyTime) {
            return Money.ZERO;
        }
        int designated = residentYearsDesignated + (residentInAcquisitionYear ? 1 : 0);
        if (designated <= 0) {
            return Money.ZERO;
        }
        return gain.toWorking()
                .proRata(designated, yearsOwned)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                .min(gain);
    }

    @Override
    public PersonalUseGain personalUseGain(
            Money proceeds,
            Money cost,
            Money personalUseFloor,
            int yearsOwned,
            int yearsDesignated,
            boolean residentInAcquisitionYear) {
        Money rawGain = proceeds.max(personalUseFloor).minus(cost.max(personalUseFloor));
        Money exemption = principalResidenceExemption(rawGain, yearsOwned, yearsDesignated, residentInAcquisitionYear);
        return PersonalUseGain.builder()
                .exemption(exemption)
                .capitalGain(rawGain.minus(exemption).atLeastZero())
                .build();
    }

    @Override
    public IncomeUseSplit splitIncomeUse(
            Money totalValue, Money totalCost, Money buildingValue, Money buildingCost, Rate incomeUseShare) {
        return IncomeUseSplit.builder()
                .personalValue(
                        totalValue.times(incomeUseShare.complement()).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .personalCost(
                        totalCost.times(incomeUseShare.complement()).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .buildingValue(buildingValue.times(incomeUseShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .buildingCost(buildingCost.times(incomeUseShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .landValue(totalValue
                        .minus(buildingValue)
                        .times(incomeUseShare)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .landCost(totalCost
                        .minus(buildingCost)
                        .times(incomeUseShare)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .build();
    }

    @Override
    public DepreciableClassDisposition disposeDepreciableClass(DepreciableClassDispositionRequest request) {
        Money undepreciated = request.undepreciatedCapitalCost().plus(request.additions());
        Money disposedCost = Money.sum(
                request.items().stream().map(DepreciableItem::capitalCost).toList());
        // ITA s. 248(1) "cost amount" (a): denominator is the capital cost of all property of the class not disposed
        // of before that time (retained buildings and additions as well as disposed items).
        Money capitalCostLeft = request.totalClassCapitalCost() != null
                ? request.totalClassCapitalCost().max(disposedCost)
                : disposedCost;
        Money proceedsOfDispositions = Money.ZERO;
        var dispositions = new ArrayList<DepreciableItemDisposition>();
        var reallocated = new HashMap<String, Money>();
        for (var item : request.items()) {
            Money capitalCost = item.capitalCost();
            // s. 248(1) "cost amount" (a), at the cent; when all properties in the class are disposed, the last
            // item's cost amount is what's left of the class; a negative undepreciated capital cost is nil (s. 257).
            Money costAmount = capitalCostLeft.isGreaterThan(Money.ZERO)
                    ? undepreciated
                            .atLeastZero()
                            .proRata(capitalCost, capitalCostLeft)
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    : Money.ZERO;
            var disposition = disposeItem(item, costAmount, reallocated);
            dispositions.add(disposition);
            // ITA s. 13(21) "undepreciated capital cost" element F: lesser of (proceeds - outlays) and capital cost.
            Money taken = disposition
                    .deemedProceeds()
                    .minus(item.outlays())
                    .atLeastZero()
                    .min(capitalCost);
            undepreciated = undepreciated.minus(taken);
            proceedsOfDispositions = proceedsOfDispositions.plus(taken);
            capitalCostLeft = capitalCostLeft.minus(capitalCost);
        }
        return DepreciableClassDisposition.builder()
                .items(dispositions)
                .landReallocated(reallocated)
                .proceedsOfDispositions(proceedsOfDispositions)
                .undepreciatedCapitalCostAfter(undepreciated)
                .recapturedCapitalCostAllowance(undepreciated.negate().atLeastZero())
                .terminalLoss(undepreciated.atLeastZero())
                .build();
    }

    private static DepreciableItemDisposition disposeItem(
            DepreciableItem item, Money costAmount, Map<String, Money> reallocated) {
        Money value = item.fairMarketValue();
        Money capitalCost = item.capitalCost();
        boolean rolledOver = item.rolledOver();
        Money least = capitalCost.min(costAmount);
        Money proceeds = rolledOver ? least : value;
        Money recipientCost = proceeds;
        if (!rolledOver && proceeds.isLessThan(least)) {
            var land = item.subjacentLand();
            if (land != null) {
                Money withLand = withLand(land, value, least);
                reallocated.merge(land.id(), withLand.minus(proceeds), Money::plus);
                proceeds = withLand;
            } else if (item.subjacentLandOwnedNotAtArmsLength()) {
                proceeds = proceeds.plus(costAmount
                        .max(value)
                        .minus(proceeds)
                        .dividedBy(2)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            }
        }
        return DepreciableItemDisposition.builder()
                .id(item.id())
                .deemedProceeds(proceeds)
                .capitalGain(proceeds.minus(capitalCost).atLeastZero())
                .recipientCost(recipientCost)
                .recipientCapitalCost(capitalCost.isGreaterThan(proceeds) ? capitalCost : recipientCost)
                .depreciationDeemedAllowed(capitalCost.minus(proceeds).atLeastZero())
                .rolledOver(rolledOver)
                .build();
    }

    /**
     * s. 13(21.1)(a): the lesser of (i) the building's and the land's values less the lesser of the land's value and
     * what its cost amount (its adjusted cost base) exceeds its gains of the three years before by, and (ii) the
     * greater of the building's value and the lesser of its cost amount and capital cost.
     */
    private static Money withLand(SubjacentLand land, Money building, Money leastOfCosts) {
        Money landValue = land.fairMarketValue();
        Money landCost = land.adjustedCostBase()
                .minus(land.capitalGainsWithinThreeYears())
                .atLeastZero();
        return building.plus(landValue).minus(landValue.min(landCost)).min(building.max(leastOfCosts));
    }
}
