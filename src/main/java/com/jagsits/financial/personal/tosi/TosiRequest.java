package com.jagsits.financial.personal.tosi;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.affiliation.ValuesGiven;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.annotation.JsonSerialize;

/**
 * A specified individual's year of taxable dividends from private corporations (ITA s. 120.4(1) "split income" (a)(i))
 * and the facts each exclusion asks: their own, their spouse's or common-law partner's for the year, and those of a
 * spouse who died (as of their last year), each with the corporations' facts about them.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@KnownCorporations
@DividendDays
@SpouseUnions
@DeathDates
@ContributionDays
@FromFirstPrescribedRateYear
public class TosiRequest {

    @NotNull
    @Min(2000)
    @Max(2200)
    Year year;

    @NotNull
    @Valid
    Individual individual;

    /**
     * Their spouse or common-law partner in the year, the last whose union held in it, with the days it held where it
     * began or ended in it ((1.1)(c)(i): the spouse at the time the amount is received); null when they have none.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    Individual spouse;

    /**
     * Others who were their spouse or common-law partner on some day of the year, each with the days its union held: a
     * married spouse living apart, not divorced, beside a common-law partner, or one whose union ended before the
     * spouse's began.
     */
    @Builder.Default
    List<@NotNull @Valid Individual> otherSpouses = List.of();

    /**
     * One who was their spouse or common-law partner immediately before their death, in an earlier year (a spouse dying
     * in the year is the spouse's or another spouse's deathDate), as of that person's last year; null if none.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    Individual deceasedSpouse;

    @Builder.Default
    List<@NotNull @Valid Corporation> corporations = List.of();

    /**
     * The corporations' facts in the deceased spouse's last year, where it's before the year ((1.1)(c)(ii): as if the
     * amount were included in their income for that year); none: the year's are taken as theirs.
     */
    @Builder.Default
    List<@NotNull @Valid Corporation> deceasedSpouseCorporations = List.of();

    @Builder.Default
    List<@NotNull @Valid Dividend> dividends = List.of();

    public Optional<Individual> findSpouse() {
        return Optional.ofNullable(spouse);
    }

    public Optional<Individual> findDeceasedSpouse() {
        return Optional.ofNullable(deceasedSpouse);
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Individual {

        @NotNull
        PersonId id;

        @NotNull
        LocalDate birthDate;

        /**
         * A deceased spouse's or a person the shares came from: their facts are as of their last year. The individual's
         * or spouse's, dying in the year: when "immediately before the death" falls ("specified individual" (a)(i)).
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate deathDate;

        public Optional<LocalDate> findDeathDate() {
            return Optional.ofNullable(deathDate);
        }

        /**
         * A spouse's: the day they became the individual's spouse or common-law partner, where it's in the year (a
         * marriage's day; a common-law partner's, the day they had cohabited in a conjugal relationship for 12
         * months, or became parents of a child together: s. 248(1) "common-law partner"); null: before the year.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "248(1) \"common-law partner\"", name = "Common-law partner")
        LocalDate unionStartDate;

        /**
         * A spouse's: the day they ceased to be the individual's spouse or common-law partner, where it's in the year:
         * a marriage's divorce (living apart doesn't end one); a common-law partnership's first day apart because of a
         * breakdown, once they've lived apart 90 days (s. 248(1) "common-law partner": the 90 days "includes the
         * particular time"); null: through the year, or their death.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "248(1) \"common-law partner\"", name = "Common-law partner")
        LocalDate unionEndDate;

        public Optional<LocalDate> findUnionStartDate() {
            return Optional.ofNullable(unionStartDate);
        }

        public Optional<LocalDate> findUnionEndDate() {
            return Optional.ofNullable(unionEndDate);
        }

        /** A spouse's union holds on the day: begun by it, not ended by it, and they're alive on it. */
        public boolean unionHoldsOn(LocalDate day) {
            return findUnionStartDate().filter(day::isBefore).isEmpty()
                    && findUnionEndDate().filter(end -> !day.isBefore(end)).isEmpty()
                    && findDeathDate().filter(day::isAfter).isEmpty();
        }

        /** A spouse's union held immediately before their death ((1.1)(c)(ii)). */
        public boolean unionHeldAtDeath(LocalDate death) {
            return findUnionStartDate().filter(death::isBefore).isEmpty()
                    && findUnionEndDate().filter(end -> !death.isBefore(end)).isEmpty();
        }

        /**
         * The individuals related to them at any time in the year (s. 251(2), as the association calculator's
         * relatedIndividuals give it) and resident in Canada: their source individuals. A spouse living apart at the
         * year end because of a breakdown isn't (s. 120.4(1.1)(e)).
         */
        @Builder.Default
        List<@NotNull PersonId> sourceIndividuals = List.of();

        /** What they do and hold in each corporation that pays them; none: nothing. */
        @Builder.Default
        List<@NotNull @Valid Holding> holdings = List.of();

        /** Enrolled full-time at a post-secondary institution in the year ("excluded amount" (a)(ii)(A)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"excluded amount\"", name = "Excluded amounts")
        boolean fullTimeStudent;

        /** One for whom the disability amount (s. 118.3) may be deducted for the year ((a)(ii)(B)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.3(1)", name = "Credit for mental or physical impairment")
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"excluded amount\"", name = "Excluded amounts")
        boolean disabilityAmount;

        /**
         * Not resident in Canada at the end of the year or, dying in it, immediately before the death: not a specified
         * individual, so none of their income is split income ("specified individual" (a)), and, a spouse, they have no
         * related business: every amount is excluded for them ((1.1)(c), "excluded amount" (e)(i)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"specified individual\"", name = "Specified individual")
        boolean notResidentInCanada;

        /**
         * Not 17 before the year and no parent of theirs resident in Canada at any time in it: not a specified
         * individual ("specified individual" (b)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"specified individual\"", name = "Specified individual")
        boolean noParentResidentInCanada;
    }

    /** Property contributed in support of the business ("safe harbour capital return"'s C and D). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Contribution {

        /** Its fair market value when contributed. */
        @NotNull
        @PositiveOrZero
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"excluded amount\"", name = "Excluded amounts")
        Money value;

        /** The days in the year it's used in support of the business and not returned to the individual. */
        @Min(0)
        @Max(366)
        int daysUsed;
    }

    /** An individual's facts in one corporation. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Holding {

        @NotNull
        CorporationId corporationId;

        /**
         * The hours they work in its business, on average a week, in the part of the year it operates: 20 or more is
         * actively engaged on a regular, continuous and substantial basis (s. 120.4(1.1)(a)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1.1)(a)", name = "Actively engaged by hours")
        @NotNull
        @PositiveOrZero
        BigDecimal averageWeeklyHours;

        /** The earlier taxation years (any, not only consecutive) they averaged 20 hours or more in its business. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1.1)(a)", name = "Actively engaged by hours")
        @PositiveOrZero
        int priorYearsActivelyEngaged;

        /**
         * Of the votes at an annual meeting, the part their shares give, immediately before the dividend: read where
         * shareholdings is left out.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @DecimalMin("0")
        @DecimalMax("1")
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"excluded shares\"", name = "Excluded shares")
        @JsonSerialize(using = Rate.Exact.class)
        Rate votes;

        /**
         * Of the fair market value of all its issued shares, the part their shares have: read where shareholdings is
         * left out.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @DecimalMin("0")
        @DecimalMax("1")
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"excluded shares\"", name = "Excluded shares")
        @JsonSerialize(using = Rate.Exact.class)
        Rate value;

        /**
         * Its share classes and who holds them immediately before the dividend: given, the calculator works "excluded
         * shares" (b) from them, the shares the individual owns of the votes and of the fair market value of all its
         * issued shares (each class's value per share its own, required: a value left out is refused, one of nil
         * stands), exactly; votes and value then aren't read.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"excluded shares\"", name = "Excluded shares")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Valid
        @ValuesGiven(
                message = "must be given: \"excluded shares\" (b)(ii) compares the fair market value of the shares"
                        + " owned with that of all the issued shares")
        Shareholdings shareholdings;

        /** What they contributed in support of the business, for the 18-to-24 safe harbour ((f)(i)). */
        @Builder.Default
        List<@NotNull @Valid Contribution> contributions = List.of();

        /**
         * From 17 to 24 before the year, a reasonable return having regard only to their contributions of arm's length
         * capital ((f)(ii)): a judgment the law leaves to the facts, so given; null: none.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @PositiveOrZero
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"excluded amount\"", name = "Excluded amounts")
        Money reasonableReturnOnArmsLengthCapital;

        /**
         * From 24 before the year, a reasonable return having regard to the work, property, risks and amounts paid of
         * them and each source individual ((g)(ii), "reasonable return"): given; null: none.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @PositiveOrZero
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"excluded amount\"", name = "Excluded amounts")
        Money reasonableReturn;

        public Optional<Rate> findVotes() {
            return Optional.ofNullable(votes);
        }

        public Optional<Rate> findValue() {
            return Optional.ofNullable(value);
        }

        public Optional<Shareholdings> findShareholdings() {
            return Optional.ofNullable(shareholdings);
        }

        /** "Excluded shares" (b) is read from the shareholdings, or from both votes and value. */
        // Bean Validation reads it by reflection.
        @SuppressWarnings("unused")
        @JsonIgnore
        @AssertTrue(message = "a holding gives its shareholdings, or both votes and value")
        public boolean isSharesGiven() {
            return shareholdings != null || (votes != null && value != null);
        }

        public Optional<Money> findReasonableReturnOnArmsLengthCapital() {
            return Optional.ofNullable(reasonableReturnOnArmsLengthCapital);
        }

        public Optional<Money> findReasonableReturn() {
            return Optional.ofNullable(reasonableReturn);
        }
    }

    /** A corporation's facts for the year (s. 120.4(1) "excluded shares" (a), (c), "related business" (a)(ii), (c)). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Corporation {

        @NotNull
        CorporationId id;

        /**
         * 90% or more of its business income for its last taxation year was from the provision of services: the test's
         * result, read where taxationYears gives none.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"excluded shares\"", name = "Excluded shares")
        boolean servicesIncome;

        /**
         * Its taxation years' business income, each by its end, for "excluded shares" (a)(i) worked from them: the last
         * that ends before a dividend is received (or, with none, the one that includes that day). Given, from the last
         * ended before the year; none: servicesIncome is read.
         */
        @Builder.Default
        List<@NotNull @Valid TaxationYear> taxationYears = List.of();

        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"excluded shares\"", name = "Excluded shares")
        boolean professionalCorporation;

        /**
         * All or substantially all of its income for "excluded shares" (a)(i)'s taxation year isn't from related
         * businesses other than its own ((c)): read where that taxation year, given, doesn't say.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"excluded shares\"", name = "Excluded shares")
        boolean ownBusinessIncome;

        /** It carries on a business in the year: one its dividends, or those of a corporation holding it, derive from. */
        boolean carriesOnBusiness;

        /** Who holds its shares, each with their part of the fair market value of all its issued shares. */
        @Builder.Default
        List<@NotNull @Valid Shareholder> shareholders = List.of();

        /** The individuals actively engaged on a regular basis in its business at any time in the year ((a)(ii)). */
        @Builder.Default
        List<@NotNull PersonId> activelyEngaged = List.of();
    }

    /**
     * A taxation year's business income, gross (revenue before expenses, every business of the corporation together,
     * no capital gains: CRA's gross business income test), and the part from the provision of services: goods sold
     * apart from the services, or the materials of a contract, aren't; goods used or consumed in providing them are.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class TaxationYear {

        /** The last day of the taxation year. */
        @NotNull
        LocalDate end;

        @NotNull
        @PositiveOrZero
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"excluded shares\"", name = "Excluded shares")
        Money businessIncome;

        @NotNull
        @PositiveOrZero
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"excluded shares\"", name = "Excluded shares")
        Money fromServices;

        /**
         * All or substantially all of the corporation's income for this taxation year isn't derived from related
         * businesses other than its own ("excluded shares" (c), "the relevant taxation year in subparagraph (a)(i)");
         * null: the corporation's ownBusinessIncome.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"excluded shares\"", name = "Excluded shares")
        Boolean ownBusinessIncome;

        public Optional<Boolean> findOwnBusinessIncome() {
            return Optional.ofNullable(ownBusinessIncome);
        }

        /** Less than this share of the business income was from the provision of services ("excluded shares" (a)(i)). */
        public boolean lessThanFromServices(Rate share) {
            return fromServices.toWorking().isLessThan(businessIncome.times(share));
        }

        // Bean Validation reads it by reflection.
        @SuppressWarnings({"unused", "ConstantValue"})
        @JsonIgnore
        @AssertTrue(message = "is more than the businessIncome")
        public boolean isFromServicesWithinBusinessIncome() {
            return fromServices == null || businessIncome == null || fromServices.compareTo(businessIncome) <= 0;
        }
    }

    /** A holder of a corporation's shares: an individual or another corporation of the request. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @OneHolder
    public static class Shareholder {

        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        PersonId personId;

        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        CorporationId corporationId;

        /** Of the fair market value of all the corporation's issued shares, the part theirs have. */
        @NotNull
        @DecimalMin("0")
        @DecimalMax("1")
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"excluded shares\"", name = "Excluded shares")
        @JsonSerialize(using = Rate.Exact.class)
        Rate value;

        /** The first day they hold these shares; null: from before the year. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate fromDate;

        /** The last day they hold them; null: through the year's end. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate toDate;

        public Optional<PersonId> findPersonId() {
            return Optional.ofNullable(personId);
        }

        public Optional<LocalDate> findFromDate() {
            return Optional.ofNullable(fromDate);
        }

        public Optional<LocalDate> findToDate() {
            return Optional.ofNullable(toDate);
        }

        /** They hold the shares on the day. */
        public boolean heldOn(LocalDate day) {
            return findFromDate().filter(day::isBefore).isEmpty()
                    && findToDate().filter(day::isAfter).isEmpty();
        }

        public Optional<CorporationId> findCorporationId() {
            return Optional.ofNullable(corporationId);
        }
    }

    /** A taxable dividend the individual received on a corporation's shares, as included in their income. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Dividend {

        @NotNull
        CorporationId corporationId;

        /** Grossed up: the amount included in income. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"split income\"", name = "Split income")
        @NotNull
        @PositiveOrZero
        Money taxableAmount;

        /**
         * On shares acquired as a consequence of the death of this individual (s. 120.4(1.1)(b)): their facts as of
         * their last taxation year, the year of the death (its deathDate): each holding's priorYearsActivelyEngaged the
         * years before it, its averageWeeklyHours that year's, over the part of it the business operates, the weeks
         * after the death at none; null otherwise.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        Individual inheritedFrom;

        /** The person they came from was the individual's parent ("excluded amount" (a)(i)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1.1)(b)", name = "Property acquired on a death")
        boolean inheritedFromParent;

        /**
         * The day it's received, in the year: the excluded shares' taxation year is the last ended before it, and a
         * spouse's exclusion ((1.1)(c)(i)) is the spouse's whose union holds on it. Needed only where one of the
         * corporation's taxation years given ends in the year before December 31, or a spouse's union begins or ends in
         * the year; null: any day.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate receivedOn;

        /**
         * The parts of it derived from the business of each corporation named ("excluded amount" (e): an amount is
         * excluded "to the extent" it isn't derived from a related business or is derived from an excluded business),
         * any corporation of the request: the payer's or one it holds, directly or through others, or one whose
         * business the payer supplies property or services to, or in support of ((1.1)(d)(i)(A)); what they leave is
         * derived from no business. None given: all of it derived from every business of the payer and of those it
         * holds, and from no business it supplies.
         */
        @Builder.Default
        List<@NotNull @Valid DerivedFrom> derivedFrom = List.of();

        public Optional<LocalDate> findReceivedOn() {
            return Optional.ofNullable(receivedOn);
        }

        public Optional<Individual> findInheritedFrom() {
            return Optional.ofNullable(inheritedFrom);
        }

        // Bean Validation reads it by reflection.
        @SuppressWarnings({"unused", "ConstantValue"})
        @JsonIgnore
        @AssertTrue(message = "derivedFrom's parts total more than 1")
        public boolean isDerivedFromWithinTheWhole() {
            if (derivedFrom == null) {
                return true;
            }
            BigDecimal total = BigDecimal.ZERO;
            for (var part : derivedFrom) {
                if (part != null && part.getPart() != null) {
                    total = total.add(part.getPart().value());
                }
            }
            return total.compareTo(BigDecimal.ONE) <= 0;
        }
    }

    /** The part of a dividend derived from one corporation's business. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class DerivedFrom {

        @NotNull
        CorporationId corporationId;

        /** Of the dividend's taxable amount. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1.1)(d)", name = "Amounts derived from a business")
        @NotNull
        @DecimalMin("0")
        @DecimalMax("1")
        @JsonSerialize(using = Rate.Exact.class)
        Rate part;
    }
}
