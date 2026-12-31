package com.jagsits.financial.personal.benefit.oas;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.YearMonth;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * GAINS's own statement of estimated income (Ontario Guaranteed Annual Income Act s. 6(2) to (5)), filed on its own or
 * taken from the OAS Act's for the same event (s. 7(2)), for the calendar year s. 6 estimates (the event's; for one
 * before the fiscal year, the calendar year ending in it).
 */
@JsonTypeName("ON")
@OntarioPrivatePensionLossGiven
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class OntarioEstimatedIncome implements GisRequest.ProvincialEstimatedIncome {

    @Statute(
            act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT,
            section = "7(2)",
            name = "Statements under the Old Age Security Act")
    @NotNull
    GisRequest.EstimatedIncome.Event event;

    /**
     * The event's month: the month of the last day paid by the office or employment, of the last day carrying on the
     * business, or of the pension's termination or reduction (OAS Regulations s. 13, through s. 7(2)).
     */
    @Statute(
            act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT,
            section = "7(2)",
            name = "Statements under the Old Age Security Act")
    @NotNull
    YearMonth month;

    /**
     * The estimated year's income from an office, employment or business as OAS Act s. 2 "income" counts it (s. 1(1)
     * "income for the base calendar year"), the employee's EI premiums and CPP contributions off ((a)(ii), (iii)), the
     * employment exemption (b.1) the calculator's; after a cessation in the fiscal year or April to June before it,
     * without the one that ceased (s. 6(2)(a), (4)(b)(i)).
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "2", name = "Income")
    Money employmentIncome = Money.ZERO;

    /**
     * The estimated year's other income as s. 2 counts it: none from an office, employment or business and no defined
     * income. Less than nil where the year's deductions are more than it, as the enhanced CPP contributions on an
     * employment that goes on (ITA s. 60(e.1), line 22215): with employmentIncome, the year's s. 2 income as though
     * without the employment that ceased.
     */
    @NotNull
    @Builder.Default
    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "2", name = "Income")
    Money otherIncome = Money.ZERO;

    /**
     * Defined income received in the part of the estimated year s. 6 annualizes, before it's annualized: after a
     * cessation's month (s. 6(2)(b), (4)(b)(ii)), from a loss's (s. 6(3)(b), (5)(b)(ii)): every OAS pension, supplement
     * and allowance received, a province's like payment, CPP benefits but the death benefit, and private pension income
     * (annuities, support, EI, private disability benefits, CPP survivor's and disability pensions, superannuation and
     * pensions). For an event in the base calendar year (s. 6(4)(a), (5)(a): the year's whole income), the year's as s.
     * 2 "income" counts it, without the OAS pension, supplements and allowances.
     */
    @Statute(
            act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT,
            section = "1(1) \"defined income\"",
            name = "Defined income")
    @Statute(
            act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_REGULATION,
            section = "1(1) \"private pension income\"",
            name = "Private pension income")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money definedIncome = Money.ZERO;

    /**
     * For a pension's loss, whether it is of private pension income (R.R.O. 1990, Reg. 874 s. 1(1)), the only loss s.
     * 6(3) and (5) reach: a CPP retirement pension's isn't (s. 1(1)(f)(iii)). Asked for a loss.
     */
    @Statute(
            act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_REGULATION,
            section = "1(1) \"private pension income\"",
            name = "Private pension income")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Boolean privatePensionLoss;

    public Optional<Boolean> findPrivatePensionLoss() {
        return Optional.ofNullable(privatePensionLoss);
    }

    @Override
    public Province province() {
        return Province.ON;
    }

    @Override
    public YearMonth month() {
        return month;
    }

    @Override
    public boolean isFor(BenefitYear period) {
        return OntarioStatementOfEstimatedIncome.isFor(period, month);
    }
}
