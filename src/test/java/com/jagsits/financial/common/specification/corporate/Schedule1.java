package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.util.List;
import lombok.Builder;

/** Schedule 1: net income for tax from the financial statements' (T4012 chapter 2; ITA ss. 3, 9, 38, 67.1). */
public final class Schedule1 {

    private Schedule1() {}

    /**
     * Schedule 1's lines, in dollars.
     *
     * @param sources the year's income by source as ITA s. 3 adds it, which the later schedules read
     * @param roundedAway what writing each line to the dollar added to net income (the foreign tax deduction's, already the source's own): the written A plus the written
     *     additions less the written deductions, less the same of the lines' unrounded figures
     */
    @Form("SCHEDULE_1")
    @Builder(toBuilder = true)
    public record Lines(
            @Line("A") BigDecimal netIncomePerStatements,
            @Line("101") BigDecimal incomeTaxes,
            @Line("104") BigDecimal amortization,
            @Line("111") BigDecimal lossOnDisposal,
            @Line("112") BigDecimal donations,
            @Line("113") BigDecimal taxableCapitalGains,
            @Line("121") BigDecimal mealsAndEntertainment,
            @Line("296") BigDecimal otherAdditions,
            @Line("500") BigDecimal additions,
            @Line("401") BigDecimal gainOnDisposal,
            @Line("402") BigDecimal capitalDividends,
            @Line("403") BigDecimal capitalCostAllowance,
            @Line("407") BigDecimal foreignTaxDeduction,
            @Line("396") BigDecimal otherDeductions,
            @Line("510") BigDecimal deductions,
            @Line("C") BigDecimal netIncome,
            Sources sources,
            BigDecimal roundedAway) {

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
            requireNonNull(sources);
            requireNonNull(roundedAway);
        }

        /** ITA s. 3(e), (f): the year's income, nil when line C is a loss. */
        public BigDecimal income() {
            return Amounts.nil(netIncome);
        }
    }

    /**
     * The year's income by source, each as the Act computes it.
     *
     * @param businessIncome          the business's income for tax (a loss negative): active business income, or a
     *                                personal services business's when {@code personalServicesBusiness}
     * @param propertyIncome          each property source's income, the losses left out: interest net of its expenses,
     *                                the foreign income, the rents and the taxable dividends (Schedule 7 line 032)
     * @param policyIncome            s. 148(1) / s. 56(1)(j) life insurance policy disposition gains (excluded from
     *                                Schedule 7 line 032/092; included in line 715 AAII under s. 125(7)(c)(ii) and
     *                                line 520)
     * @param propertyLosses          each property source's loss (Schedule 7 line 082)
     * @param interestIncome          the Canadian interest source before s. 129(6) (interest plus T5 interest less
     *                                investmentExpenses)
     * @param foreignPropertyIncome   of {@code propertyIncome}, from the other country (Schedule 7 line 019)
     * @param taxableDividends        the taxable dividends received, every one deductible under ITA s. 112(1)
     * @param connectedDividends      of {@code taxableDividends}, those from connected corporations
     * @param taxableCapitalGains     ITA s. 3(b): the year's taxable capital gains less its allowable capital losses,
     *                                nil at least: Schedule 6's R
     * @param allowableCapitalLosses  ITA s. 3(b)(ii)'s excess over the gains: the rate × Schedule 6's Q
     * @param capitalLoss             the year's capital losses less its gains, in full: Schedule 6's Q (Schedule 4
     *                                line 210)
     */
    @Builder(toBuilder = true)
    public record Sources(
            BigDecimal businessIncome,
            boolean personalServicesBusiness,
            BigDecimal propertyIncome,
            BigDecimal policyIncome,
            BigDecimal propertyLosses,
            BigDecimal interestIncome,
            BigDecimal foreignPropertyIncome,
            BigDecimal taxableDividends,
            BigDecimal connectedDividends,
            BigDecimal taxableCapitalGains,
            BigDecimal allowableCapitalLosses,
            BigDecimal capitalLoss,
            BigDecimal inclusionRate) {

        public Sources {
            requireNonNull(businessIncome);
            requireNonNull(propertyIncome);
            requireNonNull(policyIncome);
            requireNonNull(propertyLosses);
            requireNonNull(interestIncome);
            requireNonNull(foreignPropertyIncome);
            requireNonNull(taxableDividends);
            requireNonNull(connectedDividends);
            requireNonNull(taxableCapitalGains);
            requireNonNull(allowableCapitalLosses);
            requireNonNull(capitalLoss);
            inclusionRate = inclusionRate == null ? CorporateTaxLaw.INCLUSION_RATE : inclusionRate;
        }
    }

    /**
     * Each line as the filer writes it, in dollars ({@link Amounts#line}); amount B (line 500) and C (line 510) the sums
     * of the lines written above them, and net income the written A plus B less C ("Amount A plus amount B minus amount
     * C"). The sources stay as the Act computes them: the later schedules write their own lines from them.
     */
    public static Lines of(CorporateTaxCase c) {
        return of(c, Schedule6.of(c));
    }

    /** {@link #of(CorporateTaxCase)} on the year's Schedule 6. */
    public static Lines of(CorporateTaxCase c, Schedule6.Lines schedule6) {
        var s = c.statements();
        Sources sources = sources(c, schedule6);
        // Lines 111 and 401 and amount A take the statements' gain or loss on disposal (T5 box 18 written with it);
        // line 113 Schedule 6's, the Act's.
        BigDecimal totalGains = s.disposalsOnTheStatements().add(c.slipCapitalGainsDividends());
        BigDecimal totalInterest = s.interest().add(c.slipInterest());
        BigDecimal gainExact = Amounts.nil(totalGains);
        BigDecimal lossExact = Amounts.nil(totalGains.negate());
        BigDecimal capitalDividendsExact = dividends(c, CorporateTaxCase.DividendType.CAPITAL);
        BigDecimal netIncomePerStatementsExact = Amounts.sum(
                        s.businessIncome(),
                        totalInterest,
                        s.investmentExpenses().negate(),
                        s.foreignNonBusinessIncome(),
                        s.rentalIncome(),
                        sources.taxableDividends(),
                        capitalDividendsExact,
                        totalGains,
                        Amounts.sum(s.policyIncomes()),
                        s.dividendsDeemedGains())
                .subtract(s.incomeTaxes());
        BigDecimal mealsExact = nonDeductibleMeals(s);
        BigDecimal otherAdditionsExact = deniedPersonalServicesExpenses(c).add(unpaidRemuneration(c));
        // Line 396: the dividends s. 55(2) makes gains, in A as the statements book them, not income as dividends
        // (T4012:
        // "items included in income that are not taxable"); their gain is line 113's.
        BigDecimal otherDeductionsExact = remunerationPaidLate(c).add(s.dividendsDeemedGains());
        BigDecimal gain = Amounts.line(gainExact);
        BigDecimal loss = Amounts.line(lossExact);
        BigDecimal capitalDividends = Amounts.line(capitalDividendsExact);
        BigDecimal netIncomePerStatements = Amounts.line(netIncomePerStatementsExact);
        BigDecimal incomeTaxes = Amounts.line(s.incomeTaxes());
        BigDecimal amortization = Amounts.line(s.amortization());
        BigDecimal donations = Amounts.line(s.donations());
        BigDecimal taxableCapitalGains = Amounts.line(sources.taxableCapitalGains());
        BigDecimal meals = Amounts.line(mealsExact);
        BigDecimal otherAdditions = Amounts.line(otherAdditionsExact);
        BigDecimal capitalCostAllowance = Amounts.line(s.capitalCostAllowance());
        BigDecimal foreignTaxDeduction = foreignTaxDeduction(c);
        BigDecimal otherDeductions = Amounts.line(otherDeductionsExact);
        BigDecimal roundedAway = Amounts.sum(
                netIncomePerStatements.subtract(netIncomePerStatementsExact),
                incomeTaxes.subtract(s.incomeTaxes()),
                amortization.subtract(s.amortization()),
                loss.subtract(lossExact),
                donations.subtract(s.donations()),
                taxableCapitalGains.subtract(sources.taxableCapitalGains()),
                meals.subtract(mealsExact),
                otherAdditions.subtract(otherAdditionsExact),
                gainExact.subtract(gain),
                capitalDividendsExact.subtract(capitalDividends),
                s.capitalCostAllowance().subtract(capitalCostAllowance),
                otherDeductionsExact.subtract(otherDeductions));
        BigDecimal additions =
                Amounts.sum(incomeTaxes, amortization, loss, donations, taxableCapitalGains, meals, otherAdditions);
        BigDecimal deductions =
                Amounts.sum(gain, capitalDividends, capitalCostAllowance, foreignTaxDeduction, otherDeductions);
        return Lines.builder()
                .netIncomePerStatements(netIncomePerStatements)
                .incomeTaxes(incomeTaxes)
                .amortization(amortization)
                .lossOnDisposal(loss)
                .donations(donations)
                .taxableCapitalGains(taxableCapitalGains)
                .mealsAndEntertainment(meals)
                .otherAdditions(otherAdditions)
                .additions(additions)
                .gainOnDisposal(gain)
                .capitalDividends(capitalDividends)
                .capitalCostAllowance(capitalCostAllowance)
                .foreignTaxDeduction(foreignTaxDeduction)
                .otherDeductions(otherDeductions)
                .deductions(deductions)
                .netIncome(netIncomePerStatements.add(additions).subtract(deductions))
                .sources(sources)
                .roundedAway(roundedAway)
                .build();
    }

    /**
     * Each property source's income or loss is its own: the interest (with its expenses), the foreign income, the rents
     * and the dividends. ITA s. 3 nets them all the same; Schedule 7 asks the incomes (line 032) and the losses (082)
     * apart.
     */
    private static Sources sources(CorporateTaxCase c, Schedule6.Lines schedule6) {
        var s = c.statements();
        BigDecimal taxableDividends = dividends(c, CorporateTaxCase.DividendType.ELIGIBLE)
                .add(dividends(c, CorporateTaxCase.DividendType.NON_ELIGIBLE));
        BigDecimal interestIncome = s.interest().add(c.slipInterest()).subtract(s.investmentExpenses());
        BigDecimal foreign = s.foreignNonBusinessIncome().subtract(foreignTaxDeduction(c));
        var property = List.of(interestIncome, foreign, s.rentalIncome(), taxableDividends);
        BigDecimal incomes = BigDecimal.ZERO;
        BigDecimal losses = BigDecimal.ZERO;
        for (BigDecimal source : property) {
            incomes = incomes.add(Amounts.nil(source));
            losses = losses.add(Amounts.nil(source.negate()));
        }
        BigDecimal policyIncome =
                Amounts.sum(s.policyIncomes().stream().map(Amounts::nil).toList());
        return Sources.builder()
                .businessIncome(businessIncome(c))
                .personalServicesBusiness(c.personalServices().personalServicesBusiness())
                .propertyIncome(incomes)
                .policyIncome(policyIncome)
                .propertyLosses(losses)
                .interestIncome(interestIncome)
                .foreignPropertyIncome(Amounts.nil(foreign))
                .taxableDividends(taxableDividends)
                .connectedDividends(Amounts.sum(c.dividendsReceived().stream()
                        .filter(d -> d.taxable() && d.connected())
                        .map(CorporateTaxCase.DividendReceived::amount)
                        .toList()))
                .taxableCapitalGains(schedule6.taxableCapitalGains())
                .allowableCapitalLosses(schedule6.allowableCapitalLosses())
                .capitalLoss(schedule6.totalCapitalLosses())
                .inclusionRate(schedule6.inclusionRate())
                .build();
    }

    /**
     * Line 407: s. 20(12)'s deduction "in computing the income ... from a business or property", the foreign property's
     * here, so its source's income is net of it; the claim as written on the line, in dollars.
     */
    public static BigDecimal foreignTaxDeduction(CorporateTaxCase c) {
        return Amounts.line(c.foreignTaxDeduction());
    }

    /** ITA s. 9: the books' income with what Schedule 1 adds back to the business and takes off it. */
    private static BigDecimal businessIncome(CorporateTaxCase c) {
        var s = c.statements();
        return Amounts.sum(
                        s.businessIncome(),
                        s.amortization(),
                        s.donations(),
                        nonDeductibleMeals(s),
                        deniedPersonalServicesExpenses(c),
                        unpaidRemuneration(c))
                .subtract(s.capitalCostAllowance())
                .subtract(remunerationPaidLate(c));
    }

    /**
     * ITA s. 78(4): remuneration "unpaid on the day that is 180 days after the end of the taxation year" is deemed not
     * incurred in the year (added back among line 296's other additions), and incurred in the year it's paid (line
     * 396's other deductions, {@code remunerationPaidLate}). Reading: one paid on that day isn't unpaid on it.
     */
    private static BigDecimal unpaidRemuneration(CorporateTaxCase c) {
        var deadline = c.taxYearEnd().plusDays(180);
        return Amounts.sum(c.statements().unpaidRemuneration().stream()
                .filter(u -> u.paid() == null || u.paid().isAfter(deadline))
                .map(CorporateTaxCase.UnpaidRemuneration::amount)
                .toList());
    }

    /**
     * ITA s. 78(4): remuneration of an earlier year paid after the 180th day after that year's end is incurred in the
     * year it's paid (line 396).
     */
    private static BigDecimal remunerationPaidLate(CorporateTaxCase c) {
        return Amounts.sum(c.statements().earlierYearsRemunerationPaid().stream()
                .filter(e -> e.paid().isAfter(e.yearEnd().plusDays(180)))
                .map(CorporateTaxCase.EarlierYearRemuneration::amount)
                .toList());
    }

    /** Line 121: what s. 67.1(1) and (1.1) don't deem paid. */
    private static BigDecimal nonDeductibleMeals(CorporateTaxCase.Statements s) {
        return Amounts.times(s.mealsAndEntertainment(), BigDecimal.ONE.subtract(CorporateTaxLaw.MEALS_DEDUCTIBLE))
                .add(Amounts.times(
                        s.longHaulTruckDriverMeals(),
                        BigDecimal.ONE.subtract(CorporateTaxLaw.LONG_HAUL_MEALS_DEDUCTIBLE)));
    }

    /** s. 18(1)(p), added back among line 296's other additions (T4012: "Any expenses denied"). */
    private static BigDecimal deniedPersonalServicesExpenses(CorporateTaxCase c) {
        return c.personalServices().personalServicesBusiness()
                ? c.statements().deniedPersonalServicesExpenses()
                : BigDecimal.ZERO;
    }

    private static BigDecimal dividends(CorporateTaxCase c, CorporateTaxCase.DividendType type) {
        return Amounts.sum(c.dividendsReceived().stream()
                .filter(d -> d.type() == type)
                .map(CorporateTaxCase.DividendReceived::amount)
                .toList());
    }
}
