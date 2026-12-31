package com.jagsits.financial.personal.benefit.cpp;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.validation.MonthsInOrder;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.Value;
import lombok.With;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode
@ToString
@SuperBuilder(toBuilder = true)
@Jacksonized
@CppEarningsRecord.YearsGivenOnce
public final class CppEarningsRecord implements CppPensionSource {

    /**
     * Year → pensionable earnings (nominal). Missing years count as zero.
     */
    @Builder.Default
    @FormLine(
            form = Form.CPP_STATEMENT_OF_CONTRIBUTIONS,
            line = "Your pensionable earnings",
            name = "Your pensionable earnings: base and second additional portions",
            precision = Precision.CENTS)
    Map<Year, @NotNull @PositiveOrZero Money> earnings = Map.of();

    /**
     * Month → the income from pensionable employment received in it (s. 12(1): salary and wages and the taxable
     * benefits with them, computed in accordance with the Income Tax Act), for years not in earnings. A year's
     * contributory salary and wages are its months' that s. 12(1) doesn't leave out: before 18 is reached (a), excluded
     * by reason of disability (b), after an election to stop has effect (c), after 70 is reached (d), or after the month
     * of death, with which the contributory period ends (s. 49(b)(ii)). From the year the pension is first paid in,
     * they're also the year's post-retirement earnings (s. 59.1).
     */
    @Statute(act = Act.CANADA_PENSION_PLAN, section = "12(1)", name = "Contributory salary and wages")
    @Builder.Default
    Map<YearMonth, @NotNull @PositiveOrZero Money> incomeReceived = Map.of();

    /**
     * Year → net self-employment earnings (T1 line 27, CPP Act s. 14: business income minus losses computed under the
     * Income Tax Act), for years not in earnings. Signed: a net loss counts as nil. Prorated by s. 13 months (turning
     * 18 or 70, disability, election to stop; not prorated for death). From the year the pension is first paid in, also
     * counts toward post-retirement benefits (s. 59.1).
     */
    @FormLine(form = Form.T1, line = "27", name = "Net self-employment income", precision = Precision.CENTS)
    @Statute(act = Act.CANADA_PENSION_PLAN, section = "14", name = "Amount of self-employed earnings for a year")
    @Builder.Default
    Map<Year, @NotNull Money> selfEmployedEarnings = Map.of();

    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    FutureEarnings futureEarnings;

    /**
     * Each child's months as a family allowance recipient for it (s. 42(1); Regulations s. 77(1)): an allowance's, or
     * the child's months as the person's qualified dependant, the Canada child benefit's eligible individual for it
     * ((c); the projection gives these, until the child is 18). Of a run whose `childBorn` is given, the
     * calculator keeps the months before the child reaches seven (s. 2(2): the month after the seventh birthday's);
     * one without, as given. s. 48(2) may deduct them from the base's average, s. 49(d) leaves them out of the
     * contributory period in a year at or under the basic exemption, and s. 53.3 to 53.6 attribute the additional
     * parts' earnings for each year with one.
     */
    @Builder.Default
    List<@Valid FamilyAllowanceMonths> familyAllowanceMonths = List.of();

    /**
     * Each disability: what it gives (a disability pension, a post-retirement disability benefit, or nothing) is the
     * calculator's; the months a disability pension is payable for are out of the contributory period (s. 49(c)), given
     * values for the additional pensions (s. 51(1)(b), (c), 51.1, 51.2).
     */
    @Builder.Default
    List<@Valid Disability> disabilities = List.of();

    /**
     * Each division of unadjusted pensionable earnings with a spouse, former spouse or common-law partner (s. 55,
     * 55.1): the years of their cohabitation divided and the other's earnings in them.
     */
    @Builder.Default
    List<@Valid EarningsDivision> divisions = List.of();

    public Optional<FutureEarnings> findFutureEarnings() {
        return Optional.ofNullable(futureEarnings);
    }

    /**
     * The year's contributory salary and wages: earnings', or its months' received, those {@code excluded} by reason
     * of disability left out (s. 12(1)(b)).
     */
    Money earningsIn(Year year, Predicate<YearMonth> excluded) {
        return earningsIn(year, year.atMonth(1), year.atMonth(12), excluded);
    }

    /**
     * Of the year's contributory salary and wages, those received from {@code from} to {@code to}, the months {@code
     * excluded} left out; a year given in earnings, whole: it doesn't say when in the year they were received.
     */
    Money earningsIn(Year year, YearMonth from, YearMonth to, Predicate<YearMonth> excluded) {
        var given = earnings.get(year);
        if (given != null) {
            return given;
        }
        Money received = Money.ZERO;
        for (YearMonth month = from; !month.isAfter(to); month = month.plusMonths(1)) {
            if (!excluded.test(month)) {
                received = received.plus(incomeReceived.getOrDefault(month, Money.ZERO));
            }
        }
        return received;
    }

    /** Net self-employment earnings for {@code year} (s. 14), floored at zero. */
    Money selfEmployedEarningsIn(Year year) {
        return selfEmployedEarnings.getOrDefault(year, Money.ZERO).atLeastZero();
    }

    /** Whether the record gives any positive employment income in {@code year} (s. 13(1.1)(f)). */
    boolean hasEmploymentIncomeIn(Year year) {
        return incomeReceived.entrySet().stream()
                .anyMatch(
                        e -> Year.from(e.getKey()).equals(year) && e.getValue().isPositive());
    }

    /** The years it gives earnings for, by year, by month, or from self-employment. */
    Set<Year> years() {
        var years = new TreeSet<>(earnings.keySet());
        incomeReceived.keySet().forEach(month -> years.add(Year.from(month)));
        years.addAll(selfEmployedEarnings.keySet());
        return years;
    }

    /** With only the months received that {@code contributory} keeps. */
    CppEarningsRecord receivedIn(Predicate<YearMonth> contributory) {
        if (incomeReceived.keySet().stream().allMatch(contributory)) {
            return this;
        }
        var kept = new LinkedHashMap<YearMonth, Money>();
        incomeReceived.forEach((month, amount) -> {
            if (contributory.test(month)) {
                kept.put(month, amount);
            }
        });
        return toBuilder().incomeReceived(kept).build();
    }

    @JsonIgnore
    @Override
    public Type getType() {
        return Type.EARNINGS;
    }

    /**
     * A division of unadjusted pensionable earnings (s. 55, 55.1): the years of the period of cohabitation, from the
     * one the marriage was solemnized or they began to cohabit in to the one before the year they were divorced or
     * began to live separate and apart (Regulations s. 78, 78.1), and the other person's record for them.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @EarningsDivision.YearsInOrder
    @EarningsDivision.TookPlaceFromTo
    public static class EarningsDivision {

        @NotNull
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "55.1(4)", name = "Period for purposes of division")
        Year from;

        @NotNull
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "55.1(4)", name = "Period for purposes of division")
        Year to;

        /**
         * The month the division took place (s. 46(6), "the taking place of the division"): the month the Minister
         * received the judgment's information or the application (Regulations s. 54.2(1)), the earnings attributed and
         * the benefits adjusted from the month after (s. 55.2(9), Regulations s. 54.2(2)). Empty: before the person
         * reached 65 and before the first payment, which only a division whose to is before the years of both can be
         * (DivisionsTookPlace).
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "46(6)", name = "Adjustment after a division after 65")
        @Statute(act = Act.CANADA_PENSION_PLAN_REGULATIONS, section = "54.2(1)", name = "Effective date of a division")
        YearMonth tookPlace;

        @NotNull
        LocalDate spouseBirthDate;

        /**
         * Year → the other person's pensionable earnings (their Statement of Contributions'). Missing years count as
         * zero.
         */
        @Builder.Default
        @FormLine(
                form = Form.CPP_STATEMENT_OF_CONTRIBUTIONS,
                line = "Your pensionable earnings",
                name = "Your pensionable earnings: base and second additional portions",
                precision = Precision.CENTS)
        Map<Year, @NotNull @PositiveOrZero Money> spouseEarnings = Map.of();

        /**
         * The first month the other person's retirement pension was payable (s. 55.2(8)(c)); empty: none in the years.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "55.2(8)", name = "No division")
        YearMonth spouseRetirementPensionFrom;

        /**
         * The months excluded from the other person's contributory period by reason of disability (s. 55.2(8)(d),
         * 49(c)): each from the month they were deemed disabled to the last their disability pension was payable (the
         * calculator has their credits, not their record, to decide it).
         */
        @Builder.Default
        List<@Valid Disability> spouseDisabilities = List.of();

        public Optional<YearMonth> findSpouseRetirementPensionFrom() {
            return Optional.ofNullable(spouseRetirementPensionFrom);
        }

        public Optional<YearMonth> findTookPlace() {
            return Optional.ofNullable(tookPlace);
        }

        boolean spouseExcludedByDisability(YearMonth month) {
            return spouseDisabilities.stream().anyMatch(d -> d.excludes(month));
        }

        /**
         * from is no later than to; reported on to.
         */
        @Documented
        @Constraint(validatedBy = YearsInOrder.Validator.class)
        @Target(TYPE)
        @Retention(RUNTIME)
        @interface YearsInOrder {

            String message() default "must not be before from";

            Class<?>[] groups() default {};

            Class<? extends Payload>[] payload() default {};

            class Validator implements ConstraintValidator<YearsInOrder, EarningsDivision> {

                @SuppressWarnings("ConstantValue")
                @Override
                public boolean isValid(EarningsDivision division, ConstraintValidatorContext context) {
                    if (division == null
                            || division.getFrom() == null
                            || division.getTo() == null
                            || !division.getTo().isBefore(division.getFrom())) {
                        return true;
                    }
                    context.disableDefaultConstraintViolation();
                    new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "to");
                    return false;
                }
            }
        }

        /**
         * A division takes place in its to year at the earliest: there for a divorce with no year apart, or a death
         * during the year apart (s. 55.1(1)(c)(i)). Reported on tookPlace.
         */
        @Documented
        @Constraint(validatedBy = TookPlaceFromTo.Validator.class)
        @Target(TYPE)
        @Retention(RUNTIME)
        @interface TookPlaceFromTo {

            String message() default "must not be before the year of to";

            Class<?>[] groups() default {};

            Class<? extends Payload>[] payload() default {};

            class Validator implements ConstraintValidator<TookPlaceFromTo, EarningsDivision> {

                @SuppressWarnings("ConstantValue")
                @Override
                public boolean isValid(EarningsDivision division, ConstraintValidatorContext context) {
                    if (division == null
                            || division.getTo() == null
                            || division.tookPlace == null
                            || !Year.from(division.tookPlace).isBefore(division.getTo())) {
                        return true;
                    }
                    context.disableDefaultConstraintViolation();
                    new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "tookPlace");
                    return false;
                }
            }
        }
    }

    /** No month received is in a year earnings gives. Reported on incomeReceived. */
    @Documented
    @Constraint(validatedBy = YearsGivenOnce.Validator.class)
    @Target(TYPE)
    @Retention(RUNTIME)
    @interface YearsGivenOnce {

        String message() default "must not have a month of a year earnings gives";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};

        class Validator implements ConstraintValidator<YearsGivenOnce, CppEarningsRecord> {

            @SuppressWarnings("ConstantValue")
            @Override
            public boolean isValid(CppEarningsRecord record, ConstraintValidatorContext context) {
                if (record == null || record.getEarnings() == null) {
                    return true;
                }
                context.disableDefaultConstraintViolation();
                var violations = new Violations(context);
                if (record.getIncomeReceived() != null
                        && record.getIncomeReceived().keySet().stream()
                                .anyMatch(month ->
                                        month != null && record.getEarnings().containsKey(Year.from(month)))) {
                    violations.at(context.getDefaultConstraintMessageTemplate(), "incomeReceived");
                }
                if (record.getSelfEmployedEarnings() != null
                        && record.getSelfEmployedEarnings().keySet().stream()
                                .anyMatch(year ->
                                        year != null && record.getEarnings().containsKey(year))) {
                    violations.at("must not have a year earnings gives", "selfEmployedEarnings");
                }
                return violations.none();
            }
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @MonthsInOrder
    public static class FamilyAllowanceMonths implements MonthsInOrder.Run {

        @NotNull
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "48(2)", name = "Child-rearing drop-out")
        YearMonth from;

        @NotNull
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "48(2)", name = "Child-rearing drop-out")
        YearMonth to;

        /**
         * The child's birth month: the calculator keeps the run's months before the child reaches seven (Regulations
         * s. 77(1)(c)'s "under seven years of age"; s. 2(2)), and s. 44(2.2)(b)(i) asks the year it reached seven;
         * empty: not known, the run read as given.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        YearMonth childBorn;

        boolean includes(YearMonth month) {
            return !month.isBefore(from) && !month.isAfter(to);
        }

        public Optional<YearMonth> findChildBorn() {
            return Optional.ofNullable(childBorn);
        }

        // Read by validation, before to is checked.
        @Override
        @SuppressWarnings("OptionalOfNullableMisuse")
        public Optional<YearMonth> findTo() {
            return Optional.ofNullable(to);
        }
    }

    /**
     * A disability: from the month deemed disabled (s. 42(2)(b): when determined, but not earlier than 15 months before
     * the application) to the month the contributor ceases to be disabled (s. 70(1)(a); empty: not before 65).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @MonthsInOrder
    public static class Disability implements MonthsInOrder.Run {

        @NotNull
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "42(2)(b)", name = "Deemed disabled")
        YearMonth from;

        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "42(2)(b)", name = "Deemed disabled")
        YearMonth to;

        /**
         * The month s. 51.3 deems for s. 51.1 and 51.2, "without regard to the time when their application was made",
         * where the minimum qualifying period is also counted for a late applicant (s. 44(1)(b)(ii), (h)(ii)); empty:
         * from.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "51.3", name = "Time when contributor deemed disabled")
        YearMonth becameDisabled;

        /**
         * The month the application for a disability pension was made, which S.C. 2007, c. 11, s. 36 asks of s.
         * 44(2)(a)(i.1)'s 25 years; empty: the month deemed.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        YearMonth applied;

        @Override
        public Optional<YearMonth> findTo() {
            return Optional.ofNullable(to);
        }

        public Optional<YearMonth> findApplied() {
            return Optional.ofNullable(applied);
        }

        public Optional<YearMonth> findBecameDisabled() {
            return Optional.ofNullable(becameDisabled);
        }

        /**
         * A division's spouse's month excluded by reason of disability (s. 49(c)): after the one deemed disabled, to
         * {@code to}, the last their pension was payable.
         */
        boolean excludes(YearMonth month) {
            return month.isAfter(from) && findTo().filter(month::isAfter).isEmpty();
        }
    }
}
