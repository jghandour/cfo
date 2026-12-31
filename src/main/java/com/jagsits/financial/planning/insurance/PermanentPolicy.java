package com.jagsits.financial.planning.insurance;

import static java.util.Comparator.comparing;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.Value;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** Its cash value counts only at the insured's death (s. 70(5.3)); its growth isn't modelled. */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@DistinctPolicyYears
abstract sealed class PermanentPolicy extends LifeInsurancePolicy permits WholeLifePolicy, UniversalLifePolicy {

    /** Empty: for life. */
    @Min(1)
    @Max(100)
    @Nullable
    Integer premiumYears;

    /** From the insurer's illustration, each at the end of its year. Empty: no cash value. */
    @Builder.Default
    List<@NotNull @Valid PolicyYear> values = List.of();

    @Override
    public abstract PermanentPolicyBuilder<?, ?> toBuilder();

    /**
     * The values of the last policy year ended by the death; before the first, none of its own.
     */
    @Override
    AtDeath atDeath(LocalDate death) {
        long ended = ChronoUnit.YEARS.between(getStartDate(), death);
        return values.stream()
                .filter(v -> v.getYearsInForce() <= ended)
                .max(comparing(PolicyYear::getYearsInForce))
                .map(v -> AtDeath.builder()
                        .cashSurrenderValue(v.getCashSurrenderValue())
                        .adjustedCostBase(v.findAdjustedCostBase().orElse(getAdjustedCostBase()))
                        .build())
                .orElseGet(() -> super.atDeath(death));
    }

    @Override
    public LifeInsurancePolicy withCoverage(Money benefit, Money premium) {
        Money whole = getDeathBenefit();
        return toBuilder()
                .deathBenefit(benefit)
                .premium(premium)
                .adjustedCostBase(
                        getAdjustedCostBase().proRata(benefit, whole).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .values(values.stream()
                        .map(v -> v.toBuilder()
                                .cashSurrenderValue(v.getCashSurrenderValue()
                                        .proRata(benefit, whole)
                                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                                .adjustedCostBase(v.findAdjustedCostBase()
                                        .map(acb -> acb.proRata(benefit, whole)
                                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                                        .orElse(null))
                                .build())
                        .toList())
                .build();
    }

    /**
     * With no values by year: nil from its first year on, as written down, so normalizing it again finds none to take.
     */
    @Override
    Optional<LifeInsurancePolicy> findWithNilCashValue() {
        return values.isEmpty()
                ? Optional.of(toBuilder()
                        .values(List.of(PolicyYear.builder()
                                .yearsInForce(1)
                                .cashSurrenderValue(Money.ZERO)
                                .build()))
                        .build())
                : Optional.empty();
    }

    @Override
    public @Nullable LocalDate coverageEnd() {
        return null;
    }

    @Override
    public LocalDate premiumEnd() {
        return premiumYears != null ? getStartDate().plusYears(premiumYears).minusDays(1) : LocalDate.MAX;
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    static class PolicyYear {
        /**
         * The years in force when it ends: 1 for the year from the start date.
         */
        @NotNull
        @Min(1)
        @Max(100)
        Integer yearsInForce;

        @NotNull
        @PositiveOrZero
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "148(9) \"cash surrender value\"",
                name = "Cash surrender value of a life insurance policy")
        Money cashSurrenderValue;

        /**
         * Empty: the policy's.
         */
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "148(9) \"adjusted cost basis\"",
                name = "Adjusted cost basis of a life insurance policy")
        Money adjustedCostBase;

        Optional<Money> findAdjustedCostBase() {
            return Optional.ofNullable(adjustedCostBase);
        }
    }
}
