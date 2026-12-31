package com.jagsits.financial.estate;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.personal.tax.Instalments;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.ProvincialTrustSolverBounds;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

public interface EstateIncomeTaxCalculator extends Calculator {
    EstateIncomeTax calculate(EstateIncomeTaxRequest request);

    /** Rounding noise and step bounds for {@code province}'s trust return in solver searches. */
    ProvincialTrustSolverBounds solverBounds(Province province);

    /**
     * The year's T3, its deemed disposition (s. 104(4)), the request's distributions in its order (s. 107(2)), each
     * holding's cost amount at the year's end, and the year's instalments: a trust's as an individual's (s. 104(2), s.
     * 156(1)), on its T3 tax, its net tax owing and instalment base alike; none in a graduated rate estate's year (s.
     * 156.1(2)(c)), and none on a day outside its taxation year.
     */
    @Builder(toBuilder = true)
    record EstateIncomeTax(
            Engine engine,
            Year year,
            GraduatedRateEstateTax tax,
            T3Schedule1Totals schedule1,
            T3Step5 step5,
            @Nullable DeemedDisposition deemedDisposition,
            List<Distribution> distributions,
            List<WindingUp> windingUps,
            List<HeldProperty> holdings,
            Instalments instalments,
            List<Warning> warnings)
            implements Warned<EstateIncomeTax> {

        @Override
        public EstateIncomeTax withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static EstateIncomeTaxBuilder builder() {
            return new EstateIncomeTaxBuilder().warnings(List.of()).windingUps(List.of());
        }

        public EstateIncomeTax {
            warnings = List.copyOf(warnings);
            requireNonNull(engine);
            requireNonNull(year);
            requireNonNull(tax);
            requireNonNull(schedule1);
            requireNonNull(step5);
            distributions = List.copyOf(distributions);
            windingUps = List.copyOf(windingUps);
            holdings = List.copyOf(holdings);
            requireNonNull(instalments);
        }

        public Optional<DeemedDisposition> findDeemedDisposition() {
            return Optional.ofNullable(deemedDisposition);
        }
    }

    /**
     * The year's s. 104(4) day and what the trust still held at its end, deemed disposed of at fair market value.
     *
     * @param attributedGains the parts of its gains s. 75(2) makes each contributor's, on their return
     */
    @Builder(toBuilder = true)
    record DeemedDisposition(LocalDate date, List<DisposedProperty> properties, List<AttributedGain> attributedGains) {

        public DeemedDisposition {
            requireNonNull(date);
            properties = List.copyOf(properties);
            attributedGains = List.copyOf(attributedGains);
        }
    }

    /**
     * A holding's part still held at the day's end, its proceeds the cost it's reacquired at.
     *
     * @param gain a loss negative, as s. 112(3.2) or (3.3) deems it
     * @param stopLoss what s. 112(3.2) or (3.3) took off the loss
     */
    @Builder(toBuilder = true)
    record DisposedProperty(
            String name,

            @Statute(act = Act.INCOME_TAX_ACT, section = "104(4)", name = "Deemed disposition by trust")
            Money proceeds,

            @FormLine(
                    form = Form.T3_SCHEDULE_1,
                    line = "line 3 column 3",
                    name = "Adjusted cost base",
                    precision = Precision.CENTS)
            Money adjustedCostBase,

            @Statute(act = Act.INCOME_TAX_ACT, section = "104(4)", name = "Deemed disposition by trust")
            Money gain,

            @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "112(3.3)",
                    name = "Loss on share held by trust — special cases")
            Money stopLoss) {

        public DisposedProperty {
            requireNonNull(name);
            requireNonNull(proceeds);
            requireNonNull(adjustedCostBase);
            requireNonNull(gain);
            requireNonNull(stopLoss);
        }
    }

    /** A holding's cost amount at the year's end: of what the trust still holds, after the year's dispositions. */
    @Builder(toBuilder = true)
    record HeldProperty(
            String name,

            @Statute(act = Act.INCOME_TAX_ACT, section = "104(4)", name = "Deemed disposition by trust")
            Money costAmount) {

        public HeldProperty {
            requireNonNull(name);
            requireNonNull(costAmount);
        }
    }

    /**
     * A distribution of the trust's property: at its cost amount (s. 107(2)) or its fair market value (s. 107(4.1),
     * (2.1)).
     *
     * @param attributedGains the parts of its gains s. 75(2) makes each contributor's, on their return
     */
    @Builder(toBuilder = true)
    record Distribution(
            String name,
            boolean atFairMarketValue,
            List<DistributedProperty> properties,
            List<AttributedGain> attributedGains) {

        public Distribution {
            requireNonNull(name);
            properties = List.copyOf(properties);
            attributedGains = List.copyOf(attributedGains);
        }
    }

    /**
     * A property distributed.
     *
     * @param proceeds the trust's proceeds of disposition (s. 107(2)(a), (2.1)(a))
     * @param cost the beneficiary's cost (s. 107(2)(b), (2.1)(b))
     * @param gain a loss negative, as s. 112(3.2) or (3.3) deems it; nil where s. 40(3.4)(a) deems it so
     * @param suspendedLoss the loss s. 40(3.4)(a) deems nil, the trust's at a later time (b)
     * @param stopLoss what s. 112(3.2) or (3.3) took off the loss, before s. 40(3.4)
     */
    @Builder(toBuilder = true)
    record DistributedProperty(
            String name,

            @Statute(act = Act.INCOME_TAX_ACT, section = "107(2)", name = "Distribution by personal trust")
            Money proceeds,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "107(2)(b)",
                    name = "Beneficiary's cost of the property distributed")
            Money cost,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "107(4.1)",
                    name = "Where subsection 75(2) applicable to trust")
            Money gain,

            @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(b)", name = "Loss on certain properties")
            Money suspendedLoss,

            @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "112(3.3)",
                    name = "Loss on share held by trust — special cases")
            Money stopLoss) {

        public DistributedProperty {
            requireNonNull(name);
            requireNonNull(proceeds);
            requireNonNull(cost);
            requireNonNull(gain);
            requireNonNull(suspendedLoss);
            requireNonNull(stopLoss);
        }
    }

    /**
     * A holding's shares cancelled on its corporation's winding-up: proceeds the paid-up capital returned (s. 54
     * "proceeds of disposition" (j)), never a suspended loss (no one owns the shares at the end of the 30 days, s.
     * 40(3.3)(c)).
     *
     * @param gain a loss negative, as s. 112(3.2) or (3.3) deems it
     * @param stopLoss what s. 112(3.2) or (3.3) took off the loss
     * @param attributedGains the parts of its gain s. 75(2) makes each contributor's, on their return
     */
    @Builder(toBuilder = true)
    record WindingUp(
            String name,
            LocalDate date,

            @Statute(act = Act.INCOME_TAX_ACT, section = "54", name = "Proceeds of disposition")
            Money proceeds,

            @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
            Money gain,

            @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "112(3.3)",
                    name = "Loss on share held by trust — special cases")
            Money stopLoss,

            List<AttributedGain> attributedGains) {

        public WindingUp {
            requireNonNull(name);
            requireNonNull(date);
            requireNonNull(proceeds);
            requireNonNull(gain);
            requireNonNull(stopLoss);
            attributedGains = List.copyOf(attributedGains);
        }
    }

    @Builder(toBuilder = true)
    record AttributedGain(
            String name,

            @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
            Money amount) {

        public AttributedGain {
            requireNonNull(name);
            requireNonNull(amount);
        }
    }
}
