package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.*;
import lombok.*;
import lombok.extern.jackson.Jacksonized;

/** One day's events in the capital dividend account (a row of Schedule 89's Part 2B). */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class CdaDay {
    @FormLine(form = Form.T2_SCHEDULE_89, line = "100", name = "Tax year-end or relevant date")
    @NotNull
    java.time.LocalDate date;

    /** Its net capital gains realized that day (a net loss negative). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
    @NotNull
    @Builder.Default
    Money capitalGains = Money.ZERO;

    /**
     * Capital gains realized that day on gifts of qualifying securities (ITA s. 38(a.1)): taxable capital gain
     * nil, added to the capital dividend account in full (s. 89(1) "capital dividend account" (a)).
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "38(a.1)",
            name = "Taxable capital gain on gift of qualifying securities")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money giftedSecuritiesCapitalGains = Money.ZERO;

    // At the cent: the dividends received; Schedule 89 writes them in dollars.
    @FormLine(
            form = Form.T2_SCHEDULE_89,
            line = "120",
            name = "Capital dividends received",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money capitalDividendsReceived = Money.ZERO;

    /** The capital dividends that became payable that day, each elected on (s. 83(2)). */
    // At the cent: the dividends paid (s. 83(2) elects on their full amount); Schedule 89 writes them in dollars.
    @FormLine(
            form = Form.T2_SCHEDULE_89,
            line = "160",
            name = "Capital dividends payable per subsection 83(2)",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money capitalDividendsPaid = Money.ZERO;

    /**
     * It elects to treat what of that day's capital dividends was past the account as a separate taxable dividend,
     * not eligible, so no Part III tax is on it (s. 184(3)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "184(3)", name = "Election to treat excess as separate dividend")
    boolean separateDividend;
}
