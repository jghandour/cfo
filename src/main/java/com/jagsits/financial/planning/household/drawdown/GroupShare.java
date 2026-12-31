package com.jagsits.financial.planning.household.drawdown;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Comparator.naturalOrder;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.ReadsTheAmount;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.id.PersonId;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * How a funding group's draw is shared between its owners (the drawdown's split): one number t sets every owner's
 * gross withdrawal, and the funding policy finds the t whose withdrawals, after withholding, cover what's needed.
 */
enum GroupShare {

    /**
     * t is an income level: each owner below it draws up to it (within their room), lowest income first.
     */
    EQUALIZE {
        @ReadsTheAmount("a search variable: an income level t, a plain number")
        @Override
        BigDecimal low(Group group) {
            return group.income().values().stream()
                    .min(naturalOrder())
                    .orElse(Money.ZERO)
                    .amount();
        }

        @ReadsTheAmount("a search variable: an income level t, a plain number")
        @Override
        BigDecimal high(Group group) {
            return group.room().keySet().stream()
                    .map(owner -> getRequired(group.income(), owner).plus(getRequired(group.room(), owner)))
                    .max(naturalOrder())
                    .orElse(Money.ZERO)
                    .amount();
        }

        @Override
        Money gross(Group group, PersonId owner, BigDecimal t) {
            return WorkingMoney.of(t)
                    .minus(getRequired(group.income(), owner).toWorking())
                    .atLeastZero()
                    .toMoney(Precision.CENTS, RoundingMode.CEILING)
                    .min(getRequired(group.room(), owner));
        }

        @ReadsTheAmount("a search variable: an income level t, a plain number")
        @Override
        BigDecimal levelFor(Group group, PersonId owner, Money gross) {
            return getRequired(group.income(), owner).plus(gross).amount();
        }
    },

    /**
     * t is a fraction: each owner draws that share of everything they have in the group.
     */
    PROPORTIONAL {
        @Override
        BigDecimal low(Group group) {
            return BigDecimal.ZERO;
        }

        @Override
        BigDecimal high(Group group) {
            return BigDecimal.ONE;
        }

        @Override
        Money gross(Group group, PersonId owner, BigDecimal t) {
            return getRequired(group.room(), owner).times(t).toMoney(Precision.CENTS, RoundingMode.CEILING);
        }

        @Override
        BigDecimal levelFor(Group group, PersonId owner, Money gross) {
            Money room = getRequired(group.room(), owner);
            return room.isZero() ? BigDecimal.ZERO : gross.ratioTo(room);
        }
    };

    abstract BigDecimal low(Group group);

    abstract BigDecimal high(Group group);

    /** At the cent, up, so the draws cover what the funding asks of them. */
    abstract Money gross(Group group, PersonId owner, BigDecimal t);

    /** For the funding search's break points. */
    abstract BigDecimal levelFor(Group group, PersonId owner, Money gross);

    @Builder(toBuilder = true)
    record Group(
            Map<PersonId, List<FundingSourceId>> accountsByOwner,
            Map<PersonId, Money> room,
            Map<PersonId, Money> income) {

        Group {
            accountsByOwner = unmodifiableMap(new LinkedHashMap<>(accountsByOwner));
            room = unmodifiableMap(new LinkedHashMap<>(room));
            income = unmodifiableMap(new LinkedHashMap<>(income));
        }
    }
}
