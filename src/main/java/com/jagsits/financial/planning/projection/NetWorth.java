package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Planner;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What the plan is worth at a point, before the tax to take anything out: the household's accounts (and what
 * corporations owe it on shareholder loans) less the tax it still owes (a refund due adds), as a corporation's net
 * assets are less its own, the corporations' net assets, what earlier estates hold for heirs in the plan and real
 * estate. Combined leaves real estate out; total is everything.
 *
 * @param estates        what earlier deaths' estates holding shares for heirs in the plan hold
 *                       (ProjectedPlan.estatesHeld): from the year of each one's wind-up of the corporations, what it
 *                       was paid for the shares less their tax at the death, not growing, with what its policies have
 *                       brought it; empty where no such estate holds shares
 *                       for heirs that year, a zero written where one does
 * @param afterTaxEstate at the end of the plan (the last death): everything after the final return's tax (accounts
 *                       taxed as sold or collapsed at the death, the tax on real estate's gain taken off), the
 *                       corporations at what the estate's shares leave after their tax, less the last estate's probate
 *                       and its will's gifts to charities;
 *                       empty at other milestones
 * @param familyShares   at the end of the plan: what the dependants' shares in the corporations get of the same
 *                       payouts (a freeze's new shares among them) and what the trusts hold (their shares, cash and
 *                       investments, less the tax they owe), outside the estate and not taxed at the death
 * @param toHeirs        at the end of the plan: afterTaxEstate and familyShares, what the family ends up with
 */
@Builder(toBuilder = true)
public record NetWorth(
        @Planner Money household,
        @Planner Money corporations,
        @Planner @Nullable Money estates,
        @Planner Money property,
        @Planner Money combined,
        @Planner Money total,
        @Planner @Nullable Money afterTaxEstate,
        @Planner @Nullable Money familyShares,
        @Planner @Nullable Money toHeirs)
        implements Deflatable<NetWorth> {

    public NetWorth {
        requireNonNull(household);
        requireNonNull(corporations);
        requireNonNull(property);
        requireNonNull(combined);
        requireNonNull(total);
    }

    static NetWorth of(Money household, Money corporations, Money property) {
        return of(household, corporations, null, property);
    }

    static NetWorth of(Money household, Money corporations, @Nullable Money estates, Money property) {
        Money combined = household.plus(corporations).plus(estates == null ? Money.ZERO : estates);
        return NetWorth.builder()
                .household(household)
                .corporations(corporations)
                .estates(estates)
                .property(property)
                .combined(combined)
                .total(combined.plus(property))
                .build();
    }

    /**
     * At the last death: the total, the corporations at what the estate's shares leave after their tax
     * ({@code sharesAfterTax}) instead of their net assets, less what the last estate pays from what's left
     * ({@code paidByEstate}: its probate and its will's gifts to charities; a first death's are paid) and the tax on
     * its real estate's gain, owed and not yet paid; and with the family's shares.
     */
    NetWorth atLastDeath(Money sharesAfterTax, Money paidByEstate, Money realEstateTax, Money familyShares) {
        Money estate = total.minus(corporations)
                .minus(estates == null ? Money.ZERO : estates)
                .plus(sharesAfterTax)
                .minus(paidByEstate)
                .minus(realEstateTax);
        return toBuilder()
                .afterTaxEstate(estate)
                .familyShares(familyShares)
                .toHeirs(estate.plus(familyShares))
                .build();
    }

    @JsonProperty
    public boolean hasFamilyShares() {
        return familyShares != null && !familyShares.isZero();
    }

    @Override
    public NetWorth deflate(Factor inflationFactor) {
        return NetWorth.builder()
                .household(household.deflate(inflationFactor))
                .corporations(corporations.deflate(inflationFactor))
                .estates(Deflatable.deflateNullable(estates, inflationFactor))
                .property(property.deflate(inflationFactor))
                .combined(combined.deflate(inflationFactor))
                .total(total.deflate(inflationFactor))
                .afterTaxEstate(Deflatable.deflateNullable(afterTaxEstate, inflationFactor))
                .familyShares(Deflatable.deflateNullable(familyShares, inflationFactor))
                .toHeirs(Deflatable.deflateNullable(toHeirs, inflationFactor))
                .build();
    }
}
