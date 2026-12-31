package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.capital.CapitalPropertyCalculator;
import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.capital.CapitalPropertyTestUtils;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Yields;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.InvestmentId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.ChequingAccount;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.GainSource;
import com.jagsits.financial.planning.household.funding.DrawdownPolicy;
import com.jagsits.financial.planning.investment.Affiliation;
import com.jagsits.financial.planning.investment.DistributionHandling;
import com.jagsits.financial.planning.investment.Investment;
import com.jagsits.financial.planning.investment.ListedHoldings;
import com.jagsits.financial.planning.investment.LossHarvesting;
import com.jagsits.financial.planning.investment.Portfolio;
import com.jagsits.financial.planning.investment.PropertyTrades;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Residence;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

/**
 * Focused unit tests for household investment fixes: joint-account s. 53(1)(f) {@link OwnerCosts} preservation,
 * cross-year superficial-loss ACB timing, cross-year loss attribution & bond classification, and s. 47(1) pooling
 * before non-electing death dispositions and ROC distributions.
 */
@NullMarked
class HouseholdInvestmentFixesTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final Residence ONTARIO =
            Residence.builder().from(LocalDate.MIN).province(Province.ON).build();

    private final CapitalPropertyCalculator capitalCalculator = CapitalPropertyTestUtils.calculator();

    private static Market flatMarket(Year year) {
        return Market.constant(
                Assumptions.builder()
                        .inflationRate(Rate.ZERO)
                        .wageGrowthRate(Rate.ZERO)
                        .shelterRate(Rate.ZERO)
                        .indexationRate(Rate.ZERO)
                        .build(),
                year);
    }

    /**
     * Applying an ITA s. 53(1)(f) cost-base addition to a joint account attributes the ACB bump to the acquiring
     * co-owner in {@link OwnerCosts} instead of splitting it 50/50 during {@link OwnerCosts#reconcile}.
     */
    @Test
    void jointAccountAddToCostBasePreservesAcquiringCoOwnerInOwnerCosts() {
        var jointId = AccountId.of("joint");
        var etf = Investment.builder()
                .id(InvestmentId.of("etf"))
                .security("XEQT")
                .balance(Money.of(2_000))
                .adjustedCostBase(Money.of(2_000))
                .annualReturnRate(Rate.ZERO)
                .build();
        var account = NonRegisteredAccount.builder()
                .id(jointId)
                .ownerId(ALEX)
                .coOwnerId(SAM)
                .ownerShare(Rate.of("0.5"))
                .holdings(ListedHoldings.builder().investments(List.of(etf)).build())
                .build();
        var ledger = HouseholdLedger.of(account, List.of(), Map.of(), Map.of());

        ledger.addToCostBase(PropertyTrades.Held.of(jointId, etf), ALEX, Money.of(500));

        var costs = ledger.findOwnerCosts().orElseThrow();
        assertThat(costs.costAt(ALEX, 0)).isEqualTo(Money.of(1_500));
        assertThat(costs.costAt(SAM, 0)).isEqualTo(Money.of(1_000));
        assertThat(ledger.portfolio().costBaseAt(0)).isEqualTo(Money.of(2_500));
    }

    /**
     * A December Year Y-1 loss repurchased in January Year Y has its s. 53(1)(f) ACB addition available as soon as the
     * 30-day window closes in Year Y (before subsequent Year Y sales/rebalances/deaths), not delayed until Dec 31.
     */
    @Test
    void crossYearSuperficialCostAdditionAppliesOnce30DayWindowCloses() {
        var accountId = AccountId.of("alex-non-reg");
        var etf = Investment.builder()
                .id(InvestmentId.of("etf"))
                .security("XEQT")
                .balance(Money.of(1_000))
                .adjustedCostBase(Money.of(1_500))
                .annualReturnRate(Rate.ZERO)
                .build();
        var account = NonRegisteredAccount.builder()
                .id(accountId)
                .ownerId(ALEX)
                .holdings(ListedHoldings.builder().investments(List.of(etf)).build())
                .build();
        var trades = new TradeRecord(
                singleAffiliation(),
                Map.of(),
                new RequestCache<>(capitalCalculator::calculate, 8),
                CapitalPropertyTestUtils.rules().getSuperficialLossPeriodDays());
        var portfolio = new Portfolio(List.of(etf));

        // Year 2030: sell at $500 loss on Dec 15, 2030 (no 2030 repurchase -> not denied when 2030 is filed).
        var booked2030 = new BookedFlows(List.of(account), trades, Year.of(2030));
        booked2030.openedProperties(accountId, portfolio, LocalDate.parse("2030-01-01"));
        var beforeSale = PropertyTrades.positions(accountId, portfolio);
        portfolio.withdraw(Money.of(1_000));
        booked2030.tradedProperties(accountId, portfolio, beforeSale, LocalDate.parse("2030-12-15"), true, Map.of());
        booked2030.filedProperties();

        // Year 2031: repurchase $1,000 on Jan 5, 2031 (30-day window closes Jan 14, 2031).
        var booked2031 = new BookedFlows(List.of(account), trades, Year.of(2031));
        booked2031.openedProperties(accountId, portfolio, LocalDate.parse("2031-01-01"));
        var beforeBuy = PropertyTrades.positions(accountId, portfolio);
        portfolio.deposit(Money.of(1_000));
        booked2031.tradedProperties(accountId, portfolio, beforeBuy, LocalDate.parse("2031-01-05"), true, Map.of());

        var priorAdded = new LinkedHashMap<PropertyTrades.HeldByOwner, SortedMap<LocalDate, Money>>();
        // On Jan 10 (before Jan 14 window close): nothing applied yet.
        assertThat(booked2031.takeCostAddedBefore(LocalDate.parse("2031-01-10"), Set.of(accountId), priorAdded))
                .isEmpty();

        // On Jan 15 (after Jan 14 window close): $500 ACB addition is immediately available before any Y+1 sale.
        var target = PropertyTrades.HeldByOwner.builder()
                .held(PropertyTrades.Held.of(accountId, etf))
                .owner(ALEX)
                .build();
        assertThat(booked2031.takeCostAddedBefore(LocalDate.parse("2031-01-15"), Set.of(accountId), priorAdded))
                .containsExactly(Map.entry(target, Money.of(500)));

        // Calling again on Feb 1 does not double-count it.
        assertThat(booked2031.takeCostAddedBefore(LocalDate.parse("2031-02-01"), Set.of(accountId), priorAdded))
                .isEmpty();
    }

    /**
     * Before applying return-of-capital distributions, {@link HouseholdGrowth} averages identical securities across an
     * owner's taxable accounts (ITA s. 47(1)) so a low-ACB account does not trigger a spurious s. 40(3) capital gain
     * while the owner's pooled ACB is positive.
     */
    @Test
    void householdGrowthPoolsIdenticalSecuritiesBeforeRoc() {
        var cashId = AccountId.of("chequing");
        var lowId = AccountId.of("non-reg-low");
        var highId = AccountId.of("non-reg-high");
        var rocYields = Yields.builder().returnOfCapitalRate(Rate.of("0.05")).build();

        var cash = ChequingAccount.builder()
                .id(cashId)
                .ownerId(ALEX)
                .balance(Money.ZERO)
                .annualReturnRate(Rate.ZERO)
                .cashFlowAccount(true)
                .build();
        var lowAccount = NonRegisteredAccount.builder()
                .id(lowId)
                .ownerId(ALEX)
                .distributions(DistributionHandling.PAY_OUT)
                .holdings(ListedHoldings.builder()
                        .investments(List.of(Investment.builder()
                                .id(InvestmentId.of("etf-low"))
                                .security("ROC-ETF")
                                .balance(Money.of(10_000))
                                .adjustedCostBase(Money.of(100))
                                .annualReturnRate(Rate.ZERO)
                                .yields(rocYields)
                                .build()))
                        .build())
                .build();
        var highAccount = NonRegisteredAccount.builder()
                .id(highId)
                .ownerId(ALEX)
                .distributions(DistributionHandling.PAY_OUT)
                .holdings(ListedHoldings.builder()
                        .investments(List.of(Investment.builder()
                                .id(InvestmentId.of("etf-high"))
                                .security("ROC-ETF")
                                .balance(Money.of(10_000))
                                .adjustedCostBase(Money.of(10_000))
                                .annualReturnRate(Rate.ZERO)
                                .yields(rocYields)
                                .build()))
                        .build())
                .build();

        var ledgers = new LinkedHashMap<AccountId, HouseholdLedger>();
        for (Account account : List.of(cash, lowAccount, highAccount)) {
            ledgers.put(account.getId(), HouseholdLedger.of(account, List.of(), Map.of(), Map.of()));
        }
        var trades = new TradeRecord(
                singleAffiliation(),
                Map.of(),
                new RequestCache<>(capitalCalculator::calculate, 4),
                CapitalPropertyTestUtils.rules().getSuperficialLossPeriodDays());
        var booked = new BookedFlows(List.of(cash, lowAccount, highAccount), trades, Year.of(2030));
        var growth = new HouseholdGrowth(
                flatMarket(Year.of(2030)),
                ledgers,
                _ -> ledgers.get(cashId),
                Set.of(),
                booked,
                new IdenticalProperties(ledgers.values()));

        growth.grow(LocalDate.parse("2030-01-01"), LocalDate.parse("2031-01-01"));

        // Pooled ACB was ($100 + $10,000) / 2 = $5,050 each; $500 ROC per account leaves $4,550 ACB and zero s. 40(3)
        // gain.
        var rocGains = booked.flows().stream()
                .filter(f -> f instanceof HouseholdFlow.RealizedGain g && g.source() == GainSource.RETURN_OF_CAPITAL)
                .toList();
        assertThat(rocGains).isEmpty();
        assertThat(ledgers.get(lowId).portfolio().costBaseAt(0)).isEqualTo(Money.of(4_550));
        assertThat(ledgers.get(highId).portfolio().costBaseAt(0)).isEqualTo(Money.of(4_550));
    }

    /**
     * Before non-electing death dispositions (ITA s. 70(5)), {@link AccountsAtDeath} averages identical securities
     * across the dying owner's taxable accounts (ITA s. 47(1)).
     */
    @Test
    void accountsAtDeathPoolsIdenticalSecuritiesForNonElectingDeath() {
        var acct1Id = AccountId.of("non-reg-1");
        var acct2Id = AccountId.of("non-reg-2");
        var acct1 = NonRegisteredAccount.builder()
                .id(acct1Id)
                .ownerId(ALEX)
                .passesBy(PassesBy.PRIMARY_WILL)
                .holdings(ListedHoldings.builder()
                        .investments(List.of(Investment.builder()
                                .id(InvestmentId.of("etf-1"))
                                .security("XEQT")
                                .balance(Money.of(10_000))
                                .adjustedCostBase(Money.of(2_000))
                                .annualReturnRate(Rate.ZERO)
                                .build()))
                        .build())
                .build();
        var acct2 = NonRegisteredAccount.builder()
                .id(acct2Id)
                .ownerId(ALEX)
                .passesBy(PassesBy.PRIMARY_WILL)
                .holdings(ListedHoldings.builder()
                        .investments(List.of(Investment.builder()
                                .id(InvestmentId.of("etf-2"))
                                .security("XEQT")
                                .balance(Money.of(10_000))
                                .adjustedCostBase(Money.of(8_000))
                                .annualReturnRate(Rate.ZERO)
                                .build()))
                        .build())
                .build();
        var ledger1 = HouseholdLedger.of(acct1, List.of(), Map.of(), Map.of());
        var ledger2 = HouseholdLedger.of(acct2, List.of(), Map.of(), Map.of());
        var ledgers = List.of(ledger1, ledger2);
        var identical = new IdenticalProperties(ledgers);

        var alex = Taxpayer.builder()
                .id(ALEX)
                .birthDate(LocalDate.parse("1960-01-01"))
                .residences(List.of(ONTARIO))
                .opening(Taxpayer.Opening.builder()
                        .undeductedRrspPremiums(Money.ZERO)
                        .build())
                .build();
        var timeline = Timeline.of(LocalDate.parse("2030-01-01"), List.of(alex));
        var events = LifeEvents.of(List.of(LifeEvent.Death.builder()
                .personId(ALEX)
                .date(LocalDate.parse("2030-12-31"))
                .build()));
        var policy = DrawdownPolicy.builder().funding((_, _, _) -> Map.of()).build();
        var context = YearStep.YearContext.builder()
                .year(Year.of(2030))
                .timeline(timeline)
                .events(events)
                .market(flatMarket(Year.of(2030)))
                .policy(policy)
                .earnings(Earnings.none())
                .plannedIncome(YearIncome.of(List.of()))
                .stages(new RetirementAccountStages(Year.of(2030), timeline, policy, events))
                .lossHarvesting(LossHarvesting.of(false))
                .charitableGiftsByWill(Map.of())
                .build();

        var observedCosts = new ArrayList<Money>();
        var dispositions = new DeathDispositions() {
            @Override
            public List<Paid> plans(Death death, List<Plan> plans) {
                return List.of();
            }

            @Override
            public Sold account(Death death, Held held) {
                held.holdings().forEach(h -> observedCosts.add(h.cost()));
                var gains = held.holdings().stream()
                        .map(h -> h.value().minus(h.cost()))
                        .toList();
                return Sold.builder()
                        .rolledOver(false)
                        .gains(gains)
                        .sold(List.of())
                        .build();
            }
        };

        var trades = new TradeRecord(
                singleAffiliation(),
                Map.of(),
                new RequestCache<>(capitalCalculator::calculate, 4),
                CapitalPropertyTestUtils.rules().getSuperficialLossPeriodDays());
        var booked = new BookedFlows(List.of(acct1, acct2), trades, Year.of(2030));
        var pooled = new ArrayList<PersonId>();
        var books = (YearBooks) java.lang.reflect.Proxy.newProxyInstance(
                YearBooks.class.getClassLoader(),
                new Class<?>[] {YearBooks.class},
                (_, method, args) -> switch (method.getName()) {
                    case "ledgers" -> ledgers;
                    case "booked" -> booked;
                    case "averageIdentical" -> {
                        PersonId owner = (PersonId) args[0];
                        pooled.add(owner);
                        identical.average(owner);
                        yield null;
                    }
                    case "taxAsSoldAtDeath" -> null;
                    default -> throw new UnsupportedOperationException(method.getName());
                });

        new AccountsAtDeath().run(dispositions, context, books, LocalDate.parse("2030-12-31"));

        assertThat(pooled).containsExactly(ALEX);
        // Both accounts' XEQT ACB averaged from ($2,000, $8,000) to ($5,000, $5,000) before s. 70(5) disposition.
        assertThat(observedCosts).containsExactly(Money.of(5_000), Money.of(5_000));
    }

    /**
     * Cross-year superficial-loss rework routes denied losses through Year Y's persisted loss attribution weights
     * (ITA ss. 74.2(1)(b), (e), 75(2)) and separates bond denials into {@code bondsGainOrLoss} (Schedule 3 line 15300).
     */
    @Test
    void superficialReworkAttributesLossesAndSeparatesBonds() {
        var samAccount = AccountId.of("sam-non-reg");
        var samOwner = PropertyTrades.AccountOwner.builder()
                .account(samAccount)
                .owner(SAM)
                .build();
        // $1,000 total denied on Sam's account: $700 shares (60% Alex / 40% Sam), $300 bonds (100% Alex).
        var denied = PropertyTrades.Denied.NONE.toBuilder()
                .losses(Map.of(samOwner, Money.of(1_000)))
                .bondLosses(Map.of(samOwner, Money.of(300)))
                .build();

        var changes = SuperficialRework.lossChanges(denied, (account, owner, bond) -> {
            if (account.equals(samAccount) && owner.equals(SAM)) {
                return bond ? Map.of(ALEX, Money.of(500)) : Map.of(ALEX, Money.of(600), SAM, Money.of(400));
            }
            return null;
        });

        assertThat(changes).containsOnlyKeys(ALEX, SAM);
        assertThat(changes.get(ALEX).lines().sharesGainOrLoss()).isEqualTo(Money.of(420));
        assertThat(changes.get(ALEX).lines().bondsGainOrLoss()).isEqualTo(Money.of(300));
        assertThat(changes.get(SAM).lines().sharesGainOrLoss()).isEqualTo(Money.of(280));
        assertThat(changes.get(SAM).lines().bondsGainOrLoss()).isEqualTo(Money.ZERO);
    }

    /**
     * In-account {@link Investment.Type#CASH} holdings are skipped when asking the property at death calculator, so a
     * surviving-spouse account with {@code electedOutOfSpousalRolloverShare: 1.0} still takes the whole-account path
     * while keeping {@code gains} and {@code sold} aligned to portfolio indices (and an all-cash account skips the
     * calculator cleanly).
     */
    @Test
    void accountsAtDeathSkipsCashHoldingSoWholeAccountElectionOutWorks() {
        var wholeId = AccountId.of("non-reg-whole");
        var partialId = AccountId.of("non-reg-partial");
        var cashOnlyId = AccountId.of("non-reg-cash-only");
        var wholeAcct = NonRegisteredAccount.builder()
                .id(wholeId)
                .ownerId(ALEX)
                .passesBy(PassesBy.PRIMARY_WILL)
                .holdings(ListedHoldings.builder()
                        .investments(List.of(
                                Investment.builder()
                                        .id(InvestmentId.of("cash"))
                                        .type(Investment.Type.CASH)
                                        .balance(Money.of(5_000))
                                        .adjustedCostBase(Money.of(5_000))
                                        .annualReturnRate(Rate.ZERO)
                                        .build(),
                                Investment.builder()
                                        .id(InvestmentId.of("bond"))
                                        .type(Investment.Type.DEBT_OF_A_GOVERNMENT)
                                        .balance(Money.of(10_000))
                                        .adjustedCostBase(Money.of(6_000))
                                        .annualReturnRate(Rate.ZERO)
                                        .electedOutOfSpousalRolloverShare(Rate.ONE)
                                        .build()))
                        .build())
                .build();
        var partialAcct = NonRegisteredAccount.builder()
                .id(partialId)
                .ownerId(ALEX)
                .passesBy(PassesBy.PRIMARY_WILL)
                .holdings(ListedHoldings.builder()
                        .investments(List.of(
                                Investment.builder()
                                        .id(InvestmentId.of("cash-p"))
                                        .type(Investment.Type.CASH)
                                        .balance(Money.of(5_000))
                                        .adjustedCostBase(Money.of(5_000))
                                        .annualReturnRate(Rate.ZERO)
                                        .build(),
                                Investment.builder()
                                        .id(InvestmentId.of("stock-p"))
                                        .balance(Money.of(10_000))
                                        .adjustedCostBase(Money.of(6_000))
                                        .annualReturnRate(Rate.ZERO)
                                        .electedOutOfSpousalRolloverShare(Rate.of("0.5"))
                                        .build()))
                        .build())
                .build();
        var cashOnlyAcct = NonRegisteredAccount.builder()
                .id(cashOnlyId)
                .ownerId(ALEX)
                .passesBy(PassesBy.PRIMARY_WILL)
                .holdings(ListedHoldings.builder()
                        .investments(List.of(Investment.builder()
                                .id(InvestmentId.of("cash-only"))
                                .type(Investment.Type.CASH)
                                .balance(Money.of(4_000))
                                .adjustedCostBase(Money.of(4_000))
                                .annualReturnRate(Rate.ZERO)
                                .build()))
                        .build())
                .build();
        var ledgers = List.of(
                HouseholdLedger.of(wholeAcct, List.of(), Map.of(), Map.of()),
                HouseholdLedger.of(partialAcct, List.of(), Map.of(), Map.of()),
                HouseholdLedger.of(cashOnlyAcct, List.of(), Map.of(), Map.of()));
        var alex = Taxpayer.builder()
                .id(ALEX)
                .birthDate(LocalDate.parse("1960-01-01"))
                .residences(List.of(ONTARIO))
                .opening(Taxpayer.Opening.builder()
                        .undeductedRrspPremiums(Money.ZERO)
                        .build())
                .build();
        var sam = Taxpayer.builder()
                .id(SAM)
                .birthDate(LocalDate.parse("1960-01-01"))
                .residences(List.of(ONTARIO))
                .opening(Taxpayer.Opening.builder()
                        .undeductedRrspPremiums(Money.ZERO)
                        .build())
                .build();
        var timeline = Timeline.of(LocalDate.parse("2030-01-01"), List.of(alex, sam));
        var events = LifeEvents.of(List.of(
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2000-01-01"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2030-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2040-12-31"))
                        .build()));
        var policy = DrawdownPolicy.builder().funding((_, _, _) -> Map.of()).build();
        var context = YearStep.YearContext.builder()
                .year(Year.of(2030))
                .timeline(timeline)
                .events(events)
                .market(flatMarket(Year.of(2030)))
                .policy(policy)
                .earnings(Earnings.none())
                .plannedIncome(YearIncome.of(List.of()))
                .stages(new RetirementAccountStages(Year.of(2030), timeline, policy, events))
                .lossHarvesting(LossHarvesting.of(false))
                .charitableGiftsByWill(Map.of())
                .build();

        var holdingsSentByAccount = new LinkedHashMap<String, List<DeathDispositions.Holding>>();
        var dispositions = new DeathDispositions() {
            @Override
            public List<Paid> plans(Death death, List<Plan> plans) {
                return List.of();
            }

            @Override
            public Sold account(Death death, Held held) {
                holdingsSentByAccount.put(held.id(), held.holdings());
                var gains = new ArrayList<Money>();
                var sold = new ArrayList<Rate>();
                boolean anyRolledOver = false;
                for (var h : held.holdings()) {
                    Rate elected = h.elected();
                    if (held.toSpouse() && !elected.equals(Rate.ONE)) {
                        anyRolledOver = true;
                    }
                    Rate soldShare = held.toSpouse() ? elected : Rate.ONE;
                    sold.add(soldShare);
                    gains.add(h.value()
                            .minus(h.cost())
                            .times(soldShare)
                            .toMoney(
                                    com.jagsits.financial.common.form.Precision.CENTS, java.math.RoundingMode.HALF_UP));
                }
                return Sold.builder()
                        .rolledOver(anyRolledOver)
                        .gains(gains)
                        .sold(sold)
                        .build();
            }
        };

        var trades = new TradeRecord(
                singleAffiliation(),
                Map.of(),
                new RequestCache<>(capitalCalculator::calculate, 4),
                CapitalPropertyTestUtils.rules().getSuperficialLossPeriodDays());
        var booked = new BookedFlows(List.of(wholeAcct, partialAcct, cashOnlyAcct), trades, Year.of(2030));
        var wholeSoldGains = new LinkedHashMap<AccountId, List<Money>>();
        var partialSoldRates = new LinkedHashMap<AccountId, List<Rate>>();
        var partialSoldGains = new LinkedHashMap<AccountId, List<Money>>();
        @SuppressWarnings("unchecked")
        var books = (YearBooks) java.lang.reflect.Proxy.newProxyInstance(
                YearBooks.class.getClassLoader(),
                new Class<?>[] {YearBooks.class},
                (_, method, args) -> switch (method.getName()) {
                    case "ledgers" -> ledgers;
                    case "booked" -> booked;
                    case "averageIdentical" -> null;
                    case "taxAsSoldAtDeath" -> {
                        var ledger = (HouseholdLedger) args[0];
                        wholeSoldGains.put(ledger.account().getId(), (List<Money>) args[1]);
                        yield null;
                    }
                    case "taxPartsAsSoldAtDeath" -> {
                        var ledger = (HouseholdLedger) args[0];
                        partialSoldRates.put(ledger.account().getId(), (List<Rate>) args[2]);
                        partialSoldGains.put(ledger.account().getId(), (List<Money>) args[3]);
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });

        var result = new AccountsAtDeath().run(dispositions, context, books, LocalDate.parse("2030-12-31"));

        // Cash holdings were excluded from PropertyAtDeath calls; cash-only account did not call the calculator at all.
        assertThat(holdingsSentByAccount).containsOnlyKeys(wholeId.value(), partialId.value());
        assertThat(holdingsSentByAccount.get(wholeId.value())).hasSize(1);
        assertThat(holdingsSentByAccount.get(partialId.value())).hasSize(1);

        // Whole-account 1.0 election out took taxAsSoldAtDeath (not taxPartsAsSoldAtDeath) with index-aligned gains.
        assertThat(wholeSoldGains).containsExactly(Map.entry(wholeId, List.of(Money.ZERO, Money.of(4_000))));
        assertThat(result.inheritances().get(wholeId).rolledOver()).isEqualTo(Rate.ZERO);

        // Partial 0.5 election out kept cash at index 0 (Rate.ZERO, Money.ZERO) and stock at index 1.
        assertThat(partialSoldRates).containsExactly(Map.entry(partialId, List.of(Rate.ZERO, Rate.of("0.5"))));
        assertThat(partialSoldGains).containsExactly(Map.entry(partialId, List.of(Money.ZERO, Money.of(2_000))));

        // All-cash account rolled over cleanly to surviving spouse with Rate.ONE.
        assertThat(result.inheritances().get(cashOnlyId).rolledOver()).isEqualTo(Rate.ONE);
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
