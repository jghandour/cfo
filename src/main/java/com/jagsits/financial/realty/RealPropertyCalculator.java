package com.jagsits.financial.realty;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Engine;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * One owner's real property for a taxation year: rental income and expenses (Form T776, ITA ss. 18, 20(1)(c)), capital
 * cost allowance, recapture and terminal loss (ss. 13(1), 13(21.1), 20(1)(a), 20(16), Reg. 1100, 1101), change of use
 * (ss. 45(1) to (4), 13(7)(a) to (b)), capital gains (ss. 40(1), 46(1), 40(2)(g)(iii)), the principal residence
 * exemption (ss. 40(2)(b), 40(4), 54) with family-unit designation choice, and the flipped property rules (ss. 12(12)
 * to (14)).
 */
public interface RealPropertyCalculator extends Calculator {

    RealProperty calculate(RealPropertyRequest request);

    /** Whether a disposition date falls within the s. 12(13) flipped-property holding period (< 365 days, from 2023-01-01). */
    default boolean isFlippedHoldingPeriod(LocalDate acquisitionDate, LocalDate dispositionDate) {
        return false;
    }

    enum OwnerType {
        INDIVIDUAL,
        CORPORATION
    }

    enum PropertyType {
        /** A housing unit (s. 54 "principal residence", s. 12(13)(a)(i)). */
        HOUSING_UNIT,
        /** Vacant or investment land. */
        LAND,
        /** A non-housing building. */
        OTHER_BUILDING
    }

    enum DispositionKind {
        SALE,
        CHANGE_OF_USE,
        DEATH
    }

    /**
     * Life events exempting a housing unit held less than 365 consecutive days from flipped-property treatment (ITA
     * s. 12(13)(b)(i) to (ix)).
     */
    enum FlippedPropertyEvent {
        DEATH,
        HOUSEHOLD_ADDITION,
        MARRIAGE_BREAKDOWN,
        THREAT_TO_PERSONAL_SAFETY,
        SERIOUS_ILLNESS_OR_DISABILITY,
        ELIGIBLE_RELOCATION,
        INVOLUNTARY_TERMINATION,
        INSOLVENCY,
        DESTRUCTION_OR_EXPROPRIATION
    }

    /** T1 Schedule 3 line 17900 principal residence designation box. */
    enum DesignationBox {
        /** Box 1: designated for all years owned, or all years owned except one. */
        ALL_OR_ALL_BUT_ONE_YEAR,
        /** Box 2: designated for some but not all years owned. */
        SOME_YEARS,
        /** Box 3: more than one property designated in the year. */
        MULTIPLE_PROPERTIES
    }

    @Builder(toBuilder = true)
    record RealProperty(
            Engine engine,
            Year year,
            OwnerType ownerType,
            List<PropertyDisposition> dispositions,

            // Individual T1 Schedule 3 Part 3 total proceeds; corporate callers read per-disposition T2 Schedule 6
            // Part 2 lines 220-250.
            @FormLine(
                    form = Form.T1_SCHEDULE_3,
                    line = "13599",
                    name = "Total proceeds of disposition",
                    precision = Precision.CENTS)
            Money realEstateProceeds,

            // Individual T1 Schedule 3 Part 3 total gain/loss; corporate callers read per-disposition T2 Schedule 6
            // Part 2 lines 220-250.
            @FormLine(
                    form = Form.T1_SCHEDULE_3,
                    line = "13800",
                    name = "Total gain or loss on real estate",
                    precision = Precision.CENTS)
            Money realEstateGain,

            @FormLine(
                    form = Form.T1_SCHEDULE_3,
                    line = "15800",
                    name = "Total gain on personal-use property",
                    precision = Precision.CENTS)
            Money personalUseGain,

            @Nullable @FormLine(form = Form.T1_SCHEDULE_3, line = "17900", name = "Principal residence designation")
            DesignationBox designationBox,

            @Statute(act = Act.INCOME_TAX_ACT, section = "12(12)", name = "Flipped property — deemed business")
            Money flippedPropertyBusinessIncome,

            @Nullable T776Summary t776,

            @Nullable @Statute(act = Act.INCOME_TAX_ACT, section = "9(1)", name = "Income")
            Money corporateRentalIncome,

            List<DepreciableClassResult> classes,
            List<ChangeOfUseResult> changeOfUseResults,
            List<ElectionMade> elections,
            List<Warning> warnings)
            implements Warned<RealProperty> {

        public RealProperty {
            requireNonNull(engine);
            requireNonNull(year);
            requireNonNull(ownerType);
            dispositions = List.copyOf(dispositions);
            requireNonNull(realEstateProceeds);
            requireNonNull(realEstateGain);
            requireNonNull(personalUseGain);
            requireNonNull(flippedPropertyBusinessIncome);
            classes = List.copyOf(classes);
            changeOfUseResults = List.copyOf(changeOfUseResults);
            elections = List.copyOf(elections);
            warnings = List.copyOf(warnings);
        }

        @Override
        public RealProperty withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static RealPropertyBuilder builder() {
            return new RealPropertyBuilder()
                    .flippedPropertyBusinessIncome(Money.ZERO)
                    .classes(List.of())
                    .changeOfUseResults(List.of())
                    .elections(List.of())
                    .warnings(List.of());
        }
    }

    /** Individual statement of real estate rentals summary (Form T776, T1 lines 12599 and 12600). */
    @Builder(toBuilder = true)
    record T776Summary(
            List<RentalSummary> rentals,

            @FormLine(form = Form.T1, line = "12599", name = "Gross rental income", precision = Precision.CENTS)
            Money grossRentalIncome,

            @FormLine(
                    form = Form.T776,
                    line = "9369",
                    name = "Net income (loss) before adjustments",
                    precision = Precision.CENTS)
            Money netBeforeAdjustments,

            @FormLine(form = Form.T776, line = "2", name = "Co-owner share of net income", precision = Precision.CENTS)
            Money coOwnerNetIncome,

            @FormLine(
                    form = Form.T776,
                    line = "9945",
                    name = "Other expenses of the co-owner",
                    precision = Precision.CENTS)
            Money coOwnerOtherExpenses,

            @FormLine(
                    form = Form.T776,
                    line = "9947",
                    name = "Recaptured capital cost allowance",
                    precision = Precision.CENTS)
            Money recapturedCapitalCostAllowance,

            @FormLine(form = Form.T776, line = "9948", name = "Terminal loss", precision = Precision.CENTS)
            Money terminalLoss,

            @FormLine(
                    form = Form.T776,
                    line = "9936",
                    name = "Total CCA claim for the year",
                    precision = Precision.CENTS)
            Money capitalCostAllowance,

            @FormLine(form = Form.T1, line = "12600", name = "Net rental income", precision = Precision.CENTS)
            @FormLine(form = Form.T776, line = "9946", name = "Your net income (loss)", precision = Precision.CENTS)
            Money netRentalIncome) {

        public T776Summary {
            rentals = List.copyOf(rentals);
            requireNonNull(grossRentalIncome);
            requireNonNull(netBeforeAdjustments);
            requireNonNull(coOwnerNetIncome);
            requireNonNull(coOwnerOtherExpenses);
            requireNonNull(recapturedCapitalCostAllowance);
            requireNonNull(terminalLoss);
            requireNonNull(capitalCostAllowance);
            requireNonNull(netRentalIncome);
        }
    }

    /** Per-property T776 Part 3 and Part 4 figures before recapture, terminal loss, and CCA. */
    @Builder(toBuilder = true)
    record RentalSummary(
            String propertyId,

            @FormLine(form = Form.T776, line = "8299", name = "Total gross rental income", precision = Precision.CENTS)
            Money grossRentalIncome,

            @FormLine(form = Form.T776, line = "A", name = "Total expenses", precision = Precision.CENTS)
            Money totalExpenses,

            @FormLine(form = Form.T776, line = "9949", name = "Total for personal portion", precision = Precision.CENTS)
            Money personalPortion,

            @FormLine(form = Form.T776, line = "1", name = "Deductible expenses", precision = Precision.CENTS)
            Money deductibleExpenses,

            @FormLine(
                    form = Form.T776,
                    line = "9369",
                    name = "Net income (loss) before adjustments",
                    precision = Precision.CENTS)
            Money netBeforeAdjustments,

            @FormLine(form = Form.T776, line = "2", name = "Co-owner share of net income", precision = Precision.CENTS)
            Money coOwnerNetIncome,

            @FormLine(
                    form = Form.T776,
                    line = "9945",
                    name = "Other expenses of the co-owner",
                    precision = Precision.CENTS)
            Money coOwnerOtherExpenses) {

        public RentalSummary {
            requireNonNull(propertyId);
            requireNonNull(grossRentalIncome);
            requireNonNull(totalExpenses);
            requireNonNull(personalPortion);
            requireNonNull(deductibleExpenses);
            requireNonNull(netBeforeAdjustments);
            requireNonNull(coOwnerNetIncome);
            requireNonNull(coOwnerOtherExpenses);
        }
    }

    /** T776 Area A / T2 Schedule 8 result for one depreciable building class. */
    @Builder(toBuilder = true)
    record DepreciableClassResult(
            String classId,

            @FormLine(form = Form.T2_SCHEDULE_8, line = "200", name = "Class number")
            int classNumber,

            @FormLine(
                    form = Form.T2_SCHEDULE_8,
                    line = "201",
                    name = "Undepreciated capital cost (UCC) at the beginning of the year",
                    precision = Precision.CENTS)
            @FormLine(
                    form = Form.T776,
                    line = "Area A column 2",
                    name = "Undepreciated capital cost at the start of the year",
                    precision = Precision.CENTS)
            Money openingUndepreciatedCapitalCost,

            @FormLine(
                    form = Form.T2_SCHEDULE_8,
                    line = "203",
                    name = "Cost of acquisitions during the year",
                    precision = Precision.CENTS)
            @FormLine(
                    form = Form.T776,
                    line = "Area A column 3",
                    name = "Cost of additions in the year",
                    precision = Precision.CENTS)
            Money additions,

            @FormLine(
                    form = Form.T2_SCHEDULE_8,
                    line = "207",
                    name = "Proceeds of disposition",
                    precision = Precision.CENTS)
            @FormLine(
                    form = Form.T776,
                    line = "Area A column 5",
                    name = "Proceeds of dispositions in the year",
                    precision = Precision.CENTS)
            Money proceedsOfDispositions,

            @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "1100(2)", name = "First-year CCA adjustment")
            Money uccAdjustment,

            @FormLine(
                    form = Form.T776,
                    line = "Area A column 19",
                    name = "Base amount for CCA",
                    precision = Precision.CENTS)
            Money baseForCca,

            @FormLine(
                    form = Form.T776,
                    line = "Area A column 21",
                    name = "Available CCA for the year",
                    precision = Precision.CENTS)
            Money maximumCapitalCostAllowance,

            @FormLine(form = Form.T2_SCHEDULE_8, line = "217", name = "CCA", precision = Precision.CENTS)
            @FormLine(
                    form = Form.T776,
                    line = "Area A column 23",
                    name = "CCA claim for the year",
                    precision = Precision.CENTS)
            Money capitalCostAllowanceClaimed,

            @FormLine(form = Form.T2_SCHEDULE_8, line = "213", name = "Recapture of CCA", precision = Precision.CENTS)
            @FormLine(
                    form = Form.T776,
                    line = "9947",
                    name = "Recaptured capital cost allowance",
                    precision = Precision.CENTS)
            Money recapturedCapitalCostAllowance,

            @FormLine(form = Form.T2_SCHEDULE_8, line = "215", name = "Terminal loss", precision = Precision.CENTS)
            @FormLine(form = Form.T776, line = "9948", name = "Terminal loss", precision = Precision.CENTS)
            Money terminalLoss,

            @FormLine(
                    form = Form.T2_SCHEDULE_8,
                    line = "220",
                    name = "UCC at the end of the year",
                    precision = Precision.CENTS)
            @FormLine(
                    form = Form.T776,
                    line = "Area A column 24",
                    name = "UCC at the end of the year",
                    precision = Precision.CENTS)
            Money closingUndepreciatedCapitalCost) {

        public DepreciableClassResult {
            requireNonNull(classId);
            requireNonNull(openingUndepreciatedCapitalCost);
            requireNonNull(additions);
            requireNonNull(proceedsOfDispositions);
            requireNonNull(uccAdjustment);
            requireNonNull(baseForCca);
            requireNonNull(maximumCapitalCostAllowance);
            requireNonNull(capitalCostAllowanceClaimed);
            requireNonNull(recapturedCapitalCostAllowance);
            requireNonNull(terminalLoss);
            requireNonNull(closingUndepreciatedCapitalCost);
        }
    }

    /** Change-of-use outcome under ITA ss. 45(1) to (4) and 13(7)(a) to (b). */
    @Builder(toBuilder = true)
    record ChangeOfUseResult(
            String propertyId,
            boolean toIncome,
            boolean elected,

            @Nullable @Statute(act = Act.INCOME_TAX_ACT, section = "45(1)(a)", name = "Change in use")
            Money deemedProceeds,

            @Nullable @Statute(act = Act.INCOME_TAX_ACT, section = "45(1)(a)", name = "Change in use")
            Money newAdjustedCostBase,

            @Nullable @Statute(act = Act.INCOME_TAX_ACT, section = "13(7)(b)", name = "Deemed capital cost")
            Money newBuildingCapitalCost,

            @Nullable PropertyDisposition deemedDisposition) {

        public ChangeOfUseResult {
            requireNonNull(propertyId);
        }
    }

    @Builder(toBuilder = true)
    record PropertyDisposition(
            String propertyId,
            PropertyType type,
            boolean personalUse,

            @FormLine(
                    form = Form.T2_SCHEDULE_6,
                    line = "220",
                    name = "Proceeds of disposition",
                    precision = Precision.CENTS)
            @FormLine(
                    form = Form.T1_SCHEDULE_3,
                    line = "Part 3 column 2",
                    name = "Proceeds of disposition",
                    precision = Precision.CENTS)
            Money proceedsOfDisposition,

            @FormLine(form = Form.T2_SCHEDULE_6, line = "230", name = "Adjusted cost base", precision = Precision.CENTS)
            @FormLine(
                    form = Form.T1_SCHEDULE_3,
                    line = "Part 3 column 3",
                    name = "Adjusted cost base",
                    precision = Precision.CENTS)
            Money adjustedCostBase,

            @FormLine(
                    form = Form.T2_SCHEDULE_6,
                    line = "240",
                    name = "Outlays and expenses from disposition",
                    precision = Precision.CENTS)
            @FormLine(
                    form = Form.T1_SCHEDULE_3,
                    line = "Part 3 column 4",
                    name = "Outlays and expenses",
                    precision = Precision.CENTS)
            Money outlaysAndExpenses,

            @FormLine(form = Form.T2_SCHEDULE_6, line = "250", name = "Gain (or loss)", precision = Precision.CENTS)
            @FormLine(
                    form = Form.T1_SCHEDULE_3,
                    line = "Part 3 column 5",
                    name = "Gain or loss",
                    precision = Precision.CENTS)
            Money capitalGain,

            @Statute(act = Act.INCOME_TAX_ACT, section = "12(13)", name = "Definition of flipped property")
            boolean flippedProperty,

            @Statute(act = Act.INCOME_TAX_ACT, section = "12(12)", name = "Flipped property — deemed business")
            Money businessIncome,

            @Nullable PrincipalResidenceExemption principalResidenceExemption,

            @Nullable @Statute(act = Act.INCOME_TAX_ACT, section = "13(21.1)", name = "Disposition of building")
            Money buildingProceeds,

            @Statute(act = Act.INCOME_TAX_ACT, section = "13(21.1)", name = "Disposition of building")
            Money landReallocated) {

        public PropertyDisposition {
            requireNonNull(propertyId);
            requireNonNull(type);
            requireNonNull(proceedsOfDisposition);
            requireNonNull(adjustedCostBase);
            requireNonNull(outlaysAndExpenses);
            requireNonNull(capitalGain);
            requireNonNull(businessIncome);
            requireNonNull(landReallocated);
        }

        public static PropertyDispositionBuilder builder() {
            return new PropertyDispositionBuilder().businessIncome(Money.ZERO).landReallocated(Money.ZERO);
        }
    }

    /** Principal residence exemption calculation under ITA s. 40(2)(b) (Form T2091(IND) / T1255). */
    @Builder(toBuilder = true)
    record PrincipalResidenceExemption(
            @Statute(act = Act.INCOME_TAX_ACT, section = "40(2)(b)", name = "Principal residence")
            Money gainBeforeExemption,

            int yearsOwned,
            List<Integer> yearsDesignated,
            int numerator,

            @Statute(act = Act.INCOME_TAX_ACT, section = "40(2)(b)", name = "Principal residence")
            Money exemption) {

        public PrincipalResidenceExemption {
            requireNonNull(gainBeforeExemption);
            yearsDesignated = List.copyOf(yearsDesignated);
            requireNonNull(exemption);
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @ValidRealProperty
    class RealPropertyRequest {

        @NotNull
        Year year;

        @NotNull
        @Valid
        Owner owner;

        /**
         * Number of days in a short taxation year (Reg. 1100(3), e.g. a corporation's first or closing year). Left out
         * (null) for a full 12-month taxation year.
         */
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "1100(3)", name = "Short taxation year")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Integer taxationYearDays;

        @NotNull
        @Builder.Default
        List<@Valid Property> properties = List.of();

        /** Depreciable building classes (T776 Area A / T2 Schedule 8, Reg. 1101(1ac)). */
        @NotNull
        @Builder.Default
        List<@Valid DepreciableClass> depreciableClasses = List.of();

        /**
         * Taxation years already designated to other properties by the taxpayer or their spouse (ITA s. 54 "principal
         * residence" (c)(ii)(B)).
         */
        @NotNull
        @Builder.Default
        Set<Integer> familyUnitYearsDesignated = Set.of();

        /**
         * Other eligible residences of the spousal pair for the electing calculator's family-unit designation choice.
         * Refused by the pure calculator.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        List<@Valid ResidenceCandidate> familyUnit;

        @NotNull
        @Valid
        @Builder.Default
        RealPropertyPolicy policy = RealPropertyPolicy.DEFAULT;

        public Optional<Integer> findTaxationYearDays() {
            return Optional.ofNullable(taxationYearDays);
        }

        public Optional<List<ResidenceCandidate>> findFamilyUnit() {
            return Optional.ofNullable(familyUnit);
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Owner {

        @NotNull
        OwnerType type;

        /** Years during which the owner was not resident in Canada (ITA s. 40(2)(b) B). */
        @NotNull
        @Builder.Default
        Set<Year> nonResidentYears = Set.of();

        /**
         * Whether a corporate owner's principal business throughout the year was leasing, rental, development, or sale
         * of real property owned by it (Reg. 1100(12)(a)), lifting the Reg. 1100(11) rental loss cap on CCA.
         */
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "1100(12)", name = "Principal business exception")
        boolean principalBusinessRealProperty;

        public boolean residentIn(int year) {
            return !nonResidentYears.contains(Year.of(year));
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Property {

        @NotBlank
        String id;

        @NotNull
        PropertyType type;

        /** Personal-use property (ITA ss. 46(1), 40(2)(g)(iii)): $1,000 floor, losses nil, Schedule 3 line 15800. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "46(1)", name = "Personal-use property")
        boolean personalUse;

        @NotNull
        LocalDate acquisitionDate;

        @NotNull
        @PositiveOrZero
        @FormLine(form = Form.T2_SCHEDULE_6, line = "230", name = "Adjusted cost base", precision = Precision.CENTS)
        @FormLine(
                form = Form.T1_SCHEDULE_3,
                line = "Part 3 column 3",
                name = "Adjusted cost base",
                precision = Precision.CENTS)
        Money adjustedCostBase;

        /** Whether the housing unit was ordinarily inhabited while owned by this owner (ITA s. 54(a)). */
        @Builder.Default
        boolean ordinarilyInhabited = true;

        /** Whether the property is located in Canada (ITA s. 12(13)(a)(i)); default true. */
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "12(13)", name = "Definition of flipped property")
        boolean locatedInCanada = true;

        /**
         * Share of the property used to earn rental income (0 to 1, ITA s. 45(1)(b)). Left out (null): 0 for
         * personal-use property, 1 otherwise.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "45(1)(b)", name = "Property with more than one use")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Rate incomeUseShare;

        /** Depreciable building details (capital cost, CCA class, and subjacent land for s. 13(21.1)). */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        Building building;

        /** Rental income and expenses for the year (Form T776 Part 3 and Part 4). */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        Rental rental;

        /** Whole change of use during the year (ITA ss. 45(1) to (4), 13(7)(a) to (b)). */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        ChangeOfUse changeOfUse;

        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        Disposition disposition;

        /**
         * Taxation years designated as the owner's principal residence (T2091(IND) / T1255). Left out (null): chosen by
         * the request's principalResidenceDesignation policy. Empty list: no years designated.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        List<Integer> yearsDesignated;

        /** Prior spousal ownership carried over after a s. 70(6) rollover (ITA s. 40(4)). */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "40(4)",
                name = "Disposal of principal residence to spouse or trust for spouse")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        RolledOverFrom rolledOverFrom;

        public Optional<Rate> findIncomeUseShare() {
            return Optional.ofNullable(incomeUseShare);
        }

        public Rate effectiveIncomeUseShare() {
            return incomeUseShare != null ? incomeUseShare : (personalUse ? Rate.ZERO : Rate.ONE);
        }

        public Optional<Building> findBuilding() {
            return Optional.ofNullable(building);
        }

        public Optional<Rental> findRental() {
            return Optional.ofNullable(rental);
        }

        public Optional<ChangeOfUse> findChangeOfUse() {
            return Optional.ofNullable(changeOfUse);
        }

        public Optional<Disposition> findDisposition() {
            return Optional.ofNullable(disposition);
        }

        public Optional<List<Integer>> findYearsDesignated() {
            return Optional.ofNullable(yearsDesignated);
        }

        public Optional<RolledOverFrom> findRolledOverFrom() {
            return Optional.ofNullable(rolledOverFrom);
        }
    }

    /** Depreciable building attached to a property (Reg. 1101(1ac), ITA s. 13(21.1)). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Building {

        @NotNull
        @PositiveOrZero
        @Statute(act = Act.INCOME_TAX_ACT, section = "13(21)", name = "Capital cost")
        Money capitalCost;

        /** Identifier of the depreciable class in depreciableClasses; null for a non-depreciable home. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        String classId;

        /** Identifier of the subjacent LAND property in properties, for s. 13(21.1)(a) reallocation at a loss. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        String subjacentLandId;

        public Optional<String> findClassId() {
            return Optional.ofNullable(classId);
        }

        public Optional<String> findSubjacentLandId() {
            return Optional.ofNullable(subjacentLandId);
        }
    }

    /** Rental income and expenses for one property (Form T776 Part 3 and Part 4). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Rental {

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T776, line = "8141", name = "Gross rents", precision = Precision.CENTS)
        Money grossRents = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T776, line = "8230", name = "Other income", precision = Precision.CENTS)
        Money otherIncome = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T776, line = "8521", name = "Advertising", precision = Precision.CENTS)
        Money advertising = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T776, line = "8690", name = "Insurance", precision = Precision.CENTS)
        Money insurance = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T776, line = "8710", name = "Interest and bank charges", precision = Precision.CENTS)
        Money interestAndBankCharges = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T776, line = "8810", name = "Office expenses", precision = Precision.CENTS)
        Money officeExpenses = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T776, line = "8860", name = "Professional fees", precision = Precision.CENTS)
        Money professionalFees = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(
                form = Form.T776,
                line = "8871",
                name = "Management and administration fees",
                precision = Precision.CENTS)
        Money managementAndAdministrationFees = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T776, line = "8960", name = "Repairs and maintenance", precision = Precision.CENTS)
        Money repairsAndMaintenance = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T776, line = "9060", name = "Salaries, wages, and benefits", precision = Precision.CENTS)
        Money salaries = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T776, line = "9180", name = "Property taxes", precision = Precision.CENTS)
        Money propertyTaxes = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T776, line = "9200", name = "Travel", precision = Precision.CENTS)
        Money travel = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T776, line = "9220", name = "Utilities", precision = Precision.CENTS)
        Money utilities = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T776, line = "9281", name = "Motor vehicle expenses", precision = Precision.CENTS)
        Money motorVehicleExpenses = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T776, line = "9270", name = "Other expenses", precision = Precision.CENTS)
        Money otherExpenses = Money.ZERO;

        /** Personal portion of total expenses (T776 line 9949). Left out (null): worked from incomeUseShare. */
        @FormLine(form = Form.T776, line = "9949", name = "Total for personal portion", precision = Precision.CENTS)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @PositiveOrZero
        @Nullable
        Money personalPortion;

        /** Co-owner's share of net income (default 1.0 for sole ownership). */
        @NotNull
        @Builder.Default
        @FormLine(form = Form.T776, line = "Part 2", name = "Percentage of ownership")
        Rate coOwnerShare = Rate.ONE;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T776, line = "9945", name = "Other expenses of the co-owner", precision = Precision.CENTS)
        Money coOwnerOtherExpenses = Money.ZERO;

        public Optional<Money> findPersonalPortion() {
            return Optional.ofNullable(personalPortion);
        }

        Money totalExpenses() {
            return advertising
                    .plus(insurance)
                    .plus(interestAndBankCharges)
                    .plus(officeExpenses)
                    .plus(professionalFees)
                    .plus(managementAndAdministrationFees)
                    .plus(repairsAndMaintenance)
                    .plus(salaries)
                    .plus(propertyTaxes)
                    .plus(travel)
                    .plus(utilities)
                    .plus(motorVehicleExpenses)
                    .plus(otherExpenses);
        }
    }

    /** Whole change of use of a property during the taxation year (ITA ss. 45(1) to (4), 13(7)(a) to (b)). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class ChangeOfUse {

        @NotNull
        LocalDate date;

        /** True when personal property begins earning income (s. 45(1)(a)(i)); false for rental to personal ((ii)). */
        boolean toIncome;

        @NotNull
        @PositiveOrZero
        @Statute(act = Act.INCOME_TAX_ACT, section = "45(1)(a)", name = "Change in use")
        Money fairMarketValue;

        /** Fair market value of the building portion for s. 13(7)(a) or (b); left out, fairMarketValue is used. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "13(7)", name = "Change in use of depreciable property")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @PositiveOrZero
        @Nullable
        Money buildingFairMarketValue;

        /**
         * Whether to make the s. 45(2) (toIncome) or s. 45(3) (!toIncome) election. Left out (null): chosen by
         * policy.changeOfUse.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "45(2)", name = "Election where change of use")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Boolean election;

        /** Whether any CCA was allowed for a year ending after 1984 (ITA s. 45(4), bars s. 45(3) election). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "45(4)", name = "Where election cannot be made")
        boolean capitalCostAllowanceAllowedAfter1984;

        public Optional<Money> findBuildingFairMarketValue() {
            return Optional.ofNullable(buildingFairMarketValue);
        }

        public Optional<Boolean> findElection() {
            return Optional.ofNullable(election);
        }
    }

    /** Depreciable building class for CCA (T776 Area A / T2 Schedule 8, Reg. 1100, 1101(1ac)). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class DepreciableClass {

        @NotBlank
        String id;

        /** Schedule II building class number: 1 (4%), 3 (5%), or 6 (10%). */
        int classNumber;

        @NotNull
        @PositiveOrZero
        @FormLine(
                form = Form.T776,
                line = "Area A column 2",
                name = "Undepreciated capital cost at the start of the year",
                precision = Precision.CENTS)
        Money undepreciatedCapitalCost;

        @NotNull
        @Builder.Default
        List<@Valid ClassAddition> additions = List.of();

        /**
         * Whether at least one property remains in the class at year-end (for s. 20(16) terminal loss). Left out
         * (null): inferred as true unless every property referencing this class is disposed of and there are no
         * additions.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Boolean hasPropertyAtYearEnd;

        /**
         * CCA claimed for the class (T776 Area A column 23). Left out (null): chosen by policy.capitalCostAllowance.
         */
        @FormLine(
                form = Form.T776,
                line = "Area A column 23",
                name = "CCA claim for the year",
                precision = Precision.CENTS)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @PositiveOrZero
        @Nullable
        Money capitalCostAllowanceClaimed;

        public Optional<Boolean> findHasPropertyAtYearEnd() {
            return Optional.ofNullable(hasPropertyAtYearEnd);
        }

        public Optional<Money> findCapitalCostAllowanceClaimed() {
            return Optional.ofNullable(capitalCostAllowanceClaimed);
        }
    }

    /** Current-year addition to a depreciable class (T776 Area A column 3, Reg. 1100(2), 1104(4.01)). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class ClassAddition {

        @NotNull
        @PositiveOrZero
        @FormLine(
                form = Form.T776,
                line = "Area A column 3",
                name = "Cost of additions in the year",
                precision = Precision.CENTS)
        Money cost;

        @NotNull
        LocalDate availableForUse;

        /** Whether the addition qualifies as reaccelerated investment incentive property (Reg. 1104(4.01)). */
        @Statute(
                act = Act.INCOME_TAX_REGULATIONS,
                section = "1104(4.01)",
                name = "Reaccelerated investment incentive property")
        boolean reacceleratedInvestmentIncentiveProperty;
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Disposition {

        @NotNull
        LocalDate date;

        @NotNull
        @PositiveOrZero
        @FormLine(
                form = Form.T2_SCHEDULE_6,
                line = "220",
                name = "Proceeds of disposition",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T1_SCHEDULE_3,
                line = "Part 3 column 2",
                name = "Proceeds of disposition",
                precision = Precision.CENTS)
        Money proceedsOfDisposition;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(
                form = Form.T2_SCHEDULE_6,
                line = "240",
                name = "Outlays and expenses from disposition",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T1_SCHEDULE_3,
                line = "Part 3 column 4",
                name = "Outlays and expenses",
                precision = Precision.CENTS)
        Money outlaysAndExpenses = Money.ZERO;

        /** Building portion of proceeds for a depreciable building (ITA s. 68, s. 13(21.1)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "68", name = "Allocation of amounts in consideration for property")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @PositiveOrZero
        @Nullable
        Money buildingProceeds;

        @NotNull
        @Builder.Default
        DispositionKind kind = DispositionKind.SALE;

        @FormLine(
                form = Form.T1_SCHEDULE_3,
                line = "17906",
                name = "Disposition due to, or in anticipation of, a life event")
        @Statute(act = Act.INCOME_TAX_ACT, section = "12(13)", name = "Definition of flipped property")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        FlippedPropertyEvent flippedPropertyEvent;

        public Optional<Money> findBuildingProceeds() {
            return Optional.ofNullable(buildingProceeds);
        }

        public Optional<FlippedPropertyEvent> findFlippedPropertyEvent() {
            return Optional.ofNullable(flippedPropertyEvent);
        }
    }

    /** Spousal rollover history under ITA s. 40(4) after a s. 70(6) transfer. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class RolledOverFrom {

        @NotNull
        LocalDate acquisitionDate;

        /** Years deemed the survivor's principal residence under s. 40(4)(b)(i). */
        @NotNull
        @Builder.Default
        List<Year> deemedPrincipalResidenceYears = List.of();
    }

    /** Another eligible residence held by the spousal pair for family-unit designation allocation. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class ResidenceCandidate {

        @NotBlank
        String propertyId;

        @NotNull
        LocalDate acquisitionDate;

        @NotNull
        @PositiveOrZero
        @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
        Money projectedGain;

        @NotNull
        @Builder.Default
        List<Year> eligibleYears = List.of();
    }
}
