package com.jagsits.financial.planning.account;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.InvestmentId;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.investment.DistributionHandling;
import com.jagsits.financial.planning.investment.Distributions;
import com.jagsits.financial.planning.investment.Portfolio;
import com.jagsits.financial.planning.investment.SlipsBeforeStart;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** The household's ledger adds what only people's accounts have ({@code personal.household.HouseholdLedger}). */
public class AccountLedger {

    private Account account;
    /**
     * A NON_REGISTERED account's holdings (its listed investments, or the account as one holding); another account's
     * listed investments. Empty for an account that grows at one return.
     */
    private final @Nullable Portfolio portfolio;

    private Money balance;

    private Money opening = Money.ZERO;

    protected AccountLedger(Account account) {
        this.account = account;
        this.portfolio = portfolioOf(account);
        this.balance = account.getBalance();
    }

    private AccountLedger(AccountLedger other) {
        account = other.account;
        portfolio = other.portfolio == null ? null : other.portfolio.copy();
        balance = other.balance;
        opening = other.opening;
    }

    public static AccountLedger of(Account account) {
        var ledger = new AccountLedger(account);
        ledger.startYear();
        return ledger;
    }

    /** Runs forward on its own (a corporation's year runs again when its tax changes). */
    public AccountLedger copy() {
        return new AccountLedger(this);
    }

    protected void restoreFrom(AccountLedger other) {
        account = other.account;
        balance = other.balance;
        opening = other.opening;
        if (portfolio != null) {
            portfolio.restoreFrom(requireNonNull(other.portfolio));
        }
    }

    private static @Nullable Portfolio portfolioOf(Account account) {
        return account.findHoldings()
                .flatMap(holdings -> holdings.findPortfolio(
                        InvestmentId.of(account.getId().value()),
                        account.taxesGains(),
                        account.distributionHandling() == DistributionHandling.TO_CASH))
                .orElse(null);
    }

    public void startYear() {
        opening = balance();
    }

    public Account account() {
        return account;
    }

    protected void replaceAccount(Account account) {
        this.account = account;
    }

    public Optional<Portfolio> findPortfolio() {
        return Optional.ofNullable(portfolio);
    }

    public Portfolio portfolio() {
        return findPortfolio()
                .orElseThrow(() -> new IllegalStateException("Account " + account.getId() + " has no holdings"));
    }

    public Money balance() {
        return portfolio != null ? portfolio.value() : balance;
    }

    public Money opening() {
        return opening;
    }

    /** From a portfolio, each dollar carries its share of the cost base and the rest is a realized gain. */
    public Money debit(Money amount) {
        Money gain = Money.ZERO;
        if (portfolio == null) {
            balance = balance.minus(amount);
        } else if (amount.isPositive()) {
            gain = portfolio.withdraw(amount);
        }
        return gain;
    }

    public void credit(Money amount) {
        if (portfolio == null) {
            balance = balance.plus(amount);
        } else {
            portfolio.deposit(amount);
        }
    }

    void payOut(Money amount) {
        portfolio().payOut(amount);
    }

    /**
     * What it earned in the plan's start year before the start ({@code yearStart} to {@code start}, its balance and
     * holdings now the opening): the year's slips so far as entered, or none entered, what its opening holdings' yields
     * (a cash account's interest) pay over that span at the plan's returns, as the run pays them, no sale made and no
     * growth realized; nothing in it moves. Empty: an account whose income isn't taxed, or nothing earned.
     */
    public Optional<SlipsBeforeStart> slipsBeforeStart(LocalDate yearStart, LocalDate start, Market market) {
        var entered = account.findSlipsBeforeStart();
        if (entered.isPresent() || !account.taxesIncome()) {
            return entered.filter(SlipsBeforeStart::any);
        }
        var earned = copy().grow(yearStart, start, account.distributionHandling(), market);
        return Optional.of(SlipsBeforeStart.earned(earned)).filter(SlipsBeforeStart::any);
    }

    /**
     * Returns what it paid: what the holdings distributed, or a cash account's interest (negative at a negative
     * return).
     */
    Distributions grow(LocalDate from, LocalDate to, DistributionHandling handling, Market market) {
        if (portfolio != null) {
            return portfolio.grow(from, to, market, handling);
        }
        Rate annualReturn = account.getAnnualReturnRate();
        if (!account.paysInterest()) {
            if (!annualReturn.isZero()) {
                // At 0% nothing changes: multiplying by 1 at DECIMAL64 would round away a long balance's last digits.
                // Its value at the period's price, at the cent, as its statement books it.
                balance = balance.times(market.growth(annualReturn, from, to))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            }
            return Distributions.NONE;
        }
        // Its interest is paid at the cent, as the bank's slip reports it.
        Money interest =
                CashInterest.grown(balance, annualReturn, from, to, market).minus(balance);
        balance = balance.plus(interest);
        return !interest.isZero() ? Distributions.builder().interest(interest).build() : Distributions.NONE;
    }
}
