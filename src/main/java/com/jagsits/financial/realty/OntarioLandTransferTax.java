package com.jagsits.financial.realty;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.realty.LandTransferTaxCalculator.LandTransferTaxRequest;
import java.math.RoundingMode;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;

/**
 * Ontario land transfer tax (Land Transfer Tax Act, R.S.O. 1990, c. L.6, s. 2(1)) and first-time homebuyer refund
 * (s. 9.2(2), (2.1)(b), (3)).
 */
@RequiredArgsConstructor
final class OntarioLandTransferTax implements ProvincialLandTransferTax {

    private final OntarioLandTransferTaxTables tables;
    private final TablesUsed tablesUsed;

    @Override
    public Province province() {
        return Province.ON;
    }

    @Override
    public TablesUsed tablesUsed() {
        return tablesUsed;
    }

    @Override
    public LocalDate fromDate() {
        return tables.getFromDate();
    }

    @Override
    @Statute(act = Act.ONTARIO_LAND_TRANSFER_TAX_ACT, section = "2(1)", name = "Land transfer tax")
    public Money tax(LandTransferTaxRequest request) {
        Money consideration = request.getValueOfTheConsideration();
        Money total = applyBrackets(consideration, tables.getBrackets());
        int units = singleFamilyResidences(request);
        if (units >= tables.getResidentialSurtaxMinUnits()
                && units <= tables.getResidentialSurtaxMaxUnits()
                && consideration.isGreaterThan(tables.getResidentialSurtaxThreshold())) {
            Money excess = consideration.minus(tables.getResidentialSurtaxThreshold());
            total = total.plus(
                    excess.times(tables.getResidentialSurtaxRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        }
        return total;
    }

    @Override
    @Statute(act = Act.ONTARIO_LAND_TRANSFER_TAX_ACT, section = "9.2(2)", name = "First-time homebuyer refund")
    public Money refund(LandTransferTaxRequest request, Money tax) {
        return firstTimeRefund(request, tax, tables.getMaxFirstTimeRefund());
    }

    @Override
    @Statute(
            act = Act.TORONTO_MUNICIPAL_LAND_TRANSFER_TAX,
            section = "760-9.2",
            name = "Toronto municipal land transfer tax")
    public Money municipalTax(LandTransferTaxRequest request) {
        if (!isToronto(request)) {
            return Money.ZERO;
        }
        var toronto = tables.getToronto();
        int units = singleFamilyResidences(request);
        boolean residential = units >= toronto.getResidentialMinUnits() && units <= toronto.getResidentialMaxUnits();
        var brackets =
                residential ? residentialBracketsFor(request.getDate(), toronto) : toronto.getNonResidentialBrackets();
        return applyBrackets(request.getValueOfTheConsideration(), brackets);
    }

    @Override
    @Statute(
            act = Act.TORONTO_MUNICIPAL_LAND_TRANSFER_TAX,
            section = "760-60",
            name = "Toronto first-time purchaser rebate")
    public Money municipalRefund(LandTransferTaxRequest request, Money municipalTax) {
        if (!isToronto(request)) {
            return Money.ZERO;
        }
        return firstTimeRefund(request, municipalTax, tables.getToronto().getMaxFirstTimeRefund());
    }

    @Override
    @Statute(
            act = Act.TORONTO_MUNICIPAL_LAND_TRANSFER_TAX,
            section = "760-10",
            name = "Toronto minimum municipal land transfer tax")
    public Money municipalPayable(LandTransferTaxRequest request, Money municipalTax, Money municipalRefund) {
        Money net = municipalTax.minus(municipalRefund).atLeastZero();
        if (net.isLessThan(tables.getToronto().getMinimumTaxPayable())) {
            return Money.ZERO;
        }
        return net;
    }

    @Override
    @SuppressWarnings("ConstantValue")
    public void validate(LandTransferTaxRequest request, Violations violations) {
        var provincial = request.findProvincial().orElse(null);
        if (!(provincial instanceof OntarioPurchase ontario)) {
            return;
        }
        LocalDate torontoFrom = tables.getToronto().getFromDate();
        if (ontario.isToronto()
                && request.getDate() != null
                && !request.getDate().isBefore(tables.getFromDate())
                && request.getDate().isBefore(torontoFrom)) {
            violations.parameter("fromDate", torontoFrom).at("must not be before {fromDate} for Toronto", "date");
        }
        var purchasers = ontario.getFirstTimePurchasers();
        if (purchasers == null || purchasers.isEmpty()) {
            return;
        }
        Rate totalShare = Rate.ZERO;
        boolean anyQualifying = false;
        for (var purchaser : purchasers) {
            if (purchaser == null) {
                continue;
            }
            if (purchaser.getShare() != null) {
                totalShare = totalShare.plus(purchaser.getShare());
            }
            if (purchaser.isQualifying()) {
                anyQualifying = true;
            }
        }
        if (totalShare.compareTo(Rate.ONE) > 0) {
            violations.at("shares must add up to at most 1", "provincial", "firstTimePurchasers");
        }
        if (anyQualifying && ontario.getSingleFamilyResidences() != null && ontario.getSingleFamilyResidences() < 1) {
            violations.at(
                    "must be at least 1 for a first-time homebuyer refund (s. 9.2(2))",
                    "provincial",
                    "singleFamilyResidences");
        }
    }

    private static Money applyBrackets(
            Money consideration, java.util.List<OntarioLandTransferTaxTables.Bracket> brackets) {
        Money previous = Money.ZERO;
        Money total = Money.ZERO;
        for (var bracket : brackets) {
            Money upper = bracket.getUpTo() == null ? consideration : consideration.min(bracket.getUpTo());
            Money slice = upper.minus(previous).atLeastZero();
            total = total.plus(slice.times(bracket.getRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            if (bracket.getUpTo() == null) {
                continue;
            }
            if (!consideration.isGreaterThan(bracket.getUpTo())) {
                break;
            }
            previous = bracket.getUpTo();
        }
        return total;
    }

    private static java.util.List<OntarioLandTransferTaxTables.Bracket> residentialBracketsFor(
            LocalDate date, OntarioLandTransferTaxTables.Toronto toronto) {
        var chosen = toronto.getResidentialSchedules().getFirst();
        for (var schedule : toronto.getResidentialSchedules()) {
            if (!date.isBefore(schedule.getEffectiveFrom())) {
                chosen = schedule;
            }
        }
        return chosen.getBrackets();
    }

    private static Money firstTimeRefund(LandTransferTaxRequest request, Money tax, Money maxRefund) {
        if (!tax.isPositive()) {
            return Money.ZERO;
        }
        var provincial = request.findProvincial().orElse(null);
        if (!(provincial instanceof OntarioPurchase ontario)
                || ontario.getSingleFamilyResidences() < 1
                || ontario.getFirstTimePurchasers().isEmpty()) {
            return Money.ZERO;
        }
        Rate qualifyingShare = Rate.ZERO;
        for (var purchaser : ontario.getFirstTimePurchasers()) {
            if (purchaser.isQualifying()) {
                qualifyingShare = qualifyingShare.plus(purchaser.getShare());
            }
        }
        if (!qualifyingShare.isPositive()) {
            return Money.ZERO;
        }
        Money maxForAll = tax.min(maxRefund);
        return maxForAll.times(qualifyingShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    private static boolean isToronto(LandTransferTaxRequest request) {
        return request.findProvincial().orElse(null) instanceof OntarioPurchase ontario && ontario.isToronto();
    }

    private static int singleFamilyResidences(LandTransferTaxRequest request) {
        return request.findProvincial().orElse(null) instanceof OntarioPurchase ontario
                ? ontario.getSingleFamilyResidences()
                : OntarioPurchase.DEFAULT_SINGLE_FAMILY_RESIDENCES;
    }
}
