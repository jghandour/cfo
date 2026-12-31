package com.jagsits.financial.estate;

import com.jagsits.financial.capital.CapitalPropertyRules;
import com.jagsits.financial.capital.TrustShareLoss;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
class DefaultSharesAtDeathRules implements SharesAtDeathRules {

    private final CapitalPropertyRules rules;
    private final TablesUsed tablesUsed;

    @Override
    public TablesUsed tablesUsed() {
        return tablesUsed;
    }

    @Override
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
    public WindUpDisposition windUpDisposition(
            Money value, Money gain, WindUpPaidOut windUp, Money capitalReceivedBefore, Money taxableReceivedBefore) {
        // Shares acquired as a consequence of the death and disposed of within the graduated rate estate's first three
        // taxation years (WindsUpInTheFirstThreeYears): (a)(iii) takes off half the lesser of the loss and the gain at
        // death.
        Money loss = value.minus(windUp.paidUpCapitalReturned()).atLeastZero();
        Money stopLoss = stopLoss(loss, windUp, capitalReceivedBefore, taxableReceivedBefore, gain.atLeastZero());
        return WindUpDisposition.builder()
                .proceedsOfDisposition(windUp.paidUpCapitalReturned())
                .adjustedCostBase(value)
                .stopLossReduction(stopLoss)
                .capitalGain(windUp.paidUpCapitalReturned()
                        .minus(value)
                        .atLeastZero()
                        .minus(loss.minus(stopLoss)))
                .build();
    }

    @Override
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
    public WindUpDisposition pipelineDisposition(Money value, Money note, WindUpPaidOut purchaserWindUp) {
        // NewCo's shares were issued on the s. 84.1 sale, not acquired as a consequence of the death: (a)(iii) is nil.
        Money adjustedCostBase = value.minus(note);
        Money proceeds = purchaserWindUp.paidUpCapitalReturned();
        Money loss = adjustedCostBase.minus(proceeds).atLeastZero();
        Money stopLoss = stopLoss(loss, purchaserWindUp, Money.ZERO, Money.ZERO, null);
        return WindUpDisposition.builder()
                .proceedsOfDisposition(proceeds)
                .adjustedCostBase(adjustedCostBase)
                .stopLossReduction(stopLoss)
                .capitalGain(proceeds.minus(adjustedCostBase).plus(stopLoss))
                .build();
    }

    /**
     * s. 112(3.2) on the estate's {@code loss} on the shares, the dividends received on them those it received before
     * the winding-up and those the winding-up pays (s. 84(2), the capital dividend under s. 83(2), s. 88(2)(b)(i)): none
     * designated to a corporation, partnership or trust ((b); docs/model/README.md, Scope).
     */
    private Money stopLoss(
            Money loss,
            WindUpPaidOut paid,
            Money capitalBefore,
            Money taxableBefore,
            @Nullable Money capitalGainAtDeath) {
        return TrustShareLoss.stopLoss(
                loss,
                TrustShareLoss.OnTheShares.builder()
                        .capitalDividends(paid.capitalDividend().plus(capitalBefore))
                        .taxableDividends(paid.eligibleDividend()
                                .plus(paid.nonEligibleDividend())
                                .plus(taxableBefore))
                        .designatedToCorporationsPartnershipsOrTrusts(Money.ZERO)
                        .lifeInsuranceCapitalDividendsDesignated(Money.ZERO)
                        .capitalGainAtDeath(capitalGainAtDeath)
                        .build(),
                rules.getCapitalDividendStopLossShare());
    }

    @Override
    @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
    @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(a)", name = "Loss on certain properties")
    @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.61)", name = "Exception — estate loss carried back")
    public WindUpDisposition pipelineSale(Money value, Money outlaysAndExpenses) {
        return WindUpDisposition.builder()
                .proceedsOfDisposition(value)
                .adjustedCostBase(value)
                .outlaysAndExpenses(outlaysAndExpenses)
                .stopLossReduction(Money.ZERO)
                .capitalGain(outlaysAndExpenses.negate())
                .build();
    }

    @Override
    @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(b)", name = "Loss on certain properties")
    @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.5)", name = "Deemed identical property")
    public WindUpDisposition pipelineLossReleased(Money loss) {
        return WindUpDisposition.builder()
                .proceedsOfDisposition(Money.ZERO)
                .adjustedCostBase(Money.ZERO)
                .outlaysAndExpenses(loss)
                .stopLossReduction(Money.ZERO)
                .capitalGain(loss.negate())
                .build();
    }
}
