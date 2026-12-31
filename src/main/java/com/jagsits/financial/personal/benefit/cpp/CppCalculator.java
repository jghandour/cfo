package com.jagsits.financial.personal.benefit.cpp;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.validation.MonthsInOrder;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.NavigableMap;
import java.util.Optional;
import lombok.*;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.annotation.JsonSerialize;

/**
 * The CPP retirement pension for one person (reference/cpp/retirement-pension.json), its one entry point for the
 * endpoint, the projection and the specification: by start age from 60 to 70, or on one start with its amounts in pay,
 * a survivor's basis and qualification, and post-retirement benefits for the years asked. Its rules beside the pension
 * are {@link CppRules}'.
 */
public interface CppCalculator extends Calculator {

    CppEstimateResponse calculate(CppEstimateRequest request);

    /**
     * Which starts are estimated, by "_type": each start age from 60 to 70, one of them with its contributory period
     * (EACH_AGE), or one start with its amounts in pay to scheduleUntil (ONE_START).
     */
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    @JsonSubTypes({
        @JsonSubTypes.Type(value = EachAge.class, name = "EACH_AGE"),
        @JsonSubTypes.Type(value = OneStart.class, name = "ONE_START")
    })
    sealed interface Starts permits EachAge, OneStart {

        @JsonIgnore
        Starts.Type getType();

        default Optional<YearMonth> findFirstPayment() {
            return Optional.empty();
        }

        default Optional<Death> findDeath() {
            return Optional.empty();
        }

        Optional<YearMonth> findElectedToStop();

        default List<PostRetirementEarnings> postRetirementEarnings() {
            return List.of();
        }

        @JsonIgnore
        default boolean isEachAge() {
            return getType() == Starts.Type.EACH_AGE;
        }

        @JsonIgnore
        default OneStart getOneStart() {
            throw new IllegalStateException("Expected ONE_START starts, got " + getType());
        }

        enum Type {
            EACH_AGE,
            ONE_START
        }
    }

    @Getter
    @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
    @EqualsAndHashCode
    @ToString
    @SuperBuilder(toBuilder = true)
    @Jacksonized
    final class EachAge implements Starts {

        /**
         * Start age whose year-by-year detail is returned. Empty: the standard age
         * (reference/cpp/retirement-pension.json).
         */
        @EstimatedStartAge
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Integer detailStartAge;

        /**
         * The month the contributor elects to stop contributing (s. 12(1)(c)(ii), form CPT30), in effect from the first
         * of the next (s. 12(1.1)(b)); empty: no election. It can be made only while a retirement pension is payable
         * ((c)(i)), so it has effect for a start age first paid by then: the income received after it isn't in that
         * start's year's contributory salary and wages. A later start's pension isn't payable when it's made, so it
         * has none there.
         */
        @FormLine(form = Form.CPT30, line = "Part C", name = "Election to stop making CPP contributions")
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "12(1)(c)(ii)", name = "Contributory salary and wages")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        YearMonth electedToStop;

        public Optional<Integer> findDetailStartAge() {
            return Optional.ofNullable(detailStartAge);
        }

        @Override
        public Optional<YearMonth> findElectedToStop() {
            return Optional.ofNullable(electedToStop);
        }

        @JsonIgnore
        @Override
        public Starts.Type getType() {
            return Starts.Type.EACH_AGE;
        }
    }

    /**
     * The pension first paid in firstPayment (or, where a disability pension ceases for reaching 65, the month after
     * the 65th birthday's if earlier: s. 70(2) deems it applied for then), with its amounts in pay to scheduleUntil;
     * what each of the record's disabilities gives.
     */
    @Getter
    @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
    @EqualsAndHashCode
    @ToString
    @SuperBuilder(toBuilder = true)
    @Jacksonized
    @ScheduleFromFirstPayment
    @EarnedAfterPension
    @ElectedWhilePayable
    @ValidAssignment
    final class OneStart implements Starts {

        @NotNull
        YearMonth firstPayment;

        @NotNull
        YearMonth scheduleUntil;

        /**
         * The contributor's death; empty: none asked.
         */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Death death;

        /**
         * Each year's earnings once the pension is paid, for its post-retirement benefit (s. 59.1).
         */
        @Builder.Default
        List<@Valid PostRetirementEarnings> postRetirementEarnings = List.of();

        /**
         * The month the contributor elects to stop contributing (s. 12(1)(c)(ii), form CPT30), in effect from the first
         * of the next (s. 12(1.1)(b)); empty: no election. In its year the maximums are prorated to its months (s.
         * 17(b), 17.1(b), 19(b)), and no later year's pay is contributory.
         */
        @FormLine(form = Form.CPT30, line = "Part C", name = "Election to stop making CPP contributions")
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "12(1)(c)(ii)", name = "Contributory salary and wages")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        YearMonth electedToStop;

        /**
         * Post-retirement benefits already in pay in asOfYear, a year's, in its dollars.
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "59.1", name = "Amount of post-retirement benefit")
        Money postRetirementBenefitsInPay = Money.ZERO;

        /** s. 65.1; empty: none. */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Assignment assignment;

        /** s. 44(1)(e), (f). */
        @Builder.Default
        List<@Valid Child> children = List.of();

        @Override
        @SuppressWarnings("ConstantValue")
        public Optional<YearMonth> findFirstPayment() {
            return Optional.ofNullable(firstPayment);
        }

        @Override
        public Optional<Death> findDeath() {
            return Optional.ofNullable(death);
        }

        public Optional<Assignment> findAssignment() {
            return Optional.ofNullable(assignment);
        }

        @Override
        public Optional<YearMonth> findElectedToStop() {
            return Optional.ofNullable(electedToStop);
        }

        @Override
        public List<PostRetirementEarnings> postRetirementEarnings() {
            return postRetirementEarnings;
        }

        @JsonIgnore
        @Override
        public OneStart getOneStart() {
            return this;
        }

        @JsonIgnore
        @Override
        public Starts.Type getType() {
            return Starts.Type.ONE_START;
        }
    }

    /**
     * The contributor's death: the survivor benefits' minimum qualifying period, a survivor's pension's basis (when it
     * comes before the first payment), the death benefit, and the survivor's pension, all by its month; its day for a
     * marriage within the year before it (s. 63(7)).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @ValidMarriage
    class Death {

        /** ISP1300's date of death. */
        @NotNull
        LocalDate date;

        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Survivor survivor;

        public Optional<Survivor> findSurvivor() {
            return Optional.ofNullable(survivor);
        }

        YearMonth month() {
            return YearMonth.from(date);
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @ValidSurvivorPension
    @ValidSurvivorDisabilityPensions
    @ValidSurvivorPostRetirementDisabilityBenefits
    class Survivor {

        @NotNull
        LocalDate birthDate;

        /**
         * Their own CPP retirement pension, which the survivor's pension is combined with while it's paid (s. 58(2)).
         * Empty: none.
         */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        RetirementPension retirementPension;

        /**
         * The last month from the death the survivor wholly or substantially maintains a dependent child of the
         * contributor ("a survivor with dependent children", s. 42(1)); empty: none at the death. Read for the months
         * before 2019 (s. 44(1)(d)(i), 58(1)(a)).
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(
                act = Act.CANADA_PENSION_PLAN,
                section = "42(1) \"survivor with dependent children\"",
                name = "Survivor with dependent children")
        YearMonth dependentChildrenUntil;

        /**
         * The months the survivor is disabled (s. 42(2)(a)), each run's first and last. Read for the months before 2019
         * (s. 44(1)(d)(i), 58(1)(a)).
         */
        @Builder.Default
        List<@Valid DisabledMonths> disabilities = List.of();

        /** Their marriage to the contributor (s. 63(7), (7.1)); empty: they weren't married (a common-law partner). */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Marriage marriage;

        /**
         * A division of their unadjusted pensionable earnings took place under s. 55.1(1)(b) (spouses living separate
         * and apart a year or more) on or after January 1, 2025, and at the death they hadn't been cohabiting in a new
         * conjugal relationship for a continuous year (s. 44.2: no survivor's pension).
         */
        @Statute(
                act = Act.CANADA_PENSION_PLAN,
                section = "44.2",
                name = "Survivor's pension not payable after a division")
        boolean dividedWhileSeparated;

        /**
         * The month of the effective date of the approval of a division of their unadjusted pensionable earnings under
         * s. 55.1(1)(b) (spouses living separate and apart a year or more) on or after January 1, 2025, where at the
         * death they hadn't been cohabiting in a new conjugal relationship for a continuous year: the survivor's
         * pension ceases with the payment for that month (s. 73(3)). Empty: none.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(
                act = Act.CANADA_PENSION_PLAN,
                section = "73(3)",
                name = "Cessation of survivor's pension on division while separated")
        YearMonth dividedWhileSeparatedIn;

        /**
         * Their own disability pensions (s. 56), in order, combined with the survivor's pension while both are payable
         * (s. 58(6) to (7)).
         */
        @Builder.Default
        List<@Valid OwnDisabilityPension> disabilityPensions = List.of();

        /**
         * Their own post-retirement disability benefits (s. 44(1)(h), 59.2), in order: in a month one is payable under
         * 65, the survivor's pension beside their own retirement pension takes the greater of it and the flat rate
         * (s. 58(2)(a)(i)(A)).
         */
        @Builder.Default
        @Statute(
                act = Act.CANADA_PENSION_PLAN,
                section = "58(2)",
                name = "Survivor's pension where retirement pension payable")
        List<@Valid OwnPostRetirementDisabilityBenefit> postRetirementDisabilityBenefits = List.of();

        /** s. 58(7): the survivor's pension reduced instead; empty: none made. */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        FullDisabilityPensionRequest fullDisabilityPensionRequest;

        public Optional<RetirementPension> findRetirementPension() {
            return Optional.ofNullable(retirementPension);
        }

        public Optional<FullDisabilityPensionRequest> findFullDisabilityPensionRequest() {
            return Optional.ofNullable(fullDisabilityPensionRequest);
        }

        /** s. 58(7). */
        boolean fullDisabilityPension() {
            return findFullDisabilityPensionRequest()
                    .filter(FullDisabilityPensionRequest::granted)
                    .isPresent();
        }

        public Optional<Marriage> findMarriage() {
            return Optional.ofNullable(marriage);
        }

        public Optional<YearMonth> findDividedWhileSeparatedIn() {
            return Optional.ofNullable(dividedWhileSeparatedIn);
        }

        /** s. 63(7), (7.1); s. 44.2, 73(3): none after a post-2024 division while separated by the death. */
        boolean survivorPensionPayable(LocalDate died, YearMonth dividedWhileSeparatedFrom) {
            return !dividedWhileSeparated
                    && findEffectiveDividedWhileSeparatedIn(dividedWhileSeparatedFrom)
                            .filter(month -> !month.isAfter(YearMonth.from(died)))
                            .isEmpty()
                    && findMarriage().filter(m -> m.barsSurvivorPension(died)).isEmpty();
        }

        /** s. 73(3): effective cessation month (on or after {@code dividedWhileSeparatedFrom}). */
        Optional<YearMonth> findEffectiveDividedWhileSeparatedIn(YearMonth dividedWhileSeparatedFrom) {
            return findDividedWhileSeparatedIn().filter(month -> !month.isBefore(dividedWhileSeparatedFrom));
        }

        public Optional<YearMonth> findDependentChildrenUntil() {
            return Optional.ofNullable(dependentChildrenUntil);
        }

        boolean withDependentChildren(YearMonth month) {
            return findDependentChildrenUntil()
                    .filter(until -> !month.isAfter(until))
                    .isPresent();
        }

        boolean disabledIn(YearMonth month) {
            return disabilities.stream().anyMatch(d -> d.includes(month));
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Marriage {

        /** ISP1300's date of marriage. */
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "63(7)", name = "Death within 1 year of marriage")
        @Statute(act = Act.INTERPRETATION_ACT, section = "37(1)", name = "Construction of year")
        @NotNull
        LocalDate date;

        /**
         * ISP1300's date they started living together, before the marriage or in it: the cohabitation s. 63(7.1)
         * counts, taken as unbroken to the death; empty: from the marriage.
         */
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "63(7.1)", name = "When subsection (7) does not apply")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate cohabitedFrom;

        /**
         * The Minister is satisfied the contributor was at the marriage in such a condition of health as to justify an
         * expectation of surviving at least a year (s. 63(7)).
         */
        @Builder.Default
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "63(7)", name = "Death within 1 year of marriage")
        boolean survivalExpected = true;

        public Optional<LocalDate> findCohabitedFrom() {
            return Optional.ofNullable(cohabitedFrom);
        }

        /**
         * s. 63(7): a death within one year after the marriage, its first anniversary included (a year is twelve
         * months, Interpretation Act s. 37(1), counted from the day after, to the same-numbered day, s. 28), without
         * the Minister's satisfaction, bars it; unless the cohabitation in it and in a conjugal relationship
         * immediately before it was a year or more (s. 63(7.1)): a period "during which" they cohabited, its first day
         * included, so twelve months after the day before it began.
         */
        boolean barsSurvivorPension(LocalDate died) {
            LocalDate cohabited = findCohabitedFrom().orElse(date);
            return !survivalExpected
                    && !died.isAfter(date.plusYears(1))
                    && died.isBefore(cohabited.minusDays(1).plusYears(1));
        }
    }

    /**
     * A survivor's own disability pension (s. 56), as their own CPP response gives it: the amounts in the dollars of
     * the year it's first paid.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class OwnDisabilityPension {

        /**
         * The month they're deemed disabled (s. 42(2)(b)): s. 58(6) applies where it, or the death, is after 1997.
         */
        @NotNull
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "42(2)(b)", name = "Deemed disabled")
        YearMonth deemed;

        @NotNull
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "69", name = "Commencement of disability pension")
        YearMonth firstPayment;

        /**
         * The last month it's payable (s. 70(1)): at the latest the month they reach 65, or the one before their
         * retirement pension's first.
         */
        @NotNull
        @Statute(
                act = Act.CANADA_PENSION_PLAN,
                section = "70(1)",
                name = "When disability pension ceases to be payable")
        YearMonth lastPayment;

        /**
         * s. 56(1)(a), (2).
         */
        @NotNull
        @PositiveOrZero
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "56(2)", name = "Calculation of flat rate benefit")
        Money flatRate;

        /** s. 56(3), of which s. 56(1)(b) takes 75%. */
        @NotNull
        @PositiveOrZero
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "56(3)", name = "Base disability pension")
        Money base;

        /**
         * s. 56(3.1).
         */
        @NotNull
        @PositiveOrZero
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "56(3.1)", name = "First additional disability pension")
        Money firstAdditional;

        /**
         * s. 56(3.2).
         */
        @NotNull
        @PositiveOrZero
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "56(3.2)", name = "Second additional disability pension")
        Money secondAdditional;
    }

    /** s. 58(7); the circumstances are Regulations s. 54.4's. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class FullDisabilityPensionRequest {

        /** Regulations s. 54.4: prejudiced by payment of a survivor's pension as in s. 58(6). */
        @Builder.Default
        @Statute(
                act = Act.CANADA_PENSION_PLAN_REGULATIONS,
                section = "54.4",
                name = "Special case for calculation of survivor's pension")
        boolean prejudicedBySurvivorsPension = true;

        /**
         * Regulations s. 54.4: prejudiced by payment of a disability pension under s. 58(7) (then the Minister can't).
         */
        @Statute(
                act = Act.CANADA_PENSION_PLAN_REGULATIONS,
                section = "54.4",
                name = "Special case for calculation of survivor's pension")
        boolean prejudicedByDisabilityPension;

        /** s. 58(7). */
        @Builder.Default
        @Statute(
                act = Act.CANADA_PENSION_PLAN,
                section = "58(7)",
                name = "Calculation of disability pension where survivor's pension payable")
        boolean toApplicantsAdvantage = true;

        boolean granted() {
            return prejudicedBySurvivorsPension && !prejudicedByDisabilityPension && toApplicantsAdvantage;
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class DisabledMonths {

        @NotNull
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "42(2)(a)", name = "Disabled")
        YearMonth from;

        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "42(2)(a)", name = "Disabled")
        YearMonth to;

        public Optional<YearMonth> findTo() {
            return Optional.ofNullable(to);
        }

        boolean includes(YearMonth month) {
            return !month.isBefore(from) && findTo().filter(month::isAfter).isEmpty();
        }
    }

    /** s. 42(1) "child", "dependent child" (a), (b). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Child {

        @NotNull
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "42(1) \"dependent child\"", name = "Dependent child")
        LocalDate birthDate;

        /**
         * The month the child dies, with whose payment a benefit ceases (s. 76(1)(b), (2)); empty: not by
         * scheduleUntil.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(
                act = Act.CANADA_PENSION_PLAN,
                section = "76(1)",
                name = "When disabled contributor's child's benefit ceases to be payable")
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "76(2)", name = "When orphan's benefit ceases to be payable")
        YearMonth death;

        /**
         * The months from 18 to 25 the child attends a school or university as the Regulations define it, each run
         * full-time or part-time (s. 42(1) "dependent child" (b)(i), (ii)).
         */
        @Builder.Default
        List<@Valid SchoolAttendance> school = List.of();

        public Optional<YearMonth> findDeath() {
            return Optional.ofNullable(death);
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @MonthsInOrder
    class SchoolAttendance implements MonthsInOrder.Run {

        @NotNull
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "42(1) \"dependent child\"", name = "Dependent child")
        YearMonth from;

        @NotNull
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "42(1) \"dependent child\"", name = "Dependent child")
        YearMonth to;

        @NotNull
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "59(2)", name = "Benefit for a part-time student")
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "42(1) \"dependent child\"", name = "Dependent child")
        Type attendance;

        boolean includes(YearMonth month) {
            return !month.isBefore(from) && !month.isAfter(to);
        }

        // Read by validation, before to is checked.
        @Override
        @SuppressWarnings("OptionalOfNullableMisuse")
        public Optional<YearMonth> findTo() {
            return Optional.ofNullable(to);
        }

        public enum Type {
            FULL_TIME,
            PART_TIME
        }
    }

    /** s. 65.1(1), (6), (7). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Assignment {

        /**
         * The month the Minister approves the application: the assignment commences with the next (s. 65.1(10)).
         */
        @NotNull
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "65.1(10)", name = "When assignment commences")
        YearMonth approved;

        @NotNull
        @Valid
        AssignmentSpouse spouse;

        /**
         * The month of the marriage or of starting to cohabit in a conjugal relationship (Regulations s. 78.2). Empty:
         * throughout the joint contributory period.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(
                act = Act.CANADA_PENSION_PLAN_REGULATIONS,
                section = "78.2",
                name = "Cohabitation — Assignment of a Retirement Pension")
        YearMonth cohabitedFrom;

        /**
         * The month they commence to live separate and apart (s. 65.1(11)(b)). Empty: never.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "65.1(11)", name = "When assignment ceases")
        YearMonth livingApartFrom;

        /**
         * The month a divorce or a judgment of nullity is issued (s. 65.1(11)(d)). Empty: none.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "65.1(11)", name = "When assignment ceases")
        YearMonth divorced;

        public Optional<YearMonth> findCohabitedFrom() {
            return Optional.ofNullable(cohabitedFrom);
        }

        public Optional<YearMonth> findLivingApartFrom() {
            return Optional.ofNullable(livingApartFrom);
        }

        public Optional<YearMonth> findDivorced() {
            return Optional.ofNullable(divorced);
        }
    }

    /**
     * The contributor's spouse or common-law partner in an assignment, by "_type": a contributor whose own retirement
     * pension is payable, both pensions then assigned (CONTRIBUTOR, s. 65.1(6)), or one who has never contributed, only
     * the contributor's (NON_CONTRIBUTOR, s. 65.1(7)).
     */
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    @JsonSubTypes({
        @JsonSubTypes.Type(value = ContributingSpouse.class, name = "CONTRIBUTOR"),
        @JsonSubTypes.Type(value = NonContributingSpouse.class, name = "NON_CONTRIBUTOR")
    })
    sealed interface AssignmentSpouse permits ContributingSpouse, NonContributingSpouse {

        LocalDate getBirthDate();

        /**
         * The month they die, which ends the assignment (s. 65.1(11)(a)); empty: not by scheduleUntil.
         */
        Optional<YearMonth> findDeath();

        @JsonIgnore
        AssignmentSpouse.Type getType();

        enum Type {
            CONTRIBUTOR,
            NON_CONTRIBUTOR
        }
    }

    @Getter
    @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
    @EqualsAndHashCode
    @ToString
    @SuperBuilder(toBuilder = true)
    @Jacksonized
    @ValidSpousePension
    @ValidSpouseElection
    final class ContributingSpouse implements AssignmentSpouse {

        @NotNull
        LocalDate birthDate;

        @NotNull
        @Valid
        CppPensionSource source;

        @NotNull
        YearMonth firstPayment;

        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "65.1(11)", name = "When assignment ceases")
        YearMonth death;

        /**
         * The month they make an election to stop contributing in (CPT30, s. 12(1)(c)(ii); in effect from the next, s.
         * 12(1.1)(b)), which their income received leaves out after; empty: none.
         */
        @FormLine(form = Form.CPT30, line = "Part C", name = "Election to stop making CPP contributions")
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "12(1)(c)(ii)", name = "Contributory salary and wages")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        YearMonth electedToStop;

        @Override
        public Optional<YearMonth> findDeath() {
            return Optional.ofNullable(death);
        }

        public Optional<YearMonth> findElectedToStop() {
            return Optional.ofNullable(electedToStop);
        }

        @JsonIgnore
        @Override
        public AssignmentSpouse.Type getType() {
            return AssignmentSpouse.Type.CONTRIBUTOR;
        }
    }

    @Getter
    @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
    @EqualsAndHashCode
    @ToString
    @SuperBuilder(toBuilder = true)
    @Jacksonized
    final class NonContributingSpouse implements AssignmentSpouse {

        @NotNull
        LocalDate birthDate;

        /**
         * The month they become a contributor, which ends the assignment (s. 65.1(11)(c)). Empty: never.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "65.1(11)", name = "When assignment ceases")
        YearMonth contributorFrom;

        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "65.1(11)", name = "When assignment ceases")
        YearMonth death;

        public Optional<YearMonth> findContributorFrom() {
            return Optional.ofNullable(contributorFrom);
        }

        @Override
        public Optional<YearMonth> findDeath() {
            return Optional.ofNullable(death);
        }

        @JsonIgnore
        @Override
        public AssignmentSpouse.Type getType() {
            return AssignmentSpouse.Type.NON_CONTRIBUTOR;
        }
    }

    /**
     * A retirement pension as its estimate gives it: first paid in firstPayment, its parts monthly before the start-age
     * adjustment (s. 46(1)), in indexedFrom's dollars; from the month after a division of their own that takes place
     * after its start, as reworked.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class RetirementPension {

        @NotNull
        YearMonth firstPayment;

        @NotNull
        Year indexedFrom;

        @NotNull
        @PositiveOrZero
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "46(1)(a)", name = "Base retirement pension")
        Money base;

        @NotNull
        @PositiveOrZero
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "46(1)(b)", name = "First additional retirement pension")
        Money firstAdditional;

        @NotNull
        @PositiveOrZero
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "46(1)(c)", name = "Second additional retirement pension")
        Money secondAdditional;

        /**
         * The adjustment factor its basic amount takes at its start (s. 46(3), (3.1), (6)); empty: the one s. 46(3) or
         * (3.1) gives a pension first paid in firstPayment to one born on the survivor's birth date.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @DecimalMin(value = "0", inclusive = false)
        @DecimalMax("1.42")
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "46(3.1)", name = "Adjustment for the start of the pension")
        @JsonSerialize(using = Factor.Exact.class)
        Factor adjustmentFactor;

        /**
         * The pension as each division of their own after its start reworked it (s. 46(4), 55.2(9)), in order: the
         * survivor's pension is combined with these parts (s. 58(2)), and the pension takes this factor (s. 46(5)),
         * from the month each gives until the next.
         */
        @Builder.Default
        List<@Valid ReworkedRetirementPension> reworked = List.of();

        public Optional<Factor> findAdjustmentFactor() {
            return Optional.ofNullable(adjustmentFactor);
        }

        /** The pension as it stands in the month: its parts and its factor as last reworked by then. */
        RetirementPension asAt(YearMonth month) {
            RetirementPension standing = this;
            for (var change : reworked) {
                if (!month.isBefore(change.getFrom())) {
                    standing = toBuilder()
                            .base(change.getBase())
                            .firstAdditional(change.getFirstAdditional())
                            .secondAdditional(change.getSecondAdditional())
                            .adjustmentFactor(change.getAdjustmentFactor())
                            .reworked(List.of())
                            .build();
                }
            }
            return standing;
        }

        Money basicMonthly() {
            return base.plus(firstAdditional).plus(secondAdditional);
        }
    }

    /**
     * A retirement pension as a division after its start reworked it: its parts with the division, before the
     * adjustment, in the pension's indexedFrom's dollars.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class ReworkedRetirementPension {

        /** The month the reworked pension is first payable: the one after the division took place (s. 55.2(9)). */
        @NotNull
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "55.2(9)", name = "Payment of benefit")
        YearMonth from;

        @NotNull
        @PositiveOrZero
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "46(1)(a)", name = "Base retirement pension")
        Money base;

        @NotNull
        @PositiveOrZero
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "46(1)(b)", name = "First additional retirement pension")
        Money firstAdditional;

        @NotNull
        @PositiveOrZero
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "46(1)(c)", name = "Second additional retirement pension")
        Money secondAdditional;

        @NotNull
        @DecimalMin(value = "0", inclusive = false)
        @DecimalMax("1.42")
        @Statute(
                act = Act.CANADA_PENSION_PLAN,
                section = "46(4)",
                name = "Exception if division of unadjusted pensionable earnings increases retirement pension")
        @JsonSerialize(using = Factor.Exact.class)
        Factor adjustmentFactor;
    }

    /**
     * A survivor's own post-retirement disability benefit (s. 44(1)(h), 59.2), as their own CPP response gives it: the
     * months it's payable.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class OwnPostRetirementDisabilityBenefit {

        @NotNull
        @Statute(
                act = Act.CANADA_PENSION_PLAN,
                section = "70.01",
                name = "Commencement of post-retirement disability benefit")
        YearMonth firstPayment;

        /** The last month it's payable (s. 70.02): at the latest the month they reach 65. */
        @NotNull
        @Statute(
                act = Act.CANADA_PENSION_PLAN,
                section = "70.02",
                name = "When post-retirement disability benefit ceases to be payable")
        YearMonth lastPayment;

        boolean payableIn(YearMonth month) {
            return !month.isBefore(firstPayment) && !month.isAfter(lastPayment);
        }
    }

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    sealed interface CppEstimateResponse extends Warned<CppEstimateResponse>
            permits EachAgeResponse, CppOneStartResponse {

        Engine engine();

        Year asOfYear();
    }

    /**
     * The pension at each start age from the earliest to the latest, the detail start age's with its contributory
     * period.
     *
     * @param earliestAge the first start age (s. 44(1)(a)), which breakEvenVs60 is against
     * @param standardAge the age the start-age adjustment is from (s. 46(3)), which breakEvenVs65 is against
     * @param latestAge   the last, past which the adjustment adds nothing (Regulations s. 78.4)
     */
    @JsonTypeName("EACH_AGE")
    @With
    @Builder(toBuilder = true)
    record EachAgeResponse(
            Engine engine,
            Year asOfYear,
            int earliestAge,
            int standardAge,
            int latestAge,
            List<AgeEstimate> estimates,
            List<Warning> warnings)
            implements CppEstimateResponse {

        @Override
        public EachAgeResponse withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static EachAgeResponseBuilder builder() {
            return new EachAgeResponseBuilder().warnings(List.of());
        }

        public EachAgeResponse {
            warnings = List.copyOf(warnings);
            requireNonNull(engine);
            requireNonNull(asOfYear);
            estimates = List.copyOf(estimates);
        }
    }

    /**
     * A start age's pension, in asOfYear's dollars too, and when it catches up with starting earlier.
     *
     * @param real          the pension in its first year, in asOfYear dollars (deflated by the growth assumption)
     * @param breakEvenVs60 when starting at this age has paid as much in total as starting at 60 (null at 60); before
     *     tax
     * @param breakEvenVs65 the same against starting at 65 (null at 65 and earlier)
     */
    @Builder(toBuilder = true)
    record AgeEstimate(
            CppEstimate pension,
            CppEstimate.Amounts real,
            @Nullable BreakEven breakEvenVs60,
            @Nullable BreakEven breakEvenVs65) {

        public AgeEstimate {
            requireNonNull(pension);
            requireNonNull(real);
        }
    }

    /**
     * What the contributor's death leaves, as the request's death asks: the minimum qualifying period, the death
     * benefit, and a survivor's pension.
     *
     * @param survivorBasis   with a death before the first payment and a record, the pension a survivor's is worked out
     *                        from (s. 49(b), 58(3.3)(b), (3.6)(b))
     * @param deathBenefit    with the minimum qualifying period met; nothing otherwise
     * @param survivorPension with a survivor and the minimum qualifying period met, each month from the one after the
     *                        death to scheduleUntil; none where s. 63(7) pays none
     * @param tables          what the death's benefits read: the contributor's pension they're worked out on, the
     *                        qualification's years, the death benefit's YMPE and the survivor's ceiling MPEA
     */
    @Builder(toBuilder = true)
    record DeathResponse(
            @Nullable CppEstimate survivorBasis,
            SurvivorQualification qualification,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "57", name = "Amount of death benefit")
            Money deathBenefit,

            List<SurvivorPayment> survivorPension,
            @JsonIgnore TablesUsed tables) {

        public DeathResponse {
            requireNonNull(qualification);
            requireNonNull(deathBenefit);
            survivorPension = List.copyOf(survivorPension);
            requireNonNull(tables);
        }

        public static DeathResponseBuilder builder() {
            return new DeathResponseBuilder().deathBenefit(Money.ZERO).survivorPension(List.of());
        }

        public Optional<CppEstimate> findSurvivorBasis() {
            return Optional.ofNullable(survivorBasis);
        }

        /**
         * The survivor's pension for a month the response holds (as an OAS schedule's month: one it wasn't asked for
         * throws).
         */
        public Money survivorPension(YearMonth month) {
            return findSurvivorPayment(month)
                    .map(SurvivorPayment::paid)
                    .orElseThrow(
                            () -> new IllegalArgumentException("No CPP survivor's pension worked out for " + month));
        }

        public Optional<SurvivorPayment> findSurvivorPayment(YearMonth month) {
            int index = survivorPension.isEmpty()
                    ? -1
                    : (int) survivorPension.getFirst().month().until(month, ChronoUnit.MONTHS);
            return index < 0 || index >= survivorPension.size()
                    ? Optional.empty()
                    : Optional.of(survivorPension.get(index));
        }
    }

    /**
     * A month of the survivor's pension, as paid.
     *
     * @param disabilityPension the survivor's own disability pension then payable, in full or as s. 58(6) to (7)
     *                          combine it with the survivor's pension; nothing in a month it isn't payable
     * @param reduction         the amount by which s. 58(2) reduces the survivor's pension from its full amount (s.
     *                          58(1)) beside the survivor's own retirement pension, not below nil; nothing in a month
     *                          their own isn't payable
     * @param retirementPension the survivor's own retirement pension payable for the month, its downward adjustment
     *                          applied as s. 46(5) has it while the survivor's pension is reduced; nothing before its
     *                          first payment
     */
    @Builder(toBuilder = true)
    record SurvivorPayment(
            YearMonth month,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "58", name = "Amount of survivor's pension")
            Money paid,

            @Statute(
                    act = Act.CANADA_PENSION_PLAN,
                    section = "58(6)",
                    name = "Calculation of disability pension where survivor's pension payable")
            Money disabilityPension,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "46(5)", name = "Exception if survivor's pension reduced")
            Money reduction,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "46(5)", name = "Exception if survivor's pension reduced")
            Money retirementPension) {

        public SurvivorPayment {
            requireNonNull(month);
            requireNonNull(paid);
            requireNonNull(disabilityPension);
            requireNonNull(reduction);
            requireNonNull(retirementPension);
        }

        public static SurvivorPaymentBuilder builder() {
            return new SurvivorPaymentBuilder()
                    .disabilityPension(Money.ZERO)
                    .reduction(Money.ZERO)
                    .retirementPension(Money.ZERO);
        }
    }

    /**
     * The assignment (s. 65.1): its periods' months, when it runs, and by month its portions each way and the
     * pensions then paid.
     *
     * @param ceases        the last month it runs (s. 65.1(11)); empty: none of its ends comes by scheduleUntil
     * @param spousePension the spouse's own pension, a contributor's; empty for one who never contributed
     * @param inPay         by month (CppInPay): from the month it commences, or January of the year both pensions'
     *                      amounts are in where later, each January to that of the last month it runs or
     *                      scheduleUntil's; empty when it ceases before it commences
     */
    @Builder(toBuilder = true)
    record AssignmentResponse(
            @Statute(act = Act.CANADA_PENSION_PLAN, section = "65.1(8)", name = "Definitions")
            int jointContributoryMonths,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "65.1(8)", name = "Definitions")
            int firstAdditionalJointContributoryMonths,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "65.1(8)", name = "Definitions")
            int secondAdditionalJointContributoryMonths,

            @Statute(
                    act = Act.CANADA_PENSION_PLAN_REGULATIONS,
                    section = "78.2",
                    name = "Cohabitation — Assignment of a Retirement Pension")
            int cohabitationMonths,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "65.1(10)", name = "When assignment commences")
            YearMonth commences,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "65.1(11)", name = "When assignment ceases") @Nullable
            YearMonth ceases,

            @Nullable CppEstimate spousePension,

            @Statute(
                    act = Act.CANADA_PENSION_PLAN,
                    section = "65.1(1)",
                    name = "Assignment of retirement pension to spouse or common-law partner")
            NavigableMap<YearMonth, AssignedInPay> inPay) {

        public AssignmentResponse {
            requireNonNull(commences);
            inPay = CppInPay.copyOf(inPay);
        }

        public Optional<YearMonth> findCeases() {
            return Optional.ofNullable(ceases);
        }
    }

    /**
     * The assignment from a month (AssignmentResponse.inPay), monthly: the portion of each pension assigned to the
     * other, and what each spouse is then paid: their own pension less what it assigns, plus what the other's assigns
     * them.
     */
    @Builder(toBuilder = true)
    record AssignedInPay(
            AssignedPortion toSpouse,
            AssignedPortion toContributor,

            @Statute(
                    act = Act.CANADA_PENSION_PLAN,
                    section = "65.1(1)",
                    name = "Assignment of retirement pension to spouse or common-law partner")
            Money contributorPaid,

            @Statute(
                    act = Act.CANADA_PENSION_PLAN,
                    section = "65.1(1)",
                    name = "Assignment of retirement pension to spouse or common-law partner")
            Money spousePaid) {

        public AssignedInPay {
            requireNonNull(toSpouse);
            requireNonNull(toContributor);
            requireNonNull(contributorPaid);
            requireNonNull(spousePaid);
        }
    }

    /**
     * The portion of a pension assigned, by the part it's of (s. 65.1(9)): the part adjusted under s. 45 × 50% of the
     * months of cohabitation ÷ the months of the part's joint contributory period.
     */
    @Builder(toBuilder = true)
    record AssignedPortion(
            @Statute(act = Act.CANADA_PENSION_PLAN, section = "65.1(9)(a)", name = "Portion of pension assignable")
            Money base,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "65.1(9)(b)", name = "Portion of pension assignable")
            Money firstAdditional,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "65.1(9)(c)", name = "Portion of pension assignable")
            Money secondAdditional) {

        public AssignedPortion {
            requireNonNull(base);
            requireNonNull(firstAdditional);
            requireNonNull(secondAdditional);
        }

        Money total() {
            return base.plus(firstAdditional).plus(secondAdditional);
        }
    }

    /**
     * A year's contributory salary and wages once the pension is payable: in the year it becomes payable, the whole
     * year's (s. 59.1(2) takes the part the pension's prorated maximum didn't); from the year of 70, those before it is
     * reached; in the year of an election to stop, those before it takes effect.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class PostRetirementEarnings {

        @NotNull
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "59.1", name = "Amount of post-retirement benefit")
        Year year;

        @NotNull
        @PositiveOrZero
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "59.1", name = "Amount of post-retirement benefit")
        Money earnings;
    }

    /**
     * The post-retirement benefit a year's earnings earn (s. 59.1): monthly, in that year's dollars, paid from the
     * next January for life.
     *
     * @param inPay  by month (CppInPay): from the next January, each January to scheduleUntil's or the death's year;
     *               empty when it's nil
     * @param tables the contribution tables it read: the year's YMPE and YAMPE, and the MPEA's years
     */
    @Builder(toBuilder = true)
    record PostRetirementBenefit(
            Year year,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "59.1", name = "Amount of post-retirement benefit")
            Money monthly,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "59.1", name = "Amount of post-retirement benefit")
            NavigableMap<YearMonth, Money> inPay,

            @JsonIgnore TablesUsed tables) {

        public PostRetirementBenefit {
            requireNonNull(year);
            requireNonNull(monthly);
            inPay = CppInPay.copyOf(inPay);
            requireNonNull(tables);
        }
    }

    /**
     * What one of the record's disabilities gives, by "_type": a disability pension for its months before the
     * retirement pension (DISABILITY_PENSION, s. 44(1)(b)), a post-retirement disability benefit for those the
     * retirement pension is payable before 65 (POST_RETIREMENT_DISABILITY_BENEFIT, s. 44(1)(h)), or nothing (NONE); one
     * disability can give both.
     */
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    sealed interface DisabilityBenefit permits DisabilityPension, PostRetirementDisabilityBenefit, NoDisabilityBenefit {

        YearMonth deemed();

        TablesUsed tables();

        /**
         * Whether the month is out of the contributory period for it (s. 49(c)): a disability pension's months after
         * the one deemed to its last.
         */
        default boolean excludes(YearMonth month) {
            return false;
        }
    }

    /**
     * A disability pension (s. 56): the flat rate benefit and 75% of the retirement pension's parts on a contributory
     * period ending with the month deemed disabled, in the dollars of the year it commences, then adjusted each
     * January.
     *
     * @param qualification  the minimum qualifying period counted; empty for a disability deemed before 1998, taken as
     *                       one a disability pension was approved for (reference/cpp/retirement-pension.json)
     * @param lastPayment    the last month it's payable (s. 70(1)), whether or not scheduleUntil reaches it
     * @param inPay          by month (CppInPay): from its first payment, each January to that of its last payment or
     *                       scheduleUntil
     * @param retirementFrom where it ceases for reaching 65, the month a retirement pension is deemed applied for from
     *                       (s. 70(2)); empty: it ceases otherwise
     */
    @JsonTypeName("DISABILITY_PENSION")
    @Builder(toBuilder = true)
    record DisabilityPension(
            YearMonth deemed,
            @Nullable DisabilityQualification qualification,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "69", name = "Commencement of disability pension")
            YearMonth firstPayment,

            @Statute(
                    act = Act.CANADA_PENSION_PLAN,
                    section = "70(1)",
                    name = "When disability pension ceases to be payable")
            YearMonth lastPayment,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "42(1)", name = "Maximum Pensionable Earnings Average")
            Money mpea,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "56(3)", name = "Base disability pension")
            Money base,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "56(3.1)", name = "First additional disability pension")
            Money firstAdditional,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "56(3.2)", name = "Second additional disability pension")
            Money secondAdditional,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "56(2)", name = "Calculation of flat rate benefit")
            Money flatRate,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "56(1)", name = "Amount of disability pension")
            Money monthly,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "45(2)", name = "Annual adjustments")
            NavigableMap<YearMonth, Money> inPay,

            @Statute(
                    act = Act.CANADA_PENSION_PLAN,
                    section = "70(2)",
                    name = "Application for retirement pension deemed to have been made")
            @Nullable
            YearMonth retirementFrom,

            @JsonIgnore TablesUsed tables)
            implements DisabilityBenefit {

        public DisabilityPension {
            requireNonNull(deemed);
            requireNonNull(firstPayment);
            requireNonNull(lastPayment);
            requireNonNull(mpea);
            requireNonNull(base);
            requireNonNull(firstAdditional);
            requireNonNull(secondAdditional);
            requireNonNull(flatRate);
            requireNonNull(monthly);
            inPay = CppInPay.copyOf(inPay);
            requireNonNull(tables);
        }

        public Optional<YearMonth> findRetirementFrom() {
            return Optional.ofNullable(retirementFrom);
        }

        public Optional<DisabilityQualification> findQualification() {
            return Optional.ofNullable(qualification);
        }

        @Override
        public boolean excludes(YearMonth month) {
            return month.isAfter(deemed) && !month.isAfter(lastPayment);
        }
    }

    /**
     * A post-retirement disability benefit (s. 59.2): a flat amount each year.
     *
     * @param lastPayment the last month it's payable (s. 70.02), whether or not scheduleUntil reaches it
     * @param inPay       by month (CppInPay): from its first payment, each January to that of its last or
     *                    scheduleUntil
     */
    @JsonTypeName("POST_RETIREMENT_DISABILITY_BENEFIT")
    @Builder(toBuilder = true)
    record PostRetirementDisabilityBenefit(
            YearMonth deemed,
            DisabilityQualification qualification,

            @Statute(
                    act = Act.CANADA_PENSION_PLAN,
                    section = "70.01",
                    name = "Commencement of post-retirement disability benefit")
            YearMonth firstPayment,

            @Statute(
                    act = Act.CANADA_PENSION_PLAN,
                    section = "70.02",
                    name = "When post-retirement disability benefit ceases to be payable")
            YearMonth lastPayment,

            @Statute(
                    act = Act.CANADA_PENSION_PLAN,
                    section = "59.2",
                    name = "Amount of post-retirement disability benefit")
            NavigableMap<YearMonth, Money> inPay,

            @JsonIgnore TablesUsed tables)
            implements DisabilityBenefit {

        public PostRetirementDisabilityBenefit {
            requireNonNull(deemed);
            requireNonNull(qualification);
            requireNonNull(firstPayment);
            requireNonNull(lastPayment);
            inPay = CppInPay.copyOf(inPay);
            requireNonNull(tables);
        }
    }

    /**
     * A disability that gives nothing: deemed at 65 or after the death, short of the minimum qualifying period, or
     * payable for no month.
     *
     * @param qualification the minimum qualifying period counted; empty: none was
     */
    @JsonTypeName("NONE")
    @Builder(toBuilder = true)
    record NoDisabilityBenefit(
            YearMonth deemed,
            @Nullable DisabilityQualification qualification,
            @JsonIgnore TablesUsed tables) implements DisabilityBenefit {

        public NoDisabilityBenefit {
            requireNonNull(deemed);
            requireNonNull(tables);
        }

        public Optional<DisabilityQualification> findQualification() {
            return Optional.ofNullable(qualification);
        }
    }

    /**
     * A run of months a child of the contributor is paid a benefit at one rate (s. 59): a disabled contributor's
     * child's benefit with the contributor's disability pension or post-retirement disability benefit
     * (DISABLED_CONTRIBUTORS_CHILD, s. 44(1)(e)), or an orphan's benefit from the month after the death (ORPHAN, (f));
     * a part-time student's half (s. 59(2)).
     *
     * @param child               the request's child, by its place in children
     * @param lastPayment         the run's last month, whether or not scheduleUntil reaches it
     * @param presumedResponsible who is presumed to have decision-making responsibility for the child (s. 75(2)): the
     *                            contributor for a disabled contributor's child, the survivor for an orphan; empty: an
     *                            orphan with no survivor (the death's), paid to whom the Minister directs while under
     *                            18 (s. 75(1)). Less than 20% of the parenting time, which rebuts it, isn't modelled
     * @param paidToChildFrom     the run's first month once the child has reached 18 (s. 2(2): the month after the
     *                            birthday's), from which it's paid to the child, s. 75(1) reaching only one under 18;
     *                            before it, to the one with decision-making responsibility; empty: none in the run
     * @param inPay               by month (CppInPay): from its first payment, each January to that of its last or
     *                            scheduleUntil
     */
    @Builder(toBuilder = true)
    record ChildBenefit(
            ChildBenefit.Type type,
            int child,
            ChildBenefit.@Nullable Responsible presumedResponsible,
            @Nullable YearMonth paidToChildFrom,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "74(2)", name = "Commencement of payment of benefit")
            YearMonth firstPayment,

            @Statute(
                    act = Act.CANADA_PENSION_PLAN,
                    section = "76(1)",
                    name = "When disabled contributor's child's benefit ceases to be payable")
            @Statute(
                    act = Act.CANADA_PENSION_PLAN,
                    section = "76(2)",
                    name = "When orphan's benefit ceases to be payable")
            YearMonth lastPayment,

            boolean partTimeStudent,

            @Statute(
                    act = Act.CANADA_PENSION_PLAN,
                    section = "59(1)",
                    name = "Amount of disabled contributor's child's benefit and orphan's benefit")
            @Statute(act = Act.CANADA_PENSION_PLAN, section = "59(2)", name = "Benefit for a part-time student")
            NavigableMap<YearMonth, Money> inPay) {

        public ChildBenefit {
            requireNonNull(type);
            requireNonNull(firstPayment);
            requireNonNull(lastPayment);
            inPay = CppInPay.copyOf(inPay);
        }

        public Optional<Responsible> findPresumedResponsible() {
            return Optional.ofNullable(presumedResponsible);
        }

        public Optional<YearMonth> findPaidToChildFrom() {
            return Optional.ofNullable(paidToChildFrom);
        }

        public enum Type {
            DISABLED_CONTRIBUTORS_CHILD,
            ORPHAN
        }

        public enum Responsible {
            CONTRIBUTOR,
            SURVIVOR
        }
    }

    /**
     * s. 44(2), (4): the calendar years in the contributory period ending with the month deemed disabled (or the
     * earlier one s. 51.3 deems, s. 44(1)(b)(ii), (h)(ii)), those with base contributions on earnings at least the
     * basic exemption without s. 20(2)'s limit, and of them those in the last six.
     */
    @Builder(toBuilder = true)
    record DisabilityQualification(
            int countedYears, int contributedYears, int contributedOfLastYears, boolean qualifies) {}

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    sealed interface SurvivorQualification permits CountedQualification, AssumedQualification {

        boolean qualifies();

        TablesUsed tables();
    }

    /**
     * The years the minimum qualifying period counts on the contributor's record, and those with base contributions.
     *
     * @param tables the contribution tables the years' basic exemptions came from
     */
    @JsonTypeName("COUNTED")
    @Builder(toBuilder = true)
    record CountedQualification(
            int contributedYears,
            int countedYears,

            @Statute(
                    act = Act.CANADA_PENSION_PLAN,
                    section = "44(3)",
                    name = "Calculation for other supplementary benefits")
            boolean qualifies,

            @JsonIgnore TablesUsed tables)
            implements SurvivorQualification {

        public CountedQualification {
            requireNonNull(tables);
        }
    }

    /**
     * Service Canada's estimate has no record to count: the planner takes its contributor to qualify.
     */
    @JsonTypeName("ASSUMED")
    @Builder(toBuilder = true)
    record AssumedQualification() implements SurvivorQualification {

        @Planner
        @JsonProperty
        @Override
        public boolean qualifies() {
            return true;
        }

        @JsonIgnore
        @Override
        public TablesUsed tables() {
            return TablesUsed.NONE;
        }
    }

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    sealed interface CppEstimate permits CppEstimate.FromEarnings, CppEstimate.FromServiceCanada {

        int startAge();

        YearMonth firstPayment();

        /**
         * The year its amounts are in, from which the Pension Index raises them: its first payment's, or for Service
         * Canada's estimate of a pension already being paid, the estimate's.
         */
        Year indexedFrom();

        Money base();

        Money firstAdditional();

        Money secondAdditional();

        Factor adjustmentFactor();

        Amounts nominal();

        TablesUsed tables();

        CppEstimate withNominal(Amounts nominal);

        CppEstimate withoutYears();

        /**
         * An estimate worked from the contributor's earnings.
         *
         * @param mpea  maximum pensionable earnings average (s. 42(1)): the YMPE of the start year and the 4 before
         *     (fewer before 1999)
         * @param adjustmentFactor the factor the basic amount takes for the start (s. 46(3), (3.1)); after a division
         *     that took place after 65 and before the start (s. 46(6)), the one factor that gives the pension, a
         *     quotient the Act doesn't round, here to 16 significant digits
         * @param years the contributory period; empty where only the amounts show (EACH_AGE's start ages but the
         *     detail's, an assignment's spouse)
         * @param tables the contribution tables read for years after the YMPE history
         */
        @JsonTypeName("EARNINGS")
        @With
        @Builder(toBuilder = true)
        record FromEarnings(
                int startAge,
                YearMonth firstPayment,
                @JsonIgnore Year indexedFrom,

                @Statute(
                        act = Act.CANADA_PENSION_PLAN,
                        section = "42(1)",
                        name = "Maximum Pensionable Earnings Average")
                Money mpea,

                @Statute(act = Act.CANADA_PENSION_PLAN, section = "46(1)(a)", name = "Base retirement pension")
                @Statute(
                        act = Act.CANADA_PENSION_PLAN,
                        section = "46(2)",
                        name = "Special case — former disability pension recipient")
                Money base,

                @Statute(
                        act = Act.CANADA_PENSION_PLAN,
                        section = "46(1)(b)",
                        name = "First additional retirement pension")
                Money firstAdditional,

                @Statute(
                        act = Act.CANADA_PENSION_PLAN,
                        section = "46(1)(c)",
                        name = "Second additional retirement pension")
                Money secondAdditional,

                @Statute(
                        act = Act.CANADA_PENSION_PLAN,
                        section = "46(3.1)",
                        name = "Adjustment for the start of the pension")
                @Statute(
                        act = Act.CANADA_PENSION_PLAN,
                        section = "46(6)",
                        name = "Adjustment after a division after 65")
                Factor adjustmentFactor,

                Amounts nominal,
                List<CppYear> years,
                @JsonIgnore TablesUsed tables)
                implements CppEstimate {

            public FromEarnings {
                requireNonNull(firstPayment);
                requireNonNull(indexedFrom);
                requireNonNull(mpea);
                requireNonNull(base);
                requireNonNull(firstAdditional);
                requireNonNull(secondAdditional);
                requireNonNull(adjustmentFactor);
                requireNonNull(nominal);
                years = List.copyOf(years);
                requireNonNull(tables);
            }

            @Override
            public FromEarnings withoutYears() {
                return withYears(List.of());
            }
        }

        /**
         * Service Canada's estimate, all base: it isn't split into parts, nor has it a record's MPEA or contributory
         * period.
         *
         * @param base         the planner's monthly reading of the estimate at the cent: annualAt65 ÷ 12 × growthFactor,
         *                     which the formulas reading it work unrounded
         * @param annualAt65   the estimate, a year's at 65 in the as-of year's dollars
         * @param growthFactor the wages' growth from the as-of year to the year it's indexed from
         * @param tables       the pension tables read for the adjustment
         */
        @JsonTypeName("ESTIMATE")
        @With
        @Builder(toBuilder = true)
        record FromServiceCanada(
                int startAge,
                YearMonth firstPayment,
                @JsonIgnore Year indexedFrom,

                @Statute(act = Act.CANADA_PENSION_PLAN, section = "46(1)(a)", name = "Base retirement pension")
                Money base,

                @Planner @JsonIgnore Money annualAt65,
                @Planner @JsonIgnore Factor growthFactor,

                @Statute(
                        act = Act.CANADA_PENSION_PLAN,
                        section = "46(3.1)",
                        name = "Adjustment for the start of the pension")
                Factor adjustmentFactor,

                Amounts nominal,
                @JsonIgnore TablesUsed tables)
                implements CppEstimate {

            public FromServiceCanada {
                requireNonNull(firstPayment);
                requireNonNull(indexedFrom);
                requireNonNull(base);
                requireNonNull(annualAt65);
                requireNonNull(growthFactor);
                requireNonNull(adjustmentFactor);
                requireNonNull(nominal);
                requireNonNull(tables);
            }

            @JsonIgnore
            @Override
            public Money firstAdditional() {
                return Money.ZERO;
            }

            @JsonIgnore
            @Override
            public Money secondAdditional() {
                return Money.ZERO;
            }

            @Override
            public FromServiceCanada withoutYears() {
                return this;
            }
        }

        @With
        @Builder(toBuilder = true)
        record Amounts(
                @Statute(act = Act.CANADA_PENSION_PLAN, section = "46", name = "Amount of retirement pension")
                Money monthly) {

            public Amounts {
                requireNonNull(monthly);
            }

            @Planner
            @JsonProperty
            public Money yearly() {
                return monthly.times(12);
            }

            public Amounts divide(Factor factor) {
                return Amounts.builder()
                        .monthly(monthly.dividedBy(factor).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .build();
            }
        }
    }
}
