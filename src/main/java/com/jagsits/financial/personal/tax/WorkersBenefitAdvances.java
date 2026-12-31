package com.jagsits.financial.personal.tax;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import java.math.RoundingMode;
import java.time.Month;
import java.time.Year;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The Canada workers benefit's advance payments for a taxation year, by the month each is deemed paid on account of its
 * tax (ITA s. 122.72): a sixth of the preceding year's benefit and disability supplement (s. 122.7(2), (3)) in each
 * month specified, all in July where each would be under $33 (s. 122.72(2), (3)), none for one who dies in the year
 * before July (s. 122.72(5)(a)). Each is paid at the cent; their total is the year's T1 line 41500.
 *
 * @param year                         the taxation year whose tax they're paid on account of
 * @param payments                     advance payments of basic + disability supplement by specified month
 * @param disabilitySupplementPayments the same as if s. 122.72(1) were read without s. 122.7(2): of the supplement
 *     alone, what s. 117(2.1)(b)(ii) reads
 * @param singlePaymentBelow           the year's s. 122.72(2) threshold below which remaining advances pay together
 * @param paymentsAggregatedIn         specified month in which s. 122.72(3) aggregated later total advances, or null
 * @param paymentsPrepaid              per-subsequent-month total amounts already included in s. 122.72(3)'s single
 *     payment (s. 122.72(3)(b))
 * @param supplementAggregatedIn       specified month in which s. 122.72(3) aggregated later supplement advances, or
 *     null
 * @param supplementPrepaid            per-subsequent-month supplement amounts already included in s. 122.72(3)'s
 *     single payment (s. 122.72(3)(b))
 */
@Builder(toBuilder = true)
public record WorkersBenefitAdvances(
        Year year,
        Map<YearMonth, Money> payments,
        Map<YearMonth, Money> disabilitySupplementPayments,
        Money singlePaymentBelow,
        @Nullable YearMonth paymentsAggregatedIn,
        Map<YearMonth, Money> paymentsPrepaid,
        @Nullable YearMonth supplementAggregatedIn,
        Map<YearMonth, Money> supplementPrepaid) {

    public WorkersBenefitAdvances {
        requireNonNull(year);
        requireNonNull(singlePaymentBelow);
        payments = unmodifiableMap(new LinkedHashMap<>(payments));
        disabilitySupplementPayments = unmodifiableMap(new LinkedHashMap<>(disabilitySupplementPayments));
        paymentsPrepaid = unmodifiableMap(new LinkedHashMap<>(paymentsPrepaid));
        supplementPrepaid = unmodifiableMap(new LinkedHashMap<>(supplementPrepaid));
    }

    /**
     * The advances as first determined, each at the cent.
     *
     * @param basic                the person's own s. 122.7(2) amount on the preceding year's return
     * @param disabilitySupplement their s. 122.7(3) amount on it
     * @param diesBeforeJuly       they die in the year before July 1 (s. 122.72(5)(a))
     * @param singlePaymentBelow   the year's s. 122.72(2) figure: a month's advance under it is paid with the rest in
     *                             the first month
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.72(1)", name = "Canada workers benefit advance payments")
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.72(3)", name = "Single advance payment")
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.72(4)", name = "Months of the advance payments")
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.72(5)", name = "No advance payment")
    public static WorkersBenefitAdvances of(
            Year year, Money basic, Money disabilitySupplement, boolean diesBeforeJuly, Money singlePaymentBelow) {
        var total = determined(year, basic.plus(disabilitySupplement), diesBeforeJuly, singlePaymentBelow);
        var supplement = determined(year, disabilitySupplement, diesBeforeJuly, singlePaymentBelow);
        return WorkersBenefitAdvances.builder()
                .year(year)
                .payments(total.payments())
                .disabilitySupplementPayments(supplement.payments())
                .singlePaymentBelow(singlePaymentBelow)
                .paymentsAggregatedIn(total.aggregatedIn())
                .paymentsPrepaid(total.prepaid())
                .supplementAggregatedIn(supplement.aggregatedIn())
                .supplementPrepaid(supplement.prepaid())
                .build();
    }

    @Builder
    private record Schedule(
            Map<YearMonth, Money> payments, @Nullable YearMonth aggregatedIn, Map<YearMonth, Money> prepaid) {

        Schedule {
            payments = Maps.copyOf(payments);
            prepaid = Maps.copyOf(prepaid);
        }
    }

    private static Schedule determined(
            Year year, Money precedingYearBenefit, boolean diesBeforeJuly, Money singlePaymentBelow) {
        var payments = new LinkedHashMap<YearMonth, Money>();
        var prepaid = new LinkedHashMap<YearMonth, Money>();
        YearMonth aggregatedIn = null;
        if (precedingYearBenefit.isPositive() && !diesBeforeJuly) {
            var months = monthsSpecified(year);
            Money sixth = precedingYearBenefit.dividedBy(6).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            if (sixth.isPositive()) {
                if (sixth.compareTo(singlePaymentBelow) < 0) {
                    YearMonth first = months.getFirst();
                    payments.put(first, sixth.times(months.size()));
                    months.subList(1, months.size()).forEach(later -> prepaid.put(later, sixth));
                    aggregatedIn = first;
                } else {
                    months.forEach(month -> payments.put(month, sixth));
                }
            }
        }
        return Schedule.builder()
                .payments(payments)
                .aggregatedIn(aggregatedIn)
                .prepaid(prepaid)
                .build();
    }

    /**
     * The advances once the preceding year's benefit is redetermined, as {@code basic} and {@code
     * disabilitySupplement}, before {@code from}: each remaining month from {@code from} is deemed paid a sixth of the
     * benefit then determined (s. 122.72(1)), aggregated into the first remaining month when positive and under
     * {@code singlePaymentBelow} (s. 122.72(2), (3)); where an earlier month already included a remaining month's
     * advance under s. 122.72(3), that remaining month pays only the excess over what was included (s. 122.72(3)(b)).
     * The months before keep what was paid, their excess reconciled on the year's return.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.72(1)", name = "Canada workers benefit advance payments")
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.72(2)", name = "Conditions for single advance payment")
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.72(3)", name = "Single advance payment")
    public WorkersBenefitAdvances redeterminedFrom(
            YearMonth from, Money basic, Money disabilitySupplement, boolean diesBeforeJuly) {
        var total = redetermined(
                payments,
                paymentsAggregatedIn,
                paymentsPrepaid,
                from,
                basic.plus(disabilitySupplement),
                diesBeforeJuly);
        var supplement = redetermined(
                disabilitySupplementPayments,
                supplementAggregatedIn,
                supplementPrepaid,
                from,
                disabilitySupplement,
                diesBeforeJuly);
        return toBuilder()
                .payments(total.payments())
                .disabilitySupplementPayments(supplement.payments())
                .paymentsAggregatedIn(total.aggregatedIn())
                .paymentsPrepaid(total.prepaid())
                .supplementAggregatedIn(supplement.aggregatedIn())
                .supplementPrepaid(supplement.prepaid())
                .build();
    }

    private Schedule redetermined(
            Map<YearMonth, Money> paid,
            @Nullable YearMonth aggregatedBefore,
            Map<YearMonth, Money> prepaidBefore,
            YearMonth from,
            Money benefit,
            boolean diesBeforeJuly) {
        var months = monthsSpecified(year);
        var remaining = months.stream().filter(month -> !month.isBefore(from)).toList();
        boolean aggregatedEarlier = aggregatedBefore != null && aggregatedBefore.isBefore(from);
        var redetermined = new LinkedHashMap<>(paid);
        remaining.forEach(redetermined::remove);
        if (remaining.isEmpty() || !benefit.isPositive() || diesBeforeJuly) {
            return Schedule.builder()
                    .payments(redetermined)
                    .aggregatedIn(aggregatedEarlier ? aggregatedBefore : null)
                    .prepaid(aggregatedEarlier ? prepaidBefore : Map.of())
                    .build();
        }
        Money sixth = benefit.dividedBy(6).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        if (aggregatedEarlier) {
            // s. 122.72(3)(b): deemed not paid only to the extent already included in the earlier single payment,
            // and "except for the purpose of this subsection" (no second aggregation).
            for (var month : remaining) {
                Money excess = sixth.minus(prepaidBefore.getOrDefault(month, Money.ZERO))
                        .atLeastZero();
                if (excess.isPositive()) {
                    redetermined.put(month, excess);
                }
            }
            return Schedule.builder()
                    .payments(redetermined)
                    .aggregatedIn(aggregatedBefore)
                    .prepaid(prepaidBefore)
                    .build();
        }
        if (!sixth.isPositive()) {
            return Schedule.builder().payments(redetermined).prepaid(Map.of()).build();
        }
        if (sixth.compareTo(singlePaymentBelow) < 0) {
            YearMonth first = remaining.getFirst();
            redetermined.put(first, sixth.times(remaining.size()));
            var prepaid = new LinkedHashMap<YearMonth, Money>();
            remaining.subList(1, remaining.size()).forEach(later -> prepaid.put(later, sixth));
            return Schedule.builder()
                    .payments(redetermined)
                    .aggregatedIn(remaining.size() > 1 ? first : null)
                    .prepaid(prepaid)
                    .build();
        }
        remaining.forEach(month -> redetermined.put(month, sixth));
        return Schedule.builder().payments(redetermined).prepaid(Map.of()).build();
    }

    /** July and October of the year and the next January (s. 122.72(4)). */
    private static List<YearMonth> monthsSpecified(Year year) {
        return List.of(
                year.atMonth(Month.JULY),
                year.atMonth(Month.OCTOBER),
                year.plusYears(1).atMonth(Month.JANUARY));
    }

    /** All of them, the year's own s. 117(2.1)(b)(i)(A). */
    public Money total() {
        return Money.sum(payments.values());
    }

    /**
     * As their RC210 splits them: box 11 the supplement's alone, at most all that was paid; box 10 the rest, the basic
     * amount's.
     */
    public WorkersBenefitAdvancesPaid paid() {
        Money supplement = Money.sum(disabilitySupplementPayments.values()).min(total());
        return WorkersBenefitAdvancesPaid.builder()
                .basic(total().minus(supplement))
                .disabilitySupplement(supplement)
                .build();
    }

    public Money paidIn(YearMonth month) {
        return payments.getOrDefault(month, Money.ZERO);
    }
}
