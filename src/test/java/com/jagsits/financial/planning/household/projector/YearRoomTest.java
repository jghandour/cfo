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
import com.jagsits.financial.planning.account.TfsaAccount;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.household.loan.SpousalLoanYear;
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
class YearRoomTest implements WithAssertions {

    private static final PersonId PARENT = PersonId.of("parent");
    private static final PersonId DEP = PersonId.of("dep");
    private static final Year LAST_YEAR = Year.of(2026);
    private static final AccountId CASH_FLOW = AccountId.of("cash-flow");
    private static final AccountId DEP_CASH = AccountId.of("dep-cash");

    @Test
    void lastYearExcessTaxChargesDependantsSoleCashAccountWithCashFlowFallback() {
        var withDepCash = settleLastYearTfsaExcess(true);
        assertThat(withDepCash).hasSize(1);
        assertThat(withDepCash.getFirst().sourceAccount()).isEqualTo(DEP_CASH);
        assertThat(withDepCash.getFirst().amount()).isGreaterThan(Money.ZERO);

        var withoutDepCash = settleLastYearTfsaExcess(false);
        assertThat(withoutDepCash).hasSize(1);
        assertThat(withoutDepCash.getFirst().sourceAccount()).isEqualTo(CASH_FLOW);
        assertThat(withoutDepCash.getFirst().amount())
                .isEqualTo(withDepCash.getFirst().amount());
    }

    private record Paid(AccountId sourceAccount, Money amount) {}

    private static List<Paid> settleLastYearTfsaExcess(boolean depHasOwnCash) {
        // Parent dies in 2026 -> 2026 is timeline.getLastYear().
        var parent = Taxpayer.builder()
                .id(PARENT)
                .name("Parent")
                .birthDate(LocalDate.parse("1966-01-01"))
                .retirementDate(LocalDate.parse("2025-01-01"))
                .lifeExpectancy(60)
                .build();
        var dep = Dependant.builder()
                .id(DEP)
                .name("Dep")
                .type(Dependant.Type.CHILD)
                .birthDate(LocalDate.parse("2000-01-01"))
                .build();
        var cashFlowAccount = ChequingAccount.builder()
                .id(CASH_FLOW)
                .ownerId(PARENT)
                .cashFlowAccount(true)
                .balance(Money.of(10_000))
                .annualReturnRate(Rate.ZERO)
                .build();
        var depTfsa = TfsaAccount.builder()
                .id(AccountId.of("dep-tfsa"))
                .ownerId(DEP)
                .holdings(SummaryHoldings.builder().balance(Money.ZERO).build())
                .build();
        var accounts = new ArrayList<com.jagsits.financial.planning.account.Account>();
        accounts.add(cashFlowAccount);
        accounts.add(depTfsa);
        var cashFlowLedger = HouseholdLedger.of(cashFlowAccount, List.of(), Map.of(), Map.of());
        var depTfsaLedger = HouseholdLedger.of(depTfsa, List.of(), Map.of(), Map.of());
        HouseholdLedger depCashLedger = cashFlowLedger;
        if (depHasOwnCash) {
            var depCashAccount = ChequingAccount.builder()
                    .id(DEP_CASH)
                    .ownerId(DEP)
                    .balance(Money.of(10_000))
                    .annualReturnRate(Rate.ZERO)
                    .build();
            accounts.add(depCashAccount);
            depCashLedger = HouseholdLedger.of(depCashAccount, List.of(), Map.of(), Map.of());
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
        var booked = new BookedFlows(accounts, trades, LAST_YEAR);
        cashFlowLedger.startYear(booked, AccountStage.ENTERED, List.of(LocalDate.MAX));
        depTfsaLedger.startYear(booked, AccountStage.ENTERED, List.of(LocalDate.MAX));
        // Over-contribute $100,000 into dependant's TFSA in January to trigger last-year TFSA excess tax.
        booked.book(HouseholdFlow.Deposit.of(
                LocalDate.parse("2026-01-15"),
                Money.of(100_000),
                depTfsa.getId(),
                HouseholdFlow.Reason.PAYMENT,
                FlowOrigin.SCHEDULED,
                TaxCharacter.TFSA_CONTRIBUTION));

        var timeline = Timeline.of(LocalDate.parse("2026-01-01"), List.of(parent));
        var events = LifeEvents.of(List.of());
        List<Person> tracked = List.of(parent, dep);
        var zeroIndex = InflationIndex.of(LAST_YEAR, Rate.ZERO);
        var tfsa =
                new TfsaRoomBook(PlanningTestUtils.bean(TfsaCalculator.class), zeroIndex, events, tracked, LAST_YEAR);
        var fhsa = new FhsaRoomBook(
                PlanningTestUtils.bean(FhsaCalculator.class),
                PlanningTestUtils.bean(FhsaRules.class),
                events,
                tracked,
                _ -> Province.ON,
                accounts,
                LAST_YEAR);
        var rrsp = new RrspRoomBook(
                Earnings.none(),
                events,
                _ -> Province.ON,
                PlanningTestUtils.bean(RrspCalculator.class),
                InflationIndexRequest.of(zeroIndex),
                tracked,
                LAST_YEAR);
        var room = new YearRoom(LAST_YEAR, timeline, tracked, booked, tfsa, fhsa, rrsp, TablesUsed.NONE);
        var paid = new ArrayList<Paid>();
        var books = new PayingYearBooks(
                List.of(cashFlowLedger, depTfsaLedger), cashFlowLedger, Map.of(DEP, depCashLedger), room, paid);

        room.settleTfsaExcessTax(books, LocalDate.parse("2026-12-31"));
        return paid;
    }

    private record PayingYearBooks(
            Collection<HouseholdLedger> ledgers,
            HouseholdLedger cashFlowAccount,
            Map<PersonId, HouseholdLedger> cashByPerson,
            YearRoom room,
            List<Paid> paid)
            implements YearBooks {

        @Override
        public Collection<HouseholdLedger> ledgers() {
            return ledgers;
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
                Map<HouseholdFlow.Funder, Ratio> by) {}

        @Override
        public void transferTaxFree(
                HouseholdLedger from,
                HouseholdLedger to,
                Money amount,
                LocalDate date,
                HouseholdFlow.Reason reason,
                FlowOrigin origin) {}

        @Override
        public Money withdrawTaxable(
                HouseholdLedger from, Money gross, LocalDate date, HouseholdFlow.Reason reason, FlowOrigin origin) {
            return gross;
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
        public YearRoom room() {
            return room;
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
        public void pay(Money amount, HouseholdLedger source, LocalDate date, FlowOrigin origin) {
            paid.add(new Paid(source.account().getId(), amount));
        }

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
