package com.jagsits.financial.planning.corporation.model;

import static java.util.stream.Collectors.toSet;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.FormLineByJurisdiction;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.*;
import com.jagsits.financial.common.validation.UniqueIds;
import com.jagsits.financial.corporate.tax.InstalmentFrequency;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.Subsidiary.LastAcquiredControl;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.payroll.PayrollRequest.PastYear;
import com.jagsits.financial.payroll.ProvincialPayrollTax;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.DueFromShareholderAccount;
import com.jagsits.financial.planning.account.OneCashFlowAccount;
import com.jagsits.financial.planning.account.ShareholderLoanAccount;
import com.jagsits.financial.planning.business.BeforeStart;
import com.jagsits.financial.planning.business.BusinessIncome;
import com.jagsits.financial.planning.business.BusinessOwner;
import com.jagsits.financial.planning.business.RunningCost;
import com.jagsits.financial.planning.common.AllowedAmountTypes;
import com.jagsits.financial.planning.common.Elements;
import com.jagsits.financial.planning.common.Growth;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.common.PlanReference;
import com.jagsits.financial.planning.debt.CorporateDebt;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.event.Scheduled;
import com.jagsits.financial.planning.event.ValidPaymentDates;
import com.jagsits.financial.planning.funding.TopUp;
import com.jagsits.financial.planning.property.Property;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import lombok.*;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@KnownShareClasses
@RemainingPropertyHeld
@DividendsReceivedByTheirHolders
@ValidPoolDividends
@KnownLoanShareholders
@BalanceSheetHoldsShareholderLoans
public class Corporation implements Named<CorporationId>, BusinessOwner {

    @NotNull
    @NotBlank
    CorporationId id;

    @Nullable
    String name;

    /**
     * Corporations associated besides what their shareholdings make them (s. 256, Associations): control in fact,
     * shareholders outside the plan. Same value = same group; empty: as the shareholdings say.
     */
    @Nullable
    String associatedGroup;

    /**
     * Empty: where most of its votes' holders live at the start (CorporationNormalizer; Reg. 400(2)(a)), else
     * Province.DEFAULT.
     */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Province province;

    @Builder.Default
    List<@NotNull(groups = Elements.class) @Valid Shareholder> shareholders = List.of();

    /**
     * The month and day each of its taxation years ends (T2 line 061, s. 249(1)(a)); left out, December 31. A February
     * 29 end is February's last day every year, a February 28 one the 28th every year.
     */
    @FormLine(form = Form.T2, line = "061", name = "Tax year-end")
    @Statute(act = Act.INCOME_TAX_ACT, section = "249(1)", name = "Definition of taxation year")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    MonthDay taxYearEnd;

    /**
     * Its taxation year ending in the calendar year {@code year} (s. 249(1)(a), (1.1)): with {@link #taxYearContaining}
     * and {@link #taxYearAfter}, the one place a plan's corporation's year's days are worked out, which every reader
     * asks.
     */
    public TaxYear taxYearEndingIn(Year year) {
        return findTaxYearEnd().map(end -> TaxYear.endingIn(year, end)).orElseGet(() -> TaxYear.calendar(year));
    }

    /** Its taxation year that includes {@code day}: its first in a plan starting on that day. */
    public TaxYear taxYearContaining(LocalDate day) {
        return findTaxYearEnd()
                .map(end -> TaxYear.containing(day, end))
                .orElseGet(() -> TaxYear.calendar(Year.from(day)));
    }

    /**
     * Its full taxation year after {@code taxYear}, one of its own, by its year end's month and day: the dates alone
     * can't tell, a year ending February 28, 2027 being followed by one ending February 28 or 29, 2028.
     */
    public TaxYear taxYearAfter(TaxYear taxYear) {
        return taxYearEndingIn(Year.from(taxYear.end()).plusYears(1));
    }

    /**
     * The month and day each of its taxation years ends (T2 line 061), where the plan names one other than the calendar
     * year's: none for December 31 given, so a plan that writes it out projects as one that leaves it out.
     */
    public Optional<MonthDay> findTaxYearEnd() {
        return Optional.ofNullable(taxYearEnd).filter(end -> !TaxYear.isTheCalendarYears(end));
    }

    public Money openingAssets(LocalDate startDate, @Nullable LifeEvents events) {
        Money accountTotal = accounts.stream().map(Account::openingValue).collect(Money.summing());
        Money propertyTotal = properties == null
                ? Money.ZERO
                : properties.stream()
                        .filter(Objects::nonNull)
                        .filter(p -> heldBefore(p.findAcquired().orElse(null), startDate, events))
                        .map(Property::getValue)
                        .filter(Objects::nonNull)
                        .collect(Money.summing());
        Money debtTotal = debts == null
                ? Money.ZERO
                : debts.stream()
                        .filter(Objects::nonNull)
                        .filter(d -> heldBefore(d.findAdvanced().orElse(null), startDate, events))
                        .map(CorporateDebt::getBalance)
                        .filter(Objects::nonNull)
                        .collect(Money.summing());
        return accountTotal.plus(propertyTotal).minus(debtTotal);
    }

    /** Whether a property/debt with optional {@code date} (acquired/advanced) was already held before {@code startDate}. */
    public static boolean heldBefore(@Nullable PlanDate date, LocalDate startDate, @Nullable LifeEvents events) {
        if (date == null) {
            return true;
        }
        Optional<LocalDate> resolved = events != null
                ? date.findDay(events)
                : date instanceof PlanDate.Date d ? Optional.of(d.getDate()) : Optional.empty();
        return resolved.map(day -> day.isBefore(startDate)).orElse(false);
    }

    /** Validation reads it before a missing account is reported, so a null one is passed over. */
    @SuppressWarnings("ConstantValue")
    public List<ShareholderLoanAccount> shareholderLoans() {
        return accounts.stream()
                .filter(Objects::nonNull)
                .filter(ShareholderLoanAccount.class::isInstance)
                .map(ShareholderLoanAccount.class::cast)
                .toList();
    }

    /** A null account is passed over, as in shareholderLoans. */
    @SuppressWarnings("ConstantValue")
    public List<DueFromShareholderAccount> dueFromShareholders() {
        return accounts.stream()
                .filter(Objects::nonNull)
                .filter(DueFromShareholderAccount.class::isInstance)
                .map(DueFromShareholderAccount.class::cast)
                .toList();
    }

    /**
     * The corporations among {@code corporations} that hold its shares, each once, in the order they're listed.
     * Validation reads it before a missing shareholder or holder is reported, so one is passed over.
     */
    @SuppressWarnings("ConstantValue")
    public List<CorporationId> corporateHolders(Set<CorporationId> corporations) {
        if (shareholders == null) {
            return List.of();
        }
        return shareholders.stream()
                .filter(Objects::nonNull)
                .map(Shareholder::getHolderId)
                .filter(Objects::nonNull)
                .flatMap(party -> party.findCorporation().stream())
                .filter(corporations::contains)
                .distinct()
                .toList();
    }

    public Optional<ShareholderLoanAccount> findShareholderLoan(PersonId shareholderId) {
        return shareholderLoans().stream()
                .filter(loan -> shareholderId.equals(loan.getShareholderId()))
                .findFirst();
    }

    /** Whether {@code shareClassId} has no fixed redemption value (so it participates in growth). */
    public boolean isGrowthClass(ShareClassId shareClassId) {
        return shareClasses == null
                || shareClasses.stream()
                        .filter(Objects::nonNull)
                        .filter(c -> shareClassId.equals(c.getId()))
                        .allMatch(c -> c.findFixedValue().isEmpty());
    }

    /** Whether {@code shareClassId}'s shares carry votes: a class it doesn't list does (shares held of no class). */
    public boolean isVotingClass(ShareClassId shareClassId) {
        return shareClasses == null
                || shareClasses.stream()
                        .filter(Objects::nonNull)
                        .filter(c -> shareClassId.equals(c.getId()))
                        .allMatch(ShareClass::isVoting);
    }

    public Optional<Province> findProvince() {
        return Optional.ofNullable(province);
    }

    @JsonIgnore
    public Province getProvince() {
        return findProvince()
                .orElseThrow(() -> new IllegalStateException("No province until the corporation is normalized"));
    }

    @UniqueIds
    @Builder.Default
    List<@Valid ShareClass> shareClasses = List.of();

    @UniqueIds
    @Builder.Default
    List<@Valid ClassDividend> dividends = List.of();

    @Valid
    @Nullable
    BusinessIncome businessIncome;

    /** Its business income while its business runs, else its investment income. */
    @Override
    public DeductibleFrom expensesDeductibleFrom(LocalDate date) {
        boolean runs = businessIncome != null
                && businessIncome.findStartDate().filter(date::isBefore).isEmpty()
                && businessIncome.findEndDate().filter(date::isAfter).isEmpty();
        return runs ? DeductibleFrom.BUSINESS_INCOME : DeductibleFrom.INVESTMENT_INCOME;
    }

    /**
     * Income and payments go through its cash-flow account (`CashAccount.cashFlowAccount`; normalization flags or adds
     * one). One shareholder loan per shareholder (`@KnownLoanShareholders`).
     */
    @UniqueIds
    @OneCashFlowAccount
    @Builder.Default
    List<@NotNull(groups = Elements.class) @Valid @OwnedByCorporation Account> accounts = List.of();

    /**
     * Corporate debts: lines of credit, portfolio lines of credit (PLOCs), HELOCs, mortgages, and loans. Closing
     * balances reduce corporate net assets; deductible interest reduces business or investment income (ITA s.
     * 20(1)(c)(i)).
     */
    @UniqueIds
    @Builder.Default
    List<@Valid CorporateDebt> debts = List.of();

    /**
     * Real estate owned by the corporation (RENTAL and LAND only; HOME and COTTAGE are refused under ITA s. 15(1)).
     * Rents and CCA feed specified investment business income (s. 125(7), 129(4)); gains on disposition feed AII and
     * CDA (s. 89(1)(a)).
     */
    @UniqueIds
    @Builder.Default
    List<@NotNull(groups = Elements.class) @Valid Property> properties = List.of();

    /**
     * At that year end it sells its investments and pays everything but the tax it still owes to its shareholders
     * (persons, trusts and corporations), class by class: a class with a redemption value that value first, the rest
     * by shares alike; each class's paid-up capital back, the rest a dividend on it (s. 84(2)), each holder's by its
     * shares of the class (capital dividends from the CDA first, then eligible up to GRIP, then non-eligible, which
     * recover its RDTOH, each kind shared by the holders' dividends). A date or an event (not a closing); empty: it
     * doesn't close.
     */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PlanDate closes;

    public Optional<PlanDate> findCloses() {
        return Optional.ofNullable(closes);
    }

    /**
     * Wound up into its parent corporation in kind on its closing rather than paying out paid-up capital and dividends
     * before the winding-up: no dividend (s. 88(1)(d.1)), so no dividend refund; its ERDTOH, NERDTOH, CDA, GRIP and
     * losses transfer to the parent (s. 87(2)(aa), (z.1), s. 88(1)(e.2), (1.1), (1.2)). Only when closes is set and a
     * single parent corporation in the plan holds all its shares.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    boolean distributedOnWindingUp;

    /**
     * Safe income on hand (ITA s. 55(2.1)(c)) at the plan's start, from the year before (below nil where losses took it
     * there). When set, the corporate tax calculator keeps the account each year, the plan carrying its closing to the
     * next, and applies s. 55(2) to the taxable dividends this corporation pays the plan's other corporations: the part
     * of one past the holder's part of the account is a capital gain. Empty: safe income is not enforced.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "55(2.1)(c)", name = "Safe income")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money openingSafeIncome;

    public Optional<Money> findOpeningSafeIncome() {
        return Optional.ofNullable(openingSafeIncome);
    }

    /**
     * The household's people holding its growth shares exchange them for preferred shares redeemable for their value
     * then (s. 86: cost base and paid-up capital carry over); new common shares take the growth after.
     */
    @Valid
    @Getter(AccessLevel.NONE)
    @Nullable
    Freeze freeze;

    /**
     * Entered where one of the main purposes was to benefit the spouse or child (the rule's test, a question of fact).
     * s. 74.4.
     */
    @Builder.Default
    List<@Valid Transfer> transfers = List.of();

    /** s. 248(1) "small business corporation"; exempts the transfers (s. 74.4(2)(c)). */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "248(1) \"small business corporation\"",
            name = "Small business corporation")
    boolean smallBusinessCorporation;

    /**
     * Its investing is itself a business, one whose principal purpose is to derive income from property (s. 125(7)
     * "specified investment business"; s. 248(1) "business", "an undertaking of any kind whatever"), a question of fact:
     * for TOSI it carries on a business every year until it closes, with business income or without ("related business"
     * (a)(ii), (c)). Its income stays investment income. False: without business income it only invests.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "125(7) \"specified investment business\"",
            name = "Specified investment business")
    boolean specifiedInvestmentBusiness;

    /**
     * The facts of s. 120.4(1) "excluded shares" (a) the plan can't see; given, its shareholders' excluded shares are
     * worked out from them and their votes and value, in place of their tosiExcluded. Empty: the flags stand.
     */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    ExcludedSharesFacts excludedSharesFacts;

    public Optional<ExcludedSharesFacts> findExcludedSharesFacts() {
        return Optional.ofNullable(excludedSharesFacts);
    }

    /** s. 120.4(1) "excluded shares" (a), for its last taxation year ended. */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class ExcludedSharesFacts {

        /** 90% or more of its business income was from the provision of services ((a)(i)). */
        boolean servicesIncome;

        /** s. 248(1) "professional corporation" ((a)(ii)). */
        boolean professionalCorporation;
    }

    /**
     * Quarterly in the years it may (Income Tax Regulations s. 108(1.12): average monthly withholding under the
     * threshold in either of the two years before). The regulation also asks for every remittance and return on time
     * over the last 12 months, which this states. One the second year before makes an accelerated remitter (s.
     * 108(1.1)) stays one unless it also elects (precedingYearElection).
     */
    boolean quarterlyRemitter;

    /**
     * It elects, and has advised the Minister, to remit by the calendar year before's average monthly withholding where
     * the second year before's would make it an accelerated remitter and the year before's is lower (Income Tax
     * Regulations s. 108(1.11)): under $25,000 by s. 108(1), so quarterly too where s. 108(1.12) allows and it opts in;
     * under $100,000 twice a month.
     */
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1.11)", name = "Election to remit less often")
    boolean precedingYearElection;

    /**
     * What it remitted for its payroll in the two calendar years before the plan's first, as CRA's statements of account
     * have them: the amounts it and each corporation associated with it were required to remit, and the months they
     * were for (Income Tax Regulations s. 108(1.2)), which set its remitter type in the plan's first two years (s.
     * 108(1.1), (1.11), (1.12)).
     */
    @NotNull
    @Valid
    @Builder.Default
    RemittedBefore remittedBefore = RemittedBefore.builder().build();

    /**
     * The remittances owing at the plan's start for pays before it, as its statement of account for current source
     * deductions has them (Form PD7A, Account summary: the remittance account balances' unpaid amounts), each on the day
     * it's due (Income Tax Regulations s. 108): remitted then, from its cash.
     */
    @Builder.Default
    List<@NotNull @Valid UnpaidRemittance> unpaidRemittances = List.of();

    /**
     * Last year's tax instalments still to pay at the plan's start, as its statement of account has them (one due
     * December 31, moved past a weekend and New Year's Day into January: Interpretation Act s. 26), each on the day
     * it's due: paid then, from its cash. The opening's taxOwing is last year's balance after all of them.
     */
    @Builder.Default
    List<@NotNull @Valid UnpaidInstalment> unpaidInstalments = List.of();

    /**
     * What its business earned and spent in its taxation year that includes the start, before the start, its books'
     * figures: its T2 is the whole year's (s. 249(1)), so that year's takes them, with no money moving (its opening
     * holds what they left). Empty: the plan's own business income and running costs accrued for those days
     * (BusinessAccruals.beforeStart). Its investment income before the start is its accounts' slipsBeforeStart, or
     * absent them their opening holdings' yields (AccountLedger.slipsBeforeStart). Ignored for a plan starting on that
     * year's first day.
     */
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    BeforeStart beforeStart;

    @Override
    public Optional<BeforeStart> findBeforeStart() {
        return Optional.ofNullable(beforeStart);
    }

    /**
     * Its payroll tax before the plan's first year, as its past returns and its statement of account have them: the
     * years it was subject to it, last year's total remuneration and what it owes at the start.
     */
    @NotNull
    @Valid
    @Builder.Default
    PayrollTaxBefore payrollTaxBefore = PayrollTaxBefore.builder().build();

    @NotNull
    @Builder.Default
    TopUp topUp = TopUp.DAILY;

    @Builder.Default
    List<@Valid RunningCost> runningCosts = List.of();

    /**
     * How its instalments are paid. Empty: as the corporate tax calculator chooses, quarterly where it qualifies as a
     * small-CCPC, else monthly. The rest of a year's tax is paid the next year on the balance-due day.
     */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    InstalmentFrequency instalments;

    @NotNull
    @Valid
    @Builder.Default
    FreezePayouts freezePayouts = FreezePayouts.Wasting.builder().build();

    /**
     * What its last return carries into its taxation year that includes the start, its first in the plan: given, it
     * had a taxation year before it (s. 157(1.2) reads it); left out, that year is its first. Its balance sheet in it
     * (Schedule 33's lines), else its taxable capital, is last year's; the projection moves its retained earnings and
     * its loans each year (docs/model/corporations.md).
     */
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Opening opening;
    /**
     * Its percentage of its associated group's business limit filed on Schedule 23 (column 5; s. 125(3)) for its last
     * taxation year, where that year ended in the plan's start calendar year before the start: the agreement for that
     * calendar year names it alongside any associate whose year ends in the plan, and its own second taxation year in
     * that calendar year (a closing or December 31 valuation) is capped at that allocation (s. 125(5)(a)). Required
     * Required where {@code opening} is given, ended in the plan's start calendar year, and {@code opening.associated}
     * is true; refused otherwise (including when {@code opening} is absent, its last taxation year ended in an earlier
     * calendar year, or {@code opening.associated} is false).
     */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    private static final Opening NO_OPENING = Opening.builder().build();

    /** The last return's figures; none given, every one nil (the plan's first year its first). */
    // Not the JSON property: the field is, so one not given stays left out (no preceding year).
    @JsonIgnore
    public Opening getOpening() {
        return opening == null ? NO_OPENING : opening;
    }

    public Optional<Opening> findOpening() {
        return Optional.ofNullable(opening);
    }

    public Optional<Freeze> findFreeze() {
        return Optional.ofNullable(freeze);
    }

    /** Each class's split equally among its shares issued (s. 89(1)). */
    @JsonIgnore
    public Money getPaidUpCapitalOf(PartyId holder) {
        Money capital = Money.ZERO;
        for (var shareholder : shareholders) {
            if (!shareholder.getHolderId().equals(holder)) {
                continue;
            }
            for (var holding : shareholder.getHoldings()) {
                BigDecimal issued = shareholders.stream()
                        .flatMap(h -> h.getHoldings().stream())
                        .filter(h -> h.getShareClassId().equals(holding.getShareClassId()))
                        .map(Holding::getShares)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                var shareClass = shareClasses.stream()
                        .filter(c -> c.getId().equals(holding.getShareClassId()))
                        .findFirst();
                if (issued.signum() > 0 && shareClass.isPresent()) {
                    capital = capital.plus(
                            shareClass.get().getPaidUpCapital().times(Ratio.of(holding.getShares(), issued)));
                }
            }
        }
        return capital;
    }

    /** The statute it's incorporated under: its province's (docs/model/corporations.md, Conventions). */
    public CorporationsStatute corporationsStatute() {
        return CorporationsStatute.of(getProvince());
    }

    /**
     * Its stated capital of all classes, each class's account: a dividend mustn't leave its assets short of it (its
     * corporations statute's solvency test).
     */
    @StatuteByJurisdiction(by = CorporationsStatute.class)
    public Money statedCapital() {
        return shareClasses.stream().map(ShareClass::statedCapitalAccount).collect(Money.summing());
    }

    /** Its classes' paid-up capital together (s. 89(1) "paid-up capital" (c)). */
    public Money paidUpCapital() {
        return shareClasses.stream().map(ShareClass::getPaidUpCapital).collect(Money.summing());
    }

    /**
     * Whether one of its classes with shares held has the right to the remaining property on dissolution, as its
     * wind-ups ask: the corporate tax calculator's rule ({@link WindUpYear#remainingPropertyHeld}), on its
     * classes as a wind-up takes them.
     */
    @StatuteByJurisdiction(by = CorporationsStatute.class)
    public boolean remainingPropertyHeld() {
        return WindUpYear.builder()
                .cash(Money.ZERO)
                .shareClasses(IssuedShares.windUpClasses(this))
                .build()
                .remainingPropertyHeld();
    }

    /** Each shareholder one share when none are entered. */
    public Map<PartyId, BigDecimal> votes() {
        var voting = shareClasses.stream()
                .filter(ShareClass::isVoting)
                .map(ShareClass::getId)
                .collect(toSet());
        boolean entered = shareholders.stream().anyMatch(h -> !h.getHoldings().isEmpty());
        var votes = new LinkedHashMap<PartyId, BigDecimal>();
        for (var shareholder : shareholders) {
            BigDecimal shares = entered
                    ? shareholder.getHoldings().stream()
                            .filter(h -> voting.contains(h.getShareClassId()))
                            .map(Holding::getShares)
                            .reduce(BigDecimal.ZERO, BigDecimal::add)
                    : BigDecimal.ONE;
            votes.merge(shareholder.getHolderId(), shares, BigDecimal::add);
        }
        return votes;
    }

    @JsonIgnore
    public Freeze getFreeze() {
        return findFreeze().orElseThrow(() -> new IllegalStateException("Corporation " + id + " has no freeze"));
    }

    /** A remittance owing at the plan's start: its amount (CPP, EI and income tax) and the day it's due. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class UnpaidRemittance {

        @NotNull
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1)", name = "Remittance of deductions")
        LocalDate dueDate;

        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1)", name = "Remittance of deductions")
        @NotNull
        @PositiveOrZero
        Money amount;
    }

    /** A tax instalment of last year owing at the plan's start: its amount and the day it's due. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class UnpaidInstalment {

        @NotNull
        LocalDate dueDate;

        @Statute(act = Act.INCOME_TAX_ACT, section = "157(1)", name = "Instalments")
        @NotNull
        @PositiveOrZero
        Money amount;
    }

    /** Its payroll tax before the plan's first year, from its past returns and its statement of account. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class PayrollTaxBefore {

        /**
         * The calendar years before the plan's first in which it was subject to the tax: those it paid remuneration
         * in the province in, owing tax or not (they decide the first year's instalment rate); last year among them
         * where it gives last year's remuneration. None given: not known, so the plan's convention
         * (docs/model/payroll.md); given an empty list, no years before.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        List<@NotNull Year> yearsSubjectToTax;

        /** Last year's return's total remuneration in the province, on which the first year's instalments may be. */
        @FormLineByJurisdiction(by = ProvincialPayrollTax.class, method = "tax", precision = Precision.CENTS)
        @StatuteByJurisdiction(by = ProvincialPayrollTax.class, method = "tax")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money remuneration;

        /**
         * What it owes at the start, as its statement of account has it: an instalment for last year due after the
         * start (December's) and last year's balance, each on the day it's due: paid then, from its cash.
         */
        @Builder.Default
        List<@NotNull @Valid PayrollTaxOwing> amountsOwing = List.of();

        public Optional<List<Year>> findYearsSubjectToTax() {
            return Optional.ofNullable(yearsSubjectToTax);
        }

        public Optional<Money> findRemuneration() {
            return Optional.ofNullable(remuneration);
        }
    }

    /** An amount of payroll tax owing at the plan's start and the day it's due. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class PayrollTaxOwing {

        @NotNull
        LocalDate dueDate;

        /**
         * Last year's return's balance (its line, the province's), or an instalment on account of last year's tax due
         * after the start, which no return line has (December's).
         */
        @FormLineByJurisdiction(by = ProvincialPayrollTax.class, method = "yearReturn", precision = Precision.CENTS)
        @StatuteByJurisdiction(by = ProvincialPayrollTax.class, method = "tax")
        @NotNull
        @PositiveOrZero
        Money amount;
    }

    /** The two calendar years before the plan's first; a year left empty had none known, so a regular remitter's. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class RemittedBefore {

        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        PastYear secondYearBefore;

        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        PastYear firstYearBefore;

        public Optional<PastYear> findSecondYearBefore() {
            return Optional.ofNullable(secondYearBefore);
        }

        public Optional<PastYear> findFirstYearBefore() {
            return Optional.ofNullable(firstYearBefore);
        }

        /** The years it gives, by calendar year, for a plan starting in {@code start}. */
        public Map<Year, PastYear> byYear(Year start) {
            var byYear = new LinkedHashMap<Year, PastYear>();
            findSecondYearBefore().ifPresent(past -> byYear.put(start.minusYears(2), past));
            findFirstYearBefore().ifPresent(past -> byYear.put(start.minusYears(1), past));
            return byYear;
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Transfer {
        @NotNull
        @NotBlank
        @PlanReference(value = PlanReference.Kind.TAXPAYER, message = "must be a person id")
        PersonId transferorId;

        @NotNull
        LocalDate date;

        @NotNull
        @PositiveOrZero
        @Given
        Money value;

        /**
         * The consideration received for the property other than excluded consideration (s. 74.4(1): debt, shares, or
         * a right to either), such as cash, at its fair market value at the transfer: it reduces the outstanding amount
         * (s. 74.4(3)(a)(i)).
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "74.4(3)(a)(i)",
                name = "Consideration other than excluded consideration")
        Money otherConsideration = Money.ZERO;

        /** Taxable dividends on them reduce the deemed interest (s. 74.4(2)(f)). */
        @NotNull
        @NotBlank
        ShareClassId shareClassId;

        @NotNull
        @Positive
        BigDecimal shares;
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Freeze {
        /** The first January 1 on or after its date or event. */
        @NotNull
        @Valid
        PlanDate freezes;

        /**
         * An appraisal. Empty: what they'd get at the end of the year before if the corporation wound up then, which a
         * freeze in the plan's first year can't use.
         */
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Given
        Money value;

        /** Empty: each dependant, a nominal subscription (PlanNormalizer); with no dependants it can't be. */
        @Builder.Default
        List<@Valid @NotNull NewShares> shareholders = List.of();

        /**
         * The freezors' frozen shares carry no vote (ITA s. 256(1.1)(b)), as a preferred class's nonVoting: they count
         * for no one's votes; their value still counts. Left out: they vote, as a freezor's fixed shares usually do.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.1)", name = "Specified class")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        boolean nonVoting;

        /**
         * The frozen shares' terms or conditions as s. 256(1.1) reads them, as a preferred class's but for their issue
         * date: the freeze's day, when s. 86 issues them. Left out: they aren't a specified class's.
         */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        FrozenClassTerms specifiedClassTerms;

        /**
         * The freezors' frozen shares as a preferred class worth its redemption value, with the freeze's terms, issued
         * on the freeze's day.
         */
        public ShareClass.Preferred frozenClass(ShareClassId id, Money redemptionValue) {
            var terms = specifiedClassTerms;
            return ShareClass.Preferred.builder()
                    .id(id)
                    .redemptionValue(redemptionValue)
                    .nonVoting(nonVoting)
                    .specifiedClassTerms(
                            terms == null ? null : terms.issuedOn(getYear().atDay(1)))
                    .build();
        }

        public Optional<FrozenClassTerms> findSpecifiedClassTerms() {
            return Optional.ofNullable(specifiedClassTerms);
        }

        public static NewShares nominalSubscription(PartyId holderId) {
            return NewShares.builder()
                    .holderId(holderId)
                    .shares(BigDecimal.valueOf(100))
                    .adjustedCostBase(Money.of(100))
                    .build();
        }

        public Optional<Money> findValue() {
            return Optional.ofNullable(value);
        }

        @JsonIgnore
        public Year getYear() {
            return effectiveYear(freezes.getDate());
        }

        public static Year effectiveYear(LocalDate day) {
            return Year.from(day.minusDays(1)).plusYears(1);
        }

        @Value
        @With
        @Builder(toBuilder = true)
        @Jacksonized
        public static class NewShares {
            /** A person, a dependant or a trust in the plan. */
            @NotNull
            PartyId holderId;

            @NotNull
            @Positive
            BigDecimal shares;

            @NotNull
            @PositiveOrZero
            @Builder.Default
            @Statute(act = Act.INCOME_TAX_ACT, section = "54 \"adjusted cost base\"", name = "Adjusted cost base")
            Money adjustedCostBase = Money.ZERO;

            /** As a holding's: of these shares held at the holder's death, how many are elected out (s. 70(6.2)). */
            @Statute(act = Act.INCOME_TAX_ACT, section = "70(6.2)", name = "Election")
            @PositiveOrZero
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            BigDecimal sharesElectedOutOfSpousalRollover;

            public Optional<BigDecimal> findSharesElectedOutOfSpousalRollover() {
                return Optional.ofNullable(sharesElectedOutOfSpousalRollover);
            }
        }
    }

    @Getter
    @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
    @EqualsAndHashCode
    @ToString
    @SuperBuilder(toBuilder = true)
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    @JsonSubTypes({
        @JsonSubTypes.Type(value = FreezePayouts.Wasting.class, name = "WASTING"),
        @JsonSubTypes.Type(value = FreezePayouts.Classic.class, name = "CLASSIC")
    })
    public abstract static class FreezePayouts {

        @JsonIgnore
        public abstract FreezePayouts.Type getType();

        public abstract FreezePayoutsBuilder<?, ?> toBuilder();

        /** Empty: whatever they're paid (a wasting freeze without a limit or shares kept). */
        public abstract Optional<Money> findRoom(Money part, Money redeemed, Year year, Market market);

        public abstract boolean redeemsShares();

        public abstract boolean mixed();

        public Optional<Rate> findDividendRate() {
            return Optional.empty();
        }

        public enum Type {
            WASTING,
            CLASSIC
        }

        /**
         * Payments redeem the freezors' preferred shares (a deemed dividend, s. 84(3), of the type its funding-order
         * entries give); within a limit a year and above shares kept, the rest are dividends on them.
         */
        @EqualsAndHashCode(callSuper = true)
        @ToString(callSuper = true)
        @SuperBuilder(toBuilder = true)
        @Jacksonized
        public static class Wasting extends FreezePayouts {

            /** In startDate dollars (grown by `growth`). Empty: no limit. */
            @PositiveOrZero
            @Getter(AccessLevel.NONE)
            @JsonProperty
            @Nullable
            @Given
            Money redeemUpTo;

            @NotNull
            @Valid
            @Builder.Default
            Growth growth = Growth.inflation();

            /** E.g. to keep their votes; fixed as the frozen value is. Empty: none kept. */
            @PositiveOrZero
            @Getter(AccessLevel.NONE)
            @JsonProperty
            @Nullable
            @Given
            Money keepFrozen;

            @Override
            public boolean redeemsShares() {
                return true;
            }

            @Override
            public boolean mixed() {
                return redeemUpTo != null || keepFrozen != null;
            }

            public Optional<Money> findRedeemUpTo() {
                return Optional.ofNullable(redeemUpTo);
            }

            @Override
            public FreezePayouts.Type getType() {
                return FreezePayouts.Type.WASTING;
            }

            public Optional<Money> findKeepFrozen() {
                return Optional.ofNullable(keepFrozen);
            }

            @Override
            public Optional<Money> findRoom(Money part, Money redeemed, Year year, Market market) {
                if (redeemUpTo == null && keepFrozen == null) {
                    return Optional.empty();
                }
                Money left = part.minus(redeemed)
                        .minus(findKeepFrozen().orElse(Money.ZERO))
                        .atLeastZero();
                return Optional.of(findRedeemUpTo()
                        .map(limit -> growth.grow(limit, year, market).min(left))
                        .orElse(left));
            }
        }

        @EqualsAndHashCode(callSuper = true)
        @ToString(callSuper = true)
        @SuperBuilder(toBuilder = true)
        @Jacksonized
        public static class Classic extends FreezePayouts {

            /**
             * The most the household's dividends from the corporation pay a freezor in a year, this rate of their
             * frozen value (a dead freezor's heirs': the surviving freezors share it). Empty: no limit.
             */
            @DecimalMin("0")
            @DecimalMax("1")
            @Getter(AccessLevel.NONE)
            @JsonProperty
            @Nullable
            @Given
            Rate dividendRate;

            @Override
            public Optional<Rate> findDividendRate() {
                return Optional.ofNullable(dividendRate);
            }

            @Override
            public FreezePayouts.Type getType() {
                return FreezePayouts.Type.CLASSIC;
            }

            @Override
            public boolean redeemsShares() {
                return false;
            }

            @Override
            public boolean mixed() {
                return false;
            }

            @Override
            public Optional<Money> findRoom(Money part, Money redeemed, Year year, Market market) {
                return Optional.of(Money.ZERO);
            }
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Shareholder {
        @NotNull
        @NotBlank
        PartyId holderId;

        /**
         * Their dividends are free of TOSI (excluded business), and so are their spouse's from the year they turn 65.
         */
        boolean activeInBusiness;

        /** Excluded shares or reasonable return, as confirmed by an accountant. */
        boolean tosiExcluded;

        @Builder.Default
        List<@NotNull(groups = Elements.class) @Valid Holding> holdings = List.of();

        /**
         * A corporation's: the investments this corporation owned when the holder last acquired control of it, owned
         * since without interruption, which its winding-up into the holder under s. 88(1), distributing them, bumps
         * the holder's cost of (s. 88(1)(c), (d)). Empty: none so owned.
         */
        @Valid
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        LastAcquiredControl lastAcquiredControl;

        public Optional<LastAcquiredControl> findLastAcquiredControl() {
            return Optional.ofNullable(lastAcquiredControl);
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Holding {
        @NotNull
        @NotBlank
        ShareClassId shareClassId;

        @NotNull
        @Positive
        BigDecimal shares;
        /** Their adjusted cost base: what's taxed at death is their value over it. */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(
                form = Form.T1_SCHEDULE_3,
                line = "Part 3 column 3",
                name = "Adjusted cost base",
                precision = Precision.CENTS)
        Money adjustedCostBase = Money.ZERO;
        /**
         * The day the holder acquired them (the latest, acquired on several), for s. 112(3.01)(b): the dividends
         * received on them, before the plan or in it, are left out of s. 112(3) only on shares owned throughout the 365
         * days before their disposition. On or before the start date (OwnedSinceBeforeStart). Empty: not established,
         * so they count from the start date. A holding passed on in the plan (a death, a rollout) is acquired then.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "112(3.01)",
                name = "Loss on share that is capital property — excluded dividends")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate ownedSince;
        /**
         * A corporation's: the taxable dividends deductible under s. 112 and the capital dividends it received on them
         * before the plan. Its loss on them is less these (s. 112(3)(b)), but those s. 112(3.01) leaves out: the engine
         * leaves them all out where, as the plan has the holders at its start, it held 5% or less of each class with
         * those it doesn't deal with at arm's length, and it owned them throughout the 365 days before they're given
         * up (from ownedSince).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money dividendsReceivedBefore = Money.ZERO;
        /**
         * A person's: the capital dividends (s. 83(2) elected, not deemed taxable by s. 83(2.1)) they received on them
         * before the plan. Their loss on them is less the lesser of these and the loss less
         * taxableDividendsReceivedBefore (s. 112(3)(a)), but those s. 112(3.01) leaves out: the engine leaves them all
         * out where, as the plan has the holders at its start, they held 5% or less of each class with those they don't
         * deal with at arm's length, and they owned them throughout the 365 days before they're given up (from
         * ownedSince).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money capitalDividendsReceivedBefore = Money.ZERO;
        /** A person's: every taxable dividend they received on them before the plan (s. 112(3)(a)(ii)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money taxableDividendsReceivedBefore = Money.ZERO;
        /**
         * Under dual wills a private company's shares go under the secondary will (not probated); PRIMARY_WILL puts
         * their value in the probated estate.
         */
        @NotNull
        @Builder.Default
        PassesBy passesBy = PassesBy.SECONDARY_WILL;

        /**
         * Of the holder's shares of the class at their death, how many the legal representative elects, on the final
         * return, to have deemed sold at their value (s. 70(5)) instead of rolled to the spouse at cost (s. 70(6)): each
         * share a property (s. 248(1)), their cost the class's average (s. 47(1)). A holder's holdings of one class are
         * one pool, their numbers added; where a freeze in effect at the death exchanged them, of the frozen shares. At
         * most what's held at the death is filed (a wasting freeze's redemptions leave fewer). Empty: none.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "70(6.2)", name = "Election")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        BigDecimal sharesElectedOutOfSpousalRollover;

        public Optional<LocalDate> findOwnedSince() {
            return Optional.ofNullable(ownedSince);
        }

        public Optional<BigDecimal> findSharesElectedOutOfSpousalRollover() {
            return Optional.ofNullable(sharesElectedOutOfSpousalRollover);
        }
    }

    @Getter
    @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
    @EqualsAndHashCode
    @ToString
    @SuperBuilder(toBuilder = true)
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    @JsonSubTypes({
        @JsonSubTypes.Type(value = ShareClass.Common.class, name = "COMMON"),
        @JsonSubTypes.Type(value = ShareClass.Discretionary.class, name = "DISCRETIONARY"),
        @JsonSubTypes.Type(value = ShareClass.Preferred.class, name = "PREFERRED")
    })
    public abstract static class ShareClass implements Identifiable<ShareClassId> {
        @NotNull
        @NotBlank
        ShareClassId id;

        @Nullable
        String name;
        /** T2 Schedule 50; returned tax-free on a redemption or wind-up (s. 84(2), 84(3)). */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "89(1) \"paid-up capital\"", name = "Paid-up capital")
        Money paidUpCapital = Money.ZERO;

        /**
         * Its stated capital account, the corporations statute's for each class, from the balance sheet: what its
         * dividends' and purchases' solvency tests read, which a grind of the paid-up capital before the plan (s.
         * 84.1(1)(a), 85(2.1)) leaves above it. Empty: its paid-up capital.
         */
        @StatuteByJurisdiction(by = CorporationsStatute.class)
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money statedCapital;

        /**
         * Its shares carry the right to receive the remaining property on dissolution (its articles'; one class at
         * least has it, the corporations statute): a wind-up pays each redemption value first and the rest to the
         * classes that do. Given on any class, the classes given it have it; left out on every class, a sole class
         * with shares held, else those without a redemption value.
         */
        @StatuteByJurisdiction(by = CorporationsStatute.class)
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Boolean remainingProperty;

        @JsonIgnore
        public abstract ShareClass.Type getType();

        /**
         * Control and connection, ITA s. 186(2), (4): a common class's shares vote, a discretionary class's don't, a
         * preferred class's unless it's non-voting.
         */
        @JsonIgnore
        public abstract boolean isVoting();

        public abstract ShareClassBuilder<?, ?> toBuilder();

        public Optional<Money> findFixedValue() {
            return Optional.empty();
        }

        public Optional<Boolean> findRemainingProperty() {
            return Optional.ofNullable(remainingProperty);
        }

        /** Its stated capital account where given apart from its paid-up capital. */
        public Optional<Money> findStatedCapital() {
            return Optional.ofNullable(statedCapital);
        }

        /** Its stated capital account: given, else its paid-up capital. */
        @StatuteByJurisdiction(by = CorporationsStatute.class)
        public Money statedCapitalAccount() {
            return statedCapital != null ? statedCapital : paidUpCapital;
        }

        /** Only a preferred class's terms can be a specified class's (s. 256(1.1)(b), (c): non-voting, a fixed dividend). */
        public boolean isSpecifiedClass(Function<LocalDate, Rate> prescribedRateOn) {
            return false;
        }

        public enum Type {
            COMMON,
            DISCRETIONARY,
            PREFERRED
        }

        @EqualsAndHashCode(callSuper = true)
        @ToString(callSuper = true)
        @SuperBuilder(toBuilder = true)
        @Jacksonized
        public static class Common extends ShareClass {

            @Override
            public ShareClass.Type getType() {
                return ShareClass.Type.COMMON;
            }

            @Override
            public boolean isVoting() {
                return true;
            }
        }

        @EqualsAndHashCode(callSuper = true)
        @ToString(callSuper = true)
        @SuperBuilder(toBuilder = true)
        @Jacksonized
        public static class Discretionary extends ShareClass {

            @Override
            public ShareClass.Type getType() {
                return ShareClass.Type.DISCRETIONARY;
            }

            @Override
            public boolean isVoting() {
                return false;
            }
        }

        @EqualsAndHashCode(callSuper = true)
        @ToString(callSuper = true)
        @SuperBuilder(toBuilder = true)
        @Jacksonized
        public static class Preferred extends ShareClass {

            /**
             * Fixed at a freeze or a rollover; the rest of the corporation's value is the other classes'. Empty: they
             * share in the rest like the others.
             */
            @PositiveOrZero
            @Getter(AccessLevel.NONE)
            @JsonProperty
            @Nullable
            @Given
            Money redemptionValue;

            /**
             * Its shares carry no vote (ITA s. 256(1.1)(b)): they count for no one's votes, for control (s. 251(5),
             * 256(1.2)(c)), connection (s. 186(2), (4)(b)), affiliation (s. 251.1) and TOSI's excluded shares (s.
             * 120.4(1) (b)); their value still counts. Left out: they vote, as a freezor's fixed shares usually do.
             */
            @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.1)", name = "Specified class")
            @JsonProperty
            @Getter(AccessLevel.NONE)
            boolean nonVoting;

            /**
             * Its terms or conditions as s. 256(1.1) reads them, with nonVoting ((b)) and redemptionValue ((e)). Left
             * out: they aren't a specified class's.
             */
            @Valid
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            SpecifiedClassTerms specifiedClassTerms;

            @Override
            public ShareClass.Type getType() {
                return ShareClass.Type.PREFERRED;
            }

            @Override
            public boolean isVoting() {
                return !nonVoting;
            }

            @Override
            public Optional<Money> findFixedValue() {
                return Optional.ofNullable(redemptionValue);
            }

            public Optional<SpecifiedClassTerms> findSpecifiedClassTerms() {
                return Optional.ofNullable(specifiedClassTerms);
            }

            /**
             * A specified class (ITA s. 256(1.1)): not convertible or exchangeable (a), non-voting (b), a fixed dividend
             * (c) whose annual rate can't exceed the prescribed rate when the shares were issued (d), and a holder
             * entitled on a redemption to no more than the consideration's fair market value (e: the unpaid dividends
             * are paid as dividends, not in redemptionValue).
             */
            @Override
            public boolean isSpecifiedClass(Function<LocalDate, Rate> prescribedRateOn) {
                var redemption = redemptionValue;
                return nonVoting
                        && redemption != null
                        && findSpecifiedClassTerms()
                                .filter(t -> !t.isConvertibleOrExchangeable()
                                        && t.isFixedDividend()
                                        && t.getMaximumDividendRate()
                                                        .compareTo(prescribedRateOn.apply(t.getIssueDate()))
                                                <= 0
                                        && !redemption.isGreaterThan(t.getConsiderationFairMarketValue()))
                                .isPresent();
            }
        }
    }

    /** A freeze's frozen shares' terms as {@link SpecifiedClassTerms}, issued on the freeze's day (s. 86). */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class FrozenClassTerms {

        /** (a): the shares are convertible or exchangeable. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.1)", name = "Specified class")
        boolean convertibleOrExchangeable;

        /**
         * (c): each dividend is a fixed amount or a fixed percentage of the fair market value of the consideration for
         * which the shares were issued.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.1)", name = "Specified class")
        boolean fixedDividend;

        /**
         * (d): the most the annual rate of the dividend can be in any event, as a share of the consideration's fair
         * market value.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.1)", name = "Specified class")
        @NotNull
        @DecimalMin("0")
        Rate maximumDividendRate;

        /** (c) to (e): the fair market value of the consideration for which the shares were issued, all of them. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.1)", name = "Specified class")
        @NotNull
        @PositiveOrZero
        Money considerationFairMarketValue;

        SpecifiedClassTerms issuedOn(LocalDate day) {
            return SpecifiedClassTerms.builder()
                    .convertibleOrExchangeable(convertibleOrExchangeable)
                    .fixedDividend(fixedDividend)
                    .maximumDividendRate(maximumDividendRate)
                    .issueDate(day)
                    .considerationFairMarketValue(considerationFairMarketValue)
                    .build();
        }
    }

    /** A preferred class's terms or conditions, or an agreement in respect of its shares, as ITA s. 256(1.1) reads them. */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class SpecifiedClassTerms {

        /** (a): the shares are convertible or exchangeable. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.1)", name = "Specified class")
        boolean convertibleOrExchangeable;

        /**
         * (c): each dividend is a fixed amount or a fixed percentage of the fair market value of the consideration for
         * which the shares were issued.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.1)", name = "Specified class")
        boolean fixedDividend;

        /**
         * (d): the most the annual rate of the dividend can be in any event, as a share of the consideration's fair
         * market value.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.1)", name = "Specified class")
        @NotNull
        @DecimalMin("0")
        Rate maximumDividendRate;

        /** (d): when the shares were issued, whose prescribed rate caps the dividend's. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.1)", name = "Specified class")
        @NotNull
        LocalDate issueDate;

        /** (c) to (e): the fair market value of the consideration for which the shares were issued, all of them. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.1)", name = "Specified class")
        @NotNull
        @PositiveOrZero
        Money considerationFairMarketValue;
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @ValidPaymentDates
    public static class ClassDividend implements Named<ClassDividendId>, Scheduled {
        @NotNull
        @NotBlank
        ClassDividendId id;

        @Nullable
        String name;

        @NotNull
        @NotBlank
        ShareClassId shareClassId;
        /**
         * A FIXED amount's growth empty: none, the same nominal amount (CorporationNormalizer). A pool's is the year's,
         * spread over its payments.
         */
        @NotNull
        @Valid
        @AllowedAmountTypes({
            PlanAmount.Fixed.class,
            PlanAmount.CapitalDividendAccount.class,
            PlanAmount.GeneralRateIncomePool.class,
            PlanAmount.Erdtoh.class,
            PlanAmount.Nerdtoh.class
        })
        PlanAmount amount;

        @NotNull
        @Builder.Default
        DividendType type = DividendType.NON_ELIGIBLE;

        @NotNull
        @Builder.Default
        @DatedFrequency
        Frequency frequency = Frequency.YEARLY;
        /**
         * First payment; empty: January 1 of the start year.
         */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        PlanDate starts;
        /**
         * Last possible payment; empty: for the whole plan.
         */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        PlanDate ends;

        @Override
        public Optional<PlanDate> findStarts() {
            return Optional.ofNullable(starts);
        }

        @Override
        public Optional<PlanDate> findEnds() {
            return Optional.ofNullable(ends);
        }

        @JsonIgnore
        public LocalDate getEndDate() {
            return findEndDate().orElseThrow(() -> new IllegalStateException("A class dividend isn't normalized"));
        }
    }

    public Optional<InstalmentFrequency> findInstalments() {
        return Optional.ofNullable(instalments);
    }
}
