package com.jagsits.financial.personal.benefit.oas;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.personal.benefit.cpp.BreakEven;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.Value;
import lombok.With;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * The OAS pension for one person (reference/oas), its one entry point for the endpoint, the projection and the
 * specification: by start age from 65 to 70, or on one start with its monthly schedule for the months asked. Its
 * constants are {@link OasRules}'.
 */
public interface OasCalculator extends Calculator {

    OasEstimateResponse calculate(OasEstimateRequest request);

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    @JsonSubTypes({
        @JsonSubTypes.Type(value = EachAge.class, name = "EACH_AGE"),
        @JsonSubTypes.Type(value = OneStart.class, name = "ONE_START")
    })
    sealed interface Starts permits EachAge, OneStart {

        @JsonIgnore
        Type getType();

        default Optional<YearMonth> findFirstPayment() {
            return Optional.empty();
        }

        default Optional<Death> findDeath() {
            return Optional.empty();
        }

        default Optional<YearMonth> findScheduleUntil() {
            return Optional.empty();
        }

        enum Type {
            EACH_AGE,
            ONE_START
        }
    }

    @Getter
    @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
    @EqualsAndHashCode
    @ToString
    @SuperBuilder(toBuilder = true)
    @Jacksonized
    final class EachAge implements Starts {

        @JsonIgnore
        @Override
        public Type getType() {
            return Type.EACH_AGE;
        }
    }

    /**
     * The pension first paid in firstPayment (held between the months after 65 and 70 where the plan dates it), with
     * each month's payment to scheduleUntil, none after the month of death.
     */
    @Getter
    @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
    @EqualsAndHashCode
    @ToString
    @SuperBuilder(toBuilder = true)
    @Jacksonized
    @ScheduleFromFirstPayment
    final class OneStart implements Starts {

        @NotNull
        @FormLine(form = Form.ISP_3550, line = "B1", name = "When do you want your OAS pension to start?")
        YearMonth firstPayment;

        /**
         * The last month scheduled; empty: none (the pension alone).
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        YearMonth scheduleUntil;

        /**
         * The pensioner's death; empty: none asked.
         */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Death death;

        @Override
        @SuppressWarnings("ConstantValue")
        public Optional<YearMonth> findFirstPayment() {
            return Optional.ofNullable(firstPayment);
        }

        @Override
        public Optional<YearMonth> findScheduleUntil() {
            return Optional.ofNullable(scheduleUntil);
        }

        @Override
        public Optional<Death> findDeath() {
            return Optional.ofNullable(death);
        }

        @JsonIgnore
        @Override
        public Type getType() {
            return Type.ONE_START;
        }
    }

    /**
     * The pensioner's death in a month: the pension is paid for it and ceases after it (OAS Act s. 8(3)).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Death {

        @NotNull
        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "8(3)", name = "Duration of the pension")
        YearMonth month;
    }

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    sealed interface OasEstimateResponse extends Warned<OasEstimateResponse>
            permits EachAgeResponse, OasOneStartResponse {

        Engine engine();

        /**
         * The year whose dollars the real amounts are in, as the CPP estimate's: here always the reference year, since
         * the real amounts are its published quarter's (the law's own figures, not deflated), where the CPP's are
         * deflated to the request's.
         */
        Year asOfYear();

        Money recoveryThreshold();
    }

    /**
     * The pension from each start age.
     *
     * @param earliestAge       the first start age, the one each break-even is against
     * @param breakEvenUntilAge the age a break-even is looked for until
     */
    @JsonTypeName("EACH_AGE")
    @With
    @Builder(toBuilder = true)
    record EachAgeResponse(
            Engine engine,
            Year asOfYear,

            @Statute(act = Act.INCOME_TAX_ACT, section = "180.2(2)(b)", name = "Social benefits repayment threshold")
            Money recoveryThreshold,

            @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "3(1)", name = "Full pension")
            int earliestAge,

            @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "7.1(4)", name = "Deferral's limit")
            int latestAge,

            @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "7(5)", name = "Increase at 75")
            int increaseAge,

            @Planner int breakEvenUntilAge,
            List<AgeEstimate> estimates,
            List<Warning> warnings)
            implements OasEstimateResponse {

        @Override
        public EachAgeResponse withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static EachAgeResponseBuilder builder() {
            return new EachAgeResponseBuilder().warnings(List.of());
        }

        public EachAgeResponse {
            warnings = List.copyOf(warnings);
            requireNonNull(engine);
            requireNonNull(asOfYear);
            requireNonNull(recoveryThreshold);
            estimates = List.copyOf(estimates);
        }
    }

    /**
     * A start age's pension and when it catches up with starting at 65.
     *
     * @param breakEvenVs65 when starting at this age has paid as much in total as starting at 65 (null at 65); before
     *                      tax
     */
    @Builder(toBuilder = true)
    record AgeEstimate(
            @JsonUnwrapped OasEstimate estimate, @Nullable BreakEven breakEvenVs65) {

        public AgeEstimate {
            requireNonNull(estimate);
        }
    }

    /**
     * A pension and its recovery tax for a year.
     *
     * @param annual firstFullYear's pension, and its recovery tax at otherNetIncome + the OAS: nominal, its months at
     * their quarters' amounts; real, twelve months at the reference quarter's
     */
    @With
    @Builder(toBuilder = true)
    record Amounts(
            @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "7", name = "Amount of pension")
            @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "7.1(1)", name = "Voluntary deferral")
            Money monthly,

            @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "7(5)", name = "Increase at 75")
            @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "7.1(5)", name = "Increase at 75 of a deferred pension")
            Money monthlyFrom75,

            OasAmounts annual) {

        public Amounts {
            requireNonNull(monthly);
            requireNonNull(monthlyFrom75);
            requireNonNull(annual);
        }
    }
}
