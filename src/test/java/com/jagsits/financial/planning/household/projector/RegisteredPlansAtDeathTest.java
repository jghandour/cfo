package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.SpousalLoanId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.account.AccountStage;
import com.jagsits.financial.planning.account.RrspAccount;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.event.LifeEvent;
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
import com.jagsits.financial.planning.person.Residence;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

@NullMarked
class RegisteredPlansAtDeathTest implements WithAssertions {

    private static final PersonId PARENT = PersonId.of("parent");
    private static final PersonId CHILD = PersonId.of("child");
    private static final Year YEAR = Year.of(2026);

    @Test
    void infirmChildRrspRolloverUsesConfiguredLatestConversionAge() {
        var parent = Taxpayer.builder()
                .id(PARENT)
                .name("Parent")
                .birthDate(LocalDate.parse("1930-01-01"))
                .retirementDate(LocalDate.parse("1995-01-01"))
                .lifeExpectancy(96)
                .residences(List.of(Residence.builder()
                        .from(LocalDate.MIN)
                        .province(Province.ON)
                        .build()))
                .build();
        // Child turns 71 in 2026.
        var child = Dependant.builder()
                .id(CHILD)
                .name("Child")
                .birthDate(LocalDate.parse("1955-06-01"))
                .infirm(true)
                .build();
        var parentRrsp = ledger(
                RrspAccount.builder()
                        .id(AccountId.of("parent-rrsp"))
                        .ownerId(PARENT)
                        .beneficiaryId(CHILD)
                        .holdings(SummaryHoldings.builder()
                                .balance(Money.of(10_000))
                                .build())
                        .build(),
                AccountStage.ENTERED);
        var childRrsp = ledger(
                RrspAccount.builder()
                        .id(AccountId.of("child-rrsp"))
                        .ownerId(CHILD)
                        .build(),
                AccountStage.ENTERED);
        var timeline = Timeline.of(LocalDate.parse("2026-01-01"), List.of(parent));
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(PARENT)
                        .parents(List.of())
                        .date(parent.getBirthDate())
                        .build(),
                LifeEvent.Death.builder()
                        .personId(PARENT)
                        .date(LocalDate.parse("2026-12-31"))
                        .build()));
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
        DeathDispositions dispositions = new DeathDispositions() {
            @Override
            public List<Paid> plans(Death death, List<Plan> plans) {
                var out = new ArrayList<Paid>();
                for (var p : plans) {
                    out.add(Paid.builder()
                            .toDeceased(Money.ZERO)
                            .refundOfPremiums(p.balance())
                            .designatedBenefit(Money.ZERO)
                            .transferable(p.balance())
                            .build());
                }
                return out;
            }

            @Override
            public Sold account(Death death, Held held) {
                throw new UnsupportedOperationException();
            }
        };

        var at71 = new RegisteredPlansAtDeath()
                .dispose(dispositions, context, books(List.of(parentRrsp, childRrsp), child, 71));
        assertThat(at71).hasSize(1);
        assertThat(at71.getFirst().findTransfer()).map(l -> l.account().getId()).contains(AccountId.of("child-rrsp"));

        // When latestConversionAge is 70, age 71 is ineligible for an unconverted RRSP rollover.
        var at70 = new RegisteredPlansAtDeath()
                .dispose(dispositions, context, books(List.of(parentRrsp, childRrsp), child, 70));
        assertThat(at70).hasSize(1);
        assertThat(at70.getFirst().findTransfer()).isEmpty();
    }

    private static HouseholdLedger ledger(RrspAccount account, AccountStage stage) {
        var ledger = HouseholdLedger.of(account, List.of(), Map.of(), Map.of());
        var trades = new TradeRecord(
                (p, _) -> Set.of(p),
                Map.of(),
                new RequestCache<>(
                        _ -> {
                            throw new UnsupportedOperationException();
                        },
                        1),
                30);
        var booked = new BookedFlows(List.of(account), trades, YEAR);
        ledger.startYear(booked, stage, List.of(LocalDate.MAX));
        return ledger;
    }

    private static YearBooks books(List<HouseholdLedger> ledgers, Dependant child, int latestAge) {
        return new YearBooks() {
            @Override
            public int latestRrspConversionAge() {
                return latestAge;
            }

            @Override
            public Collection<HouseholdLedger> ledgers() {
                return ledgers;
            }

            @Override
            public Optional<Dependant> findDependant(PersonId id) {
                return child.getId().equals(id) ? Optional.of(child) : Optional.empty();
            }

            @Override
            public HouseholdLedger ledger(AccountId id) {
                throw new UnsupportedOperationException();
            }

            @Override
            public HouseholdLedger cashFlowAccount() {
                throw new UnsupportedOperationException();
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
                    HouseholdLedger from,
                    Money amount,
                    LocalDate date,
                    HouseholdFlow.Reason reason,
                    FlowOrigin origin) {}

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
                return Money.ZERO;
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
                    HouseholdLedger from,
                    Money amount,
                    LocalDate date,
                    PersonId beneficiary,
                    boolean designatedBenefit) {}

            @Override
            public void toEstate(HouseholdLedger from, Money amount, PersonId deceased, LocalDate date) {}

            @Override
            public BookedFlows booked() {
                throw new UnsupportedOperationException();
            }

            @Override
            public YearRoom room() {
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
        };
    }
}
