package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The net capital losses carried in, each loss year's balance at its own inclusion rate, and what line 332 takes of
 * each. s. 111(1.1)(a) deducts the lesser of s. 3(b)'s amount and the total of A × B/C, A what is claimed under s.
 * 111(1)(b) of a loss year's net capital loss, B the year's fraction, C the loss year's: so line 332's part from a loss
 * year, D, uses up A = D × C/B of its balance (s. 111(3)(a)(i.1)), the oldest loss year first (s. 111(3)(b)(ii)). A is
 * written at the cent, half up (the design's). The year's own fraction B is one half: the model draws no stress case.
 *
 * <p>The balances, oldest first: the earlier loss years' ({@code earlierNetCapitalLosses}), last year's
 * ({@code capitalLosses} less a later year's carried back, at one half), a later year's carried back to this one
 * (newest, keyed a year past this year's end, as the adapter keys it), and a subsidiary's deemed the corporation's by s.
 * 88(1.2) "for its taxation year in which the particular taxation year of the subsidiary ended", each in that year's
 * place among them, the corporation's own first within a year; one deemed of this year (k = 0) last, claimed by none
 * and closing the year with its own (Schedule 4 line 205 in, none on line 225, line 280 out).
 *
 * <p>Sources (read 2026-12-11, src/test/resources/law): ITA s. 111(1)(b), (1.1)(a), (3)(a)(i.1), (b)(ii), (8) "net
 * capital loss", 88(1.2), 38. A fact the request can't express: the corporation's fraction for a year it has no
 * balance of, where a stress case left it other than one half (the request names a rate with a balance alone).
 */
public final class NetCapitalLosses {

    private NetCapitalLosses() {}

    /** A loss year's balance at its rate C; {@code lossYear} its last day. */
    public record Balance(LocalDate lossYear, BigDecimal amount, BigDecimal rate) {
        public Balance {
            requireNonNull(lossYear);
            requireNonNull(amount);
            requireNonNull(rate);
        }

        /** What it can give line 332 at the year's fraction: its balance × B/C. */
        BigDecimal atTheYearsRate(BigDecimal yearsRate) {
            return amount.multiply(yearsRate, Amounts.MC).divide(rate, Amounts.MC);
        }

        /** The balance in full, over its rate (Schedule 4's lines are capital losses, s. 38(b)). */
        BigDecimal inFull() {
            return amount.divide(rate, Amounts.MC);
        }
    }

    /** A balance with what line 332 took of it (s. 111(1.1)(a) A) and what's left. */
    public record Claimed(Balance balance, BigDecimal claimed) {
        public Claimed {
            requireNonNull(balance);
            requireNonNull(claimed);
        }

        public BigDecimal left() {
            return balance.amount().subtract(claimed);
        }
    }

    /**
     * The balances carried in, oldest first (the class's order): by loss year, the corporation's own of a year before
     * a subsidiary's deemed its net capital loss for the same year (s. 111(3)(b)(ii) orders the years alone).
     */
    public static List<Balance> carriedIn(CorporateTaxCase c) {
        var losses = c.losses();
        var balances = new ArrayList<>(own(c));
        transferred(c).forEach(balances::add);
        if (losses.capitalLossesCarriedBack().signum() > 0) {
            LocalDate nextEnd = c.taxYearEnd().plusYears(1);
            BigDecimal nextRate = c.inclusionRateOn(nextEnd);
            balances.add(new Balance(
                    nextEnd, Amounts.atTheCent(Amounts.times(losses.capitalLossesCarriedBack(), nextRate)), nextRate));
        }
        // A stable sort: the corporation's own before a subsidiary's of the same year.
        balances.sort(Comparator.comparing(Balance::lossYear));
        return balances;
    }

    /** The corporation's own balances of the years before this one: the earlier loss years' and last year's. */
    private static List<Balance> own(CorporateTaxCase c) {
        var losses = c.losses();
        var balances = new ArrayList<Balance>();
        losses.earlierNetCapitalLosses()
                .forEach(l -> balances.add(new Balance(lossYear(c, l.yearsBefore()), l.amount(), l.inclusionRate())));
        BigDecimal last = losses.capitalLosses().subtract(losses.capitalLossesCarriedBack());
        if (last.signum() > 0) {
            LocalDate lastEnd = c.taxYearStart().minusDays(1);
            BigDecimal lastRate = c.inclusionRateOn(lastEnd);
            balances.add(new Balance(lastEnd, Amounts.atTheCent(Amounts.times(last, lastRate)), lastRate));
        }
        return balances;
    }

    /**
     * A subsidiary's balances deemed the corporation's net capital losses for its years (s. 88(1.2)), each the amount
     * the subsidiary had, at the corporation's fraction for the year it is deemed of ({@link #rateOfTheYear}): s.
     * 111(1.1)(a)'s C is "the fraction required to be used under section 38 in respect of the taxpayer for the loss
     * year", the taxpayer the corporation and the loss year its own (A's "net capital loss for a taxation year"), so the
     * subsidiary's rate for its own loss year has no part.
     */
    private static List<Balance> transferred(CorporateTaxCase c) {
        return c.losses().netCapitalLossesTransferred().stream()
                .map(l -> {
                    LocalDate year = lossYear(c, l.yearsBefore());
                    return new Balance(year, l.amount(), rateOfTheYear(c, year));
                })
                .toList();
    }

    /**
     * The corporation's s. 38 fraction for its year ending on {@code year}: its own balance's of that year where it has
     * one (the request names a rate a loss year), else the law's, one half, for every year the request can give (a loss
     * year from 1988 to 2000 is refused); this year's and the next one half.
     */
    public static BigDecimal rateOfTheYear(CorporateTaxCase c, LocalDate year) {
        if (year.equals(c.taxYearEnd())) {
            return Schedule6.of(c).inclusionRate();
        }
        return own(c).stream()
                .filter(b -> b.lossYear().equals(year))
                .map(Balance::rate)
                .findFirst()
                .orElseGet(() -> c.inclusionRateOn(year));
    }

    /** Line 205 unrounded: a subsidiary's net capital losses deemed the corporation's (s. 88(1.2)), in full. */
    public static BigDecimal transferredInFull(CorporateTaxCase c) {
        return Amounts.sum(transferred(c).stream().map(Balance::inFull).toList());
    }

    /**
     * A subsidiary's net capital losses deemed of this year (s. 88(1.2)), in full: what lines 951 to 953 may carry back
     * beside the year's own (Schedule4).
     */
    public static BigDecimal ofThisYearInFull(CorporateTaxCase c) {
        return Amounts.sum(transferred(c).stream()
                .filter(b -> ofThisYear(c, b))
                .map(Balance::inFull)
                .toList());
    }

    /** The most line 332 can take of them: each at the year's fraction (s. 111(1.1)(a)(ii)). */
    public static BigDecimal deductible(CorporateTaxCase c) {
        return deductible(c, Schedule6.of(c).inclusionRate());
    }

    /** The most line 332 can take of them at {@code yearsRate}. */
    public static BigDecimal deductible(CorporateTaxCase c, BigDecimal yearsRate) {
        return Amounts.sum(carriedIn(c).stream()
                .filter(b -> !ofThisYear(c, b))
                .map(b -> b.atTheYearsRate(yearsRate))
                .toList());
    }

    /** Line 200, in full: each opening balance (own and carried back to the year) over its rate. */
    public static BigDecimal openingInFull(CorporateTaxCase c) {
        var balances = new ArrayList<>(own(c));
        var losses = c.losses();
        if (losses.capitalLossesCarriedBack().signum() > 0) {
            LocalDate nextEnd = c.taxYearEnd().plusYears(1);
            BigDecimal nextRate = c.inclusionRateOn(nextEnd);
            balances.add(new Balance(
                    nextEnd, Amounts.atTheCent(Amounts.times(losses.capitalLossesCarriedBack(), nextRate)), nextRate));
        }
        return Amounts.sum(balances.stream().map(Balance::inFull).toList());
    }

    /** Line 200, in full: each balance over its rate. */
    public static BigDecimal inFull(CorporateTaxCase c) {
        return Amounts.sum(carriedIn(c).stream().map(Balance::inFull).toList());
    }

    /**
     * Line 332's {@code deduction} taken from each balance, the oldest first, and A for each, worked exactly: each
     * balance's part at the year's rate, its balance × B/C, is a quotient (a balance at 0.6 gives a repeating decimal),
     * so what is left of the deduction for the last balance it reaches, and that A, are exact before A is written at the
     * cent, half up.
     */
    public static List<Claimed> claimed(CorporateTaxCase c, BigDecimal deduction) {
        return claimed(c, deduction, Schedule6.of(c).inclusionRate());
    }

    public static List<Claimed> claimed(CorporateTaxCase c, BigDecimal deduction, BigDecimal yearsRate) {
        var claimed = new ArrayList<Claimed>();
        BigDecimal b = yearsRate;
        Quotient left = Quotient.of(deduction);
        for (var balance : carriedIn(c)) {
            if (left.signum() <= 0 || ofThisYear(c, balance)) {
                claimed.add(new Claimed(balance, BigDecimal.ZERO));
                continue;
            }
            Quotient whole = Quotient.of(balance.amount().multiply(b), balance.rate());
            if (left.compareTo(whole) >= 0) {
                claimed.add(new Claimed(balance, balance.amount().setScale(2, RoundingMode.UNNECESSARY)));
                left = left.plus(new Quotient(whole.numerator().negate(), whole.denominator()));
            } else {
                BigDecimal a = new Quotient(
                                left.numerator().multiply(balance.rate()),
                                left.denominator().multiply(b))
                        .atTheCent()
                        .min(balance.amount());
                claimed.add(new Claimed(balance, a));
                left = Quotient.of(BigDecimal.ZERO);
            }
        }
        return claimed;
    }

    /**
     * Whether a balance is a loss of this year itself, a subsidiary's deemed of it (s. 88(1.2)): line 332 takes losses
     * "for taxation years preceding" it and following it alone (s. 111(1)(b)), so none of it; it closes the year with
     * the year's own, at its end.
     */
    private static boolean ofThisYear(CorporateTaxCase c, Balance b) {
        return b.lossYear().equals(c.taxYearEnd());
    }

    /**
     * The k-th taxation year's last day (TaxationYears), else full years a year at a time back past the given ends, as
     * TaxationYears.including counts them (PaymentsModel.fullYearBefore: twelve consecutive months, Interpretation Act
     * s. 37(1), a month's last day staying its last, so the year before one ending February 28, 2021 ends February 29,
     * 2020); k = 0 this year's, −1 the next's (TaxationYears.nextEnd).
     */
    public static LocalDate lossYear(CorporateTaxCase c, int k) {
        if (k <= 0) {
            return k == 0 ? c.taxYearEnd() : TaxationYears.nextEnd(c);
        }
        LocalDate end = TaxationYears.end(c, k);
        if (end != null) {
            return end;
        }
        var ends = TaxationYears.ends(c, k);
        LocalDate oldest = ends.isEmpty() ? c.taxYearStart().minusDays(1) : ends.getLast();
        LocalDate next = oldest.plusDays(1);
        for (int back = Math.max(ends.size(), 1); back < k; back++) {
            next = PaymentsModel.fullYearBefore(next);
        }
        return next.minusDays(1);
    }
}
