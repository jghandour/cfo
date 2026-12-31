package com.jagsits.financial.corporate.association;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Identifiable;
import com.jagsits.financial.common.Named;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.affiliation.ValuesGiven;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.validation.UniqueIds;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * A taxation year of corporations and the persons holding their shares, the facts T2 Schedule 9 and ss. 251 and 256
 * ask: the year as periods in which nothing changes, each from its {@code startDate} to the next's, the first on the
 * taxation year's first day. A corporation not in a period doesn't exist in it. Shares of a class no holding places are
 * held by persons at arm's length with everyone the request names, holding nothing else.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@KnownParties
@KnownTrustees
@TaxYearDays
@PeriodsInTheYear
@NoCircularHoldings
public class AssociationRequest {

    @Min(2000)
    @Max(2200)
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Year year;

    /** The first day of the taxation year (T2 line 060); left out with taxYearEnd, January 1 of year. */
    @FormLine(form = Form.T2, line = "060", name = "Tax year start")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate taxYearStart;

    /** The last day of the taxation year (T2 line 061); left out with taxYearStart, December 31 of year. */
    @FormLine(form = Form.T2, line = "061", name = "Tax year-end")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate taxYearEnd;

    @UniqueIds
    @Builder.Default
    List<@NotNull @Valid Individual> individuals = List.of();

    @NotEmpty
    @UniqueIds
    @Builder.Default
    List<@NotNull @Valid Corporation> corporations = List.of();

    /** The trusts holding shares in a period (a holder's id may be one). */
    @UniqueIds
    @Builder.Default
    List<@NotNull @Valid Trust> trusts = List.of();

    @NotEmpty
    @Builder.Default
    List<@NotNull @Valid Period> periods = List.of();

    Optional<Year> findYear() {
        return Optional.ofNullable(year);
    }

    public Optional<LocalDate> findTaxYearStart() {
        return Optional.ofNullable(taxYearStart);
    }

    public Optional<LocalDate> findTaxYearEnd() {
        return Optional.ofNullable(taxYearEnd);
    }

    @JsonIgnore
    public Year getYear() {
        return findYear()
                .or(() -> findTaxYearEnd().map(Year::from))
                .orElseThrow(() -> new IllegalStateException("No year until the calculator fills it in"));
    }

    /** Its taxation year: the days given, else the calendar year's. */
    TaxYear taxYear() {
        var calendar = TaxYear.calendar(getYear());
        return TaxYear.builder()
                .start(findTaxYearStart().orElse(calendar.start()))
                .end(findTaxYearEnd().orElse(calendar.end()))
                .build();
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Individual implements Identifiable<PersonId> {
        @NotNull
        @NotBlank
        PersonId id;

        /** Whether they're under 18 at a time in the year (s. 256(1.3)). Empty: an adult throughout. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.3)", name = "Parent deemed to own shares")
        LocalDate birthDate;

        /** Those whose shares theirs are deemed to be while they're under 18 (s. 256(1.3)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.3)", name = "Parent deemed to own shares")
        @Builder.Default
        List<@NotNull @NotBlank PersonId> parentIds = List.of();

        /**
         * The corporations whose business and affairs they manage without a significant degree of influence by a
         * parent: their shares of these aren't deemed a parent's (s. 256(1.3)'s exception).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.3)", name = "Parent deemed to own shares")
        @Builder.Default
        List<@NotNull @NotBlank CorporationId> independentlyManagedCorporationIds = List.of();

        public Optional<LocalDate> findBirthDate() {
            return Optional.ofNullable(birthDate);
        }
    }

    /**
     * A trust holding shares: each beneficiary deemed to own all of them, or a part (s. 256(1.2)(f)(ii), (iii)), and
     * anyone from whom it received property it holds on s. 75(2)'s terms all of them ((f)(iv)).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Trust implements Identifiable<TrustId> {
        @NotNull
        @NotBlank
        TrustId id;

        /**
         * Those the request names: none, an estate's heirs outside it (its shares then its own alone). One may be
         * another trust of the request (an heir's own estate), the shares deemed this one's deemed its in turn (s.
         * 256(1.2)(f): "owned, or deemed by this subsection to be owned, ... by a trust"), or a corporation of the
         * request, the shares deemed its deemed its shareholders' by value ((d)), the trust's own among them where it
         * holds the corporation's.
         */
        @Builder.Default
        List<@NotNull @Valid Beneficiary> beneficiaries = List.of();

        @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.2)(f)(iv)", name = "Contributor to a s. 75(2) trust")
        @Builder.Default
        List<@NotNull @NotBlank PersonId> contributorIds = List.of();

        /**
         * The individual on whose death the estate or trust arose, it arising only on that death (s. 256(4)(b)): an
         * individual of the request, so that whom they dealt with at arm's length is the request's relationships. Left
         * out, it didn't arise only on a death.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "256(4)", name = "Saving provision")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        PersonId aroseOnDeathOf;

        public Optional<PersonId> findAroseOnDeathOf() {
            return Optional.ofNullable(aroseOnDeathOf);
        }

        /**
         * The proportion of its shares a beneficiary is deemed to own (s. 256(1.2)(f)): all where their share depends
         * on a discretion ((ii)); else their interest's value's ((iii)), one left out an equal share of what the values
         * given leave (a convention: the Act deems no value for it).
         */
        Ratio deemedShare(Beneficiary beneficiary) {
            if (beneficiary.isDiscretionary()) {
                return Ratio.ONE;
            }
            var given = beneficiary.findInterestValue();
            if (given.isPresent()) {
                return Ratio.of(given.get());
            }
            Ratio left = Ratio.ONE;
            int unvalued = 0;
            for (var b : beneficiaries) {
                if (!b.isDiscretionary()) {
                    var value = b.findInterestValue();
                    if (value.isPresent()) {
                        left = left.minus(Ratio.of(value.get()));
                    } else {
                        unvalued++;
                    }
                }
            }
            return left.dividedBy(unvalued);
        }

        /** The interests' values given are shares of all of them: together, at most the whole. */
        // Bean Validation reads it by reflection.
        @SuppressWarnings({"unused", "ConstantValue"})
        @JsonIgnore
        @AssertTrue(message = "the beneficiaries' interestValues add up to more than the whole")
        public boolean isInterestValuesAtMostTheWhole() {
            if (beneficiaries == null) {
                return true;
            }
            Rate total = Rate.ZERO;
            for (var b : beneficiaries) {
                if (b != null && !b.isDiscretionary()) {
                    total = total.plus(b.findInterestValue().orElse(Rate.ZERO));
                }
            }
            return total.compareTo(Rate.ONE) <= 0;
        }

        @Value
        @With
        @Builder(toBuilder = true)
        @Jacksonized
        public static class Beneficiary {
            /** An individual's, a trust's or a corporation's of the request. */
            @NotNull
            @NotBlank
            PartyId id;

            /**
             * Whether their share of the trust's accumulating income or capital depends on the exercise of a
             * discretionary power, so they're deemed to own all its shares. Left out, true.
             */
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "256(1.2)(f)(ii)",
                    name = "Discretionary beneficiary deemed owner")
            @Builder.Default
            boolean discretionary = true;

            /**
             * The fair market value of their beneficial interest as a share of all the beneficial interests in the
             * trust: the proportion of its shares they're deemed to own where their share depends on no discretion.
             * Left out, an equal share with the others left out of what the given ones leave (a convention).
             */
            @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.2)(f)(iii)", name = "Beneficiary deemed owner")
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            @DecimalMin("0")
            @DecimalMax("1")
            Rate interestValue;

            public Optional<Rate> findInterestValue() {
                return Optional.ofNullable(interestValue);
            }
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Corporation implements Named<CorporationId> {
        @NotNull
        @NotBlank
        CorporationId id;

        @FormLine(form = Form.T2_SCHEDULE_9, line = "100", name = "Name")
        @Nullable
        String name;

        /**
         * Whether the corporation elects on T2 Schedule 28 under s. 256(2)(b)(ii) for two corporations associated with
         * it not to be associated with each other for section 125 purposes; its own business limit for the year is then
         * deemed nil. Left out, false.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "256(2)(b)(ii)",
                name = "Corporations associated through a third corporation")
        @Builder.Default
        boolean schedule28Election = false;
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Period {
        @NotNull
        LocalDate startDate;

        /** The individuals connected by blood relationship, marriage, common-law partnership or adoption. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "251(2)", name = "Related persons")
        @Builder.Default
        List<@NotNull @Valid RelatedIndividuals> relatedIndividuals = List.of();

        /**
         * Each corporation's classes and holders in the period, each class's fair market value per share given: s.
         * 256(1.2)(c) deems control by the value of the shares owned, and (d) reaches through a holding corporation by
         * value, so a value left out is refused (one of nil stands).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.2)", name = "Control, etc.")
        @Builder.Default
        List<
                        @NotNull @Valid
                        @ValuesGiven(
                                message = "must be given: s. 256(1.2)(c) deems control by the fair market value of the"
                                        + " shares owned")
                        Shareholdings>
                corporations = List.of();

        /** The individuals who are spouses or common-law partners of each other (s. 251.1(1)(a)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "251.1(1)(a)", name = "Affiliated persons")
        @Builder.Default
        List<@NotNull @Valid Spouses> spouses = List.of();

        /**
         * The trusts' trustees in the period, a trust named at most once: one left out has none in it (a trustee who
         * has died is no longer one, s. 104(1) reading the trust to include its trustees, not those who were).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "104(1)", name = "Reference to trust or estate")
        @Builder.Default
        List<@NotNull @Valid Trustees> trustees = List.of();
    }

    /** A trust's trustees in a period. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Trustees {
        /** A trust of the request. */
        @NotNull
        @NotBlank
        TrustId trustId;

        /**
         * The trustees, executors or administrators having ownership or control of its property, whom a reference to
         * the trust is read to include (s. 104(1)): its own shares are owned by them, together where there are several,
         * as well as deemed its beneficiaries' (s. 256(1.2)(b)(ii), (f)). Each an individual of the request.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "104(1)", name = "Reference to trust or estate")
        // s. 256(4)'s "the same ... trustee" includes the same co-trustees: the singular includes the plural.
        @Statute(act = Act.INTERPRETATION_ACT, section = "33(2)", name = "Number")
        @Builder.Default
        List<@NotNull @NotBlank PartyId> trusteeIds = List.of();
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Spouses {
        @Size(min = 2, max = 2)
        @Builder.Default
        List<@NotNull @NotBlank PersonId> personIds = List.of();
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class RelatedIndividuals {
        @Size(min = 2, max = 2)
        @Builder.Default
        List<@NotNull @NotBlank PersonId> personIds = List.of();
    }
}
