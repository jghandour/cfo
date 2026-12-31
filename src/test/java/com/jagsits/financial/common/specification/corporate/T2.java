package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import lombok.Builder;

/**
 * The T2's lines for a year, schedule by schedule, in the order the return works them: each schedule takes the lines
 * of those before it. The comparison reads every {@link Line} of every component. A later group adds its schedules as
 * components after {@code partI}, worked in {@link CorporateTaxModel#file} after it.
 */
@Builder(toBuilder = true)
public record T2(
        Schedule6.Lines schedule6,
        SafeIncomeModel.Lines safeIncome,
        Schedule1.Lines schedule1,
        TaxableIncome.Lines taxableIncome,
        Schedule2.Lines schedule2,
        Schedule4.Lines schedule4,
        Schedule7.Lines schedule7,
        Schedule33.Lines schedule33,
        Schedule23.Lines schedule23,
        SmallBusinessDeduction.Lines smallBusinessDeduction,
        Schedule21.Lines schedule21,
        PartITax.Lines partI,
        GripModel.Schedule53Lines schedule53,
        GripModel.Schedule55Lines schedule55,
        CapitalDividendAccountModel.Lines schedule89,
        InvestmentIncomeModel.Schedule3Lines schedule3,
        InvestmentIncomeModel.Lines refundableDividendTax,
        ProvincialCorporateTaxModel.Lines provincial,
        ReassessmentModel.Lines reassessment,
        WindUpModel.Lines windUp,
        OpeningModel opening) {

    public T2 {
        requireNonNull(schedule6);
        requireNonNull(safeIncome);
        requireNonNull(schedule1);
        requireNonNull(taxableIncome);
        requireNonNull(schedule2);
        requireNonNull(schedule4);
        requireNonNull(schedule7);
        requireNonNull(schedule33);
        requireNonNull(schedule23);
        requireNonNull(smallBusinessDeduction);
        requireNonNull(schedule21);
        requireNonNull(partI);
        requireNonNull(schedule53);
        requireNonNull(schedule55);
        requireNonNull(schedule89);
        requireNonNull(schedule3);
        requireNonNull(refundableDividendTax);
        requireNonNull(provincial);
        requireNonNull(reassessment);
        requireNonNull(windUp);
        requireNonNull(opening);
    }
}
