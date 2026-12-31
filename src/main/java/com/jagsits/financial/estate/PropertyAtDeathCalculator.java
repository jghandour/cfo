package com.jagsits.financial.estate;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.FromFirstStoredYear;
import com.jagsits.financial.common.reference.YearsRead;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.annotation.JsonSerialize;

/**
 * What a person's death does to each thing they held: capital property deemed sold at its value or rolled over to a
 * spouse (ITA s. 70(5), (6)), a principal residence's exemption (s. 40(2)(b)), an RRSP's or a RRIF's value as the
 * deceased's income or a qualifying survivor's (spouse, or financially dependent child or grandchild: s. 146(1),
 * 146(8.8), (8.9), 146.3(1), (6), (6.1)), with their transfer deduction (s. 60(l), 146(2)(b.4)), a TFSA passing to a
 * successor holder (s. 146.2(1)), and depreciable property, a rental's or a business's, its class's recapture or terminal
 * loss (s. 13(1), 20(16)) and the recipient's capital cost (s. 70(5)(c), (d), (6)(d)(i), (e)).
 */
public interface PropertyAtDeathCalculator extends Calculator {
    PropertyAtDeath calculate(PropertyAtDeathRequest request);

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @FromFirstStoredYear(PropertyAtDeathCalculator.class)
    @PassesAsTheLawAllows
    class PropertyAtDeathRequest implements YearsRead {

        /** The final return's year is its year. */
        @NotNull
        @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
        LocalDate dateOfDeath;

        /** Indexes preceding-year dependency thresholds after the latest stored reference data. Defaults to 0. */
        @NotNull
        @DecimalMin("-0.1")
        @DecimalMax("0.2")
        @Builder.Default
        @Given
        Rate inflationRate = Rate.ZERO;

        /**
         * The prices preceding-year thresholds past the latest reference data are indexed with, a rate of their own in
         * some years (a path's); left out: inflationRate from the year of death.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        InflationIndexRequest prices;

        /** A rollover to a spouse or a spouse trust needs it (s. 70(6)). Defaults to true. */
        @Builder.Default
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "70(6)",
                name = "Where transfer or distribution to spouse or spouse trust")
        boolean residentInCanadaImmediatelyBeforeDeath = true;

        /** Their spouse or common-law partner who survives them; empty when there is none. */
        @JsonProperty
        @Valid
        @Getter(AccessLevel.NONE)
        @Nullable
        Spouse spouse;

        /**
         * Children or grandchildren of the deceased who receive property as a consequence of the death, each with their
         * prior-year income and infirmity for the refund-of-premiums / designated-benefit rules (s. 146(1), (1.1),
         * 146.3(1)).
         */
        @NotNull
        @Builder.Default
        List<@NotNull @Valid ChildOrGrandchild> childrenOrGrandchildren = List.of();

        @NotNull
        @Builder.Default
        List<@NotNull @Valid Property> properties = List.of();

        /**
         * The deceased's own classes of the depreciable property among the properties (a co-owner's their share, as
         * T776 has it), each with every property of the class: all of it is deemed disposed of at the death.
         */
        @NotNull
        @Builder.Default
        List<@NotNull @Valid DepreciableClass> depreciableClasses = List.of();

        @Override
        public List<YearRead> yearsRead() {
            return findYear()
                    .map(year -> List.of(YearRead.of(year, "dateOfDeath")))
                    .orElse(List.of());
        }

        @SuppressWarnings("OptionalOfNullableMisuse") // read before validation, which reports a missing date
        public Optional<Year> findYear() {
            return Optional.ofNullable(dateOfDeath).map(Year::from);
        }

        @JsonIgnore
        public Year getYear() {
            return Year.from(dateOfDeath);
        }

        public Optional<InflationIndexRequest> findPrices() {
            return Optional.ofNullable(prices);
        }

        public InflationIndex inflationIndex() {
            return findPrices()
                    .map(InflationIndexRequest::index)
                    .orElseGet(() -> InflationIndex.of(getYear(), inflationRate));
        }

        public Optional<Spouse> findSpouse() {
            return Optional.ofNullable(spouse);
        }

        public Optional<ChildOrGrandchild> findChildOrGrandchild(String id) {
            return childrenOrGrandchildren.stream()
                    .filter(c -> c != null && id.equals(c.getId()))
                    .findFirst();
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Spouse {

        /** A rollover to them needs it (s. 70(6)(a)). Defaults to true. */
        @Builder.Default
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "70(6)",
                name = "Where transfer or distribution to spouse or spouse trust")
        boolean residentInCanadaImmediatelyBeforeDeath = true;

        /** Birth date of the surviving spouse; fills age at year-end when age is omitted. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate birthDate;

        /**
         * Age reached by the surviving spouse at the end of the year of death: transfers to the spouse's own RRSP are
         * disallowed above 71 (s. 146(2)(b.4)), FHSA transfers require ages 18 to 71 at year-end, and FHSA
         * successor-holder status requires age 18 at death (from birthDate when given, else age) and at most 71 at
         * year-end (s. 146.6(1), (13)(b), (16)(a)(i)). When both birthDate and age are omitted, taken as within the
         * limit.
         */
        @Min(0)
        @Max(125)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "146(2)(b.4)", name = "RRSP maturity age limit")
        Integer age;

        public Optional<LocalDate> findBirthDate() {
            return Optional.ofNullable(birthDate);
        }

        public Optional<Integer> findAge() {
            return Optional.ofNullable(age);
        }

        public Spouse withAgeIn(Year year) {
            return age != null || birthDate == null ? this : withAge(year.getValue() - birthDate.getYear());
        }

        /** Age reached in {@code year}, from {@code age} if given, else {@code birthDate}. */
        @SuppressWarnings("OptionalOfNullableMisuse")
        public Optional<Integer> ageIn(Year year) {
            return findAge().or(() -> findBirthDate().map(b -> year.getValue() - b.getYear()));
        }
    }

    /**
     * A child or grandchild of the deceased who receives property as a consequence of the death, used to determine
     * financial dependency (s. 146(1) "refund of premiums" (b), s. 146(1.1)) and s. 60(l) transfer eligibility.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class ChildOrGrandchild {

        @NotNull
        @NotBlank
        String id;

        /** Birth date of the child or grandchild; fills age in the death year when age is omitted. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate birthDate;

        /** Age reached at the end of the year of death (filled from birthDate when omitted). */
        // Filled from birthDate before validation, so @NotNull reports one with neither.
        @SuppressWarnings("MultipleNullnessAnnotations")
        @NotNull(message = "must not be null without a birthDate")
        @Min(0)
        @Max(125)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Integer age;

        /**
         * Whether the child or grandchild was financially dependent on the deceased by reason of mental or physical
         * infirmity immediately before death (s. 146(1.1), 146.3(6.11)(b), 60(l)(v)(B)). Defaults to false.
         */
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "146(1.1)", name = "Restriction — financially dependent")
        boolean infirm = false;

        /**
         * Their net income (T1 line 23600) for the taxation year preceding the year of death, tested against the s.
         * 146(1.1) threshold when financiallyDependent is omitted. Defaults to 0.
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T1, line = "23600", name = "Net income", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "146(1.1)", name = "Restriction — financially dependent")
        Money previousYearIncome = Money.ZERO;

        /**
         * Whether the child or grandchild was financially dependent on the deceased immediately before death (s.
         * 146(1.1)): when omitted, assumed dependent if and only if previousYearIncome did not exceed A + B; set true
         * to establish dependency despite higher income ("unless the contrary is established"), or false when not
         * financially dependent despite lower income.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "146(1.1)", name = "Restriction — financially dependent")
        Boolean financiallyDependent;

        public Optional<LocalDate> findBirthDate() {
            return Optional.ofNullable(birthDate);
        }

        public Optional<Integer> findAge() {
            return Optional.ofNullable(age);
        }

        @JsonIgnore
        public int getAge() {
            return findAge().orElseThrow(() -> new IllegalStateException("Child or grandchild " + id + " has no age"));
        }

        public ChildOrGrandchild withAgeIn(Year year) {
            return age != null || birthDate == null ? this : withAge(year.getValue() - birthDate.getYear());
        }

        /** Age reached in {@code year}, from {@code age} if given, else {@code birthDate}. */
        @SuppressWarnings("OptionalOfNullableMisuse")
        public Optional<Integer> ageIn(Year year) {
            return findAge().or(() -> findBirthDate().map(b -> year.getValue() - b.getYear()));
        }

        public Optional<Boolean> findFinanciallyDependent() {
            return Optional.ofNullable(financiallyDependent);
        }

        /** Whether dependent immediately before death given the s. 146(1.1) threshold for the preceding year. */
        public boolean financiallyDependentAgainst(Money threshold) {
            return findFinanciallyDependent().orElseGet(() -> !previousYearIncome.isGreaterThan(threshold));
        }
    }

    /**
     * A prescribed class of the deceased's depreciable property, a rental's (T776 Area A) or a business's (T2125 Area
     * A): its undepreciated capital cost before the year's dispositions. No capital cost allowance is claimed for the
     * year of death, as no property of the class is left at its end (s. 20(16)(d), or a recapture). Property of one
     * Schedule II class can be in several prescribed classes: each business's and the rental's apart (Reg. 1101(1)),
     * and each rental building costing $50,000 or more a class of its own (Reg. 1101(1ac)); a separate class elected
     * (Reg. 1101(5b.1), (5p), (5s)) isn't covered.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class DepreciableClass {

        /** Names the class for its properties' classId; each class's its own. */
        @NotBlank
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "1101(1)", name = "Businesses and properties")
        String id;

        /**
         * What its property earns income from: the rental (T776, line 12600) or a business (T2125, line 13500, 13700 or
         * 13900 as the business is a profession or earns commissions). Defaults to RENTAL.
         */
        @NotNull
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "1101(1)", name = "Businesses and properties")
        IncomeFrom incomeFrom = IncomeFrom.RENTAL;

        /** A business's: the one T2125 it is on, so each business's classes are apart (Reg. 1101(1)). */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @FormLine(form = Form.T2125, line = "Part 1", name = "Business name")
        String businessName;

        /** Schedule II's class; Class 10.1, 14.1 and 54 aren't covered (s. 13(2), 20(16.1)(a); s. 70(5.1); s. 13(7)(i)). */
        @NotBlank
        String classNumber;

        @NotNull
        @PositiveOrZero
        @FormLine(
                form = Form.T776,
                line = "Area A column 2",
                name = "Undepreciated capital cost at the start of the year",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T2125,
                line = "Area A column 2",
                name = "Undepreciated capital cost at the start of the year",
                precision = Precision.CENTS)
        Money undepreciatedCapitalCost;

        /** Defaults to 0. */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(
                form = Form.T776,
                line = "Area A column 3",
                name = "Cost of additions in the year",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T2125,
                line = "Area A column 3",
                name = "Cost of additions in the year",
                precision = Precision.CENTS)
        Money additions = Money.ZERO;

        public Optional<String> findBusinessName() {
            return Optional.ofNullable(businessName);
        }
    }

    /** Where a class's recapture or terminal loss goes: the statement it's on, and that statement's T1 line. */
    enum IncomeFrom {
        /** Property (Reg. 1101(1)): T776, line 12600. */
        RENTAL,
        /** T2125, line 13500. */
        BUSINESS,
        /** T2125, line 13700. */
        PROFESSION,
        /** T2125, line 13900. */
        COMMISSION
    }

    /** One thing the deceased held at death, alone or with others. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Property {

        @NotBlank
        String id;

        @NotNull
        Type type;

        /** Its whole value immediately before the death. */
        @NotNull
        @PositiveOrZero
        @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
        Money fairMarketValue;

        /**
         * Its whole adjusted cost base; capital property and a residence only (depreciable property's is its capital
         * cost, s. 54 "adjusted cost base" (a)). Defaults to 0.
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(
                form = Form.T1_SCHEDULE_3,
                line = "Part 3 column 3",
                name = "Adjusted cost base",
                precision = Precision.CENTS)
        Money adjustedCostBase = Money.ZERO;

        /** The deceased's interest in it, held jointly or in common with others; 1 for an RRSP, RRIF or TFSA. */
        @NotNull
        @DecimalMin(value = "0", inclusive = false)
        @DecimalMax("1")
        @Builder.Default
        @Given
        @JsonSerialize(using = Rate.Exact.class)
        Rate deceasedShare = Rate.ONE;

        /** Who it goes to as a consequence of the death. Defaults to the estate. */
        @NotNull
        @Builder.Default
        PassesTo passesTo = PassesTo.ESTATE;

        /**
         * Shown, within 36 months of the death, to have vested indefeasibly in the spouse or the trust (s. 70(6)); a
         * rollover needs it. Defaults to true.
         */
        @Builder.Default
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "70(6)",
                name = "Where transfer or distribution to spouse or spouse trust")
        boolean vestedIndefeasibly = true;

        /**
         * The legal representative's election, in the final return, to have s. 70(5) apply to it instead of the
         * rollover. Defaults to false.
         */
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "70(6.2)", name = "Election")
        boolean subsection70_5Elected = false;

        /**
         * A residence's: the taxation years ending after its acquisition date (the later of December 31, 1971 and the
         * day the deceased last acquired it) in which the deceased owned it (s. 40(2)(b), C), the year of death among
         * them.
         */
        @JsonProperty
        @Positive
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "40(2)(b)", name = "Principal residence")
        Integer yearsOwned;

        /**
         * A residence's: the calendar years designated as the deceased's principal residence, while resident in Canada,
         * as the legal representative designates them on Form T1255 (T1 Schedule 3, Part 2; s. 54 "principal residence" (c), 40(2)(b)'s B before its one); each
         * among the years owned, the last yearsOwned to the year of death, and on no other residence. Empty:
         * none designated, so never a principal residence and its whole gain taxed; left out is the same (docs/api.md: a
         * field left out is none, so the request reads back as the calculator-requests response writes it).
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "40(2)(b)", name = "Principal residence")
        List<@NotNull Year> designatedYears;

        /**
         * A residence's: resident in Canada in the year of its acquisition date (s. 40(2)(b)(B)(i)). Left out: true.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "40(2)(b)", name = "Principal residence")
        Boolean residentInCanadaInAcquisitionYear;

        /**
         * An RRSP's or a RRIF's paid to the spouse: where the spouse transfers it, directly, as s. 60(l) allows: their
         * own RRSP (line 20800), which needs them at or under the RRSP age limit at the end of the year (s.
         * 146(2)(b.4)), or a RRIF or annuity (line 23200); or for an FHSA, their FHSA, RRSP (under the age limit) or
         * RRIF (s. 146.6(7)). Empty: not transferred.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "60(l)", name = "Transfer of refund of premiums under RRSP")
        SpouseTransfer spouseTransfersTo;

        /** When passesTo is CHILD_OR_GRANDCHILD: the id of the recipient in childrenOrGrandchildren. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        String childOrGrandchildId;

        /**
         * An RRSP's or a RRIF's paid to a financially dependent child or grandchild: where they transfer it under s.
         * 60(l). A non-infirm child or grandchild under 18 may acquire only a term-to-18 annuity (s. 60(l)(v)(B.1)); an
         * infirm child or grandchild may transfer to their own RRSP (if at or under the RRSP age limit, s.
         * 146(2)(b.4)), RRIF, qualifying annuity (s. 60(l)(ii)(A)), or (if under 18) term-to-18 annuity. Empty: not
         * transferred.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "60(l)", name = "Transfer of refund of premiums under RRSP")
        ChildOrGrandchildTransfer childOrGrandchildTransfersTo;

        /**
         * Depreciable property's, and a residence's with incomeUseShare (its building's): the id of its class, among
         * depreciableClasses.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        String classId;

        /**
         * Depreciable property's: a building or an interest in one. A rental's is rental property (Reg. 1100(14)(a)):
         * one costing the deceased $50,000 or more is a class of its own (Reg. 1101(1ac)). Its land's gain can reduce
         * its terminal loss, a rental's or a business's (s. 13(21.1)). Defaults to false.
         */
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "1100(14)", name = "Rental property")
        @Statute(
                act = Act.INCOME_TAX_REGULATIONS,
                section = "1101(1ac)",
                name = "Rental property costing $50,000 or more")
        boolean building = false;

        /**
         * Depreciable property's: its whole capital cost to the deceased (s. 13(21) "undepreciated capital cost" A). A
         * residence's with incomeUseShare: its building's, part of its adjustedCostBase, the rest the land's.
         */
        @JsonProperty
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "13(21) \"undepreciated capital cost\"",
                name = "Undepreciated capital cost")
        Money capitalCost;

        /**
         * A residence's regularly used, since the deceased acquired it, in part to earn income (a rented part of the
         * home): that use's share of the whole use regularly made of it. Its building's share is depreciable property of
         * classId, at that share of the building's capital cost and value (s. 13(7)(c)), and its land's share capital
         * property; the rest is the residence (s. 45(1)(b)), at that share of its cost and value. Empty: none.
         */
        @JsonProperty
        @DecimalMin(value = "0", inclusive = false)
        @DecimalMax(value = "1", inclusive = false)
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "13(7)(c)",
                name = "Property used regularly for income and other purposes")
        @Statute(act = Act.INCOME_TAX_ACT, section = "45(1)(b)", name = "Property with more than one use")
        Rate incomeUseShare;

        /** A residence's with incomeUseShare: its building's whole value immediately before the death, the rest the land's. */
        @JsonProperty
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "45(1)(b)", name = "Property with more than one use")
        Money buildingFairMarketValue;

        /**
         * A building's: the land under it or needed for its use, a capital property among the properties, disposed of
         * at the death with it: a terminal loss on the building is reduced by the land's gain (s. 13(21.1)(a)). Empty:
         * no land the deceased held.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "13(21.1)(a)", name = "Disposition of building")
        String subjacentLandId;

        /**
         * A building's without subjacentLandId: the land under it or needed for its use was owned, at some time before
         * the death, by the deceased or a person not dealing at arm's length with them; a terminal loss on it is then
         * halved (s. 13(21.1)(b)). Defaults to false.
         */
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "13(21.1)(b)", name = "Disposition of building")
        boolean subjacentLandOwnedNotAtArmsLength = false;

        /**
         * A building's land's (or a partial-income principal residence's land's): the capital gains on dispositions of
         * the land (the deceased's interest in it, its whole where the deceased held it alone) in the three years
         * before the death by the deceased or a person not dealing at arm's length with them, to the deceased or
         * another such person (determined without s. 40(1)(a)(ii) and (iii)); they lower the land's cost amount in s.
         * 13(21.1)(a)(i)(B) (scaled by incomeUseShare for a partial-income residence). Defaults to 0.
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "13(21.1)(a)", name = "Disposition of building")
        Money capitalGainsWithinThreeYears = Money.ZERO;

        /** A RRIF's: the minimum amount under it for the year of death (s. 146.3(1), (6.11)'s B). Defaults to 0. */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.3(1)", name = "RRIF minimum amount")
        Money minimumAmount = Money.ZERO;

        /**
         * A RRIF's: what the deceased received out of it in the year before the death, included in their income (s.
         * 146.3(5), (6.11)'s C). Defaults to 0.
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.3(5)", name = "Benefits taxable")
        Money receivedInTheYear = Money.ZERO;

        public Optional<String> findClassId() {
            return Optional.ofNullable(classId);
        }

        @JsonIgnore
        public String getClassId() {
            return findClassId().orElseThrow(() -> new IllegalStateException("No class for " + id));
        }

        public Optional<Money> findCapitalCost() {
            return Optional.ofNullable(capitalCost);
        }

        @JsonIgnore
        public Money getCapitalCost() {
            return findCapitalCost().orElseThrow(() -> new IllegalStateException("No capital cost for " + id));
        }

        public Optional<Rate> findIncomeUseShare() {
            return Optional.ofNullable(incomeUseShare);
        }

        public Optional<Money> findBuildingFairMarketValue() {
            return Optional.ofNullable(buildingFairMarketValue);
        }

        public Optional<String> findSubjacentLandId() {
            return Optional.ofNullable(subjacentLandId);
        }

        public Optional<Integer> findYearsOwned() {
            return Optional.ofNullable(yearsOwned);
        }

        public Optional<List<Year>> findDesignatedYears() {
            return Optional.ofNullable(designatedYears);
        }

        public Optional<Boolean> findResidentInCanadaInAcquisitionYear() {
            return Optional.ofNullable(residentInCanadaInAcquisitionYear);
        }

        public Optional<SpouseTransfer> findSpouseTransfersTo() {
            return Optional.ofNullable(spouseTransfersTo);
        }

        public Optional<String> findChildOrGrandchildId() {
            return Optional.ofNullable(childOrGrandchildId);
        }

        public Optional<ChildOrGrandchildTransfer> findChildOrGrandchildTransfersTo() {
            return Optional.ofNullable(childOrGrandchildTransfersTo);
        }
    }

    enum Type {
        /**
         * Capital property other than depreciable property and personal-use property (s. 54 "capital property",
         * "personal-use property"), a residence among the latter.
         */
        CAPITAL_PROPERTY,
        /**
         * A housing unit the deceased owned and ordinarily inhabited, personal-use property (s. 54 "principal
         * residence", "personal-use property"); its years designated may be none.
         */
        PRINCIPAL_RESIDENCE,
        /** Depreciable property of a prescribed class, a rental's or a business's (s. 13(21) "depreciable property"). */
        DEPRECIABLE_PROPERTY,
        /** An unmatured RRSP under which the deceased was the annuitant. */
        RRSP,
        /** A RRIF under which the deceased was the annuitant. */
        RRIF,
        /** A TFSA the deceased held. */
        TFSA,
        /** An FHSA the deceased held (ITA s. 146.6(13), (14)). */
        FHSA;

        public boolean isCapitalProperty() {
            return this == CAPITAL_PROPERTY || this == PRINCIPAL_RESIDENCE || this == DEPRECIABLE_PROPERTY;
        }
    }

    enum SpouseTransfer {
        RRSP,
        RRIF,
        /** For a deceased's FHSA transferred directly to the surviving spouse's FHSA (s. 146.6(7)(b)(i)). */
        FHSA
    }

    enum ChildOrGrandchildTransfer {
        /** Qualifying annuity for a term not exceeding 18 years minus whole age (s. 60(l)(ii)(B)). */
        TERM_TO_18_ANNUITY,
        /** Life or 90-minus-age annuity for a financially dependent infirm child or grandchild (s. 60(l)(ii)(A)). */
        ANNUITY,
        /** Own RRSP for an infirm child or grandchild at or under the RRSP age limit (s. 60(l)(i), 146(2)(b.4)). */
        RRSP,
        /** Own RRIF for an infirm child or grandchild (s. 60(l)(iii)). */
        RRIF
    }
}
