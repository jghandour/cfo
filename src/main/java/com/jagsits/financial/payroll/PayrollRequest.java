package com.jagsits.financial.payroll;

import static java.util.Objects.requireNonNullElse;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.validation.UniqueIds;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.time.Year;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * An employer's year of payroll: its employees and each one's pays in the year, in order, every pay in one year and one
 * province of employment; what Income Tax Regulations s. 108 asks of how it remits, and what the province's payroll
 * tax asks of it.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@OnePayrollYear
@HighestDaysCoverMembers
@LastYearSubjectToTax
public class PayrollRequest {

    @NotNull
    @Valid
    @Builder.Default
    Remitting remitting = Remitting.builder().build();

    @NotNull
    @Valid
    @Builder.Default
    PayrollTaxFacts payrollTax = PayrollTaxFacts.builder().build();

    /** Empty only for an employer that pays nothing but remuneration apart from pays in the year. */
    @Builder.Default
    List<@NotNull @Valid Employee> employees = List.of();

    /**
     * What the tax brackets, credits and payroll tax exemption grow by past the latest tables; empty: the first pay's
     * rate, none in a year with no pays.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    InflationIndexRequest prices;

    /** What the YMPE, YAMPE and EI maximum grow by past the latest tables; empty: as the prices. */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    InflationIndexRequest wages;

    Optional<InflationIndexRequest> findPrices() {
        return Optional.ofNullable(prices);
    }

    Optional<InflationIndexRequest> findWages() {
        return Optional.ofNullable(wages);
    }

    /**
     * The first year a pay gives, which every pay shares (the normalizer fills it), else the year of the first
     * remuneration paid apart from them, else the year the first deduction not recovered lapses in (an employee with no
     * pays); runs before validation.
     */
    @SuppressWarnings({"ConstantValue", "DataFlowIssue"})
    Optional<Year> findYear() {
        return employees.stream()
                .filter(Objects::nonNull)
                .flatMap(e -> requireNonNullElse(e.getPays(), List.<PayPeriodRequest>of()).stream())
                .filter(Objects::nonNull)
                .flatMap(p -> p.findYear().stream())
                .findFirst()
                .or(() -> payrollTax == null
                        ? Optional.empty()
                        : requireNonNullElse(payrollTax.getOtherRemuneration(), List.<OtherRemuneration>of()).stream()
                                .filter(o -> o != null && o.getPaid() != null)
                                .map(o -> Year.from(o.getPaid()))
                                .findFirst())
                .or(() -> employees.stream()
                        .filter(e -> e != null && e.getDeductionsNotRecovered() != null)
                        .flatMap(e -> e.getDeductionsNotRecovered().stream())
                        .filter(d -> d != null && d.getPayDate() != null)
                        .map(d -> Year.from(d.lastDay()))
                        .findFirst());
    }

    /**
     * One employee's year with this employer: their pays in order, each with its date, amounts, TD1 claims and CPP
     * months, the employee's facts (age or birth date, CPP months and election, TD1 claims, authorized and northern
     * residents deductions) the same on each; the EI exemption is each pay's own (EI Act s. 5(2)(b): the employment is
     * excluded while the condition holds).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @OnePayrollYear
    @RemunerationByMonthBeforeTheFirstPay
    @NotRecoveredWithinTwelveMonths
    public static class Employee {

        /** As the T4 names them; only to tell the employees apart in the response. */
        @Nullable
        String name;

        /**
         * What this employer paid and deducted this year before the first pay given (T4127's year-to-date factors), for
         * the year's maximums, the bonus method and the year's T4; each pay's own is empty. Undated pays after it are the
         * year's last, any of its fields given (union dues or RPP contributions alone too).
         */
        @NotNull
        @Valid
        @Builder.Default
        PayPeriodRequest.YearToDate yearToDate =
                PayPeriodRequest.YearToDate.builder().build();

        /**
         * Earlier payments' CPP and EI this employer failed to deduct and hasn't recovered as of the first pay given,
         * each with its payment's date (CPP Act s. 21(4), EI Act s. 82(6)): last year's response's, or this year's
         * before the first pay given. Each pay's own is empty. Empty: none.
         */
        @Builder.Default
        List<PayPeriodRequest.@NotNull @Valid DeductionNotRecovered> deductionsNotRecovered = List.of();

        /**
         * The end of one of the employee's pay periods on the employer's schedule, where it isn't a pay date: CPP
         * Regulations s. 5(6) counts the periods ending in the year (T4127's P). Empty: the pays' dates end their
         * periods.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate payPeriodEnd;

        /**
         * The months of the year excluded from the employee's contributory period by reason of disability (CPP Act s.
         * 12(1)(b)): no contributions on salary and wages received in them, and the year's maximums and basic exemption
         * are prorated by the months left (ss. 17, 17.1, 19).
         */
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "12(1)", name = "Contributory salary and wages")
        @Builder.Default
        Set<@NotNull @Min(1) @Max(12) Integer> disabledMonths = Set.of();

        /**
         * The employee's death, in the year, where no pays are given (a pay's own date of death otherwise): no
         * later payment is "made to the employee" (CPP Act s. 21(4), EI Act s. 82(6)), so what's outstanding lapses
         * then, and the contributory months end with its month (s. 49(b)(ii)). Empty: none by the year's end.
         */
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "49", name = "Contributory period")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate dateOfDeath;

        /** Empty only where deductionsNotRecovered lapse in the year: its remuneration their benefits alone. */
        @Builder.Default
        List<@NotNull @Valid @RegularPayFrequency PayPeriodRequest> pays = List.of();

        Optional<LocalDate> findPayPeriodEnd() {
            return Optional.ofNullable(payPeriodEnd);
        }

        Optional<LocalDate> findDateOfDeath() {
            return Optional.ofNullable(dateOfDeath);
        }

        /**
         * T4127's P, CPP Regulations s. 5(6)'s "27 bi-weekly or 53 weekly pay periods ending in a year": the periods
         * ending in the year on the employer's schedule for the pay's frequency, counted from the end of one where the
         * employee's is given (its pays may fall days after), else from the pay's date. A payment not on a pay day
         * isn't on that schedule: a pay period is "the usual period for which an employee is paid on a pay day" (s. 3),
         * so its periods are counted from the employee's pays on a pay day at its frequency, the latest given before it,
         * else the first after; with none given, the frequency's, as an undated pay's.
         */
        int payPeriods(PayPeriodRequest pay) {
            return findPayPeriodEnd()
                    .map(end -> pay.withPayDate(end).withPayDay(null))
                    .orElseGet(() -> onSchedule(pay))
                    .paysInYear();
        }

        /** The pay as its schedule's: itself on a pay day; off one, dated as the pay on a pay day its periods take. */
        private PayPeriodRequest onSchedule(PayPeriodRequest pay) {
            var paid = pay.findPayDate();
            if (!pay.isNotOnPayDay() || paid.isEmpty()) {
                return pay;
            }
            var onPayDays = pays.stream()
                    .filter(p -> !p.isNotOnPayDay() && p.getFrequency() == pay.getFrequency())
                    .flatMap(p -> p.findPayPeriodPayDay().stream())
                    .toList();
            var day = onPayDays.stream()
                    .filter(d -> !d.isAfter(paid.get()))
                    .max(Comparator.naturalOrder())
                    .or(() -> onPayDays.stream().min(Comparator.naturalOrder()));
            return pay.withPayDate(day.orElse(null)).withPayDay(null);
        }

        /**
         * The pay periods before the first undated pay: none from January, but after a year to date the pays given are
         * the year's last (the periods already passed are its P less them).
         */
        int periodsPassed(int periods) {
            return yearToDate.showsEarlierPays() ? Math.max(0, periods - pays.size()) : 0;
        }

        /** The k-th of the year's pays' date: its own, or without one the first of the month one each 12/P from January. */
        static LocalDate payDate(PayPeriodRequest pay, int k, int periods) {
            return pay.findPayDate()
                    .orElseGet(() -> pay.getYear()
                            .atMonth(Math.min(12, 12 * k / periods + 1))
                            .atDay(1));
        }

        /** The month of the first pay given, as the year's pays are placed. */
        int firstPayMonth() {
            return firstPayDate().getMonthValue();
        }

        /** The date of the first pay given, as the year's pays are placed. */
        LocalDate firstPayDate() {
            var first = pays.getFirst();
            int periods = payPeriods(first);
            return payDate(first, periodsPassed(periods), periods);
        }
    }

    /** What Income Tax Regulations s. 108 asks of how the employer remits. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Remitting {

        /**
         * The second calendar year before: what the employer, and each corporation associated with it, was required to
         * remit, and the months it was for (s. 108(1.2)), which set the year's remitter type. Empty: no average, so a
         * regular remitter (s. 108(1)).
         */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        PastYear secondYearBefore;

        /**
         * The calendar year before, for s. 108(1.12)'s test and an election under s. 108(1.11).
         */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        PastYear firstYearBefore;

        /**
         * An election under s. 108(1.11), the Minister advised: an employer the second year before makes an accelerated
         * remitter remits by the year before's average where that's lower.
         */
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1.11)", name = "Election to remit less often")
        boolean precedingYearElection;

        /**
         * Every remittance made and return filed on time throughout the 12 months before (s. 108(1.12)(b), (c),
         * (1.4)(b)(ii), (iii)).
         */
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1.12)", name = "Quarterly remitters")
        @Builder.Default
        boolean compliant = true;

        /**
         * The employer remits quarterly where s. 108(1.12) or (1.13) allows it ("may"): a permission, not a rule, so
         * without it a small employer remits monthly.
         */
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1.12)", name = "Quarterly remitters")
        boolean remitsQuarterly;

        /**
         * The month of the year from which the employer is a new employer (s. 108(1.4)(a)): the month it first became an
         * employer, or January if it became one in an earlier year and still is.
         */
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1.13)", name = "New employers")
        @Min(1)
        @Max(12)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Integer newEmployerFrom;

        /**
         * What the corporations associated with the employer were required to remit for each month of this year, together
         * (s. 108(1.21)), which a new employer's monthly withholding amount counts.
         */
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1.21)", name = "Monthly withholding amount")
        Map<@NotNull @Min(1) @Max(12) Integer, @NotNull @PositiveOrZero Money> associatedMonthlyWithholding = Map.of();

        /**
         * The day the employer ceased to carry on business, its last, in the pays' year: what it deducted or withheld on
         * or before it and hasn't remitted is due within 7 days (s. 108(2); CPP Regulations s. 8(2), EI Insurable
         * Earnings and Collection of Premiums Regulations s. 4(5)). Empty: it carries on.
         */
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(2)", name = "Employer ceasing to carry on business")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate ceasedBusiness;

        Optional<LocalDate> findCeasedBusiness() {
            return Optional.ofNullable(ceasedBusiness);
        }

        Optional<PastYear> findSecondYearBefore() {
            return Optional.ofNullable(secondYearBefore);
        }

        Optional<PastYear> findFirstYearBefore() {
            return Optional.ofNullable(firstYearBefore);
        }

        Optional<Integer> findNewEmployerFrom() {
            return Optional.ofNullable(newEmployerFrom);
        }
    }

    /**
     * A calendar year's amounts required to be remitted by the employer and each corporation associated with it, and
     * the months they were for (s. 108(1.2)(a), (b)): as a statement of account totals them, by month, or both for
     * months apart.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class PastYear {

        /** The statement's total, for the months it counts. */
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1.2)", name = "Average monthly withholding amount")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money required = Money.ZERO;

        @Min(0)
        @Max(12)
        int months;

        /** What the employer was required to remit for each of the year's other months. */
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1.2)", name = "Average monthly withholding amount")
        @Builder.Default
        Map<@NotNull @Min(1) @Max(12) Integer, @NotNull @PositiveOrZero Money> remitted = Map.of();

        /** What the corporations associated with it were required to remit for each other month, together. */
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1.2)", name = "Average monthly withholding amount")
        @Builder.Default
        Map<@NotNull @Min(1) @Max(12) Integer, @NotNull @PositiveOrZero Money> associatedRemitted = Map.of();

        /**
         * Each other employer, given apart, with what it was required to remit for each month of the year and what
         * makes it a corporation associated with the employer for s. 108(1.2), which counts it only where one does.
         */
        @Builder.Default
        List<@NotNull @Valid OtherEmployer> otherEmployers = List.of();
    }

    /** Another employer's amounts required to be remitted for a year before, and its ties to the employer. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class OtherEmployer {

        /** What it was required to remit for each month of the year. */
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1.2)", name = "Average monthly withholding amount")
        @Builder.Default
        Map<@NotNull @Min(1) @Max(12) Integer, @NotNull @PositiveOrZero Money> remitted = Map.of();

        /**
         * A corporation associated with the employer "in its taxation year ending in the second calendar year after"
         * the year (s. 108(1.2)).
         */
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1.2)", name = "Average monthly withholding amount")
        boolean associatedInSecondYearAfter;

        /**
         * The calendar year in which the employer's taxation year ends in which it acquired all or substantially all of
         * the property this employer used in a business, by a s. 85(1) or (2) election or a s. 87 amalgamation (s.
         * 108(1.3)(a), (b)). Empty: none so acquired. For a winding-up (s. 108(1.3)(c)), give woundUp.
         */
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1.3)", name = "Acquired property of another employer")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Year propertyAcquired;

        Optional<Year> findPropertyAcquired() {
            return Optional.ofNullable(propertyAcquired);
        }

        /**
         * A winding-up on which the employer acquired all or substantially all of the property this employer used in a
         * business (s. 108(1.3)(c)): its share facts immediately before, from which s. 88(1) decides whether they are
         * deemed associated. Empty: none.
         */
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1.3)", name = "Acquired property of another employer")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Valid
        WoundUp woundUp;

        Optional<WoundUp> findWoundUp() {
            return Optional.ofNullable(woundUp);
        }
    }

    /**
     * A winding-up on which the employer acquired all or substantially all of the property another employer used in a
     * business (Income Tax Regulations s. 108(1.3)(c)): the share facts immediately before it, from which ITA s. 88(1)
     * decides whether the employer is its parent.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @ValidWoundUpShares
    public static class WoundUp {

        /** The calendar year in which the employer's taxation year ends in which it acquired the property. */
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1.3)", name = "Acquired property of another employer")
        @NotNull
        Year year;

        /** The employer's id among shareholders, so s. 88(1) tests whether it is the parent. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
        @NotNull
        @NotBlank
        CorporationId employerId;

        /**
         * Each class of the wound-up employer's shares immediately before the winding-up (s. 88(1)), which counts their
         * shares: no fair market value is read, and one left out is never asked.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
        @Builder.Default
        @UniqueIds
        @NotEmpty
        List<@NotNull @Valid ShareClass> shareClasses = List.of();

        /** Who held shares of its classes immediately before the winding-up (s. 88(1)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
        @Builder.Default
        List<@NotNull @Valid Shareholding> shareholders = List.of();

        /** Persons the employer did not deal with at arm's length immediately before the winding-up (s. 251(1)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
        @Statute(act = Act.INCOME_TAX_ACT, section = "251(1)", name = "Arm's length")
        @Builder.Default
        List<@NotNull PartyId> notAtArmsLengthPersons = List.of();
    }

    /** What the province's payroll tax asks of the employer for the year. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class PayrollTaxFacts {

        /**
         * The province of the employer's permanent establishment, whose payroll tax it pays. Empty: the first pay's
         * province of employment, or the default province without one.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Province province;

        /** An employer the province's exemption is for, as its payroll tax's statute defines one. */
        @StatuteByJurisdiction(by = ProvincialPayrollTax.class, method = "ownExemption")
        @Builder.Default
        boolean eligible = true;

        /**
         * The days of the year the employer had a permanent establishment in the province and was eligible. Empty: every
         * day to the one it ceased to have one (ceasedEstablishment), else all of them.
         */
        @StatuteByJurisdiction(by = ProvincialPayrollTax.class, method = "exemptionThreshold")
        @Min(1)
        @Max(366)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Integer establishmentDays;

        /**
         * Each group of associated employers the employer is in for the year, with what the group paid and allocated it.
         * Empty: associated with no other.
         */
        @Builder.Default
        List<@NotNull @Valid AssociatedGroup> groups = List.of();

        /**
         * The day the employer ceased to have a permanent establishment in the province, its last there, in the pays'
         * year: before the year's end, its return is due within the province's days after it (its payroll tax's Act).
         * Empty: it has one at the year's end.
         */
        @StatuteByJurisdiction(by = ProvincialPayrollTax.class, method = "returnDue")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate ceasedEstablishment;

        /**
         * Remuneration the employer pays in the year apart from the pays listed, each on the day it's paid, which the
         * province's payroll tax counts with theirs, such as a taxable benefit given on its own day. Nothing is deducted
         * from it here: a salary owed at an employee's death is a pay, owedAtDeath.
         */
        @Builder.Default
        List<@NotNull @Valid OtherRemuneration> otherRemuneration = List.of();

        /**
         * The calendar years before this one in which the employer was subject to the province's payroll tax, back to
         * its first two consecutive ones, which its instalments' rate is read by.
         */
        @StatuteByJurisdiction(by = ProvincialPayrollTax.class, method = "instalments")
        @Builder.Default
        Set<@NotNull Year> yearsSubjectToTax = Set.of();

        /**
         * The total remuneration the employer estimates it pays in the province during the year, which its instalments'
         * rate is read by in its first or second year subject to the tax. Empty: what the request pays.
         */
        @StatuteByJurisdiction(by = ProvincialPayrollTax.class, method = "instalments")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money estimatedRemuneration;

        /**
         * The total remuneration the employer paid in the province during the immediately preceding year, which its
         * instalments' rate is read by after its first two years subject to the tax. Empty: what the request pays.
         */
        @StatuteByJurisdiction(by = ProvincialPayrollTax.class, method = "instalments")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money priorYearRemuneration;

        Optional<Money> findEstimatedRemuneration() {
            return Optional.ofNullable(estimatedRemuneration);
        }

        Optional<Money> findPriorYearRemuneration() {
            return Optional.ofNullable(priorYearRemuneration);
        }

        Optional<Integer> findEstablishmentDays() {
            return Optional.ofNullable(establishmentDays)
                    .or(() -> findCeasedEstablishment().map(LocalDate::getDayOfYear));
        }

        Optional<LocalDate> findCeasedEstablishment() {
            return Optional.ofNullable(ceasedEstablishment);
        }

        Optional<Province> findProvince() {
            return Optional.ofNullable(province);
        }
    }

    /** Remuneration paid apart from a pay. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class OtherRemuneration {

        /** The day it's paid, in the pays' year. */
        @NotNull
        LocalDate paid;

        @NotNull
        @PositiveOrZero
        @Given
        Money amount;
    }

    /** A group of associated employers, as the province's allocation agreement has it. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class AssociatedGroup {

        /**
         * The group's total remuneration in the province for the year, its members' together, this employer's included:
         * a group is only employers eligible at some time in the year, so one that isn't adds none.
         */
        @StatuteByJurisdiction(by = ProvincialPayrollTax.class, method = "allocated")
        @NotNull
        @PositiveOrZero
        Money remuneration;

        /**
         * The most days any member had a permanent establishment in the province and was eligible, which sets the
         * group's threshold. Empty: the whole year.
         */
        @StatuteByJurisdiction(by = ProvincialPayrollTax.class, method = "exemptionThreshold")
        @Min(1)
        @Max(366)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Integer highestDays;

        /** What the group's agreement allocates this employer of its exemption. */
        @StatuteByJurisdiction(by = ProvincialPayrollTax.class, method = "totalAvailable")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money allocated = Money.ZERO;

        /**
         * The group's other members, as its allocation agreement lists them: what each is allocated, and what its own
         * exemption would be worked from were it not associated (the agreement allocates no more than the highest of
         * them). Empty: not given, so what the agreement allocates in all isn't known or checked.
         */
        @Builder.Default
        List<@NotNull @Valid Member> members = List.of();

        Optional<Integer> findHighestDays() {
            return Optional.ofNullable(highestDays);
        }
    }

    /** Another member of an associated group, as the group's allocation agreement lists it. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @AllocatedOnlyIfEligible
    public static class Member {

        /** Its total remuneration in the province for the year. */
        @StatuteByJurisdiction(by = ProvincialPayrollTax.class, method = "allocated")
        @NotNull
        @PositiveOrZero
        Money remuneration;

        /**
         * The days of the year it had a permanent establishment in the province and was eligible. Empty: the whole year.
         */
        @StatuteByJurisdiction(by = ProvincialPayrollTax.class, method = "allocated")
        @Min(1)
        @Max(366)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Integer establishmentDays;

        /** Whether it's an employer the province's exemption is for; one that isn't has none of its own. */
        @StatuteByJurisdiction(by = ProvincialPayrollTax.class, method = "allocatedExemption")
        @Builder.Default
        boolean eligible = true;

        /** What the agreement allocates it; nothing where it isn't eligible, being no party to the agreement. */
        @StatuteByJurisdiction(by = ProvincialPayrollTax.class, method = "totalAvailable")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money allocated = Money.ZERO;

        public Optional<Integer> findEstablishmentDays() {
            return Optional.ofNullable(establishmentDays);
        }
    }
}
