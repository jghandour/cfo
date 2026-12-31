package com.jagsits.financial.personal.benefit.child;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.MonthPeriod;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.FromFirstStoredYear;
import com.jagsits.financial.common.reference.YearsRead;
import com.jagsits.financial.common.validation.DiedNotBeforeBirth;
import com.jagsits.financial.common.validation.PeriodsInOrder;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * The Canada child benefit, the child disability benefit and the province's child benefit (reference/benefits/child)
 * for a benefit year, July to June, month by month.
 */
public interface ChildBenefitCalculator extends Calculator {

    ChildBenefitResponse calculate(ChildBenefitRequest request);

    /**
     * A benefit year's child benefits, July to June, on the adjusted family net income of the calendar year before it
     * (the base year). Without a benefit year, the one this month is in; years after the published one are indexed with
     * {@code inflationRate}. What else ITA s. 122.6 asks that a household in a plan never meets has no field and is taken
     * as not applying: tax exemption, a non-resident's spouse deemed resident, a special allowance for a child, a child's
     * spouse claiming them; the recipient's or their spouse's status in Canada is taken as met.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @CohabitingStatusChanges
    @ReturnedAfterLeaving
    @RefundedInBenefitYear
    @FromFirstStoredYear(ChildBenefitCalculator.class)
    class ChildBenefitRequest implements YearsRead {

        /**
         * Named by the year its July is in; the one this month is in when left out.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        BenefitYear benefitYear;

        /**
         * The recipient's net income for the base year: their "income for the year", which s. 122.62(5)(b) and (6)(b)
         * deem their adjusted income after a spouse's death or a separation; for one non-resident in it, what it would
         * have been had they been resident in Canada throughout (s. 122.61(3)).
         */
        @NotNull
        @PositiveOrZero
        @FormLine(form = Form.T1, line = "23600", name = "Net income", precision = Precision.CENTS)
        Money netIncome;

        /**
         * Their own part of the base year's adjusted income: their income as if nothing were included under s.
         * 56(1)(q.1) or (6) or for a gain s. 79 or 40(3.21) reaches, or deductible under s. 20(1)(ww) or 60(y) or (z)
         * (ITA s. 122.6 "adjusted income"); left out: the net income.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "122.6", name = "Adjusted income")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @PositiveOrZero
        @Nullable
        Money adjustedIncome;

        /**
         * Their cohabiting spouse or common-law partner at the end of the base year, whose income is in the adjusted
         * income (s. 122.6); left out: none.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        @FormLine(form = Form.RC66, line = "Step 3 spouse", name = "Your spouse or common-law partner's information")
        Spouse spouse;

        /**
         * Each change of the recipient's marital status after the base year that changes who their cohabiting spouse
         * is (RC65), in date order: the months on the same base year from the month after it are on the income s.
         * 122.62(5) to (8) give.
         */
        @Builder.Default
        List<@Valid @NotNull MaritalStatusChange> maritalStatusChanges = List.of();

        /**
         * The day the recipient left Canada to live abroad: a non-resident at the beginning of each month after it,
         * until they return, they are no one's eligible individual (ITA s. 122.6 "eligible individual" (c)), nor
         * resident in the province on its first day; one who came to Canada during or
         * after the base year gives any day before the benefit year. Left out: resident throughout.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate leftCanada;

        /** The day they came back to live in Canada after leftCanada; left out: not back. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate returnedToCanada;

        @NotNull
        @Builder.Default
        List<@Valid @NotNull Child> children = List.of();

        @NotNull
        @DecimalMin("-0.1")
        @DecimalMax("0.2")
        @Builder.Default
        @Given
        Rate inflationRate = Rate.ZERO;

        /**
         * The prices the years after the published one are indexed by where they don't grow at one rate (a simulation's
         * path), standing in for the CPI (ITA s. 122.61(5)); empty: inflationRate's.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        InflationIndexRequest prices;

        /**
         * What was paid for the benefit year's months through `through` on an earlier assessment of the base
         * year, which a reassessment of it redetermines: the response's overpaid is its excess over what those months
         * now pay (ITA s. 160.1(1); the province's own rule). Left out: no earlier payment.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        Refunded refunded;

        @NotNull
        @Builder.Default
        @FormLine(
                form = Form.RC66,
                line = "Step 2 home address province",
                name = "Province or territory (or country if outside Canada)")
        Province province = Province.DEFAULT;

        @Override
        public List<YearRead> yearsRead() {
            return findBenefitYear()
                    .map(year -> List.of(YearRead.of(year.startYear(), "benefitYear")))
                    .orElse(List.of());
        }

        public Optional<BenefitYear> findBenefitYear() {
            return Optional.ofNullable(benefitYear);
        }

        @JsonIgnore
        public BenefitYear getBenefitYear() {
            return findBenefitYear().orElseThrow(() -> new IllegalStateException("The benefit year isn't filled in"));
        }

        public Optional<InflationIndexRequest> findPrices() {
            return Optional.ofNullable(prices);
        }

        public Optional<Refunded> findRefunded() {
            return Optional.ofNullable(refunded);
        }

        public Optional<Money> findAdjustedIncome() {
            return Optional.ofNullable(adjustedIncome);
        }

        public Optional<Spouse> findSpouse() {
            return Optional.ofNullable(spouse);
        }

        public Optional<LocalDate> findLeftCanada() {
            return Optional.ofNullable(leftCanada);
        }

        public Optional<LocalDate> findReturnedToCanada() {
            return Optional.ofNullable(returnedToCanada);
        }

        /**
         * Not a non-resident at the month's beginning: one leaving or coming back during its first day isn't yet.
         */
        boolean isResidentAtTheBeginningOf(YearMonth month) {
            return isResidentAt(month.atDay(1));
        }

        /** Not a non-resident at the day's first instant. */
        boolean isResidentAt(LocalDate day) {
            return findLeftCanada().filter(day::isAfter).isEmpty()
                    || findReturnedToCanada().filter(day::isAfter).isPresent();
        }

        /**
         * A cohabiting spouse or common-law partner: their incomes for the base year, for one non-resident in it what
         * they would have been had they been resident in Canada throughout (s. 122.61(3); CRA's form CTB9, Income of
         * Non-Resident Spouse or Common-Law Partner). Their residence changes nothing else here.
         */
        @Value
        @With
        @Builder(toBuilder = true)
        @Jacksonized
        public static class Spouse {
            @NotNull
            @PositiveOrZero
            @FormLine(form = Form.T1, line = "23600", name = "Net income", precision = Precision.CENTS)
            Money netIncome;

            /** Their part of the adjusted income (ITA s. 122.6); left out: the net income. */
            @Statute(act = Act.INCOME_TAX_ACT, section = "122.6", name = "Adjusted income")
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @PositiveOrZero
            @Nullable
            Money adjustedIncome;

            public Optional<Money> findAdjustedIncome() {
                return Optional.ofNullable(adjustedIncome);
            }
        }

        /**
         * RC65's Step 3: the recipient's new marital status and the date it began. A separation is dated its first day
         * apart, once they have been apart 90 days because of a breakdown (s. 122.6 "cohabiting spouse or common-law
         * partner"; RC65: "the effective day of your separated status is the date you started living apart").
         */
        @Value
        @With
        @Builder(toBuilder = true)
        @Jacksonized
        public static class MaritalStatusChange {

            @NotNull
            @FormLine(form = Form.RC65, line = "Step 3", name = "Your new marital status")
            @FormLine(form = Form.RC66, line = "Step 3", name = "Your marital status")
            Status status;

            @NotNull
            @FormLine(form = Form.RC65, line = "Step 3 date", name = "The date this status began")
            @FormLine(form = Form.RC66, line = "Step 3 date", name = "The date the selected status began")
            LocalDate date;

            /** The new spouse or common-law partner: married or living common-law alone (s. 122.62(7)(b)). */
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Valid
            @Nullable
            @FormLine(
                    form = Form.RC66,
                    line = "Step 3 spouse",
                    name = "Your spouse or common-law partner's information")
            Spouse spouse;

            public Optional<Spouse> findSpouse() {
                return Optional.ofNullable(spouse);
            }

            /** "the first calendar month that begins after that event" (s. 122.62(5)(a) to (7)(a)). */
            YearMonth firstMonth() {
                return YearMonth.from(date).plusMonths(1);
            }

            /**
             * RC65's statuses that change who the cohabiting spouse is (s. 122.62(5) to (7)); divorced or single, after a
             * separation, changes nothing the benefits read.
             */
            public enum Status {
                /** A person becomes the cohabiting spouse (s. 122.62(7)). */
                MARRIED,
                LIVING_COMMON_LAW,
                /** The cohabiting spouse ceases to be one (s. 122.62(6)). */
                SEPARATED,
                /** The cohabiting spouse dies (s. 122.62(5)). */
                WIDOWED;

                /** Whether the recipient has a cohabiting spouse from the change on. */
                public boolean cohabiting() {
                    return switch (this) {
                        case MARRIED, LIVING_COMMON_LAW -> true;
                        case SEPARATED, WIDOWED -> false;
                    };
                }
            }
        }

        @Value
        @With
        @Builder(toBuilder = true)
        @Jacksonized
        @MonthPeriod.SharedWithinEligible
        @DiedNotBeforeBirth
        @GivenWithDeath
        @DisabilityTaxCreditGivenOnce
        @DisabilityTaxCreditYearsNotAfterDeath
        public static class Child implements MonthPeriod.Custody, DiedNotBeforeBirth.Life {
            /**
             * What the page calls the child; the benefits don't read it.
             */
            @Nullable
            String name;

            @NotNull
            @FormLine(form = Form.RC66, line = "Step 6 date of birth", name = "Date of birth")
            LocalDate birthDate;

            /**
             * The day the child died: a qualified dependant, and the recipient its eligible individual where they were
             * immediately before the death, at the beginning of each of the six months after the death's month while it
             * would have been under 18 (ITA s. 122.62(9), (10); the province's own rule), no one its shared-custody
             * parent; its eligible and sharedCustody runs are read to the death's month alone. Left out: alive.
             */
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            LocalDate died;

            /**
             * Whether the recipient was the child's eligible individual immediately before its death (ITA s.
             * 122.62(10)(b)): the parent it lived with who primarily cared for it, or one of its shared-custody parents
             * (s. 122.6 "eligible individual" (a), (b)), where that differs from the death's month's beginning. Their
             * residence in Canada then ((c)) is leftCanada's and returnedToCanada's on the day of death, whatever this
             * says: a recipient abroad that day was no one's eligible individual. Left out: as at the death's month's
             * beginning, its eligible runs. Given only with died.
             */
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            Boolean eligibleImmediatelyBeforeDeath;

            /**
             * Whether an amount may be deducted for the child under ITA s. 118.3 (form T2201) for every taxation year the
             * benefit year reaches.
             */
            boolean disabilityTaxCredit;

            /**
             * The taxation years an amount may be deducted for the child under s. 118.3, where not every year the benefit
             * year reaches: s. 122.61(1) N (a) reads "the taxation year that includes the month". Left out: as
             * disabilityTaxCredit; refused beside it, and after the year of died (s. 122.62(12) gives the next year).
             */
            @Builder.Default
            List<@NotNull Year> disabilityTaxCreditYears = List.of();

            /**
             * The months the recipient is the child's eligible individual (ITA s. 122.6 "eligible individual"), where
             * another person is in some of them: left out, every month.
             */
            @Builder.Default
            @PeriodsInOrder
            @FormLine(
                    form = Form.RC66,
                    line = "Step 6 more than 60%",
                    name = "The date the child started living with you more than 60% of the time")
            List<@Valid @NotNull MonthPeriod> eligible = List.of();

            /**
             * The months the recipient is a shared-custody parent of the child at their beginning (ITA s. 122.6: the
             * two parents, not cohabiting spouses of each other, each living with it at least 40% of the time or about
             * equally): each benefit for such a month is half the total of the amount with the child and without it
             * (s. 122.61(1.1)).
             */
            @Builder.Default
            @PeriodsInOrder
            @FormLine(
                    form = Form.RC66,
                    line = "Step 6 40% to 60%",
                    name = "The date the child started living with you 40% to 60% of the time")
            List<@Valid @NotNull MonthPeriod> sharedCustody = List.of();

            @Override
            public Optional<LocalDate> findDied() {
                return Optional.ofNullable(died);
            }

            public Optional<Boolean> findEligibleImmediatelyBeforeDeath() {
                return Optional.ofNullable(eligibleImmediatelyBeforeDeath);
            }

            /** ITA s. 122.62(10)(b), but for the recipient's residence; filled in with died ({@link #withDefaults}). */
            boolean wasEligibleImmediatelyBeforeDeath() {
                return findEligibleImmediatelyBeforeDeath()
                        .orElseThrow(() -> new IllegalStateException("eligibleImmediatelyBeforeDeath isn't filled in"));
            }

            /**
             * With died, eligibleImmediatelyBeforeDeath left out filled in as at the death's month's beginning (a
             * convention). Runs before validation: a run missing its first month leaves it out, validation's to refuse.
             */
            @SuppressWarnings("ConstantValue")
            Child withDefaults() {
                if (eligibleImmediatelyBeforeDeath != null
                        || eligible.stream().anyMatch(run -> run == null || run.getFrom() == null)) {
                    return this;
                }
                return findDied()
                        .map(died -> withEligibleImmediatelyBeforeDeath(isEligibleIn(YearMonth.from(died))))
                        .orElse(this);
            }

            /** s. 122.61(1) N (a). */
            boolean hasDisabilityTaxCreditFor(Year taxationYear) {
                return disabilityTaxCredit || disabilityTaxCreditYears.contains(taxationYear);
            }

            boolean isEligibleIn(YearMonth month) {
                return eligible.isEmpty() || MonthPeriod.anyCovers(eligible, month);
            }

            boolean isSharedIn(YearMonth month) {
                return MonthPeriod.anyCovers(sharedCustody, month);
            }

            /** As known at {@code month}'s beginning, from then on (s. 122.61(2)): a later death not foreseen. */
            Child asAt(YearMonth month) {
                return toBuilder()
                        .died(
                                findDied()
                                                .filter(day -> day.isBefore(month.atDay(1)))
                                                .isPresent()
                                        ? died
                                        : null)
                        .eligible(List.of())
                        .sharedCustody(
                                isSharedIn(month)
                                        ? List.of(MonthPeriod.builder()
                                                .from(month)
                                                .build())
                                        : List.of())
                        .build();
            }
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Refunded {

        /** The last month paid. */
        @NotNull
        YearMonth through;

        @Statute(act = Act.INCOME_TAX_ACT, section = "160.1(1)", name = "Where excess refunded")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money canadaChildBenefit = Money.ZERO;

        @Statute(act = Act.INCOME_TAX_ACT, section = "160.1(1)", name = "Where excess refunded")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money childDisabilityBenefit = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @StatuteByJurisdiction(by = ProvincialChildBenefit.class, method = "repayable")
        Money provincialChildBenefit = Money.ZERO;
    }

    /**
     * The benefit year's months and what the year pays.
     *
     * @param overpaid left out without the request's refunded
     */
    @Builder(toBuilder = true)
    record ChildBenefitResponse(
            Engine engine,
            Province province,
            BenefitYear benefitYear,
            List<Month> months,
            ChildBenefits annual,
            @Nullable Overpaid overpaid,
            List<Warning> warnings)
            implements Warned<ChildBenefitResponse> {

        @Override
        public ChildBenefitResponse withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static ChildBenefitResponseBuilder builder() {
            return new ChildBenefitResponseBuilder().warnings(List.of());
        }

        public ChildBenefitResponse {
            warnings = List.copyOf(warnings);
            requireNonNull(engine);
            requireNonNull(province);
            requireNonNull(benefitYear);
            months = List.copyOf(months);
            requireNonNull(annual);
        }

        public Optional<Overpaid> findOverpaid() {
            return Optional.ofNullable(overpaid);
        }

        /**
         * What of the request's refunded the recipient repays, now its months pay less on the base year as reassessed;
         * negative where they pay more, which is paid them.
         */
        @Builder(toBuilder = true)
        public record Overpaid(
                @Statute(act = Act.INCOME_TAX_ACT, section = "160.1(1)", name = "Where excess refunded")
                Money canadaChildBenefit,

                @Statute(act = Act.INCOME_TAX_ACT, section = "160.1(1)", name = "Where excess refunded")
                Money childDisabilityBenefit,

                @StatuteByJurisdiction(by = ProvincialChildBenefit.class, method = "repayable")
                Money provincialChildBenefit)
                implements Deflatable<Overpaid> {

            public Overpaid {
                requireNonNull(canadaChildBenefit);
                requireNonNull(childDisabilityBenefit);
                requireNonNull(provincialChildBenefit);
            }

            public Overpaid plus(Overpaid other) {
                return Overpaid.builder()
                        .canadaChildBenefit(canadaChildBenefit.plus(other.canadaChildBenefit))
                        .childDisabilityBenefit(childDisabilityBenefit.plus(other.childDisabilityBenefit))
                        .provincialChildBenefit(provincialChildBenefit.plus(other.provincialChildBenefit))
                        .build();
            }

            /** What it all comes to, the one owed it owes or is owed. */
            public Money total() {
                return canadaChildBenefit.plus(childDisabilityBenefit).plus(provincialChildBenefit);
            }

            @Override
            public Overpaid deflate(Factor inflationFactor) {
                return Overpaid.builder()
                        .canadaChildBenefit(canadaChildBenefit.deflate(inflationFactor))
                        .childDisabilityBenefit(childDisabilityBenefit.deflate(inflationFactor))
                        .provincialChildBenefit(provincialChildBenefit.deflate(inflationFactor))
                        .build();
            }
        }

        /**
         * What the month pays: a twelfth of each benefit's year at the month's rate.
         *
         * @param children the children they're paid for (born before the month, under 18 at its beginning, or deemed so
         *     in the six months after a death's, ITA s. 122.62(9))
         */
        @Builder(toBuilder = true)
        public record Month(YearMonth month, int children, ChildBenefits monthly) {

            public Month {
                requireNonNull(month);
                requireNonNull(monthly);
            }
        }
    }
}
