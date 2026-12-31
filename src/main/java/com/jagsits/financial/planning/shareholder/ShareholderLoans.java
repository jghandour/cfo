package com.jagsits.financial.planning.shareholder;

import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.account.ShareholderLoanAccount;
import com.jagsits.financial.planning.budget.BudgetProjector.BudgetYear;
import com.jagsits.financial.planning.budget.Payment;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.util.*;
import lombok.Builder;

/**
 * Expenses corporations reimburse: the shareholder who paid one (the owner of the account it was paid from) is credited
 * on their loan account at the corporation's year end (the end of its taxation year holding the expense's day, whatever
 * day its years end on), and a SCHEDULED loan repays each year end's balance, tax-free,
 * to their chequing account (else the cash-flow account) on its repayment date, if it's within the plan. How much is
 * decided as each year starts (the projection's lockstep funding); an ON_DEMAND loan is repaid when the household's
 * funding order draws it. Every loan is called at the shareholder's death: what it owes then is repaid into the same
 * account, and a SCHEDULED date after it for a year end before it repays nothing more. Any repayment after the
 * shareholder's death passes with the debt under the will (ITA s. 70): to the heir(s) in the plan who take it (their
 * chequing account, else the cash-flow account), or out of the household with the estate where no one in the plan does.
 */
public final class ShareholderLoans {
    private final List<Corporation> corporations;
    private final List<Account> accounts;

    private final List<BudgetYear> years;
    private final Timeline timeline;
    private final LifeEvents events;

    public ShareholderLoans(
            List<Corporation> corporations,
            List<Account> accounts,
            List<BudgetYear> years,
            Timeline timeline,
            LifeEvents events) {
        this.corporations = List.copyOf(corporations);
        this.accounts = List.copyOf(accounts);
        this.years = List.copyOf(years);
        this.timeline = timeline;
        this.events = events;
    }

    /**
     * Every scheduled loan's repayment dates within the plan, one per year end of its corporation's from the one before
     * the start (the day before its taxation year holding the start begins), each with that year end's credits: the
     * expenses dated in the taxation year it ends (the opening balance's year end is the one before the start), in date
     * order; none the shareholder's death has called.
     */
    public List<Repayment> scheduled() {
        var credits = new HashMap<AccountId, NavigableMap<LocalDate, Money>>();
        years.forEach(y -> y.payments().forEach(p -> {
            switch (p) {
                case Payment.CorporateExpense c
                when c.reimbursed() ->
                    credits.computeIfAbsent(loanFor(c.paidById(), c.fromAccountId()), _ -> new TreeMap<>())
                            .merge(c.date(), c.amount(), Money::plus);
                case Payment.CorporateExpense _, Payment.Expense _, Payment.CarryingCharge _, Payment.Transfer _ -> {}
            }
        }));
        LocalDate last = Years.lastDay(timeline.getLastYear());
        var repayments = new ArrayList<Repayment>();
        for (var c : corporations) {
            for (var loan : c.shareholderLoans()) {
                var owed = credits.getOrDefault(loan.getId(), Collections.emptyNavigableMap());
                var death = findDeath(loan);
                // The year end before the start, the opening balance's, then each of the plan's taxation years': the
                // year ending on it, none for the one before the start.
                var first = c.taxYearContaining(timeline.startDate());
                TaxYear taxYear = null;
                LocalDate yearEnd = first.start().minusDays(1);
                while (!yearEnd.isAfter(last)) {
                    var due = loan.getRepayment().findDate(yearEnd, timeline.startDate());
                    if (due.isEmpty() || due.get().isAfter(last)) {
                        break;
                    }
                    LocalDate date = due.get();
                    if (death.isEmpty() || !yearEnd.isBefore(death.get()) || !date.isAfter(death.get())) {
                        repayments.add(Repayment.builder()
                                .date(date)
                                .credits(taxYear == null ? loan.getBalance() : in(owed, taxYear))
                                .corporationId(c.getId())
                                .loanAccountId(loan.getId())
                                .recipients(recipients(loan, date))
                                .build());
                    }
                    taxYear = taxYear == null ? first : c.taxYearAfter(taxYear);
                    yearEnd = taxYear.end();
                }
            }
        }
        repayments.sort(comparing(Repayment::date));
        return repayments;
    }

    /** The credits dated in the taxation year, added up. */
    private static Money in(NavigableMap<LocalDate, Money> credits, TaxYear taxYear) {
        return Money.sum(
                credits.subMap(taxYear.start(), true, taxYear.end(), true).values());
    }

    public List<Call> atDeath() {
        var calls = new ArrayList<Call>();
        for (var c : corporations) {
            for (var loan : c.shareholderLoans()) {
                findDeath(loan)
                        .ifPresent(death -> calls.add(Call.builder()
                                .date(death)
                                .corporationId(c.getId())
                                .loanAccountId(loan.getId())
                                .shareholderId(loan.getShareholderId())
                                .to(chequing(accounts, loan.getShareholderId()))
                                .build()));
            }
        }
        calls.sort(comparing(Call::date));
        return calls;
    }

    /**
     * The corporation's loan account for the owner of the account an expense it reimburses was paid from (validation
     * checked there is one).
     */
    private AccountId loanFor(CorporationId corporationId, AccountId paidFrom) {
        var owner = accounts.stream()
                .filter(a -> a.getId().equals(paidFrom))
                .findFirst()
                .flatMap(Account::findOwnerId);
        return owner.flatMap(person -> corporations.stream()
                        .filter(c -> c.getId().equals(corporationId))
                        .findFirst()
                        .flatMap(c -> c.findShareholderLoan(person)))
                .orElseThrow(() -> new NoSuchElementException(
                        "No shareholder loan account in " + corporationId + " for " + paidFrom))
                .getId();
    }

    private Optional<LocalDate> findDeath(ShareholderLoanAccount loan) {
        LocalDate death = events.getDeath(loan.getShareholderId());
        return death.isBefore(timeline.startDate()) || death.isAfter(Years.lastDay(timeline.getLastYear()))
                ? Optional.empty()
                : Optional.of(death);
    }

    /**
     * Who receives a repayment on {@code date}: the shareholder while alive; after their death, the heir(s) who take
     * the debt under the will (ITA s. 70(6): their surviving spouse, followed if they die before {@code date} too; else
     * the living estate heirs in the plan), each to their chequing account (else the cash-flow account); empty where
     * the estate leaves the household so the repayment leaves with it.
     */
    private List<AccountId> recipients(ShareholderLoanAccount loan, LocalDate date) {
        return holdersOn(loan.getShareholderId(), date).stream()
                .map(person -> chequing(accounts, person))
                .toList();
    }

    private List<PersonId> holdersOn(PersonId holder, LocalDate date) {
        LocalDate death = events.getDeath(holder);
        if (!date.isAfter(death)) {
            return List.of(holder);
        }
        var spouse = events.findHeir(holder);
        if (spouse.isPresent()) {
            return holdersOn(spouse.get(), date);
        }
        return events.estateHeirs(holder).stream()
                .flatMap(heir -> holdersOn(heir, date).stream())
                .toList();
    }

    static AccountId chequing(List<Account> accounts, PersonId personId) {
        return CashAccount.find(
                        accounts,
                        cash -> cash.isChequing()
                                && (personId.equals(cash.getOwnerId()) || personId.equals(cash.getCoOwnerId())))
                .map(Account::getId)
                .orElseGet(() -> CashAccount.getCashFlowAccount(accounts).getId());
    }

    /**
     * One date a SCHEDULED loan repays on.
     *
     * @param credits    what its year end added to the loan; with what earlier dates couldn't repay, what's due
     * @param recipients the account(s) paid into (divided equally); empty where the repayment leaves the household
     *                   with the estate
     */
    @Builder(toBuilder = true)
    public record Repayment(
            LocalDate date,
            Money credits,
            CorporationId corporationId,
            AccountId loanAccountId,
            List<AccountId> recipients) {

        public Repayment {
            requireNonNull(date);
            requireNonNull(credits);
            requireNonNull(corporationId);
            requireNonNull(loanAccountId);
            recipients = List.copyOf(recipients);
        }
    }

    /**
     * A loan called at its shareholder's death.
     *
     * @param to the shareholder's account it's paid into
     */
    @Builder(toBuilder = true)
    public record Call(
            LocalDate date,
            CorporationId corporationId,
            AccountId loanAccountId,
            PersonId shareholderId,
            AccountId to) {

        public Call {
            requireNonNull(date);
            requireNonNull(corporationId);
            requireNonNull(loanAccountId);
            requireNonNull(shareholderId);
            requireNonNull(to);
        }
    }
}
