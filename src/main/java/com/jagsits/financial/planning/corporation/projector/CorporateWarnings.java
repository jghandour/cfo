package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.planning.corporation.model.Corporation;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;

final class CorporateWarnings {

    private CorporateWarnings() {}

    static List<Warning> of(
            Year year, Corporation c, OpenCorporateYear open, CorporateTax tax, LoansNotRepaid loansNotRepaid) {
        var warnings = new ArrayList<>(tax.warnings());
        if (open.inputs().hstIneligible()) {
            warnings.add(Warning.of(
                    year,
                    "HST_QUICK_METHOD_INELIGIBLE",
                    List.of(c.getId()),
                    String.format(
                            "%s's revenue last year was over the quick method's limit: no HST kept this year.",
                            c.displayName())));
        }
        Money shortfall = open.shortfall();
        if (shortfall.isPositive()) {
            warnings.add(Warning.builder()
                    .year(year)
                    .code("CORPORATE_SHORTFALL")
                    .about(List.of(c.getId()))
                    .amount(shortfall)
                    .message(String.format(
                            "%s couldn't pay this from its cash and investments: it's left unpaid.", c.displayName()))
                    .build());
        }
        open.estateRedemptionsShort()
                .forEach((deceased, left) -> warnings.add(Warning.builder()
                        .year(year)
                        .code("ESTATE_REDEMPTION_SHORT")
                        .about(List.of(c.getId(), deceased))
                        .amount(left)
                        .message(String.format(
                                "%s couldn't pay this of the price of the shares it redeemed from an earlier estate"
                                        + " (ITA s. 84(3)) from its cash and investments: it's left unpaid, a shortfall,"
                                        + " and the estate's figures are at the whole price.",
                                c.displayName()))
                        .build()));
        Money unpaid = open.unpaidDividends();
        if (unpaid.isPositive()) {
            warnings.add(Warning.builder()
                    .year(year)
                    .code("DIVIDENDS_NOT_PAID")
                    .about(List.of(c.getId()))
                    .amount(unpaid)
                    .message(String.format(
                            "%s couldn't pay this of the dividends declared to the corporations and trusts holding it: a "
                                    + "corporation can't pay a dividend it can't afford (%s), so it isn't paid or received.",
                            c.displayName(), c.corporationsStatute().getSolvencyTest()))
                    .build());
        }
        for (var account : c.shareholderLoans()) {
            // What its taxation year's days couldn't repay, whichever of the household's years they are in.
            Money notRepaid = loansNotRepaid.in(account.getId(), open.taxYear());
            if (notRepaid.isPositive()) {
                warnings.add(Warning.builder()
                        .year(year)
                        .code("SHAREHOLDER_LOAN_NOT_REPAID")
                        .about(List.of(c.getId(), account.getId()))
                        .amount(notRepaid)
                        .message(String.format(
                                "%s couldn't repay this on %s: what it pays out in a year (loan"
                                        + " repayments and dividends) is limited to what it had at its start. It's still owed.",
                                c.displayName(), account.displayName()))
                        .build());
            }
        }
        open.run()
                .marginCalls()
                .forEach((debtId, paid) -> warnings.add(Warning.builder()
                        .year(year)
                        .code("MARGIN_CALL")
                        .about(List.of(c.getId(), debtId))
                        .amount(paid)
                        .message(String.format(
                                "%s's portfolio line of credit %s exceeded its maintenance LTV and triggered a margin call cure.",
                                c.displayName(), debtId.value()))
                        .build()));
        return warnings;
    }
}
