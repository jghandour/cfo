package com.jagsits.financial.planning.property;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Named;
import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Subdivision;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.planning.common.Elements;
import com.jagsits.financial.planning.common.Growing;
import com.jagsits.financial.planning.common.Growth;
import com.jagsits.financial.planning.common.PlanReference;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.realty.LandTransferTaxCalculator.ProvincialPurchase;
import com.jagsits.financial.realty.RealPropertyCalculator.FlippedPropertyEvent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.Map;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** Reported on its own: not part of netWorth or the combined value (it isn't spent in retirement). */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class Property implements Named<PropertyId>, Growing {

    @NotNull
    @NotBlank
    PropertyId id;

    String name;

    @NotNull
    @Builder.Default
    Type type = Type.HOME;

    /** One at most; its gain is exempt. */
    boolean principalResidence;

    /** Owner person id; required for household properties, omitted for corporate properties. */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @PlanReference(value = PlanReference.Kind.TAXPAYER, message = "must be a person id")
    @Nullable
    PersonId ownerId;

    public Optional<PersonId> findOwnerId() {
        return Optional.ofNullable(ownerId);
    }

    @JsonIgnore
    public PersonId getOwnerId() {
        return findOwnerId()
                .orElseThrow(() -> new IllegalStateException("Property " + id + " has no individual ownerId"));
    }

    @PlanReference(value = PlanReference.Kind.TAXPAYER, message = "must be a person id")
    @Nullable
    PersonId coOwnerId;

    @NotNull
    @PositiveOrZero
    @Given
    Money value;

    /** Empty: shelter costs for a principal residence, inflation otherwise (PropertyNormalizer). */
    @Valid
    @Getter(AccessLevel.NONE)
    @Nullable
    Growth growth;

    /** Plus improvements. Empty: its value at the start, so only later growth is taxed (PropertyNormalizer). */
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.INCOME_TAX_ACT, section = "54 \"adjusted cost base\"", name = "Adjusted cost base")
    Money adjustedCostBase;

    /** A joint one's at the last owner's death. */
    @NotNull
    @Builder.Default
    PassesBy passesBy = PassesBy.PRIMARY_WILL;

    /** Elect out of the spousal rollover at death (ITA s. 70(6.2)). */
    @Builder.Default
    @Statute(act = Act.INCOME_TAX_ACT, section = "70(6.2)", name = "Election")
    boolean electOutOfSpousalRollover = false;

    /**
     * Where it's situated, a province or territory or a US state (its ISO 3166-2 code). Empty: the province its owner
     * lives in when it's acquired (the plan's start for one held before).
     */
    @Nullable
    Subdivision provinceOrState;

    /**
     * When the property was acquired. A DATE before the plan's start records when an already-held property was acquired
     * (used for principal residence years owned and s. 12(13)); left out, acquired at the plan's start.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    PlanDate acquired;

    /** When the property is sold; left out, kept to the last death. */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    PlanDate sold;

    /** Sale terms when sold is given (commission, other selling costs, proceeds account, flipped-property event). */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    Sale sale;

    /**
     * Purchase terms when acquired is on or after the plan's start (account, closing costs, building share, land
     * transfer tax).
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    Purchase purchase;

    /** Opening depreciable building details for a rental held before the plan (T776 Area A). */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    Building building;

    /** Rental income, expenses, and change-of-use dates (Form T776, ITA ss. 18, 45). */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    Rental rental;

    public Optional<PlanDate> findAcquired() {
        return Optional.ofNullable(acquired);
    }

    public Optional<PlanDate> findSold() {
        return Optional.ofNullable(sold);
    }

    public Optional<Sale> findSale() {
        return Optional.ofNullable(sale);
    }

    public Optional<Purchase> findPurchase() {
        return Optional.ofNullable(purchase);
    }

    public Optional<Building> findBuilding() {
        return Optional.ofNullable(building);
    }

    public Optional<Rental> findRental() {
        return Optional.ofNullable(rental);
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Sale {

        /** Real estate commission as a share of the sale proceeds (ITA s. 40(1)(a)(i)). */
        @NotNull
        @PositiveOrZero
        @DecimalMax("1")
        @Given
        @Builder.Default
        Rate commissionRate = Rate.ZERO;

        /** Other outlays and expenses of selling (legal fees, staging; ITA s. 40(1)(a)(i)). */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(
                form = Form.T1_SCHEDULE_3,
                line = "Part 3 column 4",
                name = "Outlays and expenses",
                precision = Precision.CENTS)
        Money otherSellingCosts = Money.ZERO;

        /**
         * Account receiving the net sale proceeds (household properties only); left out, the owner's cash-flow account.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        AccountId proceedsToAccountId;

        /** Exempting life event if sold under 365 consecutive days after acquisition (ITA s. 12(13)(b)). */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Statute(act = Act.INCOME_TAX_ACT, section = "12(13)", name = "Definition of flipped property")
        @Nullable
        FlippedPropertyEvent flippedPropertyEvent;

        /** Building share of sale proceeds (ITA s. 68); left out, the building's share of adjusted cost base. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Statute(act = Act.INCOME_TAX_ACT, section = "68", name = "Allocation of amounts in consideration for property")
        @Nullable
        Rate buildingShareOfValue;

        public Optional<AccountId> findProceedsToAccountId() {
            return Optional.ofNullable(proceedsToAccountId);
        }

        public Optional<FlippedPropertyEvent> findFlippedPropertyEvent() {
            return Optional.ofNullable(flippedPropertyEvent);
        }

        public Optional<Rate> findBuildingShareOfValue() {
            return Optional.ofNullable(buildingShareOfValue);
        }
    }

    /** Purchase terms for a property bought on or after the plan's start (ITA s. 68, provincial land transfer tax). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Purchase {

        /**
         * Account funding the purchase payment (household properties only); left out, the household's cash-flow account.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        AccountId fromAccountId;

        /** Other closing costs added to cost base (legal fees, title insurance, municipal land transfer tax). */
        @NotNull
        @PositiveOrZero
        @Given
        @Builder.Default
        Money otherClosingCosts = Money.ZERO;

        /** Building share of total acquisition cost (ITA s. 68); left out, no depreciable building is created. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Statute(act = Act.INCOME_TAX_ACT, section = "68", name = "Allocation of amounts in consideration for property")
        @Nullable
        Rate buildingShareOfCost;

        /** Province-specific purchase details for land transfer tax; its _type is the province's code. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        ProvincialPurchase provincial;

        /**
         * Tax-free qualifying withdrawals from each named FHSA to fund the purchase (ITA s. 146.6(1), T4FHSA box 20).
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.6(1) \"qualifying withdrawal\"",
                name = "Qualifying withdrawal")
        @Builder.Default
        Map<@NotNull(groups = Elements.class) AccountId, @NotNull(groups = Elements.class) @Positive Money>
                fhsaQualifyingWithdrawals = Map.of();

        /**
         * Tax-free Home Buyers' Plan withdrawals from each named RRSP to fund the purchase (ITA s. 146.01, Form T1036).
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.01(1) \"regular eligible amount\"",
                name = "Regular eligible amount")
        @Builder.Default
        Map<@NotNull(groups = Elements.class) AccountId, @NotNull(groups = Elements.class) @Positive Money>
                homeBuyersPlanWithdrawals = Map.of();

        public Optional<AccountId> findFromAccountId() {
            return Optional.ofNullable(fromAccountId);
        }

        public Optional<Rate> findBuildingShareOfCost() {
            return Optional.ofNullable(buildingShareOfCost);
        }

        public Optional<ProvincialPurchase> findProvincial() {
            return Optional.ofNullable(provincial);
        }
    }

    /** Opening depreciable building details for a rental property held before the plan (T776 Area A). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Building {

        @NotNull
        @PositiveOrZero
        @Statute(act = Act.INCOME_TAX_ACT, section = "13(21)", name = "Capital cost")
        Money capitalCost;

        /** Schedule II building class number: 1 (4%), 3 (5%), or 6 (10%). */
        @Builder.Default
        int classNumber = 1;

        @NotNull
        @PositiveOrZero
        @FormLine(
                form = Form.T776,
                line = "Area A column 2",
                name = "Undepreciated capital cost at the start of the year",
                precision = Precision.CENTS)
        Money undepreciatedCapitalCost;
    }

    /** Rental income, expenses (in start-year dollars), and change-of-use dates (T776, ITA s. 45). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Rental {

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

        /** Annual growth for rents and expenses; left out, inflation. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        Growth growth;

        /** Date the property begins earning rental income (change of use, ITA s. 45(1)(a)(i)); left out, from start. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        PlanDate rentedFrom;

        /** Date the property ceases earning rental income (change of use, ITA s. 45(1)(a)(ii)); left out, until sold/death. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        PlanDate rentedUntil;

        /** Share of the property used to earn rental income (0 to 1); left out, 1. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Statute(act = Act.INCOME_TAX_ACT, section = "45(1)(b)", name = "Property with more than one use")
        @Nullable
        Rate incomeUseShare;

        /**
         * Account receiving net rental cash flows (household properties only); left out, the household's cash-flow
         * account.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        AccountId rentsToAccountId;

        /** Override for s. 45(2) / s. 45(3) change-of-use election; left out, realPropertyPolicy.changeOfUse. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Statute(act = Act.INCOME_TAX_ACT, section = "45(2)", name = "Election where change of use")
        @Nullable
        Boolean changeOfUseElection;

        public Optional<Growth> findGrowth() {
            return Optional.ofNullable(growth);
        }

        public Optional<PlanDate> findRentedFrom() {
            return Optional.ofNullable(rentedFrom);
        }

        public Optional<PlanDate> findRentedUntil() {
            return Optional.ofNullable(rentedUntil);
        }

        public Optional<Rate> findIncomeUseShare() {
            return Optional.ofNullable(incomeUseShare);
        }

        public Optional<AccountId> findRentsToAccountId() {
            return Optional.ofNullable(rentsToAccountId);
        }

        public Optional<Boolean> findChangeOfUseElection() {
            return Optional.ofNullable(changeOfUseElection);
        }
    }

    @Override
    public Optional<Growth> findGrowth() {
        return Optional.ofNullable(growth);
    }

    Optional<Money> findAdjustedCostBase() {
        return Optional.ofNullable(adjustedCostBase);
    }

    @JsonIgnore
    public Money getAdjustedCostBase() {
        return findAdjustedCostBase()
                .orElseThrow(() -> new IllegalStateException("Property " + id + " isn't normalized"));
    }

    public enum Type {
        HOME,
        COTTAGE,
        RENTAL,
        LAND;

        /** Personal-use property (s. 54), whose loss s. 40(2)(g)(iii) denies. */
        public boolean isPersonalUse() {
            return switch (this) {
                case HOME, COTTAGE -> true;
                case RENTAL, LAND -> false;
            };
        }
    }
}
