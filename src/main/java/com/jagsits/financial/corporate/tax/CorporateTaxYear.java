package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.CarryBackWindow;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.function.UnaryOperator;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@ElectionClaimsAddUp
@NoElectionOnAnArtificialDesignation
@ForeignTaxDeductionWithinTaxPaid
@InstalmentOptionInputs
@ReceivedWithinWhatThePayerPaid
@ConnectionValuesGiven
@WithinItsInterest
public class CorporateTaxYear implements Named<CorporationId> {

    @NotNull
    @NotBlank
    CorporationId id;

    @Nullable
    String name;

    /**
     * Associated corporations (e.g. an OpCo and its HoldCo) share one business limit and one passive-income grind. Same
     * value = same group; empty means not associated with any other. A group the request holds one member of is
     * associated with corporations it doesn't hold (outsideAssociates).
     */
    @FormLine(form = Form.T2, line = "160", name = "Is the corporation an associated CCPC?")
    @Statute(act = Act.INCOME_TAX_ACT, section = "256(1)", name = "Associated corporations")
    @Nullable
    String associatedGroup;

    /**
     * The business's income as its financial statements have it (negative: a loss): after the expenses it booked,
     * amortization and those s. 18(1)(p) denies among them, before the food, beverages, entertainment and gifts the
     * request takes apart. Schedule 1 adds back and takes off what the Act doesn't allow or allows besides.
     */
    @NotNull
    @Builder.Default
    @Given
    Money activeBusinessIncome = Money.ZERO;

    /** Booked in the business's expenses: added back. */
    // At the cent: booked in its statements; Schedule 1 writes it in dollars.
    @FormLine(
            form = Form.T2_SCHEDULE_1,
            line = "104",
            name = "Amortization of tangible assets",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money amortization = Money.ZERO;

    /**
     * Salaries, wages and other remuneration for an office or employment the year's statements expense that are unpaid
     * at its end, each with the day it's paid: one unpaid 180 days after the year end is added back (s. 78(4)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "78(4)", name = "Unpaid remuneration and other amounts")
    @Builder.Default
    List<@Valid UnpaidRemuneration> unpaidRemuneration = List.of();

    /**
     * Remuneration an earlier year's statements expensed that was unpaid when its year ended, paid this year, each with
     * the year and the day: one paid more than 180 days after that year's end was added back by its return and is
     * deducted now, the expense deemed incurred in the year it's paid (s. 78(4)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "78(4)", name = "Unpaid remuneration and other amounts")
    @Builder.Default
    List<@Valid EarlierYearRemuneration> earlierYearsRemunerationPaid = List.of();

    /** Not booked: deducted from the business's income. */
    @FormLine(
            form = Form.T2_SCHEDULE_1,
            line = "403",
            name = "Capital cost allowance from Schedule 8",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money capitalCostAllowance = Money.ZERO;

    /** The financial statements' provision for the year's income taxes, which their net income is after. */
    // At the cent: booked in its statements; Schedule 1 writes it in dollars.
    @FormLine(
            form = Form.T2_SCHEDULE_1,
            line = "101",
            name = "Provision for income taxes – current",
            precision = Precision.CENTS)
    @NotNull
    @Builder.Default
    Money incomeTaxes = Money.ZERO;

    /**
     * The gain on disposing of its assets as its financial statements have it, a loss on lossOnDisposalOfAssets: the
     * statements' figures, before what the Act does to them (a loss suspended under s. 40(3.4), one s. 112(3) reduces
     * by the dividends received on the shares), which Schedule 6 takes instead. Either given, the other is nil; neither
     * given, the statements' are taken to be Schedule 6's, its gains and gifted securities' gains (investmentIncome).
     * T5 box 18's capital gains dividends are written with them.
     */
    // At the cent: booked in its statements; Schedule 1 writes it in dollars.
    @FormLine(
            form = Form.T2_SCHEDULE_1,
            line = "401",
            name = "Gain on disposal of assets per financial statements",
            precision = Precision.CENTS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money gainOnDisposalOfAssets;

    /** The loss on disposing of its assets as its financial statements have it (gainOnDisposalOfAssets). */
    // At the cent: booked in its statements; Schedule 1 writes it in dollars.
    @FormLine(form = Form.T2_SCHEDULE_1, line = "111", name = "Loss on disposal of assets", precision = Precision.CENTS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money lossOnDisposalOfAssets;

    public Optional<Money> findGainOnDisposalOfAssets() {
        return Optional.ofNullable(gainOnDisposalOfAssets);
    }

    public Optional<Money> findLossOnDisposalOfAssets() {
        return Optional.ofNullable(lossOnDisposalOfAssets);
    }

    /**
     * The gain on disposing of its assets as its financial statements have it (a loss negative): as given, or neither
     * given, its gains and its gifted securities' gains.
     */
    public Money disposalsOnTheStatements() {
        if (gainOnDisposalOfAssets == null && lossOnDisposalOfAssets == null) {
            return investmentIncome.getCapitalGains().plus(investmentIncome.getGiftedSecuritiesCapitalGains());
        }
        return findGainOnDisposalOfAssets()
                .orElse(Money.ZERO)
                .minus(findLossOnDisposalOfAssets().orElse(Money.ZERO));
    }

    /**
     * With the statements' gain on disposing of its assets (a loss negative): given where it differs from its gains
     * and its gifted securities' gains, left out where it's the same.
     */
    public CorporateTaxYear withDisposalsOnTheStatements(Money statements) {
        var without = toBuilder()
                .gainOnDisposalOfAssets(null)
                .lossOnDisposalOfAssets(null)
                .build();
        if (statements.equals(without.disposalsOnTheStatements())) {
            return without;
        }
        return without.toBuilder()
                .gainOnDisposalOfAssets(statements.atLeastZero())
                .lossOnDisposalOfAssets(statements.negate().atLeastZero())
                .build();
    }

    /**
     * With {@code gains} added to its capital gains and {@code onTheStatements} to its statements' gain on disposing of
     * its assets ({@link #withDisposalsOnTheStatements}): a sale its books have as the Act does but for a loss s.
     * 112(3)(b) reduces, which they book in full.
     */
    public CorporateTaxYear withCapitalGainsAdded(Money gains, Money onTheStatements) {
        Money statements = disposalsOnTheStatements().plus(onTheStatements);
        return withInvestmentIncome(investmentIncome.withCapitalGains(
                        investmentIncome.getCapitalGains().plus(gains)))
                .withDisposalsOnTheStatements(statements);
    }

    /**
     * The law's questions about its business (s. 125(7) "personal services business"). Empty: it isn't one.
     */
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    PersonalServicesBusiness personalServicesBusiness;

    public Optional<PersonalServicesBusiness> findPersonalServicesBusiness() {
        return Optional.ofNullable(personalServicesBusiness);
    }

    /** Whether its business is a personal services business (s. 125(7)), so not an active business. */
    public boolean carriesOnPersonalServicesBusiness() {
        return findPersonalServicesBusiness()
                .map(PersonalServicesBusiness::isPersonalServicesBusiness)
                .orElse(false);
    }

    /**
     * The first day of its taxation year. Empty: a full year, from the day after its end's month and day a year before,
     * a month's last day staying its last (docs/model/corporate-tax.md, Conventions). A year of less than 51 weeks
     * has its business limit by its days (s. 125(5)(b)); one of more than 53 weeks isn't a fiscal period (s.
     * 249.1(1)(a)).
     */
    @FormLine(form = Form.T2, line = "060", name = "Tax year start")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    LocalDate taxYearStart;

    public Optional<LocalDate> findTaxYearStart() {
        return Optional.ofNullable(taxYearStart);
    }

    public Optional<Money> findOpeningSafeIncome() {
        return Optional.ofNullable(openingSafeIncome);
    }

    /**
     * The last day of its taxation year, in the request's year (s. 249(1) a taxation year of a corporation is its
     * fiscal period). Empty: December 31.
     */
    @FormLine(form = Form.T2, line = "061", name = "Tax year-end")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    LocalDate taxYearEnd;

    public Optional<LocalDate> findTaxYearEnd() {
        return Optional.ofNullable(taxYearEnd);
    }

    /**
     * The most it may deduct under s. 20(12): the non-business-income tax paid "in respect of that income", the foreign
     * income from property it's deducted from, so nothing without that income.
     */
    Money foreignTaxDeductible() {
        return investmentIncome.getForeignNonBusinessIncome().isPositive()
                ? investmentIncome.getForeignNonBusinessTaxPaid()
                : Money.ZERO;
    }

    /** T2 line 515: what it assigns of its business limit, every row's column N. */
    Money businessLimitAssigned() {
        return businessLimitAssignments.values().stream()
                .map(BusinessLimitAssignment::getAmount)
                .reduce(Money.ZERO, Money::plus);
    }

    /** Schedule 7 line 615 before its business income caps it: every row's column FF. */
    Money incomeFromPrivateCorporationsTotal() {
        return incomeFromPrivateCorporations.values().stream()
                .map(IncomeFromPrivateCorporation::getIncome)
                .reduce(Money.ZERO, Money::plus);
    }

    /**
     * Schedule 7 line 625's assignments: every row's column GG, a payer in the request's from its own line 505 (what
     * it assigns this corporation), one outside it's as the row gives it.
     */
    Money businessLimitAssignedToIt(List<CorporateTaxYear> all) {
        var total = Money.ZERO;
        for (var row : incomeFromPrivateCorporations.entrySet()) {
            var payer = all.stream().filter(c -> c.getId().equals(row.getKey())).findFirst();
            total = total.plus(
                    payer.isPresent()
                            ? payer.get().assignedTo(id)
                            : row.getValue().findBusinessLimitAssigned().orElse(Money.ZERO));
        }
        return total;
    }

    /** What it assigns the corporation of its business limit (its row's line 505), nil where none. */
    private Money assignedTo(CorporationId recipient) {
        return businessLimitAssignments.entrySet().stream()
                .filter(row -> row.getKey().equals(recipient))
                .map(row -> row.getValue().getAmount())
                .findFirst()
                .orElse(Money.ZERO);
    }

    /** Its taxation year, the one ending in the year given. */
    public TaxYear taxYear(Year year) {
        var full = TaxYear.fullYearEndingIn(year, fiscalYearEnd(year));
        return findTaxYearStart()
                .map(start -> full.toBuilder().start(start).build())
                .orElse(full);
    }

    /**
     * The calendar years its three taxation years before the one ending in {@code year} end in, the first preceding
     * first: those its carry-back lines 901 to 903 (911 to 913, 951 to 953) reach (s. 111(1)(a), (b), s. 186(1)(d)),
     * counted by its own taxation years ({@code opening.taxationYearEnds}, else as they default).
     */
    public List<Year> precedingTaxationYears(Year year) {
        var years = TaxationYears.of(this, year);
        var preceding = new ArrayList<Year>(CarryBackWindow.YEARS);
        for (int back = 1; back <= CarryBackWindow.YEARS; back++) {
            preceding.add(years.endsIn(back));
        }
        return preceding;
    }

    /**
     * The last days of its three taxation years before the one ending in {@code year}, the first preceding first: the
     * years its carry-back lines reach, as {@link #precedingTaxationYears} counts them.
     */
    public List<LocalDate> precedingTaxationYearEnds(Year year) {
        var years = TaxationYears.of(this, year);
        var ends = new ArrayList<LocalDate>(CarryBackWindow.YEARS);
        for (int back = 1; back <= CarryBackWindow.YEARS; back++) {
            ends.add(years.end(back));
        }
        return ends;
    }

    /**
     * Whether {@code filed}, its filing for the calendar year {@code filedIn}, is of one of its three taxation years
     * before the one ending in {@code year} ({@link #precedingTaxationYearEnds}): what a {@code precedingYears} entry
     * may hold of it (ValidPrecedingYears refuses another).
     */
    public boolean isPrecededBy(Year year, CorporateTaxYear filed, Year filedIn) {
        return precedingTaxationYearEnds(year).contains(filed.taxYear(filedIn).end());
    }

    /** The opening's last day: the last day of its taxation year before the one ending in the year given. */
    LocalDate openingsLastDay(Year year) {
        return taxYear(year).start().minusDays(1);
    }

    /** The last day of its taxation year that ends in the year given: its fiscal year end's month and day in it. */
    LocalDate taxYearEndIn(Year year) {
        return TaxYear.sameDayIn(year, fiscalYearEnd(year));
    }

    private LocalDate fiscalYearEnd(Year year) {
        return findTaxYearEnd().orElseGet(() -> defaultFiscalYearEnd(year));
    }

    private static LocalDate defaultFiscalYearEnd(Year year) {
        return year.atMonth(12).atEndOfMonth();
    }

    /**
     * Food, beverages and entertainment paid to earn the business income, not in it: only part is deductible from it.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "67.1(1)", name = "Expenses for food, beverages and entertainment")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money mealsAndEntertainment = Money.ZERO;

    /**
     * Its long-haul truck drivers' food and beverages during eligible travel periods, paid to earn the business income,
     * not in it: most of it is deductible from it.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "67.1(5) \"specified percentage\"",
            name = "Long-haul truck drivers' meals")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money longHaulTruckDriverMeals = Money.ZERO;

    /**
     * Gifts to registered charities and other qualified donees this year (cash or fair market value of property):
     * deducted from taxable income, or carried forward (Schedule 2, s. 110.1(1)(a)).
     */
    // At the cent: the gifts made; Schedule 2 writes them in dollars.
    @FormLine(
            form = Form.T2_SCHEDULE_2,
            line = "210",
            name = "Total charitable donations made in the current year",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money donations = Money.ZERO;

    /**
     * What it claims of its gifts and losses this year ("such part as the corporation claims", ss. 110.1(1), 111(1)),
     * and carries back.
     */
    @NotNull
    @Valid
    @Builder.Default
    Claims claims = Claims.MOST;

    @NotNull
    @Valid
    @Builder.Default
    CorporateInvestmentIncome investmentIncome =
            CorporateInvestmentIncome.builder().build();

    /**
     * T5 slips received by the corporation: box 13 (interest from Canadian sources, into Schedule 1 and Schedule 7
     * property income) and box 18 (capital gains dividends, Schedule 6 line 875, ITA ss. 130.1(4)(b), 131(1)(b)).
     * Taxable Canadian dividends (boxes 24 and 10) go on dividendsReceived (Schedule 3 Part 1, row by row).
     */
    @Builder.Default
    List<@Valid @NotNull CorporateT5Slip> t5Slips = List.of();

    /** The T5 slips' Canadian interest (box 13). */
    @JsonIgnore
    public Money getSlipInterest() {
        return t5Slips.stream().map(CorporateT5Slip::getInterest).collect(Money.summing());
    }

    /** The T5 slips' capital gains dividends (box 18, Schedule 6 line 875). */
    @JsonIgnore
    public Money getSlipCapitalGainsDividends() {
        return t5Slips.stream().map(CorporateT5Slip::getCapitalGainsDividends).collect(Money.summing());
    }

    /**
     * Dividends from taxable Canadian corporations, Schedule 3's Part 1 row by row: each portfolio dividend (a T5's, from
     * a payer outside the request it holds none of the shares of) its own row, as the form writes each in dollars.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "186(1)(a)", name = "Part IV tax on portfolio dividends")
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "186(1)(b)",
            name = "Part IV tax on dividends from connected corporations")
    @Builder.Default
    List<@Valid TaxableDividendReceived> dividendsReceived = List.of();

    /**
     * The persons it doesn't deal with at arm's length in the year, with whom it controls a payer (s. 186(2)): those
     * related to it (s. 251(1)(a), (2)) and the personal trusts it or one of them is beneficially interested in (s.
     * 251(1)(b)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "251(1)", name = "Arm's length")
    @Builder.Default
    List<@NotNull PartyId> notAtArmsLengthPersons = List.of();

    @NotNull
    @Valid
    @Builder.Default
    Dividends dividendsPaid = Dividends.NONE;

    /**
     * Of dividendsPaid, what its winding-up pays its holders (s. 84(2)), booked by the calculator once the payout is
     * worked out; never a request input. Its holders' parts go to the wind-up's shareholders, never into a holder's
     * dividendsReceived from before it, so the payer's T2054 row for it is marked, and the proportions of dividends
     * received (s. 184(3)(d)(ii), s. 185.1(2)(c)) leave it out.
     */
    @JsonIgnore
    @Builder.Default
    Dividends paidOnWindingUp = Dividends.NONE;

    /**
     * Of investmentIncome's capitalGains, the gains (a loss negative) of the year's own dispositions on its winding-up,
     * booked by the calculator; never a request input. Each is a row of Schedule 6, written in dollars: its sale of its
     * investments, each subsidiary's investments distributed to it and sold, its shares of each subsidiary disposed of.
     */
    @JsonIgnore
    @Builder.Default
    List<Money> windUpGains = List.of();

    /**
     * Continuing corporate shareholder's gains (a loss negative) on shares of winding-up corporations in this request,
     * booked by WindingUp onto Schedule 6 Part 1 (shares) and line 890; never a request input.
     */
    @JsonIgnore
    @Builder.Default
    List<Money> windUpShareGains = List.of();

    /**
     * What the subsidiaries wound up into it under s. 88(1) pass to it in the year, each on the day it receives their
     * assets (s. 88(1)(e.2)), booked by the calculator from their returns; never a request input. A year as filed
     * gives them as its return took them (CorporateTax.receivedOnWindingUp), its subsidiaries' wind-ups gone.
     */
    @JsonIgnore
    @Builder.Default
    List<ReceivedOnWindingUp> receivedOnWindingUp = List.of();

    /**
     * Of the eligible dividends designated past the GRIP at the year end, what it elects to treat as a separate taxable
     * dividend, not eligible, so no Part III.1 tax is on it (s. 185.1(2)); no more than the excessive designation.
     */
    @FormLine(
            form = Form.T2_SCHEDULE_55,
            line = "180",
            name = "Excessive eligible dividend designations elected under subsection 185.1(2)",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money excessiveDesignationElected = Money.ZERO;

    /**
     * Its election under s. 185.1(2) by original dividend: each eligible dividend it elected on, and the amount it claimed
     * on it, at most that dividend's excessive designation (s. 89(1) "excessive eligible dividend designation" (a):
     * the year's excess × the dividend ÷ the year's eligible dividends). Given, line 180 is their total. None given,
     * line 180 is the whole election, a complete one: what each holder receives of it is s. 185.1(2)(c)'s "pro rata
     * portion" of the separate taxable dividend, its share of the eligible dividends designated.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "185.1(2)",
            name = "Election to treat excessive eligible dividend designation as an ordinary dividend")
    @Builder.Default
    List<@Valid @NotNull ExcessiveDesignationClaim> excessiveDesignationClaims = List.of();

    /**
     * Its eligible dividends were paid, or a transaction undertaken, to maintain or increase its GRIP artificially: the
     * whole designation is excessive (s. 89(1) "excessive eligible dividend designation" (c)), bearing Part III.1's
     * further rate (s. 185.1(1)(b)), which no election takes (s. 185.1(2)), so excessiveDesignationClaims and
     * excessiveDesignationElected are left out. One flag for the year: every eligible dividend of the year, the
     * wind-up's included. (c) is tested dividend by dividend, and a year whose dividends (c) describes only some of
     * can't be expressed.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "89(1) \"excessive eligible dividend designation\"",
            name = "Excessive eligible dividend designation")
    boolean artificialEligibleDesignation;

    /**
     * The year's capital dividend account by day (Schedule 89's Part 2B, a row a day; for a capital dividend, the day it
     * became payable, Form T2054): each capital dividend is tested against the account immediately before it (s.
     * 83(2)(a)), a day's other events counted before its dividends. Of the year's capital gains, capital dividends
     * received and capital dividends paid, what the days leave out is taken at the year's end; empty, all of it.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "83(2)", name = "Capital dividend")
    @Builder.Default
    List<@Valid @NotNull CdaDay> capitalDividendAccountDays = List.of();

    /** The life insurance policies whose proceeds it received in the year on a death (Schedule 89's Part 6). */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "89(1) \"capital dividend account\"",
            name = "Capital dividend account")
    @PoliciesNamedOnce
    @Builder.Default
    List<@Valid @NotNull CorporateLifeInsurance> lifeInsurance = List.of();

    /**
     * Its taxable capital employed in Canada for this year (s. 181.2), which grinds next year's business limit, and
     * this year's when it was associated last year and isn't this year (s. 125(5.1)(a)(ii)). Empty: the opening's, as
     * though it didn't change.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "181.2(1)", name = "Taxable capital employed in Canada")
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money taxableCapital;

    public Optional<Money> findTaxableCapital() {
        return Optional.ofNullable(taxableCapital);
    }

    /**
     * Its balance sheet at the year end as Schedule 33 asks it, from which this year's taxable capital is worked out
     * in place of taxableCapital. Empty: taxableCapital.
     */
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    BalanceSheet balanceSheet;

    public Optional<BalanceSheet> findBalanceSheet() {
        return Optional.ofNullable(balanceSheet);
    }

    /**
     * Its percentage of the business limit in its associated group's agreement (Schedule 23, column 5, two decimals of a
     * percent), the others' their own: given on every member or none (every one 0 is a group filing none, s. 125(2)).
     * Empty for every member: chosen by {@code policy.businessLimitAgreement} ({@code LEAST_TAX} by default: the group's
     * tax made least, ties to {@code LARGEST_INCOME_FIRST}'s agreement).
     */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @FormLine(form = Form.T2_SCHEDULE_23, line = "5", name = "Percentage of the business limit")
    @DecimalMin("0")
    @DecimalMax("1")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Rate businessLimitShare;

    public Optional<Rate> findBusinessLimitShare() {
        return Optional.ofNullable(businessLimitShare);
    }

    /**
     * Its business limit for its first taxation year ending in the calendar year in which it was associated with a
     * corporation it is associated with in this one, as that year's agreement allocated it (that year's Schedule 23,
     * column 6: before its days, what that year assigned and the reductions): this year, a later one ending in the same
     * calendar year, has the lesser of it and what this year's agreement allocates (s. 125(5)(a)), less what this year
     * assigns (s. 125(3.1)), then by its days (s. 125(5)(b)); what the first year assigned doesn't reach it. The
     * province's for that year is its own Act's reading of the same agreement. Empty: no earlier taxation year ending
     * in the calendar year in which it was associated with one of them.
     */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @FormLine(form = Form.T2_SCHEDULE_23, line = "6", name = "Business limit allocated", precision = Precision.DOLLARS)
    @Statute(act = Act.INCOME_TAX_ACT, section = "125(5)", name = "Special rules for business limit")
    @StatuteByJurisdiction(by = ProvincialCorporateTax.class, method = "firstYearBusinessLimit")
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money firstYearBusinessLimit;

    public Optional<Money> findFirstYearBusinessLimit() {
        return Optional.ofNullable(firstYearBusinessLimit);
    }

    /**
     * The corporations in its associated group the request doesn't hold, given on one member: their part of the
     * group's agreement and last year's figures the grinds add. Empty: none, but in a group of one.
     */
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    OutsideAssociates outsideAssociates;

    public Optional<OutsideAssociates> findOutsideAssociates() {
        return Optional.ofNullable(outsideAssociates);
    }

    /**
     * Next year as its business limit is ground for it (s. 125(5.1): by its next year's associated group's figures
     * for this year), for nextYearBusinessLimit. Empty: in this year's group, carrying on.
     */
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    NextYear nextYear;

    public Optional<NextYear> findNextYear() {
        return Optional.ofNullable(nextYear);
    }

    /**
     * What it assigns of its business limit to each CCPC it serves (s. 125(3.2); T2 page 5), by that corporation's id,
     * in the request or not. Empty: none.
     */
    @Builder.Default
    Map<CorporationId, @Valid @NotNull BusinessLimitAssignment> businessLimitAssignments = Map.of();

    /**
     * Its income from serving each private corporation it or its shareholders hold an interest in (Schedule 7 Part 7),
     * by that corporation's id, in the request or not. Empty: none.
     */
    @Builder.Default
    Map<CorporationId, @Valid @NotNull IncomeFromPrivateCorporation> incomeFromPrivateCorporations = Map.of();

    /**
     * Of its interest (investmentIncome.interest and the T5 slips' box 13), the amounts paid or payable by corporations
     * it is associated with in the year that they deduct, or may, in computing their income from an active business
     * carried on in Canada (s. 129(6): the "deductible portion"): left out of its income from property for aggregate
     * investment income, and its income from an active business for s. 125. Empty: none.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "129(6)",
            name = "Investment income from associated corporation deemed to be active business income")
    @Builder.Default
    List<@Valid @NotNull IncomeFromAssociatedCorporation> fromAssociatedCorporations = List.of();

    /**
     * A later year's non-capital loss carried back to this one (s. 111(1)(a): "for the 3 preceding taxation years"),
     * where the year is reassessed for it: a specified future tax consequence for the year (s. 248(1), s. 161(7)(a)),
     * which its GRIP is before (s. 89(1) "general rate income pool" A). Deductible beside the opening's, dated by none
     * of their years.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money nonCapitalLossesCarriedBack = Money.ZERO;

    /*
     * A later year's non-capital loss carried back to reduce this year's Part IV tax (ITA s. 186(1)(d)(i); Schedule 4
     * lines 911 to 913). Set internally by PrecedingYears when reassessing a preceding year; reduces Part IV tax and
     * its RDTOH additions without changing Schedule 4 line 130 or 135.
     */
    @JsonIgnore
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money nonCapitalLossesCarriedBackForPartIV = Money.ZERO;

    /**
     * Later years' net capital losses carried back to this one (s. 111(1)(b)), at each loss year's rate, keyed by the
     * loss year's last day: one of the three taxation years after this one.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
    @Builder.Default
    Map<LocalDate, @NotNull @PositiveOrZero Money> netCapitalLossesCarriedBack = Map.of();

    /**
     * The inclusion rate of each loss year of the net capital losses carried back whose rate isn't the one in force for
     * its year: a year a stress case's change fell inside, at the blended rate it was filed at (s. 111(1.1)(a) C; the
     * model's corporate tax file, Indexing and years). Set where the preceding years are reassessed, never read from
     * JSON, as the change is; left out: each at its year's.
     */
    @JsonIgnore
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1.1)", name = "Net capital losses")
    @Builder.Default
    Map<LocalDate, Rate> netCapitalLossCarriedBackInclusionRates = Map.of();

    /**
     * With losses carried back to it, its claims as determined before them, which its GRIP reads (s. 89(1) "general rate
     * income pool" A; s. 248(1) "specified future tax consequence"). Left out, its claims as given.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "89(1) \"general rate income pool\"",
            name = "General rate income pool")
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    ClaimsBeforeFutureTaxConsequences claimsBeforeFutureTaxConsequences;

    /**
     * What the last return carries in. Given, the corporation had a preceding taxation year (the figures s. 157(1.2)
     * asks of it); left out, this is its first.
     */
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Opening opening;

    /**
     * Its safe income on hand at the year's start (ITA s. 55(2.1)(c): the income earned or realized that could
     * reasonably be considered to contribute to the capital gain on its shares), last year's response's closing
     * (its safeIncomeOnHand's closing). Given, the calculator keeps the account: s. 55(2) is taken to apply to every
     * taxable dividend it pays another corporation of the request but on a winding-up, each holder's row given its
     * part (SafeIncome.attributed), and the response gives the year's account. Left out, it keeps none: a row
     * from it reads s. 55(2) by its own safeIncome. Below nil where losses took it there: later income makes it up
     * first, and no holder has a part of it.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "55(2.1)(c)", name = "Safe income")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money openingSafeIncome;

    /**
     * Each of the three years before whose taxable income the losses it carries back from the year reached (Schedule
     * 53's Part 2): its full rate taxable income before and after takes off its GRIP at the year end (s. 89(1) "general
     * rate income pool", B). The earlier years' pools, and so the opening, stay as filed (A is "before taking into
     * consideration the specified future tax consequences").
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "89(1) \"general rate income pool\"",
            name = "General rate income pool")
    @Builder.Default
    List<@Valid @NotNull T2Schedule53PriorYear> futureTaxConsequences = List.of();

    /**
     * The corporations of the request winding up into it under s. 88(1) whose property, all or substantially all of
     * it, is distributed to it in the year, each on its day (the end of it): its first instalment base for the year
     * adds theirs (Income Tax Regulations s. 5301(6)(a)), the instalments due on or before the day as if it didn't
     * (5301(7)).
     */
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(6)", name = "Instalment base on a winding-up")
    @Builder.Default
    List<@Valid @NotNull SubsidiaryPropertyDistributed> subsidiaryDistributions = List.of();

    @FormLine(form = Form.T2, line = "750", name = "Provincial or territorial jurisdiction")
    @NotNull
    @Builder.Default
    Province province = Province.DEFAULT;

    /**
     * How it pays instalments (MONTHLY, QUARTERLY or NONE), only when the year's federal or provincial tax is over the
     * threshold. Empty: chosen, quarterly where it qualifies as a small-CCPC (s. 157(1.1)), else monthly.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "157(1)", name = "Instalments")
    @Statute(act = Act.INCOME_TAX_ACT, section = "157(1.1)", name = "Small-CCPC quarterly instalments")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    InstalmentFrequency instalments;

    /**
     * Which of s. 157(1)(a)'s (and (1.1)(a)'s) ways it pays its federal instalments. Empty: chosen by the request's
     * policy where instalments are required.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "157(1)", name = "Instalments")
    @Statute(act = Act.INCOME_TAX_ACT, section = "157(1.1)", name = "Small-CCPC quarterly instalments")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    InstalmentOption instalmentOption;

    /**
     * "The total of the amounts estimated by it to be the taxes payable by it under this Part and Parts VI, VI.1 and
     * XIII.1 for the year" (T7B-CORP Worksheet 1's H), which option 1 pays by: only with it.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "157(1)", name = "Instalments")
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money estimatedTax;

    /**
     * How it pays its instalments under its province's Act, its own election. Empty, or its option empty: chosen as the
     * federal option where the province's instalments are required.
     */
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    ProvincialInstalments provincialInstalments;

    /**
     * Actual instalment payments made on account of the year's tax (T2 line 840, ITA ss. 161(2), (2.2), 163.1). Empty
     * (omitted): perfect on-time compliance is assumed. Present (including an empty payments list, meaning none paid):
     * actual instalments are summed to line 840 and instalment interest and penalties are computed.
     */
    @Valid
    @Statute(act = Act.INCOME_TAX_ACT, section = "161(2)", name = "Interest on instalments")
    @Statute(act = Act.INCOME_TAX_ACT, section = "163.1", name = "Penalty for late or deficient instalments")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    ActualInstalments actualInstalments;

    private static final Opening NO_OPENING = Opening.builder().build();

    /** The last return's figures; none given, every one nil (its first year). */
    // Not the JSON property: the field is, so one not given stays left out (no preceding year).
    @JsonIgnore
    public Opening getOpening() {
        return opening == null ? NO_OPENING : opening;
    }

    /** It had a preceding taxation year: the request gives what its return carries in. */
    public boolean hasPrecedingYear() {
        return opening != null;
    }

    /**
     * Its last taxation year (the opening's) ended in {@code year}, the calendar year this one ends in: a second or
     * later taxation year ending in it (s. 249(1.1)), whose last year didn't end in the preceding calendar year.
     */
    public boolean lastYearEndedIn(Year year) {
        return opening != null
                && taxYearStart != null
                && taxYearStart.getYear() == year.getValue()
                && taxYearStart.getDayOfYear() > 1;
    }

    /**
     * Its adjusted aggregate investment income for each of its taxation years that ended in the calendar year before
     * {@code year}, the one this year ends in (s. 125(5.1)(b) E): the last year's and those before it that ended in
     * the same calendar year; where the last year ended in {@code year} itself, the opening's
     * {@code precedingCalendarYear}'s.
     */
    public Money adjustedAggregateInvestmentIncomeOfPrecedingCalendarYear(Year year) {
        var last = getOpening();
        return lastYearEndedIn(year)
                ? precedingCalendarYear().getAdjustedAggregateInvestmentIncome()
                : last.adjustedAggregateInvestmentIncomeOfItsCalendarYear();
    }

    /**
     * Its taxable capital employed in Canada for its last taxation year that ended in the calendar year before
     * {@code year} (s. 125(5.1)(a)(iii)): the last year's; where that ended in {@code year} itself, the opening's
     * {@code precedingCalendarYear}'s.
     */
    public Money taxableCapitalOfPrecedingCalendarYear(Year year) {
        return lastYearEndedIn(year)
                ? precedingCalendarYear().getTaxableCapital()
                : T2Schedule33.lastYear(getOpening());
    }

    /**
     * The opening's {@code precedingCalendarYear} of a year whose last year ended in the calendar year it ends in: the
     * request's rules require it ({@link LaterYearInTheCalendarYear}), so one filed without it is a caller's defect,
     * never read as nil.
     */
    Opening.PrecedingCalendarYear precedingCalendarYear() {
        return getOpening()
                .findPrecedingCalendarYear()
                .orElseThrow(() -> new IllegalStateException(id + "'s last taxation year ended in the calendar year"
                        + " this one ends in, and its opening gives no precedingCalendarYear (ITA s. 125(5.1))"));
    }

    /**
     * Its taxation years that ended in the calendar year before {@code year}, the one this year ends in, as a further
     * taxation year of it ending in {@code year} gives them (that year's {@code opening.precedingCalendarYear}): this
     * year's own where its last year ended in {@code year} too, else from its opening, the last year's figures and the
     * adjusted aggregate investment income of those before it that ended in the same calendar year; every figure nil
     * with no preceding year.
     */
    public Opening.PrecedingCalendarYear yearsEndedInTheCalendarYearBefore(Year year) {
        return lastYearEndedIn(year) ? precedingCalendarYear() : getOpening().asPrecedingCalendarYear();
    }

    /** It's connected with the payer of {@code received} (s. 186(4)), by the payer's shareholdings it gives. */
    public boolean connectedWith(TaxableDividendReceived received) {
        return Connection.connected(this, received);
    }

    /**
     * s. 186(4)(b) decides whether it's connected with the payer of {@code received}, and so reads each class's fair
     * market value: it holds more than 10% of the payer's voting shares and doesn't control it ((a)).
     */
    public boolean connectionReadsValues(TaxableDividendReceived received) {
        return received.findPayerShareholdings()
                .map(this::connectionReadsValues)
                .orElse(false);
    }

    /** {@link #connectionReadsValues(TaxableDividendReceived)}, by the payer's shareholdings: a dividend's or a subsidiary's. */
    public boolean connectionReadsValues(Shareholdings payer) {
        return Connection.valuesRead(this, payer);
    }

    /**
     * This year with its opening changed; with none, changed from an empty one and given only where the change gives
     * it a figure (else still its first year).
     */
    public CorporateTaxYear withOpeningChanged(UnaryOperator<Opening> change) {
        var changed = change.apply(getOpening());
        return opening == null && changed.equals(NO_OPENING) ? this : withOpening(changed);
    }

    /**
     * The small-CCPC test (s. 157(1.2)(a)) decides its instalments, paid as {@code frequency} (none: chosen by it),
     * with a preceding year whose taxable income isn't given: they're required (s. 157(2.1)) and paid quarterly, or
     * their frequency is left out.
     */
    public boolean needsLastYearsTaxableIncome(@Nullable InstalmentFrequency frequency, InstalmentSchedule payments) {
        return hasPrecedingYear()
                && getOpening().findTaxableIncome().isEmpty()
                && (payments.federalInstalmentsRequired() || payments.provincialInstalmentsRequired())
                && (frequency == null || frequency == InstalmentFrequency.QUARTERLY);
    }

    /** The losses the year can deduct: the opening's, with the later years' carried back to it. */
    public Optional<ClaimsBeforeFutureTaxConsequences> findClaimsBeforeFutureTaxConsequences() {
        return Optional.ofNullable(claimsBeforeFutureTaxConsequences);
    }

    public boolean hasNetCapitalLossesCarriedBack() {
        return netCapitalLossesCarriedBack.values().stream().anyMatch(Money::isPositive);
    }

    public Opening openingWithLossesCarriedBack() {
        var o = getOpening();
        return nonCapitalLossesCarriedBack.isZero() && !hasNetCapitalLossesCarriedBack()
                ? o
                : o.toBuilder()
                        .nonCapitalLosses(o.getNonCapitalLosses().plus(nonCapitalLossesCarriedBack))
                        .netCapitalLosses(NetCapitalLossBalances.of(o.getNetCapitalLosses())
                                .plus(netCapitalLossesCarriedBack)
                                .balances())
                        .build();
    }

    public Optional<InstalmentFrequency> findInstalments() {
        return Optional.ofNullable(instalments);
    }

    public Optional<InstalmentOption> findInstalmentOption() {
        return Optional.ofNullable(instalmentOption);
    }

    public Optional<Money> findEstimatedTax() {
        return Optional.ofNullable(estimatedTax);
    }

    public Optional<ProvincialInstalments> findProvincialInstalments() {
        return Optional.ofNullable(provincialInstalments);
    }

    public Optional<ActualInstalments> findActualInstalments() {
        return Optional.ofNullable(actualInstalments);
    }

    /** Winds up at the end of the year: sells its investments and pays out all it has left. Empty: it carries on. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    WindUpYear windUp;

    public Optional<WindUpYear> findWindUp() {
        return Optional.ofNullable(windUp);
    }

    /** The wind-up, or null: for the election checks the electing calculator makes at every evaluation. */
    @Nullable
    WindUpYear windUpOrNull() {
        return windUp;
    }

    /**
     * The year's return as last assessed, where this request reassesses it (s. 152(6)): the response's reassessed
     * gives what the reassessment changes. Empty: a return as filed.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "152(6)(c)", name = "Reassessment where certain deductions claimed")
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    AsAssessed asAssessed;

    public Optional<AsAssessed> findAsAssessed() {
        return Optional.ofNullable(asAssessed);
    }

    @JsonIgnore
    public WindUpYear getWindUp() {
        return findWindUp().orElseThrow(() -> new IllegalStateException("Corporation " + id + " isn't winding up"));
    }

    /** A warning about this corporation: {@code format}'s %s its name. */
    Warning warning(Year year, String code, Money amount, String format) {
        return Warning.builder()
                .year(year)
                .code(code)
                .about(List.of(id))
                .amount(amount)
                .message(String.format(format, displayName()))
                .build();
    }

    static CorporateTaxYear get(List<CorporateTaxYear> corporations, CorporationId id) {
        for (var c : corporations) {
            if (c.getId().equals(id)) {
                return c;
            }
        }
        throw new NoSuchElementException("No corporation with id " + id);
    }
}
