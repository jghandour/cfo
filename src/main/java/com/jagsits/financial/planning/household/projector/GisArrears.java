package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.personal.benefit.oas.AllowanceAmounts;
import com.jagsits.financial.personal.benefit.oas.GisCalculator;
import lombok.Builder;

/**
 * What a statement filed in a payment period's later half pays for the earlier half's months more than was paid there,
 * the applicant's by benefit, and the spouse's Allowance in the applicant's request (weighed, not paid: the spouse's own
 * request pays it).
 */
@Builder(toBuilder = true)
record GisArrears(Money gis, Money gisTopUp, Money allowance, Money spouseAllowance, Money provincialSupplement) {

    static final GisArrears NONE = GisArrears.builder()
            .gis(Money.ZERO)
            .gisTopUp(Money.ZERO)
            .allowance(Money.ZERO)
            .spouseAllowance(Money.ZERO)
            .provincialSupplement(Money.ZERO)
            .build();

    GisArrears {
        requireNonNull(gis);
        requireNonNull(gisTopUp);
        requireNonNull(allowance);
        requireNonNull(spouseAllowance);
        requireNonNull(provincialSupplement);
    }

    Money total() {
        return gis.plus(gisTopUp).plus(allowance).plus(spouseAllowance).plus(provincialSupplement);
    }

    /**
     * Whether a month pays less than the other in any benefit: the supplement as a whole (s. 12 with s. 12.1's top-up,
     * one supplement), the Allowance, the spouse's and the province's top-up each, as an excess of each is a debt of its
     * own (OAS Act s. 37(1)).
     */
    boolean anyLess(GisArrears other) {
        return gis.plus(gisTopUp).isLessThan(other.gis.plus(other.gisTopUp))
                || allowance.isLessThan(other.allowance)
                || spouseAllowance.isLessThan(other.spouseAllowance)
                || provincialSupplement.isLessThan(other.provincialSupplement);
    }

    GisArrears plus(GisArrears other) {
        return GisArrears.builder()
                .gis(gis.plus(other.gis))
                .gisTopUp(gisTopUp.plus(other.gisTopUp))
                .allowance(allowance.plus(other.allowance))
                .spouseAllowance(spouseAllowance.plus(other.spouseAllowance))
                .provincialSupplement(provincialSupplement.plus(other.provincialSupplement))
                .build();
    }

    GisArrears minus(GisArrears other) {
        return GisArrears.builder()
                .gis(gis.minus(other.gis))
                .gisTopUp(gisTopUp.minus(other.gisTopUp))
                .allowance(allowance.minus(other.allowance))
                .spouseAllowance(spouseAllowance.minus(other.spouseAllowance))
                .provincialSupplement(provincialSupplement.minus(other.provincialSupplement))
                .build();
    }

    GisArrears plus(GisCalculator.GisMonth month) {
        return GisArrears.builder()
                .gis(gis.plus(month.gis().base()))
                .gisTopUp(gisTopUp.plus(month.gis().topUp()))
                .allowance(allowance
                        .plus(month.findAllowance()
                                .orElse(AllowanceAmounts.NONE)
                                .total())
                        .plus(month.findSurvivorAllowance()
                                .orElse(AllowanceAmounts.NONE)
                                .total()))
                .spouseAllowance(spouseAllowance.plus(month.findSpouseAllowance()
                        .orElse(AllowanceAmounts.NONE)
                        .total()))
                .provincialSupplement(provincialSupplement.plus(month.provincialSupplement()))
                .build();
    }
}
