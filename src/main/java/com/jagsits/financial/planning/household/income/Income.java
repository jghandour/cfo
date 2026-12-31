package com.jagsits.financial.planning.household.income;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.payroll.PayPeriodRequest;
import com.jagsits.financial.planning.common.AllowedAmountTypes;
import com.jagsits.financial.planning.common.Growth;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.common.PlanReference;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.event.Scheduled;
import com.jagsits.financial.planning.event.ValidPaymentDates;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import org.jspecify.annotations.Nullable;

/**
 * Each payment (a salary after CPP and EI) is deposited into an account on its date; income tax is settled at year end
 * with the rest of the person's income.
 */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode
@ToString
@SuperBuilder(toBuilder = true)
@ValidPaymentDates
@FixedUnlessSalary
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = SalaryIncome.class, name = "SALARY"),
    @JsonSubTypes.Type(value = DividendIncome.class, name = "DIVIDEND"),
    @JsonSubTypes.Type(value = OtherIncome.class, name = "OTHER"),
    @JsonSubTypes.Type(value = UsSocialSecurityIncome.class, name = "US_SOCIAL_SECURITY")
})
public abstract class Income implements Named<IncomeId>, Scheduled {

    @NotNull
    @NotBlank
    IncomeId id;

    @Nullable
    String name;

    @Nullable
    String notes;

    @NotNull
    @NotBlank
    PersonId personId;

    @Nullable
    String payer;

    /**
     * Gross, per payment: FIXED in startDate dollars grown by its growth (empty: the type's default, none but for a
     * U.S. social security benefit; IncomeNormalizer), or a salary's limit for the year (the YMPE, the YAMPE, the most RRSP room), spread over the
     * payments as it rises with the plan's wages.
     */
    @NotNull
    @Valid
    @AllowedAmountTypes({
        PlanAmount.Fixed.class,
        PlanAmount.Ympe.class,
        PlanAmount.Yampe.class,
        PlanAmount.MostRrspRoom.class
    })
    @Getter(AccessLevel.NONE)
    @JsonProperty
    PlanAmount amount;

    @NotNull
    @Builder.Default
    @DatedFrequency
    Frequency frequency = Frequency.YEARLY;

    /**
     * First payment. Empty: January 1 of the start year (IncomeNormalizer); payments before the start date only count
     * toward RRSP room.
     */
    @Valid
    @Getter(AccessLevel.NONE)
    @Nullable
    PlanDate starts;

    /**
     * Last possible payment. Empty: each type's own (defaultEnds); a SINGLE payment's stays empty.
     */
    @Valid
    @Getter(AccessLevel.NONE)
    @Nullable
    PlanDate ends;

    /**
     * Account the pay goes into. Empty: the cash-flow account (IncomeNormalizer).
     */
    @Getter(AccessLevel.NONE)
    @PlanReference(value = PlanReference.Kind.ACCOUNT, message = "must be an account id")
    @Nullable
    AccountId toAccountId;

    @JsonIgnore
    public PlanAmount.Ahead getAmount() {
        return amount.as(PlanAmount.Ahead.class);
    }

    public Optional<Money> findFixedAmount() {
        return amount instanceof PlanAmount.Fixed fixed ? Optional.ofNullable(fixed.getValue()) : Optional.empty();
    }

    // Validation reads the amount as the request gives it: any type, or none yet (@NotNull reports it).
    @SuppressWarnings("OptionalOfNullableMisuse")
    Optional<PlanAmount> findGivenAmount() {
        return Optional.ofNullable(amount);
    }

    /** Empty: paid from outside the plan, as other income always is. */
    public Optional<CorporationId> findPayerId() {
        return Optional.empty();
    }

    @JsonIgnore
    public CorporationId getPayerId() {
        return findPayerId()
                .orElseThrow(() -> new IllegalStateException("Income " + getId() + " has no payer in the plan"));
    }

    /** A salary's last pay of the year before the plan's first, as its stub had it; empty for the other incomes. */
    public Optional<LastPayLastYear> findLastPayLastYear() {
        return Optional.empty();
    }

    /**
     * The CPP and EI a salary's employer failed to deduct from its pays before the plan's first year and hasn't
     * recovered; empty for the other incomes.
     */
    public List<PayPeriodRequest.DeductionNotRecovered> deductionsNotRecovered() {
        return List.of();
    }

    /** The salary it's a bonus to (a salary's); empty for a salary of its own and the other incomes. */
    public Optional<IncomeId> findBonusToId() {
        return Optional.empty();
    }

    /** A one-time salary's days of the period it's paid for (CPP Regulations s. 5(5)(c)); empty for the others. */
    public Optional<Integer> findDaysInPayPeriod() {
        return Optional.empty();
    }

    /** T4127's province of employment: a salary's; empty for the others, or where its earner lives. */
    public Optional<Province> findProvinceOfEmployment() {
        return Optional.empty();
    }

    /**
     * With its province of employment the payer's, when it names none: a salary paid by a plan corporation works where
     * the corporation has its establishment; any other income is unchanged.
     */
    public Income withPayerProvince(Province payerProvince) {
        return this;
    }

    /**
     * The income whose payer, province of employment and EI exemption are this one's: a bonus's salary, whose employer
     * pays it with its pays (Income Tax Regulations s. 103(1), (2)), so it names none of them; any other income itself.
     */
    public Income employment(List<Income> incomes) {
        var salary = findBonusToId();
        if (salary.isEmpty()) {
            return this;
        }
        return incomes.stream()
                .filter(i -> i.getId().equals(salary.get()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Bonus " + id + " has no salary " + salary.get()));
    }

    public boolean followsLimits() {
        return false;
    }

    public Optional<AccountId> findToAccountId() {
        return Optional.ofNullable(toAccountId);
    }

    @JsonIgnore
    public AccountId getToAccountId() {
        return findToAccountId()
                .orElseThrow(() -> new IllegalStateException("Income " + getId() + " isn't normalized"));
    }

    @Override
    public Optional<PlanDate> findStarts() {
        return Optional.ofNullable(starts);
    }

    @Override
    public Optional<PlanDate> findEnds() {
        return Optional.ofNullable(ends);
    }

    /**
     * Once normalized: a SINGLE payment's is its type's own, which normalizing leaves out (validation allows none).
     */
    @JsonIgnore
    public PlanDate getEnds() {
        return findEnds()
                .or(() -> getFrequency().isRecurring() ? Optional.empty() : Optional.of(defaultEnds()))
                .orElseThrow(() -> new IllegalStateException("Income " + getId() + " isn't normalized"));
    }

    @JsonIgnore
    public LocalDate getEndDate() {
        return findEndDate().orElseThrow(() -> new IllegalStateException("Income " + getId() + " isn't normalized"));
    }

    /** Whether it's stated exempt from EI (SalaryIncome's {@code eiExempt}); false for other incomes. */
    public boolean eiExempt() {
        return false;
    }

    /** SalaryIncome's {@code deemedAtArmsLength} (EI Act s. 5(3)(b)); false for other incomes. */
    public boolean deemedAtArmsLength() {
        return false;
    }

    @JsonIgnore
    public abstract Type getType();

    abstract IncomePayment.Type paymentType();

    abstract PlanDate defaultEnds();

    /** How a FIXED amount that gives no growth changes from year to year: none, the same nominal amount. */
    Growth defaultGrowth() {
        return Growth.none();
    }

    public abstract IncomeBuilder<?, ?> toBuilder();

    public enum Type {
        SALARY,
        DIVIDEND,
        OTHER,
        US_SOCIAL_SECURITY
    }

    public Optional<DividendType> findDividendType() {
        return Optional.empty();
    }

    Money pensionAdjustment() {
        return Money.ZERO;
    }
}
