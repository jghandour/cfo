package com.jagsits.financial.common.specification.corporate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** Schedule 4's Parts 1 and 2: non-capital and capital losses, their continuity and carry-back (ITA s. 111). */
public final class Schedule4 {

    private Schedule4() {}

    /**
     * Schedule 4's lines as the model writes them.
     *
     * @param nonCapitalCarriedForward line 180 by the year each loss arose in, for the next year (1 is this one)
     * @param nonCapitalCarryBackCut   what lines 901 to 903 asked for past the year's non-capital loss left, cut
     * @param partIVCarryBackCut       what lines 911 to 913 asked for past what lines 901 to 903 left of it, cut
     * @param capitalCarryBackCut      what lines 951 to 953 asked for past the year's capital loss, cut
     * @param netCapitalLossesClaimed  each balance carried in with what line 332 took of it (s. 111(1.1)(a) A)
     * @param netCapitalLossesClosing  the net capital losses carried forward, each at its loss year's rate: those
     *                                 carried in less A, and the year's own at one half less what lines 951 to 953 took
     * @param nonCapitalDeemedOfTheYear of line 105, a subsidiary's loss deemed of this year (Vintages.ofThisYear),
     *                                 which Part I doesn't deduct in it
     * @param nonCapitalOwnLossLeft     the year's own loss left after lines 130 and 135, the most of it lines 901 to
     *                                  913 can carry back (beside a loss deemed of the year that reaches)
     */
    @Form("SCHEDULE_4")
    @Builder(toBuilder = true)
    public record Lines(
            @Line("1A") BigDecimal netIncome,
            @Line("1C") BigDecimal netCapitalLossesDeducted,
            @Line("1D") BigDecimal taxableDividendsDeductible,
            @Line("1M") BigDecimal currentYearNonCapitalLoss,
            @Line("1N") BigDecimal nonCapitalOpening,
            @Line("100") BigDecimal nonCapitalExpired,
            @Line("102") BigDecimal nonCapitalBeginning,
            @Line("110") BigDecimal nonCapitalCurrentYear,
            @Line("1P") BigDecimal nonCapitalAvailable,
            @Line("130") BigDecimal nonCapitalApplied,
            @Line("135") BigDecimal nonCapitalAppliedForPartIV,
            @Line("1R") BigDecimal nonCapitalBeforeCarryBack,
            @Line("901") BigDecimal nonCapitalCarryBack1,
            @Line("902") BigDecimal nonCapitalCarryBack2,
            @Line("903") BigDecimal nonCapitalCarryBack3,
            @Line("911") BigDecimal nonCapitalCarryBackForPartIV1,
            @Line("912") BigDecimal nonCapitalCarryBackForPartIV2,
            @Line("913") BigDecimal nonCapitalCarryBackForPartIV3,
            @Line("180") BigDecimal nonCapitalClosing,
            @Line("105") BigDecimal nonCapitalTransferred,
            @Line("200") BigDecimal capitalOpening,
            @Line("205") BigDecimal capitalTransferred,
            @Line("210") BigDecimal capitalCurrentYear,
            @Line("2F") BigDecimal capitalAvailable,
            @Line("225") BigDecimal capitalApplied,
            @Line("2G") BigDecimal capitalBeforeCarryBack,
            @Line("951") BigDecimal capitalCarryBack1,
            @Line("952") BigDecimal capitalCarryBack2,
            @Line("953") BigDecimal capitalCarryBack3,
            @Line("280") BigDecimal capitalClosing,
            List<CorporateTaxCase.ByYear> nonCapitalCarriedForward,
            BigDecimal nonCapitalCarryBackCut,
            BigDecimal partIVCarryBackCut,
            BigDecimal capitalCarryBackCut,
            List<NetCapitalLosses.Claimed> netCapitalLossesClaimed,
            List<NetCapitalLosses.Balance> netCapitalLossesClosing,
            BigDecimal nonCapitalDeemedOfTheYear,
            BigDecimal nonCapitalOwnLossLeft) {

        public Lines {
            nonCapitalCarriedForward = List.copyOf(nonCapitalCarriedForward);
            netCapitalLossesClaimed = List.copyOf(netCapitalLossesClaimed);
            netCapitalLossesClosing = List.copyOf(netCapitalLossesClosing);
        }
    }

    /**
     * s. 111(3)(b): the oldest loss first, for line 130 and, the model's reading, for line 135's claim under s.
     * 186(1)(c) and (d) after it, from the year's own and earlier losses alone. Only this year's loss can be carried
     * back (s. 111(1)(a), (b): the years following the loss year), so a request is no more than what's left of it, in
     * the lines' order.
     */
    public static Lines of(CorporateTaxCase c, Schedule1.Lines schedule1, TaxableIncome.Lines taxableIncome) {
        var losses = c.losses();
        BigDecimal deducted = taxableIncome.netCapitalLosses().add(taxableIncome.taxableDividendsDeductible());
        BigDecimal currentYearLoss = schedule1.netIncome().subtract(deducted).min(BigDecimal.ZERO);
        BigDecimal nonCapitalCurrentYear = currentYearLoss.negate();
        BigDecimal beginning = nonCapitalBeginning(c);
        BigDecimal transferred = nonCapitalTransferred(c);
        BigDecimal available = beginning.add(transferred).add(nonCapitalCurrentYear);
        BigDecimal applied = taxableIncome.nonCapitalLosses();
        // A later year's loss carried back on its lines 901 to 903 is deducted here under s. 111(1)(a) alone, the
        // last of the losses before the year (s. 111(3)(b)): s. 186(1)(d) takes a later year's loss against Part IV
        // only "as it claims", on the loss year's lines 911 to 913, so what line 130 leaves of it is no part of line
        // 135, which draws on the year's own loss (s. 186(1)(c)) and the earlier ones alone.
        var within = Vintages.deductible(c, losses.nonCapitalLosses());
        BigDecimal carriedIn =
                Amounts.line(losses.nonCapitalLossesCarriedBack()).min(Vintages.total(within));
        var own = new ArrayList<>(Vintages.takeNewest(within, carriedIn));
        own.addAll(Vintages.deductible(c, losses.nonCapitalTransferred()));
        BigDecimal lastYearPool =
                Vintages.total(own.stream().filter(v -> v.yearsBefore() == 1).toList());
        BigDecimal carriedBackLeft = carriedIn
                .subtract(applied.subtract(Vintages.total(own)).max(BigDecimal.ZERO))
                .max(BigDecimal.ZERO);
        BigDecimal forPartIV = Amounts.line(losses.nonCapitalLossesForPartIV()
                .min(available.subtract(applied).subtract(carriedBackLeft))
                .max(BigDecimal.ZERO));
        var pool = new ArrayList<>(Vintages.take(own, applied));
        // A subsidiary's loss deemed of this year (s. 88(1.1)(c), (d)) is a non-capital loss of the year: none of it
        // deducted under Part I (line 130, "of previous tax years"), but "for the purposes of ... Part IV" part of the
        // year's loss s. 186(1)(c) reaches (line 135). Which part of the year's one loss a claim is of the Act doesn't
        // say: the subsidiary's part first, a planner's convention (the engine's), taken as given, not a reading.
        var deemed = Vintages.ofThisYear(losses.nonCapitalTransferred());
        BigDecimal earlierLeft = Vintages.total(pool);
        pool.addAll(deemed);
        pool.add(CorporateTaxCase.ByYear.builder()
                .yearsBefore(0)
                .amount(nonCapitalCurrentYear)
                .build());
        var left = new ArrayList<>(Vintages.take(pool, forPartIV));
        BigDecimal lastYearLeft =
                Vintages.total(left.stream().filter(v -> v.yearsBefore() == 1).toList());
        var receivedOfTheYear = losses.receivedOfTheYear();
        BigDecimal electedFromThisYear = receivedOfTheYear == null
                ? BigDecimal.ZERO
                : Amounts.line(receivedOfTheYear.nonCapitalElectedFromTheYear());
        BigDecimal nonElectedLastYear =
                lastYearPool.subtract(electedFromThisYear).max(BigDecimal.ZERO);
        BigDecimal electedUsed =
                lastYearPool.subtract(lastYearLeft).subtract(nonElectedLastYear).max(BigDecimal.ZERO);
        BigDecimal electedLeft = electedFromThisYear.subtract(electedUsed).max(BigDecimal.ZERO);
        // Lines 901 to 913: the year's own loss to any of the three years before (s. 111(1)(a), s. 186(1)(d)); a loss
        // deemed of it (s. 88(1.1)) only to one that commenced after the winding-up commenced ((c), (d): "not
        // deductible ... for any taxation year that commenced before the commencement of the winding-up"), the
        // subsidiary's part first (the convention, requested); and for Part IV lines 912 and 913 an elected s.
        // 88(1.1)(f) loss whose subsidiary loss year ended in this year. Lines 951 to 953 the same (s. 88(1.2)).
        var parts = deemedParts(c);
        BigDecimal[] deemedLeft = taken(
                parts.stream().map(Part::nonCapital).toList(),
                forPartIV.subtract(earlierLeft).max(BigDecimal.ZERO));
        BigDecimal currentLeft = Vintages.total(Vintages.within(left, 0))
                .subtract(Amounts.sum(List.of(deemedLeft)))
                .max(BigDecimal.ZERO);
        BigDecimal ownLossLeft = currentLeft;
        var pools = pools(currentLeft, deemedLeft);
        var reaching = reaching(c, parts);
        var carryBack = new ArrayList<>(requested(Amounts.lines(losses.nonCapitalCarryBack()), pools, reaching));
        BigDecimal[] electedPool = {electedLeft};
        boolean[] electedReaching = electedReaching(c, receivedOfTheYear);
        carryBack.addAll(requestedForPartIV(
                Amounts.lines(losses.nonCapitalCarryBackForPartIV()), pools, reaching, electedPool, electedReaching));
        BigDecimal electedCarriedBack = electedLeft.subtract(electedPool[0]);
        BigDecimal carriedBack = Amounts.sum(carryBack);
        BigDecimal carriedBackFromThisYear = carriedBack.subtract(electedCarriedBack);
        var earlierCarryForward = new ArrayList<CorporateTaxCase.ByYear>();
        BigDecimal electedToDrop = electedCarriedBack;
        for (var v : Vintages.after(left, 0)) {
            if (v.yearsBefore() == 1 && electedToDrop.signum() > 0) {
                BigDecimal drop = v.amount().min(electedToDrop);
                electedToDrop = electedToDrop.subtract(drop);
                BigDecimal rem = v.amount().subtract(drop);
                if (rem.signum() > 0) {
                    earlierCarryForward.add(v.withAmount(rem));
                }
            } else {
                earlierCarryForward.add(v);
            }
        }
        if (carriedBackLeft.signum() > 0) {
            earlierCarryForward.add(CorporateTaxCase.ByYear.builder()
                    .yearsBefore(1)
                    .amount(carriedBackLeft)
                    .build());
        }
        BigDecimal nonCapitalBefore = available.subtract(applied).subtract(forPartIV);

        BigDecimal yearsRate = schedule1.sources().inclusionRate();
        BigDecimal capitalCurrentYear = Amounts.line(schedule1.sources().capitalLoss());
        // Line 200 in full: each opening balance over its own rate (s. 38).
        BigDecimal capitalOpening = Amounts.line(NetCapitalLosses.openingInFull(c));
        BigDecimal capitalTransferred = Amounts.line(NetCapitalLosses.transferredInFull(c));
        BigDecimal capitalAvailable = capitalOpening.add(capitalTransferred).add(capitalCurrentYear);
        // Line 225 is line 332 in full, in dollars, no more than the losses it's applied from (2F).
        BigDecimal capitalApplied = Amounts.line(divideByRate(taxableIncome.netCapitalLosses(), yearsRate))
                .min(capitalAvailable);
        BigDecimal capitalBefore = capitalAvailable.subtract(capitalApplied);
        var capitalPools = pools(
                capitalCurrentYear, parts.stream().map(Part::netCapitalInFull).toArray(BigDecimal[]::new));
        var capitalGranted = requested(capitalCarryBackLines(losses, yearsRate), capitalPools, reaching);
        // The net capital loss deemed of the year that lines 951 to 953 took (s. 88(1.2), s. 111(1)(b)), at yearsRate.
        BigDecimal deemedCarriedBack = Amounts.atTheCent(Amounts.times(
                NetCapitalLosses.ofThisYearInFull(c)
                        .subtract(Amounts.sum(List.of(capitalPools).subList(1, capitalPools.length))),
                yearsRate));
        var capitalCarryBack = capitalGranted.stream().map(Amounts::line).toList();
        var claimed = NetCapitalLosses.claimed(c, taxableIncome.netCapitalLosses(), yearsRate);
        var closing = new ArrayList<NetCapitalLosses.Balance>();
        for (var k : claimed) {
            BigDecimal balance = k.left();
            if (k.balance().lossYear().equals(c.taxYearEnd())) {
                BigDecimal taken = balance.min(deemedCarriedBack);
                deemedCarriedBack = deemedCarriedBack.subtract(taken);
                balance = balance.subtract(taken);
            }
            closing.add(new NetCapitalLosses.Balance(
                    k.balance().lossYear(), balance, k.balance().rate()));
        }
        closing.add(new NetCapitalLosses.Balance(
                c.taxYearEnd(), Amounts.atTheCent(Amounts.times(capitalPools[0], yearsRate)), yearsRate));
        return Lines.builder()
                .netCapitalLossesClaimed(claimed)
                .netCapitalLossesClosing(closing)
                .nonCapitalTransferred(transferred)
                .nonCapitalDeemedOfTheYear(Vintages.total(deemed))
                .nonCapitalOwnLossLeft(ownLossLeft)
                .capitalTransferred(capitalTransferred)
                .netIncome(schedule1.netIncome())
                .netCapitalLossesDeducted(taxableIncome.netCapitalLosses())
                .taxableDividendsDeductible(taxableIncome.taxableDividendsDeductible())
                .currentYearNonCapitalLoss(currentYearLoss)
                .nonCapitalOpening(Amounts.line(Vintages.total(losses.nonCapitalLosses())))
                .nonCapitalExpired(Amounts.line(Vintages.total(Vintages.expired(c, losses.nonCapitalLosses()))))
                .nonCapitalBeginning(beginning)
                .nonCapitalCurrentYear(nonCapitalCurrentYear)
                .nonCapitalAvailable(available)
                .nonCapitalApplied(applied)
                .nonCapitalAppliedForPartIV(forPartIV)
                .nonCapitalBeforeCarryBack(nonCapitalBefore)
                .nonCapitalCarryBack1(carryBack.get(0))
                .nonCapitalCarryBack2(carryBack.get(1))
                .nonCapitalCarryBack3(carryBack.get(2))
                .nonCapitalCarryBackForPartIV1(carryBack.get(3))
                .nonCapitalCarryBackForPartIV2(carryBack.get(4))
                .nonCapitalCarryBackForPartIV3(carryBack.get(5))
                .nonCapitalClosing(nonCapitalBefore.subtract(carriedBack))
                .capitalOpening(capitalOpening)
                .capitalCurrentYear(capitalCurrentYear)
                .capitalAvailable(capitalAvailable)
                .capitalApplied(capitalApplied)
                .capitalBeforeCarryBack(capitalBefore)
                .capitalCarryBack1(capitalCarryBack.get(0))
                .capitalCarryBack2(capitalCarryBack.get(1))
                .capitalCarryBack3(capitalCarryBack.get(2))
                .capitalClosing(
                        capitalBefore.subtract(Amounts.sum(capitalCarryBack)).max(BigDecimal.ZERO))
                .nonCapitalCarryBackCut(Amounts.sum(Amounts.lines(losses.nonCapitalCarryBack()))
                        .subtract(Amounts.sum(carryBack.subList(0, 3))))
                .partIVCarryBackCut(Amounts.sum(Amounts.lines(losses.nonCapitalCarryBackForPartIV()))
                        .subtract(Amounts.sum(carryBack.subList(3, 6))))
                .capitalCarryBackCut(
                        Amounts.sum(capitalCarryBackLines(losses, yearsRate)).subtract(Amounts.sum(capitalGranted)))
                .nonCapitalCarriedForward(Vintages.nextYear(Stream.concat(
                                earlierCarryForward.stream(),
                                Vintages.take(Vintages.within(left, 0), carriedBackFromThisYear).stream())
                        .toList()))
                .build();
    }

    /** Line 102: the losses of the years before still deductible (s. 111(1)(a), Vintages.deductible). */
    public static BigDecimal nonCapitalBeginning(CorporateTaxCase c) {
        return Amounts.line(Vintages.total(Vintages.deductible(c, c.losses().nonCapitalLosses())));
    }

    /**
     * Line 105: a subsidiary's losses deemed the corporation's by its own years (s. 88(1.1)(c), (d)), each deductible
     * for s. 111(1)(a)'s years after its own (Vintages.deductible), and those deemed of this year, entered beside the
     * year's own loss (subtotal 1O) and carried forward with it.
     */
    public static BigDecimal nonCapitalTransferred(CorporateTaxCase c) {
        var transferred = c.losses().nonCapitalTransferred();
        return Amounts.line(Vintages.total(Vintages.deductible(c, transferred))
                .add(Vintages.total(Vintages.ofThisYear(transferred))));
    }

    /** Of line 105, what this year may deduct under Part I: those of the years before it (Vintages.deductible). */
    public static BigDecimal nonCapitalTransferredDeductible(CorporateTaxCase c) {
        return Amounts.line(Vintages.total(Vintages.deductible(c, c.losses().nonCapitalTransferred())));
    }

    /**
     * Each request (one a year back), no more than what's left of the year's own loss ({@code pools[0]}) and, to a
     * year that {@code reaching[j - 1]} marks, of each part deemed of it ({@code pools[j]}), after those before it; the
     * pools left as what's left. Which part of the year's one loss a line is of the Act doesn't say: the engine's
     * convention, taken as given, not a reading: the lines granted first previous year first, and within a line the
     * deemed parts that may reach that year first, the one whose winding-up commenced the latest first ({@link
     * #deemedParts}), then the year's own, so the own is kept for the years the deemed parts can't reach.
     */
    private static List<BigDecimal> requested(List<BigDecimal> requests, BigDecimal[] pools, boolean[][] reaching) {
        var granted = new ArrayList<BigDecimal>();
        for (int year = 0; year < CorporateTaxLaw.CARRY_BACK_YEARS; year++) {
            BigDecimal left = requests.get(year);
            for (int j = 1; j < pools.length; j++) {
                if (reaching[j - 1][year]) {
                    BigDecimal take = left.min(pools[j]);
                    pools[j] = pools[j].subtract(take);
                    left = left.subtract(take);
                }
            }
            BigDecimal fromOwn = left.min(pools[0]);
            pools[0] = pools[0].subtract(fromOwn);
            granted.add(requests.get(year).subtract(left).add(fromOwn));
        }
        return granted;
    }

    private static List<BigDecimal> requestedForPartIV(
            List<BigDecimal> requests,
            BigDecimal[] pools,
            boolean[][] reaching,
            BigDecimal[] electedPool,
            boolean[] electedReaching) {
        var granted = new ArrayList<BigDecimal>();
        for (int year = 0; year < CorporateTaxLaw.CARRY_BACK_YEARS; year++) {
            BigDecimal left = requests.get(year);
            if (electedReaching[year]) {
                BigDecimal take = left.min(electedPool[0]);
                electedPool[0] = electedPool[0].subtract(take);
                left = left.subtract(take);
            }
            for (int j = 1; j < pools.length; j++) {
                if (reaching[j - 1][year]) {
                    BigDecimal take = left.min(pools[j]);
                    pools[j] = pools[j].subtract(take);
                    left = left.subtract(take);
                }
            }
            BigDecimal fromOwn = left.min(pools[0]);
            pools[0] = pools[0].subtract(fromOwn);
            granted.add(requests.get(year).subtract(left).add(fromOwn));
        }
        return granted;
    }

    private static boolean[] electedReaching(
            CorporateTaxCase c, CorporateTaxCase.@Nullable ReceivedOfTheYear received) {
        var reaching = new boolean[CorporateTaxLaw.CARRY_BACK_YEARS];
        if (received == null || received.nonCapitalElectedFromTheYear().signum() <= 0) {
            return reaching;
        }
        // Line 911 (year 0 = Y-1) is never reachable: s. 186(1)(d) caps at s. 111 deductibility in Y-1, and s.
        // 88(1.1)(f) makes the loss one of Y-1 itself for s. 111. Lines 912 and 913 (Y-2, Y-3) are reachable where
        // that preceding year commenced after the winding-up commenced.
        for (int k = 2; k <= CorporateTaxLaw.CARRY_BACK_YEARS; k++) {
            reaching[k - 1] = TaxationYears.start(c, k).isAfter(received.commenced());
        }
        return reaching;
    }

    private static BigDecimal[] pools(BigDecimal own, BigDecimal[] deemed) {
        var pools = new BigDecimal[deemed.length + 1];
        pools[0] = own;
        System.arraycopy(deemed, 0, pools, 1, deemed.length);
        return pools;
    }

    /** Each of {@code parts} less {@code amount} taken off them in their order. */
    private static BigDecimal[] taken(List<BigDecimal> parts, BigDecimal amount) {
        var left = new BigDecimal[parts.size()];
        BigDecimal toTake = amount;
        for (int j = 0; j < left.length; j++) {
            BigDecimal take = parts.get(j).min(toTake).max(BigDecimal.ZERO);
            toTake = toTake.subtract(take);
            left[j] = parts.get(j).subtract(take);
        }
        return left;
    }

    /**
     * A part of the losses deemed of this year (s. 88(1.1)(c), (d), (1.2)): its non-capital loss in dollars and its net
     * capital loss in full, and the day its subsidiary's winding-up commenced (none where the case doesn't give it).
     */
    private record Part(@Nullable LocalDate commenced, BigDecimal nonCapital, BigDecimal netCapitalInFull) {}

    /**
     * The losses deemed of this year by subsidiary: a group's subsidiary's ({@code receivedOfTheYear}), and the rest,
     * the subsidiary's outside the request, whose winding-up commenced on its row's day, or its distribution's where the
     * row gives none (the request's row reads it so). Each subsidiary's own commencement sets the years its part
     * reaches (s. 88(1.1), (1.2): "commencing after the commencement of the winding-up"), so the parts are kept apart,
     * the one reaching the fewest years first (its winding-up commenced the latest, or on no day given: the engine's
     * convention, {@link #requested}).
     */
    private static List<Part> deemedParts(CorporateTaxCase c) {
        var losses = c.losses();
        BigDecimal nonCapital = Vintages.total(Vintages.ofThisYear(losses.nonCapitalTransferred()));
        BigDecimal netCapital = NetCapitalLosses.ofThisYearInFull(c);
        var parts = new ArrayList<Part>();
        var received = losses.receivedOfTheYear();
        if (received != null) {
            BigDecimal inFull = Amounts.atTheCent(
                    received.netCapital().divide(NetCapitalLosses.rateOfTheYear(c, c.taxYearEnd()), Amounts.MC));
            parts.add(new Part(received.commenced(), received.nonCapital(), inFull));
            nonCapital = nonCapital.subtract(received.nonCapital());
            netCapital = netCapital.subtract(inFull);
        }
        LocalDate outside = losses.windingUpCommenced() != null
                ? losses.windingUpCommenced()
                : c.payments().subsidiaryDistributed();
        parts.add(
                new Part(outside, nonCapital.max(BigDecimal.ZERO), Amounts.atTheCent(netCapital.max(BigDecimal.ZERO))));
        parts.sort(Comparator.comparing(Part::commenced, Comparator.nullsFirst(Comparator.reverseOrder())));
        return parts;
    }

    /**
     * Which of the three years before this one each part may be carried back to: those that commenced after its
     * subsidiary's winding-up commenced (s. 88(1.1)(c), (d), (1.2)); none where the case doesn't give the day.
     */
    private static boolean[][] reaching(CorporateTaxCase c, List<Part> parts) {
        var reaching = new boolean[parts.size()][CorporateTaxLaw.CARRY_BACK_YEARS];
        for (int j = 0; j < parts.size(); j++) {
            LocalDate commenced = parts.get(j).commenced();
            for (int k = 1; commenced != null && k <= CorporateTaxLaw.CARRY_BACK_YEARS; k++) {
                reaching[j][k - 1] = TaxationYears.start(c, k).isAfter(commenced);
            }
        }
        return reaching;
    }

    /**
     * What lines 951 to 953 grant, unrounded, of the year's own capital loss {@code ownLoss} and the net capital losses
     * deemed of the year in full (as {@link #requested(List, BigDecimal[], boolean[][])}): beside the preceding years,
     * a request past them is refused (PrecedingYearsModel), not cut.
     */
    public static List<BigDecimal> capitalCarryBackGranted(CorporateTaxCase c, BigDecimal ownLoss) {
        var parts = deemedParts(c);
        return requested(
                capitalCarryBackLines(c.losses(), Schedule6.of(c).inclusionRate()),
                pools(ownLoss, parts.stream().map(Part::netCapitalInFull).toArray(BigDecimal[]::new)),
                reaching(c, parts));
    }

    /**
     * Lines 951 to 953 as asked: each as given, or a net capital loss carried back (s. 111(1)(b)) in full, over the
     * inclusion rate it is deducted at (s. 38(a)), in dollars.
     */
    private static List<BigDecimal> capitalCarryBackLines(CorporateTaxCase.Losses losses, BigDecimal yearsRate) {
        var lines = new ArrayList<BigDecimal>();
        for (int i = 0; i < 3; i++) {
            BigDecimal net = losses.netCapitalCarryBack().get(i);
            lines.add(
                    net.signum() > 0
                            ? Amounts.line(divideByRate(net, yearsRate))
                            : Amounts.line(losses.capitalCarryBack().get(i)));
        }
        return lines;
    }

    /** Exact rational division for 2/3 (avoiding 1.4999... rounding down on half-dollar ties), else {@code Amounts.MC}. */
    private static BigDecimal divideByRate(BigDecimal amount, BigDecimal rate) {
        if (rate.compareTo(BigDecimal.valueOf(2).divide(BigDecimal.valueOf(3), Amounts.MC)) == 0) {
            return amount.multiply(BigDecimal.valueOf(3)).divide(BigDecimal.valueOf(2), Amounts.MC);
        }
        return amount.divide(rate, Amounts.MC);
    }
}
