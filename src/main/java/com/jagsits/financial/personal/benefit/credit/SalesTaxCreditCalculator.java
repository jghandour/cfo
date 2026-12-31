package com.jagsits.financial.personal.benefit.credit;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.MonthPeriod;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.ProvincialTypes;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.FormLineByJurisdiction;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.FromFirstStoredYear;
import com.jagsits.financial.common.reference.TablesUsed;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.annotation.JsonTypeIdResolver;

/**
 * The Canada Groceries and Essentials Benefit (the GST/HST credit, ITA s. 122.5) and the province's sales tax credit
 * for a benefit year (from July; reference/benefits/credit), on the base year's incomes: each month's amounts and what
 * is paid for it.
 */
public interface SalesTaxCreditCalculator extends Calculator {

    SalesTaxCreditsResponse calculate(SalesTaxCreditsRequest request);

    /**
     * A household's credits for a benefit year (July to June), on the incomes of the calendar year before it (the base
     * year). Years after the published one are indexed with {@code inflationRate}, or {@code prices} where given.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @ValidMonths
    @PaidWhileRelatedGiven
    @UnionNotAfterDeath
    @FromFirstStoredYear(SalesTaxCreditCalculator.class)
    class SalesTaxCreditsRequest implements YearsRead {

        /**
         * Named by the year its July is in; the one this month is in when left out.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        BenefitYear benefitYear;

        /** ITA s. 122.5(5): of a couple, the one the Minister designates. */
        @NotNull
        @Valid
        Person individual;

        /**
         * Their spouse or common-law partner; left out for none.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        Person spouse;

        /**
         * The day they became spouses or common-law partners, the spouse their qualified relation (ITA s. 122.5(1))
         * at the beginning of each month after it; left out: before the benefit year. Not after either one's death.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate cohabitingFrom;

        /**
         * Their first day living apart because of a breakdown of the marriage or common-law partnership, for at least
         * 90 days (s. 122.6 "cohabiting spouse or common-law partner"): no qualified relation at the beginning of
         * each month after it; left out: not separated.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate separated;

        /**
         * Whether, of the couple, the Minister designates the spouse for the federal credit (ITA s. 122.5(5)): in a
         * month the spouse is the individual's qualified relation and an eligible individual, the federal credit is
         * the spouse's, and the province's too unless its own rule designates the individual (its senior); what
         * is the spouse's is left to the spouse's own request, so the response is the individual's own months. Left
         * out: the individual is the one designated.
         */
        @Builder.Default
        boolean spouseDesignated = false;

        /**
         * Whether, of the couple, the spouse applies for the province's credits on their residence's cost, where the
         * province's own rules leave the choice to the couple; left out: as the province designates for its sales tax
         * credit.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Boolean spouseClaimsResidenceCredits;

        /**
         * The first month asked for; left out: the benefit year's July.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        YearMonth firstMonth;

        /**
         * The last month asked for; left out: the benefit year's June.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        YearMonth lastMonth;

        @NotNull
        @DecimalMin("-0.1")
        @DecimalMax("0.2")
        @Builder.Default
        @Given
        Rate inflationRate = Rate.ZERO;

        /**
         * The prices the benefit year's tables are indexed with (a path's, a plan's); left out: inflationRate from the
         * benefit year.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        InflationIndexRequest prices;

        /**
         * What was paid for the months asked on an earlier assessment of the base year, which a reassessment of it
         * redetermines: the response's overpaid is its excess over what is now paid (ITA s. 160.1(1); the province's
         * own rule). Left out: no earlier payment.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        Refunded refunded;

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

        public Optional<Person> findSpouse() {
            return Optional.ofNullable(spouse);
        }

        public Optional<Boolean> findSpouseClaimsResidenceCredits() {
            return Optional.ofNullable(spouseClaimsResidenceCredits);
        }

        public Optional<LocalDate> findCohabitingFrom() {
            return Optional.ofNullable(cohabitingFrom);
        }

        public Optional<LocalDate> findSeparated() {
            return Optional.ofNullable(separated);
        }

        /**
         * The base year's months the individual and the spouse are each other's qualified relation at the beginning of:
         * cohabiting, both alive and neither a non-resident then (ITA s. 122.5(1), (2)).
         */
        public int baseYearMonthsRelated() {
            return findSpouse()
                    .map(spouse -> baseYearMonthsRelated(
                            getBenefitYear().baseYear(), individual, spouse, cohabitingFrom, separated))
                    .orElse(0);
        }

        /**
         * Of a base year, the months two people are each other's qualified relation at the beginning of (ITA s.
         * 122.5(1), (2)), as the request's couple are with {@code cohabitingFrom} and {@code separated}: a
         * spouse or partner a request doesn't name (a {@code formerPartner}) as much as its own.
         */
        public static int baseYearMonthsRelated(
                Year baseYear,
                Person one,
                Person other,
                @Nullable LocalDate cohabitingFrom,
                @Nullable LocalDate separated) {
            int count = 0;
            for (int month = 1; month <= 12; month++) {
                var m = baseYear.atMonth(month);
                LocalDate first = m.atDay(1);
                if (cohabitsAtTheBeginningOf(m, cohabitingFrom, separated)
                        && one.isAliveAt(first)
                        && other.isAliveAt(first)
                        && one.isResidentAt(first)
                        && other.isResidentAt(first)) {
                    count++;
                }
            }
            return count;
        }

        public boolean cohabitsAtTheBeginningOf(YearMonth month) {
            return cohabitsAtTheBeginningOf(month, cohabitingFrom, separated);
        }

        /**
         * Whether a couple are cohabiting spouses at the month's beginning, its first instant: a union or separation
         * during the 1st is after it.
         */
        private static boolean cohabitsAtTheBeginningOf(
                YearMonth month, @Nullable LocalDate cohabitingFrom, @Nullable LocalDate separated) {
            LocalDate start = month.atDay(1);
            return (cohabitingFrom == null || cohabitingFrom.isBefore(start))
                    && (separated == null || !start.isAfter(separated));
        }

        public Optional<YearMonth> findFirstMonth() {
            return Optional.ofNullable(firstMonth);
        }

        public Optional<YearMonth> findLastMonth() {
            return Optional.ofNullable(lastMonth);
        }

        public Optional<InflationIndexRequest> findPrices() {
            return Optional.ofNullable(prices);
        }

        public Optional<Refunded> findRefunded() {
            return Optional.ofNullable(refunded);
        }

        @Value
        @With
        @Builder(toBuilder = true)
        @Jacksonized
        public static class Refunded {

            @Statute(act = Act.INCOME_TAX_ACT, section = "160.1(1)", name = "Where excess refunded")
            @NotNull
            @PositiveOrZero
            @Builder.Default
            Money groceriesAndEssentials = Money.ZERO;

            /** The province's benefit its sales tax credit is paid in. */
            @NotNull
            @PositiveOrZero
            @Builder.Default
            @StatuteByJurisdiction(by = ProvincialSalesTaxCredit.class, method = "repayable")
            Money provincialBenefit = Money.ZERO;
        }

        @Value
        @With
        @Builder(toBuilder = true)
        @Jacksonized
        @ResidenceInProvince
        @DiedNotBeforeBirth
        @ReturnedAfterLeaving
        public static class Person implements DiedNotBeforeBirth.Life {

            @NotNull
            LocalDate birthDate;

            /**
             * Where they live: the province whose credit is paid with the federal one.
             */
            @NotNull
            @Builder.Default
            Province province = Province.DEFAULT;

            /**
             * The province they resided in on the base year's last day, which the province's credits on a home ask;
             * left out: province.
             */
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            Province baseYearProvince;

            /**
             * Their net income for the base year. The single supplement is phased in on the individual's.
             */
            @NotNull
            @PositiveOrZero
            @FormLine(form = Form.T1, line = "23600", name = "Net income", precision = Precision.CENTS)
            Money netIncome;

            /**
             * Their income for the base year as if nothing were deductible under paragraph 20(1)(ww) or included for
             * split income (ITA s. 122.5(1) "adjusted income"); left out: the net income.
             */
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @PositiveOrZero
            @Nullable
            @Statute(act = Act.INCOME_TAX_ACT, section = "122.5(1) \"adjusted income\"", name = "Adjusted income")
            Money adjustedIncome;

            /**
             * The first day they were married or in a common-law partnership, or a parent living with their child
             * (ITA s. 122.5(1) "eligible individual" (b)); left out: never.
             */
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            LocalDate marriedOrParentSince;

            /**
             * The day they died, after which they are no eligible individual or qualified relation (s. 122.5(2)(a));
             * left out: alive.
             */
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "122.5(2)(a)",
                    name = "Persons not eligible individuals, qualified relations or qualified dependants")
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            LocalDate died;

            /**
             * The day they left Canada to live abroad: a non-resident at the beginning of each month after it, until
             * they return, they are neither an eligible individual nor a qualified relation (ITA s. 122.5(2)(c)), nor
             * resident in the province; left out: resident throughout.
             */
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            LocalDate leftCanada;

            /**
             * The day they came back to live in Canada after leftCanada; left out: not back.
             */
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            LocalDate returnedToCanada;

            /**
             * Whether they asked, in their return for the base year, to have the province's credit for the 12 months
             * paid at once at their end, where the province's act allows it.
             */
            @Builder.Default
            boolean singlePayment = false;

            /**
             * Their children under 19 who live with them: each listed under the one of a couple it lives with.
             */
            @Builder.Default
            List<@Valid @NotNull Child> children = List.of();

            /**
             * What they paid in the base year for their principal residence, which the province's credits on its cost
             * read; of a couple at the base year's end, each person's own payments. Left out: none, and no principal
             * residence at the base year's end.
             */
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Valid
            @Nullable
            Residence residence;

            public Optional<Residence> findResidence() {
                return Optional.ofNullable(residence);
            }

            public Optional<Money> findAdjustedIncome() {
                return Optional.ofNullable(adjustedIncome);
            }

            public Optional<Province> findBaseYearProvince() {
                return Optional.ofNullable(baseYearProvince);
            }

            @JsonIgnore
            public Province getBaseYearProvince() {
                return findBaseYearProvince()
                        .orElseThrow(() -> new IllegalStateException("The base year's province isn't filled in"));
            }

            @JsonIgnore
            public Money getAdjustedIncome() {
                return findAdjustedIncome().orElseThrow(() -> new IllegalStateException("No adjusted income"));
            }

            public Optional<LocalDate> findMarriedOrParentSince() {
                return Optional.ofNullable(marriedOrParentSince);
            }

            @Override
            public Optional<LocalDate> findDied() {
                return Optional.ofNullable(died);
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
            public boolean isResidentAtTheBeginningOf(YearMonth month) {
                return isResidentAt(month.atDay(1));
            }

            /**
             * Not a non-resident at the day's first instant.
             */
            public boolean isResidentAt(LocalDate day) {
                return leftCanada == null
                        || !day.isAfter(leftCanada)
                        || (returnedToCanada != null && day.isAfter(returnedToCanada));
            }

            /**
             * Alive at the day's first instant: one dying during it hasn't died before it.
             */
            public boolean isAliveAt(LocalDate day) {
                return died == null || !died.isBefore(day);
            }

            /** The children in {@code living} the parent is the eligible individual of then: all of them, mostly. */
            private static List<Child> eligibleIn(List<Child> living, YearMonth month) {
                for (int i = 0; i < living.size(); i++) {
                    if (!living.get(i).isEligibleIn(month)) {
                        var eligible = new ArrayList<Child>();
                        for (var other : living) {
                            if (other.isEligibleIn(month)) {
                                eligible.add(other);
                            }
                        }
                        return eligible;
                    }
                }
                return living;
            }

            /**
             * The children living with them, as known at the beginning of {@code knownAt}, each in a month its parent
             * there is its eligible individual: their own, their qualified relation's, or without one, once the
             * request's {@code other} person has died or left Canada, the children of both listed under the other, who
             * stay with the parent that remains (the other's eligible dependant mark isn't theirs).
             */
            public List<Child> childrenLivingWith(
                    @Nullable Person relation, @Nullable Person other, YearMonth knownAt) {
                boolean ownEmpty = children.isEmpty();
                if (relation != null) {
                    if (ownEmpty && relation.getChildren().isEmpty()) {
                        return List.of();
                    }
                } else if (ownEmpty && (other == null || other.getChildren().isEmpty())) {
                    return List.of();
                }
                var living = new ArrayList<Child>(children.size()
                        + (relation != null ? relation.getChildren().size() : 0));
                living.addAll(children);
                if (relation != null) {
                    living.addAll(relation.getChildren());
                } else if (other != null
                        && !(other.isAliveAt(knownAt.atDay(1)) && other.isResidentAtTheBeginningOf(knownAt))) {
                    for (var child : other.getChildren()) {
                        if (child.isChildOfBoth()) {
                            living.add(child.withEligibleDependant(false));
                        }
                    }
                }
                return eligibleIn(living, knownAt);
            }
        }

        @Value
        @With
        @Builder(toBuilder = true)
        @Jacksonized
        public static class Residence {

            /**
             * Rent paid for it, meals and board left out.
             */
            @NotNull
            @PositiveOrZero
            @Builder.Default
            @FormLineByJurisdiction(
                    by = ProvincialSalesTaxCredit.class,
                    method = "rentPaid",
                    precision = Precision.CENTS)
            Money rent = Money.ZERO;

            /**
             * Municipal property tax paid for one they owned.
             */
            @NotNull
            @PositiveOrZero
            @Builder.Default
            @FormLineByJurisdiction(
                    by = ProvincialSalesTaxCredit.class,
                    method = "propertyTaxPaid",
                    precision = Precision.CENTS)
            Money propertyTax = Money.ZERO;

            /**
             * Whether they had a principal residence in the province on the base year's last day.
             */
            @Builder.Default
            boolean heldAtYearEnd = true;

            /**
             * What only the province's credits ask, its type the province's; left out: none of it.
             */
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Valid
            @Nullable
            ProvincialResidence provincial;

            /**
             * Of rent and propertyTax, what was paid for the base year's months they were the request's other person's
             * qualified relation, which a province's credits on a home may count for the other; asked where they were
             * relations in some of its months but not all.
             */
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Valid
            @Nullable
            Payments paidWhileRelated;

            /**
             * The rent and property tax a spouse or common-law partner the request doesn't name (one who died, or from
             * whom they separated, before the base year's end) paid for their home for the base year's months they were
             * qualified relations; left out: none.
             */
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Valid
            @Nullable
            Payments formerPartner;

            public Optional<ProvincialResidence> findProvincial() {
                return Optional.ofNullable(provincial);
            }

            public Optional<Payments> findPaidWhileRelated() {
                return Optional.ofNullable(paidWhileRelated);
            }

            public Optional<Payments> findFormerPartner() {
                return Optional.ofNullable(formerPartner);
            }

            @JsonIgnore
            public Payments getPayments() {
                return Payments.builder().rent(rent).propertyTax(propertyTax).build();
            }
        }

        @Value
        @With
        @Builder(toBuilder = true)
        @Jacksonized
        public static class Payments {

            public static final Payments NONE = Payments.builder().build();

            @NotNull
            @PositiveOrZero
            @Builder.Default
            @FormLineByJurisdiction(
                    by = ProvincialSalesTaxCredit.class,
                    method = "rentPaid",
                    precision = Precision.CENTS)
            Money rent = Money.ZERO;

            @NotNull
            @PositiveOrZero
            @Builder.Default
            @FormLineByJurisdiction(
                    by = ProvincialSalesTaxCredit.class,
                    method = "propertyTaxPaid",
                    precision = Precision.CENTS)
            Money propertyTax = Money.ZERO;

            public Payments plus(Payments other) {
                return toBuilder()
                        .rent(rent.plus(other.getRent()))
                        .propertyTax(propertyTax.plus(other.getPropertyTax()))
                        .build();
            }

            @JsonIgnore
            public boolean isAnyPaid() {
                return rent.isPositive() || propertyTax.isPositive();
            }
        }

        @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
        @JsonTypeIdResolver(ProvincialTypes.class)
        public interface ProvincialResidence {

            Province province();
        }

        @Value
        @With
        @Builder(toBuilder = true)
        @Jacksonized
        @MonthPeriod.SharedWithinEligible
        @DiedNotBeforeBirth
        public static class Child implements MonthPeriod.Custody, DiedNotBeforeBirth.Life {

            @NotNull
            LocalDate birthDate;

            /**
             * The day the child died: no qualified dependant in a month after it (ITA s. 122.5(2)(a)), but where the
             * province's own rule keeps one who died after the base year as if alive, its eligible and sharedCustody
             * runs after the death are the facts but for it. Left out: alive.
             */
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "122.5(2)(a)",
                    name = "Persons not eligible individuals, qualified relations or qualified dependants")
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            LocalDate died;

            /**
             * The months the parent is the child's eligible individual (ITA s. 122.6, which s. 122.5(6)(b) reads for
             * a child two people could claim), where another is in some of them: left out, every month.
             */
            @Builder.Default
            @PeriodsInOrder
            List<@Valid @NotNull MonthPeriod> eligible = List.of();

            /**
             * The months the parent is a shared-custody parent of the child (ITA s. 122.6) at their beginning: each
             * credit for such a month is the average of its amounts with the child and without (s. 122.5(3.06); the
             * province's own rule).
             */
            @Builder.Default
            @PeriodsInOrder
            List<@Valid @NotNull MonthPeriod> sharedCustody = List.of();

            /**
             * Whether the parent could deduct the amount for an eligible dependant (ITA s. 118(1)(b)) for the child for
             * the base year: one without a spouse has the spouse's amount for such a child (s. 122.5(3.005)(c)), the
             * child's amount otherwise; left out: if the child was born by the base year's end.
             */
            @Statute(act = Act.INCOME_TAX_ACT, section = "118(1)(b)", name = "Wholly dependent person")
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            Boolean eligibleDependant;

            /**
             * Whether the request's other person is the child's parent too: the child then lives with them once the
             * person it is listed under has died or left Canada.
             */
            @Builder.Default
            boolean childOfBoth = false;

            @Override
            public Optional<LocalDate> findDied() {
                return Optional.ofNullable(died);
            }

            public Optional<Boolean> findEligibleDependant() {
                return Optional.ofNullable(eligibleDependant);
            }

            public boolean isEligibleIn(YearMonth month) {
                return eligible.isEmpty() || MonthPeriod.anyCovers(eligible, month);
            }

            public boolean isSharedIn(YearMonth month) {
                return MonthPeriod.anyCovers(sharedCustody, month);
            }

            @JsonIgnore
            public boolean isEligibleDependant() {
                return findEligibleDependant()
                        .orElseThrow(() -> new IllegalStateException("Whether an eligible dependant isn't filled in"));
            }
        }
    }

    /**
     * The months asked and what is paid for them.
     *
     * @param overpaid left out without the request's refunded
     */
    @Builder(toBuilder = true)
    record SalesTaxCreditsResponse(
            Engine engine,
            Province province,
            BenefitYear benefitYear,
            List<CreditMonth> months,
            SalesTaxCredits paid,
            @Nullable Overpaid overpaid,
            List<Warning> warnings)
            implements Warned<SalesTaxCreditsResponse> {

        @Override
        public SalesTaxCreditsResponse withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static SalesTaxCreditsResponseBuilder builder() {
            return new SalesTaxCreditsResponseBuilder().warnings(List.of());
        }

        public SalesTaxCreditsResponse {
            warnings = List.copyOf(warnings);
            requireNonNull(engine);
            requireNonNull(province);
            requireNonNull(benefitYear);
            months = List.copyOf(months);
            requireNonNull(paid);
        }

        public Optional<Overpaid> findOverpaid() {
            return Optional.ofNullable(overpaid);
        }

        /**
         * What of the request's refunded the recipient repays, now less is paid on the base year as reassessed;
         * negative where more is, which is paid them.
         */
        @Builder(toBuilder = true)
        public record Overpaid(
                @Statute(act = Act.INCOME_TAX_ACT, section = "160.1(1)", name = "Where excess refunded")
                Money groceriesAndEssentials,

                @StatuteByJurisdiction(by = ProvincialSalesTaxCredit.class, method = "repayable")
                Money provincialBenefit)
                implements Deflatable<Overpaid> {

            public Overpaid {
                requireNonNull(groceriesAndEssentials);
                requireNonNull(provincialBenefit);
            }

            public Overpaid plus(Overpaid other) {
                return Overpaid.builder()
                        .groceriesAndEssentials(groceriesAndEssentials.plus(other.groceriesAndEssentials))
                        .provincialBenefit(provincialBenefit.plus(other.provincialBenefit))
                        .build();
            }

            /** What it all comes to, the one owed it owes or is owed. */
            public Money total() {
                return groceriesAndEssentials.plus(provincialBenefit);
            }

            @Override
            public Overpaid deflate(Factor inflationFactor) {
                return Overpaid.builder()
                        .groceriesAndEssentials(groceriesAndEssentials.deflate(inflationFactor))
                        .provincialBenefit(provincialBenefit.deflate(inflationFactor))
                        .build();
            }
        }

        /**
         * One month, for the household as it stands at its beginning.
         *
         * @param spouse   whether the spouse is the individual's qualified relation: cohabiting, alive and resident
         * @param children the qualified dependants: under 19 at the beginning of the month
         * @param provincialBenefit the province's benefit its sales tax credit is paid in, with what is paid
         */
        @Builder(toBuilder = true)
        public record CreditMonth(
                YearMonth month,
                boolean spouse,
                int children,
                GroceriesPayment groceriesAndEssentials,
                ProvincialCredit provincialSalesTaxCredit,
                ProvincialBenefit provincialBenefit) {

            public CreditMonth {
                requireNonNull(month);
                requireNonNull(groceriesAndEssentials);
                requireNonNull(provincialSalesTaxCredit);
                requireNonNull(provincialBenefit);
            }
        }

        /**
         * The federal credit's month.
         *
         * @param annual      the benefit year's amount on this month's household
         * @param paid        a quarter in January, April, July and October for each month the individual is an eligible
         *                    individual in, or the year at once in July when a quarter would be too small, and the
         *                    additional payment of the month it is in
         * @param additionalPayment of paid, what s. 122.5(3.004) deems paid in the month (4.4) specifies, January
         *                    2026; left out in every other month
         * @param paymentDate empty in the months nothing is paid
         * @param tables      what the credit read
         */
        @Builder(toBuilder = true)
        public record GroceriesPayment(
                @Statute(act = Act.INCOME_TAX_ACT, section = "122.5(3)", name = "Deemed payment on account of tax")
                Money annual,

                @Statute(act = Act.INCOME_TAX_ACT, section = "122.5(3)", name = "Deemed payment on account of tax")
                @Statute(
                        act = Act.INCOME_TAX_ACT,
                        section = "122.5(3.004)",
                        name = "Additional deemed payment — January 2026")
                Money paid,

                @Statute(
                        act = Act.INCOME_TAX_ACT,
                        section = "122.5(3.004)",
                        name = "Additional deemed payment — January 2026")
                @Nullable
                Money additionalPayment,

                @Nullable LocalDate paymentDate,
                @JsonIgnore TablesUsed tables) {

            public GroceriesPayment {
                requireNonNull(annual);
                requireNonNull(paid);
                requireNonNull(tables);
            }

            public Optional<LocalDate> findPaymentDate() {
                return Optional.ofNullable(paymentDate);
            }

            public Optional<Money> findAdditionalPayment() {
                return Optional.ofNullable(additionalPayment);
            }
        }

        /**
         * The province's sales tax credit's month.
         *
         * @param paidTo the credit of a couple goes to the spouse the province designates
         * @param annual the benefit year's amount on this month's household
         */
        @Builder(toBuilder = true)
        public record ProvincialCredit(
                PaidTo paidTo,

                @StatuteByJurisdiction(by = ProvincialSalesTaxCredit.class, method = "annual")
                Money annual) {

            public ProvincialCredit {
                requireNonNull(paidTo);
                requireNonNull(annual);
            }
        }

        @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
        public interface ProvincialBenefit {

            Money paid();

            /**
             * What the month pays their spouse, of the credits the province gives the spouse while the request leaves
             * them in the individual's (the spouse not being the couple's designated one).
             */
            Money paidToSpouse();

            Optional<LocalDate> findPaymentDate();

            TablesUsed tables();
        }

        public enum PaidTo {
            INDIVIDUAL,
            SPOUSE
        }
    }
}
