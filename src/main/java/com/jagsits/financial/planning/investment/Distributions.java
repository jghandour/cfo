package com.jagsits.financial.planning.investment;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.planning.flow.TaxCharacter;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.With;

/**
 * What holdings distributed over a span, by kind: the investment side's, with return of capital and its gain. Not
 * {@code CorporateInvestmentIncome}, the corporation's year by T2 line, which the calculator builds from tax
 * characters because it can't read {@code planning.investment}.
 *
 * @param foreignIncome       before the foreign tax withheld
 * @param capitalGains        capital gains distributed (realized without a sale)
 * @param returnOfCapitalGain return of capital paid out beyond the cost base: a capital gain
 */
@With
@Builder(toBuilder = true)
public record Distributions(
        Money interest,
        Money foreignIncome,
        Money foreignTax,
        Money eligibleDividends,
        Money nonEligibleDividends,
        Money capitalGains,
        Money returnOfCapital,
        Money returnOfCapitalGain) {

    public Distributions {
        requireNonNull(interest);
        requireNonNull(foreignIncome);
        requireNonNull(foreignTax);
        requireNonNull(eligibleDividends);
        requireNonNull(nonEligibleDividends);
        requireNonNull(capitalGains);
        requireNonNull(returnOfCapital);
        requireNonNull(returnOfCapitalGain);
    }

    public static DistributionsBuilder builder() {
        return new DistributionsBuilder()
                .interest(Money.ZERO)
                .foreignIncome(Money.ZERO)
                .foreignTax(Money.ZERO)
                .eligibleDividends(Money.ZERO)
                .nonEligibleDividends(Money.ZERO)
                .capitalGains(Money.ZERO)
                .returnOfCapital(Money.ZERO)
                .returnOfCapitalGain(Money.ZERO);
    }

    public static final Distributions NONE = Distributions.builder().build();

    public Money getCash() {
        return interest.plus(foreignIncome)
                .minus(foreignTax)
                .plus(eligibleDividends)
                .plus(nonEligibleDividends)
                .plus(capitalGains)
                .plus(returnOfCapital);
    }

    /**
     * What its holder earned, one per tax character (none for a kind it didn't distribute); return of capital is
     * NON_TAXABLE, and the gain on return of capital past the cost base is the holder's to book as realized.
     */
    public List<Earning> earnings() {
        var earnings = new ArrayList<Earning>();
        Earning.add(earnings, TaxCharacter.INTEREST, interest, Money.ZERO);
        Earning.add(earnings, TaxCharacter.FOREIGN_INCOME, foreignIncome, foreignTax);
        Earning.add(earnings, TaxCharacter.ELIGIBLE_DIVIDEND, eligibleDividends, Money.ZERO);
        Earning.add(earnings, TaxCharacter.NON_ELIGIBLE_DIVIDEND, nonEligibleDividends, Money.ZERO);
        Earning.add(earnings, TaxCharacter.TRUST_CAPITAL_GAIN, capitalGains, Money.ZERO);
        Earning.add(earnings, TaxCharacter.NON_TAXABLE, returnOfCapital, Money.ZERO);
        return earnings;
    }

    /**
     * The gross is its holder's income, the net (less the tax withheld abroad) what arrives. What a holding produces before
     * it's booked: a flow keeps its components flat like every other flow rather than holding one.
     */
    @Builder(toBuilder = true)
    public record Earning(TaxCharacter character, Money gross, Money withheld) {
        public Earning {
            requireNonNull(character);
            requireNonNull(gross);
            requireNonNull(withheld);
        }

        public Money net() {
            return gross.minus(withheld);
        }

        private static void add(List<Earning> earnings, TaxCharacter character, Money gross, Money withheld) {
            if (!gross.isZero()) {
                earnings.add(Earning.builder()
                        .character(character)
                        .gross(gross)
                        .withheld(withheld)
                        .build());
            }
        }
    }

    public Distributions plus(Distributions other) {
        return Distributions.builder()
                .interest(interest.plus(other.interest))
                .foreignIncome(foreignIncome.plus(other.foreignIncome))
                .foreignTax(foreignTax.plus(other.foreignTax))
                .eligibleDividends(eligibleDividends.plus(other.eligibleDividends))
                .nonEligibleDividends(nonEligibleDividends.plus(other.nonEligibleDividends))
                .capitalGains(capitalGains.plus(other.capitalGains))
                .returnOfCapital(returnOfCapital.plus(other.returnOfCapital))
                .returnOfCapitalGain(returnOfCapitalGain.plus(other.returnOfCapitalGain))
                .build();
    }

    /**
     * Its parts by {@code shares} of it, each kind shared among them at the cent ({@link Money#sharedAmong}), so they add
     * up to it; what the shares leave of the whole (their sum below one) is no one's part here.
     */
    public <K> Map<K, Distributions> sharedAmong(Map<K, Rate> shares) {
        var interests = interest.sharedByShares(shares);
        var foreignIncomes = foreignIncome.sharedByShares(shares);
        var foreignTaxes = foreignTax.sharedByShares(shares);
        var eligibles = eligibleDividends.sharedByShares(shares);
        var nonEligibles = nonEligibleDividends.sharedByShares(shares);
        var gains = capitalGains.sharedByShares(shares);
        var returns = returnOfCapital.sharedByShares(shares);
        var returnGains = returnOfCapitalGain.sharedByShares(shares);
        var parts = new LinkedHashMap<K, Distributions>();
        for (var key : shares.keySet()) {
            parts.put(
                    key,
                    Distributions.builder()
                            .interest(getRequired(interests, key))
                            .foreignIncome(getRequired(foreignIncomes, key))
                            .foreignTax(getRequired(foreignTaxes, key))
                            .eligibleDividends(getRequired(eligibles, key))
                            .nonEligibleDividends(getRequired(nonEligibles, key))
                            .capitalGains(getRequired(gains, key))
                            .returnOfCapital(getRequired(returns, key))
                            .returnOfCapitalGain(getRequired(returnGains, key))
                            .build());
        }
        return parts;
    }

    /** Each amount's share: a part of the holdings' distributions. */
    public Distributions times(Rate share) {
        return Distributions.builder()
                .interest(interest.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .foreignIncome(foreignIncome.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .foreignTax(foreignTax.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .eligibleDividends(eligibleDividends.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .nonEligibleDividends(nonEligibleDividends.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .capitalGains(capitalGains.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .returnOfCapital(returnOfCapital.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .returnOfCapitalGain(returnOfCapitalGain.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .build();
    }
}
