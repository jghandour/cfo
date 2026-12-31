package com.jagsits.financial.accounting.reconcile;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * Figures from a filed or draft T2 return to cross-check against the calculator. Any omitted line is skipped.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class FiledReturn {

    @FormLine(
            form = Form.T2,
            line = "300",
            name = "Net income or (loss) for income tax purposes",
            precision = Precision.DOLLARS)
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money netIncome;

    @FormLine(form = Form.T2, line = "360", name = "Taxable income", precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money taxableIncome;

    @FormLine(form = Form.T2, line = "430", name = "Small business deduction", precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money smallBusinessDeduction;

    @FormLine(form = Form.T2, line = "700", name = "Part I tax payable", precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money federalPartITax;

    @FormLine(form = Form.T2, line = "712", name = "Part IV tax payable", precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money partIVTax;

    @FormLine(
            form = Form.T2,
            line = "760",
            name = "Net provincial or territorial tax payable",
            precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money provincialTax;

    @FormLine(form = Form.T2, line = "770", name = "Total tax payable", precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money totalTax;

    @FormLine(form = Form.T2, line = "784", name = "Dividend refund", precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money dividendRefund;

    @FormLine(form = Form.T2, line = "840", name = "Tax instalments paid", precision = Precision.CENTS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money instalmentsPaid;

    @FormLine(form = Form.T2, line = "Balance", name = "Balance (amount A minus amount B)", precision = Precision.CENTS)
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money balance;

    @FormLine(
            form = Form.T2,
            line = "530",
            name = "Eligible refundable dividend tax on hand at the end of the year",
            precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money endingErdtoh;

    @FormLine(
            form = Form.T2,
            line = "545",
            name = "Non-eligible refundable dividend tax on hand at the end of the year",
            precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money endingNerdtoh;

    @FormLine(
            form = Form.T2_SCHEDULE_53,
            line = "590",
            name = "GRIP at the end of the tax year",
            precision = Precision.DOLLARS)
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money endingGrip;

    @FormLine(form = Form.T2_SCHEDULE_89, line = "430", name = "CDA balance", precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money endingCda;

    @FormLine(
            form = Form.T2_SCHEDULE_4,
            line = "180",
            name = "Closing balance of non-capital losses to be carried forward to future tax years",
            precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money endingNonCapitalLosses;

    @FormLine(
            form = Form.T2_SCHEDULE_4,
            line = "280",
            name = "Closing balance of capital losses to be carried forward to future tax years",
            precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money endingCapitalLosses;

    public Optional<Money> findNetIncome() {
        return Optional.ofNullable(netIncome);
    }

    public Optional<Money> findTaxableIncome() {
        return Optional.ofNullable(taxableIncome);
    }

    public Optional<Money> findSmallBusinessDeduction() {
        return Optional.ofNullable(smallBusinessDeduction);
    }

    public Optional<Money> findFederalPartITax() {
        return Optional.ofNullable(federalPartITax);
    }

    public Optional<Money> findPartIVTax() {
        return Optional.ofNullable(partIVTax);
    }

    public Optional<Money> findProvincialTax() {
        return Optional.ofNullable(provincialTax);
    }

    public Optional<Money> findTotalTax() {
        return Optional.ofNullable(totalTax);
    }

    public Optional<Money> findDividendRefund() {
        return Optional.ofNullable(dividendRefund);
    }

    public Optional<Money> findInstalmentsPaid() {
        return Optional.ofNullable(instalmentsPaid);
    }

    public Optional<Money> findBalance() {
        return Optional.ofNullable(balance);
    }

    public Optional<Money> findEndingErdtoh() {
        return Optional.ofNullable(endingErdtoh);
    }

    public Optional<Money> findEndingNerdtoh() {
        return Optional.ofNullable(endingNerdtoh);
    }

    public Optional<Money> findEndingGrip() {
        return Optional.ofNullable(endingGrip);
    }

    public Optional<Money> findEndingCda() {
        return Optional.ofNullable(endingCda);
    }

    public Optional<Money> findEndingNonCapitalLosses() {
        return Optional.ofNullable(endingNonCapitalLosses);
    }

    public Optional<Money> findEndingCapitalLosses() {
        return Optional.ofNullable(endingCapitalLosses);
    }
}
