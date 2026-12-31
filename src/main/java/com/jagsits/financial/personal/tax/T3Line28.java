package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.solver.Threshold;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.tax.PayoutWithinIncome.Rational;
import com.jagsits.financial.personal.tax.T3Return.Lines;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.Function;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A graduated rate estate's line 28, the amounts paid out it designates taxed in the estate (s. 104(13.1), (13.2),
 * (13.3)) by its policy: the most its losses can use, or the most leaving taxable income nil, and the slips after the
 * designation.
 */
@RequiredArgsConstructor
final class T3Line28 {

    private final TaxTables.Federal federal;
    private final EstateIncome income;
    private final Lines lines;
    private final Money deducted;
    private final Money notClaimed;
    private final Money carriedLosses;
    private final Money nonCapitalLosses;
    private final Designation claims;

    /**
     * Line 28 by {@link T3Policy.AmountsDesignated#MOST_THE_LOSSES_CAN_USE}: what's paid out but taxed in the estate,
     * only as far as its losses keep taxable income nil (s. 104(13.3)). Already-claimed given losses past net income
     * are consumed first (given line 35 via s. 104(13.2), remaining given room via s. 104(13.1)) so committed claims
     * are not wasted (s. 111(3)(a)); then ungiven net capital losses (s. 104(13.2)) and ungiven non-capital losses (s.
     * 104(13.1)), capped strictly within gains and other income paid out (never dividends or foreign income). Given
     * line 35 and line 34 are never altered. Where s. 104(13.1)'s A/B still touches a beneficiary's dividends and
     * restores gross-up beyond remaining losses, the s. 104(13.1) part is reduced to the largest cent leaving taxable
     * income nil.
     */
    Designation mostTheLossesCanUse() {
        // Only what s. 104(6) still deducts can be designated, none of s. 75(2)'s.
        Money othersDeducted = deducted.minus(lines.deemed());
        Money claimedCapital = claims.netCapitalLossDeduction();
        Money claimedNonCapital = claims.nonCapitalLossDeduction();
        Money unusedGivenCapital = income.netCapitalLossDeduction() != null
                ? claimedCapital.minus(claims.net()).atLeastZero()
                : Money.ZERO;
        Money unusedGiven =
                claimedCapital.plus(claimedNonCapital).minus(claims.net()).atLeastZero();
        Money extraCapital = income.netCapitalLossDeduction() != null
                ? Money.ZERO
                : carriedLosses
                        .minus(claimedCapital)
                        .min(lines.ownTaxableGains().minus(claimedCapital))
                        .atLeastZero();
        Money extraNonCapital =
                income.nonCapitalLossDeduction() != null ? Money.ZERO : nonCapitalLosses.minus(claimedNonCapital);
        // Step A: given line 35 excess against gains paid out (s. 104(13.2)).
        Money gainsFromGiven35 = lines.othersGains().min(unusedGivenCapital).min(othersDeducted);
        // Step B: remaining unusedGiven (leftover given line 35 + any given line 34 excess) via s. 104(13.1).
        Money remCap = othersDeducted.minus(gainsFromGiven35);
        Money fromGiven = unusedGiven.minus(gainsFromGiven35).atLeastZero().min(remCap);
        Money gainsFromGiven131 = fromGiven.min(lines.othersGains().minus(gainsFromGiven35));
        Money otherFromGiven131 = lines.othersOtherIncome().min(fromGiven.minus(gainsFromGiven131));
        // Step C: ungiven line 35 against remaining gains (s. 104(13.2)).
        Money remGains = lines.othersGains().minus(gainsFromGiven35).minus(gainsFromGiven131);
        Money remDed = remCap.minus(gainsFromGiven131).minus(otherFromGiven131);
        Money gainsFromExtra35 = remGains.min(extraCapital).min(remDed);
        // Step D: ungiven line 34 against remaining gains then other income (s. 104(13.1)).
        Money fromExtra34 = extraNonCapital.min(remDed.minus(gainsFromExtra35));
        Money gainsFromExtra34 = fromExtra34.min(remGains.minus(gainsFromExtra35));
        Money otherFromExtra34 =
                lines.othersOtherIncome().minus(otherFromGiven131).min(fromExtra34.minus(gainsFromExtra34));
        Money d132 = gainsFromGiven35.plus(gainsFromExtra35);
        Money d131 =
                gainsFromGiven131.plus(otherFromGiven131).plus(gainsFromExtra34).plus(otherFromExtra34);
        if (d132.isZero() && d131.isZero()) {
            return claims;
        }
        var trial = tryMostDesignation(d131, d132);
        if (trial != null) {
            return trial;
        }
        // Multi-beneficiary A/B reached dividends on another beneficiary and added gross-up past available losses, or
        // line 35 took every net taxable capital gain s. 104(13.2)'s part needs: find the largest s. 104(13.1) cent
        // that still holds, else the largest s. 104(13.2) cent beside the s. 104(13.1) part, else beside none.
        var without131 = tryMostDesignation(Money.ZERO, d132);
        if (without131 != null) {
            return mostLeavingNil(d131, without131, d -> tryMostDesignation(d, d132));
        }
        var without132 = d131.isPositive() ? tryMostDesignation(d131, Money.ZERO) : null;
        if (without132 != null) {
            return mostLeavingNil(d132, without132, d -> tryMostDesignation(d131, d));
        }
        return mostLeavingNil(d132, claims, d -> tryMostDesignation(Money.ZERO, d));
    }

    /**
     * The designation at the largest part below {@code tooMuch} that leaves taxable income nil, {@code atNone} at none:
     * a cent of it more can reach another beneficiary's dividends.
     */
    private static Designation mostLeavingNil(
            Money tooMuch, Designation atNone, Function<Money, @Nullable Designation> designating) {
        var designated = new HashMap<Money, Designation>();
        designated.put(Money.ZERO, atNone);
        Money most = Threshold.greatest(
                        Money.ZERO,
                        tooMuch.minus(Money.CENT).max(Money.ZERO),
                        part -> {
                            var at = designating.apply(part);
                            if (at == null) {
                                return false;
                            }
                            designated.put(part, at);
                            return true;
                        },
                        Threshold.EVERY_HALVING)
                .value();
        // The greatest is the last part that held, or none.
        return requireNonNull(designated.get(most));
    }

    private @Nullable Designation tryMostDesignation(Money d131, Money d132) {
        var parts = EstateIncome.Designations.builder()
                .income(d131)
                .taxableCapitalGains(d132)
                .build();
        var slips = applyDesignation(income, lines.inclusion(), d131, d132);
        if (!withinWhatWasPaid(income, slips, d131)) {
            return null;
        }
        var postLines = postDesignationLines(federal, income, lines, slips);
        Money net = postLines
                .beforeAllocations()
                .minus(deducted)
                .plus(postLines.grossUps())
                .plus(notClaimed)
                .plus(parts.total())
                .atLeastZero();
        Money newLine35 = income.netCapitalLossDeduction() != null
                ? claims.netCapitalLossDeduction()
                : carriedLosses
                        .min(keptTaxableGainsAfterDesignation(lines, slips))
                        .min(lines.ownTaxableGains().atLeastZero())
                        .min(net);
        Money newLine34 = income.nonCapitalLossDeduction() != null
                ? claims.nonCapitalLossDeduction()
                : nonCapitalLosses.min(net.minus(newLine35).atLeastZero());
        if (T3Return.taxableIncome(net, newLine35, newLine34).isGreaterThan(Money.ZERO)) {
            return null;
        }
        // s. 104(13.2)'s part needs a s. 104(21) designation to share, so net taxable capital gains line 35 leaves.
        if (d132.isPositive() && !netTaxableCapitalGains(lines, newLine35).isPositive()) {
            return null;
        }
        return Designation.builder()
                .net(net)
                .netCapitalLossDeduction(newLine35)
                .nonCapitalLossDeduction(newLine34)
                .parts(parts)
                .postLines(postLines)
                .slips(slips)
                .build();
    }

    /**
     * Line 28 as given: s. 104(13.2)'s part shared by s. 104(21) gains (A/B) and s. 104(13.1)'s part shared by all s.
     * 104(13) income (A/B), each beneficiary's reduction coming off gains, other income, foreign income, non-eligible
     * dividends and eligible dividends in order. Dividends and foreign income no longer designated return to the trust
     * (s. 104(19), s. 82(1)(b), s. 104(22.2), (22.3), s. 20(11)); lines 35 and 34 left out resolve against the
     * post-designation net income before s. 104(13.3). The pre-designation claims where refused or where taxable
     * income stays above nil (s. 104(13.3) void).
     */
    Designation designated(EstateIncome.Designations given, List<ValidationError> refused) {
        Money othersDeducted = deducted.minus(lines.deemed());
        Money gains = given.taxableCapitalGains();
        Money other = given.income();
        int before = refused.size();
        // s. 104(13.2)'s C is at most (i) less (ii), line 28 itself, which with s. 104(13.1)'s part is at most what s.
        // 104(6) deducts. Each beneficiary's part is A/B of it, their share of the s. 104(21) designations, so none
        // without one (B nil): none without gains of the trust's own paid out, nor without s. 104(21)(d)'s room, its
        // net
        // taxable capital gains after the whole of line 35 (s. 104(21.3) D; docs/model/estate-tax.md, Readings). A line
        // 35 left out is known only with the designation, so tested once it's found.
        boolean lossesGiven = income.netCapitalLossDeduction() != null;
        boolean designable = gainsPaidToOthers(income)
                && netTaxableCapitalGains(lines, lossesGiven ? claims.netCapitalLossDeduction() : Money.ZERO)
                        .isPositive();
        if (gains.isGreaterThan(designable ? othersDeducted : Money.ZERO)) {
            refused.add(gainsPastTheirRoom());
        }
        // s. 104(13.1)'s C counts every s. 104(13) amount, dividends and foreign income included.
        Money incomeLimit = othersDeducted.minus(gains).atLeastZero();
        if (other.isGreaterThan(incomeLimit)) {
            refused.add(ValidationError.of(
                    "amountsDesignated.income",
                    "must not be more than what s. 104(6) deducts less taxableCapitalGains"));
        }
        if (refused.size() > before) {
            return claims;
        }
        var slips = applyDesignation(income, lines.inclusion(), other, gains);
        if (!withinWhatWasPaid(income, slips, other)) {
            refused.add(ValidationError.of(
                    "amountsDesignated.income",
                    "must not be more than each beneficiary's share of it (s. 104(13.1) A/B) takes of the income paid"
                            + " them"));
            return claims;
        }
        var postLines = postDesignationLines(federal, income, lines, slips);
        Money net = postLines
                .beforeAllocations()
                .minus(deducted)
                .plus(postLines.grossUps())
                .plus(notClaimed)
                .plus(given.total())
                .atLeastZero();
        Money netCapitalLossDeduction = income.netCapitalLossDeduction() != null
                ? claims.netCapitalLossDeduction()
                : carriedLosses
                        .min(keptTaxableGainsAfterDesignation(lines, slips))
                        .min(lines.ownTaxableGains().atLeastZero())
                        .min(net);
        // A line 35 given was tested above, with the designation's room.
        if (gains.isPositive()
                && !netTaxableCapitalGains(lines, netCapitalLossDeduction).isPositive()) {
            refused.add(gainsPastTheirRoom());
            return claims;
        }
        Money givenNonCapital = income.nonCapitalLossDeduction();
        Money nonCapitalLossDeduction = givenNonCapital != null
                ? givenNonCapital
                : nonCapitalLosses.min(net.minus(netCapitalLossDeduction).atLeastZero());
        // s. 104(13.3): void where taxable income "is greater than nil", by any amount, a half cent too.
        if (T3Return.taxableIncome(net, netCapitalLossDeduction, nonCapitalLossDeduction)
                .isGreaterThan(Money.ZERO)) {
            return claims;
        }
        return Designation.builder()
                .net(net)
                .netCapitalLossDeduction(netCapitalLossDeduction)
                .nonCapitalLossDeduction(nonCapitalLossDeduction)
                .parts(given)
                .postLines(postLines)
                .slips(slips)
                .build();
    }

    private static ValidationError gainsPastTheirRoom() {
        return ValidationError.of(
                "amountsDesignated.taxableCapitalGains",
                "must not be more than the income paid out that s. 104(6) deducts, and nil without gains of the"
                        + " trust's own paid out or without net taxable capital gains after line 35 (s. 104(21.3))");
    }

    /** Whether any beneficiary but a s. 75(2) contributor is paid gains, a s. 104(21) designation's (a)(ii). */
    private static boolean gainsPaidToOthers(EstateIncome income) {
        return income.allocations().stream()
                .anyMatch(a -> !a.deemedIncomeOfThePerson() && a.capitalGains().isPositive());
    }

    /**
     * s. 104(21.3): A + B − C − D, the trust's own taxable capital gains net of its allowable capital losses (a s. 75(2)
     * gain the person's) less what s. 111(1)(b) deducts; s. 104(21)(d) bounds the year's s. 104(21) designations by it.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "104(21.3)", name = "Net taxable capital gains of trust determined")
    static Money netTaxableCapitalGains(Lines lines, Money netCapitalLossDeduction) {
        return lines.ownTaxableGains().minus(netCapitalLossDeduction).atLeastZero();
    }

    /**
     * Taxable capital gains kept by the trust after line 28 (s. 104(13.1), (13.2)), used to resolve an omitted line 35
     * ({@code UP_TO_THE_GAINS_KEPT}) against both originally kept gains and paid-out gains returned by line 28.
     */
    private static Money keptTaxableGainsAfterDesignation(Lines lines, List<SlipAfterDesignation> slips) {
        // A s. 75(2) contributor's slip keeps none (applyDesignation).
        Rational remGains = Rational.ZERO;
        for (var slip : slips) {
            remGains = remGains.plus(slip.remTaxableGains());
        }
        Money remGainsRounded = remGains.roundHalfUpCents();
        return lines.taxableGains()
                .minus(lines.allocatedGains())
                .atLeastZero()
                .plus(lines.othersGains().minus(remGainsRounded).atLeastZero());
    }

    /**
     * Per-beneficiary boxes after line 28 (s. 104(13.1), (13.2)), before s. 104(21)(d)'s cap. Exact rational
     * arithmetic avoids 10-decimal rounding drift across multi-beneficiary A/B sums at exact half-cent or cent
     * boundaries. Designated dividend and foreign boxes are floored to the cent (s. 104(19)(a)(i), (22)(a)(i));
     * fractional remainders join box 26.
     *
     * @param remTaxableGains            the taxable gains of the beneficiary's s. 104(13) amount after line 28
     * @param taxableGainsForDesignation the taxable gains of the s. 104(13) amount s. 104(21) designates of: with what
     *     s. 104(13.1) takes off them, but not s. 104(13.2)'s ((a): "except in the application of subsection (13) for
     *     the purposes of subsection (21)")
     * @param gainsDesignated            the beneficiary's s. 104(13.2) amount, which (b) takes off the taxable capital
     *     gain s. 104(21) deems theirs
     */
    @Builder
    record SlipAfterDesignation(
            Rational remTaxableGains,
            Rational taxableGainsForDesignation,
            Rational gainsDesignated,
            Rational remOther,
            Money box25Foreign,
            Money box23NonEligible,
            Money box49Eligible,
            Rational undesignatedFractions,
            Rational undesignatedDividendFractions,
            Rational pastWhatWasPaid) {}

    /**
     * Whether s. 104(13.1)'s part {@code designated131} is one the trust can designate: each beneficiary's A/B of it
     * is an amount "that ... would be included in computing the income of" that beneficiary, deemed not paid them, so
     * none of it past what their slip held, and none at all where no beneficiary has a share of the income (B nil).
     */
    static boolean withinWhatWasPaid(EstateIncome income, List<SlipAfterDesignation> slips, Money designated131) {
        if (!designated131.isPositive()) {
            return true;
        }
        return income.allocations().stream()
                        .anyMatch(a -> a.shareOfTheTrustsIncome().isPositive())
                && slips.stream().noneMatch(slip -> slip.pastWhatWasPaid().isPositive());
    }

    static List<SlipAfterDesignation> applyDesignation(
            EstateIncome income, Rate inclusion, Money designated131, Money designated132) {
        var allocations = income.allocations();
        Rational inc = Rational.of(inclusion.value());
        Rational c131 = Rational.of(designated131);
        Rational c132 = Rational.of(designated132);
        Rational totalOthersIncome = Rational.ZERO;
        var incomes = new ArrayList<Rational>(allocations.size());
        for (var a : allocations) {
            Rational share = Rational.of(a.shareOfTheTrustsIncome());
            incomes.add(share);
            totalOthersIncome = totalOthersIncome.plus(share);
        }
        // s. 104(13.1): each beneficiary's A/B of its C, their share of the income.
        var parts131 = new ArrayList<Rational>(allocations.size());
        for (int i = 0; i < allocations.size(); i++) {
            parts131.add(
                    totalOthersIncome.isPositive() && c131.isPositive()
                            ? c131.times(incomes.get(i)).dividedBy(totalOthersIncome)
                            : Rational.ZERO);
        }
        var designated21 = designatedUnderSection21(allocations, inc, parts131, c132);
        Rational designated21Total = designated21.stream().reduce(Rational.ZERO, Rational::plus);
        var out = new ArrayList<SlipAfterDesignation>(allocations.size());
        for (int i = 0; i < allocations.size(); i++) {
            var a = allocations.get(i);
            if (a.deemedIncomeOfThePerson()) {
                out.add(SlipAfterDesignation.builder()
                        .remTaxableGains(Rational.ZERO)
                        .taxableGainsForDesignation(Rational.ZERO)
                        .gainsDesignated(Rational.ZERO)
                        .remOther(Rational.ZERO)
                        .box25Foreign(Money.ZERO)
                        .box23NonEligible(Money.ZERO)
                        .box49Eligible(Money.ZERO)
                        .undesignatedFractions(Rational.ZERO)
                        .undesignatedDividendFractions(Rational.ZERO)
                        .pastWhatWasPaid(Rational.ZERO)
                        .build());
                continue;
            }
            var preDiv = a.designated();
            Rational g = Rational.of(a.capitalGains()).times(inc);
            Rational o = Rational.of(a.otherIncome().plus(preDiv.notDesignated()));
            Rational f = Rational.of(a.foreignIncome());
            Rational n = Rational.of(preDiv.nonEligible());
            Rational e = Rational.of(preDiv.eligible());
            // s. 104(13.2): A/B × C, A the beneficiary's s. 104(21) designation, B all of them.
            Rational d2 = designated21Total.isPositive() && c132.isPositive()
                    ? c132.times(designated21.get(i)).dividedBy(designated21Total)
                    : Rational.ZERO;
            Rational g1 = g.minus(d2).atLeastZero();
            Rational over2 = d2.minus(g).atLeastZero();
            Rational d1 = parts131.get(i);
            Rational rem = over2.plus(d1);
            Rational rG = rem.min(g1);
            Rational remTaxableGains = g1.minus(rG);
            rem = rem.minus(rG);
            Rational rO = rem.min(o);
            Rational remOther = o.minus(rO);
            rem = rem.minus(rO);
            Rational rF = rem.min(f);
            Rational remForeignExact = f.minus(rF);
            rem = rem.minus(rF);
            Rational rN = rem.min(n);
            Rational remNonEligExact = n.minus(rN);
            rem = rem.minus(rN);
            Rational rE = rem.min(e);
            Rational remEligExact = e.minus(rE);
            Money box49 = remEligExact.floorCents();
            Money box23 = remNonEligExact.floorCents();
            Money box25 = remForeignExact.floorCents();
            Rational uE = remEligExact.minus(Rational.of(box49));
            Rational uN = remNonEligExact.minus(Rational.of(box23));
            Rational uF = remForeignExact.minus(Rational.of(box25));
            out.add(SlipAfterDesignation.builder()
                    .remTaxableGains(remTaxableGains)
                    // s. 104(13.2)'s part put back, s. 104(13.1)'s left where it is (only (13.2)(a) excepts s.
                    // 104(21)).
                    .taxableGainsForDesignation(g.minus(rG))
                    .gainsDesignated(d2)
                    .remOther(remOther)
                    .box25Foreign(box25)
                    .box23NonEligible(box23)
                    .box49Eligible(box49)
                    .undesignatedFractions(uE.plus(uN).plus(uF))
                    .undesignatedDividendFractions(uE.plus(uN))
                    // s. 104(13.1)'s part past the income paid them, which it can't deem not paid.
                    .pastWhatWasPaid(rem.minus(rE).min(d1))
                    .build());
        }
        return out;
    }

    /**
     * Each beneficiary's s. 104(21) designation in full, before (d) holds them to the net taxable capital gains: the
     * taxable gains paid them with s. 104(13.2)'s part put back ((13.2)(a)) and s. 104(13.1)'s left off, which (13.1)
     * takes of the gains first and s. 104(13.2)'s part, first in the order, takes in its place. So each is at least
     * what s. 104(13.1) leaves of the gains taken first, {@code u}, and the designations together at least s.
     * 104(13.2)'s C where the gains reach it: where the {@code u}s fall short of C, (13.2)'s A/B × C is each one's own
     * designation, the shortfall of C taken from the gains s. 104(13.1) would take, {@code w}, in proportion
     * (docs/model/estate-tax.md, Conventions: the words leave that split to the trust).
     */
    private static List<Rational> designatedUnderSection21(
            List<EstateAllocation> allocations, Rational inc, List<Rational> parts131, Rational c132) {
        int n = allocations.size();
        var left = new ArrayList<Rational>(n);
        var taken = new ArrayList<Rational>(n);
        Rational leftTotal = Rational.ZERO;
        Rational takenTotal = Rational.ZERO;
        for (int i = 0; i < n; i++) {
            var a = allocations.get(i);
            Rational g = a.deemedIncomeOfThePerson()
                    ? Rational.ZERO
                    : Rational.of(a.capitalGains()).times(inc).atLeastZero();
            Rational w = parts131.get(i).min(g);
            left.add(g.minus(w));
            taken.add(w);
            leftTotal = leftTotal.plus(g.minus(w));
            takenTotal = takenTotal.plus(w);
        }
        Rational shortfall = c132.minus(leftTotal).atLeastZero().min(takenTotal);
        var out = new ArrayList<Rational>(n);
        for (int i = 0; i < n; i++) {
            out.add(
                    shortfall.isPositive()
                            ? left.get(i).plus(shortfall.times(taken.get(i)).dividedBy(takenTotal))
                            : left.get(i));
        }
        return out;
    }

    /**
     * Trust dividend gross-up and foreign tax figures recomputed after line 28 reduces any beneficiary's s. 104(19) or
     * s. 104(22) designation. Unchanged where no dividend or foreign designation moved.
     */
    private static Lines postDesignationLines(
            TaxTables.Federal federal, EstateIncome income, Lines lines, List<SlipAfterDesignation> slips) {
        Money designatedEligible = Money.ZERO;
        Money designatedNonEligible = Money.ZERO;
        Money designatedForeign = Money.ZERO;
        for (int i = 0; i < income.allocations().size(); i++) {
            var a = income.allocations().get(i);
            if (a.deemedIncomeOfThePerson()) {
                var div = a.designated();
                designatedEligible = designatedEligible.plus(div.eligible());
                designatedNonEligible = designatedNonEligible.plus(div.nonEligible());
            } else {
                var s = slips.get(i);
                designatedEligible = designatedEligible.plus(s.box49Eligible());
                designatedNonEligible = designatedNonEligible.plus(s.box23NonEligible());
                designatedForeign = designatedForeign.plus(s.box25Foreign());
            }
        }
        Money keptEligible = income.eligibleDividends().minus(designatedEligible);
        Money keptNonEligible = income.nonEligibleDividends().minus(designatedNonEligible);
        Money keptForeign = income.foreignIncome().minus(designatedForeign);
        if (keptEligible.equals(lines.keptEligible())
                && keptNonEligible.equals(lines.keptNonEligible())
                && keptForeign.equals(lines.keptForeign())) {
            return lines;
        }
        var grossUp = federal.getDividendGrossUp();
        Money eligible = keptEligible
                .times(Rate.ONE.plus(grossUp.getEligibleRate()))
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money nonEligible = keptNonEligible
                .times(Rate.ONE.plus(grossUp.getNonEligibleRate()))
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money grossUps = eligible.plus(nonEligible).minus(keptEligible).minus(keptNonEligible);
        Money keptForeignTax = income.foreignIncome().isPositive()
                ? income.foreignTaxPaid().times(Ratio.of(keptForeign, income.foreignIncome()))
                : income.foreignTaxPaid();
        Money creditableForeignTax = keptForeignTax.min(keptForeign
                .times(federal.getForeignTaxCredit().getPropertyIncomeLimitRate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        Money foreignTaxDeduction = keptForeignTax.minus(creditableForeignTax);
        Money beforeAllocations = lines.total()
                .minus(foreignTaxDeduction)
                .minus(lines.foreignNonBusinessIncomeTaxDeducted())
                .minus(income.carryingCharges());
        return lines.toBuilder()
                .keptEligible(keptEligible)
                .keptNonEligible(keptNonEligible)
                .eligible(eligible)
                .nonEligible(nonEligible)
                .grossUps(grossUps)
                .keptForeign(keptForeign)
                .creditableForeignTax(creditableForeignTax)
                .foreignTaxDeduction(foreignTaxDeduction)
                .beforeAllocations(beforeAllocations)
                .build();
    }

    /**
     * Line 28 and the claims and trust lines it moves.
     *
     * @param net       line 32 with line 28
     * @param parts     line 28's s. 104(13.1) and (13.2) parts
     * @param postLines trust lines after any dividend or foreign designations returned to the trust
     * @param slips     per-beneficiary remaining boxes after line 28 (empty when nil)
     */
    @Builder(toBuilder = true)
    record Designation(
            Money net,
            Money netCapitalLossDeduction,
            Money nonCapitalLossDeduction,
            EstateIncome.Designations parts,
            Lines postLines,
            List<SlipAfterDesignation> slips) {

        Designation {
            slips = List.copyOf(slips);
        }

        Money total() {
            return parts.total();
        }
    }
}
