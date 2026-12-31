package com.jagsits.financial.payroll;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import java.util.Optional;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * What the withholding takes from a pay: the pay, the enhanced CPP it deducts, the year's CPP and EI credit amounts
 * (T4127, Option 1, for the province's part) and the employee's EI and CPP for the year (Income Tax Regulations ss.
 * 102(1)(e) and 106(1), for the federal part), the employee's TD1 claims, and a non-periodic payment with the pay.
 *
 * @param frequency                     how often the employee is paid: its pays in an ordinary year pick Schedule I's
 *                                      pay period (Income Tax Regulations s. 102(1)(c))
 * @param paysPerYear                   the pays in this year: T4127's P and s. 102(1)(c)'s "maximum number of such pay
 *                                      periods in that year"
 * @param grossPay                      the pay with its arrears and taxable benefits (T4127's I)
 * @param arrears                       an earlier pay period's remuneration paid with this pay, in its gross pay:
 *                                      Income Tax Regulations s. 106(1)'s expected year counts it once
 * @param insurablePay                  the pay's insurable earnings, without the taxable benefits
 * @param registeredPlanContributions   RPP, RRSP, PRPP and RCA contributions deducted from this pay (F)
 * @param supportPayments               pre-May 1997 support deducted from this pay (F2)
 * @param unionDues                     union dues deducted from this pay (U1)
 * @param authorizedDeductions          the year's deductions a tax services office authorized (F1), annualized
 *                                      unrounded from a later pay ((P × F1) / PR)
 * @param northernResidentsDeduction    the year's deduction for living in a prescribed zone (HD)
 * @param enhancedCpp                   first and second additional CPP on this pay, deducted from it (F5A)
 * @param prescribedEnhancedCpp         the first and second additional CPP CPP Regulations ss. 5(2) and 5.1 deduct from
 *                                      the regular pay alone, its share of the year's room first: Income Tax
 *                                      Regulations s. 100(3)(e)'s amount deductible under ITA s. 60(e.1)
 * @param prescribedEnhancedCppWithoutArrears the same on the pay without its arrears, at most what this pay deducted
 *                                      from its regular pay: the year's later pays' in s. 106(1)'s expected year where
 *                                      they're this pay repeated
 * @param cppCredit                     the year's base CPP the credit is on: this pay's × the pays in the year, at most
 *                                      the maximum base contribution, and the maximum once it's reached (T4127's K2)
 * @param eiCredit                      the same for EI premiums
 * @param federalClaim                  the TD1's total claim; empty: the basic personal amount for the annualized pay
 * @param province                      the province of employment, whose provincial steps apply
 * @param provincialClaim               the province's TD1 total claim; empty: its basic personal amount
 * @param provincialReductionDependants the dependants the province's tax reduction counts
 * @param laterPays                     each of the later pay periods: its regular pay in all and what it deducts
 * @param earlierInPeriod               the payments made earlier in this pay's pay period, which s. 106(1)'s expected
 *                                      year holds as paid
 * @param paidInYear                    the year's payments before this pay's pay period, which s. 106(1)'s expected
 *                                      year holds as paid: the year to date's and the pays given before it
 * @param pensionablePay                this pay's pensionable earnings, its bonus's with them (T4127's PI): nil in a
 *                                      month CPP doesn't cover (CPP Act s. 12(1))
 * @param laterPayPeriods               the pay periods given after this one, which s. 106(1)'s expected year takes at
 *                                      this pay period's rate, as s. 103(1)'s does: a pay period the request doesn't
 *                                      give isn't paid
 */
@Builder(toBuilder = true)
public record PayTaxBasis(
        Province province,
        Frequency frequency,
        int paysPerYear,
        Money grossPay,
        Money arrears,
        Money deductionsNotRecoveredBenefit,
        Money insurablePay,
        Money registeredPlanContributions,
        Money supportPayments,
        Money unionDues,
        WorkingMoney authorizedDeductions,
        Money northernResidentsDeduction,
        Money enhancedCpp,

        @Statute(act = Act.INCOME_TAX_ACT, section = "60(e.1)", name = "Enhanced CPP contributions deduction")
        Money prescribedEnhancedCpp,

        Money prescribedEnhancedCppWithoutArrears,
        WorkingMoney cppCredit,
        Money eiCredit,
        Contributions contributions,
        @Nullable Money federalClaim,
        @Nullable Money provincialClaim,
        int provincialReductionDependants,
        Money additionalTax,
        NonPeriodic nonPeriodic,
        LaterPays laterPays,
        EarlierInPeriod earlierInPeriod,
        PaidInYear paidInYear,
        Money pensionablePay,
        LaterPayPeriods laterPayPeriods) {

    public PayTaxBasis {
        requireNonNull(province);
        requireNonNull(frequency);
        requireNonNull(grossPay);
        requireNonNull(arrears);
        requireNonNull(deductionsNotRecoveredBenefit);
        requireNonNull(insurablePay);
        requireNonNull(registeredPlanContributions);
        requireNonNull(supportPayments);
        requireNonNull(unionDues);
        requireNonNull(authorizedDeductions);
        requireNonNull(northernResidentsDeduction);
        requireNonNull(enhancedCpp);
        requireNonNull(prescribedEnhancedCpp);
        requireNonNull(prescribedEnhancedCppWithoutArrears);
        requireNonNull(cppCredit);
        requireNonNull(eiCredit);
        requireNonNull(contributions);
        requireNonNull(additionalTax);
        requireNonNull(nonPeriodic);
        requireNonNull(laterPays);
        requireNonNull(earlierInPeriod);
        requireNonNull(paidInYear);
        requireNonNull(pensionablePay);
        requireNonNull(laterPayPeriods);
    }

    static PayTaxBasisBuilder builder() {
        return new PayTaxBasisBuilder()
                .arrears(Money.ZERO)
                .deductionsNotRecoveredBenefit(Money.ZERO)
                .registeredPlanContributions(Money.ZERO)
                .supportPayments(Money.ZERO)
                .unionDues(Money.ZERO)
                .authorizedDeductions(WorkingMoney.ZERO)
                .northernResidentsDeduction(Money.ZERO)
                .nonPeriodic(NonPeriodic.NONE)
                .earlierInPeriod(EarlierInPeriod.NONE)
                .paidInYear(PaidInYear.NONE);
    }

    public Optional<Money> findFederalClaim() {
        return Optional.ofNullable(federalClaim);
    }

    public Optional<Money> findProvincialClaim() {
        return Optional.ofNullable(provincialClaim);
    }

    /**
     * The basis a non-periodic payment's tax is worked against: the pay period's regular remuneration paid on another
     * day where it's given (Income Tax Regulations s. 103(2)(a)(i), T4127's I for the period), else this pay's.
     */
    public PayTaxBasis bonusPeriod() {
        return nonPeriodic
                .findPeriodRegular()
                .map(regular -> toBuilder()
                        .grossPay(regular.grossPay())
                        .arrears(regular.arrears())
                        .deductionsNotRecoveredBenefit(Money.ZERO)
                        .insurablePay(regular.insurablePay())
                        .registeredPlanContributions(regular.registeredPlanContributions())
                        .supportPayments(regular.supportPayments())
                        .unionDues(regular.unionDues())
                        .enhancedCpp(regular.enhancedCpp())
                        .prescribedEnhancedCpp(regular.enhancedCpp())
                        .prescribedEnhancedCppWithoutArrears(regular.enhancedCppWithoutArrears())
                        .earlierInPeriod(EarlierInPeriod.NONE)
                        .build())
                .orElse(this);
    }

    /**
     * The employee's EI premiums and base CPP contributions for the year as Income Tax Regulations s. 102(1)(e)(iii),
     * (iv) and s. 106(1)'s expected tax take them: at the rates, on what they're worked on, at most the maximums.
     *
     * @param maximumEiPremium       the employee's maximum premium for the year: nil when the employment isn't
     *                               insurable
     * @param cppBaseRate            the employee's contribution rate (CPP Act s. 2(1): the base rate, Schedule 1)
     * @param basicExemption         the year's basic exemption (CPP Act s. 20)
     * @param proratedBasicExemption the basic exemption × the months contributions are deducted in ÷ 12 (s. 19)
     * @param maximumBaseCpp         the employee's maximum base contribution for the year, prorated by those months:
     *                               nil when none are deducted
     */
    @Builder(toBuilder = true)
    public record Contributions(
            Rate eiRate,
            Money maximumEiPremium,
            Rate cppBaseRate,
            Money basicExemption,
            WorkingMoney proratedBasicExemption,
            WorkingMoney maximumBaseCpp) {

        public Contributions {
            requireNonNull(eiRate);
            requireNonNull(maximumEiPremium);
            requireNonNull(cppBaseRate);
            requireNonNull(basicExemption);
            requireNonNull(proratedBasicExemption);
            requireNonNull(maximumBaseCpp);
        }
    }

    /**
     * The pay periods given after a pay, for Income Tax Regulations s. 106(1)'s expected year (and s. 103(1)'s).
     *
     * @param all          each a pay period's pay at the pay's rate
     * @param contributing of them, those whose pay is in a month CPP covers (CPP Act s. 12(1)): pensionable, and so
     *                     deducting enhanced CPP (s. 100(3)(e)) and bearing the base CPP the expected tax credits
     */
    @Builder(toBuilder = true)
    public record LaterPayPeriods(int all, int contributing) {

        public static final LaterPayPeriods NONE =
                LaterPayPeriods.builder().all(0).contributing(0).build();
    }

    /**
     * One of the later pay periods in Income Tax Regulations s. 106(1)'s expected year (and s. 103(1)'s): its regular
     * pay in all, without arrears, a lapse's benefit or a bonus, each paid once, and what s. 100(3) takes off it.
     *
     * @param ordinary  its gross pay and taxable benefits (T4127's I without arrears)
     * @param insurable its insurable earnings: nil where the employment isn't insurable
     * @param deducted  what it deducts (s. 100(3): what the employer "deducts or withholds"), worked as its regular pay
     *                  alone, its own cash bearing them; empty: the rate's pay repeated, its own deductions
     * @param deductedOutsideCpp what one in a month CPP doesn't cover deducts, where it isn't what the others do (no
     *                  CPP takes its cash, so it bears the directed deductions it can); empty: as the others, less
     *                  their enhanced CPP
     * @param coveredEnhancedCpp the enhanced CPP one in a month CPP covers deducts, after a bonus paid alone in a month
     *                  it doesn't, whose period's regular pay deducted none; empty: as {@code deducted} or the rate's
     */
    @Builder(toBuilder = true)
    @With
    public record LaterPays(
            Money ordinary,
            Money insurable,
            @Nullable Deducted deducted,
            @Nullable Deducted deductedOutsideCpp,
            @Nullable Money coveredEnhancedCpp) {

        public static final LaterPays NONE = LaterPays.builder()
                .ordinary(Money.ZERO)
                .insurable(Money.ZERO)
                .deducted(Deducted.NONE)
                .build();

        public LaterPays {
            requireNonNull(ordinary);
            requireNonNull(insurable);
        }

        public Optional<Deducted> findDeducted() {
            return Optional.ofNullable(deducted);
        }

        public Optional<Money> findCoveredEnhancedCpp() {
            return Optional.ofNullable(coveredEnhancedCpp);
        }

        public Optional<Deducted> findDeductedOutsideCpp() {
            return Optional.ofNullable(deductedOutsideCpp);
        }

        /**
         * What a later pay period deducts, its regular pay alone.
         *
         * @param registeredPlanContributions its F deducted, with the premiums the employer pays the plan itself
         * @param supportPayments             its F2 deducted
         * @param unionDues                   its U1 deducted
         * @param enhancedCpp                 its enhanced CPP deducted (s. 100(3)(e)) in a month CPP covers
         */
        @Builder(toBuilder = true)
        public record Deducted(
                Money registeredPlanContributions, Money supportPayments, Money unionDues, Money enhancedCpp) {

            public static final Deducted NONE = Deducted.builder()
                    .registeredPlanContributions(Money.ZERO)
                    .supportPayments(Money.ZERO)
                    .unionDues(Money.ZERO)
                    .enhancedCpp(Money.ZERO)
                    .build();

            public Deducted {
                requireNonNull(registeredPlanContributions);
                requireNonNull(supportPayments);
                requireNonNull(unionDues);
                requireNonNull(enhancedCpp);
            }
        }
    }

    /**
     * The payments made earlier in a pay's pay period (those dated the same pay day), for Income Tax Regulations s.
     * 106(1)'s expected year: "all remuneration that may reasonably be expected to be paid" holds what the period has
     * paid.
     *
     * @param payment           what s. 100(3) left of them, as paid
     * @param bonusPayment      what s. 100(3) left of their bonuses, as paid
     * @param remuneration      their gross pay, arrears and taxable benefits (T4127's I)
     * @param pensionable       their pensionable earnings, their bonuses' with them: nil in a month CPP didn't apply to
     *                          them
     * @param insurable         their insurable earnings, their bonuses' cash with them
     */
    @Builder(toBuilder = true)
    public record EarlierInPeriod(
            Money payment, Money bonusPayment, Money remuneration, Money pensionable, Money insurable) {

        public static final EarlierInPeriod NONE = EarlierInPeriod.builder()
                .payment(Money.ZERO)
                .bonusPayment(Money.ZERO)
                .remuneration(Money.ZERO)
                .pensionable(Money.ZERO)
                .insurable(Money.ZERO)
                .build();

        public EarlierInPeriod {
            requireNonNull(payment);
            requireNonNull(bonusPayment);
            requireNonNull(remuneration);
            requireNonNull(pensionable);
            requireNonNull(insurable);
        }
    }

    /**
     * The year's payments made before a pay's pay period, for Income Tax Regulations s. 106(1)'s expected year: "all
     * remuneration that may reasonably be expected to be paid by the employer to the employee in respect of that
     * taxation year" holds what the year has paid, as it paid it.
     *
     * @param payment      what s. 100(3) left of them, without their bonuses
     * @param bonusPayment what s. 100(3) left of their bonuses: of each listed pay's, the enhanced CPP the CPP
     *                     Regulations deducted from it (s. 100(3)(e)); of the year to date's, its F4 and F5BYTD
     * @param remuneration their gross pay, arrears and taxable benefits (T4127's I), without their bonuses
     * @param pensionable  their pensionable earnings, their bonuses' with them (T4127's PIYTD): nil in a month CPP
     *                     didn't apply to them
     * @param insurable    their insurable earnings, their bonuses' cash with them: none where EI didn't apply to them
     */
    @Builder(toBuilder = true)
    public record PaidInYear(
            Money payment, Money bonusPayment, Money remuneration, Money pensionable, Money insurable) {

        public static final PaidInYear NONE = PaidInYear.builder()
                .payment(Money.ZERO)
                .bonusPayment(Money.ZERO)
                .remuneration(Money.ZERO)
                .pensionable(Money.ZERO)
                .insurable(Money.ZERO)
                .build();

        public PaidInYear {
            requireNonNull(payment);
            requireNonNull(bonusPayment);
            requireNonNull(remuneration);
            requireNonNull(pensionable);
            requireNonNull(insurable);
        }

        public PaidInYear plus(PaidInYear other) {
            return builder()
                    .payment(payment.plus(other.payment))
                    .bonusPayment(bonusPayment.plus(other.bonusPayment))
                    .remuneration(remuneration.plus(other.remuneration))
                    .pensionable(pensionable.plus(other.pensionable))
                    .insurable(insurable.plus(other.insurable))
                    .build();
        }

        public PaidInYear minus(PaidInYear other) {
            return builder()
                    .payment(payment.minus(other.payment))
                    .bonusPayment(bonusPayment.minus(other.bonusPayment))
                    .remuneration(remuneration.minus(other.remuneration))
                    .pensionable(pensionable.minus(other.pensionable))
                    .insurable(insurable.minus(other.insurable))
                    .build();
        }
    }

    /**
     * A pay period's regular remuneration paid on another day than its bonus, as that pay had it: Income Tax
     * Regulations s. 103(2)(a)(i)'s, as s. 100(3) deems it, and T4127's I for the period.
     *
     * @param grossPay                  its gross pay, arrears and taxable benefits (I)
     * @param insurablePay              its insurable earnings, without the taxable benefits: nil where the employment
     *                                  isn't insurable
     * @param enhancedCpp               the enhanced CPP deducted from it (F5A, s. 100(3)(e))
     * @param enhancedCppWithoutArrears the enhanced CPP CPP Regulations ss. 5(2) and 5.1 would deduct from it without its
     *                                  arrears, the year's later pays' in s. 106(1)'s expected year
     */
    @Builder(toBuilder = true)
    public record PeriodRegular(
            Money grossPay,
            Money arrears,
            Money insurablePay,
            Money registeredPlanContributions,
            Money supportPayments,
            Money unionDues,
            Money enhancedCpp,
            Money enhancedCppWithoutArrears) {

        public PeriodRegular {
            requireNonNull(grossPay);
            requireNonNull(arrears);
            requireNonNull(insurablePay);
            requireNonNull(registeredPlanContributions);
            requireNonNull(supportPayments);
            requireNonNull(unionDues);
            requireNonNull(enhancedCpp);
            requireNonNull(enhancedCppWithoutArrears);
        }
    }

    /**
     * A bonus or other non-periodic payment with the pay (T4127's B) and the year's before it (B1), each with the
     * enhanced CPP (F5B, F5BYTD) and the registered plan contributions (F3, F4) deducted from it. The year's earlier
     * ones are given with a pay that has none of its own ({@code amount} nil): the province's T4127 bonus terms read
     * them, and Income Tax Regulations s. 106(1)'s expected employment income counts them gross (what s. 100(3) left of
     * them is {@link PaidInYear}'s).
     *
     * @param nonCashBenefit        of this payment, the part that's a non-cash benefit: not insurable (SOR/97-33 s.
     *                              2(3)(a)), so not in the EI s. 106(1)'s expected tax credits
     * @param cppAndEi              this payment's CPP, second additional CPP and EI: the pay's with it less without it
     * @param toDateBaseCppAndEi    the base CPP and EI deducted from the year's earlier payments
     * @param cppCredit             the year's base CPP the credit is on with this payment: the regular pay's for the
     *                              year, the earlier payments' and this one's, at most the maximum base contribution
     * @param cppCreditBefore       the same without this payment
     * @param eiCredit              the same for EI premiums, with this payment
     * @param eiCreditBefore        and without it
     * @param prescribedEnhancedCpp the first and second additional CPP CPP Regulations ss. 5(3) and 5.1 deduct from
     *                              this payment, after the regular pay's (Income Tax Regulations s. 100(3)(e))
     * @param remuneration          the employee's total remuneration from the employer for the year as it may
     *                              reasonably be expected, the payment included (Income Tax Regulations s. 103(1)):
     *                              gross
     * @param mostRecentPay         the I of the latest earlier pay that had one, which the province's bonus method
     *                              takes where the pay has none (T4127: "If I = 0, use the most recent I")
     * @param periodRegular         a bonus's pay period's regular remuneration paid on another day; empty, the pay's
     */
    @Builder(toBuilder = true)
    public record NonPeriodic(
            Money amount,
            InRespectOf inRespectOf,
            Money enhancedCpp,
            Money prescribedEnhancedCpp,
            Money registeredPlanContributions,
            Money nonCashBenefit,
            Money cppAndEi,
            Money toDate,
            Money toDateEnhancedCpp,
            Money toDateRegisteredPlanContributions,
            Money toDateBaseCppAndEi,
            Money mostRecentPay,
            WorkingMoney cppCredit,
            WorkingMoney cppCreditBefore,
            Money eiCredit,
            Money eiCreditBefore,
            Money remuneration,
            @Nullable PeriodRegular periodRegular) {

        public static final NonPeriodic NONE = NonPeriodic.builder()
                .amount(Money.ZERO)
                .inRespectOf(InRespectOf.BONUS)
                .enhancedCpp(Money.ZERO)
                .prescribedEnhancedCpp(Money.ZERO)
                .registeredPlanContributions(Money.ZERO)
                .nonCashBenefit(Money.ZERO)
                .cppAndEi(Money.ZERO)
                .toDate(Money.ZERO)
                .toDateEnhancedCpp(Money.ZERO)
                .toDateRegisteredPlanContributions(Money.ZERO)
                .toDateBaseCppAndEi(Money.ZERO)
                .mostRecentPay(Money.ZERO)
                .cppCredit(WorkingMoney.ZERO)
                .cppCreditBefore(WorkingMoney.ZERO)
                .eiCredit(Money.ZERO)
                .eiCreditBefore(Money.ZERO)
                .remuneration(Money.ZERO)
                .build();

        public NonPeriodic {
            requireNonNull(amount);
            requireNonNull(inRespectOf);
            requireNonNull(enhancedCpp);
            requireNonNull(prescribedEnhancedCpp);
            requireNonNull(registeredPlanContributions);
            requireNonNull(nonCashBenefit);
            requireNonNull(cppAndEi);
            requireNonNull(toDate);
            requireNonNull(toDateEnhancedCpp);
            requireNonNull(toDateRegisteredPlanContributions);
            requireNonNull(toDateBaseCppAndEi);
            requireNonNull(mostRecentPay);
            requireNonNull(cppCredit);
            requireNonNull(cppCreditBefore);
            requireNonNull(eiCredit);
            requireNonNull(eiCreditBefore);
            requireNonNull(remuneration);
        }

        public Optional<PeriodRegular> findPeriodRegular() {
            return Optional.ofNullable(periodRegular);
        }
    }

    /**
     * What a non-periodic payment is in respect of (Income Tax Regulations s. 103): a bonus (s. 103(2)), or a
     * retroactive increase in remuneration (s. 103(3)).
     */
    public sealed interface InRespectOf {

        InRespectOf BONUS = Bonus.builder().build();

        @Builder(toBuilder = true)
        record Bonus() implements InRespectOf {}

        /**
         * s. 103(3)'s previous rate: the regular pay a period at it, with the pay's taxable benefits
         * ({@code remuneration}), the enhanced CPP CPP Regulations ss. 5(2) and 5.1 would deduct from it, and the pay
         * periods the increase is retroactive for. Its new rate is the pay's remuneration without its arrears or a
         * lapse's benefit (each paid once, no rate of remuneration, new or previous), with the enhanced CPP ss. 5(2)
         * and 5.1 would deduct from a pay period's only payment at it ({@code newRateEnhancedCpp}), as the previous
         * rate's is: a rate is a pay period's pay, whatever this payment's place in its period or its employer
         * deducted.
         */
        @Builder(toBuilder = true)
        record RetroactiveIncrease(
                Money remuneration, Money prescribedEnhancedCpp, Money newRateEnhancedCpp, int payPeriods)
                implements InRespectOf {

            public RetroactiveIncrease {
                requireNonNull(remuneration);
                requireNonNull(prescribedEnhancedCpp);
                requireNonNull(newRateEnhancedCpp);
            }
        }
    }
}
