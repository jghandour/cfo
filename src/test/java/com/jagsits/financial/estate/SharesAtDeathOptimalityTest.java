package com.jagsits.financial.estate;

import static com.jagsits.financial.estate.SharesAtDeathTestUtils.corporation;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.holding;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.pipelineNoteLimit;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.plainWindUpOf;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.stored;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.withHolding;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.specification.Generators;
import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.property.*;
import com.jagsits.financial.corporate.tax.CorporateInvestmentIncome;
import com.jagsits.financial.corporate.tax.CorporateLifeInsurance;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.NotionalAccounts;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Estate;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaim;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaimShare;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.IntStream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Optimality tests for shares at death's 50% solution capital dividend search ({@code Optimum.highest}) on the engine
 * alone: no candidate near the chosen cent (or drawn across the range) leaves the heirs more, plus the regression cases
 * where the search {@code Optimum} replaced missed a hump or threw on a curve or step.
 */
class SharesAtDeathOptimalityTest implements WithAssertions {

    static final int WITHIN_CENTS = 500;

    private static final PersonId PERSON = PersonId.of("person");
    private static final PersonId SPOUSE = PersonId.of("spouse");
    private static final CorporationId CORP = CorporationId.of("corporation");
    private static final CorporationId PIPELINE_CORP = CorporationId.of("pipeline");

    private static final int EVERY_CENT_WITHIN = 10;

    private static final Money ALL_CENTS_UP_TO = Money.DOLLAR;

    /** Every whole cent within $5 either side, the regression examples' window. */
    private static final List<Integer> EVERY_OFFSET =
            IntStream.rangeClosed(-WITHIN_CENTS, WITHIN_CENTS).boxed().toList();

    /**
     * The engine's 50% solution search (including partial {@code payoutShare} and {@code fixedClaim} cases): ten drawn
     * line 100s from nil to the plain wind-up's capital dividend, every whole cent within 10 cents of the chosen line
     * 100 and twenty drawn within $5 of it (every whole cent when the range is $1 or less) leave the heirs no more than
     * what the search chose by more than the convention's band. Each candidate is a whole engine run, the value at
     * death reworked in each, so the window past 10 cents is drawn, not walked: across the tries it reaches every cent
     * of it.
     */
    @Property(tries = Tries.NORMAL)
    void noCapitalDividendLeavesMore(
            @ForAll("cases") SharesAtDeathRequest c,
            @ForAll("fractions") List<BigDecimal> fractions,
            @ForAll("offsets") List<Integer> offsets) {
        var response = calculateChecked(c);
        var plain = requireNonNull(response.corporations().get(CORP)).getWindUp();
        Assume.that(plain.fundsDistributed().isPositive()
                && plain.fundsDistributed().minus(plain.paidUpCapitalReturned()).isPositive());
        var window = new ArrayList<Integer>(offsets);
        IntStream.rangeClosed(-EVERY_CENT_WITHIN, EVERY_CENT_WITHIN).forEach(window::add);
        assertOptimalWithinFiveDollars(c, response, fractions, window, List.of());
    }

    /**
     * The engine's {@code pipelineNote} ({@code MOST_TO_ESTATE}) search: ten drawn notes across {@code [0, min(E,
     * FMV)]}, every whole cent within 10 cents of the chosen note and twenty drawn within $5 of it (every whole cent
     * when the limit is $1 or less) leave the heirs no more than what the search chose. A tenth of the usual tries:
     * each runs the search and some fifty notes given, about 5 s a case.
     */
    @Property(tries = Tries.NORMAL / 10)
    void noNoteLeavesMore(
            @ForAll("pipelineCases") SharesAtDeathRequest c,
            @ForAll("fractions") List<BigDecimal> fractions,
            @ForAll("offsets") List<Integer> offsets) {
        var window = new ArrayList<Integer>(offsets);
        IntStream.rangeClosed(-EVERY_CENT_WITHIN, EVERY_CENT_WITHIN).forEach(window::add);
        assertNoteOptimalWithinFiveDollars(c, fractions, window, List.of());
    }

    /**
     * The engine's pipeline route ({@code propertyDistributed}, s. 88(1)(a)) left out: the route chosen leaves the
     * heirs no less than either route given, the note searched each way ({@code MOST_TO_ESTATE}). NewCo's paid-up
     * capital is nil, so neither route's note is held below its limit by it. A tenth of the usual tries: each runs
     * three note searches.
     */
    @Property(tries = Tries.NORMAL / 10)
    void noRouteLeavesMore(@ForAll("pipelineCases") SharesAtDeathRequest c) {
        var left = withHolding(
                c,
                h -> h.toBuilder()
                        .way(SharesAtDeath.Way.PIPELINE)
                        .pipeline(h.findPipeline().orElseThrow().toBuilder()
                                .note(null)
                                .paidUpCapital(Money.ZERO)
                                .propertyDistributed(null)
                                .build())
                        .build());
        Money chosen = toHeirs(SharesAtDeathTestUtils.calculate(left), SharesAtDeath.Way.PIPELINE);
        for (boolean route : List.of(false, true)) {
            var fixed = withHolding(
                    left, h -> h.withPipeline(h.findPipeline().orElseThrow().withPropertyDistributed(route)));
            Money heirs = toHeirs(SharesAtDeathTestUtils.calculate(fixed), SharesAtDeath.Way.PIPELINE);
            assertThat(chosen)
                    .as("the chosen route against propertyDistributed %s", route)
                    .isGreaterThanOrEqualTo(heirs);
        }
    }

    /**
     * The full check's case (seed 3880092532053012358, try 1; {@code pipeline-note-derived-cents.json}): a 56%
     * subsidiary, its refund $20,266, wound up into OpCo, wound up into NewCo on the route. NewCo's payout, its refund
     * in whole dollars, is one of two a dollar apart at a note of $1,029,881.18 to $1,029,881.39 and one alone at the
     * cents either side: there the subsidiary's dollar more, NewCo settled again on it from its smaller paying no less,
     * is kept (the convention), and NewCo pays $0.44 less than at the notes either side. The search had filed
     * $1,029,879.87 and $1,029,881.86, which agree, and derived NewCo's wind-up at $1,029,881.20 from them, $0.44 more
     * than its filing: a wind-up is now derived only where no other corporation has a refund. The heirs' amounts at the
     * three notes are 2027's tables' (2026-12-16), about $0.40 less inside the range than either side as before.
     */
    @Test
    void aNoteIsFiledWhereAnotherCorporationsRefundCanTurnItsPayout() throws IOException {
        var searched = stored("pipeline-note-derived-cents.json");
        var window = new ArrayList<Integer>();
        IntStream.rangeClosed(-EVERY_CENT_WITHIN, EVERY_CENT_WITHIN).forEach(window::add);
        assertNoteOptimalWithinFiveDollars(
                searched, List.of(), window, List.of(Money.of("1029881.18"), Money.of("1029881.39")));
        for (var at : List.of(
                List.of("1029881.17", "1980757.15"),
                List.of("1029881.20", "1980756.75"),
                List.of("1029881.40", "1980757.18"))) {
            var given = withHolding(
                    searched,
                    h -> h.toBuilder()
                            .fiftyPercentSolutionCapitalDividend(Money.ZERO)
                            .pipeline(h.findPipeline().orElseThrow().withNote(Money.of(at.get(0))))
                            .build());
            assertThat(toHeirs(SharesAtDeathTestUtils.calculate(given), SharesAtDeath.Way.PIPELINE))
                    .as("at %s", at.get(0))
                    .isEqualTo(Money.of(at.get(1)));
        }
    }

    /**
     * When NewCo would recover OpCo's non-eligible RDTOH only if enough cash remains past the promissory note to pay a
     * taxable dividend, {@code MOST_TO_ESTATE} cuts the note below hard cost to hit the optimal RDTOH refund tooth and
     * leaves more to heirs than issuing the full note.
     */
    @Test
    void pipelineNoteCutsBelowHardCostToRecoverRdtoh() {
        LocalDate death = LocalDate.parse("2026-06-30");
        var opCo = corporation(
                death.plusDays(1),
                List.of(
                        new BigDecimal("50000.00"),
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        new BigDecimal("100.00"),
                        BigDecimal.ZERO,
                        new BigDecimal("10000.00"),
                        BigDecimal.ZERO,
                        BigDecimal.ZERO));
        var c = SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .windUpYear(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .couple(false)
                        .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                .id(PERSON)
                                .age(70)
                                .otherIncome(Money.ZERO)
                                .dateOfDeath(death)
                                .build()))
                        .build())
                .corporations(List.of(opCo))
                .holdings(List.of(Holding.builder()
                        .holderId(PERSON)
                        .corporationId(CORP)
                        .way(SharesAtDeath.Way.PIPELINE)
                        .sharesAdjustedCostBase(Money.of("100.00"))
                        .pipeline(Holding.Pipeline.builder()
                                .purchaserCorporationId(PIPELINE_CORP)
                                .distributedOnWindingUp(false)
                                .propertyDistributed(false)
                                .note(null)
                                .paidUpCapital(Money.ZERO)
                                .valuationDayExcess(Money.ZERO)
                                .capitalGainsDeductionClaimed(Money.ZERO)
                                .outlaysAndExpenses(Money.ZERO)
                                .build())
                        .build()))
                .estates(List.of(Estate.builder()
                        .deceasedId(PERSON)
                        .otherIncome(Money.ZERO)
                        .build()))
                .build();
        var response = calculateChecked(c);
        Money chosen = pipelineNote(response);
        Money limit = pipelineNoteLimit(response);
        assertThat(chosen).isLessThan(limit);
        Money fullHeirs = toHeirs(
                SharesAtDeathTestUtils.calculate(withHolding(
                        c, h -> h.withPipeline(h.findPipeline().orElseThrow().withNote(limit)))),
                SharesAtDeath.Way.PIPELINE);
        Money best = toHeirs(response, SharesAtDeath.Way.PIPELINE);
        assertThat(best).isGreaterThan(fullHeirs);
        assertNoteOptimalWithinFiveDollars(c, List.of(), EVERY_OFFSET, List.of(Money.ZERO, limit));
    }

    /**
     * Regression (seed 1825131091971120018): a hump past a crossing narrower than a $1 slope step ($137.95). Every
     * whole cent within $5 of the chosen line 100 leaves the heirs no more, and the search lands on the hump near
     * $137.95 (never settling at $0 or the opposite end).
     */
    @Test
    void theMostToTheHeirsInAHumpPastACrossing() {
        LocalDate death = LocalDate.parse("2026-02-28");
        var held = corporation(
                death.plusDays(1),
                List.of(
                        new BigDecimal("1.46"),
                        new BigDecimal("0.22"),
                        new BigDecimal("437.87"),
                        BigDecimal.ZERO,
                        new BigDecimal("12.6"),
                        BigDecimal.ZERO,
                        new BigDecimal("43.0"),
                        new BigDecimal("13936.7"),
                        new BigDecimal("84.48"),
                        new BigDecimal("0.02"),
                        new BigDecimal("0.44"),
                        BigDecimal.ZERO));
        var windUp = held.getWindUp();
        held = held.toBuilder()
                .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                        .date(death)
                        .proceeds(Money.of("149.20"))
                        .adjustedCostBasis(Money.of("125.32"))
                        .build()))
                .windUp(windUp.withCash(windUp.getCash().plus(Money.of("149.20"))))
                .build();
        var c = SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .windUpYear(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .couple(true)
                        .people(List.of(
                                PersonalTaxRequest.Taxpayer.builder()
                                        .id(PERSON)
                                        .age(18)
                                        .otherIncome(Money.ZERO)
                                        .sharesGainOrLoss(Money.of("528.10"))
                                        .dateOfDeath(death)
                                        .build(),
                                PersonalTaxRequest.Taxpayer.builder()
                                        .id(SPOUSE)
                                        .age(22)
                                        .otherIncome(Money.of("0.03"))
                                        .build()))
                        .build())
                .corporations(List.of(held))
                .holdings(List.of(Holding.builder()
                        .holderId(PERSON)
                        .corporationId(CORP)
                        .way(SharesAtDeath.Way.FIFTY_PERCENT_SOLUTION)
                        .sharesFairMarketValue(Money.of("7.46"))
                        .sharesAdjustedCostBase(Money.ZERO)
                        .build()))
                .estates(List.of(Estate.builder()
                        .deceasedId(PERSON)
                        .otherIncome(Money.of("0.39"))
                        .build()))
                .build();
        Money chosen = assertOptimalWithinFiveDollars(
                c, calculateChecked(c), List.of(), EVERY_OFFSET, List.of(Money.ZERO, Money.of("137.95")));
        assertThat(chosen).isBetween(Money.of("136.00"), Money.of("140.00"));
    }

    /**
     * Regression (seed 5670141382046364379): real shares-at-death case with $223,994.39 of investments against $88.32
     * ACB and a $19,999.99 fixed claim, curved either side of its kinks because each class's share of the capital
     * dividend moves with the dividend refund (where the search {@code Optimum} replaced threw at 50,000 evaluations).
     */
    @Test
    void curvedBetweenKinksDoesNotThrowAndFindsTheMost() {
        LocalDate death = LocalDate.parse("2034-01-16");
        var held = corporation(
                death.plusDays(1),
                List.of(
                        new BigDecimal("0.01"),
                        new BigDecimal("223994.39"),
                        new BigDecimal("88.32"),
                        new BigDecimal("718164.8"),
                        BigDecimal.ZERO,
                        new BigDecimal("0.3"),
                        new BigDecimal("8.5"),
                        BigDecimal.ZERO));
        var windUp = held.getWindUp();
        held = held.toBuilder()
                .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                        .date(death)
                        .proceeds(Money.of("0.06"))
                        .adjustedCostBasis(Money.of("0.03"))
                        .build()))
                .windUp(windUp.withCash(windUp.getCash().plus(Money.of("0.06"))))
                .build();
        var c = SharesAtDeathRequest.builder()
                .year(Year.of(2034))
                .windUpYear(Year.of(2034))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2034))
                        .couple(false)
                        .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                .id(PERSON)
                                .age(89)
                                .otherIncome(Money.of("885.76"))
                                .dateOfDeath(death)
                                .build()))
                        .build())
                .corporations(List.of(held))
                .fixedClaims(List.of(FixedClaim.builder()
                        .id("claim")
                        .corporationId(CORP)
                        .redemptionValue(Money.of("19999.99"))
                        .build()))
                .holdings(List.of(Holding.builder()
                        .holderId(PERSON)
                        .corporationId(CORP)
                        .way(SharesAtDeath.Way.FIFTY_PERCENT_SOLUTION)
                        .sharesFairMarketValue(Money.of("167831.29"))
                        .sharesAdjustedCostBase(Money.of("818.67"))
                        .sharesPaidUpCapital(held.getWindUp().getPaidUpCapital())
                        .fixedClaimShares(List.of(FixedClaimShare.builder()
                                .claimId("claim")
                                .share(Rate.ONE)
                                .sharesAdjustedCostBase(Money.of("818.67"))
                                .sharesPaidUpCapital(Money.of("1436.32"))
                                .build()))
                        .build()))
                .estates(List.of(Estate.builder()
                        .deceasedId(PERSON)
                        .otherIncome(Money.of("4.10"))
                        .build()))
                .build();
        assertOptimalWithinFiveDollars(c, calculateChecked(c), List.of(), EVERY_OFFSET, List.of());
    }

    /**
     * Regression (seed 1085018755141709019): a real active-RDTOH wind-up whose T2 whole-dollar refund steps on every
     * ~$1.61 of line 100, past the old $4 slope bound where the search {@code Optimum} replaced threw (the seed's
     * synthetic ramp is {@code OptimumTest.stepPastTheSlopeBoundFindsTheRampsTop}).
     */
    @Test
    void stepPastSlopeBoundDoesNotThrow() {
        LocalDate death = LocalDate.parse("2026-12-31");
        var held = corporation(
                death.plusDays(1),
                List.of(
                        new BigDecimal("100000.00"),
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        new BigDecimal("100000.00"),
                        BigDecimal.ZERO,
                        new BigDecimal("1000000.00"),
                        new BigDecimal("80000.00"),
                        BigDecimal.ZERO));
        var rdtohCase = SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .windUpYear(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .couple(false)
                        .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                .id(PERSON)
                                .age(70)
                                .sharesGainOrLoss(Money.of("100000.00"))
                                .dateOfDeath(death)
                                .build()))
                        .build())
                .corporations(List.of(held))
                .holdings(List.of(Holding.builder()
                        .holderId(PERSON)
                        .corporationId(CORP)
                        .way(SharesAtDeath.Way.FIFTY_PERCENT_SOLUTION)
                        .sharesAdjustedCostBase(Money.ZERO)
                        .build()))
                .estates(List.of(Estate.builder()
                        .deceasedId(PERSON)
                        .otherIncome(Money.ZERO)
                        .build()))
                .build();
        assertOptimalWithinFiveDollars(rdtohCase, calculateChecked(rdtohCase), List.of(), EVERY_OFFSET, List.of());
    }

    /**
     * Regression (seed -4050851593705485678, try 156): a holding of 30% of the payout, its heirs' amount over line 100
     * a sawtooth near the top: teeth $1 to $3 wide, each rising about $0.15 a dollar with cent-rounding dips of $0.01
     * to $0.02 inside it and falling $0.16 to $0.20 at its whole-dollar T2 step (at .74 of the dollar here), their
     * tops an envelope rising about $0.004 a dollar to about $508,390 and falling about $0.005 a dollar past it. Held
     * to a sole holder's $3 a dollar, the search ran out of its 4,000 evaluations ($6.87 still at stake) at $508,389.40
     * (heirs $283,612.15), short of the tooth's top. Since the wind-up's split by s. 84(2)'s words (2026-11-30: each
     * holder's capital returned what it's paid less its dividend, the kinds within it) the tooth stands a cent higher:
     * $508,389.40 and $508,389.42 leave $283,612.16, its top $283,612.19 at $508,389.68 and $508,389.69, the search
     * settling on the latter. The bound held to the holding's 30% part settles it on the top. On 2027's tables
     * (2026-12-16) every figure of the heirs' is $490.54 more, the tooth's shape and its top's line 100 the same:
     * $284,102.70 and its top $284,102.73.
     */
    @Test
    void aPartHoldingsSearchSettlesOnTheToothsTop() throws IOException {
        var c = stored("line-100-stopped-short.json");
        var fifty = SharesAtDeath.Way.FIFTY_PERCENT_SOLUTION;
        var response = calculateChecked(c);
        assertThat(warningCodes(response)).isEmpty();
        assertThat(corporationCapitalDividend(response)).isEqualTo(Money.of("508389.69"));
        assertThat(toHeirs(response, fifty)).isEqualTo(Money.of("284102.73"));
        for (var at : List.of(
                List.of("508389.40", "284102.70"),
                List.of("508389.42", "284102.70"),
                List.of("508394.40", "284102.50"))) {
            var given = withHolding(c, h -> h.withFiftyPercentSolutionCapitalDividend(Money.of(at.get(0))));
            assertThat(toHeirs(SharesAtDeathTestUtils.calculate(given), fifty))
                    .as("at %s", at.get(0))
                    .isEqualTo(Money.of(at.get(1)));
        }
        var window = new ArrayList<Integer>();
        IntStream.rangeClosed(-EVERY_CENT_WITHIN, EVERY_CENT_WITHIN).forEach(window::add);
        assertOptimalWithinFiveDollars(c, response, List.of(), window, List.of());
    }

    /**
     * The search against an exhaustive cent walk over the sawtooth's top (the shares-at-death design's F33, in the
     * history): on each stored case every whole cent of line 100 across the stretch where the teeth's tops lie within
     * cents of each other is run, and none leaves the heirs more than the engine's choice, which is the largest of
     * those that leave the most (the tie rule). The case of the shares-at-death design's F32, in the history (a 30%
     * holding, $508,385 to $508,394); seed -6908017629225641270's try 53 (a 35% holding, teeth every $1 to $2 falling
     * $0.20 to $0.25 at .53 of the dollar; reported at $445,055.45 against $445,055.48, not seen on this branch: the
     * engine $445,063.51, $413,599.59, tied with .48), $445,055 to $445,066; and the same case held whole (a sole
     * holder, teeth falling $0.60 to $0.64; the engine $592,294.52, $926,793.71, tied with .50 and .51), $592,290 to
     * $592,298. Each walked over $18 to $130 once by hand (2026-11-30): the same cent the most.
     */
    @Test
    void theSearchMatchesACentWalkOverTheTeethsTop() throws IOException {
        for (var walk : List.of(
                List.of("line-100-stopped-short.json", "508385.00", "508394.00"),
                List.of("line-100-between-teeth.json", "445055.00", "445066.00"),
                List.of("line-100-sole-holder.json", "592290.00", "592298.00"))) {
            var c = stored(walk.get(0));
            var fifty = SharesAtDeath.Way.FIFTY_PERCENT_SOLUTION;
            var response = calculateChecked(c);
            assertThat(warningCodes(response)).as(walk.get(0)).isEmpty();
            Money chosen = corporationCapitalDividend(response);
            Money heirs = toHeirs(response, fifty);
            Money most = null;
            Money at = null;
            Money paidBefore = null;
            int direction = 0;
            List<Money> levelBefore = null;
            int levelDirection = 0;
            var heirsByLevel = new HashMap<List<Money>, Money>();
            Money end = Money.of(walk.get(2));
            var cents = new ArrayList<Money>();
            for (Money x = Money.of(walk.get(1)); x.compareTo(end) <= 0; x = x.plus(Money.CENT)) {
                cents.add(x);
            }
            var normalized = SharesAtDeathTestUtils.normalizer().normalize(c);
            var evaluated = cents.parallelStream()
                    .map(cent -> SharesAtDeathTestUtils.calculator()
                            .calculate(withHolding(normalized, h -> h.withFiftyPercentSolutionCapitalDividend(cent))))
                    .toList();
            for (int i = 0; i < cents.size(); i++) {
                Money x = cents.get(i);
                var given = evaluated.get(i);
                Money toHeirs = toHeirs(given, fifty);
                if (most == null || toHeirs.compareTo(most) >= 0) {
                    most = toHeirs;
                    at = x;
                }
                // The search's premises (Optimum.lowestLevelled): its tooth, the corporation's funds distributed, moves
                // one way across the walk; its level moves one way, its figures compared in order; and two cents at one
                // level leave the heirs the same.
                Money paid = corporationFundsDistributed(given);
                if (paidBefore != null && !paid.equals(paidBefore)) {
                    int moved = paid.compareTo(paidBefore);
                    assertThat(direction == 0 || moved == direction)
                            .as("%s: the funds distributed turn at %s (%s after %s)", walk.get(0), x, paid, paidBefore)
                            .isTrue();
                    direction = moved;
                }
                paidBefore = paid;
                var level = capitalDividendLevel(given);
                if (levelBefore != null) {
                    int moved = compareInOrder(level, levelBefore);
                    if (moved != 0) {
                        assertThat(levelDirection == 0 || moved == levelDirection)
                                .as("%s: the level turns at %s (%s after %s)", walk.get(0), x, level, levelBefore)
                                .isTrue();
                        levelDirection = moved;
                    }
                }
                levelBefore = level;
                Money heirsAtLevel = heirsByLevel.putIfAbsent(level, toHeirs);
                if (heirsAtLevel != null) {
                    assertThat(toHeirs)
                            .as("%s: the heirs at %s, at the level of a cent before", walk.get(0), x)
                            .isEqualTo(heirsAtLevel);
                }
            }
            assertThat(heirs).as("%s: the walk's most at %s", walk.get(0), at).isEqualTo(requireNonNull(most));
            assertThat(chosen).as(walk.get(0)).isEqualTo(requireNonNull(at));
        }
    }

    /**
     * A search stopped short of the cent warns, though less than a dollar is at stake: the case of the shares-at-death
     * design's F32, in the history, held to 4,000 evaluations stops on the cent it settles on with all it needs
     * ($508,389.68), a tooth's top of $0.22 more left unexplored; the law asks the cent (s. 83(2)), so a cent still at
     * stake is short of it.
     */
    @Test
    void aSearchStoppedWithCentsAtStakeWarns() throws IOException {
        var c = stored("line-100-stopped-short.json");
        var response = SharesAtDeathTestUtils.stoppedShort(4_000)
                .calculate(SharesAtDeathTestUtils.normalizer().normalize(c));
        assertThat(warningCodes(response)).containsExactly("CAPITAL_DIVIDEND_NOT_SETTLED");
    }

    /**
     * The sign of {@code a} less {@code b}, their figures compared in order (the first, then the next where it ties).
     */
    private static int compareInOrder(List<Money> a, List<Money> b) {
        for (int i = 0; i < a.size(); i++) {
            int c = a.get(i).compareTo(b.get(i));
            if (c != 0) {
                return c;
            }
        }
        return 0;
    }

    private Money assertOptimalWithinFiveDollars(
            SharesAtDeathRequest searched,
            SharesAtDeath response,
            List<BigDecimal> fractions,
            List<Integer> offsets,
            List<Money> extraCandidates) {
        var fifty = SharesAtDeath.Way.FIFTY_PERCENT_SOLUTION;
        Money chosen = corporationCapitalDividend(response);
        Money best = toHeirs(response, fifty);
        Money top =
                requireNonNull(response.corporations().get(CORP)).getWindUp().capitalDividend();
        var limits = new TreeSet<Money>();
        if (top.compareTo(ALL_CENTS_UP_TO) <= 0) {
            for (long cents = 0; cents <= top.cents(); cents++) {
                limits.add(Money.of(BigDecimal.valueOf(cents, 2)));
            }
        } else {
            for (BigDecimal fraction : fractions) {
                limits.add(Money.of(top.amount().multiply(fraction).setScale(2, RoundingMode.FLOOR)));
            }
            for (int cents : offsets) {
                limits.add(chosen.plus(Money.of(BigDecimal.valueOf(cents, 2)))
                        .max(Money.ZERO)
                        .min(top));
            }
        }
        for (Money extra : extraCandidates) {
            if (!extra.isLessThan(Money.ZERO) && !extra.isGreaterThan(top)) {
                limits.add(extra);
            }
        }
        // The convention's promise: no line 100 leaves the heirs more than the election by more than its band
        // (docs/model/shares-at-death.md, Conventions), taken here at its most for the request.
        var normalized = SharesAtDeathTestUtils.normalizer().normalize(searched);
        BigDecimal band = CapitalDividendBand.atMost(normalized, PersonalTaxEngineTestUtils.calculator());
        BigDecimal most = best.amount().add(band);
        limits.remove(chosen);
        limits.parallelStream().forEach(limit -> {
            var given = withHolding(normalized, h -> h.withFiftyPercentSolutionCapitalDividend(limit));
            assertThat(toHeirs(SharesAtDeathTestUtils.calculator().calculate(given), fifty)
                            .amount())
                    .as("at %s, the engine's choice %s of %s", limit, chosen, top)
                    .isLessThanOrEqualTo(most);
        });
        return chosen;
    }

    private void assertNoteOptimalWithinFiveDollars(
            SharesAtDeathRequest searched,
            List<BigDecimal> fractions,
            List<Integer> offsets,
            List<Money> extraCandidates) {
        var response = calculateChecked(searched);
        assertThat(warningCodes(response)).doesNotContain("CAPITAL_DIVIDEND_NOT_SETTLED");
        var pipeline = SharesAtDeath.Way.PIPELINE;
        Money chosen = pipelineNote(response);
        Money best = toHeirs(response, pipeline);
        Money top = pipelineNoteLimit(response);
        var notes = new TreeSet<Money>();
        if (top.compareTo(ALL_CENTS_UP_TO) <= 0) {
            for (long cents = 0; cents <= top.cents(); cents++) {
                notes.add(Money.of(BigDecimal.valueOf(cents, 2)));
            }
        } else {
            for (BigDecimal fraction : fractions) {
                notes.add(Money.of(top.amount().multiply(fraction).setScale(2, RoundingMode.FLOOR)));
            }
            for (int cents : offsets) {
                notes.add(chosen.plus(Money.of(BigDecimal.valueOf(cents, 2)))
                        .max(Money.ZERO)
                        .min(top));
            }
        }
        notes.add(Money.ZERO);
        notes.add(top);
        for (Money extra : extraCandidates) {
            if (!extra.isLessThan(Money.ZERO) && !extra.isGreaterThan(top)) {
                notes.add(extra);
            }
        }
        var corp = searched.getCorporations().stream()
                .filter(c -> CORP.equals(c.getId()))
                .findFirst()
                .orElseThrow();
        var holding = searched.getHoldings().getFirst();
        Money plainCapitalDividend = holding(response)
                .distributions()
                .get(SharesAtDeath.Payout.WIND_UP)
                .capital();
        Money fixFifty = holding.findFiftyPercentSolutionCapitalDividend().isEmpty()
                        && holding.findDistributions()
                                .flatMap(d -> d.findFiftyPercentSolution())
                                .isEmpty()
                        && corp.getWindUp().findCapitalDividendElected().isEmpty()
                        && plainCapitalDividend.isPositive()
                ? Money.ZERO
                : holding.findFiftyPercentSolutionCapitalDividend().orElse(null);
        notes.remove(chosen);
        var normalized = SharesAtDeathTestUtils.normalizer().normalize(searched);
        notes.parallelStream().forEach(note -> {
            var given = withHolding(
                    normalized,
                    h -> h.toBuilder()
                            .fiftyPercentSolutionCapitalDividend(fixFifty)
                            .pipeline(h.findPipeline().orElseThrow().withNote(note))
                            .build());
            assertThat(toHeirs(SharesAtDeathTestUtils.calculator().calculate(given), pipeline))
                    .as("at note %s, the engine's choice %s of %s", note, chosen, top)
                    .isLessThanOrEqualTo(best);
        });
    }

    private static SharesAtDeath calculateChecked(SharesAtDeathRequest request) {
        return SharesAtDeathTestUtils.derivedWindUpsChecked()
                .calculate(SharesAtDeathTestUtils.normalizer().normalize(request));
    }

    private static Money toHeirs(SharesAtDeath response, SharesAtDeath.Way way) {
        return requireNonNull(response.deceased().get(PERSON)).outcome(way).toHeirs();
    }

    private static Money corporationCapitalDividend(SharesAtDeath response) {
        return requireNonNull(holding(response).corporationWindUp()).capitalDividend();
    }

    private static Money corporationFundsDistributed(SharesAtDeath response) {
        return requireNonNull(holding(response).corporationWindUp()).fundsDistributed();
    }

    private static Money pipelineNote(SharesAtDeath response) {
        return requireNonNull(holding(response).pipeline()).note();
    }

    private static List<String> warningCodes(SharesAtDeath response) {
        return response.warnings().stream().map(Warning::code).toList();
    }

    /** The level vector {@code CapitalDividendsChosen.capitalDividendLevel} compares across the line 100 walk. */
    private static List<Money> capitalDividendLevel(SharesAtDeath response) {
        var h = holding(response);
        var corporation = requireNonNull(h.corporationWindUp());
        var paid = h.distributions().get(SharesAtDeath.Payout.FIFTY_PERCENT_SOLUTION);
        Money dividend = paid.capital().plus(paid.eligible()).plus(paid.nonEligible());
        return List.of(
                corporation.fundsDistributed(),
                corporation.paidUpCapitalReturned(),
                corporation.eligibleDividend(),
                paid.paidOut(),
                paid.paidUpCapital(),
                dividend,
                dividend.isPositive() ? corporation.capitalDividend().negate() : Money.ZERO,
                paid.capital(),
                paid.eligible(),
                paid.nonEligible());
    }

    /** Ten places across a search's range, each a millionth of it. */
    @SuppressWarnings("unused")
    @Provide
    Arbitrary<List<BigDecimal>> fractions() {
        return Arbitraries.bigDecimals()
                .between(BigDecimal.ZERO, BigDecimal.ONE)
                .ofScale(6)
                .list()
                .ofSize(10);
    }

    /** Twenty cents' offsets within $5 of what a search chose. */
    @SuppressWarnings("unused")
    @Provide
    Arbitrary<List<Integer>> offsets() {
        return Arbitraries.integers()
                .between(-WITHIN_CENTS, WITHIN_CENTS)
                .list()
                .ofSize(20);
    }

    @SuppressWarnings("unused") // the runner calls it by name (@ForAll("cases"))
    @Provide
    Arbitrary<SharesAtDeathRequest> cases() {
        var years = Generators.between(2026, 2035).map(Year::of);
        var ages = Generators.between(18, 90);
        var corpAmounts = Generators.all(List.of(
                Generators.amounts(new BigDecimal("200000"), new BigDecimal("10000"), new BigDecimal("500000")),
                Generators.amounts(new BigDecimal("300000"), new BigDecimal("10000"), new BigDecimal("1000000")),
                Generators.amounts(new BigDecimal("200000"), new BigDecimal("10000"), new BigDecimal("500000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("200000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("150000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("150000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("150000")),
                Generators.amounts(new BigDecimal("100000"), new BigDecimal("10000"), new BigDecimal("300000")),
                Generators.sometimes(
                        3,
                        Generators.amounts(
                                new BigDecimal("100000"), new BigDecimal("10000"), new BigDecimal("300000"))),
                Generators.sometimes(
                        3,
                        Generators.amounts(
                                new BigDecimal("30000"), new BigDecimal("5000"), new BigDecimal("100000")))));
        var holderAmounts = Generators.all(List.of(
                Generators.amounts(new BigDecimal("100000"), new BigDecimal("10000"), new BigDecimal("400000")),
                Generators.amounts(new BigDecimal("150000"), new BigDecimal("10000"), new BigDecimal("400000")),
                Generators.sometimes(
                        3,
                        Generators.signed(Generators.amounts(
                                new BigDecimal("100000"), new BigDecimal("10000"), new BigDecimal("300000")))),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("200000"))));
        var payoutShares = Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(Rate.ONE)),
                Tuple.of(1, Generators.between(10, 95).map(p -> Rate.of(BigDecimal.valueOf(p, 2)))));
        var fixedClaimChoices = Arbitraries.frequencyOf(
                Tuple.of(3, Arbitraries.just(BigDecimal.ZERO)),
                Tuple.of(1, Generators.centsUpTo(new BigDecimal("100000")).map(v -> v.max(new BigDecimal("1.00")))));
        return years.flatMap(year -> Generators.days(year, year.length() - 1)
                .flatMap(death -> Combinators.combine(
                                ages,
                                corpAmounts,
                                holderAmounts,
                                payoutShares,
                                fixedClaimChoices,
                                Generators.chance(1, 1))
                        .as((age, corp, holder, share, claimValue, withClassSplit) -> {
                            Money cash = Money.of(corp.get(0));
                            Money investments = Money.of(corp.get(1));
                            Money acb = Money.of(corp.get(2));
                            Money puc = Money.of(corp.get(3));
                            Money erdtoh = Money.of(corp.get(4).setScale(0, RoundingMode.DOWN));
                            Money nerdtoh = Money.of(corp.get(5).setScale(0, RoundingMode.DOWN));
                            Money grip = Money.of(corp.get(6).setScale(0, RoundingMode.DOWN));
                            Money cda = Money.of(corp.get(7));
                            Money abi = Money.of(corp.get(8));
                            Money interest = Money.of(corp.get(9));
                            Money sharesAcb = Money.of(holder.get(0));
                            Money personIncome = Money.of(holder.get(1));
                            Money personGains = Money.of(holder.get(2));
                            Money estateIncome = Money.of(holder.get(3));

                            var corpYear = CorporateTaxYear.builder()
                                    .id(CORP)
                                    .taxYearStart(LocalDate.of(year.getValue(), 1, 1))
                                    .taxYearEnd(death.plusDays(1))
                                    .activeBusinessIncome(abi)
                                    .investmentIncome(CorporateInvestmentIncome.builder()
                                            .interest(interest)
                                            .build())
                                    .opening(Opening.builder()
                                            .notional(NotionalAccounts.builder()
                                                    .grip(grip)
                                                    .eligibleRdtoh(erdtoh)
                                                    .nonEligibleRdtoh(nerdtoh)
                                                    .cda(cda)
                                                    .cdaNetGains(cda)
                                                    .cdaLifeInsurance(Money.ZERO)
                                                    .cdaCapitalDividendsReceived(Money.ZERO)
                                                    .cdaCapitalDividendsPaid(Money.ZERO)
                                                    .build())
                                            .build())
                                    .windUp(WindUpYear.builder()
                                            .cash(cash)
                                            .investments(investments)
                                            .investmentsCostBase(acb)
                                            .paidUpCapital(puc)
                                            .build())
                                    .build();

                            var holdingBuilder = Holding.builder()
                                    .holderId(PERSON)
                                    .corporationId(CORP)
                                    .payoutShare(share)
                                    .way(SharesAtDeath.Way.FIFTY_PERCENT_SOLUTION)
                                    .sharesAdjustedCostBase(sharesAcb);
                            var requestBuilder = SharesAtDeathRequest.builder()
                                    .year(year)
                                    .windUpYear(year)
                                    .finalReturns(PersonalTaxRequest.builder()
                                            .year(year)
                                            .couple(false)
                                            .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                                    .id(PERSON)
                                                    .age(age)
                                                    .otherIncome(personIncome)
                                                    .sharesGainOrLoss(personGains)
                                                    .dateOfDeath(death)
                                                    .build()))
                                            .build())
                                    .corporations(List.of(corpYear))
                                    .estates(List.of(Estate.builder()
                                            .deceasedId(PERSON)
                                            .otherIncome(estateIncome)
                                            .build()));
                            if (claimValue.signum() > 0) {
                                requestBuilder.fixedClaims(List.of(FixedClaim.builder()
                                        .id("claim")
                                        .corporationId(CORP)
                                        .redemptionValue(Money.of(claimValue))
                                        .build()));
                                var claimShare = FixedClaimShare.builder()
                                        .claimId("claim")
                                        .share(Rate.ONE);
                                if (withClassSplit) {
                                    Money halfAcb =
                                            Money.of(sharesAcb.amount().divide(BigDecimal.TWO, 2, RoundingMode.DOWN));
                                    Money halfPuc = Money.of(puc.amount().divide(BigDecimal.TWO, 2, RoundingMode.DOWN));
                                    holdingBuilder.sharesPaidUpCapital(puc);
                                    claimShare.sharesAdjustedCostBase(halfAcb).sharesPaidUpCapital(halfPuc);
                                }
                                holdingBuilder.fixedClaimShares(List.of(claimShare.build()));
                            }
                            return requestBuilder
                                    .holdings(List.of(holdingBuilder.build()))
                                    .build();
                        })));
    }

    @SuppressWarnings("unused") // the runner calls it by name (@ForAll("pipelineCases"))
    @Provide
    Arbitrary<SharesAtDeathRequest> pipelineCases() {
        var years = Generators.between(2026, 2035).map(Year::of);
        var ages = Generators.between(18, 90);
        var corpAmounts = Generators.all(List.of(
                Generators.amounts(new BigDecimal("200000"), new BigDecimal("10000"), new BigDecimal("500000")),
                Generators.amounts(new BigDecimal("300000"), new BigDecimal("10000"), new BigDecimal("1000000")),
                Generators.amounts(new BigDecimal("200000"), new BigDecimal("10000"), new BigDecimal("500000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("200000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("150000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("150000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("150000")),
                Generators.amounts(new BigDecimal("100000"), new BigDecimal("10000"), new BigDecimal("300000")),
                Generators.sometimes(
                        3,
                        Generators.amounts(
                                new BigDecimal("100000"), new BigDecimal("10000"), new BigDecimal("300000"))),
                Generators.sometimes(
                        3,
                        Generators.amounts(
                                new BigDecimal("30000"), new BigDecimal("5000"), new BigDecimal("100000")))));
        var holderAndPipeline = Generators.all(List.of(
                Generators.amounts(new BigDecimal("100000"), new BigDecimal("10000"), new BigDecimal("400000")),
                Generators.amounts(new BigDecimal("150000"), new BigDecimal("10000"), new BigDecimal("400000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("200000")),
                Generators.sometimes(
                        2,
                        Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("100000"))),
                Generators.sometimes(
                        3,
                        Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("200000"))),
                Generators.sometimes(
                        3,
                        Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("200000"))),
                Generators.sometimes(
                        3,
                        Generators.amounts(new BigDecimal("10000"), new BigDecimal("1000"), new BigDecimal("50000")))));
        return years.flatMap(year -> Generators.days(year, year.length() - 1)
                .flatMap(death -> Combinators.combine(
                                ages, corpAmounts, holderAndPipeline, Generators.chance(1, 1), Generators.chance(1, 1))
                        .as((age, corp, hp, distributedOnWindingUp, propertyDistributed) -> {
                            Money cash = Money.of(corp.get(0));
                            Money investments = Money.of(corp.get(1));
                            Money acb = Money.of(corp.get(2));
                            Money puc = Money.of(corp.get(3));
                            Money erdtoh = Money.of(corp.get(4).setScale(0, RoundingMode.DOWN));
                            Money nerdtoh = Money.of(corp.get(5).setScale(0, RoundingMode.DOWN));
                            Money grip = Money.of(corp.get(6).setScale(0, RoundingMode.DOWN));
                            Money cda = Money.of(corp.get(7));
                            Money abi = Money.of(corp.get(8));
                            Money interest = Money.of(corp.get(9));

                            var corpYear = CorporateTaxYear.builder()
                                    .id(CORP)
                                    .taxYearStart(LocalDate.of(year.getValue(), 1, 1))
                                    .taxYearEnd(death.plusDays(1))
                                    .activeBusinessIncome(abi)
                                    .investmentIncome(CorporateInvestmentIncome.builder()
                                            .interest(interest)
                                            .build())
                                    .opening(Opening.builder()
                                            .notional(NotionalAccounts.builder()
                                                    .grip(grip)
                                                    .eligibleRdtoh(erdtoh)
                                                    .nonEligibleRdtoh(nerdtoh)
                                                    .cda(cda)
                                                    .cdaNetGains(cda)
                                                    .cdaLifeInsurance(Money.ZERO)
                                                    .cdaCapitalDividendsReceived(Money.ZERO)
                                                    .cdaCapitalDividendsPaid(Money.ZERO)
                                                    .build())
                                            .build())
                                    .windUp(WindUpYear.builder()
                                            .cash(cash)
                                            .investments(investments)
                                            .investmentsCostBase(acb)
                                            .paidUpCapital(puc)
                                            .build())
                                    .build();
                            var plain = plainWindUpOf(year, corpYear);
                            Money value = plain.fundsDistributed();
                            Money vday = Money.of(hp.get(4));
                            Money cgd = Money.of(hp.get(5));
                            Money groundAcb = value.minus(vday).minus(cgd).atLeastZero();
                            Money hardCost = puc.max(groundAcb);
                            Money limit = hardCost.min(value).atLeastZero();
                            Money newCoPuc =
                                    Money.of(hp.get(3)).min(value.minus(limit).atLeastZero());
                            Money fixFifty = plain.capitalDividend().isPositive() ? Money.ZERO : null;

                            return SharesAtDeathRequest.builder()
                                    .year(year)
                                    .windUpYear(year)
                                    .finalReturns(PersonalTaxRequest.builder()
                                            .year(year)
                                            .couple(false)
                                            .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                                    .id(PERSON)
                                                    .age(age)
                                                    .otherIncome(Money.of(hp.get(1)))
                                                    .dateOfDeath(death)
                                                    .build()))
                                            .build())
                                    .corporations(List.of(corpYear))
                                    .holdings(List.of(Holding.builder()
                                            .holderId(PERSON)
                                            .corporationId(CORP)
                                            .way(SharesAtDeath.Way.PIPELINE)
                                            .fiftyPercentSolutionCapitalDividend(fixFifty)
                                            .sharesAdjustedCostBase(Money.of(hp.get(0)))
                                            .pipeline(Holding.Pipeline.builder()
                                                    .purchaserCorporationId(PIPELINE_CORP)
                                                    .distributedOnWindingUp(distributedOnWindingUp)
                                                    .propertyDistributed(propertyDistributed)
                                                    .note(null)
                                                    .paidUpCapital(newCoPuc)
                                                    .valuationDayExcess(vday)
                                                    .capitalGainsDeductionClaimed(cgd)
                                                    .outlaysAndExpenses(Money.of(hp.get(6)))
                                                    .build())
                                            .build()))
                                    .estates(List.of(Estate.builder()
                                            .deceasedId(PERSON)
                                            .otherIncome(Money.of(hp.get(2)))
                                            .build()))
                                    .build();
                        })));
    }
}
