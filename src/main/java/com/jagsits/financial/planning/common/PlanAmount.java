package com.jagsits.financial.planning.common;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.TablesUsed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.RoundingMode;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * Request data only: a run binds it to its market and tables, as what it can be bound for ({@link Payable},
 * {@link ForPerson}), and what's paid is booked and reported as {@link Money}. A pool's is the paying corporation's,
 * worked out as its year starts, and UNREALIZED_GAINS the holdings' on the day of a sale ({@link Gain}).
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = PlanAmount.Fixed.class, name = "FIXED"),
    @JsonSubTypes.Type(value = PlanAmount.TfsaDollarLimit.class, name = "TFSA_DOLLAR_LIMIT"),
    @JsonSubTypes.Type(value = PlanAmount.TfsaRoom.class, name = "TFSA_ROOM"),
    @JsonSubTypes.Type(value = PlanAmount.FhsaRoom.class, name = "FHSA_ROOM"),
    @JsonSubTypes.Type(value = PlanAmount.CesgMaximum.class, name = "CESG_MAXIMUM"),
    @JsonSubTypes.Type(value = PlanAmount.ChildBenefits.class, name = "CHILD_BENEFITS"),
    @JsonSubTypes.Type(value = PlanAmount.RrspRoom.class, name = "RRSP_ROOM"),
    @JsonSubTypes.Type(value = PlanAmount.RrspNewRoom.class, name = "RRSP_NEW_ROOM"),
    @JsonSubTypes.Type(value = PlanAmount.Ympe.class, name = "YMPE"),
    @JsonSubTypes.Type(value = PlanAmount.Yampe.class, name = "YAMPE"),
    @JsonSubTypes.Type(value = PlanAmount.MostRrspRoom.class, name = "MOST_RRSP_ROOM"),
    @JsonSubTypes.Type(value = PlanAmount.OasRecoveryThreshold.class, name = "OAS_RECOVERY_THRESHOLD"),
    @JsonSubTypes.Type(value = PlanAmount.GisThreshold.class, name = "GIS_THRESHOLD"),
    @JsonSubTypes.Type(value = PlanAmount.FederalBracket.class, name = "FEDERAL_BRACKET"),
    @JsonSubTypes.Type(value = PlanAmount.ProvincialBracket.class, name = "PROVINCIAL_BRACKET"),
    @JsonSubTypes.Type(value = PlanAmount.Balance.class, name = "BALANCE"),
    @JsonSubTypes.Type(value = PlanAmount.RrifMinimum.class, name = "RRIF_MINIMUM"),
    @JsonSubTypes.Type(value = PlanAmount.LifMinimum.class, name = "LIF_MINIMUM"),
    @JsonSubTypes.Type(value = PlanAmount.LifMaximum.class, name = "LIF_MAXIMUM"),
    @JsonSubTypes.Type(value = PlanAmount.UnrealizedGains.class, name = "UNREALIZED_GAINS"),
    @JsonSubTypes.Type(value = PlanAmount.CapitalDividendAccount.class, name = "CAPITAL_DIVIDEND_ACCOUNT"),
    @JsonSubTypes.Type(value = PlanAmount.GeneralRateIncomePool.class, name = "GENERAL_RATE_INCOME_POOL"),
    @JsonSubTypes.Type(value = PlanAmount.Erdtoh.class, name = "ERDTOH"),
    @JsonSubTypes.Type(value = PlanAmount.Nerdtoh.class, name = "NERDTOH")
})
public sealed interface PlanAmount {

    PlanAmount normalized(Growth defaultGrowth);

    default Optional<Fixed> findFixed() {
        return Optional.empty();
    }

    default Optional<Money> findValue() {
        return findFixed().map(Fixed::getValue);
    }

    /**
     * A FIXED amount of this value, in startDate dollars: growing as this one does, or, in place of a rule's figure, as
     * its item's default.
     */
    default Fixed withFixedValue(Money value) {
        return findFixed()
                .map(fixed -> fixed.withValue(value))
                .orElseGet(() -> Fixed.builder().value(value).build());
    }

    default Optional<DividendPool> findPool() {
        return Optional.empty();
    }

    /**
     * This amount as the type its field's getter gives the engine: every type the field allows (its
     * {@link AllowedAmountTypes}) is one (ConventionRulesTest), so once validated it is.
     */
    default <T extends PlanAmount> T as(Class<T> type) {
        if (!type.isInstance(this)) {
            throw new IllegalStateException(this + " where only " + type.getSimpleName() + " amounts are allowed");
        }
        return type.cast(this);
    }

    sealed interface Payable extends PlanAmount {

        AmountRule rule(AmountTables tables, Market market);
    }

    sealed interface ForPerson extends PlanAmount {

        AmountRule.Scheduled rule(AmountTables tables, Market market, Province province);
    }

    sealed interface Ahead extends Payable, ForPerson {

        @Override
        AmountRule.Scheduled rule(AmountTables tables, Market market);

        @Override
        default AmountRule.Scheduled rule(AmountTables tables, Market market, Province province) {
            return rule(tables, market);
        }
    }

    sealed interface Gain extends PlanAmount {}

    /** A household GIS ceiling bound: fixed or the year's GIS income cut-off for the household. */
    sealed interface ForGisCeiling extends PlanAmount {}

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Fixed implements Ahead, Gain, ForGisCeiling, Growing {

        @NotNull
        @PositiveOrZero
        @Given
        Money value;

        @Valid
        @Getter(AccessLevel.NONE)
        @Nullable
        Growth growth;

        @Override
        public Optional<Growth> findGrowth() {
            return Optional.ofNullable(growth);
        }

        @Override
        public AmountRule.Scheduled rule(AmountTables tables, Market market) {
            return rule(market);
        }

        public AmountRule.Scheduled rule(Market market) {
            var grows = getGrowth();
            return AmountRule.PerPayment.builder()
                    .payment(year -> grows.grow(value, year, market))
                    .build();
        }

        @Override
        public Fixed normalized(Growth defaultGrowth) {
            return withGrowth(findGrowth().orElse(defaultGrowth).normalized());
        }

        @Override
        public Optional<Fixed> findFixed() {
            return Optional.of(this);
        }
    }

    sealed interface WorkedOut extends PlanAmount {

        @Override
        default PlanAmount normalized(Growth defaultGrowth) {
            return this;
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class TfsaDollarLimit implements WorkedOut, Ahead {

        @Override
        public AmountRule.Scheduled rule(AmountTables tables, Market market) {
            return AmountRule.Yearly.builder()
                    .yearly(year -> tables.tfsaDollarLimit(year, market.indexation()))
                    .read(_ -> TablesUsed.NONE)
                    .build();
        }
    }

    /**
     * The TFSA contribution room open on the day for the receiving TFSA's holder (the dollar limit, unused room carried
     * forward and last year's withdrawals, less what's contributed), spread over the year's payments left; never more
     * than the From account can give (no other account tops it up).
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class TfsaRoom implements WorkedOut, Payable {

        @Override
        public AmountRule rule(AmountTables tables, Market market) {
            return AmountRule.OnTheDay.builder()
                    .rule((holdings, from, to, payment) -> holdings.tfsaRoom(to)
                            .dividedBy(payment.left())
                            .toMoney(Precision.CENTS, RoundingMode.DOWN)
                            .min(holdings.available(from)))
                    .build();
        }
    }

    /**
     * The FHSA participation room open on the day for the receiving FHSA's holder (the $8,000 annual limit plus up to
     * $8,000 carryforward, capped at the $40,000 lifetime limit, less what's contributed), spread over the year's
     * payments left; never more than the From account can give.
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class FhsaRoom implements WorkedOut, Payable {

        @Override
        public AmountRule rule(AmountTables tables, Market market) {
            return AmountRule.OnTheDay.builder()
                    .rule((holdings, from, to, payment) -> holdings.fhsaRoom(to)
                            .dividedBy(payment.left())
                            .toMoney(Precision.CENTS, RoundingMode.DOWN)
                            .min(holdings.available(from)))
                    .build();
        }
    }

    /**
     * The RESP contribution needed on the day to maximize the year's Canada Education Savings Grant for the receiving
     * RESP's eligible beneficiaries ($2,500 per beneficiary, or up to $5,000 when {@code catchUp} is true and unused
     * CESG carry-forward room exists, capped at remaining $50,000 lifetime contribution limit), spread over the year's
     * payments left; never more than the From account can give.
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class CesgMaximum implements WorkedOut, Payable {

        /**
         * Whether to include unused basic CESG carry-forward room (up to twice the annual limit per beneficiary, CESA
         * s. 5(2)–(3)); false contributes only the current year's regular annual basic CESG ceiling.
         */
        @Builder.Default
        boolean catchUp = true;

        @Override
        public AmountRule rule(AmountTables tables, Market market) {
            return AmountRule.OnTheDay.builder()
                    .rule((holdings, from, to, payment) -> holdings.cesgMaximum(to, catchUp)
                            .dividedBy(payment.left())
                            .toMoney(Precision.CENTS, RoundingMode.DOWN)
                            .min(holdings.available(from)))
                    .build();
        }
    }

    /**
     * Un-transferred child benefits (CCB, CDB, provincial child benefit; ITA s. 122.61) received for the receiving
     * account's child owner, funded by the child so exempt from minor attribution (s. 74.1(2)); never more than the
     * From account can give.
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class ChildBenefits implements WorkedOut, Payable {

        @Override
        public AmountRule rule(AmountTables tables, Market market) {
            return AmountRule.OnTheDay.builder()
                    .rule((holdings, from, to, _) -> holdings.childBenefits(to).min(holdings.available(from)))
                    .build();
        }
    }

    /**
     * The RRSP deduction room open on the day for the receiving RRSP's contributor (a spousal RRSP's contributor):
     * their deduction limit with this year's new room, less contributions not yet deducted; spread over the year's
     * payments left; never more than the From account can give.
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class RrspRoom implements WorkedOut, Payable {

        @Override
        public AmountRule rule(AmountTables tables, Market market) {
            return AmountRule.OnTheDay.builder()
                    .rule((holdings, from, to, payment) -> holdings.rrspRoom(to)
                            .dividedBy(payment.left())
                            .toMoney(Precision.CENTS, RoundingMode.DOWN)
                            .min(holdings.available(from)))
                    .build();
        }
    }

    /**
     * The year's new RRSP room only for the receiving RRSP's contributor (last year's earned income up to the dollar
     * limit, less last year's pension adjustment), spread evenly over the year's payments; never more than the From
     * account can give.
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class RrspNewRoom implements WorkedOut, Payable {

        @Override
        public AmountRule rule(AmountTables tables, Market market) {
            return AmountRule.OnTheDay.builder()
                    .rule((holdings, from, to, payment) -> holdings.rrspNewRoom(to)
                            .dividedBy(payment.count())
                            .toMoney(Precision.CENTS, RoundingMode.DOWN)
                            .min(holdings.available(from)))
                    .build();
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class Ympe implements WorkedOut, Ahead {

        @Override
        public AmountRule.Scheduled rule(AmountTables tables, Market market) {
            return tables.ympe(market);
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class Yampe implements WorkedOut, Ahead {

        @Override
        public AmountRule.Scheduled rule(AmountTables tables, Market market) {
            return tables.yampe(market);
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class MostRrspRoom implements WorkedOut, Ahead {

        @Override
        public AmountRule.Scheduled rule(AmountTables tables, Market market) {
            return tables.mostRrspRoom(market);
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class OasRecoveryThreshold implements WorkedOut, Ahead {

        @Override
        public AmountRule.Scheduled rule(AmountTables tables, Market market) {
            return tables.oasRecoveryThreshold(market);
        }
    }

    /**
     * The year's GIS income cut-off for the household (reference/oas): alone, couple both on OAS, or couple with one
     * on OAS, indexed after the published year.
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class GisThreshold implements WorkedOut, ForGisCeiling {}

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class FederalBracket implements WorkedOut, Ahead {

        /**
         * Which bracket's top, from 1, the first's: where the federal rate rises (ITA s. 117(2)).
         */
        @NotNull
        @Min(1)
        Integer bracket;

        @Override
        public AmountRule.Scheduled rule(AmountTables tables, Market market) {
            return tables.federalBracketTop(bracket, market);
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class ProvincialBracket implements WorkedOut, ForPerson {

        /**
         * Which bracket's top, from 1, the first's: where the province's rate rises.
         */
        @NotNull
        @Min(1)
        Integer bracket;

        @Override
        public AmountRule.Scheduled rule(AmountTables tables, Market market, Province province) {
            return tables.provincialBracketTop(bracket, province, market);
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class Balance implements WorkedOut, Payable {

        @Override
        public AmountRule rule(AmountTables tables, Market market) {
            return AmountRule.OnTheDay.builder()
                    .rule((holdings, from, _, _) -> holdings.available(from))
                    .build();
        }
    }

    /** What is left of the fund's minimum for the year, whichever fund the holdings are. */
    sealed interface OfMinimum extends WorkedOut, Payable {

        @Override
        default AmountRule rule(AmountTables tables, Market market) {
            return AmountRule.OnTheDay.builder()
                    // Paid at the cent, rounded up so it meets the minimum, within what the fund can give.
                    .rule((holdings, from, _, _) -> holdings.minimum(from)
                            .roundedTo(Money.CENT, RoundingMode.CEILING)
                            .min(holdings.drawable(from)))
                    .build();
        }
    }

    /**
     * What's left of the RRIF's minimum for the year (paid without withholding); nothing before it's a RRIF.
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class RrifMinimum implements OfMinimum {}

    /**
     * What's left of the LIF's minimum for the year (paid without withholding).
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class LifMinimum implements OfMinimum {}

    /**
     * What's left of the LIF's maximum for the year (its jurisdiction's tables), withdrawn in full: withholding on
     * what's above its minimum comes out of it (Reg. 103(4) rates the payment by its size).
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class LifMaximum implements WorkedOut, Payable {

        @Override
        public AmountRule rule(AmountTables tables, Market market) {
            return AmountRule.OnTheDay.builder()
                    .rule((holdings, from, _, _) -> holdings.drawable(from))
                    .gross(true)
                    .build();
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class UnrealizedGains implements WorkedOut, Gain {}

    /**
     * What it holds at the start of the year (the dividends that recover an RDTOH: the balance ÷ the dividend refund
     * rate), worked out by the corporation as its year starts and spread over the year's payments.
     */
    sealed interface FromPool extends WorkedOut {

        DividendPool pool();

        @Override
        default Optional<DividendPool> findPool() {
            return Optional.of(pool());
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class CapitalDividendAccount implements FromPool {

        @Override
        public DividendPool pool() {
            return DividendPool.CAPITAL_DIVIDEND_ACCOUNT;
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class GeneralRateIncomePool implements FromPool {

        @Override
        public DividendPool pool() {
            return DividendPool.GENERAL_RATE_INCOME_POOL;
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class Erdtoh implements FromPool {

        @Override
        public DividendPool pool() {
            return DividendPool.ERDTOH;
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class Nerdtoh implements FromPool {

        @Override
        public DividendPool pool() {
            return DividendPool.NERDTOH;
        }
    }
}
