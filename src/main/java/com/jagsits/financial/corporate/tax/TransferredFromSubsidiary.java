package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * What a subsidiary outside the request passes to the corporation on its winding-up under s. 88(1), each figure on
 * the corporation's line that takes it, from the subsidiary's last return ({@code windUp.transferredToParent} where
 * the calculator worked it): on the payout path (its property paid out before the winding-up) the CDA and losses
 * alone, the rest nil.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class TransferredFromSubsidiary {
    /** Its eligible RDTOH at its last year end, less its dividend refund for that year (s. 87(2)(aa)). */
    @FormLine(
            form = Form.T2,
            line = "525",
            name = "Net ERDTOH transferred on an amalgamation or the wind-up of a subsidiary",
            precision = Precision.DOLLARS)
    @Statute(act = Act.INCOME_TAX_ACT, section = "87(2)(aa)", name = "Refundable dividend tax on hand")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money eligibleRdtoh = Money.ZERO;

    @FormLine(
            form = Form.T2,
            line = "540",
            name = "Net NERDTOH transferred on an amalgamation or the wind-up of a subsidiary",
            precision = Precision.DOLLARS)
    @Statute(act = Act.INCOME_TAX_ACT, section = "87(2)(aa)", name = "Refundable dividend tax on hand")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money nonEligibleRdtoh = Money.ZERO;

    /** Its capital dividend account by its parts (s. 87(2)(z.1)): the gains part, signed. */
    @FormLine(
            form = Form.T2_SCHEDULE_89,
            line = "084",
            name = "Non-taxable portion of capital gains and non-deductible portion of capital losses per"
                    + " paragraph 89(1)(a)",
            precision = Precision.CENTS)
    @Statute(act = Act.INCOME_TAX_ACT, section = "87(2)(z.1)", name = "Capital dividend account")
    @NotNull
    @Builder.Default
    Money capitalGains = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_89,
            line = "086",
            name = "Capital dividends received per paragraph 89(1)(b)",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money capitalDividendsReceived = Money.ZERO;

    /** The life insurance part, signed. */
    @FormLine(
            form = Form.T2_SCHEDULE_89,
            line = "088",
            name = "Net proceeds of a life insurance policy per paragraph 89(1)(d)",
            precision = Precision.CENTS)
    @NotNull
    @Builder.Default
    Money lifeInsurance = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_89,
            line = "094",
            name = "Capital dividends payable per subsection 83(2)",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money capitalDividendsPayable = Money.ZERO;

    /** Its GRIP at its last year end less its eligible dividends paid that year past it (s. 89(6): A − B), signed. */
    @FormLine(form = Form.T2_SCHEDULE_53, line = "240", name = "Post-wind-up", precision = Precision.DOLLARS)
    @Statute(act = Act.INCOME_TAX_ACT, section = "89(6)", name = "GRIP addition — post-winding-up")
    @NotNull
    @Builder.Default
    Money gripAddition = Money.ZERO;

    /** Its non-capital losses, each by the last day of its taxation year it arose in (s. 88(1.1)(c), (d)). */
    @FormLine(
            form = Form.T2_SCHEDULE_4,
            line = "105",
            name = "Non-capital losses transferred on an amalgamation or on the wind-up of a subsidiary"
                    + " corporation")
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
    @Builder.Default
    List<WindUpPaidOut.TransferredToParent.@Valid @NotNull LossOfAYear> nonCapitalLosses = List.of();

    /**
     * Its net capital losses, each in full by the last day of its taxation year it arose in (s. 88(1.2)(b)), with the
     * rate its return netted it at where that isn't the one in force for the year.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
    @Builder.Default
    List<WindUpPaidOut.TransferredToParent.@Valid @NotNull NetCapitalLossOfAYear> capitalLosses = List.of();

    /**
     * Its taxable income for its taxation years that ended in the calendar year the corporation's year ends, where
     * the corporation received an asset of it on the winding-up (s. 88(1)(e.9)(i)(A)(II)); nil on the payout path.
     */
    @FormLine(form = Form.T2, line = "360", name = "Taxable income", precision = Precision.DOLLARS)
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)(e.9)", name = "Winding-up")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money taxableIncome = Money.ZERO;

    /** Its business limit for those years ((i)(B)(II)); nil on the payout path. */
    @FormLine(
            form = Form.T2,
            line = "428",
            name = "Reduced business limit after assignment",
            precision = Precision.DOLLARS)
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)(e.9)", name = "Winding-up")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money businessLimit = Money.ZERO;

    /**
     * Its first instalment base for its taxation year that included the distribution (Reg. 5301(1), its Part I
     * tax), added to the corporation's for this year and its next ((6)(a), (c)); nil where all or substantially
     * all of its property isn't distributed to the corporation.
     */
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(6)", name = "Instalment base on a winding-up")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money firstInstalmentBase = Money.ZERO;

    /**
     * The same under the Act of the corporation's province: nil for a subsidiary all of whose income was earned in
     * another (Reg. 402(1)).
     */
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(6)", name = "Instalment base on a winding-up")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money provincialFirstInstalmentBase = Money.ZERO;

    /** Its second instalment base for that year (Reg. 5301(2)), added to the corporation's ((6)(b)). */
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(6)(b)", name = "Second instalment base on a winding-up")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money secondInstalmentBase = Money.ZERO;

    /** The same under the Act of the corporation's province. */
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(6)(b)", name = "Second instalment base on a winding-up")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money provincialSecondInstalmentBase = Money.ZERO;

    /**
     * The subsidiary's province, when known (carried onto the parent's next opening so Reg. 5301(6)(c) only adds
     * provincial instalment bases of the parent's own province). Empty: assumed the parent's province.
     */
    @FormLine(form = Form.T2, line = "750", name = "Provincial or territorial jurisdiction")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Province province;

    public Optional<Province> findProvince() {
        return Optional.ofNullable(province);
    }

    /**
     * Whether the subsidiary distributed all or substantially all of its property to the parent on the winding-up
     * (s. 88(1)), vs. paying out before the winding-up (CDA and losses alone). Internal to the projector.
     */
    @JsonIgnore
    @Builder.Default
    boolean onTheWindingUp = true;

    /** Inputs for {@link #fromClosing(ClosingInputs)}. */
    @Builder(toBuilder = true)
    public record ClosingInputs(
            WindUpPaidOut.TransferredToParent passed,
            CorporateTax closingTax,
            List<CorporateTax> sameCalendarYearTaxes,
            Province subsidiaryProvince,
            Province parentProvince,
            boolean onTheWindingUp,
            boolean substantiallyAll) {
        public ClosingInputs {
            requireNonNull(passed);
            requireNonNull(closingTax);
            sameCalendarYearTaxes = List.copyOf(sameCalendarYearTaxes);
            requireNonNull(subsidiaryProvince);
            requireNonNull(parentProvince);
        }
    }

    /**
     * Assembles the cross-year-end winding-up figures passed from a subsidiary's closing return to its parent
     * (ITA ss. 88(1)(e.2), (1.1), (1.2), (e.9); Income Tax Regulations s. 5301(6)).
     *
     * <p>Under ITA s. 88(1)(e.9)(i)(A)(II)/(B)(II), {@code sameCalendarYearTaxes} holds every subsidiary taxation year
     * ending in the parent's calendar year so their taxable incomes and business limits are summed. Under Income Tax
     * Regulations s. 5301(6), instalment bases (including the closing year's second base, which carries any
     * sub-subsidiaries) pass only when {@code substantiallyAll} of the subsidiary's property was distributed to the
     * parent.
     */
    public static TransferredFromSubsidiary fromClosing(ClosingInputs inputs) {
        var passed = inputs.passed();
        var closingTax = inputs.closingTax();
        var sameCalendarYearTaxes = inputs.sameCalendarYearTaxes();
        var subsidiaryProvince = inputs.subsidiaryProvince();
        var parentProvince = inputs.parentProvince();
        boolean onTheWindingUp = inputs.onTheWindingUp();
        boolean substantiallyAll = inputs.substantiallyAll();
        boolean sameProvince = subsidiaryProvince.equals(parentProvince);
        Money taxableIncome = onTheWindingUp
                ? sameCalendarYearTaxes.stream()
                        .map(CorporateTax::taxableIncome)
                        .collect(Money.summing())
                : Money.ZERO;
        Money businessLimit = onTheWindingUp
                ? sameCalendarYearTaxes.stream()
                        .map(t -> t.smallBusinessDeduction().businessLimit().businessLimitAfterAssignment())
                        .collect(Money.summing())
                : Money.ZERO;
        return TransferredFromSubsidiary.builder()
                .eligibleRdtoh(passed.eligibleRdtoh())
                .nonEligibleRdtoh(passed.nonEligibleRdtoh())
                .capitalGains(passed.capitalGains())
                .capitalDividendsReceived(passed.capitalDividendsReceived())
                .lifeInsurance(passed.lifeInsurance())
                .capitalDividendsPayable(passed.capitalDividendsPayable())
                .gripAddition(passed.gripAddition())
                .nonCapitalLosses(passed.nonCapitalLosses())
                // Its net capital losses as its return passed them, in full by their loss years, each with the rate
                // it was netted at (s. 88(1.2)).
                .capitalLosses(passed.netCapitalLosses())
                .taxableIncome(taxableIncome)
                .businessLimit(businessLimit)
                .firstInstalmentBase(substantiallyAll ? closingTax.payments().federalBase() : Money.ZERO)
                .provincialFirstInstalmentBase(
                        substantiallyAll && sameProvince ? closingTax.payments().provincialBase() : Money.ZERO)
                .secondInstalmentBase(substantiallyAll ? closingTax.payments().secondFederalBase() : Money.ZERO)
                .provincialSecondInstalmentBase(
                        substantiallyAll && sameProvince ? closingTax.payments().secondProvincialBase() : Money.ZERO)
                .province(subsidiaryProvince)
                .onTheWindingUp(onTheWindingUp)
                .build();
    }
}
