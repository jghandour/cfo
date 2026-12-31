package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.CorporationId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * What the last return (T2) carries into the year: the notional accounts, last year's grinds, losses and balance. The
 * corporate request's, named as the MCP schema's {@code $defs} name them, beside the nested {@code Opening}s of
 * {@code Taxpayer} and {@code Trust}.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@LastYearsDividendsWithinNotionalAccounts
@DatedLossesWithinTotal
@TaxableCapitalOrBalanceSheet
public class Opening {
    /** An empty opening state: all balances nil and no carried-forward losses or grinds. */
    public static final Opening NONE = Opening.builder().build();

    /**
     * The last return's notional accounts at its year end: GRIP (Schedule 53 line 590), eligible and non-eligible
     * RDTOH (T2 lines 530 and 545), CDA (Schedule 89). The GRIP and RDTOH are before last year's eligible dividends
     * and dividend refund, which this year's return takes off: getNotionalAtStart.
     */
    @NotNull
    @Valid
    @Builder.Default
    NotionalAccounts notional = NotionalAccounts.NONE;
    /** Last year's eligible dividends paid: Schedule 53 takes them off the GRIP this year. */
    @FormLine(
            form = Form.T2_SCHEDULE_53,
            line = "300",
            name = "Eligible dividends paid in the previous tax year",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money eligibleDividendsPaid = Money.ZERO;
    /** Of last year's eligible dividends, what was designated past its GRIP and not elected away (s. 185.1(2)). */
    @FormLine(
            form = Form.T2_SCHEDULE_53,
            line = "310",
            name = "Excessive eligible dividend designations made in the previous tax year",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money excessiveEligibleDividendDesignations = Money.ZERO;
    /** Last year's dividend refund from the eligible RDTOH (T2 page 7: line 520 less line 570). */
    @FormLine(
            form = Form.T2,
            line = "570",
            name = "ERDTOH dividend refund for the previous tax year",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money dividendRefundFromEligibleRdtoh = Money.ZERO;
    /** Last year's dividend refund from the non-eligible RDTOH (T2 page 7: line 535 less line 575). */
    @FormLine(
            form = Form.T2,
            line = "575",
            name = "NERDTOH dividend refund for the previous tax year",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money dividendRefundFromNonEligibleRdtoh = Money.ZERO;
    /**
     * Last year's adjusted aggregate investment income (for the passive-income grind of this year's business limit;
     * the group's total is used).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "125(7)", name = "Adjusted aggregate investment income")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money adjustedAggregateInvestmentIncome = Money.ZERO;
    /**
     * The adjusted aggregate investment income of its taxation years before the last that ended in the same calendar
     * year as the last (the last a second or later year to end in it): the grind of a year ending in the next calendar
     * year reads every year's that ended in that one (s. 125(5.1)(b) E: "for each taxation year ... that ended in the
     * preceding calendar year").
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "125(5.1)", name = "Business limit reduction")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money earlierYearsAdjustedAggregateInvestmentIncome = Money.ZERO;
    /**
     * Its taxation years that ended in the calendar year before the last year did, for a year whose last year ended in
     * the calendar year it ends in itself (a second or later taxation year ending in it): what its business limit's
     * reductions and its group's balance-due day read in place of the last year's, which didn't end in the preceding
     * calendar year (s. 125(5.1)(a)(iii), (b) E; s. 248(1) "balance-due day" (d)(i)(C)(II)). Required then, refused
     * otherwise.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "125(5.1)", name = "Business limit reduction")
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    PrecedingCalendarYear precedingCalendarYear;
    /**
     * Last year's taxable capital employed in Canada (the group's total grinds the business limit), Schedule 33 line
     * 690. Left out with a balanceSheet, which it's worked out from.
     */
    @FormLine(
            form = Form.T2_SCHEDULE_33,
            line = "690",
            name = "Taxable capital employed in Canada",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money taxableCapital = Money.ZERO;
    /** Last year's balance sheet at its year end, as Schedule 33 asks it. Empty: taxableCapital. */
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    BalanceSheet balanceSheet;
    /**
     * Net capital losses of other years not yet applied, as assessed: one balance for each taxation year a loss was
     * incurred in (the loss year), keyed by its last day (Schedule 4, Part 6, "Year of origin"; last year's by the
     * opening's last day, the day before this year starts). Each is the allowable part at its loss year's inclusion
     * rate: the law's, one-half for every loss year the request may give (s. 38(a)), or a stress case's from its year;
     * line 332 deducts it at the year's rate (s. 111(1.1)(a)), oldest first (s. 111(3)(b)(ii)). A loss year ending
     * after the opening's last day, or from 1988 to 2000, is refused.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
    @Builder.Default
    Map<LocalDate, @NotNull @PositiveOrZero Money> netCapitalLosses = Map.of();
    /**
     * The inclusion rate of each loss year of the net capital losses whose rate isn't the one in force for its year: a
     * year a stress case's change fell inside, at the blended rate it was filed at (s. 111(1.1)(a) C; the model's
     * corporate tax file, Indexing and years). Set by the projection from the year before's return, never read from
     * JSON, as the change is; left out: each at its year's.
     */
    @JsonIgnore
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1.1)", name = "Net capital losses")
    @Builder.Default
    Map<LocalDate, Rate> netCapitalLossInclusionRates = Map.of();
    /** Non-capital losses carried forward (Schedule 4): business and property losses, off taxable income. */
    @FormLine(
            form = Form.T2_SCHEDULE_4,
            line = "180",
            name = "Closing balance of non-capital losses to be carried forward to future tax years",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money nonCapitalLosses = Money.ZERO;
    /**
     * Of nonCapitalLosses, those whose year is known, by the taxation year each arose in, named by its last day
     * (Schedule 4, Part 6, "Year of origin"; last year's by the opening's last day, the day before this year starts,
     * and none after it): each is deductible for 20 taxation years (s. 111(1)(a)), the oldest first. The rest are taken
     * as last year's.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
    @Builder.Default
    Map<LocalDate, @NotNull @PositiveOrZero Money> nonCapitalLossesByYear = Map.of();
    /**
     * Gifts of earlier years not yet deducted (Schedule 2), by the taxation year each was made in, named by its last day
     * (Part 6, "Year of origin"; none after the opening's last day): deductible in the five taxation years after.
     */
    @FormLine(
            form = Form.T2_SCHEDULE_2,
            line = "280",
            name = "Charitable donations closing balance",
            precision = Precision.DOLLARS)
    @Builder.Default
    Map<LocalDate, @NotNull @PositiveOrZero Money> donations = Map.of();
    /**
     * Its taxation years' last days (T2 line 061) from the earliest year of origin given to its last year, the
     * opening's last day: the law's "taxation years" its windows count (s. 111(1)(a), 110.1(1)(a), 186(1)(d)), given
     * only where they aren't one in each calendar year (a short year beside another, or a calendar year a 53-week year
     * skipped). Empty: the opening's last day, each vintage's key, and a full year before the next in each calendar year
     * that holds none of them. Given, each ends at least a day and at most 371 days after the one before (s.
     * 249.1(1)(a): "no fiscal period may end ... more than 53 weeks after the period began"; T4012 lines 060 and 061),
     * the last is the opening's last day, and every vintage's key is one of them.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "249.1(1)", name = "Fiscal period")
    @Builder.Default
    List<@NotNull LocalDate> taxationYearEnds = List.of();
    /**
     * Last year's T2 balance still owing (negative: a refund due), paid this year on last year's balance-due day: its
     * Part I, Part III.1, Part IV and provincial tax less its dividend refund and instalments.
     */
    @FormLine(form = Form.T2, line = "Balance", name = "Balance (amount A minus amount B)", precision = Precision.CENTS)
    @NotNull
    @Builder.Default
    Money taxOwing = Money.ZERO;
    /**
     * Last year's Part III tax still unpaid, on capital dividends past its capital dividend account: payable at the
     * time of the election (s. 184(2)), on no line of the T2's balance, paid this year with taxOwing.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "184(2)",
            name = "Capital dividends in excess of the capital dividend account")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money partIIITaxOwing = Money.ZERO;
    /**
     * Last year's federal Part I tax: with provincialTax, less the dividend refund, this year's instalment base (s.
     * 157(1)(a)(ii)).
     */
    @FormLine(form = Form.T2, line = "700", name = "Part I tax payable", precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money federalTax = Money.ZERO;

    @FormLine(
            form = Form.T2,
            line = "760",
            name = "Net provincial or territorial tax payable",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money provincialTax = Money.ZERO;

    /**
     * Last year's first instalment base, as last year's response wrote it (its payments' federalBase): this year's
     * second, which option 3 pays its first months by. Empty: not given, so option 3 can't be used.
     */
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(2)", name = "Second instalment base")
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money secondInstalmentBase;

    /** The same under the Act of its province (last year's payments' provincialBase). */
    @StatuteByJurisdiction(by = ProvincialCorporateTax.class, method = "secondInstalmentBase")
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money provincialSecondInstalmentBase;

    public Optional<Money> findSecondInstalmentBase() {
        return Optional.ofNullable(secondInstalmentBase);
    }

    public Optional<Money> findProvincialSecondInstalmentBase() {
        return Optional.ofNullable(provincialSecondInstalmentBase);
    }
    /**
     * Last year's first day, its last the day before this year starts (s. 249(1)): the first instalment base is last
     * year's tax times 365 over its days (Income Tax Regulations s. 5301(1)). Empty: a full year, its month and day
     * those of the day before this year starts, a month's last day staying its last (TaxYear.sameDayIn), so a
     * corporation whose years end February 28 gives it for the year ending February 28, 2029, which started February 29,
     * 2028 (docs/model/corporate-tax.md, Conventions).
     */
    @FormLine(form = Form.T2, line = "060", name = "Tax year start")
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(1)", name = "First instalment base")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    LocalDate taxYearStart;
    /**
     * Where last year has fewer than 183 days, its last taxation year before it of more than 182: the first instalment
     * base is the greater of last year's and this one's, each prorated to 365 days (Income Tax Regulations s.
     * 5301(3)); refused where last year is longer. Empty: it has none (a corporation in its second year), so last
     * year's.
     */
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(3)", name = "First instalment base, short year")
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    LastYearOfMoreThan182Days lastYearOfMoreThan182Days;
    /**
     * Last year's taxable income before the losses carried back to it (s. 248(1) "balance-due day" (d)(i)(C): before
     * the specified future tax consequences), against last year's business limit: within it (the totals of this
     * year's associated group, each member's own), a CCPC claiming the small business deduction has three months to
     * pay its balance, not two. Also the preceding year's that s. 157(1.2)(a) tests the small-CCPC on: required where
     * the test decides the instalments (they're required, s. 157(2.1), and paid quarterly or the frequency left out).
     */
    @FormLine(form = Form.T2, line = "360", name = "Taxable income", precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money taxableIncome;
    /**
     * Last year's own federal business limit (s. 248(1) "business limit": section 125's, after the agreement's
     * share, the grinds and what it assigned), each member's for a group. Empty: not shown.
     */
    @FormLine(
            form = Form.T2,
            line = "428",
            name = "Reduced business limit after assignment",
            precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money businessLimit;

    @Statute(act = Act.INCOME_TAX_ACT, section = "248(1) \"balance-due day\"", name = "Balance-due day")
    boolean smallBusinessDeductionClaimed;
    /**
     * No taxation year of the corporation ended in the last calendar year (one incorporated this year): associated this
     * year, it adds nil to the group's last year's taxable incomes and business limits its balance-due day tests (s.
     * 248(1) "balance-due day" (d)(i)(C)(II): "for their last taxation years that ended in the last calendar year"), so
     * the group's are shown without its taxableIncome and businessLimit. Alone, (C)(I) still asks its own preceding
     * year's.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "248(1) \"balance-due day\"", name = "Balance-due day")
    boolean noTaxationYearEndedLastCalendarYear;
    /**
     * The subsidiaries wound up into it under s. 88(1) that it received an asset of before this year, each with its
     * taxable income and business limit for its taxation years that ended in the calendar year the corporation's last
     * year ended: its balance-due day's test, and its associates', read its last year's taxable income and business
     * limit with theirs added (s. 88(1)(e.9)(i) associated this year, (ii) alone).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)(e.9)", name = "Winding-up")
    @Builder.Default
    List<@Valid @NotNull WoundUpSubsidiary> woundUpSubsidiaries = List.of();
    /**
     * Whether it was associated with another corporation last year: one that isn't this year has its business limit
     * ground by this year's taxable capital (s. 125(5.1)(a)(ii)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "256(1)", name = "Associated corporations")
    boolean associated;
    /**
     * Percentage of the associated group's business limit filed on Schedule 23 (column 5; ITA s. 125(3)) for the last
     * taxation year when that year ended in the plan's start calendar year before the plan started; required when
     * associated in that year, left out otherwise.
     */
    @FormLine(form = Form.T2_SCHEDULE_23, line = "5", name = "Percentage of the business limit")
    @DecimalMin("0")
    @DecimalMax("1")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Rate businessLimitShare;
    /** Last year's balance-due day, when last year's tax owing is due. Empty: worked out from yearBeforeLast. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "248(1) \"balance-due day\"", name = "Balance-due day")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    LocalDate taxOwingDue;
    /**
     * The year before last's figures last year's balance-due day asks (s. 248(1) "balance-due day" (d)(i)(C)).
     * Empty: not shown, so last year's is two months after its end.
     */
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    YearBeforeLast yearBeforeLast;

    public Optional<Money> findTaxableIncome() {
        return Optional.ofNullable(taxableIncome);
    }

    public Optional<BalanceSheet> findBalanceSheet() {
        return Optional.ofNullable(balanceSheet);
    }

    /** What it pays this year on last year's balance-due day: last year's balance and its unpaid Part III tax. */
    @JsonIgnore
    public Money lastYearBalance() {
        return taxOwing.plus(partIIITaxOwing);
    }

    public Optional<Rate> findBusinessLimitShare() {
        return Optional.ofNullable(businessLimitShare);
    }

    public Optional<LocalDate> findTaxOwingDue() {
        return Optional.ofNullable(taxOwingDue);
    }

    public Optional<LocalDate> findTaxYearStart() {
        return Optional.ofNullable(taxYearStart);
    }

    private static final String BEFORE_THE_START = "must be before the tax year's start";
    private static final String NO_LONGER = "must be within 53 weeks before the tax year's start (ITA s. 249.1(1)(a))";
    private static final String ONLY_SHORT = "must be left out where last year has 183 days or more (Income Tax"
            + " Regulations s. 5301(3) reads it only for a shorter one)";
    private static final String BEFORE_LAST_YEAR = "must be before last year's start";
    private static final String MORE_THAN_182_DAYS =
            "must be a tax year of more than 182 days and at most 53 weeks (Income Tax Regulations s. 5301(3)(b))";

    /**
     * Reports each of its fields that can't be a taxation year before the one it opens, as Income Tax Regulations s.
     * 5301(1) and (3) read them: last year (its {@code taxYearStart}) ends the day before {@code start} (s. 249(1)) and
     * is a fiscal period, at most 53 weeks (s. 249.1(1)(a)); its last year of more than 182 days, read only where last
     * year has fewer than 183 days ((3)), ends before last year starts and is such a period. The message and its path
     * under the opening. Runs before validation, so a field it reads may be missing ({@code @NotNull} reports it); the
     * corporate tax request's validator and the plan's report through it.
     *
     * @param start the first day of the taxation year the opening opens
     * @return whether it reported none
     */
    @SuppressWarnings("ConstantValue")
    public boolean checkYearsBefore(LocalDate start, BiConsumer<String, List<String>> violation) {
        var lastYear = lastYear(start);
        if (findTaxYearStart().isPresent()) {
            if (lastYear.days() < 1) {
                violation.accept(BEFORE_THE_START, List.of("taxYearStart"));
                return false;
            }
            if (lastYear.isLongerThanAFiscalPeriod()) {
                violation.accept(NO_LONGER, List.of("taxYearStart"));
                return false;
            }
        }
        var longer = findLastYearOfMoreThan182Days();
        if (longer.isEmpty()) {
            return true;
        }
        if (lastYear.days() > LastYearOfMoreThan182Days.SHORT_DAYS) {
            violation.accept(ONLY_SHORT, List.of("lastYearOfMoreThan182Days"));
            return false;
        }
        var year = longer.get();
        if (year.getTaxYearStart() == null || year.getTaxYearEnd() == null) {
            return true;
        }
        if (!year.getTaxYearEnd().isBefore(lastYear.start())) {
            violation.accept(BEFORE_LAST_YEAR, List.of("lastYearOfMoreThan182Days", "taxYearEnd"));
            return false;
        }
        var longerYear = year.taxYear();
        if (longerYear.days() <= LastYearOfMoreThan182Days.SHORT_DAYS || longerYear.isLongerThanAFiscalPeriod()) {
            violation.accept(MORE_THAN_182_DAYS, List.of("lastYearOfMoreThan182Days", "taxYearStart"));
            return false;
        }
        return true;
    }

    /**
     * Its taxation year, last year: ending the day before {@code start} (s. 249(1)), from its {@code taxYearStart};
     * where that isn't given, a full year whose end's month and day it infers ({@link TaxYear#fullYearBefore}).
     */
    TaxYear lastYear(LocalDate start) {
        var full = TaxYear.fullYearBefore(start);
        return findTaxYearStart()
                .map(given -> full.toBuilder().start(given).build())
                .orElse(full);
    }

    /**
     * Next year's last year of more than 182 days (Reg. 5301(3)(b)), where this one has fewer than 183: last year where
     * it has more than 182, else its own. None where this year is longer, (3) not reading it next year.
     */
    Optional<LastYearOfMoreThan182Days> nextLastYearOfMoreThan182Days(TaxYear thisYear) {
        if (thisYear.days() > LastYearOfMoreThan182Days.SHORT_DAYS) {
            return Optional.empty();
        }
        var last = lastYear(thisYear.start());
        if (last.days() <= LastYearOfMoreThan182Days.SHORT_DAYS) {
            return findLastYearOfMoreThan182Days();
        }
        return Optional.of(LastYearOfMoreThan182Days.builder()
                .taxYearStart(last.start())
                .taxYearEnd(last.end())
                .federalTax(federalTax)
                .provincialTax(provincialTax)
                .build());
    }

    public Optional<LastYearOfMoreThan182Days> findLastYearOfMoreThan182Days() {
        return Optional.ofNullable(lastYearOfMoreThan182Days);
    }

    /**
     * The last year and those before it that ended in the same calendar year, as a year ending in a later calendar year
     * than the last one did reads them: what a second taxation year ending in that later calendar year gives as its
     * own opening's {@code precedingCalendarYear}.
     */
    public PrecedingCalendarYear asPrecedingCalendarYear() {
        return PrecedingCalendarYear.builder()
                .adjustedAggregateInvestmentIncome(adjustedAggregateInvestmentIncomeOfItsCalendarYear())
                .taxableCapital(T2Schedule33.lastYear(this))
                .taxableIncome(taxableIncome)
                .businessLimit(businessLimit)
                .build();
    }

    /**
     * The adjusted aggregate investment income of every taxation year that ended in the calendar year the last one
     * did: the last year's and the earlier ones' (s. 125(5.1)(b) E, as a year ending in the next calendar year reads
     * it).
     */
    @JsonIgnore
    public Money adjustedAggregateInvestmentIncomeOfItsCalendarYear() {
        return adjustedAggregateInvestmentIncome.plus(earlierYearsAdjustedAggregateInvestmentIncome);
    }

    public Optional<PrecedingCalendarYear> findPrecedingCalendarYear() {
        return Optional.ofNullable(precedingCalendarYear);
    }

    public Optional<YearBeforeLast> findYearBeforeLast() {
        return Optional.ofNullable(yearBeforeLast);
    }

    public Optional<Money> findBusinessLimit() {
        return Optional.ofNullable(businessLimit);
    }

    /** Last year's dividend refund, the estimate of this year's that comes off its instalments (s. 157(3)). */
    @JsonIgnore
    @FormLine(form = Form.T2, line = "784", name = "Dividend refund", precision = Precision.DOLLARS)
    public Money getDividendRefund() {
        return dividendRefundFromEligibleRdtoh.plus(dividendRefundFromNonEligibleRdtoh);
    }

    /**
     * Last year's eligible dividends less its excessive designations (Schedule 53's D, s. 89(1) "general rate income
     * pool" G), nil at least: what this year's GRIP takes off.
     */
    @JsonIgnore
    public Money getEligibleDividendsOffGrip() {
        return eligibleDividendsPaid
                .roundedToDollar()
                .minus(excessiveEligibleDividendDesignations.roundedToDollar())
                .atLeastZero();
    }

    /**
     * The notional accounts this year starts with: the last return's, less last year's eligible dividends and
     * refund, each as its line has it written, in whole dollars (the CDA the account itself).
     */
    @JsonIgnore
    public NotionalAccounts getNotionalAtStart() {
        return notional.toBuilder()
                .grip(notional.grip().roundedToDollar().minus(getEligibleDividendsOffGrip()))
                .eligibleRdtoh(notional.eligibleRdtoh()
                        .roundedToDollar()
                        .minus(dividendRefundFromEligibleRdtoh.roundedToDollar()))
                .nonEligibleRdtoh(notional.nonEligibleRdtoh()
                        .roundedToDollar()
                        .minus(dividendRefundFromNonEligibleRdtoh.roundedToDollar()))
                .build();
    }

    /** A subsidiary wound up into the corporation under s. 88(1), as s. 88(1)(e.9) reads it. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class WoundUpSubsidiary implements Deflatable<WoundUpSubsidiary> {
        /**
         * Its taxable income for its taxation years that ended in that calendar year, before the specified future tax
         * consequences ((i)(A)(II), (ii)(A)(II)).
         */
        @FormLine(form = Form.T2, line = "360", name = "Taxable income", precision = Precision.DOLLARS)
        @NotNull
        @PositiveOrZero
        Money taxableIncome;
        /** Its business limit for those years ((i)(B)(II), (ii)(B)(II)). */
        @FormLine(
                form = Form.T2,
                line = "428",
                name = "Reduced business limit after assignment",
                precision = Precision.DOLLARS)
        @NotNull
        @PositiveOrZero
        Money businessLimit;
        /**
         * The day in the corporation's last year all or substantially all of the subsidiary's property was distributed
         * to it (Income Tax Regulations s. 5301(6)'s particular time), taken as the end of that day. Empty: none so
         * distributed, its instalment bases not read.
         */
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(6)", name = "Instalment base on a winding-up")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        LocalDate distributionDate;
        /**
         * The day its winding-up commenced, before this year: its losses passed are the corporation's for its years
         * commencing after it (s. 88(1.1), (1.2)), and never deductible in one that commenced before it ((1.1)(c), (d)),
         * so one deemed of this year is carried back (s. 111(1)(a), (b), s. 186(1)(d)) only to a preceding year that
         * began after it. Empty: the distributionDate; neither given, to none.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        LocalDate windingUpCommenced;
        /**
         * The subsidiary's first instalment base for its taxation year that included that day (Reg. 5301(1), its Part I
         * tax): the part of it for the complete months of the corporation's last year that ended by then is added to
         * the corporation's first instalment base for this year (Reg. 5301(6)(c)).
         */
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(6)(c)", name = "Instalment base on a winding-up")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money firstInstalmentBase = Money.ZERO;
        /**
         * The same under the Act of the subsidiary's province (its tax under that Act). The corporation's province's
         * first instalment base adds it as that province's Act reads it: none for a subsidiary of another province (all
         * its income earned there, Reg. 402(1)).
         */
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(6)(c)", name = "Instalment base on a winding-up")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money provincialFirstInstalmentBase = Money.ZERO;
        /** The subsidiary's province, whose Act its provincial first instalment base is under. Empty: the corporation's. */
        @FormLine(form = Form.T2, line = "750", name = "Provincial or territorial jurisdiction")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Province province;

        /**
         * The subsidiary, where it's a corporation of the request: associated with the corporation this year, its own
         * taxable income and business limit for a year ending after firstAssetReceivedDate are deemed nil for every
         * member's balance-due day but its own, and its own reads the corporation's last year without its figures added
         * (s. 88(1)(e.9)(iii) and the opening words, "to any corporation (other than the subsidiary)"). Empty: not one
         * of the request's.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)(e.9)", name = "Winding-up")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        CorporationId corporationId;
        /**
         * The day the corporation first received an asset of the subsidiary on the winding-up, before this year, taken
         * as the end of that day ((iii)); required with corporationId.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)(e.9)", name = "Winding-up")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        LocalDate firstAssetReceivedDate;
        /**
         * What its winding-up added to the corporation's general rate income pool at the end of this year, the one
         * immediately following the year in which it received the subsidiary's assets on the winding-up (s. 89(6)(a): A
         * − B, signed; the subsidiary's {@code transferredToParent.gripAddition}). Nil where it paid them out before the
         * winding-up.
         */
        // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
        @SuppressWarnings("UnrecognisedJavadocTag")
        @FormLine(form = Form.T2_SCHEDULE_53, line = "240", name = "Post-wind-up", precision = Precision.DOLLARS)
        @NotNull
        @Builder.Default
        Money gripAddition = Money.ZERO;
        /**
         * Its non-capital losses deemed the corporation's (s. 88(1.1)(c), (d)), by the last day of the corporation's
         * taxation year in which each of the subsidiary's loss years ended, deductible from this year, one commencing
         * after the commencement of the winding-up; each for the 20 taxation years after its own (s. 111(1)(a)).
         */
        @FormLine(
                form = Form.T2_SCHEDULE_4,
                line = "105",
                name =
                        "Non-capital losses transferred on an amalgamation or on the wind-up of a subsidiary corporation",
                precision = Precision.DOLLARS)
        @Builder.Default
        Map<LocalDate, @NotNull @PositiveOrZero Money> nonCapitalLosses = Map.of();
        /**
         * Its net capital losses deemed the corporation's (s. 88(1.2)), deductible from this year: each balance at its
         * loss year's inclusion rate, as the corporation's own are kept, by the last day of the corporation's taxation
         * year in which the subsidiary's loss year ended; in full, they are Schedule 4 line 205.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
        @Builder.Default
        Map<LocalDate, @NotNull @PositiveOrZero Money> netCapitalLosses = Map.of();
        /**
         * The inclusion rate of each of those balances whose loss year's rate isn't the one in force for the year it
         * is keyed by (s. 111(1.1)(a) C), as the corporation's own net capital losses name theirs: set by the
         * engine, never read from JSON.
         */
        @JsonIgnore
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1.1)", name = "Net capital losses")
        @Builder.Default
        Map<LocalDate, Rate> netCapitalLossInclusionRates = Map.of();

        @Override
        public WoundUpSubsidiary deflate(Factor f) {
            return toBuilder()
                    .taxableIncome(taxableIncome.deflate(f))
                    .businessLimit(businessLimit.deflate(f))
                    .firstInstalmentBase(firstInstalmentBase.deflate(f))
                    .provincialFirstInstalmentBase(provincialFirstInstalmentBase.deflate(f))
                    .gripAddition(gripAddition.deflate(f))
                    .nonCapitalLosses(Deflatable.deflateEach(nonCapitalLosses, f))
                    .netCapitalLosses(Deflatable.deflateEach(netCapitalLosses, f))
                    .build();
        }

        public Optional<LocalDate> findDistributionDate() {
            return Optional.ofNullable(distributionDate);
        }

        public Optional<Province> findProvince() {
            return Optional.ofNullable(province);
        }

        /** The day its winding-up commenced: given, else the distribution's; empty where neither is. */
        public Optional<LocalDate> findWindingUpCommenced() {
            return Optional.ofNullable(windingUpCommenced != null ? windingUpCommenced : distributionDate);
        }

        public Optional<CorporationId> findCorporationId() {
            return Optional.ofNullable(corporationId);
        }

        public Optional<LocalDate> findFirstAssetReceivedDate() {
            return Optional.ofNullable(firstAssetReceivedDate);
        }

        // Bean Validation reads it by reflection.
        @SuppressWarnings("unused")
        @JsonIgnore
        @AssertTrue(message = "needs the day the corporation first received an asset of the subsidiary")
        public boolean isLinkedWithItsFirstReceipt() {
            return corporationId == null || firstAssetReceivedDate != null;
        }

        // Bean Validation reads it by reflection.
        @SuppressWarnings({"unused", "ConstantValue"})
        @JsonIgnore
        @AssertTrue(message = "needs the day its property was distributed")
        public boolean isDistributedWithItsBases() {
            return distributionDate != null
                    || ((firstInstalmentBase == null || !firstInstalmentBase.isPositive())
                            && (provincialFirstInstalmentBase == null || !provincialFirstInstalmentBase.isPositive()));
        }
    }

    /**
     * The year before last's figures last year's balance-due day reads (s. 248(1) "balance-due day" (d)(i), last year the
     * "current year"): whether it claimed the small business deduction ((A): this one or last year's claim), and its
     * taxable income against its business limit ((C)), for a corporation associated last year the totals of last year's
     * group, each member's own (II).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class YearBeforeLast implements Deflatable<YearBeforeLast> {
        /** Before the losses carried back to it (the specified future tax consequences). */
        @FormLine(form = Form.T2, line = "360", name = "Taxable income", precision = Precision.DOLLARS)
        @NotNull
        @PositiveOrZero
        Money taxableIncome;

        @FormLine(
                form = Form.T2,
                line = "428",
                name = "Reduced business limit after assignment",
                precision = Precision.DOLLARS)
        @NotNull
        @PositiveOrZero
        Money businessLimit;

        @Statute(act = Act.INCOME_TAX_ACT, section = "248(1) \"balance-due day\"", name = "Balance-due day")
        boolean smallBusinessDeductionClaimed;

        @Override
        public YearBeforeLast deflate(Factor f) {
            return toBuilder()
                    .taxableIncome(taxableIncome.deflate(f))
                    .businessLimit(businessLimit.deflate(f))
                    .build();
        }
    }

    /**
     * A corporation's taxation years that ended in a calendar year, as the next calendar year's years read them: every
     * year's adjusted aggregate investment income (s. 125(5.1)(b) E), and the last one's taxable capital employed in
     * Canada (s. 125(5.1)(a)(iii)), taxable income and business limit (s. 248(1) "balance-due day" (d)(i)(C)(II)).
     * With none ended in it (its first two years end in one calendar year), every figure nil.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class PrecedingCalendarYear implements Deflatable<PrecedingCalendarYear> {
        public static final PrecedingCalendarYear NONE = builder().build();

        /** The total of every taxation year's that ended in it. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "125(7)", name = "Adjusted aggregate investment income")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money adjustedAggregateInvestmentIncome = Money.ZERO;

        /** For its last taxation year that ended in it (Schedule 33 line 690). */
        @FormLine(
                form = Form.T2_SCHEDULE_33,
                line = "690",
                name = "Taxable capital employed in Canada",
                precision = Precision.DOLLARS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money taxableCapital = Money.ZERO;

        /**
         * For its last taxation year that ended in it, before the losses carried back to it (the specified future tax
         * consequences). Empty: not shown.
         */
        @FormLine(form = Form.T2, line = "360", name = "Taxable income", precision = Precision.DOLLARS)
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money taxableIncome;

        /** Its own federal business limit for its last taxation year that ended in it. Empty: not shown. */
        @FormLine(
                form = Form.T2,
                line = "428",
                name = "Reduced business limit after assignment",
                precision = Precision.DOLLARS)
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money businessLimit;

        public Optional<Money> findTaxableIncome() {
            return Optional.ofNullable(taxableIncome);
        }

        public Optional<Money> findBusinessLimit() {
            return Optional.ofNullable(businessLimit);
        }

        @Override
        public PrecedingCalendarYear deflate(Factor f) {
            return toBuilder()
                    .adjustedAggregateInvestmentIncome(adjustedAggregateInvestmentIncome.deflate(f))
                    .taxableCapital(taxableCapital.deflate(f))
                    .taxableIncome(Deflatable.deflateNullable(taxableIncome, f))
                    .businessLimit(Deflatable.deflateNullable(businessLimit, f))
                    .build();
        }
    }

    /** Income Tax Regulations s. 5301(3)(b)'s year: its days and its tax, as its return has them. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class LastYearOfMoreThan182Days implements Deflatable<LastYearOfMoreThan182Days> {
        /** (3): a year of less than 183 days reads it. */
        static final int SHORT_DAYS = 182;

        @FormLine(form = Form.T2, line = "060", name = "Tax year start")
        @NotNull
        LocalDate taxYearStart;

        @FormLine(form = Form.T2, line = "061", name = "Tax year-end")
        @NotNull
        LocalDate taxYearEnd;

        @FormLine(form = Form.T2, line = "700", name = "Part I tax payable", precision = Precision.DOLLARS)
        @NotNull
        @PositiveOrZero
        Money federalTax;

        @FormLine(
                form = Form.T2,
                line = "760",
                name = "Net provincial or territorial tax payable",
                precision = Precision.DOLLARS)
        @NotNull
        @PositiveOrZero
        Money provincialTax;

        TaxYear taxYear() {
            return TaxYear.builder().start(taxYearStart).end(taxYearEnd).build();
        }

        @Override
        public LastYearOfMoreThan182Days deflate(Factor f) {
            return toBuilder()
                    .federalTax(federalTax.deflate(f))
                    .provincialTax(provincialTax.deflate(f))
                    .build();
        }
    }
}
