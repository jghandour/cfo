package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.estate.ProbateCalculator.Probate;
import com.jagsits.financial.estate.SharesAtDeath;
import com.jagsits.financial.personal.benefit.oas.ProvincialGisSupplement;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import java.time.LocalDate;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A person's estate at their death: what they held then by how it passes, and their province's probate on what the
 * primary will governs. Accounts are valued before anything passes (a registered plan before it's taxed), real estate
 * at the year end; at a first death what's held jointly with the survivor passes outside the estate, and at the last
 * everything the household holds is the estate's.
 *
 * @param secondaryWill        with the private-company shares (under the secondary will)
 * @param refund               what CRA owes the deceased on the final return (withholding and instalments over its
 *                             tax, what its losses carried back give back; at the last death net of what the shares add
 *                             to it): theirs at the death, so probated with primaryWill
 * @param provincialGisSupplementOwed what the province owes the deceased on its top-up to the GIS paid on its own
 *                             statement of estimated income, worked out once the year's income is known: theirs at the
 *                             death, so probated with primaryWill, paid to the estate with the next payment
 * @param probate              the probate calculator's result on primaryWill, refund and provincialGisSupplementOwed
 *                             (shares under the primary will at their value, before the refund the corporations keep),
 *                             the province's return of the estate with it: at a first death the household pays its tax,
 *                             on its deposited day (the application for probate, the deceased's
 *                             probateAppliedDaysAfterDeath after the death) and with the refund; the last death's isn't
 *                             paid in the plan. The province's return is due from the day probate is granted
 *                             (probateGrantedDaysAfterApplication after the application), where it asks one
 * @param shares               at the last death, the household's private-company shares, at what their corporations'
 *                             wind-ups pay them, less the dividend refund the corporations keep (in secondaryWill)
 * @param sharesGain           their value less their cost base, on the final return; at a first death whose shares
 *                             the spouse takes, the gain on those deemed sold at their value (an election out of the
 *                             rollover, s. 70(6.2), or a spouse not resident, s. 70(5)), its tax in the year's tax rows
 * @param taxOnShares          the final return's tax on the gain, and the estate's, the way taken (sharesWay): owed
 *                             by the estate after the plan, out of what the shares pay
 * @param sharesFinalReturnTax the final return's part (on the gain less any loss carried back), also in the last year's
 *                             tax rows
 * @param sharesEstateTax      the estate's own (T3) on the wind-up's dividends
 * @param realEstateGain       on real estate other than the principal residence taxed as sold at the death (not passing
 *                             to a spouse), on the final return; negative for a loss on a rental or land
 * @param cppDeathBenefit      the CPP death benefit paid to the estate the month after the death (CPP Act s. 71(1)),
 *                             its own income, on its T3 (estateReturn); what it pays on to its heirs in the plan, its
 *                             income allocations, it deducts (ITA s. 104(6)(b)); it keeps the rest: all of it at the
 *                             last death and for an estate leaving the household; empty where there's none
 * @param charitableGiftsByWill what the will gives charities (ITA s. 118.1(4.1)(a)), which the estate pays on the day
 *                             it applies for probate: at a first death with a survivor from what passes
 *                             to them (the year's flows), else from what it holds (off afterTaxEstate); claimed on the
 *                             final return, then the year before, then on estateReturn; empty where there's none
 * @param estateReturn         the estate's T3 for its first taxation year on the death benefit and the gifts, its tax
 *                             (line 50) owed by the estate out of what it keeps, after the plan at the last death; where
 *                             the estate has the shares' wind-up dividends too they're on the same return, the shares at
 *                             death calculator's for the way taken, this the whole of it (sharesEstateTax its
 *                             dividends' part, shown on its own)
 * @param estateReturnWithShares whether estateReturn is that return, the shares' wind-up dividends on it
 * @param owedToCorporations   at a first death whose estate leaves the household: what the deceased owes the plan's
 *                             corporations at the death's year end (DUE_FROM_SHAREHOLDER: interest for the death's year
 *                             paid after it, s. 12(3)), which the estate pays before its gifts; empty where nothing
 * @param afterTaxEstate       at a first death whose estate leaves the household (no one in it takes what the will
 *                             gives): what its heirs outside the plan receive, primaryWill and secondaryWill with the
 *                             refund, what the province owes and the death benefit, less the final return's balance
 *                             owing, the probate, the estate's own tax, the shares' (their final return's tax and
 *                             the estate's on their wind-up dividends, which the estate pays from them) among them,
 *                             owedToCorporations, and any household debts the estate repays; empty otherwise (the last
 *                             death's is the plan's end's)
 */
@Builder(toBuilder = true)
record Estate(
        PersonId personId,
        LocalDate date,
        @Planner Money primaryWill,
        @Planner Money secondaryWill,
        @Planner Money outsideEstate,

        @Statute(act = Act.INCOME_TAX_ACT, section = "164(1)", name = "Refunds")
        Money refund,

        @StatuteByJurisdiction(by = ProvincialGisSupplement.class, method = "adjustments")
        Money provincialGisSupplementOwed,

        Probate probate,

        @Planner Money shares,

        @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
        Money sharesGain,

        @Planner Money taxOnShares,
        @Planner Money sharesFinalReturnTax,
        @Planner Money sharesEstateTax,

        @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
        Money realEstateGain,

        SharesAtDeath.@Nullable Way sharesWay,

        @Statute(act = Act.INCOME_TAX_ACT, section = "56(1)(a.1)", name = "Benefits under CPP/QPP") @Nullable
        Money cppDeathBenefit,

        @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(4.1)", name = "Gifts — deaths after 2015") @Nullable
        Money charitableGiftsByWill,

        @Nullable GraduatedRateEstateTax estateReturn,
        @JsonIgnore boolean estateReturnWithShares,
        @Planner @Nullable Money owedToCorporations,
        @Planner @Nullable Money afterTaxEstate)
        implements Deflatable<Estate> {

    Estate {
        requireNonNull(personId);
        requireNonNull(date);
        requireNonNull(primaryWill);
        requireNonNull(secondaryWill);
        requireNonNull(outsideEstate);
        requireNonNull(refund);
        requireNonNull(provincialGisSupplementOwed);
        requireNonNull(probate);
        requireNonNull(shares);
        requireNonNull(sharesGain);
        requireNonNull(taxOnShares);
        requireNonNull(sharesFinalReturnTax);
        requireNonNull(sharesEstateTax);
        requireNonNull(realEstateGain);
    }

    /** Total estate assets before deductions (primary will + secondary will + outside estate). */
    @JsonProperty
    @Planner
    public Money grossAssets() {
        return primaryWill.plus(secondaryWill).plus(outsideEstate);
    }

    /** Combined provincial probate tax and terminal tax on private-company shares. */
    @JsonProperty
    @Planner
    public Money probateAndSharesTax() {
        return probate.tax().plus(taxOnShares);
    }

    /** Whether a secondary will or dual-will probate saving is active for this estate. */
    @JsonProperty
    public boolean dualWillActive() {
        return !secondaryWill.isZero() || !probate.dualWillSaving().isZero();
    }

    @JsonProperty
    public boolean hasDualWillSaving() {
        return !probate.dualWillSaving().isZero();
    }

    @JsonProperty
    public boolean hasCharitableGifts() {
        return charitableGiftsByWill != null && !charitableGiftsByWill.isZero();
    }

    @JsonProperty
    public boolean hasCppDeathBenefit() {
        return cppDeathBenefit != null && !cppDeathBenefit.isZero();
    }

    /** Non-zero deemed real estate capital gain or loss at death (true for losses as well as gains). */
    @JsonProperty
    public boolean hasRealEstateGain() {
        return !realEstateGain.isZero();
    }

    @JsonProperty
    public boolean hasRefund() {
        return !refund.isZero();
    }

    @JsonProperty
    public boolean hasPrimaryWill() {
        return !primaryWill.isZero();
    }

    @JsonProperty
    public boolean hasSecondaryWill() {
        return !secondaryWill.isZero();
    }

    @JsonProperty
    public boolean hasOutsideEstate() {
        return !outsideEstate.isZero();
    }

    @JsonProperty
    public boolean hasProbateTax() {
        return !probate.tax().isZero();
    }

    @JsonProperty
    public boolean hasTaxOnShares() {
        return !taxOnShares.isZero();
    }

    @JsonProperty
    public boolean hasOwedToCorporations() {
        return owedToCorporations != null && !owedToCorporations.isZero();
    }

    @JsonProperty
    @Planner
    public Money probateTaxOutflow() {
        return probate.tax().negate();
    }

    @JsonProperty
    @Planner
    public Money taxOnSharesOutflow() {
        return taxOnShares.negate();
    }

    @JsonProperty
    @Planner
    public Money owedToCorporationsOutflow() {
        return owedToCorporations == null ? Money.ZERO : owedToCorporations.negate();
    }

    /**
     * What the shares and the CPP death benefit leave the estate after their tax: the final return's on the shares,
     * and the estate's T3 once, its whole where the wind-up's dividends are on it, whether or not it has the benefit
     * (its gifts alone may bring it there).
     */
    Money sharesAndDeathBenefitAfterTax() {
        if (estateReturnWithShares) {
            Money estateTax = estateReturn == null ? Money.ZERO : estateReturn.totalTax();
            return shares.minus(sharesFinalReturnTax)
                    .plus(cppDeathBenefitKept())
                    .minus(estateTax);
        }
        return shares.minus(taxOnShares).plus(cppDeathBenefitAfterTax());
    }

    /** Non-shares estate T3 tax (CPP death benefit / FHSA to estate), net of sharesEstateTax when on the same T3. */
    Money nonSharesEstateTax() {
        if (estateReturn == null) {
            return Money.ZERO;
        }
        return estateReturnWithShares ? estateReturn.totalTax().minus(sharesEstateTax) : estateReturn.totalTax();
    }

    /** What the estate keeps of the CPP death benefit, before its tax: none where it has none. */
    private Money cppDeathBenefitKept() {
        return cppDeathBenefit == null || estateReturn == null
                ? Money.ZERO
                : cppDeathBenefit.minus(estateReturn.incomeAllocations());
    }

    /** The will's gifts to charities the estate pays from what it holds: none where there are none. */
    Money giftsByWill() {
        return charitableGiftsByWill == null ? Money.ZERO : charitableGiftsByWill;
    }

    /** What the estate keeps of the CPP death benefit less its T3 tax (including any tax on an FHSA to the estate). */
    Money cppDeathBenefitAfterTax() {
        if (estateReturn == null) {
            return Money.ZERO;
        }
        Money kept = cppDeathBenefit == null ? Money.ZERO : cppDeathBenefit.minus(estateReturn.incomeAllocations());
        return kept.minus(estateReturn.totalTax());
    }

    @Override
    public Estate deflate(Factor inflationFactor) {
        return toBuilder()
                .primaryWill(primaryWill.deflate(inflationFactor))
                .secondaryWill(secondaryWill.deflate(inflationFactor))
                .outsideEstate(outsideEstate.deflate(inflationFactor))
                .refund(refund.deflate(inflationFactor))
                .provincialGisSupplementOwed(provincialGisSupplementOwed.deflate(inflationFactor))
                .probate(probate.deflate(inflationFactor))
                .shares(shares.deflate(inflationFactor))
                .sharesGain(sharesGain.deflate(inflationFactor))
                .taxOnShares(taxOnShares.deflate(inflationFactor))
                .sharesFinalReturnTax(sharesFinalReturnTax.deflate(inflationFactor))
                .sharesEstateTax(sharesEstateTax.deflate(inflationFactor))
                .realEstateGain(realEstateGain.deflate(inflationFactor))
                .cppDeathBenefit(Deflatable.deflateNullable(cppDeathBenefit, inflationFactor))
                .charitableGiftsByWill(Deflatable.deflateNullable(charitableGiftsByWill, inflationFactor))
                .estateReturn(Deflatable.deflateNullable(estateReturn, inflationFactor))
                .owedToCorporations(Deflatable.deflateNullable(owedToCorporations, inflationFactor))
                .afterTaxEstate(Deflatable.deflateNullable(afterTaxEstate, inflationFactor))
                .build();
    }
}
