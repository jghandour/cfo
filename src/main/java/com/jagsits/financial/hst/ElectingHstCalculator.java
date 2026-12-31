package com.jagsits.financial.hst;

import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.Election;
import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.OptimizingCalculator;
import com.jagsits.financial.common.Policy;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The calculator the endpoint, the MCP tool and the projection use: the quick method's election (ETA s. 227) the
 * registrant's, so where a request leaves it out (no quickMethodElected and no dated election) it's chosen by the
 * request's policy ({@link HstPolicy#getQuickMethod()}, {@link HstPolicy.QuickMethod#LEAST_TAX} where none is given),
 * then the pure calculator ({@link DefaultHstCalculator}) given it (docs/architecture.md). A request giving the election
 * is one pure call.
 */
@RequiredArgsConstructor
final class ElectingHstCalculator implements HstCalculator {

    /** Form GST74: the quick method elected for the year, or a dated election saying which periods it covers. */
    static final Election<HstRequest> QUICK_METHOD = new Election<>() {
        @Override
        public String formLine() {
            return "GST74";
        }

        @Override
        public boolean given(HstRequest request) {
            return request.isQuickElectionDated()
                    || request.findQuickMethodElected().isPresent();
        }
    };

    private final DefaultHstCalculator pure;

    @Override
    public HstComparison compare(HstRequest request) {
        var run = new Run();
        var optimized = new OptimizingCalculator<HstRequest, HstComparison>(
                        run::compared, List.of(OptimizingCalculator.Step.of(QUICK_METHOD, run.policy(request))))
                .calculate(request);
        return optimized.result().withElections(made(optimized));
    }

    /** Form GST74 as the policy chose it; none where the request gave it. */
    private static List<ElectionMade> made(OptimizingCalculator.Optimized<HstRequest, HstComparison> optimized) {
        return optimized.elections().stream()
                .filter(chosen -> chosen.policy() != null)
                .map(chosen -> ElectionMade.builder()
                        .election(QUICK_METHOD.formLine())
                        .option(
                                optimized
                                                .request()
                                                .request()
                                                .findQuickMethodElected()
                                                .orElseThrow()
                                        ? "ELECTED"
                                        : "NOT_ELECTED")
                        .policy(chosen.policy())
                        .build())
                .toList();
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return pure.tablesUsed(year);
    }

    /** One request's choice: the filing the policy read kept, so the request it chose that filing for isn't filed twice. */
    private final class Run {

        @Nullable
        private HstRequest read;

        @Nullable
        private HstComparison readComparison;

        // ReferenceEquality: the very request the policy read, not an equal one.
        @SuppressWarnings("ReferenceEquality")
        HstComparison compared(Elected<HstRequest> elected) {
            if (elected.request() == read && readComparison != null) {
                return readComparison;
            }
            return pure.compare(elected);
        }

        /** The rule the request's policy names for the quick method's election. */
        Policy<HstRequest, HstComparison> policy(HstRequest request) {
            return switch (request.getPolicy().getQuickMethod()) {
                case LEAST_TAX -> leastTax();
            };
        }

        /**
         * {@link HstPolicy.QuickMethod#LEAST_TAX}: elected where the quick method is eligible and its net tax is less
         * than the regular method's. Each method's lines are in the response either way, so the filing without the
         * election says which leaves less.
         */
        Policy<HstRequest, HstComparison> leastTax() {
            return Policy.Rule.of(HstPolicy.QuickMethod.LEAST_TAX.name(), (request, evaluate) -> {
                var regularRequest = request.withQuickMethodElected(false);
                var regular = evaluate.apply(regularRequest);
                read = regularRequest;
                readComparison = regular;
                var quick = regular.quick();
                return quick.eligible()
                                && quick.netTax().isLessThan(regular.regular().netTax())
                        ? request.withQuickMethodElected(true)
                        : regularRequest;
            });
        }
    }
}
