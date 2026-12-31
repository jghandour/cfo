package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.SpousalLoanId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.registered.FhsaCalculator;
import com.jagsits.financial.personal.registered.FhsaRules;
import com.jagsits.financial.personal.registered.RrspCalculator;
import com.jagsits.financial.personal.registered.TfsaCalculator;
import com.jagsits.financial.planning.account.AccountStage;
import com.jagsits.financial.planning.account.ChequingAccount;
import com.jagsits.financial.planning.account.FhsaAccount;
import com.jagsits.financial.planning.account.RrspAccount;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.household.funding.DrawdownPolicy;
import com.jagsits.financial.planning.household.loan.SpousalLoanYear;
import com.jagsits.financial.planning.household.projector.YearStep.YearContext;
import com.jagsits.financial.planning.investment.LossHarvesting;
import com.jagsits.financial.planning.investment.Portfolio;
import com.jagsits.financial.planning.investment.SummaryHoldings;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Person;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

@NullMarked
class FhsaMaturityTest implements WithAssertions {

    private static final PersonId PARENT = PersonId.of("parent");
    private static final PersonId DEP = PersonId.of("dep");
    private static final Year YEAR = Year.of(2038);

    @Test
    void skipsDependantInDeathYearAndAfterDeath() {
        // Born 1967, opened FHSA in 2023 -> 15-year MPP ends in 2038 (age 71).
        var dyingIn2038 = Dependant.builder()
                .id(DEP)
                .name("Dep")
                .type(Dependant.Type.PARENT_OR_GRANDPARENT)
                .birthDate(LocalDate.parse("1967-01-01"))
                .lifeExpectancy(71)
                .build();
        var diedIn2037 = dyingIn2038.toBuilder().lifeExpectancy(70).build();
        var livesTo2039 = dyingIn2038.toBuilder().lifeExpectancy(72).build();

        assertThat(runMaturity(dyingIn2038, false, false, Money.ZERO).withdrawn())
                .isEmpty();
        assertThat(runMaturity(diedIn2037, false, false, Money.ZERO).withdrawn())
                .isEmpty();
        var matured = runMaturity(livesTo2039, false, false, Money.ZERO);
        assertThat(matured.withdrawn()).containsExactly(Money.of(5_000));
        assertThat(matured.deposits()).containsExactly(new Deposit(AccountId.of("cash-flow"), Money.of(5_000)));
    }

    @Test
    void taxableMaturityDepositsNetProceedsIntoOwnersCashAccount() {
        var dep = Dependant.builder()
                .id(DEP)
                .name("Dep")
                .type(Dependant.Type.PARENT_OR_GRANDPARENT)
                .birthDate(LocalDate.parse("1967-01-01"))
                .lifeExpectancy(72)
                .build();

        // With $1,000 withheld on $5,000 gross, net $4,000 deposits into dependant's own sole cash account.
        var toDepCash = runMaturity(dep, true, false, Money.of(1_000));
        assertThat(toDepCash.withdrawn()).containsExactly(Money.of(5_000));
        assertThat(toDepCash.deposits()).containsExactly(new Deposit(AccountId.of("dep-cash"), Money.of(4_000)));

        // When the owner has an RRSP, maturity rolls over tax-free with no cash deposit.
        var rolledOver = runMaturity(dep, true, true, Money.of(1_000));
        assertThat(rolledOver.withdrawn()).containsExactly(Money.of(5_000));
        assertThat(rolledOver.deposits()).isEmpty();
    }

    private record Deposit(AccountId toAccountId, Money amount) {}

    private record RunResult(List<Money> withdrawn, List<Deposit> deposits) {}

    private static RunResult runMaturity(Dependant dep, boolean hasDepCash, boolean hasRrsp, Money withheld) {
        var parent = Taxpayer.builder()
                .id(PARENT)
                .name("Parent")
                .birthDate(LocalDate.parse("1985-01-01"))
                .retirementDate(LocalDate.parse("2050-01-01"))
                .lifeExpectancy(90)
                .build();
        var cashFlowAccount = ChequingAccount.builder()
                .id(AccountId.of("cash-flow"))
                .ownerId(PARENT)
                .cashFlowAccount(true)
                .balance(Money.ZERO)
                .annualReturnRate(Rate.ZERO)
                .build();
        var fhsaAccount = FhsaAccount.builder()
                .id(AccountId.of("dep-fhsa"))
                .ownerId(DEP)
                .openedYear(Year.of(2023))
                .holdings(SummaryHoldings.builder().balance(Money.of(5_000)).build())
                .build();
        var accounts = new ArrayList<com.jagsits.financial.planning.account.Account>();
        accounts.add(cashFlowAccount);
        accounts.add(fhsaAccount);
        var cashFlowLedger = HouseholdLedger.of(cashFlowAccount, List.of(), Map.of(), Map.of());
        var fhsaLedger = HouseholdLedger.of(fhsaAccount, List.of(), Map.of(), Map.of());
        var ledgers = new ArrayList<HouseholdLedger>();
        ledgers.add(cashFlowLedger);
        ledgers.add(fhsaLedger);
        HouseholdLedger depCashLedger = cashFlowLedger;
        if (hasDepCash) {
            var depCash = ChequingAccount.builder()
                    .id(AccountId.of("dep-cash"))
                    .ownerId(DEP)
                    .balance(Money.ZERO)
                    .annualReturnRate(Rate.ZERO)
                    .build();
            accounts.add(depCash);
            depCashLedger = HouseholdLedger.of(depCash, List.of(), Map.of(), Map.of());
            ledgers.add(depCashLedger);
        }
        if (hasRrsp) {
            var rrspAccount = RrspAccount.builder()
                    .id(AccountId.of("dep-rrsp"))
                    .ownerId(DEP)
                    .holdings(SummaryHoldings.builder().balance(Money.ZERO).build())
                    .build();
            accounts.add(rrspAccount);
            ledgers.add(HouseholdLedger.of(rrspAccount, List.of(), Map.of(), Map.of()));
        }
        var trades = new TradeRecord(
                (p, _) -> Set.of(p),
                Map.of(),
                new RequestCache<>(
                        _ -> {
                            throw new UnsupportedOperationException();
                        },
                        1),
                30);
        var booked = new BookedFlows(accounts, trades, YEAR);
        ledgers.forEach(l -> l.startYear(booked, AccountStage.ENTERED, List.of(LocalDate.MAX)));
        var timeline = Timeline.of(LocalDate.parse("2026-01-01"), List.of(parent));
        var events = LifeEvents.of(List.of());
        List<Person> tracked = List.of(parent, dep);
        var zeroIndex = InflationIndex.of(YEAR, Rate.ZERO);
        var tfsa = new TfsaRoomBook(PlanningTestUtils.bean(TfsaCalculator.class), zeroIndex, events, tracked, YEAR);
        var fhsa = new FhsaRoomBook(
                PlanningTestUtils.bean(FhsaCalculator.class),
                PlanningTestUtils.bean(FhsaRules.class),
                events,
                tracked,
                _ -> Province.ON,
                List.of(fhsaAccount),
                YEAR);
        var rrsp = new RrspRoomBook(
                Earnings.none(),
                events,
                _ -> Province.ON,
                PlanningTestUtils.bean(RrspCalculator.class),
                InflationIndexRequest.of(zeroIndex),
                tracked,
                YEAR);
        var room = new YearRoom(YEAR, timeline, tracked, booked, tfsa, fhsa, rrsp, TablesUsed.NONE);
        var withdrawn = new ArrayList<Money>();
        var deposits = new ArrayList<Deposit>();
        var books = new RecordingYearBooks(
                ledgers, cashFlowLedger, Map.of(DEP, depCashLedger), room, withdrawn, deposits, withheld);
        var policy = DrawdownPolicy.builder().funding((_, _, _) -> Map.of()).build();
        var context = YearContext.builder()
                .year(YEAR)
                .timeline(timeline)
                .events(events)
                .market(Market.constant(
                        Assumptions.builder()
                                .inflationRate(Rate.ZERO)
                                .wageGrowthRate(Rate.ZERO)
                                .shelterRate(Rate.ZERO)
                                .indexationRate(Rate.ZERO)
                                .build(),
                        YEAR))
                .policy(policy)
                .earnings(Earnings.none())
                .plannedIncome(YearIncome.of(List.of()))
                .stages(new RetirementAccountStages(YEAR, timeline, policy, events))
                .lossHarvesting(LossHarvesting.OFF)
                .charitableGiftsByWill(Map.of())
                .build();

        new FhsaMaturity().run(context, books, LocalDate.parse("2038-12-31"));
        return new RunResult(withdrawn, deposits);
    }

    private record RecordingYearBooks(
            Collection<HouseholdLedger> ledgers,
            HouseholdLedger cashFlowAccount,
            Map<PersonId, HouseholdLedger> cashByPerson,
            YearRoom room,
            List<Money> withdrawn,
            List<Deposit> deposits,
            Money withheld)
            implements YearBooks {

        @Override
        public Collection<HouseholdLedger> ledgers() {
            return ledgers;
        }

        @Override
        public YearRoom room() {
            return room;
        }

        @Override
        public Money withdrawTaxable(
                HouseholdLedger from, Money gross, LocalDate date, HouseholdFlow.Reason reason, FlowOrigin origin) {
            withdrawn.add(gross);
            return gross.minus(withheld).atLeastZero();
        }

        @Override
        public void transferTaxFree(
                HouseholdLedger from,
                HouseholdLedger to,
                Money amount,
                LocalDate date,
                HouseholdFlow.Reason reason,
                FlowOrigin origin) {
            withdrawn.add(amount);
        }

        @Override
        public HouseholdLedger ledger(AccountId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public HouseholdLedger cashFlowAccount() {
            return cashFlowAccount;
        }

        @Override
        public HouseholdLedger cashAccountOf(PersonId personId) {
            return cashByPerson.getOrDefault(personId, cashFlowAccount);
        }

        @Override
        public PersonLedger person(PersonId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public BaseYearIncomes baseYearIncomes() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Reassessment reworkSuperficialLosses(Year year) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void recordResidenceCosts() {}

        @Override
        public void trustsPayOut(LocalDate date) {}

        @Override
        public void checkTrustsPaid(LocalDate date) {}

        @Override
        public void recordDesignations(LocalDate date) {}

        @Override
        public void settle(Map<PersonId, Money> owed, LocalDate date, TablesUsed tables) {}

        @Override
        public HouseholdSource source(FundingSourceId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void withdraw(
                HouseholdLedger from, Money amount, LocalDate date, HouseholdFlow.Reason reason, FlowOrigin origin) {}

        @Override
        public void withdraw(
                HouseholdLedger from,
                Money gross,
                Money withheld,
                LocalDate date,
                HouseholdFlow.Reason reason,
                FlowOrigin origin) {}

        @Override
        public void deposit(
                HouseholdLedger to,
                Money amount,
                LocalDate date,
                HouseholdFlow.Reason reason,
                FlowOrigin origin,
                Map<HouseholdFlow.Funder, Ratio> by) {
            deposits.add(new Deposit(to.account().getId(), amount));
        }

        @Override
        public void averageIdentical(HouseholdLedger ledger) {}

        @Override
        public void averageIdentical(PersonId owner) {}

        @Override
        public void realize(HouseholdLedger ledger, Function<Portfolio, Money> sale, LocalDate date) {}

        @Override
        public void rebalance(HouseholdLedger ledger, LocalDate date) {}

        @Override
        public Money harvest(HouseholdLedger ledger, Function<Portfolio, Money> sale, LocalDate date) {
            return Money.ZERO;
        }

        @Override
        public void taxAsSoldAtDeath(HouseholdLedger ledger, List<Money> gains, LocalDate date) {}

        @Override
        public void taxShareAsSoldAtDeath(
                HouseholdLedger ledger, Rate share, PersonId owner, List<Money> gains, LocalDate date) {}

        @Override
        public void taxPartsAsSoldAtDeath(
                HouseholdLedger ledger, PersonId owner, List<Rate> sold, List<Money> gains, LocalDate date) {}

        @Override
        public void taxAtDeath(HouseholdLedger from, Money amount, LocalDate date) {}

        @Override
        public void taxAtDeathToBeneficiary(
                HouseholdLedger from, Money amount, LocalDate date, PersonId beneficiary, boolean designatedBenefit) {}

        @Override
        public void toEstate(HouseholdLedger from, Money amount, PersonId deceased, LocalDate date) {}

        @Override
        public BookedFlows booked() {
            throw new UnsupportedOperationException();
        }

        @Override
        public RespBook resp() {
            throw new UnsupportedOperationException();
        }

        @Override
        public void addDependantOtherIncome(Year year, PersonId dependantId, Money amount) {}

        @Override
        public Money familyAdjustedIncome(BenefitYear benefitYear) {
            return Money.ZERO;
        }

        @Override
        public HouseholdIncome income() {
            throw new UnsupportedOperationException();
        }

        @Override
        public AccountsYearReport report() {
            throw new UnsupportedOperationException();
        }

        @Override
        public YearWarnings warnings() {
            throw new UnsupportedOperationException();
        }

        @Override
        public void pay(Money amount, HouseholdLedger source, LocalDate date, FlowOrigin origin) {}

        @Override
        public Money accept(HouseholdLedger target, Money amount) {
            return amount;
        }

        @Override
        public void settleSpousalLoans(LocalDate date) {}

        @Override
        public Map<SpousalLoanId, SpousalLoanYear> spousalLoanYears() {
            return Map.of();
        }
    }
}
