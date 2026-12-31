package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import lombok.Builder;

/**
 * Ontario's tax (Schedule 500, with the foreign tax credit of Schedule 5): the general rate on taxable income but the
 * investment income, which takes its own; the small business deduction on its small business income (the general rate
 * less the small business rate, by the days each rate applies, Taxation Act, 2007 s. 31(4)); the foreign tax credit on
 * what the federal one left, the lesser of s. 34(2) and (3) (Schedule 21's 9J on Schedule 5 line 408, whatever the tax
 * it comes off: the tax is nil at least, amount 5E). Each amount written in whole dollars, half up (its rates as
 * decimals).
 */
final class OntarioSchedule500 {

    private OntarioSchedule500() {}

    static OntarioCorporateTaxAmounts of(CorporateTaxTables.Provincial ontario, ProvincialCorporateTax.Basis basis) {
        TaxYear taxYear = basis.taxYear();
        Money businessLimit = basis.businessLimit().roundedToDollar();
        var share = basis.businessLimitShare();
        Money taxableIncome = basis.taxableIncome().roundedToDollar();
        Money smallBusinessIncome = basis.activeBusinessIncome()
                .atLeastZero()
                .roundedToDollar()
                .min(businessLimit)
                .min(basis.smallBusinessTaxable().roundedToDollar());
        Money investmentTaxed = basis.investmentIncome().min(taxableIncome.minus(smallBusinessIncome));
        Rate generalRate = ontario.getGeneralRate();
        Rate investmentRate = ontario.getInvestmentIncomeRate();
        Money basicTax = taxableIncome
                .minus(investmentTaxed)
                .toWorking()
                .times(generalRate)
                .plus(investmentTaxed.toWorking().times(investmentRate))
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        var byRate = byRate(ontario, taxYear, smallBusinessIncome);
        LocalDate split = ontario.getSmallBusinessDeductionSplit();
        Money before = written(
                byRate, taxYear, smallBusinessIncome, part -> part.from().isBefore(split));
        Money after = written(
                byRate, taxYear, smallBusinessIncome, part -> !part.from().isBefore(split));
        // s. 34(3)'s C is "foreign investment income", "income from sources in a country other than Canada" (s.
        // 34(5)): a source's income is its profit (ITA s. 9(1)), a shortfall a loss (s. 9(2)), so nil at least, as
        // Schedule 21's 9G (column 1B, "the excess of qualifying income over qualifying losses"), read as written.
        Money credit = basis.foreignTaxLeft()
                .toWorking()
                .min(basis.foreignIncome().atLeastZero().roundedToDollar().times(investmentRate))
                .atLeastZero()
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        return OntarioCorporateTaxAmounts.builder()
                .taxableIncome(taxableIncome)
                .businessLimit(share.allocated().roundedToDollar())
                .taxableCapitalReduction(share.reduction().roundedToDollar())
                .businessLimitSubtotal(share.limit().roundedToDollar())
                .domesticFactor(Rate.ONE)
                .smallBusinessIncome(smallBusinessIncome)
                .basicTax(basicTax)
                .smallBusinessDeduction(before.plus(after))
                .deductionBeforeJuly2026(before)
                .deductionAfterJune2026(after)
                .smallBusinessDeductionByRate(byRate)
                .nonBusinessForeignTaxCredit(credit)
                .deductionSplit(ontario.getSmallBusinessDeductionSplit())
                .build();
    }

    /**
     * 2M or 2N: the parts on its side of the split, each worked unrounded (the part shown at the cent is for reading),
     * written once in whole dollars.
     */
    private static Money written(
            List<OntarioCorporateTaxAmounts.DeductionPart> parts,
            TaxYear taxYear,
            Money income,
            Predicate<OntarioCorporateTaxAmounts.DeductionPart> side) {
        return parts.stream()
                .filter(side)
                .map(part -> part(income, part.rate(), part.days(), taxYear))
                .collect(WorkingMoney.summing())
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
    }

    /** The income × the period's rate × its days ÷ the year's. */
    private static WorkingMoney part(Money income, Rate rate, int days, TaxYear taxYear) {
        return income.times(rate).proRata(days, taxYear.days());
    }

    /** The deduction by the days each rate applies, none without small business income. */
    private static List<OntarioCorporateTaxAmounts.DeductionPart> byRate(
            CorporateTaxTables.Provincial ontario, TaxYear taxYear, Money income) {
        var parts = new ArrayList<OntarioCorporateTaxAmounts.DeductionPart>();
        if (!income.isPositive()) {
            return parts;
        }
        for (var period : periods(ontario, taxYear)) {
            Rate rate = ontario.getGeneralRate().minus(period.rate());
            Money amount = part(income, rate, period.days(), taxYear).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            parts.add(OntarioCorporateTaxAmounts.DeductionPart.builder()
                    .from(period.from())
                    .days(period.days())
                    .rate(rate)
                    .amount(amount)
                    .build());
        }
        return parts;
    }

    /**
     * The deduction on a dollar of small business income (s. 31(2), (4)): the general rate less each small business
     * rate, by its days in the year over the year's.
     */
    static Rate smallBusinessWorth(CorporateTaxTables.Provincial ontario, TaxYear taxYear) {
        Rate worth = Rate.ZERO;
        for (var period : periods(ontario, taxYear)) {
            worth = worth.plus(Rate.of(Ratio.of(period.days(), taxYear.days()))
                    .times(ontario.getGeneralRate().minus(period.rate())));
        }
        return worth;
    }

    @Builder(toBuilder = true)
    private record Period(LocalDate from, int days, Rate rate) {}

    private static List<Period> periods(CorporateTaxTables.Provincial ontario, TaxYear taxYear) {
        LocalDate start = taxYear.start();
        LocalDate end = taxYear.end().plusDays(1);
        var changes = ontario.getSmallBusinessRate();
        var periods = new ArrayList<Period>();
        for (int i = 0; i < changes.size(); i++) {
            LocalDate from = i == 0 ? start : max(changes.get(i).getFrom(), start);
            LocalDate to = i + 1 < changes.size() ? min(changes.get(i + 1).getFrom(), end) : end;
            if (to.isAfter(from)) {
                periods.add(Period.builder()
                        .from(from)
                        .days((int) ChronoUnit.DAYS.between(from, to))
                        .rate(changes.get(i).getRate())
                        .build());
            }
        }
        return periods;
    }

    private static LocalDate max(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDate min(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }
}
