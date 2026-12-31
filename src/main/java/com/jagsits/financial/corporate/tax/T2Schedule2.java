package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.CarryForward;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.Builder;

/**
 * Charitable gifts (Schedule 2, s. 110.1(1)(a)): the claim (nil where none is made) of this year's and those carried
 * forward, oldest first, up to the share of income the reference file gives (2H).
 *
 * @param deducted line 311
 * @param carried  gifts left to deduct in later years, by the taxation year each was made in, named by its last day
 * @param expired  gifts that expired undeducted, at the start of the year or now
 */
@Builder(toBuilder = true)
record T2Schedule2(Money deducted, Map<LocalDate, Money> carried, Money expired, Lines lines, List<Warning> warnings) {

    T2Schedule2 {
        requireNonNull(deducted);
        carried = Collections.unmodifiableMap(new LinkedHashMap<>(carried));
        requireNonNull(expired);
        requireNonNull(lines);
        warnings = List.copyOf(warnings);
    }

    /** Schedule 2's Parts 1 and 2, gifts of money. */
    @Builder(toBuilder = true)
    public record Lines(
            @FormLine(
                    form = Form.T2_SCHEDULE_2,
                    line = "1A",
                    name = "Charitable donations at the end of the previous tax year",
                    precision = Precision.DOLLARS)
            Money openingBalance,

            @FormLine(
                    form = Form.T2_SCHEDULE_2,
                    line = "239",
                    name = "Charitable donations expired after five tax years",
                    precision = Precision.DOLLARS)
            Money expired,

            @FormLine(
                    form = Form.T2_SCHEDULE_2,
                    line = "240",
                    name = "Charitable donations at the beginning of the current tax year",
                    precision = Precision.DOLLARS)
            Money beginningBalance,

            @FormLine(
                    form = Form.T2_SCHEDULE_2,
                    line = "210",
                    name = "Total charitable donations made in the current year",
                    precision = Precision.DOLLARS)
            Money currentYear,

            @FormLine(
                    form = Form.T2_SCHEDULE_2,
                    line = "1D",
                    name = "Total charitable donations available",
                    precision = Precision.DOLLARS)
            Money available,

            @FormLine(
                    form = Form.T2_SCHEDULE_2,
                    line = "2A",
                    name = "Net income for tax purposes multiplied by 75%",
                    precision = Precision.DOLLARS)
            Money netIncomeLimit,

            @FormLine(
                    form = Form.T2_SCHEDULE_2,
                    line = "2H",
                    name = "Maximum allowable deduction for charitable donations",
                    precision = Precision.DOLLARS)
            Money maximumDeduction,

            @FormLine(
                    form = Form.T2_SCHEDULE_2,
                    line = "260",
                    name = "Amount applied in the current year against taxable income",
                    precision = Precision.DOLLARS)
            Money applied,

            @FormLine(
                    form = Form.T2_SCHEDULE_2,
                    line = "280",
                    name = "Charitable donations closing balance",
                    precision = Precision.DOLLARS)
            Money closingBalance)
            implements Deflatable<Lines> {

        public Lines {
            requireNonNull(openingBalance);
            requireNonNull(expired);
            requireNonNull(beginningBalance);
            requireNonNull(currentYear);
            requireNonNull(available);
            requireNonNull(netIncomeLimit);
            requireNonNull(maximumDeduction);
            requireNonNull(applied);
            requireNonNull(closingBalance);
        }

        @Override
        public Lines deflate(Factor inflationFactor) {
            return Lines.builder()
                    .openingBalance(openingBalance.deflate(inflationFactor))
                    .expired(expired.deflate(inflationFactor))
                    .beginningBalance(beginningBalance.deflate(inflationFactor))
                    .currentYear(currentYear.deflate(inflationFactor))
                    .available(available.deflate(inflationFactor))
                    .netIncomeLimit(netIncomeLimit.deflate(inflationFactor))
                    .maximumDeduction(maximumDeduction.deflate(inflationFactor))
                    .applied(applied.deflate(inflationFactor))
                    .closingBalance(closingBalance.deflate(inflationFactor))
                    .build();
        }
    }

    /**
     * @param netIncome line 300: the limit is on the corporation's income for the year (s. 110.1(1)(a), "the lesser of
     *                  the corporation's income for the year and" 0.75A, A that income), so before the net capital
     *                  losses of other years (line 332) and with the dividends (line 320) that come off it after
     */
    static T2Schedule2 of(Year year, CorporateTaxYear c, CorporateTaxTables.Donations rules, Money netIncome) {
        int giftYears = rules.getCarryForwardYears();
        var years = TaxationYears.of(c, year);
        var gifts = new TreeMap<LocalDate, Money>();
        Money openingBalance = Money.ZERO;
        Money expiredBefore = Money.ZERO;
        for (var gift : c.getOpening().getDonations().entrySet()) {
            Money amount = gift.getValue().roundedToDollar();
            openingBalance = openingBalance.plus(amount);
            // s. 110.1(1)(a): "in the year or in any of the five preceding taxation years", counted by its own years.
            if (years.back(gift.getKey()) > giftYears) {
                expiredBefore = expiredBefore.plus(amount);
            } else {
                gifts.put(gift.getKey(), amount);
            }
        }
        Money currentYear = c.getDonations().roundedToDollar();
        Money beginning = openingBalance.minus(expiredBefore);
        gifts.merge(c.taxYear(year).end(), currentYear, Money::plus);
        Money available = beginning.plus(currentYear);
        Money incomeForTheYear = netIncome.atLeastZero();
        Money netIncomeLimit =
                incomeForTheYear.times(rules.getNetIncomeLimitShare()).toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money maximum = available.min(netIncomeLimit).min(incomeForTheYear);
        Money deducted = c.getClaims()
                .findDonations()
                .map(maximum::min)
                .orElse(Money.ZERO)
                .roundedToDollar();
        var carried = new LinkedHashMap<LocalDate, Money>();
        Money expiredNow = Money.ZERO;
        for (var left : CarryForward.oldestFirst(gifts, deducted).entrySet()) {
            // Next year it is one taxation year further back.
            if (years.back(left.getKey()) >= giftYears) {
                expiredNow = expiredNow.plus(left.getValue());
            } else {
                carried.put(left.getKey(), left.getValue());
            }
        }
        Money expired = expiredNow.plus(expiredBefore);
        return T2Schedule2.builder()
                .deducted(deducted)
                .carried(carried)
                .expired(expired)
                .lines(Lines.builder()
                        .openingBalance(openingBalance)
                        .expired(expiredBefore)
                        .beginningBalance(beginning)
                        .currentYear(currentYear)
                        .available(available)
                        .netIncomeLimit(netIncomeLimit)
                        .maximumDeduction(maximum)
                        .applied(deducted)
                        .closingBalance(available.minus(deducted))
                        .build())
                .warnings(
                        expired.isZero()
                                ? List.of()
                                : List.of(c.warning(
                                        year,
                                        "DONATIONS_EXPIRED",
                                        expired,
                                        "%s's gifts made " + giftYears + " or more years ago expire undeducted.")))
                .build();
    }
}
