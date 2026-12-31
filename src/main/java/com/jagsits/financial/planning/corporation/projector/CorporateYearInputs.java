package com.jagsits.financial.planning.corporation.projector;

import static java.util.Collections.unmodifiableMap;
import static java.util.Collections.unmodifiableSortedMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.planning.business.BusinessAccruals;
import com.jagsits.financial.planning.business.HstMethod;
import com.jagsits.financial.planning.investment.SlipsBeforeStart;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A corporation's year as it stands once the year opens, before its tax and before it's run. The settlement rounds
 * don't change it; each run books these with what it pays and earns, and the year's totals are that run's.
 *
 * @param remittancesDue this year's payroll remittances due next year, by the day each is due
 * @param payrollTaxOwing this year's payroll tax due next year, after the year (none paid by instalments; negative, a
 *     refund of instalments overpaid)
 * @param paidBeforeStart its dividends and salaries in the plan's start year before the start, paid from what its
 *     opening reflects: booked to its return alone
 * @param beforeStart what its business earned and spent in the plan's start year before the start, by tax character
 *     (its books', or else the plan's own accrued: BusinessAccruals.beforeStart), booked to its return alone; none in a
 *     year the plan doesn't start after its first day
 * @param slipsBeforeStart what its accounts earned in the plan's start year before the start, as the year's slips have
 *     it: booked to its return alone
 * @param payrollTaxInstalmentsBeforeStart this year's payroll tax instalments due before the plan's start: not booked
 * @param index the year's inflation index (minimum balances, gains realized on purpose)
 * @param yearFactor the fraction of the year in the plan (or run, a wind-up's short year)
 * @param closes its closing day ({@link LocalDate#MAX}: it doesn't close)
 * @param endsOn a year past the plan's end that a wind-up ends: its taxation year's last day, the wind-up's, which the
 *     run stops before; none, a run to its taxation year's last day
 * @param valuedOn a taxation year still open valued as though it ended on this day, the household's December 31 (a
 *     year ending on another day): the year as asked of the calculator ends on it, never filed, the run applied through
 *     it; none, a year run to its end
 */
@Builder(toBuilder = true)
record CorporateYearInputs(
        TaxYear taxYear,
        LocalDate opened,
        Money openingCash,
        List<CorporateFlow> planned,
        List<CorporateFlow.Scheduled> paidBeforeStart,
        BusinessAccruals.BeforeStart beforeStart,
        Map<AccountId, SlipsBeforeStart> slipsBeforeStart,
        SortedMap<LocalDate, Money> remittancesDue,
        Money payrollTaxOwing,
        @Nullable LocalDate payrollTaxOwingDue,
        Money payrollTaxInstalmentsBeforeStart,
        boolean hstIneligible,
        HstMethod.@Nullable Carry hstCarry,
        Factor index,
        Factor yearFactor,
        LocalDate closes,
        @Nullable LocalDate endsOn,
        @Nullable LocalDate valuedOn) {

    CorporateYearInputs {
        requireNonNull(taxYear);
        requireNonNull(opened);
        requireNonNull(openingCash);
        planned = List.copyOf(planned);
        paidBeforeStart = List.copyOf(paidBeforeStart);
        requireNonNull(beforeStart);
        slipsBeforeStart = unmodifiableMap(new LinkedHashMap<>(slipsBeforeStart));
        remittancesDue = unmodifiableSortedMap(new TreeMap<>(remittancesDue));
        requireNonNull(payrollTaxOwing);
        requireNonNull(payrollTaxInstalmentsBeforeStart);
        requireNonNull(index);
        requireNonNull(yearFactor);
        requireNonNull(closes);
    }

    /**
     * The day after the run's last: the day after the taxation year's end, the wind-up's day, or the day after the one
     * it is valued on.
     */
    LocalDate runEnds() {
        if (valuedOn != null) {
            return valuedOn.plusDays(1);
        }
        return endsOn != null ? endsOn : taxYear.end().plusDays(1);
    }

    /**
     * The taxation year as filed: ending on {@code endsOn} for a wind-up's short year, on {@code valuedOn} for a year
     * valued while open (asked, never filed), else {@code taxYear}.
     */
    TaxYear filedTaxYear() {
        if (valuedOn != null) {
            return taxYear.toBuilder().end(valuedOn).build();
        }
        return endsOn == null ? taxYear : taxYear.toBuilder().end(endsOn).build();
    }

    /**
     * Whether it closes in its taxation year as filed: a closing after a wind-up's day falls in no year of its own, the
     * wind-up having ended it (s. 88(1), 84(2)).
     */
    boolean closing() {
        return filedTaxYear().contains(closes);
    }

    boolean closed() {
        return closes.isBefore(taxYear.start());
    }

    Money remittancesOwing() {
        return Money.sum(remittancesDue.values());
    }
}
