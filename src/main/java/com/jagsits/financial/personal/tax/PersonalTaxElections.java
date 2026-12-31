package com.jagsits.financial.personal.tax;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.PersonId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * A household's elections in a year, those the electing calculator chooses where the request leaves them out
 * (docs/architecture.md): each named, typed and nested as the {@link PersonalTaxRequest} field it mirrors, so
 * another calculator can pass a filing's elections in without the year's facts, as {@code CorporateTaxElections} does
 * for a corporation. Each absent where left out; the lists are the request's own, in its order, absent or empty where
 * none are given.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class PersonalTaxElections {

    /** The election fields of {@link Person}, by name, in its order. */
    public static final List<String> PERSON_FIELDS = List.of(
            "t1032",
            "foreignNonBusinessIncomeTaxDeducted",
            "foreignTaxCreditClaimed",
            "netCapitalLossesClaimed",
            "netCapitalLossForYearClaimed",
            "nonCapitalLossesClaimed",
            "minimumTaxCarryoverClaimed",
            "giftsClaimed",
            "claimsSpouseAmount",
            "claimsProvincialSpouseAmount",
            "rightsOrThingsReturn",
            "finalReturnClaims",
            "lossCarryback");

    private static final Pattern PERSON_PATH = Pattern.compile("people\\[\\d+]\\.([A-Za-z0-9]+)(\\..*)?");

    private static final Pattern DEPENDANT_PATH = Pattern.compile("dependants\\[\\d+]\\.claims(\\..*)?");

    /**
     * Whether {@code path} (from a {@link PersonalTaxRequest}) names an election carried on this type: a field of
     * {@link Person} other than its id, or anything beneath one, under {@code people[i]}, or {@code claims} of
     * {@code dependants[i]} and what is beneath it.
     */
    public static boolean isElectionField(String path) {
        var person = PERSON_PATH.matcher(path);
        if (person.matches()) {
            return PERSON_FIELDS.contains(person.group(1));
        }
        return DEPENDANT_PATH.matcher(path).matches();
    }

    /**
     * Whether these elections give the one {@code path} (an {@link #isElectionField} path of a {@link
     * PersonalTaxRequest}) names, or the election it's beneath.
     */
    public boolean gives(String path) {
        var person = PERSON_PATH.matcher(path);
        if (person.matches()) {
            int i = index(path);
            return i < people.size() && people.get(i).gives(person.group(1));
        }
        if (DEPENDANT_PATH.matcher(path).matches()) {
            int i = index(path);
            return i < dependants.size() && dependants.get(i).findClaims().isPresent();
        }
        return false;
    }

    private static int index(String path) {
        return Integer.parseInt(path.substring(path.indexOf('[') + 1, path.indexOf(']')));
    }

    /** Each person's, in the request's order. */
    @Builder.Default
    List<@Valid @NotNull Person> people = List.of();

    /** Each dependant's, in the request's order. */
    @Builder.Default
    List<@Valid @NotNull Dependant> dependants = List.of();

    /** The elections {@code request} gives. */
    public static PersonalTaxElections of(PersonalTaxRequest request) {
        return PersonalTaxElections.builder()
                .people(request.getPeople().stream().map(Person::of).toList())
                .dependants(request.getDependants().stream().map(Dependant::of).toList())
                .build();
    }

    /** {@code request} with each election given here set, the rest as it has them. */
    public PersonalTaxRequest applyTo(PersonalTaxRequest request) {
        var set = new ArrayList<PersonalTaxRequest.Taxpayer>();
        for (int i = 0; i < request.getPeople().size(); i++) {
            var p = request.getPeople().get(i);
            set.add(i < people.size() ? people.get(i).applyTo(p) : p);
        }
        var dependantsSet = new ArrayList<PersonalTaxRequest.Dependant>();
        for (int i = 0; i < request.getDependants().size(); i++) {
            var d = request.getDependants().get(i);
            dependantsSet.add(i < dependants.size() ? dependants.get(i).applyTo(d) : d);
        }
        return request.withPeople(set).withDependants(dependantsSet);
    }

    /**
     * One person's, named as {@link PersonalTaxRequest.Taxpayer}'s fields are.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Person {

        @NotNull
        @NotBlank
        PersonId id;

        /** Their joint election (Form T1032, s. 60.03). */
        @Valid
        @Getter(AccessLevel.NONE)
        @JsonProperty
        PersonalTaxRequest.@Nullable PensionSplitElection t1032;

        /** Line 23200, s. 20(12). */
        @FormLine(form = Form.T1, line = "23200", name = "Other deductions", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "20(12)", name = "Foreign non-business income tax deduction")
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money foreignNonBusinessIncomeTaxDeducted;

        /** The federal foreign tax credit claimed, s. 126(1). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "126(1)", name = "Foreign tax credit")
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money foreignTaxCreditClaimed;

        /** Line 25300, s. 111(1)(b). */
        @FormLine(
                form = Form.T1,
                line = "25300",
                name = "Net capital losses of other years",
                precision = Precision.CENTS)
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money netCapitalLossesClaimed;

        /** Line 25300's part of the year's own net capital loss, s. 111(1)(b) as s. 111(2)(a) reads it. */
        @FormLine(
                form = Form.T1,
                line = "25300",
                name = "Net capital losses of other years",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(2)", name = "Year of death")
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money netCapitalLossForYearClaimed;

        /** Line 25200, s. 111(1)(a). */
        @FormLine(
                form = Form.T1,
                line = "25200",
                name = "Non-capital losses of other years",
                precision = Precision.CENTS)
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money nonCapitalLossesClaimed;

        /** Line 40427, s. 120.2(1). */
        @FormLine(form = Form.T1, line = "40427", name = "Minimum tax carryover", precision = Precision.CENTS)
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money minimumTaxCarryoverClaimed;

        /** Schedule 9 line 34000, s. 118.1(3). */
        @FormLine(
                form = Form.T1_SCHEDULE_9,
                line = "34000",
                name = "Charitable donations up to the limit",
                precision = Precision.CENTS)
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money giftsClaimed;

        /** Line 30300, s. 118(1)(a). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118(1)", name = "Personal credits")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Boolean claimsSpouseAmount;

        /** The province's spouse amount. */
        @StatuteByJurisdiction(by = PersonalTax.Provincial.class, method = "spouseAmount")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Boolean claimsProvincialSpouseAmount;

        /** The separate return of rights or things, s. 70(2). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "70(2)", name = "Rights or things return")
        @Valid
        @Getter(AccessLevel.NONE)
        @JsonProperty
        PersonalTaxRequest.@Nullable RightsOrThingsReturn rightsOrThingsReturn;

        /** What the final return claims beside it, s. 118.93. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.93", name = "Credits in separate returns")
        @Valid
        @Getter(AccessLevel.NONE)
        @JsonProperty
        PersonalTaxRequest.@Nullable SeparateReturnClaims finalReturnClaims;

        /** The year's losses carried back (Form T1A). */
        @Valid
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        T1ALossCarryback lossCarryback;

        public Optional<PersonalTaxRequest.PensionSplitElection> findT1032() {
            return Optional.ofNullable(t1032);
        }

        public Optional<Money> findForeignNonBusinessIncomeTaxDeducted() {
            return Optional.ofNullable(foreignNonBusinessIncomeTaxDeducted);
        }

        public Optional<Money> findForeignTaxCreditClaimed() {
            return Optional.ofNullable(foreignTaxCreditClaimed);
        }

        public Optional<Money> findNetCapitalLossesClaimed() {
            return Optional.ofNullable(netCapitalLossesClaimed);
        }

        public Optional<Money> findNetCapitalLossForYearClaimed() {
            return Optional.ofNullable(netCapitalLossForYearClaimed);
        }

        public Optional<Money> findNonCapitalLossesClaimed() {
            return Optional.ofNullable(nonCapitalLossesClaimed);
        }

        public Optional<Money> findMinimumTaxCarryoverClaimed() {
            return Optional.ofNullable(minimumTaxCarryoverClaimed);
        }

        public Optional<Money> findGiftsClaimed() {
            return Optional.ofNullable(giftsClaimed);
        }

        public Optional<Boolean> findClaimsSpouseAmount() {
            return Optional.ofNullable(claimsSpouseAmount);
        }

        public Optional<Boolean> findClaimsProvincialSpouseAmount() {
            return Optional.ofNullable(claimsProvincialSpouseAmount);
        }

        public Optional<PersonalTaxRequest.RightsOrThingsReturn> findRightsOrThingsReturn() {
            return Optional.ofNullable(rightsOrThingsReturn);
        }

        public Optional<PersonalTaxRequest.SeparateReturnClaims> findFinalReturnClaims() {
            return Optional.ofNullable(finalReturnClaims);
        }

        public Optional<T1ALossCarryback> findLossCarryback() {
            return Optional.ofNullable(lossCarryback);
        }

        /** Whether the field {@code name} (one of {@link #PERSON_FIELDS}) is given. */
        boolean gives(String name) {
            return election(name) != null;
        }

        /** The election the field {@code name} (one of {@link #PERSON_FIELDS}) gives; null, left out or no such field. */
        public @Nullable Object election(String name) {
            return switch (name) {
                case "t1032" -> t1032;
                case "foreignNonBusinessIncomeTaxDeducted" -> foreignNonBusinessIncomeTaxDeducted;
                case "foreignTaxCreditClaimed" -> foreignTaxCreditClaimed;
                case "netCapitalLossesClaimed" -> netCapitalLossesClaimed;
                case "netCapitalLossForYearClaimed" -> netCapitalLossForYearClaimed;
                case "nonCapitalLossesClaimed" -> nonCapitalLossesClaimed;
                case "minimumTaxCarryoverClaimed" -> minimumTaxCarryoverClaimed;
                case "giftsClaimed" -> giftsClaimed;
                case "claimsSpouseAmount" -> claimsSpouseAmount;
                case "claimsProvincialSpouseAmount" -> claimsProvincialSpouseAmount;
                case "rightsOrThingsReturn" -> rightsOrThingsReturn;
                case "finalReturnClaims" -> finalReturnClaims;
                case "lossCarryback" -> lossCarryback;
                default -> null;
            };
        }

        static Person of(PersonalTaxRequest.Taxpayer p) {
            return Person.builder()
                    .id(p.getId())
                    .t1032(p.findT1032().orElse(null))
                    .foreignNonBusinessIncomeTaxDeducted(
                            p.findForeignNonBusinessIncomeTaxDeducted().orElse(null))
                    .foreignTaxCreditClaimed(p.findForeignTaxCreditClaimed().orElse(null))
                    .netCapitalLossesClaimed(p.findNetCapitalLossesClaimed().orElse(null))
                    .netCapitalLossForYearClaimed(
                            p.findNetCapitalLossForYearClaimed().orElse(null))
                    .nonCapitalLossesClaimed(p.findNonCapitalLossesClaimed().orElse(null))
                    .minimumTaxCarryoverClaimed(
                            p.findMinimumTaxCarryoverClaimed().orElse(null))
                    .giftsClaimed(p.findGiftsClaimed().orElse(null))
                    .claimsSpouseAmount(p.findClaimsSpouseAmount().orElse(null))
                    .claimsProvincialSpouseAmount(
                            p.findClaimsProvincialSpouseAmount().orElse(null))
                    .rightsOrThingsReturn(p.findRightsOrThingsReturn().orElse(null))
                    .finalReturnClaims(p.findFinalReturnClaims().orElse(null))
                    .lossCarryback(p.findLossCarryback().orElse(null))
                    .build();
        }

        PersonalTaxRequest.Taxpayer applyTo(PersonalTaxRequest.Taxpayer p) {
            var set = p;
            if (t1032 != null) {
                set = set.withT1032(t1032);
            }
            if (foreignNonBusinessIncomeTaxDeducted != null) {
                set = set.withForeignNonBusinessIncomeTaxDeducted(foreignNonBusinessIncomeTaxDeducted);
            }
            if (foreignTaxCreditClaimed != null) {
                set = set.withForeignTaxCreditClaimed(foreignTaxCreditClaimed);
            }
            if (netCapitalLossesClaimed != null) {
                set = set.withNetCapitalLossesClaimed(netCapitalLossesClaimed);
            }
            if (netCapitalLossForYearClaimed != null) {
                set = set.withNetCapitalLossForYearClaimed(netCapitalLossForYearClaimed);
            }
            if (nonCapitalLossesClaimed != null) {
                set = set.withNonCapitalLossesClaimed(nonCapitalLossesClaimed);
            }
            if (minimumTaxCarryoverClaimed != null) {
                set = set.withMinimumTaxCarryoverClaimed(minimumTaxCarryoverClaimed);
            }
            if (giftsClaimed != null) {
                set = set.withGiftsClaimed(giftsClaimed);
            }
            if (claimsSpouseAmount != null) {
                set = set.withClaimsSpouseAmount(claimsSpouseAmount);
            }
            if (claimsProvincialSpouseAmount != null) {
                set = set.withClaimsProvincialSpouseAmount(claimsProvincialSpouseAmount);
            }
            if (rightsOrThingsReturn != null) {
                set = set.withRightsOrThingsReturn(rightsOrThingsReturn);
            }
            if (finalReturnClaims != null) {
                set = set.withFinalReturnClaims(finalReturnClaims);
            }
            if (lossCarryback != null) {
                set = set.withLossCarryback(lossCarryback);
            }
            return set;
        }
    }

    /**
     * One dependant's, as {@link PersonalTaxRequest.Dependant}'s claims.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Dependant {

        /** Who claims which of their amounts. */
        @Valid
        @Getter(AccessLevel.NONE)
        @JsonProperty
        PersonalTaxRequest.Dependant.@Nullable Claims claims;

        public Optional<PersonalTaxRequest.Dependant.Claims> findClaims() {
            return Optional.ofNullable(claims);
        }

        static Dependant of(PersonalTaxRequest.Dependant d) {
            return Dependant.builder().claims(d.findClaims().orElse(null)).build();
        }

        PersonalTaxRequest.Dependant applyTo(PersonalTaxRequest.Dependant d) {
            return claims == null ? d : d.withClaims(claims);
        }
    }
}
