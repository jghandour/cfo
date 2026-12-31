package com.jagsits.financial.planning.household.projector;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.*;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.benefit.child.ChildBenefits;
import com.jagsits.financial.personal.benefit.cpp.CppPensions;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCredits;
import com.jagsits.financial.personal.benefit.oas.GisAmounts;
import com.jagsits.financial.personal.tax.T1Step6;
import com.jagsits.financial.personal.tax.WorkersBenefitAdvancesPaid;
import com.jagsits.financial.planning.account.AccountYear;
import com.jagsits.financial.planning.common.LossCarryBack;
import com.jagsits.financial.planning.debt.DebtYear;
import com.jagsits.financial.planning.funding.DividendReceived;
import com.jagsits.financial.planning.funding.Retyped;
import com.jagsits.financial.planning.household.funding.DividendSplit;
import com.jagsits.financial.planning.household.loan.SpousalLoanYear;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.SortedMap;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

public interface AccountSimulation {

    interface Snapshot {}

    default @Nullable Snapshot snapshot() {
        return null;
    }

    default void restore(Snapshot snapshot) {
        throw new UnsupportedOperationException();
    }

    /**
     * Runs the next year; years must come in order, from the projection's first. decided: the year's flows known only
     * as it starts (SCHEDULED shareholder loan repayments, capped by what the corporation can pay), beside the plan's;
     * attributions: the corporate attribution rule's terms in the year (a freeze's known only as it starts).
     */
    AccountsYear step(
            Year year, List<HouseholdFlow.Scheduled> decided, List<AccountPlan.CorporateAttribution> attributions);

    /**
     * Reworks a year's superficial losses once more of every owner's trades are known (its corporations' that year,
     * January's): what's now denied beyond what its return did, into that return and the ones after it, paid with the
     * next balance. Returns what it changes of the year just run, its return already worked out.
     */
    YearEndRework reworkSuperficialLosses(Year year);

    /**
     * Pays taxable what of the year's capital dividends drawn on the corporations their years found past the CDA
     * immediately before them (s. 83(2)(a)), as their rounds paid it ({@code retyped}, by corporation): the year's
     * dividends retyped in its books, and its returns reassessed with them, the tax that adds paid with the next
     * balance. {@code year} is the year just run, or the one before it where a corporation's taxation year ending in
     * the year just run began in it (AccountPlan.retypesReachTheYearBefore): its books kept for it, its returns
     * reassessed as a superficial loss's rework of the year before is, the household's decisions on the old types
     * standing. Returns what it changes of the year just run, the retyped year's corporations' dividends as now typed
     * among it ({@link YearEndRework#corporateDividends} for the year just run, {@link
     * YearEndRework#corporateDividendsYearBefore} for the one before).
     */
    YearEndRework retypeCapital(Year year, Map<CorporationId, List<Retyped>> retyped);

    /**
     * What the year running has drawn on the corporations so far, as {@link AccountsYear} gives the whole year's once
     * it ends: each corporation's dividends as typed when paid, the household's dividends by day, the loan repayments
     * drawn or called. Throws before a year has started.
     */
    Drawn drawnSoFar();

    /**
     * Each taxpayer's dividends from the corporation on the days of its taxation year in the year running, as typed
     * when paid, in the order the year's books keep them: the receipts of the year's segment of it (DividendSplit's),
     * which its close counts against a loss on its shares (s. 112(3)(a)). Throws before a year has started.
     */
    List<DividendReceived> receivedIn(CorporationId corporationId, TaxYear taxYear);

    /**
     * What a year has drawn on the corporations, as booked.
     *
     * @param dividends       corporationId → its funding dividends, as {@link AccountsYear#corporateDividends} has them
     * @param dividendsByDate corporationId → the household's dividends from it each day
     * @param loanRepayments  the shareholder loan repayments drawn or called, each on its day
     * @param loansNotRepaid  loan → what was asked of it each day that its corporation couldn't repay, as
     *                        {@link AccountsYear#loansNotRepaid} has them
     */
    @Builder(toBuilder = true)
    record Drawn(
            Map<CorporationId, DividendSplit> dividends,
            Map<CorporationId, SortedMap<LocalDate, Money>> dividendsByDate,
            List<HouseholdFlow.LoanRepayment> loanRepayments,
            List<HouseholdFlow.CorporateCapitalReturned> capitalReturned,
            Map<AccountId, NavigableMap<LocalDate, Money>> loansNotRepaid) {

        public static DrawnBuilder builder() {
            return new DrawnBuilder().capitalReturned(List.of()).loansNotRepaid(Map.of());
        }

        public Drawn {
            dividends = unmodifiableMap(new LinkedHashMap<>(dividends));
            dividendsByDate = unmodifiableMap(new LinkedHashMap<>(dividendsByDate));
            loanRepayments = List.copyOf(loanRepayments);
            capitalReturned = capitalReturned == null ? List.of() : List.copyOf(capitalReturned);
            loansNotRepaid = loansNotRepaid == null ? Map.of() : Map.copyOf(loansNotRepaid);
        }
    }

    /**
     * What a rework at a year's very end, once its return is worked out (its corporations' trades are in), changes of
     * that year.
     *
     * @param estate what no balance is left to pay (once the household's last year is settled): the estate's
     * @param januaryAdvance by person, what the next January's workers benefit advance, as redetermined, moves by
     * @param totalPayable by person whose returns that redetermination refiled, their line 43500 as now filed
     * @param workersBenefitAdvances by person, the year's advances as that redetermination leaves them (RC210's boxes)
     * @param estatesLeft by the deceased whose estate left the household, what reworking their returns leaves it to pay
     *     (negative: owed to it), as it paid their final return's balance (ITA s. 159(1), (2))
     * @param corporateDividends corporationId → its funding dividends as a retype left them (AccountsYear's); one not
     *     listed, as they were
     * @param corporateDividendsYearBefore the same of the year before it, a retype of it at this year's end (a
     *     corporation's taxation year that began in it, ending in this one)
     */
    @Builder(toBuilder = true)
    record YearEndRework(
            AfterPlan estate,
            Map<PersonId, Money> januaryAdvance,
            Map<PersonId, Money> totalPayable,
            Map<PersonId, WorkersBenefitAdvancesPaid> workersBenefitAdvances,
            Map<PersonId, Money> estatesLeft,
            Map<CorporationId, DividendSplit> corporateDividends,
            Map<CorporationId, DividendSplit> corporateDividendsYearBefore) {

        public static final YearEndRework NONE = YearEndRework.builder()
                .estate(AfterPlan.NONE)
                .januaryAdvance(Map.of())
                .totalPayable(Map.of())
                .workersBenefitAdvances(Map.of())
                .estatesLeft(Map.of())
                .corporateDividends(Map.of())
                .corporateDividendsYearBefore(Map.of())
                .build();

        public YearEndRework {
            requireNonNull(estate);
            januaryAdvance = unmodifiableMap(new LinkedHashMap<>(januaryAdvance));
            totalPayable = unmodifiableMap(new LinkedHashMap<>(totalPayable));
            workersBenefitAdvances = unmodifiableMap(new LinkedHashMap<>(workersBenefitAdvances));
            estatesLeft = unmodifiableMap(new LinkedHashMap<>(estatesLeft));
            corporateDividends = unmodifiableMap(new LinkedHashMap<>(corporateDividends));
            corporateDividendsYearBefore = unmodifiableMap(new LinkedHashMap<>(corporateDividendsYearBefore));
        }

        public YearEndRework plus(YearEndRework other) {
            var moved = new LinkedHashMap<>(januaryAdvance);
            other.januaryAdvance.forEach((id, change) -> moved.merge(id, change, Money::plus));
            var payable = new LinkedHashMap<>(totalPayable);
            payable.putAll(other.totalPayable);
            var advances = new LinkedHashMap<>(workersBenefitAdvances);
            advances.putAll(other.workersBenefitAdvances);
            var left = new LinkedHashMap<>(estatesLeft);
            other.estatesLeft.forEach((id, owed) -> left.merge(id, owed, Money::plus));
            var dividends = new LinkedHashMap<>(corporateDividends);
            dividends.putAll(other.corporateDividends);
            var yearBefore = corporateDividendsYearBefore;
            if (!other.corporateDividendsYearBefore.isEmpty()) {
                var both = new LinkedHashMap<>(corporateDividendsYearBefore);
                both.putAll(other.corporateDividendsYearBefore);
                yearBefore = both;
            }
            return YearEndRework.builder()
                    .estate(estate.plus(other.estate))
                    .januaryAdvance(moved)
                    .totalPayable(payable)
                    .workersBenefitAdvances(advances)
                    .estatesLeft(left)
                    .corporateDividends(dividends)
                    .corporateDividendsYearBefore(yearBefore)
                    .build();
        }
    }

    /**
     * What a rework once the household's last year is settled leaves the estate to owe, no balance being left to pay
     * it.
     *
     * @param tax the tax it adds to the returns (reassessedTax)
     * @param benefits what it takes back that isn't tax: the Canada workers benefit the year before the last's
     *     settlement refunded over what it now gives (ITA s. 122.7(2); the last year's own is that year's return's), and
     *     the overpayments (ITA s. 160.1(1) and the province's own rule)
     * @param overpayments by person, the benefits' overpayments as a notice of redetermination shows them
     */
    @Builder(toBuilder = true)
    record AfterPlan(Money tax, Money benefits, Map<PersonId, BenefitOverpayments> overpayments) {

        public static final AfterPlan NONE = AfterPlan.builder()
                .tax(Money.ZERO)
                .benefits(Money.ZERO)
                .overpayments(Map.of())
                .build();

        public AfterPlan {
            requireNonNull(tax);
            requireNonNull(benefits);
            overpayments = unmodifiableMap(new LinkedHashMap<>(overpayments));
        }

        public AfterPlan plus(AfterPlan other) {
            var all = new LinkedHashMap<>(overpayments);
            other.overpayments.forEach((id, overpaid) -> all.merge(id, overpaid, BenefitOverpayments::plus));
            return AfterPlan.builder()
                    .tax(tax.plus(other.tax))
                    .benefits(benefits.plus(other.benefits))
                    .overpayments(all)
                    .build();
        }
    }

    /**
     * A projected year of the household's accounts: their flows, its tax, its deaths.
     *
     * @param requiredWithdrawals withdrawn by the accounts' own rules: RRIF and LIF minimums, LIF maximums, locked-in
     *     small balances, distributions paid out
     * @param taxRefunds personal tax refunded: last year's balance, a final return's, a loss carried back
     * @param deemedInterest personId → interest deemed by the corporate attribution rule (s. 74.4(2); line 12100)
     * @param loansNotRepaid ON_DEMAND shareholder loan → what the funding order asked of it each day that its
     *     corporation couldn't repay (the corporation's warning, at the close of its taxation year holding the day)
     * @param payOverpayments of those, what the pays deducted past what the year's pay requires, refunded with the
     *     return as tax withheld is (T1 lines 44800 and 45000), and what reassessing last year's returns for their T4s
     *     amended this year refunds of line 45000, with the year's balance
     * @param taxWithheldBeforeStart the start year's tax withheld from its pays before the start, withheld before it
     *     (not flows), claimed on its return (line 43700)
     * @param payrollDeductionsBeforeStart the CPP and EI those pays deducted, deducted before the start (not flows),
     *     the share of the year's T4 that {@code payOverpayments} refunds
     * @param taxInstalmentsBeforeStart the start year's instalments due before the start, paid before it (not flows)
     * @param taxSettled last year's balances paid (refunds negative) this year; in the last year, this year's own
     *     settlement
     * @param reassessedTax what reworking earlier years' returns (a superficial loss found since) added to them, paid
     *     with the next balance
     * @param overpayments personId → the benefits on those years' returns, as a notice of redetermination shows them,
     *     paid with the next balance too
     * @param taxOwing balance owing at year end (negative: refund due), settled next April 30
     * @param cashBalance the cash-flow account's balance. Never negative.
     * @param balances personId → the year's own balance with CRA (negative: owed to them), a final return's at a death
     *     (TaxAtYearEnd's)
     * @param step6 personId → the year's return's Step 6 (TaxAtYearEnd's)
     * @param workersBenefitAdvanceAfterPlan in the last year, the next January's workers benefit advances: on line
     *     41500, paid after the plan, netted by the balances settled
     * @param workersBenefitAdvances personId → the year's advances as their RC210 splits them (TaxAtYearEnd's), as a
     *     rework at the year's end redetermined them
     * @param estates personId → for each person dying this year, what they held at the death, account by account and
     *     property by property, by how each passes
     * @param supplementsOwed personId → for each person dying this year, what the province owes on the top-up to the
     *     GIS paid on its own statement of estimated income (ProvincialGisAdjustment.determine): theirs at the death,
     *     as a refund is
     * @param toEstates personId → what left the household's accounts at their death to their estate outside the plan
     */
    @With
    @Builder(toBuilder = true)
    record AccountsYear(
            Year year,
            Map<AccountId, AccountYear> accounts,
            Money deposits,
            Money withdrawals,
            Money fundingDividends,
            @JsonIgnore Money fundingCapitalReturned,
            Money requiredWithdrawals,
            Money shareholderLoanRepayments,
            Money taxRefunds,
            Money deathBenefits,
            Money plannedWithdrawals,
            Money shortfall,
            Map<PersonId, GisAmounts> gis,
            Map<PersonId, Money> allowance,
            Map<PersonId, Money> provincialGisSupplements,
            Map<PersonId, ChildBenefits> childBenefits,
            Map<PersonId, SalesTaxCredits> salesTaxCredits,
            Map<PersonId, Money> deemedInterest,
            Map<CorporationId, DividendSplit> corporateDividends,
            @JsonIgnore Map<AccountId, NavigableMap<LocalDate, Money>> loansNotRepaid,
            Money tax,
            Money reassessedTax,
            Map<PersonId, BenefitOverpayments> overpayments,
            Money taxWithheld,
            Money taxWithheldBeforeStart,
            Money payrollDeductionsBeforeStart,
            Money payrollDeductions,
            Money payOverpayments,
            Money taxInstalments,
            Money taxInstalmentsBeforeStart,
            Money taxSettled,
            Money taxOwing,
            Money closingBalance,
            @JsonIgnore Money dependantBalances,
            Money cashBalance,
            Map<PersonId, ReturnAmounts> returnAmounts,
            Map<PersonId, LossCarryBack> lossCarryBacks,
            @JsonIgnore Map<PersonId, Money> balances,
            @JsonIgnore Map<PersonId, T1Step6> step6,
            @JsonIgnore Money workersBenefitAdvanceAfterPlan,
            @JsonIgnore Map<PersonId, WorkersBenefitAdvancesPaid> workersBenefitAdvances,
            Map<PersonId, PersonRoom> contributionRoom,
            @JsonIgnore Map<PersonId, EstateAssets> estates,
            @JsonIgnore Map<PersonId, Money> probate,
            @JsonIgnore Map<PersonId, Money> supplementsOwed,
            List<Warning> warnings,
            List<HouseholdFlow> booked,
            @JsonIgnore Map<TransferId, Money> transfersById,
            @JsonIgnore List<HouseholdFlow.Income> incomes,
            @JsonIgnore Map<IncomeId, Money> receivedByIncome,
            @JsonIgnore Money incomeReceived,
            @JsonIgnore Map<PersonId, CppPensions> cpp,
            @JsonIgnore Map<PersonId, Money> oas,
            @JsonIgnore Map<CorporationId, SortedMap<LocalDate, Money>> dividendsByDate,
            @JsonIgnore Map<CorporationId, Map<PersonId, Money>> capitalReturnedByCorporation,
            @JsonIgnore List<HouseholdFlow.CorporateCapitalReturned> capitalReturned,
            @JsonIgnore List<HouseholdFlow.LoanRepayment> loanRepayments,
            @JsonIgnore Money probatePaid,
            @JsonIgnore Money giftsByWillPaid,
            @JsonIgnore Map<PersonId, Money> toEstates,
            @JsonIgnore Map<PersonId, Money> fhsaToEstate,
            @JsonIgnore Map<SpousalLoanId, SpousalLoanYear> spousalLoans,
            @JsonIgnore Money borrowed,
            @JsonIgnore Map<DebtId, DebtYear> dynamicDebts,
            @JsonIgnore Map<PropertyId, Money> dynamicEncumbrances,
            @JsonIgnore Map<PersonId, Money> dynamicEstatePayoffs,
            @JsonIgnore Map<PersonId, Money> respEap,
            @JsonIgnore Map<PersonId, Money> respAip,
            @JsonIgnore List<TablesUsed> tables) {

        public static AccountsYearBuilder builder() {
            return new AccountsYearBuilder()
                    .fundingCapitalReturned(Money.ZERO)
                    .dependantBalances(Money.ZERO)
                    .capitalReturnedByCorporation(Map.of())
                    .capitalReturned(List.of())
                    .fhsaToEstate(Map.of())
                    .borrowed(Money.ZERO)
                    .dynamicDebts(Map.of())
                    .dynamicEncumbrances(Map.of())
                    .dynamicEstatePayoffs(Map.of())
                    .respEap(Map.of())
                    .respAip(Map.of());
        }

        // Each record checks its fields the same way.
        @SuppressWarnings("DuplicatedCode")
        public AccountsYear {
            tables = List.copyOf(tables);
            requireNonNull(year);
            accounts = unmodifiableMap(new LinkedHashMap<>(accounts));
            requireNonNull(deposits);
            requireNonNull(withdrawals);
            requireNonNull(fundingDividends);
            fundingCapitalReturned = fundingCapitalReturned == null ? Money.ZERO : fundingCapitalReturned;
            requireNonNull(requiredWithdrawals);
            requireNonNull(shareholderLoanRepayments);
            requireNonNull(taxRefunds);
            requireNonNull(deathBenefits);
            requireNonNull(plannedWithdrawals);
            requireNonNull(shortfall);
            gis = unmodifiableMap(new LinkedHashMap<>(gis));
            allowance = unmodifiableMap(new LinkedHashMap<>(allowance));
            provincialGisSupplements = unmodifiableMap(new LinkedHashMap<>(provincialGisSupplements));
            childBenefits = unmodifiableMap(new LinkedHashMap<>(childBenefits));
            salesTaxCredits = unmodifiableMap(new LinkedHashMap<>(salesTaxCredits));
            deemedInterest = unmodifiableMap(new LinkedHashMap<>(deemedInterest));
            corporateDividends = unmodifiableMap(new LinkedHashMap<>(corporateDividends));
            loansNotRepaid = unmodifiableMap(new LinkedHashMap<>(loansNotRepaid));
            requireNonNull(tax);
            requireNonNull(reassessedTax);
            overpayments = unmodifiableMap(new LinkedHashMap<>(overpayments));
            requireNonNull(taxWithheld);
            requireNonNull(taxWithheldBeforeStart);
            requireNonNull(payrollDeductionsBeforeStart);
            requireNonNull(payrollDeductions);
            requireNonNull(payOverpayments);
            requireNonNull(taxInstalments);
            requireNonNull(taxInstalmentsBeforeStart);
            requireNonNull(taxSettled);
            requireNonNull(taxOwing);
            requireNonNull(closingBalance);
            dependantBalances = dependantBalances == null ? Money.ZERO : dependantBalances;
            requireNonNull(cashBalance);
            returnAmounts = unmodifiableMap(new LinkedHashMap<>(returnAmounts));
            lossCarryBacks = unmodifiableMap(new LinkedHashMap<>(lossCarryBacks));
            balances = unmodifiableMap(new LinkedHashMap<>(balances));
            step6 = unmodifiableMap(new LinkedHashMap<>(step6));
            workersBenefitAdvances = unmodifiableMap(new LinkedHashMap<>(workersBenefitAdvances));
            contributionRoom = unmodifiableMap(new LinkedHashMap<>(contributionRoom));
            estates = unmodifiableMap(new LinkedHashMap<>(estates));
            probate = unmodifiableMap(new LinkedHashMap<>(probate));
            supplementsOwed = unmodifiableMap(new LinkedHashMap<>(supplementsOwed));
            toEstates = unmodifiableMap(new LinkedHashMap<>(toEstates));
            fhsaToEstate = fhsaToEstate == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(fhsaToEstate));
            respEap = respEap == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(respEap));
            respAip = respAip == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(respAip));
            warnings = List.copyOf(warnings);
            booked = List.copyOf(booked);
            transfersById = unmodifiableMap(new LinkedHashMap<>(transfersById));
            incomes = List.copyOf(incomes);
            receivedByIncome = unmodifiableMap(new LinkedHashMap<>(receivedByIncome));
            requireNonNull(incomeReceived);
            cpp = unmodifiableMap(new LinkedHashMap<>(cpp));
            oas = unmodifiableMap(new LinkedHashMap<>(oas));
            dividendsByDate = unmodifiableMap(new LinkedHashMap<>(dividendsByDate));
            capitalReturnedByCorporation = capitalReturnedByCorporation == null
                    ? Map.of()
                    : unmodifiableMap(new LinkedHashMap<>(capitalReturnedByCorporation));
            capitalReturned = capitalReturned == null ? List.of() : List.copyOf(capitalReturned);
            loanRepayments = List.copyOf(loanRepayments);
            requireNonNull(probatePaid);
            requireNonNull(giftsByWillPaid);
            spousalLoans = spousalLoans == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(spousalLoans));
            borrowed = borrowed == null ? Money.ZERO : borrowed;
            dynamicDebts = dynamicDebts == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(dynamicDebts));
            dynamicEncumbrances =
                    dynamicEncumbrances == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(dynamicEncumbrances));
            dynamicEstatePayoffs = dynamicEstatePayoffs == null
                    ? Map.of()
                    : unmodifiableMap(new LinkedHashMap<>(dynamicEstatePayoffs));
        }

        /**
         * The year as a rework at its very end, once its return was worked out, redetermines the next January's workers
         * benefit advance (ITA s. 122.72(1)): each refiled return's Step 6 total payable its line 43500 as now filed
         * ({@code totalPayable}: line 41500, ITA s. 117(2.1), and what it moves), its advances now {@code advances},
         * and in the last year the advance after the plan by {@code januaryMoved}.
         */
        public AccountsYear withJanuaryAdvance(
                Map<PersonId, Money> totalPayable,
                Map<PersonId, Money> januaryMoved,
                Map<PersonId, WorkersBenefitAdvancesPaid> advances) {
            var returned = new LinkedHashMap<>(step6);
            totalPayable.forEach((id, payable) -> {
                var was = returned.get(id);
                if (was != null) {
                    returned.put(
                            id,
                            T1Step6.builder()
                                    .totalPayable(payable)
                                    .incomeTaxDeducted(was.incomeTaxDeducted())
                                    .cppOverpayment(was.cppOverpayment())
                                    .eiOverpayment(was.eiOverpayment())
                                    .workersBenefit(was.workersBenefit())
                                    .medicalExpenseSupplement(was.medicalExpenseSupplement())
                                    .instalmentsPaid(was.instalmentsPaid())
                                    .provincialCredits(was.provincialCredits())
                                    .build());
                }
            });
            Money afterPlan = workersBenefitAdvanceAfterPlan.isPositive()
                    ? workersBenefitAdvanceAfterPlan.plus(Money.sum(januaryMoved.values()))
                    : workersBenefitAdvanceAfterPlan;
            var redetermined = new LinkedHashMap<>(workersBenefitAdvances);
            redetermined.putAll(advances);
            return withStep6(returned)
                    .withWorkersBenefitAdvanceAfterPlan(afterPlan)
                    .withWorkersBenefitAdvances(redetermined);
        }
    }
}
