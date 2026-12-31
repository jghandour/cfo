package com.jagsits.financial.personal.benefit.oas;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * The pension for one start, by year.
 *
 * @param firstFullYear        the first calendar year it's paid in full: the year its annual amounts are for
 * @param nominal              each amount in the dollars of the year it's paid (grown with the request's inflation from
 *     `asOfYear`)
 * @param real                 the same in `asOfYear`'s dollars
 * @param payable              whether any pension is payable on this start (none under s. 3(2)(b)'s test)
 * @param deferredMonths       the months the deferral increase counts, with residencyYears what the pension is worked
 *     out on; none when nothing is payable
 * @param suspensions          the months payment of a payable pension is suspended in from its first payment, for
 *     ceasing to reside in Canada or six months outside it under 20 years
 * @param periodsAbroad        the request's: GIS reads the months not resident in Canada from them
 */
@With
@Builder(toBuilder = true)
public record OasEstimate(
        int startAge,
        YearMonth firstPayment,
        Year firstFullYear,
        int residencyYears,

        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "7.1(1)", name = "Voluntary deferral")
        Rate deferralIncreaseRate,

        OasCalculator.Amounts nominal,
        OasCalculator.Amounts real,

        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "3(1)", name = "Full pension")
        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "3(2)", name = "Partial pension")
        boolean payable,

        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "7.1(1)", name = "Voluntary deferral")
        int deferredMonths,

        @Statute(
                act = Act.OLD_AGE_SECURITY_ACT,
                section = "9(1)",
                name = "Suspension of pension where pensioner leaves Canada")
        @Statute(
                act = Act.OLD_AGE_SECURITY_ACT,
                section = "9(3)",
                name = "Suspension of pension where pensioner ceases to reside in Canada")
        List<Suspension> suspensions,

        List<PeriodAbroad> periodsAbroad) {

    public OasEstimate {
        requireNonNull(firstPayment);
        requireNonNull(firstFullYear);
        requireNonNull(deferralIncreaseRate);
        requireNonNull(nominal);
        requireNonNull(real);
        suspensions = List.copyOf(suspensions);
        periodsAbroad = List.copyOf(periodsAbroad);
    }

    public boolean suspendedIn(YearMonth month) {
        return suspensions.stream().anyMatch(s -> s.covers(month));
    }

    @SuppressWarnings("unused")
    @JsonIgnore
    @FormLine(form = Form.T4A_OAS, line = "18", name = "Taxable pension paid", precision = Precision.CENTS)
    @FormLine(form = Form.T1, line = "11300", name = "Old age security pension", precision = Precision.CENTS)
    public Money grossPension() {
        return nominal.annual().gross();
    }

    /**
     * The months payment is suspended in, the first to the last.
     *
     * @param until empty: it isn't resumed
     */
    @Builder(toBuilder = true)
    public record Suspension(
            @Statute(
                    act = Act.OLD_AGE_SECURITY_ACT,
                    section = "9(1)",
                    name = "Suspension of pension where pensioner leaves Canada")
            @Statute(
                    act = Act.OLD_AGE_SECURITY_ACT,
                    section = "9(3)",
                    name = "Suspension of pension where pensioner ceases to reside in Canada")
            YearMonth from,

            @Statute(
                    act = Act.OLD_AGE_SECURITY_ACT,
                    section = "9(1)",
                    name = "Suspension of pension where pensioner leaves Canada")
            @Statute(
                    act = Act.OLD_AGE_SECURITY_ACT,
                    section = "9(3)",
                    name = "Suspension of pension where pensioner ceases to reside in Canada")
            @Nullable
            YearMonth until) {

        public Suspension {
            requireNonNull(from);
        }

        public Optional<YearMonth> findUntil() {
            return Optional.ofNullable(until);
        }

        boolean covers(YearMonth month) {
            return !month.isBefore(from) && findUntil().filter(month::isAfter).isEmpty();
        }
    }

    @SuppressWarnings("unused")
    @JsonIgnore
    @FormLine(form = Form.T1, line = "23500", name = "Social benefits repayment", precision = Precision.CENTS)
    @FormLine(form = Form.T1, line = "42200", name = "Social benefits repayment", precision = Precision.CENTS)
    public Money recoveryTax() {
        return nominal.annual().recovery();
    }
}
