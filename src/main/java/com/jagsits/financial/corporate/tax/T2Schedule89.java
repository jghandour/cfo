package com.jagsits.financial.corporate.tax;

import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;

/**
 * The capital dividend account (Schedule 89, s. 89(1)) and the capital dividends paid past it, with their Part III tax
 * (s. 184(2)).
 *
 * @param woundUpSubsidiaries Part 2A: each subsidiary wound up into it in the year, its account's components
 * @param excessCapital what of each capital dividend was past the CDA immediately before it became payable
 * @param excessByDay   each day's
 * @param beforeDividends the CDA immediately before each day's capital dividends, none of the year's paid, from the
 *                      first day the year's events move it from its opening on
 * @param elections     each capital dividend's T2054: the day it became payable, the dividend, the CDA immediately
 *                      before and what of it was past
 * @param separate      of the excess, what s. 184(3) makes a separate taxable dividend: no Part III tax on it
 * @param closingBalance the account at the year end as a working figure: the form's line 430 is its dollar
 * @param netGains      the CDA's gains part at year end: the non-taxable part of every capital gain less the
 *                      non-allowable part of every capital loss, negative while the losses are larger
 * @param capitalDividendsReceived the CDA's capital dividends received ((b)) at year end, since it began
 * @param capitalDividendsPaid the capital dividends that became payable at year end, since it began, as the account
 *                      takes them off (what was past it no part of it)
 */
@Builder(toBuilder = true)
record T2Schedule89(
        T2Schedule89Additions additions,
        List<T2Schedule89Lines.WoundUpSubsidiary> woundUpSubsidiaries,
        Money excessCapital,
        List<ExcessCapitalDividend> excessByDay,
        List<CdaBeforeDividends> beforeDividends,
        List<T2054> elections,
        Money separate,
        Rate partIIITaxRate,
        Money partIIITax,
        NotionalAccountYear cda,
        WorkingMoney closingBalance,
        Money netGains,
        Money lifeInsurancePart,
        Money capitalDividendsReceived,
        Money capitalDividendsPaid,
        List<Warning> warnings) {

    T2Schedule89 {
        requireNonNull(additions);
        woundUpSubsidiaries = List.copyOf(woundUpSubsidiaries);
        requireNonNull(excessCapital);
        excessByDay = List.copyOf(excessByDay);
        beforeDividends = List.copyOf(beforeDividends);
        elections = List.copyOf(elections);
        requireNonNull(separate);
        requireNonNull(partIIITaxRate);
        requireNonNull(partIIITax);
        requireNonNull(cda);
        requireNonNull(closingBalance);
        requireNonNull(netGains);
        requireNonNull(lifeInsurancePart);
        requireNonNull(capitalDividendsReceived);
        requireNonNull(capitalDividendsPaid);
        warnings = List.copyOf(warnings);
    }

    /**
     * Its lines, each written in whole dollars: line 160 for each day capital dividends became payable, all that day's
     * (its T2054s' line 100), and line 430, the account at the year end, nil at least.
     */
    T2Schedule89Lines lines() {
        if (elections.isEmpty()) {
            return T2Schedule89Lines.builder()
                    .capitalDividendsPayable(List.of())
                    .woundUpSubsidiaries(woundUpSubsidiaries)
                    .balance(closingBalance.atLeastZero().toMoney(Precision.DOLLARS, RoundingMode.HALF_UP))
                    .build();
        }
        var byDay = new TreeMap<LocalDate, Money>();
        elections.forEach(e -> byDay.merge(e.payable(), e.dividend(), Money::plus));
        var payable = new ArrayList<T2Schedule89Lines.CapitalDividendsPayable>(byDay.size());
        for (var day : byDay.entrySet()) {
            payable.add(T2Schedule89Lines.CapitalDividendsPayable.builder()
                    .date(day.getKey())
                    .capitalDividends(day.getValue().roundedToDollar())
                    .build());
        }
        return T2Schedule89Lines.builder()
                .capitalDividendsPayable(payable)
                .woundUpSubsidiaries(woundUpSubsidiaries)
                .balance(closingBalance.atLeastZero().toMoney(Precision.DOLLARS, RoundingMode.HALF_UP))
                .build();
    }

    /** @param safeIncomeGains what s. 55(2)(c) deems gains on dividends received on a given day, by day */
    @Builder(toBuilder = true)
    record Context(
            Year year,
            LawChanges law,
            CorporateTaxTables.Federal fed,
            T2Schedule6 gains,
            T2Schedule3 received,

            @SharedMutable("transient read-once parameter record")
            SortedMap<LocalDate, Money> safeIncomeGains) {
        Context {
            requireNonNull(year);
            requireNonNull(law);
            requireNonNull(fed);
            requireNonNull(gains);
            requireNonNull(received);
            requireNonNull(safeIncomeGains);
        }
    }

    static T2Schedule89 of(Context context, CorporateTaxYear c) {
        Year year = context.year();
        var law = context.law();
        var fed = context.fed();
        var gains = context.gains();
        var received = context.received();
        var safeIncomeGains = context.safeIncomeGains();
        var opening = c.getOpening().getNotionalAtStart();
        var days = days(year, c, gains.gains(), gains.giftedGains(), received, safeIncomeGains);
        var walk = CdaByDay.walk(opening, day -> T2Schedule6.nonTaxableShare(day, law, fed), days);
        var account = walk.account();
        var excessByDay = walk.excessByDay();
        var beforeDividends = walk.beforeDividends();
        var elections = walk.elections();
        var woundUp = woundUp(c);
        Money transferredGains = Money.ZERO;
        Money transferredReceived = Money.ZERO;
        Money transferredPaid = Money.ZERO;
        for (var s : woundUp) {
            transferredGains = transferredGains.plus(s.capitalGains());
            transferredReceived = transferredReceived.plus(s.capitalDividendsReceived());
            transferredPaid = transferredPaid.plus(s.capitalDividendsPayable());
        }
        Money fromThem = Money.ZERO;
        for (var r : c.getReceivedOnWindingUp()) {
            fromThem = fromThem.plus(r.capitalDividendsFromIt());
        }
        WorkingMoney ownNetGains = account.ownNetGains();
        WorkingMoney netGains = ownNetGains.plus(transferredGains.toWorking());
        // Its own additions, as if no subsidiary had been wound up into it; the account's, with Part 2A's parts joined
        // to its own, (a) and (d) each in it only above zero together.
        var additions = T2Schedule89Additions.builder()
                .capitalGains(CdaByDay.written(CdaByDay.fromGains(opening, ownNetGains)))
                .capitalDividendsReceived(received.capitalReceived().minus(fromThem))
                .lifeInsurance(account.ownLifeInsurance())
                .build();
        Money added = CdaByDay.written(CdaByDay.fromGains(opening, netGains))
                .plus(additions.capitalDividendsReceived())
                .plus(transferredReceived)
                .plus(account.lifeInsurance());
        Money paid = c.getDividendsPaid().capital();
        Money excess = Money.ZERO;
        Money separate = Money.ZERO;
        for (var e : excessByDay) {
            excess = excess.plus(e.amount());
            if (e.separateDividend()) {
                separate = separate.plus(e.amount());
            }
        }
        Money taxed = excess.minus(separate);
        WorkingMoney closing = opening.cda()
                .toWorking()
                .plus(CdaByDay.fromGains(opening, netGains))
                .plus(additions
                        .capitalDividendsReceived()
                        .plus(transferredReceived)
                        .toWorking())
                .plus(account.lifeInsurance().toWorking())
                .minus(paid.minus(excess).plus(transferredPaid).toWorking());
        Rate rate = fed.getPartIIITaxRate();
        Money partIIITax = Money.ZERO;
        if (taxed.isPositive()) {
            for (var day : excessByDay) {
                if (!day.separateDividend()) {
                    partIIITax =
                            partIIITax.plus(day.amount().times(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                }
            }
        }
        return T2Schedule89.builder()
                .additions(additions)
                .woundUpSubsidiaries(woundUp)
                .excessCapital(excess)
                .excessByDay(excessByDay)
                .beforeDividends(beforeDividends)
                .elections(elections)
                .partIIITaxRate(rate)
                .separate(separate)
                .partIIITax(partIIITax)
                .cda(NotionalAccountYear.builder()
                        .opening(opening.cda())
                        .additions(added)
                        .reductions(paid.minus(excess).plus(transferredPaid))
                        .closing(CdaByDay.written(closing))
                        .build())
                .closingBalance(closing)
                .netGains(CdaByDay.written(netGains))
                .lifeInsurancePart(account.insurance().plus(account.transferredInsurance()))
                .capitalDividendsReceived(opening.cdaCapitalDividendsReceived()
                        .plus(additions.capitalDividendsReceived())
                        .plus(transferredReceived))
                .capitalDividendsPaid(opening.cdaCapitalDividendsPaid()
                        .plus(paid.minus(excess))
                        .plus(transferredPaid))
                .warnings(
                        taxed.isPositive()
                                ? List.of(c.warning(
                                        year,
                                        "EXCESSIVE_CAPITAL_DIVIDEND",
                                        taxed,
                                        "%s paid capital dividends beyond its CDA: Part III tax on the excess (ITA s."
                                                + " 184(2)), unless it elects to treat it as a separate taxable dividend"
                                                + " (s. 184(3))."))
                                : List.of())
                .build();
    }

    /**
     * Part 2A: each subsidiary wound up into it in the year, its account's components as its return gives them, the
     * capital dividends that became payable by it less those it paid to this corporation.
     */
    private static List<T2Schedule89Lines.WoundUpSubsidiary> woundUp(CorporateTaxYear c) {
        var received = c.getReceivedOnWindingUp();
        if (received.isEmpty()) {
            return List.of();
        }
        var result = new ArrayList<T2Schedule89Lines.WoundUpSubsidiary>(received.size());
        for (var r : received) {
            result.add(CdaByDay.partsOf(r));
        }
        return result;
    }

    /**
     * The request's days and policies in order, and what they leave of the year's gains, capital dividends received
     * and paid and life insurance on its last: a day's own events in it before its dividends (the account "immediately
     * before" a dividend counts what happened earlier that day, s. 83(2)(a)). A day's capital dividends received are
     * its capital dividends only ({@link CdaByDay#dated}). A s. 55(2)(c) gain on a dividend received on a given day is
     * realized that day (Folio S3-F2-C1 ¶1.31.1).
     */
    private static List<CdaByDay.Day> days(
            Year year,
            CorporateTaxYear c,
            Money yearGains,
            Money yearGiftedGains,
            T2Schedule3 dividends,
            SortedMap<LocalDate, Money> safeIncomeGains) {
        var requestDays = c.getCapitalDividendAccountDays();
        var days = new ArrayList<>(CdaByDay.dated(requestDays, dividends.separateReceived(), c.getLifeInsurance()));
        safeIncomeGains.forEach((day, gain) -> days.add(CdaByDay.Day.builder()
                .date(day)
                .gains(gain)
                .giftedGains(Money.ZERO)
                .received(Money.ZERO)
                .insurance(Money.ZERO)
                .paid(Money.ZERO)
                .build()));
        Money gains = Money.ZERO;
        Money giftedGains = Money.ZERO;
        Money received = Money.ZERO;
        Money paid = Money.ZERO;
        for (var day : days) {
            gains = gains.plus(day.gains());
            giftedGains = giftedGains.plus(day.giftedGains());
            received = received.plus(day.received());
            paid = paid.plus(day.paid());
        }
        Money yearReceived = dividends.capitalReceived();
        if (!c.getReceivedOnWindingUp().isEmpty()) {
            days.addAll(CdaByDay.woundUp(c.getReceivedOnWindingUp()));
        }
        if (days.size() > 1) {
            days.sort(comparing(CdaByDay.Day::date));
        }
        Money onWindingUp = c.getPaidOnWindingUp().capital();
        LocalDate end = c.taxYear(year).end();
        days.add(CdaByDay.Day.builder()
                .date(end)
                .gains(yearGains.minus(gains))
                .giftedGains(yearGiftedGains.minus(giftedGains))
                .received(yearReceived.minus(received))
                .insurance(Money.ZERO)
                .paid(c.getDividendsPaid().capital().minus(paid).minus(onWindingUp))
                .build());
        // The winding-up's, paid last: it takes what the year's others leave of the account.
        days.add(CdaByDay.Day.builder()
                .date(end)
                .gains(Money.ZERO)
                .giftedGains(Money.ZERO)
                .received(Money.ZERO)
                .insurance(Money.ZERO)
                .paid(onWindingUp)
                .separate(c.findWindUp()
                        .filter(WindUpYear::separateDividendElected)
                        .isPresent())
                .onWindingUp(true)
                .build());
        return days;
    }
}
