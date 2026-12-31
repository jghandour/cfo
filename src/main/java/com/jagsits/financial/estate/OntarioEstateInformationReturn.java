package com.jagsits.financial.estate;

import static com.jagsits.financial.common.form.Form.ON_ESTATE_INFORMATION_RETURN;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonTypeName;
import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.estate.ProbateCalculator.Probate.ProvincialReturn;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Ontario's Estate Information Return (9955E), Section I: the estate's assets by kind and its estate administration
 * tax, and when the return is due where the day the certificate is issued is given. Line 8, nil on the first $50,000, is never
 * more.
 */
@JsonTypeName("ON")
@Builder(toBuilder = true)
public record OntarioEstateInformationReturn(
        @FormLine(
                form = ON_ESTATE_INFORMATION_RETURN,
                line = "1",
                name = "Total Net Value of all Real Estate in Ontario",
                precision = Precision.DOLLARS)
        Money realEstate,

        @FormLine(
                form = ON_ESTATE_INFORMATION_RETURN,
                line = "2",
                name = "Total Value of all Bank Accounts",
                precision = Precision.DOLLARS)
        Money bankAccounts,

        @FormLine(
                form = ON_ESTATE_INFORMATION_RETURN,
                line = "3",
                name = "Total Value of all Investments",
                precision = Precision.DOLLARS)
        Money investments,

        @FormLine(
                form = ON_ESTATE_INFORMATION_RETURN,
                line = "4",
                name = "Total Value of all Vehicles and Vessels",
                precision = Precision.DOLLARS)
        Money vehiclesAndVessels,

        @FormLine(
                form = ON_ESTATE_INFORMATION_RETURN,
                line = "5",
                name = "Total Value of all Other Assets",
                precision = Precision.DOLLARS)
        Money otherAssets,

        @FormLine(
                form = ON_ESTATE_INFORMATION_RETURN,
                line = "6",
                name = "Total Value of all Estate Assets",
                precision = Precision.DOLLARS)
        Money totalEstateAssets,

        @FormLine(
                form = ON_ESTATE_INFORMATION_RETURN,
                line = "7",
                name = "Total Estate Assets rounded up to $1,000",
                precision = Precision.DOLLARS)
        Money roundedEstateAssets,

        @FormLine(
                form = ON_ESTATE_INFORMATION_RETURN,
                line = "9",
                name = "$15 for each $1,000 over $50,000",
                precision = Precision.DOLLARS)
        Money taxOverExemption,

        @FormLine(
                form = ON_ESTATE_INFORMATION_RETURN,
                line = "10",
                name = "Total Amount of Estate Administration Tax Payable",
                precision = Precision.DOLLARS)
        Money taxPayable,

        @FormLine(
                form = ON_ESTATE_INFORMATION_RETURN,
                line = "11",
                name = "Total Amount of Deposit Paid",
                precision = Precision.DOLLARS)
        Money deposit,

        @FormLine(
                form = ON_ESTATE_INFORMATION_RETURN,
                line = "12",
                name = "Net Amount of Tax Owing (or Refund)",
                precision = Precision.DOLLARS)
        Money netTaxOwing,

        @Statute(
                act = Act.ONTARIO_ESTATE_INFORMATION_REGULATION,
                section = "3(1)",
                name = "Estate Information Return's due date")
        @Nullable
        DueDay returnDue)
        implements ProvincialReturn {

    @Override
    public OntarioEstateInformationReturn deflate(Factor inflationFactor) {
        return toBuilder()
                .realEstate(realEstate.deflate(inflationFactor))
                .bankAccounts(bankAccounts.deflate(inflationFactor))
                .investments(investments.deflate(inflationFactor))
                .vehiclesAndVessels(vehiclesAndVessels.deflate(inflationFactor))
                .otherAssets(otherAssets.deflate(inflationFactor))
                .totalEstateAssets(totalEstateAssets.deflate(inflationFactor))
                .roundedEstateAssets(roundedEstateAssets.deflate(inflationFactor))
                .taxOverExemption(taxOverExemption.deflate(inflationFactor))
                .taxPayable(taxPayable.deflate(inflationFactor))
                .deposit(deposit.deflate(inflationFactor))
                .netTaxOwing(netTaxOwing.deflate(inflationFactor))
                .build();
    }

    @Override
    public Optional<DueDay> findReturnDue() {
        return Optional.ofNullable(returnDue);
    }

    public OntarioEstateInformationReturn {
        requireNonNull(realEstate);
        requireNonNull(bankAccounts);
        requireNonNull(investments);
        requireNonNull(vehiclesAndVessels);
        requireNonNull(otherAssets);
        requireNonNull(totalEstateAssets);
        requireNonNull(roundedEstateAssets);
        requireNonNull(taxOverExemption);
        requireNonNull(taxPayable);
        requireNonNull(deposit);
        requireNonNull(netTaxOwing);
    }
}
