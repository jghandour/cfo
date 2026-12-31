package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.registered.TfsaCalculator.TfsaRequest.Contribution;
import com.jagsits.financial.personal.registered.TfsaCalculator.TfsaRequest.Distribution;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * Schedule A's chart: the year's room at its start, then each contribution and distribution in date order, the excess
 * after each, each month's highest.
 */
@RequiredArgsConstructor
class DefaultTfsaCalculator implements TfsaCalculator {

    private final TfsaLimits limits;
    private final String engineVersion;

    @Override
    public TablesUsed tablesUsed(Year year) {
        return limits.tablesUsed();
    }

    @Override
    public TfsaResponse calculate(TfsaRequest request) {
        Year year = request.getYear();
        var prices = request.findPrices()
                .map(InflationIndexRequest::index)
                .orElseGet(() -> InflationIndex.of(year, Rate.ZERO));
        Money limit = limits.annualLimit(year, prices);
        boolean adult = year.getValue() - request.getBirthDate().getYear() >= limits.minimumAge();
        // The room's C needs 18 and residence at any time in the year; the excess's D residence alone (s. 207.01(1)).
        Money roomLimit = adult && request.isResidentInCanada() ? limit : Money.ZERO;
        Money excessLimit = request.isResidentInCanada() ? limit : Money.ZERO;
        Money atStart =
                request.getUnusedRoom().plus(request.getDistributionsLastYear()).plus(excessLimit);
        // RC243 Part A: line 13's total times the 1%, once; the months' taxes (s. 207.02) at the cent each don't add
        // up to it.
        var excessTax = MonthlyExcessTax.of(
                highestExcesses(request, atStart),
                limits.overContributionTaxPerMonthRate(),
                MonthlyExcessTax.YearTax.ON_THE_TOTAL);
        var months = new ArrayList<MonthExcess>();
        for (int i = 0; i < excessTax.excess().size(); i++) {
            months.add(MonthExcess.builder()
                    .month(Month.of(i + 1))
                    .highestExcess(excessTax.excess().get(i))
                    .tax(excessTax.tax().get(i))
                    .build());
        }
        Money contributed = request.getContributions().stream()
                .filter(c -> c.getType() == Contribution.Type.REGULAR)
                .map(Contribution::getAmount)
                .reduce(Money.ZERO, Money::plus);
        Money distributed = request.getDistributions().stream()
                .filter(d -> d.getType() == Distribution.Type.REGULAR)
                .map(Distribution::getAmount)
                .reduce(Money.ZERO, Money::plus);
        return TfsaResponse.builder()
                .engine(Engine.of(engineVersion, limits.tablesUsed()))
                .year(year)
                .dollarLimit(roomLimit)
                .roomAtStartOfYear(atStart)
                .months(months)
                .totalExcess(excessTax.totalExcess())
                .excessTax(excessTax.yearTax())
                .unusedRoom(request.getUnusedRoom()
                        .plus(request.getDistributionsLastYear())
                        .plus(roomLimit)
                        .minus(contributed))
                .restoredNextYear(distributed)
                .build();
    }

    /**
     * The excess after each transaction (s. 207.01(1) "excess TFSA amount": the year's regular contributions so far less
     * the room at the start and the qualifying portions so far), each month's highest, carried into the next month; a
     * distribution's qualifying portion is the lesser of it and the excess without it. A day's contributions come
     * before its distributions.
     */
    private static List<Money> highestExcesses(TfsaRequest request, Money atStart) {
        var transactions = new ArrayList<Transaction>();
        request.getContributions().stream()
                .filter(c -> c.getType() == Contribution.Type.REGULAR)
                .forEach(c -> transactions.add(Transaction.builder()
                        .date(c.getDate())
                        .order(0)
                        .amount(c.getAmount())
                        .build()));
        request.getDistributions().stream()
                .filter(d -> d.getType() == Distribution.Type.REGULAR)
                .forEach(d -> transactions.add(Transaction.builder()
                        .date(d.getDate())
                        .order(1)
                        .amount(d.getAmount().negate())
                        .build()));
        transactions.sort(Comparator.comparing(Transaction::date).thenComparingInt(Transaction::order));
        var death = request.findDateOfDeath();
        var months = new ArrayList<Money>();
        Money contributed = Money.ZERO;
        Money qualifyingPortions = Money.ZERO;
        int next = 0;
        for (Month month : Month.values()) {
            Money highest = excess(contributed, atStart, qualifyingPortions);
            while (next < transactions.size() && transactions.get(next).date().getMonth() == month) {
                Money amount = transactions.get(next++).amount();
                if (amount.isNegative()) {
                    Money portion = amount.negate().min(excess(contributed, atStart, qualifyingPortions));
                    qualifyingPortions = qualifyingPortions.plus(portion);
                } else {
                    contributed = contributed.plus(amount);
                }
                highest = highest.max(excess(contributed, atStart, qualifyingPortions));
            }
            // A month after the death has no holder to have an excess (s. 207.02: "an individual has").
            boolean alive =
                    death.map(d -> month.getValue() <= d.getMonthValue()).orElse(true);
            months.add(alive ? highest : Money.ZERO);
        }
        return months;
    }

    private static Money excess(Money contributed, Money atStart, Money qualifyingPortions) {
        return contributed.minus(atStart).minus(qualifyingPortions).atLeastZero();
    }

    /** A regular contribution (positive) or distribution (negative) and its order within its day. */
    @Builder
    private record Transaction(LocalDate date, int order, Money amount) {}
}
