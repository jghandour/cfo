package com.jagsits.financial.planning.corporation.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.Instalment;
import com.jagsits.financial.corporate.tax.ReassessmentChange;
import com.jagsits.financial.planning.account.AccountLedger;
import com.jagsits.financial.planning.account.AccountYear;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.flow.GainSource;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.investment.AccountEarnings;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

final class CorporateYearReport {

    private CorporateYearReport() {}

    /**
     * @param checked what the year's checks read that booked nothing
     * @param reassessedTax what reworking last year's return added to it, assessed this year
     */
    @Builder(toBuilder = true)
    record Closed(
            Corporation corporation,
            CorporateYearInputs inputs,
            CorporateYearRun run,
            CorporateBalances opening,
            CorporateBalances closing,
            List<AccountLedger> cash,
            List<AccountLedger> investments,
            List<AccountLedger> loans,
            Map<PersonId, Money> owedByEach,
            TablesUsed checked,
            Money reassessedTax,
            Money payersCarryBackTax,
            List<CorporateYear.Reassessment> reassessedByPayers,
            List<CorporateYear.ClosingPayout> closingPayouts,
            List<CorporateYear.ClosingLoan> closingLoans,
            Money interCorporateLoanBusinessDeduction,
            @Nullable Money interestFromCorporations,
            Money realProperty,
            Money realPropertyCostBase,
            Money realPropertyRecapture,
            Money bankDebts) {

        Closed {
            requireNonNull(corporation);
            requireNonNull(inputs);
            requireNonNull(run);
            requireNonNull(opening);
            requireNonNull(closing);
            cash = List.copyOf(cash);
            investments = List.copyOf(investments);
            loans = List.copyOf(loans);
            owedByEach = Map.copyOf(owedByEach);
            requireNonNull(checked);
            requireNonNull(reassessedTax);
            requireNonNull(payersCarryBackTax);
            reassessedByPayers = List.copyOf(reassessedByPayers);
            closingPayouts = List.copyOf(closingPayouts);
            closingLoans = List.copyOf(closingLoans);
            interCorporateLoanBusinessDeduction =
                    interCorporateLoanBusinessDeduction == null ? Money.ZERO : interCorporateLoanBusinessDeduction;
            realProperty = realProperty == null ? Money.ZERO : realProperty;
            realPropertyCostBase = realPropertyCostBase == null ? Money.ZERO : realPropertyCostBase;
            realPropertyRecapture = realPropertyRecapture == null ? Money.ZERO : realPropertyRecapture;
            bankDebts = bankDebts == null ? Money.ZERO : bankDebts;
        }
    }

    /**
     * @param settled     closing: its last year's tax less its instalments, settled on its last day (negative: a refund)
     * @param carriedBack the year's losses carried back (reported when they gave a refund) and what they, and a payer's
     *                    through its Part IV, took of its pools
     */
    static CorporateYear of(
            Year year, Closed books, CorporateTax tax, Money settled, CorporationState.CarriedBack carriedBack) {
        var lossCarryBack = carriedBack.lossCarryBack();
        var reductions = lossCarryBackReductions(tax, carriedBack.notional());
        var inputs = books.inputs();
        var booked = books.run().booked();
        var earnings = booked.earnings();
        var opening = books.opening();
        var balances = books.closing();
        var cash = books.cash();
        var investments = books.investments();
        var loans = books.loans();
        var debts = books.corporation().dueFromShareholders();
        var filedTaxYear = inputs.filedTaxYear();
        return CorporateYear.builder()
                .name(books.corporation().displayName())
                .taxYearStart(filedTaxYear.start())
                .taxYearEnd(filedTaxYear.end())
                .openingCash(inputs.openingCash())
                .openingPortfolio(opening.value())
                .businessIncome(booked.businessIncome())
                .payroll(booked.payroll())
                .householdExpenses(CorporateYear.HouseholdExpenses.builder()
                        .deductible(booked.deductibleExpenses())
                        .mealsAndEntertainment(booked.mealsAndEntertainment())
                        .nonDeductible(booked.nonDeductibleExpenses())
                        .donations(booked.donations())
                        .build())
                .shareholderLoanRepayments(
                        loans.isEmpty()
                                ? null
                                : sum(
                                        loans,
                                        l -> booked.loanRepayments(l.account().getId())))
                .repaidByShareholders(debts.isEmpty() ? null : sum(debts, d -> booked.shareholderRepaid(d.getId())))
                .lentToShareholders(debts.isEmpty() ? null : sum(debts, d -> booked.lentToShareholders(d.getId())))
                .interestFromShareholders(
                        debts.isEmpty()
                                ? null
                                : sum(debts, d -> earnings.income(d.getId()).get(TaxCharacter.INTEREST)))
                .interestFromCorporations(books.interestFromCorporations())
                .insuranceProceeds(booked.insuranceProceeds())
                .activeBusinessIncome(booked.activeBusinessIncome().minus(books.interCorporateLoanBusinessDeduction()))
                // The year's, its return's: what its accounts' slips before the plan's start hold among them; of the
                // trusts' investments' slips to it, all but their taxable dividends, which s. 104(19) designates to it
                // and its dividends received hold (CorporateBookedFlows, as FromTrust's).
                .investmentIncome(sum(investments, l -> investmentIncome(yearsIncome(earnings, l)))
                        .plus(sum(fromTrusts(booked), id -> designatedOutOf(earnings.income(id)))))
                .cashInterest(sum(cash, l -> yearsIncome(earnings, l).get(TaxCharacter.INTEREST)))
                .hstKept(booked.hstKept())
                .runningCosts(booked.runningCosts())
                .suspendedLosses(nonNil(books.run().superficialLosses()))
                .lessDividendsReceived(nonNil(books.run().lessDividendsReceived()))
                .suspendedAtYearEnd(books.run().suspendedLosses())
                .passedOnLosses(books.run().passedOnLosses())
                .lossCarryBack(lossCarryBack.refund().isPositive() ? lossCarryBack : null)
                .realizedGain(earnings.realized(GainSource.SALE).plus(earnings.realized(GainSource.RETURN_OF_CAPITAL)))
                .realEstateCapitalGains(booked.realEstateCapitalGains())
                .realProperty(books.realProperty())
                .realPropertyCostBase(books.realPropertyCostBase())
                .realPropertyRecapture(books.realPropertyRecapture())
                .bankDebts(books.bankDebts())
                .capitalGainDistributions(sum(
                                investments, l -> yearsIncome(earnings, l).capitalGains())
                        .plus(sum(fromTrusts(booked), id -> earnings.income(id).get(TaxCharacter.TRUST_CAPITAL_GAIN))))
                .harvestedGain(earnings.realized(GainSource.ON_PURPOSE))
                .harvestedLoss(earnings.realized(GainSource.LOSS_HARVESTED).negate())
                .rebalancedGain(earnings.realized(GainSource.REBALANCED))
                .sharesGainOrLoss(nonNil(booked.sharesGains()))
                .dividendsPaid(booked.paidByRecipient())
                .paidUpCapitalReturned(booked.capitalReturned())
                .closed(inputs.closed())
                .dividendsReceived(booked.receivedByType())
                .tax(tax)
                .lossCarryBackReductions(reductions.isNone() ? null : reductions)
                .taxInstalments(booked.taxInstalments())
                .taxInstalmentsBeforeStart(tax.payments().instalments().stream()
                        .filter(i -> i.paymentDate().isBefore(inputs.opened()))
                        .map(Instalment::amount)
                        .collect(Money.summing()))
                .lastYearTaxInstalments(booked.lastYearTaxInstalments())
                .taxSettled(settled.plus(booked.partIIITax()))
                .reassessedTax(books.reassessedTax())
                .payersCarryBackTax(books.payersCarryBackTax())
                .reassessedByPayers(books.reassessedByPayers())
                .lossCarryBackRefundRepaid(Money.ZERO)
                .taxOwing(balances.opening().lastYearBalance())
                .taxInstalmentsOwing(balances.taxInstalmentsOwing())
                .payrollRemittancesOwing(balances.remittancesOwing())
                .payrollTax(booked.payrollTax())
                .payrollTaxOwing(balances.payrollTaxOwing())
                .payrollTaxOwingDue(balances.payrollTaxOwingDue())
                .payrollTaxInstalmentsBeforeStart(inputs.payrollTaxInstalmentsBeforeStart())
                .salariesOwing(balances.salariesOwing())
                .portfolioGrowth(balances.value()
                        .plus(booked.sales())
                        .plus(booked.giftedInKind())
                        .minus(opening.value())
                        .minus(sum(
                                investments, l -> booked.deposited(l.account().getId()))))
                .sales(booked.sales())
                .cash(balances.cash())
                .portfolio(balances.value())
                .adjustedCostBase(balances.costBase())
                .shareholderLoans(loans.isEmpty() ? null : balances.shareholderLoans())
                .dueFromShareholders(debts.isEmpty() ? null : balances.dueFromShareholders())
                .dueFromEachShareholder(books.owedByEach())
                .accounts(accountYears(books, booked))
                .tables(Stream.concat(booked.tables().stream(), Stream.of(books.checked(), tax.tables()))
                        .toList())
                .shortfall(books.run().shortfall())
                .paymentRooms(books.run().paymentRooms())
                .netAssets(balances.netAssets())
                .debts(books.run().closedDebts().isEmpty() ? null : books.run().closedDebts())
                .nextOpening(balances.requestOpening())
                .schedule6Filed(books.run().filedSchedule6())
                .closingPayouts(books.closingPayouts())
                .closingLoans(books.closingLoans())
                .build();
    }

    /**
     * The GRIP what the losses carried back take off it, already off the return's (its B, Schedule 53 line 560); each
     * RDTOH what reassessing the years they went to took off it, carried to the year's end (the calculator's change,
     * each side nil at least, s. 129(4)): beside the return, which shows its own, next year opening with its closing
     * less these.
     */
    static CorporateYear.LossCarryBackReductions lossCarryBackReductions(
            CorporateTax tax, ReassessmentChange carriedBack) {
        return CorporateYear.LossCarryBackReductions.builder()
                .grip(tax.schedule53().futureTaxConsequences())
                .eligibleRdtoh(carriedBack.eligibleRdtohAfterRefund().negate())
                .nonEligibleRdtoh(carriedBack.nonEligibleRdtohAfterRefund().negate())
                .build();
    }

    private static Map<AccountId, AccountYear> accountYears(Closed books, CorporateBookedFlows booked) {
        var earnings = booked.earnings();
        var years = new LinkedHashMap<AccountId, AccountYear>();
        for (var ledger : books.cash()) {
            var id = ledger.account().getId();
            years.put(
                    id,
                    AccountYear.of(ledger, booked.deposited(id), booked.withdrawn(id), earnings)
                            .build());
        }
        for (var ledger : books.investments()) {
            var account = ledger.account();
            var id = account.getId();
            years.put(
                    id,
                    AccountYear.of(ledger, booked.deposited(id), booked.withdrawn(id), earnings)
                            .investments(
                                    account.getInvestments().isEmpty()
                                            ? Map.of()
                                            : ledger.portfolio().holdings())
                            .build());
        }
        for (var loan : books.loans()) {
            var id = loan.account().getId();
            years.put(
                    id,
                    AccountYear.of(loan, booked.loanCredits(id), booked.loanRepayments(id), earnings)
                            .build());
        }
        return years;
    }

    /** An account's income in the year: what it earned in the plan, and before its start as its slips have it. */
    private static TaxableAmounts yearsIncome(AccountEarnings earnings, AccountLedger ledger) {
        var id = ledger.account().getId();
        return earnings.income(id).plus(earnings.beforeStart(id));
    }

    /** The trusts' investments that paid it out of their income (CorporateFlow.FromTrustInvestments), as its slips'. */
    private static List<AccountId> fromTrusts(CorporateBookedFlows booked) {
        return booked.fromTrustInvestments().stream()
                .map(CorporateFlow.FromTrustInvestments::accountId)
                .distinct()
                .toList();
    }

    private static Money investmentIncome(TaxableAmounts income) {
        return income.get(TaxCharacter.INTEREST)
                .plus(income.get(TaxCharacter.TRUST_INCOME))
                .plus(income.get(TaxCharacter.FOREIGN_INCOME))
                .plus(income.get(TaxCharacter.ELIGIBLE_DIVIDEND))
                .plus(income.get(TaxCharacter.NON_ELIGIBLE_DIVIDEND));
    }

    /** A trust's investments' slip's income but its taxable dividends (box 26 and the foreign income). */
    private static Money designatedOutOf(TaxableAmounts income) {
        return investmentIncome(income)
                .minus(income.get(TaxCharacter.ELIGIBLE_DIVIDEND))
                .minus(income.get(TaxCharacter.NON_ELIGIBLE_DIVIDEND));
    }

    private static <T> Money sum(List<T> ledgers, Function<T, Money> amount) {
        return ledgers.stream().map(amount).collect(Money.summing());
    }

    private static @Nullable Money nonNil(Money amount) {
        return amount.isZero() ? null : amount;
    }
}
