package com.jagsits.financial.planning.insurance;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.DatedFrequency;
import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Named;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.planning.common.PlanReference;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** The beneficiary's death benefit is tax-free. Amounts are nominal. */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode
@ToString
@SuperBuilder(toBuilder = true)
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = TermPolicy.class, name = "TERM"),
    @JsonSubTypes.Type(value = WholeLifePolicy.class, name = "WHOLE_LIFE"),
    @JsonSubTypes.Type(value = UniversalLifePolicy.class, name = "UNIVERSAL_LIFE")
})
public abstract sealed class LifeInsurancePolicy implements Named<PolicyId> permits TermPolicy, PermanentPolicy {

    @NotNull
    @NotBlank
    PolicyId id;

    @Nullable
    String name;

    @NotNull
    @NotBlank
    @PlanReference(value = PlanReference.Kind.TAXPAYER, message = "must be a person id")
    PersonId insuredId;

    @NotNull
    @NotBlank
    @PlanReference(value = PlanReference.Kind.TAXPAYER_OR_CORPORATION, message = "must be a person or corporation id")
    PartyId ownerId;

    /** Empty: the owner (a person owner: the household). */
    @Getter(AccessLevel.NONE)
    @PlanReference(value = PlanReference.Kind.TAXPAYER_OR_CORPORATION, message = "must be a person or corporation id")
    @Nullable
    PartyId beneficiaryId;

    @NotNull
    @PositiveOrZero
    @Given
    Money deathBenefit;

    public Optional<PartyId> findBeneficiaryId() {
        return Optional.ofNullable(beneficiaryId);
    }

    @JsonIgnore
    public PartyId getBeneficiaryId() {
        return findBeneficiaryId().orElseThrow(() -> new IllegalStateException("Policy " + id + " isn't normalized"));
    }

    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Given
    Money premium = Money.ZERO;

    @NotNull
    @Builder.Default
    @DatedFrequency
    Frequency premiumFrequency = Frequency.YEARLY;

    /** Premiums before the plan's start date are history. */
    @NotNull
    LocalDate startDate;

    /**
     * At death: a corporation beneficiary adds the benefit less this to its capital dividend account. A permanent
     * policy's ACB changes over time (a schedule from the insurer; one figure for now).
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "148(9) \"adjusted cost basis\"",
            name = "Adjusted cost basis of a life insurance policy")
    Money adjustedCostBase = Money.ZERO;

    /**
     * The days after the death the insurer pays the claim: the benefit is received then, and a corporation's CDA credit
     * with it (s. 89(1) "capital dividend account" (d): proceeds "received ... in the period"); past the plan's end, on
     * its last day, or a corporation's in its run on to the estate's wind-up, the day before it at the latest; a
     * corporation's on the death of an earlier estate whose shares it redeems, the day before the redemption at the
     * latest.
     */
    @NotNull
    @PositiveOrZero
    @Max(730)
    @Builder.Default
    Integer claimPaidDaysAfterDeath = 0;

    /**
     * A corporation's policy: its fair market value immediately before a holder's death where s. 70(5.3) doesn't reach
     * it (its insured at arm's length with the deceased), what their shares' value takes it at (s. 70(5)(a)), never less
     * than its cash surrender value then, what its surrender pays (s. 148(9) "value"), which a year's can pass. Empty:
     * its cash surrender value then, a convention (the owner, 2026-11-29).
     */
    @PositiveOrZero
    @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money fairMarketValue;

    public Optional<Money> findFairMarketValue() {
        return Optional.ofNullable(fairMarketValue);
    }

    /** Other death benefits with their premiums, from a broker. Empty: the optimizer tries the policy's own scaled. */
    @Builder.Default
    List<@NotNull @Valid Quote> quotes = List.of();

    public enum Type {
        TERM,
        WHOLE_LIFE,
        /** Modelled like whole life for now. */
        UNIVERSAL_LIFE
    }

    @JsonIgnore
    public abstract Type getType();

    public abstract LifeInsurancePolicyBuilder<?, ?> toBuilder();

    /** No cash value and its one ACB, but where a permanent policy's illustration gives them. */
    AtDeath atDeath(LocalDate death) {
        return AtDeath.builder()
                .cashSurrenderValue(Money.ZERO)
                .adjustedCostBase(adjustedCostBase)
                .build();
    }

    /** On the day: a permanent policy's last policy year's ended by then, nil before its first and for a term policy. */
    public Money cashSurrenderValueOn(LocalDate date) {
        return atDeath(date).cashSurrenderValue();
    }

    /**
     * Whether it's in force at the start of the day, its insured dying on {@code insuredDies}: started by then, its
     * coverage not ended before it, its insured alive (no claim paid yet).
     */
    public boolean inForceOn(LocalDate day, LocalDate insuredDies) {
        var end = coverageEnd();
        return !getStartDate().isAfter(day) && (end == null || !end.isBefore(day)) && insuredDies.isAfter(day);
    }

    /**
     * Its value on the day: its fair market value, else its cash surrender value, never below that cash surrender
     * value, what surrendering it pays (s. 148(9) "value").
     */
    public Money valueOn(LocalDate day) {
        Money cashSurrenderValue = cashSurrenderValueOn(day);
        return findFairMarketValue().orElse(cashSurrenderValue).max(cashSurrenderValue);
    }

    /** Its adjusted cost basis on the day (s. 148(9)), as {@link #cashSurrenderValueOn} reads the policy's values. */
    public Money adjustedCostBaseOn(LocalDate date) {
        return atDeath(date).adjustedCostBase();
    }

    /** Its cost base (and a permanent policy's values by year) in proportion to the benefit. */
    public LifeInsurancePolicy withCoverage(Money benefit, Money premium) {
        return toBuilder()
                .deathBenefit(benefit)
                .premium(premium)
                .adjustedCostBase(
                        adjustedCostBase.proRata(benefit, deathBenefit).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .build();
    }

    /** Empty where there's no cash value to take. */
    Optional<LifeInsurancePolicy> findWithNilCashValue() {
        return Optional.empty();
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Quote {
        @NotNull
        @Positive
        @Given
        Money deathBenefit;

        @NotNull
        @PositiveOrZero
        @Given
        Money premium;
    }

    @Builder(toBuilder = true)
    record AtDeath(Money cashSurrenderValue, Money adjustedCostBase) {

        AtDeath {
            requireNonNull(cashSurrenderValue);
            requireNonNull(adjustedCostBase);
        }
    }

    /** Inclusive; null for life. */
    abstract @Nullable LocalDate coverageEnd();

    /** Inclusive; {@link LocalDate#MAX} while the insured lives. */
    abstract LocalDate premiumEnd();
}
