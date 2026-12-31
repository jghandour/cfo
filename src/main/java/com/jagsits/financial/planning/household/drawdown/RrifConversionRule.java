package com.jagsits.financial.planning.household.drawdown;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.planning.event.PlanDate;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * From its first RRIF year minimums apply and withdrawals at 65+ are pension income (pension credit, pension
 * splitting). Converted on December 31 of the year before.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class RrifConversionRule implements ConversionRule {

    @NotNull
    @NotBlank
    AccountId accountId;

    /**
     * Any adult age of the owner (CRA sets no minimum), at most 71 (converted by the end of the year they turn 71).
     */
    @Valid
    @Nullable
    PlanDate converts;

    /**
     * Base RRIF minimums on the younger spouse's age (an election made when the RRIF is set up), so less must come out
     * each year. Ignored without a spouse, or when the owner is the younger.
     */
    boolean useYoungerSpouseAge;

    /**
     * A qualifying retirement income fund (Income Tax Regulations s. 7308(2)): its carrier has accepted no property
     * after 1992 but from another qualifying fund, so one entered into before 1993 and taking nothing since, or one
     * entered into later wholly from such funds. Its prescribed factors are s. 7308(3)'s. Only for a RRIF the plan has
     * set up by its start: one the plan converts takes its property from an RRSP.
     */
    boolean qualifyingFund;

    @Override
    public String fundName() {
        return "RRIF";
    }
}
