package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableList;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.DividendRun;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.funding.FundingChain;
import com.jagsits.financial.planning.household.funding.CorporateFunding;
import com.jagsits.financial.planning.household.funding.CorporateSource;
import com.jagsits.financial.planning.household.funding.ShareholderLoan;
import com.jagsits.financial.planning.household.projector.YearStep.YearContext;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

final class YearSources implements FundingChain.Sources {

    private final AccountMoves books;
    private final Map<FundingSourceId, HouseholdSource> sources = new LinkedHashMap<>();
    private final Map<HouseholdLedger, AccountSource> accountSources = new HashMap<>();
    private final List<AccountSource> accounts = new ArrayList<>();
    private final List<DividendSource> corporations = new ArrayList<>();
    private final List<HouseholdSource> others = new ArrayList<>();

    private final Map<AccountId, LoanSource> loans = new LinkedHashMap<>();

    YearSources(
            Collection<HouseholdLedger> ledgers,
            List<CorporateSource> corporations,
            List<ShareholderLoan> loans,
            List<DebtSource> debts,
            CorporateFunding funding,
            YearContext context,
            AccountMoves books,
            WithholdingTax withholding,
            WithdrawalWithholding withheld,
            FundingTiers dividends,
            Year year,
            EarlierDraws earlier,
            Function<PersonId, HouseholdLedger> cashAccountOf,
            BiFunction<AccountId, LocalDate, @Nullable Money> drawableCap) {
        this.books = books;
        ledgers.forEach(ledger -> {
            AccountId id = ledger.account().getId();
            Function<LocalDate, Money> cap = drawableCap.apply(id, year.atDay(1)) == null
                    ? null
                    : date -> {
                        Money limit = drawableCap.apply(id, date);
                        return limit == null ? ledger.balance().atLeastZero() : limit;
                    };
            var source = new AccountSource(ledger, context, books, withholding, withheld, cap);
            accountSources.put(ledger, source);
            accounts.add(source);
            sources.put(id, source);
        });
        corporations.forEach(c -> {
            var source = new DividendSource(c, dividends, books, cashAccountOf, null);
            this.corporations.add(source);
            sources.put(c.corporationId(), source);
            for (int run = 0; run < c.runs(); run++) {
                var id = DividendRun.builder()
                        .corporationId(c.corporationId())
                        .run(run)
                        .build();
                var drawn = new DividendSource(c, dividends, books, cashAccountOf, id);
                others.add(drawn);
                sources.put(id, drawn);
            }
        });
        var lastDay = Years.lastDay(year);
        var firstDay = year.atDay(1).isBefore(context.timeline().startDate())
                ? context.timeline().startDate()
                : year.atDay(1);
        loans.forEach(loan -> {
            // A corporation whose taxation year is the household's: what its loan owed and what it can repay are the
            // year's, read as it starts. One whose year ends on another day: each its taxation year's, by the day.
            Money owed = funding.loanOwed(loan.loanAccountId(), year);
            var taxYear = funding.taxYearOf(loan.corporationId(), lastDay);
            boolean ofTheYear =
                    taxYear.start().equals(year.atDay(1)) && taxYear.end().equals(lastDay);
            var source = new LoanSource(
                    loan,
                    ofTheYear
                            ? LoanRoom.ofTheYear(
                                    loan, owed, funding.loanRepayable(loan.corporationId(), lastDay), books)
                            : LoanRoom.byTaxationYear(loan, funding, books, earlier, firstDay),
                    books);
            this.loans.put(loan.loanAccountId(), source);
            if (loan.drawn()) {
                others.add(source);
                sources.put(loan.loanAccountId(), source);
            }
        });
        debts.forEach(debt -> {
            others.add(debt);
            sources.put(debt.id(), debt);
        });
    }

    Money minimumsTaxableTo(PersonId personId) {
        Money toCome = Money.ZERO;
        for (var source : accounts) {
            if (source.isTaxableTo(personId)) {
                toCome = toCome.plus(source.minimum());
            }
        }
        return toCome;
    }

    LoanSource loan(AccountId loanAccountId) {
        return getRequired(loans, loanAccountId);
    }

    /** Loan → what was asked of it each day that its corporation couldn't repay (LoanSource.notRepaid). */
    Map<AccountId, NavigableMap<LocalDate, Money>> loansNotRepaid() {
        var notRepaid = new LinkedHashMap<AccountId, NavigableMap<LocalDate, Money>>();
        loans.values().forEach(loan -> {
            if (!loan.notRepaid().isEmpty()) {
                notRepaid.put(loan.loanAccountId(), loan.notRepaid());
            }
        });
        return notRepaid;
    }

    @Override
    public AccountSource cashFlowAccount() {
        return source(books.cashFlowAccount());
    }

    @Override
    public List<AccountSource> accounts() {
        return unmodifiableList(accounts);
    }

    @Override
    public List<HouseholdSource> others() {
        return unmodifiableList(others);
    }

    @Override
    public HouseholdSource source(FundingSourceId id) {
        return findSource(id).orElseThrow(() -> new NoSuchElementException("No account or funding corporation " + id));
    }

    Optional<HouseholdSource> findSource(FundingSourceId id) {
        return Optional.ofNullable(sources.get(id));
    }

    AccountSource source(HouseholdLedger ledger) {
        var source = accountSources.get(ledger);
        if (source == null) {
            throw new NoSuchElementException(
                    "No source for account " + ledger.account().getId());
        }
        return source;
    }

    List<DividendSource> corporations() {
        return List.copyOf(corporations);
    }
}
