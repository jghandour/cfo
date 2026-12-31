package com.jagsits.financial.planning.debt;

import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.DebtId;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Live state for a revolving credit facility (LOC, PLOC, or HELOC) simulated inside the household or corporate year
 * run: dynamic borrowing draws, prime+spread interest accrual/capitalization, floating LTV caps, and PLOC margin-call
 * math.
 */
public final class RevolvingFacility {

    /** OSFI Guideline B-20 combined mortgage + HELOC LTV limit. */
    public static final Rate OSFI_COMBINED_LTV = Rate.of("0.80");

    private final DebtTerms debt;
    private final @Nullable Rate primeRate;
    private final LocalDate scheduleStart;
    private final List<DebtTerms.Renewal> renewals;
    private final int paymentsPerYear;

    private Money balance;
    private boolean active;
    private boolean closed;
    private int nextAnniversaryYears;

    private Money openingYear = Money.ZERO;
    private Money borrowedYear = Money.ZERO;
    private Money interestPaidYear = Money.ZERO;
    private Money interestCapitalizedYear = Money.ZERO;
    private Money principalPaidYear = Money.ZERO;
    private Money marginCallPaidYear = Money.ZERO;
    private Money totalPaidYear = Money.ZERO;

    public RevolvingFacility(DebtTerms debt, @Nullable Rate primeRate, LocalDate scheduleStart, LocalDate planStart) {
        this.debt = requireNonNull(debt);
        this.primeRate = primeRate;
        this.scheduleStart = requireNonNull(scheduleStart);
        this.renewals = debt.getRenewals().stream()
                .sorted(comparing(DebtTerms.Renewal::getDate))
                .toList();
        this.paymentsPerYear = debt.getFrequency().getPaymentsPerYear();
        this.active = !scheduleStart.isAfter(planStart);
        this.balance = active ? debt.getBalance() : Money.ZERO;
        this.nextAnniversaryYears = firstAnniversaryYears(scheduleStart, planStart);
    }

    /** First positive anniversary year count {@code k} where {@code scheduleStart.plusYears(k)} is on or after {@code planStart}. */
    static int firstAnniversaryYears(LocalDate scheduleStart, LocalDate planStart) {
        int years = 1;
        while (scheduleStart.plusYears(years).isBefore(planStart)) {
            years++;
        }
        return years;
    }

    private RevolvingFacility(RevolvingFacility other) {
        this.debt = other.debt;
        this.primeRate = other.primeRate;
        this.scheduleStart = other.scheduleStart;
        this.renewals = other.renewals;
        this.paymentsPerYear = other.paymentsPerYear;
        this.balance = other.balance;
        this.active = other.active;
        this.closed = other.closed;
        this.nextAnniversaryYears = other.nextAnniversaryYears;
        this.openingYear = other.openingYear;
        this.borrowedYear = other.borrowedYear;
        this.interestPaidYear = other.interestPaidYear;
        this.interestCapitalizedYear = other.interestCapitalizedYear;
        this.principalPaidYear = other.principalPaidYear;
        this.marginCallPaidYear = other.marginCallPaidYear;
        this.totalPaidYear = other.totalPaidYear;
    }

    public RevolvingFacility copy() {
        return new RevolvingFacility(this);
    }

    /** Restores this facility's mutable state in-place from a prior {@link #copy()}. */
    public void restoreFrom(RevolvingFacility other) {
        this.balance = other.balance;
        this.active = other.active;
        this.closed = other.closed;
        this.nextAnniversaryYears = other.nextAnniversaryYears;
        this.openingYear = other.openingYear;
        this.borrowedYear = other.borrowedYear;
        this.interestPaidYear = other.interestPaidYear;
        this.interestCapitalizedYear = other.interestCapitalizedYear;
        this.principalPaidYear = other.principalPaidYear;
        this.marginCallPaidYear = other.marginCallPaidYear;
        this.totalPaidYear = other.totalPaidYear;
    }

    /**
     * Whether a debt must run dynamically inside the simulation (rather than pre-projected in
     * {@link DefaultDebtProjector}): listed as a drawdown source, capitalizing interest, or a PLOC with an LTV cap
     * (subject to margin calls in downturns).
     */
    public static boolean isDynamic(DebtTerms debt, boolean drawnDynamically) {
        if (drawnDynamically) {
            return true;
        }
        if (!debt.getType().isRevolving()) {
            return false;
        }
        return debt.isCapitalizeInterest()
                || (debt.getType() == Debt.Type.PORTFOLIO_LINE_OF_CREDIT
                        && debt.findMaxLtvRate().isPresent());
    }

    public DebtId id() {
        return debt.getId();
    }

    public DebtTerms terms() {
        return debt;
    }

    public LocalDate scheduleStart() {
        return scheduleStart;
    }

    public Money balance() {
        return balance;
    }

    public boolean isClosed() {
        return closed;
    }

    public void close() {
        closed = true;
    }

    public void startYear(Year year, LocalDate planStart) {
        LocalDate yearStart = year.atDay(1).isBefore(planStart) ? planStart : year.atDay(1);
        activateIfDue(yearStart);
        openingYear = balance;
        borrowedYear = Money.ZERO;
        interestPaidYear = Money.ZERO;
        interestCapitalizedYear = Money.ZERO;
        principalPaidYear = Money.ZERO;
        marginCallPaidYear = Money.ZERO;
        totalPaidYear = Money.ZERO;
    }

    public void activateIfDue(LocalDate date) {
        if (!active && !closed && !date.isBefore(scheduleStart)) {
            active = true;
            balance = debt.getBalance();
        }
    }

    /** Scheduled payment dates for this facility in {@code year}, from {@code planStart} through {@code lastDay}. */
    public List<LocalDate> paymentDates(Year year, LocalDate planStart, LocalDate lastDay) {
        if (closed) {
            return List.of();
        }
        LocalDate yearEnd = year.atMonth(12).atEndOfMonth();
        LocalDate end = lastDay.isBefore(yearEnd) ? lastDay : yearEnd;
        LocalDate from = year.atDay(1).isBefore(planStart) ? planStart : year.atDay(1);
        return debt.getFrequency().paymentDates(scheduleStart, from, end);
    }

    public Rate effectiveRateOn(LocalDate date) {
        Rate rate = debt.effectiveRate(primeRate);
        for (var renewal : renewals) {
            if (!renewal.getDate().isAfter(date)) {
                rate = renewal.getInterestRate();
            } else {
                break;
            }
        }
        return rate;
    }

    /**
     * Maximum permitted balance given current collateral value and (for a HELOC) other debt secured on the same
     * property.
     */
    public Money maxBorrowingLimit(@Nullable Money collateralValue, Money otherPropertyDebt) {
        if (!active || closed) {
            return Money.ZERO;
        }
        @Nullable Money limit = debt.findCreditLimit().orElse(null);
        var type = debt.getType();
        if (type == Debt.Type.PORTFOLIO_LINE_OF_CREDIT) {
            var maxLtv = debt.findMaxLtvRate().orElse(null);
            if (maxLtv != null) {
                Money value = collateralValue == null ? Money.ZERO : collateralValue.atLeastZero();
                Money ltvCap = value.times(maxLtv).toMoney(Precision.CENTS, RoundingMode.DOWN);
                limit = limit == null ? ltvCap : limit.min(ltvCap);
            }
        } else if (type == Debt.Type.HELOC) {
            var maxLtv = debt.findMaxLtvRate().orElse(null);
            if (maxLtv != null) {
                Money value = collateralValue == null ? Money.ZERO : collateralValue.atLeastZero();
                Money ltvCap = value.times(maxLtv).toMoney(Precision.CENTS, RoundingMode.DOWN);
                Rate combinedRate = debt.findCombinedMaxLtvRate()
                        .orElse(maxLtv.compareTo(OSFI_COMBINED_LTV) > 0 ? maxLtv : OSFI_COMBINED_LTV);
                Money combinedCap = value.times(combinedRate)
                        .toMoney(Precision.CENTS, RoundingMode.DOWN)
                        .minus(otherPropertyDebt.atLeastZero())
                        .atLeastZero();
                Money propertyCap = ltvCap.min(combinedCap);
                limit = limit == null ? propertyCap : limit.min(propertyCap);
            }
        }
        return limit == null ? Money.ZERO : limit.atLeastZero();
    }

    public Money availableCredit(LocalDate date, @Nullable Money collateralValue, Money otherPropertyDebt) {
        activateIfDue(date);
        if (!active || closed) {
            return Money.ZERO;
        }
        return maxBorrowingLimit(collateralValue, otherPropertyDebt)
                .minus(balance)
                .atLeastZero();
    }

    /** Draws up to {@code requested} within available credit, returning the amount drawn. */
    public Money draw(LocalDate date, Money requested, @Nullable Money collateralValue, Money otherPropertyDebt) {
        Money available = availableCredit(date, collateralValue, otherPropertyDebt);
        Money taken = requested.atLeastZero().min(available);
        if (taken.isPositive()) {
            balance = balance.plus(taken);
            borrowedYear = borrowedYear.plus(taken);
        }
        return taken;
    }

    /**
     * Maximum freely withdrawable from a PLOC's pledged account without breaching {@code maxLtvRate}.
     */
    public Money pledgedAccountDrawableCap(Money accountValue) {
        if (closed || !balance.isPositive() || debt.getType() != Debt.Type.PORTFOLIO_LINE_OF_CREDIT) {
            return accountValue.atLeastZero();
        }
        var maxLtv = debt.findMaxLtvRate().orElse(null);
        if (maxLtv == null || !maxLtv.isPositive()) {
            return accountValue.atLeastZero();
        }
        Money minCollateral = balance.dividedBy(maxLtv.value()).toMoney(Precision.CENTS, RoundingMode.UP);
        return accountValue.minus(minCollateral).atLeastZero();
    }

    /**
     * External cash needed to cure a PLOC margin call back to {@code maintenanceLtvRate} (defaults to
     * {@code maxLtvRate}), or {@link Money#ZERO} when no margin call is triggered.
     */
    public Money marginCallCashNeeded(Money accountValue) {
        if (closed || !balance.isPositive() || debt.getType() != Debt.Type.PORTFOLIO_LINE_OF_CREDIT) {
            return Money.ZERO;
        }
        Rate maintenance = maintenanceLtv();
        if (maintenance == null) {
            return Money.ZERO;
        }
        Money allowed = accountValue.atLeastZero().times(maintenance).toMoney(Precision.CENTS, RoundingMode.DOWN);
        return balance.minus(allowed).atLeastZero();
    }

    /**
     * Gross forced sale from the pledged account needed to cure remaining excess back to {@code maintenanceLtvRate},
     * accounting for selling collateral reducing both loan balance and collateral value: {@code S = (B - L*V) / (1 - L)}.
     */
    public Money marginCallSaleNeeded(Money accountValue) {
        Money excess = marginCallCashNeeded(accountValue);
        if (!excess.isPositive()) {
            return Money.ZERO;
        }
        Rate maintenance = maintenanceLtv();
        if (maintenance == null) {
            return Money.ZERO;
        }
        Money value = accountValue.atLeastZero();
        if (maintenance.compareTo(Rate.ONE) >= 0) {
            return balance.min(value);
        }
        BigDecimal oneMinusL = BigDecimal.ONE.subtract(maintenance.value());
        Money needed = excess.dividedBy(oneMinusL).toMoney(Precision.CENTS, RoundingMode.UP);
        return needed.min(value).min(balance);
    }

    private @Nullable Rate maintenanceLtv() {
        return debt.findMaintenanceLtvRate().orElse(debt.findMaxLtvRate().orElse(null));
    }

    public void recordMarginCallPayment(Money amount) {
        Money applied = amount.atLeastZero().min(balance);
        if (applied.isPositive()) {
            balance = balance.minus(applied);
            marginCallPaidYear = marginCallPaidYear.plus(applied);
            principalPaidYear = principalPaidYear.plus(applied);
            totalPaidYear = totalPaidYear.plus(applied);
        }
    }

    /**
     * Accrues one payment period's interest (capitalizing up to available credit when {@code capitalizeInterest} is
     * true) and returns the cash payment still due this period (interest and principal).
     */
    public PeriodDue accruePeriod(LocalDate date, @Nullable Money collateralValue, Money otherPropertyDebt) {
        activateIfDue(date);
        if (closed || !balance.isPositive()) {
            return PeriodDue.NONE;
        }
        Rate annual = effectiveRateOn(date);
        BigDecimal periodRate = annual.value().divide(BigDecimal.valueOf(paymentsPerYear), MathContext.DECIMAL128);
        Money interest = balance.times(periodRate).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        if (debt.isCapitalizeInterest()) {
            Money room = availableCredit(date, collateralValue, otherPropertyDebt);
            Money cap = interest.min(room);
            if (cap.isPositive()) {
                balance = balance.plus(cap);
                interestCapitalizedYear = interestCapitalizedYear.plus(cap);
            }
            Money cashInterest = interest.minus(cap);
            return PeriodDue.builder()
                    .interestDue(cashInterest)
                    .principalDue(Money.ZERO)
                    .build();
        }
        @Nullable Money scheduled = debt.findPayment().orElse(null);
        if (scheduled == null) {
            return PeriodDue.builder()
                    .interestDue(interest)
                    .principalDue(Money.ZERO)
                    .build();
        }
        Money totalOwed = balance.plus(interest);
        if (scheduled.compareTo(totalOwed) >= 0) {
            return PeriodDue.builder()
                    .interestDue(interest)
                    .principalDue(balance)
                    .build();
        }
        if (scheduled.compareTo(interest) >= 0) {
            return PeriodDue.builder()
                    .interestDue(interest)
                    .principalDue(scheduled.minus(interest))
                    .build();
        }
        // Scheduled payment is less than period interest: unpaid interest capitalizes onto balance.
        Money unpaidInterest = interest.minus(scheduled);
        balance = balance.plus(unpaidInterest);
        interestCapitalizedYear = interestCapitalizedYear.plus(unpaidInterest);
        return PeriodDue.builder()
                .interestDue(scheduled)
                .principalDue(Money.ZERO)
                .build();
    }

    /** Records what was actually funded toward {@code due}, returning interest paid and principal paid. */
    public AppliedPayment recordPayment(Money funded, PeriodDue due) {
        Money applied = funded.atLeastZero();
        Money interestPaid = applied.min(due.interestDue());
        Money principalPaid =
                applied.minus(interestPaid).min(due.principalDue()).min(balance);
        Money totalPaid = interestPaid.plus(principalPaid);
        balance = balance.minus(principalPaid);
        interestPaidYear = interestPaidYear.plus(interestPaid);
        principalPaidYear = principalPaidYear.plus(principalPaid);
        totalPaidYear = totalPaidYear.plus(totalPaid);
        return AppliedPayment.builder()
                .interestPaid(interestPaid)
                .principalPaid(principalPaid)
                .totalPaid(totalPaid)
                .build();
    }

    /** Annual lump-sum prepayment due on or before {@code date} (at most current balance). */
    public Money annualPrepaymentDue(LocalDate date, LocalDate lastDay) {
        Money annual = debt.getAnnualPrepayment();
        if (closed || !annual.isPositive() || !balance.isPositive()) {
            return Money.ZERO;
        }
        LocalDate anniversary = scheduleStart.plusYears(nextAnniversaryYears);
        if (!anniversary.isAfter(date) && !anniversary.isAfter(lastDay)) {
            nextAnniversaryYears++;
            return balance.min(annual);
        }
        return Money.ZERO;
    }

    public void recordPrincipalPayment(Money amount) {
        Money applied = amount.atLeastZero().min(balance);
        if (applied.isPositive()) {
            balance = balance.minus(applied);
            principalPaidYear = principalPaidYear.plus(applied);
            totalPaidYear = totalPaidYear.plus(applied);
        }
    }

    /** Pays off up to {@code amount} (e.g. at property sale, corporate closing, or death). */
    public Money payoff(Money amount) {
        Money applied = amount.atLeastZero().min(balance);
        if (applied.isPositive()) {
            balance = balance.minus(applied);
            principalPaidYear = principalPaidYear.plus(applied);
            totalPaidYear = totalPaidYear.plus(applied);
        }
        return applied;
    }

    /** Reduces balance without booking a cash payment (e.g. debt taken off a leaving estate's after-tax estate). */
    public void settleOffEstate(Money amount) {
        balance = balance.minus(amount.atLeastZero().min(balance));
    }

    public DebtYear closeYear(LocalDate yearEnd, @Nullable Money collateralValue, Money otherPropertyDebt) {
        @Nullable Rate ltv = null;
        if ((debt.getType() == Debt.Type.PORTFOLIO_LINE_OF_CREDIT || debt.getType() == Debt.Type.HELOC)
                && collateralValue != null
                && collateralValue.isPositive()) {
            ltv = Rate.of(Ratio.of(balance, collateralValue));
        }
        Money avail = closed ? Money.ZERO : availableCredit(yearEnd, collateralValue, otherPropertyDebt);
        return DebtYear.builder()
                .openingBalance(openingYear)
                .borrowed(borrowedYear)
                .interestPaid(interestPaidYear)
                .interestCapitalized(interestCapitalizedYear)
                .principalPaid(principalPaidYear)
                .marginCallPaid(marginCallPaidYear)
                .totalPaid(totalPaidYear)
                .closingBalance(balance)
                .closingLtvRate(ltv)
                .availableCredit(avail)
                .build();
    }

    @Builder(toBuilder = true)
    public record PeriodDue(Money interestDue, Money principalDue) {

        public static final PeriodDue NONE = PeriodDue.builder()
                .interestDue(Money.ZERO)
                .principalDue(Money.ZERO)
                .build();

        public PeriodDue {
            requireNonNull(interestDue);
            requireNonNull(principalDue);
        }

        public Money total() {
            return interestDue.plus(principalDue);
        }
    }

    @Builder(toBuilder = true)
    public record AppliedPayment(Money interestPaid, Money principalPaid, Money totalPaid) {

        public AppliedPayment {
            requireNonNull(interestPaid);
            requireNonNull(principalPaid);
            requireNonNull(totalPaid);
        }
    }
}
