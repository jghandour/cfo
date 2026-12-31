package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.capital.CapitalPropertyBeanConfig;
import com.jagsits.financial.capital.CapitalPropertyCalculator;
import com.jagsits.financial.common.InstalmentBases;
import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.ExpenseId;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.PublishedTable;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.estate.PropertyAtDeathCalculator;
import com.jagsits.financial.personal.tax.InstalmentReminder;
import com.jagsits.financial.personal.tax.PaymentsDeemed;
import com.jagsits.financial.personal.tax.PersonalTaxEngine;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.personal.tax.WorkersBenefitAdvancesPaid;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.AccountNormalizer;
import com.jagsits.financial.planning.account.ChequingAccount;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.account.RrspAccount;
import com.jagsits.financial.planning.account.SavingsAccount;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.LossCarryBack;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.GainSource;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.funding.FundingPolicy;
import com.jagsits.financial.planning.household.funding.DrawdownPolicy;
import com.jagsits.financial.planning.household.funding.IncomeBound;
import com.jagsits.financial.planning.household.funding.IncomeFill;
import com.jagsits.financial.planning.household.funding.PersonBound;
import com.jagsits.financial.planning.investment.SummaryHoldings;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Residence;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.projection.PropertyAtDeathDispositions;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

/**
 * What a household year applies, in order: the plan's flows, naming the account they use, and the engine's own, with
 * each one's origin and character (not in the response until the year's trace).
 * Alex's RRIF opens 2026 at $100,000 (no growth), age 75 on January 1: minimum 0.0582 × 100,000 = $5,820.
 * Withdrawals to pay a bill leave the plan; the others are deposited in chequing.
 */
@NullMarked
class BookedFlowsTest implements WithAssertions {

    private static final IncomeBound TWENTY_THOUSAND = (_, _) -> Money.of(20_000);

    private static final Year YEAR = Year.of(2026);
    private static final LocalDate JUNE_1 = LocalDate.parse("2026-06-01");
    private static final LocalDate DECEMBER_31 = LocalDate.parse("2026-12-31");
    /** What normalizing a taxpayer who lists no residence gives (the tests build their people complete). */
    private static final Residence ONTARIO =
            Residence.builder().from(LocalDate.MIN).province(Province.ON).build();
    /** What normalizing an opening with no undeducted RRSP premiums given gives, with no unused contributions. */
    private static final Taxpayer.Opening OPENING =
            Taxpayer.Opening.builder().undeductedRrspPremiums(Money.ZERO).build();

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonBound ALEX_TWENTY_THOUSAND =
            PersonBound.builder().personId(ALEX).bound(TWENTY_THOUSAND).build();
    private static final PersonId SAM = PersonId.of("sam");
    private static final AccountId RRIF = AccountId.of("rrif");
    private static final AccountId CHEQUING = AccountId.of("chequing");
    private static final ExpenseId BILL = ExpenseId.of("bill");
    private static final AccountId SAM_RRSP = AccountId.of("sam-rrsp");
    private static final AccountId SAVINGS = AccountId.of("savings");
    private static final AccountId NON_REGISTERED = AccountId.of("non-registered");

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

    /** The RRIF minimum's factors, which a RRIF's flows come from. */
    private static final TablesUsed RRIF_FACTORS = TablesUsed.of(List.of(PublishedTable.builder()
            .type(ReferenceTable.Type.RRIF_MINIMUMS)
            .jurisdiction(Jurisdiction.FEDERAL)
            .status(ReferenceTable.Status.VERIFIED)
            .build()));

    private Map<PersonId, Money> owed = Map.of();

    /**
     * The tax `owed`; taxable income is the income itself, so a fill reaches its target dollar for dollar. Each answer
     * holds everyone in the income, as the projection's does.
     */
    private final YearEndTax tax = new YearEndTax() {
        @Override
        public Map<PersonId, Money> byPerson(Year year, Map<PersonId, ReturnAmounts> income) {
            return everyone(income, owed);
        }

        // The engine's reminder on the tax `owed`, its instalment base too.
        @Override
        public Map<PersonId, InstalmentReminder> instalmentReminders(
                Year year,
                Map<PersonId, ReturnAmounts> income,
                Map<PersonId, Money> incomeTaxDeducted,
                Map<PersonId, Money> netTaxOwingLastYear,
                Map<PersonId, LocalDate> deaths) {
            var reminders = new LinkedHashMap<PersonId, InstalmentReminder>();
            everyone(income, owed)
                    .forEach((id, tax) -> reminders.put(
                            id,
                            taxEngine.instalmentReminder(
                                    year,
                                    InstalmentReminder.Facts.builder()
                                            .instalmentBases(InstalmentBases.builder()
                                                    .partI(tax)
                                                    .build())
                                            .netTaxOwing(tax.minus(incomeTaxDeducted.getOrDefault(id, Money.ZERO)))
                                            .netTaxOwingLastYear(netTaxOwingLastYear.getOrDefault(id, Money.ZERO))
                                            .dateOfDeath(deaths.getOrDefault(id, LocalDate.MAX))
                                            .build())));
            return reminders;
        }

        @Override
        public Map<PersonId, Money> taxableIncomes(Year year, Map<PersonId, ReturnAmounts> income) {
            var totals = new LinkedHashMap<PersonId, Money>();
            income.forEach((id, i) -> totals.put(id, i.lines().atFaceValue().plus(i.rrifWithdrawals())));
            return totals;
        }

        @Override
        public Map<PersonId, Money> netIncomes(Year year, Map<PersonId, ReturnAmounts> income) {
            return taxableIncomes(year, income);
        }

        @Override
        public Map<PersonId, Money> adjustedIncomes(Year year, Map<PersonId, ReturnAmounts> income) {
            return taxableIncomes(year, income);
        }

        @Override
        public Map<PersonId, Money> unusedDividendTaxCredits(Year year, Map<PersonId, ReturnAmounts> income) {
            return everyone(income, Map.of());
        }

        @Override
        public Map<PersonId, Money> workersBenefits(Year year, Map<PersonId, ReturnAmounts> income) {
            return everyone(income, Map.of());
        }

        @Override
        public Map<PersonId, Money> workersBenefitDisabilitySupplements(
                Year year, Map<PersonId, ReturnAmounts> income) {
            return everyone(income, Map.of());
        }

        @Override
        public Map<PersonId, PaymentsDeemed> paymentsDeemed(Year year, Map<PersonId, ReturnAmounts> income) {
            var none = new LinkedHashMap<PersonId, PaymentsDeemed>();
            income.keySet().forEach(id -> none.put(id, PaymentsDeemed.NONE));
            return none;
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
        public Map<PersonId, LossCarryBack> commit(Year year, Map<PersonId, ReturnAmounts> income) {
            return Map.of();
        }

        @Override
        public Reassessment rework(Year year, Map<PersonId, ReturnAmounts> changes) {
            return Reassessment.NONE;
        }

        @Override
        public Reassessment reworkAmendedSlips(Year year) {
            return Reassessment.NONE;
        }

        @Override
        public Reassessment reworkAdvances(Year year, Map<PersonId, WorkersBenefitAdvancesPaid> advances) {
            return Reassessment.NONE;
        }

        @Override
        public void paid(
                Year year,
                Map<PersonId, List<com.jagsits.financial.personal.tax.PersonalTaxRequest.MedicalExpense>>
                        medicalByPatient,
                Money donations,
                Map<PersonId, Map<LocalDate, Money>> donorGifts,
                Map<LocalDate, Money> unnamedGifts) {}

        @Override
        public void childCarePaid(
                Year year,
                Map<PersonId, List<com.jagsits.financial.personal.tax.PersonalTaxRequest.ChildCarePayment>> payments) {}

        @Override
        public void workersBenefitAdvancesPaid(Year year, Map<PersonId, WorkersBenefitAdvancesPaid> advances) {}

        @Override
        public void separated(
                Year year,
                Map<PersonId, ReturnAmounts> toSeparation,
                Map<PersonId, ReturnAmounts> toUnion,
                Map<PersonId, Money> premiumsToSeparation,
                Map<PersonId, Money> premiumsToUnion) {}

        @Override
        public TablesUsed tablesUsed(Year year) {
            return TablesUsed.NONE;
        }

        @Override
        public void addSplit(Year year, PersonId personId, SplitDividends split) {
            throw new UnsupportedOperationException("No trust pays on in these cases");
        }
    };

    private final AccountProjector projector = PlanningTestUtils.accountProjector();
    private final PersonalTaxEngine taxEngine = PlanningTestUtils.personalTaxEngine();
    private final AccountNormalizer normalizer = PlanningTestUtils.accountNormalizer();
    private final CapitalPropertyCalculator capitalProperty = PlanningTestUtils.capitalPropertyCalculator();
    private final PropertyAtDeathCalculator propertyAtDeath = PlanningTestUtils.propertyAtDeathCalculator();

    /**
     * $1,000 spent on June 1 from an empty chequing account is drawn from the RRIF (within the minimum: not withheld
     * on), passing through chequing to pay it; December 31 tops the minimum up ($5,820 − $1,000 = $4,820), then a fill
     * to $20,000 takes $14,180 more, withheld on at 20% ($5,000 to $15,000): $2,836, and $11,344 reaches chequing.
     */
    @Test
    void aRrifYear() {
        var alex = alex(90);
        var flows = booked(
                List.of(alex),
                events(alex, LocalDate.parse("2040-12-31")),
                List.of(HouseholdFlow.Expense.builder()
                        .date(JUNE_1)
                        .amount(Money.of(1_000))
                        .fromAccountId(CHEQUING)
                        .expenseId(BILL)
                        .character(TaxCharacter.NON_TAXABLE)
                        .build()),
                DrawdownPolicy.builder()
                        .funding(IN_ORDER)
                        .fills(List.of(IncomeFill.builder()
                                .target(ALEX_TWENTY_THOUSAND)
                                .sources(List.of(RRIF))
                                .build()))
                        .build());

        assertThat(flows).hasSize(9);
        assertThat(flows.subList(0, 6))
                .containsExactly(
                        HouseholdFlow.Expense.builder()
                                .date(JUNE_1)
                                .amount(Money.of(1_000))
                                .fromAccountId(CHEQUING)
                                .expenseId(BILL)
                                .character(TaxCharacter.NON_TAXABLE)
                                .build(),
                        HouseholdFlow.Withdrawal.builder()
                                .date(JUNE_1)
                                .amount(Money.of(1_000))
                                .fromAccountId(RRIF)
                                .reason(HouseholdFlow.Reason.PAYMENT)
                                .origin(FlowOrigin.STRATEGY)
                                .character(TaxCharacter.RRIF_WITHDRAWAL)
                                .tables(RRIF_FACTORS)
                                .build(),
                        HouseholdFlow.Deposit.of(
                                JUNE_1,
                                Money.of(1_000),
                                CHEQUING,
                                HouseholdFlow.Reason.PASSED_THROUGH,
                                FlowOrigin.STRATEGY,
                                TaxCharacter.NON_TAXABLE),
                        HouseholdFlow.Withdrawal.builder()
                                .date(JUNE_1)
                                .amount(Money.of(1_000))
                                .fromAccountId(CHEQUING)
                                .reason(HouseholdFlow.Reason.PASSED_THROUGH)
                                .origin(FlowOrigin.STRATEGY)
                                .character(TaxCharacter.NON_TAXABLE)
                                .build(),
                        HouseholdFlow.Withdrawal.builder()
                                .date(DECEMBER_31)
                                .amount(Money.of(4_820))
                                .fromAccountId(RRIF)
                                .reason(HouseholdFlow.Reason.RRIF_MINIMUM)
                                .origin(FlowOrigin.MANDATORY)
                                .character(TaxCharacter.RRIF_WITHDRAWAL)
                                .tables(RRIF_FACTORS)
                                .build(),
                        HouseholdFlow.Deposit.of(
                                DECEMBER_31,
                                Money.of(4_820),
                                CHEQUING,
                                HouseholdFlow.Reason.RRIF_MINIMUM,
                                FlowOrigin.MANDATORY,
                                TaxCharacter.NON_TAXABLE));
        var fill = (HouseholdFlow.Withdrawal) flows.get(6);
        assertThat(fill.date()).isEqualTo(DECEMBER_31);
        assertThat(fill.reason()).isEqualTo(HouseholdFlow.Reason.FILL);
        assertThat(fill.origin()).isEqualTo(FlowOrigin.STRATEGY);
        assertThat(fill.character()).isEqualTo(TaxCharacter.RRIF_WITHDRAWAL);
        assertThat(fill.amount().amount()).isCloseTo(Money.of(14_180).amount(), within(Money.CENT.amount()));
        var withholding = (HouseholdFlow.Withholding) flows.get(7);
        assertThat(withholding.personId()).isEqualTo(ALEX);
        assertThat(withholding.amount())
                .isEqualTo(fill.amount().times(Rate.of("0.2")).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        assertThat(flows.get(8))
                .isEqualTo(HouseholdFlow.Deposit.of(
                        DECEMBER_31,
                        fill.amount().minus(withholding.amount()),
                        CHEQUING,
                        HouseholdFlow.Reason.FILL,
                        FlowOrigin.STRATEGY,
                        TaxCharacter.NON_TAXABLE));
    }

    /** The same fill, told to deposit into the RRIF itself: a RRIF takes no deposits, so it goes to chequing. */
    @Test
    void aFillGoesToChequingWhenItsAccountTakesNoDeposits() {
        var alex = alex(90);
        var flows = booked(
                List.of(alex),
                events(alex, LocalDate.parse("2040-12-31")),
                List.of(HouseholdFlow.Expense.builder()
                        .date(JUNE_1)
                        .amount(Money.of(1_000))
                        .fromAccountId(CHEQUING)
                        .expenseId(BILL)
                        .character(TaxCharacter.NON_TAXABLE)
                        .build()),
                DrawdownPolicy.builder()
                        .funding(IN_ORDER)
                        .fills(List.of(IncomeFill.builder()
                                .target(ALEX_TWENTY_THOUSAND)
                                .depositTo(RRIF)
                                .sources(List.of(RRIF))
                                .build()))
                        .build());

        assertThat(flows).hasSize(9);
        var fill = (HouseholdFlow.Withdrawal) flows.get(6);
        var withholding = (HouseholdFlow.Withholding) flows.get(7);
        assertThat(flows.get(8))
                .isEqualTo(HouseholdFlow.Deposit.of(
                        DECEMBER_31,
                        fill.amount().minus(withholding.amount()),
                        CHEQUING,
                        HouseholdFlow.Reason.FILL,
                        FlowOrigin.STRATEGY,
                        TaxCharacter.NON_TAXABLE));
    }

    /** Alex dies at the end of 2026: after the $5,820 minimum, the $94,180 left rolls over to Sam's RRSP tax-free. */
    @Test
    void aRolloverAtDeathIsATaxFreeTransfer() {
        var alex = alex(76);
        var sam = Taxpayer.builder()
                .id(SAM)
                .name("Sam")
                .birthDate(LocalDate.parse("1955-01-01"))
                .retirementDate(LocalDate.parse("2020-01-01"))
                .lifeExpectancy(95)
                .residences(List.of(ONTARIO))
                .opening(OPENING)
                .build();
        var events = events(
                alex,
                DECEMBER_31,
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.MIN)
                        .build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2050-12-31"))
                        .build(),
                LifeEvent.Birth.builder()
                        .personId(SAM)
                        .parents(List.of())
                        .date(sam.getBirthDate())
                        .build());
        var flows = booked(
                List.of(alex, sam),
                events,
                List.of(),
                DrawdownPolicy.builder().funding(IN_ORDER).build(),
                RrspAccount.builder()
                        .id(SAM_RRSP)
                        .ownerId(SAM)
                        .holdings(SummaryHoldings.builder()
                                .annualReturnRate(Rate.ZERO)
                                .build())
                        .build());

        assertThat(flows)
                .containsExactly(
                        HouseholdFlow.Withdrawal.builder()
                                .date(DECEMBER_31)
                                .amount(Money.of(5_820))
                                .fromAccountId(RRIF)
                                .reason(HouseholdFlow.Reason.RRIF_MINIMUM)
                                .origin(FlowOrigin.MANDATORY)
                                .character(TaxCharacter.RRIF_WITHDRAWAL)
                                .tables(RRIF_FACTORS)
                                .build(),
                        HouseholdFlow.Deposit.of(
                                DECEMBER_31,
                                Money.of(5_820),
                                CHEQUING,
                                HouseholdFlow.Reason.RRIF_MINIMUM,
                                FlowOrigin.MANDATORY,
                                TaxCharacter.NON_TAXABLE),
                        HouseholdFlow.TaxFreeTransfer.builder()
                                .date(DECEMBER_31)
                                .amount(Money.of(94_180))
                                .fromAccountId(RRIF)
                                .toAccountId(SAM_RRSP)
                                .reason(HouseholdFlow.Reason.ROLLOVER)
                                .origin(FlowOrigin.MANDATORY)
                                .tables(RRIF_FACTORS)
                                .build());
    }

    /**
     * With no spouse, the $94,180 left is taxed on Alex's final return, as other income (s. 146.3(6), not a payment);
     * the plan's last year settles its tax ($1,000) on December 31, from chequing.
     */
    @Test
    void withNoSpouseTheBalanceIsTaxedAtDeath() {
        owed = Map.of(ALEX, Money.of(1_000));
        var alex = alex(76);
        var flows = booked(
                List.of(alex),
                events(alex, DECEMBER_31),
                List.of(),
                DrawdownPolicy.builder().funding(IN_ORDER).build());

        assertThat(flows)
                .containsExactly(
                        HouseholdFlow.Withdrawal.builder()
                                .date(DECEMBER_31)
                                .amount(Money.of(5_820))
                                .fromAccountId(RRIF)
                                .reason(HouseholdFlow.Reason.RRIF_MINIMUM)
                                .origin(FlowOrigin.MANDATORY)
                                .character(TaxCharacter.RRIF_WITHDRAWAL)
                                .tables(RRIF_FACTORS)
                                .build(),
                        HouseholdFlow.Deposit.of(
                                DECEMBER_31,
                                Money.of(5_820),
                                CHEQUING,
                                HouseholdFlow.Reason.RRIF_MINIMUM,
                                FlowOrigin.MANDATORY,
                                TaxCharacter.NON_TAXABLE),
                        HouseholdFlow.TaxedAtDeath.builder()
                                .date(DECEMBER_31)
                                .amount(Money.of(94_180))
                                .fromAccountId(RRIF)
                                .character(TaxCharacter.RRIF_AT_DEATH)
                                .build(),
                        HouseholdFlow.Deposit.of(
                                DECEMBER_31,
                                Money.of(94_180),
                                CHEQUING,
                                HouseholdFlow.Reason.TAXED_AT_DEATH,
                                FlowOrigin.MANDATORY,
                                TaxCharacter.NON_TAXABLE),
                        HouseholdFlow.TaxBalance.builder()
                                .date(DECEMBER_31)
                                .amount(Money.of(1_000))
                                .personId(ALEX)
                                .build(),
                        HouseholdFlow.Withdrawal.builder()
                                .date(DECEMBER_31)
                                .amount(Money.of(1_000))
                                .fromAccountId(CHEQUING)
                                .reason(HouseholdFlow.Reason.PAYMENT)
                                .origin(FlowOrigin.TAX)
                                .character(TaxCharacter.NON_TAXABLE)
                                .build());
    }

    private List<HouseholdFlow> booked(
            List<Taxpayer> people,
            LifeEvents events,
            List<HouseholdFlow.Scheduled> planned,
            DrawdownPolicy policy,
            Account... others) {
        var accounts = new ArrayList<>(List.of(
                ChequingAccount.builder()
                        .id(CHEQUING)
                        .ownerId(ALEX)
                        .cashFlowAccount(true)
                        .annualReturnRate(Rate.ZERO)
                        .build(),
                RrspAccount.builder()
                        .id(RRIF)
                        .ownerId(ALEX)
                        .holdings(SummaryHoldings.builder()
                                .balance(Money.of(100_000))
                                .annualReturnRate(Rate.ZERO)
                                .build())
                        .build()));
        accounts.addAll(List.of(others));
        var assumptions = Assumptions.builder()
                .inflationRate(Rate.ZERO)
                .wageGrowthRate(Rate.ZERO)
                .shelterRate(Rate.ZERO)
                .indexationRate(Rate.ZERO)
                .build();
        var plan = AccountPlan.builder()
                .accounts(accounts.stream()
                        .map(a -> normalizer.normalize(a, assumptions))
                        .toList())
                .market(Market.constant(assumptions, YEAR))
                .timeline(Timeline.of(YEAR.atDay(1), people))
                .events(events)
                .flows(planned)
                .tax(tax)
                .drawdown(policy)
                .earnings(Earnings.none())
                .deathDispositions(PropertyAtDeathDispositions.of(propertyAtDeath))
                .trades(new TradeRecord(
                        (party, _) -> Set.of(party),
                        Map.of(),
                        new RequestCache<>(capitalProperty::calculate, 16),
                        CapitalPropertyBeanConfig.capitalPropertyRules(ReferenceDataTestUtils.of())
                                .file()
                                .getSuperficialLossPeriodDays()))
                .build();
        return projector.start(plan).step(YEAR, List.of(), List.of()).booked();
    }

    private static Map<PersonId, Money> everyone(Map<PersonId, ReturnAmounts> income, Map<PersonId, Money> given) {
        var all = new LinkedHashMap<PersonId, Money>();
        income.keySet().forEach(id -> all.put(id, given.getOrDefault(id, Money.ZERO)));
        return all;
    }

    /** Born July 1, 1950 (75 on January 1, 2026), retired, the RRSP a RRIF since 2022. */
    private static Taxpayer alex(int lifeExpectancy) {
        return Taxpayer.builder()
                .id(ALEX)
                .name("Alex")
                .birthDate(LocalDate.parse("1950-07-01"))
                .retirementDate(LocalDate.parse("2015-01-01"))
                .lifeExpectancy(lifeExpectancy)
                .residences(List.of(ONTARIO))
                .opening(OPENING)
                .build();
    }

    private static LifeEvents events(Taxpayer alex, LocalDate death, LifeEvent... others) {
        var events = new ArrayList<>(List.of(others));
        events.add(LifeEvent.RrifConversion.builder()
                .accountId(RRIF)
                .date(LocalDate.parse("2022-01-01"))
                .build());
        events.add(LifeEvent.Death.builder().personId(alex.getId()).date(death).build());
        events.add(LifeEvent.Birth.builder()
                .personId(alex.getId())
                .parents(List.of())
                .date(alex.getBirthDate())
                .build());
        return LifeEvents.of(events);
    }

    /**
     * Savings of $10,000 at 3% earn $300 of interest, booked for each period it accrued over: to May 31 (the day before
     * June 1's payment) and to December 31. $1,000 paid on June 1 from a non-registered account worth $10,000 with a
     * $5,000 cost base realizes a $500 gain (1,000 − 5,000 × 1,000 / 10,000).
     */
    @Test
    void whatAccountsEarn() {
        var alex = alex(90);
        var flows = booked(
                List.of(alex),
                events(alex, LocalDate.parse("2040-12-31")),
                List.of(HouseholdFlow.Expense.builder()
                        .date(JUNE_1)
                        .amount(Money.of(1_000))
                        .fromAccountId(NON_REGISTERED)
                        .expenseId(BILL)
                        .character(TaxCharacter.NON_TAXABLE)
                        .build()),
                DrawdownPolicy.builder().funding(IN_ORDER).build(),
                SavingsAccount.builder()
                        .id(SAVINGS)
                        .ownerId(ALEX)
                        .balance(Money.of(10_000))
                        .annualReturnRate(Rate.of("0.03"))
                        .build(),
                NonRegisteredAccount.builder()
                        .id(NON_REGISTERED)
                        .ownerId(ALEX)
                        .holdings(SummaryHoldings.builder()
                                .balance(Money.of(10_000))
                                .adjustedCostBase(Money.of(5_000))
                                .annualReturnRate(Rate.ZERO)
                                .build())
                        .build());

        assertThat(flows)
                .containsSubsequence(
                        HouseholdFlow.Withdrawal.builder()
                                .date(JUNE_1)
                                .amount(Money.of(1_000))
                                .fromAccountId(NON_REGISTERED)
                                .reason(HouseholdFlow.Reason.PAYMENT)
                                .origin(FlowOrigin.SCHEDULED)
                                .character(TaxCharacter.NON_TAXABLE)
                                .build(),
                        HouseholdFlow.RealizedGain.builder()
                                .date(JUNE_1)
                                .amount(Money.of(500))
                                .accountId(NON_REGISTERED)
                                .source(GainSource.SALE)
                                .origin(FlowOrigin.SCHEDULED)
                                .build());
        var interest = flows.stream()
                .filter(f -> f instanceof HouseholdFlow.InvestmentIncome i
                        && i.accountId().equals(SAVINGS))
                .map(HouseholdFlow.InvestmentIncome.class::cast)
                .toList();
        assertThat(interest)
                .extracting(HouseholdFlow.InvestmentIncome::date)
                .containsExactly(LocalDate.parse("2026-05-31"), DECEMBER_31);
        assertThat(interest)
                .extracting(HouseholdFlow.InvestmentIncome::character)
                .containsOnly(TaxCharacter.INTEREST);
        assertThat(interest.stream()
                        .map(HouseholdFlow::amount)
                        .collect(Money.summing())
                        .amount())
                .isCloseTo(Money.of(300).amount(), within(Money.CENT.amount()));
    }
}
