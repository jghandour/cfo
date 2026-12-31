package com.jagsits.financial.planning.investment;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.planning.common.Totals;
import com.jagsits.financial.planning.flow.GainSource;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * Kept as the flows are booked: each account's investment income by tax character at its gross, what it put in the
 * account (net of the foreign tax withheld), and the capital gains realized with no money of their own, by how they
 * were realized.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class AccountEarnings {

    private final Map<AccountId, Totals<TaxCharacter>> earned = new HashMap<>();
    private final Map<AccountId, Totals<TaxCharacter>> income = new HashMap<>();
    private final Map<AccountId, Totals<TaxCharacter>> beforeStart = new HashMap<>();
    private final Totals<AccountId> received;
    private final Map<AccountId, Totals<GainSource>> realized = new HashMap<>();
    private final Totals<TaxCharacter> total;
    private final Totals<GainSource> realizedTotal;

    public AccountEarnings() {
        this(Totals.byKey(), Totals.byEnum(TaxCharacter.class), Totals.byEnum(GainSource.class));
    }

    /** Adds all the other has earned, account by account. */
    public void addAll(AccountEarnings other) {
        addAll(earned, other.earned, () -> Totals.byEnum(TaxCharacter.class));
        addAll(income, other.income, () -> Totals.byEnum(TaxCharacter.class));
        addAll(beforeStart, other.beforeStart, () -> Totals.byEnum(TaxCharacter.class));
        addAll(realized, other.realized, () -> Totals.byEnum(GainSource.class));
        received.addAll(other.received);
        total.addAll(other.total);
        realizedTotal.addAll(other.realizedTotal);
    }

    private static <K> void addAll(
            Map<AccountId, Totals<K>> to, Map<AccountId, Totals<K>> from, Supplier<Totals<K>> empty) {
        from.forEach((account, totals) ->
                to.computeIfAbsent(account, _ -> empty.get()).addAll(totals));
    }

    /**
     * Investment income of one character: its gross is income, the foreign tax withheld from it is credited.
     */
    public void earn(AccountId account, TaxCharacter character, Money gross, Money withheld, Money net) {
        income.computeIfAbsent(account, _ -> Totals.byEnum(TaxCharacter.class)).add(character, gross);
        add(account, character, gross);
        if (!withheld.isZero()) {
            add(account, TaxCharacter.FOREIGN_TAX_WITHHELD, withheld);
        }
        received.add(account, net);
    }

    /**
     * Investment income of one character paid in the plan's start year before the start, as the year's slips have it:
     * on the year's return as any (its gross income, the foreign tax withheld from it credited), but no money in the
     * plan's accounts (their openings hold it), so neither the account's income nor what it received.
     */
    public void earnBeforeStart(AccountId account, TaxCharacter character, Money gross, Money withheld) {
        if (!gross.isZero()) {
            beforeStart
                    .computeIfAbsent(account, _ -> Totals.byEnum(TaxCharacter.class))
                    .add(character, gross);
            add(account, character, gross);
        }
        if (!withheld.isZero()) {
            add(account, TaxCharacter.FOREIGN_TAX_WITHHELD, withheld);
        }
    }

    public void realize(AccountId account, Money gain, GainSource source) {
        realize(account, gain, Money.ZERO, source);
    }

    /** Of {@code gain}, {@code onBonds} on bonds (Schedule 3 line 15300), the rest on shares and units. */
    public void realize(AccountId account, Money gain, Money onBonds, GainSource source) {
        add(account, TaxCharacter.CAPITAL_GAIN, gain.minus(onBonds));
        if (onBonds.compareTo(Money.ZERO) != 0) {
            add(account, TaxCharacter.BOND_CAPITAL_GAIN, onBonds);
        }
        realized.computeIfAbsent(account, _ -> Totals.byEnum(GainSource.class)).add(source, gain);
        realizedTotal.add(source, gain);
    }

    private void add(AccountId account, TaxCharacter character, Money amount) {
        earned.computeIfAbsent(account, _ -> Totals.byEnum(TaxCharacter.class)).add(character, amount);
        total.add(character, amount);
    }

    public TaxableAmounts earned(AccountId account) {
        var sum = earned.get(account);
        return sum == null ? TaxableAmounts.NONE : TaxableAmounts.of(sum);
    }

    public TaxableAmounts earned() {
        return TaxableAmounts.of(total);
    }

    public TaxableAmounts income(AccountId account) {
        var sum = income.get(account);
        return sum == null ? TaxableAmounts.NONE : TaxableAmounts.of(sum);
    }

    /** Its investment income before the plan's start, at its gross ({@link #earnBeforeStart}). */
    public TaxableAmounts beforeStart(AccountId account) {
        var sum = beforeStart.get(account);
        return sum == null ? TaxableAmounts.NONE : TaxableAmounts.of(sum);
    }

    public Money received(AccountId account) {
        return received.get(account);
    }

    public Money realized(AccountId account, GainSource source) {
        var bySource = realized.get(account);
        return bySource == null ? Money.ZERO : bySource.get(source);
    }

    public Money realized(GainSource source) {
        return realizedTotal.get(source);
    }

    /** Realized however (a loss negative). */
    public Money realized() {
        return realizedTotal.total();
    }

    /** Net: realized however (a loss negative) and its holdings' distributions. */
    public Money capitalGains(AccountId account) {
        var bySource = realized.get(account);
        return (bySource == null ? Money.ZERO : bySource.total())
                .plus(income(account).capitalGains());
    }
}
