package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import lombok.Builder;

/**
 * Net income for tax (Schedule 1): the financial statements' net income, what the Act doesn't deduct added back and
 * what it allows besides taken off, so each source's income for tax as s. 3 adds them.
 *
 * @param businessIncome     the business's income for tax (a loss negative), a working figure: what the meals' parts
 *                           leave of it is no line's, Schedule 7's DD writes it
 * @param property           each property source's income for tax
 */
@Builder(toBuilder = true)
record T2Schedule1(WorkingMoney businessIncome, PropertyIncome property, Lines lines) {

    /** s. 78(4). */
    private static final int UNPAID_REMUNERATION_DAYS = 180;

    T2Schedule1 {
        requireNonNull(businessIncome);
        requireNonNull(property);
        requireNonNull(lines);
    }

    /**
     * Each property source's income or loss is its own (Schedule 7 asks the incomes and the losses apart): the interest
     * net of the expenses and the meals of earning the investment income, the foreign income net of the foreign tax
     * deducted (s. 20(12)), the rents, the taxable dividends received, and the income from disposing of life insurance
     * policies (s. 148(1), s. 56(1)(j) Subdivision d — excluded from s. 129(4) AII, included in s. 125(7) AAII under
     * paragraph (c)(ii) and Schedule 7 line 520). The interest is a working figure, for the meals' part it's net of,
     * written by Schedule 7's lines.
     */
    @Builder(toBuilder = true)
    record PropertyIncome(WorkingMoney interest, Money foreign, Money rental, Money dividends, Money policies) {

        PropertyIncome {
            requireNonNull(interest);
            requireNonNull(foreign);
            requireNonNull(rental);
            requireNonNull(dividends);
            requireNonNull(policies);
        }

        /** The sources but the dividends, netted as s. 3(a) and (c) do. */
        WorkingMoney net() {
            return interest.plus(foreign.plus(rental).plus(policies).toWorking());
        }

        /** s. 129(6)(a): Canadian interest less deductible portions paid by associates and their disallowed expenses. */
        PropertyIncome withoutAssociatedInterest(WorkingMoney associatedNet) {
            return toBuilder().interest(interest.minus(associatedNet)).build();
        }

        /** Schedule 7 line 032 (s. 129(4)): each property source's income, excluding s. 148(1) policy gains and losses. */
        WorkingMoney incomes() {
            return interest.atLeastZero()
                    .plus(foreign.atLeastZero()
                            .plus(rental.atLeastZero())
                            .plus(dividends.atLeastZero())
                            .toWorking());
        }

        /** Schedule 7 line 715 (s. 125(7)(c)(ii)): property incomes plus s. 148(1) life insurance policy gains. */
        WorkingMoney incomesWithPolicies() {
            return incomes().plus(policies.atLeastZero().toWorking());
        }

        /** Schedule 7 line 082: each source's loss. */
        WorkingMoney losses() {
            return interest.negate()
                    .atLeastZero()
                    .plus(foreign.negate()
                            .atLeastZero()
                            .plus(rental.negate().atLeastZero())
                            .toWorking());
        }
    }

    /** Schedule 1's lines. */
    @Builder(toBuilder = true)
    public record Lines(
            @FormLine(
                    form = Form.T2_SCHEDULE_1,
                    line = "A",
                    name = "Net income (loss) after taxes and extraordinary items",
                    precision = Precision.DOLLARS)
            Money netIncomePerStatements,

            @FormLine(
                    form = Form.T2_SCHEDULE_1,
                    line = "101",
                    name = "Provision for income taxes – current",
                    precision = Precision.DOLLARS)
            Money incomeTaxes,

            @FormLine(
                    form = Form.T2_SCHEDULE_1,
                    line = "104",
                    name = "Amortization of tangible assets",
                    precision = Precision.DOLLARS)
            Money amortization,

            @FormLine(
                    form = Form.T2_SCHEDULE_1,
                    line = "111",
                    name = "Loss on disposal of assets",
                    precision = Precision.DOLLARS)
            Money lossOnDisposal,

            @FormLine(
                    form = Form.T2_SCHEDULE_1,
                    line = "112",
                    name = "Charitable donations and gifts from Schedule 2",
                    precision = Precision.DOLLARS)
            Money donations,

            @FormLine(
                    form = Form.T2_SCHEDULE_1,
                    line = "113",
                    name = "Taxable capital gains from Schedule 6",
                    precision = Precision.DOLLARS)
            Money taxableCapitalGains,

            @FormLine(
                    form = Form.T2_SCHEDULE_1,
                    line = "121",
                    name = "Non-deductible meals and entertainment expenses",
                    precision = Precision.DOLLARS)
            Money mealsAndEntertainment,

            /*
             * s. 18(1)(p)'s denied expenses of a personal services business, and the remuneration unpaid 180 days after
             * the year end (s. 78(4)).
             */
            @FormLine(
                    form = Form.T2_SCHEDULE_1,
                    line = "296",
                    name = "Total of column 2",
                    precision = Precision.DOLLARS)
            Money otherAdditions,

            @FormLine(
                    form = Form.T2_SCHEDULE_1,
                    line = "500",
                    name = "Total (lines 101 to 199)",
                    precision = Precision.DOLLARS)
            Money additions,

            @FormLine(
                    form = Form.T2_SCHEDULE_1,
                    line = "401",
                    name = "Gain on disposal of assets per financial statements",
                    precision = Precision.DOLLARS)
            Money gainOnDisposal,

            @FormLine(
                    form = Form.T2_SCHEDULE_1,
                    line = "402",
                    name = "Non-taxable dividends under section 83 from Schedule 3",
                    precision = Precision.DOLLARS)
            Money capitalDividends,

            @FormLine(
                    form = Form.T2_SCHEDULE_1,
                    line = "403",
                    name = "Capital cost allowance from Schedule 8",
                    precision = Precision.DOLLARS)
            Money capitalCostAllowance,

            @FormLine(
                    form = Form.T2_SCHEDULE_1,
                    line = "407",
                    name = "Foreign non-business tax deduction under subsection 20(12)",
                    precision = Precision.DOLLARS)
            Money foreignTaxDeduction,

            /*
             * Remuneration added back in an earlier year, paid this year (s. 78(4)), and what s. 55(2)(a) deems not a
             * dividend received: income on the statements that isn't taxable (T4012, Schedule 1: "Other deductions").
             */
            @FormLine(
                    form = Form.T2_SCHEDULE_1,
                    line = "396",
                    name = "Total of column 2",
                    precision = Precision.DOLLARS)
            Money otherDeductions,

            @FormLine(
                    form = Form.T2_SCHEDULE_1,
                    line = "510",
                    name = "Total (lines 401 to 499)",
                    precision = Precision.DOLLARS)
            Money deductions,

            @FormLine(
                    form = Form.T2_SCHEDULE_1,
                    line = "C",
                    name = "Net income (loss) for income tax purposes",
                    precision = Precision.DOLLARS)
            Money netIncome)
            implements Deflatable<Lines> {

        public Lines {
            requireNonNull(netIncomePerStatements);
            requireNonNull(incomeTaxes);
            requireNonNull(amortization);
            requireNonNull(lossOnDisposal);
            requireNonNull(donations);
            requireNonNull(taxableCapitalGains);
            requireNonNull(mealsAndEntertainment);
            requireNonNull(otherAdditions);
            requireNonNull(additions);
            requireNonNull(gainOnDisposal);
            requireNonNull(capitalDividends);
            requireNonNull(capitalCostAllowance);
            requireNonNull(foreignTaxDeduction);
            requireNonNull(otherDeductions);
            requireNonNull(deductions);
            requireNonNull(netIncome);
        }

        @Override
        public Lines deflate(Factor inflationFactor) {
            return Lines.builder()
                    .netIncomePerStatements(netIncomePerStatements.deflate(inflationFactor))
                    .incomeTaxes(incomeTaxes.deflate(inflationFactor))
                    .amortization(amortization.deflate(inflationFactor))
                    .lossOnDisposal(lossOnDisposal.deflate(inflationFactor))
                    .donations(donations.deflate(inflationFactor))
                    .taxableCapitalGains(taxableCapitalGains.deflate(inflationFactor))
                    .mealsAndEntertainment(mealsAndEntertainment.deflate(inflationFactor))
                    .otherAdditions(otherAdditions.deflate(inflationFactor))
                    .additions(additions.deflate(inflationFactor))
                    .gainOnDisposal(gainOnDisposal.deflate(inflationFactor))
                    .capitalDividends(capitalDividends.deflate(inflationFactor))
                    .capitalCostAllowance(capitalCostAllowance.deflate(inflationFactor))
                    .foreignTaxDeduction(foreignTaxDeduction.deflate(inflationFactor))
                    .otherDeductions(otherDeductions.deflate(inflationFactor))
                    .deductions(deductions.deflate(inflationFactor))
                    .netIncome(netIncome.deflate(inflationFactor))
                    .build();
        }
    }

    /**
     * @param received           the dividends received, taxable and capital, in the statements' income
     * @param foreignTaxDeducted the foreign tax deducted from its foreign income from property (s. 20(12))
     * @param dividendsDeemedGains what of its dividends received s. 55(2)(a) deems no dividend, a gain instead ((c)):
     *     the statements have them as the dividends they were, so in A, and line 396 takes them off; the gain comes in
     *     through Schedule 6 on line 113
     */
    @Builder(toBuilder = true)
    record Inputs(
            Year year,
            CorporateTaxYear corporation,
            CorporateTaxTables.Federal fed,
            T2Schedule6 gains,
            T2Schedule3 received,
            Money foreignTaxDeducted,
            Money dividendsDeemedGains) {
        Inputs {
            requireNonNull(year);
            requireNonNull(corporation);
            requireNonNull(fed);
            requireNonNull(gains);
            requireNonNull(received);
            requireNonNull(foreignTaxDeducted);
            requireNonNull(dividendsDeemedGains);
        }
    }

    static T2Schedule1 of(Inputs inputs) {
        var meals = Meals.of(inputs.corporation(), inputs.fed());
        WorkingMoney businessIncome = businessIncome(inputs.year(), inputs.corporation(), inputs.fed());
        var property = propertyIncome(inputs.corporation(), meals, inputs.received(), inputs.foreignTaxDeducted());
        WorkingMoney netIncome = businessIncome
                .plus(property.net())
                .plus(property.dividends()
                        .plus(inputs.gains().taxableCapitalGains())
                        .toWorking());
        return T2Schedule1.builder()
                .businessIncome(businessIncome)
                .property(property)
                .lines(lines(inputs, meals, netIncome))
                .build();
    }

    /** The business's income for tax, which the business limits are shared by before any return is worked out. */
    static WorkingMoney businessIncome(Year year, CorporateTaxYear c, CorporateTaxTables.Federal fed) {
        var meals = Meals.of(c, fed);
        return c.getActiveBusinessIncome()
                .plus(c.getAmortization())
                .minus(c.getCapitalCostAllowance())
                .plus(personalServicesExpensesNotAllowed(c))
                .plus(unpaidRemuneration(year, c))
                .minus(remunerationPaidLate(c))
                .toWorking()
                .minus(meals.businessDeductible());
    }

    /**
     * s. 78(4): what's unpaid on the day 180 days after the year's end is deemed not incurred as an expense in the year;
     * paid on that day, it was.
     */
    private static Money unpaidRemuneration(Year year, CorporateTaxYear c) {
        LocalDate deadline = deadline(c.taxYearEndIn(year));
        return c.getUnpaidRemuneration().stream()
                .filter(u -> u.findPaymentDate()
                        .filter(paid -> !paid.isAfter(deadline))
                        .isEmpty())
                .map(UnpaidRemuneration::getAmount)
                .collect(Money.summing());
    }

    /**
     * s. 78(4): what an earlier year's return added back, paid after that year's 180th day, is deemed incurred in the
     * year it's paid.
     */
    private static Money remunerationPaidLate(CorporateTaxYear c) {
        return c.getEarlierYearsRemunerationPaid().stream()
                .filter(e -> e.getPaymentDate()
                        .isAfter(deadline(e.findYearEnd().orElseGet(() -> c.taxYearEndIn(e.getYear())))))
                .map(EarlierYearRemuneration::getAmount)
                .collect(Money.summing());
    }

    private static LocalDate deadline(LocalDate yearEnd) {
        return yearEnd.plusDays(UNPAID_REMUNERATION_DAYS);
    }

    private static PropertyIncome propertyIncome(
            CorporateTaxYear c, Meals meals, T2Schedule3 received, Money foreignTaxDeducted) {
        var income = c.getInvestmentIncome();
        return PropertyIncome.builder()
                .interest(income.getInterest()
                        .plus(c.getSlipInterest())
                        .minus(income.getExpenses())
                        .toWorking()
                        .minus(meals.investmentDeductible()))
                .foreign(income.getForeignNonBusinessIncome().minus(foreignTaxDeducted))
                .rental(income.getRentalIncome())
                .dividends(received.taxable())
                // s. 148(1) / s. 56(1)(j) Subdivision d: excluded from s. 129(4) AII, included in s. 125(7)(c)(ii)
                // AAII.
                .policies(income.getLifeInsurancePolicyIncome())
                .build();
    }

    /**
     * Each line written in whole dollars, half up (the form's fillable copy), the totals B (line 500) and C (line 510)
     * the sums of the lines written above them and net income the written A plus B less C ("Amount A plus amount B
     * minus amount C"). The sources stay as the Act computes them: the later schedules write their own lines from them.
     *
     * @param netIncome every source's income, the taxable dividends included
     */
    private static Lines lines(Inputs inputs, Meals meals, WorkingMoney netIncome) {
        Year year = inputs.year();
        var c = inputs.corporation();
        var gains = inputs.gains();
        var received = inputs.received();
        Money foreignTaxDeducted = inputs.foreignTaxDeducted();
        Money dividendsDeemedGains = inputs.dividendsDeemedGains();
        Money incomeTaxes = c.getIncomeTaxes().roundedToDollar();
        Money amortization = c.getAmortization().roundedToDollar();
        Money disposals = disposals(c);
        Money loss = disposals.negate().atLeastZero().roundedToDollar();
        Money donations = c.getDonations().roundedToDollar();
        Money taxableCapitalGains = gains.taxableCapitalGains();
        Money mealsAndEntertainment = meals.nonDeductible().toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money otherAdditions = otherAdditions(year, c).roundedToDollar();
        Money gain = disposals.atLeastZero().roundedToDollar();
        Money capitalDividends = received.capitalReceived().roundedToDollar();
        Money capitalCostAllowance = c.getCapitalCostAllowance().roundedToDollar();
        Money foreignTaxDeduction = foreignTaxDeducted.roundedToDollar();
        Money otherDeductions =
                remunerationPaidLate(c).plus(dividendsDeemedGains).roundedToDollar();
        Money additions = incomeTaxes
                .plus(amortization)
                .plus(loss)
                .plus(donations)
                .plus(taxableCapitalGains)
                .plus(mealsAndEntertainment)
                .plus(otherAdditions);
        Money deductions = gain.plus(capitalDividends)
                .plus(capitalCostAllowance)
                .plus(foreignTaxDeduction)
                .plus(otherDeductions);
        Money netIncomePerStatements =
                statementsNetIncome(inputs, meals, netIncome).toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        return Lines.builder()
                .netIncomePerStatements(netIncomePerStatements)
                .incomeTaxes(incomeTaxes)
                .amortization(amortization)
                .lossOnDisposal(loss)
                .donations(donations)
                .taxableCapitalGains(taxableCapitalGains)
                .mealsAndEntertainment(mealsAndEntertainment)
                .otherAdditions(otherAdditions)
                .additions(additions)
                .gainOnDisposal(gain)
                .capitalDividends(capitalDividends)
                .capitalCostAllowance(capitalCostAllowance)
                .foreignTaxDeduction(foreignTaxDeduction)
                .otherDeductions(otherDeductions)
                .deductions(deductions)
                .netIncome(netIncomePerStatements.plus(additions).minus(deductions))
                .build();
    }

    /** Amount A: the statements' net income, net income for tax less what Schedule 1 adds and plus what it takes off. */
    private static WorkingMoney statementsNetIncome(Inputs inputs, Meals meals, WorkingMoney netIncome) {
        Year year = inputs.year();
        var c = inputs.corporation();
        var gains = inputs.gains();
        var received = inputs.received();
        Money foreignTaxDeducted = inputs.foreignTaxDeducted();
        Money dividendsDeemedGains = inputs.dividendsDeemedGains();
        Money disposals = disposals(c);
        Money others = disposals
                .plus(received.capitalReceived())
                .plus(c.getCapitalCostAllowance())
                .plus(foreignTaxDeducted)
                .plus(remunerationPaidLate(c))
                .plus(dividendsDeemedGains)
                .minus(c.getIncomeTaxes())
                .minus(c.getAmortization())
                .minus(c.getDonations())
                .minus(gains.taxableCapitalGains())
                .minus(otherAdditions(year, c));
        return netIncome.minus(meals.nonDeductible()).plus(others.toWorking());
    }

    /**
     * Lines 401 and 111: the gain on disposing of its assets (a loss negative) as its financial statements have it, T5
     * box 18's capital gains dividends with it.
     */
    private static Money disposals(CorporateTaxYear c) {
        return c.disposalsOnTheStatements().plus(c.getSlipCapitalGainsDividends());
    }

    private static Money otherAdditions(Year year, CorporateTaxYear c) {
        return personalServicesExpensesNotAllowed(c).plus(unpaidRemuneration(year, c));
    }

    /** s. 18(1)(p): a personal services business's expenses the Act doesn't allow, added back. */
    private static Money personalServicesExpensesNotAllowed(CorporateTaxYear c) {
        return c.carriesOnPersonalServicesBusiness()
                ? c.findPersonalServicesBusiness()
                        .map(PersonalServicesBusiness::getExpensesNotAllowed)
                        .orElse(Money.ZERO)
                : Money.ZERO;
    }

    /**
     * Food, beverages and entertainment paid (s. 67.1(1), (1.1)): what isn't deductible of them, the business's and the
     * investment income's apart. The parts are working figures (each is a share of what's paid, which the Act doesn't
     * round); line 121 writes their sum once, and the income they come off stays a working figure to the line that writes it.
     */
    @Builder(toBuilder = true)
    record Meals(
            Money businessPaid,
            WorkingMoney businessNonDeductible,
            Money investmentPaid,
            WorkingMoney investmentNonDeductible) {

        Meals {
            requireNonNull(businessPaid);
            requireNonNull(businessNonDeductible);
            requireNonNull(investmentPaid);
            requireNonNull(investmentNonDeductible);
        }

        /** Line 121: the parts' sum, unrounded. */
        WorkingMoney nonDeductible() {
            return businessNonDeductible.plus(investmentNonDeductible);
        }

        WorkingMoney businessDeductible() {
            return businessPaid.toWorking().minus(businessNonDeductible);
        }

        WorkingMoney investmentDeductible() {
            return investmentPaid.toWorking().minus(investmentNonDeductible);
        }

        static Meals of(CorporateTaxYear c, CorporateTaxTables.Federal fed) {
            Rate share = fed.getMealsAndEntertainmentDeductibleShare();
            Rate longHaulShare = fed.getLongHaulTruckDriverMealsDeductibleShare();
            Money meals = c.getMealsAndEntertainment();
            Money longHaul = c.getLongHaulTruckDriverMeals();
            Money investment = c.getInvestmentIncome().getMealsAndEntertainment();
            return Meals.builder()
                    .businessPaid(meals.plus(longHaul))
                    .businessNonDeductible(nonDeductible(meals, share).plus(nonDeductible(longHaul, longHaulShare)))
                    .investmentPaid(investment)
                    .investmentNonDeductible(nonDeductible(investment, share))
                    .build();
        }

        private static WorkingMoney nonDeductible(Money paid, Rate share) {
            return paid.toWorking().minus(paid.times(share));
        }
    }
}
