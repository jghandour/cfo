package com.jagsits.financial.planning.corporation.projector;

import static java.util.Collections.unmodifiableSortedMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.corporate.tax.BalanceSheet;
import com.jagsits.financial.corporate.tax.NotionalAccounts;
import com.jagsits.financial.corporate.tax.Opening;
import java.time.LocalDate;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * @param opening next year's return's opening, as the last return gives it with what the plan changes of it since
 *     ({@link NextOpening}): in the first year the plan's, its tax owing due when the plan's date for it says
 * @param precedingYear it had a taxation year before this one: after the plan's first year, else where the plan gives
 *     it an opening; without one, the request gives none (s. 157(1.2): a first year)
 * @param taxInstalmentsDue last year's instalments whose payment day ran past its run, by that day (the plan's first
 *     year: its unpaidInstalments)
 * @param startBalanceSheet the opening's balance sheet, with startNetAssets and startShareholderLoans its net assets and
 *     its shareholders' loans to it then: for {@link #balanceSheet()}
 * @param debtRepaid the principal repaid on its bank debts since the plan's start, which its net assets leave out
 * @param realPropertyCarryingValue carrying value (cost / UCC) of unsold corporate real property at this balance date
 * @param startRealPropertyCarryingValue carrying value (cost / UCC) of corporate real property held at the plan's start
 */
@With
@Builder(toBuilder = true)
record CorporateBalances(
        Money cash,
        Money value,
        Money costBase,
        Opening opening,
        boolean precedingYear,
        SortedMap<LocalDate, Money> remittancesDue,
        SortedMap<LocalDate, Money> taxInstalmentsDue,
        Money payrollTaxOwing,
        @Nullable LocalDate payrollTaxOwingDue,
        Money salariesOwing,
        Money shareholderLoans,
        Money dueFromShareholders,
        BalanceSheet startBalanceSheet,
        Money startNetAssets,
        Money startShareholderLoans,
        AllowanceAssets held,
        AllowanceAssets startHeld,
        Money statedCapitalRemoved,
        Money debtRepaid,
        Money capitalIssued,
        InterCorporateLoanBook.BalanceSheetValues interCorporateLoans,
        InterCorporateLoanBook.BalanceSheetValues startInterCorporateLoans,
        Money realPropertyCarryingValue,
        Money startRealPropertyCarryingValue) {

    static CorporateBalancesBuilder builder() {
        return new CorporateBalancesBuilder()
                .statedCapitalRemoved(Money.ZERO)
                .debtRepaid(Money.ZERO)
                .capitalIssued(Money.ZERO)
                .interCorporateLoans(InterCorporateLoanBook.BalanceSheetValues.ZERO)
                .startInterCorporateLoans(InterCorporateLoanBook.BalanceSheetValues.ZERO)
                .realPropertyCarryingValue(Money.ZERO)
                .startRealPropertyCarryingValue(Money.ZERO);
    }

    CorporateBalances {
        requireNonNull(cash);
        requireNonNull(value);
        requireNonNull(costBase);
        requireNonNull(opening);
        remittancesDue = unmodifiableSortedMap(new TreeMap<>(remittancesDue));
        taxInstalmentsDue = unmodifiableSortedMap(new TreeMap<>(taxInstalmentsDue));
        requireNonNull(payrollTaxOwing);
        requireNonNull(salariesOwing);
        requireNonNull(shareholderLoans);
        requireNonNull(dueFromShareholders);
        requireNonNull(startBalanceSheet);
        requireNonNull(startNetAssets);
        requireNonNull(startShareholderLoans);
        requireNonNull(held);
        requireNonNull(startHeld);
        statedCapitalRemoved = statedCapitalRemoved == null ? Money.ZERO : statedCapitalRemoved;
        debtRepaid = debtRepaid == null ? Money.ZERO : debtRepaid;
        capitalIssued = capitalIssued == null ? Money.ZERO : capitalIssued;
        interCorporateLoans =
                interCorporateLoans == null ? InterCorporateLoanBook.BalanceSheetValues.ZERO : interCorporateLoans;
        startInterCorporateLoans = startInterCorporateLoans == null
                ? InterCorporateLoanBook.BalanceSheetValues.ZERO
                : startInterCorporateLoans;
        realPropertyCarryingValue = realPropertyCarryingValue == null ? Money.ZERO : realPropertyCarryingValue;
        startRealPropertyCarryingValue =
                startRealPropertyCarryingValue == null ? Money.ZERO : startRealPropertyCarryingValue;
    }

    /** The notional accounts the year starts with: the last return's, less last year's eligible dividends and refund. */
    NotionalAccounts notional() {
        return opening.getNotionalAtStart();
    }

    /** The last return's opening as it stands, its notional accounts at the start the year's CDA starts from. */
    Opening lastReturn() {
        return opening;
    }

    /** The request's opening: with its balance sheet now, which Schedule 33 works its taxable capital out from. */
    Opening requestOpening() {
        return opening.withTaxableCapital(Money.ZERO).withBalanceSheet(balanceSheet());
    }

    /** The tax request's opening: none in its first taxation year. */
    @Nullable
    Opening taxRequestOpening() {
        return precedingYear ? requestOpening() : null;
    }

    Money remittancesOwing() {
        return Money.sum(remittancesDue.values());
    }

    Money taxInstalmentsOwing() {
        return Money.sum(taxInstalmentsDue.values());
    }

    /** Its balance sheet now: {@link #balanceSheet(Money, Money, AllowanceAssets, InterCorporateLoanBook.BalanceSheetValues, Money)} with what it has now. */
    BalanceSheet balanceSheet() {
        return balanceSheet(netAssets(), shareholderLoans, held, interCorporateLoans, realPropertyCarryingValue);
    }

    BalanceSheet balanceSheet(
            Money netAssets,
            Money shareholderLoans,
            AllowanceAssets held,
            InterCorporateLoanBook.BalanceSheetValues interCorporate) {
        return balanceSheet(netAssets, shareholderLoans, held, interCorporate, realPropertyCarryingValue);
    }

    /**
     * Its balance sheet with these net assets, shareholders' loans to it, allowance assets held, and corporate real
     * property carrying value, Schedule 33's lines (s. 181.2(3), (4)): the opening's, its retained earnings moved by
     * its income after tax less its dividends since (the change in its net assets, its investments at their value, and
     * its real property carrying value at cost/UCC), its loans and advances (line 108) by what its shareholders and
     * other plan corporations lent it since and less what it repaid on its bank debts (s. 181.2(3)(c), the debts taken
     * as on that line of the opening's, its net assets moved by none of it), its line 111 by unpaid inter-corporate
     * interest over 365 days (s. 181.2(3)(f)), its line 402 by inter-corporate loans lent since (s. 181.2(4)(b)), and
     * lines 401, 403 and 404 by the change in what its investment accounts hold of each (their carrying value at the
     * year end, s. 181.2(4)). The rest stays as the opening has it: the shares of the plan's other corporations it
     * holds aren't among its net assets. Its retained earnings or deficit, and the change in each line its investment
     * accounts move, at the cent, as Schedule 33 has them.
     */
    BalanceSheet balanceSheet(
            Money netAssets,
            Money shareholderLoans,
            AllowanceAssets held,
            InterCorporateLoanBook.BalanceSheetValues interCorporate,
            Money realPropertyCarryingValue) {
        var start = startBalanceSheet;
        Money capitalReduction = start.getCapitalStock().min(statedCapitalRemoved);
        return start.toBuilder()
                .capitalStock(start.getCapitalStock().minus(capitalReduction).plus(capitalIssued))
                .loansAndAdvances(start.getLoansAndAdvances()
                        .plus(shareholderLoans)
                        .minus(startShareholderLoans)
                        .plus(interCorporate.principalPayable())
                        .minus(startInterCorporateLoans.principalPayable())
                        .minus(debtRepaid)
                        .atLeastZero())
                .otherIndebtedness(start.getOtherIndebtedness()
                        .plus(interCorporate.otherIndebtedness())
                        .minus(startInterCorporateLoans.otherIndebtedness())
                        .atLeastZero())
                .loansToOtherCorporations(start.getLoansToOtherCorporations()
                        .plus(interCorporate.principalReceivable())
                        .minus(startInterCorporateLoans.principalReceivable())
                        .atLeastZero())
                .sharesOfOtherCorporations(
                        start.getSharesOfOtherCorporations().plus(held.shares().minus(startHeld.shares())))
                .bondsOfOtherCorporations(start.getBondsOfOtherCorporations()
                        .plus(held.corporateDebt().minus(startHeld.corporateDebt())))
                .financialInstitutionLongTermDebt(start.getFinancialInstitutionLongTermDebt()
                        .plus(held.financialInstitutionDebt().minus(startHeld.financialInstitutionDebt())))
                .build()
                .retaining(startBalanceSheet
                        .getRetainedEarnings()
                        .minus(startBalanceSheet.getDeficit())
                        .plus(netAssets)
                        .minus(startNetAssets)
                        .plus(realPropertyCarryingValue)
                        .minus(startRealPropertyCarryingValue)
                        .plus(debtRepaid)
                        .plus(capitalReduction)
                        .minus(capitalIssued));
    }

    Money netAssets() {
        return cash.plus(value)
                .plus(dueFromShareholders)
                .plus(interCorporateLoans.receivableTotal())
                .minus(opening.lastYearBalance())
                .minus(taxInstalmentsOwing())
                .minus(remittancesOwing())
                .minus(payrollTaxOwing)
                .minus(salariesOwing)
                .minus(shareholderLoans)
                .minus(interCorporateLoans.payableTotal());
    }
}
