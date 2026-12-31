package com.jagsits.financial.estate;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.capital.CapitalPropertyRules;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.InstalmentBases;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.TrustDispositionDays;
import com.jagsits.financial.common.TrustTaxationYears;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.RecipientId;
import com.jagsits.financial.common.reference.FromFirstStoredYear;
import com.jagsits.financial.common.reference.YearsRead;
import com.jagsits.financial.common.validation.NoOasRecoveryBase;
import com.jagsits.financial.personal.tax.BeneficiaryCode;
import com.jagsits.financial.personal.tax.T3Policy;
import jakarta.validation.GroupSequence;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.annotation.JsonSerialize;

@AllocationsWithinIncome
@DiesBeforeTheYearEnds
@EstateNetCapitalLossYears
@EstateNonCapitalLossYears
@EstateFiscalPeriodsOnOneDay
@MinimumTaxCarryoverYears
@HoldingsDistributed
@HoldingsWoundUp
@GainAtDeathOfAGraduatedRateEstate
@ReceivedInTheYear
@LifetimeBenefitTrust
@DonationsClaimedByTheDeceasedWithinDonations
@DonationsClaimedWithinLimit(groups = EstateIncomeTaxRequest.Claims.class)
@NetCapitalLossDeductionWithinLimit(groups = EstateIncomeTaxRequest.Claims.class)
@NonCapitalLossDeductionWithinLimit(groups = EstateIncomeTaxRequest.Claims.class)
@MinimumTaxCarryoverClaimedWithinLimit(groups = EstateIncomeTaxRequest.Claims.class)
@GroupSequence({EstateIncomeTaxRequest.class, EstateIncomeTaxRequest.Claims.class})
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@FromFirstStoredYear(EstateIncomeTaxCalculator.class)
public class EstateIncomeTaxRequest implements YearsRead {

    @JsonProperty
    @Min(2000)
    @Max(2200)
    @Getter(AccessLevel.NONE)
    @Nullable
    Year year;

    /** Indexes brackets for years after the latest reference data. Defaults to 0. */
    @NotNull
    @DecimalMin("-0.1")
    @DecimalMax("0.2")
    @Builder.Default
    @Given
    Rate inflationRate = Rate.ZERO;

    /**
     * The prices brackets past the latest reference data are indexed with, a rate of their own in some years (a
     * path's); left out: inflationRate from the year.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    InflationIndexRequest prices;

    @NotNull
    @Builder.Default
    Province province = Province.DEFAULT;

    /** The T3's "Type of trust" (T4013, Code number for the type of trust). */
    @NotNull
    @Builder.Default
    TrustType trustType = TrustType.GRADUATED_RATE_ESTATE;

    /**
     * The T3's date of death, a graduated rate estate's: it is one at a time no more than 36 months after the death (s.
     * 248(1) "graduated rate estate" (a)), so a year that ends past them is taxed as another trust's.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.INCOME_TAX_ACT, section = "248(1) \"graduated rate estate\"", name = "Graduated rate estate")
    LocalDate dateOfDeath;

    /**
     * The T3's tax year end, in the year: a graduated rate estate's year ends where its accounts are made up to, and at
     * the latest when its 36 months do (s. 249(1)(b), (4.1)), so its last year can be a short one; any other trust's,
     * the one that follows those 36 months included, on December 31. Left out, December 31.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.INCOME_TAX_ACT, section = "249(1)", name = "Definition of taxation year")
    LocalDate taxYearEnd;

    /**
     * The T3's date the trust was created: an alter ego or joint trust's after 1999 (ITA s. 104(4)(a)(ii.1)), its
     * settlor 65 or older that day (s. 104(4)(a)(iv)). The 21-year days count from it (s. 104(4)(b), (c); an alter
     * ego or joint trust's from its lifetime beneficiary's death): left out, none.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @TrustCreatedInTime
    LocalDate trustCreated;

    /** An alter ego or joint trust's settlor's date of birth, for their age when the trust was created. */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate settlorDateOfBirth;

    /**
     * The T3's "Did the lifetime beneficiary under the trust die in the year?", an alter ego or joint trust's: the
     * settlor's death, a joint trust's the later of the two (s. 104(4)(a)). The year that includes it ends at the end of
     * that day (s. 104(13.4)(a)), so taxYearEnd is it or, for the year that follows, December 31. May also be after the
     * year's end when refiling an earlier year for a loss carried back across the death so s. 111(1)(a)/(b) count the
     * short year ending on the death. Left out, they're alive.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "104(13.4)(a)",
            name = "Death of beneficiary — spousal and similar trusts")
    LocalDate lifetimeBeneficiaryDateOfDeath;

    /** Schedule 1; a net loss is negative: its allowable part can go to the deceased's final return (s. 164(6)). */
    @NotNull
    @Builder.Default
    @FormLine(
            form = Form.T3_SCHEDULE_1,
            line = "21",
            name = "Total capital gains (or losses)",
            precision = Precision.CENTS)
    Money capitalGains = Money.ZERO;

    /** Of capitalGains, the gains (a loss negative) the trust's own T3 information slips report, from its investments. */
    @NotNull
    @Builder.Default
    @FormLine(
            form = Form.T3_SCHEDULE_1,
            line = "1100",
            name = "T3 information slips – Capital gains (or losses)",
            precision = Precision.CENTS)
    Money informationSlipsCapitalGains = Money.ZERO;

    /**
     * Capital gains on gifts of publicly listed securities to qualified donees (T3 Schedule 12 line 6, from Schedule
     * 1A): nil regular taxable capital gain (s. 38(a.1)) and no 25% s. 118.1(1) B addition to the 75% net income
     * donation limit; 30% included in adjusted taxable income for minimum tax (s. 127.52(1)(d.1)). Capital losses on
     * gifted securities remain regular losses in capitalGains (s. 38(b)).
     */
    @FormLine(
            form = Form.T3_SCHEDULE_1,
            line = "17",
            name = "Capital gains on gifts of certain capital property eligible for the 0% inclusion rate",
            precision = Precision.CENTS)
    @FormLine(
            form = Form.T3_SCHEDULE_12,
            line = "6",
            name = "Capital gains of gifts of publicly listed securities",
            precision = Precision.CENTS)
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "38(a.1)",
            name = "Taxable capital gain on gift of qualifying securities")
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "127.52(1)(d.1)",
            name = "Gifted securities capital gains in adjusted taxable income")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money giftedSecuritiesCapitalGains = Money.ZERO;

    /**
     * Form T1055's capital gains, net (a loss negative): the deemed disposition of the trust's capital property at fair
     * market value (s. 104(4)), with capitalGains in the taxable capital gains (T3 line 1). In the year of an alter ego
     * or joint trust's lifetime beneficiary's death, what's paid out is deducted only past its taxable part (s.
     * 104(6)(b) B(i)(B)).
     */
    @NotNull
    @Builder.Default
    @Statute(act = Act.INCOME_TAX_ACT, section = "104(4)", name = "Deemed disposition by trust")
    Money deemedDispositionGains = Money.ZERO;

    /** Actual amounts (the gross-up is applied). */
    @FormLine(
            form = Form.T3_SCHEDULE_8,
            line = "2",
            name = "Actual amount of eligible dividends",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money eligibleDividends = Money.ZERO;

    @FormLine(
            form = Form.T3,
            line = "3A",
            name = "Actual amount of dividends other than eligible dividends",
            precision = Precision.CENTS)
    @FormLine(
            form = Form.T3_SCHEDULE_8,
            line = "8110",
            name = "Actual amount of dividends other than eligible dividends",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money nonEligibleDividends = Money.ZERO;

    @FormLine(form = Form.T3, line = "5", name = "Other investment income", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money investmentIncome = Money.ZERO;

    @FormLine(form = Form.T3, line = "12", name = "Other income", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money otherIncome = Money.ZERO;

    /** Before the foreign tax withheld; the trust's own, not what s. 75(2) makes a contributor's. */
    @FormLine(form = Form.T3, line = "4", name = "Foreign investment income", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money foreignIncome = Money.ZERO;

    /** Foreign tax withheld on it: credited (federal, then provincial) up to the limit on it; above, deducted. */
    @FormLine(form = Form.T5, line = "16", name = "Foreign tax paid", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money foreignTaxPaid = Money.ZERO;

    /**
     * Interest on money borrowed to earn income from property, and the other charges of Schedule 8 (s. 20(1)(c), (bb)):
     * deducted before the allocations, which are at most the income left (s. 104(6)(b)); past the income, a non-capital
     * loss (s. 111(8)).
     */
    @FormLine(form = Form.T3, line = "15", name = "Carrying charges and interest expenses", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money carryingCharges = Money.ZERO;

    /**
     * Net capital losses of other years not yet applied, as assessed: one balance for each taxation year a loss was
     * incurred in, keyed by that year's last day (the loss year: two of a trust's taxation years may end in one
     * calendar year, s. 249(4.1), s. 104(13.4)(a)), as CRA keeps them (T4037 ch. 5). Each is the allowable part at its
     * loss year's inclusion rate: the law's for the calendar year it ends in, one-half for every loss year the request
     * may give (s. 38(a)), or a stress case's from its year; line 35 deducts it at the year's rate (s. 111(1.1)(a)),
     * oldest first (s. 111(3)(b)(ii)). A day that is no taxation year of the trust's last day, a loss year ending from
     * 1988 to 2000, the year itself, or a year more than three taxation years after it is refused.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
    @Builder.Default
    Map<LocalDate, @NotNull @PositiveOrZero Money> netCapitalLosses = Map.of();

    /**
     * Of the net capital losses, the amount claimed this year (s. 111(1)(b), "such portion as the taxpayer may claim"),
     * at most the losses; one past the year's taxable capital gains (s. 111(1.1)(a)(i), the gains paid out included,
     * s. 75(2)'s not) is taken to them, the whole claim used up all the same (s. 111(3)(a)(i.1)). What it takes past
     * the gains the estate keeps comes off the gains it may designate to beneficiaries (s. 104(21)(d), (21.3) D), the
     * rest of theirs their other income. Left out, the gains kept's.
     */
    @FormLine(form = Form.T3, line = "35", name = "Net capital losses of other years", precision = Precision.CENTS)
    @PositiveOrZero
    @Nullable
    Money netCapitalLossDeduction;

    /**
     * Non-capital losses of other years not yet applied, as assessed: one balance for each taxation year a loss was
     * incurred in, keyed by that year's last day, as netCapitalLosses is. Line 34 deducts those of the 20 taxation
     * years immediately preceding, counted in the trust's own, and of the 3 immediately following (s. 111(1)(a)),
     * oldest first (s. 111(3)(b)(i)); one older, or of a taxation year ending before 2006, has expired and is warned
     * of, as is what is left of one 20 taxation years old at the year's end. A day that is no taxation year of the
     * trust's last day, the year itself, or a year more than three taxation years after it is refused.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
    @Builder.Default
    Map<LocalDate, @NotNull @PositiveOrZero Money> nonCapitalLosses = Map.of();

    /**
     * Of the non-capital losses, the amount claimed this year (s. 111(1)(a), "such portion as the taxpayer may claim"),
     * at most the losses not expired; one past what net income less line 35 leaves takes taxable income to nil and is
     * used up all the same. Left out, what that leaves.
     */
    @FormLine(form = Form.T3, line = "34", name = "Non-capital losses of other years", precision = Precision.CENTS)
    @PositiveOrZero
    @Nullable
    Money nonCapitalLossDeduction;

    /**
     * The trust's gifts of the year and the five before not yet deducted (s. 118.1(1) "total charitable gifts"
     * (c)(ii)(A)), and a graduated rate estate's s. 118.1(5.1) gifts of a later year of the estate's while it was one
     * ((c)(ii)(B)); a gift by will is the estate's (s. 118.1(5)).
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(1)", name = "Total charitable gifts")
    Money donations = Money.ZERO;

    /**
     * Of the donations, the graduated rate estate's s. 118.1(5.1) gifts the deceased's final return and the year before
     * deducted ((c)(i)(C)): no T3 of the estate's may claim them too, the gift counted "to the extent it is not
     * otherwise included" in any individual's deduction.
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @FormLine(
            form = Form.T3_SCHEDULE_11A,
            line = "11117",
            name = "Donations and gifts applied to the deceased individual's final or preceding return",
            precision = Precision.CENTS)
    @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(1)", name = "Total charitable gifts")
    Money donationsClaimedByTheDeceased = Money.ZERO;

    /**
     * Of the donations, the amount claimed this year (s. 118.1(3), "such amount as the individual claims"); one past
     * 75% of net income (s. 118.1(1) "total gifts") is taken to it, and the rest carries forward. Left out, the claim
     * that leaves the year's tax, federal and provincial, least, and of those the least.
     */
    @FormLine(
            form = Form.T3_SCHEDULE_11A,
            line = "11125",
            name = "Donations claimed for the current tax year",
            precision = Precision.CENTS)
    @PositiveOrZero
    @Nullable
    Money donationsClaimed;

    /**
     * The additional taxes for minimum tax of the 7 taxation years before not yet deducted (s. 120.2(1)(a)): deducted
     * this year down to the minimum amount, a graduated rate estate's too (s. 120.2(1)(b)), with the province's credit
     * for it; the rest, with the year's own, carries to the next. Where minimumTaxCarriedForward is omitted, treated as
     * arising in the taxation year immediately preceding, so refused in the trust's first; mutually exclusive with
     * minimumTaxCarriedForward.
     */
    @FormLine(
            form = Form.T3_SCHEDULE_12,
            line = "12680",
            name = "Minimum tax carryover from the seven previous tax years",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money minimumTaxCarryover = Money.ZERO;

    /**
     * Additional taxes for minimum tax of earlier taxation years not yet deducted (s. 120.2(1)(a), T3 Schedule 12 line
     * 89), keyed by the last day of the taxation year in which they arose: only those of the seven taxation years
     * immediately preceding, counted in the trust's own taxation years, may be applied, oldest first (FIFO); older
     * amounts expire unused. Mutually exclusive with a lump minimumTaxCarryover.
     */
    @FormLine(
            form = Form.T3_SCHEDULE_12,
            line = "12680",
            name = "Minimum tax carryover from the seven previous tax years",
            precision = Precision.CENTS)
    @Statute(act = Act.INCOME_TAX_ACT, section = "120.2(1)", name = "Minimum tax carry-over")
    @Builder.Default
    Map<LocalDate, @NotNull @PositiveOrZero Money> minimumTaxCarriedForward = Map.of();

    /**
     * Of the carryover, the amount claimed this year (s. 120.2(1), "such amount as the individual claims"), at most the
     * carryover; one past what (b) allows, the tax before the foreign tax credit past the minimum amount, is taken to
     * it. Left out, the most (b) allows.
     */
    @FormLine(
            form = Form.T3_SCHEDULE_12,
            line = "98",
            name = "Minimum tax carryover applied this year",
            precision = Precision.CENTS)
    @PositiveOrZero
    @Nullable
    Money minimumTaxCarryoverClaimed;

    /**
     * Of the foreign tax the trust keeps that s. 20(11) doesn't deduct, the part deducted from its income (s. 20(12),
     * "any amount that the taxpayer claims that does not exceed the non-business-income tax paid"), then not credited
     * (s. 126(7) "non-business-income tax" (c)); refused past it. Left out, as policy.foreignTaxDeduction has it.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "20(12)", name = "Foreign non-business income tax deduction")
    @PositiveOrZero
    @Nullable
    Money foreignNonBusinessIncomeTaxDeducted;

    /**
     * The federal foreign tax credit claimed (s. 126(1)(a), "such part of any non-business-income tax paid ... as the
     * taxpayer may claim"), refused past the foreign tax the trust keeps less what s. 20(11) and (12) deduct; one past
     * the limit of s. 126(1)(b) is taken to it. Left out, the most the limit allows.
     */
    @FormLine(
            form = Form.T3_SCHEDULE_11,
            line = "11180",
            name = "Federal foreign tax credit",
            precision = Precision.CENTS)
    @PositiveOrZero
    @Nullable
    Money foreignTaxCreditClaimed;

    /**
     * The preceding taxation year's instalment bases, one a tax (a trust is an individual, s. 104(2)): Part I's (Reg.
     * 5300: T3 line 47), Part X.5's (s. 204.94(4)) and the province's under its own Act (the province's T3 form's tax,
     * less what that Act deems paid); the prior-year option's (s. 156(1)(a)(ii)). Their total is its net tax owing (s.
     * 156.1(1)), the request giving nothing withheld.
     */
    @NotNull
    @Valid
    @NoOasRecoveryBase
    @Builder.Default
    InstalmentBases instalmentBasesLastYear = InstalmentBases.NONE;

    /**
     * The second preceding taxation year's, the same: the no-calculation option's (s. 156(1)(b)) and the threshold's
     * (s. 156.1(2)(b)).
     */
    @NotNull
    @Valid
    @NoOasRecoveryBase
    @Builder.Default
    InstalmentBases instalmentBasesYearBefore = InstalmentBases.NONE;

    /**
     * What the trust paid by instalments toward this return, off its total tax payable for the balance owing or the
     * refund (line 78); the answer's instalments are what was due, not what was paid.
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @FormLine(form = Form.T3, line = "51", name = "Tax paid by instalments", precision = Precision.CENTS)
    Money instalmentsPaid = Money.ZERO;

    /**
     * T3 line 28: what's paid out but designated taxed in the estate (s. 104(13.1), (13.2)), each beneficiary's slip
     * shrinking in proportion; invalid, so filed as nil with a warning, where taxable income with it is above nil
     * (s. 104(13.3)). Left out, as policy.amountsDesignated has it.
     */
    @Valid
    @Nullable
    AmountsDesignated amountsDesignated;

    /**
     * T3 line 29: of line 27, what's paid out of the trust's income, the amount the trust claims under s. 104(6)(b)
     * ("the amount that the trust claims not exceeding" A − B), with what s. 75(2) makes a contributor's; refused past
     * line 27 less line 28 (s. 104(13.1) D, s. 104(13.2)(ii)) or below s. 75(2)'s. What's neither claimed nor
     * designated stays in the beneficiaries' income (s. 104(13)) and in the trust's. Left out, as
     * policy.incomeAllocations has it.
     */
    @FormLine(form = Form.T3, line = "29", name = "Total deductible income allocations", precision = Precision.CENTS)
    @PositiveOrZero
    @Nullable
    Money incomeAllocations;

    /** The policy each election the request leaves out is chosen by. */
    @NotNull
    @Valid
    @Builder.Default
    T3Policy policy = T3Policy.DEFAULT;

    @Builder.Default
    List<@Valid @NotNull Allocation> allocations = List.of();

    /** Its property distributed in the year to beneficiaries in satisfaction of their capital interests (s. 107(2)). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "107(2)", name = "Distribution by personal trust")
    @Builder.Default
    List<@Valid @NotNull Distribution> distributions = List.of();

    /**
     * Its capital property (other than depreciable property) as the year's distributions find it: at the end of the
     * year's s. 104(4) day, what it still holds is deemed disposed of at its fair market value and reacquired at it. A
     * distribution may take a share of a holding.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "104(4)", name = "Deemed disposition by trust")
    @Builder.Default
    List<@Valid @NotNull Holding> holdings = List.of();

    /** T3 line 28's two parts. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class AmountsDesignated {

        /**
         * s. 104(13.1)'s, "not exceeding" its share of what s. 104(13) would include less what s. 104(6) deducts and
         * s. 104(13.2)'s: reduces each beneficiary's remaining gains, other income, foreign income, non-eligible
         * dividends and eligible dividends in order.
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "104(13.1)", name = "Amounts deemed not paid")
        Money income = Money.ZERO;

        /** s. 104(13.2)'s, of the taxable capital gains s. 104(21) designates. */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "104(13.2)", name = "Idem")
        Money taxableCapitalGains = Money.ZERO;
    }

    /** The T3's codes for the type of trust (T4013). */
    public enum TrustType {
        /** Code 903: the estate that arose on the death and designated itself a graduated rate estate (s. 248(1)). */
        GRADUATED_RATE_ESTATE,
        /** Code 900: a testamentary trust that isn't, such as an estate that didn't designate itself one. */
        TESTAMENTARY_TRUST,
        /** Code 300: an inter vivos trust (other trust), such as a family trust. */
        INTER_VIVOS_TRUST,
        /**
         * Code 336: an alter ego trust (s. 248(1)): created after 1999 by a settlor 65 or older, who alone receives its
         * income and may use its capital while alive (s. 104(4)(a)(iv)(A)).
         */
        ALTER_EGO_TRUST,
        /**
         * Code 335: a joint spousal or common-law partner trust (s. 248(1)): created after 1999 by a settlor 65 or
         * older, the settlor and their spouse or common-law partner together receiving its income, and alone using its
         * capital, until the later of their deaths (s. 104(4)(a)(iv)(B), (C)).
         */
        JOINT_SPOUSAL_OR_COMMON_LAW_PARTNER_TRUST;

        /** A trust s. 104(4)(a) reaches through (iv): its deemed disposition is at the lifetime beneficiary's death. */
        public boolean isLifetimeBenefit() {
            return this == ALTER_EGO_TRUST || this == JOINT_SPOUSAL_OR_COMMON_LAW_PARTNER_TRUST;
        }
    }

    /** The checks that work the return out, once the rest of the request is valid. */
    interface Claims {}

    @Override
    public List<YearRead> yearsRead() {
        return findYear().map(year -> List.of(YearRead.of(year, "year"))).orElse(List.of());
    }

    Optional<Year> findYear() {
        return Optional.ofNullable(year);
    }

    public Optional<InflationIndexRequest> findPrices() {
        return Optional.ofNullable(prices);
    }

    Optional<LocalDate> findDateOfDeath() {
        return Optional.ofNullable(dateOfDeath);
    }

    Optional<LocalDate> findTaxYearEnd() {
        return Optional.ofNullable(taxYearEnd);
    }

    Optional<LocalDate> findTrustCreated() {
        return Optional.ofNullable(trustCreated);
    }

    Optional<LocalDate> findSettlorDateOfBirth() {
        return Optional.ofNullable(settlorDateOfBirth);
    }

    Optional<LocalDate> findLifetimeBeneficiaryDateOfDeath() {
        return Optional.ofNullable(lifetimeBeneficiaryDateOfDeath);
    }

    /**
     * The taxation year that includes the day s. 104(4)(a) fixes, the lifetime beneficiary's death: s. 104(13.4)(a)
     * ends it at the end of that day.
     */
    @JsonIgnore
    boolean isLifetimeBeneficiaryDeathYear() {
        return getTrustType().isLifetimeBenefit()
                && findLifetimeBeneficiaryDateOfDeath()
                        .filter(death -> death.equals(getTaxYearEnd()))
                        .isPresent();
    }

    /**
     * An alter ego or joint trust whose lifetime beneficiary's death "has not occurred before the beginning of the
     * year" (s. 104(6)(b) B(i)): alive, or dying in the year, which s. 104(13.4)(a) ends on the death.
     */
    @JsonIgnore
    boolean isLifetimeBenefitBeforeDeath() {
        return getTrustType().isLifetimeBenefit()
                && findLifetimeBeneficiaryDateOfDeath()
                        .filter(death -> getTaxYearEnd().isAfter(death))
                        .isEmpty();
    }

    /** The year's end as given, else December 31 of the year. */
    @JsonIgnore
    LocalDate getTaxYearEnd() {
        return findTaxYearEnd().orElseGet(() -> getYear().atDay(getYear().length()));
    }

    /** Its taxation year, from its first day ({@link #getTaxYearStart}) to its end as given. */
    TaxYear taxYear(EstateRules rules) {
        return TaxYear.builder()
                .start(getTaxYearStart(rules))
                .end(getTaxYearEnd())
                .build();
    }

    /**
     * Its taxation years about the return's, each by its last day: a graduated rate estate's from the death, another
     * testamentary trust's fiscal periods to the end of 2015 (s. 249(4.1)(a)(ii)), an alter ego or joint trust's with
     * the year its lifetime beneficiary's death ended (s. 104(13.4)(a)), an inter vivos trust's calendar years (s.
     * 249(1)(c)); none until the year, the type of trust and a graduated rate estate's death are
     * given, as its validators ask before the request is known to be whole.
     */
    @SuppressWarnings("ConstantValue")
    Optional<TrustTaxationYears> findTaxationYears(EstateRules rules) {
        if (findYear().isEmpty() || trustType == null) {
            return Optional.empty();
        }
        LocalDate ends = getTaxYearEnd();
        return switch (getTrustType()) {
            case GRADUATED_RATE_ESTATE ->
                findDateOfDeath().map(death -> fiscalPeriodsFrom(death, rules.lastFiscalPeriodEnds(death)));
            case ALTER_EGO_TRUST, JOINT_SPOUSAL_OR_COMMON_LAW_PARTNER_TRUST ->
                Optional.of(findLifetimeBeneficiaryDateOfDeath()
                        .<TrustTaxationYears>map(death -> TrustTaxationYears.AfterALifetimeBeneficiarysDeath.builder()
                                .ends(ends)
                                .lifetimeBeneficiaryDeath(death)
                                .created(trustCreated)
                                .build())
                        .orElseGet(() -> TrustTaxationYears.calendar(getYear(), trustCreated)));
            case TESTAMENTARY_TRUST ->
                Optional.of(fiscalPeriodsFrom(
                        findTrustCreated().orElseGet(() -> rules.getTrustsFrom().atDay(1)),
                        rules.getTestamentaryTrustFiscalPeriodsUntil()));
            case INTER_VIVOS_TRUST -> Optional.of(TrustTaxationYears.calendar(getYear(), trustCreated));
        };
    }

    /**
     * A testamentary trust's years, fiscal periods from {@code begins} to {@code last}: the day its accounts were made
     * up to (s. 249(5): one day of the year) is the one the loss years and carryover years the request names before
     * {@code last} fall on, which every other such year is then held to; where they fall on more than one, none of
     * them says which ({@link EstateFiscalPeriodsOnOneDay} refuses them).
     */
    private TrustTaxationYears fiscalPeriodsFrom(LocalDate begins, LocalDate last) {
        return TrustTaxationYears.FiscalPeriodsThenCalendarYears.builder()
                .ends(getTaxYearEnd())
                .begins(begins)
                .lastFiscalPeriodEnds(last)
                .build()
                .withAccountsMadeUpToADayOf(yearsNamed());
    }

    /** Every loss year and carryover year the request names. */
    @SuppressWarnings("ConstantValue")
    List<LocalDate> yearsNamed() {
        return Stream.of(netCapitalLosses, nonCapitalLosses, minimumTaxCarriedForward)
                .filter(Objects::nonNull)
                .flatMap(byYear -> byYear.keySet().stream())
                .filter(Objects::nonNull)
                .toList();
    }

    /** {@link #findTaxationYears} of a request validation has passed. */
    TrustTaxationYears taxationYears(EstateRules rules) {
        return findTaxationYears(rules).orElseThrow(() -> new IllegalStateException("No year or no date of death"));
    }

    /**
     * The first day of the taxation year: January 1, or the day after an earlier year ended in the calendar year, at
     * the end of the estate's 36 months as a graduated rate estate (s. 249(4.1)) or on a lifetime beneficiary's death
     * (s. 104(13.4)(a)).
     */
    private LocalDate getTaxYearStart(EstateRules rules) {
        LocalDate january = getYear().atDay(1);
        var ended = switch (getTrustType()) {
            case GRADUATED_RATE_ESTATE -> findDateOfDeath().map(rules::lastDayAsGraduatedRateEstate);
            case ALTER_EGO_TRUST, JOINT_SPOUSAL_OR_COMMON_LAW_PARTNER_TRUST -> findLifetimeBeneficiaryDateOfDeath();
            case TESTAMENTARY_TRUST, INTER_VIVOS_TRUST -> Optional.<LocalDate>empty();
        };
        return ended.filter(day -> !day.isBefore(january) && day.isBefore(getTaxYearEnd()))
                .map(day -> day.plusDays(1))
                .orElse(january);
    }

    /**
     * s. 112(3.2)(a)(iii): a graduated rate estate in one of its "first three taxation years", or its first for a death
     * before the day the rules give (S.C. 2026, c. 3, s. 40(4)). Its years end on the day this one does (s. 249(5): no
     * change without the Minister's concurrence), the first on that day's first occurrence on or after the death. The
     * short year its 36 months end (s. 249(4.1)) is never among them: the third ends before the 36 months' last day,
     * and that day's own first occurrence is the death's.
     */
    boolean isInGraduatedRateEstatesFirstYears(CapitalPropertyRules rules, EstateRules estateRules) {
        if (getTrustType() != TrustType.GRADUATED_RATE_ESTATE
                || getTaxYearEnd().isAfter(estateRules.lastDayAsGraduatedRateEstate(getDateOfDeath()))) {
            return false;
        }
        var years = EstateTaxationYears.endingOn(getDateOfDeath(), MonthDay.from(getTaxYearEnd()));
        return !getTaxYearEnd().isAfter(years.ends(rules.estatesFirstTaxationYears(getDateOfDeath())));
    }

    /** A graduated rate estate's, which validation requires. */
    @JsonIgnore
    LocalDate getDateOfDeath() {
        return findDateOfDeath().orElseThrow(() -> new IllegalStateException("No date of death"));
    }

    @JsonIgnore
    public Year getYear() {
        return findYear().orElseThrow(() -> new IllegalStateException("No year until the calculator fills it in"));
    }

    /**
     * The taxation year's s. 104(4) day (TrustDispositionDays), counted from trustCreated: none without it, none after
     * the year's end, and a lifetime beneficiary's death only in the year s. 104(13.4)(a) ends on it.
     */
    @JsonIgnore
    Optional<LocalDate> findDeemedDispositionDay() {
        var created = findTrustCreated();
        if (created.isEmpty()) {
            return Optional.empty();
        }
        var death =
                getTrustType().isLifetimeBenefit() ? findLifetimeBeneficiaryDateOfDeath() : Optional.<LocalDate>empty();
        return TrustDispositionDays.in(getYear(), created.get(), getTrustType().isLifetimeBenefit(), death.orElse(null))
                .filter(day -> !day.isAfter(getTaxYearEnd()))
                .filter(day -> !death.equals(Optional.of(day)) || isLifetimeBeneficiaryDeathYear());
    }

    /**
     * A distribution of the trust's property to a beneficiary (s. 107(2)): what it distributes, s. 107(4)'s and (4.1)'s
     * facts, and s. 40(3.3)'s.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Distribution {

        /** The beneficiary. */
        @NotNull
        @NotBlank
        String name;

        /**
         * Its day, which a share of a holding needs: on or before the s. 104(4) day, it comes before that day's end.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate date;

        @NotEmpty
        @Builder.Default
        List<@Valid @NotNull DistributedProperty> properties = List.of();

        /**
         * s. 107(4.1)(b): s. 75(2) applied to property of the trust at a time before the distribution (residence
         * aside), whoever's and whatever property is distributed. A s. 104(4) day between doesn't end it: the property,
         * reacquired on the same conditions, is again property s. 75(2) applies to, a particular time with no
         * disposition at fair market value after it (docs/model/estate-tax.md, Readings). Each property then goes at
         * its fair market value but the parts its receivedFrom sets aside.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "107(4.1)", name = "Where subsection 75(2) applicable to trust")
        boolean subsection75Applied;

        /**
         * An alter ego or joint trust's: the beneficiary is its settlor, or a joint trust's settlor's spouse or
         * common-law partner (s. 107(4)(a)(ii), (iii)). A distribution to anyone else on or before the s. 104(4)(a)
         * day goes at fair market value ((b), (2.1)). Left out, true.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "107(4)",
                name = "Trusts in favour of spouse, common-law partner or self")
        @Builder.Default
        boolean lifetimeBeneficiary = true;

        /**
         * s. 40(3.3)(b), (c): the beneficiary is a person affiliated with the trust (s. 251.1(1)(g): a
         * majority-interest beneficiary, or affiliated with one; a discretionary beneficiary is one, (4)(d)(i)), and
         * they or another person affiliated with it own the property at the end of the 30 days after. A loss on a
         * distribution at fair market value is then nil (s. 40(3.4)(a)). Left out, true: a discretionary trust's.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(a)", name = "Loss on certain properties")
        @Builder.Default
        boolean affiliated = true;

        Optional<LocalDate> findDate() {
            return Optional.ofNullable(date);
        }

        /** A distribution of a holding's share's, which validation requires. */
        @JsonIgnore
        LocalDate getDate() {
            return findDate().orElseThrow(() -> new IllegalStateException("No date"));
        }
    }

    /** A property distributed, or the part of one: as given, or a share of a holding (its name the holding's). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class DistributedProperty {

        @NotNull
        @NotBlank
        String name;

        /** Its cost amount to the trust immediately before the distribution (s. 107(2)(a)). */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @PositiveOrZero
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "107(2)", name = "Distribution by personal trust")
        Money costAmount;

        /** Its fair market value at the distribution (s. 107(2.1)(a)). */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @PositiveOrZero
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "107(2)", name = "Distribution by personal trust")
        Money fairMarketValue;

        /**
         * The share of the holding it is, in place of a cost amount and value: its share of the holding's cost amount
         * (after the s. 104(4) day, of its value at that day) and of its value at the distribution.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @DecimalMin("0")
        @DecimalMax("1")
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "107(2)", name = "Distribution by personal trust")
        @JsonSerialize(using = Rate.Exact.class)
        Rate share;

        /**
         * Each contributor's part of it, property received on s. 75(2)'s terms or substituted for it, while they exist
         * and are resident in Canada: that part of a gain is theirs.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
        @Builder.Default
        List<@Valid @NotNull Contribution> contributions = List.of();

        /**
         * Its parts by the person from whom the trust received it, or property it was substituted for, where s. 75(2)
         * applied to the trust (s. 107(4.1)(c), (d)): a part received from the beneficiary or their spouse, or from a
         * person no longer in existence, goes at its cost amount. A part not listed was received from someone else, in
         * existence, and goes at its fair market value.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "107(4.1)", name = "Where subsection 75(2) applicable to trust")
        @NotNull
        @Builder.Default
        List<@Valid @NotNull ReceivedFrom> receivedFrom = List.of();

        /** The part of it s. 107(4.1)(c) and (d) leave at its cost amount, where (b) is met. */
        Ratio atCostAmount() {
            return receivedFrom.stream()
                    .filter(ReceivedFrom::atCostAmount)
                    .map(ReceivedFrom::exactShare)
                    .reduce(Ratio.ZERO, Ratio::plus);
        }

        /** Whether the part a contributor gave goes at its cost amount, where s. 107(4.1)(b) is met. */
        boolean atCostAmount(String contributor) {
            return receivedFrom.stream().anyMatch(part -> contributor.equals(part.getName()) && part.atCostAmount());
        }

        Optional<Money> findCostAmount() {
            return Optional.ofNullable(costAmount);
        }

        Optional<Money> findFairMarketValue() {
            return Optional.ofNullable(fairMarketValue);
        }

        Optional<Rate> findShare() {
            return Optional.ofNullable(share);
        }

        /** Given where it isn't a holding's share, which validation requires. */
        @JsonIgnore
        Money getCostAmount() {
            return findCostAmount().orElseThrow(() -> new IllegalStateException("No costAmount"));
        }

        @JsonIgnore
        Money getFairMarketValue() {
            return findFairMarketValue().orElseThrow(() -> new IllegalStateException("No fairMarketValue"));
        }
    }

    /**
     * A capital property of the trust, its figures the whole of it as the year's distributions find it. Its value at
     * the end of a day other than the s. 104(4) day's given: a December 31's at the year's end, another day's at the
     * end of the year before (a convention, docs/model/estate-tax.md).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Holding {

        @NotNull
        @NotBlank
        String name;

        /** Its cost amount to the trust before the year's deemed disposition and distributions. */
        @NotNull
        @PositiveOrZero
        @Statute(act = Act.INCOME_TAX_ACT, section = "104(4)", name = "Deemed disposition by trust")
        Money costAmount;

        /** Its fair market value at the end of the s. 104(4) day, where known. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @PositiveOrZero
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "104(4)", name = "Deemed disposition by trust")
        Money fairMarketValue;

        @JsonProperty
        @Getter(AccessLevel.NONE)
        @PositiveOrZero
        @Nullable
        @Given
        Money yearEndValue;

        @JsonProperty
        @Getter(AccessLevel.NONE)
        @PositiveOrZero
        @Nullable
        @Given
        Money previousYearEndValue;

        /**
         * Each contributor's part of it at the s. 104(4) day, property received on s. 75(2)'s terms or substituted for
         * it, while they exist and are resident in Canada: that part of its gain is theirs.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
        @Builder.Default
        List<@Valid @NotNull Contribution> contributions = List.of();

        /**
         * Its shares by class and history, each part with the dividends the trust received on each of its shares, by
         * the day: one part where every share has the same; together the holding as the year finds it, a disposition
         * of some of it taking each part pro rata to its shares. Empty: none received on any.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.3)", name = "Loss on share held by trust — special cases")
        @Builder.Default
        List<@Valid @NotNull DividendsOnTheShares> dividendsOnTheShares = List.of();

        /**
         * Its shares cancelled on its corporation's winding-up, on the day of the distribution: s. 84(2) deems a
         * dividend of what's distributed past the paid-up capital, and the paid-up capital returned is the proceeds (s.
         * 54 "proceeds of disposition" (j)). What the trust still holds of it that day is disposed of. Left out, not
         * wound up in the year.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        WindingUp windingUp;

        Optional<WindingUp> findWindingUp() {
            return Optional.ofNullable(windingUp);
        }

        @JsonIgnore
        WindingUp getWindingUp() {
            return findWindingUp().orElseThrow(() -> new IllegalStateException("Not wound up"));
        }

        Optional<Money> findFairMarketValue() {
            return Optional.ofNullable(fairMarketValue);
        }

        Optional<Money> findYearEndValue() {
            return Optional.ofNullable(yearEndValue);
        }

        Optional<Money> findPreviousYearEndValue() {
            return Optional.ofNullable(previousYearEndValue);
        }

        /** Its value at the end of the day by the convention, which validation sees given. */
        @JsonIgnore
        Money getValueOn(LocalDate day) {
            var value = isYearEnd(day) ? findYearEndValue() : findPreviousYearEndValue();
            return value.orElseThrow(() -> new IllegalStateException("No value for " + day));
        }

        /** The value the day's deemed disposition takes. */
        @JsonIgnore
        Money getDeemedValue(LocalDate day) {
            return findFairMarketValue().orElseGet(() -> getValueOn(day));
        }

        static boolean isYearEnd(LocalDate day) {
            return day.equals(Years.lastDay(Year.from(day)));
        }
    }

    /** A part of a holding's shares with one history, and what the trust received on each of them. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class DividendsOnTheShares {

        /** Its number of the holding's shares, as the year finds them: the parts' counts are their weights. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        @NotNull
        @Positive
        BigDecimal shares;

        /**
         * s. 112(3.3)(a)(iii)(B): acquired because of s. 104(4) at an earlier year's day, the trust's capital gain on
         * each of them from that day's deemed disposition (nil where it gave a loss). Given, (3.3) applies to them in
         * place of (3.2); left out, (3.2), until the year's own s. 104(4) day, after which (3.3) with the calculator's
         * own gain on them that day.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.3)", name = "Loss on share held by trust — special cases")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @PositiveOrZero
        @Nullable
        UnitPrice deemedDispositionGainPerShare;

        /**
         * s. 112(3.2)(a)(iii)(B): a graduated rate estate's shares acquired as a consequence of the individual's death,
         * the individual's capital gain from the disposition of each immediately before the death (s. 70(5); nil where
         * it gave a loss). In the estate's first three taxation years (counted as calendar years, the first ending
         * December 31 of the death's year), half the lesser of the loss and that gain comes off (a); in a later year,
         * or left out, (iii) is nil. A graduated rate estate's alone, and never with deemedDispositionGainPerShare.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @PositiveOrZero
        @Nullable
        UnitPrice capitalGainAtDeathPerShare;

        /**
         * What the trust received on each of them, by the day: since it acquired them, or since the end of the earlier
         * s. 104(4) day it acquired them at. Days before the year may be given together, under any one of them.
         */
        @Builder.Default
        List<@Valid @NotNull Received> received = List.of();

        Optional<UnitPrice> findDeemedDispositionGainPerShare() {
            return Optional.ofNullable(deemedDispositionGainPerShare);
        }

        Optional<UnitPrice> findCapitalGainAtDeathPerShare() {
            return Optional.ofNullable(capitalGainAtDeathPerShare);
        }
    }

    /**
     * Dividends received by the trust on each share on a day, with the facts s. 112(6.1), (3.31), (3.32) and
     * (3.2)(a)(ii)(C) ask of them, which the calculator applies: its figures share its facts, so dividends whose facts
     * differ (a kept one's 5% test and a designated one's, say) are given as receipts of their own on the day.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Received {

        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        @NotNull
        LocalDate date;

        /**
         * (a)(i): capital dividends, s. 83(2) elected and not deemed taxable by s. 83(2.1), kept or designated under s.
         * 104(20) alike (s. 104(20) deeming nothing about who received them).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        UnitPrice capitalDividendsPerShare = UnitPrice.ZERO;

        /**
         * (a)(ii)(A), (B): taxable dividends kept, or designated under s. 104(19) to an individual (other than a
         * trust).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        UnitPrice taxableDividendsPerShare = UnitPrice.ZERO;

        /** (b)(i): taxable dividends designated under s. 104(19) to a corporation, partnership or trust. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        UnitPrice designatedToCorporationsPartnershipsOrTrustsPerShare = UnitPrice.ZERO;

        /** (3.2)(b)(ii): life insurance capital dividends designated under s. 104(20) to one ((3.3) has none). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        UnitPrice lifeInsuranceCapitalDividendsDesignatedPerShare = UnitPrice.ZERO;

        /**
         * The day the trust acquired the shares they were received on (the latest, acquired on several; shares it
         * acquired because of s. 104(4), the day after that day), for (3.31)(b), (3.32)(b) and (3.2)(a)(ii)(C)(I): a
         * qualified dividend is left out, or (C) counts one, only on shares owned throughout the 365 days that ended
         * immediately before the disposition. Left out: not established. A disposition after the year's own s. 104(4)
         * day takes its shares as acquired the day after it.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "112(3.31)",
                name = "Loss on share held by trust — excluded dividends")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate ownedSince;

        /**
         * When they were received, the trust and the persons the case names owned in total 5% or less of the issued
         * shares of each class of the payer: designated under s. 104(19) or (20), the trust, the beneficiary and the
         * persons not dealing at arm's length with the beneficiary; kept, the trust and the persons not dealing at
         * arm's length with it (s. 112(3.31)(a), (3.32)(a)). False: not established.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "112(3.31)",
                name = "Loss on share held by trust — excluded dividends")
        boolean fivePercentOrLessOfEachClassOwned;

        /**
         * The taxable dividends designated to a corporation, partnership or trust: when they were received, the trust,
         * the beneficiary and the persons not dealing at arm's length with the beneficiary owned in total less than 5%
         * of the issued shares of every class of the payer (s. 112(3.2)(a)(ii)(C)(II), (3.3)(a)(ii)(C)(II)). False: not
         * established.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        boolean lessThanFivePercentOfEachClassOwned;

        /**
         * The taxable dividends designated to a corporation, partnership or trust: the trust establishes that an
         * individual (other than a trust) received them (s. 112(3.32), (6.1)(b)(iii)(C)).
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "112(3.32)",
                name = "Loss on share held by trust — excluded dividends")
        boolean receivedByAnIndividual;

        /**
         * Received under s. 84(3) (a redemption, acquisition or cancellation of shares): the taxable ones designated to
         * a corporation, partnership or trust are qualified dividends (s. 112(6.1)(b)(iii)) only as the fields below or
         * receivedByAnIndividual say; one that isn't qualified (3.31), (3.32) and (3.2)(a)(ii)(C) never reach.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(6.1)", name = "Interpretation — qualified dividend")
        boolean receivedUnderSubsection84_3;

        /**
         * The s. 84(3) taxable dividends designated to a beneficiary that was a private corporation when it received
         * them, paid by another private corporation (s. 112(6.1)(b)(iii)(B)(II)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(6.1)", name = "Interpretation — qualified dividend")
        boolean designatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation;

        /**
         * The s. 84(3) taxable dividends designated to another trust that doesn't designate them under s. 104(19) in
         * its turn (s. 112(6.1)(b)(iii)(B)(III)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(6.1)", name = "Interpretation — qualified dividend")
        boolean designatedToATrustThatDoesNotDesignateIt;

        /**
         * The s. 84(3) taxable dividends designated to a partnership all of whose members, when they were received,
         * were individuals (other than trusts), private corporations of another private payer or trusts that don't
         * designate them (s. 112(6.1)(b)(iii)(B)(IV)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(6.1)", name = "Interpretation — qualified dividend")
        boolean designatedToAPartnershipWhoseMembersQualify;

        Optional<LocalDate> findOwnedSince() {
            return Optional.ofNullable(ownedSince);
        }

        // Bean Validation reads it by reflection, through @AssertTrue.
        @SuppressWarnings({"unused", "ConstantValue"})
        @JsonIgnore
        @AssertTrue(
                message = "the facts of designated taxable dividends (lessThanFivePercentOfEachClassOwned,"
                        + " receivedByAnIndividual, s. 112(6.1)(b)(iii)(B)'s beneficiaries) need some"
                        + " (designatedToCorporationsPartnershipsOrTrustsPerShare)")
        public boolean isDesignatedWhereItsFactsAreGiven() {
            boolean designated = designatedToCorporationsPartnershipsOrTrustsPerShare != null
                    && designatedToCorporationsPartnershipsOrTrustsPerShare
                                    .value()
                                    .signum()
                            > 0;
            return designated
                    || (!lessThanFivePercentOfEachClassOwned
                            && !receivedByAnIndividual
                            && !designatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation
                            && !designatedToATrustThatDoesNotDesignateIt
                            && !designatedToAPartnershipWhoseMembersQualify);
        }

        // Bean Validation reads it by reflection, through @AssertTrue.
        @SuppressWarnings({"unused", "ConstantValue"})
        @JsonIgnore
        @AssertTrue(message = "the shares they were received on can't be acquired after they were received")
        public boolean isOwnedSinceNotAfterTheReceipt() {
            return ownedSince == null || date == null || !ownedSince.isAfter(date);
        }
    }

    /** A holding's shares cancelled on its corporation's winding-up. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class WindingUp {

        /** The day of the distribution, the shares cancelled with it (a convention, docs/model/trusts.md). */
        @NotNull
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        LocalDate date;

        /** The paid-up capital returned on the shares (s. 54 "proceeds of disposition" (j)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "54", name = "Proceeds of disposition")
        @NotNull
        @PositiveOrZero
        Money proceedsOfDisposition;

        /** Each contributor's part of it at the winding-up, as a distribution's (s. 75(2)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
        @Builder.Default
        List<@Valid @NotNull Contribution> contributions = List.of();
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Contribution {

        /** The contributor. */
        @NotNull
        @NotBlank
        String name;

        @NotNull
        @DecimalMin("0")
        @DecimalMax("1")
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
        @JsonSerialize(using = Rate.Exact.class)
        Rate share;

        /**
         * The share exactly where its maker holds it so, the share then showing it at a rate's places: the
         * projection's, a share of contributions; not written or read. Left out, the share is exact as given.
         */
        @JsonIgnore
        @Nullable
        Ratio exactShareGiven;

        /** The share, exactly. */
        public Ratio exactShare() {
            return exactShareGiven != null ? exactShareGiven : Ratio.of(share);
        }
    }

    /**
     * A part of a distributed property by the person from whom the trust received it, directly or indirectly, or
     * property it was substituted for, as s. 107(4.1)(c) and (d) ask.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class ReceivedFrom {

        /**
         * The person, where they are one of the property's contributions, named as there: a part that goes at
         * its cost amount makes no gain for s. 75(2) to make theirs. Left out, someone s. 75(2) doesn't reach.
         */
        @Nullable
        String name;

        /** The part of the property. Left out, all of it. */
        @NotNull
        @DecimalMin("0")
        @DecimalMax("1")
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "107(4.1)", name = "Where subsection 75(2) applicable to trust")
        @JsonSerialize(using = Rate.Exact.class)
        Rate share = Rate.ONE;

        /**
         * The share exactly where its maker holds it so, the share then showing it at a rate's places: the
         * projection's, a share of contributions; not written or read. Left out, the share is exact as given.
         */
        @JsonIgnore
        @Nullable
        Ratio exactShareGiven;

        /**
         * The beneficiary is the person, or an individual s. 73(1) would reach on a transfer from them (s.
         * 107(4.1)(c)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "107(4.1)", name = "Where subsection 75(2) applicable to trust")
        boolean beneficiaryOrSpouse;

        /** The person exists at the distribution (s. 107(4.1)(d)). Left out, true. */
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "107(4.1)", name = "Where subsection 75(2) applicable to trust")
        boolean inExistence = true;

        /** The share, exactly. */
        public Ratio exactShare() {
            return exactShareGiven != null ? exactShareGiven : Ratio.of(share);
        }

        /** (c): received from the beneficiary or their spouse; (d): from a person no longer in existence. */
        boolean atCostAmount() {
            return beneficiaryOrSpouse || !inExistence;
        }
    }

    /**
     * Each kind keeps its character in the beneficiary's hands (designated dividends, s. 104(19); designated net
     * capital gains, s. 104(21)).
     */
    @ContributorsLossOnASlipOfItsOwn
    @ForeignTaxOnTheContributorsAlone
    @SlipWithinPayout
    @ShareOfTheTrustsIncomeOnItsOwn
    @DividendsDesignatedUnlessTheSlipSays
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Allocation {

        @Nullable
        String name;

        /** The recipient as the caller identifies them, given back on their slip. Left out, none. */
        @Nullable
        RecipientId recipientId;

        /**
         * The type of beneficiary: a corporation's slip leaves the dividends' taxable amounts and credits (boxes 32,
         * 39, 50 and 51) blank, which T4013 fills only "if the beneficiary is an individual or a trust". Left out, an
         * individual.
         */
        @NotNull
        @Builder.Default
        @FormLine(form = Form.T3_SLIP, line = "18", name = "Beneficiary code")
        BeneficiaryCode beneficiaryCode = BeneficiaryCode.INDIVIDUAL;

        /**
         * Net capital gains, the whole amount. A loss (negative) only s. 75(2)'s, the contributor's allowable capital
         * loss, none of the trust's: "in brackets" on a slip of its own (T4013, Exceptions and limits to income
         * allocations), so an allocation of its own.
         */
        @NotNull
        @Builder.Default
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "104(21)",
                name = "Designation in respect of taxable capital gains")
        Money capitalGains = Money.ZERO;

        /**
         * Actual amount paid out of them. The return designates it at the cent, rounded down (s. 104(19)(a)(i)); a
         * fraction of a cent past it is paid but not designated, on the slip's box 26 (s. 104(13)(a)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "104(13)(a)", name = "Income of beneficiary")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money eligibleDividends = Money.ZERO;

        /** Actual amount paid out of them, designated as eligibleDividends is. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "104(13)(a)", name = "Income of beneficiary")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money nonEligibleDividends = Money.ZERO;

        /**
         * Whether the return designates the dividends paid it (s. 104(19)). False for a beneficiary with no taxation
         * year in which the trust's ends, a corporation that ceases to exist before it: the deeming falls "in the
         * taxpayer's taxation year in which the particular taxation year ends", and (a)(ii) needs an amount included in
         * its income. Then they're paid but not designated, on the slip's box 26 (dividendsNotDesignated), deducted by
         * the trust (s. 104(6)(b)), whose own they stay for their gross-up and credit (s. 82(1)(b), 121). Left out,
         * true.
         */
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "104(19)", name = "Designation in respect of taxable dividends")
        boolean dividendsDesignated = true;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T3_SLIP, line = "26", name = "Other income", precision = Precision.CENTS)
        Money otherIncome = Money.ZERO;

        /**
         * Before the foreign tax withheld, which is designated with it in proportion (s. 104(22)). s. 75(2)'s is the
         * contributor's income from the property, none of the trust's foreignIncome, with its own foreignTaxPaid.
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "104(22)",
                name = "Designation in respect of foreign source income")
        Money foreignIncome = Money.ZERO;

        /**
         * s. 75(2)'s alone: the foreign tax withheld on its foreignIncome, which comes off it on the contributor's slip
         * (s. 20(11), (12)); s. 104(22) designates none of it, so no tax goes with it (s. 104(22.1)). The trust's own
         * goes with its income in proportion.
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "20(11)", name = "Foreign tax deduction")
        Money foreignTaxPaid = Money.ZERO;

        /**
         * An alter ego or joint trust's: the beneficiary is "an individual whose death is that death or later death"
         * (s. 104(6)(b) B(i)(A)), the settlor of an alter ego trust, the one of a joint trust's two who dies later.
         * Until the year that death occurs in ends, what's payable to anyone else isn't deducted (it's in B), though
         * it's in their income all the same (s. 104(13)(a)). Left out, true: the type's terms pay its income to them.
         */
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "104(6)(b)", name = "Deduction in computing income of trust")
        boolean individualWhoseDeathIsThatDeath = true;

        /**
         * s. 75(2) deems it "to be income ... of the person", a contributor's: reported on their slip (T4013), not the
         * trust's income, so nothing s. 104(6)(b)'s B takes off. Left out, false.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
        boolean deemedIncomeOfThePerson;

        /**
         * The beneficiary's "share of the income of the trust for the year computed without reference to this Act" (s.
         * 104(13.1) A), by which a s. 104(13.1) designation is shared among the beneficiaries: the trust's own
         * accounts' income, as its terms have it (a gain that is capital under them is none of it). Left out, what
         * the trust paid them of its income, a gain whole and a dividend as received.
         */
        @PositiveOrZero
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "104(13.1)", name = "Amounts deemed not paid")
        Money incomeOfTheTrust;

        /**
         * The T3 slip's boxes as the trust designates them, before line 28 (s. 104(13.1) C, (13.2)(i)): the part of
         * the payout that is income, the rest capital. Past the trust's income, each taken at the one share of every
         * kind that pays it out; box 21 past the net taxable capital gains (s. 104(21)(d)) taken to them, the taxable
         * part past them in box 26; each warned. Left out, every allocation at the one share of every kind that leaves
         * the income paid out, each designated in full.
         */
        @Valid
        @Nullable
        Slip slip;
    }

    /** A T3 slip's boxes; box 34 is worked from box 25 (s. 104(22.1)). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Slip {

        /** The gains s. 104(21) designates, the whole amount. */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T3_SLIP, line = "21", name = "Capital gains", precision = Precision.CENTS)
        Money capitalGains = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(
                form = Form.T3_SLIP,
                line = "23",
                name = "Actual amount of dividends other than eligible dividends",
                precision = Precision.CENTS)
        Money nonEligibleDividends = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(
                form = Form.T3_SLIP,
                line = "49",
                name = "Actual amount of eligible dividends",
                precision = Precision.CENTS)
        Money eligibleDividends = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T3_SLIP, line = "25", name = "Foreign non-business income", precision = Precision.CENTS)
        Money foreignIncome = Money.ZERO;

        /** What of the s. 104(13)(a) inclusion no designation characterizes, dividends not designated among it. */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T3_SLIP, line = "26", name = "Other income", precision = Precision.CENTS)
        Money otherIncome = Money.ZERO;
    }
}
