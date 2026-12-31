package com.jagsits.financial.common.specification.corporate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * ITA s. 55(2), (2.1) and (5)(f) on each taxable dividend received, as the request expresses them (src/test/resources/law,
 * ita-2026-11-29; read 2026-12-03): a row given its safe income is one received as part of a series (2.1)(b) describes,
 * the request's statement that s. 55(2) applies; (2.1)(a) holds for every taxable row (s. 112(1), the payer a taxable
 * Canadian corporation).
 *
 * <p>(5)(f) divides the row's taxable part into two separate taxable dividends: (i) the lesser of it and the safe income,
 * (ii) the rest. (2.1)(c) is met by (ii) alone, so s. 55(2) reaches (ii): "the amount of the dividend (other than the
 * portion of it, if any, subject to tax under Part IV that is not refunded as a consequence of the payment of a dividend
 * by a corporation where the payment is part of the series ...)" is deemed not a dividend received ((a)) and, no share
 * redeemed by its issuer (s. 84(2), (3)) among the rows a request gives, a gain from the disposition of a capital
 * property ((c)) of the year it was received.
 *
 * <p>The Part IV in respect of the dividend refunded "as a consequence of the payment of a dividend ... part of the
 * series" is the request's ({@code partIVRefunded}, none: nil), and so is the day the dividend was received, the gain
 * entering the capital dividend account then (Folio S3-F2-C1 ¶1.31.1; {@code receivedOn}, none: the year's end). A fact
 * the request can't express, so the model assumes it: which kind (5)(f)(i)'s portion is where the row is part eligible (the engine's stated convention,
 * docs/model/corporate-tax.md: the excess non-eligible first).
 *
 * <p>A payer of the request keeping its safe income on hand ({@code openingSafeIncome}; s. 55(2.1)(c), (3)(a), (5)(c),
 * s. 184(3)(c), s. 84(2), read 2026-12-05): its account ({@link Account}), and each of its taxable dividends to another
 * corporation of the request, not winding up, taken as received in a series (2.1)(b) describes, the row's safe income
 * the holder's part of the opening ({@link #part}); the planner's conventions (each holder's part pro rata to the
 * year's taxable dividends, the year's income entering at its end, line 296 in it) the owner's, taken as given. Facts
 * the request can't express, so the model assumes them: the safe-income determination time, taken as the year's start
 * for every dividend of the year; the shares each dividend is paid on and the income attributable to them, taken as the
 * year's dividends' shares; and the period's capital gains and losses apart from its other income (s. 3(b) over the
 * period nets one year's allowable capital losses against another's taxable gains, and the opening is one figure), so
 * each year's income is its own line C.
 */
public final class SafeIncomeModel {

    private SafeIncomeModel() {}

    /** The account's year, under the keys the comparison gives it: no form line holds them. */
    public static final String OPENING = "ITA_55.2.1(c).OPENING";

    public static final String ADDITIONS = "ITA_55.2.1(c).ADDITIONS";
    public static final String REDUCTIONS = "ITA_55.2.1(c).REDUCTIONS";
    public static final String CLOSING = "ITA_55.2.1(c).CLOSING";

    /** A holder's part of a payer's opening, by the holder, a trust's designation and the row's day. */
    public static String holder(String corporation, boolean designated, @Nullable LocalDate receivedOn) {
        return "ITA_55.2.1(c).HOLDER." + corporation + (designated ? ".TRUST" : "")
                + (receivedOn == null ? "" : "." + receivedOn);
    }

    /**
     * The safe income on hand of a corporation that keeps the account ({@code openingSafeIncome} given), for its
     * year: the opening, the year's income earned or realized that could reasonably be considered to contribute to the
     * gain on its shares (s. 55(2.1)(c), (5)(c)), the taxable dividends it paid, and the closing, next year's opening.
     *
     * <p>s. 55(5)(c) deems the income earned or realized for a period throughout which it was a private corporation to
     * be "its income for the period otherwise determined" ((i): s. 37.1 is gone; (ii): no s. 113 deduction, no
     * foreign affiliate): the year's s. 3 income, Schedule 1's C (T2 line 300), a loss as a loss, since the period's
     * income nets the year's loss against the others' (the owner's convention: it may take the account below nil). The
     * untaxed half of a gain and a capital dividend received aren't income, so not in it. Of that income, what "could
     * reasonably be considered to contribute to the capital gain" on its shares is what stays in it: not what it paid
     * away out of it, the year's taxes net of the dividend refund (Part I, III.1, IV, the province's, and Part III;
     * {@link CorporateTaxModel#netTax}), its gifts (Schedule 1 line 112) and the meals and entertainment s. 67.1 denies
     * (line 121), each in the income and gone from the corporation. The other additions (line 296: the remuneration
     * unpaid, s. 78(4)) stay in it (the owner's convention).
     *
     * <p>The year's taxable dividends paid (Schedule 3's line 460 at the cent: those it declared, s. 184(3)'s
     * separate ones and a wind-up's s. 84(2) dividend) reduce it, to nil at most; the year's income enters at the year's
     * end (the owner's convention), so the dividends read the opening alone.
     */
    @Builder(toBuilder = true)
    public record Account(BigDecimal opening, BigDecimal additions, BigDecimal reductions, BigDecimal closing) {

        public static Account of(CorporateTaxCase c, T2 t2) {
            BigDecimal opening = Objects.requireNonNull(c.openingSafeIncome());
            var s1 = t2.schedule1();
            BigDecimal additions = cents(s1.netIncome()
                    .subtract(CorporateTaxModel.netTax(t2))
                    .subtract(s1.donations())
                    .subtract(s1.mealsAndEntertainment()));
            BigDecimal reductions = cents(dividendsPaid(c, t2).min(Amounts.nil(opening)));
            return new Account(
                    opening, additions, reductions, opening.add(additions).subtract(reductions));
        }

        /** Its figures, at the cent. */
        public Map<String, String> figures() {
            return Map.of(
                    OPENING, Amounts.cents(opening),
                    ADDITIONS, Amounts.cents(additions),
                    REDUCTIONS, Amounts.cents(reductions),
                    CLOSING, Amounts.cents(closing));
        }
    }

    /** The year's taxable dividends it paid, at the cent: line 460's. */
    public static BigDecimal dividendsPaid(CorporateTaxCase c, T2 t2) {
        return c.investmentIncome()
                .taxableDividendsPaid()
                .add(t2.schedule89().separateTaxableDividends())
                .add(t2.windUp().eligibleDividend())
                .add(t2.windUp().nonEligibleDividend());
    }

    /**
     * A holder's part of the payer's opening (s. 55(2.1)(c): the safe income attributable to the shares it receives the
     * dividend on), by the owner's convention: the opening, none where it is below nil, times the holder's taxable
     * dividends from the payer in the year over all the payer paid, at the cent, half up (the request's safeIncome is in
     * cents). A trust's designated row (s. 104(19)) is its own holder's. The holder's rows take their part in the order
     * of their days, each no more than its dividend (the convention's "take"): a holder with one row, the lesser of the
     * part and the row.
     */
    public static BigDecimal part(CorporateTaxCase payer, T2 t2, BigDecimal received) {
        BigDecimal all = dividendsPaid(payer, t2);
        BigDecimal opening = Amounts.nil(Objects.requireNonNull(payer.openingSafeIncome()));
        if (all.signum() == 0 || opening.signum() == 0) {
            return BigDecimal.ZERO;
        }
        return cents(Amounts.ratio(opening.multiply(received), all)).min(received);
    }

    private static BigDecimal cents(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    /** The gain s. 55(2)(c) deems, the year's total; not a form line (the response's {@code safeIncomeCapitalGain}). */
    @Form("ITA_55")
    public record Lines(@Line("2(c)") BigDecimal gain) {
        public static final Lines NONE = new Lines(BigDecimal.ZERO);
    }

    /**
     * Each row's (5)(f)(ii) dividend less its part of the portion subject to Part IV not refunded ({@link Row#gain}): the gain, at
     * the cent, half up (the law gives no rounding; the response holds cents).
     */
    public static BigDecimal gain(CorporateTaxCase c) {
        return Amounts.sum(gains(c));
    }

    /**
     * The year with each row's gain out of its dividends and into its capital gains and account (s. 55(2)(a), (c)); its
     * statements' gain on disposal unmoved, the dividend still theirs ({@code dividendsDeemedGains}).
     */
    public static CorporateTaxCase applied(CorporateTaxCase c) {
        var gains = gains(c);
        BigDecimal total = Amounts.sum(gains);
        var rows = new ArrayList<CorporateTaxCase.DividendReceived>();
        int i = 0;
        while (i < c.dividendsReceived().size()) {
            int end = endOfRow(c.dividendsReceived(), i);
            BigDecimal left = gains.get(countRows(c.dividendsReceived(), i));
            // The excess non-eligible first: the other part (non-eligible) before the first (eligible), each down to
            // nil.
            var parts = new ArrayList<>(c.dividendsReceived().subList(i, end));
            for (int k = parts.size() - 1; k >= 0 && left.signum() > 0; k--) {
                var d = parts.get(k);
                if (!d.taxable() || d.type() != CorporateTaxCase.DividendType.NON_ELIGIBLE) {
                    continue;
                }
                BigDecimal off = left.min(d.amount());
                parts.set(k, d.toBuilder().amount(d.amount().subtract(off)).build());
                left = left.subtract(off);
            }
            for (int k = 0; k < parts.size() && left.signum() > 0; k++) {
                var d = parts.get(k);
                if (d.type() != CorporateTaxCase.DividendType.ELIGIBLE) {
                    continue;
                }
                BigDecimal off = left.min(d.amount());
                parts.set(k, d.toBuilder().amount(d.amount().subtract(off)).build());
                left = left.subtract(off);
            }
            parts.forEach(d ->
                    rows.add(d.toBuilder().safeIncome(null).partIVRefunded(null).build()));
            i = end;
        }
        if (total.signum() == 0) {
            return c.toBuilder().dividendsReceived(rows).build();
        }
        var s = c.statements();
        var parts = s.schedule6();
        var cda = c.capitalDividendAccount();
        var events = new ArrayList<>(cda.events());
        // Each row's gain on the day it was received, else the year's end.
        var byDay = new TreeMap<LocalDate, BigDecimal>();
        int row = 0;
        for (int k = 0; k < c.dividendsReceived().size(); k = endOfRow(c.dividendsReceived(), k)) {
            var day = c.dividendsReceived().get(k).receivedOn();
            byDay.merge(day == null ? c.taxYearEnd() : day, gains.get(row++), BigDecimal::add);
        }
        byDay.forEach((day, gain) -> {
            if (gain.signum() != 0) {
                events.add(new CapitalDividendAccountModel.Disposition(
                        day, gain, Amounts.times(gain, c.inclusionRateOn(day))));
            }
        });
        return c.toBuilder()
                .dividendsReceived(rows)
                .statements(s.withGain(total, BigDecimal.ZERO).toBuilder()
                        .dividendsDeemedGains(s.dividendsDeemedGains().add(total))
                        .schedule6(
                                parts == null
                                        ? null
                                        : parts.toBuilder()
                                                // Its own row of D, beside the rows the parts give in dollars.
                                                .otherProperties(
                                                        parts.otherProperties().add(Amounts.line(total)))
                                                .build())
                        .build())
                .capitalDividendAccount(cda.toBuilder().events(events).build())
                .build();
    }

    /** Each request row's gain, in the order of the rows (a row its first part and its other parts after it). */
    private static List<BigDecimal> gains(CorporateTaxCase c) {
        return rows(c).stream().map(Row::gain).toList();
    }

    /**
     * The fields refused ({@code dividendsReceived[<n>].partIVRefundedInTheSeries}): given on a row s. 55(2) doesn't
     * reach (no safe income: nothing reads it), or past the Part IV in respect of the dividend (what isn't tax can't be
     * refunded).
     */
    public static List<String> refusals(CorporateTaxCase c) {
        var refused = new ArrayList<String>();
        var rows = rows(c);
        for (int n = 0; n < rows.size(); n++) {
            var r = rows.get(n);
            if (r.refunded() != null && (r.safe() == null || r.refunded().compareTo(r.partIV()) > 0)) {
                refused.add("dividendsReceived[" + n + "].partIVRefundedInTheSeries");
            }
        }
        return refused;
    }

    /**
     * A request row: its taxable part, its safe income, the Part IV in respect of it were it all a dividend (s.
     * 186(1)(a): 38 1/3% of a part from a payer not connected with it; (1)(b): of a connected payer's, its refund over
     * its taxable dividends paid, Schedule 3's J over I, times the part), and what of that the series refunded.
     */
    private record Row(
            BigDecimal taxable,
            @Nullable BigDecimal safe,
            BigDecimal partIV,
            @Nullable BigDecimal refunded) {

        /**
         * (5)(f)(ii)'s dividend less its part of the portion subject to Part IV not refunded: that portion the Part IV
         * not refunded over 38 1/3%, at most the dividend, shared between (5)(f)'s two dividends pro rata (the words
         * give the portion of "the dividend"; the model's reading); at the cent, half up.
         */
        BigDecimal gain() {
            BigDecimal excess = safe == null ? BigDecimal.ZERO : Amounts.excess(taxable, safe);
            if (excess.signum() == 0) {
                return BigDecimal.ZERO;
            }
            BigDecimal notRefunded = Amounts.excess(partIV, refunded == null ? BigDecimal.ZERO : refunded);
            BigDecimal portion = Amounts.ratio(notRefunded.multiply(BigDecimal.valueOf(60)), BigDecimal.valueOf(23))
                    .min(taxable);
            BigDecimal kept = Amounts.ratio(excess.multiply(portion), taxable);
            return Amounts.nil(excess.subtract(kept)).setScale(2, RoundingMode.HALF_UP);
        }
    }

    /**
     * Each request row's Part IV in respect of it ({@link Row}), exact: what the series can have refunded of it. The
     * comparison is with that figure, not one at the cent: "not refunded" reads what was refunded against the tax in
     * respect of the dividend, which s. 186(1) gives as 38 1/3% of it (or its share of the payer's refund), with no
     * rounding of its own (the Act rounds only where it says; Schedule 3 writes the year's total, not each dividend's).
     */
    public static List<BigDecimal> partIV(CorporateTaxCase c) {
        return rows(c).stream().map(Row::partIV).toList();
    }

    private static List<Row> rows(CorporateTaxCase c) {
        var received = c.dividendsReceived();
        Iterator<InvestmentIncomeModel.ConnectedPayer> payers =
                c.investmentIncome().connectedPayers().iterator();
        var rows = new ArrayList<Row>();
        int i = 0;
        while (i < received.size()) {
            int end = endOfRow(received, i);
            BigDecimal taxable = BigDecimal.ZERO;
            BigDecimal partIV = BigDecimal.ZERO;
            for (int k = i; k < end; k++) {
                var d = received.get(k);
                if (!d.taxable()) {
                    continue;
                }
                taxable = taxable.add(d.amount());
                if (d.connected()) {
                    var payer = payers.hasNext() ? payers.next() : CorporateTaxGroup.noRefund(d.amount());
                    BigDecimal paid = Amounts.line(payer.taxableDividendsPaid());
                    BigDecimal refund = Amounts.line(payer.dividendRefund());
                    if (paid.signum() > 0) {
                        partIV = partIV.add(Amounts.ratio(d.amount().multiply(refund), paid));
                    }
                } else {
                    partIV = partIV.add(InvestmentIncomeModel.PART_IV_RATE.of(d.amount()));
                }
            }
            var first = received.get(i);
            rows.add(new Row(taxable, first.safeIncome(), partIV, first.partIVRefunded()));
            i = end;
        }
        return rows;
    }

    /** The end (exclusive) of the request row beginning at {@code i}: its other parts after it. */
    private static int endOfRow(List<CorporateTaxCase.DividendReceived> received, int i) {
        int end = i + 1;
        while (end < received.size() && received.get(end).otherPart()) {
            end++;
        }
        return end;
    }

    /** How many request rows begin before {@code i}. */
    private static int countRows(List<CorporateTaxCase.DividendReceived> received, int i) {
        int n = 0;
        for (int k = 0; k < i; k++) {
            if (!received.get(k).otherPart()) {
                n++;
            }
        }
        return n;
    }
}
