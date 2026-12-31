package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** The T2's page 3: taxable income (ITA ss. 110.1, 111, 112). */
public final class TaxableIncome {

    private TaxableIncome() {}

    @Form("T2")
    @Builder(toBuilder = true)
    public record Lines(
            @Line("300") BigDecimal netIncome,
            @Line("311") BigDecimal charitableDonations,
            @Line("320") BigDecimal taxableDividendsDeductible,
            @Line("331") BigDecimal nonCapitalLosses,
            @Line("332") BigDecimal netCapitalLosses,
            @Line("360") BigDecimal taxableIncome) {

        public Lines {
            requireNonNull(netIncome);
            requireNonNull(charitableDonations);
            requireNonNull(taxableDividendsDeductible);
            requireNonNull(nonCapitalLosses);
            requireNonNull(netCapitalLosses);
            requireNonNull(taxableIncome);
        }
    }

    /**
     * A claim the case leaves out is the most the year can use, in the model's order: the dividends (s. 112(1) deducts
     * an amount equal to them, so the whole), the net capital losses to s. 111(1.1)'s limit, the gifts (the shortest
     * lived) and then the non-capital losses, each no more than the income the ones before leave, but the first two,
     * which may make a non-capital loss (s. 111(8) "non-capital loss" E(b)).
     */
    public static Lines of(CorporateTaxCase c, Schedule1.Lines schedule1) {
        BigDecimal income = schedule1.income();
        BigDecimal dividends = InvestmentIncomeModel.taxableDividendsDeductible(c);
        BigDecimal netCapitalLosses = Amounts.line(netCapitalLosses(c, schedule1));
        BigDecimal left = income.subtract(dividends).subtract(netCapitalLosses);
        BigDecimal gifts = Amounts.line(claimed(c.gifts().claim(), Schedule2.maximumDeduction(c, schedule1), left));
        BigDecimal nonCapitalLosses = Amounts.line(nonCapitalLosses(c, left.subtract(gifts)));
        return Lines.builder()
                .netIncome(schedule1.netIncome())
                .charitableDonations(gifts)
                .taxableDividendsDeductible(dividends)
                .nonCapitalLosses(nonCapitalLosses)
                .netCapitalLosses(netCapitalLosses)
                .taxableIncome(
                        Amounts.excess(income, Amounts.sum(gifts, dividends, nonCapitalLosses, netCapitalLosses)))
                .build();
    }

    /**
     * s. 111(1)(b), (1.1)(a): the lesser of s. 3(b)'s amount and the balances claimed, each at the year's fraction
     * (NetCapitalLosses); a claim given is line 225, in full, so its part at the year's fraction (line 332 ÷ B).
     */
    private static BigDecimal netCapitalLosses(CorporateTaxCase c, Schedule1.Lines schedule1) {
        BigDecimal yearsRate = schedule1.sources().inclusionRate();
        BigDecimal available = NetCapitalLosses.deductible(c, yearsRate);
        BigDecimal claim = c.losses().capitalLossClaim();
        BigDecimal atTheYearsRate =
                claim == null ? available : Amounts.times(claim, yearsRate).min(available);
        return atTheYearsRate.min(schedule1.sources().taxableCapitalGains());
    }

    /**
     * Line 130. A later year's loss carried back on its lines 901 to 903 is that year's claim under s. 111(1)(a) for
     * this one, so a claim left out is the most of the earlier losses the income takes, then the carried-back loss
     * whole once they are all deducted (s. 111(3)(b)(i)), past the income if it asks for more (s. 111(1)(a) has no
     * limit at the year's income); with any earlier loss left undeducted, none of it.
     */
    private static BigDecimal nonCapitalLosses(CorporateTaxCase c, BigDecimal left) {
        BigDecimal most = Schedule4.nonCapitalBeginning(c).add(Schedule4.nonCapitalTransferredDeductible(c));
        BigDecimal claim = c.losses().nonCapitalLossClaim();
        if (claim != null) {
            return claim.min(most);
        }
        BigDecimal carriedIn =
                Amounts.line(c.losses().nonCapitalLossesCarriedBack()).min(Schedule4.nonCapitalBeginning(c));
        BigDecimal earlier = most.subtract(carriedIn);
        BigDecimal claimed = earlier.min(Amounts.nil(left));
        return claimed.compareTo(earlier) < 0 ? claimed : claimed.add(carriedIn);
    }

    private static BigDecimal claimed(@Nullable BigDecimal claim, BigDecimal most, BigDecimal left) {
        return claim == null ? most.min(Amounts.nil(left)) : claim.min(most);
    }
}
