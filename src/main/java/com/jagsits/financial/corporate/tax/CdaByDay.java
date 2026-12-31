package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.function.Function;
import java.util.function.Predicate;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The capital dividend account (s. 89(1)) day by day: each day's other events, then its capital dividends, each tested
 * against the account immediately before it became payable (s. 83(2)(a)). Schedule 89 walks the year's days with its
 * year-end rows ({@link T2Schedule89}); a projection the days through one of them
 * ({@link CorporateTaxRules#cdaBeforeLastDividends}), so the two read the account the same way.
 */
final class CdaByDay {

    private CdaByDay() {}

    /**
     * A walk's account at its end, and what it found on the way.
     *
     * @param beforeDividends the CDA immediately before each day's capital dividends, none of the year's paid, from the
     *     first day the events move it from its opening on
     * @param excessByDay     what of each day's capital dividends was past the account immediately before
     * @param elections       each day's T2054: the dividend, the CDA immediately before and what of it was past
     */
    @Builder(toBuilder = true)
    record Walk(
            Running account,
            List<CdaBeforeDividends> beforeDividends,
            List<ExcessCapitalDividend> excessByDay,
            List<T2054> elections) {

        Walk {
            requireNonNull(account);
            beforeDividends = List.copyOf(beforeDividends);
            excessByDay = List.copyOf(excessByDay);
            elections = List.copyOf(elections);
        }
    }

    /** The account from its opening through the days, in date order: a day's other events before its dividends. */
    static Walk walk(NotionalAccounts opening, Function<LocalDate, Rate> nonTaxableShare, List<Day> days) {
        return walk(opening, nonTaxableShare, days, true);
    }

    /**
     * The account immediately before the last day's dividends, none of the year's paid: {@link #walk}'s last row,
     * worked on that day alone; the opening's where there's no day.
     */
    static Money beforeLastDividends(
            NotionalAccounts opening, Function<LocalDate, Rate> nonTaxableShare, List<Day> days) {
        if (days.isEmpty()) {
            return opening.cda();
        }
        var acc = new Accumulator(opening, nonTaxableShare);
        for (int i = 0; i < days.size(); i++) {
            acc.add(days.get(i));
        }
        return acc.balance();
    }

    /**
     * {@code everyDay}: a row for each day from the first that moves the account, and the dividends tested; else the
     * last day's row alone.
     */
    private static Walk walk(
            NotionalAccounts opening, Function<LocalDate, Rate> nonTaxableShare, List<Day> days, boolean everyDay) {
        var acc = new Accumulator(opening, nonTaxableShare);
        var excessByDay = new ArrayList<ExcessCapitalDividend>();
        var beforeDividends = new ArrayList<CdaBeforeDividends>();
        var elections = new ArrayList<T2054>();
        for (int i = 0; i < days.size(); i++) {
            var day = days.get(i);
            // A day's other events, those of its later rows too, come before its dividends.
            if (i == 0 || !days.get(i - 1).date().equals(day.date())) {
                int next = i;
                while (next < days.size() && days.get(next).date().equals(day.date())) {
                    acc.add(days.get(next++));
                }
                if (everyDay || next == days.size()) {
                    Money before = acc.balance().plus(acc.paid);
                    if (!everyDay || !beforeDividends.isEmpty() || before.compareTo(opening.cda()) != 0) {
                        beforeDividends.add(CdaBeforeDividends.builder()
                                .date(day.date())
                                .balance(before)
                                .build());
                    }
                }
            }
            Money paid = day.paid();
            // The rows leave the year's paid out (written(x − paid) + paid is written(x), paid being whole cents), so
            // the
            // last row alone needs none of them.
            if (everyDay && paid.isPositive()) {
                Money balance = acc.balance();
                Money excess = paid.minus(balance.atLeastZero()).atLeastZero();
                acc.paid = acc.paid.plus(paid.minus(excess));
                elections.add(T2054.builder()
                        .payable(day.date())
                        .dividend(paid)
                        .cdaImmediatelyBefore(balance.atLeastZero())
                        .excess(excess)
                        .onWindingUp(day.onWindingUp())
                        .build());
                if (excess.isPositive()) {
                    excessByDay.add(ExcessCapitalDividend.builder()
                            .date(day.date())
                            .amount(excess)
                            .separateDividend(day.separate())
                            .onWindingUp(day.onWindingUp())
                            .build());
                }
            }
        }
        return Walk.builder()
                .account(acc.toRunning())
                .beforeDividends(beforeDividends)
                .excessByDay(excessByDay)
                .elections(elections)
                .build();
    }

    /** Mutable running state inside {@link #walk} and {@link #beforeLastDividends}, avoiding per-day copies. */
    private static final class Accumulator {
        private final NotionalAccounts opening;
        private final Function<LocalDate, Rate> nonTaxableShare;
        private @Nullable Rate singleRate;
        private Money singleGains = Money.ZERO;
        private @Nullable Map<Rate, Money> gainsByShare;
        private Money giftedGains = Money.ZERO;
        private Money received = Money.ZERO;
        private Money insurance;
        private Money paid = Money.ZERO;
        private Money transferredGains = Money.ZERO;
        private Money transferredInsurance = Money.ZERO;
        private Money transferredPaid = Money.ZERO;

        private Accumulator(NotionalAccounts opening, Function<LocalDate, Rate> nonTaxableShare) {
            this.opening = opening;
            this.nonTaxableShare = nonTaxableShare;
            this.insurance = opening.cdaLifeInsurance();
        }

        private void add(Day day) {
            Money g = day.gains();
            if (!g.isZero()) {
                Rate rate = nonTaxableShare.apply(day.date());
                if (gainsByShare != null) {
                    gainsByShare.merge(rate, g, Money::plus);
                } else if (singleRate == null) {
                    singleRate = rate;
                    singleGains = g;
                } else if (singleRate.equals(rate)) {
                    singleGains = singleGains.plus(g);
                } else {
                    gainsByShare = new LinkedHashMap<>();
                    gainsByShare.put(singleRate, singleGains);
                    gainsByShare.merge(rate, g, Money::plus);
                }
            }
            if (!day.giftedGains().isZero()) {
                giftedGains = giftedGains.plus(day.giftedGains());
            }
            if (!day.received().isZero()) {
                received = received.plus(day.received());
            }
            if (!day.insurance().isZero()) {
                insurance = insurance.plus(day.insurance());
            }
            var transferred = day.transferred();
            if (transferred != null) {
                received = received.plus(transferred.capitalDividendsReceived());
                transferredInsurance = transferredInsurance.plus(transferred.lifeInsurance());
                transferredGains = transferredGains.plus(transferred.capitalGains());
                transferredPaid = transferredPaid.plus(transferred.capitalDividendsPayable());
            }
        }

        private WorkingMoney ownNetGains() {
            WorkingMoney total = opening.cdaNetGains().toWorking().plus(giftedGains.toWorking());
            if (gainsByShare != null) {
                for (var entry : gainsByShare.entrySet()) {
                    total = total.plus(entry.getValue().times(entry.getKey()));
                }
            } else if (singleRate != null) {
                total = total.plus(singleGains.times(singleRate));
            }
            return total;
        }

        private Money balance() {
            Money lifeIns = insurance
                    .plus(transferredInsurance)
                    .atLeastZero()
                    .minus(opening.cdaLifeInsurance().atLeastZero());
            return written(opening.cda()
                    .toWorking()
                    .plus(fromGains(opening, ownNetGains().plus(transferredGains.toWorking())))
                    .plus(received.toWorking())
                    .plus(lifeIns.toWorking())
                    .minus(paid.plus(transferredPaid).toWorking()));
        }

        private Running toRunning() {
            Map<Rate, Money> gains;
            if (gainsByShare != null) {
                gains = gainsByShare;
            } else if (singleRate != null) {
                gains = Map.of(singleRate, singleGains);
            } else {
                gains = Map.of();
            }
            return Running.builder()
                    .opening(opening)
                    .nonTaxableShare(nonTaxableShare)
                    .gainsByShare(gains)
                    .giftedGains(giftedGains)
                    .received(received)
                    .insurance(insurance)
                    .paid(paid)
                    .transferredGains(transferredGains)
                    .transferredInsurance(transferredInsurance)
                    .transferredPaid(transferredPaid)
                    .build();
        }
    }

    /**
     * The request's days and then its policies, as given (not yet in date order): a day's capital dividends received are
     * its capital dividends only ({@link #capitalOnly}).
     */
    static List<Day> dated(
            List<CdaDay> requestDays,
            SortedMap<LocalDate, Money> separateReceived,
            List<CorporateLifeInsurance> policies) {
        var days = new ArrayList<Day>();
        var capital = capitalOnly(requestDays, separateReceived);
        for (int i = 0; i < requestDays.size(); i++) {
            var day = requestDays.get(i);
            days.add(Day.builder()
                    .date(day.getDate())
                    .gains(day.getCapitalGains())
                    .giftedGains(day.getGiftedSecuritiesCapitalGains())
                    .received(capital.get(i))
                    .insurance(Money.ZERO)
                    .paid(day.getCapitalDividendsPaid())
                    .separate(day.isSeparateDividend())
                    .build());
        }
        for (var policy : policies) {
            days.add(Day.builder()
                    .date(policy.getDate())
                    .gains(Money.ZERO)
                    .giftedGains(Money.ZERO)
                    .received(Money.ZERO)
                    .insurance(policy.getProceeds().minus(policy.getAdjustedCostBasis()))
                    .paid(Money.ZERO)
                    .build());
        }
        return days;
    }

    /**
     * Each request day's capital dividends received less the separate taxable dividends s. 184(3)(d)(ii) has received
     * in their place, which add nothing to the account (s. 89(1) "capital dividend account" (b): only what s. 83(2) kept
     * out of income). Each comes off the day its payer's original dividend became payable, when (d)(ii) has it
     * received; what that day doesn't give, off the days after it in order (the dividend entered when paid: it can't be
     * received before it became payable); what none gives, off what the year's last day leaves.
     */
    private static List<Money> capitalOnly(List<CdaDay> days, SortedMap<LocalDate, Money> separate) {
        var capital = new ArrayList<Money>();
        days.forEach(day -> capital.add(day.getCapitalDividendsReceived()));
        separate.forEach((payable, amount) -> {
            Money left = takeOff(days, capital, amount, payable::equals);
            takeOff(days, capital, left, payable::isBefore);
        });
        return capital;
    }

    /** Takes {@code amount} off the capital received on the days that {@code when} picks, in order; what's left. */
    private static Money takeOff(List<CdaDay> days, List<Money> capital, Money amount, Predicate<LocalDate> when) {
        Money left = amount;
        for (int i = 0; i < days.size() && left.isPositive(); i++) {
            if (when.test(days.get(i).getDate())) {
                Money taken = left.min(capital.get(i));
                capital.set(i, capital.get(i).minus(taken));
                left = left.minus(taken);
            }
        }
        return left;
    }

    /**
     * The account's gains part (s. 89(1) "capital dividend account" (a)) with {@code gains} realized and
     * {@code giftedGains} realized on qualifying gifts of securities (s. 38(a.1), s. 89(1) "capital dividend account"
     * (a)(i), 100% non-taxable):
     * the opening's plus the non-taxable part of ordinary gains plus the full gifted gains, a working figure (the Act
     * rounds nothing), written at the cent where it's reported ({@link #written}).
     */
    static WorkingMoney netGains(NotionalAccounts opening, Map<Rate, Money> gainsByShare, Money giftedGains) {
        WorkingMoney total = opening.cdaNetGains().toWorking().plus(giftedGains.toWorking());
        for (var entry : gainsByShare.entrySet()) {
            total = total.plus(entry.getValue().times(entry.getKey()));
        }
        return total;
    }

    /**
     * What the gains add to the account: the gains part changes it only above zero, so a loss takes off no more than the
     * gains part has, and gains after a larger loss first make it up. The part is written at the cent as the account
     * takes it, so the account stays its parts' sum (cdaNetGains above nil, cdaLifeInsurance above nil, received less
     * paid) to the cent: rounded once over the account, a half cent rounds away from zero both ways and an account
     * below nil came out a cent from its parts.
     */
    static WorkingMoney fromGains(NotionalAccounts opening, WorkingMoney netGains) {
        return written(netGains)
                .atLeastZero()
                .toWorking()
                .minus(opening.cdaNetGains().atLeastZero().toWorking());
    }

    /** A working figure written at the cent, half up (T2054 line 110 and the response). */
    static Money written(WorkingMoney amount) {
        return amount.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * Each subsidiary wound up into it: its account's components the parent's own from the day it receives its assets,
     * the parent deemed the same corporation (s. 87(2)(z.1), read by s. 88(1)(e.2)). The capital dividends it received
     * from one are then its own, "on a share of the capital stock of" no other corporation ((b)), as that one's paid to
     * it are none of Part 2A's payable: the same dividend, in neither.
     */
    static List<Day> woundUp(List<ReceivedOnWindingUp> received) {
        return received.stream()
                .map(w -> Day.builder()
                        .date(w.day())
                        .gains(Money.ZERO)
                        .giftedGains(Money.ZERO)
                        .received(w.capitalDividendsFromIt().negate())
                        .insurance(Money.ZERO)
                        .paid(Money.ZERO)
                        .transferred(partsOf(w))
                        .build())
                .toList();
    }

    /** A subsidiary's parts of its account passed to the parent on its winding-up (T2 Schedule 89 Part 2A). */
    static T2Schedule89Lines.WoundUpSubsidiary partsOf(ReceivedOnWindingUp w) {
        return T2Schedule89Lines.WoundUpSubsidiary.builder()
                .corporationId(w.subsidiary())
                .capitalGains(w.transferred().capitalGains())
                .capitalDividendsReceived(w.transferred().capitalDividendsReceived())
                .lifeInsurance(w.transferred().lifeInsurance())
                .capitalDividendsPayable(
                        w.transferred().capitalDividendsPayable().minus(w.capitalDividendsFromIt()))
                .build();
    }

    /**
     * A day's events: its ordinary gains, gifted securities gains, capital dividends received, life insurance proceeds
     * less their cost bases, and paid.
     */
    @Builder(toBuilder = true)
    record Day(
            LocalDate date,
            Money gains,
            Money giftedGains,
            Money received,
            Money insurance,
            Money paid,
            boolean separate,
            boolean onWindingUp,
            T2Schedule89Lines.@Nullable WoundUpSubsidiary transferred) {

        Day {
            requireNonNull(date);
            requireNonNull(gains);
            requireNonNull(giftedGains);
            requireNonNull(received);
            requireNonNull(insurance);
            requireNonNull(paid);
        }
    }

    /**
     * The account as the year goes: the opening, with the year's gains part above the opening's (s. 89(1) "capital
     * dividend account" (a)), its capital dividends received ((b)) and its life insurance proceeds less their cost
     * bases ((d), nil at least), less the capital dividends that became payable.
     */
    @Builder(toBuilder = true)
    record Running(
            NotionalAccounts opening,
            Function<LocalDate, Rate> nonTaxableShare,
            Map<Rate, Money> gainsByShare,
            Money giftedGains,
            Money received,
            Money insurance,
            Money paid,
            Money transferredGains,
            Money transferredInsurance,
            Money transferredPaid) {

        Running {
            requireNonNull(opening);
            requireNonNull(nonTaxableShare);
            gainsByShare = Maps.copyOf(gainsByShare);
            requireNonNull(giftedGains);
            requireNonNull(received);
            requireNonNull(insurance);
            requireNonNull(paid);
            requireNonNull(transferredGains);
            requireNonNull(transferredInsurance);
            requireNonNull(transferredPaid);
        }

        /** Its own gains part (s. 89(1) "capital dividend account" (a)), subsidiaries left out. */
        WorkingMoney ownNetGains() {
            return netGains(opening, gainsByShare, giftedGains);
        }

        /**
         * What the year's policies and the subsidiaries' parts add: the part changes the account only above zero, as
         * the gains part does.
         */
        Money lifeInsurance() {
            return insurance
                    .plus(transferredInsurance)
                    .atLeastZero()
                    .minus(opening.cdaLifeInsurance().atLeastZero());
        }

        /** What its own policies add, the subsidiaries' left out. */
        Money ownLifeInsurance() {
            return insurance.atLeastZero().minus(opening.cdaLifeInsurance().atLeastZero());
        }

        /** The account written at the cent: its working parts summed once. */
        Money balance() {
            return written(opening.cda()
                    .toWorking()
                    .plus(fromGains(opening, ownNetGains().plus(transferredGains.toWorking())))
                    .plus(received.toWorking())
                    .plus(lifeInsurance().toWorking())
                    .minus(paid.plus(transferredPaid).toWorking()));
        }
    }
}
