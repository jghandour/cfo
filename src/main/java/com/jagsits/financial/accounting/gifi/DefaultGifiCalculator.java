package com.jagsits.financial.accounting.gifi;

import com.jagsits.financial.accounting.gifi.GifiResponse.BalanceSheet;
import com.jagsits.financial.accounting.gifi.GifiResponse.IncomeStatement;
import com.jagsits.financial.accounting.gifi.GifiResponse.RoundedLine;
import com.jagsits.financial.accounting.gifi.GifiResponse.Schedule1Reconciliation;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class DefaultGifiCalculator implements GifiCalculator {

    private final String engineVersion;

    @Override
    public GifiResponse generate(GifiRequest request) {
        var assets = aggregateAndRound(request.getAssets());
        var liabilities = aggregateAndRound(request.getLiabilities());
        var equity = aggregateAndRound(request.getEquity());

        Money rawAssets = sumGifi(assets);
        Money rawLiabilities = sumGifi(liabilities);
        Money rawEquity = sumGifi(equity);
        Money diff = rawAssets.minus(rawLiabilities.plus(rawEquity));

        String roundingLine = request.getRoundingLine();
        String appliedLine = null;
        Money appliedAdjustment = Money.ZERO;
        if (!diff.isZero()) {
            appliedLine = roundingLine;
            if (adjustLine(equity, roundingLine, diff)) {
                appliedAdjustment = diff;
            } else if (adjustLine(liabilities, roundingLine, diff)) {
                appliedAdjustment = diff;
            } else {
                Money assetAdjustment = diff.negate();
                if (!adjustLine(assets, roundingLine, assetAdjustment)) {
                    throw new IllegalStateException("Rounding line not found on balance sheet: " + roundingLine);
                }
                appliedAdjustment = assetAdjustment;
            }
        }

        Money totalAssets = sumGifi(assets);
        Money totalLiabilities = sumGifi(liabilities);
        Money totalEquity = sumGifi(equity);
        Money totalLiabilitiesAndEquity = totalLiabilities.plus(totalEquity);

        var schedule100 = BalanceSheet.builder()
                .form(Form.T2_SCHEDULE_100)
                .assets(assets)
                .totalAssets(totalAssets)
                .liabilities(liabilities)
                .totalLiabilities(totalLiabilities)
                .equity(equity)
                .totalEquity(totalEquity)
                .totalLiabilitiesAndEquity(totalLiabilitiesAndEquity)
                .roundingLineApplied(appliedLine)
                .roundingAdjustment(appliedAdjustment)
                .build();

        var revenue = aggregateAndRound(request.getRevenue());
        var expenses = aggregateAndRound(request.getExpenses());
        var incomeTaxes = aggregateAndRound(request.getIncomeTaxes());
        Money totalRevenue = sumGifi(revenue);
        Money totalExpenses = sumGifi(expenses);
        Money netIncomeBeforeTaxes = totalRevenue.minus(totalExpenses);
        Money totalIncomeTaxes = sumGifi(incomeTaxes);
        Money netIncome = netIncomeBeforeTaxes.minus(totalIncomeTaxes);

        var schedule125 = IncomeStatement.builder()
                .form(Form.T2_SCHEDULE_125)
                .revenue(revenue)
                .totalRevenue(totalRevenue)
                .expenses(expenses)
                .totalExpenses(totalExpenses)
                .netIncomeBeforeTaxes(netIncomeBeforeTaxes)
                .incomeTaxes(incomeTaxes)
                .totalIncomeTaxes(totalIncomeTaxes)
                .netIncome(netIncome)
                .build();

        Schedule1Reconciliation reconciliation = request.findSchedule1LineA()
                .map(lineA -> {
                    Money delta = lineA.minus(netIncome);
                    return Schedule1Reconciliation.builder()
                            .gifiNetIncome(netIncome)
                            .schedule1LineA(lineA)
                            .difference(delta)
                            .matched(delta.isZero())
                            .build();
                })
                .orElse(null);

        return GifiResponse.builder()
                .engine(Engine.of(engineVersion, TablesUsed.NONE))
                .warnings(List.of())
                .schedule100(schedule100)
                .schedule125(schedule125)
                .schedule1Reconciliation(reconciliation)
                .build();
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return TablesUsed.NONE;
    }

    private static List<RoundedLine> aggregateAndRound(List<GifiRequest.GifiLine> lines) {
        var summed = new LinkedHashMap<String, Money>();
        for (var line : lines) {
            summed.merge(line.getCode(), line.getAmount(), Money::plus);
        }
        var out = new ArrayList<RoundedLine>(summed.size());
        for (var entry : summed.entrySet()) {
            Money book = entry.getValue();
            out.add(RoundedLine.builder()
                    .code(entry.getKey())
                    .bookAmount(book)
                    .gifiAmount(book.roundedToDollar())
                    .build());
        }
        return out;
    }

    private static boolean adjustLine(List<RoundedLine> lines, String code, Money delta) {
        for (int i = 0; i < lines.size(); i++) {
            var line = lines.get(i);
            if (line.code().equals(code)) {
                lines.set(
                        i,
                        line.toBuilder()
                                .gifiAmount(line.gifiAmount().plus(delta))
                                .build());
                return true;
            }
        }
        return false;
    }

    private static Money sumGifi(List<RoundedLine> lines) {
        return lines.stream().map(RoundedLine::gifiAmount).collect(Money.summing());
    }
}
