package com.jagsits.financial.corporate.tax.specification;

import static com.jagsits.financial.common.specification.Generators.between;

import com.jagsits.financial.common.specification.BoundaryRegions;
import com.jagsits.financial.common.specification.CollectsDifferences;
import com.jagsits.financial.common.specification.Differences;
import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.corporate.Amounts;
import com.jagsits.financial.common.specification.corporate.BusinessLimitAssignments;
import com.jagsits.financial.common.specification.corporate.CapitalDividendAccountModel;
import com.jagsits.financial.common.specification.corporate.CorporateTaxCase;
import com.jagsits.financial.common.specification.corporate.CorporateTaxEngine;
import com.jagsits.financial.common.specification.corporate.CorporateTaxGroup;
import com.jagsits.financial.common.specification.corporate.CorporateTaxLaw;
import com.jagsits.financial.common.specification.corporate.CorporateTaxModel;
import com.jagsits.financial.common.specification.corporate.CorporateTaxRequests;
import com.jagsits.financial.common.specification.corporate.GripModel;
import com.jagsits.financial.common.specification.corporate.NetCapitalLosses;
import com.jagsits.financial.common.specification.corporate.PaymentsModel;
import com.jagsits.financial.common.specification.corporate.PrecedingYearsModel;
import com.jagsits.financial.common.specification.corporate.SafeIncomeModel;
import com.jagsits.financial.common.specification.corporate.Schedule6;
import com.jagsits.financial.common.specification.corporate.T2;
import com.jagsits.financial.common.specification.corporate.Vintages;
import com.jagsits.financial.common.specification.corporate.WindUpModel;
import com.jagsits.financial.common.specification.property.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The corporate tax calculator against its model (docs/testing.md, A calculator, complete): each drawn request ({@link
 * CorporateTaxRequests}) through the engine's entry point ({@link CorporateTaxEngine}) and the model, the whole
 * response, every member's every figure by {@code <member>:<form>.<line>} (the return's lines, Part III, the payments,
 * next year's opening and its years, the wind-up and its holders, the warnings), a figure on one side only a
 * difference. Each figure is compared exactly ({@link CorporateTaxModel#agrees}), no tolerance. Its survey ({@code
 * -Dspecification.survey=N}) runs with it; {@code -Dspecification.show=<regex>} prints, beside it, the shortest group
 * among the survey's own whose difference matches, every figure on both sides.
 */
class CorporateTaxComparisonTest implements WithAssertions {

    private static final Set<Year> OFFERED = CorporateTaxEngine.years();

    private static final String ABSENT = "absent";

    /** Schedule 500's 1B, the basic rate, which the response doesn't carry: the model's is left out. */
    private static final Set<String> RATES_NOT_IN_THE_RESPONSE = Set.of("SCHEDULE_500.1B");

    private static final BigDecimal AAII_THRESHOLD = CorporateTaxLaw.PASSIVE_THRESHOLD;
    private static final BigDecimal TAXABLE_CAPITAL_THRESHOLD = CorporateTaxLaw.CAPITAL_THRESHOLD;

    /**
     * The statutory regions the draws must reach (docs/testing.md, Reference models: the comparison): short taxation
     * years (s. 125(5)(b)), second taxation year ending in a calendar year (s. 125(5)(a), 249(1.1)), associated groups
     * (s. 256, Schedule 23), AAII and taxable-capital business limit grinds (s. 125(5.1)), personal services business
     * (s. 125(7)), connected and portfolio Part IV dividends (s. 186(1)(a), (b), (4)), trust-designated dividends (s.
     * 104(19)), safe income
     * (s. 55(2)), capital dividends (s. 83(2), 184), eligible dividends (s. 89(14), 185.1), loss carry-backs (s. 111(1)),
     * corporate wind-ups (s. 84(2), 88(2)), s. 88(1) subsidiary windings-up, unpaid remuneration (s. 78(4)), foreign
     * non-business tax (s. 20(12), 126(1)), and charitable donations (s. 110.1, 38(a.1)).
     */
    private static final BoundaryRegions REGIONS = BoundaryRegions.of(
            "short year",
            "second year in calendar year",
            "associated group",
            "aaii grind",
            "taxable capital grind",
            "personal services business",
            "connected dividend",
            "portfolio dividend",
            "trust designated dividend",
            "safe income",
            "capital dividend",
            "eligible dividend",
            "loss carry-back",
            "wind-up",
            "subsidiary wind-up",
            "unpaid remuneration",
            "foreign tax",
            "donations",
            "law changes",
            "instalment charges",
            "s. 161(7) carry-back");

    @SuppressWarnings("unused")
    @AfterAll
    static void allBoundaryRegionsHit() {
        System.out.println("CorporateTaxComparisonTest boundary regions: " + REGIONS.snapshot());
        REGIONS.assertAllHitWhenCasesAtLeast(1_000);
    }

    private static Set<String> regions(CorporateTaxGroup g) {
        var hit = new LinkedHashSet<String>();
        if (g.members().size() > 1 || g.outside() != null) {
            hit.add("associated group");
        }
        if (g.distribution() != null || g.windUpWith() != null || g.woundUp() != null) {
            hit.add("subsidiary wind-up");
        }
        if (!g.precedingYears().isEmpty()) {
            hit.add("loss carry-back");
        }
        if (g.inclusionChange() != null) {
            hit.add("law changes");
        }
        for (int i = 0; i < g.members().size(); i++) {
            var c = g.member(i);
            if (ChronoUnit.DAYS.between(c.taxYearStart(), c.taxYearEnd()) + 1 < 365) {
                hit.add("short year");
            }
            if (c.secondYearInTheCalendarYear()) {
                hit.add("second year in calendar year");
            }
            var assoc = c.association();
            BigDecimal aaii = c.adjustedAggregateInvestmentIncomeOfTheCalendarYearBefore()
                    .add(assoc.associatesAdjustedAggregateInvestmentIncome());
            if (aaii.compareTo(AAII_THRESHOLD) > 0) {
                hit.add("aaii grind");
            }
            BigDecimal capital = c.taxableCapitalOfTheCalendarYearBefore().add(assoc.associatesTaxableCapital());
            if (capital.compareTo(TAXABLE_CAPITAL_THRESHOLD) > 0) {
                hit.add("taxable capital grind");
            }
            if (c.personalServices().personalServicesBusiness()) {
                hit.add("personal services business");
            }
            if (c.openingSafeIncome() != null) {
                hit.add("safe income");
            }
            for (var d : c.dividendsReceived()) {
                if (d.taxable()) {
                    hit.add(d.connected() ? "connected dividend" : "portfolio dividend");
                }
                if (d.designated()) {
                    hit.add("trust designated dividend");
                }
                if (d.safeIncome() != null) {
                    hit.add("safe income");
                }
            }
            if (c.capitalDividendAccount().events().stream()
                    .anyMatch(e -> e instanceof CapitalDividendAccountModel.CapitalDividendPaid)) {
                hit.add("capital dividend");
            }
            if (c.investmentIncome().eligibleDividendsPaid().signum() > 0) {
                hit.add("eligible dividend");
            }
            var losses = c.losses();
            if (losses.nonCapitalCarryBack().stream().anyMatch(a -> a.signum() > 0)
                    || losses.nonCapitalCarryBackForPartIV().stream().anyMatch(a -> a.signum() > 0)
                    || losses.capitalCarryBack().stream().anyMatch(a -> a.signum() > 0)
                    || losses.netCapitalCarryBack().stream().anyMatch(a -> a.signum() > 0)
                    || losses.nonCapitalLossesCarriedBack().signum() > 0
                    || losses.capitalLossesCarriedBack().signum() > 0) {
                hit.add("loss carry-back");
            }
            if (c.windUp() != null) {
                hit.add("wind-up");
            }
            if (!c.statements().unpaidRemuneration().isEmpty()) {
                hit.add("unpaid remuneration");
            }
            if (c.statements().foreignNonBusinessTaxPaid().signum() > 0) {
                hit.add("foreign tax");
            }
            if (c.statements().donations().signum() > 0
                    || c.statements().giftedSecuritiesCapitalGains().signum() > 0) {
                hit.add("donations");
            }
            if (c.payments().actualInstalments() != null) {
                hit.add("instalment charges");
                if (losses.nonCapitalLossesCarriedBack().signum() > 0
                        || losses.capitalLossesCarriedBack().signum() > 0) {
                    hit.add("s. 161(7) carry-back");
                }
            }
        }
        return hit;
    }

    @SuppressWarnings("unused")
    @BeforeAll
    static void survey() {
        String cases = System.getProperty("specification.survey");
        if (cases == null) {
            return;
        }
        var tally = new TreeMap<String, Integer>();
        var example = new TreeMap<String, String>();
        var largest = new TreeMap<String, BigDecimal>();
        String show = System.getProperty("specification.show");
        var shown = new java.util.concurrent.atomic.AtomicReference<CorporateTaxGroup>();
        long started = System.nanoTime();
        CorporateTaxRequests.groups()
                .sampleStream()
                .filter(CorporateTaxComparisonTest::offered)
                .limit(Long.parseLong(cases))
                .forEach(g -> {
                    var found = differences(g);
                    for (String d : found) {
                        String field = d.substring(d.indexOf(':') + 1, d.indexOf(": "));
                        tally.merge(field, 1, Integer::sum);
                        CorporateTaxModel.largestGap(largest, field, d);
                        example.merge(field, d + " IN " + g, (a, b) -> a.length() <= b.length() ? a : b);
                    }
                    if (show != null
                            && found.stream().anyMatch(d -> d.matches(show))
                            && (shown.get() == null
                                    || g.toString().length()
                                            < shown.get().toString().length())) {
                        shown.set(g);
                    }
                });
        var g = shown.get();
        if (g != null) {
            System.out.println("SHOW " + g);
            var filed = g.fileWithPrecedingYears();
            var returns = filed.returns();
            var payments = filed.adjustedLossYear().payments(returns);
            var engine = CorporateTaxEngine.compare(g);
            for (int i = 0; i < returns.size(); i++) {
                var model = model(filed.adjustedLossYear().member(i), returns.get(i), payments.get(i));
                model.putAll(filed.adjustedLossYear().safeIncomeFigures(i, returns.get(i)));
                precedingLines(filed.precedingYears(), i, model);
                var keys = new TreeSet<>(model.keySet());
                keys.addAll(engine.get(i).keySet());
                for (String k : keys) {
                    System.out.println("SHOW " + i + ":" + k + " model " + model.get(k) + " engine "
                            + engine.get(i).get(k));
                }
            }
        }
        System.out.println("SURVEY compared " + cases + " in " + (System.nanoTime() - started) / 1_000_000 + " ms");
        tally.forEach((field, count) -> System.out.println(
                "SURVEY " + field + ": " + count + ", largest " + largest.get(field) + "  e.g. " + example.get(field)));
    }

    /** A differing group is written as drawn; SurveyCaseShrinkTest shrinks it. */
    @Property(edgeCases = false)
    @CollectsDifferences
    void agreesWithTheModel(@ForAll("groups") CorporateTaxGroup g) {
        Assume.that(offered(g));
        regions(g).forEach(REGIONS::hit);
        assertThat(g.refusals()).as("the draw has no preceding-year refusals").isEmpty();
        var adjusted =
                g.precedingYears().isEmpty() ? g : g.fileWithPrecedingYears().adjustedLossYear();
        for (int i = 0; i < adjusted.members().size(); i++) {
            assertThat(CorporateTaxModel.refusals(adjusted.member(i)))
                    .as("the draw is valid")
                    .isEmpty();
        }
        Differences.of(differences(g));
    }

    /**
     * A valid request with one rule broken, each side refusing the same fields ({@link CorporateTaxModel#refusals}),
     * the wind-up's payout with the amount it leaves undistributed, exactly; a draw the law
     * answers after all (a payout a dollar off whose refund's line turns its dollar with it) is answered by both.
     */
    @Property(tries = Tries.NORMAL, edgeCases = false)
    @CollectsDifferences
    void refusesAsTheModel(@ForAll("refusing") CorporateTaxGroup g) {
        Assume.that(offered(g));
        var precedingRefusals = PrecedingYearsModel.refusalsByMember(g).getOrDefault(0, List.of());
        var model = new ArrayList<String>();
        if (precedingRefusals.contains(PrecedingYearsModel.FUTURE_TAX_CONSEQUENCES)) {
            model.add("corporations[0]." + PrecedingYearsModel.FUTURE_TAX_CONSEQUENCES);
        } else {
            var filed = g.precedingYears().isEmpty() ? null : g.fileWithPrecedingYears();
            var adjusted = filed == null ? g : filed.adjustedLossYear();
            // The calculator's order: a request refused as given isn't worked, so none of the refusals the year
            // worked makes (the carry-backs' among them) appears beside it; then those reading the wind-up's parent,
            // together, before the year; else the year's all together.
            var member = adjusted.member(0);
            var asGiven = new ArrayList<String>();
            CorporateTaxModel.refusedAsGiven(member).forEach(r -> asGiven.add(forMember(0, r)));
            g.designatedRefusals(0).forEach(r -> asGiven.add(forMember(0, r)));
            asGiven.addAll(g.assignmentRefusals());
            var before = CorporateTaxModel.refusedBeforeTheYear(member).stream()
                    .map(r -> forMember(0, r))
                    .toList();
            if (!asGiven.isEmpty()) {
                model.addAll(asGiven);
            } else if (!before.isEmpty()) {
                model.addAll(before);
            } else {
                var onTheYear = model;
                CorporateTaxModel.refusedOnTheYear(member).forEach(r -> onTheYear.add(forMember(0, r)));
                var returns = filed == null ? adjusted.file() : filed.returns();
                var payments = adjusted.payments(returns);
                for (int i = 0; i < adjusted.members().size(); i++) {
                    int m = i;
                    adjusted.instalmentOptionRefusals(i, payments).forEach(r -> onTheYear.add(forMember(m, r)));
                }
                // A row's own safe income where its payer's account gives it, beside the year's: the calculator reads
                // it as none (the account's part) and refuses it with them.
                g.safeIncomeRefusals(0).forEach(r -> onTheYear.add(forMember(0, r)));
                precedingRefusals.forEach(r -> onTheYear.add(forMember(0, r)));
            }
        }
        String refused = CorporateTaxEngine.compare(g).getFirst().get(CorporateTaxEngine.REFUSED);
        if (model.isEmpty() || refused == null) {
            Differences.of(
                    model.isEmpty() == (refused == null)
                            ? List.of()
                            : List.of(CorporateTaxEngine.REFUSED + ": model "
                                    + (model.isEmpty() ? "answers" : String.join("; ", model)) + ", engine "
                                    + (refused == null ? "answers" : refused)));
            return;
        }
        // A field refused for two reasons is one refusal.
        var theirs =
                new ArrayList<>(Arrays.stream(refused.split("; ")).distinct().toList());
        String eligibleDesignated = forMember(0, CorporateTaxModel.ELIGIBLE_DESIGNATED);
        String fundsDistributed = forMember(0, CorporateTaxModel.FUNDS_DISTRIBUTED) + " ";
        if (model.contains(eligibleDesignated)) {
            // Past the taxable dividend the designation leaves the year no lawful working: what it has then is no
            // figure of the law's, so the payout's refusal isn't compared beside it.
            model = new ArrayList<>(
                    model.stream().filter(m -> !m.startsWith(fundsDistributed)).toList());
            theirs.removeIf(e -> e.startsWith(fundsDistributed));
        }
        var sortedModel = model.stream().distinct().sorted().toList();
        if (theirs.size() != sortedModel.size()) {
            Differences.of(List.of(CorporateTaxEngine.REFUSED + ": model " + String.join("; ", sortedModel)
                    + ", engine " + String.join("; ", theirs)));
            return;
        }
        var differences = new ArrayList<String>();
        for (int k = 0; k < sortedModel.size(); k++) {
            String[] m = sortedModel.get(k).split(" ", -1);
            String[] e = theirs.get(k).split(" ", -1);
            if (!e[0].equals(m[0]) || e.length != m.length || (m.length > 1 && !CorporateTaxModel.agrees(m[1], e[1]))) {
                differences.add(
                        CorporateTaxEngine.REFUSED + ": model " + sortedModel.get(k) + ", engine " + theirs.get(k));
            }
        }
        Differences.of(differences);
    }

    @Provide
    static Arbitrary<CorporateTaxGroup> groups() {
        return CorporateTaxRequests.groups();
    }

    /**
     * A valid group's first member with one rule broken, as the member allows: its s. 20(12) claim a dollar or more
     * past the tax paid or with no foreign income; paying by an estimate (federal or the province's) it doesn't give;
     * its wind-up's payout a cent to $5 off what it has, its capital dividend elected a cent to $5 past the deemed
     * dividend, its designation a cent to $5 past the taxable dividend, or an election named on a distribution under
     * s. 88(1); its shares' facts one way wrong ({@link #brokenShares}); paying by the second and first instalment bases (federal or the
     * province's) with no second base; a connected payer given by its figures paying a dollar or more less than was
     * received from it; a designation s. 89(1) (c) describes with an election under s. 185.1(2) (line 180, and its
     * claims by dividend where the member has them); a capital dividend designated by a trust; the member dividend,
     * given by day, designated by a trust; Part IV refunded in the series at the Part IV on a dividend to the cent
     * either side and past it, or on one with no safe income; a row from a member keeping its safe income account
     * giving its own; carried back past its own loss and a subsidiary's deemed of the year by a dollar to $1,000.
     */
    @Provide
    static Arbitrary<CorporateTaxGroup> refusing() {
        return CorporateTaxRequests.groups().flatMap(g -> {
            var c = g.members().getFirst();
            var w = c.windUp();
            var ways = new ArrayList<Integer>(List.of(0, 4, 5, 6, 7, 17, 32, 33, 34, 36));
            ways.add(g.associated() ? 26 : 27);
            if (!c.investmentIncome().connectedPayers().isEmpty()) {
                ways.add(8);
            }
            if (g.capital() == null) {
                ways.add(28);
                // Its row changes the year's tax: not where a winding-up's payout was fitted to it.
                if (w == null) {
                    ways.add(30);
                }
            }
            if (g.rowsFromMembers(0).stream().anyMatch(n -> g.fromAMemberKeepingItsAccount(0, n))) {
                ways.add(31);
            }
            var paid = g.dividend();
            if (paid != null && paid.recipient() == 0 && paid.parts() != null) {
                ways.add(29);
            }
            if (!g.precedingYears().isEmpty()) {
                ways.add(18);
                ways.add(20);
                ways.add(23);
                ways.add(24);
                if (g.precedingYears().size() < 3) {
                    ways.add(19);
                    ways.add(25);
                }
                if (!CorporateTaxRequests.filedOffsets(PrecedingYearsModel.matched(g), 0)
                                .isEmpty()
                        && CorporateTaxRequests.deemedOfTheYear(c).signum() > 0) {
                    ways.add(35);
                }
            }
            if (w != null) {
                ways.add(w.intoParent() ? 3 : 1);
                ways.add(w.intoParent() ? 3 : 2);
                ways.add(w.intoParent() ? 22 : 21);
                if (w.parent().isEmpty()) {
                    ways.add(10);
                }
                if (!w.shareClasses().isEmpty()) {
                    ways.addAll(List.of(9, 11, 12, 13, 14, 15, 16));
                }
            }
            Arbitrary<BigDecimal> off = Arbitraries.frequencyOf(
                    Tuple.of(1, between(1, 99).map(cents -> BigDecimal.valueOf(cents, 2))),
                    Tuple.of(1, between(1, 5).map(BigDecimal::valueOf)));
            return Combinators.combine(Arbitraries.of(ways), off, Arbitraries.of(false, true), between(1, 1_000))
                    .as((way, by, more, dollars) -> with(g, broken(g, c, way, by, more, dollars)));
        });
    }

    private static CorporateTaxCase broken(
            CorporateTaxGroup g, CorporateTaxCase c, int way, BigDecimal off, boolean more, int dollars) {
        var w = c.windUp();
        if (way == 35) {
            // Carried back past its own loss and all of a subsidiary's deemed of the year, by a dollar to $1,000.
            var filed = CorporateTaxRequests.filedOffsets(PrecedingYearsModel.matched(g), 0);
            return CorporateTaxRequests.pastTheOwnLoss(
                            g,
                            0,
                            filed.get(dollars % filed.size()),
                            CorporateTaxRequests.deemedOfTheYear(c).add(BigDecimal.valueOf(dollars)))
                    .members()
                    .getFirst();
        }
        if (way >= 9 && way <= 16) {
            return c.toBuilder()
                    .windUp(brokenShares(Objects.requireNonNull(w), c.taxYearEnd(), way, dollars))
                    .build();
        }
        return switch (way) {
            case 1 -> {
                var f = Objects.requireNonNull(w);
                BigDecimal payout = Objects.requireNonNull(f.fundsDistributed());
                BigDecimal tried = more || payout.compareTo(off) < 0 ? payout.add(off) : payout.subtract(off);
                yield c.toBuilder()
                        .windUp(f.toBuilder().fundsDistributed(tried).build())
                        .build();
            }
            case 2 -> {
                var f = Objects.requireNonNull(w);
                var dividends = WindUpModel.dividends(g.member(0), Objects.requireNonNull(f.fundsDistributed()));
                yield c.toBuilder()
                        .windUp(f.toBuilder()
                                .eligibleDividendDesignated(dividends
                                        .deemed()
                                        .subtract(dividends.capital())
                                        .add(off))
                                .build())
                        .build();
            }
            case 3 ->
                c.toBuilder()
                        .windUp(Objects.requireNonNull(w).toBuilder()
                                .fundsDistributed(BigDecimal.valueOf(dollars * 500L))
                                .build())
                        .build();
            case 4 ->
                c.toBuilder()
                        .payments(c.payments().toBuilder()
                                .option(PaymentsModel.Option.ESTIMATED_TAX)
                                .estimatedTax(null)
                                .build())
                        .build();
            case 5 ->
                c.toBuilder()
                        .payments(c.payments().toBuilder()
                                .provincialOption(PaymentsModel.Option.ESTIMATED_TAX)
                                .provincialEstimatedTax(null)
                                .build())
                        .build();
            case 6 ->
                c.toBuilder()
                        .payments(c.payments().toBuilder()
                                .option(PaymentsModel.Option.SECOND_AND_FIRST_INSTALMENT_BASES)
                                .estimatedTax(null)
                                .secondInstalmentBase(null)
                                .build())
                        .build();
            case 7 ->
                c.toBuilder()
                        .payments(c.payments().toBuilder()
                                .provincialOption(PaymentsModel.Option.SECOND_AND_FIRST_INSTALMENT_BASES)
                                .provincialEstimatedTax(null)
                                .provincialSecondInstalmentBase(null)
                                .build())
                        .build();
            case 8 -> {
                // The first listed payer paid a dollar or more less than was received from it (s. 186(1)(b)).
                var payers = new ArrayList<>(c.investmentIncome().connectedPayers());
                BigDecimal received = c.dividendsReceived().stream()
                        .filter(d -> d.taxable() && d.connected())
                        .findFirst()
                        .orElseThrow()
                        .amount();
                BigDecimal paid = Amounts.dollarsWithin(received)
                        .subtract(BigDecimal.valueOf(1 + dollars % 100))
                        .max(BigDecimal.ZERO);
                var first = payers.getFirst();
                payers.set(
                        0,
                        first.toBuilder()
                                .taxableDividendsPaid(paid)
                                .eligibleDividendsPaid(
                                        first.eligibleDividendsPaid().min(paid))
                                .build());
                yield c.toBuilder()
                        .investmentIncome(c.investmentIncome().toBuilder()
                                .connectedPayers(payers)
                                .build())
                        .build();
            }
            case 17 ->
                c.toBuilder()
                        .generalRateIncomePool(c.generalRateIncomePool().toBuilder()
                                .artificial(true)
                                .electedOrdinary(c.generalRateIncomePool()
                                        .electedOrdinary()
                                        .max(BigDecimal.valueOf(dollars)))
                                .build())
                        .build();
            case 18 -> {
                // Carry back more than own current-year capital loss to a filed preceding year.
                int offset = heldByTheFirstEntry(g);
                var full = new ArrayList<>(List.of(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
                BigDecimal over = BigDecimal.valueOf(10_000_000L + dollars);
                full.set(offset - 1, over);
                yield c.toBuilder()
                        .losses(c.losses().toBuilder()
                                .capitalCarryBack(full)
                                .netCapitalCarryBack(List.of(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO))
                                .build())
                        .build();
            }
            case 19 -> {
                // Carry back to an unfiled preceding year (within own capital loss if possible, else both refused).
                int missingOffset = notHeld(g);
                var full = new ArrayList<>(List.of(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
                full.set(missingOffset - 1, BigDecimal.valueOf(100));
                yield c.toBuilder()
                        .losses(c.losses().toBuilder()
                                .capitalCarryBack(full)
                                .netCapitalCarryBack(List.of(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO))
                                .build())
                        .build();
            }
            case 20 ->
                c.toBuilder()
                        .generalRateIncomePool(c.generalRateIncomePool().toBuilder()
                                .priorYears(List.of(GripModel.PriorYear.builder()
                                        .taxableIncomeBefore(BigDecimal.valueOf(1000))
                                        .smallBusinessIncomeBefore(BigDecimal.ZERO)
                                        .aggregateInvestmentIncomeBefore(BigDecimal.ZERO)
                                        .taxableIncomeAfter(BigDecimal.ZERO)
                                        .smallBusinessIncomeAfter(BigDecimal.ZERO)
                                        .aggregateInvestmentIncomeAfter(BigDecimal.ZERO)
                                        .build()))
                                .build())
                        .build();
            case 21 -> {
                var f = Objects.requireNonNull(w);
                var dividends = WindUpModel.dividends(g.member(0), Objects.requireNonNull(f.fundsDistributed()));
                yield c.toBuilder()
                        .windUp(f.toBuilder()
                                .capitalDividendLimit(dividends.deemed().add(off))
                                .eligibleDividendDesignated(BigDecimal.ZERO)
                                .build())
                        .build();
            }
            case 22 ->
                c.toBuilder()
                        .windUp(Objects.requireNonNull(w).toBuilder()
                                .capitalDividendLimit(BigDecimal.valueOf(dollars * 500L))
                                .build())
                        .build();
            case 23, 24, 25 -> {
                // Lines 901 to 903 past the loss to a filed year (23) or to a year not filed (25); line 911 at all
                // (24).
                int offset = way == 25 ? notHeld(g) : heldByTheFirstEntry(g);
                var lines = new ArrayList<>(List.of(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
                lines.set(offset - 1, BigDecimal.valueOf(way == 23 ? 10_000_000L + dollars : dollars));
                var losses = c.losses().toBuilder();
                yield c.toBuilder()
                        .losses(
                                way == 24
                                        ? losses.nonCapitalCarryBackForPartIV(lines)
                                                .build()
                                        : losses.nonCapitalCarryBack(lines).build())
                        .build();
            }
            case 26 -> {
                var s = c.statements();
                String payer = g.members().size() > 1 ? CorporateTaxEngine.memberId(1) : "outside-associate";
                BigDecimal interest = s.interest().add(c.slipInterest());
                BigDecimal over = BigDecimal.valueOf(dollars);
                yield c.toBuilder()
                        .fromAssociatedCorporations(List.of(CorporateTaxCase.FromAssociatedCorporation.builder()
                                .payerId(payer)
                                .deductiblePortion(more ? interest.add(over) : BigDecimal.ZERO)
                                .expenses(
                                        more
                                                ? BigDecimal.ZERO
                                                : s.investmentExpenses().add(over))
                                .build()))
                        .build();
            }
            case 28 -> {
                // A capital dividend designated by a trust (s. 104(19) designates taxable dividends only).
                var received = new ArrayList<>(c.dividendsReceived());
                received.add(CorporateTaxCase.DividendReceived.builder()
                        .amount(BigDecimal.valueOf(dollars))
                        .type(CorporateTaxCase.DividendType.CAPITAL)
                        .designated(true)
                        .build());
                yield c.toBuilder().dividendsReceived(received).build();
            }
            // The member dividend, given by day, designated by a trust: its parts by day refused.
            case 29 -> g.withTheMemberDividendDesignated();
            case 31 -> {
                // A row from a member keeping its safe income account giving its own safe income: the account gives it.
                var received = new ArrayList<>(c.dividendsReceived());
                int row = g.rowsFromMembers(0).getFirst();
                received.set(
                        row,
                        received.get(row).toBuilder()
                                .safeIncome(more ? BigDecimal.ZERO : BigDecimal.valueOf(dollars))
                                .build());
                yield c.toBuilder().dividendsReceived(received).build();
            }
            case 30 -> {
                // Part IV refunded in the series (s. 55(2)) past the Part IV on a portfolio dividend, or given on a row
                // with no safe income.
                // At the edge: the Part IV (38 1/3% of the dividend, s. 186(1)(a)) to the cent below (within it), the
                // cent above (past it, unless it is a whole cent), a cent more, or further past.
                BigDecimal dividend = BigDecimal.valueOf(dollars * 10L).add(off);
                BigDecimal exact = dividend.multiply(BigDecimal.valueOf(23));
                BigDecimal below = exact.divide(BigDecimal.valueOf(60), 2, java.math.RoundingMode.DOWN);
                BigDecimal above = exact.divide(BigDecimal.valueOf(60), 2, java.math.RoundingMode.UP);
                BigDecimal refunded = switch (dollars % 4) {
                    case 0 -> below;
                    case 1 -> above;
                    case 2 -> above.add(new BigDecimal("0.01"));
                    default -> above.add(off);
                };
                var received = new ArrayList<>(c.dividendsReceived());
                received.add(CorporateTaxCase.DividendReceived.builder()
                        .amount(dividend)
                        .type(CorporateTaxCase.DividendType.NON_ELIGIBLE)
                        .safeIncome(more ? BigDecimal.ZERO : null)
                        .partIVRefunded(more ? refunded : off)
                        .build());
                yield c.toBuilder().dividendsReceived(received).build();
            }
            case 32, 33, 34 -> {
                // An assignment to a corporation outside the request (s. 125(3.2)) fifty or fifty-one cents (line 505
                // taken half up to the dollar, a dollar past) or dollars past A − B ((c)), with nothing provided
                // directly ((a)), or to a year the assigner's doesn't end in ((b)).
                BigDecimal paid = BigDecimal.valueOf(1_000L + dollars * 100L);
                BigDecimal past =
                        more ? new BigDecimal(dollars % 2 == 0 ? "0.50" : "0.51") : BigDecimal.valueOf(dollars % 5 + 1);
                var row = BusinessLimitAssignments.Assignment.builder()
                        .incomePaid(paid)
                        .incomeProvidedDirectly(way == 33 ? BigDecimal.ZERO : paid)
                        .deductibleAgainstSpecifiedIncome(BigDecimal.ZERO)
                        .amount(way == 32 ? paid.add(past) : BigDecimal.valueOf(500))
                        .recipientYearStart(
                                way == 34
                                        ? c.taxYearEnd().minusDays(365)
                                        : c.taxYearEnd().minusDays(364))
                        .recipientYearEnd(way == 34 ? c.taxYearEnd().minusDays(1) : c.taxYearEnd());
                var rows = new java.util.TreeMap<>(c.association().businessLimitAssignments());
                rows.put("assigned-to", row.build());
                yield c.toBuilder()
                        .association(c.association().toBuilder()
                                .businessLimitAssignments(rows)
                                .build())
                        .build();
            }
            case 36 -> {
                // Ontario Taxation Act, 2007 s. 116(4): provincial option differing from the federal one.
                var p = c.payments();
                yield c.toBuilder()
                        .payments(
                                p.option() == PaymentsModel.Option.ESTIMATED_TAX
                                        ? p.toBuilder()
                                                .provincialOption(PaymentsModel.Option.FIRST_INSTALMENT_BASE)
                                                .provincialEstimatedTax(null)
                                                .build()
                                        : p.toBuilder()
                                                .provincialOption(PaymentsModel.Option.ESTIMATED_TAX)
                                                .provincialEstimatedTax(BigDecimal.valueOf(dollars))
                                                .build())
                        .build();
            }
            case 27 ->
                c.toBuilder()
                        .fromAssociatedCorporations(List.of(CorporateTaxCase.FromAssociatedCorporation.builder()
                                .payerId("stranger")
                                .build()))
                        .build();
            default -> {
                var s = c.statements();
                BigDecimal past = s.foreignNonBusinessIncome().signum() == 0
                        ? BigDecimal.valueOf(dollars)
                        : Amounts.dollarsWithin(s.foreignNonBusinessTaxPaid())
                                .add(BigDecimal.valueOf(1 + dollars % 100));
                yield c.toBuilder().foreignTaxDeduction(past).build();
            }
        };
    }

    /**
     * The wind-up's shares one way wrong (B1 to B3's refusals): an outside corporation owning 90% of each class; a
     * distribution on the winding-up with no parent; the first class's issued shares a share below those held; a
     * class with none issued carrying paid-up capital; and on the first holding a dividend after the winding-up,
     * before its ownedSince, with another corporation's shares, or with the holder's shares that day fewer than it
     * holds, acquired none since.
     */
    private static WindUpModel.Facts brokenShares(WindUpModel.Facts f, LocalDate end, int way, int dollars) {
        var classes = new ArrayList<>(f.shareClasses());
        return switch (way) {
            case 9 -> {
                var shares = new LinkedHashMap<String, BigDecimal>();
                for (int k = 0; k < classes.size(); k++) {
                    var c = classes.get(k);
                    BigDecimal held = f.held(c.id());
                    classes.set(k, c.toBuilder().issuedShares(null).build());
                    if (held.signum() > 0) {
                        shares.put(c.id(), held.multiply(BigDecimal.valueOf(9)));
                    }
                }
                var others = new ArrayList<>(f.otherHolders());
                others.add(new WindUpModel.OtherHolder("other-9", WindUpModel.Kind.CORPORATION, shares));
                yield f.toBuilder().shareClasses(classes).otherHolders(others).build();
            }
            case 10 -> {
                // Its elections left out, as a distribution on the winding-up names none.
                yield f.toBuilder()
                        .distributedOnWindingUp(true)
                        .fundsDistributed(null)
                        .capitalDividendLimit(null)
                        .eligibleDividendDesignated(null)
                        .build();
            }
            case 11 -> {
                var first = classes.getFirst();
                classes.set(
                        0,
                        first.toBuilder()
                                .issuedShares(f.held(first.id()).subtract(BigDecimal.ONE))
                                .build());
                yield f.toBuilder().shareClasses(classes).build();
            }
            case 12 -> {
                classes.add(WindUpModel.ShareClass.builder()
                        .id("class-refused")
                        .paidUpCapital(BigDecimal.valueOf(dollars))
                        .issuedShares(BigDecimal.ZERO)
                        .build());
                yield f.toBuilder().shareClasses(classes).build();
            }
            default -> {
                var holders = new ArrayList<>(f.shareholders());
                int first = 0;
                while (holders.get(first).holdings().isEmpty()) {
                    first++;
                }
                var holder = holders.get(first);
                var holdings = new ArrayList<>(holder.holdings());
                var holding = holdings.getFirst();
                LocalDate since = holding.ownedSince() == null ? end.minusDays(400) : holding.ownedSince();
                var issued = new LinkedHashMap<String, BigDecimal>();
                f.shareClasses().forEach(k -> issued.put(k.id(), f.issued(k.id())));
                var own = new LinkedHashMap<String, BigDecimal>();
                holder.holdings().forEach(x -> own.merge(x.shareClass(), x.shares(), BigDecimal::add));
                var held = new LinkedHashMap<String, Map<String, BigDecimal>>();
                held.put(holder.id(), own);
                var payer = new WindUpModel.PayerShares(null, issued, held);
                var dividend = new WindUpModel.Dividend(end, BigDecimal.valueOf(dollars), payer, Set.of());
                dividend = switch (way) {
                    case 13 ->
                        dividend.toBuilder()
                                .date(end.plusDays(1 + dollars % 30))
                                .build();
                    case 14 ->
                        dividend.toBuilder()
                                .date(since.minusDays(1 + dollars % 30))
                                .build();
                    case 15 ->
                        dividend.toBuilder()
                                .payerShares(
                                        payer.toBuilder().payer("corporation-9").build())
                                .build();
                    default -> {
                        var fewer = new LinkedHashMap<>(own);
                        fewer.put(holding.shareClass(), holding.shares().subtract(BigDecimal.ONE));
                        fewer.values().removeIf(n -> n.signum() == 0);
                        yield dividend.toBuilder()
                                .payerShares(payer.toBuilder()
                                        .held(Map.of(holder.id(), fewer))
                                        .build())
                                .build();
                    }
                };
                var dividends = new ArrayList<>(holding.dividends());
                dividends.add(dividend);
                holdings.set(
                        0,
                        holding.toBuilder()
                                .ownedSince(since)
                                .dividends(dividends)
                                .build());
                holders.set(first, holder.toBuilder().holdings(holdings).build());
                yield f.toBuilder().shareholders(holders).build();
            }
        };
    }

    private static CorporateTaxGroup with(CorporateTaxGroup g, CorporateTaxCase first) {
        var members = new ArrayList<>(g.members());
        members.set(0, first);
        return g.toBuilder().members(members).build();
    }

    private static boolean offered(CorporateTaxGroup g) {
        return OFFERED.contains(Year.from(g.members().getFirst().taxYearEnd()))
                && g.precedingYears().stream()
                        .allMatch(py -> OFFERED.contains(
                                Year.from(py.members().getFirst().taxYearEnd())));
    }

    /** Which of the first member's taxation years before (1 to 3) the first entry holds (PrecedingYearsModel). */
    private static int heldByTheFirstEntry(CorporateTaxGroup g) {
        return Objects.requireNonNull(PrecedingYearsModel.matched(g).offset(0, 0)) + 1;
    }

    /** The first of the first member's three taxation years before that no entry holds; the first where all are. */
    private static int notHeld(CorporateTaxGroup g) {
        var matched = PrecedingYearsModel.matched(g);
        for (int k = 1; k <= CorporateTaxLaw.CARRY_BACK_YEARS; k++) {
            if (matched.held(0, k - 1) == null) {
                return k;
            }
        }
        return 1;
    }

    /** Each member's figures that differ, {@code <member>:<key>: model M, engine E}, a key on one side only too. */
    static List<String> differences(CorporateTaxGroup g) {
        var filed = g.fileWithPrecedingYears();
        var returns = filed.returns();
        var payments = filed.adjustedLossYear().payments(returns);
        var engine = CorporateTaxEngine.compare(g);
        var differences = new ArrayList<String>();
        String refused = engine.getFirst().get(CorporateTaxEngine.REFUSED);
        var modelRefused = java.util.stream.Stream.concat(g.assignmentRefusals().stream(), g.refusals().stream())
                .distinct()
                .sorted()
                .toList();
        if (!modelRefused.isEmpty()) {
            // A draw the model refuses (a carry-back past the year's loss): the same refusal on both sides, or none.
            return refused != null && refused.equals(String.join("; ", modelRefused))
                    ? differences
                    : List.of("0:" + CorporateTaxEngine.REFUSED + ": model " + String.join("; ", modelRefused)
                            + ", engine " + (refused == null ? "answers" : refused));
        }
        if (refused != null) {
            var answered = payoutTheEngineTakes(g, refused);
            // A drawn request is valid: its refusal is a difference.
            differences.add("0:" + CorporateTaxEngine.REFUSED + ": model answers, engine " + refused);
            if (answered == null) {
                return differences;
            }
            engine = answered;
        }
        for (int i = 0; i < returns.size(); i++) {
            var model = model(filed.adjustedLossYear().member(i), returns.get(i), payments.get(i));
            model.putAll(filed.adjustedLossYear().safeIncomeFigures(i, returns.get(i)));
            precedingLines(filed.precedingYears(), i, model);
            var theirs = vintagesGiven(engine.get(i));
            var keys = new TreeSet<>(model.keySet());
            keys.addAll(theirs.keySet());
            for (String key : keys) {
                String m = model.getOrDefault(key, ABSENT);
                String e = theirs.getOrDefault(key, ABSENT);
                if (!CorporateTaxModel.agrees(m, e)) {
                    differences.add(i + ":" + key + ": model " + m + ", engine " + e);
                }
            }
        }
        return differences;
    }

    private static void precedingLines(
            List<PrecedingYearsModel.ReassessedYear> precedingYears, int member, Map<String, String> lines) {
        for (var py : precedingYears) {
            var r = py.members().get(member);
            if (r != null) {
                String prefix =
                        "PRECEDING." + py.yearEnds().getOrDefault(member, LocalDate.of(py.year(), 12, 31)) + ".";
                lines.put(prefix + "530", Amounts.cents(r.erdtoh()));
                lines.put(prefix + "545", Amounts.cents(r.nerdtoh()));
                lines.put(prefix + "REFUND_ERDTOH", Amounts.cents(r.refundFromErdtoh()));
                lines.put(prefix + "REFUND_NERDTOH", Amounts.cents(r.refundFromNerdtoh()));
                lines.put(prefix + "590", Amounts.cents(r.grip()));
                lines.put(prefix + "190", Amounts.cents(r.partIII1Tax()));
                lines.put(prefix + "BALANCE", Amounts.cents(r.balance()));
            }
        }
    }

    /**
     * A wind-up's payout refused alone by a dollar at most, by the amount it must pay out more or less ({@code
     * windUp.fundsDistributed X}): the engine's figures with that member's payout moved by it, so the rest still
     * compares (the refusal itself a difference); none where the refusal is another's or no member's
     * moved payout answers.
     */
    private static @org.jspecify.annotations.Nullable List<Map<String, String>> payoutTheEngineTakes(
            CorporateTaxGroup g, String refused) {
        if (!payoutWithinADollar(refused)) {
            return null;
        }
        BigDecimal off = new BigDecimal(payoutOff(refused));
        for (int i = 0; i < g.members().size(); i++) {
            var w = g.members().get(i).windUp();
            if (w == null || w.fundsDistributed() == null) {
                continue;
            }
            var members = new ArrayList<>(g.members());
            members.set(
                    i,
                    g.members().get(i).toBuilder()
                            .windUp(w.toBuilder()
                                    .fundsDistributed(w.fundsDistributed().add(off))
                                    .build())
                            .build());
            var answered =
                    CorporateTaxEngine.compare(g.toBuilder().members(members).build());
            if (!answered.getFirst().containsKey(CorporateTaxEngine.REFUSED)) {
                return answered;
            }
        }
        return null;
    }

    private static String payoutOff(String refused) {
        return refused.substring(refused.indexOf(' ') + 1);
    }

    private static String forMember(int i, String field) {
        return field.startsWith("corporations[") || field.startsWith("precedingYears[")
                ? field
                : "corporations[" + i + "]." + field;
    }

    /**
     * The payout alone refused by a dollar at most, where the engine has none that pays itself out at the cent (the
     * cent less refused as a cent more): its figures can't be had, so nothing more is compared.
     */
    private static boolean payoutWithinADollar(String refused) {
        return refused.matches("corporations\\[\\d+\\]\\."
                        + java.util.regex.Pattern.quote(CorporateTaxModel.FUNDS_DISTRIBUTED) + " -?[0-9.]+")
                && new BigDecimal(payoutOff(refused)).abs().compareTo(BigDecimal.ONE) <= 0;
    }

    /**
     * The member's figures: its return's lines, Part III, the payments, next year's opening years, its losses and gifts
     * by year, the wind-up's holders and the warnings.
     */
    static Map<String, String> model(CorporateTaxCase c, T2 t2, PaymentsModel.Lines payments) {
        var lines = new LinkedHashMap<>(CorporateTaxModel.lines(t2));
        lines.put(CorporateTaxEngine.PART_III, Amounts.cents(t2.schedule89().partIIITax()));
        lines.putAll(payments.figures());
        lines.putAll(PaymentsModel.nextOpening(c));
        lines.putAll(PaymentsModel.nextOpeningOwing(t2, payments));
        WindUpModel.holderFigures(t2.windUp())
                .forEach((key, amount) ->
                        lines.put(key, key.endsWith(".SHARES") ? WindUpModel.shares(amount) : Amounts.cents(amount)));
        // The vintage expiring next year is kept: next year's Schedule 4 line 100 shows it (s. 111(1)(a), its years
        // by its loss year).
        byYear(
                lines,
                "OPENING.NON_CAPITAL_LOSS.",
                c,
                t2.opening().nonCapitalLossesByYear().stream()
                        .filter(v -> v.yearsBefore()
                                <= CorporateTaxLaw.nonCapitalLossYears(Vintages.nextYearsLossYear(c, v.yearsBefore()))
                                        + 1)
                        .toList());
        byYear(lines, "OPENING.GIFT.", c, Vintages.within(t2.opening().giftsByYear(), CorporateTaxLaw.GIFT_YEARS));
        netCapitalLossesByYear(lines, t2);
        netCapitalLossesReceived(lines, c);
        lines.putAll(CorporateTaxModel.warnings(c, t2));
        lines.keySet().removeAll(RATES_NOT_IN_THE_RESPONSE);
        return lines;
    }

    /**
     * Each vintage by the last day of the taxation year it arose in, those of nil left out ({@link #vintagesGiven}): "1
     * is this one", k ≥ 2 next year's k-th before, this year's (k − 1)-th (TaxationYears), a full year before each
     * past the year ends given (a subsidiary's loss its winding-up passes on, s. 88(1.1)(c), may be older than them),
     * as the adapter keys it.
     */
    private static void byYear(
            Map<String, String> lines, String prefix, CorporateTaxCase c, List<CorporateTaxCase.ByYear> amounts) {
        var totals = new TreeMap<String, BigDecimal>();
        amounts.forEach(a -> {
            var end = a.yearsBefore() == 1 ? c.taxYearEnd() : NetCapitalLosses.lossYear(c, a.yearsBefore() - 1);
            totals.merge(end.toString(), a.amount(), BigDecimal::add);
        });
        totals.forEach((y, a) -> {
            if (a.signum() != 0) {
                lines.put(prefix + y, Amounts.cents(a));
            }
        });
    }

    /**
     * s. 111(1.1)(a)'s A by loss year ({@link CorporateTaxEngine#NET_CAPITAL_LOSSES_CLAIMED}) and the balances carried
     * forward by loss year, each at its own rate, a subsidiary's of the group by the parent's year it's deemed of (s.
     * 88(1.2)) beside the parent's own of that year.
     */
    private static void netCapitalLossesByYear(Map<String, String> lines, T2 t2) {
        var claimed = new TreeMap<LocalDate, BigDecimal>();
        for (var k : t2.schedule4().netCapitalLossesClaimed()) {
            claimed.merge(k.balance().lossYear(), k.claimed(), BigDecimal::add);
        }
        claimed.forEach((year, amount) -> {
            if (amount.signum() != 0) {
                lines.put(CorporateTaxEngine.NET_CAPITAL_LOSSES_CLAIMED + year, Amounts.cents(amount));
            }
        });
        var closing = new TreeMap<LocalDate, BigDecimal>();
        for (var b : t2.schedule4().netCapitalLossesClosing()) {
            closing.merge(b.lossYear(), b.amount(), BigDecimal::add);
        }
        closing.forEach((year, amount) -> {
            if (amount.signum() != 0) {
                lines.put(CorporateTaxEngine.OPENING_NET_CAPITAL_LOSS + year, Amounts.cents(amount));
            }
        });
    }

    /**
     * A subsidiary's losses received on its winding-up that the year can't deduct, carried to next year's opening rows
     * ({@link CorporateTaxEngine#OPENING_WOUND_UP_NET_CAPITAL_LOSS}, {@link
     * CorporateTaxEngine#OPENING_WOUND_UP_NON_CAPITAL_LOSS}) by the last day of the year each is deemed of (s. 88(1.1),
     * (1.2)): a group's subsidiary's whose winding-up commenced in this year, or deemed of next year (its loss year
     * ending after this year's end). One deemed of this year is in this year's Schedule 4 (lines 105, 205), closing it
     * with the year's own.
     */
    private static void netCapitalLossesReceived(Map<String, String> lines, CorporateTaxCase c) {
        var received = new TreeMap<LocalDate, BigDecimal>();
        var losses = c.losses();
        losses.netCapitalLossesReceived()
                .forEach(l ->
                        received.merge(NetCapitalLosses.lossYear(c, l.yearsBefore()), l.amount(), BigDecimal::add));
        put(lines, CorporateTaxEngine.OPENING_WOUND_UP_NET_CAPITAL_LOSS, received);
        var nonCapital = new TreeMap<LocalDate, BigDecimal>();
        losses.nonCapitalReceived()
                .forEach(l ->
                        nonCapital.merge(NetCapitalLosses.lossYear(c, l.yearsBefore()), l.amount(), BigDecimal::add));
        put(lines, CorporateTaxEngine.OPENING_WOUND_UP_NON_CAPITAL_LOSS, nonCapital);
    }

    private static void put(Map<String, String> lines, String prefix, Map<LocalDate, BigDecimal> byYear) {
        byYear.forEach((year, amount) -> {
            if (amount.signum() != 0) {
                lines.put(prefix + year, Amounts.cents(amount));
            }
        });
    }

    /** Next year's vintages in one shape: a year with nothing in it isn't one, on either side. */
    private static Map<String, String> vintagesGiven(Map<String, String> figures) {
        var given = new LinkedHashMap<String, String>();
        figures.forEach((key, figure) -> {
            boolean vintage = key.startsWith("OPENING.NON_CAPITAL_LOSS.")
                    || key.startsWith("OPENING.GIFT.")
                    || key.startsWith(CorporateTaxEngine.OPENING_NET_CAPITAL_LOSS)
                    || key.startsWith(CorporateTaxEngine.OPENING_WOUND_UP_NET_CAPITAL_LOSS)
                    || key.startsWith(CorporateTaxEngine.OPENING_WOUND_UP_NON_CAPITAL_LOSS)
                    || key.startsWith(CorporateTaxEngine.NET_CAPITAL_LOSSES_CLAIMED);
            if (!vintage || new BigDecimal(figure).signum() != 0) {
                given.put(key, figure);
            }
        });
        return given;
    }

    /**
     * A preceding year's earlier loss year at its own rate reaches the engine: 2026's gains of $60,000 are $30,000
     * taxable; its earlier balances, $1,500 at 3/4 (2023's) and last year's $10,000 at 1/2, give $1,000 + $10,000 at
     * its one half, all of which its claim of $22,000 in full takes (s. 111(3)(b)(ii): exhausted). 2027's $10,000 carried
     * back to it ($5,000 net) is then deducted: taxable income $19,000 becomes $14,000, so Part I's 28% is $1,400 less,
     * the refundable 10⅔% $2,027 (of $2,026.67) less $1,493 (of $1,493.33), $534, and Ontario's 11.5% $575: a balance
     * $2,509 lower. The
     * adapter wrote the preceding year through JSON a second time, which dropped 2023's rate: at 1/2, its $1,500 left
     * $500 undeducted and the carry-back none.
     */
    @Test
    void aPrecedingYearsEarlierLossYearKeepsItsRate() {
        var year2026 = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2026-01-01"))
                .taxYearEnd(LocalDate.parse("2026-12-31"))
                .statements(CorporateTaxCase.Statements.builder()
                        .capitalGains(new BigDecimal("60000"))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .capitalLosses(new BigDecimal("20000"))
                        .capitalLossClaim(new BigDecimal("22000"))
                        .earlierNetCapitalLosses(List.of(CorporateTaxCase.NetCapitalLoss.builder()
                                .yearsBefore(3)
                                .amount(new BigDecimal("1500.00"))
                                .inclusionRate(new BigDecimal("0.75"))
                                .build()))
                        .build())
                .build();
        var loss2027 = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-01-01"))
                .taxYearEnd(LocalDate.parse("2027-12-31"))
                .statements(CorporateTaxCase.Statements.builder()
                        .capitalGains(new BigDecimal("-10000"))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .capitalCarryBack(List.of(new BigDecimal("10000"), BigDecimal.ZERO, BigDecimal.ZERO))
                        .build())
                .build();
        var g = CorporateTaxGroup.builder()
                .members(List.of(loss2027))
                .precedingYears(List.of(
                        CorporateTaxGroup.builder().members(List.of(year2026)).build()))
                .build();

        var notice =
                g.fileWithPrecedingYears().precedingYears().getFirst().members().get(0);
        assertThat(Amounts.cents(notice.balance())).isEqualTo("-2509.00");
        assertThat(CorporateTaxEngine.compare(g).getFirst()).containsEntry("PRECEDING.2026-12-31.BALANCE", "-2509.00");
    }

    /**
     * YearEndHandWorkedTest.windingUp's corporation ($100,000 of cash, investments worth $200,000 that cost $100,000, its
     * tax $25,083 and NERDTOH $15,333, from lines written in dollars), its one class (paid-up capital $10,000) all its parent's, adjusted cost
     * base $5,000, worked by hand from s. 88(1). Distributing all it has on the winding-up, nothing it pays out is a
     * dividend ((d.1)), so no refund: it pays out $300,000 − $25,083, $274,917, and the parent's gain is (b)'s
     * proceeds, the greater of $10,000 (less than $274,917) and $5,000, less $5,000: $5,000. Paid out before the
     * winding-up instead, $290,250 ($300,000 − $25,083 + $15,333), $280,250 of it dividends (their
     * refund $15,333), the $10,000 of paid-up capital
     * returned off the $5,000 cost base, $5,000 past it a gain (s. 53(2)(a)(ii), 40(3)), the shares then disposed of at
     * nil left (s. 88(1)(b)(ii)). It elects on its whole account, the sale's $50,000, and designates none eligible.
     */
    @Test
    void windUpIntoItsParent() {
        var facts = WindUpModel.Facts.builder()
                .cash(new BigDecimal("100000"))
                .investments(new BigDecimal("200000"))
                .investmentsCostBase(new BigDecimal("100000"))
                .shareClasses(List.of(WindUpModel.ShareClass.builder()
                        .id("common")
                        .paidUpCapital(new BigDecimal("10000"))
                        .build()))
                .shareholders(List.of(WindUpModel.Holder.builder()
                        .id("parent")
                        .holdings(List.of(WindUpModel.Holding.builder()
                                .shareClass("common")
                                .shares(new BigDecimal("100"))
                                .adjustedCostBase(new BigDecimal("5000"))
                                .dividendsReceived(BigDecimal.ZERO)
                                .build()))
                        .build()))
                .build();
        var distributed =
                yearEnding(facts.toBuilder().distributedOnWindingUp(true).build());
        var paidBefore = yearEnding(facts.toBuilder()
                .fundsDistributed(new BigDecimal("290250"))
                .capitalDividendLimit(new BigDecimal("50000"))
                .eligibleDividendDesignated(BigDecimal.ZERO)
                .build());
        for (var figures : List.of(modelOf(distributed), engine(distributed))) {
            assertThat(figures)
                    .containsEntry("WIND_UP.PAID_OUT", "274917.00")
                    .containsEntry("WIND_UP.DIVIDEND_REFUND", "0.00")
                    .containsEntry("WIND_UP.HOLDER.0.PAID_UP_CAPITAL", "0.00")
                    .containsEntry("WIND_UP.HOLDER.0.DIVIDENDS", "0.00")
                    .containsEntry("WIND_UP.HOLDER.0.GAIN", "5000.00");
        }
        for (var figures : List.of(modelOf(paidBefore), engine(paidBefore))) {
            assertThat(figures)
                    .containsEntry("WIND_UP.PAID_OUT", "290250.00")
                    .containsEntry("WIND_UP.DIVIDEND_REFUND", "15333.00")
                    .containsEntry("WIND_UP.HOLDER.0.PAID_UP_CAPITAL", "10000.00")
                    .containsEntry("WIND_UP.HOLDER.0.DIVIDENDS", "280250.00")
                    .containsEntry("WIND_UP.HOLDER.0.GAIN", "5000.00");
        }
    }

    /**
     * Schedule 1 from the statements' gain or loss on disposal (lines 401 and 111), worked by hand from the form before
     * the model ran: amount A the statements' net income, the lines the books' figures, line 113 Schedule 6's.
     * <ul>
     *   <li>A loss of $5,000.60 the Act suspends (s. 40(3.4)), no gain for the Act: A $100,000 − $5,000.60 =
     *       $94,999.40, written $94,999; line 111 $5,001; line 113 nil; net income $94,999 + $5,001 = $100,000, as
     *       with no loss on the books.
     *   <li>Securities given to a qualified donee at a gain of $1,000 (s. 38(a.1): nothing taxable), the books' loss on
     *       other assets $400.30: A $99,599.70, written $99,600; line 111 $400; Schedule 6 lines 890 and 895 $1,000, R
     *       nil, line 113 nil; net income $100,000; the capital dividend account $1,000 (s. 89(1) (a)(i)).
     * </ul>
     */
    @Test
    void scheduleOneFromTheStatementsDisposals() {
        record Worked(String gifted, String loss, String a, String line111) {}
        for (var w : List.of(
                new Worked("0", "5000.60", "94999.00", "5001.00"),
                new Worked("1000", "400.30", "99600.00", "400.00"))) {
            var c = CorporateTaxCase.builder()
                    .statements(CorporateTaxCase.Statements.builder()
                            .businessIncome(new BigDecimal("100000"))
                            .giftedSecuritiesCapitalGains(new BigDecimal(w.gifted()))
                            .lossOnDisposalOfAssets(new BigDecimal(w.loss()))
                            .build())
                    .build();
            if (new BigDecimal(w.gifted()).signum() > 0) {
                // The gift's gain in the capital dividend account's (a), whole (its taxable part nil), at the year's
                // end.
                c = c.toBuilder()
                        .capitalDividendAccount(c.capitalDividendAccount().toBuilder()
                                .events(List.of(new CapitalDividendAccountModel.GiftedDisposition(
                                        c.taxYearEnd(), new BigDecimal(w.gifted()), false)))
                                .build())
                        .build();
            }
            var model = modelOf(c);
            assertThat(model)
                    .as(w.loss())
                    .containsEntry("SCHEDULE_1.A", w.a())
                    .containsEntry("SCHEDULE_1.111", w.line111())
                    .containsEntry("SCHEDULE_1.401", "0.00")
                    .containsEntry("SCHEDULE_1.113", "0.00")
                    .containsEntry("SCHEDULE_1.C", "100000.00")
                    .containsEntry("T2.300", "100000.00");
            var engine = engine(c);
            for (var line : model.entrySet()) {
                if (RATES_NOT_IN_THE_RESPONSE.contains(line.getKey())) {
                    continue;
                }
                assertThat(engine.get(line.getKey()))
                        .as(w.loss() + " " + line.getKey())
                        .isEqualTo(line.getValue());
            }
        }
    }

    /**
     * Schedule 1 with a dividend s. 55(2) turns into a gain, worked by hand from the form before the model ran: a
     * $10,000 non-eligible dividend from a wholly held payer that got no refund (no Part IV, so nothing of it is
     * "subject to tax under Part IV" not refunded), received in a series s. 55(2.1)(b) describes, with $4,000 of safe
     * income. s. 55(2)(a) deems the $6,000 past the safe income not a dividend received, (c) a gain: Schedule 6 line
     * 890 $6,000, line 113 $3,000. The books know only the dividend: amount A the $10,000 in full, line 401 nil (no
     * disposal on the statements, given at nil or not given). The $6,000 is "included in income" on the statements but
     * not income for tax as a dividend, so it comes off on line 396, "Other deductions" (T4012, Schedule 1: "certain
     * items included in income that are not taxable are not identified on this schedule. In such cases, complete
     * columns 705 and 395, and line 396"); its gain comes in on line 113. C: $10,000 + $3,000 - $6,000 = $7,000, the
     * $4,000 dividend left and the taxable gain.
     */
    @Test
    void scheduleOneWithADividendSection55MakesAGain() {
        var dividend = CorporateTaxCase.DividendReceived.builder()
                .amount(new BigDecimal("10000"))
                .type(CorporateTaxCase.DividendType.NON_ELIGIBLE)
                .connected(true)
                .safeIncome(new BigDecimal("4000"))
                .build();
        var notGiven =
                CorporateTaxCase.builder().dividendsReceived(List.of(dividend)).build();
        var givenAtNil = notGiven.toBuilder()
                .statements(notGiven.statements().toBuilder()
                        .gainOnDisposalOfAssets(BigDecimal.ZERO)
                        .build())
                .build();
        for (var c : List.of(notGiven, givenAtNil)) {
            var model = modelOf(c);
            assertThat(model)
                    .containsEntry("ITA_55.2(c)", "6000.00")
                    .containsEntry("SCHEDULE_6.890", "6000.00")
                    .containsEntry("SCHEDULE_1.A", "10000.00")
                    .containsEntry("SCHEDULE_1.401", "0.00")
                    .containsEntry("SCHEDULE_1.111", "0.00")
                    .containsEntry("SCHEDULE_1.113", "3000.00")
                    .containsEntry("SCHEDULE_1.396", "6000.00")
                    .containsEntry("SCHEDULE_1.C", "7000.00");
            var engine = engine(c);
            for (var line : model.entrySet()) {
                if (RATES_NOT_IN_THE_RESPONSE.contains(line.getKey())) {
                    continue;
                }
                assertThat(engine.get(line.getKey())).as(line.getKey()).isEqualTo(line.getValue());
            }
        }
    }

    /**
     * The s. 55(2)(c) gain enters the capital dividend account on the day its dividend was received (Folio S3-F2-C1
     * ¶1.31.1), worked by hand: the $10,000 dividend above, $4,000 of it safe income, so a $6,000 gain whose untaxed
     * half, $3,000, the account takes; a $3,000 capital dividend paid on June 1, the account opening at nil. Received
     * March 1, the account immediately before the capital dividend is $3,000 (T2054 line 110): no excess, no Part III,
     * line 430 nil. Its day not given, the gain is the year end's: the account before the dividend is nil, all $3,000 is
     * excess (2A), Part III 3/5 of it, $1,800, and the year ends with the $3,000.
     */
    @Test
    void aSection55GainEntersTheAccountOnTheDayTheDividendWasReceived() {
        var dividend = CorporateTaxCase.DividendReceived.builder()
                .amount(new BigDecimal("10000"))
                .type(CorporateTaxCase.DividendType.NON_ELIGIBLE)
                .connected(true)
                .safeIncome(new BigDecimal("4000"))
                .build();
        var undated = CorporateTaxCase.builder()
                .dividendsReceived(List.of(dividend))
                .capitalDividendAccount(CapitalDividendAccountModel.Case.builder()
                        .events(List.of(CapitalDividendAccountModel.CapitalDividendPaid.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .amount(new BigDecimal("3000"))
                                .build()))
                        .build())
                .build();
        var dated = undated.toBuilder()
                .dividendsReceived(List.of(dividend.toBuilder()
                        .receivedOn(LocalDate.parse("2026-03-01"))
                        .build()))
                .build();
        for (var figures : List.of(modelOf(dated), engine(dated))) {
            assertThat(figures)
                    .containsEntry("ITA_55.2(c)", "6000.00")
                    .containsEntry("T2054.110", "3000.00")
                    .containsEntry("T2054.2A", "0.00")
                    .containsEntry("SCHEDULE_89.430", "0.00");
        }
        for (var figures : List.of(modelOf(undated), engine(undated))) {
            assertThat(figures)
                    .containsEntry("ITA_55.2(c)", "6000.00")
                    .containsEntry("T2054.110", "0.00")
                    .containsEntry("T2054.2A", "3000.00")
                    .containsEntry("SCHEDULE_89.430", "3000.00");
        }
        // Part III is on no T2 line, so only the response gives it.
        assertThat(engine(dated)).containsEntry(CorporateTaxEngine.PART_III, "0.00");
        assertThat(engine(undated)).containsEntry(CorporateTaxEngine.PART_III, "1800.00");
    }

    /**
     * Schedule 6 by hand (A1): each row's gain written in dollars, line 890 their total, R half of a positive 890 in
     * dollars on Schedule 1 line 113, Q a negative 890's loss on Schedule 4 line 210. A gain of $22.60 is $23, R $11.50,
     * written $12; $22.99 the same; $22.40 is $22, R $11; a loss of $22.60 is −$23, Q $23, R nil; two rows of $0.40
     * in Part 1 are $0 each, so 890 and R are nil though the gain is $0.80. Without parts the gain is one row of Part 4.
     */
    @Test
    void scheduleSixByHand() {
        record Worked(
                String gain,
                Schedule6.@org.jspecify.annotations.Nullable Parts parts,
                String a,
                String d,
                String line890,
                String q,
                String r) {}
        var zero = BigDecimal.ZERO;
        for (var w : List.of(
                new Worked("22.60", null, "0.00", "23.00", "23.00", "0.00", "12.00"),
                new Worked("22.99", null, "0.00", "23.00", "23.00", "0.00", "12.00"),
                new Worked("22.40", null, "0.00", "22.00", "22.00", "0.00", "11.00"),
                new Worked("-22.60", null, "0.00", "-23.00", "-23.00", "23.00", "0.00"),
                new Worked("0.80", new Schedule6.Parts(zero, zero, zero), "0.00", "0.00", "0.00", "0.00", "0.00"))) {
            var c = CorporateTaxCase.builder()
                    .statements(CorporateTaxCase.Statements.builder()
                            .businessIncome(new BigDecimal("1000"))
                            .capitalGains(new BigDecimal(w.gain()))
                            .schedule6(w.parts())
                            .build())
                    .build();
            for (var figures : List.of(modelOf(c), engine(c))) {
                assertThat(figures)
                        .as(w.gain())
                        .containsEntry("SCHEDULE_6.A", w.a())
                        .containsEntry("SCHEDULE_6.C", "0.00")
                        .containsEntry("SCHEDULE_6.D", w.d())
                        .containsEntry("SCHEDULE_6.890", w.line890())
                        .containsEntry("SCHEDULE_6.Q", w.q())
                        .containsEntry("SCHEDULE_6.R", w.r())
                        .containsEntry("SCHEDULE_1.113", w.r())
                        .containsEntry("SCHEDULE_4.210", w.q());
            }
        }
    }

    /**
     * Gifts of qualifying publicly traded securities (ss. 38(a.1), 89(1)(a), 110.1(1)(a)): a $20,000.60 capital
     * gain on gifted securities ($20,001 written at Schedule 6 line 895 and added into D / 890) alongside a -$10,000
     * regular capital loss and $80,000 charitable donation on $100,000 pre-donation business income ($20,000 net of
     * the expensed donation) gives R = $0, Q = $10,000, Schedule 1 line 401 = $10,001, Schedule 2 limit 2A = $75,000
     * (75% of net income, no 25% taxable capital gain bump), zero AII/AAII, 100% of the gift gain in CDA on April 1
     * covering a $17,500 capital dividend on June 1 with no Part III tax, and closing CDA net gains $15,000.60 after
     * August's -$10,000 regular loss.
     */
    @Test
    void giftedSecuritiesByHand() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(new BigDecimal("20000"))
                        .donations(new BigDecimal("80000"))
                        .capitalGains(new BigDecimal("-10000"))
                        .giftedSecuritiesCapitalGains(new BigDecimal("20000.60"))
                        .build())
                .capitalDividendAccount(CapitalDividendAccountModel.Case.builder()
                        .events(List.of(
                                CapitalDividendAccountModel.GiftedDisposition.builder()
                                        .date(LocalDate.parse("2026-04-01"))
                                        .gain(new BigDecimal("20000.60"))
                                        .dated(true)
                                        .build(),
                                CapitalDividendAccountModel.CapitalDividendPaid.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .amount(new BigDecimal("17500"))
                                        .build(),
                                CapitalDividendAccountModel.Disposition.builder()
                                        .date(LocalDate.parse("2026-08-01"))
                                        .gain(new BigDecimal("-10000"))
                                        .taxablePart(new BigDecimal("-5000"))
                                        .build()))
                        .build())
                .build();
        for (var figures : List.of(modelOf(c), engine(c))) {
            assertThat(figures)
                    .containsEntry("SCHEDULE_6.D", "10001.00")
                    .containsEntry("SCHEDULE_6.890", "10001.00")
                    .containsEntry("SCHEDULE_6.895", "20001.00")
                    .containsEntry("SCHEDULE_6.Q", "10000.00")
                    .containsEntry("SCHEDULE_6.R", "0.00")
                    .containsEntry("SCHEDULE_1.401", "10001.00")
                    .containsEntry("SCHEDULE_1.111", "0.00")
                    .containsEntry("SCHEDULE_1.112", "80000.00")
                    .containsEntry("SCHEDULE_1.113", "0.00")
                    .containsEntry("T2.300", "100000.00")
                    .containsEntry("SCHEDULE_2.2A", "75000.00")
                    .containsEntry("T2.311", "75000.00")
                    .containsEntry("SCHEDULE_2.280", "5000.00")
                    .containsEntry("T2.360", "25000.00")
                    .containsEntry("SCHEDULE_7.092", "0.00")
                    .containsEntry("SCHEDULE_7.745", "0.00")
                    .containsEntry("T2054.110", "20000.60")
                    .containsEntry("T2054.100", "17500.00")
                    .containsEntry("T2054.2A", "0.00")
                    .containsEntry("OPENING.CDA_NET_GAINS", "15000.60")
                    .containsEntry("SCHEDULE_89.430", "0.00");
        }
        assertThat(differences(CorporateTaxGroup.builder().members(List.of(c)).build()))
                .isEmpty();
        assertThat(engine(c)).containsEntry("PART_III.184(2)", "0.00");
    }

    /**
     * F32's group, shrunk (the corporate tax design's F32, in the history): one member winding up, its investments
     * $260,798.86 costing $28,687.87, a gain of $232,110.99 on the wind-up's own row, written $232,111 on line 890, R
     * $116,055.50 written $116,056 on Schedule 1 line 113, on both sides; the payout the model fits ({@link
     * CorporateTaxRequests#fitted}) taken by the engine, every figure the same.
     */
    @Test
    void f32WindUpsSaleWrittenOnItsRow() throws java.io.IOException {
        var g = CorporateTaxRequests.fitted(com.jagsits.financial.common.specification.RecordText.read(
                new String(
                        Objects.requireNonNull(getClass().getResourceAsStream("f32-group.txt"))
                                .readAllBytes(),
                        java.nio.charset.StandardCharsets.UTF_8),
                CorporateTaxGroup.class));
        assertThat(differences(g)).isEmpty();
        var engine = CorporateTaxEngine.compare(g).getFirst();
        var model = model(g.member(0), g.file().getFirst(), g.payments(g.file()).getFirst());
        for (var figures : List.of(model, engine)) {
            assertThat(figures)
                    .doesNotContainKey(CorporateTaxEngine.REFUSED)
                    .containsEntry("SCHEDULE_6.890", "232111.00")
                    .containsEntry("SCHEDULE_6.R", "116056.00")
                    .containsEntry("SCHEDULE_1.113", "116056.00");
        }
        for (var key : model.keySet()) {
            assertThat(engine.get(key)).as(key).isEqualTo(model.get(key));
        }
    }

    /**
     * A comparison's group (seed 5891647259118548405, try 39): a subsidiary winding up into its parent this year passes
     * on its non-capital loss of its 18th year before, which ended in 2008, as the parent's of its year in which that
     * year ended (s. 88(1.1)(c)). The parent's year ends are given back to August 14, 2024 alone; before it each is a
     * full year back, so the year holding the subsidiary's is 2007-08-15 to 2008-08-14: what's left of the loss, $76,469,
     * is next year's under 2008-08-14 on both sides (the model had no day for it past the ends given).
     */
    @Test
    void aReceivedLossOlderThanTheYearEndsGiven() throws java.io.IOException {
        var g = com.jagsits.financial.common.specification.RecordText.read(
                new String(
                                Objects.requireNonNull(getClass()
                                                .getResourceAsStream("received-loss-past-the-year-ends-group.txt"))
                                        .readAllBytes(),
                                java.nio.charset.StandardCharsets.UTF_8)
                        .strip(),
                CorporateTaxGroup.class);
        assertThat(differences(g)).isEmpty();
        assertThat(CorporateTaxEngine.compare(g).getFirst())
                .containsEntry("OPENING.NON_CAPITAL_LOSS.2008-08-14", "76469.00");
    }

    /**
     * A winding-up commenced in the parent's year of receipt: s. 88(1.2) makes the subsidiary's net capital losses the
     * parent's "for any taxation year commencing after the commencement", so none is deductible in it, and each is the
     * parent's for its year in which the subsidiary's loss year ended, carried to next year's row. Worked by hand from
     * the Act: the parent's years end June 30 (this one 2026-07-01 to 2027-06-30), its own $1,500 of 2024-06-30 and $700
     * of 2026-06-30 (last year's $1,400 in full), $2,000 claimed in full: line 332 $1,000, all from the older, leaving
     * $500. The subsidiary's calendar years: its $800 at 3/4 of 2023-12-31, in the parent's year ending 2024-06-30, and
     * its $1,200 of 2026-12-31 (last year's $2,400 in full), in the parent's year of receipt; the winding-up commenced
     * 2027-03-01, its property distributed 2027-04-30. Line 205 nil; next year's opening: the parent's own $500 and $700,
     * the row $800 under 2024-06-30 and $1,200 under 2027-06-30.
     */
    @Test
    void aWindingUpCommencedInTheYearOfReceiptCarriesItsNetCapitalLossesToTheNext() throws java.io.IOException {
        var stored = com.jagsits.financial.common.specification.RecordText.read(
                new String(
                                Objects.requireNonNull(getClass()
                                                .getResourceAsStream("received-loss-past-the-year-ends-group.txt"))
                                        .readAllBytes(),
                                java.nio.charset.StandardCharsets.UTF_8)
                        .strip(),
                CorporateTaxGroup.class);
        var parent = withNetCapitalLosses(
                stored.members().get(0),
                "2026-07-01",
                "2027-06-30",
                "4000",
                "2000",
                new BigDecimal("1400"),
                List.of(netCapitalLoss(3, "1500", "0.5")));
        var subsidiary = withNetCapitalLosses(
                stored.members().get(1),
                "2027-01-01",
                "2027-12-31",
                "0",
                "0",
                new BigDecimal("2400"),
                List.of(netCapitalLoss(4, "800", "0.75")));
        // The parent's own wind-up, plain: what it has paid out as these figures leave it.
        parent = parent.toBuilder().windUp(WindUpModel.Facts.builder().build()).build();
        var g = stored.toBuilder()
                .members(List.of(parent, subsidiary))
                .distribution(new CorporateTaxGroup.Distribution(
                        0, 1, LocalDate.parse("2027-04-30"), LocalDate.parse("2027-03-01"), null))
                .build();
        var filed = g.fileWithPrecedingYears();
        var returns = filed.returns();
        var model = model(
                filed.adjustedLossYear().member(0),
                returns.getFirst(),
                filed.adjustedLossYear().payments(returns).getFirst());
        assertThat(model)
                .containsEntry("T2.332", "1000.00")
                .containsEntry("SCHEDULE_4.205", "0.00")
                .containsEntry("OPENING.NET_CAPITAL_LOSS.2024-06-30", "500.00")
                .containsEntry("OPENING.NET_CAPITAL_LOSS.2026-06-30", "700.00")
                .containsEntry("OPENING.WOUND_UP_NET_CAPITAL_LOSS.2024-06-30", "800.00")
                .containsEntry("OPENING.WOUND_UP_NET_CAPITAL_LOSS.2027-06-30", "1200.00");
        // The losses' figures alone: the stored draw is altered past what the generator draws (the parent's own
        // wind-up beside a gain of the year no disposition dates), which moves its capital dividend.
        assertThat(differences(g))
                .filteredOn(d -> d.contains("NET_CAPITAL") || d.contains("SCHEDULE_4.") || d.contains("T2.332"))
                .isEmpty();
    }

    /**
     * A subsidiary's loss year ending after the parent's year end, worked by hand from the Act: the parent's years end
     * June 30 (this one 2026-07-01 to 2027-06-30), the subsidiary's are calendar years, its last 2027, the winding-up
     * commenced 2026-06-15, before the parent's year, its property distributed 2027-04-30. Its 2027 loss year ends in
     * the parent's next year (2027-07-01 to 2028-06-30): s. 88(1.1)(c), (d) and (1.2) deem its losses "for the taxation
     * year of the parent in which the subsidiary's loss year ended" the parent's for that next year, and s. 111(1)(a)
     * and (b) deduct a year's loss only in the years before and after it (a carry-back to this year claimed in that
     * year's return), so this year takes none of them and they wait on next year's row under that year's end (a full
     * year, 2028-06-30: the request doesn't give it). One deemed of this year (its 2026 loss year, ended December 31,
     * 2026) is a loss of this year: on its Schedule 4 (line 205), applied to none of it (line 225, "from previous tax
     * years"), and closing the year with its own (line 280), next year's as the parent's own of 2027-06-30. Its losses: a $10,000 business loss in 2027 and $6,000 of 2025
     * (a non-capital loss of the parent's year ending 2026-06-30, deductible now: line 105 $6,000); net capital losses
     * $800 at 3/4 of 2023 (the parent's 2024-06-30, where it has its own $1,500: line 205 $1,600 in full at its one
     * half), $1,200 of 2026 (line 205 $2,400 more, $4,000) and $1,200 of 2027 (its $2,400 of capital losses). The
     * parent claims $2,000 in full: line 332 $1,000 from its own 2024-06-30 balance. Next year's opening: 2024-06-30's
     * $500 and $800, $1,300; 2026-06-30's $700; 2027-06-30's $1,200; the rows: non-capital $10,000 and net capital
     * $1,200 under 2028-06-30.
     */
    @Test
    void aSubsidiarysLossYearEndingAfterTheParentsYearWaitsForTheYearAfterIt() throws java.io.IOException {
        var model = woundUpWithLosses("2026-06-15");
        assertThat(model)
                .containsEntry("SCHEDULE_4.105", "6000.00")
                .containsEntry("SCHEDULE_4.205", "4000.00")
                .containsEntry("T2.332", "1000.00")
                .containsEntry("OPENING.NET_CAPITAL_LOSS.2024-06-30", "1300.00")
                .containsEntry("OPENING.NET_CAPITAL_LOSS.2026-06-30", "700.00")
                .containsEntry("OPENING.NET_CAPITAL_LOSS.2027-06-30", "1200.00")
                .containsEntry("OPENING.WOUND_UP_NON_CAPITAL_LOSS.2028-06-30", "10000.00")
                .containsEntry("OPENING.WOUND_UP_NET_CAPITAL_LOSS.2028-06-30", "1200.00")
                .doesNotContainKey("OPENING.WOUND_UP_NET_CAPITAL_LOSS.2027-06-30")
                .doesNotContainKey("OPENING.WOUND_UP_NON_CAPITAL_LOSS.2026-06-30")
                .doesNotContainKey("OPENING.WOUND_UP_NET_CAPITAL_LOSS.2024-06-30");
    }

    /**
     * The same with the winding-up commenced 2027-03-01, in the parent's year of receipt: s. 88(1.1) makes the
     * subsidiary's non-capital losses the parent's "for any taxation year commencing after the commencement of the
     * winding-up", so this year deducts none (line 105 nil, line 205 nil), and each is the parent's for its year in which
     * the subsidiary's loss year ended ((c), (d)): 2025's $6,000 of the parent's 2026-06-30, 2027's $10,000 of its
     * 2028-06-30, both on next year's row. The net capital losses the same (s. 88(1.2)): $800 under 2024-06-30, $1,200
     * under 2027-06-30 and $1,200 under 2028-06-30; the parent's own as before, line 332 $1,000, $500 and $700 carried.
     */
    @Test
    void aWindingUpCommencedInTheYearOfReceiptCarriesItsNonCapitalLossesToTheNext() throws java.io.IOException {
        assertThat(woundUpWithLosses("2027-03-01"))
                .containsEntry("SCHEDULE_4.105", "0.00")
                .containsEntry("SCHEDULE_4.205", "0.00")
                .containsEntry("T2.332", "1000.00")
                .containsEntry("OPENING.NET_CAPITAL_LOSS.2024-06-30", "500.00")
                .containsEntry("OPENING.NET_CAPITAL_LOSS.2026-06-30", "700.00")
                .containsEntry("OPENING.WOUND_UP_NON_CAPITAL_LOSS.2026-06-30", "6000.00")
                .containsEntry("OPENING.WOUND_UP_NON_CAPITAL_LOSS.2028-06-30", "10000.00")
                .containsEntry("OPENING.WOUND_UP_NET_CAPITAL_LOSS.2024-06-30", "800.00")
                .containsEntry("OPENING.WOUND_UP_NET_CAPITAL_LOSS.2027-06-30", "1200.00")
                .containsEntry("OPENING.WOUND_UP_NET_CAPITAL_LOSS.2028-06-30", "1200.00");
    }

    /**
     * The model's figures for the parent of {@link #aSubsidiarysLossYearEndingAfterTheParentsYearWaitsForTheYearAfterIt}
     * with the winding-up commenced on {@code commenced}.
     */
    private static Map<String, String> woundUpWithLosses(String commenced) throws java.io.IOException {
        var stored = com.jagsits.financial.common.specification.RecordText.read(
                new String(
                                Objects.requireNonNull(CorporateTaxComparisonTest.class.getResourceAsStream(
                                                "received-loss-past-the-year-ends-group.txt"))
                                        .readAllBytes(),
                                java.nio.charset.StandardCharsets.UTF_8)
                        .strip(),
                CorporateTaxGroup.class);
        var parent = withNetCapitalLosses(
                stored.members().get(0),
                "2026-07-01",
                "2027-06-30",
                "4000",
                "2000",
                new BigDecimal("1400"),
                List.of(netCapitalLoss(3, "1500", "0.5")));
        parent = parent.toBuilder().windUp(WindUpModel.Facts.builder().build()).build();
        var subsidiary = withNetCapitalLosses(
                stored.members().get(1),
                "2027-01-01",
                "2027-12-31",
                "-2400",
                "0",
                new BigDecimal("2400"),
                List.of(netCapitalLoss(4, "800", "0.75")));
        subsidiary = subsidiary.toBuilder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(new BigDecimal("-10000"))
                        .capitalGains(new BigDecimal("-2400"))
                        .schedule6(new Schedule6.Parts(new BigDecimal("-2400"), BigDecimal.ZERO, BigDecimal.ZERO))
                        .build())
                .dividendsReceived(List.of())
                .fromAssociatedCorporations(List.of())
                .losses(subsidiary.losses().toBuilder()
                        .nonCapitalLosses(List.of(CorporateTaxCase.ByYear.builder()
                                .yearsBefore(2)
                                .amount(new BigDecimal("6000"))
                                .build()))
                        .nonCapitalLossClaim(BigDecimal.ZERO)
                        .nonCapitalLossesForPartIV(BigDecimal.ZERO)
                        .build())
                .build();
        var g = stored.toBuilder()
                .members(List.of(parent, subsidiary))
                .distribution(new CorporateTaxGroup.Distribution(
                        0, 1, LocalDate.parse("2027-04-30"), LocalDate.parse(commenced), null))
                .build();
        var filed = g.fileWithPrecedingYears();
        var returns = filed.returns();
        return model(
                filed.adjustedLossYear().member(0),
                returns.getFirst(),
                filed.adjustedLossYear().payments(returns).getFirst());
    }

    private static CorporateTaxCase withNetCapitalLosses(
            CorporateTaxCase c,
            String start,
            String end,
            String capitalGains,
            String claim,
            BigDecimal lastYear,
            List<CorporateTaxCase.NetCapitalLoss> earlier) {
        return c.toBuilder()
                .taxYearStart(LocalDate.parse(start))
                .taxYearEnd(LocalDate.parse(end))
                .statements(c.statements().toBuilder()
                        .capitalGains(new BigDecimal(capitalGains))
                        .schedule6(new Schedule6.Parts(new BigDecimal(capitalGains), BigDecimal.ZERO, BigDecimal.ZERO))
                        .build())
                .payments(c.payments().toBuilder()
                        .lastYearStart(null)
                        .longerYear(null)
                        .taxationYearEnds(List.of())
                        .build())
                .losses(c.losses().toBuilder()
                        .capitalLosses(lastYear)
                        .capitalLossClaim(new BigDecimal(claim))
                        .earlierNetCapitalLosses(earlier)
                        .build())
                .build();
    }

    private static CorporateTaxCase.NetCapitalLoss netCapitalLoss(int yearsBefore, String amount, String rate) {
        return CorporateTaxCase.NetCapitalLoss.builder()
                .yearsBefore(yearsBefore)
                .amount(new BigDecimal(amount))
                .inclusionRate(new BigDecimal(rate))
                .build();
    }

    /**
     * F81's group, from a survey (the corporate tax design's F81, in the history): a member's capital dividends
     * received from another, not listed by dividend, two of the payer's with their excess elected a separate dividend
     * (s. 184(3)); the holder's half of the year's $168,449.12 elected, $84,224.56, spread over the days, the first's
     * share so far $84,224.56 × $30,922.35 / $168,449.12 = $15,461.175 exactly, half up $15,461.18: its capital part
     * $18,055.96, so the CDA immediately before its own dividend (T2054 line 110) $47,395.34, on both sides.
     */
    @Test
    void f81SeparateDividendsSpreadExactly() throws java.io.IOException {
        var g = com.jagsits.financial.common.specification.RecordText.read(
                new String(
                        Objects.requireNonNull(getClass().getResourceAsStream("f81-group.txt"))
                                .readAllBytes(),
                        java.nio.charset.StandardCharsets.UTF_8),
                CorporateTaxGroup.class);
        assertThat(differences(g)).isEmpty();
        assertThat(CorporateTaxEngine.compare(g).getFirst()).containsEntry("T2054.110", "47395.34");
    }

    /**
     * A survey's group (2026-11-24): a parent holding 31% of a member winding up on 2026-09-10, the subsidiary's capital
     * dividend of $65,931.83 its $20,438.87, received the day the parent's own capital dividend of $135,334.11 became
     * payable. Days, not hours: the day's capital dividends received are in the account immediately before the day's
     * dividends (s. 83(2)(a), s. 89(1) "capital dividend account" (b)), so T2054 line 110 over the year's three
     * elections is $891,310.84 on both sides (the model had taken the day's receipt after the dividend, $870,871.97).
     */
    @Test
    void sameDayCapitalDividendReceivedBeforeTheDividendPaid() throws java.io.IOException {
        var g = CorporateTaxRequests.fitted(com.jagsits.financial.common.specification.RecordText.read(
                new String(
                                Objects.requireNonNull(
                                                getClass().getResourceAsStream("same-day-capital-dividend-group.txt"))
                                        .readAllBytes(),
                                java.nio.charset.StandardCharsets.UTF_8)
                        .strip(),
                CorporateTaxGroup.class));
        assertThat(differences(g)).isEmpty();
        assertThat(CorporateTaxEngine.compare(g).getFirst()).containsEntry("T2054.110", "891310.84");
    }

    /**
     * F94's group, from a survey (the corporate tax design's F94, in the history): a parent holding 60% of a member
     * winding up, which elected under s. 185.1(2) on its excessive designation by original dividend; the parent's part
     * of the winding-up's eligible dividend, $457,768.71, none of the separate dividend (s. 185.1(2)(c)), so Schedule 3
     * line 242 $457,769 on both sides (the engine had $444,036).
     */
    @Test
    void f94WindUpsEligibleDividendNoneOfTheSeparate() throws java.io.IOException {
        var g = CorporateTaxRequests.fitted(com.jagsits.financial.common.specification.RecordText.read(
                new String(
                                Objects.requireNonNull(getClass().getResourceAsStream("f94-group.txt"))
                                        .readAllBytes(),
                                java.nio.charset.StandardCharsets.UTF_8)
                        .strip(),
                CorporateTaxGroup.class));
        assertThat(differences(g)).isEmpty();
        assertThat(CorporateTaxEngine.compare(g).getFirst()).containsEntry("SCHEDULE_3.242", "457769.00");
    }

    /**
     * A survey's group (2026-11-30, the fixture {@code tie-cent-group.txt}): a parent holding 25% of a member winding up
     * with it, listed by class on the subsidiary's own wind-up (its shareholders: the parent's 2,500 common shares of
     * 10,000 issued), the other 7,500 an individual's the request lists too (otherHolders). The subsidiary pays out
     * $19,449.86, $8,305 of it paid-up capital: the parent's 25%, $4,862.465, a tie cent; by docs/model/conventions.md
     * (among every holder the request lists of the class, its shareholders and other shareholders, a tie to the larger
     * weight; the shares no one lists losing every tie) the cent is the 75% holder's: the parent is paid $4,862.46. Its
     * s. 84(2) dividend, 25% of the $11,144.86 excess, $2,786.215, the same tie: $2,786.21; its capital returned
     * $2,076.25. Its own payout is $335,720.78 with it. The engine gave the parent both ties, as though the 75% were
     * no one's listed (its payout $335,720.79, refusing the model's named payout).
     */
    @Test
    void aTieCentGoesToTheLargerListedHolder() throws java.io.IOException {
        var g = CorporateTaxRequests.fitted(com.jagsits.financial.common.specification.RecordText.read(
                new String(
                                Objects.requireNonNull(getClass().getResourceAsStream("tie-cent-group.txt"))
                                        .readAllBytes(),
                                java.nio.charset.StandardCharsets.UTF_8)
                        .strip(),
                CorporateTaxGroup.class));
        assertThat(differences(g)).isEmpty();
    }

    /**
     * F95's group, from a survey (the corporate tax design's F95, in the history): a subsidiary wound up into its
     * parent under s. 88(1), its last year ending after the parent's, the parent electing under s. 88(1.2)(d); that
     * year's $23,137 capital loss the parent's for this year, not deductible in it, so Schedule 4 line 205 $95,853 on
     * both sides (the engine had $118,990).
     */
    @Test
    void f95LossYearEndingAfterTheParentsElectedThisYears() throws java.io.IOException {
        var g = CorporateTaxRequests.fitted(com.jagsits.financial.common.specification.RecordText.read(
                new String(
                                Objects.requireNonNull(getClass().getResourceAsStream("f95-group.txt"))
                                        .readAllBytes(),
                                java.nio.charset.StandardCharsets.UTF_8)
                        .strip(),
                CorporateTaxGroup.class));
        assertThat(differences(g)).isEmpty();
        assertThat(CorporateTaxEngine.compare(g).getFirst()).containsEntry("SCHEDULE_4.205", "95853.00");
    }

    /**
     * A survey's group (2026-11-24): a parent whose year begins February 29, 2028, its last year not given, so the full
     * year before, from March 1, 2027 (docs/model/corporate-tax.md); its subsidiary's loss of the year ended February
     * 28, 2025 is the parent's for its year ended that day, so of 2025 on both sides (the model had taken last
     * year from February 28, 2027, and the loss as 2026's).
     */
    @Test
    void leapLastYearLossVintage() throws java.io.IOException {
        var g = CorporateTaxRequests.fitted(com.jagsits.financial.common.specification.RecordText.read(
                new String(
                                Objects.requireNonNull(
                                                getClass().getResourceAsStream("leap-last-year-loss-vintage-group.txt"))
                                        .readAllBytes(),
                                java.nio.charset.StandardCharsets.UTF_8)
                        .strip(),
                CorporateTaxGroup.class));
        assertThat(differences(g)).isEmpty();
        assertThat(CorporateTaxEngine.compare(g).getFirst())
                .containsEntry("OPENING.NON_CAPITAL_LOSS.2025-02-28", "227838.00");
    }

    /**
     * A survey's group (2026-11-24): a member wound up into its parent under s. 88(1) with shares in kind, the others'
     * part of them disposed of at their value (s. 69(5)(a)); the payout's split turns their gain a cent, so Schedule 1
     * line 401 a dollar, and two payouts a dollar apart each pay all they leave: the smaller on both sides,
     * $558,560.79 (the model had taken the larger, docs/model/corporate-tax.md, Rounding).
     */
    @Test
    void windUpInKindSmallerPayout() throws java.io.IOException {
        var g = group("wind-up-in-kind-smaller-payout-group.txt");
        assertThat(differences(g)).isEmpty();
        assertThat(CorporateTaxEngine.compare(g).getFirst()).containsEntry("WIND_UP.PAID_OUT", "558560.79");
    }

    /**
     * A comparison's group (seed -1618033988749894, try 18185 of 20,000): a member distributing to its parent on the
     * winding-up (s. 88(1)), no refund (s. 88(1)(d.1)), the others' part of two lots in kind disposed of at their value
     * (s. 69(5)(a)). Its money $939,917.19 less the year's tax: at $278,880.75 the tax is $661,036.44 (line 401
     * $936,178), leaving $278,880.75; at $278,881.75 it is $661,035.44 (line 401 $936,179), leaving $278,881.75. Both
     * pay out exactly; the smallest on both sides (docs/model/corporate-tax.md, Conventions; the engine had the larger).
     */
    @Test
    void windUpDistributedSmallestExactPayout() throws java.io.IOException {
        var g = group("wind-up-distributed-smaller-payout-group.txt");
        assertThat(differences(g)).isEmpty();
        assertThat(CorporateTaxEngine.compare(g).getFirst()).containsEntry("WIND_UP.PAID_OUT", "278880.75");
    }

    /**
     * 3.4a GRIP's group, from a comparison (seed -142308443604479543): a business loss of the year ended January 12, 2029 carried back $15,284, $2,254 and $201 to the three
     * years before. The first year before's general rate taxable income, $35,792 less $35,171 (T2 lines 400 to 428's
     * least, B1) before, $621 (E1); after, $20,508 less $20,154, $354 (J1): its line 500 is $267 × 0.72, $192, not $447
     * from the reworked return's Schedule 53 line 130, which is before specified future tax consequences (s. 89(1)
     * "general rate income pool" A). Lines 520 and 540 $1,623 and $145, so line 560 $1,960 on both sides.
     */
    @Test
    void gripAfterNonCapitalCarryBack() throws java.io.IOException {
        var g = group("grip-after-non-capital-carry-back-group.txt");
        assertThat(differences(g)).isEmpty();
        assertThat(CorporateTaxEngine.compare(g).getFirst())
                .containsEntry("SCHEDULE_53.500", "192.00")
                .containsEntry("SCHEDULE_53.560", "1960.00");
    }

    /**
     * F97's group, from a survey (the corporate tax design's F97, in the history): a parent whose last year began
     * February 29, 2028, its years before each beginning that many years before; its subsidiary's losses of its years
     * ended June 16, 2010 and 2015 the parent's of 2011 and 2016 on both sides (the engine had 2012 and 2017).
     */
    @Test
    void f97ParentYearsFromFebruary29() throws java.io.IOException {
        var g = group("february-29-parent-years-group.txt");
        assertThat(differences(g)).isEmpty();
        assertThat(CorporateTaxEngine.compare(g).getFirst())
                .containsEntry("OPENING.NON_CAPITAL_LOSS.2011-02-28", "144276.00")
                .containsEntry("OPENING.NON_CAPITAL_LOSS.2016-02-29", "104722.00");
    }

    /**
     * A group from a comparison (seed 482334546437965770, try 791 of 20,000) that the generator drew past the law: an
     * eligible dividend of $277,187.86 from a connected member (corporation-1), given safe income, its {@code
     * partIVRefundedInTheSeries} $48,186.14, fitted to the payer's refund as the group stood when it was drawn. The
     * stages after it moved the payer's figures (its pool's prior years cleared beside the preceding years, its
     * wind-up's payout and designation drawn), so the Part IV in respect of the dividend (s. 186(1)(b)) is now its
     * refund, $36,684 + $452, over the taxable dividends it paid, $422,635, times the dividend: $24,355.88. Nothing
     * refunded can be more than the tax: both sides refuse the field (s. 55(2)'s "portion ... subject to tax under Part
     * IV that is not refunded"). Kept as a refusal: the generator now draws the field after those stages, so it no
     * longer makes this group.
     */
    @Test
    void refundedPastAConnectedPayersPartIV() throws java.io.IOException {
        var g = group("refunded-past-a-connected-payers-part-iv-group.txt");
        var member = g.fileWithPrecedingYears().adjustedLossYear().member(0);
        assertThat(SafeIncomeModel.partIV(member).get(2).setScale(2, java.math.RoundingMode.DOWN))
                .isEqualByComparingTo("24355.88");
        assertThat(member.dividendsReceived().get(2).partIVRefunded()).isEqualByComparingTo("48186.14");
        assertThat(CorporateTaxModel.refusals(member))
                .containsExactly("dividendsReceived[2].partIVRefundedInTheSeries");
        assertThat(CorporateTaxEngine.compare(g).getFirst())
                .containsEntry(
                        CorporateTaxEngine.REFUSED, "corporations[0].dividendsReceived[2].partIVRefundedInTheSeries");
    }

    /**
     * Three groups from the model's 6,000-group surveys (2026-12-04), each a member given its statements' gain or loss
     * on disposal, receiving a dividend s. 55(2)(c) makes a gain, and it or its subsidiary winding up in the year: the
     * engine had added the deemed gain to the given figure (a winding-up's gains added to it left it equal to its
     * gains, so it was dropped, and the gains then had the deemed gain in them). The statements never have it, given or
     * not: lines 401 and 111 as given, the dividend in A in full and off on line 396 (T4012, Schedule 1: "certain items
     * included in income that are not taxable"), the gain on line 113 through Schedule 6.
     */
    @Test
    void aDeemedGainOffTheStatementsOfAWindUp() throws java.io.IOException {
        for (var name : List.of(
                "section-55-gain-own-wind-up-group.txt",
                "section-55-gain-own-wind-up-b-group.txt",
                "section-55-gain-winding-up-parent-group.txt")) {
            assertThat(differences(group(name))).as(name).isEmpty();
        }
    }

    /**
     * A survey's group (2026-12-04) whose C was a dollar apart before the deemed gain came off the statements on both
     * sides, its non-capital loss claimed (Schedule 4 line 130) then $79,029 apart: both agree once C does.
     */
    @Test
    void aDeemedGainsLossClaim() throws java.io.IOException {
        assertThat(differences(group("section-55-gain-non-capital-loss-claim-group.txt")))
                .isEmpty();
    }

    /**
     * A group from a comparison (seed -7587457394458405892, try 329 of 20,000): corporation-1's dividend to
     * corporation, its Part IV in respect of it its share of corporation-1's refund (s. 186(1)(b)), which
     * corporation-1's own non-capital loss claim moves, and so what s. 55(2) leaves a dividend. The engine read
     * corporation's income for its claim left out from the filing with corporation-1's claims at nil too ($974,906 on
     * line 300, $245,926 on line 320), so claimed $644,569, $1,551 past the $643,018 its income takes once
     * corporation-1 claims; both now claim $643,018 and carry $10,949.
     */
    @Test
    void aDeemedGainsLossClaimReadWithItsPayersClaims() throws java.io.IOException {
        var g = group("section-55-gain-payers-claims-group.txt");
        assertThat(differences(g)).isEmpty();
        assertThat(CorporateTaxEngine.compare(g).getFirst())
                .containsEntry("SCHEDULE_4.130", "643018.00")
                .containsEntry("OPENING.NON_CAPITAL_LOSSES", "10949.00");
    }

    /**
     * A group from a comparison (seed -3354406250172694303, try 1,314 of 20,000): corporation carries back $1,025 of
     * its non-capital loss (line 901) and $131 for Part IV (line 911), drawn within the $1,192 its year had before its
     * connected dividend's Part IV refunded in the series ($7,827.78) was drawn. That refund makes the dividend a gain
     * under s. 55(2), and the year then has no non-capital loss: s. 111(1)(a) and (3)(a) deduct only the loss year's
     * loss, so both sides refuse the carry-back. Kept as a refusal: the generator drew the carry-back before the refund
     * that moves its loss.
     */
    @Test
    void aCarryBackPastTheLossASection55GainLeaves() throws java.io.IOException {
        var g = group("section-55-gain-carry-back-past-the-loss-group.txt");
        assertThat(g.refusals()).containsExactly("corporations[0]." + PrecedingYearsModel.CARRY_BACK);
        assertThat(PrecedingYearsModel.nonCapitalLossLeft(g, 0)).isZero();
        assertThat(CorporateTaxEngine.compare(g).getFirst())
                .containsEntry(CorporateTaxEngine.REFUSED, "corporations[0]." + PrecedingYearsModel.CARRY_BACK);
    }

    /**
     * Where a whole-dollar line jump (Schedule 55 line 190 turning $1 at $202.50 of eligible dividends past a $200
     * GRIP) prevents any exact zero residual, OBCA s. 38(3) selects the payable cent ($202.49, leaving $0.31 before
     * tax rather than -$0.70 at $202.50).
     */
    @Test
    void payingItselfOutPicksThePayableCentOnARoundingOscillation() {
        var base = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2026-01-01"))
                .taxYearEnd(LocalDate.parse("2026-12-31"))
                .generalRateIncomePool(GripModel.Facts.builder()
                        .gripPrior(new BigDecimal("200"))
                        .build())
                .windUp(WindUpModel.Facts.builder()
                        .cash(new BigDecimal("202.80"))
                        .eligibleDividendDesignated(new BigDecimal("500"))
                        .build())
                .build();
        assertThat(CorporateTaxModel.payouts(base)).containsExactly(new BigDecimal("202.49"));
        var payable = base.toBuilder()
                .windUp(Objects.requireNonNull(base.windUp()).toBuilder()
                        .fundsDistributed(new BigDecimal("202.49"))
                        .build())
                .build();
        assertThat(CorporateTaxModel.undistributed(payable)).isGreaterThanOrEqualTo(BigDecimal.ZERO);
        var unpayable = base.toBuilder()
                .windUp(Objects.requireNonNull(base.windUp()).toBuilder()
                        .fundsDistributed(new BigDecimal("202.50"))
                        .build())
                .build();
        assertThat(CorporateTaxModel.undistributed(unpayable)).isNegative();
    }

    /**
     * A non-parent's {@code subsidiaryDistributions} entry does not make a s. 84(2) wind-up pass its policies in kind
     * under s. 88(1)(a)(iii): each policy still distributes at its fair market value (or cash surrender value when none
     * is given), offsetting negative cash (−$150,000 + $100,000 + $120,000 + $30,000 = $100,000).
     */
    @Test
    void nonParentDistributionDoesNotSuppressSection84PolicyDisposition() {
        var subsidiary = CorporateTaxCase.builder()
                .windUp(WindUpModel.Facts.builder()
                        .cash(new BigDecimal("-150000.00"))
                        .investments(new BigDecimal("100000.00"))
                        .investmentsCostBase(new BigDecimal("100000.00"))
                        .fundsDistributed(new BigDecimal("100000.00"))
                        .policies(List.of(
                                new WindUpModel.Policy(
                                        new BigDecimal("40000.00"),
                                        new BigDecimal("40000.00"),
                                        new BigDecimal("120000.00")),
                                new WindUpModel.Policy(new BigDecimal("30000.00"), new BigDecimal("30000.00"), null)))
                        .build())
                .build();
        var g = CorporateTaxGroup.builder()
                .members(List.of(CorporateTaxCase.builder().build(), subsidiary))
                .distribution(new CorporateTaxGroup.Distribution(0, 1, LocalDate.parse("2026-12-30")))
                .build();
        assertThat(differences(g)).isEmpty();
        assertThat(CorporateTaxEngine.compare(g).get(1)).containsEntry("WIND_UP.PAID_OUT", "100000.00");
    }

    /**
     * A subsidiary surrendering its policy for cash on the winding-up ({@code distributedOnWindingUp}) already counts
     * the policy's cash surrender value in {@code fundsDistributed}; s. 88(1)(d)(i) does not count its adjusted cost
     * basis again beside it in the bump room (s. 88(1)(d)(iii): $150,000 − $10,000 − $100,000 = $40,000).
     */
    @Test
    void surrenderedPolicyNotDoubleCountedInSharesBumpRoom() {
        var c = CorporateTaxCase.builder()
                .windUp(WindUpModel.Facts.builder()
                        .distributedOnWindingUp(true)
                        .shareClasses(List.of(WindUpModel.ShareClass.builder()
                                .id("common")
                                .paidUpCapital(BigDecimal.ZERO)
                                .issuedShares(new BigDecimal("100"))
                                .build()))
                        .shareholders(List.of(WindUpModel.Holder.builder()
                                .id("holder-0")
                                .holdings(List.of(WindUpModel.Holding.builder()
                                        .shareClass("common")
                                        .shares(new BigDecimal("100"))
                                        .adjustedCostBase(new BigDecimal("150000.00"))
                                        .build()))
                                .build()))
                        .sharesDistributed(List.of(WindUpModel.InKind.builder()
                                .corporation("held-0")
                                .shares(new BigDecimal("10"))
                                .adjustedCostBase(new BigDecimal("100000.00"))
                                .fairMarketValue(new BigDecimal("120000.00"))
                                .fairMarketValueAtControl(new BigDecimal("150000.00"))
                                .costAmountAtControl(new BigDecimal("50000.00"))
                                .bumpDesignated(new BigDecimal("40000.00"))
                                .build()))
                        .policies(List.of(new WindUpModel.Policy(
                                new BigDecimal("10000.00"), new BigDecimal("10000.00"), new BigDecimal("50000.00"))))
                        .build())
                .build();
        var g = CorporateTaxGroup.builder().members(List.of(c)).build();
        assertThat(differences(g)).isEmpty();
        assertThat(CorporateTaxEngine.compare(g).getFirst())
                .containsEntry("WIND_UP.PAID_OUT", "10000.00")
                .containsEntry("WIND_UP.HOLDER.0.SHARES_RECEIVED.held-0.COST", "140000.00");
    }

    private CorporateTaxGroup group(String name) throws java.io.IOException {
        return CorporateTaxRequests.fitted(com.jagsits.financial.common.specification.RecordText.read(
                new String(
                                Objects.requireNonNull(getClass().getResourceAsStream(name))
                                        .readAllBytes(),
                                java.nio.charset.StandardCharsets.UTF_8)
                        .strip(),
                CorporateTaxGroup.class));
    }

    private static CorporateTaxCase yearEnding(WindUpModel.Facts windUp) {
        return CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-01-01"))
                .taxYearEnd(LocalDate.parse("2027-12-31"))
                .windUp(windUp)
                .build();
    }

    private static Map<String, String> engine(CorporateTaxCase c) {
        return CorporateTaxEngine.compare(
                        CorporateTaxGroup.builder().members(List.of(c)).build())
                .getFirst();
    }

    private static Map<String, String> modelOf(CorporateTaxCase c) {
        var lines = new LinkedHashMap<>(CorporateTaxModel.lines(CorporateTaxModel.file(c)));
        WindUpModel.holderFigures(CorporateTaxModel.file(c).windUp())
                .forEach((key, amount) ->
                        lines.put(key, key.endsWith(".SHARES") ? WindUpModel.shares(amount) : Amounts.cents(amount)));
        return lines;
    }
}
