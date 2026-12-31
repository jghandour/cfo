package com.jagsits.financial.estate;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Subdivision;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.FormLineByJurisdiction;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Engine;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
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
import tools.jackson.databind.annotation.JsonSerialize;

public interface ProbateCalculator extends Calculator {

    Probate calculate(ProbateRequest request);

    /**
     * The tax on the value of the estate and the province's return of it, with the planner's figures beside them.
     *
     * @param realEstateOutsideProvince real estate situated outside the province passing under a will, which isn't in
     *     the value of the estate (the province's return leaves it out)
     * @param deposited when the tax is deposited, for an application the request dates (the province's probate statute;
     *     the return's deposit line); left out, not dated
     * @param provincial the province's return of the estate, its form's lines
     */
    @Builder(toBuilder = true)
    record Probate(
            Engine engine,
            Province province,

            @StatuteByJurisdiction(by = ProvincialProbate.class, method = "value")
            Money valueOfEstate,

            @Planner Money secondaryWillValue,
            @Planner Money outsideEstateValue,
            @Planner Money realEstateOutsideProvince,

            @StatuteByJurisdiction(by = ProvincialProbate.class, method = "tax")
            Money tax,

            @StatuteByJurisdiction(by = ProvincialProbate.class, method = "paidOn") @Nullable
            LocalDate deposited,

            ProvincialReturn provincial,

            @Planner Money singleWillTax,
            @Planner Money dualWillSaving,
            List<Warning> warnings)
            implements Warned<Probate>, Deflatable<Probate> {

        @Override
        public Probate withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static ProbateBuilder builder() {
            return new ProbateBuilder().warnings(List.of());
        }

        @Override
        public Probate deflate(Factor inflationFactor) {
            return toBuilder()
                    .valueOfEstate(valueOfEstate.deflate(inflationFactor))
                    .secondaryWillValue(secondaryWillValue.deflate(inflationFactor))
                    .outsideEstateValue(outsideEstateValue.deflate(inflationFactor))
                    .realEstateOutsideProvince(realEstateOutsideProvince.deflate(inflationFactor))
                    .tax(tax.deflate(inflationFactor))
                    .provincial(provincial.deflate(inflationFactor))
                    .singleWillTax(singleWillTax.deflate(inflationFactor))
                    .dualWillSaving(dualWillSaving.deflate(inflationFactor))
                    .warnings(warnings.stream()
                            .map(w -> w.deflate(inflationFactor))
                            .toList())
                    .build();
        }

        public Probate {
            warnings = List.copyOf(warnings);
            requireNonNull(engine);
            requireNonNull(province);
            requireNonNull(valueOfEstate);
            requireNonNull(secondaryWillValue);
            requireNonNull(outsideEstateValue);
            requireNonNull(realEstateOutsideProvince);
            requireNonNull(tax);
            requireNonNull(provincial);
            requireNonNull(singleWillTax);
            requireNonNull(dualWillSaving);
        }

        /** The return a province has its estate representative file, its lines its form's; its {@code _type} the province. */
        @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
        public interface ProvincialReturn extends Deflatable<ProvincialReturn> {

            /** When it's due, where the province dates it and the day probate is granted is given. */
            Optional<DueDay> findReturnDue();

            /** The deposit paid with the application, on the province's own line for it. */
            Money deposit();
        }
    }

    /**
     * What the deceased owned at death, asset by asset, as a province's return lists it: its kind, what it was worth,
     * the deceased's share and how it passes.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @ProbateGrantedAfterApplication
    class ProbateRequest {

        @Builder.Default
        List<@Valid @NotNull Asset> assets = List.of();

        @NotNull
        @Builder.Default
        Province province = Province.DEFAULT;

        /** When probate is applied for. Empty: the tax isn't dated. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate probateApplied;

        /** When probate is granted, the day the province's return is dated from. Empty: the return's due date isn't worked. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate probateGranted;

        public Optional<LocalDate> findProbateApplied() {
            return Optional.ofNullable(probateApplied);
        }

        public Optional<LocalDate> findProbateGranted() {
            return Optional.ofNullable(probateGranted);
        }

        /** Paid with the application for probate, toward the tax (the province's probate statute). */
        @FormLineByJurisdiction(by = Probate.ProvincialReturn.class, method = "deposit", precision = Precision.DOLLARS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money deposit = Money.ZERO;

        /** Only real estate's encumbrances come off the value of the estate. */
        @Getter
        @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
        @EqualsAndHashCode
        @ToString
        @SuperBuilder(toBuilder = true)
        @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
        @JsonSubTypes({
            @JsonSubTypes.Type(value = RealEstate.class, name = "REAL_ESTATE"),
            @JsonSubTypes.Type(value = BankAccount.class, name = "BANK_ACCOUNT"),
            @JsonSubTypes.Type(value = Investment.class, name = "INVESTMENT"),
            @JsonSubTypes.Type(value = VehicleOrVessel.class, name = "VEHICLE_OR_VESSEL"),
            @JsonSubTypes.Type(value = OtherAsset.class, name = "OTHER")
        })
        public abstract static sealed class Asset permits AtFairMarketValue, BankAccount {

            public enum Type {
                REAL_ESTATE,
                BANK_ACCOUNT,
                INVESTMENT,
                VEHICLE_OR_VESSEL,
                OTHER
            }

            @Nullable
            String name;

            /**
             * The deceased's share of it at death, the rest another's with no right of survivorship (one with it passes
             * outside the estate).
             */
            @NotNull
            @DecimalMin(value = "0", inclusive = false)
            @DecimalMax("1")
            @Builder.Default
            @StatuteByJurisdiction(by = ProvincialProbate.class, method = "value")
            @JsonSerialize(using = Rate.Exact.class)
            Rate ownerShare = Rate.ONE;

            @NotNull
            @Builder.Default
            PassesBy passesBy = PassesBy.PRIMARY_WILL;

            @JsonIgnore
            public abstract Type getType();

            /** What all of it was worth at death. */
            abstract Money whole();

            /** The deceased's share of what it was worth at death. */
            public Money valueOwned() {
                return whole().times(ownerShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            }

            public abstract AssetBuilder<?, ?> toBuilder();
        }

        /** An asset valued at its fair market value at death. */
        @Getter
        @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
        @EqualsAndHashCode(callSuper = true)
        @ToString(callSuper = true)
        @SuperBuilder(toBuilder = true)
        public abstract static sealed class AtFairMarketValue extends Asset
                permits RealEstate, Investment, VehicleOrVessel, OtherAsset {

            @NotNull
            @PositiveOrZero
            @StatuteByJurisdiction(by = ProvincialProbate.class, method = "value")
            Money fairMarketValue;

            @Override
            Money whole() {
                return fairMarketValue;
            }
        }

        /** Where the province's grant doesn't reach it (situated elsewhere), it passes outside the estate. */
        @Getter
        @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
        @EqualsAndHashCode(callSuper = true)
        @ToString(callSuper = true)
        @SuperBuilder(toBuilder = true)
        @Jacksonized
        public static final class RealEstate extends AtFairMarketValue {

            /** Owing at death on charges registered against the deceased's interest (mortgages, liens). */
            @NotNull
            @PositiveOrZero
            @Builder.Default
            @StatuteByJurisdiction(by = ProvincialProbate.class, method = "value")
            Money encumbrances = Money.ZERO;

            /**
             * Where it's situated, a province or territory or a US state (its ISO 3166-2 code); empty: in the estate's
             * province.
             */
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            Subdivision provinceOrState;

            public Optional<Subdivision> findProvinceOrState() {
                return Optional.ofNullable(provinceOrState);
            }

            @Override
            public Type getType() {
                return Type.REAL_ESTATE;
            }
        }

        /** Wherever held; its balance at death. A debt against it doesn't reduce it. */
        @Getter
        @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
        @EqualsAndHashCode(callSuper = true)
        @ToString(callSuper = true)
        @SuperBuilder(toBuilder = true)
        @Jacksonized
        public static final class BankAccount extends Asset {

            @NotNull
            @PositiveOrZero
            @StatuteByJurisdiction(by = ProvincialProbate.class, method = "value")
            Money balance;

            @Override
            public Type getType() {
                return Type.BANK_ACCOUNT;
            }

            @Override
            Money whole() {
                return balance;
            }
        }

        /** Securities, funds, GICs, a brokerage account (its cash included), a partnership interest. */
        @EqualsAndHashCode(callSuper = true)
        @ToString(callSuper = true)
        @SuperBuilder(toBuilder = true)
        @Jacksonized
        public static final class Investment extends AtFairMarketValue {

            @Override
            public Type getType() {
                return Type.INVESTMENT;
            }
        }

        /** Cars, boats, motorcycles, trailers, wherever situated. */
        @EqualsAndHashCode(callSuper = true)
        @ToString(callSuper = true)
        @SuperBuilder(toBuilder = true)
        @Jacksonized
        public static final class VehicleOrVessel extends AtFairMarketValue {

            @Override
            public Type getType() {
                return Type.VEHICLE_OR_VESSEL;
            }
        }

        /**
         * Anything else: shares of a private corporation, loans and mortgages receivable, household contents, insurance
         * payable to the estate.
         */
        @EqualsAndHashCode(callSuper = true)
        @ToString(callSuper = true)
        @SuperBuilder(toBuilder = true)
        @Jacksonized
        public static final class OtherAsset extends AtFairMarketValue {

            @Override
            public Type getType() {
                return Type.OTHER;
            }
        }
    }
}
