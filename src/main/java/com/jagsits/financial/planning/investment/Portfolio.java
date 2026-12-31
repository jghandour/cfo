package com.jagsits.financial.planning.investment;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.InvestmentId;
import com.jagsits.financial.planning.common.Market;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.ObjIntConsumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/** Pure arithmetic; the owner taxes what it reports. */
public final class Portfolio implements PooledHoldings {

    private final List<Investment> investments;
    private final TradingRule trades;
    /**
     * Each holding's return, read once (its getter goes through an Optional, on every growth step).
     */
    private final Rate[] returns;

    private final boolean[] cash;
    private final int cashIndex;

    private final Money[] values;
    private final Money[] costBases;
    private final Money[] owed;
    /**
     * Of each holding's units, the share that is the similar fund a harvest switched into, a different property from
     * the security the holding names (docs/model/projection.md), and those units' cost base; none until a harvest.
     */
    private final Rate[] switched;

    private final Money[] switchedCost;
    /** What the last growth's return of capital took past each holding's cost base (s. 40(3)). */
    private final Money[] returnOfCapitalGains;
    /** The taxable dividends each holding paid in the last growth (eligible and other), for s. 112(3). */
    private final Money[] taxableDividends;
    /** Of them, the eligible dividends (s. 89(1)), each type designated apart (s. 104(19)). */
    private final Money[] eligibleDividends;
    /** The cash distributions reinvested into each holding in the last growth (DRIP). */
    private final Money[] reinvested;
    /**
     * The values' sum, read on every balance (an offer asks three times): summed again whenever a value changes.
     */
    private @Planner Money value;

    private final boolean holdsSecurities;

    public Portfolio(List<Investment> investments) {
        this(investments, new ByValueRule());
    }

    Portfolio(List<Investment> investments, TradingRule trades) {
        this.investments = List.copyOf(investments);
        this.trades = trades;
        values = new Money[this.investments.size()];
        costBases = new Money[this.investments.size()];
        owed = new Money[this.investments.size()];
        switched = new Rate[this.investments.size()];
        switchedCost = new Money[this.investments.size()];
        returnOfCapitalGains = new Money[this.investments.size()];
        taxableDividends = new Money[this.investments.size()];
        eligibleDividends = new Money[this.investments.size()];
        reinvested = new Money[this.investments.size()];
        returns = new Rate[this.investments.size()];
        cash = new boolean[this.investments.size()];
        int firstCash = -1;
        for (int i = 0; i < values.length; i++) {
            var investment = this.investments.get(i);
            values[i] = investment.getBalance();
            cash[i] = investment.isCash();
            if (cash[i] && firstCash < 0) {
                firstCash = i;
            }
            costBases[i] = cash[i] ? values[i] : investment.getAdjustedCostBase();
            owed[i] = Money.ZERO;
            switched[i] = Rate.ZERO;
            switchedCost[i] = Money.ZERO;
            returnOfCapitalGains[i] = Money.ZERO;
            taxableDividends[i] = Money.ZERO;
            eligibleDividends[i] = Money.ZERO;
            reinvested[i] = Money.ZERO;
            returns[i] = investment.getAnnualReturnRate();
        }
        cashIndex = firstCash;
        summed();
        holdsSecurities =
                this.investments.stream().anyMatch(i -> i.findSecurity().isPresent());
    }

    private Portfolio(Portfolio other) {
        investments = other.investments;
        trades = other.trades;
        returns = other.returns;
        cash = other.cash;
        cashIndex = other.cashIndex;
        values = other.values.clone();
        costBases = other.costBases.clone();
        owed = other.owed.clone();
        switched = other.switched.clone();
        switchedCost = other.switchedCost.clone();
        returnOfCapitalGains = other.returnOfCapitalGains.clone();
        taxableDividends = other.taxableDividends.clone();
        eligibleDividends = other.eligibleDividends.clone();
        reinvested = other.reinvested.clone();
        value = other.value;
        holdsSecurities = other.holdsSecurities;
    }

    public Portfolio copy() {
        return new Portfolio(this);
    }

    /** Restores this portfolio's mutable state in-place from a prior {@link #copy()}. */
    public void restoreFrom(Portfolio other) {
        System.arraycopy(other.values, 0, values, 0, values.length);
        System.arraycopy(other.costBases, 0, costBases, 0, costBases.length);
        System.arraycopy(other.owed, 0, owed, 0, owed.length);
        System.arraycopy(other.switched, 0, switched, 0, switched.length);
        System.arraycopy(other.switchedCost, 0, switchedCost, 0, switchedCost.length);
        System.arraycopy(other.returnOfCapitalGains, 0, returnOfCapitalGains, 0, returnOfCapitalGains.length);
        System.arraycopy(other.taxableDividends, 0, taxableDividends, 0, taxableDividends.length);
        System.arraycopy(other.eligibleDividends, 0, eligibleDividends, 0, eligibleDividends.length);
        System.arraycopy(other.reinvested, 0, reinvested, 0, reinvested.length);
        value = other.value;
    }

    /**
     * What a withdrawal took out of this, the portfolio before it, to leave {@code after}: each holding's value and cost
     * base the difference, as holdings of their own.
     */
    public Portfolio takenOut(Portfolio after) {
        var out = new Portfolio(this);
        for (int i = 0; i < values.length; i++) {
            out.values[i] = values[i].minus(after.values[i]);
            out.costBases[i] = costBases[i].minus(after.costBases[i]);
            out.switchedCost[i] = switchedCost[i].minus(after.switchedCost[i]);
            out.owed[i] = Money.ZERO;
            out.returnOfCapitalGains[i] = Money.ZERO;
            out.taxableDividends[i] = Money.ZERO;
            out.eligibleDividends[i] = Money.ZERO;
            out.reinvested[i] = Money.ZERO;
        }
        out.summed();
        return out;
    }

    /** That share of each holding (its value and cost base), as holdings of their own. */
    public Portfolio share(Rate share) {
        var part = new Portfolio(this);
        for (int i = 0; i < values.length; i++) {
            part.values[i] = values[i].times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            part.costBases[i] = costBases[i].times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            part.switchedCost[i] = switchedCost[i].times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            part.owed[i] = owed[i].times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            part.returnOfCapitalGains[i] =
                    returnOfCapitalGains[i].times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            part.taxableDividends[i] = taxableDividends[i].times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            part.eligibleDividends[i] =
                    eligibleDividends[i].times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            part.reinvested[i] = reinvested[i].times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }
        part.summed();
        return part;
    }

    /**
     * These holdings and another's together, by this one's trading rule: a holding both have (the same investment) is
     * one, its value and cost base added.
     */
    public Portfolio plus(Portfolio other) {
        var combined = new ArrayList<>(investments);
        for (var investment : other.investments) {
            if (indexOf(combined, investment.getId()) < 0) {
                combined.add(investment);
            }
        }
        var sum = new Portfolio(combined, trades);
        for (int i = 0; i < sum.values.length; i++) {
            sum.values[i] = Money.ZERO;
            sum.costBases[i] = Money.ZERO;
        }
        sum.add(this);
        sum.add(other);
        sum.summed();
        return sum;
    }

    private void add(Portfolio part) {
        for (int i = 0; i < part.values.length; i++) {
            int j = indexOf(investments, part.investments.get(i).getId());
            Money whole = values[j].plus(part.values[i]);
            if (whole.isPositive() && (switched[j].isPositive() || part.switched[i].isPositive())) {
                Money switchedValue = values[j]
                        .times(switched[j])
                        .plus(part.values[i].times(part.switched[i]))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                switched[j] = switchedValue.shareOf(whole);
            } else {
                switched[j] = Rate.ZERO;
            }
            values[j] = whole;
            costBases[j] = costBases[j].plus(part.costBases[i]);
            switchedCost[j] = switchedCost[j].plus(part.switchedCost[i]);
            owed[j] = owed[j].plus(part.owed[i]);
            returnOfCapitalGains[j] = returnOfCapitalGains[j].plus(part.returnOfCapitalGains[i]);
            taxableDividends[j] = taxableDividends[j].plus(part.taxableDividends[i]);
            eligibleDividends[j] = eligibleDividends[j].plus(part.eligibleDividends[i]);
            reinvested[j] = reinvested[j].plus(part.reinvested[i]);
        }
    }

    private static int indexOf(List<Investment> investments, InvestmentId id) {
        for (int i = 0; i < investments.size(); i++) {
            if (investments.get(i).getId().equals(id)) {
                return i;
            }
        }
        return -1;
    }

    public boolean isEmpty() {
        return values.length == 0;
    }

    public Money value() {
        return value;
    }

    public Money costBase() {
        return sum(costBases);
    }

    /**
     * The handling says what the distributions do to the cost base (paid out, they stay in the value until
     * {@link #payOut}).
     */
    public Distributions grow(LocalDate from, LocalDate to, Market market, DistributionHandling handling) {
        var total = Distributions.NONE;
        Money toCash = Money.ZERO;
        Arrays.fill(returnOfCapitalGains, Money.ZERO);
        Arrays.fill(taxableDividends, Money.ZERO);
        Arrays.fill(eligibleDividends, Money.ZERO);
        Arrays.fill(reinvested, Money.ZERO);
        for (int i = 0; i < values.length; i++) {
            var h = investments.get(i);
            Money value = values[i];
            if (!value.isPositive()) {
                continue;
            }
            Rate annualReturn = returns[i];
            if (cash[i]) {
                if (!annualReturn.isZero() && to.isAfter(from)) {
                    Money after = value.times(market.interest(annualReturn, from, to))
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                    Money interest = after.minus(value);
                    values[i] = after;
                    costBases[i] = after;
                    if (!interest.isZero()) {
                        var interestDist =
                                Distributions.builder().interest(interest).build();
                        if (!handling.movesToCash()) {
                            owed[i] = owed[i].plus(handling.paidOut(interestDist, values[i]));
                        }
                        total = total.plus(interestDist);
                    }
                }
                continue;
            }
            Factor grown = market.growth(annualReturn, from, to);
            // Each holding pays its distributions at the cent, as its payer's slip reports them. The period's yields
            // are their share of what it grows at the return it earns ((1+r)^t − 1 over r, not t:
            // simple interest over a year of periods would pay more than the holding earns, s. 12(3)).
            WorkingMoney base = market.yieldBase(value, annualReturn, from, to);
            var yields = h.getYields();
            Money foreign = accrued(base, yields.getForeignIncomeRate());
            Money roc = accrued(base, yields.getReturnOfCapitalRate());
            var accrued = Distributions.builder()
                    .interest(accrued(base, yields.getInterestRate()))
                    .foreignIncome(foreign)
                    .foreignTax(accrued(base, yields.getForeignTaxRate()).min(foreign))
                    .eligibleDividends(accrued(base, yields.getEligibleDividendRate()))
                    .nonEligibleDividends(accrued(base, yields.getNonEligibleDividendRate()))
                    .capitalGains(accrued(base, yields.getCapitalGainsRate()))
                    .returnOfCapital(roc)
                    .build();
            var distributed = handling.distribute(costBases[i], accrued);
            Money costBefore = costBases[i];
            costBases[i] = distributed.costBase();
            var d = distributed.distributions();
            returnOfCapitalGains[i] = d.returnOfCapitalGain();
            taxableDividends[i] = d.eligibleDividends().plus(d.nonEligibleDividends());
            eligibleDividends[i] = d.eligibleDividends();
            reinvested[i] = handling.reinvested(d);
            // Its units at the period's price, the value at the cent (a statement's market value). The return is
            // before the foreign tax withheld, which leaves the holding.
            if (!grown.equals(Factor.ONE)) {
                values[i] = value.times(grown).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            }
            values[i] = values[i].minus(d.foreignTax());
            if (handling.movesToCash()) {
                Money moved = d.getCash().min(values[i].atLeastZero());
                if (moved.isPositive()) {
                    values[i] = values[i].minus(moved);
                    toCash = toCash.plus(moved);
                }
            } else {
                owed[i] = owed[i].plus(handling.paidOut(d, values[i]));
            }
            if (switched[i].isPositive()) {
                Money rocReduced = costBefore.minus(costBases[i].minus(reinvested[i]));
                if (rocReduced.isPositive()) {
                    switchedCost[i] = switchedCost[i]
                            .minus(rocReduced.times(switched[i]).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                            .atLeastZero();
                }
                if (reinvested[i].isPositive()) {
                    bought(i, values[i].minus(reinvested[i]), reinvested[i]);
                }
            }
            total = total.plus(d);
        }
        if (toCash.isPositive() && cashIndex >= 0) {
            values[cashIndex] = values[cashIndex].plus(toCash);
            costBases[cashIndex] = values[cashIndex];
        }
        summed();
        return total;
    }

    /** What its non-cash holdings are worth (excluding {@link Investment.Type#CASH}). */
    public Money nonCashValue() {
        if (cashIndex < 0) {
            return value;
        }
        Money held = Money.ZERO;
        for (int i = 0; i < values.length; i++) {
            if (!cash[i]) {
                held = held.plus(values[i]);
            }
        }
        return held;
    }

    /** The gain, a loss negative: each holding sold written as Schedule 3 writes it ({@link #written}). */
    public Money withdraw(Money amount) {
        if (!amount.isPositive() || !value.isPositive()) {
            return Money.ZERO;
        }
        var before = values.clone();
        var costsBefore = costBases.clone();
        trades.sell(values, costBases, value, amount);
        tradedAtTheCent(before, costsBefore);
        traded(before, costsBefore);
        summed();
        return soldSince(before, costsBefore);
    }

    /**
     * Withdraws {@code amount} from non-cash holdings alone (ITA s. 38(a.1): donating securities in-kind leaves
     * in-account {@link Investment.Type#CASH} holdings untouched). Returns the gain realized, a loss negative.
     */
    public Money withdrawInKind(Money amount) {
        if (!amount.isPositive() || !value.isPositive()) {
            return Money.ZERO;
        }
        if (cashIndex < 0) {
            return withdraw(amount);
        }
        Money nonCashTotal = nonCashValue();
        if (!nonCashTotal.isPositive()) {
            return Money.ZERO;
        }
        var before = values.clone();
        var costsBefore = costBases.clone();
        var nonCashValues = new Money[values.length];
        var nonCashCosts = new Money[values.length];
        for (int i = 0; i < values.length; i++) {
            nonCashValues[i] = cash[i] ? Money.ZERO : values[i];
            nonCashCosts[i] = cash[i] ? Money.ZERO : costBases[i];
        }
        trades.sell(nonCashValues, nonCashCosts, nonCashTotal, amount);
        for (int i = 0; i < values.length; i++) {
            if (!cash[i]) {
                values[i] = nonCashValues[i];
                costBases[i] = nonCashCosts[i];
            }
        }
        tradedAtTheCent(before, costsBefore);
        traded(before, costsBefore);
        summed();
        return soldSince(before, costsBefore);
    }

    /** No money moves; the cost base moves by the gain. Returns the gain realized, a loss negative. */
    public Money rebalance() {
        if (!value.isPositive()) {
            return Money.ZERO;
        }
        var before = values.clone();
        var costsBefore = costBases.clone();
        trades.rebalance(values, costBases, value);
        tradedAtTheCent(before, costsBefore);
        traded(before, costsBefore);
        summed();
        return soldSince(before, costsBefore);
    }

    /** What the holdings whose value fell since {@code before} were sold for, less their cost sold, as written. */
    private Money soldSince(Money[] before, Money[] costsBefore) {
        Money gain = Money.ZERO;
        for (int i = 0; i < values.length; i++) {
            Money sold = before[i].minus(values[i]);
            if (sold.isGreaterThan(Money.ZERO)) {
                gain = gain.plus(written(sold, costsBefore[i].minus(costBases[i])));
            }
        }
        return gain;
    }

    /**
     * A holding's disposition as Schedule 3 writes it (s. 40(1)(a)(i)): its proceeds less its cost, each at the cent, as
     * the capital property calculator's Disposition has its columns; the books keep both exact.
     */
    private static Money written(Money proceeds, Money cost) {
        return proceeds.minus(cost);
    }

    /** Each holding its own (shared by what each is owed when less is paid): not a sale, so the cost base stays. */
    public void payOut(Money amount) {
        Money total = sum(owed);
        if (amount.isPositive() && total.isPositive()) {
            var before = values.clone();
            var costsBefore = costBases.clone();
            if (!amount.isLessThan(total)) {
                for (int i = 0; i < values.length; i++) {
                    values[i] = values[i].minus(owed[i]);
                    if (cash[i]) {
                        costBases[i] = values[i];
                    }
                }
            } else {
                Ratio paid = Ratio.of(amount, total);
                for (int i = 0; i < values.length; i++) {
                    values[i] = values[i].minus(owed[i].times(paid));
                    if (cash[i]) {
                        costBases[i] = values[i];
                    }
                }
            }
            tradedAtTheCent(before, costsBefore);
        }
        Arrays.fill(owed, Money.ZERO);
        summed();
    }

    public void deposit(Money amount) {
        if (!amount.isPositive() || values.length == 0) {
            return;
        }
        var before = values.clone();
        var costsBefore = costBases.clone();
        trades.buy(values, costBases, value, amount, cash);
        tradedAtTheCent(before, costsBefore);
        if (anySwitched()) {
            traded(before, costsBefore);
        }
        summed();
    }

    /** Shared by each holding's unrealized gain; the cost base rises by it. Returns the gain as written. */
    Money realize(Money amount) {
        return realize(amount::min);
    }

    Money realizeAll() {
        return realize(UnaryOperator.identity());
    }

    private Money realize(UnaryOperator<Money> ofTotal) {
        var unrealized = new Money[values.length];
        for (int i = 0; i < values.length; i++) {
            unrealized[i] = values[i].minus(costBases[i]).atLeastZero();
        }
        Money total = sum(unrealized);
        Money realized = ofTotal.apply(total);
        if (!realized.isPositive()) {
            return Money.ZERO;
        }
        Money gain = Money.ZERO;
        var parts = TradingRule.shared(realized, unrealized);
        for (int i = 0; i < values.length; i++) {
            Money part = parts[i];
            if (part.isGreaterThan(Money.ZERO)) {
                // The units sold and bought back, as the capital property request has them (PropertyTrades).
                gain = gain.plus(written(
                        values[i].proRata(part, unrealized[i]).toMoney(Precision.CENTS, RoundingMode.HALF_UP),
                        costBases[i].proRata(part, unrealized[i]).toMoney(Precision.CENTS, RoundingMode.HALF_UP)));
            }
            if (switched[i].isPositive() && part.isPositive()) {
                Money switchedValue = values[i].times(switched[i]).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                Money switchedGain = switchedValue.minus(switchedCost[i]).atLeastZero();
                Money originalGain = values[i]
                        .minus(switchedValue)
                        .minus(costBases[i].minus(switchedCost[i]))
                        .atLeastZero();
                Money gains = switchedGain.plus(originalGain);
                if (gains.isPositive()) {
                    switchedCost[i] = switchedCost[i].plus(
                            part.proRata(switchedGain, gains).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                }
            }
            costBases[i] = costBases[i].plus(part);
        }
        return gain;
    }

    /**
     * As much of each as realizes up to {@code limit} of loss in all (each its share), from the units of the security
     * it names, sold for the similar fund: their cost base moves that far to their value. Each holding whose units it
     * sells goes to {@code sold}. Returns the loss, negative.
     */
    Money harvestLosses(Money limit, Consumer<Investment> sold) {
        var below = new Money[values.length];
        for (int i = 0; i < values.length; i++) {
            Money originalValue =
                    values[i].minus(values[i].times(switched[i]).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            below[i] = costBases[i].minus(switchedCost[i]).minus(originalValue).atLeastZero();
        }
        return harvested(limit, below, (part, i) -> {
            switchOnHarvest(i, part);
            sold.accept(investments.get(i));
        });
    }

    /**
     * As much of each switched part as realizes up to {@code limit} of loss in all (each its share), its units sold and
     * the security the holding names bought with what they fetch, a property the switched fund isn't (ITA s. 54 (a)):
     * only for the holdings {@code mayReturn}, those whose security wasn't just sold at a loss. Returns the loss,
     * negative.
     */
    Money harvestSwitched(Money limit, Predicate<Investment> mayReturn) {
        var below = new Money[values.length];
        for (int i = 0; i < values.length; i++) {
            below[i] = switched[i].isPositive() && mayReturn.test(investments.get(i))
                    ? switchedCost[i]
                            .minus(values[i].times(switched[i]).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                            .atLeastZero()
                    : Money.ZERO;
        }
        return harvested(limit, below, (part, i) -> returnOnHarvest(i, part));
    }

    /**
     * Up to {@code limit} of the losses {@code below}, each holding its share: {@code sell} moves the units that realize
     * a holding's share before its cost base falls by it.
     */
    private Money harvested(Money limit, Money[] below, ObjIntConsumer<Money> sell) {
        Money total = sum(below);
        Money harvested = total.min(limit.atLeastZero());
        if (!harvested.isPositive()) {
            return Money.ZERO;
        }
        Money taken = Money.ZERO;
        var parts = TradingRule.shared(harvested, below);
        for (int i = 0; i < values.length; i++) {
            Money part = parts[i];
            if (part.isPositive()) {
                sell.accept(part, i);
            }
            costBases[i] = costBases[i].minus(part);
            taken = taken.plus(part);
        }
        return taken.negate();
    }

    /**
     * A deemed disposition: each holding's cost base moves that share of the way to its value. Returns the gain, a loss
     * negative.
     */
    public Money disposeAtValue(Rate share) {
        return disposeAtValue(_ -> share);
    }

    /** As {@link #disposeAtValue(Rate)}, each holding's share its own. */
    public Money disposeAtValue(IntFunction<Rate> shares) {
        Money gain = Money.ZERO;
        for (int i = 0; i < values.length; i++) {
            Rate share = shares.apply(i);
            Money part = values[i].minus(costBases[i]).times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            gain = gain.plus(written(
                    values[i].times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP),
                    costBases[i].times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP)));
            costBases[i] = costBases[i].plus(part);
            if (switched[i].isPositive()) {
                switchedCost[i] = switchedCost[i].plus(values[i]
                        .times(switched[i])
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                        .minus(switchedCost[i])
                        .times(share)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            }
        }
        return gain;
    }

    /**
     * Shared by their value at the cent (TradingRule.shared; a negative amount takes off: a superficial loss reworked to
     * less), adding only to the original (non-switched) units matching {@code which}.
     */
    public void addToCostBase(Predicate<Investment> which, Money amount) {
        addToCostBase(which, false, amount);
    }

    /**
     * Adds a superficial loss adjustment (ITA s. 53(1)(f)) to the cost base of the substituted identical property
     * ({@code held}), targeting original or switched units according to {@link PropertyTrades.Held#isSwitched()}.
     * Returns the amount added to each holding index.
     */
    public Money[] addToCostBase(PropertyTrades.Held held, Money amount) {
        return addToCostBase(held::holds, held.isSwitched(), amount);
    }

    private Money[] addToCostBase(Predicate<Investment> which, boolean switchedOnly, Money amount) {
        var added = new Money[values.length];
        Arrays.fill(added, Money.ZERO);
        if (amount.isZero()) {
            return added;
        }
        var weights = new Money[values.length];
        Money total = Money.ZERO;
        for (int i = 0; i < values.length; i++) {
            if (!which.test(investments.get(i))) {
                weights[i] = Money.ZERO;
                continue;
            }
            Money switchedValue = switched[i].isPositive()
                    ? values[i].times(switched[i]).toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    : Money.ZERO;
            weights[i] = switchedOnly ? switchedValue : values[i].minus(switchedValue);
            total = total.plus(weights[i]);
        }
        if (!total.isPositive()) {
            return added;
        }
        added = TradingRule.shared(amount, weights);
        for (int i = 0; i < values.length; i++) {
            if (weights[i].isPositive()) {
                costBases[i] = costBases[i].plus(added[i]);
                if (switchedOnly) {
                    switchedCost[i] = switchedCost[i].plus(added[i]);
                }
            }
        }
        return added;
    }

    /** The cash distributions reinvested into holding {@code index} in the last growth (DRIP). */
    public Money reinvestedAt(int index) {
        return reinvested[index];
    }

    /** What the last growth's return of capital took past holding {@code index}'s cost base (s. 40(3)). */
    public Money returnOfCapitalGainAt(int index) {
        return returnOfCapitalGains[index];
    }

    /** The taxable dividends holding {@code index} paid in the last growth (eligible and other). */
    public Money taxableDividendsAt(int index) {
        return taxableDividends[index];
    }

    /** Of {@link #taxableDividendsAt}, the eligible dividends. */
    public Money eligibleDividendsAt(int index) {
        return eligibleDividends[index];
    }

    /** Of holding {@code index}'s units, the share that is the fund a harvest switched into. */
    public Rate switchedAt(int index) {
        return switched[index];
    }

    /** The cost base of holding {@code index}'s switched units. */
    public Money switchedCostAt(int index) {
        return switchedCost[index];
    }

    /** Some holding has units a harvest switched into the similar fund. */
    public boolean anySwitched() {
        for (var share : switched) {
            if (share.isPositive()) {
                return true;
            }
        }
        return false;
    }

    /**
     * A trade as the statement books it: each holding's units bought or sold at its price for whole cents, so its value,
     * at the cent, stays at the cent and what's taken out and what's left add up to what was there. The rule's amounts
     * are rounded as they add up, the last to their sum at the cent, each within a cent of its own; a holding's cost
     * base moves by its units, with the amount.
     */
    private void tradedAtTheCent(Money[] before, Money[] costsBefore) {
        Money tradedSoFar = Money.ZERO;
        Money bookedSoFar = Money.ZERO;
        int last = -1;
        for (int i = 0; i < values.length; i++) {
            if (!values[i].equals(before[i])) {
                last = i;
            }
        }
        for (int i = 0; i <= last; i++) {
            Money traded = values[i].minus(before[i]);
            if (traded.equals(Money.ZERO)) {
                continue;
            }
            tradedSoFar = tradedSoFar.plus(traded);
            Money upTo = tradedSoFar;
            Money atTheCent = upTo.minus(bookedSoFar);
            bookedSoFar = upTo;
            Money costMoved = costBases[i].minus(costsBefore[i]);
            values[i] = before[i].plus(atTheCent);
            costBases[i] = cash[i]
                    ? values[i]
                    : costsBefore[i].plus(
                            costMoved.proRata(atTheCent, traded).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        }
    }

    /** After a trade: a sale takes from both parts by their units, a purchase buys the switched fund. */
    private void traded(Money @Nullable [] before, Money @Nullable [] costsBefore) {
        if (before == null || costsBefore == null) {
            return;
        }
        for (int i = 0; i < values.length; i++) {
            if (!switched[i].isPositive()) {
                continue;
            }
            int change = values[i].compareTo(before[i]);
            if (change < 0) {
                Ratio kept = before[i].isPositive() ? Ratio.of(values[i], before[i]) : Ratio.ZERO;
                switchedCost[i] = switchedCost[i].times(kept);
            } else if (change > 0) {
                bought(i, before[i], costBases[i].minus(costsBefore[i]));
            }
        }
    }

    /** Holding {@code index}, worth {@code before} before, buys the switched fund at a cost of {@code cost}. */
    private void bought(int index, Money before, Money cost) {
        Money switchedValue = before.times(switched[index])
                .plus(values[index].minus(before).toWorking())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        switched[index] = values[index].isPositive() ? switchedValue.shareOf(values[index]) : Rate.ZERO;
        switchedCost[index] = switchedCost[index].plus(cost);
    }

    /** Holding {@code index} harvests {@code loss} of its original units, those sold switching into the similar fund at their value. */
    private void switchOnHarvest(int index, Money loss) {
        Money value = values[index];
        Money switchedValue = value.times(switched[index]).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money originalValue = value.minus(switchedValue);
        Money originalLoss = costBases[index].minus(switchedCost[index]).minus(originalValue);
        Money movedValue = originalValue.times(Ratio.of(loss, originalLoss));
        switchedCost[index] = switchedCost[index].plus(movedValue);
        switched[index] = value.isPositive() ? switchedValue.plus(movedValue).shareOf(value) : Rate.ZERO;
    }

    /**
     * Holding {@code index} harvests {@code loss} of its switched part, those units sold and the security bought back at
     * their value; with none left, it holds the security alone again.
     */
    private void returnOnHarvest(int index, Money loss) {
        Money value = values[index];
        Money switchedValue = value.times(switched[index]).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money switchedLoss = switchedCost[index].minus(switchedValue);
        Money movedValue = switchedValue.times(Ratio.of(loss, switchedLoss));
        Money left = switchedValue.minus(movedValue);
        if (left.isPositive()) {
            switchedCost[index] = switchedCost[index].minus(movedValue).minus(loss);
            switched[index] = left.shareOf(value);
        } else {
            switchedCost[index] = Money.ZERO;
            switched[index] = Rate.ZERO;
        }
    }

    public boolean holdsSecurities() {
        return holdsSecurities;
    }

    public List<Investment> investments() {
        return investments;
    }

    /**
     * Its bonds' cost base less their value (Schedule 3's bonds: {@link Investment.Type#findCapitalProperty()}): what a
     * trade moves it by is the gain realized on them, a loss negative.
     */
    public Money bondsCostLessValue() {
        return bondsCostBase().minus(bondsValue());
    }

    /** What its bonds are worth. */
    public Money bondsValue() {
        Money held = Money.ZERO;
        for (int i = 0; i < values.length; i++) {
            if (isBondAt(i)) {
                held = held.plus(values[i]);
            }
        }
        return held;
    }

    /** Its bonds' cost base. */
    public Money bondsCostBase() {
        Money held = Money.ZERO;
        for (int i = 0; i < values.length; i++) {
            if (isBondAt(i)) {
                held = held.plus(costBases[i]);
            }
        }
        return held;
    }

    /** Holding {@code index} is on Schedule 3's bonds (its investment's type). */
    public boolean isBondAt(int index) {
        return investments
                .get(index)
                .findType()
                .flatMap(Investment.Type::findCapitalProperty)
                .filter(CapitalPropertyRequest.Property.Type.BOND::equals)
                .isPresent();
    }

    /** Holding {@code index} is cash. */
    public boolean isCashAt(int index) {
        return cash[index];
    }

    /** What its investments of this type are worth. */
    public Money value(Investment.Type type) {
        Money held = Money.ZERO;
        for (int i = 0; i < values.length; i++) {
            if (investments.get(i).findType().filter(type::equals).isPresent()) {
                held = held.plus(values[i]);
            }
        }
        return held;
    }

    @Override
    public Money valueAt(int index) {
        return values[index];
    }

    @Override
    public Money costBaseAt(int index) {
        return costBases[index];
    }

    @Override
    public Portfolio portfolio() {
        return this;
    }

    @Override
    public void setCostBaseAt(int index, Money cost) {
        costBases[index] = cost;
    }

    public void adjustCostBaseAt(int index, Money change) {
        costBases[index] = costBases[index].plus(change);
    }

    /**
     * Identical properties (ITA s. 47(1)): a sale from any of them takes the average. A holding's switched part (the
     * fund a harvest switched into, a different property) isn't among them: only the units of the security it names.
     */
    public static void averageIdentical(List<? extends PooledHoldings> parts) {
        var values = new HashMap<String, Money>();
        var costs = new HashMap<String, Money>();
        var counts = new HashMap<String, Integer>();
        for (var part : parts) {
            var investments = part.portfolio().investments();
            for (int i = 0; i < investments.size(); i++) {
                var security = investments.get(i).findSecurity();
                if (security.isPresent()) {
                    values.merge(security.get(), originalValue(part, i), Money::plus);
                    costs.merge(security.get(), originalCost(part, i), Money::plus);
                    counts.merge(security.get(), 1, Integer::sum);
                }
            }
        }
        // Each security's pooled cost shared among its holdings by their value, at the cent by the largest remainder
        // (docs/model/conventions.md), a tie to the holding of the larger value, then the part and holding listed
        // first.
        var weights = new HashMap<String, Map<Slot, WorkingMoney>>();
        for (int p = 0; p < parts.size(); p++) {
            var part = parts.get(p);
            var investments = part.portfolio().investments();
            for (int i = 0; i < investments.size(); i++) {
                var security = investments.get(i).findSecurity();
                if (security.isPresent()
                        && getRequired(counts, security.get()) >= 2
                        && getRequired(values, security.get()).isPositive()) {
                    weights.computeIfAbsent(security.get(), _ -> new LinkedHashMap<>())
                            .put(
                                    Slot.builder().part(p).holding(i).build(),
                                    originalValue(part, i).atLeastZero().toWorking());
                }
            }
        }
        weights.forEach((security, bySlot) -> getRequired(costs, security)
                .sharedAmongByFigures(bySlot)
                .forEach((slot, pooled) -> {
                    var part = parts.get(slot.part());
                    int i = slot.holding();
                    part.setCostBaseAt(
                            i, part.costBaseAt(i).minus(originalCost(part, i)).plus(pooled));
                }));
    }

    /** A holding of identical properties: the part it's in and its place there. */
    @Builder(toBuilder = true)
    private record Slot(int part, int holding) {}

    /** A part's value of holding {@code index}'s units of its security, its switched part's left out. */
    private static Money originalValue(PooledHoldings part, int index) {
        Rate switched = part.portfolio().switched[index];
        Money value = part.valueAt(index);
        return switched.isPositive()
                ? value.minus(value.times(switched).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                : value;
    }

    /** Their cost base: the part's, less its share of the switched part's (by the part's share of the value). */
    private static Money originalCost(PooledHoldings part, int index) {
        var portfolio = part.portfolio();
        Money cost = part.costBaseAt(index);
        if (!portfolio.switched[index].isPositive()) {
            return cost;
        }
        Money whole = portfolio.values[index];
        Money share = whole.isPositive()
                ? portfolio
                        .switchedCost[index]
                        .proRata(part.valueAt(index), whole)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                : portfolio.switchedCost[index];
        return cost.minus(share);
    }

    public Map<InvestmentId, Holding> holdings() {
        var holdings = new LinkedHashMap<InvestmentId, Holding>();
        for (int i = 0; i < values.length; i++) {
            holdings.put(
                    investments.get(i).getId(),
                    Holding.builder()
                            .value(values[i])
                            .adjustedCostBase(costBases[i])
                            .build());
        }
        return holdings;
    }

    private static Money accrued(WorkingMoney base, Rate rate) {
        return rate.isZero() ? Money.ZERO : base.times(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    private static Money sum(Money[] amounts) {
        return Money.sum(Arrays.asList(amounts));
    }

    private void summed() {
        value = sum(values);
    }

    /**
     * A holding's value and cost base.
     *
     * @param adjustedCostBase none in a registered account (nothing it pays is taxed)
     */
    @With
    @Builder(toBuilder = true)
    public record Holding(
            @Planner Money value, @Planner @Nullable Money adjustedCostBase) implements Deflatable<Holding> {
        public Holding {
            requireNonNull(value);
        }

        @Override
        public Holding deflate(Factor inflationFactor) {
            return toBuilder()
                    .value(value.deflate(inflationFactor))
                    .adjustedCostBase(Deflatable.deflateNullable(adjustedCostBase, inflationFactor))
                    .build();
        }
    }
}
