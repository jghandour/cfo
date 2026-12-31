package com.jagsits.financial.planning.household.projector;

import static java.util.stream.Collectors.toMap;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.InvestmentId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.personal.benefit.child.ChildBenefits;
import com.jagsits.financial.personal.benefit.cpp.CppPensions;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCredits;
import com.jagsits.financial.personal.benefit.oas.GisAmounts;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.AccountYear;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.debt.DebtYear;
import com.jagsits.financial.planning.flow.GainSource;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.household.funding.CorporateSource;
import com.jagsits.financial.planning.household.projector.AccountSimulation.AccountsYear;
import com.jagsits.financial.planning.household.projector.YearStep.YearContext;
import com.jagsits.financial.planning.investment.Portfolio;
import java.math.RoundingMode;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
final class AccountsYearReport {

    private final YearContext context;
    private final Map<PersonId, PersonLedger> people;
    private final Set<PersonId> dependantIds;
    private final PaymentFunding funding;
    private final DividendLedger dividends;
    private final List<CorporateSource> corporations;
    private final YearWarnings warnings;
    private final Map<AccountId, Money> roomLimited = new LinkedHashMap<>();
    private final Map<AccountId, Money> blockedDeposits = new LinkedHashMap<>();
    private DeathsAtYearEnd.@Nullable Result died;
    private Map<PersonId, Money> supplementsOwed = Map.of();

    private TaxAtYearEnd.@Nullable Result settled;
    private Map<DebtId, DebtYear> dynamicDebts = Map.of();
    private Map<PropertyId, Money> dynamicEncumbrances = Map.of();
    private Map<PersonId, Money> dynamicEstatePayoffs = Map.of();
    private @Nullable AccountsYear reported;

    void dynamicDebts(
            Map<DebtId, DebtYear> debts, Map<PropertyId, Money> encumbrances, Map<PersonId, Money> estatePayoffs) {
        this.dynamicDebts = Map.copyOf(debts);
        this.dynamicEncumbrances = Map.copyOf(encumbrances);
        this.dynamicEstatePayoffs = Map.copyOf(estatePayoffs);
    }

    void roomLimited(AccountId tfsa, Money amount) {
        roomLimited.merge(tfsa, amount, Money::plus);
    }

    void depositBlocked(AccountId account, Money amount) {
        blockedDeposits.merge(account, amount, Money::plus);
    }

    /** What the province owes on its top-up to each person who died in the year, their estate's. */
    void supplementsOwed(Map<PersonId, Money> owed) {
        supplementsOwed = Map.copyOf(owed);
    }

    Map<PersonId, Money> getSupplementsOwed() {
        return supplementsOwed;
    }

    void deaths(DeathsAtYearEnd.Result result) {
        died = result;
    }

    DeathsAtYearEnd.Result getDeaths() {
        return findDeaths().orElseThrow(() -> new IllegalStateException("The year's deaths aren't run yet"));
    }

    private Optional<DeathsAtYearEnd.Result> findDeaths() {
        return Optional.ofNullable(died);
    }

    void tax(TaxAtYearEnd.Result result) {
        settled = result;
    }

    TaxAtYearEnd.Result getTax() {
        return findTax().orElseThrow(() -> new IllegalStateException("The year's tax isn't run yet"));
    }

    private Optional<TaxAtYearEnd.Result> findTax() {
        return Optional.ofNullable(settled);
    }

    AccountsYear getYear() {
        return findYear().orElseThrow(() -> new IllegalStateException("The year isn't reported yet"));
    }

    private Optional<AccountsYear> findYear() {
        return Optional.ofNullable(reported);
    }

    /**
     * `reassessedBefore`: what reworking earlier years added before the year ran (a superficial loss found between
     * years).
     */
    void close(
            YearBooks books,
            Money reassessedBefore,
            Map<PersonId, BenefitOverpayments> overpayments,
            Map<PersonId, PersonRoom> rooms) {
        reported = build(books, getDeaths(), getTax(), reassessedBefore, overpayments, rooms);
    }

    private AccountsYear build(
            YearBooks books,
            DeathsAtYearEnd.Result deaths,
            TaxAtYearEnd.Result tax,
            Money reassessedBefore,
            Map<PersonId, BenefitOverpayments> overpayments,
            Map<PersonId, PersonRoom> rooms) {
        var year = context.year();
        var inheritances = deaths.inheritances();
        var flows = new LinkedHashMap<AccountId, AccountYear>();
        var taxedAtDeaths = new LinkedHashMap<AccountId, Money>();
        var attributed = new LinkedHashMap<AccountId, Map<PersonId, Money>>();
        var earnings = books.booked().earnings();
        for (var ledger : books.ledgers()) {
            var account = ledger.account();
            var id = account.getId();
            Money taxedAtDeath = books.booked().taxedAtDeath(id);
            // A cash account passes on too, but with no cost base or room to carry its rollover isn't reported.
            var inheritance = inheritances.get(id);
            boolean reported = switch (account.atDeath()) {
                case DEEMED_SOLD, SUCCESSOR_HOLDER -> true;
                case PASSES, ROLLED_OVER -> false;
            };
            Money rolledOver = reported && inheritance != null
                    ? ledger.balance().times(inheritance.rolledOver()).toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    : ledger.out(HouseholdFlow.Reason.ROLLOVER);
            var held = ledger.heldIn(year);
            flows.put(
                    id,
                    AccountYear.of(ledger, ledger.deposited(), ledger.movedOut(), earnings)
                            .type(account.reportedType(ledger.stage()))
                            // A co-owner's share sold alone (taxed to them) is the account's realized gain too.
                            .realizedGain(
                                    account.taxesGains()
                                            ? earnings.realized(id, GainSource.SALE)
                                                    .plus(earnings.realized(id, GainSource.RETURN_OF_CAPITAL))
                                                    .plus(books.booked().ownersSales(id))
                                            : null)
                            .personal(PersonalAccountYear.builder()
                                    .minimumWithdrawal(ledger.findMinimum().orElse(null))
                                    .forcedWithdrawal(
                                            ledger.findMinimum().isPresent()
                                                    ? ledger.out(HouseholdFlow.Reason.RRIF_MINIMUM)
                                                    : null)
                                    .lockedPeriods(held.isEmpty() ? null : held)
                                    .maximumWithdrawal(ledger.findMaximum().orElse(null))
                                    .unlocked(ledger.out(HouseholdFlow.Reason.UNLOCKING)
                                            .plus(ledger.out(HouseholdFlow.Reason.SMALL_BALANCE))
                                            .plus(ledger.out(HouseholdFlow.Reason.SHORTENED_LIFE_EXPECTANCY))
                                            .plus(ledger.out(HouseholdFlow.Reason.NON_RESIDENCY)))
                                    .transferredDirectly(ledger.out(HouseholdFlow.Reason.DIRECT_TRANSFER))
                                    .rolledOverAtDeath(rolledOver)
                                    .taxedAtDeath(taxedAtDeath)
                                    .gainAtDeath(earnings.realized(id, GainSource.DEATH)
                                            .plus(books.booked().ownersGainsAtDeath(id)))
                                    .build())
                            .investments(
                                    account.getInvestments().isEmpty()
                                            ? Map.of()
                                            : holdings(account, ledger.portfolio()))
                            .build());
            if (!taxedAtDeath.isZero()) {
                taxedAtDeaths.put(id, taxedAtDeath);
            }
            if (!ledger.attributed().isEmpty()) {
                attributed.put(id, ledger.attributed());
            }
        }
        var corporateDividends = corporations.stream()
                .collect(toMap(CorporateSource::corporationId, dividends::yearSplit, (a, _) -> a, LinkedHashMap::new));
        var booked = books.booked();
        var gis = new LinkedHashMap<PersonId, GisAmounts>();
        var allowance = new LinkedHashMap<PersonId, Money>();
        var provincialGisSupplements = new LinkedHashMap<PersonId, Money>();
        var childBenefits = new LinkedHashMap<PersonId, ChildBenefits>();
        var salesTaxCredits = new LinkedHashMap<PersonId, SalesTaxCredits>();
        context.timeline().people().forEach(p -> {
            var paid = booked.gis(p.getId());
            if (paid.total().isPositive()) {
                gis.put(p.getId(), paid);
            }
            if (booked.allowance(p.getId()).isPositive()) {
                allowance.put(p.getId(), booked.allowance(p.getId()));
            }
            if (booked.provincialGisSupplement(p.getId()).isPositive()) {
                provincialGisSupplements.put(p.getId(), booked.provincialGisSupplement(p.getId()));
            }
            var child = booked.childBenefits(p.getId());
            if (child.total().isPositive()) {
                childBenefits.put(p.getId(), child);
            }
            var credits = booked.salesTaxCredits(p.getId());
            if (credits.total().isPositive()) {
                salesTaxCredits.put(p.getId(), credits);
            }
        });
        var income = booked.income();
        var cpp = new LinkedHashMap<PersonId, CppPensions>();
        var oas = new LinkedHashMap<PersonId, Money>();
        context.timeline().people().forEach(p -> {
            var id = p.getId();
            cpp.put(
                    id,
                    CppPensions.builder()
                            .retirement(income.get(id, TaxCharacter.CPP))
                            .survivor(income.get(id, TaxCharacter.CPP_SURVIVOR))
                            .postRetirement(income.get(id, TaxCharacter.CPP_POST_RETIREMENT))
                            .disability(income.get(id, TaxCharacter.CPP_DISABILITY))
                            .children(income.get(id, TaxCharacter.CPP_CHILD_BENEFIT))
                            .deathBenefit(income.get(id, TaxCharacter.TRUST_OTHER_INCOME))
                            .build());
            oas.put(id, income.oas(id));
        });
        return AccountsYear.builder()
                .year(year)
                .accounts(flows)
                .deposits(booked.transferred())
                .withdrawals(booked.strategyDraws(HouseholdFlow.Reason.PAYMENT))
                .fundingDividends(booked.fundingDividends())
                .fundingCapitalReturned(booked.fundingCapitalReturned())
                .requiredWithdrawals(booked.requiredWithdrawals())
                .shareholderLoanRepayments(booked.loanRepaymentsReceived())
                .taxRefunds(booked.taxRefunds())
                .deathBenefits(booked.deathBenefits())
                .plannedWithdrawals(booked.strategyDraws(HouseholdFlow.Reason.FILL))
                .shortfall(funding.shortfall())
                .gis(gis)
                .allowance(allowance)
                .provincialGisSupplements(provincialGisSupplements)
                .childBenefits(childBenefits)
                .salesTaxCredits(salesTaxCredits)
                .deemedInterest(tax.deemedInterest())
                .corporateDividends(corporateDividends)
                .loansNotRepaid(funding.loansNotRepaid())
                .tax(tax.liability())
                .reassessedTax(tax.reassessed().plus(reassessedBefore))
                .overpayments(overpayments)
                .taxWithheld(booked.withheld())
                .taxWithheldBeforeStart(booked.withheldBeforeStart())
                .payrollDeductionsBeforeStart(booked.payrollDeductionsBeforeStart())
                .payrollDeductions(booked.payrollDeductions())
                .payOverpayments(booked.payOverpayments().plus(tax.reassessedPayOverpayments()))
                .taxInstalments(booked.instalments())
                .taxInstalmentsBeforeStart(booked.instalmentsBeforeStart())
                .taxSettled(books.booked().taxBalances())
                .taxOwing(householdTaxOwing(books))
                .closingBalance(books.ledgers().stream()
                        .filter(l -> !dependantIds.contains(l.ownerId()))
                        .map(HouseholdLedger::balance)
                        .collect(Money.summing()))
                .dependantBalances(books.ledgers().stream()
                        .filter(l -> dependantIds.contains(l.ownerId()))
                        .map(HouseholdLedger::balance)
                        .collect(Money.summing()))
                .cashBalance(books.cashFlowAccount().balance())
                .returnAmounts(tax.taxableIncome())
                .lossCarryBacks(tax.lossCarryBacks())
                .balances(tax.balances())
                .step6(tax.step6())
                .workersBenefitAdvanceAfterPlan(tax.workersBenefitAdvanceAfterPlan())
                .workersBenefitAdvances(tax.workersBenefitAdvances())
                .contributionRoom(rooms)
                .estates(deaths.estates())
                .probate(deaths.probate())
                .supplementsOwed(supplementsOwed)
                .warnings(warnings.of(YearWarnings.Inputs.builder()
                        .ledgers(books.ledgers())
                        .roomLimited(roomLimited)
                        .noRollover(deaths.noRollover())
                        .taxedAtDeath(taxedAtDeaths)
                        .blockedDeposits(blockedDeposits)
                        .attributed(attributed)
                        .rooms(rooms)
                        .build()))
                .booked(List.copyOf(books.booked().flows()))
                .transfersById(books.booked().transfersById())
                .incomes(books.booked().incomes())
                .receivedByIncome(booked.receivedByIncome())
                .incomeReceived(booked.incomeReceived())
                .cpp(cpp)
                .oas(oas)
                .dividendsByDate(booked.dividendsByDate())
                .capitalReturnedByCorporation(booked.capitalReturnedByCorporation())
                .capitalReturned(booked.capitalReturned())
                .loanRepayments(booked.loanRepayments())
                .probatePaid(books.booked().probatePaid())
                .giftsByWillPaid(books.booked().giftsByWillPaid())
                .toEstates(books.booked().toEstates())
                .fhsaToEstate(deaths.fhsaToEstate())
                .spousalLoans(books.spousalLoanYears())
                .borrowed(booked.borrowed())
                .dynamicDebts(dynamicDebts)
                .dynamicEncumbrances(dynamicEncumbrances)
                .dynamicEstatePayoffs(dynamicEstatePayoffs)
                .respEap(books.resp().eapIn(year))
                .respAip(books.resp().aipIn(year))
                .tables(books.booked().tables())
                .build();
    }

    /**
     * Tax owing that the parents' household accounts will settle: every taxpayer's balance, plus any dependant's whose
     * tax settles through the household cash-flow account (no sole cash account of their own).
     */
    private Money householdTaxOwing(YearBooks books) {
        var allAccounts = books.ledgers().stream().map(HouseholdLedger::account).toList();
        Money total = Money.ZERO;
        for (var entry : people.entrySet()) {
            var id = entry.getKey();
            if (!dependantIds.contains(id)
                    || CashAccount.findSoleCashAccount(allAccounts, id).isEmpty()) {
                total = total.plus(entry.getValue().taxBalance());
            }
        }
        return total;
    }

    /**
     * Each investment's value, and its cost base where gains are taxed (it means nothing inside a registered account).
     */
    private static Map<InvestmentId, Portfolio.Holding> holdings(Account account, Portfolio portfolio) {
        var holdings = portfolio.holdings();
        if (!account.taxesGains()) {
            holdings.replaceAll((_, holding) -> holding.withAdjustedCostBase(null));
        }
        return holdings;
    }
}
