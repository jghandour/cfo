package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Fraction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/**
 * reference/tax/corporate/{year}/federal.json and the payment rules; each province's file is its
 * ProvincialCorporateTax's (in the {@link Provincial} shape). Later years use the same tables (rates in effect at year
 * end).
 */
@SuppressWarnings("ClassCanBeRecord")
@Builder(toBuilder = true)
record CorporateTaxTables(Federal federal, Payments payments) {

    CorporateTaxTables {
        requireNonNull(federal);
        requireNonNull(payments);
    }

    static CorporateTaxTables of(Federal federal, Payments payments) {
        return CorporateTaxTables.builder().federal(federal).payments(payments).build();
    }

    /**
     * The federal limit after the greater of the taxable-capital grind (straight line between its bounds) and the
     * passive-income grind (s. 125(5.1)), a group's working figure before it's allocated.
     */
    WorkingMoney federalBusinessLimit(Money adjustedAggregateInvestmentIncome, Money taxableCapital) {
        Money limit = federal.getBusinessLimit();
        var capital = federal.getBusinessLimitGrinds().getTaxableCapital();
        WorkingMoney taxableCapitalReduction = limit.proRata(
                taxableCapital.minus(capital.getFrom()).atLeastZero(),
                capital.getTo().minus(capital.getFrom()));
        return limit.toWorking()
                .minus(taxableCapitalReduction.max(passiveIncomeReduction(
                        limit.toWorking()::times, passiveIncomeOverThreshold(adjustedAggregateInvestmentIncome))))
                .atLeastZero();
    }

    /**
     * s. 125(5.1)'s A as a grind reads it: its exact share {@code fraction} of it, worked in one pro rata with the
     * fraction A is itself made of (s. 125(5)(b)'s days), so E and G are the Act's figures to the dollar, A never held
     * at the working scale first (a G exactly half a dollar from the dollar came out under it).
     */
    @FunctionalInterface
    interface Limit {
        WorkingMoney share(Ratio fraction);
    }

    /**
     * T2 page 4's E: {@code limit} (s. 125(5.1)'s A) × line 415 ÷ the large corporation amount at the grind's top
     * ($90,000, s. 125(5.1)(a)), written in dollars.
     */
    Money taxableCapitalReduction(Limit limit, Money largeCorporationAmount) {
        var grind = federal.getBusinessLimitGrinds().getTaxableCapital();
        return limit.share(Ratio.of(
                        largeCorporationAmount,
                        grind.getTo().minus(grind.getFrom()).times(grind.getLargeCorporationRate())))
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
    }

    /** T2 page 4's F: the adjusted aggregate investment income over the threshold. */
    Money passiveIncomeOverThreshold(Money adjustedAggregateInvestmentIncome) {
        return adjustedAggregateInvestmentIncome
                .minus(federal.getBusinessLimitGrinds().getPassiveIncome().getThreshold())
                .atLeastZero();
    }

    /** T2 page 4's G: the passive income's grind of {@code limit} (s. 125(5.1)(b)), on F; it may be more than C. */
    WorkingMoney passiveIncomeReduction(Limit limit, Money overThreshold) {
        var passive = federal.getBusinessLimitGrinds().getPassiveIncome();
        return limit.share(Ratio.of(overThreshold.times(passive.getReductionFactor()), passive.getBusinessLimitBase()));
    }

    @Value
    @Builder
    static class Federal implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        PartI partI;
        Money businessLimit;
        Grinds businessLimitGrinds;
        InvestmentIncome investmentIncome;
        /** 38 1/3% (s. 129(1)). */
        Fraction dividendRefundRate;
        /** 38 1/3% (s. 186(1)(a)). */
        Fraction partIVTaxRate;
        /** Part III.1 tax on an excessive eligible dividend designation (s. 185.1(1)(a)). */
        Rate partIII1TaxRate;
        /** Its further rate on a designation made to raise the GRIP artificially (s. 185.1(1)(b)). */
        Rate partIII1ArtificialTaxRate;
        /** Part III tax on a capital dividend past the CDA (s. 184(2)). */
        Rate partIIITaxRate;

        Grip grip;
        CapitalDividendAccount capitalDividendAccount;
        Donations donations;
        /** What's deductible of food, beverages and entertainment paid (ITA s. 67.1(1)). */
        Rate mealsAndEntertainmentDeductibleShare;
        /** What's deductible of its long-haul truck drivers' food and beverages (s. 67.1(1.1)). */
        Rate longHaulTruckDriverMealsDeductibleShare;
        /** Share of a wound-up subsidiary's property taken as "all or substantially all" (ITR s. 5301(6)). */
        Fraction substantiallyAllPropertyShare;
    }

    /** Gifts to charities (ITA s. 110.1(1)(a)): deducted up to a share of net income, the rest carried forward. */
    @Value
    @Builder
    static class Donations {
        Rate netIncomeLimitShare;
        int carryForwardYears;
    }

    /** Part I's rates by the T2's lines (ITA s. 123, 124, 125, 123.4, 123.3). */
    @Value
    @Builder
    static class PartI {
        /** On taxable income (s. 123(1)). */
        Rate rate;
        /** Federal abatement on taxable income earned in a province (s. 124(1)). */
        Rate abatementRate;
        /** On the income eligible for the small business deduction (s. 125(1.1)). */
        Rate smallBusinessDeductionRate;
        /** On full rate taxable income (s. 123.4(2)). */
        Rate generalReductionRate;
        /** A CCPC's, on aggregate investment income (s. 123.3). */
        Fraction additionalRefundableTaxRate;
        /** A personal services business's added tax on its taxable income from it (s. 123.5). */
        Rate personalServicesRate;
    }

    @Value
    @Builder
    static class Grinds {
        TaxableCapital taxableCapital;
        PassiveIncome passiveIncome;
    }

    @Value
    @Builder
    static class TaxableCapital {
        Money from;
        Money to;
        /** s. 125(5.1)(a)'s B on the capital past the grind's start: T2 line 415, the large corporation amount. */
        Rate largeCorporationRate;
    }

    @Value
    @Builder
    static class PassiveIncome {
        Money threshold;
        Factor reductionFactor;
        /** The divisor of the passive-income grind (s. 125(5.1)(b)). */
        Money businessLimitBase;

        /**
         * Where G takes the whole limit, whatever the limit (s. 125(5.1)(b): D/$500,000 × 5(E − $50,000) is D at
         * E = $50,000 + $500,000 / 5).
         */
        Money eliminatedAt() {
            return threshold.plus(
                    businessLimitBase.dividedBy(reductionFactor).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        }
    }

    @Value
    @Builder
    static class InvestmentIncome {
        /** 30 2/3% (s. 129(4) "non-eligible refundable dividend tax on hand" (a)). */
        Fraction refundableRate;
        /** A foreign tax credit above this share of foreign investment income reduces the refundable portion. */
        Rate foreignIncomeAllowanceRate;
        /** The foreign tax credit ÷ this comes off taxable income in the refundable portion's second limit. */
        Fraction foreignTaxCreditDivisorRate;
    }

    @Value
    @Builder
    static class Grip {
        Rate generalRateIncomeShare;
    }

    @Value
    @Builder
    static class CapitalDividendAccount {
        Rate capitalGainsNonTaxableShare;
    }

    @Value
    @Builder
    static class Provincial implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        Rate generalRate;
        List<DatedRate> smallBusinessRate;
        LocalDate smallBusinessDeductionSplit;
        Money businessLimit;
        Rate investmentIncomeRate;
        boolean passiveIncomeGrindApplies;
    }

    @Value
    @Builder
    static class DatedRate {
        LocalDate from;
        Rate rate;
    }

    /** reference/tax/corporate/payments/federal.json: instalments and the balance-due day. */
    @Value
    @Builder
    static class Payments implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        Instalments instalments;
        BalanceDue balanceDue;
        Filing filing;
    }

    /**
     * reference/tax/corporate/payments/{province}.json: what a province's own Act sets of the instalments its tax is paid
     * by, in the same shape as the federal file's.
     */
    @Value
    @Builder
    static class ProvincialPayments implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        ProvincialInstalmentRules instalments;
    }

    /** The province's instalment rules: threshold and penalty under its Act. */
    @Value
    @Builder
    static class ProvincialInstalmentRules {
        Money threshold;
        Penalty penalty;
    }

    @Value
    @Builder
    static class Filing {
        int monthsAfterYearEnd;
        Money t1135Threshold;
        int t5DiscontinuanceDays;
        MonthDay individualFilingDue;
    }

    @Value
    @Builder
    static class Instalments {
        Money threshold;
        Rate arrearsRateAddition;
        Quarterly quarterly;
        Penalty penalty;
    }

    /** Penalty for late or deficient instalments (ITA s. 163.1 and provincial equivalents). */
    @Value
    @Builder
    static class Penalty {
        Rate rate;
        Money threshold;
        Rate noInstalmentInterestShare;
    }

    @Value
    @Builder
    static class Quarterly {
        Money taxableIncomeLimit;
        Money taxableCapitalLimit;
    }

    @Value
    @Builder
    static class BalanceDue {
        int monthsAfterYearEnd;
        int smallCcpcMonthsAfterYearEnd;
    }
}
