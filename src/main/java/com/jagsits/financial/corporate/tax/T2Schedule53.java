package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.CarryBackWindow;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.time.Year;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import lombok.Builder;

/**
 * The general rate income pool (Schedule 53, s. 89(1)) and the eligible dividends designated past it: the excessive
 * eligible dividend designation (s. 89(1), (a)) and its Part III.1 tax (s. 185.1(1)). Each line written in whole
 * dollars, half up (Schedules 53 and 55).
 *
 * @param elected            of the excessive designation, what s. 185.1(2) makes a separate taxable dividend, line
 *                           180 in dollars
 * @param separateDividend   that separate taxable dividend as elected, at the cent ((b): "an amount equal to the amount
 *                           claimed"): what the eligible dividends paid are less ((a)), for the refund and a holder's
 *                           Part IV
 * @param partIII1Tax        line 710: Schedule 55's line 190 and the artificial designation's tax
 * @param artificialDesignation    the eligible dividends paid, where they were designated to raise the pool
 *                                 artificially (s. 89(1) "excessive eligible dividend designation" (c)); nil otherwise
 * @param artificialDesignationTax its tax at both of s. 185.1(1)'s rates, in dollars
 * @param eligibleWithinGrip the year's eligible dividends less their excessive designations at the cent, what next
 *                           year's pool takes off (s. 89(1) "general rate income pool" G): nil where (c) makes
 *                           each excessive whole, else the dividends up to the pool
 * @param grip               at the year end as s. 89(1) has it: last year's eligible dividends come off, this year's
 *                           next year
 */
@Builder(toBuilder = true)
record T2Schedule53(
        T2Schedule53Additions additions,
        Money excessEligible,
        Money elected,
        Money separateDividend,
        Rate partIII1TaxRate,
        Money partIII1Tax,
        Money artificialDesignation,
        Money artificialDesignationTax,
        Money eligibleWithinGrip,
        NotionalAccountYear grip,
        T2Schedule53Lines lines,
        T2Schedule55Lines schedule55,
        List<Warning> warnings) {

    T2Schedule53 {
        requireNonNull(additions);
        requireNonNull(excessEligible);
        requireNonNull(elected);
        requireNonNull(separateDividend);
        requireNonNull(partIII1TaxRate);
        requireNonNull(partIII1Tax);
        requireNonNull(artificialDesignation);
        requireNonNull(artificialDesignationTax);
        requireNonNull(eligibleWithinGrip);
        requireNonNull(grip);
        requireNonNull(lines);
        requireNonNull(schedule55);
        warnings = List.copyOf(warnings);
    }

    @Builder(toBuilder = true)
    record Taxed(T2TaxableIncome taxable, T2Schedule7 income, T2PartI partI) {
        Taxed {
            requireNonNull(taxable);
            requireNonNull(income);
            requireNonNull(partI);
        }
    }

    static T2Schedule53 of(
            Year year, CorporateTaxYear c, CorporateTaxTables.Federal fed, Taxed taxed, T2Schedule3 received) {
        Money taxableIncome = taxed.taxable().taxableIncome();
        Money smallBusinessIncome = deductedOn(
                taxed.partI().federal().smallBusinessDeduction(), fed.getPartI().getSmallBusinessDeductionRate());
        Money investmentIncome = taxed.income().aggregateInvestmentIncome().min(taxableIncome);
        Money adjustedTaxableIncome = adjustedTaxableIncome(taxableIncome, smallBusinessIncome, investmentIncome);
        var additions = T2Schedule53Additions.builder()
                .afterTaxIncome(adjustedTaxableIncome
                        .times(fed.getGrip().getGeneralRateIncomeShare())
                        .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP))
                .eligibleDividendsReceived(received.eligibleReceived().roundedToDollar())
                .postWindUp(c.getOpening().getWoundUpSubsidiaries().stream()
                        .map(s -> s.getGripAddition().roundedToDollar())
                        .collect(Money.summing()))
                .build();
        Money added = additions
                .afterTaxIncome()
                .plus(additions.eligibleDividendsReceived())
                .plus(additions.postWindUp());
        var opening = c.getOpening();
        var years = futureTaxConsequences(c, fed.getGrip().getGeneralRateIncomeShare());
        Money lost = years.total();
        Money available = opening.getNotionalAtStart().grip().plus(added).minus(lost);
        Money eligible = c.getDividendsPaid().eligible();
        Money eligiblePaid = eligible.roundedToDollar();
        boolean artificial = c.isArtificialEligibleDesignation();
        Rate rate = fed.getPartIII1TaxRate();
        // Under (c) the whole designation is excessive and Schedule 55's Parts 1 and 2 don't reach it: its lines are
        // written as with no designation past the pool, the designation taxed apart at both of s. 185.1(1)'s rates.
        Money onTheForm = artificial ? Money.ZERO : excessiveDesignation(eligiblePaid, available);
        Money separate = artificial ? Money.ZERO : separateDividendAtTheCent(c, onTheForm, eligible);
        Money elected = artificial ? Money.ZERO : elected(c, onTheForm, eligible);
        Money line190 = onTheForm.minus(elected).times(rate).toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money artificialDesignation = artificial ? eligiblePaid : Money.ZERO;
        Money artificialDesignationTax = artificialDesignation
                .times(rate.plus(fed.getPartIII1ArtificialTaxRate()))
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money excess = artificial ? artificialDesignation : onTheForm;
        Money partIII1Tax = line190.plus(artificialDesignationTax);
        var grip = NotionalAccountYear.of(
                opening.getNotional().grip().roundedToDollar(),
                added,
                opening.getEligibleDividendsOffGrip().plus(lost));
        Money gripBeforeAdjustment = grip.closing().plus(lost);
        return T2Schedule53.builder()
                .additions(additions)
                .excessEligible(excess)
                .elected(elected)
                .separateDividend(separate)
                .partIII1TaxRate(rate)
                .partIII1Tax(partIII1Tax)
                .artificialDesignation(artificialDesignation)
                .artificialDesignationTax(artificialDesignationTax)
                .eligibleWithinGrip(artificial ? Money.ZERO : eligible.min(available.atLeastZero()))
                .grip(grip)
                .lines(T2Schedule53Lines.builder()
                        .gripAtPreviousYearEnd(opening.getNotional().grip().roundedToDollar())
                        .taxableIncome(taxableIncome)
                        .smallBusinessIncome(smallBusinessIncome)
                        .aggregateInvestmentIncome(investmentIncome)
                        .incomeTaxableAtTheGeneralRate(adjustedTaxableIncome)
                        .afterTaxIncome(additions.afterTaxIncome())
                        .eligibleDividendsReceived(additions.eligibleDividendsReceived())
                        .section113Dividends(Money.ZERO)
                        .postWindUp(additions.postWindUp())
                        .eligibleDividendsPaidLastYear(
                                opening.getEligibleDividendsPaid().roundedToDollar())
                        .excessiveDesignationsLastYear(opening.getExcessiveEligibleDividendDesignations()
                                .roundedToDollar())
                        .gripBeforeAdjustment(gripBeforeAdjustment)
                        .firstPreviousYear(years.first())
                        .secondPreviousYear(years.second())
                        .thirdPreviousYear(years.third())
                        .futureTaxConsequences(lost)
                        .grip(grip.closing())
                        .build())
                .schedule55(T2Schedule55Lines.builder()
                        .eligibleDividendsPaid(eligiblePaid)
                        .grip(available.atLeastZero())
                        .excessiveDesignation(onTheForm)
                        .elected(elected)
                        .taxed(onTheForm.minus(elected))
                        .partIII1Tax(line190)
                        .originalDividends(originalDividends(c, onTheForm, eligible))
                        .build())
                .warnings(
                        excess.minus(elected).isPositive()
                                ? List.of(CorporateTax.excessiveDesignation(
                                        year, c.getId(), c.displayName(), excess.minus(elected), artificial))
                                : List.of())
                .build();
    }

    /**
     * Line 130, s. 89(1) "adjusted taxable income" B: "the amount, if any, deducted by the corporation under subsection
     * 125(1) for the taxation year" (line 430, as the return writes it) multiplied "by the quotient obtained by dividing
     * 100 by the rate of the deduction", in dollars. The form asks the least of lines 400, 405, 410 and 428, which
     * differs from the Act's figure by line 430's rounding, up to $3: the Act binds.
     */
    static Money deductedOn(Money deducted, Rate deductionRate) {
        return deducted.toWorking().dividedBy(deductionRate).toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
    }

    /**
     * Line 150, s. 89(1) "adjusted taxable income" A − B − C, nil at least (D is "the amount, if any"): taxable income
     * less line 130 and the lesser of aggregate investment income and taxable income (line 140). A personal services
     * business's income has no s. 125(1) deduction, so it stays in. The same working gives a year's full rate taxable
     * income for {@link #futureTaxConsequences}, there on the least of the amounts under s. 125(1)(a) to (c) itself (s.
     * 123.4(1) "full rate taxable income" (b)(ii)), which leaves that income out.
     */
    static Money adjustedTaxableIncome(Money taxableIncome, Money smallBusinessIncome, Money investmentIncome) {
        return taxableIncome.minus(smallBusinessIncome.plus(investmentIncome)).atLeastZero();
    }

    /**
     * Lines 500, 520 and 540: the general rate factor (H) times what the losses carried back took off each year before's
     * full rate taxable income (I − J), signed, written in dollars. s. 89(1) "general rate income pool" B nets the
     * three years, so a year's line isn't floored as the form's K is ("if negative, enter 0"): the form departs from
     * the Act, which binds.
     */
    static T2Schedule53Lines.FutureTaxConsequences futureTaxConsequences(CorporateTaxYear c, Rate generalRateFactor) {
        var byYear = new WorkingMoney[CarryBackWindow.YEARS];
        Arrays.fill(byYear, WorkingMoney.ZERO);
        for (var y : c.getFutureTaxConsequences()) {
            Money before = adjustedTaxableIncome(
                    y.getTaxableIncomeBefore(),
                    y.getSmallBusinessIncomeBefore(),
                    y.getAggregateInvestmentIncomeBefore());
            Money after = adjustedTaxableIncome(
                    y.getTaxableIncomeAfter(), y.getSmallBusinessIncomeAfter(), y.getAggregateInvestmentIncomeAfter());
            int i = y.getYearsBefore() - 1;
            byYear[i] = byYear[i].plus(before.minus(after).times(generalRateFactor));
        }
        return T2Schedule53Lines.FutureTaxConsequences.builder()
                .first(dollars(byYear[0]))
                .second(dollars(byYear[1]))
                .third(dollars(byYear[2]))
                .build();
    }

    private static Money dollars(WorkingMoney amount) {
        return amount.toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
    }

    /** The eligible dividends past the GRIP at the year end, nil below zero (s. 89(1), (a)). */
    static Money excessiveDesignation(Money eligibleDividends, Money grip) {
        return eligibleDividends.minus(grip.atLeastZero()).atLeastZero();
    }

    /**
     * Line 180: what it elects under s. 185.1(2), no more than the excessive designation; by original dividend, each
     * claim no more than that dividend's ({@link #claimed}).
     */
    private static Money elected(CorporateTaxYear c, Money excess, Money eligible) {
        return separateDividend(c, excess, eligible).toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
    }

    /**
     * s. 185.1(2)(b): the separate taxable dividend the election makes, its amount as elected (each claim no more than
     * its original dividend's excessive designation, {@link #claimed}), before line 180 writes it in dollars: what the
     * holders receive their pro rata portions of ((c)).
     */
    static WorkingMoney separateDividend(CorporateTaxYear c, Money excess, Money eligible) {
        if (c.getExcessiveDesignationClaims().isEmpty()) {
            return c.getExcessiveDesignationElected().min(excess).toWorking();
        }
        return c.getExcessiveDesignationClaims().stream()
                .map(claim -> claimed(claim, excess, eligible))
                .collect(WorkingMoney.summing());
    }

    /**
     * s. 185.1(2)(a), (b) at the cent: each original dividend paid as two dividends, (a)'s eligible and (b)'s separate,
     * each an amount paid, so the dividend is split at the cent between them by the largest remainder
     * (docs/model/conventions.md), where a claim taken to its dividend's excessive designation isn't at the cent; the
     * year's undated claim is at the cent already (no more than line A, in dollars).
     */
    private static Money separateDividendAtTheCent(CorporateTaxYear c, Money excess, Money eligible) {
        if (c.getExcessiveDesignationClaims().isEmpty()) {
            return c.getExcessiveDesignationElected().min(excess);
        }
        return c.getExcessiveDesignationClaims().stream()
                .map(claim -> separatePart(
                        claim.getEligibleDividend(), claim.getEligibleDividend(), claimed(claim, excess, eligible)))
                .collect(Money.summing());
    }

    /**
     * s. 185.1(2)(c): of what a holder received of eligible dividends {@code paid}, its pro rata portion of the separate
     * dividend {@code elected} ((b)), the rest its portion of (a)'s: the two at the cent by the largest remainder
     * (docs/model/conventions.md), (a)'s first; all of it where the election reaches all that was paid. The payer's
     * own, {@code received} the dividend paid.
     */
    static Money separatePart(Money received, Money paid, WorkingMoney elected) {
        if (!elected.isPositive()) {
            return Money.ZERO;
        }
        if (!elected.isLessThan(paid.toWorking())) {
            return received;
        }
        var kinds = new LinkedHashMap<String, WorkingMoney>();
        kinds.put("eligible", paid.toWorking().minus(elected));
        kinds.put("separate", elected);
        return requireNonNull(received.sharedAmongByFigures(kinds).get("separate"));
    }

    /** Each original dividend claimed on, with its excessive designation at the cent ({@link #excessiveDesignationOf}). */
    private static List<T2Schedule55Lines.OriginalDividend> originalDividends(
            CorporateTaxYear c, Money excess, Money eligible) {
        return c.getExcessiveDesignationClaims().stream()
                .map(claim -> T2Schedule55Lines.OriginalDividend.builder()
                        .date(claim.getDate())
                        .eligibleDividend(claim.getEligibleDividend())
                        .excessiveDesignation(excessiveDesignationOf(claim, excess, eligible)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .build())
                .toList();
    }

    /**
     * s. 89(1) "excessive eligible dividend designation" (a): an original dividend's (A − B) × C / A, the year's excess
     * {@code excess} × the dividend ÷ the year's eligible dividends {@code eligible}; nil where there's no excess.
     */
    private static WorkingMoney excessiveDesignationOf(ExcessiveDesignationClaim claim, Money excess, Money eligible) {
        if (!excess.isGreaterThan(Money.ZERO)) {
            return WorkingMoney.ZERO;
        }
        return excess.proRata(claim.getEligibleDividend(), eligible);
    }

    /**
     * s. 185.1(2)(a)(ii): the amount claimed on an original dividend, no more than its excessive designation (s. 89(1)
     * "excessive eligible dividend designation" (a): (A − B) × C / A, the year's excess {@code excess} × the dividend ÷
     * the year's eligible dividends {@code eligible}).
     */
    static WorkingMoney claimed(ExcessiveDesignationClaim claim, Money excess, Money eligible) {
        return claim.getClaimed().toWorking().min(excessiveDesignationOf(claim, excess, eligible));
    }
}
