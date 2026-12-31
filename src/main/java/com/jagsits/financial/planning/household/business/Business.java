package com.jagsits.financial.planning.household.business;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.DeductibleFrom;
import com.jagsits.financial.common.Identifiable;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.BusinessId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.planning.business.BeforeStart;
import com.jagsits.financial.planning.business.BusinessIncome;
import com.jagsits.financial.planning.business.BusinessOwner;
import com.jagsits.financial.planning.business.RunningCost;
import com.jagsits.financial.planning.common.Elements;
import com.jagsits.financial.planning.common.PlanReference;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * A taxpayer's unincorporated business (sole proprietorship) carried on in the plan (Form T2125, ITA s. 9). Calendar
 * fiscal period (ITA s. 249.1(1)(b)); income accrues daily and deposits at month end into {@code toAccountId} with no
 * withholding, no spousal attribution (IT-511R para. 5), and no TOSI. Running costs and {@code Expense.businessPart}
 * stop at the business's end (or the owner's death).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@ValidBusiness
public class Business implements Identifiable<BusinessId>, BusinessOwner {

    @NotNull
    @NotBlank
    BusinessId id;

    /** T2125 Part 1 business name. */
    @FormLine(form = Form.T2125, line = "Part 1", name = "Business name")
    @Nullable
    String name;

    /** The taxpayer who carries on the business (dependants refused). */
    @NotNull
    @NotBlank
    @PlanReference(value = PlanReference.Kind.TAXPAYER, message = "must be a taxpayer id")
    PersonId ownerId;

    /** T2125 income type: BUSINESS (13499/13500), PROFESSIONAL (13699/13700), or COMMISSION (13899/13900). */
    @NotNull
    @Builder.Default
    PersonalTaxRequest.T2125.Type type = PersonalTaxRequest.T2125.Type.BUSINESS;

    /** Yearly income before the listed running costs and expenses, in startDate dollars. */
    @NotNull
    @Valid
    BusinessIncome businessIncome;

    /** Running costs, accrued by days at month end or paid on their frequency's dates from the owner's funding chain. */
    @Builder.Default
    List<@NotNull(groups = Elements.class) @Valid RunningCost> runningCosts = List.of();

    /** Start-year pre-start income and expenses; left out, accrued from January 1. */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    BeforeStart beforeStart;

    /** Owner's or co-owned account receiving monthly business income; left out, the household cash-flow account. */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @PlanReference(value = PlanReference.Kind.ACCOUNT, message = "must be an account id")
    @Nullable
    AccountId toAccountId;

    /** Business-use-of-home expenses carried forward from before the plan (T2125 Part 7 line 7L, ITA s. 18(12)(c)). */
    @FormLine(
            form = Form.T2125,
            line = "7L",
            name = "Amount carried forward from previous year",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money workSpaceInHomeCarriedForward = Money.ZERO;

    @Override
    public Optional<BeforeStart> findBeforeStart() {
        return Optional.ofNullable(beforeStart);
    }

    @Override
    public DeductibleFrom expensesDeductibleFrom(LocalDate date) {
        return DeductibleFrom.BUSINESS_INCOME;
    }

    public Optional<AccountId> findToAccountId() {
        return Optional.ofNullable(toAccountId);
    }

    @JsonIgnore
    public AccountId getToAccountId() {
        return findToAccountId()
                .orElseThrow(() -> new IllegalStateException("Business " + id + " has no resolved toAccountId"));
    }

    @JsonIgnore
    public String displayName() {
        return name != null && !name.isBlank() ? name : id.value();
    }
}
