package com.jagsits.financial.personal.benefit.oas;

import static com.jagsits.financial.common.Money.MC;

import com.jagsits.financial.common.DatePeriod;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.StatusOnJuly1977;
import com.jagsits.financial.common.WorkingMoney;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Who qualifies on a day (OAS Act s. 3) and what s. 7.1(3)'s greatest pension is worked out on.
 */
final class Entitlement {

    private static final int MONTHS = 12;

    private Entitlement() {}

    /**
     * s. 7.1(3): the greatest of the pensions s. 7.1(1), (2) and 3(3) give, to one qualified at approval (s. 5(1)).
     */
    static OasEntitlement entitlement(
            OasTables tables, LocalDate approval, OasResidence residence, OasEstimateRequest request) {
        if (!qualifiedForPartial(tables, residence, approval)
                && !qualifiedForFull(tables, residence, approval)
                && !qualifiedOnJuly1977(tables, residence, approval)) {
            return OasEntitlement.notPayable(Math.min(request.getResidencyYears(), tables.getFullResidencyYears()));
        }
        return greatest(tables, candidates(tables, residence, approval, false, false));
    }

    /**
     * A month paid outside Canada only because an agreement totalizes residence to s. 9(2), (4)'s twenty years (one s.
     * 9 would suspend on residence in Canada alone, US Art. IX(3)(a)) is paid "solely through the application of the
     * totalizing provisions", on what the agreement's terms say: SI/97-111 US Art. IX(1) on the residence in Canada
     * from January 1, 1952 only; SI/82-105 Art. VIII(2)(a) a partial pension as the Act calculates it, (b) the partial
     * pension as it is. Other months, the entitlement.
     */
    static Function<YearMonth, OasEntitlement> entitlementEachMonth(
            OasTables tables, OasResidence residence, LocalDate approval, OasEntitlement entitlement) {
        boolean fromResidenceDay = residence.credits().stream()
                .anyMatch(c -> c.agreement().getAbroadPension() == OasAgreements.AbroadPension.RESIDENCE_FROM);
        if (residence.credits().isEmpty()
                || (residence.findOnJuly1977().isEmpty() && (residence.monthsBefore1952() == 0 || !fromResidenceDay))) {
            return _ -> entitlement;
        }
        var suspendedAlone = Suspensions.suspensions(
                tables, residence.toBuilder().credits(List.of()).build(), approval);
        if (suspendedAlone.isEmpty()) {
            return _ -> entitlement;
        }
        var abroad = greatest(tables, candidates(tables, residence, approval, true, fromResidenceDay));
        return month -> suspendedAlone.stream().anyMatch(s -> s.covers(month)) ? abroad : entitlement;
    }

    /** s. 3(1)(c). */
    static boolean qualifiedForFull(OasTables tables, OasResidence residence, LocalDate day) {
        return !day.isBefore(Residence.at65(tables, residence))
                && Residence.residenceOn(residence, day) >= Residence.fullMonths(tables);
    }

    /** s. 3(1)(a), (b). */
    static boolean qualifiedOnJuly1977(OasTables tables, OasResidence residence, LocalDate day) {
        var status = residence.findOnJuly1977();
        if (status.isEmpty() || day.isBefore(Residence.at65(tables, residence))) {
            return false;
        }
        if (status.get() == StatusOnJuly1977.PENSIONER) {
            return true;
        }
        var rule = tables.getJuly1977();
        if (residence.birthDate().plusYears(rule.getAge()).isAfter(rule.getDate())) {
            return false;
        }
        LocalDate before = day.minusYears(rule.getResidedYearsBeforeApproval());
        if (residence.residedThroughout(before, day)) {
            return true;
        }
        return residence.residedThroughout(day.minusYears(rule.getResidedYearsIfPresent()), day)
                && Residence.presentBefore(tables, residence, before)
                        >= rule.getPresenceTimesAbsences() * residence.absentDays(before, day);
    }

    static Optional<LocalDate> firstQualifiedOnJuly1977(OasTables tables, OasResidence residence, LocalDate approval) {
        if (residence.findOnJuly1977().isEmpty()) {
            return Optional.empty();
        }
        for (LocalDate day = Residence.at65(tables, residence); !day.isAfter(approval); day = day.plusDays(1)) {
            if (qualifiedOnJuly1977(tables, residence, day)) {
                return Optional.of(day);
            }
        }
        return Optional.empty();
    }

    /** s. 3(2); the years an agreement's periods totalize to (s. 40(1)(d)). */
    static boolean qualifiedForPartial(OasTables tables, OasResidence residence, LocalDate day) {
        int months = Totalization.totalizedOn(tables, residence, day);
        return !day.isBefore(Residence.at65(tables, residence))
                && months >= tables.getMinimumResidencyYears() * MONTHS
                && (months >= tables.getMinimumResidencyYearsAbroad() * MONTHS
                        || residence.residentOn(day.minusDays(1)));
    }

    /**
     * s. 7.1(3)'s amounts: (a) the full pension increased from the month after the one its residence reached forty
     * years in, (b) the partial pension one first qualified for, under forty years, increased from the month after (s.
     * 7.1(1), (2)), and (c) the partial pension on the residence at approval, not increased; a full pension under s.
     * 3(1)(a), (b) increased from the month after the one first qualified for it so in. Abroad through an agreement,
     * no full pension under s. 3(1)(a), (b) (SI/97-111 US IX(2); SI/82-105 VIII(2)(a)). From 1952: on the residence in
     * Canada from then only (SI/97-111 IX(1)).
     */
    static List<OasEntitlement> candidates(
            OasTables tables, OasResidence residence, LocalDate approval, boolean abroad, boolean from1952) {
        var candidates = new ArrayList<OasEntitlement>();
        int notCounted = from1952 || byAgreementAlone(tables, residence, approval) ? residence.monthsBefore1952() : 0;
        if (!abroad) {
            firstQualifiedOnJuly1977(tables, residence, approval)
                    .ifPresent(day -> candidates.add(OasEntitlement.payable(
                            tables.getFullResidencyYears(), increasedMonths(tables, residence, day, approval))));
        }
        Residence.reaching(tables, residence, Residence.fullMonths(tables))
                .filter(day -> !day.isAfter(approval))
                .ifPresent(full -> candidates.add(OasEntitlement.payable(
                        tables.getFullResidencyYears(), increasedMonths(tables, residence, full, approval))));
        firstQualifiedForPartial(tables, residence, approval)
                .filter(partial -> Residence.residenceOn(residence, partial) < Residence.fullMonths(tables))
                .ifPresent(partial -> candidates.add(OasEntitlement.payable(
                        (Residence.residenceOn(residence, partial) - notCounted) / MONTHS,
                        increasedMonths(tables, residence, partial, approval))));
        int atApproval = Residence.residenceOn(residence, approval);
        if (atApproval < Residence.fullMonths(tables)) {
            candidates.add(OasEntitlement.payable((atApproval - notCounted) / MONTHS, 0));
        }
        return candidates;
    }

    /**
     * Entitled "solely through the application of the totalizing provisions" (US Art. IX(1)): not qualified at
     * approval on residence in Canada alone; the amount is then on the periods of residence in Canada from January 1,
     * 1952.
     */
    static boolean byAgreementAlone(OasTables tables, OasResidence residence, LocalDate approval) {
        var alone = residence.toBuilder().credits(List.of()).build();
        return !qualifiedForPartial(tables, alone, approval)
                && !qualifiedForFull(tables, alone, approval)
                && !qualifiedOnJuly1977(tables, alone, approval);
    }

    /**
     * The first day by approval one would have qualified for a partial pension on: the day residence reaches ten years
     * if they're resident the day before or have twenty by then, else the day after they next resume residence.
     */
    static Optional<LocalDate> firstQualifiedForPartial(OasTables tables, OasResidence residence, LocalDate approval) {
        if (!residence.credits().isEmpty()) {
            for (LocalDate day = Residence.at65(tables, residence); !day.isAfter(approval); day = day.plusDays(1)) {
                if (qualifiedForPartial(tables, residence, day)) {
                    return Optional.of(day);
                }
            }
            return Optional.empty();
        }
        return Residence.reaching(tables, residence, tables.getMinimumResidencyYears() * MONTHS)
                .map(day -> qualifiedForPartial(tables, residence, day)
                        ? day
                        : residence.stays().stream()
                                .map(DatePeriod::getFrom)
                                .filter(back -> !back.isBefore(day))
                                .findFirst()
                                .map(back -> back.plusDays(1))
                                .orElse(day))
                .filter(day -> !day.isAfter(approval) && qualifiedForPartial(tables, residence, day));
    }

    /**
     * The months s. 7.1(1), (2) increase for: from the month after the one qualified in to the month of approval, none
     * before July 2013 (s. 7.1(4)(a)), after the month the person attains 70 in ((b)) nor one the pension would be
     * suspended in under s. 9(1) or (3) were they a pensioner ((c)).
     */
    static int increasedMonths(OasTables tables, OasResidence residence, LocalDate qualified, LocalDate approval) {
        YearMonth last = YearMonth.from(approval);
        YearMonth attains70 = YearMonth.from(residence.birthDate().plusYears(tables.getLatestAge()));
        YearMonth end = last.isAfter(attains70) ? attains70 : last;
        var suspended = Suspensions.suspensions(tables, residence, qualified);
        int months = 0;
        YearMonth after = YearMonth.from(qualified).plusMonths(1);
        YearMonth first = after.isBefore(tables.getDeferralIncreaseFrom()) ? tables.getDeferralIncreaseFrom() : after;
        for (YearMonth month = first; !month.isAfter(end); month = month.plusMonths(1)) {
            YearMonth m = month;
            if (suspended.stream().noneMatch(s -> s.covers(m))) {
                months++;
            }
        }
        return months;
    }

    /**
     * The first that pays most.
     */
    static OasEntitlement greatest(OasTables tables, List<OasEntitlement> candidates) {
        var greatest = candidates.getFirst();
        WorkingMoney most = WorkingMoney.ZERO;
        for (var candidate : candidates) {
            WorkingMoney monthly = increasedPension(tables, candidate);
            if (monthly.isGreaterThan(most)) {
                most = monthly;
                greatest = candidate;
            }
        }
        return greatest;
    }

    /** s. 3(3) increased by s. 7.1(1), (2), from the table's full pension; unrounded. */
    static WorkingMoney increasedPension(OasTables tables, OasEntitlement entitlement) {
        return increasedPension(tables, tables.getMaximumMonthly().toWorking(), entitlement);
    }

    /** The same from {@code full}, the month's full pension (a quarter's product, unrounded). */
    static WorkingMoney increasedPension(OasTables tables, WorkingMoney full, OasEntitlement entitlement) {
        Factor deferral = Factor.of(BigDecimal.ONE.add(tables.getDeferralIncreasePerMonthRate()
                .value()
                .multiply(BigDecimal.valueOf(Math.max(0, entitlement.deferredMonths())), MC)));
        return partialPension(tables, full, entitlement.residencyYears()).times(deferral);
    }

    /** s. 3(3), (4); unrounded. */
    static WorkingMoney partialPension(OasTables tables, WorkingMoney full, int residencyYears) {
        int years = Math.min(residencyYears, tables.getFullResidencyYears());
        return full.times(years).dividedBy(tables.getFullResidencyYears());
    }
}
