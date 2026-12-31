package com.jagsits.financial.planning.investment;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.planning.common.Market;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Year end for an owner's holdings (December 31 for the household; the corporation's taxation year end for a
 * corporation): each account's holdings traded back to their
 * target weights where it rebalances, then each account's planned gain (realizeGains), realized by selling and buying
 * back: every account's sale first, at its owners' average cost of each security (s. 47(1)), and only then the units
 * bought back joining the pool, as a planner realizing an owner's gains in several accounts of a security would; then
 * its holdings below their cost sold and switched (the plan's loss harvesting, {@link #harvest}), as far as the loss
 * offsets its owners' capital gains of the year. How a sale is booked, at what cost (s. 47(1)), and whose gains a loss offsets
 * are each side's.
 */
public final class YearEndTrades {

    private YearEndTrades() {}

    public interface Books<A> {

        List<A> accounts();

        Optional<RealizeGains> findGainsToRealize(A account);

        void rebalance(A account);

        /** Its owners' cost base of each security in it averaged over their accounts (s. 47(1)). */
        void averageIdentical(A account);

        /** The sale at the cost the last averaging left, then the units bought back. */
        void realize(A account, Function<Portfolio, Money> sale);

        /**
         * Returns the loss realized, negative.
         */
        Money harvest(A account, Function<Portfolio, Money> sale);

        /** Some holding in it has units a harvest switched into the similar fund. */
        boolean holdsSwitchedFund(A account);

        /**
         * The owners' capital gains of the year so far, once the planned gains are realized.
         */
        HarvestRoom<A> harvestRoom();
    }

    public interface HarvestRoom<A> {

        /**
         * The most the account's loss harvesting may realize; empty: none is harvested in it.
         */
        Optional<Money> findRoom(A account);

        void harvested(A account, Money loss);
    }

    public static <A> void run(
            Books<A> books, Year year, Market market, Factor yearFactor, LossHarvesting lossHarvesting) {
        run(books, Years.lastDay(year), market, yearFactor, lossHarvesting);
    }

    public static <A> void run(
            Books<A> books, LocalDate yearEnd, Market market, Factor yearFactor, LossHarvesting lossHarvesting) {
        var accounts = books.accounts();
        accounts.forEach(books::rebalance);
        var realizing = new ArrayList<A>();
        var gainsToRealize = new ArrayList<RealizeGains>();
        for (var account : accounts) {
            books.findGainsToRealize(account)
                    .filter(gains -> gains.getSpan().covers(yearEnd))
                    .ifPresent(gains -> {
                        realizing.add(account);
                        gainsToRealize.add(gains);
                    });
        }
        realizing.forEach(books::averageIdentical);
        for (int i = 0; i < realizing.size(); i++) {
            var gains = gainsToRealize.get(i);
            books.realize(realizing.get(i), p -> gains.applyTo(p, yearEnd, market, yearFactor));
        }
        harvest(books, accounts, lossHarvesting);
    }

    /**
     * The security's own units below cost first, sold for the similar fund; then, with the room left, the switched
     * fund's units below their cost sold for the security again, but for a security whose own units were just sold
     * for the fund in any account: buying them back would make that loss superficial (s. 54 (a)).
     */
    private static <A> void harvest(Books<A> books, List<A> accounts, LossHarvesting lossHarvesting) {
        var room = books.harvestRoom();
        var soldForFund = new ArrayList<Investment>();
        for (var account : accounts) {
            room.findRoom(account)
                    .ifPresent(most -> room.harvested(
                            account, books.harvest(account, p -> lossHarvesting.harvest(p, most, soldForFund::add))));
        }
        for (var account : accounts) {
            if (books.holdsSwitchedFund(account)) {
                room.findRoom(account)
                        .ifPresent(most -> room.harvested(
                                account,
                                books.harvest(
                                        account,
                                        p -> lossHarvesting.harvestSwitched(
                                                p,
                                                most,
                                                i -> soldForFund.stream().noneMatch(sold -> sameProperty(sold, i))))));
            }
        }
    }

    /** A named security is the same property in every account; a holding that names none is only itself. */
    private static boolean sameProperty(Investment sold, Investment held) {
        return sold.findSecurity().isPresent() ? sold.findSecurity().equals(held.findSecurity()) : sold.equals(held);
    }
}
