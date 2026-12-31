package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PayerId;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.personal.tax.T1Income;
import com.jagsits.financial.personal.tax.T3Slip;
import com.jagsits.financial.personal.tax.T5Slip;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BinaryOperator;
import lombok.Builder;
import lombok.With;

/**
 * What a person's return reads from the year's books.
 *
 * @param t5Slips the T5 slips the lines' dividends came on, by payer, split income's included: what the return gives
 *     back by slip. A line's dividends come with their slip, a T5 or a T3, so what the lines hold the slips hold too
 * @param t3Slips the T3 slips a trust's dividends came on, by trust
 * @param splitIncome of their split income, what the year's tax isn't given apart (YearEndTax.addSplit): what a
 *     trust paid out of dividends but didn't designate, moved from the dividends to other income (YearIncome), a
 *     trial's trust payouts that are their split income, not booked (YearIncome.withTrustPayouts), and their part of
 *     the funding dividends on a class they hold while not free of TOSI
 * @param rrifWithdrawals after spousal attribution: pension income at 65+, other income before (the tax places them by
 *     the person's age), and eligible for the pension income credit
 * @param carryingCharges what they paid to earn investment income (T1 line 22100)
 * @param rrifPaidOnSpouseDeath a spouse's RRIF paid to them at the spouse's death (s. 146.3(6.1)): pension income
 *     at any age (s. 118(7) "qualified pension income" (b), a payment out of a RRIF received as a consequence of the
 *     death of a spouse), on line 11500
 * @param cppDisabilityBenefits of the lines' CPP benefits, the disability pension (T1 line 11410)
 * @param usSocialSecurityBenefits of the lines' line 11500, the U.S. social security benefits
 * @param shareholderLoanRepaid what they repaid a corporation of loans that were income in an earlier year (s.
 *     20(1)(j))
 * @param capitalLossesTransferred on a final return, the estate's capital losses elected the deceased's (s.
 *     164(6)(c)), in full: apart from the shares line, so no earlier year deducts them (s. 164(6)(f))
 */
@With
@Builder(toBuilder = true)
public record ReturnAmounts(
        T1Income lines,
        Map<PayerId, T5Slip> t5Slips,
        Map<PayerId, T3Slip> t3Slips,
        SplitDividends splitIncome,
        Money rrifWithdrawals,
        Money baseCppContributions,
        Money enhancedCppContributions,
        Money eiPremiums,
        Money rrspDeduction,
        Money fhsaDeduction,
        Money respAipAdditionalTax,
        Money carryingCharges,
        Money shareholderLoanRepaid,
        Money cppDisabilityBenefits,
        Money usSocialSecurityBenefits,
        Money rrifPaidOnSpouseDeath,
        Money giftedSecuritiesCapitalGains,
        Money capitalLossesTransferred,
        boolean withoutBusinesses) {

    public static final ReturnAmounts NONE = ReturnAmounts.builder().build();

    public ReturnAmounts {
        requireNonNull(lines);
        t5Slips = Maps.copyOf(t5Slips);
        t3Slips = Maps.copyOf(t3Slips);
        requireNonNull(splitIncome);
        requireNonNull(rrifWithdrawals);
        requireNonNull(baseCppContributions);
        requireNonNull(enhancedCppContributions);
        requireNonNull(eiPremiums);
        requireNonNull(rrspDeduction);
        requireNonNull(fhsaDeduction);
        requireNonNull(respAipAdditionalTax);
        requireNonNull(carryingCharges);
        requireNonNull(shareholderLoanRepaid);
        requireNonNull(cppDisabilityBenefits);
        requireNonNull(usSocialSecurityBenefits);
        requireNonNull(rrifPaidOnSpouseDeath);
        requireNonNull(giftedSecuritiesCapitalGains);
        requireNonNull(capitalLossesTransferred);
    }

    static ReturnAmountsBuilder builder() {
        return new ReturnAmountsBuilder()
                .lines(T1Income.NONE)
                .t5Slips(Map.of())
                .t3Slips(Map.of())
                .splitIncome(SplitDividends.NONE)
                .rrifWithdrawals(Money.ZERO)
                .baseCppContributions(Money.ZERO)
                .enhancedCppContributions(Money.ZERO)
                .eiPremiums(Money.ZERO)
                .rrspDeduction(Money.ZERO)
                .fhsaDeduction(Money.ZERO)
                .respAipAdditionalTax(Money.ZERO)
                .carryingCharges(Money.ZERO)
                .shareholderLoanRepaid(Money.ZERO)
                .cppDisabilityBenefits(Money.ZERO)
                .usSocialSecurityBenefits(Money.ZERO)
                .rrifPaidOnSpouseDeath(Money.ZERO)
                .giftedSecuritiesCapitalGains(Money.ZERO)
                .capitalLossesTransferred(Money.ZERO)
                .withoutBusinesses(false);
    }

    public ReturnAmounts plus(ReturnAmounts other) {
        return toBuilder()
                .lines(lines.plus(other.lines))
                .t5Slips(plus(t5Slips, other.t5Slips, T5Slip::plus))
                .t3Slips(plus(t3Slips, other.t3Slips, T3Slip::plus))
                .splitIncome(splitIncome.plus(other.splitIncome))
                .rrifWithdrawals(rrifWithdrawals.plus(other.rrifWithdrawals))
                .baseCppContributions(baseCppContributions.plus(other.baseCppContributions))
                .enhancedCppContributions(enhancedCppContributions.plus(other.enhancedCppContributions))
                .eiPremiums(eiPremiums.plus(other.eiPremiums))
                .rrspDeduction(rrspDeduction.plus(other.rrspDeduction))
                .fhsaDeduction(fhsaDeduction.plus(other.fhsaDeduction))
                .respAipAdditionalTax(respAipAdditionalTax.plus(other.respAipAdditionalTax))
                .carryingCharges(carryingCharges.plus(other.carryingCharges))
                .shareholderLoanRepaid(shareholderLoanRepaid.plus(other.shareholderLoanRepaid))
                .cppDisabilityBenefits(cppDisabilityBenefits.plus(other.cppDisabilityBenefits))
                .usSocialSecurityBenefits(usSocialSecurityBenefits.plus(other.usSocialSecurityBenefits))
                .rrifPaidOnSpouseDeath(rrifPaidOnSpouseDeath.plus(other.rrifPaidOnSpouseDeath))
                .giftedSecuritiesCapitalGains(giftedSecuritiesCapitalGains.plus(other.giftedSecuritiesCapitalGains))
                .capitalLossesTransferred(capitalLossesTransferred.plus(other.capitalLossesTransferred))
                .build();
    }

    /**
     * Without the U.S. social security benefits, off line 11500 too: pension income for the GIS's statement of
     * estimated income (OAS Regulations s. 14(f)), and what a province's may count as received.
     */
    ReturnAmounts withoutUsSocialSecurity() {
        return toBuilder()
                .lines(lines.toBuilder()
                        .pensionIncome(lines.pensionIncome().minus(usSocialSecurityBenefits))
                        .build())
                .usSocialSecurityBenefits(Money.ZERO)
                .build();
    }

    /**
     * What a retype of the corporations' capital dividends (DividendLedger.retype) adds to the return as it was
     * ({@code before}): its lines, its T5s' dividends and its split income as they moved, nothing else moving.
     */
    ReturnAmounts retypedFrom(ReturnAmounts before) {
        if (!toBuilder()
                .lines(before.lines)
                .t5Slips(before.t5Slips)
                .splitIncome(before.splitIncome)
                .build()
                .equals(before)) {
            throw new IllegalStateException("A retype moved more than the dividends: " + before + " to " + this);
        }
        var slips = new LinkedHashMap<PayerId, T5Slip>();
        t5Slips.forEach((payerId, slip) -> {
            var was = before.t5Slips.get(payerId);
            var moved = was == null
                    ? slip
                    : T5Slip.builder()
                            .payerId(payerId)
                            .interest(slip.getInterest().minus(was.getInterest()))
                            .foreignIncome(slip.getForeignIncome().minus(was.getForeignIncome()))
                            .foreignTaxPaid(slip.getForeignTaxPaid().minus(was.getForeignTaxPaid()))
                            .capitalGainsDividends(
                                    slip.getCapitalGainsDividends().minus(was.getCapitalGainsDividends()))
                            .eligibleDividends(slip.getEligibleDividends().minus(was.getEligibleDividends()))
                            .nonEligibleDividends(slip.getNonEligibleDividends().minus(was.getNonEligibleDividends()))
                            .build();
            if (!moved.equals(T5Slip.builder().payerId(payerId).build())) {
                slips.put(payerId, moved);
            }
        });
        if (!t5Slips.keySet().containsAll(before.t5Slips.keySet())) {
            throw new IllegalStateException("A retype took a T5 off: " + before.t5Slips + " to " + t5Slips);
        }
        return NONE.toBuilder()
                .lines(lines.minus(before.lines))
                .t5Slips(slips)
                .splitIncome(SplitDividends.of(
                        splitIncome.eligible().minus(before.splitIncome.eligible()),
                        splitIncome.nonEligible().minus(before.splitIncome.nonEligible()),
                        splitIncome.other().minus(before.splitIncome.other())))
                .build();
    }

    /** These lines' dividends and foreign income/tax as a corporation's or an account's T5. */
    ReturnAmounts onT5From(PayerId payerId) {
        if (noSlipAmounts()) {
            return this;
        }
        return withT5Slips(Map.of(
                payerId,
                T5Slip.builder()
                        .payerId(payerId)
                        .foreignIncome(lines.foreignNonBusinessIncome())
                        .foreignTaxPaid(lines.foreignNonBusinessTaxPaid())
                        .eligibleDividends(lines.eligibleDividends())
                        .nonEligibleDividends(lines.nonEligibleDividends())
                        .build()));
    }

    /** These lines' dividends and foreign income/tax as a trust's T3. */
    ReturnAmounts onT3From(PayerId trustId) {
        if (noSlipAmounts()) {
            return this;
        }
        return withT3Slips(Map.of(
                trustId,
                T3Slip.builder()
                        .payerId(trustId)
                        .foreignNonBusinessIncome(lines.foreignNonBusinessIncome())
                        .foreignNonBusinessIncomeTaxPaid(lines.foreignNonBusinessTaxPaid())
                        .eligibleDividends(lines.eligibleDividends())
                        .nonEligibleDividends(lines.nonEligibleDividends())
                        .build()));
    }

    private boolean noSlipAmounts() {
        return lines.eligibleDividends().isZero()
                && lines.nonEligibleDividends().isZero()
                && lines.foreignNonBusinessIncome().isZero()
                && lines.foreignNonBusinessTaxPaid().isZero();
    }

    private static <S> Map<PayerId, S> plus(Map<PayerId, S> slips, Map<PayerId, S> other, BinaryOperator<S> plus) {
        if (other.isEmpty()) {
            return slips;
        }
        if (slips.isEmpty()) {
            return other;
        }
        var sum = new LinkedHashMap<>(slips);
        other.forEach((payerId, slip) -> sum.merge(payerId, slip, plus));
        return sum;
    }
}
