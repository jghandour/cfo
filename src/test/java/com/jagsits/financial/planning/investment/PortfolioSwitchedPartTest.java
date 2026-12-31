package com.jagsits.financial.planning.investment;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.InvestmentId;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A holding after a harvest is two properties: the units it kept and the units switched into the similar fund, each with
 * its own cost base (docs/model/projection.md).
 */
class PortfolioSwitchedPartTest implements WithAssertions {

    /** $100 of units that cost $150: a $50 loss. */
    private static Portfolio holding() {
        return new Portfolio(List.of(Investment.builder()
                .id(InvestmentId.of("fund"))
                .security("FUND")
                .balance(Money.of(100))
                .adjustedCostBase(Money.of(150))
                .annualReturnRate(Rate.ZERO)
                .build()));
    }

    @Test
    void aWholeHarvestSwitchesEveryUnitAtItsValue() {
        var portfolio = holding();
        assertThat(portfolio.harvestLosses(Money.of(50), _ -> {})).isEqualTo(Money.of(-50));
        assertThat(portfolio.switchedAt(0)).isEqualByComparingTo(Rate.ONE);
        assertThat(portfolio.switchedCostAt(0)).isEqualTo(Money.of(100));
    }

    /** $20 of the $50 loss: two-fifths of the units sold, $40 of them, switched at $40. */
    @Test
    void aPartHarvestSwitchesItsShareOfTheUnits() {
        var portfolio = holding();
        portfolio.harvestLosses(Money.of(20), _ -> {});
        assertThat(portfolio.switchedAt(0)).isEqualByComparingTo(Rate.of("0.4"));
        assertThat(portfolio.switchedCostAt(0)).isEqualTo(Money.of(40));
        assertThat(portfolio.costBase()).isEqualTo(Money.of(130));
    }

    /** A sale takes from both parts by their units; a purchase buys the switched fund. */
    @Test
    void saleAndPurchaseAfterAHarvest() {
        var portfolio = holding();
        portfolio.harvestLosses(Money.of(20), _ -> {});
        portfolio.withdraw(Money.of(50));
        assertThat(portfolio.switchedAt(0)).isEqualByComparingTo(Rate.of("0.4"));
        assertThat(portfolio.switchedCostAt(0)).isEqualTo(Money.of(20));
        portfolio.deposit(Money.of(50));
        assertThat(portfolio.switchedAt(0)).isEqualByComparingTo(Rate.of("0.7"));
        assertThat(portfolio.switchedCostAt(0)).isEqualTo(Money.of(70));
    }

    /**
     * Exact half-cent check: $0.06 switched cost kept at 1/12 ($0.10 of $1.20) is $0.005, which rounds up to $0.01
     * with exact {@link Ratio} (a 16-digit {@link Rate} of 0.0833333333333333 would cut it under half a cent to $0).
     */
    @Test
    void aPartialSaleAtOneTwelfthRoundsExactHalfCentSwitchedCostUp() {
        var portfolio = new Portfolio(List.of(Investment.builder()
                .id(InvestmentId.of("fund"))
                .security("FUND")
                .balance(Money.of("1.20"))
                .adjustedCostBase(Money.of("1.80"))
                .annualReturnRate(Rate.ZERO)
                .build()));
        // Harvest $0.03 of the $0.60 loss: $0.06 switches into the similar fund.
        portfolio.harvestLosses(Money.of("0.03"), _ -> {});
        assertThat(portfolio.switchedCostAt(0)).isEqualTo(Money.of("0.06"));
        // Withdraw $1.10 leaving $0.10: kept = 1/12, switched cost = $0.06 * 1/12 = $0.005 -> $0.01.
        portfolio.withdraw(Money.of("1.10"));
        assertThat(portfolio.switchedCostAt(0)).isEqualTo(Money.of("0.01"));
    }

    /**
     * s. 47 pools the security's units only: $100 at $150 harvested whole (all switched, $100 at $100) and $100 at $50
     * of the same security elsewhere: the second keeps its own cost.
     */
    @Test
    void poolingLeavesTheSwitchedPartOut() {
        var harvested = holding();
        harvested.harvestLosses(Money.of(50), _ -> {});
        var other = other();
        Portfolio.averageIdentical(List.of(whole(harvested), whole(other)));
        assertThat(other.costBase()).isEqualTo(Money.of(50));
        assertThat(harvested.costBase()).isEqualTo(Money.of(100));
    }

    /**
     * Half the loss harvested: half the units switched ($50 at $50), the security's $50 at $75 pools with $100 at $50:
     * $125 over $150 of value, so $41.67 and $83.33; the switched part keeps its $50.
     */
    @Test
    void poolingTakesTheSecuritysUnits() {
        var harvested = holding();
        harvested.harvestLosses(Money.of(25), _ -> {});
        var other = other();
        Portfolio.averageIdentical(List.of(whole(harvested), whole(other)));
        assertThat(other.costBase()).isEqualTo(Money.of("83.33"));
        assertThat(harvested.costBase()).isEqualTo(Money.of("91.67"));
    }

    /**
     * ITA s. 53(1)(f) adds a denied loss on the original security only to original units, never to the non-identical
     * switched fund, and weights across holdings by original value rather than total value.
     */
    @Test
    void addToCostBaseOnOriginalLeavesSwitchedCostUntouched() {
        var account = AccountId.of("non-reg");
        var harvested = Investment.builder()
                .id(InvestmentId.of("fund-a"))
                .security("FUND")
                .balance(Money.of(100))
                .adjustedCostBase(Money.of(150))
                .annualReturnRate(Rate.ZERO)
                .build();
        var pure = Investment.builder()
                .id(InvestmentId.of("fund-b"))
                .security("FUND")
                .balance(Money.of(50))
                .adjustedCostBase(Money.of(50))
                .annualReturnRate(Rate.ZERO)
                .build();
        var portfolio = new Portfolio(List.of(harvested, pure));
        // Harvest $25 of $50 loss on fund-a: $50 switched (cost $50), $50 original (cost $75).
        portfolio.harvestLosses(Money.of(25), _ -> {});
        assertThat(portfolio.switchedCostAt(0)).isEqualTo(Money.of(50));

        // Original value is $50 in fund-a and $50 in fund-b (50/50), so $20 splits $10 / $10.
        var originalHeld = PropertyTrades.Held.of(account, harvested);
        var added = portfolio.addToCostBase(originalHeld, Money.of(20));

        assertThat(added).containsExactly(Money.of(10), Money.of(10));
        assertThat(portfolio.costBaseAt(0)).isEqualTo(Money.of(135));
        assertThat(portfolio.switchedCostAt(0)).isEqualTo(Money.of(50));
        assertThat(portfolio.costBaseAt(1)).isEqualTo(Money.of(60));
    }

    /**
     * A denied loss on the switched fund itself matches {@link PropertyTrades.Held#holds} and adds only to the switched
     * units' cost base (ITA s. 53(1)(f)).
     */
    @Test
    void addToCostBaseOnSwitchedTargetsSwitchedCostOnly() {
        var account = AccountId.of("non-reg");
        var portfolio = holding();
        // Harvest $20 of $50 loss: $40 switched (cost $40), $60 original (cost $90).
        portfolio.harvestLosses(Money.of(20), _ -> {});
        var inv = portfolio.investments().getFirst();
        var switchedHeld = PropertyTrades.Held.switchedOf(account, inv);

        assertThat(switchedHeld.isSwitched()).isTrue();
        assertThat(switchedHeld.holds(inv)).isTrue();

        var added = portfolio.addToCostBase(switchedHeld, Money.of(15));

        assertThat(added).containsExactly(Money.of(15));
        assertThat(portfolio.costBaseAt(0)).isEqualTo(Money.of(145));
        assertThat(portfolio.switchedCostAt(0)).isEqualTo(Money.of(55));
    }

    private static Portfolio other() {
        return new Portfolio(List.of(Investment.builder()
                .id(InvestmentId.of("fund"))
                .security("FUND")
                .balance(Money.of(100))
                .adjustedCostBase(Money.of(50))
                .annualReturnRate(Rate.ZERO)
                .build()));
    }

    private static PooledHoldings whole(Portfolio portfolio) {
        return new PooledHoldings() {
            @Override
            public Portfolio portfolio() {
                return portfolio;
            }

            @Override
            public Money valueAt(int index) {
                return portfolio.valueAt(index);
            }

            @Override
            public Money costBaseAt(int index) {
                return portfolio.costBaseAt(index);
            }

            @Override
            public void setCostBaseAt(int index, Money cost) {
                portfolio.adjustCostBaseAt(index, cost.minus(portfolio.costBaseAt(index)));
            }
        };
    }
}
