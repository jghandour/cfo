package com.jagsits.financial.planning.household.drawdown;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.DividendRun;
import com.jagsits.financial.common.id.FundingSourceId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Each account is a source, and each run of a corporation's dividend entries next to each other (its
 * {@link DividendRun}, the `run`th of the corporation's in the list).
 */
final class FundingRuns {

    private FundingRuns() {}

    static List<Run> of(List<FundingEntry> entries) {
        var runs = new ArrayList<Run>();
        var counts = new HashMap<CorporationId, Integer>();
        for (var entry : entries) {
            switch (entry) {
                case FundingEntry.Account account ->
                    runs.add(Run.builder()
                            .id(account.getAccountId())
                            .dividends(List.of())
                            .build());
                case FundingEntry.Debt debt ->
                    runs.add(Run.builder()
                            .id(debt.getDebtId())
                            .dividends(List.of())
                            .build());
                case FundingEntry.Dividends dividends -> {
                    var corporation = dividends.getCorporationId();
                    var last = runs.isEmpty() ? null : runs.getLast();
                    if (last != null && corporation.equals(last.corporation())) {
                        last.dividends().add(dividends);
                    } else {
                        int run = counts.merge(corporation, 1, Integer::sum) - 1;
                        runs.add(Run.builder()
                                .id(DividendRun.builder()
                                        .corporationId(corporation)
                                        .run(run)
                                        .build())
                                .corporation(corporation)
                                .dividends(new ArrayList<>(List.of(dividends)))
                                .build());
                    }
                }
            }
        }
        return runs;
    }

    static List<List<FundingEntry.Dividends>> dividends(List<FundingEntry> entries, CorporationId corporationId) {
        return of(entries).stream()
                .filter(run -> corporationId.equals(run.corporation()))
                .map(Run::dividends)
                .toList();
    }

    @Builder(toBuilder = true)
    record Run(
            FundingSourceId id,
            @Nullable CorporationId corporation,

            @SharedMutable("accumulates adjacent dividend entries while FundingRuns.of groups a run")
            List<FundingEntry.Dividends> dividends) {

        Run {
            requireNonNull(id);
            requireNonNull(dividends);
        }
    }
}
