package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import lombok.Builder;

/**
 * Schedule 6: the year's dispositions of capital property (ITA s. 38(a), (a.1), (b), 39(1)). Each row's gain or loss
 * is written in dollars, each part is its rows' total and line 890 theirs. Qualifying gifted securities gains (s.
 * 38(a.1)) enter Part 4 and line 890 and are deducted at line 895 (lines 896 to 902, ABILs and the like, never
 * reached: P is line 890 less line 895). R (P × the inclusion rate, s. 38(a)) goes to Schedule 1 line 113; Q (−P where
 * P is negative) to Schedule 4 line 210.
 */
public final class Schedule6 {

    private Schedule6() {}

    /**
     * The parts a request gives, each its rows' total as written (a loss negative): A the shares, B real estate, C the
     * bonds, D the other properties.
     */
    @Builder(toBuilder = true)
    public record Parts(BigDecimal shares, BigDecimal bonds, BigDecimal otherProperties, BigDecimal realEstate) {
        public Parts {
            requireNonNull(shares);
            requireNonNull(bonds);
            requireNonNull(otherProperties);
            realEstate = realEstate == null ? BigDecimal.ZERO : realEstate;
        }

        public Parts(BigDecimal shares, BigDecimal bonds, BigDecimal otherProperties) {
            this(shares, bonds, otherProperties, BigDecimal.ZERO);
        }

        BigDecimal total() {
            return shares.add(realEstate).add(bonds).add(otherProperties);
        }
    }

    @Form("SCHEDULE_6")
    @Builder(toBuilder = true)
    public record Lines(
            @Line("A") BigDecimal shares,
            @Line("B") BigDecimal realEstate,
            @Line("C") BigDecimal bonds,
            @Line("D") BigDecimal otherProperties,
            @Line("875") BigDecimal capitalGainsDividends,
            @Line("890") BigDecimal capitalGainsOrLosses,
            @Line("895") BigDecimal giftedSecuritiesCapitalGains,
            @Line("Q") BigDecimal totalCapitalLosses,
            @Line("R") BigDecimal taxableCapitalGains,
            BigDecimal inclusionRate,
            BigDecimal allowableCapitalLosses) {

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
            inclusionRate = inclusionRate == null ? CorporateTaxLaw.INCLUSION_RATE : inclusionRate;
            allowableCapitalLosses = allowableCapitalLosses == null
                    ? Amounts.times(totalCapitalLosses, inclusionRate)
                    : allowableCapitalLosses;
        }
    }

    /**
     * The parts as given, or without them the statements' gains other than the year's own dispositions one row of Part
     * 4 (D); line 875 the T5 box 18 capital gains dividends; line 895 qualifying gifted securities (added into Part 4
     * and line 890, then deducted before Q and R); line 890 those parts, each of the year's own dispositions a row of
     * its own, and line 875.
     */
    public static Lines of(CorporateTaxCase c) {
        var s = c.statements();
        BigDecimal own = Amounts.sum(s.ownDispositions());
        Parts parts = s.schedule6() != null
                ? s.schedule6()
                : new Parts(BigDecimal.ZERO, BigDecimal.ZERO, s.capitalGains().subtract(own));
        BigDecimal gifted = Amounts.line(s.giftedSecuritiesCapitalGains());
        Parts written = new Parts(
                Amounts.line(parts.shares()),
                Amounts.line(parts.bonds()),
                Amounts.line(parts.otherProperties()).add(gifted),
                Amounts.line(parts.realEstate()));
        BigDecimal capitalGainsDividends = Amounts.line(c.slipCapitalGainsDividends());
        BigDecimal total = written.total()
                .add(Amounts.sum(Amounts.lines(s.ownDispositions())))
                .add(capitalGainsDividends);
        BigDecimal taxablePool = total.subtract(gifted);
        BigDecimal losses = Amounts.nil(taxablePool.negate());
        BigDecimal lawRate = CorporateTaxLaw.INCLUSION_RATE;
        BigDecimal yearEndRate = c.inclusionRateOn(c.taxYearEnd());
        BigDecimal period1 = Amounts.line(beforeTheChange(c));
        BigDecimal taxableWorking = rated(Amounts.nil(taxablePool), period1, lawRate, yearEndRate);
        BigDecimal allowableWorking =
                rated(losses.negate(), period1, lawRate, yearEndRate).negate();
        return Lines.builder()
                .shares(written.shares())
                .realEstate(written.realEstate())
                .bonds(written.bonds())
                .otherProperties(written.otherProperties())
                .capitalGainsDividends(capitalGainsDividends)
                .capitalGainsOrLosses(total)
                .giftedSecuritiesCapitalGains(gifted)
                .totalCapitalLosses(losses)
                .taxableCapitalGains(Amounts.line(taxableWorking))
                .inclusionRate(yearsRate(taxablePool, period1, lawRate, yearEndRate))
                .allowableCapitalLosses(allowableWorking.setScale(2, RoundingMode.HALF_UP))
                .build();
    }

    /** Schedule 7's adjusted gains (line 745's) without active asset gains, rated by period when a change straddles. */
    static BigDecimal ratedWithoutActiveAssets(CorporateTaxCase c) {
        var s = c.statements();
        BigDecimal gains = s.capitalGains().add(c.slipCapitalGainsDividends());
        BigDecimal active = s.activeAssetCapitalGains();
        BigDecimal before = beforeTheChange(c);
        if (before.signum() == active.signum() && active.signum() != 0) {
            BigDecimal taken = active.abs().min(before.abs());
            before = before.signum() > 0 ? before.subtract(taken) : before.add(taken);
        }
        return rated(gains.subtract(active), before, CorporateTaxLaw.INCLUSION_RATE, c.inclusionRateOn(c.taxYearEnd()));
    }

    private static BigDecimal beforeTheChange(CorporateTaxCase c) {
        var change = c.inclusionChange();
        if (change == null) {
            return BigDecimal.ZERO;
        }
        LocalDate changeDate = change.from().atDay(1);
        if (!c.taxYearStart().isBefore(changeDate) || c.taxYearEnd().isBefore(changeDate)) {
            return BigDecimal.ZERO;
        }
        return Amounts.sum(c.capitalDividendAccount().events().stream()
                .filter(CapitalDividendAccountModel.Disposition.class::isInstance)
                .map(CapitalDividendAccountModel.Disposition.class::cast)
                .filter(d -> d.date().isBefore(changeDate))
                .map(CapitalDividendAccountModel.Disposition::gain)
                .toList());
    }

    private static BigDecimal rated(BigDecimal net, BigDecimal before, BigDecimal law, BigDecimal after) {
        if (net.signum() < 0) {
            return rated(net.negate(), before.negate(), law, after).negate();
        }
        BigDecimal rest = net.subtract(before);
        if (before.signum() <= 0) {
            return Amounts.times(net, after);
        }
        if (rest.signum() <= 0) {
            return Amounts.times(net, law);
        }
        return Amounts.times(before, law).add(Amounts.times(rest, after));
    }

    private static BigDecimal yearsRate(BigDecimal net, BigDecimal before, BigDecimal law, BigDecimal after) {
        if (net.signum() < 0) {
            return yearsRate(net.negate(), before.negate(), law, after);
        }
        BigDecimal rest = net.subtract(before);
        if (net.signum() <= 0 || before.signum() <= 0) {
            return after;
        }
        if (rest.signum() <= 0) {
            return law;
        }
        return Amounts.ratio(law.multiply(before).add(after.multiply(rest)), net)
                .setScale(16, RoundingMode.HALF_UP);
    }
}
