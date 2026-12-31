package com.jagsits.financial.realty;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.ProvincialTypes;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Engine;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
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

/** Provincial land transfer tax and first-time purchaser refund on a conveyance of land. */
public interface LandTransferTaxCalculator extends Calculator {

    LandTransferTax calculate(LandTransferTaxRequest request);

    @Builder(toBuilder = true)
    record LandTransferTax(
            Engine engine,
            Province province,

            @StatuteByJurisdiction(by = ProvincialLandTransferTax.class, method = "tax")
            Money tax,

            @StatuteByJurisdiction(by = ProvincialLandTransferTax.class, method = "refund")
            Money refund,

            @StatuteByJurisdiction(by = ProvincialLandTransferTax.class, method = "municipalTax")
            Money municipalTax,

            @StatuteByJurisdiction(by = ProvincialLandTransferTax.class, method = "municipalRefund")
            Money municipalRefund,

            @Planner Money payable,
            List<Warning> warnings)
            implements Warned<LandTransferTax> {

        @Override
        public LandTransferTax withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static LandTransferTaxBuilder builder() {
            return new LandTransferTaxBuilder()
                    .municipalTax(Money.ZERO)
                    .municipalRefund(Money.ZERO)
                    .warnings(List.of());
        }

        public LandTransferTax {
            warnings = List.copyOf(warnings);
            requireNonNull(engine);
            requireNonNull(province);
            requireNonNull(tax);
            requireNonNull(refund);
            requireNonNull(municipalTax);
            requireNonNull(municipalRefund);
            requireNonNull(payable);
        }
    }

    /** A conveyance of land: where it is, when it closes, the consideration paid, and any province-specific details. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @ValidLandTransferTax
    class LandTransferTaxRequest {

        @NotNull
        @Builder.Default
        Province province = Province.DEFAULT;

        /** Date of conveyance / registration. */
        @NotNull
        LocalDate date;

        /** Value of the consideration for the conveyance (the purchase price). */
        @NotNull
        @PositiveOrZero
        @StatuteByJurisdiction(by = ProvincialLandTransferTax.class, method = "tax")
        Money valueOfTheConsideration;

        /** Province-specific purchase details for land transfer tax; its _type is the province's code. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        ProvincialPurchase provincial;

        public Optional<ProvincialPurchase> findProvincial() {
            return Optional.ofNullable(provincial);
        }
    }

    /** A province's own purchase facts for land transfer tax; its {@code _type} the province's code. */
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    @JsonTypeIdResolver(ProvincialTypes.class)
    interface ProvincialPurchase {
        Province province();
    }
}
