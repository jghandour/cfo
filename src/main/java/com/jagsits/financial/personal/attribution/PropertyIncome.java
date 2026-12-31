package com.jagsits.financial.personal.attribution;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.common.form.Form.T1;
import static com.jagsits.financial.common.form.Form.T1_SCHEDULE_3;
import static com.jagsits.financial.common.form.Form.T5;

import com.jagsits.financial.common.AbstractMoney;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;
import org.springframework.util.function.SingletonSupplier;

/**
 * Income from property and gains on its dispositions, by the lines they go on: dividends at their actual amounts and
 * gains before inclusion, as the T1 and Schedule 3 take them.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class PropertyIncome {

    public static final PropertyIncome NONE = PropertyIncome.builder().build();

    @FormLine(form = T1, line = "12100", name = "Interest and other investment income", precision = Precision.CENTS)
    @NotNull
    @Builder.Default
    Money interestAndInvestmentIncome = Money.ZERO;

    @FormLine(form = T5, line = "24", name = "Actual amount of eligible dividends", precision = Precision.CENTS)
    @NotNull
    @Builder.Default
    Money eligibleDividends = Money.ZERO;

    @FormLine(
            form = T5,
            line = "10",
            name = "Actual amount of dividends other than eligible dividends",
            precision = Precision.CENTS)
    @NotNull
    @Builder.Default
    Money nonEligibleDividends = Money.ZERO;

    @FormLine(form = T5, line = "15", name = "Foreign income", precision = Precision.CENTS)
    @NotNull
    @Builder.Default
    Money foreignNonBusinessIncome = Money.ZERO;

    @FormLine(form = T5, line = "16", name = "Foreign tax paid", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money foreignNonBusinessTaxPaid = Money.ZERO;

    @FormLine(
            form = T1,
            line = "22100",
            name = "Carrying charges, interest expenses and other expenses",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money carryingCharges = Money.ZERO;

    @FormLine(form = T1_SCHEDULE_3, line = "13200", name = "Total gain or loss", precision = Precision.CENTS)
    @NotNull
    @Builder.Default
    Money sharesGainOrLoss = Money.ZERO;

    @FormLine(form = T1_SCHEDULE_3, line = "15300", name = "Total gain or loss on bonds", precision = Precision.CENTS)
    @NotNull
    @Builder.Default
    Money bondsGainOrLoss = Money.ZERO;

    /**
     * A trust's taxable capital gains designated to the recipient (s. 104(21)): income from the units under s. 104(13),
     * deemed a gain only for ss. 3 and 111, and from a disposition of no property the recipient was given, so s. 74.1(1)
     * attributes it as income, not s. 74.2(1) as a gain. s. 9(3) takes out of income from a property only a gain "from
     * the disposition of that property": the units aren't disposed of. Through a trust the property was given to, s.
     * 74.3(1)(b)'s, for s. 74.2.
     */
    @FormLine(
            form = T1_SCHEDULE_3,
            line = "17600",
            name = "Capital gains or losses from T3 slips",
            precision = Precision.CENTS)
    @Statute(act = Act.INCOME_TAX_ACT, section = "104(21)", name = "Designation in respect of taxable capital gains")
    @Statute(act = Act.INCOME_TAX_ACT, section = "9(3)", name = "Gains and losses not included")
    @NotNull
    @Builder.Default
    Money trustCapitalGains = Money.ZERO;

    public PropertyIncome plus(PropertyIncome other) {
        return new PropertyIncome(
                interestAndInvestmentIncome.plus(other.interestAndInvestmentIncome),
                eligibleDividends.plus(other.eligibleDividends),
                nonEligibleDividends.plus(other.nonEligibleDividends),
                foreignNonBusinessIncome.plus(other.foreignNonBusinessIncome),
                foreignNonBusinessTaxPaid.plus(other.foreignNonBusinessTaxPaid),
                carryingCharges.plus(other.carryingCharges),
                sharesGainOrLoss.plus(other.sharesGainOrLoss),
                bondsGainOrLoss.plus(other.bondsGainOrLoss),
                trustCapitalGains.plus(other.trustCapitalGains));
    }

    PropertyIncome minus(PropertyIncome other) {
        return plus(other.eachLine(Money::negate));
    }

    /** Each line's share. */
    public PropertyIncome times(Rate share) {
        return eachLine(line -> line.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
    }

    private PropertyIncome eachLine(UnaryOperator<Money> amount) {
        return new PropertyIncome(
                amount.apply(interestAndInvestmentIncome),
                amount.apply(eligibleDividends),
                amount.apply(nonEligibleDividends),
                amount.apply(foreignNonBusinessIncome),
                amount.apply(foreignNonBusinessTaxPaid),
                amount.apply(carryingCharges),
                amount.apply(sharesGainOrLoss),
                amount.apply(bondsGainOrLoss),
                amount.apply(trustCapitalGains));
    }

    /**
     * Its parts by {@code weights} of all, each line shared among them at the cent ({@link Money#sharedAmong}), so they
     * add up to the line.
     */
    public <K> Map<K, PropertyIncome> sharedAmong(Map<K, BigDecimal> weights) {
        boolean anyPositiveWeight = false;
        for (var w : weights.values()) {
            int sign = w.signum();
            if (sign < 0) {
                throw new IllegalArgumentException("a weight is nil or more: " + weights + ", unshared 0");
            }
            if (sign > 0) {
                anyPositiveWeight = true;
            }
        }
        if (isZero()) {
            var parts = LinkedHashMap.<K, PropertyIncome>newLinkedHashMap(weights.size());
            for (var key : weights.keySet()) {
                parts.put(key, NONE);
            }
            return parts;
        }
        if (!anyPositiveWeight) {
            throw new IllegalArgumentException("an amount is shared by some weight: " + this + " by " + weights);
        }
        if (weights.size() == 1) {
            var key = weights.keySet().iterator().next();
            var parts = LinkedHashMap.<K, PropertyIncome>newLinkedHashMap(1);
            parts.put(key, this);
            return parts;
        }
        var interest = shareIfNonZero(interestAndInvestmentIncome, weights);
        var eligible = shareIfNonZero(eligibleDividends, weights);
        var nonEligible = shareIfNonZero(nonEligibleDividends, weights);
        var foreign = shareIfNonZero(foreignNonBusinessIncome, weights);
        var foreignTax = shareIfNonZero(foreignNonBusinessTaxPaid, weights);
        var charges = shareIfNonZero(carryingCharges, weights);
        var shareGains = shareIfNonZero(sharesGainOrLoss, weights);
        var bondGains = shareIfNonZero(bondsGainOrLoss, weights);
        var trustGains = shareIfNonZero(trustCapitalGains, weights);
        var parts = LinkedHashMap.<K, PropertyIncome>newLinkedHashMap(weights.size());
        for (var key : weights.keySet()) {
            parts.put(
                    key,
                    new PropertyIncome(
                            part(interest, key),
                            part(eligible, key),
                            part(nonEligible, key),
                            part(foreign, key),
                            part(foreignTax, key),
                            part(charges, key),
                            part(shareGains, key),
                            part(bondGains, key),
                            part(trustGains, key)));
        }
        return parts;
    }

    private boolean isZero() {
        return equals(NONE);
    }

    private static <K> @Nullable Map<K, Money> shareIfNonZero(Money amount, Map<K, BigDecimal> weights) {
        return amount.isZero() ? null : amount.sharedAmong(weights);
    }

    private static <K> Money part(@Nullable Map<K, Money> shared, K key) {
        return shared == null ? Money.ZERO : getRequired(shared, key);
    }

    /**
     * Of each line, at most what's left of {@code whole}'s once {@code anothers} is taken out of it: s. 74.1(1)'s "and
     * not of that person", what another's attribution already deemed theirs being no longer the recipient's to move.
     * A line nothing of which is another's is left as it is.
     */
    PropertyIncome atMostTheRestOf(PropertyIncome whole, PropertyIncome anothers) {
        return new PropertyIncome(
                atMost(
                        interestAndInvestmentIncome,
                        whole.interestAndInvestmentIncome,
                        anothers.interestAndInvestmentIncome),
                atMost(eligibleDividends, whole.eligibleDividends, anothers.eligibleDividends),
                atMost(nonEligibleDividends, whole.nonEligibleDividends, anothers.nonEligibleDividends),
                atMost(foreignNonBusinessIncome, whole.foreignNonBusinessIncome, anothers.foreignNonBusinessIncome),
                atMost(foreignNonBusinessTaxPaid, whole.foreignNonBusinessTaxPaid, anothers.foreignNonBusinessTaxPaid),
                atMost(carryingCharges, whole.carryingCharges, anothers.carryingCharges),
                atMost(sharesGainOrLoss, whole.sharesGainOrLoss, anothers.sharesGainOrLoss),
                atMost(bondsGainOrLoss, whole.bondsGainOrLoss, anothers.bondsGainOrLoss),
                atMost(trustCapitalGains, whole.trustCapitalGains, anothers.trustCapitalGains));
    }

    private static Money atMost(Money moved, Money whole, Money anothers) {
        return anothers.isZero() ? moved : moved.min(whole.minus(anothers));
    }

    /** How far apart the two are, line by line, in all. */
    public Money apart(PropertyIncome other) {
        var difference = minus(other);
        return Money.sum(List.of(
                difference.interestAndInvestmentIncome.abs(),
                difference.eligibleDividends.abs(),
                difference.nonEligibleDividends.abs(),
                difference.foreignNonBusinessIncome.abs(),
                difference.foreignNonBusinessTaxPaid.abs(),
                difference.carryingCharges.abs(),
                difference.sharesGainOrLoss.abs(),
                difference.bondsGainOrLoss.abs(),
                difference.trustCapitalGains.abs()));
    }

    /** Each line times an exact share, at the cent, half up. */
    PropertyIncome times(Ratio share) {
        return eachLine(line -> line.times(share));
    }

    PropertyIncome proRata(AbstractMoney<?> part, AbstractMoney<?> whole) {
        return eachLine(line -> line.proRata(part, whole).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
    }

    /**
     * What s. 12(1)(m) includes of it from a trust: its income lines, before the recipient's own charges; not the gains
     * designated to them (s. 12(1)(m)(i)).
     */
    Money included() {
        return Money.sum(List.of(
                interestAndInvestmentIncome, eligibleDividends, nonEligibleDividends, foreignNonBusinessIncome));
    }

    /**
     * As a trust's income from the property (s. 74.3(1)(a)(ii)): its income lines (dividends at their actual amount,
     * foreign income), less the interest on money borrowed to buy it (s. 20(1)(c)) and the foreign tax past {@code
     * foreignLimit} of the foreign income (s. 20(11), deducted in computing the income from the property), with the
     * taxable part of the gains a fund designated to it, which s. 104(13)(a) includes in its income from the units (s.
     * 104(21) deeming them a gain only for ss. 3 and 111); a gain on disposing of the property is (b)'s, not income.
     * Unrounded: no line writes one property's income. A rate is read only where its amount is there.
     */
    WorkingMoney trustsIncome(SingletonSupplier<Rate> inclusion, SingletonSupplier<Rate> foreignLimit) {
        WorkingMoney foreignTaxDeducted = foreignNonBusinessTaxPaid.isZero()
                ? WorkingMoney.ZERO
                : foreignNonBusinessTaxPaid
                        .toWorking()
                        .minus(foreignNonBusinessIncome.atLeastZero().times(foreignLimit.obtain()))
                        .atLeastZero();
        WorkingMoney fundsGains =
                trustCapitalGains.isZero() ? WorkingMoney.ZERO : trustCapitalGains.times(inclusion.obtain());
        return included()
                .minus(carryingCharges)
                .toWorking()
                .minus(foreignTaxDeducted)
                .plus(fundsGains);
    }

    /** The gains a trust designated (s. 104(21)), alone. */
    PropertyIncome designated() {
        return NONE.withTrustCapitalGains(trustCapitalGains);
    }

    /** The income alone (s. 74.1(1)), its gains left out. */
    PropertyIncome income() {
        return withSharesGainOrLoss(Money.ZERO).withBondsGainOrLoss(Money.ZERO);
    }

    /** The gains alone (s. 74.2(1)), its income left out. */
    PropertyIncome gains() {
        return NONE.withSharesGainOrLoss(sharesGainOrLoss).withBondsGainOrLoss(bondsGainOrLoss);
    }

    Money gainOrLoss() {
        return sharesGainOrLoss.plus(bondsGainOrLoss);
    }
}
