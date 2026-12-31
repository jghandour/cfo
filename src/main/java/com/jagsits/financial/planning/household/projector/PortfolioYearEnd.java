package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.investment.Portfolio;
import com.jagsits.financial.planning.investment.RealizeGains;
import com.jagsits.financial.planning.investment.YearEndTrades;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;

/**
 * December 31 for holdings ({@link YearEndTrades}): a non-registered account's loss harvested as far as it offsets its
 * holders' capital gains of the year (a joint account's as far as each holder's share does); each sale at its owners'
 * average cost of the security (s. 47(1)).
 */
final class PortfolioYearEnd implements YearStep {

    @Override
    public void run(YearContext context, YearBooks books, LocalDate date) {
        YearEndTrades.run(
                new Trades(context, books, date),
                context.year(),
                context.market(),
                context.timeline().yearFactor(context.year()),
                context.lossHarvesting());
    }

    @RequiredArgsConstructor
    private static final class Trades implements YearEndTrades.Books<HouseholdLedger> {

        private final YearContext context;
        private final YearBooks books;
        private final LocalDate date;

        @Override
        public List<HouseholdLedger> accounts() {
            return books.ledgers().stream()
                    .filter(ledger -> ledger.findPortfolio().isPresent())
                    .toList();
        }

        @Override
        public Optional<RealizeGains> findGainsToRealize(HouseholdLedger ledger) {
            return ledger.account().findGainsToRealize();
        }

        @Override
        public void rebalance(HouseholdLedger ledger) {
            books.rebalance(ledger, date);
        }

        @Override
        public void averageIdentical(HouseholdLedger ledger) {
            books.averageIdentical(ledger);
        }

        @Override
        public void realize(HouseholdLedger ledger, Function<Portfolio, Money> sale) {
            books.realize(ledger, sale, date);
        }

        @Override
        public Money harvest(HouseholdLedger ledger, Function<Portfolio, Money> sale) {
            return books.harvest(ledger, sale, date);
        }

        @Override
        public boolean holdsSwitchedFund(HouseholdLedger ledger) {
            return ledger.portfolio().anySwitched();
        }

        @Override
        public YearEndTrades.HarvestRoom<HouseholdLedger> harvestRoom() {
            return new GainsByPerson(gainsByPerson(context, books));
        }
    }

    @RequiredArgsConstructor
    private static final class GainsByPerson implements YearEndTrades.HarvestRoom<HouseholdLedger> {

        private final Map<PersonId, Money> unused;

        @Override
        public Optional<Money> findRoom(HouseholdLedger ledger) {
            if (!ledger.account().taxesGains()) {
                return Optional.empty();
            }
            Money room = null;
            for (var holder : ledger.account().holderShares().entrySet()) {
                if (holder.getValue().isPositive()) {
                    Money theirs = unused.getOrDefault(holder.getKey(), Money.ZERO)
                            .atLeastZero()
                            .dividedBy(holder.getValue())
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                    room = room == null ? theirs : room.min(theirs);
                }
            }
            return Optional.ofNullable(room);
        }

        @Override
        public void harvested(HouseholdLedger ledger, Money loss) {
            ledger.account()
                    .holderShares()
                    .forEach((holder, share) -> unused.merge(
                            holder, loss.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP), Money::plus));
        }
    }

    private static Map<PersonId, Money> gainsByPerson(YearContext context, YearBooks books) {
        var gains = new HashMap<PersonId, Money>();
        var earnings = books.booked().earnings();
        for (var ledger : books.ledgers()) {
            if (ledger.account().taxesGains()) {
                Money accountGains = earnings.capitalGains(ledger.account().getId());
                ledger.account()
                        .holderShares()
                        .forEach((holder, share) -> gains.merge(
                                holder,
                                accountGains.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP),
                                Money::plus));
            }
        }
        context.timeline()
                .people()
                .forEach(p -> gains.merge(p.getId(), books.booked().ownersGains(p.getId()), Money::plus));
        return gains;
    }
}
