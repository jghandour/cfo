package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.*;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.TrustId;
import java.time.LocalDate;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Of the payer's safe income on hand at the year's start, the part attributable to the shares a row of the holder's
 * dividends from it is received on (s. 55(2.1)(c), (5)(f)(i)(B)), what s. 55(2) reads on that row.
 *
 * @param corporationId       the holder
 * @param designatedByTrustId the trust that designated the row's dividends to it (s. 104(19)), on the trust's
 *                            shares
 * @param receivedOn          the row's day, where its dividends were received on one
 */
@Builder(toBuilder = true)
public record SafeIncomeOfAHolder(
        CorporationId corporationId,
        @Nullable TrustId designatedByTrustId,
        @Nullable LocalDate receivedOn,

        @Statute(act = Act.INCOME_TAX_ACT, section = "55(2.1)(c)", name = "Safe income")
        Money safeIncome)
        implements Deflatable<SafeIncomeOfAHolder> {

    public SafeIncomeOfAHolder {
        requireNonNull(corporationId);
        requireNonNull(safeIncome);
    }

    @Override
    public SafeIncomeOfAHolder deflate(Factor inflationFactor) {
        return toBuilder().safeIncome(safeIncome.deflate(inflationFactor)).build();
    }
}
