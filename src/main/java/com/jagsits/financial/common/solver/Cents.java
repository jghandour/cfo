package com.jagsits.financial.common.solver;

import com.jagsits.financial.common.Money;

final class Cents {

    private Cents() {}

    static long of(Money amount) {
        return amount.amount().movePointRight(2).longValueExact();
    }

    static Money toMoney(long cents) {
        return Money.CENT.times(cents);
    }

    static Solved<Money> toMoney(Solved<Long> solved) {
        return Solved.of(toMoney(solved.value()), solved.convergence());
    }
}
