package com.jagsits.financial.planning.corporation.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.corporate.tax.CorporateTax;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What a year's return adds to the pools its own taxable dividends are measured against at the year's end, the
 * corporate tax calculator's: the year's dividends are tested against the GRIP at the end of the year (s. 89(1)
 * "excessive eligible dividend designation" (a), B) and refunded out of each RDTOH at the end of the year (s.
 * 129(1)(a)(i)(B), (ii)(A)(II)), which take the year's additions; the year's own dividends come off neither until the
 * next year (s. 89(1) "general rate income pool" G, s. 129(4) "eligible refundable dividend tax on hand" (c)).
 *
 * @param grip           the GRIP's additions (s. 89(1) "general rate income pool" D, E, F, before the specified future
 *     tax consequences for the year, so a later year's carryback doesn't move it) less B, the general rate factor times
 *     what the year's own loss carried back took off the three preceding years' full rate taxable incomes
 *     ({@link CorporateTax#gripAddedBeforeDividends})
 * @param eligibleRdtoh  the eligible RDTOH's additions (s. 129(4) "eligible refundable dividend tax on hand" (a))
 * @param nonEligibleRdtoh the non-eligible RDTOH's additions (s. 129(4) "non-eligible refundable dividend tax on hand"
 *     (a), (b)); the ERDTOH's take Part IV tax on a connected payer's dividends as far as they got it a refund ((a)(ii)),
 *     so a chain of the plan's corporations settles over its runs
 */
@Builder(toBuilder = true)
public record PoolAdditions(Money grip, Money eligibleRdtoh, Money nonEligibleRdtoh) {

    /** None: the year's return not yet worked, its pools measured by their opening. */
    public static final PoolAdditions NONE = PoolAdditions.builder()
            .grip(Money.ZERO)
            .eligibleRdtoh(Money.ZERO)
            .nonEligibleRdtoh(Money.ZERO)
            .build();

    public PoolAdditions {
        requireNonNull(grip);
        requireNonNull(eligibleRdtoh);
        requireNonNull(nonEligibleRdtoh);
    }

    /** The year's additions as its return worked them; none without one. */
    public static PoolAdditions of(@Nullable CorporateTax tax) {
        if (tax == null) {
            return NONE;
        }
        return PoolAdditions.builder()
                .grip(tax.gripAddedBeforeDividends())
                .eligibleRdtoh(tax.eligibleRdtoh().additions())
                .nonEligibleRdtoh(tax.nonEligibleRdtoh().additions())
                .build();
    }
}
