package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.capital.CapitalPropertyBeanConfig;
import com.jagsits.financial.capital.CapitalPropertyCalculator;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.ExpenseId;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.id.InvestmentId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.estate.PropertyAtDeathCalculator;
import com.jagsits.financial.personal.tax.InstalmentReminder;
import com.jagsits.financial.personal.tax.PaymentsDeemed;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.personal.tax.WorkersBenefitAdvancesPaid;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.AccountNormalizer;
import com.jagsits.financial.planning.account.ChequingAccount;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.account.TfsaAccount;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.LossCarryBack;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.debt.Debt;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.funding.FundingPolicy;
import com.jagsits.financial.planning.household.funding.DrawdownPolicy;
import com.jagsits.financial.planning.investment.Affiliation;
import com.jagsits.financial.planning.investment.Investment;
import com.jagsits.financial.planning.investment.LeastGainFirstTrading;
import com.jagsits.financial.planning.investment.ListedHoldings;
import com.jagsits.financial.planning.investment.SummaryHoldings;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Residence;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.projection.PropertyAtDeathDispositions;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

@NullMarked
class HouseholdDebtBookTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final AccountId CASH = AccountId.of("cash");
    private static final AccountId PLEDGED = AccountId.of("pledged");
    private static final DebtId LOC = DebtId.of("loc");
    private static final Residence ONTARIO =
            Residence.builder().from(LocalDate.MIN).province(Province.ON).build();
    private static final Taxpayer.Opening OPENING =
            Taxpayer.Opening.builder().undeductedRrspPremiums(Money.ZERO).build();

    private static final FundingPolicy IN_ORDER = (amount, available, _) -> {
        var takes = new LinkedHashMap<FundingSourceId, Money>();
        Money left = amount;
        for (var entry : available.entrySet()) {
            Money take = entry.getValue().fundable().min(left);
            takes.put(entry.getKey(), take);
            left = left.minus(take);
        }
        return takes;
    };

    private final AccountNormalizer normalizer = PlanningTestUtils.accountNormalizer();
    private final CapitalPropertyCalculator capitalProperty = PlanningTestUtils.capitalPropertyCalculator();
    private final PropertyAtDeathCalculator propertyAtDeath = PlanningTestUtils.propertyAtDeathCalculator();
    private final AccountProjector projector = PlanningTestUtils.accountProjector();

    private final YearEndTax zeroTax = new YearEndTax() {
        private Map<PersonId, Money> zeros(Map<PersonId, ReturnAmounts> income) {
            var map = new LinkedHashMap<PersonId, Money>();
            income.keySet().forEach(id -> map.put(id, Money.ZERO));
            return map;
        }

        @Override
        public Map<PersonId, Money> byPerson(Year year, Map<PersonId, ReturnAmounts> income) {
            return zeros(income);
        }

        @Override
        public Map<PersonId, InstalmentReminder> instalmentReminders(
                Year year,
                Map<PersonId, ReturnAmounts> income,
                Map<PersonId, Money> incomeTaxDeducted,
                Map<PersonId, Money> netTaxOwingLastYear,
                Map<PersonId, LocalDate> deaths) {
            var reminders = new LinkedHashMap<PersonId, InstalmentReminder>();
            income.keySet()
                    .forEach(id -> reminders.put(
                            id,
                            InstalmentReminder.builder()
                                    .year(year.plusYears(1))
                                    .netTaxOwing(Money.ZERO)
                                    .sent(false)
                                    .instalments(List.of())
                                    .build()));
            return reminders;
        }

        @Override
        public Map<PersonId, Money> taxableIncomes(Year year, Map<PersonId, ReturnAmounts> income) {
            return zeros(income);
        }

        @Override
        public Map<PersonId, Money> netIncomes(Year year, Map<PersonId, ReturnAmounts> income) {
            return zeros(income);
        }

        @Override
        public Map<PersonId, Money> adjustedIncomes(Year year, Map<PersonId, ReturnAmounts> income) {
            return zeros(income);
        }

        @Override
        public Map<PersonId, Money> workersBenefits(Year year, Map<PersonId, ReturnAmounts> income) {
            return zeros(income);
        }

        @Override
        public Map<PersonId, Money> workersBenefitDisabilitySupplements(
                Year year, Map<PersonId, ReturnAmounts> income) {
            return zeros(income);
        }

        @Override
        public Map<PersonId, PaymentsDeemed> paymentsDeemed(Year year, Map<PersonId, ReturnAmounts> income) {
            var none = new LinkedHashMap<PersonId, PaymentsDeemed>();
            income.keySet().forEach(id -> none.put(id, PaymentsDeemed.NONE));
            return none;
        }

        @Override
        public Map<PersonId, Money> unusedDividendTaxCredits(Year year, Map<PersonId, ReturnAmounts> income) {
            return zeros(income);
        }

        @Override
        public NetIncomeAndCredit asThough(
                Year year, Map<PersonId, ReturnAmounts> filed, PersonId id, ReturnAmounts asThough) {
            return NetIncomeAndCredit.builder()
                    .netIncome(Money.ZERO)
                    .unusedDividendTaxCredit(Money.ZERO)
                    .build();
        }

        @Override
        public TablesUsed tablesUsed(Year year) {
            return TablesUsed.NONE;
        }

        @Override
        public void addSplit(Year year, PersonId personId, SplitDividends split) {}

        @Override
        public void workersBenefitAdvancesPaid(Year year, Map<PersonId, WorkersBenefitAdvancesPaid> advances) {}

        @Override
        public void paid(
                Year year,
                Map<PersonId, List<PersonalTaxRequest.MedicalExpense>> medicalByPatient,
                Money donations,
                Map<PersonId, Map<LocalDate, Money>> donorGifts,
                Map<LocalDate, Money> unnamedGifts) {}

        @Override
        public void childCarePaid(Year year, Map<PersonId, List<PersonalTaxRequest.ChildCarePayment>> payments) {}

        @Override
        public Map<PersonId, LossCarryBack> commit(Year year, Map<PersonId, ReturnAmounts> income) {
            return Map.of();
        }

        @Override
        public Reassessment rework(Year year, Map<PersonId, ReturnAmounts> changes) {
            return Reassessment.NONE;
        }

        @Override
        public Reassessment reworkAdvances(Year year, Map<PersonId, WorkersBenefitAdvancesPaid> advances) {
            return Reassessment.NONE;
        }

        @Override
        public Reassessment reworkAmendedSlips(Year year) {
            return Reassessment.NONE;
        }

        @Override
        public void separated(
                Year year,
                Map<PersonId, ReturnAmounts> toSeparation,
                Map<PersonId, ReturnAmounts> toUnion,
                Map<PersonId, Money> premiumsToSeparation,
                Map<PersonId, Money> premiumsToUnion) {}
    };

    @Test
    void coOwnedDeductibleLocAttributesInterestToSurvivingCoOwnerAfterDeath() {
        var alex = taxpayer(ALEX, "1960-01-01", 66);
        var sam = taxpayer(SAM, "1960-01-01", 80);
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(ALEX)
                        .parents(List.of())
                        .date(alex.getBirthDate())
                        .build(),
                LifeEvent.Birth.builder()
                        .personId(SAM)
                        .parents(List.of())
                        .date(sam.getBirthDate())
                        .build(),
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2000-01-01"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2026-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2040-12-31"))
                        .build()));
        var debt = Debt.builder()
                .id(LOC)
                .name("Co-owned LOC")
                .type(Debt.Type.LINE_OF_CREDIT)
                .ownerId(ALEX)
                .coOwnerId(SAM)
                .balance(Money.of(10_000))
                .interestRate(Rate.of("0.06"))
                .interestDeductible(true)
                .build();
        var cash = ChequingAccount.builder()
                .id(CASH)
                .ownerId(SAM)
                .cashFlowAccount(true)
                .balance(Money.of(50_000))
                .annualReturnRate(Rate.ZERO)
                .build();

        var sim = projector.start(plan(List.of(alex, sam), events, List.of(cash), List.of(debt)));
        sim.step(Year.of(2026), List.of(), List.of());
        var flows2027 = sim.step(Year.of(2027), List.of(), List.of()).booked();

        var debtPayments = flows2027.stream()
                .filter(HouseholdFlow.DebtPayment.class::isInstance)
                .map(HouseholdFlow.DebtPayment.class::cast)
                .filter(p -> p.interestPaid().isPositive())
                .toList();
        assertThat(debtPayments).isNotEmpty();
        assertThat(debtPayments).allSatisfy(p -> {
            assertThat(p.ownerId()).isEqualTo(SAM);
            assertThat(p.coOwnerId()).isNull();
            assertThat(p.interestDeductible()).isTrue();
        });
    }

    @Test
    void marginCallAndStayingDeathSettlementBookDebtPaymentFlows() {
        var alex = taxpayer(ALEX, "1960-01-01", 66);
        var sam = taxpayer(SAM, "1960-01-01", 80);
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(ALEX)
                        .parents(List.of())
                        .date(alex.getBirthDate())
                        .build(),
                LifeEvent.Birth.builder()
                        .personId(SAM)
                        .parents(List.of())
                        .date(sam.getBirthDate())
                        .build(),
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2000-01-01"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2026-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2040-12-31"))
                        .build()));
        // Pledged account worth $10,000 drops 50% -> $5,000; PLOC balance $4,000 exceeds 50% maintenance LTV ($2,500)
        // -> $1,500 margin call cured from cash, then remaining $2,500 paid off at Alex's death (staying estate).
        var ploc = Debt.builder()
                .id(LOC)
                .name("Alex PLOC")
                .type(Debt.Type.PORTFOLIO_LINE_OF_CREDIT)
                .ownerId(ALEX)
                .balance(Money.of(4_000))
                .interestRate(Rate.ZERO)
                .securedByAccountId(PLEDGED)
                .maxLtvRate(Rate.of("0.5"))
                .maintenanceLtvRate(Rate.of("0.5"))
                .build();
        var cash = ChequingAccount.builder()
                .id(CASH)
                .ownerId(ALEX)
                .cashFlowAccount(true)
                .balance(Money.of(20_000))
                .annualReturnRate(Rate.ZERO)
                .build();
        var pledged = NonRegisteredAccount.builder()
                .id(PLEDGED)
                .ownerId(ALEX)
                .holdings(SummaryHoldings.builder()
                        .balance(Money.of(10_000))
                        .adjustedCostBase(Money.of(10_000))
                        .annualReturnRate(Rate.of("-0.5"))
                        .build())
                .build();

        var sim = projector.start(plan(List.of(alex, sam), events, List.of(cash, pledged), List.of(ploc)));
        var flows2026 = sim.step(Year.of(2026), List.of(), List.of()).booked();

        var principalPayments = flows2026.stream()
                .filter(HouseholdFlow.DebtPayment.class::isInstance)
                .map(HouseholdFlow.DebtPayment.class::cast)
                .filter(p -> p.principalPaid().isPositive())
                .toList();
        assertThat(principalPayments).hasSizeGreaterThanOrEqualTo(2);
        Money totalPrincipal = principalPayments.stream()
                .map(HouseholdFlow.DebtPayment::principalPaid)
                .collect(Money.summing());
        assertThat(totalPrincipal).isEqualTo(Money.of(4_000));
    }

    @Test
    void deathPayoffReleasesCollateralLockSoPledgedTfsaCanFundSettlement() {
        var alex = taxpayer(ALEX, "1960-01-01", 66);
        var sam = taxpayer(SAM, "1960-01-01", 80);
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(ALEX)
                        .parents(List.of())
                        .date(alex.getBirthDate())
                        .build(),
                LifeEvent.Birth.builder()
                        .personId(SAM)
                        .parents(List.of())
                        .date(sam.getBirthDate())
                        .build(),
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2000-01-01"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2026-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2040-12-31"))
                        .build()));
        var ploc = Debt.builder()
                .id(LOC)
                .name("Alex TFSA PLOC")
                .type(Debt.Type.PORTFOLIO_LINE_OF_CREDIT)
                .ownerId(ALEX)
                .balance(Money.of(40_000))
                .interestRate(Rate.ZERO)
                .securedByAccountId(PLEDGED)
                .maxLtvRate(Rate.of("0.5"))
                .maintenanceLtvRate(Rate.of("0.6"))
                .build();
        var cash = ChequingAccount.builder()
                .id(CASH)
                .ownerId(ALEX)
                .cashFlowAccount(true)
                .balance(Money.ZERO)
                .annualReturnRate(Rate.ZERO)
                .build();
        var pledged = TfsaAccount.builder()
                .id(PLEDGED)
                .ownerId(ALEX)
                .holdings(SummaryHoldings.builder()
                        .balance(Money.of(80_000))
                        .annualReturnRate(Rate.ZERO)
                        .build())
                .build();

        var sim = projector.start(plan(List.of(alex, sam), events, List.of(cash, pledged), List.of(ploc)));
        var year = sim.step(Year.of(2026), List.of(), List.of());

        assertThat(year.dynamicDebts().get(LOC).closingBalance()).isEqualTo(Money.ZERO);
        assertThat(year.dynamicDebts().get(LOC).principalPaid()).isEqualTo(Money.of(40_000));
        assertThat(year.accounts().get(PLEDGED).closing()).isEqualTo(Money.of(40_000));
        assertThat(year.shortfall()).isEqualTo(Money.ZERO);
    }

    @Test
    void marginCallExcludesDependantSoleCashAccount() {
        var alex = taxpayer(ALEX, "1960-01-01", 80);
        var kidId = PersonId.of("kid");
        var kid = Dependant.builder()
                .id(kidId)
                .name("Kid")
                .type(Dependant.Type.CHILD)
                .birthDate(LocalDate.parse("2015-01-01"))
                .build();
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(ALEX)
                        .parents(List.of())
                        .date(alex.getBirthDate())
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2040-12-31"))
                        .build()));
        var ploc = Debt.builder()
                .id(LOC)
                .name("Alex PLOC")
                .type(Debt.Type.PORTFOLIO_LINE_OF_CREDIT)
                .ownerId(ALEX)
                .balance(Money.of(4_000))
                .interestRate(Rate.ZERO)
                .securedByAccountId(PLEDGED)
                .maxLtvRate(Rate.of("0.5"))
                .maintenanceLtvRate(Rate.of("0.5"))
                .build();
        var cash = ChequingAccount.builder()
                .id(CASH)
                .ownerId(ALEX)
                .cashFlowAccount(true)
                .balance(Money.ZERO)
                .annualReturnRate(Rate.ZERO)
                .build();
        var kidCashId = AccountId.of("kid-cash");
        var kidCash = ChequingAccount.builder()
                .id(kidCashId)
                .ownerId(kidId)
                .balance(Money.of(50_000))
                .annualReturnRate(Rate.ZERO)
                .build();
        var pledged = NonRegisteredAccount.builder()
                .id(PLEDGED)
                .ownerId(ALEX)
                .holdings(SummaryHoldings.builder()
                        .balance(Money.of(10_000))
                        .adjustedCostBase(Money.of(10_000))
                        .annualReturnRate(Rate.of("-0.5"))
                        .build())
                .build();

        var sim = projector.start(plan(
                List.of(alex),
                List.of(kid),
                events,
                List.of(cash, kidCash, pledged),
                List.of(ploc),
                Rate.ZERO,
                List.of()));
        var year = sim.step(Year.of(2026), List.of(), List.of());

        // Dependant's sole cash account is never tapped for a taxpayer's margin call; Step 2 liquidates pledged.
        assertThat(year.accounts().get(kidCashId).closing()).isEqualTo(Money.of(50_000));
        assertThat(year.accounts().get(kidCashId).withdrawals()).isEqualTo(Money.ZERO);
        assertThat(year.accounts().get(PLEDGED).withdrawals()).isGreaterThan(Money.ZERO);
    }

    @Test
    void marginCallInflatesCashMinimumBalance() {
        var alex = taxpayer(ALEX, "1960-01-01", 80);
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(ALEX)
                        .parents(List.of())
                        .date(alex.getBirthDate())
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2040-12-31"))
                        .build()));
        // Year 2026: pledged $10,000 -> $7,000 (50% = $3,500 >= $3,000 -> no call).
        // Year 2027 (10% inflation -> factor 1.10): cash minimumBalance $10,000 inflates to $11,000.
        // Pledged drops $7,000 -> $4,900 (50% = $2,450 < $3,000 -> $550 call); only $200 above $11,000 is taken from
        // cash, leaving cash at $11,000 and liquidating pledged for the rest.
        var ploc = Debt.builder()
                .id(LOC)
                .name("Alex PLOC")
                .type(Debt.Type.PORTFOLIO_LINE_OF_CREDIT)
                .ownerId(ALEX)
                .balance(Money.of(3_000))
                .interestRate(Rate.ZERO)
                .securedByAccountId(PLEDGED)
                .maxLtvRate(Rate.of("0.5"))
                .maintenanceLtvRate(Rate.of("0.5"))
                .build();
        var cash = ChequingAccount.builder()
                .id(CASH)
                .ownerId(ALEX)
                .cashFlowAccount(true)
                .balance(Money.ZERO)
                .minimumBalance(Money.of(100_000))
                .annualReturnRate(Rate.ZERO)
                .build();
        var reserveId = AccountId.of("reserve-cash");
        var reserve = ChequingAccount.builder()
                .id(reserveId)
                .ownerId(ALEX)
                .balance(Money.of(11_200))
                .minimumBalance(Money.of(10_000))
                .annualReturnRate(Rate.ZERO)
                .build();
        var pledged = NonRegisteredAccount.builder()
                .id(PLEDGED)
                .ownerId(ALEX)
                .holdings(SummaryHoldings.builder()
                        .balance(Money.of(10_000))
                        .adjustedCostBase(Money.of(10_000))
                        .annualReturnRate(Rate.of("-0.3"))
                        .build())
                .build();

        var sim = projector.start(plan(
                List.of(alex),
                List.of(),
                events,
                List.of(cash, reserve, pledged),
                List.of(ploc),
                Rate.of("0.10"),
                List.of()));
        sim.step(Year.of(2026), List.of(), List.of());
        var year2027 = sim.step(Year.of(2027), List.of(), List.of());

        assertThat(year2027.accounts().get(reserveId).closing()).isEqualTo(Money.of(11_000));
        assertThat(year2027.accounts().get(reserveId).withdrawals()).isEqualTo(Money.of(200));
        assertThat(year2027.accounts().get(PLEDGED).withdrawals()).isGreaterThan(Money.ZERO);
    }

    @Test
    void giftInKindEnforcesPledgedDrawableCap() {
        var alex = taxpayer(ALEX, "1960-01-01", 80);
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(ALEX)
                        .parents(List.of())
                        .date(alex.getBirthDate())
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2040-12-31"))
                        .build()));
        // Pledged $100,000, PLOC $40,000 at 50% maxLtv -> $80,000 collateral locked, $20,000 drawable.
        var ploc = Debt.builder()
                .id(LOC)
                .name("Alex PLOC")
                .type(Debt.Type.PORTFOLIO_LINE_OF_CREDIT)
                .ownerId(ALEX)
                .balance(Money.of(40_000))
                .interestRate(Rate.ZERO)
                .securedByAccountId(PLEDGED)
                .maxLtvRate(Rate.of("0.5"))
                .maintenanceLtvRate(Rate.of("0.6"))
                .build();
        var cash = ChequingAccount.builder()
                .id(CASH)
                .ownerId(ALEX)
                .cashFlowAccount(true)
                .balance(Money.of(25_000))
                .annualReturnRate(Rate.ZERO)
                .build();
        var pledged = NonRegisteredAccount.builder()
                .id(PLEDGED)
                .ownerId(ALEX)
                .holdings(SummaryHoldings.builder()
                        .balance(Money.of(100_000))
                        .adjustedCostBase(Money.of(40_000))
                        .annualReturnRate(Rate.ZERO)
                        .build())
                .build();
        var gift = HouseholdFlow.Expense.builder()
                .date(LocalDate.parse("2026-06-01"))
                .amount(Money.of(30_000))
                .fromAccountId(PLEDGED)
                .expenseId(ExpenseId.of("charity"))
                .character(TaxCharacter.DONATION)
                .inKind(true)
                .build();

        var sim = projector.start(plan(
                List.of(alex), List.of(), events, List.of(cash, pledged), List.of(ploc), Rate.ZERO, List.of(gift)));
        var year = sim.step(Year.of(2026), List.of(), List.of());

        assertThat(year.accounts().get(PLEDGED).closing()).isEqualTo(Money.of(80_000));
        assertThat(year.accounts().get(PLEDGED).withdrawals()).isEqualTo(Money.of(20_000));
        assertThat(year.accounts().get(CASH).closing()).isEqualTo(Money.of(15_000));
    }

    @Test
    void toTrustEnforcesPledgedDrawableCap() {
        var alex = taxpayer(ALEX, "1960-01-01", 80);
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(ALEX)
                        .parents(List.of())
                        .date(alex.getBirthDate())
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2040-12-31"))
                        .build()));
        // Pledged $100,000, PLOC $40,000 at 50% maxLtv -> $80,000 collateral locked, $20,000 drawable.
        var ploc = Debt.builder()
                .id(LOC)
                .name("Alex PLOC")
                .type(Debt.Type.PORTFOLIO_LINE_OF_CREDIT)
                .ownerId(ALEX)
                .balance(Money.of(40_000))
                .interestRate(Rate.ZERO)
                .securedByAccountId(PLEDGED)
                .maxLtvRate(Rate.of("0.5"))
                .maintenanceLtvRate(Rate.of("0.6"))
                .build();
        var cash = ChequingAccount.builder()
                .id(CASH)
                .ownerId(ALEX)
                .cashFlowAccount(true)
                .balance(Money.of(5_000))
                .annualReturnRate(Rate.ZERO)
                .build();
        var pledged = NonRegisteredAccount.builder()
                .id(PLEDGED)
                .ownerId(ALEX)
                .holdings(SummaryHoldings.builder()
                        .balance(Money.of(100_000))
                        .adjustedCostBase(Money.of(50_000))
                        .annualReturnRate(Rate.ZERO)
                        .build())
                .build();
        var transfer = HouseholdFlow.ToTrust.builder()
                .date(LocalDate.parse("2026-06-01"))
                .amount(Money.ZERO)
                .fromAccountId(PLEDGED)
                .trustId(TrustId.of("family-trust"))
                .requested(Money.of(50_000))
                .build();

        var sim = projector.start(plan(
                List.of(alex), List.of(), events, List.of(cash, pledged), List.of(ploc), Rate.ZERO, List.of(transfer)));
        var year = sim.step(Year.of(2026), List.of(), List.of());

        assertThat(year.accounts().get(PLEDGED).closing()).isEqualTo(Money.of(80_000));
        var bookedToTrust = year.booked().stream()
                .filter(HouseholdFlow.ToTrust.class::isInstance)
                .map(HouseholdFlow.ToTrust.class::cast)
                .toList();
        assertThat(bookedToTrust).hasSize(1);
        assertThat(bookedToTrust.getFirst().amount()).isEqualTo(Money.of(20_000));

        // When drawable cap is $0 (PLOC $50,000 on $100,000 at 50% maxLtv), nothing is transferred to trust.
        var fullPloc = ploc.toBuilder().balance(Money.of(50_000)).build();
        var wholeTransfer = transfer.toBuilder().requested(null).build();
        var blockedSim = projector.start(plan(
                List.of(alex),
                List.of(),
                events,
                List.of(cash, pledged),
                List.of(fullPloc),
                Rate.ZERO,
                List.of(wholeTransfer)));
        var blockedYear = blockedSim.step(Year.of(2026), List.of(), List.of());

        assertThat(blockedYear.accounts().get(PLEDGED).closing()).isEqualTo(Money.of(100_000));
        assertThat(blockedYear.booked().stream().filter(HouseholdFlow.ToTrust.class::isInstance))
                .isEmpty();
    }

    @Test
    void householdGiftInKindExcludesCashForSummaryAndListedHoldings() {
        var alex = taxpayer(ALEX, "1960-01-01", 80);
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(ALEX)
                        .parents(List.of())
                        .date(alex.getBirthDate())
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2040-12-31"))
                        .build()));
        var cash = ChequingAccount.builder()
                .id(CASH)
                .ownerId(ALEX)
                .cashFlowAccount(true)
                .balance(Money.of(20_000))
                .annualReturnRate(Rate.ZERO)
                .build();
        var summaryId = AccountId.of("summary-nonreg");
        var summaryAccount = NonRegisteredAccount.builder()
                .id(summaryId)
                .ownerId(ALEX)
                .holdings(SummaryHoldings.builder()
                        .balance(Money.of(6_000))
                        .adjustedCostBase(Money.of(2_000))
                        .annualReturnRate(Rate.ZERO)
                        .cashBalance(Money.of(5_000))
                        .build())
                .build();
        var listedId = AccountId.of("listed-nonreg");
        var listedAccount = NonRegisteredAccount.builder()
                .id(listedId)
                .ownerId(ALEX)
                .holdings(ListedHoldings.builder()
                        .trading(LeastGainFirstTrading.builder().build())
                        .investments(List.of(
                                Investment.builder()
                                        .id(InvestmentId.of("cash-in-listed"))
                                        .type(Investment.Type.CASH)
                                        .balance(Money.of(5_000))
                                        .adjustedCostBase(Money.of(5_000))
                                        .annualReturnRate(Rate.ZERO)
                                        .build(),
                                Investment.builder()
                                        .id(InvestmentId.of("etf"))
                                        .balance(Money.of(6_000))
                                        .adjustedCostBase(Money.of(2_000))
                                        .annualReturnRate(Rate.ZERO)
                                        .build()))
                        .build())
                .build();
        var summaryGift = HouseholdFlow.Expense.builder()
                .date(LocalDate.parse("2026-06-01"))
                .amount(Money.of(10_000))
                .fromAccountId(summaryId)
                .expenseId(ExpenseId.of("gift-summary"))
                .character(TaxCharacter.DONATION)
                .inKind(true)
                .build();
        var listedGift = HouseholdFlow.Expense.builder()
                .date(LocalDate.parse("2026-06-02"))
                .amount(Money.of(10_000))
                .fromAccountId(listedId)
                .expenseId(ExpenseId.of("gift-listed"))
                .character(TaxCharacter.DONATION)
                .inKind(true)
                .build();

        var sim = projector.start(plan(
                List.of(alex),
                List.of(),
                events,
                List.of(cash, summaryAccount, listedAccount),
                List.of(),
                Rate.ZERO,
                List.of(summaryGift, listedGift)));
        var year = sim.step(Year.of(2026), List.of(), List.of());

        // Each $10,000 gift donates all $6,000 of securities in-kind ($4,000 gifted gain), leaves $5,000 cash intact,
        // and funds the $4,000 remainder from chequing ($20,000 - $4,000 - $4,000 = $12,000).
        assertThat(year.accounts().get(summaryId).closing()).isEqualTo(Money.of(5_000));
        assertThat(year.accounts().get(listedId).closing()).isEqualTo(Money.of(5_000));
        assertThat(year.accounts().get(CASH).closing()).isEqualTo(Money.of(12_000));
        var giftedGains = year.booked().stream()
                .filter(HouseholdFlow.GiftedSecuritiesGain.class::isInstance)
                .map(HouseholdFlow.GiftedSecuritiesGain.class::cast)
                .toList();
        assertThat(giftedGains)
                .extracting(HouseholdFlow.GiftedSecuritiesGain::accountId, HouseholdFlow.GiftedSecuritiesGain::amount)
                .containsExactly(tuple(summaryId, Money.of(4_000)), tuple(listedId, Money.of(4_000)));
    }

    private AccountPlan plan(
            List<Taxpayer> people, LifeEvents events, List<Account> accounts, List<Debt> dynamicDebts) {
        return plan(people, List.of(), events, accounts, dynamicDebts, Rate.ZERO, List.of());
    }

    private AccountPlan plan(
            List<Taxpayer> people,
            List<Dependant> dependants,
            LifeEvents events,
            List<Account> accounts,
            List<Debt> dynamicDebts,
            Rate inflationRate,
            List<HouseholdFlow.Scheduled> flows) {
        var assumptions = Assumptions.builder()
                .inflationRate(inflationRate)
                .wageGrowthRate(Rate.ZERO)
                .shelterRate(Rate.ZERO)
                .indexationRate(Rate.ZERO)
                .build();
        return AccountPlan.builder()
                .accounts(accounts.stream()
                        .map(a -> normalizer.normalize(a, assumptions))
                        .toList())
                .dependants(dependants)
                .dynamicDebts(dynamicDebts)
                .market(Market.constant(assumptions, Year.of(2026)))
                .timeline(Timeline.of(LocalDate.parse("2026-01-01"), people))
                .events(events)
                .flows(flows)
                .tax(zeroTax)
                .drawdown(DrawdownPolicy.builder().funding(IN_ORDER).build())
                .earnings(Earnings.none())
                .deathDispositions(PropertyAtDeathDispositions.of(propertyAtDeath))
                .trades(new TradeRecord(
                        new Affiliation() {
                            @Override
                            public Set<PartyId> of(PartyId party, Year year) {
                                return Set.of(party);
                            }

                            @Override
                            public Optional<LocalDate> findDateOfDeath(PersonId person) {
                                return events.findDeath(person);
                            }
                        },
                        Map.of(),
                        new RequestCache<>(capitalProperty::calculate, 16),
                        CapitalPropertyBeanConfig.capitalPropertyRules(ReferenceDataTestUtils.of())
                                .file()
                                .getSuperficialLossPeriodDays()))
                .build();
    }

    private static Taxpayer taxpayer(PersonId id, String birthDate, int lifeExpectancy) {
        return Taxpayer.builder()
                .id(id)
                .name(id.value())
                .birthDate(LocalDate.parse(birthDate))
                .retirementDate(LocalDate.parse("2025-01-01"))
                .lifeExpectancy(lifeExpectancy)
                .residences(List.of(ONTARIO))
                .opening(OPENING)
                .build();
    }
}
