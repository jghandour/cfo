package com.jagsits.financial.planning.trust;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Identifiable;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.ContributionId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.PlanReference;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import java.time.Year;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import org.jspecify.annotations.Nullable;

/**
 * Property put into the trust: money it subscribed for a corporation's shares with, so the shares are property
 * substituted for it (s. 248(5)) and the dividends they pay it income from the property. The contributions naming a
 * corporation share the trust's holding of it by their amounts (docs/model/trusts.md, Conventions).
 */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode
@ToString
@SuperBuilder(toBuilder = true)
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = GiftContribution.class, name = "GIFT"),
    @JsonSubTypes.Type(value = LoanContribution.class, name = "LOAN")
})
public abstract sealed class Contribution implements Identifiable<ContributionId>
        permits GiftContribution, LoanContribution {

    public enum Type {
        GIFT,
        LOAN
    }

    /** Each its own among the trust's: two alike in every other field are still two. */
    @NotNull
    @NotBlank
    ContributionId id;

    /** A taxpayer in the plan; left out, someone outside it, for whom the plan taxes nothing. */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @PlanReference(value = PlanReference.Kind.TAXPAYER, message = "must be a taxpayer's id")
    @Nullable
    PersonId contributorId;

    @NotNull
    LocalDate date;

    @NotNull
    @Positive
    @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)", name = "Transfers or loans to a trust")
    Money amount;

    /** The corporation whose shares it bought, one the trust holds. */
    @NotNull
    @NotBlank
    CorporationId corporationId;

    @JsonIgnore
    public abstract Type getType();

    /** The interest the trust pays on it for the year: none but a loan's. */
    public abstract Money interest(Year year);

    public Optional<PersonId> findContributorId() {
        return Optional.ofNullable(contributorId);
    }

    public abstract ContributionBuilder<?, ?> toBuilder();
}
