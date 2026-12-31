package com.jagsits.financial.capital;

import static com.jagsits.financial.common.form.Form.T2;
import static com.jagsits.financial.common.form.Form.T2_SCHEDULE_6;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.affiliation.WindingUpIntoParent;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.validation.UniqueIds;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.Value;
import lombok.With;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * Capital property held by a household's people, corporations and trusts and their registered plans, and their trades
 * of it, for the loss rules: s. 54 "superficial loss" with s. 40(2)(g)(i) and 53(1)(f) for a person, s. 40(3.3) and
 * (3.4) for a corporation, s. 251.1's affiliated persons, and a parent continuing its wound-up subsidiary (s.
 * 88(1)(e.2), 87(2)(g.3)). The same security in every account is identical property (a debtor's obligations by s.
 * 248(12)); a holder's units of it are one pool (s. 47(1)).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@KnownCapitalPropertyReferences
public class CapitalPropertyRequest {

    @Builder.Default
    @NotNull
    List<@NotNull @Valid Person> people = List.of();

    @Builder.Default
    @NotNull
    List<@NotNull @Valid Corporation> corporations = List.of();

    /**
     * The household's personal trusts holding property in its accounts (a family, alter ego or joint partner trust):
     * what one acquires and owns is an affiliated person's where s. 251.1(1)(g) makes it one, and a superficial loss's
     * cost goes to its units (s. 53(1)(f)); its own loss is suspended as a corporation's (s. 40(3.3)(a), (3.4)).
     */
    @Builder.Default
    List<@NotNull @Valid Trust> trusts = List.of();

    @Builder.Default
    @NotNull
    List<@NotNull @Valid Account> accounts = List.of();

    /**
     * What each security is, for the form section its dispositions go in (T1 Schedule 3's Part 3, T2 Schedule 6's
     * parts); a security not listed is reported as shares.
     */
    @Builder.Default
    List<@NotNull @Valid Property> properties = List.of();

    /** What an account held of a security at the end of a day, as its statement shows: the first its opening. */
    @Builder.Default
    @NotNull
    List<@NotNull @Valid Holding> holdings = List.of();

    /** In time order; a day's in the order made. */
    @Builder.Default
    @NotNull
    List<@NotNull @Valid Trade> trades = List.of();

    /**
     * What a return of capital took past a property's cost base: a gain from its disposition (s. 40(3)), the cost base
     * then nil; no units move.
     */
    @Builder.Default
    List<@NotNull @Valid DeemedGain> deemedGains = List.of();

    /**
     * s. 251.1(1)'s facts, a year's holding all year but for a person's death (their date of death); a year not given
     * takes the nearest earlier one's.
     */
    @Builder.Default
    @NotNull
    List<@NotNull @Valid YearAffiliations> affiliations = List.of();

    @Builder.Default
    @NotNull
    List<@NotNull @Valid WindingUp> windingUps = List.of();

    /**
     * A corporation's or a trust's losses s. 40(3.4) suspended before the first trade, not yet realized: carried in, or
     * as an earlier response's states left them.
     */
    @Builder.Default
    @NotNull
    List<@NotNull @Valid SuspendedLoss> suspendedLosses = List.of();

    /**
     * The days at whose end each suspended loss's state is given (the response's states), to be the next request's
     * opening: worked out from the trades given, a day's state is known only once they reach 30 days past it, so none
     * is later than 30 days before thirtyDayPeriodsEndingBy (a later one would open a request that never tests a period
     * begun by then).
     */
    @Builder.Default
    List<@NotNull LocalDate> statesOn = List.of();

    /**
     * The days at whose end each suspended loss's affiliated owners are given (the response's affiliatedOwners), as on
     * each of statesOn: who owns what would keep a period beginning the next day from realizing it is a fact of the
     * day's holdings, known with its trades, whatever the trades known after.
     */
    @Builder.Default
    List<@NotNull LocalDate> affiliatedOwnersOn = List.of();

    /**
     * The day an earlier request worked the losses out to, its suspended losses as it left them: a disposition on
     * or before it only moves units.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate lossesWorkedOutThrough;

    public Optional<LocalDate> findLossesWorkedOutThrough() {
        return Optional.ofNullable(lossesWorkedOutThrough);
    }

    /**
     * The last day the trades given are known to: whether a suspended loss is realized at the beginning of a 30-day
     * period (s. 40(3.4)(b)(i)) turns on what is owned throughout it, which a trade after this day may change, so only
     * a 30-day period ending on or before it is tested, and nothing is realized from the first that isn't: not even
     * by a winding-up given ((v)(B)), nor by one after this day, since which time is "the first" of (b)'s isn't known
     * yet. Left out, the trades given are all there are, and every period is tested.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(b)", name = "Loss on certain properties")
    LocalDate thirtyDayPeriodsEndingBy;

    public Optional<LocalDate> findThirtyDayPeriodsEndingBy() {
        return Optional.ofNullable(thirtyDayPeriodsEndingBy);
    }

    /** The last day of the trust's taxation year that includes the day (Trust.taxYearEndOf). */
    LocalDate taxYearEndOf(TrustId trust, LocalDate day) {
        return trusts.stream()
                .filter(t -> t.getId().equals(trust))
                .findFirst()
                .orElseThrow()
                .taxYearEndOf(day);
    }

    /** The last day of the corporation's taxation year that includes the day (Corporation.taxYearEndOf). */
    LocalDate taxYearEndOf(CorporationId corporation, LocalDate day) {
        return corporations.stream()
                .filter(c -> c.getId().equals(corporation))
                .findFirst()
                .orElseThrow()
                .taxYearEndOf(day);
    }

    /** The party's date of death, where it is a person of the request who has one. */
    @SuppressWarnings("ConstantValue")
    @Nullable
    LocalDate dateOfDeathOf(@Nullable PartyId party) {
        return people.stream()
                .filter(p -> p != null && party != null && party.equals(p.getId()))
                .findFirst()
                .flatMap(Person::findDateOfDeath)
                .orElse(null);
    }

    /**
     * Who died first of a day's deaths, by each account's chain of takers as the request gives it: a taker at one death
     * dies after it (s. 70(5)(b): it acquires the property "at the time of the death"), so the chains order the deaths
     * they pass at on one day.
     */
    @SuppressWarnings("ConstantValue")
    SameDayDeaths sameDayDeathsAsGiven() {
        var sameDay = new SameDayDeaths();
        for (var a : accounts) {
            if (a == null || a.getAcquiredAtLaterDeaths() == null) {
                continue;
            }
            PartyId before = a.getOwnerId();
            for (var death : a.getAcquiredAtLaterDeaths()) {
                if (death == null) {
                    continue;
                }
                PartyId deceased = death.getDeceasedId();
                LocalDate previous = dateOfDeathOf(before);
                if (before != null
                        && deceased != null
                        && previous != null
                        && previous.equals(dateOfDeathOf(deceased))) {
                    sameDay.add(before, deceased);
                }
                before = deceased;
            }
        }
        return sameDay;
    }

    /** Each taxed account's chain of takers dying on one day, in its order, once the request is valid. */
    SameDayDeaths sameDayDeaths() {
        var deaths = new HashMap<PersonId, LocalDate>();
        people.forEach(p -> p.findDateOfDeath().ifPresent(d -> deaths.put(p.getId(), d)));
        var order = new SameDayDeaths();
        for (Account a : accounts) {
            var passings = a.passings();
            for (int i = 1; i < passings.size(); i++) {
                PersonId first = passings.get(i - 1).getDeceasedId();
                PersonId then = passings.get(i).getDeceasedId();
                LocalDate day = deaths.get(first);
                if (day != null && day.equals(deaths.get(then))) {
                    order.add(first, then);
                }
            }
        }
        return order;
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Person {
        @NotNull
        PersonId id;

        /**
         * The T1 final return's date of death: from then no one is affiliated with them (s. 251.1(1)), and they own
         * nothing, their capital property disposed of immediately before the death and acquired at it by whoever takes
         * it (s. 70(5)(a), (b)); read at the day's end, after its trades.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
        LocalDate dateOfDeath;

        public Optional<LocalDate> findDateOfDeath() {
            return Optional.ofNullable(dateOfDeath);
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Corporation {
        @NotNull
        CorporationId id;

        /**
         * The month and day each of the corporation's taxation years ends (T2 line 061, s. 249(1)(a)); left out,
         * December 31. A February 29 end is February's last day every year, a February 28 one the 28th every year.
         */
        @FormLine(form = T2, line = "061", name = "Tax year-end")
        @Statute(act = Act.INCOME_TAX_ACT, section = "249(1)", name = "Definition of taxation year")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        MonthDay taxYearEnd;

        public Optional<MonthDay> findTaxYearEnd() {
            return Optional.ofNullable(taxYearEnd);
        }

        /** The last day of the corporation's taxation year that includes {@code day}. */
        LocalDate taxYearEndOf(LocalDate day) {
            var taxYear = taxYearEnd == null ? TaxYear.calendar(Year.from(day)) : TaxYear.containing(day, taxYearEnd);
            return taxYear.end();
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Trust {
        @NotNull
        TrustId id;

        /**
         * The T3's "Did the lifetime beneficiary under the trust die in the year?": the death s. 104(4)(a), (a.1) or
         * (a.4) fixes for a spousal or common-law partner, joint or alter ego trust. Its taxation year ends at the end
         * of that day and a new one begins immediately after (s. 104(13.4)(a)), each with its own Schedule 1. Left out,
         * none.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "104(13.4)(a)",
                name = "Death of beneficiary — spousal and similar trusts")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate lifetimeBeneficiaryDateOfDeath;

        public Optional<LocalDate> findLifetimeBeneficiaryDateOfDeath() {
            return Optional.ofNullable(lifetimeBeneficiaryDateOfDeath);
        }

        /**
         * The T3's type of trust: the individual's graduated rate estate (s. 248(1) "graduated rate estate"), whose
         * dispositions of shares acquired as a consequence of the death may take s. 112(3.2)(a)(iii)
         * (Disposition.capitalGainAtDeath).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        boolean graduatedRateEstate;

        /**
         * The last day of its taxation year that includes the day: the lifetime beneficiary's death where it falls in
         * the calendar year on or after it (s. 104(13.4)(a)), else December 31.
         */
        LocalDate taxYearEndOf(LocalDate day) {
            return findLifetimeBeneficiaryDateOfDeath()
                    .filter(death -> death.getYear() == day.getYear() && !day.isAfter(death))
                    .orElseGet(() -> Years.lastDay(Year.from(day)));
        }
    }

    /** A gain s. 40(3) deems from a disposition of a property: its cost base went below nil. */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class DeemedGain {
        @NotNull
        AccountId accountId;

        @NotBlank
        String security;

        @NotNull
        @Statute(act = Act.INCOME_TAX_ACT, section = "40(3)", name = "Negative adjusted cost base")
        LocalDate date;

        @Statute(act = Act.INCOME_TAX_ACT, section = "40(3)", name = "Negative adjusted cost base")
        @NotNull
        @PositiveOrZero
        Money amount;
    }

    /**
     * Whose property an account holds: its owner's (a person, a corporation or a trust of the request), or, registered
     * (an RRSP, a RRIF, a LIF, a TFSA), the plan's trust's, the owner its majority-interest beneficiary and only
     * contributor (s. 251.1(1)(g), (h)): its acquisitions are an affiliated person's, its own losses no taxpayer's.
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Account {
        @NotNull
        AccountId id;

        @NotNull
        PartyId ownerId;

        boolean registered;

        /**
         * Who takes its property at its owner's death (s. 70(5)(b), 70(6)): a person or a trust of the request, the
         * owner a person with a date of death. From the end of that day it's theirs, and its units then are what they
         * acquired at the death; a disposition deemed at the death moves none (the property disposed of immediately
         * before it is the property they acquire). A registered plan's property is its trust's, not the owner's.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "70(5)(b)",
                name = "Person who acquires the property as a consequence of the death")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        PartyId acquiredAtDeathById;

        /**
         * Who takes it at each later death, in time order: the one who took it at the death before dies too, and what
         * they took passes again (s. 70(5)(b), 70(6) at that death), so each entry's deceased the one before's taker, a
         * person of the request dying no earlier: the same day, later than the death before (it took the property "at
         * the time of the death"), the chains ordering a day's deaths. On a day it passes at several, its deemed
         * dispositions of a security are in the order of those deaths.
         */
        @Builder.Default
        List<@NotNull @Valid LaterDeath> acquiredAtLaterDeaths = List.of();

        public Optional<PartyId> findAcquiredAtDeathById() {
            return Optional.ofNullable(acquiredAtDeathById);
        }

        /**
         * Each death a taxed account passes at, in time order: its owner's to whoever takes it, then each later death of
         * the one who took it before; a registered plan's, none (its property its trust's).
         */
        List<LaterDeath> passings() {
            if (isRegistered() || findAcquiredAtDeathById().isEmpty()) {
                return List.of();
            }
            var passings = new ArrayList<LaterDeath>();
            getOwnerId()
                    .findPerson()
                    .ifPresent(owner -> passings.add(LaterDeath.builder()
                            .deceasedId(owner)
                            .acquiredById(findAcquiredAtDeathById().orElseThrow())
                            .build()));
            passings.addAll(getAcquiredAtLaterDeaths());
            return passings;
        }
    }

    /** An account passing again at the death of the one who took it at an earlier death. */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class LaterDeath {
        /** Who took it at the death before and now dies. */
        @NotNull
        PersonId deceasedId;

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "70(5)(b)",
                name = "Person who acquires the property as a consequence of the death")
        @NotNull
        PartyId acquiredById;
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Property {
        @NotBlank
        String security;

        @NotNull
        Property.Type type;

        /**
         * A share (T1 Schedule 3's publicly traded shares, mutual fund units and other shares; T2 Schedule 6 Part 1), a
         * unit of a mutual fund trust (Schedule 3's same section; Schedule 6 Part 4, other properties) or a bond
         * (Schedule 3's bonds, debentures and promissory notes; Schedule 6 Part 3).
         */
        public enum Type {
            SHARE,
            MUTUAL_FUND_UNIT,
            BOND
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Holding {
        @NotNull
        AccountId accountId;

        @NotBlank
        String security;

        @NotNull
        LocalDate date;

        @NotNull
        @PositiveOrZero
        BigDecimal units;
    }

    /** An acquisition or a disposition of units of a security in an account, by "_type". */
    @Getter
    @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
    @EqualsAndHashCode
    @ToString
    @SuperBuilder(toBuilder = true)
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    @JsonSubTypes({
        @JsonSubTypes.Type(value = Acquisition.class, name = "ACQUISITION"),
        @JsonSubTypes.Type(value = Disposition.class, name = "DISPOSITION")
    })
    public abstract static sealed class Trade permits Acquisition, Disposition {

        @NotNull
        LocalDate date;

        @NotNull
        AccountId accountId;

        /** The same security in every account is identical property: a debtor's obligations by s. 248(12). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "248(12)", name = "Identical properties")
        @NotBlank
        String security;

        @NotNull
        @Positive
        BigDecimal units;

        @JsonIgnore
        public abstract Trade.Type getType();

        public abstract TradeBuilder<?, ?> toBuilder();

        public enum Type {
            ACQUISITION,
            DISPOSITION
        }
    }

    @Getter
    @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
    @EqualsAndHashCode(callSuper = true)
    @ToString(callSuper = true)
    @SuperBuilder(toBuilder = true)
    @Jacksonized
    public static final class Acquisition extends Trade {

        @Override
        public Trade.Type getType() {
            return Trade.Type.ACQUISITION;
        }
    }

    /**
     * Its proceeds, adjusted cost base and outlays as the owner's records give them (Schedule 3's columns, Schedule 6's
     * lines); a superficial loss of the request adds to no cost base given here.
     */
    @Getter
    @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
    @EqualsAndHashCode(callSuper = true)
    @ToString(callSuper = true)
    @SuperBuilder(toBuilder = true)
    @Jacksonized
    public static final class Disposition extends Trade {

        // At the cent: the sale as the records have it; Schedule 6 writes it in dollars.
        @FormLine(form = T2_SCHEDULE_6, line = "120", name = "Proceeds of disposition", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        Money proceeds;

        // At the cent: the sale as the records have it; Schedule 6 writes it in dollars.
        @FormLine(form = T2_SCHEDULE_6, line = "130", name = "Adjusted cost base", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        Money adjustedCostBase;

        // At the cent: the sale as the records have it; Schedule 6 writes it in dollars.
        @FormLine(
                form = T2_SCHEDULE_6,
                line = "140",
                name = "Outlays and expenses from disposition",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @lombok.Builder.Default
        Money outlays = Money.ZERO;

        /**
         * Deemed by s. 70 at a person's death, or by s. 104(4) for a trust: never a superficial loss nor a suspended one
         * (s. 54 (c), s. 40(3.3)(a)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
        @Statute(act = Act.INCOME_TAX_ACT, section = "104(4)", name = "Deemed disposition by trust")
        boolean atDeath;

        /**
         * The dividends the owner received on the shares disposed of, which s. 112(3) takes off a loss on them: a
         * person's capital dividends, no more than the loss less their taxable dividends ((a)); a corporation's taxable
         * dividends deductible under s. 112, capital dividends and life insurance capital dividends ((b)). A personal
         * trust's take s. 112(3.2) (or (3.3)) instead: its capital dividends past its taxable dividends kept or
         * designated to individuals ((a)), and those designated to a corporation, partnership or trust ((b)). Only on
         * a share; never a registered plan's.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        @Builder.Default
        List<@NotNull @Valid DividendReceived> dividendsReceived = List.of();

        /**
         * A trust's shares acquired because of s. 104(4) at an earlier day's end: the trust's capital gain on them from
         * that day's deemed disposition (nil where it gave a loss). Given, s. 112(3.3) applies in place of (3.2), the
         * dividends given those received after that day; left out, (3.2). A trust's alone.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.3)", name = "Loss on share held by trust — special cases")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @PositiveOrZero
        Money deemedDispositionGain;

        public Optional<Money> findDeemedDispositionGain() {
            return Optional.ofNullable(deemedDispositionGain);
        }

        /**
         * A graduated rate estate's shares acquired as a consequence of the individual's death, disposed of in its first
         * three taxation years: the individual's capital gain from their disposition immediately before the death (s.
         * 70(5); nil where it gave a loss). Half the lesser of the loss and it comes off (a) (s. 112(3.2)(a)(iii)). Left
         * out, (iii) is nil. Never with deemedDispositionGain: (3.3) applies notwithstanding (3.2).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @PositiveOrZero
        Money capitalGainAtDeath;

        public Optional<Money> findCapitalGainAtDeath() {
            return Optional.ofNullable(capitalGainAtDeath);
        }

        @Override
        public Trade.Type getType() {
            return Trade.Type.DISPOSITION;
        }

        // Bean Validation reads it by reflection, through @AssertTrue.
        @SuppressWarnings({"unused", "ConstantValue"})
        @JsonIgnore
        @AssertTrue(message = "the shares a dividend was received on can't be acquired after their disposition")
        public boolean isOwnedSinceNotAfterTheDisposition() {
            return dividendsReceived == null
                    || getDate() == null
                    || dividendsReceived.stream()
                            .allMatch(d -> d == null
                                    || d.findOwnedSince()
                                            .filter(since -> since.isAfter(getDate()))
                                            .isEmpty());
        }
    }

    /**
     * A dividend received on shares before their disposition (s. 112(3)), with s. 112(6.1)'s and (3.01)(a)'s facts of
     * it.
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class DividendReceived {
        @NotNull
        DividendReceived.Kind kind;

        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
        @NotNull
        @PositiveOrZero
        Money amount;

        /**
         * A corporation's taxable dividend: the part of it deductible under s. 112 (or s. 115(1), 138(6)) in computing
         * its taxable income, which s. 112(3)(b)(i) counts. Left out, all of it (s. 112(1) deducts the whole of a
         * taxable dividend from a taxable Canadian corporation). A person's isn't read: (a)(ii) takes the whole.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @PositiveOrZero
        Money deductibleUnderSection112;

        /**
         * Received under s. 84(3) (a redemption, acquisition or cancellation of shares): a qualified dividend (s.
         * 112(6.1)) only if a person received it, a corporation received it while a private corporation from another
         * private corporation (paidByAPrivateCorporation), or a trust received it or designated it as (b)(iii) says;
         * one that isn't qualified s. 112(3.01) never leaves out.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(6.1)", name = "Interpretation — qualified dividend")
        boolean receivedUnderSubsection84_3;

        /**
         * A corporation's s. 84(3) dividend, received while it was a private corporation, paid by another private
         * corporation (s. 112(6.1)(b)(ii)). A corporation's alone: a trust's designated dividend gives (b)(iii)(B)(II)'s
         * facts in designatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(6.1)", name = "Interpretation — qualified dividend")
        boolean paidByAPrivateCorporation;

        /**
         * A trust's: designated under s. 104(19) (a taxable dividend) or s. 104(20) (a life insurance capital dividend)
         * in respect of a beneficiary that was a corporation, partnership or trust, which s. 112(3.2)(b) and (3.3)(b)
         * take off its loss. False: received by the trust and kept, or designated to an individual (other than a
         * trust), which (a)(ii)(A) and (B) count. Never a capital dividend's: s. 104(20) designates it too, but (b) takes
         * none and (a)(i) counts it all the same (s. 104(20) deems nothing about who received it), so its designation
         * moves only whose 5% test (3.31)(a) asks, given in fivePercentOrLessOfEachClassOwned.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        boolean designatedToACorporationPartnershipOrTrust;

        /**
         * A trust's designated to a corporation, partnership or trust: the trust establishes that an individual (other
         * than a trust) received it (s. 112(3.32); (6.1)(b)(iii)(C)), so (b) leaves it out.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "112(3.32)",
                name = "Loss on share held by trust — excluded dividends")
        boolean receivedByAnIndividual;

        /**
         * A trust's s. 84(3) taxable dividend designated to a beneficiary that is a private corporation when it receives
         * it, the dividend paid by another private corporation: a qualified dividend (s. 112(6.1)(b)(iii)(B)(II)), so
         * (3.31), (3.32) and (3.2)(a)(ii)(C) may leave it out or count it.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(6.1)", name = "Interpretation — qualified dividend")
        boolean designatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation;

        /**
         * A trust's s. 84(3) taxable dividend designated to a beneficiary that is another trust, which doesn't designate
         * it under s. 104(19) in its turn: a qualified dividend (s. 112(6.1)(b)(iii)(B)(III)), so (3.31), (3.32) and
         * (3.2)(a)(ii)(C) may leave it out or count it.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(6.1)", name = "Interpretation — qualified dividend")
        boolean designatedToATrustThatDoesNotDesignateIt;

        /**
         * A trust's s. 84(3) taxable dividend designated to a beneficiary that is a partnership all of whose members,
         * when it was received, were individuals (other than trusts), private corporations of a private payer or
         * trusts that don't designate it: a qualified dividend (s. 112(6.1)(b)(iii)(B)(IV)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(6.1)", name = "Interpretation — qualified dividend")
        boolean designatedToAPartnershipWhoseMembersQualify;

        /**
         * A trust's designated to a corporation, partnership or trust: when it was received, the trust, the
         * beneficiary and the persons not dealing at arm's length with the beneficiary owned in total less than 5% of
         * the issued shares of every class of the payer (s. 112(3.2)(a)(ii)(C)(II), (3.3)(a)(ii)(C)(II)). False: not
         * established.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        boolean lessThanFivePercentOfEachClassOwned;

        /**
         * When it was received, the owner and the persons it didn't deal with at arm's length (s. 251(1)) owned in
         * total 5% or less of the issued shares of each class of the payer (s. 112(3.01)(a)); a trust's designated
         * under s. 104(19) or (20), the trust, the beneficiary and the persons not dealing at arm's length with the
         * beneficiary (s. 112(3.31)(a)(i), (3.32)(a)). False: not established.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "112(3.01)",
                name = "Loss on share that is capital property — excluded dividends")
        boolean fivePercentOrLessOfEachClassOwned;

        /**
         * The day the owner acquired the shares it was received on (the latest, acquired on several), for s.
         * 112(3.01)(b) (a trust's, (3.2)(a)(ii)(C)(I), (3.31)(b), (3.32)(b)): it is left out only if they were owned
         * throughout the 365 days that ended immediately before the disposition. Left out: not established, so it
         * counts.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "112(3.01)",
                name = "Loss on share that is capital property — excluded dividends")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate ownedSince;

        public Optional<LocalDate> findOwnedSince() {
            return Optional.ofNullable(ownedSince);
        }

        public Optional<Money> findDeductibleUnderSection112() {
            return Optional.ofNullable(deductibleUnderSection112);
        }

        // Bean Validation reads it by reflection, through @AssertTrue.
        @SuppressWarnings({"unused", "ConstantValue"})
        @JsonIgnore
        @AssertTrue(
                message = "only a taxable dividend has a part deductible under s. 112, and no more than the dividend")
        public boolean isDeductibleWithinATaxableDividend() {
            return deductibleUnderSection112 == null
                    || kind == null
                    || (kind == Kind.TAXABLE && (amount == null || !deductibleUnderSection112.isGreaterThan(amount)));
        }

        // Bean Validation reads it by reflection, through @AssertTrue.
        @SuppressWarnings({"unused", "ConstantValue"})
        @JsonIgnore
        @AssertTrue(
                message = "a capital dividend's s. 104(20) designation takes nothing off under s. 112(3.2)(b): only a"
                        + " taxable dividend (s. 104(19)) or a life insurance capital dividend (s. 104(20)) is given as"
                        + " designated")
        public boolean isDesignatedATaxableOrLifeInsuranceCapitalDividend() {
            return !designatedToACorporationPartnershipOrTrust || kind != Kind.CAPITAL;
        }

        // Bean Validation reads it by reflection, through @AssertTrue.
        @SuppressWarnings("unused")
        @JsonIgnore
        @AssertTrue(
                message =
                        "a corporation, trust or partnership beneficiary's dividend is one designated to a corporation,"
                                + " partnership or trust (designatedToACorporationPartnershipOrTrust)")
        public boolean isDesignatedWhereItsBeneficiaryIsDescribed() {
            return designatedToACorporationPartnershipOrTrust
                    || (!designatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation
                            && !designatedToATrustThatDoesNotDesignateIt
                            && !designatedToAPartnershipWhoseMembersQualify);
        }

        /**
         * A taxable dividend (s. 89(1)); a capital dividend, s. 83(2) elected and not deemed taxable by s. 83(2.1); or
         * a life insurance capital dividend (a corporation's alone counts, s. 112(3)(b)(iii); a trust's designated to a
         * corporation, partnership or trust, (3.2)(b)(ii)).
         */
        public enum Kind {
            TAXABLE,
            CAPITAL,
            LIFE_INSURANCE_CAPITAL
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class YearAffiliations {
        @NotNull
        Year year;

        /** s. 251.1(1)(a). */
        @Builder.Default
        @NotNull
        List<@NotNull @Valid Spouses> spouses = List.of();

        /**
         * Who holds what of each corporation, for s. 251.1(1)(b), (c): "controlled, directly or indirectly in any
         * manner whatever" (s. 251.1(3)) is drawn from the votes, as the association calculator's is: no class's
         * fair market value is read, and one left out is never asked.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "251.1(3)", name = "Controlled")
        @Builder.Default
        @NotNull
        List<@NotNull @Valid Shareholdings> corporations = List.of();

        /**
         * Each trust's majority-interest beneficiaries, groups of beneficiaries and contributors, for s. 251.1(1)(g)
         * and (h); a trust not listed has none.
         */
        @Builder.Default
        List<@NotNull @Valid TrustBeneficiaries> trusts = List.of();

        /**
         * Individuals connected by blood relationship, marriage, common-law partnership or adoption (s. 251(6)),
         * deemed affiliated in determining whether a contributor to one trust is affiliated with a contributor to
         * another (s. 251.1(4)(d)(iv)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "251.1(4)(d)(iv)", name = "Connected individuals")
        @Builder.Default
        @NotNull
        List<@NotNull @Valid ConnectedIndividuals> connectedIndividuals = List.of();
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class ConnectedIndividuals {
        @NotNull
        PersonId first;

        @NotNull
        PersonId second;
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class TrustBeneficiaries {
        @NotNull
        TrustId trustId;

        /**
         * Each person whose interest in its income or capital, with those of everyone affiliated with them, is worth
         * more than half of all of them (s. 251.1(3)), a discretionary power deemed fully exercised for them
         * ((4)(d)(i)): a person or corporation of the request.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "251.1(3) \"majority-interest beneficiary\"",
                name = "Majority-interest beneficiary")
        @Builder.Default
        @NotNull
        List<@NotNull PartyId> majorityInterestBeneficiaryIds = List.of();

        /**
         * Each group of its beneficiaries such that one person holding all their interests would be a
         * majority-interest beneficiary, and no smaller group of them would (s. 251.1(3)), for s. 251.1(1)(h)(ii),
         * (iii).
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "251.1(3) \"majority-interest group of beneficiaries\"",
                name = "Majority-interest group of beneficiaries")
        @Builder.Default
        @NotNull
        List<@NotNull @Valid MajorityInterestGroup> majorityInterestGroups = List.of();

        /**
         * Each person who has at any time made a loan or transfer of property to or for the benefit of the trust, other
         * than at arm's length at a reasonable rate of interest or for fair market value (s. 251.1(3)), for s.
         * 251.1(1)(h): a person, corporation or trust of the request.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "251.1(3) \"contributor\"", name = "Contributor")
        @Builder.Default
        @NotNull
        List<@NotNull PartyId> contributorIds = List.of();
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class MajorityInterestGroup {
        /** Each a person or corporation of the request. */
        @Builder.Default
        @NotNull
        @NotEmpty
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "251.1(3) \"majority-interest group of beneficiaries\"",
                name = "Majority-interest group of beneficiaries")
        List<@NotNull PartyId> beneficiaryIds = List.of();
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Spouses {
        @NotNull
        PersonId first;

        @NotNull
        PersonId second;
    }

    /**
     * When a corporation's winding-up begins (s. 40(3.4)(b)(v)(B)), with its shares immediately before it: where they
     * make another corporation of the request its parent under s. 88(1), its accounts are the parent's from then (s.
     * 88(1)(a), (c)) and its suspended losses the parent's (s. 88(1)(e.2), 87(2)(g.3)).
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class WindingUp {
        @NotNull
        CorporationId corporationId;

        @NotNull
        @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(b)", name = "Loss on certain properties")
        LocalDate date;

        /**
         * Each class of its shares immediately before the winding-up (s. 88(1)): its issued shares (s. 88(1) counts
         * shares, so no fair market value is read, and one left out is never asked). Empty: no parent, so s.
         * 40(3.4)(b)(v)(B) realizes its suspended losses.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
        @Builder.Default
        @UniqueIds
        List<@NotNull @Valid ShareClass> shareClasses = List.of();

        /**
         * Who held shares of its classes immediately before the winding-up (s. 88(1)): a person, corporation or trust
         * of the request; shares no listed holder holds are taken as held at arm's length.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
        @Builder.Default
        List<@NotNull @Valid Shareholding> shareholders = List.of();

        /**
         * For each corporate holder, the persons it did not deal with at arm's length immediately before the
         * winding-up (s. 251(1)), for s. 88(1)'s arm's-length test on the other shares.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
        @Statute(act = Act.INCOME_TAX_ACT, section = "251(1)", name = "Arm's length")
        @Builder.Default
        List<@NotNull @Valid NotAtArmsLength> notAtArmsLength = List.of();

        /**
         * The corporation its shares make its parent under s. 88(1) ({@link WindingUpIntoParent}): 90% of each class's
         * issued shares, every other share held by persons it deals with at arm's length immediately before; none: s.
         * 40(3.4)(b)(v)(B) applies.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
        public Optional<CorporationId> parent() {
            if (shareClasses.isEmpty() || shareholders.isEmpty()) {
                return Optional.empty();
            }
            boolean anyCorp = false;
            for (int i = 0; i < shareholders.size(); i++) {
                if (shareholders.get(i).getHolderId().findCorporation().isPresent()) {
                    anyCorp = true;
                    break;
                }
            }
            if (!anyCorp) {
                return Optional.empty();
            }
            var byHolder = new LinkedHashMap<CorporationId, List<PartyId>>();
            for (var entry : notAtArmsLength) {
                CorporationId corp = entry.getCorporationId();
                byHolder.computeIfAbsent(corp, _ -> new ArrayList<>()).addAll(entry.getPersonIds());
                for (PartyId other : entry.getPersonIds()) {
                    other.findCorporation()
                            .ifPresent(otherCorp -> byHolder.computeIfAbsent(otherCorp, _ -> new ArrayList<>())
                                    .add(corp));
                }
            }
            return WindingUpIntoParent.parent(
                    Shareholdings.builder()
                            .corporationId(corporationId)
                            .shareClasses(shareClasses)
                            .shareholders(shareholders)
                            .build(),
                    c -> byHolder.getOrDefault(c, List.of()));
        }
    }

    /** The persons a corporate shareholder did not deal with at arm's length immediately before a winding-up. */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class NotAtArmsLength {
        @NotNull
        CorporationId corporationId;

        @Statute(act = Act.INCOME_TAX_ACT, section = "251(1)", name = "Arm's length")
        @Builder.Default
        @NotNull
        List<@NotNull PartyId> personIds = List.of();
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class SuspendedLoss {
        /** s. 40(3.3)(a)'s "transferor": a corporation or a trust of the request. */
        @NotNull
        @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.3)", name = "When subsection (3.4) applies")
        PartyId transferorId;

        @NotBlank
        String security;

        @NotNull
        LocalDate disposedOn;

        @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(b)", name = "Loss on certain properties")
        @NotNull
        @Positive
        Money loss;

        /**
         * The units disposed of that had a substitute, each realized on its own; left out, the loss is realized whole,
         * once none of what was held before the first trade is held.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Positive
        @Nullable
        BigDecimal units;

        /**
         * Where an earlier request worked its realization out to: only a 30-day period beginning after then is tested,
         * the trades on or before it read only as this gives them.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Valid
        Unrealized unrealized;

        public Optional<BigDecimal> findUnits() {
            return Optional.ofNullable(units);
        }

        public Optional<Unrealized> findUnrealized() {
            return Optional.ofNullable(unrealized);
        }

        // Bean Validation reads it by reflection, through @AssertTrue.
        @SuppressWarnings("unused")
        @JsonIgnore
        @AssertTrue(message = "a loss worked out to a day must give the units disposed of that had a substitute")
        public boolean isUnitsGivenWhenWorkedOut() {
            return unrealized == null || units != null;
        }
    }

    /**
     * A suspended loss at the end of a day (s. 40(3.4)(b)): its part not yet realized, and what the transferor and the
     * persons affiliated with it may own then that keeps a 30-day period beginning after it from realizing the rest.
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Unrealized {
        @NotNull
        LocalDate through;

        @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(b)", name = "Loss on certain properties")
        @NotNull
        @Positive
        Money loss;

        /** Of the units disposed of that had a substitute, those not yet realized. */
        @NotNull
        @Positive
        BigDecimal units;

        @Builder.Default
        @NotNull
        List<@NotNull @Valid Owned> ownedProperties = List.of();
    }

    /**
     * Units of an acquisition an account still holds, by its lowest balance since: (A) the substituted property, or (B)
     * identical property, which counts while acquired after the day 31 days before a period begins (s. 40(3.4)(b)(i)).
     * Every acquisition of the 30 days before is listed, none of it held or not: a period can begin as it ages out.
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Owned {
        @NotNull
        AccountId accountId;

        @NotNull
        LocalDate acquiredOn;

        @NotNull
        @PositiveOrZero
        BigDecimal units;

        /** (A): acquired in the disposition's period (held before the first trade, for a loss carried in). */
        boolean substituted;
    }
}
