package com.jagsits.financial.estate;

import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest.Asset;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest.BankAccount;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest.Investment;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest.OtherAsset;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest.RealEstate;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest.VehicleOrVessel;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A rate on each unit or part of one over the exemption (Estate Administration Tax Act, 1998 s. 2(6.1)). A secondary
 * will's assets, which need no certificate, aren't in the estate it's on.
 */
@RequiredArgsConstructor
final class OntarioEstateAdministrationTax implements ProvincialProbate {

    private static final Money DOLLAR = Money.of(1);

    private final OntarioEstateTables tables;
    private final TablesUsed tablesUsed;
    private final TimeLimits timeLimits;

    @Override
    public Province province() {
        return Province.ON;
    }

    @Override
    public TablesUsed tablesUsed() {
        return tablesUsed;
    }

    /**
     * "Less the actual value of any encumbrance on real property": every real property's comes off all the property, so
     * an underwater property's excess reduces the rest (the Estate Information Return's guide, 9955E Section D: a
     * property's net value "may be negative").
     */
    @Override
    @Statute(act = Act.ESTATE_ADMINISTRATION_TAX_ACT, section = "1(1)", name = "Value of the estate")
    public Money value(Asset asset) {
        return switch (asset) {
            case RealEstate realEstate -> realEstate.valueOwned().minus(realEstate.getEncumbrances());
            case BankAccount _, Investment _, VehicleOrVessel _, OtherAsset _ -> asset.valueOwned();
        };
    }

    @Override
    @Statute(act = Act.ESTATE_ADMINISTRATION_TAX_ACT, section = "2(6.1)", name = "Estate administration tax")
    public Money tax(Money valueOfEstate) {
        return valueOfEstate
                .minus(tables.getExemptValue())
                .atLeastZero()
                .roundedTo(tables.getValueRoundedUpTo(), RoundingMode.CEILING)
                .times(tables.getTaxRate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * Not real estate situated outside Ontario: the value of the estate is what s. 32 of the Estates Act has disclosed,
     * and the Estate Information Return leaves it out (its guide, 9955E, Section D: "Do not include real estate situated
     * outside Ontario"). It still passes under the will. Real estate given no place is the estate's province's.
     */
    @Override
    @Statute(act = Act.ONTARIO_ESTATES_ACT, section = "32(1)", name = "Evaluation")
    public boolean reaches(Asset asset) {
        return !(asset instanceof RealEstate realEstate)
                || realEstate
                        .findProvinceOrState()
                        .map(place -> place == province().getSubdivision())
                        .orElse(true);
    }

    /** The deposit, the tax, is paid with the application (s. 3(1), (2)), and applied to it on the issuance (s. 3(5)). */
    @Override
    @Statute(act = Act.ESTATE_ADMINISTRATION_TAX_ACT, section = "3(1)", name = "Deposit on account of tax")
    @Statute(act = Act.ESTATE_ADMINISTRATION_TAX_ACT, section = "3(2)", name = "Amount of deposit")
    @Statute(act = Act.ESTATE_ADMINISTRATION_TAX_ACT, section = "3(5)", name = "Deposit applied to the tax")
    public LocalDate paidOn(LocalDate applied) {
        return applied;
    }

    @Override
    public TablesUsed datesTablesUsed() {
        return timeLimits.tablesUsed(province());
    }

    /**
     * Received by the Ministry no later than 180 days after the certificate is issued (O. Reg. 310/14 s. 3(1), 2): a
     * holiday runs to the next day that isn't one (Legislation Act, 2006 s. 89(1)), a day the Ministry isn't open during
     * its regular hours to the next day it is (s. 89(2)).
     */
    @Statute(
            act = Act.ONTARIO_ESTATE_INFORMATION_REGULATION,
            section = "3(1)",
            name = "Estate Information Return's due date")
    @Statute(act = Act.ONTARIO_ESTATE_INFORMATION_REGULATION, section = "2", name = "Deemed day of giving return")
    @Statute(act = Act.ONTARIO_LEGISLATION_ACT, section = "89(1)", name = "Time limits and holidays")
    @Statute(act = Act.ONTARIO_LEGISLATION_ACT, section = "89(2)", name = "Days on which offices closed")
    DueDay returnDue(LocalDate issued) {
        return timeLimits.dueDay(issued.plusDays(180), province(), tables.getMinistryClosedOn());
    }

    /**
     * A grant limited to part of the property sets forth only that part's value (Estates Act s. 32(3)): the secondary
     * will's, which needs no certificate, isn't in the value of the probated estate (Granovsky Estate v. Ontario, 1998).
     */
    @Override
    @Statute(act = Act.ONTARIO_ESTATES_ACT, section = "32(3)", name = "Evaluation of limited grant")
    public boolean secondaryWillAvoidsProbate() {
        return true;
    }

    /**
     * Sections D to H's totals on Section I's lines 1 to 5, each in dollars ("Enter Dollars only"), line 6 their sum as
     * written. Lines 7 to 10 are the Act's, on the value of the estate at the cent (s. 2(6.1): "$15 for each $1,000 or
     * part thereof", the cent past a thousand a part of one), which line 6 as written can be a dollar or two from.
     */
    @Override
    public OntarioEstateInformationReturn estateReturn(
            List<Asset> assets, Money tax, Money deposit, @Nullable LocalDate granted) {
        var totals = new EnumMap<Asset.Type, Money>(Asset.Type.class);
        assets.forEach(asset -> totals.merge(asset.getType(), value(asset), Money::plus));
        Money valueOfEstate = totals.values().stream().reduce(Money.ZERO, Money::plus);
        var written = new EnumMap<Asset.Type, Money>(Asset.Type.class);
        totals.forEach((type, total) -> written.put(type, inDollars(total)));
        return OntarioEstateInformationReturn.builder()
                .realEstate(written.getOrDefault(Asset.Type.REAL_ESTATE, Money.ZERO))
                .bankAccounts(written.getOrDefault(Asset.Type.BANK_ACCOUNT, Money.ZERO))
                .investments(written.getOrDefault(Asset.Type.INVESTMENT, Money.ZERO))
                .vehiclesAndVessels(written.getOrDefault(Asset.Type.VEHICLE_OR_VESSEL, Money.ZERO))
                .otherAssets(written.getOrDefault(Asset.Type.OTHER, Money.ZERO))
                .totalEstateAssets(Money.sum(written.values()))
                .roundedEstateAssets(valueOfEstate.roundedTo(tables.getValueRoundedUpTo(), RoundingMode.CEILING))
                .taxOverExemption(tax)
                .taxPayable(tax)
                .deposit(deposit)
                .netTaxOwing(tax.minus(deposit))
                .returnDue(granted == null ? null : returnDue(granted))
                .build();
    }

    /** Section I's: the nearest dollar, half up (docs/model/probate.md, Rounding). */
    private static Money inDollars(Money amount) {
        return amount.roundedTo(DOLLAR, RoundingMode.HALF_UP);
    }
}
