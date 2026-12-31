package com.jagsits.financial.estate;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

public interface SharesAtDeathRules {

    /**
     * The estate's disposition of shares it winds up: its cost is their value at the death (s. 70(5)(b)), its proceeds
     * the paid-up capital returned (the rest being a deemed dividend, s. 84(2), s. 54 "proceeds of disposition" (j)), so
     * a capital loss after the stop-loss rule or a capital gain. {@code windUp} is what the estate's shares were paid;
     * {@code capitalReceivedBefore} and {@code taxableReceivedBefore} the dividends the estate received on them before
     * it (s. 112(3.2)(a)(i), (ii)), which the stop-loss rule counts with the wind-up's.
     */
    WindUpDisposition windUpDisposition(
            Money value, Money gain, WindUpPaidOut windUp, Money capitalReceivedBefore, Money taxableReceivedBefore);

    /**
     * The estate's disposition of NewCo's shares on NewCo's winding-up under a post-mortem pipeline: their paid-up
     * capital returned (s. 54 "proceeds of disposition" (j)) against their cost (value at death less the note: the
     * shares' part of the sale's proceeds), the loss cut by s. 112(3.2)(a) without the 50% carve-out in s.
     * 112(3.2)(a)(iii) (NewCo's shares were issued on the sale, not acquired as a consequence of the death).
     */
    WindUpDisposition pipelineDisposition(Money value, Money note, WindUpPaidOut purchaserWindUp);

    /**
     * The estate's sale of the deceased's shares to NewCo, immediately after the death: proceeds the note and NewCo's
     * shares, together the shares' value, against the same cost (s. 70(5)(b)), so a loss of the outlays and
     * expenses alone (s. 40(1)(a)(i), (b)), deemed nil while NewCo holds the shares (s. 40(3.3), (3.4)(a)) but for what
     * the legal representative elects carried back (s. 40(3.61)).
     */
    WindUpDisposition pipelineSale(Money value, Money outlaysAndExpenses);

    /**
     * The sale's loss deemed nil, the estate's again once NewCo, deemed to hold the shares after the corporation's
     * winding-up into it (s. 40(3.5)(c)(ii)), winds up in turn: a loss from the disposition of the shares immediately
     * before then (s. 40(3.4)(b)(i)), its outlays the whole of it.
     */
    WindUpDisposition pipelineLossReleased(Money loss);

    TablesUsed tablesUsed();

    /**
     * The estate's disposition of the shares on its T3 Schedule 1 (line 3, other shares).
     *
     * @param adjustedCostBase  their value at the death (s. 70(5)(b)), or value at death less note for NewCo shares
     * @param outlaysAndExpenses the estate's outlays and expenses on a post-mortem pipeline sale (s. 40(1)(a)(i)); null
     *                           outside a pipeline
     * @param capitalGain       the gain, or the loss after the stop-loss rule, negative: line 1032 is column 2 less
     *                          columns 3 and 4 on the form, which has no column for the stop-loss reduction; the law
     *                          cuts the loss by it (s. 112(3.2)), so it is added back here
     */
    @Builder(toBuilder = true)
    record WindUpDisposition(
            @FormLine(
                    form = Form.T3_SCHEDULE_1,
                    line = "1031",
                    name = "Total proceeds of disposition",
                    precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
            Money proceedsOfDisposition,

            @FormLine(
                    form = Form.T3_SCHEDULE_1,
                    line = "line 3 column 3",
                    name = "Adjusted cost base",
                    precision = Precision.CENTS)
            Money adjustedCostBase,

            @FormLine(
                    form = Form.T3_SCHEDULE_1,
                    line = "line 3 column 4",
                    name = "Outlays and expenses (from dispositions)",
                    precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
            @Nullable
            Money outlaysAndExpenses,

            @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
            Money stopLossReduction,

            @FormLine(form = Form.T3_SCHEDULE_1, line = "1032", name = "Gain (or loss)", precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "39(1)(a)", name = "Capital gain")
            @Statute(act = Act.INCOME_TAX_ACT, section = "39(1)(b)", name = "Capital loss")
            Money capitalGain) {

        public static final WindUpDisposition NONE = WindUpDisposition.builder()
                .proceedsOfDisposition(Money.ZERO)
                .adjustedCostBase(Money.ZERO)
                .stopLossReduction(Money.ZERO)
                .capitalGain(Money.ZERO)
                .build();

        public WindUpDisposition {
            requireNonNull(proceedsOfDisposition);
            requireNonNull(adjustedCostBase);
            requireNonNull(stopLossReduction);
            requireNonNull(capitalGain);
        }

        public WindUpDisposition plus(WindUpDisposition other) {
            Money outlays = outlaysAndExpenses == null
                    ? other.outlaysAndExpenses
                    : other.outlaysAndExpenses == null
                            ? outlaysAndExpenses
                            : outlaysAndExpenses.plus(other.outlaysAndExpenses);
            return builder()
                    .proceedsOfDisposition(proceedsOfDisposition.plus(other.proceedsOfDisposition))
                    .adjustedCostBase(adjustedCostBase.plus(other.adjustedCostBase))
                    .outlaysAndExpenses(outlays)
                    .stopLossReduction(stopLossReduction.plus(other.stopLossReduction))
                    .capitalGain(capitalGain.plus(other.capitalGain))
                    .build();
        }

        /**
         * s. 164(6)(a), (c): the excess of the estate's capital losses in the year over its capital gains from the
         * disposition of capital property of the estate, up to which the legal representative may elect a part to be
         * treated as the deceased's capital loss.
         */
        public Money carriedBack() {
            return capitalGain.negate().atLeastZero();
        }
    }
}
