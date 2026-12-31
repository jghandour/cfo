package com.jagsits.financial.common.specification.corporate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Balances carried forward by the year each arose in (Schedule 2's gifts, Schedule 4's non-capital losses). */
public final class Vintages {

    private Vintages() {}

    public static BigDecimal total(List<CorporateTaxCase.ByYear> pool) {
        return Amounts.sum(pool.stream().map(CorporateTaxCase.ByYear::amount).toList());
    }

    public static List<CorporateTaxCase.ByYear> within(List<CorporateTaxCase.ByYear> pool, int years) {
        return pool.stream().filter(v -> v.yearsBefore() <= years).toList();
    }

    public static List<CorporateTaxCase.ByYear> after(List<CorporateTaxCase.ByYear> pool, int years) {
        return pool.stream().filter(v -> v.yearsBefore() > years).toList();
    }

    /**
     * Those of the pool deductible this year: of a year before it (k ≥ 1) and within s. 111(1)(a)'s years for their
     * loss year (CorporateTaxLaw.nonCapitalLossYears), the k-th year's last day by TaxationYears.
     */
    public static List<CorporateTaxCase.ByYear> deductible(CorporateTaxCase c, List<CorporateTaxCase.ByYear> pool) {
        return pool.stream()
                .filter(v -> v.yearsBefore() >= 1
                        && v.yearsBefore()
                                <= CorporateTaxLaw.nonCapitalLossYears(NetCapitalLosses.lossYear(c, v.yearsBefore())))
                .toList();
    }

    /**
     * Those of the pool deemed of this year (k = 0: a wound-up subsidiary's loss whose loss year ended in it, s.
     * 88(1.1)(c), (d)), losses of this year: none deducted under Part I this year.
     */
    public static List<CorporateTaxCase.ByYear> ofThisYear(List<CorporateTaxCase.ByYear> pool) {
        return pool.stream().filter(v -> v.yearsBefore() == 0).toList();
    }

    /** Those of the pool past s. 111(1)(a)'s years for their loss year: expired. */
    public static List<CorporateTaxCase.ByYear> expired(CorporateTaxCase c, List<CorporateTaxCase.ByYear> pool) {
        return pool.stream()
                .filter(v -> v.yearsBefore() >= 1
                        && v.yearsBefore()
                                > CorporateTaxLaw.nonCapitalLossYears(NetCapitalLosses.lossYear(c, v.yearsBefore())))
                .toList();
    }

    /** The last day of the loss year of a vintage k of next year's pool (1 this year), by this year's TaxationYears. */
    public static LocalDate nextYearsLossYear(CorporateTaxCase c, int k) {
        return k <= 1 ? c.taxYearEnd() : NetCapitalLosses.lossYear(c, k - 1);
    }

    /** What's left once {@code amount} is taken, the oldest first. */
    public static List<CorporateTaxCase.ByYear> take(List<CorporateTaxCase.ByYear> pool, BigDecimal amount) {
        var left = new ArrayList<CorporateTaxCase.ByYear>();
        BigDecimal toTake = amount;
        for (var v : pool.stream()
                .sorted(Comparator.comparingInt(CorporateTaxCase.ByYear::yearsBefore)
                        .reversed())
                .toList()) {
            BigDecimal taken = toTake.min(v.amount());
            toTake = toTake.subtract(taken);
            if (v.amount().compareTo(taken) > 0) {
                left.add(v.withAmount(v.amount().subtract(taken)));
            }
        }
        return left;
    }

    /** What's left once {@code amount} is taken, the newest first. */
    public static List<CorporateTaxCase.ByYear> takeNewest(List<CorporateTaxCase.ByYear> pool, BigDecimal amount) {
        var left = new ArrayList<CorporateTaxCase.ByYear>();
        BigDecimal toTake = amount;
        for (var v : pool.stream()
                .sorted(Comparator.comparingInt(CorporateTaxCase.ByYear::yearsBefore))
                .toList()) {
            BigDecimal taken = toTake.min(v.amount());
            toTake = toTake.subtract(taken);
            if (v.amount().compareTo(taken) > 0) {
                left.add(v.withAmount(v.amount().subtract(taken)));
            }
        }
        return left;
    }

    /** The pool as the next year sees it: each a year older. */
    public static List<CorporateTaxCase.ByYear> nextYear(List<CorporateTaxCase.ByYear> pool) {
        return pool.stream()
                .map(v -> v.withYearsBefore(v.yearsBefore() + 1))
                .sorted(Comparator.comparingInt(CorporateTaxCase.ByYear::yearsBefore))
                .toList();
    }
}
