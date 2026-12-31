package com.jagsits.financial.planning.person;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.validation.MonthsInOrder;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.*;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
public final class EarningsCppPension extends CppPension {

    /** For years before the projection start; later years are the plan's salary. */
    @NotEmpty
    @Builder.Default
    @FormLine(
            form = Form.CPP_STATEMENT_OF_CONTRIBUTIONS,
            line = "Your pensionable earnings",
            name = "Your pensionable earnings: base and second additional portions",
            precision = Precision.CENTS)
    Map<Year, @NotNull @PositiveOrZero Money> earnings = Map.of();

    /**
     * The months the person was a family allowance recipient for each child not in the plan (CPP Act s. 42(1); the
     * Canada child benefit's eligible individual for a child under seven, Regulations s. 77(1)(c)); the plan's own
     * children are counted from their birth dates, as the projection pays them the Canada child benefit.
     */
    @Builder.Default
    List<@Valid FamilyAllowanceMonths> familyAllowanceMonths = List.of();

    @Builder.Default
    List<@Valid Disability> disabilities = List.of();

    /**
     * Their written request to be paid their disability pension in full while it's combined with a survivor's pension
     * (CPP Act s. 58(7)), the survivor's pension reduced instead; empty: none made.
     */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    FullDisabilityPensionRequest fullDisabilityPensionRequest;

    public Optional<FullDisabilityPensionRequest> findFullDisabilityPensionRequest() {
        return Optional.ofNullable(fullDisabilityPensionRequest);
    }

    @JsonIgnore
    @Override
    public Type getType() {
        return Type.EARNINGS;
    }

    /** s. 58(7); the prescribed circumstances are Regulations s. 54.4's. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class FullDisabilityPensionRequest {

        /** Regulations s. 54.4: financially prejudiced by a survivor's pension (s. 58(6)). */
        @Builder.Default
        boolean prejudicedBySurvivorsPension = true;

        /** Regulations s. 54.4: and also by the disability pension under s. 58(7) (then the Minister can't). */
        boolean prejudicedByDisabilityPension;

        /** s. 58(7): in the Minister's opinion it would be to the applicant's advantage. */
        @Builder.Default
        boolean toApplicantsAdvantage = true;
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @MonthsInOrder
    public static class FamilyAllowanceMonths implements MonthsInOrder.Run {

        @NotNull
        YearMonth from;

        @NotNull
        YearMonth to;

        /** CPP Act s. 44(2.2)(b)(i); empty: not known. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        YearMonth childBorn;

        public Optional<YearMonth> findChildBorn() {
            return Optional.ofNullable(childBorn);
        }

        // Read by validation, before to is checked, so it may be null.
        @SuppressWarnings("OptionalOfNullableMisuse")
        @Override
        public Optional<YearMonth> findTo() {
            return Optional.ofNullable(to);
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @MonthsInOrder
    public static class Disability implements MonthsInOrder.Run {

        @NotNull
        YearMonth from;

        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        YearMonth to;

        /** Where the application came too late for from to be it (CPP Act s. 51.3); empty: from. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        YearMonth becameDisabled;

        /** S.C. 2007, c. 11, s. 36; empty: from. */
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
    }
}
