package com.jagsits.financial.accounting.reconcile;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.NamedBy;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.corporate.tax.CorporateTaxResponse;
import com.jagsits.financial.corporate.tax.Opening;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * Calculated corporate tax return, line-by-line comparisons against any filed figures supplied, and each
 * corporation's next-year opening balances.
 */
@Builder(toBuilder = true)
public record ReconcileResponse(
        Engine engine,
        List<Warning> warnings,
        CorporateTaxResponse calculated,
        Map<CorporationId, CorporationReconciliation> reconciliations)
        implements Warned<ReconcileResponse> {

    @Override
    public ReconcileResponse withAmountsTaken(List<Warning> taken) {
        return toBuilder().warnings(Warned.plus(warnings, taken)).build();
    }

    public ReconcileResponse {
        requireNonNull(engine);
        warnings = List.copyOf(warnings);
        requireNonNull(calculated);
        reconciliations = Maps.copyOf(reconciliations);
    }

    /**
     * One corporation's line-by-line reconciliation. {@code matched} is {@code true} when no checked line differed;
     * callers should check {@code linesChecked} to distinguish a verified match from an omitted or empty filed return.
     */
    @Builder(toBuilder = true)
    public record CorporationReconciliation(
            boolean matched,
            int linesChecked,
            int discrepancyCount,
            List<LineComparison> comparisons,
            Opening nextOpening) {

        public CorporationReconciliation {
            comparisons = List.copyOf(comparisons);
            requireNonNull(nextOpening);
        }
    }

    /**
     * One compared line of a T2 or schedule. {@code difference} is {@code filed - calculated} (positive when the filed
     * return is higher than calculated, negative when lower).
     */
    @Builder(toBuilder = true)
    public record LineComparison(
            String field,
            Form form,
            String line,
            @NamedBy(value = "line", form = "form") Money calculated,
            @NamedBy(value = "line", form = "form") Money filed,
            @Planner Money difference,
            boolean matched) {

        public LineComparison {
            requireNonNull(field);
            requireNonNull(form);
            requireNonNull(line);
            requireNonNull(calculated);
            requireNonNull(filed);
            requireNonNull(difference);
        }
    }
}
