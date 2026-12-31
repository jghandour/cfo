package com.jagsits.financial.estate;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest.Asset;
import java.time.Year;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class DefaultProbateCalculator implements ProbateCalculator {

    private final TablesByYear tablesUsed = new TablesByYear();

    private final ByProvince<ProvincialProbate> provinces;

    private final String engineVersion;

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tablesUsed.get(year, _ -> TablesUsed.NONE, provinces.all(), (p, _) -> p.tablesUsed());
    }

    @Override
    public Probate calculate(ProbateRequest request) {
        var probate = provinces.get(request.getProvince());
        var values = valuesByPassing(request, probate);
        Money realEstateOutsideProvince = request.getAssets().stream()
                .filter(asset -> !probate.reaches(asset) && asset.getPassesBy() != PassesBy.OUTSIDE_ESTATE)
                .map(probate::value)
                .reduce(Money.ZERO, Money::plus);
        Money primaryWill = values.getOrDefault(PassesBy.PRIMARY_WILL, Money.ZERO);
        Money secondaryWill = values.getOrDefault(PassesBy.SECONDARY_WILL, Money.ZERO);
        var probated = probated(request, probate);
        Money valueOfEstate = probated.stream().map(probate::value).reduce(Money.ZERO, Money::plus);
        Money tax = probate.tax(valueOfEstate);
        Money singleWillTax = probate.tax(primaryWill.plus(secondaryWill));
        var granted = request.findProbateGranted();
        var tables = granted.isPresent() ? probate.tablesUsed().plus(probate.datesTablesUsed()) : probate.tablesUsed();
        return Probate.builder()
                .engine(Engine.of(engineVersion, tables))
                .province(request.getProvince())
                .valueOfEstate(valueOfEstate)
                .secondaryWillValue(probate.secondaryWillAvoidsProbate() ? secondaryWill : Money.ZERO)
                .outsideEstateValue(values.getOrDefault(PassesBy.OUTSIDE_ESTATE, Money.ZERO))
                .realEstateOutsideProvince(realEstateOutsideProvince)
                .tax(tax)
                .deposited(request.findProbateApplied().map(probate::paidOn).orElse(null))
                .provincial(probate.estateReturn(probated, tax, request.getDeposit(), granted.orElse(null)))
                .singleWillTax(singleWillTax)
                .dualWillSaving(singleWillTax.minus(tax))
                .build();
    }

    /** The values by how each passes: outside the estate wherever it is, under a will where the province's tax reaches. */
    private static Map<PassesBy, Money> valuesByPassing(ProbateRequest request, ProvincialProbate probate) {
        var values = new EnumMap<PassesBy, Money>(PassesBy.class);
        for (var asset : request.getAssets()) {
            if (probate.reaches(asset) || asset.getPassesBy() == PassesBy.OUTSIDE_ESTATE) {
                values.merge(asset.getPassesBy(), probate.value(asset), Money::plus);
            }
        }
        return values;
    }

    /**
     * The assets the probated will governs: the primary will's, and a secondary will's where the province
     * probates them.
     */
    private static List<Asset> probated(ProbateRequest request, ProvincialProbate probate) {
        return request.getAssets().stream()
                .filter(probate::reaches)
                .filter(asset -> switch (asset.getPassesBy()) {
                    case PRIMARY_WILL -> true;
                    case SECONDARY_WILL -> !probate.secondaryWillAvoidsProbate();
                    case OUTSIDE_ESTATE -> false;
                })
                .toList();
    }
}
