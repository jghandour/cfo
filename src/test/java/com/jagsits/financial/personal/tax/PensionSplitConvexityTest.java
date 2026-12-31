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
import java.math.RoundingMode;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongFunction;
import java.util.stream.IntStream;
import lombok.Builder;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The pension split search's completeness guard (docs/testing.md, Reference models: property tests): on every piece the
 * cuts leave, the couple's tax is convex up to its noise, so no rate falls between two cuts that the list of
 * {@link RateChange}s missed.
 * Random couples draw what the tax reads: ages either side of 65 (receivers under 65 among them), every income band,
 * pension income, OAS past the recovery's threshold, loss pools, a minimum tax carryover (with split dividends or not),
 * gains and dividends enough for
 * minimum tax, foreign tax with the s. 20(12) deduction given or left to the rule (whose pieces are convex where its
 * proof's conditions hold, on the noise it adds), employment income for LIFT, gifts of their own. On each piece but the
 * fallback's, the consecutive triples of points evenly spread across it and random triples: the middle one's tax no
 * more than the chord through the outer two plus twice the piece's noise. A failure names the couple and the triple: a fall not on the list. 200
 * couples here; {@code -DpensionSplit.couples=2000} for the run of its own ({@code -DpensionSplit.seed} draws others).
 */
class PensionSplitConvexityTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final InflationIndex INFLATION = InflationIndex.of(YEAR, Rate.ZERO);
    private static final PersonId GIVER = PersonId.of("alex");
    private static final PersonId RECEIVER = PersonId.of("sam");
    private static final int COUPLES = Integer.getInteger("pensionSplit.couples", 200);
    private static final long SEED = Long.getLong("pensionSplit.seed", 20_261_207L);
    private static final int SPREAD = 40;
    private static final int RANDOM_TRIPLES = 10;

    private final IndexedByYear<TaxTables.Federal> federalTaxTables = PersonalTaxEngineTestUtils.federalTables();
    private final ByProvince<ProvincialTax> provincialTaxes = PersonalTaxEngineTestUtils.provincialTaxes();
    private final ByProvince<ProvincialTrustTax> provincialTrustTaxes =
            PersonalTaxEngineTestUtils.provincialTrustTaxes();
    private final TaxPayments taxPayments = PersonalTaxEngineTestUtils.taxPayments();

    @Test
    void theCouplesTaxIsConvexOnEachPiece() {
        var pure = new DefaultPersonalTaxEngine(federalTaxTables, provincialTaxes, provincialTrustTaxes, taxPayments)
                .choosing(ElectingPersonalTaxEngine.RULES);
        var federal = federalTaxTables.forYear(YEAR, INFLATION);
        var searched = new AtomicInteger();
        var failures = IntStream.range(0, COUPLES)
                .parallel()
                .mapToObj(n -> {
                    var random = new SplittableRandom(SEED + n);
                    var giver = draw(random, true);
                    var receiver = draw(random, false);
                    if (!T1032.maySplit(federal, giver)) {
                        return List.<String>of();
                    }
                    searched.incrementAndGet();
                    var returns = pure.returns(YEAR, INFLATION);
                    Money max = T1032.maximumSplit(federal, giver);
                    var pieces = PensionSplitPieces.of(returns, federal, giver, receiver, max);
                    WorkingMoney noise = returns.lineNoise(giver).plus(returns.lineNoise(receiver));
                    var cache = new HashMap<Long, Money>();
                    var spouses = HouseholdClaims.Couple.builder()
                            .giverId(GIVER)
                            .giver(giver)
                            .receiverId(RECEIVER)
                            .receiver(receiver)
                            .build();
                    LongFunction<Money> f = cents -> cache.computeIfAbsent(
                            cents,
                            c -> ElectingPersonalTaxEngine.householdTotal(
                                    returns, federal, spouses, List.of(), Money.CENT.times(c)));
                    var coupleFailures = new ArrayList<String>();
                    for (var piece : pieces) {
                        if (piece.fallback() != null) {
                            continue;
                        }
                        // Twice the piece's noise: how far over a chord a convex tax's cents can sit.
                        WorkingMoney room = piece.noise(noise).times(2);
                        long low = piece.low().ratioTo(Money.CENT).longValueExact();
                        long high = piece.high().ratioTo(Money.CENT).longValueExact();
                        if (high - low < 2) {
                            continue;
                        }
                        var points = new TreeSet<Long>();
                        for (int i = 0; i <= SPREAD; i++) {
                            points.add(low + (high - low) * i / SPREAD);
                        }
                        var spread = List.copyOf(points);
                        var triples = new ArrayList<long[]>();
                        for (int i = 0; i + 2 < spread.size(); i++) {
                            triples.add(new long[] {spread.get(i), spread.get(i + 1), spread.get(i + 2)});
                        }
                        for (int i = 0; i < RANDOM_TRIPLES; i++) {
                            long x = random.nextLong(low, high - 1);
                            long z = random.nextLong(x + 2, high + 1);
                            triples.add(new long[] {x, random.nextLong(x + 1, z), z});
                        }
                        for (var t : triples) {
                            Money fx = f.apply(t[0]);
                            Money fy = f.apply(t[1]);
                            Money fz = f.apply(t[2]);
                            Money chord = fx.toWorking()
                                    .plus(fz.minus(fx).toWorking().proRata(t[1] - t[0], t[2] - t[0]))
                                    .toMoney(Money.CENT, RoundingMode.HALF_UP);
                            if (fy.toWorking().isGreaterThan(chord.toWorking().plus(room))) {
                                coupleFailures.add(
                                        "couple %d (%s; %s), piece [%s, %s]: at %s, %s over the chord through %s and %s"
                                                .formatted(
                                                        n,
                                                        facts(giver),
                                                        facts(receiver),
                                                        piece.low(),
                                                        piece.high(),
                                                        Money.CENT.times(t[1]),
                                                        fy.minus(chord),
                                                        Money.CENT.times(t[0]),
                                                        Money.CENT.times(t[2])));
                            }
                        }
                    }
                    return coupleFailures;
                })
                .flatMap(List::stream)
                .toList();
        assertThat(searched.get()).isPositive();
        assertThat(failures).isEmpty();
    }

    /**
     * With-claims convexity guard: draws couples with claims (spouse amount, infirm spouse, disability, tuition,
     * medical expenses including past the top-up credit's threshold, dependants, Ontario LIFT/CARE, gifts) over each
     * way of claiming and checks every non-fallback piece is convex up to twice its noise and holds no jump.
     */
    @Test
    void theCouplesTaxWithClaimsIsConvexOnEachPiece() {
        var pure = new DefaultPersonalTaxEngine(federalTaxTables, provincialTaxes, provincialTrustTaxes, taxPayments)
                .choosing(ElectingPersonalTaxEngine.RULES);
        var claims = new HouseholdClaims(federalTaxTables, provincialTaxes);
        var federal = federalTaxTables.forYear(YEAR, INFLATION);
        var cwb = federal.getWorkersBenefit();
        var searchedWays = new AtomicInteger();
        var failures = IntStream.range(0, COUPLES)
                .parallel()
                .mapToObj(n -> {
                    var random = new SplittableRandom(SEED + 100_000L + n);
                    var drawn = drawWithClaims(random);
                    var giver = drawn.giver();
                    var receiver = drawn.receiver();
                    var dependants = drawn.dependants();
                    if (!T1032.maySplit(federal, giver)) {
                        return List.<String>of();
                    }
                    var returns = pure.returns(YEAR, INFLATION);
                    Money max = T1032.maximumSplit(federal, giver);
                    var ways = unionOfWays(claims, returns, federal, giver, receiver, max, dependants);
                    WorkingMoney noise = returns.lineNoiseWithClaims(giver).plus(returns.lineNoiseWithClaims(receiver));
                    var coupleFailures = new ArrayList<String>();
                    for (var way : ways) {
                        var cache = new HashMap<Long, HouseholdClaims.BeforeGifts>();
                        LongFunction<HouseholdClaims.BeforeGifts> filed = cents -> cache.computeIfAbsent(
                                cents,
                                c -> claims.beforeGifts(
                                                returns,
                                                splitIncomes(federal, giver, receiver, Money.CENT.times(c)),
                                                true,
                                                dependants,
                                                HouseholdClaims.SeparateReturns.NONE,
                                                way)
                                        .orElseThrow());
                        var coupleIds = PensionSplitPieces.CoupleIds.builder()
                                .giver(GIVER)
                                .receiver(RECEIVER)
                                .build();
                        var pieces =
                                PensionSplitPieces.ofWithClaims(returns, federal, coupleIds, max, dependants, s -> {
                                    var bg = filed.apply(cents(s));
                                    return PensionSplitPieces.CoupleReturns.builder()
                                            .giverIncome(getRequired(bg.incomes(), GIVER))
                                            .giver(getRequired(bg.taxes(), GIVER))
                                            .receiverIncome(getRequired(bg.incomes(), RECEIVER))
                                            .receiver(getRequired(bg.taxes(), RECEIVER))
                                            .build();
                                });
                        searchedWays.incrementAndGet();
                        var workersBenefit = new Schedule6.Couple(cwb, GIVER, RECEIVER, dependants);
                        LongFunction<Money> f = cents -> {
                            var bg = filed.apply(cents);
                            return bg.tax()
                                    .minus(workersBenefit.benefit(
                                            getRequired(bg.taxes(), GIVER),
                                            getRequired(bg.incomes(), GIVER),
                                            getRequired(bg.taxes(), RECEIVER),
                                            getRequired(bg.incomes(), RECEIVER)));
                        };
                        for (var piece : pieces) {
                            if (piece.fallback() != null) {
                                continue;
                            }
                            WorkingMoney room = piece.noise(noise).times(2);
                            long low = cents(piece.low());
                            long high = cents(piece.high());
                            if (high - low < 2) {
                                continue;
                            }
                            var triples = triplesFor(random, low, high, filed);
                            Money worstExcess = Money.ZERO;
                            String worstFailure = null;
                            for (var t : triples) {
                                Money fx = f.apply(t[0]);
                                Money fy = f.apply(t[1]);
                                Money fz = f.apply(t[2]);
                                Money chord = fx.toWorking()
                                        .plus(fz.minus(fx).toWorking().proRata(t[1] - t[0], t[2] - t[0]))
                                        .toMoney(Money.CENT, RoundingMode.HALF_UP);
                                if (fy.toWorking()
                                        .isGreaterThan(chord.toWorking().plus(room))) {
                                    Money excess = fy.minus(chord);
                                    if (excess.isGreaterThan(worstExcess)) {
                                        worstExcess = excess;
                                        worstFailure =
                                                "couple %d (%s; %s; deps=%d), way %s, piece [%s, %s]: at %s, %s over chord (%s, %s)"
                                                        .formatted(
                                                                n,
                                                                factsWithClaims(giver),
                                                                factsWithClaims(receiver),
                                                                dependants.size(),
                                                                waySummary(way),
                                                                piece.low(),
                                                                piece.high(),
                                                                Money.CENT.times(t[1]),
                                                                excess,
                                                                Money.CENT.times(t[0]),
                                                                Money.CENT.times(t[2]));
                                    }
                                }
                            }
                            if (worstFailure != null) {
                                coupleFailures.add(worstFailure);
                            }
                        }
                    }
                    return coupleFailures;
                })
                .flatMap(List::stream)
                .toList();
        assertThat(searchedWays.get()).isPositive();
        assertThat(failures).isEmpty();
    }

    /**
     * Whenever {@link HouseholdClaims#searchedBeforeClaims} holds for a couple and split range, the couple's tax
     * before ungiven gifts under every way matches {@link TaxpayerIncome.Claims#NONE} at both ends and interior splits.
     */
    @Test
    void searchedBeforeClaimsMatchesTaxBeforeClaims() {
        var pure = new DefaultPersonalTaxEngine(federalTaxTables, provincialTaxes, provincialTrustTaxes, taxPayments)
                .choosing(ElectingPersonalTaxEngine.RULES);
        var claims = new HouseholdClaims(federalTaxTables, provincialTaxes);
        var federal = federalTaxTables.forYear(YEAR, INFLATION);
        var cwb = federal.getWorkersBenefit();
        int bypassed = 0;
        for (int n = 0; n < COUPLES; n++) {
            var random = new SplittableRandom(SEED + 200_000L + n);
            var drawn = n % 2 == 0
                    ? DrawnCouple.builder()
                            .giver(draw(random, true))
                            .receiver(draw(random, false))
                            .dependants(List.of())
                            .build()
                    : drawWithClaims(random);
            var giver = drawn.giver();
            var receiver = drawn.receiver();
            var dependants = drawn.dependants();
            if (!T1032.maySplit(federal, giver)) {
                continue;
            }
            var returns = pure.returns(YEAR, INFLATION);
            Money max = T1032.maximumSplit(federal, giver);
            var spouses = HouseholdClaims.Couple.builder()
                    .giverId(GIVER)
                    .giver(giver)
                    .receiverId(RECEIVER)
                    .receiver(receiver)
                    .build();
            if (!claims.searchedBeforeClaims(returns, spouses, max, dependants, HouseholdClaims.SeparateReturns.NONE)) {
                continue;
            }
            bypassed++;
            var ways = unionOfWays(claims, returns, federal, giver, receiver, max, dependants);
            var workersBenefit = new Schedule6.Couple(cwb, GIVER, RECEIVER, dependants);
            long maxCents = cents(max);
            var splits = List.of(
                    Money.ZERO,
                    Money.CENT.times(maxCents / 4),
                    Money.CENT.times(maxCents / 2),
                    Money.CENT.times(maxCents * 3 / 4),
                    max);
            for (var split : splits) {
                Money beforeClaims =
                        ElectingPersonalTaxEngine.householdTotal(returns, federal, spouses, dependants, split);
                var incomes = splitIncomes(federal, giver, receiver, split);
                for (var way : ways) {
                    var bg = claims.beforeGifts(
                                    returns, incomes, true, dependants, HouseholdClaims.SeparateReturns.NONE, way)
                            .orElseThrow();
                    Money withClaims = bg.tax()
                            .minus(workersBenefit.benefit(
                                    getRequired(bg.taxes(), GIVER),
                                    getRequired(bg.incomes(), GIVER),
                                    getRequired(bg.taxes(), RECEIVER),
                                    getRequired(bg.incomes(), RECEIVER)));
                    assertThat(withClaims)
                            .as("couple %d at split %s, way %s", n, split, waySummary(way))
                            .isEqualTo(beforeClaims);
                }
            }
        }
        assertThat(bypassed).isPositive();
    }

    /**
     * The least tax before ungiven gifts across {@link HouseholdClaims#ways} matches {@link HouseholdClaims#leastTax}'s
     * winner stripped of ungiven gifts (given gifts kept).
     */
    @Test
    void waysAndBeforeGiftsMatchLeastTaxBeforeGifts() {
        var pure = new DefaultPersonalTaxEngine(federalTaxTables, provincialTaxes, provincialTrustTaxes, taxPayments)
                .choosing(ElectingPersonalTaxEngine.RULES);
        var claims = new HouseholdClaims(federalTaxTables, provincialTaxes);
        int checked = 0;
        for (int n = 0; n < 50; n++) {
            var random = new SplittableRandom(SEED + 300_000L + n);
            var drawn = drawWithClaims(random);
            var returns = pure.returns(YEAR, INFLATION);
            var incomes = new LinkedHashMap<PersonId, TaxpayerIncome>();
            incomes.put(GIVER, drawn.giver());
            incomes.put(RECEIVER, drawn.receiver());
            Money donations = random.nextBoolean() ? Money.of(3_000) : Money.ZERO;
            var least = claims.leastTax(
                    returns, incomes, true, donations, drawn.dependants(), HouseholdClaims.SeparateReturns.NONE);
            // Only compare when neither has foreign tax interacting with ungiven gifts during settle.
            boolean foreignWithUngiven = incomes.values().stream()
                    .anyMatch(i -> i.lines().foreignNonBusinessTaxPaid().isPositive()
                            && !i.elections().gifts().isGiven()
                            && (donations.isPositive() || i.credits().ownGifts().isPositive()));
            if (foreignWithUngiven) {
                continue;
            }
            Money leastBeforeGifts = least.incomes().values().stream()
                    .map(i -> returns.of(
                                    i.elections().gifts().isGiven()
                                            ? i
                                            : i.withClaims(i.claims().withDonations(Money.ZERO)))
                            .totalTax())
                    .collect(Money.summing());
            var ways = claims.ways(returns, incomes, true, drawn.dependants(), HouseholdClaims.SeparateReturns.NONE);
            Money minAcrossWays = ways.stream()
                    .map(w -> claims.beforeGifts(
                                    returns, incomes, true, drawn.dependants(), HouseholdClaims.SeparateReturns.NONE, w)
                            .orElseThrow()
                            .tax())
                    .min(Money::compareTo)
                    .orElseThrow();
            assertThat(minAcrossWays).as("couple %d", n).isEqualTo(leastBeforeGifts);
            checked++;
        }
        assertThat(checked).isPositive();
    }

    @Builder
    private record DrawnCouple(TaxpayerIncome giver, TaxpayerIncome receiver, List<ClaimedDependant> dependants) {}

    private static List<HouseholdClaims.Way> unionOfWays(
            HouseholdClaims claims,
            YearReturns returns,
            TaxTables.Federal federal,
            TaxpayerIncome giver,
            TaxpayerIncome receiver,
            Money max,
            List<ClaimedDependant> dependants) {
        var ways = new LinkedHashSet<HouseholdClaims.Way>();
        ways.addAll(claims.ways(
                returns,
                splitIncomes(federal, giver, receiver, Money.ZERO),
                true,
                dependants,
                HouseholdClaims.SeparateReturns.NONE));
        ways.addAll(claims.ways(
                returns,
                splitIncomes(federal, giver, receiver, max),
                true,
                dependants,
                HouseholdClaims.SeparateReturns.NONE));
        return List.copyOf(ways);
    }

    private static Map<PersonId, TaxpayerIncome> splitIncomes(
            TaxTables.Federal federal, TaxpayerIncome giver, TaxpayerIncome receiver, Money split) {
        Money qualified = T1032.qualifiedSplit(federal, giver, split);
        var map = new LinkedHashMap<PersonId, TaxpayerIncome>();
        map.put(GIVER, T1032.withSplit(giver, split.negate(), qualified.negate()));
        map.put(RECEIVER, T1032.withSplit(receiver, split, qualified));
        return map;
    }

    private static List<long[]> triplesFor(
            SplittableRandom random, long low, long high, LongFunction<HouseholdClaims.BeforeGifts> filed) {
        var points = new TreeSet<Long>();
        for (int i = 0; i <= SPREAD; i++) {
            points.add(low + (high - low) * i / SPREAD);
        }
        var spread = List.copyOf(points);
        var triples = new ArrayList<long[]>();
        for (int i = 0; i + 2 < spread.size(); i++) {
            triples.add(new long[] {spread.get(i), spread.get(i + 1), spread.get(i + 2)});
        }
        // Probe equal-income crossings (F5: 1-cent spike when net incomes match).
        for (int i = 0; i + 1 < spread.size(); i++) {
            long a = spread.get(i);
            long b = spread.get(i + 1);
            int cmpA = netDiffSign(filed.apply(a));
            int cmpB = netDiffSign(filed.apply(b));
            if (cmpA != cmpB && b - a > 1) {
                long lo = a;
                long hi = b;
                while (hi - lo > 1) {
                    long mid = lo + (hi - lo) / 2;
                    if (netDiffSign(filed.apply(mid)) == cmpA) {
                        lo = mid;
                    } else {
                        hi = mid;
                    }
                }
                for (long probe : List.of(lo, hi, Math.min(high, hi + 1))) {
                    if (probe > low && probe < high) {
                        triples.add(new long[] {low, probe, high});
                    }
                }
            }
        }
        for (int i = 0; i < RANDOM_TRIPLES; i++) {
            long x = random.nextLong(low, high - 1);
            long z = random.nextLong(x + 2, high + 1);
            triples.add(new long[] {x, random.nextLong(x + 1, z), z});
        }
        return triples;
    }

    private static int netDiffSign(HouseholdClaims.BeforeGifts bg) {
        return getRequired(bg.taxes(), GIVER)
                .netIncome()
                .compareTo(getRequired(bg.taxes(), RECEIVER).netIncome());
    }

    private static long cents(Money amount) {
        return amount.ratioTo(Money.CENT).longValueExact();
    }

    private static DrawnCouple drawWithClaims(SplittableRandom random) {
        var giver = drawClaimSpouse(random, true, GIVER);
        var receiver = drawClaimSpouse(random, false, RECEIVER);
        var dependants = new ArrayList<ClaimedDependant>();
        if (random.nextInt(3) == 0) {
            int count = random.nextInt(1, 3);
            for (int i = 0; i < count; i++) {
                boolean adult = random.nextBoolean();
                int age = adult ? random.nextInt(18, 30) : random.nextInt(2, 18);
                boolean infirm = adult || random.nextInt(3) == 0;
                boolean disabled = random.nextInt(3) == 0;
                Money depIncome = random.nextBoolean() ? Money.ZERO : dollars(random, Money.ZERO, Money.of(22_000));
                dependants.add(ClaimedDependant.builder()
                        .age(age)
                        .type(PersonalTaxRequest.Dependant.Type.CHILD)
                        .infirm(infirm)
                        .disabilityTaxCredit(disabled)
                        .netIncome(depIncome)
                        .claimants(Set.of(GIVER, RECEIVER))
                        .build());
            }
        }
        // Occasionally give a spouse unmarriedBeforeUnion so eligible dependant + provincial choice F1 activate.
        if (!dependants.isEmpty() && random.nextInt(4) == 0) {
            giver = giver.toBuilder()
                    .status(giver.status().toBuilder()
                            .unmarriedBeforeUnion(true)
                            .build())
                    .build();
        }
        // Occasionally give child care expenses for Ontario CARE credit (F6).
        if (!dependants.isEmpty() && random.nextInt(4) == 0) {
            Money childCare = dollars(random, Money.of(1_000), Money.of(8_000));
            receiver = receiver.toBuilder()
                    .deductions(receiver.deductions().toBuilder()
                            .childCare(childCare)
                            .build())
                    .credits(receiver.credits().toBuilder()
                            .childCareSupportingPerson(true)
                            .build())
                    .build();
        }
        return DrawnCouple.builder()
                .giver(giver)
                .receiver(receiver)
                .dependants(List.copyOf(dependants))
                .build();
    }

    private static TaxpayerIncome drawClaimSpouse(SplittableRandom random, boolean giver, PersonId id) {
        var base = draw(random, giver);
        // Bias receiver toward lower incomes half the time so spouse amount, Schedule 2, and F5 crossings happen often.
        if (!giver && random.nextBoolean()) {
            Money lowInterest = dollars(random, Money.ZERO, Money.of(25_000));
            base = base.toBuilder()
                    .lines(base.lines().toBuilder()
                            .interestAndInvestmentIncome(lowInterest)
                            .pensionIncome(Money.ZERO)
                            .eligibleDividends(Money.ZERO)
                            .sharesGainOrLoss(Money.ZERO)
                            .build())
                    .pension(TaxpayerIncome.Pension.NONE)
                    .build();
        }
        var credits = base.credits().toBuilder()
                .supportsSpouse(random.nextInt(5) < 3)
                .infirm(random.nextInt(5) == 0)
                .disability(random.nextInt(5) == 0);
        var builder = base.toBuilder();
        if (random.nextInt(6) == 0) {
            Money tuition = dollars(random, Money.of(1_000), Money.of(12_000));
            builder.tuition(TaxpayerIncome.Tuition.NONE.toBuilder()
                    .fees(tuition)
                    .designated(tuition.min(Money.of(5_000)))
                    .build());
        }
        if (random.nextInt(2) == 0) {
            Money medical = random.nextInt(5) == 0
                    ? dollars(random, Money.of(30_000), Money.of(65_000))
                    : dollars(random, Money.of(1_000), Money.of(12_000));
            credits.medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                    .payerId(id)
                    .amount(medical)
                    .build()));
        }
        builder.credits(credits.build());
        if (random.nextInt(6) == 0) {
            builder.elections(TaxpayerIncome.Elections.NONE.toBuilder()
                    .gifts(Claim.of(dollars(random, Money.of(200), Money.of(5_000))))
                    .build());
        }
        return builder.build();
    }

    private static String factsWithClaims(TaxpayerIncome income) {
        Money medical = income.credits().medicalExpenses().stream()
                .map(PersonalTaxRequest.MedicalExpense::getAmount)
                .collect(Money.summing());
        return facts(income)
                + ", supports=%s, infirm=%s, disability=%s, tuition=%s, medical=%s, givenGifts=%s, childCare=%s"
                        .formatted(
                                income.credits().supportsSpouse(),
                                income.credits().infirm(),
                                income.credits().disability(),
                                income.tuition().fees(),
                                medical,
                                income.findGiftsClaimed().orElse(Money.ZERO),
                                income.deductions().childCare());
    }

    private static String waySummary(HouseholdClaims.Way way) {
        return "spouse=%s, elig=%s, care=%s, dis=%s"
                .formatted(way.spouseClaim(), way.eligibleClaim(), way.caregiverClaimedBy(), way.disabilityClaimedBy());
    }

    /** A spouse: the giver with pension income to split, either one at any age and income. */
    private static TaxpayerIncome draw(SplittableRandom random, boolean giver) {
        int age = random.nextInt(58, 86);
        Money band = Money.of(
                List.of(10_000, 30_000, 60_000, 100_000, 200_000, 400_000).get(random.nextInt(6)));
        Money pension = giver || random.nextInt(3) == 0 ? dollars(random, Money.of(5_000), band) : Money.ZERO;
        boolean carryover = random.nextInt(8) == 0;
        boolean gifts = random.nextInt(10) == 0;
        // A carryover's or own gifts' room passes nil where the tax the credits leave does: low incomes, half the time.
        Money interest = (carryover || gifts) && random.nextBoolean()
                ? dollars(random, Money.ZERO, Money.of(60_000))
                : dollars(random, Money.ZERO, band);
        var lines = T1Income.builder()
                .pensionIncome(pension)
                .interestAndInvestmentIncome(interest)
                .oasPension(age >= 65 && random.nextInt(4) > 0 ? Money.of(8_900) : Money.ZERO)
                .cppBenefits(age >= 65 ? dollars(random, Money.ZERO, Money.of(16_000)) : Money.ZERO);
        if (random.nextInt(5) == 0) {
            lines.employmentIncome(dollars(random, Money.of(1_000), Money.of(40_000)));
        }
        if (random.nextInt(6) == 0) {
            lines.eligibleDividends(dollars(random, Money.of(10_000), Money.of(150_000)));
        }
        if (random.nextInt(8) == 0) {
            lines.sharesGainOrLoss(dollars(random, Money.of(50_000), Money.of(600_000)));
        }
        Money foreignTax = Money.ZERO;
        if (random.nextInt(4) == 0) {
            Money foreign = dollars(random, Money.of(1_000), Money.of(40_000));
            foreignTax = foreign.times(Rate.of("0.15")).toMoney(Money.CENT, RoundingMode.HALF_UP);
            lines.foreignNonBusinessIncome(foreign).foreignNonBusinessTaxPaid(foreignTax);
        }
        var income = TaxpayerIncome.builder()
                .province(Province.ON)
                .age(age)
                .lines(lines.build())
                .pension(TaxpayerIncome.Pension.NONE.toBuilder()
                        .eligible(pension)
                        .qualified(pension)
                        .build())
                .rules(ReturnRules.DEFAULT);
        if (foreignTax.isPositive() && random.nextBoolean()) {
            income.elections(TaxpayerIncome.Elections.NONE.toBuilder()
                    .foreignTaxDeduction(Money.ZERO)
                    .build());
        }
        if (random.nextInt(8) == 0) {
            income.taxableDeductions(TaxpayerIncome.TaxableDeductions.NONE.toBuilder()
                    .nonCapitalLosses(new TreeMap<>(
                            Map.of(YEAR.minusYears(1), dollars(random, Money.of(5_000), Money.of(80_000)))))
                    .build());
        }
        if (carryover) {
            var credits = TaxpayerIncome.Credits.NONE.toBuilder()
                    .minimumTaxCarryover(dollars(random, Money.of(1_000), Money.of(25_000)));
            if (gifts) {
                credits.ownGifts(dollars(random, Money.of(500), Money.of(30_000)));
            }
            income.credits(credits.build());
            if (random.nextBoolean()) {
                income.splitIncome(SplitDividends.NONE.toBuilder()
                        .eligible(dollars(random, Money.of(2_000), Money.of(60_000)))
                        .build());
            }
        } else if (gifts) {
            income.credits(TaxpayerIncome.Credits.NONE.toBuilder()
                    .ownGifts(dollars(random, Money.of(500), Money.of(30_000)))
                    .build());
        }
        return income.build();
    }

    /** What the draw set, for a failure's message. */
    private static String facts(TaxpayerIncome income) {
        var lines = income.lines();
        return "age %d, pension %s, interest %s, OAS %s, CPP %s, employment %s, eligible dividends %s, gains %s,"
                        .formatted(
                                income.age(),
                                lines.pensionIncome(),
                                lines.interestAndInvestmentIncome(),
                                lines.oasPension(),
                                lines.cppBenefits(),
                                lines.employmentIncome(),
                                lines.eligibleDividends(),
                                lines.sharesGainOrLoss())
                + " foreign %s (deduction given %s), losses %s, carryover %s, split dividends %s, gifts %s"
                        .formatted(
                                lines.foreignNonBusinessIncome(),
                                income.elections().foreignTaxDeduction(),
                                income.taxableDeductions().nonCapitalLosses(),
                                income.credits().minimumTaxCarryover(),
                                income.splitIncome().eligible(),
                                income.credits().ownGifts());
    }

    private static Money dollars(SplittableRandom random, Money from, Money to) {
        long low = from.ratioTo(Money.DOLLAR).longValue();
        long high = to.ratioTo(Money.DOLLAR).longValue();
        return Money.of(random.nextLong(low, Math.max(low + 1, high)));
    }
}
