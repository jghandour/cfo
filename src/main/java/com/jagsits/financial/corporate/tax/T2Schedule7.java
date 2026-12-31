package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.util.List;
import lombok.Builder;

/**
 * The income the small business deduction and the refundable tax read (Schedule 7): aggregate investment income (s.
 * 129(4), T2 line 440), adjusted aggregate investment income (s. 125(7)), foreign investment income and the income
 * eligible for the small business deduction (s. 125(1)(a), T2 line 400). Each line written in whole dollars, half up,
 * the totals of the written lines.
 *
 * @param activeBusinessIncome      line DD: what the business limit is shared by and the deduction is on
 * @param aggregateInvestmentIncome line 092 (T2 line 440)
 * @param adjustedAii               line 745, for next year's grind: gains before losses carried over and other than
 *                                  an active asset's, and dividends from corporations not connected with it as income
 *                                  from property, which losses from property offset
 */
@Builder(toBuilder = true)
record T2Schedule7(Money activeBusinessIncome, Money aggregateInvestmentIncome, Money adjustedAii, Lines lines) {

    T2Schedule7 {
        requireNonNull(activeBusinessIncome);
        requireNonNull(aggregateInvestmentIncome);
        requireNonNull(adjustedAii);
        requireNonNull(lines);
    }

    static T2Schedule7 of(
            CorporateTaxYear c,
            List<CorporateTaxYear> all,
            T2Schedule1 net,
            T2Schedule6 gains,
            T2TaxableIncome taxable,
            T2Schedule3 received) {
        WorkingMoney dEligible = deemedActiveBusinessIncome(c, false);
        WorkingMoney dC = deemedActiveBusinessIncome(c, true);
        var property = net.property().withoutAssociatedInterest(dEligible.plus(dC));
        Money taxableCapitalGains = gains.taxableCapitalGains();
        Money allowableCapitalLosses = gains.allowableCapitalLoss().roundedToDollar();
        Money netGains = taxableCapitalGains
                .minus(allowableCapitalLosses.plus(taxable.netCapitalLosses().deduction()))
                .atLeastZero();
        Money propertyIncome = property.incomes().toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money dividends = taxable.dividends();
        Money propertyLosses = property.losses().toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money netPropertyIncome = propertyIncome.minus(dividends);
        Money gainsAndPropertyIncome = netGains.plus(netPropertyIncome);
        Money aggregateInvestmentIncome =
                gainsAndPropertyIncome.minus(propertyLosses).atLeastZero();
        WorkingMoney adjusted =
                gains.ratedWithoutActiveAssets(c.getInvestmentIncome().getActiveAssetCapitalGains());
        Money adjustedGains = adjusted.atLeastZero().toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money adjustedLosses = adjusted.negate().atLeastZero().toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money adjustedNetGains = adjustedGains.minus(adjustedLosses).atLeastZero();
        Money adjustedPropertyIncome = property.incomesWithPolicies().toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money connected = received.taxable().minus(received.portfolio()).roundedToDollar();
        Money adjustedNetPropertyIncome = adjustedPropertyIncome.minus(connected);
        Money adjustedGainsAndPropertyIncome = adjustedNetGains.plus(adjustedNetPropertyIncome);
        Money adjustedAii = adjustedGainsAndPropertyIncome.minus(propertyLosses).atLeastZero();
        boolean personalServices = c.carriesOnPersonalServicesBusiness();
        WorkingMoney business = personalServices ? WorkingMoney.ZERO : net.businessIncome();
        Money fromDesignated = c.incomeFromPrivateCorporationsTotal()
                .toWorking()
                .min(business.atLeastZero())
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money specified = fromDesignated.min(c.businessLimitAssignedToIt(all).roundedToDollar());
        Money fromAssociatedNonCcpc = dC.atLeastZero().toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money eligible = business.plus(dEligible)
                .plus(dC.min(WorkingMoney.ZERO))
                .minus(fromDesignated.minus(specified).toWorking())
                .atLeastZero()
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money foreign = property.foreign().atLeastZero().roundedToDollar();
        return T2Schedule7.builder()
                .activeBusinessIncome(eligible)
                .aggregateInvestmentIncome(aggregateInvestmentIncome)
                .adjustedAii(adjustedAii)
                .lines(Lines.builder()
                        .taxableCapitalGains(taxableCapitalGains)
                        .allowableCapitalLosses(allowableCapitalLosses)
                        .netCapitalLossesClaimed(taxable.netCapitalLosses().deduction())
                        .netGains(netGains)
                        .propertyIncome(propertyIncome)
                        .taxableDividendsDeductible(dividends)
                        .netPropertyIncome(netPropertyIncome)
                        .gainsAndPropertyIncome(gainsAndPropertyIncome)
                        .propertyLosses(propertyLosses)
                        .aggregateInvestmentIncome(aggregateInvestmentIncome)
                        .adjustedTaxableCapitalGains(adjustedGains)
                        .adjustedAllowableCapitalLosses(adjustedLosses)
                        .adjustedNetGains(adjustedNetGains)
                        .adjustedPropertyIncome(adjustedPropertyIncome)
                        .connectedDividends(connected)
                        .adjustedNetPropertyIncome(adjustedNetPropertyIncome)
                        .adjustedGainsAndPropertyIncome(adjustedGainsAndPropertyIncome)
                        .adjustedPropertyLosses(propertyLosses)
                        .adjustedAggregateInvestmentIncome(adjustedAii)
                        .foreignPropertyIncome(foreign)
                        .foreignInvestmentIncome(foreign)
                        .personalServicesBusinessIncome(
                                (personalServices ? net.businessIncome().atLeastZero() : WorkingMoney.ZERO)
                                        .plus(property.policies().atLeastZero().toWorking())
                                        .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP))
                        .incomeFromAssociatedNonCcpcCorporations(fromAssociatedNonCcpc)
                        .incomeFromDesignatedCorporations(fromDesignated)
                        .specifiedCorporateIncome(specified)
                        .incomeEligible(eligible)
                        .build())
                .build();
    }

    /**
     * Deemed active business income from associated corporations (ITA s. 129(6)(b)): the deductible portions less
     * expenses incurred to earn them, either the SBD-eligible rows or the clause 125(1)(a)(i)(C) rows.
     */
    static WorkingMoney deemedActiveBusinessIncome(CorporateTaxYear c, boolean clauseC) {
        return c.getFromAssociatedCorporations().stream()
                .filter(row -> row.isPayerNotACcpcOrElected() == clauseC)
                .map(row -> row.getDeductiblePortion().minus(row.getExpenses()).toWorking())
                .collect(WorkingMoney.summing());
    }

    /**
     * Net deemed active business income that affects SBD-eligible income (ITA s. 125(1)(a), 129(6)): non-(C) net
     * amounts plus any net active business loss on (C) rows.
     */
    static WorkingMoney eligibleDeemedActiveBusinessIncome(CorporateTaxYear c) {
        return deemedActiveBusinessIncome(c, false)
                .plus(deemedActiveBusinessIncome(c, true).min(WorkingMoney.ZERO));
    }

    /** Schedule 7's lines, no partnership. */
    @Builder(toBuilder = true)
    public record Lines(
            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "002",
                    name = "Eligible portion of taxable capital gains for the year",
                    precision = Precision.DOLLARS)
            Money taxableCapitalGains,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "012",
                    name = "Eligible portion of allowable capital losses for the year",
                    precision = Precision.DOLLARS)
            Money allowableCapitalLosses,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "022",
                    name = "Net capital losses of previous years claimed on line 332",
                    precision = Precision.DOLLARS)
            Money netCapitalLossesClaimed,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "B",
                    name = "Line 002 minus amount A",
                    precision = Precision.DOLLARS)
            Money netGains,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "032",
                    name = "Total income from property",
                    precision = Precision.DOLLARS)
            Money propertyIncome,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "062",
                    name = "Taxable dividends deductible",
                    precision = Precision.DOLLARS)
            Money taxableDividendsDeductible,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "D",
                    name = "Subtotal (line 032 minus amount C)",
                    precision = Precision.DOLLARS)
            Money netPropertyIncome,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "E",
                    name = "Amount B plus amount D",
                    precision = Precision.DOLLARS)
            Money gainsAndPropertyIncome,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "082",
                    name = "Total losses from property",
                    precision = Precision.DOLLARS)
            Money propertyLosses,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "092",
                    name = "Amount E minus line 082",
                    precision = Precision.DOLLARS)
            Money aggregateInvestmentIncome,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "705",
                    name = "Eligible portion of taxable capital gains for the year",
                    precision = Precision.DOLLARS)
            Money adjustedTaxableCapitalGains,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "710",
                    name = "Eligible portion of allowable capital losses for the year",
                    precision = Precision.DOLLARS)
            Money adjustedAllowableCapitalLosses,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "F",
                    name = "Subtotal (line 705 minus line 710)",
                    precision = Precision.DOLLARS)
            Money adjustedNetGains,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "715",
                    name = "Total income from property",
                    precision = Precision.DOLLARS)
            Money adjustedPropertyIncome,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "730",
                    name = "Dividends from connected corporations",
                    precision = Precision.DOLLARS)
            Money connectedDividends,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "H",
                    name = "Subtotal (line 715 minus amount G)",
                    precision = Precision.DOLLARS)
            Money adjustedNetPropertyIncome,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "I",
                    name = "Amount F plus amount H",
                    precision = Precision.DOLLARS)
            Money adjustedGainsAndPropertyIncome,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "740",
                    name = "Total losses from property",
                    precision = Precision.DOLLARS)
            Money adjustedPropertyLosses,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "745",
                    name = "Adjusted aggregate investment income",
                    precision = Precision.DOLLARS)
            Money adjustedAggregateInvestmentIncome,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "019",
                    name = "Total income from property from a source outside Canada",
                    precision = Precision.DOLLARS)
            Money foreignPropertyIncome,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "079",
                    name = "Amount M minus line 069",
                    precision = Precision.DOLLARS)
            Money foreignInvestmentIncome,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "520",
                    name = "Personal services business income and other income after deducting related expenses",
                    precision = Precision.DOLLARS)
            Money personalServicesBusinessIncome,

            /* s. 125(1)(a)(i)(C): positive net s. 129(6) deemed income from non-CCPCs or s. 256(2) elected payers. */
            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "540",
                    name = "Income referred to in clause 125(1)(a)(i)(C)",
                    precision = Precision.DOLLARS)
            Money incomeFromAssociatedNonCcpcCorporations,

            /* Of the business's income, that s. 125(1)(a)(i)(B) leaves out. */
            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "615",
                    name = "Income referred to in clause 125(1)(a)(i)(B)",
                    precision = Precision.DOLLARS)
            Money incomeFromDesignatedCorporations,

            /* s. 125(7) "specified corporate income": that income up to the business limit assigned to it. */
            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "625",
                    name = "Specified corporate income",
                    precision = Precision.DOLLARS)
            Money specifiedCorporateIncome,

            @FormLine(
                    form = Form.T2_SCHEDULE_7,
                    line = "DD",
                    name = "Income eligible for the small business deduction",
                    precision = Precision.DOLLARS)
            Money incomeEligible)
            implements Deflatable<Lines> {

        public Lines {
            requireNonNull(taxableCapitalGains);
            requireNonNull(allowableCapitalLosses);
            requireNonNull(netCapitalLossesClaimed);
            requireNonNull(netGains);
            requireNonNull(propertyIncome);
            requireNonNull(taxableDividendsDeductible);
            requireNonNull(netPropertyIncome);
            requireNonNull(gainsAndPropertyIncome);
            requireNonNull(propertyLosses);
            requireNonNull(aggregateInvestmentIncome);
            requireNonNull(adjustedTaxableCapitalGains);
            requireNonNull(adjustedAllowableCapitalLosses);
            requireNonNull(adjustedNetGains);
            requireNonNull(adjustedPropertyIncome);
            requireNonNull(connectedDividends);
            requireNonNull(adjustedNetPropertyIncome);
            requireNonNull(adjustedGainsAndPropertyIncome);
            requireNonNull(adjustedPropertyLosses);
            requireNonNull(adjustedAggregateInvestmentIncome);
            requireNonNull(foreignPropertyIncome);
            requireNonNull(foreignInvestmentIncome);
            requireNonNull(personalServicesBusinessIncome);
            requireNonNull(incomeFromAssociatedNonCcpcCorporations);
            requireNonNull(incomeFromDesignatedCorporations);
            requireNonNull(specifiedCorporateIncome);
            requireNonNull(incomeEligible);
        }

        @Override
        public Lines deflate(Factor f) {
            return Lines.builder()
                    .taxableCapitalGains(taxableCapitalGains.deflate(f))
                    .allowableCapitalLosses(allowableCapitalLosses.deflate(f))
                    .netCapitalLossesClaimed(netCapitalLossesClaimed.deflate(f))
                    .netGains(netGains.deflate(f))
                    .propertyIncome(propertyIncome.deflate(f))
                    .taxableDividendsDeductible(taxableDividendsDeductible.deflate(f))
                    .netPropertyIncome(netPropertyIncome.deflate(f))
                    .gainsAndPropertyIncome(gainsAndPropertyIncome.deflate(f))
                    .propertyLosses(propertyLosses.deflate(f))
                    .aggregateInvestmentIncome(aggregateInvestmentIncome.deflate(f))
                    .adjustedTaxableCapitalGains(adjustedTaxableCapitalGains.deflate(f))
                    .adjustedAllowableCapitalLosses(adjustedAllowableCapitalLosses.deflate(f))
                    .adjustedNetGains(adjustedNetGains.deflate(f))
                    .adjustedPropertyIncome(adjustedPropertyIncome.deflate(f))
                    .connectedDividends(connectedDividends.deflate(f))
                    .adjustedNetPropertyIncome(adjustedNetPropertyIncome.deflate(f))
                    .adjustedGainsAndPropertyIncome(adjustedGainsAndPropertyIncome.deflate(f))
                    .adjustedPropertyLosses(adjustedPropertyLosses.deflate(f))
                    .adjustedAggregateInvestmentIncome(adjustedAggregateInvestmentIncome.deflate(f))
                    .foreignPropertyIncome(foreignPropertyIncome.deflate(f))
                    .foreignInvestmentIncome(foreignInvestmentIncome.deflate(f))
                    .personalServicesBusinessIncome(personalServicesBusinessIncome.deflate(f))
                    .incomeFromAssociatedNonCcpcCorporations(incomeFromAssociatedNonCcpcCorporations.deflate(f))
                    .incomeFromDesignatedCorporations(incomeFromDesignatedCorporations.deflate(f))
                    .specifiedCorporateIncome(specifiedCorporateIncome.deflate(f))
                    .incomeEligible(incomeEligible.deflate(f))
                    .build();
        }
    }
}
