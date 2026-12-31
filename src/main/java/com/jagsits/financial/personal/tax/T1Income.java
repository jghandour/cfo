package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.T1;
import static com.jagsits.financial.common.form.Form.T1A;
import static com.jagsits.financial.common.form.Form.T1_FEDERAL_WORKSHEET;
import static com.jagsits.financial.common.form.Form.T1_SCHEDULE_3;
import static com.jagsits.financial.common.form.Form.T3_SCHEDULE_1;
import static com.jagsits.financial.common.form.Form.T5;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import java.util.Optional;
import java.util.function.BinaryOperator;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A person's total income (T1 Step 2) line by line, with dividends at their actual amounts and capital gains before
 * inclusion: the engine grosses the dividends up (lines 12000 and 12010) and takes the taxable part of the gains (line
 * 12700).
 *
 * @param pensionIncome               registered pension plan payments, and RRIF and LIF payments at 65+
 * @param otherIncome                 RRIF and LIF payments under 65, a RRIF's or LIF's value at its annuitant's death,
 *     taxable benefits, a CPP death benefit
 * @param netFederalSupplements       the GIS and the Allowance: in total and net income, deducted again from taxable
 *     income (line 25000, s. 110(1)(f))
 * @param capitalLossesTransferred    on the final return, the graduated rate estate's capital losses the legal
 *     representative elects to be the deceased's, in full: "deemed ... to be capital losses of the deceased taxpayer
 *     from the disposition of the properties by the taxpayer in the taxpayer's last taxation year" (s. 164(6)(c)), so in
 *     Schedule 3's total (line 19700) and every line after it; Schedule 3 has no line of its own for them (the election
 *     is made by letter, T4013): the estate's T3 Schedule 1 line 1646 is their figure; null when none
 */
@Builder(toBuilder = true)
public record T1Income(
        @FormLine(form = T1, line = "10100", name = "Employment income", precision = Precision.CENTS)
        Money employmentIncome,

        @FormLine(form = T1, line = "11300", name = "Old age security pension", precision = Precision.CENTS)
        @FormLine(
                form = T1_FEDERAL_WORKSHEET,
                line = "23500 line 1",
                name = "Old age security (OAS) pension from line 11300 of your return",
                precision = Precision.CENTS)
        Money oasPension,

        @FormLine(form = T1, line = "11400", name = "CPP or QPP benefits", precision = Precision.CENTS)
        Money cppBenefits,

        @FormLine(form = T1, line = "11500", name = "Other pensions and superannuation", precision = Precision.CENTS)
        @FormLine(
                form = T1_FEDERAL_WORKSHEET,
                line = "31400 line 1",
                name = "Amount from line 11500 of your return",
                precision = Precision.CENTS)
        Money pensionIncome,

        @FormLine(form = T1, line = "11600", name = "Elected split-pension amount", precision = Precision.CENTS)
        Money electedSplitPensionAmount,

        @FormLine(form = T1, line = "12100", name = "Interest and other investment income", precision = Precision.CENTS)
        @FormLine(
                form = T1_FEDERAL_WORKSHEET,
                line = "12100 line 11",
                name = "Line 9 minus line 10",
                precision = Precision.CENTS)
        Money interestAndInvestmentIncome,

        @FormLine(form = T1, line = "12600", name = "Net rental income", precision = Precision.CENTS)
        @FormLine(
                form = T1A,
                line = "Part 2 Rental income or loss",
                name = "Rental income or loss",
                precision = Precision.CENTS)
        Money rentalIncome,

        @FormLine(form = T1, line = "12900", name = "RRSP income", precision = Precision.CENTS)
        Money rrspIncome,

        @FormLine(
                form = T1,
                line = "12905",
                name = "Taxable first home savings account (FHSA) income",
                precision = Precision.CENTS)
        @Nullable
        Money fhsaIncome,

        @FormLine(form = T1, line = "12906", name = "Taxable FHSA income – other", precision = Precision.CENTS)
        @Nullable
        Money fhsaOtherIncome,

        @FormLine(form = T1, line = "13000", name = "Other income", precision = Precision.CENTS)
        Money otherIncome,

        @FormLine(form = T1, line = "13499", name = "Business income, gross", precision = Precision.CENTS)
        Money grossBusinessIncome,

        @FormLine(form = T1, line = "13500", name = "Business income", precision = Precision.CENTS)
        @FormLine(
                form = T1A,
                line = "Part 2 Business income or loss",
                name = "Business income or loss",
                precision = Precision.CENTS)
        Money businessIncome,

        @FormLine(form = T1, line = "13699", name = "Professional income, gross", precision = Precision.CENTS)
        Money grossProfessionalIncome,

        @FormLine(form = T1, line = "13700", name = "Professional income", precision = Precision.CENTS)
        @FormLine(
                form = T1A,
                line = "Part 2 Professional income or loss",
                name = "Professional income or loss",
                precision = Precision.CENTS)
        Money professionalIncome,

        @FormLine(form = T1, line = "13899", name = "Commission income, gross", precision = Precision.CENTS)
        Money grossCommissionIncome,

        @FormLine(form = T1, line = "13900", name = "Commission income", precision = Precision.CENTS)
        @FormLine(
                form = T1A,
                line = "Part 2 Commission income or loss",
                name = "Commission income or loss",
                precision = Precision.CENTS)
        Money commissionIncome,

        @FormLine(form = T1, line = "14600", name = "Net federal supplements paid", precision = Precision.CENTS)
        @FormLine(
                form = T1_FEDERAL_WORKSHEET,
                line = "23500 line 2",
                name = "Net federal supplements paid from line 14600 of your return",
                precision = Precision.CENTS)
        Money netFederalSupplements,

        @Statute(act = Act.INCOME_TAX_ACT, section = "82(1)(a.1)", name = "Eligible dividends received")
        Money eligibleDividends,

        @Statute(act = Act.INCOME_TAX_ACT, section = "82(1)(a)", name = "Dividends received")
        Money nonEligibleDividends,

        @FormLine(form = T1_SCHEDULE_3, line = "13200", name = "Total gain or loss", precision = Precision.CENTS)
        Money sharesGainOrLoss,

        @FormLine(
                form = T1_SCHEDULE_3,
                line = "13800",
                name = "Total gain or loss on real estate",
                precision = Precision.CENTS)
        Money realEstateGainOrLoss,

        @FormLine(
                form = T1_SCHEDULE_3,
                line = "15300",
                name = "Total gain or loss on bonds",
                precision = Precision.CENTS)
        Money bondsGainOrLoss,

        @FormLine(
                form = T1_SCHEDULE_3,
                line = "15800",
                name = "Total gain on personal-use property",
                precision = Precision.CENTS)
        Money personalUseGain,

        @FormLine(
                form = T1_SCHEDULE_3,
                line = "17400",
                name = "Capital gains or losses from T5, T5013 and T4PS slips",
                precision = Precision.CENTS)
        Money slipCapitalGains,

        @FormLine(
                form = T1_SCHEDULE_3,
                line = "17600",
                name = "Capital gains or losses from T3 slips",
                precision = Precision.CENTS)
        Money trustCapitalGains,

        @FormLine(
                form = T3_SCHEDULE_1,
                line = "1646",
                name = "Total capital losses transferred under subsection 164(6)",
                precision = Precision.CENTS)
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "164(6)(c)",
                name = "Part of graduated rate estate's loss carried back")
        @Nullable
        Money capitalLossesTransferred,

        @FormLine(form = T5, line = "15", name = "Foreign income", precision = Precision.CENTS)
        @FormLine(
                form = T1_FEDERAL_WORKSHEET,
                line = "12100 line 6",
                name = "Income from foreign sources, including foreign dividends, in Canadian dollars",
                precision = Precision.CENTS)
        Money foreignNonBusinessIncome,

        @FormLine(form = T5, line = "16", name = "Foreign tax paid", precision = Precision.CENTS)
        Money foreignNonBusinessTaxPaid) {

    public static final T1Income NONE = T1Income.builder().build();

    public T1Income {
        requireNonNull(employmentIncome);
        requireNonNull(oasPension);
        requireNonNull(cppBenefits);
        requireNonNull(pensionIncome);
        requireNonNull(electedSplitPensionAmount);
        requireNonNull(interestAndInvestmentIncome);
        requireNonNull(rentalIncome);
        requireNonNull(rrspIncome);
        fhsaIncome = fhsaIncome != null && !fhsaIncome.isZero() ? fhsaIncome : null;
        fhsaOtherIncome = fhsaOtherIncome != null && !fhsaOtherIncome.isZero() ? fhsaOtherIncome : null;
        requireNonNull(otherIncome);
        requireNonNull(grossBusinessIncome);
        requireNonNull(businessIncome);
        requireNonNull(grossProfessionalIncome);
        requireNonNull(professionalIncome);
        requireNonNull(grossCommissionIncome);
        requireNonNull(commissionIncome);
        requireNonNull(netFederalSupplements);
        requireNonNull(eligibleDividends);
        requireNonNull(nonEligibleDividends);
        requireNonNull(sharesGainOrLoss);
        requireNonNull(realEstateGainOrLoss);
        requireNonNull(bondsGainOrLoss);
        requireNonNull(personalUseGain);
        requireNonNull(slipCapitalGains);
        requireNonNull(trustCapitalGains);
        capitalLossesTransferred = capitalLossesTransferred != null && !capitalLossesTransferred.isZero()
                ? capitalLossesTransferred
                : null;
        requireNonNull(foreignNonBusinessIncome);
        requireNonNull(foreignNonBusinessTaxPaid);
    }

    public static T1IncomeBuilder builder() {
        return new T1IncomeBuilder()
                .employmentIncome(Money.ZERO)
                .oasPension(Money.ZERO)
                .cppBenefits(Money.ZERO)
                .pensionIncome(Money.ZERO)
                .electedSplitPensionAmount(Money.ZERO)
                .interestAndInvestmentIncome(Money.ZERO)
                .rentalIncome(Money.ZERO)
                .rrspIncome(Money.ZERO)
                .fhsaIncome(null)
                .fhsaOtherIncome(null)
                .otherIncome(Money.ZERO)
                .grossBusinessIncome(Money.ZERO)
                .businessIncome(Money.ZERO)
                .grossProfessionalIncome(Money.ZERO)
                .professionalIncome(Money.ZERO)
                .grossCommissionIncome(Money.ZERO)
                .commissionIncome(Money.ZERO)
                .netFederalSupplements(Money.ZERO)
                .eligibleDividends(Money.ZERO)
                .nonEligibleDividends(Money.ZERO)
                .sharesGainOrLoss(Money.ZERO)
                .realEstateGainOrLoss(Money.ZERO)
                .bondsGainOrLoss(Money.ZERO)
                .personalUseGain(Money.ZERO)
                .slipCapitalGains(Money.ZERO)
                .trustCapitalGains(Money.ZERO)
                .foreignNonBusinessIncome(Money.ZERO)
                .foreignNonBusinessTaxPaid(Money.ZERO);
    }

    public Money atFaceValue() {
        return employmentIncome
                .plus(oasPension)
                .plus(cppBenefits)
                .plus(pensionIncome)
                .plus(electedSplitPensionAmount)
                .plus(interestAndInvestmentIncome)
                .plus(rentalIncome)
                .plus(rrspIncome)
                .plus(fhsaIncome != null ? fhsaIncome : Money.ZERO)
                .plus(fhsaOtherIncome != null ? fhsaOtherIncome : Money.ZERO)
                .plus(otherIncome)
                .plus(netSelfEmploymentIncome())
                .plus(netFederalSupplements);
    }

    /** Line 27: lines 13500, 13700 and 13900 (no farming or fishing income). */
    @JsonProperty
    @FormLine(form = T1, line = "27", name = "Net self-employment income", precision = Precision.CENTS)
    public Money netSelfEmploymentIncome() {
        return businessIncome.plus(professionalIncome).plus(commissionIncome);
    }

    /** Schedule 3's line 19700: its lines' total, the capital losses the estate transfers in it. */
    @FormLine(
            form = T1_SCHEDULE_3,
            line = "19700",
            name = "Total capital gains (or losses)",
            precision = Precision.CENTS)
    public Money totalCapitalGains() {
        return sharesGainOrLoss
                .plus(realEstateGainOrLoss)
                .plus(bondsGainOrLoss)
                .plus(personalUseGain)
                .plus(slipCapitalGains)
                .plus(trustCapitalGains)
                .minus(findCapitalLossesTransferred().orElse(Money.ZERO));
    }

    public Optional<Money> findCapitalLossesTransferred() {
        return Optional.ofNullable(capitalLossesTransferred);
    }

    public T1Income deflate(Factor inflationFactor) {
        return combine(this, (line, _) -> line.deflate(inflationFactor));
    }

    public T1Income plus(T1Income other) {
        return combine(other, Money::plus);
    }

    /** Each line less the other's: what a rework adds to a return (negative: takes off). */
    public T1Income minus(T1Income other) {
        return combine(other, Money::minus);
    }

    private T1Income combine(T1Income other, BinaryOperator<Money> f) {
        return T1Income.builder()
                .employmentIncome(f.apply(employmentIncome, other.employmentIncome))
                .oasPension(f.apply(oasPension, other.oasPension))
                .cppBenefits(f.apply(cppBenefits, other.cppBenefits))
                .pensionIncome(f.apply(pensionIncome, other.pensionIncome))
                .electedSplitPensionAmount(f.apply(electedSplitPensionAmount, other.electedSplitPensionAmount))
                .interestAndInvestmentIncome(f.apply(interestAndInvestmentIncome, other.interestAndInvestmentIncome))
                .rentalIncome(f.apply(rentalIncome, other.rentalIncome))
                .rrspIncome(f.apply(rrspIncome, other.rrspIncome))
                .fhsaIncome(f.apply(
                        fhsaIncome != null ? fhsaIncome : Money.ZERO,
                        other.fhsaIncome != null ? other.fhsaIncome : Money.ZERO))
                .fhsaOtherIncome(f.apply(
                        fhsaOtherIncome != null ? fhsaOtherIncome : Money.ZERO,
                        other.fhsaOtherIncome != null ? other.fhsaOtherIncome : Money.ZERO))
                .otherIncome(f.apply(otherIncome, other.otherIncome))
                .grossBusinessIncome(f.apply(grossBusinessIncome, other.grossBusinessIncome))
                .businessIncome(f.apply(businessIncome, other.businessIncome))
                .grossProfessionalIncome(f.apply(grossProfessionalIncome, other.grossProfessionalIncome))
                .professionalIncome(f.apply(professionalIncome, other.professionalIncome))
                .grossCommissionIncome(f.apply(grossCommissionIncome, other.grossCommissionIncome))
                .commissionIncome(f.apply(commissionIncome, other.commissionIncome))
                .netFederalSupplements(f.apply(netFederalSupplements, other.netFederalSupplements))
                .eligibleDividends(f.apply(eligibleDividends, other.eligibleDividends))
                .nonEligibleDividends(f.apply(nonEligibleDividends, other.nonEligibleDividends))
                .sharesGainOrLoss(f.apply(sharesGainOrLoss, other.sharesGainOrLoss))
                .realEstateGainOrLoss(f.apply(realEstateGainOrLoss, other.realEstateGainOrLoss))
                .bondsGainOrLoss(f.apply(bondsGainOrLoss, other.bondsGainOrLoss))
                .personalUseGain(f.apply(personalUseGain, other.personalUseGain))
                .slipCapitalGains(f.apply(slipCapitalGains, other.slipCapitalGains))
                .trustCapitalGains(f.apply(trustCapitalGains, other.trustCapitalGains))
                .capitalLossesTransferred(f.apply(
                        findCapitalLossesTransferred().orElse(Money.ZERO),
                        other.findCapitalLossesTransferred().orElse(Money.ZERO)))
                .foreignNonBusinessIncome(f.apply(foreignNonBusinessIncome, other.foreignNonBusinessIncome))
                .foreignNonBusinessTaxPaid(f.apply(foreignNonBusinessTaxPaid, other.foreignNonBusinessTaxPaid))
                .build();
    }
}
