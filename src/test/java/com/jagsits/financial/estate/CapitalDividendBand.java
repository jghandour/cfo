package com.jagsits.financial.estate;

import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.personal.tax.PensionSplitting;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import java.math.BigDecimal;
import java.util.List;
import java.util.function.Function;

/**
 * The most the line 100 convention's band can be on a request (CapitalDividendsChosen: no line 100 leaves the heirs
 * more than the election by more than it), for the tests to hold the election to its promise. The
 * filing's noise is the request's own, as {@link DefaultSharesAtDeathCalculator#filingNoise} counts it from what the
 * final returns have, but for the pension split, counted wherever the returns are a couple's, its margin
 * {@code personalTax}'s for their provinces (the engine counts it where personal tax writes a T1032, which needs the
 * returns filed); the search's adds the T3's gift lines where an
 * estate has gifts (CapitalDividendsChosen.searchNoise) and its gains lines (where a class returns more paid-up
 * capital than its value, which needs the wind-ups worked), on the holding whose search's noise is the most.
 */
public final class CapitalDividendBand {

    private CapitalDividendBand() {}

    public static BigDecimal atMost(SharesAtDeathRequest request, PersonalTaxCalculator personalTax) {
        var estateTax = EstateIncomeTaxTestUtils.CALCULATOR;
        Province province = request.getFinalReturns().getPeople().stream()
                .map(PersonalTaxRequest.Taxpayer::getProvince)
                .findFirst()
                .orElse(Province.DEFAULT);
        WorkingMoney filing = filingNoise(request, personalTax);
        WorkingMoney baseReturn = DefaultSharesAtDeathCalculator.finalReturnNoise(personalTax, province)
                .plus(DefaultSharesAtDeathCalculator.estateDividendsNoise(estateTax, province));
        WorkingMoney search =
                baseReturn.plus(filing).plus(DefaultSharesAtDeathCalculator.estateGainsNoise(estateTax, province));
        if (request.getEstates().stream().anyMatch(e -> e.getDonations().isPositive())) {
            search = search.plus(DefaultSharesAtDeathCalculator.estateGiftsNoise(estateTax, province));
        }
        WorkingMoney searchNoise = search;
        return request.getHoldings().stream()
                .map(h -> ElectingSharesAtDeathCalculator.capitalDividendBand(h, searchNoise))
                .reduce(WorkingMoney.ZERO, WorkingMoney::max)
                .plus(LossCarriedBackChosen.margin(personalTax, estateTax, province, province, filing))
                .amount();
    }

    /** {@link DefaultSharesAtDeathCalculator#filingNoise}'s terms from the request, the pension split's a couple's. */
    private static WorkingMoney filingNoise(SharesAtDeathRequest request, PersonalTaxCalculator personalTax) {
        var returns = request.getFinalReturns();
        var people = returns.getPeople();
        WorkingMoney noise = WorkingMoney.ZERO;
        boolean gifts = returns.getDonations().isPositive()
                || returns.getDonationsCarriedForward().values().stream().anyMatch(Money::isPositive)
                || people.stream()
                        .anyMatch(p -> p.getOwnGifts().plus(p.getEstateGifts()).isPositive()
                                || p.getOwnGiftsCarriedForward().values().stream()
                                        .anyMatch(Money::isPositive));
        if (gifts) {
            noise = noise.plus(maxNoise(
                    people, p -> DefaultSharesAtDeathCalculator.personalGiftsNoise(personalTax, p.getProvince())));
        }
        if (people.stream().anyMatch(p -> p.getForeignNonBusinessTaxPaid().isPositive())) {
            noise = noise.plus(DefaultSharesAtDeathCalculator.FOREIGN_TAX_NOISE);
        }
        if (people.size() > 1) {
            noise = noise.plus(DefaultSharesAtDeathCalculator.pensionSplitNoise(
                            personalTax,
                            people.getFirst().getProvince(),
                            people.getLast().getProvince()))
                    .plus(maxNoise(
                            people, p -> DefaultSharesAtDeathCalculator.spouseNoise(personalTax, p.getProvince())));
            if (people.stream()
                    .anyMatch(p -> p.getSplitPensionDeductionLastYear().isPositive())) {
                noise = noise.plus(PensionSplitting.LeastTax.NEAR_THE_LEAST.toWorking());
            }
        }
        var withCarryover = people.stream()
                .filter(p -> p.getMinimumTaxCarriedForward().values().stream().anyMatch(Money::isPositive))
                .toList();
        if (!withCarryover.isEmpty()) {
            noise = noise.plus(maxNoise(
                    withCarryover,
                    p -> DefaultSharesAtDeathCalculator.minimumTaxCarryoverNoise(personalTax, p.getProvince())));
        }
        for (var py : returns.getPrecedingYears()) {
            var pyPeople = py.getPeople().isEmpty() ? people : py.getPeople();
            noise = noise.plus(maxNoise(
                    pyPeople, p -> DefaultSharesAtDeathCalculator.precedingYearNoise(personalTax, p.getProvince())));
        }
        var withRights = people.stream()
                .filter(p -> p.getEmploymentIncomeOwedAtDeath().isPositive())
                .toList();
        if (!withRights.isEmpty()) {
            noise = noise.plus(maxNoise(
                    withRights, p -> DefaultSharesAtDeathCalculator.rightsOrThingsNoise(personalTax, p.getProvince())));
        }
        var withTuition = people.stream()
                .filter(p -> p.getTuitionCarriedForward().isPositive()
                        || p.getProvincialTuitionCarriedForward().isPositive())
                .toList();
        if (!withTuition.isEmpty()) {
            noise = noise.plus(maxNoise(
                    withTuition, p -> DefaultSharesAtDeathCalculator.tuitionNoise(personalTax, p.getProvince())));
        }
        if (!returns.getLawChanges().equals(LawChanges.NONE)) {
            noise = noise.plus(DefaultSharesAtDeathCalculator.LAW_CHANGE_NOISE);
        }
        return noise;
    }

    private static WorkingMoney maxNoise(
            List<PersonalTaxRequest.Taxpayer> people, Function<PersonalTaxRequest.Taxpayer, WorkingMoney> perPerson) {
        return people.stream().map(perPerson).reduce(WorkingMoney.ZERO, WorkingMoney::max);
    }
}
