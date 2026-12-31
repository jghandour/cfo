package com.jagsits.financial.payroll;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Calculator;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

public interface PayrollDeductionCalculator extends Calculator {

    /**
     * The year's CPP and EI on its pay.
     *
     * @param pensionable        the pay earned in the months CPP applies to
     * @param contributoryFactor those months over 12 (T4001: the year someone turns 18 or 70, dies, or elects to stop,
     *                           CPT30, prorates the basic exemption and the maximums by them); none: no CPP
     * @param insurable          insurable earnings for the year (0 when EI-exempt)
     * @param wages              grows the YMPE, YAMPE and EI maximum beyond the reference year
     */
    PayrollDeductions deductions(
            Year year, Money pensionable, Factor contributoryFactor, Money insurable, InflationIndex wages);

    /**
     * As {@link #deductions(Year, Money, Factor, Money, InflationIndex)}, with the year's basic exemption given: in the
     * year a retirement pension becomes payable, {@link #basicExemptionInPensionYear}'s.
     */
    PayrollDeductions deductions(
            Year year,
            Money pensionable,
            Factor contributoryFactor,
            Money basicExemption,
            Money insurable,
            InflationIndex wages);

    /**
     * The basic exemption in the year a retirement pension becomes payable, first paid in {@code firstPayment} (CPP Act
     * s. 19(d), despite (a) to (c)): the Year's Basic Exemption × the months before it, less those a disability
     * excludes, ÷ 12; where the {@code contributory} salary and wages exceed the YMPE × those months ÷ 12, increased by
     * the lesser of the Year's Basic Exemption × the months it's payable for (to the month of death, s. 68), less the
     * greater of those an election has effect for and those after 70 or a death, ÷ 12 ((i)) and that excess ((ii)). Each proration to the cent, as
     * Schedule 8 Part 2's table writes them.
     */
    Money basicExemptionInPensionYear(
            Year year, Contributor contributor, YearMonth firstPayment, Money contributory, InflationIndex wages);

    /**
     * As {@link #basicExemptionInPensionYear(Year, Contributor, YearMonth, Money, InflationIndex)}, distinguishing
     * whether the contributor has pensionable employment income in {@code year}: without it, an election to stop is
     * Schedule 8's (s. 13(1)(b), effective from the first of its month) rather than a CPT30 (s. 12(1)(c)(ii)).
     */
    Money basicExemptionInPensionYear(
            Year year,
            Contributor contributor,
            boolean hasEmploymentIncome,
            YearMonth firstPayment,
            Money contributory,
            InflationIndex wages);

    /**
     * By the age reached in the year alone: CPP on all of {@code employment} from the contribution start age to the
     * year before the end age, none otherwise (or when {@code stopped}).
     */
    PayrollDeductions deductions(
            Year year, int age, boolean stopped, Money employment, Money insurable, InflationIndex wages);

    /**
     * Whether CPP covers only some of the months of the year the age is reached in: the contribution start age's, from
     * the month after the birthday, and the end age's, to the month of it (CPP Act ss. 12(1), 17, 19).
     */
    boolean coversPartOfYearAt(Year year, int age);

    /**
     * The months of the year the CPP's basic exemption and maximums are prorated by (T4127's PM; CPP Act ss. 12(1),
     * 17, 19): those the contributor's period covers, in the year of an election to stop those before the month it's
     * made in, less the months a disability excludes; in the year of its revocation, those after the month it's revoked
     * in.
     */
    int contributoryMonths(Year year, Contributor contributor);

    /**
     * Schedule 8 Part 4 or 5 line 1, pensionable net self-employment earnings: T1 line 27, a loss kept (line 3 floors
     * it, as s. 14 does), prorated by the months of the year whose share of it is contributory (Part 2 line A, the
     * line's note; CPP Act s. 13(1)), to the cent. Line 3, at least nil, is s. 13's contributory self-employed earnings.
     *
     * @param hasEmploymentIncome whether the contributor has pensionable employment income in {@code year}: without it,
     *                            an election to stop is Schedule 8's (s. 13(1)(b)) rather than a CPT30
     */
    Money pensionableSelfEmploymentEarnings(
            Year year,
            Contributor contributor,
            boolean hasEmploymentIncome,
            Money selfEmployedEarnings,
            InflationIndex wages);

    /**
     * The year's CPP and EI as the return claims and refunds them, from what the employers deducted and what the year's
     * pay requires ({@code required}, from {@link #deductions}): Schedule 8 Part 3 (CPP Act s. 8(2), (3), refunded by
     * s. 38(1)) and T2204 (EI Act s. 96).
     */
    ReturnContributions onReturn(Year year, PayrollDeductions required, Deducted deducted, InflationIndex wages);

    /**
     * The year's CPP and EI as the return claims and refunds them across the person's employers: their T4s' pensionable
     * and insurable earnings (boxes 26 and 24) and what each deducted (boxes 16, 16A and 18), Schedule 8 and T2204
     * capping them at the year's maximums, the CPP's basic exemption and maximums prorated by the contributor's months
     * (CPP Act ss. 17, 19).
     */
    ReturnContributions onReturn(Year year, Contributor contributor, List<T4Earnings> slips, InflationIndex wages);

    /**
     * As {@link #onReturn(Year, Contributor, List, InflationIndex)}, with the year's net self-employment earnings (T1
     * line 27, CPP Act s. 14; Schedule 8 Parts 4 and 5, CPP Act ss. 10 and 13).
     */
    ReturnContributions onReturn(
            Year year,
            Contributor contributor,
            List<T4Earnings> slips,
            Money selfEmployedEarnings,
            InflationIndex wages);

    /**
     * As {@link #onReturn(Year, Contributor, List, Money, InflationIndex)}, with the year's basic exemption given (in
     * the year a retirement pension becomes payable, {@link #basicExemptionInPensionYear}'s; null uses the prorated
     * Year's Basic Exemption).
     */
    ReturnContributions onReturn(
            Year year,
            Contributor contributor,
            List<T4Earnings> slips,
            Money selfEmployedEarnings,
            @Nullable Money basicExemption,
            InflationIndex wages);

    /**
     * As {@link #onReturn(Year, Contributor, List, Money, Money, InflationIndex)}, with the basic exemptions given: in
     * the year a retirement pension becomes payable, s. 19(d)'s exemption on the combined earnings can exceed what the
     * employer deducted on the salary alone (s. 8(2)(a)(i), s. 10(1)(a)(i)).
     */
    ReturnContributions onReturn(
            Year year,
            Contributor contributor,
            List<T4Earnings> slips,
            Money selfEmployedEarnings,
            BasicExemptions basicExemptions,
            InflationIndex wages);

    /**
     * The basic exemption overrides in the year a retirement pension becomes payable (CPP Act s. 19(d)): on the
     * combined earnings ({@code combined}; null uses the prorated Year's Basic Exemption) and what the employer
     * deducted on the employment earnings alone ({@code employer}; null uses {@code combined}).
     */
    @Builder(toBuilder = true)
    record BasicExemptions(
            @Nullable Money combined, @Nullable Money employer) {

        public static final BasicExemptions NONE = builder().build();

        public static BasicExemptions of(@Nullable Money combined) {
            return combined == null ? NONE : builder().combined(combined).build();
        }
    }

    /**
     * What the contributory months read (CPP Act ss. 12(1), 12(1.1)(b), 17, 19, 49): from the month after the 18th
     * birthday to the month of the 70th or of death.
     *
     * @param electedToStop   the month an election to stop contributing is made in (form CPT30), the period ending
     *                        with it (s. 12(1.1)(b)); none made
     * @param electionRevoked the month that election, made in an earlier year, is revoked in (CPT30 Part D), the
     *                        period resuming from the next (s. 12(1.1)(c)); none revoked
     * @param disabledMonths  the months of the year excluded from the contributory period by reason of disability (s.
     *                        12(1)(b))
     */
    @Builder(toBuilder = true)
    record Contributor(
            LocalDate birthDate,
            @Nullable LocalDate dateOfDeath,
            @Nullable YearMonth electedToStop,
            @Nullable YearMonth electionRevoked,
            Set<Integer> disabledMonths) {

        public Contributor {
            requireNonNull(birthDate);
            disabledMonths = Set.copyOf(disabledMonths);
        }

        public static ContributorBuilder builder() {
            return new ContributorBuilder().disabledMonths(Set.of());
        }

        Optional<LocalDate> findDateOfDeath() {
            return Optional.ofNullable(dateOfDeath);
        }

        Optional<YearMonth> findElectedToStop() {
            return Optional.ofNullable(electedToStop);
        }

        Optional<YearMonth> findElectionRevoked() {
            return Optional.ofNullable(electionRevoked);
        }
    }

    /** What the return reads of one employer's T4: its boxes 26 and 24 and what it deducted. */
    @Builder(toBuilder = true)
    record T4Earnings(
            @FormLine(form = Form.T4, line = "26", name = "CPP/QPP pensionable earnings", precision = Precision.CENTS)
            Money pensionableEarnings,

            @FormLine(form = Form.T4, line = "24", name = "EI insurable earnings", precision = Precision.CENTS)
            Money insurableEarnings,

            Deducted deducted) {

        public T4Earnings {
            requireNonNull(pensionableEarnings);
            requireNonNull(insurableEarnings);
            requireNonNull(deducted);
        }
    }

    /**
     * What one employer's pays deducted (boxes 16, 16A and 18), and the EI premiums they required but couldn't deduct
     * (the employer's to pay, EI Act s. 82(4)): payable by the employee all the same (ITA s. 118.7(a)), so line 31200
     * takes them, but deducted from no pay, so no refund counts them (s. 96).
     */
    @Builder(toBuilder = true)
    record Deducted(
            @FormLine(form = Form.T4, line = "16", name = "Employee's CPP contributions", precision = Precision.CENTS)
            Money cpp,

            @FormLine(
                    form = Form.T4,
                    line = "16A",
                    name = "Employee's second CPP contributions",
                    precision = Precision.CENTS)
            Money secondAdditionalCpp,

            @FormLine(form = Form.T4, line = "18", name = "Employee's EI premiums", precision = Precision.CENTS)
            Money eiPremiums,

            @Statute(act = Act.EMPLOYMENT_INSURANCE_ACT, section = "82(6)", name = "Premium not deducted")
            Money eiPremiumsNotDeducted) {

        public static final Deducted NONE = builder()
                .cpp(Money.ZERO)
                .secondAdditionalCpp(Money.ZERO)
                .eiPremiums(Money.ZERO)
                .eiPremiumsNotDeducted(Money.ZERO)
                .build();

        public Deducted {
            requireNonNull(cpp);
            requireNonNull(secondAdditionalCpp);
            requireNonNull(eiPremiums);
            requireNonNull(eiPremiumsNotDeducted);
        }

        public Deducted plus(Deducted other) {
            return builder()
                    .cpp(cpp.plus(other.cpp))
                    .secondAdditionalCpp(secondAdditionalCpp.plus(other.secondAdditionalCpp))
                    .eiPremiums(eiPremiums.plus(other.eiPremiums))
                    .eiPremiumsNotDeducted(eiPremiumsNotDeducted.plus(other.eiPremiumsNotDeducted))
                    .build();
        }

        @Planner
        public Money total() {
            return cpp.plus(secondAdditionalCpp).plus(eiPremiums);
        }
    }

    /**
     * The return's CPP and EI lines.
     *
     * @param eiNotRefunded premiums only s. 96(5) would refund, $1 or less of them: neither claimed nor refunded
     */
    @Builder(toBuilder = true)
    record ReturnContributions(
            @FormLine(
                    form = Form.T1,
                    line = "30800",
                    name = "Base CPP or QPP contributions through employment income",
                    precision = Precision.CENTS)
            Money baseCpp,

            @FormLine(
                    form = Form.T1,
                    line = "22215",
                    name = "Deduction for CPP or QPP enhanced contributions on employment income",
                    precision = Precision.CENTS)
            Money enhancedCpp,

            @FormLine(form = Form.T1, line = "44800", name = "CPP or QPP overpayment", precision = Precision.CENTS)
            Money cppOverpayment,

            @FormLine(
                    form = Form.T1,
                    line = "31200",
                    name = "Employment insurance premiums through employment",
                    precision = Precision.CENTS)
            Money eiPremiums,

            @FormLine(
                    form = Form.T1,
                    line = "45000",
                    name = "Employment insurance (EI) overpayment",
                    precision = Precision.CENTS)
            Money eiOverpayment,

            @Planner Money eiNotRefunded,

            @FormLine(
                    form = Form.T1,
                    line = "31000",
                    name = "Base CPP or QPP contributions on self-employment income and other earnings",
                    precision = Precision.CENTS)
            @FormLine(
                    form = Form.T1_SCHEDULE_8,
                    line = "Part 4 line 15",
                    name = "Base CPP contributions on self-employment income and other earnings",
                    precision = Precision.CENTS)
            @FormLine(
                    form = Form.T1_SCHEDULE_8,
                    line = "Part 5 line 70",
                    name = "Base CPP contributions through self-employment income and other earnings",
                    precision = Precision.CENTS)
            Money selfEmployedBaseCpp,

            @FormLine(
                    form = Form.T1,
                    line = "22200",
                    name = "Deduction for CPP or QPP contributions on self-employment income and other earnings",
                    precision = Precision.CENTS)
            @FormLine(
                    form = Form.T1_SCHEDULE_8,
                    line = "Part 4 line 17",
                    name = "Deduction for CPP contributions on self-employment income and other earnings",
                    precision = Precision.CENTS)
            @FormLine(
                    form = Form.T1_SCHEDULE_8,
                    line = "Part 5 line 88",
                    name = "Deduction for CPP enhanced contributions on self-employment income and other earnings",
                    precision = Precision.CENTS)
            Money selfEmployedDeduction,

            @FormLine(
                    form = Form.T1,
                    line = "42100",
                    name = "CPP contributions payable on self-employment income and other earnings",
                    precision = Precision.CENTS)
            @FormLine(
                    form = Form.T1_SCHEDULE_8,
                    line = "Part 5 line 49",
                    name = "CPP contributions payable on self-employment income and other earnings",
                    precision = Precision.CENTS)
            Money selfEmployedPayable,

            @Statute(
                    act = Act.CANADA_PENSION_PLAN,
                    section = "10",
                    name = "Contributions by persons in respect of self-employed earnings")
            PayrollDeductions.CppContributions selfEmployedRequired) {

        public static final ReturnContributions NONE = builder()
                .baseCpp(Money.ZERO)
                .enhancedCpp(Money.ZERO)
                .cppOverpayment(Money.ZERO)
                .eiPremiums(Money.ZERO)
                .eiOverpayment(Money.ZERO)
                .eiNotRefunded(Money.ZERO)
                .build();

        public ReturnContributions {
            requireNonNull(baseCpp);
            requireNonNull(enhancedCpp);
            requireNonNull(cppOverpayment);
            requireNonNull(eiPremiums);
            requireNonNull(eiOverpayment);
            requireNonNull(eiNotRefunded);
            requireNonNull(selfEmployedBaseCpp);
            requireNonNull(selfEmployedDeduction);
            requireNonNull(selfEmployedPayable);
            requireNonNull(selfEmployedRequired);
        }

        public static ReturnContributionsBuilder builder() {
            return new ReturnContributionsBuilder()
                    .selfEmployedBaseCpp(Money.ZERO)
                    .selfEmployedDeduction(Money.ZERO)
                    .selfEmployedPayable(Money.ZERO)
                    .selfEmployedRequired(PayrollDeductions.CppContributions.NONE);
        }

        @Planner
        public Money overpayments() {
            return cppOverpayment.plus(eiOverpayment);
        }
    }
}
