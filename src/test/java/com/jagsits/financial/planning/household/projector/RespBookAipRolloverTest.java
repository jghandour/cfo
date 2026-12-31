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
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.AccountStage;
import com.jagsits.financial.planning.account.RrspAccount;
import com.jagsits.financial.planning.account.SpousalRrspAccount;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.household.loan.SpousalLoanYear;
import com.jagsits.financial.planning.investment.Portfolio;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Person;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import java.time.LocalDate;
import java.time.Year;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

@NullMarked
class RespBookAipRolloverTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final Year YEAR = Year.of(2026);

    @Test
    void aipRolloverAccountExcludesConvertedOverAgeAndNonContributorSpousalPlans() {
        var alex72 = taxpayer(ALEX, "1954-06-01");
        var sam68 = taxpayer(SAM, "1958-06-01");
        var alexConverted = ledger(
                RrspAccount.builder()
                        .id(AccountId.of("alex-rrif"))
                        .ownerId(ALEX)
                        .build(),
                AccountStage.CONVERTED);
        var alexUnconvertedOver71 = ledger(
                RrspAccount.builder()
                        .id(AccountId.of("alex-rrsp"))
                        .ownerId(ALEX)
                        .build(),
                AccountStage.ENTERED);
        var spousalWhereAlexIsAnnuitant = ledger(
                SpousalRrspAccount.builder()
                        .id(AccountId.of("sam-to-alex"))
                        .ownerId(ALEX)
                        .contributorId(SAM)
                        .build(),
                AccountStage.ENTERED);
        var spousalWhereAlexIsContributor = ledger(
                SpousalRrspAccount.builder()
                        .id(AccountId.of("alex-to-sam"))
                        .ownerId(SAM)
                        .contributorId(ALEX)
                        .build(),
                AccountStage.ENTERED);

        var books = stubBooks(
                List.of(
                        alexConverted,
                        alexUnconvertedOver71,
                        spousalWhereAlexIsAnnuitant,
                        spousalWhereAlexIsContributor),
                List.of(alex72, sam68));

        // Alex is 72: own RRSP/RRIF and spousal plan where Sam is contributor are ineligible; spousal RRSP where Alex
        // is contributor and Sam (68 <= 71) is annuitant is selected.
        assertThat(books.aipRolloverAccount(ALEX, YEAR, _ -> true))
                .map(l -> l.account().getId())
                .contains(AccountId.of("alex-to-sam"));

        // If Sam is deceased, the spousal RRSP is also ineligible.
        assertThat(books.aipRolloverAccount(ALEX, YEAR, id -> !id.equals(SAM))).isEmpty();
    }

    @Test
    void aipRolloverAccountExcludesSpousalPlanWhereSubscriberIsMerelyAnnuitant() {
        var alex65 = taxpayer(ALEX, "1961-06-01");
        var sam65 = taxpayer(SAM, "1961-06-01");
        var spousalWhereAlexIsAnnuitant = ledger(
                SpousalRrspAccount.builder()
                        .id(AccountId.of("sam-to-alex"))
                        .ownerId(ALEX)
                        .contributorId(SAM)
                        .build(),
                AccountStage.ENTERED);

        var books = stubBooks(List.of(spousalWhereAlexIsAnnuitant), List.of(alex65, sam65));

        assertThat(books.aipRolloverAccount(ALEX, YEAR, _ -> true)).isEmpty();
    }

    @Test
    void aipRolloverTransferCountsAsContributionWhileRegularRolloverDoesNot() {
        var aipRollover = HouseholdFlow.TaxFreeTransfer.builder()
                .date(LocalDate.parse("2026-12-31"))
                .amount(Money.of(10_000))
                .fromAccountId(AccountId.of("resp"))
                .toAccountId(AccountId.of("rrsp"))
                .reason(HouseholdFlow.Reason.AIP_ROLLOVER)
                .origin(FlowOrigin.MANDATORY)
                .build();
        var deathRollover =
                aipRollover.toBuilder().reason(HouseholdFlow.Reason.ROLLOVER).build();

        assertThat(aipRollover.countsAsContribution()).isTrue();
        assertThat(deathRollover.countsAsContribution()).isFalse();
    }

    private static Taxpayer taxpayer(PersonId id, String birthDate) {
        return Taxpayer.builder()
                .id(id)
                .name(id.value())
                .birthDate(LocalDate.parse(birthDate))
                .retirementDate(LocalDate.parse("2030-01-01"))
                .lifeExpectancy(90)
                .build();
    }

    private static TradeRecord stubTrades() {
        return new TradeRecord(
                (p, _) -> Set.of(p),
                Map.of(),
                new RequestCache<>(
                        _ -> {
                            throw new UnsupportedOperationException();
                        },
                        1),
                30);
    }

    private static HouseholdLedger ledger(Account account, AccountStage stage) {
        var ledger = HouseholdLedger.of(account, List.of(), Map.of(), Map.of());
        var booked = new BookedFlows(List.of(account), stubTrades(), YEAR);
        ledger.startYear(booked, stage, List.of(LocalDate.MAX));
        return ledger;
    }

    private static YearBooks stubBooks(List<HouseholdLedger> ledgers, List<Taxpayer> people) {
        var timeline = Timeline.of(LocalDate.parse("2026-01-01"), people);
        var booked =
                new BookedFlows(ledgers.stream().map(HouseholdLedger::account).toList(), stubTrades(), YEAR);
        var events = LifeEvents.of(List.of());
        var zeroIndex = InflationIndex.of(YEAR, Rate.ZERO);
        var tfsa = new TfsaRoomBook(PlanningTestUtils.bean(TfsaCalculator.class), zeroIndex, events, people, YEAR);
        var fhsa = new FhsaRoomBook(
                PlanningTestUtils.bean(FhsaCalculator.class),
                PlanningTestUtils.bean(FhsaRules.class),
                events,
                people,
                _ -> Province.ON,
                List.of(),
                YEAR);
        var rrsp = new RrspRoomBook(
                Earnings.none(),
                events,
                _ -> Province.ON,
                PlanningTestUtils.bean(RrspCalculator.class),
                InflationIndexRequest.of(zeroIndex),
                people,
                YEAR);
        var room = new YearRoom(YEAR, timeline, List.<Person>copyOf(people), booked, tfsa, fhsa, rrsp, TablesUsed.NONE);
        return new StubYearBooks(ledgers, room);
    }

    private record StubYearBooks(Collection<HouseholdLedger> ledgers, YearRoom room) implements YearBooks {
        @Override
        public Collection<HouseholdLedger> ledgers() {
            return ledgers;
        }

        @Override
        public YearRoom room() {
            return room;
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
