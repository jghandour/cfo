package com.jagsits.financial.planning.debt;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.DeductibleFrom;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * A corporate debt: a line of credit, portfolio line of credit (PLOC), HELOC, or loan. Its closing balance comes off
 * corporate net assets each year; when interestDeductible is true, interest paid each year is deducted from business
 * or investment income (ITA s. 20(1)(c)(i)). What it shares with a household's debt is {@link DebtTerms}.
 */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
public final class CorporateDebt extends DebtTerms {

    /**
     * Income the deductible interest comes off (BUSINESS_INCOME or INVESTMENT_INCOME). Empty: business income while
     * the corporation's business runs, else investment income.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    DeductibleFrom deductibleFrom;

    /**
     * When set on a revolving corporate facility, draws automatically to fund corporate shortfalls (cash always goes
     * first). Empty: static facility, never drawn automatically.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    DrawOrder drawOrder;

    public Optional<DeductibleFrom> findDeductibleFrom() {
        return Optional.ofNullable(deductibleFrom);
    }

    public Optional<DrawOrder> findDrawOrder() {
        return Optional.ofNullable(drawOrder);
    }

    public enum DrawOrder {
        BEFORE_INVESTMENTS,
        AFTER_INVESTMENTS
    }
}
