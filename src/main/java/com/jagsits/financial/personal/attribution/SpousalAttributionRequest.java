package com.jagsits.financial.personal.attribution;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.common.form.Form.T3_SCHEDULE_8;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.FromFirstStoredYear;
import com.jagsits.financial.common.reference.YearsRead;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.annotation.JsonSerialize;

/**
 * A year of property an individual transferred or lent to a person who is or has since become their spouse or
 * common-law partner (ITA s. 74.1(1), 74.2(1)), or property substituted for it: the periods in the year the rules
 * apply and those the two lived apart (s. 74.5(3)), and what the recipient earned on it and realized disposing of it,
 * each on its day.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@DatesInTheYear
@KeyedSources
@NamedOnce
@Holdings
@FromFirstStoredYear(SpousalAttributionCalculator.class)
public class SpousalAttributionRequest implements YearsRead {

    @NotNull
    @Min(2000)
    @Max(2200)
    Year year;

    /**
     * Throughout each, the individual is resident in Canada and the recipient is their spouse or common-law partner;
     * in order, none overlapping.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "74.2(1)(a)(i)", name = "Attribution period")
    @Builder.Default
    List<@NotNull @Valid Period> attributionPeriods = List.of();

    /** Throughout each, they live separate and apart by reason of a breakdown of their marriage or partnership. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(3)", name = "Spouses or common-law partners living apart")
    @Builder.Default
    List<@NotNull @Valid Period> livingApartPeriods = List.of();

    /** Their joint election not to have s. 74.2 apply to a disposition while living apart is filed. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(3)(b)", name = "Election while living apart")
    boolean livingApartElection;

    /** The recipient's income from the property and gains and losses on its dispositions, each on its day. */
    @Builder.Default
    List<@NotNull @Valid Earned> earnings = List.of();

    /**
     * Lent or transferred to a trust in which the recipient, a designated person, is beneficially interested (s.
     * 74.3(1)): the earnings are then all the recipient's income from the trust, and the part of it deemed their income
     * from the property ((a)) is the lesser of what s. 12(1)(m) includes and their share of the trust's; of the gains
     * designated to them (line 17600, dated at the end of the trust's year), the part deemed their gain from disposing of
     * the property ((b), for s. 74.2) is the lesser of them and the trust's gains over losses from the property.
     */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    @Valid
    ThroughTrust trust;

    public Optional<ThroughTrust> findTrust() {
        return Optional.ofNullable(trust);
    }

    /**
     * The year's federal tables are read only where (a)(ii)'s income takes a fund's designated gains (the inclusion
     * rate), foreign tax (s. 20(11)'s rate) or dividends the trust didn't designate (s. 82(1)(b)'s gross-up).
     */
    @Override
    @SuppressWarnings("ConstantValue")
    public List<YearRead> yearsRead() {
        return year != null && readsTables() ? List.of(YearRead.of(year, "year")) : List.of();
    }

    @SuppressWarnings("ConstantValue")
    boolean readsTables() {
        if (trust == null || trust.lentOrTransferredProperty == null) {
            return false;
        }
        return trust.lentOrTransferredProperty.stream().anyMatch(p -> p != null && p.readsTables());
    }

    /** Each dividend received its designated portion where it's left out (DividendReceived.completed). */
    @SuppressWarnings("ConstantValue")
    SpousalAttributionRequest completed() {
        if (trust == null) {
            return this;
        }
        return withTrust(trust.withLentOrTransferredProperty(trust.lentOrTransferredProperty.stream()
                .map(p -> p == null ? p : p.completed())
                .toList()));
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Period {

        @NotNull
        LocalDate startDate;

        @NotNull
        LocalDate endDate;
    }

    /**
     * Income on the day it relates to (a period's income split at its boundaries by the caller), a gain or loss on the
     * day of its disposition.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Earned {

        @NotNull
        LocalDate date;

        @NotNull
        @Valid
        PropertyIncome amounts;

        /** Included in the recipient's split income, so its income isn't attributed (s. 74.5(13)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(13)", name = "Exception from attribution rules")
        boolean splitIncome;

        /**
         * Through a trust that keys its sources (ThroughTrust.payers), the one the payout to the recipient is out of:
         * its part from the property s. 74.3 reaches is what that source's income from it is of the whole.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(a)(ii)", name = "Trust's income from the property")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        String payer;

        public Optional<String> findPayer() {
            return Optional.ofNullable(payer);
        }

        /**
         * Without a trust, the holding its amounts are the whole of: of each line, the property's part ("from the
         * property or from property substituted therefor") is its propertysParts' (Holding). Left out, all of them the
         * property's. Through a trust an earning is the recipient's own income from it, which no holding shares.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "74.1(1)",
                name = "Transfers and loans to spouse or common-law partner")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        @Valid
        Holding holding;

        public Optional<Holding> findHolding() {
            return Optional.ofNullable(holding);
        }

        /**
         * Of the property's part of the amounts (propertysPart), by line, what another individual's attribution already
         * deemed theirs "and not of that person" (s. 74.1(1), (2)): no longer the recipient's income from the property
         * to be deemed this individual's, so what moves of each line is at most the property's part less it. What
         * another took of the holding's other parts was never from the property. It stays in recipient, the caller
         * booking it as the other's.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "74.1(1)",
                name = "Transfers and loans to spouse or common-law partner")
        @NotNull
        @Valid
        @Builder.Default
        PropertyIncome deemedAnothersIncome = PropertyIncome.NONE;

        /**
         * Without a trust, the terms of the direct loan from the individual to the recipient (s. 74.5(2)) where the
         * property was lent rather than transferred. Where interest is charged at not less than the lesser of the
         * prescribed rate when the loan was made and an arm's-length rate, and all interest for the year and each
         * preceding year was paid within 30 days after year-end, neither s. 74.1(1) nor s. 74.2(1) attributes its income
         * or gains; left out, transferred (or lent otherwise than under s. 74.5(2)).
         */
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        @Valid
        DirectLoan loan;

        public Optional<DirectLoan> findLoan() {
            return Optional.ofNullable(loan);
        }

        /** Of the amounts, their property's part: all of them, or its holding's propertysParts'. */
        PropertyIncome propertysPart() {
            return holding == null ? amounts : holding.propertysPart(amounts);
        }
    }

    /**
     * Terms of a direct loan to a spouse or common-law partner (ITA s. 74.5(2)): whether it is lent for value.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class DirectLoan {

        /** The interest rate charged a year on the loan. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)(a)", name = "Rate of interest")
        @NotNull
        @DecimalMin("0")
        @DecimalMax("1")
        Rate interestRate;

        /** In effect when the loan was made (Income Tax Regulations s. 4301(c)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)(a)(i)", name = "Prescribed rate")
        @NotNull
        @DecimalMin("0")
        @DecimalMax("1")
        Rate prescribedRate;

        /**
         * What parties dealing at arm's length would have agreed, having regard to all the circumstances, when the loan
         * was made; left out, not known, so the prescribed rate alone is the test.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)(a)(ii)", name = "Arm's length rate")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        @DecimalMin("0")
        @DecimalMax("1")
        Rate armsLengthRate;

        public Optional<Rate> findArmsLengthRate() {
            return Optional.ofNullable(armsLengthRate);
        }

        /**
         * The interest payable in respect of this year and each preceding taxation year was paid not later than 30 days
         * after the end of each such year (s. 74.5(2)(b), (c)): missing any year permanently disqualifies later years.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)(b)", name = "Interest paid within 30 days")
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "74.5(2)(c)",
                name = "Preceding years' interest paid within 30 days")
        boolean interestPaid;
    }

    /**
     * A holding of identical property bought with several persons' property, the property or property substituted for
     * it among them ("from the property or from property substituted therefor", s. 74.1(1), s. 74.3(1)(a)(ii); "or of
     * property substituted for the property", s. 75(2); s. 248(5)(a)): each part by its name, in the caller's order,
     * with its weight (a working figure: what each contribution gave, or what each one's units earned, or their share
     * of the units a sale took), and which parts are the property's. s. 47(1) gives the units one cost base, so the law
     * tells none apart by its cost: each figure of the holding is shared among the parts at their weights of all, at
     * the cent by the largest remainder (docs/model/conventions.md), a tie to the larger weight, then to the part listed
     * first (a JSON object's keys keep their order); a loss shared as its opposite, then negated.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Holding {

        /** Each part's weight, by its name, in order: normalized by their sum, so only their ratios matter. */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "74.1(1)",
                name = "Transfers and loans to spouse or common-law partner")
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(a)(ii)", name = "Trust's income from the property")
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
        @Builder.Default
        Map<@NotBlank String, @NotNull @PositiveOrZero BigDecimal> parts = Map.of();

        /** Which of parts, by name, are the property or property substituted for it: at least one, each once. */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "74.1(1)",
                name = "Transfers and loans to spouse or common-law partner")
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(a)(ii)", name = "Trust's income from the property")
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
        @Builder.Default
        List<@NotNull String> propertysParts = List.of();

        /** Each part's share of {@code amount}, by name, in order, adding up to it. */
        public Map<String, Money> shared(Money amount) {
            return amount.sharedAmong(parts);
        }

        /** Each part's share of each line, by name, in order, each line's adding up to it. */
        public Map<String, PropertyIncome> shared(PropertyIncome income) {
            return income.sharedAmong(parts);
        }

        /** The property's part of {@code amount}: its parts' shares summed. */
        public Money propertysPart(Money amount) {
            var shares = shared(amount);
            return Money.sum(propertysParts.stream()
                    .map(name -> getRequired(shares, name))
                    .toList());
        }

        /** The property's part of each line. */
        public PropertyIncome propertysPart(PropertyIncome income) {
            var shares = shared(income);
            var part = PropertyIncome.NONE;
            for (String name : propertysParts) {
                part = part.plus(getRequired(shares, name));
            }
            return part;
        }

        /** What all the parts weigh. */
        BigDecimal weight() {
            return parts.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        /** What the property's parts weigh. */
        BigDecimal propertysWeight() {
            return propertysParts.stream()
                    .map(name -> getRequired(parts, name))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        /** The same parts as the other's, in the same order and at the same weights: one holding. */
        @SuppressWarnings("ConstantValue")
        boolean hasThePartsOf(Holding other) {
            if (parts == null || other.parts == null || parts.size() != other.parts.size()) {
                return false;
            }
            var mine = List.copyOf(parts.entrySet());
            var theirs = List.copyOf(other.parts.entrySet());
            for (int i = 0; i < mine.size(); i++) {
                var a = mine.get(i);
                var b = theirs.get(i);
                if (!a.getKey().equals(b.getKey())
                        || a.getValue() == null
                        || b.getValue() == null
                        || a.getValue().compareTo(b.getValue()) != 0) {
                    return false;
                }
            }
            return true;
        }

        /**
         * Its figures can be shared: a weight positive, none negative or missing (weighed), and its propertysParts
         * parts' (propertysPartsOfTheParts); Holdings reports each on its field.
         */
        boolean isWellFormed() {
            return weighed() && propertysPartsOfTheParts();
        }

        /** A weight positive, none negative or missing. */
        @SuppressWarnings("ConstantValue")
        boolean weighed() {
            return parts != null
                    && parts.values().stream().allMatch(w -> w != null && w.signum() >= 0)
                    && parts.values().stream().anyMatch(w -> w.signum() > 0);
        }

        /** At least one property's part, each a name of parts, once. */
        @SuppressWarnings("ConstantValue")
        boolean propertysPartsOfTheParts() {
            if (parts == null || propertysParts == null || propertysParts.isEmpty()) {
                return false;
            }
            var seen = new HashSet<String>();
            return propertysParts.stream().allMatch(name -> name != null && parts.containsKey(name) && seen.add(name));
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class ThroughTrust {

        /**
         * Every source of the trust's income its payouts are out of, each named once: a corporation whose dividends it
         * received (by the payer's name on its T5 slip), and its investments, one of their own. Given, every property,
         * earning and payout of a loan's beneficiary names one; left out, the payouts are out of one pool.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "56(4.1)(c)", name = "Income from the property")
        @Builder.Default
        List<@NotNull @Valid Payer> payers = List.of();

        /**
         * The property the individual lent or transferred to the trust, each on its terms: (a)(ii)'s income is the
         * trust's from what neither s. 75(2) nor s. 74.5(2) takes out.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)", name = "Transfers or loans to a trust")
        @Builder.Default
        List<@NotNull @Valid Contributed> lentOrTransferredProperty = List.of();

        /**
         * What s. 12(1)(m) included from the trust for the year in the income of everyone else who is throughout the year a
         * designated person in respect of the individual ((a)(ii)(B) less the recipient's own).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(a)(ii)(B)", name = "Other designated persons' income")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money otherDesignatedPersonsIncome = Money.ZERO;

        /** The trust's gains for the year from its dispositions of the property or property substituted for it. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(b)(ii)(A)", name = "Trust's gains from the property")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money gainsFromProperty = Money.ZERO;

        /** The trust's losses for the year from its dispositions of the property or property substituted for it. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(b)(ii)(B)", name = "Trust's losses from the property")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money lossesFromProperty = Money.ZERO;

        /**
         * The holding gainsFromProperty and lossesFromProperty are the whole of: of each, (b)(ii)'s is the property's
         * part, its propertysParts' (Holding). Left out, all of them the property's.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(b)(ii)(A)", name = "Trust's gains from the property")
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(b)(ii)(B)", name = "Trust's losses from the property")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        @Valid
        Holding holdingOfGainsAndLosses;

        public Optional<Holding> findHoldingOfGainsAndLosses() {
            return Optional.ofNullable(holdingOfGainsAndLosses);
        }

        /** (b)(ii)(A): of the gains, the property's part. */
        Money propertysGains() {
            return holdingOfGainsAndLosses == null
                    ? gainsFromProperty
                    : holdingOfGainsAndLosses.propertysPart(gainsFromProperty);
        }

        /** (b)(ii)(B): of the losses, the property's part. */
        Money propertysLosses() {
            return holdingOfGainsAndLosses == null
                    ? lossesFromProperty
                    : holdingOfGainsAndLosses.propertysPart(lossesFromProperty);
        }
    }

    /** A source of the trust's income its payouts are out of. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Payer {

        @NotBlank
        @NotNull
        String payer;

        /**
         * The trust's income for the year from its holding of the payer's shares or of the investments, the whole its
         * payouts out of that source divide: the dividends at their actual amount net of the interest kept back out of
         * them, or the investments' income, before any gross-up, less what s. 75(2) deems contributors'.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "56(4.1)(c)", name = "Income from the property")
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(a)(ii)", name = "Trust's income from the property")
        @NotNull
        @PositiveOrZero
        Money trustsIncomeFromTheHolding;
    }

    /** Property the individual lent or transferred to the trust (s. 74.3(1)), on its terms. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Contributed {

        /**
         * What was lent or transferred, each once among the trust's property: the response's key for it. (A name beside
         * the list, not a map keyed by it: the validation messages and the loan's and payers' checks name a property by
         * its place in the list, which a map would lose.)
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)", name = "Transfers or loans to a trust")
        @NotBlank
        @NotNull
        String property;

        /**
         * The trust's income for the year from it or property substituted for it, before s. 104(6) and (12), by line:
         * its interest, dividends at their actual amount, foreign income and the foreign tax paid on it (s. 20(11)),
         * the gains a fund designated to it (s. 104(21)) and the interest on a loan that bought it (s. 20(1)(c),
         * carrying charges); the calculator works (a)(ii)'s income from them, a loss where the interest is more than it
         * earned.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(a)(ii)", name = "Trust's income from the property")
        @NotNull
        @Valid
        @Builder.Default
        PropertyIncome incomeFromProperty = PropertyIncome.NONE;

        /**
         * Of incomeFromProperty's eligible dividends, the portion the trust designated in respect of no beneficiary
         * (s. 104(19)), so received by it for s. 82(1)(b): the calculator grosses it up (s. 82(1)(b)(ii), a trust being
         * an individual), as the trust's income has it. The property's part of the Schedule 8 line.
         */
        @FormLine(
                form = T3_SCHEDULE_8,
                line = "20",
                name = "Total eligible dividends not designated by the trust",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "104(19)", name = "Designation in respect of taxable dividends")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money eligibleDividendsNotDesignated = Money.ZERO;

        /** The same of its other dividends (s. 82(1)(b)(i)). */
        @FormLine(
                form = T3_SCHEDULE_8,
                line = "27",
                name = "Total dividends other than eligible dividends not designated by the trust",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "104(19)", name = "Designation in respect of taxable dividends")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money nonEligibleDividendsNotDesignated = Money.ZERO;

        /** What the trust didn't designate of each kind of dividend is part of what it received. */
        // Bean Validation reads it by reflection.
        @SuppressWarnings({"unused", "ConstantValue"})
        @JsonIgnore
        @AssertTrue(
                message = "a kind of dividend not designated is more than incomeFromProperty's dividends of that kind")
        public boolean isNotDesignatedPartOfTheDividends() {
            if (incomeFromProperty == null) {
                return true;
            }
            return (eligibleDividendsNotDesignated == null
                            || !eligibleDividendsNotDesignated.isGreaterThan(incomeFromProperty.getEligibleDividends()))
                    && (nonEligibleDividendsNotDesignated == null
                            || !nonEligibleDividendsNotDesignated.isGreaterThan(
                                    incomeFromProperty.getNonEligibleDividends()));
        }

        /**
         * The eligible dividends the trust received in the year on shares the property bought with other contributions,
         * each with what the trust designated of it: the calculator works the property's part of each, and of what was
         * not designated, into incomeFromProperty's eligible dividends and eligibleDividendsNotDesignated, which are
         * then left out.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(a)(ii)", name = "Trust's income from the property")
        @Builder.Default
        List<@NotNull @Valid DividendReceived> eligibleDividendsReceived = List.of();

        /** The same of its other dividends. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(a)(ii)", name = "Trust's income from the property")
        @Builder.Default
        List<@NotNull @Valid DividendReceived> nonEligibleDividendsReceived = List.of();

        /** A kind of dividend comes as one figure or as the dividends received, not both. */
        // Bean Validation reads it by reflection.
        @SuppressWarnings({"unused", "ConstantValue"})
        @JsonIgnore
        @AssertTrue(
                message = "dividends received are given with incomeFromProperty's dividends or dividends not designated"
                        + " of their kind")
        public boolean isEachKindGivenOnce() {
            if (incomeFromProperty == null) {
                return true;
            }
            boolean eligible = eligibleDividendsReceived == null
                    || eligibleDividendsReceived.isEmpty()
                    || (isNil(incomeFromProperty.getEligibleDividends()) && isNil(eligibleDividendsNotDesignated));
            boolean nonEligible = nonEligibleDividendsReceived == null
                    || nonEligibleDividendsReceived.isEmpty()
                    || (isNil(incomeFromProperty.getNonEligibleDividends())
                            && isNil(nonEligibleDividendsNotDesignated));
            return eligible && nonEligible;
        }

        @SuppressWarnings("ConstantValue")
        boolean readsTables() {
            boolean grossedUp = (eligibleDividendsNotDesignated != null && !eligibleDividendsNotDesignated.isZero())
                    || (nonEligibleDividendsNotDesignated != null && !nonEligibleDividendsNotDesignated.isZero())
                    || keepsAny(eligibleDividendsReceived)
                    || keepsAny(nonEligibleDividendsReceived);
            if (grossedUp) {
                return true;
            }
            return incomeFromProperty != null
                    && ((incomeFromProperty.getTrustCapitalGains() != null
                                    && !incomeFromProperty
                                            .getTrustCapitalGains()
                                            .isZero())
                            || (incomeFromProperty.getForeignNonBusinessTaxPaid() != null
                                    && !incomeFromProperty
                                            .getForeignNonBusinessTaxPaid()
                                            .isZero()));
        }

        @SuppressWarnings("ConstantValue")
        private static boolean keepsAny(@Nullable List<DividendReceived> received) {
            return received != null
                    && received.stream()
                            .anyMatch(d -> d != null
                                    && d.getActualAmount() != null
                                    && d.findDesignated().isPresent()
                                    && d.getAttributedBySubsection75Point2() != null
                                    && d.notDesignated().isPositive());
        }

        /**
         * The holding incomeFromProperty is the whole of (bought with it and others' property): of each line, (a)(ii)'s
         * is the property's part, its propertysParts' (Holding). Left out, all of it the property's.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(a)(ii)", name = "Trust's income from the property")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        @Valid
        Holding holding;

        public Optional<Holding> findHolding() {
            return Optional.ofNullable(holding);
        }

        /**
         * The trust's holding bought with it and the other contributions, for s. 75(2)'s "income or loss from the
         * property or from property substituted for the property": its parts every contribution that bought it, each
         * weighed by what it gave, its propertysParts this property's own. Of each part of incomesOrLosses and
         * capitalGainsOrLosses that gives neither its share nor its own holding, the property's part is its
         * propertysParts' (Holding); and the share of the holding s. 75(2) reaches is theirs of all
         * (holdingShareReached).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        @Valid
        Holding holdingOfIncomesAndGains;

        public Optional<Holding> findHoldingOfIncomesAndGains() {
            return Optional.ofNullable(holdingOfIncomesAndGains);
        }

        /** (a)(ii)'s income from it by line, before its dividends received: of the holding's, the property's part. */
        PropertyIncome propertysIncome() {
            return holding == null ? incomeFromProperty : holding.propertysPart(incomeFromProperty);
        }

        /**
         * Held on condition that it, or property substituted for it, may revert to the individual. A loan never is
         * (what the trust owes back is a debt), so a loan's is ignored.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)(a)(i)", name = "Property may revert")
        boolean mayRevert;

        /**
         * Held on condition that it may pass to persons the individual determines after the trust's creation, or may
         * not be disposed of during their existence without their consent or in accordance with their direction. A
         * loan's is ignored, as mayRevert's.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)(a)(ii)", name = "Individual determines recipients")
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)(b)", name = "Disposed of with consent")
        boolean individualDetermines;

        /**
         * The trust's income or loss for the year that may be from it or property substituted for it, in parts (each
         * dividend's part the trust pays a beneficiary or keeps): what s. 75(2) deems the individual's where the
         * property is held on its conditions. Apart from incomeFromProperty, which is s. 74.3's.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
        @Builder.Default
        List<@NotNull @Valid IncomeOrLoss> incomesOrLosses = List.of();

        /**
         * The trust's capital gains or losses for the year that may be from disposing of it or property substituted for
         * it, in parts, a loss negative: their taxable part (s. 38) is the taxable capital gain or allowable capital loss
         * s. 75(2) deems the individual's where the property is held on its conditions.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
        @Builder.Default
        List<@NotNull @Valid IncomeOrLoss> capitalGainsOrLosses = List.of();

        /** Lent, not transferred: its terms; left out, transferred. */
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        @Valid
        Loan loan;

        public Optional<Loan> findLoan() {
            return Optional.ofNullable(loan);
        }

        /** Transferred on s. 75(2)'s conditions: a loan never is (mayRevert). */
        boolean heldOnSubsection75Point2Conditions() {
            return loan == null && (mayRevert || individualDetermines);
        }

        /**
         * Of ThroughTrust.payers, the one whose shares it bought or whose holdings it is: a loan's is the property it
         * enabled the trust to acquire.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "56(4.1)(b)(ii)", name = "Property the loan enabled to acquire")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        String payer;

        public Optional<String> findPayer() {
            return Optional.ofNullable(payer);
        }

        Contributed completed() {
            return withEligibleDividendsReceived(completed(eligibleDividendsReceived))
                    .withNonEligibleDividendsReceived(completed(nonEligibleDividendsReceived));
        }

        @SuppressWarnings("ConstantValue")
        private static List<DividendReceived> completed(List<DividendReceived> received) {
            return received.stream().map(d -> d == null ? d : d.completed()).toList();
        }
    }

    /** A part of the trust's income or loss, or of its capital gains or losses (s. 75(2)). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class IncomeOrLoss {

        /**
         * What the part is of (a dividend and who it was paid to, a kind of income, a corporation's shares), each once
         * among the property's incomesOrLosses and once among its capitalGainsOrLosses: the response's key for it.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
        @NotBlank
        @NotNull
        String name;

        /** The part, a loss negative. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
        @NotNull
        Money amount;

        /**
         * Of it, the share from the property or property substituted for it. Left out, worked from the part's own
         * holding (actualAmountOfDividend, incomeFromTheDividend, holding) or, without them, the property's part of it
         * as a figure of its property's holdingOfIncomesAndGains.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        @DecimalMin("0")
        @DecimalMax("1")
        @JsonSerialize(using = Rate.Exact.class)
        Rate fromPropertyShare;

        public Optional<Rate> findFromPropertyShare() {
            return Optional.ofNullable(fromPropertyShare);
        }

        /**
         * The actual amount of the dividend the part is of: of it, the property's part is its holding's propertysParts'
         * (Holding).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money actualAmountOfDividend = Money.ZERO;

        /**
         * The trust's income from that dividend, its parts' whole (the dividend net of the interest kept back out of
         * it): the property's part of the dividend, of it, is the share from the property.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money incomeFromTheDividend = Money.ZERO;

        /**
         * The payer's shares the trust holds on the dividend's day: each contribution that bought them by what it gave,
         * the property's own its propertysParts. Left out, the part isn't of a holding of its own.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        @Valid
        Holding holding;

        public Optional<Holding> findHolding() {
            return Optional.ofNullable(holding);
        }

        /**
         * Given its share, a part isn't given its holding's figures too; its dividend's figures are of a holding of its
         * own.
         */
        // Bean Validation reads it by reflection, before @NotNull has refused a missing amount.
        @SuppressWarnings("unused")
        @JsonIgnore
        @AssertTrue(
                message = "a part's fromPropertyShare is given with its own holding's figures, or its dividend's"
                        + " figures without its holding")
        public boolean isShareOrHolding() {
            boolean dividend = !isNil(actualAmountOfDividend) || !isNil(incomeFromTheDividend);
            if (fromPropertyShare != null) {
                return holding == null && !dividend;
            }
            return holding != null || !dividend;
        }

        /** The trust's income from the dividend, net of the interest kept back out of it, is of the dividend. */
        // Bean Validation reads it by reflection.
        @SuppressWarnings({"unused", "ConstantValue"})
        @JsonIgnore
        @AssertTrue(message = "a part's incomeFromTheDividend is more than its actualAmountOfDividend")
        public boolean isIncomeOfTheDividend() {
            return actualAmountOfDividend == null
                    || incomeFromTheDividend == null
                    || !incomeFromTheDividend.isGreaterThan(actualAmountOfDividend);
        }

        /** Neither its share nor its own holding given: a part of its property's holdingOfIncomesAndGains. */
        boolean ofTheOneHolding() {
            return fromPropertyShare == null && holding == null;
        }

        /** Included in computing a specified individual's split income, so s. 75(2) doesn't apply to it. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(13)", name = "Exception from attribution rules")
        boolean splitIncome;

        /** It arises "during the existence of the person while the person is resident in Canada". */
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
        boolean personExistsAndResident;
    }

    /**
     * A dividend the trust received in the year on the payer's shares it holds, bought by the property's contributions
     * and others' (s. 74.3(1)(a)(ii)): the property's part of it is its holding's propertysParts' (Holding); of that
     * part, what the trust received for s. 82(1)(b) is at the share of its own dividend it didn't
     * designate (s. 104(19)).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class DividendReceived {

        /** Its actual amount. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(a)(ii)", name = "Trust's income from the property")
        @NotNull
        @PositiveOrZero
        Money actualAmount;

        /**
         * The payer's shares the trust holds on its day: each contribution that bought them by what it gave, the
         * property's own its propertysParts. A dividend on none of the property's is no income from it, so isn't given.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(a)(ii)", name = "Trust's income from the property")
        @NotNull
        @Valid
        Holding holding;

        /**
         * Of it, the parts s. 75(2) deems the income of a person the trust received other property from (the holding's
         * gifts held on its conditions): none of them the trust's, so neither designated nor received by it.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money attributedBySubsection75Point2 = Money.ZERO;

        /**
         * The portion of it the trust designated in respect of its beneficiaries (s. 104(19)(a)), deemed not received
         * by it for s. 82(1)(b): of the rest, the trust's own, the property's part is grossed up at the share not
         * designated. Left out, all the trust's own, as incomeFromProperty's dividends are with their portions not
         * designated left out: nothing grossed up.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "104(19)", name = "Designation in respect of taxable dividends")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        @PositiveOrZero
        Money designated;

        public Optional<Money> findDesignated() {
            return Optional.ofNullable(designated);
        }

        /** The payer on the T5 slip it came on; left out, its property's. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(a)(ii)", name = "Trust's income from the property")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        String payer;

        public Optional<String> findPayer() {
            return Optional.ofNullable(payer);
        }

        /** Filled by normalization: left out, the trust's own. */
        @JsonIgnore
        public Money getDesignated() {
            return findDesignated().orElseThrow(() -> new IllegalStateException("designated not normalized"));
        }

        /** Left out, what was designated is all the trust's own, at least nil. */
        @SuppressWarnings("ConstantValue")
        DividendReceived completed() {
            if (designated != null || actualAmount == null || attributedBySubsection75Point2 == null) {
                return this;
            }
            return withDesignated(trustsOwn().atLeastZero());
        }

        /** What s. 75(2) deems another's and what the trust designated are portions of the dividend. */
        // Bean Validation reads it by reflection.
        @SuppressWarnings({"unused", "ConstantValue"})
        @JsonIgnore
        @AssertTrue(
                message = "a dividend's attributedBySubsection75Point2 and designated add up to more than its"
                        + " actualAmount")
        public boolean isDesignatedOfTheDividend() {
            return actualAmount == null
                    || designated == null
                    || attributedBySubsection75Point2 == null
                    || !designated.plus(attributedBySubsection75Point2).isGreaterThan(actualAmount);
        }

        /** The property's part of the dividend is of the trust's own: s. 75(2)'s parts are other property's. */
        // Bean Validation reads it by reflection.
        @SuppressWarnings({"unused", "ConstantValue"})
        @JsonIgnore
        @AssertTrue(
                message =
                        "a dividend's property's part is more than its actualAmount less attributedBySubsection75Point2")
        public boolean isPropertysPartOfTheTrustsOwn() {
            if (actualAmount == null
                    || attributedBySubsection75Point2 == null
                    || holding == null
                    || !holding.isWellFormed()) {
                return true;
            }
            return !propertysPart().isGreaterThan(trustsOwn());
        }

        /** The property's part of it: its holding's propertysParts'. */
        Money propertysPart() {
            return holding.propertysPart(actualAmount);
        }

        /** The trust's own dividend: what s. 75(2) deems no one else's. */
        Money trustsOwn() {
            return actualAmount.minus(attributedBySubsection75Point2);
        }

        /** Of the trust's own, the portion not designated: received by it for s. 82(1)(b). */
        Money notDesignated() {
            return trustsOwn().minus(getDesignated());
        }
    }

    private static boolean isNil(@Nullable Money amount) {
        return amount == null || amount.isZero();
    }

    /** A loan's terms: whether it is lent for value (s. 74.5(2), s. 56(4.2)), and why it was made (s. 56(4.1)(b)). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @BeneficiariesPayouts
    public static class Loan {

        /** The interest charged a year. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)(a)", name = "Rate of interest")
        @NotNull
        @DecimalMin("0")
        @DecimalMax("1")
        Rate interestRate;

        /** In effect when the loan was made (Income Tax Regulations s. 4301(c)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)(a)(i)", name = "Prescribed rate")
        @NotNull
        @DecimalMin("0")
        @DecimalMax("1")
        Rate prescribedRate;

        /**
         * What parties dealing at arm's length would have agreed, having regard to all the circumstances, when the loan
         * was made; left out, not known, so the prescribed rate alone is the test.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)(a)(ii)", name = "Arm's length rate")
        @Statute(act = Act.INCOME_TAX_ACT, section = "56(4.2)(a)(ii)", name = "Arm's length rate")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        @DecimalMin("0")
        @DecimalMax("1")
        Rate armsLengthRate;

        public Optional<Rate> findArmsLengthRate() {
            return Optional.ofNullable(armsLengthRate);
        }

        /** The interest for the year and each year before it paid not later than 30 days after that year's end. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)(b)", name = "Interest paid within 30 days")
        @Statute(act = Act.INCOME_TAX_ACT, section = "56(4.2)(b)", name = "Interest paid within 30 days")
        boolean interestPaid;

        /**
         * One of the main reasons for making it was to reduce or avoid tax by having income from the property taxed in
         * a beneficiary's hands.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "56(4.1)(b)", name = "Main reasons for the loan")
        boolean mainReasons;

        /**
         * Each beneficiary other than the individual and their income for the year from the trust, one entry each:
         * what s. 56(4.1)(c)(i) may deem the individual's.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "56(4.1)(c)", name = "Income from the property")
        @Builder.Default
        List<@NotNull @Valid BeneficiaryIncome> beneficiariesIncome = List.of();
    }

    /** A beneficiary's income from the trust for the year, whole. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class BeneficiaryIncome {

        /** Who they are, each named once (the recipient on the trust's T3 slip): the response's key for them. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "56(4.1)(c)", name = "Income from the property")
        @NotBlank
        @NotNull
        String beneficiary;

        /**
         * Throughout each, s. 74.1 reaches their income from the lender's property, living apart or not (s. 74.5(3)):
         * the lender resident in Canada and the beneficiary their spouse or common-law partner (s. 74.1(1)), or, a
         * minor, the lender resident and the minor not 18 by the year's end (s. 74.1(2)). In order, none overlapping;
         * none where s. 74.1 never reaches them.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "74.1(1)",
                name = "Transfers and loans to spouse or common-law partner")
        @Builder.Default
        List<@NotNull @Valid Period> attributionPeriods = List.of();

        /** Each amount paid or payable to them in the year (s. 104(13)), each named once. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "56(4.1)(c)", name = "Income from the property")
        @Builder.Default
        List<@NotNull @Valid Payout> payouts = List.of();

        /**
         * s. 56(4.1)(c)(i)(A): of their income from the loan's property, the part s. 74.1 applies to (or would but for s.
         * 74.5(3)), given whole; the calculator takes at most that income.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "56(4.1)(c)(i)(A)", name = "Income section 74.1 applies to")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money attributedBySection74Point1 = Money.ZERO;

        /**
         * D: of what s. 74.3(1)(a) deemed, for s. 74.1, their income from the property the individual lent or
         * transferred to the trust, the part that relates to their attribution periods ("that relates to the period",
         * s. 74.1(1)), living apart or not (s. 74.5(3)): the calculator takes the loan's property's part of it as the
         * part s. 74.1 applies to. It is the s. 74.3 answer's transferor for that recipient, asked without the
         * living-apart periods.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "74.3(1)(a)",
                name = "Designated person's income from the property")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money deemedIncomeFromTheProperty = Money.ZERO;

        /** s. 74.1 reaches it: outside split income (s. 74.5(13)) and dated in the attribution periods. */
        boolean inThePeriods(Payout payout) {
            return !payout.isSplitIncome() && within(payout.getDate());
        }

        @SuppressWarnings("ConstantValue")
        boolean within(LocalDate day) {
            return attributionPeriods.stream()
                    .anyMatch(p -> p != null
                            && p.getStartDate() != null
                            && p.getEndDate() != null
                            && !day.isBefore(p.getStartDate())
                            && !day.isAfter(p.getEndDate()));
        }
    }

    /** An amount paid or payable to a loan's beneficiary in the year (s. 104(13)). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Payout {

        /**
         * What it is (a dividend's payer, day and type, the trust's investments' income), each once among the
         * beneficiary's payouts: the response's key for it.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "56(4.1)(c)", name = "Income from the property")
        @NotBlank
        @NotNull
        String payout;

        /** The day it relates to, in the year. */
        @NotNull
        LocalDate date;

        /** Before s. 74.3 moved any of it. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "104(13)(a)", name = "Income of beneficiary")
        @NotNull
        @PositiveOrZero
        Money amount;

        /** Of ThroughTrust.payers, the source it is out of; left out with its two shares given. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "56(4.1)(c)", name = "Income from the property")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        String payer;

        public Optional<String> findPayer() {
            return Optional.ofNullable(payer);
        }

        /** Included in computing their split income: s. 56(5) and s. 74.5(13) take it out. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "56(5)", name = "Exception for split income")
        boolean splitIncome;

        /** The lender is resident in Canada on its day. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "56(4.1)(c)", name = "Income from the property")
        boolean lenderResident;

        /**
         * The beneficiary is not dealing at arm's length with the lender on its day: related persons don't (s.
         * 251(1)(a)); whether a former spouse does after the divorce is a question of fact (s. 251(1)(c)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "56(4.1)(c)", name = "Income from the property")
        @Builder.Default
        boolean notDealingAtArmsLength = true;

        /**
         * Its part from property the loan enabled or assisted the trust to acquire, or property substituted for it,
         * given for a payout no payer's figures describe, with fromTheLentOrTransferredPropertyShare.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "56(4.1)(b)(ii)", name = "Property the loan enabled to acquire")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        @DecimalMin("0")
        @DecimalMax("1")
        @JsonSerialize(using = Rate.Exact.class)
        Rate fromPropertyShare;

        public Optional<Rate> findFromPropertyShare() {
            return Optional.ofNullable(fromPropertyShare);
        }

        /** Its part from all the property s. 74.3 reaches, given with fromPropertyShare. */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "74.3(1)(a)",
                name = "Designated person's income from the property")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        @DecimalMin("0")
        @DecimalMax("1")
        @JsonSerialize(using = Rate.Exact.class)
        Rate fromTheLentOrTransferredPropertyShare;

        public Optional<Rate> findFromTheLentOrTransferredPropertyShare() {
            return Optional.ofNullable(fromTheLentOrTransferredPropertyShare);
        }

        /** Its shares are worked from its payer. */
        boolean sharesLeftOut() {
            return fromPropertyShare == null;
        }
    }
}
