package com.jagsits.financial.personal.attribution;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.FromFirstStoredYear;
import com.jagsits.financial.common.reference.YearsRead;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * A year of one transfer or loan an individual made to a corporation (ITA s. 74.4(2)): the periods in the year
 * throughout which the individual is resident in Canada and the corporation is not a small business corporation, each
 * at one prescribed rate (Reg. 4301(c)); the transfer or the loan, with what s. 74.4(3) reads for its outstanding amount
 * at each time; the persons it may benefit, with what s. 74.5(5) reads for who is a designated person in respect of the
 * individual on each day, and their shares, which decide who is a specified shareholder as (a) reads it; what reduces
 * the interest.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@PeriodsInTheYear
@TransferOrLoan
@FromFirstStoredYear(CorporateAttributionCalculator.class)
public class CorporateAttributionRequest implements YearsRead {

    @NotNull
    @Min(2000)
    @Max(2200)
    Year year;

    /**
     * In order, none overlapping; none when the individual is resident in Canada with the corporation not a small
     * business corporation at no time in the year. Their days to a transfer's are none after it.
     */
    @Builder.Default
    List<@NotNull @Valid Period> periods = List.of();

    /** The transfer of property (s. 74.4(3)(a)); none for a loan. */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    @Valid
    Transfer transfer;

    /** The loan of money or property (s. 74.4(3)(b)); none for a transfer. */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    @Valid
    Loan loan;

    @Statute(act = Act.INCOME_TAX_ACT, section = "74.4(2)(e)", name = "Interest received on the transfer or loan")
    @NotNull
    @PositiveOrZero
    Money interestReceived;

    /**
     * The taxable dividends the individual received in the year on the shares received for the transfer or as
     * repayment of the loan, or substituted for them, while they were excluded consideration.
     */
    @Builder.Default
    List<@NotNull @Valid Dividend> dividendsOnShares = List.of();

    /**
     * The persons the transfer or loan may benefit, each with what makes them a designated person in respect of the
     * individual on a day (s. 74.5(5)), their shares and their split income from the benefit: (g) counts it for each who
     * is a designated person and a specified shareholder in a period the rule applies and a specified individual for
     * the year (s. 120.4(1)).
     */
    @Builder.Default
    List<@NotNull @Valid Person> persons = List.of();

    public Optional<Transfer> findTransfer() {
        return Optional.ofNullable(transfer);
    }

    public Optional<Loan> findLoan() {
        return Optional.ofNullable(loan);
    }

    /**
     * s. 74.4(3)(a): the property's fair market value at the transfer, less the consideration for it that isn't excluded
     * consideration, less what the transferor received in exchange for the excluded consideration taken for it (a
     * redemption of the shares, say).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Transfer {

        /** The periods after it start the day after. */
        @NotNull
        LocalDate date;

        @Statute(act = Act.INCOME_TAX_ACT, section = "74.4(3)(a)", name = "Fair market value of the property")
        @NotNull
        @PositiveOrZero
        Money fairMarketValue;

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "74.4(3)(a)(i)",
                name = "Consideration other than excluded consideration")
        @NotNull
        @PositiveOrZero
        Money consideration;

        /**
         * What the transferor received from the corporation, or from a person they deal with at arm's length, in
         * exchange for the excluded consideration taken for the property or substituted for it ((a)(ii)).
         */
        @Builder.Default
        List<@NotNull @Valid Receipt> exchanges = List.of();
    }

    /** s. 74.4(3)(b): each advance's principal amount when made, less the repayments received. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Loan {

        @Builder.Default
        List<@NotNull @Valid Advance> advances = List.of();

        @Builder.Default
        List<@NotNull @Valid Receipt> repayments = List.of();
    }

    /** Money lent on a day, or property lent at its fair market value then (s. 74.4(3)(b)(i), (ii)). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Advance {

        /** Outstanding from the day after. */
        @NotNull
        LocalDate date;

        @Statute(act = Act.INCOME_TAX_ACT, section = "74.4(3)(b)", name = "Principal amount of the loan")
        @NotNull
        @PositiveOrZero
        Money principalAmount;
    }

    /** Consideration or a repayment received on a day, at its fair market value then. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Receipt {

        /** It reduces the outstanding amount from the day after. */
        @NotNull
        LocalDate date;

        /** At the time of receipt (s. 74.4(3)(a)(ii), (b)). */
        @NotNull
        @PositiveOrZero
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.4(3)(a)", name = "Fair market value of the property")
        Money fairMarketValue;

        /**
         * Indebtedness, a share of a corporation's capital stock or a right to either (s. 74.4(1) "excluded
         * consideration"): it reduces nothing.
         */
        boolean excludedConsideration;
    }

    /**
     * A person the transfer or loan may benefit: the facts of s. 74.5(5) and (4), their shares, which make them a
     * specified shareholder or not (s. 74.4(2)(a)), their facts for "specified individual" (s. 120.4(1)) and their
     * split income from the benefit.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Person {

        @NotNull
        PersonId id;

        /**
         * Under 18 to the day before their 18th birthday (s. 74.5(5)(b)); 17 before the year or not ("specified
         * individual" (b)).
         */
        @NotNull
        LocalDate birthDate;

        /** In the year, in order, none overlapping: the days they're the individual's spouse or common-law partner. */
        @Builder.Default
        List<@NotNull @Valid Dates> spousePeriods = List.of();

        /**
         * In the year, in order, none overlapping: the days the individual lives separate and apart from them by reason
         * of a breakdown of their marriage or common-law partnership, in which no amount is included in respect of
         * them as a spouse (s. 74.5(4)).
         */
        @Builder.Default
        List<@NotNull @Valid Dates> livingApartPeriods = List.of();

        /** Deals with the individual at arm's length (s. 251): under 18, a designated person only as a niece or nephew. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "251(1)", name = "Arm's length")
        boolean atArmsLength;

        /** The individual's niece or nephew (s. 74.5(5)(b)(ii)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(5)(b)", name = "Designated person")
        boolean nieceOrNephew;

        /**
         * The shares of each class of the capital stock of the corporation, or of another corporation related to it
         * that isn't a small business corporation, they own directly or indirectly at a time in the year, as s.
         * 74.4(2)(a) reads s. 248(1) "specified shareholder": without its (a) and (d), a trust's shares theirs in
         * proportion to their beneficial interest's fair market value ((b)) or, their share depending on a discretion,
         * all of them ((e)). One owning 10% or more of a class's issued shares at any time in the year is a specified
         * shareholder in the year.
         */
        @Builder.Default
        List<@NotNull @Valid SharesOwned> sharesOwned = List.of();

        /**
         * Not resident in Canada at the end of the year or, dying in it, immediately before the death: not a specified
         * individual ("specified individual" (a)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"specified individual\"", name = "Specified individual")
        boolean notResidentInCanada;

        /**
         * Not 17 before the year and no parent of theirs resident in Canada at any time in it: not a specified
         * individual ("specified individual" (b)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"specified individual\"", name = "Specified individual")
        boolean noParentResidentInCanada;

        /**
         * The taxable dividends they received that can reasonably be considered part of the benefit sought and are in
         * their split income.
         */
        @Builder.Default
        List<@NotNull @Valid Dividend> splitIncomeDividends = List.of();
    }

    /** A class's shares a person owns at a time in the year, and the class's issued shares then. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class SharesOwned {

        @NotNull
        @PositiveOrZero
        BigDecimal owned;

        @NotNull
        @Positive
        BigDecimal issued;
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

        /** A whole percent: (c) gives the rate under (a)(i), rounded to the next higher whole percentage. */
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "4301(c)", name = "Prescribed rate of interest")
        @NotNull
        @DecimalMin("0")
        @DecimalMax("1")
        @Digits(integer = 1, fraction = 2)
        Rate prescribedRate;
    }

    /** From the first day to the last, both included. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Dates {

        @NotNull
        LocalDate startDate;

        @NotNull
        LocalDate endDate;
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Dividend {

        /**
         * Paid, before the gross-up: the actual amount of the T5's box 24 where the type is eligible, box 10 where it
         * is other than eligible.
         */
        @FormLine(
                form = Form.T5,
                line = "24",
                name = "Actual amount of eligible dividends",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T5,
                line = "10",
                name = "Actual amount of dividends other than eligible dividends",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        Money amount;

        /**
         * Eligible (T5 box 24) or other than eligible (box 10); the calculator grosses it up at the year's rate (s.
         * 82(1)(b)).
         */
        @NotNull
        @TaxableDividend
        DividendType type;

        /** Deemed received by s. 84 (a redemption of the shares, say): not a dividend (f) counts. */
        boolean deemedBySection84;
    }

    @SuppressWarnings("ConstantValue")
    @Override
    public List<YearRead> yearsRead() {
        return year == null ? List.of() : List.of(YearRead.of(year, "year"));
    }
}
