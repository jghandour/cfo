package com.jagsits.financial.personal.benefit.credit;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.PaidTo;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.ProvincialBenefit;
import java.time.LocalDate;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The Ontario trillium benefit for a month (Taxation Act, 2007 s. 103.2(2)): its Ontario sales tax credit, energy and
 * property tax credit and Northern Ontario energy credit, paid together.
 *
 * @param paid s. 103.3(3.0.1) on each of the couple's 12 months of all three
 */
@JsonTypeName("ON")
@Builder(toBuilder = true)
public record OntarioTrilliumBenefit(
        @Nullable EnergyAndPropertyTaxCredit energyAndPropertyTaxCredit,
        @Nullable NorthernEnergyCredit northernEnergyCredit,

        @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "103.3(3.0.1)", name = "Payment arrangements")
        Money paid,

        @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "103.3(3.0.1)", name = "Payment arrangements")
        Money paidToSpouse,

        @Nullable LocalDate paymentDate,
        @JsonIgnore TablesUsed tables)
        implements ProvincialBenefit {

    public OntarioTrilliumBenefit {
        requireNonNull(paid);
        requireNonNull(paidToSpouse);
        requireNonNull(tables);
    }

    public Optional<EnergyAndPropertyTaxCredit> findEnergyAndPropertyTaxCredit() {
        return Optional.ofNullable(energyAndPropertyTaxCredit);
    }

    public Optional<NorthernEnergyCredit> findNorthernEnergyCredit() {
        return Optional.ofNullable(northernEnergyCredit);
    }

    @Override
    public Optional<LocalDate> findPaymentDate() {
        return Optional.ofNullable(paymentDate);
    }

    /**
     * ss. 103.9 to 103.11.
     *
     * @param annual twelve times the month's, on the household of the one who has it
     */
    @Builder(toBuilder = true)
    public record EnergyAndPropertyTaxCredit(
            PaidTo paidTo,

            @Statute(
                    act = Act.ONTARIO_TAXATION_ACT,
                    section = "103.9(1)",
                    name = "Ontario energy and property tax credit")
            Money annual) {

        public EnergyAndPropertyTaxCredit {
            requireNonNull(paidTo);
            requireNonNull(annual);
        }
    }

    /**
     * s. 103.12.
     *
     * @param annual twelve times the month's, on the household of the one who has it
     */
    @Builder(toBuilder = true)
    public record NorthernEnergyCredit(
            PaidTo paidTo,

            @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "103.12(1)", name = "Northern Ontario energy credit")
            Money annual) {

        public NorthernEnergyCredit {
            requireNonNull(paidTo);
            requireNonNull(annual);
        }
    }
}
