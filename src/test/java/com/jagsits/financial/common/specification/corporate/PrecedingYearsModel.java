package com.jagsits.financial.common.specification.corporate;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Reassessing up to three preceding taxation years for non-capital and net capital losses carried back from the loss
 * year, and carrying their consequences forward through the intervening years into the loss year, worked from the law
 * independently of the engine. Every line is given (the carry-back's choice, {@code MOST_TAX_A_DOLLAR_FIRST}, is the
 * engine's alone to test: docs/testing.md, A calculator, complete, (10)).
 *
 * <p>Sources (read 2026-11-26 and 2026-11-27, src/test/resources/law/ita-2026-11-29.txt; T2 Schedule 4, 2025,
 * src/test/resources/forms/t2-schedule-4-2025.txt, lines 901 to 903 and 951 to 953): ITA s. 111(1)(a) and (b)
 * (carry-back to the three preceding taxation years, "such portion as the taxpayer may claim"), s. 111(3)(b)(i) and (ii)
 * (earlier years' deductible non-capital and net capital losses exhausted first), s. 111(8) "non-capital loss" and "net
 * capital loss", s. 152(6)(c) and (4.3) (reassessment of the loss-deduction year and consequential reassessment of
 * subsequent years), s. 129(1)(a) and (4) (ERDTOH and NERDTOH, each "the amount, if any, by which" the opening less the
 * preceding year's refund), s. 186(1)(b) (connected holder's Part IV tax moving with the payer's dividend refund), s.
 * 89(1) "general rate income pool" A (before specified future tax consequences) and B (Schedule 53 Part 2 in the loss
 * year), and s. 248(1) "specified future tax consequence". s. 161(7) (the carry-back not reducing interest on the
 * earlier year's tax before the loss year's return) is not modelled: the reassessment's interest isn't a figure here.
 *
 * <p>Facts the law asks that the request can't express: the loss year's Part IV carry-back (s. 186(1)(c), lines 911 to
 * 913) to a preceding year, refused beside {@code precedingYears}; interest on the reassessed years (s. 161(7), 164(5)).
 */
public final class PrecedingYearsModel {

    public static final String CARRY_BACK = "claims.carryBack";

    public static final String FUTURE_TAX_CONSEQUENCES = "futureTaxConsequences";

    public static final String CAPITAL_LOSS_TO_FIRST_YEAR = "claims.carryBack.capitalLossToFirstYear";

    public static final String CAPITAL_LOSS_TO_SECOND_YEAR = "claims.carryBack.capitalLossToSecondYear";

    public static final String CAPITAL_LOSS_TO_THIRD_YEAR = "claims.carryBack.capitalLossToThirdYear";

    public static final String NET_CAPITAL_LOSS_TO_FIRST_YEAR = "claims.carryBack.netCapitalLossToFirstYear";

    public static final String NET_CAPITAL_LOSS_TO_SECOND_YEAR = "claims.carryBack.netCapitalLossToSecondYear";

    public static final String NET_CAPITAL_LOSS_TO_THIRD_YEAR = "claims.carryBack.netCapitalLossToThirdYear";

    public static final String NON_CAPITAL_LOSS_TO_FIRST_YEAR = "claims.carryBack.nonCapitalLossToFirstYear";

    public static final String NON_CAPITAL_LOSS_TO_SECOND_YEAR = "claims.carryBack.nonCapitalLossToSecondYear";

    public static final String NON_CAPITAL_LOSS_TO_THIRD_YEAR = "claims.carryBack.nonCapitalLossToThirdYear";

    public static final String PART_IV_TO_FIRST_YEAR = "claims.carryBack.nonCapitalLossForPartIVToFirstYear";

    public static final String PART_IV_TO_SECOND_YEAR = "claims.carryBack.nonCapitalLossForPartIVToSecondYear";

    public static final String PART_IV_TO_THIRD_YEAR = "claims.carryBack.nonCapitalLossForPartIVToThirdYear";

    private static final List<String> NON_CAPITAL_TO_YEAR =
            List.of(NON_CAPITAL_LOSS_TO_FIRST_YEAR, NON_CAPITAL_LOSS_TO_SECOND_YEAR, NON_CAPITAL_LOSS_TO_THIRD_YEAR);

    private static final List<String> PART_IV_TO_YEAR =
            List.of(PART_IV_TO_FIRST_YEAR, PART_IV_TO_SECOND_YEAR, PART_IV_TO_THIRD_YEAR);

    private static final List<String> CAPITAL_TO_YEAR =
            List.of(CAPITAL_LOSS_TO_FIRST_YEAR, CAPITAL_LOSS_TO_SECOND_YEAR, CAPITAL_LOSS_TO_THIRD_YEAR);

    private static final List<String> NET_CAPITAL_TO_YEAR =
            List.of(NET_CAPITAL_LOSS_TO_FIRST_YEAR, NET_CAPITAL_LOSS_TO_SECOND_YEAR, NET_CAPITAL_LOSS_TO_THIRD_YEAR);

    private static final GripModel.PriorYear ZERO_PRIOR_YEAR = GripModel.PriorYear.builder()
            .taxableIncomeBefore(BigDecimal.ZERO)
            .smallBusinessIncomeBefore(BigDecimal.ZERO)
            .aggregateInvestmentIncomeBefore(BigDecimal.ZERO)
            .taxableIncomeAfter(BigDecimal.ZERO)
            .smallBusinessIncomeAfter(BigDecimal.ZERO)
            .aggregateInvestmentIncomeAfter(BigDecimal.ZERO)
            .build();

    private PrecedingYearsModel() {}

    /**
     * A preceding year reassessed: its calendar year, each reassessed member's notice by member index and each member's
     * own taxation year the entry holds, by its last day.
     */
    @Builder(toBuilder = true)
    public record ReassessedYear(
            int year, Map<Integer, ReassessmentModel.Lines> members, Map<Integer, java.time.LocalDate> yearEnds) {
        public ReassessedYear {
            members = unmodifiableMap(new LinkedHashMap<>(members));
            yearEnds = yearEnds == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(yearEnds));
        }
    }

    /**
     * The loss year's filed returns together with its reassessed preceding years (latest year first) and the loss year
     * group as adjusted before filing.
     */
    @Builder(toBuilder = true)
    public record Filed(List<T2> returns, List<ReassessedYear> precedingYears, CorporateTaxGroup adjustedLossYear) {
        public Filed {
            returns = List.copyOf(returns);
            precedingYears = List.copyOf(precedingYears);
            requireNonNull(adjustedLossYear);
        }
    }

    /**
     * What a preceding year gets carried back from a member: its capital loss in full, its non-capital loss (s.
     * 111(1)(a)), and its non-capital loss for Part IV tax (s. 186(1)(d)(i)).
     */
    private record Carried(BigDecimal capitalFull, BigDecimal nonCapital, BigDecimal nonCapitalForPartIV) {
        Carried {
            requireNonNull(capitalFull);
            requireNonNull(nonCapital);
            requireNonNull(nonCapitalForPartIV);
        }

        boolean hasTaxableIncomeCarryBack() {
            return capitalFull.signum() > 0 || nonCapital.signum() > 0;
        }
    }

    @Builder(toBuilder = true)
    private record PoolsChange(BigDecimal erdtoh, BigDecimal nerdtoh, BigDecimal grip) {
        PoolsChange {
            requireNonNull(erdtoh);
            requireNonNull(nerdtoh);
            requireNonNull(grip);
        }

        boolean isNonZero() {
            return erdtoh.signum() != 0 || nerdtoh.signum() != 0 || grip.signum() != 0;
        }
    }

    /**
     * Preceding-year carry-back refusals by member index: carrying back to a year the member did not file in, carrying
     * back past what Schedule 4 grants of the year's own loss (line 210 in full, or the non-capital loss left after the
     * year's own claims) and of a subsidiary's deemed of the year, in the convention's order (Schedule4.requested),
     * where the model without preceding years cuts (both {@link #CARRY_BACK}), a Part IV carry-back (lines 911 to 913,
     * which the request can't take to a preceding year), or supplying {@code generalRateIncomePool.priorYears} beside
     * {@code precedingYears}. The loss is the year's as filed with its preceding years reassessed (s. 152(6)): a
     * payer's carry-back moves its refund, and so the recipient's Part IV (s. 186(1)(b)) and s. 55(2) gain.
     */
    public static Map<Integer, List<String>> refusalsByMember(CorporateTaxGroup group) {
        if (group.precedingYears().isEmpty()) {
            return Map.of();
        }
        var matched = matched(group);
        CorporateTaxGroup ownGroup = withoutPrecedingYears(group);
        var byMember = new LinkedHashMap<Integer, List<String>>();
        matched.refused().forEach((m, fields) -> byMember.put(m, new ArrayList<>(fields)));
        var totals = new BigDecimal[group.members().size()];
        var nonCapitalTotals = new BigDecimal[group.members().size()];
        boolean anyCarryBack = false;
        for (int m = 0; m < group.members().size(); m++) {
            var memberRefusals = byMember.getOrDefault(m, new ArrayList<>());
            CorporateTaxCase c = group.members().get(m);
            if (!c.generalRateIncomePool().priorYears().isEmpty()) {
                memberRefusals.add(FUTURE_TAX_CONSEQUENCES);
            }
            var losses = c.losses();
            BigDecimal totalFull = BigDecimal.ZERO;
            BigDecimal totalNonCapital = BigDecimal.ZERO;
            for (int offset = 0; offset < CorporateTaxLaw.CARRY_BACK_YEARS; offset++) {
                boolean filed = matched.held(m, offset) != null;
                BigDecimal forPartIV = Amounts.line(atOffset(losses.nonCapitalCarryBackForPartIV(), offset));
                BigDecimal fullInput = atOffset(losses.capitalCarryBack(), offset);
                BigDecimal netInput = atOffset(losses.netCapitalCarryBack(), offset);
                BigDecimal nonCapital = nonCapitalCarryBack(losses, offset);
                if (!filed) {
                    if (fullInput.signum() > 0) {
                        memberRefusals.add(CAPITAL_TO_YEAR.get(offset));
                    }
                    if (netInput.signum() > 0) {
                        memberRefusals.add(NET_CAPITAL_TO_YEAR.get(offset));
                    }
                    if (nonCapital.signum() > 0) {
                        memberRefusals.add(NON_CAPITAL_TO_YEAR.get(offset));
                    }
                    if (forPartIV.signum() > 0) {
                        memberRefusals.add(PART_IV_TO_YEAR.get(offset));
                    }
                }
                totalFull = totalFull.add(capitalCarryBackFull(losses, offset));
                totalNonCapital = totalNonCapital.add(nonCapital).add(forPartIV);
            }
            totals[m] = totalFull;
            nonCapitalTotals[m] = totalNonCapital;
            if (totalFull.signum() > 0 || totalNonCapital.signum() > 0) {
                anyCarryBack = true;
            }
            if (!memberRefusals.isEmpty()) {
                byMember.put(m, memberRefusals);
            }
        }
        if (anyCarryBack) {
            // Where every year carried to is filed and priorYears is empty, Schedule 4 as filed after the carry-backs;
            // else the year's alone.
            boolean reassessed = byMember.isEmpty();
            List<T2> returns = reassessed ? file(group).returns() : ownGroup.fileOwnYear();
            for (int m = 0; m < group.members().size(); m++) {
                var s4 = returns.get(m).schedule4();
                if (nonCapitalTotals[m].signum() > 0
                        && s4.nonCapitalCarryBackCut()
                                        .add(s4.partIVCarryBackCut())
                                        .signum()
                                > 0) {
                    byMember.computeIfAbsent(m, ignored -> new ArrayList<>()).add(CARRY_BACK);
                }
                if (totals[m].signum() <= 0) {
                    continue;
                }
                BigDecimal loss = reassessed ? s4.capitalCurrentYear() : currentYearCapitalLoss(ownGroup.member(m));
                BigDecimal granted = Amounts.sum(Schedule4.capitalCarryBackGranted(ownGroup.member(m), loss));
                if (totals[m].compareTo(granted) > 0) {
                    byMember.computeIfAbsent(m, ignored -> new ArrayList<>()).add(CARRY_BACK);
                }
            }
        }
        var result = new LinkedHashMap<Integer, List<String>>();
        byMember.forEach((m, list) -> result.put(m, list.stream().distinct().toList()));
        return unmodifiableMap(result);
    }

    /** Flat list of preceding-year carry-back refusals across all members of {@code group}. */
    public static List<String> refusals(CorporateTaxGroup group) {
        return refusalsByMember(group).entrySet().stream()
                .flatMap(e -> e.getValue().stream()
                        .map(field -> field.startsWith("precedingYears[") || field.startsWith("corporations[")
                                ? field
                                : "corporations[" + e.getKey() + "]." + field))
                .toList();
    }

    /**
     * Reassess any preceding years affected by losses carried back from {@code group}, cascade RDTOH changes
     * chronologically forward into the loss year, populate Schedule 53 Part 2 and adjust wind-up cash for net tax
     * changes, and file the adjusted loss year.
     */
    public static Filed file(CorporateTaxGroup group) {
        CorporateTaxGroup ownGroup = withoutPrecedingYears(group);
        if (group.precedingYears().isEmpty()) {
            return Filed.builder()
                    .returns(ownGroup.fileOwnYear())
                    .precedingYears(List.of())
                    .adjustedLossYear(ownGroup)
                    .build();
        }
        var matched = matched(group);
        // Each entry in the order its years end, the earliest first: the reassessments run forward from it.
        List<Integer> sorted = java.util.stream.IntStream.range(
                        0, group.precedingYears().size())
                .boxed()
                .sorted(Comparator.comparing(p -> lastDay(group.precedingYears().get(p))))
                .toList();

        // Collect positive carry-backs (capital in full, non-capital, each in dollars) targeting years in which each
        // member filed.
        Map<Integer, Map<Integer, Carried>> carryBacksByYear = new LinkedHashMap<>();
        for (int m = 0; m < group.members().size(); m++) {
            var losses = group.members().get(m).losses();
            for (int offset = 0; offset < CorporateTaxLaw.CARRY_BACK_YEARS; offset++) {
                BigDecimal full = capitalCarryBackFull(losses, offset);
                BigDecimal nonCapital = nonCapitalCarryBack(losses, offset);
                BigDecimal forPartIV = Amounts.line(atOffset(losses.nonCapitalCarryBackForPartIV(), offset));
                if (full.signum() <= 0 && nonCapital.signum() <= 0 && forPartIV.signum() <= 0) {
                    continue;
                }
                Integer py = matched.held(m, offset);
                if (py != null) {
                    carryBacksByYear
                            .computeIfAbsent(py, ignored -> new LinkedHashMap<>())
                            .put(m, new Carried(full, nonCapital, forPartIV));
                }
            }
        }
        if (carryBacksByYear.isEmpty()) {
            return Filed.builder()
                    .returns(ownGroup.fileOwnYear())
                    .precedingYears(List.of())
                    .adjustedLossYear(ownGroup)
                    .build();
        }

        Map<Integer, PoolsChange> opening = new LinkedHashMap<>();
        Map<Integer, BigDecimal> taxChange = new LinkedHashMap<>();
        Map<Integer, Map<Integer, GripModel.PriorYear>> gripByMemberAndOffset = new LinkedHashMap<>();
        var reassessedYears = new ArrayList<ReassessedYear>();

        for (int entry : sorted) {
            CorporateTaxGroup py = group.precedingYears().get(entry);
            Map<Integer, Carried> yearCarryBacks = carryBacksByYear.getOrDefault(entry, Map.of());
            boolean hasIncomingRdtoh = hasIncomingFor(opening, py.members().size());
            if (yearCarryBacks.isEmpty() && !hasIncomingRdtoh) {
                continue;
            }

            List<T2> before = py.fileOwnYear();
            CorporateTaxGroup reworked = reworkYear(py, before, opening, yearCarryBacks);
            List<T2> after = reworked.fileOwnYear();

            // Preserve pending RDTOH changes for members that did not file in year y (s. 129(4)).
            var nextOpening = new LinkedHashMap<>(opening);
            var yearNotices = new LinkedHashMap<Integer, ReassessmentModel.Lines>();
            for (int m = 0; m < py.members().size(); m++) {
                ReassessmentModel.Lines lines = after.get(m).reassessment();
                taxChange.merge(m, lines.balance(), BigDecimal::add);
                PoolsChange delta = PoolsChange.builder()
                        .erdtoh(lines.erdtoh().subtract(lines.refundFromErdtoh()))
                        .nerdtoh(lines.nerdtoh().subtract(lines.refundFromNerdtoh()))
                        .grip(lines.gripAfterDividends())
                        .build();
                if (delta.isNonZero()) {
                    nextOpening.put(m, delta);
                } else {
                    nextOpening.remove(m);
                }
                boolean receivedCarryBack = yearCarryBacks.containsKey(m);
                boolean receivedTaxableCarryBack =
                        receivedCarryBack && yearCarryBacks.get(m).hasTaxableIncomeCarryBack();
                // A member the year's rework moves is reported: its balance, its RDTOH as next year opens with
                // it, or its GRIP (a holder's s. 55(2) gain moving with its payer's refund, s. 186(1)(b), (5)(f)).
                if (lines.balance().signum() != 0
                        || delta.isNonZero()
                        || lines.grip().signum() != 0
                        || receivedCarryBack) {
                    yearNotices.put(m, lines);
                }
                Integer offset = matched.offset(m, entry);
                if (receivedTaxableCarryBack && offset != null) {
                    gripByMemberAndOffset
                            .computeIfAbsent(m, ignored -> new LinkedHashMap<>())
                            .put(offset, priorYearRow(before.get(m), after.get(m)));
                }
            }
            if (!yearNotices.isEmpty()) {
                var yearEnds = new LinkedHashMap<Integer, java.time.LocalDate>();
                yearNotices
                        .keySet()
                        .forEach(m -> yearEnds.put(m, py.members().get(m).taxYearEnd()));
                reassessedYears.add(ReassessedYear.builder()
                        .year(lastDay(py).getYear())
                        .members(yearNotices)
                        .yearEnds(yearEnds)
                        .build());
            }
            opening = nextOpening;
        }

        Collections.reverse(reassessedYears);
        CorporateTaxGroup adjusted = adjustLossYear(ownGroup, opening, taxChange, gripByMemberAndOffset);
        return Filed.builder()
                .returns(adjusted.fileOwnYear())
                .precedingYears(reassessedYears)
                .adjustedLossYear(adjusted)
                .build();
    }

    private static CorporateTaxGroup reworkYear(
            CorporateTaxGroup py,
            List<T2> before,
            Map<Integer, PoolsChange> opening,
            Map<Integer, Carried> carryBacks) {
        var reworkedMembers = new ArrayList<CorporateTaxCase>(py.members().size());
        boolean anyCarryBack = false;
        for (int m = 0; m < py.members().size(); m++) {
            CorporateTaxCase c = py.members().get(m);
            PoolsChange delta = opening.get(m);
            if (delta != null && delta.isNonZero()) {
                c = shiftOpeningPools(c, delta);
            }
            Carried carried = carryBacks.get(m);
            if (carried != null && carried.capitalFull().signum() > 0) {
                c = applyCarryBack(c, before.get(m), carried.capitalFull());
            }
            if (carried != null && carried.nonCapital().signum() > 0) {
                c = applyNonCapitalCarryBack(c, before.get(m), carried.nonCapital());
            }
            if (carried != null && carried.nonCapitalForPartIV().signum() > 0) {
                c = c.toBuilder()
                        .losses(c.losses().toBuilder()
                                .nonCapitalLossesCarriedBackForPartIV(c.losses()
                                        .nonCapitalLossesCarriedBackForPartIV()
                                        .add(carried.nonCapitalForPartIV()))
                                .build())
                        .build();
            }
            if ((c.losses().nonCapitalLossesCarriedBack().signum() > 0
                            || c.losses().capitalLossesCarriedBack().signum() > 0)
                    && c.losses().claimsBefore() == null) {
                anyCarryBack = true;
            }
            c = c.toBuilder()
                    .asAssessed(ReassessmentModel.AsAssessed.of(before.get(m)))
                    .build();
            reworkedMembers.add(c);
        }
        if (anyCarryBack) {
            List<T2> beforeCarryBacks = withoutAnyCarryBacks(py).fileOwnYear();
            for (int m = 0; m < reworkedMembers.size(); m++) {
                CorporateTaxCase c = reworkedMembers.get(m);
                if ((c.losses().nonCapitalLossesCarriedBack().signum() > 0
                                || c.losses().capitalLossesCarriedBack().signum() > 0)
                        && c.losses().claimsBefore() == null) {
                    T2 clean = beforeCarryBacks.get(m);
                    var claimsBefore = CorporateTaxCase.ClaimsBefore.builder()
                            .donations(clean.schedule2().applied())
                            .nonCapitalLosses(clean.schedule4().nonCapitalApplied())
                            .capitalLosses(clean.schedule4().capitalApplied())
                            .build();
                    reworkedMembers.set(
                            m,
                            c.toBuilder()
                                    .losses(c.losses().toBuilder()
                                            .claimsBefore(claimsBefore)
                                            .build())
                                    .build());
                }
            }
        }
        return py.toBuilder().members(reworkedMembers).build();
    }

    /**
     * Strip all losses carried back to {@code py} (and clear {@code claimsBefore} and {@code asAssessed}) so filing it
     * yields each member's claims before specified future tax consequences (s. 89(1) "general rate income pool" A).
     */
    private static CorporateTaxGroup withoutAnyCarryBacks(CorporateTaxGroup py) {
        var cleaned = new ArrayList<CorporateTaxCase>(py.members().size());
        for (CorporateTaxCase c : py.members()) {
            var losses = c.losses();
            var lossesBuilder = losses.toBuilder()
                    .nonCapitalLossesCarriedBack(BigDecimal.ZERO)
                    .capitalLossesCarriedBack(BigDecimal.ZERO)
                    .claimsBefore(null);
            var gifts = c.gifts();
            if (losses.nonCapitalLossesCarriedBack().signum() > 0
                    || losses.capitalLossesCarriedBack().signum() > 0) {
                lossesBuilder
                        .nonCapitalLosses(
                                Vintages.takeNewest(losses.nonCapitalLosses(), losses.nonCapitalLossesCarriedBack()))
                        .capitalLosses(losses.capitalLosses().subtract(losses.capitalLossesCarriedBack()));
                var claims = losses.claimsBefore();
                if (claims != null) {
                    lossesBuilder
                            .nonCapitalLossClaim(claims.nonCapitalLosses())
                            .capitalLossClaim(claims.capitalLosses());
                    gifts = gifts.toBuilder().claim(claims.donations()).build();
                }
            }
            cleaned.add(c.toBuilder()
                    .losses(lossesBuilder.build())
                    .gifts(gifts)
                    .asAssessed(null)
                    .build());
        }
        return py.toBuilder().members(cleaned).build();
    }

    /**
     * s. 111(1)(b), (3)(b)(ii): add the full capital loss carried back to opening capital losses and carried-back
     * capital losses; when the preceding year fixed an explicit {@code capitalLossClaim}, raise it by {@code full} only
     * if earlier-year deductible net capital losses were already exhausted.
     */
    private static CorporateTaxCase applyCarryBack(CorporateTaxCase c, T2 before, BigDecimal full) {
        var losses = c.losses();
        var updated = losses.toBuilder()
                .capitalLosses(losses.capitalLosses().add(full))
                .capitalLossesCarriedBack(losses.capitalLossesCarriedBack().add(full));
        BigDecimal explicitClaim = losses.capitalLossClaim();
        if (explicitClaim != null && earlierNetCapitalLossesExhausted(c, before)) {
            updated.capitalLossClaim(explicitClaim.add(full));
        }
        return c.toBuilder().losses(updated.build()).build();
    }

    /**
     * s. 111(1)(a), (3)(b)(i): add the non-capital loss carried back to the year's losses, the newest of them, and to
     * carried-back non-capital losses; when the preceding year fixed an explicit {@code nonCapitalLossClaim}, raise it
     * by {@code amount} only if the deductible non-capital losses of the years before it (lines 102 and 105) were
     * already deducted. The raised claim is deducted whole, past a taxable income already nil: s. 111(1)(a) deducts
     * "such portion as the taxpayer may claim", with no limit at the year's income (s. 111(3)(a) limits it by what
     * other years deducted, s. 111(8) E keeps it from making a loss).
     */
    private static CorporateTaxCase applyNonCapitalCarryBack(CorporateTaxCase c, T2 before, BigDecimal amount) {
        var losses = c.losses();
        var pool = new ArrayList<>(losses.nonCapitalLosses());
        pool.add(CorporateTaxCase.ByYear.builder().yearsBefore(1).amount(amount).build());
        var updated = losses.toBuilder()
                .nonCapitalLosses(pool)
                .nonCapitalLossesCarriedBack(
                        losses.nonCapitalLossesCarriedBack().add(amount));
        BigDecimal explicitClaim = losses.nonCapitalLossClaim();
        if (explicitClaim != null && earlierNonCapitalLossesExhausted(before)) {
            updated.nonCapitalLossClaim(explicitClaim.add(amount));
        }
        return c.toBuilder().losses(updated.build()).build();
    }

    private static boolean earlierNonCapitalLossesExhausted(T2 before) {
        BigDecimal deductible = before.schedule4()
                .nonCapitalBeginning()
                .add(before.schedule4().nonCapitalTransferred())
                .subtract(before.schedule4().nonCapitalDeemedOfTheYear());
        return before.taxableIncome().nonCapitalLosses().compareTo(deductible) >= 0;
    }

    /**
     * What's left of the year's own non-capital loss after its claims (Schedule4: line 130 and line 135, which draws on
     * the year's own loss and the earlier ones, not a later year's carried back to it), the most of it lines 901 to 913
     * can carry back.
     */
    public static BigDecimal nonCapitalLossLeft(CorporateTaxGroup group, int m) {
        return nonCapitalLossLeft(withoutPrecedingYears(group).fileOwnYear().get(m));
    }

    private static BigDecimal nonCapitalLossLeft(T2 t2) {
        return t2.schedule4().nonCapitalOwnLossLeft();
    }

    private static BigDecimal nonCapitalCarryBack(CorporateTaxCase.Losses losses, int offset) {
        return Amounts.line(atOffset(losses.nonCapitalCarryBack(), offset));
    }

    /** Line 332 took all the earlier balances could give it, each at the year's fraction (NetCapitalLosses). */
    private static boolean earlierNetCapitalLossesExhausted(CorporateTaxCase c, T2 before) {
        BigDecimal netCarriedIn = Amounts.line(NetCapitalLosses.deductible(c));
        BigDecimal deductible = netCarriedIn.min(before.schedule6().taxableCapitalGains());
        return before.taxableIncome().netCapitalLosses().compareTo(deductible) >= 0;
    }

    /**
     * s. 129(4), s. 89(1): shift opening ERDTOH / NERDTOH by {@code delta} so starting RDTOH ({@code prior -
     * refundPrior + delta}) never falls below nil, leaving {@code refundPrior} unchanged, and shift opening GRIP
     * (signed) by any non-s. 161(7)(a) change (such as a connected payer's carry-back changing Part IV and s. 55(2)
     * gains).
     */
    private static CorporateTaxCase shiftOpeningPools(CorporateTaxCase c, PoolsChange delta) {
        var inv = c.investmentIncome();
        var updated = inv.toBuilder();
        if (delta.erdtoh().signum() != 0) {
            BigDecimal starting =
                    inv.erdtohPrior().subtract(inv.eligibleRefundPrior()).add(delta.erdtoh());
            updated.erdtohPrior(Amounts.nil(starting).add(inv.eligibleRefundPrior()));
        }
        if (delta.nerdtoh().signum() != 0) {
            BigDecimal starting =
                    inv.nerdtohPrior().subtract(inv.nonEligibleRefundPrior()).add(delta.nerdtoh());
            updated.nerdtohPrior(Amounts.nil(starting).add(inv.nonEligibleRefundPrior()));
        }
        var result = c.toBuilder().investmentIncome(updated.build());
        if (delta.grip().signum() != 0) {
            var grip = c.generalRateIncomePool();
            result.generalRateIncomePool(grip.toBuilder()
                    .gripPrior(grip.gripPrior().add(delta.grip()))
                    .build());
        }
        return result.build();
    }

    private static CorporateTaxGroup adjustLossYear(
            CorporateTaxGroup lossGroup,
            Map<Integer, PoolsChange> opening,
            Map<Integer, BigDecimal> taxChange,
            Map<Integer, Map<Integer, GripModel.PriorYear>> gripByMemberAndOffset) {
        var adjustedMembers =
                new ArrayList<CorporateTaxCase>(lossGroup.members().size());
        for (int m = 0; m < lossGroup.members().size(); m++) {
            CorporateTaxCase c = lossGroup.members().get(m);
            PoolsChange delta = opening.get(m);
            if (delta != null && delta.isNonZero()) {
                c = shiftOpeningPools(c, delta);
            }
            Map<Integer, GripModel.PriorYear> byOffset = gripByMemberAndOffset.get(m);
            if (byOffset != null && !byOffset.isEmpty()) {
                c = c.toBuilder()
                        .generalRateIncomePool(c.generalRateIncomePool().toBuilder()
                                .priorYears(orderedPriorYears(byOffset))
                                .build())
                        .build();
            }
            BigDecimal memberTaxChange = taxChange.getOrDefault(m, BigDecimal.ZERO);
            var windUp = c.windUp();
            if (windUp != null && memberTaxChange.signum() != 0) {
                c = c.toBuilder()
                        .windUp(windUp.toBuilder()
                                .cash(windUp.cash().subtract(memberTaxChange))
                                .build())
                        .build();
            }
            adjustedMembers.add(c);
        }
        return lossGroup.toBuilder().members(adjustedMembers).build();
    }

    /**
     * Schedule 53 Part 2 slots: index 0 is line 500 (1st previous year), index 1 is line 520 (2nd), index 2 is line 540
     * (3rd); earlier unused slots are filled with zeros so each row lands on its own line.
     */
    private static List<GripModel.PriorYear> orderedPriorYears(Map<Integer, GripModel.PriorYear> byOffset) {
        int maxOffset =
                byOffset.keySet().stream().mapToInt(Integer::intValue).max().orElse(-1);
        var rows = new ArrayList<GripModel.PriorYear>(maxOffset + 1);
        for (int offset = 0; offset <= maxOffset; offset++) {
            rows.add(byOffset.getOrDefault(offset, ZERO_PRIOR_YEAR));
        }
        return rows;
    }

    private static GripModel.PriorYear priorYearRow(T2 before, T2 after) {
        return GripModel.PriorYear.builder()
                .taxableIncomeBefore(before.taxableIncome().taxableIncome())
                .smallBusinessIncomeBefore(before.smallBusinessDeduction().least())
                .aggregateInvestmentIncomeBefore(before.schedule7().aggregateInvestmentIncome())
                .taxableIncomeAfter(after.taxableIncome().taxableIncome())
                .smallBusinessIncomeAfter(after.smallBusinessDeduction().least())
                .aggregateInvestmentIncomeAfter(after.schedule7().aggregateInvestmentIncome())
                .build();
    }

    private static BigDecimal currentYearCapitalLoss(CorporateTaxCase c) {
        return c.windUp() == null
                // After s. 55(2)(c)'s gain, "for the year in which the dividend was received".
                ? Schedule6.of(SafeIncomeModel.applied(c)).totalCapitalLosses()
                : CorporateTaxModel.file(c).schedule4().capitalCurrentYear();
    }

    private static BigDecimal capitalCarryBackFull(CorporateTaxCase.Losses losses, int offset) {
        BigDecimal net = atOffset(losses.netCapitalCarryBack(), offset);
        return net.signum() > 0
                ? Amounts.line(net.divide(CorporateTaxLaw.INCLUSION_RATE, Amounts.MC))
                : Amounts.line(atOffset(losses.capitalCarryBack(), offset));
    }

    private static BigDecimal atOffset(List<BigDecimal> values, int offset) {
        return offset < values.size() ? values.get(offset) : BigDecimal.ZERO;
    }

    private static boolean hasIncomingFor(Map<Integer, PoolsChange> opening, int memberCount) {
        for (int m = 0; m < memberCount; m++) {
            @Nullable PoolsChange delta = opening.get(m);
            if (delta != null && delta.isNonZero()) {
                return true;
            }
        }
        return false;
    }

    private static CorporateTaxGroup withoutPrecedingYears(CorporateTaxGroup group) {
        return group.precedingYears().isEmpty()
                ? group
                : group.toBuilder().precedingYears(List.of()).build();
    }

    /** An entry's last day: its first corporation's year end. */
    private static java.time.LocalDate lastDay(CorporateTaxGroup py) {
        return py.members().getFirst().taxYearEnd();
    }

    /** Where an entry's corporation is refused: its year none of the three before, or a year already held. */
    public static String yearRefused(int entry, int member) {
        return "precedingYears[" + entry + "].corporations[" + member + "].taxYearEnd";
    }

    /**
     * Each member's preceding years the entries hold, by which of its three previous taxation years each is: the n-th
     * the one ending the day before the (n−1)-th starts, the first ending the day before this year's (s. 111(1)(a), (b),
     * s. 186(1)(d): "the 3 taxation years immediately preceding"; Schedule 4 lines 901 to 953), by its own year ends
     * (TaxationYears), whatever calendar year each ends in; an entry holding a member's year that is none of them, or
     * one a former entry holds, refused at it.
     */
    public record Matched(Map<Integer, Map<Integer, Integer>> byMember, Map<Integer, List<String>> refused) {

        /** The entry holding the member's {@code offset}+1-th year before. */
        @Nullable
        public Integer held(int member, int offset) {
            return byMember.getOrDefault(member, Map.of()).get(offset);
        }

        /** Which of the member's years before the entry holds, 0 the first; none: it holds none of them. */
        @Nullable
        public Integer offset(int member, int entry) {
            for (var e : byMember.getOrDefault(member, Map.of()).entrySet()) {
                if (e.getValue() == entry) {
                    return e.getKey();
                }
            }
            return null;
        }
    }

    public static Matched matched(CorporateTaxGroup group) {
        var byMember = new LinkedHashMap<Integer, Map<Integer, Integer>>();
        var refused = new LinkedHashMap<Integer, List<String>>();
        for (int p = 0; p < group.precedingYears().size(); p++) {
            var py = group.precedingYears().get(p);
            for (int m = 0; m < Math.min(py.members().size(), group.members().size()); m++) {
                var ends = TaxationYears.ends(group.members().get(m), CorporateTaxLaw.CARRY_BACK_YEARS);
                int offset = ends.indexOf(py.members().get(m).taxYearEnd());
                var held = byMember.computeIfAbsent(m, ignored -> new LinkedHashMap<>());
                if (offset < 0 || held.containsKey(offset)) {
                    refused.computeIfAbsent(m, ignored -> new ArrayList<>()).add(yearRefused(p, m));
                } else {
                    held.put(offset, p);
                }
            }
        }
        return new Matched(byMember, refused);
    }
}
