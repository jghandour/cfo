package com.jagsits.financial.planning.debt;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.PlanReference;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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
 * A household debt outside a mortgage: a line of credit, a home equity line of credit (HELOC), or a personal loan.
 * Its closing balance comes off household net worth each year; when secured by a property, its balance at death also
 * reduces that property's probate value as an encumbrance; when interestDeductible is true, interest paid each year is
 * deducted as carrying charges on T1 line 22100, split equally between co-owners when co-owned (ITA s. 20(1)(c)(i)).
 * What it shares with a corporation's debt is {@link DebtTerms}.
 */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
public final class Debt extends DebtTerms {

    @NotNull
    @NotBlank
    @PlanReference(value = PlanReference.Kind.TAXPAYER, message = "must be a person id")
    PersonId ownerId;

    @JsonProperty
    @Getter(AccessLevel.NONE)
    @PlanReference(value = PlanReference.Kind.TAXPAYER, message = "must be a person id")
    @Nullable
    PersonId coOwnerId;

    /** Empty: paid from the household's cash-flow account. */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @PlanReference(value = PlanReference.Kind.ACCOUNT, message = "must be an account id")
    @Nullable
    AccountId fromAccountId;

    public Optional<PersonId> findCoOwnerId() {
        return Optional.ofNullable(coOwnerId);
    }

    public Optional<AccountId> findFromAccountId() {
        return Optional.ofNullable(fromAccountId);
    }

    public enum Type {
        LINE_OF_CREDIT,
        PORTFOLIO_LINE_OF_CREDIT,
        HELOC,
        LOAN,
        MORTGAGE;

        public boolean isRevolving() {
            return switch (this) {
                case LINE_OF_CREDIT, PORTFOLIO_LINE_OF_CREDIT, HELOC -> true;
                case LOAN, MORTGAGE -> false;
            };
        }
    }
}
