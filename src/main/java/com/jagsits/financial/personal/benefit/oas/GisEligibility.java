package com.jagsits.financial.personal.benefit.oas;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.reference.ByYear;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * What the Act's eligibility rules make of a person's facts for a month (GisRequest.PersonalInformation): whether a
 * pension may be paid for it (s. 9, 11(7)(b)), whether the supplement may be (s. 11(7)(c), (d)), and whether they
 * qualify for an Allowance by age, residence and the application's approval (s. 19(1), (6)(c), 21(1), (9)(b); Regs s.
 * 12; s. 23(1)).
 */
@RequiredArgsConstructor
final class GisEligibility {

    private final ByYear<OasTables> tables;

    private OasTables tables(YearMonth month) {
        return tables.forYear(Year.from(month));
    }

    /** From its first month, but in a month its payment is suspended (s. 9(1), (3)). */
    static boolean pensionPaid(GisRequest.PersonalInformation person, YearMonth month) {
        return person.findOasPensionFrom().filter(from -> !month.isBefore(from)).isPresent()
                && person.getOasSuspensions().stream().noneMatch(s -> s.covers(month));
    }

    /** Alive on the month's first day. */
    static boolean alive(GisRequest.PersonalInformation person, YearMonth month) {
        return person.findDateOfDeath().filter(d -> d.isBefore(month.atDay(1))).isEmpty();
    }

    /**
     * s. 11(7)(c), (d): none for a month throughout which they're outside Canada after six months, or don't reside in
     * Canada, having ceased to six months before it began, whatever their years of residence; one they resume residence
     * in by its end is paid.
     */
    boolean supplementPayable(GisRequest.PersonalInformation person, YearMonth month) {
        LocalDate sixMonthsBefore = month.atDay(1).minusMonths(absentMonths(month));
        return person.getPeriodsAbroad().stream()
                        .noneMatch(p -> p.getType() == PeriodAbroad.Type.CEASED_TO_RESIDE
                                && !p.getFrom().isAfter(sixMonthsBefore)
                                && p.until().isAfter(month.atEndOfMonth()))
                && !outsideCanadaSixMonths(person, month);
    }

    /**
     * Away from a day in or before the seventh month before it, back after it ends, the month they left not counted
     * (s. 11(7)(c), 19(6)(c), 21(9)(b)). A period of non-residence is time outside Canada too.
     */
    private boolean outsideCanadaSixMonths(GisRequest.PersonalInformation person, YearMonth month) {
        return person.getPeriodsAbroad().stream()
                .anyMatch(p -> !month.isBefore(YearMonth.from(p.getFrom()).plusMonths(absentMonths(month) + 1L))
                        && p.until().isAfter(month.atEndOfMonth()));
    }

    private int absentMonths(YearMonth month) {
        return tables(month).getSuspensionMonthsAfterLeaving();
    }

    /** Resident in Canada on the day: not from the first day of a period of non-residence to the day before they're back. */
    static boolean residesInCanada(GisRequest.PersonalInformation person, LocalDate day) {
        return residentOn(person.getPeriodsAbroad(), day);
    }

    /** s. 19(1)(b), 21(1)(a): from the month after the 60th birthday to the month of the 65th. */
    boolean allowanceAge(GisRequest.PersonalInformation person, YearMonth month) {
        return !month.isBefore(allowanceFrom(person))
                && !month.isAfter(YearMonth.from(
                        person.getBirthDate().plusYears(tables(month).getEarliestAge())));
    }

    YearMonth allowanceFrom(GisRequest.PersonalInformation person) {
        var birth = person.getBirthDate();
        return YearMonth.from(birth.plusYears(tables(YearMonth.from(birth)).getAllowanceAge()))
                .plusMonths(1);
    }

    /**
     * An Allowance's age, the approval's residence (s. 19(1)(c), 21(1)(b); no partial Allowance but under an
     * agreement, which the facts don't give) and no six months outside Canada (s. 19(6)(c), 21(9)(b)).
     *
     * @param pensionerApproved the day the pension of the pensioner they are (or were) the spouse of was approved
     * @param deceased the day a survivor's spouse died; null for the Allowance
     */
    boolean qualifiesForAllowance(
            GisRequest.PersonalInformation person,
            @Nullable LocalDate pensionerApproved,
            @Nullable LocalDate deceased,
            YearMonth month) {
        var approval = approval(person, pensionerApproved, deceased);
        return allowanceAge(person, month)
                && !month.isBefore(approval.payableFrom())
                && residedBeforeApproval(person, approval.approved())
                && !outsideCanadaSixMonths(person, month);
    }

    /**
     * The application's approval: the day it is effective, whose eve s. 19(1)(c) and 21(1)(b) test residence on, and
     * payment from the first month after it (s. 23(1): "shall commence in the first month after the application
     * therefor has been approved"). Given (allowanceApproved), it stands, effective its month's first day or the 60th
     * birthday where that's later (Regulations s. 12(2)(b)): for a survivor whose joint application covered the
     * payment period of the death or the next (s. 21(5): "no application is required"), payment from the month after
     * the death, else from the later of the month after the approval and that month (s. 21(6)). Not given, worked
     * out from the application (below).
     */
    private Approval approval(
            GisRequest.PersonalInformation person, @Nullable LocalDate pensionerApproved, @Nullable LocalDate death) {
        var given = person.findAllowanceApproved();
        if (given.isEmpty()) {
            return fromApplication(person, pensionerApproved, death);
        }
        YearMonth own = allowanceFrom(person);
        if (death == null) {
            return Approval.of(own, approvalDay(person, given.get()));
        }
        YearMonth died = YearMonth.from(death);
        YearMonth survivor = later(own, died.plusMonths(1));
        if (!given.get().isAfter(died) && jointCoversDeath(person, died)) {
            return Approval.builder()
                    .payableFrom(survivor)
                    .approved(approvalDay(person, given.get()))
                    .build();
        }
        return Approval.of(
                survivor,
                given.filter(a -> a.isAfter(died))
                        .map(a -> approvalDay(person, a))
                        .orElseGet(() -> entitled(person, earliest(person, death))));
    }

    /**
     * Regulations s. 12(1) to (3): the approval is effective the day they became entitled, but not before a year before
     * the application was received (the first day from then that they are, s. 19(1)(c) asking residence the day
     * before it); received when they were first entitled where the request doesn't say. A couple's
     * joint application, made while both lived (received before the death) by a spouse entitled to the Allowance
     * then, is the survivor's while it covers the payment period of the death or the next (Act s. 21(5)), payment from
     * the month after the death (s. 21(6)); else the survivor's own.
     */
    private Approval fromApplication(
            GisRequest.PersonalInformation person, @Nullable LocalDate pensionerApproved, @Nullable LocalDate death) {
        YearMonth own = allowanceFrom(person);
        var asSpouse =
                Optional.ofNullable(pensionerApproved).map(approved -> entitled(person, earliest(person, approved)));
        if (death == null) {
            return Approval.of(own, asSpouse.orElseGet(() -> entitled(person, earliest(person, null))));
        }
        YearMonth died = YearMonth.from(death);
        YearMonth survivor = later(own, died.plusMonths(1));
        boolean jointBefore = asSpouse.filter(day -> day.isBefore(death)).isPresent()
                && person.findAllowanceApplicationReceived()
                        .filter(r -> !r.isBefore(death))
                        .isEmpty();
        if (jointBefore && jointCoversDeath(person, died)) {
            return Approval.builder()
                    .payableFrom(survivor)
                    .approved(asSpouse.get())
                    .build();
        }
        return Approval.of(survivor, entitled(person, earliest(person, death)));
    }

    /**
     * The earliest day an approval can be effective: the 60th birthday (Regulations s. 12(2)(b)), {@code after} (a
     * survivor's spouse's death, or the pensioner's approval), and a year before the application was received (s.
     * 12(1) to (3)), the latest.
     */
    private LocalDate earliest(GisRequest.PersonalInformation person, @Nullable LocalDate after) {
        LocalDate day = after == null ? sixty(person) : later(sixty(person), after);
        return person.findAllowanceApplicationReceived()
                .map(received -> later(received.minusYears(1), day))
                .orElse(day);
    }

    /**
     * s. 19(1) asks the spouse of a pensioner, "a person whose application for a pension has been approved" (s. 2): the
     * approval is effective no earlier than the 65th birthday (Regulations s. 5(1)(d), (2)(b), (3): an automatic
     * enrolment's on it), and is taken as made by the first day of the month before the pension's first (a
     * convention: the facts give the first month paid), the later.
     */
    Optional<LocalDate> pensionApproved(GisRequest.PersonalInformation pensioner) {
        var birth = pensioner.getBirthDate();
        LocalDate sixtyFive = birth.plusYears(tables(YearMonth.from(birth)).getEarliestAge());
        return pensioner
                .findOasPensionFrom()
                .map(from -> later(from.minusMonths(1).atDay(1), sixtyFive));
    }

    /** A late spouse's, their birth not given: by the first day of the month before the pension's first. */
    static Optional<LocalDate> pensionApproved(GisRequest.DeceasedSpouse late) {
        return late.findOasPensionFrom().map(from -> from.minusMonths(1).atDay(1));
    }

    /** Effective the month's first day, or the 60th birthday where that's later (Regulations s. 12(2)(b)). */
    private LocalDate approvalDay(GisRequest.PersonalInformation person, YearMonth approved) {
        return later(sixty(person), approved.atDay(1));
    }

    /**
     * Regulations s. 12(2)(c), (3)(b): the first day from {@code from} they are entitled under s. 19 or 21: their
     * residence after 18 has reached ten years (s. 19(1)(c), 21(1)(b)), and, under twenty years, they reside in Canada
     * the day before it, else the day after they're back.
     */
    private LocalDate entitled(GisRequest.PersonalInformation person, LocalDate from) {
        var at = tables(YearMonth.from(from));
        LocalDate day = resides(person, at.getMinimumResidencyYears())
                .map(t -> later(t, from))
                .orElse(from);
        while (!residedBefore(person, day, at.getMinimumResidencyYearsAbroad())
                && !residentOn(person.getPeriodsAbroad(), day.minusDays(1))) {
            LocalDate eve = day.minusDays(1);
            var away = person.getPeriodsAbroad().stream()
                    .filter(p -> p.getType() == PeriodAbroad.Type.CEASED_TO_RESIDE
                            && !p.getFrom().isAfter(eve)
                            && p.until().isAfter(eve))
                    .findFirst();
            if (away.isEmpty() || away.get().findTo().isEmpty()) {
                return day;
            }
            day = away.get().until().plusDays(1);
        }
        return day;
    }

    private LocalDate sixty(GisRequest.PersonalInformation person) {
        var birth = person.getBirthDate();
        return birth.plusYears(tables(YearMonth.from(birth)).getAllowanceAge());
    }

    private static <T extends Comparable<? super T>> T later(T a, T b) {
        return a.compareTo(b) >= 0 ? a : b;
    }

    /** The day it is effective, payment from the later of the month after it and {@code from} (s. 21(6), 23). */
    @Builder(toBuilder = true)
    private record Approval(YearMonth payableFrom, LocalDate approved) {
        Approval {
            requireNonNull(payableFrom);
            requireNonNull(approved);
        }

        static Approval of(YearMonth from, LocalDate approved) {
            return Approval.builder()
                    .payableFrom(later(from, YearMonth.from(approved).plusMonths(1)))
                    .approved(approved)
                    .build();
        }
    }

    /**
     * s. 19(1)(c), 21(1)(b): resided in Canada after 18 "prior to the day on which their application is approved for an
     * aggregate period of at least ten years and, where that aggregate period is less than twenty years, was resident
     * in Canada on the day preceding" it.
     */
    private boolean residedBeforeApproval(GisRequest.PersonalInformation person, LocalDate approved) {
        var at = tables(YearMonth.from(approved));
        return residedBefore(person, approved, at.getMinimumResidencyYears())
                && (residedBefore(person, approved, at.getMinimumResidencyYearsAbroad())
                        || residentOn(person.getPeriodsAbroad(), approved.minusDays(1)));
    }

    private boolean residedBefore(GisRequest.PersonalInformation person, LocalDate day, int years) {
        return resides(person, years).filter(from -> !day.isBefore(from)).isPresent();
    }

    /**
     * The day the aggregate residence after 18 reaches {@code years}: the residence on a day is the residence given at
     * 65 less the time they reside in Canada between that day and the 65th birthday. So counted back from the 65th
     * birthday over the stretches they reside in, their periods of non-residence left out: the last stretch in years
     * and months, as the residence is given, any earlier one in days. None where the residence at 65 is short of it.
     */
    private Optional<LocalDate> resides(GisRequest.PersonalInformation person, int years) {
        var birth = person.getBirthDate();
        var at = tables(YearMonth.from(birth));
        long atEnd = person.findResidencyYears().orElse(at.getFullResidencyYears()) * 12L + person.getResidencyMonths();
        long beyond = atEnd - years * 12L;
        if (beyond < 0) {
            return Optional.empty();
        }
        LocalDate end = birth.plusYears(at.getEarliestAge());
        var away = person.getPeriodsAbroad().stream()
                .filter(p -> p.getType() == PeriodAbroad.Type.CEASED_TO_RESIDE
                        && p.getFrom().isBefore(end))
                .sorted(Comparator.comparing(PeriodAbroad::getFrom).reversed())
                .toList();
        long days = -1;
        LocalDate stretchEnd = end;
        for (var p : away) {
            LocalDate back = p.until();
            if (back.isBefore(stretchEnd)) {
                LocalDate reached = days < 0 ? stretchEnd.minusMonths(beyond) : stretchEnd.minusDays(days);
                if (!reached.isBefore(back)) {
                    return Optional.of(reached);
                }
                days = ChronoUnit.DAYS.between(reached, back);
            }
            if (p.getFrom().isBefore(stretchEnd)) {
                stretchEnd = p.getFrom();
            }
        }
        return Optional.of(days < 0 ? stretchEnd.minusMonths(beyond) : stretchEnd.minusDays(days));
    }

    private static boolean residentOn(List<PeriodAbroad> periods, LocalDate day) {
        return periods.stream()
                .noneMatch(p -> p.getType() == PeriodAbroad.Type.CEASED_TO_RESIDE
                        && !p.getFrom().isAfter(day)
                        && p.until().isAfter(day));
    }

    /**
     * s. 21(5): a joint application "for months in the payment period of the pensioner's death or the following payment
     * period" can only be for months the spouse is of the Allowance's age.
     */
    private boolean jointCoversDeath(GisRequest.PersonalInformation person, YearMonth death) {
        var period = BenefitYear.of(death);
        return Stream.concat(period.months().stream(), period.next().months().stream())
                .anyMatch(month -> allowanceAge(person, month));
    }

    /**
     * s. 2 "survivor", from the month after the death (s. 21(6)), to the end of the month they marry or become a
     * common-law partner again (s. 21(8): it ceases "on the expiration of the month in which" they cease to be one).
     */
    static boolean survivorIn(GisRequest.PersonalInformation person, LocalDate death, YearMonth month) {
        return month.isAfter(YearMonth.from(death))
                && person.findMarriedSinceDeath()
                        .filter(d -> YearMonth.from(d).isBefore(month))
                        .isEmpty();
    }
}
