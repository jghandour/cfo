package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.SortedMap;
import lombok.Builder;

/**
 * The year's capital gains (Schedule 6) at the inclusion rate in force: a stress case's change, on all of a
 * corporation's gains, rates each gain or loss by the day the CDA takes it (its day, or the year's last), so a year the
 * change falls inside rates its gains before the change at the law's rate (docs/model/corporate-tax.md, Indexing and
 * years). Each row is written in dollars and line 890 is their total; qualifying gifted securities gains (s. 38(a.1))
 * enter Part 4 and line 890 and come off at line 895, so the taxable capital gain (R) is P (line 890 less line 895) at
 * the inclusion rate in dollars (s. 38(a)), and every line that takes it reads R.
 *
 * @param gains                 net ordinary gains realized, exact (a net loss negative), excluding gifted securities
 *                              under s. 38(a.1): Schedule 7's adjusted AII and the CDA's inclusion-rated gains part
 * @param giftedGains           capital gains realized on qualifying securities donated to a qualified donee (s.
 *                              38(a.1)), exact: included in Schedule 1's book gains and added to the CDA at 100%
 * @param inclusionRate         the year's (s. 38(a)'s fraction for it): the rate in force at its end, or, where a stress
 *                              case's change falls inside it, the year's blended rate ({@link #yearsRate}), which
 *                              Schedule 4 and the response read
 * @param yearEndRate           the rate in force at the year's last day, at which its gains after a change are rated
 * @param lawInclusionRate      the law's, at which losses of other years are carried
 * @param beforeTheChange       of {@code gains}, those realized before a stress case's change that takes effect in
 *                              the year, exact; zero where none does
 * @param allowableCapitalLoss  the allowable part of the total capital losses (Q at the inclusion rate)
 */
@Builder(toBuilder = true)
record T2Schedule6(
        Money gains,
        Money giftedGains,
        Rate inclusionRate,
        Rate yearEndRate,
        Rate lawInclusionRate,
        Money beforeTheChange,
        Lines lines,
        Money allowableCapitalLoss) {

    T2Schedule6 {
        requireNonNull(gains);
        requireNonNull(giftedGains);
        requireNonNull(inclusionRate);
        requireNonNull(yearEndRate);
        requireNonNull(lawInclusionRate);
        requireNonNull(beforeTheChange);
        requireNonNull(lines);
        requireNonNull(allowableCapitalLoss);
    }

    static T2Schedule6 of(
            TaxYear taxYear,
            LawChanges law,
            CorporateTaxYear c,
            CorporateTaxTables.Federal fed,
            SortedMap<LocalDate, Money> safeIncomeGains) {
        var income = c.getInvestmentIncome();
        Money slipCapitalGains = c.getSlipCapitalGainsDividends();
        Money gains = income.getCapitalGains().plus(slipCapitalGains);
        Money giftedGains = income.getGiftedSecuritiesCapitalGains();
        Rate lawRate = lawInclusionRate(fed);
        Rate yearEndRate = law.capitalGainsInclusionRate(taxYear.end(), lawRate);
        Money windUpRows =
                c.getWindUpGains().stream().map(Money::roundedToDollar).collect(Money.summing());
        Money windUpShareRows =
                c.getWindUpShareGains().stream().map(Money::roundedToDollar).collect(Money.summing());
        var parts = income.findSchedule6()
                .orElseGet(() -> T2Schedule6Parts.builder()
                        .otherProperties(income.getCapitalGains()
                                .minus(Money.sum(c.getWindUpGains()))
                                .minus(Money.sum(c.getWindUpShareGains()))
                                .roundedToDollar())
                        .build());
        Money giftedLine895 = giftedGains.roundedToDollar();
        Money otherProperties = parts.getOtherProperties().plus(giftedLine895);
        Money capitalGainsDividends = slipCapitalGains.roundedToDollar();
        Money total = parts.total()
                .plus(windUpRows)
                .plus(windUpShareRows)
                .plus(capitalGainsDividends)
                .plus(giftedLine895);
        Money taxablePool = total.minus(giftedLine895);
        Money losses = taxablePool.negate().atLeastZero();
        Money beforeTheChange = beforeTheChange(taxYear, law, c, safeIncomeGains);
        Money period1 = beforeTheChange.roundedToDollar();
        WorkingMoney taxableWorking = rated(taxablePool.atLeastZero(), period1, lawRate, yearEndRate);
        WorkingMoney allowableWorking =
                rated(losses.negate(), period1, lawRate, yearEndRate).negate();
        return T2Schedule6.builder()
                .gains(gains)
                .giftedGains(giftedGains)
                .inclusionRate(yearsRate(taxablePool, period1, lawRate, yearEndRate))
                .yearEndRate(yearEndRate)
                .lawInclusionRate(lawRate)
                .beforeTheChange(beforeTheChange)
                .lines(Lines.builder()
                        .shares(parts.getShares().plus(windUpShareRows))
                        .realEstate(parts.getRealEstate())
                        .bonds(parts.getBonds())
                        .otherProperties(otherProperties)
                        .capitalGainsDividends(capitalGainsDividends)
                        .capitalGainsOrLosses(total)
                        .giftedSecuritiesCapitalGains(giftedLine895)
                        .totalCapitalLosses(losses)
                        .taxableCapitalGains(taxableWorking.toMoney(Precision.DOLLARS, RoundingMode.HALF_UP))
                        .build())
                .allowableCapitalLoss(allowableWorking.toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .build();
    }

    /**
     * The gains (a loss negative) realized before a stress case's change that takes effect after the year's first day
     * and by its last: the CDA's days' and the s. 55(2)(c) gains' before it. Every other gain has no day of its own
     * and the CDA takes it at the year's end (T2Schedule89's days), after the change: a capital gains dividend (deemed
     * a gain "in the taxation year ... in which the dividend was received", s. 131(1)(b)), the winding-up's own
     * dispositions, and the gains no CDA day names.
     */
    private static Money beforeTheChange(
            TaxYear taxYear, LawChanges law, CorporateTaxYear c, SortedMap<LocalDate, Money> safeIncomeGains) {
        var change = law.capitalGainsInclusion();
        if (change == null) {
            return Money.ZERO;
        }
        LocalDate changeDate = change.from().atDay(1);
        if (!taxYear.start().isBefore(changeDate) || taxYear.end().isBefore(changeDate)) {
            return Money.ZERO;
        }
        return c.getCapitalDividendAccountDays().stream()
                .filter(d -> d.getDate().isBefore(changeDate))
                .map(CdaDay::getCapitalGains)
                .collect(Money.summing())
                .plus(safeIncomeGains.headMap(changeDate).values().stream().collect(Money.summing()));
    }

    /**
     * A net gain (a loss negative) at the rates in force when its parts were realized: {@code before} at the law's
     * rate, the rest at {@code after}. Where one part is a gain and the other a loss, the loss offsets the gain first,
     * the net at the gain's rate.
     */
    private static WorkingMoney rated(Money net, Money before, Rate law, Rate after) {
        if (net.isNegative()) {
            return rated(net.negate(), before.negate(), law, after).negate();
        }
        Money rest = net.minus(before);
        if (!before.isPositive()) {
            return net.times(after);
        }
        if (!rest.isPositive()) {
            return net.times(law);
        }
        return before.times(law).plus(rest.times(after));
    }

    /**
     * The year's inclusion rate, s. 38(a)'s fraction for it, as {@link #rated} rates P (line 890 less line 895, {@code
     * net}): a stress case's convention, the owner's (docs/model/corporate-tax.md, Indexing and years). Where a change
     * falls inside the year and P has parts on both sides of it of its own sign, R over a net gain, or the allowable
     * loss over a net loss, exact and kept at a rate's places (16), as the 2000 transitional year's s. 38(a) fraction
     * blended its periods; otherwise the one rate its parts were rated at, and at a nil P, which converts nothing, the
     * rate in force at the year's end.
     */
    private static Rate yearsRate(Money net, Money before, Rate law, Rate after) {
        if (net.isNegative()) {
            return yearsRate(net.negate(), before.negate(), law, after);
        }
        Money rest = net.minus(before);
        if (!net.isPositive() || !before.isPositive()) {
            return after;
        }
        if (!rest.isPositive()) {
            return law;
        }
        return Rate.of(
                Ratio.of(law).times(Ratio.of(before, net)).plus(Ratio.of(after).times(Ratio.of(rest, net))));
    }

    /**
     * Schedule 7's adjusted gains (line 745's), exact: the year's gains but those from active assets (s. 125(7)), at the
     * rates in force when they were realized. The request doesn't say which of a day's gains were from active assets,
     * so those are taken as realized first: out of the part before a change where it has their sign (a gain out of a
     * gain, a loss out of a loss), up to it (docs/model/corporate-tax.md, Indexing and years).
     */
    WorkingMoney ratedWithoutActiveAssets(Money activeAssetGains) {
        Money before = beforeTheChange;
        if (before.signum() == activeAssetGains.signum()) {
            Money taken = activeAssetGains.abs().min(before.abs());
            before = before.isPositive() ? before.minus(taken) : before.plus(taken);
        }
        return rated(gains.minus(activeAssetGains), before, lawInclusionRate, yearEndRate);
    }

    /** The law's inclusion rate: the complement of the CDA's non-taxable share (s. 38(a), s. 89(1) (a)). */
    private static Rate lawInclusionRate(CorporateTaxTables.Federal fed) {
        return fed.getCapitalDividendAccount().getCapitalGainsNonTaxableShare().complement();
    }

    /** The non-taxable share of a gain realized on {@code date} (s. 89(1) "capital dividend account" (a)). */
    static Rate nonTaxableShare(LocalDate date, LawChanges law, CorporateTaxTables.Federal fed) {
        return law.capitalGainsInclusionRate(date, lawInclusionRate(fed)).complement();
    }

    /** Amount R, entered on Schedule 1 line 113. */
    Money taxableCapitalGains() {
        return lines.taxableCapitalGains();
    }

    /** Amount Q, entered on Schedule 4 line 210: the year's capital loss in full. */
    Money totalCapitalLosses() {
        return lines.totalCapitalLosses();
    }

    /**
     * Schedule 6 as filed: the parts the request gives (without them, its gains one row of Part 4), and the totals with
     * the year's own dispositions on its winding-up, each its own row. Line 895 (gifted securities under s. 38(a.1))
     * enters Part 4 and line 890 and is deducted before Q and R; lines 896 to 902 aren't modelled, so P is line 890
     * less line 895.
     */
    @Builder(toBuilder = true)
    public record Lines(
            @FormLine(
                    form = Form.T2_SCHEDULE_6,
                    line = "A",
                    name = "Actual gain or loss from the disposition of shares",
                    precision = Precision.DOLLARS)
            Money shares,

            @FormLine(
                    form = Form.T2_SCHEDULE_6,
                    line = "B",
                    name = "Gain or loss on real estate",
                    precision = Precision.DOLLARS)
            Money realEstate,

            @FormLine(
                    form = Form.T2_SCHEDULE_6,
                    line = "C",
                    name = "Gain or loss on bonds",
                    precision = Precision.DOLLARS)
            Money bonds,

            @FormLine(
                    form = Form.T2_SCHEDULE_6,
                    line = "D",
                    name = "Gain or loss on other properties",
                    precision = Precision.DOLLARS)
            Money otherProperties,

            @FormLine(
                    form = Form.T2_SCHEDULE_6,
                    line = "875",
                    name = "Capital gains dividend received in the year",
                    precision = Precision.DOLLARS)
            Money capitalGainsDividends,

            @FormLine(
                    form = Form.T2_SCHEDULE_6,
                    line = "890",
                    name = "Capital gains or losses, excluding ABILs",
                    precision = Precision.DOLLARS)
            Money capitalGainsOrLosses,

            @FormLine(
                    form = Form.T2_SCHEDULE_6,
                    line = "895",
                    name = "Gain on the donation to a qualified donee of a share, debt obligation, or right listed on"
                            + " a designated stock exchange and other securities under paragraphs 38(a.1)(i)"
                            + " and (iii)",
                    precision = Precision.DOLLARS)
            Money giftedSecuritiesCapitalGains,

            @FormLine(
                    form = Form.T2_SCHEDULE_6,
                    line = "Q",
                    name = "Total capital losses",
                    precision = Precision.DOLLARS)
            Money totalCapitalLosses,

            @FormLine(
                    form = Form.T2_SCHEDULE_6,
                    line = "R",
                    name = "Taxable capital gains",
                    precision = Precision.DOLLARS)
            Money taxableCapitalGains)
            implements Deflatable<Lines> {

        public Lines {
            requireNonNull(shares);
            requireNonNull(realEstate);
            requireNonNull(bonds);
            requireNonNull(otherProperties);
            requireNonNull(capitalGainsDividends);
            requireNonNull(capitalGainsOrLosses);
            requireNonNull(giftedSecuritiesCapitalGains);
            requireNonNull(totalCapitalLosses);
            requireNonNull(taxableCapitalGains);
        }

        @Override
        public Lines deflate(Factor inflationFactor) {
            return Lines.builder()
                    .shares(shares.deflate(inflationFactor))
                    .realEstate(realEstate.deflate(inflationFactor))
                    .bonds(bonds.deflate(inflationFactor))
                    .otherProperties(otherProperties.deflate(inflationFactor))
                    .capitalGainsDividends(capitalGainsDividends.deflate(inflationFactor))
                    .capitalGainsOrLosses(capitalGainsOrLosses.deflate(inflationFactor))
                    .giftedSecuritiesCapitalGains(giftedSecuritiesCapitalGains.deflate(inflationFactor))
                    .totalCapitalLosses(totalCapitalLosses.deflate(inflationFactor))
                    .taxableCapitalGains(taxableCapitalGains.deflate(inflationFactor))
                    .build();
        }
    }
}
