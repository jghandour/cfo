package com.jagsits.financial.planning.person;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * Spouses from the year it starts, as marital status is on December 31. A separated married spouse is still a spouse
 * for the rollovers at a death (ss. 70(6), 60(l), 146(8.9)) until a divorce; a common-law partner isn't once they've
 * lived apart 90 days (s. 248(1) "common-law partner").
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@UnionRelationship.SeparatedAfterStart
@UnionRelationship.CohabitedBeforeStart
@UnionRelationship.DivorceEndsMarriage
@UnionRelationship.AffairsSettledWhileApart
public class UnionRelationship implements Relationship {

    @Size(min = 2, max = 2)
    @Builder.Default
    List<@NotNull @NotBlank PersonId> personIds = List.of();

    /** CRA: 12 months together, or a child, for common-law. Empty: before the plan. */
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate startDate;

    /**
     * If before startDate: CPP pension sharing counts the months they cohabited (CPP Regulations s. 78.2). Empty: from
     * startDate.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate cohabitationStartDate;

    /** CRA: living apart 90 days because of a breakdown; no longer spouses from that year. Empty: none. */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate endDate;

    @NotNull
    @Builder.Default
    Type type = Type.MARRIED;

    /**
     * Each spouse expected at the marriage to survive a year (CPP Act s. 63(7)): otherwise one who dies within a year
     * leaves the other no CPP survivor's pension, unless they had cohabited a year (s. 63(7.1)).
     */
    @Builder.Default
    @Statute(act = Act.CANADA_PENSION_PLAN, section = "63(7)", name = "Death within 1 year of marriage")
    boolean survivalExpectedAtMarriage = true;

    /**
     * Living apart, they jointly elect not to have s. 74.2 attribute a disposition's gain or loss on property one gave
     * the other (ITA s. 74.5(3)(b)): otherwise a married spouse's gains are still attributed until a divorce.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(3)(b)", name = "Election while living apart")
    boolean livingApartElection;

    /** On or after its separation: the spouse is no longer one for the rollovers. Empty: none. */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate divorceDate;

    /**
     * Separated, the latest made so far of a separation agreement, a court order or a family arbitration award settling
     * their affairs arising from the breakdown of their marriage: with it the province's succession law may revoke each
     * one's will's gifts to the other (docs/model/estates.md). Empty: none.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate affairsSettledDate;

    public Optional<LocalDate> findAffairsSettledDate() {
        return Optional.ofNullable(affairsSettledDate);
    }

    public Optional<LocalDate> findStartDate() {
        return Optional.ofNullable(startDate);
    }

    /** LocalDate.MIN when empty (RelationshipNormalizer). */
    @JsonIgnore
    public LocalDate getStartDate() {
        return findStartDate().orElseThrow(() -> new IllegalStateException("A union's start date isn't normalized"));
    }

    public Optional<LocalDate> findCohabitationStartDate() {
        return Optional.ofNullable(cohabitationStartDate);
    }

    public Optional<LocalDate> findEndDate() {
        return Optional.ofNullable(endDate);
    }

    public Optional<LocalDate> findDivorceDate() {
        return Optional.ofNullable(divorceDate);
    }

    public enum Type {
        MARRIED,
        COMMON_LAW
    }

    @Documented
    @Constraint(validatedBy = DivorceEndsMarriage.Validator.class)
    @Target(TYPE)
    @Retention(RUNTIME)
    public @interface DivorceEndsMarriage {

        String message() default "must be a marriage's, on or after its endDate";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};

        class Validator implements ConstraintValidator<DivorceEndsMarriage, UnionRelationship> {

            @Override
            public boolean isValid(@Nullable UnionRelationship union, ConstraintValidatorContext context) {
                if (union == null
                        || union.divorceDate == null
                        || (union.type == Type.MARRIED
                                && (union.endDate == null || !union.divorceDate.isBefore(union.endDate)))) {
                    return true;
                }
                var violations = new Violations(context);
                violations.at(violations.defaultMessage(), "divorceDate");
                return false;
            }
        }
    }

    @Documented
    @Constraint(validatedBy = AffairsSettledWhileApart.Validator.class)
    @Target(TYPE)
    @Retention(RUNTIME)
    public @interface AffairsSettledWhileApart {

        String message() default "must be a marriage's, on or after its endDate";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};

        class Validator implements ConstraintValidator<AffairsSettledWhileApart, UnionRelationship> {

            @Override
            public boolean isValid(@Nullable UnionRelationship union, ConstraintValidatorContext context) {
                if (union == null
                        || union.affairsSettledDate == null
                        || (union.type == Type.MARRIED
                                && union.endDate != null
                                && !union.affairsSettledDate.isBefore(union.endDate))) {
                    return true;
                }
                var violations = new Violations(context);
                violations.at(violations.defaultMessage(), "affairsSettledDate");
                return false;
            }
        }
    }

    @Documented
    @Constraint(validatedBy = SeparatedAfterStart.Validator.class)
    @Target(TYPE)
    @Retention(RUNTIME)
    public @interface SeparatedAfterStart {

        String message() default "must be after startDate";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};

        class Validator implements ConstraintValidator<SeparatedAfterStart, UnionRelationship> {

            @Override
            public boolean isValid(@Nullable UnionRelationship union, ConstraintValidatorContext context) {
                if (union == null
                        || union.startDate == null
                        || union.endDate == null
                        || union.endDate.isAfter(union.startDate)) {
                    return true;
                }
                var violations = new Violations(context);
                violations.at(violations.defaultMessage(), "endDate");
                return false;
            }
        }
    }

    @Documented
    @Constraint(validatedBy = CohabitedBeforeStart.Validator.class)
    @Target(TYPE)
    @Retention(RUNTIME)
    public @interface CohabitedBeforeStart {

        String message() default "must not be after startDate";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};

        class Validator implements ConstraintValidator<CohabitedBeforeStart, UnionRelationship> {

            @Override
            public boolean isValid(@Nullable UnionRelationship union, ConstraintValidatorContext context) {
                if (union == null
                        || union.startDate == null
                        || union.cohabitationStartDate == null
                        || !union.cohabitationStartDate.isAfter(union.startDate)) {
                    return true;
                }
                var violations = new Violations(context);
                violations.at(violations.defaultMessage(), "cohabitationStartDate");
                return false;
            }
        }
    }
}
