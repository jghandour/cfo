package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.IndexedByYear;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Year;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;
import lombok.Builder;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * {@code PensionSplitting.LEAST_TAX}'s search on the engine alone (docs/testing.md, A calculator, complete, 10): each
 * cut at the cent its figure is worked to by hand from the law, and on small ranges across every cut, every cent's tax
 * against the chosen split's.
 */
class PensionSplitLeastTaxTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final InflationIndex INFLATION = InflationIndex.of(YEAR, Rate.ZERO);
    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");

    /** Alex, 70, splitting up to $100 of his $200 pension, his tax across it on no level of the cuts below. */
    private static final TaxpayerIncome GIVER = person(
                    70, Money.of(200), lines().interestAndInvestmentIncome(Money.of(20_000)))
            .build();

    /**
     * As {@link #GIVER} with $40,000 of interest: with any of the receivers below, the family's income is past the
     * workers benefit's phase-out, which a piece where a s. 20(12) deduction moves is proved convex only past.
     */
    private static final TaxpayerIncome PAST_THE_WORKERS_BENEFIT = person(
                    70, Money.of(200), lines().interestAndInvestmentIncome(Money.of(40_000)))
            .build();

    private final IndexedByYear<TaxTables.Federal> federalTaxTables = PersonalTaxEngineTestUtils.federalTables();
    private final ByProvince<ProvincialTax> provincialTaxes = PersonalTaxEngineTestUtils.provincialTaxes();
    private final ByProvince<ProvincialTrustTax> provincialTrustTaxes =
            PersonalTaxEngineTestUtils.provincialTrustTaxes();
    private final TaxPayments taxPayments = PersonalTaxEngineTestUtils.taxPayments();
    private final PensionSplitSearch pensionSplitSearch = PersonalTaxEngineTestUtils.pensionSplitSearch();
    private final PersonalTaxEngine personalTaxEngine = PersonalTaxEngineTestUtils.taxEngine();
    private final PersonalTaxCalculator personalTaxCalculator = PersonalTaxEngineTestUtils.calculator();

    YearReturns returns;
    TaxTables.Federal federal;
    HouseholdClaims householdClaims;

    @BeforeEach
    void returns() {
        returns = new DefaultPersonalTaxEngine(federalTaxTables, provincialTaxes, provincialTrustTaxes, taxPayments)
                .choosing(ElectingPersonalTaxEngine.RULES)
                .returns(YEAR, INFLATION);
        federal = federalTaxTables.forYear(YEAR, INFLATION);
        householdClaims = new HouseholdClaims(federalTaxTables, provincialTaxes);
    }

    private static T1Income.T1IncomeBuilder lines() {
        return T1Income.builder();
    }

    private static TaxpayerIncome.TaxpayerIncomeBuilder person(int age, Money pension, T1Income.T1IncomeBuilder lines) {
        return TaxpayerIncome.builder()
                .province(Province.ON)
                .age(age)
                .lines(lines.pensionIncome(pension).build())
                .pension(
                        pension.isZero()
                                ? TaxpayerIncome.Pension.NONE
                                : TaxpayerIncome.Pension.NONE.toBuilder()
                                        .eligible(pension)
                                        .qualified(pension)
                                        .build())
                .rules(ReturnRules.DEFAULT);
    }

    // The receivers, each across one cut on Alex's $100 (the receiver's line at a nil split given, the level after).

    /** R1: line 23400 $154,620, full recovery at $95,323 + $8,900 / 0.15. */
    private static final TaxpayerIncome R1 = person(
                    70, Money.ZERO, lines().oasPension(Money.of(8_900)).interestAndInvestmentIncome(Money.of(145_720)))
            .build();

    /** R2: line 23400 $109,974, the age amount nil at line 23600 $107,819. */
    private static final TaxpayerIncome R2 = person(
                    70, Money.ZERO, lines().oasPension(Money.of(8_900)).interestAndInvestmentIncome(Money.of(101_074)))
            .build();

    /** R3: $1,000,000 of gains, the minimum tax stopping as the regular tax overtakes it. */
    private static final TaxpayerIncome R3 = person(
                    60,
                    Money.ZERO,
                    lines().interestAndInvestmentIncome(Money.of(238_900)).sharesGainOrLoss(Money.of(1_000_000)))
            .build();

    /** R4: line 23600 $258,450, the fifth bracket's start $258,482, losses taking line 26000 $50,000 below. */
    private static final TaxpayerIncome R4 = person(
                    60, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(258_450)))
            .taxableDeductions(TaxpayerIncome.TaxableDeductions.NONE.toBuilder()
                    .nonCapitalLosses(new TreeMap<>(Map.of(YEAR.minusYears(1), Money.of(50_000))))
                    .build())
            .build();

    /** O1: line 26000 $72,550, the premium's ramp topping out at $72,600. */
    private static final TaxpayerIncome O1 = person(
                    60, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(72_550)))
            .build();

    /** O3: a $15,000 carryover, line 26000 $58,470, the second federal bracket from $58,523. */
    private static final TaxpayerIncome O3 = person(
                    60, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(58_470)))
            .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                    .minimumTaxCarryover(Money.of(15_000))
                    .build())
            .build();

    /** O4: the tax reduction reaching nil near $31,008 (her own pension holding her pension credits at their caps). */
    private static final TaxpayerIncome O4 = person(
                    70, Money.of(2_000), lines().interestAndInvestmentIncome(Money.of(30_960)))
            .build();

    /** O5: $20,000 of employment income (D $875), line 23600 $49,950, LIFT nil from $49,999.90. */
    private static final TaxpayerIncome O5 = person(
                    60,
                    Money.ZERO,
                    lines().employmentIncome(Money.of(20_000)).interestAndInvestmentIncome(Money.of(29_950)))
            .build();

    /** O7: $20,000 of split dividends and a $10,000 carryover, the carryover's room passing nil near $60,472. */
    private static final TaxpayerIncome O7 = person(
                    70, Money.of(2_000), lines().interestAndInvestmentIncome(Money.of(60_420)))
            .splitIncome(
                    SplitDividends.NONE.toBuilder().eligible(Money.of(20_000)).build())
            .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                    .minimumTaxCarryover(Money.of(10_000))
                    .build())
            .build();

    /** O8: $362,800 of gains (line 26000 $181,400) under a positive minimum amount, the fourth bracket from $181,440. */
    private static final TaxpayerIncome O8 =
            person(60, Money.ZERO, lines().sharesGainOrLoss(Money.of(362_800))).build();

    /**
     * Foreign tax of 30% on $10,000, the s. 20(12) deduction left to choose: the credits' rooms short of the $1,500
     * creditable, so it deducts, on a piece proved convex.
     */
    private static final TaxpayerIncome FOREIGN = person(
                    60,
                    Money.ZERO,
                    lines().interestAndInvestmentIncome(Money.of(30_000))
                            .foreignNonBusinessIncome(Money.of(10_000))
                            .foreignNonBusinessTaxPaid(Money.of(3_000)))
            .build();

    /**
     * As {@link #FOREIGN}, with $8,000 of eligible dividends: their credits leave the federal and Ontario taxes above
     * the credits' rooms, Ontario's past its tax reduction, so still proved convex.
     */
    private static final TaxpayerIncome FOREIGN_DIVIDENDS = FOREIGN.toBuilder()
            .lines(FOREIGN.lines().toBuilder()
                    .eligibleDividends(Money.of(8_000))
                    .build())
            .build();

    /** The fallback: as {@link #FOREIGN}, with a minimum tax carryover, whose credit isn't in the proof. */
    private static final TaxpayerIncome FOREIGN_CARRYOVER = FOREIGN.toBuilder()
            .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                    .minimumTaxCarryover(Money.of(500))
                    .build())
            .build();

    /** No tax either side. */
    private static final TaxpayerIncome NO_TAX = person(
                    60, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(3_000)))
            .build();

    @Builder(toBuilder = true)
    private record Couple(String name, TaxpayerIncome giver, TaxpayerIncome receiver) {}

    /** The receiver with $3,000 of pension income of their own: their pension amounts at their most at any split. */
    private static TaxpayerIncome withOwnPension(TaxpayerIncome receiver) {
        Money pension = Money.of(3_000);
        return receiver.toBuilder()
                .lines(receiver.lines().toBuilder().pensionIncome(pension).build())
                .pension(TaxpayerIncome.Pension.NONE.toBuilder()
                        .eligible(pension)
                        .qualified(pension)
                        .build())
                .build();
    }

    private static Couple across(String name, TaxpayerIncome receiver) {
        return Couple.builder().name(name).giver(GIVER).receiver(receiver).build();
    }

    private PersonalTax receiversReturn(Couple couple, Money split) {
        return returns.of(
                T1032.withSplit(couple.receiver(), split, T1032.qualifiedSplit(federal, couple.giver(), split)));
    }

    private PersonalTax giversReturn(Couple couple, Money split) {
        return returns.of(T1032.withSplit(
                couple.giver(),
                split.negate(),
                T1032.qualifiedSplit(federal, couple.giver(), split).negate()));
    }

    private List<PensionSplitSearch.Piece> pieces(Couple couple) {
        return PensionSplitPieces.of(
                returns, federal, couple.giver(), couple.receiver(), T1032.maximumSplit(federal, couple.giver()));
    }

    private List<Money> cuts(Couple couple) {
        return pieces(couple).stream()
                .skip(1)
                .map(PensionSplitSearch.Piece::low)
                .toList();
    }

    /** The cut is the first cent past it: {@code past} false a cent before, true at it. */
    private void assertCutAt(Couple couple, Money cut, Predicate<Money> past) {
        assertThat(cuts(couple)).contains(cut);
        assertThat(past.test(cut.minus(Money.CENT))).as("a cent before %s", cut).isFalse();
        assertThat(past.test(cut)).as("at %s", cut).isTrue();
    }

    /** 15% of line 23400 $154,656.30 over $95,323 is $8,899.995, written $8,900.00: all of the OAS. */
    @Test
    void r1CutsWhereTheRecoveryTakesAllTheBenefits() {
        var couple = across("R1", R1);
        assertCutAt(
                couple,
                Money.of("36.30"),
                s -> receiversReturn(couple, s).oasRecovery().equals(Money.of(8_900)));
    }

    /**
     * Line 23600 $107,818.64 leaves $9,208 less 15% of its excess over $46,432 at $0.004, written nil: line 23400
     * $110,023.75 less its recovery of $2,205.11.
     */
    @Test
    void r2CutsWhereTheAgeAmountReachesNil() {
        var couple = across("R2", R2);
        assertCutAt(
                couple,
                Money.of("49.75"),
                s -> receiversReturn(couple, s).federalCredits().age().isZero());
    }

    /**
     * The review's case: a giver of 70 at line 23400 $130,000. Line 23600 is line 23400 less its recovery (15% over
     * $95,323), so it is $107,818.63 at line 23400 $110,023.74 (a split of $19,976.26), the age amount $0.0055 written
     * $0.01; a cent less split, $107,818.64 and nil. Not $130,000 less its line 23600 of $124,798.45 less $107,819.
     */
    @Test
    void r2CutsOnLine23600ThroughTheRecoveryForTheGiver() {
        var couple = Couple.builder()
                .name("the review's giver")
                .giver(person(
                                70,
                                Money.of(50_000),
                                lines().oasPension(Money.of(8_900)).interestAndInvestmentIncome(Money.of(71_100)))
                        .build())
                .receiver(person(60, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(20_000)))
                        .build())
                .build();
        assertCutAt(
                couple,
                Money.of("19976.26"),
                s -> giversReturn(couple, s).federalCredits().age().isPositive());
    }

    @Test
    void r3CutsWhereMinimumTaxStops() {
        var couple = across("R3", R3);
        var cuts = cuts(couple);
        assertThat(cuts).isNotEmpty();
        assertThat(cuts)
                .anySatisfy(cut -> assertThat(T1Return.minimumTaxApplies(receiversReturn(couple, cut)))
                        .isNotEqualTo(T1Return.minimumTaxApplies(receiversReturn(couple, cut.minus(Money.CENT)))));
    }

    /** Line 23600 $258,482.00, the fifth bracket's start. */
    @Test
    void r4CutsWhereThePhaseOutEnds() {
        var couple = across("R4", R4);
        assertCutAt(
                couple,
                Money.of("32.00"),
                s -> !receiversReturn(couple, s).adjustedIncome().isLessThan(Money.of(258_482)));
    }

    /** 25% of line 26000 $72,599.98 over $72,000 is $149.995, written $150.00: the premium at $750. */
    @Test
    void o1CutsWhereAPremiumsRampTopsOut() {
        var couple = across("O1", O1);
        assertCutAt(
                couple,
                Money.of("49.98"),
                s -> ((OntarioTaxAmounts) receiversReturn(couple, s).provincial())
                        .healthPremium()
                        .equals(Money.of(750)));
    }

    /** Line 26000 $58,523.00, the federal bracket's start. */
    @Test
    void o3CutsAtTheFederalRegularTaxsRiseWithACarryover() {
        var couple = across("O3", O3);
        assertCutAt(
                couple,
                Money.of("53.00"),
                s -> !receiversReturn(couple, s).taxableIncome().isLessThan(Money.of(58_523)));
    }

    @Test
    void o4CutsWhereTheTaxReductionEnds() {
        var couple = across("O4", O4);
        var cuts = cuts(couple);
        assertThat(cuts).hasSize(1);
        assertCutAt(
                couple,
                cuts.getFirst(),
                s -> ((OntarioTaxAmounts) receiversReturn(couple, s).provincial())
                        .taxReduction()
                        .isZero());
    }

    /** 5% of line 23600 $49,999.90 over $32,500 is $874.995, written $875.00: D, so LIFT nil. */
    @Test
    void o5CutsWhereLiftReachesNil() {
        var couple = across("O5", O5);
        assertCutAt(
                couple,
                Money.of("49.90"),
                s -> ((OntarioTaxAmounts) receiversReturn(couple, s).provincial())
                        .liftCredit()
                        .isZero());
    }

    /**
     * The carryover's room is the basic tax after the credits less the dividend tax credits, the split dividends' too
     * (s. 15(1)(a), s. 19.1): the cut where that passes nil, the credit (line 61540) nil a cent before and rising from
     * it.
     */
    @Test
    void o7CutsWhereTheCarryoversRoomPassesNilWithSplitDividends() {
        var couple = across("O7", O7);
        var cuts = cuts(couple);
        assertThat(cuts).hasSize(1);
        Money cut = cuts.getFirst();
        assertCutAt(
                couple,
                cut,
                s -> ((OntarioTaxAmounts) receiversReturn(couple, s).provincial())
                        .carryoverRoom()
                        .isPositive());
        var before = (OntarioTaxAmounts)
                receiversReturn(couple, cut.minus(Money.CENT)).provincial();
        var at = (OntarioTaxAmounts) receiversReturn(couple, cut).provincial();
        assertThat(before.minimumTaxCredit()).isEqualTo(Money.ZERO);
        assertThat(at.minimumTaxCredit().isPositive()).isTrue();
        assertThat(at.minimumTaxCredit()).isEqualTo(at.carryoverRoom());
    }

    /** Line 26000 $181,440.00, the federal bracket's start, the minimum amount positive. */
    @Test
    void o8CutsAtTheFederalRegularTaxsRiseUnderAPositiveMinimumAmount() {
        var couple = across("O8", O8);
        assertThat(receiversReturn(couple, Money.ZERO).t691().minimumAmount().isPositive())
                .isTrue();
        assertCutAt(
                couple,
                Money.of("40.00"),
                s -> !receiversReturn(couple, s).taxableIncome().isLessThan(Money.of(181_440)));
    }

    /**
     * Ontario's age amount, $6,342 less 15% of line 23600 over $47,210, written nil from line 23600 $89,489.97 ($0.0045
     * left).
     */
    @Test
    void o2CutsWhereOntariosAgeAmountReachesNil() {
        var couple = across(
                "O2",
                person(70, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(89_450)))
                        .build());
        assertCutAt(
                couple,
                Money.of("39.97"),
                s -> ((OntarioTaxAmounts) receiversReturn(couple, s).provincial())
                        .credits()
                        .age()
                        .isZero());
    }

    /** A split of up to $10,000 from Alex, 70, his own tax across it on no level of these cuts. */
    private static Couple withTenThousand(String name, TaxpayerIncome receiver) {
        return Couple.builder()
                .name(name)
                .giver(person(70, Money.of(20_000), lines().interestAndInvestmentIncome(Money.of(5_000)))
                        .build())
                .receiver(receiver)
                .build();
    }

    /**
     * R5 (the guard's couple 188's receiver): with split dividends, the federal tax rises at 14% while the carryover's
     * room, the tax less the dividend tax credits, the split dividends' too (s. 120.2(1)(b)), is nil; past it the
     * carryover takes it and it holds.
     */
    @Test
    void r5CutsWhereTheFederalCarryoversRoomPassesNil() {
        var couple = withTenThousand(
                "R5",
                person(59, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(41_217)))
                        .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                                .minimumTaxCarryover(Money.of(9_541))
                                .build())
                        .splitIncome(SplitDividends.NONE.toBuilder()
                                .eligible(Money.of(20_767))
                                .build())
                        .build());
        var cut = cuts(couple).stream()
                .filter(c ->
                        receiversReturn(couple, c).minimumTaxCarryoverRoom().isPositive()
                                && receiversReturn(couple, c.minus(Money.CENT))
                                        .minimumTaxCarryoverRoom()
                                        .isZero())
                .findFirst()
                .orElseThrow();
        assertThat(receiversReturn(couple, cut.minus(Money.CENT))
                        .findMinimumTaxCarryoverApplied()
                        .orElseThrow())
                .isEqualTo(Money.ZERO);
        assertThat(receiversReturn(couple, cut)
                        .findMinimumTaxCarryoverApplied()
                        .orElseThrow()
                        .isPositive())
                .isTrue();
    }

    /**
     * A piece where a s. 20(12) deduction moves is convex where the return meets the proof's conditions, dividends or
     * not, and the family is past the workers benefit's phase-out, on the noise the deduction adds (its share of the
     * return's noise and two cents, plus the bounded concavity sag where a pension amount moves, subdivided to stay
     * within Δ); a minimum tax carryover or a family within the phase-out leaves it to the fallback.
     */
    @Test
    void aDeductionsPieceIsConvexWhereItsConditionsHold() {
        // The dividends' with $45,000 of interest: Ontario's tax past its reduction and above its credit's room.
        var dividends = FOREIGN_DIVIDENDS.toBuilder()
                .lines(FOREIGN_DIVIDENDS.lines().toBuilder()
                        .interestAndInvestmentIncome(Money.of(45_000))
                        .build())
                .build();
        for (var receiver : List.of(FOREIGN, dividends)) {
            var pieces = pieces(Couple.builder()
                    .name("deducting")
                    .giver(PAST_THE_WORKERS_BENEFIT)
                    .receiver(withOwnPension(receiver))
                    .build());
            assertThat(pieces).allMatch(p -> p.fallback() == null);
            assertThat(pieces).anyMatch(p -> p.deductionNoise() != null);
            for (var piece : pieces) {
                var added = piece.deductionNoise();
                if (added != null) {
                    WorkingMoney most =
                            returns.lineNoise(receiver).plus(Money.CENT.times(2).toWorking());
                    assertThat(added).isGreaterThan(Money.CENT.times(2).toWorking());
                    assertThat(added).isLessThan(most);
                }
            }
        }
        assertThat(pieces(Couple.builder()
                        .name("carryover")
                        .giver(PAST_THE_WORKERS_BENEFIT)
                        .receiver(withOwnPension(FOREIGN_CARRYOVER))
                        .build()))
                .anyMatch(p -> p.fallback() != null);
        assertThat(pieces(across("within the workers benefit's phase-out", withOwnPension(FOREIGN))))
                .anyMatch(p -> p.fallback() != null);
        // Moving pension amount (receiver or giver): proved convex up to its curvature bound, no fallback.
        var movingReceiver = Couple.builder()
                .name("the receiver's pension amount moving")
                .giver(person(70, Money.of(4_000), lines().interestAndInvestmentIncome(Money.of(40_000)))
                        .build())
                .receiver(FOREIGN)
                .build();
        var movingReceiverPieces = pieces(movingReceiver);
        assertThat(movingReceiverPieces).allMatch(p -> p.fallback() == null);
        assertThat(movingReceiverPieces).anyMatch(p -> p.deductionNoise() != null);

        var movingGiver = Couple.builder()
                .name("the giver's pension amount moving")
                .giver(person(
                                70,
                                Money.of(3_000),
                                lines().interestAndInvestmentIncome(Money.of(40_000))
                                        .foreignNonBusinessIncome(Money.of(10_000))
                                        .foreignNonBusinessTaxPaid(Money.of(3_000)))
                        .build())
                .receiver(person(66, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(30_000)))
                        .build())
                .build();
        var movingGiverPieces = pieces(movingGiver);
        assertThat(movingGiverPieces).allMatch(p -> p.fallback() == null);
        assertThat(movingGiverPieces).anyMatch(p -> p.deductionNoise() != null);
    }

    /**
     * Every cent of each couple's range against the split the search chooses: none lower than its tax by more than
     * the couple's margin ({@link PensionSplitSearch#margin}; {@link PensionSplitSearch#FALLBACK_MARGIN} where a piece
     * is a fallback one), and what it reports it may have missed where a fallback piece's search runs out;
     * and the tie rule, every cent before it in its piece at least its tax less a cent
     * and twice the noise (the least filed at most a cent under it, each cent there at least that less twice the noise),
     * but in a fallback piece, searched within its slope bound.
     */
    @Test
    void leastTaxKeepsItsPromiseOverEveryCentOfSmallRanges() {
        var couples = List.of(
                across("R1", R1),
                across("R2", R2),
                across("R3", R3),
                across("R4", R4),
                across("O1", O1),
                across("O3", O3),
                across("O4", O4),
                across("O5", O5),
                across("O7", O7),
                across("O8", O8),
                across("the s. 20(12) deduction", FOREIGN),
                across("the s. 20(12) deduction with dividends", FOREIGN_DIVIDENDS),
                across("the fallback", FOREIGN_CARRYOVER),
                across("no tax", NO_TAX),
                Couple.builder()
                        .name("a dip over the premium's ramp")
                        .giver(person(70, Money.of(2_000), lines().interestAndInvestmentIncome(Money.of(70_700)))
                                .build())
                        .receiver(person(60, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(71_500)))
                                .build())
                        .build());
        for (var couple : couples) {
            assertThePromise(couple);
        }
    }

    private void assertThePromise(Couple couple) {
        var pieces = pieces(couple);
        WorkingMoney noise = returns.lineNoise(couple.giver()).plus(returns.lineNoise(couple.receiver()));
        var chosen = pensionSplitSearch.lowest(
                pieces,
                noise,
                split -> PensionSplitSearch.CoupleTax.builder()
                        .tax(tax(couple, split))
                        .giverMinimumTax(T1Return.minimumTaxApplies(giversReturn(couple, split)))
                        .receiverMinimumTax(T1Return.minimumTaxApplies(receiversReturn(couple, split)))
                        .build());
        boolean unbounded = pieces.stream()
                .anyMatch(p -> p.fallback() != null && p.fallback().steepest() == null);
        assertThat(chosen.convergence().settled() || unbounded)
                .as(couple.name())
                .isTrue();
        WorkingMoney margin = PensionSplitSearch.margin(noise);
        WorkingMoney promised = pieces.stream().anyMatch(p -> p.fallback() != null)
                ? margin.max(PensionSplitSearch.FALLBACK_MARGIN.toWorking())
                : margin;
        WorkingMoney below = promised.plus(chosen.convergence().missed().toWorking());
        Money split = chosen.value();
        Money least = tax(couple, split);
        var piece = pieces.stream()
                .filter(p -> !split.isLessThan(p.low()) && !split.isGreaterThan(p.high()))
                .findFirst()
                .orElseThrow();
        WorkingMoney tieFloor =
                least.minus(Money.CENT).toWorking().minus(piece.noise(noise).times(2));
        Money max = T1032.maximumSplit(federal, couple.giver());
        for (Money s = Money.ZERO; !s.isGreaterThan(max); s = s.plus(Money.CENT)) {
            WorkingMoney at = tax(couple, s).toWorking();
            assertThat(at)
                    .as("%s: at %s, the split chosen %s", couple.name(), s, split)
                    .isGreaterThanOrEqualTo(least.toWorking().minus(below));
            if (piece.fallback() == null && !s.isLessThan(piece.low()) && s.isLessThan(split)) {
                assertThat(at)
                        .as("%s: at %s, left of the split chosen %s", couple.name(), s, split)
                        .isGreaterThanOrEqualTo(tieFloor);
            }
        }
    }

    /**
     * A couple-level change read from both returns ({@link PensionSplitPieces.CoupleChange}) cuts at the exact cent
     * where the two returns' net incomes meet ($50.00 split moving $100 apart to equal incomes).
     */
    @Test
    void coupleChangeCutsWhereBothReturnsLinesMeet() {
        var couple = Couple.builder()
                .name("equal incomes")
                .giver(person(70, Money.of(200), lines().interestAndInvestmentIncome(Money.of(20_000)))
                        .build())
                .receiver(person(66, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(20_100)))
                        .build())
                .build();
        var equalIncomes = PensionSplitPieces.CoupleChange.builder()
                .provision("equal net incomes")
                .line(c -> c.receiver().netIncome().minus(c.giver().netIncome()))
                .level(Money.ZERO)
                .build();
        var pieces = PensionSplitPieces.of(
                returns,
                federal,
                T1032.maximumSplit(federal, couple.giver()),
                s -> {
                    Money qualified = T1032.qualifiedSplit(federal, couple.giver(), s);
                    var giverIncome = T1032.withSplit(couple.giver(), s.negate(), qualified.negate());
                    var receiverIncome = T1032.withSplit(couple.receiver(), s, qualified);
                    return PensionSplitPieces.CoupleReturns.builder()
                            .giverIncome(giverIncome)
                            .giver(returns.of(giverIncome))
                            .receiverIncome(receiverIncome)
                            .receiver(returns.of(receiverIncome))
                            .build();
                },
                List.of(equalIncomes));
        assertThat(pieces.stream().skip(1).map(PensionSplitSearch.Piece::low)).contains(Money.of("50.00"));
    }

    // Hand-worked with-claims cuts (F1 to F6 and s. 20(12) with claims).

    private Function<Money, PensionSplitPieces.CoupleReturns> coupleFiled(
            TaxpayerIncome giver, TaxpayerIncome receiver, List<ClaimedDependant> dependants, HouseholdClaims.Way way) {
        var cache = new HashMap<Money, PensionSplitPieces.CoupleReturns>();
        return split -> cache.computeIfAbsent(split, s -> {
            Money qualified = T1032.qualifiedSplit(federal, giver, s);
            var incomes = new LinkedHashMap<PersonId, TaxpayerIncome>();
            incomes.put(ALEX, T1032.withSplit(giver, s.negate(), qualified.negate()));
            incomes.put(SAM, T1032.withSplit(receiver, s, qualified));
            var bg = householdClaims
                    .beforeGifts(returns, incomes, true, dependants, HouseholdClaims.SeparateReturns.NONE, way)
                    .orElseThrow();
            return PensionSplitPieces.CoupleReturns.builder()
                    .giverIncome(getRequired(bg.incomes(), ALEX))
                    .giver(getRequired(bg.taxes(), ALEX))
                    .receiverIncome(getRequired(bg.incomes(), SAM))
                    .receiver(getRequired(bg.taxes(), SAM))
                    .build();
        });
    }

    private List<PensionSplitSearch.Piece> piecesWithClaims(
            TaxpayerIncome giver, TaxpayerIncome receiver, List<ClaimedDependant> dependants, HouseholdClaims.Way way) {
        return PensionSplitPieces.ofWithClaims(
                returns,
                federal,
                PensionSplitPieces.CoupleIds.builder().giver(ALEX).receiver(SAM).build(),
                T1032.maximumSplit(federal, giver),
                dependants,
                coupleFiled(giver, receiver, dependants, way));
    }

    private void assertClaimCutAt(
            TaxpayerIncome giver,
            TaxpayerIncome receiver,
            List<ClaimedDependant> dependants,
            HouseholdClaims.Way way,
            Money cut,
            Predicate<PensionSplitPieces.CoupleReturns> past) {
        var filed = coupleFiled(giver, receiver, dependants, way);
        var pieces = PensionSplitPieces.ofWithClaims(
                returns,
                federal,
                PensionSplitPieces.CoupleIds.builder().giver(ALEX).receiver(SAM).build(),
                T1032.maximumSplit(federal, giver),
                dependants,
                filed);
        var cuts = pieces.stream().skip(1).map(PensionSplitSearch.Piece::low).toList();
        assertThat(cuts).contains(cut);
        assertThat(past.test(filed.apply(cut.minus(Money.CENT))))
                .as("a cent before %s", cut)
                .isFalse();
        assertThat(past.test(filed.apply(cut))).as("at %s", cut).isTrue();
    }

    private static HouseholdClaims.Way wayClaimingSpouse(PersonId claimant) {
        return HouseholdClaims.Way.builder()
                .spouseClaim(Set.of(claimant))
                .caregiverClaimedBy(Map.of())
                .disabilityClaimedBy(Map.of())
                .eligibleClaim(Map.of())
                .agreement(Map.of())
                .build();
    }

    private static final HouseholdClaims.Way WAY_NONE = HouseholdClaims.Way.builder()
            .spouseClaim(Set.of())
            .caregiverClaimedBy(Map.of())
            .disabilityClaimedBy(Map.of())
            .eligibleClaim(Map.of())
            .agreement(Map.of())
            .build();

    /** F1 (federal s. 118(1)(a)): BPA $16,452; Sam at $16,400 reaches $16,452.00 at split $52.00. */
    @Test
    void f1CutsWhereFederalSpouseAmountReachesNil() {
        var giver = withSupportsSpouse(PAST_THE_WORKERS_BENEFIT);
        var receiver = person(66, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(16_400)))
                .build();
        assertClaimCutAt(
                giver,
                receiver,
                List.of(),
                wayClaimingSpouse(ALEX),
                Money.of("52.00"),
                c -> c.giver().federalCredits().spouse().isZero());
    }

    /**
     * F1 (federal s. 118(1)(e), (d)): infirm spouse; line 30425 starts at $16,452 + $2,740 − $8,773 + $0.01 =
     * $10,419.01 (split $39.01 from $10,380), and reaches nil at $20,601 + $8,773 = $29,374.00 (split $44.00 from
     * $29,330).
     */
    @Test
    void f1CutsWhereInfirmSpouseCaregiverExcessStartsAndReachesNil() {
        var giver = withSupportsSpouse(PAST_THE_WORKERS_BENEFIT);
        var receiverAtStart = person(66, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(10_380)))
                .credits(TaxpayerIncome.Credits.NONE.toBuilder().infirm(true).build())
                .build();
        assertClaimCutAt(
                giver,
                receiverAtStart,
                List.of(),
                wayClaimingSpouse(ALEX),
                Money.of("39.01"),
                c -> c.giver().federalCredits().caregiverEligibleDependant().isPositive());
        var receiverAtNil = person(66, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(29_330)))
                .credits(TaxpayerIncome.Credits.NONE.toBuilder().infirm(true).build())
                .build();
        assertClaimCutAt(
                giver,
                receiverAtNil,
                List.of(),
                wayClaimingSpouse(ALEX),
                Money.of("44.00"),
                c -> c.giver().federalCredits().caregiverEligibleDependant().isZero());
    }

    /**
     * F1 (Ontario s. 9(3), (4)): Ontario spouse amount ($11,029 over $1,103) reaches nil at $12,132.00 (split $52.00
     * from $12,080); with an eligible dependant of net income $5,000, Ontario switches from spouse to eligible
     * dependant at $5,000.01 (split $40.01 from $4,960).
     */
    @Test
    void f1CutsWhereOntarioSpouseAmountReachesNilAndProvincialChoiceSwitches() {
        var giver = withSupportsSpouse(PAST_THE_WORKERS_BENEFIT);
        var receiverAtNil = person(66, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(12_080)))
                .build();
        assertClaimCutAt(
                giver,
                receiverAtNil,
                List.of(),
                wayClaimingSpouse(ALEX),
                Money.of("52.00"),
                c -> ((OntarioTaxAmounts) c.giver().provincial())
                        .credits()
                        .spouse()
                        .isZero());

        var giverWithChoice = giver.withStatus(giver.status().withUnmarriedBeforeUnion(true));
        var receiverAtSwitch = person(66, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(4_960)))
                .build();
        var child = ClaimedDependant.builder()
                .age(10)
                .type(PersonalTaxRequest.Dependant.Type.CHILD)
                .netIncome(Money.of(5_000))
                .claimants(Set.of(ALEX))
                .build();
        var wayClaimingEligible = HouseholdClaims.Way.builder()
                .spouseClaim(Set.of())
                .caregiverClaimedBy(Map.of())
                .disabilityClaimedBy(Map.of())
                .eligibleClaim(Map.of(ALEX, 0))
                .agreement(Map.of())
                .build();
        // Federally claiming eligible dependant ($7,132 Ontario) while entitled to spouse amount ($12,132 − S):
        // tie at S = $5,000.00 (split $40.00) switches Ontario from spouse to eligible dependant.
        assertClaimCutAt(
                giverWithChoice,
                receiverAtSwitch,
                List.of(child),
                wayClaimingEligible,
                Money.of("40.00"),
                c -> ((OntarioTaxAmounts) c.giver().provincial())
                        .credits()
                        .spouse()
                        .isZero());
    }

    /**
     * F2 (federal s. 118.8, Ontario s. 9(17) & s. 20(7), federal s. 118.81):
     * federal Schedule 2 ($9,208 age + $2,000 pension over $16,452 BPA = $27,660) reaches nil at split $50.00;
     * Ontario Schedule 2 ($1,796 pension + $10,494 disability over $12,989 BPA = $25,279) reaches nil and drops the
     * disabled spouse dependant at split $49.00; federal s. 118.81 tuition transfer ($5,000 over $16,452 BPA + $2,000
     * pension = $23,452) reaches nil at split $42.00.
     */
    @Test
    void f2CutsWhereTransfersAndTuitionTransferReachNilAndDisabledSpouseDrops() {
        // Federal Schedule 2 nil at $27,660.00 ($2,000 pension + $25,610 interest + $50.00 split).
        var receiverFedS2 = person(66, Money.of(2_000), lines().interestAndInvestmentIncome(Money.of(25_610)))
                .build();
        assertClaimCutAt(
                PAST_THE_WORKERS_BENEFIT,
                receiverFedS2,
                List.of(),
                WAY_NONE,
                Money.of("50.00"),
                c -> c.giver().federalCredits().transferFromSpouse().isZero());

        // Ontario Schedule 2 nil + spouseCandidate jump at $25,279.00 ($2,000 pension + $23,230 interest + $49.00
        // split).
        var receiverOnS2 = person(60, Money.of(2_000), lines().interestAndInvestmentIncome(Money.of(23_230)))
                .credits(
                        TaxpayerIncome.Credits.NONE.toBuilder().disability(true).build())
                .build();
        assertClaimCutAt(
                PAST_THE_WORKERS_BENEFIT,
                receiverOnS2,
                List.of(),
                WAY_NONE,
                Money.of("49.00"),
                c -> ((OntarioTaxAmounts) c.giver().provincial())
                                .credits()
                                .transferFromSpouse()
                                .isZero()
                        && c.giverIncome()
                                .claims()
                                .provincialDependants()
                                .at(c.giver().netIncome())
                                .isEmpty());

        // Federal s. 118.81 tuition transfer nil at $23,452.00 ($2,000 pension + $21,410 interest + $42.00 split).
        var receiverTuition = person(60, Money.of(2_000), lines().interestAndInvestmentIncome(Money.of(21_410)))
                .tuition(TaxpayerIncome.Tuition.NONE.toBuilder()
                        .fees(Money.of(8_000))
                        .designated(Money.of(5_000))
                        .build())
                .build();
        assertClaimCutAt(
                PAST_THE_WORKERS_BENEFIT,
                receiverTuition,
                List.of(),
                WAY_NONE,
                Money.of("42.00"),
                c -> c.receiver().schedule11() != null
                        && c.receiver().schedule11().transferred().isZero());
    }

    /**
     * F3 (federal s. 118.2(1), Ontario s. 9(20)): 3% of net income reaches the federal $2,890 cap at $96,333.17 (split
     * $43.17 from $96,290), the Ontario $2,940 cap at $97,999.84 (split $49.84 from $97,950), and $1,500 expenses at
     * $49,999.84 (split $49.84 from $49,950).
     */
    @Test
    void f3CutsWhereMedicalExpenseThresholdsReachCapOrExpenses() {
        var medical5k = List.of(PersonalTaxRequest.MedicalExpense.builder()
                .payerId(SAM)
                .amount(Money.of(5_000))
                .build());
        var receiverFedCap = person(60, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(96_290)))
                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                        .medicalExpenses(medical5k)
                        .build())
                .build();
        assertClaimCutAt(
                PAST_THE_WORKERS_BENEFIT,
                receiverFedCap,
                List.of(),
                WAY_NONE,
                Money.of("43.17"),
                c -> c.receiver().federalCredits().medicalExpenses().equals(Money.of(2_110)));

        var receiverOnCap = person(60, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(97_950)))
                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                        .medicalExpenses(medical5k)
                        .build())
                .build();
        assertClaimCutAt(
                PAST_THE_WORKERS_BENEFIT,
                receiverOnCap,
                List.of(),
                WAY_NONE,
                Money.of("49.84"),
                c -> ((OntarioTaxAmounts) c.receiver().provincial())
                        .credits()
                        .medicalExpenses()
                        .equals(Money.of(2_060)));

        var receiverAtNil = person(60, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(49_950)))
                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                .payerId(SAM)
                                .amount(Money.of(1_500))
                                .build()))
                        .build())
                .build();
        assertClaimCutAt(
                PAST_THE_WORKERS_BENEFIT,
                receiverAtNil,
                List.of(),
                WAY_NONE,
                Money.of("49.84"),
                c -> c.receiver().federalCredits().medicalExpenses().isZero());
    }

    /**
     * F4 (federal s. 118(11)): 2026 threshold $8,193.22 ($58,523 × 14%), top-up rate 7.14% ($0.01 from $8,193.30,
     * credits $58,523.54). Sam with $16,452 BPA + $2,000 pension + $40,973 medical crosses from $0.01 to $0.00 at
     * net income $30,048.84 (3% = $901.47, allowable = $40,071.53), split $48.84 from $30,000.
     */
    @Test
    void f4CutsWhereFederalTopUpCreditCrossesThreshold() {
        var receiver = person(60, Money.of(2_000), lines().interestAndInvestmentIncome(Money.of(28_000)))
                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                .payerId(SAM)
                                .amount(Money.of(40_973))
                                .build()))
                        .build())
                .build();
        assertClaimCutAt(
                PAST_THE_WORKERS_BENEFIT,
                receiver,
                List.of(),
                WAY_NONE,
                Money.of("48.84"),
                c -> c.receiver().federalTopUpCredit().isZero());
    }

    /**
     * F5 (Ontario s. 20(2)): equal net incomes isolate a 1-cent piece [$50.00, $50.00] where neither spouse counts the
     * child, cutting at $50.00 and $50.01.
     */
    @Test
    void f5CutsAtBothSidesOfEqualNetIncomesForProvincialDependants() {
        var giver = person(70, Money.of(200), lines().interestAndInvestmentIncome(Money.of(20_000)))
                .build();
        var receiver = person(66, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(20_100)))
                .build();
        var child = ClaimedDependant.builder()
                .age(10)
                .type(PersonalTaxRequest.Dependant.Type.CHILD)
                .netIncome(Money.ZERO)
                .claimants(Set.of(ALEX, SAM))
                .build();
        assertClaimCutAt(
                giver,
                receiver,
                List.of(child),
                WAY_NONE,
                Money.of("50.00"),
                c -> c.giverIncome()
                        .claims()
                        .provincialDependants()
                        .at(c.giver().netIncome())
                        .isEmpty());
        assertClaimCutAt(
                giver,
                receiver,
                List.of(child),
                WAY_NONE,
                Money.of("50.01"),
                c -> !c.receiverIncome()
                        .claims()
                        .provincialDependants()
                        .at(c.receiver().netIncome())
                        .isEmpty());
    }

    /**
     * F6 (Ontario s. 21.1(3.1)): LIFT family test; $10,000 employment income gives D = $505.00, 5% reaches $505.00 at
     * $10,099.90 over $65,000 ($75,099.90). With Sam's adjusted income floored at nil ($10,000 employment less $10,050
     * carrying charges) and Alex at $75,130, family adjusted income drops to $75,099.89 (LIFT = $0.01) at split $30.11.
     */
    @Test
    void f6CutsWhereOntarioLiftFamilyTestReachesNil() {
        var giver = person(70, Money.of(200), lines().interestAndInvestmentIncome(Money.of(74_930)))
                .build();
        var receiver = person(60, Money.ZERO, lines().employmentIncome(Money.of(10_000)))
                .deductions(TaxpayerIncome.Deductions.NONE.toBuilder()
                        .carryingCharges(Money.of(10_050))
                        .build())
                .build();
        var ontario = (OntarioTaxTables) provincialTaxes.get(Province.ON).tables(YEAR, INFLATION);
        assertClaimCutAt(
                giver,
                receiver,
                List.of(),
                WAY_NONE,
                Money.of("30.11"),
                c -> OntarioLiftCredit.credit(
                                ontario, c.receiverIncome(), c.receiver().adjustedIncome())
                        .isPositive());
    }

    /**
     * On a s. 20(12) piece with claims, convexity holds where every claim is fixed across the piece (medical above the
     * 3% cap); a moving claim (medical below the cap, or an active spouse amount) falls back with a derived slope bound
     * strictly above 1 when cross-return claims are active.
     */
    @Test
    void aDeductionsPieceWithClaimsFallsBackWhenClaimsMove() {
        var foreignMedical5k = List.of(PersonalTaxRequest.MedicalExpense.builder()
                .payerId(SAM)
                .amount(Money.of(5_000))
                .build());
        var foreignFixed = withOwnPension(FOREIGN).toBuilder()
                .lines(withOwnPension(FOREIGN).lines().toBuilder()
                        .interestAndInvestmentIncome(Money.of(100_000))
                        .build())
                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                        .medicalExpenses(foreignMedical5k)
                        .build())
                .build();
        var fixedPieces = piecesWithClaims(PAST_THE_WORKERS_BENEFIT, foreignFixed, List.of(), WAY_NONE);
        assertThat(fixedPieces).allMatch(p -> p.fallback() == null);
        assertThat(fixedPieces).anyMatch(p -> p.deductionNoise() != null);

        var foreignMovingMedical = withOwnPension(FOREIGN).toBuilder()
                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                        .medicalExpenses(foreignMedical5k)
                        .build())
                .build();
        var movingPieces = piecesWithClaims(PAST_THE_WORKERS_BENEFIT, foreignMovingMedical, List.of(), WAY_NONE);
        assertThat(movingPieces).anyMatch(p -> p.fallback() != null);

        // Active spouse amount on a deducting piece adds the cross-return credit slope to the fallback bound (> 1).
        var lowGiver = person(70, Money.of(200), lines().interestAndInvestmentIncome(Money.of(10_000)))
                .build();
        var receiverClaimingSpouse = withOwnPension(FOREIGN).toBuilder()
                .lines(withOwnPension(FOREIGN).lines().toBuilder()
                        .interestAndInvestmentIncome(Money.of(50_000))
                        .build())
                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                        .supportsSpouse(true)
                        .build())
                .build();
        var spousePieces = piecesWithClaims(lowGiver, receiverClaimingSpouse, List.of(), wayClaimingSpouse(SAM));
        assertThat(spousePieces).anySatisfy(p -> {
            assertThat(p.fallback()).isNotNull();
            assertThat(p.fallback().steepest()).isGreaterThan(BigDecimal.ONE);
        });
    }

    private static TaxpayerIncome withSupportsSpouse(TaxpayerIncome income) {
        return income.toBuilder()
                .credits(income.credits().toBuilder().supportsSpouse(true).build())
                .build();
    }

    @Builder
    private record ClaimCouple(
            String name, TaxpayerIncome giver, TaxpayerIncome receiver, List<ClaimedDependant> dependants) {}

    /**
     * Every cent of small ranges with household claims (F1 to F6, multi-way claiming, and s. 20(12) with fixed, moving
     * pension, and fallback claims) against {@code PensionSplitting.LEAST_TAX}'s chosen split: no cent under any way
     * leaves less tax before ungiven gifts (less CWB) by more than the couple's with-claims margin (or {@link
     * PensionSplitSearch#FALLBACK_MARGIN} when a piece falls back).
     */
    @Test
    void leastTaxWithClaimsKeepsItsPromiseOverEveryCentOfSmallRanges() {
        var childBoth = ClaimedDependant.builder()
                .age(10)
                .type(PersonalTaxRequest.Dependant.Type.CHILD)
                .netIncome(Money.ZERO)
                .claimants(Set.of(ALEX, SAM))
                .build();
        var childEligible = ClaimedDependant.builder()
                .age(10)
                .type(PersonalTaxRequest.Dependant.Type.CHILD)
                .netIncome(Money.of(5_000))
                .claimants(Set.of(ALEX))
                .build();
        var medical5k = List.of(PersonalTaxRequest.MedicalExpense.builder()
                .payerId(SAM)
                .amount(Money.of(5_000))
                .build());
        var cases = List.of(
                ClaimCouple.builder()
                        .name("F1 spouse amount nil")
                        .giver(withSupportsSpouse(PAST_THE_WORKERS_BENEFIT))
                        .receiver(person(66, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(16_400)))
                                .build())
                        .dependants(List.of())
                        .build(),
                ClaimCouple.builder()
                        .name("F1 infirm spouse caregiver start")
                        .giver(withSupportsSpouse(PAST_THE_WORKERS_BENEFIT))
                        .receiver(person(66, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(10_380)))
                                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                                        .infirm(true)
                                        .build())
                                .build())
                        .dependants(List.of())
                        .build(),
                ClaimCouple.builder()
                        .name("F1 Ontario provincial choice switch")
                        .giver(withSupportsSpouse(PAST_THE_WORKERS_BENEFIT).toBuilder()
                                .status(TaxpayerIncome.Status.NONE.toBuilder()
                                        .unmarriedBeforeUnion(true)
                                        .build())
                                .build())
                        .receiver(person(66, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(4_960)))
                                .build())
                        .dependants(List.of(childEligible))
                        .build(),
                ClaimCouple.builder()
                        .name("F2 federal Schedule 2 nil")
                        .giver(PAST_THE_WORKERS_BENEFIT)
                        .receiver(person(66, Money.of(2_000), lines().interestAndInvestmentIncome(Money.of(25_610)))
                                .build())
                        .dependants(List.of())
                        .build(),
                ClaimCouple.builder()
                        .name("F2 disabled spouse dependant jump")
                        .giver(PAST_THE_WORKERS_BENEFIT)
                        .receiver(person(60, Money.of(2_000), lines().interestAndInvestmentIncome(Money.of(23_230)))
                                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                                        .disability(true)
                                        .build())
                                .build())
                        .dependants(List.of())
                        .build(),
                ClaimCouple.builder()
                        .name("F2 s. 118.81 tuition transfer nil")
                        .giver(PAST_THE_WORKERS_BENEFIT)
                        .receiver(person(60, Money.of(2_000), lines().interestAndInvestmentIncome(Money.of(21_410)))
                                .tuition(TaxpayerIncome.Tuition.NONE.toBuilder()
                                        .fees(Money.of(8_000))
                                        .designated(Money.of(5_000))
                                        .build())
                                .build())
                        .dependants(List.of())
                        .build(),
                ClaimCouple.builder()
                        .name("F3 medical expense cap")
                        .giver(PAST_THE_WORKERS_BENEFIT)
                        .receiver(person(60, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(96_290)))
                                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                                        .medicalExpenses(medical5k)
                                        .build())
                                .build())
                        .dependants(List.of())
                        .build(),
                ClaimCouple.builder()
                        .name("F4 federal top-up credit")
                        .giver(PAST_THE_WORKERS_BENEFIT)
                        .receiver(person(60, Money.of(2_000), lines().interestAndInvestmentIncome(Money.of(28_000)))
                                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                                .payerId(SAM)
                                                .amount(Money.of(40_973))
                                                .build()))
                                        .build())
                                .build())
                        .dependants(List.of())
                        .build(),
                ClaimCouple.builder()
                        .name("F5 equal net incomes jump")
                        .giver(person(70, Money.of(200), lines().interestAndInvestmentIncome(Money.of(20_000)))
                                .build())
                        .receiver(person(66, Money.ZERO, lines().interestAndInvestmentIncome(Money.of(20_100)))
                                .build())
                        .dependants(List.of(childBoth))
                        .build(),
                ClaimCouple.builder()
                        .name("F6 LIFT family test")
                        .giver(person(70, Money.of(200), lines().interestAndInvestmentIncome(Money.of(74_930)))
                                .build())
                        .receiver(person(60, Money.ZERO, lines().employmentIncome(Money.of(10_000)))
                                .deductions(TaxpayerIncome.Deductions.NONE.toBuilder()
                                        .carryingCharges(Money.of(10_050))
                                        .build())
                                .build())
                        .dependants(List.of())
                        .build(),
                ClaimCouple.builder()
                        .name("s. 20(12) fixed medical above cap")
                        .giver(PAST_THE_WORKERS_BENEFIT)
                        .receiver(withOwnPension(FOREIGN).toBuilder()
                                .lines(withOwnPension(FOREIGN).lines().toBuilder()
                                        .interestAndInvestmentIncome(Money.of(100_000))
                                        .build())
                                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                                        .medicalExpenses(medical5k)
                                        .build())
                                .build())
                        .dependants(List.of())
                        .build(),
                ClaimCouple.builder()
                        .name("s. 20(12) moving pension amount")
                        .giver(PAST_THE_WORKERS_BENEFIT)
                        .receiver(FOREIGN)
                        .dependants(List.of())
                        .build(),
                ClaimCouple.builder()
                        .name("s. 20(12) fallback with moving medical")
                        .giver(PAST_THE_WORKERS_BENEFIT)
                        .receiver(withOwnPension(FOREIGN).toBuilder()
                                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                                        .medicalExpenses(medical5k)
                                        .build())
                                .build())
                        .dependants(List.of())
                        .build());

        for (var each : cases) {
            var incomes = new LinkedHashMap<PersonId, TaxpayerIncome>();
            incomes.put(ALEX, each.giver());
            incomes.put(SAM, each.receiver());
            var chosen = personalTaxEngine.householdReturns(PersonalTaxEngine.HouseholdYear.builder()
                    .year(YEAR)
                    .incomes(incomes)
                    .policy(PersonalTaxPolicy.builder()
                            .pensionSplit(PensionSplitting.LEAST_TAX)
                            .build())
                    .couple(true)
                    .donations(Money.ZERO)
                    .dependants(each.dependants())
                    .inflation(INFLATION)
                    .build());
            Money chosenTax = householdTaxLessCwb(chosen);
            Money max = T1032.maximumSplit(federal, each.giver());
            WorkingMoney noise =
                    returns.lineNoiseWithClaims(each.giver()).plus(returns.lineNoiseWithClaims(each.receiver()));
            WorkingMoney margin = PensionSplitSearch.margin(noise);
            boolean hasFallback = each.name().contains("fallback");
            WorkingMoney allowed = hasFallback ? margin.max(PensionSplitSearch.FALLBACK_MARGIN.toWorking()) : margin;
            for (Money s = Money.ZERO; !s.isGreaterThan(max); s = s.plus(Money.CENT)) {
                var explicit = new LinkedHashMap<PersonId, TaxpayerIncome>();
                explicit.put(
                        ALEX,
                        each.giver().withElections(each.giver().elections().withSplitPensionAmount(s)));
                explicit.put(
                        SAM,
                        each.receiver()
                                .withElections(each.receiver().elections().withSplitPensionAmount(Money.ZERO)));
                var at = personalTaxEngine.householdReturns(PersonalTaxEngine.HouseholdYear.builder()
                        .year(YEAR)
                        .incomes(explicit)
                        .policy(PersonalTaxPolicy.builder()
                                .pensionSplit(PensionSplitting.LEAST_TAX)
                                .build())
                        .couple(true)
                        .donations(Money.ZERO)
                        .dependants(each.dependants())
                        .inflation(INFLATION)
                        .build());
                Money atTax = householdTaxLessCwb(at);
                assertThat(atTax.toWorking())
                        .as(
                                "%s: at %s (chosen split %s)",
                                each.name(),
                                s,
                                getRequired(chosen.taxes(), ALEX).splitPensionDeduction())
                        .isGreaterThanOrEqualTo(chosenTax.toWorking().minus(allowed));
            }
        }
    }

    /**
     * The eighty couples measured in the design (2026, Ontario): a 70-year-old with $12,000, $30,000, $60,000 or
     * $100,000 of RRIF payments and a 66-year-old spouse with $0, $8,000, $20,000 or $45,000 of interest; plain, with
     * {@code supportsSpouse}, with $6,000 of medical expenses, with $5,000 of gifts, and with all three. Across 81
     * elected splits, {@code LEAST_TAX} stays within the with-claims margin ($1.38) on the tax before ungiven gifts
     * (and on total tax itself whenever there are no ungiven gifts).
     */
    @Test
    void theEightyMeasuredCouplesAreWithinMargin() {
        Money[] rrifs = {Money.of(12_000), Money.of(30_000), Money.of(60_000), Money.of(100_000)};
        Money[] interests = {Money.ZERO, Money.of(8_000), Money.of(20_000), Money.of(45_000)};
        Money margin = personalTaxCalculator.pensionSplitMargin(Province.ON, Province.ON);
        for (var rrif : rrifs) {
            for (var interest : interests) {
                for (int variant = 0; variant < 5; variant++) {
                    boolean supportsSpouse = variant == 1 || variant == 4;
                    boolean medical = variant == 2 || variant == 4;
                    boolean gifts = variant == 3 || variant == 4;
                    var request = measuredRequest(rrif, interest, supportsSpouse, medical, gifts, null);
                    var chosen = personalTaxCalculator.calculate(request);
                    // Objective is tax before ungiven gifts: compare on the same couple without ungiven gifts,
                    // and for non-gift variants also directly on total tax.
                    var chosenObj = gifts
                            ? personalTaxCalculator.calculate(measuredRequest(
                                    rrif,
                                    interest,
                                    supportsSpouse,
                                    medical,
                                    false,
                                    getRequired(chosen.people(), ALEX).tax().splitPensionDeduction()))
                            : chosen;
                    Money chosenTax = chosenObj.totalTax();
                    Money maxSplit = rrif.times(Rate.of("0.5")).toMoney(Money.CENT, RoundingMode.HALF_UP);
                    for (int step = 0; step <= 80; step++) {
                        Money split = maxSplit.times(BigDecimal.valueOf(step))
                                .dividedBy(BigDecimal.valueOf(80))
                                .toMoney(Money.CENT, RoundingMode.HALF_UP);
                        var at = personalTaxCalculator.calculate(
                                measuredRequest(rrif, interest, supportsSpouse, medical, false, split));
                        assertThat(at.totalTax())
                                .as(
                                        "rrif=%s interest=%s variant=%d split=%s (chosen=%s)",
                                        rrif,
                                        interest,
                                        variant,
                                        split,
                                        getRequired(chosen.people(), ALEX).tax().splitPensionDeduction())
                                .isGreaterThanOrEqualTo(chosenTax.minus(margin));
                    }
                }
            }
        }
    }

    private static PersonalTaxRequest measuredRequest(
            Money rrif,
            Money interest,
            boolean supportsSpouse,
            boolean medical,
            boolean gifts,
            @Nullable Money explicitSplit) {
        var alexBuilder = PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .name("Alex")
                .age(70)
                .province(Province.ON)
                .rrifPayments(rrif)
                .supportsSpouse(supportsSpouse);
        if (medical) {
            alexBuilder.medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                    .payerId(ALEX)
                    .amount(Money.of(6_000))
                    .build()));
        }
        if (explicitSplit != null) {
            alexBuilder.t1032(PersonalTaxRequest.PensionSplitElection.builder()
                    .splitPensionAmount(explicitSplit)
                    .build());
        }
        var samBuilder = PersonalTaxRequest.Taxpayer.builder()
                .id(SAM)
                .name("Sam")
                .age(66)
                .province(Province.ON)
                .interestAndInvestmentIncome(interest);
        if (explicitSplit != null) {
            samBuilder.t1032(PersonalTaxRequest.PensionSplitElection.builder()
                    .splitPensionAmount(Money.ZERO)
                    .build());
        }
        return PersonalTaxRequest.builder()
                .year(YEAR)
                .donations(gifts ? Money.of(5_000) : Money.ZERO)
                .people(List.of(alexBuilder.build(), samBuilder.build()))
                .build();
    }

    private static Money householdTaxLessCwb(PersonalTaxEngine.Household household) {
        Money workersBenefit = household.taxes().values().stream()
                .map(t -> Optional.ofNullable(t.workersBenefit()).orElse(Money.ZERO))
                .collect(Money.summing());
        return DefaultPersonalTaxEngine.householdTax(household).minus(workersBenefit);
    }

    private Money tax(Couple couple, Money split) {
        return ElectingPersonalTaxEngine.householdTotal(
                returns,
                federal,
                HouseholdClaims.Couple.builder()
                        .giverId(ALEX)
                        .giver(couple.giver())
                        .receiverId(SAM)
                        .receiver(couple.receiver())
                        .build(),
                List.of(),
                split);
    }
}
