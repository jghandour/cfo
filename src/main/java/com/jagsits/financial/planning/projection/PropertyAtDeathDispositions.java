package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.estate.PropertyAtDeath;
import com.jagsits.financial.estate.PropertyAtDeathCalculator;
import com.jagsits.financial.planning.household.projector.DeathDispositions;
import java.util.ArrayList;
import java.util.List;

/**
 * The household projector's questions at a death, put to the property at death calculator. Public for the tests that
 * run the household projector on its own (BookedFlowsTest, in app): the projection's own use is YearRunner's.
 */
public final class PropertyAtDeathDispositions {

    private PropertyAtDeathDispositions() {}

    /**
     * What a death does to the deceased's holdings, as the property at death calculator has it: their RRSPs and RRIFs
     * (a LIRA is an RRSP and a LIF a RRIF) at their balance, paid to the spouse as their beneficiary or to the estate,
     * the spouse transferring what they may to their RRSP; a TFSA to the spouse as its successor holder; a
     * non-registered account's holdings, each capital property, to the spouse or the estate.
     */
    public static DeathDispositions of(PropertyAtDeathCalculator calculator) {
        return new DeathDispositions() {
            @Override
            public List<DeathDispositions.Paid> plans(
                    DeathDispositions.Death death, List<DeathDispositions.Plan> plans) {
                return calculator.calculate(PropertyAtDeathRequests.forPlans(death, plans)).properties().stream()
                        .map(d -> DeathDispositions.Paid.builder()
                                .toDeceased(d.rrspDeemedReceived()
                                        .minus(d.refundOfPremiums())
                                        .plus(d.rrifDeemedReceived())
                                        .minus(d.designatedBenefit()))
                                .refundOfPremiums(d.refundOfPremiums())
                                .designatedBenefit(d.designatedBenefit())
                                .transferable(d.refundOfPremiums().plus(d.eligibleAmount()))
                                .build())
                        .toList();
            }

            @Override
            public DeathDispositions.Sold account(DeathDispositions.Death death, DeathDispositions.Held held) {
                var built = PropertyAtDeathRequests.forAccount(death, held);
                var dispositions = calculator.calculate(built.request()).properties();
                var gains = new ArrayList<Money>();
                var sold = new ArrayList<Rate>();
                int next = 0;
                for (var shares : built.parts()) {
                    Money gain = Money.ZERO;
                    Rate deemed = Rate.ZERO;
                    for (Rate part : shares) {
                        var disposition = dispositions.get(next++);
                        gain = gain.plus(disposition.capitalGain());
                        deemed = disposition.rolledOver() ? deemed : deemed.plus(part);
                    }
                    gains.add(gain);
                    sold.add(deemed);
                }
                Money fhsaDistribution = dispositions.stream()
                        .map(PropertyAtDeath.Disposition::fhsaBeneficiaryDistribution)
                        .filter(java.util.Objects::nonNull)
                        .collect(Money.summing());
                return DeathDispositions.Sold.builder()
                        .rolledOver(dispositions.stream().anyMatch(PropertyAtDeath.Disposition::rolledOver))
                        .gains(gains)
                        .sold(sold)
                        .fhsaBeneficiaryDistribution(fhsaDistribution)
                        .build();
            }
        };
    }
}
