package com.jagsits.financial.accounting.reconcile;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
class DefaultReconcileCalculator implements ReconcileCalculator {

    private final CorporateTaxCalculator corporateTaxCalculator;

    @Override
    public ReconcileResponse reconcile(ReconcileRequest request) {
        var calculated = corporateTaxCalculator.calculate(request.getTaxReturn());
        var reconciliations = new LinkedHashMap<CorporationId, ReconcileResponse.CorporationReconciliation>();
        var warnings = new ArrayList<Warning>(calculated.warnings());
        for (var entry : calculated.corporations().entrySet()) {
            var id = entry.getKey();
            var tax = entry.getValue();
            warnings.addAll(tax.warnings());
            var filed = request.getFiled().get(id);
            reconciliations.put(id, compare(tax, filed));
        }
        return ReconcileResponse.builder()
                .engine(calculated.engine())
                .warnings(warnings)
                .calculated(calculated)
                .reconciliations(reconciliations)
                .build();
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return corporateTaxCalculator.tablesUsed(year);
    }

    private static ReconcileResponse.CorporationReconciliation compare(CorporateTax tax, @Nullable FiledReturn filed) {
        var comparisons = new ArrayList<ReconcileResponse.LineComparison>();
        if (filed != null) {
            check(
                    comparisons,
                    "netIncome",
                    Form.T2,
                    "300",
                    tax.netIncome(),
                    filed.findNetIncome().orElse(null));
            check(
                    comparisons,
                    "taxableIncome",
                    Form.T2,
                    "360",
                    tax.taxableIncome(),
                    filed.findTaxableIncome().orElse(null));
            check(
                    comparisons,
                    "smallBusinessDeduction",
                    Form.T2,
                    "430",
                    tax.federal().smallBusinessDeduction(),
                    filed.findSmallBusinessDeduction().orElse(null));
            check(
                    comparisons,
                    "federalPartITax",
                    Form.T2,
                    "700",
                    tax.federal().total(),
                    filed.findFederalPartITax().orElse(null));
            check(
                    comparisons,
                    "partIVTax",
                    Form.T2,
                    "712",
                    tax.partIV().total(),
                    filed.findPartIVTax().orElse(null));
            check(
                    comparisons,
                    "provincialTax",
                    Form.T2,
                    "760",
                    tax.provincial().total(),
                    filed.findProvincialTax().orElse(null));
            check(
                    comparisons,
                    "totalTax",
                    Form.T2,
                    "770",
                    tax.totalTax(),
                    filed.findTotalTax().orElse(null));
            check(
                    comparisons,
                    "dividendRefund",
                    Form.T2,
                    "784",
                    tax.dividendRefund().total(),
                    filed.findDividendRefund().orElse(null));
            check(
                    comparisons,
                    "instalmentsPaid",
                    Form.T2,
                    "840",
                    tax.payments().instalmentsPaid(),
                    filed.findInstalmentsPaid().orElse(null));
            check(
                    comparisons,
                    "balance",
                    Form.T2,
                    "Balance",
                    tax.payments().balance(),
                    filed.findBalance().orElse(null));
            check(
                    comparisons,
                    "endingErdtoh",
                    Form.T2,
                    "530",
                    tax.eligibleRdtohBeforeRefund(),
                    filed.findEndingErdtoh().orElse(null));
            check(
                    comparisons,
                    "endingNerdtoh",
                    Form.T2,
                    "545",
                    tax.nonEligibleRdtohBeforeRefund(),
                    filed.findEndingNerdtoh().orElse(null));
            check(
                    comparisons,
                    "endingGrip",
                    Form.T2_SCHEDULE_53,
                    "590",
                    tax.grip().closing(),
                    filed.findEndingGrip().orElse(null));
            check(
                    comparisons,
                    "endingCda",
                    Form.T2_SCHEDULE_89,
                    "430",
                    tax.schedule89().balance(),
                    filed.findEndingCda().orElse(null));
            check(
                    comparisons,
                    "endingNonCapitalLosses",
                    Form.T2_SCHEDULE_4,
                    "180",
                    tax.schedule4().nonCapital().closing(),
                    filed.findEndingNonCapitalLosses().orElse(null));
            check(
                    comparisons,
                    "endingCapitalLosses",
                    Form.T2_SCHEDULE_4,
                    "280",
                    tax.schedule4().capital().closing(),
                    filed.findEndingCapitalLosses().orElse(null));
        }
        int discrepancies = (int) comparisons.stream().filter(c -> !c.matched()).count();
        return ReconcileResponse.CorporationReconciliation.builder()
                .matched(discrepancies == 0)
                .linesChecked(comparisons.size())
                .discrepancyCount(discrepancies)
                .comparisons(comparisons)
                .nextOpening(tax.nextOpening())
                .build();
    }

    private static void check(
            List<ReconcileResponse.LineComparison> out,
            String field,
            Form form,
            String line,
            Money calculated,
            @Nullable Money filed) {
        if (filed == null) {
            return;
        }
        Money difference = filed.minus(calculated);
        out.add(ReconcileResponse.LineComparison.builder()
                .field(field)
                .form(form)
                .line(line)
                .calculated(calculated)
                .filed(filed)
                .difference(difference)
                .matched(difference.isZero())
                .build());
    }
}
