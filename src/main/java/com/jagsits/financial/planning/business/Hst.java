package com.jagsits.financial.planning.business;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.hst.HstComparison;
import com.jagsits.financial.hst.HstRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** The HST a business charges, whoever carries it on: its sales their own figure, not its business income. */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@HstChangesInYearOrder
public class Hst {
    /**
     * REGULAR: collected less input tax credits goes to CRA (no effect on income). QUICK: it keeps part (income).
     */
    @NotNull
    @Builder.Default
    Method method = Method.REGULAR;

    @Builder.Default
    List<@Valid MethodChange> changes = List.of();
    /**
     * Yearly sales before HST, in startDate dollars (indexed like the business income), its own figure: the business
     * income is before the running costs and expenses the plan lists, the sales before none.
     */
    @NotNull
    @PositiveOrZero
    @Given
    Money revenue;
    /**
     * Yearly running costs HST is charged on, before HST, in startDate dollars (indexed like the business income):
     * rent, supplies, software, not salaries, insurance or interest. The quick method claims no input tax credits on
     * them, so their HST is a cost.
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Given
    Money taxableExpenses = Money.ZERO;

    @NotNull
    @Builder.Default
    HstRequest.BusinessType businessType = HstRequest.BusinessType.SERVICES;
    /**
     * An election in effect or the one it had last year (ETA s. 245(2), 246 to 248): kept while its threshold amount
     * allows it. An annual filer's quick method ends with a year over the limit (Streamlined Accounting (GST/HST)
     * Regulations s. 16(2)(b)), another's after the next year's first quarter (s. 16(2)(c)). Empty: the one its
     * threshold amount sets.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Statute(act = Act.EXCISE_TAX_ACT, section = "245(2)", name = "Reporting period of registrant")
    HstComparison.@Nullable Period reportingPeriod;

    public Optional<HstComparison.Period> findReportingPeriod() {
        return Optional.ofNullable(reportingPeriod);
    }

    /**
     * The method of its fiscal year ending in {@code year} (ITA s. 249(1.1), as the plan's rows are; a corporation's
     * fiscal year is its taxation year, ETA s. 123(1) "fiscal year" (c), a person's business's the calendar year).
     */
    public Method methodIn(Year year) {
        Method in = method;
        for (var change : changes) {
            if (!change.fromYear().isAfter(year)) {
                in = change.method();
            }
        }
        return in;
    }

    public enum Method {
        REGULAR,
        QUICK
    }

    /**
     * A change of method, from the first day of the fiscal year ending in {@code fromYear} (for a corporation whose
     * taxation year ends June 30, the one from July 1 of the year before): an election takes effect "on the first day of
     * the reporting period" (Streamlined Accounting (GST/HST) Regulations s. 16(1)), an annual filer's being its fiscal
     * year (ETA s. 245(2)(a)).
     *
     * @param fromYear the calendar year its first fiscal year using the method ends in
     */
    @Builder(toBuilder = true)
    public record MethodChange(
            @NotNull Year fromYear, @NotNull Method method) {}
}
