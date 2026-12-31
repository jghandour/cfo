package com.jagsits.financial.personal.tax;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.CarryForward;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TrustTaxationYears;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import lombok.Builder;

/**
 * A trust's minimum tax and its carryover (ITA Division E.1, s. 120.2; T3 Schedule 12). Worked for every trust, a
 * graduated rate estate too: s. 127.55(f)(i) lifts only s. 127.5, the minimum tax itself, so its minimum amount (s.
 * 127.51) still bounds the carryover it deducts (s. 120.2(1)(b)) and its additional taxes (s. 120.2(3)) still carry
 * over.
 *
 * @param carryoverByYear the additional taxes carried to the next year, by the taxation year each arose in, named by
 *     its last day (two of a trust's taxation years may end in one calendar year); what is left of a lump carryover
 *     under the taxation year immediately preceding's, a convention's day where the return's facts don't give the day
 *     that year ended ({@link TrustTaxationYears#preceding})
 */
@Builder(toBuilder = true)
public record T3Schedule12(
        @FormLine(
                form = Form.T3_SCHEDULE_12,
                line = "12270",
                name = "Net adjusted taxable income for minimum tax",
                precision = Precision.CENTS)
        Money netAdjustedTaxableIncome,

        @FormLine(form = Form.T3_SCHEDULE_12, line = "59", name = "Minimum amount", precision = Precision.CENTS)
        Money minimumAmount,

        @FormLine(
                form = Form.T3_SCHEDULE_12,
                line = "12290",
                name = "Special foreign tax credit",
                precision = Precision.CENTS)
        Money specialForeignTaxCredit,

        @FormLine(
                form = Form.T3_SCHEDULE_12,
                line = "12670",
                name = "Additional taxes available to carry over to later years",
                precision = Precision.CENTS)
        Money additionalTaxes,

        @FormLine(
                form = Form.T3_SCHEDULE_12,
                line = "98",
                name = "Minimum tax carryover applied this year",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T3_SCHEDULE_11,
                line = "11130",
                name = "Minimum tax carryover from previous years",
                precision = Precision.CENTS)
        Money carryoverApplied,

        @FormLine(
                form = Form.T3_SCHEDULE_12,
                line = "12690",
                name = "Minimum tax carryover available for next year",
                precision = Precision.CENTS)
        Money carryoverForNextYear,

        @FormLine(
                form = Form.T3_SCHEDULE_12,
                line = "12760",
                name = "Additional 2018 taxes not applied",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.2(1)", name = "Minimum tax carry-over")
        Money carryoverExpired,

        @Statute(act = Act.INCOME_TAX_ACT, section = "120.2(1)", name = "Minimum tax carry-over")
        Map<LocalDate, Money> carryoverByYear)
        implements Deflatable<T3Schedule12> {

    public T3Schedule12 {
        requireNonNull(netAdjustedTaxableIncome);
        requireNonNull(minimumAmount);
        requireNonNull(specialForeignTaxCredit);
        requireNonNull(additionalTaxes);
        requireNonNull(carryoverApplied);
        requireNonNull(carryoverForNextYear);
        requireNonNull(carryoverExpired);
        carryoverByYear = carryoverByYear.isEmpty() ? Map.of() : unmodifiableMap(new LinkedHashMap<>(carryoverByYear));
    }

    @Override
    public T3Schedule12 deflate(Factor inflationFactor) {
        return toBuilder()
                .netAdjustedTaxableIncome(netAdjustedTaxableIncome.deflate(inflationFactor))
                .minimumAmount(minimumAmount.deflate(inflationFactor))
                .specialForeignTaxCredit(specialForeignTaxCredit.deflate(inflationFactor))
                .additionalTaxes(additionalTaxes.deflate(inflationFactor))
                .carryoverApplied(carryoverApplied.deflate(inflationFactor))
                .carryoverForNextYear(carryoverForNextYear.deflate(inflationFactor))
                .carryoverExpired(carryoverExpired.deflate(inflationFactor))
                .carryoverByYear(Deflatable.deflateEach(carryoverByYear, inflationFactor))
                .build();
    }

    /**
     * Prior-year additional taxes partitioned by whether they fall within the 7 immediately preceding taxation years
     * ({@code s. 120.2(1)(a)}).
     */
    @Builder
    record CarryoverPool(Map<LocalDate, Money> claimable, Money claimableTotal, Money expiredBefore) {

        private static final CarryoverPool EMPTY = CarryoverPool.builder()
                .claimable(Map.of())
                .claimableTotal(Money.ZERO)
                .expiredBefore(Money.ZERO)
                .build();

        CarryoverPool {
            claimable = claimable.isEmpty() ? Map.of() : unmodifiableMap(new TreeMap<>(claimable));
            requireNonNull(claimableTotal);
            requireNonNull(expiredBefore);
        }

        /**
         * @param carryovers by the last day of the taxation year each arose in; one that isn't an earlier taxation year
         *     of the trust's is none
         */
        static CarryoverPool of(TaxTables.Federal federal, TrustTaxationYears years, Map<LocalDate, Money> carryovers) {
            if (carryovers.isEmpty()) {
                return EMPTY;
            }
            int carryForwardYears = federal.getMinimumTax().getCarryForwardYears();
            var claimable = new TreeMap<LocalDate, Money>();
            Money expiredBefore = Money.ZERO;
            for (var entry : new TreeMap<>(carryovers).entrySet()) {
                Money amount = entry.getValue();
                var yearsBefore = years.yearsBefore(entry.getKey());
                if (!amount.isPositive() || yearsBefore.isEmpty()) {
                    continue;
                }
                if (yearsBefore.getAsInt() > carryForwardYears) {
                    expiredBefore = expiredBefore.plus(amount);
                } else {
                    claimable.put(entry.getKey(), amount);
                }
            }
            return CarryoverPool.builder()
                    .claimable(claimable)
                    .claimableTotal(Money.sum(claimable.values()))
                    .expiredBefore(expiredBefore)
                    .build();
        }
    }

    /**
     * What the minimum tax is worked on, from the regular return.
     *
     * @param netIncome                     the year's net income before s. 3(f) leaves it at nil, the income designated
     *     under s. 104(13.1) and (13.2) in it (Schedule 12 line 25 "positive or negative")
     * @param ownGains                      the trust's own capital gains less losses before s. 38(a.1) gifts (Schedule 1
     *     less s. 75(2) attributions)
     * @param ownTaxableGains               the taxable part of the trust's own gains included in regular net income
     * @param gainsDesignatedToBeneficiaries s. 104(21)'s designation on top of s. 104(6), deducted under s.
     *     127.52(1)(g)(ii)
     * @param giftedSecuritiesCapitalGains  capital gains on gifts of publicly listed securities (s. 38(a.1): nil for
     *     regular tax; s. 127.52(1)(d.1): 3/10 for minimum tax)
     * @param carryingCharges               the carrying charges deducted (T3 line 15), of which s. 127.52(1)(j)(ii)
     *     deducts half
     * @param grossUp                       the gross-up of the dividends the trust keeps (s. 127.52(1)(f))
     * @param nonBusinessIncomeTax          the foreign tax s. 126(7) counts, the part s. 20(11) doesn't deduct
     * @param foreignSourceIncome           the foreign income, net of s. 20(11)'s deduction
     * @param carryovers                    the minimum tax carryover pool from previous taxation years (s. 120.2(1)(a);
     *     line 89)
     */
    @Builder
    record Base(
            Money netIncome,
            Money ownGains,
            Money ownTaxableGains,

            @FormLine(
                    form = Form.T3_SCHEDULE_9,
                    line = "9211",
                    name = "Taxable capital gains (resident beneficiaries)",
                    precision = Precision.CENTS)
            @FormLine(
                    form = Form.T3_SCHEDULE_9,
                    line = "921",
                    name = "Taxable capital gains (total)",
                    precision = Precision.CENTS)
            Money gainsDesignatedToBeneficiaries,

            Money giftedSecuritiesCapitalGains,
            Money carryingCharges,
            Money grossUp,
            Money netCapitalLossDeduction,
            Money nonCapitalLossDeduction,
            Money nonBusinessIncomeTax,
            Money foreignSourceIncome,
            CarryoverPool carryovers) {

        Base {
            requireNonNull(netIncome);
            requireNonNull(ownGains);
            requireNonNull(ownTaxableGains);
            requireNonNull(gainsDesignatedToBeneficiaries);
            requireNonNull(giftedSecuritiesCapitalGains);
            requireNonNull(carryingCharges);
            requireNonNull(grossUp);
            requireNonNull(netCapitalLossDeduction);
            requireNonNull(nonCapitalLossDeduction);
            requireNonNull(nonBusinessIncomeTax);
            requireNonNull(foreignSourceIncome);
            requireNonNull(carryovers);
        }

        static BaseBuilder builder() {
            return new BaseBuilder().giftedSecuritiesCapitalGains(Money.ZERO);
        }

        /**
         * s. 127.52(1): "the amount that would be the individual's taxable income ... if it were computed on the
         * assumption" of its paragraphs, so taxable income worked again from s. 3, not the year's added to: the
         * income with s. 3(b) recomputed at 1/1 on regular gains/losses ((d)(i)) plus 3/10 on gifted securities ((d.1))
         * (with (g)'s s. 104(21) amounts deducted), half the carrying charges deducted ((j)(ii): s. 20(1)(c) and (bb) on
         * property none of (b) to (e.1) reach) and no gross-up ((f)), nil at least (s. 3(f)); then the losses of other
         * years off it, half the non-capital losses ((i)(i)) and the net capital losses as deducted ((i)(ii): the
         * recomputed losses are never less), nil at least. A loss from property past the gains' taxable half, or a
         * claim past net income, is so not lost to the regular return's nil (docs/model/estate-tax.md).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "127.52(1)", name = "Adjusted taxable income determined")
        Money adjustedTaxableIncome(TaxTables.MinimumTax m) {
            WorkingMoney gainsAddedBack = ownGains.toWorking()
                    .plus(giftedSecuritiesCapitalGains.toWorking().times(m.getGiftedSecuritiesInclusionRate()))
                    .atLeastZero()
                    .minus(ownTaxableGains.toWorking())
                    .minus(gainsDesignatedToBeneficiaries.toWorking());
            return netIncome
                    .toWorking()
                    .plus(gainsAddedBack)
                    .plus(carryingCharges.toWorking().times(m.getDeductionsDisallowedShare()))
                    .minus(grossUp.toWorking())
                    .atLeastZero()
                    .minus(netCapitalLossDeduction.toWorking())
                    .minus(nonCapitalLossDeduction.toWorking().times(Rate.ONE.minus(m.getDeductionsDisallowedShare())))
                    .atLeastZero()
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }

        /**
         * s. 127.51: no exemption for a trust other than a qualified disability trust (C (b)), a graduated rate estate
         * among them, less s. 127.531(c)'s share of the gift credit, nil at least (s. 257).
         */
        Money minimumAmount(TaxTables.MinimumTax m, Money donationCredit) {
            return adjustedTaxableIncome(m)
                    .times(m.getTaxRate())
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    .minus(donationCredit
                            .times(m.getDonationCreditAllowedShare())
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    .atLeastZero();
        }

        /**
         * s. 120.2(1): "such amount as the individual claims" (line 98), at most the lesser of (a) the carryover and (b)
         * the tax before the s. 126 credit past the minimum amount (Schedule 12 line 97); left out, that lesser
         * (docs/model/estate-tax.md, Conventions). Nil where s. 127.5 applies, without a test: Division E's tax is then
         * under the minimum amount less the special foreign tax credit, itself at least the s. 126 credit, so the tax
         * before that credit is under the minimum amount.
         *
         * @param claimed within the carryover (validation)
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.2(1)", name = "Minimum tax carry-over")
        Money carryoverApplied(Claim claimed, Money minimumAmount, Money taxBeforeForeignTaxCredit) {
            return claimed.findGiven()
                    .orElse(carryovers.claimableTotal())
                    .min(carryovers.claimableTotal())
                    .min(taxBeforeForeignTaxCredit.minus(minimumAmount))
                    .atLeastZero();
        }
    }

    /**
     * The federal credits, on a claim of gifts.
     *
     * @param minimumAmount              s. 127.51's, on the gift credit deducted
     * @param carryoverApplied           the s. 120.2 deduction
     * @param federalForeignTaxDeductible the federal foreign tax credit deductible under s. 126 (s. 127.54(2)(a),
     *     s. 120.2(3)(c)(ii); Schedule 12 line 52), on the tax after the s. 120.2 deduction
     * @param taxBeforeForeignTaxCredit  the tax were there no deduction under s. 126, after the s. 120.2 deduction (s.
     *     120.2(3)(b))
     */
    @Builder
    record Credits(
            Money minimumAmount,
            Money carryoverApplied,
            Money federalForeignTaxDeductible,
            Money taxBeforeForeignTaxCredit) {}

    /**
     * s. 127.54(2): the greater of what is deductible under s. 126 and the lesser of the foreign taxes' share and the
     * rate on the foreign income. s. 120.2(3): the minimum amount past the tax before the s. 126 credit and the share
     * of the special credit's excess over what is deductible under s. 126; a graduated rate estate's too, s. 127.55 not
     * lifting it, though the estate pays no minimum tax (docs/model/estate-tax.md, Readings). Carryovers are applied
     * FIFO (oldest taxation year first); unapplied balances of the taxation year {@code carryForwardYears} before the
     * return's, counted in the trust's own taxation years (s. 120.2(1)(a): "the 7 taxation years immediately
     * preceding"), and any stale opening buckets older than that expire, leaving unexpired balances plus the year's
     * additional taxes (Schedule 12 line 103).
     */
    static T3Schedule12 of(TaxTables.Federal federal, TrustTaxationYears years, Base base, Credits credits) {
        var m = federal.getMinimumTax();
        Money special = credits.federalForeignTaxDeductible()
                .max(base.nonBusinessIncomeTax()
                        .times(m.getForeignTaxAllowedShare())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                        .min(base.foreignSourceIncome()
                                .times(m.getTaxRate())
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)));
        Money additional = credits.minimumAmount()
                .minus(credits.taxBeforeForeignTaxCredit())
                .minus(special.minus(credits.federalForeignTaxDeductible())
                        .times(m.getForeignTaxAllowedShare())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .atLeastZero();
        var after = carriedForward(base.carryovers(), credits.carryoverApplied(), additional, years, m);
        Money carryoverForNextYear = Money.sum(after.carried().values());
        return T3Schedule12.builder()
                .netAdjustedTaxableIncome(base.adjustedTaxableIncome(m))
                .minimumAmount(credits.minimumAmount())
                .specialForeignTaxCredit(special)
                .additionalTaxes(additional)
                .carryoverApplied(credits.carryoverApplied())
                .carryoverForNextYear(carryoverForNextYear)
                .carryoverExpired(base.carryovers().expiredBefore().plus(after.expired()))
                .carryoverByYear(after.carried())
                .build();
    }

    private static CarryForward<LocalDate> carriedForward(
            CarryoverPool pool, Money applied, Money additional, TrustTaxationYears years, TaxTables.MinimumTax m) {
        if (pool.claimable().isEmpty() && !additional.isPositive()) {
            return CarryForward.<LocalDate>builder()
                    .carried(Map.of())
                    .expired(Money.ZERO)
                    .build();
        }
        var available = new TreeMap<>(pool.claimable());
        if (additional.isPositive()) {
            available.merge(years.ends(), additional, Money::plus);
        }
        return CarryForward.after(
                available,
                applied,
                arose -> arose.equals(years.ends()) ? 0 : years.getYearsBefore(arose),
                m.getCarryForwardYears());
    }

    /** s. 127.5(a): the minimum amount less the special foreign tax credit, not below nil. */
    @FormLine(form = Form.T3_SCHEDULE_12, line = "12340", name = "Net minimum tax payable", precision = Precision.CENTS)
    @FormLine(form = Form.T3_SCHEDULE_12, line = "12550", name = "Federal tax payable", precision = Precision.CENTS)
    Money payable() {
        return minimumAmount.minus(specialForeignTaxCredit).atLeastZero();
    }
}
