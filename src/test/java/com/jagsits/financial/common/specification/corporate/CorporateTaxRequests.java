package com.jagsits.financial.common.specification.corporate;

import static com.jagsits.financial.common.specification.Generators.all;
import static com.jagsits.financial.common.specification.Generators.between;
import static com.jagsits.financial.common.specification.Generators.centsUpTo;
import static com.jagsits.financial.common.specification.Generators.chance;
import static com.jagsits.financial.common.specification.Generators.longsBetween;
import static com.jagsits.financial.common.specification.Generators.optional;
import static com.jagsits.financial.common.specification.Generators.sometimes;

import com.jagsits.financial.common.specification.property.Arbitraries;
import com.jagsits.financial.common.specification.property.Arbitrary;
import com.jagsits.financial.common.specification.property.Builders;
import com.jagsits.financial.common.specification.property.Combinators;
import com.jagsits.financial.common.specification.property.Tuple;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * The corporate tax comparison's requests (the corporate tax design's A8, in the history), drawn stage by stage on the
 * shared draws (common.specification.Generators), each stage a flatMap from the request so far, drawn without
 * edge cases ({@link #at}): a group of one to three members of one calendar year, each member's year
 * (its dates, statements, claims, dividends, losses, gifts, association, balance sheet, personal services), its
 * accounts (the refundable taxes, the pool, the capital dividend account, a reassessment at times), its payments' facts
 * and a wind-up at times; then the group's facts (an associate outside it, column 5's shares, a member paying another a
 * dividend or capital dividends, a member distributed to or wound up into another); then each wind-up's elections and
 * its cash; then each member's schedule.
 *
 * <p>Every election the request takes is given (the pure path is the one compared): the claims (Schedule 2 line 260,
 * Schedule 4 lines 130 and 225), Schedule 1 line 407, T2 line 632, Schedule 23's percentages (each associated member's
 * and the outside associates'), the wind-up's {@code fundsDistributed}, its capital dividend elected on and its
 * eligible designation, s. 185.1(2)'s election, the instalment frequency and options (federal and the province's) with
 * their estimate and second base. Those the request doesn't take yet are drawn here as their sections land: Schedule
 * 6's rows (A1), the s. 88(1)(d) bump's designation, s. 88(1.1)(f), s. 184(3) on a wind-up and Part B's draws (B8)
 * ({@link #partB}).
 *
 * <p>Every request drawn is valid. Only the year's tax gives what a winding-up corporation has, so its cash is set
 * from the model's year for the payout drawn to be all it has ({@link #fitted}); its capital dividend and designation
 * are bounded by the model's s. 84(2) dividend and accounts for that payout, and a quarterly schedule is drawn only
 * where the model's year qualifies for it ({@link #scheduled}): a request past them is refused, and refusals are
 * {@code refusesAsTheModel}'s.
 */
// DataFlowIssue: a combination passes each draw its arbitrary makes, never null.
@SuppressWarnings("DataFlowIssue")
public final class CorporateTaxRequests {

    private static final BigDecimal CENT = new BigDecimal("0.01");

    private CorporateTaxRequests() {}

    /**
     * The comparison's groups whose paying member keeps its safe income account ({@link #withSafeIncomeAccounts}): the
     * safe income properties' draws.
     */
    public static Arbitrary<CorporateTaxGroup> keepingSafeIncome() {
        return groups().filter(g -> g.rowsFromMembers(0).stream().anyMatch(n -> g.fromAMemberKeepingItsAccount(0, n)));
    }

    /** The comparison's groups, a paying member keeping its safe income account where it's drawn to. */
    public static Arbitrary<CorporateTaxGroup> groups() {
        return between(2026, 2029)
                .flatMap(year -> at(members(year)))
                .flatMap(members -> at(group(members)))
                .flatMap(g -> at(withLawChanges(g)))
                .flatMap(g -> at(assignedBetweenMembers(g)))
                .map(CorporateTaxRequests::assignedWithinTheLimits)
                .flatMap(g -> at(relations(g)))
                .flatMap(g -> at(withSafeIncomeAccounts(g)))
                .flatMap(g -> at(onTheStatements(g)))
                .flatMap(g -> at(elected(g)))
                .map(CorporateTaxRequests::fitted)
                .flatMap(g -> at(bumped(g)))
                .flatMap(g -> at(withPrecedingYears(g)))
                // After every stage that moves a payer's figures; its s. 55(2) gain moves the recipient's tax.
                .flatMap(g -> at(refundedOnConnected(g)))
                .map(CorporateTaxRequests::fitted)
                .map(CorporateTaxRequests::refitted)
                .flatMap(g -> at(pastTheOwnLoss(g)))
                .map(CorporateTaxRequests::fitted)
                .flatMap(g -> at(scheduled(g)));
    }

    /**
     * Half the time, a member with preceding years and a subsidiary's loss deemed of this year (s. 88(1.1), (1.2);
     * {@link #withDeemedOfTheYear}) carries back past its own loss into the deemed part: one line of a year it filed in raised so the lines
     * total its own loss and a part of the deemed one, kept where Schedule 4 grants it all (the year the deemed part
     * reaches, its order: Schedule4.requested), so the grant's order is compared at random; the refusal past it is the
     * comparison's refusing draws' ({@link #pastTheOwnLoss(CorporateTaxGroup, int, int, BigDecimal)}). Drawn after
     * the refit, which cuts to the own loss.
     */
    private static Arbitrary<CorporateTaxGroup> pastTheOwnLoss(CorporateTaxGroup g) {
        if (g.precedingYears().isEmpty()) {
            return Arbitraries.just(g);
        }
        var matched = PrecedingYearsModel.matched(g);
        Arbitrary<CorporateTaxGroup> drawn = Arbitraries.just(g);
        for (int i = 0; i < g.members().size(); i++) {
            int member = i;
            var filed = filedOffsets(matched, i);
            var c = g.members().get(i);
            boolean outside = c.payments().subsidiaryDistributed() != null;
            if (filed.isEmpty() || (!outside && deemedOfTheYear(c).signum() <= 0)) {
                continue;
            }
            drawn = drawn.flatMap(so -> at(withDeemedOfTheYear(so, member, filed))
                    .flatMap(withDeemed -> {
                        BigDecimal deemed = deemedOfTheYear(withDeemed.members().get(member));
                        if (deemed.signum() <= 0) {
                            return Arbitraries.just(withDeemed);
                        }
                        Arbitrary<BigDecimal> part = between(1, 100)
                                .map(pct -> deemed.multiply(BigDecimal.valueOf(pct, 2))
                                        .setScale(0, RoundingMode.DOWN)
                                        .max(BigDecimal.ONE));
                        return Combinators.combine(chance(1, 1), Arbitraries.of(filed), part)
                                .as((raise, offset, beyond) -> {
                                    if (!raise) {
                                        return withDeemed;
                                    }
                                    var raised = pastTheOwnLoss(withDeemed, member, offset, beyond);
                                    return PrecedingYearsModel.refusals(raised).isEmpty() ? raised : withDeemed;
                                });
                    }));
        }
        return drawn;
    }

    /**
     * For a member a subsidiary outside the request was wound up into: half the time, where none of its losses is
     * deemed of this year, one of its net capital losses deemed of it (s. 88(1.2), the subsidiary's loss year ending in
     * this one), at the cent; and half the time its winding-up commenced a day to 60 days before one of the years before
     * that a preceding-year entry holds began (else it commenced last year at the earliest, and the deemed part reaches
     * none of them: s. 88(1.1)(c), (d), (1.2), "any taxation year commencing after the commencement"). Neither moves
     * this year's Part I (s. 111(1)(b) takes "preceding" and "following" years' losses; this year began after either
     * day), so nothing fitted moves; lines 901 to 903 and 951 to 953 may carry the deemed part back.
     */
    private static Arbitrary<CorporateTaxGroup> withDeemedOfTheYear(CorporateTaxGroup g, int i, List<Integer> filed) {
        var c = g.members().get(i);
        LocalDate distributed = c.payments().subsidiaryDistributed();
        if (distributed == null) {
            return Arbitraries.just(g);
        }
        Arbitrary<BigDecimal> amount = Arbitraries.bigDecimals()
                .between(new BigDecimal("0.01"), BigDecimal.valueOf(50_000))
                .ofScale(2);
        return Combinators.combine(chance(1, 1), amount, chance(1, 1), Arbitraries.of(filed), between(1, 60))
                .as((add, net, earlier, offset, days) -> {
                    var losses = c.losses().toBuilder();
                    if (add && deemedOfTheYear(c).signum() <= 0) {
                        var capital = new ArrayList<>(c.losses().netCapitalLossesTransferred());
                        capital.add(new CorporateTaxCase.NetCapitalLoss(0, net, CorporateTaxLaw.INCLUSION_RATE));
                        losses.netCapitalLossesTransferred(capital);
                    }
                    if (earlier) {
                        LocalDate given = c.losses().windingUpCommenced();
                        LocalDate before = TaxationYears.start(c, offset + 1).minusDays(days);
                        losses.windingUpCommenced(given == null || before.isBefore(given) ? before : given);
                    }
                    return with(g, i, c.toBuilder().losses(losses.build()).build());
                });
    }

    /** The years before the member's that a preceding-year entry holds, 0 the first. */
    public static List<Integer> filedOffsets(PrecedingYearsModel.Matched matched, int member) {
        var filed = new ArrayList<Integer>();
        for (int offset = 0; offset < CorporateTaxLaw.CARRY_BACK_YEARS; offset++) {
            if (matched.held(member, offset) != null) {
                filed.add(offset);
            }
        }
        return filed;
    }

    /**
     * A subsidiary's loss deemed of the member's year, in full, in dollars: its net capital loss where there is one
     * (lines 951 to 953 carry it back), else its non-capital loss (lines 901 to 903).
     */
    public static BigDecimal deemedOfTheYear(CorporateTaxCase c) {
        BigDecimal capital = NetCapitalLosses.ofThisYearInFull(c).setScale(0, RoundingMode.DOWN);
        return capital.signum() > 0
                ? capital
                : Amounts.line(Vintages.total(Vintages.ofThisYear(c.losses().nonCapitalTransferred())))
                        .setScale(0, RoundingMode.DOWN);
    }

    /**
     * The group with member {@code i}'s carry-back line at {@code offset} raised so its lines total its own loss and
     * {@code beyond} more, into a subsidiary's loss deemed of the year ({@link #deemedOfTheYear}) and past it where
     * {@code beyond} is more than that.
     */
    public static CorporateTaxGroup pastTheOwnLoss(CorporateTaxGroup g, int i, int offset, BigDecimal beyond) {
        var c = g.members().get(i);
        boolean capital = NetCapitalLosses.ofThisYearInFull(c)
                        .setScale(0, RoundingMode.DOWN)
                        .signum()
                > 0;
        var own = g.toBuilder().precedingYears(List.of()).build();
        BigDecimal ownLoss = (capital ? ownCapitalLoss(own.member(i)) : PrecedingYearsModel.nonCapitalLossLeft(g, i))
                .max(BigDecimal.ZERO)
                .setScale(0, RoundingMode.DOWN);
        return with(g, i, raised(c, capital, offset, ownLoss.add(beyond)));
    }

    /** The member's carry-back lines with the one at {@code offset} raised so the lines total {@code total} in full. */
    private static CorporateTaxCase raised(CorporateTaxCase c, boolean capital, int offset, BigDecimal total) {
        var l = c.losses();
        if (!capital) {
            var lines = new ArrayList<>(l.nonCapitalCarryBack());
            // The Part IV lines (911 to 913) draw on the same loss.
            BigDecimal others = Amounts.sum(Amounts.lines(lines))
                    .subtract(Amounts.line(lines.get(offset)))
                    .add(Amounts.sum(Amounts.lines(l.nonCapitalCarryBackForPartIV())));
            lines.set(offset, total.subtract(others).max(BigDecimal.ZERO));
            return c.toBuilder()
                    .losses(l.toBuilder().nonCapitalCarryBack(lines).build())
                    .build();
        }
        var full = new ArrayList<>(l.capitalCarryBack());
        var net = new ArrayList<>(l.netCapitalCarryBack());
        boolean asNet = net.stream().anyMatch(v -> v.signum() > 0);
        BigDecimal others = BigDecimal.ZERO;
        for (int k = 0; k < CorporateTaxLaw.CARRY_BACK_YEARS; k++) {
            if (k != offset) {
                others = others.add(net.get(k).signum() > 0 ? inFull(net.get(k)) : Amounts.line(full.get(k)));
            }
        }
        BigDecimal line = total.subtract(others).max(BigDecimal.ZERO);
        if (asNet) {
            full.set(offset, BigDecimal.ZERO);
            net.set(offset, line.multiply(CorporateTaxLaw.INCLUSION_RATE).setScale(2, RoundingMode.HALF_UP));
        } else {
            net.set(offset, BigDecimal.ZERO);
            full.set(offset, line);
        }
        return c.toBuilder()
                .losses(l.toBuilder()
                        .capitalCarryBack(full)
                        .netCapitalCarryBack(net)
                        .build())
                .build();
    }

    /**
     * The refunds on connected rows refitted once they are all drawn: each recipient's was drawn within its payer's
     * refund before the payer's own refunds were drawn, and a payer's refund makes more of its dividend a gain (s.
     * 55(2)), which moves its own return and so its dividend refund (s. 129(1)), the Part IV in respect of what it paid
     * (s. 186(1)(b)). Each member's carry-back is refitted to its loss too: that gain can leave less loss than the
     * carry-back was drawn within (s. 111(1)(a), (3)(a)). Lines 901 to 903 then 911 to 913 are cut to the non-capital
     * loss left, lines 951 to 953 to the capital loss (line 210), each loss the one the year files with its preceding
     * years reassessed (a payer's own carry-back lowers the RDTOH its year opens with, s. 129(4), so its refund, and
     * the recipient's gain rises as its Part IV falls), each in its order, and the refunds to the Part IV the payer's final return leaves
     * the dividend; refitted until nothing moves.
     */
    private static CorporateTaxGroup refitted(CorporateTaxGroup g) {
        for (int round = 0; round < 4; round++) {
            var cut = withRefundsWithinPartIV(g.precedingYears().isEmpty() ? g : withCarryBacksWithinLosses(g));
            if (cut.equals(g)) {
                return g;
            }
            g = fitted(cut);
        }
        return g;
    }

    private static CorporateTaxGroup withCarryBacksWithinLosses(CorporateTaxGroup g) {
        @Nullable List<T2> filed = null;
        var members = new ArrayList<CorporateTaxCase>(g.members().size());
        for (int i = 0; i < g.members().size(); i++) {
            var c = g.members().get(i);
            var l = c.losses();
            var nonCapital = l.nonCapitalCarryBack();
            var forPartIV = l.nonCapitalCarryBackForPartIV();
            if (Stream.concat(nonCapital.stream(), forPartIV.stream()).anyMatch(v -> v.signum() > 0)) {
                if (filed == null) {
                    filed = g.fileWithPrecedingYears().returns();
                }
                BigDecimal left =
                        filed.get(i).schedule4().nonCapitalOwnLossLeft().setScale(0, RoundingMode.DOWN);
                nonCapital = within(nonCapital, left);
                left = left.subtract(nonCapital.stream().reduce(BigDecimal.ZERO, BigDecimal::add));
                forPartIV = within(forPartIV, left);
            }
            var full = l.capitalCarryBack();
            var net = l.netCapitalCarryBack();
            if (Stream.concat(full.stream(), net.stream()).anyMatch(v -> v.signum() > 0)) {
                if (filed == null) {
                    filed = g.fileWithPrecedingYears().returns();
                }
                BigDecimal left = filed.get(i)
                        .schedule4()
                        .capitalCurrentYear()
                        .max(BigDecimal.ZERO)
                        .setScale(0, RoundingMode.DOWN);
                var fullCut = new ArrayList<>(full);
                var netCut = new ArrayList<>(net);
                for (int k = 0; k < Math.max(full.size(), net.size()); k++) {
                    if (k < net.size() && net.get(k).signum() > 0) {
                        // A net line's loss in full is the net over the inclusion rate.
                        if (inFull(net.get(k)).compareTo(left) > 0) {
                            netCut.set(
                                    k,
                                    left.multiply(CorporateTaxLaw.INCLUSION_RATE)
                                            .setScale(2, RoundingMode.DOWN));
                        }
                        left = left.subtract(inFull(netCut.get(k)));
                    } else if (k < full.size() && full.get(k).signum() > 0) {
                        if (Amounts.line(full.get(k)).compareTo(left) > 0) {
                            fullCut.set(k, left);
                        }
                        left = left.subtract(Amounts.line(fullCut.get(k)));
                    }
                }
                full = fullCut;
                net = netCut;
            }
            members.add(c.toBuilder()
                    .losses(l.toBuilder()
                            .nonCapitalCarryBack(nonCapital)
                            .nonCapitalCarryBackForPartIV(forPartIV)
                            .capitalCarryBack(full)
                            .netCapitalCarryBack(net)
                            .build())
                    .build());
        }
        return g.toBuilder().members(members).build();
    }

    private static BigDecimal inFull(BigDecimal net) {
        return Amounts.line(net.divide(CorporateTaxLaw.INCLUSION_RATE, Amounts.MC));
    }

    /** Whole-dollar lines cut, in their order, to {@code most} in all (a line within it kept as it was). */
    private static List<BigDecimal> within(List<BigDecimal> lines, BigDecimal most) {
        var cut = new ArrayList<BigDecimal>(lines.size());
        BigDecimal left = most.max(BigDecimal.ZERO);
        for (var line : lines) {
            BigDecimal kept = line.compareTo(left) <= 0 ? line : left;
            cut.add(kept);
            left = left.subtract(kept);
        }
        return cut;
    }

    /** Each connected row's refund cut to the Part IV in respect of it, as {@link #refundedOnConnected} draws it. */
    private static CorporateTaxGroup withRefundsWithinPartIV(CorporateTaxGroup g) {
        var adjusted =
                g.precedingYears().isEmpty() ? g : g.fileWithPrecedingYears().adjustedLossYear();
        var members = new ArrayList<CorporateTaxCase>(g.members().size());
        for (int i = 0; i < g.members().size(); i++) {
            var raw = g.members().get(i);
            if (raw.dividendsReceived().stream().noneMatch(d -> d.partIVRefunded() != null && d.connected())) {
                members.add(raw);
                continue;
            }
            var partIV = SafeIncomeModel.partIV(adjusted.member(i));
            var rows = new ArrayList<>(raw.dividendsReceived());
            boolean changed = false;
            for (int n = 0; n < rows.size() && n < partIV.size(); n++) {
                var d = rows.get(n);
                var refunded = d.partIVRefunded();
                BigDecimal most = partIV.get(n).setScale(2, RoundingMode.DOWN);
                if (d.connected() && refunded != null && refunded.compareTo(most) > 0) {
                    rows.set(n, d.toBuilder().partIVRefunded(most).build());
                    changed = true;
                }
            }
            members.add(changed ? raw.toBuilder().dividendsReceived(rows).build() : raw);
        }
        return g.toBuilder().members(members).build();
    }

    /**
     * A quarter of the members with the statements' gain or loss on disposal given (Schedule 1 lines 401 and 111): the
     * Act's (its gains and gifted securities' gains, so the same as left out), or less by a loss the Act suspends or
     * reduces (s. 40(3.4), 112(3)(b)), or more; a gain or a loss, never both. The tax reads them only through the
     * dollars Schedule 1 writes (A and lines 111 and 401, each rounded), so they are drawn before a winding-up's cash
     * is fitted to its year.
     */
    private static Arbitrary<CorporateTaxGroup> onTheStatements(CorporateTaxGroup g) {
        return at(all(g.members().size(), i -> {
                    var c = g.members().get(i);
                    var s = c.statements();
                    BigDecimal act = s.capitalGains().add(s.giftedSecuritiesCapitalGains());
                    Arbitrary<BigDecimal> books = Arbitraries.frequencyOf(
                            Tuple.of(1, Arbitraries.just(act)),
                            Tuple.of(2, amount(100_000).map(act::subtract)),
                            Tuple.of(1, amount(50_000).map(act::add)),
                            Tuple.of(1, zero()));
                    return at(optional(3, 1, books))
                            .map(b -> b.isEmpty()
                                    ? c
                                    : c.toBuilder()
                                            .statements(s.toBuilder()
                                                    .gainOnDisposalOfAssets(
                                                            b.get().signum() >= 0 ? b.get() : null)
                                                    .lossOnDisposalOfAssets(
                                                            b.get().signum() < 0
                                                                    ? b.get().negate()
                                                                    : null)
                                                    .build())
                                            .build());
                }))
                .map(ms -> g.toBuilder().members(ms).build());
    }

    /** One member's year alone, its accounts and its schedule: the model's properties' years. */
    public static Arbitrary<CorporateTaxCase> years() {
        return between(2024, 2027)
                .flatMap(year -> at(member(year)))
                .flatMap(c -> at(scheduled(
                        CorporateTaxGroup.builder().members(List.of(c)).build())))
                .map(g -> g.members().getFirst());
    }

    /**
     * A stage drawn for each request, without edge cases: the shared draws weigh their own regions.
     */
    private static <T> Arbitrary<T> at(Arbitrary<T> arbitrary) {
        return arbitrary.withoutEdgeCases();
    }

    // The members.

    /** One member two times in three, else two or three, every one's year ending in the first's calendar year. */
    private static Arbitrary<List<CorporateTaxCase>> members(int year) {
        return Combinators.combine(member(year), Arbitraries.frequency(Tuple.of(4, 1), Tuple.of(1, 2), Tuple.of(1, 3)))
                .as((first, count) -> Tuple.of(first, count))
                .flatMap(t -> {
                    int end = t.get1().taxYearEnd().getYear();
                    Arbitrary<CorporateTaxCase> other =
                            member(year).filter(c -> c.taxYearEnd().getYear() == end);
                    return at(all(t.get2() - 1, i -> other).map(others -> {
                        var members = new ArrayList<CorporateTaxCase>();
                        members.add(t.get1());
                        members.addAll(others);
                        return List.copyOf(members);
                    }));
                });
    }

    /** A member: its year, its accounts, its payments' facts and, one in six not reassessed, a wind-up. */
    private static Arbitrary<CorporateTaxCase> member(int year) {
        return dates(year)
                .flatMap(d -> at(statements(d[0], d[1]).flatMap(s -> at(year(d[0], d[1], s)))))
                .flatMap(c -> at(accounts(c)))
                .flatMap(c -> at(withClaims(c)))
                .flatMap(c -> at(Combinators.combine(
                                payments(c.taxYearStart()),
                                c.asAssessed() == null
                                        ? optional(5, 1, windUp(c.taxYearEnd()))
                                        : Arbitraries.just(Optional.<WindUpModel.Facts>empty()))
                        .as((p, w) ->
                                c.toBuilder().payments(p).windUp(w.orElse(null)).build())))
                .flatMap(c -> at(woundUpInto(c)))
                .flatMap(c -> at(Arbitraries.frequencyOf(
                        Tuple.of(7, Arbitraries.just(c)), Tuple.of(1, Arbitraries.just(firstYear(c))))))
                .flatMap(c -> at(windowEdges(c)))
                .map(CorporateTaxRequests::withYearEndsWhereNeeded);
    }

    /** The irregular year the window's ends are given with ({@link #windowEdges}). */
    private enum Irregular {
        SHORT,
        FIFTY_THREE_WEEKS,
        OLD_LOSS_YEAR
    }

    /**
     * The last days of loss years at the edges of s. 111(1)(a)'s periods (CorporateTaxLaw.nonCapitalLossYears): 7 years
     * to March 22, 2004, 10 from March 23, 10 to the end of 2005, 20 from 2006.
     */
    private static final List<LocalDate> OLD_LOSS_YEARS = Stream.of(
                    "2004-03-22", "2004-03-23", "2005-12-31", "2006-01-01")
            .map(LocalDate::parse)
            .toList();

    /**
     * The windows' edges in the corporation's taxation years (the corporate tax design, rule 1): a quarter of the
     * members with a year before, non-capital losses at their 20th and 21st preceding taxation years (s. 111(1)(a):
     * deductible, then expired) and gifts at their 5th and 6th (s. 110.1(1)(a)); a third of those with their year ends
     * given ({@code opening.taxationYearEnds}), one of them irregular: a short year anywhere from the second year back
     * to the twenty-first, or a 53-week year skipping a calendar year at a window's edge (the 5th, 6th, 20th or 21st).
     * A subsidiary wound up into it carries its losses by these years (s. 88(1.1)(c), (d)). Or its years ending, a year
     * at a time, back to one ending on an old loss year's edge ({@link #OLD_LOSS_YEARS}), with a non-capital loss of
     * that year and of the year before it: their periods by their loss years. Not beside Reg. 5301(3)(b)'s longer
     * year, which names a year end of its own.
     */
    private static Arbitrary<CorporateTaxCase> windowEdges(CorporateTaxCase c) {
        if (!c.payments().precedingYear()) {
            return Arbitraries.just(c);
        }
        Arbitrary<CorporateTaxCase> edges = Combinators.combine(
                        dollars(80_000).list().ofSize(2),
                        dollars(20_000).list().ofSize(2),
                        Arbitraries.frequencyOf(
                                Tuple.of(2, Arbitraries.just(Optional.<Tuple.Tuple2<Irregular, Integer>>empty())),
                                Tuple.of(
                                        c.payments().longerYear() == null ? 1 : 0,
                                        Arbitraries.oneOf(
                                                between(2, 21).map(j -> Optional.of(Tuple.of(Irregular.SHORT, j))),
                                                Arbitraries.of(5, 6, 20, 21)
                                                        .map(j ->
                                                                Optional.of(Tuple.of(Irregular.FIFTY_THREE_WEEKS, j))),
                                                between(0, OLD_LOSS_YEARS.size() - 1)
                                                        .map(j -> Optional.of(Tuple.of(Irregular.OLD_LOSS_YEAR, j)))))),
                        between(40, 300))
                .as((nonCapital, gifts, irregular, days) -> {
                    var losses = new ArrayList<>(c.losses().nonCapitalLosses());
                    var carried = new ArrayList<>(c.gifts().carriedForward());
                    for (int i = 0; i < 2; i++) {
                        losses.add(CorporateTaxCase.ByYear.builder()
                                .yearsBefore(CorporateTaxLaw.NON_CAPITAL_LOSS_YEARS + i)
                                .amount(nonCapital.get(i))
                                .build());
                        carried.add(CorporateTaxCase.ByYear.builder()
                                .yearsBefore(CorporateTaxLaw.GIFT_YEARS + i)
                                .amount(gifts.get(i))
                                .build());
                    }
                    var edged = c.toBuilder()
                            .losses(c.losses().toBuilder()
                                    .nonCapitalLosses(losses)
                                    .build())
                            .gifts(c.gifts().toBuilder().carriedForward(carried).build())
                            .build();
                    var old = irregular.filter(t -> t.get1() == Irregular.OLD_LOSS_YEAR);
                    if (old.isPresent()) {
                        var ends = oldLossYearEnds(
                                edged, OLD_LOSS_YEARS.get(old.get().get2()));
                        var withOld = new ArrayList<>(losses);
                        for (int i = 0; i < 2; i++) {
                            withOld.add(CorporateTaxCase.ByYear.builder()
                                    .yearsBefore(ends.size() - 1 + i)
                                    .amount(nonCapital.get(1 - i))
                                    .build());
                        }
                        return edged.toBuilder()
                                .losses(edged.losses().toBuilder()
                                        .nonCapitalLosses(withOld)
                                        .build())
                                .payments(edged.payments().toBuilder()
                                        .taxationYearEnds(ends)
                                        .build())
                                .build();
                    }
                    return irregular
                            .map(t -> edged.toBuilder()
                                    .payments(edged.payments().toBuilder()
                                            .taxationYearEnds(irregularEnds(edged, t.get1(), t.get2(), days))
                                            .build())
                                    .build())
                            .orElse(edged);
                });
        return Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.just(c)), Tuple.of(1, edges));
    }

    /**
     * Its year ends, oldest first: this year's opening's last day and last year's start's day before as they are, then
     * a year back at a time to the last after {@code edge}, then {@code edge} and the year before it; past the oldest
     * vintage the other draws give (each at the 22nd year back at most, the edge at the 21st at least).
     */
    private static List<LocalDate> oldLossYearEnds(CorporateTaxCase c, LocalDate edge) {
        var ends = new ArrayList<>(TaxationYears.ends(c, 2));
        while (ends.getLast().minusYears(1).isAfter(edge)) {
            ends.add(ends.getLast().minusYears(1));
        }
        ends.add(edge);
        ends.add(edge.minusYears(1));
        var oldestFirst = new ArrayList<>(ends);
        java.util.Collections.reverse(oldestFirst);
        return oldestFirst;
    }

    /**
     * Its year ends, oldest first, back past its oldest vintage: this year's opening's last day and last year's start's
     * day before as they are, then a year back at a time but the {@code j}-th year back: a short year of {@code days}
     * days, or a 53-week year (371 days, s. 249.1(1)(a)'s most) ending in the first days of a January, so that no year
     * ends in the calendar year before (the year before it ending two calendar years back).
     */
    private static List<LocalDate> irregularEnds(CorporateTaxCase c, Irregular kind, int j, int days) {
        int oldest = CorporateTaxLaw.NON_CAPITAL_LOSS_YEARS + 2;
        for (var v : Stream.of(
                        c.losses().nonCapitalLosses(),
                        c.losses().nonCapitalTransferred(),
                        c.gifts().carriedForward())
                .flatMap(List::stream)
                .toList()) {
            oldest = Math.max(oldest, v.yearsBefore() + 1);
        }
        for (var v : c.losses().earlierNetCapitalLosses()) {
            oldest = Math.max(oldest, v.yearsBefore() + 1);
        }
        var ends = new ArrayList<>(TaxationYears.ends(c, 2));
        while (ends.size() < oldest) {
            LocalDate end = ends.getLast();
            int k = ends.size();
            if (k == j && kind == Irregular.SHORT) {
                ends.add(end.minusDays(days));
            } else if (k + 1 == j && kind == Irregular.FIFTY_THREE_WEEKS) {
                // The j-th ends on a January 3, the year after it 371 days at most; the one before, 371 days back.
                LocalDate january = LocalDate.of(end.getYear() - 1, 1, 3);
                LocalDate fiftyThree = ChronoUnit.DAYS.between(january, end) <= TaxationYears.MOST_DAYS
                        ? january
                        : january.plusYears(1);
                ends.add(fiftyThree);
                ends.add(fiftyThree.minusDays(TaxationYears.MOST_DAYS));
            } else {
                ends.add(end.minusYears(1));
            }
        }
        var oldestFirst = new ArrayList<>(ends);
        java.util.Collections.reverse(oldestFirst);
        return oldestFirst;
    }

    /**
     * Its year ends given ({@code opening.taxationYearEnds}) where last year's first day makes them other than one in
     * each calendar year (a short year beside another in one calendar year, or a 53-week year skipping one): the
     * request gives them then (the corporate tax design, rules 1); from the oldest vintage's year (the three
     * carry-backs reach at least) to the opening's last day.
     */
    static CorporateTaxCase withYearEndsWhereNeeded(CorporateTaxCase c) {
        var p = c.payments();
        LocalDate lastYearStart = p.lastYearStart();
        if (!p.precedingYear() || !p.taxationYearEnds().isEmpty() || lastYearStart == null) {
            return c;
        }
        int last = c.taxYearStart().minusDays(1).getYear();
        int before = lastYearStart.minusDays(1).getYear();
        if (before == last - 1) {
            return c;
        }
        int oldest = CorporateTaxLaw.CARRY_BACK_YEARS;
        for (var v : Stream.of(
                        c.losses().nonCapitalLosses(),
                        c.losses().nonCapitalTransferred(),
                        c.gifts().carriedForward())
                .flatMap(List::stream)
                .toList()) {
            oldest = Math.max(oldest, v.yearsBefore());
        }
        for (var v : Stream.concat(
                        c.losses().earlierNetCapitalLosses().stream(),
                        c.losses().netCapitalLossesTransferred().stream())
                .toList()) {
            oldest = Math.max(oldest, v.yearsBefore());
        }
        var ends = new ArrayList<>(TaxationYears.ends(c, oldest));
        java.util.Collections.reverse(ends);
        return c.toBuilder()
                .payments(p.toBuilder().taxationYearEnds(ends).build())
                .build();
    }

    /**
     * A subsidiary outside the request whose property was distributed to it last year (s. 88(1)), half the time passing
     * what its winding-up passes: s. 89(6)'s GRIP addition (nil a third of the time, as on the payout path; negative at
     * times), non-capital losses by one to three of the corporation's years in which they arose, within the 20 years
     * (s. 88(1.1)(c), (d), s. 111(1)(a)), and net capital losses by one to three of the corporation's years they are
     * deemed of (s. 88(1.2)), each of this year at times (its loss year ending in it: carried on), at the cent, at one
     * half (the row names no rate: each at the one in force for its year), beside its own earlier ones, of the same
     * years at times.
     */
    private static Arbitrary<CorporateTaxCase> woundUpInto(CorporateTaxCase c) {
        if (c.payments().subsidiaryDistributed() == null) {
            return Arbitraries.just(c);
        }
        Arbitrary<BigDecimal> grip = Arbitraries.frequencyOf(
                Tuple.of(1, zero()),
                Tuple.of(1, dollars(50_000).map(BigDecimal::negate)),
                Tuple.of(2, dollars(400_000)));
        Arbitrary<List<CorporateTaxCase.ByYear>> losses = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(List.<CorporateTaxCase.ByYear>of())),
                Tuple.of(
                        2,
                        Combinators.combine(between(0, 20), dollars(300_000))
                                .as((years, amount) -> CorporateTaxCase.ByYear.builder()
                                        .yearsBefore(years)
                                        .amount(amount)
                                        .build())
                                .list()
                                .ofMinSize(1)
                                .ofMaxSize(3)));
        return optional(
                        1,
                        1,
                        Combinators.combine(grip, losses, outsideNetCapitalLosses(), between(0, 800))
                                .as((addition, nonCapital, capital, days) -> c.toBuilder()
                                        .generalRateIncomePool(c.generalRateIncomePool().toBuilder()
                                                .postWindUp(addition)
                                                .build())
                                        .losses(c.losses().toBuilder()
                                                .nonCapitalTransferred(nonCapital)
                                                .netCapitalLossesTransferred(capital)
                                                .windingUpCommenced(commenced(c, days))
                                                .build())
                                        .build()))
                .map(o -> o.orElse(c));
    }

    /**
     * When an outside subsidiary's winding-up commenced (the row's windingUpCommenced), {@code days} before its
     * distribution day; none where {@code days} is past 400 (its distribution day, as the row reads it): the reach of
     * the carry-back of a loss deemed of this year (s. 88(1.1)(c), (d)).
     */
    private static @Nullable LocalDate commenced(CorporateTaxCase c, int days) {
        LocalDate distributed = c.payments().subsidiaryDistributed();
        return distributed == null || days > 400 ? null : distributed.minusDays(days);
    }

    /**
     * A subsidiary outside the request's net capital losses (s. 88(1.2)): none a third of the time, else one to three
     * by the corporation's years they are deemed of, this year to nine back (the earlier loss years' reach, so of one
     * year with its own at times), at the cent, at one half.
     */
    private static Arbitrary<List<CorporateTaxCase.NetCapitalLoss>> outsideNetCapitalLosses() {
        Arbitrary<CorporateTaxCase.NetCapitalLoss> one = Combinators.combine(
                        between(0, 9),
                        Arbitraries.bigDecimals()
                                .between(new BigDecimal("0.01"), BigDecimal.valueOf(100_000))
                                .ofScale(2))
                .as((years, amount) -> CorporateTaxCase.NetCapitalLoss.builder()
                        .yearsBefore(years)
                        .amount(amount)
                        .inclusionRate(CorporateTaxLaw.INCLUSION_RATE)
                        .build());
        return Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(List.<CorporateTaxCase.NetCapitalLoss>of())),
                Tuple.of(
                        2,
                        one.list()
                                .ofMinSize(1)
                                .ofMaxSize(3)
                                .uniqueElements(CorporateTaxCase.NetCapitalLoss::yearsBefore)));
    }

    /**
     * The corporation's first taxation year: no opening (its return carries nothing in), so every figure of a
     * preceding year nil or none, nothing carried back to one, no reassessment, its claims kept as drawn; no taxation
     * year of its ended in the last calendar year (s. 248(1) "balance-due day" (d)(i)(C)(II)).
     */
    private static PaymentsModel.Option withoutSecondBase(PaymentsModel.Option option) {
        return option == PaymentsModel.Option.SECOND_AND_FIRST_INSTALMENT_BASES
                ? PaymentsModel.Option.FIRST_INSTALMENT_BASE
                : option;
    }

    private static CorporateTaxCase firstYear(CorporateTaxCase c) {
        var losses = c.losses();
        var p = c.payments();
        return c.toBuilder()
                .statements(c.statements().toBuilder()
                        .earlierYearsRemunerationPaid(List.of())
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .nonCapitalLossClaim(losses.nonCapitalLossClaim())
                        .capitalLossClaim(losses.capitalLossClaim())
                        .build())
                .gifts(c.gifts().toBuilder().carriedForward(List.of()).build())
                .association(c.association().toBuilder()
                        .associatedLastYear(false)
                        .taxableCapitalLastYear(BigDecimal.ZERO)
                        .adjustedAggregateInvestmentIncomeLastYear(BigDecimal.ZERO)
                        .firstYearBusinessLimit(null)
                        .earlierYearsAdjustedAggregateInvestmentIncome(BigDecimal.ZERO)
                        .taxableCapitalCalendarYearBefore(BigDecimal.ZERO)
                        .adjustedAggregateInvestmentIncomeCalendarYearBefore(BigDecimal.ZERO)
                        .build())
                .investmentIncome(c.investmentIncome().toBuilder()
                        .erdtohPrior(BigDecimal.ZERO)
                        .nerdtohPrior(BigDecimal.ZERO)
                        .eligibleRefundPrior(BigDecimal.ZERO)
                        .nonEligibleRefundPrior(BigDecimal.ZERO)
                        .build())
                .generalRateIncomePool(c.generalRateIncomePool().toBuilder()
                        .postWindUp(BigDecimal.ZERO)
                        .gripPrior(BigDecimal.ZERO)
                        .eligibleDividendsPaidPrior(BigDecimal.ZERO)
                        .excessiveDesignationsPrior(BigDecimal.ZERO)
                        .priorYears(List.of())
                        .build())
                .capitalDividendAccount(c.capitalDividendAccount().toBuilder()
                        .opening(CapitalDividendAccountModel.Components.NONE)
                        .build())
                .asAssessed(null)
                .payments(p.toBuilder()
                        .federalTaxLastYear(BigDecimal.ZERO)
                        .provincialTaxLastYear(BigDecimal.ZERO)
                        .taxableIncomeLastYear(null)
                        .businessLimitLastYear(null)
                        .smallBusinessDeductionLastYear(false)
                        .taxOwingLastYear(BigDecimal.ZERO)
                        .partIIITaxOwingLastYear(BigDecimal.ZERO)
                        .yearBeforeLast(null)
                        .noTaxationYearEndedLastCalendarYear(true)
                        .lastYearStart(null)
                        .longerYear(null)
                        // The second base is the preceding year's first (Reg. 5301(2)), which the opening carries:
                        // none, so (iii)'s option is (ii)'s, both bases nil.
                        .option(withoutSecondBase(p.option()))
                        .secondInstalmentBase(null)
                        .provincialOption(withoutSecondBase(p.provincialOption()))
                        .provincialSecondInstalmentBase(null)
                        // A subsidiary's figures are the opening's (its woundUpSubsidiary).
                        .subsidiariesTaxableIncome(BigDecimal.ZERO)
                        .subsidiariesBusinessLimit(BigDecimal.ZERO)
                        .subsidiaryDistributed(null)
                        .subsidiaryFirstInstalmentBase(BigDecimal.ZERO)
                        .subsidiaryProvincialFirstInstalmentBase(BigDecimal.ZERO)
                        .precedingYear(false)
                        .build())
                .build();
    }

    /**
     * Half the years end on December 31; the rest at a month's end, June 30 the most often, or on a day of a month (52
     * or 53 weeks from a Saturday, say, is no month's end). A first or a last year is short; 357 days is 51 weeks (s.
     * 125(5)(b)). One in twelve starts about a leap February's end: on February 29 or March 1, after one or a year
     * after.
     */
    private static Arbitrary<LocalDate[]> dates(int year) {
        Arbitrary<LocalDate> end = Arbitraries.frequencyOf(
                Tuple.of(4, Arbitraries.just(LocalDate.of(year, 12, 31))),
                Tuple.of(2, Arbitraries.just(LocalDate.of(year, 6, 30))),
                Tuple.of(
                        1,
                        between(1, 12)
                                .map(m -> LocalDate.of(year, m, 1).plusMonths(1).minusDays(1))),
                Tuple.of(
                        1, Combinators.combine(between(1, 12), between(1, 28)).as((m, d) -> LocalDate.of(year, m, d))));
        Arbitrary<LocalDate[]> usual = end.flatMap(e -> at(Arbitraries.frequencyOf(
                        Tuple.of(1, between(30, 359).map(days -> e.minusDays(days))),
                        Tuple.of(1, between(355, 358).map(days -> e.minusDays(days))),
                        Tuple.of(1, between(364, 370).map(days -> e.minusDays(days))),
                        Tuple.of(3, Arbitraries.just(e.minusYears(1).plusDays(1))))
                .map(s -> new LocalDate[] {s, e})));
        Arbitrary<LocalDate[]> leap = Arbitraries.of(
                        LocalDate.parse("2024-02-29"),
                        LocalDate.parse("2024-03-01"),
                        LocalDate.parse("2025-03-01"),
                        LocalDate.parse("2028-02-29"),
                        LocalDate.parse("2028-03-01"),
                        LocalDate.parse("2029-03-01"))
                .flatMap(s -> at(Arbitraries.frequencyOf(
                                Tuple.of(1, between(30, 329).map(s::plusDays)),
                                Tuple.of(2, Arbitraries.just(PaymentsModel.monthsEnd(s, 12))))
                        .map(e -> new LocalDate[] {s, e})));
        return Arbitraries.frequencyOf(Tuple.of(11, usual), Tuple.of(1, leap));
    }

    private static Arbitrary<CorporateTaxCase.Statements> statements(LocalDate start, LocalDate end) {
        return Builders.withBuilder(CorporateTaxCase.Statements::builder)
                .use(Arbitraries.frequencyOf(
                        Tuple.of(1, signed(300_000, 1_500_000)), Tuple.of(4, signed(20_000, 1_500_000))))
                .in((b, v) -> b.businessIncome(v))
                .use(sometimes(2, amount(50_000)))
                .in((b, v) -> b.amortization(v))
                .use(sometimes(2, dollars(60_000)))
                .in((b, v) -> b.capitalCostAllowance(v))
                .use(sometimes(2, amount(30_000)))
                .in((b, v) -> b.mealsAndEntertainment(v))
                .use(sometimes(6, amount(10_000)))
                .in((b, v) -> b.longHaulTruckDriverMeals(v))
                .use(sometimes(3, amount(50_000)))
                .in((b, v) -> b.donations(v))
                .use(sometimes(3, amount(40_000)))
                .in((b, v) -> b.deniedPersonalServicesExpenses(v))
                .use(sometimes(2, amount(200_000)))
                .in((b, v) -> b.interest(v))
                .use(sometimes(3, amount(20_000)))
                .in((b, v) -> b.investmentExpenses(v))
                .use(sometimes(3, amount(60_000)))
                .in((b, v) -> b.foreignNonBusinessIncome(v))
                .use(sometimes(3, amount(15_000)))
                .in((b, v) -> b.foreignNonBusinessTaxPaid(v))
                .use(sometimes(3, signed(50_000, 120_000)))
                .in((b, v) -> b.rentalIncome(v))
                .use(schedule6()
                        .flatMap(g -> at(Combinators.combine(
                                        Arbitraries.just(g),
                                        g.gains().signum() == 0 ? zero() : sometimes(3, part(g.gains())))
                                .as(Tuple::of))))
                .in((b, v) -> b.capitalGains(v.get1().gains())
                        .schedule6(v.get1().parts())
                        .activeAssetCapitalGains(v.get2()))
                .use(sometimes(2, Arbitraries.frequencyOf(Tuple.of(1, amount(100)), Tuple.of(3, amount(100_000)))))
                .in((b, v) -> b.giftedSecuritiesCapitalGains(v))
                .use(sometimes(2, amount(100_000)))
                .in((b, v) -> b.incomeTaxes(v))
                .use(unpaidRemuneration(end))
                .in((b, v) -> b.unpaidRemuneration(v))
                .use(earlierYearsRemunerationPaid(start, end))
                .in((b, v) -> b.earlierYearsRemunerationPaid(v))
                .build(CorporateTaxCase.Statements.StatementsBuilder::build);
    }

    /** The year's gains, exact, and Schedule 6's parts their rows make, where the request gives them. */
    private record Gains(BigDecimal gains, Schedule6.@Nullable Parts parts) {}

    /**
     * Two thirds of years give Schedule 6's parts: each part one to four rows (a third of parts none), a fifth of rows
     * under $100 to reach the dollar's rounding, each part its rows as written (in dollars) and the gains their exact
     * sum. The rest give the gains alone, one row of Part 4.
     */
    private static Arbitrary<Gains> schedule6() {
        Arbitrary<BigDecimal> row =
                Arbitraries.frequencyOf(Tuple.of(1, signed(100, 100)), Tuple.of(4, signed(60_000, 120_000)));
        Arbitrary<List<BigDecimal>> part = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(List.of())),
                Tuple.of(2, row.list().ofMinSize(1).ofMaxSize(4)));
        Arbitrary<Gains> withParts = Combinators.combine(part, part, part)
                .as((shares, bonds, other) -> new Gains(
                        Amounts.sum(shares).add(Amounts.sum(bonds)).add(Amounts.sum(other)),
                        new Schedule6.Parts(written(shares), written(bonds), written(other))));
        Arbitrary<Gains> alone = sometimes(2, signed(200_000, 400_000)).map(g -> new Gains(g, null));
        return Arbitraries.frequencyOf(Tuple.of(1, alone), Tuple.of(2, withParts));
    }

    private static BigDecimal written(List<BigDecimal> rows) {
        return Amounts.sum(Amounts.lines(rows));
    }

    /**
     * A sixth of years owe salaries at the end, each paid the day before, on or after the 180th day, later or never.
     */
    private static Arbitrary<List<CorporateTaxCase.UnpaidRemuneration>> unpaidRemuneration(LocalDate end) {
        Arbitrary<@Nullable LocalDate> paid = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(null)),
                Tuple.of(1, Arbitraries.just(end.plusDays(179))),
                Tuple.of(1, Arbitraries.just(end.plusDays(180))),
                Tuple.of(1, Arbitraries.just(end.plusDays(181))),
                Tuple.of(1, between(1, 400).map(end::plusDays)));
        Arbitrary<CorporateTaxCase.UnpaidRemuneration> one = Combinators.combine(payment(80_000), paid)
                .as((amount, day) -> CorporateTaxCase.UnpaidRemuneration.builder()
                        .amount(amount)
                        .paid(day)
                        .build());
        return Arbitraries.frequencyOf(Tuple.of(5, Arbitraries.just(0)), Tuple.of(1, between(1, 3)))
                .flatMap(n -> at(one.list().ofSize(n)));
    }

    /** An eighth of years pay last year's salaries, on the 179th day after its end, the 180th, the 181st or later. */
    private static Arbitrary<List<CorporateTaxCase.EarlierYearRemuneration>> earlierYearsRemunerationPaid(
            LocalDate start, LocalDate end) {
        LocalDate earlier = yearBefore(end);
        Arbitrary<LocalDate> day = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(earlier.plusDays(179))),
                Tuple.of(1, Arbitraries.just(earlier.plusDays(180))),
                Tuple.of(1, Arbitraries.just(earlier.plusDays(181))),
                Tuple.of(1, between(1, 365).map(earlier::plusDays)));
        // Paid in the taxation year (s. 78(4)): a short year starts after some of those days.
        Arbitrary<List<CorporateTaxCase.EarlierYearRemuneration>> one = Combinators.combine(payment(60_000), day)
                .as((amount, d) -> List.of(CorporateTaxCase.EarlierYearRemuneration.builder()
                        .yearEnd(earlier)
                        .amount(amount)
                        .paid(d.isBefore(start) ? start : d)
                        .build()));
        return Arbitraries.frequencyOf(Tuple.of(7, Arbitraries.just(List.of())), Tuple.of(1, one));
    }

    /** Zero to three T5 slips carrying box 13 (interest) and box 18 (capital gains dividends). */
    private static Arbitrary<List<CorporateTaxCase.T5Slip>> t5Slips() {
        Arbitrary<CorporateTaxCase.T5Slip> one = Combinators.combine(
                        sometimes(2, amount(50_000)), sometimes(2, amount(50_000)))
                .as((interest, cgd) -> CorporateTaxCase.T5Slip.builder()
                        .payerId("payer")
                        .interest(interest)
                        .capitalGainsDividends(cgd)
                        .build());
        return Arbitraries.frequencyOf(Tuple.of(2, Arbitraries.just(0)), Tuple.of(1, between(1, 3)))
                .flatMap(n -> at(all(
                        n, i -> one.map(s -> s.toBuilder().payerId("t5-" + i).build()))));
    }

    /** The year before's end: the day before the full year ending {@code end} starts (PaymentsModel.fullYearBefore). */
    private static LocalDate yearBefore(LocalDate end) {
        return PaymentsModel.fullYearBefore(end.plusDays(1)).minusDays(1);
    }

    /** The year from its statements: its claims of the foreign tax, and the rest drawn alongside. */
    private static Arbitrary<CorporateTaxCase> year(
            LocalDate start, LocalDate end, CorporateTaxCase.Statements statements) {
        Arbitrary<BigDecimal[]> foreign = foreignTaxDeduction(statements)
                .flatMap(deduction -> at(
                        foreignTaxCredit(statements, deduction).map(credit -> new BigDecimal[] {deduction, credit})));
        return Builders.withBuilder(() -> CorporateTaxCase.builder()
                        .taxYearStart(start)
                        .taxYearEnd(end)
                        .statements(statements))
                .use(foreign)
                .in((b, v) -> b.foreignTaxDeduction(v[0]).foreignTaxCredit(v[1]))
                .use(dividends())
                .in((b, v) -> b.dividendsReceived(v))
                .use(t5Slips())
                .in((b, v) -> b.t5Slips(v))
                .use(losses())
                .in((b, v) -> b.losses(v))
                .use(gifts())
                .in((b, v) -> b.gifts(v))
                .use(association(start, end))
                .in((b, v) -> b.association(v))
                .use(balanceSheet())
                .in((b, v) -> b.balanceSheet(v))
                .use(personalServices())
                .in((b, v) -> b.personalServices(v))
                .build(CorporateTaxCase.CorporateTaxCaseBuilder::build);
    }

    /**
     * Schedule 1 line 407, s. 20(12)'s "any amount that the taxpayer claims that does not exceed the
     * non-business-income tax paid": with foreign income, whole dollars from nil to the tax paid (nil half the time,
     * all of it a quarter), one in ten typed with cents whose dollar, half up, is still within; with none, nil.
     */
    private static Arbitrary<BigDecimal> foreignTaxDeduction(CorporateTaxCase.Statements s) {
        if (s.foreignNonBusinessIncome().signum() == 0) {
            return zero();
        }
        BigDecimal most = Amounts.dollarsWithin(s.foreignNonBusinessTaxPaid());
        Arbitrary<BigDecimal> dollars = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(most)),
                Tuple.of(
                        1,
                        between(0, 100)
                                .map(p ->
                                        most.multiply(BigDecimal.valueOf(p, 2)).setScale(0, RoundingMode.DOWN))));
        Arbitrary<BigDecimal> typed = dollars.flatMap(d -> at(Arbitraries.frequencyOf(
                Tuple.of(9, Arbitraries.just(d)),
                // Up to 49 cents either side of the dollar, nil at least.
                Tuple.of(
                        1,
                        Combinators.combine(between(1, 49), Arbitraries.of(false, true))
                                .as((cents, below) -> d.signum() > 0 && below
                                        ? d.subtract(BigDecimal.valueOf(cents, 2))
                                        : d.add(BigDecimal.valueOf(cents, 2)))))));
        return Arbitraries.frequencyOf(Tuple.of(1, zero()), Tuple.of(1, typed));
    }

    /**
     * T2 line 632's claim (s. 126(1)(a): "such part ... as the taxpayer may claim"), always given: whole dollars from
     * nil to the tax left after s. 20(12)'s deduction, all of it at times, and at times past it (the warning's); nil
     * with no tax left.
     */
    private static Arbitrary<BigDecimal> foreignTaxCredit(CorporateTaxCase.Statements s, BigDecimal deduction) {
        BigDecimal left = s.foreignNonBusinessTaxPaid().subtract(Amounts.dollarsOf(deduction));
        if (left.signum() <= 0) {
            return zero();
        }
        BigDecimal whole = Amounts.dollarsWithin(left);
        return Arbitraries.frequencyOf(
                Tuple.of(1, zero()),
                Tuple.of(
                        3,
                        between(0, 100)
                                .map(p ->
                                        left.multiply(BigDecimal.valueOf(p, 2)).setScale(0, RoundingMode.DOWN))),
                Tuple.of(1, Arbitraries.just(whole)),
                Tuple.of(1, between(1, 2_000).map(more -> whole.add(BigDecimal.valueOf(more)))));
    }

    private static Arbitrary<List<CorporateTaxCase.DividendReceived>> dividends() {
        Arbitrary<CorporateTaxCase.DividendReceived> one = Combinators.combine(
                        amount(200_000),
                        Arbitraries.of(CorporateTaxCase.DividendType.values()),
                        optional(1, 1, payerShares()))
                .as((amount, type, payer) -> CorporateTaxCase.DividendReceived.builder()
                        .amount(amount)
                        .type(type)
                        .payer(payer.orElse(null))
                        .build());
        Arbitrary<CorporateTaxCase.DividendReceived> portfolio = Combinators.combine(
                        amount(20_000),
                        Arbitraries.of(
                                CorporateTaxCase.DividendType.ELIGIBLE, CorporateTaxCase.DividendType.NON_ELIGIBLE))
                .as((amount, type) -> CorporateTaxCase.DividendReceived.builder()
                        .amount(amount)
                        .type(type)
                        .build());
        // A taxable dividend the payer's trust designated to it (s. 104(19)), as the trust designated it.
        Arbitrary<CorporateTaxCase.DividendReceived> designated = Combinators.combine(
                        amount(200_000),
                        Arbitraries.of(
                                CorporateTaxCase.DividendType.ELIGIBLE, CorporateTaxCase.DividendType.NON_ELIGIBLE),
                        optional(1, 6, designatedShares()))
                .as((amount, type, payer) -> CorporateTaxCase.DividendReceived.builder()
                        .amount(amount)
                        .type(type)
                        .payer(payer.orElse(null))
                        .designated(true)
                        .build());
        // Now and then several portfolio dividends of both kinds, each its own row of Schedule 3 rounded on its own.
        return at(Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(List.<CorporateTaxCase.DividendReceived>of())),
                Tuple.of(
                        2,
                        between(1, 3)
                                .flatMap(n -> at(withSafeIncome(
                                                Arbitraries.frequencyOf(Tuple.of(3, one), Tuple.of(1, designated)))
                                        .list()
                                        .ofSize(n)))),
                Tuple.of(
                        1,
                        between(2, 5)
                                .flatMap(
                                        n -> at(withSafeIncome(portfolio).list().ofSize(n))))));
    }

    /**
     * A taxable dividend received now and then as part of a series s. 55(2.1)(b) describes, its safe income given
     * ({@link #safeIncome}).
     */
    private static Arbitrary<CorporateTaxCase.DividendReceived> withSafeIncome(
            Arbitrary<CorporateTaxCase.DividendReceived> dividend) {
        return dividend.flatMap(d -> d.taxable()
                ? at(optional(3, 1, safeIncome(d.amount())))
                        .flatMap(safe -> safe.isEmpty() || d.connected()
                                ? Arbitraries.just(d.toBuilder()
                                        .safeIncome(safe.orElse(null))
                                        .build())
                                : at(optional(1, 1, refundedInTheSeries(d.amount())))
                                        .map(refunded -> d.toBuilder()
                                                .safeIncome(safe.get())
                                                .partIVRefunded(refunded.orElse(null))
                                                .build()))
                : Arbitraries.just(d));
    }

    /**
     * A third of the groups whose member pays another a taxable dividend (the member dividend or the portfolio's), the
     * payer keeping its safe income account ({@code openingSafeIncome}), the row's own safe income then not given (the
     * account gives its part): the opening below nil, nil, or across the threshold where the dividend passes its part
     * (an opening of all the payer paid: a cent below, at and above it, a part of it, and more), now and then the
     * recipient keeping one too. Not with the payer's capital dividends to the recipient.
     */
    private static Arbitrary<CorporateTaxGroup> withSafeIncomeAccounts(CorporateTaxGroup g) {
        var dividend = g.dividend();
        var portfolio = g.portfolio();
        if ((dividend == null && portfolio == null) || g.capital() != null) {
            return Arbitraries.just(g);
        }
        int payer = dividend != null ? dividend.payer() : portfolio.payer();
        int recipient = dividend != null ? dividend.recipient() : portfolio.recipient();
        BigDecimal paid = g.members().get(payer).investmentIncome().taxableDividendsPaid();
        Arbitrary<BigDecimal> opening = Arbitraries.frequencyOf(
                Tuple.of(1, amount(200_000).map(BigDecimal::negate)),
                Tuple.of(1, zero()),
                Tuple.of(1, Arbitraries.of(paid.subtract(CENT), paid, paid.add(CENT))),
                Tuple.of(2, part(paid)),
                Tuple.of(1, amount(500_000).map(paid::add)));
        Arbitrary<CorporateTaxGroup> kept = Combinators.combine(opening, optional(3, 1, amount(300_000)))
                .as((o, own) -> {
                    var members = new ArrayList<>(g.members());
                    var p = members.get(payer);
                    members.set(payer, p.toBuilder().openingSafeIncome(o).build());
                    var r = members.get(recipient);
                    var rows = new ArrayList<>(r.dividendsReceived());
                    for (int n : g.rowsFromMembers(recipient)) {
                        rows.set(n, rows.get(n).toBuilder().safeIncome(null).build());
                    }
                    members.set(
                            recipient,
                            r.toBuilder()
                                    .dividendsReceived(rows)
                                    .openingSafeIncome(own.orElse(null))
                                    .build());
                    return g.toBuilder().members(members).build();
                });
        return Arbitraries.frequencyOf(Tuple.of(2, Arbitraries.just(g)), Tuple.of(1, kept));
    }

    /**
     * On each connected row given safe income, half the time, what the series refunded of the Part IV in respect of it
     * (s. 55(2)), fitted to the model's figure once the payer's are final (its own return's for a member's, s.
     * 186(1)(b), after its wind-up's elections and cash and the preceding years' rework): nil, a part, or all of it
     * (to the cent below), cut to the Part IV the payer's figures leave once its own refunds are drawn ({@link
     * #refitted}).
     */
    private static Arbitrary<CorporateTaxGroup> refundedOnConnected(CorporateTaxGroup g) {
        var adjusted =
                g.precedingYears().isEmpty() ? g : g.fileWithPrecedingYears().adjustedLossYear();
        return at(all(g.members().size(), i -> {
                    var raw = g.members().get(i);
                    var partIV = SafeIncomeModel.partIV(adjusted.member(i));
                    return at(all(raw.dividendsReceived().size(), n -> {
                                var d = raw.dividendsReceived().get(n);
                                if (!d.taxable()
                                        || !d.connected()
                                        || (d.safeIncome() == null && !g.fromAMemberKeepingItsAccount(i, n))
                                        || n >= partIV.size()) {
                                    return Arbitraries.just(d);
                                }
                                BigDecimal most = partIV.get(n).setScale(2, RoundingMode.DOWN);
                                return at(optional(
                                                1,
                                                1,
                                                Arbitraries.frequencyOf(
                                                        Tuple.of(1, zero()),
                                                        Tuple.of(3, part(most)),
                                                        Tuple.of(1, Arbitraries.just(most)))))
                                        .map(r -> d.toBuilder()
                                                .partIVRefunded(r.orElse(null))
                                                .build());
                            }))
                            .map(rows -> raw.toBuilder().dividendsReceived(rows).build());
                }))
                .map(ms -> g.toBuilder().members(ms).build());
    }

    /**
     * Of the Part IV on a dividend from a payer not connected with it (s. 186(1)(a): 38 1/3% of it), what the series
     * refunded (s. 55(2)): nil, a part, or all of it (to the cent below).
     */
    private static Arbitrary<BigDecimal> refundedInTheSeries(BigDecimal dividend) {
        BigDecimal partIV = InvestmentIncomeModel.PART_IV_RATE.of(dividend).setScale(2, RoundingMode.DOWN);
        return Arbitraries.frequencyOf(
                Tuple.of(1, zero()), Tuple.of(3, part(partIV)), Tuple.of(1, Arbitraries.just(partIV)));
    }

    /**
     * The safe income on a dividend's share (s. 55(2.1)(c)): nil, a part of the dividend, a cent either side of it, or
     * more than it.
     */
    private static Arbitrary<BigDecimal> safeIncome(BigDecimal dividend) {
        return Arbitraries.frequencyOf(
                Tuple.of(1, zero()),
                Tuple.of(3, part(dividend)),
                Tuple.of(1, Arbitraries.of(dividend.subtract(CENT).max(BigDecimal.ZERO), dividend, dividend.add(CENT))),
                Tuple.of(1, amount(100_000).map(dividend::add)));
    }

    /**
     * The payer's shares: often wholly held; else 100 voting shares split among the corporation, persons related to it,
     * a trust and others, with sometimes a non-voting class, the thresholds (half the votes, 10%) drawn on now and
     * then; and on purpose a value of exactly 10% with the votes above it, values of nil, and no voting shares issued.
     */
    private static Arbitrary<CorporateTaxCase.PayerShares> payerShares() {
        Arbitrary<Integer> owned = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.of(0, 5, 10, 11, 30, 49, 50, 51, 100)), Tuple.of(1, between(0, 100)));
        Arbitrary<CorporateTaxCase.PayerShares> split = owned.flatMap(o -> at(Arbitraries.frequencyOf(
                        Tuple.of(1, Arbitraries.just(0)), Tuple.of(2, between(0, 100 - o)))
                .flatMap(related -> at(Combinators.combine(
                                Arbitraries.frequencyOf(
                                        Tuple.of(1, Arbitraries.just(0)), Tuple.of(1, between(0, 100 - o - related))),
                                Arbitraries.of(0, 100),
                                between(1, 10),
                                between(1, 100),
                                between(0, 100),
                                Arbitraries.of(false, true))
                        .as((trust, other, votingValue, otherValue, otherOwned, interested) -> shares(
                                100,
                                votingValue,
                                other,
                                otherValue,
                                o,
                                other == 0 ? 0 : otherOwned,
                                related,
                                trust,
                                interested))))));
        return Arbitraries.frequencyOf(
                Tuple.of(4, Arbitraries.just(CorporateTaxCase.PayerShares.WHOLLY_HELD)),
                // 11 of 100 votes; its 11 voting and 9 other shares at $1 are 20 of 200: exactly 10%.
                Tuple.of(1, Arbitraries.just(shares(100, 1, 100, 1, 11, 9, 0, 0, false))),
                Tuple.of(
                        1,
                        Combinators.combine(Arbitraries.of(0, 100), between(11, 50))
                                .as((other, votes) -> shares(100, 0, other, 0, votes, 0, 0, 0, false))),
                Tuple.of(
                        1,
                        Combinators.combine(between(1, 10), between(0, 100))
                                .as((value, otherOwned) -> shares(0, 1, 100, value, 0, otherOwned, 0, 0, false))),
                Tuple.of(1, split));
    }

    private static CorporateTaxCase.PayerShares shares(
            int votingIssued,
            int votingValue,
            int otherIssued,
            int otherValue,
            int votingOwned,
            int otherOwned,
            int related,
            int trust,
            boolean interested) {
        return CorporateTaxCase.PayerShares.builder()
                .votingIssued(BigDecimal.valueOf(votingIssued))
                .votingValue(BigDecimal.valueOf(votingValue))
                .otherIssued(BigDecimal.valueOf(otherIssued))
                .otherValue(BigDecimal.valueOf(otherValue))
                .votingOwned(BigDecimal.valueOf(votingOwned))
                .otherOwned(BigDecimal.valueOf(otherOwned))
                .votingOwnedByRelated(BigDecimal.valueOf(related))
                .votingOwnedByTrust(BigDecimal.valueOf(trust))
                .trustBeneficiallyInterested(interested)
                .build();
    }

    /**
     * The losses by year and their claims (always given), a fifth with Part IV's, a quarter carried back to the three
     * years before; the capital losses in dollars, as last year's Schedule 4 line 280 wrote them (the request takes
     * their half, at the cent).
     */
    private static Arbitrary<CorporateTaxCase.Losses> losses() {
        Arbitrary<List<BigDecimal>> carryBack = Combinators.combine(
                        threeAmounts(150_000), threeAmounts(30_000), threeAmounts(100_000))
                .as(List::of)
                .map(l -> l.stream().flatMap(List::stream).toList());
        return Combinators.combine(byYear(22, 300_000), sometimes(3, dollars(200_000)), earlierNetCapitalLosses())
                .as(Tuple::of)
                .flatMap(t -> at(Combinators.combine(
                                claim(Vintages.total(t.get1())),
                                claim(t.get2()
                                        .add(Amounts.sum(t.get3().stream()
                                                .map(l ->
                                                        Amounts.line(l.amount().divide(l.inclusionRate(), Amounts.MC)))
                                                .toList()))),
                                optional(4, 1, dollars(50_000)),
                                optional(3, 1, carryBack),
                                Arbitraries.of(false, true).list().ofSize(3))
                        .as((nonCapitalClaim, capitalClaim, forPartIV, back, net) -> {
                            var b = CorporateTaxCase.Losses.builder()
                                    .nonCapitalLosses(t.get1())
                                    .capitalLosses(t.get2())
                                    .earlierNetCapitalLosses(t.get3())
                                    .nonCapitalLossClaim(nonCapitalClaim)
                                    .capitalLossClaim(capitalClaim);
                            forPartIV.ifPresent(b::nonCapitalLossesForPartIV);
                            // A capital loss carried back given net half the time (C4), as a planner has it: the
                            // line's dollars over two, a half cent past at times.
                            back.ifPresent(l -> {
                                var full = new ArrayList<BigDecimal>();
                                var asNet = new ArrayList<BigDecimal>();
                                for (int i = 0; i < 3; i++) {
                                    BigDecimal line = l.get(6 + i);
                                    boolean given = net.get(i) && line.signum() > 0;
                                    full.add(given ? BigDecimal.ZERO : line);
                                    asNet.add(given ? netOf(line, i) : BigDecimal.ZERO);
                                }
                                b.nonCapitalCarryBack(l.subList(0, 3))
                                        .nonCapitalCarryBackForPartIV(l.subList(3, 6))
                                        .capitalCarryBack(full)
                                        .netCapitalCarryBack(asNet);
                            });
                            return b.build();
                        })));
    }

    /**
     * A quarter of the time one or two earlier loss years' net capital losses, at the cent, each at an inclusion rate
     * a stress case could have left it at (s. 111(1.1)(a) C): one half, 0.6667, three quarters, or a blend. A rate is
     * a decimal on the request (docs/api.md), so two thirds can't be given: at a rate's 16 places the decimal is a
     * hair over it, and a balance that two thirds would gross up to a half dollar exactly sits a hair under it, which
     * the engine's working figures (10 places) can't tell from the half and the model's exact arithmetic can. A rate
     * of four places puts no in-full balance within the working figures' reach of a half dollar but on it.
     */
    private static Arbitrary<List<CorporateTaxCase.NetCapitalLoss>> earlierNetCapitalLosses() {
        Arbitrary<CorporateTaxCase.NetCapitalLoss> one = Combinators.combine(
                        between(2, 9),
                        Arbitraries.bigDecimals()
                                .between(BigDecimal.ONE, BigDecimal.valueOf(60_000))
                                .ofScale(2),
                        Arbitraries.of("0.5", "0.6667", "0.75", "0.6").map(BigDecimal::new))
                .as((years, amount, rate) -> CorporateTaxCase.NetCapitalLoss.builder()
                        .yearsBefore(years)
                        .amount(amount)
                        .inclusionRate(rate)
                        .build());
        return Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.just(0)), Tuple.of(1, between(1, 2)))
                .flatMap(n -> at(one.list().ofSize(n).uniqueElements(CorporateTaxCase.NetCapitalLoss::yearsBefore)));
    }

    /**
     * A net capital loss whose line, in full, is {@code line} or (every other year) a cent less, at the cent: a net
     * whose double ends in a cent, half up to the line or down from it.
     */
    private static BigDecimal netOf(BigDecimal line, int year) {
        BigDecimal half = line.divide(BigDecimal.TWO, 2, java.math.RoundingMode.HALF_UP);
        return year == 1 ? half.subtract(CENT).max(CENT) : half;
    }

    /** The gifts carried forward; the year's own are the expensed donations, claimable too: to $100,000 more. */
    private static Arbitrary<CorporateTaxCase.Gifts> gifts() {
        return byYear(7, 80_000)
                .flatMap(carried -> at(claim(Vintages.total(carried).add(BigDecimal.valueOf(100_000)))
                        .map(claim -> CorporateTaxCase.Gifts.builder()
                                .carriedForward(carried)
                                .claim(claim)
                                .build())));
    }

    /**
     * Associated a third of the time, last year as this one two times in three (else a third of the time); Schedule
     * 23's agreement, filed by every associated corporation (s. 125(3)), its share 0, 25%, 50%, all or any at column
     * 5's precision, over 100% in all a sixth of the time (every corporation's limit nil, s. 125(3)(b)), every share 0
     * a sixth (none filed, s. 125(2)).
     */
    private static Arbitrary<CorporateTaxCase.Association> association(LocalDate start, LocalDate end) {
        return chance(2, 1)
                .flatMap(associated -> at(Builders.withBuilder(CorporateTaxCase.Association::builder)
                        .use(associated ? share() : Arbitraries.just(new BigDecimal[] {null, BigDecimal.ZERO}))
                        .in((b, v) -> b.agreementShare(v[0]).agreementTotal(v[1]))
                        .use(
                                associated
                                        ? Arbitraries.frequencyOf(
                                                Tuple.of(1, chance(2, 1)), Tuple.of(2, Arbitraries.just(true)))
                                        : chance(2, 1))
                        .in((b, v) -> b.associatedLastYear(v))
                        .use(capital())
                        .in((b, v) -> b.taxableCapitalLastYear(v))
                        .use(associated ? capital() : zero())
                        .in((b, v) -> b.associatesTaxableCapital(v))
                        .use(sometimes(2, dollars(200_000)))
                        .in((b, v) -> b.adjustedAggregateInvestmentIncomeLastYear(v))
                        .use(associated ? sometimes(2, dollars(200_000)) : zero())
                        .in((b, v) -> b.associatesAdjustedAggregateInvestmentIncome(v))
                        .use(optional(4, 1, receivedFromOutside(start, end)))
                        .in((b, v) -> b.incomeFromPrivateCorporations(
                                v.map(r -> Map.of("assigned-from", r)).orElse(Map.of())))
                        .use(optional(7, 1, assignedOutside(end)))
                        .in((b, v) -> b.businessLimitAssignments(
                                v.map(r -> Map.of("assigned-to", r)).orElse(Map.of())))
                        // A second year ending in the calendar year reads these (the dates decide; s. 125(5)(a),
                        // (5.1)): the first year's limit, below this year's allocation or above it, a third of the
                        // time.
                        .use(Arbitraries.frequencyOf(
                                Tuple.of(2, Arbitraries.just(Optional.<BigDecimal>empty())),
                                Tuple.of(
                                        1,
                                        Arbitraries.frequencyOf(
                                                        Tuple.of(
                                                                1,
                                                                Arbitraries.of(
                                                                        BigDecimal.ZERO,
                                                                        new BigDecimal("125000"),
                                                                        new BigDecimal("250000"),
                                                                        new BigDecimal("500000"))),
                                                        Tuple.of(1, dollars(500_000)))
                                                .map(Optional::of))))
                        .in((b, v) -> b.firstYearBusinessLimit(v.orElse(null)))
                        .use(sometimes(4, dollars(100_000)))
                        .in((b, v) -> b.earlierYearsAdjustedAggregateInvestmentIncome(v))
                        .use(capital())
                        .in((b, v) -> b.taxableCapitalCalendarYearBefore(v))
                        .use(sometimes(2, dollars(200_000)))
                        .in((b, v) -> b.adjustedAggregateInvestmentIncomeCalendarYearBefore(v))
                        .build(b -> b.associated(associated).build())))
                .map(CorporateTaxRequests::assignedWithinItsLimit);
    }

    /**
     * What it assigns no more than its limit under s. 125(2) or (3), as s. 125(3.2) lets it: a draw past it is a
     * refusal (BusinessLimitAssignments); the group's shares settle it again ({@link #assignedWithinTheLimits}).
     */
    private static CorporateTaxCase.Association assignedWithinItsLimit(CorporateTaxCase.Association a) {
        BigDecimal share = a.agreementShare();
        BigDecimal limit = !a.associated()
                ? CorporateTaxLaw.BUSINESS_LIMIT
                : share == null || a.agreementTotal().compareTo(BigDecimal.ONE) > 0
                        ? BigDecimal.ZERO
                        : Amounts.line(Amounts.times(CorporateTaxLaw.BUSINESS_LIMIT, share));
        return a.toBuilder()
                .businessLimitAssignments(withinLimit(a.businessLimitAssignments(), limit))
                .build();
    }

    /**
     * The rows cut, in their order, to {@code limit} in total: a row cut to nothing left out (line 505 is positive).
     */
    private static Map<String, BusinessLimitAssignments.Assignment> withinLimit(
            Map<String, BusinessLimitAssignments.Assignment> rows, BigDecimal limit) {
        var within = new java.util.TreeMap<String, BusinessLimitAssignments.Assignment>();
        BigDecimal left = limit.setScale(0, RoundingMode.DOWN);
        for (var row : new java.util.TreeMap<>(rows).entrySet()) {
            // Each as line 505 takes it, in dollars (a row typed in cents kept where its dollar fits).
            BigDecimal typed = row.getValue().amount();
            BigDecimal amount = Amounts.line(typed).compareTo(left) <= 0 ? typed : left;
            if (Amounts.line(amount).signum() > 0) {
                within.put(
                        row.getKey(), row.getValue().toBuilder().amount(amount).build());
                left = left.subtract(Amounts.line(amount));
            }
        }
        return within;
    }

    /** Each member's rows within its limit under s. 125(2) or (3) as the group's agreement leaves it. */
    private static CorporateTaxGroup assignedWithinTheLimits(CorporateTaxGroup g) {
        var members = new ArrayList<CorporateTaxCase>();
        for (int i = 0; i < g.members().size(); i++) {
            var c = g.members().get(i);
            var rows = withinLimit(c.association().businessLimitAssignments(), g.limitUnderTwoOrThree(i));
            members.add(c.toBuilder()
                    .association(c.association().toBuilder()
                            .businessLimitAssignments(rows)
                            .build())
                    .build());
        }
        return g.toBuilder().members(members).build();
    }

    /**
     * s. 125(3.2)'s three parts, in dollars: what was paid (line 500 or 610), of it the part provided directly (A, all
     * of it two times in three), of that the part the payer deducts against its own specified income (B, nil half the
     * time), and what is assigned, at A − B a quarter of the time, else within it.
     */
    private static Arbitrary<BigDecimal[]> assignedParts() {
        return dollars(300_000)
                .map(paid -> paid.add(BigDecimal.ONE))
                .flatMap(paid -> at(Arbitraries.frequencyOf(
                                Tuple.of(2, Arbitraries.just(paid)),
                                Tuple.of(1, part(paid).map(p -> p.max(BigDecimal.ONE))))
                        .flatMap(direct -> at(Arbitraries.frequencyOf(
                                        Tuple.of(1, zero()), Tuple.of(1, part(direct.subtract(BigDecimal.ONE))))
                                .flatMap(deductible -> {
                                    BigDecimal most = direct.subtract(deductible);
                                    // Line 505 in dollars, at least one, A − B at most; a quarter of the time typed
                                    // in cents that the form's dollar takes to it (fifty cents or a cent under, a
                                    // cent or 49 cents over: half up).
                                    return at(Combinators.combine(
                                                    Arbitraries.frequencyOf(
                                                            Tuple.of(1, Arbitraries.just(most)),
                                                            Tuple.of(3, part(most))),
                                                    Arbitraries.frequencyOf(
                                                            Tuple.of(3, Arbitraries.just(BigDecimal.ZERO)),
                                                            Tuple.of(
                                                                    1,
                                                                    Arbitraries.of("-0.50", "-0.01", "0.01", "0.49")
                                                                            .map(BigDecimal::new))))
                                            .as((amount, typed) -> new BigDecimal[] {
                                                paid,
                                                direct,
                                                deductible,
                                                amount.setScale(0, RoundingMode.DOWN)
                                                        .max(BigDecimal.ONE)
                                                        .min(most)
                                                        .add(typed)
                                            }));
                                })))));
    }

    /**
     * A row to a recipient outside the request, its year holding the assigner's last day (s. 125(3.2)(b)): ending on
     * it or up to 364 days after.
     */
    private static Arbitrary<BusinessLimitAssignments.Assignment> assignedOutside(LocalDate end) {
        return Combinators.combine(assignedParts(), between(0, 364)).as((parts, after) -> {
            LocalDate recipientEnd = end.plusDays(after);
            return BusinessLimitAssignments.Assignment.builder()
                    .incomePaid(parts[0])
                    .incomeProvidedDirectly(parts[1])
                    .deductibleAgainstSpecifiedIncome(parts[2])
                    .amount(parts[3])
                    .recipientYearStart(recipientEnd.minusDays(364))
                    .recipientYearEnd(recipientEnd)
                    .build();
        });
    }

    /**
     * A row from a payer outside the request: its line 610, and half the time what it assigns, with its facts and its
     * year's last day within this year (s. 125(3.2)(b)).
     */
    private static Arbitrary<BusinessLimitAssignments.Received> receivedFromOutside(LocalDate start, LocalDate end) {
        long days = ChronoUnit.DAYS.between(start, end);
        return Combinators.combine(assignedParts(), chance(1, 1), longsBetween(0, days))
                .as((parts, assigns, before) -> {
                    var row = BusinessLimitAssignments.Received.builder().income(parts[0]);
                    return assigns && parts[3].signum() > 0
                            ? row.businessLimitAssigned(parts[3])
                                    .incomeProvidedDirectly(parts[1])
                                    .deductibleAgainstSpecifiedIncome(parts[2])
                                    .payerYearEnd(end.minusDays(before))
                                    .build()
                            : row.build();
                });
    }

    /**
     * A third of the time with two or more members, an assignment from one to another (T2 page 5 and Schedule 7 Part
     * 7, the recipient's line 610 its line 500) where the assigner's year ends in the recipient's (s. 125(3.2)(b)).
     */
    private static Arbitrary<CorporateTaxGroup> assignedBetweenMembers(CorporateTaxGroup g) {
        int count = g.members().size();
        if (count < 2) {
            return Arbitraries.just(g);
        }
        return at(Combinators.combine(chance(2, 1), between(0, count - 1), between(1, count - 1), assignedParts())
                .as((assigns, from, step, parts) -> {
                    int to = (from + step) % count;
                    var assigner = g.members().get(from);
                    var recipient = g.members().get(to);
                    if (!assigns
                            || parts[3].signum() <= 0
                            || assigner.taxYearEnd().isBefore(recipient.taxYearStart())
                            || assigner.taxYearEnd().isAfter(recipient.taxYearEnd())) {
                        return g;
                    }
                    var assignments =
                            new java.util.TreeMap<>(assigner.association().businessLimitAssignments());
                    assignments.put(
                            CorporateTaxGroup.memberId(to),
                            BusinessLimitAssignments.Assignment.builder()
                                    .incomePaid(parts[0])
                                    .incomeProvidedDirectly(parts[1])
                                    .deductibleAgainstSpecifiedIncome(parts[2])
                                    .amount(parts[3])
                                    .build());
                    var received =
                            new java.util.TreeMap<>(recipient.association().incomeFromPrivateCorporations());
                    received.put(
                            CorporateTaxGroup.memberId(from),
                            BusinessLimitAssignments.Received.builder()
                                    .income(parts[0])
                                    .build());
                    var members = new ArrayList<>(g.members());
                    members.set(
                            from,
                            assigner.toBuilder()
                                    .association(assigner.association().toBuilder()
                                            .businessLimitAssignments(assignments)
                                            .build())
                                    .build());
                    members.set(
                            to,
                            recipient.toBuilder()
                                    .association(recipient.association().toBuilder()
                                            .incomeFromPrivateCorporations(received)
                                            .build())
                                    .build());
                    return g.toBuilder().members(members).build();
                }));
    }

    private static Arbitrary<BigDecimal[]> share() {
        return Arbitraries.frequencyOf(
                        Tuple.of(
                                2,
                                Arbitraries.of(
                                        new BigDecimal("0"),
                                        new BigDecimal("0.25"),
                                        new BigDecimal("0.5"),
                                        BigDecimal.ONE)),
                        // Column 5's precision: two decimals of a percentage.
                        Tuple.of(1, between(0, 10_000).map(b -> BigDecimal.valueOf(b, 4))))
                .flatMap(share -> at(Arbitraries.frequencyOf(
                        Tuple.of(1, Arbitraries.just(new BigDecimal[] {share, share.add(new BigDecimal("0.76"))})),
                        Tuple.of(4, Arbitraries.just(new BigDecimal[] {share, BigDecimal.ONE.max(share)})),
                        // The group filing none: every share 0 (s. 125(2)).
                        Tuple.of(1, Arbitraries.just(new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO})))));
    }

    /** Taxable capital either side of $10 million and $50 million (s. 125(5.1)(a)). */
    private static Arbitrary<BigDecimal> capital() {
        return Arbitraries.frequencyOf(
                Tuple.of(1, zero()), Tuple.of(1, dollars(10_000_000)), Tuple.of(2, dollars(60_000_000)));
    }

    private static Arbitrary<CorporateTaxCase.BalanceSheet> balanceSheet() {
        return Arbitraries.of(2_000_000L, 30_000_000L)
                .flatMap(scale -> at(Builders.withBuilder(CorporateTaxCase.BalanceSheet::builder)
                        .use(sometimes(4, amount(scale / 10)))
                        .in((b, v) -> b.reserves(v))
                        .use(amount(scale / 5))
                        .in((b, v) -> b.capitalStock(v))
                        .use(amount(scale))
                        .in((b, v) -> b.retainedEarnings(v))
                        .use(sometimes(4, amount(scale / 10)))
                        .in((b, v) -> b.contributedSurplus(v))
                        .use(sometimes(5, amount(scale / 10)))
                        .in((b, v) -> b.otherSurpluses(v))
                        .use(sometimes(6, amount(scale / 20)))
                        .in((b, v) -> b.deferredForeignExchangeGains(v))
                        .use(sometimes(2, amount(scale / 2)))
                        .in((b, v) -> b.loansAndAdvances(v))
                        .use(sometimes(3, amount(scale / 2)))
                        .in((b, v) -> b.bondsAndMortgages(v))
                        .use(sometimes(5, amount(scale / 20)))
                        .in((b, v) -> b.dividendsDeclaredUnpaid(v))
                        .use(sometimes(4, amount(scale / 10)))
                        .in((b, v) -> b.otherIndebtedness(v))
                        .use(sometimes(5, amount(scale / 20)))
                        .in((b, v) -> b.deferredTaxDebit(v))
                        .use(sometimes(6, amount(scale / 5)))
                        .in((b, v) -> b.deficit(v))
                        .use(sometimes(6, amount(scale / 20)))
                        .in((b, v) -> b.deferredForeignExchangeLosses(v))
                        .use(sometimes(2, amount(scale / 2)))
                        .in((b, v) -> b.sharesOfOtherCorporations(v))
                        .use(sometimes(3, amount(scale / 5)))
                        .in((b, v) -> b.loansToOtherCorporations(v))
                        .use(sometimes(4, amount(scale / 5)))
                        .in((b, v) -> b.bondsOfOtherCorporations(v))
                        .use(sometimes(5, amount(scale / 10)))
                        .in((b, v) -> b.financialInstitutionLongTermDebt(v))
                        .use(sometimes(6, amount(scale / 20)))
                        .in((b, v) -> b.dividendsReceivable(v))
                        .build(CorporateTaxCase.BalanceSheet.BalanceSheetBuilder::build)));
    }

    private static Arbitrary<CorporateTaxCase.PersonalServices> personalServices() {
        return Combinators.combine(chance(4, 1), chance(3, 1), chance(4, 1))
                .as((incorporated, employees, associated) -> CorporateTaxCase.PersonalServices.builder()
                        .incorporatedEmployee(incorporated)
                        .moreThanFiveFullTimeEmployees(employees)
                        .paidByAssociatedCorporation(associated)
                        .build());
    }

    private static Arbitrary<List<CorporateTaxCase.ByYear>> byYear(int oldest, long most) {
        Arbitrary<CorporateTaxCase.ByYear> one = Combinators.combine(between(1, oldest), dollars(most))
                .as((years, amount) -> CorporateTaxCase.ByYear.builder()
                        .yearsBefore(years)
                        .amount(amount)
                        .build());
        return Arbitraries.frequencyOf(Tuple.of(2, Arbitraries.just(0)), Tuple.of(1, between(1, 3)))
                .flatMap(n -> at(one.list().ofSize(n)));
    }

    private static Arbitrary<List<BigDecimal>> threeAmounts(long most) {
        return sometimes(2, dollars(most)).list().ofSize(3);
    }

    /**
     * A loss's or a gift's claim (ss. 111(1), 110.1(1): "such part ... as the corporation may claim"), always given, in
     * dollars over all the law allows: nil, a part, the whole balance or past it (the return takes it within the
     * balance and the year).
     */
    private static Arbitrary<BigDecimal> claim(BigDecimal balance) {
        BigDecimal whole = Amounts.dollarsOf(balance);
        return Arbitraries.frequencyOf(
                Tuple.of(1, zero()),
                Tuple.of(1, part(balance).map(Amounts::dollarsWithin)),
                Tuple.of(1, Arbitraries.just(whole)),
                Tuple.of(1, between(1, 50_000).map(more -> whole.add(BigDecimal.valueOf(more)))));
    }

    // The accounts.

    /**
     * The refundable taxes' openings, last year's refunds within them, each connected payer's figures and the dividends
     * paid; the pool; the capital dividend account; and half the time a return as last assessed, then half the time
     * for a later year's losses carried back to it.
     */
    private static Arbitrary<CorporateTaxCase> accounts(CorporateTaxCase c) {
        return Combinators.combine(investmentIncome(c), grip(), capitalDividendAccount(c), optional(1, 1, asAssessed()))
                .as(Tuple::of)
                .flatMap(t -> at(Combinators.combine(carriedBack(t.get4().isPresent(), c), receivedOn(c))
                        .as((losses, received) -> c.toBuilder()
                                .investmentIncome(t.get1())
                                .generalRateIncomePool(t.get2())
                                .capitalDividendAccount(t.get3())
                                .asAssessed(t.get4().orElse(null))
                                .losses(losses)
                                .dividendsReceived(received)
                                .build())));
    }

    /**
     * Half the time, the day a row given its safe income was received: s. 55(2)(c)'s gain enters the capital dividend
     * account then, before or after the capital dividends paid in the year (Folio S3-F2-C1 ¶1.31.1).
     */
    private static Arbitrary<List<CorporateTaxCase.DividendReceived>> receivedOn(CorporateTaxCase c) {
        return all(c.dividendsReceived().stream()
                .map(d -> d.safeIncome() == null
                        ? Arbitraries.just(d)
                        : at(optional(1, 1, day(c)))
                                .map(day -> d.toBuilder()
                                        .receivedOn(day.orElse(null))
                                        .build()))
                .toList());
    }

    private static Arbitrary<InvestmentIncomeModel.Facts> investmentIncome(CorporateTaxCase c) {
        var connected = c.dividendsReceived().stream()
                .filter(d -> d.connected() && d.taxable())
                .toList();
        return Combinators.combine(
                        sometimes(2, dollars(100_000)), sometimes(2, dollars(150_000)), sometimes(2, amount(400_000)))
                .as(Tuple::of)
                .flatMap(t -> at(Builders.withBuilder(() -> InvestmentIncomeModel.Facts.builder()
                                .erdtohPrior(t.get1())
                                .nerdtohPrior(t.get2())
                                .taxableDividendsPaid(t.get3()))
                        .use(Arbitraries.frequencyOf(Tuple.of(1, zero()), Tuple.of(1, part(t.get3()))))
                        .in((b, v) -> b.eligibleDividendsPaid(v))
                        .use(Arbitraries.frequencyOf(
                                Tuple.of(1, zero()), Tuple.of(1, part(t.get1()).map(Amounts::dollarsWithin))))
                        .in((b, v) -> b.eligibleRefundPrior(v))
                        .use(Arbitraries.frequencyOf(
                                Tuple.of(1, zero()), Tuple.of(1, part(t.get2()).map(Amounts::dollarsWithin))))
                        .in((b, v) -> b.nonEligibleRefundPrior(v))
                        // The model gives the connected dividends their payers in order, one that got no refund past
                        // the list.
                        .use(between(0, 3)
                                .flatMap(n -> at(all(connected.subList(0, Math.min(n, connected.size())).stream()
                                        .map(CorporateTaxRequests::payer)
                                        .toList()))))
                        .in((b, v) -> b.connectedPayers(v))
                        .build(InvestmentIncomeModel.Facts.FactsBuilder::build)));
    }

    /**
     * A payer that paid at least the dividend received, of its kind, with a refund at most 38 1/3% of what it paid of
     * each kind, its own return's figures in its lines' dollars.
     */
    private static Arbitrary<InvestmentIncomeModel.ConnectedPayer> payer(CorporateTaxCase.DividendReceived received) {
        boolean eligible = received.type() == CorporateTaxCase.DividendType.ELIGIBLE;
        return Combinators.combine(sometimes(2, amount(150_000)), sometimes(2, amount(150_000)))
                .as((moreEligible, more) -> {
                    BigDecimal eligiblePaid =
                            dollarsUp((eligible ? received.amount() : BigDecimal.ZERO).add(moreEligible));
                    BigDecimal paid = dollarsUp(eligiblePaid
                            .add(eligible ? BigDecimal.ZERO : received.amount())
                            .add(more));
                    return new BigDecimal[] {paid, eligiblePaid};
                })
                .flatMap(p -> {
                    BigDecimal mostEligible = InvestmentIncomeModel.PART_IV_RATE.of(p[1]);
                    BigDecimal mostOther = InvestmentIncomeModel.PART_IV_RATE.of(p[0].subtract(p[1]));
                    return at(part(mostOther)
                            .map(Amounts::dollarsWithin)
                            .flatMap(nonEligible -> at(Combinators.combine(
                                            part(mostEligible).map(Amounts::dollarsWithin),
                                            Arbitraries.frequencyOf(
                                                    Tuple.of(1, zero()),
                                                    Tuple.of(
                                                            1,
                                                            part(mostOther.subtract(nonEligible))
                                                                    .map(Amounts::dollarsWithin))))
                                    .as((eligibleRefund, additional) -> InvestmentIncomeModel.ConnectedPayer.builder()
                                            .taxableDividendsPaid(p[0])
                                            .eligibleDividendsPaid(p[1])
                                            .eligibleDividendRefund(eligibleRefund)
                                            .nonEligibleDividendRefund(nonEligible)
                                            .additionalNonEligibleDividendRefund(additional)
                                            .build()))));
                });
    }

    /**
     * Last year's pool (negative at times), its eligible dividends less their excessive designations within it, a carry
     * back to one to three years before at times, an election under s. 185.1(2) at times, a designation made to raise
     * the pool now and then.
     */
    private static Arbitrary<GripModel.Facts> grip() {
        Arbitrary<BigDecimal> pool = Arbitraries.frequencyOf(
                Tuple.of(1, dollars(100_000).map(BigDecimal::negate)), Tuple.of(4, sometimes(3, dollars(500_000))));
        return pool.flatMap(p -> at(Builders.withBuilder(
                        () -> GripModel.Facts.builder().gripPrior(p))
                .use(Combinators.combine(
                                p.signum() > 0
                                        ? Arbitraries.frequencyOf(
                                                Tuple.of(1, zero()), Tuple.of(1, part(p).map(Amounts::dollarsWithin)))
                                        : zero(),
                                Arbitraries.frequencyOf(Tuple.of(3, zero()), Tuple.of(1, dollars(50_000))))
                        .as((paid, excessive) -> new BigDecimal[] {paid, excessive}))
                .in((b, v) -> b.eligibleDividendsPaidPrior(v[0].add(v[1])).excessiveDesignationsPrior(v[1]))
                .use(Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.just(0)), Tuple.of(1, between(1, 3)))
                        .flatMap(n -> at(priorYear().list().ofSize(n))))
                .in((b, v) -> b.priorYears(v))
                .use(chance(11, 1))
                .in((b, v) -> b.artificial(v))
                .use(Arbitraries.frequencyOf(Tuple.of(3, zero()), Tuple.of(1, dollars(100_000))))
                .in((b, v) -> b.electedOrdinary(v))
                .build(GripModel.Facts.FactsBuilder::build)));
    }

    /**
     * A carry-back takes taxable income off, the small business and investment income at most what's left; or a net
     * capital loss carried back, taking as much off the investment income and, where the small business income was
     * its year's taxable income's limit, off that too, which raises the year's full rate taxable income (a negative
     * line of Schedule 53's Part 2).
     */
    private static Arbitrary<GripModel.PriorYear> priorYear() {
        return amount(600_000)
                .flatMap(taxable -> at(part(taxable)
                        .flatMap(small -> at(Combinators.combine(
                                        part(taxable.subtract(small)), part(taxable), chance(4, 1))
                                .as((investment, off, capitalLoss) -> {
                                    BigDecimal after = taxable.subtract(off);
                                    var year = GripModel.PriorYear.builder()
                                            .taxableIncomeBefore(taxable)
                                            .smallBusinessIncomeBefore(small)
                                            .aggregateInvestmentIncomeBefore(investment)
                                            .taxableIncomeAfter(after);
                                    if (capitalLoss) {
                                        BigDecimal loss = off.min(investment).min(small);
                                        return year.taxableIncomeAfter(taxable.subtract(loss))
                                                .smallBusinessIncomeAfter(small.subtract(loss))
                                                .aggregateInvestmentIncomeAfter(investment.subtract(loss))
                                                .build();
                                    }
                                    return year.smallBusinessIncomeAfter(small.min(after))
                                            .aggregateInvestmentIncomeAfter(
                                                    investment.min(after.subtract(small.min(after))))
                                            .build();
                                })))));
    }

    /**
     * The account's opening and the year's events by day: the statements' gains in one or two dispositions (adding up
     * to them, each half taxable), its capital dividends received, a policy's proceeds at times and capital dividends
     * paid.
     */
    private static Arbitrary<CapitalDividendAccountModel.Case> capitalDividendAccount(CorporateTaxCase c) {
        Arbitrary<CapitalDividendAccountModel.Components> opening = Combinators.combine(
                        Arbitraries.frequencyOf(
                                Tuple.of(1, amount(50_000).map(BigDecimal::negate)),
                                Tuple.of(3, sometimes(2, amount(200_000)))),
                        sometimes(4, amount(50_000)),
                        Arbitraries.frequencyOf(
                                Tuple.of(1, amount(50_000).map(BigDecimal::negate)),
                                Tuple.of(7, sometimes(6, amount(300_000)))))
                .as((gains, received, insurance) -> CapitalDividendAccountModel.Components.builder()
                        .netGains(gains)
                        .capitalDividendsReceived(received)
                        .netInsuranceProceeds(insurance)
                        .capitalDividendsPaid(BigDecimal.ZERO)
                        .build())
                .flatMap(o -> at(Arbitraries.frequencyOf(Tuple.of(1, zero()), Tuple.of(1, part(o.balance())))
                        .map(paid -> o.toBuilder().capitalDividendsPaid(paid).build())));
        BigDecimal gains = c.statements().capitalGains().add(c.slipCapitalGainsDividends());
        Arbitrary<List<CapitalDividendAccountModel.Event>> dispositions = gains.signum() == 0
                ? Arbitraries.just(List.of())
                : Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(gains)), Tuple.of(1, part(gains)))
                        .flatMap(first -> at(Combinators.combine(day(c), day(c))
                                .as((d1, d2) -> first.compareTo(gains) == 0
                                        ? List.<CapitalDividendAccountModel.Event>of(disposition(d1, first))
                                        : List.<CapitalDividendAccountModel.Event>of(
                                                disposition(d1, first), disposition(d2, gains.subtract(first))))));
        BigDecimal gifted = c.statements().giftedSecuritiesCapitalGains();
        Arbitrary<List<CapitalDividendAccountModel.Event>> giftedDispositions = gifted.signum() == 0
                ? Arbitraries.just(List.of())
                : Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(gifted)), Tuple.of(1, part(gifted)))
                        .flatMap(first -> at(Combinators.combine(
                                        day(c), day(c), Arbitraries.of(false, true), Arbitraries.of(false, true))
                                .as((d1, d2, dated1, dated2) -> {
                                    LocalDate date1 = dated1 ? d1 : c.taxYearEnd();
                                    LocalDate date2 = dated2 ? d2 : c.taxYearEnd();
                                    BigDecimal second = gifted.subtract(first);
                                    if (first.signum() == 0) {
                                        return List.<CapitalDividendAccountModel.Event>of(
                                                giftedDisposition(date2, gifted, dated2));
                                    }
                                    if (second.signum() == 0) {
                                        return List.<CapitalDividendAccountModel.Event>of(
                                                giftedDisposition(date1, gifted, dated1));
                                    }
                                    return List.<CapitalDividendAccountModel.Event>of(
                                            giftedDisposition(date1, first, dated1),
                                            giftedDisposition(date2, second, dated2));
                                })));
        Arbitrary<List<CapitalDividendAccountModel.Event>> received = all(c.dividendsReceived().stream()
                .filter(d -> !d.taxable())
                .map(d -> day(c).map(day -> (CapitalDividendAccountModel.Event)
                        CapitalDividendAccountModel.CapitalDividendReceived.builder()
                                .date(day)
                                .amount(d.amount())
                                .build()))
                .toList());
        Arbitrary<List<CapitalDividendAccountModel.Event>> insurance = Arbitraries.frequencyOf(
                Tuple.of(7, Arbitraries.just(List.of())),
                Tuple.of(
                        1,
                        amount(500_000)
                                .flatMap(proceeds -> at(Combinators.combine(
                                                day(c),
                                                Arbitraries.frequencyOf(
                                                        Tuple.of(
                                                                1,
                                                                amount(50_000).map(proceeds::add)),
                                                        Tuple.of(3, part(proceeds))))
                                        .as((day, cost) -> List.<CapitalDividendAccountModel.Event>of(
                                                CapitalDividendAccountModel.InsuranceProceeds.builder()
                                                        .date(day)
                                                        .proceeds(proceeds)
                                                        .adjustedCostBasis(cost)
                                                        .build()))))));
        Arbitrary<CapitalDividendAccountModel.Event> onePaid = Combinators.combine(
                        day(c), amount(200_000), chance(2, 1))
                .as((day, amount, separate) -> CapitalDividendAccountModel.CapitalDividendPaid.builder()
                        .date(day)
                        .amount(amount)
                        .separateDividend(separate)
                        .build());
        Arbitrary<List<CapitalDividendAccountModel.Event>> paid = Arbitraries.frequencyOf(
                        Tuple.of(2, Arbitraries.just(0)), Tuple.of(1, between(1, 2)))
                .flatMap(n -> at(onePaid.list().ofSize(n)));
        return Combinators.combine(opening, dispositions, giftedDispositions, received, insurance, paid)
                .as((o, d, g, r, i, p) -> {
                    var events = new ArrayList<CapitalDividendAccountModel.Event>();
                    events.addAll(d);
                    events.addAll(g);
                    events.addAll(r);
                    events.addAll(i);
                    events.addAll(p);
                    return CapitalDividendAccountModel.Case.builder()
                            .opening(o)
                            .events(events)
                            .build();
                });
    }

    private static CapitalDividendAccountModel.Disposition disposition(LocalDate date, BigDecimal gain) {
        return CapitalDividendAccountModel.Disposition.builder()
                .date(date)
                .gain(gain)
                .taxablePart(gain.multiply(new BigDecimal("0.5")))
                .build();
    }

    private static CapitalDividendAccountModel.GiftedDisposition giftedDisposition(
            LocalDate date, BigDecimal gain, boolean dated) {
        return CapitalDividendAccountModel.GiftedDisposition.builder()
                .date(date)
                .gain(gain)
                .dated(dated)
                .build();
    }

    /**
     * A year reassessed is, half the time, for a later year's losses carried back to it: the newest of its own; half of
     * those with its claims as they were before them (Schedule 2 line 260, Schedule 4 lines 130 and 225), each drawn as
     * a claim is on what it had before.
     */
    private static Arbitrary<CorporateTaxCase.Losses> carriedBack(boolean reassessed, CorporateTaxCase c) {
        var losses = c.losses();
        if (!reassessed) {
            return Arbitraries.just(losses);
        }
        Arbitrary<Optional<CorporateTaxCase.ClaimsBefore>> before = optional(
                1,
                1,
                Combinators.combine(
                                claim(Vintages.total(c.gifts().carriedForward())
                                        .add(c.statements().donations())),
                                claim(Vintages.total(losses.nonCapitalLosses())),
                                claim(losses.capitalLosses()))
                        .as((donations, nonCapital, capital) -> CorporateTaxCase.ClaimsBefore.builder()
                                .donations(donations)
                                .nonCapitalLosses(nonCapital)
                                .capitalLosses(capital)
                                .build()));
        return Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(losses)),
                Tuple.of(1, carriedBackPastTheIncome(c)),
                Tuple.of(
                        2,
                        Combinators.combine(dollars(200_000), sometimes(3, dollars(100_000)), before)
                                .as((nonCapital, capital, claims) -> {
                                    var vintages = new ArrayList<>(losses.nonCapitalLosses());
                                    vintages.add(CorporateTaxCase.ByYear.builder()
                                            .yearsBefore(1)
                                            .amount(nonCapital)
                                            .build());
                                    return losses.toBuilder()
                                            .nonCapitalLosses(vintages)
                                            .nonCapitalLossesCarriedBack(nonCapital)
                                            .capitalLosses(
                                                    losses.capitalLosses().add(capital))
                                            .capitalLossesCarriedBack(capital)
                                            .claimsBefore(claims.orElse(null))
                                            .build();
                                })));
    }

    /**
     * A later year's loss carried back to a year whose income its own earlier losses already take, its claim left out
     * (the most the year can use): those losses exactly the income left for line 130, so the carried-back loss is
     * deducted whole past it, or more than it, so they aren't all deducted and it gets nothing (s. 111(3)(b)(i)).
     */
    private static Arbitrary<CorporateTaxCase.Losses> carriedBackPastTheIncome(CorporateTaxCase c) {
        var none = c.toBuilder()
                .losses(c.losses().toBuilder()
                        .nonCapitalLosses(List.of())
                        .nonCapitalTransferred(List.of())
                        .nonCapitalLossClaim(null)
                        .build())
                .build();
        var worked = SafeIncomeModel.applied(none);
        BigDecimal income =
                Amounts.dollarsOf(TaxableIncome.of(worked, Schedule1.of(worked)).taxableIncome());
        return Combinators.combine(between(2, 20), sometimes(2, dollars(50_000)), dollars(200_000))
                .as((yearsBefore, more, nonCapital) -> none.losses().toBuilder()
                        .nonCapitalLosses(Stream.of(
                                        CorporateTaxCase.ByYear.builder()
                                                .yearsBefore(yearsBefore)
                                                .amount(income.add(more))
                                                .build(),
                                        CorporateTaxCase.ByYear.builder()
                                                .yearsBefore(1)
                                                .amount(nonCapital)
                                                .build())
                                .filter(v -> v.amount().signum() > 0)
                                .toList())
                        .nonCapitalLossesCarriedBack(nonCapital)
                        .claimsBefore(null)
                        .build());
    }

    /** A return as last assessed: any figures, each RDTOH's refund within it. */
    private static Arbitrary<ReassessmentModel.AsAssessed> asAssessed() {
        return Combinators.combine(
                        sometimes(2, dollars(100_000)), sometimes(2, dollars(150_000)), sometimes(2, dollars(200_000)))
                .as(Tuple::of)
                .flatMap(t -> at(Combinators.combine(
                                Arbitraries.frequencyOf(Tuple.of(1, zero()), Tuple.of(1, part(t.get1()))),
                                Arbitraries.frequencyOf(Tuple.of(1, zero()), Tuple.of(1, part(t.get2()))),
                                Arbitraries.of(false, true),
                                sometimes(3, dollars(20_000)),
                                sometimes(2, amount(200_000)))
                        .as((refundE, refundN, negative, partIII1, balance) -> ReassessmentModel.AsAssessed.builder()
                                .erdtoh(t.get1())
                                .nerdtoh(t.get2())
                                .refundFromErdtoh(refundE)
                                .refundFromNerdtoh(refundN)
                                .grip(negative ? t.get3().negate() : t.get3())
                                .partIII1Tax(partIII1)
                                .balance(balance)
                                .build())));
    }

    /**
     * Schedule 55 line 180 by dividend (s. 185.1(2): "in respect of an eligible dividend"): the year's eligible
     * dividends as one to three, each with its election drawn ({@link #byDividend}); none paid, none elected.
     */
    private static Arbitrary<CorporateTaxCase> withClaims(CorporateTaxCase c) {
        // s. 185.1(2) doesn't reach a designation s. 89(1) (c) describes: none elected under it.
        if (c.investmentIncome().eligibleDividendsPaid().signum() == 0
                || c.generalRateIncomePool().artificial()) {
            return Arbitraries.just(c.toBuilder()
                    .generalRateIncomePool(c.generalRateIncomePool().toBuilder()
                            .electedOrdinary(BigDecimal.ZERO)
                            .claims(List.of())
                            .build())
                    .build());
        }
        return byDividend(c).map(Claimed::payer);
    }

    private record Claimed(CorporateTaxCase payer, @Nullable List<CorporateTaxGroup.Part> parts) {}

    /**
     * The payer's eligible dividends of the year as one to three original dividends, each on a day of its own (on a
     * class of its own), with an election under s. 185.1(2) on each at times (nil, part of the dividend, or all of it,
     * so at times past its own excessive designation and capped to it); half the time the recipient's part of each
     * (none, all or part of the class) given too.
     */
    private static Arbitrary<Claimed> byDividend(CorporateTaxCase payer) {
        if (payer.generalRateIncomePool().artificial()) {
            return withClaims(payer).map(p -> new Claimed(p, null));
        }
        BigDecimal total = payer.investmentIncome().eligibleDividendsPaid();
        Arbitrary<Integer> n = total.compareTo(new BigDecimal("0.10")) < 0 ? Arbitraries.just(1) : between(1, 3);
        return n.flatMap(k -> at(day(payer).list().ofSize(k).map(TreeSet::new)))
                .flatMap(days -> at(splitDividends(total, days.size()).flatMap(dividends -> {
                    var dayList = List.copyOf(days);
                    return at(all(
                                    dividends.size(),
                                    i -> Arbitraries.frequencyOf(
                                                    Tuple.of(1, zero()),
                                                    Tuple.of(1, part(dividends.get(i))),
                                                    Tuple.of(1, Arbitraries.just(dividends.get(i))))
                                            .map(claimed -> GripModel.Claim.builder()
                                                    .date(dayList.get(i))
                                                    .eligibleDividend(dividends.get(i))
                                                    .claimed(claimed)
                                                    .build()))
                            .flatMap(claims -> at(parts(claims)
                                    .map(parts -> new Claimed(
                                            payer.toBuilder()
                                                    .generalRateIncomePool(payer.generalRateIncomePool().toBuilder()
                                                            .claims(claims)
                                                            // Line 180 given with the claims is their total as claimed,
                                                            // in
                                                            // its dollars; the return caps each at its own designation.
                                                            .electedOrdinary(
                                                                    Amounts.dollarsOf(Amounts.sum(claims.stream()
                                                                            .map(GripModel.Claim::claimed)
                                                                            .toList())))
                                                            .build())
                                                    .build(),
                                            parts.orElse(null))))));
                })));
    }

    /** {@code total} over {@code n} dividends, each a cent at least: each a part of what's left, the last the rest. */
    private static Arbitrary<List<BigDecimal>> splitDividends(BigDecimal total, int n) {
        return between(0, 100).list().ofSize(n - 1).map(percents -> {
            var dividends = new ArrayList<BigDecimal>();
            BigDecimal left = total;
            for (int p : percents) {
                BigDecimal d = left.multiply(BigDecimal.valueOf(p, 2))
                        .setScale(2, RoundingMode.DOWN)
                        .max(CENT)
                        .min(left.subtract(CENT));
                dividends.add(d);
                left = left.subtract(d);
            }
            dividends.add(left);
            return List.copyOf(dividends);
        });
    }

    /** Half the time, the recipient's part of each claim's dividend (none, part or all), at least one. */
    private static Arbitrary<Optional<List<CorporateTaxGroup.Part>>> parts(List<GripModel.Claim> claims) {
        Arbitrary<List<CorporateTaxGroup.Part>> parts = all(claims.size(), i -> {
                    BigDecimal d = claims.get(i).eligibleDividend();
                    return Arbitraries.frequencyOf(
                            Tuple.of(1, zero()), Tuple.of(1, part(d)), Tuple.of(1, Arbitraries.just(d)));
                })
                .map(amounts -> {
                    var list = new ArrayList<CorporateTaxGroup.Part>();
                    for (int i = 0; i < claims.size(); i++) {
                        if (amounts.get(i).signum() > 0) {
                            list.add(new CorporateTaxGroup.Part(claims.get(i).date(), amounts.get(i)));
                        }
                    }
                    if (list.isEmpty()) {
                        list.add(new CorporateTaxGroup.Part(
                                claims.getFirst().date(), claims.getFirst().eligibleDividend()));
                    }
                    return List.copyOf(list);
                });
        return optional(1, 1, parts);
    }

    // The payments' facts.

    /**
     * Last year's figures: the taxes either side of $3,000 and the taxable income either side of the business limit (on
     * it at times), a figure not shown at times, its second instalment bases the same; each subparagraph it may pay by,
     * federal and the province's its own (s. 157(1)(a), (1.1)(a); Ontario's s. 116(1), (1.1) para. 1), with its
     * estimate under (i); last year's first day and Reg. 5301(3)(b)'s longer year; a subsidiary's distribution in
     * last year at times.
     */
    private static Arbitrary<PaymentsModel.Facts> payments(LocalDate start) {
        Arbitrary<@Nullable BigDecimal> limit = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(null)),
                Tuple.of(1, zero()),
                Tuple.of(1, dollars(500_000)),
                Tuple.of(2, Arbitraries.just(new BigDecimal("500000"))));
        Arbitrary<PaymentsModel.Option> options = Arbitraries.of(PaymentsModel.Option.values());
        return Combinators.combine(options, options, limit, lastYearStart(start))
                .as(Tuple::of)
                .flatMap(t -> at(Builders.withBuilder(() -> PaymentsModel.Facts.builder()
                                .option(t.get1())
                                .provincialOption(t.get2())
                                .businessLimitLastYear(t.get3())
                                .lastYearStart(t.get4().orElse(null)))
                        .use(t.get1() == PaymentsModel.Option.ESTIMATED_TAX ? tax() : Arbitraries.just(null))
                        .in((b, v) -> b.estimatedTax(v))
                        .use(t.get2() == PaymentsModel.Option.ESTIMATED_TAX ? tax() : Arbitraries.just(null))
                        .in((b, v) -> b.provincialEstimatedTax(v))
                        .use(secondBase(t.get1()))
                        .in((b, v) -> b.secondInstalmentBase(v))
                        .use(secondBase(t.get2()))
                        .in((b, v) -> b.provincialSecondInstalmentBase(v))
                        .use(tax())
                        .in((b, v) -> b.federalTaxLastYear(v))
                        .use(tax())
                        .in((b, v) -> b.provincialTaxLastYear(v))
                        // Always given with the opening (F27's ruling: no stand-in for it).
                        .use(
                                t.get3() == null
                                        ? lastYearIncome()
                                        : Arbitraries.frequencyOf(
                                                Tuple.of(1, Arbitraries.just(t.get3())), Tuple.of(3, lastYearIncome())))
                        .in((b, v) -> b.taxableIncomeLastYear(v))
                        .use(Arbitraries.of(false, true))
                        .in((b, v) -> b.smallBusinessDeductionLastYear(v))
                        .use(sometimes(3, amount(50_000).map(a -> a.subtract(BigDecimal.valueOf(10_000)))))
                        .in((b, v) -> b.taxOwingLastYear(v))
                        .use(sometimes(5, dollars(20_000)))
                        .in((b, v) -> b.partIIITaxOwingLastYear(v))
                        .use(optional(1, 2, yearBeforeLast()))
                        .in((b, v) -> b.yearBeforeLast(v.orElse(null)))
                        .use(chance(5, 1))
                        .in((b, v) -> b.noTaxationYearEndedLastCalendarYear(v))
                        .use(sometimes(5, dollars(400_000)))
                        .in((b, v) -> b.subsidiariesTaxableIncome(v))
                        .use(sometimes(5, dollars(500_000)))
                        .in((b, v) -> b.subsidiariesBusinessLimit(v))
                        .use(longerYearIfShort(start, t.get4().orElse(null)))
                        .in((b, v) -> b.longerYear(v.orElse(null)))
                        .use(optional(3, 1, distributed(start, t.get4().orElse(null))))
                        .in((b, v) -> v.map(d -> b.subsidiaryDistributed(d.day())
                                        .subsidiaryFirstInstalmentBase(d.federal())
                                        .subsidiaryProvincialFirstInstalmentBase(d.provincial()))
                                .orElse(b))
                        .use(optional(3, 1, actualInstalments(start)))
                        .in((b, v) -> b.actualInstalments(v.orElse(null)))
                        .build(PaymentsModel.Facts.FactsBuilder::build)));
    }

    private static Arbitrary<PaymentsModel.ActualInstalments> actualInstalments(LocalDate start) {
        Arbitrary<PaymentsModel.ActualPayment> payment = Combinators.combine(
                        between(-30, 460).map(start::plusDays), amount(20_000).filter(a -> a.signum() > 0))
                .as(PaymentsModel.ActualPayment::new);
        return payment.list().ofMinSize(0).ofMaxSize(5).map(PaymentsModel.ActualInstalments::new);
    }

    private static Arbitrary<BigDecimal> lastYearIncome() {
        return Arbitraries.frequencyOf(Tuple.of(1, dollars(600_000)), Tuple.of(1, dollars(3_000_000)));
    }

    private record Distributed(LocalDate day, BigDecimal federal, BigDecimal provincial) {}

    /**
     * A subsidiary's property distributed on a day of last year (Reg. 5301(6)): a month's first or last day, the day
     * before the one numbered as last year's first, or last year's first or last day, at times.
     */
    private static Arbitrary<Distributed> distributed(LocalDate start, @Nullable LocalDate lastYearStart) {
        LocalDate first = lastYearStart == null ? PaymentsModel.fullYearBefore(start) : lastYearStart;
        long days = ChronoUnit.DAYS.between(first, start);
        return Combinators.combine(longsBetween(0, days - 1), between(0, 5), tax(), tax())
                .as((offset, edgeCase, federal, provincial) -> {
                    LocalDate day = first.plusDays(offset);
                    LocalDate edge = switch (edgeCase) {
                        case 0 -> day.withDayOfMonth(day.lengthOfMonth());
                        case 1 -> day.withDayOfMonth(1);
                        case 2 ->
                            day.withDayOfMonth(Math.min(first.getDayOfMonth(), day.lengthOfMonth()))
                                    .minusDays(1);
                        case 3 -> first;
                        // Last year's last day, a month's end only where the year ends on one.
                        case 4 -> start.minusDays(1);
                        default -> day;
                    };
                    return new Distributed(
                            edge.isBefore(first) || !edge.isBefore(start) ? day : edge, federal, provincial);
                });
    }

    /**
     * Last year's first day: none (a full year) half the time; else given as a full year's, or a year of 30 to 182
     * days, 183, 184 to 365, or 366 to 371 (53 weeks), 182 and 366 at times, or from the last February 29 within 53
     * weeks.
     */
    private static Arbitrary<Optional<LocalDate>> lastYearStart(LocalDate start) {
        Arbitrary<Optional<LocalDate>> byDays = Arbitraries.frequencyOf(
                Tuple.of(6, Arbitraries.just(Optional.empty())),
                Tuple.of(1, Arbitraries.just(Optional.of(PaymentsModel.fullYearBefore(start)))),
                Tuple.of(1, between(30, 182).map(d -> Optional.of(start.minusDays(d)))),
                Tuple.of(1, Arbitraries.of(182, 183).map(d -> Optional.of(start.minusDays(d)))),
                Tuple.of(1, between(184, 365).map(d -> Optional.of(start.minusDays(d)))),
                Tuple.of(
                        1,
                        Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(366)), Tuple.of(1, between(366, 371)))
                                .map(d -> Optional.of(start.minusDays(d)))),
                Tuple.of(1, Arbitraries.just(Optional.of(start.minusDays(371)))));
        LocalDate leapDay = lastLeapDay(start);
        return leapDay == null
                ? byDays
                : Arbitraries.frequencyOf(Tuple.of(12, byDays), Tuple.of(1, Arbitraries.just(Optional.of(leapDay))));
    }

    /** The last February 29 before {@code start}, none within 371 days. */
    private static @Nullable LocalDate lastLeapDay(LocalDate start) {
        for (int year = start.getYear(); year >= start.getYear() - 1; year--) {
            if (Year.isLeap(year)) {
                LocalDate leapDay = LocalDate.of(year, 2, 29);
                if (leapDay.isBefore(start) && ChronoUnit.DAYS.between(leapDay, start) <= 371) {
                    return leapDay;
                }
            }
        }
        return null;
    }

    /** Two times in three where last year is shorter than 183 days, Reg. 5301(3)(b)'s longer year. */
    private static Arbitrary<Optional<PaymentsModel.LongerYear>> longerYearIfShort(
            LocalDate start, @Nullable LocalDate lastYearStart) {
        if (lastYearStart == null || ChronoUnit.DAYS.between(lastYearStart, start) >= 183) {
            return Arbitraries.just(Optional.empty());
        }
        return optional(1, 2, longerYear(lastYearStart));
    }

    /**
     * Reg. 5301(3)(b)'s year: 183 days to 53 weeks, 183 and 371 at times, ending the day before last year starts or
     * earlier (short years between); its taxes as last year's are drawn.
     */
    private static Arbitrary<PaymentsModel.LongerYear> longerYear(LocalDate lastYearStart) {
        return Combinators.combine(
                        Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.just(1)), Tuple.of(1, between(1, 200))),
                        Arbitraries.frequencyOf(
                                Tuple.of(1, Arbitraries.just(183)),
                                Tuple.of(1, Arbitraries.just(371)),
                                Tuple.of(2, between(183, 371))),
                        tax(),
                        tax())
                .as((before, days, federal, provincial) -> {
                    LocalDate end = lastYearStart.minusDays(before);
                    return new PaymentsModel.LongerYear(end.minusDays(days - 1), end, federal, provincial);
                });
    }

    /** The year before last's taxable income either side of its business limit (on it at times), claimed or not. */
    private static Arbitrary<PaymentsModel.YearBeforeLast> yearBeforeLast() {
        return Arbitraries.frequencyOf(Tuple.of(1, zero()), Tuple.of(3, dollars(500_000)))
                .flatMap(limit -> at(Combinators.combine(
                                Arbitraries.frequencyOf(
                                        Tuple.of(1, Arbitraries.just(limit)), Tuple.of(3, dollars(700_000))),
                                Arbitraries.of(false, true))
                        .as((income, claimed) -> PaymentsModel.YearBeforeLast.builder()
                                .taxableIncome(income)
                                .businessLimit(limit)
                                .smallBusinessDeductionClaimed(claimed)
                                .build())));
    }

    /** A second instalment base: given with the option that pays by it, otherwise given or not. */
    private static Arbitrary<@Nullable BigDecimal> secondBase(PaymentsModel.Option option) {
        return option == PaymentsModel.Option.SECOND_AND_FIRST_INSTALMENT_BASES ? tax() : tax().injectNull(0.5);
    }

    private static Arbitrary<BigDecimal> tax() {
        return Arbitraries.frequencyOf(
                Tuple.of(1, zero()),
                Tuple.of(1, between(-1, 1).map(d -> BigDecimal.valueOf(3000 + d))),
                Tuple.of(1, dollars(6_000)),
                Tuple.of(2, dollars(300_000)));
    }

    // The wind-up.

    /**
     * Its cash (owing more at times; {@link #fitted} sets it to the payout drawn), its investments (none at times) with
     * a gain or a loss, its paid-up capital, the year's tax it has paid, and half the time its share classes and
     * holders ({@link #withShares}).
     */
    private static Arbitrary<WindUpModel.Facts> windUp(LocalDate end) {
        Arbitrary<BigDecimal> investments =
                Arbitraries.frequencyOf(Tuple.of(1, zero()), Tuple.of(3, amount(1_500_000)));
        return investments
                .flatMap(i -> at(Combinators.combine(
                                Arbitraries.frequencyOf(
                                        Tuple.of(1, amount(100_000).map(i::add)), Tuple.of(3, part(i))),
                                Arbitraries.frequencyOf(
                                        Tuple.of(1, amount(100_000).map(BigDecimal::negate)),
                                        Tuple.of(7, amount(800_000))),
                                sometimes(2, amount(200_000)),
                                sometimes(3, amount(50_000)))
                        .as((costBase, cash, paidUpCapital, taxPaid) -> WindUpModel.Facts.builder()
                                .cash(cash)
                                .investments(i)
                                .investmentsCostBase(costBase)
                                .paidUpCapital(paidUpCapital)
                                .taxPaid(taxPaid)
                                .build())))
                .flatMap(f ->
                        at(Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(f)), Tuple.of(1, withShares(f, end)))))
                .flatMap(f -> at(inKind(f)))
                .flatMap(f -> at(withPolicies(f)));
    }

    /**
     * Life insurance policies a third of the time, one or two: a cash surrender value to $300,000 (nil at times, a
     * term policy), an adjusted cost basis either side of it (a cent either side, or equal, at times), and a fair
     * market value half the time, at least the cash value (what a surrender would pay, s. 148(9) "value" (a)):
     * the cash value itself at times, or up to $400,000 more.
     */
    private static Arbitrary<WindUpModel.Facts> withPolicies(WindUpModel.Facts f) {
        Arbitrary<WindUpModel.Policy> policy = Arbitraries.frequencyOf(
                        Tuple.of(1, zero()), Tuple.of(4, amount(300_000)))
                .flatMap(csv -> at(Combinators.combine(
                                Arbitraries.frequencyOf(
                                        Tuple.of(3, amount(300_000)),
                                        Tuple.of(1, Arbitraries.just(csv)),
                                        Tuple.of(
                                                1,
                                                between(-1, 1)
                                                        .map(d -> csv.add(BigDecimal.valueOf(d, 2))
                                                                .max(BigDecimal.ZERO)))),
                                Arbitraries.frequencyOf(
                                                Tuple.of(1, Arbitraries.just(csv)),
                                                Tuple.of(3, amount(400_000).map(csv::add)))
                                        .injectNull(0.5))
                        .as((acb, fmv) -> WindUpModel.Policy.builder()
                                .cashSurrenderValue(csv)
                                .adjustedCostBasis(acb)
                                .fairMarketValue(fmv)
                                .build())));
        return Arbitraries.frequencyOf(
                        Tuple.of(2, Arbitraries.just(List.<WindUpModel.Policy>of())),
                        Tuple.of(1, policy.list().ofMinSize(1).ofMaxSize(2)))
                .map(policies -> f.toBuilder().policies(policies).build());
    }

    /**
     * Shares of other corporations distributed in kind a third of the time, one or two holdings (1 to 100 shares, an
     * adjusted cost base to $200,000, a value to $300,000, so a gain or a loss), the value left out a third of the time
     * where the parent holds every share; half of them owned since the parent last acquired control of the corporation
     * (their value then to $300,000, their cost amount then to $200,000), designated in {@link #bumped}.
     */
    private static Arbitrary<WindUpModel.Facts> inKind(WindUpModel.Facts f) {
        var parent = f.parent();
        boolean allTheParents = parent.isPresent()
                && f.shareClasses().stream()
                        .allMatch(k -> f.shareholders().get(parent.get()).holdings().stream()
                                        .filter(x -> x.shareClass().equals(k.id()))
                                        .map(WindUpModel.Holding::shares)
                                        .reduce(BigDecimal.ZERO, BigDecimal::add)
                                        .compareTo(f.issued(k.id()))
                                == 0);
        Arbitrary<WindUpModel.InKind> item = Combinators.combine(
                        longsBetween(1, 100),
                        amount(200_000),
                        allTheParents ? amount(300_000).injectNull(1.0 / 3) : amount(300_000),
                        chance(1, 1),
                        amount(300_000),
                        amount(200_000))
                .as((shares, costBase, value, atControl, valueThen, costThen) -> WindUpModel.InKind.builder()
                        .shares(BigDecimal.valueOf(shares))
                        .adjustedCostBase(costBase)
                        .fairMarketValue(value)
                        .fairMarketValueAtControl(atControl ? valueThen : null)
                        .costAmountAtControl(atControl ? costThen : null)
                        .build());
        return Arbitraries.frequencyOf(
                        Tuple.of(2, Arbitraries.just(List.<WindUpModel.InKind>of())),
                        Tuple.of(
                                1,
                                all(2, k -> item).flatMap(two -> between(1, 2).map(n -> two.subList(0, n)))))
                .map(items -> {
                    var named = new ArrayList<WindUpModel.InKind>();
                    for (int k = 0; k < items.size(); k++) {
                        named.add(items.get(k).toBuilder()
                                .corporation("held-" + k)
                                .build());
                    }
                    return f.toBuilder().sharesDistributed(named).build();
                });
    }

    /**
     * Each s. 88(1) distribution's bump designated on its shares in kind owned since control was last acquired, on
     * either path (paid out before the winding-up, the shares are still distributed on it): the
     * most (d) allows two times in four, nil or a part ({@link WindUpModel#mostBumps}); where the most is nil, nil or
     * left out alike.
     */
    private static Arbitrary<CorporateTaxGroup> bumped(CorporateTaxGroup g) {
        Arbitrary<CorporateTaxGroup> bumped = Arbitraries.just(g);
        for (int i = 0; i < g.members().size(); i++) {
            int member = i;
            var w = g.members().get(i).windUp();
            if (w == null
                    || w.parent().isEmpty()
                    || w.sharesDistributed().stream().allMatch(k -> k.fairMarketValueAtControl() == null)) {
                continue;
            }
            bumped = bumped.flatMap(so -> {
                var c = so.members().get(member);
                var f = c.windUp();
                var adjusted = so.precedingYears().isEmpty()
                        ? so
                        : so.fileWithPrecedingYears().adjustedLossYear();
                var most = WindUpModel.mostBumps(adjusted.member(member));
                return all(
                                f.sharesDistributed().size(),
                                k -> f.sharesDistributed().get(k).fairMarketValueAtControl() == null
                                        ? Arbitraries.just(java.util.Optional.<BigDecimal>empty())
                                        : most.get(k).signum() == 0
                                                ? Arbitraries.of(
                                                        java.util.Optional.<BigDecimal>empty(),
                                                        java.util.Optional.of(BigDecimal.ZERO))
                                                : Arbitraries.frequencyOf(
                                                                Tuple.of(2, Arbitraries.just(most.get(k))),
                                                                Tuple.of(1, zero()),
                                                                Tuple.of(1, part(most.get(k))))
                                                        .map(java.util.Optional::of))
                        .map(designated -> {
                            var items = new ArrayList<WindUpModel.InKind>();
                            for (int k = 0; k < designated.size(); k++) {
                                items.add(f.sharesDistributed().get(k).toBuilder()
                                        .bumpDesignated(designated.get(k).orElse(null))
                                        .build());
                            }
                            return with(
                                    so,
                                    member,
                                    c.toBuilder()
                                            .windUp(f.toBuilder()
                                                    .sharesDistributed(items)
                                                    .build())
                                            .build());
                        });
            });
        }
        return bumped;
    }

    /**
     * One to three classes of shares ({@link #shareClass}), the right to the remaining property held by one at least,
     * and a class with none issued one time in six; held among one to three corporations and none to two holders
     * outside the request (individuals, trusts or corporations), the shares no holder given holds at times
     * ({@link #classShares}); each holder's persons not at arm's length immediately before and, a third of the time, at
     * the distribution (a union with them) ({@link #persons}); each holding with an adjusted cost base to $400,000,
     * dividends received without facts at times, and its s. 112(3.01) facts ({@link #holdings}). Half of them with a
     * first holder drawn about 90% of each class, half of those distributing on the winding-up: the model decides s.
     * 88(1)'s parent ({@link WindUpModel.Facts#parent}). The 5% edge drawn on the first class a third of the time
     * ({@link #atFivePercent}).
     */
    private static Arbitrary<WindUpModel.Facts> withShares(WindUpModel.Facts facts, LocalDate end) {
        return Combinators.combine(between(1, 3), between(1, 3), between(0, 2), chance(1, 1), chance(5, 1))
                .as(Tuple::of)
                .flatMap(t -> {
                    int classes = t.get1();
                    int holders = t.get2();
                    int others = t.get3();
                    boolean parentish = t.get4();
                    Arbitrary<List<Boolean>> small = all(
                            holders,
                            h -> !(parentish && h == 0) && holders > 1 ? chance(3, 1) : Arbitraries.just(false));
                    return at(Combinators.combine(
                                    small,
                                    all(classes, CorporateTaxRequests::shareClass),
                                    all(others, o -> Arbitraries.of(WindUpModel.Kind.values())))
                            .as(Tuple::of)
                            .flatMap(s -> at(Combinators.combine(
                                                    all(
                                                            classes,
                                                            k -> classShares(holders, others, s.get1(), parentish)),
                                                    all(holders, h -> persons(h, holders, others)),
                                                    all(classes * holders, x -> holding()),
                                                    Arbitraries.of(false, true),
                                                    Arbitraries.of(0, 1, 2, 3, 4, 5))
                                            .as((shares, persons, drawn, onWindingUp, five) -> held(
                                                    facts,
                                                    t.get5(),
                                                    s.get2(),
                                                    s.get3(),
                                                    shares,
                                                    persons,
                                                    drawn,
                                                    onWindingUp,
                                                    five)))
                                    .flatMap(f -> at(holdings(f, end)))));
                })
                // Valid: one class with shares issued carries the right to the remaining property.
                .filter(WindUpModel::remainingPropertyHeld);
    }

    /**
     * A class of shares: a redemption value (to $300,000, its paid-up capital up to it) a third of the time for the
     * first, a quarter for the others, so two or more fixed claims share a payout short of them pro rata; the right to
     * the remaining property given on a fixed class a third of the time, on another (either way) a third.
     */
    private static Arbitrary<WindUpModel.ShareClass> shareClass(int k) {
        Arbitrary<@Nullable BigDecimal> value =
                Arbitraries.frequencyOf(Tuple.of(k == 0 ? 2 : 3, Arbitraries.just(null)), Tuple.of(1, amount(300_000)));
        Arbitrary<@Nullable Boolean> other = Arbitraries.frequencyOf(
                Tuple.of(4, Arbitraries.just(null)),
                Tuple.of(1, Arbitraries.just(true)),
                Tuple.of(1, Arbitraries.just(false)));
        return value.flatMap(v -> at(Combinators.combine(
                        v != null ? part(v) : sometimes(2, amount(200_000)),
                        v != null ? chance(2, 1).map(remaining -> remaining ? Boolean.TRUE : null) : other)
                .as((paidUp, remaining) -> WindUpModel.ShareClass.builder()
                        .id("class-" + k)
                        .paidUpCapital(paidUp)
                        .redemptionValue(v)
                        .remainingProperty(remaining)
                        .build())));
    }

    /**
     * A class's shares: each holder's in the request, each other holder's, the shares no holder given holds and whether
     * its issued shares are given (absent half the time; given, equal to those held unless some are unlisted). A small
     * holder 0 to 2, the others none a quarter of the time, else 1 to 1,000 (an other holder's to 300); one holder at
     * least. The first holder, drawn about 90%: exactly 90% of the issued shares, a share under, or above (s. 88(1)'s
     * "not less than 90%"), the class's mode its own.
     */
    private static Arbitrary<ClassShares> classShares(int holders, int others, List<Boolean> small, boolean parentish) {
        return Combinators.combine(
                        all(
                                holders,
                                h -> small.get(h)
                                        ? longsBetween(0, 2)
                                        : Arbitraries.frequencyOf(
                                                Tuple.of(1, Arbitraries.just(0L)),
                                                Tuple.of(3, longsBetween(1, 1_000)))),
                        all(
                                others,
                                o -> Arbitraries.frequencyOf(
                                        Tuple.of(1, Arbitraries.just(0L)), Tuple.of(2, longsBetween(1, 300)))),
                        Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.just(0L)), Tuple.of(1, longsBetween(1, 500))),
                        Arbitraries.of(Ninety.values()),
                        Arbitraries.of(false, true),
                        between(0, holders - 1),
                        longsBetween(1, 1_000))
                .as((drawn, theirs, unlisted, ninety, given, anyone, some) -> {
                    var shares = new ArrayList<>(drawn);
                    long rest =
                            shares.stream().skip(1).mapToLong(Long::longValue).sum()
                                    + theirs.stream().mapToLong(Long::longValue).sum()
                                    + unlisted;
                    if (parentish) {
                        shares.set(
                                0,
                                switch (rest == 0 ? Ninety.ABOVE : ninety) {
                                    case EXACTLY -> 9 * rest;
                                    case UNDER -> 9 * rest - 1;
                                    case ABOVE -> 9 * rest + some % 100 + 1;
                                });
                    } else if (shares.stream().mapToLong(Long::longValue).sum() == 0) {
                        shares.set(anyone, some);
                    }
                    return new ClassShares(List.copyOf(shares), theirs, unlisted, given || unlisted > 0);
                });
    }

    private enum Ninety {
        EXACTLY,
        UNDER,
        ABOVE
    }

    /** A class's shares as drawn ({@link #classShares}). */
    private record ClassShares(List<Long> holders, List<Long> others, long unlisted, boolean issuedGiven) {}

    /**
     * A holder's persons not at arm's length immediately before (each other holder of shares one time in six, each of
     * two persons holding none half the time) and at the distribution: absent two times in three, else those and,
     * half the time, one more (a union on the closing day).
     */
    private static Arbitrary<Persons> persons(int holder, int holders, int others) {
        var holding = new ArrayList<String>();
        for (int h = 0; h < holders; h++) {
            if (h != holder) {
                holding.add("holder-" + h);
            }
        }
        for (int o = 0; o < others; o++) {
            holding.add("other-" + o);
        }
        var everyone = new ArrayList<>(holding);
        everyone.add("person-0");
        everyone.add("person-1");
        return Combinators.combine(
                        all(holding.size(), i -> chance(5, 1)),
                        all(2, i -> chance(1, 1)),
                        chance(2, 1),
                        chance(1, 1),
                        Arbitraries.of(everyone))
                .as((in, personsIn, atTheDistribution, union, more) -> {
                    var before = new TreeSet<String>();
                    for (int i = 0; i < holding.size(); i++) {
                        if (in.get(i)) {
                            before.add(holding.get(i));
                        }
                    }
                    for (int p = 0; p < 2; p++) {
                        if (personsIn.get(p)) {
                            before.add("person-" + p);
                        }
                    }
                    if (!atTheDistribution) {
                        return new Persons(before, null);
                    }
                    var at = new TreeSet<>(before);
                    if (union) {
                        at.add(more);
                    }
                    return new Persons(before, at);
                });
    }

    private record Persons(Set<String> before, @Nullable Set<String> atTheDistribution) {}

    /** A holding's cost base and dividends received without facts. */
    private static Arbitrary<BigDecimal[]> holding() {
        return Combinators.combine(amount(400_000), sometimes(3, amount(100_000)))
                .as((costBase, dividends) -> new BigDecimal[] {costBase, dividends});
    }

    private static WindUpModel.Facts held(
            WindUpModel.Facts facts,
            boolean emptyClass,
            List<WindUpModel.ShareClass> drawnClasses,
            List<WindUpModel.Kind> kinds,
            List<ClassShares> shares,
            List<Persons> persons,
            List<BigDecimal[]> drawnHoldings,
            boolean onWindingUp,
            int five) {
        int holders = persons.size();
        var classes = new ArrayList<WindUpModel.ShareClass>();
        for (int k = 0; k < drawnClasses.size(); k++) {
            var c = shares.get(k);
            long held = c.holders().stream().mapToLong(Long::longValue).sum()
                    + c.others().stream().mapToLong(Long::longValue).sum();
            // The right to the remaining property is given only to a class with shares issued (ClassesOfTheWindUp).
            var drawn = drawnClasses.get(k);
            classes.add(drawn.toBuilder()
                    .issuedShares(c.issuedGiven() ? BigDecimal.valueOf(held + c.unlisted()) : null)
                    .remainingProperty(
                            (c.issuedGiven() ? held + c.unlisted() : held) > 0 ? drawn.remainingProperty() : null)
                    .build());
        }
        if (emptyClass) {
            classes.add(WindUpModel.ShareClass.builder()
                    .id("class-none")
                    .paidUpCapital(BigDecimal.ZERO)
                    .issuedShares(five % 2 == 0 ? BigDecimal.ZERO : null)
                    .build());
        }
        var shareholders = new ArrayList<WindUpModel.Holder>();
        for (int h = 0; h < holders; h++) {
            var holdings = new ArrayList<WindUpModel.Holding>();
            for (int k = 0; k < drawnClasses.size(); k++) {
                long n = shares.get(k).holders().get(h);
                if (n == 0) {
                    continue;
                }
                var drawn = drawnHoldings.get(k * holders + h);
                holdings.add(WindUpModel.Holding.builder()
                        .shareClass(classes.get(k).id())
                        .shares(BigDecimal.valueOf(n))
                        .adjustedCostBase(drawn[0])
                        .dividendsReceived(drawn[1])
                        .build());
            }
            shareholders.add(WindUpModel.Holder.builder()
                    .id("holder-" + h)
                    .holdings(holdings)
                    .notAtArmsLength(persons.get(h).before())
                    .notAtArmsLengthAtTheDistribution(persons.get(h).atTheDistribution())
                    .build());
        }
        var others = new ArrayList<WindUpModel.OtherHolder>();
        for (int o = 0; o < kinds.size(); o++) {
            var byClass = new LinkedHashMap<String, BigDecimal>();
            for (int k = 0; k < drawnClasses.size(); k++) {
                long n = shares.get(k).others().get(o);
                if (n > 0) {
                    byClass.put(classes.get(k).id(), BigDecimal.valueOf(n));
                }
            }
            others.add(new WindUpModel.OtherHolder("other-" + o, kinds.get(o), byClass));
        }
        var f = facts.toBuilder()
                .paidUpCapital(BigDecimal.ZERO)
                .shareClasses(classes)
                .shareholders(shareholders)
                .otherHolders(others)
                .build();
        f = atFivePercent(f, five);
        // An outside corporation with 90% of each class is refused (a parent outside the request): a trust instead.
        var valid = new ArrayList<WindUpModel.OtherHolder>();
        for (var o : f.otherHolders()) {
            var g = f;
            boolean ninety = o.kind() == WindUpModel.Kind.CORPORATION
                    && f.shareClasses().stream()
                            .allMatch(k -> o.shares()
                                            .getOrDefault(k.id(), BigDecimal.ZERO)
                                            .multiply(BigDecimal.TEN)
                                            .compareTo(g.issued(k.id()).multiply(BigDecimal.valueOf(9)))
                                    >= 0);
            valid.add(ninety ? o.toBuilder().kind(WindUpModel.Kind.TRUST).build() : o);
        }
        f = f.toBuilder().otherHolders(valid).build();
        return f.toBuilder()
                .distributedOnWindingUp(onWindingUp && f.parent().isPresent())
                .build();
    }

    /**
     * s. 112(3.01)(a)'s 5% on the first class, two draws in six, for the first small holder holding it: the class's
     * issued shares given as twenty times what it and its persons at the distribution hold (exactly 5%), or a share
     * fewer (just over), where that is at least the shares held.
     */
    private static WindUpModel.Facts atFivePercent(WindUpModel.Facts f, int five) {
        if (five > 1) {
            return f;
        }
        var first = f.shareClasses().getFirst();
        for (var h : f.shareholders()) {
            BigDecimal own = h.holdings().stream()
                    .filter(x -> x.shareClass().equals(first.id()))
                    .map(WindUpModel.Holding::shares)
                    .findFirst()
                    .orElse(BigDecimal.ZERO);
            if (own.signum() == 0 || own.compareTo(BigDecimal.TWO) > 0) {
                continue;
            }
            var group = new HashSet<>(
                    h.notAtArmsLengthAtTheDistribution() == null
                            ? h.notAtArmsLength()
                            : h.notAtArmsLengthAtTheDistribution());
            group.add(h.id());
            BigDecimal owned = BigDecimal.ZERO;
            for (var o : f.shareholders()) {
                if (group.contains(o.id())) {
                    owned = owned.add(o.holdings().stream()
                            .filter(x -> x.shareClass().equals(first.id()))
                            .map(WindUpModel.Holding::shares)
                            .reduce(BigDecimal.ZERO, BigDecimal::add));
                }
            }
            for (var o : f.otherHolders()) {
                if (group.contains(o.id())) {
                    owned = owned.add(o.shares().getOrDefault(first.id(), BigDecimal.ZERO));
                }
            }
            BigDecimal issued = owned.multiply(BigDecimal.valueOf(20)).subtract(BigDecimal.valueOf(five));
            if (issued.compareTo(f.held(first.id())) < 0) {
                return f;
            }
            var classes = new ArrayList<>(f.shareClasses());
            classes.set(0, first.toBuilder().issuedShares(issued).build());
            return f.toBuilder().shareClasses(classes).build();
        }
        return f;
    }

    /**
     * Each holding's s. 112(3.01) facts: owned since 365 days before the winding-up (enough), 364 (not), long before,
     * or not given; and none to two dividends received on it before, each on a day from then (or 1,000 days before) to
     * the winding-up, with the payer's shares that day (the corporation's own, as immediately before) two times in
     * three and the holder's persons not at arm's length that day, drawn day by day.
     */
    private static Arbitrary<WindUpModel.Facts> holdings(WindUpModel.Facts f, LocalDate end) {
        var issued = new LinkedHashMap<String, BigDecimal>();
        f.shareClasses().forEach(k -> issued.put(k.id(), f.issued(k.id())));
        var held = new LinkedHashMap<String, Map<String, BigDecimal>>();
        for (var h : f.shareholders()) {
            var byClass = new LinkedHashMap<String, BigDecimal>();
            h.holdings().forEach(x -> byClass.merge(x.shareClass(), x.shares(), BigDecimal::add));
            held.put(h.id(), byClass);
        }
        f.otherHolders().forEach(o -> held.put(o.id(), o.shares()));
        var payer = new WindUpModel.PayerShares(null, issued, held);
        var everyone = new ArrayList<>(held.keySet());
        everyone.add("person-0");
        everyone.add("person-1");
        Arbitrary<WindUpModel.Facts> drawn = Arbitraries.just(f);
        for (int h = 0; h < f.shareholders().size(); h++) {
            for (int x = 0; x < f.shareholders().get(h).holdings().size(); x++) {
                int holder = h;
                int holding = x;
                drawn = drawn.flatMap(so -> at(facts(
                                so.shareholders().get(holder).holdings().get(holding),
                                end,
                                payer,
                                everyone,
                                so.shareholders().get(holder).id())
                        .map(withFacts -> {
                            var shareholders = new ArrayList<>(so.shareholders());
                            var holdings =
                                    new ArrayList<>(shareholders.get(holder).holdings());
                            holdings.set(holding, withFacts);
                            shareholders.set(
                                    holder,
                                    shareholders.get(holder).toBuilder()
                                            .holdings(holdings)
                                            .build());
                            return so.toBuilder().shareholders(shareholders).build();
                        })));
            }
        }
        return drawn;
    }

    private static Arbitrary<WindUpModel.Holding> facts(
            WindUpModel.Holding holding,
            LocalDate end,
            WindUpModel.PayerShares payer,
            List<String> everyone,
            String self) {
        var others = everyone.stream().filter(id -> !id.equals(self)).toList();
        Arbitrary<@Nullable LocalDate> since = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(end.minusDays(365))),
                Tuple.of(1, Arbitraries.just(end.minusDays(364))),
                Tuple.of(1, Arbitraries.just(null)),
                Tuple.of(2, longsBetween(366, 3_000).map(end::minusDays)));
        return since.flatMap(s -> at(Arbitraries.frequencyOf(
                        Tuple.of(3, Arbitraries.just(0)),
                        Tuple.of(1, Arbitraries.just(1)),
                        Tuple.of(1, Arbitraries.just(2)))
                .flatMap(n -> at(all(n, i -> dividend(s == null ? end.minusDays(1_000) : s, end, payer, others))))
                .map(dividends ->
                        holding.toBuilder().ownedSince(s).dividends(dividends).build())));
    }

    private static Arbitrary<WindUpModel.Dividend> dividend(
            LocalDate from, LocalDate end, WindUpModel.PayerShares payer, List<String> others) {
        return Combinators.combine(
                        daysFrom(from, end), payment(50_000), chance(1, 2), all(others.size(), i -> chance(3, 1)))
                .as((day, amount, withFacts, in) -> {
                    var persons = new TreeSet<String>();
                    for (int i = 0; i < others.size(); i++) {
                        if (in.get(i)) {
                            persons.add(others.get(i));
                        }
                    }
                    return new WindUpModel.Dividend(day, amount, withFacts ? payer : null, persons);
                });
    }

    // The group.

    /**
     * An associate outside the request: with a lone associated member, the rest of its agreement; with several, a third
     * of the time, with no share of the limit; its figures always given (none is "not known"), its share at times
     * redrawn ({@link #outsideShare}) and its taxable capital or investment income at the grind ({@link
     * #outsideAtTheGrind}). Column 5 for each of several members.
     */
    private static Arbitrary<CorporateTaxGroup> group(List<CorporateTaxCase> members) {
        int count = members.size();
        var first = members.getFirst();
        Arbitrary<Optional<CorporateTaxGroup.Outside>> outside;
        if (count == 1 && first.association().associated()) {
            var a = first.association();
            BigDecimal share = a.agreementShare();
            outside = outsideYears(CorporateTaxGroup.Outside.builder()
                            .share(
                                    share == null
                                            ? BigDecimal.ZERO
                                            : a.agreementTotal().subtract(share))
                            .adjustedAggregateInvestmentIncome(a.associatesAdjustedAggregateInvestmentIncome())
                            .taxableCapital(a.associatesTaxableCapital())
                            .build())
                    .map(Optional::of);
        } else if (count > 1) {
            outside = optional(
                    2,
                    1,
                    Combinators.combine(sometimes(2, dollars(200_000)), sometimes(2, dollars(30_000_000)))
                            .as((income, capital) -> CorporateTaxGroup.Outside.builder()
                                    .share(BigDecimal.ZERO)
                                    .adjustedAggregateInvestmentIncome(income)
                                    .taxableCapital(capital)
                                    .build())
                            .flatMap(o -> at(outsideYears(o))));
        } else {
            outside = Arbitraries.just(Optional.empty());
        }
        return outside.flatMap(o -> {
                    if (count == 1) {
                        return Arbitraries.just(CorporateTaxGroup.builder()
                                .members(members)
                                .outside(o.orElse(null))
                                .build());
                    }
                    return at(shares(count + (o.isPresent() ? 1 : 0)).map(shares -> {
                        var withShares = new ArrayList<CorporateTaxCase>();
                        for (int i = 0; i < count; i++) {
                            var c = members.get(i);
                            withShares.add(c.toBuilder()
                                    .association(c.association().toBuilder()
                                            .associatedLastYear(true)
                                            .agreementShare(shares.get(i))
                                            .build())
                                    .build());
                        }
                        return CorporateTaxGroup.builder()
                                .members(withShares)
                                .outside(o.map(x -> x.toBuilder()
                                                .share(shares.get(count))
                                                .build())
                                        .orElse(null))
                                .build();
                    }));
                })
                .flatMap(g -> at(outsideShare(g)))
                .flatMap(g -> at(outsideAtTheGrind(g)))
                .flatMap(g -> at(associatedInterest(g)));
    }

    /**
     * The outside associates' column 5 at times other than drawn: left out (the request not knowing it), nil, or the
     * rest of 100% after the members' shares, exactly or a hundredth of a percent (column 5's precision) either side
     * (s. 125(3)(a), (b)), 100% at most as each member's is.
     */
    private static Arbitrary<CorporateTaxGroup> outsideShare(CorporateTaxGroup g) {
        var o = g.outside();
        if (o == null) {
            return Arbitraries.just(g);
        }
        BigDecimal rest = BigDecimal.ONE.subtract(
                g.members().stream().map(CorporateTaxGroup::share).reduce(BigDecimal.ZERO, BigDecimal::add));
        BigDecimal hundredth = new BigDecimal("0.0001");
        return Arbitraries.frequencyOf(
                        Tuple.of(6, Arbitraries.just(Optional.ofNullable(o.share()))),
                        Tuple.of(2, Arbitraries.just(Optional.<BigDecimal>empty())),
                        Tuple.of(1, Arbitraries.just(Optional.of(BigDecimal.ZERO))),
                        Tuple.of(
                                3,
                                Arbitraries.of(rest, rest.add(hundredth), rest.subtract(hundredth))
                                        .map(x -> Optional.of(
                                                x.max(BigDecimal.ZERO).min(BigDecimal.ONE)))))
                .map(share -> g.toBuilder()
                        .outside(o.toBuilder().share(share.orElse(null)).build())
                        .build());
    }

    /**
     * The outside associates' taxable capital or adjusted aggregate investment income at times placing the group's
     * total (every member's and theirs) at, a cent or a dollar either side of, where s. 125(5.1)(a)'s grind starts ($10
     * million) or exhausts the limit ($50 million), or (b)'s ($50,000, $150,000), where the members' own leave room.
     */
    private static Arbitrary<CorporateTaxGroup> outsideAtTheGrind(CorporateTaxGroup g) {
        var o = g.outside();
        if (o == null) {
            return Arbitraries.just(g);
        }
        BigDecimal capital = BigDecimal.ZERO;
        BigDecimal income = BigDecimal.ZERO;
        for (var m : g.members()) {
            capital = capital.add(m.taxableCapitalOfTheCalendarYearBefore());
            income = income.add(m.adjustedAggregateInvestmentIncomeOfTheCalendarYearBefore());
        }
        BigDecimal members = capital;
        BigDecimal membersIncome = income;
        Arbitrary<BigDecimal> off = Arbitraries.of(
                new BigDecimal("-1"), new BigDecimal("-0.01"), BigDecimal.ZERO, new BigDecimal("0.01"), BigDecimal.ONE);
        return Combinators.combine(
                        Arbitraries.frequencyOf(
                                Tuple.of(8, Arbitraries.just(0)), Tuple.of(1, Arbitraries.of(1, 2, 3, 4))),
                        off)
                .as((which, by) -> {
                    var b = o.toBuilder();
                    switch (which) {
                        case 1 -> b.taxableCapital(rest(10_000_000, by, members));
                        case 2 -> b.taxableCapital(rest(50_000_000, by, members));
                        case 3 -> b.adjustedAggregateInvestmentIncome(rest(50_000, by, membersIncome));
                        case 4 -> b.adjustedAggregateInvestmentIncome(rest(150_000, by, membersIncome));
                        default -> {}
                    }
                    return g.toBuilder().outside(b.build()).build();
                });
    }

    /** What brings {@code members} to {@code threshold} and {@code by}, nil at least. */
    private static BigDecimal rest(long threshold, BigDecimal by, BigDecimal members) {
        return BigDecimal.valueOf(threshold).add(by).subtract(members).max(BigDecimal.ZERO);
    }

    /**
     * For each member of an associated group, zero to two s. 129(6) rows whose portions stay within Canadian interest
     * (plus T5 box 13) and whose expenses stay within investmentExpenses; one in eight a clause 125(1)(a)(i)(C)
     * non-CCPC or elected payer.
     */
    private static Arbitrary<CorporateTaxGroup> associatedInterest(CorporateTaxGroup g) {
        if (!g.associated()) {
            return Arbitraries.just(g);
        }
        return all(g.members().size(), i -> associatedInterestRows(g, i)).map(rows -> {
            var members = new ArrayList<CorporateTaxCase>(g.members().size());
            for (int i = 0; i < g.members().size(); i++) {
                members.add(g.members().get(i).toBuilder()
                        .fromAssociatedCorporations(rows.get(i))
                        .build());
            }
            return g.toBuilder().members(members).build();
        });
    }

    private static Arbitrary<List<CorporateTaxCase.FromAssociatedCorporation>> associatedInterestRows(
            CorporateTaxGroup g, int i) {
        var c = g.members().get(i);
        BigDecimal totalInterest = c.statements().interest().add(c.slipInterest());
        BigDecimal totalExpenses = c.statements().investmentExpenses();
        if (totalInterest.signum() == 0 && totalExpenses.signum() == 0) {
            return Arbitraries.just(List.of());
        }
        var payers = new ArrayList<String>();
        for (int j = 0; j < g.members().size(); j++) {
            if (j != i) {
                payers.add(CorporateTaxEngine.memberId(j));
            }
        }
        if (g.outside() != null) {
            payers.add("outside-associate");
        }
        if (payers.isEmpty()) {
            return Arbitraries.just(List.of());
        }
        Arbitrary<List<CorporateTaxCase.FromAssociatedCorporation>> drawn = between(1, 2)
                .flatMap(count -> at(associatedRow(payers, totalInterest, totalExpenses)
                        .flatMap(first -> count == 1
                                ? Arbitraries.just(List.of(first))
                                : at(associatedRow(
                                                payers,
                                                totalInterest.subtract(first.deductiblePortion()),
                                                totalExpenses.subtract(first.expenses()))
                                        .map(second -> List.of(first, second))))));
        return Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(List.of())), Tuple.of(1, drawn));
    }

    private static Arbitrary<CorporateTaxCase.FromAssociatedCorporation> associatedRow(
            List<String> payers, BigDecimal maxInterest, BigDecimal maxExpenses) {
        return Combinators.combine(
                        Arbitraries.of(payers), boundedAmount(maxInterest), boundedAmount(maxExpenses), chance(7, 1))
                .as((payer, portion, expenses, nonCcpc) -> CorporateTaxCase.FromAssociatedCorporation.builder()
                        .payerId(payer)
                        .deductiblePortion(portion)
                        .expenses(expenses)
                        .payerNotACcpcOrElected(nonCcpc)
                        .build());
    }

    private static Arbitrary<BigDecimal> boundedAmount(BigDecimal max) {
        if (max.signum() <= 0) {
            return zero();
        }
        return Arbitraries.frequencyOf(Tuple.of(1, zero()), Tuple.of(2, part(max)), Tuple.of(1, Arbitraries.just(max)));
    }

    /**
     * The associates' taxable incomes this year and last, their business limits last year and their taxable capital
     * this year.
     */
    private static Arbitrary<CorporateTaxGroup.Outside> outsideYears(CorporateTaxGroup.Outside outside) {
        Arbitrary<BigDecimal> income =
                Arbitraries.frequencyOf(Tuple.of(1, dollars(300_000)), Tuple.of(1, dollars(3_000_000)));
        return Combinators.combine(
                        income,
                        income,
                        sometimes(2, dollars(500_000)),
                        Arbitraries.frequencyOf(Tuple.of(1, dollars(9_000_000)), Tuple.of(1, dollars(30_000_000))))
                .as((thisYear, lastYear, limits, capital) -> outside.toBuilder()
                        .taxableIncome(thisYear)
                        .taxableIncomeLastYear(lastYear)
                        .businessLimitsLastYear(limits)
                        .taxableCapitalThisYear(capital)
                        .build());
    }

    /**
     * Column 5 for each: a split of 100% in twentieths or at column 5's own precision (two decimals of a percentage),
     * at times less, at times more (all nil, s. 125(3)(b)), at times every share 0 (a group filing no agreement, s.
     * 125(2)).
     */
    private static Arbitrary<List<BigDecimal>> shares(int count) {
        return Combinators.combine(between(0, 10_000).list().ofSize(count - 1), chance(1, 1), between(0, 6))
                .as((draws, twentieths, adjust) -> {
                    int unit = twentieths ? 500 : 1;
                    var shares = new ArrayList<BigDecimal>();
                    int left = 10_000;
                    for (int i = 0; i < count; i++) {
                        int part = i == count - 1 ? left : Math.min(draws.get(i) / unit * unit, left);
                        left -= part;
                        shares.add(BigDecimal.valueOf(part, 4));
                    }
                    if (adjust == 0) {
                        // Each share is 100% at most (the request's bound), the total past it.
                        BigDecimal smallest =
                                shares.stream().min(BigDecimal::compareTo).orElseThrow();
                        shares.set(shares.indexOf(smallest), smallest.add(new BigDecimal("0.25")));
                    } else if (adjust == 1) {
                        shares.set(
                                count - 1,
                                BigDecimal.ZERO.max(shares.get(count - 1).subtract(new BigDecimal("0.10"))));
                    } else if (adjust == 2) {
                        shares.replaceAll(x -> BigDecimal.ZERO);
                    } else if (adjust == 3 && !twentieths) {
                        // A hundredth of a percent past 100% in all.
                        shares.set(
                                count - 1,
                                shares.get(count - 1)
                                        .add(new BigDecimal("0.0001"))
                                        .min(BigDecimal.ONE));
                    }
                    return List.copyOf(shares);
                });
    }

    /**
     * With several members, a quarter of the time the second paying the first a dividend ({@link #paying}), a quarter
     * winding up with the first, which holds its shares ({@link #windingUpWith}), else the second distributed to the
     * first under s. 88(1) a quarter of the time, wound up into it before the year a quarter.
     */
    private static Arbitrary<CorporateTaxGroup> relations(CorporateTaxGroup g) {
        if (g.members().size() == 1) {
            return Arbitraries.just(g);
        }
        Arbitrary<CorporateTaxGroup> distributions = Combinators.combine(
                        optional(3, 1, distribution(g)),
                        // A subsidiary wound up before the year is in the parent's opening: the parent had one.
                        g.members().getFirst().payments().precedingYear()
                                ? optional(3, 1, woundUp(g))
                                : Arbitraries.just(Optional.<CorporateTaxGroup.WoundUp>empty()))
                .as((d, w) -> g.toBuilder()
                        .distribution(d.flatMap(x -> x).orElse(null))
                        .woundUp(w.orElse(null))
                        .build());
        return Arbitraries.frequencyOf(
                Tuple.of(1, paying(g)), Tuple.of(2, distributions), Tuple.of(1, windingUpWith(g)));
    }

    /**
     * The second member winding up with the first, which holds its shares (the request's windUp.subsidiaries): the
     * first's parent under s. 88(1) (every share, its property distributed to it or sold and paid out on the
     * winding-up, or 90% to 99% sold), its property distributed on a day of both their years, the winding-up
     * commenced that day, or up to 500 days before, and where before the parent's year its s. 88(1.1)(f) election
     * either way; else a holder of 10% to 89% or of 5% or less, its shares in one or two lots by when it acquired them
     * (about 365 days before the winding-up at times, s. 112(3.01)(b)), each with a cost base and dividends received.
     * The subsidiary's wind-up is drawn plain: one class of 10,000 shares, the rest an individual's at arm's length;
     * under s. 88(1) one owing more than all it has isn't drawn (SubsidiaryWindUp.owesMoreThanItHas).
     */
    private static Arbitrary<CorporateTaxGroup> windingUpWith(CorporateTaxGroup g) {
        var parent0 = g.members().getFirst();
        var subsidiary0 = g.members().get(1);
        if (parent0.asAssessed() != null || subsidiary0.asAssessed() != null) {
            return Arbitraries.just(g);
        }
        Arbitrary<WindUpModel.Facts> parentsWindUp =
                parent0.windUp() == null ? windUp(parent0.taxYearEnd()) : Arbitraries.just(parent0.windUp());
        Arbitrary<BigDecimal> investments = Arbitraries.frequencyOf(Tuple.of(1, zero()), Tuple.of(3, amount(600_000)));
        var plain = investments
                .flatMap(i -> at(Combinators.combine(
                                Arbitraries.frequencyOf(
                                        Tuple.of(1, amount(100_000).map(i::add)), Tuple.of(3, part(i))),
                                amount(400_000),
                                sometimes(2, dollars(100_000)))
                        .as((costBase, cash, paidUpCapital) -> WindUpModel.Facts.builder()
                                .cash(cash)
                                .investments(i)
                                .investmentsCostBase(costBase)
                                .paidUpCapital(BigDecimal.ZERO)
                                .shareClasses(List.of(WindUpModel.ShareClass.builder()
                                        .id("common")
                                        .paidUpCapital(paidUpCapital)
                                        .issuedShares(SubsidiaryWindUp.ISSUED)
                                        .build()))
                                .build())))
                .flatMap(f -> at(withPolicies(f)));
        var lot = Combinators.combine(
                        dollars(300_000),
                        Arbitraries.frequencyOf(Tuple.of(1, zero()), Tuple.of(1, dollars(50_000))),
                        Arbitraries.frequencyOf(
                                Tuple.of(1, Arbitraries.just(Optional.<Integer>empty())),
                                Tuple.of(2, between(-3, 3).map(Optional::of)),
                                Tuple.of(1, between(4, 900).map(Optional::of))))
                .as((costBase, dividends, days) -> Tuple.of(costBase, dividends, days));
        return Combinators.combine(
                        parentsWindUp,
                        plain,
                        between(0, 4),
                        between(10, 89),
                        between(1, 5),
                        lot.list().ofMinSize(1).ofMaxSize(2),
                        between(1, 9_999),
                        distribution(g))
                .flatAs((pw, sw, kind, percent, small, lots, cut, day) -> {
                    var parent = parent0.toBuilder().windUp(pw).build();
                    boolean isParent = kind <= 2;
                    if (day.isEmpty() || (!isParent && !within(subsidiary0.taxYearEnd(), parent))) {
                        return Arbitraries.just(g);
                    }
                    BigDecimal share = switch (kind) {
                        case 0, 1 -> BigDecimal.ONE;
                        case 2 -> BigDecimal.valueOf(90 + percent % 10, 2);
                        case 3 -> BigDecimal.valueOf(percent, 2);
                        default -> BigDecimal.valueOf(small, 2);
                    };
                    BigDecimal held = share.multiply(SubsidiaryWindUp.ISSUED);
                    // The lots' parts: two at {@code cut} ten-thousandths of the holder's shares and the rest.
                    var parts = lots.size() == 1 || isParent
                            ? List.of(BigDecimal.ONE)
                            : List.of(BigDecimal.valueOf(cut, 4), BigDecimal.ONE.subtract(BigDecimal.valueOf(cut, 4)));
                    LocalDate end = subsidiary0.taxYearEnd();
                    // A third of those under 90% in one lot, and of those 90% to 99% sold and distributed on the
                    // winding-up (s. 88(1)): a preferred class too (redeemable, its paid-up capital half of it, its own
                    // cost base), the parent the same part of each, the rest two outside holders'.
                    boolean several = (!isParent || kind == 2) && parts.size() == 1 && cut % 3 == 0;
                    var drawn = new ArrayList<SubsidiaryWindUp.Lot>();
                    var holdings = new ArrayList<WindUpModel.Holding>();
                    for (int k = 0; k < parts.size(); k++) {
                        var t = lots.get(k);
                        LocalDate since = isParent
                                ? null
                                : t.get3().map(d -> end.minusDays(365 + d)).orElse(null);
                        BigDecimal preferredCost = BigDecimal.valueOf(cut, 0);
                        drawn.add(new SubsidiaryWindUp.Lot(
                                parts.get(k), several ? t.get1().add(preferredCost) : t.get1(), t.get2(), since));
                        if (several) {
                            holdings.add(WindUpModel.Holding.builder()
                                    .shareClass("preferred")
                                    .shares(held.stripTrailingZeros())
                                    .adjustedCostBase(preferredCost)
                                    .ownedSince(since)
                                    .build());
                        }
                        holdings.add(WindUpModel.Holding.builder()
                                .shareClass("common")
                                .shares(parts.get(k).multiply(held).stripTrailingZeros())
                                .adjustedCostBase(t.get1())
                                .dividendsReceived(t.get2())
                                .ownedSince(since)
                                .build());
                    }
                    BigDecimal rest = SubsidiaryWindUp.ISSUED.subtract(held);
                    BigDecimal first = rest.multiply(BigDecimal.valueOf(small))
                            .divide(BigDecimal.valueOf(6), 0, java.math.RoundingMode.FLOOR);
                    var common = sw.shareClasses().getFirst();
                    var withClasses = !several
                            ? sw
                            : sw.toBuilder()
                                    .shareClasses(List.of(
                                            WindUpModel.ShareClass.builder()
                                                    .id("preferred")
                                                    .paidUpCapital(BigDecimal.valueOf(cut * 5L, 0))
                                                    .redemptionValue(BigDecimal.valueOf(cut * 10L, 0))
                                                    .issuedShares(SubsidiaryWindUp.ISSUED)
                                                    .remainingProperty(false)
                                                    .build(),
                                            common.toBuilder()
                                                    .remainingProperty(true)
                                                    .build()))
                                    .build();
                    var subsidiaryWindUp = withClasses.toBuilder()
                            .distributedOnWindingUp(isParent && kind != 0)
                            .shareholders(List.of(WindUpModel.Holder.builder()
                                    .id(CorporateTaxEngine.memberId(0))
                                    .holdings(holdings)
                                    .build()))
                            .otherHolders(
                                    several
                                            ? List.of(
                                                    new WindUpModel.OtherHolder(
                                                            "other-0",
                                                            WindUpModel.Kind.INDIVIDUAL,
                                                            Map.of("preferred", first, "common", first)),
                                                    new WindUpModel.OtherHolder(
                                                            "other-1",
                                                            WindUpModel.Kind.TRUST,
                                                            Map.of(
                                                                    "preferred",
                                                                    rest.subtract(first),
                                                                    "common",
                                                                    rest.subtract(first))))
                                            : held.compareTo(SubsidiaryWindUp.ISSUED) < 0
                                                    ? List.of(new WindUpModel.OtherHolder(
                                                            "other-0",
                                                            WindUpModel.Kind.INDIVIDUAL,
                                                            Map.of("common", SubsidiaryWindUp.ISSUED.subtract(held))))
                                                    : List.of())
                            .build();
                    var holding = SubsidiaryWindUp.Holding.builder()
                            .share(share)
                            .parent(isParent)
                            .propertyDistributed(kind == 0)
                            .sharesAdjustedCostBase(drawn.getFirst().adjustedCostBase())
                            .dividendsReceived(lots.getFirst().get2())
                            .lots(isParent ? List.of() : drawn)
                            .build();
                    var members = new ArrayList<>(g.members());
                    members.set(0, parent);
                    members.set(
                            1, subsidiary0.toBuilder().windUp(subsidiaryWindUp).build());
                    var with = g.toBuilder()
                            .members(members)
                            .distribution(null)
                            .woundUp(null)
                            .windUpWith(new CorporateTaxGroup.MemberWindUp(0, 1, holding))
                            .build();
                    if (!isParent) {
                        return Arbitraries.just(with);
                    }
                    if (with.subsidiaryOwesMoreThanItHas()) {
                        return Arbitraries.just(g);
                    }
                    var distributed = day.get();
                    return Combinators.combine(
                                    Arbitraries.frequencyOf(
                                            Tuple.of(1, Arbitraries.just(Optional.<Integer>empty())),
                                            Tuple.of(3, between(0, 500).map(Optional::of))),
                                    Arbitraries.of(false, true),
                                    netCapitalLossesBesideTheParents(with.members()))
                            .as((before, elected, beside) -> {
                                LocalDate commenced = before.map(
                                                d -> distributed.day().minusDays(d))
                                        .orElse(null);
                                LocalDate from = commenced == null ? distributed.day() : commenced;
                                return with.toBuilder()
                                        .members(beside)
                                        .distribution(new CorporateTaxGroup.Distribution(
                                                0,
                                                1,
                                                distributed.day(),
                                                commenced,
                                                from.isBefore(parent.taxYearStart()) ? elected : null))
                                        .build();
                            });
                });
    }

    /**
     * Half the time, net capital losses of the subsidiary (the second member) that its winding-up makes the parent's
     * (the first) for the parent's years in which their loss years ended (s. 88(1.2)), placed beside the parent's own:
     * one in a year the parent has its own balance of, at another rate than the parent's (s. 111(1.1)(a) C), and one in
     * a year it has none of, at a rate other than one half; at the cent. Both need a preceding year (their openings).
     */
    private static Arbitrary<List<CorporateTaxCase>> netCapitalLossesBesideTheParents(List<CorporateTaxCase> members) {
        var parent = members.get(0);
        var subsidiary = members.get(1);
        if (!parent.payments().precedingYear() || !subsidiary.payments().precedingYear()) {
            return Arbitraries.just(members);
        }
        Arbitrary<BigDecimal> amount = Arbitraries.bigDecimals()
                .between(new BigDecimal("0.01"), BigDecimal.valueOf(40_000))
                .ofScale(2);
        var rates = List.of("0.5", "0.6667", "0.75", "0.6");
        return Combinators.combine(
                        Arbitraries.of(false, true), between(2, 9), between(0, 3), between(1, 3), amount, amount)
                .as((placed, parentsYear, rateDraw, otherRate, own, theirs) -> {
                    if (!placed) {
                        return members;
                    }
                    var parentsLosses = new ArrayList<>(parent.losses().earlierNetCapitalLosses());
                    var mine = parentsLosses.stream()
                            .filter(l -> l.yearsBefore() == parentsYear)
                            .findFirst()
                            .orElse(null);
                    if (mine == null) {
                        mine = new CorporateTaxCase.NetCapitalLoss(
                                parentsYear, own, new BigDecimal(rates.get(rateDraw)));
                        parentsLosses.add(mine);
                    }
                    var subsidiarysLosses = new ArrayList<>(subsidiary.losses().earlierNetCapitalLosses());
                    // Another rate than the parent's own of that year, and one other than one half in a year without.
                    BigDecimal sameYearRate = new BigDecimal(rates.get(
                            (rates.indexOf(mine.inclusionRate().toPlainString()) + otherRate) % rates.size()));
                    BigDecimal otherYearRate = new BigDecimal(rates.get(otherRate));
                    var parentsYears = parentsLosses.stream()
                            .map(CorporateTaxCase.NetCapitalLoss::yearsBefore)
                            .toList();
                    boolean same = false;
                    boolean other = false;
                    for (int k = 2; k <= 9; k++) {
                        int at = k;
                        var given = subsidiary.payments().taxationYearEnds();
                        boolean pastTheEnds = !given.isEmpty() && k > given.size();
                        if (pastTheEnds || subsidiarysLosses.stream().anyMatch(l -> l.yearsBefore() == at)) {
                            continue;
                        }
                        int index = TaxationYears.including(parent, NetCapitalLosses.lossYear(subsidiary, k))
                                .index();
                        if (!same && index == parentsYear) {
                            subsidiarysLosses.add(new CorporateTaxCase.NetCapitalLoss(k, theirs, sameYearRate));
                            same = true;
                        } else if (!other && index >= 2 && !parentsYears.contains(index)) {
                            subsidiarysLosses.add(new CorporateTaxCase.NetCapitalLoss(k, theirs, otherYearRate));
                            other = true;
                        }
                    }
                    if (!parent.payments().taxationYearEnds().isEmpty()
                            && parentsYear
                                    > parent.payments().taxationYearEnds().size()) {
                        return members;
                    }
                    var placedMembers = new ArrayList<>(members);
                    placedMembers.set(
                            0,
                            parent.toBuilder()
                                    .losses(parent.losses().toBuilder()
                                            .earlierNetCapitalLosses(parentsLosses)
                                            .build())
                                    .build());
                    placedMembers.set(
                            1,
                            subsidiary.toBuilder()
                                    .losses(subsidiary.losses().toBuilder()
                                            .earlierNetCapitalLosses(subsidiarysLosses)
                                            .build())
                                    .build());
                    return List.copyOf(placedMembers);
                });
    }

    private static boolean within(LocalDate day, CorporateTaxCase c) {
        return !day.isBefore(c.taxYearStart()) && !day.isAfter(c.taxYearEnd());
    }

    /**
     * The second member's property distributed to the first on a day of both their years, as Reg. 5301(6)(a) reads it
     * (the parent's year and the subsidiary's that include the particular time), (7) with it.
     */
    private static Arbitrary<Optional<CorporateTaxGroup.Distribution>> distribution(CorporateTaxGroup g) {
        var parent = g.members().getFirst();
        var subsidiary = g.members().get(1);
        var from = Collections.max(List.of(parent.taxYearStart(), subsidiary.taxYearStart()));
        var to = Collections.min(List.of(parent.taxYearEnd(), subsidiary.taxYearEnd()));
        if (from.isAfter(to)) {
            return Arbitraries.just(Optional.empty());
        }
        return longsBetween(0, ChronoUnit.DAYS.between(from, to))
                .map(d -> Optional.of(new CorporateTaxGroup.Distribution(0, 1, from.plusDays(d))));
    }

    /**
     * The second member wound up into the first before the year (s. 88(1)(e.9)(iii)), first receiving an asset around
     * the second's last year end, either side of it or on it.
     */
    private static Arbitrary<CorporateTaxGroup.WoundUp> woundUp(CorporateTaxGroup g) {
        var parentStart = g.members().getFirst().taxYearStart();
        var subsidiaryStart = g.members().get(1).taxYearStart();
        return Combinators.combine(between(-30, 30), dollars(400_000), dollars(500_000))
                .as((days, income, limit) -> {
                    var around = subsidiaryStart.minusDays(1).plusDays(days);
                    return new CorporateTaxGroup.WoundUp(
                            0, 1, around.isBefore(parentStart) ? around : parentStart.minusDays(1), income, limit);
                });
    }

    /**
     * The second member paying the first a taxable dividend on shares it wholly holds (s. 186(4)(a)): an eligible or a
     * non-eligible one, within what the payer paid of that kind; the payer designating eligible dividends past its pool
     * at times, with an election under s. 185.1(2) at times, and at times paying a capital dividend past its account
     * (s. 184(3)), and on an eligible one s. 185.1(2)(c) dividing what the recipient received; half the time the
     * recipient receiving the payer's capital dividends too ({@link #withCapitalDividends}); a third of the time,
     * instead, a portion of the payer's dividend to its trust that the trust designated to the first (s. 104(19)).
     */
    private static Arbitrary<CorporateTaxGroup> paying(CorporateTaxGroup g) {
        return Arbitraries.frequencyOf(
                        Tuple.of(2, Arbitraries.just(Optional.<CorporateTaxCase.PayerShares>empty())),
                        Tuple.of(1, designatedShares().map(Optional::of)))
                .flatMap(designated -> at(paying(g, designated.orElse(null))));
    }

    /**
     * {@link #paying(CorporateTaxGroup)}'s draw, the dividend received on shares the recipient wholly holds, or, with
     * {@code designated}, a portion of the payer's dividend to its trust designated to it under s. 104(19): given as
     * the trust designated it (no parts by day), connected or not as {@code designated} has it (a {@link
     * CorporateTaxGroup.MemberDividend} or a {@link CorporateTaxGroup.MemberPortfolio}), with no capital dividends.
     */
    private static Arbitrary<CorporateTaxGroup> paying(
            CorporateTaxGroup g, CorporateTaxCase.@Nullable PayerShares designated) {
        var recipient0 = g.members().get(0);
        var payer0 = g.members().get(1);
        return Combinators.combine(
                        Arbitraries.of(false, true),
                        amount(300_000).map(a -> a.max(new BigDecimal("1.00"))),
                        noPool(payer0.generalRateIncomePool()),
                        Arbitraries.frequencyOf(Tuple.of(1, zero()), Tuple.of(1, dollars(200_000))),
                        pastTheAccount(payer0))
                .as((eligible, received, pool, elected, account) -> {
                    var facts = payer0.investmentIncome();
                    var payer = payer0.toBuilder()
                            .investmentIncome(facts.toBuilder()
                                    .taxableDividendsPaid(
                                            facts.taxableDividendsPaid().add(received))
                                    .eligibleDividendsPaid(
                                            eligible
                                                    ? facts.eligibleDividendsPaid()
                                                            .add(received)
                                                    : facts.eligibleDividendsPaid())
                                    .build())
                            .generalRateIncomePool(
                                    pool.toBuilder().electedOrdinary(elected).build())
                            .capitalDividendAccount(account)
                            .build();
                    return Tuple.of(eligible, received, payer);
                })
                .flatMap(t -> at(optional(3, 1, safeIncome(t.get2())))
                        .map(safe -> Tuple.of(t.get1(), t.get2(), t.get3(), safe)))
                .flatMap(t -> at((t.get1() && designated == null
                                ? Arbitraries.frequencyOf(
                                        Tuple.of(1, byDividend(t.get3())),
                                        Tuple.of(1, withClaims(t.get3()).map(p -> new Claimed(p, null))))
                                : withClaims(t.get3()).map(p -> new Claimed(p, null)))
                        .map(claimed -> {
                            boolean eligible = t.get1();
                            BigDecimal received = claimed.parts() == null
                                    ? t.get2()
                                    : Amounts.sum(claimed.parts().stream()
                                            .map(CorporateTaxGroup.Part::amount)
                                            .toList());
                            int connected = (int) recipient0.dividendsReceived().stream()
                                    .filter(d -> d.taxable() && d.connected())
                                    .count();
                            var dividends = new ArrayList<>(recipient0.dividendsReceived());
                            dividends.add(CorporateTaxCase.DividendReceived.builder()
                                    .amount(received)
                                    .type(
                                            eligible
                                                    ? CorporateTaxCase.DividendType.ELIGIBLE
                                                    : CorporateTaxCase.DividendType.NON_ELIGIBLE)
                                    .payer(designated == null ? CorporateTaxCase.PayerShares.WHOLLY_HELD : designated)
                                    .designated(designated != null)
                                    .safeIncome(t.get4().orElse(null))
                                    .build());
                            var recipient = recipient0.toBuilder()
                                    .dividendsReceived(dividends)
                                    .association(recipient0.association().toBuilder()
                                            .associated(true)
                                            .associatedLastYear(true)
                                            .build())
                                    .build();
                            var payer = claimed.payer().toBuilder()
                                    .association(claimed.payer().association().toBuilder()
                                            .associated(true)
                                            .associatedLastYear(true)
                                            .build())
                                    .build();
                            var members = new ArrayList<>(g.members());
                            members.set(0, recipient);
                            members.set(1, payer);
                            if (designated != null && !designated.connected()) {
                                return g.toBuilder()
                                        .members(members)
                                        .portfolio(new CorporateTaxGroup.MemberPortfolio(1, 0, dividends.size() - 1))
                                        .build();
                            }
                            return g.toBuilder()
                                    .members(members)
                                    .dividend(new CorporateTaxGroup.MemberDividend(1, 0, connected, claimed.parts()))
                                    .build();
                        })))
                .flatMap(p -> designated != null
                        ? Arbitraries.just(p)
                        : at(Arbitraries.frequencyOf(
                                Tuple.of(1, Arbitraries.just(p)), Tuple.of(1, withCapitalDividends(p)))));
    }

    /**
     * The payer's shares where its trust designated a dividend to the corporation (s. 104(19)): 100 voting shares, the
     * trust's a drawn share of them (half and a share either side, all, none), the corporation beneficially interested
     * in it or not (s. 251(1)(b)), persons related to it holding some at times, the corporation itself now and then
     * holding a few (s. 186(4)(b) reads its own), sometimes a non-voting class.
     */
    private static Arbitrary<CorporateTaxCase.PayerShares> designatedShares() {
        Arbitrary<Integer> trust =
                Arbitraries.frequencyOf(Tuple.of(2, Arbitraries.of(0, 40, 50, 51, 100)), Tuple.of(1, between(0, 100)));
        return trust.flatMap(t -> at(Combinators.combine(
                        Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.just(0)), Tuple.of(1, between(0, 100 - t))),
                        Arbitraries.of(false, true),
                        Arbitraries.of(0, 100),
                        between(1, 10),
                        between(1, 100))
                .flatAs((related, interested, other, votingValue, otherValue) -> Arbitraries.frequencyOf(
                                Tuple.of(3, Arbitraries.just(0)), Tuple.of(1, between(0, 100 - t - related)))
                        .map(owned -> shares(100, votingValue, other, otherValue, owned, 0, related, t, interested)))));
    }

    /** A third of the time, no pool to begin the year, so every eligible dividend is past it. */
    private static Arbitrary<GripModel.Facts> noPool(GripModel.Facts grip) {
        return Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(grip)),
                Tuple.of(
                        1,
                        Arbitraries.just(grip.toBuilder()
                                .gripPrior(BigDecimal.ZERO)
                                .eligibleDividendsPaidPrior(BigDecimal.ZERO)
                                .excessiveDesignationsPrior(BigDecimal.ZERO)
                                .build())));
    }

    /** Half the time, a capital dividend paid past the account, its excess elected a separate dividend. */
    private static Arbitrary<CapitalDividendAccountModel.Case> pastTheAccount(CorporateTaxCase payer) {
        var account = payer.capitalDividendAccount();
        Arbitrary<CapitalDividendAccountModel.Case> past = Combinators.combine(day(payer), amount(200_000))
                .as((day, more) -> {
                    var events = new ArrayList<>(account.events());
                    events.add(CapitalDividendAccountModel.CapitalDividendPaid.builder()
                            .date(day)
                            .amount(account.opening()
                                    .balance()
                                    .max(BigDecimal.ZERO)
                                    .add(more))
                            .separateDividend(true)
                            .build());
                    return account.toBuilder().events(events).build();
                });
        return Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(account)), Tuple.of(1, past));
    }

    /**
     * The payer's capital dividends received by the recipient: each paid on a day of both years of its own (one added
     * where it paid none, past its account at times, elected or not); half the time the recipient's part of each listed
     * by day (none, all or part of the class), else the same share of each (all or half), only their total given (not
     * where the payer winds up within the recipient's year: its wind-up's capital dividend isn't among them); its
     * parts on its account's days on the day paid; at times the recipient paying a capital dividend of its own after
     * the last of them.
     */
    private static Arbitrary<CorporateTaxGroup> withCapitalDividends(CorporateTaxGroup g) {
        var recipient = g.members().get(0);
        var payer = g.members().get(1);
        LocalDate first = recipient.taxYearStart().isAfter(payer.taxYearStart())
                ? recipient.taxYearStart()
                : payer.taxYearStart();
        LocalDate last =
                recipient.taxYearEnd().isBefore(payer.taxYearEnd()) ? recipient.taxYearEnd() : payer.taxYearEnd();
        if (first.isAfter(last)) {
            return Arbitraries.just(g);
        }
        var account = payer.capitalDividendAccount();
        BigDecimal balance = account.opening().balance();
        Arbitrary<List<CapitalDividendAccountModel.Event>> redated = all(account.events().stream()
                .map(e -> e instanceof CapitalDividendAccountModel.CapitalDividendPaid p
                        ? daysFrom(first, last).map(d -> (CapitalDividendAccountModel.Event)
                                p.toBuilder().date(d).build())
                        : Arbitraries.just(e))
                .toList());
        Arbitrary<CapitalDividendAccountModel.Event> added = Combinators.combine(
                        daysFrom(first, last),
                        Arbitraries.frequencyOf(
                                Tuple.of(1, part(balance).map(p -> p.max(new BigDecimal("1.00")))),
                                Tuple.of(1, amount(200_000).map(balance::add))),
                        Arbitraries.of(false, true))
                .as((day, amount, separate) -> CapitalDividendAccountModel.CapitalDividendPaid.builder()
                        .date(day)
                        .amount(amount)
                        .separateDividend(separate)
                        .build());
        Arbitrary<List<CapitalDividendAccountModel.Event>> events = Combinators.combine(redated, added)
                .as((r, a) -> {
                    var all = new ArrayList<>(r);
                    if (all.stream().noneMatch(CapitalDividendAccountModel.CapitalDividendPaid.class::isInstance)) {
                        all.add(a);
                    }
                    return List.copyOf(all);
                });
        // Listed, half, or all of each. A payer winding up pays its capital dividend at its year end, on its shares:
        // ending within the recipient's year, the same share of each would have the recipient receive its share of
        // that one too, which these parts don't give, so its parts are listed by day.
        boolean sameShareOfEach = payer.windUp() == null || payer.taxYearEnd().isAfter(recipient.taxYearEnd());
        return Combinators.combine(events, sameShareOfEach ? Arbitraries.of(0, 0, 1, 2) : Arbitraries.just(0))
                .as(Tuple::of)
                .flatMap(t -> {
                    boolean listed = t.get2() == 0;
                    boolean half = t.get2() == 1;
                    var evs = new ArrayList<>(t.get1());
                    if (half) {
                        // The same half of each: each dividend in even cents, so the half is exact.
                        for (int k = 0; k < evs.size(); k++) {
                            if (evs.get(k) instanceof CapitalDividendAccountModel.CapitalDividendPaid p) {
                                BigDecimal even = p.amount()
                                        .divide(new BigDecimal("0.02"), 0, RoundingMode.DOWN)
                                        .multiply(new BigDecimal("0.02"))
                                        .max(new BigDecimal("0.02"));
                                evs.set(k, p.toBuilder().amount(even).build());
                            }
                        }
                    }
                    var paid = evs.stream()
                            .sorted(Comparator.comparing(CapitalDividendAccountModel.Event::date))
                            .filter(CapitalDividendAccountModel.CapitalDividendPaid.class::isInstance)
                            .map(CapitalDividendAccountModel.CapitalDividendPaid.class::cast)
                            .toList();
                    if (paid.stream()
                                    .map(CapitalDividendAccountModel.Event::date)
                                    .distinct()
                                    .count()
                            != paid.size()) {
                        return Arbitraries.just(g);
                    }
                    Arbitrary<List<BigDecimal>> parts = all(paid.size(), k -> {
                        BigDecimal d = paid.get(k).amount();
                        if (!listed) {
                            return Arbitraries.just(half ? d.divide(BigDecimal.TWO) : d);
                        }
                        return Arbitraries.frequencyOf(
                                Tuple.of(1, zero()), Tuple.of(1, part(d)), Tuple.of(1, Arbitraries.just(d)));
                    });
                    LocalDate lastPaid = paid.getLast().date();
                    Arbitrary<Optional<CapitalDividendAccountModel.Event>> own =
                            lastPaid.isBefore(recipient.taxYearEnd())
                                    ? optional(
                                            1,
                                            1,
                                            Combinators.combine(
                                                            daysFrom(lastPaid.plusDays(1), recipient.taxYearEnd()),
                                                            amount(300_000).map(a -> a.max(new BigDecimal("1.00"))),
                                                            chance(2, 1))
                                                    .as((day, amount, separate) ->
                                                            CapitalDividendAccountModel.CapitalDividendPaid.builder()
                                                                    .date(day)
                                                                    .amount(amount)
                                                                    .separateDividend(separate)
                                                                    .build()))
                                    : Arbitraries.just(Optional.empty());
                    return at(Combinators.combine(parts, own)
                            .as((drawn, ownPaid) -> received(g, account, evs, paid, drawn, ownPaid, listed)));
                });
    }

    private static CorporateTaxGroup received(
            CorporateTaxGroup g,
            CapitalDividendAccountModel.Case account,
            List<CapitalDividendAccountModel.Event> events,
            List<CapitalDividendAccountModel.CapitalDividendPaid> paid,
            List<BigDecimal> drawn,
            Optional<CapitalDividendAccountModel.Event> ownPaid,
            boolean listed) {
        var recipient = g.members().get(0);
        var payer = g.members().get(1).toBuilder()
                .capitalDividendAccount(account.toBuilder().events(events).build())
                .build();
        var parts = new ArrayList<>(drawn);
        if (parts.stream().allMatch(p -> p.signum() == 0)) {
            parts.set(0, paid.getFirst().amount());
        }
        var own = new ArrayList<>(recipient.capitalDividendAccount().events());
        int at = 0;
        while (at < own.size() && !(own.get(at) instanceof CapitalDividendAccountModel.CapitalDividendPaid)) {
            at++;
        }
        BigDecimal total = BigDecimal.ZERO;
        int entries = 0;
        for (int k = 0; k < paid.size(); k++) {
            if (parts.get(k).signum() == 0) {
                continue;
            }
            own.add(
                    at + entries++,
                    CapitalDividendAccountModel.CapitalDividendReceived.builder()
                            .date(paid.get(k).date())
                            .amount(parts.get(k))
                            .build());
            total = total.add(parts.get(k));
        }
        ownPaid.ifPresent(own::add);
        var dividends = new ArrayList<>(recipient.dividendsReceived());
        dividends.add(CorporateTaxCase.DividendReceived.builder()
                .amount(total)
                .type(CorporateTaxCase.DividendType.CAPITAL)
                .build());
        var members = new ArrayList<>(g.members());
        members.set(
                0,
                recipient.toBuilder()
                        .dividendsReceived(dividends)
                        .capitalDividendAccount(recipient.capitalDividendAccount().toBuilder()
                                .events(own)
                                .build())
                        .build());
        members.set(1, payer);
        return g.toBuilder()
                .members(members)
                .capital(new CorporateTaxGroup.MemberCapitalDividends(1, 0, at, parts, listed))
                .build();
    }

    // The elections and the fit.

    /**
     * Each wind-up's elections but under s. 88(1)'s distribution, which names none: the funds distributed (s.
     * 84(2)(a)), to $300,000 a quarter of the time, else to $2 million; the capital dividend elected on (s. 83(2),
     * T2054 line 100) over what the law allows, the s. 84(2) dividend at most: its account immediately before it, to
     * the cent, two times in five, nil, a part or the whole; the part designated eligible (s. 89(14)) over the dividend
     * less the capital dividend: what the pool leaves two times in five, nil, a part or the whole. The dividend and the
     * accounts are the model's for the payout drawn (the class Javadoc).
     */
    private static Arbitrary<CorporateTaxGroup> elected(CorporateTaxGroup g) {
        Arbitrary<CorporateTaxGroup> elected = Arbitraries.just(g);
        for (int i = 0; i < g.members().size(); i++) {
            int member = i;
            var w = g.members().get(i).windUp();
            if (w == null || w.intoParent() || g.distributesItsProperty(i)) {
                continue;
            }
            elected = elected.flatMap(so -> at(electedOne(so, member)));
        }
        return elected;
    }

    /**
     * One in five groups gets one to three preceding years (each member's own first to third taxation year before,
     * TaxationYears, while each ends in 2026 or later) and valid
     * carry-back claims (lines 951 to 953, in full or net, and 901 to 903) for members with current-year losses,
     * clearing manual {@code priorYears} (which is refused beside {@code precedingYears}).
     */
    private static final BigDecimal SIXTY_PERCENT = new BigDecimal("0.60");

    /**
     * One draw in six carries a stress-case capital gains inclusion rate override (3/5 or 3/4 from January 1 of the
     * request's calendar year), exercising cross-year-end inclusion transitions, CDA non-taxable share, Schedule 4 B/C
     * adjustment factors, and s. 88(1.2) loss transfers under {@code lawChanges}.
     */
    private static Arbitrary<CorporateTaxGroup> withLawChanges(CorporateTaxGroup g) {
        java.time.Year year = java.time.Year.from(g.members().getFirst().taxYearEnd());
        Arbitrary<CorporateTaxCase.@Nullable InclusionChange> change = Arbitraries.frequencyOf(
                Tuple.of(5, Arbitraries.just(null)),
                Tuple.of(
                        1,
                        Arbitraries.of(SIXTY_PERCENT, new BigDecimal("0.75"))
                                .map(rate -> CorporateTaxCase.InclusionChange.builder()
                                        .from(year)
                                        .rate(rate)
                                        .build())));
        return change.map(c -> {
            if (c == null) {
                return g;
            }
            var members = g.members().stream()
                    .map(m -> {
                        var events = m.capitalDividendAccount().events().stream()
                                .map(e -> e instanceof CapitalDividendAccountModel.Disposition d
                                        ? d.toBuilder()
                                                .taxablePart(Amounts.times(d.gain(), c.rateOn(d.date())))
                                                .build()
                                        : e)
                                .toList();
                        return m.toBuilder()
                                .inclusionChange(c)
                                .capitalDividendAccount(m.capitalDividendAccount().toBuilder()
                                        .events(events)
                                        .build())
                                .build();
                    })
                    .toList();
            return g.toBuilder().members(members).inclusionChange(c).build();
        });
    }

    private static Arbitrary<CorporateTaxGroup> withPrecedingYears(CorporateTaxGroup g) {
        if (g.inclusionChange() != null) {
            return Arbitraries.just(g);
        }
        int lossYear = g.members().getFirst().taxYearEnd().getYear();
        int existingPrefix = 0;
        while (existingPrefix < g.members().size()
                && g.members().get(existingPrefix).payments().precedingYear()) {
            existingPrefix++;
        }
        // An entry is a calendar year's request: the first member's n-th taxation year before (each ending in an
        // offered year), and each member after it, while one does, its year ending in the same calendar year (the
        // second such where the first member's is its second in that year).
        var byMember = new ArrayList<List<LocalDate[]>>();
        for (int i = 0; i < existingPrefix; i++) {
            byMember.add(precedingSpans(g.members().get(i)));
        }
        var spansByOffset = new ArrayList<List<LocalDate[]>>();
        var first = byMember.isEmpty() ? List.<LocalDate[]>of() : byMember.getFirst();
        for (int n = 0; n < first.size(); n++) {
            int calendarYear = first.get(n)[1].getYear();
            int earlier = (int) first.subList(0, n).stream()
                    .filter(span -> span[1].getYear() == calendarYear)
                    .count();
            var spans = new ArrayList<LocalDate[]>();
            spans.add(first.get(n));
            for (int j = 1; j < byMember.size(); j++) {
                var inTheYear = byMember.get(j).stream()
                        .filter(span -> span[1].getYear() == calendarYear)
                        .toList();
                if (inTheYear.size() <= earlier) {
                    break;
                }
                spans.add(inTheYear.get(earlier));
            }
            spansByOffset.add(spans);
        }
        int maxBack = spansByOffset.size();
        if (maxBack <= 0 || existingPrefix == 0) {
            return Arbitraries.just(g);
        }
        boolean anyLoss = false;
        for (int i = 0; i < existingPrefix; i++) {
            if (ownCapitalLoss(g.member(i)).signum() > 0
                    || PrecedingYearsModel.nonCapitalLossLeft(g, i).signum() > 0) {
                anyLoss = true;
                break;
            }
        }
        return at(anyLoss ? chance(1, 2) : chance(1, 10)).flatMap(attach -> {
            if (!attach) {
                return Arbitraries.just(g);
            }
            var offsetsArb = at(all(maxBack, k -> at(Arbitraries.of(false, true))))
                    .map(flags -> {
                        var offsets = new ArrayList<Integer>();
                        for (int k = 0; k < maxBack; k++) {
                            if (flags.get(k)) {
                                offsets.add(k + 1);
                            }
                        }
                        if (offsets.isEmpty()) {
                            offsets.add(1);
                        }
                        return offsets;
                    });
            return at(offsetsArb).flatMap(offsets -> {
                var pyArbs = new ArrayList<Arbitrary<CorporateTaxGroup>>(offsets.size());
                for (int offset : offsets) {
                    pyArbs.add(at(precedingYearGroup(spansByOffset.get(offset - 1))));
                }
                return at(all(pyArbs.size(), pyArbs::get)).flatMap(preceding -> {
                    var cleared = new ArrayList<CorporateTaxCase>(g.members().size());
                    for (var m : g.members()) {
                        cleared.add(m.toBuilder()
                                .generalRateIncomePool(m.generalRateIncomePool().toBuilder()
                                        .priorYears(List.of())
                                        .build())
                                .build());
                    }
                    var withPy = g.toBuilder()
                            .members(cleared)
                            .precedingYears(preceding)
                            .build();
                    return at(withCapitalCarryBacks(withPy, lossYear))
                            .map(CorporateTaxRequests::fitted)
                            .flatMap(fittedGroup -> at(bumped(fittedGroup)));
                });
            });
        });
    }

    /**
     * A corporation's first to third taxation years before its year (TaxationYears), each its first and last day, while
     * each ends in 2026 or later (the years offered): the years a preceding-year entry may hold for it.
     */
    public static List<LocalDate[]> precedingSpans(CorporateTaxCase c) {
        var spans = new ArrayList<LocalDate[]>();
        for (int n = 1; n <= CorporateTaxLaw.CARRY_BACK_YEARS; n++) {
            LocalDate end = TaxationYears.end(c, n);
            if (end == null || end.getYear() < 2026) {
                break;
            }
            spans.add(new LocalDate[] {TaxationYears.including(c, end).start(), end});
        }
        return spans;
    }

    /**
     * A preceding-year group holding the given members' years, one each from the first ({@code spans}: each member's
     * first and last day), 1 to all of them.
     */
    public static Arbitrary<CorporateTaxGroup> precedingYearGroup(List<LocalDate[]> spans) {
        return at(between(1, spans.size()))
                .flatMap(count -> at(all(count, j -> at(precedingMember(Arbitraries.just(spans.get(j))))))
                        .flatMap(ms -> at(group(ms))
                                .map(CorporateTaxRequests::assignedWithinTheLimits)
                                .flatMap(g -> g.members().size() == 1
                                        ? Arbitraries.just(g)
                                        : at(chance(1, 2)).flatMap(pay -> pay ? at(paying(g)) : Arbitraries.just(g)))
                                .flatMap(g -> at(scheduled(g)))));
    }

    private static Arbitrary<CorporateTaxCase> precedingMember(Arbitrary<LocalDate[]> dates) {
        return at(dates)
                .flatMap(d -> at(statements(d[0], d[1]))
                        .flatMap(s -> at(Combinators.combine(at(chance(2, 3)), at(dollars(80_000)))
                                .as((boost, extra) -> boost && s.schedule6() == null
                                        ? s.toBuilder()
                                                .capitalGains(s.capitalGains().max(extra))
                                                .build()
                                        : s)))
                        .flatMap(s -> at(year(d[0], d[1], s))))
                .flatMap(c -> at(accounts(c)))
                .map(c -> c.toBuilder().asAssessed(null).build())
                .flatMap(c -> at(withClaims(c)))
                .flatMap(c -> at(payments(c.taxYearStart()))
                        .map(p -> c.toBuilder().payments(p).windUp(null).build()))
                .map(CorporateTaxRequests::withYearEndsWhereNeeded);
    }

    /**
     * Draw valid carry-back claims (lines 951 to 953, in full or net, and 901 to 903) within each member's own
     * current-year loss and only to preceding years that member filed in; none for Part IV (lines 911 to 913).
     */
    public static Arbitrary<CorporateTaxGroup> withCapitalCarryBacks(CorporateTaxGroup g, int lossYear) {
        var matched = PrecedingYearsModel.matched(g);
        return at(all(g.members().size(), i -> at(carryBackForMember(g, matched, i))))
                .map(ms -> g.toBuilder().members(ms).build());
    }

    private static Arbitrary<CorporateTaxCase> carryBackForMember(
            CorporateTaxGroup g, PrecedingYearsModel.Matched matched, int i) {
        var memberCase = g.members().get(i);
        BigDecimal capLoss =
                ownCapitalLoss(g.toBuilder().precedingYears(List.of()).build().member(i));
        var filedOffsets = new ArrayList<Integer>();
        for (int offset = 1; offset <= 3; offset++) {
            if (matched.held(i, offset - 1) != null) {
                filedOffsets.add(offset);
            }
        }
        List<BigDecimal> none = List.of(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        BigDecimal nonCapitalLoss = PrecedingYearsModel.nonCapitalLossLeft(g, i);
        return at(Combinators.combine(
                        at(capitalCarryBack(memberCase, capLoss, filedOffsets)),
                        at(all(filedOffsets.size(), _ -> at(between(0, 100)))),
                        at(all(filedOffsets.size(), _ -> at(between(0, 100)))))
                .as((c, shares, partIVShares) -> {
                    var lines = new ArrayList<>(none);
                    var partIVLines = new ArrayList<>(none);
                    BigDecimal remaining = nonCapitalLoss.setScale(0, RoundingMode.DOWN);
                    for (int k = 0; k < filedOffsets.size() && remaining.signum() > 0; k++) {
                        BigDecimal take = remaining
                                .multiply(BigDecimal.valueOf(shares.get(k), 2))
                                .setScale(0, RoundingMode.DOWN);
                        lines.set(filedOffsets.get(k) - 1, take);
                        remaining = remaining.subtract(take);
                    }
                    for (int k = 0; k < filedOffsets.size() && remaining.signum() > 0; k++) {
                        BigDecimal take = remaining
                                .multiply(BigDecimal.valueOf(partIVShares.get(k), 2))
                                .setScale(0, RoundingMode.DOWN);
                        partIVLines.set(filedOffsets.get(k) - 1, take);
                        remaining = remaining.subtract(take);
                    }
                    return c.toBuilder()
                            .losses(c.losses().toBuilder()
                                    .nonCapitalCarryBack(filedOffsets.isEmpty() ? none : lines)
                                    .nonCapitalCarryBackForPartIV(filedOffsets.isEmpty() ? none : partIVLines)
                                    .build())
                            .build();
                }));
    }

    /**
     * Lines 951 to 953 (in full or net), within the member's own current-year capital loss and only to the preceding
     * years it filed in.
     */
    private static Arbitrary<CorporateTaxCase> capitalCarryBack(
            CorporateTaxCase memberCase, BigDecimal capLoss, List<Integer> filedOffsets) {
        if (capLoss.signum() <= 0 || filedOffsets.isEmpty()) {
            return Arbitraries.just(memberCase.toBuilder()
                    .losses(memberCase.losses().toBuilder()
                            .capitalCarryBack(List.of(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO))
                            .netCapitalCarryBack(List.of(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO))
                            .build())
                    .build());
        }
        return at(Combinators.combine(
                        at(Arbitraries.of(false, true)), at(all(filedOffsets.size(), _ -> at(between(0, 100)))))
                .as((useNet, shares) -> {
                    var full = new ArrayList<>(List.of(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
                    var net = new ArrayList<>(List.of(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
                    BigDecimal remaining = capLoss.setScale(0, RoundingMode.DOWN);
                    for (int k = 0; k < filedOffsets.size() && remaining.signum() > 0; k++) {
                        int pct = shares.get(k);
                        BigDecimal take =
                                remaining.multiply(BigDecimal.valueOf(pct, 2)).setScale(0, RoundingMode.DOWN);
                        if (take.signum() > 0) {
                            int idx = filedOffsets.get(k) - 1;
                            if (useNet) {
                                net.set(
                                        idx,
                                        take.multiply(new BigDecimal("0.5")).setScale(2, RoundingMode.HALF_UP));
                            } else {
                                full.set(idx, take);
                            }
                            remaining = remaining.subtract(take);
                        }
                    }
                    return memberCase.toBuilder()
                            .losses(memberCase.losses().toBuilder()
                                    .capitalCarryBack(full)
                                    .netCapitalCarryBack(net)
                                    .build())
                            .build();
                }));
    }

    private static BigDecimal ownCapitalLoss(CorporateTaxCase c) {
        return c.windUp() == null
                // After s. 55(2)(c)'s gain, "for the year in which the dividend was received".
                ? Schedule6.of(SafeIncomeModel.applied(c)).totalCapitalLosses()
                : CorporateTaxModel.file(c).schedule4().capitalCurrentYear();
    }

    private static Arbitrary<CorporateTaxGroup> electedOne(CorporateTaxGroup g, int i) {
        var c = g.members().get(i);
        var w = c.windUp();
        var filed = g.precedingYears().isEmpty()
                ? g.member(i)
                : g.fileWithPrecedingYears().adjustedLossYear().member(i);
        // With no parent, the shares in kind are among the funds distributed: the payout drawn their value and more.
        BigDecimal inKind = w.parent().isEmpty() ? w.inKindValue() : BigDecimal.ZERO;
        return Arbitraries.frequencyOf(Tuple.of(1, amount(300_000)), Tuple.of(3, amount(2_000_000)))
                .map(inKind::add)
                .flatMap(payout -> {
                    // A request's amounts are whole cents: the limits drawn at or within the deemed dividend's cent.
                    BigDecimal deemed =
                            WindUpModel.dividends(filed, payout).deemed().setScale(2, RoundingMode.FLOOR);
                    var accounts = WindUpModel.accounts(filed);
                    BigDecimal account = Amounts.nil(accounts.capitalDividendAccount())
                            .setScale(2, RoundingMode.FLOOR)
                            .min(deemed);
                    return at(Arbitraries.frequencyOf(
                                    Tuple.of(2, Arbitraries.just(account)),
                                    Tuple.of(1, zero()),
                                    Tuple.of(1, part(deemed)),
                                    Tuple.of(1, Arbitraries.just(deemed)))
                            .flatMap(capital -> {
                                BigDecimal taxable = deemed.subtract(capital);
                                BigDecimal pool = accounts.grip()
                                        .setScale(2, RoundingMode.FLOOR)
                                        .min(taxable);
                                return at(Arbitraries.frequencyOf(
                                                Tuple.of(2, Arbitraries.just(pool)),
                                                Tuple.of(1, zero()),
                                                Tuple.of(1, part(taxable)),
                                                Tuple.of(1, Arbitraries.just(taxable)))
                                        .map(designated -> with(
                                                g,
                                                i,
                                                c.toBuilder()
                                                        .windUp(w.toBuilder()
                                                                .fundsDistributed(payout)
                                                                .capitalDividendLimit(capital)
                                                                .eligibleDividendDesignated(designated)
                                                                .build())
                                                        .build())));
                            }));
                });
    }

    /**
     * Each wind-up's cash set so the model's year leaves nothing undistributed, the drawn payout all it has: a valid
     * request, since only the year's tax gives what it has. Every member's elections first: a member's tax reads
     * another's (a dividend's Part IV), never its cash, so the fit is exact to the cent; but a parent's cash is a
     * subsidiary's payout winding up with it, so the later members first.
     */
    public static CorporateTaxGroup fitted(CorporateTaxGroup g) {
        for (int i = g.members().size() - 1; i >= 0; i--) {
            var named = g.members().get(i);
            var f = named.windUp();
            if (f == null || f.intoParent() || g.distributesItsProperty(i)) {
                continue;
            }
            var adjusted = g.precedingYears().isEmpty()
                    ? g
                    : g.fileWithPrecedingYears().adjustedLossYear();
            BigDecimal undistributed = CorporateTaxModel.undistributed(adjusted.member(i));
            g = with(
                    g,
                    i,
                    named.toBuilder()
                            .windUp(f.toBuilder()
                                    .cash(f.cash().subtract(undistributed).setScale(2, RoundingMode.HALF_UP))
                                    .build())
                            .build());
        }
        return g;
    }

    /**
     * Each member's schedule: s. 157(1)'s monthly, or, for a small-CCPC as the model's year finds it, (1.1)'s quarterly
     * half the time ("may"). Where the province's Act requires the same instalment option as the federal Act when both
     * require instalments (Ontario Taxation Act, 2007 s. 116(4)), aligns the provincial option (and its estimate or
     * second base) to the federal one. Neither moves any tax, so both are settled last.
     */
    private static Arbitrary<CorporateTaxGroup> scheduled(CorporateTaxGroup g) {
        var filed = g.fileWithPrecedingYears();
        var payments = filed.adjustedLossYear().payments(filed.returns());
        return all(
                        g.members().size(),
                        i -> Boolean.TRUE.equals(payments.get(i).qualifiesForQuarterly())
                                ? Arbitraries.of(PaymentsModel.Frequency.MONTHLY, PaymentsModel.Frequency.QUARTERLY)
                                : Arbitraries.just(PaymentsModel.Frequency.MONTHLY))
                .map(frequencies -> {
                    var members = new ArrayList<CorporateTaxCase>();
                    for (int i = 0; i < frequencies.size(); i++) {
                        var c = g.members().get(i);
                        var freq = frequencies.get(i);
                        var p = c.payments();
                        var pb = p.toBuilder().frequency(freq);
                        var lines = payments.get(i);
                        boolean bothRequired = !PaymentsModel.dates(c.taxYearStart(), c.taxYearEnd(), freq)
                                        .isEmpty()
                                && !lines.federalLeave()
                                && !lines.provincialLeave();
                        if (bothRequired
                                && ProvincialCorporateTaxModel.of(c.province()).requiresFederalInstalmentOption()) {
                            BigDecimal fedSecond = p.secondInstalmentBase();
                            BigDecimal provSecond = p.provincialSecondInstalmentBase();
                            if (p.provincialOption() != p.option()) {
                                pb.provincialOption(p.option());
                                if (p.option() == PaymentsModel.Option.ESTIMATED_TAX) {
                                    if (p.provincialEstimatedTax() == null) {
                                        pb.provincialEstimatedTax(
                                                p.estimatedTax() != null ? p.estimatedTax() : BigDecimal.ZERO);
                                    }
                                } else {
                                    pb.provincialEstimatedTax(null);
                                    if (p.option() == PaymentsModel.Option.SECOND_AND_FIRST_INSTALMENT_BASES
                                            && provSecond == null) {
                                        provSecond = fedSecond != null ? fedSecond : BigDecimal.ZERO;
                                        pb.provincialSecondInstalmentBase(provSecond);
                                    }
                                }
                            }
                            if (p.actualInstalments() != null) {
                                if (fedSecond != null && provSecond == null) {
                                    pb.provincialSecondInstalmentBase(BigDecimal.ZERO);
                                } else if (fedSecond == null && provSecond != null) {
                                    pb.secondInstalmentBase(BigDecimal.ZERO);
                                }
                            }
                        }
                        members.add(c.toBuilder().payments(pb.build()).build());
                    }
                    return g.toBuilder().members(members).build();
                });
    }

    /**
     * Where Part B's draws join (the corporate tax design's B8, in the history), and the elections the request doesn't
     * take yet: Schedule 23's agreement (A17), the bump's designation, s. 88(1.1)(f), s. 184(3) on a wind-up. Each
     * lands with its section, as a stage of {@link #groups}.
     */
    @SuppressWarnings("unused")
    private static Arbitrary<CorporateTaxGroup> partB(CorporateTaxGroup g) {
        return Arbitraries.just(g);
    }

    private static CorporateTaxGroup with(CorporateTaxGroup g, int i, CorporateTaxCase c) {
        var members = new ArrayList<>(g.members());
        members.set(i, c);
        return g.toBuilder().members(members).build();
    }

    // The draws.

    /** Dollars and cents from nil to {@code most}. */
    private static Arbitrary<BigDecimal> amount(long most) {
        return centsUpTo(BigDecimal.valueOf(most));
    }

    /**
     * Whole dollars from nil to {@code most}: a figure on a line written in dollars (a filed return's, a claim or an
     * election), drawn as its filer types it; what happened (paid, received, booked) is drawn at the cent.
     */
    private static Arbitrary<BigDecimal> dollars(long most) {
        return amount(most).map(Amounts::dollarsOf);
    }

    /** A payment, a cent to {@code most}: one of nil pays nothing, so isn't one (the request refuses it). */
    private static Arbitrary<BigDecimal> payment(long most) {
        return longsBetween(1, most * 100).map(c -> BigDecimal.valueOf(c, 2));
    }

    /** A loss a quarter of the time, to {@code mostLoss}; else an income to {@code mostIncome}. */
    private static Arbitrary<BigDecimal> signed(long mostLoss, long mostIncome) {
        return Arbitraries.frequencyOf(
                Tuple.of(1, amount(mostLoss).map(BigDecimal::negate)), Tuple.of(3, amount(mostIncome)));
    }

    /** A whole percent of {@code of}, at the cent, down. */
    private static Arbitrary<BigDecimal> part(BigDecimal of) {
        return between(0, 100).map(p -> of.multiply(BigDecimal.valueOf(p, 2)).setScale(2, RoundingMode.DOWN));
    }

    private static Arbitrary<BigDecimal> zero() {
        return Arbitraries.just(BigDecimal.ZERO);
    }

    private static BigDecimal dollarsUp(BigDecimal amount) {
        return amount.setScale(0, RoundingMode.UP);
    }

    /** A day of the case's year. */
    private static Arbitrary<LocalDate> day(CorporateTaxCase c) {
        return daysFrom(c.taxYearStart(), c.taxYearEnd());
    }

    /** A day from {@code first} to {@code last}. */
    private static Arbitrary<LocalDate> daysFrom(LocalDate first, LocalDate last) {
        return longsBetween(0, ChronoUnit.DAYS.between(first, last)).map(first::plusDays);
    }
}
