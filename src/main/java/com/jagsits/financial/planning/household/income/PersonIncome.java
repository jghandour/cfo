package com.jagsits.financial.planning.household.income;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import lombok.Builder;
import lombok.With;

/**
 * A person's income for the year, by kind.
 *
 * @param employmentIncome gross pay in the year, from the projection start
 * @param earnedIncome gross pay and employee benefits for the whole calendar year, including before the projection
 *     start: earned income from employment for RRSP room (s. 146(1) "earned income" (a)(i))
 * @param cppDisability a CPP disability pension received in the whole calendar year: earned income too ((b.1))
 * @param payDeductions the CPP and EI the year's pays deducted, by what the return makes of them: claimed, refunded or
 *     neither
 * @param oas received before any recovery tax
 */
@With
@Builder(toBuilder = true)
public record PersonIncome(
        Money employmentIncome,
        Money earnedIncome,
        Money cppDisability,
        TaxableAmounts payDeductions,
        Money pensionAdjustment,
        Money cpp,
        Money oas) {

    public PersonIncome {
        requireNonNull(employmentIncome);
        requireNonNull(earnedIncome);
        requireNonNull(cppDisability);
        requireNonNull(payDeductions);
        requireNonNull(pensionAdjustment);
        requireNonNull(cpp);
        requireNonNull(oas);
    }

    static PersonIncomeBuilder builder() {
        return new PersonIncomeBuilder().payDeductions(TaxableAmounts.NONE).pensionAdjustment(Money.ZERO);
    }
}
