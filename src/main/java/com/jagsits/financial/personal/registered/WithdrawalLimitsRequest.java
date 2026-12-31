package com.jagsits.financial.personal.registered;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.reference.FromFirstStoredYear;
import com.jagsits.financial.common.reference.YearsRead;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * One RRIF's or LIF's year, by "_type": ages are on January 1, the balance is January 1's (in the year the fund is set
 * up, what it was set up with). An empty year is the current one.
 */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode
@ToString
@SuperBuilder(toBuilder = true)
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = WithdrawalLimitsRequest.Rrif.class, name = "RRIF"),
    @JsonSubTypes.Type(value = WithdrawalLimitsRequest.Lif.class, name = "LIF")
})
@FromFirstStoredYear(WithdrawalLimitsCalculator.class)
@FromFirstFactorsYear
public abstract sealed class WithdrawalLimitsRequest implements YearsRead
        permits WithdrawalLimitsRequest.Rrif, WithdrawalLimitsRequest.Lif {

    static final int MONTHS_IN_YEAR = 12;

    /** The oldest age on January 1 the request takes. */
    public static final int MAXIMUM_AGE = 125;

    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Year year;

    @NotNull
    @Min(0)
    @Max(MAXIMUM_AGE)
    Integer age;

    /**
     * The spouse's age, when the minimum is elected on it (the younger spouse's, usually).
     */
    @Min(0)
    @Max(MAXIMUM_AGE)
    @Nullable
    Integer spouseAge;

    @NotNull
    @PositiveOrZero
    @Statute(act = Act.INCOME_TAX_ACT, section = "146.3(1)", name = "RRIF minimum amount")
    Money balance;

    /** s. 146.3(1) "minimum amount": nil in the year the fund is entered into. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "146.3(1)", name = "RRIF minimum amount")
    boolean firstYear;

    /**
     * A qualifying retirement income fund (Income Tax Regulations s. 7308(2)): its carrier has accepted no property
     * after 1992 but from another qualifying fund, so (a) one entered into before 1993 and taking nothing since, or (b)
     * one entered into later wholly from qualifying funds. Its prescribed factors are s. 7308(3)'s.
     */
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "7308(2)", name = "Qualifying retirement income fund")
    boolean qualifyingFund;

    @JsonIgnore
    public abstract Type getType();

    public abstract WithdrawalLimitsRequestBuilder<?, ?> toBuilder();

    /** A LIF's maximum is the year's table (reference/registered/lif); a RRIF's minimum is every year's factor. */
    @Override
    public List<YearRead> yearsRead() {
        if (!(this instanceof Lif)) {
            return List.of();
        }
        return findYear().map(year -> List.of(YearRead.of(year, "year"))).orElse(List.of());
    }

    Optional<Year> findYear() {
        return Optional.ofNullable(year);
    }

    @JsonIgnore
    public Year getYear() {
        return findYear().orElseThrow(() -> new IllegalStateException("No year until the calculator fills it in"));
    }

    /**
     * The age the prescribed factor is read at: the spouse's where the minimum is elected on it.
     */
    int minimumAge() {
        return spouseAge != null ? spouseAge : age;
    }

    public enum Type {
        RRIF,
        LIF
    }

    @Getter
    @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
    @EqualsAndHashCode(callSuper = true)
    @ToString(callSuper = true)
    @SuperBuilder(toBuilder = true)
    @Jacksonized
    public static final class Rrif extends WithdrawalLimitsRequest {

        @JsonIgnore
        @Override
        public Type getType() {
            return Type.RRIF;
        }
    }

    /**
     * Empty: the default jurisdiction (LockedInJurisdiction.DEFAULT), no earnings, firstYearMonths 12, no money from
     * another LIF.
     */
    @Getter
    @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
    @EqualsAndHashCode(callSuper = true)
    @ToString(callSuper = true)
    @SuperBuilder(toBuilder = true)
    @Jacksonized
    @YearEndAge
    @EstablishedYear
    @OneTimeUnlockedOfTransfer
    @FundOfJurisdiction
    public static final class Lif extends WithdrawalLimitsRequest {

        /** The owner's age on December 31 (January 1's, or one more): the annuity runs to the year they reach 90. */
        @NotNull
        @Min(0)
        @Max(MAXIMUM_AGE + 1)
        Integer ageAtYearEnd;

        @NotNull
        @Builder.Default
        LockedInJurisdiction jurisdiction = LockedInJurisdiction.DEFAULT;

        /**
         * The kind of life income fund, as its jurisdiction's legislation names it (GET .../jurisdictions offers each
         * jurisdiction's): where it tells kinds apart, only one may have the one-time unlock, and which other fund's
         * money counts as from another may differ. Left out, the jurisdiction's one kind; where it has more, it must be
         * given with unlocking or with money from another fund at set-up.
         */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        String fund;

        /**
         * Where known: a transferring fund's earnings count only in the year after, where its jurisdiction counts them.
         * Given with firstYear, they agree.
         */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Year yearEstablished;

        /**
         * In the year the fund is set up, the months from then to December 31, a part month counting as one: its
         * maximum is prorated by them.
         */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        @NotNull
        @Min(1)
        @Max(12)
        @Builder.Default
        Integer firstYearMonths = MONTHS_IN_YEAR;

        /**
         * What came into the fund this year, at set-up or after, from the other funds its jurisdiction's legislation
         * names for this rule, as it names them (which kinds, whose, directly or indirectly: the guide gives each
         * jurisdiction's words): its jurisdiction may allow less out of the fund.
         */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money fromAnotherLif = Money.ZERO;

        /**
         * In the year the fund is set up, the part of what it was set up with that came from the other funds its
         * jurisdiction's legislation names for this rule, as it names them for the fund's kind (which kinds, whose,
         * when: the guide gives each jurisdiction's words; money from a fund it doesn't name is not counted here): its
         * jurisdiction may allow less out.
         */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money fromAnotherLifAtSetUp = Money.ZERO;

        /**
         * The fund's investment earnings last year, unrealized gains and losses included, so a loss below zero: where
         * its jurisdiction allows, its maximum is at least that (none in the year it's set up, which had no last year).
         */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        @NotNull
        @Builder.Default
        Money lastYearEarnings = Money.ZERO;

        /**
         * In the year after the fund was set up (yearEstablished) with money moved directly from another life income
         * fund or a locked-in retirement income fund, whoever held it: that fund's investment earnings last year,
         * unrealized gains and losses included (below zero for a loss). Where its jurisdiction allows, the maximum is
         * at least both funds' earnings together.
         */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        @NotNull
        @Builder.Default
        Money lastYearTransferringFundEarnings = Money.ZERO;

        /**
         * Asked for, the response's `unlocking` says how the jurisdiction lets the money out of the account (it
         * may be a LIRA about to become the LIF, with this balance): left out, it isn't worked out.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        Unlocking unlocking;

        @JsonIgnore
        @Override
        public Type getType() {
            return Type.LIF;
        }

        /** The YMPE and the legislation's rules are those of the calendar year the application is signed in. */
        @JsonIgnore
        @AssertTrue(message = "must be in the year")
        @SuppressWarnings("ConstantValue")
        boolean isApplicationInYear() {
            return unlocking == null
                    || unlocking.getApplicationDate() == null
                    || findYear()
                            .map(y -> y.getValue()
                                    == unlocking.getApplicationDate().getYear())
                            .orElse(true);
        }

        Optional<String> findFund() {
            return Optional.ofNullable(fund);
        }

        Optional<Unlocking> findUnlocking() {
            return Optional.ofNullable(unlocking);
        }

        Optional<Year> findYearEstablished() {
            return Optional.ofNullable(yearEstablished);
        }

        boolean isYearAfterEstablished(Year year) {
            return findYearEstablished()
                    .filter(established -> established.plusYears(1).equals(year))
                    .isPresent();
        }

        boolean isPartYearOrFromAnotherLif() {
            return (isFirstYear()
                            && (getFirstYearMonths() < MONTHS_IN_YEAR
                                    || getFromAnotherLifAtSetUp().isPositive()))
                    || getFromAnotherLif().isPositive();
        }
    }

    /** The facts the pension legislation's unlocking rules ask for, on the day the owner signs the application. */
    @Getter
    @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
    @EqualsAndHashCode
    @ToString
    @Builder(toBuilder = true)
    @Jacksonized
    public static final class Unlocking {

        /** The owner's: the age the small-balance test reads is theirs on `applicationDate` (or in its year). */
        @NotNull
        LocalDate birthDate;

        /** The day the owner signs the application to unlock. */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        @NotNull
        LocalDate applicationDate;

        /**
         * A physician licensed in Canada states that the owner has an illness or physical disability that is likely to
         * shorten their life expectancy (the legislation says how much).
         */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        boolean shortenedLifeExpectancyStated;

        /** The day the owner left Canada, when they are a non-resident of it on `applicationDate`. */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate departureFromCanada;

        /**
         * What all of the owner's locked-in accounts under the jurisdiction's legislation hold (this account's balance
         * and the others', LIFs, LRIFs and LIRAs together): the small-balance test is on it, and left out it isn't
         * worked out.
         */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @PositiveOrZero
        @Nullable
        Money lockedInTotal;

        /**
         * The day the assets were transferred into the fund, where they were, the fund established by the transfer:
         * the one-time unlock is only for an application within the legislation's days after it, and where the
         * legislation asks an age, for an owner of that age in its year. Left out, there is none.
         */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate transferredInDate;

        /**
         * The total market value of the assets transferred into the fund, on that day, where the legislation's
         * one-time unlock is a share of it. Left out in the year the fund is set up, the request's balance (what it was
         * set up with); in a later year January 1's balance isn't the transfer, so it is given.
         */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @PositiveOrZero
        @Nullable
        Money transferredIn;

        /**
         * The funds in the fund on `applicationDate`, where the legislation's share is of them rather than of what was
         * transferred in. Left out in the year the fund is set up, the request's balance; in a later year January 1's
         * balance isn't what the fund holds on the application, so it is given.
         */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @PositiveOrZero
        @Nullable
        Money fundsInFund;

        /**
         * What was already withdrawn or transferred out of the fund under the one-time unlocking, in relation to that
         * transfer in. Where the share is of the transfer, it is of all its applications together, so this much less
         * may come out, and transferredIn must be given with it (the balance is already less it); where it is of the
         * funds in the fund, it is one transfer, so none once this is given.
         */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money oneTimeUnlocked = Money.ZERO;

        /**
         * The assets of that transfer came into the fund from another life income fund or a locked-in retirement income
         * fund: where its jurisdiction then denies the one-time unlock of them. Of the transfer the application is for,
         * not of the year's money (fromAnotherLif), which the maximum reads.
         */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        boolean transferredInFromAnotherLif;

        /**
         * That transfer from another life income fund or a locked-in retirement income fund
         * (transferredInFromAnotherLif) was made under family law: an order under the family law statute, a family
         * arbitration award or a domestic contract. Where its jurisdiction then allows the one-time unlock of it after
         * all.
         */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        boolean fromAnotherLifUnderFamilyLaw;

        /**
         * The assets came into the fund from a variable benefit account: where its jurisdiction then denies the unlock.
         */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        boolean fromVariableBenefitAccount;

        /**
         * The assets came into the fund by a transfer its jurisdiction's legislation requires to be into a life income
         * fund alone, not into one of several arrangements it names (its reference file names the provision): where its
         * jurisdiction then denies the unlock.
         */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        boolean fromTransferRequiredIntoLifeIncomeFund;

        /**
         * The earliest date the former member could receive a pension under a plan the money came from, where the
         * legislation starts payments from it; left out, its age stands in.
         */
        @StatuteByJurisdiction(by = LockedInJurisdiction.class)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate earliestPensionDate;

        /** The wages the YMPE follows past its published years (the small-balance test's); empty: the latest stands. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        InflationIndexRequest wages;

        public Optional<Money> findLockedInTotal() {
            return Optional.ofNullable(lockedInTotal);
        }

        public Optional<LocalDate> findTransferredInDate() {
            return Optional.ofNullable(transferredInDate);
        }

        public Optional<Money> findTransferredIn() {
            return Optional.ofNullable(transferredIn);
        }

        public Optional<Money> findFundsInFund() {
            return Optional.ofNullable(fundsInFund);
        }

        public Optional<LocalDate> findEarliestPensionDate() {
            return Optional.ofNullable(earliestPensionDate);
        }

        public Optional<LocalDate> findDepartureFromCanada() {
            return Optional.ofNullable(departureFromCanada);
        }

        public Optional<InflationIndexRequest> findWages() {
            return Optional.ofNullable(wages);
        }
    }
}
