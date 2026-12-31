package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.oas.GisCalculator;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import com.jagsits.financial.personal.benefit.oas.ProvincialGisSupplement;
import java.time.Year;
import java.time.YearMonth;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * What a statement filed for the half expects of the current year: the GIS, the Allowances and the province's top-up of
 * each month as paid so far, the applicant's in the half as the response tried pays them, the rest as their half asked
 * again (on its base year, without statements of estimated income); and a year's return as though without the salary
 * that ceased and without pension income, the pay of the salaries that go on its employment lines, from which the
 * province's statement works its employment and other income (OAS Act s. 2 "income"): the current year's, not yet
 * run, from the last year run's.
 */
@RequiredArgsConstructor
final class GisExpected implements EstimatedIncomes.Expected {

    /** A year with no return filed: no income. */
    private static final GisRequest.BaseYearReturn NIL_RETURN = GisRequest.BaseYearReturn.builder()
            .netIncome(Money.ZERO)
            .netIncomeWithoutEmploymentBusinessOrPension(Money.ZERO)
            .build();

    private final BenefitSchedule.Inputs inputs;
    private final PersonId applicant;
    private final YearMonth half;
    private final GisCalculator.@Nullable GisResponse response;
    private final GisYear year;

    @Override
    public Money supplements(PersonId id, YearMonth month) {
        var paid = year.paid.get(GisYear.PersonMonth.of(id, month));
        if (paid != null) {
            return paid;
        }
        if (response != null && id.equals(applicant) && !month.isBefore(half) && month.isBefore(half.plusMonths(6))) {
            return GisYear.received(response.month(month));
        }
        return askedAgain(id, month).map(r -> GisYear.received(r.month(month))).orElse(Money.ZERO);
    }

    @Override
    public Money provincialSupplement(PersonId id, YearMonth month) {
        var paid = year.paidProvincially.get(GisYear.PersonMonth.of(id, month));
        if (paid != null) {
            return paid;
        }
        if (response != null && id.equals(applicant) && !month.isBefore(half) && month.isBefore(half.plusMonths(6))) {
            return response.month(month).provincialSupplement();
        }
        return askedAgain(id, month)
                .map(r -> r.month(month).provincialSupplement())
                .orElse(Money.ZERO);
    }

    /**
     * The year's return as though without the salary that ceased and without pension income, its employment lines the
     * scheduled pay of the salaries that go on, as the personal tax calculator works it (a loss set against that pay,
     * ITA s. 3(d); the enhanced CPP on it deducted, s. 60(e.1); the dividend tax credit it leaves unused): for a year
     * that has run, its return worked again so (TaxAtYearEnd.WithoutPension, or with only that pay where none was
     * recorded); for the year being projected, the last year run's return with only that pay (a convention: the filer's
     * estimate of what the year hasn't brought yet), the last year's factor on the unused dividend tax credit with it.
     */
    @Override
    public ProvincialGisSupplement.YearReturn asThough(PersonId id, Year estimated, @Nullable IncomeId ceased) {
        var incomes = inputs.estimatedIncomes();
        var scheduled = incomes.scheduledIncome(id, estimated);
        var goesOn = scheduled.map(s -> s.payBut(ceased)).orElse(EstimatedIncomes.Pay.NONE);
        if (!estimated.isBefore(inputs.year())) {
            return onlyPay(id, inputs.year().minusYears(1), goesOn);
        }
        var returns = incomes.withoutPension(id, estimated);
        if (returns.isEmpty()) {
            return onlyPay(id, estimated, goesOn);
        }
        return withPay(withoutEmployment(id, estimated, returns.get().without(ceased)), goesOn, Money.ZERO);
    }

    /**
     * The year's return with only {@code pay} for employment and no pension income, as the calculator works it. The
     * year has always run: a statement is tried only on a base year's return the projection ran (GisRequests,
     * EstimatedIncomes), and the last year run is after it or it.
     */
    private ProvincialGisSupplement.YearReturn onlyPay(PersonId id, Year run, EstimatedIncomes.Pay pay) {
        var key = GisYear.WithPay.builder().person(id).year(run).pay(pay).build();
        var asThough = year.withPayCache.get(key);
        if (asThough == null) {
            asThough = inputs.estimatedIncomes().withPay(id, run, pay);
            year.withPayCache.put(key, asThough);
        }
        var worked =
                asThough.orElseThrow(() -> new IllegalStateException("%s's %s return wasn't run".formatted(id, run)));
        return withPay(withoutEmployment(id, run, worked), pay, Money.ZERO);
    }

    /**
     * The return with {@code added} on its net income as though without employment or pension income, as its net
     * income, and the pay as its employment income, EI premiums and CPP contributions.
     */
    private static ProvincialGisSupplement.YearReturn withPay(
            ProvincialGisSupplement.YearReturn without, EstimatedIncomes.Pay pay, Money added) {
        var filed = without.filed();
        return without.toBuilder()
                .filed(filed.toBuilder()
                        .netIncome(filed.getNetIncomeWithoutEmploymentBusinessOrPension()
                                .plus(added))
                        .netIncomeWithoutEmploymentBusinessOrPension(null)
                        .unusedDividendTaxCredit(filed.getUnusedDividendTaxCreditWithoutEmploymentBusinessOrPension())
                        .unusedDividendTaxCreditWithoutEmploymentBusinessOrPension(Money.ZERO)
                        .employmentIncome(pay.gross())
                        .eiPremiums(pay.eiPremiums())
                        .cppContributions(pay.cppContributions())
                        .enhancedCppContributions(pay.enhancedCppContributions())
                        .build())
                .build();
    }

    /**
     * The return of a year that has run as though without any employment or pension income, as the calculator works
     * out (c) from it, or the as-though return given (its pay then still in it). A year with no return, a nil one.
     */
    private ProvincialGisSupplement.YearReturn withoutEmployment(
            PersonId id, Year run, TaxAtYearEnd.@Nullable AsFiled asThough) {
        var key = GisYear.OtherIncome.builder()
                .person(id)
                .year(run)
                .asThough(asThough)
                .build();
        var known = year.otherIncomeReturnsCache.get(key);
        if (known == null) {
            known = inputs.baseYearIncomes()
                    .gisCalendarYear(id, run)
                    .map(r -> asThough == null
                            ? withoutEmploymentBusinessOrPension(r)
                            : r.toBuilder()
                                    .netIncomeWithoutEmploymentBusinessOrPension(asThough.netIncome())
                                    .unusedDividendTaxCreditWithoutEmploymentBusinessOrPension(
                                            asThough.unusedDividendTaxCredit())
                                    .oasPension(Money.ZERO)
                                    .netFederalSupplements(Money.ZERO)
                                    .build())
                    .orElse(NIL_RETURN);
            year.otherIncomeReturnsCache.put(key, known);
        }
        return ProvincialGisSupplement.YearReturn.builder()
                .year(run)
                .filed(known)
                .build();
    }

    /** The return as filed, its as-though lines its own where it gives none (OAS Act s. 14(2)(c)'s base year). */
    private static GisRequest.BaseYearReturn withoutEmploymentBusinessOrPension(GisRequest.BaseYearReturn filed) {
        return filed.findNetIncomeWithoutEmploymentBusinessOrPension().isPresent()
                ? filed
                : filed.toBuilder()
                        .netIncomeWithoutEmploymentBusinessOrPension(filed.getNetIncome())
                        .unusedDividendTaxCreditWithoutEmploymentBusinessOrPension(filed.getUnusedDividendTaxCredit())
                        .build();
    }

    /**
     * The person's half asked again, on its base year, their facts and their spouse's, without statements of estimated
     * income.
     */
    private Optional<GisCalculator.GisResponse> askedAgain(PersonId id, YearMonth month) {
        var first = GisYear.half(month);
        var key = GisYear.PersonMonth.of(id, first);
        var known = year.askedAgainCache.get(key);
        if (known != null) {
            return known;
        }
        var spouse = inputs.events().findSpouse(id, inputs.year()).orElse(null);
        known = GisRequests.request(inputs, id, spouse, first, null)
                .map(r -> year.answer(r.month(first)
                        .prices(InflationIndexRequest.of(inputs.inflation()))
                        .build()));
        year.askedAgainCache.put(key, known);
        return known;
    }
}
