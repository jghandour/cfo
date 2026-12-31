package com.jagsits.financial.planning.household.projector;

import static java.util.Collections.*;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyResponse;
import com.jagsits.financial.common.MedicalExpenseKind;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.*;
import com.jagsits.financial.common.reference.TablesRead;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.benefit.child.ChildBenefits;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCredits;
import com.jagsits.financial.personal.benefit.oas.GisAmounts;
import com.jagsits.financial.personal.registered.RrspRequest;
import com.jagsits.financial.personal.tax.Instalments;
import com.jagsits.financial.personal.tax.PaymentsDeemed;
import com.jagsits.financial.personal.tax.T1Step6;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.ContributionRoom;
import com.jagsits.financial.planning.budget.Transfer;
import com.jagsits.financial.planning.common.Totals;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.GainSource;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.investment.AccountEarnings;
import com.jagsits.financial.planning.investment.Portfolio;
import com.jagsits.financial.planning.investment.PropertyTrades;
import com.jagsits.financial.planning.investment.SlipsBeforeStart;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Taxpayer;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.*;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The plan's flows are booked as applied (the cash-flow account when the plan names none). Corporate dividends are
 * typed by the payer's {@link DividendTyping}. A strategy's dividend names no account (it pays a bill, or a fill's net
 * is deposited apart).
 */
final class BookedFlows implements HouseholdFlow.Benefit.Books {

    private final Map<AccountId, Holders> holders = new HashMap<>();

    private final List<HouseholdFlow> flows = new ArrayList<>();

    private final TablesRead flowTables = new TablesRead();
    /**
     * How many flows changed each source's part of the year's taxable income (HouseholdIncome keeps each part as of
     * its count): an account's earnings, withdrawals and balance taxed at death; what people received (income, taxable
     * benefits, a gain taxed to one owner); the corporations' dividends.
     */
    private final Map<AccountId, Integer> accountChanges = new HashMap<>();

    private int receivedChanges;
    private int dividendChanges;
    private final AccountEarnings earnings = new AccountEarnings();
    /**
     * Withdrawals and balances taxed at death: what counts against a RRIF's minimum and a LIF's maximum.
     */
    private final Map<AccountId, Totals<TaxCharacter>> withdrawals = new HashMap<>();

    private final Map<AccountId, List<HouseholdFlow.Withdrawal>> withdrawalsByAccount = new HashMap<>();

    private final Totals<AccountId> withdrawn = Totals.byKey();
    private Money borrowed = Money.ZERO;
    private final Totals<PersonId> taxableWithdrawn = Totals.byKey();
    private final Totals<PersonId> tfsaDeposited = Totals.byKey();
    private final Totals<PersonId> tfsaWithdrawn = Totals.byKey();
    private final Totals<PersonMonth> tfsaWithdrawnByMonth = Totals.byKey();
    private final Totals<PersonId> fhsaDeposited = Totals.byKey();
    private final Totals<PersonId> fhsaTaxableWithdrawn = Totals.byKey();
    private final Totals<PersonId> fhsaQualifyingWithdrawn = Totals.byKey();
    private final Totals<PersonId> fhsaTransferredToRrsp = Totals.byKey();
    private final Totals<PersonId> rrspContributed = Totals.byKey();

    private final Totals<PersonMonth> rrspContributedByMonth = Totals.byKey();
    /**
     * Of those, pay remitted by an employer into a group RRSP its owner couldn't have stopped (s. 204.2(1.31)).
     */
    private final Totals<PersonMonth> rrspQualifyingByMonth = Totals.byKey();

    /** Of the contributions, those to a spousal RRSP (the annuitant not the contributor). */
    private final Totals<PersonMonth> rrspSpousalByMonth = Totals.byKey();
    /**
     * What each person received out of their RRSPs, RRIFs, LIRAs and LIFs, by month, as their income (s. 204.2(1.2) J).
     */
    private final Totals<PersonMonth> rrspReceivedByMonth = Totals.byKey();

    private final Map<PersonId, List<RrspRequest.Withdrawal>> rrspPlanWithdrawals = new HashMap<>();
    private final Map<PersonId, Set<Year>> llpQualifyingStudentYears = new HashMap<>();

    private final Totals<AccountId> taxedAtDeath = Totals.byKey();
    private final Map<AccountId, PersonId> paidToSpouse = new HashMap<>();
    private final Set<AccountId> designatedBenefits = new HashSet<>();
    private final Totals<AccountId> carryingCharges = Totals.byKey();
    private final Totals<PersonId> debtCarryingCharges = Totals.byKey();
    private final Totals<SpousalLoanId> loanCarryingCharges = Totals.byKey();
    private final Map<AccountId, Totals<HouseholdFlow.Reason>> outByReason = new HashMap<>();
    private final Totals<AccountId> taxFreeOut = Totals.byKey();
    private final Totals<AccountId> taxFreeIn = Totals.byKey();
    private final PropertyTrades properties;
    /** What the year's superficial losses added to its own holdings' cost within it, by holding, owner, and day. */
    private final Map<PropertyTrades.HeldByOwner, SortedMap<LocalDate, Money>> costAddedInYear = new LinkedHashMap<>();
    /** How many of its loss sales' 30-day periods had ended when it last took what they add to a cost. */
    private int lossesSettled;
    /** How many of last year's loss sales' 30-day periods had ended when it last took cross-year cost additions. */
    private int priorLossesSettled;

    private final TradeRecord trades;

    private final Year year;
    private final Totals<AccountId> deposited = Totals.byKey();

    private final Totals<HouseholdFlow.Reason> strategyDraws = Totals.byEnum(HouseholdFlow.Reason.class);
    private Money fundingDividends = Money.ZERO;
    private Money fundingCapitalReturned = Money.ZERO;
    /**
     * Withdrawals an account's own rules make, not a payment's or a fill's: a RRIF or LIF minimum, locked-in money paid
     * out (a small balance, a shortened life expectancy, non-residency), distributions paid out.
     */
    private static final Set<HouseholdFlow.Reason> REQUIRED = EnumSet.of(
            HouseholdFlow.Reason.RRIF_MINIMUM,
            HouseholdFlow.Reason.SMALL_BALANCE,
            HouseholdFlow.Reason.SHORTENED_LIFE_EXPECTANCY,
            HouseholdFlow.Reason.NON_RESIDENCY,
            HouseholdFlow.Reason.PAID_OUT);

    private Money requiredWithdrawals = Money.ZERO;
    private Money loanRepaymentsReceived = Money.ZERO;
    /**
     * Each person's tax balances by the day they're paid, net: the plan's last year settles in rounds, a later one
     * paying back what an earlier one refunded.
     */
    private final Totals<TaxDay> taxBalancesByDay = Totals.byKey();

    private Money deathBenefits = Money.ZERO;
    private final Map<AccountId, List<HouseholdFlow.DeathBenefit>> deathBenefitsInto = new HashMap<>();
    private final Totals<TaxCharacter> expenses = Totals.byEnum(TaxCharacter.class);
    /** Donations a person in the plan is named the donor of, by the day given. */
    private final Map<PersonId, Map<LocalDate, Money>> donorGifts = new HashMap<>();
    /** Donations naming no donor, the household's, by the day given. */
    private final Map<LocalDate, Money> unnamedGifts = new TreeMap<>();

    private final List<MedicalPayment> medicalPayments = new ArrayList<>();
    private final List<ChildCarePayment> childCarePayments = new ArrayList<>();

    @Builder
    record MedicalPayment(
            LocalDate date,
            AccountId fromAccountId,
            PersonId forPersonId,
            Money amount,
            MedicalExpenseKind kind,
            boolean careOrSupervision) {}

    @Builder
    record ChildCarePayment(LocalDate date, AccountId fromAccountId, PersonId dependantId, Money amount) {}

    private final Totals<TransferId> transfers = Totals.inOrder();
    private final List<HouseholdFlow.Income> incomes = new ArrayList<>();

    private Money probatePaid = Money.ZERO;
    private Money giftsByWillPaid = Money.ZERO;
    private final Totals<PersonId> withheld = Totals.byKey();
    private final Totals<PersonId> withheldBeforeStart = Totals.byKey();
    private final Totals<PersonId> toEstates = Totals.byKey();
    private final Totals<AccountId> toEstateFrom = Totals.byKey();
    private final Totals<AccountId> toTrustFrom = Totals.byKey();
    private final Totals<AccountId> loansRepaid = Totals.byKey();

    private final Totals<CorporationId> loansRepaidBy = Totals.byKey();
    private Money payrollDeductions = Money.ZERO;
    private Money payrollDeductionsBeforeStart = Money.ZERO;
    private final Totals<PersonId> instalments = Totals.byKey();
    /** The Canada workers benefit's advance payments received (ITA s. 122.72). */
    private final Totals<PersonId> workersBenefitAdvances = Totals.byKey();
    /** The instalments due so far, those before the start among them. */
    private final Totals<PersonId> instalmentsRequired = Totals.byKey();

    private final Totals<PersonId> instalmentsBeforeStart = Totals.byKey();
    private final Map<PersonId, GisAmounts> gis = new HashMap<>();
    private final Totals<PersonId> allowance = Totals.byKey();
    private final Totals<PersonId> provincialGisSupplements = Totals.byKey();
    /**
     * Gains taxed to one owner alone (a deceased joint owner's share taxed as sold, a co-owner's share given to the
     * settlor's trust), not shared with the account.
     */
    private final Totals<PersonId> ownersGains = Totals.byKey();

    private final Totals<AccountId> ownersGainsAtDeathByAccount = Totals.byKey();
    private final Totals<AccountId> ownersSalesByAccount = Totals.byKey();
    /** Capital gains on in-kind charitable donations of qualifying securities (ITA s. 38(a.1)). */
    private final Totals<AccountId> giftedGains = Totals.byKey();
    /** Of ownersGains, real estate's (Schedule 3 line 13800). */
    private final Totals<PersonId> ownersRealEstateGains = Totals.byKey();
    /** Net rental income or loss per owner (T1 line 12600, Form T776). */
    private final Totals<PersonId> ownersRentalIncome = Totals.byKey();

    private final Map<PersonId, ChildBenefits> childBenefits = new HashMap<>();
    private final Map<PersonId, SalesTaxCredits> salesTaxCredits = new HashMap<>();
    private Money taxBalances = Money.ZERO;
    /**
     * payer → recipient → corporate dividends, in the order recipients were first paid; a recipient whose dividends
     * come to nothing is dropped.
     */
    private final Map<CorporationId, Map<PersonId, Money>> dividends = new HashMap<>();

    private final Map<CorporationId, Map<PersonId, Money>> topUpDividends = new HashMap<>();

    private final Totals<CorporationId> dividendsPaid = Totals.byKey();
    private final Totals<PersonId> dividendsReceived = Totals.byKey();
    private final Totals<CorporationId> capitalReturnedPaid = Totals.byKey();
    private final Map<CorporationId, Map<PersonId, Money>> capitalReturnedByRecipient = new HashMap<>();
    private final List<HouseholdFlow.CorporateCapitalReturned> capitalReturned = new ArrayList<>();
    /** What trusts paid each person of their parts of the funding dividends, the day they received them. */
    private final Totals<PersonId> throughTrusts = Totals.byKey();

    private final Map<CorporationId, NavigableMap<LocalDate, Money>> dividendsByDate = new HashMap<>();
    private final Totals<IncomeId> receivedByIncome = Totals.byKey();
    private Money incomeReceived = Money.ZERO;
    private final List<HouseholdFlow.LoanRepayment> loanRepayments = new ArrayList<>();
    /** Each shareholder loan's repayments by day, SCHEDULED, drawn and called (s. 74.4(3)(b)). */
    private final Map<AccountId, NavigableMap<LocalDate, Money>> loanRepaidByDate = new HashMap<>();
    /** Each shareholder loan's credits by day: the corporation's expenses its shareholder paid (s. 74.4(3)(b)). */
    private final Map<AccountId, NavigableMap<LocalDate, Money>> loanLentByDate = new HashMap<>();

    private final YearIncome.Tally income = new YearIncome.Tally();

    @Builder(toBuilder = true)
    private record PersonMonth(PersonId person, Month month) {}

    @Builder(toBuilder = true)
    private record Holders(
            @Nullable PersonId taxableOwner,
            @Nullable ContributionRoom room,
            boolean reinvests,
            boolean qualifyingGroupPlan) {

        static final Holders NONE = Holders.builder().build();

        static Holders of(Account account) {
            return Holders.builder()
                    .taxableOwner(account.findTaxableOwner().orElse(null))
                    .room(account.findRoom().orElse(null))
                    .reinvests(account.reinvestsDistributions())
                    .qualifyingGroupPlan(account.takesQualifyingGroupPlanAmounts())
                    .build();
        }

        Optional<PersonId> findTaxableOwner() {
            return Optional.ofNullable(taxableOwner);
        }

        Optional<ContributionRoom> findRoom() {
            return Optional.ofNullable(room);
        }
    }

    BookedFlows(Collection<Account> accounts, TradeRecord trades, Year year) {
        this.trades = trades;
        this.year = year;
        accounts.forEach(account -> holders.put(account.getId(), Holders.of(account)));
        var held = new LinkedHashMap<AccountId, Set<PartyId>>();
        var untaxed = new HashSet<AccountId>();
        var shares = new LinkedHashMap<AccountId, Map<PartyId, Rate>>();
        accounts.forEach(account -> {
            held.put(account.getId(), Set.copyOf(account.holderShares().keySet()));
            if (!account.taxesGains()) {
                untaxed.add(account.getId());
            }
            if (account.holderShares().size() > 1) {
                shares.put(account.getId(), new LinkedHashMap<>(account.holderShares()));
            }
        });
        properties = new PropertyTrades(held, untaxed, shares);
        trades.publishHousehold(year, properties);
        priorLossesSettled = trades.householdLossesSettledBefore(year.minusYears(1), year.atDay(1));
    }

    void read(TablesUsed tables) {
        flowTables.add(tables);
    }

    List<TablesUsed> tables() {
        return new ArrayList<>(flowTables.read());
    }

    /**
     * The start year's payments before the projection's start: paid before it, so not flows and no money moving,
     * they're on the year's return as its slips have them, their income, what was deducted, and the tax withheld from
     * them (line 43700).
     */
    void paidBeforeStart(List<HouseholdFlow.Income> pays) {
        pays.forEach(pay -> {
            flowTables.add(pay.tables());
            income.add(pay);
            withheldBeforeStart.add(pay.earner(), pay.withheld());
            payrollDeductionsBeforeStart =
                    payrollDeductionsBeforeStart.plus(pay.deductions().total());
            receivedChanges++;
        });
    }

    /**
     * What an account earned in the start year before the projection's start, as the year's slips have it: booked as
     * its investment income is, so its holders' shares and attribution read it, but to the year's return alone (no
     * money moving: the account's opening holds it).
     */
    void slipsBeforeStart(AccountId account, SlipsBeforeStart slips) {
        slips.bookTo(account, earnings);
        changed(account);
    }

    void book(HouseholdFlow flow) {
        flows.add(flow);
        flowTables.add(flow.tables());
        income.add(flow);
        flow.findDepositedInto().ifPresent(to -> credited(to, flow.amount(), true, flow.date()));
        switch (flow) {
            case HouseholdFlow.InvestmentIncome i -> {
                earnings.earn(i.accountId(), i.character(), i.gross(), i.withheld(), i.amount());
                changed(i.accountId());
            }
            case HouseholdFlow.RealizedGain g ->
                g.findTaxedTo()
                        .ifPresentOrElse(
                                owner -> {
                                    ownersGains.add(owner, g.amount());
                                    (g.source() == GainSource.DEATH
                                                    ? ownersGainsAtDeathByAccount
                                                    : ownersSalesByAccount)
                                            .add(g.accountId(), g.amount());
                                    receivedChanges++;
                                },
                                () -> {
                                    earnings.realize(g.accountId(), g.amount(), g.bondsGain(), g.source());
                                    changed(g.accountId());
                                });
            case HouseholdFlow.GiftedSecuritiesGain g -> {
                giftedGains.add(g.accountId(), g.amount());
                changed(g.accountId());
            }
            case HouseholdFlow.Withdrawal w -> {
                withdrew(w.fromAccountId(), w.character(), w.amount(), w.date());
                withdrawalsByAccount
                        .computeIfAbsent(w.fromAccountId(), _ -> new ArrayList<>())
                        .add(w);
                if (w.character() != TaxCharacter.NON_TAXABLE) {
                    holdersOf(w.fromAccountId())
                            .findTaxableOwner()
                            .ifPresent(owner -> received(owner, w.date(), w.amount()));
                }
                changed(w.fromAccountId());
                outFor(w.fromAccountId()).add(w.reason(), w.amount());
                if (w.origin() == FlowOrigin.STRATEGY) {
                    strategyDraws.add(w.reason(), w.amount());
                }
                if (REQUIRED.contains(w.reason())) {
                    requiredWithdrawals = requiredWithdrawals.plus(w.amount());
                }
            }
            case HouseholdFlow.RealEstateGainAtDeath g -> {
                ownersGains.add(g.personId(), g.amount());
                ownersRealEstateGains.add(g.personId(), g.amount());
                receivedChanges++;
            }
            case HouseholdFlow.RealEstateSaleGain g -> {
                ownersGains.add(g.personId(), g.amount());
                ownersRealEstateGains.add(g.personId(), g.amount());
                receivedChanges++;
            }
            case HouseholdFlow.RealEstateRentalIncome r -> {
                ownersRentalIncome.add(r.personId(), r.amount());
                receivedChanges++;
            }
            case HouseholdFlow.TaxedAtDeath d -> {
                withdrew(d.fromAccountId(), d.character(), d.amount(), d.date());
                if (d.character() != TaxCharacter.FHSA_AT_DEATH) {
                    d.findSpouse()
                            .or(() -> holdersOf(d.fromAccountId()).findTaxableOwner())
                            .ifPresent(person -> received(person, d.date(), d.amount()));
                }
                taxedAtDeath.add(d.fromAccountId(), d.amount());
                d.findSpouse().ifPresent(spouse -> paidToSpouse.put(d.fromAccountId(), spouse));
                if (Boolean.TRUE.equals(d.designatedBenefit())) {
                    designatedBenefits.add(d.fromAccountId());
                }
                changed(d.fromAccountId());
            }
            case HouseholdFlow.ToEstate e -> {
                toEstates.add(e.personId(), e.amount());
                toEstateFrom.add(e.fromAccountId(), e.amount());
                changed(e.fromAccountId());
            }
            case HouseholdFlow.ToTrust t -> {
                toTrustFrom.add(t.fromAccountId(), t.amount());
                changed(t.fromAccountId());
            }
            case HouseholdFlow.TaxFreeTransfer t -> {
                taxFreeOut.add(t.fromAccountId(), t.amount());
                taxFreeIn.add(t.toAccountId(), t.amount());
                credited(t.toAccountId(), t.amount(), t.countsAsContribution(), t.date());
                outFor(t.fromAccountId()).add(t.reason(), t.amount());
                t.findTransferId().ifPresent(id -> transfers.add(id, t.amount()));
                holdersOf(t.fromAccountId())
                        .findRoom()
                        .filter(ContributionRoom::isFhsa)
                        .ifPresent(room -> {
                            if (t.fhsaQualifying()) {
                                fhsaQualifyingWithdrawn.add(room.personId(), t.amount());
                            } else if (holdersOf(t.toAccountId())
                                    .findRoom()
                                    .filter(ContributionRoom::isRrsp)
                                    .isPresent()) {
                                fhsaTransferredToRrsp.add(room.personId(), t.amount());
                            }
                        });
                var plan = t.rrspPlanWithdrawal();
                if (plan != null && t.amount().isPositive()) {
                    recordRrspPlanWithdrawal(plan, t.date(), t.amount());
                }
            }
            case HouseholdFlow.Deposit d -> {
                if (d.reason() == HouseholdFlow.Reason.LOAN_REPAYMENT) {
                    loanRepaymentsReceived = loanRepaymentsReceived.plus(d.amount());
                }
                if (d.loanAccountId() != null) {
                    repaidOn(d.loanAccountId(), d.date(), d.amount());
                }
            }
            case HouseholdFlow.Benefit b -> b.program().addTo(this, b.personId(), b.amount());
            case HouseholdFlow.Income i -> {
                incomes.add(i);
                // Pay for the owner's services, remitted by whoever pays them (s. 204.2(1.31)(b), (c)).
                if (i.character() == TaxCharacter.EMPLOYMENT
                        && holdersOf(i.toAccountId()).qualifyingGroupPlan()) {
                    rrspQualifyingByMonth.add(
                            PersonMonth.builder()
                                    .person(i.personId())
                                    .month(i.date().getMonth())
                                    .build(),
                            i.amount());
                }
                i.findIncomeId().ifPresent(id -> receivedByIncome.add(id, i.gross()));
                incomeReceived = incomeReceived.plus(i.gross());
                receivedChanges++;
                withheld.add(i.earner(), i.withheld());
                payrollDeductions = payrollDeductions.plus(i.deductions().total());
            }
            case HouseholdFlow.CorporateDividend d -> {
                dividendChanges++;
                if (d.origin() == FlowOrigin.STRATEGY) {
                    strategyDraws.add(d.reason(), d.amount());
                    if (d.reason() == HouseholdFlow.Reason.PAYMENT) {
                        fundingDividends = fundingDividends.plus(d.amount());
                    }
                }
                dividends
                        .computeIfAbsent(d.payerId(), _ -> new LinkedHashMap<>())
                        .merge(d.recipientId(), d.amount(), (a, b) -> a.plus(b).isZero() ? null : a.plus(b));
                if (d.reason() == HouseholdFlow.Reason.FILL) {
                    topUpDividends
                            .computeIfAbsent(d.payerId(), _ -> new LinkedHashMap<>())
                            .merge(
                                    d.recipientId(),
                                    d.amount(),
                                    (a, b) -> a.plus(b).isZero() ? null : a.plus(b));
                }
                dividendsPaid.add(d.payerId(), d.amount());
                dividendsReceived.add(d.recipientId(), d.amount());
                dividendsByDate
                        .computeIfAbsent(d.payerId(), _ -> new TreeMap<>())
                        .merge(d.date(), d.amount(), Money::plus);
            }
            case HouseholdFlow.CorporateCapitalReturned c -> {
                dividendChanges++;
                if (c.origin() == FlowOrigin.STRATEGY) {
                    strategyDraws.add(c.reason(), c.amount());
                    if (c.reason() == HouseholdFlow.Reason.PAYMENT) {
                        fundingCapitalReturned = fundingCapitalReturned.plus(c.amount());
                    }
                }
                capitalReturnedPaid.add(c.payerId(), c.amount());
                capitalReturnedByRecipient
                        .computeIfAbsent(c.payerId(), _ -> new LinkedHashMap<>())
                        .merge(c.recipientId(), c.amount(), Money::plus);
                capitalReturned.add(c);
            }
            case HouseholdFlow.Withholding w -> withheld.add(w.personId(), w.amount());
            case HouseholdFlow.TaxInstalment i -> instalments.add(i.personId(), i.amount());
            case HouseholdFlow.WorkersBenefitAdvance a -> workersBenefitAdvances.add(a.personId(), a.amount());
            case HouseholdFlow.TaxBalance b -> {
                taxBalances = taxBalances.plus(b.amount());
                taxBalancesByDay.add(
                        TaxDay.builder().personId(b.personId()).date(b.date()).build(), b.amount());
            }
            case HouseholdFlow.Transfer t -> transfers.add(t.transferId(), t.amount());
            case HouseholdFlow.DeathBenefit b -> {
                deathBenefits = deathBenefits.plus(b.amount());
                deathBenefitsInto
                        .computeIfAbsent(b.toAccountId(), _ -> new ArrayList<>())
                        .add(b);
            }
            case HouseholdFlow.RealEstateSaleProceeds _, HouseholdFlow.RealEstateRentalCash _ -> {}
            case HouseholdFlow.LoanRepayment r -> {
                loanRepayments.add(r);
                loansRepaid.add(r.loanAccountId(), r.amount());
                repaidOn(r.loanAccountId(), r.date(), r.amount());
                loanRepaymentsReceived = loanRepaymentsReceived.plus(r.amount());
                loansRepaidBy.add(r.payerId(), r.amount());
            }
            case HouseholdFlow.Probate p -> probatePaid = probatePaid.plus(p.amount());
            case HouseholdFlow.GiftByWill g -> giftsByWillPaid = giftsByWillPaid.plus(g.amount());
            case HouseholdFlow.Expense e -> {
                expenses.add(e.character(), e.amount());
                if (e.character() == TaxCharacter.MEDICAL_EXPENSE
                        && e.forPersonId() != null
                        && e.amount().isPositive()) {
                    medicalPayments.add(MedicalPayment.builder()
                            .date(e.date())
                            .fromAccountId(e.fromAccountId())
                            .forPersonId(e.forPersonId())
                            .amount(e.amount())
                            .kind(e.medicalKind() == null ? MedicalExpenseKind.OTHER : e.medicalKind())
                            .careOrSupervision(e.careOrSupervision())
                            .build());
                }
                if (e.character() == TaxCharacter.CHILD_CARE_EXPENSE
                        && e.forPersonId() != null
                        && e.amount().isPositive()) {
                    childCarePayments.add(ChildCarePayment.builder()
                            .date(e.date())
                            .fromAccountId(e.fromAccountId())
                            .dependantId(e.forPersonId())
                            .amount(e.amount())
                            .build());
                }
                if (e.character() == TaxCharacter.DONATION && e.donor() != null) {
                    donorGifts
                            .computeIfAbsent(e.donor(), _ -> new TreeMap<>())
                            .merge(e.date(), e.amount(), Money::plus);
                } else if (e.character() == TaxCharacter.DONATION) {
                    unnamedGifts.merge(e.date(), e.amount(), Money::plus);
                }
            }
            case HouseholdFlow.CarryingCharge c -> {
                carryingCharges.add(c.forAccountId(), c.amount());
                changed(c.forAccountId());
            }
            case HouseholdFlow.DebtPayment d -> {
                if (d.interestDeductible() && d.interestPaid().isPositive()) {
                    if (d.coOwnerId() == null) {
                        debtCarryingCharges.add(d.ownerId(), d.interestPaid());
                    } else {
                        Money half = d.interestPaid().dividedBy(2).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                        debtCarryingCharges.add(d.ownerId(), half);
                        debtCarryingCharges.add(d.coOwnerId(), d.interestPaid().minus(half));
                    }
                    receivedChanges++;
                }
            }
            case HouseholdFlow.DebtDraw d -> borrowed = borrowed.plus(d.amount());
            case HouseholdFlow.DynamicDebtEvent _ -> {}
            case HouseholdFlow.TaxableBenefit _ -> receivedChanges++;
            case HouseholdFlow.DeemedIncome _ -> receivedChanges++;
            case HouseholdFlow.TrustPays t -> throw new IllegalStateException("Only a day, never booked: " + t);
            case HouseholdFlow.RepaidToCorporation r -> {
                if (r.deductible()) {
                    receivedChanges++;
                }
            }
            case HouseholdFlow.PaidForCorporation p ->
                loanLentByDate
                        .computeIfAbsent(p.loanAccountId(), _ -> new TreeMap<>())
                        .merge(p.date(), p.amount(), Money::plus);
            case HouseholdFlow.SpousalLoanInterest s -> {
                if (s.amount().isPositive()) {
                    loanCarryingCharges.add(s.loanId(), s.amount());
                    changed(s.forAccountId());
                    receivedChanges++;
                }
            }
            case HouseholdFlow.SpousalLoanAdvance _,
                    HouseholdFlow.SpousalLoanRepayment _,
                    HouseholdFlow.BusinessExpense _,
                    HouseholdFlow.Premium _,
                    HouseholdFlow.SubscribedForShares _,
                    HouseholdFlow.BenefitSetOff _,
                    HouseholdFlow.TfsaExcessTax _,
                    HouseholdFlow.FhsaExcessTax _,
                    HouseholdFlow.RrspExcessTax _,
                    HouseholdFlow.RespExcessTax _,
                    HouseholdFlow.TrustDesignation _ -> {}
        }
    }

    private void changed(AccountId account) {
        accountChanges.merge(account, 1, Integer::sum);
    }

    int changes(AccountId account) {
        return accountChanges.getOrDefault(account, 0);
    }

    int receivedChanges() {
        return receivedChanges;
    }

    int dividendChanges() {
        return dividendChanges;
    }

    private Totals<HouseholdFlow.Reason> outFor(AccountId from) {
        return outByReason.computeIfAbsent(from, _ -> Totals.byEnum(HouseholdFlow.Reason.class));
    }

    private void received(PersonId person, LocalDate date, Money amount) {
        rrspReceivedByMonth.add(
                PersonMonth.builder().person(person).month(date.getMonth()).build(), amount);
    }

    private void withdrew(AccountId from, TaxCharacter character, Money amount, LocalDate date) {
        withdrawals
                .computeIfAbsent(from, _ -> Totals.byEnum(TaxCharacter.class))
                .add(character, amount);
        withdrawn.add(from, amount);
        var holders = holdersOf(from);
        holders.findTaxableOwner().ifPresent(owner -> taxableWithdrawn.add(owner, amount));
        holders.findRoom().ifPresent(room -> {
            switch (room) {
                case ContributionRoom.Tfsa tfsa -> {
                    tfsaWithdrawn.add(tfsa.personId(), amount);
                    tfsaWithdrawnByMonth.add(
                            PersonMonth.builder()
                                    .person(tfsa.personId())
                                    .month(date.getMonth())
                                    .build(),
                            amount);
                }
                case ContributionRoom.Fhsa fhsa -> {
                    if (character == TaxCharacter.FHSA_WITHDRAWAL) {
                        fhsaTaxableWithdrawn.add(fhsa.personId(), amount);
                    }
                }
                case ContributionRoom.Rrsp _ -> {
                    // An RRSP withdrawal gives no room back.
                }
            }
        });
    }

    private void credited(AccountId to, Money amount, boolean contribution, LocalDate date) {
        deposited.add(to, amount);
        // A spousal RRSP's attribution reads what was contributed to it this year.
        changed(to);
        var holders = holdersOf(to);
        if (!contribution) {
            return;
        }
        holders.findRoom().ifPresent(room -> {
            switch (room) {
                case ContributionRoom.Tfsa tfsa -> tfsaDeposited.add(tfsa.personId(), amount);
                case ContributionRoom.Fhsa fhsa -> fhsaDeposited.add(fhsa.personId(), amount);
                case ContributionRoom.Rrsp rrsp -> rrspContributed(holders, rrsp, amount, date);
            }
        });
    }

    /** A spousal RRSP's attribution reads what its contributor put in each month. */
    private void rrspContributed(Holders holders, ContributionRoom.Rrsp room, Money amount, LocalDate date) {
        rrspContributed.add(room.personId(), amount);
        var personMonth = PersonMonth.builder()
                .person(room.personId())
                .month(date.getMonth())
                .build();
        rrspContributedByMonth.add(personMonth, amount);
        if (holders.findTaxableOwner()
                .filter(owner -> !owner.equals(room.personId()))
                .isPresent()) {
            rrspSpousalByMonth.add(personMonth, amount);
        }
    }

    /** Superficial losses denied on an account, split between shares/units (line 13200) and bonds (line 15300). */
    @Builder(toBuilder = true)
    record SuperficialLoss(Money shares, Money bonds) {

        SuperficialLoss {
            requireNonNull(shares);
            requireNonNull(bonds);
        }

        boolean isZero() {
            return shares.isZero() && bonds.isZero();
        }
    }

    /**
     * Each owner's losses on {@code account} that the superficial loss rule denies (ITA s. 54 "superficial loss",
     * s. 40(2)(g)(i)), matched across the seller's and their spouse's accounts by the capital property calculator
     * ({@link PropertyTrades}): a holding that names no security is a property of its own account. What s. 112(3) takes
     * off a loss on a share for the dividends received on it is among them.
     */
    Map<PersonId, SuperficialLoss> superficialLosses(AccountId account) {
        var denied = deniedByProperty();
        var total = new LinkedHashMap<PersonId, Money>();
        denied.losses().forEach((owner, amount) -> {
            if (owner.account().equals(account) && !amount.isZero()) {
                owner.owner().findPerson().ifPresent(person -> total.merge(person, amount, Money::plus));
            }
        });
        var bonds = new LinkedHashMap<PersonId, Money>();
        denied.bondLosses().forEach((owner, amount) -> {
            if (owner.account().equals(account) && !amount.isZero()) {
                owner.owner().findPerson().ifPresent(person -> bonds.merge(person, amount, Money::plus));
            }
        });
        var byOwner = new LinkedHashMap<PersonId, SuperficialLoss>();
        var owners = new LinkedHashSet<>(total.keySet());
        owners.addAll(bonds.keySet());
        for (var person : owners) {
            Money bond = bonds.getOrDefault(person, Money.ZERO);
            Money share = total.getOrDefault(person, Money.ZERO).minus(bond);
            if (!share.isZero() || !bond.isZero()) {
                byOwner.put(
                        person,
                        SuperficialLoss.builder().shares(share).bonds(bond).build());
            }
        }
        return byOwner;
    }

    void tradedProperties(
            AccountId account,
            Portfolio portfolio,
            Map<PropertyTrades.Held, PropertyTrades.Position> before,
            LocalDate date,
            boolean taxesGains,
            Map<PropertyTrades.Held, Map<PersonId, Money>> ownersCostSold) {
        properties.traded(account, portfolio, before, date, taxesGains).forEach(this::changed);
        properties.ownersCostSold(date, ownersCostSold);
    }

    @Builder(toBuilder = true)
    record OwnersCosts(
            @SharedMutable("transient read-once parameter record") @Nullable
            Map<PropertyTrades.Held, Map<PersonId, Money>> before,

            @SharedMutable("transient read-once parameter record") @Nullable
            Map<PropertyTrades.Held, Map<PersonId, Money>> after) {}

    PropertyTrades.GiftedInKind giftedInKindProperties(
            AccountId account,
            Portfolio portfolio,
            Map<PropertyTrades.Held, PropertyTrades.Position> before,
            LocalDate date,
            Map<PersonId, Rate> holderShares,
            OwnersCosts ownersCosts) {
        var result = properties.giftedInKind(
                account,
                portfolio,
                before,
                date,
                holderShares,
                ownersCosts.before() == null && ownersCosts.after() == null
                        ? null
                        : PropertyTrades.OwnersCosts.builder()
                                .before(ownersCosts.before())
                                .after(ownersCosts.after())
                                .build());
        result.changed().forEach(this::changed);
        return result;
    }

    void realizedPropertiesInPlace(
            AccountId account,
            Portfolio portfolio,
            Map<PropertyTrades.Held, PropertyTrades.Position> before,
            LocalDate date) {
        properties.realizedInPlace(account, portfolio, before, date).forEach(this::changed);
    }

    void disposedPropertiesAtDeath(
            AccountId account,
            Portfolio portfolio,
            Map<PropertyTrades.Held, PropertyTrades.Position> before,
            LocalDate date,
            Map<PropertyTrades.Held, Map<PersonId, Money>> ownersCostSold) {
        properties.disposedAtDeath(account, portfolio, before, date, ownersCostSold);
    }

    /** A holder's part of an account passing at their death to {@code taker}, who acquires its holdings then. */
    void passesAtDeath(AccountId account, Portfolio portfolio, PersonId deceased, PartyId taker, LocalDate date) {
        properties.passesAtDeath(account, portfolio, deceased, taker, date).forEach(this::changed);
    }

    void ownerDisposedAtDeath(
            PersonId owner,
            Map<PropertyTrades.Held, Money> values,
            Map<PropertyTrades.Held, Money> costs,
            LocalDate date) {
        properties.ownerDisposedAtDeath(owner, values, costs, date);
    }

    void ownerSoldProperties(
            PersonId owner,
            Map<PropertyTrades.Held, Money> values,
            Map<PropertyTrades.Held, Money> costs,
            LocalDate date,
            Set<PersonId> holders) {
        properties.ownerSold(owner, values, costs, date, holders).forEach(this::changed);
    }

    void ownerTransferredPropertiesAtCost(
            PersonId owner,
            AccountId account,
            Portfolio portfolio,
            Map<PropertyTrades.Held, Money> values,
            Map<PropertyTrades.Held, Money> costs,
            LocalDate date) {
        properties
                .ownerTransferredAtCost(owner, account, portfolio, values, costs, date)
                .forEach(this::changed);
    }

    void reinvestedProperties(AccountId account, Portfolio portfolio, LocalDate date) {
        properties.reinvested(account, portfolio, date).forEach(this::changed);
    }

    boolean hasLosses() {
        return !properties.noLossesIn(year.atDay(1), year.atMonth(12).atEndOfMonth());
    }

    void openedProperties(AccountId account, Portfolio portfolio, LocalDate date) {
        properties.opened(account, portfolio, date);
    }

    PropertyTrades.Denied deniedByProperty() {
        return trades.householdDenied(year, properties);
    }

    /**
     * What this year's and last year's superficial losses add to the cost base of these accounts' holdings dated before
     * {@code day} and not yet taken (s. 53(1)(f): from the 30-day period's end), by holding and acquiring owner; taken,
     * so {@link #costAddedInYear} and {@code priorAdded} have them. Asks the calculator only once another loss's period
     * has ended.
     */
    Map<PropertyTrades.HeldByOwner, Money> takeCostAddedBefore(
            LocalDate day,
            Set<AccountId> own,
            Map<PropertyTrades.HeldByOwner, SortedMap<LocalDate, Money>> priorAdded) {
        var taken = new LinkedHashMap<PropertyTrades.HeldByOwner, Money>();
        int settled = properties.lossesSettledBefore(day, trades.superficialLossPeriodDays());
        if (settled != lossesSettled) {
            lossesSettled = settled;
            collectCostAddedBefore(deniedByProperty().toCostBaseByOwnerOn(), day, own, costAddedInYear, taken);
        }
        int priorSettled = trades.householdLossesSettledBefore(year.minusYears(1), day);
        if (priorSettled != priorLossesSettled) {
            priorLossesSettled = priorSettled;
            collectCostAddedBefore(
                    trades.householdPendingChange(year.minusYears(1)).toCostBaseByOwnerOn(),
                    day,
                    own,
                    priorAdded,
                    taken);
        }
        return taken;
    }

    private static void collectCostAddedBefore(
            Map<PropertyTrades.HeldByOwner, SortedMap<LocalDate, Money>> additions,
            LocalDate day,
            Set<AccountId> own,
            Map<PropertyTrades.HeldByOwner, SortedMap<LocalDate, Money>> recorded,
            Map<PropertyTrades.HeldByOwner, Money> taken) {
        additions.forEach((target, days) -> {
            if (!own.contains(target.held().account())) {
                return;
            }
            var added = recorded.computeIfAbsent(target, _ -> new TreeMap<>());
            days.headMap(day).forEach((on, amount) -> {
                Money more = amount.minus(added.getOrDefault(on, Money.ZERO));
                if (!more.isZero()) {
                    added.merge(on, more, Money::plus);
                    taken.merge(target, more, Money::plus);
                }
            });
        });
    }

    /** What {@link #takeCostAddedBefore} took within the year, by holding, owner, and day. */
    Map<PropertyTrades.HeldByOwner, SortedMap<LocalDate, Money>> costAddedInYear() {
        return costAddedInYear;
    }

    /** The year's Schedule 3 for each of the household, as the capital property calculator gives it. */
    List<CapitalPropertyResponse.Schedule3> schedule3() {
        return trades.householdSchedule3(year, properties);
    }

    void filedProperties() {
        trades.householdFiled(year, deniedByProperty());
    }

    private Holders holdersOf(AccountId account) {
        return holders.getOrDefault(account, Holders.NONE);
    }

    List<HouseholdFlow> flows() {
        return unmodifiableList(flows);
    }

    AccountEarnings earnings() {
        return earnings;
    }

    YearIncome income() {
        return income.total();
    }

    List<HouseholdFlow.Withdrawal> withdrawalsFrom(AccountId from) {
        return withdrawalsByAccount.getOrDefault(from, List.of());
    }

    TaxableAmounts withdrawals(AccountId from) {
        var sum = withdrawals.get(from);
        return sum == null ? TaxableAmounts.NONE : TaxableAmounts.of(sum);
    }

    Money withdrawn(AccountId from) {
        return withdrawn.get(from);
    }

    Money toEstate(AccountId from) {
        return toEstateFrom.get(from);
    }

    Money toTrust(AccountId from) {
        return toTrustFrom.get(from);
    }

    Money taxedAtDeath(AccountId from) {
        return taxedAtDeath.get(from);
    }

    Optional<PersonId> findPaidToSpouse(AccountId from) {
        return Optional.ofNullable(paidToSpouse.get(from));
    }

    /** Paid to the spouse as a RRIF's designated benefit, not an RRSP's refund of premiums. */
    boolean paidAsDesignatedBenefit(AccountId from) {
        return designatedBenefits.contains(from);
    }

    Money out(AccountId from, HouseholdFlow.Reason reason) {
        var byReason = outByReason.get(from);
        return byReason == null ? Money.ZERO : byReason.get(reason);
    }

    Money taxFreeOut(AccountId from) {
        return taxFreeOut.get(from);
    }

    Money taxFreeIn(AccountId to) {
        return taxFreeIn.get(to);
    }

    Money deposited(AccountId to) {
        return deposited.get(to);
    }

    Map<TransferId, Money> transfersById() {
        return transfers.asMap();
    }

    List<HouseholdFlow.Income> incomes() {
        return unmodifiableList(incomes);
    }

    Map<IncomeId, Money> receivedByIncome() {
        return receivedByIncome.asMap();
    }

    Money incomeReceived() {
        return incomeReceived;
    }

    /**
     * The loan repayments the funding order drew and the deaths called, in the order booked. A SCHEDULED loan's
     * repayments aren't among them: decided as the year opens, they come off what the corporation can repay at once
     * and reach the household as deposits (LOAN_REPAYMENT), so loansRepaidBy counts only what's drawn against the rest.
     */
    List<HouseholdFlow.LoanRepayment> loanRepayments() {
        return unmodifiableList(loanRepayments);
    }

    Money probatePaid() {
        return probatePaid;
    }

    Money giftsByWillPaid() {
        return giftsByWillPaid;
    }

    Money borrowed() {
        return borrowed;
    }

    Money transferred() {
        return transfers.total();
    }

    Money strategyDraws(HouseholdFlow.Reason reason) {
        return strategyDraws.get(reason);
    }

    Money fundingDividends() {
        return fundingDividends;
    }

    Money fundingCapitalReturned() {
        return fundingCapitalReturned;
    }

    Money capitalReturnedTotal(CorporationId corporationId) {
        return capitalReturnedPaid.get(corporationId);
    }

    /** What the corporation returned of the household's capital on the day and after. */
    Money capitalReturnedFrom(CorporationId corporationId, LocalDate from) {
        Money total = Money.ZERO;
        for (var c : capitalReturned) {
            if (c.payerId().equals(corporationId) && !c.date().isBefore(from)) {
                total = total.plus(c.amount());
            }
        }
        return total;
    }

    Money capitalReturnedTo(CorporationId corporationId, PersonId recipientId) {
        return capitalReturnedByRecipient.getOrDefault(corporationId, Map.of()).getOrDefault(recipientId, Money.ZERO);
    }

    Map<CorporationId, Map<PersonId, Money>> capitalReturnedByCorporation() {
        var copy = new LinkedHashMap<CorporationId, Map<PersonId, Money>>();
        capitalReturnedByRecipient.forEach((corp, byPerson) -> copy.put(corp, Map.copyOf(byPerson)));
        return unmodifiableMap(copy);
    }

    List<HouseholdFlow.CorporateCapitalReturned> capitalReturned() {
        return unmodifiableList(capitalReturned);
    }

    Money requiredWithdrawals() {
        return requiredWithdrawals;
    }

    Money loanRepaymentsReceived() {
        return loanRepaymentsReceived;
    }

    Money taxRefunds() {
        return taxBalancesByDay.asMap().values().stream()
                .filter(Money::isNegative)
                .map(Money::negate)
                .collect(Money.summing())
                .plus(workersBenefitAdvances.total());
    }

    @Builder(toBuilder = true)
    private record TaxDay(PersonId personId, LocalDate date) {
        TaxDay {
            requireNonNull(personId);
            requireNonNull(date);
        }
    }

    /** The death benefits paid into the account on or after the death, to a beneficiary other than the deceased. */
    Money deathBenefitsToOthers(AccountId to, PersonId deceased, LocalDate death) {
        return deathBenefitsInto.getOrDefault(to, List.of()).stream()
                .filter(b -> !b.date().isBefore(death) && !b.beneficiaryId().equals(deceased))
                .map(HouseholdFlow.DeathBenefit::amount)
                .collect(Money.summing());
    }

    Money deathBenefits() {
        return deathBenefits;
    }

    Money carryingCharges(AccountId account) {
        return carryingCharges.get(account);
    }

    Money debtCarryingCharges(PersonId person) {
        return debtCarryingCharges.get(person);
    }

    Money loanCarryingCharges(SpousalLoanId loanId) {
        return loanCarryingCharges.get(loanId);
    }

    Money medicalExpenses() {
        return expenses.get(TaxCharacter.MEDICAL_EXPENSE);
    }

    Money donations() {
        return expenses.get(TaxCharacter.DONATION);
    }

    Money childCareExpenses() {
        return expenses.get(TaxCharacter.CHILD_CARE_EXPENSE);
    }

    List<MedicalPayment> medicalPayments() {
        return unmodifiableList(medicalPayments);
    }

    List<ChildCarePayment> childCarePayments() {
        return unmodifiableList(childCarePayments);
    }

    /** Of them, those a person is named the donor of, by the day given. */
    Map<PersonId, Map<LocalDate, Money>> donorGifts() {
        return donorGifts;
    }

    /** Of them, those naming no donor, by the day given. */
    Map<LocalDate, Money> unnamedGifts() {
        return unnamedGifts;
    }

    ResidenceCosts residenceCosts() {
        return ResidenceCosts.builder()
                .rent(expenses.get(TaxCharacter.PRINCIPAL_RESIDENCE_RENT))
                .propertyTax(expenses.get(TaxCharacter.PRINCIPAL_RESIDENCE_PROPERTY_TAX))
                .build();
    }

    Money loanRepaid(AccountId loanAccountId) {
        return loansRepaid.get(loanAccountId);
    }

    /** What the loan was repaid on each day of the year, every repayment (a SCHEDULED one's too). */
    NavigableMap<LocalDate, Money> loanRepaidByDate(AccountId loanAccountId) {
        return Collections.unmodifiableNavigableMap(
                loanRepaidByDate.getOrDefault(loanAccountId, Collections.emptyNavigableMap()));
    }

    /**
     * What the shareholder lent the corporation on the loan on each day of the year: its expenses they paid, credited
     * to the loan (the ledger posts them at the year end).
     */
    NavigableMap<LocalDate, Money> loanLentByDate(AccountId loanAccountId) {
        return Collections.unmodifiableNavigableMap(
                loanLentByDate.getOrDefault(loanAccountId, Collections.emptyNavigableMap()));
    }

    /**
     * Every shareholder loan lent on or repaid in the year, or asked what its corporation couldn't repay
     * ({@code notRepaid}, the year's sources'), with each day's of the three (the next year's EarlierDraws).
     */
    Map<AccountId, EarlierDraws.LoanMoves> loanMoves(Map<AccountId, NavigableMap<LocalDate, Money>> notRepaid) {
        var moves = new HashMap<AccountId, EarlierDraws.LoanMoves>();
        var loans = new HashSet<>(loanLentByDate.keySet());
        loans.addAll(loanRepaidByDate.keySet());
        loans.addAll(notRepaid.keySet());
        for (var loan : loans) {
            moves.put(
                    loan,
                    EarlierDraws.LoanMoves.builder()
                            .lent(loanLentByDate(loan))
                            .repaid(loanRepaidByDate(loan))
                            .notRepaid(notRepaid.getOrDefault(loan, Collections.emptyNavigableMap()))
                            .build());
        }
        return moves;
    }

    private void repaidOn(AccountId loanAccountId, LocalDate date, Money amount) {
        loanRepaidByDate.computeIfAbsent(loanAccountId, _ -> new TreeMap<>()).merge(date, amount, Money::plus);
    }

    Money loansRepaidBy(CorporationId payer) {
        return loansRepaidBy.get(payer);
    }

    Money withheld(PersonId personId) {
        return withheld.get(personId);
    }

    /** What left the household's accounts at each death to an estate outside the plan (HouseholdFlow.ToEstate). */
    Map<PersonId, Money> toEstates() {
        return toEstates.asMap();
    }

    Money withheld() {
        return withheld.total();
    }

    Money withheldBeforeStart(PersonId personId) {
        return withheldBeforeStart.get(personId);
    }

    Money withheldBeforeStart() {
        return withheldBeforeStart.total();
    }

    /** The return refunds them with its balance (T1 lines 44800 and 45000). */
    Money payOverpayments(PersonId personId) {
        var income = income();
        return income.deducted(personId, TaxCharacter.CPP_OVERPAYMENT)
                .plus(income.deducted(personId, TaxCharacter.EI_OVERPAYMENT));
    }

    /**
     * The person's Step 6 on the year's total payable (line 41500 in it), from the tax deducted it claims, what was
     * overpaid and paid by instalments, and the payments the returns deem.
     */
    T1Step6 step6(PersonId personId, Money totalPayable, Money incomeTaxDeducted, PaymentsDeemed paymentsDeemed) {
        var income = income();
        return T1Step6.builder()
                .totalPayable(totalPayable)
                .incomeTaxDeducted(incomeTaxDeducted)
                .cppOverpayment(income.deducted(personId, TaxCharacter.CPP_OVERPAYMENT))
                .eiOverpayment(income.deducted(personId, TaxCharacter.EI_OVERPAYMENT))
                .workersBenefit(paymentsDeemed.workersBenefit())
                .medicalExpenseSupplement(paymentsDeemed.medicalExpenseSupplement())
                .instalmentsPaid(instalments(personId).plus(instalmentsBeforeStart(personId)))
                .provincialCredits(paymentsDeemed.provincialCredits())
                .build();
    }

    Money payOverpayments() {
        var income = income();
        return income.deductions().keySet().stream().map(this::payOverpayments).collect(Money.summing());
    }

    Money payrollDeductionsBeforeStart() {
        return payrollDeductionsBeforeStart;
    }

    Money payrollDeductions() {
        return payrollDeductions;
    }

    Money instalments(PersonId personId) {
        return instalments.get(personId);
    }

    Money instalments() {
        return instalments.total();
    }

    /**
     * The year's instalments due before the projection's start: paid before it, so not flows, they count against the
     * year's tax.
     */
    void paidBeforeStart(PersonId personId, Money amount) {
        instalmentsBeforeStart.add(personId, amount);
        instalmentsRequired.add(personId, amount);
    }

    /**
     * What an instalment day of {@code amount} leaves to pay when what's withheld counts toward it: the instalments due
     * by it less what's been withheld (remitted on account of the year's tax as it's withheld, s. 153(1)) and paid by
     * instalments by then.
     */
    Money instalmentDue(PersonId personId, Money amount) {
        instalmentsRequired.add(personId, amount);
        return Instalments.leftToPay(
                instalmentsRequired.get(personId),
                withheld(personId).plus(withheldBeforeStart(personId)),
                instalments(personId).plus(instalmentsBeforeStart(personId)));
    }

    Money instalmentsBeforeStart(PersonId personId) {
        return instalmentsBeforeStart.get(personId);
    }

    Money instalmentsBeforeStart() {
        return instalmentsBeforeStart.total();
    }

    Money taxBalances() {
        return taxBalances;
    }

    @Override
    public void addGis(PersonId id, GisAmounts amounts) {
        gis.merge(id, amounts, GisAmounts::plus);
    }

    @Override
    public void addAllowance(PersonId id, Money amount) {
        allowance.add(id, amount);
    }

    @Override
    public void addProvincialGisSupplement(PersonId id, Money amount) {
        provincialGisSupplements.add(id, amount);
    }

    @Override
    public void addChildBenefits(PersonId id, ChildBenefits amounts) {
        childBenefits.merge(id, amounts, ChildBenefits::plus);
    }

    @Override
    public void addSalesTaxCredits(PersonId id, SalesTaxCredits amounts) {
        salesTaxCredits.merge(id, amounts, SalesTaxCredits::plus);
    }

    GisAmounts gis(PersonId personId) {
        return gis.getOrDefault(personId, GisAmounts.NONE);
    }

    Money allowance(PersonId personId) {
        return allowance.get(personId);
    }

    Money provincialGisSupplement(PersonId personId) {
        return provincialGisSupplements.get(personId);
    }

    Money ownersGains(PersonId personId) {
        return ownersGains.get(personId);
    }

    Money ownersRealEstateGains(PersonId personId) {
        return ownersRealEstateGains.get(personId);
    }

    Money ownersRentalIncome(PersonId personId) {
        return ownersRentalIncome.get(personId);
    }

    Money ownersGainsAtDeath(AccountId account) {
        return ownersGainsAtDeathByAccount.get(account);
    }

    Money ownersSales(AccountId account) {
        return ownersSalesByAccount.get(account);
    }

    Money giftedGains(AccountId account) {
        return giftedGains.get(account);
    }

    ChildBenefits childBenefits(PersonId personId) {
        return childBenefits.getOrDefault(personId, ChildBenefits.NONE);
    }

    SalesTaxCredits salesTaxCredits(PersonId personId) {
        return salesTaxCredits.getOrDefault(personId, SalesTaxCredits.NONE);
    }

    Map<PersonId, Money> dividendsPaid(CorporationId payer) {
        return unmodifiableMap(dividends.getOrDefault(payer, Map.of()));
    }

    Map<PersonId, Money> topUpDividendsPaid(CorporationId payer) {
        return unmodifiableMap(topUpDividends.getOrDefault(payer, Map.of()));
    }

    Money dividendsPaidTotal(CorporationId payer) {
        return dividendsPaid.get(payer);
    }

    /**
     * What the corporation paid each person in dividends from {@code from} through {@code through}, into {@code all},
     * and of it its top-ups, into {@code topUps}, as {@link #dividendsPaid} and {@link #topUpDividendsPaid} add them
     * up: one whose dividends come to nothing dropped.
     */
    void dividendsPaidWithin(
            CorporationId payer,
            LocalDate from,
            LocalDate through,
            Map<PersonId, Money> all,
            Map<PersonId, Money> topUps) {
        for (var flow : flows) {
            if (flow instanceof HouseholdFlow.CorporateDividend d
                    && d.payerId().equals(payer)
                    && !d.date().isBefore(from)
                    && !d.date().isAfter(through)) {
                all.merge(d.recipientId(), d.amount(), (a, b) -> a.plus(b).isZero() ? null : a.plus(b));
                if (d.reason() == HouseholdFlow.Reason.FILL) {
                    topUps.merge(
                            d.recipientId(), d.amount(), (a, b) -> a.plus(b).isZero() ? null : a.plus(b));
                }
            }
        }
    }

    /** What the corporation paid the household in dividends on the day and after. */
    Money dividendsPaidFrom(CorporationId payer, LocalDate from) {
        var byDate = dividendsByDate.get(payer);
        return byDate == null
                ? Money.ZERO
                : Money.sum(byDate.tailMap(from, true).values());
    }

    Money dividendsReceived(PersonId recipient) {
        return dividendsReceived.get(recipient);
    }

    /** A trust paid the person this of its part of a funding dividend (TrustPayoutBook). */
    void receivedThroughTrust(PersonId recipient, Money amount) {
        dividendChanges++;
        throughTrusts.add(recipient, amount);
    }

    Money receivedThroughTrusts(PersonId recipient) {
        return throughTrusts.get(recipient);
    }

    Money taxableWithdrawn(PersonId owner) {
        return taxableWithdrawn.get(owner);
    }

    Money tfsaDeposited(PersonId owner) {
        return tfsaDeposited.get(owner);
    }

    Money fhsaDeposited(PersonId owner) {
        return fhsaDeposited.get(owner);
    }

    Money fhsaTaxableWithdrawn(PersonId owner) {
        return fhsaTaxableWithdrawn.get(owner);
    }

    Money fhsaQualifyingWithdrawn(PersonId owner) {
        return fhsaQualifyingWithdrawn.get(owner);
    }

    Money fhsaTransferredToRrsp(PersonId owner) {
        return fhsaTransferredToRrsp.get(owner);
    }

    Money tfsaWithdrawn(PersonId owner) {
        return tfsaWithdrawn.get(owner);
    }

    Money tfsaWithdrawn(PersonId owner, Month month) {
        return tfsaWithdrawnByMonth.get(
                PersonMonth.builder().person(owner).month(month).build());
    }

    Money rrspContributed(PersonId person) {
        return rrspContributed.get(person);
    }

    Money rrspContributed(PersonId person, Month month) {
        return rrspContributedByMonth.get(
                PersonMonth.builder().person(person).month(month).build());
    }

    Money rrspSpousal(PersonId person, Month month) {
        return rrspSpousalByMonth.get(
                PersonMonth.builder().person(person).month(month).build());
    }

    Money rrspQualifyingGroupPlan(PersonId person, Month month) {
        return rrspQualifyingByMonth.get(
                PersonMonth.builder().person(person).month(month).build());
    }

    Money rrspReceived(PersonId person, Month month) {
        return rrspReceivedByMonth.get(
                PersonMonth.builder().person(person).month(month).build());
    }

    List<RrspRequest.Withdrawal> rrspPlanWithdrawals(PersonId person) {
        return rrspPlanWithdrawals.getOrDefault(person, List.of());
    }

    Set<Year> llpQualifyingStudentYears(PersonId person) {
        return llpQualifyingStudentYears.getOrDefault(person, Set.of());
    }

    private void recordRrspPlanWithdrawal(HouseholdFlow.RrspPlanWithdrawal plan, LocalDate date, Money amount) {
        var withdrawals = rrspPlanWithdrawals.computeIfAbsent(plan.personId(), _ -> new ArrayList<>());
        switch (plan.program()) {
            case Transfer.RrspWithdrawal.HomeBuyersPlan h ->
                withdrawals.add(RrspRequest.HomeBuyersPlanWithdrawal.builder()
                        .date(date)
                        .amount(amount)
                        .spousal(plan.spousal())
                        .specifiedDisabledPerson(h.isSpecifiedDisabledPerson())
                        .qualifyingHomeAcquired(h.findQualifyingHomeAcquired().orElse(null))
                        .build());
            case Transfer.RrspWithdrawal.LifelongLearningPlan l -> {
                withdrawals.add(RrspRequest.LifelongLearningPlanWithdrawal.builder()
                        .date(date)
                        .amount(amount)
                        .spousal(plan.spousal())
                        .designatedPerson(
                                l.getStudent() == Taxpayer.LifelongLearningPlanAtStart.Student.SPOUSE
                                        ? RrspRequest.DesignatedPerson.SPOUSE
                                        : RrspRequest.DesignatedPerson.INDIVIDUAL)
                        .build());
                var years = llpQualifyingStudentYears.computeIfAbsent(plan.personId(), _ -> new HashSet<>());
                years.add(Year.from(date));
                years.addAll(l.getQualifyingStudentYears());
            }
        }
    }

    Map<CorporationId, SortedMap<LocalDate, Money>> dividendsByDate() {
        var copy = new HashMap<CorporationId, SortedMap<LocalDate, Money>>();
        dividendsByDate.forEach((payer, byDate) -> copy.put(payer, unmodifiableSortedMap(new TreeMap<>(byDate))));
        return copy;
    }
}
