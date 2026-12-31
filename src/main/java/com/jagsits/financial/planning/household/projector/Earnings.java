package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.With;

/**
 * What the household earned and was paid, by year, beyond the year's flows: for RRSP room and the start year's return.
 *
 * @param earned year → personId → earned income from employment for the whole calendar year (next year's RRSP room is
 *     based on it)
 * @param cppDisability year → personId → a CPP disability pension received in the whole calendar year, earned income
 *     too
 * @param paidBeforeStart year → the payments of its year before the projection's start (the start year's alone): no
 *     money moving in the plan, but on the year's return with what was deducted and withheld from them
 */
@With
@Builder(toBuilder = true)
public record Earnings(
        Map<Year, Map<PersonId, Money>> earned,
        Map<Year, Map<PersonId, Money>> cppDisability,
        Map<Year, Map<PersonId, Money>> rentalIncome,
        Map<Year, Map<PersonId, Money>> businessIncome,
        Map<Year, Map<PersonId, Money>> businessLoss,
        Map<Year, Map<PersonId, Money>> pensionAdjustment,
        Map<Year, List<HouseholdFlow.Income>> paidBeforeStart) {

    public static EarningsBuilder builder() {
        return new EarningsBuilder()
                .earned(Map.of())
                .cppDisability(Map.of())
                .rentalIncome(Map.of())
                .businessIncome(Map.of())
                .businessLoss(Map.of())
                .pensionAdjustment(Map.of())
                .paidBeforeStart(Map.of());
    }

    public Earnings {
        earned = Maps.copyOf(earned);
        cppDisability = Maps.copyOf(cppDisability);
        rentalIncome = Maps.copyOf(rentalIncome);
        businessIncome = Maps.copyOf(businessIncome);
        businessLoss = Maps.copyOf(businessLoss);
        pensionAdjustment = Maps.copyOf(pensionAdjustment);
        paidBeforeStart = Maps.copyOf(paidBeforeStart);
    }

    public Money pensionAdjustment(Year year, PersonId personId) {
        return pensionAdjustment.getOrDefault(year, Map.of()).getOrDefault(personId, Money.ZERO);
    }

    public static Earnings none() {
        return Earnings.builder().build();
    }

    public Money earned(Year year, PersonId personId) {
        return earned.getOrDefault(year, Map.of()).getOrDefault(personId, Money.ZERO);
    }

    public Money cppDisability(Year year, PersonId personId) {
        return cppDisability.getOrDefault(year, Map.of()).getOrDefault(personId, Money.ZERO);
    }

    public Money rentalIncome(Year year, PersonId personId) {
        return rentalIncome.getOrDefault(year, Map.of()).getOrDefault(personId, Money.ZERO);
    }

    public Money businessIncome(Year year, PersonId personId) {
        return businessIncome.getOrDefault(year, Map.of()).getOrDefault(personId, Money.ZERO);
    }

    public Money businessLoss(Year year, PersonId personId) {
        return businessLoss.getOrDefault(year, Map.of()).getOrDefault(personId, Money.ZERO);
    }

    public List<HouseholdFlow.Income> paidBeforeStart(Year year) {
        return paidBeforeStart.getOrDefault(year, List.of());
    }
}
