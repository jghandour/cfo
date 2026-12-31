package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Fraction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A dividend received as the holder receives it in law, the payer's elections applied: from a payer in the request, its
 * eligible ones as s. 185.1(2)(c) has them and its capital ones as s. 184(3)(d) has them; from a payer outside it,
 * given with its figures, or designated to it by a trust (s. 104(19): the trust, the shareholder (c) and (d) deem to
 * receive the separate dividends, designates what it received), as the request gives them (entered already so); the
 * holder's part of its winding-up payout as the payout splits it ({@code onWindingUp}). Then, where s. 55(2) applies,
 * what it deems no dividend received left out ({@link SafeIncome}).
 *
 * @param dividends        as received: the separate taxable dividends among the non-eligible, less what s. 55(2) deems
 *                         no dividend
 * @param separateCapital  of the capital dividends given as received, the separate taxable dividends s. 184(3)(d)(ii)
 *                         has received instead
 * @param separateByDay    those, by the day the payer's original dividend became payable, when (d)(ii) has them
 *                         received
 * @param capitalGain      what s. 55(2) deems no dividend received and a gain instead ((a), (c)): of the taxable
 *                         dividends as received, the excess over the safe income given
 */
@Builder(toBuilder = true)
public record DividendsAsReceived(
        Dividends dividends, Money separateCapital, SortedMap<LocalDate, Money> separateByDay, Money capitalGain) {

    public DividendsAsReceived {
        requireNonNull(dividends);
        requireNonNull(separateCapital);
        requireNonNull(capitalGain);
        separateByDay = Collections.unmodifiableSortedMap(new TreeMap<>(separateByDay));
    }

    /**
     * The dividend as the receiver has it, from the payer's return where the request holds it.
     *
     * @param holder    the receiver's year as asked
     * @param year      the request's year, the one the receiver's taxation year ends in
     * @param payer     the payer's return, if it's in the request
     * @param payerYear the payer's year as asked, if it's in the request
     * @param partIVRate the holder's Part IV rate (s. 186(1)(a)), for the portion of it s. 55(2) leaves a dividend
     */
    public static DividendsAsReceived of(
            TaxableDividendReceived received,
            CorporateTaxYear holder,
            Year year,
            @Nullable CorporateTax payer,
            @Nullable CorporateTaxYear payerYear,
            Fraction partIVRate) {
        return SafeIncome.within(
                received, holder, asElected(received, holder, year, payer, payerYear), payer, payerYear, partIVRate);
    }

    /** As the holder receives it with the payer's elections applied, before s. 55(2). */
    private static DividendsAsReceived asElected(
            TaxableDividendReceived received,
            CorporateTaxYear holder,
            Year year,
            @Nullable CorporateTax payer,
            @Nullable CorporateTaxYear payerYear) {
        var given = received.getDividends();
        if (received.findPayer().isPresent()
                || received.findDesignatedByTrustId().isPresent()
                || received.isOnWindingUp()
                || payer == null
                || payerYear == null) {
            return builder()
                    .dividends(given)
                    .separateCapital(Money.ZERO)
                    .separateByDay(new TreeMap<>())
                    .capitalGain(Money.ZERO)
                    .build();
        }
        var eligibleSplit = withEligibleSeparate(received, payer, payerYear);
        var byDay = received.getCapitalDividends().isEmpty()
                ? inTheHoldersYear(given.capital(), payer, holder.taxYear(year))
                : byOriginalDividend(received.getCapitalDividends(), payer);
        Money separate = Money.sum(byDay.values());
        return builder()
                .dividends(eligibleSplit.toBuilder()
                        .capital(eligibleSplit.capital().minus(separate))
                        .nonEligible(eligibleSplit.nonEligible().plus(separate))
                        .build())
                .separateCapital(separate)
                .separateByDay(byDay)
                .capitalGain(Money.ZERO)
                .build();
    }

    /**
     * s. 185.1(2)(c): where the payer elected on its excessive designation, its pro rata portion of the separate taxable
     * dividend (line 180, (b)) is received not eligible and only the rest of its eligible dividend ((a)) eligible, the
     * portion its share of the eligible dividends the payer designated, as paid, at the cent (d), not line 150's dollars. Line 180 is at most the
     * excessive designation (Schedule 53), itself at most line 150, so the portion is at most what it received. With
     * no claims by original dividend, line 180 is one undated total, and the portion is of it: the law's arithmetic,
     * not a rule choosing anything. A payout on the winding-up is no original dividend of it: designated within the
     * GRIP, nothing is claimed on it, and it goes to the wind-up's holders, not into dividends received before it.
     */
    private static Dividends withEligibleSeparate(
            TaxableDividendReceived received, CorporateTax payer, CorporateTaxYear payerYear) {
        var dividends = received.getDividends();
        var designation = payer.schedule55();
        if (!payer.separateDividend().isGreaterThan(Money.ZERO)) {
            return dividends;
        }
        Money paid = payerYear.getDividendsPaid().eligible();
        Money separate = received.getEligibleDividends().isEmpty()
                        || payerYear.getExcessiveDesignationClaims().isEmpty()
                ? T2Schedule53.separatePart(
                        dividends.eligible(),
                        paid.minus(payerYear.getPaidOnWindingUp().eligible()),
                        T2Schedule53.separateDividend(payerYear, designation.excessiveDesignation(), paid))
                : byOriginalDividend(received.getEligibleDividends(), payerYear, designation.excessiveDesignation());
        return dividends.toBuilder()
                .eligible(dividends.eligible().minus(separate))
                .nonEligible(dividends.nonEligible().plus(separate))
                .build();
    }

    /**
     * s. 185.1(2)(c), (d), each original dividend given: the holder's part of the eligible dividends the payer paid that
     * day is its pro rata portion of them, so of the amounts claimed on them ((b)'s separate dividend); none claimed that
     * day, none. Dividends paid the same day are taken together.
     */
    private static Money byOriginalDividend(
            List<EligibleDividendReceived> received, CorporateTaxYear payerYear, Money excess) {
        Money eligible = payerYear.getDividendsPaid().eligible();
        Money separate = Money.ZERO;
        for (var dividend : received) {
            var thatDay = payerYear.getExcessiveDesignationClaims().stream()
                    .filter(claim -> claim.getDate().equals(dividend.getDate()))
                    .toList();
            WorkingMoney claimed = thatDay.stream()
                    .map(claim -> T2Schedule53.claimed(claim, excess, eligible))
                    .collect(WorkingMoney.summing());
            if (claimed.isPositive()) {
                Money paid = thatDay.stream()
                        .map(ExcessiveDesignationClaim::getEligibleDividend)
                        .collect(Money.summing());
                separate = separate.plus(T2Schedule53.separatePart(dividend.getAmount(), paid, claimed));
            }
        }
        return separate;
    }

    /**
     * s. 184(3)(d): where the payer elected its capital dividends' excess over its CDA a separate taxable dividend ((c)),
     * the holder is deemed not to have received the original dividend but its proportion of the capital dividend ((a))
     * and of the separate one, which is received a taxable dividend not eligible (none designated, s. 89(14)) and not
     * excluded from income by s. 83(2), so not added to the CDA (s. 89(1) "capital dividend account" (b)). With no
     * original dividends given, what it received is of the payer's capital dividends that became payable in its own
     * taxation year (their T2054s' line 100), but for one paid on the winding-up, which goes to the wind-up's holders
     * already split as (d)(ii) has it (its excess among their non-eligible), and its proportion ((d)(ii): its shares at that time over those outstanding) of each is taken as the same: its share of them; the excess elected on those days is part of them,
     * so a positive excess means some were payable.
     */
    private static SortedMap<LocalDate, Money> inTheHoldersYear(Money capital, CorporateTax payer, TaxYear holderYear) {
        var elected = payer.excessCapitalDividendsByDay().stream()
                .filter(e -> e.separateDividend() && !e.onWindingUp())
                .filter(e -> holderYear.contains(e.date()))
                .toList();
        Money all = elected.stream().map(ExcessCapitalDividend::amount).collect(Money.summing());
        var byDay = new TreeMap<LocalDate, Money>();
        if (!all.isGreaterThan(Money.ZERO)) {
            return byDay;
        }
        Money payable = payer.capitalDividendElections().stream()
                .filter(e -> !e.onWindingUp() && holderYear.contains(e.payable()))
                .map(T2054::dividend)
                .collect(Money.summing());
        Money separate = separatePart(capital, payable, all);
        // Spread over the days in time: each day's the share so far at the cent, half up, less the days before.
        Money soFar = Money.ZERO;
        Money given = Money.ZERO;
        for (var excess : elected) {
            soFar = soFar.plus(excess.amount());
            Money upTo = separate.proRata(soFar, all).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            byDay.merge(excess.date(), upTo.minus(given), Money::plus);
            given = upTo;
        }
        return byDay;
    }

    /**
     * s. 184(3)(d)(ii), each original dividend given: the holder's part of the capital dividends that became payable that
     * day (their T2054s' line 100, one paid on the winding-up not among them) is its proportion of them, so of that
     * day's separate dividend; none past the account that day, none. Dividends payable the same day are taken together, as the account is tested.
     */
    private static SortedMap<LocalDate, Money> byOriginalDividend(
            List<CapitalDividendReceived> received, CorporateTax payer) {
        var byDay = new TreeMap<LocalDate, Money>();
        for (var dividend : received) {
            var thatDay = payer.excessCapitalDividendsByDay().stream()
                    .filter(e -> e.date().equals(dividend.getDate()))
                    .toList();
            Money elected = thatDay.stream()
                    .filter(e -> e.separateDividend() && !e.onWindingUp())
                    .map(ExcessCapitalDividend::amount)
                    .collect(Money.summing());
            if (elected.isGreaterThan(Money.ZERO)) {
                Money paid = payer.capitalDividendElections().stream()
                        .filter(e -> !e.onWindingUp() && e.payable().equals(dividend.getDate()))
                        .map(T2054::dividend)
                        .collect(Money.summing());
                byDay.merge(dividend.getDate(), separatePart(dividend.getAmount(), paid, elected), Money::plus);
            }
        }
        return byDay;
    }

    /**
     * s. 184(3)(d)(ii): of what the holder received of dividends {@code paid}, its proportion of the separate taxable
     * dividend {@code excess} ((c)), its proportion of the capital part ((a)) the rest: the two at the cent by the
     * largest remainder (docs/model/conventions.md), the capital part first.
     */
    private static Money separatePart(Money received, Money paid, Money excess) {
        var kinds = new LinkedHashMap<String, WorkingMoney>();
        kinds.put("capital", paid.minus(excess).toWorking());
        kinds.put("separate", excess.toWorking());
        return requireNonNull(received.sharedAmongByFigures(kinds).get("separate"));
    }
}
