package com.jagsits.financial.planning.household.projector;

import static java.util.Collections.unmodifiableMap;
import static java.util.Collections.unmodifiableNavigableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.funding.PoolUse;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import lombok.Builder;

/**
 * What the household's year before drew on the corporations' taxation years still open at its end (a year ending on
 * another day than December 31, begun in it), which the year's own draws on them come after: a taxation year's pools,
 * tiers and cash are used by every dividend of its days, whichever of the household's years paid it (s. 89(14)
 * designates a dividend out of the GRIP of the corporation's taxation year, s. 83(2) elects on its CDA immediately
 * before it). And what it lent and was repaid on the corporations' shareholder loans: a loan's ledger is posted at
 * its corporation's year end, so what it owes in a taxation year open across the household's year end is its ledger
 * as that year began less the repayments of both household years in it.
 *
 * @param dividends       corporationId → its taxation year open past the year before's last day and what that year's
 *                        dividends used and declared of it
 * @param capitalReturned what the corporations returned of the household's capital in the year before, each on its
 *                        day
 * @param loans           shareholder loan → what the year before lent on it and was repaid of it, each on its day
 */
@Builder(toBuilder = true)
record EarlierDraws(
        Map<CorporationId, OnOpenYear> dividends,
        List<HouseholdFlow.CorporateCapitalReturned> capitalReturned,
        Map<AccountId, LoanMoves> loans) {

    /** Nothing drawn before: the plan's first year, and every year where the corporations' years end December 31. */
    static final EarlierDraws NONE = EarlierDraws.builder()
            .dividends(Map.of())
            .capitalReturned(List.of())
            .loans(Map.of())
            .build();

    EarlierDraws {
        dividends = unmodifiableMap(new LinkedHashMap<>(dividends));
        capitalReturned = List.copyOf(capitalReturned);
        loans = Map.copyOf(loans);
    }

    /**
     * A shareholder loan's moves in a household's year.
     *
     * @param lent      what the shareholder lent on each day: the corporation's expenses they paid
     * @param repaid    what it was repaid on each day, every repayment (a SCHEDULED one's too)
     * @param notRepaid what the funding order or a death's call asked of it each day that its corporation couldn't
     *                  repay (LoanSource.notRepaid)
     */
    @Builder(toBuilder = true)
    record LoanMoves(
            NavigableMap<LocalDate, Money> lent,
            NavigableMap<LocalDate, Money> repaid,
            NavigableMap<LocalDate, Money> notRepaid) {
        LoanMoves {
            lent = unmodifiableNavigableMap(new TreeMap<>(lent));
            repaid = unmodifiableNavigableMap(new TreeMap<>(repaid));
            notRepaid = unmodifiableNavigableMap(new TreeMap<>(notRepaid));
        }
    }

    /**
     * A corporation's dividends of one of its taxation years, as far as a household's year paid them.
     *
     * @param use      what they used of its pools, each as typed when paid (the other holders' parts with the
     *                 household's)
     * @param declared what it declared in them: the household's dividends and the other holders' parts
     */
    @Builder(toBuilder = true)
    record OnOpenYear(TaxYear taxYear, PoolUse use, Money declared) {
        OnOpenYear {
            requireNonNull(taxYear);
            requireNonNull(use);
            requireNonNull(declared);
        }
    }

    /** Whether it drew nothing on a taxation year's pools, tiers or cash: its loans' moves aside, read by loan. */
    boolean isEmpty() {
        return dividends.isEmpty() && capitalReturned.isEmpty();
    }

    /** What the year before lent on the loan on the taxation year's days. */
    Money loanLentIn(AccountId loanAccountId, TaxYear taxYear) {
        var moves = loans.get(loanAccountId);
        return moves == null ? Money.ZERO : in(moves.lent(), taxYear);
    }

    /** What the year before repaid of the loan on the taxation year's days. */
    Money loanRepaidIn(AccountId loanAccountId, TaxYear taxYear) {
        var moves = loans.get(loanAccountId);
        return moves == null ? Money.ZERO : in(moves.repaid(), taxYear);
    }

    /** What the year before asked of the loan on the taxation year's days that its corporation couldn't repay. */
    Money loanNotRepaidIn(AccountId loanAccountId, TaxYear taxYear) {
        var moves = loans.get(loanAccountId);
        return moves == null ? Money.ZERO : in(moves.notRepaid(), taxYear);
    }

    /** The amounts dated in the taxation year, added up. */
    static Money in(NavigableMap<LocalDate, Money> byDate, TaxYear taxYear) {
        Money total = Money.ZERO;
        for (var entry : byDate.entrySet()) {
            if (taxYear.contains(entry.getKey())) {
                total = total.plus(entry.getValue());
            }
        }
        return total;
    }

    /** What the year before declared in the corporation's taxation year holding the day; none where it paid none. */
    Money declaredIn(CorporationId corporationId, LocalDate day) {
        var open = dividends.get(corporationId);
        return open != null && open.taxYear().contains(day) ? open.declared() : Money.ZERO;
    }

    /** What the corporation returned of the household's capital in the year before, on the day and after. */
    Money capitalReturnedFrom(CorporationId corporationId, LocalDate from) {
        Money total = Money.ZERO;
        for (var c : capitalReturned) {
            if (c.payerId().equals(corporationId) && !c.date().isBefore(from)) {
                total = total.plus(c.amount());
            }
        }
        return total;
    }
}
