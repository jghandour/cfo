package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.toSet;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.personal.tax.CarriedForward;
import com.jagsits.financial.personal.tax.InstalmentReminder;
import com.jagsits.financial.personal.tax.PaymentsDeemed;
import com.jagsits.financial.personal.tax.PensionSplitting;
import com.jagsits.financial.personal.tax.PersonalTax;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxEngine;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.personal.tax.T1ALossCarryback;
import com.jagsits.financial.personal.tax.T1Step6;
import com.jagsits.financial.personal.tax.TaxpayerIncome;
import com.jagsits.financial.personal.tax.WorkersBenefitAdvancesPaid;
import com.jagsits.financial.planning.common.CarriedBack;
import com.jagsits.financial.planning.common.GiftCarryBack;
import com.jagsits.financial.planning.common.LossCarryBack;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.household.income.IncomeProjector;
import com.jagsits.financial.planning.household.projector.DependantBookedIncome;
import com.jagsits.financial.planning.household.projector.DependantTax;
import com.jagsits.financial.planning.household.projector.Reassessment;
import com.jagsits.financial.planning.household.projector.ReturnAmounts;
import com.jagsits.financial.planning.household.projector.YearEndTax;
import com.jagsits.financial.planning.projection.YearInputs.SplitPensionFiled;
import com.jagsits.financial.planning.shareholder.ReturnsTax;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The household's tax for a year, from each person's taxable income (accounts and income flows, CPP and EI deducted
 * from pay) and split income, with the household's medical expenses and donations; pension income splitting only while
 * both of a couple are alive. Donations beyond the year's claim carry forward five years (s. 118.1(1) "total
 * charitable gifts"), the oldest claimed first.
 *
 * <p>What it reads of the plan is the run's {@link HouseholdTaxFacts}; what it keeps is the round's, each part by
 * its own: what the run books into each year (here, with {@link HouseholdGifts}, {@link SeparationIncomes} and
 * {@link DependantReturns}), and the carry-forward and carry-back books. A year's returns are worked by
 * {@link HouseholdReturns} from the incomes asked and the year's {@link YearInputs}, all of the round they read, and
 * kept by both: the settlement, the fills and the report ask for the same ones repeatedly (the pension-splitting search
 * is the costly part), and returns worked before the year changed are never the answer for it after.
 */
final class HouseholdTax implements YearEndTax, ReturnsTax {

    /**
     * Returns kept: a year's for each state of it they were asked in. The benchmark plans work some two hundred a round
     * (60 years of a large family), so many times that.
     */
    private static final int LIMIT = 4_096;

    private final TablesByYear tablesUsed = new TablesByYear();

    private final PersonalTaxEngine taxEngine;
    private final PersonalTaxRules taxRules;
    private final HouseholdTaxFacts facts;

    private final Function<Year, Map<PersonId, SplitDividends>> fixedSplitIncome;
    private final Map<Year, Map<PersonId, SplitDividends>> splitIncome = new HashMap<>();
    /** Year → what the next year's pays amended of each person's T4s' box 18 (EI Act s. 82(6), T4001). */
    private final Map<Year, Map<PersonId, IncomeProjector.YearBeforeAmended>> amendedSlips;

    private final Map<Year, Map<PersonId, List<PersonalTaxRequest.MedicalExpense>>> medicalByPatient = new HashMap<>();
    private final Set<Year> committedMedical = new HashSet<>();
    private @Nullable PersonId lastMedicalPayer;
    /** Year → each payer's child care payments by eligible child (T778 Part A, ITA s. 63(1)(b)). */
    private final Map<Year, Map<PersonId, List<PersonalTaxRequest.ChildCarePayment>>> childCarePayments =
            new HashMap<>();
    /** Year → each person's Canada workers benefit advances, as the year's end gives them (RC210 boxes 10 and 11). */
    private final Map<Year, Map<PersonId, WorkersBenefitAdvancesPaid>> advancesPaid = new HashMap<>();
    /** Year → its committed returns' T1032 split (lines 21000 and 11600), which the year after keeps near. */
    private final Map<Year, Map<PersonId, SplitPensionFiled>> splitPensionsFiled = new HashMap<>();

    private final HouseholdGifts gifts;
    private final SeparationIncomes separations = new SeparationIncomes();
    private final DependantReturns dependants;
    private final CarryForwardBooks carryForward;
    private final CarryBackBook carryBack;
    private final PersonalTaxRequests requests;
    private final HouseholdReturns returns;
    private final Map<Year, Map<PersonId, Money>> rightsOrThings;
    private final HouseholdReturns.RoundPayroll roundPayroll;
    private final ReturnsCache sharedReturnsCache;

    private final List<Warning> warnings = new ArrayList<>();

    private final RequestCache<ReturnsAsked, PersonalTaxEngine.Household> returnsCache =
            new RequestCache<>(this::work, LIMIT);
    /**
     * The returns the report shows, with their marginal rates: a year's committed income, and the last's with its
     * gains.
     */
    private final RequestCache<ReturnsAsked, Map<PersonId, PersonalTax>> reportedCache =
            new RequestCache<>(this::withMarginalRates, LIMIT);

    /**
     * @param fixedSplitIncome the round's dividends that are split income (TOSI) each year, before the run adds its own
     * @param rightsOrThings   the round's rights or things owed at each death, by year
     * @param amendedSlips     the round's T4s each year's pays amended of the year before's, by the year amended
     */
    HouseholdTax(
            PersonalTaxEngine taxEngine,
            PersonalTaxCalculator calculator,
            PersonalTaxRules taxRules,
            HouseholdTaxFacts facts,
            Function<Year, Map<PersonId, SplitDividends>> fixedSplitIncome,
            Map<Year, Map<PersonId, Money>> rightsOrThings,
            Map<Year, Map<PersonId, IncomeProjector.YearBeforeAmended>> amendedSlips) {
        this(
                taxEngine,
                calculator,
                taxRules,
                facts,
                fixedSplitIncome,
                rightsOrThings,
                amendedSlips,
                null,
                HouseholdReturns.RoundPayroll.NONE);
    }

    HouseholdTax(
            PersonalTaxEngine taxEngine,
            PersonalTaxCalculator calculator,
            PersonalTaxRules taxRules,
            HouseholdTaxFacts facts,
            Function<Year, Map<PersonId, SplitDividends>> fixedSplitIncome,
            Map<Year, Map<PersonId, Money>> rightsOrThings,
            Map<Year, Map<PersonId, IncomeProjector.YearBeforeAmended>> amendedSlips,
            CarryBackBook.@Nullable EstateT3Claim estateT3Claim) {
        this(
                taxEngine,
                calculator,
                taxRules,
                facts,
                fixedSplitIncome,
                rightsOrThings,
                amendedSlips,
                estateT3Claim,
                HouseholdReturns.RoundPayroll.NONE);
    }

    /**
     * Personal tax returns shared across payment and trust rounds of one projection (each round creates its own
     * {@link HouseholdTax}, while unchanged earlier years ask for the exact same returns).
     */
    static final class ReturnsCache {
        private final Cache<SharedAsked, PersonalTaxEngine.Household> returnsCache;
        private final Cache<SharedMedicalAsked, MedicalExpenseOptimizer.Choice> medicalCache;

        ReturnsCache() {
            this(LIMIT);
        }

        ReturnsCache(int limit) {
            this.returnsCache = Caffeine.newBuilder().maximumSize(limit).build();
            this.medicalCache = Caffeine.newBuilder().maximumSize(limit).build();
        }

        private PersonalTaxEngine.Household answer(SharedAsked key, Supplier<PersonalTaxEngine.Household> compute) {
            return returnsCache.get(key, _ -> compute.get());
        }

        private MedicalExpenseOptimizer.Choice answerMedical(
                SharedMedicalAsked key, Supplier<MedicalExpenseOptimizer.Choice> compute) {
            return medicalCache.get(key, _ -> compute.get());
        }
    }

    HouseholdTax(
            PersonalTaxEngine taxEngine,
            PersonalTaxCalculator calculator,
            PersonalTaxRules taxRules,
            HouseholdTaxFacts facts,
            Function<Year, Map<PersonId, SplitDividends>> fixedSplitIncome,
            Map<Year, Map<PersonId, Money>> rightsOrThings,
            Map<Year, Map<PersonId, IncomeProjector.YearBeforeAmended>> amendedSlips,
            CarryBackBook.@Nullable EstateT3Claim estateT3Claim,
            HouseholdReturns.RoundPayroll roundPayroll) {
        this(
                taxEngine,
                calculator,
                taxRules,
                facts,
                fixedSplitIncome,
                rightsOrThings,
                amendedSlips,
                estateT3Claim,
                roundPayroll,
                new ReturnsCache());
    }

    HouseholdTax(
            PersonalTaxEngine taxEngine,
            PersonalTaxCalculator calculator,
            PersonalTaxRules taxRules,
            HouseholdTaxFacts facts,
            Function<Year, Map<PersonId, SplitDividends>> fixedSplitIncome,
            Map<Year, Map<PersonId, Money>> rightsOrThings,
            Map<Year, Map<PersonId, IncomeProjector.YearBeforeAmended>> amendedSlips,
            CarryBackBook.@Nullable EstateT3Claim estateT3Claim,
            HouseholdReturns.RoundPayroll roundPayroll,
            ReturnsCache sharedReturnsCache) {
        this.taxEngine = taxEngine;
        this.taxRules = taxRules;
        this.facts = facts;
        this.fixedSplitIncome = fixedSplitIncome;
        this.rightsOrThings = Map.copyOf(rightsOrThings);
        this.amendedSlips = Map.copyOf(amendedSlips);
        this.roundPayroll = roundPayroll;
        this.sharedReturnsCache = requireNonNull(sharedReturnsCache);
        this.carryForward = new CarryForwardBooks(taxEngine, taxRules, facts.timeline(), warnings);
        this.requests = new PersonalTaxRequests(facts, roundPayroll);
        this.returns =
                new HouseholdReturns(taxEngine, facts, new RightsOrThings(rightsOrThings), requests, roundPayroll);
        this.dependants = new DependantReturns(taxEngine, facts);
        this.carryBack = new CarryBackBook(
                new BookReturns(),
                calculator,
                facts.decidedAfterRun().stream().map(TaxYear::calendar).collect(toSet()),
                warnings,
                estateT3Claim);
        this.gifts = new HouseholdGifts(facts, carryForward, carryBack);
    }

    @Override
    public Map<PersonId, PersonalTax> of(Year year, Map<PersonId, ReturnAmounts> income) {
        return household(year, income, Map.of()).taxes();
    }

    Map<PersonId, PersonalTax> reported(Year year, Map<PersonId, ReturnAmounts> income) {
        return reportedCache.answer(asked(year, income, Map.of()));
    }

    private PersonalTaxEngine.Household household(
            Year year, Map<PersonId, ReturnAmounts> income, Map<PersonId, CarriedBack> carriedBack) {
        var asked = asked(year, income, carriedBack);
        if (shouldOptimizeMedical(year, asked.inputs().medicalByPatient(), income)) {
            return optimizeMedical(asked).household();
        }
        return returnsCache.answer(asked);
    }

    private ReturnsAsked asked(Year year, Map<PersonId, ReturnAmounts> income, Map<PersonId, CarriedBack> carriedBack) {
        return ReturnsAsked.builder()
                .income(income)
                .carriedBack(carriedBack)
                .inputs(inputs(year))
                .build();
    }

    private PersonalTaxEngine.Household work(ReturnsAsked asked) {
        return evaluateRaw(asked);
    }

    private boolean shouldOptimizeMedical(
            Year year,
            Map<PersonId, List<PersonalTaxRequest.MedicalExpense>> medical,
            Map<PersonId, ReturnAmounts> income) {
        return !medical.isEmpty()
                && !committedMedical.contains(year)
                && facts.events().isCouple(year)
                && income.size() == 2;
    }

    private MedicalExpenseOptimizer.Choice optimizeMedical(ReturnsAsked asked) {
        Year year = asked.inputs().year();
        var key = SharedMedicalAsked.builder()
                .asked(sharedAsked(year, asked))
                .preferredPayer(lastMedicalPayer)
                .build();
        var choice = sharedReturnsCache.answerMedical(
                key,
                () -> MedicalExpenseOptimizer.optimize(
                        asked.inputs().medicalByPatient(),
                        asked.income().keySet(),
                        returns.claimed(asked.inputs()),
                        lastMedicalPayer,
                        candidate -> evaluateRaw(asked.toBuilder()
                                .inputs(asked.inputs().toBuilder()
                                        .medicalByPatient(candidate)
                                        .build())
                                .build()),
                        (candidate, elected) -> returns.of(
                                asked.income(),
                                asked.carriedBack(),
                                asked.inputs().toBuilder()
                                        .medicalByPatient(candidate)
                                        .build(),
                                PensionSplitting.NOT_ELECTED,
                                elected)));
        lastMedicalPayer = preferredMedicalPayer(choice);
        return choice;
    }

    private static @Nullable PersonId preferredMedicalPayer(MedicalExpenseOptimizer.Choice choice) {
        PersonId best = null;
        Money lowestNet = null;
        for (var entry : choice.household().taxes().entrySet()) {
            Money net = entry.getValue().netIncome();
            if (lowestNet == null || net.isLessThan(lowestNet)) {
                lowestNet = net;
                best = entry.getKey();
            }
        }
        return best;
    }

    private PersonalTaxEngine.Household evaluateRaw(ReturnsAsked asked) {
        return sharedReturnsCache.answer(
                sharedAsked(asked.inputs().year(), asked),
                () -> returns.of(asked.income(), asked.carriedBack(), asked.inputs()));
    }

    private SharedAsked sharedAsked(Year year, ReturnsAsked asked) {
        return SharedAsked.builder()
                .asked(asked)
                .pensionSplitting(facts.pensionSplitting().apply(year))
                .rightsOrThings(rightsOrThings.getOrDefault(year, Map.of()))
                .selfEmployedCpp(roundPayroll.selfEmployedCpp().getOrDefault(year, Map.of()))
                .t4s(roundPayroll.t4s().getOrDefault(year, Map.of()))
                .cppElectedToStop(roundPayroll.cppElectedToStop())
                .cppRetirementPensionFirstPayment(roundPayroll.cppRetirementPensionFirstPayment())
                .build();
    }

    private Map<PersonId, PersonalTax> withMarginalRates(ReturnsAsked asked) {
        return taxEngine.withMarginalRates(
                asked.inputs().year(),
                returnsCache.answer(asked),
                facts.market().indexation());
    }

    /** The year as it now stands: all its returns are worked from besides the incomes asked. */
    private YearInputs inputs(Year year) {
        return inputs(year, splitIn(year));
    }

    private YearInputs inputs(Year year, Map<PersonId, SplitDividends> split) {
        return YearInputs.builder()
                .year(year)
                .carriedIn(carryForward.carriedIn(year))
                .gifts(gifts.in(year))
                .medicalByPatient(medicalByPatient.getOrDefault(year, Map.of()))
                .childCarePayments(childCarePayments.getOrDefault(year, Map.of()))
                .advancesPaid(advancesPaid.getOrDefault(year, Map.of()))
                .splitIncome(split)
                .separationIncomes(separations.in(year))
                .dependants(dependants.in(year).claimed())
                .splitPensionsLastYear(splitPensionsFiled.getOrDefault(year.minusYears(1), Map.of()))
                .build();
    }

    @Override
    public Map<PersonId, Money> byPerson(Year year, Map<PersonId, ReturnAmounts> income) {
        return mapValues(of(year, income), HouseholdTax::payable);
    }

    @Override
    public Map<PersonId, Money> taxableIncomes(Year year, Map<PersonId, ReturnAmounts> income) {
        // As the calculator writes it, to the cent: what the benefits read from the return.
        return mapValues(of(year, income), PersonalTax::taxableIncome);
    }

    @Override
    public Map<PersonId, Money> netIncomes(Year year, Map<PersonId, ReturnAmounts> income) {
        return mapValues(of(year, income), PersonalTax::netIncome);
    }

    @Override
    public Map<PersonId, Money> adjustedIncomes(Year year, Map<PersonId, ReturnAmounts> income) {
        return mapValues(of(year, income), PersonalTax::adjustedIncome);
    }

    @Override
    public Map<PersonId, Money> workersBenefits(Year year, Map<PersonId, ReturnAmounts> income) {
        return mapValues(of(year, income), PersonalTax::workersBenefitDeemedPaid);
    }

    @Override
    public Map<PersonId, Money> workersBenefitDisabilitySupplements(Year year, Map<PersonId, ReturnAmounts> income) {
        return mapValues(of(year, income), PersonalTax::workersBenefitDisabilitySupplement);
    }

    @Override
    public Map<PersonId, PaymentsDeemed> paymentsDeemed(Year year, Map<PersonId, ReturnAmounts> income) {
        return mapValues(of(year, income), PersonalTax::paymentsDeemed);
    }

    @Override
    public Money selfEmploymentIncome(Year year, PersonId personId) {
        return facts.businessYears().netIncome(year, personId);
    }

    @Override
    public Money selfEmployedCppPayable(Year year, PersonId personId) {
        return roundPayroll.selfEmployedCpp(year, personId).payable();
    }

    @Override
    public boolean hasBusinesses(Year year, PersonId personId) {
        return !facts.businessYears().lines(year, personId).isEmpty();
    }

    @Override
    public Map<PersonId, Money> unusedDividendTaxCredits(Year year, Map<PersonId, ReturnAmounts> income) {
        return mapValues(of(year, income), PersonalTax::unusedDividendTaxCredit);
    }

    /**
     * One run of the household's returns with the person's as {@code asThough}, the couple's T1032 split the one elected
     * on the filed returns (the election stands as made; none where they split nothing), not searched for again.
     */
    @Override
    public NetIncomeAndCredit asThough(
            Year year, Map<PersonId, ReturnAmounts> filed, PersonId id, ReturnAmounts asThough) {
        var elected = of(year, filed).entrySet().stream()
                .filter(e -> e.getValue().splitPensionDeduction().isPositive())
                .findFirst()
                .map(e -> PersonalTaxEngine.ElectedSplit.builder()
                        .fromId(e.getKey())
                        .amount(e.getValue().splitPensionDeduction())
                        .build());
        var incomes = new LinkedHashMap<>(filed);
        incomes.put(id, asThough);
        var household = returns.of(incomes, Map.of(), inputs(year), PensionSplitting.NOT_ELECTED, elected.orElse(null));
        var tax = getRequired(household.taxes(), id);
        return NetIncomeAndCredit.builder()
                .netIncome(tax.netIncome())
                .unusedDividendTaxCredit(tax.unusedDividendTaxCredit())
                .build();
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tablesUsed.get(year, y -> taxEngine.tablesUsed(y).plus(taxRules.tablesUsed(y)));
    }

    @Override
    public void paid(
            Year year,
            Map<PersonId, List<PersonalTaxRequest.MedicalExpense>> medical,
            Money donations,
            Map<PersonId, Map<LocalDate, Money>> donorGifts,
            Map<LocalDate, Money> unnamedGifts) {
        medicalByPatient.put(year, copyOf(medical));
        committedMedical.remove(year);
        gifts.paid(year, donations, donorGifts, unnamedGifts);
    }

    @Override
    public void childCarePaid(Year year, Map<PersonId, List<PersonalTaxRequest.ChildCarePayment>> payments) {
        childCarePayments.put(year, copyOf(payments));
    }

    @Override
    public void workersBenefitAdvancesPaid(Year year, Map<PersonId, WorkersBenefitAdvancesPaid> advances) {
        advancesPaid.put(year, Map.copyOf(advances));
    }

    /** The year's are kept as they are now: a list the caller changes later changes nothing here. */
    private static <T> Map<PersonId, List<T>> copyOf(Map<PersonId, List<T>> byPerson) {
        var copy = new HashMap<PersonId, List<T>>();
        byPerson.forEach((id, entries) -> copy.put(id, List.copyOf(entries)));
        return Map.copyOf(copy);
    }

    /**
     * Each one's income while married, on what was booked to the separation less the same to the union's day
     * ({@link SeparationIncomes#separated}): the year as booked so far, with no split income taken out (it's added
     * back) and none of the separation incomes being worked out.
     */
    @Override
    public void separated(
            Year year,
            Map<PersonId, ReturnAmounts> toSeparation,
            Map<PersonId, ReturnAmounts> toUnion,
            Map<PersonId, Money> premiumsToSeparation,
            Map<PersonId, Money> premiumsToUnion) {
        var asBooked =
                inputs(year, Map.of()).toBuilder().separationIncomes(Map.of()).build();
        var adjustedToUnion = returns.adjustedIncomesAsBooked(toUnion, asBooked);
        var adjustedToSeparation = returns.adjustedIncomesAsBooked(toSeparation, asBooked);
        separations.separated(
                year,
                SeparationIncomes.BookedToDay.builder()
                        .adjusted(adjustedToSeparation)
                        .amounts(toSeparation)
                        .premiums(premiumsToSeparation)
                        .build(),
                SeparationIncomes.BookedToDay.builder()
                        .adjusted(adjustedToUnion)
                        .amounts(toUnion)
                        .premiums(premiumsToUnion)
                        .build());
    }

    /** Adds other income (such as an RESP EAP) to a dependant's return for {@code year}. */
    @Override
    public void addDependantOtherIncome(Year year, PersonId dependantId, Money amount) {
        dependants.addOtherIncome(year, dependantId, amount);
    }

    @Override
    public void setDependantBookedIncome(Year year, Map<PersonId, DependantBookedIncome> income) {
        dependants.setBookedIncome(year, income);
    }

    @Override
    public Map<PersonId, DependantTax> dependantTaxes(Year year) {
        return dependants.taxes(year);
    }

    @Override
    public Money dependantNetIncome(Year year, PersonId dependantId) {
        return dependants.in(year).claimed().netIncome(dependantId);
    }

    @Override
    public Reassessment reworkDependantIncome(Year year, Map<PersonId, DependantBookedIncome> income) {
        return dependants.rework(year, income);
    }

    Map<PersonId, PersonalTax> dependantPersonalTaxes(Year year) {
        return dependants.personalTaxes(year);
    }

    Map<PersonId, PersonalTax> reportedDependants(Year year) {
        return dependants.reported(year);
    }

    private final Map<PersonId, Money> fhsaToEstate = new LinkedHashMap<>();

    @Override
    public void fhsaToEstate(Map<PersonId, Money> amounts) {
        amounts.forEach((id, amount) -> {
            if (amount.isPositive()) {
                fhsaToEstate.merge(id, amount, Money::plus);
            }
        });
    }

    /**
     * Carries to the next year the donations the year didn't claim (five years) and each person's minimum tax not yet
     * recovered (seven years, T691 Part 8), oldest used first; what's older expires. Net capital losses carry as each
     * person's tax leaves them (they don't expire).
     */
    @Override
    public Map<PersonId, LossCarryBack> commit(Year year, Map<PersonId, ReturnAmounts> income) {
        var yearMedical = medicalByPatient.getOrDefault(year, Map.of());
        if (shouldOptimizeMedical(year, yearMedical, income)) {
            var chosen = optimizeMedical(asked(year, income, Map.of())).medicalByPatient();
            medicalByPatient.put(year, chosen);
            committedMedical.add(year);
        }
        var taxes = of(year, income);
        taxes.values().stream()
                .map(PersonalTax::pensionSplitSearch)
                .filter(c -> !c.settled())
                .findFirst()
                .ifPresent(c -> warnings.add(Solver.PENSION_SPLIT.notSettled(year, List.copyOf(taxes.keySet()), c)));
        taxes.forEach((id, tax) -> {
            if (!tax.foreignTaxSearch().settled()) {
                warnings.add(Solver.FOREIGN_TAX_DEDUCTION.notSettled(year, List.of(id), tax.foreignTaxSearch()));
            }
            if (!tax.workersBenefitAddBackSearch().settled()) {
                warnings.add(Solver.WORKERS_BENEFIT_ADD_BACK.notSettled(
                        year, List.of(id), tax.workersBenefitAddBackSearch()));
            }
        });
        var carryBacks = carryBack.commit(year, income, taxes);
        var committed = household(year, income, Map.of());
        carryOut(year, committed, Map.of(), true);
        dependants.carryOut(year);
        splitPensionsFiled.put(year, SplitPensionFiled.of(committed.taxes()));
        return carryBacks;
    }

    Map<PersonId, LossCarryBack> carryBacksNow(Year year) {
        return carryBack.carryBacksNow(year);
    }

    Map<PersonId, Money> refundsRepaid(Year year, Map<PersonId, LossCarryBack> now) {
        return carryBack.refundsRepaid(year, now);
    }

    Map<PersonId, ReturnAmounts> asReworked(Year year, Map<PersonId, ReturnAmounts> income) {
        return carryBack.asReworked(year, income);
    }

    /**
     * Reworks a committed year's returns with what each person's now adds to them: taxpayer entries through
     * {@link CarryBackBook#rework}, dependant entries through {@link DependantReturns#reworkLosses} (reassessing
     * taxpayers too when dependant net income or tuition transfers change).
     */
    @Override
    public Reassessment rework(Year year, Map<PersonId, ReturnAmounts> changes) {
        if (facts.dependants().isEmpty()) {
            return carryBack.rework(year, changes);
        }
        Map<PersonId, ReturnAmounts> taxpayerChanges = null;
        Map<PersonId, ReturnAmounts> dependantChanges = null;
        for (var entry : changes.entrySet()) {
            if (dependants.isDependant(entry.getKey())) {
                if (dependantChanges == null) {
                    dependantChanges = new LinkedHashMap<>();
                }
                dependantChanges.put(entry.getKey(), entry.getValue());
            } else {
                if (taxpayerChanges == null) {
                    taxpayerChanges = new LinkedHashMap<>();
                }
                taxpayerChanges.put(entry.getKey(), entry.getValue());
            }
        }
        if (dependantChanges == null) {
            return carryBack.rework(year, changes);
        }
        var depChanges = dependantChanges;
        var tpChanges = taxpayerChanges == null ? Map.<PersonId, ReturnAmounts>of() : taxpayerChanges;
        Reassessment[] depReassessment = {Reassessment.NONE};
        var taxpayerReassessment = carryBack.reworkIfChanged(year, tpChanges, () -> {
            var years = dependants.committedFrom(year);
            var claimedBefore = new ArrayList<DependantReturns.Claimed>(years.size());
            for (var y : years) {
                claimedBefore.add(dependants.in(y).claimed());
            }
            depReassessment[0] = dependants.reworkLosses(year, depChanges);
            for (int i = 0; i < years.size(); i++) {
                if (!dependants.in(years.get(i)).claimed().equals(claimedBefore.get(i))) {
                    return true;
                }
            }
            return false;
        });
        return mergeReassessments(taxpayerReassessment, depReassessment[0]);
    }

    private static Reassessment mergeReassessments(Reassessment base, Reassessment dep) {
        if (dep.equals(Reassessment.NONE)) {
            return base;
        }
        if (base.equals(Reassessment.NONE)) {
            return dep;
        }
        var tax = new LinkedHashMap<>(base.tax());
        dep.tax().forEach((id, amount) -> tax.merge(id, amount, Money::plus));
        var deemed = new LinkedHashMap<>(base.paymentsDeemed());
        dep.paymentsDeemed().forEach((id, amount) -> deemed.merge(id, amount, Money::plus));
        return base.toBuilder().tax(tax).paymentsDeemed(deemed).build();
    }

    @Override
    public Reassessment reworkAdvances(Year year, Map<PersonId, WorkersBenefitAdvancesPaid> advances) {
        var copy = Map.copyOf(advances);
        if (copy.equals(advancesPaid.get(year))) {
            return Reassessment.NONE;
        }
        return carryBack.rework(year, Map.of(), () -> advancesPaid.put(year, copy));
    }

    @Override
    public Reassessment reworkAmendedSlips(Year year) {
        var amended = amendedSlips.getOrDefault(year, Map.of());
        if (amended.isEmpty()) {
            return Reassessment.NONE;
        }
        var changes = new LinkedHashMap<PersonId, ReturnAmounts>();
        var refunded = new LinkedHashMap<PersonId, Money>();
        amended.forEach((personId, slips) -> {
            if (!slips.eiPremiums().isZero()) {
                changes.put(personId, ReturnAmounts.NONE.withEiPremiums(slips.eiPremiums()));
            }
            if (!slips.eiOverpayment().isZero()) {
                refunded.put(personId, slips.eiOverpayment());
            }
        });
        var reassessed = changes.isEmpty() ? Reassessment.NONE : carryBack.rework(year, changes);
        return reassessed.toBuilder().eiOverpayment(refunded).build();
    }

    private Map<PersonId, T1ALossCarryback> carryOut(
            Year year, PersonalTaxEngine.Household household, Map<PersonId, CarriedBack> carriedBack, boolean warn) {
        var yearGifts = gifts.in(year);
        return carryForward.carryOut(
                year, household, yearGifts, carryBack.carriedBackFrom(year), YearGifts.ofYearAfter(carriedBack), warn);
    }

    /**
     * Each one's final return's gifts of the year carried back to the year before (s. 118.1(1) "total charitable gifts"
     * (c)(i)(B)) and what they refunded.
     */
    @Override
    public Map<PersonId, GiftCarryBack> giftCarryBacks(Year year) {
        return carryBack.giftCarryBacks(year);
    }

    /** A committed year's returns as they now stand, every carry-back to it in. */
    Map<PersonId, PersonalTax> asReassessed(Year year) {
        return carryBack.asReassessed(year);
    }

    @Override
    public Map<PersonId, Money> refiled(Year year) {
        return carryBack.refiled(year);
    }

    /**
     * Decides the carry-backs of the death years that wait for the run's end on their final returns as filed with the
     * gains it doesn't have ({@code withGains}, the year's and its income as committed): {@link
     * CarryBackBook#decideAfterRun}.
     */
    void decideAfterRun(BiFunction<Year, Map<PersonId, ReturnAmounts>, Map<PersonId, ReturnAmounts>> withGains) {
        carryBack.decideAfterRun(withGains);
    }

    /**
     * Raises the returns of the death years decided after the run with the will's gifts their estates' first T3s leave
     * lost: {@link CarryBackBook#raiseWillGiftsAfterRun}. Returns whether any year's returns rose.
     */
    boolean raiseWillGiftsAfterRun(
            BiFunction<Year, Map<PersonId, ReturnAmounts>, Map<PersonId, ReturnAmounts>> withGains,
            Map<PersonId, PlanEstates.SharesEstateReturn> sharesT3Claims) {
        return carryBack.raiseWillGiftsAfterRun(withGains, sharesT3Claims);
    }

    /**
     * Carries the gifts of the death years that wait for the run's end back to the year before, on their final returns
     * as filed with every gain the run doesn't have but the shares' ({@code withOtherGains}), before the shares at the
     * deaths are worked: {@link CarryBackBook#carryGiftsBackBeforeShares}.
     */
    void carryGiftsBackBeforeShares(
            BiFunction<Year, Map<PersonId, ReturnAmounts>, Map<PersonId, ReturnAmounts>> withOtherGains) {
        carryBack.carryGiftsBackBeforeShares(withOtherGains);
    }

    Money estateGiftsClaimedInYearBefore(PersonId personId, Year year) {
        return gifts.estateGiftsClaimedInYearBefore(personId, year);
    }

    Money estateGiftsDeducted(PersonId personId, Year year) {
        return gifts.estateGiftsDeducted(personId, year);
    }

    /**
     * By year decided after the run, what it changed of the tax the run filed of each who died in it whose estate pays
     * it or is refunded it: the last death's, and an earlier one's whose estate leaves the household (both after the
     * run, as the final return's balance). The rest is the household's after the plan ({@link #householdAfterRun}).
     */
    Map<Year, Map<PersonId, Money>> estatesAfterRun() {
        var estates = new LinkedHashMap<Year, Map<PersonId, Money>>();
        new TreeMap<>(carryBack.afterRunChanges()).forEach((year, change) -> {
            var estate = new LinkedHashMap<PersonId, Money>();
            change.forEach((personId, amount) -> {
                if (facts.estatesOwn(year, personId)) {
                    estate.put(personId, amount);
                }
            });
            if (!estate.isEmpty()) {
                estates.put(year, Map.copyOf(estate));
            }
        });
        return estates;
    }

    /**
     * What the years decided after the run changed of the tax the run filed that no estate pays ({@link
     * #estatesAfterRun}): a survivor's, the household's to pay after the plan, or to be refunded.
     */
    Money householdAfterRun() {
        Money rest = Money.ZERO;
        for (var entry : carryBack.afterRunChanges().entrySet()) {
            for (var change : entry.getValue().entrySet()) {
                if (!facts.estatesOwn(entry.getKey(), change.getKey())) {
                    rest = rest.plus(change.getValue());
                }
            }
        }
        return rest;
    }

    @Override
    public Map<PersonId, InstalmentReminder> instalmentReminders(
            Year year,
            Map<PersonId, ReturnAmounts> income,
            Map<PersonId, Money> incomeTaxDeducted,
            Map<PersonId, Money> netTaxOwingLastYear,
            Map<PersonId, LocalDate> deaths) {
        var reminders = new LinkedHashMap<PersonId, InstalmentReminder>();
        of(year, income)
                .forEach((id, tax) -> reminders.put(
                        id,
                        taxEngine.instalmentReminder(
                                year,
                                tax,
                                getRequired(incomeTaxDeducted, id),
                                getRequired(netTaxOwingLastYear, id),
                                getRequired(deaths, id))));
        return reminders;
    }

    static Money payable(PersonalTax tax) {
        return tax.everyReturnsTax();
    }

    List<Warning> warnings() {
        return List.copyOf(warnings);
    }

    /**
     * The personal tax calculator's request that gives the year's tax on {@code income}, in the year's dollars, for the
     * people alive in it ({@link PersonalTaxRequests#request}).
     */
    @Override
    public PersonalTaxRequest request(
            Year year,
            Map<PersonId, ReturnAmounts> income,
            Map<PersonId, T1Step6> step6,
            Map<PersonId, WorkersBenefitAdvancesPaid> advances) {
        return request(year, income, step6, advances, Map.of(), carryBack.carriedBackFrom(year));
    }

    private PersonalTaxRequest request(
            Year year,
            Map<PersonId, ReturnAmounts> income,
            Map<PersonId, T1Step6> step6,
            Map<PersonId, WorkersBenefitAdvancesPaid> advances,
            Map<PersonId, CarriedBack> carriedBack,
            Map<PersonId, T1ALossCarryback> lossCarrybacks) {
        var inputs = inputs(year);
        var yearGifts = inputs.gifts();
        return requests.request(
                year,
                returns.incomes(income, carriedBack, inputs),
                step6,
                advances,
                PersonalTaxRequests.YearClaims.builder()
                        .carriedIn(inputs.carriedIn())
                        .pooledGifts(yearGifts.pooled())
                        .childCarePayments(inputs.childCarePayments())
                        .ownGifts(yearGifts.ownLeft())
                        .giftsMadeByThem(yearGifts.madeByThemLeft())
                        .giftsOfYearAfter(YearGifts.ofYearAfter(carriedBack))
                        .dependants(returns.claimed(inputs))
                        .separationIncomes(people -> separationIncomes(inputs, people))
                        .lossCarrybacks(lossCarrybacks)
                        .build());
    }

    private static List<PersonalTaxRequest.SeparationIncome> separationIncomes(
            YearInputs inputs, Collection<PersonId> people) {
        return people.stream()
                .flatMap(id -> Optional.ofNullable(inputs.separationIncomes().get(id))
                        .map(s -> PersonalTaxRequest.SeparationIncome.builder()
                                .personId(id)
                                .income(s.income())
                                .rrspPremiumsWhileMarried(s.rrspPremiumsWhileMarried())
                                .oasPensionWhileMarried(s.oasPensionWhileMarried())
                                .build())
                        .stream())
                .toList();
    }

    /**
     * Split income (TOSI) the run decides: a class dividend out of a pool to a person not free of TOSI that year, added
     * before the year's tax is worked out.
     */
    @Override
    public void addSplit(Year year, PersonId personId, SplitDividends split) {
        var added = new HashMap<>(splitIn(year));
        added.merge(personId, split, SplitDividends::plus);
        splitIncome.put(year, Map.copyOf(added));
    }

    /** The year's split income: its fixed dividends' first asked once the year is under way, then what's added. */
    private Map<PersonId, SplitDividends> splitIn(Year year) {
        return splitIncome.computeIfAbsent(year, y -> Map.copyOf(fixedSplitIncome.apply(y)));
    }

    private static <K, V, R> Map<K, R> mapValues(Map<K, V> map, Function<V, R> value) {
        var result = new LinkedHashMap<K, R>();
        map.forEach((k, v) -> result.put(k, value.apply(v)));
        return result;
    }

    private final class BookReturns implements CarryBackBook.Returns {

        @Override
        public Money fhsaToEstate(PersonId id) {
            return fhsaToEstate.getOrDefault(id, Money.ZERO);
        }

        @Override
        public PersonalTaxEngine.Household compute(
                Year year, Map<PersonId, ReturnAmounts> income, Map<PersonId, CarriedBack> carriedBack) {
            return household(year, income, carriedBack);
        }

        @Override
        public PersonalTaxRequest request(
                Year year, Map<PersonId, ReturnAmounts> income, Map<PersonId, CarriedBack> carriedBack) {
            return HouseholdTax.this.request(year, income, Map.of(), Map.of(), carriedBack, Map.of());
        }

        /**
         * A reworked year's returns are committed again: the next year's optimal split weighs last year's as these
         * returns now elect it ({@link YearInputs#splitPensionsLastYear}). A loss carried back re-runs the years it
         * goes to without committing them: the year after each was elected before the loss was had, and the next to
         * elect reads the loss's own year. Either way what the year carries on is its returns' as now assessed, with
         * the losses of later years carried back to it: one source for the next year's carry-ins.
         */
        @Override
        public Map<PersonId, T1ALossCarryback> carryOut(
                Year year,
                Map<PersonId, ReturnAmounts> income,
                Map<PersonId, CarriedBack> carriedBack,
                boolean commit) {
            var household = household(year, income, Map.of());
            if (commit) {
                splitPensionsFiled.put(year, SplitPensionFiled.of(household.taxes()));
            }
            var assessed = household(year, income, carriedBack);
            return HouseholdTax.this.carryOut(year, assessed, carriedBack, false);
        }

        @Override
        public Map<PersonId, CarryBackBook.GiftsLeft> giftsLeft(
                Year year, Map<PersonId, ReturnAmounts> income, Map<PersonId, CarriedBack> carriedBack) {
            var yearGifts = gifts.in(year);
            var made = yearGifts.madeByThemLeft();
            var own = yearGifts.ownLeft();
            var dying = new LinkedHashSet<PersonId>();
            own.keySet().stream().filter(id -> facts.events().diesIn(id, year)).forEach(dying::add);
            dying.addAll(made.keySet());
            dying.addAll(
                    yearGifts.ofEstates(facts.willGiftsOfThoseDyingIn(year)).keySet());
            if (dying.isEmpty()) {
                return Map.of();
            }
            var carried = carried(year, income, carriedBack);
            Money poolLeft = carried.donations().getOrDefault(year, Money.ZERO);
            var left = new LinkedHashMap<PersonId, CarryBackBook.GiftsLeft>();
            dying.forEach(id -> left.put(
                    id,
                    CarryBackBook.GiftsLeft.builder()
                            .own(carried.ownDonations()
                                    .getOrDefault(id, Map.of())
                                    .getOrDefault(year, Money.ZERO)
                                    .min(own.getOrDefault(id, Money.ZERO)))
                            .made(made.getOrDefault(id, Money.ZERO).min(poolLeft))
                            .estate(carried.estateGifts().getOrDefault(id, Money.ZERO))
                            .build()));
            return left;
        }

        @Override
        public Map<PersonId, CarriedBack> giftsTaken(
                Year year, Map<PersonId, ReturnAmounts> income, Map<PersonId, CarriedBack> carriedBack) {
            var carried = carried(year, income, carriedBack);
            var taken = new LinkedHashMap<PersonId, CarriedBack>();
            carriedBack.forEach((id, back) -> {
                if (back.gifts().isPositive() || back.estateGifts().isPositive()) {
                    taken.put(
                            id,
                            CarriedBack.NONE.toBuilder()
                                    .gifts(back.gifts()
                                            .minus(carried.ownDonations()
                                                    .getOrDefault(id, Map.of())
                                                    .getOrDefault(year.plusYears(1), Money.ZERO)))
                                    .estateGifts(back.estateGifts()
                                            .minus(carried.estateGifts().getOrDefault(id, Money.ZERO)))
                                    .build());
                }
            });
            return taken;
        }

        private CarriedForward carried(
                Year year, Map<PersonId, ReturnAmounts> income, Map<PersonId, CarriedBack> carriedBack) {
            var yearGifts = gifts.in(year);
            return carryForward.carried(
                    year,
                    household(year, income, carriedBack),
                    yearGifts.pooled(),
                    yearGifts.ownLeft(),
                    carryBack.carriedBackFrom(year),
                    YearGifts.ofYearAfter(carriedBack));
        }

        @Override
        public Map<PersonId, Money> willGifts(Year year) {
            return facts.willGiftsOfThoseDyingIn(year);
        }

        @Override
        public Money estateGiftsClaimedByDeceased(Year year, PersonId id, Money estateLeft) {
            Money finalDeducted =
                    gifts.ofEstates(year).getOrDefault(id, Money.ZERO).minus(estateLeft);
            return gifts.estateGiftsClaimedInYearBefore(id, year).plus(finalDeducted);
        }
    }

    /**
     * The returns asked for: of the year {@code inputs} is, as it stood when asked.
     *
     * @param carriedBack each person's losses of later years carried back to the year, added to what they carried in
     */
    @Builder(toBuilder = true)
    private record ReturnsAsked(
            Map<PersonId, ReturnAmounts> income, Map<PersonId, CarriedBack> carriedBack, YearInputs inputs) {

        ReturnsAsked {
            income = unmodifiableMap(new LinkedHashMap<>(income));
            carriedBack = Map.copyOf(carriedBack);
            requireNonNull(inputs);
        }
    }

    @Builder(toBuilder = true)
    private record SharedAsked(
            ReturnsAsked asked,
            PensionSplitting pensionSplitting,
            Map<PersonId, Money> rightsOrThings,
            Map<PersonId, TaxpayerIncome.SelfEmployedCpp> selfEmployedCpp,
            Map<PersonId, List<IncomeProjector.EmployeeT4>> t4s,
            Map<PersonId, java.time.YearMonth> cppElectedToStop,
            Map<PersonId, java.time.YearMonth> cppRetirementPensionFirstPayment) {

        SharedAsked {
            requireNonNull(asked);
            requireNonNull(pensionSplitting);
            rightsOrThings = Map.copyOf(rightsOrThings);
            selfEmployedCpp = Map.copyOf(selfEmployedCpp);
            t4s = Map.copyOf(t4s);
            cppElectedToStop = Map.copyOf(cppElectedToStop);
            cppRetirementPensionFirstPayment = Map.copyOf(cppRetirementPensionFirstPayment);
        }
    }

    @Builder(toBuilder = true)
    private record SharedMedicalAsked(
            SharedAsked asked, @Nullable PersonId preferredPayer) {

        SharedMedicalAsked {
            requireNonNull(asked);
        }
    }

    Snapshot snapshot() {
        return new Snapshot(
                new HashMap<>(splitIncome),
                new HashMap<>(medicalByPatient),
                new HashSet<>(committedMedical),
                lastMedicalPayer,
                new HashMap<>(childCarePayments),
                new HashMap<>(advancesPaid),
                new HashMap<>(splitPensionsFiled),
                new LinkedHashMap<>(fhsaToEstate),
                List.copyOf(warnings),
                gifts.snapshot(),
                separations.snapshot(),
                dependants.snapshot(),
                carryForward.snapshot(),
                carryBack.snapshot());
    }

    void restore(Snapshot snapshot) {
        splitIncome.clear();
        splitIncome.putAll(snapshot.splitIncome);
        medicalByPatient.clear();
        medicalByPatient.putAll(snapshot.medicalByPatient);
        committedMedical.clear();
        committedMedical.addAll(snapshot.committedMedical);
        lastMedicalPayer = snapshot.lastMedicalPayer;
        childCarePayments.clear();
        childCarePayments.putAll(snapshot.childCarePayments);
        advancesPaid.clear();
        advancesPaid.putAll(snapshot.advancesPaid);
        splitPensionsFiled.clear();
        splitPensionsFiled.putAll(snapshot.splitPensionsFiled);
        fhsaToEstate.clear();
        fhsaToEstate.putAll(snapshot.fhsaToEstate);
        warnings.clear();
        warnings.addAll(snapshot.warnings);
        gifts.restore(snapshot.gifts);
        separations.restore(snapshot.separations);
        dependants.restore(snapshot.dependants);
        carryForward.restore(snapshot.carryForward);
        carryBack.restore(snapshot.carryBack);
    }

    @RequiredArgsConstructor
    static final class Snapshot {
        private final Map<Year, Map<PersonId, SplitDividends>> splitIncome;
        private final Map<Year, Map<PersonId, List<PersonalTaxRequest.MedicalExpense>>> medicalByPatient;
        private final Set<Year> committedMedical;
        private final @Nullable PersonId lastMedicalPayer;
        private final Map<Year, Map<PersonId, List<PersonalTaxRequest.ChildCarePayment>>> childCarePayments;
        private final Map<Year, Map<PersonId, WorkersBenefitAdvancesPaid>> advancesPaid;
        private final Map<Year, Map<PersonId, SplitPensionFiled>> splitPensionsFiled;
        private final Map<PersonId, Money> fhsaToEstate;
        private final List<Warning> warnings;
        private final HouseholdGifts.Snapshot gifts;
        private final SeparationIncomes.Snapshot separations;
        private final DependantReturns.Snapshot dependants;
        private final CarryForwardBooks.Snapshot carryForward;
        private final CarryBackBook.Snapshot carryBack;
    }
}
