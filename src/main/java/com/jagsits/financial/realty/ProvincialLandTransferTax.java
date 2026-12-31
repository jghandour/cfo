package com.jagsits.financial.realty;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.realty.LandTransferTaxCalculator.LandTransferTaxRequest;
import java.time.LocalDate;

/** A province's land transfer tax rules and first-time purchaser refund. */
public interface ProvincialLandTransferTax {

    Province province();

    TablesUsed tablesUsed();

    LocalDate fromDate();

    Money tax(LandTransferTaxRequest request);

    Money refund(LandTransferTaxRequest request, Money tax);

    Money municipalTax(LandTransferTaxRequest request);

    Money municipalRefund(LandTransferTaxRequest request, Money municipalTax);

    Money municipalPayable(LandTransferTaxRequest request, Money municipalTax, Money municipalRefund);

    void validate(LandTransferTaxRequest request, Violations violations);
}
