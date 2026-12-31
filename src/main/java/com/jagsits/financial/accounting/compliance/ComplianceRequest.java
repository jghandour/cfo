package com.jagsits.financial.accounting.compliance;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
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

/**
 * A corporation's taxation year and corporate events, to determine its required statutory filings and minute-book
 * entries with due dates. Independent of any financial plan.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@ValidComplianceDates
public class ComplianceRequest {

    @NotNull
    @Builder.Default
    Province province = Province.DEFAULT;

    @NotNull
    LocalDate taxYearStart;

    @NotNull
    LocalDate taxYearEnd;

    @NotNull
    @PositiveOrZero
    @Statute(act = Act.INCOME_TAX_ACT, section = "233.3(1)", name = "Specified foreign property")
    @Builder.Default
    Money specifiedForeignPropertyCost = Money.ZERO;

    @Builder.Default
    boolean hasShareholdersTenPercentOrMore = true;

    @Builder.Default
    boolean hasRelatedOrAssociatedCorporations = false;

    @NotNull
    @Builder.Default
    List<@NotNull @Valid DividendEvent> dividends = List.of();

    @NotNull
    @Builder.Default
    List<@NotNull @Valid RedemptionEvent> redemptions = List.of();

    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    EstateFreezeEvent estateFreeze;

    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    WindUpEvent windUp;

    public Optional<EstateFreezeEvent> findEstateFreeze() {
        return Optional.ofNullable(estateFreeze);
    }

    public Optional<WindUpEvent> findWindUp() {
        return Optional.ofNullable(windUp);
    }

    public enum FreezeType {
        SECTION_86,
        SECTION_85
    }

    public enum WindUpType {
        VOLUNTARY_DISSOLUTION,
        VOLUNTARY_WINDING_UP
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class DividendEvent {

        @NotNull
        DividendType type;

        @NotNull
        LocalDate payableDate;

        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        LocalDate paidDate;

        @NotNull
        @Positive
        @Given
        Money amount;

        public Optional<LocalDate> findPaidDate() {
            return Optional.ofNullable(paidDate);
        }

        public LocalDate effectivePaidDate() {
            return paidDate != null ? paidDate : payableDate;
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class RedemptionEvent {

        @NotNull
        LocalDate date;

        @NotNull
        @Positive
        @Given
        Money redemptionProceeds;

        @NotNull
        @PositiveOrZero
        @Given
        Money paidUpCapital;

        public boolean hasDeemedDividend() {
            return redemptionProceeds.isGreaterThan(paidUpCapital);
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class EstateFreezeEvent {

        @NotNull
        FreezeType type;

        @NotNull
        LocalDate date;

        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        LocalDate earliestPartyFilingDueDate;

        public Optional<LocalDate> findEarliestPartyFilingDueDate() {
            return Optional.ofNullable(earliestPartyFilingDueDate);
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class WindUpEvent {

        @NotNull
        @Builder.Default
        WindUpType type = WindUpType.VOLUNTARY_DISSOLUTION;

        @NotNull
        LocalDate resolutionDate;

        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        LocalDate discontinuanceDate;

        public Optional<LocalDate> findDiscontinuanceDate() {
            return Optional.ofNullable(discontinuanceDate);
        }
    }
}
