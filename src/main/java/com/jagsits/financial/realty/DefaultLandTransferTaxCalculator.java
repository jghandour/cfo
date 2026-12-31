package com.jagsits.financial.realty;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class DefaultLandTransferTaxCalculator implements LandTransferTaxCalculator {

    private final TablesByYear tablesUsed = new TablesByYear();
    private final ByProvince<ProvincialLandTransferTax> provinces;
    private final String engineVersion;

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tablesUsed.get(year, _ -> TablesUsed.NONE, provinces.all(), (p, _) -> p.tablesUsed());
    }

    @Override
    public LandTransferTax calculate(LandTransferTaxRequest request) {
        var province = provinces.get(request.getProvince());
        Money tax = province.tax(request);
        Money refund = province.refund(request, tax);
        Money municipalTax = province.municipalTax(request);
        Money municipalRefund = province.municipalRefund(request, municipalTax);
        Money provincialPayable = tax.minus(refund).atLeastZero();
        Money municipalPayable = province.municipalPayable(request, municipalTax, municipalRefund);
        return LandTransferTax.builder()
                .engine(Engine.of(engineVersion, province.tablesUsed()))
                .province(request.getProvince())
                .tax(tax)
                .refund(refund)
                .municipalTax(municipalTax)
                .municipalRefund(municipalRefund)
                .payable(provincialPayable.plus(municipalPayable))
                .build();
    }
}
