package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Comparator.comparingInt;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Ontario (ON428), the walk every jurisdiction takes ({@link JurisdictionTax}) with its own steps: the surtax on basic
 * tax after the minimum tax carryover (before the dividend tax credit), the additional tax for minimum tax purposes,
 * the Ontario tax reduction ({@link OntarioTaxReduction}; none with the additional tax) before the foreign tax credit
 * (T2036), the LIFT credit ({@link OntarioLiftCredit}) after it, the reduction and LIFT never below the tax on split
 * income less the disability credits; and the health premium ({@link OntarioHealthPremium}) on combined income.
 */
@RequiredArgsConstructor
final class OntarioTax implements ProvincialTax {

    /**
     * The amount s. 161(9)(a) of the Federal Act gives read for this Act's tax, less what s. 84 deems paid on it: of
     * those, the CARE credit (s. 84(1) para. 14.2) is the one modelled. The words set no floor.
     */
    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "115(3)", name = "Instalment base")
    public Money instalmentBase(PersonalTax.Provincial tax) {
        return tax.total().minus(tax.refundableCredits());
    }

    private final IndexedByYear<OntarioTaxTables> tables;

    @Override
    public Province province() {
        return Province.ON;
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tables.used(year);
    }

    @Override
    public TaxTables tables(Year year, InflationIndex inflation) {
        return tables.forYear(year, inflation);
    }

    @Override
    public Money dividendTaxCredit(
            Year year, InflationIndex inflation, Money eligibleGrossUp, Money nonEligibleGrossUp) {
        return tables.forYear(year, inflation).dividendCredit(year, eligibleGrossUp, nonEligibleGrossUp);
    }

    @Override
    public Rate splitIncomeRate(Year year, InflationIndex inflation) {
        return tables.forYear(year, inflation).getSplitIncomeRate();
    }

    @Override
    public Money bracketTop(Year year, InflationIndex inflation, int bracket) {
        return tables.forYear(year, inflation).getBrackets().get(bracket).getFrom();
    }

    @Override
    public Schedule2.ProvincialUnused unusedCredits(
            Year year, InflationIndex inflation, TaxpayerIncome income, Schedule2.SpouseFigures spouse) {
        var ontario = tables.forYear(year, inflation);
        var b = Schedule2.breakdown(
                OntarioTuitionAndTransfers.of(ontario),
                withSpouseOrDependant(ontario, income, spouse.netIncome().atLeastZero(), spouse.adjustedIncome()),
                income.separateReturns().provincialLineCaps(),
                spouse);
        OntarioSchedule2Lines lines = b.transferred().isPositive()
                ? OntarioSchedule2Lines.builder()
                        .age(b.amounts().age())
                        .pension(b.amounts().pension())
                        .disability(b.amounts().disability())
                        .totalTransferable(b.totalTransferable())
                        .spouseTaxableIncome(b.spouseTaxableIncome())
                        .spouseCreditsUsed(b.spouseCreditsUsed())
                        .spouseAdjustedTaxableIncome(b.spouseAdjustedTaxableIncome())
                        .transferred(b.transferred())
                        .build()
                : null;
        return Schedule2.ProvincialUnused.builder()
                .amount(b.transferred())
                .lines(lines)
                .build();
    }

    @Override
    public Money spouseClaim(
            Year year,
            InflationIndex inflation,
            Money claimantIncome,
            Money spouseIncome,
            @Nullable Money infirmSpouseIncome) {
        return Schedule1.spouseClaim(tables.forYear(year, inflation), claimantIncome, spouseIncome, infirmSpouseIncome);
    }

    /**
     * s. 20(2) reads only which of a couple's incomes exceeds the other's. Each return's s. 20(12) deduction moves its
     * income by at most the foreign tax paid, so where that could change the order the rule is asked at each order and
     * the return takes the one its own income as worked gives against the spouse's as filed ({@link OntarioDependants});
     * else once, at the order of the incomes before the claims.
     */
    @Override
    public TaxpayerIncome.ProvincialDependants dependants(
            Year year, PersonId id, Map<PersonId, Member> household, boolean cohabiting, List<Candidate> candidates) {
        if (!orderMayChange(household)) {
            var ranks = new LinkedHashMap<PersonId, Integer>();
            household.forEach((member, m) -> ranks.put(member, (int) household.values().stream()
                    .filter(o -> m.netIncome().isGreaterThan(o.netIncome()))
                    .count()));
            return TaxpayerIncome.ProvincialDependants.of(counted(year, id, household, ranks, cohabiting, candidates));
        }
        var spouse = household.keySet().stream()
                .filter(other -> !other.equals(id))
                .findFirst()
                .orElseThrow();
        return OntarioDependants.builder()
                .spouseIncome(getRequired(household, spouse).netIncome())
                .aboveSpouse(counted(year, id, household, Map.of(id, 1, spouse, 0), cohabiting, candidates))
                .equalToSpouse(counted(year, id, household, Map.of(id, 0, spouse, 0), cohabiting, candidates))
                .belowSpouse(counted(year, id, household, Map.of(id, 0, spouse, 1), cohabiting, candidates))
                .build();
    }

    private static boolean orderMayChange(Map<PersonId, Member> household) {
        if (household.size() != 2) {
            return false;
        }
        var members = List.copyOf(household.values());
        Money moves = members.stream().map(Member::foreignTaxPaid).collect(Money.summing());
        return moves.isPositive()
                && !members.getFirst()
                        .netIncome()
                        .minus(members.getLast().netIncome())
                        .abs()
                        .isGreaterThan(moves);
    }

    /** The candidates the rule gives {@code id}'s return, with the incomes in the order {@code ranks} gives. */
    private List<ClaimedDependant> counted(
            Year year,
            PersonId id,
            Map<PersonId, Member> household,
            Map<PersonId, Integer> ranks,
            boolean cohabiting,
            List<Candidate> candidates) {
        return candidates.stream()
                .filter(c -> claimant(year, c.dependant(), household, ranks, cohabiting, c.claiming())
                        .filter(id::equals)
                        .isPresent())
                .map(Candidate::dependant)
                .toList();
    }

    /**
     * s. 20(2) (ON428 lines 75 and 76): residing with a cohabiting spouse on December 31, the one whose income exceeds
     * the other's ({@code ranks}: greater for a greater income, the same for the same) counts a dependant of either; at
     * equal incomes, neither. Otherwise the one who claims an amount for them (s. 20(7); CRA's
     * guide: line 58160, 58185 or 58480), else one of their claimants, the higher net income's (where s. 20(6)'s
     * eligible individual isn't named). A child of B's age goes to their eligible individual ({@link
     * #eligibleIndividuals}), and to one claiming for them only where that one is among them.
     *
     * @param claiming who claims an amount for the dependant, its own amounts' claimant first
     */
    private Optional<PersonId> claimant(
            Year year,
            ClaimedDependant dependant,
            Map<PersonId, Member> household,
            Map<PersonId, Integer> ranks,
            boolean cohabiting,
            List<PersonId> claiming) {
        if (cohabiting) {
            var higher = household.keySet().stream()
                    .filter(id -> household.keySet().stream()
                            .filter(other -> !other.equals(id))
                            .allMatch(other -> getRequired(ranks, id) > getRequired(ranks, other)))
                    .findFirst();
            // Equal incomes: neither's exceeds the other's, so s. 20(2), which chooses for a couple residing together
            // which of them includes a dependant it names, lets neither include any.
            return higher;
        }
        var eligible = eligibleIndividuals(dependant, household);
        boolean inB = !dependant.spouse()
                && dependant.age()
                        <= tables.published().forYear(year).getTaxReduction().getDependantMaxAge();
        var claimingNow = inB ? claiming.stream().filter(eligible::containsKey).toList() : claiming;
        if (!claimingNow.isEmpty()) {
            return Optional.of(claimingNow.getFirst());
        }
        return eligible.keySet().stream().max(comparingInt(id -> getRequired(ranks, id)));
    }

    /**
     * Of the dependant's claimants, the one s. 20(6)(b) takes as their eligible individual: the one the request names
     * as theirs last in the year ((i) or (ii)). Not named, taken to keep the home the dependant lives in, no one outside
     * the household becoming theirs: those alive at the end of the year ((ii)); else the one who outlived the other's
     * death in the year, whose qualified dependant the child became at it, so the one who died first can't include it
     * ((i): "the dependant did not become the qualified dependant of any other eligible individual during the year");
     * else all of them, dying the same day.
     */
    private static Map<PersonId, Member> eligibleIndividuals(
            ClaimedDependant dependant, Map<PersonId, Member> household) {
        var claimants = new LinkedHashMap<PersonId, Member>();
        household.forEach((id, member) -> {
            if (dependant.claimants().contains(id)) {
                claimants.put(id, member);
            }
        });
        var named = dependant.eligibleIndividual();
        if (named != null) {
            var member = claimants.get(named);
            return member == null ? Map.of() : Map.of(named, member);
        }
        var alive = withMembers(claimants, m -> !m.diesThisYear());
        if (!alive.isEmpty()) {
            return alive;
        }
        var outlived = withMembers(claimants, Member::outlivedSpouse);
        return outlived.isEmpty() ? claimants : outlived;
    }

    private static Map<PersonId, Member> withMembers(Map<PersonId, Member> members, Predicate<Member> test) {
        var matching = new LinkedHashMap<PersonId, Member>();
        members.forEach((id, member) -> {
            if (test.test(member)) {
                matching.put(id, member);
            }
        });
        return matching;
    }

    @Override
    public boolean mayHaveRefundableCredits(TaxpayerIncome income) {
        return income.deductions().childCare().isPositive();
    }

    @Override
    public Money taxTotal(Year year, InflationIndex inflation, Basis basis) {
        var ontario = tables.forYear(year, inflation);
        var income =
                withSpouseOrDependant(ontario, basis.income(), basis.netIncome().atLeastZero(), basis.adjustedIncome());
        Money federalForeignTaxCredit = OntarioForeignTaxCredit.federalCredit(
                basis.federalForeignTaxAllowed(),
                basis.federalSpecialForeignTaxCredit(),
                basis.federalMinimumTax(),
                basis.foreignTaxPaid(),
                basis.specialCreditForeignTaxes());
        var walk = walkBasis(basis, income, federalForeignTaxCredit);
        var rules = Rules.builder().ontario(ontario).basis(basis).build();
        var credits = JurisdictionTax.credits(OntarioTuitionAndTransfers.of(ontario), walk, rules);
        var tax = JurisdictionTax.tax(credits, walk, rules);
        Money healthPremium = OntarioHealthPremium.premium(
                        ontario, OntarioHealthPremium.combinedIncome(basis).toWorking())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        return tax.tax().plus(healthPremium);
    }

    private static JurisdictionTax.Basis walkBasis(Basis basis, TaxpayerIncome income, Money federalForeignTaxCredit) {
        Money regularDividendTaxCredit =
                basis.dividendTaxCredit().minus(basis.splitDividendTaxCredit()).atLeastZero();
        Money netSplitIncomeTax =
                basis.splitIncomeTax().minus(basis.splitDividendTaxCredit()).atLeastZero();
        var taxpayers = income.claims().taxpayersFigures();
        return JurisdictionTax.Basis.builder()
                .income(income)
                .taxableIncome(basis.taxableIncome())
                .netIncome(basis.netIncome())
                .adjustedIncome(basis.adjustedIncome())
                .transferFromSpouse(income.claims().transferFromSpouseProvincial())
                .medical(income.claims().provincialMedical())
                .lineCaps(income.separateReturns().provincialLineCaps())
                .dividendTaxCredit(regularDividendTaxCredit)
                .splitIncomeTax(netSplitIncomeTax)
                .splitOtherwisePayable(basis.splitDividendTaxCredit())
                // TA 2007 s. 21(2): A is C, the tax paid, less D, what s. 126(1) allows whatever line 40500 claims, or
                // under minimum tax s. 21(3)'s (never below nil when C / I > 1 pushes D past C).
                .foreignTaxLeft(
                        basis.foreignTaxPaid().minus(federalForeignTaxCredit).atLeastZero())
                .foreignShare(foreignShare(basis))
                .tuitionRoom(taxpayers == null ? null : taxpayers.provincialTuitionRoom())
                .build();
    }

    @Override
    // Its CARE credit reads the basis's income before child care as s. 103.0.2(1)'s adjusted income.
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "103.0.2(1) \"adjusted income\"", name = "Adjusted income")
    public PersonalTax.Provincial tax(Year year, InflationIndex inflation, Basis basis) {
        var ontario = tables.forYear(year, inflation);
        var income =
                withSpouseOrDependant(ontario, basis.income(), basis.netIncome().atLeastZero(), basis.adjustedIncome());
        Money federalForeignTaxCredit = OntarioForeignTaxCredit.federalCredit(
                basis.federalForeignTaxAllowed(),
                basis.federalSpecialForeignTaxCredit(),
                basis.federalMinimumTax(),
                basis.foreignTaxPaid(),
                basis.specialCreditForeignTaxes());
        var taxpayers = income.claims().taxpayersFigures();
        var walk = walkBasis(basis, income, federalForeignTaxCredit);
        var rules = Rules.builder().ontario(ontario).basis(basis).build();
        var tuitionRules = OntarioTuitionAndTransfers.of(ontario);
        var credits = JurisdictionTax.credits(tuitionRules, walk, rules);
        var tax = JurisdictionTax.tax(credits, walk, rules);
        OntarioSchedule11Lines onS11 = null;
        if (income.tuition().provincialCarriedForward().isPositive()) {
            Money incomeLimit = tuitionRules.firstFigure(basis.taxableIncome());
            Money before = credits.credits().sum(CreditAmounts.BEFORE_TUITION);
            Money room = taxpayers != null && taxpayers.provincialTuitionRoom() != null
                    ? taxpayers.provincialTuitionRoom()
                    : incomeLimit.minus(before).atLeastZero();
            Money claimed = credits.credits().tuition();
            onS11 = OntarioSchedule11Lines.builder()
                    .unusedCarriedIn(income.tuition().provincialCarriedForward())
                    .incomeLimit(incomeLimit)
                    .creditsBeforeTuition(before)
                    .room(room)
                    .claimed(claimed)
                    .unusedCarriedForward(income.tuition()
                            .provincialCarriedForward()
                            .minus(claimed)
                            .atLeastZero())
                    .build();
        }
        T2036Lines t2036 = basis.foreignTaxPaid().isPositive()
                ? T2036Lines.builder()
                        .nonBusinessForeignTaxPaid(basis.foreignTaxPaid())
                        .federalForeignTaxCredit(federalForeignTaxCredit)
                        .remainingForeignTax(basis.foreignTaxPaid()
                                .minus(federalForeignTaxCredit)
                                .atLeastZero())
                        .provincialTaxLimit(tax.foreignTaxLimit())
                        .provincialForeignTaxCredit(tax.foreignTaxCredit())
                        .build()
                : null;
        OntarioSchedule2Lines onS2 = basis.provincialSchedule2() instanceof OntarioSchedule2Lines s2 ? s2 : null;
        return OntarioTaxAmounts.builder()
                .taxOnTaxableIncome(credits.taxOnTaxableIncome())
                .credits(OntarioTaxAmounts.Credits.builder()
                        .amounts(credits.credits())
                        .build())
                .tuitionCarriedIn(income.tuition().provincialCarriedForward())
                .onS2(onS2)
                .onS11(onS11)
                .t2036(t2036)
                .creditsAtRate(credits.creditsAtRate())
                .donationCredit(credits.donationCredit())
                .splitIncomeTax(basis.splitIncomeTax())
                .dividendTaxCredit(basis.dividendTaxCredit())
                .carryoverRoom(tax.carryoverRoom())
                .minimumTaxCredit(tax.carryover())
                .surtax(tax.surtax())
                .atTopSurtaxTier(OntarioSurtax.atTopTier(
                        ontario, credits.regular().atLeastZero().minus(tax.carryover())))
                .minimumTax(tax.additionalTax())
                .taxReduction(tax.reduction())
                .foreignTaxCredit(tax.foreignTaxCredit())
                .liftCredit(tax.creditAfterForeignTaxCredit())
                .tax(tax.tax())
                .healthPremium(OntarioHealthPremium.premium(
                                ontario,
                                OntarioHealthPremium.combinedIncome(basis).toWorking())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .spouseOrDependantChosen(basis.income().claims().provincialChoiceOpen() ? income.claims() : null)
                .careCredit(OntarioCareCredit.credit(
                        ontario.getCare(),
                        income.deductions().childCare(),
                        basis.incomeBeforeChildCare(),
                        income.claims().partnerIncomeBeforeChildCare()))
                .build();
    }

    /**
     * Ontario's lines again where its tax reduction doubles them (Taxation Act, 2007 s. 20(1), (3): the reduction is
     * twice its amounts less the tax), and the half-cents of LIFT (s. 21.1) and the minimum tax carryover credit (s.
     * 15): with every return's $0.0729, $0.10 a return, the worked figures rounded up to the cent.
     */
    private static final WorkingMoney LINE_NOISE = WorkingMoney.of(new BigDecimal("0.0271"));

    /**
     * What Ontario's claims add to a return's line noise when the split is searched after the claims: the 3% medical
     * threshold (s. 9(20)), Schedule 2 and spouse's age/OAS rounding doubled by the tax reduction (s. 9(17), s. 20),
     * LIFT's partner OAS rounding (s. 21.1), and the additional tax/carryover credit reading federal top-up rounding
     * (ss. 15, 19.2).
     */
    private static final WorkingMoney CLAIM_LINE_NOISE = WorkingMoney.of(new BigDecimal("0.005"));

    @Override
    public WorkingMoney lineNoise() {
        return LINE_NOISE;
    }

    /**
     * Ontario's ON428 rounding noise and gift-rate bounds for solver searches (each noise bound rounded up to the
     * cent):
     *
     * <ul>
     *   <li>{@code finalReturn}: before tax reduction, chart tax (2 at 1.56 surtax), credits at rate (1.56), age
     *       reduction and medical threshold at 5.05% × 1.56 (0.08 each), minimum tax carryover (1.56), surtax two tiers
     *       (2) = 8.40, doubled by Ontario tax reduction (s. 20) = 16.80, plus tax reduction written (1), health
     *       premium (1), LIFT reduction and credit (2) = 20.80 half-cents ($0.1040 → $0.11).
     *   <li>{@code spouse}: credits at rate (1.56), Schedule 2 chart tax (2 at 1.56) and amount (0.08 at 1.56), surtax
     *       two tiers (2), tax reduction and LIFT (2), additional tax on minimum tax (1.56) = 10.37 half-cents
     *       ($0.05185 → $0.06).
     *   <li>{@code minimumTaxCarryover}: Ontario s. 15 share before surtax (1.56 half-cents, $0.0078 → $0.01).
     *   <li>{@code precedingYear}: {@code finalReturn} (20.80) plus s. 19.2 additional tax (1.56) = 22.36 half-cents
     *       ($0.1118 → $0.12).
     *   <li>{@code rightsOrThings}: credits at rate (1.56), surtax two tiers (2), tax reduction (1) = 4.56 half-cents
     *       ($0.0228 → $0.03).
     *   <li>{@code tuition}: ON(S11) chart tax (2) and amount (0.08) at 1.56 surtax = 3.25 half-cents ($0.01625 →
     *       $0.02).
     *   <li>{@code gifts}: ON428 donation credit two tiers at 1.56 surtax = 3.12 half-cents ($0.0156 → $0.02).
     *   <li>{@code maxGiftCreditRate}: 23% strict upper bound on Ontario tax reduction per dollar of additional gift
     *       claim past federal tax (top gift rate 11.16% × 1.56 surtax = 17.41%, or 22.32% under tax reduction).
     * </ul>
     */
    private static final PersonalTaxCalculator.ProvincialSolverBounds SOLVER_BOUNDS =
            PersonalTaxCalculator.ProvincialSolverBounds.builder()
                    .finalReturn(Money.of("0.11"))
                    .spouse(Money.of("0.06"))
                    .minimumTaxCarryover(Money.of("0.01"))
                    .precedingYear(Money.of("0.12"))
                    .rightsOrThings(Money.of("0.03"))
                    .tuition(Money.of("0.02"))
                    .gifts(Money.of("0.02"))
                    .maxGiftCreditRate(Rate.of("0.23"))
                    .build();

    @Override
    public WorkingMoney claimLineNoise() {
        return CLAIM_LINE_NOISE;
    }

    @Override
    public PersonalTaxCalculator.ProvincialSolverBounds solverBounds() {
        return SOLVER_BOUNDS;
    }

    @Override
    public BigDecimal maxCreditSlopeRate(Year year, InflationIndex inflation) {
        var ontario = tables.forYear(year, inflation);
        return ontario.getCreditRate().value().multiply(maxTaxMultiplier(ontario));
    }

    @Override
    public BigDecimal maxTransferSlopeRate(Year year, InflationIndex inflation) {
        var ontario = tables.forYear(year, inflation);
        BigDecimal topBracket = ontario.getBrackets().getLast().getRate().value();
        BigDecimal ageEffect = ontario.getCredits()
                .getAge()
                .getReductionRate()
                .value()
                .multiply(ontario.getCreditRate().value());
        return topBracket.add(ageEffect).multiply(maxTaxMultiplier(ontario));
    }

    @Override
    public BigDecimal partnerIncomeSlopeRate(Year year, InflationIndex inflation) {
        return tables.forYear(year, inflation).getLift().getReductionRate().value();
    }

    @Override
    public boolean partnerIncomeCreditActive(PersonalTax.Provincial low, PersonalTax.Provincial high) {
        return ((OntarioTaxAmounts) low).liftCredit().isPositive()
                || ((OntarioTaxAmounts) high).liftCredit().isPositive();
    }

    /** Greatest multiplier on basic Ontario tax: twice in the tax reduction (s. 20) or surtax (s. 16). */
    private static BigDecimal maxTaxMultiplier(OntarioTaxTables ontario) {
        BigDecimal surtax = BigDecimal.ONE;
        for (var tier : ontario.getSurtax().getTiers()) {
            surtax = surtax.add(tier.getRate().value());
        }
        return BigDecimal.TWO.max(surtax);
    }

    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "9(3)", name = "Tax credit for spouse or common-law partner")
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "9(4)", name = "Tax credit for wholly dependent person")
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "9(10)", name = "Pension tax credit")
    @Statute(
            act = Act.ONTARIO_TAXATION_ACT,
            section = "9(17)",
            name = "Transfer of tax credits from a spouse or common-law partner")
    @Statute(
            act = Act.ONTARIO_TAXATION_ACT,
            section = "20(2)",
            name = "Who includes amount in respect of qualified dependant, etc.")
    @Statute(
            act = Act.ONTARIO_TAXATION_ACT,
            section = "21.1(3.1)",
            name = "Low-income individuals and families tax credit")
    public List<PensionSplitPieces.CoupleChange> coupleChanges(
            Year year,
            InflationIndex inflation,
            PensionSplitPieces.CoupleReturns atZero,
            PensionSplitPieces.CoupleReturns atMax,
            boolean forGiver,
            boolean sameProvince) {
        var ontario = tables.forYear(year, inflation);
        var changes = new ArrayList<PensionSplitPieces.CoupleChange>();
        Function<PensionSplitPieces.CoupleReturns, PersonalTax> ownTax =
                forGiver ? PensionSplitPieces.CoupleReturns::giver : PensionSplitPieces.CoupleReturns::receiver;
        Function<PensionSplitPieces.CoupleReturns, PersonalTax> otherTax =
                forGiver ? PensionSplitPieces.CoupleReturns::receiver : PensionSplitPieces.CoupleReturns::giver;
        Function<PensionSplitPieces.CoupleReturns, TaxpayerIncome> ownIncome = forGiver
                ? PensionSplitPieces.CoupleReturns::giverIncome
                : PensionSplitPieces.CoupleReturns::receiverIncome;

        // Phase JUMP: structural boundaries restoring monotonicity before claim cuts.
        changes.add(PensionSplitPieces.CoupleChange.builder()
                .phase(PensionSplitPieces.CoupleChange.Phase.JUMP)
                .provision("Taxation Act, 2007 s. 9(10), the pension credit's cap")
                .line(c -> ownTax.apply(c).provincial().pensionAmount())
                .level(ontario.getCredits().getPensionIncomeMax())
                .build());
        Money carriedTuition = ownIncome.apply(atZero).tuition().provincialCarriedForward();
        if (carriedTuition.isPositive()) {
            changes.add(PensionSplitPieces.CoupleChange.builder()
                    .phase(PensionSplitPieces.CoupleChange.Phase.JUMP)
                    .provision("Taxation Act, 2007 s. 9(14), carried tuition fully used")
                    .line(c -> Optional.ofNullable(amounts(ownTax.apply(c)).onS11())
                            .map(OntarioSchedule11Lines::room)
                            .orElse(Money.ZERO))
                    .level(carriedTuition)
                    .build());
        }
        // F5: s. 20(2) dependants' order jump where net incomes cross equality (added once when both are in Ontario).
        if ((forGiver || !sameProvince) && mayCountDependant(atZero, atMax)) {
            changes.add(PensionSplitPieces.CoupleChange.builder()
                    .phase(PensionSplitPieces.CoupleChange.Phase.JUMP)
                    .provision("Taxation Act, 2007 s. 20(2), equal net incomes (start)")
                    .line(c -> c.receiver().netIncome().minus(c.giver().netIncome()))
                    .level(Money.ZERO)
                    .build());
            changes.add(PensionSplitPieces.CoupleChange.builder()
                    .phase(PensionSplitPieces.CoupleChange.Phase.JUMP)
                    .provision("Taxation Act, 2007 s. 20(2), equal net incomes (end)")
                    .line(c -> c.receiver().netIncome().minus(c.giver().netIncome()))
                    .level(Money.CENT)
                    .build());
        }

        // Phase CLAIM: F1 (spouse nil / provincial choice switch), F2 (ON(S2) nil & spouseCandidate jump), F6 (LIFT).
        boolean choiceOpen = ownIncome.apply(atZero).claims().provincialChoiceOpen()
                || ownIncome.apply(atMax).claims().provincialChoiceOpen();
        var spouse = ontario.getCredits().getSpouse();
        Money spouseNilLevel = spouse.getBase()
                .at(Money.ZERO, ontario.getBrackets())
                .plus(spouse.getReducedWhenDependantIncomeExceeds());
        changes.add(PensionSplitPieces.CoupleChange.builder()
                .phase(PensionSplitPieces.CoupleChange.Phase.CLAIM)
                .provision("Taxation Act, 2007 s. 9(3), (4), the spouse amount at nil or provincial choice")
                .line(c -> amounts(ownTax.apply(c)).credits().spouse().negate())
                .level(Money.ZERO)
                .guide(
                        choiceOpen
                                ? null
                                : PensionSplitPieces.CoupleChange.Guide.builder()
                                        .line(c -> otherTax.apply(c)
                                                .adjustedIncome()
                                                .atLeastZero())
                                        .level(spouseNilLevel)
                                        .build())
                .build());
        changes.add(PensionSplitPieces.CoupleChange.builder()
                .phase(PensionSplitPieces.CoupleChange.Phase.CLAIM)
                .provision("Taxation Act, 2007 s. 9(17), amounts transferred from spouse at nil")
                .line(c ->
                        amounts(ownTax.apply(c)).credits().transferFromSpouse().negate())
                .level(Money.ZERO)
                .build());
        var lift = ontario.getLift();
        Money liftD = liftMaximum(ontario, ownIncome.apply(atZero));
        if (liftD.isPositive()) {
            Money over = liftOver(lift, liftD);
            changes.add(PensionSplitPieces.CoupleChange.builder()
                    .phase(PensionSplitPieces.CoupleChange.Phase.CLAIM)
                    .provision("Taxation Act, 2007 s. 21.1(3.1), LIFT family test at nil")
                    .line(c -> ownTax.apply(c)
                            .adjustedIncome()
                            .atLeastZero()
                            .plus(otherTax.apply(c).adjustedIncome().atLeastZero()))
                    .level(lift.getFamilyThreshold().plus(over))
                    .build());
        }

        // Phase CLAIM_INNER: ON(S2) needed passing nil where ON(S2) is positive across the sub-piece.
        changes.add(PensionSplitPieces.CoupleChange.builder()
                .phase(PensionSplitPieces.CoupleChange.Phase.CLAIM_INNER)
                .provision("Taxation Act, 2007 s. 9(17), spouse transfer reduction starts")
                .line(c -> requireNonNull(amounts(ownTax.apply(c)).onS2()).spouseAdjustedTaxableIncome())
                .level(Money.CENT)
                .when((a, b) -> amounts(ownTax.apply(a)).onS2() != null
                        && amounts(ownTax.apply(b)).onS2() != null)
                .build());

        // Phase BALANCE: tax reduction's end with actual dependants counted on the piece, and carryover room.
        changes.add(PensionSplitPieces.CoupleChange.builder()
                .phase(PensionSplitPieces.CoupleChange.Phase.BALANCE)
                .provision("Taxation Act, 2007 s. 20(1), the tax reduction's end")
                .line(c -> {
                    var tax = ownTax.apply(c);
                    var on = amounts(tax);
                    var deps =
                            ownIncome.apply(c).claims().provincialDependants().at(tax.netIncome());
                    return beforeReduction(on).minus(OntarioTaxReduction.twicePersonalAmount(ontario, deps));
                })
                .level(Money.ZERO)
                .build());
        if (ownIncome.apply(atZero).credits().minimumTaxCarryover().isPositive()) {
            changes.add(PensionSplitPieces.CoupleChange.builder()
                    .phase(PensionSplitPieces.CoupleChange.Phase.BALANCE)
                    .provision("Taxation Act, 2007 s. 15(1)(a), the carryover credit's room passing nil")
                    .line(c -> amounts(ownTax.apply(c)).carryoverRoom())
                    .level(Money.CENT)
                    .build());
        }
        return List.copyOf(changes);
    }

    private static boolean mayCountDependant(
            PensionSplitPieces.CoupleReturns atZero, PensionSplitPieces.CoupleReturns atMax) {
        return !atZero.giverIncome()
                        .claims()
                        .provincialDependants()
                        .at(atZero.giver().netIncome())
                        .isEmpty()
                || !atZero.receiverIncome()
                        .claims()
                        .provincialDependants()
                        .at(atZero.receiver().netIncome())
                        .isEmpty()
                || !atMax.giverIncome()
                        .claims()
                        .provincialDependants()
                        .at(atMax.giver().netIncome())
                        .isEmpty()
                || !atMax.receiverIncome()
                        .claims()
                        .provincialDependants()
                        .at(atMax.receiver().netIncome())
                        .isEmpty()
                || atZero.giverIncome().credits().disability()
                || atZero.receiverIncome().credits().disability();
    }

    private static Money beforeReduction(OntarioTaxAmounts on) {
        return on.tax().plus(on.liftCredit()).plus(on.foreignTaxCredit()).plus(on.taxReduction());
    }

    private static Money liftMaximum(OntarioTaxTables ontario, TaxpayerIncome income) {
        var lift = ontario.getLift();
        return income.lines()
                .employmentIncome()
                .times(lift.getRate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                .min(lift.getMaximum());
    }

    private static Money liftOver(OntarioTaxTables.Lift lift, Money d) {
        return d.toWorking()
                .minus(Money.CENT.toWorking().dividedBy(2))
                .dividedBy(lift.getReductionRate())
                .toMoney(Precision.CENTS, RoundingMode.CEILING);
    }

    @Override
    public boolean readsPartnerIncome(
            Year year, InflationIndex inflation, TaxpayerIncome income, Money leastAdjustedIncome) {
        if (income.credits().childCareSupportingPerson()
                && income.deductions().childCare().isPositive()) {
            return true;
        }
        return OntarioLiftCredit.credit(
                        tables.forYear(year, inflation),
                        income.withClaims(TaxpayerIncome.Claims.NONE),
                        leastAdjustedIncome)
                .isPositive();
    }

    @Override
    public boolean countsDependant(Year year, ClaimedDependant dependant) {
        return dependant.infirm()
                || dependant.disabilityTaxCredit()
                || dependant.age()
                        <= tables.published().forYear(year).getTaxReduction().getDependantMaxAge();
    }

    /**
     * Ontario's: the top of each of the health premium's ramps (s. 24(2): the premium at its tier's cap); its age
     * amount reaching nil (s. 9(8)); the tax reduction ending, the tax it is worked on reaching twice the personal
     * amount (s. 20(1), (3); no dependants before the claims); LIFT reaching nil, 5% of the adjusted income over its
     * threshold reaching D (s. 21.1(3.1); the family test not read before the claims). Where a minimum tax carryover is
     * in the return (s. 15(1)(a)), each federal regular tax's rate rise: the credit, rising with that tax while it applies, makes it Ontario's fall; with a
     * carryover, also the credit's room ({@link OntarioTaxAmounts#carryoverRoom}) passing nil (the tax then held at the
     * surtax on the dividend tax credits while the credit covers the room). Where the federal minimum amount is positive, each
     * federal regular tax's rate rise again: the additional tax, a share of the minimum amount less the regular tax
     * (s. 19.2(1), (3.1)), falls with it.
     */
    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "24(2)", name = "Ontario Health Premium")
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "9(8)", name = "Age tax credit")
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "9(20)", name = "Medical expense tax credit")
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "20(1)", name = "Ontario tax reduction")
    @Statute(
            act = Act.ONTARIO_TAXATION_ACT,
            section = "21.1(3.1)",
            name = "Low-income individuals and families tax credit")
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "15(1)", name = "Tax credit for minimum tax")
    @Statute(
            act = Act.ONTARIO_TAXATION_ACT,
            section = "19.2(3.1)",
            name = "Basic additional tax, 2024 and subsequent taxation years")
    public List<RateChange> rateFalls(
            Year year, InflationIndex inflation, TaxpayerIncome income, List<RateChange> federalRises) {
        var ontario = tables.forYear(year, inflation);
        var falls = new ArrayList<RateChange>();
        for (var tier : ontario.getHealthPremium().getTiers()) {
            falls.add(RateChange.builder()
                    .provision("Taxation Act, 2007 s. 24(2), the top of a premium's ramp")
                    .line(t -> amounts(t).healthPremium())
                    .level(tier.getCap())
                    // s. 24(0.1)'s income, where the ramp's premium is written at the cap.
                    .guide(RateChange.Guide.reaching(
                            t -> {
                                var split = t.splitIncome();
                                return split == null
                                        ? t.taxableIncome()
                                        : t.taxableIncome().plus(split);
                            },
                            tier.getFrom(),
                            tier.getCap().minus(tier.getBase()),
                            tier.getRate()))
                    .build());
        }
        if (income.age() >= ontario.getCredits().getAge().getFromAge()) {
            falls.add(RateChange.builder()
                    .provision("Taxation Act, 2007 s. 9(8), the age amount at nil")
                    .line(t -> amounts(t).credits().amounts().age().negate())
                    .level(Money.ZERO)
                    .guide(RateChange.Guide.reaching(
                            PersonalTax::adjustedIncome,
                            ontario.getCredits().getAge().getIncomeThreshold(),
                            ontario.getCredits().getAge().getAmount(),
                            ontario.getCredits().getAge().getReductionRate()))
                    .build());
        }
        var medical = income.claims().provincialMedical();
        Money expenses = medicalSelfAndChildren(medical).plus(medicalOtherDependants(medical));
        if (expenses.isPositive()) {
            var credits = ontario.getCredits();
            // s. 9(20): FF reaching its cap or EE + GG, whichever is less.
            Money ceiling = expenses.min(credits.getMedicalExpenseThreshold());
            Money floor = expenses.minus(ceiling);
            Money cap = income.separateReturns().provincialLineCaps().medicalExpenses();
            if (cap != null) {
                floor = floor.min(cap);
            }
            falls.add(RateChange.builder()
                    .provision("Taxation Act, 2007 s. 9(20), the medical expense threshold")
                    .line(t -> amounts(t).credits().medicalExpenses().negate())
                    .level(floor.negate())
                    .guide(RateChange.Guide.reaching(
                            PersonalTax::netIncome, Money.ZERO, ceiling, credits.getMedicalExpenseIncomeRate()))
                    .build());
        }
        if (income.claims().provincialDependants().equals(TaxpayerIncome.ProvincialDependants.NONE)) {
            falls.add(RateChange.builder()
                    .provision("Taxation Act, 2007 s. 20(1), the tax reduction's end")
                    .line(t -> beforeReduction(amounts(t)))
                    .level(ontario.getTaxReduction().getBasic().times(2))
                    .build());
        }
        var lift = ontario.getLift();
        Money d = liftMaximum(ontario, income);
        if (d.isPositive()) {
            // The least excess whose 5%, written to the cent, is D.
            Money over = liftOver(lift, d);
            falls.add(RateChange.builder()
                    .provision("Taxation Act, 2007 s. 21.1(3.1), LIFT at nil")
                    .line(t -> t.adjustedIncome().atLeastZero())
                    .level(lift.getIndividualThreshold().plus(over))
                    .build());
        }
        if (income.credits().minimumTaxCarryover().isPositive()) {
            falls.add(RateChange.builder()
                    .provision("Taxation Act, 2007 s. 15(1)(a), the carryover credit's room passing nil")
                    .line(t -> amounts(t).carryoverRoom())
                    .level(Money.CENT)
                    .build());
        }
        for (var rise : federalRises) {
            falls.add(RateChange.builder()
                    .provision("Taxation Act, 2007 s. 19.2(3.1), at " + rise.provision())
                    .line(rise.line())
                    .level(rise.level())
                    .when(t -> t.t691().minimumAmount().isPositive())
                    .build());
        }
        if (income.credits().minimumTaxCarryover().isPositive()) {
            for (var rise : federalRises) {
                falls.add(RateChange.builder()
                        .provision("Taxation Act, 2007 s. 15(1)(a), at " + rise.provision())
                        .line(rise.line())
                        .level(rise.level())
                        .build());
            }
        }
        return List.copyOf(falls);
    }

    private static OntarioTaxAmounts amounts(PersonalTax tax) {
        if (tax.provincial() instanceof OntarioTaxAmounts on) {
            return on;
        }
        throw new IllegalArgumentException("Not an Ontario return: " + tax.provincial());
    }

    /** s. 9(3), (4): the person's own choice, s. 9(1)'s "may deduct" ({@link #withSpouseOrDependant}). */
    @Override
    public boolean ownSpouseOrDependantChoice() {
        return true;
    }

    @Override
    public Optional<String> spouseAmountRefused(
            PersonalTaxRules.ProvincialClaims claims, int person, boolean rightsOrThings) {
        return OntarioSpouseOrDependantClaims.spouseAmountRefused(claims, person, rightsOrThings);
    }

    @Override
    public Optional<String> eligibleDependantRefused(
            PersonalTaxRules.ProvincialClaims claims, int dependant, boolean rightsOrThings) {
        return OntarioSpouseOrDependantClaims.eligibleDependantRefused(claims, dependant, rightsOrThings);
    }

    @Override
    public String formLines(PersonalTaxRules.LikeCredit credit) {
        return switch (credit) {
            case SPOUSE_AMOUNT -> "ON428 line 58120";
            case ELIGIBLE_DEPENDANT_AMOUNT -> "ON428 line 58160";
            case DISABILITY_AMOUNT -> "ON428 line 58440";
            case DEPENDANT_DISABILITY_AMOUNT -> "ON428 line 58480";
            case MEDICAL_EXPENSE_AMOUNT -> "ON428 line 58769";
            case PENSION_AMOUNT -> "ON428 line 58360";
            case CPP_EI_AMOUNTS -> "ON428 lines 58240, 58280 and 58300";
            case ADOPTION_EXPENSES -> "ON428 line 58330";
        };
    }

    /**
     * Taxation Act, 2007 s. 8 para. 11: exact provincial credits on the provisions listed alongside ITA s. 118.93
     * (s. 9(9), (10), (11), (12), (13), (14), (20), (21)), with s. 9(21) gifts at exact tier rates.
     */
    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "8", name = "Rules for non-refundable tax credits")
    public WorkingMoney separateReturnListedCredits(
            Year year, InflationIndex inflation, PersonalTax.Provincial tax, Money gifts) {
        var ontario = tables.forYear(year, inflation);
        WorkingMoney base = separateReturnListedAmounts(tax).toWorking().times(ontario.getCreditRate());
        return base.plus(separateReturnGiftsCredit(year, inflation, gifts));
    }

    /** s. 9(21)'s credit on {@code gifts} at its tier rates. */
    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "9(21)", name = "Tax credit for charitable and other gifts")
    public WorkingMoney separateReturnGiftsCredit(Year year, InflationIndex inflation, Money gifts) {
        var ontario = tables.forYear(year, inflation);
        var donations = ontario.getCredits().getDonations();
        Money firstTier = gifts.min(donations.getFirstTier());
        Money rest = gifts.minus(firstTier).atLeastZero();
        return firstTier
                .toWorking()
                .times(ontario.getCreditRate())
                .plus(rest.toWorking().times(donations.getAboveFirstTierRate()));
    }

    /** Taxation Act, 2007 s. 8 para. 11's provisions but s. 9(21)'s gifts: s. 9(9) to (14) and (20). */
    @Override
    public Money separateReturnListedAmounts(PersonalTax.Provincial tax) {
        return tax.cppEiAmounts()
                .plus(tax.pensionAmount())
                .plus(tax.adoptionExpensesAmount())
                .plus(tax.ownDisabilityAmount())
                .plus(tax.dependantDisabilityAmount())
                .plus(tax.tuitionClaimed())
                .plus(tax.medicalExpenseAmount());
    }

    @Override
    public String separateReturnCapStatute() {
        return "Taxation Act, 2007 s. 8 para. 11";
    }

    /**
     * s. 9(3) or (4): each asks only that the individual be "entitled to a deduction under" ITA s. 118(1)(a) or (b),
     * not that they claim it, and s. 8 para. 6 applies s. 118(4)(a), one of them for one person; s. 9(1)'s "may
     * deduct", so the choice ({@link TaxpayerIncome.Claims#provincialChoicesAsGiven}) giving the greatest amounts, the
     * federal claim on a tie, unless the request gives it. s. 9(6.1) and (7.1) follow the entitlements, which no choice
     * moves.
     */
    private static TaxpayerIncome withSpouseOrDependant(
            OntarioTaxTables ontario, TaxpayerIncome income, Money netIncome, Money adjustedIncome) {
        var choices = income.claims()
                .provincialChoicesAsGiven(ontario.getCredits().getCaregiver().getAdultFromAge(), income.rules());
        if (choices.size() == 1) {
            return income.withClaims(choices.getFirst());
        }
        TaxpayerIncome chosen = income;
        Money most = null;
        for (var claims : choices) {
            var choice = income.withClaims(claims);
            Money amounts = Schedule1.creditAmounts(
                            ontario,
                            choice,
                            netIncome,
                            adjustedIncome,
                            choice.claims().provincialMedical(),
                            income.separateReturns().provincialLineCaps())
                    .total();
            if (most == null || amounts.isGreaterThan(most)) {
                chosen = choice;
                most = amounts;
            }
        }
        return chosen;
    }

    @Builder(toBuilder = true)
    private record Rules(OntarioTaxTables ontario, Basis basis)
            implements JurisdictionTax.CreditRules, JurisdictionTax.TaxRules {

        Rules {
            requireNonNull(ontario);
            requireNonNull(basis);
        }

        @Override
        public Money donations(Money taxOnTaxableIncome, Money creditsAtRate, CreditAmounts credits) {
            return basis.income().claims().donations();
        }

        /**
         * s. 15(1)(a): the basic personal income tax less what s. 19.1 deducts, the split dividends' credit too (it is on
         * every s. 82(1)(b) amount), never below nil.
         */
        @Override
        public Money carryoverRoom(Money room) {
            return room.minus(basis.splitDividendTaxCredit()).atLeastZero();
        }

        @Override
        public Money carryover(Money room) {
            return federalShare(basis.federalCarryoverApplied()).min(room);
        }

        /** s. 15(1)(a) with s. 19.1 read out (s. 21(4) para. 2): the basic tax after the credits, no dividend credit. */
        @Override
        public Money carryoverBeforeDividendTaxCredit(Money basic) {
            return federalShare(basis.federalCarryoverApplied()).min(basic);
        }

        @Override
        public Money surtax(Money basic) {
            return OntarioSurtax.onTheReturn(ontario, basic);
        }

        /**
         * Worksheet ON428: the rate × the federal minimum tax, and the surtax that adds.
         */
        @Override
        public Money additionalTax(Money basic, Money surtax) {
            Money federalMinimumTax = basis.federalMinimumTax();
            if (!federalMinimumTax.isPositive()) {
                return Money.ZERO;
            }
            Money basicAdditional = federalShare(federalMinimumTax);
            return basicAdditional.plus(OntarioSurtax.onTheReturn(ontario, basic.plus(basicAdditional))
                    .minus(surtax));
        }

        /**
         * G and I: the lowest rate divided by ITA s. 127.51 A's, unrounded (the ON428 worksheet's 24.63% is rounded);
         * the amount written to the cent.
         */
        @Statute(
                act = Act.ONTARIO_TAXATION_ACT,
                section = "15(4)",
                name = "Carryforward amount, 2025 and subsequent taxation years")
        @Statute(
                act = Act.ONTARIO_TAXATION_ACT,
                section = "19.2(3.1)",
                name = "Basic additional tax, 2024 and subsequent taxation years")
        private Money federalShare(Money federal) {
            return federal.times(ontario.getCreditRate())
                    .dividedBy(basis.federalMinimumTaxRate())
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }

        /**
         * Line 73 is with the tax on split income (line 54, net of its dividend tax credit), which the credits after
         * the surtax come off (s. 5(1) paras 2 and 8), down to that tax less the disability credits (s. 12.1(4)); none
         * where the federal tax is the minimum tax (s. 20(9)(a)).
         */
        @Override
        public Money reduction(Money tax, CreditAmounts credits) {
            if (federalTaxIsMinimumTax()) {
                return Money.ZERO;
            }
            // s. 20(2)'s order of the spouses' incomes, this return's as this round of it computes it.
            var dependants = basis.income().claims().provincialDependants().at(basis.netIncome());
            return OntarioTaxReduction.reduction(ontario, dependants, tax, floor(credits));
        }

        /** LIFT (line 62140): none where the federal tax is the minimum tax (s. 21.1(2)(d)). */
        @Override
        public Money creditAfterForeignTaxCredit(Money tax, CreditAmounts credits) {
            if (federalTaxIsMinimumTax()) {
                return Money.ZERO;
            }
            return OntarioLiftCredit.credit(ontario, basis.income(), basis.adjustedIncome())
                    .min(tax.minus(floor(credits)).atLeastZero());
        }

        /**
         * Whether the federal tax is determined under ITA Division E.1 (s. 127.5): T691 Part 5 line 11 positive,
         * whatever the additional tax's share of it rounds to (s. 20(9)(a), s. 21.1(2)(d)).
         */
        private boolean federalTaxIsMinimumTax() {
            return basis.federalMinimumTax().isPositive();
        }

        @Override
        public Money splitIncomeFloor(CreditAmounts credits) {
            return floor(credits);
        }

        @FormLine(
                form = Form.T1206,
                line = "47",
                name = "Provincial or territorial tax on split income after disability and dividend tax credits",
                precision = Precision.CENTS)
        private Money floor(CreditAmounts credits) {
            Money netSplit =
                    basis.splitIncomeTax().minus(basis.splitDividendTaxCredit()).atLeastZero();
            if (!netSplit.isGreaterThan(Money.ZERO)) {
                return Money.ZERO;
            }
            return netSplit.minus(credits.sum(CreditAmounts.DISABILITY_AMOUNTS)
                            .times(ontario.getCreditRate())
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    .atLeastZero();
        }
    }

    /**
     * s. 21(2)'s ratio of E, ITA s. 126(1)(b)(i)'s income, to F, G less H: G the income earned in Ontario for the year
     * (the income for the year, all of it under ITR s. 2601(1): resident in the province on the last day of the year, with no income for the year from a business with a permanent establishment outside it) and the split income, H ITA s.
     * 126(1)(b)(ii)(A)(III)'s deductions. G is the income as computed, after the s. 20(1)(ww) deduction and floored at
     * nil, with the split income added, not the federal (I)'s income computed without reference to s. 20(1)(ww). The
     * ratio itself, uncapped ("the ratio of E to F").
     */
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "21(2)", name = "Foreign tax credit")
    private static Ratio foreignShare(Basis basis) {
        Money f = basis.netIncome().atLeastZero().plus(basis.splitIncome()).minus(basis.foreignShareDeductions());
        return f.isPositive() ? Ratio.of(basis.foreignIncome(), f) : Ratio.ZERO;
    }

    @FormLine(
            form = Form.ON428,
            line = "58689",
            name = "Medical expenses for self, spouse or common-law partner, and dependent children under 18",
            precision = Precision.CENTS)
    private static Money medicalSelfAndChildren(TaxpayerIncome.MedicalAmounts medical) {
        return medical.selfAndChildren();
    }

    @FormLine(
            form = Form.ON428,
            line = "58729",
            name = "Allowable amount of medical expenses for other dependants",
            precision = Precision.CENTS)
    private static Money medicalOtherDependants(TaxpayerIncome.MedicalAmounts medical) {
        return medical.otherDependants();
    }
}
