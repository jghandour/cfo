package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableSortedMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Fraction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.ValidationError;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Safe-income limit on intercorporate taxable dividends (ITA s. 55(2), s. 55(2.1)(c), s. 55(5)(f)): when a non-wind-up
 * intercorporate dividend specifies {@code safeIncome} and the taxable dividends received exceed it, the excess, but for
 * its part of the portion subject to Part IV not refunded in the series, is deemed not to be a dividend (s. 55(2)(a): no
 * s. 112(1) deduction, no Part IV tax, no GRIP) and is instead deemed to be a capital gain of the recipient corporation
 * (s. 55(2)(c)). Winding-up dividends between related corporations are
 * exempt under s. 55(3)(a).
 */
public final class SafeIncome {

    private SafeIncome() {}

    /**
     * Whether s. 55(2) reads the row by its payer's account: the payer, in the request, gives its safe income on hand at
     * the year's start, isn't winding up in the year, and the row isn't a winding-up's, gives none of its own, and
     * leaves the payer's figures to its return in the request (one given with them is read as given, and may be of
     * another of the payer's taxation years, whose account at its start isn't this one's).
     */
    static boolean byThePayersAccount(TaxableDividendReceived d, @Nullable CorporateTaxYear payer) {
        return payer != null
                && d.findPayer().isEmpty()
                && payer.findOpeningSafeIncome().isPresent()
                && payer.findWindUp().isEmpty()
                && !d.isOnWindingUp()
                && d.findSafeIncome().isEmpty();
    }

    /**
     * The request with each row s. 55(2) reads by its payer's account ({@link #byThePayersAccount}) given the payer's
     * safe income on hand attributable to the shares it's received on (s. 55(2.1)(c), (5)(f)(i)(B)). A convention, the
     * plan keeping one account a corporation: a holder's part is the opening in the proportion of the holder's taxable
     * dividends from it in the year to all the taxable dividends it paid (all of it where they're all the holder's),
     * the safe income per share where dividends are paid in proportion to the shares. What the payer paid counts the
     * separate taxable dividends s. 184(3)(c) makes of its capital dividends past its account ("deemed ... a separate
     * taxable dividend that became payable at the particular time"), and a holder's its portion of them (s.
     * 184(3)(d)(ii)), read from {@code response}, the year as worked with the parts before them (none: before it's
     * worked). A holder's own rows take its part in the order of their days ({@code receivedOn}, those with none last),
     * each at most its taxable dividends; a row a trust designated to it (s. 104(19)) is received on the trust's shares,
     * so takes its own part, at most its dividends too. A row giving its own safe income where the payer's account gives
     * it is refused ({@link #refused}) and read as giving none, so takes its part too: a refused claim is none claimed,
     * so what the year's other limits read (a winding-up's payout among them) is the account's.
     */
    static CorporateTaxRequest attributed(CorporateTaxRequest given, @Nullable CorporateTaxResponse response) {
        if (given.getCorporations().stream()
                .noneMatch(c -> c.findOpeningSafeIncome().isPresent())) {
            return given;
        }
        var request = withoutRefusedSafeIncome(given);
        var all = request.getCorporations();
        var byId = new LinkedHashMap<CorporationId, CorporateTaxYear>();
        all.forEach(c -> byId.put(c.getId(), c));
        return request.withCorporations(all.stream()
                .map(c -> {
                    var rows = new ArrayList<>(c.getDividendsReceived());
                    var payers = rows.stream()
                            .filter(d -> byThePayersAccount(d, byId.get(d.getFromCorporationId())))
                            .map(TaxableDividendReceived::getFromCorporationId)
                            .distinct()
                            .toList();
                    if (payers.isEmpty()) {
                        return c;
                    }
                    for (var payerId : payers) {
                        var payer = getRequired(byId, payerId);
                        var payerTax = response == null
                                ? null
                                : response.corporations().get(payerId);
                        Money opening = payer.findOpeningSafeIncome().orElseThrow();
                        Money paid = paid(payer, payerTax);
                        var own = new ArrayList<Integer>();
                        var received = new LinkedHashMap<Integer, Money>();
                        for (int k = 0; k < rows.size(); k++) {
                            var d = rows.get(k);
                            if (!d.getFromCorporationId().equals(payerId) || !byThePayersAccount(d, payer)) {
                                continue;
                            }
                            Money row = received(d, c, payer, request, response);
                            received.put(k, row);
                            if (d.findDesignatedByTrustId().isPresent()) {
                                if (row.isPositive()) {
                                    rows.set(
                                            k,
                                            d.toBuilder()
                                                    .safeIncome(part(opening, row, paid)
                                                            .min(row))
                                                    .build());
                                }
                            } else {
                                own.add(k);
                            }
                        }
                        Money total =
                                own.stream().map(k -> getRequired(received, k)).collect(Money.summing());
                        if (!total.isPositive()) {
                            continue;
                        }
                        own.sort(Comparator.comparing(
                                k -> rows.get(k).findReceivedOn().orElse(LocalDate.MAX)));
                        Money left = part(opening, total, paid);
                        for (int k : own) {
                            Money row = getRequired(received, k);
                            if (!row.isPositive()) {
                                continue;
                            }
                            Money taken = left.min(row);
                            rows.set(
                                    k, rows.get(k).toBuilder().safeIncome(taken).build());
                            left = left.minus(taken);
                        }
                    }
                    return c.withDividendsReceived(rows);
                })
                .toList());
    }

    /** {@code request} with each row's own safe income left out where its payer's account gives it (refused). */
    private static CorporateTaxRequest withoutRefusedSafeIncome(CorporateTaxRequest request) {
        var all = request.getCorporations();
        return request.withCorporations(all.stream()
                .map(c -> c.withDividendsReceived(c.getDividendsReceived().stream()
                        .map(d -> d.findSafeIncome().isPresent()
                                        && byThePayersAccount(
                                                d.withSafeIncome(null),
                                                all.stream()
                                                        .filter(o -> o.getId().equals(d.getFromCorporationId()))
                                                        .findFirst()
                                                        .orElse(null))
                                ? d.withSafeIncome(null)
                                : d)
                        .toList()))
                .toList());
    }

    /**
     * Whether {@code response} has a payer keeping its account pay separate taxable dividends (s. 184(3)(c)), which the
     * parts given before it was worked leave out ({@link #attributed}).
     */
    static boolean separateDividendsPaid(CorporateTaxRequest request, CorporateTaxResponse response) {
        return request.getCorporations().stream()
                .filter(c ->
                        c.findOpeningSafeIncome().isPresent() && c.findWindUp().isEmpty())
                .map(c -> response.corporations().get(c.getId()))
                .anyMatch(tax -> tax != null && tax.separateCapitalDividends().isPositive());
    }

    /**
     * The taxable dividends {@code payer} paid in the year: those declared, and its non-wind-up separate ones (s.
     * 184(3)(c)); any winding-up separate capital dividend is already in {@code windUp.nonEligibleDividend()}.
     */
    private static Money paid(CorporateTaxYear payer, @Nullable CorporateTax payerTax) {
        Money declared = taxable(payer.getDividendsPaid());
        return payerTax == null
                ? declared
                : declared.plus(
                        payerTax.separateCapitalDividends().minus(payerTax.separateCapitalDividendOnWindingUp()));
    }

    /** A row's taxable dividends: as given, and its portion of the payer's separate ones (s. 184(3)(d)(ii)). */
    private static Money received(
            TaxableDividendReceived d,
            CorporateTaxYear holder,
            CorporateTaxYear payer,
            CorporateTaxRequest request,
            @Nullable CorporateTaxResponse response) {
        Money given = taxable(d.getDividends());
        if (response == null) {
            return given;
        }
        var payerTax = response.corporations().get(payer.getId());
        var holderTax = response.corporations().get(holder.getId());
        if (payerTax == null || holderTax == null) {
            return given;
        }
        return given.plus(
                DividendsAsReceived.of(d, holder, request.getYear(), payerTax, payer, holderTax.partIVTaxRate())
                        .separateCapital());
    }

    /**
     * Safe income on hand attributed to a trust-designated taxable dividend across year ends (ITA s. 55(2), matching
     * {@link #attributed} for designated rows): the payer's opening safe income in proportion to the received taxable
     * dividends over the payer's total taxable dividends paid, capped at the received taxable dividends.
     */
    public static Money trustPart(Money openingSafeIncome, Money receivedTaxable, Money payerTaxableDividendsPaid) {
        return part(openingSafeIncome, receivedTaxable, payerTaxableDividendsPaid)
                .min(receivedTaxable);
    }

    /**
     * Safe income on hand attributable to a holder's taxable dividends from a payer by day for days falling in
     * {@code holderYear} (ITA s. 55(2.1)(c), (5)(f)(i)(B)): shares {@code opening} in proportion to the holder's
     * taxable dividends over {@code totalPaid} and consumes it in ascending date order.
     */
    public static Map<LocalDate, Money> attributedByDay(
            Money opening, SortedMap<LocalDate, Money> toHolderByDay, Money totalPaid, TaxYear holderYear) {
        Money totalToHolder = Money.sum(toHolderByDay.values());
        Money left = part(opening, totalToHolder, totalPaid);
        var byDay = new LinkedHashMap<LocalDate, Money>();
        for (var entry : toHolderByDay.entrySet()) {
            Money taken = left.min(entry.getValue());
            left = left.minus(taken);
            if (holderYear.contains(entry.getKey())) {
                byDay.put(entry.getKey(), taken);
            }
        }
        return byDay;
    }

    /**
     * Of {@code opening}, the part {@code received} takes of the taxable dividends {@code paid}: none of an account a
     * loss left below nil.
     */
    private static Money part(Money opening, Money received, Money paid) {
        Money onHand = opening.atLeastZero();
        return !paid.isPositive() || received.compareTo(paid) >= 0 ? onHand : onHand.times(Ratio.of(received, paid));
    }

    private static Money taxable(Dividends dividends) {
        return dividends.eligible().plus(dividends.nonEligible());
    }

    /**
     * {@code response} with each corporation that gives its opening safe income on hand given its account for the
     * year ({@link #account}) and each holder's part of it ({@code attributed}'s rows).
     */
    static CorporateTaxResponse withAccounts(CorporateTaxRequest attributed, CorporateTaxResponse response) {
        var all = attributed.getCorporations();
        if (all.stream().noneMatch(c -> c.findOpeningSafeIncome().isPresent())) {
            return response;
        }
        var byId = new LinkedHashMap<CorporationId, CorporateTaxYear>();
        all.forEach(c -> byId.put(c.getId(), c));
        var corporations = new LinkedHashMap<CorporationId, CorporateTax>();
        response.corporations().forEach((id, tax) -> {
            var c = byId.get(id);
            var opening = c == null ? null : c.findOpeningSafeIncome().orElse(null);
            if (c == null || opening == null) {
                corporations.put(id, tax);
                return;
            }
            var holders = new ArrayList<SafeIncomeOfAHolder>();
            for (var holder : all) {
                for (var d : holder.getDividendsReceived()) {
                    if (d.getFromCorporationId().equals(id) && byThePayersAccount(d.withSafeIncome(null), c)) {
                        d.findSafeIncome()
                                .ifPresent(safe -> holders.add(SafeIncomeOfAHolder.builder()
                                        .corporationId(holder.getId())
                                        .designatedByTrustId(
                                                d.findDesignatedByTrustId().orElse(null))
                                        .receivedOn(d.findReceivedOn().orElse(null))
                                        .safeIncome(safe)
                                        .build()));
                    }
                }
            }
            corporations.put(
                    id,
                    tax.toBuilder()
                            .safeIncomeOnHand(account(opening, c, tax))
                            .safeIncomeByHolder(holders)
                            .build());
        });
        return response.withCorporations(corporations);
    }

    /**
     * The year's safe income on hand: the opening, plus the year's income earned or realized that could reasonably be
     * considered to contribute to the gain on its shares (s. 55(2.1)(c)), less the taxable dividends it paid, which take
     * the opening down to nil at most: the year's income enters at the year's end, so the year's dividends read the
     * opening alone, as its holders' parts do. What it paid counts its separate taxable dividends (s. 184(3)(c)) and
     * what its winding-up deems it to pay as a dividend (s. 84(2)). The income is s. 55(5)(c)'s, its income for the year (T2 line 300); what it pays away
     * contributes to no gain, so off it come the year's tax as paid (line 770 less the dividend refund, with Part III
     * tax), its gifts (Schedule 1 line 112) and its meals and entertainment not deductible (line 121). A loss comes off
     * too, below nil if it's larger (the period's income nets it), which later income makes up first.
     */
    static NotionalAccountYear account(Money opening, CorporateTaxYear c, CorporateTax tax) {
        var lines = tax.schedule1();
        Money earned =
                tax.netIncome().minus(tax.netTax()).minus(lines.donations()).minus(lines.mealsAndEntertainment());
        Money paid = paid(c, tax);
        var windUp = tax.windUp();
        if (windUp != null) {
            paid = paid.plus(windUp.eligibleDividend()).plus(windUp.nonEligibleDividend());
        }
        Money taken = paid.min(opening.atLeastZero());
        return NotionalAccountYear.builder()
                .opening(opening)
                .additions(earned)
                .reductions(taken)
                .closing(opening.plus(earned).minus(taken))
                .build();
    }

    /**
     * @param dated of the capital gain, what rows given the day they were received realize then, by day (Folio
     *     S3-F2-C1 ¶1.31.1); the rest is the year end's
     */
    @Builder
    record Applied(CorporateTaxYear corporation, Money capitalGain, SortedMap<LocalDate, Money> dated) {
        Applied {
            requireNonNull(corporation);
            requireNonNull(capitalGain);
            dated = unmodifiableSortedMap(new TreeMap<>(dated));
        }
    }

    /**
     * The year's s. 55(2) gain among its capital gains (Schedule 6's other properties): the dividends it received are
     * taken less it where they're read ({@link DividendsAsReceived}), each once.
     */
    static Applied apply(
            Year year,
            CorporateTaxYear c,
            Map<CorporationId, CorporateTax> payers,
            List<CorporateTaxYear> all,
            Fraction partIVRate) {
        boolean any = c.getDividendsReceived().stream()
                .anyMatch(d -> !d.isOnWindingUp() && d.findSafeIncome().isPresent());
        if (!any) {
            return none(c);
        }
        Money totalExcess = Money.ZERO;
        var dated = new TreeMap<LocalDate, Money>();
        for (var d : c.getDividendsReceived()) {
            if (d.isOnWindingUp() || d.findSafeIncome().isEmpty()) {
                continue;
            }
            var payerId = d.getFromCorporationId();
            var payerYear = all.stream()
                    .filter(o -> o.getId().equals(payerId))
                    .findFirst()
                    .orElse(null);
            Money rowGain = DividendsAsReceived.of(d, c, year, payers.get(payerId), payerYear, partIVRate)
                    .capitalGain();
            totalExcess = totalExcess.plus(rowGain);
            if (rowGain.isPositive()) {
                d.findReceivedOn().ifPresent(day -> dated.merge(day, rowGain, Money::plus));
            }
        }
        if (!totalExcess.isPositive()) {
            return none(c);
        }
        // The statements' gain on disposal written out first: the deemed gain is none of the books' (Schedule 1 lines
        // 401 and 111), given or not.
        Money books = c.disposalsOnTheStatements();
        var inv = c.getInvestmentIncome();
        var updatedInv = inv.toBuilder().capitalGains(inv.getCapitalGains().plus(totalExcess));
        Money gain = totalExcess;
        inv.findSchedule6()
                .ifPresent(s6 -> updatedInv.schedule6(s6.toBuilder()
                        .otherProperties(s6.getOtherProperties().plus(gain.roundedToDollar()))
                        .build()));
        return Applied.builder()
                .corporation(c.toBuilder()
                        .gainOnDisposalOfAssets(books.atLeastZero())
                        .lossOnDisposalOfAssets(books.negate().atLeastZero())
                        .investmentIncome(updatedInv.build())
                        .build())
                .capitalGain(totalExcess)
                .dated(dated)
                .build();
    }

    private static Applied none(CorporateTaxYear c) {
        return Applied.builder()
                .corporation(c)
                .capitalGain(Money.ZERO)
                .dated(new TreeMap<>())
                .build();
    }

    /**
     * s. 55(2) on a dividend as received, the payer's elections applied (s. 185.1(2)(c) and s. 184(3)(d) deem the holder
     * to receive its portions once, and s. 55(5)(f) splits the dividend so received): where its taxable dividends exceed
     * the safe income given, (5)(f)(ii)'s excess is what (2) reaches, and of it "the amount of the dividend (other than
     * the portion of it, if any, subject to tax under Part IV that is not refunded as a consequence of the payment of a
     * dividend by a corporation where the payment is part of the series ...)" is no dividend received ((a)) but a gain
     * ((c)) ({@link #gain}), taken from the non-eligible first, then the eligible; capital dividends aren't taxable
     * dividends, so stay. Not on a winding-up payout (s. 55(3)(a)).
     *
     * @param payer     the payer's return, if it's in the request (a connected one's refund decides the Part IV)
     * @param payerYear the payer's year as asked, if it's in the request
     */
    static DividendsAsReceived within(
            TaxableDividendReceived d,
            CorporateTaxYear holder,
            DividendsAsReceived asElected,
            @Nullable CorporateTax payer,
            @Nullable CorporateTaxYear payerYear,
            Fraction partIVRate) {
        var safe = d.findSafeIncome();
        var received = asElected.dividends();
        Money taxable = received.eligible().plus(received.nonEligible());
        if (d.isOnWindingUp() || safe.isEmpty() || taxable.compareTo(safe.get()) <= 0) {
            return asElected;
        }
        Money excess = taxable.minus(safe.get());
        Money gain = gain(excess, taxable, partIV(d, holder, taxable, payer, payerYear, partIVRate), d, partIVRate);
        Money nonEligibleCut = received.nonEligible().min(gain);
        Money eligibleCut = gain.minus(nonEligibleCut);
        return asElected.toBuilder()
                .dividends(received.toBuilder()
                        .eligible(received.eligible().minus(eligibleCut))
                        .nonEligible(received.nonEligible().minus(nonEligibleCut))
                        .build())
                .capitalGain(gain)
                .build();
    }

    /**
     * The Part IV tax in respect of the dividend as received, before s. 55(2) deems any of it no dividend and before the
     * year's losses reduce Part IV (s. 186(1)(c), (d)), in dollars, exact: from a payer it isn't connected with, 38 1/3%
     * of it (s. 186(1)(a)); from a connected one, its share of the payer's dividend refund (s. 186(1)(b): the refund over
     * the taxable dividends the payer paid, Schedule 3's columns J and I, as their lines write them).
     */
    static Ratio partIV(
            TaxableDividendReceived d,
            CorporateTaxYear holder,
            Money taxable,
            @Nullable CorporateTax payer,
            @Nullable CorporateTaxYear payerYear,
            Fraction partIVRate) {
        if (!Connection.connected(holder, d)) {
            return Ratio.inDollars(taxable).times(Ratio.of(partIVRate.numerator(), partIVRate.denominator()));
        }
        var figures =
                d.findPayer().orElseGet(() -> T2Schedule3.payer(requireNonNull(payer), requireNonNull(payerYear)));
        Money paid = figures.getTaxableDividendsPaid().roundedToDollar();
        if (!paid.isPositive()) {
            return Ratio.ZERO;
        }
        return Ratio.inDollars(taxable).times(Ratio.of(figures.dividendRefund().roundedToDollar(), paid));
    }

    /**
     * Of the excess, the gain: the excess less its part of the portion of the dividend subject to Part IV that isn't
     * refunded in the series (the Part IV in respect of the dividend less {@code partIVRefundedInTheSeries}, over the
     * 38 1/3% it is levied at on a dividend, s. 186(1)(a)). That portion is shared between (5)(f)'s two dividends pro
     * rata to their amounts, as the Part IV in respect of the dividend is (s. 186(1)(b) a proportion of each dollar,
     * (a) the same on each): a reading, the words giving the dividend's portion, not which of its parts bears it. At
     * the cent, half up (the law gives no rounding; the response holds cents).
     */
    private static Money gain(
            Money excess, Money taxable, Ratio partIV, TaxableDividendReceived d, Fraction partIVRate) {
        Ratio notRefunded = partIV.minus(
                        Ratio.inDollars(d.findPartIVRefundedInTheSeries().orElse(Money.ZERO)))
                .atLeastZero();
        Ratio subject = notRefunded.dividedBy(Ratio.of(partIVRate.numerator(), partIVRate.denominator()));
        Ratio excluded = Ratio.inDollars(excess)
                .times(subject)
                .dividedBy(Ratio.inDollars(taxable))
                .min(Ratio.inDollars(excess));
        return Money.ofDollars(Ratio.inDollars(excess).minus(excluded));
    }

    /**
     * What a request gives of {@code partIVRefundedInTheSeries} and {@code receivedOn} that s. 55(2) can't read: on a
     * row without safe income, its own or its payer's account's (no s. 55(2) to apply them to), or the Part IV refunded
     * past the Part IV in respect of the dividend as received ({@link #partIV}); and a row's own safe income where its
     * payer's account gives it.
     */
    static List<ValidationError> refused(CorporateTaxRequest given, CorporateTaxResponse response) {
        var errors = new ArrayList<ValidationError>();
        var request = attributed(given, response);
        var all = request.getCorporations();
        for (int i = 0; i < all.size(); i++) {
            var c = all.get(i);
            var rows = c.getDividendsReceived();
            var givenRows = given.getCorporations().get(i).getDividendsReceived();
            for (int k = 0; k < rows.size(); k++) {
                var d = rows.get(k);
                var payerId = d.getFromCorporationId();
                var payerYear = all.stream()
                        .filter(o -> o.getId().equals(payerId))
                        .findFirst()
                        .orElse(null);
                if (givenRows.get(k).findSafeIncome().isPresent()
                        && byThePayersAccount(givenRows.get(k).withSafeIncome(null), payerYear)) {
                    errors.add(ValidationError.of(
                            "corporations[" + i + "].dividendsReceived[" + k + "].safeIncome",
                            "must be left out where the payer gives its openingSafeIncome: its account gives each"
                                    + " holder's part"));
                }
                if (d.findReceivedOn().isPresent()
                        && (d.findSafeIncome().isEmpty() || d.isOnWindingUp())
                        && !byThePayersAccount(givenRows.get(k), payerYear)) {
                    errors.add(ValidationError.of(
                            "corporations[" + i + "].dividendsReceived[" + k + "].receivedOn",
                            "must be given only with safeIncome or from a payer that gives its openingSafeIncome: s."
                                    + " 55(2) is what reads it"));
                }
                var refunded = d.findPartIVRefundedInTheSeries();
                if (refunded.isEmpty() || !refunded.get().isPositive()) {
                    continue;
                }
                String field = "corporations[" + i + "].dividendsReceived[" + k + "].partIVRefundedInTheSeries";
                if (d.findSafeIncome().isEmpty() || d.isOnWindingUp()) {
                    errors.add(ValidationError.of(
                            field,
                            "must be given only with safeIncome or from a payer that gives its openingSafeIncome: s."
                                    + " 55(2) is what reads it"));
                    continue;
                }
                var payer = response.corporations().get(payerId);
                Fraction rate = getRequired(response.corporations(), c.getId()).partIVTaxRate();
                var asElected = DividendsAsReceived.of(
                                d.toBuilder().safeIncome(null).build(), c, request.getYear(), payer, payerYear, rate)
                        .dividends();
                Money taxable = asElected.eligible().plus(asElected.nonEligible());
                if (Ratio.inDollars(refunded.get()).compareTo(partIV(d, c, taxable, payer, payerYear, rate)) > 0) {
                    errors.add(ValidationError.of(
                            field,
                            "must be at most the Part IV tax in respect of the dividend (s. 186(1)): s. 55(2) leaves a"
                                    + " dividend the portion subject to it not refunded"));
                }
            }
        }
        return errors;
    }
}
