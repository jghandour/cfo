package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Comparator.comparingInt;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.Election;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.OptimizingCalculator;
import com.jagsits.financial.common.Policy;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.Choice;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.Root;
import com.jagsits.financial.common.solver.Solved;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The engine every caller uses: a household's elections the incomes leave out chosen, each by its policy, then the
 * pure engine ({@link DefaultPersonalTaxEngine}) given them (docs/architecture.md). A household giving every
 * election is one pure call. Each return's own elections (the losses, the gifts, s. 126(1), the province's choice and
 * the separate return's own claim) are chosen as the return is filed, by the {@link ReturnRules} set here
 * (docs/model/personal-tax.md, How it works).
 */
final class ElectingPersonalTaxEngine implements PersonalTaxEngine {

    /** The filings {@link #nearestWithin} may take: about 6 where the tax is near linear about the level, 40 halved. */
    private static final int NEAREST_WITHIN_STEPS = 64;

    static final Election<FilingYear> RIGHTS_OR_THINGS = FilingYear.RIGHTS_OR_THINGS;

    static final Election<FilingYear> PENSION_SPLIT = FilingYear.PENSION_SPLIT;

    static final Election<FilingYear> FINAL_RETURN_CLAIMS = FilingYear.FINAL_RETURN_CLAIMS;

    /**
     * s. 20(12): each return's deduction of foreign non-business-income tax, line 23200's part; given where every
     * return paying such tax gives it. Left out, the choosing copy of the pure engine chooses it as each filing is
     * filed, within the household's claims ({@link #RULES}).
     */
    static final Election<FilingYear> FOREIGN_TAX_DEDUCTION = new Election<>() {
        @Override
        public String formLine() {
            return "ITA s. 20(12)";
        }

        @Override
        public boolean given(FilingYear year) {
            return year.incomes().values().stream()
                    .allMatch(i -> i.elections().foreignTaxDeduction() != null
                            || !i.lines().foreignNonBusinessTaxPaid().isPositive());
        }
    };

    /**
     * Who claims what among the household's returns (the spouse amount, the gifts, each dependant's amounts, the
     * amount for an eligible dependant and its s. 118(4)(b) agreement), as the incomes' and dependants' given claims
     * leave it: the pure engine files the one way they leave and refuses more; the choosing copy chooses among them
     * as each filing is filed ({@link #RULES}).
     */
    static final String HOUSEHOLD_CLAIMS = "ITA ss. 118 to 118.8";

    /** The losses of other years and the minimum tax carryover each return claims (s. 111(1), s. 120.2(1)). */
    static final Election<FilingYear> LOSSES_CLAIMED = returnRule(ReturnRules.LOSSES, (_, i) -> givesLosses(i));

    /** The gifts each return claims (s. 118.1(3)). */
    static final Election<FilingYear> GIFTS_CLAIMED =
            returnRule(ReturnRules.GIFTS, ElectingPersonalTaxEngine::givesGifts);

    /** The foreign tax credit each return claims (s. 126(1)(a)). */
    static final Election<FilingYear> FOREIGN_TAX_CREDIT =
            returnRule(ReturnRules.FOREIGN_TAX_CREDIT, (_, i) -> givesForeignTaxCredit(i));

    /**
     * Each return's own spouse or eligible dependant claim in a province whose law leaves it to the person; given
     * where each return, and its separate return of rights or things, gives it.
     */
    static final Election<FilingYear> PROVINCIAL_CHOICE =
            returnRule(ReturnRules.PROVINCIAL_CHOICE, (_, i) -> givesProvincialChoice(i));

    /** A separate return of rights or things' own spouse amount or amount for an eligible dependant (s. 70(2)(c)). */
    static final Election<FilingYear> SEPARATE_RETURN_CLAIMS =
            returnRule(ReturnRules.SEPARATE_RETURN_CLAIMS, (_, i) -> givesSeparateReturnClaims(i));

    /**
     * Each return's own elections, chosen by its {@link ReturnRules} as it's filed: each return leaving one out is
     * given the default rules, once a call.
     */
    static final List<Election<FilingYear>> RETURN_RULES =
            List.of(LOSSES_CLAIMED, GIFTS_CLAIMED, FOREIGN_TAX_CREDIT, PROVINCIAL_CHOICE, SEPARATE_RETURN_CLAIMS);

    /**
     * The household's elections chosen around each filing, innermost first. The household's claims and the s. 20(12)
     * deductions are chosen within each filing, as each return's rules are ({@link #RULES}).
     */
    static final List<Election<FilingYear>> ELECTIONS = FilingYear.ELECTIONS;

    /**
     * {@link PersonalTaxPolicy.HouseholdClaims#LEAST_TAX} for each filing whose given claims leave more than one way,
     * and {@link PersonalTaxPolicy.ForeignTaxDeduction#CREDIT_FIRST} for each return leaving its s. 20(12) deduction
     * out, chosen again for a return worked apart from its filing.
     */
    static final Choosing RULES = new Choosing() {
        @Override
        public HouseholdClaims.Claimed claims(
                HouseholdClaims claims,
                YearReturns returns,
                Map<PersonId, TaxpayerIncome> incomes,
                boolean couple,
                FilingYear year,
                HouseholdClaims.SeparateReturns separate) {
            return claims.leastTax(returns, incomes, couple, year.donations(), year.dependants(), separate);
        }

        @Override
        public PersonalTax tax(T1Return t1, Year year, TaxpayerIncome income, Money extra, InflationIndex inflation) {
            return t1.creditFirst(year, income, extra, inflation);
        }

        @Override
        public TaxpayerIncome apart(TaxpayerIncome income, PersonalTax filed) {
            return income;
        }
    };

    private final DefaultPersonalTaxEngine pure;

    /** The pure engine's filing with this engine's rules where a year leaves an election out. */
    private final DefaultPersonalTaxEngine chooser;

    private final PensionSplitSearch splitSearch;

    private final ElectingT3Return electingT3;

    ElectingPersonalTaxEngine(DefaultPersonalTaxEngine pure, PensionSplitSearch splitSearch) {
        this.pure = pure;
        chooser = pure.choosing(RULES);
        this.splitSearch = splitSearch;
        electingT3 = new ElectingT3Return(pure.t3Return(), pure.federalTables());
    }

    @Override
    public Household householdReturns(HouseholdYear year) {
        return householdReturns(FilingYear.of(year), null).household();
    }

    /**
     * The pension split's step inside s. 70(2)'s, as its rule reads the incomes the election places; its objective is
     * the couple's tax before the claims, so the s. 118.93 claims inside it are chosen for each split, not it
     * for them. The household's claims are chosen for each s. 118.93 way, and s. 20(12) for each option of the claims
     * within their rule (docs/model/personal-tax.md, How it works).
     */
    @Override
    public DefaultPersonalTaxEngine.FiledYear householdReturns(FilingYear year, @Nullable FilingYear withoutChildCare) {
        var childCare = year.childCare();
        if (childCare == null || !childCare.hasPayments()) {
            return returns(year.withChildCare(null));
        }
        boolean supporting = year.incomes().size() == 2 && childCare.supportingPersons();
        Map<PersonId, Money> withoutIt = Map.of();
        if (supporting) {
            withoutIt = ChildCareDeductions.incomes(
                    returns((withoutChildCare == null ? year : withoutChildCare).withChildCare(null))
                            .household()
                            .taxes());
        }
        var withDeductions = pure.withChildCare(
                year.year(), year.incomes(), childCare, year.dependants(), withoutIt, year.inflation());
        return returns(year.withIncomes(withDeductions.incomes())
                .withDependants(withDeductions.dependants())
                .withChildCare(null));
    }

    private DefaultPersonalTaxEngine.FiledYear returns(FilingYear given) {
        var year = withReturnRules(given);
        if (ELECTIONS.stream().allMatch(e -> e.given(year))) {
            return chooser.filed(Elected.of(year, ELECTIONS));
        }
        var run = new Run(chooser.returns(year.year(), year.inflation()));
        var optimized = new OptimizingCalculator<FilingYear, Household>(
                        run::returns,
                        List.of(
                                OptimizingCalculator.Step.of(FINAL_RETURN_CLAIMS, run.finalReturnClaimsLeastTax()),
                                OptimizingCalculator.Step.of(PENSION_SPLIT, run.pensionSplit(year.pensionSplitting())),
                                OptimizingCalculator.Step.of(RIGHTS_OR_THINGS, run.rightsOrThingsLeastTax())))
                .calculate(year);
        return run.filed(optimized.request().request());
    }

    /**
     * An election of each return's own, given where every return gives it or has its rules ({@code gives}, on the
     * household's gifts and the return).
     */
    private static Election<FilingYear> returnRule(String formLine, BiPredicate<Money, TaxpayerIncome> gives) {
        return new Election<>() {
            @Override
            public String formLine() {
                return formLine;
            }

            @Override
            public boolean given(FilingYear year) {
                return year.incomes().values().stream()
                        .allMatch(i -> i.rules() != null || gives.test(year.donations(), i));
            }
        };
    }

    /** The year with each return leaving one of its own elections out given the default rules. */
    private static FilingYear withReturnRules(FilingYear year) {
        if (RETURN_RULES.stream().allMatch(e -> e.given(year))) {
            return year;
        }
        var incomes = new LinkedHashMap<PersonId, TaxpayerIncome>();
        year.incomes().forEach((id, income) -> incomes.put(id, withReturnRules(year.donations(), income)));
        return year.withIncomes(incomes);
    }

    private static TaxpayerIncome withReturnRules(Money donations, TaxpayerIncome income) {
        return income.rules() != null || givesEach(donations, income)
                ? income
                : income.toBuilder().rules(ReturnRules.DEFAULT).build();
    }

    static boolean givesEach(Money donations, TaxpayerIncome i) {
        return FilingYear.givesEach(donations, i);
    }

    private static boolean givesLosses(TaxpayerIncome i) {
        return FilingYear.givesLosses(i);
    }

    private static boolean givesGifts(Money donations, TaxpayerIncome i) {
        return FilingYear.givesGifts(donations, i);
    }

    static boolean givesSeparateReturnGifts(Money donations, TaxpayerIncome i) {
        return FilingYear.givesSeparateReturnGifts(donations, i);
    }

    private static boolean givesForeignTaxCredit(TaxpayerIncome i) {
        return FilingYear.givesForeignTaxCredit(i);
    }

    private static boolean givesProvincialChoice(TaxpayerIncome i) {
        return FilingYear.givesProvincialChoice(i);
    }

    private static boolean givesSeparateReturnClaims(TaxpayerIncome i) {
        return FilingYear.givesSeparateReturnClaims(i);
    }

    static String policyName(PensionSplitting pensionSplitting) {
        return switch (pensionSplitting) {
            case PensionSplitting.NotElected _ -> "NOT_ELECTED";
            case PensionSplitting.LeastTax _ -> "LEAST_TAX";
            case PensionSplitting.ShareOfTheMaximum _ -> "SHARE_OF_THE_MAXIMUM";
        };
    }

    @Override
    public PersonalTax tax(Year year, TaxpayerIncome income, InflationIndex inflation) {
        return chooser.tax(year, withReturnRules(income.claims().donations(), income), inflation);
    }

    @Override
    public GraduatedRateEstateTax graduatedRateEstate(Year year, EstateIncome income, InflationIndex inflation) {
        return electingT3.tax(year, income, inflation);
    }

    @Override
    public GraduatedRateEstateTax graduatedRateEstate(
            Year year, Elected<EstateIncome> income, InflationIndex inflation) {
        return chooser.graduatedRateEstate(year, income, inflation);
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return chooser.tablesUsed(year);
    }

    @Override
    public ProvincialTrustSolverBounds trustSolverBounds(Province province) {
        return chooser.trustSolverBounds(province);
    }

    @Override
    public Map<PersonId, Money> maximumSplitPensionAmounts(
            Year year, Map<PersonId, TaxpayerIncome> incomes, InflationIndex inflation) {
        return chooser.maximumSplitPensionAmounts(year, incomes, inflation);
    }

    @Override
    public boolean choosesElections() {
        return true;
    }

    @Override
    public Map<PersonId, PersonalTax> withMarginalRates(Year year, Household household, InflationIndex inflation) {
        return chooser.withMarginalRates(year, household, inflation);
    }

    @Override
    public InstalmentReminder instalmentReminder(
            Year year, PersonalTax tax, Money incomeTaxDeducted, Money netTaxOwingLastYear, LocalDate dateOfDeath) {
        return chooser.instalmentReminder(year, tax, incomeTaxDeducted, netTaxOwingLastYear, dateOfDeath);
    }

    @Override
    public InstalmentReminder instalmentReminder(Year year, InstalmentReminder.Facts facts) {
        return chooser.instalmentReminder(year, facts);
    }

    @Override
    public CarriedForward carriedIn(
            Year year,
            Map<Year, Money> donations,
            Map<PersonId, Map<Year, Money>> ownDonations,
            Map<PersonId, Map<Year, Money>> minimumTax) {
        return chooser.carriedIn(year, donations, ownDonations, minimumTax);
    }

    @Override
    public CarriedForward carriedForward(Year year, CarryForwardInputs inputs, Household household) {
        return chooser.carriedForward(year, inputs, household);
    }

    /** Every set of those owing who may elect, none first, then one, then both. */
    private static List<Set<PersonId>> electionsByCount(List<PersonId> owing) {
        var sets = new ArrayList<Set<PersonId>>();
        for (int mask = 0; mask < 1 << owing.size(); mask++) {
            var set = new HashSet<PersonId>();
            for (int i = 0; i < owing.size(); i++) {
                if ((mask & (1 << i)) != 0) {
                    set.add(owing.get(i));
                }
            }
            sets.add(set);
        }
        sets.sort(comparingInt(Set::size));
        return sets;
    }

    /**
     * One household's choices, each request filed or chosen once: the policies' requests are kept by identity, so the
     * one chosen isn't filed again, nor the split chosen again for it.
     */
    private final class Run {

        private final YearReturns returns;
        private final IdentityHashMap<FilingYear, DefaultPersonalTaxEngine.FiledYear> filed = new IdentityHashMap<>();
        private final IdentityHashMap<FilingYear, FilingYear> splitChosen = new IdentityHashMap<>();
        private final IdentityHashMap<FilingYear, FilingYear> claimsChosen = new IdentityHashMap<>();
        private final IdentityHashMap<FilingYear, RightsOrThingsReturns.Unclaimed> unclaimed = new IdentityHashMap<>();

        Run(YearReturns returns) {
            this.returns = returns;
        }

        Household returns(Elected<FilingYear> elected) {
            return filed(elected.request()).household();
        }

        /**
         * The year's filings, its claims and s. 20(12) deductions chosen within each ({@link #RULES}), filed once: the
         * year without the final return's claim of what it shares (s. 118.93) as already filed for its candidates.
         */
        DefaultPersonalTaxEngine.FiledYear filed(FilingYear year) {
            return filed.computeIfAbsent(year, y -> chooser.filings(y, unclaimed.get(y), returns));
        }

        /**
         * {@link PersonalTaxPolicy.FinalReturnClaims#LEAST_TAX}: of the final return's candidate ways of claiming what
         * it shares ({@link DefaultPersonalTaxEngine#finalReturnClaimOptions}, jointly weighing the options of the
         * spouse amount, the dependants' claimants, s. 118.93's split and the separate returns), the exact least
         * household tax less the payments the returns deem ({@link Choice#best}, keeping the earlier option on a tie),
         * of those within what s. 118.93 lets the returns claim as they file them: one past it, its candidate worked on
         * figures its filing reads otherwise (a claim of the year's own loss left open, as a refused one is read), is no
         * lawful split and refuses nothing of the request's. The year filed without the claims is filed once for all
         * candidates.
         */
        Policy<FilingYear, Household> finalReturnClaimsLeastTax() {
            return Policy.Rule.of(
                    PersonalTaxPolicy.FinalReturnClaims.LEAST_TAX.name(),
                    (year, evaluate) -> claimsChosen.computeIfAbsent(year, y -> {
                        var unclaimedYear = chooser.unclaimed(y, returns);
                        var options = chooser.finalReturnClaimOptions(y, unclaimedYear);
                        options.forEach(option -> unclaimed.put(option, unclaimedYear));
                        if (options.size() == 1) {
                            return options.getFirst();
                        }
                        // A way past what s. 118.93 lets the returns claim as they file it is no lawful split: its
                        // refusal is the way's, never the request's, which gives no claims.
                        var lawful = new ArrayList<Integer>();
                        var taxes = new HashMap<Integer, Money>();
                        FinalReturnClaimsPastEntitlement refused = null;
                        for (int i = 0; i < options.size(); i++) {
                            try {
                                taxes.put(i, householdTaxLessDeemed(evaluate.apply(options.get(i))));
                                lawful.add(i);
                            } catch (FinalReturnClaimsPastEntitlement past) {
                                refused = refused == null ? past : refused;
                            }
                        }
                        if (lawful.isEmpty()) {
                            throw requireNonNull(refused);
                        }
                        int best = Choice.best(lawful, i -> getRequired(taxes, i), Integer::compare)
                                .value();
                        return options.get(best);
                    }));
        }

        /**
         * The couple's pension split by the household's {@link PensionSplitting}, on the incomes as the returns file
         * them ({@link #choosePensionSplit}): each one's amount set, the other's nil.
         */
        Policy<FilingYear, Household> pensionSplit(PensionSplitting pensionSplitting) {
            return Policy.Rule.of(
                    policyName(pensionSplitting),
                    (year, _) -> splitChosen.computeIfAbsent(year, y -> {
                        var split = choosePensionSplit(y, returns);
                        return y.withPensionSplit(split.amounts(), split.search());
                    }));
        }

        /**
         * {@link PersonalTaxPolicy.RightsOrThingsReturn#LEAST_TAX}: of every combination of the deceased's elections,
         * fewer first, the one leaving the household the exact least tax less the payments the returns deem ({@link
         * Choice#best});
         * one given stands in every combination tried.
         */
        Policy<FilingYear, Household> rightsOrThingsLeastTax() {
            return Policy.Rule.of(PersonalTaxPolicy.RightsOrThingsReturn.LEAST_TAX.name(), (year, evaluate) -> {
                var owing = year.owingRightsOrThings();
                var candidates = new ArrayList<FilingYear>();
                for (var elected : electionsByCount(owing)) {
                    if (owing.stream()
                            .anyMatch(id -> !allowed(getRequired(year.incomes(), id), elected.contains(id)))) {
                        continue;
                    }
                    candidates.add(year.withRightsOrThingsElected(elected));
                }
                if (candidates.size() == 1) {
                    return candidates.getFirst();
                }
                int best = Choice.best(
                                IntStream.range(0, candidates.size()).boxed().toList(),
                                i -> evaluate.apply(candidates.get(i)).taxes().values().stream()
                                        .map(t -> t.everyReturnsTax()
                                                .minus(t.paymentsDeemed().total()))
                                        .collect(Money.summing()),
                                Integer::compare)
                        .value();
                return candidates.get(best);
            });
        }

        private static boolean allowed(TaxpayerIncome income, boolean elected) {
            var given = income.separateReturns().elected();
            return given == null || given == elected;
        }
    }

    /**
     * Each one's split-pension amount as pensioner (T1032 line 22) chosen by {@code pensionSplitting}: least couple tax
     * before ungiven gifts less the payments the returns deem across the household's ways of claiming (ties keeping no
     * split, then the first spouse), then the nearest last year's within
     * {@link PensionSplitting.LeastTax#NEAR_THE_LEAST}. Where {@link HouseholdClaims#searchedBeforeClaims} holds for a
     * direction, that direction runs on the returns before the claims at no extra cost.
     */
    private DefaultPersonalTaxEngine.PensionSplit choosePensionSplit(FilingYear filingYear, YearReturns returns) {
        Year year = filingYear.year();
        var incomes = chooser.splitIncomes(filingYear);
        var pensionSplitting = filingYear.pensionSplitting();
        var dependants = filingYear.dependants();
        var inflation = filingYear.inflation();
        var ids = List.copyOf(incomes.keySet());
        PersonId from = null;
        Money split = Money.ZERO;
        var search = Convergence.NONE;
        if (ids.size() == 2) {
            switch (pensionSplitting) {
                case PensionSplitting.NotElected _ -> {}
                case PensionSplitting.LeastTax _ -> {
                    var federal = pure.federalTables().forYear(year, inflation);
                    if (ids.stream().noneMatch(id -> T1032.maySplit(federal, getRequired(incomes, id)))) {
                        break;
                    }
                    boolean hasSeparateReturn =
                            !filingYear.owingRightsOrThings().isEmpty()
                                    && !RightsOrThingsReturns.separatelyElected(
                                                    filingYear,
                                                    DefaultPersonalTaxEngine.fromSlips(filingYear.incomes()))
                                            .isEmpty();
                    var beforeGiftsYear = hasSeparateReturn ? stripUngivenGifts(filingYear) : null;
                    var objectives = new HashMap<PersonId, UnaryOperator<Money>>();
                    var splits = new ArrayList<CoupleSplit>();
                    Money none = null;
                    Money bestSoFar = null;
                    // Search last year's giver first so the opposite direction (which cannot beat 0 on distance to
                    // last year's split) can be pruned with bestSoFar as an initial ceiling.
                    int firstIdx = getRequired(incomes, ids.get(1))
                                    .pension()
                                    .splitDeductionLastYear()
                                    .isPositive()
                            ? 1
                            : 0;
                    for (int k = 0; k < 2; k++) {
                        int i = (firstIdx + k) & 1;
                        var giverId = ids.get(i);
                        var receiverId = ids.get(1 - i);
                        var giver = getRequired(incomes, giverId);
                        var receiver = getRequired(incomes, receiverId);
                        if (!T1032.maySplit(federal, giver)) {
                            continue;
                        }
                        var spouses = HouseholdClaims.Couple.builder()
                                .giverId(giverId)
                                .giver(giver)
                                .receiverId(receiverId)
                                .receiver(receiver)
                                .build();
                        var direction = bestSplit(federal, returns, beforeGiftsYear, spouses, dependants, bestSoFar);
                        objectives.put(giverId, direction.objective());
                        if (none == null) {
                            none = direction.objective().apply(Money.ZERO);
                            bestSoFar = bestSoFar == null ? none : bestSoFar.min(none);
                            splits.add(CoupleSplit.builder()
                                    .amount(Money.ZERO)
                                    .coupleTax(none)
                                    .build());
                        }
                        if (direction.split().convergence().missed().isGreaterThan(search.missed())) {
                            search = direction.split().convergence();
                        }
                        // T1032 line 11600 (and 21000), elected to the cent.
                        Money candidate = direction.split().value().min(T1032.maximumSplit(federal, giver));
                        Money total = direction.objective().apply(candidate);
                        bestSoFar = bestSoFar == null ? total : bestSoFar.min(total);
                        splits.add(CoupleSplit.builder()
                                .fromId(giverId)
                                .amount(candidate)
                                .coupleTax(total)
                                .build());
                    }
                    var searched = splits.get(Choice.best(
                                    IntStream.range(0, splits.size()).boxed().toList(),
                                    i -> splits.get(i).coupleTax(),
                                    Integer::compare)
                            .value());
                    var chosen = nearLastYear(federal, incomes, objectives, splits, searched);
                    from = chosen.fromId();
                    split = chosen.amount();
                }
                case PensionSplitting.ShareOfTheMaximum fixed -> {
                    var federal = pure.federalTables().forYear(year, inflation);
                    if (ids.contains(fixed.getPensionerId())
                            && T1032.maySplit(federal, getRequired(incomes, fixed.getPensionerId()))) {
                        from = fixed.getPensionerId();
                        split = T1032.maximumSplit(federal, getRequired(incomes, fixed.getPensionerId()))
                                .times(fixed.getShare())
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                    }
                }
            }
        }
        var amounts = new LinkedHashMap<PersonId, Money>();
        for (var id : ids) {
            amounts.put(id, id.equals(from) ? split : Money.ZERO);
        }
        return DefaultPersonalTaxEngine.PensionSplit.builder()
                .amounts(amounts)
                .search(search)
                .build();
    }

    /** A split the search weighed: its giver (none: no split), its amount, and the couple's tax with it. */
    @Builder(toBuilder = true)
    private record CoupleSplit(@Nullable PersonId fromId, Money amount, Money coupleTax) {}

    /** One direction's pension split search result and its cached objective function (for ties and nearLastYear). */
    @Builder(toBuilder = true)
    private record Direction(Solved<Money> split, UnaryOperator<Money> objective) {}

    private static CoupleSplit nearLastYear(
            TaxTables.Federal federal,
            Map<PersonId, TaxpayerIncome> incomes,
            Map<PersonId, UnaryOperator<Money>> objectives,
            List<CoupleSplit> splits,
            CoupleSplit searched) {
        var ids = List.copyOf(incomes.keySet());
        Money lastYear = getRequired(incomes, ids.get(0))
                .pension()
                .splitDeductionLastYear()
                .minus(getRequired(incomes, ids.get(1)).pension().splitDeductionLastYear());
        boolean splitLastYear = incomes.values().stream()
                .anyMatch(income -> income.pension().splitDeductionLastYear().isPositive());
        if (!splitLastYear) {
            return searched;
        }
        var weighed = new ArrayList<>(splits);
        if (lastYear.isPositive() || lastYear.isNegative()) {
            int from = lastYear.isPositive() ? 0 : 1;
            var fromId = ids.get(from);
            var giver = getRequired(incomes, fromId);
            if (T1032.maySplit(federal, giver)) {
                UnaryOperator<Money> coupleTax = getRequired(objectives, fromId);
                Money again = lastYear.abs().min(T1032.maximumSplit(federal, giver));
                var lastYears = CoupleSplit.builder()
                        .fromId(fromId)
                        .amount(again)
                        .coupleTax(coupleTax.apply(again))
                        .build();
                weighed.add(lastYears);
                Money within = least(weighed).plus(PensionSplitting.LeastTax.NEAR_THE_LEAST);
                splits.stream()
                        .filter(each -> fromId.equals(each.fromId()))
                        .findFirst()
                        .filter(_ -> lastYears.coupleTax().isGreaterThan(within))
                        .filter(least -> !least.coupleTax().isGreaterThan(within))
                        .ifPresent(least -> weighed.add(nearestWithin(lastYears, least, within, coupleTax)));
            }
        }
        return nearest(weighed, searched, lastYear, ids);
    }

    /**
     * The split between last year's ({@code past}, its tax over {@code within}) and the least's ({@code inside}, its
     * within) nearest last year's with the couple's tax within: where the tax falls to {@code within} from last
     * year's, by bracketed Illinois over whole cents ({@link Root#reaching}), the cent at or below it; the least's
     * where none is found.
     */
    private static CoupleSplit nearestWithin(
            CoupleSplit past, CoupleSplit inside, Money within, UnaryOperator<Money> coupleTax) {
        long from = past.amount().ratioTo(Money.CENT).longValueExact();
        long to = inside.amount().ratioTo(Money.CENT).longValueExact();
        var solved = Root.reaching(
                c -> coupleTax.apply(Money.CENT.times(c)).toWorking(),
                within.toWorking(),
                Math.min(from, to),
                Math.max(from, to),
                Root.Side.AT_OR_BELOW,
                NEAREST_WITHIN_STEPS);
        Money amount = Money.CENT.times(solved.value());
        Money tax = coupleTax.apply(amount);
        if (tax.isGreaterThan(within)) {
            return inside;
        }
        return inside.toBuilder().amount(amount).coupleTax(tax).build();
    }

    private static Money least(List<CoupleSplit> splits) {
        return splits.stream().map(CoupleSplit::coupleTax).min(Money::compareTo).orElseThrow();
    }

    private static CoupleSplit nearest(
            List<CoupleSplit> splits, CoupleSplit searched, Money lastYear, List<PersonId> ids) {
        Money within = least(splits).plus(PensionSplitting.LeastTax.NEAR_THE_LEAST);
        var chosen = searched;
        Money distance = signed(searched, ids).minus(lastYear).abs();
        for (var each : splits) {
            Money from = signed(each, ids).minus(lastYear).abs();
            if (!each.coupleTax().isGreaterThan(within) && from.isLessThan(distance)) {
                chosen = each;
                distance = from;
            }
        }
        return chosen;
    }

    private static Money signed(CoupleSplit split, List<PersonId> ids) {
        if (split.fromId() == null) {
            return Money.ZERO;
        }
        return split.fromId().equals(ids.get(0))
                ? split.amount()
                : split.amount().negate();
    }

    private Direction bestSplit(
            TaxTables.Federal federal,
            YearReturns returns,
            @Nullable FilingYear separateBeforeGiftsYear,
            HouseholdClaims.Couple spouses,
            List<ClaimedDependant> dependants,
            @Nullable Money initialCeiling) {
        var giverId = spouses.giverId();
        var giver = spouses.giver();
        var receiverId = spouses.receiverId();
        var receiver = spouses.receiver();
        Money max = T1032.maximumSplit(federal, giver);
        if (separateBeforeGiftsYear != null) {
            return bestSplitWithSeparateReturn(federal, returns, separateBeforeGiftsYear, spouses, max);
        }
        var claims = chooser.claims();
        var deemedPayments = new CoupleDeemedPayments(
                federal, new Schedule6.Couple(federal.getWorkersBenefit(), giverId, receiverId, dependants));
        var independent =
                claims.independentClaims(returns, spouses, max, dependants, HouseholdClaims.SeparateReturns.NONE);
        if (independent.isPresent()) {
            var ic = independent.get();
            var giverClaimed = ic.giver();
            var receiverClaimed = ic.receiver();
            var pieces = ic.hasClaims()
                    ? PensionSplitPieces.ofIndependent(returns, federal, giverClaimed, receiverClaimed, max)
                    : PensionSplitPieces.of(returns, federal, giverClaimed, receiverClaimed, max);
            var noise = ic.hasClaims()
                    ? returns.lineNoiseWithClaims(giverClaimed).plus(returns.lineNoiseWithClaims(receiverClaimed))
                    : returns.lineNoise(giverClaimed).plus(returns.lineNoise(receiverClaimed));
            var coupleCache = new HashMap<Money, PensionSplitSearch.CoupleTax>();
            boolean noDeemedPayments = !mayHaveDeemedPayments(returns, giverClaimed, receiverClaimed);
            Function<Money, PensionSplitSearch.CoupleTax> coupleTax = split -> coupleCache.computeIfAbsent(split, s -> {
                Money qualified = T1032.qualifiedSplit(federal, giverClaimed, s);
                var givers = T1032.withSplit(giverClaimed, s.negate(), qualified.negate());
                var receivers = T1032.withSplit(receiverClaimed, s, qualified);
                if (noDeemedPayments) {
                    var giverTotal = returns.taxTotal(givers);
                    var receiverTotal = returns.taxTotal(receivers);
                    return PensionSplitSearch.CoupleTax.builder()
                            .tax(giverTotal.totalTax().plus(receiverTotal.totalTax()))
                            .giverMinimumTax(giverTotal.minimumTaxApplies())
                            .receiverMinimumTax(receiverTotal.minimumTaxApplies())
                            .build();
                }
                var giverTax = returns.of(givers);
                var receiverTax = returns.of(receivers);
                Money tax = giverTax.totalTax()
                        .plus(receiverTax.totalTax())
                        .minus(deemedPayments.total(giverTax, givers, receiverTax, receivers));
                return PensionSplitSearch.CoupleTax.builder()
                        .tax(tax)
                        .giverMinimumTax(T1Return.minimumTaxApplies(giverTax))
                        .receiverMinimumTax(T1Return.minimumTaxApplies(receiverTax))
                        .build();
            });
            UnaryOperator<Money> objective = split -> coupleTax.apply(split).tax();
            var solved = splitSearch.lowest(pieces, noise, coupleTax, initialCeiling);
            return Direction.builder().split(solved).objective(objective).build();
        }
        var ways = unionOfWays(returns, federal, spouses, max, dependants);
        var contextCache = new HashMap<Money, HouseholdClaims.Context>();
        Function<Money, HouseholdClaims.Context> contextAt = s -> contextCache.computeIfAbsent(
                s,
                x -> claims.contextAt(
                        returns, splitIncomesMap(federal, giverId, giver, receiverId, receiver, x), true, dependants));
        var coupleIds = PensionSplitPieces.CoupleIds.builder()
                .giver(giverId)
                .receiver(receiverId)
                .build();
        var branches = new ArrayList<PensionSplitSearch.Branch>(ways.size());
        var wayObjectives = new ArrayList<UnaryOperator<Money>>(ways.size());
        for (var way : ways) {
            var cache = new HashMap<Money, HouseholdClaims.BeforeGifts>();
            Function<Money, HouseholdClaims.BeforeGifts> filed = split -> cache.computeIfAbsent(
                    split,
                    s -> claims.beforeGifts(returns, contextAt.apply(s), HouseholdClaims.SeparateReturns.NONE, way)
                            .orElseThrow());
            var pieces = PensionSplitPieces.ofWithClaims(returns, federal, coupleIds, max, dependants, s -> {
                var bg = filed.apply(s);
                return PensionSplitPieces.CoupleReturns.builder()
                        .giverIncome(getRequired(bg.incomes(), giverId))
                        .giver(getRequired(bg.taxes(), giverId))
                        .receiverIncome(getRequired(bg.incomes(), receiverId))
                        .receiver(getRequired(bg.taxes(), receiverId))
                        .build();
            });
            Function<Money, PensionSplitSearch.CoupleTax> coupleTax = s -> {
                var bg = filed.apply(s);
                var giverTax = getRequired(bg.taxes(), giverId);
                var receiverTax = getRequired(bg.taxes(), receiverId);
                Money tax = bg.tax()
                        .minus(deemedPayments.total(
                                giverTax,
                                getRequired(bg.incomes(), giverId),
                                receiverTax,
                                getRequired(bg.incomes(), receiverId)));
                return PensionSplitSearch.CoupleTax.builder()
                        .tax(tax)
                        .giverMinimumTax(T1Return.minimumTaxApplies(giverTax))
                        .receiverMinimumTax(T1Return.minimumTaxApplies(receiverTax))
                        .build();
            };
            branches.add(PensionSplitSearch.Branch.builder()
                    .pieces(pieces)
                    .coupleTax(coupleTax)
                    .build());
            wayObjectives.add(s -> coupleTax.apply(s).tax());
        }
        var noise = returns.lineNoiseWithClaims(giver).plus(returns.lineNoiseWithClaims(receiver));
        var solved = splitSearch.lowest(branches, noise, initialCeiling);
        UnaryOperator<Money> objective = s -> {
            Money least = null;
            for (var each : wayObjectives) {
                Money tax = each.apply(s);
                least = least == null ? tax : least.min(tax);
            }
            return least != null ? least : Money.ZERO;
        };
        return Direction.builder().split(solved).objective(objective).build();
    }

    /**
     * With a s. 70(2) separate return of rights or things elected, the s. 118.93 shared amounts (such as the combined
     * 3% medical threshold) move with the final return's split; each cent is filed through the s. 118.93 options before
     * ungiven gifts.
     */
    private Direction bestSplitWithSeparateReturn(
            TaxTables.Federal federal,
            YearReturns returns,
            FilingYear beforeGiftsYear,
            HouseholdClaims.Couple spouses,
            Money max) {
        var giverId = spouses.giverId();
        var giver = spouses.giver();
        var receiverId = spouses.receiverId();
        var receiver = spouses.receiver();
        var cache = new HashMap<Money, Household>();
        Function<Money, Household> filed = s -> cache.computeIfAbsent(
                s, x -> fileSeparateBeforeGifts(returns, beforeGiftsYear, giverId, receiverId, x));
        var coupleIds = PensionSplitPieces.CoupleIds.builder()
                .giver(giverId)
                .receiver(receiverId)
                .build();
        var pieces =
                PensionSplitPieces.ofWithClaims(returns, federal, coupleIds, max, beforeGiftsYear.dependants(), s -> {
                    var h = filed.apply(s);
                    return PensionSplitPieces.CoupleReturns.builder()
                            .giverIncome(getRequired(h.claimed(), giverId))
                            .giver(getRequired(h.taxes(), giverId))
                            .receiverIncome(getRequired(h.claimed(), receiverId))
                            .receiver(getRequired(h.taxes(), receiverId))
                            .build();
                });
        var noise = returns.lineNoiseWithClaims(giver)
                .plus(returns.lineNoiseWithClaims(receiver))
                .plus(PensionSplitSearch.RETURN_NOISE);
        UnaryOperator<Money> objective = s -> householdTaxLessDeemed(filed.apply(s));
        var solved = splitSearch.lowest(pieces, noise, s -> {
            var h = filed.apply(s);
            return PensionSplitSearch.CoupleTax.builder()
                    .tax(householdTaxLessDeemed(h))
                    .giverMinimumTax(T1Return.minimumTaxApplies(getRequired(h.taxes(), giverId)))
                    .receiverMinimumTax(T1Return.minimumTaxApplies(getRequired(h.taxes(), receiverId)))
                    .build();
        });
        return Direction.builder().split(solved).objective(objective).build();
    }

    /** Every return's tax less every payment the returns deem (docs/model/personal-tax.md, Conventions). */
    private static Money householdTaxLessDeemed(Household household) {
        Money deemed = household.taxes().values().stream()
                .map(t -> t.paymentsDeemed().total())
                .collect(Money.summing());
        return DefaultPersonalTaxEngine.householdTax(household).minus(deemed);
    }

    private static boolean mayHaveDeemedPayments(YearReturns returns, TaxpayerIncome giver, TaxpayerIncome receiver) {
        return mayHaveDeemedPayments(returns, giver) || mayHaveDeemedPayments(returns, receiver);
    }

    private static boolean mayHaveDeemedPayments(YearReturns returns, TaxpayerIncome income) {
        if (returns.provincial(income).mayHaveRefundableCredits(income)) {
            return true;
        }
        if (income.lines().employmentIncome().isPositive()
                || income.businessIncomes().isPositive()) {
            return true;
        }
        var medical = income.claims().federalMedical();
        return income.deductions().disabilitySupports().isPositive()
                || medical.selfAndChildren().isPositive()
                || medical.otherDependants().isPositive();
    }

    /**
     * A couple's payments the returns deem: the Canada workers benefit, the refundable medical expense supplement and
     * each province's refundable credits.
     */
    @RequiredArgsConstructor
    private static final class CoupleDeemedPayments {

        private final TaxTables.Federal federal;
        private final Schedule6.Couple workersBenefit;

        Money total(PersonalTax giverTax, TaxpayerIncome giver, PersonalTax receiverTax, TaxpayerIncome receiver) {
            return workersBenefit
                    .benefit(giverTax, giver, receiverTax, receiver)
                    .plus(MedicalExpenseSupplement.couple(federal, giverTax, giver, receiverTax, receiver))
                    .plus(giverTax.provincial().refundableCredits())
                    .plus(receiverTax.provincial().refundableCredits());
        }
    }

    private Household fileSeparateBeforeGifts(
            YearReturns returns, FilingYear beforeGiftsYear, PersonId giverId, PersonId receiverId, Money split) {
        var amounts = new LinkedHashMap<PersonId, Money>();
        amounts.put(giverId, split);
        amounts.put(receiverId, Money.ZERO);
        var atSplit = beforeGiftsYear.withPensionSplit(amounts, Convergence.NONE);
        var unclaimedYear = chooser.unclaimed(atSplit, returns);
        var options = chooser.finalReturnClaimOptions(atSplit, unclaimedYear);
        Household best = null;
        Money bestTax = null;
        for (var option : options) {
            Household h;
            try {
                h = chooser.filings(option, unclaimedYear, returns).household();
            } catch (FinalReturnClaimsPastEntitlement past) {
                // Past s. 118.93 as filed: no lawful split (finalReturnClaimsLeastTax).
                continue;
            }
            Money tax = householdTaxLessDeemed(h);
            if (bestTax == null || tax.isLessThan(bestTax)) {
                bestTax = tax;
                best = h;
            }
        }
        return best != null
                ? best
                : chooser.filings(atSplit, unclaimedYear, returns).household();
    }

    private static FilingYear stripUngivenGifts(FilingYear year) {
        var stripped = new LinkedHashMap<PersonId, TaxpayerIncome>();
        year.incomes()
                .forEach((id, income) -> stripped.put(
                        id,
                        income.elections().gifts().isGiven()
                                ? income
                                : income.toBuilder()
                                        .credits(income.credits().toBuilder()
                                                .ownGifts(Money.ZERO)
                                                .estateGifts(Money.ZERO)
                                                .build())
                                        .build()));
        return year.toBuilder()
                .household(year.household().toBuilder()
                        .donations(Money.ZERO)
                        .incomes(stripped)
                        .build())
                .build();
    }

    private List<HouseholdClaims.Way> unionOfWays(
            YearReturns returns,
            TaxTables.Federal federal,
            HouseholdClaims.Couple spouses,
            Money max,
            List<ClaimedDependant> dependants) {
        var claims = chooser.claims();
        var ways = new LinkedHashSet<HouseholdClaims.Way>();
        ways.addAll(claims.ways(
                returns,
                splitIncomesMap(
                        federal,
                        spouses.giverId(),
                        spouses.giver(),
                        spouses.receiverId(),
                        spouses.receiver(),
                        Money.ZERO),
                true,
                dependants,
                HouseholdClaims.SeparateReturns.NONE));
        ways.addAll(claims.ways(
                returns,
                splitIncomesMap(
                        federal, spouses.giverId(), spouses.giver(), spouses.receiverId(), spouses.receiver(), max),
                true,
                dependants,
                HouseholdClaims.SeparateReturns.NONE));
        return List.copyOf(ways);
    }

    private static Map<PersonId, TaxpayerIncome> splitIncomesMap(
            TaxTables.Federal federal,
            PersonId giverId,
            TaxpayerIncome giver,
            PersonId receiverId,
            TaxpayerIncome receiver,
            Money split) {
        Money qualified = T1032.qualifiedSplit(federal, giver, split);
        var map = new LinkedHashMap<PersonId, TaxpayerIncome>();
        map.put(giverId, T1032.withSplit(giver, split.negate(), qualified.negate()));
        map.put(receiverId, T1032.withSplit(receiver, split, qualified));
        return map;
    }

    /**
     * The couple's tax with the split, less the payments the returns deem (docs/model/personal-tax.md, Conventions).
     */
    static Money householdTotal(
            YearReturns returns,
            TaxTables.Federal federal,
            HouseholdClaims.Couple spouses,
            List<ClaimedDependant> dependants,
            Money split) {
        var giverId = spouses.giverId();
        var giver = spouses.giver();
        var receiverId = spouses.receiverId();
        var receiver = spouses.receiver();
        Money qualified = T1032.qualifiedSplit(federal, giver, split);
        var givers = T1032.withSplit(giver, split.negate(), qualified.negate());
        var receivers = T1032.withSplit(receiver, split, qualified);
        if (!mayHaveDeemedPayments(returns, giver, receiver)) {
            return returns.taxTotal(givers)
                    .totalTax()
                    .plus(returns.taxTotal(receivers).totalTax());
        }
        var giverTax = returns.of(givers);
        var receiverTax = returns.of(receivers);
        var deemedPayments = new CoupleDeemedPayments(
                federal, new Schedule6.Couple(federal.getWorkersBenefit(), giverId, receiverId, dependants));
        return giverTax.totalTax()
                .plus(receiverTax.totalTax())
                .minus(deemedPayments.total(giverTax, givers, receiverTax, receivers));
    }
}
