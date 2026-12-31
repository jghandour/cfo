package com.jagsits.financial.planning.investment;

import com.jagsits.financial.capital.CapitalPropertyCalculator;
import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.capital.CapitalPropertyTestUtils;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Yields;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.InvestmentId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.RequestCache;
import java.time.LocalDate;
import java.time.Year;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class PropertyTradesDeniedTest implements WithAssertions {

    private final CapitalPropertyCalculator calculator = CapitalPropertyTestUtils.calculator();

    /**
     * Alex's account holds XEQT worth $1,000 at a $1,500 cost base; he dies on December 31, 2030 and Sam, his spouse,
     * takes it at its cost (s. 70(6)). On June 1, 2031 she sells it all for $1,000, a $500 loss (s. 40(1)(b)), and on
     * June 15 buys $1,000 of it back, still hers at the 30 days' end: the loss is a superficial loss of hers (s. 54 (a),
     * (b)), nil (s. 40(2)(g)(i)), and added to the cost of what she bought (s. 53(1)(f)). It is Sam's denied loss on the
     * account, not Alex's, though the account's first owner is his. Worked from the Act before the engine ran
     * (2026-12-04).
     */
    @Test
    void aLossOnAPartTakenAtDeathIsDeniedToItsTaker() {
        var alex = PersonId.of("alex");
        var sam = PersonId.of("sam");
        var account = AccountId.of("alex-non-registered");
        var death = LocalDate.parse("2030-12-31");
        var portfolio = new Portfolio(List.of(Investment.builder()
                .id(InvestmentId.of("etf"))
                .security("XEQT")
                .balance(Money.of(1_000))
                .adjustedCostBase(Money.of(1_500))
                .annualReturnRate(Rate.ZERO)
                .build()));
        var deathYear = new PropertyTrades(Map.of(account, Set.of(alex)), Set.of());
        deathYear.disposedAtDeath(account, portfolio, PropertyTrades.positions(account, portfolio), death, Map.of());
        deathYear.passesAtDeath(account, portfolio, alex, sam, death);
        var trades = new PropertyTrades(Map.of(account, Set.of(sam)), Set.of());
        trades.opened(account, portfolio, LocalDate.parse("2031-01-01"));
        var before = PropertyTrades.positions(account, portfolio);
        portfolio.withdraw(Money.of(1_000));
        trades.traded(account, portfolio, before, LocalDate.parse("2031-06-01"), true);
        before = PropertyTrades.positions(account, portfolio);
        portfolio.deposit(Money.of(1_000));
        trades.traded(account, portfolio, before, LocalDate.parse("2031-06-15"), true);
        trades.merge(deathYear);
        var affiliation = new Affiliation() {
            @Override
            public Set<PartyId> of(PartyId party, Year year) {
                return Set.of(party);
            }

            @Override
            public CapitalPropertyRequest.YearAffiliations facts(Year year, Collection<PartyId> parties) {
                return CapitalPropertyRequest.YearAffiliations.builder()
                        .year(year)
                        .build();
            }

            @Override
            public Optional<LocalDate> findDateOfDeath(PersonId person) {
                return person.equals(alex) ? Optional.of(death) : Optional.empty();
            }
        };

        var denied = trades.denied(PropertyTrades.DeniedInputs.builder()
                .first(LocalDate.parse("2031-01-01"))
                .last(LocalDate.parse("2031-12-31"))
                .affiliation(affiliation)
                .own(Set.of(account))
                .windingUps(Map.of())
                .capitalPropertyCache(new RequestCache<>(calculator::calculate, 4))
                .superficialLossPeriodDays(CapitalPropertyTestUtils.rules().getSuperficialLossPeriodDays())
                .build());

        assertThat(denied.losses())
                .containsExactly(Map.entry(
                        PropertyTrades.AccountOwner.builder()
                                .account(account)
                                .owner(sam)
                                .build(),
                        Money.of(500)));
    }

    /**
     * A superficial loss on a bond (Schedule 3 line 15300) is classified in {@link PropertyTrades.Denied#bondLosses()}
     * as well as {@link PropertyTrades.Denied#losses()}.
     */
    @Test
    void bondSuperficialLossIsClassifiedInBondLosses() {
        var alex = PersonId.of("alex");
        var account = AccountId.of("alex-bonds");
        var portfolio = new Portfolio(List.of(Investment.builder()
                .id(InvestmentId.of("gov-bond"))
                .security("CAN-BOND")
                .type(Investment.Type.DEBT_OF_A_GOVERNMENT)
                .balance(Money.of(1_000))
                .adjustedCostBase(Money.of(1_400))
                .annualReturnRate(Rate.ZERO)
                .build()));
        var trades = new PropertyTrades(Map.of(account, Set.of(alex)), Set.of());
        trades.opened(account, portfolio, LocalDate.parse("2031-01-01"));
        var before = PropertyTrades.positions(account, portfolio);
        portfolio.withdraw(Money.of(1_000));
        trades.traded(account, portfolio, before, LocalDate.parse("2031-06-01"), true);
        before = PropertyTrades.positions(account, portfolio);
        portfolio.deposit(Money.of(1_000));
        trades.traded(account, portfolio, before, LocalDate.parse("2031-06-15"), true);

        var denied = trades.denied(PropertyTrades.DeniedInputs.builder()
                .first(LocalDate.parse("2031-01-01"))
                .last(LocalDate.parse("2031-12-31"))
                .affiliation(singleAffiliation())
                .own(Set.of(account))
                .windingUps(Map.of())
                .capitalPropertyCache(new RequestCache<>(calculator::calculate, 4))
                .superficialLossPeriodDays(CapitalPropertyTestUtils.rules().getSuperficialLossPeriodDays())
                .build());

        var key = PropertyTrades.AccountOwner.builder()
                .account(account)
                .owner(alex)
                .build();
        assertThat(denied.losses()).containsExactly(Map.entry(key, Money.of(400)));
        assertThat(denied.bondLosses()).containsExactly(Map.entry(key, Money.of(400)));
    }

    /**
     * When a 100% return-of-capital distribution is reinvested (DRIP), the s. 53(2)(h)(i.1) ACB reduction and the DRIP
     * ACB addition cancel to a net zero ACB change, yet the reinvested units are a real acquisition under ITA s. 54.
     */
    @Test
    void reinvestedRocDistributionIsTrackedAsSuperficialAcquisition() {
        var alex = PersonId.of("alex");
        var account = AccountId.of("alex-non-reg");
        var portfolio = new Portfolio(List.of(Investment.builder()
                .id(InvestmentId.of("roc-etf"))
                .security("ROC-ETF")
                .balance(Money.of(2_000))
                .adjustedCostBase(Money.of(3_000))
                .annualReturnRate(Rate.ZERO)
                .yields(Yields.builder().returnOfCapitalRate(Rate.of("0.10")).build())
                .build()));
        var trades = new PropertyTrades(Map.of(account, Set.of(alex)), Set.of());
        trades.opened(account, portfolio, LocalDate.parse("2031-01-01"));
        // Sell half ($1,000 proceeds, $1,500 ACB -> $500 loss) on June 1.
        var beforeSale = PropertyTrades.positions(account, portfolio);
        portfolio.withdraw(Money.of(1_000));
        trades.traded(account, portfolio, beforeSale, LocalDate.parse("2031-06-01"), true);

        // Grow over June 1..June 16 with REINVEST: 10% annualized ROC on $1,000 is positive, while net ACB change is 0.
        Money acbBefore = portfolio.costBaseAt(0);
        var flatMarket = Market.constant(
                Assumptions.builder()
                        .inflationRate(Rate.ZERO)
                        .wageGrowthRate(Rate.ZERO)
                        .shelterRate(Rate.ZERO)
                        .indexationRate(Rate.ZERO)
                        .build(),
                Year.of(2031));
        portfolio.grow(
                LocalDate.parse("2031-06-01"),
                LocalDate.parse("2031-06-16"),
                flatMarket,
                DistributionHandling.REINVEST);
        assertThat(portfolio.costBaseAt(0)).isEqualTo(acbBefore);
        assertThat(portfolio.reinvestedAt(0)).isGreaterThan(Money.ZERO);

        trades.reinvested(account, portfolio, LocalDate.parse("2031-06-15"));

        var denied = trades.denied(PropertyTrades.DeniedInputs.builder()
                .first(LocalDate.parse("2031-01-01"))
                .last(LocalDate.parse("2031-12-31"))
                .affiliation(singleAffiliation())
                .own(Set.of(account))
                .windingUps(Map.of())
                .capitalPropertyCache(new RequestCache<>(calculator::calculate, 4))
                .superficialLossPeriodDays(CapitalPropertyTestUtils.rules().getSuperficialLossPeriodDays())
                .build());

        var key = PropertyTrades.AccountOwner.builder()
                .account(account)
                .owner(alex)
                .build();
        assertThat(denied.losses().getOrDefault(key, Money.ZERO)).isGreaterThan(Money.ZERO);
    }

    /**
     * Cost-base additions on a joint account preserve the acquiring co-owner in
     * {@link PropertyTrades.Denied#toCostBaseByOwnerOn()}.
     */
    @Test
    void costAdditionsPreserveAcquiringCoOwnerOnJointAccount() {
        var alex = PersonId.of("alex");
        var sam = PersonId.of("sam");
        var sole = AccountId.of("alex-sole");
        var joint = AccountId.of("joint");
        var solePortfolio = new Portfolio(List.of(Investment.builder()
                .id(InvestmentId.of("etf"))
                .security("XEQT")
                .balance(Money.of(1_000))
                .adjustedCostBase(Money.of(1_500))
                .annualReturnRate(Rate.ZERO)
                .build()));
        var jointPortfolio = new Portfolio(List.of(Investment.builder()
                .id(InvestmentId.of("etf"))
                .security("XEQT")
                .balance(Money.ZERO)
                .adjustedCostBase(Money.ZERO)
                .annualReturnRate(Rate.ZERO)
                .build()));
        var trades = new PropertyTrades(
                Map.of(sole, Set.of(alex), joint, Set.of(alex, sam)),
                Set.of(),
                Map.of(joint, Map.of(alex, Rate.of("0.5"), sam, Rate.of("0.5"))));
        trades.opened(sole, solePortfolio, LocalDate.parse("2031-01-01"));
        trades.opened(joint, jointPortfolio, LocalDate.parse("2031-01-01"));
        var beforeSole = PropertyTrades.positions(sole, solePortfolio);
        solePortfolio.withdraw(Money.of(1_000));
        trades.traded(sole, solePortfolio, beforeSole, LocalDate.parse("2031-06-01"), true);
        var beforeJoint = PropertyTrades.positions(joint, jointPortfolio);
        jointPortfolio.deposit(Money.of(2_000));
        trades.traded(joint, jointPortfolio, beforeJoint, LocalDate.parse("2031-06-15"), true);

        var denied = trades.denied(PropertyTrades.DeniedInputs.builder()
                .first(LocalDate.parse("2031-01-01"))
                .last(LocalDate.parse("2031-12-31"))
                .affiliation(singleAffiliation())
                .own(Set.of(sole, joint))
                .windingUps(Map.of())
                .capitalPropertyCache(new RequestCache<>(calculator::calculate, 4))
                .superficialLossPeriodDays(CapitalPropertyTestUtils.rules().getSuperficialLossPeriodDays())
                .build());

        var heldInJoint =
                PropertyTrades.Held.of(joint, jointPortfolio.investments().getFirst());
        var alexTarget = PropertyTrades.HeldByOwner.builder()
                .held(heldInJoint)
                .owner(alex)
                .build();
        assertThat(denied.toCostBaseByOwnerOn()).containsKey(alexTarget);
        assertThat(Money.sum(
                        List.copyOf(denied.toCostBaseByOwnerOn().get(alexTarget).values())))
                .isEqualTo(Money.of(500));
    }

    private static Affiliation singleAffiliation() {
        return new Affiliation() {
            @Override
            public Set<PartyId> of(PartyId party, Year year) {
                return Set.of(party);
            }

            @Override
            public CapitalPropertyRequest.YearAffiliations facts(Year year, Collection<PartyId> parties) {
                return CapitalPropertyRequest.YearAffiliations.builder()
                        .year(year)
                        .build();
            }
        };
    }
}
