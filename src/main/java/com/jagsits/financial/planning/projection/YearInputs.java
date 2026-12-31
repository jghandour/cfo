package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.PersonalTax;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.personal.tax.TaxpayerIncome;
import com.jagsits.financial.personal.tax.WorkersBenefitAdvancesPaid;
import java.time.Year;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * All a year's returns are worked from besides each person's income and the run's facts: what the run booked into the
 * year, what the year before carried into it and filed, and what the carry-backs hold of it. Immutable, every component
 * in its equality: {@link HouseholdReturns} reads nothing else of a round, so the returns are kept by it
 * ({@link HouseholdTax}) and none outlives what it was worked from. Not {@link PersonalTaxRequests.YearClaims}, the
 * amounts one request is given, worked out from this.
 *
 * @param childCarePayments     each payer's child care payments by eligible child (T778 Part A, ITA s. 63(1)(b))
 * @param advancesPaid          each person's Canada workers benefit advances, as the year's end gives them (RC210 boxes
 *                              10 and 11)
 * @param splitIncome           each person's split income (TOSI) of the year
 * @param separationIncomes     each of a couple separating in the year, what the returns read of their time married
 * @param dependants            what the returns read of the dependants' own
 * @param splitPensionsLastYear each person's T1032 split on the year before's committed returns
 */
@Builder(toBuilder = true)
record YearInputs(
        Year year,
        CarriedIn carriedIn,
        YearGifts gifts,
        Map<PersonId, List<PersonalTaxRequest.MedicalExpense>> medicalByPatient,
        Map<PersonId, List<PersonalTaxRequest.ChildCarePayment>> childCarePayments,
        Map<PersonId, WorkersBenefitAdvancesPaid> advancesPaid,
        Map<PersonId, SplitDividends> splitIncome,
        Map<PersonId, TaxpayerIncome.SeparationIncome> separationIncomes,
        DependantReturns.Claimed dependants,
        Map<PersonId, SplitPensionFiled> splitPensionsLastYear) {

    YearInputs {
        requireNonNull(year);
        requireNonNull(carriedIn);
        requireNonNull(gifts);
        medicalByPatient = Map.copyOf(medicalByPatient);
        childCarePayments = Map.copyOf(childCarePayments);
        advancesPaid = Map.copyOf(advancesPaid);
        splitIncome = Map.copyOf(splitIncome);
        separationIncomes = Map.copyOf(separationIncomes);
        requireNonNull(dependants);
        splitPensionsLastYear = Map.copyOf(splitPensionsLastYear);
    }

    /**
     * A person's T1032 split as a year's committed return has it.
     *
     * @param deduction     the pension income they elected to split to their spouse (line 21000)
     * @param electedAmount the pension income their spouse elected to split to them (line 11600)
     */
    @Builder(toBuilder = true)
    record SplitPensionFiled(Money deduction, Money electedAmount) {

        SplitPensionFiled {
            requireNonNull(deduction);
            requireNonNull(electedAmount);
        }

        static Map<PersonId, SplitPensionFiled> of(Map<PersonId, PersonalTax> committed) {
            var filed = new HashMap<PersonId, SplitPensionFiled>();
            committed.forEach((id, tax) -> filed.put(
                    id,
                    SplitPensionFiled.builder()
                            .deduction(tax.splitPensionDeduction())
                            .electedAmount(tax.electedSplitPensionAmount())
                            .build()));
            return Map.copyOf(filed);
        }
    }
}
