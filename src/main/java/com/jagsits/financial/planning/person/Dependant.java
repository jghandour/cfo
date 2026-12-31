package com.jagsits.financial.planning.person;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.MonthPeriod;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.MonthsInOrder;
import com.jagsits.financial.common.validation.PeriodsInOrder;
import com.jagsits.financial.planning.common.PlanReference;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * A child or parent/grandparent dependant in the household. Child dependants may attend school (with eligible tuition
 * fees), earn income, receive RESP educational assistance payments, and qualify for child/sales-tax benefits; parents
 * and grandparents qualify only for dependant tax credits (caregiver, eligible dependant, disability transfer, medical),
 * and may carry an optional {@code lifeExpectancy}. Dependants file a single-person tax return when they have income
 * or tuition to report.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@ValidDependant
@ValidInfirmity
public class Dependant implements Person {

    /** Whether the dependant is a child of the plan's taxpayers or a parent or grandparent of a taxpayer. */
    public enum Type {
        CHILD,
        PARENT_OR_GRANDPARENT
    }

    @NotNull
    @NotBlank
    PersonId id;

    @Nullable
    String name;

    /**
     * How they are related to the taxpayers who claim them: a child (ITA s. 252(1)) or a parent or grandparent of a
     * taxpayer (s. 118(6)(b), s. 252(2)). Left out: CHILD.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "251(6)", name = "Blood relationship, etc.")
    @Statute(act = Act.INCOME_TAX_ACT, section = "252(1)", name = "Words referring to a child")
    @NotNull
    @Builder.Default
    Type type = Type.CHILD;

    /**
     * For a PARENT_OR_GRANDPARENT dependant, the taxpayers whose parent or grandparent they are (ITA s. 118(6)(b));
     * empty: all taxpayers in the plan. Must be empty for a child dependant (use ParentRelationship instead).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "118(6)", name = "Definition of dependant")
    @Builder.Default
    List<
                    @NotNull @NotBlank
                    @PlanReference(value = PlanReference.Kind.TAXPAYER, message = "must be a taxpayer id") PersonId>
            descendantIds = List.of();

    /**
     * May be after the start for a child: they count from the year they're born. A parent or grandparent must be 18 or
     * older in the plan's start year.
     */
    @NotNull
    LocalDate birthDate;

    /**
     * Optional age they are taken to live to (alive through the calendar year they reach it; at most 120, matching the
     * personal tax return's dependant age cap). Left out: alive throughout the plan.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @PositiveOrZero
    @Max(120)
    Integer lifeExpectancy;

    @Statute(act = Act.INCOME_TAX_ACT, section = "118.3(1)", name = "Credit for mental or physical impairment")
    boolean disabilityTaxCredit;

    /** A claimant claims the caregiver amount for them. Left out when dating infirmity with infirmFrom/infirmTo. */
    boolean infirm;

    /**
     * The first day they rely on a claimant because of mental or physical infirmity (ITA s. 118(1)(d), s. 118(1)(b) D:
     * "at any time in the year", so any calendar year overlapping infirmFrom to infirmTo counts). Empty with no
     * infirmTo: use infirm.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate infirmFrom;

    /**
     * The last day they rely on a claimant because of mental or physical infirmity; empty with infirmFrom: no end.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate infirmTo;

    /**
     * The parent who is the family allowance recipient for the child to its seventh birthday (CPP Act s. 42(1)), while
     * alive: the one paid its Canada child benefit (CPP Regulations s. 77(1)(c)) or the other, where they stayed home
     * as its primary caregiver ((a)), to the child's death's month: the six after it, deemed by ITA s. 122.62(9), are
     * (c)'s alone. Empty: the one paid the benefit, the first of its parents alive.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PersonId familyAllowanceRecipientId;

    /**
     * The parent its parents agree claims the amount for an eligible dependant for it (ITA s. 118(1)(b)) where more than
     * one of them could for a year: "the individual by whom the deduction may be made" (s. 118(4)(b)), which the sales
     * tax credits read (s. 122.5(3.005)(c)). Empty: where two could, they haven't agreed, and neither has it.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "118(4)(b)", name = "Individual by whom the deduction may be made")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PersonId eligibleDependantClaimantId;

    /**
     * The months its two parents, not cohabiting spouses of each other, are each a shared-custody parent of it (ITA s.
     * 122.6: each lives with it at least 40% of the time or about equally): each of its parents in the plan is then its
     * eligible individual, paid half (s. 122.61(1.1)).
     */
    @Builder.Default
    @PeriodsInOrder
    List<@Valid @NotNull MonthPeriod> sharedCustody = List.of();

    /** A dependent child for a parent's CPP child's benefits (CPP Act s. 42(1) "dependent child" (b)). */
    @Builder.Default
    List<@Valid SchoolAttendance> school = List.of();

    /**
     * The plan's corporations whose business and affairs they manage, while under 18, without a significant degree of
     * influence by a parent (ITA s. 256(1.3)'s exception).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.3)", name = "Parent deemed to own shares")
    @Builder.Default
    List<
                    @NotNull
                    @PlanReference(value = PlanReference.Kind.CORPORATION, message = "must be a corporation id")
                    CorporationId>
            independentlyManagedCorporationIds = List.of();

    public Optional<PersonId> findFamilyAllowanceRecipientId() {
        return Optional.ofNullable(familyAllowanceRecipientId);
    }

    public Optional<PersonId> findEligibleDependantClaimantId() {
        return Optional.ofNullable(eligibleDependantClaimantId);
    }

    public Optional<Integer> findLifeExpectancy() {
        return Optional.ofNullable(lifeExpectancy);
    }

    public Optional<Year> findLastYear() {
        return Optional.ofNullable(lifeExpectancy).map(years -> Year.of(birthDate.getYear() + years));
    }

    /** Whether this dependant is alive in {@code year} (their {@code lifeExpectancy} year inclusive if given). */
    public boolean isAliveIn(Year year) {
        return findLastYear().map(last -> !year.isAfter(last)).orElse(true);
    }

    /** Whether this dependant is alive after {@code date} (death falls on December 31 of {@link #findLastYear()}). */
    public boolean isAliveAfter(LocalDate date) {
        return findLastYear().map(last -> Years.lastDay(last).isAfter(date)).orElse(true);
    }

    @Override
    public Optional<LocalDate> findInfirmFrom() {
        return Optional.ofNullable(infirmFrom);
    }

    @Override
    public Optional<LocalDate> findInfirmTo() {
        return Optional.ofNullable(infirmTo);
    }

    /** Whether this dependant is enrolled in any school term overlapping {@code year}. */
    public boolean isEnrolledIn(Year year) {
        return attendanceIn(year).isPresent();
    }

    /**
     * Whether full-time school terms cover more than three calendar months (more than 13 weeks) in {@code year},
     * making a dependant without an eligible dependant an ineligible individual for the Canada workers benefit (ITA s.
     * 122.7(1) "ineligible individual" (b)).
     */
    public boolean isFullTimeStudentOver13WeeksIn(Year year) {
        YearMonth jan = year.atMonth(Month.JANUARY);
        YearMonth dec = year.atMonth(Month.DECEMBER);
        int months = 0;
        for (var term : school) {
            if (term.getAttendance() != SchoolAttendance.Attendance.FULL_TIME
                    || term.getTo().isBefore(jan)
                    || term.getFrom().isAfter(dec)) {
                continue;
            }
            int startMonth = term.getFrom().isAfter(jan) ? term.getFrom().getMonthValue() : 1;
            int endMonth = term.getTo().isBefore(dec) ? term.getTo().getMonthValue() : 12;
            for (int m = startMonth; m <= endMonth; m++) {
                months |= 1 << (m - 1);
            }
            if (Integer.bitCount(months) > 3) {
                return true;
            }
        }
        return false;
    }

    /**
     * Highest enrollment status in {@code year} ({@code FULL_TIME} if any full-time term overlaps {@code year}, else
     * {@code PART_TIME} if any part-time term overlaps {@code year}, else empty).
     */
    public Optional<SchoolAttendance.Attendance> attendanceIn(Year year) {
        YearMonth jan = year.atMonth(Month.JANUARY);
        YearMonth dec = year.atMonth(Month.DECEMBER);
        SchoolAttendance.Attendance best = null;
        for (var term : school) {
            if (!term.getTo().isBefore(jan) && !term.getFrom().isAfter(dec)) {
                if (term.getAttendance() == SchoolAttendance.Attendance.FULL_TIME) {
                    return Optional.of(SchoolAttendance.Attendance.FULL_TIME);
                }
                best = SchoolAttendance.Attendance.PART_TIME;
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * Eligible tuition fees (ITA s. 118.5(1)) in {@code year}: each school term's {@code tuition} prorated by the
     * months of that term falling in {@code year}.
     */
    public Money tuitionIn(Year year) {
        YearMonth jan = year.atMonth(Month.JANUARY);
        YearMonth dec = year.atMonth(Month.DECEMBER);
        WorkingMoney total = WorkingMoney.ZERO;
        for (var term : school) {
            if (!term.getTuition().isPositive()
                    || term.getTo().isBefore(jan)
                    || term.getFrom().isAfter(dec)) {
                continue;
            }
            YearMonth overlapStart = term.getFrom().isAfter(jan) ? term.getFrom() : jan;
            YearMonth overlapEnd = term.getTo().isBefore(dec) ? term.getTo() : dec;
            long monthsInYear = ChronoUnit.MONTHS.between(overlapStart, overlapEnd) + 1;
            long totalMonths = ChronoUnit.MONTHS.between(term.getFrom(), term.getTo()) + 1;
            if (monthsInYear == totalMonths) {
                total = total.plus(term.getTuition().toWorking());
            } else {
                total = total.plus(term.getTuition()
                        .times(BigDecimal.valueOf(monthsInYear))
                        .dividedBy(BigDecimal.valueOf(totalMonths)));
            }
        }
        return total.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @MonthsInOrder
    public static class SchoolAttendance implements MonthsInOrder.Run {

        @NotNull
        YearMonth from;

        @NotNull
        YearMonth to;

        @NotNull
        Attendance attendance;

        /**
         * Eligible tuition fees for this school period (ITA s. 118.5(1), T1 Schedule 11 line 32000), allocated
         * pro-rata across the calendar years the period spans.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.5(1)", name = "Tuition credit")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money tuition = Money.ZERO;

        // Read by validation, before to is checked.
        @Override
        @SuppressWarnings("OptionalOfNullableMisuse")
        public Optional<YearMonth> findTo() {
            return Optional.ofNullable(to);
        }

        public enum Attendance {
            FULL_TIME,
            PART_TIME
        }
    }
}
