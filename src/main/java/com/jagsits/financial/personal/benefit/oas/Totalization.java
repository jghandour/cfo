package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.DatePeriod;
import com.jagsits.financial.common.PeriodAbroad;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A social security agreement's periods counted as residence in Canada (OAS Act s. 40(1)(d); the United States'
 * Art. VIII, IX).
 */
final class Totalization {

    private Totalization() {}

    /**
     * The residence for the ten and twenty years (s. 3(2)(b), 9(2), (4)): in Canada, with the periods one agreement's
     * country credits before the day (s. 40(1)(d); US Art. VIII), after 18 and not while residing in Canada after 65;
     * none under its minimum of residence in Canada (US Art. VIII(1)(b)(ii)). The amount is on residence in Canada
     * alone.
     */
    static int totalizedOn(OasTables tables, OasResidence residence, LocalDate day) {
        int canadian = Residence.residenceOn(residence, day);
        return Math.max(canadian, totalized(tables, residence, canadian, canadian, day, null));
    }

    /**
     * The twenty years for paying a pension outside Canada (s. 9(2), (4)): those in Canada when they left, and the
     * periods an agreement credits by then or by approval, the later (US Art. IX(3)(a)); an agreement paying abroad
     * only in its country counts only while they're there (SI/82-105 Art. VIII(2))
     */
    static int abroadOn(OasTables tables, OasResidence residence, PeriodAbroad away, LocalDate approval) {
        LocalDate left = away.getFrom();
        LocalDate by = approval.isAfter(left) ? approval : left;
        int canadian = Residence.residenceOn(residence, left);
        return Math.max(
                canadian, totalized(tables, residence, canadian, Residence.residenceOn(residence, by), by, away));
    }

    /**
     * The most one agreement totalizes to: the residence in Canada it counts (from its day, US Art. VIII(1)(b)(i)) with
     * what its periods credit before the day; none under its minimum of that residence by then ((ii)), nor, for one
     * abroad, where it doesn't pay there.
     */
    static int totalized(
            OasTables tables,
            OasResidence residence,
            int canadian,
            int canadianBy,
            LocalDate day,
            @Nullable PeriodAbroad away) {
        int best = 0;
        for (var agreement : residence.credits().stream()
                .map(OasResidence.Credit::agreement)
                .distinct()
                .toList()) {
            if (canadianBy - residence.monthsBefore1952() < agreement.getMinimumCanadianResidenceMonths()
                    || (away != null
                            && !agreement
                                    .getPaysAbroad()
                                    .paysIn(
                                            agreement.getCountry(),
                                            away.findCountry().orElse(null)))) {
                continue;
            }
            int months = canadian - residence.monthsBefore1952();
            for (var credit : residence.credits()) {
                if (credit.agreement().equals(agreement)) {
                    months += credited(tables, residence, credit, day);
                }
            }
            best = Math.max(best, months);
        }
        return best;
    }

    /**
     * A period's months before the day, after 18 and from the agreement's day (US Art. VIII(2)(a)), outside the
     * residence in Canada after 65.
     */
    static int credited(OasTables tables, OasResidence residence, OasResidence.Credit credit, LocalDate day) {
        LocalDate at18 = residence.birthDate().plusYears(tables.getAdultAge());
        LocalDate counted = at18.isAfter(credit.agreement().getResidenceFrom())
                ? at18
                : credit.agreement().getResidenceFrom();
        LocalDate from = credit.period().getFrom().isBefore(counted)
                ? counted
                : credit.period().getFrom();
        LocalDate to =
                credit.period().getTo().isAfter(day) ? day : credit.period().getTo();
        List<DatePeriod> parts = List.of(DatePeriod.builder().from(from).to(to).build());
        for (var stay : residence.stays()) {
            parts = without(parts, stay.getFrom(), stay.getTo());
        }
        int months = 0;
        for (var part : parts) {
            if (part.getFrom().isBefore(part.getTo())) {
                months += credit.agreement().getCredit().months(part.getFrom(), part.getTo());
            }
        }
        return months;
    }

    static List<DatePeriod> without(List<DatePeriod> parts, LocalDate start, LocalDate end) {
        var left = new ArrayList<DatePeriod>();
        for (var part : parts) {
            if (!part.getTo().isAfter(start) || !part.getFrom().isBefore(end)) {
                left.add(part);
                continue;
            }
            if (part.getFrom().isBefore(start)) {
                left.add(part.withTo(start));
            }
            if (part.getTo().isAfter(end)) {
                left.add(part.withFrom(end));
            }
        }
        return left;
    }
}
