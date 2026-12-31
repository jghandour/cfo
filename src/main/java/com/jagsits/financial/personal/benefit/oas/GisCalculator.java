package com.jagsits.financial.personal.benefit.oas;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * A pensioner's Guaranteed Income Supplement (OAS Act Part II) with their spouse's Allowance, or a survivor's Allowance
 * for the Survivor (Part III), and the province's top-up to the GIS, for a month and each month of its calendar year.
 */
public interface GisCalculator extends Calculator {

    GisResponse calculate(GisRequest request);

    @Builder(toBuilder = true)
    record GisResponse(
            Engine engine,
            Year year,
            YearMonth month,

            @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "2", name = "Income")
            Money employmentExemption,

            @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "2", name = "Income")
            Money countedIncome,

            GisAmounts monthly,
            GisAmounts annual,
            @Nullable Allowance allowance,
            @Nullable Allowance spouseAllowance,
            @Nullable Allowance survivorAllowance,
            @Nullable ProvincialSupplement provincialSupplement,
            @Nullable Estimate estimatedIncome,
            @Nullable Estimate spouseEstimatedIncome,
            ProvincialGisSupplement.@Nullable Estimate provincialEstimatedIncome,
            ProvincialGisSupplement.@Nullable Estimate spouseProvincialEstimatedIncome,
            List<GisMonth> months,
            @Nullable Overpaid overpaid,
            GisRequest.@Nullable Recovering recovering,
            List<Warning> warnings)
            implements Warned<GisResponse> {

        @Override
        public GisResponse withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static GisResponseBuilder builder() {
            return new GisResponseBuilder().warnings(List.of());
        }

        public GisResponse {
            warnings = List.copyOf(warnings);
            requireNonNull(engine);
            requireNonNull(year);
            requireNonNull(month);
            requireNonNull(employmentExemption);
            requireNonNull(countedIncome);
            requireNonNull(monthly);
            requireNonNull(annual);
            months = List.copyOf(months);
        }

        /**
         * One month of the year: what the projection pays for it.
         */
        public GisMonth month(YearMonth month) {
            return months.get(month.getMonthValue() - 1);
        }

        /**
         * The applicant's net supplements for the year, their GIS, their Allowance or their Allowance for the Survivor:
         * the slip's, which the return takes as income and deducts (not taxable). A spouse's Allowance is on the
         * spouse's.
         */
        @SuppressWarnings("unused")
        @JsonIgnore
        @FormLine(form = Form.T4A_OAS, line = "21", name = "Net supplements paid", precision = Precision.CENTS)
        @FormLine(form = Form.T1, line = "14600", name = "Net federal supplements paid", precision = Precision.CENTS)
        @FormLine(form = Form.T1, line = "25000", name = "Other payments deduction", precision = Precision.CENTS)
        public Money netSupplements() {
            return annual.total()
                    .plus(findAllowance().map(a -> a.annual().total()).orElse(Money.ZERO))
                    .plus(findSurvivorAllowance().map(a -> a.annual().total()).orElse(Money.ZERO));
        }

        public Optional<Allowance> findAllowance() {
            return Optional.ofNullable(allowance);
        }

        public Optional<Allowance> findSpouseAllowance() {
            return Optional.ofNullable(spouseAllowance);
        }

        public Optional<Allowance> findSurvivorAllowance() {
            return Optional.ofNullable(survivorAllowance);
        }

        public Optional<ProvincialSupplement> findProvincialSupplement() {
            return Optional.ofNullable(provincialSupplement);
        }

        /** Without the request's paid, none. */
        public Optional<Overpaid> findOverpaid() {
            return Optional.ofNullable(overpaid);
        }

        /** What the request's recovering leaves still to be withheld after the year; without it, none. */
        public Optional<GisRequest.Recovering> findRecovering() {
            return Optional.ofNullable(recovering);
        }

        public Optional<Estimate> findEstimatedIncome() {
            return Optional.ofNullable(estimatedIncome);
        }

        public Optional<Estimate> findSpouseEstimatedIncome() {
            return Optional.ofNullable(spouseEstimatedIncome);
        }
    }

    /** OAS Act s. 14's subsection a statement of estimated income is filed under. */
    enum Subsection {
        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "14(2)", name = "Retirement in the payment period")
        S14_2,
        @Statute(
                act = Act.OLD_AGE_SECURITY_ACT,
                section = "14(3)",
                name = "Retirement in December of the payment period")
        S14_3,
        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "14(4)", name = "Pension income lost in the payment period")
        S14_4,
        @Statute(
                act = Act.OLD_AGE_SECURITY_ACT,
                section = "14(5)(a)",
                name = "Retirement in the year before the payment period")
        S14_5_A,
        @Statute(
                act = Act.OLD_AGE_SECURITY_ACT,
                section = "14(5)(b)",
                name = "Retirement before the payment period in its year")
        S14_5_B,
        @Statute(
                act = Act.OLD_AGE_SECURITY_ACT,
                section = "14(6)(a)",
                name = "Pension income lost in the year before the payment period")
        S14_6_A,
        @Statute(
                act = Act.OLD_AGE_SECURITY_ACT,
                section = "14(6)(b)",
                name = "Pension income lost before the payment period in its year")
        S14_6_B
    }

    /**
     * A statement of estimated income as it applies in the asked month's payment period (OAS Act s. 14(2) to (6)), its
     * months from {@code from} taking {@code income} in place of the base year's.
     *
     * @param subsection the provision the event's month falls under
     * @param year the calendar year estimated
     * @param from the first month it applies to: the period's first, or s. 14(7)'s for s. 14(2) to (4)
     * @param pensionIncome paragraph (a), annualized where the subsection divides it by its months
     * @param employmentIncome paragraph (b)
     * @param baseYearIncome paragraph (c)
     */
    @Builder(toBuilder = true)
    record Estimate(
            Subsection subsection,
            Year year,
            YearMonth from,

            @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "14", name = "Statement of estimated income")
            @Statute(act = Act.OLD_AGE_SECURITY_REGULATIONS, section = "14", name = "Pension income")
            Money pensionIncome,

            @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "14", name = "Statement of estimated income")
            Money employmentIncome,

            @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "14", name = "Statement of estimated income")
            Money baseYearIncome,

            @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "14", name = "Statement of estimated income")
            Money income) {
        public Estimate {
            requireNonNull(subsection);
            requireNonNull(year);
            requireNonNull(from);
            requireNonNull(pensionIncome);
            requireNonNull(employmentIncome);
            requireNonNull(baseYearIncome);
            requireNonNull(income);
        }

        public boolean appliesIn(YearMonth month) {
            return !month.isBefore(from);
        }
    }

    /**
     * A month's benefits.
     *
     * @param allowance the applicant's Allowance, as a pensioner's spouse (from personalInformation)
     * @param eligibility what the applicant's and the spouse's facts make of the month (from personalInformation)
     * @param provincialTables the tables the province's top-up read, none where nothing was worked out for it
     */
    @With
    @Builder(toBuilder = true)
    record GisMonth(
            YearMonth month,
            @Nullable Eligibility eligibility,
            GisAmounts gis,
            @Nullable AllowanceAmounts allowance,
            @Nullable AllowanceAmounts spouseAllowance,
            @Nullable AllowanceAmounts survivorAllowance,

            @StatuteByJurisdiction(by = ProvincialGisSupplement.class, method = "monthly")
            Money provincialSupplement,

            @JsonIgnore TablesUsed gisTables,
            @JsonIgnore TablesUsed provincialTables,
            @Nullable Withheld withheld) {

        public GisMonth {
            requireNonNull(month);
            requireNonNull(gis);
            requireNonNull(provincialSupplement);
            requireNonNull(gisTables);
            requireNonNull(provincialTables);
        }

        public Optional<AllowanceAmounts> findAllowance() {
            return Optional.ofNullable(allowance);
        }

        public Optional<AllowanceAmounts> findSpouseAllowance() {
            return Optional.ofNullable(spouseAllowance);
        }

        public Optional<AllowanceAmounts> findSurvivorAllowance() {
            return Optional.ofNullable(survivorAllowance);
        }

        public Optional<Eligibility> findEligibility() {
            return Optional.ofNullable(eligibility);
        }

        /** Without the request's recovering, none. */
        public Optional<Withheld> findWithheld() {
            return Optional.ofNullable(withheld);
        }
    }

    /**
     * What is adjusted of what an earlier determination paid, now the base year's income is determined: the
     * supplement's (s. 18; s. 26(2) the pensioner's s. 22(2) supplement), the applicant's own Allowance or Allowance for
     * the Survivor (s. 26(1)), and the province's (its Act's, through ProvincialGisSupplement.adjustments); docs/model/gis.md,
     * Readings.
     */
    @Builder(toBuilder = true)
    record Overpaid(
            BenefitAdjustment supplement,
            BenefitAdjustment allowance,
            ProvincialGisSupplement.@Nullable Adjustment provincialSupplement) {
        public Overpaid {
            requireNonNull(supplement);
            requireNonNull(allowance);
        }
    }

    /**
     * One benefit's adjustment.
     *
     * @param deducted the applicant's own income rose: what was paid over what it would have paid on it, to be withheld
     * @param paid the applicant's own income fell: what it would have paid on it over what was paid, to be paid
     * @param excess paid over the entitlement on both incomes as determined beyond what s. 18 adjusts (what the spouse's
     *     income alone changes), a debt withheld as s. 18(a)'s is
     */
    @Builder(toBuilder = true)
    record BenefitAdjustment(
            @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "18", name = "Adjustment of payments of supplements")
            Money deducted,

            @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "18", name = "Adjustment of payments of supplements")
            Money paid,

            @Statute(
                    act = Act.OLD_AGE_SECURITY_ACT,
                    section = "37(1)",
                    name = "Return of benefit where recipient not entitled")
            Money excess) {

        public static final BenefitAdjustment NONE = BenefitAdjustment.builder()
                .deducted(Money.ZERO)
                .paid(Money.ZERO)
                .excess(Money.ZERO)
                .build();

        public BenefitAdjustment {
            requireNonNull(deducted);
            requireNonNull(paid);
            requireNonNull(excess);
        }
    }

    /**
     * A month's withholding of what is being recovered (docs/model/gis.md, Conventions): the whole of each payment, the
     * supplement, then the Allowance, then the pension; the province's out of its top-up.
     */
    @Builder(toBuilder = true)
    record Withheld(
            @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "18", name = "Adjustment of payments of supplements")
            Money supplement,

            @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "18", name = "Adjustment of payments of supplements")
            Money allowance,

            @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "18", name = "Adjustment of payments of supplements")
            Money pension,

            @StatuteByJurisdiction(by = ProvincialGisSupplement.class, method = "adjustments")
            Money provincialSupplement) {
        public static final Withheld NONE = Withheld.builder()
                .supplement(Money.ZERO)
                .allowance(Money.ZERO)
                .pension(Money.ZERO)
                .provincialSupplement(Money.ZERO)
                .build();

        public Withheld {
            requireNonNull(supplement);
            requireNonNull(allowance);
            requireNonNull(pension);
            requireNonNull(provincialSupplement);
        }
    }

    /** What the applicant may be paid for a month (OAS Act s. 11(7), 19, 21). */
    enum Benefit {
        /** Part II: a pensioner for whom the supplement may be paid (s. 11). */
        GIS,
        /** Part III: the spouse, 60 to 64, of a pensioner for whom a supplement may be paid (s. 19(1), (6)(b)). */
        ALLOWANCE,
        /** Part III: a survivor 60 to 64 (s. 21(1)). */
        ALLOWANCE_FOR_THE_SURVIVOR,
        NONE
    }

    /**
     * A month's case as the facts give it.
     *
     * @param spouse the spouse's case for a pensioner's supplement (s. 12(6), 22(2), (5))
     * @param spousePensionFrom a spouse without a pension's first later month of the payment period a pension may be
     *     paid (s. 12(1)(b), 12.1(2)); none after the month of their death (s. 8(3))
     * @param spouseBenefitInPeriod whether a benefit may be paid to a spouse without a pension for another month of the
     *     payment period (s. 12.1(1)'s C (b))
     */
    @With
    @Builder(toBuilder = true)
    record Eligibility(
            Benefit benefit,
            GisRequest.Spouse spouse,
            @Nullable YearMonth spousePensionFrom,
            boolean spouseBenefitInPeriod) {
        public Eligibility {
            requireNonNull(benefit);
            requireNonNull(spouse);
        }

        static final Eligibility NONE = Eligibility.builder()
                .benefit(Benefit.NONE)
                .spouse(GisRequest.Spouse.NONE)
                .build();

        public Optional<YearMonth> findSpousePensionFrom() {
            return Optional.ofNullable(spousePensionFrom);
        }
    }

    /** OAS Act s. 19, 21. */
    @Builder(toBuilder = true)
    record Allowance(AllowanceAmounts monthly, AllowanceAmounts annual) {
        public Allowance {
            requireNonNull(monthly);
            requireNonNull(annual);
        }
    }

    @Builder(toBuilder = true)
    record ProvincialSupplement(
            @StatuteByJurisdiction(by = ProvincialGisSupplement.class, method = "monthly")
            Money monthly,

            @StatuteByJurisdiction(by = ProvincialGisSupplement.class, method = "monthly")
            Money annual) {
        public ProvincialSupplement {
            requireNonNull(monthly);
            requireNonNull(annual);
        }
    }
}
